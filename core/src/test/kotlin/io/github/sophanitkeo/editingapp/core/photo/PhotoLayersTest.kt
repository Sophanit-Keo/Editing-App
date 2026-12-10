package io.github.sophanitkeo.editingapp.core.photo

import io.github.sophanitkeo.editingapp.core.activity.ActivityEdits
import io.github.sophanitkeo.editingapp.core.model.ActivityLink
import io.github.sophanitkeo.editingapp.core.model.ActivitySource
import io.github.sophanitkeo.editingapp.core.model.ActivitySummary
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.SportIcon
import io.github.sophanitkeo.editingapp.core.model.StatField
import io.github.sophanitkeo.editingapp.core.model.StatType
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.photo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class PhotoLayersTest {
    /** Text at the bottom, then a sticker, stats, and a route sticker on top. */
    private val project: PhotoProject = photo().copy(
        overlays = listOf(
            PhotoOverlays.text("text", "GO"),
            PhotoOverlays.sticker("sticker", SportIcon.FIRE),
            PhotoOverlays.stats("stats", Sport.RUNNING, UnitSystem.METRIC),
            PhotoOverlays.routeSticker("route", listOf(StatField(StatType.DISTANCE, 5_000.0)), UnitSystem.METRIC),
        ),
    )

    private fun PhotoProject.ids(): List<String> = overlays.map { it.id }

    @Test
    fun `the list shows the top layer first`() {
        assertEquals(listOf("route", "stats", "sticker", "text"), PhotoLayers.topFirst(project).map { it.id })
    }

    @Test
    fun `a layer moves to a place in the drawing order and the others keep theirs`() {
        assertEquals(listOf("sticker", "stats", "route", "text"), PhotoLayers.reorder(project, "text", 3).ids())
        assertEquals(listOf("route", "text", "sticker", "stats"), PhotoLayers.reorder(project, "route", 0).ids())
        assertEquals(listOf("text", "stats", "sticker", "route"), PhotoLayers.reorder(project, "sticker", 2).ids())
        // Past either end: to the bottom or the top.
        assertEquals(listOf("sticker", "stats", "route", "text"), PhotoLayers.reorder(project, "text", 99).ids())
        assertEquals(listOf("stats", "text", "sticker", "route"), PhotoLayers.reorder(project, "stats", -4).ids())
        // Nowhere to go, or no such layer: nothing changes.
        assertSame(project, PhotoLayers.reorder(project, "text", 0))
        assertSame(project, PhotoLayers.reorder(project, "gone", 1))
    }

    @Test
    fun `hidden layers stay in the project but aren't drawn`() {
        val hidden = PhotoLayers.setHidden(project, "stats", true)
        assertEquals(project.ids(), hidden.ids())
        assertTrue(PhotoLayers.isHidden(hidden, "stats"))
        assertEquals(listOf("text", "sticker", "route"), PhotoLayers.visible(hidden).map { it.id })
        assertEquals(listOf("text", "sticker", "route"), PhotoScene.of(hidden).items.map { it.overlay.id })
        assertSame(hidden, PhotoLayers.setHidden(hidden, "stats", true))

        val shown = PhotoLayers.setHidden(hidden, "stats", false)
        assertFalse(PhotoLayers.isHidden(shown, "stats"))
        assertEquals(project.ids(), PhotoScene.of(shown).items.map { it.overlay.id })
        assertSame(project, PhotoLayers.setHidden(project, "gone", true))
    }

    @Test
    fun `layers lock and unlock`() {
        val locked = PhotoLayers.setLocked(project, "text", true)
        assertTrue(PhotoLayers.isLocked(locked, "text"))
        assertFalse(PhotoLayers.isLocked(locked, "stats"))
        // A locked layer is still drawn.
        assertEquals(project.ids(), PhotoScene.of(locked).items.map { it.overlay.id })
        assertSame(locked, PhotoLayers.setLocked(locked, "text", true))
        assertFalse(PhotoLayers.isLocked(PhotoLayers.setLocked(locked, "text", false), "text"))
        assertSame(project, PhotoLayers.setLocked(project, "gone", true))
    }

    @Test
    fun `layer settings go with the layers they're for`() {
        val set = PhotoLayers.setLocked(PhotoLayers.setHidden(project, "text", true), "route", true)

        val removed = PhotoOverlays.remove(set, "text")
        assertEquals(emptySet(), removed.hiddenOverlayIds)
        assertEquals(setOf("route"), removed.lockedOverlayIds)

        val replaced = PhotoOverlays.applyTemplate(set, listOf(PhotoOverlays.text("new", "NEW")), replacing = setOf("route"))
        assertEquals(setOf("text"), replaced.hiddenOverlayIds)
        assertEquals(emptySet(), replaced.lockedOverlayIds)

        // Unlinking the activity takes its route sticker away, and the sticker's lock with it.
        val link = ActivityLink(
            file = "a.fit",
            name = "Run",
            source = ActivitySource.FILE,
            sport = Sport.RUNNING,
            startEpochMs = 0,
            endEpochMs = 1,
            summary = ActivitySummary(),
        )
        val unlinked = ActivityEdits.unlink(ActivityEdits.link(set, link))
        assertEquals(listOf("text", "sticker", "stats"), unlinked.ids())
        assertEquals(setOf("text"), unlinked.hiddenOverlayIds)
        assertEquals(emptySet(), unlinked.lockedOverlayIds)

        assertSame(set, PhotoLayers.pruned(set))
    }
}
