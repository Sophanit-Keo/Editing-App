package io.github.sophanitkeo.editingapp.photo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.model.CropSpec
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.PhotoExportSettings
import io.github.sophanitkeo.editingapp.core.model.PhotoFormat
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.photo.ImageLayers
import io.github.sophanitkeo.editingapp.core.photo.PhotoEdits
import io.github.sophanitkeo.editingapp.core.photo.PhotoLayers
import io.github.sophanitkeo.editingapp.export.SavedPhoto
import io.github.sophanitkeo.editingapp.render.LayerImages
import io.github.sophanitkeo.editingapp.render.OverlayFonts
import io.github.sophanitkeo.editingapp.render.OverlayRenderer
import io.github.sophanitkeo.editingapp.render.OverlayStrings
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.Locale
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class PhotoExporterTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val decoder = PhotoDecoder(context)
    private val overlays = OverlayRenderer(OverlayFonts(context), OverlayStrings.from(context.resources), Locale.US)

    /** What was asked of the decoder: the long edge and the part of the photo. */
    private val decoded = mutableListOf<Pair<Int, NormalizedRect>>()

    /** What the gallery was given. */
    private val saved = ByteArrayOutputStream()
    private var savedAs: Pair<String, String>? = null

    /** A 400×200 JPEG, red on the left and blue on the right. */
    private val jpeg: String = run {
        val bitmap = createBitmap(400, 200)
        Canvas(bitmap).apply {
            drawColor(Color.BLUE)
            drawRect(0f, 0f, 200f, 200f, Paint().apply { color = Color.RED })
        }
        val file = File.createTempFile("photo", ".jpg", context.cacheDir)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 100, it) }
        file.toUri().toString()
    }

    /** A [width]×[height] JPEG all of [color]. */
    private fun jpegOf(color: Int, width: Int, height: Int): String {
        val bitmap = createBitmap(width, height).apply { eraseColor(color) }
        val file = File.createTempFile("layer", ".jpg", context.cacheDir)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 100, it) }
        return file.toUri().toString()
    }

    private val project = PhotoProject(
        id = "p1",
        name = "Finish line",
        createdAtEpochMs = 0,
        updatedAtEpochMs = 0,
        sourceUri = jpeg,
        sourceWidth = 400,
        sourceHeight = 200,
    )

    private fun exporter(
        decode: suspend (String, Int, NormalizedRect) -> DecodedPhoto? = { uri, maxLongEdge, region ->
            decoder.decode(uri.toUri(), maxLongEdge, region)
        },
        render: (PhotoProject, DecodedPhoto, Int, Int, Bitmap?, LayerImages) -> Bitmap = { project, photo, width, height, mask, _ ->
            PhotoRenderer(overlays).render(project, photo, width, height, mask)
        },
        save: suspend (String, String, (OutputStream) -> Unit) -> SavedPhoto = { name, mimeType, write ->
            savedAs = name to mimeType
            write(saved)
            SavedPhoto("content://media/external/images/media/7", name, mimeType)
        },
        prepareLayers: suspend (PhotoProject, Int, Int) -> PreparedLayers = { _, _, _ -> PreparedLayers.NONE },
    ) = PhotoExporter(
        decode = { uri, maxLongEdge, region ->
            decoded += maxLongEdge to region
            decode(uri, maxLongEdge, region)
        },
        render = render,
        save = save,
        prepareLayers = prepareLayers,
        now = { 0L },
    )

    private fun savedImage(): Bitmap = BitmapFactory.decodeByteArray(saved.toByteArray(), 0, saved.size())

    private fun assertColor(expected: Int, actual: Int) {
        val close = listOf(Color::red, Color::green, Color::blue).all { channel -> abs(channel(expected) - channel(actual)) < 24 }
        assertTrue("expected #%08X but was #%08X".format(expected, actual), close)
    }

    private suspend fun failureOf(exporter: PhotoExporter, project: PhotoProject = this.project): PhotoExportFailure? = try {
        exporter.export(project, mask = null)
        null
    } catch (e: PhotoExportException) {
        e.failure
    }

    @Test
    fun `a JPEG of the part kept, read from the original at its full size`() = runTest {
        val rightHalf = project.copy(crop = CropSpec(NormalizedRect(0.5f, 0f, 1f, 1f)))

        val photo = exporter().export(rightHalf, mask = null)

        assertEquals("image/jpeg", photo.mimeType)
        assertTrue(photo.displayName, photo.displayName.startsWith("Finish line ") && photo.displayName.endsWith(".jpg"))
        assertEquals(photo.displayName to "image/jpeg", savedAs)
        // Only the right half is read, and no bigger than it is.
        assertEquals(listOf(200 to NormalizedRect(0.5f, 0f, 1f, 1f)), decoded)
        val bytes = saved.toByteArray()
        assertEquals(listOf(0xFF, 0xD8), listOf(bytes[0].toInt() and 0xFF, bytes[1].toInt() and 0xFF))
        val image = savedImage()
        assertEquals(200 to 200, image.width to image.height)
        assertColor(Color.BLUE, image.getPixel(100, 100))
    }

    @Test
    fun `a PNG, turned, no bigger than asked`() = runTest {
        val turned = PhotoEdits.setExportSettings(
            PhotoEdits.rotateClockwise(project),
            PhotoExportSettings(format = PhotoFormat.PNG, maxLongEdgePx = 100),
        )

        val photo = exporter().export(turned, mask = null)

        assertEquals("image/png", photo.mimeType)
        assertTrue(photo.displayName.endsWith(".png"))
        assertEquals(listOf(0x89, 'P'.code, 'N'.code, 'G'.code), saved.toByteArray().take(4).map { it.toInt() and 0xFF })
        val image = savedImage()
        assertEquals(50 to 100, image.width to image.height)
        // A quarter turn clockwise brings the photo's left side to the top.
        assertColor(Color.RED, image.getPixel(25, 10))
        assertColor(Color.BLUE, image.getPixel(25, 90))
    }

    @Test
    fun `photos added as layers are drawn in it, as large as it's saved`() = runTest {
        val green = ImageLayers.create("green", jpegOf(Color.GREEN, 300, 300), 300, 300)
        val hidden = ImageLayers.create("hidden", jpegOf(Color.YELLOW, 300, 300), 300, 300)
            .let { it.copy(transform = it.transform.copy(centerX = 0.8f)) }
        val layered = PhotoLayers.setHidden(ImageLayers.add(project, listOf(green, hidden)), "hidden", hidden = true)
        val maker = LayerPictureMaker(
            decode = { uri, maxLongEdge, region -> decoder.decode(uri.toUri(), maxLongEdge, region) },
            masks = LayerMasks(masker = { SubjectMask.NoSubject }, decode = { _, _ -> null }, io = Dispatchers.Unconfined),
            work = Dispatchers.Unconfined,
        )
        val sizes = mutableListOf<Pair<Int, Int>>()
        val exporter = exporter(
            render = { project, photo, width, height, mask, layers ->
                PhotoRenderer(OverlayRenderer(OverlayFonts(context), OverlayStrings.from(context.resources), Locale.US, layers))
                    .render(project, photo, width, height, mask)
            },
            prepareLayers = { project, width, height ->
                sizes += width to height
                maker.prepare(project, width, height)
            },
        )

        exporter.export(layered, mask = null)

        // The layers are made for the photo as it's saved: 400×200.
        assertEquals(listOf(400 to 200), sizes)
        val image = savedImage()
        // In the middle, half the photo's short edge across: 100×100 pixels around (200, 100).
        assertColor(Color.GREEN, image.getPixel(200, 100))
        assertColor(Color.GREEN, image.getPixel(160, 60))
        assertColor(Color.GREEN, image.getPixel(240, 140))
        assertColor(Color.RED, image.getPixel(140, 100))
        assertColor(Color.BLUE, image.getPixel(260, 100))
        // The hidden one isn't drawn.
        assertColor(Color.BLUE, image.getPixel(320, 100))
    }

    @Test
    fun `an unreadable photo and a full phone are told apart`() = runTest {
        assertEquals(PhotoExportFailure.UNREADABLE, failureOf(exporter(decode = { _, _, _ -> null })))
        assertEquals(
            PhotoExportFailure.NOT_SAVED,
            failureOf(exporter(save = { _, _, _ -> throw IOException("No space left on device") })),
        )
    }

    @Test
    fun `short of memory, it tries again at a smaller size`() = runTest {
        val sizes = mutableListOf<Pair<Int, Int>>()
        val big = project.copy(sourceWidth = 8000, sourceHeight = 4000)
        val exporter = exporter(
            decode = { _, _, region -> DecodedPhoto(createBitmap(40, 20), region) },
            render = { _, _, width, height, _, _ ->
                sizes += width to height
                if (width > 2048) throw OutOfMemoryError("Failed to allocate a 33554444 byte allocation")
                createBitmap(width, height)
            },
        )

        exporter.export(big, mask = null)

        assertEquals(listOf(4096 to 2048, 2048 to 1024), sizes)
        assertEquals(listOf(4096, 2048), decoded.map { it.first })
        assertEquals(2048 to 1024, savedImage().let { it.width to it.height })

        val hopeless = exporter(
            decode = { _, _, region -> DecodedPhoto(createBitmap(40, 20), region) },
            render = { _, _, _, _, _, _ -> throw OutOfMemoryError() },
        )
        try {
            hopeless.export(big, mask = null)
            fail("A photo that can't be drawn at all isn't saved")
        } catch (e: PhotoExportException) {
            assertEquals(PhotoExportFailure.UNKNOWN, e.failure)
        }
    }
}
