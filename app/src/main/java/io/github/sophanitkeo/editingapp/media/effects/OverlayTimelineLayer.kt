package io.github.sophanitkeo.editingapp.media.effects

import android.graphics.Canvas
import io.github.sophanitkeo.editingapp.core.render.OverlayScene
import io.github.sophanitkeo.editingapp.core.render.OverlayTimeline
import io.github.sophanitkeo.editingapp.render.OverlayRenderer
import io.github.sophanitkeo.editingapp.render.OverlayTarget

/**
 * A project's overlays over the exported video, drawn by the same renderer as the editor's preview. A frame is
 * drawn again only when its scene differs from the last one: a new score, the clock's next tenth, text coming in.
 *
 * Used by one export at a time, on Media3's GL thread.
 */
class OverlayTimelineLayer(
    private val timeline: OverlayTimeline,
    private val renderer: OverlayRenderer,
) : TimelineLayer {

    // The overlay asks for the key, then draws the same moment: the scene is worked out once for both.
    private var sceneTimeUs = Long.MIN_VALUE
    private var scene = OverlayScene.EMPTY

    override fun frameKey(timelineUs: Long): Any = sceneAt(timelineUs)

    override fun draw(canvas: Canvas, timelineUs: Long) {
        // An unknown race time is left out of videos rather than shown as a placeholder.
        renderer.draw(canvas, sceneAt(timelineUs), OverlayTarget(canvas.width, canvas.height, placeholders = false))
    }

    private fun sceneAt(timelineUs: Long): OverlayScene {
        if (timelineUs != sceneTimeUs) {
            scene = timeline.sceneAt(timelineUs)
            sceneTimeUs = timelineUs
        }
        return scene
    }
}
