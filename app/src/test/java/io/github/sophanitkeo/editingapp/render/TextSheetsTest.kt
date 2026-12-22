package io.github.sophanitkeo.editingapp.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sophanitkeo.editingapp.core.model.Animation
import io.github.sophanitkeo.editingapp.core.model.AnimationKind
import io.github.sophanitkeo.editingapp.core.model.FontId
import io.github.sophanitkeo.editingapp.core.model.LoopAnimation
import io.github.sophanitkeo.editingapp.core.model.LoopKind
import io.github.sophanitkeo.editingapp.core.model.Motion
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.TextStyle
import io.github.sophanitkeo.editingapp.core.render.OverlayMotion
import io.github.sophanitkeo.editingapp.core.render.OverlayPose
import io.github.sophanitkeo.editingapp.core.render.OverlayScene
import io.github.sophanitkeo.editingapp.core.render.SceneItem
import io.github.sophanitkeo.editingapp.core.template.TextPreset
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.MotionSample
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.animationLabel
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.loopLabel
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.textPresetLabel
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

/** Every text style, animation and movement, each on its own name, drawn as exports draw them. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class TextSheetsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val renderer = OverlayRenderer(OverlayFonts(context), OverlayStrings.from(context.resources), Locale.US)

    @Test
    fun styles() {
        val samples = TextPreset.entries.map {
            MotionSample.ofPreset(context.getString(textPresetLabel(it)), it, animated = true)
        }
        sheet(columns = 4, rows = 4, cellWidth = 360, cellHeight = 180) { column, row ->
            val sample = samples[row * 4 + column]
            sample.overlay to sample.poseAt(0)
        }.captureRoboImage("src/test/screenshots/text_styles.png")
    }

    /** Each row is an animation coming in, from just after it starts until it's in place. */
    @Test
    fun animations() {
        val kinds = AnimationKind.entries.filter { it.textOnly }
        val moments = listOf(0.1f, 0.25f, 0.4f, 0.55f, 0.75f, 1f)
        sheet(moments.size, kinds.size, cellWidth = 240, cellHeight = 88) { column, row ->
            val kind = kinds[row]
            val text = named(context.getString(animationLabel(kind)), Motion(enter = Animation(kind, 1_000_000)))
            text to OverlayMotion.poseAt(text, (moments[column] * 1_000_000).toLong())
        }.captureRoboImage("src/test/screenshots/text_animations.png")
    }

    /** Each row is a movement that repeats, over the part of a round in which it does something. */
    @Test
    fun movements() {
        val kinds = LoopKind.entries.filter { it.textOnly }
        sheet(columns = 6, rows = kinds.size, cellWidth = 240, cellHeight = 88) { column, row ->
            val kind = kinds[row]
            val text = named(context.getString(loopLabel(kind)), Motion(loop = LoopAnimation(kind)))
            val shownUs = when (kind) {
                // One word lights up in each round.
                LoopKind.HIGHLIGHT -> 2 * kind.periodUs
                LoopKind.HOP -> kind.periodUs * 8 / 10
                LoopKind.SHIMMER -> kind.periodUs * 6 / 10
                LoopKind.GLITCH -> kind.periodUs / 4
                // A sign comes on once, in the first moments.
                LoopKind.FLICKER -> kind.periodUs / 4
                else -> kind.periodUs
            }
            text to OverlayMotion.poseAt(text, shownUs * (2 * column + 1) / 12)
        }.captureRoboImage("src/test/screenshots/text_movements.png")
    }

    private fun named(name: String, motion: Motion) = TextOverlay(
        id = "t",
        startUs = 0,
        endUs = 10_000_000,
        text = name.replace(' ', '\u00A0'),
        style = TextStyle(font = FontId.ANTON, sizeFraction = 0.4f),
        motion = motion,
    )

    /** A grid of small videos, each showing the text that [cell] gives for its column and row. */
    private fun sheet(
        columns: Int,
        rows: Int,
        cellWidth: Int,
        cellHeight: Int,
        cell: (column: Int, row: Int) -> Pair<TextOverlay, OverlayPose>,
    ): Bitmap {
        val sheet = createBitmap(columns * (cellWidth + GAP) - GAP, rows * (cellHeight + GAP) - GAP)
        val canvas = Canvas(sheet)
        canvas.drawColor(0xFF0B0E12.toInt())
        for (row in 0 until rows) for (column in 0 until columns) {
            val (text, pose) = cell(column, row)
            canvas.withTranslation(column * (cellWidth + GAP).toFloat(), row * (cellHeight + GAP).toFloat()) {
                withClip(0, 0, cellWidth, cellHeight) {
                    footage(this, cellWidth, cellHeight)
                    renderer.draw(this, OverlayScene(listOf(SceneItem(text, pose = pose))), OverlayTarget(cellWidth, cellHeight))
                }
            }
        }
        return sheet
    }

    /** Stand-in footage: a court in the evening, light above and dark below. */
    private fun footage(canvas: Canvas, width: Int, height: Int) {
        val paint = Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, height.toFloat(), 0xFF3E6B57.toInt(), 0xFF16261F.toInt(), Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }

    private companion object {
        const val GAP = 4
    }
}
