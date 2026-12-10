package io.github.sophanitkeo.editingapp.media.effects

import io.github.sophanitkeo.editingapp.core.look.ColorMatrix
import io.github.sophanitkeo.editingapp.core.model.Framing
import io.github.sophanitkeo.editingapp.core.model.Key
import io.github.sophanitkeo.editingapp.core.model.Transition
import io.github.sophanitkeo.editingapp.core.render.ClipMotion
import io.github.sophanitkeo.editingapp.core.render.LookTrack
import io.github.sophanitkeo.editingapp.core.render.RenderPlan
import java.util.concurrent.ConcurrentHashMap

/**
 * Each clip's look, framing and transition into the next clip as the preview shows them now, keyframes included.
 * The preview's effects read them for every frame, so a filter, a slider, a zoom or a transition changes the picture
 * without the player loading the project again.
 *
 * Times are moments of a clip's source (see `Key`). Written on the main thread and read on Media3's GL thread.
 */
class LiveClips {
    private class Live(
        val matrix: FloatArray,
        val vignette: Float,
        val look: LookTrack?,
        val framing: Framing,
        val framingKeys: List<Key<Framing>>,
        val transitionOut: Transition?,
    )

    private val clips = ConcurrentHashMap<String, Live>()

    /** Takes the looks, framing and transitions of [plan]'s clips. */
    fun set(plan: RenderPlan) {
        plan.segments.forEach { segment ->
            clips[segment.clipId] = Live(
                matrix = segment.colorMatrix?.toMedia3RgbMatrix() ?: IDENTITY,
                vignette = segment.vignette,
                look = segment.lookKeys.takeIf { it.isNotEmpty() }?.let(::LookTrack),
                framing = segment.framing,
                framingKeys = segment.framingKeys,
                transitionOut = segment.transitionOut,
            )
        }
        val clipIds = plan.segments.mapTo(HashSet()) { it.clipId }
        clips.keys.retainAll(clipIds)
    }

    /** The clip's colors at [sourceUs] as a Media3 RGB matrix. Callers must not change the array. */
    fun matrix(clipId: String, sourceUs: Long): FloatArray {
        val live = clips[clipId] ?: return IDENTITY
        return live.look?.colorsAt(sourceUs)?.toMedia3RgbMatrix() ?: live.matrix
    }

    fun vignette(clipId: String, sourceUs: Long): Float {
        val live = clips[clipId] ?: return 0f
        return live.look?.vignetteAt(sourceUs) ?: live.vignette
    }

    /** How the clip's picture is framed at [sourceUs]. */
    fun framing(clipId: String, sourceUs: Long): Framing {
        val live = clips[clipId] ?: return Framing.NONE
        return ClipMotion.framingAt(live.framing, live.framingKeys, sourceUs)
    }

    /** The transition from the clip into the next one, as planned to fit them both; null for a plain cut. */
    fun transitionOut(clipId: String): Transition? = clips[clipId]?.transitionOut

    companion object {
        /** Unchanged colors, as a Media3 RGB matrix. Callers must not change the array. */
        val IDENTITY: FloatArray = ColorMatrix.IDENTITY.toMedia3RgbMatrix()
    }
}
