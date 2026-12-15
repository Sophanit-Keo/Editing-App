package io.github.sophanitkeo.editingapp.feature.videoeditor.overlay

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalView
import androidx.core.graphics.withSave
import io.github.sophanitkeo.editingapp.core.model.MediaOverlay
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.photo.SizeF
import io.github.sophanitkeo.editingapp.core.render.MediaLayers
import io.github.sophanitkeo.editingapp.core.render.OverlayScene
import io.github.sophanitkeo.editingapp.core.render.SceneItem
import io.github.sophanitkeo.editingapp.media.PreviewState
import io.github.sophanitkeo.editingapp.render.OverlayTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.min

/**
 * Moves video, photo and GIF layers smoothly over a paused preview. The preview draws a paused frame with layers
 * again on a new player, which takes far longer than a finger takes to move. So while fingers move a layer, the
 * preview leaves it out of its frames ([onLift]), and the editor draws it under the overlays instead, from a copy of
 * the frame on screen as the fingers went down. Once they let go, the layer goes back into the frames ([onDrop]), and
 * the copy stays until the frame that shows the layer there is on screen.
 *
 * Until the preview has drawn its frame without the layer, a moment after the fingers start moving it, that frame
 * still shows the layer where it was. A copy has whatever was under the layer where the layer is see-through.
 *
 * Use from the main thread only.
 *
 * @param onDrop gives the version of the frame that shows the layer back (see [PreviewState.drawnVersion]).
 */
@Stable
class LayerLifts(
    private val copier: FrameCopier,
    private val scope: CoroutineScope,
    private val onLift: (layerId: String) -> Unit,
    private val onDrop: (layerId: String) -> Long,
) {
    /** The copy drawn in place of a layer. */
    private var shown: Lift? by mutableStateOf(null)

    /** The layer left out of the preview's frames now. */
    private var lifted: String? = null

    /** After a drop, the version of the frame that shows the layer back; null once it's on screen. */
    private var dropVersion: Long? = null

    /** A copy made for the fingers down now, shown once they move its layer. */
    private var ready: Lift? = null

    /** Counts fingers going down and letting go: a copy that comes in after they let go is no use. */
    private var presses = 0
    private var moving = false
    private var preview = PreviewState()
    private var wait: Job? = null

    /** The layer drawn here, from a copy, while the preview leaves it out or until it's back on screen. */
    val drawnLayerId: String? get() = shown?.layerId

    /** Takes what the preview shows now. */
    fun onPreview(state: PreviewState) {
        preview = state
        if (state.isPlaying) {
            // Playing frames move on, with the layer in them wherever the fingers take it: there's no frame to wait for.
            lifted?.let {
                lifted = null
                dropVersion = onDrop(it)
            }
            ready = null
            clear()
            return
        }
        handOver()
    }

    /**
     * A finger went down on [item], drawn on a [target]-sized canvas whose top left corner is at [origin] in the
     * window. For a video or photo layer on a paused frame, this copies it, ready to move.
     */
    fun press(item: SceneItem, target: OverlayTarget, origin: Offset) {
        val press = ++presses
        moving = false
        ready = null
        val layer = item.overlay as? MediaOverlay ?: return
        val held = shown
        if (held != null) {
            // The layer just let go of, not back in the frame on screen yet: its copy is still right. Any other layer
            // is on screen where it was before that, so there's nothing to copy until the frame is drawn.
            if (held.layerId == layer.id && lifted == null) ready = held
            return
        }
        val pose = item.pose
        // A see-through layer's copy has what's under it in it.
        if (pose.opacity < 1f || pose.transform.scale <= 0f || target.width <= 0 || target.height <= 0) return
        // The frame on screen has to be still, and show the layer where it is now.
        val state = preview
        if (state.isPlaying || state.playWhenReady || !state.isReady || !state.isCurrent || state.problem != null) return
        val box = MediaLayers.frameSize(layer, min(target.width, target.height).toFloat())
        val at = pose.transform
        copier.copy(origin, Size(target.width.toFloat(), target.height.toFloat())) { frame ->
            if (frame == null || press != presses) return@copy
            ready = Lift(layer.id, frame, at, box, MediaLayers.outerCorner(layer, box), target)
            if (moving) lift()
        }
    }

    /** The fingers started moving [layerId]: the editor draws it from now on, once it has its copy. */
    fun moveStart(layerId: String) {
        moving = true
        if (ready?.layerId == layerId) lift()
    }

    /** The fingers let go, or gave up: the layer goes back into the preview's frames. */
    fun release() {
        presses++
        moving = false
        ready = null
        val layerId = lifted ?: return
        lifted = null
        dropVersion = onDrop(layerId)
        wait?.cancel()
        // In case the frame never comes.
        wait = scope.launch {
            delay(HOLD_MS)
            wait = null
            dropVersion = null
            shown = null
        }
        handOver()
    }

    /** Draws the layer the fingers move under the overlays of [scene], on a [target]-sized canvas. */
    fun draw(drawScope: DrawScope, scene: OverlayScene, target: OverlayTarget) {
        val lift = shown ?: return
        if (lift.target != target) return
        val place = scene.items.firstOrNull { it.overlay.id == lift.layerId }?.pose?.transform ?: return
        if (place.scale <= 0f) return
        drawScope.drawIntoCanvas { lift.draw(it.nativeCanvas, place) }
    }

    private fun lift() {
        val lift = ready ?: return
        ready = null
        wait?.cancel()
        wait = null
        dropVersion = null
        shown = lift
        if (lifted != lift.layerId) {
            lifted = lift.layerId
            onLift(lift.layerId)
        }
    }

    /** Lets go of the copy once the frame that shows the layer back is ready, after a moment for it to show. */
    private fun handOver() {
        val version = dropVersion ?: return
        if (preview.drawnVersion < version) return
        dropVersion = null
        wait?.cancel()
        wait = scope.launch {
            delay(HANDOVER_MS)
            wait = null
            shown = null
        }
    }

    private fun clear() {
        wait?.cancel()
        wait = null
        dropVersion = null
        shown = null
    }

    internal companion object {
        /** How long a drawn frame takes to reach the screen, at most: the copy stays that long after it. */
        const val HANDOVER_MS: Long = 150L

        /** How long the copy waits for the frame that shows its layer back, at most. */
        const val HOLD_MS: Long = 5_000L

        /** How far inside the layer's edge the copy is cut, in pixels: its edge pixels are part background. */
        const val EDGE_PX: Float = 0.75f
    }
}

