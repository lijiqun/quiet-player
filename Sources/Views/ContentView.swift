import SwiftUI

struct ContentView: View {
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass

    @EnvironmentObject private var libraryManager: LibraryManager
    @EnvironmentObject private var playerManager: AudioPlayerManager

    @State private var showPlayerSheet = false
    @State private var showWiFiSheet = false

    var body: some View {
        Group {
            if horizontalSizeClass == .regular {
                HStack(spacing: 0) {
                    NavigationStack {
                        LibraryView(
                            folderPath: "",
                            folderTitle: "静听资料库",
                            onOpenWiFiTransfer: { showWiFiSheet = true }
                        )
                    }
                    .frame(minWidth: 340, idealWidth: 420, maxWidth: 480)

                    Divider()

                    PlayerDetailView(isEmbeddedPane: true)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                        .background(Color(uiColor: .systemGroupedBackground))
                }
            } else {
                ZStack(alignment: .bottom) {
                    NavigationStack {
                        LibraryView(
                            folderPath: "",
                            folderTitle: "静听资料库",
                            onOpenWiFiTransfer: { showWiFiSheet = true }
                        )
                        .safeAreaInset(edge: .bottom) {
                            if playerManager.currentTrack != nil {
                                Color.clear.frame(height: 76)
                            }
                        }
                    }

                    if playerManager.currentTrack != nil {
                        MiniPlayerBar(onTap: { showPlayerSheet = true })
                            .padding(.horizontal, 12)
                            .padding(.bottom, 8)
                    }
                }
                .sheet(isPresented: $showPlayerSheet) {
                    PlayerDetailView(isEmbeddedPane: false)
                }
            }
        }
        .sheet(isPresented: $showWiFiSheet) {
            WiFiTransferView()
        }
        .onChange(of: libraryManager.revision) { _ in
            playerManager.refreshQueueAfterLibraryChange()
        }
    }
}
