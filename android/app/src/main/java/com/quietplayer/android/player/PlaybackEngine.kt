package com.quietplayer.android.player

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.quietplayer.android.data.LibraryRepository
import com.quietplayer.android.data.ListeningLogStore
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
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import kotlin.math.ceil

class PlaybackEngine(
    private val context: Context,
    private val progressStore: ProgressStore,
    private val libraryRepository: LibraryRepository,
    private val listeningLogStore: ListeningLogStore? = null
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
        PlaybackUiState(
            playbackRate = progressStore.state.value.playbackRate,
            isSleepLocked = progressStore.state.value.isSleepLocked,
            statusBanner = if (progressStore.state.value.isSleepLocked) {
                "上次已按睡眠定时停止，请使用系统解锁继续播放"
            } else {
                null
            }
        )
    )
    val uiState: StateFlow<PlaybackUiState> = _uiState.asStateFlow()

    private val artworkBytes: ByteArray by lazy { renderDefaultCoverPngBytes() }

    private var positionPollJob: Job? = null
    private var minuteSleepJob: Job? = null
    private var artworkLoadJob: Job? = null
    private var serviceStarted = false
    private var isPreparingTrack = false
    private var hasUnsavedPlayback = false
    private var handledEndForTrackPath: String? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    var onAutoSyncTrigger: ((force: Boolean) -> Unit)? = null

    init {
        exoPlayer.playbackParameters = PlaybackParameters(progressStore.state.value.playbackRate)
        exoPlayer.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying && isSleepLocked()) {
                    exoPlayer.pause()
                    _uiState.value = _uiState.value.copy(
                        isPlaying = false,
                        statusBanner = _uiState.value.statusBanner ?: "上次已按睡眠定时停止，请使用系统解锁继续播放"
                    )
                    return
                }
                _uiState.value = _uiState.value.copy(isPlaying = isPlaying)
                if (isPlaying) {
                    hasUnsavedPlayback = true
                    startPositionPolling()
                } else {
                    stopPositionPolling()
                    if (!isPreparingTrack) {
                        saveProgressNow(immediate = true)
                    }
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
        scope.launch {
            libraryRepository.libraryVersion.drop(1).collect {
                val current = _uiState.value.currentTrack ?: return@collect
                refreshCurrentTrackArtwork(current.relativePath)
            }
        }
    }

    fun isSleepLocked(): Boolean = _uiState.value.isSleepLocked

    fun unlockSleepLock() {
        progressStore.setSleepLocked(false)
        _uiState.value = _uiState.value.copy(
            isSleepLocked = false,
            statusBanner = null
        )
    }

    fun notifySleepLockedFromExternal() {
        _uiState.value = _uiState.value.copy(
            isPlaying = false,
            statusBanner = _uiState.value.statusBanner ?: "睡眠定时已停止，请完成系统解锁后继续播放"
        )
    }

    fun connectMediaSessionController() {
        if (mediaController != null || controllerFuture != null) return
        try {
            val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            val future = MediaController.Builder(context, token).buildAsync()
            controllerFuture = future
            future.addListener({
                try {
                    mediaController = future.get()
                } catch (_: Exception) {
                    controllerFuture = null
                }
            }, ContextCompat.getMainExecutor(context))
        } catch (_: Exception) {
            controllerFuture = null
        }
    }

    fun restoreLastPlayedIfAvailable() {
        if (_uiState.value.currentTrack != null) return
        val lastPath = progressStore.lastPlayedPath() ?: return
        val track = libraryRepository.trackAt(lastPath) ?: return
        val siblings = libraryRepository.siblingTracks(track)
        prepareQueueAndLoad(track, siblings, shouldAutoPlay = false, savePrevious = false)
    }

    fun syncFromUpdatedProgress() {
        scope.launch {
            if (exoPlayer.isPlaying) return@launch
            val current = _uiState.value.currentTrack
            if (current == null) {
                restoreLastPlayedIfAvailable()
                return@launch
            }
            val latestPath = progressStore.lastPlayedPath()
            if (latestPath != null && latestPath != current.relativePath) {
                val latestTrack = libraryRepository.trackAt(latestPath)
                if (latestTrack != null) {
                    if (progressStore.isTrackMoreRecent(latestPath, current.relativePath)) {
                        val siblings = libraryRepository.siblingTracks(latestTrack)
                        prepareQueueAndLoad(latestTrack, siblings, shouldAutoPlay = false, savePrevious = false)
                        return@launch
                    }
                }
            }
            val saved = progressStore.progressFor(current.relativePath) ?: return@launch
            if (!saved.isCompleted && kotlin.math.abs(saved.positionMs - exoPlayer.currentPosition) >= 2000L) {
                val dur = saved.durationMs.takeIf { it > 0L } ?: _uiState.value.durationMs
                val clamped = if (dur > 0L) saved.positionMs.coerceIn(0L, dur) else saved.positionMs.coerceAtLeast(0L)
                exoPlayer.seekTo(clamped)
                _uiState.value = _uiState.value.copy(
                    currentPositionMs = clamped,
                    durationMs = dur
                )
            }
        }
    }

    fun resumeLastPlayed() {
        if (isSleepLocked()) {
            notifySleepLockedFromExternal()
            return
        }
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
        if (isSleepLocked()) {
            notifySleepLockedFromExternal()
            return
        }
        _uiState.value = _uiState.value.copy(statusBanner = null)
        prepareQueueAndLoad(track, folderTracks, shouldAutoPlay = true)
    }

    fun playTrackAtPosition(track: AudioTrack, folderTracks: List<AudioTrack>, startPositionMs: Long) {
        if (isSleepLocked()) {
            notifySleepLockedFromExternal()
            return
        }
        _uiState.value = _uiState.value.copy(statusBanner = null)
        prepareQueueAndLoad(
            track = track,
            folderTracks = folderTracks,
            shouldAutoPlay = true,
            explicitPositionMs = startPositionMs.coerceAtLeast(0L)
        )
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
        if (isSleepLocked()) {
            notifySleepLockedFromExternal()
            return
        }
        val track = _uiState.value.currentTrack ?: return
        ensureServiceStarted()
        connectMediaSessionController()
        exoPlayer.volume = 1.0f
        handledEndForTrackPath = null
        val dur = _uiState.value.durationMs
        if (dur > 0L && exoPlayer.currentPosition >= (dur - 500L).coerceAtLeast(0L)) {
            exoPlayer.seekTo(0L)
        }
        exoPlayer.playbackParameters = PlaybackParameters(_uiState.value.playbackRate)
        exoPlayer.play()
        hasUnsavedPlayback = true
        _uiState.value = _uiState.value.copy(isPlaying = true, statusBanner = null)
        progressStore.setLastPlayed(track.relativePath, track.folderPath)
        listeningLogStore?.recordStartOrContinue(
            track = track,
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
            durationMs = _uiState.value.durationMs
        )
    }

    fun pause(triggerSync: Boolean = true) {
        val shouldPersist = exoPlayer.isPlaying || hasUnsavedPlayback
        exoPlayer.pause()
        _uiState.value = _uiState.value.copy(isPlaying = false)
        if (shouldPersist) {
            saveProgressNow(immediate = true, force = true)
            if (triggerSync && _uiState.value.currentTrack != null) {
                onAutoSyncTrigger?.invoke(false)
            }
        }
    }

    fun seekTo(positionMs: Long) {
        val dur = _uiState.value.durationMs
        val clamped = if (dur > 0L) positionMs.coerceIn(0L, dur) else positionMs.coerceAtLeast(0L)
        exoPlayer.seekTo(clamped)
        _uiState.value = _uiState.value.copy(currentPositionMs = clamped)
        saveProgressNow(immediate = true, force = true)
    }

    fun skipForward(deltaMs: Long = 30_000L) {
        seekTo(exoPlayer.currentPosition + deltaMs)
    }

    fun skipBackward(deltaMs: Long = 15_000L) {
        seekTo(exoPlayer.currentPosition - deltaMs)
    }

    fun playNext() {
        if (isSleepLocked()) {
            notifySleepLockedFromExternal()
            return
        }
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
        if (isSleepLocked()) {
            notifySleepLockedFromExternal()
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
            statusBanner = if (isSleepLocked()) _uiState.value.statusBanner else null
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
            statusBanner = if (isSleepLocked()) _uiState.value.statusBanner else null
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
            progressStore.setSleepLocked(false)
            _uiState.value = _uiState.value.copy(
                currentTrack = null,
                queue = emptyList(),
                currentIndex = 0,
                isPlaying = false,
                currentPositionMs = 0L,
                durationMs = 0L,
                isSleepLocked = false
            )
        }
    }

    fun saveProgressNow(immediate: Boolean = true, force: Boolean = false) {
        if (!force && !exoPlayer.isPlaying && !hasUnsavedPlayback) return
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
        listeningLogStore?.updateActiveProgress(
            track = track,
            positionMs = pos,
            durationMs = dur,
            immediate = immediate
        )
        if (!exoPlayer.isPlaying) {
            hasUnsavedPlayback = false
        }
    }

    private fun prepareQueueAndLoad(
        track: AudioTrack,
        folderTracks: List<AudioTrack>,
        shouldAutoPlay: Boolean,
        explicitPositionMs: Long? = null,
        savePrevious: Boolean = true
    ) {
        if (savePrevious) {
            saveProgressNow(immediate = true)
        }
        val file = libraryRepository.resolveSafeFile(track.relativePath) ?: return
        if (!file.exists()) return

        val effectiveQueue = folderTracks.ifEmpty { listOf(track) }
        val foundIndex = effectiveQueue.indexOfFirst { it.relativePath == track.relativePath }
        val finalQueue = if (foundIndex >= 0) effectiveQueue else listOf(track)
        val finalIndex = if (foundIndex >= 0) foundIndex else 0

        val saved = progressStore.progressFor(track.relativePath)
        val knownDuration = saved?.durationMs?.takeIf { it > 0L } ?: track.durationMs ?: 0L
        var resumePos = 0L
        if (explicitPositionMs != null) {
            resumePos = if (knownDuration > 0L) explicitPositionMs.coerceIn(0L, knownDuration) else explicitPositionMs.coerceAtLeast(0L)
        } else if (saved != null && !saved.isCompleted) {
            if (saved.durationMs <= 0L || saved.positionMs < (saved.durationMs - 3000L).coerceAtLeast(0L)) {
                resumePos = saved.positionMs
            }
        }

        val (coverHit, cachedCoverBytes) = libraryRepository.getCachedTrackCoverBytes(track.relativePath)
        val initialArtwork = cachedCoverBytes ?: artworkBytes

        handledEndForTrackPath = null
        val mediaItem = MediaItem.Builder()
            .setUri(Uri.fromFile(file))
            .setMediaId(track.relativePath)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setDisplayTitle(track.title)
                    .setArtist(track.displayFolderName)
                    .setAlbumTitle(track.displayFolderName)
                    .setArtworkData(initialArtwork, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                    .build()
            )
            .build()

        isPreparingTrack = true
        try {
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
                hasUnsavedPlayback = false
                _uiState.value = _uiState.value.copy(isPlaying = false)
            }
        } finally {
            isPreparingTrack = false
        }

        if (!coverHit) {
            refreshCurrentTrackArtwork(track.relativePath)
        } else {
            artworkLoadJob?.cancel()
            artworkLoadJob = null
        }
    }

    private fun refreshCurrentTrackArtwork(trackRelativePath: String) {
        artworkLoadJob?.cancel()
        artworkLoadJob = scope.launch {
            val resolvedBytes = libraryRepository.loadTrackCoverArtworkBytes(trackRelativePath) ?: artworkBytes
            if (_uiState.value.currentTrack?.relativePath != trackRelativePath) return@launch
            if (exoPlayer.mediaItemCount <= 0) return@launch
            val idx = exoPlayer.currentMediaItemIndex
            if (idx !in 0 until exoPlayer.mediaItemCount) return@launch
            val existing = exoPlayer.getMediaItemAt(idx)
            if (existing.mediaId != trackRelativePath) return@launch
            if (existing.mediaMetadata.artworkData.contentEquals(resolvedBytes)) return@launch
            val updatedMetadata = existing.mediaMetadata.buildUpon()
                .setArtworkData(resolvedBytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                .build()
            val updatedItem = existing.buildUpon()
                .setMediaMetadata(updatedMetadata)
                .build()
            exoPlayer.replaceMediaItem(idx, updatedItem)
        }
    }

    private fun recordAdvanceToNextTrack(nextTrack: AudioTrack, finishedAt: Long, resetToStart: Boolean) {
        val existingNext = progressStore.progressFor(nextTrack.relativePath)
        val nextResumePos = if (resetToStart) {
            0L
        } else if (existingNext != null && !existingNext.isCompleted &&
            (existingNext.durationMs <= 0L || existingNext.positionMs < (existingNext.durationMs - 3000L).coerceAtLeast(0L))
        ) {
            existingNext.positionMs
        } else {
            0L
        }
        val knownDur = existingNext?.durationMs?.takeIf { it > 0L } ?: (nextTrack.durationMs ?: 0L)
        progressStore.updateProgress(
            relativePath = nextTrack.relativePath,
            folderPath = nextTrack.folderPath,
            positionMs = nextResumePos,
            durationMs = knownDur,
            isCompleted = false,
            immediate = true,
            minUpdatedAtMs = finishedAt + 1000L
        )
    }

    private fun handleTrackDidFinish() {
        val state = _uiState.value
        val finished = state.currentTrack ?: return
        if (handledEndForTrackPath == finished.relativePath) return
        handledEndForTrackPath = finished.relativePath

        val finalDuration = state.durationMs.takeIf { it > 0L } ?: exoPlayer.currentPosition.coerceAtLeast(0L)
        val finishedAt = progressStore.markCompleted(finished.relativePath, finished.folderPath, finalDuration)
        hasUnsavedPlayback = false
        listeningLogStore?.updateActiveProgress(
            track = finished,
            positionMs = finalDuration,
            durationMs = finalDuration,
            immediate = true
        )

        when (val mode = state.sleepTimerMode) {
            is SleepTimerMode.AfterEpisodes -> {
                if (mode.remaining <= 1) {
                    _uiState.value = _uiState.value.copy(
                        sleepTimerMode = SleepTimerMode.Off,
                        sleepRemainingSeconds = 0
                    )
                    if (state.canPlayNext) {
                        val nextTrack = state.queue[state.currentIndex + 1]
                        recordAdvanceToNextTrack(nextTrack, finishedAt, resetToStart = true)
                        prepareQueueAndLoad(nextTrack, state.queue, shouldAutoPlay = false, savePrevious = false)
                    } else {
                        exoPlayer.pause()
                        _uiState.value = _uiState.value.copy(
                            isPlaying = false,
                            currentPositionMs = finalDuration
                        )
                    }
                    progressStore.setSleepLocked(true)
                    _uiState.value = _uiState.value.copy(
                        isSleepLocked = true,
                        statusBanner = "已播完设定集数并定位到下一集，请使用系统解锁继续播放"
                    )
                    onAutoSyncTrigger?.invoke(true)
                } else {
                    val nextRemaining = mode.remaining - 1
                    _uiState.value = _uiState.value.copy(
                        sleepTimerMode = SleepTimerMode.AfterEpisodes(nextRemaining)
                    )
                    if (state.canPlayNext) {
                        val nextTrack = state.queue[state.currentIndex + 1]
                        recordAdvanceToNextTrack(nextTrack, finishedAt, resetToStart = false)
                        prepareQueueAndLoad(nextTrack, state.queue, shouldAutoPlay = true, savePrevious = false)
                        onAutoSyncTrigger?.invoke(false)
                    } else {
                        exoPlayer.pause()
                        progressStore.setSleepLocked(true)
                        _uiState.value = _uiState.value.copy(
                            sleepTimerMode = SleepTimerMode.Off,
                            isPlaying = false,
                            currentPositionMs = finalDuration,
                            isSleepLocked = true,
                            statusBanner = "已播完最后一集并停止，请使用系统解锁继续播放"
                        )
                        onAutoSyncTrigger?.invoke(true)
                    }
                }
            }

            SleepTimerMode.Off, is SleepTimerMode.AfterMinutes -> {
                if (state.canPlayNext) {
                    val nextTrack = state.queue[state.currentIndex + 1]
                    recordAdvanceToNextTrack(nextTrack, finishedAt, resetToStart = false)
                    prepareQueueAndLoad(nextTrack, state.queue, shouldAutoPlay = true, savePrevious = false)
                    onAutoSyncTrigger?.invoke(false)
                } else {
                    exoPlayer.pause()
                    if (mode is SleepTimerMode.AfterMinutes) {
                        cancelSleepTimer()
                    }
                    _uiState.value = _uiState.value.copy(
                        isPlaying = false,
                        currentPositionMs = finalDuration
                    )
                    onAutoSyncTrigger?.invoke(false)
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
                    listeningLogStore?.updateActiveProgress(
                        track = track,
                        positionMs = pos,
                        durationMs = dur,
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
                    pause(triggerSync = false)
                    exoPlayer.volume = 1.0f
                    progressStore.setSleepLocked(true)
                    _uiState.value = _uiState.value.copy(
                        sleepTimerMode = SleepTimerMode.Off,
                        sleepRemainingSeconds = 0,
                        isSleepLocked = true,
                        statusBanner = "睡眠定时结束已自动停止，请使用系统解锁继续播放"
                    )
                    onAutoSyncTrigger?.invoke(true)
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

    fun shutdownForExit() {
        artworkLoadJob?.cancel()
        artworkLoadJob = null
        stopMinuteSleepTimer()
        stopPositionPolling()
        if (_uiState.value.currentTrack != null) {
            saveProgressNow(immediate = true)
        }
        try {
            exoPlayer.pause()
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
        } catch (_: Exception) {
        }
        hasUnsavedPlayback = false
        controllerFuture?.let { future ->
            try {
                MediaController.releaseFuture(future)
            } catch (_: Exception) {
            }
        }
        controllerFuture = null
        mediaController = null
        try {
            context.stopService(Intent(context, PlaybackService::class.java))
        } catch (_: Exception) {
        }
        serviceStarted = false
        _uiState.value = _uiState.value.copy(isPlaying = false)
    }

    private fun ensureServiceStarted() {
        if (serviceStarted) return
        try {
            context.startService(Intent(context, PlaybackService::class.java))
            serviceStarted = true
        } catch (_: Exception) {
        }
    }

    private fun renderDefaultCoverPngBytes(): ByteArray {
        val size = 256
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, size.toFloat(), size.toFloat(),
                0xFF1E2B4D.toInt(), 0xFF2C4678.toInt(),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), bgPaint)

        val moonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFE6C48A.toInt()
            style = Paint.Style.FILL
        }
        val cx = size * 0.44f
        val cy = size * 0.45f
        val r = size * 0.22f
        val outer = Path().apply { addCircle(cx, cy, r, Path.Direction.CW) }
        val inner = Path().apply { addCircle(cx + r * 0.46f, cy - r * 0.28f, r * 0.85f, Path.Direction.CW) }
        outer.op(inner, Path.Op.DIFFERENCE)
        canvas.drawPath(outer, moonPaint)

        val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFE6C48A.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 5f
            strokeCap = Paint.Cap.ROUND
        }
        val acx = size * 0.48f
        val acy = size * 0.48f
        for (rad in floatArrayOf(size * 0.14f, size * 0.21f, size * 0.28f)) {
            canvas.drawArc(RectF(acx - rad, acy - rad, acx + rad, acy + rad), -52f, 72f, false, arcPaint)
        }

        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        bmp.recycle()
        return out.toByteArray()
    }
}
