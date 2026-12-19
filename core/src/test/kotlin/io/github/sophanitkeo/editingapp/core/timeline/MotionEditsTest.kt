package io.github.sophanitkeo.editingapp.core.timeline

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.model.Animation
import io.github.sophanitkeo.editingapp.core.model.AnimationKind
import io.github.sophanitkeo.editingapp.core.model.Easing
import io.github.sophanitkeo.editingapp.core.model.Keyframe
import io.github.sophanitkeo.editingapp.core.model.LoopAnimation
import io.github.sophanitkeo.editingapp.core.model.LoopKind
import io.github.sophanitkeo.editingapp.core.model.Motion
import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.project
import io.github.sophanitkeo.editingapp.core.render.OverlayMotion
import io.github.sophanitkeo.editingapp.core.video
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class MotionEditsTest {
    private val home = Transform(centerX = 0.5f, centerY = 0.3f, scale = 1.2f, rotationDegrees = 10f)

    // 10 s of video; the title shows from 2 s to 6 s.
    private val title = TextOverlay(id = "t", startUs = 2 * SEC, endUs = 6 * SEC, transform = home, text = "GO")
    private val p = project(video("a", 10)).copy(overlays = listOf(title))

    private fun VideoProject.title(): OverlayItem = overlays.single()

    private fun VideoProject.keys(): List<Keyframe> = title().motion.keyframes

    @Test
    fun `the first keyframe holds the overlay where it stands`() {
        val faded = MotionEdits.setOpacityAt(p, "t", 3 * SEC, 0.5f)
        val keyed = MotionEdits.addKeyframe(faded, "t", 3 * SEC)
        assertEquals(listOf(Keyframe(SEC, home, 0.5f, Easing.SMOOTH)), keyed.keys())
        // The keyframe holds it in place: it looks the same everywhere.
        assertEquals(OverlayMotion.poseAt(faded.title(), 5 * SEC), OverlayMotion.poseAt(keyed.title(), 5 * SEC))
    }

    @Test
    fun `no keyframe goes where there is one already, or where the overlay doesn't show`() {
        val keyed = MotionEdits.addKeyframe(p, "t", 3 * SEC)
        assertSame(keyed, MotionEdits.addKeyframe(keyed, "t", 3 * SEC + MotionEdits.KEYFRAME_REACH_US))
        assertSame(p, MotionEdits.addKeyframe(p, "t", SEC))
        assertSame(p, MotionEdits.addKeyframe(p, "t", 6 * SEC))
        assertSame(p, MotionEdits.addKeyframe(p, "missing", 3 * SEC))
    }

    @Test
    fun `without keyframes, moving and fading change the overlay all the time`() {
        val moved = MotionEdits.transformAt(p, "t", 3 * SEC, Transform(centerX = 0.1f))
        assertEquals(Transform(centerX = 0.1f), moved.title().transform)
        assertEquals(Motion.NONE, moved.title().motion)

        val faded = MotionEdits.setOpacityAt(p, "t", 3 * SEC, 1.4f)
        assertEquals(Motion(opacity = 1f), faded.title().motion)
        assertEquals(0.25f, MotionEdits.setOpacityAt(p, "t", 3 * SEC, 0.25f).title().motion.opacity)
    }

    @Test
    fun `with keyframes, moving an overlay sets the keyframe at the playhead`() {
        val keyed = MotionEdits.addKeyframe(p, "t", 2 * SEC)
        val there = Transform(centerX = 0.9f, centerY = 0.9f)

        // Between keyframes or after the last one, a new keyframe holds the new place, as solid as it was there.
        val added = MotionEdits.transformAt(keyed, "t", 4 * SEC, there)
        assertEquals(listOf(Keyframe(0, home), Keyframe(2 * SEC, there)), added.keys())
        assertEquals(home, added.title().transform, "its own place is kept for when keyframes go")

        // On a keyframe, or close enough, that keyframe moves.
        val moved = MotionEdits.transformAt(added, "t", 4 * SEC - 10_000, home)
        assertEquals(listOf(Keyframe(0, home), Keyframe(2 * SEC, home)), moved.keys())

        // Fading at the playhead works the same way.
        val faded = MotionEdits.setOpacityAt(added, "t", 3 * SEC, 0f)
        assertEquals(3, faded.keys().size)
        val middle = faded.keys()[1]
        assertEquals(SEC, middle.atUs)
        assertEquals(0f, middle.opacity)
        assertEquals(OverlayMotion.keyedAt(added.title(), 3 * SEC).transform, middle.transform)
    }

    @Test
    fun `a new keyframe goes on the way the stretch it splits did`() {
        val keyed = MotionEdits.addKeyframe(MotionEdits.addKeyframe(p, "t", 2 * SEC), "t", 5 * SEC)
        val linear = MotionEdits.setEasing(keyed, "t", 2 * SEC, Easing.LINEAR)
        assertEquals(listOf(Easing.LINEAR, Easing.SMOOTH), linear.keys().map { it.easing })

        val split = MotionEdits.addKeyframe(linear, "t", 3 * SEC)
        assertEquals(listOf(Easing.LINEAR, Easing.LINEAR, Easing.SMOOTH), split.keys().map { it.easing })

        // Before the first keyframe, it takes after the keyframe it leads.
        val trimmed = VideoEdits.setOverlayTiming(linear, "t", SEC, 6 * SEC)
        val first = MotionEdits.addKeyframe(trimmed, "t", SEC)
        assertEquals(Easing.LINEAR, first.keys().first().easing)
        assertEquals(0L, first.keys().first().atUs)

        assertSame(linear, MotionEdits.setEasing(linear, "t", 4 * SEC, Easing.HOLD), "no keyframe there")
    }

    @Test
    fun `removing the last keyframe leaves the overlay where it held it`() {
        val there = Transform(centerX = 0.2f)
        val first = MotionEdits.addKeyframe(p, "t", 3 * SEC)
        val keyed = MotionEdits.setOpacityAt(MotionEdits.transformAt(first, "t", 3 * SEC, there), "t", 3 * SEC, 0.6f)
        val twice = MotionEdits.addKeyframe(keyed, "t", 5 * SEC)

        val once = MotionEdits.removeKeyframe(twice, "t", 5 * SEC)
        assertEquals(1, once.keys().size)
        assertEquals(home, once.title().transform)

        val none = MotionEdits.removeKeyframe(once, "t", 3 * SEC + 15_000)
        assertEquals(there, none.title().transform)
        assertEquals(Motion(opacity = 0.6f), none.title().motion)
        assertSame(none, MotionEdits.removeKeyframe(none, "t", 3 * SEC))
    }

    @Test
    fun `clearing keyframes leaves the overlay as it is at the playhead`() {
        val first = MotionEdits.addKeyframe(p, "t", 2 * SEC)
        val keyed = MotionEdits.transformAt(first, "t", 4 * SEC, home.copy(centerX = 0.9f))
        val cleared = MotionEdits.clearKeyframes(keyed, "t", 3 * SEC)
        assertTrue(cleared.keys().isEmpty())
        assertEquals(OverlayMotion.keyedAt(keyed.title(), 3 * SEC).transform, cleared.title().transform)
        assertSame(p, MotionEdits.clearKeyframes(p, "t", 3 * SEC))
    }

    @Test
    fun `keyframe times, and the ones before and after the playhead`() {
        var keyed = p
        listOf(2 * SEC, 3 * SEC, 5 * SEC).forEach { keyed = MotionEdits.addKeyframe(keyed, "t", it) }
        // A keyframe the overlay no longer reaches after a trim isn't listed.
        keyed = VideoEdits.setOverlayTiming(keyed, "t", 2 * SEC, 4 * SEC)
        val overlay = keyed.title()
        assertEquals(listOf(2 * SEC, 3 * SEC), MotionEdits.keyframeTimes(overlay))
        assertEquals(2 * SEC, MotionEdits.previousKeyframeUs(overlay, 3 * SEC))
        assertNull(MotionEdits.previousKeyframeUs(overlay, 2 * SEC + 10_000))
        assertEquals(3 * SEC, MotionEdits.nextKeyframeUs(overlay, 2 * SEC))
        assertNull(MotionEdits.nextKeyframeUs(overlay, 3 * SEC))
        assertEquals(SEC, MotionEdits.keyframeAt(overlay, 3 * SEC - 5_000)?.atUs)
        assertNull(MotionEdits.keyframeAt(overlay, 3 * SEC + 50_000))
    }

    @Test
    fun `keyframes go along when an overlay moves, and stay in the video when an end is dragged`() {
        val keyed = MotionEdits.addKeyframe(MotionEdits.addKeyframe(p, "t", 3 * SEC), "t", 5 * SEC)

        val moved = VideoEdits.setOverlayTiming(keyed, "t", 4 * SEC, 8 * SEC)
        assertEquals(listOf(SEC, 3 * SEC), moved.keys().map { it.atUs })

        val startDragged = VideoEdits.setOverlayTiming(keyed, "t", 2_500_000, 6 * SEC)
        assertEquals(listOf(500_000L, 2_500_000L), startDragged.keys().map { it.atUs })
        assertEquals(listOf(3 * SEC, 5 * SEC), MotionEdits.keyframeTimes(startDragged.title()))

        val endDragged = VideoEdits.setOverlayTiming(keyed, "t", 2 * SEC, 9 * SEC)
        assertEquals(keyed.keys(), endDragged.keys())

        // Pulled back inside a shorter video, it moves as a whole.
        val shorter = VideoEdits.trimClip(moved, "a", 0, 7 * SEC)
        assertEquals(3 * SEC, shorter.title().startUs)
        assertEquals(listOf(SEC, 3 * SEC), shorter.keys().map { it.atUs })
    }

    @Test
    fun `animations in, out and looping`() {
        val entering = MotionEdits.setEnter(p, "t", Animation(AnimationKind.POP, 10 * SEC))
        assertEquals(Animation(AnimationKind.POP, Animation.MAX_DURATION_US), entering.title().motion.enter)
        val leaving = MotionEdits.setExit(entering, "t", Animation(AnimationKind.FADE, 0))
        assertEquals(Animation(AnimationKind.FADE, Animation.MIN_DURATION_US), leaving.title().motion.exit)
        val looping = MotionEdits.setLoop(leaving, "t", LoopAnimation(LoopKind.SWING, speed = 9f))
        assertEquals(LoopAnimation(LoopKind.SWING, LoopAnimation.MAX_SPEED), looping.title().motion.loop)

        val plain = MotionEdits.setLoop(MotionEdits.setExit(MotionEdits.setEnter(looping, "t", null), "t", null), "t", null)
        assertEquals(Motion.NONE, plain.title().motion)
        assertSame(p, MotionEdits.setEnter(p, "missing", Animation(AnimationKind.FADE)))
        assertEquals(
            Animation(AnimationKind.ZOOM, Animation.MAX_DURATION_US),
            OverlayMotion.animationOf(AnimationKind.ZOOM, entering.title().motion.enter),
        )
    }
}
