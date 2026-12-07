package io.github.sophanitkeo.editingapp.media.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.annotation.OptIn
import androidx.core.graphics.createBitmap
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay

/** Something drawn over the video that depends only on the moment of the timeline, such as a score or a clock. */
interface TimelineLayer {
    /**
     * A value that is equal for two moments exactly when they look the same. The overlay redraws, and uploads a
     * new picture to the GPU, only when it changes.
     */
    fun frameKey(timelineUs: Long): Any?

    /** Draws the moment [timelineUs] onto a transparent canvas the size of the video frame. */
    fun draw(canvas: Canvas, timelineUs: Long)
}

/** Shows a [TimelineLayer] over every frame of a composition. */
@OptIn(UnstableApi::class)
class TimelineOverlay(private val layer: TimelineLayer) : BitmapOverlay() {

    @Volatile private var frameSize: Size? = null
    private var bitmap: Bitmap? = null
    private var canvas: Canvas? = null
    private var drawnKey: Any? = NOTHING_DRAWN

    override fun configure(videoSize: Size) {
        super.configure(videoSize)
        frameSize = videoSize
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val size = checkNotNull(frameSize) { "configure() must come first" }
        var target = bitmap
        var targetCanvas = canvas
        if (target == null || targetCanvas == null || target.width != size.width || target.height != size.height) {
            target = createBitmap(size.width, size.height)
            targetCanvas = Canvas(target)
            bitmap = target
            canvas = targetCanvas
            drawnKey = NOTHING_DRAWN
        }
        val timelineUs = timelineUsFor(presentationTimeUs)
        val key = layer.frameKey(timelineUs)
        if (key != drawnKey) {
            target.eraseColor(Color.TRANSPARENT)
            layer.draw(targetCanvas, timelineUs)
            drawnKey = key
        }
        return target
    }

    override fun release() {
        super.release()
        bitmap = null
        canvas = null
        drawnKey = NOTHING_DRAWN
    }

    companion object {
        private val NOTHING_DRAWN = Any()

        /**
         * The moment of the timeline a frame shows. Media3 gives effects on the whole composition each frame's
         * position in the composition, which is the timeline, at any clip speed. This is the one place that relies
         * on it; the device test `TimestampProbeTest` checks it.
         */
        fun timelineUsFor(presentationTimeUs: Long): Long = presentationTimeUs
    }
}
