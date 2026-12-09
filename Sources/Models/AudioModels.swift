import Foundation
import UniformTypeIdentifiers

enum AudioFileFormat: String, CaseIterable {
    case mp3
    case m4a
    case m4b
    case wav
    case flac
    case aac
    case caf
    case aiff
    case aif

    static func isSupported(extension ext: String) -> Bool {
        let lower = ext.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        return Self(rawValue: lower) != nil
    }

    static var supportedContentTypes: [UTType] {
        var types: [UTType] = [.audio, .mp3, .mpeg4Audio, .wav, .aiff]
        if let m4b = UTType(filenameExtension: "m4b") {
            types.append(m4b)
        }
        if let flac = UTType(filenameExtension: "flac") {
            types.append(flac)
        }
        return types
    }
}

struct LibraryFolder: Identifiable, Hashable {
    var id: String { relativePath }
    let name: String
    let relativePath: String
    let trackCount: Int
    let subfolderCount: Int
    let modifiedAt: Date
}

struct AudioTrack: Identifiable, Hashable {
    var id: String { relativePath }
    let title: String
    let fileName: String
    let relativePath: String
    let folderPath: String
    let fileSize: Int64
    var duration: Double?
    let modifiedAt: Date

    var displayFolderName: String {
        if folderPath.isEmpty {
            return "根目录"
        }
        return (folderPath as NSString).lastPathComponent
    }
}

struct TrackProgress: Codable, Equatable {
    var position: Double
    var duration: Double
    var isCompleted: Bool
    var updatedAt: Date

    var ratio: Double {
        guard duration > 0 else { return 0 }
        return min(max(position / duration, 0), 1)
    }
}

enum SleepTimerMode: Equatable {
    case off
    case afterEpisodes(remaining: Int)
    case afterMinutes(endDate: Date)

    var isActive: Bool {
        if case .off = self {
            return false
        }
        return true
    }
}

struct TransferLogEntry: Identifiable, Equatable {
    let id: UUID
    let timestamp: Date
    let message: String
    let isError: Bool

    init(id: UUID = UUID(), timestamp: Date = Date(), message: String, isError: Bool = false) {
        self.id = id
        self.timestamp = timestamp
        self.message = message
        self.isError = isError
    }
}

func formatDuration(_ seconds: Double) -> String {
    guard seconds.isFinite, seconds >= 0 else {
        return "00:00"
    }
    let totalSeconds = Int(seconds.rounded(.down))
    let hours = totalSeconds / 3600
    let minutes = (totalSeconds % 3600) / 60
    let secs = totalSeconds % 60
    if hours > 0 {
        return String(format: "%d:%02d:%02d", hours, minutes, secs)
    }
    return String(format: "%02d:%02d", minutes, secs)
}

func formatCountdown(_ seconds: Int) -> String {
    let clamped = max(0, seconds)
    let hours = clamped / 3600
    let minutes = (clamped % 3600) / 60
    let secs = clamped % 60
    if hours > 0 {
        return String(format: "%d:%02d:%02d", hours, minutes, secs)
    }
    return String(format: "%02d:%02d", minutes, secs)
}

func formatBytes(_ bytes: Int64) -> String {
    let formatter = ByteCountFormatter()
    formatter.allowedUnits = [.useKB, .useMB, .useGB]
    formatter.countStyle = .file
    return formatter.string(fromByteCount: bytes)
}
