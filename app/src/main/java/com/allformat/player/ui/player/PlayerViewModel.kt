package com.allformat.player.ui.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.allformat.player.XPlayerApp
import com.allformat.player.data.subtitle.SubtitleParser
import com.allformat.player.domain.model.TimedCue
import com.allformat.player.domain.model.VideoItem
import com.allformat.player.domain.repository.PlaybackPrefs
import com.allformat.player.playback.PlaybackService
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class TrackOption(
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val selected: Boolean,
    val type: Int
)

data class PlaybackInfo(
    val connected: Boolean = false,
    val isPlaying: Boolean = false,
    val state: Int = Player.STATE_IDLE,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val rotationDegrees: Int = 0,
    val error: String? = null,
    val currentIndex: Int = 0
)

data class PlayerConfig(
    val speed: Float = 1.0f,
    val aspectMode: AspectMode = AspectMode.FIT,
    val locked: Boolean = false,
    val nightMode: Boolean = false,
    val controlsVisible: Boolean = true,
    val rotationLocked: Boolean = false,
    val subtitleDelayMs: Long = 0L,
    val externalSubName: String? = null,
    val backgroundPlay: Boolean = true,
    val pipEnabled: Boolean = true,
    val resumeEnabled: Boolean = true
)

data class TracksState(
    val audioTracks: List<TrackOption> = emptyList(),
    val textTracks: List<TrackOption> = emptyList()
)

