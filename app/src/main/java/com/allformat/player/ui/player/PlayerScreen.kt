package com.allformat.player.ui.player

import android.app.Activity
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.ui.SubtitleView
import com.allformat.player.util.TimeUtils
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class PlayerDialog { SPEED, SUBTITLES, AUDIO }

@Composable
fun PlayerScreen(
    activity: PlayerActivity,
    viewModel: PlayerViewModel,
    onBack: () -> Unit,
    onPickSubtitle: () -> Unit
) {
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val config by viewModel.config.collectAsStateWithLifecycle()
    val tracks by viewModel.tracks.collectAsStateWithLifecycle()
    val scrub by viewModel.scrubPosition.collectAsStateWithLifecycle()
    val toast by viewModel.toast.collectAsStateWithLifecycle()
    val player by viewModel.player.collectAsStateWithLifecycle()

    val scope = rememberCoroutineScope()
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    val zoomHolder = remember { floatArrayOf(1f) }
    var indicator by remember { mutableStateOf<GestureIndicator?>(null) }
    var dialog by remember { mutableStateOf<PlayerDialog?>(null) }
    var subtitleView by remember { mutableStateOf<SubtitleView?>(null) }

    // Reset zoom/pan when aspect mode changes.
    LaunchedEffect(config.aspectMode) {
        zoom = 1f
        pan = Offset.Zero
        zoomHolder[0] = 1f
    }

    // Auto-hide controls while playing.
    LaunchedEffect(config.controlsVisible, playback.isPlaying, config.locked) {
        if (config.controlsVisible && playback.isPlaying && !config.locked) {
            delay(4500)
            viewModel.hideControls()
        }
    }

    // Toast auto-dismiss.
    LaunchedEffect(toast) {
        if (toast != null) {
            delay(2200)
            viewModel.clearToast()
        }
    }

    // Gesture indicator auto-dismiss for seek/flash indicators.
    LaunchedEffect(indicator) {
        val ind = indicator ?: return@LaunchedEffect
        if (ind.type == IndicatorType.SEEK) {
            delay(1600)
            if (indicator == ind) indicator = null
        }
    }

    // Screen stays on while playing.
    DisposableEffect(playback.isPlaying) {
        val window = activity.window
        if (playback.isPlaying) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    // Subtitle renderer (owns embedded + external subtitle rendering).
    val renderer = remember(player, subtitleView) {
        val p = player
        val sv = subtitleView
        if (p != null && sv != null) {
            SubtitleRenderer(
                player = p,
                subtitleView = sv,
                externalCuesProvider = { viewModel.externalCues.value },
                externalActiveProvider = { viewModel.config.value.externalSubName != null },
                delayMsProvider = { viewModel.config.value.subtitleDelayMs }
            )
        } else null
    }
    DisposableEffect(renderer) {
        onDispose { renderer?.detach() }
    }

    // Gesture actions (providers read StateFlow values -> always fresh).
    val gestureActions = remember(activity, viewModel) {
        PlayerGestureActions(
            context = activity,
            playerProvider = { viewModel.playerOrNull() },
            lockedProvider = { viewModel.config.value.locked },
            onSingleTap = { viewModel.toggleControls() },
            onDoubleTapSeek = { delta ->
                viewModel.seekBy(delta)
                indicator = GestureIndicator(
                    type = IndicatorType.SEEK,
                    text = if (delta > 0) "+10s" else "-10s",
                    progress = 0f,
                    deltaText = null
                )
            },
            onSeekStart = { viewModel.beginScrub() },
            onSeekUpdate = { preview, _, duration ->
                viewModel.updateScrub(preview)
                indicator = GestureIndicator(
                    type = IndicatorType.SEEK,
                    text = TimeUtils.formatDuration(preview),
                    progress = if (duration > 0) preview.toFloat() / duration else 0f,
                    deltaText = null
                )
            },
            onSeekEnd = { preview ->
                viewModel.updateScrub(preview)
                viewModel.endScrub()
                indicator = null
            },
            onZoomUpdate = { newZoom, panDelta ->
                zoom = newZoom
                pan = pan + panDelta
                zoomHolder[0] = newZoom
            },
            onIndicator = { indicator = it },
            zoomProvider = { zoomHolder[0] }
        )
    }

    // Layout spec for the video frame.
    val spec = remember(
        config.aspectMode,
        playback.videoWidth,
        playback.videoHeight,
        playback.rotationDegrees,
        containerSize,
        zoom,
        pan
    ) {
        computeVideoLayout(
            mode = config.aspectMode,
            videoWidth = playback.videoWidth,
            videoHeight = playback.videoHeight,
            unappliedRotation = playback.rotationDegrees,
            containerWidth = containerSize.width,
            containerHeight = containerSize.height,
            zoom = zoom,
            panX = pan.x,
            panY = pan.y
        )
    }

    val callbacks = remember(viewModel, activity) {
        ControlsCallbacks(
            onBack = onBack,
            onPlayPause = viewModel::togglePlayPause,
            onNext = viewModel::next,
            onPrev = viewModel::prev,
            onRewind = { viewModel.seekBy(-10_000) },
            onForward = { viewModel.seekBy(10_000) },
            onSeek = viewModel::seekTo,
            onScrubUpdate = viewModel::updateScrub,
            onScrubEnd = viewModel::endScrub,
            onSpeed = { dialog = PlayerDialog.SPEED },
            onAspect = viewModel::cycleAspect,
            onSubtitles = { dialog = PlayerDialog.SUBTITLES },
            onAudio = { dialog = PlayerDialog.AUDIO },
            onPip = { activity.enterPip() },
            onToggleBackground = viewModel::toggleBackgroundPlay,
            onToggleNight = viewModel::toggleNightMode,
            onToggleLock = viewModel::toggleLock,
            onToggleRotation = viewModel::toggleRotationLock
        )
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { containerSize = it }
    ) {
        // ------------------------------------------------------------- video
        PlayerSurface(
            player = player,
            spec = spec,
            onSubtitleViewReady = { subtitleView = it }
        )

        // Night-mode dimmer (above video, below controls).
        if (config.nightMode) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable(enabled = false) { }
            )
        }

        // ------------------------------------------------------------ gestures
        Box(
            Modifier
                .fillMaxSize()
                .playerGestures(gestureActions)
        )

        // --------------------------------------------------------- indicators
        indicator?.let { ind ->
            when (ind.type) {
                IndicatorType.SEEK -> Box(
                    Modifier
                        .align(Alignment.Center)
                        .background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 18.dp, vertical = 12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.FastForward,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(ind.text, color = Color.White, style = MaterialTheme.typography.titleMedium)
                    }
                }

                IndicatorType.VOLUME, IndicatorType.BRIGHTNESS -> {
                    val alignment =
                        if (ind.type == IndicatorType.VOLUME) Alignment.TopEnd else Alignment.TopStart
                    Box(
                        Modifier
                            .align(alignment)
                            .padding(top = 96.dp, start = 24.dp, end = 24.dp)
                            .background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (ind.type == IndicatorType.VOLUME) {
                                    Icons.Default.VolumeUp
                                } else {
                                    Icons.Default.Brightness6
                                },
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                ind.text,
                                color = Color.White,
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        // progress bar under the label
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                                .height(3.dp)
                                .background(Color.White.copy(alpha = 0.25f), RoundedCornerShape(2.dp))
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth(ind.progress.coerceIn(0f, 1f))
                                    .height(3.dp)
                                    .background(Color.White, RoundedCornerShape(2.dp))
                            )
                        }
                    }
                }
            }
        }

        // ----------------------------------------------------------- toast
        AnimatedVisibility(
            visible = toast != null || playback.error != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 140.dp)
        ) {
            Text(
                text = playback.error ?: toast ?: "",
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.8f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }

        // Loading spinner
        if (!playback.connected) {
            CircularProgressIndicator(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(48.dp),
                color = Color.White
            )
        }

        // --------------------------------------------------------- controls
        PlayerControls(
            visible = config.controlsVisible,
            locked = config.locked,
            title = viewModel.title,
            isPlaying = playback.isPlaying,
            positionMs = playback.positionMs,
            scrubMs = scrub,
            durationMs = playback.durationMs,
            speed = config.speed,
            aspectLabel = config.aspectMode.label,
            backgroundPlay = config.backgroundPlay,
            nightMode = config.nightMode,
            rotationLocked = config.rotationLocked,
            callbacks = callbacks
        )

        // Error auto-clear
        LaunchedEffect(playback.error) {
            if (playback.error != null) {
                delay(4000)
                viewModel.clearError()
            }
        }
    }

    // ------------------------------------------------------------- dialogs
    when (dialog) {
        PlayerDialog.SPEED -> SpeedDialog(
            current = config.speed,
            onSelect = { viewModel.setSpeed(it); dialog = null },
            onDismiss = { dialog = null }
        )

        PlayerDialog.SUBTITLES -> SubtitlesDialog(
            subtitleDelayMs = config.subtitleDelayMs,
            externalName = config.externalSubName,
            textTracks = tracks.textTracks,
            onDelayChange = viewModel::setSubtitleDelay,
            onPickExternal = {
                dialog = null
                onPickSubtitle()
            },
            onRemoveExternal = {
                viewModel.clearExternalSubtitle()
                dialog = null
            },
            onSelectTrack = { g, t -> viewModel.selectSubtitle(g, t); dialog = null },
            onDisable = { viewModel.disableSubtitles(); dialog = null },
            onDismiss = { dialog = null }
        )

        PlayerDialog.AUDIO -> AudioDialog(
            audioTracks = tracks.audioTracks,
            onSelect = { g, t -> viewModel.selectAudio(g, t); dialog = null },
            onDismiss = { dialog = null }
        )

        null -> Unit
    }
}

