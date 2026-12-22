package io.github.sophanitkeo.editingapp.feature.videoeditor.timeline

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.timeline.OverlayLanes
import io.github.sophanitkeo.editingapp.ui.theme.EditingAppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Fingers on the bars under the clips. The timeline is 400 dp wide, at 48 dp a second. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w400dp-h800dp-mdpi")
class TimelineGesturesTest {
    @get:Rule
    val compose = createComposeRule()

    // A cut at 4 s, and the video's end at 8 s.
    private val clips = listOf(Clip.video("a", "content://a", 4_000_000), Clip.video("b", "content://b", 4_000_000))
    private var overlays by mutableStateOf(
        listOf(
            TextOverlay("go", 1_000_000, 3_000_000, text = "GO"),
            TextOverlay("pb", 5_000_000, 6_000_000, text = "PB"),
        ),
    )
    private var ended = 0

    /** The playhead rests at 2 s, in the middle of the first text. */
    private fun show(selected: String? = "go") {
        compose.setContent {
            EditingAppTheme {
                Box(Modifier.width(400.dp)) {
                    val lanes = OverlayLanes.assign(overlays)
                    Timeline(
                        clips = clips,
                        playheadUs = { 2_000_000L },
                        selectedClipId = null,
                        enabled = true,
                        onScrubStart = {},
                        onScrub = {},
                        onScrubEnd = {},
                        onSelectClip = {},
                        onTrim = { _, _, _, _ -> },
                        onTrimEnd = {},
                        onMoveClip = { _, _ -> },
                        overlayBars = overlays.mapIndexed { i, it ->
                            OverlayBar(it.id, it.startUs, it.endUs, lanes[i], it.text, Color.Blue)
                        },
                        selectedOverlayId = selected,
                        overlayActions = OverlayBarActions(
                            onTiming = { id, start, end ->
                                overlays = overlays.map { if (it.id == id) it.copy(startUs = start, endUs = end) else it }
                            },
                            onTimingEnd = { ended++ },
                        ),
                    )
                }
            }
        }
    }

    private val timeline get() = compose.onNodeWithContentDescription("Timeline", substring = true)
    private val go get() = overlays.first()

    /** Where [seconds] is across the timeline, on the first lane of bars. */
    private fun TouchInjectionScope.lane(seconds: Float) = Offset(centerX + ((seconds - 2f) * 48).dp.toPx(), 104.dp.toPx())

    private fun height(): Dp = timeline.getUnclippedBoundsInRoot().height

    @Test
    fun `an overlay's end dragged near a cut stops on it`() {
        show()
        timeline.performTouchInput {
            // The handle is just outside the bar's end.
            down(lane(3f) + Offset(6f, 0f))
            moveBy(Offset(24f, 0f))
            // 0.9 s to the right: 5 dp short of the cut at 4 s.
            moveBy(Offset(19f, 0f))
        }
        compose.runOnIdle { assertEquals(1_000_000L to 4_000_000L, go.startUs to go.endUs) }
        // Well past it, the end follows the finger again.
        timeline.performTouchInput {
            moveBy(Offset(29f, 0f))
            up()
        }
        compose.runOnIdle {
            assertEquals(4_500_000.0, go.endUs.toDouble(), 1.0)
            assertEquals(1, ended)
        }
    }

    @Test
    fun `an overlay moved in time snaps to the one after it`() {
        show(selected = null)
        timeline.performTouchInput {
            down(lane(2f))
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            // 2 s long, moved 1.9 s: its end comes within 5 dp of 5 s, where the other text starts.
            moveBy(Offset(48f, 0f))
            moveBy(Offset(43f, 0f))
            up()
        }
        compose.runOnIdle {
            assertEquals(3_000_000L to 5_000_000L, go.startUs to go.endUs)
            assertEquals(1, ended)
        }
    }

    @Test
    fun `the timeline stays as tall as it got until the finger lifts`() {
        show()
        val oneLane = height()
        timeline.performTouchInput {
            down(lane(3f) + Offset(6f, 0f))
            // To 5.5 s, over the other text: it needs a lane of its own.
            moveBy(Offset(60f, 0f))
            moveBy(Offset(60f, 0f))
        }
        val twoLanes = height()
        assertTrue("$twoLanes is taller than $oneLane", twoLanes > oneLane)
        // Back to 3.5 s, one lane would do.
        timeline.performTouchInput { moveBy(Offset(-96f, 0f)) }
        assertEquals(twoLanes, height())
        timeline.performTouchInput { up() }
        assertEquals(oneLane, height())
    }
}
