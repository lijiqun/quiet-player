import Foundation
import Network
import UIKit
import Combine
import Darwin

@MainActor
final class WiFiTransferServer: ObservableObject {
    @Published private(set) var isRunning: Bool = false
    @Published private(set) var serverURLString: String?
    @Published private(set) var currentPort: UInt16 = 8080
    @Published private(set) var lastError: String?
    @Published private(set) var uploadedCount: Int = 0
    @Published private(set) var recentLogs: [TransferLogEntry] = []

    private let libraryManager: LibraryManager
    private var listener: NWListener?
    private let listenerQueue = DispatchQueue(label: "com.quietplayer.wifi.listener")
    private var activeSessions: [ObjectIdentifier: HTTPConnectionSession] = [:]

    init(libraryManager: LibraryManager) {
        self.libraryManager = libraryManager
    }

    func start() {
        guard !isRunning else { return }
        lastError = nil
        tryStartListener(port: 8080, maxPort: 8090)
    }

    func stop() {
        listener?.cancel()
        listener = nil
        for (_, session) in activeSessions {
            session.cancel()
        }
        activeSessions.removeAll()
        isRunning = false
        serverURLString = nil
        UIApplication.shared.isIdleTimerDisabled = false
        appendLog("Wi-Fi 传书服务已停止")
    }

    private func tryStartListener(port: UInt16, maxPort: UInt16) {
        guard let nwPort = NWEndpoint.Port(rawValue: port) else {
            lastError = "端口不可用。"
            return
        }

        do {
            let params = NWParameters.tcp
            params.allowLocalEndpointReuse = true
            let newListener = try NWListener(using: params, on: nwPort)

            newListener.stateUpdateHandler = { [weak self] state in
                Task { @MainActor [weak self] in
                    guard let self else { return }
                    switch state {
                    case .ready:
                        self.currentPort = port
                        self.isRunning = true
                        self.lastError = nil
                        UIApplication.shared.isIdleTimerDisabled = true
                        if let ip = Self.localWiFiIPv4Address() {
                            self.serverURLString = "http://\(ip):\(port)"
                            self.appendLog("服务已启动：http://\(ip):\(port)")
                        } else {
                            self.serverURLString = nil
                            self.lastError = "未检测到局域网 Wi-Fi IP，请确认 iPad 已连接 Wi-Fi。"
                            self.appendLog("未检测到 Wi-Fi IP 地址", isError: true)
                        }
                    case .failed(let error):
                        newListener.cancel()
                        if port < maxPort {
                            self.tryStartListener(port: port + 1, maxPort: maxPort)
                        } else {
                            self.isRunning = false
                            self.serverURLString = nil
                            UIApplication.shared.isIdleTimerDisabled = false
                            self.lastError = "启动服务失败：\(error.localizedDescription)"
                            self.appendLog("启动失败：\(error.localizedDescription)", isError: true)
                        }
                    case .cancelled:
                        break
                    default:
                        break
                    }
                }
            }

            newListener.newConnectionHandler = { [weak self] connection in
                Task { @MainActor [weak self] in
                    self?.acceptConnection(connection)
                }
            }

            listener = newListener
            newListener.start(queue: listenerQueue)
        } catch {
            if port < maxPort {
                tryStartListener(port: port + 1, maxPort: maxPort)
            } else {
                lastError = "无法启动本地服务器：\(error.localizedDescription)"
            }
        }
    }

