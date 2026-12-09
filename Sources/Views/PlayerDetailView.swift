import SwiftUI

struct PlayerDetailView: View {
    let isEmbeddedPane: Bool

    @Environment(\.dismiss) private var dismiss
    @EnvironmentObject private var progressStore: ProgressStore
    @EnvironmentObject private var playerManager: AudioPlayerManager

    @State private var isDraggingSlider = false
    @State private var dragValue: Double = 0
    @State private var showSleepSheet = false
    @State private var showSpeedSheet = false
    @State private var showQueueSheet = false

    private var displayedTime: Double {
        isDraggingSlider ? dragValue : playerManager.currentTime
    }

    var body: some View {
        Group {
            if let track = playerManager.currentTrack {
                playerContent(track: track)
            } else {
                emptyPlayerView
            }
        }
        .sheet(isPresented: $showSleepSheet) {
            SleepTimerSheet()
        }
        .sheet(isPresented: $showSpeedSheet) {
            PlaybackSpeedSheet()
        }
        .sheet(isPresented: $showQueueSheet) {
            QueueSheet()
        }
    }

    private var emptyPlayerView: some View {
        VStack(spacing: 16) {
            Image(systemName: "moon.stars.fill")
                .font(.system(size: 56))
                .foregroundStyle(Color.accentColor.opacity(0.8))
            Text("静听播放器")
                .font(.title2.bold())
            Text("请从左侧选择音频开始播放，或右上角用 Wi-Fi 无线传书导入文件。")
                .font(.subheadline)
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 36)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private func playerContent(track: AudioTrack) -> some View {
        VStack(spacing: 20) {
            if !isEmbeddedPane {
                HStack {
                    Button {
                        dismiss()
                    } label: {
                        Image(systemName: "chevron.down.circle.fill")
                            .font(.title2)
                            .foregroundStyle(.secondary)
                    }
                    Spacer()
                    Text(track.displayFolderName)
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                    Spacer()
                    Color.clear.frame(width: 28, height: 28)
                }
                .padding(.top, 8)
            }

            if let banner = playerManager.statusBanner {
                HStack(spacing: 8) {
                    Image(systemName: "moon.zzz.fill")
                    Text(banner)
                        .font(.footnote.weight(.medium))
                    Spacer()
                    Button {
                        playerManager.statusBanner = nil
                    } label: {
                        Image(systemName: "xmark")
                            .font(.caption)
                    }
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 10)
                .background(Color.accentColor.opacity(0.15))
                .foregroundStyle(Color.accentColor)
                .clipShape(RoundedRectangle(cornerRadius: 12))
            }

            Spacer(minLength: 4)

            // Artwork Card
            ZStack {
                RoundedRectangle(cornerRadius: 28, style: .continuous)
                    .fill(
                        LinearGradient(
                            colors: [
                                Color(red: 0.13, green: 0.17, blue: 0.36),
                                Color(red: 0.24, green: 0.30, blue: 0.58)
                            ],
                            startPoint: .topLeading,
                            endPoint: .bottomTrailing
                        )
                    )
                    .shadow(color: .black.opacity(0.18), radius: 18, y: 10)

                VStack(spacing: 14) {
                    Image(systemName: playerManager.isPlaying ? "waveform.circle.fill" : "headphones")
                        .font(.system(size: 72))
                        .foregroundStyle(.white.opacity(0.92))

                    if case .afterEpisodes(let remaining) = playerManager.sleepTimerMode {
                        Label("播完剩余 \(remaining) 集后停止", systemImage: "moon.fill")
                            .font(.caption.weight(.semibold))
                            .padding(.horizontal, 12)
                            .padding(.vertical, 6)
                            .background(.white.opacity(0.18))
                            .foregroundStyle(.white)
                            .clipShape(Capsule())
                    } else if case .afterMinutes = playerManager.sleepTimerMode {
                        Label("定时停止：\(formatCountdown(playerManager.sleepRemainingSeconds))", systemImage: "timer")
                            .font(.caption.weight(.semibold))
                            .padding(.horizontal, 12)
                            .padding(.vertical, 6)
                            .background(.white.opacity(0.18))
                            .foregroundStyle(.white)
                            .clipShape(Capsule())
                    }
                }
            }
            .frame(maxWidth: 300, maxHeight: 300)
            .aspectRatio(1, contentMode: .fit)

            // Title & Folder
            VStack(spacing: 6) {
                Text(track.title)
                    .font(.title3.bold())
                    .multilineTextAlignment(.center)
                    .lineLimit(2)
                Text("\(track.displayFolderName) · 第 \(playerManager.currentIndex + 1) / \(max(1, playerManager.queue.count)) 集")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
            .padding(.horizontal, 12)

            // Progress Slider
            VStack(spacing: 6) {
                let total = max(playerManager.duration, 1)
                Slider(
                    value: Binding(
                        get: { min(displayedTime, total) },
                        set: { newVal in
                            isDraggingSlider = true
                            dragValue = newVal
                        }
                    ),
                    in: 0...total,
                    onEditingChanged: { editing in
                        if !editing {
                            playerManager.seek(to: dragValue)
                            isDraggingSlider = false
                        }
                    }
                )
                .tint(Color.accentColor)

                HStack {
                    Text(formatDuration(displayedTime))
                    Spacer()
                    let remaining = max(0, playerManager.duration - displayedTime)
                    Text("-\(formatDuration(remaining))")
                }
                .font(.caption.monospacedDigit())
                .foregroundStyle(.secondary)
            }
            .padding(.horizontal, 6)

            // Playback Controls
            HStack(spacing: 24) {
                Button {
                    playerManager.playPrevious()
                } label: {
                    Image(systemName: "backward.end.fill")
                        .font(.title2)
                }
                .disabled(!playerManager.canPlayPrevious && playerManager.currentTime <= 5)

                Button {
                    playerManager.skipBackward(15)
                } label: {
                    Image(systemName: "gobackward.15")
                        .font(.title2)
                }

                Button {
                    playerManager.togglePlayPause()
                } label: {
                    Image(systemName: playerManager.isPlaying ? "pause.circle.fill" : "play.circle.fill")
                        .font(.system(size: 68))
                        .foregroundStyle(Color.accentColor)
                }

                Button {
                    playerManager.skipForward(30)
                } label: {
                    Image(systemName: "goforward.30")
                        .font(.title2)
                }

                Button {
                    playerManager.playNext()
                } label: {
                    Image(systemName: "forward.end.fill")
                        .font(.title2)
                }
                .disabled(!playerManager.canPlayNext)
            }
            .foregroundStyle(.primary)

            // Bottom Action Bar
            HStack(spacing: 12) {
                Button {
                    showSpeedSheet = true
                } label: {
                    VStack(spacing: 4) {
                        Text(formatRate(playerManager.playbackRate))
                            .font(.subheadline.bold().monospacedDigit())
                        Text("倍速")
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 10)
                    .background(Color(uiColor: .secondarySystemGroupedBackground))
                    .clipShape(RoundedRectangle(cornerRadius: 12))
                }

                Button {
                    showSleepSheet = true
                } label: {
                    VStack(spacing: 4) {
                        HStack(spacing: 4) {
                            Image(systemName: playerManager.sleepTimerMode.isActive ? "moon.fill" : "moon")
                            Text(sleepButtonTitle)
                                .font(.subheadline.bold())
                        }
                        Text("睡眠定时")
                            .font(.caption2)
                            .foregroundStyle(playerManager.sleepTimerMode.isActive ? Color.accentColor : .secondary)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 10)
                    .background(
                        playerManager.sleepTimerMode.isActive
                            ? Color.accentColor.opacity(0.16)
                            : Color(uiColor: .secondarySystemGroupedBackground)
                    )
                    .foregroundStyle(playerManager.sleepTimerMode.isActive ? Color.accentColor : .primary)
                    .clipShape(RoundedRectangle(cornerRadius: 12))
                }

                Button {
                    showQueueSheet = true
                } label: {
                    VStack(spacing: 4) {
                        Image(systemName: "list.bullet")
                            .font(.subheadline.bold())
                        Text("目录队列")
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 10)
                    .background(Color(uiColor: .secondarySystemGroupedBackground))
                    .clipShape(RoundedRectangle(cornerRadius: 12))
                }
            }
            .buttonStyle(.plain)

            Spacer(minLength: 4)
        }
        .padding(.horizontal, 24)
        .padding(.vertical, 16)
        .frame(maxWidth: 560)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private var sleepButtonTitle: String {
        switch playerManager.sleepTimerMode {
        case .off:
            return "未开启"
        case .afterEpisodes(let remaining):
            return "剩 \(remaining) 集"
        case .afterMinutes:
            return formatCountdown(playerManager.sleepRemainingSeconds)
        }
    }

    private func formatRate(_ rate: Float) -> String {
        if abs(rate - rate.rounded()) < 0.01 {
            return String(format: "%.1fx", rate)
        }
        return String(format: "%.2gx", rate)
    }
}

// MARK: - Sleep Timer Sheet

struct SleepTimerSheet: View {
    @Environment(\.dismiss) private var dismiss
    @EnvironmentObject private var progressStore: ProgressStore
    @EnvironmentObject private var playerManager: AudioPlayerManager

    private let episodePresets = [1, 2, 3, 5]
    private let minutePresets = [15, 30, 45, 60, 90]

    var body: some View {
        NavigationStack {
            Form {
                if playerManager.sleepTimerMode.isActive {
                    Section("当前定时") {
                        HStack {
                            Image(systemName: "moon.stars.fill")
                                .foregroundStyle(Color.accentColor)
                            Text(activeDescription)
                                .font(.headline)
                            Spacer()
                            Button("取消定时", role: .destructive) {
                                playerManager.cancelSleepTimer()
                            }
                        }
                    }
                }

                Section {
                    LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 10) {
                        ForEach(episodePresets, id: \.self) { count in
                            Button {
                                playerManager.setSleepEpisodes(count)
                                dismiss()
                            } label: {
                                VStack(spacing: 4) {
                                    Text(count == 1 ? "播完本集 (1集)" : "播完 \(count) 集")
                                        .font(.headline)
                                    Text(count == 1 ? "当前这集结束即停" : "含当前正在播的这集")
                                        .font(.caption2)
                                        .foregroundStyle(.secondary)
                                }
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 12)
                                .background(
                                    isEpisodeSelected(count)
                                        ? Color.accentColor.opacity(0.18)
                                        : Color(uiColor: .tertiarySystemGroupedBackground)
                                )
                                .foregroundStyle(isEpisodeSelected(count) ? Color.accentColor : .primary)
                                .clipShape(RoundedRectangle(cornerRadius: 12))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.vertical, 6)

                    HStack {
                        Text("自定义集数")
                        Spacer()
                        HStack(spacing: 14) {
                            Button {
                                playerManager.adjustSleepEpisodes(by: -1)
                            } label: {
                                Image(systemName: "minus.circle.fill")
                                    .font(.title2)
                            }
                            .buttonStyle(.plain)

                            Text("\(currentEpisodeCount) 集")
                                .font(.headline.monospacedDigit())
                                .frame(minWidth: 52)

                            Button {
                                playerManager.adjustSleepEpisodes(by: 1)
                            } label: {
                                Image(systemName: "plus.circle.fill")
                                    .font(.title2)
                            }
                            .buttonStyle(.plain)
                        }
                        .foregroundStyle(Color.accentColor)
                    }
                } header: {
                    Text("按集数自动停止（推荐）")
                } footer: {
                    Text("按文件夹中的音频集数倒数。播完最后 1 集后会自动停在下一集开头，下次点播放即可无缝续听。")
                }

                Section("按分钟倒计时（到期渐弱停止）") {
                    ForEach(minutePresets, id: \.self) { minutes in
                        Button {
                            playerManager.setSleepMinutes(minutes)
                            dismiss()
                        } label: {
                            HStack {
                                Text("\(minutes) 分钟后停止")
                                Spacer()
                                if case .afterMinutes = playerManager.sleepTimerMode {
                                    Image(systemName: "timer")
                                        .foregroundStyle(.secondary)
                                }
                            }
                        }
                    }
                }
            }
            .navigationTitle("睡眠定时")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("完成") { dismiss() }
                }
            }
        }
    }

    private var currentEpisodeCount: Int {
        if case .afterEpisodes(let remaining) = playerManager.sleepTimerMode {
            return remaining
        }
        return progressStore.state.defaultSleepEpisodes
    }

    private func isEpisodeSelected(_ count: Int) -> Bool {
        if case .afterEpisodes(let remaining) = playerManager.sleepTimerMode {
            return remaining == count
        }
        return false
    }

    private var activeDescription: String {
        switch playerManager.sleepTimerMode {
        case .off:
            return "未开启"
        case .afterEpisodes(let remaining):
            return "播完剩余 \(remaining) 集后自动停止"
        case .afterMinutes:
            return "剩余 \(formatCountdown(playerManager.sleepRemainingSeconds)) 后停止"
        }
    }
}

// MARK: - Playback Speed Sheet

private struct PlaybackSpeedSheet: View {
    @Environment(\.dismiss) private var dismiss
    @EnvironmentObject private var playerManager: AudioPlayerManager

