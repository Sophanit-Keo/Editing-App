package io.github.sophanitkeo.editingapp.core.gif

import java.util.PriorityQueue

/**
 * The colors of a GIF: at most 256, picked to suit one picture by median cut, with one more index kept for
 * see-through pixels when asked. Turns pictures into indexes into it, with the nearest color for each pixel.
 *
 * Not thread-safe: it remembers the nearest color of each shade it's asked about.
 */
class GifPalette private constructor(
    /** The colors in index order, as 0xRRGGBB. */
    val colors: IntArray,
    /** The index after the colors, for see-through pixels; null when there's none. */
    val transparentIndex: Int?,
) {
    /** How many entries the GIF's color table needs: a power of two, at least 2. */
    val tableSize: Int

    /** log2([tableSize]): the bits an index takes. */
    val depth: Int

    init {
        val entries = colors.size + if (transparentIndex != null) 1 else 0
        var size = 2
        var bits = 1
        while (size < entries) {
            size *= 2
            bits++
        }
        tableSize = size
        depth = bits
    }

    private val reds = IntArray(colors.size) { (colors[it] ushr 16) and 0xFF }
    private val greens = IntArray(colors.size) { (colors[it] ushr 8) and 0xFF }
    private val blues = IntArray(colors.size) { colors[it] and 0xFF }

    /** The nearest color of each shade asked about so far, 6 bits a channel; -1 for not yet. */
    private val nearestOfShade = IntArray(1 shl 18).also { it.fill(-1) }

    /** The index of the color nearest to ([r], [g], [b]). */
    fun nearest(r: Int, g: Int, b: Int): Int {
        val shade = ((r ushr 2) shl 12) or ((g ushr 2) shl 6) or (b ushr 2)
        val known = nearestOfShade[shade]
        if (known >= 0) return known
        // The middle of the shade, so every color in it gets the same answer.
        val sr = (r and 0xFC) or 2
        val sg = (g and 0xFC) or 2
        val sb = (b and 0xFC) or 2
        var best = 0
        var bestDistance = Int.MAX_VALUE
        for (i in colors.indices) {
            val distance = distance(sr - reds[i], sg - greens[i], sb - blues[i])
            if (distance < bestDistance) {
                bestDistance = distance
                best = i
            }
        }
        nearestOfShade[shade] = best
        return best
    }

    /**
     * [argb]'s pixels, [width] a row, as indexes: pixels less than half opaque as [transparentIndex] when there is one.
     * With [dither], shades between the palette's colors are mixed from the ones either side in a fine, fixed pattern,
     * so skies don't band; pixels whose own color is in the palette, as flat graphics' are, stay as they are.
     */
    fun indexesOf(argb: IntArray, width: Int, dither: Boolean): ByteArray {
        require(width > 0 && argb.size % width == 0) { "${argb.size} pixels don't make rows of $width" }
        val transparent = transparentIndex
        val indexes = ByteArray(argb.size)
        for (i in argb.indices) {
            val pixel = argb[i]
            if (transparent != null && (pixel ushr 24) < OPAQUE) {
                indexes[i] = transparent.toByte()
                continue
            }
            val r = (pixel ushr 16) and 0xFF
            val g = (pixel ushr 8) and 0xFF
            val b = pixel and 0xFF
            var index = nearest(r, g, b)
            if (dither && distance(r - reds[index], g - greens[index], b - blues[index]) > CLOSE_ENOUGH) {
                val offset = DITHER[((i / width) and 7) * 8 + ((i % width) and 7)]
                index = nearest(clamp(r + offset), clamp(g + offset), clamp(b + offset))
            }
            indexes[i] = index.toByte()
        }
        return indexes
    }

    companion object {
        /** A GIF's color table holds 256 entries at most. */
        const val MAX_ENTRIES: Int = 256

        /** Pixels at least this opaque, out of 255, are drawn; the others are see-through. */
        const val OPAQUE: Int = 128

        /**
         * The colors that suit [argb]'s pixels best, at most [MAX_ENTRIES] with the see-through index when
         * [transparent], which also leaves out pixels less than half opaque.
         */
        fun of(argb: IntArray, transparent: Boolean): GifPalette {
            val histogram = Histogram()
            for (pixel in argb) {
                if (transparent && (pixel ushr 24) < OPAQUE) continue
                histogram.add(pixel)
            }
            val maxColors = MAX_ENTRIES - if (transparent) 1 else 0
            val colors = histogram.medianCut(maxColors).takeIf { it.isNotEmpty() } ?: intArrayOf(0)
            return GifPalette(colors, if (transparent) colors.size else null)
        }

        /** Exactly these colors, for tests and pictures with few colors. */
        fun ofColors(colors: IntArray, transparent: Boolean): GifPalette {
            require(colors.isNotEmpty() && colors.size <= MAX_ENTRIES - if (transparent) 1 else 0) { "${colors.size} colors" }
            return GifPalette(colors.map { it and 0xFFFFFF }.toIntArray(), if (transparent) colors.size else null)
        }

        /** Squared distance between two colors, green counting most and blue least, as eyes see them. */
        private fun distance(dr: Int, dg: Int, db: Int): Int = 3 * dr * dr + 4 * dg * dg + 2 * db * db

        private fun clamp(value: Int): Int = value.coerceIn(0, 255)

        /** Colors this near the palette's are left alone by dithering: they're as good as in it. */
        private const val CLOSE_ENOUGH = 3 * 4 + 4 * 4 + 2 * 4

        /** How far dithering moves a shade, at most, either way: about a step between a photo's palette colors. */
        private const val DITHER_REACH = 8

        /** An 8×8 Bayer matrix turned into offsets of -[DITHER_REACH] to +[DITHER_REACH]. */
        private val DITHER: IntArray = intArrayOf(
            0, 32, 8, 40, 2, 34, 10, 42,
            48, 16, 56, 24, 50, 18, 58, 26,
            12, 44, 4, 36, 14, 46, 6, 38,
            60, 28, 52, 20, 62, 30, 54, 22,
            3, 35, 11, 43, 1, 33, 9, 41,
            51, 19, 59, 27, 49, 17, 57, 25,
            15, 47, 7, 39, 13, 45, 5, 37,
            63, 31, 55, 23, 61, 29, 53, 21,
        ).map { ((it + 0.5) / 64.0 - 0.5).times(2 * DITHER_REACH).toInt() }.toIntArray()
    }
}

