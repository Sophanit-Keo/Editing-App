package io.github.sophanitkeo.editingapp.core.render

import io.github.sophanitkeo.editingapp.core.look.ColorMatrix
import io.github.sophanitkeo.editingapp.core.look.LookMatrix
import io.github.sophanitkeo.editingapp.core.model.AspectRatio
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.ExportSettings
import io.github.sophanitkeo.editingapp.core.model.FitMode
import io.github.sophanitkeo.editingapp.core.model.Framing
import io.github.sophanitkeo.editingapp.core.model.Key
import io.github.sophanitkeo.editingapp.core.model.Look
import io.github.sophanitkeo.editingapp.core.model.MediaKind
import io.github.sophanitkeo.editingapp.core.model.MediaOverlay
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.Quality
import io.github.sophanitkeo.editingapp.core.model.RectF
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.Size
import io.github.sophanitkeo.editingapp.core.model.Transition
import io.github.sophanitkeo.editingapp.core.model.VideoCodec
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.timeline.TimelineMath
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Everything needed to play or export a project, worked out ahead of time. The Android layer maps
 * it one-to-one onto Media3 (`EditedMediaItem`s in a `Composition`), so the decisions themselves
 * live here, where they can be unit tested.
 */
data class RenderPlan(
    val width: Int,
    val height: Int,
    val fit: FitMode,
    val background: Rgba,
    val segments: List<RenderSegment>,
    val music: MusicPlan?,
    val durationUs: Long,
    val maxFrameRate: Int,
    val videoBitrateBps: Int,
    val codec: VideoCodec,
    /** Videos and photos over the main video, picture-in-picture, bottom to top. */
    val layers: List<LayerPlan> = emptyList(),
    /**
     * The voice-overs, packed into tracks that each play one at a time (see [VoiceMix.tracks]), in the order they
     * start.
     */
    val voiceTracks: List<List<VoicePlan>> = emptyList(),
)

/** One clip of the main track. */
data class RenderSegment(
    val clipId: String,
    val uri: String,
    val kind: MediaKind,
    /** Full length of the source video, before trimming. For images, the display duration. */
    val sourceDurationUs: Long,
    /** Source range to play (videos). For images, 0 until the display duration. */
    val clipStartUs: Long,
    val clipEndUs: Long,
    val speed: Float,
    /** Effective clip audio volume: the clip's volume times the project's clip audio level. */
    val volume: Float,
    /** Color transform, or null when colors are unchanged. */
    val colorMatrix: ColorMatrix?,
    val vignette: Float,
    /**
     * Where the picture lands on the canvas, in canvas fractions. Smaller than the canvas when a clip is fitted
     * with bars; the full canvas when it fills the frame or its size is unknown.
     */
    val contentRect: NormalizedRect,
    val timelineStartUs: Long,
    val timelineDurationUs: Long,
    val badge: Badge?,
    /**
     * The transition into the next segment, centered on the cut and shortened to fit both clips (see
     * [TransitionMath.effective]). Null for a plain cut, and on the last segment.
     */
    val transitionOut: Transition? = null,
    /** How the picture fills the frame, unless [framingKeys] say. */
    val framing: Framing = Framing.NONE,
    /** Keyframes for the framing, at moments of the source like [clipStartUs]. */
    val framingKeys: List<Key<Framing>> = emptyList(),
    /**
     * Keyframes for the look: when there are some, they decide the colors and the vignette, not [colorMatrix] and
     * [vignette].
     */
    val lookKeys: List<Key<Look>> = emptyList(),
    /**
     * Keyframes for the volume, which like [volume] include the project's clip audio level. When there are some, they
     * decide.
     */
    val volumeKeys: List<Key<Float>> = emptyList(),
    /** Keyframes for the speed of a video: when there are some, [ramp] plays it, not [speed]. */
    val speedKeys: List<Key<Float>> = emptyList(),
) {
    /** How a video with speed keyframes plays its source; null at one [speed]. */
    val ramp: SpeedRamp? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        if (kind == MediaKind.IMAGE || speedKeys.isEmpty()) null else SpeedRamp.of(clipStartUs, clipEndUs, speedKeys)
    }

    /** Whether the clip's sound is silent all the way through. */
    val removeAudio: Boolean get() = if (volumeKeys.isEmpty()) volume <= 0f else volumeKeys.all { it.value <= 0f }

    /** The moment of the source the segment shows [offsetUs] after it starts. */
    fun sourceUs(offsetUs: Long): Long = ramp?.sourceUs(offsetUs) ?: ClipMotion.sourceUs(clipStartUs, speed, offsetUs)
}

