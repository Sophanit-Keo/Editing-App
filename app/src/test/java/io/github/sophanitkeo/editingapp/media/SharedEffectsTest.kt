package io.github.sophanitkeo.editingapp.media

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.model.Adjustments
import io.github.sophanitkeo.editingapp.core.model.CanvasSpec
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.ClipKeyframes
import io.github.sophanitkeo.editingapp.core.model.Easing
import io.github.sophanitkeo.editingapp.core.model.FilterId
import io.github.sophanitkeo.editingapp.core.model.FitMode
import io.github.sophanitkeo.editingapp.core.model.Framing
import io.github.sophanitkeo.editingapp.core.model.Key
import io.github.sophanitkeo.editingapp.core.model.Look
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.Transition
import io.github.sophanitkeo.editingapp.core.model.TransitionType
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.render.RenderPlanner
import io.github.sophanitkeo.editingapp.core.render.TransitionFrame
import io.github.sophanitkeo.editingapp.core.timeline.VideoEdits
import io.github.sophanitkeo.editingapp.media.effects.ClipFrames
import io.github.sophanitkeo.editingapp.media.effects.LiveClips
import io.github.sophanitkeo.editingapp.media.effects.SegmentTimes
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SharedEffectsTest {
    private val sec = 1_000_000L

    @Test
    fun `a frame belongs to the clip that starts at or before it`() {
        val times = SegmentTimes.ofDurations(listOf(2 * sec, 3 * sec, 1 * sec))
        assertEquals(3, times.size)
        assertEquals(listOf(0L, 2 * sec, 5 * sec), (0 until 3).map(times::startUs))
        assertEquals(0, times.indexAt(0))
        assertEquals(0, times.indexAt(1_966_667))
        assertEquals(1, times.indexAt(2 * sec))
        assertEquals(1, times.indexAt(4_999_000))
        assertEquals(2, times.indexAt(5 * sec))
        // Past the end, and before the start.
        assertEquals(2, times.indexAt(60 * sec))
        assertEquals(0, times.indexAt(-sec))
    }

    @Test
    fun `a frame a hair before a clip starts belongs to it`() {
        // Media3 rounds a slowed clip's length down where the plan rounds it to the nearest microsecond.
        val times = SegmentTimes.ofDurations(listOf(2 * sec, 2 * sec))
        assertEquals(1, times.indexAt(2 * sec - 1))
        assertEquals(1, times.indexAt(2 * sec - SegmentTimes.TOLERANCE_US))
        assertEquals(0, times.indexAt(2 * sec - SegmentTimes.TOLERANCE_US - 1))
    }

    @Test
    fun `clips start in order`() {
        assertTrue(runCatching { SegmentTimes(longArrayOf(0, 5, 3)) }.isFailure)
        assertTrue(runCatching { SegmentTimes(longArrayOf()) }.isFailure)
    }

    private val landscape = MediaInfo(width = 1920, height = 1080, frameRate = 30f)
    private val portrait = MediaInfo(width = 1080, height = 1920, frameRate = 30f)

    // a: 2 s of landscape video, fitted on the 9:16 canvas; b: 2 s portrait, filling it, with a filter and a vignette.
    private val project = VideoProject(
        id = "p",
        name = "Test",
        createdAtEpochMs = 0,
        updatedAtEpochMs = 0,
        canvas = CanvasSpec(fit = FitMode.FIT),
        clips = listOf(
            Clip.video("a", "content://media/a", 2 * sec, landscape),
            Clip.video("b", "content://media/b", 2 * sec, portrait)
                .copy(look = Look(FilterId.VIVID, adjustments = Adjustments(vignette = 0.6f))),
        ),
    )
    private val plan = RenderPlanner.plan(project)
    private val times = SegmentTimes.ofDurations(plan.segments.map { it.timelineDurationUs })

    @Test
    fun `an export's frames take their own clip's colors, bars and vignette`() {
        val frames = ClipFrames(plan, times)
        assertTrue(frames.hasColors)
        assertTrue(frames.hasFinish)
        assertArrayEquals(LiveClips.IDENTITY, frames.matrixAt(sec), 0f)
        assertArrayEquals(plan.segments[1].colorMatrix!!.toMedia3RgbMatrix(), frames.matrixAt(3 * sec), 0f)

        val bars = frames.finishAt(sec)
        assertNotEquals(NormalizedRect.FULL, bars.content)
        assertEquals(0f, bars.vignette)
        assertNull(bars.transition)
        val filled = frames.finishAt(3 * sec)
        assertEquals(NormalizedRect.FULL, filled.content)
        assertEquals(0.6f, filled.vignette)
    }

    @Test
    fun `frames around a cut are in its transition, and the rest aren't`() {
        // A one-second fade from a into b: half a second either side of the cut at 2 s.
        val faded = VideoEdits.setTransition(project, "a", Transition(TransitionType.FADE, sec))
        val frames = ClipFrames(RenderPlanner.plan(faded), times)
        assertNull(frames.finishAt(sec).transition)
        assertEquals(TransitionFrame(TransitionType.FADE, 0.5f, arriving = false), frames.finishAt(1_750_000).transition)
        assertEquals(TransitionFrame(TransitionType.FADE, 1f, arriving = true), frames.finishAt(2 * sec).transition)
        assertEquals(TransitionFrame(TransitionType.FADE, 0.5f, arriving = true), frames.finishAt(2_250_000).transition)
        assertNull(frames.finishAt(2_500_000).transition)
        assertNull(frames.finishAt(3 * sec).transition)
        // The transition doesn't change which clip's bars and vignette a frame gets.
        assertNotEquals(NormalizedRect.FULL, frames.finishAt(1_750_000).content)
        assertEquals(0.6f, frames.finishAt(2_250_000).vignette)
    }

    @Test
    fun `an export with nothing but a transition still finishes its frames`() {
        val plain = project.copy(canvas = CanvasSpec(fit = FitMode.FILL), clips = project.clips.map { it.copy(look = Look()) })
        val faded = VideoEdits.setTransition(plain, "a", Transition(TransitionType.ZOOM))
        val frames = ClipFrames(RenderPlanner.plan(faded), times)
        assertFalse(frames.hasColors)
        assertTrue(frames.hasFinish)
    }

    @Test
    fun `an export of plain clips that fill the frame needs neither colors nor decor`() {
        val plain = project.copy(canvas = CanvasSpec(fit = FitMode.FILL), clips = project.clips.map { it.copy(look = Look()) })
        val frames = ClipFrames(RenderPlanner.plan(plain), times)
        assertFalse(frames.hasColors)
        assertFalse(frames.hasFinish)
    }

    @Test
    fun `a preview's frames read their clip's look and transition as they're drawn`() {
        val plain = project.copy(clips = project.clips.map { it.copy(look = Look()) })
        val plainPlan = RenderPlanner.plan(plain)
        val live = LiveClips().apply { set(plainPlan) }
        val frames = ClipFrames(plainPlan, times, live)
        // Ready for a look and a transition before any clip has one.
        assertTrue(frames.hasColors)
        assertTrue(frames.hasFinish)
        assertArrayEquals(LiveClips.IDENTITY, frames.matrixAt(3 * sec), 0f)
        assertEquals(0f, frames.finishAt(3 * sec).vignette)
        assertNull(frames.finishAt(2 * sec).transition)

        live.set(plan)
        assertArrayEquals(plan.segments[1].colorMatrix!!.toMedia3RgbMatrix(), frames.matrixAt(3 * sec), 0f)
        assertEquals(0.6f, frames.finishAt(3 * sec).vignette)
        // The bars stay those of the composition's own clips.
        assertNotEquals(NormalizedRect.FULL, frames.finishAt(sec).content)

        live.set(RenderPlanner.plan(VideoEdits.setTransition(plain, "a", Transition(TransitionType.SPIN, sec))))
        assertEquals(TransitionFrame(TransitionType.SPIN, 1f, arriving = true), frames.finishAt(2 * sec).transition)
        live.set(plainPlan)
        assertNull(frames.finishAt(2 * sec).transition)
    }

    @Test
    fun `an export's frames are framed as their clip's keyframes say, at the moment of its source they show`() {
        // a zooms from 1x to 3x over its 2 s, toward its right; b stays at 2x.
        val framed = project.copy(
            clips = listOf(
                project.clips[0].copy(
                    keyframes = ClipKeyframes(
                        framing = listOf(Key(0, Framing(), Easing.LINEAR), Key(2 * sec, Framing(3f, 0.75f, 0.5f))),
                    ),
                ),
                project.clips[1].copy(framing = Framing(zoom = 2f)),
            ),
        )
        val frames = ClipFrames(RenderPlanner.plan(framed), times)
        assertTrue(frames.hasFraming)
        assertEquals(Framing(), frames.framingAt(0))
        assertEquals(Framing(2f, 0.625f, 0.5f), frames.framingAt(sec))
        assertEquals(Framing(zoom = 2f), frames.framingAt(3 * sec))
        assertFalse(ClipFrames(plan, times).hasFraming)
    }

    @Test
    fun `a fitted picture zoomed in covers more of the frame, so its bars shrink`() {
        val zoomed = project.copy(clips = project.clips.map { it.copy(framing = Framing(zoom = 2f)) })
        val frames = ClipFrames(RenderPlanner.plan(zoomed), times)
        // Fitted, the landscape picture is as wide as the frame and 0.316 as tall; twice that is 0.633, in the middle.
        val content = frames.finishAt(sec).content
        assertEquals(0f, content.left, 1e-4f)
        assertEquals(1f, content.right, 1e-4f)
        assertEquals(0.5f - 0.31640625f, content.top, 1e-4f)
        assertEquals(0.5f + 0.31640625f, content.bottom, 1e-4f)
        // One that fills the frame covers it however it's framed.
        assertEquals(NormalizedRect.FULL, frames.finishAt(3 * sec).content)
    }

    @Test
    fun `a vignette that keyframes bring in needs the frames finished`() {
        val plain = project.copy(canvas = CanvasSpec(fit = FitMode.FILL), clips = project.clips.map { it.copy(look = Look()) })
        val vignetted = plain.copy(
            clips = plain.clips.map {
                val vignette = Look(adjustments = Adjustments(vignette = 1f))
                it.copy(keyframes = ClipKeyframes(look = listOf(Key(0, Look()), Key(2 * sec, vignette))))
            },
        )
        val frames = ClipFrames(RenderPlanner.plan(vignetted), times)
        assertTrue(frames.hasColors)
        assertTrue(frames.hasFinish)
        assertEquals(0f, frames.finishAt(0).vignette)
        assertTrue(frames.finishAt(sec).vignette in 0.1f..0.9f)
    }

    @Test
    fun `a preview's frames read their clip's framing as they're drawn`() {
        val live = LiveClips().apply { set(plan) }
        val frames = ClipFrames(plan, times, live)
        assertTrue(frames.hasFraming)
        assertEquals(Framing.NONE, frames.framingAt(3 * sec))

        val framed = project.copy(
            clips = project.clips.map {
                it.copy(keyframes = ClipKeyframes(framing = listOf(Key(0, Framing(), Easing.LINEAR), Key(2 * sec, Framing(zoom = 3f)))))
            },
        )
        live.set(RenderPlanner.plan(framed))
        assertEquals(2f, frames.framingAt(3 * sec).zoom, 1e-4f)
        live.set(RenderPlanner.plan(project.copy(clips = project.clips.map { it.copy(framing = Framing(zoom = 4f)) })))
        assertEquals(Framing(zoom = 4f), frames.framingAt(3 * sec))
    }
}
