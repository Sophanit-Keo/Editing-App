package io.github.sophanitkeo.editingapp.core.render

import io.github.sophanitkeo.editingapp.core.model.AnimationKind
import io.github.sophanitkeo.editingapp.core.model.LoopKind
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Where a text is, at one moment, in the animations only text has: those that move its letters or words on their own,
 * break it up or light it. [TextMotion] says what that does to it.
 */
data class TextPose(
    /** The animation in or out it's partway through, or null when it's in place. */
    val animation: AnimationKind? = null,
    /** How far along that is, from 0, nothing shows, to 1, in place. Going out, it runs from 1 to 0. */
    val progress: Float = 1f,
    val entering: Boolean = true,
    /** The movement it repeats, or null when it has none or it's resting between two rounds. */
    val loop: LoopKind? = null,
    /** How far through its round the loop is, from 0 to 1. */
    val phase: Float = 0f,
    /** How many rounds came before this one. */
    val round: Int = 0,
)

/** What an animation does to one letter or word at one moment. One can be used again and again: see [TextMotion.letter]. */
class PieceChange {
    /** How far right and down it's moved, in text sizes. */
    var dx: Float = 0f
    var dy: Float = 0f

    /** How wide and tall it is, next to its usual size, around its middle. */
    var scaleX: Float = 1f
    var scaleY: Float = 1f

    /** How far it's turned clockwise around its middle. */
    var degrees: Float = 0f

    /** From 0, invisible, to 1, solid. */
    var alpha: Float = 1f

    /** Whether it's lit up: drawn in a color that stands out from the rest of the text. */
    var lit: Boolean = false

    val isVisible: Boolean get() = alpha >= FAINTEST && scaleX > 0f && scaleY > 0f

    /** Whether it's in place, as large and solid as usual, lit up or not. */
    val isInPlace: Boolean
        get() = dx == 0f && dy == 0f && scaleX == 1f && scaleY == 1f && degrees == 0f && alpha == 1f

    fun reset() {
        dx = 0f
        dy = 0f
        scaleX = 1f
        scaleY = 1f
        degrees = 0f
        alpha = 1f
        lit = false
    }

    private companion object {
        /** Fainter than this, a color of 256 steps comes out as none at all. */
        const val FAINTEST = 0.5f / 255
    }
}

/** A text broken up as by a bad signal: a red and a cyan copy behind it, and strips of it out of line. */
data class Glitch(
    /** How far right the red copy is, and how far left the cyan one, in text sizes. */
    val split: Float,
    val strips: List<GlitchStrip>,
    /** From 0, invisible, to 1, solid. */
    val alpha: Float,
)

/** A strip across a text, from [top] to [bottom] in shares of its height, moved [dx] text sizes to the right. */
data class GlitchStrip(val top: Float, val bottom: Float, val dx: Float)

/**
 * What the animations only text has do to it: to each letter and word on its own, or to the text as a whole. An
 * export asks for every letter of every frame, so nothing is worked out twice and little is allocated.
 */
object TextMotion {
    /** The least part of an animation's time that one letter or word takes; with many, they overlap more. */
    private const val LEAST_SHARE = 0.3f
    private const val OVERLAP = 0.25f

    /** Scattered letters are all on their way at once, for the most part. */
    private const val SCATTER_SHARE = 0.65f

    private const val RISE = 0.6f
    private const val DROP = 1.2f
    private const val WORD_RISE = 0.5f
    private const val SPREAD = 0.6f
    private const val SCATTER_NEAR = 1.5f
    private const val SCATTER_FAR = 3f
    private const val SCATTER_DEGREES = 90f

    /** Turning by this much each time spreads any number of directions evenly around. */
    private const val GOLDEN_DEGREES = 137.508f

    /** How much larger a word is when it starts to slam down, and when in its time it lands. */
    private const val SLAM = 1.4f
    private const val SLAM_LANDS = 0.6f
    private const val SLAM_DENT = 0.08f

