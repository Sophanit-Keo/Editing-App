package io.github.sophanitkeo.editingapp.feature.videoeditor.timeline

import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.feature.videoeditor.SpeedScale
import io.github.sophanitkeo.editingapp.feature.videoeditor.TrimEdge
import io.github.sophanitkeo.editingapp.feature.videoeditor.fpsLabel
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineGeometryTest {
    // 0–10 s: a; 10–12 s: b (4 s at 2×); 12–15 s: c (a photo).
    private val a = Clip.video("a", "content://a", 10_000_000)
    private val b = Clip.video("b", "content://b", 4_000_000).copy(speed = 2f)
    private val c = Clip.image("c", "content://c")

    /** 100 px per second, 1000 px wide: the playhead is at x = 500. */
    private val pxPerUs = 100f / 1_000_000
    private val geometry = TimelineGeometry(listOf(a, b, c), pxPerUs, viewWidthPx = 1000f)

    @Test
    fun `the playhead is the middle of the view`() {
        assertEquals(15_000_000L, geometry.totalUs)
        assertEquals(500f, geometry.xOf(5_000_000, playheadUs = 5_000_000), 0.001f)
        assertEquals(600f, geometry.xOf(6_000_000, playheadUs = 5_000_000), 0.001f)
        assertEquals(6_000_000L, geometry.timeAt(600f, playheadUs = 5_000_000))
    }

    @Test
    fun `clips are found by position`() {
        assertEquals(0, geometry.clipIndexAt(500f, playheadUs = 0))
        // 10 s is where b starts.
        assertEquals(1, geometry.clipIndexAt(1500f, playheadUs = 0))
        assertEquals(2, geometry.clipIndexAt(1700f, playheadUs = 0))
        assertNull(geometry.clipIndexAt(400f, playheadUs = 0))
        assertNull(geometry.clipIndexAt(2000f, playheadUs = 0))
    }

    @Test
    fun `trim handles sit just outside the selected clip`() {
        // With the playhead at 11 s, b spans x = 400..600.
        val playhead = 11_000_000L
        fun handle(x: Float) = geometry.handleAt(x, playhead, selectedIndex = 1, handlePx = 20f, slopPx = 10f)
        assertEquals(TrimEdge.START, handle(385f))
        assertEquals(TrimEdge.START, handle(405f))
        assertEquals(TrimEdge.END, handle(615f))
        assertNull(handle(500f))
        assertNull(geometry.handleAt(385f, playhead, selectedIndex = null, handlePx = 20f, slopPx = 10f))

        // Zoomed far out, b is 4 px wide: the nearer handle wins.
        val far = TimelineGeometry(listOf(a, b, c), 2f / 1_000_000, viewWidthPx = 1000f)
        assertEquals(TrimEdge.START, far.handleAt(492f, playhead, 1, 20f, 10f))
        assertEquals(TrimEdge.END, far.handleAt(508f, playhead, 1, 20f, 10f))
    }

    @Test
    fun `thumbnails sit on a grid of source times`() {
        val tiles = geometry.tiles(fromUs = 0, toUs = 2_000_000, minTilePx = 40f)
        // 0.5 s tiles are 50 px wide, the first step of at least 40 px.
        assertEquals(listOf(0L, 500_000L, 1_000_000L, 1_500_000L), tiles.map { it.frameUs })
        assertEquals(listOf(0L, 500_000L, 1_000_000L, 1_500_000L), tiles.map { it.startUs })
        assertTrue(tiles.first().atClipStart)

        // At 2×, a second of source is 50 px, so b's tiles are a second of source apart.
        val bTiles = geometry.tiles(fromUs = 10_000_000, toUs = 12_000_000, minTilePx = 40f).filter { it.clipId == "b" }
        assertEquals(listOf(0L, 1_000_000L, 2_000_000L, 3_000_000L), bTiles.map { it.frameUs })
        assertEquals(listOf(10_000_000L, 10_500_000L, 11_000_000L, 11_500_000L), bTiles.map { it.startUs })
        assertTrue(bTiles.last().atClipEnd)
    }

    @Test
    fun `trimmed clips keep the grid, cut at their edges`() {
        val trimmed = a.copy(trimStartUs = 1_200_000, trimEndUs = 3_000_000)
        val tiles = TimelineGeometry(listOf(trimmed), pxPerUs, 1000f).tiles(0, 10_000_000, 40f)

        assertEquals(listOf(1_000_000L, 1_500_000L, 2_000_000L, 2_500_000L), tiles.map { it.frameUs })
        assertEquals(listOf(0L, 300_000L, 800_000L, 1_300_000L), tiles.map { it.startUs })
        assertEquals(1_800_000L, tiles.last().endUs)
        assertTrue(tiles.first().atClipStart)
        assertTrue(tiles.last().atClipEnd)
    }

    @Test
    fun `thumbnail steps grow as the timeline zooms out`() {
        assertEquals(500_000L, Thumbnails.stepUs(speed = 1f, pxPerUs = pxPerUs, minTilePx = 40f))
        assertEquals(5_000_000L, Thumbnails.stepUs(speed = 1f, pxPerUs = 10f / 1_000_000, minTilePx = 40f))
        assertEquals(250_000L, Thumbnails.stepUs(speed = 0.5f, pxPerUs = pxPerUs, minTilePx = 40f))
    }

    @Test
    fun `ruler labels are spaced out and start at zero`() {
        assertEquals(2_000_000L, Ruler.labelStepUs(pxPerUs, minSpacingPx = 150f))
        assertEquals(listOf(0L, 2_000_000L, 4_000_000L, 6_000_000L), Ruler.labelTimes(-1_000_000, 7_000_000, 2_000_000))
        // The label just before the range is included, so it can show partly at the left edge.
        assertEquals(listOf(2_000_000L, 4_000_000L, 6_000_000L), Ruler.labelTimes(3_000_000, 7_000_000, 2_000_000))
    }

    @Test
    fun `a dragged clip lands in the slot under the finger`() {
        val start = ReorderLayout.start(fromIndex = 1, count = 3, fingerX = 500f, slotPx = 100f, viewWidthPx = 1000f)
        // Three slots fit, so the strip is centered: 350..650.
        assertEquals(350f, start.originX, 0.001f)
        assertEquals(1, start.targetIndex)

        val moved = start.copy(fingerX = 260f)
        assertEquals(0, moved.targetIndex)
        assertArrayEquals(intArrayOf(1, 0, 2), moved.slots())

        // A long strip puts the pressed clip under the finger.
        val long = ReorderLayout.start(fromIndex = 10, count = 20, fingerX = 500f, slotPx = 100f, viewWidthPx = 1000f)
        assertEquals(-550f, long.originX, 0.001f)
        assertEquals(10, long.targetIndex)
        // ...without empty space at the ends.
        assertEquals(0f, ReorderLayout.start(0, 20, 80f, 100f, 1000f).originX, 0.001f)
    }

    @Test
    fun `speed slider works in doublings and snaps to normal speed`() {
        assertEquals(0f, SpeedScale.toPosition(0.125f), 0.0001f)
        assertEquals(1f, SpeedScale.toPosition(4f), 0.0001f)
        assertEquals(0.6f, SpeedScale.toPosition(1f), 0.0001f)
        assertEquals(1f, SpeedScale.fromPosition(0.6f))
        assertEquals(1f, SpeedScale.fromPosition(0.605f))
        assertEquals(0.5f, SpeedScale.fromPosition(SpeedScale.toPosition(0.5f)), 0.0001f)
        assertEquals(2f, SpeedScale.fromPosition(0.8f), 0.0001f)
    }

    @Test
    fun `labels use as few digits as needed`() {
        assertEquals("0.5×", speedLabel(0.5f))
        assertEquals("0.125×", speedLabel(0.125f))
        assertEquals("2×", speedLabel(2f))
        assertEquals("240", fpsLabel(240f))
        assertEquals("29.97", fpsLabel(29.97f))
    }
}
