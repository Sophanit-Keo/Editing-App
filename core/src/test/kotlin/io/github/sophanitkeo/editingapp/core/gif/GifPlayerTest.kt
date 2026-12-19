package io.github.sophanitkeo.editingapp.core.gif

import java.io.ByteArrayOutputStream
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Reading GIFs back to play them: their timing, and each frame as a viewer shows it. */
class GifPlayerTest {

    private fun gif(width: Int, height: Int, palette: GifPalette, frames: GifEncoder.() -> Unit): ByteArray {
        val out = ByteArrayOutputStream()
        GifEncoder(out, width, height, palette).apply {
            frames()
            finish()
        }
        return out.toByteArray()
    }

    private fun opaque(rgb: Int): Int = rgb or (0xFF shl 24)

    /** Every frame, played in order. */
    private fun played(file: GifFile, player: GifPlayer = GifPlayer(file)): List<IntArray> =
        (0 until file.frameCount).map { player.frame(it).copyOf() }

    /** Where each frame's graphic control extension starts, walking the file as [GifEncoder] writes it. */
    private fun controlOffsets(bytes: ByteArray): List<Int> {
        val offsets = ArrayList<Int>()
        val packed = bytes[10].toInt() and 0xFF
        var position = 13 + if (packed and 0x80 != 0) 3 * (2 shl (packed and 0x07)) else 0
        while (position < bytes.size) {
            when (bytes[position].toInt() and 0xFF) {
                0x21 -> {
                    if (bytes[position + 1].toInt() and 0xFF == 0xF9) offsets += position
                    position += 2
                    position = skipBlocks(bytes, position)
                }
                0x2C -> {
                    val imagePacked = bytes[position + 9].toInt() and 0xFF
                    position += 10 + if (imagePacked and 0x80 != 0) 3 * (2 shl (imagePacked and 0x07)) else 0
                    position = skipBlocks(bytes, position + 1)
                }
                else -> return offsets
            }
        }
        return offsets
    }

    private fun skipBlocks(bytes: ByteArray, from: Int): Int {
        var position = from
        while (true) {
            val size = bytes[position++].toInt() and 0xFF
            if (size == 0) return position
            position += size
        }
    }

    @Test
    fun `size, frames and timing read back, and the frames loop`() {
        val palette = GifPalette.ofColors(intArrayOf(0xFF0000, 0x00FF00, 0x0000FF), transparent = false)
        val bytes = gif(3, 2, palette) {
            for ((i, delay) in listOf(10, 20, 5).withIndex()) {
                frame(ByteArray(6) { i.toByte() }, 0, 0, 3, 2, delay, GifDisposal.KEEP, seeThrough = false)
            }
        }

        val file = GifFile.read(bytes)

        assertEquals(3, file.width)
        assertEquals(2, file.height)
        assertEquals(3, file.frameCount)
        assertTrue(file.isAnimated)
        assertEquals(350_000L, file.durationUs)
        assertEquals(200_000L, file.delayUs(1))
        val frames = listOf(0L to 0, 99_999L to 0, 100_000L to 1, 299_999L to 1, 300_000L to 2, 349_999L to 2)
        for ((timeUs, frame) in frames) {
            assertEquals(frame, file.frameAt(timeUs), "at $timeUs")
            assertEquals(frame, file.frameAt(timeUs + 3 * 350_000L), "three loops later than $timeUs")
        }
        assertEquals(2, file.frameAt(-1), "just before the start is the end of the loop before")
        assertContentEquals(IntArray(6) { opaque(0x0000FF) }, GifPlayer(file).frame(2))
    }

    @Test
    fun `frames that ask for almost no time show for a tenth of a second, as in browsers`() {
        val palette = GifPalette.ofColors(intArrayOf(0x000000, 0xFFFFFF), transparent = false)
        val bytes = gif(1, 1, palette) {
            frame(byteArrayOf(0), 0, 0, 1, 1, 0, GifDisposal.KEEP, seeThrough = false)
            frame(byteArrayOf(1), 0, 0, 1, 1, 1, GifDisposal.KEEP, seeThrough = false)
            frame(byteArrayOf(0), 0, 0, 1, 1, 2, GifDisposal.KEEP, seeThrough = false)
        }

        val file = GifFile.read(bytes)

        assertEquals(listOf(100_000L, 100_000L, 20_000L), (0 until 3).map(file::delayUs))
    }

