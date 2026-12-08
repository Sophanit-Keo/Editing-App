package io.github.sophanitkeo.editingapp.feature.videoeditor.panels

import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.model.Adjustments
import io.github.sophanitkeo.editingapp.core.model.AspectRatio
import io.github.sophanitkeo.editingapp.core.model.CanvasSpec
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.FilterId
import io.github.sophanitkeo.editingapp.core.model.FitMode
import io.github.sophanitkeo.editingapp.core.model.Look
import io.github.sophanitkeo.editingapp.core.model.MusicTrack
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.Transition
import io.github.sophanitkeo.editingapp.core.model.TransitionType
import io.github.sophanitkeo.editingapp.ui.theme.EditingAppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** What the look, canvas, music and transition panels send back. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class EditorPanelsTest {
    @get:Rule
    val compose = createComposeRule()

    private val clip = Clip.video("a", "content://media/a", 10_000_000)
    private val looks = mutableListOf<Look>()
    private val pickedLooks = mutableListOf<Look>()
    private var finished = 0

    private fun show(content: @Composable () -> Unit) {
        compose.setContent { EditingAppTheme { content() } }
    }

    private fun showLook(look: Look, onApplyToAll: () -> Unit = {}) = show {
        LookPanel(
            clip.copy(look = look),
            LookPanelActions(
                onChange = { looks += it },
                onChangeFinished = { finished++ },
                onPick = { pickedLooks += it },
                onApplyToAll = onApplyToAll,
            ),
        )
    }

    /** Moves the [index]th slider on screen to [value], as accessibility services do. */
    private fun slide(value: Float, index: Int = 0) {
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))[index]
            .performSemanticsAction(SemanticsActions.SetProgress) { setProgress -> check(setProgress(value)) }
    }

    @Test
    fun `a transition is picked and made longer, and says when the clips make it play shorter`() {
        val picked = mutableListOf<TransitionType?>()
        val lengths = mutableListOf<Long>()
        var appliedToAll = 0
        // A 1 s photo comes next: a 1.5 s spin can only play for 1 s.
        val photo = Clip.image("p", "content://media/p", displayDurationUs = 1_000_000)
        show {
            TransitionPanel(
                clip.copy(transition = Transition(TransitionType.SPIN, 1_500_000)),
                photo,
                TransitionPanelActions(
                    onPick = { picked += it },
                    onLength = { lengths += it },
                    onLengthFinished = { finished++ },
                    onApplyToAll = { appliedToAll++ },
                ),
            )
        }
        compose.onNodeWithText("1.5 s").assertExists()
        compose.onNodeWithText("Plays for 1.0 s", substring = true).assertExists()

        compose.onNodeWithText("Flash").performScrollTo().performClick()
        compose.onNodeWithText("None").performScrollTo().performClick()
        assertEquals(listOf(TransitionType.FLASH, null), picked)

        // Lengths go in tenths of a second.
        slide(712_345f)
        assertEquals(700_000L, lengths.last())
        assertTrue(finished > 0)

        compose.onNodeWithText("Apply to all").performClick()
        assertEquals(1, appliedToAll)
    }

    @Test
    fun `a plain cut has no length to set`() {
        show { TransitionPanel(clip, clip.copy(id = "b"), TransitionPanelActions()) }
        compose.onNodeWithText("Length").assertDoesNotExist()
        compose.onNodeWithText("Plays for", substring = true).assertDoesNotExist()
    }

    @Test
    fun `a filter is picked at full strength, then made weaker`() {
        var appliedToAll = 0
        showLook(Look(filter = FilterId.VIVID, filterIntensity = 0.4f), onApplyToAll = { appliedToAll++ })

        compose.onNodeWithText("Clay court").performScrollTo().performClick()
        assertEquals(listOf(Look(filter = FilterId.CLAY_COURT)), pickedLooks)
        // The filter the clip has already is no change.
        compose.onNodeWithText("Vivid").performScrollTo().performClick()
        assertEquals(1, pickedLooks.size)

        compose.onNodeWithText("40%").assertExists()
        slide(0.25f)
        assertEquals(Look(filter = FilterId.VIVID, filterIntensity = 0.25f), looks.last())
        assertTrue(finished > 0)

        compose.onNodeWithText("Apply to all").performClick()
        assertEquals(1, appliedToAll)
    }

    @Test
    fun `adjustments snap to no change, and reset`() {
        showLook(Look(filter = FilterId.MATTE, adjustments = Adjustments(warmth = 0.3f)))
        compose.onNodeWithText("Adjust").performClick()

        compose.onNodeWithText("Warmth").performScrollTo().performClick()
        compose.onNodeWithText("+30").assertExists()
        slide(-0.02f)
        assertEquals(Adjustments(), looks.last().adjustments)
        slide(-0.5f)
        assertEquals(Adjustments(warmth = -0.5f), looks.last().adjustments)
        assertEquals(FilterId.MATTE, looks.last().filter)

        compose.onNodeWithContentDescription("Reset").performClick()
        assertEquals(listOf(Look(filter = FilterId.MATTE)), pickedLooks)
    }

    @Test
    fun `the canvas changes shape, fit and background`() {
        val canvases = mutableListOf<CanvasSpec>()
        show { CanvasPanel(CanvasSpec(), CanvasPanelActions(onCanvas = { canvases += it })) }

        compose.onNodeWithText("1:1").performClick()
        compose.onNodeWithText("Fills the frame, cropping the edges").assertExists()
        compose.onNodeWithText("Fit").performClick()
        compose.onNodeWithText("Background").performClick()
        compose.onNodeWithText("With Fill, pictures cover the background. Choose Fit to see it.").assertExists()
        compose.onNodeWithContentDescription("Volt green").performScrollTo().performClick()

        assertEquals(
            listOf(
                CanvasSpec(aspect = AspectRatio.RATIO_1_1),
                CanvasSpec(fit = FitMode.FIT),
                CanvasSpec(background = Rgba.VOLT),
            ),
            canvases,
        )
    }

    @Test
    fun `music volume, start, repeat and fades`() {
        val song = MusicTrack(uri = "content://media/song", title = "Anthem", sourceDurationUs = 200_000_000)
        val changes = mutableListOf<MusicTrack>()
        val picks = mutableListOf<MusicTrack>()
        val videoLevels = mutableListOf<Float>()
        var replaced = 0
        var removed = 0
        show {
            MusicPanel(
                song,
                videoVolume = 1f,
                actions = MusicPanelActions(
                    onChange = { changes += it },
                    onChangeFinished = { finished++ },
                    onPick = { picks += it },
                    onVideoVolume = { videoLevels += it },
                    onReplace = { replaced++ },
                    onRemove = { removed++ },
                ),
            )
        }

        slide(0.5f)
        assertEquals(song.copy(volume = 0.5f), changes.last())
        slide(0.25f, index = 1)
        assertEquals(listOf(0.25f), videoLevels)

        compose.onNodeWithText("Start").performClick()
        compose.onNodeWithText("Starts at 0:00 of 3:20").assertExists()
        compose.onNodeWithText("Repeat song").performClick()
        assertEquals(listOf(song.copy(loop = false)), picks)
        // The start is in whole seconds.
        slide(0.501f)
        assertEquals(song.copy(startOffsetUs = 100_000_000), changes.last())

        compose.onNodeWithText("Fades").performClick()
        compose.onNodeWithText("1.0 s").assertExists()
        slide(0.3f)
        assertEquals(song.copy(fadeInUs = 1_500_000), changes.last())
        slide(1f, index = 1)
        assertEquals(song.copy(fadeOutUs = MAX_FADE_US), changes.last())
        assertTrue(finished > 0)

        compose.onNodeWithContentDescription("Replace song").performClick()
        compose.onNodeWithContentDescription("Remove music").performClick()
        assertEquals(1 to 1, replaced to removed)
    }
}
