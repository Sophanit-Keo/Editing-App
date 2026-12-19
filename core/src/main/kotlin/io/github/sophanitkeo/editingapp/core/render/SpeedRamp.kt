package io.github.sophanitkeo.editingapp.core.render

import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.Key
import io.github.sophanitkeo.editingapp.core.timeline.VideoEdits
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * How a video with speed keyframes plays its source: cut into short spans, each played at one speed. Media3 plays a
 * changing speed the same way, span by span, and the app hands it these very spans, so the clip lengths and moments
 * worked out here are the ones it plays, to the microsecond.
 *
 * Spans follow a grid of [STEP_US] of the source, so a trimmed or split clip keeps the speeds of what's left. Each
 * takes the speed the keyframes give the middle of its step, to a thousandth; neighbors at the same speed make one
 * span, so a stretch at one speed plays without a change.
 *
 * Moments *into* the ramp count from where the clip starts in its source, as Media3's do; moments of the source are
 * the file's, like [Key.atUs].
 */
class SpeedRamp private constructor(
    /** Where the clip starts in its source. */
    val startUs: Long,
    /** How much of its source the clip plays. */
    val sourceLengthUs: Long,
    /** Where each span starts, into the ramp. The first starts at 0. */
    private val inputStartsUs: LongArray,
    private val speeds: FloatArray,
) {
    /** Where each span starts on the timeline, after the clip's start: as Media3 maps a span, rounded span by span. */
    private val outputStartsUs = LongArray(speeds.size)

    /** How long the clip lasts on the timeline, as Media3 adds it up. */
    val durationUs: Long

    init {
        var output = 0L
        var total = 0.0
        for (i in speeds.indices) {
            outputStartsUs[i] = output
            val lengthUs = spanEndUs(i) - inputStartsUs[i]
            output += playoutUs(lengthUs, speeds[i])
            total += lengthUs.toDouble() / speeds[i].toDouble()
        }
        durationUs = floor(total).toLong()
    }

    /** How many spans of one speed the ramp has. */
    val spanCount: Int get() = speeds.size

    /** The slowest any span plays. */
    val slowest: Float get() = speeds.min()

    /** The fastest any span plays. */
    val fastest: Float get() = speeds.max()

    /** Where span [index] starts, into the ramp. */
    fun spanStartUs(index: Int): Long = inputStartsUs[index]

    /** How fast span [index] plays. */
    fun spanSpeed(index: Int): Float = speeds[index]

    /** How fast the source plays [inputUs] into the ramp. */
    fun speedAt(inputUs: Long): Float = speeds[floorIndex(inputStartsUs, inputUs)]

    /** Where the speed next changes after [inputUs] into the ramp, or null when it doesn't any more. */
    fun nextChangeUs(inputUs: Long): Long? {
        val next = floorIndex(inputStartsUs, inputUs) + 1
        return if (next < speeds.size) inputStartsUs[next] else null
    }

    /** The moment of the source the clip shows [offsetUs] after it starts on the timeline. */
    fun sourceUs(offsetUs: Long): Long {
        val i = floorIndex(outputStartsUs, offsetUs)
        return startUs + inputStartsUs[i] + mediaUs(offsetUs - outputStartsUs[i], speeds[i])
    }

    /** How long after the clip starts on the timeline it shows [sourceUs] of its source. */
    fun offsetUs(sourceUs: Long): Long {
        val inputUs = sourceUs - startUs
        val i = floorIndex(inputStartsUs, inputUs)
        return outputStartsUs[i] + playoutUs(inputUs - inputStartsUs[i], speeds[i])
    }

    private fun spanEndUs(index: Int): Long = if (index + 1 < speeds.size) inputStartsUs[index + 1] else sourceLengthUs

    companion object {
        /** The grid spans follow: a frame of footage filmed at 30 frames a second. */
        const val STEP_US: Long = 33_333L

        /** Speeds in spans are rounded to a thousandth, so a stretch at one speed is one span. */
        private const val SPEED_STEPS = 1000f

        private const val CACHE_SIZE = 64

        private val cache = object : LinkedHashMap<Shape, SpeedRamp>(CACHE_SIZE, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Shape, SpeedRamp>?): Boolean =
                size > CACHE_SIZE
        }

        /** [clip]'s ramp, or null when it plays at one speed: it has no speed keyframes, or it's a photo. */
        fun of(clip: Clip): SpeedRamp? =
            if (clip.isImage || clip.keyframes.speed.isEmpty()) {
                null
            } else {
                of(clip.trimStartUs, clip.trimEndUs, clip.keyframes.speed)
            }

        /**
         * The ramp of a video playing its source from [startUs] to [endUs] as fast as [keys] say. Clips are measured
         * often, so the last few ramps are kept.
         */
        fun of(startUs: Long, endUs: Long, keys: List<Key<Float>>): SpeedRamp {
            require(endUs > startUs) { "A ramp plays some of its source, not $startUs to $endUs" }
            require(keys.isNotEmpty()) { "A ramp has keyframes" }
            val shape = Shape(startUs, endUs, keys)
            return synchronized(cache) { cache.getOrPut(shape) { build(startUs, endUs, keys.sortedBy { it.atUs }) } }
        }

        /** How fast [keys] play [sourceUs] of the source: from keyframe to keyframe in even doublings, as eased. */
        fun speedAt(keys: List<Key<Float>>, sourceUs: Long): Float =
            ClipMotion.between(keys, sourceUs, ::lerp).coerceIn(VideoEdits.MIN_SPEED, VideoEdits.MAX_SPEED)

        /**
         * A speed [t] of the way from [a] to [b], in doublings: halfway from 0.25× to 4× is 1×, as it looks.
         */
        fun lerp(a: Float, b: Float, t: Float): Float {
            if (a == b || a <= 0f || b <= 0f) return if (t < 1f) a else b
            return exp(ln(a.toDouble()) + (ln(b.toDouble()) - ln(a.toDouble())) * t).toFloat()
        }

        private fun build(startUs: Long, endUs: Long, keys: List<Key<Float>>): SpeedRamp {
            val starts = ArrayList<Long>()
            val speeds = ArrayList<Float>()
            var step = Math.floorDiv(startUs, STEP_US)
            while (step * STEP_US < endUs) {
                val from = max(startUs, step * STEP_US)
                val speed = rounded(speedAt(keys, step * STEP_US + STEP_US / 2))
                if (speeds.isEmpty() || speeds.last() != speed) {
                    starts += from - startUs
                    speeds += speed
                }
                step++
            }
            return SpeedRamp(startUs, endUs - startUs, starts.toLongArray(), speeds.toFloatArray())
        }

        private fun rounded(speed: Float): Float =
            ((speed * SPEED_STEPS).roundToInt() / SPEED_STEPS).coerceIn(VideoEdits.MIN_SPEED, VideoEdits.MAX_SPEED)

        /** How long [mediaUs] of the source lasts at [speed]: Media3's `Util.getPlayoutDurationForMediaDuration`. */
        private fun playoutUs(mediaUs: Long, speed: Float): Long =
            if (speed == 1f) mediaUs else (mediaUs.toDouble() / speed.toDouble()).roundToLong()

        /** How much of the source [playoutUs] plays at [speed]: Media3's `Util.getMediaDurationForPlayoutDuration`. */
        private fun mediaUs(playoutUs: Long, speed: Float): Long =
            if (speed == 1f) playoutUs else (playoutUs.toDouble() * speed.toDouble()).roundToLong()

        /** The last index of [starts] at or before [timeUs], or 0: Media3's `Util.binarySearchFloor`, as its mapper uses it. */
        private fun floorIndex(starts: LongArray, timeUs: Long): Int {
            var low = 0
            var high = starts.size - 1
            while (low < high) {
                val middle = (low + high + 1) ushr 1
                if (starts[middle] <= timeUs) low = middle else high = middle - 1
            }
            return low
        }
    }

    private data class Shape(val startUs: Long, val endUs: Long, val keys: List<Key<Float>>)
}
