package com.quietplayer.android.ui.screens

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldColors
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quietplayer.android.model.GitHubSyncConfig
import com.quietplayer.android.model.GitHubSyncUiState
import com.quietplayer.android.sync.GitHubSyncManager
import com.quietplayer.android.ui.theme.QpColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GitHubSyncScreen(
    syncUiState: GitHubSyncUiState,
    onSaveConfig: (GitHubSyncConfig) -> Unit,
    onTestConnection: () -> Unit,
    onSyncNow: () -> Unit,
    onExportConfigCode: () -> String?,
    onImportConfigCode: (String) -> Result<GitHubSyncConfig>,
    onShowMessage: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    val initial = syncUiState.config

    var repoInput by remember { mutableStateOf(initial.repoDisplayName) }
    var tokenInput by remember { mutableStateOf(initial.token) }
    var branchInput by remember { mutableStateOf(initial.branch.ifBlank { "main" }) }
    var filePathInput by remember { mutableStateOf(initial.filePath.ifBlank { "quietplayer-sync.json" }) }
    var deviceNameInput by remember { mutableStateOf(initial.deviceName) }
    var autoSyncEnabled by remember { mutableStateOf(initial.autoSyncEnabled) }
    var showToken by remember { mutableStateOf(false) }

    LaunchedEffect(initial) {
        if (initial.repoDisplayName.isNotBlank() && repoInput.isBlank()) {
            repoInput = initial.repoDisplayName
        }
        if (initial.token.isNotBlank() && tokenInput.isBlank()) {
            tokenInput = initial.token
        }
    }

    fun buildAndValidateConfig(): GitHubSyncConfig? {
        val parsed = GitHubSyncManager.parseOwnerRepo(repoInput)
        if (parsed == null) {
            onShowMessage("仓库格式无效，请输入 用户名/仓库名 或 GitHub 仓库链接")
            return null
        }
        val trimmedToken = tokenInput.trim()
        if (trimmedToken.isEmpty()) {
            onShowMessage("请填写 GitHub 访问令牌（Personal Access Token）")
            return null
        }
        val cleanPath = filePathInput.trim()
            .replace('\\', '/')
            .trimStart('/')
            .ifBlank { "quietplayer-sync.json" }
        return GitHubSyncConfig(
            owner = parsed.first,
            repo = parsed.second,
            branch = branchInput.trim().ifBlank { "main" },
            filePath = cleanPath,
            token = trimmedToken,
            deviceName = deviceNameInput.trim(),
            autoSyncEnabled = autoSyncEnabled
        )
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = QpColors.AccentInkBlue,
        unfocusedBorderColor = QpColors.DividerStroke,
        focusedLabelColor = QpColors.AccentInkBlue,
        unfocusedLabelColor = QpColors.TextSecondary,
        cursorColor = QpColors.AccentInkBlue,
        focusedTextColor = QpColors.TextPrimary,
        unfocusedTextColor = QpColors.TextPrimary
    )

    val timeFmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(QpColors.BgParchment),
        contentAlignment = Alignment.TopCenter
    ) {
        val isTabletWide = maxWidth >= 720.dp

        val onSyncAction = {
            val cfg = buildAndValidateConfig()
            if (cfg != null) {
                onSaveConfig(cfg)
                onSyncNow()
            }
        }
        val onTestAction = {
            val cfg = buildAndValidateConfig()
            if (cfg != null) {
                onSaveConfig(cfg)
                onTestConnection()
            }
        }
        val onCopyCodeAction = {
            val cfg = buildAndValidateConfig()
            if (cfg != null) {
                onSaveConfig(cfg)
                val code = onExportConfigCode()
                if (code != null) {
                    clipboard.setText(AnnotatedString(code))
                    onShowMessage("已复制配置码到剪贴板")
                }
            }
        }
        val onPasteCodeAction = {
            val clipText = clipboard.getText()?.text.orEmpty()
            if (clipText.isBlank()) {
                onShowMessage("剪贴板为空，请先复制另一台设备生成的配置码")
            } else {
                onImportConfigCode(clipText).fold(
                    onSuccess = { imported ->
                        repoInput = imported.repoDisplayName
                        tokenInput = imported.token
                        branchInput = imported.branch
                        filePathInput = imported.filePath
                        deviceNameInput = imported.deviceName
                        autoSyncEnabled = imported.autoSyncEnabled
                        onShowMessage("已导入配置（仓库：${imported.repoDisplayName}），正在同步...")
                        onSyncNow()
                    },
                    onFailure = { err ->
                        onShowMessage(err.message ?: "配置码解析失败")
                    }
                )
            }
        }
        val onSaveFormAction = {
            val cfg = buildAndValidateConfig()
            if (cfg != null) {
                onSaveConfig(cfg)
                onShowMessage("同步配置已保存")
            }
        }

        Column(
            modifier = Modifier
                .widthIn(max = if (isTabletWide) 1120.dp else 720.dp)
                .fillMaxSize()
        ) {
            // Top Bar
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
                    text = "GitHub 日志同步",
                    fontFamily = FontFamily.Serif,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = QpColors.TextPrimary,
                    modifier = Modifier.weight(1f)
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
                            .weight(0.45f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SyncStatusActionCard(
                            syncUiState = syncUiState,
                            timeFmt = timeFmt,
                            compact = true,
                            onSyncClick = onSyncAction,
                            onTestClick = onTestAction
                        )
                        QuickConfigCodeCard(
                            compact = true,
                            onCopyCode = onCopyCodeAction,
                            onPasteCode = onPasteCodeAction
                        )
                        SyncGuideCard(compact = true)
                    }

                    Column(
                        modifier = Modifier
                            .weight(0.55f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                    ) {
                        SyncFormCard(
                            repoInput = repoInput,
                            onRepoChange = { repoInput = it },
                            tokenInput = tokenInput,
                            onTokenChange = { tokenInput = it },
                            showToken = showToken,
                            onToggleShowToken = { showToken = !showToken },
                            filePathInput = filePathInput,
                            onFilePathChange = { filePathInput = it },
                            branchInput = branchInput,
                            onBranchChange = { branchInput = it },
                            deviceNameInput = deviceNameInput,
                            onDeviceNameChange = { deviceNameInput = it },
                            autoSyncEnabled = autoSyncEnabled,
                            onAutoSyncChange = { autoSyncEnabled = it },
                            fieldColors = fieldColors,
                            compact = true,
                            onSave = onSaveFormAction
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    SyncStatusActionCard(
                        syncUiState = syncUiState,
                        timeFmt = timeFmt,
                        compact = false,
                        onSyncClick = onSyncAction,
                        onTestClick = onTestAction
                    )
                    QuickConfigCodeCard(
                        compact = false,
                        onCopyCode = onCopyCodeAction,
                        onPasteCode = onPasteCodeAction
                    )
                    SyncFormCard(
                        repoInput = repoInput,
                        onRepoChange = { repoInput = it },
                        tokenInput = tokenInput,
                        onTokenChange = { tokenInput = it },
                        showToken = showToken,
                        onToggleShowToken = { showToken = !showToken },
                        filePathInput = filePathInput,
                        onFilePathChange = { filePathInput = it },
                        branchInput = branchInput,
                        onBranchChange = { branchInput = it },
                        deviceNameInput = deviceNameInput,
                        onDeviceNameChange = { deviceNameInput = it },
                        autoSyncEnabled = autoSyncEnabled,
                        onAutoSyncChange = { autoSyncEnabled = it },
                        fieldColors = fieldColors,
                        compact = false,
                        onSave = onSaveFormAction
                    )
                    SyncGuideCard(compact = false)
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun SyncStatusActionCard(
    syncUiState: GitHubSyncUiState,
    timeFmt: SimpleDateFormat,
    compact: Boolean,
    onSyncClick: () -> Unit,
    onTestClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(QpColors.SurfaceIvory)
            .border(1.dp, QpColors.DividerStroke, RoundedCornerShape(18.dp))
            .padding(if (compact) 14.dp else 18.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(if (compact) 34.dp else 38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(
                        if (syncUiState.config.isConfigured) QpColors.AccentInkBlueTint
                        else QpColors.ContainerLinen
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.CloudSync,
                    contentDescription = null,
                    tint = QpColors.AccentInkBlue,
                    modifier = Modifier.size(if (compact) 19.dp else 21.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (syncUiState.config.isConfigured) {
                        "已绑定：${syncUiState.config.repoDisplayName}"
                    } else {
                        "尚未配置 GitHub 同步仓库"
                    },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = QpColors.TextPrimary
                )
                val subtitle = if (syncUiState.lastSyncAtMillis > 0L) {
                    "上次同步：${timeFmt.format(Date(syncUiState.lastSyncAtMillis))}"
                } else {
                    "同步收听日志与音频播放进度到私有仓库"
                }
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = QpColors.TextSecondary
                )
            }
        }

        if (!syncUiState.lastError.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(QpColors.StatusCancelRed.copy(alpha = 0.09f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = QpColors.StatusCancelRed,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = syncUiState.lastError,
                    fontSize = 12.sp,
                    color = QpColors.StatusCancelRed
                )
            }
        } else if (!syncUiState.lastResultMessage.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(QpColors.StatusMossGreen.copy(alpha = 0.10f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = QpColors.StatusMossGreen,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = syncUiState.lastResultMessage,
                    fontSize = 12.sp,
                    color = QpColors.StatusMossGreen
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onSyncClick,
                enabled = !syncUiState.isSyncing,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = QpColors.AccentInkBlue),
                contentPadding = PaddingValues(vertical = if (compact) 9.dp else 11.dp),
                modifier = Modifier.weight(1.3f)
            ) {
                if (syncUiState.isSyncing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = QpColors.SurfaceIvory
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("同步中...", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Sync,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("立即同步", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            OutlinedButton(
                onClick = onTestClick,
                enabled = !syncUiState.isSyncing,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(vertical = if (compact) 9.dp else 11.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Link,
                    contentDescription = null,
                    tint = QpColors.AccentInkBlue,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text("测试连接", fontSize = 13.sp, color = QpColors.AccentInkBlue)
            }
        }
    }
}

@Composable
private fun QuickConfigCodeCard(
    compact: Boolean,
    onCopyCode: () -> Unit,
    onPasteCode: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(QpColors.SurfaceIvory)
            .border(1.dp, QpColors.DividerStroke, RoundedCornerShape(18.dp))
            .padding(if (compact) 14.dp else 18.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp)
    ) {
        Text(
            text = "多设备快速导入配置",
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = QpColors.TextPrimary
        )
        Text(
            text = "第一台设备配置好后，点「复制配置码」发到另一台设备（微信/QQ），在新设备点「粘贴配置码导入」即可免手输。",
            fontSize = 12.sp,
            lineHeight = if (compact) 16.sp else 18.sp,
            color = QpColors.TextSecondary
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onCopyCode,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    tint = QpColors.AccentInkBlue,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("复制配置码", fontSize = 13.sp, color = QpColors.AccentInkBlue)
            }

            OutlinedButton(
                onClick = onPasteCode,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentPaste,
                    contentDescription = null,
                    tint = QpColors.AccentInkBlue,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("粘贴导入", fontSize = 13.sp, color = QpColors.AccentInkBlue)
            }
        }
    }
}

@Composable
private fun SyncFormCard(
    repoInput: String,
    onRepoChange: (String) -> Unit,
    tokenInput: String,
    onTokenChange: (String) -> Unit,
    showToken: Boolean,
    onToggleShowToken: () -> Unit,
    filePathInput: String,
    onFilePathChange: (String) -> Unit,
    branchInput: String,
    onBranchChange: (String) -> Unit,
    deviceNameInput: String,
    onDeviceNameChange: (String) -> Unit,
    autoSyncEnabled: Boolean,
    onAutoSyncChange: (Boolean) -> Unit,
    fieldColors: OutlinedTextFieldColors,
    compact: Boolean,
    onSave: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(QpColors.SurfaceIvory)
            .border(1.dp, QpColors.DividerStroke, RoundedCornerShape(18.dp))
            .padding(if (compact) 14.dp else 18.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 9.dp else 12.dp)
    ) {
        Text(
            text = "仓库与账号参数",
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = QpColors.TextPrimary
        )

        if (compact) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = repoInput,
                    onValueChange = onRepoChange,
                    label = { Text("GitHub 仓库（用户名/仓库名）") },
                    placeholder = { Text("lijiqun/quietplayer-sync") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.weight(1.3f)
                )
                OutlinedTextField(
                    value = deviceNameInput,
                    onValueChange = onDeviceNameChange,
                    label = { Text("本机设备名称") },
                    placeholder = { Text("vivo Pad") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            OutlinedTextField(
                value = repoInput,
                onValueChange = onRepoChange,
                label = { Text("GitHub 仓库（用户名/仓库名 或 链接）") },
                placeholder = { Text("例如：lijiqun/quietplayer-sync") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )
        }

        OutlinedTextField(
            value = tokenInput,
            onValueChange = onTokenChange,
            label = { Text("访问令牌 Token（Fine-grained PAT）") },
            placeholder = { Text("github_pat_...") },
            singleLine = true,
            visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = onToggleShowToken) {
                    Icon(
                        imageVector = if (showToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (showToken) "隐藏 Token" else "显示 Token",
                        tint = QpColors.TextSecondary
                    )
                }
            },
            colors = fieldColors,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = filePathInput,
                onValueChange = onFilePathChange,
                label = { Text("同步文件名") },
                placeholder = { Text("quietplayer-sync.json") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.weight(1.5f)
            )
            OutlinedTextField(
                value = branchInput,
                onValueChange = onBranchChange,
                label = { Text("分支") },
                placeholder = { Text("main") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.weight(0.9f)
            )
        }

        if (!compact) {
            OutlinedTextField(
                value = deviceNameInput,
                onValueChange = onDeviceNameChange,
                label = { Text("本机设备名称（用于在日志中区分设备）") },
                placeholder = { Text("例如：主力手机 / vivo Pad") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "自动同步",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = QpColors.TextPrimary
                )
                Text(
                    text = "启动应用或切到后台时自动静默合并云端日志与进度",
                    fontSize = 12.sp,
                    color = QpColors.TextSecondary
                )
            }
            Switch(
                checked = autoSyncEnabled,
                onCheckedChange = onAutoSyncChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = QpColors.SurfaceIvory,
                    checkedTrackColor = QpColors.AccentInkBlue,
                    uncheckedBorderColor = QpColors.DividerStroke
                )
            )
        }

        Button(
            onClick = onSave,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = QpColors.ContainerLinen,
                contentColor = QpColors.AccentInkBlue
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("保存配置", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun SyncGuideCard(compact: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(QpColors.SurfaceIvory)
            .border(1.dp, QpColors.DividerStroke, RoundedCornerShape(18.dp))
            .padding(if (compact) 14.dp else 18.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)
    ) {
        Text(
            text = "GitHub 私有仓库配置简明步骤",
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = QpColors.TextPrimary
        )
        Text(
            text = "1. 在 GitHub 新建一个私有（Private）空仓库，例如 quietplayer-sync，勾选 Initialize with a README（保证已有 main 分支）。\n" +
                "2. 打开 GitHub → Settings → Developer settings → Personal access tokens → Fine-grained tokens → Generate new token。\n" +
                "3. Repository access 选「Only select repositories」并选中该同步仓库；Permissions → Repository permissions → 将「Contents」设为「Read and write」，生成后填入上方即可。",
            fontSize = 12.sp,
            lineHeight = if (compact) 17.sp else 19.sp,
            color = QpColors.TextSecondary
        )
    }
}
