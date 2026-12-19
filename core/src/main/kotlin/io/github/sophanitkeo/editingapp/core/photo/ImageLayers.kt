package io.github.sophanitkeo.editingapp.core.photo

import io.github.sophanitkeo.editingapp.core.model.CropAspect
import io.github.sophanitkeo.editingapp.core.model.CropSpec
import io.github.sophanitkeo.editingapp.core.model.ImageOverlay
import io.github.sophanitkeo.editingapp.core.model.ImageShape
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.Transform
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** A size in pixels that needn't be whole. */
data class SizeF(val width: Float, val height: Float)

/**
 * Photos added on a photo as layers ([ImageOverlay]): where they go, the part of them shown and the frame around it,
 * and pure edits to them.
 */
object ImageLayers {

    /** At scale 1, a layer's long edge, border included, as a share of the canvas's short edge. */
    const val BASE_LONG_EDGE: Float = 0.5f

    /** How round a rounded frame's corners are, as a share of the shown photo's short edge. */
    const val CORNER: Float = 0.08f

    /** Most photos added at once: the photo picker offers no more. */
    const val MAX_ADDED: Int = 10

    /** How far apart photos added together are placed, as a share of the canvas, so each can be seen. */
    private const val CASCADE_STEP: Float = 0.05f

    /** Photos added together cascade in groups of this many. */
    private const val CASCADE_GROUP: Int = 5

    /** Extra room around a person found in a photo, as a share of the photo, so soft edges aren't cut off. */
    const val PERSON_MARGIN: Float = 0.02f

    /** A mask value at least this sure counts as the person's. */
    const val PERSON_THRESHOLD: Int = 128

    /** A border's width when a color is picked for a layer without one, as a share of the shown photo's short edge. */
    const val DEFAULT_BORDER: Float = 0.025f

    /**
     * A layer of the photo at [uri], [width]×[height] upright, the [index]th of [count] added together: the first in
     * the middle, the next ones a little to the right and below, so each can be seen and picked.
     */
    fun create(id: String, uri: String, width: Int, height: Int, index: Int = 0, count: Int = 1): ImageOverlay {
        val group = min(count, CASCADE_GROUP).coerceAtLeast(1)
        val step = index % CASCADE_GROUP - (group - 1) / 2f
        val center = 0.5f + CASCADE_STEP * step
        return ImageOverlay(
            id = id,
            startUs = PhotoOverlays.START_US,
            endUs = PhotoOverlays.END_US,
            transform = Transform(centerX = center, centerY = center),
            sourceUri = uri,
            sourceWidth = width,
            sourceHeight = height,
        )
    }

    /** Adds [layers] on top of [project]'s overlays, in order. */
    fun add(project: PhotoProject, layers: List<ImageOverlay>): PhotoProject =
        if (layers.isEmpty()) project else project.copy(overlays = project.overlays + layers)

    // ---- What's shown -----------------------------------------------------------------------------

    /**
     * The part of the upright photo [layer] shows: its crop; for a cut-out, only where the person is in it; and for a
     * circle, the middle square of that.
     */
    fun shownRegion(layer: ImageOverlay): NormalizedRect {
        val crop = layer.crop.rect
        val bounds = layer.personBounds
        if (layer.cutOut && bounds != null) {
            return intersect(crop, bounds) ?: crop
        }
        return if (layer.shape == ImageShape.CIRCLE) middleSquare(crop, layer.sourceWidth, layer.sourceHeight) else crop
    }

    /** The shown part's size in the photo's own pixels. */
    fun pictureSize(layer: ImageOverlay): SizeF {
        val region = shownRegion(layer)
        return SizeF(
            width = max(1f, region.width * layer.sourceWidth),
            height = max(1f, region.height * layer.sourceHeight),
        )
    }

    /**
     * The border's width in the shown part's pixels, or an outline's around a cut-out person: [ImageOverlay.border]
     * of its short edge.
     */
    fun borderPixels(layer: ImageOverlay, picture: SizeF = pictureSize(layer)): Float =
        layer.border.coerceIn(0f, ImageOverlay.MAX_BORDER) * min(picture.width, picture.height)

