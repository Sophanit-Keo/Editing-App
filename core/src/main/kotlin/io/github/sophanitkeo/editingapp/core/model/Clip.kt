@file:OptIn(ExperimentalSerializationApi::class)

package io.github.sophanitkeo.editingapp.core.model

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

@Serializable
enum class MediaKind { VIDEO, IMAGE }

/** Facts about a media file, read once at import. Used for UI hints and export decisions. */
@Serializable
data class MediaInfo(
    val width: Int = 0,
    val height: Int = 0,
    /** Rotation stored in the file (0, 90, 180 or 270). Phones record portrait video as rotated landscape. */
    val rotationDegrees: Int = 0,
    /** Average frame rate. High-frame-rate sources (120/240 fps) allow smooth slow motion. */
    val frameRate: Float = 0f,
    val hasAudio: Boolean = false,
    val isHdr: Boolean = false,
    /**
     * How long one play-through of a moving picture, an animated GIF, lasts, in microseconds. It plays over and over.
     * 0 for a still picture or a video.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val animationUs: Long = 0,
) {
    /** Width as the viewer sees it, after applying [rotationDegrees]. */
    val displayWidth: Int get() = if (rotationDegrees % 180 == 0) width else height

    /** Height as the viewer sees it, after applying [rotationDegrees]. */
    val displayHeight: Int get() = if (rotationDegrees % 180 == 0) height else width
}

/** Broadcast-style labels shown on a clip or as a sticker. */
@Serializable
enum class Badge { REPLAY, SLOW_MO, PB, FINISH, WIN }

/** Where a freeze-frame still came from, so a race clock can stay frozen at the right time. */
@Serializable
data class FrozenFrame(
    val uri: String,
    val sourceUs: Long,
    val recordedAtEpochMs: Long? = null,
)

/**
 * One item on the main track: a trimmed piece of a video, or a still image shown for a while.
 *
 * - Video: [trimStartUs]..[trimEndUs] is the part of the source that plays, at [speed], or as fast as its speed
 *   keyframes say (see `render.SpeedRamp`).
 * - Image: [trimStartUs] is always 0 and [trimEndUs] is how long the image is shown; [speed] stays 1.
 *
 * Its length on the timeline is `(trimEndUs - trimStartUs) / speed`, or what its speed ramp makes of it
 * (`timeline.TimelineMath.durationUs`).
 */
@Serializable
data class Clip(
    val id: String,
    val uri: String,
    val kind: MediaKind,
    /** Full length of the source video. 0 for images, which have no length of their own. */
    val sourceDurationUs: Long,
    val trimStartUs: Long,
    val trimEndUs: Long,
    val speed: Float = 1f,
    /** Clip audio volume, 0..1. */
    val volume: Float = 1f,
    val look: Look = Look(),
    val badge: Badge? = null,
    /** When recording started (from file metadata). Drives the race clock. */
    val recordedAtEpochMs: Long? = null,
    /** Set on freeze frames: the video moment this still was taken from. */
    val frozenFrom: FrozenFrame? = null,
    val media: MediaInfo = MediaInfo(),
    /** How this clip hands over to the next one; null for a plain cut. The last clip has none. */
    val transition: Transition? = null,
    /** How the picture fills the frame, unless framing keyframes say. Not written while it's just as it fits. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val framing: Framing = Framing.NONE,
    /**
     * How the framing, the look, the volume and the speed change while the clip plays. A track with keyframes
     * overrides [framing], [look], [volume] or [speed]. Not written while there are none.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val keyframes: ClipKeyframes = ClipKeyframes.NONE,
) {
    init {
        require(trimStartUs >= 0) { "trimStartUs must be >= 0 but was $trimStartUs" }
        require(trimEndUs > trimStartUs) { "trimEndUs ($trimEndUs) must be > trimStartUs ($trimStartUs)" }
        require(speed > 0f) { "speed must be > 0 but was $speed" }
    }

    val isImage: Boolean get() = kind == MediaKind.IMAGE

    /** Length of the used part of the source (before speed is applied). */
    val sourceLengthUs: Long get() = trimEndUs - trimStartUs

    companion object {
        const val DEFAULT_IMAGE_DURATION_US: Long = 3_000_000L

        fun video(
            id: String,
            uri: String,
            durationUs: Long,
            media: MediaInfo = MediaInfo(),
            recordedAtEpochMs: Long? = null,
        ): Clip = Clip(
            id = id,
            uri = uri,
            kind = MediaKind.VIDEO,
            sourceDurationUs = durationUs,
            trimStartUs = 0,
            trimEndUs = durationUs,
            media = media,
            recordedAtEpochMs = recordedAtEpochMs,
        )

        fun image(
            id: String,
            uri: String,
            displayDurationUs: Long = DEFAULT_IMAGE_DURATION_US,
            media: MediaInfo = MediaInfo(),
        ): Clip = Clip(
            id = id,
            uri = uri,
            kind = MediaKind.IMAGE,
            sourceDurationUs = 0,
            trimStartUs = 0,
            trimEndUs = displayDurationUs,
            media = media,
        )
    }
}
