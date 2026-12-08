package io.github.sophanitkeo.editingapp.media

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.media3.common.C
import androidx.media3.common.util.Size
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.render.MusicPlan
import io.github.sophanitkeo.editingapp.media.audio.ConstantGain
import io.github.sophanitkeo.editingapp.media.audio.MusicGain
import io.github.sophanitkeo.editingapp.media.effects.FrameDecor
import io.github.sophanitkeo.editingapp.media.effects.TimelineLayer
import io.github.sophanitkeo.editingapp.media.effects.TimelineOverlay
import io.github.sophanitkeo.editingapp.render.FramePainter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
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
    fun `bars take the background color and leave the picture alone`() {
        // A landscape picture fitted into a portrait frame: bars above and below.
        val content = NormalizedRect(0f, 0.25f, 1f, 0.75f)
        val decor = FrameDecor(content, Rgba(0xFFFF0000.toInt()), vignette = 0f)
        decor.configure(Size(100, 200))
        val bitmap = decor.getBitmap(0)
        assertEquals(100, bitmap.width)
        assertEquals(200, bitmap.height)
        assertEquals(Color.RED, bitmap.getPixel(50, 10))
        assertEquals(Color.RED, bitmap.getPixel(50, 190))
        assertEquals(Color.TRANSPARENT, bitmap.getPixel(50, 100))
        // Drawn once for the whole clip.
        assertSame(bitmap, decor.getBitmap(5 * sec))
    }

    @Test
    fun `the decor draws again when its vignette changes`() {
        var strength = 0f
        val decor = FrameDecor(NormalizedRect.FULL, Rgba.BLACK) { strength }
        decor.configure(Size(100, 100))
        // No bars and no vignette: nothing worth a frame-sized picture.
        assertEquals(1, decor.getBitmap(0).width)

        strength = 1f
        val strong = Color.alpha(decor.getBitmap(0).getPixel(1, 1))
        strength = 0.3f
        val bitmap = decor.getBitmap(33_333)
        assertEquals(100, bitmap.width)
        assertTrue(Color.alpha(bitmap.getPixel(1, 1)) in 1 until strong)
        assertEquals(0, Color.alpha(bitmap.getPixel(50, 50)))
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
