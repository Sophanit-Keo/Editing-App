package io.github.sophanitkeo.editingapp.feature.videoeditor.timeline

import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.Transition
import io.github.sophanitkeo.editingapp.core.render.ClipMotion
import io.github.sophanitkeo.editingapp.core.render.SpeedRamp
import io.github.sophanitkeo.editingapp.core.render.TransitionMath
import io.github.sophanitkeo.editingapp.core.timeline.TimelineMath
import io.github.sophanitkeo.editingapp.feature.videoeditor.TrimEdge
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * Where things are on the editor's timeline, in pixels. The playhead stays in the middle of the view and the clips
 * slide under it; [pxPerUs] is the zoom.
 */
class TimelineGeometry(
    val clips: List<Clip>,
    val pxPerUs: Float,
    val viewWidthPx: Float,
) {
    init {
        require(pxPerUs > 0f) { "pxPerUs must be > 0 but was $pxPerUs" }
    }

    val startsUs: LongArray = TimelineMath.startTimesUs(clips)
    private val durationsUs: LongArray = LongArray(clips.size) { TimelineMath.durationUs(clips[it]) }

    val totalUs: Long = if (clips.isEmpty()) 0L else startsUs.last() + durationsUs.last()

    fun endUs(index: Int): Long = startsUs[index] + durationsUs[index]

    /** The transition out of each clip as it plays, fitted to both clips; null at a plain cut and at the end. */
    val transitions: List<Transition?> =
        clips.mapIndexed { index, clip -> TransitionMath.effective(clip, clips.getOrNull(index + 1)) }

    /** Screen x of the cut after clip [index], where the next clip starts. */
    fun cutX(index: Int, playheadUs: Long): Float = xOf(startsUs[index + 1], playheadUs)

    /**
     * Whether the cut after clip [index] has a button to choose its transition. Both clips must be at least
     * [minClipPx] wide, so there's room left to tap them, and neither may be the selected clip at [selectedIndex],
     * whose trim handles are there.
     */
    fun showsCut(index: Int, minClipPx: Float, selectedIndex: Int? = null): Boolean =
        index in 0 until clips.size - 1 &&
            selectedIndex != index &&
            selectedIndex != index + 1 &&
            durationsUs[index] * pxPerUs >= minClipPx &&
            durationsUs[index + 1] * pxPerUs >= minClipPx

    /** The cut whose button answers a tap at screen x, within [halfWidthPx] of it, as the index of the clip before it. */
    fun cutAt(x: Float, playheadUs: Long, halfWidthPx: Float, minClipPx: Float, selectedIndex: Int? = null): Int? =
        (0 until clips.size - 1)
            .filter { showsCut(it, minClipPx, selectedIndex) }
            .minByOrNull { abs(cutX(it, playheadUs) - x) }
            ?.takeIf { abs(cutX(it, playheadUs) - x) <= halfWidthPx }

    /** Screen x of a timeline moment. */
    fun xOf(timelineUs: Long, playheadUs: Long): Float = viewWidthPx / 2f + (timelineUs - playheadUs) * pxPerUs

    /** Timeline moment at screen x. */
    fun timeAt(x: Float, playheadUs: Long): Long = playheadUs + ((x - viewWidthPx / 2f) / pxPerUs).roundToLong()

    /** The clip at screen x, or null over empty space before the start or after the end. */
    fun clipIndexAt(x: Float, playheadUs: Long): Int? {
        val t = timeAt(x, playheadUs)
        if (clips.isEmpty() || t < 0 || t >= totalUs) return null
        val found = startsUs.binarySearch(t)
        return if (found >= 0) found else -found - 2
    }

    /**
     * The trim handle at screen x, if a clip is selected. Handles sit just outside the clip's edges, [handlePx]
     * wide, and also answer within [slopPx] of them. On a clip too short for both, the nearer one wins.
     */
    fun handleAt(x: Float, playheadUs: Long, selectedIndex: Int?, handlePx: Float, slopPx: Float): TrimEdge? {
        if (selectedIndex == null || selectedIndex !in clips.indices) return null
        val left = xOf(startsUs[selectedIndex], playheadUs)
        val right = xOf(endUs(selectedIndex), playheadUs)
        val onStart = x >= left - handlePx - slopPx && x <= left + slopPx
        val onEnd = x >= right - slopPx && x <= right + handlePx + slopPx
        return when {
            onStart && onEnd ->
                if (abs(x - (left - handlePx / 2)) <= abs(x - (right + handlePx / 2))) TrimEdge.START else TrimEdge.END
            onStart -> TrimEdge.START
            onEnd -> TrimEdge.END
            else -> null
        }
    }

    /** Thumbnails of every clip that overlap the timeline range [fromUs]..[toUs], each at least [minTilePx] wide. */
    fun tiles(fromUs: Long, toUs: Long, minTilePx: Float): List<ThumbnailTile> {
        val result = mutableListOf<ThumbnailTile>()
        clips.forEachIndexed { index, clip ->
            val clipStart = startsUs[index]
            val clipEnd = endUs(index)
            if (clipEnd <= fromUs || clipStart >= toUs) return@forEachIndexed
            if (SpeedRamp.of(clip) != null) {
                rampTiles(clip, clipStart, clipEnd, fromUs, toUs, minTilePx, result)
                return@forEachIndexed
            }
            val speed = clip.speed.toDouble()
            val step = Thumbnails.stepUs(clip.speed, pxPerUs, minTilePx)
            // The visible part of the clip, in source time.
            val sourceFrom = clip.trimStartUs + ((max(fromUs, clipStart) - clipStart) * speed).roundToLong()
            val sourceTo = clip.trimStartUs + ((min(toUs, clipEnd) - clipStart) * speed).roundToLong()
            var k = sourceFrom / step
            while (k * step < sourceTo && k * step < clip.trimEndUs) {
                val tileSourceStart = max(k * step, clip.trimStartUs)
                val tileSourceEnd = min((k + 1) * step, clip.trimEndUs)
                if (tileSourceEnd > tileSourceStart) {
                    result += ThumbnailTile(
                        clipId = clip.id,
                        uri = clip.uri,
                        isImage = clip.isImage,
                        // A frame on the step grid, so the same frames come back while trimming and scrolling.
                        frameUs = k * step,
                        startUs = clipStart + ((tileSourceStart - clip.trimStartUs) / speed).roundToLong(),
                        endUs = min(clipEnd, clipStart + ((tileSourceEnd - clip.trimStartUs) / speed).roundToLong()),
                        atClipStart = tileSourceStart == clip.trimStartUs,
                        atClipEnd = tileSourceEnd == clip.trimEndUs,
                    )
                }
                k++
            }
        }
        return result
    }

    /**
     * Thumbnails of a clip with a speed ramp: each one's step follows how fast the clip plays there, so they stay
     * about as wide as at one speed. They run on from the clip's start, each ending on its own step's grid of the
     * source, so the same frames come back while trimming and scrolling.
     */
    private fun rampTiles(
        clip: Clip,
        clipStart: Long,
        clipEnd: Long,
        fromUs: Long,
        toUs: Long,
        minTilePx: Float,
        into: MutableList<ThumbnailTile>,
    ) {
        fun stepAt(sourceUs: Long) = Thumbnails.stepUs(ClipMotion.speedAt(clip, sourceUs), pxPerUs, minTilePx)
        val firstStep = stepAt(clip.trimStartUs)
        var tileStart = clip.trimStartUs / firstStep * firstStep
        while (tileStart < clip.trimEndUs) {
            val from = max(tileStart, clip.trimStartUs)
            val step = stepAt(from)
            // On to this step's grid, at least a step away, so no tile is a sliver.
            var tileEnd = (tileStart / step + 1) * step
            if (tileEnd - tileStart < step) tileEnd += step
            val to = min(tileEnd, clip.trimEndUs)
            val startUs = clipStart + ClipMotion.offsetUs(clip, from)
            if (startUs >= toUs) return
            val endUs = min(clipEnd, clipStart + ClipMotion.offsetUs(clip, to))
            if (endUs > fromUs && endUs > startUs) {
                into += ThumbnailTile(
                    clipId = clip.id,
                    uri = clip.uri,
                    isImage = clip.isImage,
                    frameUs = tileStart,
                    startUs = startUs,
                    endUs = endUs,
                    atClipStart = from == clip.trimStartUs,
                    atClipEnd = to == clip.trimEndUs,
                )
            }
            tileStart = tileEnd
        }
    }
}

