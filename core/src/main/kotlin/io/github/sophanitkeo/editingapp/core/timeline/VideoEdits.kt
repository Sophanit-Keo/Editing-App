package io.github.sophanitkeo.editingapp.core.timeline

import io.github.sophanitkeo.editingapp.core.activity.ActivitySync
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.BadgeOverlay
import io.github.sophanitkeo.editingapp.core.model.CanvasSpec
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.ClipTime
import io.github.sophanitkeo.editingapp.core.model.FrozenFrame
import io.github.sophanitkeo.editingapp.core.model.ImageOverlay
import io.github.sophanitkeo.editingapp.core.model.Look
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.MediaKind
import io.github.sophanitkeo.editingapp.core.model.MediaOverlay
import io.github.sophanitkeo.editingapp.core.model.MusicTrack
import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.model.Player
import io.github.sophanitkeo.editingapp.core.model.RaceClockOverlay
import io.github.sophanitkeo.editingapp.core.model.RouteOverlay
import io.github.sophanitkeo.editingapp.core.model.RouteStickerOverlay
import io.github.sophanitkeo.editingapp.core.model.ScoreEvent
import io.github.sophanitkeo.editingapp.core.model.ScoreboardOverlay
import io.github.sophanitkeo.editingapp.core.model.StatsOverlay
import io.github.sophanitkeo.editingapp.core.model.StickerOverlay
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.Transition
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.render.ClipMotion
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Every edit to a [VideoProject], as a pure function that returns the updated project.
 *
 * Edits that can't be applied (unknown ID, a split too close to a clip edge, and so on) return the
 * project unchanged, so callers can compare with `==` to see whether anything happened.
 * Functions that create clips or events take the new IDs as parameters, which keeps them
 * deterministic and lets the caller select the new item.
 */
object VideoEdits {
    /** Shortest a clip may be on the timeline. */
    const val MIN_CLIP_DURATION_US: Long = 100_000L
    const val MIN_SPEED: Float = 0.1f
    const val MAX_SPEED: Float = 4f
    const val MAX_IMAGE_DURATION_US: Long = 60_000_000L
    const val MIN_OVERLAY_DURATION_US: Long = 100_000L
    const val DEFAULT_OVERLAY_DURATION_US: Long = 3_000_000L

    /** How far an overlay's copy is put from it, as a fraction of the canvas height: about a line of new text. */
    const val COPY_DISTANCE: Float = 0.08f
    const val DEFAULT_REPLAY_LENGTH_US: Long = 3_000_000L
    const val DEFAULT_REPLAY_SPEED: Float = 0.5f
    const val DEFAULT_FREEZE_DURATION_US: Long = 2_000_000L

    // ---- Clips ----------------------------------------------------------------------------------

    fun addClips(project: VideoProject, clips: List<Clip>, index: Int = project.clips.size): VideoProject {
        if (clips.isEmpty()) return project
        val at = index.coerceIn(0, project.clips.size)
        return project.copy(clips = project.clips.toMutableList().apply { addAll(at, clips) }).withoutTrailingTransition()
    }

    /**
     * Removes a clip together with the score events recorded in it, and its transition into the next clip. The
     * transition into it from the clip before now leads into the clip after it.
     */
    fun removeClip(project: VideoProject, clipId: String): VideoProject {
        if (project.clips.none { it.id == clipId }) return project
        return clampOverlays(
            project.copy(
                clips = project.clips.filterNot { it.id == clipId },
                scoreEvents = project.scoreEvents.filterNot { it.at.clipId == clipId },
            ).withoutTrailingTransition(),
        )
    }

    /**
     * Inserts a copy right after the clip, transition and all. Score events are not copied, so points aren't counted
     * twice.
     */
    fun duplicateClip(project: VideoProject, clipId: String, newId: String): VideoProject {
        val index = project.indexOfClip(clipId)
        if (index < 0) return project
        val copy = project.clips[index].copy(id = newId)
        return project.copy(clips = project.clips.toMutableList().apply { add(index + 1, copy) })
    }

