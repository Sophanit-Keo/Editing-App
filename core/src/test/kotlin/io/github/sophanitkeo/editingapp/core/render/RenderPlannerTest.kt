package io.github.sophanitkeo.editingapp.core.render

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.image
import io.github.sophanitkeo.editingapp.core.look.LookMatrix
import io.github.sophanitkeo.editingapp.core.model.AspectRatio
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.CanvasSpec
import io.github.sophanitkeo.editingapp.core.model.ClipKeyframes
import io.github.sophanitkeo.editingapp.core.model.ClipTime
import io.github.sophanitkeo.editingapp.core.model.ExportSettings
import io.github.sophanitkeo.editingapp.core.model.FilterId
import io.github.sophanitkeo.editingapp.core.model.FitMode
import io.github.sophanitkeo.editingapp.core.model.FrameRateCap
import io.github.sophanitkeo.editingapp.core.model.Framing
import io.github.sophanitkeo.editingapp.core.model.Key
import io.github.sophanitkeo.editingapp.core.model.Look
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.MediaKind
import io.github.sophanitkeo.editingapp.core.model.MusicTrack
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.Player
import io.github.sophanitkeo.editingapp.core.model.Quality
import io.github.sophanitkeo.editingapp.core.model.RectF
import io.github.sophanitkeo.editingapp.core.model.Resolution
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.ScoreEvent
import io.github.sophanitkeo.editingapp.core.model.ScoreboardOverlay
import io.github.sophanitkeo.editingapp.core.model.Size
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.VideoCodec
import io.github.sophanitkeo.editingapp.core.photoLayer
import io.github.sophanitkeo.editingapp.core.project
import io.github.sophanitkeo.editingapp.core.timeline.VideoEdits
import io.github.sophanitkeo.editingapp.core.video
import io.github.sophanitkeo.editingapp.core.videoLayer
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
    fun `segments carry the clips' framing and keyframes, with volumes at the clip audio level`() {
        val keys = ClipKeyframes(
            framing = listOf(Key(2 * SEC, Framing(2f)), Key(0, Framing.NONE)),
            look = listOf(Key(0, vivid)),
            volume = listOf(Key(0, 1f), Key(SEC, 0.5f)),
        )
        val keyed = p.copy(clips = listOf(p.clips[0].copy(framing = Framing(1.5f), keyframes = keys)) + p.clips.drop(1))
        val (a, b) = RenderPlanner.plan(keyed).segments
        assertEquals(Framing(1.5f), a.framing)
        // In time order.
        assertEquals(listOf(0L, 2 * SEC), a.framingKeys.map { it.atUs })
        assertEquals(listOf(Key(0, vivid)), a.lookKeys)
        assertEquals(listOf(0.8f, 0.4f), a.volumeKeys.map { it.value })
        assertEquals(Framing.NONE, b.framing)
        assertTrue(b.framingKeys.isEmpty() && b.lookKeys.isEmpty() && b.volumeKeys.isEmpty())
        // b plays its source at half speed.
        assertEquals(SEC, b.sourceUs(2 * SEC))
    }

    @Test
    fun `a video with speed keyframes plays through its ramp, and a photo's are left out`() {
        val keys = listOf(Key(2 * SEC, 0.25f), Key(SEC, 1f))
        val ramped = p.copy(clips = listOf(p.clips[0].copy(keyframes = ClipKeyframes(speed = keys)), p.clips[2]))
        val (a, c) = RenderPlanner.plan(ramped).segments
        // In time order, and the segment as long as its ramp makes it.
        assertEquals(listOf(SEC, 2 * SEC), a.speedKeys.map { it.atUs })
        val ramp = assertNotNull(a.ramp)
        assertEquals(ramp.durationUs, a.timelineDurationUs)
        assertEquals(a.timelineDurationUs, c.timelineStartUs)
        // Normal speed for its first second, then slower and slower.
        assertEquals(SEC / 2, a.sourceUs(SEC / 2))
        assertEquals(ramp.sourceUs(5 * SEC), a.sourceUs(5 * SEC))
        assertTrue(a.sourceUs(5 * SEC) < 3 * SEC)

        val photo = p.clips[2].copy(keyframes = ClipKeyframes(speed = keys))
        val still = RenderPlanner.plan(p.copy(clips = listOf(photo))).segments.single()
        assertTrue(still.speedKeys.isEmpty())
        assertNull(still.ramp)
        assertEquals(3 * SEC, still.timelineDurationUs)
    }

    @Test
    fun `a clip with volume keyframes is silent only where they all are`() {
        val rising = p.clips[0].copy(volume = 0f, keyframes = ClipKeyframes(volume = listOf(Key(0, 0f), Key(SEC, 0.5f))))
        assertFalse(RenderPlanner.plan(p.copy(clips = listOf(rising))).segments[0].removeAudio)
        val silent = rising.copy(volume = 1f, keyframes = ClipKeyframes(volume = listOf(Key(0, 0f))))
        assertTrue(RenderPlanner.plan(p.copy(clips = listOf(silent))).segments[0].removeAudio)
    }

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
    fun `fitted clips report where the picture lands`() {
        val landscape = video("a", 5).copy(media = MediaInfo(width = 1920, height = 1080))
        // Phones store portrait video as rotated landscape.
        val portrait = video("b", 5).copy(media = MediaInfo(width = 1920, height = 1080, rotationDegrees = 90))
        val unknown = video("c", 5)
        val fitted = project(landscape, portrait, unknown).copy(canvas = CanvasSpec(fit = FitMode.FIT))

        val (a, b, c) = RenderPlanner.plan(fitted).segments
        assertEquals(0f, a.contentRect.left, 1e-4f)
        assertEquals(1f, a.contentRect.right, 1e-4f)
        assertEquals(656.25f / 1920f, a.contentRect.top, 1e-4f)
        assertEquals(1263.75f / 1920f, a.contentRect.bottom, 1e-4f)
        assertEquals(NormalizedRect.FULL, b.contentRect)
        assertEquals(NormalizedRect.FULL, c.contentRect)

        val filled = fitted.copy(canvas = CanvasSpec(fit = FitMode.FILL))
        assertTrue(RenderPlanner.plan(filled).segments.all { it.contentRect == NormalizedRect.FULL })
    }

    @Test
    fun `overlays drawn over the video are not part of the plan, so editing them never reloads the player`() {
        val withOverlays = p.copy(
            overlays = listOf(
                TextOverlay("t", 0, 2 * SEC, text = "GO"),
                ScoreboardOverlay("s", 0, 5 * SEC),
            ),
            scoreEvents = listOf(ScoreEvent("e", "s", ClipTime(p.clips.first().id, SEC), Player.A)),
        )

        assertEquals(RenderPlanner.plan(p), RenderPlanner.plan(withOverlays))
    }

    @Test
    fun `videos and photos layered over the video are part of the plan, bottom to top`() {
        val layered = p.copy(
            overlays = listOf(
                videoLayer(id = "under"),
                TextOverlay("t", 0, 2 * SEC, text = "GO"),
                photoLayer(id = "over"),
                // Past the end of the 21 s timeline.
                videoLayer(id = "late").copy(startUs = 30 * SEC, endUs = 32 * SEC),
            ),
        )
        val plan = RenderPlanner.plan(layered)
        assertEquals(listOf("under", "over"), plan.layers.map { it.overlay.id })
        assertEquals(RenderPlanner.plan(p), plan.copy(layers = emptyList()))
        // Sized for the plan's canvas.
        assertEquals(minOf(plan.width, plan.height) / 2f, plan.layers.first().frame.width, 1e-3f)
        assertTrue(RenderPlanner.plan(p).layers.isEmpty())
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

    @Test
    fun `stills are decoded as large as the frame shows them`() {
        val photo = Size(4000, 3000)
        val frame = Size(720, 1280)
        // Fitted, the photo spans the frame's width; filling, its height, with the sides cut off.
        assertEquals(Size(720, 540), CanvasMath.stillSize(photo, frame, FitMode.FIT, 4096))
        assertEquals(Size(1707, 1280), CanvasMath.stillSize(photo, frame, FitMode.FILL, 4096))
        // Exact fits don't gain a pixel from rounding.
        assertEquals(Size(960, 1280), CanvasMath.stillSize(Size(3000, 4000), frame, FitMode.FILL, 4096))
    }

    @Test
    fun `stills are never decoded larger than they are, or than the limit`() {
        assertEquals(Size(400, 300), CanvasMath.stillSize(Size(400, 300), Size(1080, 1920), FitMode.FILL, 4096))
        // A panorama filling a portrait frame would need 7680 pixels across.
        assertEquals(Size(4096, 683), CanvasMath.stillSize(Size(12000, 2000), Size(720, 1280), FitMode.FILL, 4096))
        assertEquals(Size(0, 0), CanvasMath.stillSize(Size(0, 0), Size(720, 1280), FitMode.FIT, 4096))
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

class MusicPlanTest {
    private fun plan(
        sourceUs: Long = 60 * SEC,
        offsetUs: Long = 0,
        volume: Float = 1f,
        fadeInUs: Long = 0,
        fadeOutUs: Long = 0,
        loop: Boolean = true,
        durationUs: Long = 21 * SEC,
    ) = MusicPlan("content://audio/song", sourceUs, offsetUs, volume, fadeInUs, fadeOutUs, loop, durationUs)

    @Test
    fun `a long enough song plays once from its start offset`() {
        val music = plan(offsetUs = 5 * SEC)
        assertEquals(listOf(MusicPiece(5 * SEC, 26 * SEC, 0)), music.pieces)
        assertEquals(21 * SEC, music.playedUs)
    }

    @Test
    fun `a short song repeats from its start offset to cover the timeline`() {
        // 8 s of song for 21 s of video.
        val music = plan(sourceUs = 10 * SEC, offsetUs = 2 * SEC)
        assertEquals(
            listOf(
                MusicPiece(2 * SEC, 10 * SEC, 0),
                MusicPiece(2 * SEC, 10 * SEC, 8 * SEC),
                MusicPiece(2 * SEC, 7 * SEC, 16 * SEC),
            ),
            music.pieces,
        )
        assertEquals(21 * SEC, music.playedUs)
    }

    @Test
    fun `a short song that doesn't loop ends early and fades out at its own end`() {
        val music = plan(sourceUs = 8 * SEC, fadeOutUs = 2 * SEC, loop = false)
        assertEquals(listOf(MusicPiece(0, 8 * SEC, 0)), music.pieces)
        assertEquals(8 * SEC, music.playedUs)
        assertEquals(0.5f, music.gainAt(7 * SEC), 1e-6f)
        assertEquals(0f, music.gainAt(10 * SEC))
    }

    @Test
    fun `slivers and very short songs make no extra pieces`() {
        // Two plays of a 10.49 s song leave 20 ms of the 21 s timeline, too little for a third piece.
        val sliver = plan(sourceUs = 10_490_000L)
        assertEquals(2, sliver.pieces.size)
        assertEquals(20_980_000L, sliver.playedUs)
        // A half-second song plays once rather than 42 times.
        assertEquals(1, plan(sourceUs = 500_000L).pieces.size)
        assertTrue(plan(sourceUs = 5 * SEC, offsetUs = 5 * SEC).pieces.isEmpty())
    }

    @Test
    fun `fades scale the volume and reach silence at the ends`() {
        val music = plan(volume = 0.8f, fadeInUs = 2 * SEC, fadeOutUs = 4 * SEC)
        assertEquals(0f, music.gainAt(0))
        assertEquals(0.4f, music.gainAt(SEC), 1e-6f)
        assertEquals(0.8f, music.gainAt(10 * SEC), 1e-6f)
        // 3 s left of a 4 s fade.
        assertEquals(0.6f, music.gainAt(18 * SEC), 1e-6f)
        assertEquals(0f, music.gainAt(21 * SEC))
    }

    @Test
    fun `full-volume stretches are reported so audio processing can skip them`() {
        assertNull(plan(volume = 0.5f).unityUntilUs(5 * SEC))
        assertEquals(Long.MAX_VALUE, plan().unityUntilUs(0))

        val faded = plan(fadeInUs = 2 * SEC, fadeOutUs = 4 * SEC)
        assertNull(faded.unityUntilUs(SEC))
        assertEquals(17 * SEC + 1, faded.unityUntilUs(2 * SEC))
        assertEquals(17 * SEC + 1, faded.unityUntilUs(17 * SEC))
        assertNull(faded.unityUntilUs(17 * SEC + 1))
    }
}
