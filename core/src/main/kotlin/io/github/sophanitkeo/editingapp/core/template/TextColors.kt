package io.github.sophanitkeo.editingapp.core.template

import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.TextOutline
import io.github.sophanitkeo.editingapp.core.model.TextStyle

/** Two colors a text fades between, from [top] at the top of its letters to [bottom] at their bottom. */
data class TextFade(val top: Rgba, val bottom: Rgba) {
    companion object {
        val GOLD = TextFade(Rgba.rgb(0xFF, 0xF1, 0xB8), Rgba.rgb(0xDF, 0x9A, 0x16))
        val SILVER = TextFade(Rgba.WHITE, Rgba.rgb(0x8F, 0x9D, 0xAC))
        val FIRE = TextFade(Rgba.rgb(0xFF, 0xE4, 0x5C), Rgba.rgb(0xFF, 0x3B, 0x1F))
        val SUNSET = TextFade(Rgba.rgb(0xFF, 0x5A, 0x8A), Rgba.rgb(0xFF, 0xB5, 0x2E))
        val ICE = TextFade(Rgba.WHITE, Rgba.rgb(0x4F, 0xC3, 0xFF))
        val OCEAN = TextFade(Rgba.rgb(0x6C, 0xF5, 0xE0), Rgba.COURT_BLUE)
        val LIME = TextFade(Rgba.rgb(0xEC, 0xFF, 0x7A), Rgba.rgb(0x1F, 0xC4, 0x5C))
        val VIOLET = TextFade(Rgba.rgb(0xFF, 0x8A, 0xE2), Rgba.rgb(0x7B, 0x4D, 0xFF))
    }
}

/** Colors a text as picked, and keeps the colors around its letters going with that. */
object TextColors {
    /** How much of its light's color a neon tube shows itself: next to nothing, it's almost white. */
    private const val TUBE_TINT = 0.09f

    /**
     * [style] in one [color]. An outline turns dark or light, whichever stands out, and a glow takes on the color.
     * Letters that look like neon tubes stay that way: the color is that of their light.
     */
    fun inColor(style: TextStyle, color: Rgba): TextStyle = style.copy(
        color = if (isNeon(style)) tube(color) else color,
        gradient = null,
        glow = style.glow?.let { color },
        outline = style.outline?.copy(color = outlineFor(color)),
    )

    /** [style] fading from one color to another. A glow takes on the lower one, as if it came from there. */
    fun inFade(style: TextStyle, fade: TextFade): TextStyle = style.copy(
        color = fade.top,
        gradient = fade.bottom,
        glow = style.glow?.let { fade.bottom },
        outline = style.outline?.copy(color = outlineFor(fade.bottom)),
    )

    /** The one color [style] is in, or null when it fades between two. */
    fun colorOf(style: TextStyle): Rgba? = when {
        style.gradient != null -> null
        isNeon(style) -> style.glow
        else -> style.color
    }

    /** The colors [style] fades between, or null when it's in one color. */
    fun fadeOf(style: TextStyle): TextFade? = style.gradient?.let { TextFade(style.color, it) }

    /** [style] with an outline that stands out from the letters, or without one. */
    fun withOutline(style: TextStyle, on: Boolean): TextStyle =
        style.copy(outline = if (on) style.outline ?: TextOutline(color = outlineFor(style.gradient ?: colorOf(style) ?: style.color)) else null)

    /** [style] with a glow in the color of the letters, or without one: what was a neon tube is then in its light's color. */
    fun withGlow(style: TextStyle, on: Boolean): TextStyle = when {
        on -> style.copy(glow = style.glow ?: style.gradient ?: style.color)
        else -> style.copy(color = if (isNeon(style)) style.glow ?: style.color else style.color, glow = null)
    }

    /** What a neon tube that shines in [light] looks like itself: almost white. */
    internal fun tube(light: Rgba): Rgba = Rgba.argb(
        light.alpha,
        toWhite(light.red),
        toWhite(light.green),
        toWhite(light.blue),
    )

    private fun toWhite(channel: Int): Int = 255 - ((255 - channel) * TUBE_TINT).toInt()

    private fun isNeon(style: TextStyle): Boolean =
        style.gradient == null && style.glow?.let { style.color == tube(it) } == true

    private fun outlineFor(color: Rgba): Rgba = if (color.isLight) Rgba.BLACK else Rgba.WHITE
}
