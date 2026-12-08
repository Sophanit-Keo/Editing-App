package io.github.sophanitkeo.editingapp.core.timeline

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.clipIds
import io.github.sophanitkeo.editingapp.core.image
import io.github.sophanitkeo.editingapp.core.model.Transition
import io.github.sophanitkeo.editingapp.core.model.TransitionType
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.project
import io.github.sophanitkeo.editingapp.core.video
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class TransitionEditsTest {
    private val fade = Transition(TransitionType.FADE)
    private val zoom = Transition(TransitionType.ZOOM, 800_000)

    private fun VideoProject.transitions(): List<Transition?> = clips.map { it.transition }

    /** a fades into b, which zooms into c. */
    private val abc = project(video("a", 10), video("b", 4), video("c", 4)).let {
        VideoEdits.setTransition(VideoEdits.setTransition(it, "a", fade), "b", zoom)
    }

    @Test
    fun `a transition leads out of a clip into the next one`() {
        assertEquals(listOf(fade, zoom, null), abc.transitions())
        assertNull(VideoEdits.setTransition(abc, "a", null).clips[0].transition)
        // Nothing changes: the same transition again, or a clip that isn't there.
        assertSame(abc, VideoEdits.setTransition(abc, "a", fade))
        assertSame(abc, VideoEdits.setTransition(abc, "x", fade))
    }

    @Test
    fun `the last clip has nothing to hand over to`() {
        assertSame(abc, VideoEdits.setTransition(abc, "c", fade))
        assertSame(abc, VideoEdits.setTransition(abc, "c", null))
    }

    @Test
    fun `a transition lasts between a fifth of a second and two seconds`() {
        val p = project(video("a", 4), video("b", 4))
        fun lengthOf(durationUs: Long) =
            VideoEdits.setTransition(p, "a", Transition(TransitionType.FLASH, durationUs)).clips[0].transition?.durationUs
        assertEquals(Transition.MIN_DURATION_US, lengthOf(1))
        assertEquals(700_000L, lengthOf(700_000))
        assertEquals(Transition.MAX_DURATION_US, lengthOf(60 * SEC))
    }

    @Test
    fun `one transition for every cut, or plain cuts everywhere`() {
        val zoomed = VideoEdits.setTransitionForAll(abc, zoom)
        assertEquals(listOf(zoom, zoom, null), zoomed.transitions())
        val plain = VideoEdits.setTransitionForAll(zoomed, null)
        assertEquals(listOf(null, null, null), plain.transitions())
        assertSame(plain, VideoEdits.setTransitionForAll(plain, null))
        assertEquals(Transition.MAX_DURATION_US, VideoEdits.setTransitionForAll(abc, fade.copy(durationUs = 9 * SEC)).clips[0].transition?.durationUs)
    }

    @Test
    fun `a split is a plain cut, and the second part leads on as the clip did`() {
        val split = VideoEdits.splitAt(abc, 3 * SEC, "a2")
        assertEquals(listOf("a", "a2", "b", "c"), split.clipIds())
        assertEquals(listOf(null, fade, zoom, null), split.transitions())

        val photo = VideoEdits.setTransition(project(image("p", 4), video("b", 4)), "p", fade)
        assertEquals(listOf(null, fade, null), VideoEdits.splitAt(photo, 2 * SEC, "p2").transitions())
    }

    @Test
    fun `a deleted clip takes its transition along, and the one into it leads into the clip after it`() {
        val withoutB = VideoEdits.removeClip(abc, "b")
        assertEquals(listOf("a", "c"), withoutB.clipIds())
        assertEquals(listOf(fade, null), withoutB.transitions())
        // b ends the video now, so its zoom has nothing to lead into, and new clips after it start with a plain cut.
        val withoutC = VideoEdits.removeClip(abc, "c")
        assertEquals(listOf(fade, null), withoutC.transitions())
        assertEquals(listOf(fade, null, null), VideoEdits.addClips(withoutC, listOf(video("d", 4))).transitions())
    }

    @Test
    fun `a moved clip takes its transition along, except to the end`() {
        val moved = VideoEdits.moveClip(abc, fromIndex = 0, toIndex = 1)
        assertEquals(listOf("b", "a", "c"), moved.clipIds())
        assertEquals(listOf(zoom, fade, null), moved.transitions())
        val last = VideoEdits.moveClip(abc, fromIndex = 0, toIndex = 2)
        assertEquals(listOf("b", "c", "a"), last.clipIds())
        assertEquals(listOf(zoom, null, null), last.transitions())
    }

    @Test
    fun `added clips keep their transitions, except the one that ends the video`() {
        val added = VideoEdits.addClips(project(video("a", 4)), listOf(video("b", 4).copy(transition = fade), video("c", 4).copy(transition = zoom)))
        assertEquals(listOf(null, fade, null), added.transitions())
    }

    @Test
    fun `a duplicate hands over to the original's next clip as the original does`() {
        val copied = VideoEdits.duplicateClip(abc, "b", "b2")
        assertEquals(listOf("a", "b", "b2", "c"), copied.clipIds())
        assertEquals(listOf(fade, zoom, zoom, null), copied.transitions())
    }

    @Test
    fun `cuts into and out of a replay are plain, and the clip still hands over at its end`() {
        val inside = VideoEdits.insertReplay(abc, 6 * SEC, replayId = "r", splitId = "a2")
        assertEquals(listOf("a", "r", "a2", "b", "c"), inside.clipIds())
        assertEquals(listOf(null, null, fade, zoom, null), inside.transitions())

        val atEnd = VideoEdits.insertReplay(abc, 10 * SEC, replayId = "r", splitId = "unused")
        assertEquals(listOf("a", "r", "b", "c"), atEnd.clipIds())
        assertEquals(listOf(null, fade, zoom, null), atEnd.transitions())
    }

    @Test
    fun `cuts around a freeze frame are plain, and the clip still hands over at its end`() {
        val inside = VideoEdits.insertFreezeFrame(abc, 4 * SEC, "f.jpg", frameId = "f", splitId = "a2")
        assertEquals(listOf("a", "f", "a2", "b", "c"), inside.clipIds())
        assertEquals(listOf(null, null, fade, zoom, null), inside.transitions())

        val atEnd = VideoEdits.insertFreezeFrame(abc, 9_950_000, "f.jpg", frameId = "f", splitId = "unused")
        assertEquals(listOf("a", "f", "b", "c"), atEnd.clipIds())
        assertEquals(listOf(null, fade, zoom, null), atEnd.transitions())

        // A still of b's first frame comes after a's fade, and b follows it with a plain cut.
        val atStart = VideoEdits.insertFreezeFrame(abc, 10_050_000, "f.jpg", frameId = "f", splitId = "unused")
        assertEquals(listOf("a", "f", "b", "c"), atStart.clipIds())
        assertEquals(listOf(fade, null, zoom, null), atStart.transitions())
    }

    @Test
    fun `trims, speed changes and relinks keep the transition`() {
        assertEquals(fade, VideoEdits.trimClip(abc, "a", SEC, 5 * SEC).clips[0].transition)
        assertEquals(fade, VideoEdits.setSpeed(abc, "a", 2f).clips[0].transition)
        assertEquals(fade, VideoEdits.relink(abc, "content://media/a", video("new", 12)).clips[0].transition)
    }
}