    private func acceptConnection(_ connection: NWConnection) {
        let session = HTTPConnectionSession(
            connection: connection,
            libraryRootURL: libraryManager.libraryRootURL,
            onListRequested: { [weak self] relPath in
                guard let self else { return nil }
                return await MainActor.run {
                    let result = self.libraryManager.listContents(relativeFolderPath: relPath)
                    return HTTPListPayload(
                        folders: result.folders.map {
                            HTTPFolderItem(name: $0.name, relativePath: $0.relativePath, trackCount: $0.trackCount)
                        },
                        tracks: result.tracks.map {
                            HTTPTrackItem(fileName: $0.fileName, relativePath: $0.relativePath, fileSize: $0.fileSize)
                        }
                    )
                }
            },
            onCreateFolderRequested: { [weak self] parentPath, name in
                guard let self else { return "服务已关闭" }
                return await MainActor.run {
                    do {
                        try self.libraryManager.createFolder(name: name, in: parentPath)
                        self.appendLog("新建文件夹：\(name)")
                        return nil
                    } catch {
                        return error.localizedDescription
                    }
                }
            },
            onDeleteRequested: { [weak self] relPath in
                guard let self else { return "服务已关闭" }
                return await MainActor.run {
                    do {
                        try self.libraryManager.deleteItem(relativePath: relPath)
                        self.appendLog("删除项目：\(relPath)")
                        return nil
                    } catch {
                        return error.localizedDescription
                    }
                }
            },
            onFileUploaded: { [weak self] displayPath, byteCount in
                Task { @MainActor [weak self] in
                    guard let self else { return }
                    self.uploadedCount += 1
                    self.libraryManager.notifyChanged()
                    self.appendLog("收到文件：\(displayPath)（\(formatBytes(byteCount))）")
                }
            },
            onErrorLog: { [weak self] message in
                Task { @MainActor [weak self] in
                    self?.appendLog(message, isError: true)
                }
            },
            onClosed: { [weak self] sessionObj in
                Task { @MainActor [weak self] in
                    self?.activeSessions.removeValue(forKey: ObjectIdentifier(sessionObj))
                }
            }
        )
        activeSessions[ObjectIdentifier(session)] = session
        session.start()
    }

    func appendLog(_ message: String, isError: Bool = false) {
        recentLogs.insert(TransferLogEntry(message: message, isError: isError), at: 0)
        if recentLogs.count > 40 {
            recentLogs.removeLast(recentLogs.count - 40)
        }
    }

    static func localWiFiIPv4Address() -> String? {
        var ifaddr: UnsafeMutablePointer<ifaddrs>?
        guard getifaddrs(&ifaddr) == 0, let firstAddr = ifaddr else {
            return nil
        }
        defer { freeifaddrs(ifaddr) }

        var fallbackIP: String?
        var cursor: UnsafeMutablePointer<ifaddrs>? = firstAddr
        while let current = cursor {
            let interface = current.pointee
            let flags = Int32(interface.ifa_flags)
            let isUpAndRunning = (flags & (IFF_UP | IFF_RUNNING)) == (IFF_UP | IFF_RUNNING)
            let isLoopback = (flags & IFF_LOOPBACK) == IFF_LOOPBACK

            if isUpAndRunning && !isLoopback, let addr = interface.ifa_addr, addr.pointee.sa_family == UInt8(AF_INET) {
                let name = String(cString: interface.ifa_name)
                var hostname = [CChar](repeating: 0, count: Int(NI_MAXHOST))
                let res = getnameinfo(
                    addr,
                    socklen_t(addr.pointee.sa_len),
                    &hostname,
                    socklen_t(hostname.count),
                    nil,
                    0,
                    NI_NUMERICHOST
                )
                if res == 0 {
                    let ip = String(cString: hostname)
                    if name == "en0" {
                        return ip
                    }
                    if name.hasPrefix("en") || name.hasPrefix("bridge") {
                        fallbackIP = ip
                    } else if fallbackIP == nil {
                        fallbackIP = ip
                    }
                }
            }
            cursor = interface.ifa_next
        }
        return fallbackIP
    }
}

// MARK: - HTTP Connection Session

private struct HTTPFolderItem: Encodable {
    let name: String
    let relativePath: String
    let trackCount: Int
}

private struct HTTPTrackItem: Encodable {
    let fileName: String
    let relativePath: String
    let fileSize: Int64
}

private struct HTTPListPayload: Encodable {
    let folders: [HTTPFolderItem]
    let tracks: [HTTPTrackItem]
}

private struct MkdirRequestBody: Decodable {
    let path: String?
    let name: String
}

private struct DeleteRequestBody: Decodable {
    let relativePath: String
}

