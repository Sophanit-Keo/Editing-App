package io.github.sophanitkeo.editingapp.media.effects

import android.graphics.Bitmap
import android.graphics.Canvas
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
 * A clip's bars, in the canvas background color, and its vignette. Both stay the same for the whole clip, so the
 * bitmap is drawn and uploaded once.
 */
@OptIn(UnstableApi::class)
class FrameDecor(
    private val content: NormalizedRect,
    private val background: Rgba,
    private val vignette: Float,
) : BitmapOverlay() {

    @Volatile private var frameSize: Size? = null
    private var bitmap: Bitmap? = null

    override fun configure(videoSize: Size) {
        super.configure(videoSize)
        frameSize = videoSize
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val size = checkNotNull(frameSize) { "configure() must come first" }
        bitmap?.takeIf { it.width == size.width && it.height == size.height }?.let { return it }
        // Same size as the frame, so it covers the frame exactly.
        return createBitmap(size.width, size.height).also {
            FramePainter.paint(Canvas(it), size.width, size.height, content, background, vignette)
            bitmap = it
        }
    }

    override fun release() {
        super.release()
        bitmap = null
    }

    companion object {
        fun isNeeded(segment: RenderSegment): Boolean = segment.contentRect != NormalizedRect.FULL || segment.vignette > 0f
    }
}
