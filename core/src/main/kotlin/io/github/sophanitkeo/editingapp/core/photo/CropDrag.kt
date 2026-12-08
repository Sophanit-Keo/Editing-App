package io.github.sophanitkeo.editingapp.core.photo

import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import kotlin.math.max
import kotlin.math.min

/** What a finger holds on the crop box: the whole box, one of its edges or one of its corners. */
enum class CropHandle(val left: Boolean = false, val top: Boolean = false, val right: Boolean = false, val bottom: Boolean = false) {
    MOVE,
    LEFT(left = true),
    TOP(top = true),
    RIGHT(right = true),
    BOTTOM(bottom = true),
    TOP_LEFT(left = true, top = true),
    TOP_RIGHT(top = true, right = true),
    BOTTOM_LEFT(left = true, bottom = true),
    BOTTOM_RIGHT(right = true, bottom = true),
    ;

    val isCorner: Boolean get() = (left || right) && (top || bottom)
}

/**
 * Moving the crop box with a finger. Everything is in the photo's normalized coordinates as shown; the box stays on
 * the photo and no smaller than [PhotoGeometry.MIN_CROP_FRACTION] of it.
 */
object CropDrag {

    /**
     * [start] after [handle] moved by ([dx], [dy]). With a [ratio] (the box's width over its height, in normalized
     * units, see [PhotoGeometry.normalizedCropRatio]), only the whole box and its corners move, and a corner keeps the
     * ratio, pivoting on the opposite corner.
     */
    fun drag(start: NormalizedRect, handle: CropHandle, dx: Float, dy: Float, ratio: Float? = null): NormalizedRect = when {
        handle == CropHandle.MOVE -> move(start, dx, dy)
        ratio != null -> if (handle.isCorner) resizeKeepingRatio(start, handle, dx, dy, ratio) else start
        else -> resizeFree(start, handle, dx, dy)
    }

    private fun move(start: NormalizedRect, dx: Float, dy: Float): NormalizedRect {
        val left = (start.left + dx).coerceIn(0f, 1f - start.width)
        val top = (start.top + dy).coerceIn(0f, 1f - start.height)
        return NormalizedRect(left, top, left + start.width, top + start.height)
    }

    private fun resizeFree(start: NormalizedRect, handle: CropHandle, dx: Float, dy: Float): NormalizedRect {
        val min = PhotoGeometry.MIN_CROP_FRACTION
        val left = if (handle.left) (start.left + dx).coerceIn(0f, start.right - min) else start.left
        val right = if (handle.right) (start.right + dx).coerceIn(start.left + min, 1f) else start.right
        val top = if (handle.top) (start.top + dy).coerceIn(0f, start.bottom - min) else start.top
        val bottom = if (handle.bottom) (start.bottom + dy).coerceIn(start.top + min, 1f) else start.bottom
        return NormalizedRect(left, top, right, bottom)
    }

    private fun resizeKeepingRatio(start: NormalizedRect, handle: CropHandle, dx: Float, dy: Float, ratio: Float): NormalizedRect {
        // The corner opposite the finger stays put.
        val anchorX = if (handle.left) start.right else start.left
        val anchorY = if (handle.top) start.bottom else start.top
        val cornerX = (if (handle.left) start.left else start.right) + dx
        val cornerY = (if (handle.top) start.top else start.bottom) + dy
        // How far the finger is from the anchor, counted outwards; negative once it has crossed over it.
        val reachX = if (handle.left) anchorX - cornerX else cornerX - anchorX
        val reachY = if (handle.top) anchorY - cornerY else cornerY - anchorY
        // The smallest box of the ratio that reaches the finger: the side pulled further sets the size.
        var width = max(reachX, reachY * ratio)
        // No further than the photo's edges, and no smaller than the smallest crop.
        val roomX = if (handle.left) anchorX else 1f - anchorX
        val roomY = if (handle.top) anchorY else 1f - anchorY
        width = min(width, min(roomX, roomY * ratio))
        val smallest = max(PhotoGeometry.MIN_CROP_FRACTION, PhotoGeometry.MIN_CROP_FRACTION * ratio)
        width = max(width, min(smallest, min(roomX, roomY * ratio)))
        val height = width / ratio
        val left = if (handle.left) anchorX - width else anchorX
        val top = if (handle.top) anchorY - height else anchorY
        return NormalizedRect(left, top, left + width, top + height)
    }
}
