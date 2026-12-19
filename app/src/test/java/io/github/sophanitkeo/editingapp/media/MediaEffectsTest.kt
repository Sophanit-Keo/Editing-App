package io.github.sophanitkeo.editingapp.media

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.media3.common.C
import androidx.media3.common.util.Size
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.model.Easing
import io.github.sophanitkeo.editingapp.core.model.Key
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.render.ClipMotion
import io.github.sophanitkeo.editingapp.core.render.MusicPlan
import io.github.sophanitkeo.editingapp.core.render.VolumeTrack
import io.github.sophanitkeo.editingapp.media.audio.ConstantGain
import io.github.sophanitkeo.editingapp.media.audio.KeyedGain
import io.github.sophanitkeo.editingapp.media.audio.MusicGain
import io.github.sophanitkeo.editingapp.media.effects.TimelineLayer
import io.github.sophanitkeo.editingapp.media.effects.TimelineOverlay
import io.github.sophanitkeo.editingapp.render.FramePainter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MediaEffectsTest {
    private val rate = 48_000
    private val sec = 1_000_000L

    @Test
    fun `a clip's volume applies to every sample`() {
        val half = ConstantGain(0.5f)
        assertEquals(0.5f, half.getGainFactorAtSamplePosition(12_345, rate))
        assertEquals(C.TIME_UNSET, half.isUnityUntil(0, rate))
        assertEquals(C.TIME_END_OF_SOURCE, ConstantGain(1f).isUnityUntil(0, rate))
    }

    @Test
    fun `a clip's volume follows its keyframes, at the moments of its source they're at`() {
        // From 2 s of its file at half speed: silent at 2 s of the file, full from 6 s, so full 8 s in.
        val track = VolumeTrack(listOf(Key(2 * sec, 0f, Easing.LINEAR), Key(6 * sec, 1f)))
        val gain = KeyedGain(track) { ClipMotion.sourceUs(clipStartUs = 2 * sec, speed = 0.5f, offsetUs = it) }
        assertEquals(0f, gain.getGainFactorAtSamplePosition(0, rate))
        // 2 s in shows 3 s of the file: a quarter of the way up.
        assertEquals(0.25f, gain.getGainFactorAtSamplePosition(2L * rate, rate), 1e-4f)
        assertEquals(0.5f, gain.getGainFactorAtSamplePosition(4L * rate, rate), 1e-4f)
        assertEquals(1f, gain.getGainFactorAtSamplePosition(9L * rate, rate))
        // Back to the start, as after a seek.
        assertEquals(0.25f, gain.getGainFactorAtSamplePosition(2L * rate, rate), 1e-4f)
        assertEquals(C.TIME_UNSET, gain.isUnityUntil(0, rate))
        val full = KeyedGain(VolumeTrack(listOf(Key(0, 1f), Key(sec, 1f)))) { it }
        assertEquals(C.TIME_END_OF_SOURCE, full.isUnityUntil(0, rate))
    }

    @Test
    fun `music fades follow the timeline, not the piece`() {
        // 20 s of timeline with a 2 s fade-out, played as a 12 s piece and an 8 s piece.
        val music = MusicPlan("u", 12 * sec, 0, 1f, 0, 2 * sec, true, 20 * sec)
        val second = MusicGain(music, pieceTimelineStartUs = 12 * sec)
        // 7 s into the second piece is 19 s into the timeline: halfway through the fade.
        assertEquals(0.5f, second.getGainFactorAtSamplePosition(7L * rate, rate), 1e-4f)
        assertEquals(1f, second.getGainFactorAtSamplePosition(0, rate))
        // Full volume until the fade starts at 18 s, which is 6 s into the piece.
        val unityEnd = second.isUnityUntil(0, rate)
        assertTrue(unityEnd in (6L * rate)..(6L * rate + 1))
        assertEquals(C.TIME_UNSET, second.isUnityUntil(7L * rate, rate))
    }

    @Test
    fun `full volume to the end needs no processing`() {
        val music = MusicPlan("u", 60 * sec, 0, 1f, 0, 0, true, 20 * sec)
        assertEquals(C.TIME_END_OF_SOURCE, MusicGain(music, 0).isUnityUntil(0, rate))
    }

    @Test
    fun `the vignette darkens corners and not the middle`() {
        val bitmap = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        FramePainter.paint(Canvas(bitmap), 200, 200, NormalizedRect.FULL, Rgba.BLACK, vignette = 1f)
        assertEquals(0, Color.alpha(bitmap.getPixel(100, 100)))
        assertTrue(Color.alpha(bitmap.getPixel(2, 2)) > 180)
    }

    @Test
    fun `the timeline overlay redraws only when the picture changes`() {
        val drawnAt = mutableListOf<Long>()
        val layer = object : TimelineLayer {
            // A clock that changes every second.
            override fun frameKey(timelineUs: Long): Any = timelineUs / sec

            override fun draw(canvas: Canvas, timelineUs: Long) {
                drawnAt += timelineUs
                canvas.drawRect(0f, 0f, 10f, 10f, Paint().apply { color = Color.WHITE })
            }
        }
        val overlay = TimelineOverlay(layer)
        overlay.configure(Size(64, 36))
        val frames = listOf(0L, 33_333L, 66_666L, 1_000_000L, 1_033_333L, 2_500_000L)
        val bitmaps = frames.map { overlay.getBitmap(it) }
        assertEquals(listOf(0L, 1_000_000L, 2_500_000L), drawnAt)
        assertTrue(bitmaps.all { it.width == 64 && it.height == 36 })
        assertEquals(Color.WHITE, bitmaps.last().getPixel(5, 5))
        assertEquals(Color.TRANSPARENT, bitmaps.last().getPixel(30, 30))
    }
}
