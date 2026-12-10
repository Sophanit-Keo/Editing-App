package io.github.sophanitkeo.editingapp.core.activity

import io.github.sophanitkeo.editingapp.core.model.ActivitySummary
import io.github.sophanitkeo.editingapp.core.model.StatType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ActivityTrackTest {
    private val start = 1_791_096_000_000L

    private fun at(seconds: Double): Long = start + (seconds * 1000).toLong()

    private fun at(seconds: Int): Long = start + seconds * 1000L

    /** A minute at 4 m/s, a sample a second. */
    private fun steady(extra: (Int) -> ActivitySample = { ActivitySample(at(it)) }): ActivityTrack =
        ActivityTrack.of((0..60).map { extra(it).copy(epochMs = at(it), distanceM = 4.0 * it) })

    @Test
    fun `interpolates totals between samples and holds them just outside the recording`() {
        val track = steady()
        assertEquals(42.0, track.distanceAt(at(10.5))!!, 1e-9)
        assertEquals(10.5, track.timerSecondsAt(at(10.5))!!, 1e-9)
        // Just before the start nothing is done yet; just after the finish everything is.
        assertEquals(0.0, track.distanceAt(at(-60))!!, 1e-9)
        assertEquals(240.0, track.distanceAt(at(120))!!, 1e-9)
        assertEquals(60.0, track.timerSecondsAt(at(120))!!, 1e-9)
        // Footage hours away belongs to another day.
        assertNull(track.distanceAt(start - ActivityTrack.GRACE_MS - 1))
        assertNull(track.timerSecondsAt(at(60) + ActivityTrack.GRACE_MS + 1))
        assertEquals(at(0), track.heldWithin(at(-5)))
        assertEquals(at(60), track.heldWithin(at(65)))
        assertEquals(at(30), track.heldWithin(at(30)))
        assertNull(track.heldWithin(at(60) + ActivityTrack.GRACE_MS + 1))
    }

    @Test
    fun `moment-to-moment values are unknown outside the recording`() {
        val track = steady { ActivitySample(at(it), heartRate = 150.0, cadence = 180.0, powerW = 250.0) }
        assertEquals(4.0, track.speedAt(at(30))!!, 1e-9)
        assertEquals(250.0, track.paceAt(at(30))!!, 1e-9)
        assertEquals(150.0, track.heartRateAt(at(30)))
        for (outside in listOf(at(-1), at(61))) {
            assertNull(track.speedAt(outside))
            assertNull(track.paceAt(outside))
            assertNull(track.heartRateAt(outside))
            assertNull(track.cadenceAt(outside))
            assertNull(track.powerAt(outside))
        }
    }

    @Test
    fun `speed is averaged over a few seconds`() {
        // 2 m/s, then 6 m/s from 30 s on.
        val samples = (0..60).map { ActivitySample(at(it), distanceM = if (it <= 30) 2.0 * it else 60.0 + 6.0 * (it - 30)) }
        val track = ActivityTrack.of(samples)
        assertEquals(2.0, track.speedAt(at(10))!!, 1e-9)
        assertEquals(6.0, track.speedAt(at(50))!!, 1e-9)
        // Across the change: 5 s at 2 m/s and 5 s at 6 m/s.
        assertEquals(4.0, track.speedAt(at(30))!!, 1e-9)
        // Near the start the window is cut short instead of reaching outside.
        assertEquals(2.0, track.speedAt(at(0))!!, 1e-9)
    }

    @Test
    fun `pauses stop the timer and show standing still`() {
        val samples = (0..60).filter { it <= 20 || it >= 40 }.map {
            ActivitySample(at(it), distanceM = 3.0 * (if (it <= 20) it else it - 20), cadence = 170.0, powerW = 100.0)
        }
        val track = ActivityTrack.of(samples, pauses = listOf(ActivityPause(at(20), at(40))))
        assertTrue(track.isPausedAt(at(30)))
        assertFalse(track.isPausedAt(at(40)))
        assertEquals(20.0, track.timerSecondsAt(at(30))!!, 1e-9)
        assertEquals(30.0, track.timerSecondsAt(at(50))!!, 1e-9)
        assertEquals(0.0, track.speedAt(at(30)))
        assertNull(track.paceAt(at(30)))
        assertEquals(0.0, track.cadenceAt(at(30)))
        assertEquals(0.0, track.powerAt(at(30)))
        // Right after the pause, only the moving seconds count.
        assertEquals(3.0, track.speedAt(at(42))!!, 1e-9)
        assertEquals(40.0, track.summary.timerTimeS!!, 1e-9)
        assertEquals(60.0, track.summary.elapsedTimeS!!, 1e-9)
    }

    @Test
    fun `finds when the timer read a time, skipping pauses`() {
        val samples = (0..60).map { ActivitySample(at(it), distanceM = it.toDouble()) }
        val track = ActivityTrack.of(samples, pauses = listOf(ActivityPause(at(20), at(40))))
        assertEquals(at(10), track.momentAtTimer(10_000))
        // The timer stood at 20 s through the pause: the first moment it read that.
        assertEquals(at(20), track.momentAtTimer(20_000))
        assertEquals(at(45), track.momentAtTimer(25_000))
        assertEquals(at(60), track.momentAtTimer(40_000))
        assertNull(track.momentAtTimer(40_001))
        assertNull(track.momentAtTimer(-1))
        for (seconds in listOf(5, 15, 25, 35)) {
            assertEquals(seconds.toDouble(), track.timerSecondsAt(track.momentAtTimer(seconds * 1000L)!!)!!, 1e-9)
        }
    }

    @Test
    fun `overlapping and outlying pauses are tidied up`() {
        val samples = (0..100).map { ActivitySample(at(it), distanceM = it.toDouble()) }
        val track = ActivityTrack.of(
            samples,
            pauses = listOf(
                ActivityPause(at(10), at(20)),
                ActivityPause(at(15), at(30)),
                ActivityPause(at(-50), at(5)),
                ActivityPause(at(95), at(200)),
            ),
        )
        // Paused 0..5, 10..30 and 95..100.
        assertEquals(70.0, track.timerSecondsAt(at(100))!!, 1e-9)
    }

    @Test
    fun `heart rate is joined across short gaps but not long ones`() {
        val samples = (0..120).map { second ->
            val hr = when {
                second < 10 -> 140.0
                second < 14 -> null
                second < 50 -> 150.0
                second < 100 -> null
                else -> 160.0
            }
            ActivitySample(at(second), heartRate = hr)
        }
        val track = ActivityTrack.of(samples)
        // 9 s → 14 s: joined.
        assertEquals(144.0, track.heartRateAt(at(11))!!, 1e-9)
        // 49 s → 100 s is too long a gap to join: near its ends the last value holds, in its middle there's none.
        assertEquals(150.0, track.heartRateAt(at(55)))
        assertNull(track.heartRateAt(at(75)))
        assertEquals(160.0, track.heartRateAt(at(85)))
    }

    @Test
    fun `power is the average of the last three seconds`() {
        val samples = (0..10).map { ActivitySample(at(it), powerW = if (it == 5) 400.0 else 100.0) }
        val track = ActivityTrack.of(samples)
        assertEquals(100.0, track.powerAt(at(3))!!, 1e-9)
        // 5, 6 and 7 s.
        assertEquals(200.0, track.powerAt(at(7))!!, 1e-9)
        assertEquals(100.0, track.powerAt(at(8))!!, 1e-9)
    }

    @Test
    fun `climbing ignores wobbles below the threshold`() {
        val heights = listOf(100.0, 101.0, 100.0, 101.5, 100.5, 103.0, 102.0, 106.0, 104.0, 104.5)
        val track = ActivityTrack.of(heights.mapIndexed { i, h -> ActivitySample(at(i), altitudeM = h) })
        // 100 → 103 and 103 → 106 count; the wobbles under 2 m don't.
        assertEquals(6.0, track.elevationGainAt(at(9))!!, 1e-9)
        assertEquals(3.0, track.elevationGainAt(at(5))!!, 1e-9)
        assertEquals(0.0, track.elevationGainAt(at(4))!!, 1e-9)
        assertEquals(6.0, track.summary.elevationGainM)
    }

    @Test
    fun `without the watch's distance it is added up from the GPS route`() {
        // About 111 m north a second.
        val samples = (0..10).map { ActivitySample(at(it), latitude = 45.0 + it * 0.001, longitude = 7.0) }
        val track = ActivityTrack.of(samples)
        assertTrue(track.hasDistance)
        assertEquals(1111.95, track.distanceAt(at(10))!!, 0.5)
        assertEquals(111.195, track.speedAt(at(5))!!, 0.05)
    }

    @Test
    fun `fills gaps in the watch's distance and never goes backwards`() {
        val distances = listOf(null, 10.0, null, null, 40.0, 38.0, 50.0, null)
        val track = ActivityTrack.of(distances.mapIndexed { i, d -> ActivitySample(at(i), distanceM = d) })
        assertEquals(10.0, track.distanceAt(at(0))!!, 1e-9)
        assertEquals(20.0, track.distanceAt(at(2))!!, 1e-9)
        assertEquals(40.0, track.distanceAt(at(5))!!, 1e-9)
        assertEquals(50.0, track.distanceAt(at(7))!!, 1e-9)
    }

    @Test
    fun `samples come in any order and those at the same moment are joined`() {
        val track = ActivityTrack.of(
            listOf(
                ActivitySample(at(2), distanceM = 20.0),
                ActivitySample(at(0), distanceM = 0.0),
                ActivitySample(at(1), distanceM = 10.0),
                ActivitySample(at(1), heartRate = 120.0),
            ),
        )
        assertEquals(3, track.sampleCount)
        assertEquals(10.0, track.distanceAt(at(1)))
        assertEquals(120.0, track.heartRateAt(at(1)))
        assertEquals(at(0), track.startEpochMs)
        assertEquals(at(2), track.endEpochMs)
    }

    @Test
    fun `values from bad sensors are left out`() {
        val track = ActivityTrack.of(
            listOf(
                ActivitySample(at(0), latitude = 95.0, longitude = 7.0, heartRate = 0.0, speedMps = Double.NaN),
                ActivitySample(at(1), latitude = 45.0, longitude = 190.0, cadence = -1.0, powerW = Double.POSITIVE_INFINITY),
            ),
        )
        assertFalse(track.hasHeartRate)
        assertFalse(track.hasCadence)
        assertFalse(track.hasPower)
        assertFalse(track.hasSpeed)
        assertFalse(track.hasRoute)
        assertNull(track.positionAt(at(0)))
    }

    @Test
    fun `the watch's totals win over those worked out`() {
        val track = steady { ActivitySample(at(it), heartRate = 150.0) }
        assertEquals(240.0, track.summary.distanceM!!, 1e-9)
        assertEquals(150.0, track.summary.avgHeartRate!!, 1e-9)
        val session = ActivitySummary(distanceM = 250.0, avgHeartRate = 151.0, calories = 30.0)
        val withSession = ActivityTrack.of((0..60).map { ActivitySample(at(it), distanceM = 4.0 * it, heartRate = 150.0) }, session = session)
        assertEquals(250.0, withSession.summary.distanceM)
        assertEquals(151.0, withSession.summary.avgHeartRate)
        assertEquals(30.0, withSession.summary.calories)
        // Not in the session: worked out.
        assertEquals(60.0, withSession.summary.timerTimeS!!, 1e-9)
    }

    @Test
    fun `values by stat`() {
        val track = steady { ActivitySample(at(it), heartRate = 150.0, altitudeM = 10.0 + it) }
        assertEquals(track.distanceAt(at(30)), track.valueAt(StatType.DISTANCE, at(30)))
        assertEquals(track.timerSecondsAt(at(30)), track.valueAt(StatType.TIME, at(30)))
        assertEquals(track.paceAt(at(30)), track.valueAt(StatType.PACE, at(30)))
        assertEquals(track.speedAt(at(30)), track.valueAt(StatType.SPEED, at(30)))
        assertEquals(track.elevationGainAt(at(30)), track.valueAt(StatType.ELEVATION_GAIN, at(30)))
        assertEquals(track.heartRateAt(at(30)), track.valueAt(StatType.HEART_RATE, at(30)))
        assertNull(track.valueAt(StatType.POWER, at(30)))
        assertNull(track.valueAt(StatType.CADENCE, at(30)))
        assertNull(track.valueAt(StatType.CUSTOM, at(30)))
        assertTrue(track.has(StatType.HEART_RATE))
        assertFalse(track.has(StatType.POWER))
        assertTrue(track.has(StatType.ELEVATION_GAIN))
    }

    @Test
    fun `draws a loop with north up in a box of its own shape`() {
        // A square loop, 1 km a side: east, north, west, south.
        val corners = listOf(0.0 to 0.0, 0.0 to 1.0, 1.0 to 1.0, 1.0 to 0.0, 0.0 to 0.0)
        val samples = ArrayList<ActivitySample>()
        var second = 0
        for (k in 0 until corners.size - 1) {
            val (n0, e0) = corners[k]
            val (n1, e1) = corners[k + 1]
            for (step in 0 until 100) {
                val f = step / 100.0
                val north = n0 + (n1 - n0) * f
                val east = e0 + (e1 - e0) * f
                samples += ActivitySample(
                    at(second++),
                    latitude = 45.0 + north * 1000 / Geo.METERS_PER_DEGREE,
                    longitude = 7.0 + east * 1000 / (Geo.METERS_PER_DEGREE * kotlin.math.cos(Math.toRadians(45.0 + 500 / Geo.METERS_PER_DEGREE))),
                )
            }
        }
        val track = ActivityTrack.of(samples)
        val route = assertNotNull(track.route)
        assertEquals(1f, route.aspect, 1e-3f)
        // The corners and ends are kept, the points along the straight sides aren't.
        assertEquals(5, route.pointCount)
        // Start at the bottom left, first corner bottom right (east), then top right (north).
        assertEquals(TrackPoint(0f, 1f), TrackPoint(route.x(0), route.y(0)).rounded())
        assertEquals(TrackPoint(1f, 1f), TrackPoint(route.x(1), route.y(1)).rounded())
        assertEquals(TrackPoint(1f, 0f), TrackPoint(route.x(2), route.y(2)).rounded())
        assertEquals(TrackPoint(0.5f, 1f), track.routeMarkerAt(at(50))!!.rounded())
        assertEquals(0, route.reachedCount(at(-1)))
        assertEquals(1, route.reachedCount(at(50)))
        assertEquals(2, route.reachedCount(at(100)))
        assertEquals(5, route.reachedCount(at(1000)))
    }

    @Test
    fun `long routes are thinned out for drawing`() {
        // A zigzag that needs every point.
        val samples = (0..5000).map {
            ActivitySample(at(it), latitude = 45.0 + it * 0.0001, longitude = 7.0 + if (it % 2 == 0) 0.0 else 0.01)
        }
        val route = assertNotNull(ActivityTrack.of(samples).route)
        assertTrue(route.pointCount in 2..600, "${route.pointCount} points")
    }

    @Test
    fun `a watch that stood still has no route`() {
        val samples = (0..100).map { ActivitySample(at(it), latitude = 45.0 + (it % 2) * 0.00001, longitude = 7.0) }
        assertNull(ActivityTrack.of(samples).route)
    }

    @Test
    fun `the elevation profile is drawn over distance with the highest point at the top`() {
        val samples = (0..100).map { ActivitySample(at(it), distanceM = it * 10.0, altitudeM = if (it <= 50) 100.0 + it else 200.0 - it) }
        val track = ActivityTrack.of(samples)
        val profile = assertNotNull(track.elevationProfile)
        assertTrue(track.hasElevation)
        assertEquals(3, profile.pointCount)
        assertEquals(TrackPoint(0f, 1f), TrackPoint(profile.x(0), profile.y(0)).rounded())
        assertEquals(TrackPoint(0.5f, 0f), TrackPoint(profile.x(1), profile.y(1)).rounded())
        assertEquals(TrackPoint(1f, 1f), TrackPoint(profile.x(2), profile.y(2)).rounded())
        assertEquals(TrackPoint(0.25f, 0.5f), track.profileMarkerAt(at(25))!!.rounded())
        assertNull(track.profileMarkerAt(at(101)))
    }

    @Test
    fun `a flat course is a flat line in the middle`() {
        val samples = (0..10).map { ActivitySample(at(it), distanceM = it * 10.0, altitudeM = 20.0) }
        val profile = assertNotNull(ActivityTrack.of(samples).elevationProfile)
        assertEquals(0.5f, profile.y(0), 1e-6f)
    }

    @Test
    fun `no samples is no activity`() {
        assertFailsWith<ActivityFileException> { ActivityTrack.of(emptyList()) }
    }

    /** Rounded to hundredths, with -0 made 0 so points compare equal. */
    private fun TrackPoint.rounded(): TrackPoint =
        TrackPoint(kotlin.math.round(x * 100) / 100f + 0f, kotlin.math.round(y * 100) / 100f + 0f)
}
