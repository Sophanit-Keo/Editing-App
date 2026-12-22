package io.github.sophanitkeo.editingapp.core.render

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.model.Animation
import io.github.sophanitkeo.editingapp.core.model.AnimationKind
import io.github.sophanitkeo.editingapp.core.model.LoopAnimation
import io.github.sophanitkeo.editingapp.core.model.LoopKind
import io.github.sophanitkeo.editingapp.core.model.Motion
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TextMotionTest {
    private val letterKinds = AnimationKind.entries.filter { TextMotion.movesLetters(TextPose(it)) }
    private val wordKinds = AnimationKind.entries.filter { TextMotion.movesWords(TextPose(it)) }

    private fun letter(pose: TextPose, index: Int, count: Int = 6, x: Float = (index - 2.5f) * 0.5f): PieceChange =
        PieceChange().also { TextMotion.letter(pose, index, count, x, it) }

    private fun word(pose: TextPose, index: Int, count: Int = 3): PieceChange =
        PieceChange().also { TextMotion.word(pose, index, count, it) }

    private fun piece(pose: TextPose, index: Int, count: Int): PieceChange =
        if (pose.animation in wordKinds) word(pose, index, count) else letter(pose, index, count)

    private fun PieceChange.values() = listOf(dx, dy, scaleX, scaleY, degrees / 90f, alpha)

    @Test
    fun `there are animations for letters and for words`() {
        assertEquals(6, letterKinds.size)
        assertEquals(listOf(AnimationKind.WORDS_RISE, AnimationKind.WORDS_SLAM), wordKinds)
        assertTrue((letterKinds + wordKinds).all { it.textOnly })
        assertFalse(TextMotion.movesLetters(TextPose()) || TextMotion.movesWords(TextPose()))
    }

    @Test
    fun `letters and words start from nothing and end in place, in and out`() {
        for (kind in letterKinds + wordKinds) for (entering in listOf(true, false)) for (count in listOf(1, 2, 6, 40)) {
            for (index in 0 until count) {
                val gone = piece(TextPose(kind, progress = 0f, entering = entering), index, count)
                assertFalse(gone.isVisible, "$kind of $count: $index should be gone, was ${gone.values()}")
                val there = piece(TextPose(kind, progress = 1f, entering = entering), index, count)
                there.values().zip(PieceChange().values()).forEach { (now, still) ->
                    assertTrue(abs(now - still) < 1e-4f, "$kind of $count: $index should be in place, was ${there.values()}")
                }
            }
        }
    }

    @Test
    fun `letters and words move without jumps`() {
        for (kind in letterKinds + wordKinds) for (entering in listOf(true, false)) for (index in 0 until 6) {
            var before = piece(TextPose(kind, progress = 0f, entering = entering), index, 6)
            for (step in 1..1000) {
                val now = piece(TextPose(kind, progress = step / 1000f, entering = entering), index, 6)
                // A thousandth of the time is a thirtieth of a frame.
                now.values().zip(before.values()).forEach { (a, b) ->
                    assertTrue(abs(a - b) < 0.03f, "$kind jumps at $step for letter $index: ${before.values()} to ${now.values()}")
                }
                before = now
            }
        }
    }

    @Test
    fun `the first letter comes first and leaves first`() {
        for (kind in letterKinds + wordKinds - AnimationKind.LETTERS_SPREAD) {
            val entering = List(6) { piece(TextPose(kind, progress = 0.5f), it, 6).alpha }
            assertTrue(entering.first() > entering.last(), "$kind in: $entering")
            val leaving = List(6) { piece(TextPose(kind, progress = 0.5f, entering = false), it, 6).alpha }
            assertTrue(leaving.first() < leaving.last(), "$kind out: $leaving")
        }
        // The last one is done exactly when the animation is.
        assertTrue(TextMotion.pieceProgress(0.99f, true, 5, 6) < 1f)
        assertEquals(1f, TextMotion.pieceProgress(0.6f, true, 0, 6))
        assertEquals(0.5f, TextMotion.pieceProgress(0.5f, true, 0, 1))
    }

    @Test
    fun `rising letters come from below and go out above`() {
        assertTrue(letter(TextPose(AnimationKind.LETTERS_RISE, progress = 0.1f), 0).dy > 0f)
        assertTrue(letter(TextPose(AnimationKind.LETTERS_RISE, progress = 0.9f, entering = false), 0).dy < 0f)
        // Dropped letters come from above and fall on below.
        assertTrue(letter(TextPose(AnimationKind.LETTERS_DROP, progress = 0.1f), 0).dy < 0f)
        assertTrue(letter(TextPose(AnimationKind.LETTERS_DROP, progress = 0.9f, entering = false), 0).dy > 0f)
        // Letters come together from both sides.
        val spread = TextPose(AnimationKind.LETTERS_SPREAD, progress = 0.2f)
        assertTrue(letter(spread, 0).dx < 0f && letter(spread, 5).dx > 0f)
    }

    @Test
    fun `popping letters overshoot, and a slammed word lands before it settles`() {
        val biggest = (0..100).maxOf { letter(TextPose(AnimationKind.LETTERS_POP, progress = it / 100f), 0).scaleX }
        assertTrue(biggest > 1.05f, "was $biggest")
        val slammed = (0..100).map { word(TextPose(AnimationKind.WORDS_SLAM, progress = it / 100f), 0, 1).scaleX }
        assertTrue(slammed.first() > 2f && slammed.min() < 1f, "was $slammed")
    }

    @Test
    fun `a box comes in ahead of its letters, and is wiped with them`() {
        assertEquals(0f, TextMotion.boxAlpha(TextPose(AnimationKind.LETTERS_RISE, progress = 0f)))
        assertEquals(1f, TextMotion.boxAlpha(TextPose(AnimationKind.LETTERS_RISE, progress = 0.5f)))
        assertEquals(1f, TextMotion.boxAlpha(TextPose(AnimationKind.WIPE, progress = 0.1f)))
        assertEquals(1f, TextMotion.boxAlpha(TextPose(loop = LoopKind.WAVE)))
    }

    @Test
    fun `a wipe uncovers the text from its start, and covers it from there again`() {
        assertEquals(0f..0f, TextMotion.wiped(TextPose(AnimationKind.WIPE, progress = 0f)))
        assertEquals(0f..0.5f, TextMotion.wiped(TextPose(AnimationKind.WIPE, progress = 0.5f)))
        assertEquals(0.5f..1f, TextMotion.wiped(TextPose(AnimationKind.WIPE, progress = 0.5f, entering = false)))
        assertEquals(1f..1f, TextMotion.wiped(TextPose(AnimationKind.WIPE, progress = 0f, entering = false)))
        assertNull(TextMotion.wiped(TextPose(AnimationKind.LETTERS_POP, progress = 0.5f)))
    }

    @Test
    fun `a wave runs on through the letters without a jump between rounds`() {
        val start = letter(TextPose(loop = LoopKind.WAVE, phase = 0f), 2)
        val end = letter(TextPose(loop = LoopKind.WAVE, phase = 1f), 2)
        assertTrue(abs(start.dy - end.dy) < 1e-4f)
        // The crest reaches letters further right later.
        fun crest(x: Float) = (0 until 100).minBy { letter(TextPose(loop = LoopKind.WAVE, phase = it / 100f), 0, x = x).dy }
        assertTrue(crest(1f) > crest(0f), "at 0: ${crest(0f)}, at 1: ${crest(1f)}")
    }

    @Test
    fun `letters hop one after another`() {
        fun highest(index: Int) = (0..100).minBy { letter(TextPose(loop = LoopKind.HOP, phase = it / 100f * 0.8f), index).dy }
        assertTrue(highest(0) < highest(3) && highest(3) < highest(5))
        assertTrue(letter(TextPose(loop = LoopKind.HOP, phase = 0f), 0).isInPlace)
        assertTrue(abs(letter(TextPose(loop = LoopKind.HOP, phase = 0.8f), 5).dy) < 1e-4f)
    }

    @Test
    fun `words light up in turn, over and over`() {
        val lit = (0 until 7).map { round -> (0 until 3).single { word(TextPose(loop = LoopKind.HIGHLIGHT, round = round), it).lit } }
        assertEquals(listOf(0, 1, 2, 0, 1, 2, 0), lit)
        // The lit word grows as the one before it shrinks back.
        val turning = TextPose(loop = LoopKind.HIGHLIGHT, phase = 0.1f, round = 1)
        assertTrue(word(turning, 1).scaleX > 1f && word(turning, 0).scaleX > 1f)
        assertTrue(word(turning, 2).isInPlace)
        val turned = turning.copy(phase = 0.9f)
        assertTrue(word(turned, 0).isInPlace && word(turned, 1).scaleX > 1.05f)
    }

    @Test
    fun `a neon sign comes on, and flickers in one letter later`() {
        fun alphas(phase: Float, round: Int) = List(6) { letter(TextPose(loop = LoopKind.FLICKER, phase = phase, round = round), it).alpha }
        assertEquals(List(6) { 0f }, alphas(0f, 0))
        assertTrue(alphas(0f, 1).all { it > 0.3f }, "once on, it doesn't go out")
        val loose = alphas(0.5f, 1)
        assertEquals(5, loose.count { it == 1f }, "was $loose")
    }

    @Test
    fun `a glitch breaks the text up and leaves it whole`() {
        assertNull(TextMotion.glitch(TextPose(AnimationKind.GLITCH, progress = 1f)))
        assertNull(TextMotion.glitch(TextPose(AnimationKind.LETTERS_POP, progress = 0.5f)))
        assertEquals(0f, TextMotion.glitch(TextPose(AnimationKind.GLITCH, progress = 0f))?.alpha)
        for (pose in (1..7).map { TextPose(AnimationKind.GLITCH, progress = it / 8f) } + (0..5).map { TextPose(loop = LoopKind.GLITCH, phase = it / 24f) }) {
            val glitch = assertNotNull(TextMotion.glitch(pose))
            assertTrue(glitch.split > 0f && glitch.alpha > 0f)
            glitch.strips.forEach { assertTrue(it.top in 0f..1f && it.bottom in it.top..1f && abs(it.dx) <= 0.5f, "was $it") }
            assertEquals(glitch, TextMotion.glitch(pose), "it looks the same each time it's drawn")
        }
    }

    // Shows from 1 s to 9 s.
    private fun titled(motion: Motion) = TextOverlay(id = "t", startUs = SEC, endUs = 9 * SEC, text = "GO TEAM", motion = motion)

    private fun poseAt(motion: Motion, us: Long): TextPose? = OverlayMotion.poseAt(titled(motion), SEC + us).text

    @Test
    fun `a text in place looks the same from frame to frame`() {
        for (kind in AnimationKind.entries.filter { it.textOnly && it != AnimationKind.TYPEWRITER }) {
            val motion = Motion(enter = Animation(kind, SEC), exit = Animation(kind, SEC))
            assertEquals(TextPose(kind, 0.5f, entering = true), poseAt(motion, 500_000), "$kind")
            assertNull(poseAt(motion, SEC), "$kind")
            assertNull(poseAt(motion, 7 * SEC), "$kind")
            assertEquals(TextPose(kind, 0.5f, entering = false), poseAt(motion, 7_500_000), "$kind")
            // The whole overlay stays put: its letters do the moving.
            val overlay = titled(motion)
            assertEquals(OverlayPose(overlay.transform), OverlayMotion.poseAt(overlay, SEC + 500_000).copy(text = null))
        }
    }

    @Test
    fun `loops rest between rounds, and those in steps hold for a few frames`() {
        fun poses(kind: LoopKind, fromUs: Long, untilUs: Long): Set<TextPose?> =
            (fromUs until untilUs step 33_333).mapTo(LinkedHashSet()) { poseAt(Motion(loop = LoopAnimation(kind)), it) }

        assertEquals(setOf<TextPose?>(null), poses(LoopKind.HOP, 1_600_000, 2_000_000))
        assertEquals(setOf<TextPose?>(null), poses(LoopKind.SHIMMER, 1_440_000, 2_400_000))
        assertEquals(setOf<TextPose?>(null), poses(LoopKind.GLITCH, 500_000, 2_000_000))
        assertEquals(setOf<TextPose?>(null), poses(LoopKind.FLICKER, 700_000, 1_400_000))
        assertEquals(8, poses(LoopKind.JIGGLE, 0, SEC).size)
        assertEquals(31, poses(LoopKind.WAVE, 0, SEC).size)
        // The rounds are counted from the text's start, faster at a higher speed.
        val fast = Motion(loop = LoopAnimation(LoopKind.HIGHLIGHT, speed = 2f))
        assertEquals(4, poseAt(fast, 900_000)?.round)
    }

    @Test
    fun `an animation and a loop play together`() {
        val motion = Motion(enter = Animation(AnimationKind.LETTERS_RISE, SEC), loop = LoopAnimation(LoopKind.WAVE))
        val pose = assertNotNull(poseAt(motion, 400_000))
        assertEquals(AnimationKind.LETTERS_RISE, pose.animation)
        assertEquals(LoopKind.WAVE, pose.loop)
        assertEquals(0.25f, pose.phase)
        assertEquals(LoopKind.WAVE, assertNotNull(poseAt(motion, 2 * SEC)).loop)
        assertNull(assertNotNull(poseAt(motion, 2 * SEC)).animation)
    }
}
