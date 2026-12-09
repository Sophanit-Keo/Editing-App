package io.github.sophanitkeo.editingapp.media

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.UnstableApi
import io.github.sophanitkeo.editingapp.core.render.SpeedRamp

/**
 * A clip's speed as its keyframes ramp it: span by span, each at one speed, as [SpeedRamp] works them out. Media3
 * asks with moments counted from where the clip starts in its source, which is how the ramp counts them too.
 */
@OptIn(UnstableApi::class)
class RampSpeed(private val ramp: SpeedRamp) : SpeedProvider {

    override fun getSpeed(timeUs: Long): Float = ramp.speedAt(timeUs)

    override fun getNextSpeedChangeTimeUs(timeUs: Long): Long = ramp.nextChangeUs(timeUs) ?: C.TIME_UNSET
}
