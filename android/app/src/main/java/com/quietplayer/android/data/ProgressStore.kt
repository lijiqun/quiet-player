package com.quietplayer.android.data

import android.content.Context
import com.quietplayer.android.model.FolderSortOption
import com.quietplayer.android.model.SortDirection
import com.quietplayer.android.model.SortField
import com.quietplayer.android.model.TrackProgress
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class PersistedProgressState(
    val tracks: Map<String, TrackProgress> = emptyMap(),
    val lastTrackPerFolder: Map<String, String> = emptyMap(),
    val lastPlayedRelativePath: String? = null,
    val playbackRate: Float = 1.0f,
    val defaultSleepEpisodes: Int = 3,
    val isSleepLocked: Boolean = false,
    val folderSortOptions: Map<String, FolderSortOption> = emptyMap()
)

class ProgressStore(context: Context) {
    private val file = File(context.filesDir, "progress.json")
    private val lock = Any()
    @Volatile
    private var lastWriteMillis = 0L
    private val minWriteIntervalMs = 4000L
    private val ioExecutor = Executors.newSingleThreadExecutor()

    private val _state = MutableStateFlow(loadInternal())
    val state: StateFlow<PersistedProgressState> = _state.asStateFlow()

    fun progressFor(relativePath: String): TrackProgress? {
        return _state.value.tracks[relativePath]
    }

    fun lastTrackPathInFolder(folderPath: String): String? {
        return _state.value.lastTrackPerFolder[folderPath]
    }

    fun lastPlayedPath(): String? {
        return _state.value.lastPlayedRelativePath
    }

    fun updateProgress(
        relativePath: String,
        folderPath: String,
        positionMs: Long,
        durationMs: Long,
        isCompleted: Boolean,
        immediate: Boolean = false
    ) {
        synchronized(lock) {
            val current = _state.value
            val safePos = positionMs.coerceAtLeast(0L)
            val safeDur = durationMs.coerceAtLeast(0L)
            val existing = current.tracks[relativePath]
            val finalDur = if (safeDur > 0L) safeDur else (existing?.durationMs ?: 0L)
            val finalCompleted = when {
                isCompleted -> true
                finalDur > 0L && safePos < (finalDur - 5000L).coerceAtLeast(0L) -> false
                else -> existing?.isCompleted ?: false
            }

            val updatedTracks = current.tracks.toMutableMap()
            updatedTracks[relativePath] = TrackProgress(
                positionMs = safePos,
                durationMs = finalDur,
                isCompleted = finalCompleted,
                updatedAt = System.currentTimeMillis()
            )
            val updatedFolderMap = current.lastTrackPerFolder.toMutableMap()
            updatedFolderMap[folderPath] = relativePath

            val nextState = current.copy(
                tracks = updatedTracks,
                lastTrackPerFolder = updatedFolderMap,
                lastPlayedRelativePath = relativePath
            )
            _state.value = nextState
            saveLocked(nextState, force = immediate)
        }
    }

    fun markCompleted(relativePath: String, folderPath: String, durationMs: Long) {
        synchronized(lock) {
            val current = _state.value
            val safeDur = durationMs.coerceAtLeast(0L)
            val updatedTracks = current.tracks.toMutableMap()
            updatedTracks[relativePath] = TrackProgress(
                positionMs = safeDur,
                durationMs = safeDur,
                isCompleted = true,
                updatedAt = System.currentTimeMillis()
            )
            val updatedFolderMap = current.lastTrackPerFolder.toMutableMap()
            updatedFolderMap[folderPath] = relativePath
            val nextState = current.copy(
                tracks = updatedTracks,
                lastTrackPerFolder = updatedFolderMap,
                lastPlayedRelativePath = relativePath
            )
            _state.value = nextState
            saveLocked(nextState, force = true)
        }
    }

    fun setLastPlayed(relativePath: String, folderPath: String) {
        synchronized(lock) {
            val current = _state.value
            val updatedFolderMap = current.lastTrackPerFolder.toMutableMap()
            updatedFolderMap[folderPath] = relativePath
            val nextState = current.copy(
                lastTrackPerFolder = updatedFolderMap,
                lastPlayedRelativePath = relativePath
            )
            _state.value = nextState
            saveLocked(nextState, force = true)
        }
    }

