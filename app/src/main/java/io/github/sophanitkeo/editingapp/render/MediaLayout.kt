package io.github.sophanitkeo.editingapp.render

import android.graphics.Canvas
import io.github.sophanitkeo.editingapp.core.model.MediaOverlay
import io.github.sophanitkeo.editingapp.core.render.MediaLayers
import kotlin.math.min

/**
 * A video or photo layer, picture-in-picture. The player and the export's compositor draw its picture, under the
 * other overlays (see `LayerCompositor`): here it only has its box, so the editor can find it, select it and move it.
 */
internal class MediaLayout(layer: MediaOverlay, kit: LayoutKit) : ItemLayout {
    private val size = MediaLayers.frameSize(layer, min(kit.target.width, kit.target.height).toFloat())

    override val boxWidth: Float = size.width
    override val boxHeight: Float = size.height

    override fun draw(canvas: Canvas) = Unit
}
