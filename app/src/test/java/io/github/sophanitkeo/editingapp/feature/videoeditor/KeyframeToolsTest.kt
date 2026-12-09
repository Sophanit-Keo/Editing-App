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
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.ClipKeyframes
import io.github.sophanitkeo.editingapp.core.model.ClipProperty
import io.github.sophanitkeo.editingapp.core.model.Easing
import io.github.sophanitkeo.editingapp.core.model.Key
import io.github.sophanitkeo.editingapp.core.model.Keyframe
import io.github.sophanitkeo.editingapp.core.model.Motion
import io.github.sophanitkeo.editingapp.core.model.SportIcon
import io.github.sophanitkeo.editingapp.core.model.StickerOverlay
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.VideoProject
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

    private fun show(track: KeyframeTrack = OverlayKeyframes(sticker)) {
        val actions = KeyframeActions(
            onAdd = { calls += "add" },
            onRemove = { calls += "remove" },
            onClear = { calls += "clear" },
            onEasing = { calls += "easing $it" },
            onPrevious = { calls += "previous" },
            onNext = { calls += "next" },
        )
        compose.setContent { EditingAppTheme { KeyframeTools(track, { playheadUs }, actions) } }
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

    @Test
    fun `a clip's keyframes, for what the open panel sets`() {
        // b shows from 2 s to 6 s, its file's 1 s to 5 s, with volume keyframes at 2 s and 4 s of its file.
        val a = Clip.image("a", "content://a", 2_000_000)
        val b = Clip.video("b", "content://b", 8_000_000).copy(
            trimStartUs = 1_000_000,
            trimEndUs = 5_000_000,
            keyframes = ClipKeyframes(volume = listOf(Key(2_000_000, 1f), Key(4_000_000, 0f))),
        )
        val project = VideoProject(id = "p", name = "P", createdAtEpochMs = 0, updatedAtEpochMs = 0, clips = listOf(a, b))
        playheadUs = 4_000_000
        show(ClipKeyframeTrack(project, "b", ClipProperty.VOLUME))

        button("Add keyframe").performClick()
        button("Previous keyframe").assertIsEnabled()
        button("Next keyframe").assertIsEnabled()
        playheadUs = 5_000_000
        button("Keyframe options").assertIsEnabled()
        button("Next keyframe").assertIsNotEnabled()
        // Before the clip, there's nothing to add a keyframe to.
        playheadUs = 1_000_000
        button("Add keyframe").assertIsNotEnabled()
        button("Previous keyframe").assertIsNotEnabled()
        assertEquals(listOf("add"), calls)
    }
}
