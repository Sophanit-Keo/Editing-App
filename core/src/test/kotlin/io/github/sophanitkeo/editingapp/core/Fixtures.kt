package io.github.sophanitkeo.editingapp.core

import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.MediaKind
import io.github.sophanitkeo.editingapp.core.model.MediaOverlay
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import kotlin.test.assertEquals

/** One second in microseconds. */
const val SEC: Long = 1_000_000L

/** A whole video clip [seconds] long. */
fun video(id: String, seconds: Long, uri: String = "content://media/$id", recordedAtEpochMs: Long? = null): Clip =
    Clip.video(id = id, uri = uri, durationUs = seconds * SEC, recordedAtEpochMs = recordedAtEpochMs)

/** A still image shown for [seconds]. */
fun image(id: String, seconds: Long = 3, uri: String = "content://media/$id"): Clip =
    Clip.image(id = id, uri = uri, displayDurationUs = seconds * SEC)

/** A video layer of a [width]×[height] file [seconds] long, showing from 2 s to 8 s. */
fun videoLayer(
    width: Int = 1920,
    height: Int = 1080,
    seconds: Long = 10,
    rotationDegrees: Int = 0,
    id: String = "v",
): MediaOverlay = MediaOverlay(
    id = id,
    startUs = 2 * SEC,
    endUs = 8 * SEC,
    uri = "content://media/$id",
    kind = MediaKind.VIDEO,
    media = MediaInfo(width, height, rotationDegrees, frameRate = 30f, hasAudio = true),
    sourceDurationUs = seconds * SEC,
)

/** A photo layer of a [width]×[height] photo, showing from 2 s to 8 s. */
fun photoLayer(width: Int = 4000, height: Int = 3000, id: String = "i"): MediaOverlay = MediaOverlay(
    id = id,
    startUs = 2 * SEC,
    endUs = 8 * SEC,
    uri = "content://media/$id",
    kind = MediaKind.IMAGE,
    media = MediaInfo(width, height),
)

fun project(vararg clips: Clip, sport: Sport = Sport.OTHER): VideoProject = VideoProject(
    id = "p1",
    name = "Test",
    createdAtEpochMs = 1_000,
    updatedAtEpochMs = 2_000,
    sport = sport,
    clips = clips.toList(),
)

fun photo(width: Int = 4000, height: Int = 3000): PhotoProject = PhotoProject(
    id = "ph1",
    name = "Photo",
    createdAtEpochMs = 1_000,
    updatedAtEpochMs = 2_000,
    sourceUri = "content://media/photo",
    sourceWidth = width,
    sourceHeight = height,
)

fun VideoProject.clipIds(): List<String> = clips.map { it.id }

fun assertRectEquals(expected: NormalizedRect, actual: NormalizedRect, tolerance: Float = 1e-5f) {
    assertEquals(expected.left, actual.left, tolerance, "left of $actual")
    assertEquals(expected.top, actual.top, tolerance, "top of $actual")
    assertEquals(expected.right, actual.right, tolerance, "right of $actual")
    assertEquals(expected.bottom, actual.bottom, tolerance, "bottom of $actual")
}
