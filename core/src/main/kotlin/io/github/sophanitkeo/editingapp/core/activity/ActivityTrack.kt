package io.github.sophanitkeo.editingapp.core.activity

import io.github.sophanitkeo.editingapp.core.model.ActivitySummary
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.StatType
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/** Thrown when an activity file can't be read. */
class ActivityFileException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** One moment of a recording. Values are null when the watch didn't record them then. */
data class ActivitySample(
    val epochMs: Long,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val altitudeM: Double? = null,
    val heartRate: Double? = null,
    /** Steps per minute on foot, pedal turns per minute on a bike. */
    val cadence: Double? = null,
    /** Distance covered since the start. */
    val distanceM: Double? = null,
    val speedMps: Double? = null,
    val powerW: Double? = null,
)

/** A stretch of the recording with the timer stopped, paused by hand or by auto pause. */
data class ActivityPause(val startEpochMs: Long, val endEpochMs: Long)

/** A point in a [TrackShape]'s box: 0..1 on both axes, y pointing down. */
data class TrackPoint(val x: Float, val y: Float)

/**
 * A line drawn from an activity: the route seen from above (north up), or the elevation profile. Points are x, y
 * pairs, 0..1 across the shape's box with y pointing down; the box is [aspect] times as wide as it is high.
 */
class TrackShape internal constructor(
    val points: FloatArray,
    private val times: LongArray,
    val aspect: Float,
) {
    val pointCount: Int get() = times.size

    fun x(index: Int): Float = points[index * 2]

    fun y(index: Int): Float = points[index * 2 + 1]

    /** How many points were recorded at or before [epochMs]: the part of the line behind the athlete then. */
    fun reachedCount(epochMs: Long): Int {
        var low = 0
        var high = times.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (times[mid] <= epochMs) low = mid + 1 else high = mid
        }
        return low
    }
}

/**
 * A recorded activity, ready to show over footage: values at any moment (distance so far, pace, heart rate…), its
 * totals, and the shapes of its route and elevation profile. Built once when a project opens; safe to use from any
 * thread.
 *
 * Inside the recording, every value is the watch's at that moment. Before the start, totals so far read zero, and after
 * the finish they hold their final values, for up to [GRACE_MS]; moment-to-moment values such as pace are unknown
 * outside the recording.
 */
