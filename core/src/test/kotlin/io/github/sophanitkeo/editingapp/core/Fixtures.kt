package io.github.sophanitkeo.editingapp.core

import io.github.sophanitkeo.editingapp.core.model.Clip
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
