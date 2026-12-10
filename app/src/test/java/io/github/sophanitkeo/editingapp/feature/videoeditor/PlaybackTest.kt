package io.github.sophanitkeo.editingapp.feature.videoeditor

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.FontId
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.TextStyle
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.OverlayLayer
import io.github.sophanitkeo.editingapp.media.PreviewState
import io.github.sophanitkeo.editingapp.render.OverlayFonts
import io.github.sophanitkeo.editingapp.render.OverlayRenderer
import io.github.sophanitkeo.editingapp.render.OverlayStrings
import io.github.sophanitkeo.editingapp.ui.theme.EditingAppTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

/**
 * What follows the playhead while the video plays. Playback draws again only what changes, so these check that what
 * does change still shows.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class PlaybackTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val renderer = OverlayRenderer(OverlayFonts(context), OverlayStrings.from(context.resources), Locale.US)

    // A 3-second clip with text over its middle second.
    private val project = VideoProject(
        id = "p",
        name = "Playback",
        createdAtEpochMs = 0,
        updatedAtEpochMs = 0,
        clips = listOf(Clip.video("clip", "content://media/clip", 3_000_000, MediaInfo(1920, 1080))),
        overlays = listOf(
            TextOverlay(id = "go", startUs = 1_000_000, endUs = 2_000_000, text = "GO", style = TextStyle(font = FontId.ANTON)),
        ),
    )

    @Test
    fun overlaysFollowThePlayhead() {
        var playheadUs by mutableLongStateOf(500_000L)
        compose.setContent {
            Box(Modifier.size(160.dp).testTag(LAYER)) {
                OverlayLayer(
                    project = project,
                    playheadUs = { playheadUs },
                    selectedOverlayId = null,
                    renderer = renderer,
                    enabled = true,
                    onSelect = {},
                    onTransform = { _, _ -> },
                    onTransformEnd = {},
                )
            }
        }
        val before = captureLayer()
        playheadUs = 1_500_000L
        val showing = captureLayer()
        // The same text a moment later: the frame is drawn the same.
        playheadUs = 1_900_000L
        val stillShowing = captureLayer()
        playheadUs = 2_500_000L
        val after = captureLayer()

        assertFalse("the text shows once the playhead reaches it", showing.sameAs(before))
        assertTrue(stillShowing.sameAs(showing))
        assertTrue("the text goes once the playhead passes it", after.sameAs(before))
    }

    @Test
    fun overlaysFollowEdits() {
        var shown by mutableStateOf(project)
        compose.setContent {
            Box(Modifier.size(160.dp).testTag(LAYER)) {
                OverlayLayer(
                    project = shown,
                    // Paused over the text.
                    playheadUs = { 1_500_000L },
                    selectedOverlayId = null,
                    renderer = renderer,
                    enabled = true,
                    onSelect = {},
                    onTransform = { _, _ -> },
                    onTransformEnd = {},
                )
            }
        }
        val before = captureLayer()
        shown = project.copy(overlays = project.overlays.map { (it as TextOverlay).copy(text = "STOP") })
        val edited = captureLayer()
        shown = project
        val undone = captureLayer()

        assertFalse("an edit shows while the playhead stays", edited.sameAs(before))
        assertTrue("undone, the text shows as it was", undone.sameAs(before))
    }

    @Test
    fun timeFollowsThePlayhead() {
        var playheadUs by mutableLongStateOf(0L)
        compose.setContent {
            EditingAppTheme {
                VideoEditorContent(
                    state = VideoEditorUiState(loading = false, project = project),
                    previewState = PreviewState(isReady = true),
                    playheadUs = { playheadUs },
                    snackbarHostState = SnackbarHostState(),
                    actions = VideoEditorActions(),
                    preview = { modifier -> Box(modifier) },
                )
            }
        }
        compose.onNodeWithText("0:00.0 / 0:03.0").assertExists()
        // Within the same tenth, the time stays as it is; the next tenth shows.
        playheadUs = 1_230_000L
        compose.onNodeWithText("0:01.2 / 0:03.0").assertExists()
        playheadUs = 1_290_000L
        compose.onNodeWithText("0:01.2 / 0:03.0").assertExists()
        playheadUs = 2_500_000L
        compose.onNodeWithText("0:02.5 / 0:03.0").assertExists()
    }

    private fun captureLayer(): Bitmap = compose.onNodeWithTag(LAYER).captureToImage().asAndroidBitmap()

    private companion object {
        const val LAYER = "overlays"
    }
}
