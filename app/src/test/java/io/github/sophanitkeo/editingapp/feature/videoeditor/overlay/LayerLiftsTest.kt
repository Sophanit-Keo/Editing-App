package io.github.sophanitkeo.editingapp.feature.videoeditor.overlay

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.ImageShape
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.MediaKind
import io.github.sophanitkeo.editingapp.core.model.MediaOverlay
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.render.MediaLayers
import io.github.sophanitkeo.editingapp.core.render.OverlayPose
import io.github.sophanitkeo.editingapp.core.render.OverlayScene
import io.github.sophanitkeo.editingapp.core.render.SceneItem
import io.github.sophanitkeo.editingapp.media.PreviewProblem
import io.github.sophanitkeo.editingapp.media.PreviewState
import io.github.sophanitkeo.editingapp.render.OverlayFonts
import io.github.sophanitkeo.editingapp.render.OverlayRenderer
import io.github.sophanitkeo.editingapp.render.OverlayStrings
import io.github.sophanitkeo.editingapp.render.OverlayTarget
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

/**
 * Moving a video or photo layer over a paused preview: the editor draws it from a copy of the frame while the preview
 * leaves it out, and puts it back once the fingers let go.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = RobolectricDeviceQualifiers.Pixel7)
@OptIn(ExperimentalCoroutinesApi::class)
class LayerLiftsTest {
    @get:Rule
    val compose = createComposeRule()

    private val scope = TestScope()
    private val copier = FakeCopier()
    private val events = mutableListOf<String>()

    /** What the preview says when the layer it puts back is on screen. */
    private var dropVersion = 7L
    private val lifts = LayerLifts(copier, scope, { events += "lift $it" }, { events += "drop $it"; dropVersion })

    private val target = OverlayTarget(100, 100, placeholders = true)
    private val paused = PreviewState(isReady = true, drawnVersion = 5)

    /** A square photo layer, a circle 20 pixels across at (30, 30) on the 100×100 canvas. */
    private val layer = MediaOverlay(
        id = "l",
        startUs = 0,
        endUs = 10_000_000,
        transform = Transform(centerX = 0.3f, centerY = 0.3f, scale = 0.4f),
        uri = "content://media/l",
        kind = MediaKind.IMAGE,
        media = MediaInfo(400, 400),
        shape = ImageShape.CIRCLE,
    )

    /** Half the layer's size on the canvas. */
    private val half = MediaLayers.frameSize(layer, 100f).width * layer.transform.scale / 2f

    @Test
    fun `a layer moved over a paused frame is drawn from a copy until it's back on screen`() {
        lifts.onPreview(paused)
        lifts.press(SceneItem(layer), target, Offset.Zero)
        assertEquals("one copy of the frame", 1, copier.asked)
        copier.give()
        assertNull("not until the fingers move it", lifts.drawnLayerId)

        lifts.moveStart("l")
        assertEquals("l", lifts.drawnLayerId)
        assertEquals(listOf("lift l"), events)

        lifts.release()
        assertEquals(listOf("lift l", "drop l"), events)
        lifts.onPreview(paused.copy(drawnVersion = 6, isCurrent = false))
        assertEquals("still drawn until the frame that shows it back is on screen", "l", lifts.drawnLayerId)

        lifts.onPreview(paused.copy(drawnVersion = 7))
        assertEquals("a moment more, for the frame to reach the screen", "l", lifts.drawnLayerId)
        scope.testScheduler.advanceTimeBy(LayerLifts.HANDOVER_MS + 1)
        assertNull(lifts.drawnLayerId)
        assertEquals(listOf("lift l", "drop l"), events)
    }

    @Test
    fun `a copy that comes after the fingers start moving lifts the layer then`() {
        lifts.onPreview(paused)
        lifts.press(SceneItem(layer), target, Offset.Zero)
        lifts.moveStart("l")
        assertTrue(events.isEmpty())

        copier.give()
        assertEquals(listOf("lift l"), events)
        assertEquals("l", lifts.drawnLayerId)
    }

    @Test
    fun `a tap, or a copy that comes after the fingers let go, lifts nothing`() {
        lifts.onPreview(paused)
        lifts.press(SceneItem(layer), target, Offset.Zero)
        copier.give()
        lifts.release()

        lifts.press(SceneItem(layer), target, Offset.Zero)
        lifts.moveStart("l")
        lifts.release()
        copier.give()

        assertTrue(events.isEmpty())
        assertNull(lifts.drawnLayerId)
    }

    @Test
    fun `only a still frame that shows the layer where it is now is copied`() {
        val states = listOf(
            PreviewState(isPlaying = true, playWhenReady = true, isReady = true),
            PreviewState(playWhenReady = true, isReady = true),
            PreviewState(isReady = false),
            PreviewState(isReady = true, isCurrent = false),
            PreviewState(isReady = true, problem = PreviewProblem.FILE),
        )
        for (state in states) {
            lifts.onPreview(state)
            lifts.press(SceneItem(layer), target, Offset.Zero)
            lifts.release()
        }
        lifts.onPreview(paused)
        // See-through layers would take what's under them along; overlays are drawn here anyway.
        lifts.press(SceneItem(layer, pose = OverlayPose(layer.transform, opacity = 0.5f)), target, Offset.Zero)
        lifts.press(SceneItem(TextOverlay("t", 0, 10_000_000, text = "GO")), target, Offset.Zero)
        lifts.release()

        assertEquals(0, copier.asked)
    }

    @Test
    fun `playing puts a lifted layer back at once`() {
        lift()
        lifts.onPreview(paused.copy(isPlaying = true, playWhenReady = true))

        assertEquals(listOf("lift l", "drop l"), events)
        assertNull(lifts.drawnLayerId)
        lifts.release()
        assertEquals("nothing more to put back", 2, events.size)
    }

    @Test
    fun `a layer picked up again before it's back on screen keeps its copy`() {
        lift()
        lifts.release()
        lifts.press(SceneItem(layer), target, Offset.Zero)
        lifts.moveStart("l")

        assertEquals("no new copy: the frame on screen doesn't show the layer", 1, copier.asked)
        assertEquals(listOf("lift l", "drop l", "lift l"), events)
        lifts.onPreview(paused.copy(drawnVersion = 7))
        scope.testScheduler.advanceTimeBy(LayerLifts.HOLD_MS * 2)
        assertEquals("lifted, it stays drawn here", "l", lifts.drawnLayerId)
    }

    @Test
    fun `another layer can't be copied until the last one is back on screen`() {
        lift()
        lifts.release()
        lifts.press(SceneItem(layer.copy(id = "k")), target, Offset.Zero)
        lifts.moveStart("k")

        assertEquals(1, copier.asked)
        assertEquals(listOf("lift l", "drop l"), events)
    }

    @Test
    fun `the copy goes in the end even if the frame never comes`() {
        lift()
        lifts.release()
        scope.testScheduler.advanceTimeBy(LayerLifts.HOLD_MS - 1)
        assertEquals("l", lifts.drawnLayerId)

        scope.testScheduler.advanceTimeBy(2)
        assertNull(lifts.drawnLayerId)
    }

    @Test
    fun `the copy draws the layer's own pixels where it is now, in its shape`() {
        lift()
        val moved = draw(Transform(centerX = 0.7f, centerY = 0.6f, scale = 0.4f))

        assertEquals("nothing where it was", 0, moved.getPixel(30, 30))
        assertEquals("its left half", RED, moved.getPixel(65, 60))
        assertEquals("its right half", GREEN, moved.getPixel(75, 60))
        val corner = (half - 1).toInt()
        assertEquals("outside the circle", 0, moved.getPixel(70 - corner, 60 - corner))
        assertNoneBlue(moved)

        // Turned a quarter turn clockwise, its left half is on top; twice as large, it reaches twice as far.
        val turned = draw(Transform(centerX = 0.7f, centerY = 0.6f, scale = 0.8f, rotationDegrees = 90f))
        assertEquals(RED, turned.getPixel(70, 60 - half.toInt()))
        assertEquals(GREEN, turned.getPixel(70, 60 + half.toInt()))
        assertNoneBlue(turned)
    }

    @Test
    fun `a layer partly off the frame is drawn without what wasn't in the copy`() {
        // Half of it is past the frame's left edge.
        val edge = layer.copy(transform = Transform(centerX = 0f, centerY = 0.5f, scale = 0.4f), shape = ImageShape.RECTANGLE)
        lifts.onPreview(paused)
        lifts.press(SceneItem(edge), target, Offset.Zero)
        copier.give { drawColor(GREEN) }
        lifts.moveStart("l")

        val moved = draw(Transform(centerX = 0.5f, centerY = 0.5f, scale = 0.4f))
        assertEquals("what was in the frame", GREEN, moved.getPixel(55, 50))
        assertEquals("what was off it", 0, moved.getPixel(45, 50))
    }

    @Test
    fun `fingers moving a layer lift it, and put it back before the move ends`() {
        val renderer = OverlayRenderer(
            OverlayFonts(ApplicationProvider.getApplicationContext()),
            OverlayStrings.from(ApplicationProvider.getApplicationContext<android.content.Context>().resources),
            Locale.US,
        )
        val project = VideoProject(
            id = "p",
            name = "Layers",
            createdAtEpochMs = 0,
            updatedAtEpochMs = 0,
            clips = listOf(Clip.video("clip", "content://media/clip", 3_000_000, MediaInfo(1920, 1080))),
            overlays = listOf(layer.copy(transform = Transform())),
        )
        val copies = FrameCopier { _, size, done ->
            done(FrameCopy(createBitmap(size.width.toInt(), size.height.toInt()), RectF(0f, 0f, size.width, size.height)))
        }
        compose.setContent {
            val scope = rememberCoroutineScope()
            val lifts = remember {
                LayerLifts(copies, scope, { events += "lift $it" }, { events += "drop $it"; 0L }).apply { onPreview(paused) }
            }
            Box(Modifier.size(200.dp).testTag(LAYER)) {
                OverlayLayer(
                    project = project,
                    playheadUs = { 1_000_000L },
                    selectedOverlayId = null,
                    renderer = renderer,
                    enabled = true,
                    onSelect = { events += "select $it" },
                    onTransform = { id, _ -> if (events.last() != "move $id") events += "move $id" },
                    onTransformEnd = { events += "end" },
                    lifts = lifts,
                )
            }
        }

        compose.onNodeWithTag(LAYER).performTouchInput {
            down(center)
            moveBy(Offset(40f, 0f))
            moveBy(Offset(40f, 0f))
            up()
        }
        compose.waitForIdle()
        assertEquals(listOf("select l", "lift l", "move l", "drop l", "end"), events)

        events.clear()
        compose.onNodeWithTag(LAYER).performTouchInput { click(center) }
        compose.waitForIdle()
        assertEquals("a tap only selects it", listOf("select l"), events)
    }

    /** Lifts [layer], from a copy of the frame with it in it. */
    private fun lift() {
        lifts.onPreview(paused)
        lifts.press(SceneItem(layer), target, Offset.Zero)
        copier.give()
        lifts.moveStart("l")
    }

    /** What the lifted layer looks like placed as [place] says, on a clear canvas. */
    private fun draw(place: Transform): Bitmap {
        val bitmap = createBitmap(100, 100)
        val scene = OverlayScene(listOf(SceneItem(layer.copy(transform = place))))
        CanvasDrawScope().draw(
            Density(1f),
            LayoutDirection.Ltr,
            androidx.compose.ui.graphics.Canvas(bitmap.asImageBitmap()),
            Size(100f, 100f),
        ) { lifts.draw(this, scene, target) }
        return bitmap
    }

    /** Nothing of what was around the layer, in blue, is drawn: only the layer's own pixels. */
    private fun assertNoneBlue(bitmap: Bitmap) {
        for (y in 0 until bitmap.height) {
            for (x in 0 until bitmap.width) {
                val pixel = bitmap.getPixel(x, y)
                // Edge pixels are partly drawn: their colors are less exact.
                if (pixel ushr 24 < 0x80) continue
                assertTrue("blue at ($x, $y)", (pixel and 0xff) < 0x40)
            }
        }
    }

    /**
     * Copies a frame with the layer in it: red on its left, green on its right, over blue. Gives copies when asked
     * to.
     */
    private inner class FakeCopier : FrameCopier {
        var asked = 0
            private set
        private val waiting = mutableListOf<(FrameCopy?) -> Unit>()

        override fun copy(origin: Offset, size: Size, done: (FrameCopy?) -> Unit) {
            asked++
            waiting += done
        }

        fun give(paint: android.graphics.Canvas.() -> Unit = { paintLayer() }) {
            val frame = createBitmap(100, 100).apply { android.graphics.Canvas(this).paint() }
            val copy = FrameCopy(frame, RectF(0f, 0f, 100f, 100f))
            waiting.toList().also { waiting.clear() }.forEach { it(copy) }
        }
    }

    /** The frame with [layer] in it, where it starts. */
    private fun android.graphics.Canvas.paintLayer() {
        drawColor(BLUE)
        drawRect(30f - half, 30f - half, 30f, 30f + half, Paint().apply { color = RED })
        drawRect(30f, 30f - half, 30f + half, 30f + half, Paint().apply { color = GREEN })
    }

    private companion object {
        const val LAYER = "layer"
        const val RED = 0xffff0000.toInt()
        const val GREEN = 0xff00ff00.toInt()
        const val BLUE = 0xff0000ff.toInt()
    }
}
