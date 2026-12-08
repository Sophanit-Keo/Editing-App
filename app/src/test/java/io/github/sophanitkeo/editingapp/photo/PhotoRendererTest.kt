package io.github.sophanitkeo.editingapp.photo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sophanitkeo.editingapp.core.look.LookMatrix
import io.github.sophanitkeo.editingapp.core.model.Adjustments
import io.github.sophanitkeo.editingapp.core.model.CropAspect
import io.github.sophanitkeo.editingapp.core.model.FilterId
import io.github.sophanitkeo.editingapp.core.model.FocusEffect
import io.github.sophanitkeo.editingapp.core.model.FocusMode
import io.github.sophanitkeo.editingapp.core.model.Look
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.photo.PhotoEdits
import io.github.sophanitkeo.editingapp.core.photo.PhotoGeometry
import io.github.sophanitkeo.editingapp.core.photo.PhotoTemplate
import io.github.sophanitkeo.editingapp.core.photo.PhotoTemplates
import io.github.sophanitkeo.editingapp.core.photo.TemplateWords
import io.github.sophanitkeo.editingapp.render.OverlayFonts
import io.github.sophanitkeo.editingapp.render.OverlayRenderer
import io.github.sophanitkeo.editingapp.render.OverlayStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class PhotoRendererTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val renderer = PhotoRenderer(OverlayRenderer(OverlayFonts(context), OverlayStrings.from(context.resources), Locale.US))

    private val red = Color.rgb(220, 40, 40)
    private val green = Color.rgb(40, 200, 60)
    private val blue = Color.rgb(40, 60, 220)
    private val white = Color.rgb(240, 240, 240)

    /** A 40×30 photo in four colors: red, green / blue, white. */
    private val quarters = DecodedPhoto(
        createBitmap(40, 30).apply {
            Canvas(this).apply {
                fun fill(left: Float, top: Float, color: Int) = drawRect(left, top, left + 20f, top + 15f, Paint().apply { this.color = color })
                fill(0f, 0f, red)
                fill(20f, 0f, green)
                fill(0f, 15f, blue)
                fill(20f, 15f, white)
            }
        },
        NormalizedRect.FULL,
    )

    private fun project(width: Int = 40, height: Int = 30) = PhotoProject(
        id = "p",
        name = "Photo",
        createdAtEpochMs = 0,
        updatedAtEpochMs = 0,
        sourceUri = "content://photo",
        sourceWidth = width,
        sourceHeight = height,
    )

    private fun assertColor(expected: Int, actual: Int, tolerance: Int = 3) {
        val close = listOf(Color::red, Color::green, Color::blue).all { channel -> abs(channel(expected) - channel(actual)) <= tolerance }
        assertTrue("expected #%08X but was #%08X".format(expected, actual), close)
    }

    @Test
    fun `turned, mirrored and cropped as shown`() {
        val plain = renderer.render(project(), quarters, 40, 30)
        assertColor(red, plain.getPixel(5, 5))
        assertColor(white, plain.getPixel(35, 25))

        // A quarter turn clockwise: the top-left (red) quarter goes to the top right.
        val turned = PhotoEdits.rotateClockwise(project())
        val upright = renderer.render(turned, quarters, 30, 40)
        assertColor(red, upright.getPixel(25, 5))
        assertColor(blue, upright.getPixel(5, 5))
        assertColor(white, upright.getPixel(5, 35))

        // Then mirrored: red is back on the left.
        val mirrored = renderer.render(PhotoEdits.flipHorizontally(turned), quarters, 30, 40)
        assertColor(red, mirrored.getPixel(5, 5))
        assertColor(green, mirrored.getPixel(5, 35))

        // Cropped to the shown photo's bottom half, drawn twice as big.
        val cropped = PhotoEdits.setCropRect(turned, NormalizedRect(0f, 0.5f, 1f, 1f))
        val bottom = renderer.render(cropped, quarters, 60, 40)
        assertColor(white, bottom.getPixel(10, 20))
        assertColor(green, bottom.getPixel(50, 20))
    }

    @Test
    fun `a decoded part of the photo lands where it belongs`() {
        // Only the right half of the photo was decoded (green over white), at its full size.
        val right = DecodedPhoto(Bitmap.createBitmap(quarters.bitmap, 20, 0, 20, 30), NormalizedRect(0.5f, 0f, 1f, 1f))
        val cropped = PhotoEdits.setCropRect(project(), NormalizedRect(0.5f, 0f, 1f, 1f))
        val output = renderer.render(cropped, right, 20, 30)
        assertColor(green, output.getPixel(10, 5))
        assertColor(white, output.getPixel(10, 25))
    }

    @Test
    fun `the look colors the photo as the preview does`() {
        val look = Look(filter = FilterId.MONO_GRIT, adjustments = Adjustments(brightness = 0.2f))
        val output = renderer.render(project().copy(look = look), quarters, 40, 30)
        val matrix = LookMatrix.forLook(look)
        assertColor(matrix.apply(red), output.getPixel(5, 5), tolerance = 1)
        assertColor(matrix.apply(white), output.getPixel(35, 25), tolerance = 1)
    }

    @Test
    fun `a vignette darkens the corners, not the middle`() {
        val gray = DecodedPhoto(createBitmap(40, 40).apply { eraseColor(Color.GRAY) }, NormalizedRect.FULL)
        val output = renderer.render(project(40, 40).copy(look = Look(adjustments = Adjustments(vignette = 1f))), gray, 40, 40)
        assertColor(Color.GRAY, output.getPixel(20, 20))
        assertTrue(Color.red(output.getPixel(0, 0)) < Color.red(Color.GRAY) / 2)
    }

    /** A mask of the left half of the photo: the athlete stands there. */
    private fun leftHalfMask(width: Int, height: Int): Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ALPHA_8).apply {
        Canvas(this).drawRect(0f, 0f, width / 2f, height.toFloat(), Paint().apply { color = Color.BLACK })
    }

    @Test
    fun `a spotlight darkens and fades everything but the athlete`() {
        val focus = FocusEffect(FocusMode.SPOTLIGHT, strength = 1f)
        // The mask is smaller than the photo, as masks are: it's scaled to fit.
        val output = renderer.render(project().copy(focus = focus), quarters, 40, 30, mask = leftHalfMask(20, 15))
        assertColor(red, output.getPixel(5, 5))
        assertColor(blue, output.getPixel(5, 25))
        val spotlight = FocusPainter.spotlight(1f)
        assertColor(spotlight.apply(green), output.getPixel(35, 5), tolerance = 1)
        assertColor(spotlight.apply(white), output.getPixel(35, 25), tolerance = 1)

        // Without a mask there's no telling where the athlete is: nothing changes.
        val unmasked = renderer.render(project().copy(focus = focus), quarters, 40, 30)
        assertColor(green, unmasked.getPixel(35, 5))
    }

    @Test
    fun `a blurred background doesn't take on the athlete's colors`() {
        // A dark athlete on the left half of a white photo, decoded from a JPEG: without alpha.
        val photo = DecodedPhoto(
            createBitmap(200, 100).apply {
                eraseColor(Color.WHITE)
                Canvas(this).drawRect(0f, 0f, 100f, 100f, Paint().apply { color = Color.BLACK })
                setHasAlpha(false)
            },
            NormalizedRect.FULL,
        )
        val focus = FocusEffect(FocusMode.BLUR_BACKGROUND, strength = 1f)
        val exported = renderer.render(project(200, 100).copy(focus = focus), photo, 200, 100, mask = leftHalfMask(200, 100))
        val previewed = FocusPainter.focused(photo, leftHalfMask(200, 100), focus).bitmap
        for (output in listOf(exported, previewed)) {
            // Right next to the athlete, the background is as white as ever, and the athlete as dark.
            assertColor(Color.WHITE, output.getPixel(101, 50), tolerance = 4)
            assertColor(Color.BLACK, output.getPixel(98, 50))
            assertEquals(0xFF, Color.alpha(output.getPixel(150, 50)))
        }
        assertTrue(!previewed.hasAlpha())
    }

    @Test
    fun `the preview's focused copy maps the mask onto the part of the photo it holds`() {
        val spotlight = FocusPainter.spotlight(1f)
        val focus = FocusEffect(FocusMode.SPOTLIGHT, strength = 1f)
        val whole = FocusPainter.focused(quarters, leftHalfMask(20, 15), focus)
        assertColor(red, whole.bitmap.getPixel(5, 5))
        assertColor(spotlight.apply(green), whole.bitmap.getPixel(35, 5), tolerance = 1)
        // The photo it was made from is left as it was.
        assertColor(green, quarters.bitmap.getPixel(35, 5))

        // Only the right half of the photo was decoded, at 20×30: the athlete, on the left, isn't in it.
        val rightHalf = DecodedPhoto(
            Bitmap.createBitmap(quarters.bitmap, 20, 0, 20, 30),
            NormalizedRect(0.5f, 0f, 1f, 1f),
        )
        val focused = FocusPainter.focused(rightHalf, leftHalfMask(20, 15), focus)
        assertEquals(NormalizedRect(0.5f, 0f, 1f, 1f), focused.region)
        assertColor(spotlight.apply(green), focused.bitmap.getPixel(2, 5), tolerance = 1)
        assertColor(spotlight.apply(white), focused.bitmap.getPixel(17, 25), tolerance = 1)
    }

    @Test
    fun `a background blur keeps the athlete sharp`() {
        // Thin stripes, which a blur turns into an even gray.
        val stripes = DecodedPhoto(
            createBitmap(200, 100).apply {
                eraseColor(Color.BLACK)
                Canvas(this).apply { for (x in 0 until 200 step 4) drawRect(x.toFloat(), 0f, x + 2f, 100f, Paint().apply { color = Color.WHITE }) }
            },
            NormalizedRect.FULL,
        )
        val focus = FocusEffect(FocusMode.BLUR_BACKGROUND, strength = 1f)
        val output = renderer.render(project(200, 100).copy(focus = focus), stripes, 200, 100, mask = leftHalfMask(200, 100))
        // The athlete's half keeps its stripes.
        assertColor(Color.WHITE, output.getPixel(40, 50))
        assertColor(Color.BLACK, output.getPixel(42, 50))
        // The background's stripes are gone.
        listOf(150, 151, 152, 153).forEach { x ->
            assertColor(Color.rgb(128, 128, 128), output.getPixel(x, 50), tolerance = 24)
        }
    }

    private val words = TemplateWords(
        eventName = "City 10K",
        activityTitle = "Morning run",
        athleteName = "Sophea Keo",
        tagline = "No days off",
        playerA = "Keo",
        playerB = "Martínez",
    )

    /** Stand-in photo: an athlete-shaped glow on a sunny track. */
    private fun scenery(width: Int, height: Int): DecodedPhoto {
        val bitmap = createBitmap(width, height)
        val canvas = Canvas(bitmap)
        val sky = LinearGradient(
            0f,
            0f,
            0f,
            height.toFloat(),
            intArrayOf(0xFF8EC5E8.toInt(), 0xFFE9D8A6.toInt(), 0xFFB5532F.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), Paint().apply { shader = sky })
        val glow = RadialGradient(
            width / 2f,
            height * 0.45f,
            height * 0.3f,
            intArrayOf(0xCC2B2B2B.toInt(), 0x002B2B2B),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), Paint().apply { shader = glow })
        return DecodedPhoto(bitmap, NormalizedRect.FULL)
    }

    @Test
    fun templates() {
        val tall = 400 to 500
        val wide = 400 to 225
        val sheet = createBitmap(tall.first * 4, tall.second + wide.second)
        val canvas = Canvas(sheet)
        val sports = mapOf(
            PhotoTemplate.RACE_RESULT to Sport.RUNNING,
            PhotoTemplate.ACTIVITY_STATS to Sport.CYCLING,
            PhotoTemplate.MATCH_RESULT to Sport.TENNIS,
            PhotoTemplate.ATHLETE_SPOTLIGHT to Sport.RUNNING,
        )
        PhotoTemplate.entries.forEachIndexed { column, template ->
            listOf(tall, wide).forEachIndexed { row, (width, height) ->
                val photo = project(width * 4, height * 4).copy(sport = sports.getValue(template))
                var next = 0
                val overlays = PhotoTemplates.overlays(
                    template,
                    photo.sport,
                    PhotoGeometry.shownAspect(photo),
                    UnitSystem.METRIC,
                    words,
                ) { "o${next++}" }
                val image = renderer.render(photo.copy(overlays = overlays), scenery(width, height), width, height, placeholders = true)
                canvas.drawBitmap(image, (column * tall.first).toFloat(), (row * tall.second).toFloat(), null)
            }
        }
        sheet.captureRoboImage("src/test/screenshots/photo_templates.png")
    }

    @Test
    fun `cropping to a ratio keeps the photo's shape`() {
        val square = PhotoEdits.setCropAspect(project(4000, 3000), CropAspect.RATIO_1_1)
        val size = PhotoGeometry.exportSize(square)
        assertEquals(size.width, size.height)
    }
}
