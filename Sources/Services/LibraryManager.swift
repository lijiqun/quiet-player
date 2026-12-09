import Foundation
import AVFoundation
import Combine

enum LibraryError: LocalizedError {
    case invalidName
    case invalidPath
    case itemAlreadyExists
    case itemNotFound
    case unsupportedFormat

    var errorDescription: String? {
        switch self {
        case .invalidName:
            return "名称不能为空，且不能包含 / 或 .. 等非法字符。"
        case .invalidPath:
            return "目标路径不合法。"
        case .itemAlreadyExists:
            return "同名文件或文件夹已存在。"
        case .itemNotFound:
            return "找不到指定的文件或文件夹。"
        case .unsupportedFormat:
            return "不支持该音频格式。"
        }
    }
}

@MainActor
final class LibraryManager: ObservableObject {
    @Published private(set) var revision: Int = 0
    @Published private(set) var cachedDurations: [String: Double] = [:]

    let libraryRootURL: URL
    private let fileManager: FileManager
    private let progressStore: ProgressStore
    private var loadingDurationPaths: Set<String> = []

    init(progressStore: ProgressStore, fileManager: FileManager = .default) {
        self.progressStore = progressStore
        self.fileManager = fileManager
        let docsURL = fileManager.urls(for: .documentDirectory, in: .userDomainMask).first
            ?? URL(fileURLWithPath: NSTemporaryDirectory(), isDirectory: true)
        self.libraryRootURL = docsURL.appendingPathComponent("Library", isDirectory: true)
        ensureRootExists()
    }

    func ensureRootExists() {
        if !fileManager.fileExists(atPath: libraryRootURL.path) {
            try? fileManager.createDirectory(at: libraryRootURL, withIntermediateDirectories: true)
        }
    }

    func notifyChanged() {
        revision += 1
    }

    func normalizeRelativePath(_ rawPath: String) -> String {
        let trimmed = rawPath
            .replacingOccurrences(of: "\\", with: "/")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        let components = trimmed.split(separator: "/").map(String.init).filter { !$0.isEmpty && $0 != "." }
        if components.contains("..") {
            return ""
        }
        return components.joined(separator: "/")
    }

    func isValidRelativePath(_ rawPath: String) -> Bool {
        let normalized = rawPath.replacingOccurrences(of: "\\", with: "/")
        let components = normalized.split(separator: "/").map(String.init)
        return !components.contains("..")
    }

    func resolveSafeURL(relativePath: String) -> URL? {
        guard isValidRelativePath(relativePath) else { return nil }
        let clean = normalizeRelativePath(relativePath)
        let rootStd = libraryRootURL.standardizedFileURL
        let target = clean.isEmpty ? rootStd : rootStd.appendingPathComponent(clean).standardizedFileURL
        if target.path == rootStd.path || target.path.hasPrefix(rootStd.path + "/") {
            return target
        }
        return nil
    }

    func fileURL(for track: AudioTrack) -> URL? {
        resolveSafeURL(relativePath: track.relativePath)
    }

    func listContents(relativeFolderPath: String) -> (folders: [LibraryFolder], tracks: [AudioTrack]) {
        ensureRootExists()
        guard let dirURL = resolveSafeURL(relativePath: relativeFolderPath) else {
            return ([], [])
        }
        let cleanFolder = normalizeRelativePath(relativeFolderPath)
        let keys: [URLResourceKey] = [.isDirectoryKey, .fileSizeKey, .contentModificationDateKey]
        guard let urls = try? fileManager.contentsOfDirectory(
            at: dirURL,
            includingPropertiesForKeys: keys,
            options: [.skipsHiddenFiles]
        ) else {
            return ([], [])
        }

        var folders: [LibraryFolder] = []
        var tracks: [AudioTrack] = []

        for url in urls {
            let name = url.lastPathComponent
            if name.hasPrefix(".") { continue }
            let values = try? url.resourceValues(forKeys: Set(keys))
            let isDir = values?.isDirectory ?? false
            let modDate = values?.contentModificationDate ?? Date.distantPast
            let relPath = cleanFolder.isEmpty ? name : "\(cleanFolder)/\(name)"

            if isDir {
                let counts = countItemsRecursively(in: url)
                folders.append(
                    LibraryFolder(
                        name: name,
                        relativePath: relPath,
                        trackCount: counts.tracks,
                        subfolderCount: counts.folders,
                        modifiedAt: modDate
                    )
                )
            } else if AudioFileFormat.isSupported(extension: url.pathExtension) {
                let fileSize = Int64(values?.fileSize ?? 0)
                let title = url.deletingPathExtension().lastPathComponent
                let cached = cachedDurations[relPath] ?? progressStore.progress(for: relPath)?.duration
                tracks.append(
                    AudioTrack(
                        title: title,
                        fileName: name,
                        relativePath: relPath,
                        folderPath: cleanFolder,
                        fileSize: fileSize,
                        duration: cached,
                        modifiedAt: modDate
                    )
                )
            }
        }

        folders.sort { $0.name.localizedStandardCompare($1.name) == .orderedAscending }
        tracks.sort { $0.fileName.localizedStandardCompare($1.fileName) == .orderedAscending }
        return (folders, tracks)
    }

