package io.github.sophanitkeo.editingapp.media

import android.content.Context
import android.graphics.Bitmap
import androidx.annotation.OptIn
import androidx.core.graphics.scale
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.inspector.frame.FrameExtractor
import io.github.sophanitkeo.editingapp.core.model.Size
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.max
import kotlin.math.roundToInt

/** Saves single video frames as JPEG stills, for freeze frames. */
@OptIn(UnstableApi::class)
class FrameGrabber(private val context: Context) {

    /**
     * Saves the frame of the video at [uri] shown at [sourceUs] into [target], no larger than [maxLongEdge] pixels on
     * its long side. Returns the size of the saved picture.
     *
     * @throws IOException when the frame can't be read or saved.
     */
    suspend fun grab(uri: String, sourceUs: Long, target: File, maxLongEdge: Int = MAX_LONG_EDGE): Size {
        // The extractor must stay on one thread; the main thread has a Looper for it.
        val frame = withContext(Dispatchers.Main) {
            FrameExtractor.Builder(context, MediaItem.fromUri(uri))
                .setSeekParameters(SeekParameters.EXACT)
                .build()
                .use { extractor ->
                    try {
                        extractor.getFrame(Util.usToMs(sourceUs)).await()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: IOException) {
                        throw e
                    } catch (e: Exception) {
                        throw IOException("Couldn't read the frame at $sourceUs µs of $uri", e)
                    }
                }
        }
        return withContext(Dispatchers.IO) {
            val still = frame.bitmap.scaledToFit(maxLongEdge)
            target.parentFile?.mkdirs()
            val partial = File(target.parentFile, target.name + ".partial")
            partial.outputStream().use { out ->
                if (!still.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)) throw IOException("Couldn't encode $target")
            }
            if (!partial.renameTo(target)) {
                partial.delete()
                throw IOException("Couldn't save $target")
            }
            Size(still.width, still.height)
        }
    }

    private fun Bitmap.scaledToFit(maxLongEdge: Int): Bitmap {
        val longEdge = max(width, height)
        if (longEdge <= maxLongEdge) return this
        val factor = maxLongEdge.toFloat() / longEdge
        return scale((width * factor).roundToInt().coerceAtLeast(1), (height * factor).roundToInt().coerceAtLeast(1))
    }

    companion object {
        /** 4K's short edge: sharp enough for any export, without huge files. */
        const val MAX_LONG_EDGE: Int = 3840

        private const val JPEG_QUALITY = 92
    }
}
