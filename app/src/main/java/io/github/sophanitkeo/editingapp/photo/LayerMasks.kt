package io.github.sophanitkeo.editingapp.photo

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.util.Log
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * The people cut out of photo layers: found on the phone once, then kept with the project, so opening it again or
 * saving it needs neither the time nor Google Play services. A mask covers the whole upright photo, 255 on the person.
 */
class LayerMasks(
    private val masker: SubjectMasker,
    /** Reads the whole upright photo at `uri`, its long edge at most `maxLongEdge` pixels; null if unreadable. */
    private val decode: suspend (uri: String, maxLongEdge: Int) -> DecodedPhoto?,
    /** The folder a project's files are kept in; without one, masks are only kept while the app runs. */
    private val projectDir: ((projectId: String) -> File)? = null,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val memory = object : LinkedHashMap<String, Bitmap>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean = size > MEMORY_SIZE
    }

    /** The person kept for the photo at [uri] in project [projectId], or null when they haven't been found yet. */
    suspend fun kept(projectId: String, uri: String): Bitmap? {
        val key = key(projectId, uri)
        synchronized(memory) { memory[key] }?.let { return it }
        val file = file(projectId, uri) ?: return null
        val mask = withContext(io) { read(file) } ?: return null
        synchronized(memory) { memory[key] = mask }
        return mask
    }

    /** Looks for the person in the photo at [uri] and keeps them with project [projectId] when they're found. */
    suspend fun find(projectId: String, uri: String): SubjectMask {
        kept(projectId, uri)?.let { return SubjectMask.Found(it) }
        val photo = decode(uri, SubjectMasks.MAX_MODEL_EDGE) ?: return SubjectMask.Failed
        val result = try {
            masker.mask(photo.bitmap)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't look for the person", e)
            SubjectMask.Failed
        } finally {
            photo.bitmap.recycle()
        }
        if (result is SubjectMask.Found) {
            synchronized(memory) { memory[key(projectId, uri)] = result.mask }
            file(projectId, uri)?.let { file -> withContext(io) { write(result.mask, file) } }
        }
        return result
    }

    private fun key(projectId: String, uri: String): String = "$projectId\n$uri"

    private fun file(projectId: String, uri: String): File? =
        projectDir?.let { dir -> File(File(dir(projectId), FOLDER), "${name(uri)}.png") }

    private fun read(file: File): Bitmap? {
        if (!file.isFile) return null
        val argb = BitmapFactory.decodeFile(file.path) ?: return null
        val mask = argb.extractAlpha()
        argb.recycle()
        return mask
    }

    private fun write(mask: Bitmap, file: File) {
        try {
            val dir = file.parentFile ?: return
            if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Couldn't create $dir")
            // PNG keeps the mask in the alpha of black pixels.
            val argb = createBitmap(mask.width, mask.height)
            Canvas(argb).drawBitmap(mask, 0f, 0f, null)
            val temp = File(dir, "${file.name}.tmp")
            temp.outputStream().use { if (!argb.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException("Couldn't encode the mask") }
            argb.recycle()
            if (!temp.renameTo(file)) {
                temp.delete()
                throw IOException("Couldn't save $file")
            }
        } catch (e: IOException) {
            // It'll be found again next time.
            Log.w(TAG, "Couldn't keep the cut-out", e)
        }
    }

    companion object {
        private const val TAG = "LayerMasks"

        /** The folder in a project's own where masks are kept. */
        const val FOLDER: String = "masks"

        /** Masks kept in memory: a project's few cut-outs. */
        private const val MEMORY_SIZE = 6

        /** A file name for the photo at [uri]: the same every time, and safe whatever the URI holds. */
        fun name(uri: String): String = MessageDigest.getInstance("SHA-256")
            .digest(uri.toByteArray())
            .take(12)
            .joinToString("") { "%02x".format(it) }
    }
}
