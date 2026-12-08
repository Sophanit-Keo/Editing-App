package io.github.sophanitkeo.editingapp.render

import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RectF
import android.text.TextPaint
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import io.github.sophanitkeo.editingapp.core.model.FontId
import io.github.sophanitkeo.editingapp.core.model.Player
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.ScoreboardConfig
import io.github.sophanitkeo.editingapp.core.model.ScoreboardKind
import io.github.sophanitkeo.editingapp.core.model.ScoreboardOverlay
import io.github.sophanitkeo.editingapp.core.render.ScoreState
import io.github.sophanitkeo.editingapp.core.sports.TennisScore
import kotlin.math.max

/** TV-style scoreboards: one row per side, with the side's color, name and score. */
internal object ScoreboardLayout {
    fun of(board: ScoreboardOverlay, score: ScoreState?, strings: OverlayStrings, kit: LayoutKit): ItemLayout {
        val config = board.config
        return when (config.kind) {
            ScoreboardKind.TENNIS -> TennisBoardLayout(
                config,
                score as? ScoreState.Tennis ?: ScoreState.Tennis(TennisScore.start(config.tennis, config.firstServer)),
                strings,
                kit,
            )
            ScoreboardKind.POINTS -> PointsBoardLayout(config, score as? ScoreState.Points ?: ScoreState.Points(0, 0), kit)
        }
    }

    val DIM: Rgba = Rgba.WHITE.withAlpha(0x8C)
    val BOARD: Rgba = Rgba.NIGHT.withAlpha(0xE6)
    val HIGHLIGHT: Rgba = Rgba.VOLT

    fun names(config: ScoreboardConfig, kit: LayoutKit): List<String> =
        listOf(config.a.name, config.b.name).map { it.trim().uppercase(kit.locale).ifEmpty { "–" } }

    fun roundRect(rect: RectF, corner: Float): Path = Path().apply { addRoundRect(rect, corner, corner, Path.Direction.CW) }

    fun Canvas.drawCentered(text: String, centerX: Float, centerY: Float, paint: TextPaint) {
        drawText(text, centerX - paint.measureText(text) / 2f, centerY + paint.capCenterOffset(), paint)
    }
}

/**
 * Tennis: names, finished sets, games in the set being played and points, with a dot by the server. Room for every
 * set of the match is kept from the start, and the board grows into it from the left, so it never moves. A callout
 * such as BREAK POINT shows under it when it applies.
 *
 * A result typed in for a photo never changes, so its box is just the board: names and sets.
 */
private class TennisBoardLayout(
    private val config: ScoreboardConfig,
    state: ScoreState.Tennis,
    strings: OverlayStrings,
    kit: LayoutKit,
) : ItemLayout {
    private val score = state.score
    private val unit = kit.unit
    private val names = ScoreboardLayout.names(config, kit)
    private val namePaint = kit.textPaint(FontId.BARLOW_CONDENSED, 3.7f * unit, Rgba.WHITE, letterSpacing = 0.02f)
    private val numberPaint = kit.textPaint(FontId.BARLOW_CONDENSED, 3.9f * unit, Rgba.WHITE, tabular = true)
    private val tiebreakPaint = kit.textPaint(FontId.BARLOW_CONDENSED, 2.3f * unit, ScoreboardLayout.DIM, tabular = true)
    private val pointsPaint = kit.textPaint(FontId.BARLOW_CONDENSED, 3.9f * unit, Rgba.NIGHT, tabular = true)
    private val calloutPaint = kit.textPaint(FontId.BARLOW_CONDENSED, 2.8f * unit, Rgba.NIGHT, letterSpacing = 0.08f)

    private val rowHeight = 6f * unit
    private val stripe = 0.9f * unit
    private val padding = 1.8f * unit
    private val serverColumn = 2.8f * unit
    private val setColumn = 4.4f * unit
    private val gamesColumn = 4.8f * unit
    private val pointsColumn = max(6.6f * unit, max(pointsPaint.measureText("AD"), pointsPaint.measureText("88")) + 2.4f * unit)
    private val nameWidth = max(12f * unit, names.maxOf(namePaint::measureText))
    private val boardHeight = 2 * rowHeight
    private val calloutGap = 0.8f * unit
    private val calloutHeight = 4.6f * unit
    private val namesEnd = stripe + padding + nameWidth + padding

    private val over = state.isFinished
    private val shownWidth = namesEnd + serverColumn + score.sets.size * setColumn +
        if (over) padding else gamesColumn + pointsColumn
    private val callout = if (over) null else score.callout()?.let(strings::callout)?.uppercase(kit.locale)

    override val boxWidth: Float = if (state.result) {
        shownWidth
    } else {
        namesEnd + serverColumn + (config.tennis.bestOf - 1) * setColumn + gamesColumn + pointsColumn
    }
    override val boxHeight: Float = if (state.result) boardHeight else boardHeight + calloutGap + calloutHeight

    private val background = kit.fillPaint(ScoreboardLayout.BOARD)
    private val highlight = kit.fillPaint(ScoreboardLayout.HIGHLIGHT)
    private val stripes = listOf(kit.fillPaint(config.a.color), kit.fillPaint(config.b.color))
    private val divider = kit.fillPaint(Rgba.WHITE.withAlpha(0x1F))

    override fun draw(canvas: Canvas) = canvas.withTranslation(-boxWidth / 2f, -boxHeight / 2f) {
        val board = RectF(0f, 0f, shownWidth, boardHeight)
        val corner = 1.2f * unit
        drawRoundRect(board, corner, corner, background)
        withClip(ScoreboardLayout.roundRect(board, corner)) {
            if (!over) drawRect(shownWidth - pointsColumn, 0f, shownWidth, boardHeight, highlight)
            Player.entries.forEachIndexed { row, player -> drawRow(this, row, player) }
            drawRect(0f, rowHeight - 0.08f * unit, shownWidth, rowHeight + 0.08f * unit, divider)
        }
        callout?.let { text ->
            val top = boardHeight + calloutGap
            val tab = RectF(0f, top, calloutPaint.measureText(text) + 3.2f * unit, top + calloutHeight)
            drawRoundRect(tab, 0.8f * unit, 0.8f * unit, highlight)
            drawText(text, tab.left + 1.6f * unit, tab.centerY() + calloutPaint.capCenterOffset(), calloutPaint)
        }
    }

    private fun drawRow(canvas: Canvas, row: Int, player: Player) = with(ScoreboardLayout) {
        val top = row * rowHeight
        val centerY = top + rowHeight / 2f
        canvas.drawRect(0f, top, stripe, top + rowHeight, stripes[row])
        val lost = over && score.winner != null && score.winner != player
        namePaint.color = (if (lost) DIM else Rgba.WHITE).argb
        canvas.drawText(names[row], stripe + padding, centerY + namePaint.capCenterOffset(), namePaint)
        var x = namesEnd
        if (!over && score.server == player) canvas.drawCircle(x + serverColumn / 2f, centerY, 0.8f * unit, highlight)
        x += serverColumn
        score.sets.forEach { set ->
            val won = set.winner == player
            numberPaint.color = (if (won) Rgba.WHITE else DIM).argb
            val games = set.games(player).toString()
            canvas.drawCentered(games, x + setColumn / 2f, centerY, numberPaint)
            val tiebreak = set.loserTiebreakPoints
            if (!won && tiebreak != null) {
                val gamesRight = x + setColumn / 2f + numberPaint.measureText(games) / 2f
                canvas.drawText(tiebreak.toString(), gamesRight + 0.2f * unit, centerY - 0.6f * unit, tiebreakPaint)
            }
            x += setColumn
        }
        if (!over) {
            numberPaint.color = Rgba.WHITE.argb
            canvas.drawCentered(score.games(player).toString(), x + gamesColumn / 2f, centerY, numberPaint)
            x += gamesColumn
            canvas.drawCentered(score.pointLabel(player), x + pointsColumn / 2f, centerY, pointsPaint)
        }
    }
}

