package io.github.sophanitkeo.editingapp.core.model

import kotlinx.serialization.Serializable

/**
 * How a clip's picture fills the frame: how far it's zoomed in, and which point of it is in the middle. The picture
 * first sits as the canvas fits it; zooming in shows part of it, larger. Zooming and moving never uncover more of the
 * background than the fit already does (see `render.FramingMath`).
 */
@Serializable
data class Framing(
    /** How many times larger than it fits: from [MIN_ZOOM], just as it fits, to [MAX_ZOOM]. */
    val zoom: Float = MIN_ZOOM,
    /** The point of the picture in the middle of the frame, across it: 0 at its left edge, 1 at its right edge. */
    val focusX: Float = CENTER,
    /** The point of the picture in the middle of the frame, down it: 0 at its top edge, 1 at its bottom edge. */
    val focusY: Float = CENTER,
) {
    companion object {
        const val MIN_ZOOM: Float = 1f
        const val MAX_ZOOM: Float = 5f
        const val CENTER: Float = 0.5f

        /** The picture just as the canvas fits it. */
        val NONE: Framing = Framing()
    }
}

/**
 * One keyframe of a clip: the [value] something has at [atUs], a moment of the clip's source. For a video that's a
 * time in its file, like its trim, so keyframes stay with what was filmed when the clip is trimmed, split or sped up;
 * for a photo, the time since it started showing. Between two keyframes the value goes from the first one's to the
 * second one's as the first one's [easing] says.
 */
@Serializable
data class Key<T>(val atUs: Long, val value: T, val easing: Easing = Easing.SMOOTH)

/** The things about a clip that keyframes can change while it plays. */
@Serializable
enum class ClipProperty {
    /** Zoom and pan: see [Framing]. */
    FRAMING,
    LOOK,
    VOLUME,

    /** How fast a video plays: see `render.SpeedRamp`. Photos have none. */
    SPEED,
}

/**
 * A clip's keyframes: a track for each [ClipProperty], each in time order. A track with keyframes decides that
 * property; one without leaves it to the clip's own setting.
 */
@Serializable
data class ClipKeyframes(
    val framing: List<Key<Framing>> = emptyList(),
    val look: List<Key<Look>> = emptyList(),
    /** From 0, silent, to 1, as loud as the clip's sound is. */
    val volume: List<Key<Float>> = emptyList(),
    /** How many times faster than filmed, as `Clip.speed`; a video's only. */
    val speed: List<Key<Float>> = emptyList(),
) {
    val isEmpty: Boolean get() = framing.isEmpty() && look.isEmpty() && volume.isEmpty() && speed.isEmpty()

    /** The times of [property]'s keyframes, in order. */
    fun timesOf(property: ClipProperty): List<Long> = when (property) {
        ClipProperty.FRAMING -> framing.map { it.atUs }
        ClipProperty.LOOK -> look.map { it.atUs }
        ClipProperty.VOLUME -> volume.map { it.atUs }
        ClipProperty.SPEED -> speed.map { it.atUs }
    }

    /** These keyframes [shiftUs] later in the source: for a photo cut in two, the second part's. */
    fun shifted(shiftUs: Long): ClipKeyframes {
        if (shiftUs == 0L || isEmpty) return this
        return ClipKeyframes(
            framing = framing.map { it.copy(atUs = it.atUs + shiftUs) },
            look = look.map { it.copy(atUs = it.atUs + shiftUs) },
            volume = volume.map { it.copy(atUs = it.atUs + shiftUs) },
            speed = speed.map { it.copy(atUs = it.atUs + shiftUs) },
        )
    }

    companion object {
        /** No keyframes: the clip's settings hold all the way through. */
        val NONE: ClipKeyframes = ClipKeyframes()
    }
}
