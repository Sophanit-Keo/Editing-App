package io.github.sophanitkeo.editingapp.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.BadgeOverlay
import io.github.sophanitkeo.editingapp.core.model.ClockFormat
import io.github.sophanitkeo.editingapp.core.model.Competitor
import io.github.sophanitkeo.editingapp.core.model.FontId
import io.github.sophanitkeo.editingapp.core.model.Player
import io.github.sophanitkeo.editingapp.core.model.RaceClockConfig
import io.github.sophanitkeo.editingapp.core.model.RaceClockOverlay
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.ScoreboardConfig
import io.github.sophanitkeo.editingapp.core.model.ScoreboardKind
import io.github.sophanitkeo.editingapp.core.model.ScoreboardOverlay
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.SportIcon
import io.github.sophanitkeo.editingapp.core.model.StatField
import io.github.sophanitkeo.editingapp.core.model.StatType
import io.github.sophanitkeo.editingapp.core.model.StatsLayout
import io.github.sophanitkeo.editingapp.core.model.StatsOverlay
import io.github.sophanitkeo.editingapp.core.model.StickerOverlay
import io.github.sophanitkeo.editingapp.core.model.TextBox
import io.github.sophanitkeo.editingapp.core.model.TextOutline
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.TextStyle
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.render.OverlayScene
import io.github.sophanitkeo.editingapp.core.render.SceneItem
import io.github.sophanitkeo.editingapp.core.render.ScoreState
import io.github.sophanitkeo.editingapp.core.sports.TennisScore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class OverlayRendererTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val renderer = OverlayRenderer(OverlayFonts(context), OverlayStrings.from(context.resources), Locale.US)

    /** A tennis match in the third set: 6-4, 6-7(5), then 4-4 with the receiver at 40-30: break point. */
    private val tennis: TennisScore = run {
        var score = TennisScore.start()
        fun point(winner: Player) {
            score = score.pointWonBy(winner)
        }
        fun game(winner: Player) = repeat(4) { point(winner) }
        repeat(4) { game(Player.A); game(Player.B) }
        repeat(2) { game(Player.A) }
        repeat(6) { game(Player.A); game(Player.B) }
        repeat(5) { point(Player.A); point(Player.B) }
        repeat(2) { point(Player.B) }
        repeat(4) { game(Player.A); game(Player.B) }
        val server = score.server
        listOf(server.opponent, server, server.opponent, server, server.opponent).forEach(::point)
        score
    }

    private val board = ScoreboardOverlay(
        id = "sb",
        startUs = 0,
        endUs = 1,
        transform = Transform(centerX = 0.36f, centerY = 0.09f),
        config = ScoreboardConfig(a = Competitor("Keo", Rgba.VOLT), b = Competitor("Martínez", Rgba.SIGNAL_ORANGE)),
    )

    @Test
    fun portraitHighlight() {
        val clock = RaceClockOverlay(
            id = "c",
            startUs = 0,
            endUs = 1,
            transform = Transform(centerX = 0.8f, centerY = 0.08f),
            clock = RaceClockConfig(label = "Race time", format = ClockFormat.WITH_TENTHS),
        )
        val title = TextOverlay(
            id = "t",
            startUs = 0,
            endUs = 1,
            transform = Transform(centerX = 0.5f, centerY = 0.45f, rotationDegrees = -4f),
            text = "Last lap\nkick!",
            style = TextStyle(font = FontId.ANTON, outline = TextOutline(), allCaps = true),
        )
        val stats = StatsOverlay(
            id = "s",
            startUs = 0,
            endUs = 1,
            transform = Transform(centerX = 0.5f, centerY = 0.78f),
            fields = listOf(
                StatField(StatType.DISTANCE, 10_000.0),
                StatField(StatType.TIME, 2_712.0),
                StatField(StatType.PACE, 271.2),
            ),
            title = "City 10K",
        )
        val scene = OverlayScene(
            items = listOf(
                SceneItem(board, score = ScoreState.Tennis(tennis)),
                SceneItem(clock, clockText = "1:05.3"),
                SceneItem(title),
                SceneItem(stats),
            ),
            clipBadge = Badge.REPLAY,
            sport = Sport.RUNNING,
        )
        render(scene, 540, 960).captureRoboImage("src/test/screenshots/overlays_portrait.png")
    }

    @Test
    fun landscapeHighlight() {
        val points = board.copy(
            transform = Transform(centerX = 0.2f, centerY = 0.14f),
            config = board.config.copy(
                kind = ScoreboardKind.POINTS,
                a = Competitor("Lions", Rgba.COURT_BLUE),
                b = Competitor("Hawks", Rgba.SIGNAL_ORANGE),
                periodLabel = "2nd half",
            ),
        )
        val card = StatsOverlay(
            id = "s",
            startUs = 0,
            endUs = 1,
            transform = Transform(centerX = 0.84f, centerY = 0.72f),
            fields = listOf(
                StatField(StatType.DISTANCE, 42_195.0),
                StatField(StatType.SPEED, 9.4),
                StatField(StatType.ELEVATION_GAIN, 812.0),
                StatField(StatType.HEART_RATE, 158.0),
            ),
            layout = StatsLayout.CARD,
            units = UnitSystem.IMPERIAL,
            title = "Gran fondo",
        )
        val boxed = TextOverlay(
            id = "t",
            startUs = 0,
            endUs = 1,
            transform = Transform(centerX = 0.36f, centerY = 0.82f),
            text = "ស្វាគមន៍ · Welcome",
            style = TextStyle(font = FontId.OSWALD, sizeFraction = 0.06f, box = TextBox(), shadow = false),
        )
        val pb = BadgeOverlay(id = "b", startUs = 0, endUs = 1, transform = Transform(centerX = 0.86f, centerY = 0.1f), badge = Badge.PB)
        val sticker = StickerOverlay(
            id = "k",
            startUs = 0,
            endUs = 1,
            transform = Transform(centerX = 0.55f, centerY = 0.4f, scale = 1.5f, rotationDegrees = 12f),
            icon = SportIcon.TROPHY,
            color = Rgba.VOLT,
        )
        val scene = OverlayScene(
            items = listOf(
                SceneItem(points, score = ScoreState.Points(3, 1)),
                SceneItem(card),
                SceneItem(boxed),
                SceneItem(pb),
                SceneItem(sticker),
            ),
            sport = Sport.CYCLING,
        )
        render(scene, 960, 540).captureRoboImage("src/test/screenshots/overlays_landscape.png")
    }

    @Test
    fun squareResult() {
        var won = TennisScore.start()
        repeat(2 * 6 * 4) { won = won.pointWonBy(Player.B) }
        val finalBoard = board.copy(transform = Transform(centerX = 0.5f, centerY = 0.16f))
        val big = StatsOverlay(
            id = "s",
            startUs = 0,
            endUs = 1,
            transform = Transform(centerX = 0.5f, centerY = 0.55f),
            fields = listOf(StatField(StatType.TIME, 4_383.0, label = "New PB")),
            layout = StatsLayout.BIG_NUMBER,
            title = "Half marathon",
        )
        val unsetClock = RaceClockOverlay(id = "c", startUs = 0, endUs = 1, transform = Transform(centerX = 0.5f, centerY = 0.86f))
        val scene = OverlayScene(
            items = listOf(
                SceneItem(finalBoard, score = ScoreState.Tennis(won)),
                SceneItem(big),
                SceneItem(unsetClock, clockText = null),
            ),
            clipBadge = Badge.WIN,
        )
        render(scene, 720, 720, placeholders = true).captureRoboImage("src/test/screenshots/overlays_square.png")
    }

    @Test
    fun anUnsetClockIsLeftOutOfVideos() {
        val clock = RaceClockOverlay(id = "c", startUs = 0, endUs = 1)
        val target = OverlayTarget(1080, 1920)
        assertNull(renderer.measure(SceneItem(clock), Sport.RUNNING, target))
        assertNotNull(renderer.measure(SceneItem(clock), Sport.RUNNING, target.copy(placeholders = true)))
    }

    @Test
    fun statsWithoutNumbersAreLeftOutOfVideos() {
        val target = OverlayTarget(1080, 1920)
        val empty = StatsOverlay(
            id = "s",
            startUs = 0,
            endUs = 1,
            fields = listOf(StatField(StatType.DISTANCE), StatField(StatType.CUSTOM, label = "Aces", text = " ")),
        )
        assertNull(renderer.measure(SceneItem(empty), Sport.RUNNING, target))
        // The editors show them, faded, so they can be filled in.
        assertNotNull(renderer.measure(SceneItem(empty), Sport.RUNNING, target.copy(placeholders = true)))
        // One number is enough to show them all.
        val one = empty.copy(fields = listOf(StatField(StatType.DISTANCE), StatField(StatType.TIME, 2_712.0)))
        assertNotNull(renderer.measure(SceneItem(one), Sport.RUNNING, target))
        // A big number shows only its first stat.
        assertNull(renderer.measure(SceneItem(one.copy(layout = StatsLayout.BIG_NUMBER)), Sport.RUNNING, target))
    }

    @Test
    fun hitTestingFollowsScaleAndTurn() {
        val target = OverlayTarget(1000, 1000)
        val sticker = StickerOverlay(id = "k", startUs = 0, endUs = 1, icon = SportIcon.RUN)
        val item = SceneItem(sticker)
        // 14% of the short edge: 140 px square around the middle.
        assertEquals(ItemSize(140f, 140f), renderer.measure(item, Sport.OTHER, target))
        assertTrue(renderer.hitTest(item, Sport.OTHER, target, 560f, 560f, slop = 0f))
        assertFalse(renderer.hitTest(item, Sport.OTHER, target, 580f, 500f, slop = 0f))
        assertTrue(renderer.hitTest(item, Sport.OTHER, target, 580f, 500f, slop = 15f))
        // Twice the size, turned by 45°: the corner direction reaches further than the side.
        val turned = SceneItem(sticker.copy(transform = Transform(scale = 2f, rotationDegrees = 45f)))
        assertTrue(renderer.hitTest(turned, Sport.OTHER, target, 690f, 500f, slop = 0f))
        assertFalse(renderer.hitTest(turned, Sport.OTHER, target, 680f, 680f, slop = 0f))
        val corners = renderer.corners(turned, Sport.OTHER, target)!!
        assertEquals(500f, corners[0], 0.5f)
        assertEquals(500f - 140f * Math.sqrt(2.0).toFloat(), corners[1], 0.5f)
    }

    private fun render(scene: OverlayScene, width: Int, height: Int, placeholders: Boolean = false): Bitmap {
        val bitmap = createBitmap(width, height)
        val canvas = Canvas(bitmap)
        footage(canvas, width, height)
        renderer.draw(canvas, scene, OverlayTarget(width, height, placeholders))
        return bitmap
    }

    /** Stand-in footage: a sunny court with a bright band, so light and dark graphics can both be judged. */
    private fun footage(canvas: Canvas, width: Int, height: Int) {
        val paint = Paint().apply {
            shader = LinearGradient(
                0f,
                0f,
                width.toFloat(),
                height.toFloat(),
                intArrayOf(0xFF2F7D4F.toInt(), 0xFF6FB07A.toInt(), 0xFFC9D6B8.toInt(), 0xFF3E5E8C.toInt()),
                floatArrayOf(0f, 0.4f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }
}
