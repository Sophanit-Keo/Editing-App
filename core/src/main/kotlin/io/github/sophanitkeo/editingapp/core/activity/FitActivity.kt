package io.github.sophanitkeo.editingapp.core.activity

import io.github.sophanitkeo.editingapp.core.model.ActivitySummary
import io.github.sophanitkeo.editingapp.core.model.Sport
import kotlin.math.roundToInt

/**
 * Turns a FIT activity file, as Garmin watches record them, into an [ActivityTrack]: the per-second records, the
 * session totals, the timer's pauses and the sport.
 */
internal object FitActivity {

    // Global message numbers.
    private const val SPORT = 12
    private const val SESSION = 18
    private const val RECORD = 20
    private const val EVENT = 21
    private const val ACTIVITY = 34

    // FIT sports.
    private const val FIT_RUNNING = 1L
    private const val FIT_CYCLING = 2L
    private const val FIT_TENNIS = 8L
    private const val FIT_WALKING = 11L
    private const val FIT_HIKING = 17L
    private const val FIT_E_BIKING = 21L

    private const val EVENT_TIMER = 0L
    private const val EVENT_TYPE_START = 0L

    /** Event types that stop the timer: stop, stop all, stop disable, stop disable all. */
    private val TIMER_STOPS = setOf(1L, 4L, 8L, 9L)

    fun decode(bytes: ByteArray): ActivityTrack {
        val records = ArrayList<FitMessage>()
        val sessions = ArrayList<FitMessage>()
        val timerEvents = ArrayList<Pair<Long, Boolean>>()
        var sportName: String? = null
        var sportCode: Long? = null
        var utcOffsetMinutes: Int? = null
        FitReader.read(bytes) { message ->
            when (message.global) {
                RECORD -> records += message
                SESSION -> sessions += message
                EVENT -> timerEvent(message)?.let { timerEvents += it }
                SPORT -> {
                    sportName = sportName ?: message.string(3)
                    sportCode = sportCode ?: message.long(0)
                }
                ACTIVITY -> utcOffsetMinutes = utcOffsetMinutes ?: utcOffset(message)
            }
        }
        // A multisport activity, such as a triathlon, has a session per sport: it's none of them as a whole.
        val sessionSports = sessions.mapNotNull { it.long(5) }.distinct()
        val code = if (sessionSports.isEmpty()) sportCode else sessionSports.singleOrNull()
        val onFoot = code == FIT_RUNNING || code == FIT_WALKING || code == FIT_HIKING
        val samples = records.mapNotNull { sample(it, onFoot) }
        if (samples.isEmpty()) throw ActivityFileException("The FIT file has no activity records")
        val start = sessions.mapNotNull { FitReader.epochMs(it.long(2)) }.minOrNull()
        return ActivityTrack.of(
            samples = samples,
            sport = sportOf(code),
            name = sportName,
            pauses = pauses(timerEvents),
            startEpochMs = start,
            utcOffsetMinutes = utcOffsetMinutes,
            session = summaryOf(sessions, onFoot),
        )
    }

    fun sportOf(code: Long?): Sport = when (code) {
        FIT_RUNNING -> Sport.RUNNING
        FIT_CYCLING, FIT_E_BIKING -> Sport.CYCLING
        FIT_TENNIS -> Sport.TENNIS
        else -> Sport.OTHER
    }

    private fun sample(record: FitMessage, onFoot: Boolean): ActivitySample? {
        val epochMs = FitReader.epochMs(record.long(FitReader.TIMESTAMP_FIELD)) ?: return null
        return ActivitySample(
            epochMs = epochMs,
            latitude = record.long(0)?.let(::degrees),
            longitude = record.long(1)?.let(::degrees),
            // Enhanced fields have more range; older watches only write the plain ones.
            altitudeM = record.scaled(78, 5.0, 500.0) ?: record.scaled(2, 5.0, 500.0),
            heartRate = record.double(3),
            cadence = record.double(4)?.let { cadence(it, record.scaled(53, 128.0), onFoot) },
            distanceM = record.scaled(5, 100.0),
            speedMps = record.scaled(73, 1000.0) ?: record.scaled(6, 1000.0),
            powerW = record.double(7),
        )
    }

    /** FIT counts running cadence per leg (strides); runners read it in steps, both legs. */
    private fun cadence(whole: Double, fraction: Double?, onFoot: Boolean): Double {
        val perLeg = whole + (fraction ?: 0.0)
        return if (onFoot) perLeg * 2 else perLeg
    }

