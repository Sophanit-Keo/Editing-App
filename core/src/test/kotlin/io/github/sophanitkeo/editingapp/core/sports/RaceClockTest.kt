package io.github.sophanitkeo.editingapp.core.sports

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.image
import io.github.sophanitkeo.editingapp.core.model.ClockFormat
import io.github.sophanitkeo.editingapp.core.model.RaceClockConfig
import io.github.sophanitkeo.editingapp.core.project
import io.github.sophanitkeo.editingapp.core.timeline.ClipKeyEdits
import io.github.sophanitkeo.editingapp.core.timeline.SpeedRampPreset
import io.github.sophanitkeo.editingapp.core.timeline.TimelineMath
import io.github.sophanitkeo.editingapp.core.timeline.VideoEdits
import io.github.sophanitkeo.editingapp.core.video
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RaceClockTest {
    private val gun = 1_700_000_000_000L

    // a was recorded from 60 s after the start; b, from another camera, from 5 minutes after the start.
    private val a = video("a", 10, uri = "cam1", recordedAtEpochMs = gun + 60_000)
    private val b = video("b", 20, uri = "cam2", recordedAtEpochMs = gun + 300_000)
    private val config = RaceClockConfig(gunTimeEpochMs = gun)

    @Test
    fun `race time is recording time minus gun time`() {
        val p = project(a, b)
        assertEquals(60 * SEC, RaceClock.anchorUs(config, "cam1", gun + 60_000))
        assertEquals(60 * SEC, RaceClock.raceTimeUsAt(p, config, 0))
        assertEquals(65 * SEC, RaceClock.raceTimeUsAt(p, config, 5 * SEC))
        assertEquals(302 * SEC, RaceClock.raceTimeUsAt(p, config, 12 * SEC))
    }

    @Test
    fun `the clock runs at real speed during slow motion`() {
        val slow = VideoEdits.setSpeed(project(a), "a", 0.5f)
        assertEquals(65 * SEC, RaceClock.raceTimeUsAt(slow, config, 10 * SEC))
    }

    @Test
    fun `the clock runs at real speed through a speed ramp`() {
        // Hero time around 5 s of a: however fast it plays, the clock shows the moment filmed.
        val ramped = ClipKeyEdits.applySpeedRamp(project(a), "a", SpeedRampPreset.HERO, 5 * SEC)
        for (sourceUs in listOf(SEC, 4_500_000L, 5 * SEC, 9 * SEC)) {
            val timelineUs = TimelineMath.toTimelineUs(ramped.clips, "a", sourceUs)!!
            val raceUs = RaceClock.raceTimeUsAt(ramped, config, timelineUs)!!
            assertTrue(abs(raceUs - (60 * SEC + sourceUs)) < 10, "at $sourceUs of a: $raceUs")
        }
    }

    @Test
    fun `the clock stops on a freeze frame and jumps back for a replay`() {
        // a until 5 s, the 2 s still, then the rest of a.
        val frozen = VideoEdits.insertFreezeFrame(project(a), 5 * SEC, "frame.jpg", "f", "a2")
        assertEquals(65 * SEC, RaceClock.raceTimeUsAt(frozen, config, 5 * SEC))
        assertEquals(65 * SEC, RaceClock.raceTimeUsAt(frozen, config, 6 * SEC + 500_000))
        assertEquals(66 * SEC, RaceClock.raceTimeUsAt(frozen, config, 8 * SEC))

        // The replay shows 3..5 s of a again.
        val replayed = VideoEdits.insertReplay(project(a), 5 * SEC, "r", "a2", lengthUs = 2 * SEC)
        assertEquals(63 * SEC, RaceClock.raceTimeUsAt(replayed, config, 5 * SEC))
    }

    @Test
    fun `no race time without a start time or on plain images`() {
        val p = project(a, image("i"))
        assertNull(RaceClock.raceTimeUsAt(p, RaceClockConfig(), 0))
        assertNull(RaceClock.raceTimeUsAt(p, config, 11 * SEC))
        assertNull(RaceClock.raceTimeUsAt(project(), config, 0))
        // No recording time in the file.
        assertNull(RaceClock.raceTimeUsAt(project(video("x", 5)), config, 0))
    }

    @Test
    fun `setting the clock by hand`() {
        val p = VideoEdits.splitAt(project(a, b), 4 * SEC, "a2")
        val set = assertNotNull(RaceClock.setClockAt(p, RaceClockConfig(), 2 * SEC, 100 * SEC))
        assertEquals(mapOf("cam1" to 98 * SEC), set.anchorsUs)
        assertEquals(100 * SEC, RaceClock.raceTimeUsAt(p, set, 2 * SEC))
        // Both halves of the split clip come from cam1, so both follow the new setting.
        assertEquals(105 * SEC, RaceClock.raceTimeUsAt(p, set, 7 * SEC))
        // A manual setting wins over the recording time.
        assertEquals(100 * SEC, RaceClock.raceTimeUsAt(p, config.copy(anchorsUs = set.anchorsUs), 2 * SEC))
        assertNull(RaceClock.setClockAt(project(image("i")), RaceClockConfig(), 0, SEC))
    }

    @Test
    fun `clock formats`() {
        assertEquals("1:05", RaceClock.format(65 * SEC, ClockFormat.AUTO))
        assertEquals("1:02:05", RaceClock.format(3725 * SEC, ClockFormat.AUTO))
        assertEquals("0:01:05", RaceClock.format(65 * SEC, ClockFormat.H_MM_SS))
        assertEquals("83:45", RaceClock.format(5025 * SEC, ClockFormat.M_SS))
        assertEquals("1:05.4", RaceClock.format(65_470_000, ClockFormat.WITH_TENTHS))
        assertEquals("0:00", RaceClock.format(-3 * SEC, ClockFormat.AUTO))
    }

    @Test
    fun `setting the clock on a clip with a recording time sets the start time for the other clips too`() {
        // Clips from one phone: a from 60 s into the race, c from 90 s.
        val c = video("c", 10, uri = "cam1-c", recordedAtEpochMs = gun + 90_000)
        val p = project(a, c)
        // At 4 s into a, the race clock is set to 1:10, so the race started 6 s earlier than its recording time says.
        val set = assertNotNull(RaceClock.calibrateAt(p, RaceClockConfig(), 4 * SEC, 70 * SEC))
        assertEquals(gun - 6_000, set.gunTimeEpochMs)
        assertEquals(70 * SEC, RaceClock.raceTimeUsAt(p, set, 4 * SEC))
        assertEquals(66 * SEC, set.anchorsUs["cam1"])
        // c follows: it started recording 1:30 after the old start time, so 1:36 into the race.
        assertEquals(96 * SEC, RaceClock.raceTimeUsAt(p, set, 10 * SEC))
    }

    @Test
    fun `clips set by hand keep their setting when another clip is set`() {
        val p = project(a, b)
        val first = assertNotNull(RaceClock.calibrateAt(p, config, 12 * SEC, 400 * SEC))
        val second = assertNotNull(RaceClock.calibrateAt(p, first, 0, 0))
        assertEquals(400 * SEC, RaceClock.raceTimeUsAt(p, second, 12 * SEC))
        assertEquals(0L, RaceClock.raceTimeUsAt(p, second, 0))
    }

    @Test
    fun `setting the clock without a recording time applies to that file only`() {
        val plain = video("x", 10, uri = "cam3")
        val p = project(plain)
        val set = assertNotNull(RaceClock.calibrateAt(p, RaceClockConfig(), 2 * SEC, 30 * SEC))
        assertNull(set.gunTimeEpochMs)
        assertEquals(mapOf("cam3" to 28 * SEC), set.anchorsUs)
        assertNull(RaceClock.calibrateAt(project(image("i")), RaceClockConfig(), 0, 0))
    }
}

class DurationFormatTest {

    @Test
    fun `formats like a stopwatch`() {
        assertEquals("0:00", DurationFormat.formatSeconds(0.0))
        assertEquals("0:59", DurationFormat.formatSeconds(59.99))
        assertEquals("1:00:00", DurationFormat.formatSeconds(3600.0))
        assertEquals("0:01.3", DurationFormat.formatSeconds(1.3, showTenths = true))
        assertEquals("0:00", DurationFormat.formatSeconds(Double.NaN))
        assertEquals("60:00", DurationFormat.formatTenthsAsMinutes(36_000))
        assertEquals("2:00.5", DurationFormat.formatTenthsAsMinutes(1205, showTenths = true))
        assertEquals("0:00", DurationFormat.formatUs(-5))
        assertEquals("0:00:10", DurationFormat.formatUs(10 * SEC, forceHours = true))
    }
}
