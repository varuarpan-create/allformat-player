package com.allformat.player.ui.player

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.PictureInPicture
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allformat.player.util.TimeUtils

data class ControlsCallbacks(
    val onBack: () -> Unit,
    val onPlayPause: () -> Unit,
    val onNext: () -> Unit,
    val onPrev: () -> Unit,
    val onRewind: () -> Unit,
    val onForward: () -> Unit,
    val onSeek: (Long) -> Unit,
    val onScrubUpdate: (Long) -> Unit,
    val onScrubEnd: () -> Unit,
    val onSpeed: () -> Unit,
    val onAspect: () -> Unit,
    val onSubtitles: () -> Unit,
    val onAudio: () -> Unit,
    val onPip: () -> Unit,
    val onToggleBackground: () -> Unit,
    val onToggleNight: () -> Unit,
    val onToggleLock: () -> Unit,
    val onToggleRotation: () -> Unit
)

@Composable
fun PlayerControls(
    visible: Boolean,
    locked: Boolean,
    title: String,
    isPlaying: Boolean,
    positionMs: Long,
    scrubMs: Long?,
    durationMs: Long,
    speed: Float,
    aspectLabel: String,
    backgroundPlay: Boolean,
    nightMode: Boolean,
    rotationLocked: Boolean,
    callbacks: ControlsCallbacks,
    modifier: Modifier = Modifier
) {
    Box(modifier.fillMaxSize()) {

        // ---------------------------------------------------------- locked UI
        AnimatedVisibility(
            visible = locked,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            Box(
                Modifier
                    .padding(end = 24.dp)
                    .size(56.dp)
                    .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                    .clickable { callbacks.onToggleLock() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Lock,
                    contentDescription = "Unlock",
                    tint = Color.White,
                    modifier = Modifier.size(28.dp)
                )
            }
        }

        // -------------------------------------------------------- full controls
        AnimatedVisibility(
            visible = visible && !locked,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(Modifier.fillMaxSize()) {
                // Top scrim + row
                Column(Modifier.align(Alignment.TopCenter)) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent)
                                )
                            )
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = callbacks.onBack) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    tint = Color.White
                                )
                            }
                            Text(
                                title,
                                color = Color.White,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 4.dp)
                            )
                            IconButton(onClick = callbacks.onPip) {
                                Icon(
                                    Icons.Default.PictureInPicture,
                                    contentDescription = "Picture in picture",
                                    tint = Color.White
                                )
                            }
                            IconButton(onClick = callbacks.onToggleBackground) {
                                Icon(
                                    Icons.Default.Cast,
                                    contentDescription = "Background play",
                                    tint = if (backgroundPlay) MaterialTheme.colorScheme.secondary
                                    else Color.White.copy(alpha = 0.5f)
                                )
                            }
                            IconButton(onClick = callbacks.onToggleNight) {
                                Icon(
                                    Icons.Default.NightsStay,
                                    contentDescription = "Night mode",
                                    tint = if (nightMode) MaterialTheme.colorScheme.secondary
                                    else Color.White
                                )
                            }
                            IconButton(onClick = callbacks.onToggleRotation) {
                                Icon(
                                    Icons.Default.SwapHoriz,
                                    contentDescription = "Auto-rotate",
                                    tint = if (rotationLocked) MaterialTheme.colorScheme.secondary
                                    else Color.White
                                )
                            }
                            IconButton(onClick = callbacks.onToggleLock) {
                                Icon(
                                    Icons.Default.LockOpen,
                                    contentDescription = "Lock",
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }

                // Center transport
                Row(
                    Modifier.align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = callbacks.onPrev) {
                        Icon(
                            Icons.Default.SkipPrevious,
                            contentDescription = "Previous",
                            tint = Color.White,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                    TransportButton(onClick = callbacks.onRewind) {
                        Icon(
                            Icons.Default.Replay10,
                            contentDescription = "Rewind 10s",
                            tint = Color.White,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    TransportButton(onClick = callbacks.onPlayPause) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = Color.Black,
                            modifier = Modifier.size(44.dp)
                        )
                    }
                    TransportButton(onClick = callbacks.onForward) {
                        Icon(
                            Icons.Default.Forward10,
                            contentDescription = "Forward 10s",
                            tint = Color.White,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    IconButton(onClick = callbacks.onNext) {
                        Icon(
                            Icons.Default.SkipNext,
                            contentDescription = "Next",
                            tint = Color.White,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                }

                // Bottom scrim + seek bar + actions
                Column(Modifier.align(Alignment.BottomCenter)) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                                )
                            )
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Column {
                            val shownPos = scrubMs ?: positionMs
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    TimeUtils.formatDuration(shownPos),
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.width(64.dp)
                                )
                                val dur = durationMs.toFloat().coerceAtLeast(1f)
                                Slider(
                                    value = shownPos.toFloat().coerceIn(0f, dur),
                                    onValueChange = { callbacks.onScrubUpdate(it.toLong()) },
                                    onValueChangeFinished = callbacks.onScrubEnd,
                                    valueRange = 0f..dur,
                                    colors = SliderDefaults.colors(
                                        thumbColor = MaterialTheme.colorScheme.primary,
                                        activeTrackColor = MaterialTheme.colorScheme.primary
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    TimeUtils.formatDuration(durationMs),
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.width(64.dp)
                                )
                            }
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ActionChip(
                                    text = String.format(java.util.Locale.US, "%.1fx", speed),
                                    onClick = callbacks.onSpeed
                                )
                                ActionChip(text = aspectLabel, onClick = callbacks.onAspect)
                                IconButton(onClick = callbacks.onSubtitles) {
                                    Icon(
                                        Icons.Default.Subtitles,
                                        contentDescription = "Subtitles",
                                        tint = Color.White
                                    )
                                }
                                IconButton(onClick = callbacks.onAudio) {
                                    Icon(
                                        Icons.Default.GraphicEq,
                                        contentDescription = "Audio track",
                                        tint = Color.White
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TransportButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier
            .size(64.dp)
            .background(Color.White.copy(alpha = 0.18f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun ActionChip(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .background(Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text,
            color = Color.White,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium
        )
    }
}
