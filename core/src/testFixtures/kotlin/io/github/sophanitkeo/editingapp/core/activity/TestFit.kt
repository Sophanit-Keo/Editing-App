package io.github.sophanitkeo.editingapp.core.activity

import io.github.sophanitkeo.editingapp.core.activity.FitWriter.Companion.fitTime
import io.github.sophanitkeo.editingapp.core.activity.FitWriter.Companion.semicircles

/** Activity files written the way a Garmin watch writes them, for tests. */
object TestFit {
    /** 2026-10-04 06:40:00 UTC: when the test activities start. */
    const val START_MS: Long = 1_791_096_000_000L

    /** One moment of a test recording, in plain units. */
    data class Point(
        val seconds: Int,
        val latitude: Double? = null,
        val longitude: Double? = null,
        val distanceM: Double? = null,
        val altitudeM: Double? = null,
        val speedMps: Double? = null,
        val heartRate: Int? = null,
        /** FIT's cadence: strides (one leg) for running, pedal turns for cycling. */
        val cadence: Int? = null,
        val fractionalCadence: Double? = null,
        val powerW: Int? = null,
    )

    /** A session's totals, in plain units. */
    data class Session(
        val sport: Int,
        val startSeconds: Int = 0,
        val elapsedS: Double,
        val timerS: Double,
        val distanceM: Double? = null,
        val ascentM: Int? = null,
        val avgSpeedMps: Double? = null,
        val maxSpeedMps: Double? = null,
        val avgHeartRate: Int? = null,
        val maxHeartRate: Int? = null,
        val avgCadence: Int? = null,
        val avgPowerW: Int? = null,
        val calories: Int? = null,
    )

    private const val RECORD = 0
    private const val COMPRESSED_RECORD = 1
    private const val SESSION = 1
    private const val EVENT = 2
    private const val ACTIVITY = 3
    private const val SPORT = 4
    private const val FILE_ID = 5