/**
 * A layer's pixels in a copy of the frame, where the layer was placed [at] then, on a [target]-sized canvas: a
 * [box]-sized frame there, with corners [corner] round. Drawn somewhere else, the pixels move with the layer. Any part
 * of the layer that was off the copy is left clear.
 */
private class Lift(
    val layerId: String,
    frame: FrameCopy,
    private val at: Transform,
    private val box: SizeF,
    private val corner: Float,
    val target: OverlayTarget,
) {
    init {
        // Past its edges, the shader below repeats the copy's outermost pixels: clear ones add nothing there.
        clearEdges(frame.bitmap)
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        shader = BitmapShader(frame.bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            // From the copy's pixels to the canvas, and from there into the layer's own box, as it was placed then.
            setLocalMatrix(
                Matrix().apply {
                    val pixels = RectF(0f, 0f, frame.bitmap.width.toFloat(), frame.bitmap.height.toFloat())
                    setRectToRect(pixels, frame.bounds, Matrix.ScaleToFit.FILL)
                    postTranslate(-at.centerX * target.width, -at.centerY * target.height)
                    postRotate(-at.rotationDegrees)
                    postScale(1f / at.scale, 1f / at.scale)
                },
            )
        }
    }

    /** Draws the layer placed as [place] says. */
    fun draw(canvas: Canvas, place: Transform) {
        val inset = LayerLifts.EDGE_PX / at.scale
        val right = box.width / 2f - inset
        val bottom = box.height / 2f - inset
        if (right <= 0f || bottom <= 0f) return
        val radius = (corner - inset).coerceAtLeast(0f)
        canvas.withSave {
            translate(place.centerX * target.width, place.centerY * target.height)
            rotate(place.rotationDegrees)
            scale(place.scale, place.scale)
            drawRoundRect(-right, -bottom, right, bottom, radius, radius, paint)
        }
    }
}

/** Makes the outermost pixels of [bitmap] clear, if it can be changed. */
private fun clearEdges(bitmap: Bitmap) {
    if (!bitmap.isMutable || bitmap.width < 1 || bitmap.height < 1) return
    bitmap.setHasAlpha(true)
    val width = bitmap.width
    val height = bitmap.height
    val row = IntArray(width)
    bitmap.setPixels(row, 0, width, 0, 0, width, 1)
    bitmap.setPixels(row, 0, width, 0, height - 1, width, 1)
    val column = IntArray(height)
    bitmap.setPixels(column, 0, 1, 0, 0, 1, height)
    bitmap.setPixels(column, 0, 1, width - 1, 0, 1, height)
}

/**
 * [LayerLifts] over the preview in [previewState], copying the frame the player shows on screen. [onLift] and
 * [onDrop] are the preview's (see `ProjectPreview.liftLayer`).
 */
@Composable
fun rememberLayerLifts(
    previewState: PreviewState,
    onLift: (layerId: String) -> Unit,
    onDrop: (layerId: String) -> Long,
): LayerLifts {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val lift by rememberUpdatedState(onLift)
    val drop by rememberUpdatedState(onDrop)
    val lifts = remember(view, scope) { LayerLifts(SurfaceFrameCopier(view), scope, { lift(it) }, { drop(it) }) }
    LaunchedEffect(lifts, previewState) { lifts.onPreview(previewState) }
    // Leaving the editor with a layer lifted puts it back.
    DisposableEffect(lifts) { onDispose { lifts.release() } }
    return lifts
}
