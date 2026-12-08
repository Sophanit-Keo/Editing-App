package io.github.sophanitkeo.editingapp.media.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.annotation.OptIn
import androidx.core.graphics.createBitmap
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.render.RenderSegment
import io.github.sophanitkeo.editingapp.render.FramePainter

/**
 * A clip's bars, in the canvas background color, and its vignette. The picture is drawn once and drawn again only
 * when the vignette changes, which happens in the preview while a slider moves.
 *
 * @param vignette the vignette's strength, asked for each frame.
 */
@OptIn(UnstableApi::class)
class FrameDecor(
    private val content: NormalizedRect,
    private val background: Rgba,
    private val vignette: () -> Float,
) : BitmapOverlay() {

    constructor(content: NormalizedRect, background: Rgba, vignette: Float) : this(content, background, { vignette })

    @Volatile private var frameSize: Size? = null
    private var bitmap: Bitmap? = null
    private var drawnVignette = Float.NaN

    override fun configure(videoSize: Size) {
        super.configure(videoSize)
        frameSize = videoSize
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val size = checkNotNull(frameSize) { "configure() must come first" }
        val strength = vignette()
        // Nothing to draw: a transparent pixel costs nothing to upload.
        if (content == NormalizedRect.FULL && strength <= 0f) return nothing
        var target = bitmap
        if (target == null || target.width != size.width || target.height != size.height) {
            // Same size as the frame, so it covers the frame exactly.
            target = createBitmap(size.width, size.height)
            bitmap = target
            drawnVignette = Float.NaN
        }
        if (strength != drawnVignette) {
            target.eraseColor(Color.TRANSPARENT)
            FramePainter.paint(Canvas(target), size.width, size.height, content, background, strength)
            drawnVignette = strength
        }
        return target
    }

    override fun release() {
        super.release()
        bitmap = null
        drawnVignette = Float.NaN
    }

    companion object {
        private val nothing: Bitmap by lazy { createBitmap(1, 1) }

        /** Whether an export needs the decor for [segment]: the preview always has it, as the vignette may change. */
        fun isNeeded(segment: RenderSegment): Boolean = segment.contentRect != NormalizedRect.FULL || segment.vignette > 0f
    }
}
