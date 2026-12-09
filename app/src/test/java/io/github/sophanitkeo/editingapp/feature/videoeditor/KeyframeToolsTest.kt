package io.github.sophanitkeo.editingapp.feature.videoeditor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.model.Easing
import io.github.sophanitkeo.editingapp.core.model.Keyframe
import io.github.sophanitkeo.editingapp.core.model.Motion
import io.github.sophanitkeo.editingapp.core.model.SportIcon
import io.github.sophanitkeo.editingapp.core.model.StickerOverlay
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.ui.theme.EditingAppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The keyframe buttons by the playhead's time, as the playhead moves. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class KeyframeToolsTest {
    @get:Rule
    val compose = createComposeRule()

    // Shows from 1 s to 5 s, with keyframes at 1 s and 3 s.
    private val sticker = StickerOverlay(
        id = "k",
        startUs = 1_000_000,
        endUs = 5_000_000,
        icon = SportIcon.TROPHY,
        motion = Motion(
            keyframes = listOf(
                Keyframe(0, Transform(centerX = 0.2f), easing = Easing.EASE_IN),
                Keyframe(2_000_000, Transform(centerX = 0.8f)),
            ),
        ),
    )
    private var playheadUs by mutableLongStateOf(2_000_000L)
    private val calls = mutableListOf<String>()

    private fun show() {
        val actions = KeyframeActions(
            onAdd = { calls += "add" },
            onRemove = { calls += "remove" },
            onClear = { calls += "clear" },
            onEasing = { calls += "easing $it" },
            onPrevious = { calls += "previous" },
            onNext = { calls += "next" },
        )
        compose.setContent { EditingAppTheme { KeyframeTools(sticker, { playheadUs }, actions) } }
    }

    private fun button(description: String) = compose.onNodeWithContentDescription(description)

    @Test
    fun `between keyframes, one is added, and the arrows go to those around`() {
        show()

        button("Add keyframe").performClick()
        button("Previous keyframe").assertIsEnabled().performClick()
        button("Next keyframe").assertIsEnabled().performClick()
        assertEquals(listOf("add", "previous", "next"), calls)

        // Where the overlay doesn't show, there's nothing to add a keyframe to, and nothing comes after.
        playheadUs = 6_000_000
        button("Add keyframe").assertIsNotEnabled()
        button("Next keyframe").assertIsNotEnabled()
        button("Previous keyframe").assertIsEnabled()
    }

    @Test
    fun `on a keyframe, its menu removes it, changes how it eases on, or removes them all`() {
        playheadUs = 1_000_000
        show()
        button("Previous keyframe").assertIsNotEnabled()

        fun choose(item: String) {
            button("Keyframe options").performClick()
            compose.onNodeWithText(item).performClick()
        }
        choose("Linear")
        // How it eases already: nothing to change.
        choose("Ease in")
        choose("Remove keyframe")
        choose("Remove all keyframes")
        assertEquals(listOf("easing LINEAR", "remove", "clear"), calls)

        // The menu is about the keyframe at the playhead: it closes as the playhead leaves it.
        button("Keyframe options").performClick()
        compose.onNodeWithText("Remove keyframe").assertExists()
        playheadUs = 2_000_000
        compose.waitForIdle()
        compose.onNodeWithText("Remove keyframe").assertDoesNotExist()
        button("Add keyframe").assertIsEnabled()
    }
}
