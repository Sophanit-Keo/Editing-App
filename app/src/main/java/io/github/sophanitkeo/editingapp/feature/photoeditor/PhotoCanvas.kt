package io.github.sophanitkeo.editingapp.feature.photoeditor

import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.look.LookMatrix
import io.github.sophanitkeo.editingapp.core.model.Look
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.photo.CropDrag
import io.github.sophanitkeo.editingapp.core.photo.CropHandle
import io.github.sophanitkeo.editingapp.core.photo.PhotoGeometry
import io.github.sophanitkeo.editingapp.core.render.OverlayScene
import io.github.sophanitkeo.editingapp.photo.DecodedPhoto
import io.github.sophanitkeo.editingapp.photo.toMatrix
import io.github.sophanitkeo.editingapp.render.FramePainter
import io.github.sophanitkeo.editingapp.render.OverlayRenderer
import io.github.sophanitkeo.editingapp.render.OverlayTarget
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * [photo] as [project] shows it: turned, mirrored and cropped to fill the canvas, with its look and vignette. The
 * export draws it the same way (see `PhotoRenderer`), at full size.
 *
 * @param wholePhoto leaves the crop out, for the crop tool.
 * @param original leaves the look and the vignette out, to compare with.
 */
@Composable
fun PhotoCanvas(
    photo: DecodedPhoto,
    project: PhotoProject,
    modifier: Modifier = Modifier,
    wholePhoto: Boolean = false,
    original: Boolean = false,
) {
    val look = if (original) Look() else project.look
    val paint = remember(look) { lookPaint(look) }
    Canvas(modifier) {
        val crop = if (wholePhoto) NormalizedRect.FULL else project.crop.rect
        val transform = PhotoGeometry.drawTransform(
            project.rotationQuarterTurns,
            project.flipHorizontal,
            crop,
            photo.region,
            photo.bitmap.width,
            photo.bitmap.height,
            size.width,
            size.height,
        )
        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawBitmap(photo.bitmap, transform.toMatrix(), paint)
            FramePainter.paint(
                canvas.nativeCanvas,
                size.width.roundToInt(),
                size.height.roundToInt(),
                NormalizedRect.FULL,
                Rgba.BLACK,
                look.adjustments.vignette,
            )
        }
    }
}

/** Smooth scaling, and the look's colors as the GPU applies them: the same math as the export's. */
private fun lookPaint(look: Look): Paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
    val matrix = LookMatrix.forLook(look)
    if (!matrix.isIdentity()) colorFilter = ColorMatrixColorFilter(matrix.toFloatArray())
}

/** Overlays drawn by [renderer] over the whole canvas, without any way to touch them: for small previews. */
@Composable
fun OverlayPicture(scene: OverlayScene, renderer: OverlayRenderer, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val target = OverlayTarget(size.width.roundToInt(), size.height.roundToInt())
        if (target.width > 0 && target.height > 0) drawIntoCanvas { renderer.draw(it.nativeCanvas, scene, target) }
    }
}

/**
 * The crop tool, over the whole photo: everything outside [crop] dimmed, a grid of thirds inside it, and handles at
 * its corners. Drag inside the box to move it and a corner to resize it; a free crop ([ratio] null) also resizes
 * from its edges. [ratio] is the width over the height the box keeps, in normalized units.
 *
 * [onChange] gets each new box while the finger moves, and [onChangeEnd] is called when it lifts.
 */
@Composable
fun CropBox(
    crop: NormalizedRect,
    ratio: Float?,
    onChange: (NormalizedRect) -> Unit,
    onChangeEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestCrop by rememberUpdatedState(crop)
    val latestRatio by rememberUpdatedState(ratio)
    val latestOnChange by rememberUpdatedState(onChange)
    val latestOnChangeEnd by rememberUpdatedState(onChangeEnd)
    val description = stringResource(R.string.crop_box)
    Canvas(
        modifier
            .semantics { contentDescription = description }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val start = latestCrop
                    val ratioNow = latestRatio
                    val handle = handleAt(start, down.position, size, 24.dp.toPx(), free = ratioNow == null)
                        ?: return@awaitEachGesture
                    var moved = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        val travel = change.position - down.position
                        if (!moved && travel.getDistance() < viewConfiguration.touchSlop) continue
                        moved = true
                        change.consume()
                        latestOnChange(CropDrag.drag(start, handle, travel.x / size.width, travel.y / size.height, ratioNow))
                    }
                    if (moved) latestOnChangeEnd()
                }
            },
    ) {
        drawCropBox(crop, free = ratio == null)
    }
}