    @Test
    fun `a still GIF has one frame and doesn't move`() {
        val palette = GifPalette.ofColors(intArrayOf(0x123456), transparent = false)
        val file = GifFile.read(gif(2, 2, palette) { frame(ByteArray(4), 0, 0, 2, 2, 0, GifDisposal.KEEP, false) })

        assertEquals(1, file.frameCount)
        assertFalse(file.isAnimated)
        assertEquals(0, file.frameAt(123_456_789L))
    }

    @Test
    fun `pictures decode exactly, for noise, long runs and every code size`() {
        val random = Random(11)
        for (colors in listOf(2, 3, 16, 200, 256)) {
            val palette = GifPalette.ofColors(IntArray(colors) { it * 0x010101 * (255 / colors) + it }, transparent = false)
            // Noise fills the code table many times over; runs grow the codes to their longest.
            val noise = ByteArray(300 * 200) { random.nextInt(colors).toByte() }
            val runs = ByteArray(700 * 700) { (it / 60_000 % colors).toByte() }
            for ((width, indexes) in listOf(300 to noise, 700 to runs)) {
                val height = indexes.size / width
                val bytes = gif(width, height, palette) { frame(indexes, 0, 0, width, height, 0, GifDisposal.KEEP, false) }
                val expected = IntArray(indexes.size) { opaque(palette.colors[indexes[it].toInt() and 0xFF]) }

                assertContentEquals(expected, GifPlayer(GifFile.read(bytes)).frame(0), "$colors colors, $width wide")
            }
        }
    }

    @Test
    fun `frames draw over what the ones before left, as a viewer shows them`() {
        val width = 24
        val height = 16
        val random = Random(3)
        // A moving square over a still picture, and alone on a see-through background.
        fun picture(step: Int, background: Boolean) = IntArray(width * height) { i ->
            val x = i % width
            val y = i / width
            when {
                x in step..step + 5 && y in step / 2..step / 2 + 5 -> opaque(0xFF2000 + step)
                background -> opaque(if ((x + y) % 4 == 0) 0x1060A0 else 0x30C040)
                else -> 0
            }
        }
        for (seeThrough in listOf(false, true)) {
            val frames = (0 until 12).map { picture(it, background = !seeThrough) }
            val palette = GifPalette.of(frames.reduce(IntArray::plus), transparent = true)
            val out = ByteArrayOutputStream()
            AnimatedGif(out, width, height, palette, seeThrough = seeThrough, dither = false).apply {
                frames.forEach { frame(it, delayCs = 1 + random.nextInt(9)) }
                finish()
            }
            val bytes = out.toByteArray()

            val viewer = readGif(bytes)
            val file = GifFile.read(bytes)

            assertEquals(viewer.shown.size, file.frameCount, "see-through $seeThrough")
            viewer.shown.zip(played(file)).forEachIndexed { i, (expected, actual) ->
                assertContentEquals(expected, actual, "frame $i, see-through $seeThrough")
            }
        }
    }

    @Test
    fun `a frame that gives back what was under it leaves the picture as before it`() {
        val palette = GifPalette.ofColors(intArrayOf(0xFF0000, 0x0000FF, 0x00FF00), transparent = false)
        val bytes = gif(4, 4, palette) {
            frame(ByteArray(16), 0, 0, 4, 4, 10, GifDisposal.KEEP, false)
            // Blue in the middle, to be taken back...
            frame(ByteArray(4) { 1 }, 1, 1, 2, 2, 10, GifDisposal.KEEP, false)
            // ...before green goes in the top-left corner.
            frame(byteArrayOf(2), 0, 0, 1, 1, 10, GifDisposal.KEEP, false)
        }
        val second = controlOffsets(bytes)[1]
        bytes[second + 3] = ((bytes[second + 3].toInt() and 0x01) or (GifFile.DISPOSE_PREVIOUS shl 2)).toByte()

        val shown = played(GifFile.read(bytes))

        val red = opaque(0xFF0000)
        assertEquals(opaque(0x0000FF), shown[1][5], "blue shows while it's up")
        assertContentEquals(IntArray(16) { if (it == 0) opaque(0x00FF00) else red }, shown[2])
    }

