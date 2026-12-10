package io.github.sophanitkeo.editingapp.render

import android.graphics.Canvas
import android.graphics.RectF
import android.text.TextPaint
import androidx.core.graphics.withTranslation
import io.github.sophanitkeo.editingapp.core.model.FontId
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.StatField
import io.github.sophanitkeo.editingapp.core.model.StatType
import io.github.sophanitkeo.editingapp.core.model.StatsLayout as Style
import io.github.sophanitkeo.editingapp.core.model.StatsOverlay
import io.github.sophanitkeo.editingapp.core.sports.StatFormatter
import kotlin.math.max

/** One stat as shown: a label, a value and its unit. */
internal data class StatCell(val label: String, val value: String, val unit: String)

/** Activity stats in one of three styles: a bar of stats, a stacked card, or one big number. */
internal object StatsLayout {
    /**
     * [shown] in [stats]' style: its own fields, or the values a watch activity had at this moment. Null when there's
     * nothing to draw: no stats, or none filled in yet and no placeholders wanted. Stats with no numbers at all, such as
     * a template's before they're typed in, are drawn faded where they can be edited.
     */
    fun of(stats: StatsOverlay, shown: List<StatField>, sport: Sport, strings: OverlayStrings, kit: LayoutKit): ItemLayout? {
        // A big number shows only the first stat.
        val fields = if (stats.layout == Style.BIG_NUMBER) shown.take(1) else shown
        if (fields.isEmpty()) return null
        val filledIn = fields.any { it.isFilledIn }
        if (!filledIn && !kit.target.placeholders) return null
        val formatter = StatFormatter(stats.units, sport, kit.locale)
        val cells = fields.map { field ->
            val shown = formatter.format(field)
            val label = field.label ?: if (field.stat == StatType.CUSTOM) "" else strings.stat(field.stat)
            StatCell(label.trim().uppercase(kit.locale), shown.value, shown.unit)
        }
        val title = stats.title?.trim()?.uppercase(kit.locale)?.takeIf { it.isNotEmpty() }
        val layout = when (stats.layout) {
            Style.BAR -> StatsBarLayout(cells, title, stats.accent, kit)
            Style.CARD -> StatsCardLayout(cells, title, stats.accent, kit)
            Style.BIG_NUMBER -> BigNumberLayout(cells.first(), title, stats.accent, kit)
        }
        return if (filledIn) layout else FadedLayout(layout, kit.unit)
    }

    private val StatField.isFilledIn: Boolean
        get() = if (stat == StatType.CUSTOM) !text.isNullOrBlank() else value != null

    val PANEL: Rgba = Rgba.NIGHT.withAlpha(0xE0)
    val SOFT_WHITE: Rgba = Rgba.WHITE.withAlpha(0xBF)
}