    fun moveClip(project: VideoProject, fromIndex: Int, toIndex: Int): VideoProject {
        if (fromIndex !in project.clips.indices) return project
        val target = toIndex.coerceIn(0, project.clips.lastIndex)
        if (target == fromIndex) return project
        val clips = project.clips.toMutableList()
        clips.add(target, clips.removeAt(fromIndex))
        // A clip takes its transition along, except to the end of the timeline, where there's nothing to hand over to.
        return project.copy(clips = clips).withoutTrailingTransition()
    }

    /**
     * Sets the used part of a video's source, or how long an image is shown (only the length
     * `endUs - startUs` matters for images). Values are clamped to the source and to a minimum length.
     */
    fun trimClip(project: VideoProject, clipId: String, startUs: Long, endUs: Long): VideoProject {
        val clip = project.clip(clipId) ?: return project
        val trimmed = if (clip.isImage) {
            clip.copy(trimStartUs = 0, trimEndUs = (endUs - startUs).coerceIn(MIN_CLIP_DURATION_US, MAX_IMAGE_DURATION_US))
        } else {
            val minLength = minSourceLengthUs(fastestSpeed(clip))
            if (clip.sourceDurationUs < minLength) return project
            val start = startUs.coerceIn(0, clip.sourceDurationUs - minLength)
            val end = endUs.coerceIn(start + minLength, clip.sourceDurationUs)
            clip.copy(trimStartUs = start, trimEndUs = end)
        }
        return clampOverlays(project.replaceClip(trimmed))
    }

    /**
     * Points every clip that plays [oldUri] at the file [file] stands for instead, such as the same video picked
     * again after it was moved: [file] is a clip of the new file as it would be added. Trims stay where they were
     * as far as the new file's length allows, and so does everything else about the clips. Freeze frames taken from
     * the old file and the race clock's and watch activity's settings for it follow too.
     *
     * Only clips of the same kind as [file] change: a video can't stand in for a photo.
     */
    fun relink(project: VideoProject, oldUri: String, file: Clip): VideoProject {
        if (file.uri == oldUri || (!file.isImage && file.sourceDurationUs <= 0)) return project
        if (project.clips.none { it.uri == oldUri && it.kind == file.kind }) return project
        val clips = project.clips.map { clip ->
            val frozenFrom = clip.frozenFrom
            when {
                clip.uri == oldUri && clip.kind == file.kind -> relinked(clip, file)
                frozenFrom?.uri == oldUri -> clip.copy(frozenFrom = frozenFrom.copy(uri = file.uri))
                else -> clip
            }
        }
        val overlays = project.overlays.map { overlay ->
            if (overlay !is RaceClockOverlay) return@map overlay
            val anchors = overlay.clock.anchorsUs
            val anchor = anchors[oldUri] ?: return@map overlay
            // A setting the new file already has wins.
            val moved = if (file.uri in anchors) anchors - oldUri else anchors - oldUri + (file.uri to anchor)
            overlay.copy(clock = overlay.clock.copy(anchorsUs = moved))
        }
        val activity = project.activity?.let { ActivitySync.relink(it, oldUri, file.uri) }
        return clampOverlays(project.copy(clips = clips, overlays = overlays, activity = activity))
    }

    /** True when [splitAt] would split the clip at [timelineUs] (it's not too close to an edge). */
    fun canSplitAt(project: VideoProject, timelineUs: Long): Boolean {
        val location = TimelineMath.locate(project.clips, timelineUs) ?: return false
        return isSplittable(location)
    }

    /**
     * Splits the clip under [timelineUs] in two, with a plain cut between them. The second part gets [newId], and
     * the clip's transition into the next clip.
     */
    fun splitAt(project: VideoProject, timelineUs: Long, newId: String): VideoProject {
        val location = TimelineMath.locate(project.clips, timelineUs) ?: return project
        if (!isSplittable(location)) return project
        return splitClipAt(project, location.index, location.offsetUs, newId)
    }

