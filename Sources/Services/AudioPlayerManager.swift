import Foundation
import AVFoundation
import MediaPlayer
import Combine

@MainActor
final class AudioPlayerManager: ObservableObject {
    @Published private(set) var currentTrack: AudioTrack?
    @Published private(set) var queue: [AudioTrack] = []
    @Published private(set) var currentIndex: Int = 0
    @Published private(set) var isPlaying: Bool = false
    @Published private(set) var currentTime: Double = 0
    @Published private(set) var duration: Double = 0
    @Published private(set) var playbackRate: Float = 1.0
    @Published private(set) var sleepTimerMode: SleepTimerMode = .off
    @Published private(set) var sleepRemainingSeconds: Int = 0
    @Published var statusBanner: String?

    private let progressStore: ProgressStore
    private let libraryManager: LibraryManager
    private let player = AVPlayer()

    private var timeObserverToken: Any?
    private var endObserver: NSObjectProtocol?
    private var interruptionObserver: NSObjectProtocol?
    private var routeChangeObserver: NSObjectProtocol?
    private var sleepCountdownTimer: Timer?
    private var isSeeking: Bool = false
    private var isAudioSessionConfigured: Bool = false

    init(progressStore: ProgressStore, libraryManager: LibraryManager) {
        self.progressStore = progressStore
        self.libraryManager = libraryManager
        self.playbackRate = progressStore.state.playbackRate
        self.player.automaticallyWaitsToMinimizeStalling = false
        self.player.defaultRate = self.playbackRate

        setupTimeObserver()
        setupRemoteCommands()
        setupAudioNotifications()
    }

    deinit {
        if let token = timeObserverToken {
            player.removeTimeObserver(token)
        }
        if let endObserver {
            NotificationCenter.default.removeObserver(endObserver)
        }
        if let interruptionObserver {
            NotificationCenter.default.removeObserver(interruptionObserver)
        }
        if let routeChangeObserver {
            NotificationCenter.default.removeObserver(routeChangeObserver)
        }
        sleepCountdownTimer?.invalidate()
    }

    var canPlayPrevious: Bool {
        currentIndex > 0 && !queue.isEmpty
    }

    var canPlayNext: Bool {
        !queue.isEmpty && currentIndex + 1 < queue.count
    }

    func playTrack(_ track: AudioTrack, in folderTracks: [AudioTrack]) {
        statusBanner = nil
        prepareQueueAndLoad(track: track, in: folderTracks, shouldAutoPlay: true)
    }

    func loadTrackWithoutPlaying(_ track: AudioTrack, in folderTracks: [AudioTrack]) {
        prepareQueueAndLoad(track: track, in: folderTracks, shouldAutoPlay: false)
    }

    func restoreLastPlayedIfAvailable() {
        guard currentTrack == nil else { return }
        guard let lastPath = progressStore.lastPlayedPath(),
              let track = libraryManager.track(at: lastPath) else {
            return
        }
        let siblings = libraryManager.siblingTracks(for: track)
        prepareQueueAndLoad(track: track, in: siblings, shouldAutoPlay: false)
    }

    func resumeLastPlayed() {
        if let currentTrack {
            let siblings = libraryManager.siblingTracks(for: currentTrack)
            playTrack(currentTrack, in: siblings)
            return
        }
        guard let lastPath = progressStore.lastPlayedPath(),
              let track = libraryManager.track(at: lastPath) else {
            return
        }
        let siblings = libraryManager.siblingTracks(for: track)
        playTrack(track, in: siblings)
    }

    func togglePlayPause() {
        guard currentTrack != nil else {
            resumeLastPlayed()
            return
        }
        if isPlaying {
            pause()
        } else {
            play()
        }
    }

