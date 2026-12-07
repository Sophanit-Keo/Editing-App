package io.github.sophanitkeo.editingapp.core.look

import io.github.sophanitkeo.editingapp.core.look.ColorMatrix.Companion.contrast
import io.github.sophanitkeo.editingapp.core.look.ColorMatrix.Companion.offset
import io.github.sophanitkeo.editingapp.core.look.ColorMatrix.Companion.saturation
import io.github.sophanitkeo.editingapp.core.look.ColorMatrix.Companion.scale
import io.github.sophanitkeo.editingapp.core.model.Adjustments
import io.github.sophanitkeo.editingapp.core.model.FilterId
import io.github.sophanitkeo.editingapp.core.model.Look

/** Turns a [Look] into one [ColorMatrix]: the filter preset at its intensity, then the adjustments. */
object LookMatrix {

    fun forLook(look: Look): ColorMatrix {
        val intensity = look.filterIntensity.coerceIn(0f, 1f)
        val filter = ColorMatrix.IDENTITY.lerp(preset(look.filter), intensity)
        return filter.then(adjustments(look.adjustments))
    }

    /** Each preset at full strength, built from simple steps so the intent stays readable. */
    fun preset(filter: FilterId): ColorMatrix = when (filter) {
        FilterId.NONE -> ColorMatrix.IDENTITY
        // Saturated and crisp.
        FilterId.VIVID -> saturation(1.4f).then(contrast(1.1f))
        // Cool, hard floodlight contrast.
        FilterId.STADIUM_LIGHTS -> scale(0.97f, 1f, 1.05f).then(saturation(1.1f)).then(contrast(1.2f))
        // Warm late-afternoon light.
        FilterId.GOLDEN_HOUR -> scale(1.10f, 1.02f, 0.86f).then(saturation(1.12f)).then(offset(8f, 4f, 0f))
        // Soft, slightly pink-blue early morning with lifted shadows.
        FilterId.DAWN_RUN ->
            scale(1.04f, 0.98f, 1.06f).then(saturation(0.9f)).then(contrast(0.92f)).then(offset(10f, 8f, 14f))
        // Brings out orange clay.
        FilterId.CLAY_COURT -> scale(1.10f, 1f, 0.90f).then(saturation(1.22f)).then(contrast(1.08f))
        // Lush greens.
        FilterId.GRASS_COURT -> scale(1f, 1.07f, 0.96f).then(saturation(1.18f)).then(contrast(1.05f))
        // Cool teal night look.
        FilterId.NIGHT_RIDE ->
            scale(0.90f, 1f, 1.12f).then(saturation(0.85f)).then(contrast(1.15f)).then(offset(-8f, -4f, 4f))
        // Gritty high-contrast black and white.
        FilterId.MONO_GRIT -> saturation(0f).then(contrast(1.35f))
        // Flat, faded film.
        FilterId.MATTE -> saturation(0.85f).then(contrast(0.88f)).then(offset(12f, 12f, 12f))
        // Punchy and warm for the big moment.
        FilterId.FINISH_LINE -> scale(1.04f, 1f, 0.96f).then(saturation(1.25f)).then(contrast(1.25f))
    }

    /**
     * Manual adjustments, applied in a fixed order: color balance (warmth, tint), then saturation,
     * contrast and brightness. Vignette isn't a color change and is drawn separately.
     */
    fun adjustments(a: Adjustments): ColorMatrix {
        var m = ColorMatrix.IDENTITY
        val warmth = a.warmth.coerceIn(-1f, 1f)
        val tint = a.tint.coerceIn(-1f, 1f)
        val saturation = a.saturation.coerceIn(-1f, 1f)
        val contrast = a.contrast.coerceIn(-1f, 1f)
        val brightness = a.brightness.coerceIn(-1f, 1f)
        if (warmth != 0f) m = m.then(scale(1f + 0.10f * warmth, 1f, 1f - 0.10f * warmth))
        if (tint != 0f) m = m.then(scale(1f + 0.05f * tint, 1f - 0.10f * tint, 1f + 0.05f * tint))
        if (saturation != 0f) m = m.then(saturation(1f + saturation))
        if (contrast != 0f) m = m.then(contrast(1f + 0.5f * contrast))
        if (brightness != 0f) {
            val shift = brightness * 0.2f * 255f
            m = m.then(offset(shift, shift, shift))
        }
        return m
    }
}
