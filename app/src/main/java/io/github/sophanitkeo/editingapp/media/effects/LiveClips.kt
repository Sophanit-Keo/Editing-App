package io.github.sophanitkeo.editingapp.media.effects

import io.github.sophanitkeo.editingapp.core.look.ColorMatrix
import io.github.sophanitkeo.editingapp.core.model.Transition
import io.github.sophanitkeo.editingapp.core.render.RenderPlan
import java.util.concurrent.ConcurrentHashMap

/**
 * Each clip's colors, vignette and transition into the next clip as the preview shows them now. The preview's
 * effects read them for every frame, so a filter, a slider or a transition changes the picture without the player
 * loading the project again.
 *
 * Written on the main thread and read on Media3's GL thread.
 */
class LiveClips {
    private class Live(val matrix: FloatArray, val vignette: Float, val transitionOut: Transition?)

    private val clips = ConcurrentHashMap<String, Live>()

    /** Takes the looks and transitions of [plan]'s clips. */
    fun set(plan: RenderPlan) {
        plan.segments.forEach { segment ->
            clips[segment.clipId] = Live(
                matrix = segment.colorMatrix?.toMedia3RgbMatrix() ?: IDENTITY,
                vignette = segment.vignette,
                transitionOut = segment.transitionOut,
            )
        }
        val clipIds = plan.segments.mapTo(HashSet()) { it.clipId }
        clips.keys.retainAll(clipIds)
    }

    /** The clip's colors as a Media3 RGB matrix. Callers must not change the array. */
    fun matrix(clipId: String): FloatArray = clips[clipId]?.matrix ?: IDENTITY

    fun vignette(clipId: String): Float = clips[clipId]?.vignette ?: 0f

    /** The transition from the clip into the next one, as planned to fit them both; null for a plain cut. */
    fun transitionOut(clipId: String): Transition? = clips[clipId]?.transitionOut

    companion object {
        /** Unchanged colors, as a Media3 RGB matrix. Callers must not change the array. */
        val IDENTITY: FloatArray = ColorMatrix.IDENTITY.toMedia3RgbMatrix()
    }
}
