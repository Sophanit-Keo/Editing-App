package io.github.sophanitkeo.editingapp.render

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.core.graphics.withTranslation
import io.github.sophanitkeo.editingapp.core.activity.TrackPoint
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.RouteOverlay
import io.github.sophanitkeo.editingapp.core.model.RouteStyle
import io.github.sophanitkeo.editingapp.core.render.RouteFrame

/**
 * A watch activity's line: its route seen from above, or its elevation profile with the ground under it shaded. The
 * line is drawn in the overlay's color, the part already covered in its accent, up to a dot where the athlete is. A
 * dark edge keeps it readable over bright and busy footage alike.
 */
internal class RouteLayout private constructor(
    private val style: RouteStyle,
    /** x, y pairs, 0..1 across the line's box, y pointing down. */
    private val points: FloatArray,
    aspect: Float,
    /** How many points, from the first, are behind the athlete. */
    private val reached: Int,
    private val marker: TrackPoint?,
    color: Rgba,
    accent: Rgba,
    kit: LayoutKit,
) : ItemLayout {
    private val unit = kit.unit
    private val lineWidth = LINE_WIDTH * unit
    private val margin = MARGIN * unit
    private val lineBoxWidth: Float
    private val lineBoxHeight: Float

    init {
        when (style) {
            RouteStyle.MAP -> if (aspect >= 1f) {
                lineBoxWidth = MAP_SIZE * unit
                lineBoxHeight = lineBoxWidth / aspect
            } else {
                lineBoxHeight = MAP_SIZE * unit
                lineBoxWidth = lineBoxHeight * aspect
            }
            RouteStyle.ELEVATION -> {
                lineBoxWidth = PROFILE_WIDTH * unit
                lineBoxHeight = lineBoxWidth / aspect
            }
        }
    }

    override val boxWidth: Float = lineBoxWidth + 2 * margin
    override val boxHeight: Float = lineBoxHeight + 2 * margin

    /** The profile's line keeps clear of the bottom, so there's always some ground under it. */
    private val lineHeight = if (style == RouteStyle.ELEVATION) lineBoxHeight * (1f - GROUND) else lineBoxHeight

    private val edgePaint = strokePaint(EDGE, lineWidth + 2 * EDGE_WIDTH * unit)
    private val linePaint = strokePaint(color, lineWidth)
    private val reachedPaint = strokePaint(accent, lineWidth)
    private val groundPaint = kit.fillPaint(color.withAlpha(GROUND_ALPHA))
    private val reachedGroundPaint = kit.fillPaint(accent.withAlpha(REACHED_GROUND_ALPHA))
    private val markerEdgePaint = kit.fillPaint(EDGE)
    private val markerPaint = kit.fillPaint(accent)
    private val markerRingPaint = strokePaint(color, MARKER_RING * unit)
    private val guidePaint = strokePaint(accent.withAlpha(GUIDE_ALPHA), GUIDE_WIDTH * unit)
    private val startPaint = kit.fillPaint(color)

    private val pointCount = points.size / 2
    private val line = linePath(pointCount, null)
    private val reachedLine = if (reached > 0 || marker != null) linePath(reached.coerceAtMost(pointCount), marker) else null

    override fun draw(canvas: Canvas) = canvas.withTranslation(-lineBoxWidth / 2f, -lineBoxHeight / 2f) {
        if (pointCount == 0) return@withTranslation
        if (style == RouteStyle.ELEVATION) {
            drawPath(groundUnder(line, lastX = px(pointCount - 1)), groundPaint)
            reachedLine?.let { reachedPath ->
                val lastX = marker?.let { px(it) } ?: px(reached.coerceAtMost(pointCount) - 1)
                drawPath(groundUnder(reachedPath, lastX), reachedGroundPaint)
            }
        }
        drawPath(line, edgePaint)
        drawPath(line, linePaint)
        if (style == RouteStyle.MAP) {
            // Where it started, so a loop reads as one.
            drawCircle(px(0), py(0), START_RADIUS * unit + EDGE_WIDTH * unit, markerEdgePaint)
            drawCircle(px(0), py(0), START_RADIUS * unit, startPaint)
        }
        reachedLine?.let { drawPath(it, reachedPaint) }
        marker?.let { point ->
            val x = px(point)
            val y = py(point)
            if (style == RouteStyle.ELEVATION) drawLine(x, y, x, lineBoxHeight, guidePaint)
            drawCircle(x, y, (MARKER_RADIUS + EDGE_WIDTH) * unit, markerEdgePaint)
            drawCircle(x, y, MARKER_RADIUS * unit, markerPaint)
            drawCircle(x, y, MARKER_RADIUS * unit, markerRingPaint)
        }
    }

    private fun px(index: Int): Float = points[index * 2] * lineBoxWidth

    private fun py(index: Int): Float = points[index * 2 + 1] * lineHeight

    private fun px(point: TrackPoint): Float = point.x * lineBoxWidth

    private fun py(point: TrackPoint): Float = point.y * lineHeight

    /** The line through the first [count] points, then on to [end] when there is one. */
    private fun linePath(count: Int, end: TrackPoint?): Path = Path().apply {
        for (i in 0 until count) if (i == 0) moveTo(px(i), py(i)) else lineTo(px(i), py(i))
        if (end != null) {
            if (count == 0) moveTo(px(end), py(end)) else lineTo(px(end), py(end))
        }
    }

    /** [line] closed down to the bottom of the box: the ground under the profile, from its start to [lastX]. */
    private fun groundUnder(line: Path, lastX: Float): Path = Path(line).apply {
        lineTo(lastX, lineBoxHeight)
        lineTo(px(0), lineBoxHeight)
        close()
    }

    private fun strokePaint(color: Rgba, width: Float): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = width
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        this.color = color.argb
    }

    companion object {
        /**
         * Null when there's nothing to draw: the project's activity has no such line, or none is linked, and no
         * placeholders are wanted. In the editor a stand-in line is drawn faded, so the overlay can be found and edited.
         */
        fun of(route: RouteOverlay, frame: RouteFrame?, kit: LayoutKit): ItemLayout? {
            if (frame != null) {
                val shape = frame.shape
                return RouteLayout(
                    route.style, shape.points, shape.aspect, frame.reached, frame.marker, route.color, route.accent, kit,
                )
            }
            if (!kit.target.placeholders) return null
            val (points, aspect) = when (route.style) {
                RouteStyle.MAP -> PLACEHOLDER_ROUTE to PLACEHOLDER_ROUTE_ASPECT
                RouteStyle.ELEVATION -> PLACEHOLDER_PROFILE to PLACEHOLDER_PROFILE_ASPECT
            }
            return FadedLayout(RouteLayout(route.style, points, aspect, 0, null, route.color, route.accent, kit), kit.unit)
        }

        /** The longer side of a route seen from above. */
        private const val MAP_SIZE = 30f
        private const val PROFILE_WIDTH = 62f
        private const val LINE_WIDTH = 0.9f
        private const val EDGE_WIDTH = 0.45f
        private const val MARGIN = 2.6f
        private const val MARKER_RADIUS = 1.5f
        private const val MARKER_RING = 0.45f
        private const val START_RADIUS = 0.9f
        private const val GUIDE_WIDTH = 0.3f

        /** The share of a profile's box under its lowest point. */
        private const val GROUND = 0.14f
        private const val GROUND_ALPHA = 0x40
        private const val REACHED_GROUND_ALPHA = 0x59
        private const val GUIDE_ALPHA = 0xB3
        private val EDGE = Rgba.NIGHT.withAlpha(0x73)

        /** A made-up loop, for a route with no activity to show yet. */
        internal val PLACEHOLDER_ROUTE = floatArrayOf(
            0.08f, 0.56f, 0.16f, 0.26f, 0.38f, 0.08f, 0.6f, 0.16f, 0.78f, 0.04f, 0.96f, 0.3f,
            0.88f, 0.62f, 0.66f, 0.7f, 0.56f, 0.94f, 0.3f, 0.96f, 0.12f, 0.8f, 0.08f, 0.56f,
        )
        internal const val PLACEHOLDER_ROUTE_ASPECT = 1.25f

        /** A made-up climb, for an elevation profile with no activity to show yet. */
        private val PLACEHOLDER_PROFILE = floatArrayOf(
            0f, 0.86f, 0.1f, 0.7f, 0.2f, 0.76f, 0.32f, 0.44f, 0.45f, 0.18f,
            0.55f, 0.3f, 0.68f, 0.12f, 0.8f, 0.5f, 0.9f, 0.62f, 1f, 0.82f,
        )
        private const val PLACEHOLDER_PROFILE_ASPECT = 3f
    }
}