class ActivityTrack private constructor(
    val sport: Sport,
    /** The activity's name in the file, such as "Run", when it has one. */
    val name: String?,
    val startEpochMs: Long,
    val endEpochMs: Long,
    /** The activity's clock against UTC where it was recorded, in minutes, when the file says. */
    val utcOffsetMinutes: Int?,
    private val times: LongArray,
    private val latitudes: DoubleArray,
    private val longitudes: DoubleArray,
    private val altitudes: DoubleArray,
    private val heartRates: DoubleArray,
    private val cadences: DoubleArray,
    private val speeds: DoubleArray,
    private val powers: DoubleArray,
    /** Distance so far at each sample, gaps filled; null without distance or GPS. */
    private val distances: DoubleArray?,
    /** Elevation gained so far at each sample; null without heights. */
    private val gains: DoubleArray?,
    private val pauses: List<ActivityPause>,
    sessionSummary: ActivitySummary?,
) {
    val sampleCount: Int get() = times.size

    val hasDistance: Boolean get() = distances != null
    val hasHeartRate: Boolean = heartRates.any { !it.isNaN() }
    val hasPower: Boolean = powers.any { !it.isNaN() }
    val hasCadence: Boolean = cadences.any { !it.isNaN() }
    val hasSpeed: Boolean get() = distances != null || speeds.any { !it.isNaN() }
    val hasElevation: Boolean get() = elevationProfile != null

    /** Whether the activity has a GPS route to draw. */
    val hasRoute: Boolean get() = route != null

    val durationMs: Long get() = endEpochMs - startEpochMs

    /** The activity's totals: the watch's own where the file has them, otherwise worked out from the samples. */
    val summary: ActivitySummary = completeSummary(sessionSummary)

    /** The route seen from above, north up; null without a GPS route. */
    val route: TrackShape? by lazy { buildRoute() }

    /** Height over distance (or over time, without distance); null without heights. */
    val elevationProfile: TrackShape? by lazy { buildProfile() }

    private val routeProjection: RouteProjection? by lazy { RouteProjection.of(latitudes, longitudes) }

    /** Whether [epochMs] falls within the recording. */
    fun covers(epochMs: Long): Boolean = epochMs in startEpochMs..endEpochMs

    /**
     * [epochMs] held within the recording: the start for a moment just before it, the finish for one just after. Null
     * when it's more than [GRACE_MS] outside, too far to belong to the activity.
     */
    fun heldWithin(epochMs: Long): Long? {
        if (epochMs < startEpochMs - GRACE_MS || epochMs > endEpochMs + GRACE_MS) return null
        return epochMs.coerceIn(startEpochMs, endEpochMs)
    }

    /** Whether the timer was stopped at [epochMs]. */
    fun isPausedAt(epochMs: Long): Boolean = pauses.any { epochMs >= it.startEpochMs && epochMs < it.endEpochMs }

    /** [stat]'s value at [epochMs] in [io.github.sophanitkeo.editingapp.core.model.StatField]'s base units, or null. */
    fun valueAt(stat: StatType, epochMs: Long): Double? = when (stat) {
        StatType.DISTANCE -> distanceAt(epochMs)
        StatType.TIME -> timerSecondsAt(epochMs)
        StatType.PACE -> paceAt(epochMs)
        StatType.SPEED -> speedAt(epochMs)
        StatType.ELEVATION_GAIN -> elevationGainAt(epochMs)
        StatType.HEART_RATE -> heartRateAt(epochMs)
        StatType.POWER -> powerAt(epochMs)
        StatType.CADENCE -> cadenceAt(epochMs)
        StatType.CUSTOM -> null
    }

    /** Whether the activity has values for [stat] at all. */
    fun has(stat: StatType): Boolean = when (stat) {
        StatType.DISTANCE -> hasDistance
        StatType.TIME -> true
        StatType.PACE, StatType.SPEED -> hasSpeed
        StatType.ELEVATION_GAIN -> gains != null
        StatType.HEART_RATE -> hasHeartRate
        StatType.POWER -> hasPower
        StatType.CADENCE -> hasCadence
        StatType.CUSTOM -> false
    }

    /** Meters covered by [epochMs]. */
    fun distanceAt(epochMs: Long): Double? {
        val values = distances ?: return null
        val at = heldWithin(epochMs) ?: return null
        return interpolateFilled(values, at)
    }

    /** Seconds on the timer at [epochMs]: time since the start, pauses left out. */
    fun timerSecondsAt(epochMs: Long): Double? {
        val at = heldWithin(epochMs) ?: return null
        return movingMs(at) / 1000.0
    }

    /**
     * The moment the timer read [timerMs], or null when it never did: past the finish, or below zero. The timer
     * stands still in a pause; the moment it first read that is returned.
     */
    fun momentAtTimer(timerMs: Long): Long? {
        if (timerMs < 0) return null
        var moment = startEpochMs + timerMs
        for (pause in pauses) {
            if (pause.startEpochMs >= moment) break
            moment += pause.endEpochMs - pause.startEpochMs
        }
        return moment.takeIf { it <= endEpochMs }
    }

    /** Meters climbed by [epochMs]. */
    fun elevationGainAt(epochMs: Long): Double? {
        val values = gains ?: return null
        val at = heldWithin(epochMs) ?: return null
        return interpolateFilled(values, at)
    }

    /** Speed around [epochMs] in meters per second, averaged over a few seconds so it doesn't jitter; 0 when paused. */
    fun speedAt(epochMs: Long): Double? {
        if (!covers(epochMs) || !hasSpeed) return null
        if (isPausedAt(epochMs)) return 0.0
        val values = distances ?: return interpolateSparse(speeds, epochMs, MAX_GAP_MS)
        val from = max(startEpochMs, epochMs - SPEED_WINDOW_MS)
        val to = min(endEpochMs, epochMs + SPEED_WINDOW_MS)
        val movingSeconds = (movingMs(to) - movingMs(from)) / 1000.0
        if (movingSeconds < MIN_SPEED_WINDOW_S) return 0.0
        return ((interpolateFilled(values, to) - interpolateFilled(values, from)) / movingSeconds).coerceAtLeast(0.0)
    }

    /** Pace at [epochMs] in seconds per kilometer, or null when standing still. */
    fun paceAt(epochMs: Long): Double? {
        val speed = speedAt(epochMs) ?: return null
        return if (speed < MIN_PACE_SPEED_MPS) null else 1000.0 / speed
    }

    fun heartRateAt(epochMs: Long): Double? =
        if (!covers(epochMs) || !hasHeartRate) null else interpolateSparse(heartRates, epochMs, MAX_GAP_MS)

    /** Power at [epochMs] in watts, averaged over the last [POWER_WINDOW_MS] as cyclists read it; 0 when paused. */
    fun powerAt(epochMs: Long): Double? {
        if (!covers(epochMs) || !hasPower) return null
        if (isPausedAt(epochMs)) return 0.0
        var index = floorIndex(epochMs)
        var sum = 0.0
        var count = 0
        while (index >= 0 && epochMs - times[index] < POWER_WINDOW_MS) {
            val value = powers[index]
            if (!value.isNaN()) {
                sum += value
                count++
            }
            index--
        }
        return if (count > 0) sum / count else interpolateSparse(powers, epochMs, MAX_GAP_MS)
    }

    /** Cadence at [epochMs]; 0 when paused. */
    fun cadenceAt(epochMs: Long): Double? {
        if (!covers(epochMs) || !hasCadence) return null
        if (isPausedAt(epochMs)) return 0.0
        return interpolateSparse(cadences, epochMs, MAX_GAP_MS)
    }

    /** Height at [epochMs] in meters. */
    fun altitudeAt(epochMs: Long): Double? =
        if (!covers(epochMs)) null else interpolateSparse(altitudes, epochMs, MAX_POSITION_GAP_MS)

    /** Where the athlete was at [epochMs], in degrees, or null without a GPS fix then. */
    fun positionAt(epochMs: Long): Pair<Double, Double>? {
        if (!covers(epochMs)) return null
        val index = floorIndex(epochMs)
        val before = findFix(index, -1, epochMs)
        val after = findFix(index + 1, 1, epochMs)
        return when {
            before >= 0 && after >= 0 && times[after] != times[before] -> {
                val fraction = (epochMs - times[before]).toDouble() / (times[after] - times[before])
                Pair(
                    latitudes[before] + (latitudes[after] - latitudes[before]) * fraction,
                    longitudes[before] + (longitudes[after] - longitudes[before]) * fraction,
                )
            }
            before >= 0 -> Pair(latitudes[before], longitudes[before])
            after >= 0 -> Pair(latitudes[after], longitudes[after])
            else -> null
        }
    }

    /** Where the athlete was on [route] at [epochMs], or null. */
    fun routeMarkerAt(epochMs: Long): TrackPoint? {
        val projection = routeProjection ?: return null
        val (latitude, longitude) = positionAt(epochMs) ?: return null
        return projection.project(latitude, longitude)
    }

    /** Where the athlete was on [elevationProfile] at [epochMs], or null. */
    fun profileMarkerAt(epochMs: Long): TrackPoint? {
        val profile = profileScale ?: return null
        if (!covers(epochMs)) return null
        val altitude = altitudeAt(epochMs) ?: return null
        val key = profileKeyAt(epochMs) ?: return null
        return TrackPoint(profile.x(key), profile.y(altitude))
    }

    // ---- Lookups --------------------------------------------------------------------------------

    /** Milliseconds from the start to [epochMs] with the timer running. */
    private fun movingMs(epochMs: Long): Long {
        val at = epochMs.coerceIn(startEpochMs, endEpochMs)
        var paused = 0L
        for (pause in pauses) {
            if (pause.startEpochMs >= at) break
            paused += min(pause.endEpochMs, at) - pause.startEpochMs
        }
        return at - startEpochMs - paused
    }

    /** The index of the last sample at or before [epochMs], or -1. */
    private fun floorIndex(epochMs: Long): Int {
        var low = 0
        var high = times.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (times[mid] <= epochMs) low = mid + 1 else high = mid
        }
        return low - 1
    }

    /** Linear interpolation in a channel with a value at every sample. */
    private fun interpolateFilled(values: DoubleArray, epochMs: Long): Double {
        val index = floorIndex(epochMs)
        if (index < 0) return values[0]
        if (index >= times.size - 1) return values[times.size - 1]
        val t0 = times[index]
        val t1 = times[index + 1]
        if (t1 == t0) return values[index]
        return values[index] + (values[index + 1] - values[index]) * ((epochMs - t0).toDouble() / (t1 - t0))
    }

    /** Linear interpolation between the nearest values on each side within [maxGapMs], in a channel with gaps. */
    private fun interpolateSparse(values: DoubleArray, epochMs: Long, maxGapMs: Long): Double? {
        val index = floorIndex(epochMs)
        var before = -1
        var i = index
        while (i >= 0 && epochMs - times[i] <= maxGapMs) {
            if (!values[i].isNaN()) {
                before = i
                break
            }
            i--
        }
        var after = -1
        i = index + 1
        while (i < times.size && times[i] - epochMs <= maxGapMs) {
            if (!values[i].isNaN()) {
                after = i
                break
            }
            i++
        }
        return when {
            before >= 0 && after >= 0 && times[after] != times[before] ->
                values[before] + (values[after] - values[before]) *
                    ((epochMs - times[before]).toDouble() / (times[after] - times[before]))
            before >= 0 -> values[before]
            after >= 0 -> values[after]
            else -> null
        }
    }

    /** The nearest sample with a GPS fix from [start] in [step]'s direction, within reach of [epochMs], or -1. */
    private fun findFix(start: Int, step: Int, epochMs: Long): Int {
        var i = start
        while (i >= 0 && i < times.size && kotlin.math.abs(times[i] - epochMs) <= MAX_POSITION_GAP_MS) {
            if (!latitudes[i].isNaN() && !longitudes[i].isNaN()) return i
            i += step
        }
        return -1
    }

    // ---- Shapes ---------------------------------------------------------------------------------

    private fun buildRoute(): TrackShape? {
        val projection = routeProjection ?: return null
        val xs = ArrayList<Float>()
        val ys = ArrayList<Float>()
        val pointTimes = ArrayList<Long>()
        for (i in times.indices) {
            if (latitudes[i].isNaN() || longitudes[i].isNaN()) continue
            val point = projection.project(latitudes[i], longitudes[i])
            xs += point.x
            ys += point.y
            pointTimes += times[i]
        }
        return Simplify.shape(xs, ys, pointTimes, projection.aspect, MAX_ROUTE_POINTS)
    }

    /** Scales a profile's distance (or time) and height into its box. */
    private class ProfileScale(val keyStart: Double, val keySpan: Double, val top: Double, val heightSpan: Double) {
        fun x(key: Double): Float = ((key - keyStart) / keySpan).coerceIn(0.0, 1.0).toFloat()

        fun y(altitude: Double): Float = ((top - altitude) / heightSpan).coerceIn(0.0, 1.0).toFloat()
    }

    private val profileScale: ProfileScale? by lazy {
        var low = Double.POSITIVE_INFINITY
        var high = Double.NEGATIVE_INFINITY
        var count = 0
        for (altitude in altitudes) {
            if (altitude.isNaN()) continue
            low = min(low, altitude)
            high = max(high, altitude)
            count++
        }
        if (count < 2) return@lazy null
        val keyStart = profileKey(0)
        val keySpan = profileKey(times.size - 1) - keyStart
        if (keySpan <= 0) return@lazy null
        // A flat course is drawn as a flat line in the middle, not stretched to fill the box.
        val heightSpan = max(high - low, MIN_PROFILE_HEIGHT_M)
        ProfileScale(keyStart, keySpan, (high + low) / 2 + heightSpan / 2, heightSpan)
    }

    /** Distance at sample [index], or seconds on the timer without distance: what the profile is drawn over. */
    private fun profileKey(index: Int): Double = distances?.get(index) ?: (movingMs(times[index]) / 1000.0)

    private fun profileKeyAt(epochMs: Long): Double? =
        if (distances != null) distanceAt(epochMs) else timerSecondsAt(epochMs)

    private fun buildProfile(): TrackShape? {
        val scale = profileScale ?: return null
        val xs = ArrayList<Float>()
        val ys = ArrayList<Float>()
        val pointTimes = ArrayList<Long>()
        for (i in times.indices) {
            if (altitudes[i].isNaN()) continue
            xs += scale.x(profileKey(i))
            ys += scale.y(altitudes[i])
            pointTimes += times[i]
        }
        return Simplify.shape(xs, ys, pointTimes, PROFILE_ASPECT, MAX_PROFILE_POINTS)
    }

    // ---- Summary --------------------------------------------------------------------------------

    private fun completeSummary(session: ActivitySummary?): ActivitySummary {
        val distance = distances?.last()
        val timer = movingMs(endEpochMs) / 1000.0
        val worked = ActivitySummary(
            distanceM = distance,
            timerTimeS = timer,
            elapsedTimeS = durationMs / 1000.0,
            elevationGainM = gains?.last(),
            avgSpeedMps = distance?.let { if (timer > 0) it / timer else null },
            maxSpeedMps = maxValue(speeds),
            avgHeartRate = averageValue(heartRates),
            maxHeartRate = maxValue(heartRates),
            avgPowerW = averageValue(powers),
            maxPowerW = maxValue(powers),
            avgCadence = averageValue(cadences, skipZero = true),
        )
        if (session == null) return worked
        return ActivitySummary(
            distanceM = session.distanceM ?: worked.distanceM,
            timerTimeS = session.timerTimeS ?: worked.timerTimeS,
            elapsedTimeS = session.elapsedTimeS ?: worked.elapsedTimeS,
            elevationGainM = session.elevationGainM ?: worked.elevationGainM,
            avgSpeedMps = session.avgSpeedMps ?: worked.avgSpeedMps,
            maxSpeedMps = session.maxSpeedMps ?: worked.maxSpeedMps,
            avgHeartRate = session.avgHeartRate ?: worked.avgHeartRate,
            maxHeartRate = session.maxHeartRate ?: worked.maxHeartRate,
            avgPowerW = session.avgPowerW ?: worked.avgPowerW,
            maxPowerW = session.maxPowerW ?: worked.maxPowerW,
            avgCadence = session.avgCadence ?: worked.avgCadence,
            calories = session.calories,
        )
    }

    companion object {
        /** How long before the start and after the finish totals so far still show. */
        const val GRACE_MS: Long = 30 * 60 * 1000L

        /** Speed is averaged over this long each side of the moment. */
        const val SPEED_WINDOW_MS: Long = 5_000

        /** Power is averaged over this long up to the moment. */
        const val POWER_WINDOW_MS: Long = 3_000

        /** Values further apart than this aren't joined up: the sensor was off in between. */
        const val MAX_GAP_MS: Long = 20_000

        private const val MAX_POSITION_GAP_MS: Long = 60_000
        private const val MIN_SPEED_WINDOW_S = 0.5

        /** Slower than this (over 33 minutes per kilometer) is standing still: there's no pace to show. */
        private const val MIN_PACE_SPEED_MPS = 0.5

        private const val MIN_PROFILE_HEIGHT_M = 10.0
        private const val PROFILE_ASPECT = 3f
        private const val MAX_ROUTE_POINTS = 600
        private const val MAX_PROFILE_POINTS = 300

        /** Rises smaller than this are taken for sensor noise when adding up the climbing. */
        private const val ELEVATION_THRESHOLD_M = 2.0

        /**
         * Builds a track from [samples] in any order. Pauses are the stretches with the timer stopped. [startEpochMs]
         * and [endEpochMs] default to the first and last sample. [session] holds the watch's own totals, which win
         * over those worked out here: the climbing worked out moment by moment is scaled to match the watch's total.
         */
        fun of(
            samples: List<ActivitySample>,
            sport: Sport = Sport.OTHER,
            name: String? = null,
            pauses: List<ActivityPause> = emptyList(),
            startEpochMs: Long? = null,
            endEpochMs: Long? = null,
            utcOffsetMinutes: Int? = null,
            session: ActivitySummary? = null,
        ): ActivityTrack {
            val sorted = merged(samples)
            if (sorted.isEmpty()) throw ActivityFileException("The activity has no recorded data")
            val start = min(startEpochMs ?: sorted.first().epochMs, sorted.first().epochMs)
            val end = max(endEpochMs ?: sorted.last().epochMs, sorted.last().epochMs)
            val times = LongArray(sorted.size) { sorted[it].epochMs }
            val latitudes = column(sorted) { it.latitude?.takeIf { lat -> lat in -90.0..90.0 } }
            val longitudes = column(sorted) { it.longitude?.takeIf { lon -> lon in -180.0..180.0 } }
            val altitudes = column(sorted) { it.altitudeM }
            val gains = gains(altitudes, session?.elevationGainM)
            return ActivityTrack(
                sport = sport,
                name = name,
                startEpochMs = start,
                endEpochMs = end,
                utcOffsetMinutes = utcOffsetMinutes,
                times = times,
                latitudes = latitudes,
                longitudes = longitudes,
                altitudes = altitudes,
                heartRates = column(sorted) { it.heartRate?.takeIf { hr -> hr > 0 } },
                cadences = column(sorted) { it.cadence?.takeIf { c -> c >= 0 } },
                speeds = column(sorted) { it.speedMps?.takeIf { s -> s >= 0 } },
                powers = column(sorted) { it.powerW?.takeIf { p -> p >= 0 } },
                distances = distances(column(sorted) { it.distanceM?.takeIf { d -> d >= 0 } }, latitudes, longitudes),
                gains = gains,
                pauses = mergedPauses(pauses, start, end),
                sessionSummary = session,
            )
        }

        /** Samples by time; samples at the same moment are joined, the later one's values winning. */
        private fun merged(samples: List<ActivitySample>): List<ActivitySample> {
            val result = ArrayList<ActivitySample>(samples.size)
            for (sample in samples.sortedBy { it.epochMs }) {
                val last = result.lastOrNull()
                if (last != null && last.epochMs == sample.epochMs) {
                    result[result.lastIndex] = ActivitySample(
                        epochMs = sample.epochMs,
                        latitude = sample.latitude ?: last.latitude,
                        longitude = sample.longitude ?: last.longitude,
                        altitudeM = sample.altitudeM ?: last.altitudeM,
                        heartRate = sample.heartRate ?: last.heartRate,
                        cadence = sample.cadence ?: last.cadence,
                        distanceM = sample.distanceM ?: last.distanceM,
                        speedMps = sample.speedMps ?: last.speedMps,
                        powerW = sample.powerW ?: last.powerW,
                    )
                } else {
                    result += sample
                }
            }
            return result
        }

        private inline fun column(samples: List<ActivitySample>, value: (ActivitySample) -> Double?): DoubleArray =
            DoubleArray(samples.size) { value(samples[it])?.takeIf { v -> v.isFinite() } ?: Double.NaN }

        /**
         * Distance so far at every sample: the watch's, with gaps filled in, or else added up from the GPS route.
         * Never goes down.
         */
        private fun distances(recorded: DoubleArray, latitudes: DoubleArray, longitudes: DoubleArray): DoubleArray? {
            val known = recorded.indices.filter { !recorded[it].isNaN() }
            val values = if (known.isNotEmpty()) {
                fillGaps(recorded, known)
            } else {
                gpsDistances(latitudes, longitudes) ?: return null
            }
            for (i in 1 until values.size) values[i] = max(values[i], values[i - 1])
            return values
        }

        /** [values] with the gaps between [known] indices joined by straight lines and the ends held. */
        private fun fillGaps(values: DoubleArray, known: List<Int>): DoubleArray {
            val result = values.copyOf()
            for (i in 0 until known.first()) result[i] = values[known.first()]
            for (i in known.last() + 1 until result.size) result[i] = values[known.last()]
            for (k in 0 until known.size - 1) {
                val a = known[k]
                val b = known[k + 1]
                for (i in a + 1 until b) result[i] = values[a] + (values[b] - values[a]) * (i - a) / (b - a)
            }
            return result
        }

        private fun gpsDistances(latitudes: DoubleArray, longitudes: DoubleArray): DoubleArray? {
            val fixes = latitudes.indices.filter { !latitudes[it].isNaN() && !longitudes[it].isNaN() }
            if (fixes.size < 2) return null
            val result = DoubleArray(latitudes.size) { Double.NaN }
            var total = 0.0
            result[fixes.first()] = 0.0
            for (k in 1 until fixes.size) {
                val a = fixes[k - 1]
                val b = fixes[k]
                total += Geo.distanceM(latitudes[a], longitudes[a], latitudes[b], longitudes[b])
                result[b] = total
            }
            // Before the first fix, nothing was covered yet.
            for (i in 0 until fixes.first()) result[i] = 0.0
            return fillGaps(result, fixes)
        }

        /** Climbing so far at every sample, ignoring wobbles under the threshold, scaled to [total] when known. */
        private fun gains(altitudes: DoubleArray, total: Double?): DoubleArray? {
            if (altitudes.count { !it.isNaN() } < 2) return null
            val result = DoubleArray(altitudes.size)
            var reference = Double.NaN
            var gained = 0.0
            for (i in altitudes.indices) {
                val altitude = altitudes[i]
                if (!altitude.isNaN()) {
                    when {
                        reference.isNaN() -> reference = altitude
                        altitude - reference >= ELEVATION_THRESHOLD_M -> {
                            gained += altitude - reference
                            reference = altitude
                        }
                        reference - altitude >= ELEVATION_THRESHOLD_M -> reference = altitude
                    }
                }
                result[i] = gained
            }
            if (total != null && total >= 0 && gained > 0) {
                val factor = total / gained
                for (i in result.indices) result[i] *= factor
            }
            return result
        }

        /** Pauses in order, overlapping ones joined, clipped to the recording. */
        private fun mergedPauses(pauses: List<ActivityPause>, start: Long, end: Long): List<ActivityPause> {
            val result = ArrayList<ActivityPause>()
            for (pause in pauses.sortedBy { it.startEpochMs }) {
                val from = max(pause.startEpochMs, start)
                val to = min(pause.endEpochMs, end)
                if (to <= from) continue
                val last = result.lastOrNull()
                if (last != null && from <= last.endEpochMs) {
                    result[result.lastIndex] = last.copy(endEpochMs = max(last.endEpochMs, to))
                } else {
                    result += ActivityPause(from, to)
                }
            }
            return result
        }

        private fun maxValue(values: DoubleArray): Double? = values.filter { !it.isNaN() }.maxOrNull()

        private fun averageValue(values: DoubleArray, skipZero: Boolean = false): Double? {
            val valid = values.filter { !it.isNaN() && (!skipZero || it > 0) }
            return if (valid.isEmpty()) null else valid.average()
        }
    }
}