    func track(at relativePath: String) -> AudioTrack? {
        let clean = normalizeRelativePath(relativePath)
        guard !clean.isEmpty, let url = resolveSafeURL(relativePath: clean) else { return nil }
        var isDir: ObjCBool = false
        guard fileManager.fileExists(atPath: url.path, isDirectory: &isDir), !isDir.boolValue else {
            return nil
        }
        guard AudioFileFormat.isSupported(extension: url.pathExtension) else { return nil }
        let values = try? url.resourceValues(forKeys: [.fileSizeKey, .contentModificationDateKey])
        let fileName = url.lastPathComponent
        let folderPath = (clean as NSString).deletingLastPathComponent
        let normalizedFolder = folderPath == "." ? "" : folderPath
        let cached = cachedDurations[clean] ?? progressStore.progress(for: clean)?.duration
        return AudioTrack(
            title: url.deletingPathExtension().lastPathComponent,
            fileName: fileName,
            relativePath: clean,
            folderPath: normalizedFolder,
            fileSize: Int64(values?.fileSize ?? 0),
            duration: cached,
            modifiedAt: values?.contentModificationDate ?? Date()
        )
    }

    func siblingTracks(for track: AudioTrack) -> [AudioTrack] {
        listContents(relativeFolderPath: track.folderPath).tracks
    }

    @discardableResult
    func createFolder(name: String, in parentRelativePath: String) throws -> String {
        ensureRootExists()
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard isValidFileName(trimmed) else {
            throw LibraryError.invalidName
        }
        guard let parentURL = resolveSafeURL(relativePath: parentRelativePath) else {
            throw LibraryError.invalidPath
        }
        let targetURL = parentURL.appendingPathComponent(trimmed, isDirectory: true)
        if fileManager.fileExists(atPath: targetURL.path) {
            throw LibraryError.itemAlreadyExists
        }
        try fileManager.createDirectory(at: targetURL, withIntermediateDirectories: true)
        let cleanParent = normalizeRelativePath(parentRelativePath)
        let rel = cleanParent.isEmpty ? trimmed : "\(cleanParent)/\(trimmed)"
        notifyChanged()
        return rel
    }

    func deleteItem(relativePath: String) throws {
        let clean = normalizeRelativePath(relativePath)
        guard !clean.isEmpty, let targetURL = resolveSafeURL(relativePath: clean) else {
            throw LibraryError.invalidPath
        }
        var isDir: ObjCBool = false
        guard fileManager.fileExists(atPath: targetURL.path, isDirectory: &isDir) else {
            throw LibraryError.itemNotFound
        }
        try fileManager.removeItem(at: targetURL)
        cachedDurations.removeValue(forKey: clean)
        if isDir.boolValue {
            let prefix = clean + "/"
            cachedDurations = cachedDurations.filter { !$0.key.hasPrefix(prefix) }
        }
        progressStore.handleDelete(relativePath: clean, isDirectory: isDir.boolValue)
        notifyChanged()
    }

