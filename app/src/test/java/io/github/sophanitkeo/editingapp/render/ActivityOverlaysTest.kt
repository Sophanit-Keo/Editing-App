package io.github.sophanitkeo.editingapp.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sophanitkeo.editingapp.core.activity.ActivityFiles
import io.github.sophanitkeo.editingapp.core.activity.ActivityTrack
import io.github.sophanitkeo.editingapp.core.activity.TestFit
import io.github.sophanitkeo.editingapp.core.model.ActivitySource
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.RouteOverlay
import io.github.sophanitkeo.editingapp.core.model.RouteStyle
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.StatField
import io.github.sophanitkeo.editingapp.core.model.StatType
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.render.OverlayScene
import io.github.sophanitkeo.editingapp.core.render.OverlayTimeline
import io.github.sophanitkeo.editingapp.core.render.SceneItem
import io.github.sophanitkeo.editingapp.core.timeline.OverlayFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** A watch activity's data over footage: live stats, the route seen from above and the elevation profile. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class ActivityOverlaysTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val renderer = OverlayRenderer(OverlayFonts(context), OverlayStrings.from(context.resources), Locale.US)

    /** A ten-minute loop around a park, over two hills, at about 3.3 m/s. */
    private val loop: ActivityTrack = run {
        val points = mutableListOf<TestFit.Point>()
        var distance = 0.0
        var last: Pair<Double, Double>? = null
        for (second in 0..600) {
            val t = 2 * PI * second / 600
            // A rounded, lopsided loop of about 2 km.
            val north = 260 * sin(t) + 60 * sin(2 * t)
            val east = 380 * cos(t) - 40 * cos(3 * t)
            last?.let { (n, e) -> distance += hypot(north - n, east - e) }
            last = north to east
            points += TestFit.Point(
                seconds = second,
                latitude = 11.55 + north / 111_320.0,
                longitude = 104.92 + east / (111_320.0 * cos(11.55 * PI / 180)),
                distanceM = distance,
                altitudeM = 12 + 9 * sin(2 * t + 0.6) + 4 * sin(5 * t),
                speedMps = 3.3,
                heartRate = 150 + (second / 60),
            )
        }
        ActivityFiles.read(TestFit.activity(points))
    }

    private val link = ActivityFiles.linkTo(loop, "loop.fit", "Park loop", ActivitySource.FILE)

    /** A minute of footage filmed from the loop's fourth minute. */
    private val project = VideoProject(
        id = "p",
        name = "Park loop",
        createdAtEpochMs = 0,
        updatedAtEpochMs = 0,
        sport = Sport.RUNNING,
        clips = listOf(Clip.video("a", "content://media/a", 60_000_000, MediaInfo(1080, 1920), recordedAtEpochMs = TestFit.START_MS + 200_000)),
        activity = link,
    )

    private val stats = OverlayFactory.activityStats(
        "s",
        project,
        UnitSystem.METRIC,
        listOf(StatField(StatType.DISTANCE), StatField(StatType.PACE), StatField(StatType.HEART_RATE)),
    )
    private val map = OverlayFactory.route("m", project, RouteStyle.MAP)
    private val profile = OverlayFactory.route("e", project, RouteStyle.ELEVATION)

    @Test
    fun liveStatsRouteAndElevation() {
        val withOverlays = project.copy(overlays = listOf(stats, map, profile))

        // 30 s into the clip: 3:50 into the loop.
        val scene = OverlayTimeline(withOverlays, loop).sceneAt(30_000_000)

        render(scene, 540, 960).captureRoboImage("src/test/screenshots/overlays_activity.png")
    }

    @Test
    fun theMarkerMovesAlongTheRouteAsTheVideoPlays() {
        val withMap = project.copy(overlays = listOf(map))
        val timeline = OverlayTimeline(withMap, loop)

        val early = render(timeline.sceneAt(1_000_000), 540, 960, background = Color.BLACK)
        val later = render(timeline.sceneAt(50_000_000), 540, 960, background = Color.BLACK)

        assertNotEquals(pixels(early), pixels(later))
    }

    @Test
    fun routesShowNothingInVideosWithoutTheActivity() {
        val target = OverlayTarget(1080, 1920)
        val item = SceneItem(RouteOverlay(id = "r", startUs = 0, endUs = 1))

        assertNull(renderer.measure(item, Sport.RUNNING, target))
        // The editors show a faded stand-in until the activity is there.
        assertNotNull(renderer.measure(item, Sport.RUNNING, target.copy(placeholders = true)))
    }

    @Test
    fun aMapKeepsTheRoutesShape() {
        val target = OverlayTarget(1000, 1000)
        val item = OverlayTimeline(project.copy(overlays = listOf(map)), loop).itemAt(map, 0)

        val size = renderer.measure(item, Sport.RUNNING, target)!!

        // The loop is wider (east to west) than it is tall.
        assertTrue(size.width > size.height)
    }

    private fun render(scene: OverlayScene, width: Int, height: Int, background: Int? = null): Bitmap {
        val bitmap = createBitmap(width, height)
        val canvas = Canvas(bitmap)
        if (background != null) canvas.drawColor(background) else footage(canvas, width, height)
        renderer.draw(canvas, scene, OverlayTarget(width, height))
        return bitmap
    }

    private fun pixels(bitmap: Bitmap): List<Int> {
        val all = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(all, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return all.toList()
    }

    /** Stand-in footage: a park path in the evening, light at the top and dark at the bottom. */
    private fun footage(canvas: Canvas, width: Int, height: Int) {
        val paint = android.graphics.Paint().apply {
            shader = android.graphics.LinearGradient(
                0f,
                0f,
                0f,
                height.toFloat(),
                intArrayOf(0xFFB9C9D6.toInt(), 0xFF6F9A6A.toInt(), 0xFF2C4A33.toInt()),
                floatArrayOf(0f, 0.45f, 1f),
                android.graphics.Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }
}