    func play() {
        guard let track = currentTrack else { return }
        configureAudioSessionIfNeeded()
        statusBanner = nil
        player.volume = 1.0
        if duration > 0 && currentTime >= max(0, duration - 0.5) {
            seek(to: 0)
        }
        player.defaultRate = playbackRate
        player.playImmediately(atRate: playbackRate)
        isPlaying = true
        progressStore.setLastPlayed(relativePath: track.relativePath, folderPath: track.folderPath)
        updateNowPlayingInfo()
    }

    func pause() {
        player.pause()
        isPlaying = false
        saveProgressNow(immediate: true)
        updateNowPlayingInfo()
    }

    func seek(to seconds: Double) {
        let upper = duration > 0 ? duration : seconds
        let clamped = min(max(0, seconds), upper)
        isSeeking = true
        let cmTime = CMTime(seconds: clamped, preferredTimescale: 600)
        player.seek(to: cmTime, toleranceBefore: .zero, toleranceAfter: .zero) { [weak self] _ in
            Task { @MainActor [weak self] in
                guard let self else { return }
                self.isSeeking = false
                self.currentTime = clamped
                self.saveProgressNow(immediate: true)
                self.updateNowPlayingInfo()
            }
        }
    }

    func skipForward(_ delta: Double = 30) {
        seek(to: currentTime + delta)
    }

    func skipBackward(_ delta: Double = 15) {
        seek(to: currentTime - delta)
    }

    func playNext() {
        guard canPlayNext else { return }
        let nextTrack = queue[currentIndex + 1]
        statusBanner = nil
        prepareQueueAndLoad(track: nextTrack, in: queue, shouldAutoPlay: true)
    }

    func playPrevious() {
        if currentTime > 5 {
            seek(to: 0)
            return
        }
        guard canPlayPrevious else {
            seek(to: 0)
            return
        }
        let prevTrack = queue[currentIndex - 1]
        statusBanner = nil
        prepareQueueAndLoad(track: prevTrack, in: queue, shouldAutoPlay: true)
    }

    func setPlaybackRate(_ rate: Float) {
        let clamped = min(max(rate, 0.5), 3.0)
        playbackRate = clamped
        progressStore.setPlaybackRate(clamped)
        player.defaultRate = clamped
        if isPlaying {
            player.rate = clamped
        }
        updateNowPlayingInfo()
    }

    func setSleepEpisodes(_ count: Int) {
        let clamped = min(max(count, 1), 99)
        stopMinuteCountdownTimer()
        player.volume = 1.0
        sleepTimerMode = .afterEpisodes(remaining: clamped)
        sleepRemainingSeconds = 0
        progressStore.setDefaultSleepEpisodes(clamped)
        statusBanner = nil
    }

    func adjustSleepEpisodes(by delta: Int) {
        switch sleepTimerMode {
        case .afterEpisodes(let remaining):
            setSleepEpisodes(remaining + delta)
        default:
            setSleepEpisodes(progressStore.state.defaultSleepEpisodes + delta)
        }
    }

    func setSleepMinutes(_ minutes: Int) {
        let clampedMinutes = min(max(minutes, 1), 480)
        let endDate = Date().addingTimeInterval(TimeInterval(clampedMinutes * 60))
        player.volume = 1.0
        sleepTimerMode = .afterMinutes(endDate: endDate)
        sleepRemainingSeconds = clampedMinutes * 60
        statusBanner = nil
        startMinuteCountdownTimer()
    }

    func cancelSleepTimer() {
        stopMinuteCountdownTimer()
        player.volume = 1.0
        sleepTimerMode = .off
        sleepRemainingSeconds = 0
    }

    func refreshQueueAfterLibraryChange() {
        guard let current = currentTrack else { return }
        if let refreshedCurrent = libraryManager.track(at: current.relativePath) {
            let siblings = libraryManager.siblingTracks(for: refreshedCurrent)
            queue = siblings.isEmpty ? [refreshedCurrent] : siblings
            if let idx = queue.firstIndex(where: { $0.relativePath == refreshedCurrent.relativePath }) {
                currentIndex = idx
                currentTrack = queue[idx]
            }
        } else {
            pause()
            player.replaceCurrentItem(with: nil)
            currentTrack = nil
            queue = []
            currentIndex = 0
            currentTime = 0
            duration = 0
            MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
        }
    }