    fun setSpeed(project: VideoProject, clipId: String, speed: Float): VideoProject {
        val clip = project.clip(clipId) ?: return project
        if (clip.isImage) return project
        // Fast-forward can't make the clip shorter than the minimum length.
        val fastest = clip.sourceLengthUs.toFloat() / MIN_CLIP_DURATION_US
        val newSpeed = speed.coerceIn(MIN_SPEED, MAX_SPEED).coerceAtMost(max(fastest, MIN_SPEED))
        if (newSpeed == clip.speed) return project
        return clampOverlays(project.replaceClip(clip.copy(speed = newSpeed)))
    }

    fun setVolume(project: VideoProject, clipId: String, volume: Float): VideoProject {
        val clip = project.clip(clipId) ?: return project
        return project.replaceClip(clip.copy(volume = volume.coerceIn(0f, 1f)))
    }

    fun setLook(project: VideoProject, clipId: String, look: Look): VideoProject {
        val clip = project.clip(clipId) ?: return project
        return project.replaceClip(clip.copy(look = look.clamped()))
    }

    fun setLookForAll(project: VideoProject, look: Look): VideoProject {
        val clamped = look.clamped()
        return project.copy(clips = project.clips.map { it.copy(look = clamped) })
    }

    fun setBadge(project: VideoProject, clipId: String, badge: Badge?): VideoProject {
        val clip = project.clip(clipId) ?: return project
        return project.replaceClip(clip.copy(badge = badge))
    }

    // ---- Transitions ----------------------------------------------------------------------------

    /**
     * Sets how the clip hands over to the next one: [transition], or a plain cut when it's null. The last clip has
     * no next one, so it gets no transition.
     */
    fun setTransition(project: VideoProject, clipId: String, transition: Transition?): VideoProject {
        val index = project.indexOfClip(clipId)
        if (index < 0 || (transition != null && index == project.clips.lastIndex)) return project
        val clip = project.clips[index]
        val clamped = transition?.clamped()
        if (clip.transition == clamped) return project
        return project.replaceClip(clip.copy(transition = clamped))
    }

    /** Sets the same transition on every cut, or makes them all plain cuts when [transition] is null. */
    fun setTransitionForAll(project: VideoProject, transition: Transition?): VideoProject {
        val clamped = transition?.clamped()
        val clips = project.clips.mapIndexed { i, clip ->
            clip.copy(transition = if (i == project.clips.lastIndex) null else clamped)
        }
        return if (clips == project.clips) project else project.copy(clips = clips)
    }

