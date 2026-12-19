package io.github.sophanitkeo.editingapp.media.effects

import androidx.annotation.OptIn
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.GlMatrixTransformation
import io.github.sophanitkeo.editingapp.core.model.FitMode
import io.github.sophanitkeo.editingapp.core.model.Framing
import io.github.sophanitkeo.editingapp.core.render.FramingMath
import io.github.sophanitkeo.editingapp.core.model.Size as PixelSize

/**
 * Places each frame's picture in the [width]×[height] canvas: scaled to fit or fill it as [fit] says, then zoomed in
 * and moved as its clip's framing is at that moment ([framingAt]). It does Media3's `Presentation`'s job and the
 * framing's in one step, so the picture is sampled once, straight from the source, however far it's zoomed in.
 *
 * One of these serves all the clips: Media3 tells it each frame's size just before drawing it.
 *
 * @param framed whether any clip is framed at all. When none is, a frame already the canvas's size needs no work.
 */
@OptIn(UnstableApi::class)
class ClipFraming(
    private val width: Int,
    private val height: Int,
    private val fit: FitMode,
    private val framed: Boolean,
    private val framingAt: (presentationTimeUs: Long) -> Framing,
) : GlMatrixTransformation {
    private var inputWidth = width
    private var inputHeight = height

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        this.inputWidth = inputWidth
        this.inputHeight = inputHeight
        return Size(width, height)
    }

    override fun getGlMatrixArray(presentationTimeUs: Long): FloatArray =
        matrix(PixelSize(inputWidth, inputHeight), PixelSize(width, height), fit, framingAt(presentationTimeUs))

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean =
        !framed && inputWidth == width && inputHeight == height

    companion object {
        /**
         * Where a [picture]-sized frame's picture goes in a [frame]-sized one as [fit] places it and [framing] zooms
         * and moves it: a 4×4 matrix in column order, on OpenGL's coordinates from -1 to 1, with y going up.
         */
        fun matrix(picture: PixelSize, frame: PixelSize, fit: FitMode, framing: Framing): FloatArray {
            val (fittedWidth, fittedHeight) = FramingMath.fittedSize(picture, frame, fit)
            val clamped = FramingMath.clamped(framing, fittedWidth, fittedHeight)
            val scaleX = fittedWidth * clamped.zoom
            val scaleY = fittedHeight * clamped.zoom
            // The focus point goes to the middle; the canvas's y goes down, OpenGL's up.
            val moveX = (1f - 2f * clamped.focusX) * scaleX
            val moveY = (2f * clamped.focusY - 1f) * scaleY
            return floatArrayOf(
                scaleX, 0f, 0f, 0f,
                0f, scaleY, 0f, 0f,
                0f, 0f, 1f, 0f,
                moveX, moveY, 0f, 1f,
            )
        }
    }
}
