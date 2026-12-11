package com.quietplayer.android.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quietplayer.android.model.GitHubSyncUiState
import com.quietplayer.android.model.ListeningLogEntry
import com.quietplayer.android.model.formatDurationMs
import com.quietplayer.android.ui.theme.QpColors
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private data class DayKey(
    val year: Int,
    val month: Int,
    val day: Int
) : Comparable<DayKey> {
    override fun compareTo(other: DayKey): Int {
        if (year != other.year) return year.compareTo(other.year)
        if (month != other.month) return month.compareTo(other.month)
        return day.compareTo(other.day)
    }
}

private data class LogWithDate(
    val entry: ListeningLogEntry,
    val dayKey: DayKey,
    val timeText: String
)

@Composable
fun ListeningLogScreen(
    logs: List<ListeningLogEntry>,
    syncUiState: GitHubSyncUiState,
    trackExists: (String) -> Boolean,
    onResumeFromLog: (ListeningLogEntry) -> Unit,
    onDeleteLog: (String) -> Unit,
    onClearAllLogs: () -> Unit,
    onOpenGitHubSync: () -> Unit,
    onQuickSyncNow: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedYear by remember { mutableStateOf<Int?>(null) }
    var selectedMonth by remember { mutableStateOf<Int?>(null) }
    var selectedDay by remember { mutableStateOf<Int?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<ListeningLogEntry?>(null) }

    val timeFormatter = remember { SimpleDateFormat("HH:mm", Locale.CHINA) }
    val syncTimeFormatter = remember { SimpleDateFormat("MM-dd HH:mm", Locale.CHINA) }

    val parsedLogs = remember(logs) {
        val cal = Calendar.getInstance()
        logs.map { entry ->
            cal.timeInMillis = entry.lastUpdatedAtMillis
            val dk = DayKey(
                year = cal.get(Calendar.YEAR),
                month = cal.get(Calendar.MONTH) + 1,
                day = cal.get(Calendar.DAY_OF_MONTH)
            )
            LogWithDate(
                entry = entry,
                dayKey = dk,
                timeText = timeFormatter.format(Date(entry.lastUpdatedAtMillis))
            )
        }
    }

    val availableYears = remember(parsedLogs) {
        parsedLogs.map { it.dayKey.year }.distinct().sortedDescending()
    }
    LaunchedEffect(availableYears) {
        if (selectedYear != null && selectedYear !in availableYears) {
            selectedYear = null
            selectedMonth = null
            selectedDay = null
        }
    }

    val availableMonths = remember(parsedLogs, selectedYear) {
        val y = selectedYear ?: return@remember emptyList()
        parsedLogs.filter { it.dayKey.year == y }.map { it.dayKey.month }.distinct().sortedDescending()
    }
    LaunchedEffect(availableMonths) {
        if (selectedMonth != null && selectedMonth !in availableMonths) {
            selectedMonth = null
            selectedDay = null
        }
    }

    val availableDays = remember(parsedLogs, selectedYear, selectedMonth) {
        val y = selectedYear ?: return@remember emptyList()
        val m = selectedMonth ?: return@remember emptyList()
        parsedLogs.filter { it.dayKey.year == y && it.dayKey.month == m }
            .map { it.dayKey.day }.distinct().sortedDescending()
    }
    LaunchedEffect(availableDays) {
        if (selectedDay != null && selectedDay !in availableDays) {
            selectedDay = null
        }
    }

    val filteredLogs = remember(parsedLogs, selectedYear, selectedMonth, selectedDay) {
        parsedLogs.filter { item ->
            (selectedYear == null || item.dayKey.year == selectedYear) &&
                (selectedMonth == null || item.dayKey.month == selectedMonth) &&
                (selectedDay == null || item.dayKey.day == selectedDay)
        }
    }

    val groupedByDay = remember(filteredLogs) {
        filteredLogs.groupBy { it.dayKey }
            .entries
            .sortedByDescending { it.key }
    }

    val todayKey = remember {
        val cal = Calendar.getInstance()
        DayKey(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))
    }
    val yesterdayKey = remember {
        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, -1) }
        DayKey(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(QpColors.BgParchment),
        contentAlignment = Alignment.TopCenter
    ) {
        val isTabletWide = maxWidth >= 720.dp
        Column(
            modifier = Modifier
                .widthIn(max = if (isTabletWide) 980.dp else 720.dp)
                .fillMaxSize()
        ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = if (isTabletWide) 4.dp else 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回",
                        tint = QpColors.TextPrimary
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "收听日志",
                    fontFamily = FontFamily.Serif,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = QpColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            if (syncUiState.config.isConfigured) QpColors.AccentInkBlueTint
                            else QpColors.ContainerLinen.copy(alpha = 0.72f)
                        )
                        .border(
                            width = 1.dp,
                            color = if (syncUiState.config.isConfigured) QpColors.AccentInkBlue.copy(alpha = 0.35f)
                            else QpColors.DividerStroke,
                            shape = CircleShape
                        )
                        .clickable(onClick = onOpenGitHubSync)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (syncUiState.isSyncing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 1.8.dp,
                            color = QpColors.AccentInkBlue
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.CloudSync,
                            contentDescription = "GitHub 同步",
                            tint = QpColors.AccentInkBlue,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (syncUiState.isSyncing) {
                            "同步中"
                        } else if (syncUiState.config.isConfigured) {
                            "同步"
                        } else {
                            "云同步"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = QpColors.AccentInkBlue
                    )
                }
                if (logs.isNotEmpty()) {
                    TextButton(onClick = { showClearConfirm = true }) {
                        Text(
                            text = "清空",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = QpColors.StatusCancelRed
                        )
                    }
                }
            }

            if (syncUiState.config.isConfigured) {
                val stripText = when {
                    syncUiState.isSyncing -> "正在与 ${syncUiState.config.repoDisplayName} 同步..."
                    !syncUiState.lastError.isNullOrBlank() -> "同步失败：${syncUiState.lastError}"
                    !syncUiState.lastResultMessage.isNullOrBlank() -> syncUiState.lastResultMessage
                    syncUiState.lastSyncAtMillis > 0L -> "已开启同步 · 上次 ${syncTimeFormatter.format(Date(syncUiState.lastSyncAtMillis))}"
                    else -> "已绑定 ${syncUiState.config.repoDisplayName} · 点击右侧可立即同步"
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 6.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(QpColors.SurfaceIvory)
                        .border(1.dp, QpColors.DividerStroke, RoundedCornerShape(10.dp))
                        .clickable(onClick = onOpenGitHubSync)
                        .padding(start = 10.dp, end = 4.dp, top = 3.dp, bottom = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stripText,
                        fontSize = 11.5.sp,
                        color = if (!syncUiState.lastError.isNullOrBlank()) QpColors.StatusCancelRed else QpColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onQuickSyncNow,
                        enabled = !syncUiState.isSyncing,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "立即同步",
                            tint = QpColors.AccentInkBlue,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            if (logs.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(QpColors.SurfaceIvory)
                            .border(1.dp, QpColors.DividerStroke, RoundedCornerShape(18.dp))
                            .padding(horizontal = 24.dp, vertical = 34.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            tint = QpColors.AccentInkBlue.copy(alpha = 0.7f),
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = "暂无收听日志",
                            fontFamily = FontFamily.Serif,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = QpColors.TextPrimary
                        )
                        Text(
                            text = "开始播放音频后，这里会自动按年、月、日记录每次收听的时间和进度，方便你随时找回之前的位置。",
                            fontSize = 13.sp,
                            color = QpColors.TextSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        if (syncUiState.config.isConfigured) {
                            Button(
                                onClick = onQuickSyncNow,
                                enabled = !syncUiState.isSyncing,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = QpColors.AccentInkBlue)
                            ) {
                                Text(if (syncUiState.isSyncing) "正在同步..." else "从 GitHub 拉取其他设备日志")
                            }
                        } else {
                            OutlinedButton(
                                onClick = onOpenGitHubSync,
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("配置 GitHub 多设备日志同步", color = QpColors.AccentInkBlue)
                            }
                        }
                    }
                }
            } else {
                // Year / Month / Day Filter Chips
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    // Year row
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        item(key = "year_all") {
                            FilterPillChip(
                                label = "全部年份",
                                selected = selectedYear == null,
                                onClick = {
                                    selectedYear = null
                                    selectedMonth = null
                                    selectedDay = null
                                }
                            )
                        }
                        items(availableYears, key = { "y_$it" }) { year ->
                            FilterPillChip(
                                label = "${year}年",
                                selected = selectedYear == year,
                                onClick = {
                                    selectedYear = year
                                    selectedMonth = null
                                    selectedDay = null
                                }
                            )
                        }
                    }

                    // Month row (when year selected)
                    if (selectedYear != null && availableMonths.isNotEmpty()) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            item(key = "month_all") {
                                FilterPillChip(
                                    label = "全部月份",
                                    selected = selectedMonth == null,
                                    onClick = {
                                        selectedMonth = null
                                        selectedDay = null
                                    }
                                )
                            }
                            items(availableMonths, key = { "m_$it" }) { month ->
                                FilterPillChip(
                                    label = "${month}月",
                                    selected = selectedMonth == month,
                                    onClick = {
                                        selectedMonth = month
                                        selectedDay = null
                                    }
                                )
                            }
                        }
                    }

                    // Day row (when year + month selected)
                    if (selectedYear != null && selectedMonth != null && availableDays.isNotEmpty()) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            item(key = "day_all") {
                                FilterPillChip(
                                    label = "全部日期",
                                    selected = selectedDay == null,
                                    onClick = { selectedDay = null }
                                )
                            }
                            items(availableDays, key = { "d_$it" }) { day ->
                                FilterPillChip(
                                    label = "${day}日",
                                    selected = selectedDay == day,
                                    onClick = { selectedDay = day }
                                )
                            }
                        }
                    }
                }

                // Timeline List Grouped by Day (compact layout; 2-column grid on tablet wide screens)
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    groupedByDay.forEachIndexed { dayIndex, (dayKey, itemsForDay) ->
                        item(key = "day_${dayKey.year}_${dayKey.month}_${dayKey.day}") {
                            val dayTitle = buildString {
                                append("${dayKey.year}年${dayKey.month}月${dayKey.day}日")
                                when (dayKey) {
                                    todayKey -> append(" · 今天")
                                    yesterdayKey -> append(" · 昨天")
                                }
                            }
                            val countHint = if (isTabletWide && dayIndex == 0) {
                                "共 ${itemsForDay.size} 条（点击续播 / 长按删除）"
                            } else {
                                "${itemsForDay.size} 条"
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = dayTitle,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = QpColors.TextSecondary
                                    )
                                    Text(
                                        text = countHint,
                                        fontSize = 11.sp,
                                        color = QpColors.TextSecondary
                                    )
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(QpColors.SurfaceIvory)
                                        .border(1.dp, QpColors.DividerStroke, RoundedCornerShape(14.dp))
                                ) {
                                    if (isTabletWide) {
                                        val pairs = itemsForDay.chunked(2)
                                        pairs.forEachIndexed { rowIdx, pair ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(IntrinsicSize.Min)
                                            ) {
                                                val leftItem = pair[0]
                                                Box(modifier = Modifier.weight(1f)) {
                                                    LogEntryRow(
                                                        item = leftItem,
                                                        exists = trackExists(leftItem.entry.relativePath),
                                                        onClick = { onResumeFromLog(leftItem.entry) },
                                                        onLongClick = { deleteTarget = leftItem.entry }
                                                    )
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .width(0.6.dp)
                                                        .fillMaxHeight()
                                                        .background(QpColors.DividerStroke)
                                                )
                                                Box(modifier = Modifier.weight(1f)) {
                                                    if (pair.size > 1) {
                                                        val rightItem = pair[1]
                                                        LogEntryRow(
                                                            item = rightItem,
                                                            exists = trackExists(rightItem.entry.relativePath),
                                                            onClick = { onResumeFromLog(rightItem.entry) },
                                                            onLongClick = { deleteTarget = rightItem.entry }
                                                        )
                                                    }
                                                }
                                            }
                                            if (rowIdx < pairs.lastIndex) {
                                                HorizontalDivider(
                                                    color = QpColors.DividerStroke,
                                                    thickness = 0.6.dp
                                                )
                                            }
                                        }
                                    } else {
                                        itemsForDay.forEachIndexed { idx, logItem ->
                                            LogEntryRow(
                                                item = logItem,
                                                exists = trackExists(logItem.entry.relativePath),
                                                onClick = { onResumeFromLog(logItem.entry) },
                                                onLongClick = { deleteTarget = logItem.entry }
                                            )
                                            if (idx < itemsForDay.lastIndex) {
                                                HorizontalDivider(
                                                    color = QpColors.DividerStroke,
                                                    thickness = 0.6.dp,
                                                    modifier = Modifier.padding(horizontal = 12.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item(key = "bottom_pad") {
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = QpColors.SurfaceIvory,
            title = {
                Text("清空收听日志", fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold)
            },
            text = {
                Text("确定要清空全部收听记录吗？（不会删除音频文件和各单集的播放进度）")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirm = false
                        onClearAllLogs()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = QpColors.StatusCancelRed)
                ) {
                    Text("确认清空")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("取消", color = QpColors.TextSecondary)
                }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = QpColors.SurfaceIvory,
            title = {
                Text("删除这条日志", fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold)
            },
            text = {
                Text("确定要删除「${target.title}」的这条收听记录吗？")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteLog(target.id)
                        deleteTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = QpColors.StatusCancelRed)
                ) {
                    Text("删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("取消", color = QpColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun FilterPillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) QpColors.AccentInkBlueTint else QpColors.SurfaceIvory)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) QpColors.AccentInkBlue else QpColors.DividerStroke,
                shape = CircleShape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) QpColors.AccentInkBlue else QpColors.TextPrimary
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LogEntryRow(
    item: LogWithDate,
    exists: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val entry = item.entry
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = item.timeText,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = QpColors.AccentInkBlue,
            modifier = Modifier.width(40.dp)
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = entry.title,
                fontSize = 13.5.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.Medium,
                color = if (exists) QpColors.TextPrimary else QpColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val progressText = buildString {
                append(entry.folderName)
                append(" · ")
                append(formatDurationMs(entry.positionMs))
                if (entry.durationMs > 0L) {
                    append("/")
                    append(formatDurationMs(entry.durationMs))
                }
                if (entry.deviceName.isNotBlank()) {
                    append(" · ")
                    append(entry.deviceName)
                }
            }
            Text(
                text = progressText,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                color = QpColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(6.dp))

        if (exists) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(QpColors.AccentInkBlueTint),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "从该进度续播",
                    tint = QpColors.AccentInkBlue,
                    modifier = Modifier.size(14.dp)
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(QpColors.ContainerLinen)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "无该文件",
                    fontSize = 10.sp,
                    color = QpColors.TextSecondary
                )
            }
        }
    }
}
