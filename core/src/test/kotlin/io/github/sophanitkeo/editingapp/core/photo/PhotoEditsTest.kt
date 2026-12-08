package io.github.sophanitkeo.editingapp.core.photo

import io.github.sophanitkeo.editingapp.core.assertRectEquals
import io.github.sophanitkeo.editingapp.core.model.CropAspect
import io.github.sophanitkeo.editingapp.core.model.CropSpec
import io.github.sophanitkeo.editingapp.core.model.FocusEffect
import io.github.sophanitkeo.editingapp.core.model.FocusMode
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.PhotoExportSettings
import io.github.sophanitkeo.editingapp.core.model.PhotoFormat
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.Size
import io.github.sophanitkeo.editingapp.core.photo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PhotoGeometryTest {

    @Test
    fun `quarter turns`() {
        assertEquals(3, PhotoGeometry.normalizeTurns(-1))
        assertEquals(1, PhotoGeometry.normalizeTurns(5))
        assertEquals(0, PhotoGeometry.normalizeTurns(4))
        assertEquals(Size(3000, 4000), PhotoGeometry.orientedSize(4000, 3000, 1))
        assertEquals(Size(4000, 3000), PhotoGeometry.orientedSize(4000, 3000, 2))
    }

    @Test
    fun `rotating and flipping crop rectangles`() {
        val rect = NormalizedRect(0.1f, 0.2f, 0.5f, 0.6f)
        assertRectEquals(NormalizedRect(0.4f, 0.1f, 0.8f, 0.5f), PhotoGeometry.rotateClockwise(rect))
        var turned = rect
        repeat(4) { turned = PhotoGeometry.rotateClockwise(turned) }
        assertRectEquals(rect, turned)
        assertRectEquals(NormalizedRect(0.5f, 0.2f, 0.9f, 0.6f), PhotoGeometry.flipHorizontally(rect))
        assertRectEquals(rect, PhotoGeometry.flipHorizontally(PhotoGeometry.flipHorizontally(rect)))
    }

    @Test
    fun `the shown photo is the source turned, then mirrored`() {
        val topLeft = NormalizedPoint(0f, 0f)
        assertEquals(NormalizedPoint(0f, 0f), PhotoGeometry.toShown(topLeft, 0, false))
        // A quarter turn clockwise brings the top-left corner to the top right; mirroring takes it back left.
        assertEquals(NormalizedPoint(1f, 0f), PhotoGeometry.toShown(topLeft, 1, false))
        assertEquals(NormalizedPoint(0f, 0f), PhotoGeometry.toShown(topLeft, 1, true))
        assertEquals(NormalizedPoint(1f, 1f), PhotoGeometry.toShown(topLeft, 2, false))
        assertEquals(NormalizedPoint(0.75f, 0.5f), PhotoGeometry.toShown(NormalizedPoint(0.5f, 0.25f), 1, false))
    }

    @Test
    fun `centered crops`() {
        assertNull(PhotoGeometry.ratioOf(CropAspect.FREE, 4000, 3000))
        assertEquals(4f / 3f, assertNotNull(PhotoGeometry.ratioOf(CropAspect.ORIGINAL, 4000, 3000)), 1e-6f)
        assertEquals(0.8f, assertNotNull(PhotoGeometry.ratioOf(CropAspect.RATIO_4_5, 4000, 3000)), 1e-6f)

        assertRectEquals(NormalizedRect(0.125f, 0f, 0.875f, 1f), PhotoGeometry.centeredCrop(4000, 3000, CropAspect.RATIO_1_1))
        assertRectEquals(
            NormalizedRect(0f, 0.2890625f, 1f, 0.7109375f),
            PhotoGeometry.centeredCrop(3000, 4000, CropAspect.RATIO_16_9),
        )
        assertEquals(NormalizedRect.FULL, PhotoGeometry.centeredCrop(4000, 3000, CropAspect.FREE))
        assertEquals(NormalizedRect.FULL, PhotoGeometry.centeredCrop(0, 0, CropAspect.RATIO_1_1))

        // In pixels, the crop really has the requested 4:5 shape.
        val crop = PhotoGeometry.cropPixels(PhotoGeometry.centeredCrop(4000, 3000, CropAspect.RATIO_4_5), 4000, 3000)
        assertEquals(IntRect(800, 0, 3200, 3000), crop)
    }

    @Test
    fun `crops are kept inside the image`() {
        assertRectEquals(
            NormalizedRect(0f, 0.1f, 0.7f, 0.4f),
            PhotoGeometry.constrain(NormalizedRect(-0.2f, 0.1f, 0.5f, 0.4f)),
        )
        assertRectEquals(NormalizedRect(0.6f, 0f, 1f, 1f), PhotoGeometry.constrain(NormalizedRect(0.8f, 0f, 1.2f, 1f)))
        val tiny = PhotoGeometry.constrain(NormalizedRect(0.5f, 0.5f, 0.51f, 0.51f))
        assertEquals(PhotoGeometry.MIN_CROP_FRACTION, tiny.width, 1e-6f)
        assertEquals(PhotoGeometry.MIN_CROP_FRACTION, tiny.height, 1e-6f)
    }

    @Test
    fun `pixel crops and export size`() {
        assertEquals(IntRect(0, 0, 4000, 3000), PhotoGeometry.cropPixels(NormalizedRect.FULL, 4000, 3000))
        // Large photos are scaled down to the export limit; small ones are never scaled up.
        assertEquals(Size(4096, 2731), PhotoGeometry.outputSize(6000, 4000, 4096))
        assertEquals(Size(2000, 1000), PhotoGeometry.outputSize(2000, 1000, 4096))

        val turned = photo(4000, 3000).copy(rotationQuarterTurns = 1)
        assertEquals(Size(3000, 4000), PhotoGeometry.exportSize(turned))
        assertEquals(
            Size(2304, 3072),
            PhotoGeometry.exportSize(turned.copy(export = PhotoExportSettings(maxLongEdgePx = 3072))),
        )
    }
}

