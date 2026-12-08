package io.github.sophanitkeo.editingapp.photo

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.graphics.createBitmap
import androidx.exifinterface.media.ExifInterface
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.photo.DecodePlan
import io.github.sophanitkeo.editingapp.core.photo.PhotoGeometry
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A decoded photo: [bitmap] holds [region] of the upright photo, in its normalized coordinates. */
class DecodedPhoto(val bitmap: Bitmap, val region: NormalizedRect)

/** Reads photos upright, as their camera's orientation tag says, with no more pixels than needed. */
class PhotoDecoder(private val context: Context) {

    /**
     * Decodes [region] of the upright photo at [uri] (all of it by default), scaled down so the region's long edge
     * is at most [maxLongEdge] pixels; never scaled up. The bitmap is in sRGB and can be drawn on any canvas. Null
     * if the photo can't be read.
     */
    suspend fun decode(uri: Uri, maxLongEdge: Int, region: NormalizedRect = NormalizedRect.FULL): DecodedPhoto? =
        withContext(Dispatchers.IO) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    decodeWithImageDecoder(uri, maxLongEdge, region)
                } else {
                    decodeWithBitmapFactory(uri, maxLongEdge, region)
                }
            } catch (e: IOException) {
                Log.w(TAG, "Couldn't read the photo", e)
                null
            } catch (e: SecurityException) {
                Log.w(TAG, "No access to the photo", e)
                null
            }
        }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun decodeWithImageDecoder(uri: Uri, maxLongEdge: Int, region: NormalizedRect): DecodedPhoto {
        val source = if (uri.scheme == ContentResolver.SCHEME_FILE) {
            ImageDecoder.createSource(File(requireNotNull(uri.path)))
        } else {
            ImageDecoder.createSource(context.contentResolver, uri)
        }
        var plan: DecodePlan? = null
        // ImageDecoder turns the photo upright itself, and reports the upright size.
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val planned = PhotoGeometry.decodePlan(info.size.width, info.size.height, region, maxLongEdge)
            decoder.setTargetSize(planned.width, planned.height)
            planned.crop?.let { decoder.crop = Rect(it.left, it.top, it.right, it.bottom) }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            plan = planned
        }
        return DecodedPhoto(bitmap, plan?.region ?: NormalizedRect.FULL)
    }

    /** Android 8: decodes in power-of-two steps, then turns, cuts and scales the photo by hand. */
    private fun decodeWithBitmapFactory(uri: Uri, maxLongEdge: Int, region: NormalizedRect): DecodedPhoto? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return null
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val orientation = resolver.openInputStream(uri)?.use { stream ->
            ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL
        val sideways = orientation in SIDEWAYS
        val uprightWidth = if (sideways) bounds.outHeight else bounds.outWidth
        val uprightHeight = if (sideways) bounds.outWidth else bounds.outHeight
        val plan = PhotoGeometry.decodePlan(uprightWidth, uprightHeight, region, maxLongEdge)
        val options = BitmapFactory.Options().apply {
            inSampleSize = PhotoGeometry.sampleSize(uprightWidth, plan.width)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
        val upright = orientationMatrix(orientation)?.let { matrix ->
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } ?: decoded
        val crop = plan.crop
        val outputWidth = crop?.width ?: plan.width
        val outputHeight = crop?.height ?: plan.height
        if (crop == null && upright.width == outputWidth && upright.height == outputHeight) {
            return DecodedPhoto(upright, plan.region)
        }
        val output = createBitmap(outputWidth, outputHeight)
        val matrix = Matrix().apply {
            setScale(plan.width / upright.width.toFloat(), plan.height / upright.height.toFloat())
            postTranslate(-(crop?.left ?: 0).toFloat(), -(crop?.top ?: 0).toFloat())
        }
        Canvas(output).drawBitmap(upright, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
        upright.recycle()
        return DecodedPhoto(output, plan.region)
    }

    private companion object {
        const val TAG = "PhotoDecoder"

        /** Orientations stored on their side: their width and height swap when turned upright. */
        val SIDEWAYS = setOf(
            ExifInterface.ORIENTATION_TRANSPOSE,
            ExifInterface.ORIENTATION_ROTATE_90,
            ExifInterface.ORIENTATION_TRANSVERSE,
            ExifInterface.ORIENTATION_ROTATE_270,
        )

        /** What turns a photo stored with an EXIF [orientation] upright, or null when it already is. */
        fun orientationMatrix(orientation: Int): Matrix? = when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> Matrix().apply { setScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_180 -> Matrix().apply { setRotate(180f) }
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> Matrix().apply {
                setRotate(180f)
                postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSPOSE -> Matrix().apply {
                setRotate(90f)
                postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> Matrix().apply { setRotate(90f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> Matrix().apply {
                setRotate(-90f)
                postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> Matrix().apply { setRotate(-90f) }
            else -> null
        }
    }
}
