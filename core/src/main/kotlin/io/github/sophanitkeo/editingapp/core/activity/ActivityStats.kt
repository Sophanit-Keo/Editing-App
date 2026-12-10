package io.github.sophanitkeo.editingapp.core.activity

import io.github.sophanitkeo.editingapp.core.model.ActivitySummary
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.StatField
import io.github.sophanitkeo.editingapp.core.model.StatType
import io.github.sophanitkeo.editingapp.core.sports.StatMath

/** Stats fields filled from a watch activity. */
object ActivityStats {

    /**
     * [fields] with the activity's values at [epochMs]: the distance so far, the pace then, and so on. Values the
     * activity doesn't have then are null, and show as placeholders. Custom fields keep their text.
     */
    fun liveFields(fields: List<StatField>, track: ActivityTrack?, epochMs: Long?): List<StatField> = fields.map { field ->
        if (field.stat == StatType.CUSTOM) return@map field
        val value = if (track == null || epochMs == null) null else track.valueAt(field.stat, epochMs)
        field.copy(value = value)
    }

    /** [fields] with the activity's totals where it has them, such as its distance and average pace. */
    fun withTotals(fields: List<StatField>, summary: ActivitySummary): List<StatField> = fields.map { field ->
        total(field.stat, summary)?.let { field.copy(value = it) } ?: field
    }

    /** The activity's total or average for [stat], in [StatField]'s base units, or null when it has none. */
    fun total(stat: StatType, summary: ActivitySummary): Double? = when (stat) {
        StatType.DISTANCE -> summary.distanceM
        StatType.TIME -> summary.timerTimeS ?: summary.elapsedTimeS
        StatType.PACE -> averageSpeed(summary)?.let { if (it > 0) 1000.0 / it else null }
        StatType.SPEED -> averageSpeed(summary)
        StatType.ELEVATION_GAIN -> summary.elevationGainM
        StatType.HEART_RATE -> summary.avgHeartRate
        StatType.POWER -> summary.avgPowerW
        StatType.CADENCE -> summary.avgCadence
        StatType.CUSTOM -> null
    }

    /**
     * Fields for a new stats overlay showing an activity: the usual ones for [sport], with heart rate and power when
     * the activity has them, at most four.
     */
    fun defaultFields(sport: Sport, track: ActivityTrack): List<StatField> {
        val stats = buildList {
            when (sport) {
                Sport.RUNNING -> {
                    if (track.has(StatType.DISTANCE)) add(StatType.DISTANCE)
                    add(StatType.TIME)
                    if (track.has(StatType.PACE)) add(StatType.PACE)
                }
                Sport.CYCLING -> {
                    if (track.has(StatType.DISTANCE)) add(StatType.DISTANCE)
                    if (track.has(StatType.SPEED)) add(StatType.SPEED)
                    if (track.has(StatType.POWER)) add(StatType.POWER) else if (track.has(StatType.ELEVATION_GAIN)) add(StatType.ELEVATION_GAIN)
                }
                Sport.TENNIS, Sport.OTHER -> {
                    add(StatType.TIME)
                    if (track.has(StatType.DISTANCE)) add(StatType.DISTANCE)
                }
            }
            if (track.has(StatType.HEART_RATE)) add(StatType.HEART_RATE)
        }
        return stats.take(MAX_FIELDS).map { StatField(it) }
    }

    /**
     * A route sticker's stats, as running apps share an activity: distance, pace and time for a run; distance, climb
     * and time for a ride or anything else. The ones the activity has, filled in with its totals.
     */
    fun stickerFields(sport: Sport, summary: ActivitySummary): List<StatField> {
        val stats = buildList {
            add(StatType.DISTANCE)
            when (sport) {
                Sport.RUNNING -> add(StatType.PACE)
                Sport.CYCLING -> add(if (total(StatType.ELEVATION_GAIN, summary) != null) StatType.ELEVATION_GAIN else StatType.SPEED)
                Sport.TENNIS, Sport.OTHER -> add(StatType.ELEVATION_GAIN)
            }
            add(StatType.TIME)
        }
        return stats.mapNotNull { stat -> total(stat, summary)?.let { StatField(stat, it) } }
    }

    /**
     * [fields] as a replay shows them at [epochMs]: the totals in them, such as the distance and the time, counted up
     * from zero as far as the activity had got by then, and averages such as the pace as they are. At the finish they
     * read as [fields] do.
     */
    fun countedUp(fields: List<StatField>, track: ActivityTrack, epochMs: Long): List<StatField> {
        val timer = share(track.timerSecondsAt(epochMs), track.timerSecondsAt(track.endEpochMs))
        val distance = share(track.distanceAt(epochMs), track.distanceAt(track.endEpochMs)) ?: timer
        val climb = share(track.elevationGainAt(epochMs), track.elevationGainAt(track.endEpochMs)) ?: distance
        return fields.map { field ->
            val share = when (field.stat) {
                StatType.DISTANCE -> distance
                StatType.TIME -> timer
                StatType.ELEVATION_GAIN -> climb
                else -> return@map field
            } ?: return@map field
            field.copy(value = field.value?.let { it * share })
        }
    }

    /** How much of [whole] [part] is, 0..1; null when that can't be told. */
    private fun share(part: Double?, whole: Double?): Double? =
        if (part == null || whole == null || whole <= 0.0) null else (part / whole).coerceIn(0.0, 1.0)

    private const val MAX_FIELDS = 4

    private fun averageSpeed(summary: ActivitySummary): Double? = summary.avgSpeedMps
        ?: StatMath.speedMetersPerSecond(summary.distanceM ?: 0.0, summary.timerTimeS ?: summary.elapsedTimeS ?: 0.0)
}