    private const val WAVE_HEIGHT = 0.12f

    /** How long a wave is, in text sizes. */
    private const val WAVE_LENGTH = 4f
    private const val HOP_HEIGHT = 0.35f
    private const val JIGGLE_STEPS = 8
    private const val JIGGLE_DISTANCE = 0.03f
    private const val JIGGLE_DEGREES = 5f
    private const val HIGHLIGHT_GROWTH = 0.08f
    private const val HIGHLIGHT_RISE = 0.25f

    /** The part of a round letters hop in, light crosses the text in, and a glitch lasts. The rest is rest. */
    private const val HOP_SHARE = 0.8f
    private const val SHIMMER_SHARE = 0.6f
    private const val GLITCH_SHARE = 0.25f

    /** A glitch changes this many times as it comes or goes, and in one round of a loop. */
    private const val GLITCH_STEPS = 8
    private const val GLITCH_ROUND_STEPS = 24
    private const val GLITCH_SPLIT = 0.12f
    private const val GLITCH_SHIFT = 0.5f
    private const val GLITCH_STRIPS = 3
    private const val GLITCH_LOOP_STRENGTH = 0.6f

    /** How solid a glitching text is at each step from nothing to in place. */
    private val GLITCH_ALPHAS = floatArrayOf(0f, 0.6f, 0.2f, 1f, 0.5f, 1f, 1f, 1f)

    private const val FLICKER_STEPS = 30

    /** How bright a neon sign is in its first steps: coming on, and at the start of each later round. */
    private val COMING_ON = floatArrayOf(0f, 0.7f, 0.1f, 0.1f, 0.9f, 0.3f)
    private val BUZZING = floatArrayOf(0.5f, 1f, 0.4f)

    /** The part of its first round that a neon sign takes to come on. */
    internal val COMING_ON_SHARE: Float = COMING_ON.size.toFloat() / FLICKER_STEPS

    /** How bright one loose letter of it is, from this step on. */
    private val LOOSE = floatArrayOf(0.3f, 0.9f, 0.2f, 0.2f, 1f, 0.35f)
    private const val LOOSE_FROM = 15

    /** The box behind a text is there by this part of the animation that brings its letters in. */
    private const val BOX_SHARE = 0.3f

    /** Whether [pose] moves letters on their own. */
    fun movesLetters(pose: TextPose): Boolean = when (pose.animation) {
        AnimationKind.LETTERS_RISE, AnimationKind.LETTERS_DROP, AnimationKind.LETTERS_POP, AnimationKind.LETTERS_FLIP,
        AnimationKind.LETTERS_SCATTER, AnimationKind.LETTERS_SPREAD,
        -> true
        else -> false
    } || when (pose.loop) {
        LoopKind.WAVE, LoopKind.HOP, LoopKind.JIGGLE, LoopKind.FLICKER -> true
        else -> false
    }

    /** Whether [pose] moves words on their own, or lights them up. */
    fun movesWords(pose: TextPose): Boolean =
        pose.animation == AnimationKind.WORDS_RISE || pose.animation == AnimationKind.WORDS_SLAM ||
            pose.loop == LoopKind.HIGHLIGHT

