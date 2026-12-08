package io.github.sophanitkeo.editingapp.feature.templates

import android.content.res.Resources
import androidx.annotation.StringRes
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.template.TemplateWording
import io.github.sophanitkeo.editingapp.core.template.VideoTemplate
import io.github.sophanitkeo.editingapp.feature.photoeditor.TemplateText
import java.time.Instant
import java.time.Month
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

/** The video templates' names and descriptions, and the words they start with, in the app's language. */
object VideoTemplateText {

    @StringRes
    fun nameRes(template: VideoTemplate): Int = when (template) {
        VideoTemplate.YEAR_IN_REVIEW -> R.string.video_template_year
        VideoTemplate.RACE_DAY -> R.string.video_template_race
        VideoTemplate.PERSONAL_BEST -> R.string.video_template_pb
    }

    @StringRes
    fun descriptionRes(template: VideoTemplate): Int = when (template) {
        VideoTemplate.YEAR_IN_REVIEW -> R.string.video_template_year_description
        VideoTemplate.RACE_DAY -> R.string.video_template_race_description
        VideoTemplate.PERSONAL_BEST -> R.string.video_template_pb_description
    }

    /** The words a template starts with, for a video of [sport]: months and dates in [locale], days in [zone]. */
    fun wording(resources: Resources, sport: Sport, locale: Locale, zone: ZoneId): TemplateWording = object : TemplateWording {
        override val yearSubtitle: String = resources.getString(R.string.video_template_year_subtitle)

        override fun month(month: Int): String {
            val name = Month.of(month).getDisplayName(TextStyle.FULL_STANDALONE, locale)
            // Some older phones only have numbers for the standalone names of some languages.
            return if (name.all { it.isDigit() }) Month.of(month).getDisplayName(TextStyle.FULL, locale) else name
        }

        override fun nextYear(year: Int): String = resources.getString(R.string.video_template_next_year, year)

        override val raceDay: String = resources.getString(R.string.video_template_race_day)

        override val eventName: String = resources.getString(TemplateText.eventRes(sport))

        override fun date(epochMs: Long): String =
            DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale).format(Instant.ofEpochMilli(epochMs).atZone(zone))

        override val personalBest: String = resources.getString(R.string.video_template_personal_best)
    }
}
