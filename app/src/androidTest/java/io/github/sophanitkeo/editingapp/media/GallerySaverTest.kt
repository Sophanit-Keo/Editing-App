package io.github.sophanitkeo.editingapp.media

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import io.github.sophanitkeo.editingapp.export.GallerySaver
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException

/** Saves videos and photos into the gallery and reads them back, then removes them. */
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

    @Test
    fun savesPhotosToTheAlbumInPictures() = runBlocking {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        val saver = GallerySaver(context, album = "Editing App Test")
        val image = createBitmap(8, 8).apply { eraseColor(Color.RED) }

        val photo = saver.savePhoto("gallery test.png", "image/png") { out ->
            image.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        try {
            val uri = photo.uri!!.toUri()
            val columns = arrayOf(
                MediaStore.MediaColumns.RELATIVE_PATH,
                MediaStore.MediaColumns.MIME_TYPE,
                MediaStore.MediaColumns.IS_PENDING,
            )
            resolver.query(uri, columns, null, null, null)!!.use { cursor ->
                cursor.moveToFirst()
                assertEquals("Pictures/Editing App Test/", cursor.getString(0))
                assertEquals("image/png", cursor.getString(1))
                assertEquals(0, cursor.getInt(2))
            }
            assertEquals("gallery test.png", photo.displayName)
            assertEquals("image/png", photo.mimeType)
            val saved = resolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it) }
            assertEquals(Color.RED, saved.getPixel(4, 4))
        } finally {
            photo.uri?.let { resolver.delete(it.toUri(), null, null) }
        }
    }

    /** Finding entries still pending needs Android 11's query arguments. */
    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.R)
    fun aPhotoThatCantBeWrittenLeavesNothingBehind() = runBlocking {
        val saver = GallerySaver(context, album = "Editing App Test")
        try {
            saver.savePhoto("unfinished photo.jpg", "image/jpeg") { throw IOException("No space left on device") }
            fail("The failure reaches the caller")
        } catch (_: IOException) {
        }

        val unfinished = Bundle().apply {
            putString(ContentResolver.QUERY_ARG_SQL_SELECTION, "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?")
            putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, arrayOf("unfinished photo%"))
            putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE)
        }
        val images = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        resolver.query(images, arrayOf(MediaStore.MediaColumns._ID), unfinished, null)!!.use { cursor ->
            assertEquals(0, cursor.count)
        }
    }
}
