package io.github.sophanitkeo.editingapp.media

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.transformer.Composition
import androidx.media3.transformer.CompositionPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the preview is doing, for the play button and error messages. */
data class PreviewState(
    /** Frames are moving right now. */
    val isPlaying: Boolean = false,
    /** The user asked to play: true while waiting for the player too, which is what the play button should show. */
    val playWhenReady: Boolean = false,
    val isReady: Boolean = false,
    val hasEnded: Boolean = false,
    val error: PlaybackException? = null,
)

/**
 * The editor's live preview: Media3's [CompositionPlayer] playing the project. Each change to the project gives it
 * a new composition, and playback carries on from the same moment. Times are timeline microseconds.
 *
 * Use from the main thread only.
 */
@OptIn(UnstableApi::class, ExperimentalApi::class)
class PreviewController(context: Context) {

    // CompositionPlayer is marked experimental in Media3, which is why it needs the opt-in above.
    val player: CompositionPlayer = CompositionPlayer.Builder(context).build()

    private val _state = MutableStateFlow(PreviewState())
    val state: StateFlow<PreviewState> = _state.asStateFlow()

    private var hasComposition = false

    private val handler = Handler(Looper.getMainLooper())
    private var lastRedrawAtMs = 0L
    private val redrawNow = Runnable {
        lastRedrawAtMs = SystemClock.uptimeMillis()
        // Seeking to where it is makes the player decode the frame again and send it through the effects.
        if (hasComposition && !player.isPlaying) player.seekTo(player.currentPosition)
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            _state.value = PreviewState(
                isPlaying = player.isPlaying,
                playWhenReady = player.playWhenReady,
                isReady = player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_ENDED,
                hasEnded = player.playbackState == Player.STATE_ENDED,
                error = player.playerError,
            )
        }
    }

    init {
        player.addListener(listener)
    }

    /** The playhead, in timeline microseconds. */
    val positionUs: Long get() = Util.msToUs(player.currentPosition)

    /** Shows [composition], starting at [positionUs]. Keeps playing if it was playing. */
    fun show(composition: Composition, positionUs: Long) {
        player.setComposition(composition, Util.usToMs(positionUs.coerceAtLeast(0)))
        hasComposition = true
        // A new player, a stopped one and one that hit an error all wait for prepare(); prepare() clears the error.
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
    }

    /** Lets go of the decoders, keeping the last frame on screen. The next [show] starts them again. */
    fun stop() {
        if (hasComposition) player.stop()
    }

    fun play() {
        if (!hasComposition) return
        if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
        player.play()
    }

    fun pause() = player.pause()

    fun seekTo(positionUs: Long) {
        if (hasComposition) player.seekTo(Util.usToMs(positionUs.coerceAtLeast(0)))
    }

    /** Scrubbing mode trades exactness for speed while the user drags the timeline. */
    fun setScrubbing(scrubbing: Boolean) = player.setScrubbingModeEnabled(scrubbing)

    /**
     * Draws the paused frame again, for an effect that changed what it draws. While a slider moves this happens at
     * most every [REDRAW_INTERVAL_MS], and once more for the last change. Playback draws new frames anyway.
     */
    fun redraw() {
        if (!hasComposition || player.isPlaying) return
        handler.removeCallbacks(redrawNow)
        val waitMs = lastRedrawAtMs + REDRAW_INTERVAL_MS - SystemClock.uptimeMillis()
        if (waitMs <= 0) redrawNow.run() else handler.postDelayed(redrawNow, waitMs)
    }

    fun release() {
        handler.removeCallbacks(redrawNow)
        player.removeListener(listener)
        player.release()
        hasComposition = false
    }

    private companion object {
        /** A decode for each redraw: often enough to follow a finger, rarely enough to keep up. */
        const val REDRAW_INTERVAL_MS = 100L
    }
}
