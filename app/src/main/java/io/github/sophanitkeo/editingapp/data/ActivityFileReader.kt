package io.github.sophanitkeo.editingapp.data

import android.content.ContentResolver
import android.provider.OpenableColumns
import androidx.core.net.toUri
import io.github.sophanitkeo.editingapp.core.activity.ActivityFileException
import io.github.sophanitkeo.editingapp.core.activity.ActivityFiles
import io.github.sophanitkeo.editingapp.feature.activity.ActivityPicker
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

/** Reads activity files picked with the system's file picker: a FIT file, or a ZIP archive holding one. */
class ActivityFileReader(private val resolver: ContentResolver, private val io: CoroutineDispatcher) {

    /**
     * The file at [uri]: its name and what's in it. Throws [IOException] if it can't be read, and
     * [ActivityFileException] if it's too big to be an activity.
     */
    suspend fun read(uri: String): ActivityPicker.PickedFile = withContext(io) {
        val parsed = uri.toUri()
        try {
            val name = resolver.query(parsed, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
            }
            val bytes = resolver.openInputStream(parsed)?.use(::readLimited) ?: throw IOException("Can't open the file")
            ActivityPicker.PickedFile(name?.takeIf { it.isNotBlank() } ?: DEFAULT_NAME, bytes)
        } catch (e: SecurityException) {
            throw IOException("No access to the file", e)
        } catch (e: IllegalArgumentException) {
            throw IOException("Not a file", e)
        }
    }

    private fun readLimited(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (out.size() + count > ActivityFiles.MAX_FILE_BYTES) throw ActivityFileException("Too big to be an activity")
            out.write(buffer, 0, count)
        }
        return out.toByteArray()
    }

    private companion object {
        const val DEFAULT_NAME = "activity"
    }
}
