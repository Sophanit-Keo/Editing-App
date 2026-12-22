package io.github.sophanitkeo.editingapp.core.render

import io.github.sophanitkeo.editingapp.core.model.Animation
import io.github.sophanitkeo.editingapp.core.model.AnimationKind
import io.github.sophanitkeo.editingapp.core.model.Easing
import io.github.sophanitkeo.editingapp.core.model.Keyframe
import io.github.sophanitkeo.editingapp.core.model.LoopAnimation
import io.github.sophanitkeo.editingapp.core.model.LoopKind
import io.github.sophanitkeo.editingapp.core.model.Motion
import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.Transform
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** An overlay as it's drawn at one moment: where it is, how solid, and for text, what its letters and words do. */
data class OverlayPose(
    val transform: Transform,
    /** From 0, invisible, to 1, solid. */
    val opacity: Float = 1f,
    /** For text: the share of its letters that have typed themselves in, from 0, none, to 1, all of them. */
    val reveal: Float = 1f,
    /** For text: where it is in the animations only text has, or null when none is under way. */
    val text: TextPose? = null,
)

/**
 * How video overlays move: where their keyframes put them at a moment, and how their animations change that. An
 * export asks for every frame, so each answer is quick.
 */
object OverlayMotion {
    /** How far a slide travels, as a share of the canvas. */
    const val SLIDE_DISTANCE: Float = 0.15f

    /** How far a spin turns. */
    const val SPIN_DEGREES: Float = 180f

    private const val PULSE_GROWTH = 0.08f
    private const val FLOAT_DISTANCE = 0.02f
    private const val SWING_DEGREES = 8f
    private const val SHAKE_DISTANCE = 0.01f
    private const val SHAKE_DEGREES = 2f

    /** A repeating movement that takes this long or longer needs only one round to be seen. */
    private const val LONG_ROUND_US = 2_000_000L

    /**
     * Where [overlay]'s keyframes put it at [timelineUs], and how solid it is then. Before its first keyframe it holds
     * the first one, after its last it holds the last one; without keyframes it's where its transform puts it.
     */
    fun keyedAt(overlay: OverlayItem, timelineUs: Long): OverlayPose {
        val motion = overlay.motion
        if (motion.keyframes.isEmpty()) return OverlayPose(overlay.transform, motion.opacity.coerceIn(0f, 1f))
        return between(inOrder(motion.keyframes), timelineUs - overlay.startUs)
    }

    /** How [overlay] is drawn at [timelineUs]: where its keyframes put it, changed by its animations. */
    fun poseAt(overlay: OverlayItem, timelineUs: Long): OverlayPose = animate(overlay, timelineUs, keyedAt(overlay, timelineUs))

    /** [keyed], where [overlay]'s keyframes put it at [timelineUs], as its animations change it then. */
    fun animate(overlay: OverlayItem, timelineUs: Long, keyed: OverlayPose): OverlayPose {
        val motion = overlay.motion
        if (motion.enter == null && motion.exit == null && motion.loop == null) return keyed
        val localUs = timelineUs - overlay.startUs
        val lengthUs = (overlay.endUs - overlay.startUs).coerceAtLeast(1)
        val change = Change()
        val (enterUs, exitUs) = fittedLengths(motion, lengthUs)
        val isText = overlay is TextOverlay
        motion.enter?.let { change.animation(it.kind, progress(localUs, enterUs), entering = true, isText = isText) }
        motion.exit?.let { change.animation(it.kind, progress(lengthUs - localUs, exitUs), entering = false, isText = isText) }
        motion.loop?.let { change.loop(it, localUs, isText) }
        val t = keyed.transform
        return OverlayPose(
            transform = t.copy(
                centerX = t.centerX + change.dx,
                centerY = t.centerY + change.dy,
                scale = t.scale * change.scale,
                rotationDegrees = t.rotationDegrees + change.degrees,
            ),
            opacity = (keyed.opacity * change.alpha).coerceIn(0f, 1f),
            reveal = change.reveal,
            text = change.text,
        )
    }

    /**
     * How long the animations in and out last on an overlay [lengthUs] long: as set, unless together they'd take
     * longer than it shows, when both shrink to fit.
     */
    fun fittedLengths(motion: Motion, lengthUs: Long): Pair<Long, Long> {
        val enterUs = motion.enter?.durationUs?.coerceAtLeast(1) ?: 0L
        val exitUs = motion.exit?.durationUs?.coerceAtLeast(1) ?: 0L
        val total = enterUs + exitUs
        if (total <= lengthUs || total == 0L) return enterUs to exitUs
        val share = lengthUs.toDouble() / total
        return (enterUs * share).toLong().coerceAtLeast(1) to (exitUs * share).toLong().coerceAtLeast(1)
    }

