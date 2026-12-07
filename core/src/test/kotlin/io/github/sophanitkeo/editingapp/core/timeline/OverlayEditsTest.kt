package io.github.sophanitkeo.editingapp.core.timeline

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.ClipTime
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
import io.github.sophanitkeo.editingapp.core.project
import io.github.sophanitkeo.editingapp.core.video
import kotlin.test.Test
import kotlin.test.assertEquals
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
