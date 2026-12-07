package io.github.sophanitkeo.editingapp.core.sports

import io.github.sophanitkeo.editingapp.core.model.FinalSetFormat
import io.github.sophanitkeo.editingapp.core.model.Player
import io.github.sophanitkeo.editingapp.core.model.Player.A
import io.github.sophanitkeo.editingapp.core.model.Player.B
import io.github.sophanitkeo.editingapp.core.model.TennisRules
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** [player] wins the next [points] points. */
private fun TennisScore.win(player: Player, points: Int = 1): TennisScore {
    var score = this
    repeat(points) { score = score.pointWonBy(player) }
    return score
}

/** [player] wins [games] games to love (outside a tiebreak). */
private fun TennisScore.winGames(player: Player, games: Int): TennisScore = win(player, 4 * games)

/** Games won alternately, starting with [first], so neither side pulls ahead by two. */
private fun TennisScore.alternateGames(games: Int, first: Player = A): TennisScore {
    var score = this
    var player = first
    repeat(games) {
        score = score.winGames(player, 1)
        player = player.opponent
    }
    return score
}

/** Points won alternately, starting with [first]. */
private fun TennisScore.alternatePoints(points: Int, first: Player = A): TennisScore {
    var score = this
    var player = first
    repeat(points) {
        score = score.pointWonBy(player)
        player = player.opponent
    }
    return score
}

class TennisScoreTest {
    private val start = TennisScore.start()

    @Test
    fun `a match starts at love all`() {
        val score = TennisScore.start(firstServer = B)
        assertEquals(B, score.server)
        assertEquals("0", score.pointLabel(A))
        assertEquals("0", score.pointLabel(B))
        assertTrue(score.sets.isEmpty())
        assertNull(score.tiebreak)
        assertNull(score.winner)
        assertFalse(score.isMatchOver)
    }

    @Test
    fun `points are called 15, 30 and 40`() {
        assertEquals(listOf("15", "30", "40"), (1..3).map { start.win(A, it).pointLabel(A) })
        assertEquals("0", start.win(A, 3).pointLabel(B))
    }

    @Test
    fun `deuce and advantage`() {
        val deuce = start.win(A, 3).win(B, 3)
        assertTrue(deuce.isDeuce)
        assertEquals("40", deuce.pointLabel(A))
        assertEquals("40", deuce.pointLabel(B))

        val advantageA = deuce.win(A)
        assertFalse(advantageA.isDeuce)
        assertEquals("AD", advantageA.pointLabel(A))
        assertEquals("40", advantageA.pointLabel(B))
        assertTrue(advantageA.win(B).isDeuce)

        val game = advantageA.win(A)
        assertEquals(1, game.gamesA)
        assertEquals(0, game.pointsA)
        assertEquals(0, game.pointsB)
    }

    @Test
    fun `no-ad scoring plays one deciding point at deuce`() {
        val deuce = TennisScore.start(TennisRules(noAd = true)).win(A, 3).win(B, 3)
        assertTrue(deuce.isDeuce)
        assertEquals(1, deuce.win(B).gamesB)
    }

    @Test
    fun `serve changes every game, across sets`() {
        assertEquals(B, start.winGames(A, 1).server)
        assertEquals(A, start.winGames(A, 2).server)
        // Six games in the first set, so the seventh game (the first of set two) is A's again.
        assertEquals(A, start.winGames(A, 6).server)
        assertEquals(B, start.winGames(A, 7).server)
    }

    @Test
    fun `a set needs six games and a two-game lead`() {
        val oneSet = start.winGames(A, 6)
        assertEquals(listOf(SetScore(6, 0)), oneSet.sets)
        assertEquals(0, oneSet.gamesA)
        assertEquals(1, oneSet.setsWon(A))

        val fiveAll = start.alternateGames(10)
        assertEquals(5, fiveAll.gamesA)
        assertEquals(5, fiveAll.gamesB)
        val sixFive = fiveAll.winGames(A, 1)
        assertTrue(sixFive.sets.isEmpty())
        assertEquals(SetScore(7, 5), sixFive.winGames(A, 1).sets.single())
    }

    @Test
    fun `a seven-point tiebreak at six all`() {
        val sixAll = start.alternateGames(12)
        assertEquals(TiebreakKind.SET, sixAll.tiebreak)
        // Game 13 would have been A's serve, so A serves first in the tiebreak.
        assertEquals(A, sixAll.server)
        assertEquals(A, sixAll.tiebreakFirstServer)

        val sixPointsAll = sixAll.alternatePoints(12)
        assertEquals("6", sixPointsAll.pointLabel(A))
        assertEquals("6", sixPointsAll.pointLabel(B))
        // 7-6 is not enough: a tiebreak is won by two.
        val sevenSix = sixPointsAll.win(A)
        assertTrue(sevenSix.sets.isEmpty())

        val afterSet = sevenSix.win(A)
        val set = afterSet.sets.single()
        assertEquals(SetScore(gamesA = 7, gamesB = 6, tiebreakA = 8, tiebreakB = 6), set)
        assertEquals(A, set.winner)
        assertEquals(6, set.loserTiebreakPoints)
        // Whoever received first in the tiebreak serves first in the next set.
        assertEquals(B, afterSet.server)
        assertNull(afterSet.tiebreak)
    }