    /**
     * [layer]'s frame at scale 1, border included, on a canvas whose short edge is [shortEdge] pixels: its long edge
     * is [BASE_LONG_EDGE] of it.
     */
    fun frameSize(layer: ImageOverlay, shortEdge: Float): SizeF {
        val picture = pictureSize(layer)
        val border = borderPixels(layer, picture)
        val width = picture.width + 2 * border
        val height = picture.height + 2 * border
        val scale = BASE_LONG_EDGE * shortEdge / max(width, height)
        return SizeF(width * scale, height * scale)
    }

    // ---- Crops ------------------------------------------------------------------------------------

    /**
     * The crop's width over its height in normalized units of the photo (so a square crop of a 4:3 photo is 0.75), or
     * null for a free crop. What the crop box keeps.
     */
    fun normalizedCropRatio(layer: ImageOverlay): Float? {
        if (layer.sourceWidth <= 0 || layer.sourceHeight <= 0) return null
        val ratio = PhotoGeometry.ratioOf(layer.crop.aspect, layer.sourceWidth, layer.sourceHeight) ?: return null
        return ratio * layer.sourceHeight / layer.sourceWidth
    }

    /** Whether [aspect] can be picked for [layer]'s crop: a circle is cropped square. */
    fun canCrop(layer: ImageOverlay, aspect: CropAspect): Boolean =
        layer.shape != ImageShape.CIRCLE || layer.cutOut || aspect == CropAspect.RATIO_1_1

    /** Switches the crop's ratio, starting again from the largest centered area of it; a free crop stays put. */
    fun setCropAspect(layer: ImageOverlay, aspect: CropAspect): ImageOverlay {
        if (!canCrop(layer, aspect)) return layer
        val rect = if (aspect == CropAspect.FREE) {
            layer.crop.rect
        } else {
            PhotoGeometry.centeredCrop(layer.sourceWidth, layer.sourceHeight, aspect)
        }
        return layer.copy(crop = CropSpec(rect = rect, aspect = aspect))
    }

    /** Moves or resizes the crop, kept inside the photo and not too small. */
    fun setCropRect(layer: ImageOverlay, rect: NormalizedRect): ImageOverlay =
        layer.copy(crop = layer.crop.copy(rect = PhotoGeometry.constrain(rect)))

    /** The whole photo again; a circle's crop is the photo's middle square. */
    fun resetCrop(layer: ImageOverlay): ImageOverlay = if (layer.shape == ImageShape.CIRCLE && !layer.cutOut) {
        setCropAspect(layer.copy(crop = CropSpec()), CropAspect.RATIO_1_1)
    } else {
        layer.copy(crop = CropSpec())
    }

    // ---- Frames and cut-outs ----------------------------------------------------------------------

    /** A new frame shape. A circle crops square: the crop shrinks to its middle square if it isn't one already. */
    fun setShape(layer: ImageOverlay, shape: ImageShape): ImageOverlay {
        if (shape != ImageShape.CIRCLE) return layer.copy(shape = shape)
        if (layer.crop.aspect == CropAspect.RATIO_1_1) return layer.copy(shape = shape)
        val square = PhotoGeometry.constrain(middleSquare(layer.crop.rect, layer.sourceWidth, layer.sourceHeight))
        return layer.copy(shape = shape, crop = CropSpec(rect = square, aspect = CropAspect.RATIO_1_1))
    }

    /**
     * Cuts out the person found at [personBounds] in the upright photo, or shows the whole photo again (null): in its
     * frame, which for a circle means a square crop again.
     */
    fun setCutOut(layer: ImageOverlay, personBounds: NormalizedRect?): ImageOverlay =
        if (personBounds == null) {
            framed(layer.copy(cutOut = false, personBounds = null))
        } else {
            layer.copy(cutOut = true, personBounds = personBounds)
        }

    /** A border, or a cut-out's outline, of [color]: picking a color for a layer without one gives it one. */
    fun setBorderColor(layer: ImageOverlay, color: Rgba): ImageOverlay =
        layer.copy(borderColor = color, border = if (layer.border > 0f) layer.border else DEFAULT_BORDER)

