package com.quietplayer.android

import android.app.Application
import com.quietplayer.android.data.LibraryRepository
import com.quietplayer.android.data.ListeningLogStore
import com.quietplayer.android.data.ProgressStore
import com.quietplayer.android.player.PlaybackEngine
import com.quietplayer.android.wifi.WiFiTransferServer

class QuietPlayerApplication : Application() {
    lateinit var progressStore: ProgressStore
        private set
    lateinit var listeningLogStore: ListeningLogStore
        private set
    lateinit var libraryRepository: LibraryRepository
        private set
    lateinit var playbackEngine: PlaybackEngine
        private set
    lateinit var wifiTransferServer: WiFiTransferServer
        private set

    override fun onCreate() {
        super.onCreate()
        progressStore = ProgressStore(this)
        listeningLogStore = ListeningLogStore(this)
        libraryRepository = LibraryRepository(this, progressStore, listeningLogStore)
        playbackEngine = PlaybackEngine(this, progressStore, libraryRepository, listeningLogStore)
        wifiTransferServer = WiFiTransferServer(this, libraryRepository)
        playbackEngine.restoreLastPlayedIfAvailable()
    }
}
