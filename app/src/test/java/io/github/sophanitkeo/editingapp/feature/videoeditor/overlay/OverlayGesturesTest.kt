package io.github.sophanitkeo.editingapp.feature.videoeditor.overlay

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.SportIcon
import io.github.sophanitkeo.editingapp.core.model.StickerOverlay
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.render.OverlayScene
import io.github.sophanitkeo.editingapp.core.render.SceneItem
import io.github.sophanitkeo.editingapp.render.OverlayFonts
import io.github.sophanitkeo.editingapp.render.OverlayRenderer
import io.github.sophanitkeo.editingapp.render.OverlayStrings
import io.github.sophanitkeo.editingapp.render.OverlayTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.Locale

/** Fingers on the overlays over the preview, a square of 400×400 pixels. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w400dp-h800dp-mdpi")
class OverlayGesturesTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val renderer = OverlayRenderer(OverlayFonts(context), OverlayStrings.from(context.resources), Locale.US)
    private val target = OverlayTarget(400, 400, placeholders = true)

    /** A square sticker in the middle of the left half. */
    private var sticker by mutableStateOf(
        StickerOverlay("s", 0, 1_000_000, transform = Transform(centerX = 0.3f, centerY = 0.4f, scale = 2f), icon = SportIcon.TROPHY),
    )
    private var selected by mutableStateOf<String?>("s")
    private val events = mutableListOf<String>()

    private fun show() {
        compose.setContent {
            Box(Modifier.size(400.dp).testTag("layer")) {
                OverlayLayer(
                    scene = { OverlayScene(listOf(SceneItem(sticker))) },
                    selectedOverlayId = selected,
                    renderer = renderer,
                    enabled = true,
                    onSelect = {
                        selected = it
                        events += "select $it"
                    },
                    onTransform = { _, transform -> sticker = sticker.copy(transform = transform) },
                    onTransformEnd = { events += "end" },
                )
            }
        }
    }

    private val layer get() = compose.onNodeWithTag("layer")
    private val middle = Offset(0.3f * 400, 0.4f * 400)

    /** From the sticker's middle to its bottom right corner. */
    private fun corner(): Offset =
        renderer.corners(SceneItem(sticker), Sport.OTHER, target)!!.let { Offset(it[4], it[5]) - middle }

    @Test
    fun `a corner pulled away from the middle makes the overlay larger, where it is`() {
        show()
        val corner = corner()
        layer.performTouchInput {
            down(middle + corner)
            // Just past the slop, so the pull starts here; then half as far again from the middle.
            moveTo(middle + corner * 1.3f)
            moveTo(middle + corner * 1.5f)
            up()
        }
        compose.runOnIdle {
            assertEquals(3f, sticker.transform.scale, 0.01f)
            assertEquals(0f, sticker.transform.rotationDegrees, 0.01f)
            assertEquals(0.3f to 0.4f, sticker.transform.centerX to sticker.transform.centerY)
            assertEquals(listOf("end"), events)
        }
    }

    @Test
    fun `a corner pulled round the middle turns the overlay, and near a quarter turn snaps to it`() {
        show()
        val corner = corner()
        // A square's corners are a quarter turn apart: from the bottom right one to a little before the bottom left one.
        val turned = Offset(-corner.y, corner.x)
        layer.performTouchInput {
            down(middle + corner)
            moveTo(middle + (corner + turned) * 0.7071f)
        }
        compose.runOnIdle { assertEquals(45f, sticker.transform.rotationDegrees, 0.1f) }
        layer.performTouchInput {
            moveTo(middle + turned + Offset(2f, 0f))
            up()
        }
        compose.runOnIdle {
            assertEquals(90f, sticker.transform.rotationDegrees, 0f)
            assertEquals(2f, sticker.transform.scale, 0.1f)
        }
    }

    @Test
    fun `a finger a little outside a corner still takes hold of it, and a tap there is a tap`() {
        show()
        val corner = corner()
        val outside = corner * ((corner.getDistance() + 18f) / corner.getDistance())
        layer.performTouchInput {
            down(middle + outside)
            moveTo(middle + outside * 1.4f)
            up()
        }
        compose.runOnIdle { assertTrue(sticker.transform.scale > 2.5f) }

        layer.performTouchInput { click(middle) }
        compose.runOnIdle { assertEquals(listOf("end", "select s"), events) }
    }

    @Test
    fun `by its middle, the overlay moves`() {
        show()
        layer.performTouchInput {
            down(middle)
            moveBy(Offset(40f, 0f))
            moveBy(Offset(40f, 60f))
            up()
        }
        compose.runOnIdle {
            val moved = sticker.transform
            assertEquals(2f, moved.scale)
            assertEquals(0.4f + 60f / 400, moved.centerY, 0.02f)
            assertTrue(moved.centerX > 0.45f)
        }
    }

    @Test
    fun `corners are only there to pull on the selected overlay`() {
        selected = null
        show()
        val corner = corner()
        layer.performTouchInput {
            down(middle + corner)
            moveBy(Offset(30f, 30f))
            moveBy(Offset(30f, 30f))
            up()
        }
        compose.runOnIdle {
            assertEquals("it's moved instead", 2f, sticker.transform.scale)
            assertTrue(sticker.transform.centerX > 0.35f)
            assertEquals(listOf("select s", "end"), events)
        }
    }

    @Test
    fun `a second finger turns a pull into a pinch, from where it got to`() {
        show()
        val corner = corner()
        layer.performTouchInput {
            down(0, middle + corner)
            moveTo(0, middle + corner * 1.25f)
            moveTo(0, middle + corner * 1.5f)
        }
        val pulled = compose.runOnIdle { sticker.transform }
        layer.performTouchInput {
            down(1, Offset(300f, 300f))
            // Both fingers move together: the sticker moves with them, as large as it was.
            updatePointerBy(0, Offset(20f, 0f))
            updatePointerBy(1, Offset(20f, 0f))
            move()
            up(1)
            up(0)
        }
        compose.runOnIdle {
            assertEquals(pulled.scale, sticker.transform.scale, 0.01f)
            assertEquals(pulled.centerX + 20f / 400, sticker.transform.centerX, 0.005f)
        }
    }

    @Test
    fun `corners of a small overlay leave its middle free to drag`() {
        // 30 pixels across: a third of that, 10, is how far inside a corner reaches.
        val corners = floatArrayOf(85f, 85f, 115f, 85f, 115f, 115f, 85f, 115f)
        fun onCorner(x: Float, y: Float, inside: Boolean) = isOnCorner(corners, Offset(x, y), inside, reach = 24f)
        assertFalse(onCorner(100f, 100f, inside = true))
        assertFalse(onCorner(95f, 100f, inside = true))
        assertTrue(onCorner(90f, 90f, inside = true))
        assertTrue("outside, as far as fingers need", onCorner(70f, 70f, inside = false))
        assertFalse(onCorner(60f, 60f, inside = false))
    }
}
