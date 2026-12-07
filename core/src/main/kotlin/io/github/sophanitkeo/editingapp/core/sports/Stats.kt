package io.github.sophanitkeo.editingapp.core.sports

import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.StatField
import io.github.sophanitkeo.editingapp.core.model.StatType
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import java.util.Locale
import kotlin.math.roundToLong

/** A display-ready stat, split so the value and its unit can be styled differently. */
data class FormattedStat(val value: String, val unit: String) {
    override fun toString(): String = if (unit.isEmpty()) value else "$value $unit"
}

object Units {
    const val METERS_PER_KM: Double = 1000.0
    const val METERS_PER_MILE: Double = 1609.344
    const val FEET_PER_METER: Double = 3.280839895
    const val KMH_PER_MPS: Double = 3.6
    const val MPH_PER_MPS: Double = 2.2369362920544
}

/**
 * Turns stats stored in base units (see [StatField]) into text in metric or imperial units.
 *
 * Numbers use [locale] for the decimal separator. The default, [Locale.ROOT], always uses a period.
 */
class StatFormatter(
    val units: UnitSystem = UnitSystem.METRIC,
    val sport: Sport = Sport.RUNNING,
    val locale: Locale = Locale.ROOT,
) {
    fun format(field: StatField): FormattedStat {
        if (field.stat == StatType.CUSTOM) return FormattedStat(field.text.orEmpty(), "")
        val value = field.value ?: return FormattedStat(PLACEHOLDER, unitOf(field.stat))
        return when (field.stat) {
            StatType.DISTANCE -> distance(value)
            StatType.TIME -> duration(value)
            StatType.PACE -> pace(value)
            StatType.SPEED -> speed(value)
            StatType.ELEVATION_GAIN -> elevation(value)
            StatType.HEART_RATE -> FormattedStat(whole(value), "bpm")
            StatType.POWER -> FormattedStat(whole(value), "W")
            StatType.CADENCE -> FormattedStat(whole(value), SportDefaults.cadenceUnit(sport))
            StatType.CUSTOM -> error("handled above")
        }
    }

    fun label(field: StatField): String = field.label ?: defaultLabel(field.stat)

    /** Meters as km (or meters below 1 km), or as miles. */
    fun distance(meters: Double): FormattedStat = when (units) {
        UnitSystem.METRIC ->
            if (meters < Units.METERS_PER_KM) {
                FormattedStat(whole(meters), "m")
            } else {
                val km = meters / Units.METERS_PER_KM
                FormattedStat(decimals(km, if (km < 100) 2 else 1), "km")
            }
        UnitSystem.IMPERIAL -> {
            val miles = meters / Units.METERS_PER_MILE
            FormattedStat(decimals(miles, if (miles < 100) 2 else 1), "mi")
        }
    }

    fun duration(seconds: Double): FormattedStat = FormattedStat(DurationFormat.formatSeconds(seconds), "")

    /** Seconds per km, shown as min:sec per km or per mile. */
    fun pace(secondsPerKm: Double): FormattedStat {
        val perUnit = when (units) {
            UnitSystem.METRIC -> secondsPerKm
            UnitSystem.IMPERIAL -> secondsPerKm * Units.METERS_PER_MILE / Units.METERS_PER_KM
        }
        val total = perUnit.coerceAtLeast(0.0).roundToLong()
        val unit = if (units == UnitSystem.METRIC) "/km" else "/mi"
        return FormattedStat("${total / 60}:${(total % 60).toString().padStart(2, '0')}", unit)
    }

    /** Meters per second, shown as km/h or mph. */
    fun speed(metersPerSecond: Double): FormattedStat = when (units) {
        UnitSystem.METRIC -> FormattedStat(decimals(metersPerSecond * Units.KMH_PER_MPS, 1), "km/h")
        UnitSystem.IMPERIAL -> FormattedStat(decimals(metersPerSecond * Units.MPH_PER_MPS, 1), "mph")
    }

    fun elevation(meters: Double): FormattedStat = when (units) {
        UnitSystem.METRIC -> FormattedStat(whole(meters), "m")
        UnitSystem.IMPERIAL -> FormattedStat(whole(meters * Units.FEET_PER_METER), "ft")
    }

    fun unitOf(stat: StatType): String = when (stat) {
        StatType.DISTANCE -> if (units == UnitSystem.METRIC) "km" else "mi"
        StatType.TIME, StatType.CUSTOM -> ""
        StatType.PACE -> if (units == UnitSystem.METRIC) "/km" else "/mi"
        StatType.SPEED -> if (units == UnitSystem.METRIC) "km/h" else "mph"
        StatType.ELEVATION_GAIN -> if (units == UnitSystem.METRIC) "m" else "ft"
        StatType.HEART_RATE -> "bpm"
        StatType.POWER -> "W"
        StatType.CADENCE -> SportDefaults.cadenceUnit(sport)
    }

    private fun decimals(value: Double, digits: Int): String = String.format(locale, "%.${digits}f", value)

    private fun whole(value: Double): String = value.roundToLong().toString()

    companion object {
        const val PLACEHOLDER: String = "--"

        /** English fallback labels; the app can show translated labels instead. */
        fun defaultLabel(stat: StatType): String = when (stat) {
            StatType.DISTANCE -> "DISTANCE"
            StatType.TIME -> "TIME"
            StatType.PACE -> "PACE"
            StatType.SPEED -> "SPEED"
            StatType.ELEVATION_GAIN -> "ELEV GAIN"
            StatType.HEART_RATE -> "HEART RATE"
            StatType.POWER -> "POWER"
            StatType.CADENCE -> "CADENCE"
            StatType.CUSTOM -> ""
        }
    }
}