/**
 * How far in its source dragging a trim handle [timelineDeltaUs] along the timeline moves [edge] of [clip]: the moment
 * of the source under the finger comes to the edge, at whatever speeds the clip plays there, ramp or not. Past the
 * clip's ends it goes on at the speed it has there.
 */
internal fun trimDeltaUs(clip: Clip, edge: TrimEdge, timelineDeltaUs: Float): Long {
    val deltaUs = timelineDeltaUs.roundToLong()
    return when (edge) {
        TrimEdge.START -> ClipMotion.sourceUs(clip, deltaUs) - clip.trimStartUs
        TrimEdge.END -> ClipMotion.sourceUs(clip, TimelineMath.durationUs(clip) + deltaUs) - clip.trimEndUs
    }
}

/** One thumbnail on a clip's strip, covering [startUs]..[endUs] of the timeline. */
data class ThumbnailTile(
    val clipId: String,
    val uri: String,
    val isImage: Boolean,
    /** Source time of the frame shown, for videos. */
    val frameUs: Long,
    val startUs: Long,
    val endUs: Long,
    val atClipStart: Boolean,
    val atClipEnd: Boolean,
) {
    val key: String get() = "$clipId@$frameUs"
}

object Thumbnails {
    /** Source time between thumbnails: "round" lengths, so zooming brings back frames that are already loaded. */
    private val STEPS_US = longArrayOf(
        50_000, 100_000, 250_000, 500_000, 1_000_000, 2_000_000, 5_000_000, 10_000_000, 30_000_000, 60_000_000,
        300_000_000, 900_000_000, 3_600_000_000,
    )