/** Any other sport: a running total per side, under an optional label such as FINAL or HEAT 2. */
private class PointsBoardLayout(config: ScoreboardConfig, private val score: ScoreState.Points, kit: LayoutKit) : ItemLayout {
    private val unit = kit.unit
    private val names = ScoreboardLayout.names(config, kit)
    private val label = config.periodLabel.trim().uppercase(kit.locale).takeIf { it.isNotEmpty() }
    private val namePaint = kit.textPaint(FontId.BARLOW_CONDENSED, 3.7f * unit, Rgba.WHITE, letterSpacing = 0.02f)
    private val scorePaint = kit.textPaint(FontId.BARLOW_CONDENSED, 4.2f * unit, Rgba.NIGHT, tabular = true)
    private val labelPaint = kit.textPaint(FontId.BARLOW_CONDENSED, 2.8f * unit, ScoreboardLayout.HIGHLIGHT, letterSpacing = 0.1f)

    private val rowHeight = 6f * unit
    private val headerHeight = if (label != null) 4.4f * unit else 0f
    private val stripe = 0.9f * unit
    private val padding = 1.8f * unit
    private val scoreColumn = max(7f * unit, scorePaint.measureText("888") + 2.4f * unit)
    private val nameWidth = max(12f * unit, max(names.maxOf(namePaint::measureText), label?.let(labelPaint::measureText) ?: 0f))

    override val boxWidth: Float = stripe + 2 * padding + nameWidth + scoreColumn
    override val boxHeight: Float = headerHeight + 2 * rowHeight

    private val background = kit.fillPaint(ScoreboardLayout.BOARD)
    private val header = kit.fillPaint(Rgba.BLACK.withAlpha(0xE6))
    private val highlight = kit.fillPaint(ScoreboardLayout.HIGHLIGHT)
    private val stripes = listOf(kit.fillPaint(config.a.color), kit.fillPaint(config.b.color))
    private val divider = kit.fillPaint(Rgba.WHITE.withAlpha(0x1F))

    override fun draw(canvas: Canvas) = canvas.withTranslation(-boxWidth / 2f, -boxHeight / 2f) {
        val all = RectF(0f, 0f, boxWidth, boxHeight)
        val corner = 1.2f * unit
        drawRoundRect(all, corner, corner, background)
        withClip(ScoreboardLayout.roundRect(all, corner)) {
            if (label != null) {
                drawRect(0f, 0f, boxWidth, headerHeight, header)
                drawText(label, stripe + padding, headerHeight / 2f + labelPaint.capCenterOffset(), labelPaint)
            }
            drawRect(boxWidth - scoreColumn, headerHeight, boxWidth, boxHeight, highlight)
            Player.entries.forEachIndexed { row, player ->
                val top = headerHeight + row * rowHeight
                val centerY = top + rowHeight / 2f
                drawRect(0f, top, stripe, top + rowHeight, stripes[row])
                drawText(names[row], stripe + padding, centerY + namePaint.capCenterOffset(), namePaint)
                with(ScoreboardLayout) { drawCentered(score.of(player).toString(), boxWidth - scoreColumn / 2f, centerY, scorePaint) }
            }
            val middle = headerHeight + rowHeight
            drawRect(0f, middle - 0.08f * unit, boxWidth - scoreColumn, middle + 0.08f * unit, divider)
        }
    }
}