private final class HTTPConnectionSession {
    private let connection: NWConnection
    private let queue = DispatchQueue(label: "com.quietplayer.wifi.session")
    private let libraryRootURL: URL
    private let onListRequested: (String) async -> HTTPListPayload?
    private let onCreateFolderRequested: (String, String) async -> String?
    private let onDeleteRequested: (String) async -> String?
    private let onFileUploaded: (String, Int64) -> Void
    private let onErrorLog: (String) -> Void
    private let onClosed: (HTTPConnectionSession) -> Void

    private var buffer = Data()
    private var finished = false
    private let maxHeaderBytes = 65536
    private let maxControlBodyBytes = 1_048_576

    init(
        connection: NWConnection,
        libraryRootURL: URL,
        onListRequested: @escaping (String) async -> HTTPListPayload?,
        onCreateFolderRequested: @escaping (String, String) async -> String?,
        onDeleteRequested: @escaping (String) async -> String?,
        onFileUploaded: @escaping (String, Int64) -> Void,
        onErrorLog: @escaping (String) -> Void,
        onClosed: @escaping (HTTPConnectionSession) -> Void
    ) {
        self.connection = connection
        self.libraryRootURL = libraryRootURL
        self.onListRequested = onListRequested
        self.onCreateFolderRequested = onCreateFolderRequested
        self.onDeleteRequested = onDeleteRequested
        self.onFileUploaded = onFileUploaded
        self.onErrorLog = onErrorLog
        self.onClosed = onClosed
    }

    func start() {
        connection.stateUpdateHandler = { [weak self] state in
            guard let self else { return }
            if case .failed = state {
                self.closeSession()
            } else if case .cancelled = state {
                self.closeSession()
            }
        }
        connection.start(queue: queue)
        receiveHeaders()
    }

    func cancel() {
        queue.async { [weak self] in
            self?.closeSession()
        }
    }

    private func closeSession() {
        guard !finished else { return }
        finished = true
        connection.cancel()
        onClosed(self)
    }

    private func receiveHeaders() {
        connection.receive(minimumIncompleteLength: 1, maximumLength: 65536) { [weak self] data, _, isComplete, error in
            guard let self, !self.finished else { return }
            if let data, !data.isEmpty {
                self.buffer.append(data)
            }
            let delimiter = Data("\r\n\r\n".utf8)
            if let range = self.buffer.range(of: delimiter) {
                let headerData = self.buffer.subdata(in: 0..<range.lowerBound)
                let remainder = self.buffer.subdata(in: range.upperBound..<self.buffer.count)
                self.buffer.removeAll(keepingCapacity: false)
                self.processHeader(headerData: headerData, initialBody: remainder)
                return
            }
            if self.buffer.count > self.maxHeaderBytes {
                self.sendJSON(status: "431 Request Header Fields Too Large", jsonObject: ["error": "请求头过大"])
                return
            }
            if isComplete || error != nil {
                self.closeSession()
                return
            }
            self.receiveHeaders()
        }
    }