    /**
     * Instant replay: re-inserts the [lengthUs] of footage leading up to [timelineUs] in slow motion,
     * right after that moment, with a REPLAY badge. The clip is split at [timelineUs] when needed
     * (the second half gets [splitId]); the replay clip gets [replayId]. The cuts into and out of the replay are
     * plain; a transition out of the clip stays at the end, after the replay when it ends the clip.
     */
    fun insertReplay(
        project: VideoProject,
        timelineUs: Long,
        replayId: String,
        splitId: String,
        lengthUs: Long = DEFAULT_REPLAY_LENGTH_US,
        speed: Float = DEFAULT_REPLAY_SPEED,
        muteAudio: Boolean = true,
    ): VideoProject {
        val location = TimelineMath.locate(project.clips, timelineUs, preferPrevious = true) ?: return project
        val clip = location.clip
        if (clip.isImage || location.offsetUs < MIN_CLIP_DURATION_US) return project
        val replaySpeed = speed.coerceIn(MIN_SPEED, MAX_SPEED)
        val momentUs = location.sourceUs
        val replayStartUs = max(clip.trimStartUs, momentUs - lengthUs.coerceAtLeast(0))
        if (momentUs - replayStartUs < minSourceLengthUs(replaySpeed)) return project

        val replay = clip.copy(
            id = replayId,
            trimStartUs = replayStartUs,
            trimEndUs = momentUs,
            speed = replaySpeed,
            badge = Badge.REPLAY,
            volume = if (muteAudio) 0f else clip.volume,
            transition = null,
            // A replay plays at its own speed, all the way through.
            keyframes = clip.keyframes.copy(
                volume = if (muteAudio) emptyList() else clip.keyframes.volume,
                speed = emptyList(),
            ),
        )
        val remainingUs = TimelineMath.durationUs(clip) - location.offsetUs
        return if (remainingUs >= MIN_CLIP_DURATION_US) {
            val split = splitClipAt(project, location.index, location.offsetUs, splitId)
            split.copy(clips = split.clips.toMutableList().apply { add(location.index + 1, replay) })
        } else {
            // The replay ends the clip, so it hands over to the next clip as the clip did.
            val clips = project.clips.toMutableList().apply {
                set(location.index, clip.copy(transition = null))
                add(location.index + 1, replay.copy(transition = clip.transition))
            }
            project.copy(clips = clips)
        }
    }

    /** The video moment a freeze frame at [timelineUs] would show, or null if there is no video there. */
    fun freezeFrameSource(project: VideoProject, timelineUs: Long): FrozenFrame? {
        val location = TimelineMath.locate(project.clips, timelineUs) ?: return null
        if (location.clip.isImage) return null
        return FrozenFrame(location.clip.uri, location.sourceUs, location.clip.recordedAtEpochMs)
    }

    /**
     * Freeze frame: holds the video frame at [timelineUs] for [durationUs]. [frameUri] is the still
     * image already grabbed from [freezeFrameSource]. The clip is split around the still when needed. The cuts
     * around the still are plain; a transition out of the clip stays at the end, after the still when it ends the clip.
     */
    fun insertFreezeFrame(
        project: VideoProject,
        timelineUs: Long,
        frameUri: String,
        frameId: String,
        splitId: String,
        durationUs: Long = DEFAULT_FREEZE_DURATION_US,
    ): VideoProject {
        val location = TimelineMath.locate(project.clips, timelineUs) ?: return project
        val clip = location.clip
        if (clip.isImage) return project
        val frame = Clip(
            id = frameId,
            uri = frameUri,
            kind = MediaKind.IMAGE,
            sourceDurationUs = 0,
            trimStartUs = 0,
            trimEndUs = durationUs.coerceIn(MIN_CLIP_DURATION_US, MAX_IMAGE_DURATION_US),
            // The still looks as the video did at that moment, and stays that way.
            look = ClipMotion.lookAt(clip, location.sourceUs),
            framing = ClipMotion.framingAt(clip, location.sourceUs),
            frozenFrom = FrozenFrame(clip.uri, location.sourceUs, clip.recordedAtEpochMs),
            media = MediaInfo(width = clip.media.displayWidth, height = clip.media.displayHeight),
        )
        val clipDurationUs = TimelineMath.durationUs(clip)
        return when {
            location.offsetUs < MIN_CLIP_DURATION_US ->
                project.copy(clips = project.clips.toMutableList().apply { add(location.index, frame) })
            clipDurationUs - location.offsetUs < MIN_CLIP_DURATION_US -> {
                // The still ends the clip, so it hands over to the next clip as the clip did.
                val clips = project.clips.toMutableList().apply {
                    set(location.index, clip.copy(transition = null))
                    add(location.index + 1, frame.copy(transition = clip.transition))
                }
                project.copy(clips = clips)
            }
            else -> {
                val split = splitClipAt(project, location.index, location.offsetUs, splitId)
                split.copy(clips = split.clips.toMutableList().apply { add(location.index + 1, frame) })
            }
        }
    }

