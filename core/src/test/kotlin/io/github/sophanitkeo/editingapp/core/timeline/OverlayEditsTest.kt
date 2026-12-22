package io.github.sophanitkeo.editingapp.core.timeline

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.model.Animation
import io.github.sophanitkeo.editingapp.core.model.AnimationKind
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.ClipTime
import io.github.sophanitkeo.editingapp.core.model.Keyframe
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.MediaKind
import io.github.sophanitkeo.editingapp.core.model.MediaOverlay
import io.github.sophanitkeo.editingapp.core.model.Motion
import io.github.sophanitkeo.editingapp.core.model.MusicTrack
import io.github.sophanitkeo.editingapp.core.model.Player
import io.github.sophanitkeo.editingapp.core.model.ScoreEvent
import io.github.sophanitkeo.editingapp.core.model.ScoreboardConfig
import io.github.sophanitkeo.editingapp.core.model.ScoreboardKind
import io.github.sophanitkeo.editingapp.core.model.ScoreboardOverlay
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.SportIcon
import io.github.sophanitkeo.editingapp.core.model.StatType
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.photoLayer
import io.github.sophanitkeo.editingapp.core.project
import io.github.sophanitkeo.editingapp.core.video
import io.github.sophanitkeo.editingapp.core.videoLayer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class OverlayEditsTest {
    // 15 s long.
    private val p = project(video("a", 10), video("b", 5))
    private val text = TextOverlay(id = "t", startUs = 2 * SEC, endUs = 4 * SEC, text = "GO")

    @Test
    fun `default timing starts at the playhead and stays inside the timeline`() {
        assertEquals(5 * SEC to 8 * SEC, VideoEdits.defaultTiming(p, 5 * SEC))
        assertEquals(12 * SEC to 15 * SEC, VideoEdits.defaultTiming(p, 14 * SEC))
        assertEquals(0L to 3 * SEC, VideoEdits.defaultTiming(p, -SEC))
        assertEquals(0L to VideoEdits.DEFAULT_OVERLAY_DURATION_US, VideoEdits.defaultTiming(project(), 5 * SEC))
        assertEquals(0L to SEC, VideoEdits.defaultTiming(project(video("s", 1)), 0))
    }

    @Test
    fun `add, update, move and remove overlays`() {
        val added = VideoEdits.addOverlay(p, text)
        assertEquals(listOf(text), added.overlays)

        val renamed = VideoEdits.updateOverlay(added, text.copy(text = "PB!"))
        assertEquals("PB!", assertIs<TextOverlay>(renamed.overlays.single()).text)
        assertSame(added, VideoEdits.updateOverlay(added, text.copy(id = "missing")))

        val placement = Transform(centerX = 0.2f, centerY = 0.9f, scale = 1.5f)
        assertEquals(placement, VideoEdits.moveOverlay(added, "t", placement).overlays.single().transform)
        assertSame(added, VideoEdits.moveOverlay(added, "missing", placement))

        assertTrue(VideoEdits.removeOverlay(added, "t").overlays.isEmpty())
        assertSame(added, VideoEdits.removeOverlay(added, "missing"))
    }

    @Test
    fun `a copy of an overlay looks and moves the same, a little beside it`() {
        val moving = text.copy(
            transform = Transform(centerX = 0.3f, centerY = 0.4f, scale = 1.5f),
            motion = Motion(
                keyframes = listOf(Keyframe(0, Transform(centerX = 0.3f, centerY = 0.2f)), Keyframe(SEC, Transform(centerX = 0.6f, centerY = 0.95f))),
                enter = Animation(AnimationKind.POP),
            ),
        )
        val withText = VideoEdits.addOverlay(p, moving)
        val copied = VideoEdits.duplicateOverlay(withText, "t", "copy")
        assertEquals(listOf("t", "copy"), copied.overlays.map { it.id }, "the copy is on top")
        assertEquals(moving, copied.overlays.first())
        val copy = assertIs<TextOverlay>(copied.overlays.last())
        assertEquals("GO", copy.text)
        assertEquals(moving.startUs to moving.endUs, copy.startUs to copy.endUs)
        assertEquals(Transform(centerX = 0.3f, centerY = 0.4f + VideoEdits.COPY_DISTANCE, scale = 1.5f), copy.transform)
        assertEquals(moving.motion.enter, copy.motion.enter)
        // Its keyframes go along, as far as the frame's edge.
        assertEquals(listOf(0.2f + VideoEdits.COPY_DISTANCE, 1f), copy.motion.keyframes.map { it.transform.centerY })

        // In the lower half there's more room above.
        val low = VideoEdits.addOverlay(p, text.copy(transform = Transform(centerY = 0.9f)))
        assertEquals(0.9f - VideoEdits.COPY_DISTANCE, VideoEdits.duplicateOverlay(low, "t", "copy").overlays.last().transform.centerY)
        assertSame(withText, VideoEdits.duplicateOverlay(withText, "missing", "copy"))
    }

    @Test
    fun `a scoreboard has no copy`() {
        val withBoard = VideoEdits.addOverlay(p, ScoreboardOverlay(id = "sb", startUs = 0, endUs = 15 * SEC))
        assertSame(withBoard, VideoEdits.duplicateOverlay(withBoard, "sb", "copy"))
    }

    @Test
    fun `an overlay added past the end is pulled inside`() {
        val late = text.copy(startUs = 20 * SEC, endUs = 22 * SEC)
        val added = VideoEdits.addOverlay(p, late).overlays.single()
        assertEquals(13 * SEC, added.startUs)
        assertEquals(15 * SEC, added.endUs)
    }

    @Test
    fun `overlay timing is clamped to the timeline and a minimum length`() {
        val withText = VideoEdits.addOverlay(p, text)
        fun timing(startUs: Long, endUs: Long): Pair<Long, Long> =
            VideoEdits.setOverlayTiming(withText, "t", startUs, endUs).overlays.single().let { it.startUs to it.endUs }

        assertEquals(SEC to 6 * SEC, timing(SEC, 6 * SEC))
        assertEquals(0L to 3 * SEC, timing(-5 * SEC, 3 * SEC))
        assertEquals(14_900_000L to 15 * SEC, timing(14_990_000, 20 * SEC))
        assertEquals(5 * SEC to 5_100_000L, timing(5 * SEC, 5 * SEC))
        assertSame(withText, VideoEdits.setOverlayTiming(withText, "missing", 0, SEC))
    }

    @Test
    fun `clamping leaves overlays that fit alone`() {
        val withText = VideoEdits.addOverlay(p, text)
        assertSame(withText, VideoEdits.clampOverlays(withText))
        val tooLong = p.copy(overlays = listOf(text.copy(startUs = 0, endUs = 30 * SEC)))
        val clamped = VideoEdits.clampOverlays(tooLong).overlays.single()
        assertEquals(0L, clamped.startUs)
        assertEquals(15 * SEC, clamped.endUs)
    }

    @Test
    fun `a video layer keeps to its file when its ends are dragged`() {
        // 2 s to 8 s on the timeline, playing from 3 s into a 10 s file.
        val layer = videoLayer().copy(trimStartUs = 3 * SEC)
        val withLayer = VideoEdits.addOverlay(p, layer)
        fun timing(startUs: Long, endUs: Long): MediaOverlay =
            assertIs(VideoEdits.setOverlayTiming(withLayer, "v", startUs, endUs).overlays.single())

        // Dragging the start keeps the footage where it is: it starts earlier or later in the file...
        val earlier = timing(SEC, 8 * SEC)
        assertEquals(SEC to 8 * SEC, earlier.startUs to earlier.endUs)
        assertEquals(2 * SEC, earlier.trimStartUs)
        assertEquals(5 * SEC, timing(4 * SEC, 8 * SEC).trimStartUs)
        // ...but no earlier than the timeline's start...
        val first = timing(0, 8 * SEC)
        assertEquals(0L to SEC, first.startUs to first.trimStartUs)
        // ...or the file's: shown from 5 s, its file starts at 2 s on the timeline.
        val later = withLayer.copy(overlays = listOf(layer.copy(startUs = 5 * SEC, endUs = 9 * SEC)))
        val pulled = assertIs<MediaOverlay>(VideoEdits.setOverlayTiming(later, "v", 0, 9 * SEC).overlays.single())
        assertEquals(2 * SEC, pulled.startUs)
        assertEquals(0L, pulled.trimStartUs)

        // Dragging the end goes no further than the file's end, 7 s after the layer's start.
        assertEquals(9 * SEC, timing(2 * SEC, 14 * SEC).endUs)
        assertEquals(3 * SEC, timing(2 * SEC, 14 * SEC).trimStartUs)
        assertEquals(5 * SEC, timing(2 * SEC, 5 * SEC).endUs)

        // Moved as a whole, it plays the same footage, as long as the file allows.
        val moved = timing(6 * SEC, 12 * SEC)
        assertEquals(6 * SEC to 12 * SEC, moved.startUs to moved.endUs)
        assertEquals(3 * SEC, moved.trimStartUs)
    }

    @Test
    fun `a photo layer is timed like any overlay`() {
        val withPhoto = VideoEdits.addOverlay(p, photoLayer())
        val photo = VideoEdits.setOverlayTiming(withPhoto, "i", 0, 15 * SEC).overlays.single()
        assertEquals(0L to 15 * SEC, photo.startUs to photo.endUs)
        val dragged = assertIs<MediaOverlay>(VideoEdits.setOverlayTiming(withPhoto, "i", SEC, 8 * SEC).overlays.single())
        assertEquals(SEC, dragged.startUs)
        assertEquals(0L, dragged.trimStartUs)
    }

    @Test
    fun `points need a scoreboard and stick to the footage`() {
        val board = ScoreboardOverlay(id = "sb", startUs = 0, endUs = 15 * SEC)
        val withBoard = VideoEdits.addOverlay(VideoEdits.addOverlay(p, board), text)
        val scored = VideoEdits.addScoreEvent(withBoard, "sb", 10 * SEC, Player.B, "e1")
        // At a boundary, the point belongs to the clip that just ended.
        assertEquals(ScoreEvent("e1", "sb", ClipTime("a", 10 * SEC), Player.B), scored.scoreEvents.single())
        // "t" is not a scoreboard.
        assertSame(withBoard, VideoEdits.addScoreEvent(withBoard, "t", SEC, Player.A, "e2"))
        assertSame(withBoard, VideoEdits.addScoreEvent(withBoard, "missing", SEC, Player.A, "e2"))

        assertTrue(VideoEdits.removeScoreEvent(scored, "e1").scoreEvents.isEmpty())
        assertSame(scored, VideoEdits.removeScoreEvent(scored, "missing"))
    }

    @Test
    fun `removing a scoreboard removes its points`() {
        val one = ScoreboardOverlay(id = "one", startUs = 0, endUs = 15 * SEC)
        val two = ScoreboardOverlay(
            id = "two",
            startUs = 0,
            endUs = 15 * SEC,
            config = ScoreboardConfig(kind = ScoreboardKind.POINTS),
        )
        var q = p.copy(overlays = listOf(one, two))
        q = VideoEdits.addScoreEvent(q, "one", SEC, Player.A, "e1")
        q = VideoEdits.addScoreEvent(q, "two", SEC, Player.A, "e2")
        val removed = VideoEdits.removeOverlay(q, "one")
        assertEquals(listOf("two"), removed.overlays.map { it.id })
        assertEquals(listOf("e2"), removed.scoreEvents.map { it.id })
    }

    @Test
    fun `music and clip audio settings are kept in range`() {
        val music = MusicTrack(
            uri = "content://audio/song",
            sourceDurationUs = 60 * SEC,
            startOffsetUs = 90 * SEC,
            volume = 1.4f,
            fadeInUs = -1,
            fadeOutUs = -1,
        )
        val withMusic = VideoEdits.setMusic(p, music)
        val set = assertNotNull(withMusic.music)
        assertEquals(60 * SEC - 1, set.startOffsetUs)
        assertEquals(1f, set.volume)
        assertEquals(0L, set.fadeInUs)
        assertEquals(0L, set.fadeOutUs)
        assertNull(VideoEdits.setMusic(withMusic, null).music)
        assertEquals(0.5f, VideoEdits.setClipAudioLevel(p, 0.5f).clipAudioLevel)
        assertEquals(0f, VideoEdits.setClipAudioLevel(p, -2f).clipAudioLevel)
    }
}

