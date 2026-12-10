package io.github.sophanitkeo.editingapp.core.activity

/** A moment of an activity's replay: the activity's time then, and whether it's the end, with the activity done. */
data class ReplayMoment(val epochMs: Long, val finished: Boolean = false)

/**
 * An activity replayed in [frameCount] frames, as an animated GIF shows it: from the start to the finish, evenly
 * spaced in timer time, so pauses take no time and the athlete moves at their own pace, fast and slow.
 */
class ActivityReplay(private val track: ActivityTrack, val frameCount: Int) {

    init {
        require(frameCount >= 2) { "A replay needs a start and a finish, but frameCount was $frameCount" }
    }

    private val timerMs: Long = ((track.timerSecondsAt(track.endEpochMs) ?: 0.0) * 1000).toLong()

    /** The moment shown in frame [index]: the start in the first frame, the finish in the last. */
    fun momentAt(index: Int): ReplayMoment {
        require(index in 0 until frameCount) { "No frame $index in a replay of $frameCount" }
        if (index == frameCount - 1) return ReplayMoment(track.endEpochMs, finished = true)
        val epochMs = track.momentAtTimer(timerMs * index / (frameCount - 1)) ?: track.endEpochMs
        return ReplayMoment(epochMs)
    }
}