    private func processHeader(headerData: Data, initialBody: Data) {
        guard let headerString = String(data: headerData, encoding: .utf8) else {
            sendJSON(status: "400 Bad Request", jsonObject: ["error": "无效的请求头"])
            return
        }
        let lines = headerString.components(separatedBy: "\r\n")
        guard let requestLine = lines.first else {
            sendJSON(status: "400 Bad Request", jsonObject: ["error": "缺少请求行"])
            return
        }
        let parts = requestLine.split(separator: " ", maxSplits: 2).map(String.init)
        guard parts.count >= 2 else {
            sendJSON(status: "400 Bad Request", jsonObject: ["error": "请求格式错误"])
            return
        }

        let method = parts[0].uppercased()
        let rawTarget = parts[1]
        var headers: [String: String] = [:]
        for line in lines.dropFirst() {
            if let colon = line.firstIndex(of: ":") {
                let key = line[..<colon].trimmingCharacters(in: .whitespaces).lowercased()
                let value = line[line.index(after: colon)...].trimmingCharacters(in: .whitespaces)
                headers[key] = value
            }
        }

        if let expect = headers["expect"], expect.lowercased().contains("100-continue") {
            let contData = Data("HTTP/1.1 100 Continue\r\n\r\n".utf8)
            connection.send(content: contData, completion: .contentProcessed({ _ in }))
        }

        let contentLength = Int64(headers["content-length"] ?? "0") ?? 0
        let urlComponents = URLComponents(string: "http://localhost" + rawTarget)
        let path = urlComponents?.path ?? "/"
        let queryItems = urlComponents?.queryItems ?? []

        if method == "OPTIONS" {
            sendResponse(status: "204 No Content", contentType: "text/plain", body: Data())
            return
        }

        if method == "GET" && path == "/" {
            sendResponse(
                status: "200 OK",
                contentType: "text/html; charset=utf-8",
                body: Data(WebUploadPage.html.utf8)
            )
            return
        }

        if method == "GET" && path == "/api/list" {
            let relPath = queryValue("path", from: queryItems) ?? ""
            guard isSafeRelativePath(relPath) else {
                sendJSON(status: "400 Bad Request", jsonObject: ["error": "目录路径不合法"])
                return
            }
            Task { [weak self] in
                guard let self else { return }
                if let payload = await self.onListRequested(relPath),
                   let data = try? JSONEncoder().encode(payload) {
                    self.queue.async {
                        self.sendResponse(status: "200 OK", contentType: "application/json; charset=utf-8", body: data)
                    }
                } else {
                    self.queue.async {
                        self.sendJSON(status: "500 Internal Server Error", jsonObject: ["error": "读取目录失败"])
                    }
                }
            }
            return
        }

        if method == "POST" && path == "/api/mkdir" {
            readSmallBody(initialBody: initialBody, expectedLength: contentLength) { [weak self] bodyData in
                guard let self else { return }
                guard let req = try? JSONDecoder().decode(MkdirRequestBody.self, from: bodyData) else {
                    self.sendJSON(status: "400 Bad Request", jsonObject: ["error": "请求参数无效"])
                    return
                }
                let parent = req.path ?? ""
                guard self.isSafeRelativePath(parent) else {
                    self.sendJSON(status: "400 Bad Request", jsonObject: ["error": "父目录路径不合法"])
                    return
                }
                Task {
                    let errMsg = await self.onCreateFolderRequested(parent, req.name)
                    self.queue.async {
                        if let errMsg {
                            self.sendJSON(status: "400 Bad Request", jsonObject: ["error": errMsg])
                        } else {
                            self.sendJSON(status: "200 OK", jsonObject: ["ok": true])
                        }
                    }
                }
            }
            return
        }

        if method == "POST" && path == "/api/delete" {
            readSmallBody(initialBody: initialBody, expectedLength: contentLength) { [weak self] bodyData in
                guard let self else { return }
                guard let req = try? JSONDecoder().decode(DeleteRequestBody.self, from: bodyData) else {
                    self.sendJSON(status: "400 Bad Request", jsonObject: ["error": "请求参数无效"])
                    return
                }
                guard self.isSafeRelativePath(req.relativePath) else {
                    self.sendJSON(status: "400 Bad Request", jsonObject: ["error": "目标路径不合法"])
                    return
                }
                Task {
                    let errMsg = await self.onDeleteRequested(req.relativePath)
                    self.queue.async {
                        if let errMsg {
                            self.sendJSON(status: "400 Bad Request", jsonObject: ["error": errMsg])
                        } else {
                            self.sendJSON(status: "200 OK", jsonObject: ["ok": true])
                        }
                    }
                }
            }
            return
        }

        if method == "POST" && path == "/api/upload" {
            let folderRel = queryValue("path", from: queryItems) ?? ""
            let filenameRel = queryValue("filename", from: queryItems) ?? ""
            handleStreamingUpload(
                folderRel: folderRel,
                filenameRel: filenameRel,
                contentLength: contentLength,
                initialBody: initialBody
            )
            return
        }

        sendJSON(status: "404 Not Found", jsonObject: ["error": "接口不存在"])
    }

