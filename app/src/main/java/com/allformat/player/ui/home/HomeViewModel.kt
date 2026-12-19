package com.allformat.player.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.allformat.player.XPlayerApp
import com.allformat.player.domain.model.FolderItem
import com.allformat.player.domain.model.VideoItem
import com.allformat.player.domain.repository.VideoRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.coroutines.resume

enum class VideoSort { NEWEST, OLDEST, NAME, SIZE, DURATION }

data class HomeUiState(
    val loading: Boolean = true,
    val videos: List<VideoItem> = emptyList(),
    val folders: List<FolderItem> = emptyList(),
    val sort: VideoSort = VideoSort.NEWEST,
    val pendingMoveVideo: VideoItem? = null,
    val message: String? = null,
    val movingVideoId: Long? = null
)

class HomeViewModel(
    private val videoRepository: VideoRepository,
    private val vaultStore: com.allformat.player.data.vault.VaultStore,
    private val deleteManager: com.allformat.player.data.vault.DeleteRequestManager,
    private val appContext: android.content.Context
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true) }
            val videos = videoRepository.getAllVideos()
            val folders = videoRepository.getFolders()
            _uiState.update {
                it.copy(loading = false, videos = videos, folders = folders)
            }
        }
    }

    fun setSort(sort: VideoSort) = _uiState.update { it.copy(sort = sort) }

    fun sortedVideos(): List<VideoItem> {
        val videos = _uiState.value.videos
        return when (_uiState.value.sort) {
            VideoSort.NEWEST -> videos.sortedByDescending { it.dateAddedSec }
            VideoSort.OLDEST -> videos.sortedBy { it.dateAddedSec }
            VideoSort.NAME -> videos.sortedBy { it.displayName.lowercase() }
            VideoSort.SIZE -> videos.sortedByDescending { it.sizeBytes }
            VideoSort.DURATION -> videos.sortedByDescending { it.durationMs }
        }
    }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    /** Long-press -> Move to Private. */
    fun requestMoveToVault(video: VideoItem) {
        if (!vaultStore.hasPin()) {
            _uiState.update {
                it.copy(
                    pendingMoveVideo = video,
                    message = "Set a 4-digit PIN in the Private tab first, then try again"
                )
            }
            return
        }
        moveToVault(video)
    }

    fun moveToVault(video: VideoItem) {
        if (_uiState.value.movingVideoId != null) return
        _uiState.update { it.copy(movingVideoId = video.id, message = null) }
        viewModelScope.launch {
            try {
                val staged = vaultStore.stageMove(video)
                val deleted = kotlinx.coroutines.suspendCancellableCoroutine<Boolean> { cont ->
                    deleteManager.requestDelete(appContext, listOf(video.uri)) { ok ->
                        if (cont.isActive) cont.resume(ok)
                    }
                }
                if (deleted) {
                    vaultStore.commitMove(staged, video)
                    _uiState.update {
                        it.copy(
                            movingVideoId = null,
                            message = "\"${video.displayName}\" moved to Private"
                        )
                    }
                    refresh()
                } else {
                    vaultStore.rollbackMove(staged)
                    _uiState.update {
                        it.copy(movingVideoId = null, message = "Delete cancelled - nothing moved")
                    }
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(movingVideoId = null, message = "Move failed: ${t.message}")
                }
            }
        }
    }

    fun foldersFor(key: String): FolderItem? = _uiState.value.folders.find { it.key == key }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as XPlayerApp
                HomeViewModel(
                    videoRepository = app.container.videoRepository,
                    vaultStore = app.container.vaultStore,
                    deleteManager = app.container.deleteRequestManager,
                    appContext = app
                )
            }
        }
    }
}
