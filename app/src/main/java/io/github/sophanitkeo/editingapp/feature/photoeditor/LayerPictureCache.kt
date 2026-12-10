package io.github.sophanitkeo.editingapp.feature.photoeditor

import io.github.sophanitkeo.editingapp.core.model.ImageOverlay
import io.github.sophanitkeo.editingapp.core.model.ImageShape
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.photo.ImageLayers
import io.github.sophanitkeo.editingapp.render.LayerImages
import io.github.sophanitkeo.editingapp.render.LayerPicture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The editor's pictures of its photo layers, made in the background whenever a layer is added or its look changes.
 * While a new picture is made, the last one shows; changes made meanwhile wait for it, so a slider being dragged is
 * followed as fast as pictures can be made. [version] goes up as pictures arrive, to draw them.
 *
 * Used from the main thread only; [make] does its work elsewhere.
 */
class LayerPictureCache(
    private val scope: CoroutineScope,
    /** [layer] drawn with its frame's long edge `longEdge` pixels; null when its photo can't be read. */
    private val make: suspend (layer: ImageOverlay, longEdge: Int) -> LayerPicture?,
) : LayerImages {

    /** What a picture looks like: changing anything else, such as where it goes or its opacity, keeps it. */
    private data class Look(
        val uri: String,
        val width: Int,
        val height: Int,
        val region: NormalizedRect,
        val cutOut: Boolean,
        val shape: ImageShape,
        val border: Float,
        val borderColor: Rgba,
        val shadow: Boolean,
        val longEdge: Int,
    )

    private class Made(val look: Look, val picture: LayerPicture)

    /** The layers as they are now. */
    private val wanted = HashMap<String, ImageOverlay>()
    private val made = HashMap<String, Made>()

    /** Layers whose pictures are being made: when one is done, the layer as it is by then is looked at again. */
    private val making = HashMap<String, Job>()

    /** The looks whose photos couldn't be read, not to try again and again. */
    private val failed = HashMap<String, Look>()

    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    private val _unreadable = MutableStateFlow<Set<String>>(emptySet())

    /** The layers whose photos can't be read: moved, deleted, or no longer allowed. */
    val unreadable: StateFlow<Set<String>> = _unreadable.asStateFlow()

    override fun picture(layer: ImageOverlay): LayerPicture? = made[layer.id]?.picture

    /** Has pictures made for [layers] as they are, and forgets the pictures of layers no longer there. */
    fun update(layers: List<ImageOverlay>) {
        wanted.clear()
        layers.forEach { wanted[it.id] = it }
        if (made.keys.retainAll(wanted.keys)) _version.update { it + 1 }
        making.keys.filter { it !in wanted }.forEach { id -> making.remove(id)?.cancel() }
        failed.keys.retainAll(wanted.keys)
        _unreadable.update { it intersect wanted.keys }
        layers.forEach { next(it.id) }
    }

    /**
     * The photos of layers [ids] were found gone, as the app came back: their pictures go too, so the editor shows what
     * a saved photo would, until [retryUnreadable] finds them back.
     */
    fun markUnreadable(ids: Collection<String>) {
        val gone = ids.filter { it in wanted }
        if (gone.isEmpty()) return
        for (id in gone) {
            making.remove(id)?.cancel()
            made.remove(id)
            failed[id] = lookOf(wanted.getValue(id))
        }
        _unreadable.update { it + gone }
        _version.update { it + 1 }
    }

    /** Tries again the layers whose photos couldn't be read: they may be back. */
    fun retryUnreadable() {
        val ids = _unreadable.value
        if (ids.isEmpty()) return
        failed.keys.removeAll(ids)
        ids.forEach(::next)
    }

    /** Makes the picture of the layer [id] as it is now, unless it's made, being made, or can't be. */
    private fun next(id: String) {
        val layer = wanted[id] ?: return
        if (id in making) return
        val look = lookOf(layer)
        if (made[id]?.look == look || failed[id] == look) return
        val job = scope.launch {
            val picture = try {
                make(layer, look.longEdge)
            } catch (e: CancellationException) {
                throw e
            } catch (e: OutOfMemoryError) {
                null
            }
            making.remove(id)
            if (picture == null) {
                failed[id] = look
                _unreadable.update { it + id }
            } else {
                made[id] = Made(look, picture)
                failed.remove(id)
                _unreadable.update { it - id }
            }
            _version.update { it + 1 }
            next(id)
        }
        // A picture made at once, as in tests, is already done.
        if (job.isActive) making[id] = job
    }

    private fun lookOf(layer: ImageOverlay): Look = Look(
        uri = layer.sourceUri,
        width = layer.sourceWidth,
        height = layer.sourceHeight,
        region = ImageLayers.shownRegion(layer),
        cutOut = layer.cutOut,
        shape = layer.shape,
        border = layer.border,
        borderColor = layer.borderColor,
        shadow = layer.shadow,
        longEdge = longEdge(layer.transform.scale),
    )

    companion object {
        /** A picture's long edge in the editor: sharp at the size layers usually are on a phone's screen. */
        const val LONG_EDGE: Int = 1280

        /** Layers scaled up past this get pictures with more pixels. */
        private const val LARGE_SCALE = 1.6f

        /** A large layer's picture's long edge. */
        const val LARGE_LONG_EDGE: Int = 2048

        fun longEdge(scale: Float): Int = if (scale > LARGE_SCALE) LARGE_LONG_EDGE else LONG_EDGE
    }
}
