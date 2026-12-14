package com.quietplayer.android.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.documentfile.provider.DocumentFile
import com.quietplayer.android.model.AudioFormats
import com.quietplayer.android.model.AudioTrack
import com.quietplayer.android.model.FolderSortOption
import com.quietplayer.android.model.LibraryFolder
import com.quietplayer.android.model.NaturalOrderComparator
import com.quietplayer.android.model.SortDirection
import com.quietplayer.android.model.SortField
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class DirectoryListing(
    val folders: List<LibraryFolder>,
    val tracks: List<AudioTrack>
)

data class ImportSummary(
    val importedCount: Int,
    val errors: List<String>
)

class LibraryRepository(
    private val context: Context,
    private val progressStore: ProgressStore,
    private val listeningLogStore: ListeningLogStore? = null
) {
    val libraryRoot: File = File(context.filesDir, "library").apply {
        if (!exists()) mkdirs()
    }

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val durationCache = ConcurrentHashMap<String, Long>()
    private val loadingDurations = Collections.synchronizedSet(mutableSetOf<String>())

    private data class LocalTrackIndex(
        val exactPaths: Set<String>,
        val uniqueByFileName: Map<String, String>
    )

    private class CachedCover(
        val imageBitmap: ImageBitmap?,
        val jpegBytes: ByteArray?
    )

    @Volatile
    private var cachedTrackIndex: LocalTrackIndex? = null
    private val trackCoverCache = LruCache<String, CachedCover>(24)
    private val folderCoverCache = LruCache<String, CachedCover>(12)

    private val _libraryVersion = MutableStateFlow(0)
    val libraryVersion: StateFlow<Int> = _libraryVersion.asStateFlow()

    private val _cachedDurations = MutableStateFlow<Map<String, Long>>(emptyMap())
    val cachedDurations: StateFlow<Map<String, Long>> = _cachedDurations.asStateFlow()

    fun notifyChanged() {
        cachedTrackIndex = null
        synchronized(trackCoverCache) { trackCoverCache.evictAll() }
        synchronized(folderCoverCache) { folderCoverCache.evictAll() }
        _libraryVersion.value += 1
    }

    fun normalizeRelativePath(rawPath: String): String {
        val parts = rawPath.replace('\\', '/')
            .trim()
            .split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "." }
        if (".." in parts) return ""
        return parts.joinToString("/")
    }

    fun isValidRelativePath(rawPath: String): Boolean {
        val parts = rawPath.replace('\\', '/').split('/')
        return ".." !in parts
    }

    fun resolveSafeFile(relativePath: String): File? {
        if (!isValidRelativePath(relativePath)) return null
        val clean = normalizeRelativePath(relativePath)
        val rootCanonical = libraryRoot.canonicalFile
        val target = if (clean.isEmpty()) rootCanonical else File(rootCanonical, clean).canonicalFile
        val rootPath = rootCanonical.path
        return if (target.path == rootPath || target.path.startsWith("$rootPath${File.separator}")) {
            target
        } else {
            null
        }
    }

    fun listContents(relativeFolderPath: String): DirectoryListing {
        if (!libraryRoot.exists()) libraryRoot.mkdirs()
        val dir = resolveSafeFile(relativeFolderPath) ?: return DirectoryListing(emptyList(), emptyList())
        if (!dir.exists() || !dir.isDirectory) return DirectoryListing(emptyList(), emptyList())

        val cleanFolder = normalizeRelativePath(relativeFolderPath)
        val children = dir.listFiles() ?: return DirectoryListing(emptyList(), emptyList())

        val folders = mutableListOf<LibraryFolder>()
        val tracks = mutableListOf<AudioTrack>()

        val sortOption = progressStore.sortOptionForFolder(cleanFolder)

        for (file in children) {
            val name = file.name
            if (name.startsWith(".")) continue
            val relPath = if (cleanFolder.isEmpty()) name else "$cleanFolder/$name"

            if (file.isDirectory) {
                val (trackCount, subCount) = countRecursively(file)
                val childSort = progressStore.sortOptionForFolder(relPath)
                val resumeIdx = computeResumeIndexForFolder(file, relPath, childSort)
                folders.add(
                    LibraryFolder(
                        name = name,
                        relativePath = relPath,
                        trackCount = trackCount,
                        subfolderCount = subCount,
                        resumeIndex = resumeIdx,
                        modifiedAt = file.lastModified()
                    )
                )
            } else if (AudioFormats.isSupportedExtension(file.extension)) {
                val cached = durationCache[relPath]
                    ?: progressStore.progressFor(relPath)?.durationMs?.takeIf { it > 0L }
                tracks.add(
                    AudioTrack(
                        title = file.nameWithoutExtension,
                        fileName = name,
                        relativePath = relPath,
                        folderPath = cleanFolder,
                        fileSize = file.length(),
                        durationMs = cached,
                        modifiedAt = file.lastModified()
                    )
                )
            }
        }

        val sortedFolders = sortFolders(folders, sortOption)
        val sortedTracks = sortTracks(tracks, sortOption)
        return DirectoryListing(sortedFolders, sortedTracks)
    }

    fun findTrackForSync(remoteRelativePath: String): AudioTrack? {
        val localPath = resolveTrackPath(remoteRelativePath) ?: return null
        return trackAt(localPath)
    }

    fun resolveTrackPath(remoteRelativePath: String): String? {
        val clean = normalizeRelativePath(remoteRelativePath)
        if (clean.isEmpty()) return null
        val index = getOrBuildTrackIndex()
        if (clean in index.exactPaths) return clean
        val fileName = clean.substringAfterLast('/').lowercase(Locale.ROOT)
        if (fileName.isEmpty()) return null
        return index.uniqueByFileName[fileName]
    }

    private fun getOrBuildTrackIndex(): LocalTrackIndex {
        cachedTrackIndex?.let { return it }
        val exactPaths = HashSet<String>()
        val nameBuckets = HashMap<String, MutableList<String>>()

        fun scan(dir: File, prefix: String) {
            val children = dir.listFiles() ?: return
            for (child in children) {
                val name = child.name
                if (name.startsWith(".")) continue
                val rel = if (prefix.isEmpty()) name else "$prefix/$name"
                if (child.isDirectory) {
                    scan(child, rel)
                } else if (AudioFormats.isSupportedExtension(child.extension)) {
                    exactPaths.add(rel)
                    nameBuckets.getOrPut(name.lowercase(Locale.ROOT)) { ArrayList(1) }.add(rel)
                }
            }
        }

        if (libraryRoot.exists()) {
            scan(libraryRoot, "")
        }

        val unique = HashMap<String, String>()
        for ((lowerName, paths) in nameBuckets) {
            if (paths.size == 1) {
                unique[lowerName] = paths[0]
            }
        }
        val built = LocalTrackIndex(exactPaths = exactPaths, uniqueByFileName = unique)
        cachedTrackIndex = built
        return built
    }

    fun trackAt(relativePath: String): AudioTrack? {
        val clean = normalizeRelativePath(relativePath)
        if (clean.isEmpty()) return null
        val file = resolveSafeFile(clean) ?: return null
        if (!file.exists() || !file.isFile) return null
        if (!AudioFormats.isSupportedExtension(file.extension)) return null

        val folderPath = clean.substringBeforeLast('/', "")
        val cached = durationCache[clean]
            ?: progressStore.progressFor(clean)?.durationMs?.takeIf { it > 0L }
        return AudioTrack(
            title = file.nameWithoutExtension,
            fileName = file.name,
            relativePath = clean,
            folderPath = folderPath,
            fileSize = file.length(),
            durationMs = cached,
            modifiedAt = file.lastModified()
        )
    }

    fun siblingTracks(track: AudioTrack): List<AudioTrack> {
        return listContents(track.folderPath).tracks
    }

    fun createFolder(name: String, parentRelativePath: String): Result<String> {
        val trimmed = name.trim()
        if (!isValidFileName(trimmed)) {
            return Result.failure(IllegalArgumentException("文件夹名称不能为空，且不能包含 / \\ : 或 .."))
        }
        val parentDir = resolveSafeFile(parentRelativePath)
            ?: return Result.failure(IllegalArgumentException("目标路径不合法"))
        if (!parentDir.exists()) parentDir.mkdirs()

        val targetDir = File(parentDir, trimmed)
        if (targetDir.exists()) {
            return Result.failure(IllegalStateException("同名文件或文件夹已存在"))
        }
        return if (targetDir.mkdirs()) {
            val cleanParent = normalizeRelativePath(parentRelativePath)
            val rel = if (cleanParent.isEmpty()) trimmed else "$cleanParent/$trimmed"
            notifyChanged()
            Result.success(rel)
        } else {
            Result.failure(IllegalStateException("创建文件夹失败"))
        }
    }

    fun deleteItem(relativePath: String): Result<Unit> {
        val clean = normalizeRelativePath(relativePath)
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("不能删除根目录"))
        val target = resolveSafeFile(clean)
            ?: return Result.failure(IllegalArgumentException("目标路径不合法"))
        if (!target.exists()) return Result.failure(IllegalStateException("文件或文件夹不存在"))

        val isDir = target.isDirectory
        val deleted = target.deleteRecursively()
        if (!deleted) return Result.failure(IllegalStateException("删除失败"))

        if (isDir) {
            val prefix = "$clean/"
            durationCache.keys.filter { it.startsWith(prefix) }.forEach { durationCache.remove(it) }
        } else {
            durationCache.remove(clean)
        }
        _cachedDurations.value = durationCache.toMap()
        progressStore.handleDelete(clean, isDir)
        notifyChanged()
        return Result.success(Unit)
    }

    fun deleteItems(relativePaths: Collection<String>): Int {
        val normalized = relativePaths
            .map { normalizeRelativePath(it) }
            .filter { it.isNotEmpty() }
            .distinct()
            .sortedBy { it.length }

        // Skip children whose ancestor directory is already selected for deletion
        val effectivePaths = mutableListOf<String>()
        for (path in normalized) {
            val hasAncestor = effectivePaths.any { parent -> path.startsWith("$parent/") }
            if (!hasAncestor) {
                effectivePaths.add(path)
            }
        }

        var deletedCount = 0
        for (clean in effectivePaths) {
            val target = resolveSafeFile(clean) ?: continue
            if (!target.exists()) continue
            val isDir = target.isDirectory
            if (target.deleteRecursively()) {
                deletedCount++
                if (isDir) {
                    val prefix = "$clean/"
                    durationCache.keys.filter { it.startsWith(prefix) }.forEach { durationCache.remove(it) }
                } else {
                    durationCache.remove(clean)
                }
                progressStore.handleDelete(clean, isDir)
            }
        }

        if (deletedCount > 0) {
            _cachedDurations.value = durationCache.toMap()
            notifyChanged()
        }
        return deletedCount
    }

    fun renameItem(relativePath: String, newName: String): Result<String> {
        val clean = normalizeRelativePath(relativePath)
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("目标路径不合法"))
        val oldFile = resolveSafeFile(clean)
            ?: return Result.failure(IllegalArgumentException("目标路径不合法"))
        if (!oldFile.exists()) return Result.failure(IllegalStateException("文件或文件夹不存在"))

        val trimmed = newName.trim()
        if (!isValidFileName(trimmed)) {
            return Result.failure(IllegalArgumentException("名称不合法，不能包含 / \\ : 等符号"))
        }

        val isDir = oldFile.isDirectory
        val finalName = if (isDir) {
            trimmed
        } else {
            val ext = oldFile.extension
            if (ext.isEmpty() || trimmed.lowercase().endsWith(".${ext.lowercase()}")) {
                trimmed
            } else {
                "$trimmed.$ext"
            }
        }

        val parentDir = oldFile.parentFile ?: libraryRoot
        val newFile = File(parentDir, finalName)
        if (newFile.path != oldFile.path && newFile.exists()) {
            return Result.failure(IllegalStateException("同名文件或文件夹已存在"))
        }
        if (!oldFile.renameTo(newFile)) {
            return Result.failure(IllegalStateException("重命名失败"))
        }

        val parentRel = clean.substringBeforeLast('/', "")
        val newRelativePath = if (parentRel.isEmpty()) finalName else "$parentRel/$finalName"
        durationCache.remove(clean)?.let { durationCache[newRelativePath] = it }
        _cachedDurations.value = durationCache.toMap()

        progressStore.handleRename(clean, newRelativePath, isDir)
        listeningLogStore?.handleRename(clean, newRelativePath, isDir)
        notifyChanged()
        return Result.success(newRelativePath)
    }

    suspend fun importAudioUris(uris: List<Uri>, folderRelativePath: String): ImportSummary =
        withContext(Dispatchers.IO) {
            val destFolder = resolveSafeFile(folderRelativePath)
                ?: return@withContext ImportSummary(0, listOf("目标文件夹不合法"))
            if (!destFolder.exists()) destFolder.mkdirs()

            var imported = 0
            val errors = mutableListOf<String>()

            for (uri in uris) {
                val rawName = queryDisplayName(uri) ?: "audio_${System.currentTimeMillis()}"
                val mime = context.contentResolver.getType(uri)
                val ext = rawName.substringAfterLast('.', "").lowercase()
                val resolvedName = if (AudioFormats.isSupportedExtension(ext)) {
                    rawName
                } else {
                    val mappedExt = AudioFormats.extensionForMimeType(mime)
                    if (mappedExt != null) "$rawName.$mappedExt" else {
                        errors.add("跳过不支持的格式：$rawName")
                        continue
                    }
                }

                val destFile = uniqueDestinationFile(destFolder, sanitizeFileName(resolvedName))
                try {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        copyStreamToFile(input, destFile)
                        imported++
                    } ?: errors.add("无法读取：$rawName")
                } catch (e: Exception) {
                    destFile.delete()
                    errors.add("$rawName: ${e.message ?: "写入失败"}")
                }
            }

            if (imported > 0) notifyChanged()
            ImportSummary(imported, errors)
        }

    suspend fun importFolderTree(treeUri: Uri, parentRelativePath: String): ImportSummary =
        withContext(Dispatchers.IO) {
            val destParent = resolveSafeFile(parentRelativePath)
                ?: return@withContext ImportSummary(0, listOf("目标目录不合法"))
            if (!destParent.exists()) destParent.mkdirs()

            val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
                ?: return@withContext ImportSummary(0, listOf("无法打开所选文件夹"))

            val baseName = sanitizeFileName(rootDoc.name ?: "导入文件夹")
            val destRoot = uniqueDirectoryFile(destParent, baseName)
            if (!destRoot.mkdirs() && !destRoot.exists()) {
                return@withContext ImportSummary(0, listOf("创建目录失败：$baseName"))
            }

            var imported = 0
            var importedCover = false
            val errors = mutableListOf<String>()

            fun walk(doc: DocumentFile, targetDir: File) {
                for (child in doc.listFiles()) {
                    val childName = child.name ?: continue
                    if (childName.startsWith(".")) continue
                    if (child.isDirectory) {
                        val subDir = File(targetDir, sanitizeFileName(childName))
                        if (!subDir.exists()) subDir.mkdirs()
                        walk(child, subDir)
                    } else if (child.isFile) {
                        if (AudioFormats.isCoverImageFileName(childName)) {
                            val coverDest = File(targetDir, sanitizeFileName(childName))
                            try {
                                context.contentResolver.openInputStream(child.uri)?.use { input ->
                                    copyStreamToFile(input, coverDest)
                                    importedCover = true
                                }
                            } catch (_: Exception) {
                                coverDest.delete()
                            }
                        } else {
                            val ext = childName.substringAfterLast('.', "").lowercase()
                            val resolvedName = if (AudioFormats.isSupportedExtension(ext)) {
                                childName
                            } else {
                                val mapped = AudioFormats.extensionForMimeType(child.type)
                                if (mapped != null) "$childName.$mapped" else continue
                            }
                            val destFile = uniqueDestinationFile(targetDir, sanitizeFileName(resolvedName))
                            try {
                                context.contentResolver.openInputStream(child.uri)?.use { input ->
                                    copyStreamToFile(input, destFile)
                                    imported++
                                } ?: errors.add("无法读取：$childName")
                            } catch (e: Exception) {
                                destFile.delete()
                                errors.add("$childName: ${e.message ?: "导入失败"}")
                            }
                        }
                    }
                }
            }

            walk(rootDoc, destRoot)
            if (imported > 0 || importedCover) notifyChanged()
            ImportSummary(imported, errors)
        }

    fun ensureDurationsLoaded(tracks: List<AudioTrack>) {
        for (track in tracks) {
            val relPath = track.relativePath
            if (durationCache.containsKey(relPath)) continue
            if (!loadingDurations.add(relPath)) continue
            val file = resolveSafeFile(relPath) ?: continue
            ioScope.launch {
                val durMs = extractDurationMs(file)
                loadingDurations.remove(relPath)
                if (durMs != null && durMs > 0L) {
                    durationCache[relPath] = durMs
                    _cachedDurations.value = durationCache.toMap()
                }
            }
        }
    }

    fun uniqueDestinationFile(directory: File, preferredName: String): File {
        val candidate = File(directory, preferredName)
        if (!candidate.exists()) return candidate
        val stem = preferredName.substringBeforeLast('.', preferredName)
        val ext = preferredName.substringAfterLast('.', "")
        var idx = 1
        while (true) {
            val nextName = if (ext.isEmpty()) "$stem ($idx)" else "$stem ($idx).$ext"
            val next = File(directory, nextName)
            if (!next.exists()) return next
            idx++
        }
    }

    private fun uniqueDirectoryFile(parent: File, preferredName: String): File {
        val candidate = File(parent, preferredName)
        if (!candidate.exists()) return candidate
        var idx = 1
        while (true) {
            val next = File(parent, "$preferredName ($idx)")
            if (!next.exists()) return next
            idx++
        }
    }

    fun getCachedTrackCover(relativePath: String): Pair<Boolean, ImageBitmap?> {
        val clean = normalizeRelativePath(relativePath)
        val entry = synchronized(trackCoverCache) { trackCoverCache.get(clean) }
        return if (entry != null) true to entry.imageBitmap else false to null
    }

    fun getCachedTrackCoverBytes(relativePath: String): Pair<Boolean, ByteArray?> {
        val clean = normalizeRelativePath(relativePath)
        val entry = synchronized(trackCoverCache) { trackCoverCache.get(clean) }
        return if (entry != null) true to entry.jpegBytes else false to null
    }

    suspend fun loadTrackCoverBitmap(relativePath: String): ImageBitmap? {
        return loadTrackCoverEntry(relativePath).imageBitmap
    }

    suspend fun loadTrackCoverArtworkBytes(relativePath: String): ByteArray? {
        return loadTrackCoverEntry(relativePath).jpegBytes
    }

    private suspend fun loadTrackCoverEntry(relativePath: String): CachedCover = withContext(Dispatchers.IO) {
        val clean = normalizeRelativePath(relativePath)
        synchronized(trackCoverCache) { trackCoverCache.get(clean) }?.let { return@withContext it }

        val file = resolveSafeFile(clean)
        if (file == null || !file.exists() || !file.isFile) {
            return@withContext CachedCover(null, null)
        }

        val embeddedBitmap = extractEmbeddedCover(file)
        val entry = if (embeddedBitmap != null) {
            toCachedCover(embeddedBitmap)
        } else {
            loadFolderCoverEntry(file.parentFile, clean.substringBeforeLast('/', ""))
        }

        synchronized(trackCoverCache) {
            trackCoverCache.put(clean, entry)
        }
        entry
    }

    private fun toCachedCover(bitmap: Bitmap?): CachedCover {
        if (bitmap == null) return CachedCover(null, null)
        val imageBitmap = bitmap.asImageBitmap()
        val jpegBytes = try {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
            out.toByteArray()
        } catch (_: Throwable) {
            null
        }
        return CachedCover(imageBitmap, jpegBytes)
    }

    private fun extractEmbeddedCover(file: File): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val bytes = retriever.embeddedPicture ?: return null
            decodeSampledBitmapFromBytes(bytes, 640)
        } catch (_: Throwable) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun loadFolderCoverEntry(parentDir: File?, folderPath: String): CachedCover {
        synchronized(folderCoverCache) { folderCoverCache.get(folderPath) }?.let { return it }

        var resolvedBmp: Bitmap? = null
        if (parentDir != null && parentDir.exists() && parentDir.isDirectory) {
            val filesByLowerName = parentDir.listFiles()
                ?.filter { it.isFile && !it.name.startsWith(".") }
                ?.associateBy { it.name.lowercase(Locale.ROOT) }
                ?: emptyMap()
            for (coverName in AudioFormats.COVER_FILE_NAMES) {
                val candidate = filesByLowerName[coverName] ?: continue
                val bmp = decodeSampledBitmapFromFile(candidate, 640)
                if (bmp != null) {
                    resolvedBmp = bmp
                    break
                }
            }
        }

        val entry = toCachedCover(resolvedBmp)
        synchronized(folderCoverCache) {
            folderCoverCache.put(folderPath, entry)
        }
        return entry
    }

    private fun calculateInSampleSize(outWidth: Int, outHeight: Int, maxDim: Int): Int {
        var inSampleSize = 1
        val maxSide = maxOf(outWidth, outHeight)
        if (maxSide > maxDim) {
            while ((maxSide / inSampleSize) > maxDim) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    private fun decodeSampledBitmapFromBytes(bytes: ByteArray, maxDim: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val opts = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        } catch (_: Throwable) {
            null
        }
    }

    private fun decodeSampledBitmapFromFile(file: File, maxDim: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val opts = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
            }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        } catch (_: Throwable) {
            null
        }
    }

    private fun extractDurationMs(file: File): Long? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val raw = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            raw?.toLongOrNull()?.takeIf { it > 0L }
        } catch (_: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun copyStreamToFile(input: InputStream, destFile: File) {
        val tmp = File(destFile.parentFile, ".${destFile.name}.tmp")
        tmp.outputStream().use { out ->
            val buf = ByteArray(65536)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                out.write(buf, 0, read)
            }
            out.flush()
        }
        if (!tmp.renameTo(destFile)) {
            tmp.copyTo(destFile, overwrite = true)
            tmp.delete()
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        if (uri.scheme == "file") {
            return uri.lastPathSegment
        }
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return cursor.getString(idx)
            }
        }
        return uri.lastPathSegment
    }

    private fun countRecursively(dir: File): Pair<Int, Int> {
        val children = dir.listFiles() ?: return 0 to 0
        var tracks = 0
        var folders = 0
        for (child in children) {
            if (child.name.startsWith(".")) continue
            if (child.isDirectory) {
                folders++
                val (subTracks, _) = countRecursively(child)
                tracks += subTracks
            } else if (AudioFormats.isSupportedExtension(child.extension)) {
                tracks++
            }
        }
        return tracks to folders
    }

    private fun computeResumeIndexForFolder(
        dir: File,
        folderRelPath: String,
        sortOption: FolderSortOption
    ): Int? {
        val lastTrackRel = progressStore.lastTrackPathInFolder(folderRelPath) ?: return null
        val tracks = dir.listFiles()
            ?.filter { !it.name.startsWith(".") && it.isFile && AudioFormats.isSupportedExtension(it.extension) }
            ?.map { file ->
                val rel = "$folderRelPath/${file.name}"
                val cached = durationCache[rel]
                    ?: progressStore.progressFor(rel)?.durationMs?.takeIf { it > 0L }
                AudioTrack(
                    title = file.nameWithoutExtension,
                    fileName = file.name,
                    relativePath = rel,
                    folderPath = folderRelPath,
                    fileSize = file.length(),
                    durationMs = cached,
                    modifiedAt = file.lastModified()
                )
            }
            ?: return null
        val sorted = sortTracks(tracks, sortOption)
        val idx = sorted.indexOfFirst { it.relativePath == lastTrackRel }
        return if (idx >= 0) idx + 1 else null
    }

    private fun sortFolders(folders: List<LibraryFolder>, option: FolderSortOption): List<LibraryFolder> {
        val sign = if (option.direction == SortDirection.ASC) 1 else -1
        return folders.sortedWith { a, b ->
            val primary = when (option.field) {
                SortField.NAME -> NaturalOrderComparator.compare(a.name, b.name) * sign
                SortField.MODIFIED_TIME -> a.modifiedAt.compareTo(b.modifiedAt) * sign
                SortField.FILE_SIZE, SortField.DURATION -> a.trackCount.compareTo(b.trackCount) * sign
            }
            if (primary != 0) primary else NaturalOrderComparator.compare(a.name, b.name)
        }
    }

    private fun sortTracks(tracks: List<AudioTrack>, option: FolderSortOption): List<AudioTrack> {
        val sign = if (option.direction == SortDirection.ASC) 1 else -1
        return tracks.sortedWith { a, b ->
            val primary = when (option.field) {
                SortField.NAME -> NaturalOrderComparator.compare(a.fileName, b.fileName) * sign
                SortField.MODIFIED_TIME -> a.modifiedAt.compareTo(b.modifiedAt) * sign
                SortField.FILE_SIZE -> a.fileSize.compareTo(b.fileSize) * sign
                SortField.DURATION -> {
                    val durA = a.durationMs?.takeIf { it > 0L }
                    val durB = b.durationMs?.takeIf { it > 0L }
                    when {
                        durA == null && durB == null -> 0
                        durA == null -> 1
                        durB == null -> -1
                        else -> durA.compareTo(durB) * sign
                    }
                }
            }
            if (primary != 0) primary else NaturalOrderComparator.compare(a.fileName, b.fileName)
        }
    }

    private fun isValidFileName(name: String): Boolean {
        if (name.isEmpty() || name == "." || name == "..") return false
        return !name.contains('/') && !name.contains('\\') && !name.contains(':')
    }

    private fun sanitizeFileName(name: String): String {
        val cleaned = name.replace('/', '_').replace('\\', '_').replace(':', '_').trim()
        return cleaned.ifEmpty { "audio_${System.currentTimeMillis()}" }
    }
}
