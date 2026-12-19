package com.allformat.player.domain.repository

import kotlinx.coroutines.flow.Flow

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class PlaybackPrefs(
    val playbackSpeed: Float = 1.0f,
    val nightMode: Boolean = false,
    val backgroundPlay: Boolean = true,
    val autoRotate: Boolean = true,
    val resumePlayback: Boolean = true,
    val pipOnHome: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM
)

interface SettingsRepository {
    val prefs: Flow<PlaybackPrefs>
    suspend fun setPlaybackSpeed(speed: Float)
    suspend fun setNightMode(enabled: Boolean)
    suspend fun setBackgroundPlay(enabled: Boolean)
    suspend fun setAutoRotate(enabled: Boolean)
    suspend fun setResumePlayback(enabled: Boolean)
    suspend fun setPipOnHome(enabled: Boolean)
    suspend fun setThemeMode(mode: ThemeMode)

    suspend fun savePosition(videoKey: String, positionMs: Long)
    fun getPosition(videoKey: String): Flow<Long>
    suspend fun clearPositions()
}
