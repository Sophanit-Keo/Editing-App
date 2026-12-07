package io.github.sophanitkeo.editingapp.feature.videoeditor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.media.PreviewState
import io.github.sophanitkeo.editingapp.ui.theme.EditingAppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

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

    private fun show(state: VideoEditorUiState, actions: VideoEditorActions = VideoEditorActions()) {
        compose.setContent {
            EditingAppTheme {
                VideoEditorContent(
                    state = state,
                    previewState = PreviewState(isReady = true),
                    playheadUs = { 7_500_000L },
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
    fun missingProject() {
        var back = false
        show(VideoEditorUiState(loading = false, missing = true), VideoEditorActions(onBack = { back = true }))
        compose.onNodeWithText("This project no longer exists.").assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals(true, back)
    }
}
