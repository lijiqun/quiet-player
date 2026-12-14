package com.quietplayer.android

import android.Manifest
import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Snackbar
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quietplayer.android.model.AudioTrack
import com.quietplayer.android.model.FolderSortOption
import com.quietplayer.android.ui.screens.GitHubSyncScreen
import com.quietplayer.android.ui.screens.LibraryPane
import com.quietplayer.android.ui.screens.ListeningLogScreen
import com.quietplayer.android.ui.screens.MiniPlayerBar
import com.quietplayer.android.ui.screens.PlaybackSpeedSheet
import com.quietplayer.android.ui.screens.PlayerPane
import com.quietplayer.android.ui.screens.QueueSheet
import com.quietplayer.android.ui.screens.SleepTimerSheet
import com.quietplayer.android.ui.screens.SortOptionSheet
import com.quietplayer.android.ui.screens.WiFiTransferScreen
import com.quietplayer.android.ui.theme.QpColors
import com.quietplayer.android.ui.theme.QuietPlayerTheme
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    private val app: QuietPlayerApplication
        get() = application as QuietPlayerApplication

    private var pendingCredentialCallback: ((Boolean) -> Unit)? = null
    private var isExitingApp = false

    private val confirmCredentialLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val ok = result.resultCode == Activity.RESULT_OK
        val cb = pendingCredentialCallback
        pendingCredentialCallback = null
        cb?.invoke(ok)
    }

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
                QuietPlayerRoot(
                    app = app,
                    onRequestSystemUnlock = { reason, onSuccess, onDenied ->
                        authenticateWithSystemLock(reason, onSuccess, onDenied)
                    },
                    onMarkExiting = { isExitingApp = true },
                    onTerminateActivity = { finishAndRemoveTask() }
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        app.playbackEngine.connectMediaSessionController()
        if (!isExitingApp) {
            app.gitHubSyncManager.triggerAutoSync(force = false) {
                app.playbackEngine.syncFromUpdatedProgress()
                app.libraryRepository.notifyChanged()
            }
        }
    }

    override fun onPause() {
        super.onPause()
        if (isExitingApp) return
        app.playbackEngine.saveProgressNow(immediate = true)
        app.progressStore.flush()
        app.listeningLogStore.flush()
    }

    override fun onStop() {
        super.onStop()
        if (isExitingApp) return
        app.playbackEngine.saveProgressNow(immediate = true)
        app.progressStore.flush()
        app.listeningLogStore.flush()
        app.gitHubSyncManager.triggerAutoSync(force = false) {
            app.playbackEngine.syncFromUpdatedProgress()
            app.libraryRepository.notifyChanged()
        }
    }

    private fun authenticateWithSystemLock(
        reason: String,
        onSuccess: () -> Unit,
        onDenied: (String?) -> Unit
    ) {
        val keyguardManager = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val biometricManager = BiometricManager.from(this)
        val canBiometricWeak = biometricManager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_WEAK
        ) == BiometricManager.BIOMETRIC_SUCCESS
        val isDeviceSecure = keyguardManager?.isDeviceSecure == true

        if (!canBiometricWeak && !isDeviceSecure) {
            onSuccess()
            return
        }

        if (canBiometricWeak) {
            val hasFingerprint = packageManager.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
            val hasFace = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                packageManager.hasSystemFeature(PackageManager.FEATURE_FACE)
            val subtitle = if (!hasFingerprint || hasFace && !hasFingerprint) {
                "睡眠定时已锁定 · 请使用人脸或锁屏密码解锁"
            } else {
                "睡眠定时已锁定 · 请使用指纹、人脸或锁屏密码解锁"
            }

            val prompt = BiometricPrompt(
                this,
                ContextCompat.getMainExecutor(this),
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        onSuccess()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        when (errorCode) {
                            BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                            BiometricPrompt.ERROR_LOCKOUT,
                            BiometricPrompt.ERROR_LOCKOUT_PERMANENT,
                            BiometricPrompt.ERROR_HW_UNAVAILABLE,
                            BiometricPrompt.ERROR_NO_BIOMETRICS,
                            BiometricPrompt.ERROR_HW_NOT_PRESENT -> {
                                launchDeviceCredentialUnlock(reason, onSuccess, onDenied)
                            }
                            BiometricPrompt.ERROR_USER_CANCELED,
                            BiometricPrompt.ERROR_CANCELED -> {
                                onDenied("已取消系统解锁，暂不恢复播放")
                            }
                            else -> onDenied(errString.toString())
                        }
                    }
                }
            )

            val promptInfo = BiometricPrompt.PromptInfo.Builder()
                .setTitle("验证身份以继续播放")
                .setSubtitle(subtitle)
                .setDescription(reason)
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
                .setConfirmationRequired(false)
                .setNegativeButtonText("使用锁屏密码")
                .build()

            try {
                prompt.authenticate(promptInfo)
                return
            } catch (_: Exception) {
                // Fallback to device credential when OEM ROM rejects BIOMETRIC_WEAK prompt
            }
        }

        launchDeviceCredentialUnlock(reason, onSuccess, onDenied)
    }

    private fun launchDeviceCredentialUnlock(
        reason: String,
        onSuccess: () -> Unit,
        onDenied: (String?) -> Unit
    ) {
        val keyguardManager = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (keyguardManager == null || !keyguardManager.isDeviceSecure) {
            onSuccess()
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val biometricManager = BiometricManager.from(this)
            val credOnly = BiometricManager.Authenticators.DEVICE_CREDENTIAL
            if (biometricManager.canAuthenticate(credOnly) == BiometricManager.BIOMETRIC_SUCCESS) {
                val prompt = BiometricPrompt(
                    this,
                    ContextCompat.getMainExecutor(this),
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                            onSuccess()
                        }

                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                            if (errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                                errorCode == BiometricPrompt.ERROR_CANCELED ||
                                errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON
                            ) {
                                onDenied("已取消系统解锁，暂不恢复播放")
                            } else {
                                onDenied(errString.toString())
                            }
                        }
                    }
                )

                val promptInfo = BiometricPrompt.PromptInfo.Builder()
                    .setTitle("验证身份以继续播放")
                    .setSubtitle("睡眠定时已锁定")
                    .setDescription(reason)
                    .setAllowedAuthenticators(credOnly)
                    .build()

                try {
                    prompt.authenticate(promptInfo)
                    return
                } catch (_: Exception) {
                    // Fallback to confirm device credential intent
                }
            }
        }

        // Legacy / API 29 fallback (e.g., HarmonyOS 3.0 API 29)
        @Suppress("DEPRECATION")
        val intent: Intent? = keyguardManager.createConfirmDeviceCredentialIntent(
            "验证身份以继续播放",
            reason
        )
        if (intent == null) {
            onSuccess()
            return
        }
        pendingCredentialCallback = { ok ->
            if (ok) {
                onSuccess()
            } else {
                onDenied("未通过系统解锁验证，暂不恢复播放")
            }
        }
        confirmCredentialLauncher.launch(intent)
    }
}