/** Puts GPS positions on a flat map, north up, scaled into a box around the route. */
private class RouteProjection(
    private val cosLatitude: Double,
    private val centerX: Double,
    private val centerY: Double,
    private val width: Double,
    private val height: Double,
) {
    val aspect: Float get() = (width / height).toFloat()

    fun project(latitude: Double, longitude: Double): TrackPoint = TrackPoint(
        x = ((longitude * cosLatitude * Geo.METERS_PER_DEGREE - centerX) / width + 0.5).toFloat(),
        y = ((centerY - latitude * Geo.METERS_PER_DEGREE) / height + 0.5).toFloat(),
    )

    companion object {
        /** A route that stays within this many meters is no route to draw: the watch stood still. */
        private const val MIN_ROUTE_SIZE_M = 20.0

        /** A box is never more than this many times longer than it is wide, so a straight route still has room. */
        private const val MAX_ASPECT = 4.0

        fun of(latitudes: DoubleArray, longitudes: DoubleArray): RouteProjection? {
            var minLat = Double.POSITIVE_INFINITY
            var maxLat = Double.NEGATIVE_INFINITY
            var minLon = Double.POSITIVE_INFINITY
            var maxLon = Double.NEGATIVE_INFINITY
            var count = 0
            for (i in latitudes.indices) {
                val lat = latitudes[i]
                val lon = longitudes[i]
                if (lat.isNaN() || lon.isNaN()) continue
                minLat = min(minLat, lat)
                maxLat = max(maxLat, lat)
                minLon = min(minLon, lon)
                maxLon = max(maxLon, lon)
                count++
            }
            if (count < 2) return null
            val cosLatitude = cos(Math.toRadians((minLat + maxLat) / 2))
            val spanX = (maxLon - minLon) * cosLatitude * Geo.METERS_PER_DEGREE
            val spanY = (maxLat - minLat) * Geo.METERS_PER_DEGREE
            val size = max(spanX, spanY)
            if (size < MIN_ROUTE_SIZE_M) return null
            return RouteProjection(
                cosLatitude = cosLatitude,
                centerX = (minLon + maxLon) / 2 * cosLatitude * Geo.METERS_PER_DEGREE,
                centerY = (minLat + maxLat) / 2 * Geo.METERS_PER_DEGREE,
                width = max(spanX, size / MAX_ASPECT),
                height = max(spanY, size / MAX_ASPECT),
            )
        }
    }
}

