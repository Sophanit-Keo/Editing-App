package io.github.sophanitkeo.editingapp.render

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import io.github.sophanitkeo.editingapp.core.model.ImageOverlay
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.photo.ImageLayers
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A photo layer: its picture from [images], made elsewhere since it takes a while, drawn over its frame. Until there's
 * one, the editor shows where it goes; saved photos leave it out.
 */
internal class ImageLayout(private val layer: ImageOverlay, private val images: LayerImages?, kit: LayoutKit) : ItemLayout {
    private val size = ImageLayers.frameSize(layer, min(kit.target.width, kit.target.height).toFloat())
    private val placeholder = kit.target.placeholders
    private val unit = kit.unit

    override val boxWidth: Float = size.width
    override val boxHeight: Float = size.height

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
        alpha = (layer.opacity.coerceIn(0f, 1f) * 255).roundToInt()
    }

    override fun draw(canvas: Canvas) {
        val picture = images?.picture(layer)
        if (picture == null) {
            if (placeholder) drawPlaceholder(canvas)
            return
        }
        // The picture's frame lands on the box; its shadow reaches around it.
        val frame = picture.frame
        val sx = boxWidth / frame.width()
        val sy = boxHeight / frame.height()
        val left = -boxWidth / 2f - frame.left * sx
        val top = -boxHeight / 2f - frame.top * sy
        val dst = RectF(left, top, left + picture.bitmap.width * sx, top + picture.bitmap.height * sy)
        canvas.drawBitmap(picture.bitmap, null, dst, paint)
    }

    private fun drawPlaceholder(canvas: Canvas) {
        val box = RectF(-boxWidth / 2f, -boxHeight / 2f, boxWidth / 2f, boxHeight / 2f)
        val corner = unit
        canvas.drawRoundRect(box, corner, corner, PLACEHOLDER_FILL)
        val edge = Paint(PLACEHOLDER_EDGE).apply { strokeWidth = unit * 0.3f }
        canvas.drawRoundRect(box, corner, corner, edge)
    }

    private companion object {
        val PLACEHOLDER_FILL = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Rgba.WHITE.withAlpha(0x26).argb }
        val PLACEHOLDER_EDGE = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Rgba.WHITE.withAlpha(0x80).argb
            style = Paint.Style.STROKE
        }
    }
}