@Composable
private fun QuietPlayerRoot(
    app: QuietPlayerApplication,
    onRequestSystemUnlock: (reason: String, onSuccess: () -> Unit, onDenied: (String?) -> Unit) -> Unit,
    onMarkExiting: () -> Unit,
    onTerminateActivity: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val progressState by app.progressStore.state.collectAsStateWithLifecycle()
    val libraryVersion by app.libraryRepository.libraryVersion.collectAsStateWithLifecycle()
    val cachedDurations by app.libraryRepository.cachedDurations.collectAsStateWithLifecycle()
    val playbackState by app.playbackEngine.uiState.collectAsStateWithLifecycle()
    val serverState by app.wifiTransferServer.state.collectAsStateWithLifecycle()
    val listeningLogs by app.listeningLogStore.logs.collectAsStateWithLifecycle()
    val syncUiState by app.gitHubSyncManager.uiState.collectAsStateWithLifecycle()
    val appVersionName = remember(app) {
        try {
            app.packageManager.getPackageInfo(app.packageName, 0).versionName.orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    var currentFolderPath by rememberSaveable { mutableStateOf("") }
    var isSelectionMode by rememberSaveable { mutableStateOf(false) }
    var showMobilePlayer by rememberSaveable { mutableStateOf(false) }
    var showWiFiTransfer by rememberSaveable { mutableStateOf(false) }
    var showListeningLog by rememberSaveable { mutableStateOf(false) }
    var showGitHubSync by rememberSaveable { mutableStateOf(false) }
    var showSleepSheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showSortSheet by remember { mutableStateOf(false) }
    var alertMessage by remember { mutableStateOf<String?>(null) }
    var showExitSyncDialog by remember { mutableStateOf(false) }

    fun performExitApp() {
        onMarkExiting()
        app.playbackEngine.shutdownForExit()
        app.wifiTransferServer.stop()
        app.progressStore.flush()
        app.listeningLogStore.flush()
        if (!syncUiState.config.isConfigured) {
            onTerminateActivity()
            return
        }
        showExitSyncDialog = true
        scope.launch {
            app.gitHubSyncManager.syncForExit(timeoutMs = 8_000L)
            if (showExitSyncDialog) {
                showExitSyncDialog = false
                onTerminateActivity()
            }
        }
    }

    val currentSortOption = remember(currentFolderPath, progressState) {
        progressState.folderSortOptions[currentFolderPath] ?: FolderSortOption()
    }

    fun runWithUnlockGuard(action: () -> Unit) {
        if (!playbackState.isSleepLocked) {
            action()
            return
        }
        val unlockHint = playbackState.statusBanner?.takeIf { it.isNotBlank() }
            ?: "已触发睡眠定时，请解锁后播放"
        onRequestSystemUnlock(
            unlockHint,
            {
                app.playbackEngine.unlockSleepLock()
                action()
            },
            { msg ->
                if (!msg.isNullOrBlank()) {
                    scope.launch {
                        snackbarHostState.showSnackbar(msg)
                    }
                }
            }
        )
    }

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

    val currentTrackPath = playbackState.currentTrack?.relativePath
    var currentCoverBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(currentTrackPath, libraryVersion) {
        if (currentTrackPath == null) {
            currentCoverBitmap = null
        } else {
            val (hit, cached) = app.libraryRepository.getCachedTrackCover(currentTrackPath)
            currentCoverBitmap = if (hit) {
                cached
            } else {
                app.libraryRepository.loadTrackCoverBitmap(currentTrackPath)
            }
        }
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
                    "已导入 ${res.importedCount} 个音频"
                } else {
                    "已导入 ${res.importedCount} 个；部分跳过：${res.errors.take(2).joinToString("；")}"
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
                    "已导入 ${res.importedCount} 个音频"
                } else {
                    "已导入 ${res.importedCount} 个；部分失败：${res.errors.take(2).joinToString("；")}"
                }
                snackbarHostState.showSnackbar(msg)
            }
        }
    }

    BackHandler(
        enabled = isSelectionMode || showGitHubSync || showListeningLog || showWiFiTransfer || showMobilePlayer || currentFolderPath.isNotEmpty()
    ) {
        when {
            isSelectionMode -> isSelectionMode = false
            showGitHubSync -> showGitHubSync = false
            showListeningLog -> showListeningLog = false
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
        if (showGitHubSync) {
            GitHubSyncScreen(
                syncUiState = syncUiState,
                onSaveConfig = { app.gitHubSyncManager.saveConfig(it) },
                onTestConnection = {
                    scope.launch {
                        val res = app.gitHubSyncManager.testConnection()
                        res.fold(
                            onSuccess = { msg -> snackbarHostState.showSnackbar(msg) },
                            onFailure = { err -> snackbarHostState.showSnackbar(err.message ?: "连接失败") }
                        )
                    }
                },
                onSyncNow = {
                    scope.launch {
                        val res = app.gitHubSyncManager.syncNow(manual = true) {
                            app.playbackEngine.syncFromUpdatedProgress()
                            app.libraryRepository.notifyChanged()
                        }
                        res.fold(
                            onSuccess = { msg -> snackbarHostState.showSnackbar(msg) },
                            onFailure = { err -> snackbarHostState.showSnackbar(err.message ?: "同步失败") }
                        )
                    }
                },
                onExportConfigCode = { app.gitHubSyncManager.exportConfigCode() },
                onImportConfigCode = { app.gitHubSyncManager.importConfigCode(it) },
                onShowMessage = { msg ->
                    scope.launch { snackbarHostState.showSnackbar(msg) }
                },
                onBack = { showGitHubSync = false }
            )
        } else if (showListeningLog) {
            val resolvedCache = remember(libraryVersion) { mutableMapOf<String, Boolean>() }
            val trackExistsChecker = remember(libraryVersion) {
                { relPath: String ->
                    resolvedCache.getOrPut(relPath) {
                        app.libraryRepository.resolveTrackPath(relPath) != null
                    }
                }
            }
            ListeningLogScreen(
                logs = listeningLogs,
                syncUiState = syncUiState,
                trackExists = trackExistsChecker,
                onResumeFromLog = { entry ->
                    val targetTrack = app.libraryRepository.findTrackForSync(entry.relativePath)
                    if (targetTrack != null) {
                        runWithUnlockGuard {
                            val siblings = app.libraryRepository.siblingTracks(targetTrack)
                            app.playbackEngine.playTrackAtPosition(targetTrack, siblings, entry.positionMs)
                            showListeningLog = false
                        }
                    } else {
                        scope.launch {
                            snackbarHostState.showSnackbar("本机无该音频文件：${entry.title}")
                        }
                    }
                },
                onDeleteLog = { id -> app.listeningLogStore.deleteLog(id) },
                onClearAllLogs = { app.listeningLogStore.clearAll() },
                onOpenGitHubSync = { showGitHubSync = true },
                onQuickSyncNow = {
                    scope.launch {
                        val res = app.gitHubSyncManager.syncNow(manual = true) {
                            app.playbackEngine.syncFromUpdatedProgress()
                            app.libraryRepository.notifyChanged()
                        }
                        res.fold(
                            onSuccess = { msg -> snackbarHostState.showSnackbar(msg) },
                            onFailure = { err -> snackbarHostState.showSnackbar(err.message ?: "同步失败") }
                        )
                    }
                },
                onBack = { showListeningLog = false }
            )
        } else if (showWiFiTransfer) {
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
                            isCompactTablet = true,
                            appVersionName = appVersionName,
                            currentSortOption = currentSortOption,
                            isSelectionMode = isSelectionMode,
                            onSelectionModeChange = { isSelectionMode = it },
                            onNavigateBack = {
                                currentFolderPath = currentFolderPath.substringBeforeLast('/', "")
                            },
                            onOpenFolder = { path -> currentFolderPath = path },
                            onPlayTrack = { track, tracks ->
                                runWithUnlockGuard {
                                    val siblings = if (track.folderPath == currentFolderPath && tracks.isNotEmpty()) {
                                        tracks
                                    } else {
                                        app.libraryRepository.siblingTracks(track)
                                    }
                                    app.playbackEngine.playTrack(track, siblings)
                                }
                            },
                            onTogglePlayPause = {
                                if (playbackState.isPlaying) {
                                    app.playbackEngine.pause()
                                } else {
                                    runWithUnlockGuard { app.playbackEngine.togglePlayPause() }
                                }
                            },
                            onOpenWiFiTransfer = { showWiFiTransfer = true },
                            onOpenListeningLog = { showListeningLog = true },
                            onOpenGitHubSync = { showGitHubSync = true },
                            onOpenSortSheet = { showSortSheet = true },
                            onExitApp = { performExitApp() },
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
                            onDeleteItems = { relList ->
                                val count = app.libraryRepository.deleteItems(relList)
                                scope.launch {
                                    snackbarHostState.showSnackbar("已删除 $count 个项目")
                                }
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
                            coverBitmap = currentCoverBitmap,
                            onCollapse = {},
                            onTogglePlayPause = {
                                if (playbackState.isPlaying) {
                                    app.playbackEngine.pause()
                                } else {
                                    runWithUnlockGuard { app.playbackEngine.togglePlayPause() }
                                }
                            },
                            onSeekTo = { app.playbackEngine.seekTo(it) },
                            onSkipBackward = { app.playbackEngine.skipBackward() },
                            onSkipForward = { app.playbackEngine.skipForward() },
                            onPlayPrevious = {
                                runWithUnlockGuard { app.playbackEngine.playPrevious() }
                            },
                            onPlayNext = {
                                runWithUnlockGuard { app.playbackEngine.playNext() }
                            },
                            onOpenSpeedSheet = { showSpeedSheet = true },
                            onOpenSleepSheet = { showSleepSheet = true },
                            onOpenQueueSheet = { showQueueSheet = true },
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
                            coverBitmap = currentCoverBitmap,
                            onCollapse = { showMobilePlayer = false },
                            onTogglePlayPause = {
                                if (playbackState.isPlaying) {
                                    app.playbackEngine.pause()
                                } else {
                                    runWithUnlockGuard { app.playbackEngine.togglePlayPause() }
                                }
                            },
                            onSeekTo = { app.playbackEngine.seekTo(it) },
                            onSkipBackward = { app.playbackEngine.skipBackward() },
                            onSkipForward = { app.playbackEngine.skipForward() },
                            onPlayPrevious = {
                                runWithUnlockGuard { app.playbackEngine.playPrevious() }
                            },
                            onPlayNext = {
                                runWithUnlockGuard { app.playbackEngine.playNext() }
                            },
                            onOpenSpeedSheet = { showSpeedSheet = true },
                            onOpenSleepSheet = { showSleepSheet = true },
                            onOpenQueueSheet = { showQueueSheet = true },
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
                                hasBottomMiniBar = playbackState.currentTrack != null && !isSelectionMode,
                                isCompactTablet = false,
                                appVersionName = appVersionName,
                                currentSortOption = currentSortOption,
                                isSelectionMode = isSelectionMode,
                                onSelectionModeChange = { isSelectionMode = it },
                                onNavigateBack = {
                                    currentFolderPath = currentFolderPath.substringBeforeLast('/', "")
                                },
                                onOpenFolder = { path -> currentFolderPath = path },
                                onPlayTrack = { track, tracks ->
                                    runWithUnlockGuard {
                                        val siblings = if (track.folderPath == currentFolderPath && tracks.isNotEmpty()) {
                                            tracks
                                        } else {
                                            app.libraryRepository.siblingTracks(track)
                                        }
                                        app.playbackEngine.playTrack(track, siblings)
                                    }
                                },
                                onTogglePlayPause = {
                                    if (playbackState.isPlaying) {
                                        app.playbackEngine.pause()
                                    } else {
                                        runWithUnlockGuard { app.playbackEngine.togglePlayPause() }
                                    }
                                },
                                onOpenWiFiTransfer = { showWiFiTransfer = true },
                                onOpenListeningLog = { showListeningLog = true },
                                onOpenGitHubSync = { showGitHubSync = true },
                                onOpenSortSheet = { showSortSheet = true },
                                onExitApp = { performExitApp() },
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
                                onDeleteItems = { relList ->
                                    val count = app.libraryRepository.deleteItems(relList)
                                    scope.launch {
                                        snackbarHostState.showSnackbar("已删除 $count 个项目")
                                    }
                                },
                                onToggleTrackCompleted = { track ->
                                    app.progressStore.toggleCompleted(
                                        track.relativePath,
                                        cachedDurations[track.relativePath] ?: track.durationMs
                                    )
                                },
                                modifier = Modifier.fillMaxSize()
                            )

                            if (playbackState.currentTrack != null && !isSelectionMode) {
                                MiniPlayerBar(
                                    playbackState = playbackState,
                                    onTogglePlayPause = {
                                        if (playbackState.isPlaying) {
                                            app.playbackEngine.pause()
                                        } else {
                                            runWithUnlockGuard { app.playbackEngine.togglePlayPause() }
                                        }
                                    },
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
        ) { data ->
            Snackbar(
                snackbarData = data,
                containerColor = QpColors.AccentInkBlueDark,
                contentColor = QpColors.SurfaceIvory,
                actionColor = QpColors.AccentAmberGoldLight,
                shape = RoundedCornerShape(14.dp)
            )
        }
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
                runWithUnlockGuard {
                    app.playbackEngine.playTrack(track, playbackState.queue)
                }
            },
            onDismiss = { showQueueSheet = false }
        )
    }

    if (showSortSheet) {
        SortOptionSheet(
            currentOption = currentSortOption,
            onSelectOption = { option ->
                app.progressStore.setSortOptionForFolder(currentFolderPath, option)
                app.playbackEngine.refreshQueueAfterLibraryChange()
            },
            onDismiss = { showSortSheet = false }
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

    if (showExitSyncDialog) {
        AlertDialog(
            onDismissRequest = {},
            containerColor = QpColors.SurfaceIvory,
            title = { Text("同步退出") },
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.4.dp,
                        color = QpColors.AccentInkBlue
                    )
                    Text("正在同步，请稍候…")
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showExitSyncDialog = false
                        app.gitHubSyncManager.abortActiveSyncForExit()
                        onTerminateActivity()
                    }
                ) {
                    Text("直接退出", color = QpColors.TextSecondary)
                }
            }
        )
    }
}
