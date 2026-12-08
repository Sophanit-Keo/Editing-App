package io.github.sophanitkeo.editingapp.photo

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import io.github.sophanitkeo.editingapp.core.look.ColorMatrix
import io.github.sophanitkeo.editingapp.core.look.LookMatrix
import io.github.sophanitkeo.editingapp.core.model.FocusEffect
import io.github.sophanitkeo.editingapp.core.model.FocusMode
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.photo.Affine
import io.github.sophanitkeo.editingapp.core.photo.PhotoGeometry
import io.github.sophanitkeo.editingapp.core.photo.PhotoScene
import io.github.sophanitkeo.editingapp.render.FramePainter
import io.github.sophanitkeo.editingapp.render.OverlayRenderer
import io.github.sophanitkeo.editingapp.render.OverlayTarget
import kotlin.math.min

/**
 * Draws an edited photo: turned, mirrored and cropped, then its focus effect, look, vignette and overlays, in the
 * order the editor's preview shows them. Exports use it.
 *
 * Not thread-safe, like the [OverlayRenderer] it draws overlays with.
 */
class PhotoRenderer(private val overlays: OverlayRenderer) {

    /**
     * [project] drawn on a new [width]×[height] bitmap from [photo]. The focus effect needs [mask], which marks the
     * athlete across the whole upright photo; without one, the photo is drawn without it. With [placeholders],
     * overlays that have nothing to show yet are drawn faded, as in the editor.
     */
    fun render(
        project: PhotoProject,
        photo: DecodedPhoto,
        width: Int,
        height: Int,
        mask: Bitmap? = null,
        placeholders: Boolean = false,
    ): Bitmap {
        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(Color.BLACK)
        val w = width.toFloat()
        val h = height.toFloat()
        val transform = PhotoGeometry.drawTransform(project, photo.region, photo.bitmap.width, photo.bitmap.height, w, h)
        canvas.drawBitmap(photo.bitmap, transform.toMatrix(), BITMAP_PAINT)
        if (mask != null) {
            val maskTransform = PhotoGeometry.drawTransform(project, NormalizedRect.FULL, mask.width, mask.height, w, h)
            // The whole photo as shown, in output pixels: blurs are measured against it, so cropping doesn't change them.
            val crop = project.crop.rect
            val photoShortEdge = min(w / crop.width, h / crop.height)
            FocusPainter.apply(output, mask, maskTransform.toMatrix(), project.focus, photoShortEdge)
        }
        PixelEffects.applyColorMatrix(output, LookMatrix.forLook(project.look))
        FramePainter.paint(canvas, width, height, NormalizedRect.FULL, Rgba.BLACK, project.look.adjustments.vignette)
        overlays.draw(canvas, PhotoScene.of(project), OverlayTarget(width, height, placeholders))
        return output
    }

    private companion object {
        val BITMAP_PAINT = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    }
}

/**
 * Focus on the athlete: everything else blurred, or darkened and faded. The athlete is wherever a mask says, with
 * soft edges where it's unsure.
 */
object FocusPainter {

    /** How far the background blurs at full strength, as a part of the photo's short edge. */
    const val MAX_BLUR: Float = 0.035f

    /**
     * Applies [focus] to [image] (mutable) where its [mask] (alpha: 255 on the athlete, 0 elsewhere) is clear.
     * [maskMatrix] maps the mask's pixels onto the image's, and [photoShortEdge] is the short edge of the whole
     * photo in the image's pixels, which sets how far a blur reaches.
     */
    fun apply(image: Bitmap, mask: Bitmap, maskMatrix: Matrix, focus: FocusEffect, photoShortEdge: Float) {
        val strength = focus.strength.coerceIn(0f, 1f)
        if (focus.mode == FocusMode.NONE || strength == 0f) return
        // The athlete, cut out of the photo before the background changes.
        val subject = Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888)
        Canvas(subject).apply {
            drawBitmap(mask, maskMatrix, Paint(Paint.FILTER_BITMAP_FLAG))
            drawBitmap(image, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN) })
        }
        when (focus.mode) {
            FocusMode.BLUR_BACKGROUND -> PixelEffects.blur(image, strength * MAX_BLUR * photoShortEdge)
            FocusMode.SPOTLIGHT -> PixelEffects.applyColorMatrix(image, spotlight(strength))
            FocusMode.NONE -> Unit
        }
        Canvas(image).drawBitmap(subject, 0f, 0f, null)
        subject.recycle()
    }

    /** The background of a spotlight: faded toward gray and darkened, more so with [strength]. */
    fun spotlight(strength: Float): ColorMatrix {
        val light = 1f - 0.65f * strength
        return ColorMatrix.saturation(1f - 0.85f * strength).then(ColorMatrix.scale(light, light, light))
    }
}

/** This transform as an Android [Matrix]. */
fun Affine.toMatrix(): Matrix = Matrix().apply { setValues(toMatrixValues()) }