    func saveProgressNow(immediate: Bool = true) {
        guard let track = currentTrack else { return }
        let completed = duration > 0 && currentTime >= max(0, duration - 2)
        progressStore.updateProgress(
            relativePath: track.relativePath,
            folderPath: track.folderPath,
            position: currentTime,
            duration: duration,
            isCompleted: completed,
            immediate: immediate
        )
    }

    // MARK: - Private Playback Setup

    private func prepareQueueAndLoad(track: AudioTrack, in folderTracks: [AudioTrack], shouldAutoPlay: Bool) {
        saveProgressNow(immediate: true)
        guard let fileURL = libraryManager.fileURL(for: track) else { return }

        let effectiveQueue = folderTracks.isEmpty ? [track] : folderTracks
        queue = effectiveQueue
        if let foundIndex = effectiveQueue.firstIndex(where: { $0.relativePath == track.relativePath }) {
            currentIndex = foundIndex
        } else {
            queue = [track]
            currentIndex = 0
        }
        currentTrack = track

        if let endObserver {
            NotificationCenter.default.removeObserver(endObserver)
            self.endObserver = nil
        }

        let item = AVPlayerItem(url: fileURL)
        player.replaceCurrentItem(with: item)

        endObserver = NotificationCenter.default.addObserver(
            forName: .AVPlayerItemDidPlayToEndTime,
            object: item,
            queue: .main
        ) { [weak self] _ in
            Task { @MainActor [weak self] in
                self?.handleTrackDidFinish()
            }
        }

        let saved = progressStore.progress(for: track.relativePath)
        let knownDuration = saved?.duration ?? track.duration ?? 0
        duration = knownDuration

        var resumePosition: Double = 0
        if let saved, !saved.isCompleted {
            if saved.duration <= 0 || saved.position < max(0, saved.duration - 3) {
                resumePosition = saved.position
            }
        }
        currentTime = resumePosition

        if resumePosition > 0.5 {
            let cmTime = CMTime(seconds: resumePosition, preferredTimescale: 600)
            player.seek(to: cmTime, toleranceBefore: .zero, toleranceAfter: .zero)
        }

        Task { [weak self] in
            await self?.loadAssetDuration(for: item, track: track)
        }

        if shouldAutoPlay {
            play()
        } else {
            player.pause()
            isPlaying = false
            updateNowPlayingInfo()
        }
    }

    private func loadAssetDuration(for item: AVPlayerItem, track: AudioTrack) async {
        do {
            let cmDuration = try await item.asset.load(.duration)
            let secs = CMTimeGetSeconds(cmDuration)
            guard secs.isFinite, secs > 0 else { return }
            guard currentTrack?.relativePath == track.relativePath else { return }
            duration = secs
            updateNowPlayingInfo()
        } catch {
            // Keep existing estimated duration if asset duration fails
        }
    }

