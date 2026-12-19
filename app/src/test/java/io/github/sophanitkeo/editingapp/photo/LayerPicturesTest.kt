package io.github.sophanitkeo.editingapp.photo

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sophanitkeo.editingapp.core.model.ImageOverlay
import io.github.sophanitkeo.editingapp.core.model.ImageShape
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.photo.ImageLayers
import io.github.sophanitkeo.editingapp.feature.photoeditor.SamplePhoto
import io.github.sophanitkeo.editingapp.render.LayerPicture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class LayerPicturesTest {
    private val red = Color.rgb(220, 40, 40)
    private val blue = Color.rgb(40, 60, 220)
    private val green = Color.rgb(40, 200, 60)

    /** A 400×300 photo, red on the left half and blue on the right. */
    private val halves = DecodedPhoto(
        createBitmap(400, 300).apply {
            Canvas(this).apply {
                drawColor(blue)
                drawRect(0f, 0f, 200f, 300f, Paint().apply { color = red })
            }
        },
        NormalizedRect.FULL,
    )

    private val layer = ImageLayers.create("l", "content://photos/1", 400, 300)

    private fun assertColor(expected: Int, actual: Int, tolerance: Int = 6) {
        val close = Color.alpha(actual) == 255 &&
            listOf(Color::red, Color::green, Color::blue).all { channel -> abs(channel(expected) - channel(actual)) <= tolerance }
        assertTrue("expected #%08X but was #%08X".format(expected, actual), close)
    }

    private fun alphaAt(picture: LayerPicture, x: Float, y: Float): Int = Color.alpha(picture.bitmap.getPixel(x.toInt(), y.toInt()))

    @Test
    fun `a plain layer is its photo, scaled so its long edge is as asked`() {
        val picture = LayerPictures.draw(layer, halves, mask = null, longEdge = 200)

        // 200×150, with a pixel of room all around.
        assertEquals(RectF(1f, 1f, 201f, 151f), picture.frame)
        assertEquals(202 to 152, picture.bitmap.width to picture.bitmap.height)
        assertColor(red, picture.bitmap.getPixel(50, 75))
        assertColor(blue, picture.bitmap.getPixel(150, 75))
        assertEquals(0, alphaAt(picture, 0f, 0f))
    }

    @Test
    fun `a border goes around the photo, inside the frame's long edge`() {
        // The border is 5% of the photo's short edge: 15 of its pixels, so the frame is 430×330 of them.
        val framed = layer.copy(border = 0.05f, borderColor = Rgba.WHITE)
        val picture = LayerPictures.draw(framed, halves, mask = null, longEdge = 215)

        // Half size: 200×150 inside a border 7.5 wide.
        assertEquals(RectF(1f, 1f, 216f, 166f), picture.frame)
        assertColor(Color.WHITE, picture.bitmap.getPixel(4, 80))
        assertColor(Color.WHITE, picture.bitmap.getPixel(100, 163))
        assertColor(red, picture.bitmap.getPixel(50, 80))
        assertColor(blue, picture.bitmap.getPixel(150, 80))
    }

    @Test
    fun `rounded and round frames leave their corners clear`() {
        val rounded = LayerPictures.draw(layer.copy(shape = ImageShape.ROUNDED), halves, mask = null, longEdge = 200)
        assertTrue(alphaAt(rounded, 2f, 2f) < 40)
        assertColor(red, rounded.bitmap.getPixel(20, 75))

        // A circle shows the photo's middle square: red on its left, blue on its right.
        val circle = ImageLayers.setShape(layer.copy(border = 0.04f, borderColor = Rgba.VOLT), ImageShape.CIRCLE)
        val round = LayerPictures.draw(circle, halves, mask = null, longEdge = 200)
        // The photo inside is whole pixels: the frame is within a pixel of what was asked.
        assertEquals(200f, round.frame.width(), 0.5f)
        assertEquals(round.frame.width(), round.frame.height(), 0.01f)
        assertTrue(alphaAt(round, round.frame.left + 8f, round.frame.top + 8f) < 40)
        val middle = round.frame.centerY()
        assertColor(Rgba.VOLT.argb, round.bitmap.getPixel((round.frame.left + 3f).toInt(), middle.toInt()))
        assertColor(red, round.bitmap.getPixel((round.frame.centerX() - 40f).toInt(), middle.toInt()))
        assertColor(blue, round.bitmap.getPixel((round.frame.centerX() + 40f).toInt(), middle.toInt()))
    }

    @Test
    fun `a cut-out keeps only the person, outlined`() {
        val photo = DecodedPhoto(createBitmap(400, 300).apply { eraseColor(green) }, NormalizedRect.FULL)
        // The person stands from (150, 50) to (250, 250).
        val mask = createBitmap(400, 300, Bitmap.Config.ALPHA_8).apply {
            Canvas(this).drawRect(150f, 50f, 250f, 250f, Paint().apply { color = Color.BLACK })
        }
        val person = checkNotNull(LayerPictures.personBounds(mask))
        val cut = ImageLayers.setCutOut(layer.copy(border = 0.05f, borderColor = Rgba.WHITE), person)
        val picture = LayerPictures.draw(cut, photo, mask, longEdge = 400)

        // Where things are in the picture, as it was drawn.
        val region = ImageLayers.shownRegion(cut)
        val source = ImageLayers.pictureSize(cut)
        val sourceBorder = ImageLayers.borderPixels(cut, source)
        val scale = 400f / max(source.width + 2 * sourceBorder, source.height + 2 * sourceBorder)
        val border = sourceBorder * scale
        val personLeft = picture.frame.left + border + (0.375f - region.left) * 400f * scale
        val middle = picture.frame.top + border + (0.5f - region.top) * 300f * scale

        assertColor(green, picture.bitmap.getPixel((personLeft + 6f).roundToInt(), middle.roundToInt()))
        // The outline hugs the person; past it, and in the corners, nothing.
        assertColor(Color.WHITE, picture.bitmap.getPixel((personLeft - border / 2f).roundToInt(), middle.roundToInt()))
        assertEquals(0, alphaAt(picture, personLeft - border - 4f, middle))
        assertEquals(0, alphaAt(picture, picture.frame.left + 1f, picture.frame.top + 1f))
    }

    @Test
    fun `a shadow falls below the frame, softly`() {
        val picture = LayerPictures.draw(layer.copy(shadow = true), halves, mask = null, longEdge = 200)

        // The picture has room for the shadow around its frame.
        assertEquals(200f, picture.frame.width(), 0.01f)
        assertTrue(picture.frame.left >= 7f)
        assertTrue(picture.bitmap.height >= picture.frame.bottom + 7f)
        val below = alphaAt(picture, picture.frame.centerX(), picture.frame.bottom + 2f)
        assertTrue("shadow alpha $below", below in 20..LayerPictures.SHADOW_ALPHA)
        assertEquals(0, alphaAt(picture, 1f, 1f))
        // The photo itself is as it was.
        assertColor(red, picture.bitmap.getPixel((picture.frame.left + 50f).toInt(), picture.frame.centerY().toInt()))
    }

    @Test
    fun `the person's box comes from the mask's sure part`() {
        val mask = createBitmap(100, 50, Bitmap.Config.ALPHA_8).apply {
            Canvas(this).drawRect(20f, 10f, 60f, 40f, Paint().apply { color = Color.BLACK })
        }
        val bounds = checkNotNull(LayerPictures.personBounds(mask))
        assertEquals(0.18f, bounds.left, 0.001f)
        assertEquals(0.18f, bounds.top, 0.001f)
        assertEquals(0.62f, bounds.right, 0.001f)
        assertEquals(0.82f, bounds.bottom, 0.001f)
        assertNull(LayerPictures.personBounds(createBitmap(100, 50, Bitmap.Config.ALPHA_8)))
    }

    /** Photo layers as each frame draws them, on a checkerboard that shows where they're see-through. */
    @Test
    fun screenshot() {
        val photo = SamplePhoto.runner(800, 600)
        val mask = SamplePhoto.runnerMask(800, 600)
        val runner = ImageLayers.create("r", "content://photos/runner", 800, 600)
        val person = checkNotNull(LayerPictures.personBounds(mask))
        val layers: List<ImageOverlay> = listOf(
            runner.copy(shadow = true),
            runner.copy(border = 0.04f, borderColor = Rgba.WHITE, shadow = true),
            runner.copy(shape = ImageShape.ROUNDED, border = 0.03f, borderColor = Rgba.VOLT),
            ImageLayers.setShape(runner.copy(border = 0.035f, borderColor = Rgba.WHITE, shadow = true), ImageShape.CIRCLE),
            ImageLayers.setCutOut(runner.copy(border = 0.05f, borderColor = Rgba.WHITE, shadow = true), person),
        )
        val sheet = createBitmap(1500, 340)
        val canvas = Canvas(sheet)
        val light = Paint().apply { color = Color.rgb(200, 204, 210) }
        canvas.drawColor(Color.rgb(160, 166, 176))
        for (y in 0 until 340 step 20) for (x in 0 until 1500 step 20) if ((x + y) / 20 % 2 == 0) canvas.drawRect(x.toFloat(), y.toFloat(), x + 20f, y + 20f, light)
        layers.forEachIndexed { index, layer ->
            val picture = LayerPictures.draw(layer, photo, if (layer.cutOut) mask else null, longEdge = 260)
            // Each frame centered in its own 300×340 cell.
            val left = index * 300f + 150f - picture.frame.centerX()
            val top = 170f - picture.frame.centerY()
            canvas.drawBitmap(picture.bitmap, left, top, null)
        }
        sheet.captureRoboImage("src/test/screenshots/photo_layer_frames.png")
    }
}