    @discardableResult
    func renameItem(relativePath: String, newName: String) throws -> String {
        let clean = normalizeRelativePath(relativePath)
        guard !clean.isEmpty, let oldURL = resolveSafeURL(relativePath: clean) else {
            throw LibraryError.invalidPath
        }
        var isDir: ObjCBool = false
        guard fileManager.fileExists(atPath: oldURL.path, isDirectory: &isDir) else {
            throw LibraryError.itemNotFound
        }

        let trimmed = newName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard isValidFileName(trimmed) else {
            throw LibraryError.invalidName
        }

        let finalName: String
        if isDir.boolValue {
            finalName = trimmed
        } else {
            let ext = oldURL.pathExtension
            if ext.isEmpty || trimmed.lowercased().hasSuffix(".\(ext.lowercased())") {
                finalName = trimmed
            } else {
                finalName = "\(trimmed).\(ext)"
            }
        }

        let parentURL = oldURL.deletingLastPathComponent()
        let newURL = parentURL.appendingPathComponent(finalName, isDirectory: isDir.boolValue)
        if newURL.path != oldURL.path && fileManager.fileExists(atPath: newURL.path) {
            throw LibraryError.itemAlreadyExists
        }
        try fileManager.moveItem(at: oldURL, to: newURL)

        let parentRel = (clean as NSString).deletingLastPathComponent
        let cleanParent = parentRel == "." ? "" : parentRel
        let newRelativePath = cleanParent.isEmpty ? finalName : "\(cleanParent)/\(finalName)"

        if let dur = cachedDurations.removeValue(forKey: clean) {
            cachedDurations[newRelativePath] = dur
        }
        progressStore.handleRename(
            oldRelativePath: clean,
            newRelativePath: newRelativePath,
            isDirectory: isDir.boolValue
        )
        notifyChanged()
        return newRelativePath
    }

    func importURLs(_ urls: [URL], into folderRelativePath: String) async -> (importedCount: Int, errors: [String]) {
        ensureRootExists()
        guard let destFolderURL = resolveSafeURL(relativePath: folderRelativePath) else {
            return (0, ["目标文件夹无效。"])
        }

        var importedCount = 0
        var errors: [String] = []

        for sourceURL in urls {
            let didAccess = sourceURL.startAccessingSecurityScopedResource()
            defer {
                if didAccess {
                    sourceURL.stopAccessingSecurityScopedResource()
                }
            }

            var isDir: ObjCBool = false
            guard fileManager.fileExists(atPath: sourceURL.path, isDirectory: &isDir) else {
                errors.append("无法访问：\(sourceURL.lastPathComponent)")
                continue
            }

            if isDir.boolValue {
                let result = importDirectoryRecursively(sourceDir: sourceURL, intoParentURL: destFolderURL)
                importedCount += result.count
                errors.append(contentsOf: result.errors)
            } else {
                guard AudioFileFormat.isSupported(extension: sourceURL.pathExtension) else {
                    errors.append("跳过不支持的格式：\(sourceURL.lastPathComponent)")
                    continue
                }
                let uniqueDest = uniqueDestinationURL(in: destFolderURL, preferredFileName: sourceURL.lastPathComponent)
                do {
                    try copyCoordinatedFile(from: sourceURL, to: uniqueDest)
                    importedCount += 1
                } catch {
                    errors.append("\(sourceURL.lastPathComponent): \(error.localizedDescription)")
                }
            }
        }

        if importedCount > 0 {
            notifyChanged()
        }
        return (importedCount, errors)
    }

    func ensureDurationsLoaded(for tracks: [AudioTrack]) {
        for track in tracks {
            if cachedDurations[track.relativePath] != nil { continue }
            if loadingDurationPaths.contains(track.relativePath) { continue }
            guard let url = fileURL(for: track) else { continue }
            loadingDurationPaths.insert(track.relativePath)
            let relPath = track.relativePath
            Task.detached(priority: .utility) { [weak self] in
                let asset = AVURLAsset(url: url)
                let seconds: Double?
                do {
                    let cmDuration = try await asset.load(.duration)
                    let val = CMTimeGetSeconds(cmDuration)
                    seconds = (val.isFinite && val > 0) ? val : nil
                } catch {
                    seconds = nil
                }
                await MainActor.run { [weak self] in
                    guard let self else { return }
                    self.loadingDurationPaths.remove(relPath)
                    if let seconds {
                        self.cachedDurations[relPath] = seconds
                    }
                }
            }
        }
    }

    func uniqueDestinationURL(in directoryURL: URL, preferredFileName: String) -> URL {
        let baseURL = directoryURL.appendingPathComponent(preferredFileName)
        if !fileManager.fileExists(atPath: baseURL.path) {
            return baseURL
        }
        let stem = (preferredFileName as NSString).deletingPathExtension
        let ext = (preferredFileName as NSString).pathExtension
        var index = 1
        while true {
            let candidateName = ext.isEmpty ? "\(stem) (\(index))" : "\(stem) (\(index)).\(ext)"
            let candidateURL = directoryURL.appendingPathComponent(candidateName)
            if !fileManager.fileExists(atPath: candidateURL.path) {
                return candidateURL
            }
            index += 1
        }
    }

