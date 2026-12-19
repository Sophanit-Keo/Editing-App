package io.github.sophanitkeo.editingapp.core.gif

/**
 * Draws a [GifFile]'s frames as they look on screen: each over what the ones before left, as their disposal says.
 * Frames come quickly one after another, and from the start again; any other frame is drawn from the nearest
 * snapshot before it, which it keeps every few frames within [snapshotBytes].
 *
 * Not thread-safe.
 */
class GifPlayer(private val file: GifFile, snapshotBytes: Long = SNAPSHOT_BYTES) {
    private val width = file.width
    private val height = file.height

    /** What's on screen: the last frame drawn, before its disposal. */
    private val canvas = IntArray(width * height)

    /** The frame [canvas] shows, or -1 when it's ready for the frame after [drawn] with nothing to dispose of. */
    private var drawn = -1

    /** Whether [drawn]'s disposal has been done already: [canvas] is ready for the next frame as it is. */
    private var disposed = true

    /** What was under the last frame drawn, for a frame that gives it back when it's done. */
    private var under = IntArray(0)

    private val indexes = ByteArray(maxFrameArea())
    private val lzw = GifLzwDecoder()

    /** Snapshots of [canvas], ready for drawing the frame they're keyed by. */
    private val snapshots = HashMap<Int, IntArray>()
    private val snapshotEvery: Int = run {
        val frameBytes = 4L * width * height
        val most = (snapshotBytes / frameBytes).coerceAtLeast(0)
        if (most == 0L) Int.MAX_VALUE else maxOf(MIN_SNAPSHOT_GAP, ((file.frameCount + most - 1) / most).toInt())
    }

    /**
     * Frame [index] as it shows: ARGB pixels, [GifFile.width] a row, see-through where nothing is drawn. The array
     * is the player's own, and changes with the next frame drawn.
     */
    fun frame(index: Int): IntArray {
        require(index in 0 until file.frameCount) { "No frame $index of ${file.frameCount}" }
        if (index == drawn) return canvas
        if (index < drawn) restart(index)
        if (index - drawn > snapshotEvery) restartFrom(index)
        while (drawn < index) drawNext()
        return canvas
    }

    /** Starts again from the nearest snapshot before [index], or the beginning. */
    private fun restart(index: Int) {
        canvas.fill(0)
        drawn = -1
        disposed = true
        restartFrom(index)
    }

    /** Jumps to the nearest snapshot at or before [index] that's ahead of what's drawn. */
    private fun restartFrom(index: Int) {
        var key = index
        while (key > drawn + 1) {
            val snapshot = snapshots[key]
            if (snapshot != null) {
                snapshot.copyInto(canvas)
                drawn = key - 1
                disposed = true
                return
            }
            key--
        }
    }

    private fun drawNext() {
        if (drawn >= 0 && !disposed) dispose(file.frame(drawn))
        val next = drawn + 1
        if (next > 0 && next % snapshotEvery == 0 && next !in snapshots) snapshots[next] = canvas.copyOf()
        val frame = file.frame(next)
        if (frame.disposal == GifFile.DISPOSE_PREVIOUS) keepUnder(frame)
        draw(frame)
        drawn = next
        disposed = false
    }

    private fun dispose(frame: GifFile.Frame) {
        when (frame.disposal) {
            GifFile.DISPOSE_CLEAR -> forEachRow(frame) { start, end -> canvas.fill(0, start, end) }
            GifFile.DISPOSE_PREVIOUS -> {
                var offset = 0
                forEachRow(frame) { start, end ->
                    under.copyInto(canvas, start, offset, offset + end - start)
                    offset += end - start
                }
            }
        }
        disposed = true
    }

    private fun keepUnder(frame: GifFile.Frame) {
        val area = frame.width * frame.height
        if (under.size < area) under = IntArray(area)
        var offset = 0
        forEachRow(frame) { start, end ->
            canvas.copyInto(under, offset, start, end)
            offset += end - start
        }
    }

    /** Calls [action] with each of [frame]'s rows on the canvas, as a range of [canvas], cut to the picture. */
    private inline fun forEachRow(frame: GifFile.Frame, action: (start: Int, end: Int) -> Unit) {
        val left = frame.left.coerceIn(0, width)
        val right = (frame.left + frame.width).coerceIn(0, width)
        if (left >= right) return
        for (y in frame.top.coerceIn(0, height) until (frame.top + frame.height).coerceIn(0, height)) {
            action(y * width + left, y * width + right)
        }
    }

