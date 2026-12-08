package io.github.sophanitkeo.editingapp.core.photo

import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.BadgeOverlay
import io.github.sophanitkeo.editingapp.core.model.Competitor
import io.github.sophanitkeo.editingapp.core.model.FontId
import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.StatField
import io.github.sophanitkeo.editingapp.core.model.StatType
import io.github.sophanitkeo.editingapp.core.model.StatsLayout
import io.github.sophanitkeo.editingapp.core.model.StatsOverlay
import io.github.sophanitkeo.editingapp.core.model.StickerOverlay
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.TextStyle
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.sports.SportDefaults
import kotlin.math.min

/** Ready-made sets of overlays for a photo. */
enum class PhotoTemplate {
    /** A PB badge over the race and the finish time in big type, over distance and pace. */
    RACE_RESULT,

    /** A bar of the sport's key stats under a title, and the sport's icon. */
    ACTIVITY_STATS,

    /** The event, the players with their set scores, and a WIN badge. */
    MATCH_RESULT,

    /** The athlete's name in big type, the sport's icon and a tagline. */
    ATHLETE_SPOTLIGHT,
}

/**
 * The words templates start with, in the app's language and suited to the photo's sport, for people to change into
 * their own: "CITY 10K", "MORNING RUN", "YOUR NAME" and so on.
 */
data class TemplateWords(
    val eventName: String,
    val activityTitle: String,
    val athleteName: String,
    val tagline: String,
    val playerA: String,
    val playerB: String,
)

/**
 * The templates, as plain overlays. Each is laid out in the units the renderer draws in (1% of the photo's short
 * edge), so it fits photos of any shape: a tall 9:16 crop and a wide 16:9 one alike.
 */
object PhotoTemplates {

    /** Every template, the ones made for [sport] first. */
    fun forSport(sport: Sport): List<PhotoTemplate> = when (sport) {
        Sport.TENNIS -> listOf(
            PhotoTemplate.MATCH_RESULT,
            PhotoTemplate.ATHLETE_SPOTLIGHT,
            PhotoTemplate.ACTIVITY_STATS,
            PhotoTemplate.RACE_RESULT,
        )
        else -> listOf(
            PhotoTemplate.RACE_RESULT,
            PhotoTemplate.ACTIVITY_STATS,
            PhotoTemplate.ATHLETE_SPOTLIGHT,
            PhotoTemplate.MATCH_RESULT,
        )
    }

    /**
     * [template]'s overlays for a photo of [aspect] (its width over its height, as cropped), bottom to top, with IDs
     * from [newId].
     */
    fun overlays(
        template: PhotoTemplate,
        sport: Sport,
        aspect: Float,
        units: UnitSystem,
        words: TemplateWords,
        newId: () -> String,
    ): List<OverlayItem> {
        val frame = Frame(aspect)
        return when (template) {
            PhotoTemplate.RACE_RESULT -> raceResult(frame, sport, units, words, newId)
            PhotoTemplate.ACTIVITY_STATS -> activityStats(frame, sport, units, words, newId)
            PhotoTemplate.MATCH_RESULT -> matchResult(frame, sport, words, newId)
            PhotoTemplate.ATHLETE_SPOTLIGHT -> athleteSpotlight(frame, sport, words, newId)
        }
    }

    private fun raceResult(frame: Frame, sport: Sport, units: UnitSystem, words: TemplateWords, newId: () -> String): List<OverlayItem> {
        val rate = if (sport == Sport.CYCLING) StatType.SPEED else StatType.PACE
        val bar = stats(newId(), listOf(StatField(StatType.DISTANCE), StatField(rate)), StatsLayout.BAR, units, title = null)
            .copy(transform = Transform(0.5f, frame.fromBottom(MARGIN + BAR_HEIGHT / 2f)))
        val time = stats(newId(), listOf(StatField(StatType.TIME)), StatsLayout.BIG_NUMBER, units, title = words.eventName)
            .copy(transform = Transform(0.5f, frame.fromBottom(MARGIN + BAR_HEIGHT + GAP + BIG_NUMBER_HEIGHT / 2f)))
        // The PB tops the stack, over the race's name.
        val timeTop = MARGIN + BAR_HEIGHT + GAP + BIG_NUMBER_HEIGHT
        val pb = badge(newId(), Badge.PB, Transform(0.5f, frame.fromBottom(timeTop + GAP + BADGE_HEIGHT / 2f)))
        return listOf(bar, time, pb)
    }

    private fun activityStats(frame: Frame, sport: Sport, units: UnitSystem, words: TemplateWords, newId: () -> String): List<OverlayItem> {
        val bar = stats(newId(), SportDefaults.statFields(sport), StatsLayout.BAR, units, title = words.activityTitle)
            .copy(transform = Transform(0.5f, frame.fromBottom(MARGIN + TITLED_BAR_HEIGHT / 2f)))
        val icon = StickerOverlay(
            id = newId(),
            startUs = PhotoOverlays.START_US,
            endUs = PhotoOverlays.END_US,
            transform = frame.topLeft(STICKER_SIZE * ICON_SCALE, STICKER_SIZE * ICON_SCALE).copy(scale = ICON_SCALE),
            icon = PhotoOverlays.iconOf(sport),
            color = Rgba.VOLT,
        )
        return listOf(bar, icon)
    }

