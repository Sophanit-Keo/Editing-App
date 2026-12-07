package io.github.sophanitkeo.editingapp.render

import android.graphics.Canvas
import android.graphics.Paint
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.graphics.withTranslation
import io.github.sophanitkeo.editingapp.core.model.TextAlign
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import kotlin.math.ceil
import kotlin.math.min

/**
 * Free text: one line per line typed, wrapped only when wider than most of the canvas. Its size is a fraction of the
 * canvas height. An outline, a soft shadow and a box behind it are optional.
 */
internal class TextLayout private constructor(
    private val fill: StaticLayout,
    private val stroke: StaticLayout?,
    private val boxPaint: Paint?,
    private val corner: Float,
    override val boxWidth: Float,
    override val boxHeight: Float,
) : ItemLayout {

    override fun draw(canvas: Canvas) {
        boxPaint?.let { canvas.drawRoundRect(-boxWidth / 2f, -boxHeight / 2f, boxWidth / 2f, boxHeight / 2f, corner, corner, it) }
        canvas.withTranslation(-fill.width / 2f, -fill.height / 2f) {
            stroke?.draw(this)
            fill.draw(this)
        }
    }

    companion object {
        /** Lines wrap when wider than this part of the canvas width. */
        private const val MAX_WIDTH_FRACTION = 0.9f
        private const val SHADOW_RADIUS = 0.08f
        private const val SHADOW_DROP = 0.04f
        private const val SHADOW_COLOR = 0x99000000.toInt()

        fun of(overlay: TextOverlay, kit: LayoutKit): ItemLayout? {
            val style = overlay.style
            val text = if (style.allCaps) overlay.text.uppercase(kit.locale) else overlay.text
            if (text.isBlank()) return null
            val size = (style.sizeFraction * kit.target.height).coerceAtLeast(1f)
            val fillPaint = kit.textPaint(style.font, size, style.color, style.letterSpacing)
            val outline = style.outline
            val strokePaint = outline?.let {
                TextPaint(fillPaint).apply {
                    this.style = Paint.Style.STROKE
                    strokeWidth = it.widthFraction * size
                    strokeJoin = Paint.Join.ROUND
                    color = it.color.argb
                }
            }
            // The shadow goes under the outline when there is one; a box needs none.
            if (style.shadow && style.box == null) {
                (strokePaint ?: fillPaint).setShadowLayer(SHADOW_RADIUS * size, 0f, SHADOW_DROP * size, SHADOW_COLOR)
            }
            val maxWidth = MAX_WIDTH_FRACTION * kit.target.width
            val layoutWidth = ceil(min(Layout.getDesiredWidth(text, fillPaint), maxWidth)).toInt().coerceAtLeast(1)
            val alignment = when (style.align) {
                TextAlign.START -> Layout.Alignment.ALIGN_NORMAL
                TextAlign.CENTER -> Layout.Alignment.ALIGN_CENTER
                TextAlign.END -> Layout.Alignment.ALIGN_OPPOSITE
            }
            fun build(paint: TextPaint) = StaticLayout.Builder.obtain(text, 0, text.length, paint, layoutWidth)
                .setAlignment(alignment)
                .setIncludePad(false)
                .build()
            val fill = build(fillPaint)
            val stroke = strokePaint?.let(::build)
            val strokeWidth = strokePaint?.strokeWidth ?: 0f
            val box = style.box
            val padding = (box?.paddingFraction ?: 0f) * size
            return TextLayout(
                fill = fill,
                stroke = stroke,
                boxPaint = box?.let { kit.fillPaint(it.color) },
                corner = (box?.cornerFraction ?: 0f) * size,
                boxWidth = layoutWidth + strokeWidth + 2 * padding,
                boxHeight = fill.height + strokeWidth + 2 * padding,
            )
        }
    }
}
