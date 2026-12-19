package com.allformat.player.ui.player

import android.view.Gravity
import android.view.TextureView
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.ui.SubtitleView

/**
 * Video surface: a FrameLayout containing
 *   - TextureView   (video output, transformable for zoom/pan/rotation)
 *   - SubtitleView  (managed by SubtitleRenderer)
 * The frame is positioned by [spec]; controls live in Compose above this view.
 */
@Composable
fun PlayerSurface(
    player: Player?,
    spec: VideoLayoutSpec?,
    onSubtitleViewReady: (SubtitleView) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val subtitleRef = remember { arrayOfNulls<SubtitleView>(1) }

    AndroidView(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
        factory = { ctx ->
            FrameLayout(ctx).apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )

                val textureView = TextureView(ctx)
                addView(
                    textureView,
                    FrameLayout.LayoutParams(0, 0, Gravity.CENTER)
                )

                val subtitleView = SubtitleView(ctx).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                }
                addView(subtitleView)
                subtitleRef[0] = subtitleView
                onSubtitleViewReady(subtitleView)
            }
        },
        update = { frame ->
            val textureView = frame.getChildAt(0) as TextureView
            val subtitleView = frame.getChildAt(1) as? SubtitleView

            // Attach / detach video output
            if (player != null && textureView.tag !== player) {
                textureView.tag = player
                player.setVideoTextureView(textureView)
            }

            if (spec != null) {
                textureView.visibility = android.view.View.VISIBLE
                val lp = textureView.layoutParams as FrameLayout.LayoutParams
                if (lp.width != spec.viewWidth || lp.height != spec.viewHeight) {
                    lp.width = spec.viewWidth
                    lp.height = spec.viewHeight
                    lp.gravity = Gravity.CENTER
                    textureView.layoutParams = lp
                }
                textureView.rotation = spec.rotationDegrees
                textureView.translationX = spec.translationX
                textureView.translationY = spec.translationY
            } else {
                textureView.visibility = android.view.View.INVISIBLE
            }

            subtitleView?.visibility = android.view.View.VISIBLE
        },
        onRelease = { frame ->
            val textureView = frame.getChildAt(0) as? TextureView
            val p = textureView?.tag as? Player
            p?.setVideoTextureView(null)
            textureView?.tag = null
        }
    )
}
