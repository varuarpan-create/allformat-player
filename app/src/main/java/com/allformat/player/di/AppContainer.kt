package com.allformat.player.di

import android.content.Context
import com.allformat.player.data.repository.VideoRepositoryImpl
import com.allformat.player.data.settings.SettingsRepositoryImpl
import com.allformat.player.data.vault.DeleteRequestManager
import com.allformat.player.data.vault.VaultStore
import com.allformat.player.domain.model.VideoItem
import com.allformat.player.domain.repository.SettingsRepository
import com.allformat.player.domain.repository.VideoRepository

/** Manual dependency container (lightweight Service Locator). */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    val settingsRepository: SettingsRepository = SettingsRepositoryImpl(appContext)
    val videoRepository: VideoRepository = VideoRepositoryImpl(appContext)
    val vaultStore = VaultStore(appContext)
    val deleteRequestManager = DeleteRequestManager()

    init {
        vaultStore.cleanupPlayCacheAsync()
    }

    /** Last opened playlist so the home screen can offer a "now playing" shortcut. */
    @Volatile
    var lastPlaylist: List<VideoItem>? = null

    @Volatile
    var lastIndex: Int = 0

    /** Global "is anything playing" flag for the now-playing chip. */
    val isPlaying = kotlinx.coroutines.flow.MutableStateFlow(false)
}
