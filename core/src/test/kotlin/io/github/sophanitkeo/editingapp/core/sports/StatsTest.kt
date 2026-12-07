package io.github.sophanitkeo.editingapp.core.sports

import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.StatField
import io.github.sophanitkeo.editingapp.core.model.StatType
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.timeline.VideoEdits
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StatFormatterTest {
    private val metric = StatFormatter(UnitSystem.METRIC)
    private val imperial = StatFormatter(UnitSystem.IMPERIAL)

    @Test
    fun distance() {
        assertEquals(FormattedStat("950", "m"), metric.distance(950.0))
        assertEquals(FormattedStat("5.00", "km"), metric.distance(5_000.0))
        assertEquals(FormattedStat("21.10", "km"), metric.distance(21_097.5))
        assertEquals(FormattedStat("160.9", "km"), metric.distance(160_934.0))
        assertEquals(FormattedStat("1.00", "mi"), imperial.distance(1_609.344))
        assertEquals(FormattedStat("26.22", "mi"), imperial.distance(42_195.0))
    }

    @Test
    fun `time and pace`() {
        assertEquals(FormattedStat("1:02:05", ""), metric.duration(3_725.0))
        assertEquals(FormattedStat("5:00", "/km"), metric.pace(300.0))
        assertEquals(FormattedStat("5:00", "/km"), metric.pace(299.6))
        // 5:00 per km is 8:02.8 per mile.
        assertEquals(FormattedStat("8:03", "/mi"), imperial.pace(300.0))
    }

    @Test
    fun `speed, elevation and body stats`() {
        assertEquals(FormattedStat("36.0", "km/h"), metric.speed(10.0))
        assertEquals(FormattedStat("22.4", "mph"), imperial.speed(10.0))
        assertEquals(FormattedStat("1234", "m"), metric.elevation(1_234.4))
        assertEquals(FormattedStat("328", "ft"), imperial.elevation(100.0))
        assertEquals(FormattedStat("152", "bpm"), metric.format(StatField(StatType.HEART_RATE, 152.4)))
        assertEquals(FormattedStat("250", "W"), metric.format(StatField(StatType.POWER, 250.0)))
        assertEquals(FormattedStat("180", "spm"), metric.format(StatField(StatType.CADENCE, 180.0)))
        val cycling = StatFormatter(sport = Sport.CYCLING)
        assertEquals(FormattedStat("90", "rpm"), cycling.format(StatField(StatType.CADENCE, 90.0)))
    }

    @Test
    fun `missing values, custom text and labels`() {
        assertEquals(FormattedStat("--", "km"), metric.format(StatField(StatType.DISTANCE)))
        assertEquals(FormattedStat("--", "mi"), imperial.format(StatField(StatType.DISTANCE)))
        assertEquals(FormattedStat("1st", ""), metric.format(StatField(StatType.CUSTOM, text = "1st")))
        assertEquals("AVG PACE", metric.label(StatField(StatType.PACE, label = "AVG PACE")))
        assertEquals("ELEV GAIN", metric.label(StatField(StatType.ELEVATION_GAIN)))
        assertEquals("5.00 km", metric.distance(5_000.0).toString())
        assertEquals("1:00", metric.duration(60.0).toString())
    }

    @Test
    fun `decimals follow the locale`() {
        assertEquals("5,00", StatFormatter(locale = Locale.GERMANY).distance(5_000.0).value)
        assertEquals("5.00", StatFormatter(locale = Locale.US).distance(5_000.0).value)
    }
}

class StatParserTest {

    @Test
    fun durations() {
        assertEquals(5_025.0, StatParser.parseDuration("1:23:45"))
        assertEquals(1_425.0, StatParser.parseDuration("23:45"))
        assertEquals(45.0, StatParser.parseDuration("45"))
        assertEquals(245.5, StatParser.parseDuration("4:05.5"))
        assertEquals(90.0, StatParser.parseDuration(" 1:30 "))
        for (bad in listOf("", "1:60", "1:2:3:4", ":30", "abc", "-5", "1:-5", "1.5:30")) {
            assertNull(StatParser.parseDuration(bad), "'$bad'")
        }
    }

    @Test
    fun `pace and plain numbers`() {
        assertEquals(300.0, StatParser.parsePace("5:00", UnitSystem.METRIC))
        assertEquals(300.0, assertNotNull(StatParser.parsePace("8:02.8032", UnitSystem.IMPERIAL)), 1e-6)
        assertEquals(5.2, StatParser.parseNumber("5,2"))
        assertEquals(1_000.0, StatParser.parseNumber(" 1 000 "))
        for (bad in listOf("", "abc", "NaN", "Infinity", "1.2.3")) {
            assertNull(StatParser.parseNumber(bad), "'$bad'")
        }
    }

    @Test
    fun `distance, speed and elevation in either unit`() {
        assertEquals(5_000.0, StatParser.parseDistanceMeters("5", UnitSystem.METRIC))
        assertEquals(1_609.344, StatParser.parseDistanceMeters("1", UnitSystem.IMPERIAL))
        assertNull(StatParser.parseDistanceMeters("-1", UnitSystem.METRIC))
        assertEquals(10.0, assertNotNull(StatParser.parseSpeedMetersPerSecond("36", UnitSystem.METRIC)), 1e-9)
        assertEquals(
            10.0,
            assertNotNull(StatParser.parseSpeedMetersPerSecond("22.369362920544", UnitSystem.IMPERIAL)),
            1e-9,
        )
        assertNull(StatParser.parseSpeedMetersPerSecond("-3", UnitSystem.METRIC))
        assertEquals(100.0, assertNotNull(StatParser.parseElevationMeters("328.0839895", UnitSystem.IMPERIAL)), 1e-6)
        // Elevation can be negative, for a net descent.
        assertEquals(-5.0, StatParser.parseElevationMeters("-5", UnitSystem.METRIC))
    }

