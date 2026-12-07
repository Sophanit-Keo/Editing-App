package io.github.sophanitkeo.editingapp.core.render

import io.github.sophanitkeo.editingapp.core.look.ColorMatrix
import io.github.sophanitkeo.editingapp.core.look.LookMatrix
import io.github.sophanitkeo.editingapp.core.model.AspectRatio
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.ExportSettings
import io.github.sophanitkeo.editingapp.core.model.FitMode
import io.github.sophanitkeo.editingapp.core.model.MediaKind
import io.github.sophanitkeo.editingapp.core.model.Quality
import io.github.sophanitkeo.editingapp.core.model.RectF
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.Size
import io.github.sophanitkeo.editingapp.core.model.VideoCodec
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.timeline.TimelineMath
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
    val timelineStartUs: Long,
    val timelineDurationUs: Long,
    val badge: Badge?,
) {
    val removeAudio: Boolean get() = volume <= 0f
}

/** Background music laid under the whole timeline. */
data class MusicPlan(
    val uri: String,
    val startOffsetUs: Long,
    val volume: Float,
    val fadeInUs: Long,
    val fadeOutUs: Long,
    val loop: Boolean,
    /** How long the music must cover (the full timeline). */
    val durationUs: Long,
)

object RenderPlanner {

    /**
     * Plans an export with [settings], or a preview when [previewShortEdge] is given (a smaller frame
     * keeps live playback smooth).
     */
    fun plan(project: VideoProject, settings: ExportSettings = project.export, previewShortEdge: Int? = null): RenderPlan {
        val size = CanvasMath.outputSize(project.canvas.aspect, previewShortEdge ?: settings.resolution.shortEdge)
        var timelineUs = 0L
        val segments = project.clips.map { clip ->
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
                timelineStartUs = timelineUs,
                timelineDurationUs = duration,
                badge = clip.badge,
            ).also { timelineUs += duration }
        }
        val total = timelineUs
        val music = project.music
            ?.takeIf { total > 0 && it.sourceDurationUs > it.startOffsetUs }
            ?.let {
                MusicPlan(
                    uri = it.uri,
                    startOffsetUs = it.startOffsetUs,
                    volume = it.volume.coerceIn(0f, 1f),
                    fadeInUs = min(it.fadeInUs, total / 2),
                    fadeOutUs = min(it.fadeOutUs, total / 2),
                    loop = it.loop,
                    durationUs = total,
                )
            }
        return RenderPlan(
            width = size.width,
            height = size.height,
            fit = project.canvas.fit,
            background = project.canvas.background,
            segments = segments,
            music = music,
            durationUs = total,
            maxFrameRate = settings.frameRate.fps,
            videoBitrateBps = ExportMath.videoBitrateBps(size, settings.frameRate.fps, settings.quality, settings.codec),
            codec = settings.codec,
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
