package io.github.sophanitkeo.editingapp.core.model

import kotlinx.serialization.Serializable

/** Built-in color presets. The color math for each lives in `look.LookMatrix`. */
@Serializable
enum class FilterId {
    NONE,
    VIVID,
    STADIUM_LIGHTS,
    GOLDEN_HOUR,
    DAWN_RUN,
    CLAY_COURT,
    GRASS_COURT,
    NIGHT_RIDE,
    MONO_GRIT,
    MATTE,
    FINISH_LINE,
}

/**
 * Manual color adjustments. Every slider is centered on 0 ("no change"), except [vignette] which goes from 0 to 1.
 */
@Serializable
data class Adjustments(
    /** -1..1 */
    val brightness: Float = 0f,
    /** -1..1 */
    val contrast: Float = 0f,
    /** -1 (black and white) .. 1 (double saturation) */
    val saturation: Float = 0f,
    /** -1 (cool) .. 1 (warm) */
    val warmth: Float = 0f,
    /** -1 (green) .. 1 (magenta) */
    val tint: Float = 0f,
    /** 0..1: how much the corners darken. */
    val vignette: Float = 0f,
) {
    /** True when no color slider moves away from 0 ([vignette] is not a color change). */
    val isColorNeutral: Boolean
        get() = brightness == 0f && contrast == 0f && saturation == 0f && warmth == 0f && tint == 0f

    /** These adjustments with every slider in its range. */
    fun clamped(): Adjustments = Adjustments(
        brightness = brightness.coerceIn(-1f, 1f),
        contrast = contrast.coerceIn(-1f, 1f),
        saturation = saturation.coerceIn(-1f, 1f),
        warmth = warmth.coerceIn(-1f, 1f),
        tint = tint.coerceIn(-1f, 1f),
        vignette = vignette.coerceIn(0f, 1f),
    )
}

/** The full color treatment of a clip or photo: a preset at some intensity, then manual adjustments. */
@Serializable
data class Look(
    val filter: FilterId = FilterId.NONE,
    /** 0..1: how strongly [filter] is applied. */
    val filterIntensity: Float = 1f,
    val adjustments: Adjustments = Adjustments(),
) {
    /** True when this look leaves colors unchanged (a vignette may still apply). */
    val isColorNeutral: Boolean
        get() = (filter == FilterId.NONE || filterIntensity <= 0f) && adjustments.isColorNeutral

    /** This look with every value in its range. */
    fun clamped(): Look = copy(filterIntensity = filterIntensity.coerceIn(0f, 1f), adjustments = adjustments.clamped())
}
