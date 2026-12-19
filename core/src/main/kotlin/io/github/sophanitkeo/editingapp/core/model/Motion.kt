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

/** A way for an overlay to come in, or to go out. */
@Serializable
enum class AnimationKind {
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

    /** Text types itself in a letter at a time; other overlays fade. */
    TYPEWRITER,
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

/** A movement that repeats for as long as an overlay shows. */
@Serializable
enum class LoopKind(
    /** How long one round takes at speed 1. */
    val periodUs: Long,
) {
    /** Grows a little and shrinks back, like a heartbeat. */
    PULSE(1_000_000L),

    /** Bobs gently up and down. */
    FLOAT(2_000_000L),

    /** Rocks from side to side. */
    SWING(1_200_000L),

    /** Shakes quickly. */
    SHAKE(300_000L),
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
