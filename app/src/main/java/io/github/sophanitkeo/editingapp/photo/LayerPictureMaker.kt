package io.github.sophanitkeo.editingapp.photo

import io.github.sophanitkeo.editingapp.core.model.ImageOverlay
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.photo.ImageLayers
import io.github.sophanitkeo.editingapp.core.photo.PhotoLayers
import io.github.sophanitkeo.editingapp.render.LayerPicture
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Makes the pictures of photo layers: reads the part of each photo shown, with just enough pixels, takes the person
 * kept for a cut-out, and draws it in its frame ([LayerPictures]).
 */
class LayerPictureMaker(
    /** Decodes [region] of the upright photo at `uri`, its long edge at most `maxLongEdge` pixels; null if unreadable. */
    private val decode: suspend (uri: String, maxLongEdge: Int, region: NormalizedRect) -> DecodedPhoto?,
    private val masks: LayerMasks,
    private val work: CoroutineDispatcher = Dispatchers.Default,
) {

    /**
     * [layer] of project [projectId] drawn with its frame's long edge [longEdge] pixels; null when its photo can't be
     * read. A cut-out whose person isn't kept yet is looked for; if they can't be found, the photo shows whole.
     */
    suspend fun make(projectId: String, layer: ImageOverlay, longEdge: Int): LayerPicture? {
        val picture = ImageLayers.pictureSize(layer)
        val border = ImageLayers.borderPixels(layer, picture)
        val share = max(picture.width, picture.height) / max(picture.width + 2 * border, picture.height + 2 * border)
        val photo = decode(layer.sourceUri, max(1, ceil(longEdge * share).toInt()), ImageLayers.shownRegion(layer)) ?: return null
        return try {
            val mask = if (layer.cutOut) {
                masks.kept(projectId, layer.sourceUri) ?: (masks.find(projectId, layer.sourceUri) as? SubjectMask.Found)?.mask
            } else {
                null
            }
            withContext(work) { LayerPictures.draw(layer, photo, mask, longEdge) }
        } finally {
            photo.bitmap.recycle()
        }
    }

    /**
     * The pictures of [project]'s photo layers that show, for a [width]×[height] canvas: each as large as it's drawn
     * there. Layers whose photos can't be read are left out.
     */
    suspend fun prepare(project: PhotoProject, width: Int, height: Int): PreparedLayers {
        val layers = PhotoLayers.visible(project).filterIsInstance<ImageOverlay>()
        if (layers.isEmpty()) return PreparedLayers.NONE
        val shortEdge = min(width, height)
        val pictures = HashMap<String, LayerPicture>()
        try {
            for (layer in layers) {
                make(project.id, layer, longEdgeOn(layer, shortEdge))?.let { pictures[layer.id] = it }
            }
        } catch (e: Throwable) {
            pictures.values.forEach { it.bitmap.recycle() }
            throw e
        }
        return PreparedLayers(pictures)
    }

    companion object {
        /** The largest picture made for a layer: as large as the largest photo saved. */
        const val MAX_LONG_EDGE: Int = 4096

        /** How many pixels [layer]'s frame is on its long edge, on a canvas whose short edge is [shortEdge]. */
        fun longEdgeOn(layer: ImageOverlay, shortEdge: Int): Int =
            (ImageLayers.BASE_LONG_EDGE * shortEdge * layer.transform.scale).roundToInt().coerceIn(1, MAX_LONG_EDGE)
    }
}
