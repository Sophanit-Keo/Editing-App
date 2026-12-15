package io.github.sophanitkeo.editingapp.media

import android.content.Context
import android.graphics.Color
import android.net.Uri
import androidx.media3.common.util.Size
import androidx.media3.datasource.DefaultDataSource
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.gif.GifDisposal
import io.github.sophanitkeo.editingapp.core.gif.GifEncoder
import io.github.sophanitkeo.editingapp.core.gif.GifFile
import io.github.sophanitkeo.editingapp.core.gif.GifPalette
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.MediaKind
import io.github.sophanitkeo.editingapp.core.model.MediaOverlay
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.OverlayNames
import io.github.sophanitkeo.editingapp.media.effects.GifOverlay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File

/** Animated GIF layers: reading their files, and drawing the frame for each moment over the layer's frame. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GifLayersTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val sources = DefaultDataSource.Factory(context)
    private val colors = intArrayOf(0xFF0000, 0x00FF00, 0x0000FF)

    /** A 4×2 GIF: red, green, then blue, a tenth of a second each. */
    private fun rgb(): ByteArray {
        val out = ByteArrayOutputStream()
        GifEncoder(out, 4, 2, GifPalette.ofColors(colors, transparent = false)).apply {
            for (i in colors.indices) frame(ByteArray(8) { i.toByte() }, 0, 0, 4, 2, 10, GifDisposal.KEEP, false)
            finish()
        }
        return out.toByteArray()
    }

    private fun file(name: String, bytes: ByteArray): Uri =
        Uri.fromFile(File(context.cacheDir, name).apply { writeBytes(bytes) })

    @Test
    fun `GIFs are read from their files, and anything else isn't`() {
        val gif = GifFiles.read(sources, file("rgb.gif", rgb()))
        assertNotNull(gif)
        assertEquals(3, gif!!.frameCount)
        assertEquals(300_000L, gif.durationUs)
        assertEquals(4 to 2, gif.width to gif.height)

        assertNull("not a GIF", GifFiles.read(sources, file("photo.png", "\u0089PNG\r\n\u001a\n...".toByteArray())))
        assertNull("too short to be one", GifFiles.read(sources, file("short.gif", "GIF".toByteArray())))
        assertNull("a GIF's header, and nothing after", GifFiles.read(sources, file("empty.gif", rgb().copyOf(13 + 12))))
        assertNull("larger than it plays", GifFiles.read(sources, file("big.gif", rgb()), maxBytes = 40))
        assertNull("gone", GifFiles.read(sources, Uri.fromFile(File(context.cacheDir, "nowhere.gif"))))
    }

    @Test
    fun `a GIF is read once and kept, until it's let go of`() {
        val gifs = GifFiles(context)
        val uri = file("kept.gif", rgb()).toString()
        val first = gifs.gif(uri)
        assertNotNull(first)
        assertSame(first, gifs.gif(uri))
        gifs.clear()
        assertNotSame(first, gifs.gif(uri))
        assertNull(gifs.gif(file("not.gif", ByteArray(100)).toString()))
    }

    @Test
    fun `a GIF layer shows the GIF's frame for each moment, from its start, over and over`() {
        var reads = 0
        val gif = GifFile.read(rgb())
        val overlay = GifOverlay({ reads++; gif }, "content://media/g", startUs = 2_000_000)
        overlay.configure(Size(400, 200))

        val shown = listOf(2_000_000L, 2_099_999L, 2_100_000L, 2_250_000L, 2_300_000L, 2_450_000L, 5_000_000L).map { timeUs ->
            val bitmap = overlay.getBitmap(timeUs)
            assertEquals(4 to 2, bitmap.width to bitmap.height)
            bitmap.getPixel(3, 1)
        }

        val (red, green, blue) = colors.map { it or 0xFF000000.toInt() }
        assertEquals(listOf(red, red, green, blue, red, green, red), shown)
        assertEquals("the file is read once", 1, reads)
        // Media3 draws an overlay at its own size: scaled to the frame's, it fills it.
        assertEquals(100f to 100f, overlay.getOverlaySettings(2_000_000).scale.let { it.first to it.second })
    }

    @Test
    fun `the picture changes, and goes to the GPU again, only when the frame does`() {
        val overlay = GifOverlay({ GifFile.read(rgb()) }, "content://media/g", startUs = 0)
        overlay.configure(Size(4, 2))
        val bitmap = overlay.getBitmap(0)
        val drawn = bitmap.generationId
        assertSame(bitmap, overlay.getBitmap(33_333))
        assertEquals(drawn, bitmap.generationId)
        assertSame(bitmap, overlay.getBitmap(133_333))
        assertNotEquals(drawn, bitmap.generationId)
    }

    @Test
    fun `the editor calls it a GIF layer`() {
        val photo = MediaOverlay("i", 0, 1_000_000, uri = "content://media/i", kind = MediaKind.IMAGE, media = MediaInfo(4, 2))
        val gif = photo.copy(media = MediaInfo(4, 2, animationUs = 300_000))
        val video = photo.copy(kind = MediaKind.VIDEO, sourceDurationUs = 1_000_000)
        assertEquals(
            listOf("Photo layer", "GIF layer", "Video layer"),
            listOf(photo, gif, video).map { OverlayNames.title(it, context.resources) },
        )
    }

    @Test
    fun `a GIF that can't be read shows nothing`() {
        val overlay = GifOverlay({ null }, "content://media/gone", startUs = 0)
        overlay.configure(Size(400, 200))
        val bitmap = overlay.getBitmap(0)
        assertEquals(1 to 1, bitmap.width to bitmap.height)
        assertEquals(Color.TRANSPARENT, bitmap.getPixel(0, 0))
        assertEquals(400f to 200f, overlay.getOverlaySettings(0).scale.let { it.first to it.second })
    }
}