    /**
     * Sets [out] to what [pose] does to letter [index] of [count]. Its middle is [x] text sizes to the right of the
     * whole text's middle.
     */
    fun letter(pose: TextPose, index: Int, count: Int, x: Float, out: PieceChange) {
        out.reset()
        pose.animation?.let { kind ->
            val progress = pieceProgress(pose.progress, pose.entering, index, count)
            when (kind) {
                AnimationKind.LETTERS_RISE -> rise(progress, pose.entering, RISE, out)
                AnimationKind.LETTERS_DROP -> if (pose.entering) {
                    out.dy = -DROP * (1 - bounceOut(progress))
                    out.alpha = min(1f, progress * 6)
                } else {
                    // Out, it falls on down.
                    out.dy = DROP * (1 - progress) * (1 - progress)
                    out.alpha = min(1f, progress * 2)
                }
                AnimationKind.LETTERS_POP -> {
                    out.scaleX = OverlayMotion.backOut(progress)
                    out.scaleY = out.scaleX
                    out.alpha = min(1f, progress * 3)
                }
                AnimationKind.LETTERS_FLIP -> {
                    out.scaleY = sin(OverlayMotion.easeOut(progress) * PI / 2).toFloat()
                    out.alpha = min(1f, progress * 6)
                }
                AnimationKind.LETTERS_SCATTER ->
                    scatter(pieceProgress(pose.progress, pose.entering, index, count, SCATTER_SHARE), index, out)
                AnimationKind.LETTERS_SPREAD -> {
                    // All at once: they stay in line as they come together.
                    val rest = 1 - OverlayMotion.easeOut(pose.progress)
                    out.dx = x * SPREAD * rest
                    out.alpha = 1 - rest
                }
                else -> Unit
            }
        }
        when (pose.loop) {
            LoopKind.WAVE -> out.dy -= WAVE_HEIGHT * sin(2 * PI * (pose.phase - x / WAVE_LENGTH)).toFloat()
            LoopKind.HOP -> {
                val hop = pieceProgress(pose.phase / HOP_SHARE, true, index, count)
                out.dy -= HOP_HEIGHT * 4 * hop * (1 - hop)
            }
            LoopKind.JIGGLE -> {
                val step = (pose.phase * JIGGLE_STEPS).roundToInt()
                out.dx += JIGGLE_DISTANCE * random(index, step, 1)
                out.dy += JIGGLE_DISTANCE * random(index, step, 2)
                out.degrees += JIGGLE_DEGREES * random(index, step, 3)
            }
            LoopKind.FLICKER -> out.alpha *= brightness(pose, index, count)
            else -> Unit
        }
    }

    /** Sets [out] to what [pose] does to word [index] of [count], letters and all. */
    fun word(pose: TextPose, index: Int, count: Int, out: PieceChange) {
        out.reset()
        when (pose.animation) {
            AnimationKind.WORDS_RISE ->
                rise(pieceProgress(pose.progress, pose.entering, index, count), pose.entering, WORD_RISE, out)
            AnimationKind.WORDS_SLAM -> slam(pieceProgress(pose.progress, pose.entering, index, count), pose.entering, out)
            else -> Unit
        }
        if (pose.loop == LoopKind.HIGHLIGHT && count > 0) {
            // The word lit up grows a little, as the one before it shrinks back.
            val lit = Math.floorMod(pose.round, count)
            val turn = OverlayMotion.easeOut(min(1f, pose.phase / HIGHLIGHT_RISE))
            val grown = when {
                index == lit -> turn
                index == Math.floorMod(pose.round - 1, count) && pose.round > 0 -> 1 - turn
                else -> 0f
            }
            out.lit = index == lit
            out.scaleX *= 1 + HIGHLIGHT_GROWTH * grown
            out.scaleY *= 1 + HIGHLIGHT_GROWTH * grown
        }
    }

    /** How solid the box behind the text is, from 0 to 1, while its letters or words come and go. */
    fun boxAlpha(pose: TextPose): Float = when {
        pose.animation == null || pose.animation == AnimationKind.WIPE -> 1f
        pose.animation == AnimationKind.GLITCH -> glitch(pose)?.alpha ?: 1f
        else -> min(1f, pose.progress / BOX_SHARE)
    }

    /**
     * The part of the text's width that a wipe shows, from 0, where a line of it starts, to 1, where it ends. Null for
     * all of it. In and out, the edge goes the way the text reads.
     */
    fun wiped(pose: TextPose): ClosedFloatingPointRange<Float>? {
        if (pose.animation != AnimationKind.WIPE) return null
        val edge = ((1 - cos(PI * pose.progress)) / 2).toFloat()
        return if (pose.entering) 0f..edge else (1 - edge)..1f
    }