/** How many pixels of each shade a picture has, 5 bits a channel, with their exact colors summed up. */
private class Histogram {
    val counts = IntArray(SHADES)
    val reds = LongArray(SHADES)
    val greens = LongArray(SHADES)
    val blues = LongArray(SHADES)

    fun add(pixel: Int) {
        val r = (pixel ushr 16) and 0xFF
        val g = (pixel ushr 8) and 0xFF
        val b = pixel and 0xFF
        val shade = shadeOf(r ushr 3, g ushr 3, b ushr 3)
        counts[shade]++
        reds[shade] += r.toLong()
        greens[shade] += g.toLong()
        blues[shade] += b.toLong()
    }

    /**
     * Up to [maxColors] colors for the pixels: the shades split into boxes, each time cutting the box that most needs it
     * in two where half its pixels are on either side, then each box's average. Boxes are first picked by how many
     * pixels they hold, then also by how big they are, so small bright things such as a colored line get their own color.
     */
    fun medianCut(maxColors: Int): IntArray {
        val used = counts.count { it > 0 }
        if (used == 0) return IntArray(0)
        if (used <= maxColors) {
            return counts.indices.filter { counts[it] > 0 }.map { average(it, it) }.toIntArray()
        }
        val boxes = ArrayList<Box>()
        boxes += Box(0, 31, 0, 31, 0, 31).shrunk()
        val byPixels = maxColors * 3 / 4
        cut(boxes, byPixels) { it.pixels.toDouble() }
        cut(boxes, maxColors) { it.pixels.toDouble() * it.volume }
        return boxes.map { it.average() }.toIntArray()
    }

    private inline fun cut(boxes: MutableList<Box>, target: Int, crossinline priority: (Box) -> Double) {
        val queue = PriorityQueue<Box>(compareByDescending { priority(it) })
        boxes.filter { it.canCut }.forEach(queue::add)
        while (boxes.size < target && queue.isNotEmpty()) {
            val box = queue.poll()
            val (a, b) = box.cut() ?: continue
            boxes.remove(box)
            boxes += a
            boxes += b
            if (a.canCut) queue += a
            if (b.canCut) queue += b
        }
    }