class OverlayFactoryTest {
    private val tenSeconds = project(video("a", 10))

    @Test
    fun `quick overlays start at the playhead`() {
        val text = OverlayFactory.text("t", tenSeconds, 4 * SEC, "FINISH")
        assertEquals(4 * SEC, text.startUs)
        assertEquals(7 * SEC, text.endUs)
        assertEquals("FINISH", text.text)
        val badge = OverlayFactory.badge("b", tenSeconds, 9 * SEC, Badge.PB)
        assertEquals(7 * SEC, badge.startUs)
        assertEquals(10 * SEC, badge.endUs)
        assertEquals(Badge.PB, badge.badge)
        assertEquals(SportIcon.TROPHY, OverlayFactory.sticker("s", tenSeconds, 0, SportIcon.TROPHY).icon)
    }

    @Test
    fun `layers start at the playhead, a video for as long as it lasts`() {
        val media = MediaInfo(1920, 1080, frameRate = 30f, hasAudio = true)
        val clip = OverlayFactory.layer("v", tenSeconds, 2 * SEC, "content://media/v", MediaKind.VIDEO, media, 4 * SEC)
        assertEquals(2 * SEC to 6 * SEC, clip.startUs to clip.endUs)
        assertEquals(4 * SEC, clip.sourceDurationUs)
        assertEquals(0L, clip.trimStartUs)
        assertTrue(clip.isVideo && clip.hasSound)
        assertEquals(Transform(), clip.transform)

        // A long video fills the timeline from the playhead, pulled back to fit.
        val long = OverlayFactory.layer("l", tenSeconds, 6 * SEC, "content://media/l", MediaKind.VIDEO, media, 60 * SEC)
        assertEquals(0L to 10 * SEC, long.startUs to long.endUs)
        assertEquals(60 * SEC, long.sourceDurationUs)

        val photo = OverlayFactory.layer("p", tenSeconds, 9 * SEC, "content://media/p", MediaKind.IMAGE, MediaInfo(4000, 3000))
        assertEquals(7 * SEC to 10 * SEC, photo.startUs to photo.endUs)
        assertEquals(0L, photo.sourceDurationUs)
        assertFalse(photo.hasSound)
        assertFalse(photo.isAnimated)
    }