/** Parses what people type into stat fields. Returns null for anything that isn't a valid value. */
object StatParser {

    /** "1:23:45", "23:45", "45" or "4:05.5" into seconds. Minutes and seconds after the first part must be below 60. */
    fun parseDuration(text: String): Double? {
        val parts = text.trim().split(':')
        if (parts.isEmpty() || parts.size > 3 || parts.any { it.isBlank() }) return null
        var total = 0.0
        parts.forEachIndexed { index, raw ->
            val part = raw.trim()
            val value = if (index == parts.lastIndex) {
                parseNumber(part)
            } else {
                part.toIntOrNull()?.toDouble()
            } ?: return null
            if (value < 0 || (index > 0 && value >= 60)) return null
            total = total * 60 + value
        }
        return total
    }

    /** "4:05" per km (metric) or per mile (imperial) into seconds per km. */
    fun parsePace(text: String, units: UnitSystem): Double? {
        val perUnit = parseDuration(text) ?: return null
        return when (units) {
            UnitSystem.METRIC -> perUnit
            UnitSystem.IMPERIAL -> perUnit * Units.METERS_PER_KM / Units.METERS_PER_MILE
        }
    }

    /** A plain number. Accepts a comma as the decimal separator ("5,2") and ignores spaces. */
    fun parseNumber(text: String): Double? =
        text.trim().replace(" ", "").replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }

    /** Kilometers (metric) or miles (imperial) into meters. */
    fun parseDistanceMeters(text: String, units: UnitSystem): Double? {
        val value = parseNumber(text)?.takeIf { it >= 0 } ?: return null
        return when (units) {
            UnitSystem.METRIC -> value * Units.METERS_PER_KM
            UnitSystem.IMPERIAL -> value * Units.METERS_PER_MILE
        }
    }

    /** km/h (metric) or mph (imperial) into meters per second. */
    fun parseSpeedMetersPerSecond(text: String, units: UnitSystem): Double? {
        val value = parseNumber(text)?.takeIf { it >= 0 } ?: return null
        return when (units) {
            UnitSystem.METRIC -> value / Units.KMH_PER_MPS
            UnitSystem.IMPERIAL -> value / Units.MPH_PER_MPS
        }
    }

    /** Meters (metric) or feet (imperial) into meters. */
    fun parseElevationMeters(text: String, units: UnitSystem): Double? {
        val value = parseNumber(text) ?: return null
        return when (units) {
            UnitSystem.METRIC -> value
            UnitSystem.IMPERIAL -> value / Units.FEET_PER_METER
        }
    }
}

/** Stats as people type them into a text field, and back. Text uses a period for decimals. */
object StatInput {

