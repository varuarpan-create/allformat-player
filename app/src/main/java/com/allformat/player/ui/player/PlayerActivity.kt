package com.allformat.player.ui.player

import android.app.PictureInPictureParams
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.Player
import com.allformat.player.R
import com.allformat.player.domain.model.VideoItem
import com.allformat.player.ui.theme.XPlayerTheme
import kotlinx.coroutines.launch

class PlayerActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_VIDEOS = "videos"
        private const val EXTRA_START_INDEX = "start_index"
        private const val ACTION_TOGGLE_PLAY = "com.allformat.player.ACTION_TOGGLE_PLAY"
        private const val PIP_ACTION_REQUEST = 1001

        fun start(
            context: android.content.Context,
            videos: ArrayList<VideoItem>,
            startIndex: Int
        ) {
            context.startActivity(
                Intent(context, PlayerActivity::class.java).apply {
                    putExtra(EXTRA_VIDEOS, videos)
                    putExtra(EXTRA_START_INDEX, startIndex)
                }
            )
        }
    }

    private lateinit var viewModel: PlayerViewModel

    private val subtitlePicker =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                val name = contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
                } ?: "subtitle.srt"
                // Persist read permission for the session.
                runCatching {
                    contentResolver.takePersistableUriPermission(
                        uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
                viewModel.loadExternalSubtitle(uri, name)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val videos: ArrayList<VideoItem> = runCatching {
            @Suppress("DEPRECATION")
            intent.getParcelableArrayListExtra<VideoItem>(EXTRA_VIDEOS) ?: arrayListOf()
        }.getOrDefault(arrayListOf())
        val startIndex = intent.getIntExtra(EXTRA_START_INDEX, 0)

        if (videos.isEmpty()) {
            finish()
            return
        }

        viewModel = ViewModelProvider(
            this,
            PlayerViewModel.factory(videos, startIndex)
        )[PlayerViewModel::class.java]

        // Immersive fullscreen
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.hide(WindowInsetsCompat.Type.systemBars())
        insetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

        setContent {
            XPlayerTheme(darkTheme = true) {
                PlayerScreen(
                    activity = this,
                    viewModel = viewModel,
                    onBack = { finish() },
                    onPickSubtitle = {
                        subtitlePicker.launch(arrayOf("*/*"))
                    }
                )
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finish()
            }
        })

        // Apply rotation preference from settings.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.config.collect { cfg ->
                        requestedOrientation = if (cfg.rotationLocked) {
                            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LOCKED
                        } else {
                            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR
                        }
                    }
                }
                launch {
                    // Refresh PiP transport actions while in PiP.
                    viewModel.playback.collect {
                        if (isInPictureInPictureMode) updatePipParams()
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ACTION_TOGGLE_PLAY) {
            viewModel.togglePlayPause()
            if (isInPictureInPictureMode) updatePipParams()
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val cfg = viewModel.config.value
        if (cfg.pipEnabled && viewModel.playback.value.isPlaying && !isInPictureInPictureMode) {
            enterPip()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        if (isInPictureInPictureMode) {
            viewModel.hideControls()
        } else {
            viewModel.showControls()
        }
    }

    override fun onStop() {
        super.onStop()
        // Background play disabled -> pause when leaving the screen.
        if (!viewModel.config.value.backgroundPlay && !isFinishing) {
            requireControllerPause()
        }
        viewModel.savePositionNow()
    }

    private fun requireControllerPause() {
        viewModel.pausePlayback()
    }

    // ------------------------------------------------------------------ PiP

    fun enterPip() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        try {
            enterPictureInPictureMode(buildPipParams())
        } catch (_: Throwable) {
            // Some devices refuse PiP (e.g. multi-window restrictions).
        }
    }

    private fun updatePipParams() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !isInPictureInPictureMode) return
        try {
            setPictureInPictureParams(buildPipParams())
        } catch (_: Throwable) {
        }
    }

    private fun buildPipParams(): PictureInPictureParams {
        val playback = viewModel.playback.value
        val w = playback.videoWidth
        val h = playback.videoHeight
        val ratio = if (w > 0 && h > 0) {
            Rational(w, h).also {
                // Keep within PiP's supported range.
                val value = it.toFloat()
                if (value < 0.42f) Rational(9, 21)
                else if (value > 2.4f) Rational(24, 10)
                else it
            }
        } else {
            Rational(16, 9)
        }

        val playing = playback.isPlaying
        val action = android.app.RemoteAction(
            android.graphics.drawable.Icon.createWithResource(
                this,
                if (playing) android.R.drawable.ic_media_pause
                else android.R.drawable.ic_media_play
            ),
            if (playing) "Pause" else "Play",
            if (playing) "Pause" else "Play",
            android.app.PendingIntent.getActivity(
                this,
                PIP_ACTION_REQUEST,
                Intent(this, PlayerActivity::class.java).setAction(ACTION_TOGGLE_PLAY),
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or
                    android.app.PendingIntent.FLAG_IMMUTABLE
            )
        )

        return PictureInPictureParams.Builder()
            .setAspectRatio(ratio)
            .setActions(listOf(action))
            .build()
    }
}
