package io.github.sophanitkeo.editingapp.core.photo

import io.github.sophanitkeo.editingapp.core.model.FinalSetFormat
import io.github.sophanitkeo.editingapp.core.model.MatchResult
import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.Player
import io.github.sophanitkeo.editingapp.core.model.ScoreboardKind
import io.github.sophanitkeo.editingapp.core.model.ScoreboardOverlay
import io.github.sophanitkeo.editingapp.core.model.TennisRules
import io.github.sophanitkeo.editingapp.core.render.OverlayScene
import io.github.sophanitkeo.editingapp.core.render.SceneItem
import io.github.sophanitkeo.editingapp.core.render.ScoreState
import io.github.sophanitkeo.editingapp.core.sports.SetScore
import io.github.sophanitkeo.editingapp.core.sports.TennisScore
import io.github.sophanitkeo.editingapp.core.sports.TiebreakKind
import kotlin.math.max

/** What's drawn over a photo: every overlay, bottom to top, with scoreboards showing their typed-in results. */
object PhotoScene {

    fun of(project: PhotoProject): OverlayScene = OverlayScene(project.overlays.map(::itemOf), sport = project.sport)

    fun itemOf(overlay: OverlayItem): SceneItem = when (overlay) {
        is ScoreboardOverlay -> SceneItem(overlay, score = MatchResults.scoreOf(overlay))
        else -> SceneItem(overlay)
    }
}

/** Final scores typed in by hand, as scoreboards show them. */
object MatchResults {

    /** What [board] shows: its typed-in result, or no score yet. */
    fun scoreOf(board: ScoreboardOverlay): ScoreState {
        val result = board.result ?: MatchResult()
        return when (board.config.kind) {
            ScoreboardKind.TENNIS -> ScoreState.Tennis(tennisScore(board.config.tennis, result), result = true)
            ScoreboardKind.POINTS -> ScoreState.Points(result.pointsA.coerceAtLeast(0), result.pointsB.coerceAtLeast(0))
        }
    }

    /**
     * [result] as a finished tennis score. The winner is whoever won more sets, if anyone did; a set tied in games
     * counts for no one.
     */
    fun tennisScore(rules: TennisRules, result: MatchResult): TennisScore {
        val sets = result.sets.mapIndexed { index, set ->
            val decider = index == rules.bestOf - 1
            val matchTiebreak = decider && rules.finalSet == FinalSetFormat.MATCH_TIEBREAK
            val loserPoints = set.tiebreakLoserPoints?.takeIf { !matchTiebreak && set.gamesA != set.gamesB }
            if (loserPoints == null) {
                SetScore(set.gamesA, set.gamesB, isMatchTiebreak = matchTiebreak)
            } else {
                // Only the loser's points are shown; the winner's are the fewest that win a tiebreak with that many.
                val target = if (decider && rules.finalSet == FinalSetFormat.TIEBREAK_10) TiebreakKind.FINAL_SET_TEN else TiebreakKind.SET
                val winnerPoints = max(target.target, loserPoints + 2)
                val aWon = set.gamesA > set.gamesB
                SetScore(
                    gamesA = set.gamesA,
                    gamesB = set.gamesB,
                    tiebreakA = if (aWon) winnerPoints else loserPoints,
                    tiebreakB = if (aWon) loserPoints else winnerPoints,
                )
            }
        }
        val setsA = result.sets.count { it.gamesA > it.gamesB }
        val setsB = result.sets.count { it.gamesB > it.gamesA }
        val winner = when {
            setsA > setsB -> Player.A
            setsB > setsA -> Player.B
            else -> null
        }
        return TennisScore(
            rules = rules,
            sets = sets,
            gamesA = 0,
            gamesB = 0,
            pointsA = 0,
            pointsB = 0,
            tiebreak = null,
            server = Player.A,
            tiebreakFirstServer = null,
            winner = winner,
        )
    }
}
