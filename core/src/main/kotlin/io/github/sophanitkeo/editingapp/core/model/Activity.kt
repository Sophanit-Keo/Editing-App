package io.github.sophanitkeo.editingapp.core.model

import kotlinx.serialization.Serializable

/** Where an activity came from. */
@Serializable
enum class ActivitySource {
    /** Downloaded from Garmin Connect. */
    GARMIN_CONNECT,

    /** Read from an activity file on the phone. */
    FILE,
}

/**
 * An activity's totals, as the watch worked them out. Values are in the base units of [StatField]: meters, seconds,
 * meters per second, beats, watts and per minute. Null when the activity doesn't have that value.
 */
@Serializable
data class ActivitySummary(
    val distanceM: Double? = null,
    /** Time with the timer running: pauses don't count. */
    val timerTimeS: Double? = null,
    /** Time from start to finish, pauses included. */
    val elapsedTimeS: Double? = null,
    val elevationGainM: Double? = null,
    val avgSpeedMps: Double? = null,
    val maxSpeedMps: Double? = null,
    val avgHeartRate: Double? = null,
    val maxHeartRate: Double? = null,
    val avgPowerW: Double? = null,
    val maxPowerW: Double? = null,
    /** Steps per minute on foot, pedal turns per minute on a bike. */
    val avgCadence: Double? = null,
    val calories: Double? = null,
)

/**
 * A watch activity linked to a project, whose data can show over the footage: totals, values that change as the video
 * plays, and the route.
 *
 * The activity itself is a file in the project's folder, `activity/<file>`. Footage finds its moment in the activity by
 * its recording time plus [offsetMs], or by a time set by hand for the file ([anchorsMs]), as the race clock does.
 */
@Serializable
data class ActivityLink(
    /** The activity's file name in the project's `activity` folder. */
    val file: String,
    val name: String = "",
    val source: ActivitySource = ActivitySource.GARMIN_CONNECT,
    /** Garmin Connect's ID for the activity, when it came from there. */
    val garminActivityId: Long? = null,
    val sport: Sport = Sport.OTHER,
    /** First and last moment of the activity's recording. */
    val startEpochMs: Long,
    val endEpochMs: Long,
    /** The activity's clock against UTC where it was recorded, in minutes, when the file says. */
    val utcOffsetMinutes: Int? = null,
    val summary: ActivitySummary = ActivitySummary(),
    /** Whether the activity has a GPS route to draw. */
    val hasRoute: Boolean = false,
    /** Whether the activity has heights for an elevation profile. */
    val hasElevation: Boolean = false,
    /**
     * Added to recording times to find the matching moment of the activity: when a camera's clock is behind the
     * watch's, a positive offset.
     */
    val offsetMs: Long = 0,
    /** Manual settings, keyed by media URI: the activity's time (epoch ms) at the very start of that file. */
    val anchorsMs: Map<String, Long> = emptyMap(),
) {
    val durationMs: Long get() = endEpochMs - startEpochMs

    /** Whether [epochMs] falls within the recording. */
    fun covers(epochMs: Long): Boolean = epochMs in startEpochMs..endEpochMs
}
