package com.quietplayer.android.data

import android.content.Context
import com.quietplayer.android.model.AudioTrack
import com.quietplayer.android.model.ListeningLogEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

class ListeningLogStore(context: Context) {
    private val file = File(context.filesDir, "listening_logs.json")
    private val lock = Any()
    private val maxEntries = 1000
    private val sessionMergeWindowMs = 10 * 60 * 1000L
    private val minWriteIntervalMs = 4000L
    private var lastWriteMillis = 0L

    private val _logs = MutableStateFlow(loadInternal())
    val logs: StateFlow<List<ListeningLogEntry>> = _logs.asStateFlow()

    private var activeLogId: String? = null
    private var deviceNameProvider: () -> String = { android.os.Build.MODEL.orEmpty().trim() }

    fun setDeviceNameProvider(provider: () -> String) {
        deviceNameProvider = provider
    }

    fun recordStartOrContinue(track: AudioTrack, positionMs: Long, durationMs: Long) {
        synchronized(lock) {
            val now = System.currentTimeMillis()
            val safePos = positionMs.coerceAtLeast(0L)
            val safeDur = durationMs.coerceAtLeast(0L)
            val currentList = _logs.value.toMutableList()
            val top = currentList.firstOrNull()

            val shouldMergeWithTop = top != null &&
                top.relativePath == track.relativePath &&
                (activeLogId == top.id || (now - top.lastUpdatedAtMillis) <= sessionMergeWindowMs)

            if (shouldMergeWithTop && top != null) {
                val devName = deviceNameProvider().trim()
                val updated = top.copy(
                    title = track.title,
                    folderPath = track.folderPath,
                    folderName = track.displayFolderName,
                    lastUpdatedAtMillis = now,
                    positionMs = safePos,
                    durationMs = if (safeDur > 0L) safeDur else top.durationMs,
                    deviceName = devName.ifEmpty { top.deviceName }
                )
                currentList[0] = updated
                activeLogId = updated.id
            } else {
                val newEntry = ListeningLogEntry(
                    id = UUID.randomUUID().toString(),
                    relativePath = track.relativePath,
                    title = track.title,
                    folderPath = track.folderPath,
                    folderName = track.displayFolderName,
                    startedAtMillis = now,
                    lastUpdatedAtMillis = now,
                    positionMs = safePos,
                    durationMs = safeDur,
                    deviceName = deviceNameProvider().trim()
                )
                currentList.add(0, newEntry)
                activeLogId = newEntry.id
            }

            val trimmed = if (currentList.size > maxEntries) currentList.take(maxEntries) else currentList
            _logs.value = trimmed
            saveLocked(trimmed, force = true)
        }
    }

    fun updateActiveProgress(
        track: AudioTrack,
        positionMs: Long,
        durationMs: Long,
        immediate: Boolean = false
    ) {
        synchronized(lock) {
            val currentList = _logs.value.toMutableList()
            val targetIdx = when {
                activeLogId != null -> currentList.indexOfFirst { it.id == activeLogId && it.relativePath == track.relativePath }
                else -> -1
            }.let { idx ->
                if (idx >= 0) idx else currentList.indexOfFirst { it.relativePath == track.relativePath }
            }
            if (targetIdx < 0) return

            val now = System.currentTimeMillis()
            val existing = currentList[targetIdx]
            val safePos = positionMs.coerceAtLeast(0L)
            val safeDur = durationMs.coerceAtLeast(0L)
            val updated = existing.copy(
                lastUpdatedAtMillis = now,
                positionMs = safePos,
                durationMs = if (safeDur > 0L) safeDur else existing.durationMs
            )

            // Keep list sorted by lastUpdatedAtMillis descending (move to top if needed)
            currentList.removeAt(targetIdx)
            currentList.add(0, updated)
            activeLogId = updated.id

            _logs.value = currentList
            saveLocked(currentList, force = immediate)
        }
    }

    fun deleteLog(id: String) {
        synchronized(lock) {
            if (activeLogId == id) {
                activeLogId = null
            }
            val next = _logs.value.filterNot { it.id == id }
            _logs.value = next
            saveLocked(next, force = true)
        }
    }

    fun clearAll() {
        synchronized(lock) {
            activeLogId = null
            _logs.value = emptyList()
            saveLocked(emptyList(), force = true)
        }
    }

