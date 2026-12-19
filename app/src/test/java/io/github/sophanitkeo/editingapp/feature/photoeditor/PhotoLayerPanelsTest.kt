package io.github.sophanitkeo.editingapp.feature.photoeditor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.model.CropAspect
import io.github.sophanitkeo.editingapp.core.model.ImageOverlay
import io.github.sophanitkeo.editingapp.core.model.ImageShape
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.photo.ImageLayers
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.OverlayPalette
import io.github.sophanitkeo.editingapp.ui.theme.EditingAppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** A photo layer's panels: its photo, frame, border and opacity, and its crop. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class PhotoLayerPanelsTest {
    @get:Rule
    val compose = createComposeRule()

    private val layer = ImageLayers.create("l", "content://media/medal", 3000, 2000)
    private val cutOut = ImageLayers.setCutOut(layer, NormalizedRect(0.3f, 0.2f, 0.7f, 0.9f))

    private val updated = mutableListOf<ImageOverlay>()
    private val changed = mutableListOf<ImageOverlay>()
    private val calls = mutableListOf<String>()

    private val actions = ImageLayerPanelActions(
        onUpdate = { updated += it },
        onChange = { changed += it },
        onChangeFinished = { calls += "finished" },
        onCutOut = { calls += "cut out $it" },
        onCrop = { calls += "crop" },
        onReplace = { calls += "replace" },
    )

    private fun show(layer: ImageOverlay = this.layer, cutOut: SubjectStatus? = null, unreadable: Boolean = false) {
        compose.setContent { EditingAppTheme { ImageLayerPanel(layer, cutOut, unreadable, actions) } }
    }

    /** Opens the panel's tab [title], whose name may also label something on it. */
    private fun tab(title: String) {
        compose.onAllNodesWithText(title).onFirst().performClick()
    }

    @Test
    fun `the photo tab crops, replaces, and cuts the person out or shows the whole photo`() {
        show()

        compose.onNodeWithText("Crop").performClick()
        compose.onNodeWithText("Replace").performClick()
        compose.onNodeWithText("Cut out person").performScrollTo().performClick()
        compose.onNodeWithText("Whole photo").performScrollTo().performClick()

        assertEquals(listOf("crop", "replace", "cut out true", "cut out false"), calls)
    }

    @Test
    fun `how looking for the person goes is told, with a way to try again`() {
        var status by mutableStateOf<SubjectStatus?>(SubjectStatus.LOOKING)
        compose.setContent { EditingAppTheme { ImageLayerPanel(layer, status, unreadable = false, actions = actions) } }

        compose.onNodeWithText("Finding the person…").assertExists()
        status = SubjectStatus.PREPARING
        compose.onNodeWithText("getting the cut-out tool ready", substring = true).assertExists()
        status = SubjectStatus.FAILED
        compose.onNodeWithText("Couldn't find the person in this photo.").assertExists()
        compose.onNodeWithText("Try again").performClick()
        assertEquals(listOf("cut out true"), calls)
        status = SubjectStatus.NO_SUBJECT
        compose.onNodeWithText("No person stands out", substring = true).assertExists()
        compose.onNodeWithText("Try again").assertDoesNotExist()
    }

    @Test
    fun `a photo that can't be read can only be replaced`() {
        show(unreadable = true)

        compose.onNodeWithText("can't be read", substring = true).assertExists()
        compose.onNodeWithText("Crop").assertIsNotEnabled()
        compose.onNodeWithText("Cut out person").assertIsNotEnabled()
        compose.onNodeWithText("Replace").assertIsEnabled().performClick()
        assertEquals(listOf("replace"), calls)
    }

    @Test
    fun `the shape tab frames the photo and gives it a shadow`() {
        show()
        tab("Shape")

        compose.onNodeWithText("Circle").performClick()
        compose.onNodeWithText("Shadow").performScrollTo().performClick()

        assertEquals(listOf(ImageLayers.setShape(layer, ImageShape.CIRCLE), layer.copy(shadow = true)), updated)
    }

    @Test
    fun `a cut-out takes the person's shape, and its border is an outline`() {
        show(cutOut)
        tab("Shape")

        compose.onNodeWithText("Circle").assertIsNotEnabled()
        compose.onNodeWithText("A cut-out takes the person's shape.").assertExists()
        // A shadow suits a cut-out too.
        compose.onNodeWithText("Shadow").assertIsEnabled()

        tab("Border")
        compose.onNodeWithText("Outline").assertExists()
    }

    @Test
    fun `picking a border color gives a photo without a border one`() {
        show()
        tab("Border")

        compose.onNodeWithContentDescription("Red").performScrollTo().performClick()

        assertEquals(listOf(ImageLayers.setBorderColor(layer, OverlayPalette.RED)), updated)
        assertEquals(ImageLayers.DEFAULT_BORDER, updated.single().border)
    }

    @Test
    fun `opacity slides, but never quite to nothing`() {
        show()
        tab("Opacity")

        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
            .performSemanticsAction(SemanticsActions.SetProgress) { setProgress -> check(setProgress(0f)) }

        assertEquals(0.1f, changed.last().opacity, 0.001f)
        assertEquals(layer, changed.last().copy(opacity = 1f))
        assertEquals("finished", calls.last())
    }

    @Test
    fun `the crop panel shapes the crop, square only for a circle`() {
        val aspects = mutableListOf<CropAspect>()
        var resets = 0
        var shown by mutableStateOf(layer)
        compose.setContent {
            EditingAppTheme {
                LayerCropPanel(shown, LayerCropPanelActions(onAspect = { aspects += it }, onReset = { resets++ }))
            }
        }

        // The whole photo: nothing to reset.
        compose.onNodeWithText("Reset").assertIsNotEnabled()
        compose.onNodeWithText("4:5").performScrollTo().performClick()
        assertEquals(listOf(CropAspect.RATIO_4_5), aspects)

        shown = ImageLayers.setCropAspect(layer, CropAspect.RATIO_4_5)
        compose.onNodeWithText("Reset").assertIsEnabled().performClick()
        assertEquals(1, resets)

        shown = ImageLayers.setShape(layer, ImageShape.CIRCLE)
        compose.onNodeWithText("A circle is cropped square.").assertExists()
        compose.onNodeWithText("4:5").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("1:1").performScrollTo().assertIsEnabled()
    }
}
