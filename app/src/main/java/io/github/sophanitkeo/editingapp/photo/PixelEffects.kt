package io.github.sophanitkeo.editingapp.photo

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import io.github.sophanitkeo.editingapp.core.look.ColorMatrix
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Effects that change a bitmap's pixels where they are, without a second full-size bitmap. */
internal object PixelEffects {

    /** Pixels handled at a time: a strip of rows this big is read, changed and written back. */
    private const val STRIP_PIXELS = 1 shl 16

    /**
     * Applies [matrix] to every pixel of [bitmap], which must be mutable, with the same math as Android's color
     * matrix filter: the preview's colors, exactly.
     */
    fun applyColorMatrix(bitmap: Bitmap, matrix: ColorMatrix) {
        if (matrix.isIdentity()) return
        val m = matrix.toFloatArray()
        val width = bitmap.width
        val rows = max(1, STRIP_PIXELS / width)
        val pixels = IntArray(width * rows)
        var y = 0
        while (y < bitmap.height) {
            val count = min(rows, bitmap.height - y)
            bitmap.getPixels(pixels, 0, width, 0, y, width, count)
            for (i in 0 until width * count) pixels[i] = apply(m, pixels[i])
            bitmap.setPixels(pixels, 0, width, 0, y, width, count)
            y += count
        }
    }

    private fun apply(m: FloatArray, argb: Int): Int {
        val a = (argb ushr 24).toFloat()
        val r = ((argb shr 16) and 0xFF).toFloat()
        val g = ((argb shr 8) and 0xFF).toFloat()
        val b = (argb and 0xFF).toFloat()
        val outR = channel(m[0] * r + m[1] * g + m[2] * b + m[3] * a + m[4])
        val outG = channel(m[5] * r + m[6] * g + m[7] * b + m[8] * a + m[9])
        val outB = channel(m[10] * r + m[11] * g + m[12] * b + m[13] * a + m[14])
        val outA = channel(m[15] * r + m[16] * g + m[17] * b + m[18] * a + m[19])
        return (outA shl 24) or (outR shl 16) or (outG shl 8) or outB
    }

    private fun channel(value: Float): Int = (value + 0.5f).toInt().coerceIn(0, 255)

    /**
     * Blurs [bitmap], which must be mutable, by about [radius] pixels. The blur is worked out on a copy shrunk in
     * halves, which is quicker and smoother, and drawn back over the whole bitmap.
     */
    fun blur(bitmap: Bitmap, radius: Float) {
        if (radius < 0.5f) return
        var small = bitmap
        var factor = 1f
        // Shrink until the blur is a few pixels wide there: a box blur of a small radius looks best.
        while (radius / factor > SMALL_RADIUS * 2 && small.width >= 4 && small.height >= 4) {
            val half = Bitmap.createScaledBitmap(small, small.width / 2, small.height / 2, true)
            if (small !== bitmap) small.recycle()
            small = half
            factor *= 2f
        }
        if (small === bitmap) small = bitmap.copy(Bitmap.Config.ARGB_8888, true)
        BoxBlur.blur(small, max(1, (radius / factor).roundToInt()))
        Canvas(bitmap).drawBitmap(small, null, Rect(0, 0, bitmap.width, bitmap.height), Paint(Paint.FILTER_BITMAP_FLAG))
        small.recycle()
    }

    /** The blur radius worked at, in pixels of the shrunk copy. */
    private const val SMALL_RADIUS = 4f
}

/** Three box blurs in a row, which look much like a gaussian blur and take the same time for any radius. */
internal object BoxBlur {

    fun blur(bitmap: Bitmap, radius: Int, passes: Int = 3) {
        if (radius < 1) return
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        val turned = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        repeat(passes) {
            // Each pass blurs the rows and stores them turned, so the second call blurs the columns and turns back.
            blurRowsAndTurn(pixels, turned, width, height, radius)
            blurRowsAndTurn(turned, pixels, height, width, radius)
        }
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
    }

    private fun blurRowsAndTurn(source: IntArray, target: IntArray, width: Int, height: Int, radius: Int) {
        val window = 2 * radius + 1
        val last = width - 1
        for (y in 0 until height) {
            val row = y * width
            var a = 0
            var r = 0
            var g = 0
            var b = 0
            // The window around the first pixel, with the edge pixel repeated beyond the edge.
            for (i in -radius..radius) {
                val p = source[row + i.coerceIn(0, last)]
                a += p ushr 24
                r += (p shr 16) and 0xFF
                g += (p shr 8) and 0xFF
                b += p and 0xFF
            }
            for (x in 0 until width) {
                target[x * height + y] = ((a / window) shl 24) or ((r / window) shl 16) or ((g / window) shl 8) or (b / window)
                val leaving = source[row + (x - radius).coerceAtLeast(0)]
                val entering = source[row + (x + radius + 1).coerceAtMost(last)]
                a += (entering ushr 24) - (leaving ushr 24)
                r += ((entering shr 16) and 0xFF) - ((leaving shr 16) and 0xFF)
                g += ((entering shr 8) and 0xFF) - ((leaving shr 8) and 0xFF)
                b += (entering and 0xFF) - (leaving and 0xFF)
            }
        }
    }
}
