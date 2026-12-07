package io.github.sophanitkeo.editingapp.core.timeline

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import kotlin.test.Test
import kotlin.test.assertEquals

class OverlayLanesTest {
    private fun text(id: String, from: Long, to: Long) = TextOverlay(id = id, startUs = from * SEC, endUs = to * SEC, text = id)

    @Test
    fun `overlays that don't overlap share a row`() {
        // b starts exactly where a ends.
        val lanes = OverlayLanes.assign(listOf(text("a", 0, 2), text("b", 2, 4), text("c", 5, 6)))
        assertEquals(listOf(0, 0, 0), lanes)
        assertEquals(1, OverlayLanes.count(lanes))
    }

    @Test
    fun `overlapping overlays get the first free row`() {
        val overlays = listOf(text("a", 0, 10), text("b", 1, 3), text("c", 2, 4), text("d", 3, 5), text("e", 11, 12))
        val lanes = OverlayLanes.assign(overlays)
        assertEquals(listOf(0, 1, 2, 1, 0), lanes)
        assertEquals(3, OverlayLanes.count(lanes))
    }

    @Test
    fun `earlier overlays keep their rows when one is added`() {
        val overlays = listOf(text("a", 0, 10), text("b", 1, 3))
        val before = OverlayLanes.assign(overlays)
        val after = OverlayLanes.assign(overlays + text("c", 0, 20))
        assertEquals(before, after.take(2))
        assertEquals(0, OverlayLanes.count(OverlayLanes.assign(emptyList())))
    }
}
