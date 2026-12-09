package io.github.sophanitkeo.editingapp.core.gif

import java.io.OutputStream

/** What a viewer does with a GIF frame's rectangle once the next frame is due. */
enum class GifDisposal(internal val code: Int) {
    /** Leaves it as it is: the next frame is drawn over it. */
    KEEP(1),

    /** Clears it, see-through, before the next frame is drawn. */
    CLEAR(2),
}

/**
 * Writes a GIF89a file: a header with one color table for every frame, then the frames, each a rectangle of color
 * indexes, then a trailer. Animations loop forever.
 *
 * Not thread-safe; [finish] once, after the last frame. The stream is left open.
 */
class GifEncoder(
    private val out: OutputStream,
    private val width: Int,
    private val height: Int,
    private val palette: GifPalette,
) {
    private var started = false
    private var finished = false
    private val lzw = GifLzw()

    init {
        require(width in 1..MAX_SIZE && height in 1..MAX_SIZE) { "A GIF can't be ${width}x$height" }
    }

    /**
     * Adds a frame: [indexes], [frameWidth] by [frameHeight] row by row, drawn at ([left], [top]) and shown for
     * [delayCs] hundredths of a second. With [seeThrough], the palette's see-through index lets the frame before
     * show through.
     */
    fun frame(
        indexes: ByteArray,
        left: Int,
        top: Int,
        frameWidth: Int,
        frameHeight: Int,
        delayCs: Int,
        disposal: GifDisposal,
        seeThrough: Boolean,
    ) {
        check(!finished) { "The GIF is finished" }
        require(frameWidth > 0 && frameHeight > 0 && left >= 0 && top >= 0) { "No frame at $left, $top" }
        require(left + frameWidth <= width && top + frameHeight <= height) { "The frame doesn't fit in the picture" }
        require(indexes.size == frameWidth * frameHeight) { "Expected ${frameWidth * frameHeight} indexes" }
        val transparent = palette.transparentIndex
        require(!seeThrough || transparent != null) { "The palette has no see-through index" }
        if (!started) writeHeader()

        // Graphic control extension: how long the frame stays up, what happens to it after, and what's see-through.
        out.write(0x21)
        out.write(0xF9)
        out.write(4)
        out.write((disposal.code shl 2) or if (seeThrough) 1 else 0)
        writeShort(delayCs.coerceIn(0, MAX_DELAY_CS))
        out.write(if (seeThrough) transparent ?: 0 else 0)
        out.write(0)

        // Image descriptor, without a color table of its own.
        out.write(0x2C)
        writeShort(left)
        writeShort(top)
        writeShort(frameWidth)
        writeShort(frameHeight)
        out.write(0)

        lzw.encode(indexes, palette.depth, out)
    }

    /** Ends the file. */
    fun finish() {
        if (finished) return
        if (!started) writeHeader()
        out.write(0x3B)
        out.flush()
        finished = true
    }

    private fun writeHeader() {
        started = true
        out.write("GIF89a".toByteArray(Charsets.US_ASCII))
        // Logical screen descriptor: the size, then a global color table of 2^depth colors, 8 bits a channel.
        writeShort(width)
        writeShort(height)
        out.write(0x80 or 0x70 or (palette.depth - 1))
        out.write(palette.transparentIndex ?: 0)
        out.write(0)
        val table = palette.tableSize
        for (i in 0 until table) {
            val rgb = if (i < palette.colors.size) palette.colors[i] else 0
            out.write((rgb ushr 16) and 0xFF)
            out.write((rgb ushr 8) and 0xFF)
            out.write(rgb and 0xFF)
        }
        // The Netscape extension: loop forever.
        out.write(0x21)
        out.write(0xFF)
        out.write(11)
        out.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
        out.write(3)
        out.write(1)
        writeShort(0)
        out.write(0)
    }

    private fun writeShort(value: Int) {
        out.write(value and 0xFF)
        out.write((value ushr 8) and 0xFF)
    }

    companion object {
        /** GIF sizes are 16-bit. */
        const val MAX_SIZE: Int = 0xFFFF

        /** The longest a frame can stay up, in hundredths of a second. */
        const val MAX_DELAY_CS: Int = 0xFFFF
    }
}

