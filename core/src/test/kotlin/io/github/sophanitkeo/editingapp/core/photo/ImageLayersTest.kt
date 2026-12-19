package io.github.sophanitkeo.editingapp.core.photo

import io.github.sophanitkeo.editingapp.core.model.CropAspect
import io.github.sophanitkeo.editingapp.core.model.CropSpec
import io.github.sophanitkeo.editingapp.core.model.ImageOverlay
import io.github.sophanitkeo.editingapp.core.model.ImageShape
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.photo
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ImageLayersTest {
    /** A 4:3 photo, 4000×3000 upright. */
    private val layer = ImageLayers.create("i", "content://photos/1", 4000, 3000)

    private fun assertNear(expected: Float, actual: Float, message: String? = null) =
        assertTrue(abs(expected - actual) < 1e-4f, "${message ?: ""} expected $expected but was $actual")

    private fun assertRect(expected: NormalizedRect, actual: NormalizedRect) {
        assertNear(expected.left, actual.left, "left")
        assertNear(expected.top, actual.top, "top")
        assertNear(expected.right, actual.right, "right")
        assertNear(expected.bottom, actual.bottom, "bottom")
    }

    @Test
    fun `a photo added alone sits in the middle, whole and unframed`() {
        assertEquals(0.5f, layer.transform.centerX)
        assertEquals(0.5f, layer.transform.centerY)
        assertEquals(1f, layer.transform.scale)
        assertEquals(CropSpec(), layer.crop)
        assertFalse(layer.cutOut)
        assertEquals(1f, layer.opacity)
    }

    @Test
    fun `photos added together cascade around the middle so each can be seen`() {
        val centers = (0 until 3).map { ImageLayers.create("i$it", "u", 10, 10, index = it, count = 3).transform.centerX }
        listOf(0.45f, 0.5f, 0.55f).zip(centers).forEach { (expected, actual) -> assertNear(expected, actual) }
        // After five, they start again.
        val sixth = ImageLayers.create("i5", "u", 10, 10, index = 5, count = 8).transform
        assertEquals(ImageLayers.create("i0", "u", 10, 10, index = 0, count = 8).transform, sixth)
    }

    @Test
    fun `photos are added on top, in order`() {
        val project = PhotoOverlays.add(photo(), PhotoOverlays.text("t", "GO"))
        val added = ImageLayers.add(project, listOf(layer, layer.copy(id = "j")))
        assertEquals(listOf("t", "i", "j"), added.overlays.map { it.id })
        assertSame(project, ImageLayers.add(project, emptyList()))
    }

    @Test
    fun `at scale 1 the long edge is half the canvas's short edge, border included`() {
        val frame = ImageLayers.frameSize(layer, shortEdge = 1080f)
        assertNear(540f, frame.width)
        assertNear(405f, frame.height)
        // A border of 5% of the photo's short edge adds to both sides, and the whole still fits.
        val framed = ImageLayers.frameSize(layer.copy(border = 0.05f), shortEdge = 1080f)
        assertNear(540f, framed.width)
        // 4000 + 300 by 3000 + 300, scaled to 540 wide.
        assertNear(540f * 3300f / 4300f, framed.height)
    }

    @Test
    fun `borders are as wide as a share of the photo's short edge, and no wider than the most`() {
        assertNear(150f, ImageLayers.borderPixels(layer.copy(border = 0.05f)))
        assertNear(3000f * ImageOverlay.MAX_BORDER, ImageLayers.borderPixels(layer.copy(border = 1f)))
        assertNear(0f, ImageLayers.borderPixels(layer.copy(border = -1f)))
    }

    @Test
    fun `picking a border color gives a layer without a border one`() {
        val volt = ImageLayers.setBorderColor(layer, Rgba.VOLT)
        assertEquals(Rgba.VOLT, volt.borderColor)
        assertEquals(ImageLayers.DEFAULT_BORDER, volt.border)
        // A border already there keeps its width.
        val wide = layer.copy(border = 0.06f)
        assertEquals(0.06f, ImageLayers.setBorderColor(wide, Rgba.BLACK).border)
    }

    @Test
    fun `a fixed crop ratio starts from the largest centered area`() {
        val square = ImageLayers.setCropAspect(layer, CropAspect.RATIO_1_1)
        assertEquals(CropAspect.RATIO_1_1, square.crop.aspect)
        assertRect(NormalizedRect(0.125f, 0f, 0.875f, 1f), square.crop.rect)
        assertNear(0.75f, ImageLayers.normalizedCropRatio(square)!!)
        assertNull(ImageLayers.normalizedCropRatio(layer))
        // A free crop stays where it is.
        val moved = ImageLayers.setCropRect(layer, NormalizedRect(0.1f, 0.1f, 0.6f, 0.5f))
        assertEquals(moved.crop.rect, ImageLayers.setCropAspect(moved, CropAspect.FREE).crop.rect)
    }

    @Test
    fun `a crop stays inside the photo and isn't too small`() {
        val cropped = ImageLayers.setCropRect(layer, NormalizedRect(-0.2f, 0.9f, 0.3f, 0.91f))
        assertTrue(cropped.crop.rect.left >= 0f)
        assertTrue(cropped.crop.rect.bottom <= 1f)
        assertTrue(cropped.crop.rect.height >= PhotoGeometry.MIN_CROP_FRACTION - 1e-6f)
    }

    @Test
    fun `a circle crops square, from the middle of the crop`() {
        val circle = ImageLayers.setShape(layer, ImageShape.CIRCLE)
        assertEquals(ImageShape.CIRCLE, circle.shape)
        assertEquals(CropAspect.RATIO_1_1, circle.crop.aspect)
        assertRect(NormalizedRect(0.125f, 0f, 0.875f, 1f), circle.crop.rect)
        val picture = ImageLayers.pictureSize(circle)
        assertNear(picture.width, picture.height)
        // Other ratios can't be picked for it; a square one can.
        assertFalse(ImageLayers.canCrop(circle, CropAspect.RATIO_16_9))
        assertSame(circle, ImageLayers.setCropAspect(circle, CropAspect.FREE))
        assertTrue(ImageLayers.canCrop(circle, CropAspect.RATIO_1_1))
        // Resetting keeps it square.
        assertEquals(CropAspect.RATIO_1_1, ImageLayers.resetCrop(circle).crop.aspect)
        // Back to a rectangle, the crop stays as it is.
        assertEquals(circle.crop, ImageLayers.setShape(circle, ImageShape.RECTANGLE).crop)
    }

    @Test
    fun `a circle with an odd crop shows the middle square of it`() {
        val odd = layer.copy(shape = ImageShape.CIRCLE, crop = CropSpec(NormalizedRect(0f, 0f, 1f, 0.5f)))
        // 4000×1500 kept: its middle 1500×1500.
        val region = ImageLayers.shownRegion(odd)
        assertRect(NormalizedRect(0.3125f, 0f, 0.6875f, 0.5f), region)
    }

    @Test
    fun `a cut-out shows only where the person is in its crop`() {
        val person = NormalizedRect(0.4f, 0.2f, 0.7f, 1f)
        val cut = ImageLayers.setCutOut(layer, person)
        assertTrue(cut.cutOut)
        assertEquals(person, ImageLayers.shownRegion(cut))
        // Cropped through the person, it shows what's left of them.
        val cropped = ImageLayers.setCropRect(cut, NormalizedRect(0f, 0f, 1f, 0.6f))
        assertRect(NormalizedRect(0.4f, 0.2f, 0.7f, 0.6f), ImageLayers.shownRegion(cropped))
        // Cropped away from the person, it falls back to the crop.
        val away = ImageLayers.setCropRect(cut, NormalizedRect(0f, 0f, 0.3f, 0.3f))
        assertEquals(away.crop.rect, ImageLayers.shownRegion(away))
        // Its shape doesn't matter: the person is the shape.
        assertEquals(person, ImageLayers.shownRegion(cut.copy(shape = ImageShape.CIRCLE)))
        // Showing the whole photo again forgets where the person was.
        val whole = ImageLayers.setCutOut(cut, null)
        assertFalse(whole.cutOut)
        assertNull(whole.personBounds)
    }

    @Test
    fun `a circle crops square again once it's no longer cut out`() {
        // Cut out, a circle can be cropped any way: the person is the shape.
        val cut = ImageLayers.setCutOut(ImageLayers.setShape(layer, ImageShape.CIRCLE), NormalizedRect.FULL)
        val free = ImageLayers.setCropRect(ImageLayers.setCropAspect(cut, CropAspect.FREE), NormalizedRect(0f, 0f, 1f, 0.5f))
        assertEquals(CropAspect.FREE, free.crop.aspect)
        // The whole photo again: the middle square of that crop, 4000×1500.
        val whole = ImageLayers.setCutOut(free, null)
        assertEquals(CropAspect.RATIO_1_1, whole.crop.aspect)
        assertRect(NormalizedRect(0.3125f, 0f, 0.6875f, 0.5f), whole.crop.rect)
        // Another photo in its place, of another shape.
        val replaced = ImageLayers.replace(free, "content://photos/3", 3000, 4000)
        assertEquals(CropAspect.RATIO_1_1, replaced.crop.aspect)
        val picture = ImageLayers.pictureSize(replaced)
        assertNear(picture.width, picture.height)
    }

    @Test
    fun `the person's box comes from the sure part of the mask, with a little room`() {
        val width = 100
        val height = 50
        val alpha = ByteArray(width * height)
        // Sure from (20, 10) to (59, 39); a faint pixel elsewhere doesn't count.
        for (y in 10 until 40) for (x in 20 until 60) alpha[y * width + x] = 255.toByte()
        alpha[2 * width + 95] = 60
        val bounds = ImageLayers.personBounds(alpha, width, height)!!
        assertRect(NormalizedRect(0.2f - 0.02f, 0.2f - 0.02f, 0.6f + 0.02f, 0.8f + 0.02f), bounds)
        assertNull(ImageLayers.personBounds(ByteArray(width * height), width, height))
    }

    @Test
    fun `the person's box reads rows that are padded`() {
        val alpha = ByteArray(8 * 2)
        alpha[8 + 3] = 200.toByte()
        val bounds = ImageLayers.personBounds(alpha, width = 4, height = 2, rowBytes = 8)!!
        assertRect(NormalizedRect(0.73f, 0.48f, 1f, 1f), bounds)
    }

    @Test
    fun `another photo in its place keeps the crop when it's the same shape, and starts it again otherwise`() {
        val cropped = ImageLayers.setCutOut(ImageLayers.setCropAspect(layer, CropAspect.RATIO_4_5), NormalizedRect.FULL)
        val sameShape = ImageLayers.replace(cropped, "content://photos/2", 2000, 1500)
        assertEquals("content://photos/2", sameShape.sourceUri)
        assertEquals(cropped.crop, sameShape.crop)
        assertFalse(sameShape.cutOut)
        val upright = ImageLayers.replace(cropped, "content://photos/3", 3000, 4000)
        assertEquals(CropAspect.RATIO_4_5, upright.crop.aspect)
        assertNear(0.8f * 4000f / 3000f, upright.crop.rect.width / upright.crop.rect.height)
        val free = ImageLayers.setCropRect(layer, NormalizedRect(0.1f, 0.1f, 0.5f, 0.5f))
        assertEquals(CropSpec(), ImageLayers.replace(free, "content://photos/3", 3000, 4000).crop)
        assertSame(layer, ImageLayers.replace(layer, "content://photos/4", 0, 10))
        // It keeps its place and frame.
        val framed = layer.copy(border = 0.03f, shadow = true, opacity = 0.5f)
        val replaced = ImageLayers.replace(framed, "content://photos/2", 2000, 1500)
        assertEquals(framed.transform, replaced.transform)
        assertEquals(0.03f, replaced.border)
        assertTrue(replaced.shadow)
        assertEquals(0.5f, replaced.opacity)
    }

    @Test
    fun `overlaps of rectangles`() {
        assertEquals(
            NormalizedRect(0.5f, 0.5f, 0.6f, 0.6f),
            ImageLayers.intersect(NormalizedRect(0f, 0f, 0.6f, 0.6f), NormalizedRect(0.5f, 0.5f, 1f, 1f)),
        )
        assertNull(ImageLayers.intersect(NormalizedRect(0f, 0f, 0.5f, 0.5f), NormalizedRect(0.5f, 0.5f, 1f, 1f)))
    }
}
