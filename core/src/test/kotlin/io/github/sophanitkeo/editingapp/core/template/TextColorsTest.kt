package io.github.sophanitkeo.editingapp.core.template

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.TextOutline
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.TextStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TextColorsTest {
    private val sunset = TextFade(Rgba.rgb(0xFF, 0xD6, 0x00), Rgba.rgb(0xE5, 0x39, 0x35))

    @Test
    fun `a picked color replaces a fade, and nothing else about the style`() {
        val style = TextStyle(sizeFraction = 0.2f, allCaps = true)
        assertEquals(Rgba.WHITE, TextColors.colorOf(style))
        assertNull(TextColors.fadeOf(style))

        val fading = TextColors.inFade(style, sunset)
        assertEquals(style.copy(color = sunset.top, gradient = sunset.bottom), fading)
        assertEquals(sunset, TextColors.fadeOf(fading))
        assertNull(TextColors.colorOf(fading))

        val blue = TextColors.inColor(fading, Rgba.COURT_BLUE)
        assertEquals(style.copy(color = Rgba.COURT_BLUE), blue)
        assertEquals(Rgba.COURT_BLUE, TextColors.colorOf(blue))
    }

    @Test
    fun `an outline stands out from the letters, as wide as it was`() {
        val outlined = TextStyle(outline = TextOutline(color = Rgba.SIGNAL_ORANGE, widthFraction = 0.2f))
        assertEquals(TextOutline(Rgba.BLACK, 0.2f), TextColors.inColor(outlined, Rgba.VOLT).outline)
        assertEquals(TextOutline(Rgba.WHITE, 0.2f), TextColors.inColor(outlined, Rgba.COURT_BLUE).outline)
        assertEquals(TextOutline(Rgba.WHITE, 0.2f), TextColors.inFade(outlined, sunset).outline)
        assertNull(TextColors.inColor(TextStyle(), Rgba.VOLT).outline)

        assertEquals(TextOutline(Rgba.BLACK), TextColors.withOutline(TextStyle(), on = true).outline)
        assertEquals(TextOutline(Rgba.WHITE), TextColors.withOutline(TextStyle(color = Rgba.BLACK), on = true).outline)
        assertEquals(outlined, TextColors.withOutline(outlined, on = true))
        assertNull(TextColors.withOutline(outlined, on = false).outline)
    }

    @Test
    fun `a glow is the color of the letters, and follows it`() {
        val glowing = TextColors.withGlow(TextStyle(color = Rgba.VOLT), on = true)
        assertEquals(TextStyle(color = Rgba.VOLT, glow = Rgba.VOLT), glowing)
        assertEquals(TextStyle(color = Rgba.COURT_BLUE, glow = Rgba.COURT_BLUE), TextColors.inColor(glowing, Rgba.COURT_BLUE))
        assertEquals(sunset.bottom, TextColors.inFade(glowing, sunset).glow)
        assertEquals(sunset.bottom, TextColors.withGlow(TextColors.inFade(TextStyle(), sunset), on = true).glow)
        assertEquals(TextStyle(color = Rgba.VOLT), TextColors.withGlow(glowing, on = false))
        // Without one, picking a color doesn't light it.
        assertNull(TextColors.inColor(TextStyle(), Rgba.VOLT).glow)
    }

    @Test
    fun `a neon sign changes the color of its light and still looks like one`() {
        val pink = TextPresets.apply(TextOverlay("t", 0, SEC, text = "GO"), TextPreset.NEON, animated = true).style
        val light = TextColors.colorOf(pink)!!
        assertEquals(pink.glow, light)
        assertTrue(pink.color.isLight && !light.isLight, "an almost white tube in a strong light")

        val blue = TextColors.inColor(pink, Rgba.COURT_BLUE)
        assertEquals(Rgba.COURT_BLUE, blue.glow)
        assertEquals(Rgba.COURT_BLUE, TextColors.colorOf(blue))
        assertTrue(blue.color.isLight && blue.color.blue > blue.color.red, "still almost white, with a touch of blue")
        assertEquals(pink, TextColors.inColor(blue, light))
        // Switched off, the letters are in the color their light had.
        assertEquals(pink.copy(color = light, glow = null), TextColors.withGlow(pink, on = false))
    }
}
