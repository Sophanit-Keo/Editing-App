package io.github.sophanitkeo.editingapp.core.render

import io.github.sophanitkeo.editingapp.core.look.ColorMatrix
import io.github.sophanitkeo.editingapp.core.look.LookMatrix
import io.github.sophanitkeo.editingapp.core.model.Adjustments
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.Easing
import io.github.sophanitkeo.editingapp.core.model.FitMode
import io.github.sophanitkeo.editingapp.core.model.Framing
import io.github.sophanitkeo.editingapp.core.model.Key
import io.github.sophanitkeo.editingapp.core.model.Look
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.RectF
import io.github.sophanitkeo.editingapp.core.model.Size
import kotlin.math.roundToLong

/**
 * What a clip's keyframes make of it at a moment of its source (see [Key]): how its picture is framed, its look, its
 * volume and its speed. Before its first keyframe a track holds the first one's value, after its last the last one's.
 */
object ClipMotion {

    /**
     * The moment of [clip]'s source it shows [offsetUs] after it starts on the timeline: at its speed, or as its speed
     * ramp plays it (see [SpeedRamp]).
     */
    fun sourceUs(clip: Clip, offsetUs: Long): Long =
        SpeedRamp.of(clip)?.sourceUs(offsetUs) ?: sourceUs(clip.trimStartUs, clip.speed, offsetUs)

    /** The moment of the source a clip from [clipStartUs] of it at [speed] shows [offsetUs] after it starts. */
    fun sourceUs(clipStartUs: Long, speed: Float, offsetUs: Long): Long =
        clipStartUs + (offsetUs * speed.toDouble()).roundToLong()

    /** How long after [clip] starts on the timeline it shows [sourceUs] of its source. */
    fun offsetUs(clip: Clip, sourceUs: Long): Long =
        SpeedRamp.of(clip)?.offsetUs(sourceUs) ?: ((sourceUs - clip.trimStartUs) / clip.speed.toDouble()).roundToLong()

    /**
     * How fast [clip] plays [sourceUs] of its source: its speed, or between its speed keyframes as they ease, in
     * doublings (see [SpeedRamp.lerp]). Photos play at 1×.
     */
    fun speedAt(clip: Clip, sourceUs: Long): Float =
        if (clip.isImage || clip.keyframes.speed.isEmpty()) clip.speed else SpeedRamp.speedAt(clip.keyframes.speed, sourceUs)

    fun framingAt(clip: Clip, sourceUs: Long): Framing = framingAt(clip.framing, clip.keyframes.framing, sourceUs)

    fun framingAt(base: Framing, keys: List<Key<Framing>>, sourceUs: Long): Framing =
        if (keys.isEmpty()) base else between(keys, sourceUs, ::lerp)

    /**
     * [clip]'s look at [sourceUs]. Between keyframes with the same filter every setting is on its way from one to
     * the other. Between different filters the colors cross-fade as the video shows them (see [LookTrack]); as a look,
     * that's the nearer keyframe's filter, with the sliders on their way.
     */
    fun lookAt(clip: Clip, sourceUs: Long): Look =
        if (clip.keyframes.look.isEmpty()) clip.look else between(clip.keyframes.look, sourceUs, ::lerp)

    /** [clip]'s volume at [sourceUs], from 0 to 1, before the project's clip audio level. */
    fun volumeAt(clip: Clip, sourceUs: Long): Float =
        if (clip.keyframes.volume.isEmpty()) {
            clip.volume
        } else {
            between(clip.keyframes.volume, sourceUs, ::lerp).coerceIn(0f, 1f)
        }

    /** The value [keys] give at [atUs]. They must be in time order, and at least one. */
    fun <T> between(keys: List<Key<T>>, atUs: Long, lerp: (T, T, Float) -> T): T {
        val at = interval(keys, atUs) ?: return if (atUs <= keys.first().atUs) keys.first().value else keys.last().value
        return lerp(keys[at.low].value, keys[at.high].value, at.t)
    }

    /** Where a moment falls between two keyframes: the one before it, the one after, and how far along, eased. */
    internal class Interval(val low: Int, val high: Int, val t: Float)

    /**
     * Where [atUs] falls among [keys], in time order. Null before the first keyframe or after the last, and with a
     * single keyframe.
     */
    internal fun <T> interval(keys: List<Key<T>>, atUs: Long): Interval? {
        if (keys.size < 2 || atUs <= keys.first().atUs || atUs >= keys.last().atUs) return null
        // keys[low].atUs <= atUs < keys[high].atUs
        var low = 0
        var high = keys.size - 1
        while (high - low > 1) {
            val mid = (low + high) ushr 1
            if (keys[mid].atUs <= atUs) low = mid else high = mid
        }
        val a = keys[low]
        val b = keys[high]
        val fraction = ((atUs - a.atUs).toDouble() / (b.atUs - a.atUs)).toFloat()
        return Interval(low, high, OverlayMotion.ease(a.easing, fraction))
    }

