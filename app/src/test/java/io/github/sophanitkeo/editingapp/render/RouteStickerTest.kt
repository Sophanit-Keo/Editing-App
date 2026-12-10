package io.github.sophanitkeo.editingapp.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sophanitkeo.editingapp.core.activity.ActivityFiles
import io.github.sophanitkeo.editingapp.core.activity.ActivityReplay
import io.github.sophanitkeo.editingapp.core.activity.ActivityStats
import io.github.sophanitkeo.editingapp.core.model.ActivitySource
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.photo.PhotoGif
import io.github.sophanitkeo.editingapp.core.photo.PhotoOverlays
import io.github.sophanitkeo.editingapp.core.photo.PhotoScene
import io.github.sophanitkeo.editingapp.core.render.OverlayScene
import io.github.sophanitkeo.editingapp.core.render.SceneItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

/** The route sticker: the route's outline and the activity's stats under it, with nothing behind them. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class RouteStickerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val renderer = OverlayRenderer(OverlayFonts(context), OverlayStrings.from(context.resources), Locale.US)
    private val track = TestTracks.parkLoop
    private val link = ActivityFiles.linkTo(track, "loop.fit", "Park loop", ActivitySource.FILE)
    private val sticker = PhotoOverlays.routeSticker("s", ActivityStats.stickerFields(Sport.RUNNING, link.summary), UnitSystem.METRIC)
    private val project = PhotoProject(
        id = "p",
        name = "Park loop",
        createdAtEpochMs = 0,
        updatedAtEpochMs = 0,
        sport = Sport.RUNNING,
        sourceUri = "content://media/photo",
        sourceWidth = 1080,
        sourceHeight = 1350,
        activity = link,
        overlays = listOf(sticker),
    )
    private val replay = ActivityReplay(track, PhotoGif.FRAMES)

    @Test
    fun routeStickers() {
        // White on a photo as it's added; black on a bright one, halfway through drawing itself in a GIF.
        val black = project.copy(overlays = listOf(sticker.copy(color = Rgba.BLACK)))
        val halfway = replay.momentAt(PhotoGif.FRAMES / 2)
        val image = createBitmap(1080, 675)
        Canvas(image).apply {
            drawBitmap(render(PhotoScene.of(project, track), 540, 675, ::park), 0f, 0f, null)
            drawBitmap(render(PhotoScene.of(black, track, halfway), 540, 675, ::beach), 540f, 0f, null)
        }

        image.captureRoboImage("src/test/screenshots/route_sticker.png")
    }

    @Test
    fun theStatsStayPutWhileTheyCountUp() {
        val target = OverlayTarget(1080, 1350)
        val sizes = listOf(0, 1, 20, 40, PhotoGif.FRAMES - 1).map { index ->
            renderer.measure(PhotoScene.itemOf(sticker, project, track, replay.momentAt(index)), Sport.RUNNING, target)
        }

        assertEquals(sizes.first(), sizes.last())
        assertEquals(1, sizes.distinct().size)
        // And the route draws itself.
        val start = render(PhotoScene.of(project, track, replay.momentAt(0)), 540, 675, ::black)
        val end = render(PhotoScene.of(project, track, replay.momentAt(PhotoGif.FRAMES - 1)), 540, 675, ::black)
        assertTrue(lit(start) < lit(end))
    }

    @Test
    fun withoutTheRouteTheEditorShowsAStandInAndExportsTheStatsAlone() {
        val target = OverlayTarget(1080, 1350)
        val noTrack = PhotoScene.itemOf(sticker, project, track = null)

        val statsAlone = renderer.measure(noTrack, Sport.RUNNING, target)!!
        val standIn = renderer.measure(noTrack, Sport.RUNNING, target.copy(placeholders = true))!!
        val whole = renderer.measure(PhotoScene.itemOf(sticker, project, track), Sport.RUNNING, target)!!

        assertTrue(standIn.height > statsAlone.height)
        assertTrue(whole.height > statsAlone.height)
        assertNull(renderer.measure(SceneItem(sticker.copy(fields = emptyList())), Sport.RUNNING, target))
        assertNotNull(renderer.measure(SceneItem(sticker.copy(fields = emptyList())), Sport.RUNNING, target.copy(placeholders = true)))
    }

    @Test
    fun aLightStickerHasASoftShadowOnPhotosButNotWhereItCantKeepOne() {
        assertEquals(Rgba.WHITE, sticker.color)
        val scene = OverlayScene(listOf(PhotoScene.itemOf(sticker, project, track)), sport = Sport.RUNNING)
        fun grey(target: OverlayTarget): Int {
            val bitmap = createBitmap(target.width, target.height)
            renderer.draw(Canvas(bitmap), scene, target)
            return pixels(bitmap).count { Color.alpha(it) > 0 && Color.red(it) < 128 }
        }

        assertTrue(grey(OverlayTarget(540, 675)) > 100)
        assertEquals(0, grey(OverlayTarget(540, 675, shadows = false)))
    }

    private fun render(scene: OverlayScene, width: Int, height: Int, background: (Canvas, Int, Int) -> Unit): Bitmap {
        val bitmap = createBitmap(width, height)
        val canvas = Canvas(bitmap)
        background(canvas, width, height)
        renderer.draw(canvas, scene, OverlayTarget(width, height))
        return bitmap
    }

    private fun pixels(bitmap: Bitmap): IntArray {
        val all = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(all, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return all
    }

    /** How many pixels aren't black. */
    private fun lit(bitmap: Bitmap): Int = pixels(bitmap).count { it and 0xFFFFFF != 0 }

    @Suppress("UNUSED_PARAMETER")
    private fun black(canvas: Canvas, width: Int, height: Int) = canvas.drawColor(Color.BLACK)

    /** Stand-in for a photo in a park: sky at the top, grass in the shade at the bottom. */
    private fun park(canvas: Canvas, width: Int, height: Int) = gradient(canvas, width, height, 0xFFB9C9D6, 0xFF6F9A6A, 0xFF2C4A33)

    /** Stand-in for a photo on a beach: pale sky over pale sand. */
    private fun beach(canvas: Canvas, width: Int, height: Int) = gradient(canvas, width, height, 0xFFDCEBF5, 0xFFF3E6CC, 0xFFE8D3A8)

    private fun gradient(canvas: Canvas, width: Int, height: Int, top: Long, middle: Long, bottom: Long) {
        val paint = Paint().apply {
            shader = LinearGradient(
                0f,
                0f,
                0f,
                height.toFloat(),
                intArrayOf(top.toInt(), middle.toInt(), bottom.toInt()),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }
}
