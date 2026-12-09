package io.github.sophanitkeo.editingapp.core.timeline

import io.github.sophanitkeo.editingapp.core.model.Animation
import io.github.sophanitkeo.editingapp.core.model.Easing
import io.github.sophanitkeo.editingapp.core.model.Keyframe
import io.github.sophanitkeo.editingapp.core.model.LoopAnimation
import io.github.sophanitkeo.editingapp.core.model.Motion
import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.render.OverlayMotion
import kotlin.math.abs

/**
 * Edits to how a video's overlays move: their keyframes, their animations and how solid they are. Like [VideoEdits],
 * each returns the project unchanged when it can't apply, and times are the timeline's.
 */
object MotionEdits {
    /** A moment this close to a keyframe is at it: closer than a frame at 30 frames a second. */
    const val KEYFRAME_REACH_US: Long = 20_000L

    /** [overlay]'s keyframe at [timelineUs], if it has one there. */
    fun keyframeAt(overlay: OverlayItem, timelineUs: Long): Keyframe? {
        val localUs = timelineUs - overlay.startUs
        return overlay.motion.keyframes
            .minByOrNull { abs(it.atUs - localUs) }
            ?.takeIf { abs(it.atUs - localUs) <= KEYFRAME_REACH_US }
    }

    /** Where [overlay]'s keyframes are on the timeline, in order: those within its time on screen. */
    fun keyframeTimes(overlay: OverlayItem): List<Long> =
        overlay.motion.keyframes.map { overlay.startUs + it.atUs }.filter { overlay.isVisibleAt(it) }.sorted()

    /** The time of [overlay]'s last keyframe before [timelineUs], not counting one at it. */
    fun previousKeyframeUs(overlay: OverlayItem, timelineUs: Long): Long? =
        keyframeTimes(overlay).lastOrNull { it < timelineUs - KEYFRAME_REACH_US }

    /** The time of [overlay]'s first keyframe after [timelineUs], not counting one at it. */
    fun nextKeyframeUs(overlay: OverlayItem, timelineUs: Long): Long? =
        keyframeTimes(overlay).firstOrNull { it > timelineUs + KEYFRAME_REACH_US }

    /**
     * Adds a keyframe to the overlay at [timelineUs], holding where it is and how solid it is then: the first one
     * holds where it stands. Nothing changes when it has a keyframe there already, or doesn't show then.
     */
    fun addKeyframe(project: VideoProject, overlayId: String, timelineUs: Long): VideoProject {
        val overlay = project.overlay(overlayId) ?: return project
        if (!overlay.isVisibleAt(timelineUs) || keyframeAt(overlay, timelineUs) != null) return project
        val keyed = OverlayMotion.keyedAt(overlay, timelineUs)
        return set(project, overlay, newKeyframe(overlay, timelineUs, keyed.transform, keyed.opacity))
    }

    /**
     * Removes the overlay's keyframe at [timelineUs]. Without the last one, the overlay stays where that one held
     * it, as solid.
     */
    fun removeKeyframe(project: VideoProject, overlayId: String, timelineUs: Long): VideoProject {
        val overlay = project.overlay(overlayId) ?: return project
        val keyframe = keyframeAt(overlay, timelineUs) ?: return project
        val rest = overlay.motion.keyframes - keyframe
        val changed = if (rest.isEmpty()) {
            overlay.withTransform(keyframe.transform).withMotion(overlay.motion.copy(keyframes = rest, opacity = keyframe.opacity))
        } else {
            overlay.withMotion(overlay.motion.copy(keyframes = rest))
        }
        return VideoEdits.updateOverlay(project, changed)
    }

    /** Removes all the overlay's keyframes. It stays where they held it at [timelineUs], as solid. */
    fun clearKeyframes(project: VideoProject, overlayId: String, timelineUs: Long): VideoProject {
        val overlay = project.overlay(overlayId) ?: return project
        if (!overlay.motion.hasKeyframes) return project
        val keyed = OverlayMotion.keyedAt(overlay, timelineUs)
        val changed = overlay.withTransform(keyed.transform)
            .withMotion(overlay.motion.copy(keyframes = emptyList(), opacity = keyed.opacity))
        return VideoEdits.updateOverlay(project, changed)
    }

    /** How the overlay goes from its keyframe at [timelineUs] to the next one. */
    fun setEasing(project: VideoProject, overlayId: String, timelineUs: Long, easing: Easing): VideoProject {
        val overlay = project.overlay(overlayId) ?: return project
        val keyframe = keyframeAt(overlay, timelineUs) ?: return project
        return set(project, overlay, keyframe.copy(easing = easing))
    }