    @Test
    fun `an animated GIF layer shows for the usual time, or once through if it's longer`() {
        val short = MediaInfo(320, 240, animationUs = SEC / 2)
        val gif = OverlayFactory.layer("g", tenSeconds, 2 * SEC, "content://media/g", MediaKind.IMAGE, short)
        assertEquals(2 * SEC to 5 * SEC, gif.startUs to gif.endUs)
        assertTrue(gif.isAnimated)
        assertFalse(gif.isVideo || gif.hasSound)
        assertEquals(Long.MAX_VALUE, gif.maxLengthUs, "it plays over and over for as long as it's made to show")

        val long = OverlayFactory.layer("h", tenSeconds, 2 * SEC, "content://media/h", MediaKind.IMAGE, short.copy(animationUs = 7 * SEC))
        assertEquals(2 * SEC to 9 * SEC, long.startUs to long.endUs)
        val longer = OverlayFactory.layer("i", tenSeconds, 2 * SEC, "content://media/i", MediaKind.IMAGE, short.copy(animationUs = 20 * SEC))
        assertEquals(0L to 10 * SEC, longer.startUs to longer.endUs, "pulled back to fit the timeline")
    }

    @Test
    fun `sport overlays cover the whole video`() {
        val tennis = OverlayFactory.scoreboard("sb", project(video("a", 10), sport = Sport.TENNIS))
        assertEquals(ScoreboardKind.TENNIS, tennis.config.kind)
        assertEquals(0L, tennis.startUs)
        assertEquals(10 * SEC, tennis.endUs)
        val running = OverlayFactory.scoreboard("sb", project(video("a", 10), sport = Sport.RUNNING))
        assertEquals(ScoreboardKind.POINTS, running.config.kind)

        val stats = OverlayFactory.stats("st", project(video("a", 10), sport = Sport.CYCLING), UnitSystem.IMPERIAL)
        assertEquals(
            listOf(StatType.DISTANCE, StatType.TIME, StatType.SPEED, StatType.ELEVATION_GAIN),
            stats.fields.map { it.stat },
        )
        assertEquals(UnitSystem.IMPERIAL, stats.units)
        assertEquals(10 * SEC, stats.endUs)

        // An empty project still gets an overlay with a usable length.
        assertEquals(VideoEdits.MIN_OVERLAY_DURATION_US, OverlayFactory.raceClock("rc", project()).endUs)
    }
}
