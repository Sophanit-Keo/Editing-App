package io.github.sophanitkeo.editingapp.core.activity

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.activity.ActivityEdits.showsActivity
import io.github.sophanitkeo.editingapp.core.model.ActivityLink
import io.github.sophanitkeo.editingapp.core.model.RouteOverlay
import io.github.sophanitkeo.editingapp.core.model.StatField
import io.github.sophanitkeo.editingapp.core.model.StatType
import io.github.sophanitkeo.editingapp.core.model.StatsOverlay
import io.github.sophanitkeo.editingapp.core.model.StatsSource
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.photo
import io.github.sophanitkeo.editingapp.core.project
import io.github.sophanitkeo.editingapp.core.video
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ActivityEditsTest {
    private val start = 1_791_096_000_000L
    private val run = ActivityLink(file = "run.fit", startEpochMs = start, endEpochMs = start + 3_600_000)
    private val ride = ActivityLink(file = "ride.fit", startEpochMs = start, endEpochMs = start + 7_200_000)

    private val live = StatsOverlay("live", 0, 10 * SEC, fields = listOf(StatField(StatType.PACE)), source = StatsSource.ACTIVITY)
    private val typed = StatsOverlay("typed", 0, 10 * SEC, fields = listOf(StatField(StatType.DISTANCE, 5000.0)))
    private val route = RouteOverlay("route", 0, 10 * SEC)
    private val text = TextOverlay("text", 0, SEC, text = "Go")

    @Test
    fun `a new activity keeps how the footage was lined up`() {
        val synced = run.copy(offsetMs = -7_200_000, anchorsMs = mapOf("cam" to start))
        val linked = ActivityEdits.link(project(video("a", 10)).copy(activity = synced), ride)
        assertEquals(ride.copy(offsetMs = -7_200_000, anchorsMs = mapOf("cam" to start)), linked.activity)
        assertEquals(ride, ActivityEdits.link(project(video("a", 10)), ride).activity)
        assertEquals(ride, ActivityEdits.link(photo(), ride).activity)
    }

    @Test
    fun `settings change only a linked activity`() {
        val p = project(video("a", 10))
        assertSame(p, ActivityEdits.update(p, run))
        assertEquals(run.copy(offsetMs = 5), ActivityEdits.update(p.copy(activity = run), run.copy(offsetMs = 5)).activity)
        assertNull(ActivityEdits.update(photo(), run).activity)
    }

    @Test
    fun `unlinking takes the overlays that showed the activity with it`() {
        val p = project(video("a", 10)).copy(activity = run, overlays = listOf(live, typed, route, text))
        val unlinked = ActivityEdits.unlink(p)
        assertNull(unlinked.activity)
        assertEquals(listOf(typed, text), unlinked.overlays)
        val bare = project(video("a", 10)).copy(overlays = listOf(route))
        assertSame(bare, ActivityEdits.unlink(bare))

        val pictured = photo().copy(activity = run, overlays = listOf(typed, route))
        assertEquals(listOf(typed), ActivityEdits.unlink(pictured).overlays)
    }

    @Test
    fun `which overlays show the activity`() {
        assertTrue(live.showsActivity)
        assertTrue(route.showsActivity)
        assertFalse(typed.showsActivity)
        assertFalse(text.showsActivity)
    }
}
