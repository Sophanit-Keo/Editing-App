package io.github.sophanitkeo.editingapp.media.effects

import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.Transition
import io.github.sophanitkeo.editingapp.core.render.RenderPlan
import io.github.sophanitkeo.editingapp.core.render.TransitionMath

/**
 * What each frame of a composition takes from the clip it shows: its colors, its bars and vignette, and the
 * transition it's in. One of these serves the effects all the clips share, finding a frame's clip from its time with
 * [times], whose cuts are where Media3 puts them.
 *
 * @param live where the preview reads looks and transitions as each frame is drawn, so they change without a new
 *   composition. Without it, the plan's are fixed.
 */
class ClipFrames(plan: RenderPlan, private val times: SegmentTimes, private val live: LiveClips? = null) {
    private val clipIds = plan.segments.map { it.clipId }
    private val matrices = plan.segments.map { it.colorMatrix?.toMedia3RgbMatrix() ?: LiveClips.IDENTITY }
    private val contents = plan.segments.map { it.contentRect }
    private val vignettes = plan.segments.map { it.vignette.coerceIn(0f, 1f) }
    private val transitions = plan.segments.map { it.transitionOut }

    init {
        require(times.size == plan.segments.size) { "${times.size} start times for ${plan.segments.size} clips" }
    }

    /** Whether any frame's colors change: always in a preview, where a look can be picked at any time. */
    val hasColors: Boolean = live != null || plan.segments.any { it.colorMatrix != null }

    /**
     * Whether any frame has bars, a vignette or a transition: always in a preview, where a vignette or a transition
     * can be added at any time.
     */
    val hasFinish: Boolean = live != null ||
        plan.segments.any { it.contentRect != NormalizedRect.FULL || it.vignette > 0f || it.transitionOut != null }

    /** The colors of the frame at [timeUs], as a Media3 RGB matrix. Callers must not change the array. */
    fun matrixAt(timeUs: Long): FloatArray {
        val i = times.indexAt(timeUs)
        return live?.matrix(clipIds[i]) ?: matrices[i]
    }

    /** How to finish the frame at [timeUs]: its clip's bars and vignette, and the transition at a cut near it. */
    fun finishAt(timeUs: Long): ClipFinish.Frame {
        val i = times.indexAt(timeUs)
        val last = times.size - 1
        val vignette = live?.vignette(clipIds[i])?.coerceIn(0f, 1f) ?: vignettes[i]
        val transition = TransitionMath.frame(
            sinceStartUs = timeUs - times.startUs(i),
            untilEndUs = if (i < last) times.startUs(i + 1) - timeUs else Long.MAX_VALUE,
            incoming = if (i > 0) transitionOut(i - 1) else null,
            outgoing = if (i < last) transitionOut(i) else null,
        )
        return ClipFinish.Frame(contents[i], vignette, transition)
    }

    private fun transitionOut(index: Int): Transition? =
        if (live != null) live.transitionOut(clipIds[index]) else transitions[index]
}
