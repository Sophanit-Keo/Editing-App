package io.github.sophanitkeo.editingapp.core.activity

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.activity.TestFit.START_MS
import io.github.sophanitkeo.editingapp.core.model.ActivityLink
import io.github.sophanitkeo.editingapp.core.model.ActivitySummary
import io.github.sophanitkeo.editingapp.core.model.RouteOverlay
import io.github.sophanitkeo.editingapp.core.model.RouteStyle
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.StatField
import io.github.sophanitkeo.editingapp.core.model.StatType
import io.github.sophanitkeo.editingapp.core.model.StatsOverlay
import io.github.sophanitkeo.editingapp.core.model.StatsSource
import io.github.sophanitkeo.editingapp.core.photo
import io.github.sophanitkeo.editingapp.core.photo.PhotoScene
import io.github.sophanitkeo.editingapp.core.project
import io.github.sophanitkeo.editingapp.core.render.OverlayTimeline
import io.github.sophanitkeo.editingapp.core.video
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ActivityStatsTest {
    private val track = FitActivity.decode(TestFit.run())
    private val fields = listOf(
        StatField(StatType.DISTANCE),
        StatField(StatType.PACE, label = "PACE NOW"),
        StatField(StatType.CUSTOM, label = "RACE", text = "PARKRUN"),
    )

    @Test
    fun `live fields hold the activity's values at a moment`() {
        val live = ActivityStats.liveFields(fields, track, START_MS + 100_000)
        assertEquals(300.0, live[0].value!!, 1e-9)
        assertEquals(1000.0 / 3, live[1].value!!, 1e-6)
        assertEquals("PACE NOW", live[1].label)
        assertEquals(fields[2], live[2])
        // Without an activity or a moment, values are unknown.
        assertEquals(listOf(null, null), ActivityStats.liveFields(fields, null, START_MS).take(2).map { it.value })
        assertEquals(listOf(null, null), ActivityStats.liveFields(fields, track, null).take(2).map { it.value })
    }

    @Test
    fun `totals fill fields the activity has values for and keep the rest`() {
        val typed = fields + StatField(StatType.POWER, value = 250.0) + StatField(StatType.TIME)
        val filled = ActivityStats.withTotals(typed, track.summary)
        assertEquals(1620.0, filled[0].value)
        assertEquals(1000.0 / 3, filled[1].value!!, 1e-6)
        assertEquals(fields[2], filled[2])
        // The run has no power: what was typed stays.
        assertEquals(250.0, filled[3].value)
        assertEquals(540.0, filled[4].value)
    }

    @Test
    fun `totals and averages by stat`() {
        val summary = ActivitySummary(
            distanceM = 10_000.0,
            elapsedTimeS = 3_000.0,
            elevationGainM = 50.0,
            avgHeartRate = 160.0,
            avgPowerW = 220.0,
            avgCadence = 176.0,
        )
        assertEquals(10_000.0, ActivityStats.total(StatType.DISTANCE, summary))
        // Without timer time, the elapsed time.
        assertEquals(3_000.0, ActivityStats.total(StatType.TIME, summary))
        // Without an average speed, worked out from distance and time.
        assertEquals(300.0, ActivityStats.total(StatType.PACE, summary)!!, 1e-9)
        assertEquals(10_000.0 / 3_000.0, ActivityStats.total(StatType.SPEED, summary)!!, 1e-9)
        assertEquals(50.0, ActivityStats.total(StatType.ELEVATION_GAIN, summary))
        assertEquals(160.0, ActivityStats.total(StatType.HEART_RATE, summary))
        assertEquals(220.0, ActivityStats.total(StatType.POWER, summary))
        assertEquals(176.0, ActivityStats.total(StatType.CADENCE, summary))
        assertNull(ActivityStats.total(StatType.CUSTOM, summary))
        assertNull(ActivityStats.total(StatType.PACE, ActivitySummary()))
    }

    @Test
    fun `default fields suit the sport and what the watch recorded`() {
        assertEquals(
            listOf(StatType.DISTANCE, StatType.TIME, StatType.PACE, StatType.HEART_RATE),
            ActivityStats.defaultFields(Sport.RUNNING, track).map { it.stat },
        )
        assertEquals(
            listOf(StatType.DISTANCE, StatType.SPEED, StatType.ELEVATION_GAIN, StatType.HEART_RATE),
            ActivityStats.defaultFields(Sport.CYCLING, track).map { it.stat },
        )
        assertEquals(
            listOf(StatType.TIME, StatType.DISTANCE, StatType.HEART_RATE),
            ActivityStats.defaultFields(Sport.OTHER, track).map { it.stat },
        )
        val bare = ActivityTrack.of(listOf(ActivitySample(START_MS), ActivitySample(START_MS + 1_000)))
        assertEquals(listOf(StatType.TIME), ActivityStats.defaultFields(Sport.RUNNING, bare).map { it.stat })
    }

    // ---- Scenes -----------------------------------------------------------------------------------

    private val link = ActivityLink(file = "run.fit", startEpochMs = track.startEpochMs, endEpochMs = track.endEpochMs)

    /** 20 s of footage filmed from 1:40 into the run. */
    private val filmed = project(video("a", 20, uri = "cam1", recordedAtEpochMs = START_MS + 100_000)).copy(activity = link)

    private val liveStats = StatsOverlay("s", 0, 20 * SEC, fields = fields, source = StatsSource.ACTIVITY)

    @Test
    fun `stats from the activity change with the footage, once a second`() {
        val timeline = OverlayTimeline(filmed.copy(overlays = listOf(liveStats)), track)
        val first = timeline.sceneAt(0).items.single()
        assertEquals(300.0, first.stats!![0].value!!, 1e-9)
        // Within the same second, nothing changes, so nothing needs drawing again.
        assertEquals(first, timeline.sceneAt(400_000).items.single())
        assertEquals(330.0, timeline.sceneAt(10 * SEC + 900_000).items.single().stats!![0].value!!, 1e-9)
        assertEquals(START_MS + 110_000, timeline.activityMomentAt(10 * SEC + 900_000, 1_000))
    }

    @Test
    fun `typed stats and footage without an activity show no activity values`() {
        val typed = liveStats.copy(source = StatsSource.TYPED)
        assertNull(OverlayTimeline(filmed.copy(overlays = listOf(typed)), track).sceneAt(0).items.single().stats)
        // The activity's file couldn't be read: placeholders.
        val unread = OverlayTimeline(filmed.copy(overlays = listOf(liveStats)), null).sceneAt(0).items.single()
        assertEquals(listOf(null, null), unread.stats!!.take(2).map { it.value })
        // No activity linked.
        val unlinked = OverlayTimeline(filmed.copy(overlays = listOf(liveStats), activity = null), track)
        assertNull(unlinked.activityMomentAt(0))
        assertEquals(listOf(null, null), unlinked.sceneAt(0).items.single().stats!!.take(2).map { it.value })
    }

    @Test
    fun `routes mark where the athlete is`() {
        val route = RouteOverlay("r", 0, 20 * SEC)
        val timeline = OverlayTimeline(filmed.copy(overlays = listOf(route)), track)
        val frame = assertNotNull(timeline.sceneAt(0).items.single().route)
        assertEquals(track.route, frame.shape)
        assertEquals(1f - 300f / 1620f, frame.marker!!.y, 1e-3f)
        assertEquals(1, frame.reached)

        val plain = OverlayTimeline(filmed.copy(overlays = listOf(route.copy(showProgress = false))), track)
        assertNull(plain.sceneAt(0).items.single().route!!.marker)
        val profile = OverlayTimeline(filmed.copy(overlays = listOf(route.copy(style = RouteStyle.ELEVATION))), track)
        assertEquals(track.elevationProfile, profile.sceneAt(0).items.single().route!!.shape)
        // Nothing to draw without the activity.
        assertNull(OverlayTimeline(filmed.copy(overlays = listOf(route)), null).sceneAt(0).items.single().route)
    }

    @Test
    fun `a photo's route marks where it was taken`() {
        val route = RouteOverlay("r", 0, 1)
        val taken = photo().copy(overlays = listOf(route), takenAtEpochMs = START_MS + 100_000, activity = link)
        val frame = assertNotNull(PhotoScene.of(taken, track).items.single().route)
        assertEquals(1f - 300f / 1620f, frame.marker!!.y, 1e-3f)
        // A photo taken long after the run: the whole route, unmarked.
        val later = taken.copy(takenAtEpochMs = START_MS + 5 * 3_600_000L)
        assertNull(PhotoScene.of(later, track).items.single().route!!.marker)
        assertNull(PhotoScene.of(taken, null).items.single().route)
        // Taken just after the finish: marked at the finish.
        val finish = taken.copy(takenAtEpochMs = track.endEpochMs + 60_000)
        assertEquals(0f, PhotoScene.of(finish, track).items.single().route!!.marker!!.y, 1e-3f)
    }
}
