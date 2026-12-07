package io.github.sophanitkeo.editingapp.render

import android.graphics.Canvas
import android.graphics.Path
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.FontId
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.StickerOverlay

/** A broadcast-style label such as REPLAY or PB: icon and word on a slanted tab. */
internal class BadgeLayout(badge: Badge, color: Rgba, strings: OverlayStrings, kit: LayoutKit) : ItemLayout {
    private val unit = kit.unit
    private val label = strings.badge(badge)
    private val ink = color.ink
    private val textPaint = kit.textPaint(FontId.ANTON, 4.2f * unit, ink, letterSpacing = 0.04f)
    private val iconPaint = kit.fillPaint(ink)
    private val icon = OverlayIcons.shape(OverlayIcons.vector(badge))
    private val iconSize = 4.4f * unit
    private val padding = 2.2f * unit
    private val gap = 1.2f * unit
    private val slant = 1.6f * unit
    private val textWidth = textPaint.measureText(label)
    private val tabPaint = kit.fillPaint(color).apply { setShadowLayer(unit, 0f, 0.4f * unit, SHADOW) }

    override val boxHeight: Float = 7f * unit
    override val boxWidth: Float = slant + 2 * padding + iconSize + gap + textWidth

    private val tab = Path().apply {
        val left = -boxWidth / 2f
        val right = boxWidth / 2f
        val top = -boxHeight / 2f
        val bottom = boxHeight / 2f
        moveTo(left + slant, top)
        lineTo(right, top)
        lineTo(right - slant, bottom)
        lineTo(left, bottom)
        close()
    }

    override fun draw(canvas: Canvas) {
        canvas.drawPath(tab, tabPaint)
        val start = -boxWidth / 2f + slant / 2f + padding
        icon.draw(canvas, start, -iconSize / 2f, iconSize, iconPaint)
        canvas.drawText(label, start + iconSize + gap, textPaint.capCenterOffset(), textPaint)
    }

    private companion object {
        const val SHADOW = 0x66000000
    }
}

/** A sport icon on its own, with a soft shadow so it shows on any footage. */
internal class StickerLayout(sticker: StickerOverlay, kit: LayoutKit) : ItemLayout {
    private val shape = OverlayIcons.shape(OverlayIcons.vector(sticker.icon))
    private val paint = kit.fillPaint(sticker.color).apply { setShadowLayer(1.2f * kit.unit, 0f, 0.4f * kit.unit, SHADOW) }

    override val boxWidth: Float = 14f * kit.unit
    override val boxHeight: Float = boxWidth

    override fun draw(canvas: Canvas) = shape.draw(canvas, -boxWidth / 2f, -boxHeight / 2f, boxWidth, paint)

    private companion object {
        const val SHADOW = 0x80000000.toInt()
    }
}