/** Background music laid under the whole timeline. */
data class MusicPlan(
    val uri: String,
    /** Full length of the song. */
    val sourceDurationUs: Long,
    val startOffsetUs: Long,
    val volume: Float,
    val fadeInUs: Long,
    val fadeOutUs: Long,
    val loop: Boolean,
    /** How long the music must cover (the full timeline). */
    val durationUs: Long,
    /**
     * Where voice-overs play, to lower the music under them (see [VoiceMix.duckAt]): in order, and far enough apart
     * that the music comes back up between them. Empty when the music stays up.
     */
    val ducks: List<TimeSpan> = emptyList(),
) {
    /**
     * The stretches of the song to play back to back from the start of the timeline: one when the song is long
     * enough or doesn't loop, otherwise repeats from [startOffsetUs]. Explicit pieces, rather than a looping
     * player, keep preview and export the same and let the fades follow the timeline.
     */
    val pieces: List<MusicPiece> by lazy(LazyThreadSafetyMode.PUBLICATION) { computePieces() }

    /** How much of the timeline has music: all of it, unless a song that doesn't loop runs out first. */
    val playedUs: Long get() = pieces.lastOrNull()?.let { it.timelineStartUs + it.durationUs } ?: 0L

    /** The music's volume at a moment of the timeline, fades and voice-overs included. */
    fun gainAt(timelineUs: Long): Float {
        val end = playedUs
        var gain = volume
        if (fadeInUs > 0 && timelineUs < fadeInUs) {
            gain *= timelineUs.coerceAtLeast(0L).toFloat() / fadeInUs
        }
        if (fadeOutUs > 0 && timelineUs > end - fadeOutUs) {
            gain *= (end - timelineUs).coerceAtLeast(0L).toFloat() / fadeOutUs
        }
        if (ducks.isNotEmpty()) gain *= VoiceMix.duckAt(ducks, timelineUs)
        return gain.coerceIn(0f, 1f)
    }

    /**
     * Where the music stops playing at full volume, if it plays at full volume at [timelineUs]: the end of that
     * stretch (exclusive), or [Long.MAX_VALUE] when it lasts to the end. Null when the volume isn't 1 there.
     * Audio processing skips the samples in such a stretch.
     */
    fun unityUntilUs(timelineUs: Long): Long? {
        if (gainAt(timelineUs) != 1f) return null
        val fadeOutStart = playedUs - fadeOutUs
        val fadeOut = if (fadeOutUs > 0 && timelineUs <= fadeOutStart) fadeOutStart + 1 else Long.MAX_VALUE
        val duck = VoiceMix.nextDuckUs(ducks, timelineUs)?.let { it + 1 } ?: Long.MAX_VALUE
        return min(fadeOut, duck)
    }

    /**
     * The music's volume along the timeline, for drawing it: its volume where it bends, from the start to where it
     * stops, at the ends of its fades and of the dips under voice-overs. Straight lines between the points follow it
     * closely.
     */
    fun levels(): List<GainPoint> {
        val end = playedUs
        if (end <= 0) return emptyList()
        val times = sortedSetOf(0L, end)
        if (fadeInUs > 0) times += fadeInUs
        if (fadeOutUs > 0) times += end - fadeOutUs
        ducks.forEach { span ->
            times += span.startUs - VoiceMix.DUCK_RAMP_US
            times += span.startUs
            times += span.endUs
            times += span.endUs + VoiceMix.DUCK_RAMP_US
        }
        return times.filter { it in 0..end }.map { GainPoint(it, gainAt(it)) }
    }

    private fun computePieces(): List<MusicPiece> {
        val available = sourceDurationUs - startOffsetUs
        if (available <= 0 || durationUs <= 0) return emptyList()
        val repeats = loop && available >= MIN_LOOP_US
        val result = mutableListOf<MusicPiece>()
        var timelineUs = 0L
        while (timelineUs < durationUs) {
            val length = min(available, durationUs - timelineUs)
            // A sliver at the very end would be silent under the fade anyway, and players handle it poorly.
            if (length < MIN_PIECE_US && result.isNotEmpty()) break
            result += MusicPiece(sourceStartUs = startOffsetUs, sourceEndUs = startOffsetUs + length, timelineStartUs = timelineUs)
            timelineUs += length
            if (!repeats) break
        }
        return result
    }

    companion object {
        /** Shorter songs don't repeat: thousands of repeats would overwhelm the player. */
        const val MIN_LOOP_US: Long = 1_000_000L

        const val MIN_PIECE_US: Long = 50_000L
    }
}

