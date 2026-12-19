package io.github.sophanitkeo.editingapp.core.timeline

import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.render.ClipMotion
import io.github.sophanitkeo.editingapp.core.render.SpeedRamp
import kotlin.math.roundToLong

/**
 * Conversions between timeline time (what the viewer sees) and source time (a position inside a
 * clip's media file). Clips play back to back on the main track, each lasting
 * `(trimEndUs - trimStartUs) / speed`, or as long as its speed ramp makes it (see [SpeedRamp]).
 */
object TimelineMath {

    /** How long [clip] lasts on the timeline. */
    fun durationUs(clip: Clip): Long =
        SpeedRamp.of(clip)?.durationUs ?: (clip.sourceLengthUs / clip.speed.toDouble()).roundToLong()

    fun totalDurationUs(clips: List<Clip>): Long = clips.sumOf { durationUs(it) }

    /** Timeline start of every clip, in order. */
    fun startTimesUs(clips: List<Clip>): LongArray {
        val starts = LongArray(clips.size)
        var t = 0L
        clips.forEachIndexed { i, clip ->
            starts[i] = t
            t += durationUs(clip)
        }
        return starts
    }

    fun clipStartUs(clips: List<Clip>, clipId: String): Long? {
        var t = 0L
        for (clip in clips) {
            if (clip.id == clipId) return t
            t += durationUs(clip)
        }
        return null
    }

    /** A timeline position resolved to a clip and a moment inside it. */
    data class Location(
        val index: Int,
        val clip: Clip,
        /** Timeline time at which [clip] starts. */
        val clipStartUs: Long,
        /** Timeline time elapsed since [clipStartUs]. */
        val offsetUs: Long,
    ) {
        /** The matching position in the clip's source (for images: time since the image appeared). */
        val sourceUs: Long
            get() = ClipMotion.sourceUs(clip, offsetUs).coerceIn(clip.trimStartUs, clip.trimEndUs)
    }

    /**
     * Finds the clip playing at [timelineUs]. Positions before 0 snap to the first clip's start and
     * positions past the end snap to the last clip's end.
     *
     * At the exact boundary between two clips, the later clip is returned, unless [preferPrevious]
     * is true (useful for "what just happened", like a replay or a point that was just won).
     *
     * Returns null when there are no clips.
     */
    fun locate(clips: List<Clip>, timelineUs: Long, preferPrevious: Boolean = false): Location? {
        if (clips.isEmpty()) return null
        if (timelineUs <= 0) return Location(0, clips[0], 0, 0)
        var start = 0L
        clips.forEachIndexed { index, clip ->
            val duration = durationUs(clip)
            val end = start + duration
            val inside = if (preferPrevious) timelineUs <= end else timelineUs < end
            if (inside) return Location(index, clip, start, timelineUs - start)
            start = end
        }
        val last = clips.last()
        val lastDuration = durationUs(last)
        return Location(clips.lastIndex, last, start - lastDuration, lastDuration)
    }

    /**
     * Timeline position of a moment in a clip's source. Moments outside the trimmed range snap to the
     * clip's nearest edge. Returns null if the clip isn't on the timeline.
     */
    fun toTimelineUs(clips: List<Clip>, clipId: String, sourceUs: Long): Long? {
        var start = 0L
        for (clip in clips) {
            if (clip.id == clipId) {
                val clamped = sourceUs.coerceIn(clip.trimStartUs, clip.trimEndUs)
                return start + ClipMotion.offsetUs(clip, clamped)
            }
            start += durationUs(clip)
        }
        return null
    }
}

/** Total length of the project's timeline. */
val VideoProject.durationUs: Long get() = TimelineMath.totalDurationUs(clips)