/** Stats side by side on a dark bar, each with its label above it, and the title on a tab over the bar's corner. */
private class StatsBarLayout(
    private val cells: List<StatCell>,
    private val title: String?,
    accent: Rgba,
    kit: LayoutKit,
) : ItemLayout {
    private val unit = kit.unit
    private val labelPaint = kit.textPaint(FontId.BARLOW_CONDENSED, 2.6f * unit, accent, letterSpacing = 0.08f)
    private val valuePaint = kit.textPaint(FontId.BARLOW_CONDENSED, 6.2f * unit, Rgba.WHITE, tabular = true)
    private val unitPaint = kit.textPaint(FontId.BARLOW_CONDENSED, 3f * unit, StatsLayout.SOFT_WHITE)
    private val titlePaint = kit.textPaint(FontId.BARLOW_CONDENSED, 2.8f * unit, accent.ink, letterSpacing = 0.1f)

    private val stripe = 0.9f * unit
    private val cellPadding = 3f * unit
    private val unitGap = 0.7f * unit
    private val paddingY = 1.6f * unit
    private val labelRow = if (cells.any { it.label.isNotEmpty() }) 3.4f * unit else 0f
    private val valueRow = 7f * unit
    private val titleHeight = if (title != null) 4.6f * unit else 0f
    private val barHeight = 2 * paddingY + labelRow + valueRow
    private val cellWidths = cells.map { cell ->
        val valueWidth = valuePaint.measureText(cell.value) +
            if (cell.unit.isEmpty()) 0f else unitGap + unitPaint.measureText(cell.unit)
        max(labelPaint.measureText(cell.label), valueWidth) + 2 * cellPadding
    }

    override val boxWidth: Float = stripe + cellWidths.sum()
    override val boxHeight: Float = titleHeight + barHeight

    private val panel = kit.fillPaint(StatsLayout.PANEL)
    private val accentPaint = kit.fillPaint(accent)
    private val divider = kit.fillPaint(Rgba.WHITE.withAlpha(0x33))

    override fun draw(canvas: Canvas) = canvas.withTranslation(-boxWidth / 2f, -boxHeight / 2f) {
        val corner = 1.2f * unit
        title?.let {
            val tab = RectF(0f, 0f, titlePaint.measureText(it) + 3.2f * unit, titleHeight + corner)
            drawRoundRect(tab, 0.8f * unit, 0.8f * unit, accentPaint)
            drawText(it, 1.6f * unit, titleHeight / 2f + titlePaint.capCenterOffset(), titlePaint)
        }
        val bar = RectF(0f, titleHeight, boxWidth, boxHeight)
        drawRoundRect(bar, corner, corner, panel)
        drawRect(0f, titleHeight + if (title != null) 0f else corner, stripe, boxHeight - corner, accentPaint)
        var x = stripe
        cells.forEachIndexed { index, cell ->
            if (index > 0) drawRect(x - 0.08f * unit, titleHeight + 2 * paddingY, x + 0.08f * unit, boxHeight - 2 * paddingY, divider)
            val left = x + cellPadding
            if (cell.label.isNotEmpty()) {
                drawText(cell.label, left, titleHeight + paddingY + labelRow / 2f + labelPaint.capCenterOffset(), labelPaint)
            }
            val baseline = titleHeight + paddingY + labelRow + valueRow / 2f + valuePaint.capCenterOffset()
            drawText(cell.value, left, baseline, valuePaint)
            if (cell.unit.isNotEmpty()) {
                drawText(cell.unit, left + valuePaint.measureText(cell.value) + unitGap, baseline, unitPaint)
            }
            x += cellWidths[index]
        }
    }
}

/** Stats stacked on a dark card: labels on the left, values on the right, under an optional title. */
private class StatsCardLayout(
    private val cells: List<StatCell>,
    private val title: String?,
    accent: Rgba,
    kit: LayoutKit,
) : ItemLayout {
    private val unit = kit.unit
    private val titlePaint = kit.textPaint(FontId.BARLOW_CONDENSED, 3.2f * unit, accent, letterSpacing = 0.1f)
    private val labelPaint = kit.textPaint(FontId.BARLOW_CONDENSED, 2.7f * unit, StatsLayout.SOFT_WHITE, letterSpacing = 0.08f)
    private val valuePaint = kit.textPaint(FontId.BARLOW_CONDENSED, 5.4f * unit, Rgba.WHITE, tabular = true)
    private val unitPaint = kit.textPaint(FontId.BARLOW_CONDENSED, 2.7f * unit, StatsLayout.SOFT_WHITE)

    private val padding = 3f * unit
    private val unitGap = 0.6f * unit
    private val rowHeight = 7f * unit
    private val titleRow = if (title != null) 5.4f * unit else 0f
    private val unitWidths = cells.map { if (it.unit.isEmpty()) 0f else unitGap + unitPaint.measureText(it.unit) }
    private val valueWidth = cells.indices.maxOf { valuePaint.measureText(cells[it].value) + unitWidths[it] }
    private val labelWidth = cells.maxOf { labelPaint.measureText(it.label) }

    override val boxWidth: Float =
        2 * padding + max(title?.let(titlePaint::measureText) ?: 0f, labelWidth + 4f * unit + valueWidth)
    override val boxHeight: Float = 1.6f * padding + titleRow + cells.size * rowHeight

    private val panel = kit.fillPaint(StatsLayout.PANEL)
    private val accentPaint = kit.fillPaint(accent)

    override fun draw(canvas: Canvas) = canvas.withTranslation(-boxWidth / 2f, -boxHeight / 2f) {
        drawRoundRect(RectF(0f, 0f, boxWidth, boxHeight), 1.6f * unit, 1.6f * unit, panel)
        var top = 0.8f * padding
        title?.let {
            drawText(it, padding, top + titleRow * 0.45f + titlePaint.capCenterOffset(), titlePaint)
            drawRect(padding, top + titleRow - 1.2f * unit, padding + 6f * unit, top + titleRow - 0.8f * unit, accentPaint)
            top += titleRow
        }
        cells.forEachIndexed { index, cell ->
            val centerY = top + rowHeight / 2f
            drawText(cell.label, padding, centerY + labelPaint.capCenterOffset(), labelPaint)
            val right = boxWidth - padding
            val valueBaseline = centerY + valuePaint.capCenterOffset()
            if (cell.unit.isNotEmpty()) drawText(cell.unit, right - unitWidths[index] + unitGap, valueBaseline, unitPaint)
            drawText(cell.value, right - unitWidths[index] - valuePaint.measureText(cell.value), valueBaseline, valuePaint)
            top += rowHeight
        }
    }
}

