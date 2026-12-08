package io.github.sophanitkeo.editingapp.media

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.TransitionType
import io.github.sophanitkeo.editingapp.core.render.TransitionFrame
import io.github.sophanitkeo.editingapp.media.effects.ClipFinish
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ClipFinishTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun shader(id: Int): String = context.resources.openRawResource(id).bufferedReader().use { it.readText() }

    @Test
    fun `the shader has exactly the uniforms the program sets`() {
        val declared = Regex("""^\s*uniform\s+(?:(?:lowp|mediump|highp)\s+)?(\w+)\s+(\w+)\s*;""", RegexOption.MULTILINE)
            .findAll(shader(R.raw.clip_finish_fragment))
            .associate { it.groupValues[2] to it.groupValues[1] }
        assertEquals(ClipFinish.UNIFORM_TYPES, declared)
        // Media3 gives the frame's corners in this attribute.
        assertTrue(Regex("""attribute\s+vec4\s+aFramePosition\s*;""").containsMatchIn(shader(R.raw.clip_finish_vertex)))
    }

    @Test
    fun `the shader numbers transitions as the program does`() {
        val codes = Regex("""const\s+int\s+(\w+)\s*=\s*(\d+)\s*;""").findAll(shader(R.raw.clip_finish_fragment))
            .associate { it.groupValues[1] to it.groupValues[2].toInt() }
        TransitionType.entries.forEach { type -> assertEquals(type.name, ClipFinish.code(type), codes[type.name]) }
    }

    @Test
    fun `a plain frame has no bars, no vignette and no transition`() {
        val uniforms = ClipFinish.uniforms(ClipFinish.Frame.PLAIN, Rgba.BLACK, 720, 1280)
        assertArrayEquals(floatArrayOf(720f, 1280f), uniforms.size, 0f)
        assertArrayEquals(floatArrayOf(0f, 0f, 1f, 1f), uniforms.content, 0f)
        assertArrayEquals(floatArrayOf(0f, 0f, 0f), uniforms.background, 0f)
        assertEquals(0f, uniforms.vignette)
        assertEquals(0, uniforms.type)
        assertEquals(0f, uniforms.amount)
    }

    @Test
    fun `the picture's place turns upside down for OpenGL, whose y goes up`() {
        // A picture in the top half of the canvas is in the top half of the texture: y from 0.5 to 1.
        val frame = ClipFinish.Frame(NormalizedRect(0.1f, 0f, 0.9f, 0.5f), vignette = 0.4f, transition = null)
        val uniforms = ClipFinish.uniforms(frame, Rgba(0xFF336699.toInt()), 100, 200)
        assertArrayEquals(floatArrayOf(0.1f, 0.5f, 0.9f, 1f), uniforms.content, 1e-6f)
        assertArrayEquals(floatArrayOf(0x33 / 255f, 0x66 / 255f, 0x99 / 255f), uniforms.background, 1e-6f)
        assertEquals(0.4f, uniforms.vignette)
    }

    @Test
    fun `a transition tells the shader which, how far along and which side of the cut`() {
        val leaving = ClipFinish.Frame(NormalizedRect.FULL, 0f, TransitionFrame(TransitionType.WHIP, 0.25f, arriving = false))
        val out = ClipFinish.uniforms(leaving, Rgba.BLACK, 100, 100)
        assertEquals(ClipFinish.code(TransitionType.WHIP), out.type)
        assertEquals(0.25f, out.amount)
        assertEquals(-1f, out.side)

        val arriving = leaving.copy(transition = TransitionFrame(TransitionType.SPIN, 1f, arriving = true))
        val into = ClipFinish.uniforms(arriving, Rgba.BLACK, 100, 100)
        assertEquals(ClipFinish.code(TransitionType.SPIN), into.type)
        assertEquals(1f, into.amount)
        assertEquals(1f, into.side)
    }

    @Test
    fun `every transition has its own number, and 0 is none`() {
        val codes = TransitionType.entries.map(ClipFinish::code)
        assertEquals(codes.distinct(), codes)
        assertFalse(0 in codes)
    }
}
