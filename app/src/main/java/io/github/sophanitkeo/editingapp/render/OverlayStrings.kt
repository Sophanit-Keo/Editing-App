package io.github.sophanitkeo.editingapp.render

import android.content.res.Resources
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.StatType
import io.github.sophanitkeo.editingapp.core.sports.StatFormatter
import io.github.sophanitkeo.editingapp.core.sports.TennisCallout

/** Words drawn into videos and photos, in the app's language. */
class OverlayStrings(
    private val badges: Map<Badge, String>,
    private val stats: Map<StatType, String>,
    private val callouts: Map<TennisCallout, String>,
) {
    fun badge(badge: Badge): String = badges[badge] ?: badge.name

    /** The label a stat shows unless it has its own. */
    fun stat(stat: StatType): String = stats[stat] ?: StatFormatter.defaultLabel(stat)

    fun callout(callout: TennisCallout): String = callouts[callout] ?: callout.name.replace('_', ' ')

    companion object {
        fun from(resources: Resources): OverlayStrings = OverlayStrings(
            badges = Badge.entries.associateWith { resources.getString(badgeRes(it)) },
            stats = StatType.entries.filter { it != StatType.CUSTOM }.associateWith { resources.getString(statRes(it)) },
            callouts = TennisCallout.entries.associateWith { resources.getString(calloutRes(it)) },
        )

        fun badgeRes(badge: Badge): Int = when (badge) {
            Badge.REPLAY -> R.string.overlay_badge_replay
            Badge.SLOW_MO -> R.string.overlay_badge_slow_mo
            Badge.PB -> R.string.overlay_badge_pb
            Badge.FINISH -> R.string.overlay_badge_finish
            Badge.WIN -> R.string.overlay_badge_win
        }

        fun statRes(stat: StatType): Int = when (stat) {
            StatType.DISTANCE -> R.string.overlay_stat_distance
            StatType.TIME -> R.string.overlay_stat_time
            StatType.PACE -> R.string.overlay_stat_pace
            StatType.SPEED -> R.string.overlay_stat_speed
            StatType.ELEVATION_GAIN -> R.string.overlay_stat_elevation
            StatType.HEART_RATE -> R.string.overlay_stat_heart_rate
            StatType.POWER -> R.string.overlay_stat_power
            StatType.CADENCE -> R.string.overlay_stat_cadence
            StatType.CUSTOM -> R.string.overlay_stat_custom
        }

        private fun calloutRes(callout: TennisCallout): Int = when (callout) {
            TennisCallout.MATCH_POINT -> R.string.overlay_callout_match_point
            TennisCallout.SET_POINT -> R.string.overlay_callout_set_point
            TennisCallout.BREAK_POINT -> R.string.overlay_callout_break_point
            TennisCallout.DEUCE -> R.string.overlay_callout_deuce
        }
    }
}
