package io.github.sophanitkeo.editingapp.core.timeline

import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.ClipProperty
import io.github.sophanitkeo.editingapp.core.model.Easing
import io.github.sophanitkeo.editingapp.core.model.Framing
import io.github.sophanitkeo.editingapp.core.model.Key
import io.github.sophanitkeo.editingapp.core.model.Look
import io.github.sophanitkeo.editingapp.core.model.Size
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.render.ClipMotion
import io.github.sophanitkeo.editingapp.core.render.FramingMath
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/** One-tap camera moves over a whole clip: two framing keyframes, at its start and at its end. */
enum class FramingPreset {
    /** Slowly closer. */
    ZOOM_IN,

    /** Slowly further away. */
    ZOOM_OUT,

    /** The view travels to the left across the picture. */
    PAN_LEFT,
    PAN_RIGHT,

    /** The view travels up the picture. */
    PAN_UP,
    PAN_DOWN,
}

/**
 * Edits to how clips change while they play: their keyframes for the framing (zoom and pan), the look and the volume,
 * and the settings those hold. Like [VideoEdits], each returns the project unchanged when it can't apply.
 *
 * Times here are the timeline's; keyframes keep theirs in the clip's source (see [Key]). A clip's keyframes can be
 * added and changed at the moments it shows, from its start to just before its end.
 */
object ClipKeyEdits {
    /** A moment this close to a keyframe, on the timeline, is at it: closer than a frame at 30 frames a second. */
    const val KEYFRAME_REACH_US: Long = MotionEdits.KEYFRAME_REACH_US

    /** How far the zoom presets go: a third larger. */
    const val PRESET_ZOOM: Float = 1.3f

    /** The pans zoom in at least this far, so there's room to travel. */
    const val PRESET_PAN_ZOOM: Float = 1.2f

    /** The furthest the pans travel, in frame widths or heights. */
    const val PRESET_PAN_TRAVEL: Float = 0.5f

    /** Whether [timelineUs] is one of the moments [clipId] shows: its keyframes can be added and changed then. */
    fun covers(project: VideoProject, clipId: String, timelineUs: Long): Boolean =
        project.place(clipId)?.covers(timelineUs) == true

    /** When [clipId]'s [property] keyframes are on the timeline, in order: those within what the clip shows. */
    fun keyframeTimes(project: VideoProject, clipId: String, property: ClipProperty): List<Long> {
        val place = project.place(clipId) ?: return emptyList()
        return keyframeTimes(place, track(property).keys(place.clip))
    }

    /** [clipId]'s [property] keyframe at [timelineUs], if it has one there. */
    fun keyAt(project: VideoProject, clipId: String, property: ClipProperty, timelineUs: Long): Key<*>? {
        val place = project.place(clipId)?.takeIf { it.covers(timelineUs) } ?: return null
        val keys = track(property).keys(place.clip)
        return keyIndex(place, keys, timelineUs)?.let { keys[it] }
    }

    /** The time of [clipId]'s last [property] keyframe before [timelineUs], not counting one at it. */
    fun previousKeyframeUs(project: VideoProject, clipId: String, property: ClipProperty, timelineUs: Long): Long? =
        keyframeTimes(project, clipId, property).lastOrNull { it < timelineUs - KEYFRAME_REACH_US }

    /** The time of [clipId]'s first [property] keyframe after [timelineUs], not counting one at it. */
    fun nextKeyframeUs(project: VideoProject, clipId: String, property: ClipProperty, timelineUs: Long): Long? =
        keyframeTimes(project, clipId, property).firstOrNull { it > timelineUs + KEYFRAME_REACH_US }

    /** How [clipId]'s picture is framed at [timelineUs]. */
    fun framingAt(project: VideoProject, clipId: String, timelineUs: Long): Framing? =
        project.place(clipId)?.let { ClipMotion.framingAt(it.clip, it.sourceUs(timelineUs)) }

    /** [clipId]'s look at [timelineUs], as the look panel shows it. */
    fun lookAt(project: VideoProject, clipId: String, timelineUs: Long): Look? =
        project.place(clipId)?.let { ClipMotion.lookAt(it.clip, it.sourceUs(timelineUs)) }

    /** [clipId]'s volume at [timelineUs], from 0 to 1. */
    fun volumeAt(project: VideoProject, clipId: String, timelineUs: Long): Float? =
        project.place(clipId)?.let { ClipMotion.volumeAt(it.clip, it.sourceUs(timelineUs)) }

