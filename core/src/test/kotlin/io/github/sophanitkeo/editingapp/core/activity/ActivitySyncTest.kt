package io.github.sophanitkeo.editingapp.core.activity

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.image
import io.github.sophanitkeo.editingapp.core.model.ActivityLink
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.photo
import io.github.sophanitkeo.editingapp.core.photo.PhotoEdits
import io.github.sophanitkeo.editingapp.core.project
import io.github.sophanitkeo.editingapp.core.timeline.VideoEdits
import io.github.sophanitkeo.editingapp.core.video
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ActivitySyncTest {
    private val start = 1_791_096_000_000L
    private val hour = 3_600_000L

    /** An hour-long activity. */
    private val link = ActivityLink(file = "a.fit", startEpochMs = start, endEpochMs = start + hour, utcOffsetMinutes = 120)

    // a was filmed ten minutes in; b, on another camera, half an hour in.
    private val a = video("a", 10, uri = "cam1", recordedAtEpochMs = start + 600_000)
    private val b = video("b", 20, uri = "cam2", recordedAtEpochMs = start + 1_800_000)

    @Test
    fun `footage shows the activity at its recording time`() {
        val p = project(a, b)
        assertEquals(start + 600_000, ActivitySync.momentAt(p, link, 0))
        assertEquals(start + 605_000, ActivitySync.momentAt(p, link, 5 * SEC))
        assertEquals(start + 1_802_000, ActivitySync.momentAt(p, link, 12 * SEC))
        // After the end, the last frame stays on screen.
        assertEquals(start + 1_820_000, ActivitySync.momentAt(p, link, 31 * SEC))
        assertNull(ActivitySync.momentAt(project(), link, 0))
    }

    @Test
    fun `the offset and settings by hand move the footage within the activity`() {
        val p = project(a, b)
        val shifted = link.copy(offsetMs = -60_000, anchorsMs = mapOf("cam2" to start))
        assertEquals(start + 540_000, ActivitySync.momentAt(p, shifted, 0))
        // A setting by hand wins over the recording time.
        assertEquals(start + 2_000, ActivitySync.momentAt(p, shifted, 12 * SEC))
        assertNull(ActivitySync.momentAt(project(video("x", 5)), link, 0))
    }

    @Test
    fun `follows slow motion, replays and freeze frames`() {
        val slow = VideoEdits.setSpeed(project(a), "a", 0.5f)
        assertEquals(start + 605_000, ActivitySync.momentAt(slow, link, 10 * SEC))

        val frozen = VideoEdits.insertFreezeFrame(project(a), 5 * SEC, "frame.jpg", "f", "a2")
        assertEquals(start + 605_000, ActivitySync.momentAt(frozen, link, 6 * SEC))
        assertEquals(start + 606_000, ActivitySync.momentAt(frozen, link, 8 * SEC))

        val replayed = VideoEdits.insertReplay(project(a), 5 * SEC, "r", "a2", lengthUs = 2 * SEC)
        assertEquals(start + 603_000, ActivitySync.momentAt(replayed, link, 5 * SEC))
    }

    @Test
    fun `a photo in a video shows its own moment`() {
        val still = Clip.image("i", "photo1", 3 * SEC).copy(recordedAtEpochMs = start + 900_000)
        val p = project(a, still, image("plain"))
        assertEquals(start + 900_000, ActivitySync.momentAt(p, link, 11 * SEC))
        assertEquals(start + 900_000, ActivitySync.momentAt(p, link, 12 * SEC))
        assertNull(ActivitySync.momentAt(p, link, 14 * SEC))
    }

    @Test
    fun `calibrating one file moves all footage with a recording time`() {
        val p = project(a, b)
        // At 5 s into a, the watch said 10:30 into the activity, not 10:05.
        val calibrated = assertNotNull(ActivitySync.calibrateAt(p, link, 5 * SEC, start + 630_000))
        assertEquals(25_000L, calibrated.offsetMs)
        assertEquals(start + 625_000, calibrated.anchorsMs["cam1"])
        assertEquals(start + 630_000, ActivitySync.momentAt(p, calibrated, 5 * SEC))
        assertEquals(start + 1_825_000, ActivitySync.momentAt(p, calibrated, 10 * SEC))
        assertNull(ActivitySync.calibrateAt(project(), link, 0, start))

        // Footage without a recording time is set on its own.
        val untimed = project(video("x", 5, uri = "cam3"))
        val set = assertNotNull(ActivitySync.calibrateAt(untimed, link, 2 * SEC, start + 100_000))
        assertEquals(0L, set.offsetMs)
        assertEquals(start + 98_000, set.anchorsMs["cam3"])
        assertEquals(link, ActivitySync.reset(set))
    }

    @Test
    fun `measures how much footage falls within the activity`() {
        assertEquals(30_000L, ActivitySync.overlapMs(project(a, b), link))
        // b is cut by the finish.
        val late = video("late", 20, uri = "cam4", recordedAtEpochMs = start + hour - 5_000)
        assertEquals(5_000L, ActivitySync.overlapMs(project(late), link))
        assertEquals(0L, ActivitySync.overlapMs(project(video("x", 5)), link))
    }

    @Test
    fun `suggests the time zone when a camera wrote local time as UTC`() {
        // The camera's clock was two hours ahead, the activity's time zone.
        val ahead = video("a", 10, uri = "cam1", recordedAtEpochMs = start + 600_000 + 2 * hour)
        assertEquals(-2 * hour, ActivitySync.suggestOffsetMs(project(ahead), link))
        // Without the time zone, the smallest offset that puts the footage inside the hour-long activity.
        assertEquals(-3 * hour / 2, ActivitySync.suggestOffsetMs(project(ahead), link.copy(utcOffsetMinutes = null)))
        // Half an hour behind.
        val behind = video("a", 10, uri = "cam1", recordedAtEpochMs = start - 20 * 60_000)
        assertEquals(hour / 2, ActivitySync.suggestOffsetMs(project(behind), link.copy(utcOffsetMinutes = null)))
    }

    @Test
    fun `suggests nothing when footage lines up or nothing helps`() {
        assertNull(ActivitySync.suggestOffsetMs(project(a, b), link))
        assertNull(ActivitySync.suggestOffsetMs(project(video("x", 5)), link))
        val days = video("d", 10, uri = "cam1", recordedAtEpochMs = start + 72 * hour)
        assertNull(ActivitySync.suggestOffsetMs(project(days), link))
    }

    @Test
    fun `a photo shows the activity when it was taken`() {
        val taken = photo().copy(takenAtEpochMs = start + 1_000_000)
        assertEquals(start + 1_000_000, ActivitySync.photoMoment(taken, link))
        assertTrue(ActivitySync.photoOverlaps(taken, link))
        assertNull(ActivitySync.photoMoment(photo(), link))
        assertFalse(ActivitySync.photoOverlaps(photo(), link))

        val calibrated = ActivitySync.calibratePhoto(taken, link, start + 1_010_000)
        assertEquals(10_000L, calibrated.offsetMs)
        assertEquals(start + 1_010_000, ActivitySync.photoMoment(taken, calibrated))
        val undated = ActivitySync.calibratePhoto(photo(), link, start + 5_000)
        assertEquals(start + 5_000, ActivitySync.photoMoment(photo(), undated))
    }

    @Test
    fun `suggests a time zone for a photo too`() {
        val ahead = photo().copy(takenAtEpochMs = start + 1_000_000 + 2 * hour)
        assertEquals(-2 * hour, ActivitySync.suggestPhotoOffsetMs(ahead, link))
        assertNull(ActivitySync.suggestPhotoOffsetMs(photo().copy(takenAtEpochMs = start), link))
        assertNull(ActivitySync.suggestPhotoOffsetMs(photo(), link))
    }

    @Test
    fun `tells when the footage was filmed`() {
        val p = project(a, video("x", 5, uri = "undated"), b)
        assertEquals(listOf((start + 600_000)..(start + 610_000), (start + 1_800_000)..(start + 1_820_000)), ActivitySync.filmedSpans(p))
        val set = link.copy(offsetMs = -1_000, anchorsMs = mapOf("undated" to start))
        assertEquals(
            listOf((start + 599_000)..(start + 609_000), start..(start + 5_000), (start + 1_799_000)..(start + 1_819_000)),
            ActivitySync.filmedSpans(p, set),
        )
        assertEquals(emptyList(), ActivitySync.filmedSpans(photo()))
        val taken = photo().copy(takenAtEpochMs = start)
        assertEquals(listOf(start..start), ActivitySync.filmedSpans(taken))
        assertEquals(listOf((start - 1_000)..(start - 1_000)), ActivitySync.filmedSpans(taken, set))
    }

    @Test
    fun `nudging moves all footage, set by hand or not`() {
        val p = project(a, b)
        val set = link.copy(offsetMs = 1_000, anchorsMs = mapOf("cam2" to start))
        val later = ActivitySync.shift(set, 2_000)
        assertEquals(3_000L, later.offsetMs)
        assertEquals(ActivitySync.momentAt(p, set, 0)!! + 2_000, ActivitySync.momentAt(p, later, 0))
        assertEquals(ActivitySync.momentAt(p, set, 12 * SEC)!! + 2_000, ActivitySync.momentAt(p, later, 12 * SEC))
        assertEquals(set, ActivitySync.shift(later, -2_000))
        assertEquals(link, ActivitySync.reset(later))
    }

    @Test
    fun `settings by hand follow a file that was picked again`() {
        val linked = project(a).copy(activity = link.copy(anchorsMs = mapOf("cam1" to start)))
        val moved = VideoEdits.relink(linked, "cam1", video("a", 10, uri = "cam1-new"))
        assertEquals(mapOf("cam1-new" to start), moved.activity?.anchorsMs)

        val pictured = photo().copy(activity = link.copy(anchorsMs = mapOf("content://media/photo" to start)))
        val relinked = PhotoEdits.relink(pictured, "content://media/other", 4000, 3000)
        assertEquals(mapOf("content://media/other" to start), relinked.activity?.anchorsMs)

        assertEquals(link, ActivitySync.relink(link, "cam1", "cam2"))
        val both = link.copy(anchorsMs = mapOf("cam1" to 1L, "cam2" to 2L))
        assertEquals(mapOf("cam2" to 2L), ActivitySync.relink(both, "cam1", "cam2").anchorsMs)
    }
}
