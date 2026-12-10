package com.quietplayer.android

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quietplayer.android.model.AudioTrack
import com.quietplayer.android.ui.screens.LibraryPane
import com.quietplayer.android.ui.screens.MiniPlayerBar
import com.quietplayer.android.ui.screens.PlaybackSpeedSheet
import com.quietplayer.android.ui.screens.PlayerPane
import com.quietplayer.android.ui.screens.QueueSheet
import com.quietplayer.android.ui.screens.SleepTimerSheet
import com.quietplayer.android.ui.screens.WiFiTransferScreen
import com.quietplayer.android.ui.theme.QpColors
import com.quietplayer.android.ui.theme.QuietPlayerTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val app: QuietPlayerApplication
        get() = application as QuietPlayerApplication

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )
        super.onCreate(savedInstanceState)

        setContent {
            QuietPlayerTheme {
                QuietPlayerRoot(app = app)
            }
        }
    }

    override fun onPause() {
        super.onPause()
        app.playbackEngine.saveProgressNow(immediate = true)
        app.progressStore.flush()
    }

    override fun onStop() {
        super.onStop()
        app.playbackEngine.saveProgressNow(immediate = true)
        app.progressStore.flush()
    }
}

@Composable
private fun QuietPlayerRoot(app: QuietPlayerApplication) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val progressState by app.progressStore.state.collectAsStateWithLifecycle()
    val libraryVersion by app.libraryRepository.libraryVersion.collectAsStateWithLifecycle()
    val cachedDurations by app.libraryRepository.cachedDurations.collectAsStateWithLifecycle()
    val playbackState by app.playbackEngine.uiState.collectAsStateWithLifecycle()
    val serverState by app.wifiTransferServer.state.collectAsStateWithLifecycle()

    var currentFolderPath by rememberSaveable { mutableStateOf("") }
    var showMobilePlayer by rememberSaveable { mutableStateOf(false) }
    var showWiFiTransfer by rememberSaveable { mutableStateOf(false) }
    var showSleepSheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var alertMessage by remember { mutableStateOf<String?>(null) }

    // Request POST_NOTIFICATIONS on Android 13+ once
    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { }
    )
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                app,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // Refresh playback queue when library changes
    LaunchedEffect(libraryVersion) {
        app.playbackEngine.refreshQueueAfterLibraryChange()
    }

    val listing = remember(currentFolderPath, libraryVersion, progressState, cachedDurations) {
        app.libraryRepository.listContents(currentFolderPath)
    }

    LaunchedEffect(listing.tracks) {
        app.libraryRepository.ensureDurationsLoaded(listing.tracks)
    }

    val resumeTrack: AudioTrack? = remember(currentFolderPath, listing, progressState, libraryVersion) {
        if (currentFolderPath.isEmpty()) {
            progressState.lastPlayedRelativePath?.let { app.libraryRepository.trackAt(it) }
        } else {
            val lastInFolder = progressState.lastTrackPerFolder[currentFolderPath]
            listing.tracks.firstOrNull { it.relativePath == lastInFolder }
        }
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val res = app.libraryRepository.importAudioUris(uris, currentFolderPath)
                val msg = if (res.errors.isEmpty()) {
                    "已成功导入 ${res.importedCount} 个音频文件"
                } else {
                    "成功导入 ${res.importedCount} 个；部分跳过：${res.errors.take(2).joinToString("；")}"
                }
                snackbarHostState.showSnackbar(msg)
            }
        }
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            scope.launch {
                val res = app.libraryRepository.importFolderTree(treeUri, currentFolderPath)
                val msg = if (res.errors.isEmpty()) {
                    "已导入文件夹内 ${res.importedCount} 个音频文件"
                } else {
                    "已导入 ${res.importedCount} 个；部分失败：${res.errors.take(2).joinToString("；")}"
                }
                snackbarHostState.showSnackbar(msg)
            }
        }
    }

    BackHandler(enabled = showWiFiTransfer || showMobilePlayer || currentFolderPath.isNotEmpty()) {
        when {
            showWiFiTransfer -> showWiFiTransfer = false
            showMobilePlayer -> showMobilePlayer = false
            currentFolderPath.isNotEmpty() -> {
                currentFolderPath = currentFolderPath.substringBeforeLast('/', "")
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(QpColors.BgParchment)
            .systemBarsPadding()
    ) {
        if (showWiFiTransfer) {
            WiFiTransferScreen(
                serverState = serverState,
                onStartServer = { app.wifiTransferServer.start() },
                onStopServer = { app.wifiTransferServer.stop() },
                onBack = { showWiFiTransfer = false }
            )
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isTabletWide = maxWidth >= 720.dp

                if (isTabletWide) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        LibraryPane(
                            currentFolderPath = currentFolderPath,
                            listing = listing,
                            progressState = progressState,
                            cachedDurations = cachedDurations,
                            playbackState = playbackState,
                            resumeTrack = resumeTrack,
                            hasBottomMiniBar = false,
                            onNavigateBack = {
                                currentFolderPath = currentFolderPath.substringBeforeLast('/', "")
                            },
                            onOpenFolder = { path -> currentFolderPath = path },
                            onPlayTrack = { track, tracks ->
                                val siblings = if (track.folderPath == currentFolderPath && tracks.isNotEmpty()) {
                                    tracks
                                } else {
                                    app.libraryRepository.siblingTracks(track)
                                }
                                app.playbackEngine.playTrack(track, siblings)
                            },
                            onTogglePlayPause = { app.playbackEngine.togglePlayPause() },
                            onOpenWiFiTransfer = { showWiFiTransfer = true },
                            onCreateFolder = { name ->
                                val res = app.libraryRepository.createFolder(name, currentFolderPath)
                                res.exceptionOrNull()?.let { alertMessage = it.message }
                            },
                            onImportAudioFiles = { audioPickerLauncher.launch(arrayOf("audio/*", "*/*")) },
                            onImportFolderTree = { folderPickerLauncher.launch(null) },
                            onRenameItem = { rel, newName ->
                                val res = app.libraryRepository.renameItem(rel, newName)
                                res.exceptionOrNull()?.let { alertMessage = it.message }
                            },
                            onDeleteItem = { rel ->
                                val res = app.libraryRepository.deleteItem(rel)
                                res.exceptionOrNull()?.let { alertMessage = it.message }
                            },
                            onToggleTrackCompleted = { track ->
                                app.progressStore.toggleCompleted(
                                    track.relativePath,
                                    cachedDurations[track.relativePath] ?: track.durationMs
                                )
                            },
                            modifier = Modifier
                                .weight(0.42f)
                                .fillMaxHeight()
                        )

                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .fillMaxHeight()
                                .background(QpColors.DividerStroke)
                        )

                        PlayerPane(
                            playbackState = playbackState,
                            isEmbeddedPane = true,
                            onCollapse = {},
                            onTogglePlayPause = { app.playbackEngine.togglePlayPause() },
                            onSeekTo = { app.playbackEngine.seekTo(it) },
                            onSkipBackward = { app.playbackEngine.skipBackward() },
                            onSkipForward = { app.playbackEngine.skipForward() },
                            onPlayPrevious = { app.playbackEngine.playPrevious() },
                            onPlayNext = { app.playbackEngine.playNext() },
                            onOpenSpeedSheet = { showSpeedSheet = true },
                            onOpenSleepSheet = { showSleepSheet = true },
                            onOpenQueueSheet = { showQueueSheet = true },
                            onDismissBanner = { app.playbackEngine.dismissBanner() },
                            modifier = Modifier
                                .weight(0.58f)
                                .fillMaxHeight()
                        )
                    }
                } else {
                    if (showMobilePlayer && playbackState.currentTrack != null) {
                        PlayerPane(
                            playbackState = playbackState,
                            isEmbeddedPane = false,
                            onCollapse = { showMobilePlayer = false },
                            onTogglePlayPause = { app.playbackEngine.togglePlayPause() },
                            onSeekTo = { app.playbackEngine.seekTo(it) },
                            onSkipBackward = { app.playbackEngine.skipBackward() },
                            onSkipForward = { app.playbackEngine.skipForward() },
                            onPlayPrevious = { app.playbackEngine.playPrevious() },
                            onPlayNext = { app.playbackEngine.playNext() },
                            onOpenSpeedSheet = { showSpeedSheet = true },
                            onOpenSleepSheet = { showSleepSheet = true },
                            onOpenQueueSheet = { showQueueSheet = true },
                            onDismissBanner = { app.playbackEngine.dismissBanner() },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(modifier = Modifier.fillMaxSize()) {
                            LibraryPane(
                                currentFolderPath = currentFolderPath,
                                listing = listing,
                                progressState = progressState,
                                cachedDurations = cachedDurations,
                                playbackState = playbackState,
                                resumeTrack = resumeTrack,
                                hasBottomMiniBar = playbackState.currentTrack != null,
                                onNavigateBack = {
                                    currentFolderPath = currentFolderPath.substringBeforeLast('/', "")
                                },
                                onOpenFolder = { path -> currentFolderPath = path },
                                onPlayTrack = { track, tracks ->
                                    val siblings = if (track.folderPath == currentFolderPath && tracks.isNotEmpty()) {
                                        tracks
                                    } else {
                                        app.libraryRepository.siblingTracks(track)
                                    }
                                    app.playbackEngine.playTrack(track, siblings)
                                },
                                onTogglePlayPause = { app.playbackEngine.togglePlayPause() },
                                onOpenWiFiTransfer = { showWiFiTransfer = true },
                                onCreateFolder = { name ->
                                    val res = app.libraryRepository.createFolder(name, currentFolderPath)
                                    res.exceptionOrNull()?.let { alertMessage = it.message }
                                },
                                onImportAudioFiles = { audioPickerLauncher.launch(arrayOf("audio/*", "*/*")) },
                                onImportFolderTree = { folderPickerLauncher.launch(null) },
                                onRenameItem = { rel, newName ->
                                    val res = app.libraryRepository.renameItem(rel, newName)
                                    res.exceptionOrNull()?.let { alertMessage = it.message }
                                },
                                onDeleteItem = { rel ->
                                    val res = app.libraryRepository.deleteItem(rel)
                                    res.exceptionOrNull()?.let { alertMessage = it.message }
                                },
                                onToggleTrackCompleted = { track ->
                                    app.progressStore.toggleCompleted(
                                        track.relativePath,
                                        cachedDurations[track.relativePath] ?: track.durationMs
                                    )
                                },
                                modifier = Modifier.fillMaxSize()
                            )

                            if (playbackState.currentTrack != null) {
                                MiniPlayerBar(
                                    playbackState = playbackState,
                                    onTogglePlayPause = { app.playbackEngine.togglePlayPause() },
                                    onOpenPlayer = { showMobilePlayer = true },
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(horizontal = 14.dp, vertical = 12.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 80.dp)
        )
    }

    if (showSleepSheet) {
        SleepTimerSheet(
            sleepTimerMode = playbackState.sleepTimerMode,
            sleepRemainingSeconds = playbackState.sleepRemainingSeconds,
            defaultEpisodes = progressState.defaultSleepEpisodes,
            onSelectEpisodes = { app.playbackEngine.setSleepEpisodes(it) },
            onAdjustEpisodes = { app.playbackEngine.adjustSleepEpisodes(it) },
            onSelectMinutes = { app.playbackEngine.setSleepMinutes(it) },
            onCancelTimer = { app.playbackEngine.cancelSleepTimer() },
            onDismiss = { showSleepSheet = false }
        )
    }

    if (showSpeedSheet) {
        PlaybackSpeedSheet(
            currentRate = playbackState.playbackRate,
            onSelectRate = { app.playbackEngine.setPlaybackRate(it) },
            onDismiss = { showSpeedSheet = false }
        )
    }

    if (showQueueSheet) {
        QueueSheet(
            playbackState = playbackState,
            onSelectTrack = { track ->
                app.playbackEngine.playTrack(track, playbackState.queue)
            },
            onDismiss = { showQueueSheet = false }
        )
    }

    alertMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { alertMessage = null },
            containerColor = QpColors.SurfaceIvory,
            title = { Text("提示") },
            text = { Text(msg) },
            confirmButton = {
                TextButton(onClick = { alertMessage = null }) {
                    Text("好", color = QpColors.AccentInkBlue)
                }
            }
        )
    }
}