    private fun draw(frame: GifFile.Frame) {
        val decoded = lzw.decode(file.data(), frame.dataOffset, indexes, frame.width * frame.height)
        val colors = file.colorsOf(frame)
        val transparent = frame.transparentIndex
        for (row in 0 until frame.height) {
            val y = frame.top + rowOf(row, frame.height, frame.interlaced)
            if (y !in 0 until height) continue
            val from = row * frame.width
            for (x in 0 until frame.width) {
                val i = from + x
                // A picture whose data ends early leaves the rest as it was.
                if (i >= decoded) return
                val canvasX = frame.left + x
                if (canvasX !in 0 until width) continue
                val index = indexes[i].toInt() and 0xFF
                if (index == transparent || index >= colors.size) continue
                canvas[y * width + canvasX] = colors[index]
            }
        }
    }

    private fun maxFrameArea(): Int {
        var most = 0
        for (i in 0 until file.frameCount) {
            val frame = file.frame(i)
            most = maxOf(most, frame.width * frame.height)
        }
        return most
    }

    companion object {
        /** Snapshots take up to this much memory: 8 MB. */
        const val SNAPSHOT_BYTES: Long = 8L * 1024 * 1024

        /** Snapshots no closer than this many frames apart. */
        const val MIN_SNAPSHOT_GAP: Int = 8

        /**
         * The row of the picture that the [row]th row of a [height]-row frame's data fills: in order, or for an
         * interlaced one, every 8th from 0, every 8th from 4, every 4th from 2, then every 2nd from 1.
         */
        internal fun rowOf(row: Int, height: Int, interlaced: Boolean): Int {
            if (!interlaced) return row
            val pass1 = (height + 7) / 8
            if (row < pass1) return row * 8
            val pass2 = (height + 3) / 8
            if (row < pass1 + pass2) return (row - pass1) * 8 + 4
            val pass3 = (height + 1) / 4
            if (row < pass1 + pass2 + pass3) return (row - pass1 - pass2) * 4 + 2
            return (row - pass1 - pass2 - pass3) * 2 + 1
        }
    }
}

/**
 * GIF's LZW decompression: codes from the minimum code size + 1 bits up to 12, read from data sub-blocks, into
 * color indexes. Bad or short data ends the picture early rather than failing.
 */
internal class GifLzwDecoder {
    private val prefix = ShortArray(MAX_CODES)
    private val suffix = ByteArray(MAX_CODES)
    private val stack = ByteArray(MAX_CODES + 1)

    /**
     * Decodes the picture whose data starts at [offset] in [data], with its minimum code size, into [out]: at most
     * [count] indexes. Returns how many it decoded.
     */
    fun decode(data: ByteArray, offset: Int, out: ByteArray, count: Int): Int {
        if (offset >= data.size) return 0
        val minCodeSize = data[offset].toInt() and 0xFF
        if (minCodeSize !in 1..MAX_BITS - 1) return 0
        val clear = 1 shl minCodeSize
        val end = clear + 1
        for (code in 0 until clear) {
            prefix[code] = 0
            suffix[code] = code.toByte()
        }
        var codeSize = minCodeSize + 1
        var codeMask = (1 shl codeSize) - 1
        var available = clear + 2
        var oldCode = -1
        var first = 0
        var position = offset + 1
        var blockLeft = 0
        var bits = 0
        var datum = 0
        var written = 0
        while (written < count) {
            // Enough bits for a code, from the sub-blocks.
            while (bits < codeSize) {
                if (blockLeft == 0) {
                    if (position >= data.size) return written
                    blockLeft = data[position++].toInt() and 0xFF
                    if (blockLeft == 0) return written
                }
                if (position >= data.size) return written
                datum = datum or ((data[position++].toInt() and 0xFF) shl bits)
                bits += 8
                blockLeft--
            }
            var code = datum and codeMask
            datum = datum ushr codeSize
            bits -= codeSize
            if (code == clear) {
                codeSize = minCodeSize + 1
                codeMask = (1 shl codeSize) - 1
                available = clear + 2
                oldCode = -1
                continue
            }
            if (code == end) return written
            if (oldCode == -1) {
                if (code >= clear) return written
                out[written++] = suffix[code]
                oldCode = code
                first = code
                continue
            }
            if (code > available) return written
            val inCode = code
            var top = 0
            if (code == available) {
                // The string before, and its own first index again.
                stack[top++] = first.toByte()
                code = oldCode
            }
            while (code >= clear) {
                if (top >= MAX_CODES) return written
                stack[top++] = suffix[code]
                code = prefix[code].toInt()
            }
            first = suffix[code].toInt() and 0xFF
            stack[top++] = first.toByte()
            if (available < MAX_CODES) {
                prefix[available] = oldCode.toShort()
                suffix[available] = first.toByte()
                available++
                if (available and codeMask == 0 && available < MAX_CODES) {
                    codeSize++
                    codeMask = (1 shl codeSize) - 1
                }
            }
            oldCode = inCode
            while (top > 0 && written < count) out[written++] = stack[--top]
        }
        return written
    }

    private companion object {
        const val MAX_BITS = 12
        const val MAX_CODES = 1 shl MAX_BITS
    }
}
