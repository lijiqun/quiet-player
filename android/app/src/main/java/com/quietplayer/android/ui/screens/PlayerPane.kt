package com.quietplayer.android.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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

@Composable
fun PlayerPane(
    playbackState: PlaybackUiState,
    isEmbeddedPane: Boolean,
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
    onDismissBanner: () -> Unit,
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
                    text = "从左侧选择一首音频开始播放，或通过「Wi-Fi 传书」导入你的有声书与课程。",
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

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(QpColors.BgParchment),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = if (isEmbeddedPane) 20.dp else 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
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
                                text = { Text("睡眠定时（播完 N 集）") },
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
                                text = { Text("当前目录队列") },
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
                    fontSize = 14.sp,
                    color = QpColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (playbackState.statusBanner != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(QpColors.AccentInkBlueTint)
                        .border(1.dp, QpColors.AccentInkBlue.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                        .clickable(onClick = onDismissBanner)
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CrescentMoonIcon(modifier = Modifier.size(14.dp), color = QpColors.AccentAmberGold)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = playbackState.statusBanner,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = QpColors.AccentInkBlue,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "知道了",
                        fontSize = 12.sp,
                        color = QpColors.TextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.weight(0.5f, fill = true))
            Spacer(modifier = Modifier.height(14.dp))

            // Cover Artwork
            BookCoverArtwork(
                sleepTimerMode = playbackState.sleepTimerMode,
                sleepRemainingSeconds = playbackState.sleepRemainingSeconds,
                modifier = Modifier
                    .fillMaxWidth(0.76f)
                    .widthIn(max = if (isEmbeddedPane) 270.dp else 300.dp)
            )

            Spacer(modifier = Modifier.height(24.dp))

            // Title & Episode index
            Text(
                text = track.title,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                lineHeight = 30.sp,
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

            Spacer(modifier = Modifier.height(20.dp))

            // Custom Circle-Thumb Slider & Time Labels
            QpCircleSlider(
                value = currentRatio,
                isDragging = isDragging,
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

            Spacer(modifier = Modifier.height(16.dp))

            // 5 Playback Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onPlayPrevious,
                    enabled = playbackState.canPlayPrevious || playbackState.currentPositionMs > 5000L,
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = "上一集",
                        tint = QpColors.AccentInkBlue,
                        modifier = Modifier.size(30.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onSkipBackward),
                    contentAlignment = Alignment.Center
                ) {
                    SkipSecondsIcon(isForward = false, label = "15")
                }

                Box(modifier = Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .background(QpColors.AccentInkBlue)
                            .clickable(onClick = onTogglePlayPause),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (playbackState.isPlaying) "暂停" else "播放",
                            tint = QpColors.SurfaceIvory,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                    if (playbackState.isSleepLocked && !playbackState.isPlaying) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(QpColors.AccentAmberGold)
                                .border(2.dp, QpColors.BgParchment, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "需要系统解锁",
                                tint = QpColors.SurfaceIvory,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onSkipForward),
                    contentAlignment = Alignment.Center
                ) {
                    SkipSecondsIcon(isForward = true, label = "30")
                }

                IconButton(
                    onClick = onPlayNext,
                    enabled = playbackState.canPlayNext,
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = "下一集",
                        tint = if (playbackState.canPlayNext) QpColors.AccentInkBlue else QpColors.ProgressTrack,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            // 3 Bottom Action Capsules
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ActionCapsuleCard(
                    modifier = Modifier.weight(1f),
                    isHighlighted = false,
                    onClick = onOpenSpeedSheet
                ) {
                    Text(
                        text = formatRateLabel(playbackState.playbackRate),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = QpColors.TextPrimary
                    )
                    Text(
                        text = "倍速",
                        fontSize = 12.sp,
                        color = QpColors.TextSecondary
                    )
                }

                val sleepActive = playbackState.sleepTimerMode.isActive
                ActionCapsuleCard(
                    modifier = Modifier.weight(1f),
                    isHighlighted = sleepActive,
                    onClick = onOpenSleepSheet
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        when (val mode = playbackState.sleepTimerMode) {
                            SleepTimerMode.Off -> {
                                CrescentMoonIcon(
                                    modifier = Modifier.size(14.dp),
                                    color = QpColors.AccentAmberGold
                                )
                                Text(
                                    text = "未开启",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = QpColors.TextPrimary
                                )
                            }
                            is SleepTimerMode.AfterEpisodes -> {
                                CrescentMoonIcon(
                                    modifier = Modifier.size(14.dp),
                                    color = QpColors.AccentAmberGold
                                )
                                Text(
                                    text = "剩 ${mode.remaining} 集",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = QpColors.AccentInkBlue
                                )
                            }
                            is SleepTimerMode.AfterMinutes -> {
                                Icon(
                                    imageVector = Icons.Rounded.Timelapse,
                                    contentDescription = null,
                                    tint = QpColors.AccentInkBlue,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = formatCountdownSeconds(playbackState.sleepRemainingSeconds),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = QpColors.AccentInkBlue
                                )
                            }
                        }
                    }
                    Text(
                        text = "睡眠定时",
                        fontSize = 12.sp,
                        color = if (sleepActive) QpColors.AccentInkBlue else QpColors.TextSecondary
                    )
                }

                ActionCapsuleCard(
                    modifier = Modifier.weight(1f),
                    isHighlighted = false,
                    onClick = onOpenQueueSheet
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                        contentDescription = null,
                        tint = QpColors.TextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "目录队列",
                        fontSize = 12.sp,
                        color = QpColors.TextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.weight(0.5f, fill = true))
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun ActionCapsuleCard(
    modifier: Modifier = Modifier,
    isHighlighted: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val bg = if (isHighlighted) QpColors.AccentInkBlueTint else QpColors.SurfaceIvory
    val borderColor = if (isHighlighted) QpColors.AccentInkBlue else QpColors.DividerStroke
    val borderWidth = if (isHighlighted) 1.5.dp else 1.dp

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(borderWidth, borderColor, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        content()
    }
}

@Composable
private fun SkipSecondsIcon(isForward: Boolean, label: String) {
    Box(
        modifier = Modifier.size(34.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
            val pad = 4.dp.toPx()
            val arcSize = Size(size.width - pad * 2, size.height - pad * 2)
            if (isForward) {
                drawArc(
                    color = QpColors.AccentInkBlue,
                    startAngle = -60f,
                    sweepAngle = 290f,
                    useCenter = false,
                    topLeft = Offset(pad, pad),
                    size = arcSize,
                    style = stroke
                )
                val tipX = size.width * 0.72f
                val tipY = pad + 2.dp.toPx()
                val arrow = Path().apply {
                    moveTo(tipX - 5.dp.toPx(), tipY - 3.dp.toPx())
                    lineTo(tipX + 2.dp.toPx(), tipY)
                    lineTo(tipX - 3.dp.toPx(), tipY + 5.dp.toPx())
                }
                drawPath(arrow, color = QpColors.AccentInkBlue, style = stroke)
            } else {
                drawArc(
                    color = QpColors.AccentInkBlue,
                    startAngle = 240f,
                    sweepAngle = 290f,
                    useCenter = false,
                    topLeft = Offset(pad, pad),
                    size = arcSize,
                    style = stroke
                )
                val tipX = size.width * 0.28f
                val tipY = pad + 2.dp.toPx()
                val arrow = Path().apply {
                    moveTo(tipX + 5.dp.toPx(), tipY - 3.dp.toPx())
                    lineTo(tipX - 2.dp.toPx(), tipY)
                    lineTo(tipX + 3.dp.toPx(), tipY + 5.dp.toPx())
                }
                drawPath(arrow, color = QpColors.AccentInkBlue, style = stroke)
            }
        }
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = QpColors.AccentInkBlue,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}

@Composable
private fun QpCircleSlider(
    value: Float,
    isDragging: Boolean,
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
            .height(34.dp)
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
