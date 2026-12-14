package com.quietplayer.android.model

import java.util.Locale

object AudioFormats {
    val SUPPORTED_EXTENSIONS: Set<String> = setOf(
        "mp3", "m4a", "m4b", "wav", "flac", "aac", "ogg", "opus", "amr", "3gp", "caf", "aiff", "aif"
    )

    val COVER_FILE_NAMES: List<String> = listOf(
        "cover.jpg", "cover.jpeg", "cover.png", "cover.webp",
        "folder.jpg", "folder.jpeg", "folder.png", "folder.webp"
    )

    fun isSupportedExtension(ext: String): Boolean {
        return ext.trim().lowercase(Locale.ROOT) in SUPPORTED_EXTENSIONS
    }

    fun isCoverImageFileName(fileName: String): Boolean {
        return fileName.trim().lowercase(Locale.ROOT) in COVER_FILE_NAMES
    }

    fun extensionForMimeType(mimeType: String?): String? {
        return when (mimeType?.lowercase(Locale.ROOT)) {
            "audio/mpeg", "audio/mp3" -> "mp3"
            "audio/mp4", "audio/m4a", "audio/aac" -> "m4a"
            "audio/x-m4b", "audio/m4b" -> "m4b"
            "audio/wav", "audio/x-wav", "audio/wave" -> "wav"
            "audio/flac", "audio/x-flac" -> "flac"
            "audio/ogg", "application/ogg" -> "ogg"
            "audio/opus" -> "opus"
            "audio/amr" -> "amr"
            "audio/aiff", "audio/x-aiff" -> "aiff"
            else -> null
        }
    }
}

object NaturalOrderComparator : Comparator<String> {
    override fun compare(a: String, b: String): Int {
        var ia = 0
        var ib = 0
        val la = a.length
        val lb = b.length

        while (ia < la && ib < lb) {
            val ca = a[ia]
            val cb = b[ib]

            if (ca.isDigit() && cb.isDigit()) {
                var za = ia
                while (za < la && a[za] == '0') za++
                var zb = ib
                while (zb < lb && b[zb] == '0') zb++

                var ea = za
                while (ea < la && a[ea].isDigit()) ea++
                var eb = zb
                while (eb < lb && b[eb].isDigit()) eb++

                val lenA = ea - za
                val lenB = eb - zb
                if (lenA != lenB) return lenA.compareTo(lenB)

                for (k in 0 until lenA) {
                    val da = a[za + k]
                    val db = b[zb + k]
                    if (da != db) return da.compareTo(db)
                }

                // Longer leading zero count comes slightly after shorter
                val totalLenA = ea - ia
                val totalLenB = eb - ib
                if (totalLenA != totalLenB) return totalLenA.compareTo(totalLenB)

                ia = ea
                ib = eb
            } else {
                val laChar = ca.lowercaseChar()
                val lbChar = cb.lowercaseChar()
                if (laChar != lbChar) return laChar.compareTo(lbChar)
                ia++
                ib++
            }
        }
        return la.compareTo(lb)
    }
}

data class LibraryFolder(
    val name: String,
    val relativePath: String,
    val trackCount: Int,
    val subfolderCount: Int,
    val resumeIndex: Int? = null,
    val modifiedAt: Long = 0L
)

data class AudioTrack(
    val title: String,
    val fileName: String,
    val relativePath: String,
    val folderPath: String,
    val fileSize: Long,
    val durationMs: Long? = null,
    val modifiedAt: Long = 0L
) {
    val displayFolderName: String
        get() = if (folderPath.isEmpty()) "根目录" else folderPath.substringAfterLast('/')
}

data class TrackProgress(
    val positionMs: Long,
    val durationMs: Long,
    val isCompleted: Boolean,
    val updatedAt: Long
) {
    val ratio: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
}

sealed interface SleepTimerMode {
    data object Off : SleepTimerMode
    data class AfterEpisodes(val remaining: Int) : SleepTimerMode
    data class AfterMinutes(val endTimeMillis: Long) : SleepTimerMode

    val isActive: Boolean
        get() = this !is Off
}

data class PlaybackUiState(
    val currentTrack: AudioTrack? = null,
    val queue: List<AudioTrack> = emptyList(),
    val currentIndex: Int = 0,
    val isPlaying: Boolean = false,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackRate: Float = 1.0f,
    val sleepTimerMode: SleepTimerMode = SleepTimerMode.Off,
    val sleepRemainingSeconds: Int = 0,
    val isSleepLocked: Boolean = false,
    val statusBanner: String? = null
) {
    val canPlayPrevious: Boolean
        get() = queue.isNotEmpty() && currentIndex > 0

    val canPlayNext: Boolean
        get() = queue.isNotEmpty() && currentIndex + 1 < queue.size
}

data class TransferLogEntry(
    val id: String,
    val timestampMillis: Long,
    val message: String,
    val isError: Boolean = false
)

data class WiFiServerState(
    val isRunning: Boolean = false,
    val url: String? = null,
    val port: Int = 8080,
    val error: String? = null,
    val uploadedCount: Int = 0,
    val logs: List<TransferLogEntry> = emptyList()
)

enum class SortField(val label: String, val ascHint: String, val descHint: String) {
    NAME("名称", "A→Z / 第1→第10集", "Z→A / 第10→第1集"),
    MODIFIED_TIME("时间", "最早导入/修改在前", "最新导入/修改在前"),
    FILE_SIZE("大小", "从小到大", "从大到小"),
    DURATION("时长", "从短到长", "从长到短")
}

enum class SortDirection(val label: String, val symbol: String) {
    ASC("正序", "↑"),
    DESC("倒序", "↓")
}

data class FolderSortOption(
    val field: SortField = SortField.NAME,
    val direction: SortDirection = SortDirection.ASC
)

data class ListeningLogEntry(
    val id: String,
    val relativePath: String,
    val title: String,
    val folderPath: String,
    val folderName: String,
    val startedAtMillis: Long,
    val lastUpdatedAtMillis: Long,
    val positionMs: Long,
    val durationMs: Long,
    val deviceName: String = ""
)

data class GitHubSyncConfig(
    val owner: String = "",
    val repo: String = "",
    val branch: String = "main",
    val filePath: String = "quietplayer-sync.json",
    val token: String = "",
    val deviceName: String = "",
    val autoSyncEnabled: Boolean = true
) {
    val isConfigured: Boolean
        get() = owner.isNotBlank() && repo.isNotBlank() && token.isNotBlank() && filePath.isNotBlank()

    val repoDisplayName: String
        get() = if (owner.isNotBlank() && repo.isNotBlank()) "$owner/$repo" else ""
}

data class GitHubSyncUiState(
    val config: GitHubSyncConfig = GitHubSyncConfig(),
    val isSyncing: Boolean = false,
    val lastSyncAtMillis: Long = 0L,
    val lastResultMessage: String? = null,
    val lastError: String? = null
)

fun formatDurationMs(ms: Long): String {
    if (ms <= 0L) return "00:00"
    val totalSeconds = ms / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

fun formatCountdownSeconds(seconds: Int): String {
    val clamped = seconds.coerceAtLeast(0)
    val hours = clamped / 3600
    val minutes = (clamped % 3600) / 60
    val secs = clamped % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, secs)
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2f GB", gb)
}

fun formatRateLabel(rate: Float): String {
    val rounded = kotlin.math.round(rate * 100f) / 100f
    val text = if ((rounded * 10f) % 1f == 0f) {
        String.format(Locale.US, "%.1fx", rounded)
    } else {
        String.format(Locale.US, "%.2fx", rounded)
    }
    return text
}
