import SwiftUI

@main
struct QuietPlayerApp: App {
    @Environment(\.scenePhase) private var scenePhase

    @StateObject private var progressStore: ProgressStore
    @StateObject private var libraryManager: LibraryManager
    @StateObject private var playerManager: AudioPlayerManager
    @StateObject private var wifiServer: WiFiTransferServer

    init() {
        let store = ProgressStore()
        let library = LibraryManager(progressStore: store)
        let player = AudioPlayerManager(progressStore: store, libraryManager: library)
        let server = WiFiTransferServer(libraryManager: library)

        _progressStore = StateObject(wrappedValue: store)
        _libraryManager = StateObject(wrappedValue: library)
        _playerManager = StateObject(wrappedValue: player)
        _wifiServer = StateObject(wrappedValue: server)
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
                .environmentObject(progressStore)
                .environmentObject(libraryManager)
                .environmentObject(playerManager)
                .environmentObject(wifiServer)
                .onAppear {
                    playerManager.restoreLastPlayedIfAvailable()
                }
                .onChange(of: scenePhase) { newPhase in
                    if newPhase == .background || newPhase == .inactive {
                        playerManager.saveProgressNow(immediate: true)
                        progressStore.flush()
                    }
                }
        }
    }
}