    private func handleTrackDidFinish() {
        guard let finishedTrack = currentTrack else { return }
        let finalDuration = duration > 0 ? duration : currentTime
        progressStore.markCompleted(
            relativePath: finishedTrack.relativePath,
            folderPath: finishedTrack.folderPath,
            duration: finalDuration
        )

        switch sleepTimerMode {
        case .afterEpisodes(let remaining):
            if remaining <= 1 {
                sleepTimerMode = .off
                sleepRemainingSeconds = 0
                if canPlayNext {
                    let nextTrack = queue[currentIndex + 1]
                    progressStore.updateProgress(
                        relativePath: nextTrack.relativePath,
                        folderPath: nextTrack.folderPath,
                        position: 0,
                        duration: nextTrack.duration ?? 0,
                        isCompleted: false,
                        immediate: true
                    )
                    prepareQueueAndLoad(track: nextTrack, in: queue, shouldAutoPlay: false)
                } else {
                    isPlaying = false
                    currentTime = finalDuration
                    updateNowPlayingInfo()
                }
                statusBanner = "已完成定时播放，已自动停止"
                return
            } else {
                let nextRemaining = remaining - 1
                sleepTimerMode = .afterEpisodes(remaining: nextRemaining)
                if canPlayNext {
                    let nextTrack = queue[currentIndex + 1]
                    prepareQueueAndLoad(track: nextTrack, in: queue, shouldAutoPlay: true)
                } else {
                    sleepTimerMode = .off
                    isPlaying = false
                    currentTime = finalDuration
                    statusBanner = "已播完最后一集，已自动停止"
                    updateNowPlayingInfo()
                }
                return
            }

        case .off, .afterMinutes:
            if canPlayNext {
                let nextTrack = queue[currentIndex + 1]
                prepareQueueAndLoad(track: nextTrack, in: queue, shouldAutoPlay: true)
            } else {
                isPlaying = false
                currentTime = finalDuration
                if case .afterMinutes = sleepTimerMode {
                    cancelSleepTimer()
                }
                updateNowPlayingInfo()
            }
        }
    }

    private func setupTimeObserver() {
        let interval = CMTime(seconds: 0.5, preferredTimescale: 600)
        timeObserverToken = player.addPeriodicTimeObserver(forInterval: interval, queue: .main) { [weak self] time in
            Task { @MainActor [weak self] in
                self?.handlePeriodicTime(time)
            }
        }
    }

    private func handlePeriodicTime(_ time: CMTime) {
        guard !isSeeking, let track = currentTrack else { return }
        let seconds = CMTimeGetSeconds(time)
        if seconds.isFinite && seconds >= 0 {
            currentTime = seconds
        }
        if let item = player.currentItem {
            let itemDur = CMTimeGetSeconds(item.duration)
            if itemDur.isFinite && itemDur > 0 && abs(itemDur - duration) > 0.5 {
                duration = itemDur
            }
        }
        if isPlaying {
            progressStore.updateProgress(
                relativePath: track.relativePath,
                folderPath: track.folderPath,
                position: currentTime,
                duration: duration,
                isCompleted: false,
                immediate: false
            )
        }
    }

    private func startMinuteCountdownTimer() {
        stopMinuteCountdownTimer()
        sleepCountdownTimer = Timer.scheduledTimer(withTimeInterval: 0.5, repeats: true) { [weak self] _ in
            Task { @MainActor [weak self] in
                self?.tickMinuteSleepTimer()
            }
        }
    }

    private func stopMinuteCountdownTimer() {
        sleepCountdownTimer?.invalidate()
        sleepCountdownTimer = nil
    }

    private func tickMinuteSleepTimer() {
        guard case .afterMinutes(let endDate) = sleepTimerMode else {
            stopMinuteCountdownTimer()
            return
        }
        let remaining = endDate.timeIntervalSinceNow
        if remaining <= 0 {
            stopMinuteCountdownTimer()
            sleepTimerMode = .off
            sleepRemainingSeconds = 0
            pause()
            player.volume = 1.0
            statusBanner = "睡眠定时结束，已自动停止"
            return
        }
        sleepRemainingSeconds = Int(ceil(remaining))
        if remaining <= 2.0 && isPlaying {
            let factor = Float(max(0.05, remaining / 2.0))
            player.volume = factor
        } else {
            player.volume = 1.0
        }
    }

