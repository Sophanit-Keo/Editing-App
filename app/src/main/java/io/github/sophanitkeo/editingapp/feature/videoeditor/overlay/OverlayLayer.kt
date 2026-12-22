package io.github.sophanitkeo.editingapp.feature.videoeditor.overlay

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import io.github.sophanitkeo.editingapp.core.activity.ActivityTrack
import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.render.OverlayPlacement
import io.github.sophanitkeo.editingapp.core.render.OverlayScene
import io.github.sophanitkeo.editingapp.core.render.OverlayTimeline
import io.github.sophanitkeo.editingapp.core.timeline.durationUs
import io.github.sophanitkeo.editingapp.render.OverlayRenderer
import io.github.sophanitkeo.editingapp.render.OverlayTarget
import kotlin.math.min

/** Which middle lines an overlay being dragged has snapped to. */
private data class Guides(val vertical: Boolean = false, val horizontal: Boolean = false)

/**
 * A video's overlays over its preview, at the playhead. [playheadUs] is read outside composition, so playback redraws
 * the overlays without recomposing, and only on the frames where they change. See the other [OverlayLayer] for the
 * gestures.
 */
@Composable
fun OverlayLayer(
    project: VideoProject,
    playheadUs: () -> Long,
    selectedOverlayId: String?,
    renderer: OverlayRenderer,
    enabled: Boolean,
    onSelect: (String?) -> Unit,
    onTransform: (overlayId: String, transform: Transform) -> Unit,
    onTransformEnd: () -> Unit,
    modifier: Modifier = Modifier,
    /** The linked watch activity's data, for its live stats and route. */
    track: ActivityTrack? = null,
    /** Draws the video and photo layers fingers move over a paused preview, which would follow them slowly. */
    lifts: LayerLifts? = null,
) {
    val timeline = remember(project, track) { OverlayTimeline(project, track) }
    val scene = remember(timeline, playheadUs) { { timeline.sceneAt(shownTimeUs(playheadUs(), project.durationUs)) } }
    OverlayLayer(
        scene = scene,
        selectedOverlayId = selectedOverlayId,
        renderer = renderer,
        enabled = enabled,
        onSelect = onSelect,
        onTransform = onTransform,
        onTransformEnd = onTransformEnd,
        modifier = modifier,
        lifts = lifts,
    )
}

/**
 * Overlays over a preview, drawn by the same renderer as the export. [scene] is what to draw; it's read while
 * drawing and when a finger goes down. Moments with equal scenes look the same, so the overlays are drawn again only
 * when the scene changes: most frames of playback leave them as they are.
 *
 * - Tap an overlay to select it; tap elsewhere to deselect.
 * - Drag an overlay to move it; it snaps to the middle lines.
 * - Pull a corner of the selected overlay to scale and turn it round its middle with one finger, or pinch and turn it
 *   with two; turns snap to quarter turns.
 *
 * Overlays [locked] in place stay where they are: fingers pass through them to what's under them.
 *
 * With [lifts], video and photo layers that fingers move over a paused preview are drawn here, under the overlays,
 * while the preview leaves them out (see [LayerLifts]).
 */
