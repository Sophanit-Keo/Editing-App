package io.github.sophanitkeo.editingapp.feature.activity

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.ActivityLink
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.sports.DurationFormat
import io.github.sophanitkeo.editingapp.core.sports.StatFormatter
import io.github.sophanitkeo.editingapp.garmin.GarminActivity
import io.github.sophanitkeo.editingapp.garmin.GarminProblem
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/** How the app words watch activities and what goes wrong with them. */
object ActivityTexts {

    /** What went wrong with Garmin Connect, and what to do about it. */
    fun garminProblemRes(problem: GarminProblem): Int = when (problem) {
        GarminProblem.NO_KEY -> R.string.garmin_problem_no_key
        GarminProblem.KEY_REJECTED -> R.string.garmin_problem_key_rejected
        GarminProblem.RATE_LIMITED -> R.string.garmin_problem_rate_limited
        GarminProblem.OFFLINE -> R.string.garmin_problem_offline
        GarminProblem.SERVER -> R.string.garmin_problem_server
        GarminProblem.NOT_FOUND -> R.string.garmin_problem_not_found
        GarminProblem.BAD_RESPONSE -> R.string.garmin_problem_bad_response
        GarminProblem.KEY_NOT_SAVED -> R.string.garmin_problem_key_not_saved
    }

    fun linkProblemRes(problem: LinkProblem): Int = when (problem) {
        is LinkProblem.Garmin -> garminProblemRes(problem.problem)
        LinkProblem.NotAnActivity -> R.string.activity_problem_not_activity
        LinkProblem.FileUnreadable -> R.string.activity_problem_unreadable
        LinkProblem.NotSaved -> R.string.activity_problem_not_saved
    }

    /** "Sat, 5 Dec, 07:12" in the phone's language, for when an activity started. */
    fun startText(time: LocalDateTime, locale: Locale): String {
        val pattern = DateFormat.getBestDateTimePattern(locale, "EEEdMMMjmm")
        return time.format(DateTimeFormatter.ofPattern(pattern, locale))
    }

    /** When [link]'s activity started, by the clock where it took place when that's known, else by the phone's. */
    fun startOf(link: ActivityLink, zone: ZoneId = ZoneId.systemDefault()): LocalDateTime {
        val instant = Instant.ofEpochMilli(link.startEpochMs)
        val offset = link.utcOffsetMinutes
        return if (offset != null) {
            LocalDateTime.ofInstant(instant, ZoneOffset.ofTotalSeconds(offset * 60))
        } else {
            LocalDateTime.ofInstant(instant, zone)
        }
    }

    /** When [activity] started: by the clock where it took place when Garmin says, else by the phone's. */
    fun startOf(activity: GarminActivity, zone: ZoneId = ZoneId.systemDefault()): LocalDateTime? =
        activity.startLocal ?: activity.startEpochMs?.let { LocalDateTime.ofInstant(Instant.ofEpochMilli(it), zone) }

    /** "10.21 km · 52:10": the distance and time, each only when known. */
    fun totals(distanceM: Double?, seconds: Double?, units: UnitSystem, sport: Sport, locale: Locale): String =
        listOfNotNull(
            distanceM?.takeIf { it > 0 }?.let { StatFormatter(units, sport, locale).distance(it).let { d -> "${d.value} ${d.unit}" } },
            seconds?.takeIf { it > 0 }?.let { DurationFormat.formatSeconds(it) },
        ).joinToString(SEPARATOR)

    /** An offset as hours and minutes with a sign, such as "+2:00 h" or "−0:30 h". */
    fun offsetText(offsetMs: Long): String {
        val minutes = abs(offsetMs) / 60_000
        val sign = if (offsetMs < 0) "−" else "+"
        return "$sign${minutes / 60}:${(minutes % 60).toString().padStart(2, '0')} h"
    }

    const val SEPARATOR: String = " · "
}

/** One line about a Garmin activity: when it started, how far and how long. */
@Composable
fun garminActivityDetails(activity: GarminActivity, units: UnitSystem): String {
    val locale = LocalLocale.current.platformLocale
    return listOfNotNull(
        ActivityTexts.startOf(activity)?.let { ActivityTexts.startText(it, locale) },
        ActivityTexts.totals(activity.distanceM, activity.durationS ?: activity.elapsedS, units, activity.sport, locale)
            .takeIf { it.isNotEmpty() },
    ).joinToString(ActivityTexts.SEPARATOR)
}

/** One line about a linked activity: its name, when it started, how far and how long. */
@Composable
fun linkedActivityDetails(link: ActivityLink, units: UnitSystem): String {
    val locale = LocalLocale.current.platformLocale
    val summary = link.summary
    return listOfNotNull(
        link.name.takeIf { it.isNotBlank() } ?: stringResource(R.string.activity_unnamed),
        ActivityTexts.startText(ActivityTexts.startOf(link), locale),
        ActivityTexts.totals(summary.distanceM, summary.timerTimeS ?: summary.elapsedTimeS, units, link.sport, locale)
            .takeIf { it.isNotEmpty() },
    ).joinToString(ActivityTexts.SEPARATOR)
}