    /** [field]'s value as it would be typed: "10" for 10 km, "45:12" for a time, "4:31" for a pace; empty if unset. */
    fun text(field: StatField, units: UnitSystem): String {
        if (field.stat == StatType.CUSTOM) return field.text.orEmpty()
        val value = field.value ?: return ""
        val formatter = StatFormatter(units)
        return when (field.stat) {
            StatType.DISTANCE ->
                plain(value / if (units == UnitSystem.METRIC) Units.METERS_PER_KM else Units.METERS_PER_MILE)
            StatType.TIME -> DurationFormat.formatSeconds(value)
            StatType.PACE -> formatter.pace(value).value
            StatType.SPEED -> plain(value * if (units == UnitSystem.METRIC) Units.KMH_PER_MPS else Units.MPH_PER_MPS)
            StatType.ELEVATION_GAIN -> plain(if (units == UnitSystem.METRIC) value else value * Units.FEET_PER_METER, 0)
            StatType.HEART_RATE, StatType.POWER, StatType.CADENCE -> plain(value, 0)
            StatType.CUSTOM -> error("handled above")
        }
    }

    /** What was typed for [stat], in the stored base units, or null when it isn't a valid value. */
    fun parse(stat: StatType, text: String, units: UnitSystem): Double? = when (stat) {
        StatType.DISTANCE -> StatParser.parseDistanceMeters(text, units)
        StatType.TIME -> StatParser.parseDuration(text)
        StatType.PACE -> StatParser.parsePace(text, units)
        StatType.SPEED -> StatParser.parseSpeedMetersPerSecond(text, units)
        StatType.ELEVATION_GAIN -> StatParser.parseElevationMeters(text, units)?.takeIf { it >= 0 }
        StatType.HEART_RATE, StatType.POWER, StatType.CADENCE -> StatParser.parseNumber(text)?.takeIf { it >= 0 }
        StatType.CUSTOM -> null
    }

    /** Up to [digits] decimals, without trailing zeros. */
    private fun plain(value: Double, digits: Int = 2): String {
        val text = String.format(Locale.ROOT, "%.${digits}f", value)
        return if (digits == 0) text else text.trimEnd('0').trimEnd('.')
    }
}

object StatMath {
    /** Average pace in seconds per km, or null without a positive distance and time. */
    fun paceSecondsPerKm(distanceMeters: Double, durationSeconds: Double): Double? =
        if (distanceMeters <= 0 || durationSeconds <= 0) null else durationSeconds / (distanceMeters / Units.METERS_PER_KM)

    /** Average speed in meters per second, or null without a positive distance and time. */
    fun speedMetersPerSecond(distanceMeters: Double, durationSeconds: Double): Double? =
        if (distanceMeters <= 0 || durationSeconds <= 0) null else distanceMeters / durationSeconds
}

/** Sensible starting points per sport. */
object SportDefaults {
    fun statFields(sport: Sport): List<StatField> = when (sport) {
        Sport.RUNNING -> listOf(StatField(StatType.DISTANCE), StatField(StatType.TIME), StatField(StatType.PACE))
        Sport.CYCLING -> listOf(
            StatField(StatType.DISTANCE),
            StatField(StatType.TIME),
            StatField(StatType.SPEED),
            StatField(StatType.ELEVATION_GAIN),
        )
        Sport.TENNIS -> listOf(
            StatField(StatType.TIME, label = "MATCH TIME"),
            StatField(StatType.CUSTOM, label = "ACES", text = "0"),
            StatField(StatType.CUSTOM, label = "WINNERS", text = "0"),
        )
        Sport.OTHER -> listOf(StatField(StatType.TIME), StatField(StatType.DISTANCE))
    }

    /** Runners count steps per minute; cyclists count pedal revolutions per minute. */
    fun cadenceUnit(sport: Sport): String = if (sport == Sport.CYCLING) "rpm" else "spm"
}

/** Slow-motion helpers for high-frame-rate footage. */
object SlowMotion {
    /** Speeds offered as one-tap choices. */
    val SPEED_PRESETS: List<Float> = listOf(0.125f, 0.25f, 0.5f, 0.75f, 1f, 1.5f, 2f, 4f)

    /**
     * The slowest speed that still shows [outputFps] distinct frames per second, so motion stays
     * smooth: 1 for 30 fps footage, 0.25 for 120 fps, 0.125 for 240 fps.
     */
    fun minSmoothSpeed(sourceFps: Float, outputFps: Int = 30): Float =
        if (sourceFps <= 0f) 1f else (outputFps / sourceFps).coerceAtMost(1f)

    fun isSmooth(sourceFps: Float, speed: Float, outputFps: Int = 30): Boolean =
        sourceFps <= 0f || speed >= minSmoothSpeed(sourceFps, outputFps) - 1e-3f
}