    fun toggleCompleted(relativePath: String, fallbackDurationMs: Long?) {
        synchronized(lock) {
            val current = _state.value
            val existing = current.tracks[relativePath]
            val newCompleted = !(existing?.isCompleted ?: false)
            val validDur = (fallbackDurationMs ?: existing?.durationMs ?: 0L).coerceAtLeast(0L)
            val updatedTracks = current.tracks.toMutableMap()
            updatedTracks[relativePath] = TrackProgress(
                positionMs = if (newCompleted) validDur else 0L,
                durationMs = validDur,
                isCompleted = newCompleted,
                updatedAt = System.currentTimeMillis()
            )
            val nextState = current.copy(tracks = updatedTracks)
            _state.value = nextState
            saveLocked(nextState, force = true)
        }
    }

    fun setPlaybackRate(rate: Float) {
        synchronized(lock) {
            val clamped = rate.coerceIn(0.5f, 3.0f)
            val nextState = _state.value.copy(playbackRate = clamped)
            _state.value = nextState
            saveLocked(nextState, force = true)
        }
    }

    fun setDefaultSleepEpisodes(count: Int) {
        synchronized(lock) {
            val clamped = count.coerceIn(1, 99)
            val nextState = _state.value.copy(defaultSleepEpisodes = clamped)
            _state.value = nextState
            saveLocked(nextState, force = true)
        }
    }

    fun setSleepLocked(locked: Boolean) {
        synchronized(lock) {
            val nextState = _state.value.copy(isSleepLocked = locked)
            _state.value = nextState
            saveLocked(nextState, force = true)
        }
    }

    fun sortOptionForFolder(folderPath: String): FolderSortOption {
        return _state.value.folderSortOptions[folderPath] ?: FolderSortOption()
    }

    fun setSortOptionForFolder(folderPath: String, option: FolderSortOption) {
        synchronized(lock) {
            val updated = _state.value.folderSortOptions.toMutableMap()
            updated[folderPath] = option
            val nextState = _state.value.copy(folderSortOptions = updated)
            _state.value = nextState
            saveLocked(nextState, force = true)
        }
    }

    fun handleRename(oldRelativePath: String, newRelativePath: String, isDirectory: Boolean) {
        synchronized(lock) {
            val current = _state.value
            val updatedTracks = mutableMapOf<String, TrackProgress>()
            val updatedFolders = mutableMapOf<String, String>()
            val updatedSorts = mutableMapOf<String, FolderSortOption>()
            var updatedLast = current.lastPlayedRelativePath

            if (isDirectory) {
                val oldPrefix = "$oldRelativePath/"
                val newPrefix = "$newRelativePath/"
                for ((k, v) in current.tracks) {
                    if (k.startsWith(oldPrefix)) {
                        updatedTracks[newPrefix + k.removePrefix(oldPrefix)] = v
                    } else {
                        updatedTracks[k] = v
                    }
                }
                for ((fk, tv) in current.lastTrackPerFolder) {
                    val newFk = when {
                        fk == oldRelativePath -> newRelativePath
                        fk.startsWith(oldPrefix) -> newPrefix + fk.removePrefix(oldPrefix)
                        else -> fk
                    }
                    val newTv = if (tv.startsWith(oldPrefix)) {
                        newPrefix + tv.removePrefix(oldPrefix)
                    } else {
                        tv
                    }
                    updatedFolders[newFk] = newTv
                }
                for ((sk, sv) in current.folderSortOptions) {
                    val newSk = when {
                        sk == oldRelativePath -> newRelativePath
                        sk.startsWith(oldPrefix) -> newPrefix + sk.removePrefix(oldPrefix)
                        else -> sk
                    }
                    updatedSorts[newSk] = sv
                }
                if (updatedLast != null && updatedLast.startsWith(oldPrefix)) {
                    updatedLast = newPrefix + updatedLast.removePrefix(oldPrefix)
                }
            } else {
                for ((k, v) in current.tracks) {
                    updatedTracks[if (k == oldRelativePath) newRelativePath else k] = v
                }
                for ((fk, tv) in current.lastTrackPerFolder) {
                    updatedFolders[fk] = if (tv == oldRelativePath) newRelativePath else tv
                }
                updatedSorts.putAll(current.folderSortOptions)
                if (updatedLast == oldRelativePath) {
                    updatedLast = newRelativePath
                }
            }

            val nextState = current.copy(
                tracks = updatedTracks,
                lastTrackPerFolder = updatedFolders,
                lastPlayedRelativePath = updatedLast,
                folderSortOptions = updatedSorts
            )
            _state.value = nextState
            saveLocked(nextState, force = true)
        }
    }