@Composable
fun OverlayLayer(
    scene: () -> OverlayScene,
    selectedOverlayId: String?,
    renderer: OverlayRenderer,
    enabled: Boolean,
    onSelect: (String?) -> Unit,
    onTransform: (overlayId: String, transform: Transform) -> Unit,
    onTransformEnd: () -> Unit,
    modifier: Modifier = Modifier,
    locked: Set<String> = emptySet(),
    lifts: LayerLifts? = null,
) {
    var guides by remember { mutableStateOf(Guides()) }
    // Where the canvas is in the window, for copies of the video frame under it.
    val origin = remember { mutableStateOf(Offset.Zero) }
    val haptics = LocalHapticFeedback.current
    val frameColor = MaterialTheme.colorScheme.primary
    // Worked out again whenever what it reads changes, such as the playhead; drawing follows only when it differs.
    val shown = remember(scene) { derivedStateOf(scene) }
    val latest by rememberUpdatedState(LayerState({ shown.value }, selectedOverlayId, locked, onSelect, onTransform, onTransformEnd))

    Canvas(
        modifier
            .fillMaxSize()
            .onGloballyPositioned { origin.value = it.positionInWindow() }
            // A layer of its own: drawing the overlays again leaves the rest of the screen as it is, and the
            // screen drawn again leaves the overlays.
            .graphicsLayer()
            .pointerInput(enabled, renderer, lifts) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val state = latest
                    val target = OverlayTarget(size.width, size.height, placeholders = true)
                    if (target.width <= 0 || target.height <= 0) return@awaitEachGesture
                    val shown = state.scene()
                    val slop = 12.dp.toPx()
                    val hitItem = shown.items.asReversed().firstOrNull {
                        it.overlay.id !in state.locked && renderer.hitTest(it, shown.sport, target, down.position.x, down.position.y, slop)
                    }
                    val hit = hitItem?.overlay
                    val selectedItem = shown.items
                        .firstOrNull { it.overlay.id == state.selectedOverlayId && it.overlay.id !in state.locked }
                    // A corner of the selected overlay's frame comes before what's under it: that's what is drawn on top.
                    val pulled = selectedItem?.takeIf {
                        val corners = renderer.corners(it, shown.sport, target) ?: return@takeIf false
                        val inside = renderer.hitTest(it, shown.sport, target, down.position.x, down.position.y, slop = 0f)
                        isOnCorner(corners, down.position, inside, reach = CornerReach.toPx())
                    }
                    val touched = pulled ?: hitItem
                    touched?.let { lifts?.press(it, target, origin.value) }
                    var moving: OverlayItem? = touched?.overlay
                    var start: Transform? = moving?.transform
                    var rotation = start?.rotationDegrees ?: 0f
                    var dragging = false
                    var pull: CornerPull? = null
                    var travelled = Offset.Zero
                    val snapX = 8.dp.toPx() / target.width
                    val snapY = 8.dp.toPx() / target.height
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (pressed.size > 1 && moving == null && selectedItem != null) {
                                // Two fingers anywhere work on the selected overlay, even a small one.
                                moving = selectedItem.overlay
                                start = selectedItem.overlay.transform
                                rotation = selectedItem.overlay.transform.rotationDegrees
                                lifts?.press(selectedItem, target, origin.value)
                            }
                            val current = moving ?: continue
                            travelled += event.calculatePan()
                            if (!dragging && (pressed.size > 1 || travelled.getDistance() > viewConfiguration.touchSlop)) {
                                dragging = true
                                if (current.id != state.selectedOverlayId) state.onSelect(current.id)
                                lifts?.moveStart(current.id)
                                if (pulled != null && pressed.size == 1) {
                                    // Its middle is where it's drawn, which an animation can move from where it's placed.
                                    val at = pulled.pose.transform
                                    val middle = Offset(at.centerX * target.width, at.centerY * target.height)
                                    pull = CornerPull(current.transform, from = pressed[0].previousPosition - middle, middle)
                                }
                            }
                            if (!dragging) continue
                            // A second finger turns the pull into a pinch, from where it has got to.
                            if (pressed.size > 1) pull = null
                            val base = start ?: current.transform
                            val pulling = pull
                            val next = if (pulling != null) {
                                pulling.to(pressed[0].position)
                            } else {
                                val pan = event.calculatePan()
                                rotation += event.calculateRotation()
                                OverlayPlacement.clamp(
                                    base.copy(
                                        centerX = base.centerX + pan.x / target.width,
                                        centerY = base.centerY + pan.y / target.height,
                                        scale = base.scale * event.calculateZoom(),
                                        rotationDegrees = rotation,
                                    ),
                                )
                            }
                            if (pulling != null) rotation = next.rotationDegrees
                            // The finger moves the raw position; what's shown snaps to the middle lines. A corner pulled
                            // leaves the middle where it is, on a line or not.
                            start = next
                            val snapped = next.copy(
                                centerX = if (pulling != null) next.centerX else OverlayPlacement.snapToMiddle(next.centerX, snapX),
                                centerY = if (pulling != null) next.centerY else OverlayPlacement.snapToMiddle(next.centerY, snapY),
                                rotationDegrees = OverlayPlacement.snapRotation(next.rotationDegrees),
                            )
                            val nowGuides = if (pulling != null) {
                                Guides()
                            } else {
                                Guides(vertical = snapped.centerX == 0.5f, horizontal = snapped.centerY == 0.5f)
                            }
                            if (nowGuides != guides && (nowGuides.vertical || nowGuides.horizontal)) {
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            }
                            guides = nowGuides
                            state.onTransform(current.id, snapped)
                            event.changes.forEach { if (it.positionChange() != Offset.Zero) it.consume() }
                        }
                    } finally {
                        // Before the end of the move, which may load the project again: the layer is back by then.
                        lifts?.release()
                    }
                    guides = Guides()
                    when {
                        dragging -> latest.onTransformEnd()
                        hit != null -> state.onSelect(hit.id)
                        state.selectedOverlayId != null -> state.onSelect(null)
                    }
                }
            },
    ) {
        val target = OverlayTarget(size.width.toInt(), size.height.toInt(), placeholders = true)
        if (target.width <= 0 || target.height <= 0) return@Canvas
        val now = shown.value
        lifts?.draw(this, now, target)
        drawIntoCanvas { renderer.draw(it.nativeCanvas, now, target) }
        val selected = now.items.firstOrNull { it.overlay.id == selectedOverlayId } ?: return@Canvas
        renderer.corners(selected, now.sport, target)?.let { drawSelection(it, frameColor, movable = selected.overlay.id !in locked) }
        drawGuides(guides, frameColor)
    }
}

