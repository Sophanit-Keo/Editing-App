package io.github.sophanitkeo.editingapp.media

import androidx.media3.common.OverlaySettings
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.Easing
import io.github.sophanitkeo.editingapp.core.model.Keyframe
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.MediaKind
import io.github.sophanitkeo.editingapp.core.model.MediaOverlay
import io.github.sophanitkeo.editingapp.core.model.Motion
import io.github.sophanitkeo.editingapp.core.model.Size
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.render.LayerPlan
import io.github.sophanitkeo.editingapp.core.render.RenderPlanner
import io.github.sophanitkeo.editingapp.core.timeline.VideoEdits
import io.github.sophanitkeo.editingapp.media.effects.LayerCompositor
import io.github.sophanitkeo.editingapp.media.effects.LiveLayers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.cos
import kotlin.math.sin
import androidx.media3.common.util.Size as Media3Size

@RunWith(AndroidJUnit4::class)
class LayerCompositorTest {
    private val sec = 1_000_000L
    private val canvas = Size(1920, 1080)
    private val landscape = MediaInfo(width = 1920, height = 1080, frameRate = 30f, hasAudio = true)

    /** A layer of a 10 s, 1920×1080 video, from 2 s to 8 s. */
    private fun layer(id: String, transform: Transform = Transform(), motion: Motion = Motion.NONE) = MediaOverlay(
        id = id,
        startUs = 2 * sec,
        endUs = 8 * sec,
        transform = transform,
        uri = "content://media/$id",
        kind = MediaKind.VIDEO,
        media = landscape,
        sourceDurationUs = 10 * sec,
        motion = motion,
    )

    /** [layer] over a 10 s video on a 1920×1080 canvas. */
    private fun plan(layer: MediaOverlay): LayerPlan = checkNotNull(LayerPlan.of(layer, canvas, 10 * sec))

    @Test
    fun `the clock comes first and isn't drawn, then the layers from the top down, then the main video as it is`() {
        val compositor = LayerCompositor(1920, 1080, listOf(plan(layer("bottom")), plan(layer("top"))))
        assertEquals(3, compositor.mainInput)
        assertNull(compositor.layerAt(LayerCompositor.CLOCK_INPUT))
        assertEquals("top", compositor.layerAt(1)?.overlay?.id)
        assertEquals("bottom", compositor.layerAt(2)?.overlay?.id)
        assertNull(compositor.layerAt(3))

        assertEquals(0f, compositor.getOverlaySettings(LayerCompositor.CLOCK_INPUT, 3 * sec).alphaScale)
        val main = compositor.getOverlaySettings(3, 3 * sec)
        assertEquals(1f, main.alphaScale)
        assertEquals(1f, main.scale.first)
        assertEquals(1f, main.scale.second)
        assertEquals(0f, main.backgroundFrameAnchor.first)
        assertEquals(0f, main.backgroundFrameAnchor.second)
        assertEquals(0f, main.rotationDegrees)
    }

    @Test
    fun `the video is the canvas's size, whatever size the clock, layers and clips are`() {
        val compositor = LayerCompositor(720, 1280, listOf(plan(layer("l"))))
        val inputs = listOf(Media3Size(2, 2), Media3Size(1920, 1080), Media3Size(3840, 2160))
        assertEquals(Media3Size(720, 1280), compositor.getOutputSize(inputs))
    }

    @Test
    fun `a layer is hidden outside its time and follows its keyframes inside it`() {
        val moving = layer(
            "m",
            motion = Motion(
                keyframes = listOf(
                    Keyframe(0, Transform(centerX = 0.25f), easing = Easing.LINEAR),
                    Keyframe(4 * sec, Transform(centerX = 0.75f)),
                ),
            ),
        )
        val compositor = LayerCompositor(1920, 1080, listOf(plan(moving)))
        assertEquals(0f, compositor.getOverlaySettings(1, 2 * sec - 1).alphaScale)
        assertEquals(0f, compositor.getOverlaySettings(1, 8 * sec).alphaScale)

        val start = compositor.getOverlaySettings(1, 2 * sec)
        assertEquals(1f, start.alphaScale)
        assertEquals(-0.5f, start.backgroundFrameAnchor.first, 1e-6f)
        // Halfway between the keyframes, it's in the middle.
        val halfway = compositor.getOverlaySettings(1, 4 * sec)
        assertEquals(0f, halfway.backgroundFrameAnchor.first, 1e-6f)
        assertEquals(0f, halfway.backgroundFrameAnchor.second, 1e-6f)
    }

    @Test
    fun `a preview's layers go where they are now, not where they were when it loaded`() {
        val project = VideoProject(
            id = "p",
            name = "Test",
            createdAtEpochMs = 0,
            updatedAtEpochMs = 0,
            clips = listOf(Clip.video("a", "content://media/a", 10 * sec, landscape)),
            overlays = listOf(layer("l")),
        )
        val loaded = RenderPlanner.plan(project)
        val live = LiveLayers()
        live.set(loaded)
        val compositor = LayerCompositor(loaded.width, loaded.height, loaded.layers, live)
        assertEquals(0f, compositor.getOverlaySettings(1, 3 * sec).backgroundFrameAnchor.first, 1e-6f)

        val moved = VideoEdits.moveOverlay(project, "l", Transform(centerX = 0.75f, centerY = 0.25f, scale = 1.5f))
        live.set(RenderPlanner.plan(moved))
        val now = compositor.getOverlaySettings(1, 3 * sec)
        assertEquals(0.5f, now.backgroundFrameAnchor.first, 1e-6f)
        assertEquals(0.5f, now.backgroundFrameAnchor.second, 1e-6f)
        assertEquals(1.5f * loaded.layers.single().let { it.frame.width / it.drawnSize.width }, now.scale.first, 1e-6f)
    }