    private fun matchResult(frame: Frame, sport: Sport, words: TemplateWords, newId: () -> String): List<OverlayItem> {
        val board = PhotoOverlays.scoreboard(
            newId(),
            sport,
            a = Competitor(words.playerA, Rgba.VOLT),
            b = Competitor(words.playerB, Rgba.SIGNAL_ORANGE),
        ).copy(transform = Transform(0.5f, frame.fromBottom(MARGIN + BOARD_HEIGHT * BOARD_SCALE / 2f), scale = BOARD_SCALE))
        val boardTop = MARGIN + BOARD_HEIGHT * BOARD_SCALE
        val win = badge(newId(), Badge.WIN, Transform(0.5f, frame.fromBottom(boardTop + GAP + BADGE_HEIGHT / 2f)))
        val title = PhotoOverlays.text(
            newId(),
            words.eventName,
            TextStyle(font = FontId.BEBAS_NEUE, sizeFraction = frame.textSize(TITLE_SIZE), allCaps = true, letterSpacing = 0.04f),
        ).copy(transform = Transform(0.5f, frame.fromTop(MARGIN + TITLE_SIZE * LINE_HEIGHT / 2f)))
        return listOf(board, win, title)
    }

    private fun athleteSpotlight(frame: Frame, sport: Sport, words: TemplateWords, newId: () -> String): List<OverlayItem> {
        val taglineCenter = MARGIN + TAGLINE_SIZE * LINE_HEIGHT / 2f
        val nameCenter = MARGIN + TAGLINE_SIZE * LINE_HEIGHT + NAME_SIZE * LINE_HEIGHT / 2f
        val iconCenter = MARGIN + TAGLINE_SIZE * LINE_HEIGHT + NAME_SIZE * LINE_HEIGHT + GAP + STICKER_SIZE * ICON_SCALE / 2f
        val tagline = PhotoOverlays.text(
            newId(),
            words.tagline,
            TextStyle(
                font = FontId.BARLOW_CONDENSED,
                sizeFraction = frame.textSize(TAGLINE_SIZE),
                color = Rgba.VOLT,
                allCaps = true,
                letterSpacing = 0.16f,
            ),
        ).copy(transform = Transform(0.5f, frame.fromBottom(taglineCenter)))
        val name = PhotoOverlays.text(
            newId(),
            words.athleteName,
            TextStyle(font = FontId.ANTON, sizeFraction = frame.textSize(NAME_SIZE), allCaps = true, letterSpacing = 0.02f),
        ).copy(transform = Transform(0.5f, frame.fromBottom(nameCenter)))
        val icon = StickerOverlay(
            id = newId(),
            startUs = PhotoOverlays.START_US,
            endUs = PhotoOverlays.END_US,
            transform = Transform(0.5f, frame.fromBottom(iconCenter), scale = ICON_SCALE),
            icon = PhotoOverlays.iconOf(sport),
            color = Rgba.VOLT,
        )
        return listOf(tagline, name, icon)
    }

    private fun stats(id: String, fields: List<StatField>, layout: StatsLayout, units: UnitSystem, title: String?) = StatsOverlay(
        id = id,
        startUs = PhotoOverlays.START_US,
        endUs = PhotoOverlays.END_US,
        fields = fields,
        layout = layout,
        units = units,
        title = title,
    )

    private fun badge(id: String, badge: Badge, transform: Transform) =
        BadgeOverlay(id = id, startUs = PhotoOverlays.START_US, endUs = PhotoOverlays.END_US, transform = transform, badge = badge)

    // Sizes in units, as the renderer draws these overlays.
    private const val MARGIN = 5f
    private const val GAP = 2.5f
    private const val BAR_HEIGHT = 13.6f
    private const val TITLED_BAR_HEIGHT = 18.2f
    private const val BIG_NUMBER_HEIGHT = 26.4f
    private const val BADGE_HEIGHT = 7f
    private const val STICKER_SIZE = 14f
    private const val ICON_SCALE = 0.8f

    /** A finished tennis board: two rows, nothing in play under them. */
    private const val BOARD_HEIGHT = 12f
    private const val BOARD_SCALE = 1.5f
    private const val TITLE_SIZE = 10f
    private const val NAME_SIZE = 12f
    private const val TAGLINE_SIZE = 4.6f

    /** A line of text is about this many times its size. */
    private const val LINE_HEIGHT = 1.25f

    /** Places things [MARGIN] from the edges of a photo of [aspect], in units of 1% of its short edge. */
    private class Frame(aspect: Float) {
        private val safeAspect = if (aspect > 0f) aspect else 1f

        /** One unit as a fraction of the photo's width, and of its height. */
        private val unitX = min(1f, 1f / safeAspect) / 100f
        private val unitY = min(safeAspect, 1f) / 100f

        fun fromTop(units: Float): Float = units * unitY

        fun fromBottom(units: Float): Float = 1f - units * unitY

        fun topLeft(width: Float, height: Float): Transform =
            Transform(centerX = (MARGIN + width / 2f) * unitX, centerY = fromTop(MARGIN + height / 2f))

        /** A text size (a fraction of the photo's height, as text sizes are) for text [units] tall. */
        fun textSize(units: Float): Float = units * unitY
    }
}
