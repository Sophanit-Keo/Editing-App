package io.github.sophanitkeo.editingapp.feature.photoeditor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.SportIcon
import io.github.sophanitkeo.editingapp.core.photo.ImageLayers
import io.github.sophanitkeo.editingapp.core.photo.PhotoLayers
import io.github.sophanitkeo.editingapp.core.photo.PhotoOverlays
import io.github.sophanitkeo.editingapp.ui.theme.EditingAppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The Layers panel: everything on the photo, top first, to reorder, hide or lock. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class LayersPanelTest {
    @get:Rule
    val compose = createComposeRule()

    /** Bottom to top: a text, a badge over it, a sticker over both. */
    private val project = PhotoProject(
        id = "p1",
        name = "City 10K finish",
        createdAtEpochMs = 0,
        updatedAtEpochMs = 0,
        sourceUri = "content://media/photo",
        sourceWidth = 4000,
        sourceHeight = 3000,
        overlays = listOf(
            PhotoOverlays.text("t", "Morning run\nCity 10K"),
            PhotoOverlays.badge("b", Badge.PB),
            PhotoOverlays.sticker("k", SportIcon.RUN),
        ),
    )

    private val selected = mutableListOf<String>()
    private val reordered = mutableListOf<Pair<String, Int>>()
    private val hidden = mutableListOf<Pair<String, Boolean>>()
    private val locked = mutableListOf<Pair<String, Boolean>>()
    private var addingPhotos = 0

    private fun show(project: PhotoProject = this.project) {
        compose.setContent {
            EditingAppTheme {
                LayersPanel(
                    project,
                    LayersPanelActions(
                        onSelect = { selected += it },
                        onReorder = { id, toIndex -> reordered += id to toIndex },
                        onHidden = { id, hide -> hidden += id to hide },
                        onLocked = { id, lock -> locked += id to lock },
                        onAddPhotos = { addingPhotos++ },
                    ),
                )
            }
        }
    }

    private fun top(text: String): Float = compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.top

    @Test
    fun `layers are listed top first, above the photo`() {
        show()

        val tops = listOf("Run", "PB", "Morning run", "Photo").map(::top)
        assertEquals(tops.sorted(), tops)
        compose.onNodeWithText("Always at the bottom").assertExists()

        compose.onNodeWithText("PB").performClick()
        assertEquals(listOf("b"), selected)
    }

    @Test
    fun `layers are hidden and locked from their rows`() {
        show()

        compose.onNodeWithContentDescription("Hide Morning run").performClick()
        compose.onNodeWithContentDescription("Lock PB").performClick()

        assertEquals(listOf("t" to true), hidden)
        assertEquals(listOf("b" to true), locked)
    }

    @Test
    fun `a hidden layer can be shown again but not picked, and a locked one freed`() {
        show(PhotoLayers.setLocked(PhotoLayers.setHidden(project, "t", true), "b", true))

        compose.onNodeWithText("Morning run").assertIsNotEnabled()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Hidden"))
        compose.onNodeWithText("PB").assertIsEnabled()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Locked"))
        compose.onNodeWithContentDescription("Show Morning run").performClick()
        compose.onNodeWithContentDescription("Unlock PB").performClick()

        assertEquals(listOf("t" to false), hidden)
        assertEquals(listOf("b" to false), locked)
    }

    @Test
    fun `screen readers move a layer up or down`() {
        show()

        moveAction("PB", "Move up")
        moveAction("PB", "Move down")
        // The top layer can't go higher, nor the bottom one lower.
        val actions = { text: String ->
            compose.onNodeWithText(text).fetchSemanticsNode().config.getOrElse(SemanticsActions.CustomActions) { emptyList() }.map { it.label }
        }
        assertEquals(listOf("Move down"), actions("Run"))
        assertEquals(listOf("Move up"), actions("Morning run"))

        // Up is over the sticker, the top; down is under the text, the bottom.
        assertEquals(listOf("b" to 2, "b" to 0), reordered)
    }

    @Test
    fun `a layer is dragged by its handle to another place`() {
        show()
        val row = top("PB") - top("Run")

        // The text, at the bottom, dragged up past the badge and the sticker.
        compose.onNodeWithText("Morning run").performTouchInput {
            val handle = Offset(24.dp.toPx(), centerY)
            down(handle)
            moveBy(Offset(0f, -viewConfiguration.touchSlop - 1f))
            repeat(10) { moveBy(Offset(0f, -row * 2 / 10)) }
            up()
        }

        assertEquals(listOf("t" to 2), reordered)
        assertTrue(selected.isEmpty())
    }

    @Test
    fun `photos are added from the list, and listed like the rest`() {
        val medal = ImageLayers.create("m", "content://media/medal", 3000, 2000)
        val cutOut = ImageLayers.create("c", "content://media/me", 3000, 2000).copy(cutOut = true)
        show(project.copy(overlays = project.overlays + medal + cutOut))

        compose.onNodeWithText("Add photos").performClick()
        assertEquals(1, addingPhotos)
        val tops = listOf("Cut-out photo", "Added photo", "Run").map(::top)
        assertEquals(tops.sorted(), tops)
        compose.onNodeWithText("Added photo").performClick()
        assertEquals(listOf("m"), selected)
    }

    @Test
    fun `with nothing on the photo, it says what shows here`() {
        show(project.copy(overlays = emptyList()))

        compose.onNodeWithText("Nothing on the photo yet", substring = true).assertExists()
        compose.onNodeWithText("Photo").assertExists()
    }

    private fun moveAction(text: String, label: String) {
        val action = compose.onNodeWithText(text).fetchSemanticsNode().config[SemanticsActions.CustomActions].single { it.label == label }
        compose.runOnIdle { action.action() }
    }
}