    /** The moment on the timeline from which [overlay] is all there: it has come in, and a flickering sign has come on. */
    fun settledAtUs(overlay: OverlayItem): Long {
        val (enterUs, _) = fittedLengths(overlay.motion, overlay.endUs - overlay.startUs)
        val loop = overlay.motion.loop
        val comesOn = overlay is TextOverlay && loop?.kind == LoopKind.FLICKER
        val onUs = if (loop != null && comesOn) (TextMotion.COMING_ON_SHARE * roundUs(loop)).toLong() + 1 else 0L
        return (overlay.startUs + max(enterUs, onUs)).coerceAtMost(overlay.endUs - 1).coerceAtLeast(overlay.startUs)
    }

    /**
     * How long [overlay]'s repeating movement takes to show all it does: two rounds, one if a round is long, or a round
     * for each word when it lights them up in turn. Nothing when it has none.
     */
    fun loopShownUs(overlay: OverlayItem): Long {
        val loop = overlay.motion.loop ?: return 0
        val rounds = when {
            loop.kind == LoopKind.HIGHLIGHT && overlay is TextOverlay -> max(2, TextPieces.words(overlay.text).size)
            loop.kind.periodUs >= LONG_ROUND_US -> 1
            else -> 2
        }
        return rounds * roundUs(loop).toLong()
    }

    private fun roundUs(loop: LoopAnimation): Float =
        loop.kind.periodUs / loop.speed.coerceIn(LoopAnimation.MIN_SPEED, LoopAnimation.MAX_SPEED)

    /** [fraction], from 0 to 1, of the way from one keyframe to the next, as [easing] goes. */
    fun ease(easing: Easing, fraction: Float): Float {
        val f = fraction.coerceIn(0f, 1f)
        return when (easing) {
            Easing.LINEAR -> f
            Easing.EASE_IN -> f * f * f
            Easing.EASE_OUT -> easeOut(f)
            Easing.SMOOTH -> if (f < 0.5f) 4 * f * f * f else 1 - cube(-2 * f + 2) / 2
            Easing.HOLD -> if (f < 1f) 0f else 1f
        }
    }

    private fun between(keys: List<Keyframe>, localUs: Long): OverlayPose {
        val first = keys.first()
        if (localUs <= first.atUs) return first.pose()
        val last = keys.last()
        if (localUs >= last.atUs) return last.pose()
        // keys[low].atUs <= localUs < keys[high].atUs
        var low = 0
        var high = keys.size - 1
        while (high - low > 1) {
            val mid = (low + high) ushr 1
            if (keys[mid].atUs <= localUs) low = mid else high = mid
        }
        val a = keys[low]
        val b = keys[high]
        val t = ease(a.easing, ((localUs - a.atUs).toDouble() / (b.atUs - a.atUs)).toFloat())
        return OverlayPose(lerp(a.transform, b.transform, t), lerp(a.opacity, b.opacity, t).coerceIn(0f, 1f))
    }

    private fun Keyframe.pose(): OverlayPose = OverlayPose(transform, opacity.coerceIn(0f, 1f))

    private fun inOrder(keys: List<Keyframe>): List<Keyframe> {
        for (i in 1 until keys.size) {
            if (keys[i].atUs < keys[i - 1].atUs) return keys.sortedBy { it.atUs }
        }
        return keys
    }

    /** Turns go the short way round: from 170° to -170° is 20°, not 340°. */
    private fun lerp(a: Transform, b: Transform, t: Float): Transform = Transform(
        centerX = lerp(a.centerX, b.centerX, t),
        centerY = lerp(a.centerY, b.centerY, t),
        scale = lerp(a.scale, b.scale, t),
        rotationDegrees = a.rotationDegrees + OverlayPlacement.normalizeDegrees(b.rotationDegrees - a.rotationDegrees) * t,
    )

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    /** How far along an animation [durationUs] long is, [elapsedUs] in, from 0 to 1. */
    private fun progress(elapsedUs: Long, durationUs: Long): Float =
        if (durationUs <= 0) 1f else (elapsedUs.toDouble() / durationUs).toFloat().coerceIn(0f, 1f)

    internal fun easeOut(f: Float): Float = 1 - cube(1 - f)

    private fun cube(x: Float): Float = x * x * x

    /** Grows past the end and settles back: 0 at 0, about 1.1 near 0.6, 1 at 1. */
    internal fun backOut(f: Float): Float {
        val x = f - 1
        return 1 + BACK_C3 * x * x * x + BACK_C1 * x * x
    }

    private const val BACK_C1 = 1.70158f
    private const val BACK_C3 = BACK_C1 + 1

