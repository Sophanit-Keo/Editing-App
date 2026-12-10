@file:OptIn(ExperimentalSerializationApi::class)

package io.github.sophanitkeo.editingapp.core.model

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The version written into new project files. Bump it and add a migration when the format changes. */
const val CURRENT_SCHEMA_VERSION: Int = 1

@Serializable
enum class AspectRatio(val width: Int, val height: Int) {
    /** Reels, TikTok, Shorts, Stories. */
    RATIO_9_16(9, 16),

    /** Instagram feed portrait. */
    RATIO_4_5(4, 5),
    RATIO_1_1(1, 1),

    /** YouTube and TV. */
    RATIO_16_9(16, 9),
    ;

    val value: Float get() = width.toFloat() / height
}

@Serializable
enum class FitMode {
    /** Show the whole frame, with bars where the shapes differ. */
    FIT,

    /** Fill the canvas, cropping what doesn't fit. */
    FILL,
}

@Serializable
data class CanvasSpec(
    val aspect: AspectRatio = AspectRatio.RATIO_9_16,
    val fit: FitMode = FitMode.FILL,
    val background: Rgba = Rgba.BLACK,
)

@Serializable
data class MusicTrack(
    val uri: String,
    val title: String = "",
    val sourceDurationUs: Long,
    /** Where in the song playback starts. */
    val startOffsetUs: Long = 0,
    /** 0..1 */
    val volume: Float = 0.8f,
    val fadeInUs: Long = 0,
    val fadeOutUs: Long = 1_000_000,
    /** Repeat the song when it is shorter than the video. */
    val loop: Boolean = true,
    /** Lower the song while a voice-over plays, so the voice is easy to hear. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val duckUnderVoice: Boolean = true,
)

/**
 * A recording of the user's voice, played over the video from [startUs] on the timeline: narration, recorded while
 * the video played.
 */
@Serializable
data class VoiceOver(
    val id: String,
    /** The recording: a file in the project's folder. */
    val uri: String,
    /** Where on the timeline it starts. */
    val startUs: Long,
    /** How long the recording is. */
    val durationUs: Long,
    /** 0..1 */
    val volume: Float = 1f,
) {
    val endUs: Long get() = startUs + durationUs
}

@Serializable
enum class Resolution(val shortEdge: Int) { P720(720), P1080(1080), P2160(2160) }

@Serializable
enum class FrameRateCap(val fps: Int) { FPS_30(30), FPS_60(60) }

@Serializable
enum class Quality(val bitsPerPixel: Float) { STANDARD(0.1f), HIGH(0.18f) }

@Serializable
enum class VideoCodec { H264, HEVC }

@Serializable
data class ExportSettings(
    val resolution: Resolution = Resolution.P1080,
    val frameRate: FrameRateCap = FrameRateCap.FPS_30,
    val quality: Quality = Quality.STANDARD,
    val codec: VideoCodec = VideoCodec.H264,
)

/** A saved editing project. Stored as JSON, one file per project. */
@Serializable
sealed interface Project {
    val id: String
    val name: String
    val createdAtEpochMs: Long
    val updatedAtEpochMs: Long
    val sport: Sport
    val schemaVersion: Int
}

/** A highlight video: clips on one main track, overlays above it, and optional music and voice-overs below. */
@Serializable
@SerialName("video")
data class VideoProject(
    override val id: String,
    override val name: String,
    override val createdAtEpochMs: Long,
    override val updatedAtEpochMs: Long,
    override val sport: Sport = Sport.OTHER,
    override val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val canvas: CanvasSpec = CanvasSpec(),
    val clips: List<Clip> = emptyList(),
    val overlays: List<OverlayItem> = emptyList(),
    val scoreEvents: List<ScoreEvent> = emptyList(),
    val music: MusicTrack? = null,
    /** Recordings of the user's voice over the video, oldest first. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val voiceOvers: List<VoiceOver> = emptyList(),
    /** Master level for all clip audio, 0..1. */
    val clipAudioLevel: Float = 1f,
    val export: ExportSettings = ExportSettings(),
    /** A watch activity whose data can show over the footage. */
    val activity: ActivityLink? = null,
) : Project

// ---- Photo --------------------------------------------------------------------------------------

/** A rectangle in normalized image coordinates (0..1 on both axes). */
@Serializable
data class NormalizedRect(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top

    companion object {
        val FULL = NormalizedRect()
    }
}

@Serializable
enum class CropAspect(val width: Int, val height: Int) {
    FREE(0, 0),
    ORIGINAL(0, 0),
    RATIO_1_1(1, 1),
    RATIO_4_5(4, 5),
    RATIO_9_16(9, 16),
    RATIO_16_9(16, 9),
}

@Serializable
data class CropSpec(
    /** The kept area, in the image's coordinates after rotation and flipping. */
    val rect: NormalizedRect = NormalizedRect.FULL,
    val aspect: CropAspect = CropAspect.FREE,
)

@Serializable
enum class FocusMode {
    NONE,

    /** Blur everything except the athlete. */
    BLUR_BACKGROUND,

    /** Darken and desaturate everything except the athlete. */
    SPOTLIGHT,
}

@Serializable
data class FocusEffect(
    val mode: FocusMode = FocusMode.NONE,
    /** 0..1 */
    val strength: Float = 0.6f,
)

@Serializable
enum class PhotoFormat {
    JPEG,
    PNG,

    /** The linked watch activity's route drawing itself: over the photo, or alone on a see-through background. */
    GIF,
}

/** What an animated GIF of the route shows. */
@Serializable
enum class GifStyle {
    /** The photo with its layers, the activity's ones drawing themselves. */
    OVER_PHOTO,

    /** The route sticker alone, on a see-through background, to put on stories. */
    SEE_THROUGH,
}

@Serializable
data class GifSettings(
    val style: GifStyle = GifStyle.OVER_PHOTO,
    /** The see-through sticker's color; null takes the photo's route sticker's, or white. */
    val color: Rgba? = null,
)

@Serializable
data class PhotoExportSettings(
    val format: PhotoFormat = PhotoFormat.JPEG,
    /** 1..100 */
    val jpegQuality: Int = 92,
    val maxLongEdgePx: Int = 4096,
    val gif: GifSettings = GifSettings(),
)

/** An edited photo. The original file is never changed; edits are re-applied on export. */
@Serializable
@SerialName("photo")
data class PhotoProject(
    override val id: String,
    override val name: String,
    override val createdAtEpochMs: Long,
    override val updatedAtEpochMs: Long,
    override val sport: Sport = Sport.OTHER,
    override val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val sourceUri: String,
    /** Size of the source after its EXIF orientation is applied. */
    val sourceWidth: Int,
    val sourceHeight: Int,
    /** Clockwise quarter turns: 0..3. */
    val rotationQuarterTurns: Int = 0,
    val flipHorizontal: Boolean = false,
    val crop: CropSpec = CropSpec(),
    val look: Look = Look(),
    /** Bottom to top. */
    val overlays: List<OverlayItem> = emptyList(),
    /** Overlays left off the photo for now, by ID: they stay in the project, ready to show again. */
    val hiddenOverlayIds: Set<String> = emptySet(),
    /** Overlays that stay where they are, by ID: fingers on the photo pass through them. */
    val lockedOverlayIds: Set<String> = emptySet(),
    val focus: FocusEffect = FocusEffect(),
    val export: PhotoExportSettings = PhotoExportSettings(),
    /** When the photo was taken, from its metadata. Finds the photo's moment in a watch activity. */
    val takenAtEpochMs: Long? = null,
    /** A watch activity whose data and route can show on the photo. */
    val activity: ActivityLink? = null,
) : Project
