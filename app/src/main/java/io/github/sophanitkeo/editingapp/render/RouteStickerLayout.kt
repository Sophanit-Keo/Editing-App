package io.github.sophanitkeo.editingapp.render

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.core.graphics.withTranslation
import io.github.sophanitkeo.editingapp.core.activity.TrackPoint
import io.github.sophanitkeo.editingapp.core.model.FontId
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.RouteStickerOverlay
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.StatField
import io.github.sophanitkeo.editingapp.core.model.StatType
import io.github.sophanitkeo.editingapp.core.render.RouteFrame
import io.github.sophanitkeo.editingapp.core.sports.StatFormatter
import kotlin.math.max

/**
 * A route sticker, as running apps share an activity: the route's outline in a thin line, and its stats in a row
 * under it, each value over its name, all in one color with nothing behind them. On a canvas that allows it, a soft
 * shadow keeps light colors readable on bright photos.
 *
 * In a replay the route draws itself: the way covered so far, up to a dot where the athlete is. Each stat keeps the
 * room its total takes, so the row stays still while the numbers count up.
 */
internal class RouteStickerLayout private constructor(
    /** The route's x, y pairs, 0..1 across its box with y pointing down, or null for stats alone. */
    private val points: FloatArray?,
    aspect: Float,
    /** How many of the points, from the first, are drawn. */
    private val reached: Int,
    private val marker: TrackPoint?,
    private val cells: List<StatCell>,
    /** How wide each cell is at least: as wide as it is with the totals. */
    minCellWidths: List<Float>,
    color: Rgba,
    kit: LayoutKit,
) : ItemLayout {
    private val unit = kit.unit
    private val margin = MARGIN * unit
    private val routeWidth: Float
    private val routeHeight: Float

    init {
        when {
            points == null -> {
                routeWidth = 0f
                routeHeight = 0f
            }
            aspect >= 1f -> {
                routeWidth = ROUTE_SIZE * unit
                routeHeight = routeWidth / aspect
            }
            else -> {
                routeHeight = ROUTE_SIZE * unit
                routeWidth = routeHeight * aspect
            }
        }
    }

    private val shadow = kit.target.shadows && color.isLight
    private val valuePaint = kit.textPaint(FontId.BARLOW_CONDENSED, VALUE_SIZE * unit, color, tabular = true).shadowed()
    private val unitPaint = kit.textPaint(FontId.BARLOW_CONDENSED, UNIT_SIZE * unit, color).shadowed()
    private val labelPaint = kit.textPaint(FontId.BARLOW_CONDENSED, LABEL_SIZE * unit, color.withAlpha(LABEL_ALPHA), letterSpacing = 0.04f).shadowed()
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = LINE_WIDTH * unit
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        this.color = color.argb
    }.shadowed()
    private val dotPaint = kit.fillPaint(color).shadowed()

    private val unitGap = UNIT_GAP * unit
    private val valueWidths = cells.map { cell ->
        valuePaint.measureText(cell.value) + if (cell.unit.isEmpty()) 0f else unitGap + unitPaint.measureText(cell.unit)
    }
    private val cellWidths = cells.indices.map { i ->
        max(max(valueWidths[i], labelPaint.measureText(cells[i].label)), minCellWidths.getOrElse(i) { 0f })
    }
    private val rowWidth = if (cells.isEmpty()) 0f else cellWidths.sum() + (cells.size - 1) * CELL_GAP * unit
    private val rowHeight = if (cells.isEmpty()) 0f else (VALUE_ROW + LABEL_ROW) * unit
    private val gap = if (points != null && cells.isNotEmpty()) GAP * unit else 0f

    override val boxWidth: Float = max(routeWidth, rowWidth) + 2 * margin
    override val boxHeight: Float = routeHeight + gap + rowHeight + 2 * margin

    private val route: Path? = points?.let { linePath(it) }

    override fun draw(canvas: Canvas) = canvas.withTranslation(-boxWidth / 2f, -boxHeight / 2f) {
        val routeLeft = (boxWidth - routeWidth) / 2f
        route?.let { path ->
            withTranslation(routeLeft, margin) {
                drawPath(path, linePaint)
                marker?.let { drawCircle(it.x * routeWidth, it.y * routeHeight, DOT_RADIUS * unit, dotPaint) }
            }
        }
        val top = margin + routeHeight + gap
        val valueBaseline = top + VALUE_ROW * unit / 2f + valuePaint.capCenterOffset()
        val labelBaseline = top + VALUE_ROW * unit + LABEL_ROW * unit / 2f + labelPaint.capCenterOffset()
        var x = (boxWidth - rowWidth) / 2f
        cells.forEachIndexed { i, cell ->
            val middle = x + cellWidths[i] / 2f
            val left = middle - valueWidths[i] / 2f
            drawText(cell.value, left, valueBaseline, valuePaint)
            if (cell.unit.isNotEmpty()) drawText(cell.unit, left + valuePaint.measureText(cell.value) + unitGap, valueBaseline, unitPaint)
            drawText(cell.label, middle - labelPaint.measureText(cell.label) / 2f, labelBaseline, labelPaint)
            x += cellWidths[i] + CELL_GAP * unit
        }
    }

    /** The route through the first [reached] points, on to [marker] when the athlete is between two. */
    private fun linePath(points: FloatArray): Path = Path().apply {
        val count = reached.coerceIn(0, points.size / 2)
        for (i in 0 until count) {
            val x = points[i * 2] * routeWidth
            val y = points[i * 2 + 1] * routeHeight
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        marker?.let { if (count == 0) moveTo(it.x * routeWidth, it.y * routeHeight) else lineTo(it.x * routeWidth, it.y * routeHeight) }
    }

    private fun <P : Paint> P.shadowed(): P = apply {
        if (shadow) setShadowLayer(SHADOW_RADIUS * unit, 0f, SHADOW_DROP * unit, SHADOW)
    }

    companion object {
        /**
         * [sticker] with the route in [frame] and the stats [shown], or the sticker's own. Without a route to draw, a
         * stand-in route is drawn faded where placeholders are wanted, and the stats alone elsewhere; null when there's
         * nothing at all.
         */
        fun of(
            sticker: RouteStickerOverlay,
            frame: RouteFrame?,
            shown: List<StatField>?,
            sport: Sport,
            strings: OverlayStrings,
            kit: LayoutKit,
        ): ItemLayout? {
            val formatter = StatFormatter(sticker.units, sport, kit.locale)
            val finals = sticker.fields.take(RouteStickerOverlay.MAX_FIELDS)
            val cells = (shown ?: finals).take(RouteStickerOverlay.MAX_FIELDS).map { cellOf(it, formatter, strings) }
            // Room for the totals, which counting stats end at.
            val minWidths = if (shown == null) emptyList() else measureCells(finals.map { cellOf(it, formatter, strings) }, kit)
            if (frame != null) {
                val shape = frame.shape
                return RouteStickerLayout(shape.points, shape.aspect, frame.reached, frame.marker, cells, minWidths, sticker.color, kit)
            }
            if (kit.target.placeholders) {
                val points = RouteLayout.PLACEHOLDER_ROUTE
                val layout = RouteStickerLayout(points, RouteLayout.PLACEHOLDER_ROUTE_ASPECT, points.size / 2, null, cells, minWidths, sticker.color, kit)
                return FadedLayout(layout, kit.unit)
            }
            if (cells.isEmpty()) return null
            return RouteStickerLayout(null, 1f, 0, null, cells, minWidths, sticker.color, kit)
        }

        private fun cellOf(field: StatField, formatter: StatFormatter, strings: OverlayStrings): StatCell {
            val shown = formatter.format(field)
            val label = field.label?.takeIf { it.isNotBlank() } ?: if (field.stat == StatType.CUSTOM) "" else strings.stat(field.stat)
            return StatCell(label.trim(), shown.value, shown.unit)
        }

        /** How wide each of [cells] is, as a sticker lays it out. */
        private fun measureCells(cells: List<StatCell>, kit: LayoutKit): List<Float> {
            val layout = RouteStickerLayout(null, 1f, 0, null, cells, emptyList(), Rgba.WHITE, kit)
            return layout.cellWidths
        }

        /** The longer side of the route. */
        private const val ROUTE_SIZE = 34f
        private const val LINE_WIDTH = 0.8f
        private const val DOT_RADIUS = 1.4f
        private const val MARGIN = 1.6f

        /** Between the route and the stats. */
        private const val GAP = 5f
        private const val VALUE_SIZE = 6.6f
        private const val UNIT_SIZE = 3.2f
        private const val LABEL_SIZE = 2.9f
        private const val UNIT_GAP = 0.6f
        private const val VALUE_ROW = 7f
        private const val LABEL_ROW = 3.8f
        private const val CELL_GAP = 5.5f
        private const val LABEL_ALPHA = 0xCC
        private const val SHADOW_RADIUS = 1.1f
        private const val SHADOW_DROP = 0.25f
        private val SHADOW = Rgba.BLACK.withAlpha(0x59).argb
    }
}
