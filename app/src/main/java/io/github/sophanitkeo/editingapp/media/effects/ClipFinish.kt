package io.github.sophanitkeo.editingapp.media.effects

import android.content.Context
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.TransitionType
import io.github.sophanitkeo.editingapp.core.render.TransitionFrame
import java.io.IOException

/**
 * The finish of every frame of a composition's clips, drawn on the GPU in one pass: the bars around a picture that
 * doesn't fill the frame, in the canvas [background] color; its clip's vignette; and the transitions between clips.
 * One of these serves all the clips, reading how to finish each frame from [frameAt] as it's drawn, so nothing is
 * set up again at a cut.
 *
 * It comes after Media3's `Presentation`, which places each picture in the frame and leaves the frame clear around
 * it: the bars show through there. The shaders are `res/raw/clip_finish_vertex.glsl` and `clip_finish_fragment.glsl`.
 *
 * @param frameAt how to finish the frame at a composition time.
 */
@OptIn(UnstableApi::class)
class ClipFinish(
    private val background: Rgba,
    private val frameAt: (presentationTimeUs: Long) -> Frame,
) : GlEffect {

    /**
     * How to finish one frame: where its picture is, in canvas fractions; how strong its vignette is, from 0 to 1;
     * and the transition it's in, if any.
     */
    data class Frame(val content: NormalizedRect, val vignette: Float, val transition: TransitionFrame?) {
        companion object {
            /** No bars, no vignette and no transition. */
            val PLAIN = Frame(NormalizedRect.FULL, 0f, null)
        }
    }

    /** The shader's settings for one frame, as [Program] gives them to the GPU. */
    internal class Uniforms(
        val size: FloatArray,
        val content: FloatArray,
        val background: FloatArray,
        val vignette: Float,
        val type: Int,
        val amount: Float,
        val side: Float,
    )

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        Program(context, useHdr, background, frameAt)

    private class Program(
        context: Context,
        useHdr: Boolean,
        private val background: Rgba,
        private val frameAt: (Long) -> Frame,
    ) : BaseGlShaderProgram(useHdr, 1) {

        private val glProgram = try {
            GlProgram(context, R.raw.clip_finish_vertex, R.raw.clip_finish_fragment)
        } catch (e: IOException) {
            throw VideoFrameProcessingException(e)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }

        private var width = 0
        private var height = 0

        init {
            // The whole frame, from -1 to 1 both ways.
            glProgram.setBufferAttribute(
                "aFramePosition",
                GlUtil.getNormalizedCoordinateBounds(),
                GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE,
            )
        }

        override fun configure(inputWidth: Int, inputHeight: Int): Size {
            width = inputWidth
            height = inputHeight
            return Size(inputWidth, inputHeight)
        }

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            val uniforms = uniforms(frameAt(presentationTimeUs), background, width, height)
            try {
                glProgram.use()
                glProgram.setSamplerTexIdUniform(TEXTURE, inputTexId, 0)
                glProgram.setFloatsUniform(SIZE, uniforms.size)
                glProgram.setFloatsUniform(CONTENT, uniforms.content)
                glProgram.setFloatsUniform(BACKGROUND, uniforms.background)
                glProgram.setFloatUniform(VIGNETTE, uniforms.vignette)
                glProgram.setIntUniform(TYPE, uniforms.type)
                glProgram.setFloatUniform(AMOUNT, uniforms.amount)
                glProgram.setFloatUniform(SIDE, uniforms.side)
                glProgram.bindAttributesAndUniforms()
                // Four vertices in a strip: the frame's two triangles.
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e, presentationTimeUs)
            }
        }

        override fun release() {
            super.release()
            try {
                glProgram.delete()
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e)
            }
        }
    }

    internal companion object {
        const val TEXTURE = "uTexSampler"
        const val SIZE = "uSize"
        const val CONTENT = "uContent"
        const val BACKGROUND = "uBackground"
        const val VIGNETTE = "uVignette"
        const val TYPE = "uType"
        const val AMOUNT = "uAmount"
        const val SIDE = "uSide"

        /** Every uniform the fragment shader has, with its GLSL type: the program sets each of them for each frame. */
        val UNIFORM_TYPES: Map<String, String> = mapOf(
            TEXTURE to "sampler2D",
            SIZE to "vec2",
            CONTENT to "vec4",
            BACKGROUND to "vec3",
            VIGNETTE to "float",
            TYPE to "int",
            AMOUNT to "float",
            SIDE to "float",
        )

        /** The shader's settings for [frame] in a [width]×[height] frame of video. */
        fun uniforms(frame: Frame, background: Rgba, width: Int, height: Int): Uniforms {
            val content = frame.content
            val transition = frame.transition
            return Uniforms(
                size = floatArrayOf(width.toFloat(), height.toFloat()),
                // OpenGL's y goes up, the canvas's goes down.
                content = floatArrayOf(content.left, 1f - content.bottom, content.right, 1f - content.top),
                background = floatArrayOf(background.red / 255f, background.green / 255f, background.blue / 255f),
                vignette = frame.vignette.coerceIn(0f, 1f),
                type = transition?.type?.let(::code) ?: NONE,
                amount = transition?.amount?.coerceIn(0f, 1f) ?: 0f,
                side = if (transition?.arriving == true) 1f else -1f,
            )
        }

        /** How the fragment shader numbers transitions. */
        fun code(type: TransitionType): Int = when (type) {
            TransitionType.FADE -> 1
            TransitionType.FLASH -> 2
            TransitionType.ZOOM -> 3
            TransitionType.WHIP -> 4
            TransitionType.SPIN -> 5
            TransitionType.BLUR -> 6
        }

        private const val NONE = 0
    }
}
