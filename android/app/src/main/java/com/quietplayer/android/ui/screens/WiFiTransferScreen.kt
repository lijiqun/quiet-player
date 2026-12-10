package com.quietplayer.android.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quietplayer.android.model.TransferLogEntry
import com.quietplayer.android.model.WiFiServerState
import com.quietplayer.android.ui.components.DashedRoundedBox
import com.quietplayer.android.ui.theme.QpColors
import kotlinx.coroutines.delay

@Composable
fun WiFiTransferScreen(
    serverState: WiFiServerState,
    onStartServer: () -> Unit,
    onStopServer: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!serverState.isRunning) {
            onStartServer()
        }
    }

    LaunchedEffect(copied) {
        if (copied) {
            delay(2000L)
            copied = false
        }
    }

    // Keep screen awake while Wi-Fi transfer server is active on this screen
    DisposableEffect(serverState.isRunning, context) {
        val activity = context.findActivity()
        if (serverState.isRunning) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(QpColors.BgParchment),
        contentAlignment = Alignment.TopCenter
    ) {
        val isTabletWide = maxWidth >= 720.dp
        val handleCopyUrl = { url: String ->
            clipboard.setText(AnnotatedString(url))
            copied = true
        }

        Column(
            modifier = Modifier
                .widthIn(max = if (isTabletWide) 1080.dp else 680.dp)
                .fillMaxSize()
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = if (isTabletWide) 6.dp else 10.dp),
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
                    text = "Wi-Fi 无线传书",
                    fontFamily = FontFamily.Serif,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = QpColors.TextPrimary
                )
            }

            if (isTabletWide) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 18.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(0.48f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        WiFiServerControlCard(
                            serverState = serverState,
                            copied = copied,
                            compact = true,
                            onStartServer = onStartServer,
                            onStopServer = onStopServer,
                            onCopyUrl = handleCopyUrl
                        )
                        WiFiStepsCard(compact = true)
                    }

                    Column(
                        modifier = Modifier
                            .weight(0.52f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "实时传输记录（本次已接收 ${serverState.uploadedCount} 个文件）",
                            fontSize = 13.sp,
                            color = QpColors.TextSecondary,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .clip(RoundedCornerShape(18.dp))
                                .background(QpColors.SurfaceIvory)
                                .border(1.dp, QpColors.DividerStroke, RoundedCornerShape(18.dp))
                        ) {
                            if (serverState.logs.isEmpty()) {
                                item(key = "empty_logs") {
                                    Text(
                                        text = "暂无传输记录，电脑上传文件后会实时显示在这里",
                                        fontSize = 13.sp,
                                        color = QpColors.TextSecondary,
                                        modifier = Modifier.padding(18.dp)
                                    )
                                }
                            } else {
                                itemsIndexed(serverState.logs, key = { idx, log -> "${log.timestampMillis}_$idx" }) { idx, log ->
                                    TransferLogRow(entry = log)
                                    if (idx < serverState.logs.lastIndex) {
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
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    item(key = "server_card") {
                        WiFiServerControlCard(
                            serverState = serverState,
                            copied = copied,
                            compact = false,
                            onStartServer = onStartServer,
                            onStopServer = onStopServer,
                            onCopyUrl = handleCopyUrl
                        )
                    }

                    item(key = "steps_card") {
                        WiFiStepsCard(compact = false)
                    }

                    item(key = "logs_card") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "实时传输记录（本次已接收 ${serverState.uploadedCount} 个文件）",
                                fontSize = 13.sp,
                                color = QpColors.TextSecondary,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(QpColors.SurfaceIvory)
                                    .border(1.dp, QpColors.DividerStroke, RoundedCornerShape(18.dp))
                            ) {
                                if (serverState.logs.isEmpty()) {
                                    Text(
                                        text = "暂无传输记录，电脑上传文件后会实时显示在这里",
                                        fontSize = 13.sp,
                                        color = QpColors.TextSecondary,
                                        modifier = Modifier.padding(18.dp)
                                    )
                                } else {
                                    serverState.logs.forEachIndexed { idx, log ->
                                        TransferLogRow(entry = log)
                                        if (idx < serverState.logs.lastIndex) {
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
        }
    }
}

@Composable
private fun WiFiServerControlCard(
    serverState: WiFiServerState,
    copied: Boolean,
    compact: Boolean,
    onStartServer: () -> Unit,
    onStopServer: () -> Unit,
    onCopyUrl: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(QpColors.SurfaceIvory)
            .border(1.dp, QpColors.DividerStroke, RoundedCornerShape(18.dp))
            .padding(if (compact) 14.dp else 18.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(
                        if (serverState.isRunning) QpColors.StatusMossGreen else QpColors.TextSecondary.copy(alpha = 0.4f)
                    )
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = if (serverState.isRunning) "局域网传书已开启" else "局域网传书未开启",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = QpColors.TextPrimary,
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = serverState.isRunning,
                onCheckedChange = { enabled ->
                    if (enabled) onStartServer() else onStopServer()
                },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = QpColors.SurfaceIvory,
                    checkedTrackColor = QpColors.AccentInkBlue,
                    uncheckedThumbColor = QpColors.SurfaceIvory,
                    uncheckedTrackColor = QpColors.ProgressTrack
                )
            )
        }

        val url = serverState.url
        if (serverState.isRunning && url != null) {
            DashedRoundedBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp)
            ) {
                SelectionContainer {
                    Text(
                        text = url,
                        fontFamily = FontFamily.Monospace,
                        fontSize = if (compact) 18.sp else 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = QpColors.AccentInkBlue,
                        modifier = Modifier.padding(
                            horizontal = 14.dp,
                            vertical = if (compact) 12.dp else 18.dp
                        )
                    )
                }
            }

            Button(
                onClick = { onCopyUrl(url) },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = QpColors.AccentInkBlue),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (compact) 42.dp else 48.dp)
            ) {
                Text(
                    text = if (copied) "已复制 HTTP 地址" else "复制 HTTP 地址",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = QpColors.SurfaceIvory
                )
            }
        }

        if (serverState.error != null) {
            Text(
                text = serverState.error,
                fontSize = 13.sp,
                color = QpColors.StatusCancelRed
            )
        }

        Text(
            text = "开启传书期间将保持屏幕常亮，支持电脑浏览器建文件夹并拖拽上传整文件夹",
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = QpColors.TextSecondary
        )
    }
}