    fun handleDelete(relativePath: String, isDirectory: Boolean) {
        synchronized(lock) {
            val current = _state.value
            val nextTracks: Map<String, TrackProgress>
            val nextFolders: Map<String, String>
            val nextSorts: Map<String, FolderSortOption>
            val nextLast: String?

            if (isDirectory) {
                val prefix = "$relativePath/"
                nextTracks = current.tracks.filterKeys { !it.startsWith(prefix) }
                nextFolders = current.lastTrackPerFolder.filter { (k, v) ->
                    k != relativePath && !k.startsWith(prefix) && !v.startsWith(prefix)
                }
                nextSorts = current.folderSortOptions.filterKeys { k ->
                    k != relativePath && !k.startsWith(prefix)
                }
                nextLast = current.lastPlayedRelativePath?.takeUnless { it.startsWith(prefix) }
            } else {
                nextTracks = current.tracks.filterKeys { it != relativePath }
                nextFolders = current.lastTrackPerFolder.filterValues { it != relativePath }
                nextSorts = current.folderSortOptions
                nextLast = current.lastPlayedRelativePath?.takeUnless { it == relativePath }
            }

            val nextState = current.copy(
                tracks = nextTracks,
                lastTrackPerFolder = nextFolders,
                lastPlayedRelativePath = nextLast,
                folderSortOptions = nextSorts
            )
            _state.value = nextState
            saveLocked(nextState, force = true)
        }
    }

    fun flush() {
        val snapshot = synchronized(lock) {
            lastWriteMillis = System.currentTimeMillis()
            _state.value
        }
        try {
            ioExecutor.submit { writeStateToDisk(snapshot) }.get(2000L, TimeUnit.MILLISECONDS)
        } catch (_: Exception) {
        }
    }

    fun mergeRemoteProgress(
        remoteTracks: Map<String, TrackProgress>,
        resolveLocalPath: (String) -> String?
    ): Int {
        if (remoteTracks.isEmpty()) return 0
        synchronized(lock) {
            val current = _state.value
            val updatedTracks = current.tracks.toMutableMap()
            val updatedFolderMap = current.lastTrackPerFolder.toMutableMap()
            var updatedCount = 0
            var newestMatchedPath: String? = null
            var newestMatchedUpdatedAt = 0L

            for ((remotePath, remoteProg) in remoteTracks) {
                val localPath = resolveLocalPath(remotePath) ?: continue
                val existing = updatedTracks[localPath]
                if (existing == null || remoteProg.updatedAt / 1000L > existing.updatedAt / 1000L) {
                    val mergedDuration = if (remoteProg.durationMs > 0L) {
                        remoteProg.durationMs
                    } else {
                        existing?.durationMs ?: 0L
                    }
                    val merged = TrackProgress(
                        positionMs = remoteProg.positionMs.coerceAtLeast(0L),
                        durationMs = mergedDuration,
                        isCompleted = remoteProg.isCompleted,
                        updatedAt = remoteProg.updatedAt
                    )
                    updatedTracks[localPath] = merged
                    updatedCount++

                    val localFolder = localPath.substringBeforeLast('/', "")
                    val currentFolderTrack = updatedFolderMap[localFolder]
                    val currentFolderUpdatedAt = currentFolderTrack?.let { updatedTracks[it]?.updatedAt } ?: 0L
                    if (currentFolderTrack == null || merged.updatedAt > currentFolderUpdatedAt) {
                        updatedFolderMap[localFolder] = localPath
                    }

                    if (merged.updatedAt > newestMatchedUpdatedAt) {
                        newestMatchedUpdatedAt = merged.updatedAt
                        newestMatchedPath = localPath
                    }
                }
            }

            if (updatedCount == 0) return 0

            var nextLastPlayed = current.lastPlayedRelativePath
            if (newestMatchedPath != null) {
                val existingLast = nextLastPlayed?.takeIf { resolveLocalPath(it) != null }
                val existingLastUpdatedAt = existingLast?.let { updatedTracks[it]?.updatedAt } ?: 0L
                if (existingLast == null || newestMatchedUpdatedAt > existingLastUpdatedAt) {
                    nextLastPlayed = newestMatchedPath
                }
            }

            val nextState = current.copy(
                tracks = updatedTracks,
                lastTrackPerFolder = updatedFolderMap,
                lastPlayedRelativePath = nextLastPlayed
            )
            _state.value = nextState
            saveLocked(nextState, force = true)
            return updatedCount
        }
    }

