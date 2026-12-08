package io.github.sophanitkeo.editingapp.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File
import java.time.ZoneId
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class DataLayerTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun `settings start from defaults and remember changes`() = runTest {
        val store = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "s.preferences_pb") }
        val settings = SettingsRepository(store, defaultUnits = UnitSystem.IMPERIAL)
        assertEquals(AppSettings(UnitSystem.IMPERIAL, Sport.RUNNING), settings.settings.first())

        assertTrue(settings.setUnits(UnitSystem.METRIC))
        assertTrue(settings.setSport(Sport.TENNIS))
        assertEquals(AppSettings(UnitSystem.METRIC, Sport.TENNIS), settings.settings.first())
    }

    @Test
    fun `settings that can't be saved stay as they were`() = runTest {
        // A folder where the settings file goes: it can be neither read nor written.
        val file = File(tmp.root, "s.preferences_pb").apply { mkdirs() }
        val store = PreferenceDataStoreFactory.create(scope = scope) { file }
        val settings = SettingsRepository(store, defaultUnits = UnitSystem.IMPERIAL)

        assertFalse(settings.setUnits(UnitSystem.METRIC))
        assertFalse(settings.setSport(Sport.TENNIS))
        assertEquals(AppSettings(UnitSystem.IMPERIAL, Sport.RUNNING), settings.settings.first())
    }

    @Test
    fun `units follow the locale`() {
        assertEquals(UnitSystem.IMPERIAL, SettingsRepository.localeUnits(Locale.US))
        assertEquals(UnitSystem.METRIC, SettingsRepository.localeUnits(Locale.GERMANY))
        assertEquals(UnitSystem.METRIC, SettingsRepository.localeUnits(Locale.UK))
        // Android 8 has no ICU measurement data, so there the country decides.
        assertEquals(UnitSystem.IMPERIAL, SettingsRepository.countryUnits("US"))
        assertEquals(UnitSystem.IMPERIAL, SettingsRepository.countryUnits("lr"))
        assertEquals(UnitSystem.METRIC, SettingsRepository.countryUnits("GB"))
        assertEquals(UnitSystem.METRIC, SettingsRepository.countryUnits(""))
    }

    @Test
    fun `video recording dates are read as UTC`() {
        assertEquals(1_700_040_645_000L, MediaProbe.parseRecordingDate("20231115T093045.000Z"))
        assertEquals(1_700_040_645_000L, MediaProbe.parseRecordingDate("20231115T093045Z"))
        // Cameras without a clock write placeholder dates.
        assertNull(MediaProbe.parseRecordingDate("19040101T000000.000Z"))
        assertNull(MediaProbe.parseRecordingDate("garbage"))
        assertNull(MediaProbe.parseRecordingDate(null))
    }

    @Test
    fun `photo capture times use the EXIF offset, or else the given zone`() {
        // 2023-11-15 09:30:45 at UTC+1 is 08:30:45 UTC.
        val utc = 1_700_040_645_000L - 3_600_000L
        val paris = ZoneId.of("Europe/Paris")
        assertEquals(utc, MediaProbe.parseExifDate("2023:11:15 09:30:45", "+01:00", null))
        assertEquals(utc, MediaProbe.parseExifDate("2023:11:15 09:30:45", "+01:00", null, ZoneId.of("UTC")))
        assertEquals(utc + 250, MediaProbe.parseExifDate("2023:11:15 09:30:45", "+01:00", "25"))
        assertEquals(utc + 123, MediaProbe.parseExifDate("2023:11:15 09:30:45", "+01:00", "123456"))
        assertEquals(utc, MediaProbe.parseExifDate("2023:11:15 09:30:45", null, null, paris))
        assertEquals(utc, MediaProbe.parseExifDate("2023:11:15 09:30:45", " ", "x", paris))
        assertEquals(utc, MediaProbe.parseExifDate("2023:11:15 09:30:45", "bogus", null, paris))
        assertNull(MediaProbe.parseExifDate("    :  :     :  :  ", null, null))
        assertNull(MediaProbe.parseExifDate("1904:01:01 00:00:00", "+00:00", null))
        assertNull(MediaProbe.parseExifDate(null, "+01:00", null))
    }

    @Test
    fun `project names are cleaned`() {
        assertEquals("City 10K", ProjectNames.clean("  City \n 10K "))
        assertNull(ProjectNames.clean("   "))
        assertEquals(ProjectNames.MAX_LENGTH, ProjectNames.clean("x".repeat(100))?.length)
    }
}
