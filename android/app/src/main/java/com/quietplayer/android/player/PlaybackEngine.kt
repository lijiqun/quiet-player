package com.quietplayer.android.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.quietplayer.android.data.LibraryRepository
import com.quietplayer.android.data.ProgressStore
import com.quietplayer.android.model.AudioTrack
import com.quietplayer.android.model.PlaybackUiState
import com.quietplayer.android.model.SleepTimerMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.ceil

class PlaybackEngine(
    private val context: Context,
    private val progressStore: ProgressStore,
    private val libraryRepository: LibraryRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val exoPlayer: ExoPlayer = ExoPlayer.Builder(context)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                .build(),
            true
        )
        .setHandleAudioBecomingNoisy(true)
        .setSeekBackIncrementMs(15_000L)
        .setSeekForwardIncrementMs(30_000L)
        .setWakeMode(C.WAKE_MODE_LOCAL)
        .build()

    private val _uiState = MutableStateFlow(
        PlaybackUiState(playbackRate = progressStore.state.value.playbackRate)
    )
    val uiState: StateFlow<PlaybackUiState> = _uiState.asStateFlow()

    private var positionPollJob: Job? = null
    private var minuteSleepJob: Job? = null
    private var serviceStarted = false
    private var handledEndForTrackPath: String? = null

    init {
        exoPlayer.playbackParameters = PlaybackParameters(progressStore.state.value.playbackRate)
        exoPlayer.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _uiState.value = _uiState.value.copy(isPlaying = isPlaying)
                if (isPlaying) {
                    startPositionPolling()
                } else {
                    stopPositionPolling()
                    saveProgressNow(immediate = true)
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    val dur = exoPlayer.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: 0L
                    if (dur > 0L) {
                        _uiState.value = _uiState.value.copy(durationMs = dur)
                    }
                } else if (playbackState == Player.STATE_ENDED) {
                    handleTrackDidFinish()
                }
            }
        })
    }

    fun restoreLastPlayedIfAvailable() {
        if (_uiState.value.currentTrack != null) return
        val lastPath = progressStore.lastPlayedPath() ?: return
        val track = libraryRepository.trackAt(lastPath) ?: return
        val siblings = libraryRepository.siblingTracks(track)
        prepareQueueAndLoad(track, siblings, shouldAutoPlay = false)
    }

    fun resumeLastPlayed() {
        val current = _uiState.value.currentTrack
        if (current != null) {
            val siblings = libraryRepository.siblingTracks(current)
            playTrack(current, siblings)
            return
        }
        val lastPath = progressStore.lastPlayedPath() ?: return
        val track = libraryRepository.trackAt(lastPath) ?: return
        val siblings = libraryRepository.siblingTracks(track)
        playTrack(track, siblings)
    }

    fun playTrack(track: AudioTrack, folderTracks: List<AudioTrack>) {
        _uiState.value = _uiState.value.copy(statusBanner = null)
        prepareQueueAndLoad(track, folderTracks, shouldAutoPlay = true)
    }

    fun togglePlayPause() {
        val current = _uiState.value.currentTrack
        if (current == null) {
            resumeLastPlayed()
            return
        }
        if (exoPlayer.isPlaying) {
            pause()
        } else {
            play()
        }
    }

    fun play() {
        val track = _uiState.value.currentTrack ?: return
        ensureServiceStarted()
        exoPlayer.volume = 1.0f
        handledEndForTrackPath = null
        val dur = _uiState.value.durationMs
        if (dur > 0L && exoPlayer.currentPosition >= (dur - 500L).coerceAtLeast(0L)) {
            exoPlayer.seekTo(0L)
        }
        exoPlayer.playbackParameters = PlaybackParameters(_uiState.value.playbackRate)
        exoPlayer.play()
        _uiState.value = _uiState.value.copy(isPlaying = true, statusBanner = null)
        progressStore.setLastPlayed(track.relativePath, track.folderPath)
    }

    fun pause() {
        exoPlayer.pause()
        _uiState.value = _uiState.value.copy(isPlaying = false)
        saveProgressNow(immediate = true)
    }

    fun seekTo(positionMs: Long) {
        val dur = _uiState.value.durationMs
        val clamped = if (dur > 0L) positionMs.coerceIn(0L, dur) else positionMs.coerceAtLeast(0L)
        exoPlayer.seekTo(clamped)
        _uiState.value = _uiState.value.copy(currentPositionMs = clamped)
        saveProgressNow(immediate = true)
    }

    fun skipForward(deltaMs: Long = 30_000L) {
        seekTo(exoPlayer.currentPosition + deltaMs)
    }

    fun skipBackward(deltaMs: Long = 15_000L) {
        seekTo(exoPlayer.currentPosition - deltaMs)
    }

    fun playNext() {
        val state = _uiState.value
        if (!state.canPlayNext) return
        val nextTrack = state.queue[state.currentIndex + 1]
        _uiState.value = state.copy(statusBanner = null)
        prepareQueueAndLoad(nextTrack, state.queue, shouldAutoPlay = true)
    }

    fun playPrevious() {
        if (exoPlayer.currentPosition > 5_000L) {
            seekTo(0L)
            return
        }
        val state = _uiState.value
        if (!state.canPlayPrevious) {
            seekTo(0L)
            return
        }
        val prevTrack = state.queue[state.currentIndex - 1]
        _uiState.value = state.copy(statusBanner = null)
        prepareQueueAndLoad(prevTrack, state.queue, shouldAutoPlay = true)
    }

    fun setPlaybackRate(rate: Float) {
        val clamped = rate.coerceIn(0.5f, 3.0f)
        progressStore.setPlaybackRate(clamped)
        exoPlayer.playbackParameters = PlaybackParameters(clamped)
        _uiState.value = _uiState.value.copy(playbackRate = clamped)
    }

    fun setSleepEpisodes(count: Int) {
        val clamped = count.coerceIn(1, 99)
        stopMinuteSleepTimer()
        exoPlayer.volume = 1.0f
        progressStore.setDefaultSleepEpisodes(clamped)
        _uiState.value = _uiState.value.copy(
            sleepTimerMode = SleepTimerMode.AfterEpisodes(clamped),
            sleepRemainingSeconds = 0,
            statusBanner = null
        )
    }

    fun adjustSleepEpisodes(delta: Int) {
        val current = when (val mode = _uiState.value.sleepTimerMode) {
            is SleepTimerMode.AfterEpisodes -> mode.remaining
            else -> progressStore.state.value.defaultSleepEpisodes
        }
        setSleepEpisodes(current + delta)
    }

    fun setSleepMinutes(minutes: Int) {
        val clamped = minutes.coerceIn(1, 480)
        val endTime = System.currentTimeMillis() + clamped * 60_000L
        exoPlayer.volume = 1.0f
        _uiState.value = _uiState.value.copy(
            sleepTimerMode = SleepTimerMode.AfterMinutes(endTime),
            sleepRemainingSeconds = clamped * 60,
            statusBanner = null
        )
        startMinuteSleepTimer(endTime)
    }

    fun cancelSleepTimer() {
        stopMinuteSleepTimer()
        exoPlayer.volume = 1.0f
        _uiState.value = _uiState.value.copy(
            sleepTimerMode = SleepTimerMode.Off,
            sleepRemainingSeconds = 0
        )
    }

    fun dismissBanner() {
        _uiState.value = _uiState.value.copy(statusBanner = null)
    }

    fun refreshQueueAfterLibraryChange() {
        val current = _uiState.value.currentTrack ?: return
        val refreshed = libraryRepository.trackAt(current.relativePath)
        if (refreshed != null) {
            val siblings = libraryRepository.siblingTracks(refreshed)
            val effectiveQueue = siblings.ifEmpty { listOf(refreshed) }
            val idx = effectiveQueue.indexOfFirst { it.relativePath == refreshed.relativePath }.coerceAtLeast(0)
            _uiState.value = _uiState.value.copy(
                currentTrack = effectiveQueue[idx],
                queue = effectiveQueue,
                currentIndex = idx
            )
        } else {
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            _uiState.value = _uiState.value.copy(
                currentTrack = null,
                queue = emptyList(),
                currentIndex = 0,
                isPlaying = false,
                currentPositionMs = 0L,
                durationMs = 0L
            )
        }
    }

    fun saveProgressNow(immediate: Boolean = true) {
        val track = _uiState.value.currentTrack ?: return
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
        val dur = _uiState.value.durationMs
        val completed = dur > 0L && pos >= (dur - 2000L).coerceAtLeast(0L)
        progressStore.updateProgress(
            relativePath = track.relativePath,
            folderPath = track.folderPath,
            positionMs = pos,
            durationMs = dur,
            isCompleted = completed,
            immediate = immediate
        )
    }

    private fun prepareQueueAndLoad(
        track: AudioTrack,
        folderTracks: List<AudioTrack>,
        shouldAutoPlay: Boolean
    ) {
        saveProgressNow(immediate = true)
        val file = libraryRepository.resolveSafeFile(track.relativePath) ?: return
        if (!file.exists()) return

        val effectiveQueue = folderTracks.ifEmpty { listOf(track) }
        val foundIndex = effectiveQueue.indexOfFirst { it.relativePath == track.relativePath }
        val finalQueue = if (foundIndex >= 0) effectiveQueue else listOf(track)
        val finalIndex = if (foundIndex >= 0) foundIndex else 0

        val saved = progressStore.progressFor(track.relativePath)
        val knownDuration = saved?.durationMs?.takeIf { it > 0L } ?: track.durationMs ?: 0L
        var resumePos = 0L
        if (saved != null && !saved.isCompleted) {
            if (saved.durationMs <= 0L || saved.positionMs < (saved.durationMs - 3000L).coerceAtLeast(0L)) {
                resumePos = saved.positionMs
            }
        }

        handledEndForTrackPath = null
        val mediaItem = MediaItem.Builder()
            .setUri(Uri.fromFile(file))
            .setMediaId(track.relativePath)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setAlbumTitle(track.displayFolderName)
                    .build()
            )
            .build()

        exoPlayer.stop()
        exoPlayer.setMediaItem(mediaItem, resumePos)
        exoPlayer.playbackParameters = PlaybackParameters(_uiState.value.playbackRate)
        exoPlayer.prepare()

        _uiState.value = _uiState.value.copy(
            currentTrack = track,
            queue = finalQueue,
            currentIndex = finalIndex,
            currentPositionMs = resumePos,
            durationMs = knownDuration
        )

        if (shouldAutoPlay) {
            play()
        } else {
            exoPlayer.pause()
            _uiState.value = _uiState.value.copy(isPlaying = false)
        }
    }

    private fun handleTrackDidFinish() {
        val state = _uiState.value
        val finished = state.currentTrack ?: return
        if (handledEndForTrackPath == finished.relativePath) return
        handledEndForTrackPath = finished.relativePath

        val finalDuration = state.durationMs.takeIf { it > 0L } ?: exoPlayer.currentPosition.coerceAtLeast(0L)
        progressStore.markCompleted(finished.relativePath, finished.folderPath, finalDuration)

        when (val mode = state.sleepTimerMode) {
            is SleepTimerMode.AfterEpisodes -> {
                if (mode.remaining <= 1) {
                    _uiState.value = _uiState.value.copy(
                        sleepTimerMode = SleepTimerMode.Off,
                        sleepRemainingSeconds = 0
                    )
                    if (state.canPlayNext) {
                        val nextTrack = state.queue[state.currentIndex + 1]
                        progressStore.updateProgress(
                            relativePath = nextTrack.relativePath,
                            folderPath = nextTrack.folderPath,
                            positionMs = 0L,
                            durationMs = nextTrack.durationMs ?: 0L,
                            isCompleted = false,
                            immediate = true
                        )
                        prepareQueueAndLoad(nextTrack, state.queue, shouldAutoPlay = false)
                    } else {
                        exoPlayer.pause()
                        _uiState.value = _uiState.value.copy(
                            isPlaying = false,
                            currentPositionMs = finalDuration
                        )
                    }
                    _uiState.value = _uiState.value.copy(statusBanner = "已完成定时播放，已自动停止")
                } else {
                    val nextRemaining = mode.remaining - 1
                    _uiState.value = _uiState.value.copy(
                        sleepTimerMode = SleepTimerMode.AfterEpisodes(nextRemaining)
                    )
                    if (state.canPlayNext) {
                        val nextTrack = state.queue[state.currentIndex + 1]
                        prepareQueueAndLoad(nextTrack, state.queue, shouldAutoPlay = true)
                    } else {
                        exoPlayer.pause()
                        _uiState.value = _uiState.value.copy(
                            sleepTimerMode = SleepTimerMode.Off,
                            isPlaying = false,
                            currentPositionMs = finalDuration,
                            statusBanner = "已播完最后一集，已自动停止"
                        )
                    }
                }
            }

            SleepTimerMode.Off, is SleepTimerMode.AfterMinutes -> {
                if (state.canPlayNext) {
                    val nextTrack = state.queue[state.currentIndex + 1]
                    prepareQueueAndLoad(nextTrack, state.queue, shouldAutoPlay = true)
                } else {
                    exoPlayer.pause()
                    if (mode is SleepTimerMode.AfterMinutes) {
                        cancelSleepTimer()
                    }
                    _uiState.value = _uiState.value.copy(
                        isPlaying = false,
                        currentPositionMs = finalDuration
                    )
                }
            }
        }
    }

    private fun startPositionPolling() {
        if (positionPollJob?.isActive == true) return
        positionPollJob = scope.launch {
            while (isActive) {
                val track = _uiState.value.currentTrack
                if (track != null && exoPlayer.isPlaying) {
                    val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                    val dur = exoPlayer.duration.takeIf { it > 0L && it != C.TIME_UNSET }
                        ?: _uiState.value.durationMs
                    _uiState.value = _uiState.value.copy(
                        currentPositionMs = pos,
                        durationMs = dur
                    )
                    progressStore.updateProgress(
                        relativePath = track.relativePath,
                        folderPath = track.folderPath,
                        positionMs = pos,
                        durationMs = dur,
                        isCompleted = false,
                        immediate = false
                    )
                }
                delay(500L)
            }
        }
    }

    private fun stopPositionPolling() {
        positionPollJob?.cancel()
        positionPollJob = null
    }

    private fun startMinuteSleepTimer(endTimeMillis: Long) {
        stopMinuteSleepTimer()
        minuteSleepJob = scope.launch {
            while (isActive) {
                val remainingMs = endTimeMillis - System.currentTimeMillis()
                if (remainingMs <= 0L) {
                    _uiState.value = _uiState.value.copy(
                        sleepTimerMode = SleepTimerMode.Off,
                        sleepRemainingSeconds = 0,
                        statusBanner = "睡眠定时结束，已自动停止"
                    )
                    pause()
                    exoPlayer.volume = 1.0f
                    break
                }
                val remSec = ceil(remainingMs / 1000.0).toInt().coerceAtLeast(0)
                _uiState.value = _uiState.value.copy(sleepRemainingSeconds = remSec)
                if (remainingMs <= 2000L && exoPlayer.isPlaying) {
                    exoPlayer.volume = (remainingMs.toFloat() / 2000f).coerceIn(0.05f, 1.0f)
                } else {
                    exoPlayer.volume = 1.0f
                }
                delay(400L)
            }
        }
    }

    private fun stopMinuteSleepTimer() {
        minuteSleepJob?.cancel()
        minuteSleepJob = null
    }

    private fun ensureServiceStarted() {
        if (serviceStarted) return
        try {
            context.startService(Intent(context, PlaybackService::class.java))
            serviceStarted = true
        } catch (_: Exception) {
        }
    }
}