/** One stretch of the song, from [sourceStartUs] to [sourceEndUs], placed at [timelineStartUs]. */
data class MusicPiece(val sourceStartUs: Long, val sourceEndUs: Long, val timelineStartUs: Long) {
    val durationUs: Long get() = sourceEndUs - sourceStartUs
}

object RenderPlanner {

    /**
     * Plans an export with [settings], or a preview when [previewShortEdge] is given (a smaller frame
     * keeps live playback smooth).
     */
    fun plan(project: VideoProject, settings: ExportSettings = project.export, previewShortEdge: Int? = null): RenderPlan {
        val size = CanvasMath.outputSize(project.canvas.aspect, previewShortEdge ?: settings.resolution.shortEdge)
        val fit = project.canvas.fit
        var timelineUs = 0L
        val segments = project.clips.mapIndexed { i, clip ->
            val duration = TimelineMath.durationUs(clip)
            val matrix = LookMatrix.forLook(clip.look)
            RenderSegment(
                clipId = clip.id,
                uri = clip.uri,
                kind = clip.kind,
                sourceDurationUs = if (clip.isImage) clip.trimEndUs else clip.sourceDurationUs,
                clipStartUs = clip.trimStartUs,
                clipEndUs = clip.trimEndUs,
                speed = clip.speed,
                volume = (clip.volume * project.clipAudioLevel).coerceIn(0f, 1f),
                colorMatrix = matrix.takeUnless { it.isIdentity() },
                vignette = clip.look.adjustments.vignette.coerceIn(0f, 1f),
                contentRect = CanvasMath.contentRect(Size(clip.media.displayWidth, clip.media.displayHeight), size, fit),
                timelineStartUs = timelineUs,
                timelineDurationUs = duration,
                badge = clip.badge,
                transitionOut = TransitionMath.effective(clip, project.clips.getOrNull(i + 1)),
                framing = clip.framing,
                framingKeys = clip.keyframes.framing.sortedBy { it.atUs },
                lookKeys = clip.keyframes.look.sortedBy { it.atUs },
                volumeKeys = clip.keyframes.volume
                    .map { it.copy(value = (it.value * project.clipAudioLevel).coerceIn(0f, 1f)) }
                    .sortedBy { it.atUs },
                speedKeys = if (clip.isImage) emptyList() else clip.keyframes.speed.sortedBy { it.atUs },
            ).also { timelineUs += duration }
        }
        val total = timelineUs
        val voices = VoiceMix.voices(project.voiceOvers, total)
        return RenderPlan(
            width = size.width,
            height = size.height,
            fit = fit,
            background = project.canvas.background,
            segments = segments,
            music = music(project, total, voices),
            durationUs = total,
            maxFrameRate = settings.frameRate.fps,
            videoBitrateBps = ExportMath.videoBitrateBps(size, settings.frameRate.fps, settings.quality, settings.codec),
            codec = settings.codec,
            layers = project.overlays.filterIsInstance<MediaOverlay>().mapNotNull { LayerPlan.of(it, size, total) },
            voiceTracks = VoiceMix.tracks(voices),
        )
    }

    /**
     * The music under [project], whose clips last [totalUs]: null when it has none, or when none of the song would
     * play. Fades are at most half the video each. Unless the song is set not to, it goes down under [voices], the
     * project's voice-overs as they play.
     */
    fun music(
        project: VideoProject,
        totalUs: Long = TimelineMath.totalDurationUs(project.clips),
        voices: List<VoicePlan> = VoiceMix.voices(project.voiceOvers, totalUs),
    ): MusicPlan? =
        project.music
            ?.takeIf { totalUs > 0 && it.sourceDurationUs > it.startOffsetUs }
            ?.let {
                MusicPlan(
                    uri = it.uri,
                    sourceDurationUs = it.sourceDurationUs,
                    startOffsetUs = it.startOffsetUs,
                    volume = it.volume.coerceIn(0f, 1f),
                    fadeInUs = min(it.fadeInUs, totalUs / 2),
                    fadeOutUs = min(it.fadeOutUs, totalUs / 2),
                    loop = it.loop,
                    durationUs = totalUs,
                    ducks = if (it.duckUnderVoice) VoiceMix.spans(voices) else emptyList(),
                )
            }
}

object CanvasMath {