    /** [layer] with a crop its frame can show: a circle's is square. */
    private fun framed(layer: ImageOverlay): ImageOverlay =
        if (layer.shape == ImageShape.CIRCLE && !layer.cutOut) setShape(layer, ImageShape.CIRCLE) else layer

    /**
     * Shows the photo at [uri], [width]×[height] upright, in [layer]'s place: another photo, or the same one moved.
     * The layer keeps its place and frame. On a photo of the same shape the crop stays; on another it starts again.
     * A cut-out shows the whole photo again, as the person found was in the other one.
     */
    fun replace(layer: ImageOverlay, uri: String, width: Int, height: Int): ImageOverlay {
        if (width <= 0 || height <= 0) return layer
        val moved = layer.copy(sourceUri = uri, sourceWidth = width, sourceHeight = height, cutOut = false, personBounds = null)
        val sameShape = layer.sourceWidth > 0 &&
            layer.sourceHeight > 0 &&
            abs(width.toFloat() * layer.sourceHeight / (height.toFloat() * layer.sourceWidth) - 1f) < SAME_SHAPE
        if (sameShape) return framed(moved)
        return framed(
            when (layer.crop.aspect) {
                CropAspect.FREE -> moved.copy(crop = CropSpec())
                else -> setCropAspect(moved.copy(crop = CropSpec(aspect = CropAspect.FREE)), layer.crop.aspect)
            },
        )
    }

    /** Photos whose shapes are this close, relatively, are the same photo at another size. */
    private const val SAME_SHAPE = 0.01f

    /**
     * Where the person is in a mask of [width]×[height] pixels: [alpha] holds one value per pixel, row after row
     * [rowBytes] apart, from 0 (not the person) to 255. The box around every pixel at least [PERSON_THRESHOLD] sure,
     * with [PERSON_MARGIN] to spare, in normalized units; null when there's no such pixel.
     */
    fun personBounds(alpha: ByteArray, width: Int, height: Int, rowBytes: Int = width): NormalizedRect? {
        if (width <= 0 || height <= 0) return null
        var left = width
        var top = height
        var right = -1
        var bottom = -1
        for (y in 0 until height) {
            val row = y * rowBytes
            for (x in 0 until width) {
                if ((alpha[row + x].toInt() and 0xFF) >= PERSON_THRESHOLD) {
                    if (x < left) left = x
                    if (x > right) right = x
                    if (y < top) top = y
                    if (y > bottom) bottom = y
                }
            }
        }
        if (right < 0) return null
        return NormalizedRect(
            left = (left.toFloat() / width - PERSON_MARGIN).coerceAtLeast(0f),
            top = (top.toFloat() / height - PERSON_MARGIN).coerceAtLeast(0f),
            right = ((right + 1f) / width + PERSON_MARGIN).coerceAtMost(1f),
            bottom = ((bottom + 1f) / height + PERSON_MARGIN).coerceAtMost(1f),
        )
    }

    /** Where [a] and [b] overlap, or null if they don't. */
    fun intersect(a: NormalizedRect, b: NormalizedRect): NormalizedRect? {
        val left = max(a.left, b.left)
        val top = max(a.top, b.top)
        val right = min(a.right, b.right)
        val bottom = min(a.bottom, b.bottom)
        return if (right > left && bottom > top) NormalizedRect(left, top, right, bottom) else null
    }

    /** The largest square in the middle of [rect], in normalized units of a [width]×[height] photo. */
    private fun middleSquare(rect: NormalizedRect, width: Int, height: Int): NormalizedRect {
        if (width <= 0 || height <= 0) return rect
        val side = min(rect.width * width, rect.height * height)
        val halfWidth = side / width / 2f
        val halfHeight = side / height / 2f
        val centerX = (rect.left + rect.right) / 2f
        val centerY = (rect.top + rect.bottom) / 2f
        return NormalizedRect(centerX - halfWidth, centerY - halfHeight, centerX + halfWidth, centerY + halfHeight)
    }
}
