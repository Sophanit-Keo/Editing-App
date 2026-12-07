package io.github.sophanitkeo.editingapp.core.render

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.BadgeOverlay
import io.github.sophanitkeo.editingapp.core.model.ClockFormat
import io.github.sophanitkeo.editingapp.core.model.Player
import io.github.sophanitkeo.editingapp.core.model.RaceClockConfig
import io.github.sophanitkeo.editingapp.core.model.RaceClockOverlay
import io.github.sophanitkeo.editingapp.core.model.ScoreboardConfig
import io.github.sophanitkeo.editingapp.core.model.ScoreboardKind
import io.github.sophanitkeo.editingapp.core.model.ScoreboardOverlay
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.project
import io.github.sophanitkeo.editingapp.core.sports.ScoreTimeline
import io.github.sophanitkeo.editingapp.core.timeline.VideoEdits
import io.github.sophanitkeo.editingapp.core.video
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class OverlaySceneTest {
    private val gun = 1_700_000_000_000L
    private val tennis = ScoreboardOverlay(id = "sb", startUs = 0, endUs = 20 * SEC)
    private val title = TextOverlay(id = "t", startUs = 2 * SEC, endUs = 5 * SEC, text = "FINAL")
    private val clock = RaceClockOverlay(
        id = "c",
        startUs = 0,
        endUs = 20 * SEC,
        clock = RaceClockConfig(gunTimeEpochMs = gun, format = ClockFormat.AUTO),
    )

    // Two 10 s clips: a plays from 0 to 10 s, b from 10 to 20 s. a was recorded from 1 minute into the race.
    private val base = project(
        video("a", 10, recordedAtEpochMs = gun + 60_000),
        video("b", 10),
        sport = Sport.TENNIS,
    )

    private fun VideoProject.point(timelineUs: Long, player: Player, id: String, board: String = "sb", delta: Int = 1) =
        VideoEdits.addScoreEvent(this, board, timelineUs, player, id, delta)

    @Test
    fun `a project without overlays or badges has nothing to draw`() {
        val timeline = OverlayTimeline(base)
        assertFalse(timeline.hasContent)
        assertSame(OverlayScene.EMPTY, timeline.sceneAt(3 * SEC))
        assertTrue(timeline.sceneAt(3 * SEC).isEmpty)
    }

    @Test
    fun `overlays show from their start until just before their end, in project order`() {
        val p = base.copy(overlays = listOf(tennis, title))
        val timeline = OverlayTimeline(p)
        assertEquals(listOf("sb"), timeline.sceneAt(2 * SEC - 1).items.map { it.overlay.id })
        assertEquals(listOf("sb", "t"), timeline.sceneAt(2 * SEC).items.map { it.overlay.id })
        assertEquals(listOf("sb"), timeline.sceneAt(5 * SEC).items.map { it.overlay.id })
    }

    @Test
    fun `scoreboards show the same score as the score timeline`() {
        val p = base.copy(overlays = listOf(tennis))
            .point(2 * SEC, Player.A, "e1")
            .point(5 * SEC, Player.B, "e2")
            .point(5 * SEC, Player.A, "e3")
            .point(11 * SEC, Player.A, "e4")
            .point(12 * SEC, Player.A, "e5")
            .point(13 * SEC, Player.A, "e6")
        val timeline = OverlayTimeline(p)
        listOf(0L, 2 * SEC - 1, 2 * SEC, 5 * SEC, 9 * SEC, 11 * SEC, 13 * SEC, 19 * SEC).forEach { t ->
            val shown = timeline.sceneAt(t).items.single().score
            assertEquals(ScoreState.Tennis(ScoreTimeline.tennisScoreAt(p, tennis, t)), shown, "at $t")
        }
        val end = (timeline.scoreAt(tennis, 19 * SEC) as ScoreState.Tennis).score
        assertEquals(1, end.gamesA)
    }

    @Test
    fun `points boards add up their points and never go below zero`() {
        val board = tennis.copy(config = ScoreboardConfig(kind = ScoreboardKind.POINTS))
        val p = base.copy(overlays = listOf(board))
            .point(SEC, Player.A, "e1", delta = 3)
            .point(2 * SEC, Player.B, "e2")
            .point(3 * SEC, Player.A, "e3", delta = -5)
        val timeline = OverlayTimeline(p)
        assertEquals(ScoreState.Points(0, 0), timeline.sceneAt(0).items.single().score)
        assertEquals(ScoreState.Points(3, 1), timeline.sceneAt(2 * SEC).items.single().score)
        assertEquals(ScoreState.Points(0, 1), timeline.sceneAt(3 * SEC).items.single().score)
        assertEquals(1, ScoreState.Points(0, 1).of(Player.B))
    }

    @Test
    fun `race clocks show the race time, or nothing where it isn't known`() {
        val timeline = OverlayTimeline(base.copy(overlays = listOf(clock)))
        assertEquals("1:05", timeline.sceneAt(5 * SEC).items.single().clockText)
        // b has no recording time.
        assertNull(timeline.sceneAt(15 * SEC).items.single().clockText)
    }

    @Test
    fun `a clip's badge shows while the clip plays`() {
        val replayed = VideoEdits.insertReplay(base, 5 * SEC, "r", "a2", lengthUs = 2 * SEC)
        val timeline = OverlayTimeline(replayed)
        assertTrue(timeline.hasContent)
        assertNull(timeline.sceneAt(5 * SEC - 1).clipBadge)
        // The replay of 3..5 s at half speed lasts 4 s.
        assertEquals(Badge.REPLAY, timeline.sceneAt(5 * SEC).clipBadge)
        assertEquals(Badge.REPLAY, timeline.sceneAt(9 * SEC - 1).clipBadge)
        assertNull(timeline.sceneAt(9 * SEC).clipBadge)
        assertNull(timeline.sceneAt(-1).clipBadge)
        assertNull(timeline.sceneAt(1_000 * SEC).clipBadge)
    }

    @Test
    fun `moments that look the same have equal scenes`() {
        val badge = BadgeOverlay(id = "b", startUs = 0, endUs = 20 * SEC, badge = Badge.PB)
        val p = base.copy(overlays = listOf(tennis, badge)).point(4 * SEC, Player.A, "e1")
        val timeline = OverlayTimeline(p)
        assertEquals(timeline.sceneAt(SEC), timeline.sceneAt(3 * SEC))
        assertNotEquals(timeline.sceneAt(3 * SEC), timeline.sceneAt(4 * SEC))
        // A clock changes every second.
        val clocked = OverlayTimeline(base.copy(overlays = listOf(clock)))
        assertEquals(clocked.sceneAt(SEC), clocked.sceneAt(SEC + 900_000))
        assertNotEquals(clocked.sceneAt(SEC), clocked.sceneAt(2 * SEC))
    }
}
