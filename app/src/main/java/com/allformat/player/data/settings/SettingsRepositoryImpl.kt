package com.allformat.player.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.allformat.player.domain.repository.PlaybackPrefs
import com.allformat.player.domain.repository.SettingsRepository
import com.allformat.player.domain.repository.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "xplayer_settings")

class SettingsRepositoryImpl(private val context: Context) : SettingsRepository {

    private object Keys {
        val SPEED = floatPreferencesKey("speed")
        val NIGHT_MODE = booleanPreferencesKey("night_mode")
        val BACKGROUND_PLAY = booleanPreferencesKey("background_play")
        val AUTO_ROTATE = booleanPreferencesKey("auto_rotate")
        val RESUME = booleanPreferencesKey("resume_playback")
        val PIP_ON_HOME = booleanPreferencesKey("pip_on_home")
        val THEME = stringPreferencesKey("theme_mode")
        fun position(videoKey: String) = longPreferencesKey("pos_$videoKey")
    }

    override val prefs: Flow<PlaybackPrefs> = context.dataStore.data.map { p ->
        PlaybackPrefs(
            playbackSpeed = p[Keys.SPEED] ?: 1.0f,
            nightMode = p[Keys.NIGHT_MODE] ?: false,
            backgroundPlay = p[Keys.BACKGROUND_PLAY] ?: true,
            autoRotate = p[Keys.AUTO_ROTATE] ?: true,
            resumePlayback = p[Keys.RESUME] ?: true,
            pipOnHome = p[Keys.PIP_ON_HOME] ?: true,
            themeMode = runCatching { ThemeMode.valueOf(p[Keys.THEME] ?: "SYSTEM") }
                .getOrDefault(ThemeMode.SYSTEM)
        )
    }

    override suspend fun setPlaybackSpeed(speed: Float) {
        context.dataStore.edit { it[Keys.SPEED] = speed }
    }

    override suspend fun setNightMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.NIGHT_MODE] = enabled }
    }

    override suspend fun setBackgroundPlay(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BACKGROUND_PLAY] = enabled }
    }

    override suspend fun setAutoRotate(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_ROTATE] = enabled }
    }

    override suspend fun setResumePlayback(enabled: Boolean) {
        context.dataStore.edit { it[Keys.RESUME] = enabled }
    }

    override suspend fun setPipOnHome(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PIP_ON_HOME] = enabled }
    }

    override suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME] = mode.name }
    }

    override suspend fun savePosition(videoKey: String, positionMs: Long) {
        // Storing 0 clears the resume point (used when a video finishes).
        context.dataStore.edit { it[Keys.position(videoKey)] = positionMs.coerceAtLeast(0L) }
    }

    override fun getPosition(videoKey: String): Flow<Long> =
        context.dataStore.data.map { it[Keys.position(videoKey)] ?: 0L }

    override suspend fun clearPositions() {
        context.dataStore.edit { prefs ->
            prefs.asMap().keys.filter { it.name.startsWith("pos_") }.forEach { prefs.remove(it) }
        }
    }
}
