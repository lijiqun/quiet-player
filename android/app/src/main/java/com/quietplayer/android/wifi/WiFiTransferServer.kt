package com.quietplayer.android.wifi

import android.content.Context
import android.os.PowerManager
import com.quietplayer.android.data.LibraryRepository
import com.quietplayer.android.model.AudioFormats
import com.quietplayer.android.model.TransferLogEntry
import com.quietplayer.android.model.WiFiServerState
import com.quietplayer.android.model.formatBytes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class WiFiTransferServer(
    private val context: Context,
    private val libraryRepository: LibraryRepository
) {
    private val _state = MutableStateFlow(WiFiServerState())
    val state: StateFlow<WiFiServerState> = _state.asStateFlow()

    private val stateLock = Any()
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private var workerPool: ExecutorService? = null
    private var wakeLock: PowerManager.WakeLock? = null

    fun start() {
        synchronized(stateLock) {
            if (_state.value.isRunning) return

            var boundSocket: ServerSocket? = null
            var boundPort = 8080
            for (port in 8080..8090) {
                try {
                    boundSocket = ServerSocket(port, 50, InetAddress.getByName("0.0.0.0")).apply {
                        reuseAddress = true
                    }
                    boundPort = port
                    break
                } catch (_: Exception) {
                    // Try next port
                }
            }

            if (boundSocket == null) {
                _state.value = _state.value.copy(
                    isRunning = false,
                    url = null,
                    error = "无法绑定局域网端口（8080–8090 已被占用）"
                )
                appendLog("启动服务失败：端口不可用", isError = true)
                return
            }

            acquireWakeLock()
            serverSocket = boundSocket
            val pool = Executors.newCachedThreadPool()
            workerPool = pool

            val ip = localWiFiIpv4Address()
            val url = ip?.let { "http://$it:$boundPort" }
            val errMsg = if (ip == null) "未检测到局域网 Wi-Fi IP，请确认设备已连接 Wi-Fi" else null

            _state.value = _state.value.copy(
                isRunning = true,
                port = boundPort,
                url = url,
                error = errMsg
            )
            if (url != null) {
                appendLog("服务已启动：$url")
            } else {
                appendLog("未检测到 Wi-Fi IP 地址", isError = true)
            }

            acceptThread = Thread {
                while (!boundSocket.isClosed) {
                    try {
                        val client = boundSocket.accept()
                        pool.execute { handleClient(client) }
                    } catch (_: Exception) {
                        if (boundSocket.isClosed) break
                    }
                }
            }.apply {
                name = "qp-wifi-accept"
                isDaemon = true
                start()
            }
        }
    }

    fun stop() {
        synchronized(stateLock) {
            if (!_state.value.isRunning) return
            try {
                serverSocket?.close()
            } catch (_: Exception) {
            }
            serverSocket = null
            acceptThread = null
            workerPool?.shutdownNow()
            workerPool = null
            releaseWakeLock()

            _state.value = _state.value.copy(
                isRunning = false,
                url = null
            )
            appendLog("Wi-Fi 传书服务已停止")
        }
    }

    private fun handleClient(socket: Socket) {
        try {
            socket.soTimeout = 30_000
            val input = BufferedInputStream(socket.getInputStream(), 65536)
            val output = socket.getOutputStream()

            val headerBytes = readUntilHeaderEnd(input) ?: return
            val headerText = String(headerBytes, Charsets.UTF_8)
            val lines = headerText.split("\r\n")
            val requestLine = lines.firstOrNull() ?: return
            val parts = requestLine.split(" ", limit = 3)
            if (parts.size < 2) {
                sendJson(output, "400 Bad Request", JSONObject().put("error", "请求格式错误"))
                return
            }

            val method = parts[0].uppercase()
            val rawTarget = parts[1]
            val headers = mutableMapOf<String, String>()
            for (i in 1 until lines.size) {
                val line = lines[i]
                val colon = line.indexOf(':')
                if (colon > 0) {
                    val key = line.substring(0, colon).trim().lowercase()
                    val value = line.substring(colon + 1).trim()
                    headers[key] = value
                }
            }

            if (headers["expect"]?.lowercase()?.contains("100-continue") == true) {
                output.write("HTTP/1.1 100 Continue\r\n\r\n".toByteArray(Charsets.UTF_8))
                output.flush()
            }

            val contentLength = headers["content-length"]?.toLongOrNull() ?: 0L
            val pathOnly = rawTarget.substringBefore('?')
            val queryParams = parseQuery(rawTarget.substringAfter('?', ""))

            if (method == "OPTIONS") {
                sendResponse(output, "204 No Content", "text/plain; charset=utf-8", ByteArray(0))
                return
            }

            if (method == "GET" && pathOnly == "/") {
                sendResponse(output, "200 OK", "text/html; charset=utf-8", WebUploadPage.HTML.toByteArray(Charsets.UTF_8))
                return
            }

            if (method == "GET" && pathOnly == "/api/list") {
                val relPath = queryParams["path"].orEmpty()
                if (!libraryRepository.isValidRelativePath(relPath)) {
                    sendJson(output, "400 Bad Request", JSONObject().put("error", "目录路径不合法"))
                    return
                }
                val listing = libraryRepository.listContents(relPath)
                val foldersJson = JSONArray()
                for (folder in listing.folders) {
                    foldersJson.put(
                        JSONObject()
                            .put("name", folder.name)
                            .put("relativePath", folder.relativePath)
                            .put("trackCount", folder.trackCount)
                    )
                }
                val tracksJson = JSONArray()
                for (track in listing.tracks) {
                    tracksJson.put(
                        JSONObject()
                            .put("fileName", track.fileName)
                            .put("relativePath", track.relativePath)
                            .put("fileSize", track.fileSize)
                    )
                }
                val payload = JSONObject()
                    .put("folders", foldersJson)
                    .put("tracks", tracksJson)
                sendJson(output, "200 OK", payload)
                return
            }

            if (method == "POST" && pathOnly == "/api/mkdir") {
                val body = readExactBytes(input, contentLength, maxAllowed = 1_048_576)
                if (body == null) {
                    sendJson(output, "400 Bad Request", JSONObject().put("error", "请求体无效"))
                    return
                }
                val json = try {
                    JSONObject(String(body, Charsets.UTF_8))
                } catch (_: Exception) {
                    sendJson(output, "400 Bad Request", JSONObject().put("error", "JSON 格式错误"))
                    return
                }
                val parentPath = json.optString("path", "")
                val name = json.optString("name", "")
                if (!libraryRepository.isValidRelativePath(parentPath)) {
                    sendJson(output, "400 Bad Request", JSONObject().put("error", "父目录不合法"))
                    return
                }
                val res = libraryRepository.createFolder(name, parentPath)
                if (res.isSuccess) {
                    appendLog("新建文件夹：$name")
                    sendJson(output, "200 OK", JSONObject().put("ok", true))
                } else {
                    sendJson(
                        output,
                        "400 Bad Request",
                        JSONObject().put("error", res.exceptionOrNull()?.message ?: "创建失败")
                    )
                }
                return
            }

            if (method == "POST" && pathOnly == "/api/delete") {
                val body = readExactBytes(input, contentLength, maxAllowed = 1_048_576)
                if (body == null) {
                    sendJson(output, "400 Bad Request", JSONObject().put("error", "请求体无效"))
                    return
                }
                val json = try {
                    JSONObject(String(body, Charsets.UTF_8))
                } catch (_: Exception) {
                    sendJson(output, "400 Bad Request", JSONObject().put("error", "JSON 格式错误"))
                    return
                }
                val relPath = json.optString("relativePath", "")
                if (!libraryRepository.isValidRelativePath(relPath)) {
                    sendJson(output, "400 Bad Request", JSONObject().put("error", "目标路径不合法"))
                    return
                }
                val res = libraryRepository.deleteItem(relPath)
                if (res.isSuccess) {
                    appendLog("删除项目：$relPath")
                    sendJson(output, "200 OK", JSONObject().put("ok", true))
                } else {
                    sendJson(
                        output,
                        "400 Bad Request",
                        JSONObject().put("error", res.exceptionOrNull()?.message ?: "删除失败")
                    )
                }
                return
            }

            if (method == "POST" && pathOnly == "/api/upload") {
                val folderRel = queryParams["path"].orEmpty()
                val filenameRel = queryParams["filename"].orEmpty()
                handleStreamingUpload(input, output, folderRel, filenameRel, contentLength)
                return
            }

            sendJson(output, "404 Not Found", JSONObject().put("error", "接口不存在"))
        } catch (_: Exception) {
            // Connection reset or socket closed
        } finally {
            try {
                socket.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun handleStreamingUpload(
        input: InputStream,
        output: OutputStream,
        folderRel: String,
        filenameRel: String,
        contentLength: Long
    ) {
        if (contentLength < 0L) {
            sendJson(output, "411 Length Required", JSONObject().put("error", "缺少 Content-Length"))
            return
        }
        if (!libraryRepository.isValidRelativePath(folderRel) || !libraryRepository.isValidRelativePath(filenameRel)) {
            sendJson(output, "400 Bad Request", JSONObject().put("error", "上传路径包含非法字符"))
            return
        }

        val folderParts = folderRel.replace('\\', '/').split('/').map { it.trim() }.filter { it.isNotEmpty() && it != "." }
        val fileParts = filenameRel.replace('\\', '/').split('/').map { it.trim() }.filter { it.isNotEmpty() && it != "." }
        val lastName = fileParts.lastOrNull()
        if (lastName == null || lastName.startsWith(".")) {
            sendJson(output, "400 Bad Request", JSONObject().put("error", "文件名不合法"))
            return
        }

        val ext = lastName.substringAfterLast('.', "").lowercase()
        val isCoverImage = AudioFormats.isCoverImageFileName(lastName)
        if (!AudioFormats.isSupportedExtension(ext) && !isCoverImage) {
            sendJson(output, "400 Bad Request", JSONObject().put("error", "不支持的音频格式：.$ext"))
            return
        }

        val relativeDest = (folderParts + fileParts).joinToString("/")
        val targetFile = libraryRepository.resolveSafeFile(relativeDest)
        if (targetFile == null) {
            sendJson(output, "400 Bad Request", JSONObject().put("error", "越权路径被拒绝"))
            return
        }

        val destDir = targetFile.parentFile ?: libraryRepository.libraryRoot
        if (!destDir.exists() && !destDir.mkdirs()) {
            sendJson(output, "500 Internal Server Error", JSONObject().put("error", "创建目标目录失败"))
            return
        }

        val tempFile = File.createTempFile("qp-upload-", ".tmp", context.cacheDir)
        var remaining = contentLength
        val buffer = ByteArray(65536)
        try {
            tempFile.outputStream().use { fileOut ->
                while (remaining > 0L) {
                    val toRead = minOf(remaining, buffer.size.toLong()).toInt()
                    val read = input.read(buffer, 0, toRead)
                    if (read <= 0) {
                        tempFile.delete()
                        appendLog("上传中断：$lastName", isError = true)
                        sendJson(output, "400 Bad Request", JSONObject().put("error", "文件上传未完成"))
                        return
                    }
                    fileOut.write(buffer, 0, read)
                    remaining -= read.toLong()
                }
                fileOut.flush()
            }

            val finalFile = if (isCoverImage) {
                File(destDir, lastName).also { existing ->
                    if (existing.exists()) existing.delete()
                }
            } else {
                libraryRepository.uniqueDestinationFile(destDir, lastName)
            }
            if (!tempFile.renameTo(finalFile)) {
                tempFile.copyTo(finalFile, overwrite = true)
                tempFile.delete()
            }

            val relDisplay = (folderParts + fileParts.dropLast(1) + finalFile.name).joinToString("/")
            libraryRepository.notifyChanged()
            synchronized(stateLock) {
                _state.value = _state.value.copy(uploadedCount = _state.value.uploadedCount + 1)
            }
            appendLog("收到文件：$relDisplay（${formatBytes(contentLength)}）")
            sendJson(
                output,
                "200 OK",
                JSONObject().put("ok", true).put("savedAs", finalFile.name)
            )
        } catch (_: Exception) {
            tempFile.delete()
            appendLog("保存文件失败：$lastName", isError = true)
            sendJson(output, "500 Internal Server Error", JSONObject().put("error", "保存文件失败"))
        }
    }

    private fun readUntilHeaderEnd(input: InputStream): ByteArray? {
        val out = ByteArrayOutputStream(1024)
        var state = 0 // 0->\r->1->\n->2->\r->3->\n(4)
        while (out.size() < 65536) {
            val b = input.read()
            if (b < 0) return null
            out.write(b)
            state = when (state) {
                0 -> if (b == 13) 1 else 0
                1 -> if (b == 10) 2 else if (b == 13) 1 else 0
                2 -> if (b == 13) 3 else 0
                3 -> if (b == 10) 4 else if (b == 13) 1 else 0
                else -> 0
            }
            if (state == 4) {
                val arr = out.toByteArray()
                return arr.copyOf(arr.size - 4)
            }
        }
        return null
    }

    private fun readExactBytes(input: InputStream, length: Long, maxAllowed: Int): ByteArray? {
        if (length < 0L || length > maxAllowed.toLong()) return null
        val target = length.toInt()
        val result = ByteArray(target)
        var offset = 0
        while (offset < target) {
            val read = input.read(result, offset, target - offset)
            if (read <= 0) return null
            offset += read
        }
        return result
    }

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isEmpty()) return emptyMap()
        val map = mutableMapOf<String, String>()
        for (pair in query.split('&')) {
            if (pair.isEmpty()) continue
            val eq = pair.indexOf('=')
            if (eq > 0) {
                val k = URLDecoder.decode(pair.substring(0, eq), "UTF-8")
                val v = URLDecoder.decode(pair.substring(eq + 1), "UTF-8")
                map[k] = v
            }
        }
        return map
    }

    private fun sendJson(output: OutputStream, status: String, json: JSONObject) {
        val bytes = json.toString().toByteArray(Charsets.UTF_8)
        sendResponse(output, status, "application/json; charset=utf-8", bytes)
    }

    private fun sendResponse(output: OutputStream, status: String, contentType: String, body: ByteArray) {
        val header = buildString {
            append("HTTP/1.1 ").append(status).append("\r\n")
            append("Content-Type: ").append(contentType).append("\r\n")
            append("Content-Length: ").append(body.size).append("\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n")
            append("Access-Control-Allow-Headers: Content-Type\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(header.toByteArray(Charsets.UTF_8))
        if (body.isNotEmpty()) {
            output.write(body)
        }
        output.flush()
    }

    private fun appendLog(message: String, isError: Boolean = false) {
        val entry = TransferLogEntry(
            id = UUID.randomUUID().toString(),
            timestampMillis = System.currentTimeMillis(),
            message = message,
            isError = isError
        )
        synchronized(stateLock) {
            val nextLogs = (listOf(entry) + _state.value.logs).take(40)
            _state.value = _state.value.copy(logs = nextLogs)
        }
    }

    private fun acquireWakeLock() {
        try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            if (wakeLock == null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "QuietPlayer::WiFiTransfer")
                    .apply { setReferenceCounted(false) }
            }
            wakeLock?.acquire(60 * 60 * 1000L)
        } catch (_: Exception) {
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Exception) {
        }
    }

    companion object {
        fun localWiFiIpv4Address(): String? {
            return try {
                val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
                var fallback: String? = null
                for (intf in interfaces) {
                    if (!intf.isUp || intf.isLoopback) continue
                    val name = intf.name.lowercase()
                    val addrs = intf.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            val ip = addr.hostAddress ?: continue
                            if (name.startsWith("wlan") || name.startsWith("ap")) {
                                return ip
                            }
                            if (fallback == null) {
                                fallback = ip
                            }
                        }
                    }
                }
                fallback
            } catch (_: Exception) {
                null
            }
        }
    }
}