private class LayerState(
    val scene: () -> OverlayScene,
    val selectedOverlayId: String?,
    val locked: Set<String>,
    val onSelect: (String?) -> Unit,
    val onTransform: (String, Transform) -> Unit,
    val onTransformEnd: () -> Unit,
)

/** How far outside its frame a corner of the selected overlay can be taken hold of. */
private val CornerReach = 24.dp

/**
 * Whether a finger [at] this point is on one of the [corners] of the selected overlay's frame, given as
 * [OverlayRenderer.corners] does. Outside the frame they reach as far as [reach]; [inside] it no more than a third of
 * its shorter side, so that a small overlay can still be dragged by its middle.
 */
internal fun isOnCorner(corners: FloatArray, at: Offset, inside: Boolean, reach: Float): Boolean {
    fun corner(index: Int) = Offset(corners[2 * index], corners[2 * index + 1])
    val shorterSide = min((corner(1) - corner(0)).getDistance(), (corner(2) - corner(1)).getDistance())
    val within = if (inside) min(reach, shorterSide / 3) else reach
    return (0 until 4).any { (at - corner(it)).getDistance() <= within }
}

/** A corner of an overlay placed at [base] being pulled: the finger went down at [from], measured from its [middle]. */
private class CornerPull(private val base: Transform, private val from: Offset, private val middle: Offset) {
    /** Where the overlay is with the finger at [position] on the canvas. */
    fun to(position: Offset): Transform {
        val now = position - middle
        return OverlayPlacement.pulled(base, from.x, from.y, now.x, now.y)
    }
}

/** The moment to show: at the very end, the last frame's overlays stay rather than vanishing. */
private fun shownTimeUs(playheadUs: Long, durationUs: Long): Long =
    if (durationUs > 0) playheadUs.coerceIn(0, durationUs - 1) else 0

/** The selected overlay's frame, with corners to pull; one locked in place ([movable] false) has a dashed frame without. */
private fun DrawScope.drawSelection(corners: FloatArray, color: Color, movable: Boolean = true) {
    val path = Path().apply {
        moveTo(corners[0], corners[1])
        lineTo(corners[2], corners[3])
        lineTo(corners[4], corners[5])
        lineTo(corners[6], corners[7])
        close()
    }
    val dash = if (movable) null else PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
    drawPath(path, Color.Black.copy(alpha = 0.35f), style = Stroke(3.dp.toPx(), pathEffect = dash))
    drawPath(path, color, style = Stroke(1.5.dp.toPx(), pathEffect = dash))
    if (!movable) return
    for (i in 0 until 4) {
        val center = Offset(corners[2 * i], corners[2 * i + 1])
        drawCircle(Color.Black.copy(alpha = 0.35f), radius = 7.5.dp.toPx(), center = center)
        drawCircle(Color.White, radius = 6.5.dp.toPx(), center = center)
        drawCircle(color, radius = 4.5.dp.toPx(), center = center)
    }
}

private fun DrawScope.drawGuides(guides: Guides, color: Color) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
    val width = 1.dp.toPx()
    if (guides.vertical) {
        drawLine(color, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), width, pathEffect = dash)
    }
    if (guides.horizontal) {
        drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), width, pathEffect = dash)
    }
}
