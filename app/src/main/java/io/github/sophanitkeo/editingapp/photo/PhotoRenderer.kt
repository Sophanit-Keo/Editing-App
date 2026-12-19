package io.github.sophanitkeo.editingapp.photo

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.core.graphics.createBitmap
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
import io.github.sophanitkeo.editingapp.core.activity.ActivityTrack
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
     * overlays that have nothing to show yet are drawn faded, as in the editor. Routes are drawn from [track], the
     * linked watch activity's data.
     */
    fun render(
        project: PhotoProject,
        photo: DecodedPhoto,
        width: Int,
        height: Int,
        mask: Bitmap? = null,
        placeholders: Boolean = false,
        track: ActivityTrack? = null,
    ): Bitmap {
        val output = renderPhoto(project, photo, width, height, mask)
        overlays.draw(Canvas(output), PhotoScene.of(project, track), OverlayTarget(width, height, placeholders))
        return output
    }

    /** [project]'s photo with its edits, as [render] draws it, without the overlays. */
    fun renderPhoto(project: PhotoProject, photo: DecodedPhoto, width: Int, height: Int, mask: Bitmap? = null): Bitmap {
        val output = createBitmap(width, height)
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
        val blurRadius = strength * MAX_BLUR * photoShortEdge
        val changes = when (focus.mode) {
            FocusMode.NONE -> false
            FocusMode.BLUR_BACKGROUND -> blurRadius >= PixelEffects.MIN_BLUR_RADIUS
            FocusMode.SPOTLIGHT -> strength > 0f
        }
        if (!changes) return
        // The athlete, cut out of the photo before the background changes.
        val subject = createBitmap(image.width, image.height)
        Canvas(subject).apply {
            drawBitmap(mask, maskMatrix, Paint(Paint.FILTER_BITMAP_FLAG))
            drawBitmap(image, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN) })
        }
        // Photos decoded from JPEGs have no alpha, so cutting out of them would only darken them: they get alpha
        // for a while. Once the athlete is back, every pixel is opaque again.
        val hadAlpha = image.hasAlpha()
        when (focus.mode) {
            FocusMode.BLUR_BACKGROUND -> {
                // The athlete is taken out of the background before it's blurred, and the gap filled from around it:
                // blurred with the background, the athlete would smear into it as a dark halo.
                image.setHasAlpha(true)
                val cutOut = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
                Canvas(image).drawBitmap(mask, maskMatrix, cutOut)
                PixelEffects.blur(image, blurRadius, weighted = true)
            }
            FocusMode.SPOTLIGHT -> PixelEffects.applyColorMatrix(image, spotlight(strength))
            FocusMode.NONE -> Unit
        }
        Canvas(image).drawBitmap(subject, 0f, 0f, null)
        subject.recycle()
        image.setHasAlpha(hadAlpha)
    }

    /**
     * A copy of [photo] with [focus] applied, for the editor's preview. [mask] marks the athlete across the whole
     * upright photo, of which [photo] holds a region. [photo] itself is left as it is.
     */
    fun focused(photo: DecodedPhoto, mask: Bitmap, focus: FocusEffect): DecodedPhoto {
        val bitmap = photo.bitmap.copy(Bitmap.Config.ARGB_8888, true) ?: return photo
        val region = photo.region
        // The whole photo's size in the bitmap's pixels.
        val photoWidth = bitmap.width / region.width
        val photoHeight = bitmap.height / region.height
        val maskMatrix = Matrix().apply {
            setScale(photoWidth / mask.width, photoHeight / mask.height)
            postTranslate(-region.left * photoWidth, -region.top * photoHeight)
        }
        apply(bitmap, mask, maskMatrix, focus, min(photoWidth, photoHeight))
        return DecodedPhoto(bitmap, region)
    }

    /** The background of a spotlight: faded toward gray and darkened, more so with [strength]. */
    fun spotlight(strength: Float): ColorMatrix {
        val light = 1f - 0.65f * strength
        return ColorMatrix.saturation(1f - 0.85f * strength).then(ColorMatrix.scale(light, light, light))
    }
}

/** This transform as an Android [Matrix]. */
fun Affine.toMatrix(): Matrix = Matrix().apply { setValues(toMatrixValues()) }
