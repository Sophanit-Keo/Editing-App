package io.github.sophanitkeo.editingapp.core.photo

import io.github.sophanitkeo.editingapp.core.assertRectEquals
import io.github.sophanitkeo.editingapp.core.model.CropAspect
import io.github.sophanitkeo.editingapp.core.model.CropSpec
import io.github.sophanitkeo.editingapp.core.model.FilterId
import io.github.sophanitkeo.editingapp.core.model.FocusMode
import io.github.sophanitkeo.editingapp.core.model.Look
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.photo
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Pointing a photo project at its photo again, once the photo has moved or gone. */
class PhotoRelinkTest {
    private val copy = "content://media/photo-copy"

    /** A 4000×3000 photo turned, mirrored and cropped square off center, with a look, a focus effect and some text. */
    private val edited = run {
        val turned = PhotoEdits.flipHorizontally(PhotoEdits.rotateClockwise(photo()))
        // Turned, the photo is 3000 wide by 4000 tall: a square is 0.6 of its width by 0.45 of its height.
        val square = PhotoEdits.setCropRect(
            PhotoEdits.setCropAspect(turned, CropAspect.RATIO_1_1),
            NormalizedRect(0.1f, 0.3f, 0.7f, 0.75f),
        )
        val looked = PhotoEdits.setFocusMode(square.copy(look = Look(filter = FilterId.VIVID)), FocusMode.SPOTLIGHT)
        PhotoOverlays.add(looked, PhotoOverlays.text("t", "FINISH"))
    }

    @Test
    fun `the same photo, moved or copied, keeps every edit`() {
        assertEquals(edited.copy(sourceUri = copy), PhotoEdits.relink(edited, copy, 4000, 3000))

        // A smaller copy: the crop keeps its place.
        val half = PhotoEdits.relink(edited, copy, 2000, 1500)
        assertEquals(edited.copy(sourceUri = copy, sourceWidth = 2000, sourceHeight = 1500), half)
    }

    @Test
    fun `a copy a pixel off keeps its crop square`() {
        // 757 is a little more than three quarters of 1000: the crop as it was would be 454 by 450 pixels.
        val relinked = PhotoEdits.relink(edited, copy, 1000, 757)

        assertRectEquals(edited.crop.rect, relinked.crop.rect, tolerance = 0.01f)
        val size = PhotoGeometry.exportSize(relinked)
        assertTrue(abs(size.width - size.height) <= 1, "$size")
        assertEquals(edited.copy(sourceUri = copy, sourceWidth = 1000, sourceHeight = 757, crop = relinked.crop), relinked)
    }

    @Test
    fun `another photo starts the crop again, keeping its ratio`() {
        val relinked = PhotoEdits.relink(edited, copy, 3000, 4500)

        assertEquals(CropAspect.RATIO_1_1, relinked.crop.aspect)
        // Turned, the new photo is 4500 wide by 3000 tall: the largest square is its full height, centered.
        assertRectEquals(NormalizedRect(1f / 6f, 0f, 5f / 6f, 1f), relinked.crop.rect)
        assertEquals(1f, PhotoGeometry.shownAspect(relinked), 1e-4f)
        // Turns, mirroring, the look, the focus effect and the overlays stay.
        assertEquals(edited.copy(sourceUri = copy, sourceWidth = 3000, sourceHeight = 4500, crop = relinked.crop), relinked)
    }

    @Test
    fun `a free crop keeps its place on the same shape, and starts again on another`() {
        val free = PhotoEdits.setCropRect(photo(), NormalizedRect(0.1f, 0.1f, 0.6f, 0.9f))
        assertEquals(free.crop, PhotoEdits.relink(free, copy, 2000, 1500).crop)
        assertEquals(CropSpec(), PhotoEdits.relink(free, copy, 3000, 4500).crop)

        val original = PhotoEdits.setCropAspect(photo(), CropAspect.ORIGINAL)
        val relinked = PhotoEdits.relink(original, copy, 3000, 4500)
        assertEquals(CropAspect.ORIGINAL, relinked.crop.aspect)
        assertRectEquals(NormalizedRect.FULL, relinked.crop.rect)
    }

    @Test
    fun `nothing changes for the same file or a photo without a size`() {
        assertSame(edited, PhotoEdits.relink(edited, edited.sourceUri, 4000, 3000))
        assertSame(edited, PhotoEdits.relink(edited, copy, 0, 3000))
        assertSame(edited, PhotoEdits.relink(edited, copy, 4000, -1))
    }

    @Test
    fun `fitting a crop to a ratio shortens its long side around its center`() {
        // 0.8 wide by 0.4 tall: a ratio of 2.
        val wide = NormalizedRect(0.1f, 0.2f, 0.9f, 0.6f)

        assertRectEquals(NormalizedRect(0.2f, 0.2f, 0.8f, 0.6f), PhotoGeometry.fitRatio(wide, 1.5f))
        assertRectEquals(NormalizedRect(0.1f, 0.24f, 0.9f, 0.56f), PhotoGeometry.fitRatio(wide, 2.5f))
        assertSame(wide, PhotoGeometry.fitRatio(wide, 2.00001f))
        assertSame(wide, PhotoGeometry.fitRatio(wide, 0f))
        assertSame(wide, PhotoGeometry.fitRatio(wide, Float.NaN))
    }
}
