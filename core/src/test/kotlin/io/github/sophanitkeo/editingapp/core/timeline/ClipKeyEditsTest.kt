package io.github.sophanitkeo.editingapp.core.timeline

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.image
import io.github.sophanitkeo.editingapp.core.model.AspectRatio
import io.github.sophanitkeo.editingapp.core.model.CanvasSpec
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.ClipKeyframes
import io.github.sophanitkeo.editingapp.core.model.ClipProperty
import io.github.sophanitkeo.editingapp.core.model.Easing
import io.github.sophanitkeo.editingapp.core.model.FilterId
import io.github.sophanitkeo.editingapp.core.model.FitMode
import io.github.sophanitkeo.editingapp.core.model.Framing
import io.github.sophanitkeo.editingapp.core.model.Key
import io.github.sophanitkeo.editingapp.core.model.Look
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.project
import io.github.sophanitkeo.editingapp.core.render.ClipMotion
import io.github.sophanitkeo.editingapp.core.render.SpeedRamp
import io.github.sophanitkeo.editingapp.core.video
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ClipKeyEditsTest {
    private val square = MediaInfo(width = 1080, height = 1080)

    // "a" is 4 s on the timeline; "b" plays 2 s to 8 s of its source at 2×, from 4 s to 7 s on the timeline.
    private val p = project(
        video("a", 4).copy(media = square),
        video("b", 10).copy(trimStartUs = 2 * SEC, trimEndUs = 8 * SEC, speed = 2f, media = square),
    ).copy(canvas = CanvasSpec(aspect = AspectRatio.RATIO_1_1))

    private fun VideoProject.b(): Clip = clips[1]

    @Test
    fun `the first keyframe holds the clip as it is`() {
        val zoomed = ClipKeyEdits.setFraming(p, "b", 5 * SEC, Framing(2f, 0.4f, 0.6f))
        assertEquals(Framing(2f, 0.4f, 0.6f), zoomed.b().framing)
        val keyed = ClipKeyEdits.addKeyframe(zoomed, "b", ClipProperty.FRAMING, 5 * SEC)
        // At 5 s the clip is 1 s in, at 2×: 4 s of its source.
        assertEquals(listOf(Key(4 * SEC, Framing(2f, 0.4f, 0.6f))), keyed.b().keyframes.framing)
        assertEquals(listOf(5 * SEC), ClipKeyEdits.keyframeTimes(keyed, "b", ClipProperty.FRAMING))
    }

    @Test
    fun `no keyframe goes where there is one already, or where the clip doesn't show`() {
        val keyed = ClipKeyEdits.addKeyframe(p, "b", ClipProperty.LOOK, 5 * SEC)
        assertSame(keyed, ClipKeyEdits.addKeyframe(keyed, "b", ClipProperty.LOOK, 5 * SEC + ClipKeyEdits.KEYFRAME_REACH_US))
        assertSame(p, ClipKeyEdits.addKeyframe(p, "b", ClipProperty.LOOK, 3 * SEC))
        assertSame(p, ClipKeyEdits.addKeyframe(p, "b", ClipProperty.LOOK, 7 * SEC))
        assertSame(p, ClipKeyEdits.addKeyframe(p, "missing", ClipProperty.LOOK, 5 * SEC))
        assertTrue(ClipKeyEdits.covers(p, "b", 4 * SEC))
        assertTrue(!ClipKeyEdits.covers(p, "b", 7 * SEC))
    }

    @Test
    fun `keyframes stay with what was filmed when the clip is trimmed or sped up`() {
        val keyed = ClipKeyEdits.addKeyframe(p, "b", ClipProperty.VOLUME, 5 * SEC)
        // 4 s into the source; trimmed to start at 3 s, it's 0.5 s into the clip.
        val trimmed = VideoEdits.trimClip(keyed, "b", 3 * SEC, 8 * SEC)
        assertEquals(listOf(4_500_000L), ClipKeyEdits.keyframeTimes(trimmed, "b", ClipProperty.VOLUME))
        // At normal speed it's 1 s in.
        val slower = VideoEdits.setSpeed(trimmed, "b", 1f)
        assertEquals(listOf(5 * SEC), ClipKeyEdits.keyframeTimes(slower, "b", ClipProperty.VOLUME))
        // Trimmed past it, it no longer shows, but still sets the volume.
        val past = VideoEdits.trimClip(slower, "b", 5 * SEC, 8 * SEC)
        assertEquals(emptyList(), ClipKeyEdits.keyframeTimes(past, "b", ClipProperty.VOLUME))
        assertEquals(1, past.b().keyframes.volume.size)
    }

    @Test
    fun `with keyframes a change is made at the playhead, at its keyframe or a new one, and without them everywhere`() {
        val everywhere = ClipKeyEdits.setVolume(p, "b", 5 * SEC, 0.5f)
        assertEquals(0.5f, everywhere.b().volume)
        assertTrue(everywhere.b().keyframes.isEmpty)

        val keyed = ClipKeyEdits.addKeyframe(everywhere, "b", ClipProperty.VOLUME, 4 * SEC)
        val changed = ClipKeyEdits.setVolume(keyed, "b", 4 * SEC + 10_000, 0.2f)
        assertEquals(listOf(Key(2 * SEC, 0.2f)), changed.b().keyframes.volume)
        val added = ClipKeyEdits.setVolume(changed, "b", 6 * SEC, 1.5f)
        assertEquals(listOf(Key(2 * SEC, 0.2f), Key(6 * SEC, 1f)), added.b().keyframes.volume)
        assertEquals(0.5f, added.b().volume)
        assertEquals(0.6f, ClipKeyEdits.volumeAt(added, "b", 5 * SEC)!!, 1e-5f)
        // Not while the clip doesn't show: there's no moment of it to change.
        assertSame(added, ClipKeyEdits.setVolume(added, "b", 8 * SEC, 0f))

        val look = Look(FilterId.MONO_GRIT, filterIntensity = 3f)
        val looked = ClipKeyEdits.setLook(p, "b", 5 * SEC, look)
        assertEquals(look.clamped(), looked.b().look)
    }

    @Test
    fun `framing set by hand stays within what the picture and the canvas allow`() {
        val tooFar = ClipKeyEdits.setFraming(p, "b", 5 * SEC, Framing(2f, 0f, 1f))
        assertEquals(Framing(2f, 0.25f, 0.75f), tooFar.b().framing)
        // A wide picture filling a tall canvas can move across from the start.
        val wide = p.copy(
            canvas = CanvasSpec(aspect = AspectRatio.RATIO_9_16, fit = FitMode.FILL),
            clips = p.clips.map { it.copy(media = MediaInfo(width = 1920, height = 1080)) },
        )
        val (width, height) = ClipKeyEdits.fittedSize(wide, wide.b())
        assertEquals(3.1605f, width, 1e-3f)
        assertEquals(1f, height)
        val panned = ClipKeyEdits.setFraming(wide, "b", 5 * SEC, Framing(1f, 0.1f, 0.2f))
        assertEquals(Framing(1f, 0.5f / width, 0.5f), panned.b().framing)
    }

    @Test
    fun `removing the last keyframe keeps what it held, and clearing keeps the value at the playhead`() {
        val one = ClipKeyEdits.setFraming(
            ClipKeyEdits.addKeyframe(p, "b", ClipProperty.FRAMING, 5 * SEC),
            "b",
            5 * SEC,
            Framing(3f, 0.5f, 0.5f),
        )
        val removed = ClipKeyEdits.removeKeyframe(one, "b", ClipProperty.FRAMING, 5 * SEC)
        assertEquals(Framing(3f, 0.5f, 0.5f), removed.b().framing)
        assertTrue(removed.b().keyframes.framing.isEmpty())
        assertSame(one, ClipKeyEdits.removeKeyframe(one, "b", ClipProperty.FRAMING, 6 * SEC))

        val two = ClipKeyEdits.setFraming(one, "b", 6 * SEC, Framing(1f, 0.5f, 0.5f))
        val easedLinear = ClipKeyEdits.setEasing(two, "b", ClipProperty.FRAMING, 5 * SEC, Easing.LINEAR)
        val cleared = ClipKeyEdits.clearKeyframes(easedLinear, "b", ClipProperty.FRAMING, 5_500_000)
        assertEquals(Framing(2f, 0.5f, 0.5f), cleared.b().framing)
        assertTrue(cleared.b().keyframes.isEmpty)
        assertSame(cleared, ClipKeyEdits.clearKeyframes(cleared, "b", ClipProperty.FRAMING, 5 * SEC))
    }

    @Test
    fun `easing changes how the clip goes on to the next keyframe, and new keyframes take after the one before`() {
        val keyed = ClipKeyEdits.addKeyframe(p, "b", ClipProperty.LOOK, 4 * SEC)
        val eased = ClipKeyEdits.setEasing(keyed, "b", ClipProperty.LOOK, 4 * SEC, Easing.EASE_OUT)
        assertEquals(Easing.EASE_OUT, ClipKeyEdits.keyAt(eased, "b", ClipProperty.LOOK, 4 * SEC)?.easing)
        assertSame(eased, ClipKeyEdits.setEasing(eased, "b", ClipProperty.LOOK, 4 * SEC, Easing.EASE_OUT))
        assertSame(eased, ClipKeyEdits.setEasing(eased, "b", ClipProperty.LOOK, 5 * SEC, Easing.LINEAR))
        val later = ClipKeyEdits.addKeyframe(eased, "b", ClipProperty.LOOK, 6 * SEC)
        assertEquals(listOf(Easing.EASE_OUT, Easing.EASE_OUT), later.b().keyframes.look.map { it.easing })
        assertNull(ClipKeyEdits.keyAt(later, "b", ClipProperty.FRAMING, 4 * SEC))
    }

    @Test
    fun `previous and next skip the keyframe at the playhead, and one at the very end shows just before it`() {
        val clip = p.b()
        val keyed = p.copy(
            clips = listOf(
                p.clips[0],
                clip.copy(
                    keyframes = ClipKeyframes(
                        framing = listOf(Key(2 * SEC, Framing.NONE), Key(4 * SEC, Framing(2f)), Key(8 * SEC, Framing.NONE)),
                    ),
                ),
            ),
        )
        val times = ClipKeyEdits.keyframeTimes(keyed, "b", ClipProperty.FRAMING)
        assertEquals(listOf(4 * SEC, 5 * SEC, 7 * SEC - 1), times)
        assertEquals(5 * SEC, ClipKeyEdits.nextKeyframeUs(keyed, "b", ClipProperty.FRAMING, 4 * SEC))
        assertEquals(4 * SEC, ClipKeyEdits.previousKeyframeUs(keyed, "b", ClipProperty.FRAMING, 5 * SEC))
        assertNull(ClipKeyEdits.previousKeyframeUs(keyed, "b", ClipProperty.FRAMING, 4 * SEC))
        assertNull(ClipKeyEdits.nextKeyframeUs(keyed, "b", ClipProperty.FRAMING, 7 * SEC - 1))
        assertEquals(Framing.NONE, ClipKeyEdits.keyAt(keyed, "b", ClipProperty.FRAMING, 7 * SEC - 1)?.value)
    }

    @Test
    fun `presets move the camera over the whole clip`() {
        val zoomIn = ClipKeyEdits.applyPreset(p, "b", FramingPreset.ZOOM_IN)
        assertEquals(
            listOf(Key(2 * SEC, Framing.NONE), Key(8 * SEC, Framing(ClipKeyEdits.PRESET_ZOOM))),
            zoomIn.b().keyframes.framing,
        )
        val zoomOut = ClipKeyEdits.applyPreset(zoomIn, "b", FramingPreset.ZOOM_OUT)
        assertEquals(listOf(ClipKeyEdits.PRESET_ZOOM, 1f), zoomOut.b().keyframes.framing.map { it.value.zoom })

        // A square picture zoomed to 1.2 has a fifth of the frame to travel.
        val left = ClipKeyEdits.applyPreset(p, "b", FramingPreset.PAN_LEFT).b().keyframes.framing.map { it.value }
        assertEquals(listOf(1.2f, 1.2f), left.map { it.zoom })
        assertEquals(0.5f + 0.1f / 1.2f, left[0].focusX, 1e-5f)
        assertEquals(0.5f - 0.1f / 1.2f, left[1].focusX, 1e-5f)
        val down = ClipKeyEdits.applyPreset(p, "b", FramingPreset.PAN_DOWN).b().keyframes.framing.map { it.value }
        assertTrue(down[0].focusY < down[1].focusY)

        // A wide picture filling a tall canvas travels at most half a frame, around where it's framed.
        val wide = p.copy(
            canvas = CanvasSpec(aspect = AspectRatio.RATIO_9_16, fit = FitMode.FILL),
            clips = p.clips.map { it.copy(media = MediaInfo(width = 1920, height = 1080)) },
        )
        val (width, _) = ClipKeyEdits.fittedSize(wide, wide.b())
        val right = ClipKeyEdits.applyPreset(wide, "b", FramingPreset.PAN_RIGHT).b().keyframes.framing.map { it.value }
        assertEquals(0.5f, (right[1].focusX - right[0].focusX) * width * 1.2f, 1e-4f)
        assertEquals(0.5f, (right[0].focusX + right[1].focusX) / 2, 1e-5f)
    }

    @Test
    fun `a look for all gives every other clip the look at the playhead, without keyframes`() {
        val c = image("c").copy(keyframes = ClipKeyframes(look = listOf(Key(0, Look(FilterId.MATTE)))))
        val three = p.copy(clips = p.clips + c)
        val keyed = ClipKeyEdits.setLook(
            ClipKeyEdits.addKeyframe(three, "b", ClipProperty.LOOK, 5 * SEC),
            "b",
            5 * SEC,
            Look(FilterId.GOLDEN_HOUR),
        )
        val all = ClipKeyEdits.setLookForAll(keyed, "b", 5 * SEC)
        assertEquals(listOf(Look(FilterId.GOLDEN_HOUR), Look(FilterId.GOLDEN_HOUR)), listOf(all.clips[0].look, all.clips[2].look))
        assertTrue(all.clips[2].keyframes.look.isEmpty())
        assertEquals(keyed.b(), all.b())
    }

    @Test
    fun `values at the playhead come from the keyframes`() {
        val keyed = p.copy(
            clips = listOf(
                p.clips[0],
                p.b().copy(keyframes = ClipKeyframes(framing = listOf(Key(2 * SEC, Framing.NONE, Easing.LINEAR), Key(6 * SEC, Framing(3f))))),
            ),
        )
        // 5 s on the timeline is 4 s into the source: halfway.
        assertEquals(Framing(2f), ClipKeyEdits.framingAt(keyed, "b", 5 * SEC))
        assertEquals(ClipMotion.lookAt(keyed.b(), 4 * SEC), ClipKeyEdits.lookAt(keyed, "b", 5 * SEC))
        assertNull(ClipKeyEdits.framingAt(keyed, "missing", 5 * SEC))
    }

    @Test
    fun `split parts keep the keyframes, a video's where they are in its source and a photo's moved with its second part`() {
        val zoomKeys = listOf(Key(0, Framing.NONE, Easing.LINEAR), Key(4 * SEC, Framing(3f)))
        val clip = video("v", 4).copy(keyframes = ClipKeyframes(framing = zoomKeys))
        val split = VideoEdits.splitAt(project(clip), 2 * SEC, "v2")
        assertEquals(listOf(zoomKeys, zoomKeys), split.clips.map { it.keyframes.framing })
        // Either side of the cut, the zoom carries on as it was.
        assertEquals(Framing(2f), ClipKeyEdits.framingAt(split, "v2", 2 * SEC))

        val photo = image("i", 4).copy(keyframes = ClipKeyframes(framing = zoomKeys))
        val photos = VideoEdits.splitAt(project(photo), SEC, "i2")
        assertEquals(zoomKeys, photos.clips[0].keyframes.framing)
        assertEquals(listOf(-SEC, 3 * SEC), photos.clips[1].keyframes.framing.map { it.atUs })
        assertEquals(Framing(1.5f), ClipKeyEdits.framingAt(photos, "i2", SEC))
    }

    @Test
    fun `a muted replay drops the volume keyframes, and a freeze frame holds the look and framing of its moment`() {
        val keys = ClipKeyframes(
            framing = listOf(Key(0, Framing.NONE, Easing.LINEAR), Key(10 * SEC, Framing(3f))),
            look = listOf(Key(0, Look(FilterId.VIVID))),
            volume = listOf(Key(0, 1f), Key(10 * SEC, 0.5f)),
        )
        val clip = video("a", 10).copy(keyframes = keys)
        val replayed = VideoEdits.insertReplay(project(clip), 6 * SEC, replayId = "r", splitId = "a2")
        val replay = replayed.clips.single { it.id == "r" }
        assertEquals(keys.copy(volume = emptyList()), replay.keyframes)
        val loud = VideoEdits.insertReplay(project(clip), 6 * SEC, replayId = "r", splitId = "a2", muteAudio = false)
        assertEquals(keys, loud.clips.single { it.id == "r" }.keyframes)

        val frozen = VideoEdits.insertFreezeFrame(project(clip), 5 * SEC, "f.jpg", "f", "a2")
        val still = frozen.clips.single { it.id == "f" }
        assertEquals(Framing(2f), still.framing)
        assertEquals(Look(FilterId.VIVID), still.look)
        assertTrue(still.keyframes.isEmpty)
    }

    // ---- Speed ----------------------------------------------------------------------------------

    @Test
    fun `speed keyframes ramp a video's speed, and it lasts as long as they make it`() {
        // At its start "b" plays 2 s of its source at 2x.
        val keyed = ClipKeyEdits.addKeyframe(p, "b", ClipProperty.SPEED, 4 * SEC)
        assertEquals(listOf(Key(2 * SEC, 2f)), keyed.b().keyframes.speed)
        assertEquals(3 * SEC, TimelineMath.durationUs(keyed.b()))

        // 1.5 s in, at 5 s of its source, it slows to half speed: a second keyframe, eased into.
        val slowed = ClipKeyEdits.setSpeed(keyed, "b", 5_500_000, 0.5f)
        assertEquals(listOf(Key(2 * SEC, 2f), Key(5 * SEC, 0.5f)), slowed.b().keyframes.speed)
        val ramp = SpeedRamp.of(slowed.b())!!
        assertEquals(ramp.durationUs, TimelineMath.durationUs(slowed.b()))
        // 3 s of its source at half speed after the keyframe alone make it 6 s long.
        assertTrue(TimelineMath.durationUs(slowed.b()) > 7 * SEC)
        val keyUs = 4 * SEC + ramp.offsetUs(5 * SEC)
        assertEquals(listOf(4 * SEC, keyUs), ClipKeyEdits.keyframeTimes(slowed, "b", ClipProperty.SPEED))
        assertEquals(2f, ClipKeyEdits.speedAt(slowed, "b", 4 * SEC))
        assertEquals(0.5f, ClipKeyEdits.speedAt(slowed, "b", keyUs))

        // Set again at that keyframe, it changes it rather than adding one.
        val slower = ClipKeyEdits.setSpeed(slowed, "b", keyUs, 0.25f)
        assertEquals(listOf(2f, 0.25f), slower.b().keyframes.speed.map { it.value })
        // Without keyframes the speed is the clip's own, everywhere.
        assertEquals(0.5f, ClipKeyEdits.setSpeed(p, "b", 5 * SEC, 0.5f).b().speed)
    }

    @Test
    fun `a speed that would make a clip too short is turned down, and a photo has no speed`() {
        val short = video("s", 1).copy(trimEndUs = 200_000)
        val keyed = project(short.copy(keyframes = ClipKeyframes(speed = listOf(Key(0, 1f)))))
        // Four times as fast, a fifth of a second lasts less than the shortest a clip can be.
        assertSame(keyed, ClipKeyEdits.setSpeed(keyed, "s", 0, 4f))
        // Without keyframes the speed goes as far as it can.
        assertEquals(2f, ClipKeyEdits.setSpeed(project(short), "s", 0, 4f).clips[0].speed)

        val photos = project(image("i", 3))
        assertSame(photos, ClipKeyEdits.addKeyframe(photos, "i", ClipProperty.SPEED, SEC))
        assertSame(photos, ClipKeyEdits.setSpeed(photos, "i", SEC, 2f))
        assertSame(photos, ClipKeyEdits.applySpeedRamp(photos, "i", SpeedRampPreset.HERO, SEC))
        assertEquals(1f, ClipKeyEdits.speedAt(photos, "i", SEC))
    }

    @Test
    fun `faster clips keep overlays within the timeline, and clearing keeps the speed at the playhead`() {
        val text = TextOverlay(id = "t", startUs = 6 * SEC, endUs = 7 * SEC, text = "GO")
        val slow = ClipKeyEdits.addKeyframe(p.copy(overlays = listOf(text)), "b", ClipProperty.SPEED, 4 * SEC)
        val fast = ClipKeyEdits.setSpeed(slow, "b", 4 * SEC, 4f)
        // 6 s of the source at 4x: the timeline is now 5.5 s long, and the text ends with it.
        assertEquals(5_500_000L, fast.durationUs)
        assertEquals(5_500_000L, fast.overlays.single().endUs)

        val ramped = ClipKeyEdits.setSpeed(slow, "b", 5_500_000, 0.5f)
        val cleared = ClipKeyEdits.clearKeyframes(ramped, "b", ClipProperty.SPEED, 4 * SEC)
        assertTrue(cleared.b().keyframes.speed.isEmpty())
        assertEquals(2f, cleared.b().speed)
        assertEquals(3 * SEC, TimelineMath.durationUs(cleared.b()))
    }

    @Test
    fun `reset plays a clip at normal speed all the way through`() {
        val text = TextOverlay(id = "t", startUs = 8 * SEC, endUs = 12 * SEC, text = "GO")
        val ramped = ClipKeyEdits.applySpeedRamp(p.copy(overlays = listOf(text)), "b", SpeedRampPreset.MONTAGE, 5 * SEC)
        val reset = ClipKeyEdits.resetSpeed(ramped, "b")
        assertTrue(reset.b().keyframes.speed.isEmpty())
        assertEquals(1f, reset.b().speed)
        // 6 s of its source at 1x, after "a": the timeline is 10 s long, and the text ends with it.
        assertEquals(10 * SEC, reset.durationUs)
        assertEquals(10 * SEC, reset.overlays.single().endUs)
        assertEquals(reset, ClipKeyEdits.resetSpeed(reset, "b"))
        val photos = project(image("i", 3))
        assertSame(photos, ClipKeyEdits.resetSpeed(photos, "i"))
    }

    @Test
    fun `hero and bullet time slow down around the playhead, clear of the clip's ends`() {
        val clip = video("v", 10)
        val one = project(clip)
        val hero = ClipKeyEdits.applySpeedRamp(one, "v", SpeedRampPreset.HERO, 6 * SEC)
        assertEquals(
            listOf(Key(5_100_000L, 1f), Key(5_600_000L, 0.3f), Key(6_400_000L, 0.3f), Key(6_900_000L, 1f)),
            hero.clips[0].keyframes.speed,
        )
        assertTrue(TimelineMath.durationUs(hero.clips[0]) > 11 * SEC)
        // Too near the start, the slow-down moves clear of it.
        val early = ClipKeyEdits.applySpeedRamp(one, "v", SpeedRampPreset.HERO, 200_000)
        assertEquals(0L, early.clips[0].keyframes.speed.first().atUs)
        // With the playhead on another clip, around the middle.
        val two = project(clip, video("w", 4))
        val middle = ClipKeyEdits.applySpeedRamp(two, "v", SpeedRampPreset.HERO, 12 * SEC)
        assertEquals(listOf(4_100_000L, 4_600_000L, 5_400_000L, 5_900_000L), middle.clips[0].keyframes.speed.map { it.atUs })

        val bullet = ClipKeyEdits.applySpeedRamp(one, "v", SpeedRampPreset.BULLET, 6 * SEC)
        assertEquals(
            listOf(Key(5_400_000L, 2.5f), Key(5_700_000L, 0.2f), Key(6_300_000L, 0.2f), Key(6_600_000L, 2.5f)),
            bullet.clips[0].keyframes.speed,
        )
        // A preset takes the place of the speed keyframes there were.
        val again = ClipKeyEdits.applySpeedRamp(bullet, "v", SpeedRampPreset.HERO, 6 * SEC)
        assertEquals(listOf(1f, 0.3f, 0.3f, 1f), again.clips[0].keyframes.speed.map { it.value })
    }

    @Test
    fun `the other ramps follow the clip's ends`() {
        val one = project(video("v", 10))
        fun keys(preset: SpeedRampPreset) = ClipKeyEdits.applySpeedRamp(one, "v", preset, 0).clips[0].keyframes.speed
        assertEquals(listOf(Key(0L, 3f), Key(SEC, 1f)), keys(SpeedRampPreset.FAST_START))
        assertEquals(listOf(Key(9 * SEC, 1f), Key(10 * SEC, 3f)), keys(SpeedRampPreset.FAST_END))
        assertEquals(listOf(Key(8_500_000L, 1f), Key(9_500_000L, 0.3f)), keys(SpeedRampPreset.SLOW_FINISH))
        assertEquals(
            listOf(Key(0L, 2f), Key(2_500_000L, 0.5f), Key(5 * SEC, 2f), Key(7_500_000L, 0.5f), Key(10 * SEC, 2f)),
            keys(SpeedRampPreset.MONTAGE),
        )
        // A keyframe at the very end shows just before it: within the rounding of the ramp's spans.
        val end = ClipKeyEdits.applySpeedRamp(one, "v", SpeedRampPreset.FAST_END, 0)
        val endUs = TimelineMath.durationUs(end.clips[0])
        assertTrue(endUs - ClipKeyEdits.keyframeTimes(end, "v", ClipProperty.SPEED).last() in 1L..50L)
    }

    @Test
    fun `a ramped video split in two lasts as long, a replay plays at its own speed, and trims allow for its fastest`() {
        val ramped = video("v", 10).copy(keyframes = ClipKeyframes(speed = listOf(Key(2 * SEC, 1f), Key(4 * SEC, 0.25f))))
        val whole = TimelineMath.durationUs(ramped)
        val split = VideoEdits.splitAt(project(ramped), 3 * SEC, "v2")
        assertTrue(abs(split.durationUs - whole) <= 2)
        assertEquals(listOf(ramped.keyframes.speed, ramped.keyframes.speed), split.clips.map { it.keyframes.speed })
        // The cut is at the moment the playhead showed.
        assertEquals(ClipMotion.sourceUs(ramped, 3 * SEC), split.clips[1].trimStartUs)

        val replayed = VideoEdits.insertReplay(project(ramped), 3 * SEC, replayId = "r", splitId = "v2")
        val replay = replayed.clips.single { it.id == "r" }
        assertTrue(replay.keyframes.speed.isEmpty())
        assertEquals(VideoEdits.DEFAULT_REPLAY_SPEED, replay.speed)

        val fast = video("f", 10).copy(keyframes = ClipKeyframes(speed = listOf(Key(0, 4f))))
        val trimmed = VideoEdits.trimClip(project(fast), "f", 0, 100_000)
        assertEquals(400_000L, trimmed.clips[0].trimEndUs)
        assertTrue(TimelineMath.durationUs(trimmed.clips[0]) >= VideoEdits.MIN_CLIP_DURATION_US)
    }
}
