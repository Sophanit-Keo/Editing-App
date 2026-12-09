package io.github.sophanitkeo.editingapp.core.photo

import io.github.sophanitkeo.editingapp.core.model.ActivityLink
import io.github.sophanitkeo.editingapp.core.model.ActivitySummary
import io.github.sophanitkeo.editingapp.core.model.GifSettings
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.PhotoFormat
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.RouteStyle
import io.github.sophanitkeo.editingapp.core.model.Size
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.StatField
import io.github.sophanitkeo.editingapp.core.model.StatType
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.photo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PhotoGifTest {
    private val link = ActivityLink(
        file = "run.fit",
        sport = Sport.RUNNING,
        startEpochMs = 0,
        endEpochMs = 3_000_000,
        summary = ActivitySummary(distanceM = 10_010.0, timerTimeS = 2_890.0),
        hasRoute = true,
    )
    private val project = photo().copy(activity = link)

    @Test
    fun `the route draws itself in three seconds, holding still at both ends`() {
        assertEquals(50, PhotoGif.delayCs(0))
        assertEquals(5, PhotoGif.delayCs(1))
        assertEquals(5, PhotoGif.delayCs(PhotoGif.FRAMES - 2))
        assertEquals(300, PhotoGif.delayCs(PhotoGif.FRAMES - 1))
        val drawing = (1 until PhotoGif.FRAMES - 1).sumOf { PhotoGif.delayCs(it) }
        assertEquals(295, drawing)
    }

    @Test
    fun `a GIF over the photo is the photo's shape, at most 1080 pixels long`() {
        assertEquals(Size(1080, 810), PhotoGif.overPhotoSize(project))
        val portrait = project.copy(crop = project.crop.copy(rect = NormalizedRect(0f, 0f, 0.5f, 1f)))
        assertEquals(Size(720, 1080), PhotoGif.overPhotoSize(portrait))
        // A smaller photo stays as it is.
        assertEquals(Size(800, 600), PhotoGif.overPhotoSize(photo(800, 600).copy(activity = link)))
    }

    @Test
    fun `a GIF needs an activity with a route`() {
        assertTrue(PhotoGif.canMake(project))
        assertFalse(PhotoGif.canMake(project.copy(activity = link.copy(hasRoute = false))))
        assertFalse(PhotoGif.canMake(photo()))
    }

    @Test
    fun `a GIF is saved only while one can be made, a JPEG in its place otherwise`() {
        val gif = project.copy(export = project.export.copy(format = PhotoFormat.GIF))
        assertEquals(PhotoFormat.GIF, PhotoGif.formatOf(gif))
        assertEquals(PhotoFormat.JPEG, PhotoGif.formatOf(gif.copy(activity = null)))
        assertEquals(PhotoFormat.JPEG, PhotoGif.formatOf(gif.copy(activity = link.copy(hasRoute = false))))
        assertEquals(PhotoFormat.PNG, PhotoGif.formatOf(photo().copy(export = project.export.copy(format = PhotoFormat.PNG))))
    }

    @Test
    fun `over the photo, routes and route stickers move unless hidden`() {
        assertFalse(PhotoGif.movesOverPhoto(project))
        val text = PhotoOverlays.text("t", "GO")
        assertFalse(PhotoGif.movesOverPhoto(project.copy(overlays = listOf(text))))
        val route = PhotoOverlays.route("r", RouteStyle.MAP)
        assertTrue(PhotoGif.movesOverPhoto(project.copy(overlays = listOf(text, route))))
        assertFalse(PhotoGif.movesOverPhoto(project.copy(overlays = listOf(route.copy(showProgress = false)))))
        val withSticker = project.copy(overlays = listOf(PhotoOverlays.routeSticker("s", emptyList(), UnitSystem.METRIC)))
        assertTrue(PhotoGif.movesOverPhoto(withSticker))
        assertFalse(PhotoGif.movesOverPhoto(PhotoLayers.setHidden(withSticker, "s", true)))
    }

    @Test
    fun `the sticker alone is the photo's own, upright in the middle, in the GIF's color`() {
        val own = PhotoOverlays.routeSticker("s", listOf(StatField(StatType.TIME, 60.0)), UnitSystem.IMPERIAL)
            .copy(transform = Transform(0.2f, 0.8f, 1.5f, 20f), color = Rgba.VOLT)
        val with = project.copy(overlays = listOf(own))
        assertEquals(own.copy(transform = Transform()), PhotoGif.sticker(with, UnitSystem.METRIC))
        val black = with.copy(export = with.export.copy(gif = GifSettings(color = Rgba.BLACK)))
        assertEquals(Rgba.BLACK, PhotoGif.sticker(black, UnitSystem.METRIC)?.color)

        // Without one on the photo, a new one with the activity's totals.
        val made = PhotoGif.sticker(project, UnitSystem.IMPERIAL)!!
        assertEquals(listOf(StatField(StatType.DISTANCE, 10_010.0), StatField(StatType.PACE, 1000.0 / (10_010.0 / 2_890.0)), StatField(StatType.TIME, 2_890.0)), made.fields)
        assertEquals(UnitSystem.IMPERIAL, made.units)
        assertEquals(Rgba.WHITE, made.color)
        // A hidden one isn't used.
        assertEquals(made.fields, PhotoGif.sticker(PhotoLayers.setHidden(with, "s", true), UnitSystem.IMPERIAL)?.fields)
        assertNull(PhotoGif.sticker(photo(), UnitSystem.METRIC))
    }
}
