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
import io.github.sophanitkeo.editingapp.core.model.ImageShape
import io.github.sophanitkeo.editingapp.core.render.LayerLook
import java.io.IOException
import kotlin.math.min

/**
 * Frames a picture-in-picture layer's video or photo, on the GPU: the part of each frame its [look] shows, in a frame
 * of its own [width]×[height] pixels, shaped and bordered as the layer is. Outside the shape the frame is clear, for
 * the compositor to lay it over the main video. The shaders are `res/raw/layer_frame_vertex.glsl` and
 * `layer_frame_fragment.glsl`.
 */
@OptIn(UnstableApi::class)
class LayerFrame(private val look: LayerLook, private val width: Int, private val height: Int) : GlEffect {

    /** The shader's settings, as [Program] gives them to the GPU. They're the same for every frame. */
    internal class Uniforms(
        val size: FloatArray,
        val inside: FloatArray,
        val region: FloatArray,
        val corner: Float,
        val border: Float,
        val borderColor: FloatArray,
    )

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        Program(context, useHdr, uniforms(look, width, height), Size(width, height))

    private class Program(
        context: Context,
        useHdr: Boolean,
        private val uniforms: Uniforms,
        private val outputSize: Size,
    ) : BaseGlShaderProgram(useHdr, 1) {

        private val glProgram = try {
            GlProgram(context, R.raw.layer_frame_vertex, R.raw.layer_frame_fragment)
        } catch (e: IOException) {
            throw VideoFrameProcessingException(e)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }

        init {
            // The whole frame, from -1 to 1 both ways.
            glProgram.setBufferAttribute(
                "aFramePosition",
                GlUtil.getNormalizedCoordinateBounds(),
                GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE,
            )
        }

        override fun configure(inputWidth: Int, inputHeight: Int): Size = outputSize

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            try {
                glProgram.use()
                glProgram.setSamplerTexIdUniform(TEXTURE, inputTexId, 0)
                glProgram.setFloatsUniform(SIZE, uniforms.size)
                glProgram.setFloatsUniform(INSIDE, uniforms.inside)
                glProgram.setFloatsUniform(REGION, uniforms.region)
                glProgram.setFloatUniform(CORNER, uniforms.corner)
                glProgram.setFloatUniform(BORDER, uniforms.border)
                glProgram.setFloatsUniform(BORDER_COLOR, uniforms.borderColor)
                glProgram.bindAttributesAndUniforms()
                // Clear pixels must stay clear: nothing of the last frame may show through.
                GLES20.glClearColor(0f, 0f, 0f, 0f)
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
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
        const val INSIDE = "uInside"
        const val REGION = "uRegion"
        const val CORNER = "uCorner"
        const val BORDER = "uBorder"
        const val BORDER_COLOR = "uBorderColor"

        /** Every uniform the fragment shader has, with its GLSL type: the program sets each of them for each frame. */
        val UNIFORM_TYPES: Map<String, String> = mapOf(
            TEXTURE to "sampler2D",
            SIZE to "vec2",
            INSIDE to "vec4",
            REGION to "vec4",
            CORNER to "float",
            BORDER to "float",
            BORDER_COLOR to "vec4",
        )

        /** The shader's settings for [look] in a [width]×[height] frame. OpenGL's y goes up; the look's goes down. */
        fun uniforms(look: LayerLook, width: Int, height: Int): Uniforms {
            val inside = look.inside
            val region = look.region
            val corner = when (look.shape) {
                ImageShape.RECTANGLE -> 0f
                ImageShape.ROUNDED -> look.corner
                ImageShape.CIRCLE -> min(inside.width, inside.height) / 2f
            }
            val color = look.borderColor
            return Uniforms(
                size = floatArrayOf(width.toFloat(), height.toFloat()),
                inside = floatArrayOf(inside.left, height - inside.bottom, inside.right, height - inside.top),
                region = floatArrayOf(region.left, 1f - region.bottom, region.right, 1f - region.top),
                corner = corner,
                border = look.border,
                borderColor = floatArrayOf(color.red / 255f, color.green / 255f, color.blue / 255f, color.alpha / 255f),
            )
        }
    }
}
