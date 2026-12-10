package io.github.sophanitkeo.editingapp.data

import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.MediaKind
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import java.util.UUID

/** Builds new projects from imported media. */
class ProjectFactory(
    private val newId: () -> String = { UUID.randomUUID().toString() },
    private val now: () -> Long = System::currentTimeMillis,
) {
    fun id(): String = newId()

    /** A highlight video with the media as clips, in the order given. */
    fun videoProject(name: String, sport: Sport, media: List<ProbedMedia>): VideoProject {
        require(media.isNotEmpty()) { "A video project needs at least one clip" }
        val clips = clips(media)
        val time = now()
        return VideoProject(
            id = newId(),
            name = name,
            createdAtEpochMs = time,
            updatedAtEpochMs = time,
            sport = sport,
            clips = clips,
        )
    }

    /** New clips for imported media, untrimmed and in the order given. */
    fun clips(media: List<ProbedMedia>): List<Clip> = media.map { item ->
        when (item.kind) {
            MediaKind.VIDEO -> Clip.video(newId(), item.uri, item.durationUs, item.info, item.recordedAtEpochMs)
            // A photo's capture time places it in a watch activity.
            MediaKind.IMAGE -> Clip.image(newId(), item.uri, media = item.info).copy(recordedAtEpochMs = item.recordedAtEpochMs)
        }
    }

    /** A photo project for an image. Its size is stored as seen, after the EXIF orientation. */
    fun photoProject(name: String, sport: Sport, image: ProbedMedia): PhotoProject {
        require(image.kind == MediaKind.IMAGE) { "A photo project needs an image" }
        val time = now()
        return PhotoProject(
            id = newId(),
            name = name,
            createdAtEpochMs = time,
            updatedAtEpochMs = time,
            sport = sport,
            sourceUri = image.uri,
            sourceWidth = image.info.displayWidth,
            sourceHeight = image.info.displayHeight,
            takenAtEpochMs = image.recordedAtEpochMs,
        )
    }
}
