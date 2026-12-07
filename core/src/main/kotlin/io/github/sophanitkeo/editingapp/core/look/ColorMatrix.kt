package io.github.sophanitkeo.editingapp.core.look

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A 4x5 color matrix laid out like Android's `android.graphics.ColorMatrix`: four rows (R, G, B, A)
 * of five values. The fifth value in each row is an offset in the 0..255 range:
 *
 * ```
 * R' = m[0]*R + m[1]*G + m[2]*B + m[3]*A + m[4]
 * G' = m[5]*R + ...
 * ```
 *
 * The same matrix drives the photo editor (as an Android color filter) and video (converted with
 * [toMedia3RgbMatrix]), so a look matches across both. Immutable.
 */
class ColorMatrix private constructor(private val m: FloatArray) {

    init {
        require(m.size == SIZE) { "A color matrix has $SIZE values but got ${m.size}" }
    }

    operator fun get(index: Int): Float = m[index]

    /** A copy of the 20 values, ready for `android.graphics.ColorMatrix(FloatArray)`. */
    fun toFloatArray(): FloatArray = m.copyOf()

    /** The matrix that applies this one first, then [next]. */
    fun then(next: ColorMatrix): ColorMatrix = multiply(next, this)

    /**
     * Blends toward [target] by [t] (0 = this, 1 = target). Color matrices are affine, so this
     * equals blending the two output colors, which makes it exact for a filter's "intensity".
     */
    fun lerp(target: ColorMatrix, t: Float): ColorMatrix =
        ColorMatrix(FloatArray(SIZE) { i -> m[i] + (target.m[i] - m[i]) * t })

    /** Applies the matrix to one ARGB pixel, clamping each channel to 0..255. */
    fun apply(argb: Int): Int {
        val a = ((argb ushr 24) and 0xFF).toFloat()
        val r = ((argb shr 16) and 0xFF).toFloat()
        val g = ((argb shr 8) and 0xFF).toFloat()
        val b = (argb and 0xFF).toFloat()
        fun channel(row: Int): Int {
            val o = row * 5
            return (m[o] * r + m[o + 1] * g + m[o + 2] * b + m[o + 3] * a + m[o + 4]).roundToInt().coerceIn(0, 255)
        }
        return (channel(3) shl 24) or (channel(0) shl 16) or (channel(1) shl 8) or channel(2)
    }

    fun isIdentity(tolerance: Float = 1e-6f): Boolean = approxEquals(IDENTITY, tolerance)

    fun approxEquals(other: ColorMatrix, tolerance: Float = 1e-5f): Boolean =
        (0 until SIZE).all { abs(m[it] - other.m[it]) <= tolerance }

    /**
     * The same transform as a 4x4 column-major matrix on normalized (0..1) colors, the form Media3's
     * `RgbMatrix` effect returns. Media3 multiplies it with `vec4(r, g, b, 1)`, so the fourth column
     * holds the offsets; alpha passes through unchanged.
     */
    fun toMedia3RgbMatrix(): FloatArray {
        val out = FloatArray(16)
        for (row in 0..2) {
            for (col in 0..2) out[col * 4 + row] = m[row * 5 + col]
            // The alpha coefficient multiplies alpha, which is 1 for video frames, so it acts as an offset too.
            out[12 + row] = m[row * 5 + 4] / 255f + m[row * 5 + 3]
        }
        out[15] = 1f
        return out
    }

    override fun equals(other: Any?): Boolean = other is ColorMatrix && m.contentEquals(other.m)

    override fun hashCode(): Int = m.contentHashCode()

    override fun toString(): String = m.joinToString(prefix = "ColorMatrix[", postfix = "]")

    companion object {
        private const val SIZE = 20

        /** Rec. 709 luma weights, as used by Android's `ColorMatrix.setSaturation`. */
        private const val LUMA_R = 0.213f
        private const val LUMA_G = 0.715f
        private const val LUMA_B = 0.072f

        val IDENTITY: ColorMatrix = scale(1f, 1f, 1f)

        fun of(vararg values: Float): ColorMatrix = ColorMatrix(values.copyOf())

        /** Multiplies each channel. */
        fun scale(r: Float, g: Float, b: Float): ColorMatrix = ColorMatrix(
            floatArrayOf(
                r, 0f, 0f, 0f, 0f,
                0f, g, 0f, 0f, 0f,
                0f, 0f, b, 0f, 0f,
                0f, 0f, 0f, 1f, 0f,
            ),
        )

        /** Adds to each channel, in 0..255 units. */
        fun offset(r: Float, g: Float, b: Float): ColorMatrix = ColorMatrix(
            floatArrayOf(
                1f, 0f, 0f, 0f, r,
                0f, 1f, 0f, 0f, g,
                0f, 0f, 1f, 0f, b,
                0f, 0f, 0f, 1f, 0f,
            ),
        )

        /** 0 = grayscale, 1 = unchanged, above 1 = more saturated. */
        fun saturation(s: Float): ColorMatrix {
            val inv = 1f - s
            val r = LUMA_R * inv
            val g = LUMA_G * inv
            val b = LUMA_B * inv
            return ColorMatrix(
                floatArrayOf(
                    r + s, g, b, 0f, 0f,
                    r, g + s, b, 0f, 0f,
                    r, g, b + s, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            )
        }

        /** Scales distance from mid-gray: 1 = unchanged, above 1 = punchier, below 1 = flatter. */
        fun contrast(c: Float): ColorMatrix {
            val t = 128f * (1f - c)
            return ColorMatrix(
                floatArrayOf(
                    c, 0f, 0f, 0f, t,
                    0f, c, 0f, 0f, t,
                    0f, 0f, c, 0f, t,
                    0f, 0f, 0f, 1f, 0f,
                ),
            )
        }

        /** `a × b`: the transform that applies [b] first, then [a]. */
        private fun multiply(a: ColorMatrix, b: ColorMatrix): ColorMatrix {
            val out = FloatArray(SIZE)
            for (row in 0..3) {
                for (col in 0..4) {
                    var sum = if (col == 4) a.m[row * 5 + 4] else 0f
                    for (k in 0..3) sum += a.m[row * 5 + k] * b.m[k * 5 + col]
                    out[row * 5 + col] = sum
                }
            }
            return ColorMatrix(out)
        }
    }
}
