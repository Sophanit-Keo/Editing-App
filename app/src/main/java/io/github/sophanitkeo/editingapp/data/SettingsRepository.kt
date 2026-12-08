package io.github.sophanitkeo.editingapp.data

import android.content.Context
import android.icu.util.LocaleData
import android.icu.util.ULocale
import android.os.Build
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.util.Locale

val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

data class AppSettings(
    val units: UnitSystem,
    /** Sport given to new projects; it picks the templates and defaults the editors suggest. */
    val sport: Sport,
)

class SettingsRepository(
    private val dataStore: DataStore<Preferences>,
    private val defaultUnits: UnitSystem = localeUnits(),
) {
    val settings: Flow<AppSettings> = dataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { prefs ->
            AppSettings(
                units = prefs[UNITS].toEnum(defaultUnits),
                sport = prefs[SPORT].toEnum(Sport.RUNNING),
            )
        }

    /** Saves the units new stats start in. False if that failed, as when the phone is full: they stay as they were. */
    suspend fun setUnits(units: UnitSystem): Boolean = write { it[UNITS] = units.name }

    /** Saves the sport new projects get. False if that failed: it stays as it was. */
    suspend fun setSport(sport: Sport): Boolean = write { it[SPORT] = sport.name }

    private suspend fun write(change: (MutablePreferences) -> Unit): Boolean = try {
        dataStore.edit { change(it) }
        true
    } catch (e: IOException) {
        Log.w(TAG, "Couldn't save the settings", e)
        false
    }

    companion object {
        private const val TAG = "SettingsRepository"
        private val UNITS = stringPreferencesKey("units")
        private val SPORT = stringPreferencesKey("sport")

        /** Countries that measure in miles and feet, for Android versions without ICU's measurement data. */
        private val IMPERIAL_COUNTRIES = setOf("US", "LR", "MM")

        /** Imperial in the US, Liberia and Myanmar; metric everywhere else. */
        fun localeUnits(locale: Locale = Locale.getDefault()): UnitSystem =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                // ICU also honours a measurement-system preference carried in the locale.
                val system = LocaleData.getMeasurementSystem(ULocale.forLocale(locale))
                if (system == LocaleData.MeasurementSystem.US) UnitSystem.IMPERIAL else UnitSystem.METRIC
            } else {
                countryUnits(locale.country)
            }

        /** The units used in a country, by its ISO 3166 code. */
        fun countryUnits(country: String): UnitSystem =
            if (country.uppercase(Locale.ROOT) in IMPERIAL_COUNTRIES) UnitSystem.IMPERIAL else UnitSystem.METRIC

        private inline fun <reified E : Enum<E>> String?.toEnum(default: E): E =
            enumValues<E>().firstOrNull { it.name == this } ?: default
    }
}
