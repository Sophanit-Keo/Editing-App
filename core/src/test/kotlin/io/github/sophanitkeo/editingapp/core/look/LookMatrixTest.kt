package io.github.sophanitkeo.editingapp.core.look

import io.github.sophanitkeo.editingapp.core.model.Adjustments
import io.github.sophanitkeo.editingapp.core.model.FilterId
import io.github.sophanitkeo.editingapp.core.model.Look
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LookMatrixTest {

    @Test
    fun `a neutral look is the identity`() {
        assertTrue(LookMatrix.forLook(Look()).isIdentity())
        assertTrue(LookMatrix.forLook(Look(filter = FilterId.VIVID, filterIntensity = 0f)).isIdentity())
        // Vignette is drawn separately, not by the color matrix.
        assertTrue(LookMatrix.forLook(Look(adjustments = Adjustments(vignette = 0.7f))).isIdentity())
    }

    @Test
    fun `color neutral looks`() {
        assertTrue(Look().isColorNeutral)
        assertTrue(Look(filter = FilterId.MATTE, filterIntensity = 0f).isColorNeutral)
        assertTrue(Look(adjustments = Adjustments(vignette = 0.5f)).isColorNeutral)
        assertFalse(Look(filter = FilterId.MATTE).isColorNeutral)
        assertFalse(Look(adjustments = Adjustments(tint = 0.1f)).isColorNeutral)
    }

    @Test
    fun `every preset changes colors and keeps alpha`() {
        for (filter in FilterId.entries.filter { it != FilterId.NONE }) {
            val matrix = LookMatrix.preset(filter)
            assertFalse(matrix.isIdentity(), "$filter")
            assertEquals(0x80, matrix.apply(0x80808080.toInt()) ushr 24, "$filter")
        }
        assertTrue(LookMatrix.preset(FilterId.NONE).isIdentity())
    }

    @Test
    fun `presets keep mid-gray roughly neutral`() {
        // Filters may tint, but none should push a gray toward black or white.
        for (filter in FilterId.entries) {
            val (r, g, b) = channels(LookMatrix.preset(filter).apply(rgb(128, 128, 128)))
            for (channel in listOf(r, g, b)) assertTrue(channel in 96..176, "$filter turns gray into ($r, $g, $b)")
        }
    }

    @Test
    fun `intensity blends the preset in`() {
        val full = LookMatrix.forLook(Look(filter = FilterId.CLAY_COURT))
        assertTrue(full.approxEquals(LookMatrix.preset(FilterId.CLAY_COURT)))
        val half = LookMatrix.forLook(Look(filter = FilterId.CLAY_COURT, filterIntensity = 0.5f))
        assertTrue(half.approxEquals(ColorMatrix.IDENTITY.lerp(LookMatrix.preset(FilterId.CLAY_COURT), 0.5f)))
        val over = LookMatrix.forLook(Look(filter = FilterId.CLAY_COURT, filterIntensity = 3f))
        assertTrue(over.approxEquals(full))
    }

    @Test
    fun `mono grit is black and white`() {
        val (r, g, b) = channels(LookMatrix.preset(FilterId.MONO_GRIT).apply(rgb(51, 102, 204)))
        assertEquals(r, g)
        assertEquals(g, b)
    }

    @Test
    fun adjustments() {
        // Full brightness adds a fifth of the range.
        assertEquals(rgb(51, 51, 51), LookMatrix.adjustments(Adjustments(brightness = 1f)).apply(rgb(0, 0, 0)))
        assertEquals(rgb(0, 0, 0), LookMatrix.adjustments(Adjustments(brightness = -1f)).apply(rgb(32, 32, 32)))
        assertEquals(rgb(110, 100, 90), LookMatrix.adjustments(Adjustments(warmth = 1f)).apply(rgb(100, 100, 100)))
        val (r, g, b) = channels(LookMatrix.adjustments(Adjustments(saturation = -1f)).apply(rgb(200, 40, 90)))
        assertEquals(r, g)
        assertEquals(g, b)
        // Sliders are clamped to their range.
        assertEquals(
            LookMatrix.adjustments(Adjustments(contrast = 1f)),
            LookMatrix.adjustments(Adjustments(contrast = 4f)),
        )
        assertTrue(LookMatrix.adjustments(Adjustments()).isIdentity())
    }

    @Test
    fun `the filter comes before the adjustments`() {
        val look = Look(filter = FilterId.MONO_GRIT, adjustments = Adjustments(warmth = 1f))
        val (r, _, b) = channels(LookMatrix.forLook(look).apply(rgb(128, 128, 128)))
        // Warmth applied after the black-and-white filter still tints the gray.
        assertTrue(r > b, "red $r should be above blue $b")
    }
}
