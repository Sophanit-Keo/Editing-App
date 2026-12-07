package io.github.sophanitkeo.editingapp.core.sports

import io.github.sophanitkeo.editingapp.core.model.ClockFormat
import io.github.sophanitkeo.editingapp.core.model.RaceClockConfig
import io.github.sophanitkeo.editingapp.core.model.Time
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.timeline.TimelineMath

/**
 * The race clock shows real race time for whatever footage is on screen:
 *
 * `race time = anchor + position in the source file`
 *
 * where the anchor (race time at the start of the file) is either set by hand, or derived from the
 * file's recording time minus the race start ("gun") time. Because it follows the source, the clock
 * runs slower during slow motion, jumps back for a replay and stops on a freeze frame, just like
 * the real moment it shows.
 */
object RaceClock {

    /** Race time at [timelineUs], or null when the footage there has no known race time. */
    fun raceTimeUsAt(project: VideoProject, config: RaceClockConfig, timelineUs: Long): Long? {
        val moment = sourceMomentAt(project, timelineUs) ?: return null
        val anchor = anchorUs(config, moment.uri, moment.recordedAtEpochMs) ?: return null
        return anchor + moment.sourceUs
    }

    /** Race time at the very start of a media file, or null if unknown. Manual anchors win. */
    fun anchorUs(config: RaceClockConfig, uri: String, recordedAtEpochMs: Long?): Long? {
        config.anchorsUs[uri]?.let { return it }
        val gun = config.gunTimeEpochMs ?: return null
        val recorded = recordedAtEpochMs ?: return null
        return (recorded - gun) * Time.US_PER_MS
    }

    /**
     * Returns [config] changed so the clock reads [raceTimeUs] at [timelineUs], or null if there is
     * no video at that moment. The setting applies to every clip cut from the same file.
     */
    fun setClockAt(project: VideoProject, config: RaceClockConfig, timelineUs: Long, raceTimeUs: Long): RaceClockConfig? {
        val moment = sourceMomentAt(project, timelineUs) ?: return null
        return config.copy(anchorsUs = config.anchorsUs + (moment.uri to raceTimeUs - moment.sourceUs))
    }

    /**
     * Returns [config] changed so the clock reads [raceTimeUs] at [timelineUs], or null if there is no video at that
     * moment. The setting applies to every clip cut from the file playing there. When that file has a recording
     * time, the race's start time is worked out from it too, so other clips with a recording time (usually: filmed
     * on the same phone) follow, unless they were set by hand themselves.
     */
    fun calibrateAt(project: VideoProject, config: RaceClockConfig, timelineUs: Long, raceTimeUs: Long): RaceClockConfig? {
        val moment = sourceMomentAt(project, timelineUs) ?: return null
        val anchored = config.copy(anchorsUs = config.anchorsUs + (moment.uri to raceTimeUs - moment.sourceUs))
        val recorded = moment.recordedAtEpochMs ?: return anchored
        // race time = recording start + position - gun time, so gun time = recording start + position - race time.
        return anchored.copy(gunTimeEpochMs = recorded + Math.floorDiv(moment.sourceUs - raceTimeUs, Time.US_PER_MS))
    }

    /** Formats a race time. Times before the start show as zero. */
    fun format(raceTimeUs: Long, format: ClockFormat): String {
        val tenths = raceTimeUs.coerceAtLeast(0) / 100_000
        return when (format) {
            ClockFormat.AUTO -> DurationFormat.formatTenths(tenths)
            ClockFormat.H_MM_SS -> DurationFormat.formatTenths(tenths, forceHours = true)
            ClockFormat.M_SS -> DurationFormat.formatTenthsAsMinutes(tenths)
            ClockFormat.WITH_TENTHS -> DurationFormat.formatTenths(tenths, showTenths = true)
        }
    }

    private data class SourceMoment(val uri: String, val sourceUs: Long, val recordedAtEpochMs: Long?)

    private fun sourceMomentAt(project: VideoProject, timelineUs: Long): SourceMoment? {
        val location = TimelineMath.locate(project.clips, timelineUs) ?: return null
        val clip = location.clip
        val frozen = clip.frozenFrom
        return when {
            frozen != null -> SourceMoment(frozen.uri, frozen.sourceUs, frozen.recordedAtEpochMs)
            clip.isImage -> null
            else -> SourceMoment(clip.uri, location.sourceUs, clip.recordedAtEpochMs)
        }
    }
}

/** Stopwatch-style time formatting. Truncates rather than rounds, like a real clock. */
object DurationFormat {

    /** `M:SS` below an hour, otherwise `H:MM:SS`; optionally with tenths (`M:SS.t`). */
    fun formatTenths(totalTenths: Long, showTenths: Boolean = false, forceHours: Boolean = false): String {
        val tenths = totalTenths.coerceAtLeast(0)
        val totalSeconds = tenths / 10
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        val base = if (hours > 0 || forceHours) {
            "$hours:${pad2(minutes)}:${pad2(seconds)}"
        } else {
            "$minutes:${pad2(seconds)}"
        }
        return if (showTenths) "$base.${tenths % 10}" else base
    }

    /** Total minutes and seconds, for example `83:45`. */
    fun formatTenthsAsMinutes(totalTenths: Long, showTenths: Boolean = false): String {
        val tenths = totalTenths.coerceAtLeast(0)
        val totalSeconds = tenths / 10
        val base = "${totalSeconds / 60}:${pad2(totalSeconds % 60)}"
        return if (showTenths) "$base.${tenths % 10}" else base
    }

    fun formatSeconds(seconds: Double, showTenths: Boolean = false, forceHours: Boolean = false): String =
        formatTenths(toTenths(seconds), showTenths, forceHours)

    fun formatUs(us: Long, showTenths: Boolean = false, forceHours: Boolean = false): String =
        formatTenths(us.coerceAtLeast(0) / 100_000, showTenths, forceHours)

    /** Tenths of a second, truncated. The small epsilon absorbs float error such as 1.3 * 10 = 12.999…. */
    private fun toTenths(seconds: Double): Long =
        if (seconds.isNaN() || seconds <= 0.0) 0 else kotlin.math.floor(seconds * 10 + 1e-6).toLong()

    private fun pad2(value: Long): String = value.toString().padStart(2, '0')
}
