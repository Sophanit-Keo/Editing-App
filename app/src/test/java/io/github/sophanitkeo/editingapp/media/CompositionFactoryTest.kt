package io.github.sophanitkeo.editingapp.media

import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.VideoCompositorSettings
import androidx.media3.common.audio.GainProcessor
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbMatrix
import androidx.media3.transformer.Composition
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.model.Adjustments
import io.github.sophanitkeo.editingapp.core.model.AspectRatio
import io.github.sophanitkeo.editingapp.core.model.CanvasSpec
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.Easing
import io.github.sophanitkeo.editingapp.core.model.ClipKeyframes
import io.github.sophanitkeo.editingapp.core.model.ExportSettings
import io.github.sophanitkeo.editingapp.core.model.FilterId
import io.github.sophanitkeo.editingapp.core.model.FitMode
import io.github.sophanitkeo.editingapp.core.model.FrameRateCap
import io.github.sophanitkeo.editingapp.core.model.Framing
import io.github.sophanitkeo.editingapp.core.model.ImageShape
import io.github.sophanitkeo.editingapp.core.model.Key
import io.github.sophanitkeo.editingapp.core.model.Keyframe
import io.github.sophanitkeo.editingapp.core.model.Look
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.MediaKind
import io.github.sophanitkeo.editingapp.core.model.MediaOverlay
import io.github.sophanitkeo.editingapp.core.model.Motion
import io.github.sophanitkeo.editingapp.core.model.MusicTrack
import io.github.sophanitkeo.editingapp.core.model.Size
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.Transition
import io.github.sophanitkeo.editingapp.core.model.TransitionType
import io.github.sophanitkeo.editingapp.core.model.VoiceOver
import io.github.sophanitkeo.editingapp.core.look.LookMatrix
import io.github.sophanitkeo.editingapp.core.render.RenderPlanner
import io.github.sophanitkeo.editingapp.core.render.SpeedRamp
import io.github.sophanitkeo.editingapp.core.render.VolumeTrack
import io.github.sophanitkeo.editingapp.core.timeline.TimelineMath
import io.github.sophanitkeo.editingapp.core.timeline.VideoEdits
import io.github.sophanitkeo.editingapp.media.audio.KeyedGain
import io.github.sophanitkeo.editingapp.media.effects.ClipFinish
import io.github.sophanitkeo.editingapp.media.effects.ClipFraming
import io.github.sophanitkeo.editingapp.media.effects.LayerCompositor
import io.github.sophanitkeo.editingapp.media.effects.LayerFrame
import io.github.sophanitkeo.editingapp.media.effects.LiveClips
import io.github.sophanitkeo.editingapp.media.effects.TimelineLayer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import androidx.media3.common.util.Size as Media3Size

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
    fun `clip lengths come out as Media3 works them out, to the microsecond`() {
        // The shared effects find a frame's clip from these lengths, so they must match Media3's own.
        val odd = project.copy(
            clips = listOf(
                Clip.video("a", "content://media/a", 10 * sec, landscape).copy(trimStartUs = 1_234_567, trimEndUs = 5_432_101, speed = 3f),
                Clip.video("b", "content://media/b", 7_777_777, portrait).copy(speed = 0.3f),
                Clip.image("c", "content://media/c", 2_345_678),
                Clip.video("d", "content://media/d", 4 * sec, landscape).copy(speed = 1.7f, volume = 0f),
                Clip.video("e", "content://media/e", 3 * sec, landscape),
                // A speed ramp: Media3 adds up its spans as the timeline does.
                Clip.video("f", "content://media/f", 9 * sec, landscape).copy(
                    trimStartUs = 1_111_111,
                    trimEndUs = 7_654_321,
                    keyframes = ClipKeyframes(speed = listOf(Key(sec, 0.3f, Easing.SMOOTH), Key(5 * sec, 3.7f))),
                ),
            ),
        )
        assertEquals(TimelineMath.durationUs(odd.clips[5]), SpeedRamp.of(odd.clips[5])!!.durationUs)
        for (purpose in Purpose.entries) {
            val items = CompositionFactory.create(RenderPlanner.plan(odd), purpose).sequences[0].editedMediaItems
            items.forEach { item ->
                assertEquals(item.mediaItem.mediaId, item.presentationDurationUs, CompositionFactory.presentationDurationUs(item))
            }
            assertEquals(TimelineMath.durationUs(odd.clips[5]), items[5].presentationDurationUs)
        }
    }

    @Test
    fun `all clips share one list of effects, so Media3 builds it once instead of at every cut`() {
        for (purpose in Purpose.entries) {
            val items = CompositionFactory.create(RenderPlanner.plan(project), purpose).sequences[0].editedMediaItems
            val shared = items[0].effects.videoEffects
            for (item in items) {
                assertEquals(shared.size, item.effects.videoEffects.size)
                item.effects.videoEffects.zip(shared).forEach { (effect, first) -> assertSame(first, effect) }
            }
        }
    }

    @Test
    fun `every frame is scaled to the canvas and takes the colors of its own clip`() {
        val plan = RenderPlanner.plan(project)
        val effects = CompositionFactory.create(plan, Purpose.EXPORT).sequences[0].editedMediaItems[0].effects.videoEffects
        val framing = effects.first() as ClipFraming
        val output = framing.configure(1920, 1080)
        assertEquals(1080, output.width)
        assertEquals(1920, output.height)
        // Fitted: the landscape picture is as wide as the portrait frame, and 1080 / 1920 × 1080 / 1920 as tall.
        val matrix = framing.getGlMatrixArray(0)
        assertEquals(1f, matrix[0], 1e-6f)
        assertEquals(0.31640625f, matrix[5], 1e-6f)
        assertEquals(0f, matrix[12], 1e-6f)
        assertEquals(0f, matrix[13], 1e-6f)
        // a plays from 0 to 6 s, b from 6 to 14 s (4 s at half speed), c from 14 to 17 s.
        val colors = effects.filterIsInstance<RgbMatrix>().single()
        assertArrayEquals(LiveClips.IDENTITY, colors.getMatrix(5_966_667, false), 0f)
        assertArrayEquals(plan.segments[1].colorMatrix!!.toMedia3RgbMatrix(), colors.getMatrix(6 * sec, false), 0f)
        assertArrayEquals(plan.segments[1].colorMatrix!!.toMedia3RgbMatrix(), colors.getMatrix(13_966_667, false), 0f)
        assertArrayEquals(LiveClips.IDENTITY, colors.getMatrix(14 * sec, false), 0f)
        // The landscape clip leaves bars above and below it.
        assertTrue(effects.last() is ClipFinish)
    }

    @Test
    fun `an export with no looks, no bars and no transitions only scales`() {
        val plain = project.copy(canvas = CanvasSpec(fit = FitMode.FILL), clips = project.clips.map { it.copy(look = Look()) })
        val items = CompositionFactory.create(RenderPlanner.plan(plain), Purpose.EXPORT).sequences[0].editedMediaItems
        val scaling = items[0].effects.videoEffects.single() as ClipFraming
        assertTrue(items.all { it.effects.videoEffects.single() === scaling })
        // A frame already the canvas's size needs nothing done; one that's framed always does.
        assertTrue(scaling.isNoOp(1080, 1920))
        assertFalse(scaling.isNoOp(1920, 1080))
        val framed = plain.copy(clips = plain.clips.map { it.copy(framing = Framing(zoom = 2f)) })
        val framedScaling = CompositionFactory.create(RenderPlanner.plan(framed), Purpose.EXPORT)
            .sequences[0].editedMediaItems[0].effects.videoEffects.single() as ClipFraming
        assertFalse(framedScaling.isNoOp(1080, 1920))

        // A transition needs the frames finished.
        val faded = VideoEdits.setTransition(plain, plain.clips[0].id, Transition(TransitionType.FADE))
        val effects = CompositionFactory.create(RenderPlanner.plan(faded), Purpose.EXPORT).sequences[0].editedMediaItems[0]
            .effects.videoEffects
        assertEquals(2, effects.size)
        assertTrue(effects.last() is ClipFinish)
    }

    @Test
    fun `the preview decodes its stills itself, and exports leave them to Media3`() {
        val preview = preview().sequences[0].editedMediaItems
        assertEquals(MimeTypes.APPLICATION_EXTERNALLY_LOADED_IMAGE, preview[2].mediaItem.localConfiguration!!.mimeType)
        assertEquals(null, preview[0].mediaItem.localConfiguration!!.mimeType)
        val export = CompositionFactory.create(RenderPlanner.plan(project), Purpose.EXPORT).sequences[0].editedMediaItems
        assertEquals(null, export[2].mediaItem.localConfiguration!!.mimeType)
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
        val looks = LiveClips().apply { set(plan) }
        val effects = CompositionFactory.create(plan, Purpose.PREVIEW, liveClips = looks)
            .sequences[0].editedMediaItems[0].effects.videoEffects
        // Colors, vignettes and transitions are ready for every clip, even when none has any yet.
        val colors = effects.filterIsInstance<RgbMatrix>().single()
        assertTrue(effects.last() is ClipFinish)
        assertArrayEquals(LiveClips.IDENTITY, colors.getMatrix(0, false), 0f)

        val graded = project.copy(clips = project.clips.map { it.copy(look = Look(FilterId.GOLDEN_HOUR)) })
        val gradedPlan = RenderPlanner.plan(graded)
        looks.set(gradedPlan)
        assertArrayEquals(gradedPlan.segments[0].colorMatrix!!.toMedia3RgbMatrix(), colors.getMatrix(33_333, false), 0f)
        assertArrayEquals(gradedPlan.segments[2].colorMatrix!!.toMedia3RgbMatrix(), colors.getMatrix(15 * sec, false), 0f)
    }

    @Test
    fun `each frame is framed as its clip's framing is at the moment of the source it shows`() {
        // a zooms from 1x at 2 s of its file to 3x at 8 s, on the right side; b is moved to its top at 2x.
        val framed = project.copy(
            canvas = CanvasSpec(fit = FitMode.FILL),
            clips = listOf(
                project.clips[0].copy(
                    keyframes = ClipKeyframes(
                        framing = listOf(Key(2 * sec, Framing(), Easing.LINEAR), Key(8 * sec, Framing(3f, 0.75f, 0.5f))),
                    ),
                ),
                project.clips[1].copy(framing = Framing(2f, 0.5f, 0f)),
                project.clips[2],
            ),
        )
        val effects = CompositionFactory.create(RenderPlanner.plan(framed), Purpose.EXPORT)
            .sequences[0].editedMediaItems[0].effects.videoEffects
        val framing = effects.first() as ClipFraming
        framing.configure(1920, 1080)
        // Filling the portrait frame, the landscape picture is 1920 / 1080 × 1920 / 1080 times as wide as it.
        val wide = (1920f / 1080) * (1920f / 1080)
        assertEquals(wide, framing.getGlMatrixArray(0)[0], 1e-4f)
        assertEquals(0f, framing.getGlMatrixArray(0)[12], 1e-4f)
        // Halfway, at 5 s of the file and 3 s into the timeline: 2x, and the frame's middle at 0.625 across.
        val half = framing.getGlMatrixArray(3 * sec)
        assertEquals(2 * wide, half[0], 1e-3f)
        assertEquals(2f, half[5], 1e-4f)
        assertEquals((1 - 2 * 0.625f) * 2 * wide, half[12], 1e-3f)
        assertEquals(0f, half[13], 1e-4f)
        // b, from 6 s: portrait at 2x, with its top edge at the top of the frame: moved down by 1.
        framing.configure(1080, 1920)
        val top = framing.getGlMatrixArray(7 * sec)
        assertEquals(2f, top[0], 1e-4f)
        assertEquals(2f, top[5], 1e-4f)
        assertEquals(-1f, top[13], 1e-4f)
        // c isn't framed.
        val identity = ClipFraming.matrix(Size(1080, 1920), Size(1080, 1920), FitMode.FILL, Framing.NONE)
        assertArrayEquals(floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f), identity, 0f)
        assertArrayEquals(identity, framing.getGlMatrixArray(15 * sec), 0f)
    }

    @Test
    fun `looks change between keyframes, in export and in the preview`() {
        val golden = Look(FilterId.GOLDEN_HOUR)
        val keyed = project.copy(
            clips = listOf(
                project.clips[0].copy(
                    keyframes = ClipKeyframes(look = listOf(Key(2 * sec, Look()), Key(8 * sec, golden))),
                ),
            ),
        )
        val plan = RenderPlanner.plan(keyed)
        val export = CompositionFactory.create(plan, Purpose.EXPORT).sequences[0].editedMediaItems[0].effects.videoEffects
        val colors = export.filterIsInstance<RgbMatrix>().single()
        assertArrayEquals(LiveClips.IDENTITY, colors.getMatrix(0, false), 1e-6f)
        assertArrayEquals(LookMatrix.forLook(golden).toMedia3RgbMatrix(), colors.getMatrix(6 * sec - 1, false), 1e-3f)
        val between = colors.getMatrix(3 * sec, false)
        assertFalse(between.contentEquals(LiveClips.IDENTITY))
        assertFalse(between.contentEquals(LookMatrix.forLook(golden).toMedia3RgbMatrix()))

        val live = LiveClips().apply { set(plan) }
        val preview = CompositionFactory.create(plan, Purpose.PREVIEW, liveClips = live)
            .sequences[0].editedMediaItems[0].effects.videoEffects.filterIsInstance<RgbMatrix>().single()
        assertArrayEquals(between, preview.getMatrix(3 * sec, false), 1e-6f)
    }

    @Test
    fun `a clip's sound follows its volume keyframes`() {
        fun clipWith(vararg keys: Key<Float>) = CompositionFactory.create(
            RenderPlanner.plan(project.copy(clips = listOf(project.clips[0].copy(keyframes = ClipKeyframes(volume = keys.toList()))))),
            Purpose.EXPORT,
        ).sequences[0].editedMediaItems[0]
        assertTrue(clipWith(Key(2 * sec, 0f), Key(6 * sec, 1f)).effects.audioProcessors.single() is GainProcessor)
        // Keys that are all at full volume need no processing; keys that are all silent remove the sound.
        assertTrue(clipWith(Key(2 * sec, 1f), Key(6 * sec, 1f)).effects.audioProcessors.isEmpty())
        val silent = clipWith(Key(2 * sec, 0f))
        assertTrue(silent.removeAudio)
        assertTrue(silent.effects.audioProcessors.isEmpty())
    }

    @Test
    fun `a speed ramp plays span by span, and its frames and sound keep to their moments of the source`() {
        // r plays 0..4 s of its file at 2x, then the rest at half speed: for 2 s, then 8 s. Its volume and zoom go up
        // from 4 s of the file to its end.
        val ramped = Clip.video("r", "content://media/r", 8 * sec, landscape).copy(
            keyframes = ClipKeyframes(
                speed = listOf(Key(0, 2f, Easing.HOLD), Key(4 * sec, 0.5f)),
                volume = listOf(Key(4 * sec, 0f, Easing.LINEAR), Key(8 * sec, 1f)),
                framing = listOf(Key(4 * sec, Framing(), Easing.LINEAR), Key(8 * sec, Framing(3f, 0.75f, 0.5f))),
            ),
        )
        val plan = RenderPlanner.plan(
            project.copy(canvas = CanvasSpec(fit = FitMode.FILL), clips = listOf(ramped, project.clips[2]), music = null),
        )
        for (purpose in Purpose.entries) {
            val items = CompositionFactory.create(plan, purpose).sequences[0].editedMediaItems
            val speed = items[0].speedProvider
            assertTrue(speed is RampSpeed)
            assertEquals(2f, speed.getSpeed(0))
            assertEquals(0.5f, speed.getSpeed(5 * sec))
            // The speed changes on the ramp's grid, just before 4 s of the file, and then no more.
            val change = speed.getNextSpeedChangeTimeUs(0)
            assertTrue(change in 4 * sec - SpeedRamp.STEP_US..4 * sec)
            assertEquals(C.TIME_UNSET, speed.getNextSpeedChangeTimeUs(change))
            // As long as the timeline makes it, so the photo after it starts where the timeline says.
            assertEquals(TimelineMath.durationUs(ramped), CompositionFactory.presentationDurationUs(items[0]))
            assertEquals(items[0].presentationDurationUs, CompositionFactory.presentationDurationUs(items[0]))
            assertTrue(CompositionFactory.presentationDurationUs(items[0]) in 10 * sec..10 * sec + 100)
            assertTrue(items[0].effects.audioProcessors.single() is GainProcessor)
            assertSame(SpeedProvider.DEFAULT, items[1].speedProvider)
        }
        // 6 s in is 4 s into the half-speed part, at 6 s of the file: halfway up in volume and zoom.
        val segment = plan.segments[0]
        val gain = KeyedGain(VolumeTrack(segment.volumeKeys), segment::sourceUs)
        assertEquals(0f, gain.getGainFactorAtSamplePosition(48_000, 48_000))
        assertEquals(0.5f, gain.getGainFactorAtSamplePosition(6L * 48_000, 48_000), 1e-4f)
        val framing = CompositionFactory.create(plan, Purpose.EXPORT)
            .sequences[0].editedMediaItems[0].effects.videoEffects.first() as ClipFraming
        framing.configure(1920, 1080)
        val wide = (1920f / 1080) * (1920f / 1080)
        assertEquals(wide, framing.getGlMatrixArray(sec)[0], 1e-4f)
        val half = framing.getGlMatrixArray(6 * sec)
        assertEquals(2 * wide, half[0], 1e-3f)
        assertEquals((1 - 2 * 0.625f) * 2 * wide, half[12], 1e-3f)
    }

    // Two layers over the 17 s video: a video from 2 s to 8 s, 3 s into its 20 s file, at half volume, and a photo
    // above it from the start to 4 s.
    private val videoLayer = MediaOverlay(
        id = "v",
        startUs = 2 * sec,
        endUs = 8 * sec,
        uri = "content://media/v",
        kind = MediaKind.VIDEO,
        media = landscape,
        sourceDurationUs = 20 * sec,
        trimStartUs = 3 * sec,
        volume = 0.5f,
    )
    private val photoLayer = MediaOverlay(
        id = "i",
        startUs = 0,
        endUs = 4 * sec,
        uri = "content://media/i",
        kind = MediaKind.IMAGE,
        media = MediaInfo(width = 4000, height = 3000),
    )
    private val layered = project.copy(overlays = listOf(videoLayer, photoLayer))

    @Test
    fun `layers play in tracks of their own, under a clear clock and over the main video`() {
        val plan = RenderPlanner.plan(layered)
        val composition = CompositionFactory.create(plan, Purpose.PREVIEW)
        val (clock, top, bottom, main, music) = composition.sequences
        val both = setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO)
        assertEquals(listOf(both, both, both, both, setOf(C.TRACK_TYPE_AUDIO)), composition.sequences.map { it.trackTypes })
        assertEquals(listOf("a", "b", "c"), main.editedMediaItems.map { it.mediaItem.mediaId })
        assertEquals(4, music.editedMediaItems.size)

        // The clock: a clear still a millisecond longer than the video, at the preview's frame rate.
        val still = clock.editedMediaItems.single()
        assertEquals(CompositionFactory.CLOCK_URI, still.mediaItem.localConfiguration!!.uri.toString())
        assertEquals(17_001_000L, still.durationUs)
        assertEquals(CompositionFactory.PREVIEW_IMAGE_FRAME_RATE, still.frameRate)

        // The photo, on top: from the start, silent, then nothing to the end.
        val (photo, afterPhoto) = top.editedMediaItems
        assertEquals("i", photo.mediaItem.mediaId)
        assertEquals(4_000L, photo.mediaItem.localConfiguration!!.imageDurationMs)
        assertEquals(MimeTypes.APPLICATION_EXTERNALLY_LOADED_IMAGE, photo.mediaItem.localConfiguration!!.mimeType)
        assertTrue(photo.removeAudio)
        assertTrue(photo.effects.videoEffects.single() is LayerFrame)
        assertEquals(GAP, afterPhoto.mediaItem.mediaId)
        assertEquals(13 * sec, afterPhoto.durationUs)

        // The video, under it: nothing for 2 s, then 6 s of it from 3 s into its file, at half volume.
        val (beforeVideo, video, afterVideo) = bottom.editedMediaItems
        assertEquals(GAP, beforeVideo.mediaItem.mediaId)
        assertEquals(2 * sec, beforeVideo.durationUs)
        assertEquals("v", video.mediaItem.mediaId)
        assertEquals(3 * sec, video.mediaItem.clippingConfiguration.startPositionUs)
        assertEquals(9 * sec, video.mediaItem.clippingConfiguration.endPositionUs)
        assertEquals(20 * sec, video.durationUs)
        assertFalse(video.removeAudio)
        assertTrue(video.effects.audioProcessors.single() is GainProcessor)
        assertEquals(GAP, afterVideo.mediaItem.mediaId)
        assertEquals(9 * sec, afterVideo.durationUs)

        val compositor = composition.videoCompositorSettings as LayerCompositor
        assertEquals(3, compositor.mainInput)
        assertEquals("i", compositor.layerAt(1)?.overlay?.id)
        assertEquals("v", compositor.layerAt(2)?.overlay?.id)
        assertEquals(Media3Size(plan.width, plan.height), compositor.getOutputSize(emptyList()))
    }

    @Test
    fun `an export of layers runs at the export's frame rate, its stills decoded by Media3`() {
        val composition = CompositionFactory.create(RenderPlanner.plan(layered), Purpose.EXPORT)
        val (clock, top, bottom) = composition.sequences
        assertEquals(MimeTypes.IMAGE_PNG, clock.editedMediaItems.single().mediaItem.localConfiguration!!.mimeType)
        assertEquals(60, clock.editedMediaItems.single().frameRate)
        assertEquals(null, top.editedMediaItems[0].mediaItem.localConfiguration!!.mimeType)
        assertEquals(60, top.editedMediaItems[0].frameRate)
        assertEquals(60, bottom.editedMediaItems[1].frameRate)
    }

    @Test
    fun `an animated GIF layer plays its frames over a clear still, and shows its first frame without a source of GIFs`() {
        val gif = photoLayer.copy(id = "g", uri = "content://media/g", media = MediaInfo(width = 320, height = 240, animationUs = 1_500_000))
        val plan = RenderPlanner.plan(project.copy(overlays = listOf(gif)))
        val gifs = GifSource { null }
        for (purpose in Purpose.entries) {
            val item = CompositionFactory.create(plan, purpose, gifs = gifs).sequences[1].editedMediaItems.first()
            val media = item.mediaItem.localConfiguration!!
            assertEquals("g", item.mediaItem.mediaId)
            assertEquals(CompositionFactory.CLOCK_URI, media.uri.toString())
            val type = if (purpose == Purpose.PREVIEW) MimeTypes.APPLICATION_EXTERNALLY_LOADED_IMAGE else MimeTypes.IMAGE_PNG
            assertEquals(type, media.mimeType)
            assertEquals(4_000L, media.imageDurationMs)
            assertTrue(item.removeAudio)
            // The clear still, made the GIF's size whatever size it's decoded at; the GIF's frames over it; then framed.
            val (size, frames, frame) = item.effects.videoEffects
            assertEquals(Media3Size(320, 240), (size as Presentation).configure(2, 2))
            assertEquals(Media3Size(320, 240), size.configure(1080, 1920))
            assertTrue(frames is OverlayEffect)
            assertTrue(frame is LayerFrame)
        }

        val still = CompositionFactory.create(plan, Purpose.PREVIEW).sequences[1].editedMediaItems.first()
        assertEquals("content://media/g", still.mediaItem.localConfiguration!!.uri.toString())
        assertTrue(still.effects.videoEffects.single() is LayerFrame)
        // A still and a video play as they always have.
        val layers = CompositionFactory.create(RenderPlanner.plan(layered), Purpose.PREVIEW, gifs = gifs).sequences
        assertEquals("content://media/i", layers[1].editedMediaItems[0].mediaItem.localConfiguration!!.uri.toString())
        assertTrue(layers[1].editedMediaItems[0].effects.videoEffects.single() is LayerFrame)
        assertTrue(layers[2].editedMediaItems[1].effects.videoEffects.single() is LayerFrame)
    }

    @Test
    fun `a layer that starts at the start and plays to the end has no gaps, and a full volume needs no gain`() {
        val whole = videoLayer.copy(startUs = 0, endUs = 17 * sec, volume = 1f)
        val composition = CompositionFactory.create(RenderPlanner.plan(project.copy(overlays = listOf(whole))), Purpose.PREVIEW)
        val video = composition.sequences[1].editedMediaItems.single()
        assertEquals("v", video.mediaItem.mediaId)
        assertTrue(video.effects.audioProcessors.isEmpty())
    }

    @Test
    fun `voice-overs play in sound tracks of their own after the song, each where it was recorded`() {
        // 17 s of video. The second voice overlaps the first, so it gets a track of its own; the third fits after.
        val voiced = project.copy(
            voiceOvers = listOf(
                VoiceOver("v1", "file:///voice/v1.m4a", startUs = sec, durationUs = 3 * sec),
                VoiceOver("v2", "file:///voice/v2.m4a", startUs = 2 * sec, durationUs = 2 * sec, volume = 0.5f),
                VoiceOver("v3", "file:///voice/v3.m4a", startUs = 15 * sec, durationUs = 4 * sec),
            ),
        )
        val composition = CompositionFactory.create(RenderPlanner.plan(voiced), Purpose.EXPORT)
        assertEquals(4, composition.sequences.size)
        val (main, music, first, second) = composition.sequences
        assertEquals(listOf("a", "b", "c"), main.editedMediaItems.map { it.mediaItem.mediaId })
        assertEquals(4, music.editedMediaItems.size)
        assertEquals(setOf(C.TRACK_TYPE_AUDIO), first.trackTypes)
        assertEquals(setOf(C.TRACK_TYPE_AUDIO), second.trackTypes)

        // 1 s of silence, all 3 s of the first, silence until 15 s, then the third, cut off where the video ends.
        assertEquals(listOf(GAP, "v1", GAP, "v3"), first.editedMediaItems.map { it.mediaItem.mediaId })
        val (before, v1, between, v3) = first.editedMediaItems
        assertEquals(sec, before.durationUs)
        assertEquals("file:///voice/v1.m4a", v1.mediaItem.localConfiguration!!.uri.toString())
        assertEquals(0L, v1.mediaItem.clippingConfiguration.startPositionUs)
        assertEquals(3 * sec, v1.mediaItem.clippingConfiguration.endPositionUs)
        assertEquals(3 * sec, v1.durationUs)
        assertTrue(v1.effects.audioProcessors.isEmpty())
        assertEquals(11 * sec, between.durationUs)
        assertEquals(2 * sec, v3.mediaItem.clippingConfiguration.endPositionUs)
        assertEquals(4 * sec, v3.durationUs)

        // 2 s of silence, the second at half volume, then silence to the end.
        val (wait, v2, after) = second.editedMediaItems
        assertEquals(2 * sec, wait.durationUs)
        assertEquals("v2", v2.mediaItem.mediaId)
        assertTrue(v2.effects.audioProcessors.single() is GainProcessor)
        assertEquals(13 * sec, after.durationUs)
        assertEquals(GAP, after.mediaItem.mediaId)

        // New voices load the project again: they're new sounds.
        assertEquals(PreviewChange.RELOAD, PreviewChange.between(RenderPlanner.plan(project), RenderPlanner.plan(voiced)))
    }

    @Test
    fun `voices a moment apart play back to back, without a sliver of silence between them`() {
        val voiced = project.copy(
            voiceOvers = listOf(
                VoiceOver("v1", "file:///voice/v1.m4a", startUs = 0, durationUs = 2 * sec),
                VoiceOver("v2", "file:///voice/v2.m4a", startUs = 2 * sec + 500, durationUs = 15 * sec - 500),
            ),
        )
        val track = CompositionFactory.create(RenderPlanner.plan(voiced), Purpose.PREVIEW).sequences.last()
        assertEquals(listOf("v1", "v2"), track.editedMediaItems.map { it.mediaItem.mediaId })
    }

    @Test
    fun `without layers there's no clock and no compositor`() {
        assertEquals(VideoCompositorSettings.DEFAULT, preview().videoCompositorSettings)
        assertEquals(listOf("a", "b", "c"), preview().sequences[0].editedMediaItems.map { it.mediaItem.mediaId })
    }

    @Test
    fun `layers move and turn without loading the project again, but anything else about them reloads it`() {
        val shown = RenderPlanner.plan(layered)
        fun change(edit: (MediaOverlay) -> MediaOverlay): PreviewChange =
            PreviewChange.between(shown, RenderPlanner.plan(VideoEdits.updateOverlay(layered, edit(videoLayer))))
        assertEquals(PreviewChange.NONE, change { it })
        assertEquals(PreviewChange.LIVE, change { it.copy(transform = Transform(centerX = 0.2f, scale = 2f, rotationDegrees = 45f)) })
        val keyframed = Motion(keyframes = listOf(Keyframe(0, Transform()), Keyframe(sec, Transform(centerY = 0.8f))))
        assertEquals(PreviewChange.LIVE, change { it.copy(motion = keyframed) })
        assertEquals(PreviewChange.LIVE, change { it.copy(motion = Motion(opacity = 0.5f)) })

        assertEquals(PreviewChange.RELOAD, change { it.copy(shape = ImageShape.CIRCLE) })
        assertEquals(PreviewChange.RELOAD, change { it.copy(border = 0.05f) })
        assertEquals(PreviewChange.RELOAD, change { it.copy(volume = 0.2f) })
        assertEquals(PreviewChange.RELOAD, change { it.withTiming(3 * sec, 8 * sec) })
        val added = layered.copy(overlays = layered.overlays + photoLayer.copy(id = "j"))
        assertEquals(PreviewChange.RELOAD, PreviewChange.between(shown, RenderPlanner.plan(added)))
    }

    @Test
    fun `a lifted layer's moves draw no new frames, but anything else does`() {
        val shown = RenderPlanner.plan(layered)
        val moved = RenderPlanner.plan(VideoEdits.updateOverlay(layered, videoLayer.copy(transform = Transform(centerX = 0.2f))))
        val lifted = setOf(videoLayer.id)
        assertTrue(PreviewChange.changesFrames(shown, moved, lifted = emptySet()))
        assertFalse("the editor draws it while it's lifted", PreviewChange.changesFrames(shown, moved, lifted))
        assertFalse(PreviewChange.changesFrames(shown, shown, lifted = emptySet()))

        val other = RenderPlanner.plan(VideoEdits.updateOverlay(layered, photoLayer.copy(transform = Transform(centerY = 0.8f))))
        assertTrue("another layer moved", PreviewChange.changesFrames(shown, other, lifted))
        val graded = RenderPlanner.plan(layered.copy(clips = layered.clips.map { it.copy(look = Look(FilterId.MATTE)) }))
        assertTrue("a new look", PreviewChange.changesFrames(shown, graded, lifted))
    }

    @Test
    fun `only new looks and transitions show without loading the project again`() {
        val shown = RenderPlanner.plan(project)
        assertEquals(PreviewChange.RELOAD, PreviewChange.between(null, shown))
        // Overlays are drawn over the player, not by it.
        val withText = project.copy(overlays = listOf(TextOverlay("t", 0, sec, text = "GO")))
        assertEquals(PreviewChange.NONE, PreviewChange.between(shown, RenderPlanner.plan(withText)))

        val graded = project.copy(
            clips = project.clips.map { it.copy(look = Look(FilterId.MATTE, adjustments = Adjustments(vignette = 0.5f))) },
        )
        assertEquals(PreviewChange.LIVE, PreviewChange.between(shown, RenderPlanner.plan(graded)))
        val zoomed = VideoEdits.setTransitionForAll(project, Transition(TransitionType.ZOOM))
        assertEquals(PreviewChange.LIVE, PreviewChange.between(shown, RenderPlanner.plan(zoomed)))
        // Framing and look keyframes too.
        val framed = project.copy(
            clips = project.clips.map {
                it.copy(
                    framing = Framing(zoom = 2f),
                    keyframes = ClipKeyframes(
                        framing = listOf(Key(0, Framing(zoom = 1.5f))),
                        look = listOf(Key(0, Look(FilterId.MATTE))),
                    ),
                )
            },
        )
        assertEquals(PreviewChange.LIVE, PreviewChange.between(shown, RenderPlanner.plan(framed)))

        val louder = project.copy(clips = project.clips.map { it.copy(volume = 1f) })
        assertEquals(PreviewChange.RELOAD, PreviewChange.between(shown, RenderPlanner.plan(louder)))
        val fading = project.copy(clips = project.clips.map { it.copy(keyframes = ClipKeyframes(volume = listOf(Key(0, 0.2f)))) })
        assertEquals(PreviewChange.RELOAD, PreviewChange.between(shown, RenderPlanner.plan(fading)))
        // A speed ramp changes when every frame plays.
        val ramped = project.copy(clips = project.clips.map { it.copy(keyframes = ClipKeyframes(speed = listOf(Key(0, 2f)))) })
        assertEquals(PreviewChange.RELOAD, PreviewChange.between(shown, RenderPlanner.plan(ramped)))
        val square = project.copy(canvas = project.canvas.copy(aspect = AspectRatio.RATIO_1_1))
        assertEquals(PreviewChange.RELOAD, PreviewChange.between(shown, RenderPlanner.plan(square)))
    }

    private companion object {
        /** What Media3 calls the gaps in a sequence. */
        const val GAP = "androidx-media3-GapMediaItem"
    }
}
