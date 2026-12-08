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
import java.io.OutputStream
import kotlin.coroutines.resume

/**
 * Puts finished exports in the phone's gallery: videos in `Movies/<album>`, photos in `Pictures/<album>`. Android 10
 * and later need no permission for this; older versions need storage access, which the editors ask for before
 * exporting.
 */
class GallerySaver(private val context: Context, private val album: String) {

    /** @throws IOException when the gallery doesn't take the file, for example when storage is full. */
    suspend fun saveVideo(file: File, displayName: String): SavedVideo {
        val saved = save(Media.VIDEO, displayName, VIDEO_MIME_TYPE) { out -> file.inputStream().use { it.copyTo(out) } }
        return SavedVideo(saved.uri, saved.displayName)
    }

    /**
     * Saves the photo that [write] writes, as [mimeType].
     *
     * @throws IOException when the gallery doesn't take it, for example when storage is full, or [write] fails.
     */
    suspend fun savePhoto(displayName: String, mimeType: String, write: (OutputStream) -> Unit): SavedPhoto {
        val saved = save(Media.PHOTO, displayName, mimeType, write)
        return SavedPhoto(saved.uri, saved.displayName, mimeType)
    }

    private suspend fun save(media: Media, displayName: String, mimeType: String, write: (OutputStream) -> Unit): Saved =
        withContext(Dispatchers.IO) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                saveToMediaStore(media, displayName, mimeType, write)
            } else {
                saveToFolder(media, displayName, mimeType, write)
            }
        }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveToMediaStore(media: Media, displayName: String, mimeType: String, write: (OutputStream) -> Unit): Saved {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${media.directory}/$album")
            // Hidden from other apps until it's complete.
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val collection = when (media) {
            Media.VIDEO -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            Media.PHOTO -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val uri = resolver.insert(collection, values) ?: throw IOException("The gallery didn't take $displayName")
        try {
            val output = resolver.openOutputStream(uri, "w") ?: throw IOException("Couldn't write $uri")
            output.use(write)
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e as? IOException ?: IOException("Couldn't save $displayName", e)
        }
        // The gallery may have renamed it to keep names unique.
        val savedName = resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        return Saved(uri.toString(), savedName ?: displayName)
    }

    @Suppress("DEPRECATION") // The public folders are the way to reach the gallery before Android 10.
    private suspend fun saveToFolder(media: Media, displayName: String, mimeType: String, write: (OutputStream) -> Unit): Saved {
        val dir = File(Environment.getExternalStoragePublicDirectory(media.directory), album)
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Couldn't create $dir")
        val target = File(dir, ExportNames.firstFree(displayName) { File(dir, it).exists() })
        try {
            target.outputStream().use(write)
        } catch (e: Exception) {
            target.delete()
            throw e as? IOException ?: IOException("Couldn't save $displayName", e)
        }
        return Saved(scan(target, mimeType)?.toString(), target.name)
    }

    /** Asks the media scanner to list [file] in the gallery. Returns its content URI, or null if that takes too long. */
    private suspend fun scan(file: File, mimeType: String): Uri? = withTimeoutOrNull(SCAN_TIMEOUT_MS) {
        suspendCancellableCoroutine { continuation ->
            MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf(mimeType)) { _, uri ->
                continuation.resume(uri)
            }
        }
    }

    /** What's saved, and the shared folder it goes in. */
    private enum class Media(val directory: String) {
        VIDEO(Environment.DIRECTORY_MOVIES),
        PHOTO(Environment.DIRECTORY_PICTURES),
    }

    private class Saved(val uri: String?, val displayName: String)

    private companion object {
        const val SCAN_TIMEOUT_MS = 10_000L
    }
}

/** The type of exported videos. */
const val VIDEO_MIME_TYPE: String = "video/mp4"

/** A photo in the gallery. */
data class SavedPhoto(
    /** Content URI to share or open it, or null if the gallery hasn't listed it (old Android versions only). */
    val uri: String?,
    val displayName: String,
    val mimeType: String,
)