    private func readSmallBody(
        initialBody: Data,
        expectedLength: Int64,
        completion: @escaping (Data) -> Void
    ) {
        if expectedLength < 0 || expectedLength > Int64(maxControlBodyBytes) {
            sendJSON(status: "413 Payload Too Large", jsonObject: ["error": "请求体过大"])
            return
        }
        var collected = initialBody
        let targetCount = Int(expectedLength)
        if collected.count >= targetCount {
            completion(Data(collected.prefix(targetCount)))
            return
        }

        func receiveNext() {
            connection.receive(minimumIncompleteLength: 1, maximumLength: 65536) { [weak self] data, _, isComplete, error in
                guard let self, !self.finished else { return }
                if let data, !data.isEmpty {
                    collected.append(data)
                }
                if collected.count >= targetCount {
                    completion(Data(collected.prefix(targetCount)))
                    return
                }
                if isComplete || error != nil {
                    self.sendJSON(status: "400 Bad Request", jsonObject: ["error": "请求体不完整"])
                    return
                }
                receiveNext()
            }
        }
        receiveNext()
    }

    private func handleStreamingUpload(
        folderRel: String,
        filenameRel: String,
        contentLength: Int64,
        initialBody: Data
    ) {
        guard contentLength >= 0 else {
            sendJSON(status: "411 Length Required", jsonObject: ["error": "缺少 Content-Length"])
            return
        }
        guard isSafeRelativePath(folderRel), isSafeRelativePath(filenameRel) else {
            sendJSON(status: "400 Bad Request", jsonObject: ["error": "上传路径包含非法字符"])
            return
        }

        let cleanFolderParts = folderRel.replacingOccurrences(of: "\\", with: "/").split(separator: "/").map(String.init).filter { !$0.isEmpty && $0 != "." }
        let cleanFileParts = filenameRel.replacingOccurrences(of: "\\", with: "/").split(separator: "/").map(String.init).filter { !$0.isEmpty && $0 != "." }
        guard let lastName = cleanFileParts.last, !lastName.hasPrefix(".") else {
            sendJSON(status: "400 Bad Request", jsonObject: ["error": "文件名不合法"])
            return
        }
        let ext = (lastName as NSString).pathExtension
        guard AudioFileFormat.isSupported(extension: ext) else {
            sendJSON(status: "400 Bad Request", jsonObject: ["error": "不支持的音频格式：.\(ext)"])
            return
        }

        let combinedParts = cleanFolderParts + cleanFileParts
        let relativeDest = combinedParts.joined(separator: "/")
        let rootStd = libraryRootURL.standardizedFileURL
        let intendedDestURL = rootStd.appendingPathComponent(relativeDest).standardizedFileURL
        guard intendedDestURL.path.hasPrefix(rootStd.path + "/") else {
            sendJSON(status: "400 Bad Request", jsonObject: ["error": "越权路径被拒绝"])
            return
        }

        let destFolderURL = intendedDestURL.deletingLastPathComponent()
        do {
            try FileManager.default.createDirectory(at: destFolderURL, withIntermediateDirectories: true)
        } catch {
            sendJSON(status: "500 Internal Server Error", jsonObject: ["error": "创建目标目录失败"])
            return
        }

        let tempURL = FileManager.default.temporaryDirectory
            .appendingPathComponent("qp-upload-\(UUID().uuidString).tmp")
        FileManager.default.createFile(atPath: tempURL.path, contents: nil)

        let fileHandle: FileHandle
        do {
            fileHandle = try FileHandle(forWritingTo: tempURL)
        } catch {
            try? FileManager.default.removeItem(at: tempURL)
            sendJSON(status: "500 Internal Server Error", jsonObject: ["error": "无法创建临时文件"])
            return
        }

        var writtenBytes: Int64 = 0
        if !initialBody.isEmpty {
            let needed = min(Int64(initialBody.count), contentLength)
            let chunk = initialBody.prefix(Int(needed))
            do {
                try fileHandle.write(contentsOf: chunk)
                writtenBytes += Int64(chunk.count)
            } catch {
                try? fileHandle.close()
                try? FileManager.default.removeItem(at: tempURL)
                sendJSON(status: "500 Internal Server Error", jsonObject: ["error": "写入磁盘失败"])
                return
            }
        }

        func finishUpload() {
            try? fileHandle.close()
            let finalURL = uniqueDestinationURL(in: destFolderURL, preferredFileName: lastName)
            do {
                try FileManager.default.moveItem(at: tempURL, to: finalURL)
                let relDisplay = (cleanFolderParts + cleanFileParts.dropLast() + [finalURL.lastPathComponent]).joined(separator: "/")
                onFileUploaded(relDisplay, writtenBytes)
                sendJSON(status: "200 OK", jsonObject: ["ok": true, "savedAs": finalURL.lastPathComponent])
            } catch {
                try? FileManager.default.removeItem(at: tempURL)
                onErrorLog("保存文件失败：\(lastName)")
                sendJSON(status: "500 Internal Server Error", jsonObject: ["error": "保存文件失败"])
            }
        }

        if writtenBytes >= contentLength {
            finishUpload()
            return
        }

        func receiveChunk() {
            let remaining = contentLength - writtenBytes
            let toRead = Int(min(remaining, 65536))
            connection.receive(minimumIncompleteLength: 1, maximumLength: toRead) { [weak self] data, _, isComplete, error in
                guard let self, !self.finished else {
                    try? fileHandle.close()
                    try? FileManager.default.removeItem(at: tempURL)
                    return
                }
                if let data, !data.isEmpty {
                    let takeCount = min(Int64(data.count), contentLength - writtenBytes)
                    let chunk = data.prefix(Int(takeCount))
                    do {
                        try fileHandle.write(contentsOf: chunk)
                        writtenBytes += Int64(chunk.count)
                    } catch {
                        try? fileHandle.close()
                        try? FileManager.default.removeItem(at: tempURL)
                        self.onErrorLog("写入失败：\(lastName)")
                        self.sendJSON(status: "500 Internal Server Error", jsonObject: ["error": "写入磁盘失败"])
                        return
                    }
                }
                if writtenBytes >= contentLength {
                    finishUpload()
                    return
                }
                if isComplete || error != nil {
                    try? fileHandle.close()
                    try? FileManager.default.removeItem(at: tempURL)
                    self.onErrorLog("上传中断：\(lastName)")
                    self.sendJSON(status: "400 Bad Request", jsonObject: ["error": "文件上传未完成"])
                    return
                }
                receiveChunk()
            }
        }

        receiveChunk()
    }

