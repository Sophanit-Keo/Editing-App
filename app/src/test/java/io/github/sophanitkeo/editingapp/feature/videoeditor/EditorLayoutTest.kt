package io.github.sophanitkeo.editingapp.feature.videoeditor

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.model.Animation
import io.github.sophanitkeo.editingapp.core.model.AnimationKind
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.Motion
import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.model.ScoreboardOverlay
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.OverlayPanelActions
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
import java.util.Locale

/** How the editor's screen behaves as things are picked and changed on it: what stays put, and what's within reach. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h914dp-mdpi")
class EditorLayoutTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val renderer = OverlayRenderer(OverlayFonts(context), OverlayStrings.from(context.resources), Locale.US)

    private val text = TextOverlay(
        id = "t",
        startUs = 0,
        endUs = 6_000_000,
        text = "MATCH POINT",
        motion = Motion(enter = Animation(AnimationKind.POP)),
    )
    private val project = VideoProject(
        id = "p",
        name = "Club final",
        createdAtEpochMs = 0,
        updatedAtEpochMs = 0,
        clips = listOf(Clip.video("a", "content://media/a", 6_000_000, MediaInfo(1920, 1080))),
        overlays = listOf(text, ScoreboardOverlay("sb", 0, 6_000_000)),
    )
    private var state by mutableStateOf(VideoEditorUiState(loading = false, project = project))
    private val updates = mutableListOf<OverlayItem>()
    private val selections = mutableListOf<String?>()
    private var copies = 0

    private fun show() {
        compose.setContent {
            EditingAppTheme {
                VideoEditorContent(
                    state = state,
                    previewState = PreviewState(isReady = true),
                    playheadUs = { 3_000_000L },
                    snackbarHostState = SnackbarHostState(),
                    actions = VideoEditorActions(
                        onSelectOverlay = {
                            selections += it
                            state = state.copy(selectedOverlayId = it)
                        },
                        overlayPanel = OverlayPanelActions(onUpdate = { updates += it }, onDuplicate = { copies++ }),
                    ),
                    preview = { modifier -> Box(modifier.testTag("preview")) },
                    overlayRenderer = renderer,
                )
            }
        }
    }

    private fun preview(): DpRect = compose.onNodeWithTag("preview").getUnclippedBoundsInRoot()

    private fun tapPreview(x: Float, y: Float) =
        compose.onNodeWithTag("preview").performTouchInput { click(Offset(width * x, height * y)) }

    @Test
    fun `the preview stays as it is while things are selected, and while the editor is busy`() {
        show()
        val before = preview()
        assertTrue("$before", before.width > 200.dp)
        state = state.copy(selectedOverlayId = "t")
        assertEquals(before, preview())
        state = state.copy(selectedOverlayId = null, selectedClipId = "a")
        assertEquals(before, preview())
        state = state.copy(selectedClipId = null, work = EditorWork.ADDING_MEDIA)
        compose.onNodeWithText("Adding clips…").assertIsDisplayed()
        assertEquals(before, preview())
    }

    @Test
    fun `a panel keeps the room its tallest tab took until it closes`() {
        state = state.copy(selectedOverlayId = "t")
        show()
        val before = preview()
        compose.onNodeWithText("Animate").performScrollTo().performClick()
        val animating = preview()
        assertTrue("the Animate tab is taller", animating.bottom < before.bottom)
        compose.onNodeWithText("Font").performScrollTo().performClick()
        assertEquals(animating, preview())
        state = state.copy(selectedOverlayId = null)
        assertEquals(before, preview())
    }

    @Test
    fun `every tool is there with nothing selected, most without scrolling`() {
        show()
        for (tool in listOf("Add", "Text", "Music", "Voice", "Layer", "Stickers", "Split", "Replay", "Freeze", "Score", "Stats", "Clock")) {
            compose.onNodeWithText(tool).assertIsDisplayed()
        }
        for (tool in listOf("Look", "Canvas", "Watch")) compose.onNodeWithText(tool).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `every tool for a clip is there without scrolling`() {
        state = state.copy(selectedClipId = "a")
        show()
        val tools = listOf("Close", "Split", "Speed", "Zoom", "Volume", "Look", "Transition", "Replay", "Freeze", "Duplicate", "Delete")
        for (tool in tools) compose.onNodeWithText(tool).assertIsDisplayed()
    }

    /** On Robolectric's default screen: on a larger one, a dialog with a focused text field never lets a test go idle. */
    @Test
    @Config(qualifiers = "w320dp-h470dp-mdpi")
    fun `a text is selected with a tap, and tapped again its words can be typed`() {
        show()
        // Both the text and the playhead are in the middle; the scoreboard is elsewhere.
        tapPreview(0.5f, 0.5f)
        assertEquals(listOf<String?>("t"), selections)
        compose.onNodeWithText("Edit text").assertDoesNotExist()

        tapPreview(0.5f, 0.5f)
        compose.onNodeWithText("Edit text").assertExists()
        compose.onNode(hasSetTextAction()).performTextReplacement("GAME, SET, MATCH")
        compose.onNodeWithText("Save").performClick()
        assertEquals("GAME, SET, MATCH", (updates.single() as TextOverlay).text)
        compose.onNodeWithText("Edit text").assertDoesNotExist()
        assertEquals("it stays selected", listOf<String?>("t"), selections)
    }

    @Test
    fun `overlays can be copied from their panel, but not a scoreboard`() {
        state = state.copy(selectedOverlayId = "t")
        show()
        compose.onNodeWithContentDescription("Duplicate").performClick()
        assertEquals(1, copies)
        state = state.copy(selectedOverlayId = "sb")
        compose.onNodeWithContentDescription("Delete overlay").assertExists()
        compose.onNodeWithContentDescription("Duplicate").assertDoesNotExist()
    }

    @Test
    fun `tools share the room, or show that there are more`() {
        // Six of them fit: a sixth each. Few of them don't spread out more than they need.
        assertEquals(60.dp, toolWidth(360.dp, columns = 6, narrowest = 56.dp, widest = 80.dp))
        assertEquals(80.dp, toolWidth(360.dp, columns = 3, narrowest = 56.dp, widest = 80.dp))
        // Eight don't: five and a half take up the room, no narrower than they need to be.
        val width = toolWidth(360.dp, columns = 8, narrowest = 56.dp, widest = 80.dp)
        assertEquals(360 / 5.5f, width.value, 0.01f)
        // On a very narrow screen, one and a half.
        assertEquals(60.dp, toolWidth(90.dp, columns = 8, narrowest = 80.dp, widest = 90.dp))
    }
}
