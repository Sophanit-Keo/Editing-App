package io.github.sophanitkeo.editingapp.core.render

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.assertRectEquals
import io.github.sophanitkeo.editingapp.core.look.LookMatrix
import io.github.sophanitkeo.editingapp.core.model.Adjustments
import io.github.sophanitkeo.editingapp.core.model.ClipKeyframes
import io.github.sophanitkeo.editingapp.core.model.Easing
import io.github.sophanitkeo.editingapp.core.model.FilterId
import io.github.sophanitkeo.editingapp.core.model.FitMode
import io.github.sophanitkeo.editingapp.core.model.Framing
import io.github.sophanitkeo.editingapp.core.model.Key
import io.github.sophanitkeo.editingapp.core.model.Look
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.Size
import io.github.sophanitkeo.editingapp.core.video
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ClipMotionTest {
    private val clip = video("a", 10).copy(trimStartUs = 2 * SEC, speed = 2f)

    private fun framed(vararg keys: Key<Framing>) = clip.copy(keyframes = ClipKeyframes(framing = keys.toList()))

    private fun assertFramingEquals(expected: Framing, actual: Framing) {
        assertEquals(expected.zoom, actual.zoom, 1e-4f, "zoom of $actual")
        assertEquals(expected.focusX, actual.focusX, 1e-4f, "focusX of $actual")
        assertEquals(expected.focusY, actual.focusY, 1e-4f, "focusY of $actual")
    }

    @Test
    fun `a clip shows its source from its trim, at its speed`() {
        assertEquals(2 * SEC, ClipMotion.sourceUs(clip, 0))
        assertEquals(5 * SEC, ClipMotion.sourceUs(clip, 1_500_000))
        assertEquals(1_500_000, ClipMotion.offsetUs(clip, 5 * SEC))
    }

    @Test
    fun `without keyframes the clip's own settings hold`() {
        val set = clip.copy(framing = Framing(2f, 0.3f, 0.6f), look = Look(FilterId.VIVID), volume = 0.4f)
        assertEquals(Framing(2f, 0.3f, 0.6f), ClipMotion.framingAt(set, 5 * SEC))
        assertEquals(Look(FilterId.VIVID), ClipMotion.lookAt(set, 5 * SEC))
        assertEquals(0.4f, ClipMotion.volumeAt(set, 5 * SEC))
    }

    @Test
    fun `framing goes from keyframe to keyframe as each eases, holding the first and the last`() {
        val keyed = framed(
            Key(4 * SEC, Framing(1f, 0.5f, 0.5f), Easing.LINEAR),
            Key(6 * SEC, Framing(2f, 0.7f, 0.3f), Easing.SMOOTH),
            Key(8 * SEC, Framing(3f, 0.5f, 0.5f)),
        )
        assertFramingEquals(Framing(1f, 0.5f, 0.5f), ClipMotion.framingAt(keyed, 3 * SEC))
        assertFramingEquals(Framing(1.5f, 0.6f, 0.4f), ClipMotion.framingAt(keyed, 5 * SEC))
        // A quarter of the way through a smooth stretch is only 1/16 of the way there.
        assertFramingEquals(Framing(2.0625f, 0.6875f, 0.3125f), ClipMotion.framingAt(keyed, 6_500_000))
        assertFramingEquals(Framing(3f, 0.5f, 0.5f), ClipMotion.framingAt(keyed, 9 * SEC))
    }

    @Test
    fun `looks with one filter blend their settings, and different filters meet halfway`() {
        val dim = Look(FilterId.VIVID, 0.2f, Adjustments(brightness = -0.4f, vignette = 0f))
        val bright = Look(FilterId.VIVID, 1f, Adjustments(brightness = 0.4f, vignette = 0.8f))
        val blend = ClipMotion.lerp(dim, bright, 0.5f)
        assertEquals(FilterId.VIVID, blend.filter)
        assertEquals(0.6f, blend.filterIntensity, 1e-6f)
        assertEquals(0f, blend.adjustments.brightness, 1e-6f)
        assertEquals(0.4f, blend.adjustments.vignette, 1e-6f)
        val mono = bright.copy(filter = FilterId.MONO_GRIT)
        assertEquals(FilterId.VIVID, ClipMotion.lerp(dim, mono, 0.4f).filter)
        assertEquals(0.2f, ClipMotion.lerp(dim, mono, 0.4f).filterIntensity)
        val nearMono = ClipMotion.lerp(dim, mono, 0.6f)
        assertEquals(FilterId.MONO_GRIT, nearMono.filter)
        assertEquals(1f, nearMono.filterIntensity)
        assertEquals(0.08f, nearMono.adjustments.brightness, 1e-6f)
        assertEquals(0.48f, nearMono.adjustments.vignette, 1e-6f)
    }

    @Test
    fun `the look track cross-fades the colors of different filters and blends looks of one filter`() {
        val vivid = Look(FilterId.VIVID)
        val mono = Look(FilterId.MONO_GRIT, adjustments = Adjustments(vignette = 1f))
        val track = LookTrack(listOf(Key(2 * SEC, vivid, Easing.LINEAR), Key(4 * SEC, mono)))
        val halfway = LookMatrix.forLook(vivid).lerp(LookMatrix.forLook(mono), 0.5f)
        assertTrue(halfway.approxEquals(track.colorsAt(3 * SEC)))
        assertTrue(LookMatrix.forLook(vivid).approxEquals(track.colorsAt(SEC)))
        assertTrue(LookMatrix.forLook(mono).approxEquals(track.colorsAt(5 * SEC)))
        assertEquals(0.5f, track.vignetteAt(3 * SEC), 1e-5f)

        val softer = vivid.copy(filterIntensity = 0f)
        val sameFilter = LookTrack(listOf(Key(2 * SEC, vivid, Easing.LINEAR), Key(4 * SEC, softer)))
        assertTrue(LookMatrix.forLook(vivid.copy(filterIntensity = 0.5f)).approxEquals(sameFilter.colorsAt(3 * SEC)))
        assertFailsWith<IllegalArgumentException> { LookTrack(emptyList()) }
    }

    @Test
    fun `the volume track gives what the keyframes say, times the level, read in any order`() {
        val keys = listOf(
            Key(2 * SEC, 1f, Easing.LINEAR),
            Key(3 * SEC, 0.2f, Easing.EASE_IN),
            Key(5 * SEC, 0.8f, Easing.HOLD),
            Key(6 * SEC, 0f),
        )
        val keyed = clip.copy(keyframes = ClipKeyframes(volume = keys))
        val track = VolumeTrack(keys.shuffled(Random(1)), level = 0.5f)
        val forward = (0..80).map { it * 100_000L }
        val random = forward.shuffled(Random(2))
        (forward + forward.reversed() + random).forEach { atUs ->
            assertEquals(ClipMotion.volumeAt(keyed, atUs) * 0.5f, track.at(atUs), 1e-5f, "at $atUs")
        }
        assertEquals(0.3f, track.at(2_500_000), 1e-5f)
        // Held until the next keyframe.
        assertEquals(0.4f, track.at(5_900_000), 1e-5f)
        assertEquals(false, track.isUnity)
        assertEquals(true, VolumeTrack(listOf(Key(0, 1f))).isUnity)
    }

    @Test
    fun `a picture's fitted size depends on its shape, the frame's and the fit`() {
        val landscape = Size(1920, 1080)
        val portrait = Size(1080, 1920)
        val (fillWidth, fillHeight) = FramingMath.fittedSize(landscape, portrait, FitMode.FILL)
        assertEquals(3.1605f, fillWidth, 1e-3f)
        assertEquals(1f, fillHeight)
        val (fitWidth, fitHeight) = FramingMath.fittedSize(landscape, portrait, FitMode.FIT)
        assertEquals(1f, fitWidth)
        assertEquals(0.3164f, fitHeight, 1e-3f)
        assertEquals(1f to 1f, FramingMath.fittedSize(Size(0, 0), portrait, FitMode.FIT))
    }

    @Test
    fun `framing keeps a picture that covers the frame covering it, and one smaller than it in the middle`() {
        // A square picture in a square frame, twice as large: the middle can go a quarter of the way in, no further.
        assertEquals(Framing(2f, 0.25f, 0.75f), FramingMath.clamped(Framing(2f, 0f, 1f), 1f, 1f))
        assertEquals(Framing(1f, 0.5f, 0.5f), FramingMath.clamped(Framing(1f, 0.2f, 0.9f), 1f, 1f))
        assertEquals(Framing(5f, 0.5f, 0.5f), FramingMath.clamped(Framing(9f, 0.5f, 0.5f), 1f, 1f))
        assertEquals(Framing(1f, 0.5f, 0.5f), FramingMath.clamped(Framing(Float.NaN, Float.NaN, 0.5f), 1f, 1f))
        // Fitted with bars above and below: across, it moves within its overflow; down, it stays in the middle until
        // it's taller than the frame.
        assertEquals(Framing(1.5f, 1f / 3f, 0.5f), FramingMath.clamped(Framing(1.5f, 0f, 0f), 1f, 0.5f))
        assertEquals(Framing(4f, 0.5f, 0.25f), FramingMath.clamped(Framing(4f, 0.5f, 0f), 1f, 0.5f))
        val unchanged = Framing(2f, 0.4f, 0.6f)
        assertSame(unchanged, FramingMath.clamped(unchanged, 1f, 1f))
    }

    @Test
    fun `where the framed picture lands, and what of the frame it covers`() {
        val placed = FramingMath.placed(Framing(2f, 0.25f, 0.5f), 1f, 1f)
        assertEquals(0f, placed.left, 1e-6f)
        assertEquals(2f, placed.right, 1e-6f)
        assertEquals(-0.5f, placed.top, 1e-6f)
        assertRectEquals(NormalizedRect.FULL, FramingMath.covered(Framing(2f, 0.25f, 0.5f), 1f, 1f))
        // Fitted with bars, a little larger: still bars, narrower ones.
        assertRectEquals(NormalizedRect(0f, 0.125f, 1f, 0.875f), FramingMath.covered(Framing(1.5f, 0.5f, 0.5f), 1f, 0.5f))
    }

    @Test
    fun `dragging moves the picture with the finger, as far as the limits allow`() {
        val start = Framing(2f, 0.5f, 0.5f)
        // A tenth of the frame to the right is a twentieth of a picture twice its size.
        assertFramingEquals(Framing(2f, 0.45f, 0.5f), FramingMath.dragged(start, 0.1f, 0f, 1f, 1f))
        assertFramingEquals(Framing(2f, 0.75f, 0.25f), FramingMath.dragged(start, -3f, 3f, 1f, 1f))
    }

    @Test
    fun `pinching keeps the point between the fingers where it is`() {
        val start = Framing(1.5f, 0.5f, 0.5f)
        val pinched = FramingMath.pinched(start, 2f, 0.7f, 0.4f, 1f, 1f)
        assertEquals(3f, pinched.zoom, 1e-5f)
        // The picture point under the fingers before…
        val u = 0.5f + (0.7f - 0.5f) / 1.5f
        val v = 0.5f + (0.4f - 0.5f) / 1.5f
        // …is under them after.
        assertEquals(0.7f, 0.5f + (u - pinched.focusX) * 3f, 1e-5f)
        assertEquals(0.4f, 0.5f + (v - pinched.focusY) * 3f, 1e-5f)
        assertEquals(Framing.MIN_ZOOM, FramingMath.pinched(start, 0.1f, 0.7f, 0.4f, 1f, 1f).zoom)
    }
}
