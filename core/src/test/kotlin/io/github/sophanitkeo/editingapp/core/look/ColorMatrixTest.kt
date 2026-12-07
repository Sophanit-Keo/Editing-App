package io.github.sophanitkeo.editingapp.core.look

import io.github.sophanitkeo.editingapp.core.model.FilterId
import io.github.sophanitkeo.editingapp.core.model.Rgba
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** An opaque ARGB pixel. */
internal fun rgb(r: Int, g: Int, b: Int): Int = Rgba.rgb(r, g, b).argb

internal fun channels(argb: Int): Triple<Int, Int, Int> =
    Triple((argb shr 16) and 0xFF, (argb shr 8) and 0xFF, argb and 0xFF)

class ColorMatrixTest {

    @Test
    fun `identity leaves colors unchanged`() {
        for (color in listOf(rgb(0, 0, 0), rgb(255, 255, 255), 0x80336699.toInt(), 0x00FF00FF)) {
            assertEquals(color, ColorMatrix.IDENTITY.apply(color))
        }
        assertTrue(ColorMatrix.IDENTITY.isIdentity())
    }

    @Test
    fun `scale, offset, saturation and contrast`() {
        assertEquals(rgb(64, 128, 128), ColorMatrix.scale(0.5f, 1f, 1f).apply(rgb(128, 128, 128)))
        // Results are clamped to 0..255.
        assertEquals(rgb(10, 0, 0), ColorMatrix.offset(10f, 0f, -10f).apply(rgb(0, 0, 0)))
        // Pure red at zero saturation becomes its luma, 0.213 × 255.
        assertEquals(rgb(54, 54, 54), ColorMatrix.saturation(0f).apply(rgb(255, 0, 0)))
        assertTrue(ColorMatrix.saturation(1f).isIdentity())
        assertTrue(ColorMatrix.contrast(1f).isIdentity())
        // Contrast pivots on mid-gray: 128 stays, 64 drops to 0, 192 rises past 255.
        assertEquals(rgb(128, 0, 255), ColorMatrix.contrast(2f).apply(rgb(128, 64, 192)))
    }

    @Test
    fun `then applies this matrix first`() {
        val doubled = ColorMatrix.scale(2f, 2f, 2f)
        val plusTen = ColorMatrix.offset(10f, 10f, 10f)
        assertEquals(rgb(42, 42, 42), doubled.then(plusTen).apply(rgb(16, 16, 16)))
        assertEquals(rgb(52, 52, 52), plusTen.then(doubled).apply(rgb(16, 16, 16)))

        val golden = LookMatrix.preset(FilterId.GOLDEN_HOUR)
        assertTrue(golden.then(ColorMatrix.IDENTITY).approxEquals(golden))
        assertTrue(ColorMatrix.IDENTITY.then(golden).approxEquals(golden))
    }

    @Test
    fun `then matches applying the matrices one after another`() {
        val first = LookMatrix.preset(FilterId.DAWN_RUN)
        val second = LookMatrix.preset(FilterId.NIGHT_RIDE)
        val combined = first.then(second)
        for (color in listOf(rgb(30, 60, 90), rgb(120, 110, 100), rgb(200, 150, 40))) {
            val stepByStep = channels(second.apply(first.apply(color)))
            val together = channels(combined.apply(color))
            // Applying one step at a time rounds in between, so allow one level of difference.
            assertEquals(stepByStep.first.toFloat(), together.first.toFloat(), 1.01f)
            assertEquals(stepByStep.second.toFloat(), together.second.toFloat(), 1.01f)
            assertEquals(stepByStep.third.toFloat(), together.third.toFloat(), 1.01f)
        }
    }

    @Test
    fun `lerp blends between matrices`() {
        val black = ColorMatrix.scale(0f, 0f, 0f)
        assertTrue(ColorMatrix.IDENTITY.lerp(black, 0.5f).approxEquals(ColorMatrix.scale(0.5f, 0.5f, 0.5f)))
        assertEquals(ColorMatrix.IDENTITY, ColorMatrix.IDENTITY.lerp(black, 0f))
        assertEquals(black, ColorMatrix.IDENTITY.lerp(black, 1f))
    }

    @Test
    fun `alpha passes through`() {
        val gray = ColorMatrix.saturation(0f).then(ColorMatrix.contrast(1.5f))
        assertEquals(0x80, gray.apply(0x80FF8800.toInt()) ushr 24)
    }

    @Test
    fun `equality compares values and arrays are copies`() {
        assertEquals(ColorMatrix.contrast(1.2f), ColorMatrix.contrast(1.2f))
        assertEquals(ColorMatrix.contrast(1.2f).hashCode(), ColorMatrix.contrast(1.2f).hashCode())
        assertNotEquals(ColorMatrix.contrast(1.2f), ColorMatrix.contrast(1.3f))
        val values = ColorMatrix.IDENTITY.toFloatArray()
        values[0] = 5f
        assertEquals(1f, ColorMatrix.IDENTITY[0])
        assertFailsWith<IllegalArgumentException> { ColorMatrix.of(1f, 2f) }
    }

    @Test
    fun `media3 matrix is column major on normalized colors`() {
        assertContentEquals(
            floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f),
            ColorMatrix.IDENTITY.toMedia3RgbMatrix(),
        )
        val shifted = ColorMatrix.offset(255f, 0f, 51f).toMedia3RgbMatrix()
        assertEquals(1f, shifted[12], 1e-6f)
        assertEquals(0f, shifted[13], 1e-6f)
        assertEquals(0.2f, shifted[14], 1e-6f)
        // Green's contribution to red sits in row 0, column 1.
        assertEquals(0.715f, ColorMatrix.saturation(0f).toMedia3RgbMatrix()[4], 1e-6f)
    }

    @Test
    fun `media3 matrix gives the same colors as the Android matrix`() {
        for (filter in listOf(FilterId.VIVID, FilterId.MATTE, FilterId.NIGHT_RIDE)) {
            val matrix = LookMatrix.preset(filter)
            val media3 = matrix.toMedia3RgbMatrix()
            // Mid-tones, so no channel is clipped.
            val (r, g, b) = Triple(100, 150, 120)
            val expected = channels(matrix.apply(rgb(r, g, b)))
            fun row(i: Int): Float =
                (media3[i] * r / 255f + media3[4 + i] * g / 255f + media3[8 + i] * b / 255f + media3[12 + i]) * 255f
            assertEquals(expected.first.toFloat(), row(0), 0.51f, "$filter red")
            assertEquals(expected.second.toFloat(), row(1), 0.51f, "$filter green")
            assertEquals(expected.third.toFloat(), row(2), 0.51f, "$filter blue")
        }
    }
}
