package com.quietplayer.android.sync

import android.content.Context
import android.os.Build
import android.util.Base64
import com.quietplayer.android.data.LibraryRepository
import com.quietplayer.android.data.ListeningLogStore
import com.quietplayer.android.data.ProgressStore
import com.quietplayer.android.model.GitHubSyncConfig
import com.quietplayer.android.model.GitHubSyncUiState
import com.quietplayer.android.model.ListeningLogEntry
import com.quietplayer.android.model.TrackProgress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

class GitHubSyncManager(
    context: Context,
    private val listeningLogStore: ListeningLogStore,
    private val progressStore: ProgressStore,
    private val libraryRepository: LibraryRepository
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncInFlight = AtomicBoolean(false)
    private val activeSyncIsAuto = AtomicBoolean(false)
    private val lastAutoAttemptMillis = AtomicLong(0L)
    private val activeConnection = AtomicReference<HttpURLConnection?>(null)
    private val activeAutoJob = AtomicReference<Job?>(null)

    private val _uiState = MutableStateFlow(loadInitialUiState())
    val uiState: StateFlow<GitHubSyncUiState> = _uiState.asStateFlow()

    fun currentDeviceName(): String {
        val configured = _uiState.value.config.deviceName.trim()
        if (configured.isNotEmpty()) return configured
        return defaultDeviceName()
    }

    fun saveConfig(config: GitHubSyncConfig) {
        val cleaned = normalizeConfig(config)
        prefs.edit()
            .putString(KEY_OWNER, cleaned.owner)
            .putString(KEY_REPO, cleaned.repo)
            .putString(KEY_BRANCH, cleaned.branch)
            .putString(KEY_FILE_PATH, cleaned.filePath)
            .putString(KEY_TOKEN, cleaned.token)
            .putString(KEY_DEVICE_NAME, cleaned.deviceName)
            .putBoolean(KEY_AUTO_SYNC, cleaned.autoSyncEnabled)
            .apply()
        _uiState.value = _uiState.value.copy(
            config = cleaned,
            lastError = null
        )
    }

    fun exportConfigCode(): String? {
        val cfg = _uiState.value.config
        if (!cfg.isConfigured) return null
        val json = JSONObject().apply {
            put("owner", cfg.owner)
            put("repo", cfg.repo)
            put("branch", cfg.branch)
            put("filePath", cfg.filePath)
            put("token", cfg.token)
            put("autoSyncEnabled", cfg.autoSyncEnabled)
        }
        val encoded = Base64.encodeToString(json.toString().toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        return CONFIG_CODE_PREFIX + encoded
    }

    fun importConfigCode(raw: String): Result<GitHubSyncConfig> {
        val trimmed = raw.trim()
        if (!trimmed.startsWith(CONFIG_CODE_PREFIX)) {
            return Result.failure(IllegalArgumentException("配置码格式不正确，应以 $CONFIG_CODE_PREFIX 开头"))
        }
        return try {
            val payload = trimmed.removePrefix(CONFIG_CODE_PREFIX).trim()
            val decoded = String(Base64.decode(payload, Base64.DEFAULT), Charsets.UTF_8)
            val json = JSONObject(decoded)
            val next = normalizeConfig(
                GitHubSyncConfig(
                    owner = json.optString("owner", ""),
                    repo = json.optString("repo", ""),
                    branch = json.optString("branch", "main"),
                    filePath = json.optString("filePath", "quietplayer-sync.json"),
                    token = json.optString("token", ""),
                    deviceName = _uiState.value.config.deviceName.ifBlank { defaultDeviceName() },
                    autoSyncEnabled = json.optBoolean("autoSyncEnabled", true)
                )
            )
            if (!next.isConfigured) {
                return Result.failure(IllegalArgumentException("配置码中缺少仓库或 Token 信息"))
            }
            saveConfig(next)
            _uiState.value = _uiState.value.copy(
                lastResultMessage = "已导入配置，可直接点击「立即同步」"
            )
            Result.success(next)
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("解析配置码失败：${e.message ?: "格式错误"}"))
        }
    }

    suspend fun testConnection(): Result<String> = withContext(Dispatchers.IO) {
        val cfg = _uiState.value.config
        if (!cfg.isConfigured) {
            return@withContext Result.failure(IllegalStateException("请先填写仓库与 Token"))
        }
        _uiState.value = _uiState.value.copy(isSyncing = true, lastError = null)
        val result = try {
            val url = "https://api.github.com/repos/${encodeSegment(cfg.owner)}/${encodeSegment(cfg.repo)}"
            val resp = executeHttp(
                method = "GET",
                urlString = url,
                token = cfg.token,
                body = null,
                connectTimeoutMs = MANUAL_CONNECT_TIMEOUT_MS,
                readTimeoutMs = MANUAL_READ_TIMEOUT_MS
            )
            when (resp.code) {
                200 -> {
                    val obj = JSONObject(resp.body)
                    val isPrivate = obj.optBoolean("private", false)
                    val perms = obj.optJSONObject("permissions")
                    val canPush = perms?.optBoolean("push", true) ?: true
                    if (!canPush) {
                        Result.failure(IllegalStateException("仓库可见但当前 Token 无写入权限，请开启 Contents Read and write"))
                    } else {
                        val visibility = if (isPrivate) "私有仓库" else "公开仓库"
                        Result.success("连接成功（$visibility，可正常读写）")
                    }
                }
                401 -> Result.failure(IllegalStateException("Token 无效或已过期（HTTP 401）"))
                403 -> Result.failure(IllegalStateException("无权访问该仓库或缺少 Contents 权限（HTTP 403）"))
                404 -> Result.failure(IllegalStateException("找不到仓库 ${cfg.repoDisplayName}，或 Token 未授权该仓库（HTTP 404）"))
                else -> Result.failure(IllegalStateException("连接失败（HTTP ${resp.code}）：${extractGitHubMessage(resp.body)}"))
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException(formatNetworkError(e)))
        }

        result.fold(
            onSuccess = { msg ->
                _uiState.value = _uiState.value.copy(
                    isSyncing = false,
                    lastResultMessage = msg,
                    lastError = null
                )
            },
            onFailure = { err ->
                _uiState.value = _uiState.value.copy(
                    isSyncing = false,
                    lastError = err.message ?: "连接失败"
                )
            }
        )
        result
    }

    fun triggerAutoSync(force: Boolean = false, onProgressMerged: (() -> Unit)? = null) {
        val state = _uiState.value
        val cfg = state.config
        if (!cfg.isConfigured || !cfg.autoSyncEnabled) return
        val now = System.currentTimeMillis()
        if (!force && now - lastAutoAttemptMillis.get() < AUTO_SYNC_MIN_INTERVAL_MS) return
        if (syncInFlight.get()) return
        lastAutoAttemptMillis.set(now)
        val job = ioScope.launch {
            syncNow(
                manual = false,
                connectTimeoutMs = AUTO_CONNECT_TIMEOUT_MS,
                readTimeoutMs = AUTO_READ_TIMEOUT_MS,
                onProgressMerged = onProgressMerged
            )
        }
        activeAutoJob.set(job)
    }

    suspend fun syncNow(
        manual: Boolean = true,
        connectTimeoutMs: Int = if (manual) MANUAL_CONNECT_TIMEOUT_MS else AUTO_CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = if (manual) MANUAL_READ_TIMEOUT_MS else AUTO_READ_TIMEOUT_MS,
        onProgressMerged: (() -> Unit)? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        val cfg = _uiState.value.config
        if (!cfg.isConfigured) {
            return@withContext Result.failure(IllegalStateException("请先配置 GitHub 仓库与 Token"))
        }

        if (manual && syncInFlight.get() && activeSyncIsAuto.get()) {
            activeAutoJob.getAndSet(null)?.cancel()
            activeConnection.getAndSet(null)?.disconnect()
            var waited = 0
            while (syncInFlight.get() && waited < 500) {
                delay(50L)
                waited += 50
            }
        }

        if (!syncInFlight.compareAndSet(false, true)) {
            return@withContext Result.failure(IllegalStateException("正在同步中，请稍候"))
        }

        activeSyncIsAuto.set(!manual)
        if (manual) {
            _uiState.value = _uiState.value.copy(isSyncing = true, lastError = null)
        }
        try {
            progressStore.flush()
            listeningLogStore.flush()

            var lastResult: Result<String> = Result.failure(IllegalStateException("同步失败"))
            var attempts = 0
            while (attempts < 2) {
                attempts++
                val attemptResult = runSingleSyncPass(cfg, connectTimeoutMs, readTimeoutMs, onProgressMerged)
                if (attemptResult.isSuccess) {
                    lastResult = attemptResult
                    break
                }
                val ex = attemptResult.exceptionOrNull()
                if (ex is ConflictRetryException && attempts < 2) {
                    continue
                }
                lastResult = attemptResult
                break
            }

            val now = System.currentTimeMillis()
            lastResult.fold(
                onSuccess = { summary ->
                    prefs.edit().putLong(KEY_LAST_SYNC_AT, now).apply()
                    _uiState.value = _uiState.value.copy(
                        isSyncing = false,
                        lastSyncAtMillis = now,
                        lastResultMessage = summary,
                        lastError = null
                    )
                },
                onFailure = { err ->
                    if (manual) {
                        val errText = err.message ?: "同步失败"
                        _uiState.value = _uiState.value.copy(
                            isSyncing = false,
                            lastError = errText
                        )
                    }
                    // Silent auto-sync failures never touch UI or interrupt playback
                }
            )
            lastResult
        } finally {
            activeSyncIsAuto.set(false)
            if (!manual) {
                activeAutoJob.set(null)
            }
            syncInFlight.set(false)
        }
    }

    suspend fun syncForExit(timeoutMs: Long = 8_000L): Result<String> {
        if (!_uiState.value.config.isConfigured) {
            return Result.success("未配置同步")
        }
        val timedResult = withTimeoutOrNull(timeoutMs) {
            syncNow(
                manual = true,
                connectTimeoutMs = EXIT_CONNECT_TIMEOUT_MS,
                readTimeoutMs = EXIT_READ_TIMEOUT_MS
            )
        }
        if (timedResult == null) {
            abortActiveSyncForExit()
            return Result.failure(IllegalStateException("同步超时，已安全跳过"))
        }
        return timedResult
    }

    fun abortActiveSyncForExit() {
        activeAutoJob.getAndSet(null)?.cancel()
        activeConnection.getAndSet(null)?.disconnect()
        _uiState.value = _uiState.value.copy(isSyncing = false)
    }

    private suspend fun runSingleSyncPass(
        cfg: GitHubSyncConfig,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        onProgressMerged: (() -> Unit)?
    ): Result<String> {
        val contentsBaseUrl = buildContentsUrl(cfg.owner, cfg.repo, cfg.filePath)
        val getUrl = "$contentsBaseUrl?ref=${encodeSegment(cfg.branch)}"

        val getResp = try {
            executeHttp(
                method = "GET",
                urlString = getUrl,
                token = cfg.token,
                body = null,
                connectTimeoutMs = connectTimeoutMs,
                readTimeoutMs = readTimeoutMs
            )
        } catch (e: Exception) {
            return Result.failure(IllegalStateException(formatNetworkError(e)))
        }

        val remoteSha: String?
        val remotePayload: RemoteSyncPayload

        when (getResp.code) {
            200 -> {
                val json = JSONObject(getResp.body)
                remoteSha = json.optString("sha", "").takeIf { it.isNotEmpty() }
                var rawJsonText = ""
                val encodedContent = json.optString("content", "")
                if (encodedContent.isNotEmpty()) {
                    val cleaned = encodedContent.replace("\n", "").replace("\r", "")
                    rawJsonText = String(Base64.decode(cleaned, Base64.DEFAULT), Charsets.UTF_8)
                } else {
                    val downloadUrl = json.optString("download_url", "")
                    if (downloadUrl.isNotEmpty()) {
                        val dlResp = executeHttp(
                            method = "GET",
                            urlString = downloadUrl,
                            token = cfg.token,
                            body = null,
                            connectTimeoutMs = connectTimeoutMs,
                            readTimeoutMs = readTimeoutMs
                        )
                        if (dlResp.code == 200) {
                            rawJsonText = dlResp.body
                        }
                    }
                }
                remotePayload = parseSyncPayload(rawJsonText)
            }
            404 -> {
                remoteSha = null
                remotePayload = RemoteSyncPayload()
            }
            401, 403 -> {
                return Result.failure(IllegalStateException("Token 无效或缺少该仓库 Contents 读写权限（HTTP ${getResp.code}）"))
            }
            else -> {
                return Result.failure(IllegalStateException("拉取云端日志失败（HTTP ${getResp.code}）：${extractGitHubMessage(getResp.body)}"))
            }
        }

        // 1. Merge remote logs into local ListeningLogStore
        val logsChanged = listeningLogStore.mergeRemoteLogs(remotePayload.logs)

        // 2. Build effective remote progress (remote.progress supplemented by newer remote.logs entries)
        val effectiveRemoteProgress = LinkedHashMap<String, TrackProgress>(remotePayload.progress.size + remotePayload.logs.size)
        effectiveRemoteProgress.putAll(remotePayload.progress)
        for (log in remotePayload.logs) {
            if (log.relativePath.isBlank()) continue
            val existing = effectiveRemoteProgress[log.relativePath]
            if (existing == null || log.lastUpdatedAtMillis > existing.updatedAt) {
                val dur = if (log.durationMs > 0L) log.durationMs else (existing?.durationMs ?: 0L)
                val completed = dur > 0L && log.positionMs >= (dur - 2000L).coerceAtLeast(0L)
                effectiveRemoteProgress[log.relativePath] = TrackProgress(
                    positionMs = log.positionMs.coerceAtLeast(0L),
                    durationMs = dur,
                    isCompleted = completed,
                    updatedAt = log.lastUpdatedAtMillis
                )
            }
        }

        val progressChanged = progressStore.mergeRemoteProgress(effectiveRemoteProgress) { remotePath ->
            libraryRepository.resolveTrackPath(remotePath)
        }
        if (progressChanged > 0) {
            withContext(Dispatchers.Main) {
                onProgressMerged?.invoke()
            }
        }

        // 3. Build merged payload to push (preserve remote-only device tracks + local tracks)
        val mergedLogs = listeningLogStore.exportEntries()
        val mergedProgress = LinkedHashMap<String, TrackProgress>()
        mergedProgress.putAll(remotePayload.progress)
        for ((localPath, localProg) in progressStore.state.value.tracks) {
            val prev = mergedProgress[localPath]
            if (prev == null || localProg.updatedAt > prev.updatedAt) {
                mergedProgress[localPath] = localProg
            }
        }
        val trimmedProgress = if (mergedProgress.size > MAX_SYNC_PROGRESS_ITEMS) {
            mergedProgress.entries
                .sortedByDescending { it.value.updatedAt }
                .take(MAX_SYNC_PROGRESS_ITEMS)
                .associate { it.key to it.value }
        } else {
            mergedProgress
        }

        val candidateCanonical = buildCanonicalDigest(mergedLogs, trimmedProgress)
        val remoteCanonical = buildCanonicalDigest(remotePayload.logs, remotePayload.progress)
        if (remoteSha != null && candidateCanonical == remoteCanonical) {
            return Result.success(
                if (logsChanged > 0 || progressChanged > 0) {
                    "同步完成 · 拉取日志 $logsChanged 条 · 更新本机进度 $progressChanged 首"
                } else {
                    "已是最新，无需上传"
                }
            )
        }

        // 4. Upload merged JSON via GitHub Contents API PUT
        val payloadJson = serializeSyncPayload(
            logs = mergedLogs,
            progress = trimmedProgress,
            updatedBy = currentDeviceName(),
            updatedAt = System.currentTimeMillis()
        )
        val contentBase64 = Base64.encodeToString(payloadJson.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val putBody = JSONObject().apply {
            put("message", "sync: quietplayer logs (${currentDeviceName()})")
            put("branch", cfg.branch)
            put("content", contentBase64)
            if (!remoteSha.isNullOrEmpty()) {
                put("sha", remoteSha)
            }
        }

        val putResp = try {
            executeHttp(
                method = "PUT",
                urlString = contentsBaseUrl,
                token = cfg.token,
                body = putBody.toString(),
                connectTimeoutMs = connectTimeoutMs,
                readTimeoutMs = readTimeoutMs
            )
        } catch (e: Exception) {
            return Result.failure(IllegalStateException(formatNetworkError(e)))
        }

        return when (putResp.code) {
            200, 201 -> Result.success(
                "同步完成 · 拉取日志 $logsChanged 条 · 更新本机进度 $progressChanged 首 · 云端共 ${mergedLogs.size} 条"
            )
            409 -> Result.failure(ConflictRetryException("远端存在并发更新，正在重试"))
            401, 403 -> Result.failure(IllegalStateException("无写入权限，请确认 Token 开启了 Contents Read and write（HTTP ${putResp.code}）"))
            404, 422 -> Result.failure(IllegalStateException("分支或路径无效（HTTP ${putResp.code}）：${extractGitHubMessage(putResp.body)}"))
            else -> Result.failure(IllegalStateException("上传云端失败（HTTP ${putResp.code}）：${extractGitHubMessage(putResp.body)}"))
        }
    }

    private fun parseSyncPayload(rawJson: String): RemoteSyncPayload {
        if (rawJson.isBlank()) return RemoteSyncPayload()
        return try {
            val root = JSONObject(rawJson)
            val logsArr = root.optJSONArray("logs") ?: JSONArray()
            val logs = ArrayList<ListeningLogEntry>(logsArr.length())
            for (i in 0 until logsArr.length()) {
                val obj = logsArr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "")
                if (id.isEmpty()) continue
                val rel = obj.optString("relativePath", "")
                if (rel.isEmpty()) continue
                logs.add(
                    ListeningLogEntry(
                        id = id,
                        relativePath = rel,
                        title = obj.optString("title", rel.substringAfterLast('/')),
                        folderPath = obj.optString("folderPath", ""),
                        folderName = obj.optString("folderName", "根目录"),
                        startedAtMillis = obj.optLong("startedAtMillis", 0L),
                        lastUpdatedAtMillis = obj.optLong("lastUpdatedAtMillis", 0L),
                        positionMs = obj.optLong("positionMs", 0L),
                        durationMs = obj.optLong("durationMs", 0L),
                        deviceName = obj.optString("deviceName", "")
                    )
                )
            }

            val progObj = root.optJSONObject("progress") ?: JSONObject()
            val progMap = LinkedHashMap<String, TrackProgress>()
            val keys = progObj.keys()
            while (keys.hasNext()) {
                val path = keys.next()
                val item = progObj.optJSONObject(path) ?: continue
                progMap[path] = TrackProgress(
                    positionMs = item.optLong("positionMs", 0L),
                    durationMs = item.optLong("durationMs", 0L),
                    isCompleted = item.optBoolean("isCompleted", false),
                    updatedAt = item.optLong("updatedAt", 0L)
                )
            }
            RemoteSyncPayload(logs = logs, progress = progMap)
        } catch (_: Exception) {
            RemoteSyncPayload()
        }
    }

    private fun serializeSyncPayload(
        logs: List<ListeningLogEntry>,
        progress: Map<String, TrackProgress>,
        updatedBy: String,
        updatedAt: Long
    ): String {
        val root = JSONObject()
        root.put("schemaVersion", 1)
        root.put("updatedAt", updatedAt)
        root.put("updatedBy", updatedBy)

        val logsArr = JSONArray()
        for (entry in logs) {
            val obj = JSONObject()
            obj.put("id", entry.id)
            obj.put("relativePath", entry.relativePath)
            obj.put("title", entry.title)
            obj.put("folderPath", entry.folderPath)
            obj.put("folderName", entry.folderName)
            obj.put("startedAtMillis", entry.startedAtMillis)
            obj.put("lastUpdatedAtMillis", entry.lastUpdatedAtMillis)
            obj.put("positionMs", entry.positionMs)
            obj.put("durationMs", entry.durationMs)
            if (entry.deviceName.isNotBlank()) {
                obj.put("deviceName", entry.deviceName)
            }
            logsArr.put(obj)
        }
        root.put("logs", logsArr)

        val progObj = JSONObject()
        for (key in progress.keys.sorted()) {
            val item = progress[key] ?: continue
            val obj = JSONObject()
            obj.put("positionMs", item.positionMs)
            obj.put("durationMs", item.durationMs)
            obj.put("isCompleted", item.isCompleted)
            obj.put("updatedAt", item.updatedAt)
            progObj.put(key, obj)
        }
        root.put("progress", progObj)
        return root.toString(2)
    }

    private fun buildCanonicalDigest(
        logs: List<ListeningLogEntry>,
        progress: Map<String, TrackProgress>
    ): String {
        val sb = StringBuilder()
        val sortedLogs = logs.sortedWith(compareByDescending<ListeningLogEntry> { it.lastUpdatedAtMillis }.thenBy { it.id })
        for (entry in sortedLogs) {
            sb.append(entry.id).append('|')
                .append(entry.relativePath).append('|')
                .append(entry.lastUpdatedAtMillis).append('|')
                .append(entry.positionMs).append('|')
                .append(entry.deviceName).append('\n')
        }
        sb.append("--\n")
        for (key in progress.keys.sorted()) {
            val p = progress[key] ?: continue
            sb.append(key).append('|')
                .append(p.positionMs).append('|')
                .append(p.isCompleted).append('|')
                .append(p.updatedAt).append('\n')
        }
        return sb.toString()
    }

    private fun buildContentsUrl(owner: String, repo: String, filePath: String): String {
        val encodedSegments = filePath.split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("/") { encodeSegment(it) }
        return "https://api.github.com/repos/${encodeSegment(owner)}/${encodeSegment(repo)}/contents/$encodedSegments"
    }

    private fun encodeSegment(raw: String): String {
        return URLEncoder.encode(raw, "UTF-8").replace("+", "%20")
    }

    private fun executeHttp(
        method: String,
        urlString: String,
        token: String,
        body: String?,
        connectTimeoutMs: Int,
        readTimeoutMs: Int
    ): HttpResult {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "QuietPlayer-Android")
            if (token.isNotBlank()) {
                setRequestProperty("Authorization", "Bearer $token")
            }
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
        }
        activeConnection.set(conn)
        return try {
            if (body != null) {
                conn.outputStream.use { out ->
                    out.write(body.toByteArray(Charsets.UTF_8))
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            HttpResult(code = code, body = text)
        } finally {
            activeConnection.compareAndSet(conn, null)
            conn.disconnect()
        }
    }

    private fun extractGitHubMessage(rawBody: String): String {
        if (rawBody.isBlank()) return "无详细信息"
        return try {
            JSONObject(rawBody).optString("message", rawBody).take(120)
        } catch (_: Exception) {
            rawBody.take(120)
        }
    }

    private fun formatNetworkError(e: Exception): String {
        return when (e) {
            is IOException -> "网络请求失败（请检查网络连接或稍后重试）：${e.message ?: "连接异常"}"
            else -> e.message ?: "同步失败"
        }
    }

    private fun loadInitialUiState(): GitHubSyncUiState {
        val cfg = GitHubSyncConfig(
            owner = prefs.getString(KEY_OWNER, "").orEmpty(),
            repo = prefs.getString(KEY_REPO, "").orEmpty(),
            branch = prefs.getString(KEY_BRANCH, "main").orEmpty().ifBlank { "main" },
            filePath = prefs.getString(KEY_FILE_PATH, "quietplayer-sync.json").orEmpty().ifBlank { "quietplayer-sync.json" },
            token = prefs.getString(KEY_TOKEN, "").orEmpty(),
            deviceName = prefs.getString(KEY_DEVICE_NAME, defaultDeviceName()).orEmpty().ifBlank { defaultDeviceName() },
            autoSyncEnabled = prefs.getBoolean(KEY_AUTO_SYNC, true)
        )
        return GitHubSyncUiState(
            config = cfg,
            lastSyncAtMillis = prefs.getLong(KEY_LAST_SYNC_AT, 0L)
        )
    }

    private fun normalizeConfig(cfg: GitHubSyncConfig): GitHubSyncConfig {
        val cleanPath = cfg.filePath.trim()
            .replace('\\', '/')
            .trimStart('/')
            .ifBlank { "quietplayer-sync.json" }
        return cfg.copy(
            owner = cfg.owner.trim(),
            repo = cfg.repo.trim().removeSuffix(".git"),
            branch = cfg.branch.trim().ifBlank { "main" },
            filePath = cleanPath,
            token = cfg.token.trim(),
            deviceName = cfg.deviceName.trim().ifBlank { defaultDeviceName() }
        )
    }

    private fun defaultDeviceName(): String {
        val model = Build.MODEL.orEmpty().trim()
        return if (model.isNotEmpty()) model else "Android 设备"
    }

    private data class HttpResult(
        val code: Int,
        val body: String
    )

    private data class RemoteSyncPayload(
        val logs: List<ListeningLogEntry> = emptyList(),
        val progress: Map<String, TrackProgress> = emptyMap()
    )

    private class ConflictRetryException(message: String) : IllegalStateException(message)

    companion object {
        private const val PREFS_NAME = "quietplayer_github_sync"
        private const val KEY_OWNER = "owner"
        private const val KEY_REPO = "repo"
        private const val KEY_BRANCH = "branch"
        private const val KEY_FILE_PATH = "file_path"
        private const val KEY_TOKEN = "token"
        private const val KEY_DEVICE_NAME = "device_name"
        private const val KEY_AUTO_SYNC = "auto_sync"
        private const val KEY_LAST_SYNC_AT = "last_sync_at"
        private const val CONFIG_CODE_PREFIX = "QP_SYNC_V1:"
        private const val AUTO_SYNC_MIN_INTERVAL_MS = 10_000L
        private const val AUTO_CONNECT_TIMEOUT_MS = 6_000
        private const val AUTO_READ_TIMEOUT_MS = 8_000
        private const val MANUAL_CONNECT_TIMEOUT_MS = 12_000
        private const val MANUAL_READ_TIMEOUT_MS = 15_000
        private const val EXIT_CONNECT_TIMEOUT_MS = 5_000
        private const val EXIT_READ_TIMEOUT_MS = 6_000
        private const val MAX_SYNC_PROGRESS_ITEMS = 5000

        fun parseOwnerRepo(input: String): Pair<String, String>? {
            var cleaned = input.trim()
                .removeSuffix("/")
                .removeSuffix(".git")
            if (cleaned.startsWith("https://", ignoreCase = true)) {
                cleaned = cleaned.substringAfter("://")
            } else if (cleaned.startsWith("http://", ignoreCase = true)) {
                cleaned = cleaned.substringAfter("://")
            }
            if (cleaned.startsWith("github.com/", ignoreCase = true)) {
                cleaned = cleaned.substringAfter("/")
            }
            val parts = cleaned.split('/').map { it.trim() }.filter { it.isNotEmpty() }
            if (parts.size < 2) return null
            val owner = parts[0]
            val repo = parts[1]
            if (owner.any { it.isWhitespace() } || repo.any { it.isWhitespace() }) return null
            return owner to repo
        }
    }
}
