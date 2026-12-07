package io.github.sophanitkeo.editingapp.render

import android.graphics.Canvas
import android.graphics.RectF
import io.github.sophanitkeo.editingapp.core.model.FontId
import io.github.sophanitkeo.editingapp.core.model.RaceClockOverlay
import io.github.sophanitkeo.editingapp.core.model.Rgba
import kotlin.math.max

/** A race clock: the time in large even-width digits, with an optional label above it, on a dark tab. */
internal class ClockLayout private constructor(
    clock: RaceClockOverlay,
    private val text: String,
    private val faded: Boolean,
    kit: LayoutKit,
) : ItemLayout {
    private val unit = kit.unit
    private val config = clock.clock
    private val label = config.label?.trim()?.takeIf { it.isNotEmpty() }?.uppercase(kit.locale)
    private val timePaint = kit.textPaint(FontId.BARLOW_CONDENSED, 7f * unit, config.color, tabular = true)
    private val labelPaint = kit.textPaint(FontId.BARLOW_CONDENSED, 2.8f * unit, config.accent, letterSpacing = 0.1f)
    private val padding = 2.4f * unit
    private val stripe = 0.9f * unit
    private val labelTop = if (label != null) 0.8f * unit else 0f
    private val labelRow = if (label != null) 3.6f * unit else 0f
    private val timeRow = 8.8f * unit

    // Digits are all as wide as a zero, so measuring zeros keeps the tab still as the time runs.
    private val timeWidth = timePaint.measureText(text.map { if (it.isDigit()) '0' else it }.joinToString(""))
    private val labelWidth = label?.let(labelPaint::measureText) ?: 0f

    override val boxWidth: Float = stripe + 2 * padding + max(timeWidth, labelWidth)
    override val boxHeight: Float = labelTop + labelRow + timeRow

    private val background = kit.fillPaint(Rgba.NIGHT.withAlpha(0xD9))
    private val accent = kit.fillPaint(config.accent)

    override fun draw(canvas: Canvas) {
        val left = -boxWidth / 2f
        val top = -boxHeight / 2f
        val save = if (faded) canvas.saveLayerAlpha(left, top, -left, -top, FADED_ALPHA) else canvas.save()
        canvas.drawRoundRect(RectF(left, top, -left, -top), unit, unit, background)
        canvas.drawRect(left, top, left + stripe, -top, accent)
        val textLeft = left + stripe + padding
        if (label != null) {
            canvas.drawText(label, textLeft, top + labelTop + labelRow / 2f + labelPaint.capCenterOffset(), labelPaint)
        }
        val timeCenter = top + labelTop + labelRow + timeRow / 2f
        canvas.drawText(text, textLeft, timeCenter + timePaint.capCenterOffset(), timePaint)
        canvas.restoreToCount(save)
    }

    companion object {
        /** Shown while the clock hasn't been set: it reads as a clock, but faded. */
        const val PLACEHOLDER: String = "–:––"
        private const val FADED_ALPHA = 128

        /** Null when there's nothing to draw: no race time and no placeholders wanted. */
        fun of(clock: RaceClockOverlay, text: String?, kit: LayoutKit): ItemLayout? = when {
            text != null -> ClockLayout(clock, text, faded = false, kit)
            kit.target.placeholders -> ClockLayout(clock, PLACEHOLDER, faded = true, kit)
            else -> null
        }
    }
}
