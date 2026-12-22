package io.github.sophanitkeo.editingapp.core.template

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.model.Animation
import io.github.sophanitkeo.editingapp.core.model.AnimationKind
import io.github.sophanitkeo.editingapp.core.model.Keyframe
import io.github.sophanitkeo.editingapp.core.model.LoopAnimation
import io.github.sophanitkeo.editingapp.core.model.LoopKind
import io.github.sophanitkeo.editingapp.core.model.Motion
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.TextAlign
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.TextStyle
import io.github.sophanitkeo.editingapp.core.model.Transform
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TextPresetsTest {
    private val text = TextOverlay(id = "t", startUs = SEC, endUs = 5 * SEC, transform = Transform(0.3f, 0.7f, 1.4f, 5f), text = "GO")

    @Test
    fun `a new text looks plain`() {
        assertEquals(TextPreset.PLAIN, TextPresets.presetOf(text, animated = true))
        assertEquals(TextPreset.PLAIN, TextPresets.presetOf(text, animated = false))
    }

    @Test
    fun `a preset changes the look and the animations, and nothing else`() {
        val mine = text.copy(
            style = TextStyle(sizeFraction = 0.12f, align = TextAlign.END),
            motion = Motion(
                keyframes = listOf(Keyframe(0, Transform(0.3f, 0.7f, 1.4f, 5f)), Keyframe(SEC, Transform())),
                opacity = 0.8f,
                enter = Animation(AnimationKind.SPIN),
            ),
        )
        for (preset in TextPreset.entries) {
            val styled = TextPresets.apply(mine, preset, animated = true)
            assertEquals(0.12f, styled.style.sizeFraction)
            assertEquals(TextAlign.END, styled.style.align)
            assertEquals(mine.motion.keyframes, styled.motion.keyframes)
            assertEquals(0.8f, styled.motion.opacity)
            assertEquals(mine, styled.copy(style = mine.style, motion = mine.motion))
            // On a photo, nothing moves: what motion there is stays as it is.
            val still = TextPresets.apply(mine, preset, animated = false)
            assertEquals(styled.style, still.style)
            assertEquals(mine.motion, still.motion)
        }
    }

    @Test
    fun `each preset is recognized until its look is changed`() {
        for (preset in TextPreset.entries) for (animated in listOf(true, false)) {
            val styled = TextPresets.apply(text, preset, animated)
            assertEquals(preset, TextPresets.presetOf(styled, animated))
            assertNull(TextPresets.presetOf(styled.copy(style = styled.style.copy(color = Rgba.rgb(1, 2, 3))), animated))
        }
        val slowed = TextPresets.apply(text, TextPreset.RAINBOW, animated = true)
            .let { it.copy(motion = it.motion.copy(loop = LoopAnimation(LoopKind.RAINBOW, speed = 0.5f))) }
        assertNull(TextPresets.presetOf(slowed, animated = true))
        assertEquals(TextPreset.RAINBOW, TextPresets.presetOf(slowed, animated = false))
    }

    @Test
    fun `going back to plain leaves no trace of another preset`() {
        for (preset in TextPreset.entries) {
            val back = TextPresets.apply(TextPresets.apply(text, preset, animated = true), TextPreset.PLAIN, animated = true)
            assertEquals(text, back)
        }
    }

    @Test
    fun `all presets but the plain one move, for lengths that can be set by hand too`() {
        for (preset in TextPreset.entries - TextPreset.PLAIN) {
            val motion = TextPresets.apply(text, preset, animated = true).motion
            assertTrue(motion.enter != null || motion.loop != null, "$preset")
            listOfNotNull(motion.enter, motion.exit).forEach {
                assertTrue(it.durationUs in Animation.MIN_DURATION_US..Animation.MAX_DURATION_US, "$preset")
            }
        }
    }
}
