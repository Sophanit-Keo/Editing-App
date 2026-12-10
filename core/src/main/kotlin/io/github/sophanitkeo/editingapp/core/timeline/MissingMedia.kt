package io.github.sophanitkeo.editingapp.core.timeline

import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.MediaOverlay
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.model.VoiceOver

/**
 * The media files a project plays, which can go missing: deleted, moved, or no longer shared with the app. The
 * editor marks clips whose file is missing, plays a stand-in in their place so the rest of the video still plays,
 * and lets the user pick the file again with [VideoEdits.relink].
 */
object MissingMedia {

    /**
     * Every media file [project] plays: its clips' files, its song, the videos and photos layered over it, and its
     * voice-overs.
     */
    fun uris(project: VideoProject): Set<String> = buildSet {
        project.clips.forEach { add(it.uri) }
        project.music?.let { add(it.uri) }
        project.overlays.forEach { if (it is MediaOverlay) add(it.uri) }
        project.voiceOvers.forEach { add(it.uri) }
    }

    /** The picture-in-picture layers of [project] whose file is in [missing], bottom to top. */
    fun layers(project: VideoProject, missing: Set<String>): List<MediaOverlay> =
        if (missing.isEmpty()) emptyList() else project.overlays.filterIsInstance<MediaOverlay>().filter { it.uri in missing }

    /** The voice-overs of [project] whose recording is in [missing], oldest first. */
    fun voiceOvers(project: VideoProject, missing: Set<String>): List<VoiceOver> =
        if (missing.isEmpty()) emptyList() else project.voiceOvers.filter { it.uri in missing }

    /** The clips of [project] whose file is in [missing], in timeline order. */
    fun clips(project: VideoProject, missing: Set<String>): List<Clip> =
        if (missing.isEmpty()) emptyList() else project.clips.filter { it.uri in missing }

    /**
     * [project] as the preview can play it: every clip whose file is in [missing] becomes the still image at
     * [standInUri], silent and just as long on the timeline, and a missing song, layers and voice-overs are left out.
     * Everything else stays where it was. Returns [project] itself when nothing is missing.
     *
     * @param standIn the size of the stand-in image; one shaped like the canvas fills it whether pictures fit or fill.
     */
    fun withStandIns(project: VideoProject, missing: Set<String>, standInUri: String, standIn: MediaInfo): VideoProject {
        if (missing.isEmpty() || uris(project).none { it in missing }) return project
        val clips = project.clips.map { clip ->
            if (clip.uri !in missing) {
                clip
            } else {
                Clip.image(id = clip.id, uri = standInUri, displayDurationUs = TimelineMath.durationUs(clip), media = standIn)
                    .copy(volume = 0f)
            }
        }
        return project.copy(
            clips = clips,
            music = project.music?.takeUnless { it.uri in missing },
            overlays = project.overlays.filterNot { it is MediaOverlay && it.uri in missing },
            voiceOvers = project.voiceOvers.filterNot { it.uri in missing },
        )
    }
}
