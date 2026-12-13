package io.github.sophanitkeo.editingapp.media

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.effect.DefaultVideoFrameProcessor
import androidx.media3.effect.MultipleInputVideoGraph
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
) {
    companion object {
        /**
         * What [player] is doing. While a paused frame is [redrawing] (see [PausedRedraw]), the player buffers for a
         * moment, but the frame on screen stays: that's no reason to show it loading.
         */
        fun of(player: Player, redrawing: Boolean = false): PreviewState = PreviewState(
            isPlaying = player.isPlaying,
            playWhenReady = player.playWhenReady,
            isReady = when (player.playbackState) {
                Player.STATE_READY, Player.STATE_ENDED -> true
                Player.STATE_BUFFERING -> redrawing
                else -> false
            },
            hasEnded = player.playbackState == Player.STATE_ENDED,
            problem = player.playerError?.let { PreviewProblem.of(it.errorCode) },
        )
    }
}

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
 * A composition with picture-in-picture layers needs a player that composites several videos, which is slower to
 * draw each frame: the player is replaced by one when the first layer comes, and by a plain one again when the last
 * goes. Show [player] as it changes.
 *
 * Use from the main thread only.
 *
 * @param images decodes the stills of preview compositions (see [Purpose.PREVIEW]); without it, only video plays.
 */
@OptIn(UnstableApi::class, ExperimentalApi::class)
class PreviewController(private val context: Context, private val images: PreviewImages? = null) {

    private var layered = false
    private var isScrubbing = false
    private var volume = 1f
    private var current: CompositionPlayer = build(layered = false)
    private val _player = MutableStateFlow<Player>(current)

    /** The player showing the project now. */
    val player: StateFlow<Player> = _player.asStateFlow()

    private val _state = MutableStateFlow(PreviewState())
    val state: StateFlow<PreviewState> = _state.asStateFlow()

    private var hasComposition = false

    private val redraws = PausedRedraw(Handler(Looper.getMainLooper()), onWaitingChanged = { publishState(current) })

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = publishState(player)

        override fun onPlayerError(error: PlaybackException) {
            Log.w(TAG, "The preview stopped: ${error.errorCodeName}", error)
        }
    }

    init {
        current.addListener(listener)
        redraws.attach(current)
    }

    /** The playhead, in timeline microseconds. */
    val positionUs: Long get() = Util.msToUs(current.currentPosition)

    /**
     * Shows [composition], starting at [positionUs]. Keeps playing if it was playing. [layered] says whether it has
     * picture-in-picture layers, which need a player of their own.
     */
    fun show(composition: Composition, positionUs: Long, layered: Boolean = false) {
        // The new composition's first frame is drawn anyway.
        redraws.cancel()
        if (layered != this.layered) replacePlayer(layered)
        current.setComposition(composition, Util.usToMs(positionUs.coerceAtLeast(0)))
        hasComposition = true
        // A new player, a stopped one and one that hit an error all wait for prepare(); prepare() clears the error.
        if (current.playbackState == Player.STATE_IDLE) current.prepare()
    }

    /** Lets go of the decoders, keeping the last frame on screen. The next [show] starts them again. */
    fun stop() {
        redraws.cancel()
        if (hasComposition) current.stop()
    }

    fun play() {
        if (!hasComposition) return
        redraws.cancel()
        if (current.playbackState == Player.STATE_ENDED) current.seekTo(0)
        current.play()
    }

    fun pause() = current.pause()

    fun seekTo(positionUs: Long) {
        if (!hasComposition) return
        // The frame sought draws through the effects as they are now.
        redraws.cancel()
        current.seekTo(Util.usToMs(positionUs.coerceAtLeast(0)))
    }

    /** How loud the preview plays, 0..1: 0 while a voice-over records, so the microphone doesn't hear it. */
    fun setVolume(volume: Float) {
        this.volume = volume.coerceIn(0f, 1f)
        current.volume = this.volume
    }

    /** Scrubbing mode trades exactness for speed while the user drags the timeline. */
    fun setScrubbing(scrubbing: Boolean) {
        isScrubbing = scrubbing
        current.setScrubbingModeEnabled(scrubbing)
    }

    /**
     * Draws the paused frame again, for an effect that changed what it draws, such as a layer moved: as often as the
     * frames come while a finger or slider moves, and once more for the last change (see [PausedRedraw]). Playback
     * draws new frames anyway.
     */
    fun redraw() {
        if (hasComposition) redraws.request()
    }

    fun release() {
        redraws.attach(null)
        current.removeListener(listener)
        current.release()
        hasComposition = false
    }

    /** Swaps the player for one that does, or doesn't, composite [layered] videos, playing on if it was playing. */
    private fun replacePlayer(layered: Boolean) {
        val playWhenReady = current.playWhenReady
        redraws.attach(null)
        current.removeListener(listener)
        current.release()
        hasComposition = false
        this.layered = layered
        current = build(layered).apply {
            addListener(listener)
            this.playWhenReady = playWhenReady
            if (isScrubbing) setScrubbingModeEnabled(true)
            volume = this@PreviewController.volume
        }
        redraws.attach(current)
        _player.value = current
    }

    // CompositionPlayer is marked experimental in Media3, which is why it needs the opt-in above.
    private fun build(layered: Boolean): CompositionPlayer = CompositionPlayer.Builder(context)
        .setLoadControl(loadControl())
        .apply {
            if (images != null) {
                setMediaSourceFactory(mediaSources(context, images))
                setImageDecoderFactory(images.decoderFactory)
            }
            // Media3's compositor lays the layers over the main video (see LayerCompositor).
            if (layered) {
                setVideoGraphFactory(MultipleInputVideoGraph.Factory(DefaultVideoFrameProcessor.Factory.Builder().build()))
            }
        }
        .build()

    private fun publishState(player: Player) {
        _state.value = PreviewState.of(player, redrawing = redraws.isWaiting)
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
    }
}
