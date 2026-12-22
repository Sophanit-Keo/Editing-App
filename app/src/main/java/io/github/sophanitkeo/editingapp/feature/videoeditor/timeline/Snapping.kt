package io.github.sophanitkeo.editingapp.feature.videoeditor.timeline

import kotlin.math.abs

/**
 * The moments that what a finger drags along the timeline snaps to: the playhead, the cuts between clips, the video's
 * start and end, and where the other overlays and voice-overs start and end.
 */
internal class SnapMoments(moments: Collection<Long>) {
    private val sorted: LongArray = moments.toLongArray().apply { sort() }

    /** The moment nearest to [timeUs], if one is within [reachUs] of it. */
    fun near(timeUs: Long, reachUs: Long): Long? {
        val found = sorted.binarySearch(timeUs)
        if (found >= 0) return timeUs
        val after = -found - 1
        val nearest = listOfNotNull(sorted.getOrNull(after - 1), sorted.getOrNull(after)).minByOrNull { abs(it - timeUs) }
        return nearest?.takeIf { abs(it - timeUs) <= reachUs }
    }

    /**
     * Where something [lengthUs] long starts when a finger puts its start at [startUs]: there, unless an end of it is
     * within [reachUs] of a moment. Then that end is on the moment; when both ends are near one, the nearer end.
     */
    fun startFor(startUs: Long, lengthUs: Long, reachUs: Long): Long {
        val byStart = near(startUs, reachUs)
        val byEnd = near(startUs + lengthUs, reachUs)?.let { it - lengthUs }
        return listOfNotNull(byStart, byEnd).minByOrNull { abs(it - startUs) } ?: startUs
    }

    /** The moment an end of something from [startUs] to [endUs] is on, or null. */
    fun touching(startUs: Long, endUs: Long): Long? = near(startUs, 0) ?: near(endUs, 0)

    companion object {
        /** The moments for dragging the overlay or voice-over [draggedId], whose own ends don't hold it back. */
        fun of(
            geometry: TimelineGeometry,
            bars: List<OverlayBar>,
            voices: List<VoiceBar>,
            playheadUs: Long,
            draggedId: String,
        ): SnapMoments {
            val moments = HashSet<Long>()
            moments += playheadUs
            moments += geometry.totalUs
            geometry.startsUs.forEach { moments += it }
            bars.forEach { bar ->
                if (bar.id != draggedId) {
                    moments += bar.startUs
                    moments += bar.endUs
                }
            }
            voices.forEach { voice ->
                if (voice.id != draggedId) {
                    moments += voice.startUs
                    moments += voice.endUs
                }
            }
            return SnapMoments(moments.filter { it in 0..geometry.totalUs })
        }
    }
}
