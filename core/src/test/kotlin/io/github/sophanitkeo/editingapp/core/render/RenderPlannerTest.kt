package io.github.sophanitkeo.editingapp.core.render

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.image
import io.github.sophanitkeo.editingapp.core.look.LookMatrix
import io.github.sophanitkeo.editingapp.core.model.AspectRatio
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.CanvasSpec
import io.github.sophanitkeo.editingapp.core.model.ExportSettings
import io.github.sophanitkeo.editingapp.core.model.FilterId
import io.github.sophanitkeo.editingapp.core.model.FitMode
import io.github.sophanitkeo.editingapp.core.model.FrameRateCap
import io.github.sophanitkeo.editingapp.core.model.Look
import io.github.sophanitkeo.editingapp.core.model.MediaKind
import io.github.sophanitkeo.editingapp.core.model.MusicTrack
import io.github.sophanitkeo.editingapp.core.model.Quality
import io.github.sophanitkeo.editingapp.core.model.RectF
import io.github.sophanitkeo.editingapp.core.model.Resolution
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.Size
import io.github.sophanitkeo.editingapp.core.model.VideoCodec
import io.github.sophanitkeo.editingapp.core.project
import io.github.sophanitkeo.editingapp.core.timeline.VideoEdits
import io.github.sophanitkeo.editingapp.core.video
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RenderPlannerTest {
    private val vivid = Look(filter = FilterId.VIVID)
    private val music = MusicTrack(uri = "content://audio/song", sourceDurationUs = 60 * SEC)

    // a: 10 s at half volume; b: 4 s of slow motion (8 s on the timeline) with a filter; c: a 3 s still.
    private val p = project(
        video("a", 10).copy(volume = 0.5f),
        video("b", 4).copy(speed = 0.5f, look = vivid, badge = Badge.SLOW_MO),
        image("c", 3),
    ).copy(clipAudioLevel = 0.8f, music = music)

    @Test
    fun `segments follow the timeline`() {
        val plan = RenderPlanner.plan(p)
        assertEquals(1080, plan.width)
        assertEquals(1920, plan.height)
        assertEquals(FitMode.FILL, plan.fit)
        assertEquals(Rgba.BLACK, plan.background)
        assertEquals(21 * SEC, plan.durationUs)
        assertEquals(listOf(0L, 10 * SEC, 18 * SEC), plan.segments.map { it.timelineStartUs })
        assertEquals(listOf(10 * SEC, 8 * SEC, 3 * SEC), plan.segments.map { it.timelineDurationUs })

        val (a, b, c) = plan.segments
        assertEquals("a", a.clipId)
        assertEquals(0.4f, a.volume, 1e-6f)
        assertFalse(a.removeAudio)
        assertNull(a.colorMatrix)
        assertEquals(LookMatrix.forLook(vivid), b.colorMatrix)
        assertEquals(0.5f, b.speed)
        assertEquals(0L, b.clipStartUs)
        assertEquals(4 * SEC, b.clipEndUs)
        assertEquals(Badge.SLOW_MO, b.badge)
        assertEquals(MediaKind.IMAGE, c.kind)
        assertEquals(0L, c.clipStartUs)
        assertEquals(3 * SEC, c.clipEndUs)
    }

    @Test
    fun `segments keep the full source length for the player`() {
        val trimmed = VideoEdits.trimClip(p, "a", 2 * SEC, 6 * SEC)
        val (a, b, c) = RenderPlanner.plan(trimmed).segments
        assertEquals(2 * SEC, a.clipStartUs)
        assertEquals(6 * SEC, a.clipEndUs)
        assertEquals(10 * SEC, a.sourceDurationUs)
        assertEquals(4 * SEC, b.sourceDurationUs)
        // A still has no source length of its own, so its display time stands in.
        assertEquals(3 * SEC, c.sourceDurationUs)
    }

    @Test
    fun `muted clips drop their audio`() {
        val muted = VideoEdits.setClipAudioLevel(p, 0f)
        assertTrue(RenderPlanner.plan(muted).segments.all { it.removeAudio })
    }

    @Test
    fun `vignette is passed on separately from the colors`() {
        val vignetted = VideoEdits.setLookForAll(p, Look(adjustments = vivid.adjustments.copy(vignette = 0.4f)))
        val segment = RenderPlanner.plan(vignetted).segments.first()
        assertNull(segment.colorMatrix)
        assertEquals(0.4f, segment.vignette)
    }

    @Test
    fun `music covers the timeline with fades of at most half its length`() {
        val plan = assertNotNull(RenderPlanner.plan(p).music)
        assertEquals(21 * SEC, plan.durationUs)
        assertEquals(0L, plan.fadeInUs)
        assertEquals(SEC, plan.fadeOutUs)
        assertEquals(0.8f, plan.volume)
        assertTrue(plan.loop)

        val longFades = p.copy(music = music.copy(fadeInUs = 30 * SEC, fadeOutUs = 30 * SEC))
        val capped = assertNotNull(RenderPlanner.plan(longFades).music)
        assertEquals(10_500_000L, capped.fadeInUs)
        assertEquals(10_500_000L, capped.fadeOutUs)

        val nothingLeft = p.copy(music = music.copy(sourceDurationUs = 5 * SEC, startOffsetUs = 5 * SEC))
        assertNull(RenderPlanner.plan(nothingLeft).music)
        assertNull(RenderPlanner.plan(project().copy(music = music)).music)
    }

    @Test
    fun `preview and export settings`() {
        val preview = RenderPlanner.plan(p, previewShortEdge = 540)
        assertEquals(540, preview.width)
        assertEquals(960, preview.height)

        val settings = ExportSettings(Resolution.P720, FrameRateCap.FPS_60, Quality.HIGH, VideoCodec.HEVC)
        val export = RenderPlanner.plan(p.copy(canvas = CanvasSpec(aspect = AspectRatio.RATIO_16_9)), settings)
        assertEquals(1280, export.width)
        assertEquals(720, export.height)
        assertEquals(60, export.maxFrameRate)
        assertEquals(VideoCodec.HEVC, export.codec)
        // 1280 × 720 pixels × 60 fps × 0.18 bits per pixel × 0.6 for HEVC.
        assertEquals(5_971_968, export.videoBitrateBps)
        // 1080 × 1920 × 30 fps × 0.1 bits per pixel.
        assertEquals(6_220_800, RenderPlanner.plan(p).videoBitrateBps)
    }
}

