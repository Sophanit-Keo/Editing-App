package io.github.sophanitkeo.editingapp.core.gif

import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AnimatedGifTest {
    private val width = 40
    private val height = 30

    /** A gray gradient with a white 3×3 dot at ([x], [y]), or on nothing when [seeThrough]. */
    private fun picture(x: Int, y: Int, seeThrough: Boolean = false): IntArray = IntArray(width * height) { i ->
        val px = i % width
        val py = i / width
        when {
            px in x until x + 3 && py in y until y + 3 -> 0xFFFFFFFF.toInt()
            seeThrough -> 0
            else -> (0xFF shl 24) or ((60 + px * 2) * 0x010101)
        }
    }

    private fun write(seeThrough: Boolean, dither: Boolean, frames: List<Pair<IntArray, Int>>): Pair<GifPalette, ByteArray> {
        val palette = GifPalette.of(frames.last().first, transparent = true)
        val out = ByteArrayOutputStream()
        AnimatedGif(out, width, height, palette, seeThrough, dither).apply {
            frames.forEach { (pixels, delay) -> frame(pixels, delay) }
            finish()
        }
        return palette to out.toByteArray()
    }

    private fun shownAs(palette: GifPalette, pixels: IntArray, dither: Boolean): IntArray =
        palette.indexesOf(pixels, width, dither).map { index ->
            val i = index.toInt() and 0xFF
            if (i == palette.transparentIndex) 0 else palette.colors[i] or (0xFF shl 24)
        }.toIntArray()

    @Test
    fun `over a picture, each frame after the first holds only what changed`() {
        val pictures = listOf(picture(2, 2), picture(10, 4), picture(18, 6))
        val (palette, bytes) = write(seeThrough = false, dither = true, pictures.map { it to 5 })
        val read = readGif(bytes)

        assertEquals(3, read.shown.size)
        pictures.forEachIndexed { i, pixels ->
            assertContentEquals(shownAs(palette, pixels, dither = true), read.shown[i], "Frame $i")
        }
        assertEquals(StoredFrame(0, 0, width, height, 5, "doNotDispose", seeThrough = false), read.stored[0])
        // The dot moved 8 across and 2 down: only that box is stored again.
        assertEquals(StoredFrame(2, 2, 11, 5, 5, "doNotDispose", seeThrough = true), read.stored[1])
        assertEquals(StoredFrame(10, 4, 11, 5, 5, "doNotDispose", seeThrough = true), read.stored[2])
        assertTrue(read.loopsForever)
    }

    @Test
    fun `frames that look the same keep the one before up longer`() {
        val a = picture(2, 2)
        val b = picture(20, 20)
        val (_, bytes) = write(seeThrough = false, dither = false, listOf(a to 40, a to 5, b to 5, b to 5, b to 300))
        val read = readGif(bytes)
        assertEquals(listOf(45, 310), read.delaysCs)
    }

    @Test
    fun `on a see-through background each frame is drawn on its own`() {
        val pictures = listOf(picture(2, 2, seeThrough = true), picture(10, 4, seeThrough = true), IntArray(width * height))
        val (palette, bytes) = write(seeThrough = true, dither = false, pictures.map { it to 5 })
        val read = readGif(bytes)

        assertEquals(3, read.shown.size)
        // The dot is drawn where it is, and gone from where it was.
        assertContentEquals(shownAs(palette, pictures[0], dither = false), read.shown[0])
        assertContentEquals(shownAs(palette, pictures[1], dither = false), read.shown[1])
        assertEquals(9, read.shown[1].count { it != 0 })
        assertTrue(read.shown[2].all { it == 0 })
        // Each stores just its drawing, and is cleared before the next.
        assertEquals(StoredFrame(2, 2, 3, 3, 5, "restoreToBackgroundColor", seeThrough = true), read.stored[0])
        assertEquals(StoredFrame(10, 4, 3, 3, 5, "restoreToBackgroundColor", seeThrough = true), read.stored[1])
    }
}