internal object Geo {
    const val METERS_PER_DEGREE: Double = 111_320.0
    private const val EARTH_RADIUS_M = 6_371_000.0

    /** The great-circle distance between two positions in degrees. */
    fun distanceM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = kotlin.math.sin(dLat / 2).let { it * it } +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * kotlin.math.sin(dLon / 2).let { it * it }
        return 2 * EARTH_RADIUS_M * kotlin.math.asin(kotlin.math.sqrt(a.coerceIn(0.0, 1.0)))
    }
}

/** Thins a line out to the points that shape it (Ramer–Douglas–Peucker), so drawing it stays cheap. */
internal object Simplify {

    /** At most this many points go into the thinning proper, which can take long on a great many. */
    private const val MAX_INPUT_POINTS = 4000

    fun shape(xs: List<Float>, ys: List<Float>, times: List<Long>, aspect: Float, maxPoints: Int): TrackShape? {
        if (xs.size < 2) return null
        val spaced = spacedOut(xs, ys, aspect)
        val sx = spaced.map { xs[it] }
        val sy = spaced.map { ys[it] }
        var tolerance = 0.001f
        var kept = keep(sx, sy, aspect, tolerance)
        while (kept.count { it } > maxPoints) {
            tolerance *= 2
            kept = keep(sx, sy, aspect, tolerance)
        }
        val indices = kept.indices.filter { kept[it] }.map { spaced[it] }
        val points = FloatArray(indices.size * 2)
        indices.forEachIndexed { k, i ->
            points[k * 2] = xs[i]
            points[k * 2 + 1] = ys[i]
        }
        return TrackShape(points, LongArray(indices.size) { times[indices[it]] }, aspect)
    }

