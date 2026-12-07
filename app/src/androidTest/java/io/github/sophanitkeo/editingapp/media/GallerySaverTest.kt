package io.github.sophanitkeo.editingapp.media

import android.os.Build
import android.provider.MediaStore
import androidx.core.net.toUri
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.export.GallerySaver
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Saves a video into the gallery and reads it back, then removes it. */
@RunWith(AndroidJUnit4::class)
class GallerySaverTest {
    private val context = TestMedia.context
    private val resolver = context.contentResolver

    @Test
    fun savesVideosToTheAlbumInMovies() = runBlocking {
        // Older versions need storage access, which a test can't grant without a prompt.
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        val file = File(TestMedia.uri("landscape_30fps.mp4").toUri().path!!)
        val saver = GallerySaver(context, album = "Editing App Test")

        val first = saver.saveVideo(file, "gallery test.mp4")
        val second = saver.saveVideo(file, "gallery test.mp4")
        try {
            val columns = arrayOf(
                MediaStore.MediaColumns.RELATIVE_PATH,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.IS_PENDING,
            )
            resolver.query(first.uri!!.toUri(), columns, null, null, null)!!.use { cursor ->
                cursor.moveToFirst()
                assertEquals("Movies/Editing App Test/", cursor.getString(0))
                assertEquals(file.length(), cursor.getLong(1))
                // Visible to other apps.
                assertEquals(0, cursor.getInt(2))
            }
            assertEquals("gallery test.mp4", first.displayName)
            // The gallery keeps names unique, and the result says what it chose.
            assertNotEquals(first.displayName, second.displayName)
        } finally {
            listOfNotNull(first.uri, second.uri).forEach { resolver.delete(it.toUri(), null, null) }
        }
    }
}
