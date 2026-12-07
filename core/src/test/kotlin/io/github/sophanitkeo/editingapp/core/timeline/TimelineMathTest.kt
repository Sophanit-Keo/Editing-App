package io.github.sophanitkeo.editingapp.core.timeline

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.image
import io.github.sophanitkeo.editingapp.core.project
import io.github.sophanitkeo.editingapp.core.video
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class TimelineMathTest {
    // a: a 10 s video. b: 4 s of video at half speed, so 8 s on the timeline. c: a still shown for 3 s.
    private val a = video("a", 10)
    private val b = video("b", 4).copy(speed = 0.5f)
    private val c = image("c", 3)
    private val clips = listOf(a, b, c)

    private fun locate(timelineUs: Long, preferPrevious: Boolean = false): TimelineMath.Location =
        assertNotNull(TimelineMath.locate(clips, timelineUs, preferPrevious))

    @Test
    fun `durations account for trim and speed`() {
        assertEquals(10 * SEC, TimelineMath.durationUs(a))
        assertEquals(8 * SEC, TimelineMath.durationUs(b))
        assertEquals(3 * SEC, TimelineMath.durationUs(c))
        assertEquals(21 * SEC, TimelineMath.totalDurationUs(clips))
        assertEquals(21 * SEC, project(a, b, c).durationUs)
        val trimmedAndFast = video("d", 10).copy(trimStartUs = 2 * SEC, trimEndUs = 8 * SEC, speed = 2f)
        assertEquals(3 * SEC, TimelineMath.durationUs(trimmedAndFast))
    }

    @Test
    fun `clip start times`() {
        assertContentEquals(longArrayOf(0, 10 * SEC, 18 * SEC), TimelineMath.startTimesUs(clips))
        assertEquals(18 * SEC, TimelineMath.clipStartUs(clips, "c"))
        assertNull(TimelineMath.clipStartUs(clips, "missing"))
    }

    @Test
    fun `locate finds the clip and the moment inside it`() {
        val inB = locate(12 * SEC)
        assertEquals(1, inB.index)
        assertEquals("b", inB.clip.id)
        assertEquals(10 * SEC, inB.clipStartUs)
        assertEquals(2 * SEC, inB.offsetUs)
        // At half speed, 2 s of timeline show 1 s of the source.
        assertEquals(SEC, inB.sourceUs)
    }

    @Test
    fun `at a boundary the later clip wins unless the earlier one is preferred`() {
        val later = locate(10 * SEC)
        assertEquals("b", later.clip.id)
        assertEquals(0L, later.offsetUs)
        val earlier = locate(10 * SEC, preferPrevious = true)
        assertEquals("a", earlier.clip.id)
        assertEquals(10 * SEC, earlier.offsetUs)
        assertEquals(10 * SEC, earlier.sourceUs)
    }

    @Test
    fun `positions outside the timeline snap to its ends`() {
        val before = locate(-5 * SEC)
        assertEquals(0, before.index)
        assertEquals(0L, before.offsetUs)
        val after = locate(99 * SEC)
        assertEquals(2, after.index)
        assertEquals(18 * SEC, after.clipStartUs)
        assertEquals(3 * SEC, after.offsetUs)
        val atEnd = locate(21 * SEC)
        assertEquals(2, atEnd.index)
        assertEquals(3 * SEC, atEnd.offsetUs)
        assertNull(TimelineMath.locate(emptyList(), 0))
    }

    @Test
    fun `source position respects trim start and speed`() {
        val clip = video("d", 10).copy(trimStartUs = 2 * SEC, trimEndUs = 8 * SEC, speed = 2f)
        val location = assertNotNull(TimelineMath.locate(listOf(clip), SEC))
        assertEquals(4 * SEC, location.sourceUs)
    }

    @Test
    fun `timeline position of a source moment`() {
        assertEquals(12 * SEC, TimelineMath.toTimelineUs(clips, "b", SEC))
        // Moments outside the trimmed range snap to the clip's nearest edge.
        assertEquals(18 * SEC, TimelineMath.toTimelineUs(clips, "b", 9 * SEC))
        assertEquals(10 * SEC, TimelineMath.toTimelineUs(clips, "b", -1))
        assertNull(TimelineMath.toTimelineUs(clips, "missing", 0))
    }

    @Test
    fun `locate and toTimelineUs undo each other`() {
        for (t in listOf(0L, 3 * SEC, 10 * SEC, 12 * SEC, 17 * SEC, 19 * SEC, 20 * SEC + 500_000)) {
            val location = locate(t)
            assertEquals(t, TimelineMath.toTimelineUs(clips, location.clip.id, location.sourceUs), "at $t")
        }
    }
}
