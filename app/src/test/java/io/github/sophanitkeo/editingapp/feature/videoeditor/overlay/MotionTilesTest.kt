package io.github.sophanitkeo.editingapp.feature.videoeditor.overlay

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.model.AnimationKind
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.LoopKind
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.render.OverlayPose
import io.github.sophanitkeo.editingapp.core.template.TextPreset
import io.github.sophanitkeo.editingapp.ui.theme.EditingAppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The tiles that animations and text styles are picked from: what they show, and when they move. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w1000dp-h400dp-mdpi")
class MotionTilesTest {
    @get:Rule
    val compose = createComposeRule()

    private val text = TextOverlay("t", 0, 4_000_000, text = "GO")
    private val project = VideoProject(
        id = "p",
        name = "Race",
        createdAtEpochMs = 0,
        updatedAtEpochMs = 0,
        clips = listOf(Clip.video("a", "content://media/a", 10_000_000)),
        overlays = listOf(text),
    )

    // ---- What they show ------------------------------------------------------------------------

    private val coming = AnimationKind.entries.map { MotionSample.ofAnimation("Slide up", it, entering = true) }
    private val going = AnimationKind.entries.map { MotionSample.ofAnimation("Slide up", it, entering = false) }
    private val loops = LoopKind.entries.map { MotionSample.ofLoop("Light up", it) }
    private val styles = TextPreset.entries.map { MotionSample.ofPreset("Flip board", it, animated = true) }
    private val stillStyles = TextPreset.entries.map { MotionSample.ofPreset("Flip board", it, animated = false) }
    private val none = listOf(MotionSample.ofAnimation("None", null, entering = true), MotionSample.ofLoop("None", null))

    /** Whether all of the name is there, though a movement that repeats may move or color it. */
    private fun isWhole(pose: OverlayPose) = pose.opacity == 1f && pose.reveal == 1f && pose.text?.animation == null

    private fun isGone(pose: OverlayPose): Boolean {
        val text = pose.text
        return pose.opacity <= 0f || pose.transform.scale <= 0f || pose.reveal <= 0f ||
            text != null && text.animation != null && text.progress <= 0f
    }

    /** [sample] over its first [seconds], 30 times a second. */
    private fun play(sample: MotionSample, seconds: Int) = (0 until seconds * 30).map { sample.poseAt(it * 1_000_000L / 30) }

    @Test
    fun `a name starts out whole, on one line`() {
        for (sample in coming + going + loops + styles + stillStyles + none) {
            assertTrue("${sample.overlay}", isWhole(sample.poseAt(0)))
            assertFalse(' ' in sample.overlay.text)
        }
    }

    @Test
    fun `animations take the name away and bring it back, over and over`() {
        for (sample in coming + going + styles.filter { it.overlay.motion.exit != null }) {
            val poses = play(sample, seconds = 20)
            var returns = 0
            for (i in 1 until poses.size) if (isGone(poses[i - 1]) && !isGone(poses[i])) returns++
            assertTrue("$returns times: ${sample.overlay}", returns >= 2)
            // It stays long enough to be read, however long it takes to come and go.
            val whole = poses.count(::isWhole)
            assertTrue("${whole * 100 / poses.size}% of the time: ${sample.overlay}", whole * 3 > poses.size)
        }
    }

    @Test
    fun `movements that repeat go on without a break`() {
        for ((kind, sample) in LoopKind.entries zip loops) {
            assertTrue("$kind", play(sample, seconds = 20).toSet().size > 5)
            // After the last of its rounds it goes on with the first, in the same place.
            val roundsUs = 60 * kind.periodUs
            assertTrue("$kind", isWhole(sample.poseAt(roundsUs - 1)))
            assertEquals("$kind", sample.poseAt(0), sample.poseAt(roundsUs))
        }
    }

    @Test
    fun `without anything that moves, tiles never change`() {
        for (sample in none + stillStyles + styles[TextPreset.PLAIN.ordinal]) {
            assertEquals("${sample.overlay}", 1, play(sample, seconds = 5).toSet().size)
        }
    }

    // ---- When they move ------------------------------------------------------------------------

    private var playing by mutableStateOf(false)

    private fun pictureOf(tile: String): Bitmap =
        compose.onNodeWithContentDescription(tile).captureToImage().asAndroidBitmap()

    @Test
    fun `tiles move, but not while the video plays`() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            EditingAppTheme { OverlayPanel(text, OverlayContext.Video(project, { 0L }, { playing }), OverlayPanelActions()) }
        }
        compose.mainClock.advanceTimeByFrame()
        val rainbow = pictureOf("Neon")
        val plain = pictureOf("Plain")
        // Another style gets under way, and this one in turn.
        var moved = false
        repeat(30) {
            compose.mainClock.advanceTimeBy(100)
            moved = moved || !pictureOf("Neon").sameAs(rainbow)
        }
        assertTrue(moved)
        assertTrue("nothing about it moves", pictureOf("Plain").sameAs(plain))

        playing = true
        compose.mainClock.advanceTimeBy(100)
        repeat(30) {
            assertTrue("whole, and still", pictureOf("Neon").sameAs(rainbow))
            compose.mainClock.advanceTimeBy(100)
        }
    }

    @Test
    fun `on a photo, styles stand still`() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            EditingAppTheme { OverlayPanel(text, OverlayContext.Photo(Sport.TENNIS), OverlayPanelActions()) }
        }
        compose.mainClock.advanceTimeByFrame()
        val neon = pictureOf("Neon")
        repeat(30) {
            compose.mainClock.advanceTimeBy(100)
            assertTrue(pictureOf("Neon").sameAs(neon))
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `tiles stand still where the phone's animations are turned off`() {
        val off = object : MotionDurationScale {
            override val scaleFactor = 0f
        }
        runComposeUiTest(ComposeUiTestConfig(effectContext = off)) {
            mainClock.autoAdvance = false
            setContent {
                EditingAppTheme { OverlayPanel(text, OverlayContext.Video(project, { 0L }), OverlayPanelActions()) }
            }
            mainClock.advanceTimeByFrame()
            fun picture() = onNodeWithContentDescription("Neon").captureToImage().asAndroidBitmap()
            val neon = picture()
            repeat(30) {
                mainClock.advanceTimeBy(100)
                assertTrue(picture().sameAs(neon))
            }
        }
    }
}
