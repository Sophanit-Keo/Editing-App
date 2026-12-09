package io.github.sophanitkeo.editingapp.photo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sophanitkeo.editingapp.core.activity.ActivityFiles
import io.github.sophanitkeo.editingapp.core.activity.ActivityStats
import io.github.sophanitkeo.editingapp.core.activity.ActivityTrack
import io.github.sophanitkeo.editingapp.core.gif.ReadGif
import io.github.sophanitkeo.editingapp.core.gif.StoredFrame
import io.github.sophanitkeo.editingapp.core.gif.readGif
import io.github.sophanitkeo.editingapp.core.model.ActivitySource
import io.github.sophanitkeo.editingapp.core.model.GifSettings
import io.github.sophanitkeo.editingapp.core.model.GifStyle
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.PhotoFormat
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.photo.PhotoGif
import io.github.sophanitkeo.editingapp.core.photo.PhotoOverlays
import io.github.sophanitkeo.editingapp.export.SavedPhoto
import io.github.sophanitkeo.editingapp.render.OverlayFonts
import io.github.sophanitkeo.editingapp.render.OverlayRenderer
import io.github.sophanitkeo.editingapp.render.OverlayStrings
import io.github.sophanitkeo.editingapp.render.TestTracks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.Locale

/** A photo's watch activity saved as an animated GIF, read back with Java's own GIF decoder. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class RouteGifExporterTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val decoder = PhotoDecoder(context)
    private val track = TestTracks.parkLoop
    private val link = ActivityFiles.linkTo(track, "loop.fit", "Park loop", ActivitySource.FILE)

    /** What the gallery was given. */
    private val saved = ByteArrayOutputStream()
    private var savedAs: Pair<String, String>? = null

    /** How far the GIF had got, each time it said. */
    private val progress = mutableListOf<Pair<Int, Int>>()

    /** A 1600×1200 JPEG: sky over grass. */
    private val jpeg: String = run {
        val bitmap = createBitmap(1600, 1200)
        val paint = Paint().apply {
            shader = LinearGradient(
                0f,
                0f,
                0f,
                1200f,
                intArrayOf(0xFFB9C9D6.toInt(), 0xFF6F9A6A.toInt(), 0xFF2C4A33.toInt()),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        Canvas(bitmap).drawRect(0f, 0f, 1600f, 1200f, paint)
        val file = File.createTempFile("photo", ".jpg", context.cacheDir)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        file.toUri().toString()
    }

    private val sticker = PhotoOverlays.routeSticker("s", ActivityStats.stickerFields(Sport.RUNNING, link.summary), UnitSystem.METRIC)
    private val title = PhotoOverlays.text("t", "PARK LOOP").let { it.copy(transform = it.transform.copy(centerY = 0.14f)) }

    private val project = PhotoProject(
        id = "p1",
        name = "Park loop",
        createdAtEpochMs = 0,
        updatedAtEpochMs = 0,
        sport = Sport.RUNNING,
        sourceUri = jpeg,
        sourceWidth = 1600,
        sourceHeight = 1200,
        activity = link,
        overlays = listOf(title, sticker),
    )

    private fun gif(style: GifStyle, color: Rgba? = null): PhotoProject =
        project.copy(export = project.export.copy(format = PhotoFormat.GIF, gif = GifSettings(style, color)))

    private fun renderer() = OverlayRenderer(OverlayFonts(context), OverlayStrings.from(context.resources), Locale.US)

    private fun exporter(
        readTrack: suspend (PhotoProject) -> ActivityTrack? = { track },
        decode: suspend (String, Int, NormalizedRect) -> DecodedPhoto? = { uri, maxLongEdge, region ->
            decoder.decode(uri.toUri(), maxLongEdge, region)
        },
        save: suspend (String, String, (OutputStream) -> Unit) -> SavedPhoto = { name, mimeType, write ->
            savedAs = name to mimeType
            write(saved)
            SavedPhoto("content://media/external/images/media/8", name, mimeType)
        },
    ) = RouteGifExporter(
        decode = decode,
        renderPhoto = { project, photo, width, height, mask -> PhotoRenderer(renderer()).renderPhoto(project, photo, width, height, mask) },
        overlayRenderer = { renderer() },
        readTrack = readTrack,
        save = save,
        now = { 0L },
        work = Dispatchers.Unconfined,
    )

    private suspend fun failureOf(exporter: RouteGifExporter, project: PhotoProject): PhotoExportFailure? = try {
        exporter.export(project, mask = null, units = UnitSystem.METRIC)
        null
    } catch (e: PhotoExportException) {
        e.failure
    }

    @Test
    fun `over the photo, the route sticker draws itself and the rest stays still`() = runTest {
        val photo = exporter().export(gif(GifStyle.OVER_PHOTO), mask = null, units = UnitSystem.METRIC) { drawn, frames ->
            progress += drawn to frames
        }

        assertEquals("image/gif", photo.mimeType)
        assertTrue(photo.displayName, photo.displayName.startsWith("Park loop ") && photo.displayName.endsWith(".gif"))
        assertEquals(photo.displayName to "image/gif", savedAs)
        assertEquals((1..PhotoGif.FRAMES).map { it to PhotoGif.FRAMES }, progress)

        val read = readGif(saved.toByteArray())
        assertEquals(1080 to 810, read.width to read.height)
        assertTrue(read.loopsForever)
        // Half a second at the start, the route in about three, three more at the finish.
        assertEquals(PhotoGif.FRAMES, read.stored.size)
        assertEquals(50 + 59 * 5 + 300, read.delaysCs.sum())
        // The photo is stored once; each frame after only what changed, in the sticker under the middle.
        assertEquals(StoredFrame(0, 0, 1080, 810, 50, "doNotDispose", seeThrough = false), read.stored.first())
        read.stored.drop(1).forEach { frame ->
            assertEquals("doNotDispose", frame.disposal)
            assertTrue("$frame", frame.top > 810 / 4 && frame.width < 1080 / 2)
        }
        // The title and the corners stay as they are.
        val first = read.shown.first()
        val last = read.shown.last()
        val titleBand = (0 until 810 / 4).flatMap { y -> (0 until 1080).map { x -> y * 1080 + x } }
        assertTrue(titleBand.all { first[it] == last[it] })
        assertEquals(first[810 * 1080 - 1], last[810 * 1080 - 1])

        frames(read, 0, PhotoGif.FRAMES / 2, PhotoGif.FRAMES - 1).captureRoboImage("src/test/screenshots/route_gif_over_photo.png")
    }

    @Test
    fun `the sticker alone, on a see-through background, in the color chosen`() = runTest {
        exporter().export(gif(GifStyle.SEE_THROUGH, color = Rgba.BLACK), mask = null, units = UnitSystem.METRIC)

        val read = readGif(saved.toByteArray())
        assertTrue("${read.width}×${read.height}", read.width in 200 until 1080 && read.height in 200 until 1080)
        assertTrue(read.loopsForever)
        assertEquals(50 + 59 * 5 + 300, read.delaysCs.sum())
        assertTrue(read.stored.all { it.disposal == "restoreToBackgroundColor" && it.seeThrough })
        // Nothing behind the sticker, in any frame.
        read.shown.forEach { frame -> assertEquals(0, frame[0] ushr 24) }
        // All of it black: no shadow to fringe it grey.
        val drawn = read.shown.last().filter { it ushr 24 != 0 }
        assertTrue(drawn.size > 1000)
        assertTrue(drawn.all { (it shr 16 and 0xFF) < 64 && (it shr 8 and 0xFF) < 64 && (it and 0xFF) < 64 })
        // It draws itself: little of it shows at the start.
        assertTrue(read.shown.first().count { it ushr 24 != 0 } < drawn.size / 2)
    }

    @Test
    fun `a GIF needs the activity's route, and says what went wrong`() = runTest {
        assertEquals(PhotoExportFailure.NO_ACTIVITY, failureOf(exporter(), gif(GifStyle.OVER_PHOTO).copy(activity = null)))
        assertEquals(PhotoExportFailure.NO_ACTIVITY, failureOf(exporter(), gif(GifStyle.OVER_PHOTO).copy(activity = link.copy(hasRoute = false))))
        assertEquals(PhotoExportFailure.NO_ACTIVITY, failureOf(exporter(readTrack = { null }), gif(GifStyle.SEE_THROUGH)))
        assertEquals(PhotoExportFailure.UNREADABLE, failureOf(exporter(decode = { _, _, _ -> null }), gif(GifStyle.OVER_PHOTO)))
        val full = exporter(save = { _, _, _ -> throw IOException("No space left") })
        assertEquals(PhotoExportFailure.NOT_SAVED, failureOf(full, gif(GifStyle.SEE_THROUGH)))
    }

    /** Frames of [read] side by side, at half size, as a viewer shows them. */
    private fun frames(read: ReadGif, vararg indexes: Int): Bitmap {
        val width = read.width / 2
        val height = read.height / 2
        val image = createBitmap(width * indexes.size, height)
        val canvas = Canvas(image)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        indexes.forEachIndexed { i, index ->
            val frame = createBitmap(read.width, read.height)
            frame.setPixels(read.shown[index], 0, read.width, 0, 0, read.width, read.height)
            canvas.drawBitmap(frame, null, Rect(i * width, 0, (i + 1) * width, height), paint)
        }
        return image
    }
}