    /**
     * Adds a [property] keyframe to [clipId] at [timelineUs], holding the value it has then. Nothing changes when it
     * has one there already, or doesn't show then.
     */
    fun addKeyframe(project: VideoProject, clipId: String, property: ClipProperty, timelineUs: Long): VideoProject {
        val place = project.place(clipId)?.takeIf { it.covers(timelineUs) } ?: return project
        val track = track(property)
        val keys = track.keys(place.clip)
        if (keyIndex(place, keys, timelineUs) != null) return project
        val sourceUs = place.sourceUs(timelineUs)
        val key = newKey(keys, sourceUs, track.valueAt(place.clip, sourceUs))
        return project.replaceClip(track.withKeys(place.clip, inserted(keys, key)))
    }

    /**
     * Removes [clipId]'s [property] keyframe at [timelineUs]. Without the last one, the clip keeps the value that one
     * held.
     */
    fun removeKeyframe(project: VideoProject, clipId: String, property: ClipProperty, timelineUs: Long): VideoProject {
        val place = project.place(clipId)?.takeIf { it.covers(timelineUs) } ?: return project
        val track = track(property)
        val keys = track.keys(place.clip)
        val index = keyIndex(place, keys, timelineUs) ?: return project
        val rest = keys.filterIndexed { i, _ -> i != index }
        val clip = if (rest.isEmpty()) track.withBase(place.clip, keys[index].value) else place.clip
        return project.replaceClip(track.withKeys(clip, rest))
    }

    /** Removes all [clipId]'s [property] keyframes. It keeps the value they gave it at [timelineUs]. */
    fun clearKeyframes(project: VideoProject, clipId: String, property: ClipProperty, timelineUs: Long): VideoProject {
        val place = project.place(clipId) ?: return project
        val track = track(property)
        if (track.keys(place.clip).isEmpty()) return project
        val value = track.valueAt(place.clip, place.sourceUs(timelineUs))
        return project.replaceClip(track.withKeys(track.withBase(place.clip, value), emptyList()))
    }

    /** How [clipId]'s [property] goes from its keyframe at [timelineUs] to the next one. */
    fun setEasing(
        project: VideoProject,
        clipId: String,
        property: ClipProperty,
        timelineUs: Long,
        easing: Easing,
    ): VideoProject {
        val place = project.place(clipId)?.takeIf { it.covers(timelineUs) } ?: return project
        val track = track(property)
        val keys = track.keys(place.clip)
        val index = keyIndex(place, keys, timelineUs) ?: return project
        if (keys[index].easing == easing) return project
        val changed = keys.mapIndexed { i, key -> if (i == index) key.copy(easing = easing) else key }
        return project.replaceClip(track.withKeys(place.clip, changed))
    }

    /**
     * Frames [clipId]'s picture as [framing] says at [timelineUs], within the limits of its shape and the canvas's:
     * with framing keyframes, at the keyframe there, added if it has none; without, all the time.
     */
    fun setFraming(project: VideoProject, clipId: String, timelineUs: Long, framing: Framing): VideoProject {
        val clip = project.clip(clipId) ?: return project
        val (width, height) = fittedSize(project, clip)
        return setValue(project, clipId, Tracks.framing, timelineUs, FramingMath.clamped(framing, width, height))
    }

    /**
     * [clipId]'s look at [timelineUs]: with look keyframes, at the keyframe there, added if it has none; without, all
     * the time.
     */
    fun setLook(project: VideoProject, clipId: String, timelineUs: Long, look: Look): VideoProject =
        setValue(project, clipId, Tracks.look, timelineUs, look.clamped())

    /**
     * [clipId]'s volume at [timelineUs], from 0 to 1: with volume keyframes, at the keyframe there, added if it has
     * none; without, all the time.
     */
    fun setVolume(project: VideoProject, clipId: String, timelineUs: Long, volume: Float): VideoProject =
        setValue(project, clipId, Tracks.volume, timelineUs, volume.coerceIn(0f, 1f))

    /**
     * Gives every clip but [clipId] the look [clipId] has at [timelineUs], all the way through: their look keyframes
     * go. [clipId] keeps its own.
     */
    fun setLookForAll(project: VideoProject, clipId: String, timelineUs: Long): VideoProject {
        val look = lookAt(project, clipId, timelineUs) ?: return project
        val clips = project.clips.map {
            if (it.id == clipId) it else it.copy(look = look, keyframes = it.keyframes.copy(look = emptyList()))
        }
        return if (clips == project.clips) project else project.copy(clips = clips)
    }