    private fun degrees(semicircles: Long): Double = semicircles * (180.0 / 2147483648.0)

    /** A timer start (true) or stop (false) with its time, or null for any other event. */
    private fun timerEvent(event: FitMessage): Pair<Long, Boolean>? {
        if (event.long(0) != EVENT_TIMER) return null
        val time = FitReader.epochMs(event.long(FitReader.TIMESTAMP_FIELD)) ?: return null
        val type = event.long(1) ?: return null
        return when {
            type == EVENT_TYPE_START -> time to true
            type in TIMER_STOPS -> time to false
            else -> null
        }
    }

    /** The stretches between each timer stop and the next start. */
    private fun pauses(events: List<Pair<Long, Boolean>>): List<ActivityPause> {
        val pauses = ArrayList<ActivityPause>()
        var stoppedAt: Long? = null
        for ((time, started) in events.sortedBy { it.first }) {
            if (started) {
                stoppedAt?.let { if (time > it) pauses += ActivityPause(it, time) }
                stoppedAt = null
            } else if (stoppedAt == null) {
                stoppedAt = time
            }
        }
        // A stop with no start after it ends the activity: nothing was recorded after it to pause.
        return pauses
    }

    /** The difference between the local time and UTC, rounded to the quarter hour that time zones use. */
    private fun utcOffset(activity: FitMessage): Int? {
        val utc = activity.long(FitReader.TIMESTAMP_FIELD) ?: return null
        val local = activity.long(5) ?: return null
        if (utc < FitReader.MIN_DATE_TIME || local < FitReader.MIN_DATE_TIME) return null
        val minutes = ((local - utc) / 60.0 / 15.0).roundToInt() * 15
        return minutes.takeIf { it in -14 * 60..14 * 60 }
    }

    /** The watch's totals, added up over all sessions (a triathlon has one per sport). */
    private fun summaryOf(sessions: List<FitMessage>, onFoot: Boolean): ActivitySummary? {
        if (sessions.isEmpty()) return null
        val parts = sessions.map { session ->
            ActivitySummary(
                distanceM = session.scaled(9, 100.0),
                timerTimeS = session.scaled(8, 1000.0),
                elapsedTimeS = session.scaled(7, 1000.0),
                elevationGainM = session.double(22),
                avgSpeedMps = session.scaled(124, 1000.0) ?: session.scaled(14, 1000.0),
                maxSpeedMps = session.scaled(125, 1000.0) ?: session.scaled(15, 1000.0),
                avgHeartRate = session.double(16),
                maxHeartRate = session.double(17),
                avgPowerW = session.double(20),
                maxPowerW = session.double(21),
                avgCadence = session.double(18)?.let { cadence(it, session.scaled(92, 128.0), onFoot) },
                calories = session.double(11),
            )
        }
        if (parts.size == 1) return parts.single()
        val timer = sumOf(parts) { it.timerTimeS }
        val distance = sumOf(parts) { it.distanceM }
        return ActivitySummary(
            distanceM = distance,
            timerTimeS = timer,
            elapsedTimeS = sumOf(parts) { it.elapsedTimeS },
            elevationGainM = sumOf(parts) { it.elevationGainM },
            avgSpeedMps = if (distance != null && timer != null && timer > 0) distance / timer else null,
            maxSpeedMps = parts.mapNotNull { it.maxSpeedMps }.maxOrNull(),
            avgHeartRate = weightedAverage(parts) { it.avgHeartRate },
            maxHeartRate = parts.mapNotNull { it.maxHeartRate }.maxOrNull(),
            avgPowerW = weightedAverage(parts) { it.avgPowerW },
            maxPowerW = parts.mapNotNull { it.maxPowerW }.maxOrNull(),
            avgCadence = weightedAverage(parts) { it.avgCadence },
            calories = sumOf(parts) { it.calories },
        )
    }

    private inline fun sumOf(parts: List<ActivitySummary>, value: (ActivitySummary) -> Double?): Double? {
        val values = parts.mapNotNull(value)
        return if (values.isEmpty()) null else values.sum()
    }

    /** The average of each session's average, weighted by its time on the timer. */
    private inline fun weightedAverage(parts: List<ActivitySummary>, value: (ActivitySummary) -> Double?): Double? {
        var total = 0.0
        var weight = 0.0
        for (part in parts) {
            val average = value(part) ?: continue
            val seconds = part.timerTimeS ?: continue
            total += average * seconds
            weight += seconds
        }
        return if (weight > 0) total / weight else null
    }
}
