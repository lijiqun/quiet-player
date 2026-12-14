package com.quietplayer.android.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Timelapse
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quietplayer.android.model.PlaybackUiState
import com.quietplayer.android.model.SleepTimerMode
import com.quietplayer.android.model.formatCountdownSeconds
import com.quietplayer.android.model.formatDurationMs
import com.quietplayer.android.model.formatRateLabel
import com.quietplayer.android.ui.components.BookCoverArtwork
import com.quietplayer.android.ui.components.CrescentMoonIcon
import com.quietplayer.android.ui.theme.QpColors
import kotlin.math.abs

@Composable
fun PlayerPane(
    playbackState: PlaybackUiState,
    isEmbeddedPane: Boolean,
    coverBitmap: ImageBitmap? = null,
    onCollapse: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSkipBackward: () -> Unit,
    onSkipForward: () -> Unit,
    onPlayPrevious: () -> Unit,
    onPlayNext: () -> Unit,
    onOpenSpeedSheet: () -> Unit,
    onOpenSleepSheet: () -> Unit,
    onOpenQueueSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    val track = playbackState.currentTrack
    if (track == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(QpColors.BgParchment)
                .padding(32.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CrescentMoonIcon(modifier = Modifier.size(48.dp), color = QpColors.AccentAmberGold)
                Text(
                    text = "静听播放器",
                    fontFamily = FontFamily.Serif,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = QpColors.TextPrimary
                )
                Text(
                    text = "从左侧选择音频播放，或通过 Wi-Fi 传书导入",
                    fontSize = 14.sp,
                    color = QpColors.TextSecondary,
                    textAlign = TextAlign.Center
                )
            }
        }
        return
    }

    var isDragging by remember { mutableStateOf(false) }
    var dragRatio by remember { mutableFloatStateOf(0f) }
    var showMoreMenu by remember { mutableStateOf(false) }

    val totalMs = playbackState.durationMs.coerceAtLeast(1L)
    val currentRatio = if (isDragging) {
        dragRatio
    } else {
        (playbackState.currentPositionMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
    }
    val displayedMs = (currentRatio * totalMs).toLong()
    val remainingMs = (playbackState.durationMs - displayedMs).coerceAtLeast(0L)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(QpColors.BgParchment),
        contentAlignment = Alignment.Center
    ) {
        val compactTablet = isEmbeddedPane
        val sleepBadgeText: String? = when (val mode = playbackState.sleepTimerMode) {
            SleepTimerMode.Off -> null
            is SleepTimerMode.AfterEpisodes -> "播完剩余 ${mode.remaining} 集后自动停止"
            is SleepTimerMode.AfterMinutes -> "定时停止 · ${formatCountdownSeconds(playbackState.sleepRemainingSeconds)}"
        }
        val coverHeightReserve = if (sleepBadgeText != null) 332.dp else 296.dp
        val coverSize = minOf(
            (maxHeight - coverHeightReserve).coerceIn(112.dp, 220.dp),
            (maxWidth * 0.46f).coerceIn(112.dp, 220.dp)
        )
        val needFallbackScroll = if (compactTablet) maxHeight < 420.dp else true

        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxSize()
                .then(if (needFallbackScroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(horizontal = 24.dp, vertical = if (compactTablet) 10.dp else 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = if (!needFallbackScroll) Arrangement.Center else Arrangement.Top
        ) {
            // Top bar
            if (!isEmbeddedPane) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onCollapse) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "收起播放器",
                            tint = QpColors.TextPrimary,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Text(
                        text = track.displayFolderName,
                        fontSize = 15.sp,
                        color = QpColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                    Box {
                        IconButton(onClick = { showMoreMenu = true }) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "更多选项",
                                tint = QpColors.TextPrimary
                            )
                        }
                        DropdownMenu(
                            expanded = showMoreMenu,
                            onDismissRequest = { showMoreMenu = false },
                            containerColor = QpColors.SurfaceIvory
                        ) {
                            DropdownMenuItem(
                                text = { Text("睡眠定时") },
                                onClick = {
                                    showMoreMenu = false
                                    onOpenSleepSheet()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("播放倍速") },
                                onClick = {
                                    showMoreMenu = false
                                    onOpenSpeedSheet()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("播放队列") },
                                onClick = {
                                    showMoreMenu = false
                                    onOpenQueueSheet()
                                }
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = "${track.displayFolderName} · 第 ${playbackState.currentIndex + 1} / ${playbackState.queue.size.coerceAtLeast(1)} 集",
                    fontSize = 13.sp,
                    color = QpColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (compactTablet) {
                if (sleepBadgeText != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    SleepTimerBannerPill(
                        text = sleepBadgeText,
                        onClick = onOpenSleepSheet
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                BookCoverArtwork(
                    folderName = track.displayFolderName,
                    isPlaying = playbackState.isPlaying,
                    coverBitmap = coverBitmap,
                    compact = coverSize < 175.dp,
                    modifier = Modifier.size(coverSize)
                )
                Spacer(modifier = Modifier.height(14.dp))
            } else {
                Spacer(modifier = Modifier.weight(0.5f, fill = true))
                if (sleepBadgeText != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    SleepTimerBannerPill(
                        text = sleepBadgeText,
                        onClick = onOpenSleepSheet
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
                BookCoverArtwork(
                    folderName = track.displayFolderName,
                    isPlaying = playbackState.isPlaying,
                    coverBitmap = coverBitmap,
                    modifier = Modifier
                        .fillMaxWidth(0.76f)
                        .widthIn(max = 300.dp)
                )
                Spacer(modifier = Modifier.height(24.dp))
            }

            // Title & Episode index
            Text(
                text = track.title,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                fontSize = if (compactTablet) 19.sp else 22.sp,
                lineHeight = if (compactTablet) 24.sp else 30.sp,
                color = QpColors.TextPrimary,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (!isEmbeddedPane) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "${track.displayFolderName} · 第 ${playbackState.currentIndex + 1} / ${playbackState.queue.size.coerceAtLeast(1)} 集",
                    fontSize = 14.sp,
                    color = QpColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(if (compactTablet) 10.dp else 20.dp))

            // Custom Circle-Thumb Slider & Time Labels
            QpCircleSlider(
                value = currentRatio,
                isDragging = isDragging,
                compact = compactTablet,
                onValueChange = { newVal ->
                    isDragging = true
                    dragRatio = newVal
                },
                onValueChangeFinished = { finalVal ->
                    val targetMs = (finalVal * totalMs).toLong()
                    isDragging = false
                    onSeekTo(targetMs)
                },
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = formatDurationMs(displayedMs),
                    fontSize = 12.sp,
                    color = QpColors.TextSecondary
                )
                Text(
                    text = "-${formatDurationMs(remainingMs)}",
                    fontSize = 12.sp,
                    color = QpColors.TextSecondary
                )
            }

            Spacer(modifier = Modifier.height(if (compactTablet) 8.dp else 16.dp))

            // 5 Playback Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onPlayPrevious,
                    enabled = playbackState.canPlayPrevious || playbackState.currentPositionMs > 5000L,
                    modifier = Modifier.size(if (compactTablet) 42.dp else 44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = "上一集",
                        tint = QpColors.AccentInkBlue,
                        modifier = Modifier.size(if (compactTablet) 28.dp else 30.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(if (compactTablet) 42.dp else 46.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onSkipBackward),
                    contentAlignment = Alignment.Center
                ) {
                    SkipSecondsIcon(isForward = false, label = "15")
                }

                Box(
                    modifier = Modifier.size(if (compactTablet) 64.dp else 72.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(if (compactTablet) 60.dp else 68.dp)
                            .clip(CircleShape)
                            .background(QpColors.AccentInkBlue)
                            .clickable(onClick = onTogglePlayPause),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (playbackState.isPlaying) "暂停" else "播放",
                            tint = QpColors.SurfaceIvory,
                            modifier = Modifier.size(if (compactTablet) 32.dp else 36.dp)
                        )
                    }
                    if (playbackState.isSleepLocked && !playbackState.isPlaying) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(if (compactTablet) 22.dp else 24.dp)
                                .clip(CircleShape)
                                .background(QpColors.AccentAmberGold)
                                .border(2.dp, QpColors.BgParchment, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "需要系统解锁",
                                tint = QpColors.SurfaceIvory,
                                modifier = Modifier.size(if (compactTablet) 12.dp else 13.dp)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .size(if (compactTablet) 42.dp else 46.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onSkipForward),
                    contentAlignment = Alignment.Center
                ) {
                    SkipSecondsIcon(isForward = true, label = "30")
                }

                IconButton(
                    onClick = onPlayNext,
                    enabled = playbackState.canPlayNext,
                    modifier = Modifier.size(if (compactTablet) 42.dp else 44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = "下一集",
                        tint = if (playbackState.canPlayNext) QpColors.AccentInkBlue else QpColors.ProgressTrack,
                        modifier = Modifier.size(if (compactTablet) 28.dp else 30.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(if (compactTablet) 12.dp else 22.dp))

            // 3 Unified Bottom Action Icon Cards
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val speedActive = abs(playbackState.playbackRate - 1.0f) >= 0.02f
                ActionIconCard(
                    modifier = Modifier.weight(1f),
                    isHighlighted = speedActive,
                    label = formatRateLabel(playbackState.playbackRate),
                    labelColor = if (speedActive) QpColors.AccentInkBlue else QpColors.TextSecondary,
                    compact = compactTablet,
                    onClick = onOpenSpeedSheet
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Speed,
                        contentDescription = "倍速",
                        tint = if (speedActive) QpColors.AccentInkBlue else QpColors.TextPrimary,
                        modifier = Modifier.size(if (compactTablet) 20.dp else 22.dp)
                    )
                }

                val sleepActive = playbackState.sleepTimerMode.isActive
                val sleepLabel = when (val mode = playbackState.sleepTimerMode) {
                    SleepTimerMode.Off -> "定时"
                    is SleepTimerMode.AfterEpisodes -> "剩 ${mode.remaining} 集"
                    is SleepTimerMode.AfterMinutes -> formatCountdownSeconds(playbackState.sleepRemainingSeconds)
                }
                ActionIconCard(
                    modifier = Modifier.weight(1f),
                    isHighlighted = sleepActive,
                    label = sleepLabel,
                    labelColor = if (sleepActive) QpColors.AccentInkBlue else QpColors.TextSecondary,
                    compact = compactTablet,
                    onClick = onOpenSleepSheet
                ) {
                    if (playbackState.sleepTimerMode is SleepTimerMode.AfterMinutes) {
                        Icon(
                            imageVector = Icons.Rounded.Timelapse,
                            contentDescription = "睡眠定时",
                            tint = QpColors.AccentInkBlue,
                            modifier = Modifier.size(if (compactTablet) 20.dp else 22.dp)
                        )
                    } else {
                        CrescentMoonIcon(
                            modifier = Modifier.size(if (compactTablet) 18.dp else 20.dp),
                            color = if (sleepActive) QpColors.AccentAmberGold else QpColors.TextPrimary
                        )
                    }
                }

                ActionIconCard(
                    modifier = Modifier.weight(1f),
                    isHighlighted = false,
                    label = "目录",
                    labelColor = QpColors.TextSecondary,
                    compact = compactTablet,
                    onClick = onOpenQueueSheet
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                        contentDescription = "目录",
                        tint = QpColors.TextPrimary,
                        modifier = Modifier.size(if (compactTablet) 21.dp else 23.dp)
                    )
                }
            }

            if (!compactTablet) {
                Spacer(modifier = Modifier.weight(0.5f, fill = true))
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun ActionIconCard(
    modifier: Modifier = Modifier,
    isHighlighted: Boolean,
    label: String,
    labelColor: androidx.compose.ui.graphics.Color,
    compact: Boolean = false,
    onClick: () -> Unit,
    iconContent: @Composable () -> Unit
) {
    val bg = if (isHighlighted) QpColors.AccentInkBlueTint else QpColors.SurfaceIvory
    val borderColor = if (isHighlighted) QpColors.AccentInkBlue else QpColors.DividerStroke
    val borderWidth = if (isHighlighted) 1.5.dp else 1.dp

    Column(
        modifier = modifier
            .height(if (compact) 52.dp else 64.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(borderWidth, borderColor, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier.size(if (compact) 20.dp else 24.dp),
            contentAlignment = Alignment.Center
        ) {
            iconContent()
        }
        Spacer(modifier = Modifier.height(if (compact) 3.dp else 5.dp))
        Text(
            text = label,
            fontSize = if (compact) 11.sp else 12.sp,
            fontWeight = if (isHighlighted) FontWeight.SemiBold else FontWeight.Medium,
            color = labelColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SkipSecondsIcon(isForward: Boolean, label: String) {
    Box(
        modifier = Modifier.size(36.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val s = size.minDimension / 36f
            val stroke = Stroke(width = 2.2f * s, cap = StrokeCap.Round)
            val topLeft = Offset(6.5f * s, 7.5f * s)
            val arcSize = Size(23.0f * s, 23.0f * s)

            if (isForward) {
                drawArc(
                    color = QpColors.AccentInkBlue,
                    startAngle = 0f,
                    sweepAngle = 270f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = stroke
                )
                val arrow = Path().apply {
                    moveTo(22.8f * s, 7.5f * s)
                    lineTo(17.0f * s, 4.0f * s)
                    lineTo(17.0f * s, 11.0f * s)
                    close()
                }
                drawPath(arrow, color = QpColors.AccentInkBlue)
            } else {
                drawArc(
                    color = QpColors.AccentInkBlue,
                    startAngle = 180f,
                    sweepAngle = -270f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = stroke
                )
                val arrow = Path().apply {
                    moveTo(13.2f * s, 7.5f * s)
                    lineTo(19.0f * s, 4.0f * s)
                    lineTo(19.0f * s, 11.0f * s)
                    close()
                }
                drawPath(arrow, color = QpColors.AccentInkBlue)
            }
        }
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = QpColors.AccentInkBlue,
            modifier = Modifier.padding(top = 1.5.dp)
        )
    }
}

@Composable
private fun QpCircleSlider(
    value: Float,
    isDragging: Boolean,
    compact: Boolean = false,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val clampedValue = value.coerceIn(0f, 1f)
    var widthPx by remember { mutableFloatStateOf(1f) }
    var latestDragValue by remember { mutableFloatStateOf(clampedValue) }
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnFinished by rememberUpdatedState(onValueChangeFinished)

    fun ratioForX(x: Float, width: Float): Float {
        if (width <= 1f) return 0f
        return (x / width).coerceIn(0f, 1f)
    }

    Box(
        modifier = modifier
            .height(if (compact) 28.dp else 34.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val target = ratioForX(offset.x, widthPx)
                    latestDragValue = target
                    currentOnValueChange(target)
                    currentOnFinished(target)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val target = ratioForX(offset.x, widthPx)
                        latestDragValue = target
                        currentOnValueChange(target)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val target = ratioForX(change.position.x, widthPx)
                        latestDragValue = target
                        currentOnValueChange(target)
                    },
                    onDragEnd = {
                        currentOnFinished(latestDragValue)
                    },
                    onDragCancel = {
                        currentOnFinished(latestDragValue)
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val trackHeight = 4.dp.toPx()
            val thumbRadius = if (isDragging) 9.5.dp.toPx() else 7.5.dp.toPx()
            val usableWidth = (size.width - thumbRadius * 2f).coerceAtLeast(1f)
            val centerY = size.height / 2f
            val thumbX = thumbRadius + usableWidth * clampedValue

            // Inactive track
            drawRoundRect(
                color = QpColors.ProgressTrack,
                topLeft = Offset(thumbRadius, centerY - trackHeight / 2f),
                size = Size(usableWidth, trackHeight),
                cornerRadius = CornerRadius(trackHeight / 2f, trackHeight / 2f)
            )

            // Active track
            val activeW = (thumbX - thumbRadius).coerceAtLeast(0f)
            if (activeW > 0f) {
                drawRoundRect(
                    color = QpColors.AccentInkBlue,
                    topLeft = Offset(thumbRadius, centerY - trackHeight / 2f),
                    size = Size(activeW, trackHeight),
                    cornerRadius = CornerRadius(trackHeight / 2f, trackHeight / 2f)
                )
            }

            // Halo when dragging
            if (isDragging) {
                drawCircle(
                    color = QpColors.AccentInkBlue.copy(alpha = 0.18f),
                    radius = thumbRadius + 6.dp.toPx(),
                    center = Offset(thumbX, centerY)
                )
            }

            // Subtle ivory outer ring + solid ink blue circle thumb
            drawCircle(
                color = QpColors.SurfaceIvory,
                radius = thumbRadius + 2.dp.toPx(),
                center = Offset(thumbX, centerY)
            )
            drawCircle(
                color = QpColors.AccentInkBlue,
                radius = thumbRadius,
                center = Offset(thumbX, centerY)
            )
        }
    }
}

@Composable
private fun SleepTimerBannerPill(
    text: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(QpColors.SurfaceIvory)
            .border(1.dp, QpColors.AccentAmberGold.copy(alpha = 0.45f), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        CrescentMoonIcon(
            modifier = Modifier.size(13.dp),
            color = QpColors.AccentAmberGold
        )
        Text(
            text = text,
            color = QpColors.AccentInkBlue,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}
