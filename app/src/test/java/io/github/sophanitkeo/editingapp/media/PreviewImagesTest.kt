package io.github.sophanitkeo.editingapp.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.core.graphics.createBitmap
import androidx.exifinterface.media.ExifInterface
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.RendererCapabilities
import androidx.media3.exoplayer.image.BitmapFactoryImageDecoder
import androidx.media3.exoplayer.image.ExternallyLoadedImageDecoder
import androidx.media3.exoplayer.image.ExternallyLoadedImageDecoder.ExternalImageRequest
import androidx.media3.exoplayer.source.ExternalLoader.LoadRequest
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.model.CanvasSpec
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.ClipKeyframes
import io.github.sophanitkeo.editingapp.core.model.FitMode
import io.github.sophanitkeo.editingapp.core.model.Framing
import io.github.sophanitkeo.editingapp.core.model.Key
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.Size
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.render.RenderPlanner
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class PreviewImagesTest {
    @get:Rule val folder = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val images = PreviewImages(context)
    private val anyUri = Uri.parse("file:///photo.jpg")

    @After
    fun release() = images.release()

    private fun png(width: Int, height: Int): ByteArray {
        val bitmap = createBitmap(width, height).apply { eraseColor(Color.BLUE) }
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private fun file(name: String, bytes: ByteArray): Uri = Uri.fromFile(folder.newFile(name).apply { writeBytes(bytes) })

    private fun closeColors(expected: Int, actual: Int): Boolean =
        abs(Color.red(expected) - Color.red(actual)) <= 40 &&
            abs(Color.green(expected) - Color.green(actual)) <= 40 &&
            abs(Color.blue(expected) - Color.blue(actual)) <= 40

    @Test
    fun `photos are decoded as large as the preview shows them`() {
        val photo = png(400, 300)
        val fitted = PreviewImages.decode(photo, Size(100, 200), FitMode.FIT, anyUri)
        assertEquals(100 to 75, fitted.width to fitted.height)
        // Filling the frame crops the sides, so more of the photo's pixels are on screen.
        val filled = PreviewImages.decode(photo, Size(100, 200), FitMode.FILL, anyUri)
        assertEquals(267 to 200, filled.width to filled.height)
        // Never enlarged.
        val small = PreviewImages.decode(png(40, 30), Size(100, 200), FitMode.FILL, anyUri)
        assertEquals(40 to 30, small.width to small.height)
    }

    @Test
    fun `a photo zoomed into is decoded larger, up to a limit`() {
        val photo = png(400, 300)
        val zoomed = PreviewImages.decode(photo, Size(100, 200), FitMode.FIT, anyUri, zoom = 2f)
        assertEquals(200 to 150, zoomed.width to zoomed.height)
        // Never past the photo's own size.
        val far = PreviewImages.decode(photo, Size(100, 200), FitMode.FIT, anyUri, zoom = 5f)
        assertEquals(400 to 300, far.width to far.height)
    }

    @Test
    fun `stills are decoded for the furthest their clips zoom in, in steps`() {
        val sec = 1_000_000L
        fun photo(id: String, uri: String, framing: Framing = Framing.NONE, vararg keys: Key<Framing>) =
            Clip.image(id, uri, 3 * sec).copy(framing = framing, keyframes = ClipKeyframes(framing = keys.toList()))
        val project = VideoProject(
            id = "p",
            name = "Test",
            createdAtEpochMs = 0,
            updatedAtEpochMs = 0,
            canvas = CanvasSpec(),
            clips = listOf(
                photo("a", "content://a"),
                photo("b", "content://b", Framing(zoom = 1.3f)),
                photo("c", "content://c", Framing.NONE, Key(0, Framing()), Key(sec, Framing(zoom = 2.04f))),
                // The same photo again, zoomed further: decoded once, for the further.
                photo("d", "content://b", Framing(zoom = 2.6f)),
                // A video is decoded by its own decoder, at its own size.
                Clip.video("e", "content://e", 3 * sec, MediaInfo(width = 1920, height = 1080)).copy(framing = Framing(zoom = 4f)),
            ),
        )
        assertEquals(mapOf("content://b" to 3f, "content://c" to 2f), PreviewImages.zooms(RenderPlanner.plan(project)))
    }

    @Test
    fun `a still zoomed into further is decoded again, larger`() {
        val uri = file("photo.png", png(400, 300))
        images.setCanvas(100, 200, FitMode.FIT)
        assertEquals(100, images.resolve(ExternalImageRequest(uri)).get(5, TimeUnit.SECONDS).width)
        images.setCanvas(100, 200, FitMode.FIT, mapOf(uri.toString() to 2f))
        assertEquals(200, images.resolve(ExternalImageRequest(uri)).get(5, TimeUnit.SECONDS).width)
    }

    @Test
    fun `photos are turned upright as their orientation tag says`() {
        // Stored on its side, red on the left: the top once turned a quarter clockwise.
        val stored = createBitmap(40, 20).apply { eraseColor(Color.BLUE) }
        Canvas(stored).drawRect(0f, 0f, 20f, 20f, Paint().apply { color = Color.RED })
        val jpeg = folder.newFile("sideways.jpg")
        jpeg.outputStream().use { stored.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        ExifInterface(jpeg).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }
        val upright = PreviewImages.decode(jpeg.readBytes(), Size(1000, 1000), FitMode.FIT, anyUri)
        assertEquals(20 to 40, upright.width to upright.height)
        assertTrue(closeColors(Color.RED, upright.getPixel(10, 5)))
        assertTrue(closeColors(Color.BLUE, upright.getPixel(10, 35)))
    }

    @Test
    fun `bytes that aren't a picture can't be decoded`() {
        assertThrows(PreviewImages.UndecodableImageException::class.java) {
            PreviewImages.decode(byteArrayOf(1, 2, 3), Size(100, 100), FitMode.FIT, anyUri)
        }
    }

    @Test
    fun `a photo is decoded once, ahead of time, and the player gets copies of it`() {
        val photo = folder.newFile("photo.png").apply { writeBytes(png(400, 300)) }
        val uri = Uri.fromFile(photo)
        images.setCanvas(100, 200, FitMode.FIT)
        images.load(LoadRequest(uri)).get(5, TimeUnit.SECONDS)
        // Gone from the phone, and still on screen: it was decoded when its clip was got ready.
        photo.delete()
        val first = images.resolve(ExternalImageRequest(uri)).get(5, TimeUnit.SECONDS)
        assertEquals(100 to 75, first.width to first.height)
        // Media3 recycles the bitmaps it's given; the next request gets a picture all the same.
        first.recycle()
        val second = images.resolve(ExternalImageRequest(uri)).get(5, TimeUnit.SECONDS)
        assertNotSame(first, second)
        assertFalse(second.isRecycled)
        assertTrue(closeColors(Color.BLUE, second.getPixel(50, 30)))
    }

    @Test
    fun `a new canvas size decodes the photo again, to its size`() {
        val uri = file("photo.png", png(400, 300))
        images.setCanvas(100, 200, FitMode.FIT)
        assertEquals(100, images.resolve(ExternalImageRequest(uri)).get(5, TimeUnit.SECONDS).width)
        images.setCanvas(200, 400, FitMode.FIT)
        assertEquals(200, images.resolve(ExternalImageRequest(uri)).get(5, TimeUnit.SECONDS).width)
    }

    @Test
    fun `a missing file stops the preview, and one that won't decode fails when it's due on screen`() {
        val missing = Uri.fromFile(File(folder.root, "missing.jpg"))
        val error = assertThrows(ExecutionException::class.java) { images.load(LoadRequest(missing)).get(5, TimeUnit.SECONDS) }
        assertTrue(error.cause is IOException)

        val junk = file("junk.jpg", byteArrayOf(1, 2, 3))
        assertNull(images.load(LoadRequest(junk)).get(5, TimeUnit.SECONDS))
        val decodeError = assertThrows(ExecutionException::class.java) {
            images.resolve(ExternalImageRequest(junk)).get(5, TimeUnit.SECONDS)
        }
        assertTrue(decodeError.cause is PreviewImages.UndecodableImageException)
    }

    @Test
    fun `stills come here, and any other image goes to Media3's decoder`() {
        val factory = images.decoderFactory
        val still = Format.Builder().setSampleMimeType(MimeTypes.APPLICATION_EXTERNALLY_LOADED_IMAGE).build()
        assertEquals(C.FORMAT_HANDLED, RendererCapabilities.getFormatSupport(factory.supportsFormat(still)))
        val stillDecoder = factory.createImageDecoder()
        assertTrue(stillDecoder is ExternallyLoadedImageDecoder)
        stillDecoder.release()

        val jpeg = Format.Builder().setSampleMimeType(MimeTypes.IMAGE_JPEG).build()
        assertEquals(C.FORMAT_HANDLED, RendererCapabilities.getFormatSupport(factory.supportsFormat(jpeg)))
        val jpegDecoder = factory.createImageDecoder()
        assertTrue(jpegDecoder is BitmapFactoryImageDecoder)
        jpegDecoder.release()
    }
}
