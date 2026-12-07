package io.github.sophanitkeo.editingapp.core.sports

import io.github.sophanitkeo.editingapp.core.model.FinalSetFormat
import io.github.sophanitkeo.editingapp.core.model.Player
import io.github.sophanitkeo.editingapp.core.model.TennisRules

/** The kinds of tiebreak, and the points needed to win one (by two). */
enum class TiebreakKind(val target: Int) {
    /** The usual 7-point tiebreak at 6-6. */
    SET(7),

    /** A 10-point tiebreak at 6-6 in the deciding set. */
    FINAL_SET_TEN(10),

    /** A 10-point tiebreak played instead of the deciding set. */
    MATCH(10),
}

/** A finished set. For a match tiebreak, the "games" are the tiebreak points (for example 10-8). */
data class SetScore(
    val gamesA: Int,
    val gamesB: Int,
    val tiebreakA: Int? = null,
    val tiebreakB: Int? = null,
    val isMatchTiebreak: Boolean = false,
) {
    val winner: Player get() = if (gamesA > gamesB) Player.A else Player.B

    fun games(player: Player): Int = if (player == Player.A) gamesA else gamesB

    /** The loser's tiebreak points, shown in small type as in "7-6(5)". */
    val loserTiebreakPoints: Int?
        get() = if (tiebreakA == null || tiebreakB == null) null else minOf(tiebreakA, tiebreakB)
}

/** What a TV graphic would call out about the next point. */
enum class TennisCallout { MATCH_POINT, SET_POINT, BREAK_POINT, DEUCE }

/**
 * The full score of a tennis match. Immutable: [pointWonBy] returns the next score.
 *
 * Covers advantage and no-ad games, tiebreaks at 6-6 (with the alternating serve order), the three
 * deciding-set formats in [FinalSetFormat], best of 3 or 5, and who serves next.
 */
