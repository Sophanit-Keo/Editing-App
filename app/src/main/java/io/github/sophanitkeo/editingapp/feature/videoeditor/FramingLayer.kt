package io.github.sophanitkeo.editingapp.feature.videoeditor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.dp

/**
 * Fingers moving a clip's picture on the preview, in fractions of the frame: dragged [dx] across and [dy] down, and
 * pinched [zoom] times larger around [centerX], [centerY].
 */
data class FramingGesture(val dx: Float, val dy: Float, val zoom: Float, val centerX: Float, val centerY: Float)

/**
 * Over the preview while the zoom panel is open: one finger moves the selected clip's picture, two fingers pinch it
 * larger or smaller. While they're down, lines in thirds help line it up.
 *
 * @param onFrame each move of the fingers. Continuous, until [onFrameEnd].
 */
@Composable
fun FramingLayer(
    enabled: Boolean,
    onFrame: (FramingGesture) -> Unit,
    onFrameEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var framing by remember { mutableStateOf(false) }
    val frame by rememberUpdatedState(onFrame)
    val end by rememberUpdatedState(onFrameEnd)
    Canvas(
        modifier
            .fillMaxSize()
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var moving = false
                    var travelled = Offset.Zero
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break
                        val pan = event.calculatePan()
                        val zoom = event.calculateZoom()
                        travelled += pan
                        if (!moving && (pressed.size > 1 || travelled.getDistance() > viewConfiguration.touchSlop)) {
                            moving = true
                            framing = true
                        }
                        if (!moving || size.width <= 0 || size.height <= 0) continue
                        if (pan != Offset.Zero || zoom != 1f) {
                            val center = event.calculateCentroid()
                            frame(
                                FramingGesture(
                                    dx = pan.x / size.width,
                                    dy = pan.y / size.height,
                                    zoom = zoom,
                                    centerX = center.x / size.width,
                                    centerY = center.y / size.height,
                                ),
                            )
                        }
                        event.changes.forEach { if (it.positionChange() != Offset.Zero) it.consume() }
                    }
                    framing = false
                    if (moving) end()
                }
            },
    ) {
        if (!framing) return@Canvas
        val line = 1.dp.toPx()
        for (i in 1..2) {
            val x = size.width * i / 3
            val y = size.height * i / 3
            drawLine(Shade, Offset(x, 0f), Offset(x, size.height), line * 3)
            drawLine(Shade, Offset(0f, y), Offset(size.width, y), line * 3)
            drawLine(Ink, Offset(x, 0f), Offset(x, size.height), line)
            drawLine(Ink, Offset(0f, y), Offset(size.width, y), line)
        }
    }
}

/** The lines in thirds: light, on a faint shadow, so they show on any picture. */
private val Ink = Color.White.copy(alpha = 0.7f)
private val Shade = Color.Black.copy(alpha = 0.25f)