/** One stat as a huge number, with its label under it and the title over it. No panel: a shadow keeps it readable. */
private class BigNumberLayout(
    private val cell: StatCell,
    private val title: String?,
    accent: Rgba,
    kit: LayoutKit,
) : ItemLayout {
    private val unit = kit.unit
    private val valuePaint = shadowed(kit.textPaint(FontId.BEBAS_NEUE, 20f * unit, Rgba.WHITE, tabular = true), unit)
    private val unitPaint = shadowed(kit.textPaint(FontId.BEBAS_NEUE, 7f * unit, Rgba.WHITE), unit)
    private val labelPaint = shadowed(kit.textPaint(FontId.BARLOW_CONDENSED, 3.6f * unit, accent, letterSpacing = 0.14f), unit)
    private val titlePaint = shadowed(kit.textPaint(FontId.BARLOW_CONDENSED, 3.2f * unit, StatsLayout.SOFT_WHITE, letterSpacing = 0.1f), unit)

    private val unitGap = 1.2f * unit
    private val titleRow = if (title != null) 5f * unit else 0f
    private val valueRow = 16f * unit
    private val labelRow = if (cell.label.isNotEmpty()) 5.4f * unit else 0f
    private val valueWidth = valuePaint.measureText(cell.value)
    private val numberWidth = valueWidth + if (cell.unit.isEmpty()) 0f else unitGap + unitPaint.measureText(cell.unit)

    override val boxWidth: Float = max(
        numberWidth,
        max(title?.let(titlePaint::measureText) ?: 0f, labelPaint.measureText(cell.label)),
    ) + 2f * unit
    override val boxHeight: Float = titleRow + valueRow + labelRow

    override fun draw(canvas: Canvas) = canvas.withTranslation(0f, -boxHeight / 2f) {
        title?.let { drawText(it, -titlePaint.measureText(it) / 2f, titleRow / 2f + titlePaint.capCenterOffset(), titlePaint) }
        val baseline = titleRow + valueRow / 2f + valuePaint.capCenterOffset()
        val left = -numberWidth / 2f
        drawText(cell.value, left, baseline, valuePaint)
        if (cell.unit.isNotEmpty()) drawText(cell.unit, left + valueWidth + unitGap, baseline, unitPaint)
        if (cell.label.isNotEmpty()) {
            val labelCenter = titleRow + valueRow + labelRow / 2f
            drawText(cell.label, -labelPaint.measureText(cell.label) / 2f, labelCenter + labelPaint.capCenterOffset(), labelPaint)
        }
    }

    private companion object {
        fun shadowed(paint: TextPaint, unit: Float): TextPaint =
            paint.apply { setShadowLayer(1.2f * unit, 0f, 0.4f * unit, 0x99000000.toInt()) }
    }
}
