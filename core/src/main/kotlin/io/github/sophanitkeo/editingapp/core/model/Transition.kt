package io.github.sophanitkeo.editingapp.core.model

import kotlinx.serialization.Serializable

/**
 * How a transition hands one clip over to the next. Each plays out on the clips themselves, around the cut: the
 * clip that ends goes out with it, and the next one comes in the same way. The clips don't overlap, so the
 * timeline stays as long as it was and everything placed on it stays where it was.
 */
@Serializable
enum class TransitionType {
    /** Dips to black and back. */
    FADE,

    /** A burst of white, like a camera flash. */
    FLASH,

    /** Punches into the picture and out of the next one, with a zoom blur. */
    ZOOM,

    /** A fast pan: the picture flies out sideways and the next one flies in. */
    WHIP,

    /** Turns a full circle, with a motion blur. */
    SPIN,

    /** Blurs out of focus and back into focus. */
    BLUR,
}

/**
 * A transition from a clip into the next one, centered on the cut between them: half of [durationUs] at the end of
 * the first clip and half at the start of the next. Short clips shorten it, so that it fits.
 */
@Serializable
data class Transition(
    val type: TransitionType,
    val durationUs: Long = DEFAULT_DURATION_US,
) {
    /** This transition with its length within the limits. */
    fun clamped(): Transition = copy(durationUs = durationUs.coerceIn(MIN_DURATION_US, MAX_DURATION_US))

    companion object {
        const val DEFAULT_DURATION_US: Long = 500_000L
        const val MIN_DURATION_US: Long = 200_000L
        const val MAX_DURATION_US: Long = 2_000_000L
    }
}
