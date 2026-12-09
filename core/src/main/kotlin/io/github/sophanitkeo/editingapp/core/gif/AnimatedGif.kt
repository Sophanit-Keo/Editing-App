package io.github.sophanitkeo.editingapp.core.gif

import java.io.OutputStream

/**
 * Writes an animated GIF from pictures, frame by frame: [width] by [height] ARGB pixels each, row by row, all in
 * [palette]'s colors. A frame that looks just like the one before only keeps that one up longer.
 *
 * Over a still picture ([seeThrough] false), the first frame is whole and each one after holds only the rectangle
 * that changed, with the pixels that didn't left see-through, so the files stay small. On a see-through background,
 * pixels less than half opaque are see-through and each frame is cleared before the next, which is drawn whole.
 *
 * The palette needs its see-through index either way. Not thread-safe; [finish] once, after the last frame.
 */
class AnimatedGif(
    out: OutputStream,
    private val width: Int,
    private val height: Int,
    private val palette: GifPalette,
    private val seeThrough: Boolean,
    /** Mixes shades between the palette's colors from the ones either side: for photos, not flat graphics. */
    private val dither: Boolean,
) {
    private val encoder = GifEncoder(out, width, height, palette)
    private val transparent: Byte = requireNotNull(palette.transparentIndex) { "The palette needs a see-through index" }.toByte()

    /** What's on screen after the frames written so far; null before the first. */
    private var screen: ByteArray? = null

    /** The last frame added, not written yet, as the next might look the same and keep it up longer. */
    private var pending: ByteArray? = null
    private var pendingDelayCs = 0
    private var frames = 0

    /** How many frames have been added, counting ones that kept the one before up longer. */
    val frameCount: Int get() = frames

    /** Adds a frame, shown for [delayCs] hundredths of a second. */
    fun frame(argb: IntArray, delayCs: Int) {
        require(argb.size == width * height) { "Expected ${width * height} pixels, got ${argb.size}" }
        val indexes = palette.indexesOf(argb, width, dither)
        frames++
        val waiting = pending
        if (waiting != null && waiting.contentEquals(indexes)) {
            pendingDelayCs += delayCs
            return
        }
        if (waiting != null) write(waiting, pendingDelayCs)
        pending = indexes
        pendingDelayCs = delayCs
    }

    /** Writes the last frame and ends the file. */
    fun finish() {
        pending?.let { write(it, pendingDelayCs) }
        pending = null
        encoder.finish()
    }

    private fun write(indexes: ByteArray, delayCs: Int) {
        if (seeThrough) writeWhole(indexes, delayCs) else writeChange(indexes, delayCs)
    }

    /** The frame's drawn part: the rest is see-through, and so is all of it once it's cleared. */
    private fun writeWhole(indexes: ByteArray, delayCs: Int) {
        val box = boundsOf(width, height) { indexes[it] != transparent }
        if (box == null) {
            // Nothing drawn: one see-through pixel stands in.
            encoder.frame(byteArrayOf(transparent), 0, 0, 1, 1, delayCs, GifDisposal.CLEAR, seeThrough = true)
            return
        }
        encoder.frame(crop(box) { indexes[it] }, box.left, box.top, box.width, box.height, delayCs, GifDisposal.CLEAR, seeThrough = true)
    }

    /** The rectangle that changed since the frame before, with what didn't change see-through; the first frame whole. */
    private fun writeChange(indexes: ByteArray, delayCs: Int) {
        val before = screen
        screen = indexes
        if (before == null) {
            encoder.frame(indexes, 0, 0, width, height, delayCs, GifDisposal.KEEP, seeThrough = false)
            return
        }
        val box = boundsOf(width, height) { indexes[it] != before[it] } ?: Box(0, 0, 1, 1)
        val change = crop(box) { if (indexes[it] == before[it]) transparent else indexes[it] }
        encoder.frame(change, box.left, box.top, box.width, box.height, delayCs, GifDisposal.KEEP, seeThrough = true)
    }

    /** The indexes in [box], each the [value] of its place in the whole picture. */
    private inline fun crop(box: Box, value: (Int) -> Byte): ByteArray {
        val cropped = ByteArray(box.width * box.height)
        var i = 0
        for (y in box.top until box.top + box.height) {
            val row = y * width
            for (x in box.left until box.left + box.width) cropped[i++] = value(row + x)
        }
        return cropped
    }

    private data class Box(val left: Int, val top: Int, val width: Int, val height: Int)

    private companion object {
        /** The smallest rectangle holding every pixel that's [marked], or null when none is. */
        inline fun boundsOf(width: Int, height: Int, marked: (Int) -> Boolean): Box? {
            var left = width
            var right = -1
            var top = height
            var bottom = -1
            for (y in 0 until height) {
                val row = y * width
                for (x in 0 until width) {
                    if (!marked(row + x)) continue
                    if (x < left) left = x
                    if (x > right) right = x
                    if (y < top) top = y
                    bottom = y
                }
            }
            if (right < 0) return null
            return Box(left, top, right - left + 1, bottom - top + 1)
        }
    }
}