    @Test
    fun `a hidden layer isn't drawn until it's shown again, wherever it is`() {
        val project = VideoProject(
            id = "p",
            name = "Test",
            createdAtEpochMs = 0,
            updatedAtEpochMs = 0,
            clips = listOf(Clip.video("a", "content://media/a", 10 * sec, landscape)),
            overlays = listOf(layer("l"), layer("k")),
        )
        val plan = RenderPlanner.plan(project)
        val live = LiveLayers().apply { set(plan) }
        val compositor = LayerCompositor(plan.width, plan.height, plan.layers, live)

        live.hidden = setOf("l")
        val hidden = compositor.getOverlaySettings(compositor.inputOf("l"), 3 * sec)
        assertEquals(0f, hidden.alphaScale)
        assertEquals("the others are drawn", 1f, compositor.getOverlaySettings(compositor.inputOf("k"), 3 * sec).alphaScale)

        live.set(RenderPlanner.plan(VideoEdits.moveOverlay(project, "l", Transform(centerX = 0.75f))))
        assertEquals(0f, compositor.getOverlaySettings(compositor.inputOf("l"), 3 * sec).alphaScale)
        live.hidden = emptySet()
        val shown = compositor.getOverlaySettings(compositor.inputOf("l"), 3 * sec)
        assertEquals(1f, shown.alphaScale)
        assertEquals(0.5f, shown.backgroundFrameAnchor.first, 1e-6f)
    }

    private fun LayerCompositor.inputOf(layerId: String): Int = (1..mainInput).first { layerAt(it)?.overlay?.id == layerId }

    @Test
    fun `Media3 draws a layer where the editor shows it`() {
        // At scale 1 its long edge is half the canvas's short edge: 540×303.75 px, here with its middle at (480, 270).
        val placed = plan(layer("l", Transform(centerX = 0.25f, centerY = 0.25f)))
        val matrix = media3Matrix(placed, LayerCompositor(1920, 1080, listOf(placed)).getOverlaySettings(1, 3 * sec))
        assertPixel(210f, 118.125f, matrix, -1f, 1f)
        assertPixel(750f, 421.875f, matrix, 1f, -1f)
        assertPixel(480f, 270f, matrix, 0f, 0f)
    }

    @Test
    fun `Media3 turns a layer clockwise, as the editor does, without stretching it`() {
        val turned = plan(layer("l", Transform(centerX = 0.25f, centerY = 0.25f, scale = 2f, rotationDegrees = 30f)))
        val matrix = media3Matrix(turned, LayerCompositor(1920, 1080, listOf(turned)).getOverlaySettings(1, 3 * sec))
        val angle = Math.toRadians(30.0)
        // The middle of its right side, 540 px right of its middle, turns down the screen; the middle of its top
        // side, 303.75 px above it, turns to the right.
        assertPixel(480f + 540f * cos(angle).toFloat(), 270f + 540f * sin(angle).toFloat(), matrix, 1f, 0f)
        assertPixel(480f + 303.75f * sin(angle).toFloat(), 270f - 303.75f * cos(angle).toFloat(), matrix, 0f, 1f)
    }

    /**
     * Media3's compositor's matrix for [layer] with [settings] on the 1920×1080 canvas: from the layer's frame to the
     * video, both from -1 to 1 with y going up. Its maker is internal to Media3, so it's reached by reflection.
     */
    private fun media3Matrix(layer: LayerPlan, settings: OverlaySettings): FloatArray {
        val type = Class.forName("androidx.media3.effect.OverlayMatrixProvider")
        val provider = type.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
        type.getDeclaredMethod("configure", Media3Size::class.java)
            .apply { isAccessible = true }
            .invoke(provider, Media3Size(canvas.width, canvas.height))
        val drawn = Media3Size(layer.drawnSize.width, layer.drawnSize.height)
        return type.getDeclaredMethod("getTransformationMatrix", Media3Size::class.java, OverlaySettings::class.java)
            .apply { isAccessible = true }
            .invoke(provider, drawn, settings) as FloatArray
    }

    /** That the point ([x], [y]) of the layer's frame, from -1 to 1, lands on pixel ([px], [py]) of the canvas. */
    private fun assertPixel(px: Float, py: Float, matrix: FloatArray, x: Float, y: Float) {
        // Column-major, as OpenGL has it.
        val w = matrix[3] * x + matrix[7] * y + matrix[15]
        val outX = (matrix[0] * x + matrix[4] * y + matrix[12]) / w
        val outY = (matrix[1] * x + matrix[5] * y + matrix[13]) / w
        assertEquals("x of ($x, $y)", px, (outX + 1f) / 2f * canvas.width, 0.01f)
        assertEquals("y of ($x, $y)", py, (1f - outY) / 2f * canvas.height, 0.01f)
    }
}