    // ---- Overlays -------------------------------------------------------------------------------

    /** A start/end for a new overlay at the playhead, kept inside the timeline. */
    fun defaultTiming(
        project: VideoProject,
        playheadUs: Long,
        lengthUs: Long = DEFAULT_OVERLAY_DURATION_US,
    ): Pair<Long, Long> {
        val total = project.durationUs
        if (total <= 0) return 0L to lengthUs
        val length = lengthUs.coerceIn(min(MIN_OVERLAY_DURATION_US, total), total)
        val start = playheadUs.coerceIn(0, total - length)
        return start to start + length
    }

    fun addOverlay(project: VideoProject, overlay: OverlayItem): VideoProject =
        clampOverlays(project.copy(overlays = project.overlays + overlay))

    /** Replaces the overlay with the same ID. */
    fun updateOverlay(project: VideoProject, overlay: OverlayItem): VideoProject {
        if (project.overlays.none { it.id == overlay.id }) return project
        return clampOverlays(project.copy(overlays = project.overlays.map { if (it.id == overlay.id) overlay else it }))
    }

    fun moveOverlay(project: VideoProject, overlayId: String, transform: Transform): VideoProject {
        val overlay = project.overlays.find { it.id == overlayId } ?: return project
        return updateOverlay(project, overlay.withTransform(transform))
    }

    /**
     * Adds a copy of an overlay on top of the others, looking and moving the same and showing at the same time. It's a
     * little above or below the first one, on the side with more room, so both can be seen. A scoreboard has no copy:
     * its points would count twice.
     */
    fun duplicateOverlay(project: VideoProject, overlayId: String, newId: String): VideoProject {
        val overlay = project.overlays.find { it.id == overlayId } ?: return project
        if (overlay is ScoreboardOverlay) return project
        val distance = if (overlay.transform.centerY > 0.5f) -COPY_DISTANCE else COPY_DISTANCE
        fun beside(place: Transform) = place.copy(centerY = (place.centerY + distance).coerceIn(0f, 1f))
        val motion = overlay.motion
        val copy = overlay.withId(newId)
            .withTransform(beside(overlay.transform))
            .withMotion(motion.copy(keyframes = motion.keyframes.map { it.copy(transform = beside(it.transform)) }))
        return addOverlay(project, copy)
    }

    private fun OverlayItem.withId(id: String): OverlayItem = when (this) {
        is TextOverlay -> copy(id = id)
        is BadgeOverlay -> copy(id = id)
        is StickerOverlay -> copy(id = id)
        is ImageOverlay -> copy(id = id)
        is MediaOverlay -> copy(id = id)
        is StatsOverlay -> copy(id = id)
        is RaceClockOverlay -> copy(id = id)
        is RouteOverlay -> copy(id = id)
        is RouteStickerOverlay -> copy(id = id)
        is ScoreboardOverlay -> copy(id = id)
    }

    /** Removes an overlay; removing a scoreboard also removes its score events. */
    fun removeOverlay(project: VideoProject, overlayId: String): VideoProject {
        if (project.overlays.none { it.id == overlayId }) return project
        return project.copy(
            overlays = project.overlays.filterNot { it.id == overlayId },
            scoreEvents = project.scoreEvents.filterNot { it.scoreboardId == overlayId },
        )
    }

