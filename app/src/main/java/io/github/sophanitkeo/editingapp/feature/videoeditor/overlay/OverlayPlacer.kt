package io.github.sophanitkeo.editingapp.feature.videoeditor.overlay

import io.github.sophanitkeo.editingapp.core.activity.ActivityTrack
import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.Size
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.photo.PhotoGeometry
import io.github.sophanitkeo.editingapp.core.photo.PhotoScene
import io.github.sophanitkeo.editingapp.core.render.CanvasMath
import io.github.sophanitkeo.editingapp.core.render.OverlayPlacement
import io.github.sophanitkeo.editingapp.core.render.OverlayTimeline
import io.github.sophanitkeo.editingapp.core.render.SceneItem
import io.github.sophanitkeo.editingapp.render.OverlayRenderer
import io.github.sophanitkeo.editingapp.render.OverlayTarget
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Moves a new overlay, if needed, so all of it shows on the canvas: a wide stats bar near an edge, for example.
 * Overlays are measured as a 1080p export draws them; sizes are relative to the canvas, so any size would do.
 */
class OverlayPlacer(private val renderer: OverlayRenderer) {

    /** Places [overlay] on [project]'s video; a route is measured as [track], the linked activity's, draws it. */
    fun place(project: VideoProject, overlay: OverlayItem, track: ActivityTrack? = null): OverlayItem {
        val size = CanvasMath.outputSize(project.canvas.aspect, MEASURE_SHORT_EDGE)
        return place(overlay, OverlayTimeline(project, track).itemAt(overlay, overlay.startUs), project.sport, size)
    }

    /** The same for a photo, as it's cropped. */
    fun place(project: PhotoProject, overlay: OverlayItem, track: ActivityTrack? = null): OverlayItem {
        val aspect = PhotoGeometry.shownAspect(project)
        val size = if (aspect >= 1f) {
            Size((MEASURE_SHORT_EDGE * aspect).roundToInt(), MEASURE_SHORT_EDGE)
        } else {
            Size(MEASURE_SHORT_EDGE, max(1, (MEASURE_SHORT_EDGE / aspect).roundToInt()))
        }
        return place(overlay, PhotoScene.itemOf(overlay, project, track), project.sport, size)
    }

    /** [overlay] where all of it shows, and so is every place its keyframes take it to. */
    private fun place(overlay: OverlayItem, item: SceneItem, sport: Sport, size: Size): OverlayItem {
        val target = OverlayTarget(size.width, size.height, placeholders = true)
        val measured = renderer.measure(item, sport, target) ?: return overlay
        val inside = { transform: Transform ->
            OverlayPlacement.keepInside(
                transform,
                width = measured.width / target.width,
                height = measured.height / target.height,
                aspect = size.width.toFloat() / size.height,
            )
        }
        val placed = overlay.withTransform(inside(overlay.transform))
        val motion = overlay.motion
        if (!motion.hasKeyframes) return placed
        return placed.withMotion(motion.copy(keyframes = motion.keyframes.map { it.copy(transform = inside(it.transform)) }))
    }

    private companion object {
        const val MEASURE_SHORT_EDGE = 1080
    }
}
