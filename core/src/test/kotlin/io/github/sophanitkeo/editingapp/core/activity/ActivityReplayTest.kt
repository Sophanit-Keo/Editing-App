package io.github.sophanitkeo.editingapp.core.activity

import io.github.sophanitkeo.editingapp.core.activity.TestFit.START_MS
import io.github.sophanitkeo.editingapp.core.model.ActivityLink
import io.github.sophanitkeo.editingapp.core.model.ActivitySummary
import io.github.sophanitkeo.editingapp.core.model.RouteOverlay
import io.github.sophanitkeo.editingapp.core.model.RouteStickerOverlay
import io.github.sophanitkeo.editingapp.core.model.RouteStyle
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.StatField
import io.github.sophanitkeo.editingapp.core.model.StatType
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.photo
import io.github.sophanitkeo.editingapp.core.photo.PhotoOverlays
import io.github.sophanitkeo.editingapp.core.photo.PhotoScene
import io.github.sophanitkeo.editingapp.core.render.OverlayTimeline
import io.github.sophanitkeo.editingapp.core.render.RouteFrame
import io.github.sophanitkeo.editingapp.core.project
import io.github.sophanitkeo.editingapp.core.video
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ActivityReplayTest {
    /** Ten minutes, nine of them moving: the timer stopped from 5:00 to 6:00. */
    private val track = FitActivity.decode(TestFit.run())

    private fun sticker(): RouteStickerOverlay =
        PhotoOverlays.routeSticker("r", ActivityStats.stickerFields(Sport.RUNNING, track.summary), UnitSystem.METRIC)

    @Test
    fun `a replay runs from the start to the finish at an even pace of the timer`() {
        val replay = ActivityReplay(track, frameCount = 10)
        assertEquals(ReplayMoment(START_MS), replay.momentAt(0))
        assertEquals(ReplayMoment(track.endEpochMs, finished = true), replay.momentAt(9))
        // 540 timer seconds in 9 steps: a minute each, the stop skipped.
        assertEquals(START_MS + 240_000, replay.momentAt(4).epochMs)
        assertEquals(START_MS + 300_000, replay.momentAt(5).epochMs)
        assertEquals(START_MS + 420_000, replay.momentAt(6).epochMs)
        assertFalse(replay.momentAt(8).finished)
        assertFailsWith<IllegalArgumentException> { replay.momentAt(10) }
        assertFailsWith<IllegalArgumentException> { ActivityReplay(track, frameCount = 1) }
    }

    @Test
    fun `stickers show the totals of distance, pace or climb, and time`() {
        assertEquals(listOf(StatType.DISTANCE, StatType.PACE, StatType.TIME), sticker().fields.map { it.stat })
        assertEquals(listOf(1620.0, 1000.0 / 3, 540.0), sticker().fields.map { it.value })
        // The test run climbs, so a ride or anything else shows the climb.
        assertEquals(
            listOf(StatField(StatType.DISTANCE, 1620.0), StatField(StatType.ELEVATION_GAIN, 9.0), StatField(StatType.TIME, 540.0)),
            ActivityStats.stickerFields(Sport.CYCLING, track.summary),
        )
        assertEquals(
            listOf(StatType.DISTANCE, StatType.ELEVATION_GAIN, StatType.TIME),
            ActivityStats.stickerFields(Sport.OTHER, track.summary).map { it.stat },
        )
        // A ride without a climb shows its speed; what the activity doesn't have is left out.
        val flat = ActivitySummary(distanceM = 20_000.0, timerTimeS = 2_000.0)
        assertEquals(listOf(StatType.DISTANCE, StatType.SPEED, StatType.TIME), ActivityStats.stickerFields(Sport.CYCLING, flat).map { it.stat })
        assertEquals(listOf(StatType.TIME), ActivityStats.stickerFields(Sport.OTHER, ActivitySummary(elapsedTimeS = 60.0)).map { it.stat })
    }

    @Test
    fun `totals count up as the replay goes and averages stay`() {
        val fields = sticker().fields + StatField(StatType.ELEVATION_GAIN, 9.0) + StatField(StatType.CUSTOM, text = "PARKRUN")
        val start = ActivityStats.countedUp(fields, track, START_MS)
        assertEquals(listOf(0.0, 1000.0 / 3, 0.0, 0.0), start.take(4).map { it.value })
        // Half the timer, at 4:30: half the way and the time.
        val half = ActivityStats.countedUp(fields, track, START_MS + 270_000)
        assertEquals(810.0, half[0].value!!, 1e-6)
        assertEquals(1000.0 / 3, half[1].value!!, 1e-9)
        assertEquals(270.0, half[2].value!!, 1e-6)
        assertEquals(fields[4], half[4])
        // At the finish they read as the totals do.
        val end = ActivityStats.countedUp(fields, track, track.endEpochMs)
        assertEquals(fields.map { it.value }, end.map { it.value })
        // Fields without a value stay empty.
        assertNull(ActivityStats.countedUp(listOf(StatField(StatType.DISTANCE)), track, START_MS + 60_000).single().value)
    }

    @Test
    fun `a route sticker shows its whole route and totals`() {
        val item = PhotoScene.itemOf(sticker(), track = track)
        val route = assertNotNull(item.route)
        assertEquals(route.shape.pointCount, route.reached)
        assertNull(route.marker)
        assertNull(item.stats)
        // Without the activity's file there's no route to draw.
        assertNull(PhotoScene.itemOf(sticker()).route)
        // Videos don't add stickers, but show one whole.
        val video = project(video("a", 10)).copy(overlays = listOf(sticker()))
        assertEquals(route.reached, OverlayTimeline(video, track).itemAt(sticker(), 0).route?.reached)
    }

    @Test
    fun `in a replay the route sticker draws the way so far and counts up`() {
        val replay = ActivityReplay(track, frameCount = 10)
        val first = PhotoScene.itemOf(sticker(), track = track, replay = replay.momentAt(0))
        assertEquals(1, first.route?.reached)
        assertNotNull(first.route?.marker)
        assertEquals(0.0, first.stats?.first()?.value)

        val middle = PhotoScene.itemOf(sticker(), track = track, replay = replay.momentAt(5))
        val route = assertNotNull(middle.route)
        assertTrue(route.reached in 1 until route.shape.pointCount, "${route.reached} of ${route.shape.pointCount}")
        assertEquals(track.routeMarkerAt(replay.momentAt(5).epochMs), route.marker)
        assertEquals(900.0, middle.stats!!.first().value!!, 1e-6)

        // The last frame shows the sticker as it is on the photo.
        assertEquals(PhotoScene.itemOf(sticker(), track = track), PhotoScene.itemOf(sticker(), track = track, replay = replay.momentAt(9)))
    }

    @Test
    fun `in a replay a route marks where the athlete was`() {
        val link = ActivityLink(file = "run.fit", startEpochMs = START_MS, endEpochMs = track.endEpochMs, hasRoute = true)
        val project = photo().copy(
            takenAtEpochMs = START_MS + 30_000,
            activity = link,
            overlays = listOf(
                PhotoOverlays.route("map", RouteStyle.MAP),
                PhotoOverlays.route("still", RouteStyle.MAP).copy(showProgress = false),
            ),
        )
        val replay = ReplayMoment(START_MS + 420_000)
        val scene = PhotoScene.of(project, track, replay)
        assertEquals(RouteFrame.of(track, RouteStyle.MAP, replay.epochMs), scene.items[0].route)
        // Where the photo was taken, without a replay.
        assertEquals(track.routeMarkerAt(START_MS + 30_000), PhotoScene.of(project, track).items[0].route?.marker)
        // A route that doesn't mark the athlete doesn't move.
        assertNull(scene.items[1].route?.marker)
        assertTrue(PhotoScene.movesInReplay(project.overlays[0]))
        assertFalse(PhotoScene.movesInReplay(project.overlays[1]))
        assertTrue(PhotoScene.movesInReplay(sticker()))
        assertFalse(PhotoScene.movesInReplay(PhotoOverlays.text("t", "GO")))
        assertTrue(project.overlays.all { it is RouteOverlay })
    }
}