    private fun loadInternal(): PersistedProgressState {
        if (!file.exists()) return PersistedProgressState()
        return try {
            val json = JSONObject(file.readText(Charsets.UTF_8))
            val tracksObj = json.optJSONObject("tracks") ?: JSONObject()
            val tracksMap = mutableMapOf<String, TrackProgress>()
            val trackKeys = tracksObj.keys()
            while (trackKeys.hasNext()) {
                val key = trackKeys.next()
                val item = tracksObj.optJSONObject(key) ?: continue
                tracksMap[key] = TrackProgress(
                    positionMs = item.optLong("positionMs", 0L),
                    durationMs = item.optLong("durationMs", 0L),
                    isCompleted = item.optBoolean("isCompleted", false),
                    updatedAt = item.optLong("updatedAt", 0L)
                )
            }

            val folderObj = json.optJSONObject("lastTrackPerFolder") ?: JSONObject()
            val folderMap = mutableMapOf<String, String>()
            val folderKeys = folderObj.keys()
            while (folderKeys.hasNext()) {
                val key = folderKeys.next()
                folderMap[key] = folderObj.optString(key, "")
            }

            val lastPlayed = if (json.isNull("lastPlayedRelativePath")) {
                null
            } else {
                json.optString("lastPlayedRelativePath").takeIf { it.isNotEmpty() }
            }

            val sortObj = json.optJSONObject("folderSortOptions") ?: JSONObject()
            val sortMap = mutableMapOf<String, FolderSortOption>()
            val sortKeys = sortObj.keys()
            while (sortKeys.hasNext()) {
                val key = sortKeys.next()
                val item = sortObj.optJSONObject(key) ?: continue
                val fieldName = item.optString("field", SortField.NAME.name)
                val dirName = item.optString("direction", SortDirection.ASC.name)
                val field = runCatching { SortField.valueOf(fieldName) }.getOrDefault(SortField.NAME)
                val dir = runCatching { SortDirection.valueOf(dirName) }.getOrDefault(SortDirection.ASC)
                sortMap[key] = FolderSortOption(field, dir)
            }

            PersistedProgressState(
                tracks = tracksMap,
                lastTrackPerFolder = folderMap,
                lastPlayedRelativePath = lastPlayed,
                playbackRate = json.optDouble("playbackRate", 1.0).toFloat().coerceIn(0.5f, 3.0f),
                defaultSleepEpisodes = json.optInt("defaultSleepEpisodes", 3).coerceIn(1, 99),
                isSleepLocked = json.optBoolean("isSleepLocked", false),
                folderSortOptions = sortMap
            )
        } catch (_: Exception) {
            PersistedProgressState()
        }
    }

    private fun saveLocked(state: PersistedProgressState, force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastWriteMillis < minWriteIntervalMs) return
        lastWriteMillis = now
        ioExecutor.execute {
            writeStateToDisk(state)
        }
    }

    private fun writeStateToDisk(state: PersistedProgressState) {
        try {
            val root = JSONObject()
            val tracksObj = JSONObject()
            for ((k, v) in state.tracks) {
                val item = JSONObject()
                item.put("positionMs", v.positionMs)
                item.put("durationMs", v.durationMs)
                item.put("isCompleted", v.isCompleted)
                item.put("updatedAt", v.updatedAt)
                tracksObj.put(k, item)
            }
            root.put("tracks", tracksObj)

            val folderObj = JSONObject()
            for ((k, v) in state.lastTrackPerFolder) {
                folderObj.put(k, v)
            }
            root.put("lastTrackPerFolder", folderObj)

            if (state.lastPlayedRelativePath != null) {
                root.put("lastPlayedRelativePath", state.lastPlayedRelativePath)
            } else {
                root.put("lastPlayedRelativePath", JSONObject.NULL)
            }
            root.put("playbackRate", state.playbackRate.toDouble())
            root.put("defaultSleepEpisodes", state.defaultSleepEpisodes)
            root.put("isSleepLocked", state.isSleepLocked)

            val sortObj = JSONObject()
            for ((k, v) in state.folderSortOptions) {
                val item = JSONObject()
                item.put("field", v.field.name)
                item.put("direction", v.direction.name)
                sortObj.put(k, item)
            }
            root.put("folderSortOptions", sortObj)

            val tmp = File(file.parentFile, "progress.json.tmp")
            tmp.writeText(root.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(root.toString(), Charsets.UTF_8)
                tmp.delete()
            }
        } catch (_: Exception) {
            // Ignore transient write errors
        }
    }
}