    /** How far across the text the band of light is, from 0, about to come in, to 1, gone past; null for no light. */
    fun shimmer(pose: TextPose): Float? =
        if (pose.loop == LoopKind.SHIMMER) (pose.phase / SHIMMER_SHARE).coerceIn(0f, 1f) else null

    /** How far the colors of the rainbow have run on, in rounds; null when they don't. */
    fun rainbow(pose: TextPose): Float? = if (pose.loop == LoopKind.RAINBOW) pose.phase else null

    /** How the text is broken up, or null when it's whole. */
    fun glitch(pose: TextPose): Glitch? {
        val strength: Float
        val alpha: Float
        val step: Int
        if (pose.animation == AnimationKind.GLITCH) {
            step = (pose.progress * GLITCH_STEPS).roundToInt().coerceIn(0, GLITCH_STEPS)
            strength = 1 - pose.progress
            alpha = GLITCH_ALPHAS.getOrElse(step) { 1f }
        } else if (pose.loop == LoopKind.GLITCH) {
            // Each round differs a little from the one before.
            step = (pose.phase * GLITCH_ROUND_STEPS).roundToInt() + pose.round * GLITCH_ROUND_STEPS
            strength = GLITCH_LOOP_STRENGTH
            alpha = 1f
        } else {
            return null
        }
        if (strength <= 0f) return null
        val strips = List(GLITCH_STRIPS) { strip ->
            val top = (random(strip, step, 4) + 1) / 2 * 0.85f
            val height = 0.08f + 0.12f * abs(random(strip, step, 5))
            GlitchStrip(top, min(1f, top + height), GLITCH_SHIFT * strength * random(strip, step, 6))
        }
        return Glitch(split = GLITCH_SPLIT * strength * (0.5f + 0.5f * abs(random(0, step, 7))), strips = strips, alpha = alpha)
    }

    /**
     * [pose] with [kind] repeating too, [phase] of the way through a round after [round] others. Unchanged while the
     * loop rests. Loops that move in steps stay as they are for a few frames, which then needn't be drawn again.
     */
    internal fun withLoop(pose: TextPose?, kind: LoopKind, phase: Float, round: Int): TextPose? {
        val at = when (kind) {
            LoopKind.HOP -> phase.takeIf { it < HOP_SHARE }
            LoopKind.SHIMMER -> phase.takeIf { it < SHIMMER_SHARE }
            LoopKind.GLITCH -> stepped(phase, GLITCH_ROUND_STEPS).takeIf { it < GLITCH_SHARE }
            LoopKind.JIGGLE -> stepped(phase, JIGGLE_STEPS)
            LoopKind.FLICKER -> stepped(phase, FLICKER_STEPS).takeIf { isFlickering((it * FLICKER_STEPS).roundToInt(), round) }
            else -> phase
        } ?: return pose
        return (pose ?: TextPose()).copy(loop = kind, phase = at, round = round)
    }

    /** [pose] partway through animation [kind]: [progress] of the way to being in place. */
    internal fun withAnimation(pose: TextPose?, kind: AnimationKind, progress: Float, entering: Boolean): TextPose {
        val at = if (kind == AnimationKind.GLITCH) stepped(progress, GLITCH_STEPS) else progress
        return (pose ?: TextPose()).copy(animation = kind, progress = at, entering = entering)
    }

    /**
     * How far along letter or word [index] of [count] is when the whole animation is [progress] of the way: they start
     * one after another, the first first, and the last is done when the animation is. Out, the first leaves first. Each
     * takes at least [leastShare] of the time.
     */
    internal fun pieceProgress(
        progress: Float,
        entering: Boolean,
        index: Int,
        count: Int,
        leastShare: Float = LEAST_SHARE,
    ): Float {
        if (count <= 1) return progress.coerceIn(0f, 1f)
        val share = max(leastShare, 1 / (1 + OVERLAP * (count - 1)))
        val starts = index.toFloat() / (count - 1) * (1 - share)
        return if (entering) {
            ((progress - starts) / share).coerceIn(0f, 1f)
        } else {
            1 - ((1 - progress - starts) / share).coerceIn(0f, 1f)
        }
    }

