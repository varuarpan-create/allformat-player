package com.allformat.player.ui.player

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.media3.common.Player
import kotlin.math.abs
import kotlin.math.roundToInt

enum class GestureSide { LEFT, RIGHT }

enum class IndicatorType { SEEK, VOLUME, BRIGHTNESS }

data class GestureIndicator(
    val type: IndicatorType,
    val text: String,
    val progress: Float, // 0..1
    val deltaText: String? = null
)

/**
 * One gesture surface handling:
 *  - single tap  -> toggle controls (or unlock overlay when locked)
 *  - double tap  -> seek -10s / +10s (left / right half)
 *  - horizontal  -> seek with live preview
 *  - vertical    -> brightness (left half) / volume (right half)
 *  - pinch       -> zoom + two-finger pan
 */
class PlayerGestureActions(
    private val context: Context,
    private val playerProvider: () -> Player?,
    private val lockedProvider: () -> Boolean,
    private val onSingleTap: () -> Unit,
    private val onDoubleTapSeek: (deltaMs: Long) -> Unit,
    private val onSeekStart: () -> Unit,
    private val onSeekUpdate: (previewMs: Long, deltaMs: Long, durationMs: Long) -> Unit,
    private val onSeekEnd: (previewMs: Long) -> Unit,
    private val onZoomUpdate: (zoom: Float, panDelta: Offset) -> Unit,
    private val onIndicator: (GestureIndicator?) -> Unit,
    private val zoomProvider: () -> Float = { 1f }
) {

    private val handler = Handler(Looper.getMainLooper())
    private var pendingSingleTap: Runnable? = null

    private val audioManager: AudioManager
        get() = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val activity: Activity?
        get() = context as? Activity

    /** Cancels a pending single tap; returns true when one was pending (2nd tap of a double). */
    private fun cancelPendingTap(): Boolean {
        val p = pendingSingleTap ?: return false
        handler.removeCallbacks(p)
        pendingSingleTap = null
        return true
    }

    private fun scheduleSingleTap() {
        val runnable = Runnable {
            pendingSingleTap = null
            onSingleTap()
        }
        pendingSingleTap = runnable
        handler.postDelayed(runnable, 350)
    }

    fun dispose() {
        cancelPendingTap()
    }

    // ------------------------------------------------------------ internals

    private var gestureWidth = 1f
    private var gestureHeight = 1f

    private enum class Mode { PENDING, SEEK, ADJUST, ZOOM }

    suspend fun PointerInputScope.gestureLoop() {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            gestureWidth = size.width.toFloat().coerceAtLeast(1f)
            gestureHeight = size.height.toFloat().coerceAtLeast(1f)

            // A finger down while a single tap is still pending => candidate double tap.
            val doubleCandidate = cancelPendingTap()

            var mode = Mode.PENDING
            var lastX = down.position.x
            var lastY = down.position.y
            var totalDx = 0f
            var totalDy = 0f
            val downTime = android.os.SystemClock.uptimeMillis()

            var seekBase = 0L
            var seekDuration = 0L

            var side = GestureSide.RIGHT
            var startVolume = 0
            var maxVolume = 1
            var startBrightness = 0.5f

            var zoomBase = 1f
            var lastSpan = 0f
            var lastCentroid = Offset.Zero

            val locked = lockedProvider()

            fun currentSeekPreview(): Long {
                val msPerPx = if (seekDuration > 0) {
                    (seekDuration / (10f * gestureWidth)).coerceIn(20f, 3000f)
                } else 200f
                val deltaMs = (-totalDx * msPerPx).toLong()
                return (seekBase + deltaMs).coerceIn(
                    0L,
                    if (seekDuration > 0) seekDuration else Long.MAX_VALUE
                )
            }

            while (true) {
                val event = awaitPointerEvent()
                val pressed = event.changes.filter { it.pressed }
                if (pressed.isEmpty()) break

                if (pressed.size >= 2 && !locked) {
                    // -------------------- pinch zoom + two-finger pan --------------------
                    val c = Offset(
                        (pressed[0].position.x + pressed[1].position.x) / 2f,
                        (pressed[0].position.y + pressed[1].position.y) / 2f
                    )
                    val span = (pressed[0].position - pressed[1].position).getDistance()
                    if (mode != Mode.ZOOM) {
                        if (mode == Mode.SEEK) {
                            onSeekEnd(currentSeekPreview())
                        }
                        mode = Mode.ZOOM
                        zoomBase = zoomProvider()
                        lastSpan = span
                        lastCentroid = c
                    } else if (lastSpan > 1f) {
                        val factor = span / lastSpan
                        val newZoom = (zoomBase * factor).coerceIn(1f, 5f)
                        zoomBase = newZoom
                        lastSpan = span
                        val panDelta = c - lastCentroid
                        lastCentroid = c
                        onZoomUpdate(newZoom, panDelta)
                    }
                    pressed.forEach { it.consume() }
                    continue
                }

                val change = pressed.first()
                val dx = change.position.x - lastX
                val dy = change.position.y - lastY
                totalDx += dx
                totalDy += dy
                lastX = change.position.x
                lastY = change.position.y

                when (mode) {
                    Mode.PENDING -> {
                        val slop = viewConfiguration.touchSlop
                        if (abs(totalDx) > slop || abs(totalDy) > slop) {
                            if (locked) {
                                // Drags are ignored while locked; taps still work.
                                change.consume()
                                continue
                            }
                            mode = if (abs(totalDx) > abs(totalDy)) Mode.SEEK else Mode.ADJUST
                            if (mode == Mode.SEEK) {
                                val p = playerProvider()
                                seekBase = p?.currentPosition ?: 0L
                                seekDuration = p?.duration?.coerceAtLeast(0) ?: 0L
                                onSeekStart()
                            } else {
                                side = if (down.position.x < gestureWidth / 2f) {
                                    GestureSide.LEFT
                                } else {
                                    GestureSide.RIGHT
                                }
                                if (side == GestureSide.LEFT) {
                                    startBrightness = currentBrightness()
                                } else {
                                    startVolume = audioManager.getStreamVolume(
                                        AudioManager.STREAM_MUSIC
                                    )
                                    maxVolume = audioManager.getStreamMaxVolume(
                                        AudioManager.STREAM_MUSIC
                                    )
                                }
                            }
                        }
                    }

                    Mode.SEEK -> {
                        onSeekUpdate(
                            currentSeekPreview(),
                            currentSeekPreview() - seekBase,
                            seekDuration
                        )
                        change.consume()
                    }

                    Mode.ADJUST -> {
                        val fraction = (-totalDy / gestureHeight).coerceIn(-1f, 1f)
                        if (side == GestureSide.LEFT) {
                            val b = (startBrightness + fraction).coerceIn(0.02f, 1f)
                            setBrightness(b)
                            onIndicator(
                                GestureIndicator(
                                    IndicatorType.BRIGHTNESS,
                                    "${(b * 100).roundToInt()}%",
                                    b
                                )
                            )
                        } else {
                            val vol = (startVolume + fraction * maxVolume)
                                .roundToInt().coerceIn(0, maxVolume)
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, vol, 0)
                            onIndicator(
                                GestureIndicator(
                                    IndicatorType.VOLUME,
                                    "$vol/$maxVolume",
                                    if (maxVolume > 0) vol / maxVolume.toFloat() else 0f
                                )
                            )
                        }
                        change.consume()
                    }

                    Mode.ZOOM -> continue
                }
            }

            // --------------------------- gesture ended ---------------------------
            when (mode) {
                Mode.PENDING -> {
                    val moved = abs(totalDx) + abs(totalDy)
                    val elapsed = android.os.SystemClock.uptimeMillis() - downTime
                    if (moved < viewConfiguration.touchSlop * 2 && elapsed < 500) {
                        if (doubleCandidate) {
                            val delta = if (lastX < gestureWidth / 2f) -10_000L else 10_000L
                            onDoubleTapSeek(delta)
                        } else {
                            scheduleSingleTap()
                        }
                    }
                }

                Mode.SEEK -> onSeekEnd(currentSeekPreview())

                Mode.ADJUST -> onIndicator(null)

                Mode.ZOOM -> Unit
            }
        }
    }

    private fun currentBrightness(): Float {
        val act = activity ?: return 0.5f
        val current = act.window.attributes.screenBrightness
        return if (current >= 0f) {
            current
        } else {
            try {
                Settings.System.getInt(
                    act.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS
                ) / 255f
            } catch (_: Throwable) {
                0.5f
            }
        }
    }

    private fun setBrightness(value: Float) {
        val act = activity ?: return
        val params = act.window.attributes
        params.screenBrightness = value
        act.window.attributes = params
        act.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}

/** Convenience modifier wiring the gesture loop. */
fun Modifier.playerGestures(actions: PlayerGestureActions): Modifier =
    this.pointerInput(actions) {
        with(actions) { gestureLoop() }
    }