    /**
     * A FIT activity file: a file ID, the sport, a timer start, the [points] (with the timer stopped and started again
     * at each of [pauses], given in seconds from the start), [sessions], and an activity message saying the local time
     * was [utcOffsetMinutes] off UTC.
     */
    fun activity(
        points: List<Point>,
        sport: Int = 1,
        sportName: String? = "Run",
        sessions: List<Session> = emptyList(),
        pauses: List<Pair<Int, Int>> = emptyList(),
        utcOffsetMinutes: Int? = null,
        plainAltitude: Boolean = false,
        compressedTimestamps: Boolean = false,
    ): ByteArray {
        val writer = FitWriter()
            .define(FILE_ID, global = 0, fields = listOf(FitField(0, FitType.ENUM), FitField(4, FitType.UINT32)))
            .data(FILE_ID, 4, fitTime(START_MS))
            .define(
                SPORT,
                global = 12,
                fields = listOf(FitField(0, FitType.ENUM), FitField(1, FitType.ENUM), FitField(3, FitType.STRING, size = 16)),
            )
            .data(SPORT, sport, 0, sportName)
            .define(EVENT, global = 21, fields = listOf(FitField(253, FitType.UINT32), FitField(0, FitType.ENUM), FitField(1, FitType.ENUM)))
            .data(EVENT, fitTime(START_MS), 0, 0)
        val altitudeField = if (plainAltitude) FitField(2, FitType.UINT16) else FitField(78, FitType.UINT32)
        val recordFields = listOf(
            FitField(0, FitType.SINT32),
            FitField(1, FitType.SINT32),
            FitField(5, FitType.UINT32),
            altitudeField,
            FitField(73, FitType.UINT32),
            FitField(3, FitType.UINT8),
            FitField(4, FitType.UINT8),
            FitField(53, FitType.UINT8),
            FitField(7, FitType.UINT16),
        )
        writer.define(RECORD, global = 20, fields = listOf(FitField(253, FitType.UINT32)) + recordFields)
        // Records with a compressed timestamp have no timestamp field. The session takes this local type over later.
        if (compressedTimestamps) writer.define(COMPRESSED_RECORD, global = 20, fields = recordFields)
        val pending = pauses.sortedBy { it.first }.toMutableList()
        var lastFullTime = -1L
        for (point in points) {
            while (pending.isNotEmpty() && pending.first().first <= point.seconds) {
                val (stop, start) = pending.removeAt(0)
                writer.data(EVENT, fitTime(START_MS + stop * 1000L), 0, 4)
                writer.data(EVENT, fitTime(START_MS + start * 1000L), 0, 0)
                lastFullTime = -1
            }
            val time = fitTime(START_MS + point.seconds * 1000L)
            val values = arrayOf<Any?>(
                point.latitude?.let(::semicircles),
                point.longitude?.let(::semicircles),
                point.distanceM?.let { it * 100 },
                point.altitudeM?.let { (it + 500) * 5 },
                point.speedMps?.let { it * 1000 },
                point.heartRate,
                point.cadence,
                point.fractionalCadence?.let { it * 128 },
                point.powerW,
            )
            if (compressedTimestamps && lastFullTime >= 0 && time - lastFullTime in 1..30) {
                writer.compressed(COMPRESSED_RECORD, (time and 0x1F).toInt(), *values)
            } else {
                writer.data(RECORD, time, *values)
                lastFullTime = time
            }
        }
        val end = points.maxOfOrNull { it.seconds } ?: 0
        writer.data(EVENT, fitTime(START_MS + end * 1000L), 0, 9)
        if (sessions.isNotEmpty()) {
            writer.define(
                SESSION,
                global = 18,
                fields = listOf(
                    FitField(253, FitType.UINT32),
                    FitField(2, FitType.UINT32),
                    FitField(5, FitType.ENUM),
                    FitField(7, FitType.UINT32),
                    FitField(8, FitType.UINT32),
                    FitField(9, FitType.UINT32),
                    FitField(22, FitType.UINT16),
                    FitField(124, FitType.UINT32),
                    FitField(125, FitType.UINT32),
                    FitField(16, FitType.UINT8),
                    FitField(17, FitType.UINT8),
                    FitField(18, FitType.UINT8),
                    FitField(20, FitType.UINT16),
                    FitField(11, FitType.UINT16),
                ),
            )
            for (session in sessions) {
                writer.data(
                    SESSION,
                    fitTime(START_MS + end * 1000L),
                    fitTime(START_MS + session.startSeconds * 1000L),
                    session.sport,
                    session.elapsedS * 1000,
                    session.timerS * 1000,
                    session.distanceM?.let { it * 100 },
                    session.ascentM,
                    session.avgSpeedMps?.let { it * 1000 },
                    session.maxSpeedMps?.let { it * 1000 },
                    session.avgHeartRate,
                    session.maxHeartRate,
                    session.avgCadence,
                    session.avgPowerW,
                    session.calories,
                )
            }
        }
        if (utcOffsetMinutes != null) {
            val time = fitTime(START_MS + end * 1000L)
            writer.define(ACTIVITY, global = 34, fields = listOf(FitField(253, FitType.UINT32), FitField(5, FitType.UINT32)))
            writer.data(ACTIVITY, time, time + utcOffsetMinutes * 60L)
        }
        return writer.bytes()
    }

    /**
     * A ten-minute run at 3 m/s heading north from (45, 7), climbing a meter a minute, with the timer stopped from
     * 5:00 to 6:00 (no records then) and a session saying so.
     */
    fun run(compressedTimestamps: Boolean = false): ByteArray {
        val points = (0..600).filter { it <= 300 || it >= 360 }.map { second ->
            val moving = if (second <= 300) second else second - 60
            val distance = 3.0 * moving
            Point(
                seconds = second,
                latitude = 45.0 + distance / 111_320.0,
                longitude = 7.0,
                distanceM = distance,
                altitudeM = 100.0 + moving / 60.0,
                speedMps = 3.0,
                heartRate = 140 + moving / 60,
                cadence = 85,
                fractionalCadence = 0.5,
            )
        }
        return activity(
            points = points,
            sessions = listOf(
                Session(
                    sport = 1,
                    elapsedS = 600.0,
                    timerS = 540.0,
                    distanceM = 1620.0,
                    ascentM = 9,
                    avgSpeedMps = 3.0,
                    maxSpeedMps = 3.2,
                    avgHeartRate = 144,
                    maxHeartRate = 149,
                    avgCadence = 85,
                    calories = 120,
                ),
            ),
            pauses = listOf(300 to 360),
            utcOffsetMinutes = 120,
            compressedTimestamps = compressedTimestamps,
        )
    }
}
