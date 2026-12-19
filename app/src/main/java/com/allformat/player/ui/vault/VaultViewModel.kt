package com.allformat.player.ui.vault

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.allformat.player.XPlayerApp
import com.allformat.player.data.vault.VaultItem
import com.allformat.player.data.vault.VaultStore
import com.allformat.player.domain.model.VideoItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class VaultUiState(
    val loading: Boolean = true,
    val hasPin: Boolean = false,
    val unlocked: Boolean = false,
    val setupStage: SetupStage = SetupStage.NONE, // NONE | ENTER | CONFIRM
    val pinEntry: String = "",
    val error: String? = null,
    val lockRemainingMs: Long = 0L,
    val items: List<VaultItem> = emptyList(),
    val busy: Boolean = false,
    val message: String? = null
)

enum class SetupStage { NONE, ENTER, CONFIRM }

class VaultViewModel(private val vault: VaultStore) : ViewModel() {

    private val _uiState = MutableStateFlow(VaultUiState())
    val uiState: StateFlow<VaultUiState> = _uiState.asStateFlow()

    private var pendingPin: String? = null

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val hasPin = vault.hasPin()
            val items = if (hasPin) vault.listItems() else emptyList()
            _uiState.update {
                it.copy(loading = false, hasPin = hasPin, items = items)
            }
        }
    }

    // ------------------------------------------------------------ PIN entry

    fun onDigit(d: Char) {
        if (_uiState.value.busy) return
        val entry = _uiState.value.pinEntry
        if (entry.length >= 4) return
        val next = entry + d
        _uiState.update { it.copy(pinEntry = next, error = null) }
        if (next.length == 4) autoSubmit(next)
    }

    fun onDeleteDigit() {
        _uiState.update { it.copy(pinEntry = it.pinEntry.dropLast(1), error = null) }
    }

    private fun autoSubmit(pin: String) {
        val state = _uiState.value
        when {
            state.setupStage == SetupStage.ENTER -> {
                pendingPin = pin
                _uiState.update { it.copy(setupStage = SetupStage.CONFIRM, pinEntry = "") }
            }

            state.setupStage == SetupStage.CONFIRM -> {
                val first = pendingPin
                if (first == pin) {
                    vault.createPin(pin)
                    pendingPin = null
                    _uiState.update {
                        it.copy(
                            setupStage = SetupStage.NONE,
                            hasPin = true,
                            unlocked = true,
                            pinEntry = "",
                            message = "Private folder created"
                        )
                    }
                    refresh()
                } else {
                    pendingPin = null
                    _uiState.update {
                        it.copy(
                            setupStage = SetupStage.ENTER,
                            pinEntry = "",
                            error = "PINs didn't match, try again"
                        )
                    }
                }
            }

            else -> {
                viewModelScope.launch {
                    val lockLeft = vault.lockRemainingMs()
                    if (lockLeft > 0) {
                        _uiState.update {
                            it.copy(
                                pinEntry = "",
                                lockRemainingMs = lockLeft,
                                error = "Too many attempts. Wait ${lockLeft / 1000 + 1}s"
                            )
                        }
                        return@launch
                    }
                    if (vault.verifyPin(pin)) {
                        val items = vault.listItems()
                        _uiState.update {
                            it.copy(
                                unlocked = true,
                                pinEntry = "",
                                error = null,
                                items = items,
                                busy = false
                            )
                        }
                    } else {
                        val remaining = vault.attemptsLeft()
                        _uiState.update {
                            it.copy(
                                pinEntry = "",
                                error = if (remaining > 0) "Wrong PIN ($remaining left)"
                                else "Locked for 30 seconds"
                            )
                        }
                    }
                }
            }
        }
    }

    fun startSetup() {
        pendingPin = null
        _uiState.update {
            it.copy(setupStage = SetupStage.ENTER, pinEntry = "", error = null)
        }
    }

    fun lock() {
        _uiState.update {
            it.copy(unlocked = false, pinEntry = "", error = null, setupStage = SetupStage.NONE)
        }
    }

    // ---------------------------------------------------------- vault items

    fun deleteItem(id: String) {
        viewModelScope.launch {
            vault.deleteItem(id)
            _uiState.update { s ->
                s.copy(items = s.items.filterNot { it.id == id }, message = "Deleted permanently")
            }
        }
    }

    fun restoreItem(id: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            val ok = vault.restoreToGallery(id)
            _uiState.update { s ->
                s.copy(
                    busy = false,
                    items = if (ok) s.items.filterNot { it.id == id } else s.items,
                    message = if (ok) "Restored to gallery" else "Restore failed"
                )
            }
        }
    }

    /** Decrypts into the play cache and maps the vault item to a playable VideoItem. */
    fun openItem(item: VaultItem, onReady: (VideoItem) -> Unit) {
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            val file: File? = vault.openForPlayback(item.id)
            _uiState.update { it.copy(busy = false) }
            if (file == null) {
                _uiState.update { it.copy(message = "Could not decrypt video") }
                return@launch
            }
            onReady(
                VideoItem(
                    id = -System.currentTimeMillis(),
                    uri = Uri.fromFile(file),
                    title = item.name,
                    displayName = item.name,
                    folderKey = "vault",
                    folderName = "Private",
                    sizeBytes = item.sizeBytes,
                    durationMs = item.durationMs,
                    dateAddedSec = item.addedAtMs / 1000,
                    width = item.width,
                    height = item.height,
                    mimeType = "video/*"
                )
            )
        }
    }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as XPlayerApp
                VaultViewModel(app.container.vaultStore)
            }
        }
    }
}
