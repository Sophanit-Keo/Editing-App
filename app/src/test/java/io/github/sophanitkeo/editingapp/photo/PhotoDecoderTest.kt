package io.github.sophanitkeo.editingapp.photo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.core.graphics.createBitmap
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class PhotoDecoderTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val decoder = PhotoDecoder(context)

    /** A 400×200 JPEG, red on the left and blue on the right, stored with the EXIF [orientation]. */
    private fun jpeg(orientation: Int = ExifInterface.ORIENTATION_NORMAL): Uri {
        val bitmap = createBitmap(400, 200)
        Canvas(bitmap).apply {
            drawColor(Color.BLUE)
            drawRect(0f, 0f, 200f, 200f, Paint().apply { color = Color.RED })
        }
        val file = File.createTempFile("photo", ".jpg", context.cacheDir)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 100, it) }
        if (orientation != ExifInterface.ORIENTATION_NORMAL) {
            ExifInterface(file.path).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
                saveAttributes()
            }
        }
        return Uri.fromFile(file)
    }

    private fun assertColor(expected: Int, actual: Int) {
        val close = listOf(Color::red, Color::green, Color::blue).all { channel -> abs(channel(expected) - channel(actual)) < 24 }
        assert(close) { "expected #%08X but was #%08X".format(expected, actual) }
    }

    @Test
    fun `photos are scaled down, never up`() = runTest {
        val small = decoder.decode(jpeg(), maxLongEdge = 100)!!
        assertEquals(100 to 50, small.bitmap.width to small.bitmap.height)
        assertEquals(NormalizedRect.FULL, small.region)
        assertColor(Color.RED, small.bitmap.getPixel(20, 25))
        assertColor(Color.BLUE, small.bitmap.getPixel(80, 25))

        val full = decoder.decode(jpeg(), maxLongEdge = 4096)!!
        assertEquals(400 to 200, full.bitmap.width to full.bitmap.height)
    }

    @Test
    fun `photos come out upright`() = runTest {
        // Stored on its side: turned a quarter clockwise, the left (red) half is on top.
        val turned = decoder.decode(jpeg(ExifInterface.ORIENTATION_ROTATE_90), maxLongEdge = 400)!!
        assertEquals(200 to 400, turned.bitmap.width to turned.bitmap.height)
        assertColor(Color.RED, turned.bitmap.getPixel(100, 50))
        assertColor(Color.BLUE, turned.bitmap.getPixel(100, 350))

        val mirrored = decoder.decode(jpeg(ExifInterface.ORIENTATION_FLIP_HORIZONTAL), maxLongEdge = 400)!!
        assertEquals(400 to 200, mirrored.bitmap.width to mirrored.bitmap.height)
        assertColor(Color.BLUE, mirrored.bitmap.getPixel(50, 100))
        assertColor(Color.RED, mirrored.bitmap.getPixel(350, 100))
    }

    @Test
    fun `only the part asked for is decoded`() = runTest {
        // The upright photo's bottom half is blue; as a 50-pixel square, the photo is decoded at a quarter.
        val part = decoder.decode(jpeg(ExifInterface.ORIENTATION_ROTATE_90), maxLongEdge = 50, NormalizedRect(0f, 0.5f, 1f, 1f))!!
        assertEquals(50 to 50, part.bitmap.width to part.bitmap.height)
        assertEquals(NormalizedRect(0f, 0.5f, 1f, 1f), part.region)
        assertColor(Color.BLUE, part.bitmap.getPixel(25, 10))
        assertColor(Color.BLUE, part.bitmap.getPixel(25, 40))
    }

    @Test
    fun `anything else is no photo`() = runTest {
        val text = File.createTempFile("notes", ".jpg", context.cacheDir).apply { writeText("not a photo") }
        assertNull(decoder.decode(Uri.fromFile(text), maxLongEdge = 100))
        assertNull(decoder.decode(Uri.fromFile(File(context.cacheDir, "missing.jpg")), maxLongEdge = 100))
    }
}
