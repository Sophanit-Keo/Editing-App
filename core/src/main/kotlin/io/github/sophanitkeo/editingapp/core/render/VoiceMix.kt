package io.github.sophanitkeo.editingapp.core.render

import io.github.sophanitkeo.editingapp.core.model.VoiceOver
import kotlin.math.max
import kotlin.math.min

/** A voice-over as it plays: the first [lengthUs] of its recording, from [timelineStartUs]. */
data class VoicePlan(
    val id: String,
    val uri: String,
    /** The recording's full length. */
    val sourceDurationUs: Long,
    val timelineStartUs: Long,
    /** How much of it plays: all of it, unless the video ends first. */
    val lengthUs: Long,
    /** 0..1 */
    val volume: Float,
) {
    val timelineEndUs: Long get() = timelineStartUs + lengthUs
}

/** A stretch of the timeline, from [startUs] to [endUs]. */
data class TimeSpan(val startUs: Long, val endUs: Long)

/** How loud the music is at a moment of the timeline: [gain] at [atUs]. */
data class GainPoint(val atUs: Long, val gain: Float)

/**
 * How voice-overs play over the video: each where it was recorded, as far as the video goes, and the music lowered
 * ("ducked") under them, so the voice is easy to hear.
 */
object VoiceMix {

    /** Shorter than this, what's left of a voice-over isn't played: players handle slivers poorly. */
    const val MIN_LENGTH_US: Long = 50_000L

    /** How loud the music is under a voice, as a share of its own volume. */
    const val DUCK_LEVEL: Float = 0.3f

    /** How long the music takes to go down before a voice, and to come back up after it. */
    const val DUCK_RAMP_US: Long = 300_000L

    /** Voices closer together than this keep the music down between them, rather than letting it bob up. */
    const val DUCK_HOLD_US: Long = 1_000_000L

    /**
     * The voice-overs that play in a video [totalUs] long, in the order they start: those that start before its end,
     * cut off there. Silent ones are left out.
     */
    fun voices(voiceOvers: List<VoiceOver>, totalUs: Long): List<VoicePlan> =
        voiceOvers
            .mapNotNull { voice ->
                val start = voice.startUs.coerceAtLeast(0)
                val length = min(voice.durationUs, totalUs - start)
                if (voice.volume <= 0f || length < MIN_LENGTH_US) return@mapNotNull null
                VoicePlan(
                    id = voice.id,
                    uri = voice.uri,
                    sourceDurationUs = voice.durationUs,
                    timelineStartUs = start,
                    lengthUs = length,
                    volume = voice.volume.coerceIn(0f, 1f),
                )
            }
            .sortedBy { it.timelineStartUs }

    /**
     * [voices], in the order they start, packed into tracks that each play one voice at a time: as many tracks as
     * voices play at once. A voice goes on the first track that's free when it starts.
     */
    fun tracks(voices: List<VoicePlan>): List<List<VoicePlan>> {
        val tracks = mutableListOf<MutableList<VoicePlan>>()
        for (voice in voices) {
            val free = tracks.firstOrNull { it.last().timelineEndUs <= voice.timelineStartUs }
            if (free != null) free += voice else tracks += mutableListOf(voice)
        }
        return tracks
    }

    /**
     * Where [voices] play, for the music to go down: in order, merged where they overlap or are less than
     * [DUCK_HOLD_US] apart.
     */
    fun spans(voices: List<VoicePlan>): List<TimeSpan> {
        val spans = mutableListOf<TimeSpan>()
        for (voice in voices.sortedBy { it.timelineStartUs }) {
            val last = spans.lastOrNull()
            if (last != null && voice.timelineStartUs - last.endUs < DUCK_HOLD_US) {
                spans[spans.lastIndex] = last.copy(endUs = max(last.endUs, voice.timelineEndUs))
            } else {
                spans += TimeSpan(voice.timelineStartUs, voice.timelineEndUs)
            }
        }
        return spans
    }

    /**
     * How far the music is lowered at [timelineUs] for voices playing in [spans] (as [VoiceMix.spans] gives them): 1
     * when it isn't, [DUCK_LEVEL] while a voice plays, and in between over [DUCK_RAMP_US] before and after.
     */
    fun duckAt(spans: List<TimeSpan>, timelineUs: Long): Float {
        val span = spans.getOrNull(firstNotOver(spans, timelineUs)) ?: return 1f
        val rampStart = span.startUs - DUCK_RAMP_US
        val depth = 1f - DUCK_LEVEL
        return when {
            timelineUs <= rampStart || timelineUs >= span.endUs + DUCK_RAMP_US -> 1f
            timelineUs < span.startUs -> 1f - depth * (timelineUs - rampStart).toFloat() / DUCK_RAMP_US
            timelineUs <= span.endUs -> DUCK_LEVEL
            else -> DUCK_LEVEL + depth * (timelineUs - span.endUs).toFloat() / DUCK_RAMP_US
        }
    }

    /**
     * Where the music next starts going down for a voice in [spans], at or after [timelineUs]; null when it doesn't
     * again.
     */
    fun nextDuckUs(spans: List<TimeSpan>, timelineUs: Long): Long? {
        for (i in firstNotOver(spans, timelineUs) until spans.size) {
            val rampStart = spans[i].startUs - DUCK_RAMP_US
            if (rampStart >= timelineUs) return rampStart
        }
        return null
    }

    /** The first of [spans] whose music hasn't come back up by [timelineUs]: a binary search, as it runs per sample. */
    private fun firstNotOver(spans: List<TimeSpan>, timelineUs: Long): Int {
        var low = 0
        var high = spans.size
        while (low < high) {
            val middle = (low + high) ushr 1
            if (spans[middle].endUs + DUCK_RAMP_US <= timelineUs) low = middle + 1 else high = middle
        }
        return low
    }
}