    @Test
    fun `formatting and parsing agree`() {
        val metric = StatFormatter(UnitSystem.METRIC)
        val imperial = StatFormatter(UnitSystem.IMPERIAL)
        for (secondsPerKm in listOf(185.0, 240.0, 300.0, 412.0)) {
            val shown = metric.pace(secondsPerKm).value
            assertEquals(secondsPerKm, assertNotNull(StatParser.parsePace(shown, UnitSystem.METRIC)), 0.5, shown)
            val shownImperial = imperial.pace(secondsPerKm).value
            // A pace shown in whole seconds per mile is within 0.5 s per mile, about 0.31 s per km.
            assertEquals(secondsPerKm, assertNotNull(StatParser.parsePace(shownImperial, UnitSystem.IMPERIAL)), 0.32, shownImperial)
        }
    }
}

class StatMathTest {

    @Test
    fun averages() {
        assertEquals(300.0, StatMath.paceSecondsPerKm(10_000.0, 3_000.0))
        assertNull(StatMath.paceSecondsPerKm(0.0, 3_000.0))
        assertNull(StatMath.paceSecondsPerKm(10_000.0, 0.0))
        assertEquals(10.0, StatMath.speedMetersPerSecond(36_000.0, 3_600.0))
        assertNull(StatMath.speedMetersPerSecond(1_000.0, 0.0))
    }

    @Test
    fun `sport defaults`() {
        assertEquals(
            listOf(StatType.DISTANCE, StatType.TIME, StatType.PACE),
            SportDefaults.statFields(Sport.RUNNING).map { it.stat },
        )
        assertEquals(listOf("MATCH TIME", "ACES", "WINNERS"), SportDefaults.statFields(Sport.TENNIS).map { it.label })
        assertTrue(SportDefaults.statFields(Sport.OTHER).isNotEmpty())
        assertEquals("rpm", SportDefaults.cadenceUnit(Sport.CYCLING))
        assertEquals("spm", SportDefaults.cadenceUnit(Sport.RUNNING))
    }

    @Test
    fun `slow motion stays smooth down to the source frame rate`() {
        assertEquals(0.125f, SlowMotion.minSmoothSpeed(240f))
        assertEquals(0.25f, SlowMotion.minSmoothSpeed(120f))
        assertEquals(1f, SlowMotion.minSmoothSpeed(30f))
        assertEquals(1f, SlowMotion.minSmoothSpeed(24f))
        assertEquals(1f, SlowMotion.minSmoothSpeed(0f))
        assertEquals(0.5f, SlowMotion.minSmoothSpeed(120f, outputFps = 60))
        assertTrue(SlowMotion.isSmooth(240f, 0.125f))
        assertFalse(SlowMotion.isSmooth(30f, 0.5f))
        assertTrue(SlowMotion.isSmooth(29.97f, 1f))
        // Unknown frame rate: don't warn.
        assertTrue(SlowMotion.isSmooth(0f, 0.1f))
        // Every one-tap preset is a speed a clip can actually be set to.
        assertTrue(SlowMotion.SPEED_PRESETS.all { it in VideoEdits.MIN_SPEED..VideoEdits.MAX_SPEED })
    }

    @Test
    fun `stats show in text fields the way people type them, and read back`() {
        val distance = StatField(StatType.DISTANCE, 10_000.0)
        assertEquals("10", StatInput.text(distance, UnitSystem.METRIC))
        assertEquals("6.21", StatInput.text(distance, UnitSystem.IMPERIAL))
        assertEquals("45:12", StatInput.text(StatField(StatType.TIME, 2_712.0), UnitSystem.METRIC))
        assertEquals("4:31", StatInput.text(StatField(StatType.PACE, 271.0), UnitSystem.METRIC))
        assertEquals("33.84", StatInput.text(StatField(StatType.SPEED, 9.4), UnitSystem.METRIC))
        assertEquals("2664", StatInput.text(StatField(StatType.ELEVATION_GAIN, 812.0), UnitSystem.IMPERIAL))
        assertEquals("158", StatInput.text(StatField(StatType.HEART_RATE, 158.2), UnitSystem.METRIC))
        assertEquals("", StatInput.text(StatField(StatType.POWER), UnitSystem.METRIC))
        assertEquals("ACES 12", StatInput.text(StatField(StatType.CUSTOM, text = "ACES 12"), UnitSystem.METRIC))

        assertEquals(10_000.0, StatInput.parse(StatType.DISTANCE, "10", UnitSystem.METRIC)!!, 1e-9)
        assertEquals(2_712.0, StatInput.parse(StatType.TIME, "45:12", UnitSystem.METRIC)!!, 1e-9)
        assertEquals(271.0, StatInput.parse(StatType.PACE, "4:31", UnitSystem.METRIC)!!, 1e-9)
        assertEquals(812.0, StatInput.parse(StatType.ELEVATION_GAIN, "2664", UnitSystem.IMPERIAL)!!, 0.1)
        assertEquals(null, StatInput.parse(StatType.HEART_RATE, "-3", UnitSystem.METRIC))
        assertEquals(null, StatInput.parse(StatType.TIME, "soon", UnitSystem.METRIC))
        assertEquals(null, StatInput.parse(StatType.CUSTOM, "text", UnitSystem.METRIC))
    }
}
