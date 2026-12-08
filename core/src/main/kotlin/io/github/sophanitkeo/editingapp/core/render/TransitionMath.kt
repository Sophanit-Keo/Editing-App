package io.github.sophanitkeo.editingapp.core.render

import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.Transition
import io.github.sophanitkeo.editingapp.core.model.TransitionType
import io.github.sophanitkeo.editingapp.core.timeline.TimelineMath
import kotlin.math.abs

/**
 * Where a frame is in a transition: which one, how far along it is, from 0 at its edges to 1 at the cut, and
 * whether the frame is from the clip that [arriving] after the cut or the one leaving before it.
 */
data class TransitionFrame(val type: TransitionType, val amount: Float, val arriving: Boolean)

object TransitionMath {

    /**
     * The transition from [clip] into [next] as it plays: [Clip.transition] shortened to fit both clips, so that a
     * clip's transitions in and out never overlap. Null for a plain cut, and after the last clip.
     */
    fun effective(clip: Clip, next: Clip?): Transition? {
        val transition = clip.transition?.clamped() ?: return null
        if (next == null) return null
        val durationUs = minOf(transition.durationUs, TimelineMath.durationUs(clip), TimelineMath.durationUs(next))
        return transition.copy(durationUs = durationUs)
    }

    /**
     * How far along a [durationUs]-long transition is at [distanceUs] from its cut, before or after it: 1 at the
     * cut, falling evenly to 0 at the transition's edges, half its length either side.
     */
    fun amount(distanceUs: Long, durationUs: Long): Float {
        val halfUs = durationUs / 2.0
        if (halfUs <= 0) return 0f
        return (1.0 - abs(distanceUs) / halfUs).coerceIn(0.0, 1.0).toFloat()
    }

    /**
     * The transition a frame of a clip is in, if any: [incoming], the one from the clip before, at its start, or
     * [outgoing], the one into the next clip, at its end. The frame is [sinceStartUs] after the clip starts and
     * [untilEndUs] before it ends.
     */
    fun frame(sinceStartUs: Long, untilEndUs: Long, incoming: Transition?, outgoing: Transition?): TransitionFrame? {
        val arriving = incoming?.let { TransitionFrame(it.type, amount(sinceStartUs, it.durationUs), arriving = true) }
        val leaving = outgoing?.let { TransitionFrame(it.type, amount(untilEndUs, it.durationUs), arriving = false) }
        // They never overlap in a plan; if rounding lets them touch, the stronger one shows.
        return listOfNotNull(arriving, leaving).filter { it.amount > 0f }.maxByOrNull { it.amount }
    }
}