@Composable
private fun WiFiStepsCard(compact: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(QpColors.SurfaceIvory)
            .border(1.dp, QpColors.DividerStroke, RoundedCornerShape(18.dp))
            .padding(if (compact) 14.dp else 18.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 14.dp)
    ) {
        StepLine(number = "1", text = "确保手机/平板与电脑连接同一个 Wi-Fi 网络")
        StepLine(number = "2", text = "在电脑浏览器输入上方 http:// 地址")
        StepLine(number = "3", text = "在网页中可新建文件夹、上传单曲或拖拽整个音频文件夹")
    }
}

@Composable
private fun StepLine(number: String, text: String) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(QpColors.AccentInkBlue),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = number,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = QpColors.SurfaceIvory
            )
        }
        Text(
            text = text,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            color = QpColors.TextPrimary,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun TransferLogRow(entry: TransferLogEntry) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (entry.isError) Icons.Rounded.ErrorOutline else Icons.Rounded.ArrowDownward,
            contentDescription = null,
            tint = if (entry.isError) QpColors.StatusCancelRed else QpColors.StatusMossGreen,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.message,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = QpColors.TextPrimary
            )
            Text(
                text = formatRelativeTime(entry.timestampMillis),
                fontSize = 12.sp,
                color = QpColors.TextSecondary
            )
        }
    }
}

private fun formatRelativeTime(timestampMillis: Long): String {
    val diffSec = ((System.currentTimeMillis() - timestampMillis) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 60L -> "刚刚"
        diffSec < 3600L -> "${diffSec / 60L} 分钟前"
        else -> "${diffSec / 3600L} 小时前"
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