class PhotoEditsTest {
    private val rect = NormalizedRect(0.1f, 0.2f, 0.5f, 0.6f)

    @Test
    fun `turns and mirrors act on the photo as shown, whatever came before`() {
        val points = listOf(NormalizedPoint(0.1f, 0.2f), NormalizedPoint(0.9f, 0.35f), NormalizedPoint(0.5f, 0.8f))
        fun shown(project: PhotoProject) =
            points.map { PhotoGeometry.toShown(it, project.rotationQuarterTurns, project.flipHorizontal) }
        fun assertSame(expected: List<NormalizedPoint>, actual: List<NormalizedPoint>) =
            expected.zip(actual).forEach { (e, a) ->
                assertEquals(e.x, a.x, 1e-5f)
                assertEquals(e.y, a.y, 1e-5f)
            }

        var project = photo()
        // Turns while mirrored and unmirrored, at even and odd turns.
        for (turn in listOf(true, false, true, true, false, true, false, false, true)) {
            val before = shown(project)
            if (turn) {
                project = PhotoEdits.rotateClockwise(project)
                assertSame(before.map { NormalizedPoint(1f - it.y, it.x) }, shown(project))
            } else {
                project = PhotoEdits.flipHorizontally(project)
                assertSame(before.map { NormalizedPoint(1f - it.x, it.y) }, shown(project))
            }
        }
    }

    @Test
    fun `rotating turns the photo and its crop`() {
        val cropped = PhotoEdits.setCropRect(photo(), rect)
        val turned = PhotoEdits.rotateClockwise(cropped)
        assertEquals(1, turned.rotationQuarterTurns)
        assertRectEquals(NormalizedRect(0.4f, 0.1f, 0.8f, 0.5f), turned.crop.rect)
        assertEquals(0, PhotoEdits.rotateClockwise(cropped.copy(rotationQuarterTurns = 3)).rotationQuarterTurns)
    }

    @Test
    fun `a fixed crop ratio survives rotation`() {
        val fourFive = PhotoEdits.setCropAspect(photo(4000, 3000), CropAspect.RATIO_4_5)
        assertRectEquals(NormalizedRect(0.2f, 0f, 0.8f, 1f), fourFive.crop.rect)

        val turned = PhotoEdits.rotateClockwise(fourFive)
        assertEquals(CropAspect.RATIO_4_5, turned.crop.aspect)
        assertRectEquals(NormalizedRect(0f, 0.03125f, 1f, 0.96875f), turned.crop.rect)
        val pixels = PhotoGeometry.cropPixels(turned.crop.rect, 3000, 4000)
        assertEquals(0.8f, pixels.width.toFloat() / pixels.height, 0.001f)
    }

    @Test
    fun `flipping mirrors the crop`() {
        val flipped = PhotoEdits.flipHorizontally(PhotoEdits.setCropRect(photo(), rect))
        assertTrue(flipped.flipHorizontal)
        assertRectEquals(NormalizedRect(0.5f, 0.2f, 0.9f, 0.6f), flipped.crop.rect)
        assertFalse(PhotoEdits.flipHorizontally(flipped).flipHorizontal)
    }