    /**
     * Output frame size for an aspect ratio, given the length of the short edge (720, 1080, 2160…).
     * Both sides are even, which video encoders require.
     */
    fun outputSize(aspect: AspectRatio, shortEdge: Int): Size {
        require(shortEdge > 0) { "shortEdge must be > 0 but was $shortEdge" }
        val short = shortEdge.toDouble()
        return if (aspect.width <= aspect.height) {
            Size(even(short), even(short * aspect.height / aspect.width))
        } else {
            Size(even(short * aspect.width / aspect.height), even(short))
        }
    }

    /** Where [content] lands, centered, inside a [box]-sized frame when scaled to fit or fill. */
    fun placeContent(content: Size, box: Size, fit: FitMode): RectF {
        if (content.width <= 0 || content.height <= 0) {
            return RectF(0f, 0f, box.width.toFloat(), box.height.toFloat())
        }
        val scaleX = box.width.toFloat() / content.width
        val scaleY = box.height.toFloat() / content.height
        val scale = if (fit == FitMode.FIT) min(scaleX, scaleY) else max(scaleX, scaleY)
        val width = content.width * scale
        val height = content.height * scale
        val left = (box.width - width) / 2f
        val top = (box.height - height) / 2f
        return RectF(left, top, left + width, top + height)
    }

    /**
     * Where [content] lands inside a [canvas]-sized frame, in canvas fractions. Filling, or a content size that
     * isn't known, covers the whole canvas.
     */
    fun contentRect(content: Size, canvas: Size, fit: FitMode): NormalizedRect {
        if (fit == FitMode.FILL || content.width <= 0 || content.height <= 0) return NormalizedRect.FULL
        val placed = placeContent(content, canvas, fit)
        return NormalizedRect(
            left = (placed.left / canvas.width).coerceIn(0f, 1f),
            top = (placed.top / canvas.height).coerceIn(0f, 1f),
            right = (placed.right / canvas.width).coerceIn(0f, 1f),
            bottom = (placed.bottom / canvas.height).coerceIn(0f, 1f),
        )
    }

    /**
     * The size to decode a [content]-sized still to, for a [canvas]-sized frame that shows it as [fit] says: as
     * large as the frame shows it, cropped parts included, so the frame only ever scales it down. Never larger than
     * the still itself, nor than [maxLongEdge] on its long side.
     */
    fun stillSize(content: Size, canvas: Size, fit: FitMode, maxLongEdge: Int): Size {
        if (content.width <= 0 || content.height <= 0) return content
        val scaleX = canvas.width.toDouble() / content.width
        val scaleY = canvas.height.toDouble() / content.height
        val scale = minOf(
            if (fit == FitMode.FIT) min(scaleX, scaleY) else max(scaleX, scaleY),
            1.0,
            maxLongEdge.toDouble() / max(content.width, content.height),
        )
        // Rounding up keeps a side that must cover the frame from falling a pixel short.
        fun side(length: Int) = max(1, ceil(length * scale - ROUNDING).toInt())
        return Size(side(content.width), side(content.height))
    }

    private const val ROUNDING = 1e-6

    private fun even(value: Double): Int = max(2, (value / 2).roundToInt() * 2)
}

object ExportMath {
    const val AUDIO_BITRATE_BPS: Int = 192_000
    const val MIN_VIDEO_BITRATE_BPS: Int = 1_000_000
    const val MAX_VIDEO_BITRATE_BPS: Int = 100_000_000

    /** HEVC needs roughly 60% of H.264's bitrate for the same quality. */
    private const val HEVC_EFFICIENCY = 0.6

    /** Target video bitrate: pixels per second times a bits-per-pixel budget for the quality level. */
    fun videoBitrateBps(size: Size, fps: Int, quality: Quality, codec: VideoCodec): Int {
        val efficiency = if (codec == VideoCodec.HEVC) HEVC_EFFICIENCY else 1.0
        val bps = size.width.toDouble() * size.height * fps * quality.bitsPerPixel * efficiency
        return bps.roundToLong().coerceIn(MIN_VIDEO_BITRATE_BPS.toLong(), MAX_VIDEO_BITRATE_BPS.toLong()).toInt()
    }

    fun estimatedFileSizeBytes(durationUs: Long, videoBitrateBps: Int, audioBitrateBps: Int = AUDIO_BITRATE_BPS): Long =
        (videoBitrateBps.toLong() + audioBitrateBps) * durationUs.coerceAtLeast(0) / 8 / 1_000_000
}