    /**
     * Moves the camera over all of [clipId] as [preset] says, from around where its picture is framed at its start:
     * its framing keyframes become one at its start and one at its end.
     */
    fun applyPreset(project: VideoProject, clipId: String, preset: FramingPreset): VideoProject {
        val clip = project.clip(clipId) ?: return project
        val (width, height) = fittedSize(project, clip)
        val start = FramingMath.clamped(ClipMotion.framingAt(clip, clip.trimStartUs), width, height)
        val (from, to) = when (preset) {
            FramingPreset.ZOOM_IN -> start.copy(zoom = Framing.MIN_ZOOM) to start.copy(zoom = PRESET_ZOOM)
            FramingPreset.ZOOM_OUT -> start.copy(zoom = PRESET_ZOOM) to start.copy(zoom = Framing.MIN_ZOOM)
            FramingPreset.PAN_LEFT, FramingPreset.PAN_RIGHT -> {
                val zoom = max(start.zoom, PRESET_PAN_ZOOM)
                val (a, b) = panFoci(start.focusX, width * zoom, towardStart = preset == FramingPreset.PAN_LEFT)
                Framing(zoom, a, start.focusY) to Framing(zoom, b, start.focusY)
            }
            FramingPreset.PAN_UP, FramingPreset.PAN_DOWN -> {
                val zoom = max(start.zoom, PRESET_PAN_ZOOM)
                val (a, b) = panFoci(start.focusY, height * zoom, towardStart = preset == FramingPreset.PAN_UP)
                Framing(zoom, start.focusX, a) to Framing(zoom, start.focusX, b)
            }
        }
        val keys = listOf(
            Key(clip.trimStartUs, FramingMath.clamped(from, width, height)),
            Key(clip.trimEndUs, FramingMath.clamped(to, width, height)),
        )
        return project.replaceClip(clip.copy(keyframes = clip.keyframes.copy(framing = keys)))
    }

    /**
     * The size [clip]'s picture shows at in [project]'s frame before any zoom, in frame fractions (see
     * [FramingMath.fittedSize]).
     */
    fun fittedSize(project: VideoProject, clip: Clip): Pair<Float, Float> = FramingMath.fittedSize(
        Size(clip.media.displayWidth, clip.media.displayHeight),
        Size(project.canvas.aspect.width, project.canvas.aspect.height),
        project.canvas.fit,
    )

    /**
     * Where a pan along a side of the picture shown [shown] frames long starts and ends, as focus points: around
     * [focus], at most [PRESET_PAN_TRAVEL] frames apart, within the limits.
     */
    private fun panFoci(focus: Float, shown: Float, towardStart: Boolean): Pair<Float, Float> {
        if (shown <= 1f) return Framing.CENTER to Framing.CENTER
        val margin = Framing.CENTER / shown
        val half = min(shown - 1f, PRESET_PAN_TRAVEL) / 2f / shown
        val low = margin + half
        val high = 1f - margin - half
        val center = if (low <= high) focus.coerceIn(low, high) else Framing.CENTER
        return if (towardStart) (center + half) to (center - half) else (center - half) to (center + half)
    }

    private fun <T> setValue(
        project: VideoProject,
        clipId: String,
        track: Track<T>,
        timelineUs: Long,
        value: T,
    ): VideoProject {
        val place = project.place(clipId) ?: return project
        val keys = track.keys(place.clip)
        if (keys.isEmpty()) return project.replaceClip(track.withBase(place.clip, value))
        if (!place.covers(timelineUs)) return project
        val index = keyIndex(place, keys, timelineUs)
        val changed = if (index != null) {
            keys.mapIndexed { i, key -> if (i == index) key.copy(value = value) else key }
        } else {
            inserted(keys, newKey(keys, place.sourceUs(timelineUs), value))
        }
        return project.replaceClip(track.withKeys(place.clip, changed))
    }

    /**
     * A keyframe at [sourceUs]. It goes on to the next one as the keyframe before it did, so adding one doesn't change
     * how that stretch moves; a first one takes after the keyframe it now leads.
     */
    private fun <T> newKey(keys: List<Key<T>>, sourceUs: Long, value: T): Key<T> {
        val easing = keys.lastOrNull { it.atUs < sourceUs }?.easing ?: keys.firstOrNull()?.easing ?: Easing.SMOOTH
        return Key(sourceUs, value, easing)
    }

