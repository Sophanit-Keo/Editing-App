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
    /**
     * Which frame is on screen. Frames are counted as they're asked for: for each new version of the project, seek
     * and redraw. This is the count when the frame on screen was asked for.
     */
    val drawnVersion: Long = 0,
    /** Whether the frame on screen is the last one asked for: it shows the project as it is now. */
    val isCurrent: Boolean = true,
) {
    companion object {
        /**
         * What [player] is doing. While a paused frame is [redrawing] (see [PausedRedraw]), the player buffers for a
         * moment, but the frame on screen stays: that's no reason to show it loading.
         */
        fun of(player: Player, redrawing: Boolean = false, drawnVersion: Long = 0, isCurrent: Boolean = true): PreviewState =
            PreviewState(
                isPlaying = player.isPlaying,
                playWhenReady = player.playWhenReady,
                isReady = when (player.playbackState) {
                    Player.STATE_READY, Player.STATE_ENDED -> true
                    Player.STATE_BUFFERING -> redrawing
                    else -> false
                },
                hasEnded = player.playbackState == Player.STATE_ENDED,
                problem = player.playerError?.let { PreviewProblem.of(it.errorCode) },
                drawnVersion = drawnVersion,
                isCurrent = isCurrent,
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
 * Makes and drives the players a [PreviewController] shows: Media3's [CompositionPlayer]s, or stand-ins in tests.
 */
@OptIn(UnstableApi::class)
internal interface PreviewPlayers {
    /** A new player, made to composite several videos if [layered]. */
    fun build(layered: Boolean): Player

    /** Gives [player], one of [build]'s, [composition] to show, from [startPositionMs]. */
    fun setComposition(player: Player, composition: Composition, startPositionMs: Long)

    /** Turns [player]'s scrubbing mode on or off: it trades exactness for speed while the user drags the timeline. */
    fun setScrubbing(player: Player, scrubbing: Boolean)
}

/**
 * The editor's live preview: Media3's [CompositionPlayer] playing the project. Each change to the project gives it
 * a new composition, and playback carries on from the same moment. Times are timeline microseconds.
 *
 * A composition with picture-in-picture layers needs a player that composites several videos, which is slower to
 * draw each frame. Its compositor also keeps the frames it has made through a seek, with the layers where they were
 * then, and a paused player goes on showing them: each layered composition gets a new player, and so does a paused
 * layered frame that has to be drawn again, such as when a layer moves (see [redraw]). Show [player] as it changes.
 *
 * [state] says which frame is on screen (see [PreviewState.drawnVersion]): a frame counts as drawn once the player
 * shows the first frame of what drew it.
 *
 * Use from the main thread only.
 */
@OptIn(UnstableApi::class)
class PreviewController internal constructor(private val players: PreviewPlayers) {

    /** @param images decodes the stills of preview compositions (see [Purpose.PREVIEW]); without it, only video plays. */
    constructor(context: Context, images: PreviewImages? = null) : this(CompositionPlayers(context, images))

    private var layered = false
    private var isScrubbing = false
    private var volume = 1f
    private var current: Player = players.build(layered = false)
    private val _player = MutableStateFlow(current)

    /** The player showing the project now. */
    val player: StateFlow<Player> = _player.asStateFlow()

    private val _state = MutableStateFlow(PreviewState())
    val state: StateFlow<PreviewState> = _state.asStateFlow()

    /** What the player shows: a new player shows it again. */
    private var composition: Composition? = null

    /** The frames asked for so far (see [PreviewState.drawnVersion]). */
    private var askedVersion = 0L

    /** The version of the frame being drawn: what had been asked for when its drawing started. */
    private var drawingVersion = 0L

    /** The version of the frame on screen. */
    private var drawnVersion = 0L

    private val handler = Handler(Looper.getMainLooper())

    /** Redraws a paused frame of a plain composition: Media3 draws it anew after a seek. */
    private val seekRedraws = PausedRedraw(handler, onWaitingChanged = ::publishState) { player ->
        drawingVersion = askedVersion
        PausedRedraw.seekAwayAndBack(player)
    }

    /**
     * Redraws a paused frame of a layered composition: on a new player, at the same moment. That takes longer than a
     * seek, so these come further apart, and their frames are waited for longer.
     */
    private val renewals = PausedRedraw(
        handler,
        onWaitingChanged = ::publishState,
        intervalMs = RENEW_INTERVAL_MS,
        timeoutMs = RENEW_TIMEOUT_MS,
        redraw = {
            drawingVersion = askedVersion
            renew()
        },
    )

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = publishState()

        override fun onRenderedFirstFrame() {
            drawnVersion = drawingVersion
            publishState()
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.w(TAG, "The preview stopped: ${error.errorCodeName}", error)
        }
    }

    init {
        current.addListener(listener)
        seekRedraws.attach(current)
        renewals.attach(current)
    }

    /** The playhead, in timeline microseconds. */
    val positionUs: Long get() = Util.msToUs(current.currentPosition)

    /**
     * Shows [composition], starting at [positionUs]. Keeps playing if it was playing. [layered] says whether it has
     * picture-in-picture layers, which need a player of their own.
     */
    fun show(composition: Composition, positionUs: Long, layered: Boolean = false) {
        // The new composition's first frame is drawn anyway.
        cancelRedraws()
        drawingVersion = ++askedVersion
        // A layered player would show frames its compositor made for the last composition first, and a paused one
        // would go on showing them.
        if (layered || layered != this.layered) replacePlayer(layered)
        this.composition = composition
        players.setComposition(current, composition, Util.usToMs(positionUs.coerceAtLeast(0)))
        // A new player, a stopped one and one that hit an error all wait for prepare(); prepare() clears the error.
        if (current.playbackState == Player.STATE_IDLE) current.prepare()
    }

    /** Lets go of the decoders, keeping the last frame on screen. The next [show] starts them again. */
    fun stop() {
        cancelRedraws()
        if (composition != null) current.stop()
    }

    fun play() {
        if (composition == null) return
        // Playback draws new frames: nothing to redraw.
        cancelRedraws()
        drawingVersion = askedVersion
        if (current.playbackState == Player.STATE_ENDED) current.seekTo(0)
        current.play()
    }

    fun pause() = current.pause()

    fun seekTo(positionUs: Long) {
        if (composition == null) return
        // The frame sought draws through the effects as they are now...
        seekRedraws.cancel()
        askedVersion++
        if (!layered) drawingVersion = askedVersion
        current.seekTo(Util.usToMs(positionUs.coerceAtLeast(0)))
        // ...but a layered player's compositor shows one it made before the seek: a new player shows the one sought,
        // and only its frame is the one asked for. While scrubbing, a frame a moment off will do, and the seek that
        // ends it gets a new player.
        if (layered && !isScrubbing) renewals.request()
        publishState()
    }

    /** How loud the preview plays, 0..1: 0 while a voice-over records, so the microphone doesn't hear it. */
    fun setVolume(volume: Float) {
        this.volume = volume.coerceIn(0f, 1f)
        current.volume = this.volume
    }

    /** Scrubbing mode trades exactness for speed while the user drags the timeline. */
    fun setScrubbing(scrubbing: Boolean) {
        isScrubbing = scrubbing
        // The scrubbing seeks draw new frames, and its last seek gets a redraw of its own if it needs one.
        if (scrubbing) cancelRedraws()
        players.setScrubbing(current, scrubbing)
    }

    /**
     * Draws the paused frame again, for an effect that changed what it draws, such as a layer moved: as often as the
     * frames come while a finger or slider moves, and once more for the last change (see [PausedRedraw]). A plain
     * composition's frame is drawn again with a seek; a layered one's on a new player. Playback draws new frames
     * anyway.
     *
     * @return the version of the frame that shows the change (see [PreviewState.drawnVersion]).
     */
    fun redraw(): Long {
        if (composition == null) return askedVersion
        askedVersion++
        // Playing frames are drawn as things are now.
        if (current.isPlaying) drawingVersion = askedVersion
        if (layered) renewals.request() else seekRedraws.request()
        publishState()
        return askedVersion
    }

    fun release() {
        seekRedraws.attach(null)
        renewals.attach(null)
        current.removeListener(listener)
        current.release()
        composition = null
    }

    private fun cancelRedraws() {
        seekRedraws.cancel()
        renewals.cancel()
    }

    /** Shows the composition again on a new player, from the same moment, paused as it is. */
    private fun renew() {
        val composition = composition ?: return
        val positionMs = current.currentPosition
        replacePlayer(layered)
        players.setComposition(current, composition, positionMs)
        current.prepare()
    }

    /**
     * Swaps the player for a new one, which composites [layered] videos or not, playing on if it was playing. Redraws
     * under way go on with the new player.
     */
    private fun replacePlayer(layered: Boolean) {
        val playWhenReady = current.playWhenReady
        current.removeListener(listener)
        current.release()
        this.layered = layered
        current = players.build(layered).apply {
            addListener(listener)
            this.playWhenReady = playWhenReady
            volume = this@PreviewController.volume
        }
        if (isScrubbing) players.setScrubbing(current, true)
        seekRedraws.follow(current)
        renewals.follow(current)
        _player.value = current
    }

    private fun publishState() {
        // Each frame of playback is drawn as things are when it's made.
        if (current.isPlaying) drawnVersion = maxOf(drawnVersion, drawingVersion)
        _state.value = PreviewState.of(
            current,
            redrawing = seekRedraws.isWaiting || renewals.isWaiting,
            drawnVersion = drawnVersion,
            isCurrent = drawnVersion >= askedVersion,
        )
    }

    internal companion object {
        private const val TAG = "PreviewController"

        /**
         * A new player for a layered frame at most this often: each one costs the old player's release on the main
         * thread, and decoders started afresh.
         */
        const val RENEW_INTERVAL_MS: Long = 250L

        /** How long a new player's first frame is waited for before the next one may start without it. */
        const val RENEW_TIMEOUT_MS: Long = 3_000L
    }
}

/** Media3's composition players, with [images] loading their stills, if given. */
@OptIn(UnstableApi::class, ExperimentalApi::class)
private class CompositionPlayers(private val context: Context, private val images: PreviewImages?) : PreviewPlayers {

    // CompositionPlayer is marked experimental in Media3, which is why it needs the opt-in above.
    override fun build(layered: Boolean): Player = CompositionPlayer.Builder(context)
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

    override fun setComposition(player: Player, composition: Composition, startPositionMs: Long) =
        (player as CompositionPlayer).setComposition(composition, startPositionMs)

    override fun setScrubbing(player: Player, scrubbing: Boolean) =
        (player as CompositionPlayer).setScrubbingModeEnabled(scrubbing)

    private companion object {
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
