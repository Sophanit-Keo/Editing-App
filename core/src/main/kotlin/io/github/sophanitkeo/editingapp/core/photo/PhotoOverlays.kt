package io.github.sophanitkeo.editingapp.core.photo

import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.BadgeOverlay
import io.github.sophanitkeo.editingapp.core.model.Competitor
import io.github.sophanitkeo.editingapp.core.model.MatchResult
import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.RouteOverlay
import io.github.sophanitkeo.editingapp.core.model.RouteStickerOverlay
import io.github.sophanitkeo.editingapp.core.model.RouteStyle
import io.github.sophanitkeo.editingapp.core.model.ScoreboardConfig
import io.github.sophanitkeo.editingapp.core.model.ScoreboardKind
import io.github.sophanitkeo.editingapp.core.model.ScoreboardOverlay
import io.github.sophanitkeo.editingapp.core.model.SetResult
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.SportIcon
import io.github.sophanitkeo.editingapp.core.model.StatField
import io.github.sophanitkeo.editingapp.core.model.StatsLayout
import io.github.sophanitkeo.editingapp.core.model.StatsOverlay
import io.github.sophanitkeo.editingapp.core.model.StickerOverlay
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.TextStyle
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.render.OverlayPlacement
import io.github.sophanitkeo.editingapp.core.sports.SportDefaults
import io.github.sophanitkeo.editingapp.core.timeline.OverlayFactory

/**
 * New overlays for a photo. A photo has no timeline, so every overlay gets the same timing, which is never used.
 */
object PhotoOverlays {
    const val START_US: Long = 0
    const val END_US: Long = 1_000_000

    /** A finished two-set match, for people to change into their own. */
    val SAMPLE_TENNIS_RESULT: MatchResult = MatchResult(sets = listOf(SetResult(6, 4), SetResult(6, 4)))

    fun text(id: String, text: String, style: TextStyle = TextStyle()): TextOverlay =
        TextOverlay(id = id, startUs = START_US, endUs = END_US, text = text, style = style)

    fun badge(id: String, badge: Badge): BadgeOverlay =
        BadgeOverlay(id = id, startUs = START_US, endUs = END_US, badge = badge)

    fun sticker(id: String, icon: SportIcon): StickerOverlay =
        StickerOverlay(id = id, startUs = START_US, endUs = END_US, icon = icon)

    /** A bar of the usual stats of [sport], near the bottom. */
    fun stats(id: String, sport: Sport, units: UnitSystem): StatsOverlay =
        StatsOverlay(id = id, startUs = START_US, endUs = END_US, fields = SportDefaults.statFields(sport), units = units)

    /** A card of [fields] filled in from a watch activity, which can be changed like any typed-in stats. */
    fun activityStats(id: String, fields: List<StatField>, units: UnitSystem, title: String? = null): StatsOverlay =
        StatsOverlay(
            id = id,
            startUs = START_US,
            endUs = END_US,
            fields = fields,
            layout = StatsLayout.CARD,
            units = units,
            title = title,
            transform = Transform(centerX = 0.26f, centerY = 0.8f),
        )

    /** The linked watch activity's route or elevation profile, marked where the photo was taken. */
    fun route(id: String, style: RouteStyle): RouteOverlay =
        RouteOverlay(id = id, startUs = START_US, endUs = END_US, transform = OverlayFactory.routeTransform(style), style = style)

    /**
     * The linked watch activity's route with [fields] under it, as running apps share them: thin lines and text, with
     * nothing behind them. The fields hold the activity's totals.
     */
    fun routeSticker(id: String, fields: List<StatField>, units: UnitSystem): RouteStickerOverlay = RouteStickerOverlay(
        id = id,
        startUs = START_US,
        endUs = END_US,
        fields = fields.take(RouteStickerOverlay.MAX_FIELDS),
        units = units,
    )

    /** A final score: sets for tennis, with a sample result to change; a points total for other sports. */
    fun scoreboard(
        id: String,
        sport: Sport,
        a: Competitor = ScoreboardConfig().a,
        b: Competitor = ScoreboardConfig().b,
    ): ScoreboardOverlay {
        val tennis = sport == Sport.TENNIS
        return ScoreboardOverlay(
            id = id,
            startUs = START_US,
            endUs = END_US,
            config = ScoreboardConfig(kind = if (tennis) ScoreboardKind.TENNIS else ScoreboardKind.POINTS, a = a, b = b),
            result = if (tennis) SAMPLE_TENNIS_RESULT else MatchResult(),
        )
    }

    /** The icon of [sport]: a trophy for sports without their own. */
    fun iconOf(sport: Sport): SportIcon = when (sport) {
        Sport.RUNNING -> SportIcon.RUN
        Sport.CYCLING -> SportIcon.BIKE
        Sport.TENNIS -> SportIcon.TENNIS
        Sport.OTHER -> SportIcon.TROPHY
    }

    // ---- Edits ----------------------------------------------------------------------------------

    fun add(project: PhotoProject, overlay: OverlayItem): PhotoProject = project.copy(overlays = project.overlays + overlay)

    /** Replaces the overlay with the same ID; nothing happens if there's none. */
    fun update(project: PhotoProject, overlay: OverlayItem): PhotoProject {
        if (project.overlays.none { it.id == overlay.id }) return project
        return project.copy(overlays = project.overlays.map { if (it.id == overlay.id) overlay else it })
    }

    fun move(project: PhotoProject, overlayId: String, transform: Transform): PhotoProject {
        val overlay = project.overlays.find { it.id == overlayId } ?: return project
        return update(project, overlay.withTransform(OverlayPlacement.clamp(transform)))
    }

    fun remove(project: PhotoProject, overlayId: String): PhotoProject =
        PhotoLayers.pruned(project.copy(overlays = project.overlays.filterNot { it.id == overlayId }))

    /** Draws the overlay on top of the others. */
    fun bringToFront(project: PhotoProject, overlayId: String): PhotoProject {
        val overlay = project.overlays.find { it.id == overlayId } ?: return project
        return project.copy(overlays = project.overlays.filterNot { it.id == overlayId } + overlay)
    }

    /** Adds [overlays] on top, taking away the ones with IDs in [replacing]: the template tried just before. */
    fun applyTemplate(project: PhotoProject, overlays: List<OverlayItem>, replacing: Set<String> = emptySet()): PhotoProject =
        PhotoLayers.pruned(project.copy(overlays = project.overlays.filterNot { it.id in replacing } + overlays))
}
