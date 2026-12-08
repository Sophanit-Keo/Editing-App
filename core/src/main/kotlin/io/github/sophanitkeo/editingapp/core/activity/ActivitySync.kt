package io.github.sophanitkeo.editingapp.core.activity

import io.github.sophanitkeo.editingapp.core.model.ActivityLink
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.Time
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.timeline.TimelineMath
import kotlin.math.max
import kotlin.math.min

/**
 * Lines footage up with a watch activity, like the race clock does with a race:
 *
 * `activity time = anchor + position in the source file`
 *
 * where the anchor (the activity's time at the very start of the file) is set by hand for that file, or is the file's
 * recording time plus the link's offset. Phones and watches both keep good time, so the offset is usually zero; a
 * camera set to the wrong time or time zone needs one. Because it follows the source, the data slows down in slow
 * motion, goes back for a replay and stops on a freeze frame, with the footage.
 */
object ActivitySync {

    /** The activity's time (Unix ms) of the footage at [timelineUs], or null when that footage's time isn't known. */
    fun momentAt(project: VideoProject, link: ActivityLink, timelineUs: Long): Long? {
        val moment = sourceMomentAt(project, timelineUs) ?: return null
        return anchorMs(link, moment.uri, moment.recordedAtEpochMs)?.plus(moment.sourceUs / Time.US_PER_MS)
    }

    /** The activity's time at the very start of a media file, or null if unknown. Manual settings win. */
    fun anchorMs(link: ActivityLink, uri: String, recordedAtEpochMs: Long?): Long? =
        link.anchorsMs[uri] ?: recordedAtEpochMs?.plus(link.offsetMs)

    /** The activity's time when [project]'s photo was taken, or null when that isn't known. */
    fun photoMoment(project: PhotoProject, link: ActivityLink): Long? =
        anchorMs(link, project.sourceUri, project.takenAtEpochMs)

    /**
     * Returns [link] changed so the footage at [timelineUs] shows the activity at [activityEpochMs], or null if no
     * footage plays then. The setting applies to every clip cut from the file playing there. When that file has a
     * recording time, the offset is worked out from it too, so other footage with a recording time (usually: filmed
     * on the same phone) follows, unless it was set by hand itself.
     */
    fun calibrateAt(project: VideoProject, link: ActivityLink, timelineUs: Long, activityEpochMs: Long): ActivityLink? {
        val moment = sourceMomentAt(project, timelineUs) ?: return null
        val sourceMs = moment.sourceUs / Time.US_PER_MS
        val anchored = link.copy(anchorsMs = link.anchorsMs + (moment.uri to activityEpochMs - sourceMs))
        val recorded = moment.recordedAtEpochMs ?: return anchored
        return anchored.copy(offsetMs = activityEpochMs - sourceMs - recorded)
    }

    /** Returns [link] changed so [project]'s photo shows the activity at [activityEpochMs]. */
    fun calibratePhoto(project: PhotoProject, link: ActivityLink, activityEpochMs: Long): ActivityLink {
        val anchored = link.copy(anchorsMs = link.anchorsMs + (project.sourceUri to activityEpochMs))
        val taken = project.takenAtEpochMs ?: return anchored
        return anchored.copy(offsetMs = activityEpochMs - taken)
    }

    /**
     * Returns [link] with all footage lined up [deltaMs] later in the activity, for nudging the sync by hand: the data
     * shown with each frame is that much later.
     */
    fun shift(link: ActivityLink, deltaMs: Long): ActivityLink =
        link.copy(offsetMs = link.offsetMs + deltaMs, anchorsMs = link.anchorsMs.mapValues { it.value + deltaMs })

    /** Returns [link] with its manual settings and offset cleared: footage goes by its recording time again. */
    fun reset(link: ActivityLink): ActivityLink = link.copy(offsetMs = 0, anchorsMs = emptyMap())

    /** Returns [link] with the manual setting for [oldUri] moved to [newUri], unless [newUri] has its own. */
    fun relink(link: ActivityLink, oldUri: String, newUri: String): ActivityLink {
        val anchor = link.anchorsMs[oldUri] ?: return link
        val moved = if (newUri in link.anchorsMs) link.anchorsMs - oldUri else link.anchorsMs - oldUri + (newUri to anchor)
        return link.copy(anchorsMs = moved)
    }

    /** How much of [project]'s footage, in milliseconds of source, falls within the activity as [link] lines it up. */
    fun overlapMs(project: VideoProject, link: ActivityLink): Long = spans(project).sumOf { span ->
        val anchor = anchorMs(link, span.uri, span.recordedAtEpochMs) ?: return@sumOf 0L
        overlap(anchor + span.fromMs, anchor + span.toMs, link.startEpochMs, link.endEpochMs)
    }

