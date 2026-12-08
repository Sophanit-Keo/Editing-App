package io.github.sophanitkeo.editingapp.feature.videoeditor.overlay

import android.content.res.Resources
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.BadgeOverlay
import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.model.RaceClockOverlay
import io.github.sophanitkeo.editingapp.core.model.RouteOverlay
import io.github.sophanitkeo.editingapp.core.model.RouteStyle
import io.github.sophanitkeo.editingapp.core.model.ScoreboardOverlay
import io.github.sophanitkeo.editingapp.core.model.SportIcon
import io.github.sophanitkeo.editingapp.core.model.StatsOverlay
import io.github.sophanitkeo.editingapp.core.model.StickerOverlay
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.render.OverlayStrings

/** What the editor calls each kind of overlay and each sticker. */
object OverlayNames {

    fun title(overlay: OverlayItem, resources: Resources): String = when (overlay) {
        is TextOverlay -> resources.getString(R.string.overlay_text)
        is ScoreboardOverlay -> resources.getString(R.string.overlay_scoreboard)
        is StatsOverlay -> resources.getString(R.string.overlay_stats)
        is RaceClockOverlay -> resources.getString(R.string.overlay_race_clock)
        is BadgeOverlay -> resources.getString(OverlayStrings.badgeRes(overlay.badge))
        is StickerOverlay -> resources.getString(iconRes(overlay.icon))
        is RouteOverlay -> resources.getString(routeRes(overlay.style))
    }

    fun routeRes(style: RouteStyle): Int = when (style) {
        RouteStyle.MAP -> R.string.overlay_route
        RouteStyle.ELEVATION -> R.string.overlay_elevation
    }

    fun iconRes(icon: SportIcon): Int = when (icon) {
        SportIcon.RUN -> R.string.overlay_icon_run
        SportIcon.BIKE -> R.string.overlay_icon_bike
        SportIcon.TENNIS -> R.string.overlay_icon_tennis
        SportIcon.TROPHY -> R.string.overlay_icon_trophy
        SportIcon.MEDAL -> R.string.overlay_icon_medal
        SportIcon.TIMER -> R.string.overlay_icon_timer
        SportIcon.FLAG -> R.string.overlay_icon_flag
        SportIcon.FIRE -> R.string.overlay_icon_fire
    }
}
