package io.github.sophanitkeo.editingapp.media

import androidx.media3.common.C
import androidx.media3.common.audio.GainProcessor
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbMatrix
import androidx.media3.transformer.Composition
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.look.ColorMatrix
import io.github.sophanitkeo.editingapp.core.model.Adjustments
import io.github.sophanitkeo.editingapp.core.model.AspectRatio
import io.github.sophanitkeo.editingapp.core.model.CanvasSpec
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.ExportSettings
import io.github.sophanitkeo.editingapp.core.model.FilterId
import io.github.sophanitkeo.editingapp.core.model.FitMode
import io.github.sophanitkeo.editingapp.core.model.FrameRateCap
import io.github.sophanitkeo.editingapp.core.model.Look
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.MusicTrack
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.render.RenderPlanner
import io.github.sophanitkeo.editingapp.media.effects.LiveLooks
import io.github.sophanitkeo.editingapp.media.effects.TimelineLayer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CompositionFactoryTest {
    private val sec = 1_000_000L
    private val landscape = MediaInfo(width = 1920, height = 1080, frameRate = 30f, hasAudio = true)
    private val portrait = landscape.copy(rotationDegrees = 90)

    // a: 10 s landscape, trimmed to 2..8 s, at half volume. b: 4 s portrait at half speed, with a filter, muted.
    // c: a 3 s still. Fitted on the default 9:16 canvas, with a 5 s song that loops.
    private val project = VideoProject(
        id = "p",
        name = "Test",
        createdAtEpochMs = 0,
        updatedAtEpochMs = 0,
        canvas = CanvasSpec(fit = FitMode.FIT),
        clips = listOf(
            Clip.video("a", "content://media/a", 10 * sec, landscape).copy(trimStartUs = 2 * sec, trimEndUs = 8 * sec, volume = 0.5f),
            Clip.video("b", "content://media/b", 4 * sec, portrait).copy(speed = 0.5f, volume = 0f, look = Look(FilterId.VIVID)),
            Clip.image("c", "content://media/c", 3 * sec),
        ),
        music = MusicTrack(uri = "content://audio/song", sourceDurationUs = 5 * sec, volume = 0.8f),
        export = ExportSettings(frameRate = FrameRateCap.FPS_60),
    )

    private fun preview(): Composition = CompositionFactory.create(RenderPlanner.plan(project), Purpose.PREVIEW)

    @Test
    fun `clips play in order with their trims, speed and sound`() {
        val main = preview().sequences[0]
        assertEquals(setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO), main.trackTypes)
        val (a, b, c) = main.editedMediaItems
        assertEquals(listOf("a", "b", "c"), main.editedMediaItems.map { it.mediaItem.mediaId })

        assertEquals(2 * sec, a.mediaItem.clippingConfiguration.startPositionUs)
        assertEquals(8 * sec, a.mediaItem.clippingConfiguration.endPositionUs)
        assertEquals(10 * sec, a.durationUs)
        assertTrue(a.effects.audioProcessors.single() is GainProcessor)
        assertFalse(a.removeAudio)
        assertEquals(1f, a.speedProvider.getSpeed(0))

        assertEquals(0.5f, b.speedProvider.getSpeed(0))
        assertTrue(b.removeAudio)
        assertTrue(b.effects.audioProcessors.isEmpty())

        assertEquals(3_000L, c.mediaItem.localConfiguration!!.imageDurationMs)
        assertEquals(3 * sec, c.durationUs)
        assertEquals(CompositionFactory.PREVIEW_IMAGE_FRAME_RATE, c.frameRate)
        assertEquals(C.RATE_UNSET_INT, a.frameRate)
    }

    @Test
    fun `every clip is scaled to the canvas, with its look and bars where needed`() {
        val (a, b, c) = preview().sequences[0].editedMediaItems
        for (item in listOf(a, b, c)) {
            val scale = item.effects.videoEffects.first() as Presentation
            val output = scale.configure(1920, 1080)
            assertEquals(1080, output.width)
            assertEquals(1920, output.height)
        }
        assertTrue(a.effects.videoEffects.none { it is RgbMatrix })
        assertTrue(b.effects.videoEffects.any { it is RgbMatrix })
        // The landscape clip leaves bars above and below; the portrait one fills the canvas.
        assertTrue(a.effects.videoEffects.last() is OverlayEffect)
        assertTrue(b.effects.videoEffects.none { it is OverlayEffect })
    }

    @Test
    fun `export caps the frame rate`() {
        val export = CompositionFactory.create(RenderPlanner.plan(project), Purpose.EXPORT)
        assertTrue(export.sequences[0].editedMediaItems.all { it.frameRate == 60 })
    }

    @Test
    fun `music repeats in pieces that cover the timeline`() {
        // 6 s + 8 s + 3 s of clips need 17 s of music: three plays of the 5 s song and 2 s of a fourth.
        val music = preview().sequences[1]
        assertEquals(setOf(C.TRACK_TYPE_AUDIO), music.trackTypes)
        assertEquals(4, music.editedMediaItems.size)
        assertTrue(music.editedMediaItems.all { it.effects.audioProcessors.single() is GainProcessor })
        assertEquals(2 * sec, music.editedMediaItems.last().mediaItem.clippingConfiguration.endPositionUs)
        assertTrue(music.editedMediaItems.all { it.durationUs == 5 * sec })
    }

    @Test
    fun `hdr becomes sdr, and a timeline layer covers the whole composition`() {
        assertEquals(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL, preview().hdrMode)
        assertTrue(preview().effects.videoEffects.isEmpty())

        val layer = object : TimelineLayer {
            override fun frameKey(timelineUs: Long): Any = 0
            override fun draw(canvas: android.graphics.Canvas, timelineUs: Long) = Unit
        }
        val withLayer = CompositionFactory.create(RenderPlanner.plan(project), Purpose.PREVIEW, layer)
        assertTrue(withLayer.effects.videoEffects.single() is OverlayEffect)
    }

    @Test
    fun `projects without music have one sequence`() {
        val quiet = CompositionFactory.create(RenderPlanner.plan(project.copy(music = null)), Purpose.PREVIEW)
        assertEquals(1, quiet.sequences.size)
    }

    @Test
    fun `a preview reads looks as it plays, so they change without a new composition`() {
        val plan = RenderPlanner.plan(project)
        val looks = LiveLooks().apply { set(plan) }
        val items = CompositionFactory.create(plan, Purpose.PREVIEW, liveLooks = looks).sequences[0].editedMediaItems
        // Every clip can take colors and a vignette, even one that has neither yet.
        for (item in items) {
            assertEquals(1, item.effects.videoEffects.count { it is RgbMatrix })
            assertTrue(item.effects.videoEffects.last() is OverlayEffect)
        }
        val colors = items[0].effects.videoEffects.filterIsInstance<RgbMatrix>().single()
        assertArrayEquals(ColorMatrix.IDENTITY.toMedia3RgbMatrix(), colors.getMatrix(0, false), 0f)

        val graded = project.copy(clips = project.clips.map { it.copy(look = Look(FilterId.GOLDEN_HOUR)) })
        val gradedPlan = RenderPlanner.plan(graded)
        looks.set(gradedPlan)
        assertArrayEquals(gradedPlan.segments[0].colorMatrix!!.toMedia3RgbMatrix(), colors.getMatrix(33_333, false), 0f)
    }

    @Test
    fun `only new looks show without loading the project again`() {
        val shown = RenderPlanner.plan(project)
        assertEquals(PreviewChange.RELOAD, PreviewChange.between(null, shown))
        // Overlays are drawn over the player, not by it.
        val withText = project.copy(overlays = listOf(TextOverlay("t", 0, sec, text = "GO")))
        assertEquals(PreviewChange.NONE, PreviewChange.between(shown, RenderPlanner.plan(withText)))

        val graded = project.copy(
            clips = project.clips.map { it.copy(look = Look(FilterId.MATTE, adjustments = Adjustments(vignette = 0.5f))) },
        )
        assertEquals(PreviewChange.LOOKS, PreviewChange.between(shown, RenderPlanner.plan(graded)))

        val louder = project.copy(clips = project.clips.map { it.copy(volume = 1f) })
        assertEquals(PreviewChange.RELOAD, PreviewChange.between(shown, RenderPlanner.plan(louder)))
        val square = project.copy(canvas = project.canvas.copy(aspect = AspectRatio.RATIO_1_1))
        assertEquals(PreviewChange.RELOAD, PreviewChange.between(shown, RenderPlanner.plan(square)))
    }
}