    @Test
    fun `tiebreak serve rotation`() {
        assertEquals(
            listOf(A, B, B, A, A, B, B, A),
            (0..7).map { TennisScore.tiebreakServer(A, it) },
        )
        val sixAll = start.alternateGames(12)
        assertEquals(listOf(A, B, B, A, A), (0..4).map { sixAll.alternatePoints(it).server })
    }

    @Test
    fun `best of three ends after two sets`() {
        val won = start.winGames(B, 12)
        assertEquals(B, won.winner)
        assertTrue(won.isMatchOver)
        assertEquals(listOf(SetScore(0, 6), SetScore(0, 6)), won.sets)
        assertEquals("", won.pointLabel(A))
        assertSame(won, won.pointWonBy(A))
        assertNull(won.callout())
    }

    @Test
    fun `best of five needs three sets`() {
        val twoSets = TennisScore.start(TennisRules(bestOf = 5)).winGames(A, 12)
        assertNull(twoSets.winner)
        assertEquals(A, twoSets.winGames(A, 6).winner)
    }

    @Test
    fun `final set tiebreak to seven or ten`() {
        fun oneSetAll(rules: TennisRules) = TennisScore.start(rules).winGames(A, 6).winGames(B, 6)

        assertEquals(TiebreakKind.SET, oneSetAll(TennisRules()).alternateGames(12).tiebreak)

        val rules = TennisRules(finalSet = FinalSetFormat.TIEBREAK_10)
        // Only the deciding set uses the 10-point tiebreak.
        assertEquals(TiebreakKind.SET, TennisScore.start(rules).alternateGames(12).tiebreak)
        val decider = oneSetAll(rules)
        assertTrue(decider.isDecidingSet)
        val tiebreak = decider.alternateGames(12)
        assertEquals(TiebreakKind.FINAL_SET_TEN, tiebreak.tiebreak)
        val sevenFive = tiebreak.win(A, 7).win(B, 5)
        assertNull(sevenFive.winner)
        val won = sevenFive.win(A, 3)
        assertEquals(A, won.winner)
        assertEquals(SetScore(7, 6, tiebreakA = 10, tiebreakB = 5), won.sets.last())
    }

    @Test
    fun `a match tiebreak replaces the deciding set`() {
        val rules = TennisRules(finalSet = FinalSetFormat.MATCH_TIEBREAK)
        assertNull(TennisScore.start(rules).tiebreak)
        val oneSetAll = TennisScore.start(rules).winGames(A, 6).winGames(B, 6)
        assertEquals(TiebreakKind.MATCH, oneSetAll.tiebreak)
        assertEquals(oneSetAll.server, oneSetAll.tiebreakFirstServer)
        assertEquals(0, oneSetAll.gamesA)

        val nineAll = oneSetAll.alternatePoints(18)
        // 10-9 needs a two-point lead too.
        assertNull(nineAll.win(B).winner)
        val won = nineAll.win(B, 2)
        assertEquals(B, won.winner)
        assertEquals(SetScore(9, 11, isMatchTiebreak = true), won.sets.last())

        // A one-set match played as a match tiebreak starts straight in the tiebreak.
        val single = TennisScore.start(TennisRules(bestOf = 1, finalSet = FinalSetFormat.MATCH_TIEBREAK))
        assertEquals(TiebreakKind.MATCH, single.tiebreak)
    }

    @Test
    fun `short sets`() {
        val rules = TennisRules(gamesPerSet = 4)
        assertEquals(SetScore(4, 0), TennisScore.start(rules).winGames(A, 4).sets.single())
        assertEquals(TiebreakKind.SET, TennisScore.start(rules).alternateGames(8).tiebreak)
    }

    @Test
    fun `break point, deuce and advantage callouts`() {
        // A serves.
        assertNull(start.win(A, 3).callout())
        assertFalse(start.win(A, 3).isBreakPoint(A))
        val loveForty = start.win(B, 3)
        assertTrue(loveForty.isBreakPoint(B))
        assertEquals(TennisCallout.BREAK_POINT, loveForty.callout())

        val deuce = start.win(A, 3).win(B, 3)
        assertEquals(TennisCallout.DEUCE, deuce.callout())
        assertEquals(TennisCallout.BREAK_POINT, deuce.win(B).callout())
        assertNull(deuce.win(A).callout())
    }

    @Test
    fun `set point and match point callouts`() {
        // A leads 5-0 and B serves the sixth game.
        val fiveLove = start.winGames(A, 5)
        assertEquals(B, fiveLove.server)
        val setPoint = fiveLove.win(A, 3)
        assertTrue(setPoint.isSetPoint(A))
        assertFalse(setPoint.isSetPoint(B))
        assertEquals(TennisCallout.SET_POINT, setPoint.callout())

        val tiebreakSetPoint = start.alternateGames(12).win(A, 6)
        assertFalse(tiebreakSetPoint.isBreakPoint(A))
        assertEquals(TennisCallout.SET_POINT, tiebreakSetPoint.callout())

        val matchPoint = start.winGames(A, 11).win(A, 3)
        assertTrue(matchPoint.isMatchPoint(A))
        assertFalse(matchPoint.isMatchPoint(B))
        assertEquals(TennisCallout.MATCH_POINT, matchPoint.callout())
    }
}