/** Which part of [crop] a finger at [point] holds, on a canvas of [size]: corners first, then edges, then inside. */
internal fun handleAt(crop: NormalizedRect, point: Offset, size: IntSize, reach: Float, free: Boolean): CropHandle? {
    val left = crop.left * size.width
    val top = crop.top * size.height
    val right = crop.right * size.width
    val bottom = crop.bottom * size.height
    val corners = listOf(
        CropHandle.TOP_LEFT to Offset(left, top),
        CropHandle.TOP_RIGHT to Offset(right, top),
        CropHandle.BOTTOM_LEFT to Offset(left, bottom),
        CropHandle.BOTTOM_RIGHT to Offset(right, bottom),
    )
    val corner = corners.minBy { (_, at) -> (at - point).getDistance() }
    if ((corner.second - point).getDistance() <= reach) return corner.first
    if (free) {
        val alongX = point.x in left..right
        val alongY = point.y in top..bottom
        val edges = listOfNotNull(
            (CropHandle.LEFT to abs(point.x - left)).takeIf { alongY },
            (CropHandle.RIGHT to abs(point.x - right)).takeIf { alongY },
            (CropHandle.TOP to abs(point.y - top)).takeIf { alongX },
            (CropHandle.BOTTOM to abs(point.y - bottom)).takeIf { alongX },
        )
        val edge = edges.minByOrNull { it.second }
        if (edge != null && edge.second <= reach) return edge.first
    }
    return if (point.x in left..right && point.y in top..bottom) CropHandle.MOVE else null
}

private fun DrawScope.drawCropBox(crop: NormalizedRect, free: Boolean) {
    val left = crop.left * size.width
    val top = crop.top * size.height
    val right = crop.right * size.width
    val bottom = crop.bottom * size.height
    // What the crop leaves out, dimmed.
    val dim = Color.Black.copy(alpha = 0.6f)
    drawRect(dim, Offset.Zero, Size(size.width, top))
    drawRect(dim, Offset(0f, bottom), Size(size.width, size.height - bottom))
    drawRect(dim, Offset(0f, top), Size(left, bottom - top))
    drawRect(dim, Offset(right, top), Size(size.width - right, bottom - top))
    // A grid of thirds, to place the athlete by.
    val grid = Color.White.copy(alpha = 0.45f)
    val thin = 1.dp.toPx()
    for (i in 1..2) {
        val x = left + (right - left) * i / 3f
        val y = top + (bottom - top) * i / 3f
        drawLine(grid, Offset(x, top), Offset(x, bottom), thin)
        drawLine(grid, Offset(left, y), Offset(right, y), thin)
    }
    drawRect(Color.White, Offset(left, top), Size(right - left, bottom - top), style = Stroke(1.5.dp.toPx()))
    // Corner handles: thick L shapes, shorter on a small box.
    val thick = 4.dp.toPx()
    val arm = minOf(22.dp.toPx(), (right - left) / 3f, (bottom - top) / 3f)
    val handles = Path().apply {
        for ((x, y, dx, dy) in listOf(
            Corner(left, top, 1f, 1f),
            Corner(right, top, -1f, 1f),
            Corner(left, bottom, 1f, -1f),
            Corner(right, bottom, -1f, -1f),
        )) {
            moveTo(x + dx * arm, y)
            lineTo(x, y)
            lineTo(x, y + dy * arm)
        }
        if (free) {
            // Short bars in the middle of each edge.
            val midX = (left + right) / 2f
            val midY = (top + bottom) / 2f
            moveTo(midX - arm / 2f, top)
            lineTo(midX + arm / 2f, top)
            moveTo(midX - arm / 2f, bottom)
            lineTo(midX + arm / 2f, bottom)
            moveTo(left, midY - arm / 2f)
            lineTo(left, midY + arm / 2f)
            moveTo(right, midY - arm / 2f)
            lineTo(right, midY + arm / 2f)
        }
    }
    drawPath(handles, Color.White, style = Stroke(thick, cap = StrokeCap.Square))
}

/** A corner at ([x], [y]), with its arms going the way of ([dx], [dy]). */
private data class Corner(val x: Float, val y: Float, val dx: Float, val dy: Float)
