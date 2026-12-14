package io.github.sophanitkeo.editingapp.media

import android.os.Handler
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.Player

/**
 * Draws a paused player's frame again, for effects that changed what they draw: a new look, framing or transition, or
 * a picture-in-picture layer in a new place. Effects and the compositor take those as each frame comes through them,
 * so the frame has to come through again: [redraw] brings it, by default with a seek (see [seekAwayAndBack]).
 *
 * While a finger or a slider keeps changing things, redraws follow one another as fast as their frames come: each
 * waits for the last one's frame to show, or for [timeoutMs] if it never does, and starts at least [intervalMs] after
 * it. The last change always gets a redraw of its own.
 *
 * Use from the main thread only.
 *
 * @param onWaitingChanged called when [isWaiting] changes.
 * @param redraw brings the frame through again. It may show it on a new player, which it then has this [follow].
 */
internal class PausedRedraw(
    private val handler: Handler,
    private val onWaitingChanged: () -> Unit = {},
    private val intervalMs: Long = INTERVAL_MS,
    private val timeoutMs: Long = TIMEOUT_MS,
    private val redraw: (Player) -> Unit = ::seekAwayAndBack,
) {
    private var player: Player? = null
    private var lastStartMs = Long.MIN_VALUE / 2
    private var again = false
    private val start = Runnable { startNow() }
    private val giveUp = Runnable { frameShown() }

    private val listener = object : Player.Listener {
        override fun onRenderedFirstFrame() = frameShown()
    }

    /** A redraw has started, and the frame it brings hasn't shown yet. */
    var isWaiting: Boolean = false
        private set(value) {
            if (field == value) return
            field = value
            onWaitingChanged()
        }

    /** Redraws [player]'s frames from now on, and no longer the last player's: what was asked of that one is dropped. */
    fun attach(player: Player?) {
        cancel()
        follow(player)
    }

    /**
     * Waits for [player]'s frames from now on, in place of the last player's, keeping the redraw going: for a redraw
     * that shows the frame on a new player.
     */
    fun follow(player: Player?) {
        if (player === this.player) return
        this.player?.removeListener(listener)
        this.player = player
        player?.addListener(listener)
    }

    /**
     * Draws the paused frame again: soon, or once the last redraw's frame has shown and [intervalMs] have gone by since
     * it started. Playback draws new frames anyway, so while playing this does nothing.
     */
    fun request() {
        val player = player ?: return
        if (player.isPlaying) return
        if (isWaiting) {
            again = true
            return
        }
        handler.removeCallbacks(start)
        // Never straight away: whatever asked finishes first, and whatever it does next (such as play) can cancel this.
        handler.postDelayed(start, (lastStartMs + intervalMs - SystemClock.uptimeMillis()).coerceAtLeast(0))
    }

    /** Forgets the redraws asked for and the frame waited for: what comes next, such as playback, draws anew anyway. */
    fun cancel() {
        handler.removeCallbacks(start)
        handler.removeCallbacks(giveUp)
        again = false
        isWaiting = false
    }

    private fun startNow() {
        val player = player ?: return
        if (player.isPlaying || player.playbackState == Player.STATE_IDLE) return
        lastStartMs = SystemClock.uptimeMillis()
        again = false
        isWaiting = true
        handler.postDelayed(giveUp, timeoutMs)
        redraw(player)
    }

    private fun frameShown() {
        if (!isWaiting) return
        handler.removeCallbacks(giveUp)
        isWaiting = false
        if (again) {
            again = false
            request()
        }
    }

    companion object {
        /** A redraw at most this often: often enough to follow a finger, rarely enough for the decoders to keep up. */
        const val INTERVAL_MS: Long = 100L

        /** How long a redraw's frame is waited for before the next redraw may start without it. */
        const val TIMEOUT_MS: Long = 1_000L

        /**
         * Brings [player]'s paused frame through again, the same frame. ExoPlayer skips a seek to where it already is,
         * and so do the players a composition plays on: this seeks a millisecond away and straight back.
         */
        fun seekAwayAndBack(player: Player) {
            val at = player.currentPosition
            player.seekTo(awayFrom(at, player.duration))
            player.seekTo(at)
        }

        /**
         * Where a redraw seeks first, a millisecond from [positionMs]: ahead, so a playhead at the start of a clip
         * stays in that clip; back at the very end of a video [durationMs] long.
         */
        fun awayFrom(positionMs: Long, durationMs: Long): Long {
            val atEnd = durationMs != C.TIME_UNSET && positionMs + 1 >= durationMs
            return if (atEnd) (positionMs - 1).coerceAtLeast(0) else positionMs + 1
        }
    }
}
