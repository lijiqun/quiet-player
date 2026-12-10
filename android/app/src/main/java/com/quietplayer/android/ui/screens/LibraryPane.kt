package com.quietplayer.android.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Headphones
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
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
import com.quietplayer.android.model.LibraryFolder
import com.quietplayer.android.model.PlaybackUiState
import com.quietplayer.android.model.TrackProgress
import com.quietplayer.android.model.formatBytes
import com.quietplayer.android.model.formatDurationMs
import com.quietplayer.android.ui.components.WaveformIcon
import com.quietplayer.android.ui.theme.QpColors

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
    onNavigateBack: () -> Unit,
    onOpenFolder: (String) -> Unit,
    onPlayTrack: (AudioTrack, List<AudioTrack>) -> Unit,
    onTogglePlayPause: () -> Unit,
    onOpenWiFiTransfer: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onImportAudioFiles: () -> Unit,
    onImportFolderTree: () -> Unit,
    onRenameItem: (String, String) -> Unit,
    onDeleteItem: (String) -> Unit,
    onToggleTrackCompleted: (AudioTrack) -> Unit,
    modifier: Modifier = Modifier
) {
    var showAddMenu by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var actionTarget by remember { mutableStateOf<ItemActionTarget?>(null) }
    var renameTarget by remember { mutableStateOf<ItemActionTarget?>(null) }
    var renameText by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(QpColors.BgParchment)
    ) {
        // Top Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 16.dp, top = 12.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (currentFolderPath.isEmpty()) {
                Image(
                    painter = painterResource(id = R.drawable.ic_brand_logo),
                    contentDescription = "静听",
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "本地资料库",
                    fontSize = 15.sp,
                    color = QpColors.TextSecondary,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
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
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = currentFolderPath.substringAfterLast('/'),
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    color = QpColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            // Wi-Fi Transfer Pill
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(QpColors.ContainerLinen.copy(alpha = 0.72f))
                    .border(1.dp, QpColors.DividerStroke, CircleShape)
                    .clickable(onClick = onOpenWiFiTransfer)
                    .padding(horizontal = 13.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Wifi,
                    contentDescription = null,
                    tint = QpColors.AccentInkBlue,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Wi-Fi 传书",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = QpColors.TextPrimary
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Add Button + Menu
            Box {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(QpColors.ContainerLinen.copy(alpha = 0.72f))
                        .border(1.dp, QpColors.DividerStroke, CircleShape)
                        .clickable { showAddMenu = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "添加音频或文件夹",
                        tint = QpColors.TextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                DropdownMenu(
                    expanded = showAddMenu,
                    onDismissRequest = { showAddMenu = false },
                    containerColor = QpColors.SurfaceIvory
                ) {
                    DropdownMenuItem(
                        text = { Text("新建文件夹", color = QpColors.TextPrimary) },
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
                        text = { Text("导入音频文件", color = QpColors.TextPrimary) },
                        leadingIcon = {
                            Icon(Icons.Outlined.AudioFile, contentDescription = null, tint = QpColors.AccentInkBlue)
                        },
                        onClick = {
                            showAddMenu = false
                            onImportAudioFiles()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("导入整个文件夹", color = QpColors.TextPrimary) },
                        leadingIcon = {
                            Icon(Icons.Outlined.Folder, contentDescription = null, tint = QpColors.AccentAmberGold)
                        },
                        onClick = {
                            showAddMenu = false
                            onImportFolderTree()
                        }
                    )
                }
            }
        }

        // Scrollable Content
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 6.dp,
                bottom = if (hasBottomMiniBar) 104.dp else 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (resumeTrack != null) {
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
                        onClick = {
                            if (playbackState.currentTrack?.relativePath == resumeTrack.relativePath) {
                                onTogglePlayPause()
                            } else {
                                onPlayTrack(resumeTrack, listing.tracks)
                            }
                        }
                    )
                }
            }

            if (listing.folders.isNotEmpty()) {
                item(key = "folders_section") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "文件夹（${listing.folders.size}）",
                            fontSize = 13.sp,
                            color = QpColors.TextSecondary,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                        SurfaceGroupCard {
                            listing.folders.forEachIndexed { index, folder ->
                                FolderRowItem(
                                    folder = folder,
                                    onClick = { onOpenFolder(folder.relativePath) },
                                    onLongClick = {
                                        actionTarget = ItemActionTarget(
                                            relativePath = folder.relativePath,
                                            displayName = folder.name,
                                            isDirectory = true
                                        )
                                    }
                                )
                                if (index < listing.folders.lastIndex) {
                                    HorizontalDivider(
                                        color = QpColors.DividerStroke,
                                        thickness = 0.8.dp,
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (listing.tracks.isNotEmpty()) {
                item(key = "tracks_section") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "当前目录音频（${listing.tracks.size}）",
                            fontSize = 13.sp,
                            color = QpColors.TextSecondary,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                        SurfaceGroupCard {
                            listing.tracks.forEachIndexed { index, track ->
                                val isCurrent = playbackState.currentTrack?.relativePath == track.relativePath
                                val prog = progressState.tracks[track.relativePath]
                                val durMs = cachedDurations[track.relativePath]
                                    ?: track.durationMs
                                    ?: prog?.durationMs
                                    ?: 0L
                                val posMs = if (isCurrent) playbackState.currentPositionMs else (prog?.positionMs ?: 0L)

                                TrackRowItem(
                                    track = track,
                                    progress = prog,
                                    positionMs = posMs,
                                    durationMs = durMs,
                                    isCurrent = isCurrent,
                                    onClick = {
                                        if (isCurrent) {
                                            onTogglePlayPause()
                                        } else {
                                            onPlayTrack(track, listing.tracks)
                                        }
                                    },
                                    onLongClick = {
                                        actionTarget = ItemActionTarget(
                                            relativePath = track.relativePath,
                                            displayName = track.title,
                                            isDirectory = false,
                                            isCompleted = prog?.isCompleted == true
                                        )
                                    }
                                )
                                if (index < listing.tracks.lastIndex) {
                                    HorizontalDivider(
                                        color = QpColors.DividerStroke,
                                        thickness = 0.8.dp,
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )
                                }
                            }
                        }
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
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
private fun SurfaceGroupCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 2.dp,
                shape = RoundedCornerShape(18.dp),
                ambientColor = QpColors.TextPrimary.copy(alpha = 0.05f)
            )
            .clip(RoundedCornerShape(18.dp))
            .background(QpColors.SurfaceIvory)
            .border(1.dp, QpColors.DividerStroke, RoundedCornerShape(18.dp))
    ) {
        content()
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
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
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
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(QpColors.AccentInkBlue),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = QpColors.SurfaceIvory,
                    modifier = Modifier.size(24.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = QpColors.TextPrimary,
                    maxLines = 2,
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
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Outlined.Folder,
            contentDescription = null,
            tint = QpColors.AccentAmberGold,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = folder.name,
                fontSize = 16.sp,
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
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = QpColors.TextSecondary.copy(alpha = 0.7f),
            modifier = Modifier.size(20.dp)
        )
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
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val isCompleted = progress?.isCompleted == true
    val showProgressBar = (isCurrent || (!isCompleted && positionMs > 1500L)) && durationMs > 0L

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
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
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = track.title,
                fontSize = 16.sp,
                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                color = if (isCurrent) QpColors.AccentInkBlue else QpColors.TextPrimary,
                maxLines = 2,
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

        if (isCompleted && !isCurrent) {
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
            text = "点击右上角「Wi-Fi 传书」从电脑批量上传，或直接从本机导入音频和整个文件夹。",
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
            Text("或导入本机整个文件夹", fontSize = 13.sp, color = QpColors.TextSecondary)
        }
    }
}
