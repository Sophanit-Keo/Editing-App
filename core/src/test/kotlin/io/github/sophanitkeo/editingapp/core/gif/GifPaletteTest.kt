package io.github.sophanitkeo.editingapp.core.gif

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GifPaletteTest {

    private fun argb(alpha: Int, rgb: Int): Int = (alpha shl 24) or rgb

    @Test
    fun `a picture with few colors keeps them exactly`() {
        val colors = intArrayOf(0xFFFFFF, 0xD7FF3A, 0x0E1116)
        val pixels = IntArray(30) { argb(0xFF, colors[it % 3]) }
        val palette = GifPalette.of(pixels, transparent = false)
        assertEquals(colors.sorted(), palette.colors.sorted())
        assertNull(palette.transparentIndex)
        assertEquals(4, palette.tableSize)
        assertEquals(2, palette.depth)
        val indexes = palette.indexesOf(pixels, 5, dither = true)
        assertContentEquals(pixels.map { it and 0xFFFFFF }.toIntArray(), indexes.map { palette.colors[it.toInt()] }.toIntArray())
    }

    @Test
    fun `pixels less than half opaque are see-through`() {
        val pixels = intArrayOf(argb(0x80, 0xFFFFFF), argb(0x7F, 0x000000), argb(0, 0xFF0000), argb(0xFF, 0x0000FF))
        val palette = GifPalette.of(pixels, transparent = true)
        // The see-through ones don't take a color.
        assertEquals(setOf(0xFFFFFF, 0x0000FF), palette.colors.toSet())
        assertEquals(2, palette.transparentIndex)
        val indexes = palette.indexesOf(pixels, 2, dither = false).map { it.toInt() }
        assertEquals(listOf(palette.colors.indexOf(0xFFFFFF), 2, 2, palette.colors.indexOf(0x0000FF)), indexes)
    }

    @Test
    fun `a photo's many colors fit, with every pixel near its own`() {
        // Every hue and shade over 256 by 256 pixels: far more colors than a GIF holds.
        val width = 256
        val pixels = IntArray(width * width) { i ->
            val x = i % width
            val y = i / width
            argb(0xFF, (x shl 16) or (y shl 8) or ((x + y) / 2))
        }
        val palette = GifPalette.of(pixels, transparent = true)
        assertEquals(255, palette.colors.size)
        assertEquals(255, palette.transparentIndex)
        assertEquals(256, palette.tableSize)
        val indexes = palette.indexesOf(pixels, width, dither = false)
        var worst = 0
        for (i in pixels.indices) {
            val color = palette.colors[indexes[i].toInt() and 0xFF]
            val pixel = pixels[i]
            for (shift in intArrayOf(0, 8, 16)) worst = maxOf(worst, abs(((color ushr shift) and 0xFF) - ((pixel ushr shift) and 0xFF)))
        }
        assertTrue(worst <= 40, "A pixel was $worst off")
    }

    @Test
    fun `a bright line gets its own color among a photo's`() {
        // A sky-like gradient over most of the picture, and a thin volt line.
        val width = 200
        val volt = 0xD7FF3A
        val pixels = IntArray(width * width) { i ->
            val y = i / width
            if (y == 100) argb(0xFF, volt) else argb(0xFF, (40 + y / 2) shl 16 or ((80 + y / 2) shl 8) or (160 + y / 3))
        }
        val palette = GifPalette.of(pixels, transparent = false)
        assertTrue(volt in palette.colors.toList())
    }

    @Test
    fun `dithering mixes a shade from the colors either side and leaves exact colors alone`() {
        val grays = IntArray(17) { minOf(255, it * 16) * 0x010101 }
        val palette = GifPalette.ofColors(grays, transparent = false)
        // A flat gray of 5, between 0 and 16, beside pure white.
        val width = 16
        val pixels = IntArray(width * 8) { if (it % width < 8) argb(0xFF, 0x050505) else argb(0xFF, 0xFFFFFF) }

        val plain = palette.indexesOf(pixels, width, dither = false)
        assertTrue((0 until 8 * 8).all { plain[(it / 8) * width + it % 8].toInt() == 0 })

        val dithered = palette.indexesOf(pixels, width, dither = true)
        val left = (0 until 64).map { dithered[(it / 8) * width + it % 8].toInt() and 0xFF }
        assertEquals(setOf(0, 1), left.toSet())
        val mean = left.sumOf { palette.colors[it] and 0xFF } / 64.0
        assertTrue(mean in 2.0..9.0, "The mix averaged $mean")
        // White is in the palette: it stays white everywhere.
        val right = (0 until 64).map { dithered[(it / 8) * width + 8 + it % 8].toInt() and 0xFF }
        assertEquals(setOf(16), right.toSet())
    }
}
