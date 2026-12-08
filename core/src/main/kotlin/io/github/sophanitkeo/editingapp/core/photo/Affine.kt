package io.github.sophanitkeo.editingapp.core.photo

import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import kotlin.math.max
import kotlin.math.min

/**
 * A flat transform that keeps straight lines straight: (x, y) goes to (a·x + b·y + c, d·x + e·y + f). These are
 * the first two rows of the 3×3 matrix Android's `Matrix` holds.
 */
data class Affine(val a: Float, val b: Float, val c: Float, val d: Float, val e: Float, val f: Float) {

    fun mapX(x: Float, y: Float): Float = a * x + b * y + c

    fun mapY(x: Float, y: Float): Float = d * x + e * y + f

    fun map(point: NormalizedPoint): NormalizedPoint = NormalizedPoint(mapX(point.x, point.y), mapY(point.x, point.y))

    /** The box around where [rect]'s corners go: exactly where it goes under quarter turns, mirroring and scaling. */
    fun mapRect(rect: NormalizedRect): NormalizedRect {
        val xs = floatArrayOf(
            mapX(rect.left, rect.top),
            mapX(rect.right, rect.top),
            mapX(rect.right, rect.bottom),
            mapX(rect.left, rect.bottom),
        )
        val ys = floatArrayOf(
            mapY(rect.left, rect.top),
            mapY(rect.right, rect.top),
            mapY(rect.right, rect.bottom),
            mapY(rect.left, rect.bottom),
        )
        return NormalizedRect(xs.reduce(::min), ys.reduce(::min), xs.reduce(::max), ys.reduce(::max))
    }

    /** This transform, then [next]. */
    fun then(next: Affine): Affine = Affine(
        a = next.a * a + next.b * d,
        b = next.a * b + next.b * e,
        c = next.a * c + next.b * f + next.c,
        d = next.d * a + next.e * d,
        e = next.d * b + next.e * e,
        f = next.d * c + next.e * f + next.f,
    )

    /** The transform that undoes this one. */
    fun inverse(): Affine {
        val det = a * e - b * d
        require(det != 0f) { "A transform that squashes everything flat can't be undone" }
        return Affine(
            a = e / det,
            b = -b / det,
            c = (b * f - e * c) / det,
            d = -d / det,
            e = a / det,
            f = (d * c - a * f) / det,
        )
    }

    /** The nine values of the full 3×3 matrix, row by row, as Android's `Matrix.setValues` takes them. */
    fun toMatrixValues(): FloatArray = floatArrayOf(a, b, c, d, e, f, 0f, 0f, 1f)

    companion object {
        val IDENTITY: Affine = Affine(1f, 0f, 0f, 0f, 1f, 0f)

        fun scale(x: Float, y: Float): Affine = Affine(x, 0f, 0f, 0f, y, 0f)

        fun translate(x: Float, y: Float): Affine = Affine(1f, 0f, x, 0f, 1f, y)

        /** A quarter turn clockwise of the unit square, in normalized coordinates: (x, y) goes to (1 - y, x). */
        val QUARTER_TURN: Affine = Affine(0f, -1f, 1f, 1f, 0f, 0f)

        /** The unit square mirrored left to right: (x, y) goes to (1 - x, y). */
        val MIRROR: Affine = Affine(-1f, 0f, 1f, 0f, 1f, 0f)
    }
}
