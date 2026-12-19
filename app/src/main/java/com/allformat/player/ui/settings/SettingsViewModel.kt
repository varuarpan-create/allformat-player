package com.allformat.player.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.allformat.player.XPlayerApp
import com.allformat.player.domain.repository.PlaybackPrefs
import com.allformat.player.domain.repository.SettingsRepository
import com.allformat.player.domain.repository.ThemeMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val settings: SettingsRepository) : ViewModel() {

    val prefs: StateFlow<PlaybackPrefs> = settings.prefs
        .stateIn(viewModelScope, SharingStarted.Eagerly, PlaybackPrefs())

    fun setSpeed(v: Float) = viewModelScope.launch { settings.setPlaybackSpeed(v) }
    fun setNightMode(v: Boolean) = viewModelScope.launch { settings.setNightMode(v) }
    fun setBackgroundPlay(v: Boolean) = viewModelScope.launch { settings.setBackgroundPlay(v) }
    fun setAutoRotate(v: Boolean) = viewModelScope.launch { settings.setAutoRotate(v) }
    fun setResume(v: Boolean) = viewModelScope.launch { settings.setResumePlayback(v) }
    fun setPipOnHome(v: Boolean) = viewModelScope.launch { settings.setPipOnHome(v) }
    fun setThemeMode(v: ThemeMode) = viewModelScope.launch { settings.setThemeMode(v) }
    fun clearPositions() = viewModelScope.launch { settings.clearPositions() }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as XPlayerApp
                SettingsViewModel(app.container.settingsRepository)
            }
        }
    }
}
