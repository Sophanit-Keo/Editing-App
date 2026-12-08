package io.github.sophanitkeo.editingapp.media.effects

/**
 * Where each clip of a composition starts, in the times Media3 gives its frames. The effects of a composition are
 * shared by all its clips, so that Media3 doesn't build them again, compiling their GPU programs, at every cut;
 * an effect that differs between clips works out from a frame's time which clip it shows.
 */
class SegmentTimes(startsUs: LongArray) {
    private val startsUs = startsUs.copyOf()

    init {
        require(this.startsUs.isNotEmpty()) { "A composition has at least one clip" }
        require(this.startsUs.asList().zipWithNext().all { (a, b) -> a <= b }) { "Clips start in order" }
    }

    val size: Int get() = startsUs.size

    fun startUs(index: Int): Long = startsUs[index]

    /**
     * The clip showing at [timeUs]: the last one that starts at or before it, or the first clip for earlier times.
     * A frame up to [TOLERANCE_US] before a start belongs to the clip starting there, as clip lengths can come out
     * a microsecond apart in different parts of Media3.
     */
    fun indexAt(timeUs: Long): Int {
        val time = timeUs + TOLERANCE_US
        var low = 0
        var high = startsUs.size - 1
        while (low < high) {
            val middle = (low + high + 1) ushr 1
            if (startsUs[middle] <= time) low = middle else high = middle - 1
        }
        return low
    }

    companion object {
        /** Far smaller than the time between two frames, far larger than rounding. */
        const val TOLERANCE_US: Long = 100

        /** Clips lasting [durationsUs], back to back from 0. */
        fun ofDurations(durationsUs: List<Long>): SegmentTimes {
            val starts = LongArray(durationsUs.size)
            var start = 0L
            durationsUs.forEachIndexed { i, duration ->
                starts[i] = start
                start += duration
            }
            return SegmentTimes(starts)
        }
    }
}
