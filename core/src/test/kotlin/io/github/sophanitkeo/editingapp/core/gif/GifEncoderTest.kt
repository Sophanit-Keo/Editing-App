package io.github.sophanitkeo.editingapp.core.gif

import java.io.ByteArrayOutputStream
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class GifEncoderTest {

    private fun gif(width: Int, height: Int, palette: GifPalette, frames: GifEncoder.() -> Unit): ByteArray {
        val out = ByteArrayOutputStream()
        GifEncoder(out, width, height, palette).apply {
            frames()
            finish()
        }
        return out.toByteArray()
    }

    private fun opaque(rgb: Int): Int = rgb or (0xFF shl 24)

    @Test
    fun `a still picture reads back exactly`() {
        val palette = GifPalette.ofColors(intArrayOf(0xFF0000, 0x00FF00, 0x0000FF), transparent = false)
        val indexes = ByteArray(20) { (it % 3).toByte() }
        val bytes = gif(5, 4, palette) { frame(indexes, 0, 0, 5, 4, 0, GifDisposal.KEEP, seeThrough = false) }

        assertEquals("GIF89a", String(bytes, 0, 6, Charsets.US_ASCII))
        assertEquals(0x3B, bytes.last().toInt())
        val read = readGif(bytes)
        assertEquals(5, read.width)
        assertEquals(4, read.height)
        assertContentEquals(IntArray(20) { opaque(palette.colors[it % 3]) }, read.shown.single())
        assertTrue(read.loopsForever)
    }

    @Test
    fun `compression holds up for noise, long runs and every code size`() {
        val random = Random(7)
        for (colors in listOf(2, 3, 16, 200, 256)) {
            val palette = GifPalette.ofColors(IntArray(colors) { it * 0x010101 * (255 / colors) + it }, transparent = false)
            // Noise fills the code table many times over; runs grow the codes to their longest.
            val noise = ByteArray(300 * 200) { random.nextInt(colors).toByte() }
            val runs = ByteArray(700 * 700) { (it / 60_000 % colors).toByte() }
            for ((width, indexes) in listOf(300 to noise, 700 to runs)) {
                val height = indexes.size / width
                val bytes = gif(width, height, palette) { frame(indexes, 0, 0, width, height, 0, GifDisposal.KEEP, seeThrough = false) }
                val expected = IntArray(indexes.size) { opaque(palette.colors[indexes[it].toInt() and 0xFF]) }
                assertContentEquals(expected, readGif(bytes).shown.single(), "$colors colors, $width wide")
            }
        }
    }

    @Test
    fun `frames keep their place, timing and see-through pixels`() {
        val palette = GifPalette.ofColors(intArrayOf(0x000000, 0xFFFFFF), transparent = true)
        val black = ByteArray(16) { 0 }
        // A white dot in the middle, the rest see-through, so the black shows around it.
        val dot = byteArrayOf(2, 2, 2, 1, 2, 2)
        val bytes = gif(4, 4, palette) {
            frame(black, 0, 0, 4, 4, 40, GifDisposal.KEEP, seeThrough = false)
            frame(dot, 1, 1, 3, 2, 300, GifDisposal.CLEAR, seeThrough = true)
        }
        val read = readGif(bytes)
        assertEquals(listOf(40, 300), read.delaysCs)
        assertEquals(StoredFrame(1, 1, 3, 2, 300, "restoreToBackgroundColor", seeThrough = true), read.stored[1])
        assertEquals("doNotDispose", read.stored[0].disposal)
        val second = read.shown[1]
        assertEquals(opaque(0xFFFFFF), second[2 * 4 + 1])
        assertEquals(16 - 1, second.count { it == opaque(0) })
    }

    @Test
    fun `frames must fit the picture`() {
        val palette = GifPalette.ofColors(intArrayOf(0, 0xFFFFFF), transparent = false)
        val encoder = GifEncoder(ByteArrayOutputStream(), 4, 4, palette)
        assertFailsWith<IllegalArgumentException> { encoder.frame(ByteArray(4), 3, 3, 2, 2, 0, GifDisposal.KEEP, false) }
        assertFailsWith<IllegalArgumentException> { encoder.frame(ByteArray(3), 0, 0, 2, 2, 0, GifDisposal.KEEP, false) }
        // No see-through index to use.
        assertFailsWith<IllegalArgumentException> { encoder.frame(ByteArray(4), 0, 0, 2, 2, 0, GifDisposal.KEEP, true) }
        assertFailsWith<IllegalArgumentException> { GifEncoder(ByteArrayOutputStream(), 0, 4, palette) }
    }
}
