package io.github.sophanitkeo.editingapp.core.render

import io.github.sophanitkeo.editingapp.core.model.Transform
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Keeps overlays where they can be seen, and helps fingers place them neatly. */
object OverlayPlacement {
    const val MIN_SCALE: Float = 0.2f
    const val MAX_SCALE: Float = 5f

    /** Space kept between a new overlay and the canvas edges, as a fraction of the canvas's short edge. */
    const val MARGIN: Float = 0.04f

    /** How close, in degrees, a turn must come to a quarter turn to snap to it. */
    const val ROTATION_SNAP_DEGREES: Float = 4f

    /**
     * [transform] with its center moved, if needed, so the whole overlay is on the canvas with [margin] to spare. An
     * overlay too big for that is centered.
     *
     * @param width the overlay's width before scaling and turning, as a fraction of the canvas width.
     * @param height the same for the height.
     * @param aspect the canvas's width divided by its height.
     */
    fun keepInside(transform: Transform, width: Float, height: Float, aspect: Float, margin: Float = MARGIN): Transform {
        if (aspect <= 0f) return transform
        // Measured in canvas heights, so that turning works on true proportions.
        val w = width * aspect * transform.scale
        val h = height * transform.scale
        val radians = Math.toRadians(transform.rotationDegrees.toDouble())
        val c = abs(cos(radians)).toFloat()
        val s = abs(sin(radians)).toFloat()
        val boxWidth = (w * c + h * s) / aspect
        val boxHeight = w * s + h * c
        val shortEdge = min(aspect, 1f)
        val marginX = margin * shortEdge / aspect
        val marginY = margin * shortEdge
        return transform.copy(
            centerX = within(transform.centerX, boxWidth / 2f + marginX),
            centerY = within(transform.centerY, boxHeight / 2f + marginY),
        )
    }

    /** [transform] with the center on the canvas, the scale within limits and the turn between -180° and 180°. */
    fun clamp(transform: Transform): Transform = transform.copy(
        centerX = transform.centerX.coerceIn(0f, 1f),
        centerY = transform.centerY.coerceIn(0f, 1f),
        scale = transform.scale.coerceIn(MIN_SCALE, MAX_SCALE),
        rotationDegrees = normalizeDegrees(transform.rotationDegrees),
    )

    /**
     * [transform] with one of the overlay's corners pulled by a finger: it grows and shrinks as the finger goes away
     * from its middle and back, and turns round its middle with the finger. The finger went from ([fromX], [fromY]) to
     * ([toX], [toY]), measured from the overlay's middle, in pixels. Its middle stays where it is.
     */
    fun pulled(transform: Transform, fromX: Float, fromY: Float, toX: Float, toY: Float): Transform {
        val from = hypot(fromX, fromY)
        val to = hypot(toX, toY)
        // On the very middle there's no corner to pull, and no direction to turn to.
        if (from < 1f || to < 1f) return transform
        val turned = Math.toDegrees((atan2(toY, toX) - atan2(fromY, fromX)).toDouble()).toFloat()
        return transform.copy(
            scale = (transform.scale * to / from).coerceIn(MIN_SCALE, MAX_SCALE),
            rotationDegrees = normalizeDegrees(transform.rotationDegrees + turned),
        )
    }

    /** [degrees] snapped to the nearest quarter turn when it's within [ROTATION_SNAP_DEGREES] of one. */
    fun snapRotation(degrees: Float): Float {
        val normalized = normalizeDegrees(degrees)
        val quarter = (normalized / 90f).roundToInt() * 90f
        return if (abs(normalized - quarter) <= ROTATION_SNAP_DEGREES) normalizeDegrees(quarter) else normalized
    }

    /** [value] snapped to the middle of the canvas, 0.5, when it's within [tolerance] of it. */
    fun snapToMiddle(value: Float, tolerance: Float): Float = if (abs(value - 0.5f) <= tolerance) 0.5f else value

    /** The same turn, between -180° (exclusive) and 180° (inclusive). */
    fun normalizeDegrees(degrees: Float): Float {
        var d = degrees % 360f
        if (d > 180f) d -= 360f
        if (d <= -180f) d += 360f
        return d
    }

    private fun within(center: Float, half: Float): Float = if (half >= 0.5f) 0.5f else center.coerceIn(half, 1f - half)
}
