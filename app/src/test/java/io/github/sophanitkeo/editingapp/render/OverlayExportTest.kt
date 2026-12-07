package io.github.sophanitkeo.editingapp.render

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.model.AspectRatio
import io.github.sophanitkeo.editingapp.core.model.CanvasSpec
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.ClipTime
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.Player
import io.github.sophanitkeo.editingapp.core.model.RaceClockOverlay
import io.github.sophanitkeo.editingapp.core.model.ScoreEvent
import io.github.sophanitkeo.editingapp.core.model.ScoreboardOverlay
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.render.CanvasMath
import io.github.sophanitkeo.editingapp.core.render.OverlayTimeline
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.OverlayPlacer
import io.github.sophanitkeo.editingapp.media.effects.OverlayTimelineLayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

/** The overlays as exports draw them, and where new overlays are put. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class OverlayExportTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private fun renderer() = OverlayRenderer(OverlayFonts(context), OverlayStrings.from(context.resources), Locale.US)

    private val clip = Clip.video("a", "content://media/a", 10_000_000, MediaInfo(1920, 1080, frameRate = 30f))

    // "GO" for the first 2 s; a scoreboard throughout, with a point at 1 s.
    private val project = VideoProject(
        id = "p",
        name = "Final",
        createdAtEpochMs = 0,
        updatedAtEpochMs = 0,
        clips = listOf(clip),
        overlays = listOf(
            TextOverlay("t", 0, 2_000_000, text = "GO"),
            ScoreboardOverlay("s", 0, 10_000_000),
        ),
        scoreEvents = listOf(ScoreEvent("e", "s", ClipTime("a", 1_000_000), Player.A)),
    )

    @Test
    fun `an export redraws its overlays only when they change`() {
        val layer = OverlayTimelineLayer(OverlayTimeline(project), renderer())

        assertEquals(layer.frameKey(200_000), layer.frameKey(900_000))
        // The point at 1 s, then the text going at 2 s.
        assertNotEquals(layer.frameKey(900_000), layer.frameKey(1_000_000))
        assertEquals(layer.frameKey(1_000_000), layer.frameKey(1_900_000))
        assertNotEquals(layer.frameKey(1_900_000), layer.frameKey(2_000_000))
    }

    @Test
    fun `an export draws what shows, and leaves an unknown race time out`() {
        val drawn = draw(OverlayTimelineLayer(OverlayTimeline(project), renderer()), 1_500_000)
        assertTrue(drawn.hasVisiblePixels())

        // Nothing says what the race time is in this footage: a video shows no clock rather than "–:––".
        val clockOnly = project.copy(overlays = listOf(RaceClockOverlay("c", 0, 10_000_000)), scoreEvents = emptyList())
        val clock = draw(OverlayTimelineLayer(OverlayTimeline(clockOnly), renderer()), 1_500_000)
        assertFalse(clock.hasVisiblePixels())
    }

    @Test
    fun `new overlays are moved fully onto the canvas`() {
        val wide = project.copy(canvas = CanvasSpec(aspect = AspectRatio.RATIO_9_16), overlays = emptyList())
        val text = TextOverlay(
            "t",
            0,
            2_000_000,
            transform = Transform(centerX = 0.95f, centerY = 0.99f),
            text = "WORLD CHAMPIONSHIP FINAL",
        )
        val renderer = renderer()

        val placed = OverlayPlacer(renderer).place(wide, text)

        assertTrue(placed.transform.centerX < 0.95f)
        assertTrue(placed.transform.centerY < 0.99f)
        // Every corner is inside the frame.
        val size = CanvasMath.outputSize(wide.canvas.aspect, 1080)
        val target = OverlayTarget(size.width, size.height, placeholders = true)
        val item = OverlayTimeline(wide).itemAt(placed, 0)
        val corners = renderer.corners(item, wide.sport, target)!!
        corners.toList().chunked(2).forEach { (x, y) ->
            assertTrue("x = $x", x in 0f..size.width.toFloat())
            assertTrue("y = $y", y in 0f..size.height.toFloat())
        }
        // An overlay that already fits stays where it was put.
        val centered = text.copy(transform = Transform(), text = "GO")
        assertEquals(centered, OverlayPlacer(renderer).place(wide, centered))
    }

    private fun draw(layer: OverlayTimelineLayer, timelineUs: Long): Bitmap {
        val bitmap = createBitmap(540, 960)
        layer.draw(Canvas(bitmap), timelineUs)
        return bitmap
    }

    private fun Bitmap.hasVisiblePixels(): Boolean {
        val pixels = IntArray(width * height)
        getPixels(pixels, 0, width, 0, 0, width, height)
        return pixels.any { it ushr 24 != 0 }
    }
}