    /**
     * The indices of points at least a set step apart along the line, the ends always included: no more than about
     * [MAX_INPUT_POINTS] of them, however long the recording.
     */
    private fun spacedOut(xs: List<Float>, ys: List<Float>, aspect: Float): List<Int> {
        if (xs.size <= MAX_INPUT_POINTS) return xs.indices.toList()
        var length = 0f
        for (i in 1 until xs.size) length += distance(xs[i - 1] * aspect, ys[i - 1], xs[i] * aspect, ys[i])
        val step = length / MAX_INPUT_POINTS
        val result = arrayListOf(0)
        var last = 0
        for (i in 1 until xs.size - 1) {
            if (distance(xs[last] * aspect, ys[last], xs[i] * aspect, ys[i]) >= step) {
                result += i
                last = i
            }
        }
        result += xs.lastIndex
        return result
    }

    private fun distance(ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax
        val dy = by - ay
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }

    /**
     * Which points to keep so the line stays within [tolerance] of the original, measured as a fraction of the box's
     * height (x is stretched by [aspect] first so both axes count the same).
     */
    private fun keep(xs: List<Float>, ys: List<Float>, aspect: Float, tolerance: Float): BooleanArray {
        val kept = BooleanArray(xs.size)
        kept[0] = true
        kept[xs.lastIndex] = true
        val stack = ArrayDeque<Pair<Int, Int>>()
        stack.addLast(0 to xs.lastIndex)
        while (stack.isNotEmpty()) {
            val (first, last) = stack.removeLast()
            if (last - first < 2) continue
            var farthest = -1
            var farthestDistance = tolerance
            for (i in first + 1 until last) {
                val distance = distanceToSegment(
                    xs[i] * aspect, ys[i],
                    xs[first] * aspect, ys[first],
                    xs[last] * aspect, ys[last],
                )
                if (distance > farthestDistance) {
                    farthest = i
                    farthestDistance = distance
                }
            }
            if (farthest >= 0) {
                kept[farthest] = true
                stack.addLast(first to farthest)
                stack.addLast(farthest to last)
            }
        }
        return kept
    }

    private fun distanceToSegment(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax
        val dy = by - ay
        val lengthSquared = dx * dx + dy * dy
        val t = if (lengthSquared == 0f) 0f else (((px - ax) * dx + (py - ay) * dy) / lengthSquared).coerceIn(0f, 1f)
        val cx = ax + t * dx - px
        val cy = ay + t * dy - py
        return kotlin.math.sqrt(cx * cx + cy * cy)
    }
}
