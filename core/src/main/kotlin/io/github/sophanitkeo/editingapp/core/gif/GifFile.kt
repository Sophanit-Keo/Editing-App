package io.github.sophanitkeo.editingapp.core.gif

import java.io.IOException

/** A file that isn't a GIF this app can play: not a GIF at all, broken before its first picture, or too large. */
class GifFormatException(message: String) : IOException(message)

/**
 * A GIF read for playing: its size, its frames, and how long each shows. Reading it only walks the file's blocks;
 * [GifPlayer] decodes the pictures when they're drawn. It plays over and over, as GIFs do in a video.
 *
 * Immutable, so one serves any number of players, on any threads.
 */
class GifFile private constructor(
    private val bytes: ByteArray,
    /** The picture's size, in pixels. */
    val width: Int,
    val height: Int,
    private val globalColors: IntArray?,
    private val frames: List<Frame>,
) {
    /** Where each frame starts in a play-through, in microseconds, and where the last ends. */
    private val startsUs: LongArray = LongArray(frames.size + 1).also { starts ->
        frames.forEachIndexed { i, frame -> starts[i + 1] = starts[i] + frame.delayUs }
    }

    val frameCount: Int get() = frames.size

    /** How many bytes the file takes: it's all kept, to decode frames from. */
    val sizeBytes: Int get() = bytes.size

    /** Whether it moves: it has more than one frame. */
    val isAnimated: Boolean get() = frames.size > 1

    /** How long one play-through lasts, in microseconds. */
    val durationUs: Long get() = startsUs[frames.size]

    /** How long frame [index] shows, in microseconds. */
    fun delayUs(index: Int): Long = frames[index].delayUs

    /** The frame showing [timeUs] into the GIF, which plays over and over: before 0, it's the loop before. */
    fun frameAt(timeUs: Long): Int {
        val inLoop = Math.floorMod(timeUs, durationUs)
        // The last frame that starts at or before the moment.
        var low = 0
        var high = frames.size - 1
        while (low < high) {
            val middle = (low + high + 1) ushr 1
            if (startsUs[middle] <= inLoop) low = middle else high = middle - 1
        }
        return low
    }

    internal fun frame(index: Int): Frame = frames[index]

    /** [frame]'s colors: its own table if it has one, or the file's. */
    internal fun colorsOf(frame: Frame): IntArray = frame.colors ?: globalColors ?: NO_COLORS

    internal fun data(): ByteArray = bytes

    /**
     * One picture of the GIF: a [width]×[height] rectangle at ([left], [top]) whose LZW data starts at [dataOffset],
     * shown for [delayUs], then left, cleared or taken back as [disposal] says before the next is drawn.
     */
    internal class Frame(
        val left: Int,
        val top: Int,
        val width: Int,
        val height: Int,
        val interlaced: Boolean,
        /** Its own color table, as opaque ARGB colors, or null to use the file's. */
        val colors: IntArray?,
        /** The color index that leaves the pixel as it was, or -1 for none. */
        val transparentIndex: Int,
        val disposal: Int,
        val delayUs: Long,
        val dataOffset: Int,
    )

    companion object {
        /**
         * GIFs with more pixels than this, 2048×2048, aren't played: a frame of them takes 16 MB, and decoding one
         * would hold up the video. They stay stills.
         */
        const val MAX_PIXELS: Int = 1 shl 22

        /** Frames that ask to show for less than two hundredths of a second show for a tenth, as in browsers. */
        const val MIN_DELAY_CS: Int = 2
        const val DEFAULT_DELAY_CS: Int = 10

        /** Nothing is left where a cleared frame was: it's see-through, as in browsers. */
        internal const val DISPOSE_CLEAR = 2

        /** What was under the frame comes back once it's done. */
        internal const val DISPOSE_PREVIOUS = 3

        private val NO_COLORS = IntArray(0)

        /** Whether [bytes] start like a GIF. */
        fun isGif(bytes: ByteArray): Boolean =
            bytes.size >= 6 && bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
                bytes[2] == 'F'.code.toByte() && bytes[3] == '8'.code.toByte() &&
                (bytes[4] == '7'.code.toByte() || bytes[4] == '9'.code.toByte()) && bytes[5] == 'a'.code.toByte()

        /**
         * Reads the GIF in [bytes], which it keeps: the caller mustn't change them. A file cut short keeps the
         * frames that begin before the cut.
         *
         * @throws GifFormatException if it isn't a GIF, has no frames, or is larger than [MAX_PIXELS].
         */
        fun read(bytes: ByteArray): GifFile = Reader(bytes).read()
    }

    /** Walks a GIF's blocks; it stops quietly where the file ends early. */
    private class Reader(private val bytes: ByteArray) {
        private var position = 0
        private val frames = ArrayList<Frame>()

        // The graphic control extension before the next picture, if there was one.
        private var disposal = 0
        private var delayCs = 0
        private var transparentIndex = -1

        fun read(): GifFile {
            if (!isGif(bytes) || bytes.size < HEADER_SIZE) throw GifFormatException("Not a GIF")
            position = 6
            val width = short()
            val height = short()
            val packed = byte()
            position += 2 // The background color and the pixel aspect ratio, which players ignore.
            if (width <= 0 || height <= 0) throw GifFormatException("A GIF can't be ${width}x$height")
            if (width.toLong() * height > MAX_PIXELS) throw GifFormatException("A ${width}x$height GIF is too large to play")
            val globalColors = if (packed and 0x80 != 0) colorTable(2 shl (packed and 0x07)) else null
            try {
                blocks()
            } catch (e: IndexOutOfBoundsException) {
                // Cut short: what came before is all there is.
            }
            if (frames.isEmpty()) throw GifFormatException("The GIF has no pictures")
            return GifFile(bytes, width, height, globalColors, frames)
        }

        private fun blocks() {
            while (position < bytes.size) {
                when (byte()) {
                    EXTENSION -> extension()
                    IMAGE -> image()
                    // The trailer, or something no GIF has: either way, the pictures are over.
                    else -> return
                }
            }
        }

        private fun extension() {
            if (byte() != GRAPHIC_CONTROL) {
                skipBlocks()
                return
            }
            val size = byte()
            val start = position
            if (size >= 4) {
                val packed = byte()
                disposal = (packed ushr 2) and 0x07
                delayCs = short()
                val index = byte()
                transparentIndex = if (packed and 0x01 != 0) index else -1
            }
            position = start + size
            skipBlocks()
        }

        private fun image() {
            val left = short()
            val top = short()
            val width = short()
            val height = short()
            val packed = byte()
            val colors = if (packed and 0x80 != 0) colorTable(2 shl (packed and 0x07)) else null
            val dataOffset = position
            position++ // The LZW minimum code size.
            if (dataOffset >= bytes.size) throw IndexOutOfBoundsException("No picture data")
            if (width.toLong() * height > MAX_PIXELS) throw GifFormatException("A ${width}x$height frame is too large to play")
            val delay = if (delayCs < MIN_DELAY_CS) DEFAULT_DELAY_CS else delayCs
            if (width > 0 && height > 0) {
                frames += Frame(
                    left = left,
                    top = top,
                    width = width,
                    height = height,
                    interlaced = packed and 0x40 != 0,
                    colors = colors,
                    transparentIndex = transparentIndex,
                    disposal = disposal,
                    delayUs = delay * 10_000L,
                    dataOffset = dataOffset,
                )
            }
            // A graphic control extension is for the one picture after it.
            disposal = 0
            delayCs = 0
            transparentIndex = -1
            skipBlocks()
        }

        private fun colorTable(size: Int): IntArray {
            if (position + 3 * size > bytes.size) throw IndexOutOfBoundsException("Color table cut short")
            return IntArray(size) {
                val r = bytes[position++].toInt() and 0xFF
                val g = bytes[position++].toInt() and 0xFF
                val b = bytes[position++].toInt() and 0xFF
                OPAQUE or (r shl 16) or (g shl 8) or b
            }
        }

        /** Skips data sub-blocks up to the empty one that ends them. */
        private fun skipBlocks() {
            while (true) {
                val size = byte()
                if (size == 0) return
                position += size
            }
        }

        private fun byte(): Int = bytes[position++].toInt() and 0xFF

        private fun short(): Int = byte() or (byte() shl 8)

        private companion object {
            const val HEADER_SIZE = 13
            const val EXTENSION = 0x21
            const val IMAGE = 0x2C
            const val GRAPHIC_CONTROL = 0xF9
            const val OPAQUE = 0xFF shl 24
        }
    }
}