    private func importDirectoryRecursively(sourceDir: URL, intoParentURL destParentURL: URL) -> (count: Int, errors: [String]) {
        let folderName = sourceDir.lastPathComponent
        let destSubdir = uniqueDirectoryURL(in: destParentURL, preferredName: folderName)
        do {
            try fileManager.createDirectory(at: destSubdir, withIntermediateDirectories: true)
        } catch {
            return (0, ["创建文件夹 \(folderName) 失败：\(error.localizedDescription)"])
        }

        var count = 0
        var errors: [String] = []
        guard let enumerator = fileManager.enumerator(
            at: sourceDir,
            includingPropertiesForKeys: [.isDirectoryKey],
            options: [.skipsHiddenFiles]
        ) else {
            return (0, ["无法读取文件夹：\(folderName)"])
        }

        let basePath = sourceDir.standardizedFileURL.path
        for case let itemURL as URL in enumerator {
            let values = try? itemURL.resourceValues(forKeys: [.isDirectoryKey])
            let isDir = values?.isDirectory ?? false
            let itemStdPath = itemURL.standardizedFileURL.path
            guard itemStdPath.hasPrefix(basePath + "/") else { continue }
            let relativePart = String(itemStdPath.dropFirst(basePath.count + 1))

            if isDir {
                let targetDir = destSubdir.appendingPathComponent(relativePart, isDirectory: true)
                try? fileManager.createDirectory(at: targetDir, withIntermediateDirectories: true)
            } else if AudioFileFormat.isSupported(extension: itemURL.pathExtension) {
                let targetFile = destSubdir.appendingPathComponent(relativePart)
                let parent = targetFile.deletingLastPathComponent()
                try? fileManager.createDirectory(at: parent, withIntermediateDirectories: true)
                do {
                    try copyCoordinatedFile(from: itemURL, to: targetFile)
                    count += 1
                } catch {
                    errors.append("\(itemURL.lastPathComponent): \(error.localizedDescription)")
                }
            }
        }
        return (count, errors)
    }

    private func uniqueDirectoryURL(in parentURL: URL, preferredName: String) -> URL {
        let candidate = parentURL.appendingPathComponent(preferredName, isDirectory: true)
        if !fileManager.fileExists(atPath: candidate.path) {
            return candidate
        }
        var index = 1
        while true {
            let next = parentURL.appendingPathComponent("\(preferredName) (\(index))", isDirectory: true)
            if !fileManager.fileExists(atPath: next.path) {
                return next
            }
            index += 1
        }
    }

    private func copyCoordinatedFile(from sourceURL: URL, to destURL: URL) throws {
        var coordinationError: NSError?
        var copyError: Error?
        let coordinator = NSFileCoordinator()
        coordinator.coordinate(readingItemAt: sourceURL, options: [], error: &coordinationError) { readableURL in
            do {
                try fileManager.copyItem(at: readableURL, to: destURL)
            } catch {
                copyError = error
            }
        }
        if let coordinationError {
            throw coordinationError
        }
        if let copyError {
            throw copyError
        }
    }

    private func countItemsRecursively(in dirURL: URL) -> (tracks: Int, folders: Int) {
        guard let urls = try? fileManager.contentsOfDirectory(
            at: dirURL,
            includingPropertiesForKeys: [.isDirectoryKey],
            options: [.skipsHiddenFiles]
        ) else {
            return (0, 0)
        }
        var trackCount = 0
        var folderCount = 0
        for url in urls {
            let isDir = (try? url.resourceValues(forKeys: [.isDirectoryKey]).isDirectory) ?? false
            if isDir {
                folderCount += 1
                let sub = countItemsRecursively(in: url)
                trackCount += sub.tracks
            } else if AudioFileFormat.isSupported(extension: url.pathExtension) {
                trackCount += 1
            }
        }
        return (trackCount, folderCount)
    }

    private func isValidFileName(_ name: String) -> Bool {
        guard !name.isEmpty else { return false }
        if name == "." || name == ".." { return false }
        if name.contains("/") || name.contains("\\") || name.contains(":") { return false }
        return true
    }
}
