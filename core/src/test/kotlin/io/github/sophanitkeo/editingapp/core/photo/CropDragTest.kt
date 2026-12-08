package io.github.sophanitkeo.editingapp.core.photo

import io.github.sophanitkeo.editingapp.core.assertRectEquals
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import kotlin.test.Test
import kotlin.test.assertEquals

class CropDragTest {
    private val box = NormalizedRect(0.2f, 0.2f, 0.6f, 0.6f)

    @Test
    fun `the box moves, and stays on the photo`() {
        assertRectEquals(NormalizedRect(0.3f, 0.1f, 0.7f, 0.5f), CropDrag.drag(box, CropHandle.MOVE, 0.1f, -0.1f))
        assertRectEquals(NormalizedRect(0.6f, 0f, 1f, 0.4f), CropDrag.drag(box, CropHandle.MOVE, 0.9f, -0.9f))
    }

    @Test
    fun `free crops pull edges and corners`() {
        assertRectEquals(NormalizedRect(0.1f, 0.2f, 0.6f, 0.6f), CropDrag.drag(box, CropHandle.LEFT, -0.1f, 0.5f))
        assertRectEquals(NormalizedRect(0.2f, 0.2f, 0.6f, 0.8f), CropDrag.drag(box, CropHandle.BOTTOM, 0.5f, 0.2f))
        assertRectEquals(NormalizedRect(0.2f, 0.1f, 0.7f, 0.6f), CropDrag.drag(box, CropHandle.TOP_RIGHT, 0.1f, -0.1f))
        // Not past the photo's edge, and not smaller than the smallest crop.
        assertRectEquals(NormalizedRect(0f, 0.2f, 0.6f, 0.6f), CropDrag.drag(box, CropHandle.LEFT, -0.5f, 0f))
        assertRectEquals(NormalizedRect(0.55f, 0.2f, 0.6f, 0.6f), CropDrag.drag(box, CropHandle.LEFT, 0.9f, 0f))
    }

    @Test
    fun `fixed ratios grow and shrink from the opposite corner`() {
        // A square box on a square photo.
        val grown = CropDrag.drag(box, CropHandle.BOTTOM_RIGHT, 0.1f, 0.05f, ratio = 1f)
        assertRectEquals(NormalizedRect(0.2f, 0.2f, 0.7f, 0.7f), grown)
        val shrunk = CropDrag.drag(box, CropHandle.TOP_LEFT, 0.1f, 0.2f, ratio = 1f)
        assertRectEquals(NormalizedRect(0.3f, 0.3f, 0.6f, 0.6f), shrunk)
        // Out of room at the bottom: the box grows no further than the photo allows.
        val stopped = CropDrag.drag(box, CropHandle.BOTTOM_RIGHT, 0.2f, 0.9f, ratio = 1f)
        assertRectEquals(NormalizedRect(0.2f, 0.2f, 1f, 1f), stopped)
        // A box twice as wide as tall keeps that.
        val wide = CropDrag.drag(NormalizedRect(0.1f, 0.1f, 0.5f, 0.3f), CropHandle.BOTTOM_RIGHT, 0.2f, 0f, ratio = 2f)
        assertEquals(2f, wide.width / wide.height, 1e-4f)
        assertEquals(0.6f, wide.width, 1e-4f)
        // Edges do nothing with a fixed ratio.
        assertEquals(box, CropDrag.drag(box, CropHandle.RIGHT, 0.1f, 0f, ratio = 1f))
        // Squeezed to nothing, it stops at the smallest crop.
        val tiny = CropDrag.drag(box, CropHandle.BOTTOM_RIGHT, -0.5f, -0.5f, ratio = 1f)
        assertEquals(PhotoGeometry.MIN_CROP_FRACTION, tiny.width, 1e-5f)
    }
}
