package com.quietplayer.android.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quietplayer.android.R
import com.quietplayer.android.data.DirectoryListing
import com.quietplayer.android.data.PersistedProgressState
import com.quietplayer.android.model.AudioTrack
import com.quietplayer.android.model.FolderSortOption
import com.quietplayer.android.model.LibraryFolder
import com.quietplayer.android.model.PlaybackUiState
import com.quietplayer.android.model.TrackProgress
import com.quietplayer.android.model.formatBytes
import com.quietplayer.android.model.formatDurationMs
import com.quietplayer.android.ui.components.WaveformIcon
import com.quietplayer.android.ui.theme.QpColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private data class ItemActionTarget(
    val relativePath: String,
    val displayName: String,
    val isDirectory: Boolean,
    val isCompleted: Boolean = false
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryPane(
    currentFolderPath: String,
    listing: DirectoryListing,
    progressState: PersistedProgressState,
    cachedDurations: Map<String, Long>,
    playbackState: PlaybackUiState,
    resumeTrack: AudioTrack?,
    hasBottomMiniBar: Boolean,
    isCompactTablet: Boolean = false,
    appVersionName: String = "",
    currentSortOption: FolderSortOption = FolderSortOption(),
    isSelectionMode: Boolean,
    onSelectionModeChange: (Boolean) -> Unit,
    onNavigateBack: () -> Unit,
    onOpenFolder: (String) -> Unit,
    onPlayTrack: (AudioTrack, List<AudioTrack>) -> Unit,
    onTogglePlayPause: () -> Unit,
    onOpenWiFiTransfer: () -> Unit,
    onOpenListeningLog: () -> Unit,
    onOpenGitHubSync: () -> Unit = {},
    onOpenSortSheet: () -> Unit,
    onExitApp: () -> Unit = {},
    onCreateFolder: (String) -> Unit,
    onImportAudioFiles: () -> Unit,
    onImportFolderTree: () -> Unit,
    onRenameItem: (String, String) -> Unit,
    onDeleteItem: (String) -> Unit,
    onDeleteItems: (List<String>) -> Unit,
    onToggleTrackCompleted: (AudioTrack) -> Unit,
    modifier: Modifier = Modifier
) {
    var showAddMenu by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var actionTarget by remember { mutableStateOf<ItemActionTarget?>(null) }
    var renameTarget by remember { mutableStateOf<ItemActionTarget?>(null) }
    var renameText by remember { mutableStateOf("") }

    var selectedPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }

    val selectablePaths = remember(listing) {
        listing.folders.map { it.relativePath } + listing.tracks.map { it.relativePath }
    }

    LaunchedEffect(currentFolderPath) {
        selectedPaths = emptySet()
        onSelectionModeChange(false)
    }

    LaunchedEffect(isSelectionMode) {
        if (!isSelectionMode) {
            selectedPaths = emptySet()
        }
    }

    LaunchedEffect(selectablePaths) {
        val valid = selectablePaths.toSet()
        selectedPaths = selectedPaths.intersect(valid)
        if (selectablePaths.isEmpty() && isSelectionMode) {
            onSelectionModeChange(false)
        }
    }

    val lazyListState = rememberLazyListState()
    var listHeightPx by remember { mutableIntStateOf(0) }
    val coroutineScope = rememberCoroutineScope()
    var highlightedTrackPath by remember { mutableStateOf<String?>(null) }
    var highlightToken by remember { mutableIntStateOf(0) }

    val locateTargetTrack: AudioTrack? = remember(
        currentFolderPath,
        listing.tracks,
        playbackState.currentTrack,
        playbackState.isPlaying,
        progressState.lastTrackPerFolder,
        progressState.tracks
    ) {
        if (currentFolderPath.isEmpty() || listing.tracks.isEmpty()) {
            null
        } else {
            val trackByPath = listing.tracks.associateBy { it.relativePath }
            val activePlayingHere = playbackState.currentTrack
                ?.takeIf { playbackState.isPlaying && it.folderPath == currentFolderPath }
                ?.let { trackByPath[it.relativePath] }
            val lastInFolder = progressState.lastTrackPerFolder[currentFolderPath]
                ?.let { trackByPath[it] }
            val pausedCurrentHere = playbackState.currentTrack
                ?.takeIf { it.folderPath == currentFolderPath }
                ?.let { trackByPath[it.relativePath] }
            activePlayingHere ?: lastInFolder ?: pausedCurrentHere ?: listing.tracks
                .mapNotNull { track ->
                    val prog = progressState.tracks[track.relativePath]
                    if (prog != null && (prog.positionMs > 0L || prog.isCompleted)) {
                        track to prog.updatedAt
                    } else {
                        null
                    }
                }
                .maxByOrNull { it.second }
                ?.first
        }
    }

    LaunchedEffect(highlightToken) {
        if (highlightToken > 0) {
            delay(1400L)
            highlightedTrackPath = null
        }
    }

    suspend fun scrollToTrackInCurrentListing(trackPath: String) {
        val trackIdx = listing.tracks.indexOfFirst { it.relativePath == trackPath }
        if (trackIdx < 0) return

        var lazyIdx = 0
        if (!isSelectionMode && resumeTrack != null) {
            lazyIdx += 1
        }
        if (listing.folders.isNotEmpty()) {
            lazyIdx += 1 + listing.folders.size
        }
        if (listing.tracks.isNotEmpty()) {
            lazyIdx += 1
        }
        lazyIdx += trackIdx

        val scrollOffset = -(listHeightPx / 3).coerceAtLeast(0)
        if (abs(lazyListState.firstVisibleItemIndex - lazyIdx) > 30) {
            lazyListState.scrollToItem((lazyIdx - 8).coerceAtLeast(0))
        }
        lazyListState.animateScrollToItem(lazyIdx, scrollOffset)
        highlightedTrackPath = trackPath
        highlightToken += 1
    }

    fun locateLatestTrackInFolder() {
        val target = locateTargetTrack ?: return
        coroutineScope.launch {
            scrollToTrackInCurrentListing(target.relativePath)
        }
    }

    // Drag-to-select state
    var isDragSelecting by remember { mutableStateOf(false) }
    var dragAnchorIndex by remember { mutableIntStateOf(-1) }
    var dragAddMode by remember { mutableStateOf(true) }
    var dragBaseSelection by remember { mutableStateOf<Set<String>>(emptySet()) }
    var currentPointerY by remember { mutableFloatStateOf(0f) }

    val latestSelectablePaths by rememberUpdatedState(selectablePaths)
    val latestSelectedPaths by rememberUpdatedState(selectedPaths)
    val density = LocalDensity.current
    val leftRailWidthPx = with(density) { 64.dp.toPx() }
    val edgeThresholdPx = with(density) { 58.dp.toPx() }

    fun indexAtY(y: Float): Int {
        val visible = lazyListState.layoutInfo.visibleItemsInfo
        for (info in visible) {
            val key = info.key as? String ?: continue
            if (!key.startsWith("item:")) continue
            val top = info.offset.toFloat()
            val bottom = top + info.size.toFloat()
            if (y in top..bottom) {
                val path = key.removePrefix("item:")
                return latestSelectablePaths.indexOf(path)
            }
        }
        // Fallback: clamp to nearest visible selectable item
        val selectableVisible = visible.filter { (it.key as? String)?.startsWith("item:") == true }
        if (selectableVisible.isEmpty()) return -1
        val first = selectableVisible.first()
        val last = selectableVisible.last()
        return if (y < first.offset) {
            latestSelectablePaths.indexOf((first.key as String).removePrefix("item:"))
        } else if (y > last.offset + last.size) {
            latestSelectablePaths.indexOf((last.key as String).removePrefix("item:"))
        } else {
            -1
        }
    }

    fun applyDragRange(targetIndex: Int) {
        if (dragAnchorIndex < 0 || targetIndex < 0) return
        val lo = min(dragAnchorIndex, targetIndex)
        val hi = max(dragAnchorIndex, targetIndex)
        val rangePaths = latestSelectablePaths.subList(lo, hi + 1).toSet()
        selectedPaths = if (dragAddMode) {
            dragBaseSelection + rangePaths
        } else {
            dragBaseSelection - rangePaths
        }
    }

    fun startDragSelectionAt(y: Float) {
        val idx = indexAtY(y)
        if (idx < 0) return
        val path = latestSelectablePaths.getOrNull(idx) ?: return
        isDragSelecting = true
        dragAnchorIndex = idx
        dragBaseSelection = latestSelectedPaths
        dragAddMode = path !in latestSelectedPaths
        currentPointerY = y
        applyDragRange(idx)
    }

    fun updateDragSelectionAt(y: Float) {
        if (!isDragSelecting) return
        currentPointerY = y
        val idx = indexAtY(y)
        if (idx >= 0) {
            applyDragRange(idx)
        }
    }

    fun endDragSelection() {
        isDragSelecting = false
        dragAnchorIndex = -1
    }

    // Auto-scroll when dragging near top or bottom edge during selection
    LaunchedEffect(isDragSelecting) {
        if (!isDragSelecting) return@LaunchedEffect
        while (isDragSelecting) {
            val h = listHeightPx.toFloat()
            if (h > edgeThresholdPx * 2f) {
                val delta = when {
                    currentPointerY < edgeThresholdPx -> {
                        val factor = ((edgeThresholdPx - currentPointerY) / edgeThresholdPx).coerceIn(0.2f, 1.5f)
                        -18f * factor
                    }
                    currentPointerY > h - edgeThresholdPx -> {
                        val factor = ((currentPointerY - (h - edgeThresholdPx)) / edgeThresholdPx).coerceIn(0.2f, 1.5f)
                        18f * factor
                    }
                    else -> 0f
                }
                if (delta != 0f) {
                    lazyListState.scrollBy(delta)
                    val idx = indexAtY(currentPointerY)
                    if (idx >= 0) applyDragRange(idx)
                }
            }
            delay(16L)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(QpColors.BgParchment)
    ) {
        // Top Header Bar
        if (isSelectionMode) {
            SelectionTopBar(
                selectedCount = selectedPaths.size,
                allSelected = selectablePaths.isNotEmpty() && selectedPaths.size == selectablePaths.size,
                onCancel = {
                    selectedPaths = emptySet()
                    onSelectionModeChange(false)
                },
                onToggleSelectAll = {
                    selectedPaths = if (selectedPaths.size == selectablePaths.size) {
                        emptySet()
                    } else {
                        selectablePaths.toSet()
                    }
                },
                onDeleteClick = {
                    if (selectedPaths.isNotEmpty()) {
                        showBatchDeleteConfirm = true
                    }
                }
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "点击或沿左侧上下拖动多选",
                    fontSize = 12.sp,
                    color = QpColors.TextSecondary
                )
            }
        } else {
            @Composable
            fun LibraryActionMenu() {
                DropdownMenu(
                    expanded = showAddMenu,
                    onDismissRequest = { showAddMenu = false },
                    containerColor = QpColors.SurfaceIvory
                ) {
                    DropdownMenuItem(
                        text = { Text("新建目录", color = QpColors.TextPrimary) },
                        leadingIcon = {
                            Icon(Icons.Outlined.CreateNewFolder, contentDescription = null, tint = QpColors.AccentAmberGold)
                        },
                        onClick = {
                            showAddMenu = false
                            newFolderName = ""
                            showNewFolderDialog = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("导入音频", color = QpColors.TextPrimary) },
                        leadingIcon = {
                            Icon(Icons.Outlined.AudioFile, contentDescription = null, tint = QpColors.AccentInkBlue)
                        },
                        onClick = {
                            showAddMenu = false
                            onImportAudioFiles()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("导入目录", color = QpColors.TextPrimary) },
                        leadingIcon = {
                            Icon(Icons.Outlined.Folder, contentDescription = null, tint = QpColors.AccentAmberGold)
                        },
                        onClick = {
                            showAddMenu = false
                            onImportFolderTree()
                        }
                    )
                    if (selectablePaths.isNotEmpty()) {
                        DropdownMenuItem(
                            text = { Text("批量管理", color = QpColors.TextPrimary) },
                            leadingIcon = {
                                Icon(Icons.Outlined.Checklist, contentDescription = null, tint = QpColors.AccentInkBlue)
                            },
                            onClick = {
                                showAddMenu = false
                                selectedPaths = emptySet()
                                onSelectionModeChange(true)
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("云端同步", color = QpColors.TextPrimary) },
                        leadingIcon = {
                            Icon(Icons.Rounded.CloudSync, contentDescription = null, tint = QpColors.AccentInkBlue)
                        },
                        onClick = {
                            showAddMenu = false
                            onOpenGitHubSync()
                        }
                    )
                    HorizontalDivider(
                        color = QpColors.DividerStroke,
                        thickness = 0.8.dp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "同步退出",
                                color = QpColors.StatusCancelRed,
                                fontWeight = FontWeight.Medium
                            )
                        },
                        leadingIcon = {
                            Icon(
                                Icons.AutoMirrored.Rounded.ExitToApp,
                                contentDescription = null,
                                tint = QpColors.StatusCancelRed
                            )
                        },
                        onClick = {
                            showAddMenu = false
                            onExitApp()
                        }
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = 18.dp,
                        end = 16.dp,
                        top = if (isCompactTablet) 8.dp else 12.dp,
                        bottom = if (isCompactTablet) 6.dp else 10.dp
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (currentFolderPath.isEmpty()) {
                    Box(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { showAddMenu = true }
                                .padding(end = 6.dp, top = 2.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_brand_logo),
                                contentDescription = "静听菜单",
                                modifier = Modifier
                                    .size(if (isCompactTablet) 34.dp else 40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "静听",
                                        fontFamily = FontFamily.Serif,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 18.sp,
                                        lineHeight = 20.sp,
                                        color = QpColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.width(2.dp))
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = "展开菜单",
                                        tint = QpColors.TextSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                if (appVersionName.isNotBlank()) {
                                    Text(
                                        text = "v$appVersionName",
                                        fontSize = 11.sp,
                                        lineHeight = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = QpColors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        LibraryActionMenu()
                    }
                } else {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回",
                            tint = QpColors.TextPrimary
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { showAddMenu = true }
                                .padding(horizontal = 4.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_brand_logo),
                                contentDescription = "静听菜单",
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(RoundedCornerShape(7.dp))
                            )
                            Spacer(modifier = Modifier.width(7.dp))
                            Text(
                                text = currentFolderPath.substringAfterLast('/'),
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.Bold,
                                fontSize = 19.sp,
                                color = QpColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "展开菜单",
                                tint = QpColors.TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        LibraryActionMenu()
                    }
                }

                // Wi-Fi Transfer Icon Button
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(QpColors.ContainerLinen.copy(alpha = 0.72f))
                        .border(1.dp, QpColors.DividerStroke, CircleShape)
                        .clickable(onClick = onOpenWiFiTransfer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Wifi,
                        contentDescription = "Wi-Fi 传书",
                        tint = QpColors.AccentInkBlue,
                        modifier = Modifier.size(19.dp)
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                // Listening Log History Button
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(QpColors.ContainerLinen.copy(alpha = 0.72f))
                        .border(1.dp, QpColors.DividerStroke, CircleShape)
                        .clickable(onClick = onOpenListeningLog),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = "收听日志",
                        tint = QpColors.AccentInkBlue,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        // Scrollable List with Left-Rail Immediate Drag Select + Long-Press Drag Select
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { listHeightPx = it.height }
                .pointerInput(isSelectionMode, selectablePaths) {
                    if (!isSelectionMode) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(
                            requireUnconsumed = false,
                            pass = PointerEventPass.Initial
                        )
                        if (down.position.x <= leftRailWidthPx) {
                            val touchSlop = viewConfiguration.touchSlop
                            var dragStarted = false
                            var prevY = down.position.y
                            while (true) {
                                val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    if (dragStarted) {
                                        endDragSelection()
                                    }
                                    break
                                }
                                val dx = change.position.x - down.position.x
                                val dy = change.position.y - down.position.y
                                if (!dragStarted) {
                                    if (abs(dy) > touchSlop && abs(dy) >= abs(dx)) {
                                        dragStarted = true
                                        change.consume()
                                        startDragSelectionAt(down.position.y)
                                        updateDragSelectionAt(change.position.y)
                                    } else if (abs(dx) > touchSlop && abs(dx) > abs(dy)) {
                                        break
                                    }
                                } else {
                                    change.consume()
                                    if (abs(change.position.y - prevY) > 1f) {
                                        prevY = change.position.y
                                        updateDragSelectionAt(change.position.y)
                                    }
                                }
                            }
                        }
                    }
                }
                .pointerInput(isSelectionMode, selectablePaths) {
                    if (!isSelectionMode) return@pointerInput
                    detectDragGesturesAfterLongPress(
                        onDragStart = { offset -> startDragSelectionAt(offset.y) },
                        onDrag = { change, _ ->
                            change.consume()
                            updateDragSelectionAt(change.position.y)
                        },
                        onDragEnd = { endDragSelection() },
                        onDragCancel = { endDragSelection() }
                    )
                }
        ) {
            LazyColumn(
                state = lazyListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 6.dp,
                    bottom = if (hasBottomMiniBar) 104.dp else 28.dp
                )
            ) {
                if (!isSelectionMode && resumeTrack != null) {
                    item(key = "resume_card") {
                        val prog = progressState.tracks[resumeTrack.relativePath]
                        val effectiveDur = cachedDurations[resumeTrack.relativePath]
                            ?: resumeTrack.durationMs
                            ?: prog?.durationMs
                            ?: 0L
                        val isPlayingThis = playbackState.currentTrack?.relativePath == resumeTrack.relativePath &&
                            playbackState.isPlaying
                        val displayPos = if (playbackState.currentTrack?.relativePath == resumeTrack.relativePath) {
                            playbackState.currentPositionMs
                        } else {
                            prog?.positionMs ?: 0L
                        }

                        ResumeCard(
                            title = resumeTrack.title,
                            folderName = resumeTrack.displayFolderName,
                            positionMs = displayPos,
                            durationMs = effectiveDur,
                            isPlaying = isPlayingThis,
                            label = if (currentFolderPath.isEmpty()) "继续播放" else "本目录上次听到",
                            compact = isCompactTablet,
                            onClick = {
                                if (playbackState.currentTrack?.relativePath == resumeTrack.relativePath) {
                                    onTogglePlayPause()
                                } else {
                                    onPlayTrack(resumeTrack, listing.tracks)
                                }
                            }
                        )
                        Spacer(modifier = Modifier.height(if (isCompactTablet) 10.dp else 16.dp))
                    }
                }

                if (listing.folders.isNotEmpty()) {
                    item(key = "folders_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 4.dp, end = 4.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "文件夹（${listing.folders.size}）",
                                fontSize = 13.sp,
                                color = QpColors.TextSecondary
                            )
                            if (listing.tracks.isEmpty() && !isSelectionMode) {
                                SortPillButton(
                                    sortOption = currentSortOption,
                                    onClick = onOpenSortSheet
                                )
                            }
                        }
                    }

                    itemsIndexed(
                        items = listing.folders,
                        key = { _, folder -> "item:${folder.relativePath}" }
                    ) { index, folder ->
                        val isFirst = index == 0
                        val isLast = index == listing.folders.lastIndex
                        val isSelected = folder.relativePath in selectedPaths

                        GroupedRowShell(isFirst = isFirst, isLast = isLast, isSelected = isSelected) {
                            FolderRowItem(
                                folder = folder,
                                isSelectionMode = isSelectionMode,
                                isSelected = isSelected,
                                compact = isCompactTablet,
                                onClick = {
                                    if (isSelectionMode) {
                                        selectedPaths = if (isSelected) {
                                            selectedPaths - folder.relativePath
                                        } else {
                                            selectedPaths + folder.relativePath
                                        }
                                    } else {
                                        onOpenFolder(folder.relativePath)
                                    }
                                },
                                onLongClick = {
                                    if (!isSelectionMode) {
                                        actionTarget = ItemActionTarget(
                                            relativePath = folder.relativePath,
                                            displayName = folder.name,
                                            isDirectory = true
                                        )
                                    }
                                }
                            )
                        }
                        if (isLast) {
                            Spacer(modifier = Modifier.height(if (isCompactTablet) 10.dp else 16.dp))
                        }
                    }
                }

                if (listing.tracks.isNotEmpty()) {
                    item(key = "tracks_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 4.dp, end = 4.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "当前目录音频（${listing.tracks.size}）",
                                fontSize = 13.sp,
                                color = QpColors.TextSecondary
                            )
                            if (!isSelectionMode) {
                                SortPillButton(
                                    sortOption = currentSortOption,
                                    onClick = onOpenSortSheet
                                )
                            }
                        }
                    }

                    itemsIndexed(
                        items = listing.tracks,
                        key = { _, track -> "item:${track.relativePath}" }
                    ) { index, track ->
                        val isFirst = index == 0
                        val isLast = index == listing.tracks.lastIndex
                        val isSelected = track.relativePath in selectedPaths
                        val isCurrent = playbackState.currentTrack?.relativePath == track.relativePath
                        val prog = progressState.tracks[track.relativePath]
                        val durMs = cachedDurations[track.relativePath]
                            ?: track.durationMs
                            ?: prog?.durationMs
                            ?: 0L
                        val posMs = if (isCurrent) playbackState.currentPositionMs else (prog?.positionMs ?: 0L)

                        GroupedRowShell(
                            isFirst = isFirst,
                            isLast = isLast,
                            isSelected = isSelected,
                            isHighlighted = highlightedTrackPath == track.relativePath
                        ) {
                            TrackRowItem(
                                track = track,
                                progress = prog,
                                positionMs = posMs,
                                durationMs = durMs,
                                isCurrent = isCurrent,
                                isSelectionMode = isSelectionMode,
                                isSelected = isSelected,
                                compact = isCompactTablet,
                                onClick = {
                                    if (isSelectionMode) {
                                        selectedPaths = if (isSelected) {
                                            selectedPaths - track.relativePath
                                        } else {
                                            selectedPaths + track.relativePath
                                        }
                                    } else if (isCurrent) {
                                        onTogglePlayPause()
                                    } else {
                                        onPlayTrack(track, listing.tracks)
                                    }
                                },
                                onLongClick = {
                                    if (!isSelectionMode) {
                                        actionTarget = ItemActionTarget(
                                            relativePath = track.relativePath,
                                            displayName = track.title,
                                            isDirectory = false,
                                            isCompleted = prog?.isCompleted == true
                                        )
                                    }
                                }
                            )
                        }
                    }
                }

                if (listing.folders.isEmpty() && listing.tracks.isEmpty()) {
                    item(key = "empty_state") {
                        EmptyLibraryCard(
                            onOpenWiFiTransfer = onOpenWiFiTransfer,
                            onImportAudioFiles = onImportAudioFiles,
                            onImportFolderTree = onImportFolderTree
                        )
                    }
                }
            }

            if (locateTargetTrack != null && !isSelectionMode) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(
                            end = 16.dp,
                            bottom = if (hasBottomMiniBar) 96.dp else 18.dp
                        )
                        .shadow(4.dp, CircleShape, ambientColor = QpColors.TextPrimary.copy(alpha = 0.12f))
                        .clip(CircleShape)
                        .background(QpColors.SurfaceIvory)
                        .border(1.dp, QpColors.AccentInkBlue.copy(alpha = 0.32f), CircleShape)
                        .clickable(onClick = ::locateLatestTrackInFolder)
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MyLocation,
                        contentDescription = "定位本目录最近播放",
                        tint = QpColors.AccentInkBlue,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "定位",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = QpColors.AccentInkBlue
                    )
                }
            }
        }
    }

    if (showBatchDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showBatchDeleteConfirm = false },
            containerColor = QpColors.SurfaceIvory,
            title = {
                Text("确认批量删除", fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold)
            },
            text = {
                Text("删除已选的 ${selectedPaths.size} 项？文件夹内音频将一并删除且不可恢复。")
            },
            confirmButton = {
                Button(
                    onClick = {
                        val toDelete = selectedPaths.toList()
                        showBatchDeleteConfirm = false
                        selectedPaths = emptySet()
                        onSelectionModeChange(false)
                        onDeleteItems(toDelete)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = QpColors.StatusCancelRed)
                ) {
                    Text("确认删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { showBatchDeleteConfirm = false }) {
                    Text("取消", color = QpColors.TextSecondary)
                }
            }
        )
    }

    if (showNewFolderDialog) {
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            containerColor = QpColors.SurfaceIvory,
            title = {
                Text("新建文件夹", fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold)
            },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    placeholder = { Text("输入文件夹名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = newFolderName.trim()
                        if (trimmed.isNotEmpty()) {
                            onCreateFolder(trimmed)
                            showNewFolderDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = QpColors.AccentInkBlue)
                ) {
                    Text("创建")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderDialog = false }) {
                    Text("取消", color = QpColors.TextSecondary)
                }
            }
        )
    }

    actionTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { actionTarget = null },
            containerColor = QpColors.SurfaceIvory,
            title = {
                Text(
                    text = target.displayName,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            selectedPaths = setOf(target.relativePath)
                            onSelectionModeChange(true)
                            actionTarget = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("批量选择", color = QpColors.AccentInkBlue, modifier = Modifier.fillMaxWidth())
                    }
                    if (!target.isDirectory) {
                        val trackObj = listing.tracks.firstOrNull { it.relativePath == target.relativePath }
                        if (trackObj != null) {
                            TextButton(
                                onClick = {
                                    onToggleTrackCompleted(trackObj)
                                    actionTarget = null
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (target.isCompleted) "标记为未听完" else "标记为已听完",
                                    color = QpColors.AccentInkBlue,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                    TextButton(
                        onClick = {
                            renameText = target.displayName
                            renameTarget = target
                            actionTarget = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("重命名", color = QpColors.TextPrimary, modifier = Modifier.fillMaxWidth())
                    }
                    TextButton(
                        onClick = {
                            onDeleteItem(target.relativePath)
                            actionTarget = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("删除", color = QpColors.StatusCancelRed, modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { actionTarget = null }) {
                    Text("关闭", color = QpColors.TextSecondary)
                }
            }
        )
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = QpColors.SurfaceIvory,
            title = {
                Text(
                    text = if (target.isDirectory) "重命名文件夹" else "重命名音频",
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = renameText.trim()
                        if (trimmed.isNotEmpty()) {
                            onRenameItem(target.relativePath, trimmed)
                            renameTarget = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = QpColors.AccentInkBlue)
                ) {
                    Text("保存")
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text("取消", color = QpColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun SortPillButton(
    sortOption: FolderSortOption,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(QpColors.SurfaceIvory)
            .border(1.dp, QpColors.DividerStroke, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.Sort,
            contentDescription = "目录排序",
            tint = QpColors.AccentInkBlue,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = "${sortOption.field.label} ${sortOption.direction.symbol}",
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = QpColors.AccentInkBlue
        )
    }
}

@Composable
private fun SelectionTopBar(
    selectedCount: Int,
    allSelected: Boolean,
    onCancel: () -> Unit,
    onToggleSelectAll: () -> Unit,
    onDeleteClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 16.dp, top = 10.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onCancel) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "退出批量选择",
                tint = QpColors.TextPrimary
            )
        }
        Text(
            text = "已选 $selectedCount 项",
            fontFamily = FontFamily.Serif,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            color = QpColors.TextPrimary,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onToggleSelectAll) {
            Text(
                text = if (allSelected) "取消全选" else "全选",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = QpColors.AccentInkBlue
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(
                    if (selectedCount > 0) QpColors.StatusCancelRed else QpColors.ProgressTrack
                )
                .clickable(enabled = selectedCount > 0, onClick = onDeleteClick)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.DeleteSweep,
                contentDescription = null,
                tint = QpColors.SurfaceIvory,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = "删除",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = QpColors.SurfaceIvory
            )
        }
    }
}

@Composable
private fun GroupedRowShell(
    isFirst: Boolean,
    isLast: Boolean,
    isSelected: Boolean,
    isHighlighted: Boolean = false,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(
        topStart = if (isFirst) 18.dp else 0.dp,
        topEnd = if (isFirst) 18.dp else 0.dp,
        bottomStart = if (isLast) 18.dp else 0.dp,
        bottomEnd = if (isLast) 18.dp else 0.dp
    )
    val bg by animateColorAsState(
        targetValue = when {
            isSelected -> QpColors.AccentInkBlueTint
            isHighlighted -> QpColors.AccentAmberGold.copy(alpha = 0.22f)
            else -> QpColors.SurfaceIvory
        },
        animationSpec = tween(durationMillis = 350),
        label = "rowBg"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .drawBehind {
                val strokePx = 1.dp.toPx()
                val w = size.width
                val h = size.height
                val topR = if (isFirst) 18.dp.toPx() else 0f
                val botR = if (isLast) 18.dp.toPx() else 0f
                val half = strokePx / 2f

                // Left & right borders
                drawLine(QpColors.DividerStroke, Offset(half, topR), Offset(half, h - botR), strokePx)
                drawLine(QpColors.DividerStroke, Offset(w - half, topR), Offset(w - half, h - botR), strokePx)

                if (isFirst) {
                    val path = Path().apply {
                        moveTo(half, topR)
                        arcTo(
                            rect = androidx.compose.ui.geometry.Rect(half, half, topR * 2f, topR * 2f),
                            startAngleDegrees = 180f,
                            sweepAngleDegrees = 90f,
                            forceMoveTo = false
                        )
                        lineTo(w - topR, half)
                        arcTo(
                            rect = androidx.compose.ui.geometry.Rect(w - topR * 2f, half, w - half, topR * 2f),
                            startAngleDegrees = 270f,
                            sweepAngleDegrees = 90f,
                            forceMoveTo = false
                        )
                    }
                    drawPath(path, color = QpColors.DividerStroke, style = Stroke(width = strokePx))
                }

                if (isLast) {
                    val path = Path().apply {
                        moveTo(w - half, h - botR)
                        arcTo(
                            rect = androidx.compose.ui.geometry.Rect(w - botR * 2f, h - botR * 2f, w - half, h - half),
                            startAngleDegrees = 0f,
                            sweepAngleDegrees = 90f,
                            forceMoveTo = false
                        )
                        lineTo(botR, h - half)
                        arcTo(
                            rect = androidx.compose.ui.geometry.Rect(half, h - botR * 2f, botR * 2f, h - half),
                            startAngleDegrees = 90f,
                            sweepAngleDegrees = 90f,
                            forceMoveTo = false
                        )
                    }
                    drawPath(path, color = QpColors.DividerStroke, style = Stroke(width = strokePx))
                }
            }
    ) {
        content()
        if (!isLast) {
            HorizontalDivider(
                color = QpColors.DividerStroke,
                thickness = 0.8.dp,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
    }
}

@Composable
private fun SelectionCheckCircle(selected: Boolean) {
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(if (selected) QpColors.AccentInkBlue else QpColors.SurfaceIvory)
            .border(
                width = 1.6.dp,
                color = if (selected) QpColors.AccentInkBlue else QpColors.TextSecondary.copy(alpha = 0.55f),
                shape = CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "已选",
                tint = QpColors.SurfaceIvory,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

@Composable
private fun ResumeCard(
    title: String,
    folderName: String,
    positionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    label: String,
    compact: Boolean = false,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 3.dp,
                shape = RoundedCornerShape(18.dp),
                ambientColor = QpColors.TextPrimary.copy(alpha = 0.06f)
            )
            .clip(RoundedCornerShape(18.dp))
            .background(QpColors.SurfaceIvory)
            .border(1.dp, QpColors.DividerStroke, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(if (compact) 12.dp else 16.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp)
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(QpColors.ContainerLinen)
                .padding(horizontal = 9.dp, vertical = 4.dp)
        ) {
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = QpColors.TextSecondary
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(if (compact) 38.dp else 44.dp)
                    .clip(CircleShape)
                    .background(QpColors.AccentInkBlue),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = QpColors.SurfaceIvory,
                    modifier = Modifier.size(if (compact) 20.dp else 24.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp)
            ) {
                Text(
                    text = title,
                    fontSize = if (compact) 15.sp else 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = QpColors.TextPrimary,
                    maxLines = if (compact) 1 else 2,
                    overflow = TextOverflow.Ellipsis
                )
                val sub = buildString {
                    append(folderName)
                    if (positionMs > 1000L && durationMs > 0L) {
                        append(" · 已听 ${formatDurationMs(positionMs)} / ${formatDurationMs(durationMs)}")
                    } else if (positionMs > 1000L) {
                        append(" · 已听 ${formatDurationMs(positionMs)}")
                    }
                }
                Text(
                    text = sub,
                    fontSize = 13.sp,
                    color = QpColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (durationMs > 0L) {
            val ratio = (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(QpColors.ProgressTrack)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(ratio)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(QpColors.AccentInkBlue)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderRowItem(
    folder: LibraryFolder,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    compact: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = if (compact) 10.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isSelectionMode) {
            SelectionCheckCircle(selected = isSelected)
            Spacer(modifier = Modifier.width(14.dp))
        }

        Icon(
            imageVector = Icons.Outlined.Folder,
            contentDescription = null,
            tint = QpColors.AccentAmberGold,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 3.dp)
        ) {
            Text(
                text = folder.name,
                fontSize = if (compact) 15.sp else 16.sp,
                fontWeight = FontWeight.Medium,
                color = QpColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val subtitle = buildString {
                append("${folder.trackCount} 集")
                if (folder.resumeIndex != null) {
                    append(" · 续播至第 ${folder.resumeIndex} 集")
                } else if (folder.subfolderCount > 0) {
                    append(" · ${folder.subfolderCount} 个子文件夹")
                }
            }
            Text(
                text = subtitle,
                fontSize = 13.sp,
                color = QpColors.TextSecondary,
                maxLines = 1
            )
        }
        if (!isSelectionMode) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = QpColors.TextSecondary.copy(alpha = 0.7f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackRowItem(
    track: AudioTrack,
    progress: TrackProgress?,
    positionMs: Long,
    durationMs: Long,
    isCurrent: Boolean,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    compact: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val isCompleted = progress?.isCompleted == true
    val showProgressBar = (isCurrent || (!isCompleted && positionMs > 1500L)) && durationMs > 0L

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = if (compact) 10.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isSelectionMode) {
            SelectionCheckCircle(selected = isSelected)
            Spacer(modifier = Modifier.width(14.dp))
        }

        if (isCurrent) {
            WaveformIcon(
                modifier = Modifier
                    .padding(end = 14.dp)
                    .size(22.dp),
                color = QpColors.AccentInkBlue
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp)
        ) {
            Text(
                text = track.title,
                fontSize = if (compact) 15.sp else 16.sp,
                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                color = if (isCurrent) QpColors.AccentInkBlue else QpColors.TextPrimary,
                maxLines = if (compact) 1 else 2,
                overflow = TextOverflow.Ellipsis
            )

            val meta = buildString {
                if (showProgressBar) {
                    append("${formatDurationMs(positionMs)} / ${formatDurationMs(durationMs)}")
                } else {
                    if (durationMs > 0L) {
                        append(formatDurationMs(durationMs))
                        append(" · ")
                    }
                    append(formatBytes(track.fileSize))
                }
            }
            Text(
                text = meta,
                fontSize = 13.sp,
                color = if (isCurrent) QpColors.AccentInkBlue else QpColors.TextSecondary
            )

            if (showProgressBar) {
                val ratio = (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                Spacer(modifier = Modifier.height(2.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.5.dp)
                        .clip(CircleShape)
                        .background(QpColors.ProgressTrack)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(ratio)
                            .height(3.5.dp)
                            .clip(CircleShape)
                            .background(QpColors.AccentInkBlue)
                    )
                }
            }
        }

        if (isCompleted && !isCurrent && !isSelectionMode) {
            Spacer(modifier = Modifier.width(10.dp))
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "已听完",
                tint = QpColors.StatusMossGreen,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun EmptyLibraryCard(
    onOpenWiFiTransfer: () -> Unit,
    onImportAudioFiles: () -> Unit,
    onImportFolderTree: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(QpColors.SurfaceIvory)
            .border(1.dp, QpColors.DividerStroke, RoundedCornerShape(18.dp))
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Headphones,
            contentDescription = null,
            tint = QpColors.AccentInkBlue.copy(alpha = 0.7f),
            modifier = Modifier.size(48.dp)
        )
        Text(
            text = "当前文件夹暂无音频",
            fontFamily = FontFamily.Serif,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = QpColors.TextPrimary
        )
        Text(
            text = "可通过 Wi-Fi 传书或本机导入添加音频",
            fontSize = 13.sp,
            color = QpColors.TextSecondary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onOpenWiFiTransfer,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = QpColors.AccentInkBlue)
            ) {
                Icon(Icons.Rounded.Wifi, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Wi-Fi 传书")
            }
            OutlinedButton(
                onClick = onImportAudioFiles,
                shape = CircleShape
            ) {
                Text("导入音频", color = QpColors.AccentInkBlue)
            }
        }
        TextButton(onClick = onImportFolderTree) {
            Text("导入目录", fontSize = 13.sp, color = QpColors.TextSecondary)
        }
    }
}