class PlayerViewModel(
    private val app: XPlayerApp,
    val videos: List<VideoItem>,
    startIndex: Int
) : ViewModel() {

    private val settings = app.container.settingsRepository

    private val _playback = MutableStateFlow(PlaybackInfo(currentIndex = startIndex.coerceIn(0, (videos.size - 1).coerceAtLeast(0))))
    val playback: StateFlow<PlaybackInfo> = _playback.asStateFlow()

    private val _player = MutableStateFlow<Player?>(null)
    val player: StateFlow<Player?> = _player.asStateFlow()

    fun playerOrNull(): Player? = _player.value

    fun clearError() {
        _playback.update { it.copy(error = null) }
    }

    private val _config = MutableStateFlow(PlayerConfig())
    val config: StateFlow<PlayerConfig> = _config.asStateFlow()

    private val _tracks = MutableStateFlow(TracksState())
    val tracks: StateFlow<TracksState> = _tracks.asStateFlow()

    private val _externalCues = MutableStateFlow<List<TimedCue>>(emptyList())
    val externalCues: StateFlow<List<TimedCue>> = _externalCues.asStateFlow()

    /** While scrubbing: preview position (null when not scrubbing). */
    private val _scrubPosition = MutableStateFlow<Long?>(null)
    val scrubPosition: StateFlow<Long?> = _scrubPosition.asStateFlow()

    /** Transient message shown as a toast inside the player. */
    private val _toast = MutableStateFlow<String?>(null)
    val toast: StateFlow<String?> = _toast.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var playerListener: Player.Listener? = null
    private val handler = Handler(Looper.getMainLooper())
    private var released = false
    private var savedPositionSinceTick = 0L

    val title: String get() = videos.getOrNull(_playback.value.currentIndex)?.displayName ?: ""

    init {
        // Remember for the "now playing" shortcut on the home screen.
        app.container.lastPlaylist = videos
        app.container.lastIndex = startIndex

        viewModelScope.launch {
            val prefs: PlaybackPrefs = settings.prefs.first()
            _config.update {
                it.copy(
                    speed = prefs.playbackSpeed,
                    nightMode = prefs.nightMode,
                    backgroundPlay = prefs.backgroundPlay,
                    pipEnabled = prefs.pipOnHome,
                    resumeEnabled = prefs.resumePlayback,
                    rotationLocked = !prefs.autoRotate
                )
            }
            connect(prefs)
        }
        startTicker()
    }

    // ------------------------------------------------------------ connection

    private fun connect(prefs: PlaybackPrefs) {
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        controllerFuture = future
        future.addListener({
            if (released) {
                MediaController.releaseFuture(future)
                return@addListener
            }
            val controller = try {
                future.get()
            } catch (t: Throwable) {
                _playback.update { it.copy(error = "Cannot connect to playback service") }
                return@addListener
            }
            attach(controller, prefs)
        }, androidx.core.content.ContextCompat.getMainExecutor(app))
    }

    private fun attach(controller: MediaController, prefs: PlaybackPrefs) {
        val startId = _playback.value.currentIndex.coerceIn(0, (videos.size - 1).coerceAtLeast(0))
        val startVideo = videos[startId]

        viewModelScope.launch {
            val startPos = if (prefs.resumePlayback) {
                settings.getPosition(startVideo.id.toString()).first()
            } else 0L
            val startPosCapped = if (startPos > 0 && startVideo.durationMs > 0 &&
                startPos < startVideo.durationMs - 5000
            ) startPos else 0L

            if (released) {
                MediaController.releaseFuture(controllerFuture ?: return@launch)
                return@launch
            }

            val listener = object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    _playback.update { it.copy(state = playbackState) }
                    if (playbackState == Player.STATE_ENDED) next()
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    _playback.update { it.copy(isPlaying = isPlaying) }
                    app.container.isPlaying.value = isPlaying
                    if (!isPlaying) savePositionNow()
                }

                override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                    _playback.update {
                        it.copy(
                            videoWidth = videoSize.width,
                            videoHeight = videoSize.height,
                            rotationDegrees = videoSize.unappliedRotationDegrees
                        )
                    }
                }

                override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                    refreshTracks(controller)
                }

                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    _playback.update {
                        it.copy(error = error.message ?: "Playback error (code ${error.errorCode})")
                    }
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                        val idx = controller.currentMediaItemIndex
                        _playback.update { it.copy(currentIndex = idx) }
                        clearExternalSubtitleInternal()
                        refreshTracks(controller)
                    }
                }
            }
            playerListener = listener
            controller.addListener(listener)
            _player.value = controller

            val items = videos.map { v ->
                MediaItem.Builder()
                    .setUri(v.uri)
                    .setMediaId(v.id.toString())
                    .setTag(v.displayName)
                    .build()
            }
            controller.setMediaItems(items, startId, startPosCapped)
            controller.playbackParameters = PlaybackParameters(_config.value.speed)
            controller.prepare()
            controller.playWhenReady = true

            _playback.update { it.copy(connected = true) }
            refreshTracks(controller)
        }
    }

    private fun requireController(): MediaController? =
        controllerFuture?.let {
            if (released) null else try {
                it.get()
            } catch (_: Throwable) {
                null
            }
        }

    // ---------------------------------------------------------- transport

    fun togglePlayPause() {
        val c = requireController() ?: return
        if (c.isPlaying) c.pause() else c.play()
    }

    fun pausePlayback() {
        requireController()?.pause()
    }

    fun seekTo(ms: Long) {
        val c = requireController() ?: return
        val dur = c.duration
        val target = if (dur > 0) ms.coerceIn(0, dur) else ms.coerceAtLeast(0)
        c.seekTo(target)
        _playback.update { it.copy(positionMs = target) }
        savePositionNow()
    }

    fun seekBy(deltaMs: Long) {
        val c = requireController() ?: return
        seekTo(c.currentPosition + deltaMs)
    }

    fun beginScrub() { /* marker only */ }

    fun updateScrub(previewMs: Long) {
        _scrubPosition.value = previewMs
    }

    fun endScrub() {
        val pos = _scrubPosition.value
        _scrubPosition.value = null
        if (pos != null) seekTo(pos)
    }

    fun next() {
        val c = requireController() ?: return
        savePositionNow()
        if (c.hasNextMediaItem()) c.seekToNextMediaItem()
    }

    fun prev() {
        val c = requireController() ?: return
        savePositionNow()
        if (c.hasPreviousMediaItem()) c.seekToPreviousMediaItem()
    }

    fun setSpeed(speed: Float) {
        val c = requireController()
        _config.update { it.copy(speed = speed) }
        c?.playbackParameters = PlaybackParameters(speed)
        viewModelScope.launch { settings.setPlaybackSpeed(speed) }
    }

    // ------------------------------------------------------------- config

    fun cycleAspect() = _config.update { it.copy(aspectMode = it.aspectMode.next()) }

    fun toggleLock() = _config.update { it.copy(locked = !it.locked) }

    fun toggleNightMode() {
        _config.update { it.copy(nightMode = !it.nightMode) }
        viewModelScope.launch { settings.setNightMode(_config.value.nightMode) }
    }

    fun toggleRotationLock() {
        _config.update { it.copy(rotationLocked = !it.rotationLocked) }
        viewModelScope.launch { settings.setAutoRotate(!_config.value.rotationLocked) }
    }

    fun showControls() = _config.update { it.copy(controlsVisible = true) }

    fun hideControls() {
        if (_config.value.locked) return
        _config.update { it.copy(controlsVisible = false) }
    }

    fun toggleControls() {
        _config.update { it.copy(controlsVisible = !it.controlsVisible) }
    }

    fun toggleBackgroundPlay() {
        _config.update { it.copy(backgroundPlay = !it.backgroundPlay) }
        viewModelScope.launch { settings.setBackgroundPlay(_config.value.backgroundPlay) }
    }

    fun setSubtitleDelay(delayMs: Long) {
        _config.update { it.copy(subtitleDelayMs = delayMs.coerceIn(-10_000, 30_000)) }
    }

    fun toast(message: String) {
        _toast.value = message
    }

    fun clearToast() {
        _toast.value = null
    }

    // ------------------------------------------------------------- tracks

    private fun refreshTracks(c: MediaController) {
        val tracksState = c.currentTracks
        val audio = ArrayList<TrackOption>()
        val text = ArrayList<TrackOption>()
        tracksState.groups.forEachIndexed { groupIndex, group ->
            when (group.type) {
                C.TRACK_TYPE_AUDIO -> {
                    for (i in 0 until group.length) {
                        if (group.isTrackSupported(i)) {
                            audio.add(
                                TrackOption(
                                    groupIndex = groupIndex,
                                    trackIndex = i,
                                    label = trackLabel(group, i),
                                    selected = group.isTrackSelected(i),
                                    type = C.TRACK_TYPE_AUDIO
                                )
                            )
                        }
                    }
                }

                C.TRACK_TYPE_TEXT -> {
                    for (i in 0 until group.length) {
                        if (group.isTrackSupported(i)) {
                            text.add(
                                TrackOption(
                                    groupIndex = groupIndex,
                                    trackIndex = i,
                                    label = trackLabel(group, i),
                                    selected = group.isTrackSelected(i),
                                    type = C.TRACK_TYPE_TEXT
                                )
                            )
                        }
                    }
                }
            }
        }
        _tracks.update { it.copy(audioTracks = audio, textTracks = text) }
    }

    private fun trackLabel(group: androidx.media3.common.Tracks.Group, index: Int): String {
        val format = group.getTrackFormat(index)
        val base = format.label?.takeIf { it.isNotBlank() }
            ?: format.language?.takeIf { it.isNotBlank() }
            ?: "Track ${index + 1}"
        return base
    }

    fun selectAudio(groupIndex: Int, trackIndex: Int) {
        val c = requireController() ?: return
        val group = c.currentTracks.groups.getOrNull(groupIndex) ?: return
        c.trackSelectionParameters = c.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, listOf(trackIndex)))
            .build()
        refreshTracks(c)
    }

    fun selectSubtitle(groupIndex: Int, trackIndex: Int) {
        val c = requireController() ?: return
        clearExternalSubtitleInternal()
        val group = c.currentTracks.groups.getOrNull(groupIndex) ?: return
        c.trackSelectionParameters = c.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, listOf(trackIndex)))
            .build()
        refreshTracks(c)
        toast("Subtitle: on")
    }

    fun disableSubtitles() {
        val c = requireController() ?: return
        clearExternalSubtitleInternal()
        c.trackSelectionParameters = c.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .build()
        refreshTracks(c)
        toast("Subtitles: off")
    }

    // -------------------------------------------------- external subtitles

    fun loadExternalSubtitle(uri: Uri, name: String) {
        viewModelScope.launch {
            try {
                val cues = withContext(Dispatchers.IO) {
                    app.contentResolver.openInputStream(uri)?.use { input ->
                        SubtitleParser.parse(input)
                    } ?: emptyList()
                }
                if (cues.isEmpty()) {
                    toast("Could not parse subtitle file")
                } else {
                    _externalCues.value = cues
                    _config.update { it.copy(externalSubName = name) }
                    toast("Loaded $name (${cues.size} lines)")
                }
            } catch (t: Throwable) {
                toast("Subtitle load failed: ${t.message}")
            }
        }
    }

    fun clearExternalSubtitle() {
        clearExternalSubtitleInternal()
        toast("External subtitle removed")
    }

    private fun clearExternalSubtitleInternal() {
        _externalCues.value = emptyList()
        _config.update { it.copy(externalSubName = null) }
    }

    // ----------------------------------------------------------- position

    private fun startTicker() {
        val runnable = object : Runnable {
            override fun run() {
                if (released) return
                val c = requireController()
                if (c != null) {
                    _playback.update {
                        it.copy(
                            positionMs = c.currentPosition,
                            durationMs = c.duration.coerceAtLeast(0),
                            isPlaying = c.isPlaying,
                            state = c.playbackState,
                            currentIndex = c.currentMediaItemIndex
                        )
                    }
                    // Persist resume position every ~5s while playing.
                    if (c.isPlaying) {
                        val now = System.currentTimeMillis()
                        if (now - savedPositionSinceTick >= 5000) {
                            savedPositionSinceTick = now
                            savePositionNow()
                        }
                    }
                }
                handler.postDelayed(this, 500)
            }
        }
        handler.post(runnable)
    }

    fun savePositionNow() {
        val c = requireController() ?: return
        val video = videos.getOrNull(c.currentMediaItemIndex) ?: return
        val pos = c.currentPosition
        val dur = c.duration
        if (dur > 0 && pos >= dur - 3000) {
            // Finished: clear resume point by storing 0.
            viewModelScope.launch { settings.savePosition(video.id.toString(), 0) }
            return
        }
        viewModelScope.launch { settings.savePosition(video.id.toString(), pos) }
    }

    override fun onCleared() {
        // viewModelScope is already cancelled here, so persist synchronously.
        try {
            val c = controllerFuture?.let {
                try {
                    it.get()
                } catch (_: Throwable) {
                    null
                }
            }
            val video = videos.getOrNull(c?.currentMediaItemIndex ?: -1)
            if (c != null && video != null) {
                val pos = c.currentPosition
                val dur = c.duration
                val value = if (dur > 0 && pos >= dur - 3000) 0L else pos
                kotlinx.coroutines.runBlocking {
                    settings.savePosition(video.id.toString(), value)
                }
                if (!_config.value.backgroundPlay) {
                    c.stop()
                    app.container.isPlaying.value = false
                }
            }
        } catch (_: Throwable) {
        }
        released = true
        handler.removeCallbacksAndMessages(null)
        _player.value = null
        val c = controllerFuture?.let {
            try {
                it.get()
            } catch (_: Throwable) {
                null
            }
        }
        playerListener?.let { l -> c?.removeListener(l) }
        if (!_config.value.backgroundPlay) {
            c?.stop()
            app.container.isPlaying.value = false
        }
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        super.onCleared()
    }

    companion object {
        fun factory(videos: ArrayList<VideoItem>, startIndex: Int): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as XPlayerApp
                    PlayerViewModel(app, videos, startIndex)
                }
            }
    }
}
