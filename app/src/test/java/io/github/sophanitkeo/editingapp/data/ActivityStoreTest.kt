package io.github.sophanitkeo.editingapp.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.activity.ActivityFileException
import io.github.sophanitkeo.editingapp.core.activity.TestFit
import io.github.sophanitkeo.editingapp.core.model.ActivitySource
import io.github.sophanitkeo.editingapp.core.model.Sport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class ActivityStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val run = TestFit.run()

    private fun projectDir(id: String) = File(tmp.root, id)

    private fun store() = ActivityStore(::projectDir, Dispatchers.Unconfined)

    private fun activityFolder(id: String) = File(projectDir(id), "activity")

    private fun zip(name: String, bytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry(name))
            zip.write(bytes)
            zip.closeEntry()
        }
        return out.toByteArray()
    }

    @Test
    fun keepsTheActivityWithTheProjectAndLinksIt() = runBlocking {
        val store = store()

        val link = store.attach("p1", run, "garmin-42", "Morning run", ActivitySource.GARMIN_CONNECT, 42)

        assertEquals("garmin-42.fit", link.file)
        assertEquals("Morning run", link.name)
        assertEquals(ActivitySource.GARMIN_CONNECT, link.source)
        assertEquals(42L, link.garminActivityId)
        assertEquals(Sport.RUNNING, link.sport)
        assertEquals(TestFit.START_MS, link.startEpochMs)
        assertTrue(link.hasRoute)
        assertTrue(link.hasElevation)
        assertArrayEquals(run, File(activityFolder("p1"), "garmin-42.fit").readBytes())
        assertNotNull(store.cachedTrack("p1", link))
        assertEquals(listOf("garmin-42.fit"), activityFolder("p1").list()!!.toList())
    }

    @Test
    fun unpacksTheArchiveGarminHandsOut() = runBlocking {
        val link = store().attach("p1", zip("123_ACTIVITY.fit", run), "garmin-123", "Run", ActivitySource.GARMIN_CONNECT, 123)

        assertArrayEquals(run, File(activityFolder("p1"), link.file).readBytes())
    }

    @Test
    fun readsTheFileAgainWhenTheTrackIsNotInMemory() = runBlocking {
        val link = store().attach("p1", run, "run", "Run", ActivitySource.FILE)

        val fresh = store()
        assertNull(fresh.cachedTrack("p1", link))
        val track = fresh.track("p1", link)

        assertNotNull(track)
        assertEquals(TestFit.START_MS, track!!.startEpochMs)
        assertNotNull(fresh.cachedTrack("p1", link))
    }

    @Test
    fun anotherActivityOfTheSameNameGetsANumber() = runBlocking {
        val store = store()
        val other = TestFit.activity(points = listOf(TestFit.Point(0, distanceM = 0.0), TestFit.Point(60, distanceM = 200.0)))

        val first = store.attach("p1", run, "run", "Run", ActivitySource.FILE)
        val second = store.attach("p1", other, "run", "Run", ActivitySource.FILE)
        val again = store.attach("p1", run, "run", "Run", ActivitySource.FILE)

        assertEquals("run.fit", first.file)
        assertEquals("run-2.fit", second.file)
        assertEquals("run.fit", again.file)
        assertArrayEquals(run, File(activityFolder("p1"), "run.fit").readBytes())
        assertArrayEquals(other, File(activityFolder("p1"), "run-2.fit").readBytes())
    }

    @Test
    fun keepsNothingThatIsNotAnActivity() = runBlocking {
        try {
            store().attach("p1", "Just some text".toByteArray(), "notes", "Notes", ActivitySource.FILE)
            fail("Expected an ActivityFileException")
        } catch (expected: ActivityFileException) {
        }

        assertTrue(activityFolder("p1").list().isNullOrEmpty())
    }

    @Test
    fun aFileThatIsGoneOrElsewhereReadsAsNothing() = runBlocking {
        val link = store().attach("p1", run, "run", "Run", ActivitySource.FILE)
        File(tmp.root, "elsewhere.fit").writeBytes(run)

        assertNull(store().track("p1", link.copy(file = "../../elsewhere.fit")))
        assertNull(store().track("p2", link))
        File(activityFolder("p1"), "run.fit").delete()
        assertNull(store().track("p1", link))
    }

    @Test
    fun aFileThatIsNoLongerAnActivityReadsAsNothing() = runBlocking {
        val link = store().attach("p1", run, "run", "Run", ActivitySource.FILE)
        File(activityFolder("p1"), "run.fit").writeText("damaged")

        assertNull(store().track("p1", link))
    }

    @Test
    fun pruningDeletesTheFilesNothingUses() = runBlocking {
        val store = store()
        val other = TestFit.activity(points = listOf(TestFit.Point(0, distanceM = 0.0), TestFit.Point(60, distanceM = 200.0)))
        val kept = store.attach("p1", run, "kept", "Run", ActivitySource.FILE)
        val old = store.attach("p1", other, "old", "Run", ActivitySource.FILE)
        store.attach("p2", run, "kept", "Run", ActivitySource.FILE)

        store.prune("p1", keep = kept.file)

        assertEquals(listOf("kept.fit"), activityFolder("p1").list()!!.toList())
        assertNull(store.cachedTrack("p1", old))
        assertFalse(File(activityFolder("p1"), "old.fit").exists())
        // Other projects keep theirs.
        assertTrue(File(activityFolder("p2"), "kept.fit").isFile)

        store.prune("p1", keep = null)
        assertTrue(activityFolder("p1").list().isNullOrEmpty())
    }
}
