package io.github.sophanitkeo.editingapp.feature.videoeditor.overlay

import android.graphics.Bitmap
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.core.graphics.createBitmap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A copy of the video frame on screen, and the part of a canvas it covers, in the canvas's pixels. */
class FrameCopy(val bitmap: Bitmap, val bounds: RectF)

/** Copies the video frame on screen. */
fun interface FrameCopier {
    /**
     * Copies the video frame under a canvas [size] large, whose top left corner is at [origin] in the window, and
     * gives it to [done] on the main thread, now or a moment later. Null if it can't.
     */
    fun copy(origin: Offset, size: Size, done: (FrameCopy?) -> Unit)
}

/**
 * Copies the frame a player shows on a [SurfaceView], as Media3's player surface does: the one under the canvas in
 * [view]'s window.
 */
class SurfaceFrameCopier(private val view: View) : FrameCopier {
    private val handler = Handler(Looper.getMainLooper())

    override fun copy(origin: Offset, size: Size, done: (FrameCopy?) -> Unit) {
        val surfaceView = surfaceAt(view.rootView, origin.x + size.width / 2f, origin.y + size.height / 2f)
        val surface = surfaceView?.holder?.surface
        if (surfaceView == null || surface == null || !surface.isValid || surfaceView.width <= 0 || surfaceView.height <= 0) {
            done(null)
            return
        }
        val scale = min(1f, MAX_EDGE.toFloat() / max(surfaceView.width, surfaceView.height))
        val bitmap = createBitmap(
            (surfaceView.width * scale).roundToInt().coerceAtLeast(1),
            (surfaceView.height * scale).roundToInt().coerceAtLeast(1),
        )
        val at = IntArray(2).also(surfaceView::getLocationInWindow)
        val left = at[0] - origin.x
        val top = at[1] - origin.y
        val bounds = RectF(left, top, left + surfaceView.width, top + surfaceView.height)
        try {
            PixelCopy.request(
                surfaceView,
                bitmap,
                { result -> done(if (result == PixelCopy.SUCCESS) FrameCopy(bitmap, bounds) else null) },
                handler,
            )
        } catch (e: IllegalArgumentException) {
            // The surface went away in the meantime.
            done(null)
        }
    }

    internal companion object {
        /** The longest side of a copy, in pixels: a preview is rarely larger. */
        const val MAX_EDGE: Int = 2048

        /** The [SurfaceView] at ([x], [y]) in [root]'s window: the last drawn, if several are there. */
        fun surfaceAt(root: View, x: Float, y: Float): SurfaceView? {
            val at = IntArray(2)
            var found: SurfaceView? = null
            fun visit(view: View) {
                if (view.visibility != View.VISIBLE) return
                if (view is SurfaceView) {
                    view.getLocationInWindow(at)
                    if (x >= at[0] && x < at[0] + view.width && y >= at[1] && y < at[1] + view.height) found = view
                }
                if (view is ViewGroup) {
                    for (i in 0 until view.childCount) visit(view.getChildAt(i))
                }
            }
            visit(root)
            return found
        }
    }
}
