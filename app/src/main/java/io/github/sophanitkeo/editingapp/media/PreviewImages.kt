package io.github.sophanitkeo.editingapp.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.LruCache
import androidx.annotation.OptIn
import androidx.annotation.VisibleForTesting
import androidx.exifinterface.media.ExifInterface
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceUtil
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.image.BitmapFactoryImageDecoder
import androidx.media3.exoplayer.image.ExternallyLoadedImageDecoder
import androidx.media3.exoplayer.image.ImageDecoder
import androidx.media3.exoplayer.source.ExternalLoader
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.ListeningExecutorService
import com.google.common.util.concurrent.MoreExecutors
import io.github.sophanitkeo.editingapp.core.model.FitMode
import io.github.sophanitkeo.editingapp.core.model.Framing
import io.github.sophanitkeo.editingapp.core.model.MediaKind
import io.github.sophanitkeo.editingapp.core.model.Size
import io.github.sophanitkeo.editingapp.core.photo.PhotoGeometry
import io.github.sophanitkeo.editingapp.core.render.CanvasMath
import io.github.sophanitkeo.editingapp.core.render.RenderPlan
import java.io.ByteArrayInputStream
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.ThreadFactory
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sqrt

/**
 * The stills the preview plays, decoded the way the preview needs them. Media3 on its own decodes a photo at full
 * size (a 12-megapixel photo takes 48 MB) every time its clip starts or the playhead moves onto it, which stalls
 * playback at every photo. Here each photo is decoded once, only as large as the preview shows it, ahead of time
 * while the clip before it plays, and kept for the next time.
 *
 * Media3 asks for a still twice: as [ExternalLoader] when it gets the still's clip ready, a few seconds ahead,
 * which is when decoding starts; and as the [ExternallyLoadedImageDecoder.BitmapResolver] behind [decoderFactory]
 * when the clip is about to show. Only stills given the type [MimeTypes.APPLICATION_EXTERNALLY_LOADED_IMAGE] come
 * here (see [CompositionFactory]).
 *
 * A photo its clip zooms into is decoded larger, so it stays sharp zoomed in, up to [MAX_PIXELS].
 *
 * Exports decode stills at full size, through Media3: this is for the preview only. The pictures match: turned
 * upright as the camera's orientation tag says, like Media3 does, and scaled by the same factor on both sides.
 */
