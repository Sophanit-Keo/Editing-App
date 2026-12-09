package io.github.sophanitkeo.editingapp.core.render

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.image
import io.github.sophanitkeo.editingapp.core.model.ClipKeyframes
import io.github.sophanitkeo.editingapp.core.model.Easing
import io.github.sophanitkeo.editingapp.core.model.Key
import io.github.sophanitkeo.editingapp.core.project
import io.github.sophanitkeo.editingapp.core.timeline.TimelineMath
import io.github.sophanitkeo.editingapp.core.timeline.durationUs
import io.github.sophanitkeo.editingapp.core.video
import kotlin.math.abs
import kotlin.math.floor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SpeedRampTest {
    // Normal speed until 1 s of the source, slowing evenly (in doublings) to a quarter by 2 s, and a quarter after.
    private val slowDown = listOf(Key(SEC, 1f, Easing.LINEAR), Key(2 * SEC, 0.25f))

    private fun spanEnd(ramp: SpeedRamp, index: Int): Long =
        if (index + 1 < ramp.spanCount) ramp.spanStartUs(index + 1) else ramp.sourceLengthUs

    @Test
    fun `speeds go from keyframe to keyframe in doublings, holding the first before it and the last after it`() {
        assertEquals(1f, SpeedRamp.lerp(0.25f, 4f, 0.5f), 1e-5f)
        assertEquals(0.5f, SpeedRamp.lerp(0.25f, 1f, 0.5f), 1e-5f)
        assertEquals(1f, SpeedRamp.speedAt(slowDown, 0))
        assertEquals(0.5f, SpeedRamp.speedAt(slowDown, 1_500_000), 1e-5f)
        assertEquals(0.25f, SpeedRamp.speedAt(slowDown, 5 * SEC))
        // Hold keeps a speed until the next keyframe.
        val held = listOf(Key(0, 2f, Easing.HOLD), Key(SEC, 0.5f))
        assertEquals(2f, SpeedRamp.speedAt(held, 999_000))
        assertEquals(0.5f, SpeedRamp.speedAt(held, SEC))
    }

    @Test
    fun `a ramp plays spans of one speed on a grid of the source, one span for a stretch at one speed`() {
        val ramp = SpeedRamp.of(0, 3 * SEC, slowDown)
        val speeds = (0 until ramp.spanCount).map { ramp.spanSpeed(it) }
        // One span at normal speed up to the slow-down, one a step through it, and one at a quarter after it.
        assertEquals(1f, speeds.first())
        assertEquals(0.25f, speeds.last())
        assertEquals(speeds.sortedDescending(), speeds)
        assertEquals(speeds.distinct(), speeds)
        assertEquals(32, ramp.spanCount)
        assertEquals(0L, ramp.spanStartUs(0))
        assertTrue((1 until ramp.spanCount).all { ramp.spanStartUs(it) % SpeedRamp.STEP_US == 0L })
        assertEquals(1f, ramp.fastest)
        assertEquals(0.25f, ramp.slowest)
        // What Media3 asks of it: the speed at a moment, and when it next changes.
        assertEquals(1f, ramp.speedAt(500_000))
        assertEquals(0.25f, ramp.speedAt(2_500_000))
        assertEquals(ramp.spanStartUs(1), ramp.nextChangeUs(0))
        assertEquals(ramp.spanStartUs(2), ramp.nextChangeUs(ramp.spanStartUs(1)))
        assertNull(ramp.nextChangeUs(2_500_000))
    }

    @Test
    fun `its length and moments are worked out as Media3 works them out`() {
        val ramp = SpeedRamp.of(0, 3 * SEC, slowDown)
        // Media3 adds up each span's length at its speed and rounds down once.
        var total = 0.0
        for (i in 0 until ramp.spanCount) total += (spanEnd(ramp, i) - ramp.spanStartUs(i)).toDouble() / ramp.spanSpeed(i)
        assertEquals(floor(total).toLong(), ramp.durationUs)
        // 1 s at normal speed, 3 / ln 4 s slowing down, and 4 s for the last second.
        assertTrue(abs(ramp.durationUs - 7_164_000) < 30_000, "${ramp.durationUs}")

        assertEquals(0L, ramp.sourceUs(0))
        assertEquals(0L, ramp.offsetUs(0))
        assertEquals(500_000L, ramp.sourceUs(500_000))
        // The last span plays at a quarter: half a second of the source after it starts is 2 s of the timeline.
        val last = ramp.spanCount - 1
        val lastStartUs = ramp.offsetUs(ramp.spanStartUs(last))
        assertEquals(ramp.spanStartUs(last) + 500_000, ramp.sourceUs(lastStartUs + 2 * SEC))
        // Both ways, as near as rounding allows: a microsecond of the source is 4 of the timeline at a quarter.
        for (offsetUs in listOf(0L, 400_000L, 1_234_567L, 3 * SEC, 7 * SEC)) {
            assertTrue(abs(ramp.offsetUs(ramp.sourceUs(offsetUs)) - offsetUs) <= 4, "$offsetUs")
        }
        val moments = (0..60).map { ramp.sourceUs(it * 120_000L) }
        assertEquals(moments.sorted(), moments)
    }

    @Test
    fun `a trimmed or split clip keeps the speeds of what is left`() {
        val whole = SpeedRamp.of(0, 3 * SEC, slowDown)
        val trimmed = SpeedRamp.of(1_200_000, 3 * SEC, slowDown)
        assertEquals(whole.speedAt(1_500_000), trimmed.speedAt(300_000))
        assertEquals(1_200_000L, trimmed.sourceUs(0))
        // Split anywhere, the two parts last as long as the whole.
        for (cutUs in listOf(700_000L, 1_500_000L, 1_516_666L, 2_600_000L)) {
            val parts = SpeedRamp.of(0, cutUs, slowDown).durationUs + SpeedRamp.of(cutUs, 3 * SEC, slowDown).durationUs
            assertTrue(abs(parts - whole.durationUs) <= 2, "$cutUs: $parts")
        }
    }

    @Test
    fun `keyframes at one speed play like that speed, and ramps are kept for the clips measured most`() {
        val half = SpeedRamp.of(SEC, 4 * SEC, listOf(Key(2 * SEC, 0.5f)))
        assertEquals(1, half.spanCount)
        assertEquals(6 * SEC, half.durationUs)
        assertEquals(2 * SEC, half.sourceUs(2 * SEC))
        assertEquals(4 * SEC, half.offsetUs(3 * SEC))
        assertSame(SpeedRamp.of(0, 3 * SEC, slowDown), SpeedRamp.of(0, 3 * SEC, slowDown.toList()))
    }

    @Test
    fun `a video with speed keyframes lasts as its ramp says, and the timeline finds its moments through it`() {
        val ramped = video("v", 3).copy(keyframes = ClipKeyframes(speed = slowDown))
        val clips = project(video("a", 2), ramped).clips
        val ramp = assertNotNull(SpeedRamp.of(ramped))
        assertEquals(ramp.durationUs, TimelineMath.durationUs(ramped))
        assertEquals(2 * SEC + ramp.durationUs, project(video("a", 2), ramped).durationUs)
        assertEquals(500_000L, TimelineMath.locate(clips, 2_500_000)?.sourceUs)
        assertEquals(2 * SEC + ramp.offsetUs(2_500_000), TimelineMath.toTimelineUs(clips, "v", 2_500_000))
        assertEquals(2_500_000L, TimelineMath.locate(clips, 2 * SEC + ramp.offsetUs(2_500_000))?.sourceUs)
        assertEquals(0.25f, ClipMotion.speedAt(ramped, 2_500_000))
        assertEquals(ramp.sourceUs(SEC), ClipMotion.sourceUs(ramped, SEC))

        // A photo has no speed: its speed keyframes count for nothing.
        val photo = image("i").copy(keyframes = ClipKeyframes(speed = slowDown))
        assertNull(SpeedRamp.of(photo))
        assertEquals(3 * SEC, TimelineMath.durationUs(photo))
        assertEquals(1f, ClipMotion.speedAt(photo, 2_500_000))
    }
}
