package io.github.sophanitkeo.editingapp.media.effects

import io.github.sophanitkeo.editingapp.core.model.FitMode
import io.github.sophanitkeo.editingapp.core.model.Framing
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.Transition
import io.github.sophanitkeo.editingapp.core.render.ClipMotion
import io.github.sophanitkeo.editingapp.core.render.FramingMath
import io.github.sophanitkeo.editingapp.core.render.LookTrack
import io.github.sophanitkeo.editingapp.core.render.RenderPlan
import io.github.sophanitkeo.editingapp.core.render.TransitionMath

/**
 * What each frame of a composition takes from the clip it shows: how its picture is framed, its colors, its bars and
 * vignette, and the transition it's in, keyframes included. One of these serves the effects all the clips share,
 * finding a frame's clip from its time with [times], whose cuts are where Media3 puts them, and the moment of the
 * clip's source it shows from the clip's trim and speed.
 *
 * @param live where the preview reads looks, framing and transitions as each frame is drawn, so they change without
 *   a new composition. Without it, the plan's are fixed.
 */
class ClipFrames(plan: RenderPlan, private val times: SegmentTimes, private val live: LiveClips? = null) {
    private val segments = plan.segments
    private val fit = plan.fit
    private val clipIds = segments.map { it.clipId }
    private val matrices = segments.map { it.colorMatrix?.toMedia3RgbMatrix() ?: LiveClips.IDENTITY }
    private val looks = segments.map { segment -> segment.lookKeys.takeIf { it.isNotEmpty() }?.let(::LookTrack) }
    private val contents = segments.map { it.contentRect }
    private val vignettes = segments.map { it.vignette.coerceIn(0f, 1f) }
    private val transitions = segments.map { it.transitionOut }

    init {
        require(times.size == segments.size) { "${times.size} start times for ${segments.size} clips" }
    }

    /** Whether any frame's colors change: always in a preview, where a look can be picked at any time. */
    val hasColors: Boolean = live != null || segments.any { it.colorMatrix != null || it.lookKeys.isNotEmpty() }

    /**
     * Whether any frame has bars, a vignette or a transition: always in a preview, where a vignette or a transition
     * can be added at any time.
     */
    val hasFinish: Boolean = live != null ||
        segments.any { segment ->
            segment.contentRect != NormalizedRect.FULL ||
                segment.vignette > 0f ||
                segment.transitionOut != null ||
                segment.lookKeys.any { it.value.adjustments.vignette > 0f }
        }

    /** Whether any clip is zoomed in or moved: always in a preview, where framing can change at any time. */
    val hasFraming: Boolean = live != null ||
        segments.any { it.framing != Framing.NONE || it.framingKeys.isNotEmpty() }

    /** How the picture of the frame at [timeUs] is framed. */
    fun framingAt(timeUs: Long): Framing {
        val i = times.indexAt(timeUs)
        val sourceUs = sourceUs(i, timeUs)
        return live?.framing(clipIds[i], sourceUs) ?: ClipMotion.framingAt(segments[i].framing, segments[i].framingKeys, sourceUs)
    }

    /** The colors of the frame at [timeUs], as a Media3 RGB matrix. Callers must not change the array. */
    fun matrixAt(timeUs: Long): FloatArray {
        val i = times.indexAt(timeUs)
        if (live != null) return live.matrix(clipIds[i], sourceUs(i, timeUs))
        return looks[i]?.colorsAt(sourceUs(i, timeUs))?.toMedia3RgbMatrix() ?: matrices[i]
    }

    /**
     * How to finish the frame at [timeUs]: its clip's bars and vignette around the part of the frame its picture
     * covers, and the transition at a cut near it.
     */
    fun finishAt(timeUs: Long): ClipFinish.Frame {
        val i = times.indexAt(timeUs)
        val sourceUs = sourceUs(i, timeUs)
        val last = times.size - 1
        val vignette = live?.vignette(clipIds[i], sourceUs) ?: looks[i]?.vignetteAt(sourceUs) ?: vignettes[i]
        val transition = TransitionMath.frame(
            sinceStartUs = timeUs - times.startUs(i),
            untilEndUs = if (i < last) times.startUs(i + 1) - timeUs else Long.MAX_VALUE,
            incoming = if (i > 0) transitionOut(i - 1) else null,
            outgoing = if (i < last) transitionOut(i) else null,
        )
        return ClipFinish.Frame(covered(i, timeUs), vignette.coerceIn(0f, 1f), transition)
    }

    /** The part of the frame the picture of clip [index] covers at [timeUs], once framed. */
    private fun covered(index: Int, timeUs: Long): NormalizedRect {
        val content = contents[index]
        // A picture that fills the frame, or whose size isn't known, covers it all however it's framed.
        if (fit == FitMode.FILL || content == NormalizedRect.FULL || !hasFraming) return content
        val framing = framingAt(timeUs)
        if (framing == Framing.NONE) return content
        val width = content.right - content.left
        val height = content.bottom - content.top
        return FramingMath.covered(FramingMath.clamped(framing, width, height), width, height)
    }

    /** The moment of clip [index]'s source shown at [timeUs]. */
    private fun sourceUs(index: Int, timeUs: Long): Long = segments[index].sourceUs(timeUs - times.startUs(index))

    private fun transitionOut(index: Int): Transition? =
        if (live != null) live.transitionOut(clipIds[index]) else transitions[index]
}
