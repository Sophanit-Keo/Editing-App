package io.github.sophanitkeo.editingapp.export

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume

/**
 * Copies finished exports into the phone's gallery, in `Movies/<album>`. Android 10 and later need no permission
 * for this; older versions need storage access, which the editor asks for before exporting.
 */
class GallerySaver(private val context: Context, private val album: String) {

    /** Folder the videos go in, as people see it in a file manager. */
    val folder: String get() = "${Environment.DIRECTORY_MOVIES}/$album"

    /** @throws IOException when the gallery doesn't take the file, for example when storage is full. */
    suspend fun saveVideo(file: File, displayName: String): SavedVideo = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) saveToMediaStore(file, displayName) else saveToFolder(file, displayName)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveToMediaStore(file: File, displayName: String): SavedVideo {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, MIME_TYPE)
            put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
            // Hidden from other apps until it's complete.
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values) ?: throw IOException("The gallery didn't take $displayName")
        try {
            val output = resolver.openOutputStream(uri, "w") ?: throw IOException("Couldn't write $uri")
            output.use { out -> file.inputStream().use { it.copyTo(out) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e as? IOException ?: IOException("Couldn't save $displayName", e)
        }
        // The gallery may have renamed it to keep names unique.
        val savedName = resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        return SavedVideo(uri.toString(), savedName ?: displayName)
    }

    @Suppress("DEPRECATION") // The public folders are the way to reach the gallery before Android 10.
    private suspend fun saveToFolder(file: File, displayName: String): SavedVideo {
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), album)
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Couldn't create $dir")
        val target = File(dir, ExportNames.firstFree(displayName) { File(dir, it).exists() })
        try {
            file.copyTo(target)
        } catch (e: IOException) {
            target.delete()
            throw e
        }
        return SavedVideo(scan(target)?.toString(), target.name)
    }

    /** Asks the media scanner to list [file] in the gallery. Returns its content URI, or null if that takes too long. */
    private suspend fun scan(file: File): Uri? = withTimeoutOrNull(SCAN_TIMEOUT_MS) {
        suspendCancellableCoroutine { continuation ->
            MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf(MIME_TYPE)) { _, uri ->
                continuation.resume(uri)
            }
        }
    }

    private companion object {
        const val MIME_TYPE = "video/mp4"
        const val SCAN_TIMEOUT_MS = 10_000L
    }
}