    private func uniqueDestinationURL(in directoryURL: URL, preferredFileName: String) -> URL {
        let fm = FileManager.default
        let baseURL = directoryURL.appendingPathComponent(preferredFileName)
        if !fm.fileExists(atPath: baseURL.path) {
            return baseURL
        }
        let stem = (preferredFileName as NSString).deletingPathExtension
        let ext = (preferredFileName as NSString).pathExtension
        var index = 1
        while true {
            let candidateName = ext.isEmpty ? "\(stem) (\(index))" : "\(stem) (\(index)).\(ext)"
            let candidateURL = directoryURL.appendingPathComponent(candidateName)
            if !fm.fileExists(atPath: candidateURL.path) {
                return candidateURL
            }
            index += 1
        }
    }

    private func queryValue(_ name: String, from items: [URLQueryItem]) -> String? {
        items.first(where: { $0.name == name })?.value
    }

    private func isSafeRelativePath(_ raw: String) -> Bool {
        let components = raw.replacingOccurrences(of: "\\", with: "/").split(separator: "/").map(String.init)
        return !components.contains("..")
    }

    private func sendJSON(status: String, jsonObject: [String: Any]) {
        let body = (try? JSONSerialization.data(withJSONObject: jsonObject)) ?? Data("{}".utf8)
        sendResponse(status: status, contentType: "application/json; charset=utf-8", body: body)
    }

    private func sendResponse(status: String, contentType: String, body: Data) {
        guard !finished else { return }
        var header = "HTTP/1.1 \(status)\r\n"
        header += "Content-Type: \(contentType)\r\n"
        header += "Content-Length: \(body.count)\r\n"
        header += "Access-Control-Allow-Origin: *\r\n"
        header += "Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n"
        header += "Access-Control-Allow-Headers: Content-Type\r\n"
        header += "Connection: close\r\n\r\n"

        var payload = Data(header.utf8)
        payload.append(body)

        connection.send(content: payload, completion: .contentProcessed({ [weak self] _ in
            self?.queue.async {
                self?.closeSession()
            }
        }))
    }
}
