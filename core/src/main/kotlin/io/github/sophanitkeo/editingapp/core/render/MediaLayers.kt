package io.github.sophanitkeo.editingapp.core.render

import io.github.sophanitkeo.editingapp.core.model.ImageOverlay
import io.github.sophanitkeo.editingapp.core.model.ImageShape
import io.github.sophanitkeo.editingapp.core.model.MediaOverlay
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.RectF
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.Size
import io.github.sophanitkeo.editingapp.core.photo.ImageLayers
import io.github.sophanitkeo.editingapp.core.photo.SizeF
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * How picture-in-picture layers ([MediaOverlay]) are sized and framed. They look like photo layers: the picture, with
 * a border around it in the frame's shape, in a box whose long edge is half the canvas's short edge at scale 1.
 */
object MediaLayers {

    /** At scale 1, a layer's long edge, border included, as a share of the canvas's short edge. */
    const val BASE_LONG_EDGE: Float = ImageLayers.BASE_LONG_EDGE

    /** How round a rounded frame's inside corners are, as a share of the picture's short edge. */
    const val CORNER: Float = ImageLayers.CORNER

    /** A border's width when a color is picked for a layer without one, as a share of the picture's short edge. */
    const val DEFAULT_BORDER: Float = ImageLayers.DEFAULT_BORDER

    /** The part of the upright picture shown: all of it, or for a circle, its middle square. */
    fun shownRegion(layer: MediaOverlay): NormalizedRect {
        val width = layer.media.displayWidth
        val height = layer.media.displayHeight
        if (layer.shape != ImageShape.CIRCLE || width <= 0 || height <= 0 || width == height) return NormalizedRect.FULL
        return if (width > height) {
            val side = height.toFloat() / width
            NormalizedRect((1f - side) / 2f, 0f, (1f + side) / 2f, 1f)
        } else {
            val side = width.toFloat() / height
            NormalizedRect(0f, (1f - side) / 2f, 1f, (1f + side) / 2f)
        }
    }

    /** The shown part's size in the file's own pixels, upright. A file of unknown size counts as 1920×1080. */
    fun pictureSize(layer: MediaOverlay): SizeF {
        val region = shownRegion(layer)
        val width = layer.media.displayWidth.takeIf { it > 0 } ?: UNKNOWN_WIDTH
        val height = layer.media.displayHeight.takeIf { it > 0 } ?: UNKNOWN_HEIGHT
        return SizeF(max(1f, region.width * width), max(1f, region.height * height))
    }

    /** The border's width in the picture's pixels: [MediaOverlay.border] of its short edge. */
    fun borderPixels(layer: MediaOverlay, picture: SizeF = pictureSize(layer)): Float =
        layer.border.coerceIn(0f, ImageOverlay.MAX_BORDER) * min(picture.width, picture.height)

    /** [layer]'s frame in the file's pixels: the picture with its border around it. */
    fun sourceFrameSize(layer: MediaOverlay): SizeF {
        val picture = pictureSize(layer)
        val border = borderPixels(layer, picture)
        return SizeF(picture.width + 2 * border, picture.height + 2 * border)
    }

    /**
     * [layer]'s box at scale 1, border included, on a canvas whose short edge is [shortEdge] pixels: its long edge is
     * [BASE_LONG_EDGE] of it.
     */
    fun frameSize(layer: MediaOverlay, shortEdge: Float): SizeF {
        val frame = sourceFrameSize(layer)
        val scale = BASE_LONG_EDGE * shortEdge / max(frame.width, frame.height)
        return SizeF(frame.width * scale, frame.height * scale)
    }

    /**
     * The size to draw [layer]'s frames at, border included, for a [canvas]-sized video: as large as the canvas could
     * show it, but no larger than its file. Both sides are even and at least 2.
     */
    fun drawnSize(layer: MediaOverlay, canvas: Size): Size {
        val frame = sourceFrameSize(layer)
        val longEdge = max(frame.width, frame.height)
        val scale = min(1f, max(canvas.width, canvas.height) / longEdge)
        return Size(even(frame.width * scale), even(frame.height * scale))
    }

    /** How [layer]'s frames are drawn into a [drawn]-sized frame of their own (see [drawnSize]). */
    fun look(layer: MediaOverlay, drawn: Size): LayerLook {
        val frame = sourceFrameSize(layer)
        val scale = drawn.width / frame.width
        val border = borderPixels(layer) * scale
        val inside = RectF(border, border, drawn.width - border, drawn.height - border)
        return LayerLook(
            shape = layer.shape,
            inside = inside,
            border = border,
            borderColor = layer.borderColor,
            corner = if (layer.shape == ImageShape.ROUNDED) CORNER * min(inside.width, inside.height) else 0f,
            region = shownRegion(layer),
        )
    }

