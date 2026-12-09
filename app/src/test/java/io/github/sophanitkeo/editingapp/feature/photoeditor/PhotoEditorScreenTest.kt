package io.github.sophanitkeo.editingapp.feature.photoeditor

import android.content.Context
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.model.CropAspect
import io.github.sophanitkeo.editingapp.core.model.FocusMode
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.photo.PhotoEdits
import io.github.sophanitkeo.editingapp.core.photo.PhotoTemplate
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

/** What the photo editor's screen sends back. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class PhotoEditorScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val renderer = OverlayRenderer(OverlayFonts(context), OverlayStrings.from(context.resources), Locale.US)
    private val photo = PhotoProject(
        id = "p1",
        name = "Finish line",
        createdAtEpochMs = 1_000,
        updatedAtEpochMs = 1_000,
        sport = Sport.TENNIS,
        sourceUri = "content://media/photo",
        sourceWidth = 4000,
        sourceHeight = 3000,
    )
    private val calls = mutableListOf<String>()

    private fun show(
        state: PhotoEditorUiState,
        preview: PhotoPreviewState = PhotoPreviewState.Ready(SamplePhoto.runner(400, 300)),
        actions: PhotoEditorActions = PhotoEditorActions(),
    ) {
        compose.setContent {
            EditingAppTheme { PhotoEditorContent(state, preview, SnackbarHostState(), actions, renderer) }
        }
    }

    private fun ready(project: PhotoProject = photo, panel: PhotoPanel? = null) =
        PhotoEditorUiState(loading = false, project = project, panel = panel)

    @Test
    fun `the tool bar opens panels and adds overlays`() {
        show(
            ready(),
            actions = PhotoEditorActions(
                tools = PhotoTools(
                    onCrop = { calls += "crop" },
                    onLook = { calls += "look" },
                    onFocus = { calls += "focus" },
                    onTemplates = { calls += "templates" },
                    onText = { calls += "text" },
                    onScore = { calls += "score" },
                    onStats = { calls += "stats" },
                    onStickers = { calls += "stickers" },
                    onPhotos = { calls += "photos" },
                ),
            ),
        )

        for (tool in listOf("Templates", "Crop", "Look", "Focus", "Text", "Score", "Stats", "Stickers", "Photos")) {
            compose.onNodeWithText(tool).performScrollTo().performClick()
        }

        assertEquals(listOf("templates", "crop", "look", "focus", "text", "score", "stats", "stickers", "photos"), calls)
    }

    @Test
    fun `the crop panel turns, mirrors and shapes the crop`() {
        val aspects = mutableListOf<CropAspect>()
        val actions = PhotoEditorActions(
            cropPanel = CropPanelActions(
                onAspect = { aspects += it },
                onRotate = { calls += "rotate" },
                onFlip = { calls += "flip" },
                onReset = { calls += "reset" },
                onDone = { calls += "done" },
            ),
        )
        show(ready(panel = PhotoPanel.CROP), actions = actions)

        // Nothing to reset on a photo as it was taken.
        compose.onNodeWithText("Reset").assertIsNotEnabled()
        compose.onNodeWithText("Rotate").performClick()
        compose.onNodeWithText("Flip").performClick()
        compose.onNodeWithText("4:5").performScrollTo().performClick()
        compose.onNodeWithText("Original").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Done").performClick()

        assertEquals(listOf(CropAspect.RATIO_4_5, CropAspect.ORIGINAL), aspects)
        assertEquals(listOf("rotate", "flip", "done"), calls)
    }

    @Test
    fun `reset is there once the photo has been turned`() {
        show(ready(PhotoEdits.rotateClockwise(photo), panel = PhotoPanel.CROP))

        compose.onNodeWithText("Reset").assertIsEnabled()
    }

    @Test
    fun `dragging a corner of the crop box resizes it`() {
        val crops = mutableListOf<NormalizedRect>()
        var ended = 0
        show(
            ready(panel = PhotoPanel.CROP),
            actions = PhotoEditorActions(onCrop = { crops += it }, onCropEnd = { ended++ }),
        )

        compose.onNodeWithContentDescription("Crop box", substring = true).performTouchInput {
            down(Offset(2f, 2f))
            moveTo(Offset(width * 0.25f, height * 0.25f))
            up()
        }

        val last = crops.last()
        assertTrue("$last", last.left > 0.2f && last.top > 0.2f)
        assertEquals(1f, last.right, 1e-6f)
        assertEquals(1f, last.bottom, 1e-6f)
        assertEquals(1, ended)
    }

    @Test
    fun `templates for tennis come first, and a tap tries one`() {
        val tried = mutableListOf<PhotoTemplate>()
        show(
            ready(panel = PhotoPanel.TEMPLATES),
            actions = PhotoEditorActions(templatesPanel = TemplatesPanelActions(onTemplate = { tried += it })),
        )

        compose.onNodeWithText("Match result").performClick()
        compose.onNodeWithText("Athlete spotlight").performScrollTo().performClick()

        assertEquals(listOf(PhotoTemplate.MATCH_RESULT, PhotoTemplate.ATHLETE_SPOTLIGHT), tried)
    }

    @Test
    fun `once the athlete is found, the focus panel picks an effect`() {
        val modes = mutableListOf<FocusMode>()
        show(
            ready(panel = PhotoPanel.FOCUS).copy(subject = SubjectStatus.FOUND),
            actions = PhotoEditorActions(
                focusPanel = FocusPanelActions(onMode = { modes += it }, onDone = { calls += "done" }),
            ),
        )

        compose.onNodeWithText("Blur background").performClick()
        compose.onNodeWithText("Spotlight").performClick()
        compose.onNodeWithText("Off").performClick()
        compose.onNodeWithText("Strength").assertExists()
        compose.onNodeWithContentDescription("Done").performClick()

        assertEquals(listOf(FocusMode.BLUR_BACKGROUND, FocusMode.SPOTLIGHT, FocusMode.NONE), modes)
        assertEquals(listOf("done"), calls)
    }

    @Test
    fun `focus effects wait for the athlete, and a failure can be tried again`() {
        show(
            ready(panel = PhotoPanel.FOCUS).copy(subject = SubjectStatus.FAILED),
            actions = PhotoEditorActions(focusPanel = FocusPanelActions(onTryAgain = { calls += "again" })),
        )

        compose.onNodeWithText("Blur background").assertIsNotEnabled()
        compose.onNodeWithText("Spotlight").assertIsNotEnabled()
        compose.onNodeWithText("Off").assertIsEnabled()
        compose.onNodeWithText("Strength").assertDoesNotExist()
        compose.onNodeWithText("Couldn't find the athlete in this photo.").assertExists()
        compose.onNodeWithText("Try again").performClick()

        assertEquals(listOf("again"), calls)
    }

    @Test
    fun `a photo with no athlete says there's nothing to focus on`() {
        show(ready(panel = PhotoPanel.FOCUS).copy(subject = SubjectStatus.NO_SUBJECT))

        compose.onNodeWithText("No athlete stands out", substring = true).assertExists()
        compose.onNodeWithText("Try again").assertDoesNotExist()
    }

    @Test
    fun `Export in the top bar opens the export sheet`() {
        show(ready(), actions = PhotoEditorActions(onExport = { calls += "export" }))

        compose.onNodeWithText("Export").performClick()

        assertEquals(listOf("export"), calls)
    }

    @Test
    fun `a missing photo says so, with a way to pick it again`() {
        show(
            ready(),
            preview = PhotoPreviewState.Failed(missing = true),
            actions = PhotoEditorActions(onRelink = { calls += "relink" }),
        )

        compose.onNodeWithText("This photo is missing", substring = true).assertExists()
        compose.onNodeWithText("Export").assertIsNotEnabled()
        // Until it's back, there's nothing to edit.
        compose.onNodeWithText("Crop").assertDoesNotExist()
        compose.onNodeWithText("Relink").performClick()
        assertEquals(listOf("relink"), calls)
    }

    @Test
    fun `a photo this phone can't read says so, with a way to choose another copy`() {
        show(
            ready(),
            preview = PhotoPreviewState.Failed(missing = false),
            actions = PhotoEditorActions(onRelink = { calls += "relink" }),
        )

        compose.onNodeWithText("This phone can't open this photo's file", substring = true).assertExists()
        compose.onNodeWithText("Export").assertIsNotEnabled()
        compose.onNodeWithText("Choose photo").performClick()
        assertEquals(listOf("relink"), calls)
    }

    @Test
    fun `while the picked photo is read, it says so`() {
        show(ready().copy(relinking = true), preview = PhotoPreviewState.Failed(missing = true))

        compose.onNodeWithText("Reading the file…").assertExists()
        compose.onNodeWithText("Relink").assertDoesNotExist()
    }

    @Test
    fun `a project that's gone says so, with a way back`() {
        show(
            PhotoEditorUiState(loading = false, missing = true),
            preview = PhotoPreviewState.Failed(missing = true),
            actions = PhotoEditorActions(onBack = { calls += "back" }),
        )

        compose.onNodeWithText("This project no longer exists.").assertExists()
        compose.onNodeWithText("Back").performClick()
        assertEquals(listOf("back"), calls)
    }
}
