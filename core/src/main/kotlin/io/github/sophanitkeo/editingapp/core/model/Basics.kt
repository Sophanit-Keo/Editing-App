package io.github.sophanitkeo.editingapp.core.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlin.math.roundToLong

/**
 * All media times in the core are microseconds stored in a [Long], the same unit Media3 uses.
 * Names end in `Us` (for example `startUs`) to make the unit obvious.
 */
object Time {
    const val US_PER_MS: Long = 1_000L
    const val US_PER_SECOND: Long = 1_000_000L

    fun secondsToUs(seconds: Double): Long = (seconds * US_PER_SECOND).roundToLong()

    fun msToUs(ms: Long): Long = ms * US_PER_MS

    fun usToSeconds(us: Long): Double = us.toDouble() / US_PER_SECOND
}

/** Sports the app has dedicated templates and defaults for. Any other sport uses [OTHER]. */
@Serializable
enum class Sport { RUNNING, CYCLING, TENNIS, OTHER }

/**
 * A 32-bit ARGB color. Stored in project files as a readable `#AARRGGBB` string.
 */
@Serializable(with = RgbaSerializer::class)
@JvmInline
value class Rgba(val argb: Int) {
    val alpha: Int get() = (argb ushr 24) and 0xFF
    val red: Int get() = (argb shr 16) and 0xFF
    val green: Int get() = (argb shr 8) and 0xFF
    val blue: Int get() = argb and 0xFF

    /** Whether dark marks read better than light ones on it. */
    val isLight: Boolean get() = 0.2126f * red + 0.7152f * green + 0.0722f * blue > 150f

    fun withAlpha(alpha: Int): Rgba = Rgba((argb and 0x00FFFFFF) or ((alpha and 0xFF) shl 24))

    fun toHex(): String = "#%08X".format(argb)

    override fun toString(): String = toHex()

    companion object {
        val WHITE = Rgba(0xFFFFFFFF.toInt())
        val BLACK = Rgba(0xFF000000.toInt())
        val TRANSPARENT = Rgba(0)

        /** The app's accent color: a bright "volt" green. */
        val VOLT = rgb(0xC8, 0xF5, 0x42)
        val SIGNAL_ORANGE = rgb(0xFF, 0x6B, 0x2C)
        val COURT_BLUE = rgb(0x1E, 0x6F, 0xD9)
        val NIGHT = rgb(0x0E, 0x11, 0x16)

        fun argb(alpha: Int, red: Int, green: Int, blue: Int): Rgba = Rgba(
            ((alpha and 0xFF) shl 24) or ((red and 0xFF) shl 16) or ((green and 0xFF) shl 8) or (blue and 0xFF),
        )

        fun rgb(red: Int, green: Int, blue: Int): Rgba = argb(0xFF, red, green, blue)

        /** Parses `#RRGGBB` or `#AARRGGBB` (the leading `#` is optional). */
        fun parse(text: String): Rgba {
            val hex = text.trim().removePrefix("#")
            require(hex.length == 6 || hex.length == 8) { "Expected #RRGGBB or #AARRGGBB but was '$text'" }
            val value = hex.toLongOrNull(16) ?: throw IllegalArgumentException("Not a hex color: '$text'")
            return if (hex.length == 6) Rgba((0xFF000000 or value).toInt()) else Rgba(value.toInt())
        }
    }
}

internal object RgbaSerializer : KSerializer<Rgba> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("Rgba", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: Rgba) = encoder.encodeString(value.toHex())

    override fun deserialize(decoder: Decoder): Rgba = try {
        Rgba.parse(decoder.decodeString())
    } catch (e: IllegalArgumentException) {
        throw SerializationException(e.message, e)
    }
}

/** An integer size in pixels. */
data class Size(val width: Int, val height: Int) {
    val aspectRatio: Float get() = if (height == 0) 0f else width.toFloat() / height
}

/** A rectangle in floating-point coordinates (pixels or normalized, depending on use). */
data class RectF(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
}