    @Test
    fun `cleared frames leave see-through pixels`() {
        val palette = GifPalette.ofColors(intArrayOf(0xFF0000, 0x0000FF), transparent = true)
        val bytes = gif(2, 1, palette) {
            frame(byteArrayOf(0, 0), 0, 0, 2, 1, 10, GifDisposal.CLEAR, false)
            frame(byteArrayOf(1), 1, 0, 1, 1, 10, GifDisposal.KEEP, false)
        }

        val shown = played(GifFile.read(bytes))

        assertContentEquals(intArrayOf(0, opaque(0x0000FF)), shown[1])
    }

    @Test
    fun `interlaced pictures fill their rows in four passes`() {
        for (height in 1..20) {
            val rows = (0 until height).map { GifPlayer.rowOf(it, height, interlaced = true) }
            assertEquals((0 until height).toSet(), rows.toSet(), "every row once, $height rows")
            val expected = (0 until height step 8) + (4 until height step 8) + (2 until height step 4) + (1 until height step 2)
            assertEquals(expected, rows, "$height rows")
        }
        assertEquals(5, GifPlayer.rowOf(5, 9, interlaced = false))

        // A picture stored interlaced reads back as it looks.
        val width = 5
        val height = 13
        val palette = GifPalette.ofColors(IntArray(height) { it * 0x111111 }, transparent = false)
        val upright = ByteArray(width * height) { (it / width).toByte() }
        val stored = ByteArray(width * height)
        for (row in 0 until height) {
            upright.copyInto(stored, row * width, GifPlayer.rowOf(row, height, true) * width, (GifPlayer.rowOf(row, height, true) + 1) * width)
        }
        val bytes = gif(width, height, palette) { frame(stored, 0, 0, width, height, 0, GifDisposal.KEEP, false) }
        val descriptorFlags = controlOffsets(bytes)[0] + 8 + 9
        bytes[descriptorFlags] = (bytes[descriptorFlags].toInt() or 0x40).toByte()

        val expected = IntArray(width * height) { opaque(palette.colors[it / width]) }
        assertContentEquals(expected, GifPlayer(GifFile.read(bytes)).frame(0))
        assertContentEquals(expected, readGif(bytes).shown.single(), "as Java's own decoder sees it")
    }

    @Test
    fun `a frame's own colors take the place of the file's`() {
        val out = ByteArrayOutputStream()
        fun short(value: Int) {
            out.write(value and 0xFF)
            out.write(value ushr 8)
        }
        fun colors(vararg rgb: Int) = rgb.forEach {
            out.write(it ushr 16)
            out.write((it ushr 8) and 0xFF)
            out.write(it and 0xFF)
        }
        out.write("GIF89a".toByteArray(Charsets.US_ASCII))
        short(2)
        short(1)
        out.write(0x80)
        out.write(0)
        out.write(0)
        colors(0xFF0000, 0x00FF00)
        // The first picture in the file's colors...
        out.write(0x2C)
        short(0)
        short(0)
        short(2)
        short(1)
        out.write(0)
        GifLzw().encode(byteArrayOf(0, 1), 1, out)
        // ...the second in its own, after a pause.
        out.write(byteArrayOf(0x21, 0xF9.toByte(), 4, 0, 30, 0, 0, 0))
        out.write(0x2C)
        short(0)
        short(0)
        short(2)
        short(1)
        out.write(0x80)
        colors(0x0000FF, 0xFFFFFF)
        GifLzw().encode(byteArrayOf(1, 0), 1, out)
        out.write(0x3B)
        val bytes = out.toByteArray()

        val file = GifFile.read(bytes)
        val shown = played(file)

        assertContentEquals(intArrayOf(opaque(0xFF0000), opaque(0x00FF00)), shown[0])
        assertContentEquals(intArrayOf(opaque(0xFFFFFF), opaque(0x0000FF)), shown[1])
        assertEquals(100_000L, file.delayUs(0), "a picture without timing shows for a tenth of a second")
        assertEquals(300_000L, file.delayUs(1))
    }

