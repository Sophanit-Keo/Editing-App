package io.github.sophanitkeo.editingapp.core.render

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.model.Animation
import io.github.sophanitkeo.editingapp.core.model.AnimationKind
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
import io.github.sophanitkeo.editingapp.core.project
import io.github.sophanitkeo.editingapp.core.video
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class OverlayMotionTest {
    private val place = Transform(centerX = 0.5f, centerY = 0.5f, scale = 1f, rotationDegrees = 0f)

    // Shows from 2 s to 6 s.
    private val title = TextOverlay(id = "t", startUs = 2 * SEC, endUs = 6 * SEC, transform = place, text = "GO")
    private val sticker = StickerOverlay(id = "s", startUs = 2 * SEC, endUs = 6 * SEC, transform = place, icon = SportIcon.FIRE)

    private fun TextOverlay.moving(vararg keys: Keyframe): TextOverlay = copy(motion = Motion(keyframes = keys.toList()))

    private fun key(atUs: Long, x: Float, opacity: Float = 1f, easing: Easing = Easing.LINEAR, degrees: Float = 0f) =
        Keyframe(atUs, place.copy(centerX = x, rotationDegrees = degrees), opacity, easing)

    private fun assertNear(expected: Float, actual: Float, tolerance: Float = 1e-4f) =
        assertTrue(abs(expected - actual) <= tolerance, "expected $expected but was $actual")

    @Test
    fun `without keyframes an overlay stays where its transform puts it, as solid as its motion says`() {
        assertEquals(OverlayPose(place), OverlayMotion.poseAt(title, 3 * SEC))
        val faded = title.copy(motion = Motion(opacity = 0.4f))
        assertEquals(OverlayPose(place, opacity = 0.4f), OverlayMotion.poseAt(faded, 3 * SEC))
    }

    @Test
    fun `keyframes hold before the first and after the last, and move in between`() {
        val overlay = title.moving(key(SEC, 0.2f, opacity = 0f), key(3 * SEC, 0.8f, opacity = 1f))

        // Before the first keyframe (at 3 s on the timeline), it holds the first one.
        assertEquals(OverlayPose(place.copy(centerX = 0.2f), 0f), OverlayMotion.poseAt(overlay, 2 * SEC))
        // Halfway between the two.
        val half = OverlayMotion.poseAt(overlay, 4 * SEC)
        assertNear(0.5f, half.transform.centerX)
        assertNear(0.5f, half.opacity)
        // After the last, it holds the last one.
        assertEquals(OverlayPose(place.copy(centerX = 0.8f), 1f), OverlayMotion.poseAt(overlay, 5_500_000))
    }

    @Test
    fun `easing shapes the way from one keyframe to the next`() {
        assertNear(0.5f, OverlayMotion.ease(Easing.LINEAR, 0.5f))
        assertNear(0.125f, OverlayMotion.ease(Easing.EASE_IN, 0.5f))
        assertNear(0.875f, OverlayMotion.ease(Easing.EASE_OUT, 0.5f))
        assertNear(0.5f, OverlayMotion.ease(Easing.SMOOTH, 0.5f))
        assertNear(0.0625f, OverlayMotion.ease(Easing.SMOOTH, 0.25f))
        assertNear(0.9375f, OverlayMotion.ease(Easing.SMOOTH, 0.75f))
        assertNear(0f, OverlayMotion.ease(Easing.HOLD, 0.99f))
        Easing.entries.forEach { easing ->
            assertNear(0f, OverlayMotion.ease(easing, 0f))
            assertNear(1f, OverlayMotion.ease(easing, 1f))
        }

        // Held, it stays at the first keyframe until the next one comes.
        val held = title.moving(key(0, 0.2f, easing = Easing.HOLD), key(2 * SEC, 0.8f))
        assertNear(0.2f, OverlayMotion.poseAt(held, 3_900_000).transform.centerX)
        assertNear(0.8f, OverlayMotion.poseAt(held, 4 * SEC).transform.centerX)

        // Easing in, it has gone only an eighth of the way halfway through.
        val easedIn = title.moving(key(0, 0f, easing = Easing.EASE_IN), key(2 * SEC, 0.8f))
        assertNear(0.1f, OverlayMotion.poseAt(easedIn, 3 * SEC).transform.centerX)
    }

    @Test
    fun `turns go the short way round`() {
        val overlay = title.moving(key(0, 0.5f, degrees = 170f), key(2 * SEC, 0.5f, degrees = -170f))
        val halfway = OverlayMotion.poseAt(overlay, 3 * SEC).transform.rotationDegrees
        assertNear(0f, OverlayPlacement.normalizeDegrees(halfway - 180f))
    }

    @Test
    fun `keyframes saved out of order still play in time order`() {
        val overlay = title.moving(key(3 * SEC, 0.8f), key(SEC, 0.2f))
        assertNear(0.5f, OverlayMotion.poseAt(overlay, 4 * SEC).transform.centerX)
    }

    @Test
    fun `an animation in starts from nothing and settles where the overlay goes`() {
        val fading = title.copy(motion = Motion(enter = Animation(AnimationKind.FADE, SEC)))
        assertNear(0f, OverlayMotion.poseAt(fading, 2 * SEC).opacity)
        val halfway = OverlayMotion.poseAt(fading, 2_500_000).opacity
        assertTrue(halfway > 0.5f && halfway < 1f, "eases out: more than half there halfway, was $halfway")
        assertEquals(OverlayPose(place), OverlayMotion.poseAt(fading, 3 * SEC))
        assertEquals(OverlayPose(place), OverlayMotion.poseAt(fading, 5 * SEC))

        // Sliding up, it comes from below; sliding left, from the right.
        val up = title.copy(motion = Motion(enter = Animation(AnimationKind.SLIDE_UP, SEC)))
        assertNear(0.5f + OverlayMotion.SLIDE_DISTANCE, OverlayMotion.poseAt(up, 2 * SEC).transform.centerY)
        val left = title.copy(motion = Motion(enter = Animation(AnimationKind.SLIDE_LEFT, SEC)))
        assertNear(0.5f + OverlayMotion.SLIDE_DISTANCE, OverlayMotion.poseAt(left, 2 * SEC).transform.centerX)
        assertNear(0.5f, OverlayMotion.poseAt(left, 3 * SEC).transform.centerX)
    }

    @Test
    fun `an animation out leaves from where the overlay is and is gone by its end`() {
        val down = title.copy(motion = Motion(exit = Animation(AnimationKind.SLIDE_DOWN, SEC)))
        assertEquals(OverlayPose(place), OverlayMotion.poseAt(down, 5 * SEC))
        val last = OverlayMotion.poseAt(down, 6 * SEC - 1)
        assertNear(0.5f + OverlayMotion.SLIDE_DISTANCE, last.transform.centerY, tolerance = 1e-3f)
        assertNear(0f, last.opacity, tolerance = 1e-3f)

        val spinning = title.copy(motion = Motion(exit = Animation(AnimationKind.SPIN, SEC)))
        val gone = OverlayMotion.poseAt(spinning, 6 * SEC - 1).transform
        assertNear(OverlayMotion.SPIN_DEGREES, gone.rotationDegrees, tolerance = 1e-2f)
        assertNear(0f, gone.scale, tolerance = 1e-3f)
    }

    @Test
    fun `a pop grows a little too big, then settles`() {
        val pop = title.copy(motion = Motion(enter = Animation(AnimationKind.POP, SEC)))
        assertNear(0f, OverlayMotion.poseAt(pop, 2 * SEC).transform.scale)
        val biggest = (0..10).maxOf { OverlayMotion.poseAt(pop, 2 * SEC + it * 100_000L).transform.scale }
        assertTrue(biggest > 1.05f, "overshoots, was $biggest")
        assertNear(1f, OverlayMotion.poseAt(pop, 3 * SEC).transform.scale)

        val zoom = title.copy(motion = Motion(enter = Animation(AnimationKind.ZOOM, SEC)))
        assertNear(2f, OverlayMotion.poseAt(zoom, 2 * SEC).transform.scale)
    }

    @Test
    fun `text types itself in, and other overlays fade instead`() {
        val typing = title.copy(motion = Motion(enter = Animation(AnimationKind.TYPEWRITER, 2 * SEC)))
        val halfway = OverlayMotion.poseAt(typing, 3 * SEC)
        assertNear(0.5f, halfway.reveal)
        assertNear(1f, halfway.opacity)

        val fading = sticker.copy(motion = Motion(enter = Animation(AnimationKind.TYPEWRITER, 2 * SEC)))
        val sticky = OverlayMotion.poseAt(fading, 3 * SEC)
        assertNear(1f, sticky.reveal)
        assertTrue(sticky.opacity < 1f)

        // Typed out, the last letters go first.
        val untyping = title.copy(motion = Motion(exit = Animation(AnimationKind.TYPEWRITER, 2 * SEC)))
        assertNear(0.25f, OverlayMotion.poseAt(untyping, 5_500_000).reveal)
    }

    @Test
    fun `text has animations of its own, and other overlays fade or stay still instead`() {
        assertEquals(AnimationKind.entries.toSet(), OverlayMotion.kindsFor(title).toSet())
        assertTrue(OverlayMotion.kindsFor(title).first().textOnly, "its own come first")
        assertTrue(OverlayMotion.kindsFor(sticker).none { it.textOnly })
        assertEquals(9 - 1, OverlayMotion.kindsFor(sticker).size)
        assertEquals(LoopKind.entries.toSet(), OverlayMotion.loopsFor(title).toSet())
        assertEquals(listOf(LoopKind.PULSE, LoopKind.FLOAT, LoopKind.SWING, LoopKind.SHAKE), OverlayMotion.loopsFor(sticker))

        for (kind in AnimationKind.entries.filter { it.textOnly }) {
            val fading = sticker.copy(motion = Motion(enter = Animation(AnimationKind.FADE, SEC)))
            val other = sticker.copy(motion = Motion(enter = Animation(kind, SEC)))
            assertEquals(OverlayMotion.poseAt(fading, 2_300_000), OverlayMotion.poseAt(other, 2_300_000), "$kind")
        }
        for (kind in LoopKind.entries.filter { it.textOnly }) {
            val still = sticker.copy(motion = Motion(loop = LoopAnimation(kind)))
            assertEquals(OverlayPose(place), OverlayMotion.poseAt(still, 2_300_000), "$kind")
        }
    }

    @Test
    fun `a newly picked animation takes its usual time, or the time that was chosen`() {
        val rise = AnimationKind.LETTERS_RISE
        assertEquals(Animation(rise, rise.usualDurationUs), OverlayMotion.animationOf(rise, null))
        assertTrue(rise.usualDurationUs > Animation.DEFAULT_DURATION_US, "letters one after another take longer")
        val fade = OverlayMotion.animationOf(AnimationKind.FADE, null)
        assertEquals(Animation(rise, rise.usualDurationUs), OverlayMotion.animationOf(rise, fade))
        assertEquals(Animation(rise, 1_300_000), OverlayMotion.animationOf(rise, fade.copy(durationUs = 1_300_000)))
    }

    @Test
    fun `an overlay is all there once it has come in, or come on`() {
        fun settled(overlay: OverlayItem, motion: Motion) = OverlayMotion.settledAtUs(overlay.withMotion(motion))
        assertEquals(2 * SEC, settled(title, Motion.NONE))
        assertEquals(3 * SEC, settled(title, Motion(enter = Animation(AnimationKind.FADE, SEC), exit = Animation(AnimationKind.FADE, SEC))))
        // Never past its end.
        assertEquals(6 * SEC - 1, settled(title, Motion(enter = Animation(AnimationKind.FADE, 9 * SEC))))

        // A neon sign flickers as it comes on: on text only.
        for (speed in listOf(0.25f, 0.7f, 1f, 1.5f, 3f)) {
            val neon = Motion(loop = LoopAnimation(LoopKind.FLICKER, speed))
            assertEquals(2 * SEC, settled(sticker, neon))
            val sign = title.copy(motion = neon)
            assertTrue(OverlayMotion.settledAtUs(sign) > 2 * SEC)
            assertNull(OverlayMotion.poseAt(sign, OverlayMotion.settledAtUs(sign)).text, "at $speed")
        }
        val slowly = Motion(enter = Animation(AnimationKind.LETTERS_RISE, 2 * SEC), loop = LoopAnimation(LoopKind.FLICKER))
        assertEquals(4 * SEC, settled(title, slowly))
    }

    @Test
    fun `a repeating movement is shown long enough to see what it does`() {
        fun shown(overlay: OverlayItem, kind: LoopKind, speed: Float = 1f) =
            OverlayMotion.loopShownUs(overlay.withMotion(Motion(loop = LoopAnimation(kind, speed))))
        assertEquals(0, OverlayMotion.loopShownUs(title))
        // Two rounds, or one that takes long by itself.
        assertEquals(600_000, shown(sticker, LoopKind.SHAKE))
        assertEquals(300_000, shown(sticker, LoopKind.SHAKE, speed = 2f))
        assertEquals(3_000_000, shown(title, LoopKind.RAINBOW))
        // Every word lights up once.
        assertEquals(5 * 450_000L, shown(title.copy(text = "One by one\nthey shine"), LoopKind.HIGHLIGHT))
        assertEquals(2 * 450_000L, shown(title.copy(text = "One"), LoopKind.HIGHLIGHT))
    }

    @Test
    fun `animations in and out share an overlay too short for both`() {
        val both = Motion(enter = Animation(AnimationKind.FADE, 3 * SEC), exit = Animation(AnimationKind.FADE, SEC))
        assertEquals(3 * SEC to SEC, OverlayMotion.fittedLengths(both, 4 * SEC))
        assertEquals(1_500_000L to 500_000L, OverlayMotion.fittedLengths(both, 2 * SEC))
        assertEquals(0L to 0L, OverlayMotion.fittedLengths(Motion.NONE, 2 * SEC))

        // On a 4 s overlay, 3 s in and 3 s out become 2 s each: halfway, it has just finished coming in.
        val overlay = title.copy(
            motion = Motion(enter = Animation(AnimationKind.FADE, 3 * SEC), exit = Animation(AnimationKind.FADE, 3 * SEC)),
        )
        assertNear(1f, OverlayMotion.poseAt(overlay, 4 * SEC).opacity)
        assertTrue(OverlayMotion.poseAt(overlay, 3 * SEC).opacity < 1f)
        assertTrue(OverlayMotion.poseAt(overlay, 5 * SEC).opacity < 1f)
    }

    @Test
    fun `a loop repeats for as long as the overlay shows`() {
        val pulse = title.copy(motion = Motion(loop = LoopAnimation(LoopKind.PULSE)))
        assertNear(1f, OverlayMotion.poseAt(pulse, 2 * SEC).transform.scale)
        assertNear(1.08f, OverlayMotion.poseAt(pulse, 2_500_000).transform.scale)
        assertNear(1f, OverlayMotion.poseAt(pulse, 3 * SEC).transform.scale)
        assertNear(1.08f, OverlayMotion.poseAt(pulse, 4_500_000).transform.scale)

        // Twice as fast, it takes half as long.
        val fast = title.copy(motion = Motion(loop = LoopAnimation(LoopKind.PULSE, speed = 2f)))
        assertNear(1.08f, OverlayMotion.poseAt(fast, 2_250_000).transform.scale)

        val swing = title.copy(motion = Motion(loop = LoopAnimation(LoopKind.SWING)))
        assertNear(8f, OverlayMotion.poseAt(swing, 2 * SEC + 300_000).transform.rotationDegrees)
        val float = title.copy(motion = Motion(loop = LoopAnimation(LoopKind.FLOAT)))
        assertTrue(OverlayMotion.poseAt(float, 2_500_000).transform.centerY < 0.5f, "floats up first")
        val shake = title.copy(motion = Motion(loop = LoopAnimation(LoopKind.SHAKE)))
        assertTrue(OverlayMotion.poseAt(shake, 2 * SEC + 75_000).transform.centerX > 0.5f)
    }

    @Test
    fun `animations play on top of keyframes`() {
        val overlay = title.copy(
            motion = Motion(
                keyframes = listOf(key(0, 0.2f), key(2 * SEC, 0.6f)),
                enter = Animation(AnimationKind.SLIDE_RIGHT, SEC),
            ),
        )
        val start = OverlayMotion.poseAt(overlay, 2 * SEC)
        assertNear(0.2f - OverlayMotion.SLIDE_DISTANCE, start.transform.centerX)
        assertEquals(OverlayMotion.keyedAt(overlay, 3 * SEC), OverlayMotion.poseAt(overlay, 3 * SEC))
    }

    @Test
    fun `scenes draw overlays where their motion puts them, and moves start from their keyframes`() {
        val overlay = title.copy(
            motion = Motion(
                keyframes = listOf(key(0, 0.2f), key(2 * SEC, 0.6f)),
                enter = Animation(AnimationKind.SLIDE_DOWN, SEC),
            ),
        )
        val p = project(video("a", 10)).copy(overlays = listOf(overlay))
        val item = OverlayTimeline(p).sceneAt(2_500_000).items.single()
        assertNear(0.3f, item.overlay.transform.centerX)
        assertNear(0.5f, item.overlay.transform.centerY)
        assertNear(0.3f, item.pose.transform.centerX)
        assertTrue(item.pose.transform.centerY < 0.5f, "still sliding down from above")

        // Moments that look different are different scenes, so the export draws each of them.
        val timeline = OverlayTimeline(p)
        assertTrue(timeline.sceneAt(2_500_000) != timeline.sceneAt(2_600_000))

        // An overlay without motion is drawn as it is.
        val still = p.copy(overlays = listOf(title))
        val plain = OverlayTimeline(still).sceneAt(3 * SEC).items.single()
        assertSame(title, plain.overlay)
        assertEquals(OverlayPose(place), plain.pose)
    }
}
