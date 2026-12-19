package io.github.sophanitkeo.editingapp.photo

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.createBitmap
import io.github.sophanitkeo.editingapp.core.model.ImageOverlay
import io.github.sophanitkeo.editingapp.core.model.ImageShape
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.photo.ImageLayers
import io.github.sophanitkeo.editingapp.render.LayerImages
import io.github.sophanitkeo.editingapp.render.LayerPicture
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** The pictures of a project's photo layers, made for one export at the size they're drawn at there. */
class PreparedLayers(private val pictures: Map<String, LayerPicture>) : LayerImages {
    override fun picture(layer: ImageOverlay): LayerPicture? = pictures[layer.id]

    /** Frees the pictures, once the export is drawn. */
    fun recycle() {
        pictures.values.forEach { it.bitmap.recycle() }
    }

    companion object {
        val NONE: PreparedLayers = PreparedLayers(emptyMap())
    }
}

/**
 * Draws photo layers: the part of the photo shown, cut out around the person or framed in its shape, with its border
 * or outline and its soft shadow. The layer's opacity is left to whoever draws the picture.
 */
object LayerPictures {

    /** The shadow's blur, as a share of the frame's short edge. */
    const val SHADOW_RADIUS: Float = 0.035f

    /** How far the shadow falls below, as a share of the frame's short edge. */
    const val SHADOW_DROP: Float = 0.015f

    /** The shadow's darkness, 0..255. */
    const val SHADOW_ALPHA: Int = 0x8C

    /** Where an outline is stamped around a cut-out person, as shares of its width: filled in from the outside in. */
    private val OUTLINE_RINGS = floatArrayOf(1f, 2f / 3f, 1f / 3f)

    /** Stamps along each ring of an outline are about this many pixels apart. */
    private const val OUTLINE_STEP = 3f

    /**
     * [layer] drawn with its frame's long edge [longEdge] pixels. [photo] holds part of the upright photo, at least
     * the part the layer shows (see [ImageLayers.shownRegion]); [mask], when there is one, marks the person across the
     * whole upright photo (alpha: 255 on them), for a cut-out.
     */
    fun draw(layer: ImageOverlay, photo: DecodedPhoto, mask: Bitmap?, longEdge: Int): LayerPicture {
        val region = ImageLayers.shownRegion(layer)
        val source = ImageLayers.pictureSize(layer)
        val sourceBorder = ImageLayers.borderPixels(layer, source)
        val scale = max(1, longEdge) / max(source.width + 2 * sourceBorder, source.height + 2 * sourceBorder)
        val width = max(1, (source.width * scale).roundToInt())
        val height = max(1, (source.height * scale).roundToInt())
        val border = sourceBorder * scale
        val frameWidth = width + 2 * border
        val frameHeight = height + 2 * border
        val shortEdge = min(frameWidth, frameHeight)
        val blur = if (layer.shadow) SHADOW_RADIUS * shortEdge else 0f
        val drop = if (layer.shadow) SHADOW_DROP * shortEdge else 0f
        val margin = if (layer.shadow) ceil(blur + drop).toInt() + 2 else 1
        val totalWidth = ceil(frameWidth).toInt() + 2 * margin
        val totalHeight = ceil(frameHeight).toInt() + 2 * margin
        val frame = RectF(margin.toFloat(), margin.toFloat(), margin + frameWidth, margin + frameHeight)
        val inside = RectF(frame.left + border, frame.top + border, frame.left + border + width, frame.top + border + height)

        val shown = shownPart(photo, region, width, height)
        val cutOut = layer.cutOut && mask != null
        if (cutOut) cutOut(shown, mask, region)

        val content = createBitmap(totalWidth, totalHeight)
        val canvas = Canvas(content)
        if (cutOut) {
            if (border > 0f) outline(canvas, shown, inside, border, layer.borderColor.argb)
            canvas.drawBitmap(shown, inside.left, inside.top, SMOOTH)
        } else {
            framed(canvas, shown, frame, inside, border, layer)
        }
        shown.recycle()
        if (!layer.shadow) return LayerPicture(content, frame)
        return LayerPicture(withShadow(content, blur, drop), frame)
    }

    /** The [region] of the upright photo held in [photo], as a new [width]×[height] bitmap. */
    private fun shownPart(photo: DecodedPhoto, region: NormalizedRect, width: Int, height: Int): Bitmap {
        val held = photo.region
        val bitmap = photo.bitmap
        val sx = bitmap.width / held.width
        val sy = bitmap.height / held.height
        val src = RectF(
            (region.left - held.left) * sx,
            (region.top - held.top) * sy,
            (region.right - held.left) * sx,
            (region.bottom - held.top) * sy,
        )
        val part = createBitmap(width, height)
        val matrix = Matrix().apply { setRectToRect(src, RectF(0f, 0f, width.toFloat(), height.toFloat()), Matrix.ScaleToFit.FILL) }
        Canvas(part).drawBitmap(bitmap, matrix, SMOOTH)
        return part
    }

