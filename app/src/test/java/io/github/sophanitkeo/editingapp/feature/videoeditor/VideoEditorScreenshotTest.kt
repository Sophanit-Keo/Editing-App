package io.github.sophanitkeo.editingapp.feature.videoeditor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sophanitkeo.editingapp.core.model.Adjustments
import io.github.sophanitkeo.editingapp.core.model.Animation
import io.github.sophanitkeo.editingapp.core.model.AnimationKind
import io.github.sophanitkeo.editingapp.core.model.AspectRatio
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.BadgeOverlay
import io.github.sophanitkeo.editingapp.core.model.CanvasSpec
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.ClipKeyframes
import io.github.sophanitkeo.editingapp.core.model.ClipTime
import io.github.sophanitkeo.editingapp.core.model.Competitor
import io.github.sophanitkeo.editingapp.core.model.FilterId
import io.github.sophanitkeo.editingapp.core.model.FitMode
import io.github.sophanitkeo.editingapp.core.model.FontId
import io.github.sophanitkeo.editingapp.core.model.Framing
import io.github.sophanitkeo.editingapp.core.model.ImageShape
import io.github.sophanitkeo.editingapp.core.model.Key
import io.github.sophanitkeo.editingapp.core.model.Keyframe
import io.github.sophanitkeo.editingapp.core.model.Look
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.MediaKind
import io.github.sophanitkeo.editingapp.core.model.MediaOverlay
import io.github.sophanitkeo.editingapp.core.model.Motion
import io.github.sophanitkeo.editingapp.core.model.MusicTrack
import io.github.sophanitkeo.editingapp.core.model.OverlayItem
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
import io.github.sophanitkeo.editingapp.core.model.Transition
import io.github.sophanitkeo.editingapp.core.model.TransitionType
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.model.VoiceOver
import io.github.sophanitkeo.editingapp.core.template.TextPreset
import io.github.sophanitkeo.editingapp.core.template.TextPresets
import io.github.sophanitkeo.editingapp.core.timeline.ClipKeyEdits
import io.github.sophanitkeo.editingapp.core.timeline.FramingPreset
import io.github.sophanitkeo.editingapp.core.timeline.SpeedRampPreset
import io.github.sophanitkeo.editingapp.core.timeline.TimelineMath
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.OverlayPanelActions
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.StickerSheetContent
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.MusicPanelActions
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.TransitionPanelActions
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.VoicePanelActions
import io.github.sophanitkeo.editingapp.feature.videoeditor.timeline.MusicLaneActions
import io.github.sophanitkeo.editingapp.feature.videoeditor.timeline.VoiceLaneActions
import io.github.sophanitkeo.editingapp.media.PreviewProblem
import io.github.sophanitkeo.editingapp.media.PreviewState
import io.github.sophanitkeo.editingapp.render.OverlayFonts
import io.github.sophanitkeo.editingapp.render.OverlayRenderer
import io.github.sophanitkeo.editingapp.render.OverlayStrings
import io.github.sophanitkeo.editingapp.ui.theme.EditingAppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
        previewState: PreviewState = PreviewState(isReady = true),
        voiceLevel: Float = 0f,
    ) {
        compose.setContent {
            EditingAppTheme {
                VideoEditorContent(
                    state = state,
                    previewState = previewState,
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
                    voiceLevel = { voiceLevel },
                )
            }
        }
    }

    @Test
    fun editorWithNothingSelected() {
        var choosingSong = 0
        show(
            VideoEditorUiState(loading = false, project = project, canUndo = true),
            VideoEditorActions(musicLane = MusicLaneActions(onAdd = { choosingSong++ })),
        )
        compose.onRoot().captureRoboImage("src/test/screenshots/video_editor.png")
        tapMusicLane()
        assertEquals(1, choosingSong)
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
        val ramps = mutableListOf<SpeedRampPreset>()
        show(
            VideoEditorUiState(loading = false, project = slow, selectedClipId = "rally", panel = EditorPanel.SPEED),
            VideoEditorActions(speedPanel = SpeedPanelActions(onRamp = { ramps += it })),
        )
        compose.onNodeWithText("Filmed at 120 fps: stays smooth down to 0.25×.").assertExists()
        compose.onRoot().captureRoboImage("src/test/screenshots/video_editor_speed.png")
        compose.onNodeWithText("Bullet time").performScrollTo().performClick()
        assertEquals(listOf(SpeedRampPreset.BULLET), ramps)
    }

    @Test
    fun speedRamp() {
        // The rally slows to 0.3x around 3 s of its file and speeds back up: the playhead is in its slow part.
        val hero = ClipKeyEdits.applySpeedRamp(project, "rally", SpeedRampPreset.HERO, 3_000_000)
        var reset = false
        show(
            VideoEditorUiState(loading = false, project = hero, selectedClipId = "rally", panel = EditorPanel.SPEED),
            VideoEditorActions(speedPanel = SpeedPanelActions(onReset = { reset = true })),
            playheadUs = TimelineMath.toTimelineUs(hero.clips, "rally", 3_000_000)!!,
        )
        compose.onNodeWithText("0.3×").assertExists()
        compose.onNodeWithContentDescription("Add keyframe").assertExists()
        compose.onNodeWithText("Filmed at 120 fps: stays smooth down to 0.25×.").assertExists()
        compose.onRoot().captureRoboImage("src/test/screenshots/video_editor_speed_ramp.png")
        compose.onNodeWithContentDescription("Back to normal speed").performClick()
        assertTrue(reset)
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
    fun textStyles() {
        val styled = withOverlays.copy(
            overlays = withOverlays.overlays.map { if (it is TextOverlay) TextPresets.apply(it, TextPreset.FIRE, animated = true) else it },
        )
        show(VideoEditorUiState(loading = false, project = styled, selectedOverlayId = "text"), overlayRenderer = renderer)
        compose.onNodeWithContentDescription("Fire").assertIsSelected()
        compose.onRoot().captureRoboImage("src/test/screenshots/video_editor_text_styles.png")
    }

    /** MATCH POINT pops in, then rises and grows into place over its first 1.5 s. */
    private val keyframed = withOverlays.copy(
        overlays = withOverlays.overlays.map { overlay ->
            if (overlay.id != "text") return@map overlay
            overlay.withMotion(
                Motion(
                    keyframes = listOf(
                        Keyframe(0, Transform(centerY = 0.62f)),
                        Keyframe(1_500_000, Transform(centerY = 0.45f, scale = 1.3f)),
                    ),
                    enter = Animation(AnimationKind.POP),
                ),
            )
        },
    )

    @Test
    fun keyframes() {
        show(VideoEditorUiState(loading = false, project = keyframed, selectedOverlayId = "text"), overlayRenderer = renderer)
        // At 7.5 s, the playhead is on the text's second keyframe.
        compose.onNodeWithContentDescription("Keyframe options").assertExists()
        compose.onNodeWithContentDescription("Next keyframe").assertIsNotEnabled()
        compose.onRoot().captureRoboImage("src/test/screenshots/video_editor_keyframes.png")
    }

    @Test
    fun animatePanel() {
        show(VideoEditorUiState(loading = false, project = keyframed, selectedOverlayId = "text"), overlayRenderer = renderer)
        compose.onNodeWithText("Animate").performScrollTo().performClick()
        compose.onNodeWithText("In: Pop").assertExists()
        compose.onRoot().captureRoboImage("src/test/screenshots/video_editor_animate.png")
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
    fun lookPanel() {
        val graded = project.copy(
            clips = project.clips.map {
                if (it.id == "rally") {
                    it.copy(
                        look = Look(
                            filter = FilterId.CLAY_COURT,
                            filterIntensity = 0.7f,
                            adjustments = Adjustments(contrast = 0.2f, warmth = 0.35f, vignette = 0.4f),
                        ),
                    )
                } else {
                    it
                }
            },
        )
        show(
            VideoEditorUiState(loading = false, project = graded, selectedClipId = "rally", panel = EditorPanel.LOOK),
            playheadUs = 3_000_000L,
        )
        compose.onNodeWithText("70%").assertExists()
        compose.onRoot().captureRoboImage("src/test/screenshots/video_editor_look.png")

        compose.onNodeWithText("Adjust").performClick()
        compose.onNodeWithText("Warmth").performClick()
        compose.onNodeWithText("+35").assertExists()
        compose.onRoot().captureRoboImage("src/test/screenshots/video_editor_look_adjust.png")
    }

    @Test
    fun framingPanel() {
        val presets = mutableListOf<FramingPreset>()
        val gestures = mutableListOf<FramingGesture>()
        // The photo slowly closes in on its right side over its 3 s.
        val closingIn = project.copy(
            clips = project.clips.map {
                if (it.id != "photo") return@map it
                it.copy(keyframes = ClipKeyframes(framing = listOf(Key(0, Framing()), Key(3_000_000, Framing(1.6f, 0.62f, 0.45f)))))
            },
        )
        show(
            VideoEditorUiState(loading = false, project = closingIn, selectedClipId = "photo", panel = EditorPanel.FRAMING),
            VideoEditorActions(onFrame = { gestures += it }, framingPanel = FramingPanelActions(onPreset = { presets += it })),
            playheadUs = 17_500_000L,
        )
        // Halfway between its keyframes, a third larger, and a keyframe can be added there.
        compose.onNodeWithText("1.3×").assertExists()
        compose.onNodeWithContentDescription("Add keyframe").assertExists()
        compose.onRoot().captureRoboImage("src/test/screenshots/video_editor_framing.png")

        compose.onNodeWithText("Pan left").performScrollTo().performClick()
        assertEquals(listOf(FramingPreset.PAN_LEFT), presets)
        // A finger on the preview moves the picture.
        compose.onNodeWithText("PREVIEW").performTouchInput { swipeRight() }
        assertTrue(gestures.isNotEmpty())
        assertTrue(gestures.all { it.dx > 0f && it.zoom == 1f })
    }

    @Test
    fun transitionPanel() {
        val picked = mutableListOf<TransitionType?>()
        val cuts = mutableListOf<String>()
        val selected = mutableListOf<String?>()
        // Into the replay with a whip; a plain cut into the celebration; then a fade to the photo.
        val withTransitions = project.copy(
            clips = project.clips.map {
                when (it.id) {
                    "rally" -> it.copy(transition = Transition(TransitionType.WHIP))
                    "win" -> it.copy(transition = Transition(TransitionType.FADE, 1_200_000))
                    else -> it
                }
            },
        )
        show(
            VideoEditorUiState(loading = false, project = withTransitions, selectedClipId = "win", panel = EditorPanel.TRANSITION),
            VideoEditorActions(
                onCut = { cuts += it },
                onSelectClip = { selected += it },
                transitionPanel = TransitionPanelActions(onPick = { picked += it }),
            ),
            playheadUs = 14_000_000L,
        )
        compose.onNodeWithText("1.2 s").assertExists()
        compose.onRoot().captureRoboImage("src/test/screenshots/video_editor_transition.png")

        compose.onNodeWithText("Spin").performClick()
        assertEquals(listOf<TransitionType?>(TransitionType.SPIN), picked)
        // The plain cut 2 s before the playhead, at 48 dp a second, then the celebration beside it.
        tapClipStrip((-96).dp)
        assertEquals(listOf("replay"), cuts)
        tapClipStrip((-40).dp)
        assertEquals(listOf<String?>("win"), selected)
    }

    @Test
    fun noTransitionAfterTheLastClip() {
        show(VideoEditorUiState(loading = false, project = project, selectedClipId = "photo"), playheadUs = 17_000_000L)
        compose.onNodeWithText("Transition").assertIsNotEnabled()
    }

    @Test
    fun canvasPanel() {
        val feed = project.copy(canvas = CanvasSpec(aspect = AspectRatio.RATIO_4_5, fit = FitMode.FIT, background = Rgba.WHITE))
        show(VideoEditorUiState(loading = false, project = feed, panel = EditorPanel.CANVAS))
        compose.onRoot().captureRoboImage("src/test/screenshots/video_editor_canvas.png")
    }

    @Test
    fun musicPanel() {
        var opened = 0
        // A 5.5 s loop under 19 s of video: it plays three and a half times.
        val withMusic = project.copy(
            music = MusicTrack(
                uri = "content://media/vamos",
                title = "Vamos (stadium mix)",
                sourceDurationUs = 5_500_000,
                volume = 0.7f,
                fadeInUs = 1_500_000,
                fadeOutUs = 2_000_000,
            ),
            clipAudioLevel = 0.4f,
        )
        show(
            VideoEditorUiState(loading = false, project = withMusic, panel = EditorPanel.MUSIC),
            VideoEditorActions(musicLane = MusicLaneActions(onOpen = { opened++ })),
            playheadUs = 4_000_000L,
        )
        compose.onRoot().captureRoboImage("src/test/screenshots/video_editor_music.png")
        tapMusicLane()
        assertEquals(1, opened)
    }

    @Test
    fun missingClip() {
        val relinked = mutableListOf<Clip>()
        var relinkTool = 0
        // The celebration's video was deleted; the playhead is in it, and it's selected.
        show(
            VideoEditorUiState(
                loading = false,
                project = project,
                selectedClipId = "win",
                missingMedia = setOf(celebration.uri),
            ),
            VideoEditorActions(onRelink = { relinked += it }, tools = EditorTools(onRelink = { relinkTool++ })),
            playheadUs = 13_000_000L,
        )
        compose.onNodeWithText("This clip's video is missing", substring = true).assertExists()
        compose.onRoot().captureRoboImage("src/test/screenshots/video_editor_missing.png")

        // The button over the preview, then the tool.
        val relink = compose.onAllNodesWithText("Relink")
        relink.assertCountEquals(2)
        relink[0].performClick()
        relink[1].performClick()
        assertEquals(listOf(celebration), relinked)
        assertEquals(1, relinkTool)
        compose.onNodeWithText("Freeze").assertIsNotEnabled()
    }

    @Test
    fun missingClipElsewhere() {
        // Away from the missing clip, the preview plays on; the clip stays marked on the timeline.
        show(
            VideoEditorUiState(loading = false, project = project, missingMedia = setOf(celebration.uri)),
            playheadUs = 2_000_000L,
        )
        compose.onNodeWithText("This clip's video is missing", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Relink").assertDoesNotExist()
    }

    @Test
    fun previewProblems() {
        var retried = 0
        var problem by mutableStateOf(PreviewProblem.FORMAT)
        compose.setContent {
            EditingAppTheme {
                VideoEditorContent(
                    state = VideoEditorUiState(loading = false, project = project),
                    previewState = PreviewState(problem = problem),
                    playheadUs = { 7_500_000L },
                    snackbarHostState = SnackbarHostState(),
                    actions = VideoEditorActions(onRetryPreview = { retried++ }),
                    preview = { modifier -> Box(modifier.background(Color.Black)) },
                )
            }
        }
        compose.onNodeWithText("This phone can't play one of these clips", substring = true).assertExists()
        compose.onRoot().captureRoboImage("src/test/screenshots/video_editor_preview_format.png")
        compose.onNodeWithText("Try again").performClick()
        assertEquals(1, retried)

        problem = PreviewProblem.FILE
        compose.onNodeWithText("A file this video uses can't be read", substring = true).assertExists()
        problem = PreviewProblem.OTHER
        compose.onNodeWithText("The preview stopped unexpectedly.").assertExists()
        compose.onNodeWithText("Try again").performClick()
        assertEquals(2, retried)
    }

    @Test
    fun missingSong() {
        var chosen = 0
        val song = MusicTrack(uri = "content://media/vamos", title = "Vamos", sourceDurationUs = 5_500_000)
        show(
            VideoEditorUiState(
                loading = false,
                project = project.copy(music = song),
                panel = EditorPanel.MUSIC,
                missingMedia = setOf(song.uri),
            ),
            VideoEditorActions(musicPanel = MusicPanelActions(onReplace = { chosen++ })),
        )
        compose.onNodeWithText("This song's file is missing", substring = true).assertExists()
        compose.onNodeWithText("Choose song").performClick()
        assertEquals(1, chosen)
    }

    /** Taps the clip strip [dx] from the playhead, on its middle, where the cuts have their buttons. */
    private fun tapClipStrip(dx: Dp) {
        compose.onNodeWithContentDescription("Timeline", substring = true).performTouchInput {
            click(Offset(centerX + dx.toPx(), 60.dp.toPx()))
        }
    }

    /** Taps the music lane, under the clips: there are no overlay lanes in these projects. */
    private fun tapMusicLane() {
        compose.onNodeWithContentDescription("Timeline", substring = true).performTouchInput {
            click(Offset(centerX, 104.dp.toPx()))
        }
    }

    /** Taps the voice-over lane at the playhead, under the music lane. */
    private fun tapVoiceLane() {
        compose.onNodeWithContentDescription("Timeline", substring = true).performTouchInput {
            click(Offset(centerX, 124.dp.toPx()))
        }
    }

    /** A song that goes down under two voice-overs: one over the rally, one over the celebration. */
    private val withVoices = project.copy(
        music = MusicTrack(uri = "content://media/vamos", title = "Vamos (stadium mix)", sourceDurationUs = 60_000_000, volume = 0.8f),
        voiceOvers = listOf(
            VoiceOver("v1", "file:///projects/p/voice/v1.m4a", startUs = 1_000_000, durationUs = 4_000_000),
            VoiceOver("v2", "file:///projects/p/voice/v2.m4a", startUs = 13_000_000, durationUs = 2_500_000, volume = 0.8f),
        ),
    )

    @Test
    fun recordingVoiceOver() {
        var stopped = 0
        show(
            VideoEditorUiState(
                loading = false,
                project = withVoices,
                canUndo = true,
                panel = EditorPanel.VOICE,
                recording = VoiceRecording(startUs = 7_000_000),
            ),
            VideoEditorActions(voicePanel = VoicePanelActions(onStop = { stopped++ })),
            playheadUs = 9_500_000L,
            voiceLevel = 0.2f,
        )
        compose.onNodeWithText("Recording 0:02.5").assertExists()
        // Nothing else changes while recording.
        compose.onNodeWithContentDescription("Undo").assertIsNotEnabled()
        compose.onRoot().captureRoboImage("src/test/screenshots/video_editor_voice_recording.png")
        compose.onNodeWithContentDescription("Stop").performClick()
        assertEquals(1, stopped)
    }

    @Test
    fun voiceOverPanel() {
        var recorded = 0
        val ducks = mutableListOf<Boolean>()
        show(
            VideoEditorUiState(loading = false, project = withVoices, panel = EditorPanel.VOICE),
            VideoEditorActions(voicePanel = VoicePanelActions(onRecord = { recorded++ }, onDuck = { ducks += it })),
        )
        compose.onNodeWithText("Lower music while you talk").performClick()
        compose.onNodeWithContentDescription("Record").performClick()
        assertEquals(listOf(false), ducks)
        assertEquals(1, recorded)
    }

    @Test
    fun voiceOverSelected() {
        var deleted = 0
        val selected = mutableListOf<String>()
        show(
            VideoEditorUiState(loading = false, project = withVoices, selectedVoiceId = "v1"),
            VideoEditorActions(
                voicePanel = VoicePanelActions(onDelete = { deleted++ }),
                voiceLane = VoiceLaneActions(onSelect = { selected += it }),
            ),
            playheadUs = 3_000_000L,
        )
        compose.onNodeWithText("Voice 1").assertExists()
        compose.onRoot().captureRoboImage("src/test/screenshots/video_editor_voice.png")
        compose.onNodeWithContentDescription("Delete voice-over").performClick()
        assertEquals(1, deleted)
        tapVoiceLane()
        assertEquals(listOf("v1"), selected)
    }

    /** A video of the crowd over the rally from 6 s to 12 s, top right, in a rounded frame with a white border. */
    private val crowd = MediaOverlay(
        id = "crowd",
        startUs = 6_000_000,
        endUs = 12_000_000,
        transform = Transform(centerX = 0.7f, centerY = 0.3f),
        uri = "content://media/crowd",
        kind = MediaKind.VIDEO,
        media = MediaInfo(1920, 1080, frameRate = 30f, hasAudio = true),
        sourceDurationUs = 6_000_000,
        shape = ImageShape.ROUNDED,
        border = 0.03f,
    )

    @Test
    fun layerSelected() {
        val updated = mutableListOf<OverlayItem>()
        show(
            VideoEditorUiState(loading = false, project = withOverlays.copy(overlays = withOverlays.overlays + crowd), selectedOverlayId = "crowd"),
            VideoEditorActions(overlayPanel = OverlayPanelActions(onUpdate = { updated += it })),
            renderer,
        )
        // Its sound comes first, open: it's a video with sound.
        compose.onNode(hasText("Volume") and isSelected()).assertExists()
        compose.onRoot().captureRoboImage("src/test/screenshots/video_editor_layer.png")
        compose.onNodeWithText("Shape").performClick()
        compose.onNodeWithText("Circle").performClick()
        assertEquals(ImageShape.CIRCLE, (updated.single() as MediaOverlay).shape)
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