// ---------------------------------------------------------------- dialogs

@Composable
private fun SpeedDialog(
    current: Float,
    onSelect: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Playback speed") },
        text = {
            Column {
                speeds.forEach { s ->
                    Text(
                        text = String.format(java.util.Locale.US, "%.2fx", s).trimEnd('0').trimEnd('.'),
                        color = if (s == current) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(s) }
                            .padding(vertical = 10.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun SubtitlesDialog(
    subtitleDelayMs: Long,
    externalName: String?,
    textTracks: List<TrackOption>,
    onDelayChange: (Long) -> Unit,
    onPickExternal: () -> Unit,
    onRemoveExternal: () -> Unit,
    onSelectTrack: (Int, Int) -> Unit,
    onDisable: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Subtitles") },
        text = {
            Column(Modifier.fillMaxWidth()) {
                // Delay slider
                Text(
                    "Sync: ${if (subtitleDelayMs >= 0) "+" else ""}${subtitleDelayMs / 1000.0}s",
                    style = MaterialTheme.typography.labelLarge
                )
                Slider(
                    value = subtitleDelayMs.toFloat(),
                    onValueChange = { onDelayChange(it.toLong()) },
                    valueRange = -10_000f..30_000f
                )
                Spacer(Modifier.height(8.dp))

                // External subtitle
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        externalName ?: "External file (.srt / .vtt)",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    if (externalName != null) {
                        TextButton(onClick = onRemoveExternal) { Text("Remove") }
                    } else {
                        TextButton(onClick = onPickExternal) { Text("Load…") }
                    }
                }

                Spacer(Modifier.height(4.dp))
                Text("Embedded tracks", style = MaterialTheme.typography.labelLarge)
                if (textTracks.isEmpty()) {
                    Text(
                        "None found",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    textTracks.forEach { t ->
                        Text(
                            text = if (t.selected) "● ${t.label}" else t.label,
                            color = if (t.selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectTrack(t.groupIndex, t.trackIndex) }
                                .padding(vertical = 8.dp)
                        )
                    }
                }
                Text(
                    "Off",
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onDisable() }
                        .padding(vertical = 8.dp)
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun AudioDialog(
    audioTracks: List<TrackOption>,
    onSelect: (Int, Int) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Audio track") },
        text = {
            Column {
                if (audioTracks.isEmpty()) {
                    Text("Single audio track", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    audioTracks.forEach { t ->
                        Text(
                            text = if (t.selected) "● ${t.label}" else t.label,
                            color = if (t.selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(t.groupIndex, t.trackIndex) }
                                .padding(vertical = 10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
