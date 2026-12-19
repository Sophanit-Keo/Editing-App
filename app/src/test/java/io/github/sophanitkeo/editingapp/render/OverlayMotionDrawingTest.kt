package io.github.sophanitkeo.editingapp.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.model.Animation
import io.github.sophanitkeo.editingapp.core.model.AnimationKind
import io.github.sophanitkeo.editingapp.core.model.AspectRatio
import io.github.sophanitkeo.editingapp.core.model.CanvasSpec
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.Easing
import io.github.sophanitkeo.editingapp.core.model.Keyframe
import io.github.sophanitkeo.editingapp.core.model.LoopAnimation
import io.github.sophanitkeo.editingapp.core.model.LoopKind
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.Motion
import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.SportIcon
import io.github.sophanitkeo.editingapp.core.model.StickerOverlay
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.render.OverlayMotion
import io.github.sophanitkeo.editingapp.core.render.OverlayTimeline
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.OverlayPlacer
import io.github.sophanitkeo.editingapp.media.effects.OverlayTimelineLayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

/** Overlays drawn as their keyframes and animations move them: the preview and exports draw them alike. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class OverlayMotionDrawingTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val renderer = OverlayRenderer(OverlayFonts(context), OverlayStrings.from(context.resources), Locale.US)

    private val clip = Clip.video("a", "content://media/a", 10_000_000, MediaInfo(1080, 1080, frameRate = 30f))

    // Moves from the left to the right in its first 2 s, at a steady pace, then stays there.
    private val sticker = StickerOverlay(
        id = "k",
        startUs = 0,
        endUs = 4_000_000,
        icon = SportIcon.TROPHY,
        motion = Motion(
            keyframes = listOf(
                Keyframe(0, Transform(centerX = 0.2f), easing = Easing.LINEAR),
                Keyframe(2_000_000, Transform(centerX = 0.8f)),
            ),
        ),
    )

    /** The same sticker, standing still. */
    private val still = sticker.copy(motion = Motion.NONE)

    // A square video, 1000 pixels a side when drawn here.
    private fun project(vararg overlays: OverlayItem) = VideoProject(
        id = "p",
        name = "Final",
        createdAtEpochMs = 0,
        updatedAtEpochMs = 0,
        clips = listOf(clip),
        canvas = CanvasSpec(aspect = AspectRatio.RATIO_1_1),
        overlays = overlays.toList(),
    )

    private fun layer(overlay: OverlayItem) = OverlayTimelineLayer(OverlayTimeline(project(overlay)), renderer)

    @Test
    fun `a keyframed overlay is drawn where its keyframes have it`() {
        val layer = layer(sticker)

        assertSamePixels(draw(layer(still.copy(transform = Transform(centerX = 0.2f))), 0), draw(layer, 0))
        // Halfway from one keyframe to the next, it's halfway across.
        val halfway = OverlayMotion.keyedAt(sticker, 1_000_000).transform
        assertEquals(0.5f, halfway.centerX, 0.0001f)
        assertSamePixels(draw(layer(still.copy(transform = halfway)), 1_000_000), draw(layer, 1_000_000))
        // After the last keyframe, it stays where that one put it.
        assertSamePixels(draw(layer(still.copy(transform = Transform(centerX = 0.8f))), 3_000_000), draw(layer, 3_000_000))
    }

    @Test
    fun `an export draws a moving overlay again on every frame, and a settled one only once`() {
        val layer = layer(sticker)

        assertNotEquals(layer.frameKey(1_000_000), layer.frameKey(1_033_333))
        assertEquals(layer.frameKey(2_500_000), layer.frameKey(3_000_000))
        // A movement that repeats never settles.
        val pulsing = layer(still.copy(motion = Motion(loop = LoopAnimation(LoopKind.PULSE))))
        assertNotEquals(pulsing.frameKey(2_500_000), pulsing.frameKey(2_533_333))
    }

    @Test
    fun `an overlay can be see-through, or not show at all`() {
        assertEquals(255, draw(layer(still), 0).maxAlpha())
        // Drawn half as solid where it's solid.
        assertEquals(128f, draw(layer(still.copy(motion = Motion(opacity = 0.5f))), 0).maxAlpha().toFloat(), 2f)
        assertEquals(0, draw(layer(still.copy(motion = Motion(opacity = 0f))), 0).maxAlpha())
    }

    @Test
    fun `an animation moves the overlay where it's drawn, picked and outlined`() {
        // It slides in from the right, over its first second.
        val sliding = still.copy(motion = Motion(enter = Animation(AnimationKind.SLIDE_LEFT, 1_000_000)))
        val target = OverlayTarget(1000, 1000)

        val item = OverlayTimeline(project(sliding)).itemAt(sliding, 500_000)

        // A finger moves the overlay itself, which stays put; it's drawn where the animation has taken it.
        assertEquals(Transform(), item.overlay.transform)
        val pose = OverlayMotion.poseAt(sliding, 500_000)
        assertEquals(pose, item.pose)
        assertTrue(pose.transform.centerX > 0.51f)
        assertTrue(pose.opacity in 0.5f..0.99f)
        val placed = still.copy(transform = pose.transform, motion = Motion(opacity = pose.opacity))
        assertSamePixels(draw(layer(placed), 500_000), draw(layer(sliding), 500_000))
        // 140 pixels wide, around where it's drawn.
        val x = pose.transform.centerX * 1000
        assertTrue(renderer.hitTest(item, Sport.OTHER, target, x + 65f, 500f, slop = 0f))
        assertFalse(renderer.hitTest(OverlayTimeline(project(still)).itemAt(still, 500_000), Sport.OTHER, target, x + 65f, 500f, 0f))
        assertEquals(x - 70f, renderer.corners(item, Sport.OTHER, target)!![0], 0.5f)
    }

    @Test
    fun `an overlay that pops in from nothing can't be picked before it's there`() {
        val popping = still.copy(motion = Motion(enter = Animation(AnimationKind.POP)))
        val item = OverlayTimeline(project(popping)).itemAt(popping, 0)

        assertEquals(0f, item.pose.transform.scale)
        assertEquals(0, draw(layer(popping), 0).maxAlpha())
        assertFalse(renderer.hitTest(item, Sport.OTHER, OverlayTarget(1000, 1000), 500f, 500f, slop = 20f))
    }

    @Test
    fun `typed text shows its letters one after another`() {
        val text = TextOverlay(
            "t",
            0,
            4_000_000,
            text = "GAME SET MATCH",
            motion = Motion(enter = Animation(AnimationKind.TYPEWRITER, 1_400_000)),
        )
        val layer = layer(text)
        val whole = draw(layer(text.copy(motion = Motion.NONE)), 2_000_000)

        // Nothing is typed yet: with no box around it, nothing shows.
        assertEquals(0, draw(layer, 0).maxAlpha())
        // Halfway, the first half of the letters: from the same place, not as far.
        val half = draw(layer, 700_000).drawnBounds()
        val all = whole.drawnBounds()
        assertEquals(all.left, half.left)
        assertTrue("${half.right} vs ${all.right}", half.right < all.right - all.width() / 4)
        // Typed in, it's the text as it stands.
        assertSamePixels(whole, draw(layer, 1_400_000))
    }

    @Test
    fun `a new overlay is placed so that it shows whole at every keyframe`() {
        val edge = still.copy(
            motion = Motion(
                keyframes = listOf(
                    Keyframe(0, Transform(centerX = 0f, centerY = 0.5f)),
                    Keyframe(1_000_000, Transform(centerX = 0.5f, centerY = 0.5f)),
                    Keyframe(2_000_000, Transform(centerX = 1f, centerY = 1f, scale = 2f), easing = Easing.HOLD),
                ),
            ),
        )
        val project = project(edge)

        val placed = OverlayPlacer(renderer).place(project, edge)

        // The keyframes keep their times and how they move on; the one already inside stays put.
        assertEquals(edge.motion.keyframes.map { it.atUs to it.easing }, placed.motion.keyframes.map { it.atUs to it.easing })
        assertEquals(Transform(), placed.motion.keyframes[1].transform)
        val target = OverlayTarget(1080, 1080, placeholders = true)
        val timeline = OverlayTimeline(project.copy(overlays = listOf(placed)))
        placed.motion.keyframes.forEach { keyframe ->
            val corners = renderer.corners(timeline.itemAt(placed, keyframe.atUs), project.sport, target)
            assertNotNull(corners)
            corners!!.toList().chunked(2).forEach { (x, y) ->
                assertTrue("x = $x at ${keyframe.atUs}", x in 0f..1080f)
                assertTrue("y = $y at ${keyframe.atUs}", y in 0f..1080f)
            }
        }
    }

    private fun draw(layer: OverlayTimelineLayer, timelineUs: Long): Bitmap {
        val bitmap = createBitmap(1000, 1000)
        layer.draw(Canvas(bitmap), timelineUs)
        return bitmap
    }

    private fun Bitmap.pixels(): IntArray = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }

    private fun Bitmap.maxAlpha(): Int = pixels().maxOf { it ushr 24 }

    /** Where anything shows. */
    private fun Bitmap.drawnBounds(): Rect {
        val pixels = pixels()
        val bounds = Rect(width, height, -1, -1)
        for (y in 0 until height) {
            for (x in 0 until width) {
                if (pixels[y * width + x] ushr 24 == 0) continue
                bounds.union(x, y)
            }
        }
        assertTrue("nothing shows", bounds.right >= 0)
        return bounds
    }

    private fun assertSamePixels(expected: Bitmap, actual: Bitmap) {
        val a = expected.pixels()
        val b = actual.pixels()
        val differ = a.indices.count { a[it] != b[it] }
        assertEquals("pixels that differ", 0, differ)
    }
}
