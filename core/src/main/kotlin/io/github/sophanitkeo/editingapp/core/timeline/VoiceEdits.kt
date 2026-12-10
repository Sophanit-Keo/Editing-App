package io.github.sophanitkeo.editingapp.core.timeline

import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.model.VoiceOver
import kotlin.math.max

/**
 * Edits to a video's voice-overs, as pure functions like [VideoEdits]: ones that can't be applied return the project
 * unchanged.
 *
 * A voice-over stays where it was recorded when the video changes around it, as narration of what plays there. Past
 * the end of a video that got shorter, it's cut off (see `VoiceMix.voices`).
 */
object VoiceEdits {

    /** Recordings shorter than this aren't kept: record tapped, then stop straight away. */
    const val MIN_DURATION_US: Long = 300_000L

    /**
     * Adds [voice], recorded from its start on the timeline, and keeps its volume within 0..1. Returns [project]
     * unchanged when the recording is too short, starts outside the video, or has an ID already in use.
     */
    fun add(project: VideoProject, voice: VoiceOver): VideoProject {
        if (voice.durationUs < MIN_DURATION_US || project.voiceOvers.any { it.id == voice.id }) return project
        if (voice.startUs < 0 || voice.startUs >= project.durationUs) return project
        return project.copy(voiceOvers = project.voiceOvers + voice.copy(volume = voice.volume.coerceIn(0f, 1f)))
    }

    /** Moves a voice-over to start at [startUs]: all of it inside the video if it fits, otherwise from the start. */
    fun move(project: VideoProject, voiceId: String, startUs: Long): VideoProject {
        val voice = project.voiceOvers.find { it.id == voiceId } ?: return project
        val latest = max(0, project.durationUs - voice.durationUs)
        return replace(project, voice.copy(startUs = startUs.coerceIn(0, latest)))
    }

    fun setVolume(project: VideoProject, voiceId: String, volume: Float): VideoProject {
        val voice = project.voiceOvers.find { it.id == voiceId } ?: return project
        return replace(project, voice.copy(volume = volume.coerceIn(0f, 1f)))
    }

    fun remove(project: VideoProject, voiceId: String): VideoProject {
        if (project.voiceOvers.none { it.id == voiceId }) return project
        return project.copy(voiceOvers = project.voiceOvers.filterNot { it.id == voiceId })
    }

    /** Whether the music goes down while voice-overs play. Without music, there's nothing to change. */
    fun setDuckMusic(project: VideoProject, duck: Boolean): VideoProject {
        val music = project.music ?: return project
        return project.copy(music = music.copy(duckUnderVoice = duck))
    }

    private fun replace(project: VideoProject, voice: VoiceOver): VideoProject =
        project.copy(voiceOvers = project.voiceOvers.map { if (it.id == voice.id) voice else it })
}
