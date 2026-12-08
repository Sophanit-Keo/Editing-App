package io.github.sophanitkeo.editingapp.core.photo

import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.CropAspect
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.SportIcon
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.photo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class PhotoOverlaysTest {

    private val text = PhotoOverlays.text("t", "Hello")
    private val badge = PhotoOverlays.badge("b", Badge.PB)
    private val project = photo().copy(overlays = listOf(text, badge))

    @Test
    fun `add, change, move and remove`() {
        val sticker = PhotoOverlays.sticker("s", SportIcon.MEDAL)
        assertEquals(listOf(text, badge, sticker), PhotoOverlays.add(project, sticker).overlays)

        val changed = text.copy(text = "Bye")
        assertEquals(listOf(changed, badge), PhotoOverlays.update(project, changed).overlays)
        assertSame(project, PhotoOverlays.update(project, sticker))

        // Moves stay on the photo, within the scale limits.
        val moved = PhotoOverlays.move(project, "b", Transform(centerX = 1.4f, centerY = 0.3f, scale = 20f))
        assertEquals(Transform(centerX = 1f, centerY = 0.3f, scale = 5f), moved.overlays[1].transform)
        assertSame(project, PhotoOverlays.move(project, "nope", Transform()))

        assertEquals(listOf(badge), PhotoOverlays.remove(project, "t").overlays)
        assertEquals(listOf(badge, text), PhotoOverlays.bringToFront(project, "t").overlays)
    }

    @Test
    fun `sport icons`() {
        assertEquals(
            listOf(SportIcon.RUN, SportIcon.BIKE, SportIcon.TENNIS, SportIcon.TROPHY),
            Sport.entries.map(PhotoOverlays::iconOf),
        )
    }

    @Test
    fun `the photo's shape as shown`() {
        assertEquals(4f / 3f, PhotoGeometry.shownAspect(photo()), 1e-5f)
        assertEquals(3f / 4f, PhotoGeometry.shownAspect(PhotoEdits.rotateClockwise(photo())), 1e-5f)
        assertEquals(0.8f, PhotoGeometry.shownAspect(PhotoEdits.setCropAspect(photo(), CropAspect.RATIO_4_5)), 1e-4f)
        assertEquals(1f, PhotoGeometry.shownAspect(photo(width = 0, height = 0)))
    }
}
