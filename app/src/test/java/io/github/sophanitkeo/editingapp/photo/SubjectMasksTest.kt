package io.github.sophanitkeo.editingapp.photo

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.nio.FloatBuffer

/** Preparing photos for ML Kit's subject segmentation, and reading its answer. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class SubjectMasksTest {

    private fun confidences(vararg values: Float): FloatBuffer = FloatBuffer.wrap(values)

    @Test
    fun `confidences become a mask, row by row`() {
        // 3 wide, so rows may be padded in the bitmap.
        val buffer = confidences(
            0f, 0.5f, 1f,
            1f, 1f, 0.25f,
        )
        buffer.position(4)
        val mask = checkNotNull(SubjectMasks.fromConfidences(buffer, 3, 2))
        assertEquals(Bitmap.Config.ALPHA_8, mask.config)
        assertEquals(listOf(0, 128, 255, 255, 255, 64), (0 until 6).map { Color.alpha(mask.getPixel(it % 3, it / 3)) })
        // The segmenter's buffer is read from its start, and left where it was.
        assertEquals(4, buffer.position())
    }

    @Test
    fun `a speck is no subject, and a short answer no mask`() {
        val speck = FloatArray(100 * 100).also { it[5_050] = 1f }
        assertNull(SubjectMasks.fromConfidences(FloatBuffer.wrap(speck), 100, 100))
        val athlete = FloatArray(100 * 100).also { it.fill(0.9f, fromIndex = 0, toIndex = 30) }
        assertNotNull(SubjectMasks.fromConfidences(FloatBuffer.wrap(athlete), 100, 100))

        assertNull(SubjectMasks.fromConfidences(confidences(1f, 1f, 1f), 2, 2))
        assertNull(SubjectMasks.fromConfidences(confidences(), 0, 0))
    }

    @Test
    fun `photos are sized for the segmenter`() {
        fun inputFor(width: Int, height: Int, config: Bitmap.Config = Bitmap.Config.ARGB_8888): Bitmap {
            val input = SubjectMasks.modelInput(Bitmap.createBitmap(width, height, config))
            assertEquals(Bitmap.Config.ARGB_8888, input.config)
            return input
        }
        // Big photos shrink to the most the segmenter needs.
        inputFor(2000, 1500).let { assertEquals(listOf(1280, 960), listOf(it.width, it.height)) }
        // A panorama keeps enough of its short edge to be accurate.
        inputFor(2600, 1000).let { assertEquals(listOf(1331, 512), listOf(it.width, it.height)) }
        // Small photos aren't scaled up; the right kind is used as it is.
        val small = Bitmap.createBitmap(600, 400, Bitmap.Config.ARGB_8888)
        assertSame(small, SubjectMasks.modelInput(small))
        inputFor(300, 200, Bitmap.Config.RGB_565).let { assertEquals(listOf(300, 200), listOf(it.width, it.height)) }
    }
}