    /**
     * Moves, scales or turns the overlay at [timelineUs]. With keyframes, that's the keyframe there, added if it has
     * none; without, the overlay is there all the time.
     */
    fun transformAt(project: VideoProject, overlayId: String, timelineUs: Long, transform: Transform): VideoProject {
        val overlay = project.overlay(overlayId) ?: return project
        if (!overlay.motion.hasKeyframes) return VideoEdits.updateOverlay(project, overlay.withTransform(transform))
        val keyframe = keyframeAt(overlay, timelineUs)?.copy(transform = transform)
            ?: newKeyframe(overlay, timelineUs, transform, OverlayMotion.keyedAt(overlay, timelineUs).opacity)
        return set(project, overlay, keyframe)
    }

    /**
     * Makes the overlay [opacity] solid, from 0 to 1, at [timelineUs]: with keyframes, at the keyframe there, added
     * if it has none; without, all the time.
     */
    fun setOpacityAt(project: VideoProject, overlayId: String, timelineUs: Long, opacity: Float): VideoProject {
        val overlay = project.overlay(overlayId) ?: return project
        val solid = opacity.coerceIn(0f, 1f)
        if (!overlay.motion.hasKeyframes) {
            return VideoEdits.updateOverlay(project, overlay.withMotion(overlay.motion.copy(opacity = solid)))
        }
        val keyframe = keyframeAt(overlay, timelineUs)?.copy(opacity = solid)
            ?: newKeyframe(overlay, timelineUs, OverlayMotion.keyedAt(overlay, timelineUs).transform, solid)
        return set(project, overlay, keyframe)
    }

    /** How the overlay comes in: null for no animation. Lengths are kept within what's allowed. */
    fun setEnter(project: VideoProject, overlayId: String, animation: Animation?): VideoProject =
        changeMotion(project, overlayId) { it.copy(enter = animation?.fitted()) }

    /** How the overlay goes out: null for no animation. */
    fun setExit(project: VideoProject, overlayId: String, animation: Animation?): VideoProject =
        changeMotion(project, overlayId) { it.copy(exit = animation?.fitted()) }

    /** The movement the overlay repeats while it shows: null for none. */
    fun setLoop(project: VideoProject, overlayId: String, loop: LoopAnimation?): VideoProject =
        changeMotion(project, overlayId) {
            it.copy(loop = loop?.let { l -> l.copy(speed = l.speed.coerceIn(LoopAnimation.MIN_SPEED, LoopAnimation.MAX_SPEED)) })
        }

    private fun changeMotion(project: VideoProject, overlayId: String, change: (Motion) -> Motion): VideoProject {
        val overlay = project.overlay(overlayId) ?: return project
        return VideoEdits.updateOverlay(project, overlay.withMotion(change(overlay.motion)))
    }

    private fun Animation.fitted(): Animation =
        copy(durationUs = durationUs.coerceIn(Animation.MIN_DURATION_US, Animation.MAX_DURATION_US))

    /**
     * A keyframe at [timelineUs]. It goes on to the next one as the keyframe before it did, so adding one doesn't
     * change how that stretch moves; the first one takes after the keyframe it now leads.
     */
    private fun newKeyframe(overlay: OverlayItem, timelineUs: Long, transform: Transform, opacity: Float): Keyframe {
        val localUs = timelineUs - overlay.startUs
        val keys = overlay.motion.keyframes
        val easing = keys.filter { it.atUs < localUs }.maxByOrNull { it.atUs }?.easing
            ?: keys.minByOrNull { it.atUs }?.easing
            ?: Easing.SMOOTH
        return Keyframe(localUs, transform, opacity.coerceIn(0f, 1f), easing)
    }

    /** [overlay] with [keyframe] in place of any keyframe at its time, keeping them in order. */
    private fun set(project: VideoProject, overlay: OverlayItem, keyframe: Keyframe): VideoProject {
        val keys = overlay.motion.keyframes.filterNot { abs(it.atUs - keyframe.atUs) <= KEYFRAME_REACH_US } + keyframe
        return VideoEdits.updateOverlay(project, overlay.withMotion(overlay.motion.copy(keyframes = keys.sortedBy { it.atUs })))
    }

    private fun VideoProject.overlay(overlayId: String): OverlayItem? = overlays.firstOrNull { it.id == overlayId }
}