    /** What animations do to an overlay at one moment, gathered: offsets add up, sizes and opacities multiply. */
    private class Change {
        var dx = 0f
        var dy = 0f
        var scale = 1f
        var degrees = 0f
        var alpha = 1f
        var reveal = 1f
        var text: TextPose? = null

        /**
         * An animation in ([entering]) or out, [progress] of the way from nothing to in place: going out, it runs
         * backwards, from in place to nothing.
         */
        fun animation(kind: AnimationKind, progress: Float, entering: Boolean, isText: Boolean) {
            if (progress >= 1f) return
            val eased = easeOut(progress)
            if (kind.textOnly && !isText) {
                alpha *= eased
                return
            }
            val rest = 1 - eased
            // Going in, it comes from behind where it's heading; going out, it carries on past.
            val ahead = if (entering) -1f else 1f
            when (kind) {
                AnimationKind.FADE -> alpha *= eased
                AnimationKind.SLIDE_UP -> slide(0f, -1f, rest * ahead, eased)
                AnimationKind.SLIDE_DOWN -> slide(0f, 1f, rest * ahead, eased)
                AnimationKind.SLIDE_LEFT -> slide(-1f, 0f, rest * ahead, eased)
                AnimationKind.SLIDE_RIGHT -> slide(1f, 0f, rest * ahead, eased)
                AnimationKind.POP -> {
                    scale *= backOut(progress)
                    alpha *= min(1f, progress * 3)
                }
                AnimationKind.ZOOM -> {
                    scale *= 1 + rest
                    alpha *= eased
                }
                AnimationKind.SPIN -> {
                    degrees += SPIN_DEGREES * rest * ahead
                    scale *= eased
                    alpha *= eased
                }
                AnimationKind.TYPEWRITER -> reveal = min(reveal, progress)
                AnimationKind.WIPE, AnimationKind.LETTERS_RISE, AnimationKind.LETTERS_DROP, AnimationKind.LETTERS_POP,
                AnimationKind.LETTERS_FLIP, AnimationKind.LETTERS_SCATTER, AnimationKind.LETTERS_SPREAD,
                AnimationKind.WORDS_RISE, AnimationKind.WORDS_SLAM, AnimationKind.GLITCH,
                -> text = TextMotion.withAnimation(text, kind, progress, entering)
            }
        }

        private fun slide(x: Float, y: Float, travelled: Float, eased: Float) {
            dx += x * travelled * SLIDE_DISTANCE
            dy += y * travelled * SLIDE_DISTANCE
            alpha *= eased
        }

        fun loop(loop: LoopAnimation, localUs: Long, isText: Boolean) {
            val periodUs = roundUs(loop)
            val wholePeriodUs = periodUs.toLong().coerceAtLeast(1)
            val phase = Math.floorMod(localUs, wholePeriodUs).toDouble() / periodUs
            if (loop.kind.textOnly) {
                if (isText) text = TextMotion.withLoop(text, loop.kind, phase.toFloat(), Math.floorDiv(localUs, wholePeriodUs).toInt())
                return
            }
            val wave = sin(2 * PI * phase).toFloat()
            when (loop.kind) {
                LoopKind.PULSE -> scale *= 1 + PULSE_GROWTH * (1 - cos(2 * PI * phase).toFloat()) / 2
                LoopKind.FLOAT -> dy -= FLOAT_DISTANCE * wave
                LoopKind.SWING -> degrees += SWING_DEGREES * wave
                LoopKind.SHAKE -> {
                    dx += SHAKE_DISTANCE * wave
                    degrees += SHAKE_DEGREES * sin(4 * PI * phase).toFloat()
                }
                else -> Unit
            }
        }
    }

    /** The animation kinds that suit [overlay]: for text, first those only text has. */
    fun kindsFor(overlay: OverlayItem): List<AnimationKind> =
        if (overlay is TextOverlay) TEXT_KINDS else AnimationKind.entries.filterNot { it.textOnly }

    /** The movements to repeat that suit [overlay]: for text, first those only text has. */
    fun loopsFor(overlay: OverlayItem): List<LoopKind> =
        if (overlay is TextOverlay) TEXT_LOOPS else LoopKind.entries.filterNot { it.textOnly }

    private val TEXT_KINDS = AnimationKind.entries.sortedByDescending { it.textOnly }
    private val TEXT_LOOPS = LoopKind.entries.sortedByDescending { it.textOnly }

    /** An animation of [kind] lasting as long as was chosen for [previous]; without a choice, the time it usually takes. */
    fun animationOf(kind: AnimationKind, previous: Animation?): Animation =
        Animation(kind, previous?.durationUs?.takeIf { it != previous.kind.usualDurationUs } ?: kind.usualDurationUs)
}