    private let presets: [Float] = [0.75, 1.0, 1.25, 1.5, 1.75, 2.0, 2.5]

    var body: some View {
        NavigationStack {
            Form {
                Section("当前倍速") {
                    HStack {
                        Button {
                            playerManager.setPlaybackRate(playerManager.playbackRate - 0.1)
                        } label: {
                            Image(systemName: "minus.circle.fill")
                                .font(.title2)
                        }
                        .buttonStyle(.plain)

                        Spacer()
                        Text(String(format: "%.2fx", playerManager.playbackRate))
                            .font(.title.bold().monospacedDigit())
                        Spacer()

                        Button {
                            playerManager.setPlaybackRate(playerManager.playbackRate + 0.1)
                        } label: {
                            Image(systemName: "plus.circle.fill")
                                .font(.title2)
                        }
                        .buttonStyle(.plain)
                    }
                    .foregroundStyle(Color.accentColor)
                    .padding(.vertical, 6)
                }

                Section("常用倍速") {
                    ForEach(presets, id: \.self) { rate in
                        Button {
                            playerManager.setPlaybackRate(rate)
                            dismiss()
                        } label: {
                            HStack {
                                Text(String(format: "%.2gx", rate))
                                Spacer()
                                if abs(playerManager.playbackRate - rate) < 0.02 {
                                    Image(systemName: "checkmark")
                                        .foregroundStyle(Color.accentColor)
                                }
                            }
                        }
                    }
                }
            }
            .navigationTitle("播放倍速")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("完成") { dismiss() }
                }
            }
        }
        .presentationDetents([.medium, .large])
    }
}

// MARK: - Queue Sheet

private struct QueueSheet: View {
    @Environment(\.dismiss) private var dismiss
    @EnvironmentObject private var playerManager: AudioPlayerManager

    var body: some View {
        NavigationStack {
            List {
                ForEach(Array(playerManager.queue.enumerated()), id: \.element.id) { idx, item in
                    Button {
                        playerManager.playTrack(item, in: playerManager.queue)
                        dismiss()
                    } label: {
                        HStack {
                            Text("\(idx + 1)")
                                .font(.caption.monospacedDigit())
                                .foregroundStyle(.secondary)
                                .frame(width: 28, alignment: .leading)
                            Text(item.title)
                                .foregroundStyle(idx == playerManager.currentIndex ? Color.accentColor : .primary)
                                .fontWeight(idx == playerManager.currentIndex ? .semibold : .regular)
                                .lineLimit(2)
                            Spacer()
                            if idx == playerManager.currentIndex {
                                Image(systemName: "speaker.wave.2.fill")
                                    .foregroundStyle(Color.accentColor)
                            }
                        }
                    }
                }
            }
            .navigationTitle("当前目录队列（\(playerManager.queue.count)）")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("关闭") { dismiss() }
                }
            }
        }
    }
}