data class TennisScore(
    val rules: TennisRules,
    /** Finished sets, in order. */
    val sets: List<SetScore>,
    val gamesA: Int,
    val gamesB: Int,
    /** Points in the current game, or tiebreak points during a tiebreak. */
    val pointsA: Int,
    val pointsB: Int,
    /** The tiebreak being played, or null during a normal game. */
    val tiebreak: TiebreakKind?,
    /** Who serves the next point. */
    val server: Player,
    /** Who served the first point of the current tiebreak. */
    val tiebreakFirstServer: Player?,
    val winner: Player?,
) {
    val isMatchOver: Boolean get() = winner != null

    fun setsWon(player: Player): Int = sets.count { it.winner == player }

    fun games(player: Player): Int = if (player == Player.A) gamesA else gamesB

    fun points(player: Player): Int = if (player == Player.A) pointsA else pointsB

    /** True when the set being played decides the match. */
    val isDecidingSet: Boolean
        get() = setsWon(Player.A) == rules.setsToWin - 1 && setsWon(Player.B) == rules.setsToWin - 1

    val isDeuce: Boolean get() = tiebreak == null && winner == null && pointsA >= 3 && pointsA == pointsB

    /**
     * What to show for [player]'s points: "0", "15", "30", "40" or "AD" in a game, the point count in a
     * tiebreak, and an empty string once the match is over.
     */
    fun pointLabel(player: Player): String {
        if (winner != null) return ""
        val mine = points(player)
        if (tiebreak != null) return mine.toString()
        val theirs = points(player.opponent)
        if (mine >= 3 && theirs >= 3) return if (mine > theirs) "AD" else "40"
        return POINT_NAMES[minOf(mine, 3)]
    }

    fun pointWonBy(player: Player): TennisScore {
        if (winner != null) return this
        val tiebreak = tiebreak
        return if (tiebreak != null) tiebreakPointWonBy(player, tiebreak) else gamePointWonBy(player)
    }

    /** Would winning the next point win the match for [player]? */
    fun isMatchPoint(player: Player): Boolean = winner == null && pointWonBy(player).winner == player

    /** Would winning the next point win the current set for [player]? */
    fun isSetPoint(player: Player): Boolean {
        if (winner != null) return false
        val next = pointWonBy(player)
        return next.sets.size > sets.size && next.sets.last().winner == player
    }

    /** Is [player] receiving and one point from winning the game? */
    fun isBreakPoint(player: Player): Boolean {
        if (winner != null || tiebreak != null || player == server) return false
        val next = pointWonBy(player)
        return next.games(player) > games(player) || next.sets.size > sets.size
    }

    /** The most important thing to call out before the next point, if anything. */
    fun callout(): TennisCallout? = when {
        winner != null -> null
        isMatchPoint(Player.A) || isMatchPoint(Player.B) -> TennisCallout.MATCH_POINT
        isSetPoint(Player.A) || isSetPoint(Player.B) -> TennisCallout.SET_POINT
        isBreakPoint(server.opponent) -> TennisCallout.BREAK_POINT
        isDeuce -> TennisCallout.DEUCE
        else -> null
    }

    private fun gamePointWonBy(player: Player): TennisScore {
        val a = pointsA + if (player == Player.A) 1 else 0
        val b = pointsB + if (player == Player.B) 1 else 0
        val won = if (player == Player.A) a else b
        val lost = if (player == Player.A) b else a
        val gameOver = if (rules.noAd) won >= 4 else won >= 4 && won - lost >= 2
        return if (gameOver) gameWonBy(player) else copy(pointsA = a, pointsB = b)
    }

    private fun gameWonBy(player: Player): TennisScore {
        val a = gamesA + if (player == Player.A) 1 else 0
        val b = gamesB + if (player == Player.B) 1 else 0
        val won = if (player == Player.A) a else b
        val lost = if (player == Player.A) b else a
        val nextServer = server.opponent
        val target = rules.gamesPerSet
        if (won >= target && won - lost >= 2) return setWon(SetScore(a, b), nextServer)
        if (a == target && b == target) {
            val kind = if (isDecidingSet && rules.finalSet == FinalSetFormat.TIEBREAK_10) {
                TiebreakKind.FINAL_SET_TEN
            } else {
                TiebreakKind.SET
            }
            return copy(
                gamesA = a,
                gamesB = b,
                pointsA = 0,
                pointsB = 0,
                tiebreak = kind,
                server = nextServer,
                tiebreakFirstServer = nextServer,
            )
        }
        return copy(gamesA = a, gamesB = b, pointsA = 0, pointsB = 0, server = nextServer)
    }

    private fun tiebreakPointWonBy(player: Player, kind: TiebreakKind): TennisScore {
        val a = pointsA + if (player == Player.A) 1 else 0
        val b = pointsB + if (player == Player.B) 1 else 0
        val won = if (player == Player.A) a else b
        val lost = if (player == Player.A) b else a
        val firstServer = tiebreakFirstServer ?: server
        if (won >= kind.target && won - lost >= 2) {
            val set = if (kind == TiebreakKind.MATCH) {
                SetScore(a, b, isMatchTiebreak = true)
            } else {
                SetScore(
                    gamesA = gamesA + if (player == Player.A) 1 else 0,
                    gamesB = gamesB + if (player == Player.B) 1 else 0,
                    tiebreakA = a,
                    tiebreakB = b,
                )
            }
            // Whoever received first in the tiebreak serves first in the next set.
            return setWon(set, firstServer.opponent)
        }
        return copy(pointsA = a, pointsB = b, server = tiebreakServer(firstServer, a + b))
    }

    private fun setWon(set: SetScore, nextServer: Player): TennisScore {
        val allSets = sets + set
        val matchWinner = Player.entries.firstOrNull { p -> allSets.count { it.winner == p } >= rules.setsToWin }
        val next = copy(
            sets = allSets,
            gamesA = 0,
            gamesB = 0,
            pointsA = 0,
            pointsB = 0,
            tiebreak = null,
            tiebreakFirstServer = null,
            server = nextServer,
            winner = matchWinner,
        )
        return if (matchWinner != null) next else next.startingSet()
    }

    /** A deciding set played as a match tiebreak starts straight in the tiebreak. */
    private fun startingSet(): TennisScore =
        if (isDecidingSet && rules.finalSet == FinalSetFormat.MATCH_TIEBREAK) {
            copy(tiebreak = TiebreakKind.MATCH, tiebreakFirstServer = server)
        } else {
            this
        }

    companion object {
        private val POINT_NAMES = listOf("0", "15", "30", "40")

        fun start(rules: TennisRules = TennisRules(), firstServer: Player = Player.A): TennisScore = TennisScore(
            rules = rules,
            sets = emptyList(),
            gamesA = 0,
            gamesB = 0,
            pointsA = 0,
            pointsB = 0,
            tiebreak = null,
            server = firstServer,
            tiebreakFirstServer = null,
            winner = null,
        ).startingSet()

        /**
         * Who serves a tiebreak point after [pointsPlayed] points: the first server serves one
         * point, then the players alternate every two points.
         */
        fun tiebreakServer(firstServer: Player, pointsPlayed: Int): Player = when {
            pointsPlayed == 0 -> firstServer
            ((pointsPlayed - 1) / 2) % 2 == 0 -> firstServer.opponent
            else -> firstServer
        }
    }
}