    @Test
    fun `crop ratio, reset and zoom`() {
        val square = PhotoEdits.setCropAspect(photo(4000, 3000), CropAspect.RATIO_1_1)
        assertEquals(CropAspect.RATIO_1_1, square.crop.aspect)
        assertRectEquals(NormalizedRect(0.125f, 0f, 0.875f, 1f), square.crop.rect)

        // Switching to a free crop keeps the current rectangle.
        val free = PhotoEdits.setCropAspect(square, CropAspect.FREE)
        assertEquals(CropAspect.FREE, free.crop.aspect)
        assertEquals(square.crop.rect, free.crop.rect)
        assertEquals(CropSpec(), PhotoEdits.resetCrop(square).crop)

        val turned = PhotoEdits.flipHorizontally(PhotoEdits.rotateClockwise(square))
        assertEquals(photo(4000, 3000), PhotoEdits.resetGeometry(turned))

        val zoomedIn = PhotoEdits.zoomCrop(photo(), 2f)
        assertRectEquals(NormalizedRect(0.25f, 0.25f, 0.75f, 0.75f), zoomedIn.crop.rect)
        // Zooming out stops at the full image.
        assertRectEquals(NormalizedRect.FULL, PhotoEdits.zoomCrop(zoomedIn, 0.25f).crop.rect)
    }

    @Test
    fun `the crop tool's shape and ratio`() {
        val landscape = photo(4000, 3000)
        assertEquals(4f / 3f, PhotoGeometry.orientedAspect(landscape), 1e-5f)
        assertEquals(0.75f, PhotoGeometry.orientedAspect(PhotoEdits.rotateClockwise(landscape)), 1e-5f)
        assertNull(PhotoGeometry.normalizedCropRatio(landscape))
        // A square crop of a 4:3 photo is 3/4 as wide as tall in normalized units; turned, 4/3.
        val square = PhotoEdits.setCropAspect(landscape, CropAspect.RATIO_1_1)
        assertEquals(0.75f, PhotoGeometry.normalizedCropRatio(square)!!, 1e-5f)
        assertEquals(4f / 3f, PhotoGeometry.normalizedCropRatio(PhotoEdits.rotateClockwise(square))!!, 1e-5f)
        // The original shape is the whole photo's shape: 1 in normalized units.
        assertEquals(1f, PhotoGeometry.normalizedCropRatio(PhotoEdits.setCropAspect(landscape, CropAspect.ORIGINAL))!!, 1e-5f)
        assertNull(PhotoGeometry.normalizedCropRatio(photo(0, 0)))
    }

    @Test
    fun `focus mode and strength`() {
        val blurred = PhotoEdits.setFocusMode(photo(), FocusMode.BLUR_BACKGROUND)
        assertEquals(FocusEffect(FocusMode.BLUR_BACKGROUND, strength = 0.6f), blurred.focus)
        // Switching the mode keeps the strength chosen.
        val strong = PhotoEdits.setFocusStrength(blurred, 0.9f)
        assertEquals(FocusEffect(FocusMode.SPOTLIGHT, strength = 0.9f), PhotoEdits.setFocusMode(strong, FocusMode.SPOTLIGHT).focus)
        assertEquals(1f, PhotoEdits.setFocusStrength(blurred, 1.5f).focus.strength)
        assertEquals(0f, PhotoEdits.setFocusStrength(blurred, -0.2f).focus.strength)
        assertEquals(blurred, PhotoEdits.setFocusStrength(blurred, Float.NaN))
    }

    @Test
    fun `export settings are kept valid`() {
        val png = PhotoEdits.setExportSettings(photo(), PhotoExportSettings(PhotoFormat.PNG, jpegQuality = 80, maxLongEdgePx = 2048))
        assertEquals(PhotoExportSettings(PhotoFormat.PNG, 80, 2048), png.export)
        val wild = PhotoEdits.setExportSettings(photo(), PhotoExportSettings(jpegQuality = 140, maxLongEdgePx = 10_000))
        assertEquals(PhotoExportSettings(jpegQuality = 100, maxLongEdgePx = PhotoEdits.MAX_EXPORT_LONG_EDGE), wild.export)
        assertEquals(1, PhotoEdits.setExportSettings(photo(), PhotoExportSettings(jpegQuality = 0, maxLongEdgePx = 0)).export.jpegQuality)
    }

    @Test
    fun `crop rectangles are kept inside the image`() {
        val outside = PhotoEdits.setCropRect(photo(), NormalizedRect(0.8f, 0f, 1.2f, 1f))
        assertRectEquals(NormalizedRect(0.6f, 0f, 1f, 1f), outside.crop.rect)
    }
}
