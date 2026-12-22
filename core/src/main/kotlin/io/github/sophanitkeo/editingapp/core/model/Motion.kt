package io.github.sophanitkeo.editingapp.core.model

import kotlinx.serialization.Serializable

/** How a value goes from one keyframe to the next. */
@Serializable
enum class Easing {
    /** At an even pace. */
    LINEAR,

    /** Slowly at first, then faster. */
    EASE_IN,

    /** Quickly at first, slowing into the next keyframe. */
    EASE_OUT,

    /** Slowly out of one keyframe and slowly into the next: the most natural motion. */
    SMOOTH,

    /** Stays as it is, then jumps to the next keyframe. */
    HOLD,
}

/**
 * A key moment of a video overlay's motion: where it is and how solid it is, [atUs] after the overlay starts showing.
 * Between two keyframes, the overlay goes from the first to the second as the first one's [easing] says.
 */
@Serializable
data class Keyframe(
    /** Time since the overlay's start. Keyframes outside its time on screen still shape its motion. */
    val atUs: Long,
    val transform: Transform,
    /** From 0, invisible, to 1, solid. */
    val opacity: Float = 1f,
    /** How the overlay goes from here to the next keyframe. */
    val easing: Easing = Easing.SMOOTH,
)

/**
 * A way for an overlay to come in, or to go out. Those that move a text's letters or words on their own are for text
 * only: other overlays fade instead.
 */
@Serializable
enum class AnimationKind(
    val textOnly: Boolean = false,
    /** How long it takes unless its length is changed: longer when letters or words come one after another. */
    val usualDurationUs: Long = Animation.DEFAULT_DURATION_US,
) {
    FADE,

    /** Moves up into place, or up and away. */
    SLIDE_UP,
    SLIDE_DOWN,
    SLIDE_LEFT,
    SLIDE_RIGHT,

    /** Grows from nothing, a little too big, then settles. */
    POP,

    /** Shrinks into place from twice its size, fading in. */
    ZOOM,

    /** Turns half a turn as it grows. */
    SPIN,

    /** Text types itself in a letter at a time. */
    TYPEWRITER(textOnly = true, usualDurationUs = 1_200_000L),

    /** Uncovered from its start to its end, box and all, like a caption on TV. */
    WIPE(textOnly = true),

    /** Letters rise into place one after another. */
    LETTERS_RISE(textOnly = true, usualDurationUs = 900_000L),

    /** Letters fall into place one after another, and bounce. */
    LETTERS_DROP(textOnly = true, usualDurationUs = 1_200_000L),

    /** Letters pop up one after another, like bubbles. */
    LETTERS_POP(textOnly = true, usualDurationUs = 900_000L),

    /** Letters turn over one after another, like a departures board. */
    LETTERS_FLIP(textOnly = true, usualDurationUs = 900_000L),

    /** Letters fly in from all around, turning. */
    LETTERS_SCATTER(textOnly = true, usualDurationUs = 900_000L),

    /** Letters come together from far apart, like a film's title. */
    LETTERS_SPREAD(textOnly = true, usualDurationUs = 1_200_000L),

    /** Words rise into place one after another. */
    WORDS_RISE(textOnly = true, usualDurationUs = 900_000L),

    /** Words slam down one after another, from much larger. */
    WORDS_SLAM(textOnly = true, usualDurationUs = 900_000L),

    /** Breaks up in strips and colors, like a bad signal. */
    GLITCH(textOnly = true),
}

/** How an overlay comes in or goes out: a [kind] of animation taking [durationUs]. */
@Serializable
data class Animation(val kind: AnimationKind, val durationUs: Long = DEFAULT_DURATION_US) {
    companion object {
        const val DEFAULT_DURATION_US: Long = 600_000L
        const val MIN_DURATION_US: Long = 200_000L
        const val MAX_DURATION_US: Long = 3_000_000L
    }
}

/** A movement that repeats for as long as an overlay shows. Some are for text only: other overlays stay still. */
@Serializable
enum class LoopKind(
    /** How long one round takes at speed 1. */
    val periodUs: Long,
    val textOnly: Boolean = false,
) {
    /** Grows a little and shrinks back, like a heartbeat. */
    PULSE(1_000_000L),

    /** Bobs gently up and down. */
    FLOAT(2_000_000L),

    /** Rocks from side to side. */
    SWING(1_200_000L),

    /** Shakes quickly. */
    SHAKE(300_000L),

    /** A wave runs through the letters. */
    WAVE(1_600_000L, textOnly = true),

    /** Letters jump one after another, then rest. */
    HOP(2_000_000L, textOnly = true),

    /** Letters wobble in small steps, as if drawn by hand frame by frame. */
    JIGGLE(1_000_000L, textOnly = true),

    /** Words light up one after another, each for one round. */
    HIGHLIGHT(450_000L, textOnly = true),

    /** A band of light crosses the text, then rests. */
    SHIMMER(2_400_000L, textOnly = true),

    /** The colors of the rainbow run through the text. */
    RAINBOW(3_000_000L, textOnly = true),

    /** Flickers like a neon sign, now and then in a single letter. */
    FLICKER(3_000_000L, textOnly = true),

    /** Breaks up for a moment in strips and colors, like a bad signal, then rests. */
    GLITCH(2_000_000L, textOnly = true),
}

/** A [kind] of movement repeating while an overlay shows, [speed] times as fast as usual. */
@Serializable
data class LoopAnimation(val kind: LoopKind, val speed: Float = 1f) {
    companion object {
        const val MIN_SPEED: Float = 0.25f
        const val MAX_SPEED: Float = 4f
    }
}

/**
 * How a video overlay moves and fades while it shows: keyframes, an animation in, an animation out and one that
 * repeats. Photos don't use it.
 */
@Serializable
data class Motion(
    /** In time order. With none, the overlay stays where its transform puts it, at [opacity]. */
    val keyframes: List<Keyframe> = emptyList(),
    /** How solid the overlay is when no keyframes say: from 0, invisible, to 1, solid. */
    val opacity: Float = 1f,
    val enter: Animation? = null,
    val exit: Animation? = null,
    val loop: LoopAnimation? = null,
) {
    val hasKeyframes: Boolean get() = keyframes.isNotEmpty()

    /**
     * The motion of an overlay whose timing changes from [oldStartUs]–[oldEndUs] to [startUs]–[endUs]. An overlay moved
     * as a whole takes its keyframes along; when its length changes, as when an end is dragged, they stay where they
     * are in the video, so the part that still shows moves as before.
     */
    fun retimed(oldStartUs: Long, oldEndUs: Long, startUs: Long, endUs: Long): Motion {
        if (keyframes.isEmpty() || oldEndUs - oldStartUs == endUs - startUs) return this
        val shiftUs = oldStartUs - startUs
        if (shiftUs == 0L) return this
        return copy(keyframes = keyframes.map { it.copy(atUs = it.atUs + shiftUs) })
    }

    companion object {
        /** Still and solid: no keyframes, no animations. */
        val NONE: Motion = Motion()
    }
}
