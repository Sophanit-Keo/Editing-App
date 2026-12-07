package io.github.sophanitkeo.editingapp.core.timeline

import io.github.sophanitkeo.editingapp.core.model.OverlayItem

/** Rows for showing overlays on the timeline, so that overlays in a row never overlap in time. */
object OverlayLanes {

    /**
     * The row of each overlay, in the order given: each goes in the first row where it overlaps nothing already
     * there. Overlays keep their rows when later ones are added.
     */
    fun assign(overlays: List<OverlayItem>): List<Int> {
        val lanes = mutableListOf<MutableList<OverlayItem>>()
        return overlays.map { overlay ->
            val free = lanes.indexOfFirst { lane -> lane.none { overlaps(it, overlay) } }
            if (free >= 0) {
                lanes[free] += overlay
                free
            } else {
                lanes += mutableListOf(overlay)
                lanes.lastIndex
            }
        }
    }

    /** How many rows [assign] needed. */
    fun count(lanes: List<Int>): Int = (lanes.maxOrNull() ?: -1) + 1

    private fun overlaps(a: OverlayItem, b: OverlayItem): Boolean = a.startUs < b.endUs && b.startUs < a.endUs
}