    /** Whether the photo's moment falls within the activity. */
    fun photoOverlaps(project: PhotoProject, link: ActivityLink): Boolean =
        photoMoment(project, link)?.let { link.covers(it) } == true

    /**
     * An offset that puts footage within the activity when, as [link] stands, none is: the camera's clock was set to
     * another time zone, so whole or half hours off. Tries the activity's own time zone first, then every half hour
     * up to 14 hours either way, and returns the one with the most footage inside, the smallest on a tie. Null when
     * footage already lines up, or no offset helps.
     */
    fun suggestOffsetMs(project: VideoProject, link: ActivityLink): Long? {
        if (overlapMs(project, link) > 0) return null
        if (spans(project).none { it.recordedAtEpochMs != null && it.uri !in link.anchorsMs }) return null
        return bestOffset(link) { offset -> overlapMs(project, link.copy(offsetMs = offset)) }
    }

    /** Like [suggestOffsetMs], for a photo. */
    fun suggestPhotoOffsetMs(project: PhotoProject, link: ActivityLink): Long? {
        if (project.takenAtEpochMs == null || project.sourceUri in link.anchorsMs || photoOverlaps(project, link)) return null
        return bestOffset(link) { offset -> if (photoOverlaps(project, link.copy(offsetMs = offset))) 1L else 0L }
    }

    /**
     * When [project]'s footage was filmed, as far as its files say: a range of Unix ms per clip with a recording time,
     * lined up as [link] lines it up when there is one.
     */
    fun filmedSpans(project: VideoProject, link: ActivityLink? = null): List<LongRange> = spans(project).mapNotNull { span ->
        val anchor = if (link != null) anchorMs(link, span.uri, span.recordedAtEpochMs) else span.recordedAtEpochMs
        anchor?.let { (it + span.fromMs)..(it + span.toMs) }
    }

    /** When [project]'s photo was taken, as a range of one moment, or nothing when that isn't known. */
    fun filmedSpans(project: PhotoProject, link: ActivityLink? = null): List<LongRange> {
        val moment = if (link != null) photoMoment(project, link) else project.takenAtEpochMs
        return listOfNotNull(moment?.let { it..it })
    }

    private const val HALF_HOUR_MS: Long = 30 * 60 * 1000L
    private const val MAX_ZONE_HALF_HOURS = 28

    private inline fun bestOffset(link: ActivityLink, score: (Long) -> Long): Long? {
        // A camera set to local time but writing it down as UTC is off by the time zone: the likeliest, so tried first.
        val zone = link.utcOffsetMinutes?.let { -it * 60_000L }
        val candidates = buildList {
            zone?.let { add(it) }
            for (k in 1..MAX_ZONE_HALF_HOURS) {
                add(k * HALF_HOUR_MS)
                add(-k * HALF_HOUR_MS)
            }
        }.distinct()
        var best: Long? = null
        var bestScore = 0L
        for (offset in candidates) {
            val value = score(offset)
            if (value > bestScore) {
                best = offset
                bestScore = value
            }
        }
        return best
    }

    private fun overlap(from: Long, to: Long, start: Long, end: Long): Long = max(0L, min(to, end) - max(from, start))

    /** A piece of a media file the project plays, in milliseconds of source. */
    private data class Span(val uri: String, val recordedAtEpochMs: Long?, val fromMs: Long, val toMs: Long)

    private fun spans(project: VideoProject): List<Span> = project.clips.map { clip ->
        val frozen = clip.frozenFrom
        when {
            frozen != null -> {
                val at = frozen.sourceUs / Time.US_PER_MS
                Span(frozen.uri, frozen.recordedAtEpochMs, at, at + 1)
            }
            clip.isImage -> Span(clip.uri, clip.recordedAtEpochMs, 0, 1)
            else -> Span(clip.uri, clip.recordedAtEpochMs, clip.trimStartUs / Time.US_PER_MS, clip.trimEndUs / Time.US_PER_MS)
        }
    }

    private data class SourceMoment(val uri: String, val sourceUs: Long, val recordedAtEpochMs: Long?)

    /** The file and moment of it on screen at [timelineUs]; a photo's moment is when it was taken. */
    private fun sourceMomentAt(project: VideoProject, timelineUs: Long): SourceMoment? {
        val location = TimelineMath.locate(project.clips, timelineUs) ?: return null
        val clip = location.clip
        val frozen = clip.frozenFrom
        return when {
            frozen != null -> SourceMoment(frozen.uri, frozen.sourceUs, frozen.recordedAtEpochMs)
            clip.isImage -> SourceMoment(clip.uri, 0, clip.recordedAtEpochMs)
            else -> SourceMoment(clip.uri, location.sourceUs, clip.recordedAtEpochMs)
        }
    }
}
