package com.quietplayer.android.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private const val DEFAULT_RECENT_LIMIT = 10

private enum class LogViewMode {
    RECENT,
    TODAY,
    ALL
}

private enum class MobileDrawer {
    NONE,
    DATE,
    FOLDER,
    SEARCH
}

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

@OptIn(ExperimentalLayoutApi::class)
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
    var viewMode by remember { mutableStateOf(LogViewMode.RECENT) }
    var selectedYear by remember { mutableStateOf<Int?>(null) }
    var selectedMonth by remember { mutableStateOf<Int?>(null) }
    var selectedDay by remember { mutableStateOf<Int?>(null) }
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var activeDrawer by remember { mutableStateOf(MobileDrawer.NONE) }
    var highlightDateCard by remember { mutableStateOf(false) }

    var showClearConfirm by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<ListeningLogEntry?>(null) }

    val timelineListState = rememberLazyListState()
    val tabletSidebarScroll = rememberScrollState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(highlightDateCard) {
        if (highlightDateCard) {
            delay(1200L)
            highlightDateCard = false
        }
    }

    val timeFormatter = remember { SimpleDateFormat("HH:mm", Locale.CHINA) }
    val syncTimeFormatter = remember { SimpleDateFormat("MM-dd HH:mm", Locale.CHINA) }

    val todayKey = remember {
        val cal = Calendar.getInstance()
        DayKey(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))
    }
    val yesterdayKey = remember {
        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, -1) }
        DayKey(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))
    }

    val parsedLogs = remember(logs, trackExists) {
        val cal = Calendar.getInstance()
        logs.filter { trackExists(it.relativePath) }.map { entry ->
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

    val todayCount = remember(parsedLogs, todayKey) {
        parsedLogs.count { it.dayKey == todayKey }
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

    val availableFolders = remember(parsedLogs) {
        parsedLogs.map { it.entry.folderName }
            .filter { it.isNotBlank() }
            .distinct()
    }
    LaunchedEffect(availableFolders) {
        if (selectedFolder != null && selectedFolder !in availableFolders) {
            selectedFolder = null
        }
    }

    val trimmedQuery = searchQuery.trim()
    val hasCriteria = viewMode == LogViewMode.TODAY ||
        selectedYear != null ||
        selectedFolder != null ||
        trimmedQuery.isNotEmpty()

    val matchedLogs = remember(parsedLogs, viewMode, todayKey, selectedYear, selectedMonth, selectedDay, selectedFolder, trimmedQuery) {
        val qLower = trimmedQuery.lowercase(Locale.ROOT)
        parsedLogs.filter { item ->
            val matchToday = viewMode != LogViewMode.TODAY || item.dayKey == todayKey
            val matchYear = selectedYear == null || item.dayKey.year == selectedYear
            val matchMonth = selectedMonth == null || item.dayKey.month == selectedMonth
            val matchDay = selectedDay == null || item.dayKey.day == selectedDay
            val matchFolder = selectedFolder == null || item.entry.folderName == selectedFolder
            val matchQuery = qLower.isEmpty() ||
                item.entry.title.lowercase(Locale.ROOT).contains(qLower) ||
                item.entry.folderName.lowercase(Locale.ROOT).contains(qLower) ||
                item.entry.deviceName.lowercase(Locale.ROOT).contains(qLower)
            matchToday && matchYear && matchMonth && matchDay && matchFolder && matchQuery
        }
    }

    val isDefaultTruncated = !hasCriteria && viewMode == LogViewMode.RECENT && matchedLogs.size > DEFAULT_RECENT_LIMIT
    val displayedLogs = remember(matchedLogs, isDefaultTruncated) {
        if (isDefaultTruncated) matchedLogs.take(DEFAULT_RECENT_LIMIT) else matchedLogs
    }

    val groupedByDay = remember(displayedLogs) {
        displayedLogs.groupBy { it.dayKey }
            .entries
            .sortedByDescending { it.key }
    }

    fun resetFilters() {
        viewMode = LogViewMode.RECENT
        selectedYear = null
        selectedMonth = null
        selectedDay = null
        selectedFolder = null
        searchQuery = ""
        activeDrawer = MobileDrawer.NONE
    }

    val activeFilterSummary = remember(viewMode, selectedYear, selectedMonth, selectedDay, selectedFolder, trimmedQuery, matchedLogs.size) {
        if (!hasCriteria) {
            ""
        } else {
            val parts = mutableListOf<String>()
            if (viewMode == LogViewMode.TODAY) parts.add("今天")
            if (selectedYear != null) {
                val datePart = buildString {
                    append("${selectedYear}年")
                    if (selectedMonth != null) append("${selectedMonth}月")
                    if (selectedDay != null) append("${selectedDay}日")
                }
                parts.add(datePart)
            }
            if (selectedFolder != null) parts.add(selectedFolder!!)
            if (trimmedQuery.isNotEmpty()) parts.add("“$trimmedQuery”")
            "${parts.joinToString(" · ")}（共 ${matchedLogs.size} 条）"
        }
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
                .widthIn(max = if (isTabletWide) 1140.dp else 720.dp)
                .fillMaxSize()
        ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = if (isTabletWide) 6.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回",
                        tint = QpColors.TextPrimary
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "收听日志",
                    fontFamily = FontFamily.Serif,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    color = QpColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                SyncStatusPillButton(
                    syncUiState = syncUiState,
                    onClick = onOpenGitHubSync
                )
                if (parsedLogs.isNotEmpty()) {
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

            if (parsedLogs.isEmpty()) {
                if (syncUiState.config.isConfigured && !isTabletWide) {
                    MobileSyncStrip(
                        syncUiState = syncUiState,
                        syncTimeFormatter = syncTimeFormatter,
                        onOpenGitHubSync = onOpenGitHubSync,
                        onQuickSyncNow = onQuickSyncNow
                    )
                }
                EmptyLogStateCard(
                    syncUiState = syncUiState,
                    onQuickSyncNow = onQuickSyncNow,
                    onOpenGitHubSync = onOpenGitHubSync
                )
            } else if (isTabletWide) {
                HorizontalDivider(color = QpColors.DividerStroke, thickness = 0.8.dp)
                Row(modifier = Modifier.fillMaxSize()) {
                    // Left Console (34%)
                    Column(
                        modifier = Modifier
                            .weight(0.34f)
                            .fillMaxHeight()
                            .verticalScroll(tabletSidebarScroll)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Sync & Overview Card
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(QpColors.SurfaceIvory)
                                .border(1.dp, QpColors.DividerStroke, RoundedCornerShape(16.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "云端同步与概览",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = QpColors.TextSecondary
                                )
                                if (syncUiState.config.isConfigured) {
                                    IconButton(
                                        onClick = onQuickSyncNow,
                                        enabled = !syncUiState.isSyncing,
                                        modifier = Modifier.size(26.dp)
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
                            if (syncUiState.config.isConfigured) {
                                Text(
                                    text = formatSyncStripText(syncUiState, syncTimeFormatter),
                                    fontSize = 11.5.sp,
                                    color = if (!syncUiState.lastError.isNullOrBlank()) QpColors.StatusCancelRed else QpColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.clickable(onClick = onOpenGitHubSync)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                StatSummaryBox(
                                    count = parsedLogs.size,
                                    label = "总日志条数",
                                    modifier = Modifier.weight(1f)
                                )
                                StatSummaryBox(
                                    count = todayCount,
                                    label = "今日收听",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        // Search & Quick Views Card
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(QpColors.SurfaceIvory)
                                .border(1.dp, QpColors.DividerStroke, RoundedCornerShape(16.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(9.dp)
                        ) {
                            SearchInputBox(
                                query = searchQuery,
                                onQueryChange = { searchQuery = it },
                                placeholder = "搜索曲名、文件夹或设备…"
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "快捷视图",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = QpColors.TextSecondary
                                )
                                if (hasCriteria || viewMode != LogViewMode.RECENT) {
                                    Text(
                                        text = "重置",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = QpColors.AccentInkBlue,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { resetFilters() }
                                            .padding(horizontal = 4.dp, vertical = 2.dp)
                                    )
                                }
                            }

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val noExtra = selectedYear == null && selectedFolder == null && trimmedQuery.isEmpty()
                                FilterPillChip(
                                    label = "最近",
                                    selected = noExtra && viewMode == LogViewMode.RECENT,
                                    compact = true,
                                    onClick = { resetFilters() }
                                )
                                FilterPillChip(
                                    label = "今天",
                                    selected = noExtra && viewMode == LogViewMode.TODAY,
                                    compact = true,
                                    onClick = {
                                        viewMode = LogViewMode.TODAY
                                        selectedYear = null
                                        selectedMonth = null
                                        selectedDay = null
                                        selectedFolder = null
                                    }
                                )
                                FilterPillChip(
                                    label = "全部记录",
                                    selected = noExtra && viewMode == LogViewMode.ALL,
                                    compact = true,
                                    onClick = {
                                        viewMode = LogViewMode.ALL
                                        selectedYear = null
                                        selectedMonth = null
                                        selectedDay = null
                                        selectedFolder = null
                                    }
                                )
                            }
                        }

                        // Date & Folder Filter Card (pulses when jumped from "查看更多")
                        val dateCardBorderColor by animateColorAsState(
                            targetValue = if (highlightDateCard) QpColors.AccentInkBlue else QpColors.DividerStroke,
                            animationSpec = tween(250),
                            label = "dateCardBorder"
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(QpColors.SurfaceIvory)
                                .border(
                                    width = if (highlightDateCard) 1.8.dp else 1.dp,
                                    color = dateCardBorderColor,
                                    shape = RoundedCornerShape(16.dp)
                                )
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "按年 / 月 / 日筛选",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = QpColors.TextSecondary
                            )
                            DateFilterChipsBlock(
                                availableYears = availableYears,
                                availableMonths = availableMonths,
                                availableDays = availableDays,
                                selectedYear = selectedYear,
                                selectedMonth = selectedMonth,
                                selectedDay = selectedDay,
                                onSelectYear = { y ->
                                    viewMode = LogViewMode.ALL
                                    selectedYear = y
                                    selectedMonth = null
                                    selectedDay = null
                                },
                                onSelectMonth = { m ->
                                    selectedMonth = m
                                    selectedDay = null
                                },
                                onSelectDay = { d ->
                                    selectedDay = d
                                }
                            )

                            if (availableFolders.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "按文件夹筛选",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = QpColors.TextSecondary
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    FilterPillChip(
                                        label = "全部目录",
                                        selected = selectedFolder == null,
                                        compact = true,
                                        onClick = { selectedFolder = null }
                                    )
                                    availableFolders.forEach { folderName ->
                                        FilterPillChip(
                                            label = folderName,
                                            selected = selectedFolder == folderName,
                                            compact = true,
                                            onClick = {
                                                viewMode = LogViewMode.ALL
                                                selectedFolder = folderName
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .width(0.8.dp)
                            .fillMaxHeight()
                            .background(QpColors.DividerStroke)
                    )

                    // Right Airy Timeline (66%)
                    Column(
                        modifier = Modifier
                            .weight(0.66f)
                            .fillMaxHeight()
                            .padding(top = 12.dp)
                    ) {
                        val rightTitle = when {
                            hasCriteria -> activeFilterSummary
                            viewMode == LogViewMode.ALL -> "全部收听记录（共 ${matchedLogs.size} 条）"
                            else -> "最近收听"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 22.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = rightTitle,
                                fontFamily = FontFamily.Serif,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = QpColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "点击续播 · 长按删除",
                                fontSize = 11.5.sp,
                                color = QpColors.TextSecondary
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        LogTimelineList(
                            listState = timelineListState,
                            groupedByDay = groupedByDay,
                            todayKey = todayKey,
                            yesterdayKey = yesterdayKey,
                            totalMatchedCount = matchedLogs.size,
                            isDefaultTruncated = isDefaultTruncated,
                            horizontalPadding = 22.dp,
                            trackExists = trackExists,
                            onResumeFromLog = onResumeFromLog,
                            onDeleteRequest = { deleteTarget = it },
                            onSeeMoreClick = {
                                scope.launch {
                                    tabletSidebarScroll.animateScrollTo(tabletSidebarScroll.maxValue)
                                    highlightDateCard = true
                                }
                            },
                            onResetFilters = { resetFilters() }
                        )
                    }
                }
            } else {
                // Mobile Vertical Layout
                if (syncUiState.config.isConfigured) {
                    MobileSyncStrip(
                        syncUiState = syncUiState,
                        syncTimeFormatter = syncTimeFormatter,
                        onOpenGitHubSync = onOpenGitHubSync,
                        onQuickSyncNow = onQuickSyncNow
                    )
                }

                // Single-row clean filter triggers
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.padding(bottom = 8.dp)
                ) {
                    item(key = "ctrl_recent") {
                        FilterPillChip(
                            label = "最近",
                            selected = !hasCriteria && viewMode == LogViewMode.RECENT,
                            onClick = { resetFilters() }
                        )
                    }
                    item(key = "ctrl_today") {
                        FilterPillChip(
                            label = "今天",
                            selected = viewMode == LogViewMode.TODAY && selectedYear == null && selectedFolder == null && trimmedQuery.isEmpty(),
                            onClick = {
                                viewMode = if (viewMode == LogViewMode.TODAY) LogViewMode.RECENT else LogViewMode.TODAY
                                selectedYear = null
                                selectedMonth = null
                                selectedDay = null
                                activeDrawer = MobileDrawer.NONE
                            }
                        )
                    }
                    item(key = "ctrl_date") {
                        val dateLabel = if (selectedYear != null) {
                            buildString {
                                append("${selectedYear}年")
                                if (selectedMonth != null) append("${selectedMonth}月")
                                if (selectedDay != null) append("${selectedDay}日")
                            }
                        } else {
                            "日期"
                        }
                        FilterDropdownTrigger(
                            label = dateLabel,
                            selected = activeDrawer == MobileDrawer.DATE || selectedYear != null,
                            onClick = {
                                activeDrawer = if (activeDrawer == MobileDrawer.DATE) MobileDrawer.NONE else MobileDrawer.DATE
                            }
                        )
                    }
                    if (availableFolders.isNotEmpty()) {
                        item(key = "ctrl_folder") {
                            FilterDropdownTrigger(
                                label = selectedFolder ?: "目录",
                                selected = activeDrawer == MobileDrawer.FOLDER || selectedFolder != null,
                                onClick = {
                                    activeDrawer = if (activeDrawer == MobileDrawer.FOLDER) MobileDrawer.NONE else MobileDrawer.FOLDER
                                }
                            )
                        }
                    }
                    item(key = "ctrl_search") {
                        val searchActive = activeDrawer == MobileDrawer.SEARCH || trimmedQuery.isNotEmpty()
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (searchActive) QpColors.AccentInkBlueTint else QpColors.SurfaceIvory)
                                .border(
                                    width = if (searchActive) 1.5.dp else 1.dp,
                                    color = if (searchActive) QpColors.AccentInkBlue else QpColors.DividerStroke,
                                    shape = CircleShape
                                )
                                .clickable {
                                    activeDrawer = if (activeDrawer == MobileDrawer.SEARCH) MobileDrawer.NONE else MobileDrawer.SEARCH
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = "搜索",
                                tint = if (searchActive) QpColors.AccentInkBlue else QpColors.TextPrimary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "搜索",
                                fontSize = 12.5.sp,
                                fontWeight = if (searchActive) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (searchActive) QpColors.AccentInkBlue else QpColors.TextPrimary
                            )
                        }
                    }
                }

                // Expandable Filter Drawer
                when (activeDrawer) {
                    MobileDrawer.DATE -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .padding(bottom = 10.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(QpColors.SurfaceIvory)
                                .border(1.dp, QpColors.DividerStroke, RoundedCornerShape(16.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "按年 / 月 / 日筛选",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = QpColors.TextSecondary
                                )
                                Text(
                                    text = "恢复默认",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = QpColors.AccentInkBlue,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { resetFilters() }
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            }
                            DateFilterChipsBlock(
                                availableYears = availableYears,
                                availableMonths = availableMonths,
                                availableDays = availableDays,
                                selectedYear = selectedYear,
                                selectedMonth = selectedMonth,
                                selectedDay = selectedDay,
                                onSelectYear = { y ->
                                    viewMode = LogViewMode.ALL
                                    selectedYear = y
                                    selectedMonth = null
                                    selectedDay = null
                                },
                                onSelectMonth = { m ->
                                    selectedMonth = m
                                    selectedDay = null
                                },
                                onSelectDay = { d ->
                                    selectedDay = d
                                }
                            )
                        }
                    }
                    MobileDrawer.FOLDER -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .padding(bottom = 10.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(QpColors.SurfaceIvory)
                                .border(1.dp, QpColors.DividerStroke, RoundedCornerShape(16.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "按文件夹筛选",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = QpColors.TextSecondary
                                )
                                Text(
                                    text = "恢复默认",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = QpColors.AccentInkBlue,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { resetFilters() }
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterPillChip(
                                    label = "全部目录",
                                    selected = selectedFolder == null,
                                    compact = true,
                                    onClick = { selectedFolder = null }
                                )
                                availableFolders.forEach { folderName ->
                                    FilterPillChip(
                                        label = folderName,
                                        selected = selectedFolder == folderName,
                                        compact = true,
                                        onClick = {
                                            viewMode = LogViewMode.ALL
                                            selectedFolder = folderName
                                        }
                                    )
                                }
                            }
                        }
                    }
                    MobileDrawer.SEARCH -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .padding(bottom = 10.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(QpColors.SurfaceIvory)
                                .border(1.dp, QpColors.DividerStroke, RoundedCornerShape(16.dp))
                                .padding(10.dp)
                        ) {
                            SearchInputBox(
                                query = searchQuery,
                                onQueryChange = { searchQuery = it },
                                placeholder = "搜索曲目名称、目录或设备…"
                            )
                        }
                    }
                    MobileDrawer.NONE -> Unit
                }

                if (hasCriteria) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp)
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "筛选：$activeFilterSummary",
                            fontSize = 12.sp,
                            color = QpColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "重置",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = QpColors.AccentInkBlue,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { resetFilters() }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }
                }

                LogTimelineList(
                    listState = timelineListState,
                    groupedByDay = groupedByDay,
                    todayKey = todayKey,
                    yesterdayKey = yesterdayKey,
                    totalMatchedCount = matchedLogs.size,
                    isDefaultTruncated = isDefaultTruncated,
                    horizontalPadding = 16.dp,
                    trackExists = trackExists,
                    onResumeFromLog = onResumeFromLog,
                    onDeleteRequest = { deleteTarget = it },
                    onSeeMoreClick = {
                        activeDrawer = MobileDrawer.DATE
                        scope.launch {
                            timelineListState.animateScrollToItem(0)
                        }
                    },
                    onResetFilters = { resetFilters() }
                )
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
private fun SyncStatusPillButton(
    syncUiState: GitHubSyncUiState,
    onClick: () -> Unit
) {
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
            .clickable(onClick = onClick)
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
            text = when {
                syncUiState.isSyncing -> "同步中"
                syncUiState.config.isConfigured -> "同步"
                else -> "云同步"
            },
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = QpColors.AccentInkBlue
        )
    }
}

@Composable
private fun MobileSyncStrip(
    syncUiState: GitHubSyncUiState,
    syncTimeFormatter: SimpleDateFormat,
    onOpenGitHubSync: () -> Unit,
    onQuickSyncNow: () -> Unit
) {
    val stripText = formatSyncStripText(syncUiState, syncTimeFormatter)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(QpColors.SurfaceIvory)
            .border(1.dp, QpColors.DividerStroke, RoundedCornerShape(12.dp))
            .clickable(onClick = onOpenGitHubSync)
            .padding(start = 12.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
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

private fun formatSyncStripText(
    syncUiState: GitHubSyncUiState,
    syncTimeFormatter: SimpleDateFormat
): String {
    return when {
        syncUiState.isSyncing -> "正在与 ${syncUiState.config.repoDisplayName} 同步..."
        !syncUiState.lastError.isNullOrBlank() -> "同步失败：${syncUiState.lastError}"
        !syncUiState.lastResultMessage.isNullOrBlank() -> syncUiState.lastResultMessage
        syncUiState.lastSyncAtMillis > 0L -> "已开启同步 · 上次 ${syncTimeFormatter.format(Date(syncUiState.lastSyncAtMillis))}"
        else -> "已绑定 ${syncUiState.config.repoDisplayName} · 点击右侧可立即同步"
    }
}

@Composable
private fun StatSummaryBox(
    count: Int,
    label: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(QpColors.BgParchment)
            .border(1.dp, QpColors.DividerStroke, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(
            text = "$count",
            fontFamily = FontFamily.Serif,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = QpColors.AccentInkBlue
        )
        Text(
            text = label,
            fontSize = 11.sp,
            color = QpColors.TextSecondary
        )
    }
}

@Composable
private fun SearchInputBox(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(QpColors.BgParchment)
            .border(1.dp, QpColors.DividerStroke, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = QpColors.TextSecondary,
            modifier = Modifier.size(16.dp)
        )
        Box(modifier = Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(
                    text = placeholder,
                    fontSize = 13.sp,
                    color = QpColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontSize = 13.sp,
                    color = QpColors.TextPrimary
                ),
                cursorBrush = SolidColor(QpColors.AccentInkBlue),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (query.isNotEmpty()) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "清除搜索",
                tint = QpColors.TextSecondary,
                modifier = Modifier
                    .size(16.dp)
                    .clickable { onQueryChange("") }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DateFilterChipsBlock(
    availableYears: List<Int>,
    availableMonths: List<Int>,
    availableDays: List<Int>,
    selectedYear: Int?,
    selectedMonth: Int?,
    selectedDay: Int?,
    onSelectYear: (Int?) -> Unit,
    onSelectMonth: (Int?) -> Unit,
    onSelectDay: (Int?) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterPillChip(
                label = "全部年份",
                selected = selectedYear == null,
                compact = true,
                onClick = { onSelectYear(null) }
            )
            availableYears.forEach { year ->
                FilterPillChip(
                    label = "${year}年",
                    selected = selectedYear == year,
                    compact = true,
                    onClick = { onSelectYear(year) }
                )
            }
        }

        if (selectedYear != null && availableMonths.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterPillChip(
                    label = "全部月份",
                    selected = selectedMonth == null,
                    compact = true,
                    onClick = { onSelectMonth(null) }
                )
                availableMonths.forEach { month ->
                    FilterPillChip(
                        label = "${month}月",
                        selected = selectedMonth == month,
                        compact = true,
                        onClick = { onSelectMonth(month) }
                    )
                }
            }
        }

        if (selectedYear != null && selectedMonth != null && availableDays.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterPillChip(
                    label = "全部日期",
                    selected = selectedDay == null,
                    compact = true,
                    onClick = { onSelectDay(null) }
                )
                availableDays.forEach { day ->
                    FilterPillChip(
                        label = "${day}日",
                        selected = selectedDay == day,
                        compact = true,
                        onClick = { onSelectDay(day) }
                    )
                }
            }
        }
    }
}

@Composable
private fun LogTimelineList(
    listState: LazyListState,
    groupedByDay: List<Map.Entry<DayKey, List<LogWithDate>>>,
    todayKey: DayKey,
    yesterdayKey: DayKey,
    totalMatchedCount: Int,
    isDefaultTruncated: Boolean,
    horizontalPadding: androidx.compose.ui.unit.Dp,
    trackExists: (String) -> Boolean,
    onResumeFromLog: (ListeningLogEntry) -> Unit,
    onDeleteRequest: (ListeningLogEntry) -> Unit,
    onSeeMoreClick: () -> Unit,
    onResetFilters: () -> Unit
) {
    if (groupedByDay.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = horizontalPadding, vertical = 24.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(QpColors.SurfaceIvory)
                    .border(1.dp, QpColors.DividerStroke, RoundedCornerShape(18.dp))
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "没有符合条件的收听记录",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = QpColors.TextPrimary
                )
                Text(
                    text = "试试清空关键词或切换年份、文件夹筛选",
                    fontSize = 12.5.sp,
                    color = QpColors.TextSecondary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(2.dp))
                OutlinedButton(
                    onClick = onResetFilters,
                    shape = CircleShape
                ) {
                    Text("返回最近", fontSize = 13.sp, color = QpColors.AccentInkBlue)
                }
            }
        }
        return
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        groupedByDay.forEach { (dayKey, itemsForDay) ->
            item(key = "day_${dayKey.year}_${dayKey.month}_${dayKey.day}") {
                val dayTitle = buildString {
                    append("${dayKey.year}年${dayKey.month}月${dayKey.day}日")
                    when (dayKey) {
                        todayKey -> append(" · 今天")
                        yesterdayKey -> append(" · 昨天")
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = dayTitle,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = QpColors.TextSecondary
                        )
                        Text(
                            text = "${itemsForDay.size} 条",
                            fontSize = 11.5.sp,
                            color = QpColors.TextSecondary
                        )
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(QpColors.SurfaceIvory)
                            .border(1.dp, QpColors.DividerStroke, RoundedCornerShape(18.dp))
                    ) {
                        itemsForDay.forEachIndexed { idx, logItem ->
                            LogEntryRow(
                                item = logItem,
                                exists = trackExists(logItem.entry.relativePath),
                                onClick = { onResumeFromLog(logItem.entry) },
                                onLongClick = { onDeleteRequest(logItem.entry) }
                            )
                            if (idx < itemsForDay.lastIndex) {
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

        if (isDefaultTruncated) {
            item(key = "see_more_footer") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(QpColors.ContainerLinen)
                        .border(1.dp, QpColors.DividerStroke, RoundedCornerShape(14.dp))
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "共 $totalMatchedCount 条记录 · 更多历史可按日期筛选",
                        fontSize = 12.sp,
                        color = QpColors.TextSecondary
                    )
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(QpColors.SurfaceIvory)
                            .border(1.dp, QpColors.DividerStroke, CircleShape)
                            .clickable(onClick = onSeeMoreClick)
                            .padding(horizontal = 18.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = "查看更多",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = QpColors.AccentInkBlue
                        )
                    }
                }
            }
        }

        item(key = "bottom_pad") {
            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@Composable
private fun EmptyLogStateCard(
    syncUiState: GitHubSyncUiState,
    onQuickSyncNow: () -> Unit,
    onOpenGitHubSync: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 460.dp)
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
}

@Composable
private fun FilterPillChip(
    label: String,
    selected: Boolean,
    compact: Boolean = false,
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
            .padding(
                horizontal = if (compact) 10.dp else 13.dp,
                vertical = if (compact) 4.dp else 6.dp
            )
    ) {
        Text(
            text = label,
            fontSize = if (compact) 12.sp else 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) QpColors.AccentInkBlue else QpColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun FilterDropdownTrigger(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) QpColors.AccentInkBlueTint else QpColors.SurfaceIvory)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) QpColors.AccentInkBlue else QpColors.DividerStroke,
                shape = CircleShape
            )
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 9.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) QpColors.AccentInkBlue else QpColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Icon(
            imageVector = Icons.Rounded.KeyboardArrowDown,
            contentDescription = null,
            tint = if (selected) QpColors.AccentInkBlue else QpColors.TextSecondary,
            modifier = Modifier.size(16.dp)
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
    val duration = entry.durationMs.coerceAtLeast(0L)
    val position = entry.positionMs.coerceAtLeast(0L)
    val isCompleted = duration > 0L && position >= (duration - 3000L).coerceAtLeast(0L)
    val progressRatio = if (duration > 0L) (position.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = item.timeText,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = QpColors.AccentInkBlue,
            modifier = Modifier.width(46.dp)
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = entry.title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                color = if (exists) QpColors.TextPrimary else QpColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val progressText = buildString {
                append(entry.folderName)
                append(" · ")
                append(formatDurationMs(position))
                if (duration > 0L) {
                    append(" / ")
                    append(formatDurationMs(duration))
                }
                if (entry.deviceName.isNotBlank()) {
                    append(" · ")
                    append(entry.deviceName)
                }
            }
            Text(
                text = progressText,
                fontSize = 12.sp,
                color = QpColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (duration > 0L) {
                Spacer(modifier = Modifier.height(1.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp)
                        .clip(CircleShape)
                        .background(QpColors.ProgressTrack)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progressRatio)
                            .height(2.5.dp)
                            .clip(CircleShape)
                            .background(if (isCompleted) QpColors.StatusMossGreen else QpColors.AccentInkBlue)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        if (isCompleted && exists) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "已听完",
                tint = QpColors.StatusMossGreen,
                modifier = Modifier
                    .padding(end = 6.dp)
                    .size(15.dp)
            )
        }

        if (exists) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(QpColors.AccentInkBlueTint),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "从该进度续播",
                    tint = QpColors.AccentInkBlue,
                    modifier = Modifier.size(16.dp)
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(QpColors.ContainerLinen)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "无该文件",
                    fontSize = 10.5.sp,
                    color = QpColors.TextSecondary
                )
            }
        }
    }
}