@OptIn(UnstableApi::class)
class PreviewImages(context: Context, maxBytes: Int = defaultMaxBytes()) :
    ExternalLoader,
    ExternallyLoadedImageDecoder.BitmapResolver {

    private val appContext = context.applicationContext
    private val dataSources = DefaultDataSource.Factory(appContext)
    private val executor: ListeningExecutorService =
        MoreExecutors.listeningDecorator(Executors.newFixedThreadPool(DECODE_THREADS, DecodeThreads))

    private val lock = Any()
    private val cache = object : LruCache<String, Bitmap>(maxBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    // Guarded by lock, like the cache: a still asked for while it's decoding waits for the same decode.
    private val decoding = HashMap<String, ListenableFuture<Bitmap>>()

    @Volatile private var canvas = Canvas(Size(DEFAULT_CANVAS_WIDTH, DEFAULT_CANVAS_HEIGHT), FitMode.FILL, emptyMap())

    /** Decodes stills in the preview's way, and leaves any other image to Media3's own decoder. */
    val decoderFactory: ImageDecoder.Factory =
        StillDecoders(
            ExternallyLoadedImageDecoder.Factory(this),
            BitmapFactoryImageDecoder.Factory(appContext).setMaxOutputSize(MAX_LONG_EDGE),
        )

    /**
     * The frame the stills are shown in, [width]×[height] pixels: photos are decoded no larger than it needs. [zooms]
     * says how many times larger to decode the stills that are zoomed into, by their address (see [zooms]).
     */
    fun setCanvas(width: Int, height: Int, fit: FitMode, zooms: Map<String, Float> = emptyMap()) {
        canvas = Canvas(Size(width, height), fit, zooms)
    }

    override fun load(loadRequest: ExternalLoader.LoadRequest): ListenableFuture<*> {
        // Media3 cancels the load when it lets go of the clip, after a seek, say; the decoded photo stays useful.
        val decode = Futures.nonCancellationPropagating(bitmap(loadRequest.uri))
        // A file that can't be read stops the preview as a missing file. One that reads but doesn't decode gets
        // that far, and fails when it's due on screen, as a picture that can't be played.
        return Futures.catching(decode, UndecodableImageException::class.java, { null }, MoreExecutors.directExecutor())
    }

    override fun resolve(request: ExternallyLoadedImageDecoder.ExternalImageRequest): ListenableFuture<Bitmap> =
        // Media3 recycles the bitmap once it has drawn it, so it gets a copy and the cache keeps the original.
        Futures.transform(
            Futures.nonCancellationPropagating(bitmap(request.uri)),
            { it.copy(Bitmap.Config.ARGB_8888, false) ?: throw IOException("Out of memory for a copy of ${request.uri}") },
            executor,
        )

    /** Lets go of the decoded photos, for something that needs the memory more, such as an export. */
    fun clear() {
        synchronized(lock) { cache.evictAll() }
    }

    fun release() {
        clear()
        executor.shutdownNow()
    }

    private fun bitmap(uri: Uri): ListenableFuture<Bitmap> {
        val canvas = canvas
        val zoom = canvas.zooms[uri.toString()] ?: 1f
        val key = "$uri ${canvas.size.width}x${canvas.size.height} ${canvas.fit} $zoom"
        synchronized(lock) {
            cache.get(key)?.let { return Futures.immediateFuture(it) }
            decoding[key]?.let { return it }
            val future = executor.submit<Bitmap> { decode(read(uri), canvas.size, canvas.fit, uri, zoom) }
            decoding[key] = future
            future.addListener(
                {
                    synchronized(lock) {
                        decoding.remove(key)
                        // Failures aren't kept: the file may come back.
                        if (!future.isCancelled) runCatching { Futures.getDone(future) }.getOrNull()?.let { cache.put(key, it) }
                    }
                },
                MoreExecutors.directExecutor(),
            )
            return future
        }
    }

    private fun read(uri: Uri): ByteArray {
        val source = dataSources.createDataSource()
        return try {
            source.open(DataSpec(uri))
            DataSourceUtil.readToEnd(source)
        } catch (e: SecurityException) {
            throw IOException("No access to $uri", e)
        } finally {
            DataSourceUtil.closeQuietly(source)
        }
    }

    private class Canvas(val size: Size, val fit: FitMode, val zooms: Map<String, Float>)

    /**
     * Media3's decoder for stills from [PreviewImages], its usual one for any other image. Like Media3's own factories,
     * it relies on being asked about a format right before it creates the decoder for it.
     */
    private class StillDecoders(
        private val stills: ImageDecoder.Factory,
        private val others: ImageDecoder.Factory,
    ) : ImageDecoder.Factory {
        @Volatile private var lastFormat: Format? = null

        override fun supportsFormat(format: Format): Int {
            lastFormat = format
            return (if (isStill(format)) stills else others).supportsFormat(format)
        }

        override fun createImageDecoder(): ImageDecoder =
            (if (lastFormat?.let(::isStill) != false) stills else others).createImageDecoder()

        private fun isStill(format: Format) = format.sampleMimeType == MimeTypes.APPLICATION_EXTERNALLY_LOADED_IMAGE
    }

    private object DecodeThreads : ThreadFactory {
        override fun newThread(runnable: Runnable): Thread = Thread(runnable, "PreviewImages").apply { isDaemon = true }
    }

    /** The file was read, but isn't a picture this phone can decode. */
    class UndecodableImageException(uri: Uri) : IOException("Couldn't decode $uri")

    companion object {
        /** Media3's limit for stills, and a texture size every phone's GPU takes. */
        const val MAX_LONG_EDGE: Int = 4096

        /** Two photos decode at once: one due soon, one for later. */
        private const val DECODE_THREADS = 2

        private const val DEFAULT_CANVAS_WIDTH = 720
        private const val DEFAULT_CANVAS_HEIGHT = 1280

        /** The most pixels a still is decoded to, 32 MB of them. Only a zoomed-in still comes near it. */
        const val MAX_PIXELS: Long = 8_000_000

        /** How much larger than the frame a still is decoded, as far as its clips zoom in: a few steps, few decodes. */
        private val ZOOM_STEPS = floatArrayOf(1f, 1.5f, 2f, 3f, Framing.MAX_ZOOM)

        /** Zooming in this little past a step shows no blur worth decoding again for. */
        private const val ZOOM_SLACK = 0.05f

        /** A quarter of the app's memory, up to 96 MB: a dozen photos at the preview's size. */
        fun defaultMaxBytes(): Int = (Runtime.getRuntime().maxMemory() / 4).coerceAtMost(96L * 1024 * 1024).toInt()

        /**
         * How many times larger than the frame to decode each of [plan]'s stills, by address, for those its clips
         * zoom into: enough for the furthest any of them zooms in, rounded up to a step so that zooming a little
         * further doesn't decode it again.
         */
        fun zooms(plan: RenderPlan): Map<String, Float> {
            val zooms = HashMap<String, Float>()
            plan.segments.forEach { segment ->
                if (segment.kind != MediaKind.IMAGE) return@forEach
                val furthest = segment.framingKeys.fold(segment.framing.zoom) { zoom, key -> max(zoom, key.value.zoom) }
                val step = ZOOM_STEPS.firstOrNull { it >= furthest - ZOOM_SLACK } ?: ZOOM_STEPS.last()
                if (step > 1f) zooms[segment.uri] = max(step, zooms[segment.uri] ?: step)
            }
            return zooms
        }

        /**
         * Decodes the still in [bytes] upright and as large as a [canvas]-sized frame shows it with [fit], zoomed in
         * [zoom] times, and no more than [MAX_PIXELS]. Uses [uri] only in errors.
         *
         * @throws UndecodableImageException when the bytes aren't a picture this phone decodes.
         */
        @VisibleForTesting
        internal fun decode(bytes: ByteArray, canvas: Size, fit: FitMode, uri: Uri, zoom: Float = 1f): Bitmap {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw UndecodableImageException(uri)
            val rotation = rotationDegrees(bytes)
            val sideways = rotation % 180 != 0
            val upright = if (sideways) Size(bounds.outHeight, bounds.outWidth) else Size(bounds.outWidth, bounds.outHeight)
            val zoomed = Size(ceil(canvas.width * zoom).toInt(), ceil(canvas.height * zoom).toInt())
            val wanted = atMostMaxPixels(CanvasMath.stillSize(upright, zoomed, fit, MAX_LONG_EDGE))
            // As stored, before turning upright.
            val storedWidth = if (sideways) wanted.height else wanted.width
            val storedHeight = if (sideways) wanted.width else wanted.height
            val options = BitmapFactory.Options().apply {
                // Skipping pixels in powers of two is nearly free while decoding; the exact scaling comes after.
                inSampleSize = PhotoGeometry.sampleSize(max(bounds.outWidth, bounds.outHeight), max(storedWidth, storedHeight))
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: throw UndecodableImageException(uri)
            if (rotation == 0 && decoded.width == storedWidth && decoded.height == storedHeight) return decoded
            val matrix = Matrix().apply {
                setScale(storedWidth / decoded.width.toFloat(), storedHeight / decoded.height.toFloat())
                postRotate(rotation.toFloat())
            }
            val output = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            if (output !== decoded) decoded.recycle()
            return output
        }

        /** [size], scaled down if need be to at most [MAX_PIXELS]. */
        private fun atMostMaxPixels(size: Size): Size {
            val pixels = size.width.toLong() * size.height
            if (pixels <= MAX_PIXELS) return size
            val scale = sqrt(MAX_PIXELS.toDouble() / pixels)
            return Size(max(1, (size.width * scale).toInt()), max(1, (size.height * scale).toInt()))
        }

        /** How far the camera's orientation tag turns the photo, as Media3 reads it: mirroring is ignored. */
        private fun rotationDegrees(bytes: ByteArray): Int = try {
            ExifInterface(ByteArrayInputStream(bytes)).rotationDegrees
        } catch (_: IOException) {
            0
        }
    }
}