    private func configureAudioSessionIfNeeded() {
        guard !isAudioSessionConfigured else { return }
        do {
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.playback, mode: .spokenAudio, options: [])
            try session.setActive(true)
            isAudioSessionConfigured = true
        } catch {
            // Best effort; allow playback attempt even if session throws transiently
        }
    }

    private func setupAudioNotifications() {
        interruptionObserver = NotificationCenter.default.addObserver(
            forName: AVAudioSession.interruptionNotification,
            object: nil,
            queue: .main
        ) { [weak self] notification in
            let userInfo = notification.userInfo
            let typeRaw = userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt
            let optionsRaw = userInfo?[AVAudioSessionInterruptionOptionKey] as? UInt
            Task { @MainActor [weak self] in
                guard let self, let typeRaw,
                      let type = AVAudioSession.InterruptionType(rawValue: typeRaw) else { return }
                switch type {
                case .began:
                    if self.isPlaying {
                        self.pause()
                    }
                case .ended:
                    if let optionsRaw {
                        let options = AVAudioSession.InterruptionOptions(rawValue: optionsRaw)
                        if options.contains(.shouldResume) && self.currentTrack != nil {
                            self.play()
                        }
                    }
                @unknown default:
                    break
                }
            }
        }

        routeChangeObserver = NotificationCenter.default.addObserver(
            forName: AVAudioSession.routeChangeNotification,
            object: nil,
            queue: .main
        ) { [weak self] notification in
            let reasonRaw = notification.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt
            Task { @MainActor [weak self] in
                guard let self, let reasonRaw,
                      let reason = AVAudioSession.RouteChangeReason(rawValue: reasonRaw) else { return }
                if reason == .oldDeviceUnavailable && self.isPlaying {
                    self.pause()
                }
            }
        }
    }

    private func setupRemoteCommands() {
        let center = MPRemoteCommandCenter.shared()

        center.playCommand.isEnabled = true
        center.playCommand.addTarget { [weak self] _ in
            Task { @MainActor [weak self] in
                self?.play()
            }
            return .success
        }

        center.pauseCommand.isEnabled = true
        center.pauseCommand.addTarget { [weak self] _ in
            Task { @MainActor [weak self] in
                self?.pause()
            }
            return .success
        }

        center.togglePlayPauseCommand.isEnabled = true
        center.togglePlayPauseCommand.addTarget { [weak self] _ in
            Task { @MainActor [weak self] in
                self?.togglePlayPause()
            }
            return .success
        }

        center.nextTrackCommand.isEnabled = true
        center.nextTrackCommand.addTarget { [weak self] _ in
            Task { @MainActor [weak self] in
                self?.playNext()
            }
            return .success
        }

        center.previousTrackCommand.isEnabled = true
        center.previousTrackCommand.addTarget { [weak self] _ in
            Task { @MainActor [weak self] in
                self?.playPrevious()
            }
            return .success
        }

        center.skipBackwardCommand.isEnabled = true
        center.skipBackwardCommand.preferredIntervals = [15]
        center.skipBackwardCommand.addTarget { [weak self] _ in
            Task { @MainActor [weak self] in
                self?.skipBackward(15)
            }
            return .success
        }

        center.skipForwardCommand.isEnabled = true
        center.skipForwardCommand.preferredIntervals = [30]
        center.skipForwardCommand.addTarget { [weak self] _ in
            Task { @MainActor [weak self] in
                self?.skipForward(30)
            }
            return .success
        }

        center.changePlaybackPositionCommand.isEnabled = true
        center.changePlaybackPositionCommand.addTarget { [weak self] event in
            guard let positionEvent = event as? MPChangePlaybackPositionCommandEvent else {
                return .commandFailed
            }
            let targetTime = positionEvent.positionTime
            Task { @MainActor [weak self] in
                self?.seek(to: targetTime)
            }
            return .success
        }
    }

    private func updateNowPlayingInfo() {
        guard let track = currentTrack else {
            MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
            return
        }
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: track.title,
            MPMediaItemPropertyAlbumTitle: track.displayFolderName,
            MPNowPlayingInfoPropertyElapsedPlaybackTime: currentTime,
            MPNowPlayingInfoPropertyPlaybackRate: isPlaying ? Double(playbackRate) : 0.0,
            MPNowPlayingInfoPropertyDefaultPlaybackRate: Double(playbackRate)
        ]
        if duration > 0 {
            info[MPMediaItemPropertyPlaybackDuration] = duration
        }
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
    }
}
