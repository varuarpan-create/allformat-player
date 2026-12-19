package com.allformat.player.ui.player

import android.os.Handler
import android.os.Looper
import androidx.media3.common.Player
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.ui.SubtitleView
import com.allformat.player.domain.model.TimedCue

/**
 * Renders subtitles into a media3 SubtitleView with two sources:
 *
 *  1. External files (.srt / .vtt) parsed by SubtitleParser - full delay support.
 *  2. Embedded/soft tracks of the video - delay supported by shifting the
 *     CueGroup history (ExoPlayer dispatches groups at their natural time, so
 *     negative delay on embedded tracks is best-effort).
 *
 * Positive delay = subtitles appear LATER (sync adjustment to dialogue).
 */
class SubtitleRenderer(
    private val player: Player,
    private val subtitleView: SubtitleView,
    private val externalCuesProvider: () -> List<TimedCue>,
    private val externalActiveProvider: () -> Boolean,
    private val delayMsProvider: () -> Long
) : Player.Listener {

    private val handler = Handler(Looper.getMainLooper())
    private val embeddedHistory = ArrayDeque<CueGroup>()
    private var attached = true

    private val ticker = object : Runnable {
        override fun run() {
            if (!attached) return
            render()
            handler.postDelayed(this, 120)
        }
    }

    init {
        subtitleView.setUserDefaultStyle()
        subtitleView.setUserDefaultTextSize()
        player.addListener(this)
        handler.post(ticker)
    }

    override fun onCues(cueGroup: CueGroup) {
        if (!attached) return
        embeddedHistory.addLast(cueGroup)
        while (embeddedHistory.size > 400) embeddedHistory.removeFirst()
        render()
    }

    private fun render() {
        val delay = delayMsProvider()
        // target = position - delay  => delay>0 shows subs later
        val target = player.currentPosition - delay

        val cues: List<Cue> = if (externalActiveProvider()) {
            externalCuesProvider()
                .filter { target >= it.startMs && target < it.endMs }
                .map { Cue.Builder().setText(it.text).build() }
        } else {
            val active = embeddedHistory.lastOrNull { it.presentationTimeUs / 1000 <= target }
            active?.cues ?: emptyList()
        }

        subtitleView.setCues(cues)
    }

    fun detach() {
        attached = false
        handler.removeCallbacksAndMessages(null)
        runCatching { player.removeListener(this) }
        subtitleView.setCues(emptyList())
    }
}
