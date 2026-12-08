package io.github.sophanitkeo.editingapp.media.effects

import io.github.sophanitkeo.editingapp.core.look.ColorMatrix
import io.github.sophanitkeo.editingapp.core.render.RenderPlan
import java.util.concurrent.ConcurrentHashMap

/**
 * Each clip's colors and vignette as the preview shows them now. The preview's effects read them for every frame,
 * so a filter or a slider changes the picture without the player loading the project again.
 *
 * Written on the main thread and read on Media3's GL thread.
 */
class LiveLooks {
    private class Look(val matrix: FloatArray, val vignette: Float)

    private val looks = ConcurrentHashMap<String, Look>()

    /** Takes the looks of [plan]'s clips. */
    fun set(plan: RenderPlan) {
        plan.segments.forEach { segment ->
            looks[segment.clipId] = Look(segment.colorMatrix?.toMedia3RgbMatrix() ?: IDENTITY, segment.vignette)
        }
        val clipIds = plan.segments.mapTo(HashSet()) { it.clipId }
        looks.keys.retainAll(clipIds)
    }

    /** The clip's colors as a Media3 RGB matrix. Callers must not change the array. */
    fun matrix(clipId: String): FloatArray = looks[clipId]?.matrix ?: IDENTITY

    fun vignette(clipId: String): Float = looks[clipId]?.vignette ?: 0f

    private companion object {
        val IDENTITY: FloatArray = ColorMatrix.IDENTITY.toMedia3RgbMatrix()
    }
}