    fun lerp(a: Framing, b: Framing, t: Float): Framing = Framing(
        zoom = lerp(a.zoom, b.zoom, t),
        focusX = lerp(a.focusX, b.focusX, t),
        focusY = lerp(a.focusY, b.focusY, t),
    )

    /** See [lookAt]. */
    fun lerp(a: Look, b: Look, t: Float): Look {
        val adjustments = lerp(a.adjustments, b.adjustments, t)
        if (a.filter != b.filter) return (if (t < 0.5f) a else b).copy(adjustments = adjustments)
        return Look(a.filter, lerp(a.filterIntensity, b.filterIntensity, t), adjustments)
    }

    fun lerp(a: Adjustments, b: Adjustments, t: Float): Adjustments = Adjustments(
        brightness = lerp(a.brightness, b.brightness, t),
        contrast = lerp(a.contrast, b.contrast, t),
        saturation = lerp(a.saturation, b.saturation, t),
        warmth = lerp(a.warmth, b.warmth, t),
        tint = lerp(a.tint, b.tint, t),
        vignette = lerp(a.vignette, b.vignette, t),
    )

    fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}

/**
 * Where a clip's picture lands in the frame as its [Framing] zooms and moves it. Places and sizes are in frame
 * fractions, 0 to 1 across and down the frame; a picture's *fitted size* is its size in them as the canvas fits it,
 * before any zoom.
 *
 * Framing never uncovers more of the background than the fit does: along a side where the zoomed picture is larger
 * than the frame it always reaches past both edges, and along one where it's smaller it stays in the middle.
 */
object FramingMath {

    /**
     * The fitted size of a picture [picture] pixels large in a frame [frame] pixels large, as [fit] places it. One of
     * its sides is 1. A picture whose size isn't known fills the frame.
     */
    fun fittedSize(picture: Size, frame: Size, fit: FitMode): Pair<Float, Float> {
        if (picture.width <= 0 || picture.height <= 0 || frame.width <= 0 || frame.height <= 0) return 1f to 1f
        val pictureAspect = picture.width.toDouble() / picture.height
        val frameAspect = frame.width.toDouble() / frame.height
        val wider = pictureAspect > frameAspect
        // Filling, the picture's narrower side fits the frame; fitting, its wider one does.
        val widthFits = if (fit == FitMode.FILL) !wider else wider
        return if (widthFits) {
            1f to (frameAspect / pictureAspect).toFloat()
        } else {
            (pictureAspect / frameAspect).toFloat() to 1f
        }
    }

    /** [framing] within its limits, for a picture whose fitted size is [width]×[height]. */
    fun clamped(framing: Framing, width: Float, height: Float): Framing {
        val zoom = framing.zoom.let { if (it.isNaN()) Framing.MIN_ZOOM else it.coerceIn(Framing.MIN_ZOOM, Framing.MAX_ZOOM) }
        val clamped = Framing(zoom, focus(framing.focusX, width * zoom), focus(framing.focusY, height * zoom))
        return if (clamped == framing) framing else clamped
    }

    /** Where the picture lands with [framing], which must be [clamped]: its edges, which may reach past the frame's. */
    fun placed(framing: Framing, width: Float, height: Float): RectF {
        val shownWidth = width * framing.zoom
        val shownHeight = height * framing.zoom
        val left = Framing.CENTER - framing.focusX * shownWidth
        val top = Framing.CENTER - framing.focusY * shownHeight
        return RectF(left, top, left + shownWidth, top + shownHeight)
    }

    /** The part of the frame the picture covers with [framing], which must be [clamped]. */
    fun covered(framing: Framing, width: Float, height: Float): NormalizedRect {
        val placed = placed(framing, width, height)
        return NormalizedRect(
            left = placed.left.coerceIn(0f, 1f),
            top = placed.top.coerceIn(0f, 1f),
            right = placed.right.coerceIn(0f, 1f),
            bottom = placed.bottom.coerceIn(0f, 1f),
        )
    }

    /** [framing] after a finger moved the picture [dx] across and [dy] down, in frame fractions. */
    fun dragged(framing: Framing, dx: Float, dy: Float, width: Float, height: Float): Framing {
        val start = clamped(framing, width, height)
        val focusX = start.focusX - dx / (width * start.zoom)
        val focusY = start.focusY - dy / (height * start.zoom)
        return clamped(start.copy(focusX = focusX, focusY = focusY), width, height)
    }

