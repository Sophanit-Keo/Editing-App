package io.github.sophanitkeo.editingapp.media

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.ImageShape
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.RectF
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.render.LayerLook
import io.github.sophanitkeo.editingapp.media.effects.LayerFrame
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LayerFrameTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun shader(id: Int): String = context.resources.openRawResource(id).bufferedReader().use { it.readText() }

    // A 100×80 frame: a 10 px border around a picture from (10, 20) to (90, 60), showing the middle half of its file.
    private val look = LayerLook(
        shape = ImageShape.RECTANGLE,
        inside = RectF(10f, 20f, 90f, 60f),
        border = 10f,
        borderColor = Rgba(0x80336699.toInt()),
        corner = 6f,
        region = NormalizedRect(0.25f, 0.1f, 0.75f, 0.7f),
    )

    @Test
    fun `the shader has exactly the uniforms the program sets`() {
        val declared = Regex("""^\s*uniform\s+(?:(?:lowp|mediump|highp)\s+)?(\w+)\s+(\w+)\s*;""", RegexOption.MULTILINE)
            .findAll(shader(R.raw.layer_frame_fragment))
            .associate { it.groupValues[2] to it.groupValues[1] }
        assertEquals(LayerFrame.UNIFORM_TYPES, declared)
        // Media3 gives the frame's corners in this attribute.
        assertTrue(Regex("""attribute\s+vec4\s+aFramePosition\s*;""").containsMatchIn(shader(R.raw.layer_frame_vertex)))
    }

    @Test
    fun `the picture's place and the part of the file it shows turn upside down for OpenGL, whose y goes up`() {
        val uniforms = LayerFrame.uniforms(look, 100, 80)
        assertArrayEquals(floatArrayOf(100f, 80f), uniforms.size, 0f)
        // From 20 to 60 down a frame 80 high is from 20 to 60 up it, too: the picture is in the middle.
        assertArrayEquals(floatArrayOf(10f, 20f, 90f, 60f), uniforms.inside, 1e-6f)
        assertArrayEquals(floatArrayOf(0.25f, 0.3f, 0.75f, 0.9f), uniforms.region, 1e-6f)
        assertEquals(10f, uniforms.border)
        assertArrayEquals(floatArrayOf(0x33 / 255f, 0x66 / 255f, 0x99 / 255f, 0x80 / 255f), uniforms.borderColor, 1e-6f)
    }

    @Test
    fun `a picture off the middle goes to the other side of the frame`() {
        val high = look.copy(inside = RectF(10f, 0f, 90f, 40f))
        assertArrayEquals(floatArrayOf(10f, 40f, 90f, 80f), LayerFrame.uniforms(high, 100, 80).inside, 1e-6f)
    }

    @Test
    fun `square corners have no roundness, rounded ones the look's, and a circle is round all the way`() {
        assertEquals(0f, LayerFrame.uniforms(look, 100, 80).corner)
        assertEquals(6f, LayerFrame.uniforms(look.copy(shape = ImageShape.ROUNDED), 100, 80).corner)
        // Half the picture's short side: 40 high.
        assertEquals(20f, LayerFrame.uniforms(look.copy(shape = ImageShape.CIRCLE), 100, 80).corner)
    }
}
