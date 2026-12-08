package io.github.sophanitkeo.editingapp.core.photo

import io.github.sophanitkeo.editingapp.core.assertRectEquals
import io.github.sophanitkeo.editingapp.core.model.CropAspect
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.photo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class AffineTest {

    private fun assertMaps(expected: NormalizedPoint, transform: Affine, point: NormalizedPoint) {
        val mapped = transform.map(point)
        assertEquals(expected.x, mapped.x, 1e-4f, "x of $point")
        assertEquals(expected.y, mapped.y, 1e-4f, "y of $point")
    }

    @Test
    fun `transforms run in order, and undo`() {
        val scaleThenMove = Affine.scale(2f, 3f).then(Affine.translate(10f, 20f))
        assertMaps(NormalizedPoint(12f, 23f), scaleThenMove, NormalizedPoint(1f, 1f))
        val moveThenScale = Affine.translate(10f, 20f).then(Affine.scale(2f, 3f))
        assertMaps(NormalizedPoint(22f, 63f), moveThenScale, NormalizedPoint(1f, 1f))

        val any = Affine.QUARTER_TURN.then(Affine.scale(4f, 0.5f)).then(Affine.MIRROR).then(Affine.translate(-3f, 7f))
        val point = NormalizedPoint(0.3f, 0.9f)
        assertMaps(point, any.then(any.inverse()), point)
        assertMaps(point, any.inverse().then(any), point)
        assertFailsWith<IllegalArgumentException> { Affine.scale(0f, 1f).inverse() }
    }

    @Test
    fun `quarter turns, mirroring and rectangles`() {
        assertMaps(NormalizedPoint(0.8f, 0.1f), Affine.QUARTER_TURN, NormalizedPoint(0.1f, 0.2f))
        assertMaps(NormalizedPoint(0.9f, 0.2f), Affine.MIRROR, NormalizedPoint(0.1f, 0.2f))
        val rect = NormalizedRect(0.1f, 0.2f, 0.5f, 0.6f)
        assertRectEquals(PhotoGeometry.rotateClockwise(rect), Affine.QUARTER_TURN.mapRect(rect))
        assertRectEquals(PhotoGeometry.flipHorizontally(rect), Affine.MIRROR.mapRect(rect))
        assertEquals(listOf(2f, 0f, 5f, 0f, 3f, 6f, 0f, 0f, 1f), Affine(2f, 0f, 5f, 0f, 3f, 6f).toMatrixValues().toList())
    }
}

class PhotoDrawingTest {

    @Test
    fun `the crop, back in the upright photo`() {
        val cropped = PhotoEdits.setCropRect(photo(), NormalizedRect(0.1f, 0.2f, 0.5f, 0.6f))
        assertRectEquals(cropped.crop.rect, PhotoGeometry.cropInSource(cropped))
        // Turning and mirroring move the crop as shown, but it keeps the same part of the photo.
        var edited = cropped
        repeat(3) { edited = PhotoEdits.rotateClockwise(edited) }
        edited = PhotoEdits.flipHorizontally(edited)
        assertRectEquals(cropped.crop.rect, PhotoGeometry.cropInSource(edited))
        edited = PhotoEdits.rotateClockwise(edited)
        assertRectEquals(cropped.crop.rect, PhotoGeometry.cropInSource(edited))
    }

    @Test
    fun `drawing an upright photo turned, mirrored and cropped`() {
        // A 400×300 photo turned a quarter clockwise is 300×400. Its top-left corner goes to the top right.
        val turned = PhotoEdits.rotateClockwise(photo(width = 400, height = 300))
        val full = PhotoGeometry.drawTransform(turned, NormalizedRect.FULL, 400, 300, 300f, 400f)
        assertEquals(300f, full.mapX(0f, 0f), 1e-3f)
        assertEquals(0f, full.mapY(0f, 0f), 1e-3f)
        assertEquals(0f, full.mapX(400f, 300f), 1e-3f)
        assertEquals(400f, full.mapY(400f, 300f), 1e-3f)

        // Mirrored as well: the top-left corner stays put.
        val mirrored = PhotoEdits.flipHorizontally(turned)
        val flipped = PhotoGeometry.drawTransform(mirrored, NormalizedRect.FULL, 400, 300, 300f, 400f)
        assertEquals(0f, flipped.mapX(0f, 0f), 1e-3f)
        assertEquals(0f, flipped.mapY(0f, 0f), 1e-3f)

        // Cropped to the shown photo's right half, drawn 150×400: the region read is the upright photo's top half,
        // decoded at 200×75. Its corners land on the output's corners.
        val cropped = PhotoEdits.setCropRect(turned, NormalizedRect(0.5f, 0f, 1f, 1f))
        val region = PhotoGeometry.cropInSource(cropped)
        assertRectEquals(NormalizedRect(0f, 0f, 1f, 0.5f), region)
        val part = PhotoGeometry.drawTransform(cropped, region, 200, 75, 150f, 400f)
        assertEquals(150f, part.mapX(0f, 0f), 1e-3f)
        assertEquals(0f, part.mapY(0f, 0f), 1e-3f)
        assertEquals(0f, part.mapX(200f, 75f), 1e-3f)
        assertEquals(400f, part.mapY(200f, 75f), 1e-3f)
    }

    @Test
    fun `decoding only what's needed`() {
        // A 4000×3000 photo for a 2048 preview: scaled to 2048×1536.
        assertEquals(DecodePlan(2048, 1536, null), PhotoGeometry.decodePlan(4000, 3000, NormalizedRect.FULL, 2048))
        // Small photos are never scaled up.
        assertEquals(DecodePlan(800, 600, null), PhotoGeometry.decodePlan(800, 600, NormalizedRect.FULL, 2048))
        // A quarter of the photo, 2000 pixels wide, fits 1000 pixels: the photo is decoded at half size and cut.
        val plan = PhotoGeometry.decodePlan(4000, 3000, NormalizedRect(0.5f, 0.5f, 1f, 1f), 1000)
        assertEquals(2000 to 1500, plan.width to plan.height)
        assertEquals(IntRect(1000, 750, 2000, 1500), plan.crop)
        assertNull(PhotoGeometry.decodePlan(10, 10, NormalizedRect.FULL, 0).crop)

        assertEquals(1, PhotoGeometry.sampleSize(4000, 3000))
        assertEquals(2, PhotoGeometry.sampleSize(4000, 2000))
        assertEquals(4, PhotoGeometry.sampleSize(4000, 1000))
        assertEquals(4, PhotoGeometry.sampleSize(4000, 999))
        assertEquals(1, PhotoGeometry.sampleSize(4000, 0))
    }

    @Test
    fun `an export reads the cropped part at the size it's saved at`() {
        val project = PhotoEdits.setCropAspect(photo(width = 8000, height = 6000), CropAspect.RATIO_1_1)
        val size = PhotoGeometry.exportSize(project)
        assertEquals(4096 to 4096, size.width to size.height)
        val region = PhotoGeometry.cropInSource(project)
        val plan = PhotoGeometry.decodePlan(8000, 6000, region, maxOf(size.width, size.height))
        // Give or take a pixel of rounding, which the plan's region accounts for exactly.
        assertEquals(4096f, plan.crop!!.width.toFloat(), 1f)
        assertEquals(4096, plan.crop.height)
        assertRectEquals(region, plan.region, tolerance = 1f / plan.width)
        assertEquals(plan.crop.width.toFloat() / plan.width, plan.region.width, 1e-6f)
        assertEquals(NormalizedRect.FULL, PhotoGeometry.decodePlan(800, 600, NormalizedRect.FULL, 2048).region)
    }
}
