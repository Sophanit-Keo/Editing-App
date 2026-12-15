package io.github.sophanitkeo.editingapp.core.render

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.assertRectEquals
import io.github.sophanitkeo.editingapp.core.model.ImageShape
import io.github.sophanitkeo.editingapp.core.model.Keyframe
import io.github.sophanitkeo.editingapp.core.model.Motion
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.RectF
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.Size
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.photo.SizeF
import io.github.sophanitkeo.editingapp.core.photoLayer
import io.github.sophanitkeo.editingapp.core.videoLayer
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MediaLayersTest {
    private val landscape = Size(1920, 1080)

    private fun assertNear(expected: Float, actual: Float, tolerance: Float = 1e-3f) =
        assertTrue(abs(expected - actual) <= tolerance, "expected $expected but was $actual")

    @Test
    fun `at scale 1 a layer's long edge is half the canvas's short edge`() {
        val frame = MediaLayers.frameSize(videoLayer(), 1080f)
        assertNear(540f, frame.width)
        assertNear(303.75f, frame.height)

        // Phones record portrait video turned: the layer stands upright.
        val portrait = MediaLayers.frameSize(videoLayer(rotationDegrees = 90), 1080f)
        assertNear(303.75f, portrait.width)
        assertNear(540f, portrait.height)

        // A border goes around the picture, inside the same long edge.
        val bordered = MediaLayers.frameSize(videoLayer(1000, 500).copy(border = 0.05f), 1080f)
        assertNear(540f, bordered.width)
        assertNear(540f * 550f / 1050f, bordered.height)
        // Borders are at most 8% of the picture's short edge.
        assertEquals(Size(1080, 580), MediaLayers.drawnSize(videoLayer(1000, 500).copy(border = 0.5f), landscape))
    }

    @Test
    fun `a circle shows the middle square of the picture`() {
        val circle = videoLayer().copy(shape = ImageShape.CIRCLE)
        assertRectEquals(NormalizedRect(0.21875f, 0f, 0.78125f, 1f), MediaLayers.shownRegion(circle))
        val upright = videoLayer(rotationDegrees = 270).copy(shape = ImageShape.CIRCLE)
        assertRectEquals(NormalizedRect(0f, 0.21875f, 1f, 0.78125f), MediaLayers.shownRegion(upright))
        val frame = MediaLayers.frameSize(circle, 1080f)
        assertNear(540f, frame.width)
        assertNear(540f, frame.height)

        assertEquals(NormalizedRect.FULL, MediaLayers.shownRegion(videoLayer()))
        assertEquals(NormalizedRect.FULL, MediaLayers.shownRegion(videoLayer(500, 500).copy(shape = ImageShape.CIRCLE)))
        assertEquals(NormalizedRect.FULL, MediaLayers.shownRegion(videoLayer().copy(shape = ImageShape.ROUNDED)))
    }

    @Test
    fun `frames are drawn as large as the canvas could show them, never larger than the file`() {
        // A 4K layer on a portrait 1080p video: no wider than the canvas is tall.
        assertEquals(Size(1920, 1080), MediaLayers.drawnSize(videoLayer(3840, 2160), Size(1080, 1920)))
        // A small file stays its size.
        assertEquals(Size(640, 360), MediaLayers.drawnSize(videoLayer(640, 360), landscape))
        // The border is drawn too.
        assertEquals(Size(1050, 550), MediaLayers.drawnSize(videoLayer(1000, 500).copy(border = 0.05f), landscape))
        // Encoders need even sizes.
        val odd = MediaLayers.drawnSize(videoLayer(1001, 501), landscape)
        assertEquals(0, odd.width % 2)
        assertEquals(0, odd.height % 2)
        assertTrue(abs(odd.width - 1001) <= 1 && abs(odd.height - 501) <= 1, "$odd")
        // A file of unknown size is drawn as full HD.
        assertEquals(Size(1920, 1080), MediaLayers.drawnSize(videoLayer(0, 0), Size(3840, 2160)))
    }

    @Test
    fun `the look puts the picture inside its border`() {
        val layer = videoLayer(1000, 500).copy(border = 0.05f, borderColor = Rgba.VOLT, shape = ImageShape.ROUNDED)
        val look = MediaLayers.look(layer, Size(1050, 550))
        assertEquals(RectF(25f, 25f, 1025f, 525f), look.inside)
        assertEquals(25f, look.border)
        assertEquals(Rgba.VOLT, look.borderColor)
        assertNear(MediaLayers.CORNER * 500f, look.corner)
        assertEquals(NormalizedRect.FULL, look.region)

        // Drawn smaller, everything shrinks with it.
        val half = MediaLayers.look(layer, Size(525, 275))
        assertEquals(12.5f, half.border)
        assertEquals(RectF(12.5f, 12.5f, 512.5f, 262.5f), half.inside)

        val circle = MediaLayers.look(layer.copy(shape = ImageShape.CIRCLE), Size(550, 550))
        assertEquals(RectF(25f, 25f, 525f, 525f), circle.inside)
        assertEquals(0f, circle.corner)
        assertRectEquals(NormalizedRect(0.25f, 0f, 0.75f, 1f), circle.region)

        assertEquals(0f, MediaLayers.look(videoLayer(), Size(1920, 1080)).border)
    }

    @Test
    fun `a frame's outside corners are as round as its look draws them, at any size`() {
        val rounded = videoLayer(1000, 500).copy(border = 0.05f, shape = ImageShape.ROUNDED)
        // The frame is 1050×550 in the file's pixels: twice that here.
        assertNear((MediaLayers.CORNER * 500f + 25f) * 2f, MediaLayers.outerCorner(rounded, SizeF(2100f, 1100f)))
        assertNear(MediaLayers.CORNER * 500f / 2f, MediaLayers.outerCorner(rounded.copy(border = 0f), SizeF(500f, 250f)))

        assertEquals(0f, MediaLayers.outerCorner(rounded.copy(shape = ImageShape.RECTANGLE), SizeF(2100f, 1100f)))

        // A circle is round all the way, border and all.
        val circle = rounded.copy(shape = ImageShape.CIRCLE)
        assertNear(137.5f, MediaLayers.outerCorner(circle, SizeF(275f, 275f)))
        assertNear(50f, MediaLayers.outerCorner(circle.copy(border = 0f), SizeF(100f, 100f)))
    }

    @Test
    fun `picking a border color gives a layer a border`() {
        val picked = MediaLayers.setBorderColor(videoLayer(), Rgba.VOLT)
        assertEquals(Rgba.VOLT, picked.borderColor)
        assertEquals(MediaLayers.DEFAULT_BORDER, picked.border)
        assertEquals(0.2f, MediaLayers.setBorderColor(picked.copy(border = 0.2f), Rgba.WHITE).border)
    }

    @Test
    fun `a layer plays as much of its file as it has, inside the timeline`() {
        // 2 s to 8 s on the timeline, from 5 s into a 10 s file: the file ends at 7 s.
        val trimmed = videoLayer().copy(trimStartUs = 5 * SEC)
        val plan = assertNotNull(LayerPlan.of(trimmed, landscape, 15 * SEC))
        assertEquals(2 * SEC, plan.startUs)
        assertEquals(7 * SEC, plan.endUs)
        assertEquals(5 * SEC, plan.sourceStartUs)
        assertEquals(10 * SEC, plan.sourceEndUs)

        // The timeline ends at 6 s.
        val short = assertNotNull(LayerPlan.of(videoLayer(), landscape, 6 * SEC))
        assertEquals(6 * SEC, short.endUs)
        assertEquals(4 * SEC, short.lengthUs)

        // A photo shows for as long as it's on.
        assertEquals(8 * SEC, assertNotNull(LayerPlan.of(photoLayer(), landscape, 15 * SEC)).endUs)

        // Past the end of the timeline, or with nothing left to play, it doesn't show.
        assertNull(LayerPlan.of(videoLayer(), landscape, 2 * SEC))
        assertNull(LayerPlan.of(videoLayer().copy(trimStartUs = 10 * SEC), landscape, 15 * SEC))
    }

    @Test
    fun `a plan sizes the layer for its canvas`() {
        val plan = assertNotNull(LayerPlan.of(videoLayer(3840, 2160), Size(1080, 1920), 15 * SEC))
        assertNear(540f, plan.frame.width)
        assertNear(303.75f, plan.frame.height)
        assertEquals(Size(1920, 1080), plan.drawnSize)
        assertEquals(RectF(0f, 0f, 1920f, 1080f), plan.look.inside)
    }

    @Test
    fun `the compositor places the layer where its transform puts it`() {
        val layer = videoLayer().copy(
            transform = Transform(centerX = 0.25f, centerY = 0.25f, scale = 1.5f, rotationDegrees = 30f),
            motion = Motion(opacity = 0.8f),
        )
        val plan = assertNotNull(LayerPlan.of(layer, landscape, 15 * SEC))
        val placement = plan.placementAt(3 * SEC)
        // Up and to the left, with y going up.
        assertNear(-0.5f, placement.x)
        assertNear(0.5f, placement.y)
        // Its 1920 pixel wide frames, 1.5 times 540 pixels wide.
        assertNear(1.5f * 540f / 1920f, placement.scale)
        // Turned clockwise as you look at it.
        assertNear(-30f, placement.rotationDegrees)
        assertNear(0.8f, placement.alpha)
    }

    @Test
    fun `a layer is hidden outside its time, and while it's faded out or shrunk away`() {
        val plan = assertNotNull(LayerPlan.of(videoLayer(), landscape, 15 * SEC))
        assertEquals(LayerPlacement.HIDDEN, plan.placementAt(2 * SEC - 1))
        assertEquals(1f, plan.placementAt(2 * SEC).alpha)
        assertEquals(1f, plan.placementAt(8 * SEC - 1).alpha)
        assertEquals(LayerPlacement.HIDDEN, plan.placementAt(8 * SEC))
        assertEquals(0f, LayerPlacement.HIDDEN.alpha)

        // Fading in over its first two seconds.
        val fading = videoLayer().copy(
            motion = Motion(keyframes = listOf(Keyframe(0, Transform(), opacity = 0f), Keyframe(2 * SEC, Transform()))),
        )
        val fadingPlan = assertNotNull(LayerPlan.of(fading, landscape, 15 * SEC))
        assertEquals(LayerPlacement.HIDDEN, fadingPlan.placementAt(2 * SEC))
        val halfway = fadingPlan.placementAt(3 * SEC).alpha
        assertTrue(halfway > 0f && halfway < 1f, "alpha $halfway")
        assertEquals(1f, fadingPlan.placementAt(4 * SEC).alpha)

        val gone = videoLayer().copy(transform = Transform(scale = 0f))
        assertEquals(LayerPlacement.HIDDEN, assertNotNull(LayerPlan.of(gone, landscape, 15 * SEC)).placementAt(3 * SEC))
    }
}
