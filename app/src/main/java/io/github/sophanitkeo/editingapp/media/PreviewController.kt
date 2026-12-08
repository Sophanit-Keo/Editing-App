package io.github.sophanitkeo.editingapp.media

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.amr.AmrExtractor
import androidx.media3.extractor.ts.AdtsExtractor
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
    /** Why playback stopped, if it stopped on an error. */
    val problem: PreviewProblem? = null,
)

/** Why the preview stopped on an error, in terms people can act on. */
enum class PreviewProblem {
    /** A file couldn't be read: moved or deleted, or access to it was lost. */
    FILE,

    /** One of the clips is in a format, or at a size or frame rate, this phone can't play; or its file is damaged. */
    FORMAT,

    /** Anything else, such as another app taking the video decoder: trying again may help. */
    OTHER,
    ;

    companion object {
        /** The problem behind a [PlaybackException] with [errorCode]. */
        fun of(errorCode: Int): PreviewProblem = when (errorCode) {
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
            PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
            PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
            -> FILE
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            -> FORMAT
            else -> OTHER
        }
    }
}

/**
 * The editor's live preview: Media3's [CompositionPlayer] playing the project. Each change to the project gives it
 * a new composition, and playback carries on from the same moment. Times are timeline microseconds.
 *
 * Use from the main thread only.
 *
 * @param images decodes the stills of preview compositions (see [Purpose.PREVIEW]); without it, only video plays.
 */
@OptIn(UnstableApi::class, ExperimentalApi::class)
class PreviewController(context: Context, images: PreviewImages? = null) {

    // CompositionPlayer is marked experimental in Media3, which is why it needs the opt-in above.
    val player: CompositionPlayer = CompositionPlayer.Builder(context)
        .setLoadControl(loadControl())
        .apply {
            if (images != null) {
                setMediaSourceFactory(mediaSources(context, images))
                setImageDecoderFactory(images.decoderFactory)
            }
        }
        .build()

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
                problem = player.playerError?.let { PreviewProblem.of(it.errorCode) },
            )
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.w(TAG, "The preview stopped: ${error.errorCodeName}", error)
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
        const val TAG = "PreviewController"

        /**
         * Reads a few seconds ahead: plenty for files on the phone, and it bounds how many stills are decoded ahead
         * of time (the player gets a still ready as soon as it reads that far). Media3's default reads 50 s ahead.
         */
        fun loadControl(): LoadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 5_000,
                /* maxBufferMs = */ 10_000,
                /* bufferForPlaybackMs = */ 1_000,
                /* bufferForPlaybackAfterRebufferMs = */ 1_000,
            )
            .build()

        /** Media3's own sources for a composition, with [images] loading the stills. */
        fun mediaSources(context: Context, images: PreviewImages): MediaSource.Factory {
            val extractors = DefaultExtractorsFactory()
                .setAdtsExtractorFlags(AdtsExtractor.FLAG_ENABLE_CONSTANT_BITRATE_SEEKING)
                .setAmrExtractorFlags(AmrExtractor.FLAG_ENABLE_CONSTANT_BITRATE_SEEKING)
            return DefaultMediaSourceFactory(context, extractors)
                .setEnableClippingInMediaPeriod(true)
                .setExternalImageLoader(images)
        }

        /** A decode for each redraw: often enough to follow a finger, rarely enough to keep up. */
        const val REDRAW_INTERVAL_MS = 100L
    }
}