    /**
     * Shows an overlay from [startUs] to [endUs], kept inside the timeline. A video layer also keeps to its file: its
     * start, dragged, goes back no further than the file's beginning, and its end goes no further than the file's end.
     */
    fun setOverlayTiming(project: VideoProject, overlayId: String, startUs: Long, endUs: Long): VideoProject {
        val overlay = project.overlays.find { it.id == overlayId } ?: return project
        val total = project.durationUs
        if (total <= 0) return project
        val minLength = min(MIN_OVERLAY_DURATION_US, total)
        var start = startUs.coerceIn(0, total - minLength)
        var end = endUs.coerceIn(start + minLength, total)
        if (overlay is MediaOverlay && overlay.isVideo) {
            val startDragged = endUs == overlay.endUs && startUs != overlay.startUs
            val endDragged = startUs == overlay.startUs && endUs != overlay.endUs
            when {
                startDragged -> {
                    end = overlay.endUs
                    val earliest = max(0, overlay.startUs - overlay.trimStartUs)
                    start = startUs.coerceIn(earliest, max(earliest, end - minLength))
                }
                endDragged -> {
                    start = overlay.startUs
                    val latest = min(total, start + overlay.maxLengthUs).coerceAtLeast(start + 1)
                    end = endUs.coerceIn(min(start + minLength, latest), latest)
                }
                else -> end = min(end, start + overlay.maxLengthUs).coerceAtLeast(start + 1)
            }
        }
        return updateOverlay(project, overlay.withTiming(start, end))
    }

    /**
     * Keeps overlays inside the timeline after it gets shorter. An overlay running past the end
     * slides left, keeping its length where possible, rather than being deleted.
     */
    fun clampOverlays(project: VideoProject): VideoProject {
        val total = project.durationUs
        if (total <= 0) return project
        val clamped = project.overlays.map { clampTiming(it, total) }
        return if (clamped == project.overlays) project else project.copy(overlays = clamped)
    }

    // ---- Scores ---------------------------------------------------------------------------------

    /** Records that [player] won a point at [timelineUs], anchored to the footage playing there. */
    fun addScoreEvent(
        project: VideoProject,
        scoreboardId: String,
        timelineUs: Long,
        player: Player,
        eventId: String,
        delta: Int = 1,
    ): VideoProject {
        if (project.overlays.none { it.id == scoreboardId && it is ScoreboardOverlay }) return project
        val location = TimelineMath.locate(project.clips, timelineUs, preferPrevious = true) ?: return project
        val event = ScoreEvent(eventId, scoreboardId, ClipTime(location.clip.id, location.sourceUs), player, delta)
        return project.copy(scoreEvents = project.scoreEvents + event)
    }

    fun removeScoreEvent(project: VideoProject, eventId: String): VideoProject {
        if (project.scoreEvents.none { it.id == eventId }) return project
        return project.copy(scoreEvents = project.scoreEvents.filterNot { it.id == eventId })
    }

    // ---- Canvas ---------------------------------------------------------------------------------

    /** Changes the frame of the video: its shape, how pictures fit in it, and the color around them. */
    fun setCanvas(project: VideoProject, canvas: CanvasSpec): VideoProject = project.copy(canvas = canvas)

    // ---- Audio ----------------------------------------------------------------------------------

    fun setMusic(project: VideoProject, music: MusicTrack?): VideoProject {
        val clamped = music?.let {
            it.copy(
                volume = it.volume.coerceIn(0f, 1f),
                startOffsetUs = it.startOffsetUs.coerceIn(0, max(0, it.sourceDurationUs - 1)),
                fadeInUs = it.fadeInUs.coerceAtLeast(0),
                fadeOutUs = it.fadeOutUs.coerceAtLeast(0),
            )
        }
        return project.copy(music = clamped)
    }

    fun setClipAudioLevel(project: VideoProject, level: Float): VideoProject =
        project.copy(clipAudioLevel = level.coerceIn(0f, 1f))

    // ---- Helpers --------------------------------------------------------------------------------

    /** Source length that lasts at least [MIN_CLIP_DURATION_US] on the timeline at [speed]. */
    internal fun minSourceLengthUs(speed: Float): Long = ceil(MIN_CLIP_DURATION_US * speed.toDouble()).toLong()

    /** The fastest [clip] plays anywhere: its speed, or its fastest speed keyframe. */
    internal fun fastestSpeed(clip: Clip): Float =
        clip.keyframes.speed.maxOfOrNull { it.value }?.takeUnless { clip.isImage }?.coerceIn(MIN_SPEED, MAX_SPEED) ?: clip.speed

