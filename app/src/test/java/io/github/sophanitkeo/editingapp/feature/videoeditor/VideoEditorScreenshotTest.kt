package io.github.sophanitkeo.editingapp.feature.videoeditor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.BadgeOverlay
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.ClipTime
import io.github.sophanitkeo.editingapp.core.model.Competitor
import io.github.sophanitkeo.editingapp.core.model.FontId
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.Player
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.ScoreEvent
import io.github.sophanitkeo.editingapp.core.model.ScoreboardConfig
import io.github.sophanitkeo.editingapp.core.model.ScoreboardOverlay
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.SportIcon
import io.github.sophanitkeo.editingapp.core.model.StatField
import io.github.sophanitkeo.editingapp.core.model.StatType
import io.github.sophanitkeo.editingapp.core.model.StatsOverlay
import io.github.sophanitkeo.editingapp.core.model.TextBox
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.TextStyle
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.OverlayPanelActions
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.StickerSheetContent
import io.github.sophanitkeo.editingapp.media.PreviewState
import io.github.sophanitkeo.editingapp.render.OverlayFonts
import io.github.sophanitkeo.editingapp.render.OverlayRenderer
import io.github.sophanitkeo.editingapp.render.OverlayStrings
import io.github.sophanitkeo.editingapp.ui.theme.EditingAppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class VideoEditorScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private val rally = Clip.video("rally", "content://media/rally", 6_000_000, MediaInfo(1920, 1080, frameRate = 120f, hasAudio = true))
    private val replay = rally.copy(
        id = "replay",
        trimStartUs = 3_000_000,
        trimEndUs = 6_000_000,
        speed = 0.5f,
        badge = Badge.REPLAY,
        volume = 0f,
    )
    private val celebration = Clip.video("win", "content://media/win", 4_000_000, MediaInfo(1080, 1920, frameRate = 30f, hasAudio = true))
    private val photo = Clip.image("photo", "content://media/photo", media = MediaInfo(4000, 3000))
    private val project = VideoProject(
        id = "p",
        name = "Club final · match point",
        createdAtEpochMs = 0,
        updatedAtEpochMs = 0,
        sport = Sport.TENNIS,
        clips = listOf(rally, replay, celebration, photo),
    )

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val renderer = OverlayRenderer(OverlayFonts(context), OverlayStrings.from(context.resources), Locale.US)

    // On the timeline: rally 0–6 s, the replay 6–12 s, the celebration 12–16 s and the photo 16–19 s.
    private val scoreboard = ScoreboardOverlay(
        id = "score",
        startUs = 0,
        endUs = 19_000_000,
        config = ScoreboardConfig(a = Competitor("KEO", Rgba.VOLT), b = Competitor("MARTÍNEZ", Rgba.SIGNAL_ORANGE)),
    )
    private val matchPoint = TextOverlay(
        id = "text",
        startUs = 6_000_000,
        endUs = 9_000_000,
        transform = Transform(centerY = 0.62f),
        text = "MATCH POINT",
        style = TextStyle(font = FontId.ANTON, box = TextBox()),
    )
    private val stats = StatsOverlay(
        id = "stats",
        startUs = 12_000_000,
        endUs = 19_000_000,
        fields = listOf(
            StatField(StatType.TIME, value = 5_520.0, label = "MATCH TIME"),
            StatField(StatType.CUSTOM, label = "ACES", text = "12"),
            StatField(StatType.DISTANCE),
        ),
    )
    private val badge = BadgeOverlay("pb", 500_000, 3_000_000, badge = Badge.PB)
    private val withOverlays = project.copy(
        overlays = listOf(scoreboard, matchPoint, stats, badge),
        scoreEvents = listOf(1, 2, 3, 4).map { second ->
            ScoreEvent("e$second", "score", ClipTime("rally", second * 1_000_000L), if (second == 3) Player.B else Player.A)
        },
    )

    private fun show(
        state: VideoEditorUiState,
        actions: VideoEditorActions = VideoEditorActions(),
        overlayRenderer: OverlayRenderer? = null,
        playheadUs: Long = 7_500_000L,
    ) {
        compose.setContent {
            EditingAppTheme {
                VideoEditorContent(
                    state = state,
                    previewState = PreviewState(isReady = true),
                    playheadUs = { playheadUs },
                    snackbarHostState = SnackbarHostState(),
                    actions = actions,
                    preview = { modifier ->
                        // Stands in for the video, which Robolectric can't decode.
                        Box(
                            modifier.background(Brush.verticalGradient(listOf(Color(0xFF1B5E20), Color(0xFF0B2A10)))),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("PREVIEW", color = Color.White, style = MaterialTheme.typography.titleMedium)
                        }
                    },
                    overlayRenderer = overlayRenderer,
                )
            }
        }
    }

    @Test
    fun editorWithNothingSelected() {
        show(VideoEditorUiState(loading = false, project = project, canUndo = true))
        compose.onRoot().captureRoboImage("src/test/screenshots/video_editor.png")
    }

    @Test
    fun editorWithSelectedReplay() {
        var deselected = false
        show(
            VideoEditorUiState(loading = false, project = project, selectedClipId = "replay", canUndo = true),
            VideoEditorActions(tools = EditorTools(onDeselect = { deselected = true })),
        )
        compose.onRoot().captureRoboImage("src/test/screenshots/video_editor_selected.png")
        compose.onNodeWithText("Close").performClick()
        assertEquals(true, deselected)
    }

    @Test
    fun speedPanel() {
        val slow = project.copy(clips = project.clips.map { if (it.id == "rally") it.copy(speed = 0.25f) else it })
        show(VideoEditorUiState(loading = false, project = slow, selectedClipId = "rally", panel = EditorPanel.SPEED))
        compose.onNodeWithText("Filmed at 120 fps: stays smooth down to 0.25×.").assertExists()
        compose.onRoot().captureRoboImage("src/test/screenshots/video_editor_speed.png")
    }

    @Test
    fun scoreboardSelected() {
        val scored = mutableListOf<Player>()
        show(
            VideoEditorUiState(loading = false, project = withOverlays, selectedOverlayId = "score", canUndo = true),
            VideoEditorActions(overlayPanel = OverlayPanelActions(onScorePoint = { scored += it })),
            renderer,
        )
        // At 7.5 s, four points of the first game have been played: 40-15.
        compose.onNodeWithText("Score here: 0–0 · 40–15").assertExists()
        compose.onRoot().captureRoboImage("src/test/screenshots/video_editor_scoreboard.png")
        compose.onNodeWithText("+1 MARTÍNEZ").performClick()
        assertEquals(listOf(Player.B), scored)
    }

    @Test
    fun textFonts() {
        show(VideoEditorUiState(loading = false, project = withOverlays, selectedOverlayId = "text"), overlayRenderer = renderer)
        compose.onNodeWithText("Font").performClick()
        compose.onRoot().captureRoboImage("src/test/screenshots/video_editor_text_font.png")
    }

    @Test
    fun statsPanel() {
        // Selecting an overlay brings the playhead to it.
        show(
            VideoEditorUiState(loading = false, project = withOverlays, selectedOverlayId = "stats"),
            overlayRenderer = renderer,
            playheadUs = 14_500_000L,
        )
        compose.onRoot().captureRoboImage("src/test/screenshots/video_editor_stats.png")
    }

    @Test
    fun stickers() {
        val picked = mutableListOf<Any>()
        compose.setContent {
            EditingAppTheme {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    StickerSheetContent(onBadge = { picked += it }, onSticker = { picked += it })
                }
            }
        }
        compose.onRoot().captureRoboImage("src/test/screenshots/stickers.png")
        compose.onNodeWithText("FINISH").performClick()
        compose.onNodeWithContentDescription("Trophy").performClick()
        assertEquals(listOf<Any>(Badge.FINISH, SportIcon.TROPHY), picked)
    }

    @Test
    fun missingProject() {
        var back = false
        show(VideoEditorUiState(loading = false, missing = true), VideoEditorActions(onBack = { back = true }))
        compose.onNodeWithText("This project no longer exists.").assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals(true, back)
    }
}
