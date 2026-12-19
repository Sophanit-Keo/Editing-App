package io.github.sophanitkeo.editingapp.core.activity

import io.github.sophanitkeo.editingapp.core.model.ActivitySource
import io.github.sophanitkeo.editingapp.core.model.Sport
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ActivityFilesTest {

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, bytes) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test
    fun `opens a FIT file as it is`() {
        val fit = TestFit.run()
        val file = ActivityFiles.open(fit)
        assertEquals(ActivityFormat.FIT, file.format)
        assertContentEquals(fit, file.bytes)
        assertEquals(Sport.RUNNING, ActivityFiles.read(fit).sport)
    }

    @Test
    fun `unpacks Garmin Connect's download, a ZIP holding the original file`() {
        val fit = TestFit.run()
        val download = zip("readme.txt" to "hello".toByteArray(), "folder/123456789_ACTIVITY.fit" to fit)
        val file = ActivityFiles.open(download)
        assertEquals(ActivityFormat.FIT, file.format)
        assertContentEquals(fit, file.bytes)
        assertEquals(1620.0, ActivityFiles.read(download).summary.distanceM)
    }

    @Test
    fun `rejects files that hold no activity`() {
        assertFailsWith<ActivityFileException> { ActivityFiles.open("<html>Sign in</html>".toByteArray()) }
        assertFailsWith<ActivityFileException> { ActivityFiles.open(zip("notes.txt" to "no".toByteArray())) }
        assertFailsWith<ActivityFileException> { ActivityFiles.open(ByteArray(0)) }
        assertNull(ActivityFiles.formatOf("PK".toByteArray()))
    }

    @Test
    fun `rejects a damaged archive`() {
        val download = zip("a.fit" to TestFit.run())
        val damaged = download.copyOf(40)
        assertFailsWith<ActivityFileException> { ActivityFiles.open(damaged) }
    }

    @Test
    fun `names activity files safely`() {
        assertEquals("garmin-123.fit", ActivityFiles.fileName(ActivityFormat.FIT, "garmin-123"))
        assertEquals("etcpasswd.fit", ActivityFiles.fileName(ActivityFormat.FIT, "../../etc/passwd"))
        assertEquals("activity.fit", ActivityFiles.fileName(ActivityFormat.FIT, "../"))
    }

    @Test
    fun `links a project to an activity with its totals`() {
        val track = ActivityFiles.read(TestFit.run())
        val link = ActivityFiles.linkTo(track, "garmin-42.fit", "Morning Run", ActivitySource.GARMIN_CONNECT, 42L)
        assertEquals("garmin-42.fit", link.file)
        assertEquals("Morning Run", link.name)
        assertEquals(42L, link.garminActivityId)
        assertEquals(Sport.RUNNING, link.sport)
        assertEquals(track.startEpochMs, link.startEpochMs)
        assertEquals(track.endEpochMs, link.endEpochMs)
        assertEquals(120, link.utcOffsetMinutes)
        assertEquals(track.summary, link.summary)
        assertTrue(link.hasRoute)
        assertTrue(link.hasElevation)
        assertEquals(0L, link.offsetMs)
        // Without a name of its own, the activity is called what the file calls it.
        assertEquals("Run", ActivityFiles.linkTo(track, "a.fit", " ", ActivitySource.FILE).name)
    }
}