    @Test
    fun `jumping to any frame draws what playing to it does`() {
        val width = 16
        val height = 12
        val random = Random(5)
        val palette = GifPalette.ofColors(IntArray(30) { it * 0x080402 }, transparent = true)
        val bytes = gif(width, height, palette) {
            repeat(40) { i ->
                val w = 1 + random.nextInt(width)
                val h = 1 + random.nextInt(height)
                val indexes = ByteArray(w * h) { random.nextInt(31).toByte() }
                val disposal = if (i % 3 == 0) GifDisposal.CLEAR else GifDisposal.KEEP
                frame(indexes, random.nextInt(width - w + 1), random.nextInt(height - h + 1), w, h, 4, disposal, seeThrough = true)
            }
        }
        // Every third frame gives back what was under it, which jumps must take into account too.
        controlOffsets(bytes).forEachIndexed { i, offset ->
            if (i % 3 == 1) bytes[offset + 3] = ((bytes[offset + 3].toInt() and 0x01) or (GifFile.DISPOSE_PREVIOUS shl 2)).toByte()
        }
        val file = GifFile.read(bytes)
        val inOrder = played(file)

        // Room for three snapshots, so there are some to jump from.
        val player = GifPlayer(file, snapshotBytes = 3L * 4 * width * height)
        played(file, player)
        for (index in listOf(39, 0, 17, 16, 33, 2, 2, 38, 9, 25, 24, 0, 39)) {
            assertContentEquals(inOrder[index], player.frame(index), "frame $index")
        }
    }

    @Test
    fun `a file cut short keeps the frames that began before the cut`() {
        val palette = GifPalette.ofColors(intArrayOf(0xFF0000, 0x0000FF), transparent = false)
        val random = Random(1)
        val bytes = gif(40, 40, palette) {
            frame(ByteArray(1600), 0, 0, 40, 40, 10, GifDisposal.KEEP, false)
            frame(ByteArray(1600) { random.nextInt(2).toByte() }, 0, 0, 40, 40, 10, GifDisposal.KEEP, false)
        }
        val second = controlOffsets(bytes)[1]

        val beforeSecond = GifFile.read(bytes.copyOf(second))
        assertEquals(1, beforeSecond.frameCount)

        val inSecond = GifFile.read(bytes.copyOf(second + 40))
        assertEquals(2, inSecond.frameCount)
        // What the second picture's data doesn't reach stays as the first left it.
        assertEquals(opaque(0xFF0000), GifPlayer(inSecond).frame(1).last())
    }

    @Test
    fun `files that aren't GIFs it can play are refused`() {
        assertFalse(GifFile.isGif("PNG...".toByteArray()))
        assertFailsWith<GifFormatException> { GifFile.read("\u0089PNG\r\n\u001a\n0000000".toByteArray()) }
        val palette = GifPalette.ofColors(intArrayOf(0xFF0000), transparent = false)
        val still = gif(2, 2, palette) { frame(ByteArray(4), 0, 0, 2, 2, 0, GifDisposal.KEEP, false) }
        assertTrue(GifFile.isGif(still))
        // A header with no pictures after it.
        assertFailsWith<GifFormatException> { GifFile.read(still.copyOf(13 + 6 + 19)) }
        // 4096×2048: more pixels than it plays.
        val huge = still.copyOf().apply {
            this[6] = 0
            this[7] = 0x10
            this[8] = 0
            this[9] = 0x08
        }
        assertFailsWith<GifFormatException> { GifFile.read(huge) }
    }
}
