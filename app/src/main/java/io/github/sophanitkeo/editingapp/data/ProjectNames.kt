package io.github.sophanitkeo.editingapp.data

import android.content.Context
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.ui.label
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Default names for new projects, such as "Tennis · Dec 7, 2026". */
class ProjectNames(private val context: Context) {
    private val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)

    fun default(sport: Sport, epochMs: Long = System.currentTimeMillis()): String {
        val date = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).toLocalDate()
        return context.getString(R.string.project_default_name, context.getString(sport.label), dateFormat.format(date))
    }

    companion object {
        const val MAX_LENGTH = 60

        /** Trims a typed name; null if nothing is left. */
        fun clean(name: String): String? = name.trim().replace(Regex("\\s+"), " ").take(MAX_LENGTH).ifEmpty { null }
    }
}
