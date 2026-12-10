package com.quietplayer.android.data

import android.content.Context
import com.quietplayer.android.model.TrackProgress
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File

data class PersistedProgressState(
    val tracks: Map<String, TrackProgress> = emptyMap(),
    val lastTrackPerFolder: Map<String, String> = emptyMap(),
    val lastPlayedRelativePath: String? = null,
    val playbackRate: Float = 1.0f,
    val defaultSleepEpisodes: Int = 3,
    val isSleepLocked: Boolean = false
)

class ProgressStore(context: Context) {
    private val file = File(context.filesDir, "progress.json")
    private val lock = Any()
    private var lastWriteMillis = 0L
    private val minWriteIntervalMs = 4000L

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

    fun handleRename(oldRelativePath: String, newRelativePath: String, isDirectory: Boolean) {
        synchronized(lock) {
            val current = _state.value
            val updatedTracks = mutableMapOf<String, TrackProgress>()
            val updatedFolders = mutableMapOf<String, String>()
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
                if (updatedLast == oldRelativePath) {
                    updatedLast = newRelativePath
                }
            }

            val nextState = current.copy(
                tracks = updatedTracks,
                lastTrackPerFolder = updatedFolders,
                lastPlayedRelativePath = updatedLast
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
            val nextLast: String?

            if (isDirectory) {
                val prefix = "$relativePath/"
                nextTracks = current.tracks.filterKeys { !it.startsWith(prefix) }
                nextFolders = current.lastTrackPerFolder.filter { (k, v) ->
                    k != relativePath && !k.startsWith(prefix) && !v.startsWith(prefix)
                }
                nextLast = current.lastPlayedRelativePath?.takeUnless { it.startsWith(prefix) }
            } else {
                nextTracks = current.tracks.filterKeys { it != relativePath }
                nextFolders = current.lastTrackPerFolder.filterValues { it != relativePath }
                nextLast = current.lastPlayedRelativePath?.takeUnless { it == relativePath }
            }

            val nextState = current.copy(
                tracks = nextTracks,
                lastTrackPerFolder = nextFolders,
                lastPlayedRelativePath = nextLast
            )
            _state.value = nextState
            saveLocked(nextState, force = true)
        }
    }

    fun flush() {
        synchronized(lock) {
            saveLocked(_state.value, force = true)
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

            PersistedProgressState(
                tracks = tracksMap,
                lastTrackPerFolder = folderMap,
                lastPlayedRelativePath = lastPlayed,
                playbackRate = json.optDouble("playbackRate", 1.0).toFloat().coerceIn(0.5f, 3.0f),
                defaultSleepEpisodes = json.optInt("defaultSleepEpisodes", 3).coerceIn(1, 99),
                isSleepLocked = json.optBoolean("isSleepLocked", false)
            )
        } catch (_: Exception) {
            PersistedProgressState()
        }
    }

    private fun saveLocked(state: PersistedProgressState, force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastWriteMillis < minWriteIntervalMs) return
        lastWriteMillis = now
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
