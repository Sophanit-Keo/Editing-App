package io.github.sophanitkeo.editingapp.feature.photoeditor

import android.content.res.Resources
import androidx.annotation.StringRes
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.photo.PhotoTemplate
import io.github.sophanitkeo.editingapp.core.photo.TemplateWords

/** The templates' names, and the words they start with, in the app's language. */
object TemplateText {

    @StringRes
    fun nameRes(template: PhotoTemplate): Int = when (template) {
        PhotoTemplate.RACE_RESULT -> R.string.template_race_result
        PhotoTemplate.ACTIVITY_STATS -> R.string.template_activity_stats
        PhotoTemplate.MATCH_RESULT -> R.string.template_match_result
        PhotoTemplate.ATHLETE_SPOTLIGHT -> R.string.template_athlete_spotlight
    }

    /** A name for an event of [sport] to start with: "City 10K" for running, and so on. */
    @StringRes
    fun eventRes(sport: Sport): Int = when (sport) {
        Sport.RUNNING -> R.string.template_event_running
        Sport.CYCLING -> R.string.template_event_cycling
        Sport.TENNIS -> R.string.template_event_tennis
        Sport.OTHER -> R.string.template_event_other
    }

    /** Placeholder words suited to a photo of [sport]: "City 10K" and "Morning run" for running, and so on. */
    fun words(resources: Resources, sport: Sport): TemplateWords = TemplateWords(
        eventName = resources.getString(eventRes(sport)),
        activityTitle = resources.getString(
            when (sport) {
                Sport.RUNNING -> R.string.template_activity_running
                Sport.CYCLING -> R.string.template_activity_cycling
                Sport.TENNIS -> R.string.template_activity_tennis
                Sport.OTHER -> R.string.template_activity_other
            },
        ),
        athleteName = resources.getString(R.string.template_athlete_name),
        tagline = resources.getString(R.string.template_tagline),
        playerA = resources.getString(R.string.template_player_a),
        playerB = resources.getString(R.string.template_player_b),
    )
}
