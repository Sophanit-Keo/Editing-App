package io.github.sophanitkeo.editingapp.media.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.GainProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import io.github.sophanitkeo.editingapp.core.render.ClipMotion
import io.github.sophanitkeo.editingapp.core.render.MusicPlan
import io.github.sophanitkeo.editingapp.core.render.VolumeTrack
import kotlin.math.max

/** A fixed volume, for a clip's own sound. */
@OptIn(UnstableApi::class)
class ConstantGain(private val gain: Float) : GainProcessor.GainProvider {
    init {
        require(gain in 0f..1f) { "gain must be within 0..1 but was $gain" }
    }

    override fun getGainFactorAtSamplePosition(samplePosition: Long, sampleRate: Int): Float = gain

    override fun isUnityUntil(samplePosition: Long, sampleRate: Int): Long =
        if (gain == 1f) C.TIME_END_OF_SOURCE else C.TIME_UNSET
}

/**
 * A clip's own sound as its volume keyframes change it. Sample positions count from the start of the clip as it plays,
 * after its speed; [clipStartUs] and [speed] take them back to the moments of the clip's source the keyframes are at.
 * Media3 makes one of these per clip, and reads it from one thread, as [VolumeTrack] needs.
 */
@OptIn(UnstableApi::class)
class KeyedGain(
    private val track: VolumeTrack,
    private val clipStartUs: Long,
    private val speed: Float,
) : GainProcessor.GainProvider {

    override fun getGainFactorAtSamplePosition(samplePosition: Long, sampleRate: Int): Float =
        track.at(ClipMotion.sourceUs(clipStartUs, speed, Util.sampleCountToDurationUs(samplePosition, sampleRate)))

    override fun isUnityUntil(samplePosition: Long, sampleRate: Int): Long =
        if (track.isUnity) C.TIME_END_OF_SOURCE else C.TIME_UNSET
}

/**
 * The music's volume and fades for one piece of the song, which starts at [pieceTimelineStartUs] on the timeline.
 * Sample positions count from the start of the piece.
 *
 * Media3's own `DefaultGainProvider` can't be used here: during a fade it replaces the base volume instead of
 * scaling it, so music at half volume would jump to full volume while fading.
 */
@OptIn(UnstableApi::class)
class MusicGain(private val music: MusicPlan, private val pieceTimelineStartUs: Long) : GainProcessor.GainProvider {

    override fun getGainFactorAtSamplePosition(samplePosition: Long, sampleRate: Int): Float =
        music.gainAt(timelineUs(samplePosition, sampleRate))

    override fun isUnityUntil(samplePosition: Long, sampleRate: Int): Long {
        val endUs = music.unityUntilUs(timelineUs(samplePosition, sampleRate)) ?: return C.TIME_UNSET
        if (endUs == Long.MAX_VALUE) return C.TIME_END_OF_SOURCE
        val endSample = Util.durationUsToSampleCount(endUs - pieceTimelineStartUs, sampleRate)
        // Always at least one sample further, or the processor would stop making progress.
        return max(samplePosition + 1, endSample)
    }

    private fun timelineUs(samplePosition: Long, sampleRate: Int): Long =
        pieceTimelineStartUs + Util.sampleCountToDurationUs(samplePosition, sampleRate)
}
