package io.github.sophanitkeo.editingapp.render

import android.graphics.Bitmap
import android.graphics.RectF
import io.github.sophanitkeo.editingapp.core.model.ImageOverlay

/**
 * A photo layer drawn with its frame, ready to place: [frame] is where the layer's box is in [bitmap], in pixels. Its
 * shadow reaches outside it.
 */
class LayerPicture(val bitmap: Bitmap, val frame: RectF)

/** Pictures of photo layers, for drawing them. */
fun interface LayerImages {
    /** [layer]'s picture, or null when there's none to draw: it's still being made, or its photo can't be read. */
    fun picture(layer: ImageOverlay): LayerPicture?
}
