package com.allformat.player.ui.player

import kotlin.math.max
import kotlin.math.min

enum class AspectMode(val label: String) {
    FIT("Fit"),
    FILL("Fill"),
    ZOOM("Zoom"),
    R16_9("16:9"),
    R4_3("4:3");

    fun next(): AspectMode = entries[(ordinal + 1) % entries.size]
}

/**
 * Layout instructions for the video TextureView.
 * [viewWidth]/[viewHeight] are in *buffer* space (the raw, unrotated frame box);
 * [translationX]/[translationY] move the rendered result in container space.
 */
data class VideoLayoutSpec(
    val viewWidth: Int,
    val viewHeight: Int,
    val rotationDegrees: Float,
    val translationX: Float,
    val translationY: Float
)

/**
 * Computes how the video frame should be laid out for the given aspect mode,
 * pinch-zoom and pan offsets. All the math is done in *visual* space (what the
 * user sees after rotation), then converted back to the buffer box.
 */
fun computeVideoLayout(
    mode: AspectMode,
    videoWidth: Int,
    videoHeight: Int,
    unappliedRotation: Int,
    containerWidth: Int,
    containerHeight: Int,
    zoom: Float,
    panX: Float,
    panY: Float
): VideoLayoutSpec? {
    if (videoWidth <= 0 || videoHeight <= 0 || containerWidth <= 0 || containerHeight <= 0) {
        return null
    }
    val rot = ((unappliedRotation % 360) + 360) % 360
    val swapped = rot == 90 || rot == 270

    // Visual size of the whole (unzoomed) frame.
    val visVW = if (swapped) videoHeight else videoWidth
    val visVH = if (swapped) videoWidth else videoHeight

    val cw = containerWidth.toFloat()
    val ch = containerHeight.toFloat()

    // Visual size of the rendered box (after mode + zoom).
    val (boxW, boxH) = when (mode) {
        AspectMode.FIT -> {
            val s = min(cw / visVW, ch / visVH) * zoom
            visVW * s to visVH * s
        }

        AspectMode.FILL -> {
            // Stretched to fill the container (zoom scales beyond it).
            cw * zoom to ch * zoom
        }

        AspectMode.ZOOM -> {
            val s = max(cw / visVW, ch / visVH) * zoom
            visVW * s to visVH * s
        }

        AspectMode.R16_9 -> {
            val s = coverScale(visVW, visVH, 16f / 9f, cw, ch) * zoom
            visVW * s to visVH * s
        }

        AspectMode.R4_3 -> {
            val s = coverScale(visVW, visVH, 4f / 3f, cw, ch) * zoom
            visVW * s to visVH * s
        }
    }

    // Clamp pan so the box can't be dragged off-screen.
    val maxTx = max(0f, (boxW - containerWidth) / 2f)
    val maxTy = max(0f, (boxH - containerHeight) / 2f)
    val tx = panX.coerceIn(-maxTx, maxTx)
    val ty = panY.coerceIn(-maxTy, maxTy)

    // Convert the visual box back to the raw buffer box (rotation swaps w/h).
    val (bufferW, bufferH) = if (swapped) {
        boxH.toInt().coerceAtLeast(1) to boxW.toInt().coerceAtLeast(1)
    } else {
        boxW.toInt().coerceAtLeast(1) to boxH.toInt().coerceAtLeast(1)
    }

    return VideoLayoutSpec(
        viewWidth = bufferW,
        viewHeight = bufferH,
        rotationDegrees = rot.toFloat(),
        translationX = tx,
        translationY = ty
    )
}

/** Scale needed so that the frame, cropped to [targetAR], covers the container. */
private fun coverScale(
    visW: Int,
    visH: Int,
    targetAR: Float,
    containerW: Float,
    containerH: Float
): Float {
    val contentAR = visW.toFloat() / visH.toFloat()
    val (cropW, cropH) = if (contentAR > targetAR) {
        (visH * targetAR) to visH.toFloat()
    } else {
        visW.toFloat() to (visW / targetAR)
    }
    return max(containerW / cropW, containerH / cropH)
}
