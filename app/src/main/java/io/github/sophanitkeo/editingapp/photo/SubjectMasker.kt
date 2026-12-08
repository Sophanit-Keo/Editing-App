package io.github.sophanitkeo.editingapp.photo

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.FloatBuffer
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** What looking for the athlete in a photo found. */
sealed interface SubjectMask {
    /**
     * Where the athlete is: an [android.graphics.Bitmap.Config.ALPHA_8] bitmap covering the whole upright photo, 255
     * where the athlete surely is and 0 where they surely aren't.
     */
    class Found(val mask: Bitmap) : SubjectMask

    /** Nothing in the photo stands out as its subject. */
    data object NoSubject : SubjectMask

    /** Google Play services is still downloading what's needed: worth trying again in a moment. */
    data object NotReady : SubjectMask

    /** This phone can't do it: it has no Google Play services, or not a version that can. */
    data object Unsupported : SubjectMask

    /** It went wrong this time. */
    data object Failed : SubjectMask
}

/** Finds the athlete in a photo, for the focus tool. */
fun interface SubjectMasker {
    /** Looks for the subject of [photo], the whole photo upright. */
    suspend fun mask(photo: Bitmap): SubjectMask
}

/**
 * Finds the athlete with ML Kit's subject segmentation, which runs on the phone. Google Play services downloads its
 * model when the app is installed from the Play Store, or else on first use: until then it finds nothing.
 */
class MlKitSubjectMasker(private val context: Context) : SubjectMasker {

    override suspend fun mask(photo: Bitmap): SubjectMask {
        val services = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context)
        if (services != ConnectionResult.SUCCESS) return SubjectMask.Unsupported
        val input = withContext(Dispatchers.Default) { SubjectMasks.modelInput(photo) }
        val segmenter = SubjectSegmentation.getClient(
            SubjectSegmenterOptions.Builder().enableForegroundConfidenceMask().build(),
        )
        return try {
            val result = segmenter.process(InputImage.fromBitmap(input, 0)).await()
            // Without its model, the segmenter answers with no mask at all.
            val confidences = result.foregroundConfidenceMask ?: return SubjectMask.NotReady
            withContext(Dispatchers.Default) {
                SubjectMasks.fromConfidences(confidences, input.width, input.height)
            }?.let(SubjectMask::Found) ?: SubjectMask.NoSubject
        } catch (e: CancellationException) {
            throw e
        } catch (e: MlKitException) {
            Log.w(TAG, "Subject segmentation failed (${e.errorCode})", e)
            if (e.errorCode == MlKitException.UNAVAILABLE) SubjectMask.NotReady else SubjectMask.Failed
        } catch (e: Exception) {
            Log.w(TAG, "Subject segmentation failed", e)
            SubjectMask.Failed
        } finally {
            segmenter.close()
            if (input !== photo) input.recycle()
        }
    }

    private companion object {
        const val TAG = "MlKitSubjectMasker"
    }
}

/** Preparing photos for the segmenter, and reading its answer. */
internal object SubjectMasks {

    /** The segmenter wants at least this many pixels on the short edge to be accurate. */
    const val MIN_MODEL_EDGE: Int = 512

    /** More than this on the long edge only makes it slower: the mask's edges are soft anyway. */
    const val MAX_MODEL_EDGE: Int = 1280

    /** A pixel this sure counts as the athlete's. */
    const val SURE: Float = 0.5f

    /** Less of the photo than this is a speck, not an athlete. */
    const val MIN_SUBJECT_FRACTION: Float = 0.002f

    /** [photo] at a size the segmenter works well with: [photo] itself if it already is. */
    fun modelInput(photo: Bitmap): Bitmap {
        val longEdge = max(photo.width, photo.height)
        val shortEdge = min(photo.width, photo.height)
        var scale = min(1f, MAX_MODEL_EDGE.toFloat() / longEdge)
        if (shortEdge * scale < MIN_MODEL_EDGE) scale = min(1f, MIN_MODEL_EDGE.toFloat() / shortEdge)
        if (scale >= 1f && photo.config == Bitmap.Config.ARGB_8888) return photo
        val width = max(1, (photo.width * scale).roundToInt())
        val height = max(1, (photo.height * scale).roundToInt())
        val scaled = photo.scale(width, height)
        if (scaled.config == Bitmap.Config.ARGB_8888) return scaled
        val converted = scaled.copy(Bitmap.Config.ARGB_8888, false)
        if (scaled !== photo) scaled.recycle()
        return converted
    }

    /**
     * A mask from the segmenter's [confidences]: one per pixel of a [width]×[height] image, row by row, from 0 (not
     * the subject) to 1. Null when too little of the image is surely the subject.
     */
    fun fromConfidences(confidences: FloatBuffer, width: Int, height: Int): Bitmap? {
        val count = width * height
        val values = confidences.duplicate().apply { rewind() }
        if (width <= 0 || height <= 0 || values.remaining() < count) return null
        val mask = createBitmap(width, height, Bitmap.Config.ALPHA_8)
        val rowBytes = mask.rowBytes
        val bytes = ByteArray(rowBytes * height)
        var sure = 0
        for (y in 0 until height) {
            val row = y * rowBytes
            for (x in 0 until width) {
                val confidence = values.get().coerceIn(0f, 1f)
                if (confidence >= SURE) sure++
                bytes[row + x] = (confidence * 255f + 0.5f).toInt().toByte()
            }
        }
        if (sure < count * MIN_SUBJECT_FRACTION) {
            mask.recycle()
            return null
        }
        mask.copyPixelsFromBuffer(ByteBuffer.wrap(bytes))
        return mask
    }
}

/** Waits for a Google Play services task. */
private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { continuation ->
    addOnSuccessListener { continuation.resume(it) }
    addOnFailureListener { continuation.resumeWithException(it) }
    addOnCanceledListener { continuation.cancel() }
}
