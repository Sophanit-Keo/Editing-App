package io.github.sophanitkeo.editingapp.feature.videoeditor.timeline

import androidx.compose.ui.graphics.Color
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.ClipKeyframes
import io.github.sophanitkeo.editingapp.core.model.Easing
import io.github.sophanitkeo.editingapp.core.model.Key
import io.github.sophanitkeo.editingapp.core.model.Transition
import io.github.sophanitkeo.editingapp.core.model.TransitionType
import io.github.sophanitkeo.editingapp.core.timeline.TimelineMath
import io.github.sophanitkeo.editingapp.feature.videoeditor.SpeedScale
import io.github.sophanitkeo.editingapp.feature.videoeditor.TrimEdge
import io.github.sophanitkeo.editingapp.feature.videoeditor.fpsLabel
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun `cuts between clips have buttons where there's room`() {
        // With the playhead at 11 s, the cuts are at x = 400 (a | b) and 600 (b | c); b is 200 px wide.
        val playhead = 11_000_000L
        assertEquals(400f, geometry.cutX(0, playhead), 0.001f)
        assertEquals(600f, geometry.cutX(1, playhead), 0.001f)
        assertTrue(geometry.showsCut(0, minClipPx = 48f))
        assertTrue(geometry.showsCut(1, minClipPx = 48f))
        // The last clip has no cut after it.
        assertFalse(geometry.showsCut(2, minClipPx = 48f))
        // Too narrow to leave room for the clip itself.
        assertFalse(geometry.showsCut(0, minClipPx = 250f))
        // The selected clip's trim handles take the place of the cuts at its ends.
        assertFalse(geometry.showsCut(0, minClipPx = 48f, selectedIndex = 1))
        assertFalse(geometry.showsCut(1, minClipPx = 48f, selectedIndex = 1))
        assertTrue(geometry.showsCut(1, minClipPx = 48f, selectedIndex = 0))
    }

    @Test
    fun `a tap near a cut's button finds the cut`() {
        val playhead = 11_000_000L
        fun cut(x: Float, selectedIndex: Int? = null) =
            geometry.cutAt(x, playhead, halfWidthPx = 16f, minClipPx = 48f, selectedIndex = selectedIndex)
        assertEquals(0, cut(400f))
        assertEquals(0, cut(388f))
        assertEquals(1, cut(612f))
        assertNull(cut(500f))
        assertNull(cut(420f))
        assertNull(cut(400f, selectedIndex = 0))
        // Zoomed far out, b is 4 px wide: neither cut has room for a button.
        val far = TimelineGeometry(listOf(a, b, c), 2f / 1_000_000, viewWidthPx = 1000f)
        assertNull(far.cutAt(498f, playhead, 16f, 48f))
    }

    @Test
    fun `transitions play as long as both clips allow`() {
        val fade = Transition(TransitionType.FADE, 1_000_000)
        val spin = Transition(TransitionType.SPIN, 2_000_000)
        val clips = listOf(a.copy(transition = fade), b.copy(transition = spin), c.copy(transition = fade))
        val withTransitions = TimelineGeometry(clips, pxPerUs, viewWidthPx = 1000f)
        // b lasts 2 s, so its spin into c can't be longer; c ends the video.
        assertEquals(listOf(fade, spin, null), withTransitions.transitions)
        assertEquals(listOf(null, null, null), geometry.transitions)
    }

    // Two lanes of overlay bars, from y = 100: lane 0 is 100..117, lane 1 is 120..137.
    private val lanes = LaneLayout(count = 2, topPx = 100f, pitchPx = 20f, barHeightPx = 17f)
    private val text = OverlayBar("t", 1_000_000, 4_000_000, lane = 0, label = "GO", color = Color.Blue)
    private val score = OverlayBar("s", 0, 15_000_000, lane = 1, label = "A · B", color = Color.Red)
    private val badge = OverlayBar("b", 4_000_000, 4_050_000, lane = 0, label = "PB", color = Color.Magenta)
    private val bars = listOf(text, score, badge)

    @Test
    fun `overlay lanes are found by height`() {
        // The gap above each lane counts for it; below the last lane, the last one answers.
        assertNull(lanes.laneAt(96f))
        assertEquals(0, lanes.laneAt(98f))
        assertEquals(0, lanes.laneAt(116f))
        assertEquals(1, lanes.laneAt(118f))
        assertEquals(1, lanes.laneAt(400f))
        assertNull(LaneLayout(count = 0, topPx = 100f, pitchPx = 20f, barHeightPx = 17f).laneAt(110f))
    }

    @Test
    fun `overlay bars are found in their lanes, and short ones are easier to hit`() {
        // With the playhead at 5 s, the text spans x = 100..400 and the badge x = 400..405.
        val playhead = 5_000_000L
        fun bar(x: Float, y: Float) = lanes.barAt(bars, geometry, x, y, playhead, minWidthPx = 24f)?.id
        assertEquals("t", bar(250f, 105f))
        assertEquals("s", bar(250f, 125f))
        assertNull(bar(600f, 105f))
        // The badge answers as if 24 px wide, and on top of the text where they meet.
        assertEquals("b", bar(412f, 105f))
        assertEquals("b", bar(398f, 105f))
        assertEquals("t", bar(380f, 105f))
    }

    @Test
    fun `overlay handles sit just outside the selected bar, in its lane`() {
        val playhead = 5_000_000L
        fun handle(x: Float, y: Float) = lanes.handleAt(text, geometry, x, y, playhead, handlePx = 20f, slopPx = 10f)
        assertEquals(TrimEdge.START, handle(85f, 108f))
        assertEquals(TrimEdge.END, handle(415f, 108f))
        assertNull(handle(250f, 108f))
        // A little above or below the bar still counts; the next lane down doesn't.
        assertEquals(TrimEdge.START, handle(85f, 92f))
        assertNull(handle(85f, 131f))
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

    // r plays 0..4 s of its file at 2x, then 4..8 s at half speed: for 2 s, then 8 s.
    private val ramped = Clip.video("r", "content://r", 8_000_000).copy(
        keyframes = ClipKeyframes(speed = listOf(Key(0, 2f, Easing.HOLD), Key(4_000_000, 0.5f))),
    )

    @Test
    fun `a ramped clip's thumbnails follow its speeds, each on its own step of the source`() {
        val tiles = TimelineGeometry(listOf(ramped), pxPerUs, 1000f).tiles(0, 20_000_000, 40f)
        // At 2x a second of the file is 50 px; at half speed a quarter of a second is.
        val frames = (0L until 4L).map { it * 1_000_000 } + (0L until 16L).map { 4_000_000 + it * 250_000 }
        assertEquals(frames, tiles.map { it.frameUs })
        assertEquals(listOf(0L, 500_000L, 1_000_000L, 1_500_000L), tiles.take(4).map { it.startUs })
        assertTrue(tiles.all { (it.endUs - it.startUs) * pxPerUs in 49f..51f })
        assertTrue(tiles.zipWithNext().all { (one, next) -> one.endUs == next.startUs })
        assertTrue(tiles.first().atClipStart)
        assertTrue(tiles.last().atClipEnd)
        assertEquals(TimelineMath.durationUs(ramped), tiles.last().endUs)

        // Trimmed, it keeps the frames it had; scrolled, it shows just the ones in view.
        val trimmed = TimelineGeometry(listOf(ramped.copy(trimStartUs = 1_200_000)), pxPerUs, 1000f).tiles(0, 20_000_000, 40f)
        assertEquals(frames.drop(1), trimmed.map { it.frameUs })
        val inView = TimelineGeometry(listOf(ramped), pxPerUs, 1000f).tiles(5_000_000, 6_000_000, 40f)
        assertEquals(tiles.filter { it.endUs > 5_000_000 && it.startUs < 6_000_000 }, inView)
    }

    @Test
    fun `trim handles follow the finger through a ramp`() {
        // The end dragged 1 s in takes off half a second of the file at half speed; the start dragged 1 s in, 2 s at 2x.
        assertEquals(-500_000L, trimDeltaUs(ramped, TrimEdge.END, -1_000_000f))
        assertEquals(2_000_000L, trimDeltaUs(ramped, TrimEdge.START, 1_000_000f))
        // Past the clip's start, at the speed it has there.
        assertEquals(-1_000_000L, trimDeltaUs(ramped, TrimEdge.START, -500_000f))
        // At one speed, as fast as the clip plays.
        assertEquals(1_000_000L, trimDeltaUs(b, TrimEdge.END, 500_000f))
        assertEquals(-250_000L, trimDeltaUs(a, TrimEdge.START, -250_000f))
    }

    @Test
    fun `clips show their speed, and a ramp from its slowest to its fastest`() {
        assertEquals("0.5×–2×", speedRangeLabel(ramped))
        assertEquals("2×", speedRangeLabel(b))
        assertNull(speedRangeLabel(a))
        assertNull(speedRangeLabel(c))
        assertEquals("0.5×", speedRangeLabel(a.copy(keyframes = ClipKeyframes(speed = listOf(Key(0, 0.5f))))))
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
