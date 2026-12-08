package io.github.sophanitkeo.editingapp.core.photo

import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.FinalSetFormat
import io.github.sophanitkeo.editingapp.core.model.MatchResult
import io.github.sophanitkeo.editingapp.core.model.Player
import io.github.sophanitkeo.editingapp.core.model.ScoreboardConfig
import io.github.sophanitkeo.editingapp.core.model.ScoreboardKind
import io.github.sophanitkeo.editingapp.core.model.ScoreboardOverlay
import io.github.sophanitkeo.editingapp.core.model.SetResult
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.TennisRules
import io.github.sophanitkeo.editingapp.core.photo
import io.github.sophanitkeo.editingapp.core.render.ScoreState
import io.github.sophanitkeo.editingapp.core.sports.SetScore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PhotoSceneTest {

    private fun tennis(vararg sets: SetResult, rules: TennisRules = TennisRules()) =
        MatchResults.tennisScore(rules, MatchResult(sets = sets.toList()))

    @Test
    fun `a typed-in tennis result is a finished match`() {
        val score = tennis(SetResult(6, 4), SetResult(3, 6), SetResult(7, 6, tiebreakLoserPoints = 5))
        assertEquals(Player.A, score.winner)
        assertEquals(listOf(Player.A, Player.B, Player.A), score.sets.map { it.winner })
        // 7-6(5): the loser's tiebreak points show; the winner won the tiebreak 7-5.
        assertEquals(SetScore(7, 6, tiebreakA = 7, tiebreakB = 5), score.sets[2])
        assertEquals(5, score.sets[2].loserTiebreakPoints)
        assertEquals("", score.pointLabel(Player.A))
    }

    @Test
    fun `long tiebreaks, final-set tiebreaks and match tiebreaks`() {
        val long = tennis(SetResult(6, 7, tiebreakLoserPoints = 9))
        assertEquals(SetScore(6, 7, tiebreakA = 9, tiebreakB = 11), long.sets.single())
        assertEquals(Player.B, long.winner)

        val tenPoint = tennis(
            SetResult(6, 4),
            SetResult(4, 6),
            SetResult(7, 6, tiebreakLoserPoints = 3),
            rules = TennisRules(finalSet = FinalSetFormat.TIEBREAK_10),
        )
        assertEquals(SetScore(7, 6, tiebreakA = 10, tiebreakB = 3), tenPoint.sets.last())

        val matchTiebreak = tennis(
            SetResult(6, 4),
            SetResult(4, 6),
            SetResult(10, 8, tiebreakLoserPoints = 8),
            rules = TennisRules(finalSet = FinalSetFormat.MATCH_TIEBREAK),
        )
        // A match tiebreak's score is its points: there's no second tiebreak inside it.
        assertEquals(SetScore(10, 8, isMatchTiebreak = true), matchTiebreak.sets.last())
        assertEquals(Player.A, matchTiebreak.winner)
    }

    @Test
    fun `no winner while the sets are level, and none for a level set`() {
        assertNull(tennis().winner)
        assertNull(tennis(SetResult(6, 4), SetResult(2, 6)).winner)
        // A match stopped at 6-4 3-3 still has a leader.
        assertEquals(Player.A, tennis(SetResult(6, 4), SetResult(3, 3, tiebreakLoserPoints = 4)).winner)
        assertNull(tennis(SetResult(3, 3, tiebreakLoserPoints = 4)).sets.single().loserTiebreakPoints)
    }

    @Test
    fun `scoreboards on photos show their results`() {
        val tennisBoard = PhotoOverlays.scoreboard("s", Sport.TENNIS)
        val tennisScore = MatchResults.scoreOf(tennisBoard) as ScoreState.Tennis
        assertTrue(tennisScore.result)
        assertTrue(tennisScore.isFinished)
        assertEquals(Player.A, tennisScore.score.winner)
        assertEquals(listOf(SetScore(6, 4), SetScore(6, 4)), tennisScore.score.sets)

        val pointsBoard = PhotoOverlays.scoreboard("p", Sport.RUNNING)
        assertEquals(ScoreboardKind.POINTS, pointsBoard.config.kind)
        assertEquals(ScoreState.Points(0, 0), MatchResults.scoreOf(pointsBoard))
        assertEquals(
            ScoreState.Points(3, 0),
            MatchResults.scoreOf(pointsBoard.copy(result = MatchResult(pointsA = 3, pointsB = -2))),
        )

        // A board without a result shows a match that hasn't started, still as a result.
        val empty = ScoreboardOverlay("e", 0, 1, config = ScoreboardConfig(kind = ScoreboardKind.TENNIS))
        val emptyScore = MatchResults.scoreOf(empty) as ScoreState.Tennis
        assertTrue(emptyScore.isFinished)
        assertTrue(emptyScore.score.sets.isEmpty())
        assertNull(emptyScore.score.winner)
    }

    @Test
    fun `a video score is finished only once the match is won`() {
        val live = ScoreState.Tennis(tennis(SetResult(6, 4)).copy(winner = null))
        assertFalse(live.isFinished)
        assertTrue(ScoreState.Tennis(tennis(SetResult(6, 4), SetResult(6, 4))).isFinished)
    }

    @Test
    fun `the photo's scene has every overlay in order`() {
        val board = PhotoOverlays.scoreboard("s", Sport.TENNIS)
        val badge = PhotoOverlays.badge("b", Badge.WIN)
        val project = photo().copy(sport = Sport.TENNIS, overlays = listOf(board, badge))
        val scene = PhotoScene.of(project)
        assertEquals(listOf(board, badge), scene.items.map { it.overlay })
        assertEquals(Sport.TENNIS, scene.sport)
        assertNull(scene.clipBadge)
        assertEquals(MatchResults.scoreOf(board), scene.items[0].score)
        assertNull(scene.items[1].score)
    }
}
