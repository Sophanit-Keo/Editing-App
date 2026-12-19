package io.github.sophanitkeo.editingapp.core.activity

import io.github.sophanitkeo.editingapp.core.activity.TestFit.Point
import io.github.sophanitkeo.editingapp.core.activity.TestFit.START_MS
import io.github.sophanitkeo.editingapp.core.activity.TestFit.Session
import io.github.sophanitkeo.editingapp.core.model.Sport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FitActivityTest {

    private fun at(seconds: Int): Long = START_MS + seconds * 1000L

    @Test
    fun `reads a run with its records, pauses, totals and time zone`() {
        val track = FitActivity.decode(TestFit.run())
        assertEquals(Sport.RUNNING, track.sport)
        assertEquals("Run", track.name)
        assertEquals(START_MS, track.startEpochMs)
        assertEquals(at(600), track.endEpochMs)
        assertEquals(120, track.utcOffsetMinutes)
        assertEquals(542, track.sampleCount)

        assertEquals(300.0, track.distanceAt(at(100))!!, 1e-9)
        // The timer was stopped from 5:00 to 6:00: no distance and no time on the timer then.
        assertEquals(900.0, track.distanceAt(at(330))!!, 1e-9)
        assertEquals(340.0, track.timerSecondsAt(at(400))!!, 1e-9)
        assertTrue(track.isPausedAt(at(330)))

        assertEquals(1000.0 / 3.0, track.paceAt(at(100))!!, 1e-6)
        assertEquals(0.0, track.speedAt(at(330)))
        assertNull(track.paceAt(at(330)))
        assertEquals(142.0, track.heartRateAt(at(120))!!, 1e-9)
        assertEquals(102.0, track.altitudeAt(at(120))!!, 1e-9)
    }

    @Test
    fun `running cadence counts steps, both legs`() {
        val track = FitActivity.decode(TestFit.run())
        // 85.5 strides a minute.
        assertEquals(171.0, track.cadenceAt(at(100))!!, 1e-9)
        assertEquals(170.0, track.summary.avgCadence!!, 1e-9)
    }

    @Test
    fun `the watch's totals win and the climbing so far adds up to them`() {
        val track = FitActivity.decode(TestFit.run())
        val summary = track.summary
        assertEquals(1620.0, summary.distanceM)
        assertEquals(540.0, summary.timerTimeS)
        assertEquals(600.0, summary.elapsedTimeS)
        assertEquals(9.0, summary.elevationGainM)
        assertEquals(3.0, summary.avgSpeedMps)
        assertEquals(3.2, summary.maxSpeedMps)
        assertEquals(144.0, summary.avgHeartRate)
        assertEquals(149.0, summary.maxHeartRate)
        assertEquals(120.0, summary.calories)
        assertEquals(9.0, track.elevationGainAt(at(600))!!, 1e-9)
        assertEquals(0.0, track.elevationGainAt(at(0))!!, 1e-9)
    }

    @Test
    fun `compressed timestamps give the same activity`() {
        val plain = FitActivity.decode(TestFit.run())
        val compressed = FitActivity.decode(TestFit.run(compressedTimestamps = true))
        assertEquals(plain.sampleCount, compressed.sampleCount)
        assertEquals(plain.endEpochMs, compressed.endEpochMs)
        for (seconds in listOf(0, 17, 100, 333, 361, 599)) {
            assertEquals(plain.distanceAt(at(seconds)), compressed.distanceAt(at(seconds)), "at $seconds s")
            assertEquals(plain.heartRateAt(at(seconds)), compressed.heartRateAt(at(seconds)), "at $seconds s")
        }
    }

    @Test
    fun `a run heading north draws as an upright line`() {
        val track = FitActivity.decode(TestFit.run())
        val route = assertNotNull(track.route)
        assertTrue(track.hasRoute)
        // A straight line needs only its two ends.
        assertEquals(2, route.pointCount)
        assertEquals(0.25f, route.aspect, 1e-6f)
        assertEquals(0.5f, route.x(0), 1e-4f)
        // North is up: the start is at the bottom.
        assertEquals(1f, route.y(0), 1e-4f)
        assertEquals(0f, route.y(1), 1e-4f)
        // Halfway through the pause, 900 of 1620 m are done.
        val marker = assertNotNull(track.routeMarkerAt(at(330)))
        assertEquals(1f - 900f / 1620f, marker.y, 1e-3f)
    }

    @Test
    fun `reads a ride's power and pedal cadence and works out totals without a session`() {
        val points = (0..60).map { second ->
            Point(
                seconds = second,
                distanceM = 8.0 * second,
                altitudeM = 50.0,
                speedMps = 8.0,
                cadence = 90,
                powerW = 200,
                heartRate = 130,
            )
        }
        val track = FitActivity.decode(TestFit.activity(points, sport = 2, sportName = "Bike"))
        assertEquals(Sport.CYCLING, track.sport)
        assertEquals(90.0, track.cadenceAt(at(30))!!, 1e-9)
        assertEquals(200.0, track.powerAt(at(30))!!, 1e-9)
        assertEquals(8.0, track.speedAt(at(30))!!, 1e-9)
        assertNull(track.route)
        val summary = track.summary
        assertEquals(480.0, summary.distanceM!!, 1e-9)
        assertEquals(60.0, summary.timerTimeS!!, 1e-9)
        assertEquals(8.0, summary.avgSpeedMps!!, 1e-9)
        assertEquals(200.0, summary.avgPowerW!!, 1e-9)
        assertEquals(130.0, summary.avgHeartRate!!, 1e-9)
        assertNull(summary.calories)
    }

    @Test
    fun `reads heights from older watches`() {
        val points = (0..10).map { Point(seconds = it, altitudeM = 1200.0 + it) }
        val track = FitActivity.decode(TestFit.activity(points, plainAltitude = true))
        assertEquals(1205.0, track.altitudeAt(at(5))!!, 1e-9)
    }

    @Test
    fun `adds up the sessions of a multisport activity`() {
        val points = (0..400).map { Point(seconds = it, distanceM = it * 6.75, heartRate = 135) }
        val sessions = listOf(
            Session(sport = 1, elapsedS = 100.0, timerS = 100.0, distanceM = 300.0, avgHeartRate = 150),
            Session(sport = 2, startSeconds = 100, elapsedS = 300.0, timerS = 300.0, distanceM = 2400.0, avgHeartRate = 130),
        )
        val track = FitActivity.decode(TestFit.activity(points, sport = 18, sessions = sessions))
        assertEquals(Sport.OTHER, track.sport)
        assertEquals(2700.0, track.summary.distanceM!!, 1e-9)
        assertEquals(400.0, track.summary.timerTimeS!!, 1e-9)
        assertEquals(135.0, track.summary.avgHeartRate!!, 1e-9)
        assertEquals(6.75, track.summary.avgSpeedMps!!, 1e-9)
    }

    @Test
    fun `a FIT file without records is no activity`() {
        val bytes = FitWriter()
            .define(0, global = 0, fields = listOf(FitField(0, FitType.ENUM)))
            .data(0, 6)
            .bytes()
        assertFailsWith<ActivityFileException> { FitActivity.decode(bytes) }
    }

    @Test
    fun `maps FIT sports to the app's`() {
        assertEquals(Sport.RUNNING, FitActivity.sportOf(1))
        assertEquals(Sport.CYCLING, FitActivity.sportOf(2))
        assertEquals(Sport.CYCLING, FitActivity.sportOf(21))
        assertEquals(Sport.TENNIS, FitActivity.sportOf(8))
        assertEquals(Sport.OTHER, FitActivity.sportOf(5))
        assertEquals(Sport.OTHER, FitActivity.sportOf(null))
    }
}
