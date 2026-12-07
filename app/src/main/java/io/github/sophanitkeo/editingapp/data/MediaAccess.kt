package io.github.sophanitkeo.editingapp.data

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri

/**
 * Access to the user's photos and videos. The photo picker grants access for a short time only;
 * [keep] makes it last, so projects still open after the app restarts.
 */
class MediaAccess(private val resolver: ContentResolver) {

    /** Keeps read access to [uri] across restarts. False if the provider doesn't allow that. */
    fun keep(uri: Uri): Boolean = try {
        resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        true
    } catch (e: SecurityException) {
        false
    }

    /** Gives back access kept with [keep], once no project uses the file any more. */
    fun release(uri: Uri) {
        try {
            resolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: SecurityException) {
            // Access was never kept, or is already gone.
        }
    }

    /** Whether the file can still be opened. It may have been deleted or its access revoked. */
    fun canRead(uri: Uri): Boolean = try {
        resolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
    } catch (e: Exception) {
        false
    }
}