    fun handleRename(oldRelativePath: String, newRelativePath: String, isDirectory: Boolean) {
        synchronized(lock) {
            val currentList = _logs.value
            var changed = false
            val updated = currentList.map { entry ->
                if (isDirectory) {
                    val oldPrefix = "$oldRelativePath/"
                    val newPrefix = "$newRelativePath/"
                    when {
                        entry.relativePath.startsWith(oldPrefix) -> {
                            changed = true
                            val newRel = newPrefix + entry.relativePath.removePrefix(oldPrefix)
                            val newFolder = newRel.substringBeforeLast('/', "")
                            val newFolderName = if (newFolder.isEmpty()) "根目录" else newFolder.substringAfterLast('/')
                            entry.copy(
                                relativePath = newRel,
                                folderPath = newFolder,
                                folderName = newFolderName
                            )
                        }
                        else -> entry
                    }
                } else if (entry.relativePath == oldRelativePath) {
                    changed = true
                    val newTitle = newRelativePath.substringAfterLast('/').substringBeforeLast('.', newRelativePath.substringAfterLast('/'))
                    entry.copy(
                        relativePath = newRelativePath,
                        title = newTitle
                    )
                } else {
                    entry
                }
            }
            if (changed) {
                _logs.value = updated
                saveLocked(updated, force = true)
            }
        }
    }

    fun flush() {
        synchronized(lock) {
            saveLocked(_logs.value, force = true)
        }
    }

    fun exportEntries(): List<ListeningLogEntry> = _logs.value

    fun mergeRemoteLogs(remoteLogs: List<ListeningLogEntry>): Int {
        if (remoteLogs.isEmpty()) return 0
        synchronized(lock) {
            val byId = LinkedHashMap<String, ListeningLogEntry>()
            for (local in _logs.value) {
                byId[local.id] = local
            }
            var changedCount = 0
            for (remote in remoteLogs) {
                if (remote.id.isBlank() || remote.relativePath.isBlank()) continue
                val existing = byId[remote.id]
                if (existing == null) {
                    byId[remote.id] = remote
                    changedCount++
                } else {
                    val newer = if (remote.lastUpdatedAtMillis > existing.lastUpdatedAtMillis) {
                        remote.copy(
                            startedAtMillis = minOf(
                                existing.startedAtMillis.takeIf { it > 0L } ?: remote.startedAtMillis,
                                remote.startedAtMillis.takeIf { it > 0L } ?: existing.startedAtMillis
                            ),
                            durationMs = if (remote.durationMs > 0L) remote.durationMs else existing.durationMs,
                            deviceName = remote.deviceName.ifBlank { existing.deviceName }
                        )
                    } else if (existing.deviceName.isBlank() && remote.deviceName.isNotBlank()) {
                        existing.copy(deviceName = remote.deviceName)
                    } else {
                        existing
                    }
                    if (newer != existing) {
                        byId[remote.id] = newer
                        changedCount++
                    }
                }
            }
            if (changedCount > 0) {
                val merged = byId.values
                    .sortedByDescending { it.lastUpdatedAtMillis }
                    .let { if (it.size > maxEntries) it.take(maxEntries) else it }
                _logs.value = merged
                saveLocked(merged, force = true)
            }
            return changedCount
        }
    }

    private fun loadInternal(): List<ListeningLogEntry> {
        if (!file.exists()) return emptyList()
        return try {
            val array = JSONArray(file.readText(Charsets.UTF_8))
            val list = ArrayList<ListeningLogEntry>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.optString("id", "")
                if (id.isEmpty()) continue
                val relPath = obj.optString("relativePath", "")
                if (relPath.isEmpty()) continue
                list.add(
                    ListeningLogEntry(
                        id = id,
                        relativePath = relPath,
                        title = obj.optString("title", relPath.substringAfterLast('/')),
                        folderPath = obj.optString("folderPath", ""),
                        folderName = obj.optString("folderName", "根目录"),
                        startedAtMillis = obj.optLong("startedAtMillis", 0L),
                        lastUpdatedAtMillis = obj.optLong("lastUpdatedAtMillis", 0L),
                        positionMs = obj.optLong("positionMs", 0L),
                        durationMs = obj.optLong("durationMs", 0L),
                        deviceName = obj.optString("deviceName", "")
                    )
                )
            }
            list.sortedByDescending { it.lastUpdatedAtMillis }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveLocked(list: List<ListeningLogEntry>, force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastWriteMillis < minWriteIntervalMs) return
        lastWriteMillis = now
        try {
            val array = JSONArray()
            for (entry in list) {
                val obj = JSONObject()
                obj.put("id", entry.id)
                obj.put("relativePath", entry.relativePath)
                obj.put("title", entry.title)
                obj.put("folderPath", entry.folderPath)
                obj.put("folderName", entry.folderName)
                obj.put("startedAtMillis", entry.startedAtMillis)
                obj.put("lastUpdatedAtMillis", entry.lastUpdatedAtMillis)
                obj.put("positionMs", entry.positionMs)
                obj.put("durationMs", entry.durationMs)
                if (entry.deviceName.isNotBlank()) {
                    obj.put("deviceName", entry.deviceName)
                }
                array.put(obj)
            }
            val tmp = File(file.parentFile, "listening_logs.json.tmp")
            tmp.writeText(array.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(array.toString(), Charsets.UTF_8)
                tmp.delete()
            }
        } catch (_: Exception) {
        }
    }
}
