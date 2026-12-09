import Foundation
import Combine

@MainActor
final class ProgressStore: ObservableObject {
    struct PersistedState: Codable {
        var tracks: [String: TrackProgress] = [:]
        var lastTrackPerFolder: [String: String] = [:]
        var lastPlayedRelativePath: String?
        var playbackRate: Float = 1.0
        var defaultSleepEpisodes: Int = 2
    }

    @Published private(set) var state = PersistedState()

    private let fileURL: URL
    private var lastDiskWriteTime: Date = .distantPast
    private let minWriteInterval: TimeInterval = 4.0

    init(fileManager: FileManager = .default) {
        let docsURL = fileManager.urls(for: .documentDirectory, in: .userDomainMask).first
            ?? URL(fileURLWithPath: NSTemporaryDirectory(), isDirectory: true)
        self.fileURL = docsURL.appendingPathComponent("progress.json")
        load()
    }

    func progress(for relativePath: String) -> TrackProgress? {
        state.tracks[relativePath]
    }

    func updateProgress(
        relativePath: String,
        folderPath: String,
        position: Double,
        duration: Double,
        isCompleted: Bool,
        immediate: Bool = false
    ) {
        let sanitizedPosition = max(0, position.isFinite ? position : 0)
        let sanitizedDuration = max(0, duration.isFinite ? duration : 0)

        var existing = state.tracks[relativePath] ?? TrackProgress(
            position: 0,
            duration: sanitizedDuration,
            isCompleted: false,
            updatedAt: Date()
        )
        existing.position = sanitizedPosition
        if sanitizedDuration > 0 {
            existing.duration = sanitizedDuration
        }
        if isCompleted {
            existing.isCompleted = true
        } else if sanitizedDuration > 0 && sanitizedPosition < max(0, sanitizedDuration - 5) {
            existing.isCompleted = false
        }
        existing.updatedAt = Date()

        state.tracks[relativePath] = existing
        state.lastTrackPerFolder[folderPath] = relativePath
        state.lastPlayedRelativePath = relativePath

        save(force: immediate)
    }

    func markCompleted(relativePath: String, folderPath: String, duration: Double) {
        let validDuration = max(0, duration.isFinite ? duration : 0)
        state.tracks[relativePath] = TrackProgress(
            position: validDuration,
            duration: validDuration,
            isCompleted: true,
            updatedAt: Date()
        )
        state.lastTrackPerFolder[folderPath] = relativePath
        state.lastPlayedRelativePath = relativePath
        save(force: true)
    }

    func setLastPlayed(relativePath: String, folderPath: String) {
        state.lastTrackPerFolder[folderPath] = relativePath
        state.lastPlayedRelativePath = relativePath
        save(force: true)
    }

    func toggleCompleted(relativePath: String, duration: Double?) {
        let current = state.tracks[relativePath]
        let newCompleted = !(current?.isCompleted ?? false)
        let validDuration = max(0, (duration ?? current?.duration ?? 0))
        state.tracks[relativePath] = TrackProgress(
            position: newCompleted ? validDuration : 0,
            duration: validDuration,
            isCompleted: newCompleted,
            updatedAt: Date()
        )
        save(force: true)
    }

    func lastTrackPath(in folderPath: String) -> String? {
        state.lastTrackPerFolder[folderPath]
    }

    func lastPlayedPath() -> String? {
        state.lastPlayedRelativePath
    }

    func setPlaybackRate(_ rate: Float) {
        let clamped = min(max(rate, 0.5), 3.0)
        state.playbackRate = clamped
        save(force: true)
    }

    func setDefaultSleepEpisodes(_ count: Int) {
        state.defaultSleepEpisodes = min(max(count, 1), 99)
        save(force: true)
    }

    func handleRename(oldRelativePath: String, newRelativePath: String, isDirectory: Bool) {
        if isDirectory {
            let oldPrefix = oldRelativePath + "/"
            let newPrefix = newRelativePath + "/"

            var updatedTracks: [String: TrackProgress] = [:]
            for (key, value) in state.tracks {
                if key.hasPrefix(oldPrefix) {
                    let suffix = String(key.dropFirst(oldPrefix.count))
                    updatedTracks[newPrefix + suffix] = value
                } else {
                    updatedTracks[key] = value
                }
            }
            state.tracks = updatedTracks

            var updatedFolderMap: [String: String] = [:]
            for (folderKey, trackVal) in state.lastTrackPerFolder {
                let newFolderKey: String
                if folderKey == oldRelativePath {
                    newFolderKey = newRelativePath
                } else if folderKey.hasPrefix(oldPrefix) {
                    newFolderKey = newPrefix + String(folderKey.dropFirst(oldPrefix.count))
                } else {
                    newFolderKey = folderKey
                }

                let newTrackVal: String
                if trackVal.hasPrefix(oldPrefix) {
                    newTrackVal = newPrefix + String(trackVal.dropFirst(oldPrefix.count))
                } else {
                    newTrackVal = trackVal
                }
                updatedFolderMap[newFolderKey] = newTrackVal
            }
            state.lastTrackPerFolder = updatedFolderMap

            if let last = state.lastPlayedRelativePath, last.hasPrefix(oldPrefix) {
                state.lastPlayedRelativePath = newPrefix + String(last.dropFirst(oldPrefix.count))
            }
        } else {
            if let existing = state.tracks.removeValue(forKey: oldRelativePath) {
                state.tracks[newRelativePath] = existing
            }
            for (folderKey, trackVal) in state.lastTrackPerFolder where trackVal == oldRelativePath {
                state.lastTrackPerFolder[folderKey] = newRelativePath
            }
            if state.lastPlayedRelativePath == oldRelativePath {
                state.lastPlayedRelativePath = newRelativePath
            }
        }
        save(force: true)
    }

    func handleDelete(relativePath: String, isDirectory: Bool) {
        if isDirectory {
            let prefix = relativePath + "/"
            state.tracks = state.tracks.filter { !$0.key.hasPrefix(prefix) }
            state.lastTrackPerFolder = state.lastTrackPerFolder.filter { key, val in
                key != relativePath && !key.hasPrefix(prefix) && !val.hasPrefix(prefix)
            }
            if let last = state.lastPlayedRelativePath, last.hasPrefix(prefix) {
                state.lastPlayedRelativePath = nil
            }
        } else {
            state.tracks.removeValue(forKey: relativePath)
            state.lastTrackPerFolder = state.lastTrackPerFolder.filter { $0.value != relativePath }
            if state.lastPlayedRelativePath == relativePath {
                state.lastPlayedRelativePath = nil
            }
        }
        save(force: true)
    }

    func flush() {
        save(force: true)
    }

    private func load() {
        guard FileManager.default.fileExists(atPath: fileURL.path) else { return }
        do {
            let data = try Data(contentsOf: fileURL)
            let decoded = try JSONDecoder().decode(PersistedState.self, from: data)
            state = decoded
        } catch {
            // Keep default state if file is unreadable or corrupted
        }
    }

    private func save(force: Bool) {
        let now = Date()
        if !force && now.timeIntervalSince(lastDiskWriteTime) < minWriteInterval {
            return
        }
        lastDiskWriteTime = now
        do {
            let encoder = JSONEncoder()
            encoder.outputFormatting = [.prettyPrinted]
            let data = try encoder.encode(state)
            try data.write(to: fileURL, options: [.atomic])
        } catch {
            // Ignore transient write errors
        }
    }
}