    /** Keeps only the person in [part], which shows [region] of the upright photo that [mask] covers whole. */
    private fun cutOut(part: Bitmap, mask: Bitmap, region: NormalizedRect) {
        val src = RectF(region.left * mask.width, region.top * mask.height, region.right * mask.width, region.bottom * mask.height)
        val matrix = Matrix().apply {
            setRectToRect(src, RectF(0f, 0f, part.width.toFloat(), part.height.toFloat()), Matrix.ScaleToFit.FILL)
        }
        // The person's shape over the part, as a picture: an alpha-only mask draws only where it's opaque, so on its
        // own it would never clear what's around the person.
        val shape = createBitmap(part.width, part.height)
        Canvas(shape).drawBitmap(mask, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
        part.setHasAlpha(true)
        Canvas(part).drawBitmap(shape, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        shape.recycle()
    }

    /**
     * An outline [width] pixels wide around the person in [cutOut], drawn at [at]: the person's shape stamped in
     * [color] all around them, on rings from the outline's edge in.
     */
    private fun outline(canvas: Canvas, cutOut: Bitmap, at: RectF, width: Float, color: Int) {
        val shape = cutOut.extractAlpha()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.color = color }
        for (ring in OUTLINE_RINGS) {
            val radius = width * ring
            val stamps = max(8, ceil(2 * PI * radius / OUTLINE_STEP).toInt())
            for (i in 0 until stamps) {
                val angle = 2 * PI * i / stamps
                canvas.drawBitmap(shape, at.left + radius * cos(angle).toFloat(), at.top + radius * sin(angle).toFloat(), paint)
            }
        }
        shape.recycle()
    }

    /** [shown] in its frame: the border in the frame's shape, then the photo inside it. */
    private fun framed(canvas: Canvas, shown: Bitmap, frame: RectF, inside: RectF, border: Float, layer: ImageOverlay) {
        val corner = ImageLayers.CORNER * min(inside.width(), inside.height())
        if (border > 0f) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = layer.borderColor.argb }
            when (layer.shape) {
                ImageShape.RECTANGLE -> canvas.drawRect(frame, paint)
                ImageShape.ROUNDED -> canvas.drawRoundRect(frame, corner + border, corner + border, paint)
                ImageShape.CIRCLE -> canvas.drawOval(frame, paint)
            }
        }
        if (layer.shape == ImageShape.RECTANGLE) {
            canvas.drawBitmap(shown, null, inside, SMOOTH)
            return
        }
        // A shader keeps the shape's edge smooth, where clipping wouldn't.
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            shader = BitmapShader(shown, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(Matrix().apply { setTranslate(inside.left, inside.top) })
            }
        }
        when (layer.shape) {
            ImageShape.ROUNDED -> canvas.drawRoundRect(inside, corner, corner, paint)
            else -> canvas.drawOval(inside, paint)
        }
    }

    /** [content] over a soft shadow of itself, [blur] pixels wide and [drop] pixels lower. [content] is recycled. */
    private fun withShadow(content: Bitmap, blur: Float, drop: Float): Bitmap {
        val offset = IntArray(2)
        val shadow = content.extractAlpha(Paint().apply { maskFilter = BlurMaskFilter(max(1f, blur), BlurMaskFilter.Blur.NORMAL) }, offset)
        val result = createBitmap(content.width, content.height)
        Canvas(result).apply {
            drawBitmap(shadow, offset[0].toFloat(), offset[1] + drop, Paint().apply { color = SHADOW_ALPHA shl 24 })
            drawBitmap(content, 0f, 0f, null)
        }
        shadow.recycle()
        content.recycle()
        return result
    }

    /** Where the person is in [mask], an [Bitmap.Config.ALPHA_8] mask of the whole upright photo; null if nowhere. */
    fun personBounds(mask: Bitmap): NormalizedRect? {
        val alpha = if (mask.config == Bitmap.Config.ALPHA_8) mask else mask.extractAlpha()
        val buffer = ByteBuffer.allocate(alpha.rowBytes * alpha.height)
        alpha.copyPixelsToBuffer(buffer)
        val bounds = ImageLayers.personBounds(buffer.array(), alpha.width, alpha.height, alpha.rowBytes)
        if (alpha !== mask) alpha.recycle()
        return bounds
    }

    private val SMOOTH = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
}
