package io.github.sophanitkeo.editingapp.core.sports

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.model.ClipTime
import io.github.sophanitkeo.editingapp.core.model.Player
import io.github.sophanitkeo.editingapp.core.model.ScoreEvent
import io.github.sophanitkeo.editingapp.core.model.ScoreboardConfig
import io.github.sophanitkeo.editingapp.core.model.ScoreboardKind
import io.github.sophanitkeo.editingapp.core.model.ScoreboardOverlay
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.project
import io.github.sophanitkeo.editingapp.core.timeline.VideoEdits
import io.github.sophanitkeo.editingapp.core.video
import kotlin.test.Test
import kotlin.test.assertEquals

class ScoreTimelineTest {
    private val board = ScoreboardOverlay(id = "sb", startUs = 0, endUs = 20 * SEC)

    // Two 10 s clips: a plays from 0 to 10 s, b from 10 to 20 s.
    private val base = project(video("a", 10), video("b", 10), sport = Sport.TENNIS).copy(overlays = listOf(board))

    private fun VideoProject.point(
        timelineUs: Long,
        player: Player,
        id: String,
        scoreboardId: String = "sb",
        delta: Int = 1,
    ): VideoProject = VideoEdits.addScoreEvent(this, scoreboardId, timelineUs, player, id, delta)

    private fun VideoProject.tennisPointsAt(timelineUs: Long): Pair<Int, Int> =
        ScoreTimeline.tennisScoreAt(this, board, timelineUs).let { it.pointsA to it.pointsB }

    @Test
    fun `the score counts every point up to the playhead`() {
        val p = base.point(2 * SEC, Player.A, "e1").point(5 * SEC, Player.B, "e2").point(11 * SEC, Player.A, "e3")
        assertEquals(0 to 0, p.tennisPointsAt(0))
        assertEquals(1 to 0, p.tennisPointsAt(2 * SEC))
        assertEquals(1 to 0, p.tennisPointsAt(5 * SEC - 1))
        assertEquals(1 to 1, p.tennisPointsAt(5 * SEC))
        assertEquals(2 to 1, p.tennisPointsAt(20 * SEC))
    }

    @Test
    fun `points follow their clips when clips are reordered`() {
        val p = base.point(2 * SEC, Player.A, "e1").point(11 * SEC, Player.B, "e3")
        // b now plays first.
        val swapped = VideoEdits.moveClip(p, 1, 0)
        assertEquals(
            listOf("e3" to SEC, "e1" to 12 * SEC),
            ScoreTimeline.timedEvents(swapped, "sb").map { it.event.id to it.timelineUs },
        )
        assertEquals(0 to 1, swapped.tennisPointsAt(SEC))
    }

    @Test
    fun `a point whose moment was trimmed away counts at the clip edge`() {
        val p = base.point(2 * SEC, Player.A, "e1")
        val trimmed = VideoEdits.trimClip(p, "a", 3 * SEC, 10 * SEC)
        assertEquals(listOf(0L), ScoreTimeline.timedEvents(trimmed, "sb").map { it.timelineUs })
        assertEquals(1 to 0, trimmed.tennisPointsAt(0))
    }

    @Test
    fun `points at the same moment keep the order they were recorded in`() {
        val p = base.point(SEC, Player.B, "first").point(SEC, Player.A, "second")
        assertEquals(listOf("first", "second"), ScoreTimeline.timedEvents(p, "sb").map { it.event.id })
    }

    @Test
    fun `points of other scoreboards and of missing clips are ignored`() {
        val other = ScoreboardOverlay(id = "other", startUs = 0, endUs = 20 * SEC)
        val p = base.copy(overlays = listOf(board, other))
            .point(SEC, Player.A, "mine")
            .point(SEC, Player.A, "theirs", scoreboardId = "other")
        val withStale = p.copy(scoreEvents = p.scoreEvents + ScoreEvent("ghost", "sb", ClipTime("deleted", 0), Player.B))
        assertEquals(listOf("mine"), ScoreTimeline.timedEvents(withStale, "sb").map { it.event.id })
        assertEquals(1 to 0, withStale.tennisPointsAt(20 * SEC))
    }

    @Test
    fun `points board totals never go below zero`() {
        val pointsBoard = ScoreboardOverlay(
            id = "pb",
            startUs = 0,
            endUs = 20 * SEC,
            config = ScoreboardConfig(kind = ScoreboardKind.POINTS),
        )
        val p = base.copy(overlays = listOf(pointsBoard))
            .point(SEC, Player.A, "e1", "pb")
            .point(3 * SEC, Player.A, "e2", "pb", delta = 2)
            .point(4 * SEC, Player.B, "e3", "pb")
            .point(6 * SEC, Player.A, "e4", "pb", delta = -5)
        assertEquals(mapOf(Player.A to 0, Player.B to 0), ScoreTimeline.pointsAt(p, "pb", 0))
        assertEquals(mapOf(Player.A to 3, Player.B to 1), ScoreTimeline.pointsAt(p, "pb", 5 * SEC))
        assertEquals(mapOf(Player.A to 0, Player.B to 1), ScoreTimeline.pointsAt(p, "pb", 7 * SEC))
    }

    @Test
    fun `the latest point counted is the last one at or before the playhead`() {
        val p = base.point(2 * SEC, Player.A, "e1").point(5 * SEC, Player.B, "e2")
        assertEquals(null, ScoreTimeline.lastEventAt(p, "sb", 2 * SEC - 1))
        assertEquals("e1", ScoreTimeline.lastEventAt(p, "sb", 2 * SEC)?.id)
        assertEquals("e2", ScoreTimeline.lastEventAt(p, "sb", 20 * SEC)?.id)
    }
}