    /**
     * How round the outside of [layer]'s frame is, border included, where the frame is [box] large (see [frameSize]):
     * the radius of its corners there, 0 for square ones and half the box's short side for a circle.
     */
    fun outerCorner(layer: MediaOverlay, box: SizeF): Float {
        val picture = pictureSize(layer)
        val side = min(picture.width, picture.height)
        // As the layer's frames are drawn: see look() and LayerFrame.
        val corner = when (layer.shape) {
            ImageShape.RECTANGLE -> 0f
            ImageShape.ROUNDED -> CORNER * side
            ImageShape.CIRCLE -> side / 2f
        }
        if (corner <= 0f) return 0f
        val scale = box.width / sourceFrameSize(layer).width
        return min((min(corner, side / 2f) + borderPixels(layer, picture)) * scale, min(box.width, box.height) / 2f)
    }

    /** A border of [color]: picking a color for a layer without one gives it one. */
    fun setBorderColor(layer: MediaOverlay, color: Rgba): MediaOverlay =
        layer.copy(borderColor = color, border = if (layer.border > 0f) layer.border else DEFAULT_BORDER)

    private fun even(value: Float): Int = max(2, (value / 2).roundToInt() * 2)

    /** The size assumed for a file whose size isn't known. */
    private const val UNKNOWN_WIDTH = 1920
    private const val UNKNOWN_HEIGHT = 1080
}

/**
 * How a layer's picture is framed in a frame of its own, in that frame's pixels with y going down: the part of the
 * file in [region] fills [inside], and [border] pixels of [borderColor] go around it in the frame's [shape]. Outside
 * the shape, the frame is clear.
 */
data class LayerLook(
    val shape: ImageShape,
    val inside: RectF,
    val border: Float,
    val borderColor: Rgba,
    /** The inside corners' radius, for a rounded frame. The border's outside corners are [border] rounder. */
    val corner: Float,
    /** The part of the upright file shown, in fractions of it. */
    val region: NormalizedRect,
)

/**
 * A picture-in-picture layer as preview and export composite it: its file plays in a frame of its own, [drawnSize]
 * pixels large, which is then placed over the main video as [placementAt] says.
 */
data class LayerPlan(
    /** The layer, ending where its file or the timeline does if that's sooner. */
    val overlay: MediaOverlay,
    /** Its box at scale 1, border included, in canvas pixels. */
    val frame: SizeF,
    /** The size its frames are drawn at, border included (see [MediaLayers.drawnSize]). */
    val drawnSize: Size,
) {
    val startUs: Long get() = overlay.startUs
    val endUs: Long get() = overlay.endUs
    val lengthUs: Long get() = overlay.endUs - overlay.startUs

    /** The part of a video that plays. */
    val sourceStartUs: Long get() = overlay.trimStartUs
    val sourceEndUs: Long get() = overlay.trimStartUs + lengthUs

    /** How its frames are drawn into [drawnSize]. */
    val look: LayerLook get() = MediaLayers.look(overlay, drawnSize)

    /**
     * Where it goes over the video at [timelineUs], in the compositor's terms (see [LayerPlacement]): where its
     * motion puts it, and hidden outside its time.
     */
    fun placementAt(timelineUs: Long): LayerPlacement {
        if (timelineUs < startUs || timelineUs >= endUs) return LayerPlacement.HIDDEN
        val pose = OverlayMotion.poseAt(overlay, timelineUs)
        val transform = pose.transform
        if (pose.opacity <= 0f || transform.scale <= 0f) return LayerPlacement.HIDDEN
        return LayerPlacement(
            x = 2f * transform.centerX - 1f,
            y = 1f - 2f * transform.centerY,
            scale = transform.scale * frame.width / drawnSize.width,
            // Overlays turn clockwise as the canvas sees them; the compositor's y goes up, so its angles go the other way.
            rotationDegrees = -transform.rotationDegrees,
            alpha = pose.opacity.coerceIn(0f, 1f),
        )
    }

    companion object {
        /** [layer] on a [canvas]-sized video [totalUs] long, or null when none of it shows. */
        fun of(layer: MediaOverlay, canvas: Size, totalUs: Long): LayerPlan? {
            val fileEnd = if (layer.isVideo) layer.startUs + layer.maxLengthUs else Long.MAX_VALUE
            val end = minOf(layer.endUs, totalUs, fileEnd)
            if (layer.startUs < 0 || end - layer.startUs < MIN_LENGTH_US) return null
            val shown = if (end == layer.endUs) layer else layer.copy(endUs = end)
            return LayerPlan(
                overlay = shown,
                frame = MediaLayers.frameSize(shown, min(canvas.width, canvas.height).toFloat()),
                drawnSize = MediaLayers.drawnSize(shown, canvas),
            )
        }

        /** Shorter than a frame: not worth playing. */
        const val MIN_LENGTH_US: Long = 10_000L
    }
}

/**
 * Where a layer's frame goes over the video, in the compositor's terms: its middle at ([x], [y]), from -1 to 1 with y
 * going up; [scale] times its own size in pixels; turned [rotationDegrees] counterclockwise; and [alpha] solid.
 */
data class LayerPlacement(
    val x: Float,
    val y: Float,
    val scale: Float,
    val rotationDegrees: Float,
    val alpha: Float,
) {
    companion object {
        /** Nowhere to be seen. */
        val HIDDEN: LayerPlacement = LayerPlacement(0f, 0f, 1f, 0f, 0f)
    }
}
