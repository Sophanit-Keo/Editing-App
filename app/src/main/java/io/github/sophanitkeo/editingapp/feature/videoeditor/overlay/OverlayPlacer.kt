package io.github.sophanitkeo.editingapp.feature.videoeditor.overlay

import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.render.CanvasMath
import io.github.sophanitkeo.editingapp.core.render.OverlayPlacement
import io.github.sophanitkeo.editingapp.core.render.OverlayTimeline
import io.github.sophanitkeo.editingapp.render.OverlayRenderer
import io.github.sophanitkeo.editingapp.render.OverlayTarget

/**
 * Moves a new overlay, if needed, so all of it shows on the canvas: a wide stats bar near an edge, for example.
 * Overlays are measured as a 1080p export draws them; sizes are relative to the canvas, so any size would do.
 */
class OverlayPlacer(private val renderer: OverlayRenderer) {

    fun place(project: VideoProject, overlay: OverlayItem): OverlayItem {
        val size = CanvasMath.outputSize(project.canvas.aspect, MEASURE_SHORT_EDGE)
        val target = OverlayTarget(size.width, size.height, placeholders = true)
        val item = OverlayTimeline(project).itemAt(overlay, overlay.startUs)
        val measured = renderer.measure(item, project.sport, target) ?: return overlay
        val placed = OverlayPlacement.keepInside(
            overlay.transform,
            width = measured.width / target.width,
            height = measured.height / target.height,
            aspect = size.aspectRatio,
        )
        return overlay.withTransform(placed)
    }

    private companion object {
        const val MEASURE_SHORT_EDGE = 1080
    }
}