    /** In, up into place; out, up and away. */
    private fun rise(progress: Float, entering: Boolean, distance: Float, out: PieceChange) {
        val rest = 1 - OverlayMotion.easeOut(progress)
        out.dy = if (entering) distance * rest else -distance * rest
        out.alpha = 1 - rest
    }

    private fun scatter(progress: Float, index: Int, out: PieceChange) {
        val rest = 1 - OverlayMotion.easeOut(progress)
        if (rest <= 0f) return
        val direction = Math.toRadians((index * GOLDEN_DEGREES).toDouble())
        val distance = SCATTER_NEAR + (SCATTER_FAR - SCATTER_NEAR) * (random(index, 0, 8) + 1) / 2
        out.dx = distance * rest * cos(direction).toFloat()
        out.dy = distance * rest * sin(direction).toFloat()
        out.degrees = SCATTER_DEGREES * rest * random(index, 0, 9)
        out.alpha = 1 - rest
    }

    /** In, it comes down faster and faster, and gives a little as it lands; out, it grows and fades. */
    private fun slam(progress: Float, entering: Boolean, out: PieceChange) {
        val fall = min(1f, progress / SLAM_LANDS)
        out.scaleX = if (entering) {
            val landed = ((progress - SLAM_LANDS) / (1 - SLAM_LANDS)).coerceIn(0f, 1f)
            if (landed > 0f) 1 - SLAM_DENT * 4 * landed * (1 - landed) * (1 - landed) else 1 + SLAM * (1 - fall * fall)
        } else {
            1 + SLAM * (1 - OverlayMotion.easeOut(progress))
        }
        out.scaleY = out.scaleX
        out.alpha = if (entering) fall * fall else OverlayMotion.easeOut(progress)
    }

    /** How bright letter [index] of a neon sign's [count] is: the sign flickers as one, then a loose letter does. */
    private fun brightness(pose: TextPose, index: Int, count: Int): Float {
        val step = (pose.phase * FLICKER_STEPS).roundToInt()
        val sign = if (pose.round == 0) COMING_ON else BUZZING
        if (step < sign.size) return sign[step]
        val loose = step - LOOSE_FROM
        if (loose !in LOOSE.indices || count == 0) return 1f
        return if (index == looseLetter(pose.round, count)) LOOSE[loose] else 1f
    }

    private fun isFlickering(step: Int, round: Int): Boolean =
        step < (if (round == 0) COMING_ON else BUZZING).size || step - LOOSE_FROM in LOOSE.indices

    private fun looseLetter(round: Int, count: Int): Int = ((random(round, 0, 10) + 1) / 2 * count).toInt().coerceAtMost(count - 1)

    /** [value], from 0 to 1, rounded down to a whole number of [steps]. */
    private fun stepped(value: Float, steps: Int): Float = (value * steps).toInt().toFloat() / steps

    /** Falls to 1 and bounces off it three times, lower each time. */
    private fun bounceOut(f: Float): Float {
        val k = 7.5625f
        val d = 2.75f
        return when {
            f < 1 / d -> k * f * f
            f < 2 / d -> k * (f - 1.5f / d) * (f - 1.5f / d) + 0.75f
            f < 2.5f / d -> k * (f - 2.25f / d) * (f - 2.25f / d) + 0.9375f
            f < 1f -> k * (f - 2.625f / d) * (f - 2.625f / d) + 0.984375f
            else -> 1f
        }
    }

    /** A number from -1 to 1 that looks picked at random, always the same for the same [a], [b] and [use]. */
    private fun random(a: Int, b: Int, use: Int): Float {
        var h = a * 374_761_393 + b * 668_265_263 + use * 1_442_695_041
        h = (h xor (h ushr 13)) * 1_274_126_177
        h = h xor (h ushr 16)
        return (h and 0xFFFF) / 32_767.5f - 1f
    }
}