    private fun relinked(clip: Clip, file: Clip): Clip {
        val moved = clip.copy(uri = file.uri, media = file.media, recordedAtEpochMs = file.recordedAtEpochMs)
        if (clip.isImage) return moved
        val durationUs = file.sourceDurationUs
        val end = clip.trimEndUs.coerceAtMost(durationUs)
        val start = clip.trimStartUs.coerceAtMost(max(0, end - minSourceLengthUs(fastestSpeed(clip))))
        return moved.copy(sourceDurationUs = durationUs, trimStartUs = start, trimEndUs = max(end, start + 1))
    }

    private fun isSplittable(location: TimelineMath.Location): Boolean =
        location.offsetUs >= MIN_CLIP_DURATION_US &&
            TimelineMath.durationUs(location.clip) - location.offsetUs >= MIN_CLIP_DURATION_US

    private fun splitClipAt(project: VideoProject, index: Int, offsetUs: Long, newId: String): VideoProject {
        val clip = project.clips[index]
        val splitSourceUs: Long
        val first: Clip
        val second: Clip
        if (clip.isImage) {
            splitSourceUs = offsetUs
            first = clip.copy(trimEndUs = offsetUs, transition = null)
            // A photo's keyframes count from when it starts showing, which for the second part is the split.
            second = clip.copy(
                id = newId,
                trimStartUs = 0,
                trimEndUs = clip.trimEndUs - offsetUs,
                keyframes = clip.keyframes.shifted(-offsetUs),
            )
        } else {
            splitSourceUs = ClipMotion.sourceUs(clip, offsetUs).coerceIn(clip.trimStartUs + 1, clip.trimEndUs - 1)
            first = clip.copy(trimEndUs = splitSourceUs, transition = null)
            second = clip.copy(id = newId, trimStartUs = splitSourceUs)
        }
        val clips = project.clips.toMutableList().apply {
            set(index, first)
            add(index + 1, second)
        }
        // Points recorded after the split point now belong to the second part.
        val events = project.scoreEvents.map { event ->
            if (event.at.clipId == clip.id && event.at.sourceUs > splitSourceUs) {
                val sourceUs = if (clip.isImage) event.at.sourceUs - splitSourceUs else event.at.sourceUs
                event.copy(at = ClipTime(newId, sourceUs))
            } else {
                event
            }
        }
        return project.copy(clips = clips, scoreEvents = events)
    }

    private fun clampTiming(overlay: OverlayItem, totalUs: Long): OverlayItem {
        if (overlay.startUs >= 0 && overlay.endUs <= totalUs && overlay.endUs > overlay.startUs) return overlay
        val length = (overlay.endUs - overlay.startUs).coerceAtLeast(MIN_OVERLAY_DURATION_US).coerceAtMost(totalUs)
        var start = overlay.startUs
        var end = overlay.endUs
        if (end > totalUs) {
            end = totalUs
            start = (totalUs - length).coerceAtLeast(0)
        }
        if (start < 0) {
            start = 0
            end = min(totalUs, length)
        }
        if (end <= start) end = min(totalUs, start + length)
        return overlay.withTiming(start, end)
    }
}

internal fun VideoProject.indexOfClip(clipId: String): Int = clips.indexOfFirst { it.id == clipId }

internal fun VideoProject.clip(clipId: String): Clip? = clips.find { it.id == clipId }

internal fun VideoProject.replaceClip(clip: Clip): VideoProject =
    copy(clips = clips.map { if (it.id == clip.id) clip else it })

/** Only cuts have transitions: the last clip hands over to nothing, so it keeps none. */
private fun VideoProject.withoutTrailingTransition(): VideoProject {
    val last = clips.lastOrNull()
    if (last?.transition == null) return this
    return copy(clips = clips.dropLast(1) + last.copy(transition = null))
}
