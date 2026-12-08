package io.github.sophanitkeo.editingapp.core.render

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.image
import io.github.sophanitkeo.editingapp.core.model.Transition
import io.github.sophanitkeo.editingapp.core.model.TransitionType
import io.github.sophanitkeo.editingapp.core.project
import io.github.sophanitkeo.editingapp.core.video
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TransitionMathTest {
    private val fade = Transition(TransitionType.FADE, SEC)
    private val zoom = Transition(TransitionType.ZOOM, 2 * SEC)

    @Test
    fun `a transition is shortened to fit both clips`() {
        val a = video("a", 4).copy(transition = zoom)
        assertEquals(zoom, TransitionMath.effective(a, video("b", 4)))
        assertEquals(zoom.copy(durationUs = SEC), TransitionMath.effective(a, video("b", 1)))
        // A clip's length on the timeline counts: 1 s of footage at double speed lasts half a second.
        assertEquals(zoom.copy(durationUs = SEC / 2), TransitionMath.effective(a, video("b", 1).copy(speed = 2f)))
        assertEquals(zoom.copy(durationUs = SEC), TransitionMath.effective(image("p", 1).copy(transition = zoom), a))
        // One out of limits, from a damaged file, is brought within them.
        assertEquals(Transition.MAX_DURATION_US, TransitionMath.effective(a.copy(transition = zoom.copy(durationUs = 60 * SEC)), video("b", 9))?.durationUs)
    }

    @Test
    fun `a plain cut, or the end of the video, has no transition`() {
        assertNull(TransitionMath.effective(video("a", 4), video("b", 4)))
        assertNull(TransitionMath.effective(video("a", 4).copy(transition = fade), null))
    }

    @Test
    fun `a transition peaks at the cut and fades away evenly either side`() {
        assertEquals(1f, TransitionMath.amount(0, SEC))
        assertEquals(0.5f, TransitionMath.amount(250_000, SEC))
        assertEquals(0.5f, TransitionMath.amount(-250_000, SEC))
        assertEquals(0f, TransitionMath.amount(500_000, SEC))
        assertEquals(0f, TransitionMath.amount(3 * SEC, SEC))
        assertEquals(0f, TransitionMath.amount(0, 0))
    }

    @Test
    fun `a frame is in the transition in at its clip's start, or the one out at its end`() {
        // A 3 s clip, faded into, zooming out.
        assertEquals(TransitionFrame(TransitionType.FADE, 1f, arriving = true), TransitionMath.frame(0, 3 * SEC, fade, zoom))
        assertEquals(TransitionFrame(TransitionType.FADE, 0.5f, arriving = true), TransitionMath.frame(250_000, 2_750_000, fade, zoom))
        assertNull(TransitionMath.frame(SEC, 2 * SEC, fade, zoom))
        assertEquals(TransitionFrame(TransitionType.ZOOM, 0.5f, arriving = false), TransitionMath.frame(2_500_000, 500_000, fade, zoom))
        // The last frame before the next clip, a frame (a thirtieth of a second) from the cut.
        val last = assertNotNull(TransitionMath.frame(2_966_667, 33_333, fade, zoom))
        assertEquals(TransitionType.ZOOM, last.type)
        assertTrue(last.amount > 0.96f && !last.arriving)
        // Plain cuts either side.
        assertNull(TransitionMath.frame(0, 3 * SEC, null, null))
    }

    @Test
    fun `a frame a hair before its clip's start counts as at the cut`() {
        // Media3 can put a clip's start a microsecond from the plan's.
        val frame = assertNotNull(TransitionMath.frame(-1, 3 * SEC, fade, null))
        assertTrue(frame.arriving && frame.amount > 0.99f)
    }

    @Test
    fun `the plan puts each transition on the clip it leads out of, fitted to both clips`() {
        val p = project(
            video("a", 4).copy(transition = zoom),
            video("b", 1).copy(transition = fade),
            video("c", 4).copy(transition = fade),
        )
        val plan = RenderPlanner.plan(p)
        // a's zoom is cut to b's length, half of it on each; b's fade fits as asked. c ends the video.
        assertEquals(listOf(zoom.copy(durationUs = SEC), fade, null), plan.segments.map { it.transitionOut })
        // Transitions play on the clips, so nothing moves on the timeline.
        assertEquals(9 * SEC, plan.durationUs)
        assertEquals(listOf(0L, 4 * SEC, 5 * SEC), plan.segments.map { it.timelineStartUs })
    }
}
