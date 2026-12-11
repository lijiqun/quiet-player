package com.quietplayer.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quietplayer.android.model.AudioTrack
import com.quietplayer.android.model.FolderSortOption
import com.quietplayer.android.model.PlaybackUiState
import com.quietplayer.android.model.SleepTimerMode
import com.quietplayer.android.model.SortDirection
import com.quietplayer.android.model.SortField
import com.quietplayer.android.model.formatCountdownSeconds
import com.quietplayer.android.model.formatDurationMs
import com.quietplayer.android.model.formatRateLabel
import com.quietplayer.android.ui.components.CrescentMoonIcon
import com.quietplayer.android.ui.components.WaveformIcon
import com.quietplayer.android.ui.theme.QpColors
import kotlinx.coroutines.launch
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SleepTimerSheet(
    sleepTimerMode: SleepTimerMode,
    sleepRemainingSeconds: Int,
    defaultEpisodes: Int,
    onSelectEpisodes: (Int) -> Unit,
    onAdjustEpisodes: (Int) -> Unit,
    onSelectMinutes: (Int) -> Unit,
    onCancelTimer: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val cfg = LocalConfiguration.current
    val isTabletWide = cfg.screenWidthDp >= 720
    val presets = listOf(1, 2, 3, 5)
    var userCancelled by remember { mutableStateOf(false) }
    val activeEpisodeCount = when (sleepTimerMode) {
        is SleepTimerMode.AfterEpisodes -> sleepTimerMode.remaining
        else -> defaultEpisodes
    }
    val isCustomSelected = sleepTimerMode is SleepTimerMode.AfterEpisodes &&
        sleepTimerMode.remaining == activeEpisodeCount &&
        activeEpisodeCount !in presets

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = QpColors.BgParchment,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = if (isTabletWide) 14.dp else 20.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(if (isTabletWide) 10.dp else 16.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "睡眠定时",
                    fontFamily = FontFamily.Serif,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = QpColors.TextPrimary
                )
                TextButton(
                    onClick = {
                        if (!sleepTimerMode.isActive && !userCancelled) {
                            onSelectEpisodes(activeEpisodeCount)
                        }
                        onDismiss()
                    }
                ) {
                    Text(
                        text = "完成",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = QpColors.AccentInkBlue
                    )
                }
            }

            // Current Status Bar
            if (sleepTimerMode.isActive) {
                val statusText = when (sleepTimerMode) {
                    is SleepTimerMode.AfterEpisodes -> "播完剩余 ${sleepTimerMode.remaining} 集后自动停止"
                    is SleepTimerMode.AfterMinutes -> "剩余 ${formatCountdownSeconds(sleepRemainingSeconds)} 后自动停止"
                    SleepTimerMode.Off -> ""
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(QpColors.SurfaceIvory)
                        .border(1.dp, QpColors.DividerStroke, RoundedCornerShape(16.dp))
                        .padding(horizontal = 16.dp, vertical = if (isTabletWide) 10.dp else 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CrescentMoonIcon(
                        modifier = Modifier.size(18.dp),
                        color = QpColors.AccentAmberGold
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = statusText,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = QpColors.TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "取消定时",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = QpColors.StatusCancelRed,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                userCancelled = true
                                onCancelTimer()
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // Episode Section
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "按集定时",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = QpColors.TextSecondary
                )

                if (isTabletWide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        presets.forEach { count ->
                            val isSelected = sleepTimerMode is SleepTimerMode.AfterEpisodes &&
                                sleepTimerMode.remaining == count
                            EpisodeOptionCard(
                                title = if (count == 1) "播完本集 (1集)" else "播完 $count 集",
                                subtitle = if (count == 1) "当前集结束即停" else "含当前集",
                                selected = isSelected,
                                compact = true,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    userCancelled = false
                                    onSelectEpisodes(count)
                                    onDismiss()
                                }
                            )
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (rowIndex in 0..1) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                for (colIndex in 0..1) {
                                    val count = presets[rowIndex * 2 + colIndex]
                                    val isSelected = sleepTimerMode is SleepTimerMode.AfterEpisodes &&
                                        sleepTimerMode.remaining == count
                                    EpisodeOptionCard(
                                        title = if (count == 1) "播完本集 (1集)" else "播完 $count 集",
                                        subtitle = if (count == 1) "当前集结束即停" else "含当前集",
                                        selected = isSelected,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            userCancelled = false
                                            onSelectEpisodes(count)
                                            onDismiss()
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Custom Stepper Card
                val customBg = if (isCustomSelected) QpColors.AccentInkBlueTint else QpColors.SurfaceIvory
                val customBorderColor = if (isCustomSelected) QpColors.AccentInkBlue else QpColors.DividerStroke
                val customBorderWidth = if (isCustomSelected) 1.5.dp else 1.dp
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(customBg)
                        .border(customBorderWidth, customBorderColor, RoundedCornerShape(16.dp))
                        .clickable {
                            userCancelled = false
                            onSelectEpisodes(activeEpisodeCount)
                            onDismiss()
                        }
                        .padding(horizontal = 16.dp, vertical = if (isTabletWide) 9.dp else 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "自定义集数",
                        fontSize = 15.sp,
                        fontWeight = if (isCustomSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isCustomSelected) QpColors.AccentInkBlue else QpColors.TextPrimary,
                        modifier = Modifier.weight(1f)
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .border(1.4.dp, QpColors.AccentInkBlue, CircleShape)
                                .clickable {
                                    userCancelled = false
                                    onAdjustEpisodes(-1)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Remove,
                                contentDescription = "减少 1 集",
                                tint = QpColors.AccentInkBlue,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Text(
                            text = "$activeEpisodeCount 集",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isCustomSelected) QpColors.AccentInkBlue else QpColors.TextPrimary
                        )

                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .border(1.4.dp, QpColors.AccentInkBlue, CircleShape)
                                .clickable {
                                    userCancelled = false
                                    onAdjustEpisodes(1)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "增加 1 集",
                                tint = QpColors.AccentInkBlue,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Text(
                    text = "播完自动停在下一集开头",
                    fontSize = 12.sp,
                    color = QpColors.TextSecondary,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            }

            // Minute Countdown Section
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "按分钟倒计时",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = QpColors.TextSecondary
                )

                val minuteOptions = listOf(15, 30, 45, 60, 90)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    minuteOptions.forEach { mins ->
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(QpColors.SurfaceIvory)
                                .border(1.dp, QpColors.DividerStroke, CircleShape)
                                .clickable {
                                    userCancelled = false
                                    onSelectMinutes(mins)
                                    onDismiss()
                                }
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = "$mins 分钟",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = QpColors.TextPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EpisodeOptionCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bg = if (selected) QpColors.AccentInkBlueTint else QpColors.SurfaceIvory
    val borderColor = if (selected) QpColors.AccentInkBlue else QpColors.DividerStroke
    val borderWidth = if (selected) 1.5.dp else 1.dp

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(borderWidth, borderColor, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(
                horizontal = if (compact) 10.dp else 14.dp,
                vertical = if (compact) 9.dp else 13.dp
            ),
        verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp)
    ) {
        Text(
            text = title,
            fontSize = if (compact) 14.sp else 15.sp,
            fontWeight = FontWeight.Bold,
            color = if (selected) QpColors.AccentInkBlue else QpColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = subtitle,
            fontSize = if (compact) 11.sp else 12.sp,
            color = if (selected) QpColors.AccentInkBlue.copy(alpha = 0.85f) else QpColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PlaybackSpeedSheet(
    currentRate: Float,
    onSelectRate: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val presets = listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = QpColors.BgParchment,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "播放倍速",
                    fontFamily = FontFamily.Serif,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = QpColors.TextPrimary
                )
                TextButton(onClick = onDismiss) {
                    Text("完成", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = QpColors.AccentInkBlue)
                }
            }

            // Fine tuning card
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(QpColors.SurfaceIvory)
                    .border(1.dp, QpColors.DividerStroke, RoundedCornerShape(16.dp))
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .border(1.4.dp, QpColors.AccentInkBlue, CircleShape)
                        .clickable { onSelectRate(currentRate - 0.1f) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Remove, contentDescription = "减速", tint = QpColors.AccentInkBlue)
                }

                Text(
                    text = formatRateLabel(currentRate),
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = QpColors.AccentInkBlue
                )

                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .border(1.4.dp, QpColors.AccentInkBlue, CircleShape)
                        .clickable { onSelectRate(currentRate + 0.1f) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "加速", tint = QpColors.AccentInkBlue)
                }
            }

            Text(
                text = "常用倍速（切集自动保留）",
                fontSize = 13.sp,
                color = QpColors.TextSecondary
            )

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                presets.forEach { preset ->
                    val selected = abs(currentRate - preset) < 0.02f
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (selected) QpColors.AccentInkBlueTint else QpColors.SurfaceIvory)
                            .border(
                                if (selected) 1.5.dp else 1.dp,
                                if (selected) QpColors.AccentInkBlue else QpColors.DividerStroke,
                                CircleShape
                            )
                            .clickable {
                                onSelectRate(preset)
                                onDismiss()
                            }
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = formatRateLabel(preset),
                            fontSize = 14.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) QpColors.AccentInkBlue else QpColors.TextPrimary
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(
    playbackState: PlaybackUiState,
    onSelectTrack: (AudioTrack) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val cfg = LocalConfiguration.current
    val listMaxHeight = (cfg.screenHeightDp * 0.56f).dp.coerceIn(220.dp, 420.dp)
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val currentIndex = playbackState.currentIndex

    LaunchedEffect(Unit) {
        if (currentIndex in playbackState.queue.indices) {
            listState.scrollToItem((currentIndex - 2).coerceAtLeast(0))
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = QpColors.BgParchment,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "播放队列（${playbackState.queue.size}）",
                    fontFamily = FontFamily.Serif,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = QpColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                if (currentIndex in playbackState.queue.indices) {
                    Row(
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .clip(CircleShape)
                            .background(QpColors.SurfaceIvory)
                            .border(1.dp, QpColors.AccentInkBlue.copy(alpha = 0.35f), CircleShape)
                            .clickable {
                                scope.launch {
                                    listState.animateScrollToItem((currentIndex - 2).coerceAtLeast(0))
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MyLocation,
                            contentDescription = "定位当前播放",
                            tint = QpColors.AccentInkBlue,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "定位",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = QpColors.AccentInkBlue
                        )
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("关闭", fontSize = 15.sp, color = QpColors.AccentInkBlue)
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = listMaxHeight)
                    .clip(RoundedCornerShape(18.dp))
                    .background(QpColors.SurfaceIvory)
                    .border(1.dp, QpColors.DividerStroke, RoundedCornerShape(18.dp))
            ) {
                itemsIndexed(playbackState.queue, key = { _, item -> item.relativePath }) { idx, track ->
                    val isCurrent = idx == playbackState.currentIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelectTrack(track)
                                onDismiss()
                            }
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${idx + 1}",
                            fontSize = 13.sp,
                            color = if (isCurrent) QpColors.AccentInkBlue else QpColors.TextSecondary,
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.width(30.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                fontSize = 15.sp,
                                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isCurrent) QpColors.AccentInkBlue else QpColors.TextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (track.durationMs != null && track.durationMs > 0L) {
                                Text(
                                    text = formatDurationMs(track.durationMs),
                                    fontSize = 12.sp,
                                    color = QpColors.TextSecondary
                                )
                            }
                        }
                        if (isCurrent) {
                            WaveformIcon(
                                modifier = Modifier.size(18.dp),
                                color = QpColors.AccentInkBlue
                            )
                        }
                    }
                    if (idx < playbackState.queue.lastIndex) {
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SortOptionSheet(
    currentOption: FolderSortOption,
    onSelectOption: (FolderSortOption) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val cfg = LocalConfiguration.current
    val isTabletWide = cfg.screenWidthDp >= 720

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = QpColors.BgParchment,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = if (isTabletWide) 16.dp else 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(if (isTabletWide) 12.dp else 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "目录排序",
                    fontFamily = FontFamily.Serif,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = QpColors.TextPrimary
                )
                TextButton(
                    onClick = {
                        if (!sleepTimerMode.isActive && !userCancelled) {
                            onSelectEpisodes(activeEpisodeCount)
                        }
                        onDismiss()
                    }
                ) {
                    Text(
                        text = "完成",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = QpColors.AccentInkBlue
                    )
                }
            }

            // Direction toggle
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "排序方向",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = QpColors.TextSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SortDirection.entries.forEach { dir ->
                        val selected = currentOption.direction == dir
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) QpColors.AccentInkBlueTint else QpColors.SurfaceIvory)
                                .border(
                                    if (selected) 1.5.dp else 1.dp,
                                    if (selected) QpColors.AccentInkBlue else QpColors.DividerStroke,
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable {
                                    onSelectOption(currentOption.copy(direction = dir))
                                }
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${dir.symbol} ${dir.label}",
                                fontSize = 15.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) QpColors.AccentInkBlue else QpColors.TextPrimary
                            )
                        }
                    }
                }
            }

            // Field options
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "排序方式（同步作用于队列）",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = QpColors.TextSecondary
                )
                if (isTabletWide) {
                    val fields = SortField.entries
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (rowIdx in 0..1) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                for (colIdx in 0..1) {
                                    val field = fields[rowIdx * 2 + colIdx]
                                    val selected = currentOption.field == field
                                    val hint = if (currentOption.direction == SortDirection.ASC) {
                                        field.ascHint
                                    } else {
                                        field.descHint
                                    }
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(if (selected) QpColors.AccentInkBlueTint else QpColors.SurfaceIvory)
                                            .border(
                                                if (selected) 1.5.dp else 1.dp,
                                                if (selected) QpColors.AccentInkBlue else QpColors.DividerStroke,
                                                RoundedCornerShape(14.dp)
                                            )
                                            .clickable {
                                                onSelectOption(currentOption.copy(field = field))
                                                onDismiss()
                                            }
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = "按${field.label}排序",
                                                fontSize = 14.sp,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (selected) QpColors.AccentInkBlue else QpColors.TextPrimary
                                            )
                                            Text(
                                                text = hint,
                                                fontSize = 11.sp,
                                                color = QpColors.TextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (selected) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = "已选",
                                                tint = QpColors.AccentInkBlue,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(QpColors.SurfaceIvory)
                            .border(1.dp, QpColors.DividerStroke, RoundedCornerShape(18.dp))
                    ) {
                        SortField.entries.forEachIndexed { idx, field ->
                            val selected = currentOption.field == field
                            val hint = if (currentOption.direction == SortDirection.ASC) {
                                field.ascHint
                            } else {
                                field.descHint
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onSelectOption(currentOption.copy(field = field))
                                        onDismiss()
                                    }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "按${field.label}排序",
                                        fontSize = 15.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) QpColors.AccentInkBlue else QpColors.TextPrimary
                                    )
                                    Text(
                                        text = hint,
                                        fontSize = 12.sp,
                                        color = QpColors.TextSecondary
                                    )
                                }
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "已选",
                                        tint = QpColors.AccentInkBlue,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            if (idx < SortField.entries.lastIndex) {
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
    }
}