    /**
     * [framing] after two fingers pinched the picture [factor] times larger around [centerX], [centerY] in the frame:
     * the point of the picture between the fingers stays between them, as far as the limits allow.
     */
    fun pinched(framing: Framing, factor: Float, centerX: Float, centerY: Float, width: Float, height: Float): Framing {
        val start = clamped(framing, width, height)
        val zoom = (start.zoom * factor).coerceIn(Framing.MIN_ZOOM, Framing.MAX_ZOOM)
        // The point of the picture under the fingers, in picture fractions.
        val u = start.focusX + (centerX - Framing.CENTER) / (width * start.zoom)
        val v = start.focusY + (centerY - Framing.CENTER) / (height * start.zoom)
        val focusX = u - (centerX - Framing.CENTER) / (width * zoom)
        val focusY = v - (centerY - Framing.CENTER) / (height * zoom)
        return clamped(Framing(zoom, focusX, focusY), width, height)
    }

    /** Where the middle of the frame can be on a picture side shown [shown] frames long: the middle if it's shorter. */
    private fun focus(focus: Float, shown: Float): Float {
        if (shown <= 1f + EPSILON || focus.isNaN()) return Framing.CENTER
        val margin = Framing.CENTER / shown
        return focus.coerceIn(margin, 1f - margin)
    }

    private const val EPSILON = 1e-4f
}

/**
 * A clip's look keyframes, ready to be read for every frame of a video. Between keyframes with the same filter the
 * look's settings go from one to the other; between different filters the two looks' colors cross-fade, as color
 * matrices can exactly.
 */
class LookTrack(keys: List<Key<Look>>) {
    private val keys = keys.sortedBy { it.atUs }
    private val colors = this.keys.map { LookMatrix.forLook(it.value) }

    init {
        require(keys.isNotEmpty()) { "A look track has at least one keyframe" }
    }

    /** The look's colors at [sourceUs]. */
    fun colorsAt(sourceUs: Long): ColorMatrix {
        val at = ClipMotion.interval(keys, sourceUs)
            ?: return colors[if (sourceUs <= keys.first().atUs) 0 else keys.lastIndex]
        val a = keys[at.low].value
        val b = keys[at.high].value
        return if (a.filter == b.filter) {
            LookMatrix.forLook(ClipMotion.lerp(a, b, at.t))
        } else {
            colors[at.low].lerp(colors[at.high], at.t)
        }
    }

    /** How strong the vignette is at [sourceUs], from 0 to 1. */
    fun vignetteAt(sourceUs: Long): Float =
        ClipMotion.between(keys, sourceUs) { a, b, t -> ClipMotion.lerp(a, b, t) }.adjustments.vignette.coerceIn(0f, 1f)
}

/**
 * A clip's volume keyframes, ready to be read for every sound sample: quick, and making no garbage. Volumes are
 * times [level], the project's clip audio level, and within 0..1.
 *
 * Remembers where the last answer was found, as samples come in order: use each one from a single thread.
 */
class VolumeTrack(keys: List<Key<Float>>, level: Float = 1f) {
    private val times: LongArray
    private val volumes: FloatArray
    private val easings: Array<Easing>
    private var last = 0

    init {
        require(keys.isNotEmpty()) { "A volume track has at least one keyframe" }
        val sorted = keys.sortedBy { it.atUs }
        times = LongArray(sorted.size) { sorted[it].atUs }
        volumes = FloatArray(sorted.size) { (sorted[it].value * level).coerceIn(0f, 1f) }
        easings = Array(sorted.size) { sorted[it].easing }
    }

    /** The volume at [sourceUs]. */
    fun at(sourceUs: Long): Float {
        val count = times.size
        if (sourceUs <= times[0]) return volumes[0]
        if (sourceUs >= times[count - 1]) return volumes[count - 1]
        // times[i] <= sourceUs < times[i + 1]: usually the same stretch as for the last sample.
        var i = last
        if (i > count - 2 || times[i] > sourceUs || times[i + 1] <= sourceUs) i = search(sourceUs)
        last = i
        val t = OverlayMotion.ease(easings[i], ((sourceUs - times[i]).toDouble() / (times[i + 1] - times[i])).toFloat())
        return volumes[i] + (volumes[i + 1] - volumes[i]) * t
    }

    /** Whether the volume is 1 all the way through. */
    val isUnity: Boolean get() = volumes.all { it == 1f }

    private fun search(sourceUs: Long): Int {
        var low = 0
        var high = times.size - 1
        while (high - low > 1) {
            val mid = (low + high) ushr 1
            if (times[mid] <= sourceUs) low = mid else high = mid
        }
        return low
    }
}