    /** The shortest step whose thumbnails are at least [minTilePx] wide for a clip played at [speed]. */
    fun stepUs(speed: Float, pxPerUs: Float, minTilePx: Float): Long =
        STEPS_US.firstOrNull { it / speed * pxPerUs >= minTilePx } ?: STEPS_US.last()
}

object Ruler {
    private val STEPS_US = longArrayOf(
        100_000, 250_000, 500_000, 1_000_000, 2_000_000, 5_000_000, 10_000_000, 15_000_000, 30_000_000, 60_000_000,
        120_000_000, 300_000_000, 600_000_000, 1_800_000_000, 3_600_000_000,
    )

    /** Time between labelled ticks, so labels are at least [minSpacingPx] apart. */
    fun labelStepUs(pxPerUs: Float, minSpacingPx: Float): Long =
        STEPS_US.firstOrNull { it * pxPerUs >= minSpacingPx } ?: STEPS_US.last()

    /** The labelled times from [fromUs] to [toUs], never before 0. */
    fun labelTimes(fromUs: Long, toUs: Long, stepUs: Long): List<Long> {
        val first = max(0L, floor(fromUs.toDouble() / stepUs).toLong()) * stepUs
        return generateSequence(first) { it + stepUs }.takeWhile { it <= toUs }.toList()
    }
}

/** Layout of the reorder strip: every clip as an equal square, one of them following the finger. */
data class ReorderLayout(
    val fromIndex: Int,
    val count: Int,
    /** Left edge of the first slot. */
    val originX: Float,
    /** Width of a slot, gap included. */
    val slotPx: Float,
    val fingerX: Float,
) {
    /** The slot the dragged clip would land in. */
    val targetIndex: Int get() = floor((fingerX - originX) / slotPx).toInt().coerceIn(0, count - 1)

    /** Slot of each clip, by its index before the move, with the dragged clip at [targetIndex]. */
    fun slots(): IntArray {
        val order = (0 until count).filter { it != fromIndex }.toMutableList().apply { add(targetIndex, fromIndex) }
        val slots = IntArray(count)
        order.forEachIndexed { slot, index -> slots[index] = slot }
        return slots
    }

    companion object {
        /**
         * Starts a drag of clip [fromIndex] pressed at [fingerX]. A strip that fits is centered; a longer one is
         * placed so the pressed clip is under the finger, without leaving empty space at either side.
         */
        fun start(fromIndex: Int, count: Int, fingerX: Float, slotPx: Float, viewWidthPx: Float): ReorderLayout {
            val stripWidth = count * slotPx
            val origin = if (stripWidth <= viewWidthPx) {
                (viewWidthPx - stripWidth) / 2f
            } else {
                (fingerX - (fromIndex + 0.5f) * slotPx).coerceIn(viewWidthPx - stripWidth, 0f)
            }
            return ReorderLayout(fromIndex, count, origin, slotPx, fingerX)
        }
    }
}
