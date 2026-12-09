import SwiftUI

struct MiniPlayerBar: View {
    let onTap: () -> Void

    @EnvironmentObject private var playerManager: AudioPlayerManager

    var body: some View {
        if let track = playerManager.currentTrack {
            Button(action: onTap) {
                HStack(spacing: 12) {
                    Image(systemName: playerManager.isPlaying ? "waveform.circle.fill" : "headphones")
                        .font(.title2)
                        .foregroundStyle(Color.accentColor)

                    VStack(alignment: .leading, spacing: 2) {
                        Text(track.title)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(.primary)
                            .lineLimit(1)

                        HStack(spacing: 6) {
                            Text("\(formatDuration(playerManager.currentTime)) / \(formatDuration(playerManager.duration))")
                            if case .afterEpisodes(let remaining) = playerManager.sleepTimerMode {
                                Text("· 剩 \(remaining) 集")
                                    .foregroundStyle(Color.accentColor)
                            } else if case .afterMinutes = playerManager.sleepTimerMode {
                                Text("· \(formatCountdown(playerManager.sleepRemainingSeconds))")
                                    .foregroundStyle(Color.accentColor)
                            }
                        }
                        .font(.caption.monospacedDigit())
                        .foregroundStyle(.secondary)
                    }

                    Spacer()

                    Button {
                        playerManager.togglePlayPause()
                    } label: {
                        Image(systemName: playerManager.isPlaying ? "pause.fill" : "play.fill")
                            .font(.title3)
                            .frame(width: 40, height: 40)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .foregroundStyle(.primary)
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 10)
                .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 16, style: .continuous)
                        .stroke(Color.primary.opacity(0.08), lineWidth: 1)
                )
                .shadow(color: .black.opacity(0.12), radius: 10, y: 4)
            }
            .buttonStyle(.plain)
        }
    }
}
