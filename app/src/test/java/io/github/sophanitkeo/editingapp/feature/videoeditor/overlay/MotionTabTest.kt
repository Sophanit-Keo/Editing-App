package io.github.sophanitkeo.editingapp.feature.videoeditor.overlay

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.model.Animation
import io.github.sophanitkeo.editingapp.core.model.AnimationKind
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.Easing
import io.github.sophanitkeo.editingapp.core.model.Keyframe
import io.github.sophanitkeo.editingapp.core.model.LoopAnimation
import io.github.sophanitkeo.editingapp.core.model.LoopKind
import io.github.sophanitkeo.editingapp.core.model.Motion
import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.model.SportIcon
import io.github.sophanitkeo.editingapp.core.model.StickerOverlay
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.ui.theme.EditingAppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** What the Animate tab of a video overlay's panel sends back. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class MotionTabTest {
    @get:Rule
    val compose = createComposeRule()

    private val project = VideoProject(
        id = "p",
        name = "Race",
        createdAtEpochMs = 0,
        updatedAtEpochMs = 0,
        clips = listOf(Clip.video("a", "content://media/a", 10_000_000)),
    )
    private val text = TextOverlay("t", 0, 4_000_000, text = "GO")
    private val sticker = StickerOverlay("k", 0, 4_000_000, icon = SportIcon.TROPHY)

    private var shown by mutableStateOf<OverlayItem>(text)
    private val animations = mutableListOf<Pair<Boolean, AnimationKind?>>()
    private val lengths = mutableListOf<Pair<Boolean, Long>>()
    private val loops = mutableListOf<LoopKind?>()
    private val speeds = mutableListOf<Float>()
    private val opacities = mutableListOf<Float>()
    private var finished = 0

    /** Opens [overlay]'s panel on its Animate tab, with the playhead at [playheadUs]. */
    private fun show(overlay: OverlayItem, playheadUs: Long = 1_000_000) {
        shown = overlay
        val actions = MotionActions(
            onPickAnimation = { entering, kind -> animations += entering to kind },
            onAnimationLength = { entering, durationUs -> lengths += entering to durationUs },
            onAnimationLengthFinished = { finished++ },
            onPickLoop = { loops += it },
            onLoopSpeed = { speeds += it },
            onLoopSpeedFinished = { finished++ },
            onOpacity = { opacities += it },
            onOpacityFinished = { finished++ },
        )
        compose.setContent {
            EditingAppTheme {
                OverlayPanel(
                    overlay = shown,
                    context = OverlayContext.Video(project.copy(overlays = listOf(shown)), { playheadUs }),
                    actions = OverlayPanelActions(motion = actions),
                )
            }
        }
        tap("Animate")
    }

    private fun tap(label: String) = compose.onNodeWithText(label).performScrollTo().performClick()

    /** Picks an animation or a movement by its tile. */
    private fun pick(name: String) = tile(name).performClick()

    /** The tile called [name], in view. */
    private fun tile(name: String): SemanticsNodeInteraction {
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasContentDescription(name))
        return compose.onNodeWithContentDescription(name)
    }

    private fun nameOf(@StringRes label: Int): String = ApplicationProvider.getApplicationContext<Context>().getString(label)

    /** Moves the [index]th slider on screen to [value], as accessibility services do. */
    private fun slide(value: Float, index: Int = 0) {
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))[index]
            .performSemanticsAction(SemanticsActions.SetProgress) { setProgress -> check(setProgress(value)) }
    }

    @Test
    fun `text comes in and goes out as picked, for as long as it's set to`() {
        show(text.copy(motion = Motion(enter = Animation(AnimationKind.FADE, 1_200_000))))

        // The part that's set says what it's set to.
        compose.onNodeWithText("In: Fade").assertExists()
        compose.onNodeWithText("1.2 s").assertExists()
        compose.onNodeWithContentDescription("Fade").assertIsDisplayed().assertIsSelected()
        pick("Typewriter")
        // Lengths go in tenths of a second.
        slide(0.74f)
        assertEquals(true to 700_000L, lengths.last())
        assertTrue(finished > 0)

        tap("Out")
        compose.onNodeWithText("Length").assertDoesNotExist()
        compose.onNodeWithContentDescription("None").assertIsSelected()
        pick("Slide down")
        pick("None")
        assertEquals(listOf(true to AnimationKind.TYPEWRITER, false to AnimationKind.SLIDE_DOWN, false to null), animations)
    }

    @Test
    fun `only text moves its letters, and that comes first`() {
        show(sticker)
        for (kind in AnimationKind.entries) {
            if (kind.textOnly) {
                assertThrows("$kind", AssertionError::class.java) { tile(nameOf(animationLabel(kind))) }
            } else {
                tile(nameOf(animationLabel(kind))).assertIsDisplayed()
            }
        }
        tap("Loop")
        assertThrows(AssertionError::class.java) { tile("Wave") }
        tile("Shake").assertIsDisplayed()

        shown = text
        tap("Animate")
        compose.onNodeWithContentDescription("Typewriter").assertIsDisplayed()
        for (kind in AnimationKind.entries) tile(nameOf(animationLabel(kind))).assertIsDisplayed()
        tap("Loop")
        compose.onNodeWithContentDescription("Wave").assertIsDisplayed()
        for (kind in LoopKind.entries) tile(nameOf(loopLabel(kind))).assertIsDisplayed()
    }

    @Test
    fun `a movement to repeat is picked and sped up`() {
        show(sticker.copy(motion = Motion(loop = LoopAnimation(LoopKind.PULSE, 1.5f))))

        tap("Loop: Pulse")
        compose.onNodeWithText("1.5×").assertExists()
        compose.onNodeWithContentDescription("Pulse").assertIsSelected()
        pick("Shake")
        // Speeds go in quarters.
        slide(2.6f)
        assertEquals(2.5f, speeds.last())
        assertTrue(finished > 0)
        pick("None")
        assertEquals(listOf(LoopKind.SHAKE, null), loops)
    }

    @Test
    fun `opacity is set for the whole overlay`() {
        show(sticker.copy(motion = Motion(opacity = 0.6f)))

        tap("Opacity")
        compose.onNodeWithText("60%").assertExists()
        slide(0.25f)
        assertEquals(0.25f, opacities.last())
        assertTrue(finished > 0)
        compose.onNodeWithText("keyframe at the playhead", substring = true).assertDoesNotExist()
    }

    @Test
    fun `with keyframes, opacity is as solid as they make it at the playhead, and set there`() {
        val fading = Motion(
            keyframes = listOf(
                Keyframe(0, Transform(), opacity = 1f, easing = Easing.LINEAR),
                Keyframe(2_000_000, Transform(), opacity = 0f),
            ),
        )
        show(sticker.copy(motion = fading), playheadUs = 500_000)

        tap("Opacity")
        compose.onNodeWithText("75%").assertExists()
        compose.onNodeWithText("keyframe at the playhead", substring = true).assertExists()
    }
}
