package io.github.sophanitkeo.editingapp.render

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.Rgba
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Draws the parts of a frame around the picture: the vignette, and the bars of a fitted picture. */
object FramePainter {

    /** Where the darkening starts, as a fraction of the distance from the center to a corner. */
    private const val VIGNETTE_START = 0.45f

    /** How dark the corners get at full strength (1 would be solid black). */
    private const val VIGNETTE_MAX_ALPHA = 0.85f

    /**
     * Paints onto a [width]×[height] canvas. The picture covers [content]; everything outside it is painted
     * [background]. A [vignette] of 0 adds none, 1 the strongest.
     */
    fun paint(canvas: Canvas, width: Int, height: Int, content: NormalizedRect, background: Rgba, vignette: Float) {
        val left = content.left * width
        val top = content.top * height
        val right = content.right * width
        val bottom = content.bottom * height
        if (vignette > 0f && right > left && bottom > top) {
            val alpha = (vignette.coerceAtMost(1f) * VIGNETTE_MAX_ALPHA * 255).roundToInt()
            val centerX = (left + right) / 2f
            val centerY = (top + bottom) / 2f
            val radius = hypot((right - left) / 2f, (bottom - top) / 2f)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    centerX,
                    centerY,
                    radius,
                    intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(alpha, 0, 0, 0)),
                    floatArrayOf(0f, VIGNETTE_START, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(left, top, right, bottom, paint)
        }
        if (content != NormalizedRect.FULL) {
            val paint = Paint().apply { color = background.argb }
            val w = width.toFloat()
            val h = height.toFloat()
            if (top > 0f) canvas.drawRect(0f, 0f, w, top, paint)
            if (bottom < h) canvas.drawRect(0f, bottom, w, h, paint)
            if (left > 0f) canvas.drawRect(0f, top, left, bottom, paint)
            if (right < w) canvas.drawRect(right, top, w, bottom, paint)
        }
    }
}