    private fun <T> inserted(keys: List<Key<T>>, key: Key<T>): List<Key<T>> = (keys + key).sortedBy { it.atUs }

    /** The keyframe of [keys] that shows within reach of [timelineUs], the nearest if there are two. */
    private fun keyIndex(place: Place, keys: List<Key<*>>, timelineUs: Long): Int? =
        keys.indices
            .filter { place.shows(keys[it].atUs) }
            .minByOrNull { abs(place.timelineUs(keys[it].atUs) - timelineUs) }
            ?.takeIf { abs(place.timelineUs(keys[it].atUs) - timelineUs) <= KEYFRAME_REACH_US }

    private fun keyframeTimes(place: Place, keys: List<Key<*>>): List<Long> =
        keys.asSequence()
            .filter { place.shows(it.atUs) }
            .map { place.timelineUs(it.atUs) }
            .distinct()
            .sorted()
            .toList()

    /** Where a clip is on the timeline: it shows from [startUs] to just before [endUs]. */
    private class Place(val clip: Clip, val startUs: Long, val endUs: Long) {
        fun covers(timelineUs: Long): Boolean = timelineUs in startUs until endUs

        /** Whether [sourceUs] is a moment of the source the clip shows, its very end included. */
        fun shows(sourceUs: Long): Boolean = sourceUs in clip.trimStartUs..clip.trimEndUs

        /** The moment of the source the clip shows at [timelineUs], within what it shows. */
        fun sourceUs(timelineUs: Long): Long =
            ClipMotion.sourceUs(clip, timelineUs - startUs).coerceIn(clip.trimStartUs, clip.trimEndUs)

        /** When the clip shows [sourceUs] on the timeline: one at its very end shows just before it. */
        fun timelineUs(sourceUs: Long): Long =
            (startUs + ClipMotion.offsetUs(clip, sourceUs)).coerceIn(startUs, max(startUs, endUs - 1))
    }

    private fun VideoProject.place(clipId: String): Place? {
        var startUs = 0L
        for (clip in clips) {
            val endUs = startUs + TimelineMath.durationUs(clip)
            if (clip.id == clipId) return Place(clip, startUs, endUs)
            startUs = endUs
        }
        return null
    }

    /** How to read and write one of a clip's keyframe tracks, and the setting it overrides. */
    private interface Track<T> {
        fun keys(clip: Clip): List<Key<T>>

        fun withKeys(clip: Clip, keys: List<Key<T>>): Clip

        fun valueAt(clip: Clip, sourceUs: Long): T

        fun withBase(clip: Clip, value: T): Clip
    }

    private object Tracks {
        val framing = object : Track<Framing> {
            override fun keys(clip: Clip) = clip.keyframes.framing

            override fun withKeys(clip: Clip, keys: List<Key<Framing>>) =
                clip.copy(keyframes = clip.keyframes.copy(framing = keys))

            override fun valueAt(clip: Clip, sourceUs: Long) = ClipMotion.framingAt(clip, sourceUs)

            override fun withBase(clip: Clip, value: Framing) = clip.copy(framing = value)
        }

        val look = object : Track<Look> {
            override fun keys(clip: Clip) = clip.keyframes.look

            override fun withKeys(clip: Clip, keys: List<Key<Look>>) =
                clip.copy(keyframes = clip.keyframes.copy(look = keys))

            override fun valueAt(clip: Clip, sourceUs: Long) = ClipMotion.lookAt(clip, sourceUs)

            override fun withBase(clip: Clip, value: Look) = clip.copy(look = value)
        }

        val volume = object : Track<Float> {
            override fun keys(clip: Clip) = clip.keyframes.volume

            override fun withKeys(clip: Clip, keys: List<Key<Float>>) =
                clip.copy(keyframes = clip.keyframes.copy(volume = keys))

            override fun valueAt(clip: Clip, sourceUs: Long) = ClipMotion.volumeAt(clip, sourceUs)

            override fun withBase(clip: Clip, value: Float) = clip.copy(volume = value)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun track(property: ClipProperty): Track<Any?> = when (property) {
        ClipProperty.FRAMING -> Tracks.framing
        ClipProperty.LOOK -> Tracks.look
        ClipProperty.VOLUME -> Tracks.volume
    } as Track<Any?>
}
