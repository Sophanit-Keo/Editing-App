package io.github.sophanitkeo.editingapp.core.template

import io.github.sophanitkeo.editingapp.core.model.Animation
import io.github.sophanitkeo.editingapp.core.model.AnimationKind
import io.github.sophanitkeo.editingapp.core.model.FontId
import io.github.sophanitkeo.editingapp.core.model.LoopAnimation
import io.github.sophanitkeo.editingapp.core.model.LoopKind
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.TextBox
import io.github.sophanitkeo.editingapp.core.model.TextOutline
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.TextStyle

/** A ready-made look for a text: its font, colors and edges, and on videos the animations that go with them. */
enum class TextPreset(
    internal val style: TextStyle,
    internal val enter: Animation? = null,
    internal val loop: LoopAnimation? = null,
    internal val exit: Animation? = null,
) {
    /** How a new text looks: white with a soft shadow, and still. */
    PLAIN(TextStyle()),

    /** Heavy white words that slam down one by one. */
    SLAM(
        TextStyle(font = FontId.ANTON, outline = TextOutline(widthFraction = 0.08f), allCaps = true),
        enter = usual(AnimationKind.WORDS_SLAM),
        exit = quickFade(),
    ),

    /** A pink neon sign that flickers. */
    NEON(
        TextStyle(
            font = FontId.BARLOW_CONDENSED,
            color = TextColors.tube(NEON_PINK),
            glow = NEON_PINK,
            shadow = false,
            letterSpacing = 0.04f,
        ),
        loop = LoopAnimation(LoopKind.FLICKER),
        exit = quickFade(),
    ),

    /** The app's own bright green, with light passing over it. */
    VOLT(
        TextStyle(font = FontId.ANTON, color = Rgba.VOLT, allCaps = true, letterSpacing = 0.02f),
        enter = usual(AnimationKind.LETTERS_RISE),
        loop = LoopAnimation(LoopKind.SHIMMER),
        exit = quickFade(),
    ),

    /** Amber letters turning over on a dark board, as for departures. */
    FLIP_BOARD(
        TextStyle(
            font = FontId.TEKO,
            color = Rgba.rgb(0xFF, 0xC8, 0x3D),
            shadow = false,
            box = TextBox(color = Rgba.rgb(0x14, 0x17, 0x1C), cornerFraction = 0.12f),
            allCaps = true,
            letterSpacing = 0.1f,
        ),
        enter = usual(AnimationKind.LETTERS_FLIP),
        exit = usual(AnimationKind.LETTERS_FLIP),
    ),

    /** White on a blue bar that's wiped in, like a caption on TV. */
    BROADCAST(
        TextStyle(
            font = FontId.OSWALD,
            shadow = false,
            box = TextBox(color = Rgba.COURT_BLUE, cornerFraction = 0f),
            allCaps = true,
            letterSpacing = 0.02f,
        ),
        enter = usual(AnimationKind.WIPE),
        exit = usual(AnimationKind.WIPE),
    ),

    /** Gold with light passing over it. */
    GOLD(
        TextStyle(
            font = FontId.ANTON,
            color = TextFade.GOLD.top,
            gradient = TextFade.GOLD.bottom,
            outline = TextOutline(color = Rgba.rgb(0x4A, 0x2E, 0x00), widthFraction = 0.06f),
            allCaps = true,
            letterSpacing = 0.02f,
        ),
        enter = usual(AnimationKind.ZOOM),
        loop = LoopAnimation(LoopKind.SHIMMER),
        exit = quickFade(),
    ),

    /** Letters rising like flames, from red to yellow. */
    FIRE(
        TextStyle(
            font = FontId.BEBAS_NEUE,
            color = TextFade.FIRE.top,
            gradient = TextFade.FIRE.bottom,
            glow = Rgba.rgb(0xFF, 0x6A, 0x13),
            shadow = false,
            allCaps = true,
            letterSpacing = 0.02f,
        ),
        enter = usual(AnimationKind.LETTERS_RISE),
        loop = LoopAnimation(LoopKind.WAVE, speed = 1.5f),
        exit = quickFade(),
    ),

    /** White letters that break up like a bad signal. */
    GLITCH(
        TextStyle(font = FontId.OSWALD, shadow = false, allCaps = true, letterSpacing = 0.04f),
        enter = usual(AnimationKind.GLITCH),
        loop = LoopAnimation(LoopKind.GLITCH),
        exit = usual(AnimationKind.GLITCH),
    ),

    /** Yellow with a thick black edge, popping up and wobbling like a cartoon. */
    COMIC(
        TextStyle(
            font = FontId.ANTON,
            color = Rgba.rgb(0xFF, 0xD9, 0x1A),
            outline = TextOutline(widthFraction = 0.16f),
            shadow = false,
            allCaps = true,
            letterSpacing = 0.03f,
        ),
        enter = usual(AnimationKind.LETTERS_POP),
        loop = LoopAnimation(LoopKind.JIGGLE),
        exit = Animation(AnimationKind.POP, QUICK_US),
    ),

    /** White captions whose words light up one after another. */
    CAPTIONS(
        TextStyle(font = FontId.BARLOW_CONDENSED, outline = TextOutline(widthFraction = 0.12f), shadow = false),
        enter = Animation(AnimationKind.WORDS_RISE, 600_000L),
        loop = LoopAnimation(LoopKind.HIGHLIGHT),
        exit = quickFade(),
    ),

    /** Typed in a letter at a time on a dark strip. */
    TYPEWRITER(
        TextStyle(
            font = FontId.BARLOW_CONDENSED,
            color = Rgba.rgb(0xF6, 0xF1, 0xE4),
            shadow = false,
            box = TextBox(color = Rgba.BLACK.withAlpha(0xCC), cornerFraction = 0.06f),
            letterSpacing = 0.06f,
        ),
        enter = usual(AnimationKind.TYPEWRITER),
        exit = quickFade(),
    ),

    /** Widely spaced white capitals coming together, like a film's title. */
    CINEMATIC(
        TextStyle(font = FontId.OSWALD, allCaps = true, letterSpacing = 0.2f),
        enter = Animation(AnimationKind.LETTERS_SPREAD, 1_800_000L),
        exit = usual(AnimationKind.FADE),
    ),

    /** All colors running through letters that pop up one by one. */
    RAINBOW(
        TextStyle(
            font = FontId.ANTON,
            color = TextFade.SUNSET.top,
            gradient = TextFade.SUNSET.bottom,
            outline = TextOutline(color = Rgba.WHITE, widthFraction = 0.1f),
            allCaps = true,
            letterSpacing = 0.03f,
        ),
        enter = usual(AnimationKind.LETTERS_POP),
        loop = LoopAnimation(LoopKind.RAINBOW),
        exit = quickFade(),
    ),

    /** Pale blue shards that fly together. */
    ICE(
        TextStyle(
            font = FontId.BEBAS_NEUE,
            color = TextFade.ICE.top,
            gradient = TextFade.ICE.bottom,
            glow = Rgba.rgb(0x5C, 0xCB, 0xFF),
            shadow = false,
            allCaps = true,
            letterSpacing = 0.04f,
        ),
        enter = usual(AnimationKind.LETTERS_SCATTER),
        exit = usual(AnimationKind.LETTERS_SCATTER),
    ),

    /** Orange letters that drop in, then hop in turn. */
    BOUNCE(
        TextStyle(
            font = FontId.BEBAS_NEUE,
            color = Rgba.SIGNAL_ORANGE,
            outline = TextOutline(color = Rgba.WHITE, widthFraction = 0.1f),
            allCaps = true,
            letterSpacing = 0.03f,
        ),
        enter = usual(AnimationKind.LETTERS_DROP),
        loop = LoopAnimation(LoopKind.HOP),
        exit = quickFade(),
    ),
}

private val NEON_PINK = Rgba.rgb(0xFF, 0x2F, 0xC8)

private const val QUICK_US = 300_000L

private fun usual(kind: AnimationKind) = Animation(kind, kind.usualDurationUs)

private fun quickFade() = Animation(AnimationKind.FADE, QUICK_US)

/** Gives texts ready-made looks. */
object TextPresets {
    /**
     * [text] looking as [preset] says: its style, and with [animated], as on videos, its animations in and out and the
     * movement it repeats. Its words, size and alignment stay, and so does where, when and how solid it shows.
     */
    fun apply(text: TextOverlay, preset: TextPreset, animated: Boolean): TextOverlay {
        val style = preset.style.copy(sizeFraction = text.style.sizeFraction, align = text.style.align)
        val motion = if (animated) {
            text.motion.copy(enter = preset.enter, exit = preset.exit, loop = preset.loop)
        } else {
            text.motion
        }
        return text.copy(style = style, motion = motion)
    }

    /** The preset [text] looks like in every way, or null once anything about its look was changed. */
    fun presetOf(text: TextOverlay, animated: Boolean): TextPreset? =
        TextPreset.entries.firstOrNull { apply(text, it, animated) == text }
}