    private fun average(first: Int, last: Int): Int {
        var n = 0L
        var r = 0L
        var g = 0L
        var b = 0L
        for (shade in first..last) {
            n += counts[shade]
            r += reds[shade]
            g += greens[shade]
            b += blues[shade]
        }
        return rgb(r, g, b, n)
    }

    private fun rgb(r: Long, g: Long, b: Long, n: Long): Int {
        if (n == 0L) return 0
        val red = ((r + n / 2) / n).toInt().coerceIn(0, 255)
        val green = ((g + n / 2) / n).toInt().coerceIn(0, 255)
        val blue = ((b + n / 2) / n).toInt().coerceIn(0, 255)
        return (red shl 16) or (green shl 8) or blue
    }

    /** A box of shades, both ends of each range included. */
    inner class Box(val r0: Int, val r1: Int, val g0: Int, val g1: Int, val b0: Int, val b1: Int) {
        val pixels: Long = sum { counts[it].toLong() }
        val volume: Long get() = (r1 - r0 + 1L) * (g1 - g0 + 1L) * (b1 - b0 + 1L)
        val canCut: Boolean get() = r0 < r1 || g0 < g1 || b0 < b1

        fun average(): Int {
            var r = 0L
            var g = 0L
            var b = 0L
            forEachShade {
                r += reds[it]
                g += greens[it]
                b += blues[it]
            }
            return rgb(r, g, b, pixels)
        }

        /** This box shrunk to the shades that have pixels. */
        fun shrunk(): Box {
            var nr0 = 31
            var nr1 = 0
            var ng0 = 31
            var ng1 = 0
            var nb0 = 31
            var nb1 = 0
            for (r in r0..r1) for (g in g0..g1) for (b in b0..b1) {
                if (counts[shadeOf(r, g, b)] == 0) continue
                if (r < nr0) nr0 = r
                if (r > nr1) nr1 = r
                if (g < ng0) ng0 = g
                if (g > ng1) ng1 = g
                if (b < nb0) nb0 = b
                if (b > nb1) nb1 = b
            }
            return if (nr0 > nr1) this else Box(nr0, nr1, ng0, ng1, nb0, nb1)
        }

        /**
         * This box in two, across its longest side (green weighing most, as for eyes), where half its pixels are on
         * either side; null when all its pixels share a slice.
         */
        fun cut(): Pair<Box, Box>? {
            val red = (r1 - r0) * 3
            val green = (g1 - g0) * 4
            val blue = (b1 - b0) * 2
            val axis = when {
                green >= red && green >= blue -> 1
                red >= blue -> 0
                else -> 2
            }
            val low = when (axis) {
                0 -> r0
                1 -> g0
                else -> b0
            }
            val high = when (axis) {
                0 -> r1
                1 -> g1
                else -> b1
            }
            val slices = LongArray(high - low + 1)
            for (r in r0..r1) for (g in g0..g1) for (b in b0..b1) {
                val count = counts[shadeOf(r, g, b)]
                if (count == 0) continue
                slices[(if (axis == 0) r else if (axis == 1) g else b) - low] += count.toLong()
            }
            var below = 0L
            var cut = low
            for (i in 0 until slices.size - 1) {
                below += slices[i]
                cut = low + i
                if (below * 2 >= pixels) break
            }
            val a = when (axis) {
                0 -> Box(r0, cut, g0, g1, b0, b1)
                1 -> Box(r0, r1, g0, cut, b0, b1)
                else -> Box(r0, r1, g0, g1, b0, cut)
            }.shrunk()
            val b = when (axis) {
                0 -> Box(cut + 1, r1, g0, g1, b0, b1)
                1 -> Box(r0, r1, cut + 1, g1, b0, b1)
                else -> Box(r0, r1, g0, g1, cut + 1, b1)
            }.shrunk()
            if (a.pixels == 0L || b.pixels == 0L) return null
            return a to b
        }

        private inline fun sum(value: (Int) -> Long): Long {
            var total = 0L
            forEachShade { total += value(it) }
            return total
        }

        private inline fun forEachShade(action: (Int) -> Unit) {
            for (r in r0..r1) for (g in g0..g1) for (b in b0..b1) action(shadeOf(r, g, b))
        }
    }

    companion object {
        const val SHADES = 1 shl 15

        fun shadeOf(r: Int, g: Int, b: Int): Int = (r shl 10) or (g shl 5) or b
    }
}