/**
 * GIF's LZW compression: variable-length codes from [depth] + 1 bits up to 12, packed into blocks of at most 255
 * bytes. The classic encoder's hashing (Thomas, Woods, Weiner) keeps the code table small and quick to reset.
 */
internal class GifLzw {
    private val hashes = IntArray(HASH_SIZE)
    private val codes = IntArray(HASH_SIZE)
    private val block = ByteArray(255)
    private var blockSize = 0

    private lateinit var out: OutputStream
    private var initBits = 0
    private var bits = 0
    private var maxCode = 0
    private var nextCode = 0
    private var clearCode = 0
    private var endCode = 0
    private var clearing = false
    private var accumulator = 0
    private var accumulated = 0

    fun encode(pixels: ByteArray, depth: Int, out: OutputStream) {
        this.out = out
        val minCodeSize = maxOf(2, depth)
        out.write(minCodeSize)

        initBits = minCodeSize + 1
        bits = initBits
        maxCode = maxCodeOf(bits)
        clearCode = 1 shl minCodeSize
        endCode = clearCode + 1
        nextCode = clearCode + 2
        clearing = false
        accumulator = 0
        accumulated = 0
        blockSize = 0
        hashes.fill(-1)

        output(clearCode)
        var prefix = pixels[0].toInt() and 0xFF
        var index = 1
        pixels@ while (index < pixels.size) {
            val c = pixels[index++].toInt() and 0xFF
            val key = (c shl MAX_BITS) + prefix
            var slot = (c shl HASH_SHIFT) xor prefix
            if (hashes[slot] == key) {
                prefix = codes[slot]
                continue
            }
            if (hashes[slot] >= 0) {
                // Taken by another string: probe on (after G. Knott).
                val step = if (slot == 0) 1 else HASH_SIZE - slot
                do {
                    slot -= step
                    if (slot < 0) slot += HASH_SIZE
                    if (hashes[slot] == key) {
                        prefix = codes[slot]
                        continue@pixels
                    }
                } while (hashes[slot] >= 0)
            }
            output(prefix)
            prefix = c
            if (nextCode < MAX_CODES) {
                codes[slot] = nextCode++
                hashes[slot] = key
            } else {
                // The table is full: start a new one.
                hashes.fill(-1)
                nextCode = clearCode + 2
                clearing = true
                output(clearCode)
            }
        }
        output(prefix)
        output(endCode)
        out.write(0)
    }

    private fun output(code: Int) {
        accumulator = accumulator and ((1 shl accumulated) - 1)
        accumulator = if (accumulated > 0) accumulator or (code shl accumulated) else code
        accumulated += bits
        while (accumulated >= 8) {
            byte(accumulator and 0xFF)
            accumulator = accumulator ushr 8
            accumulated -= 8
        }
        // The next code won't fit in this many bits: use one more, or start over after a clear.
        if (nextCode > maxCode || clearing) {
            if (clearing) {
                bits = initBits
                maxCode = maxCodeOf(bits)
                clearing = false
            } else {
                bits++
                maxCode = if (bits == MAX_BITS) MAX_CODES else maxCodeOf(bits)
            }
        }
        if (code == endCode) {
            while (accumulated > 0) {
                byte(accumulator and 0xFF)
                accumulator = accumulator ushr 8
                accumulated -= 8
            }
            flush()
        }
    }

    private fun byte(value: Int) {
        block[blockSize++] = value.toByte()
        if (blockSize == 255) flush()
    }

    private fun flush() {
        if (blockSize == 0) return
        out.write(blockSize)
        out.write(block, 0, blockSize)
        blockSize = 0
    }

    private fun maxCodeOf(bits: Int): Int = (1 shl bits) - 1

    private companion object {
        const val MAX_BITS = 12
        const val MAX_CODES = 1 shl MAX_BITS

        /** A prime a fifth bigger than the table, so probing stays short. */
        const val HASH_SIZE = 5003

        /** Spreads (character, prefix) pairs over the hash table. */
        const val HASH_SHIFT = 4
    }
}