class CanvasMathTest {

    @Test
    fun `output size for each aspect ratio`() {
        assertEquals(Size(1080, 1920), CanvasMath.outputSize(AspectRatio.RATIO_9_16, 1080))
        assertEquals(Size(1080, 1350), CanvasMath.outputSize(AspectRatio.RATIO_4_5, 1080))
        assertEquals(Size(1080, 1080), CanvasMath.outputSize(AspectRatio.RATIO_1_1, 1080))
        assertEquals(Size(1920, 1080), CanvasMath.outputSize(AspectRatio.RATIO_16_9, 1080))
        assertEquals(Size(720, 900), CanvasMath.outputSize(AspectRatio.RATIO_4_5, 720))
        assertEquals(Size(3840, 2160), CanvasMath.outputSize(AspectRatio.RATIO_16_9, 2160))
    }

    @Test
    fun `sizes are always even`() {
        for (aspect in AspectRatio.entries) {
            for (edge in listOf(541, 719, 1081)) {
                val size = CanvasMath.outputSize(aspect, edge)
                assertTrue(size.width % 2 == 0 && size.height % 2 == 0, "$aspect at $edge gives $size")
            }
        }
        assertFailsWith<IllegalArgumentException> { CanvasMath.outputSize(AspectRatio.RATIO_1_1, 0) }
    }

    @Test
    fun `fit shows everything and fill covers the frame`() {
        val landscape = Size(1920, 1080)
        val portraitFrame = Size(1080, 1920)

        val fit = CanvasMath.placeContent(landscape, portraitFrame, FitMode.FIT)
        assertEquals(0f, fit.left, 0.01f)
        assertEquals(1080f, fit.right, 0.01f)
        assertEquals(656.25f, fit.top, 0.01f)
        assertEquals(1263.75f, fit.bottom, 0.01f)

        val fill = CanvasMath.placeContent(landscape, portraitFrame, FitMode.FILL)
        assertEquals(0f, fill.top, 0.01f)
        assertEquals(1920f, fill.bottom, 0.01f)
        assertEquals(540f, fill.centerX, 0.01f)
        assertEquals(3413.33f, fill.width, 0.01f)

        assertEquals(RectF(0f, 0f, 1080f, 1920f), CanvasMath.placeContent(Size(0, 0), portraitFrame, FitMode.FIT))
    }
}

class ExportMathTest {

    @Test
    fun `bitrate stays within a sensible range`() {
        assertEquals(
            ExportMath.MIN_VIDEO_BITRATE_BPS,
            ExportMath.videoBitrateBps(Size(2, 2), 30, Quality.STANDARD, VideoCodec.H264),
        )
        assertEquals(
            ExportMath.MAX_VIDEO_BITRATE_BPS,
            ExportMath.videoBitrateBps(Size(7680, 4320), 60, Quality.HIGH, VideoCodec.H264),
        )
    }

    @Test
    fun `file size estimate`() {
        // (8 Mbit/s video + 192 kbit/s audio) × 10 s ÷ 8 bits per byte.
        assertEquals(10_240_000L, ExportMath.estimatedFileSizeBytes(10 * SEC, 8_000_000))
        assertEquals(0L, ExportMath.estimatedFileSizeBytes(-SEC, 8_000_000))
    }
}
