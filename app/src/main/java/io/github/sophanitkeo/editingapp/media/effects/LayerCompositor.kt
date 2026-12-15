package io.github.sophanitkeo.editingapp.media.effects

import androidx.annotation.OptIn
import androidx.media3.common.OverlaySettings
import androidx.media3.common.VideoCompositorSettings
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.StaticOverlaySettings
import io.github.sophanitkeo.editingapp.core.render.LayerPlacement
import io.github.sophanitkeo.editingapp.core.render.LayerPlan
import io.github.sophanitkeo.editingapp.core.render.RenderPlan
import java.util.concurrent.ConcurrentHashMap

/**
 * How Media3's compositor lays a project's picture-in-picture [layers] over its main video, in a [width]×[height]
 * frame. Its inputs are the composition's sequences with video, numbered as the composition has them (see
 * `CompositionFactory`): first a clear [CLOCK_INPUT] that times the output, then the layers from the top down, then
 * the main video. The compositor draws its first input on top and its last at the bottom.
 *
 * Each layer goes where its motion puts it at the time of the frame, as [live] has it now if given: a preview's
 * layers move while it plays, without loading the project again.
 *
 * @param layers bottom to top, as [RenderPlan.layers] has them.
 */
@OptIn(UnstableApi::class)
class LayerCompositor(
    private val width: Int,
    private val height: Int,
    private val layers: List<LayerPlan>,
    private val live: LiveLayers? = null,
) : VideoCompositorSettings {

    /** The input the main video comes in on. */
    val mainInput: Int get() = layers.size + 1

    override fun getOutputSize(inputSizes: List<Size>): Size = Size(width, height)

    override fun getOverlaySettings(inputId: Int, presentationTimeUs: Long): OverlaySettings {
        val layer = layerAt(inputId) ?: return if (inputId == CLOCK_INPUT) CLEAR else PLAIN
        val placement = live?.placementAt(layer.overlay.id, presentationTimeUs) ?: layer.placementAt(presentationTimeUs)
        return settings(placement)
    }

    /** The layer that comes in on [inputId]; null for the clock and the main video. */
    fun layerAt(inputId: Int): LayerPlan? = if (inputId == CLOCK_INPUT) null else layers.getOrNull(layers.size - inputId)

    companion object {
        /** The input of the clear still whose frames time the output: there's a frame of video for each of its. */
        const val CLOCK_INPUT: Int = 0

        /** Drawn as it is, filling the frame: the main video. */
        private val PLAIN: OverlaySettings = StaticOverlaySettings.Builder().build()

        /** Not drawn at all: the clock. */
        private val CLEAR: OverlaySettings = StaticOverlaySettings.Builder().setAlphaScale(0f).build()

        /** [placement] in Media3's terms. */
        fun settings(placement: LayerPlacement): OverlaySettings = StaticOverlaySettings.Builder()
            .setBackgroundFrameAnchor(placement.x, placement.y)
            .setScale(placement.scale, placement.scale)
            .setRotationDegrees(placement.rotationDegrees)
            .setAlphaScale(placement.alpha)
            .build()
    }
}

/**
 * The picture-in-picture layers as the preview shows them now: where each goes, as it moves and turns. The
 * preview's compositor reads them for every frame, so moving a layer or changing its keyframes shows without the
 * player loading the project again. It reads them as each frame comes in, though, and frames it has already made keep
 * the old places: a paused preview shows the new ones on a new player (see `PreviewController`).
 *
 * Layers can be [hidden] too, while the editor draws them itself (see `PlayerPreview.liftLayer`).
 *
 * Written on the main thread and read on Media3's GL thread.
 */
class LiveLayers {
    private val layers = ConcurrentHashMap<String, LayerPlan>()

    /** The layers left out of frames for now, by id. */
    @Volatile var hidden: Set<String> = emptySet()

    /** Takes the layers of [plan]. */
    fun set(plan: RenderPlan) {
        plan.layers.forEach { layers[it.overlay.id] = it }
        val ids = plan.layers.mapTo(HashSet()) { it.overlay.id }
        layers.keys.retainAll(ids)
    }

    /** Where the layer goes at [timelineUs], or null if there's no such layer. A hidden layer goes nowhere. */
    fun placementAt(layerId: String, timelineUs: Long): LayerPlacement? {
        if (layerId in hidden) return LayerPlacement.HIDDEN
        return layers[layerId]?.placementAt(timelineUs)
    }
}
