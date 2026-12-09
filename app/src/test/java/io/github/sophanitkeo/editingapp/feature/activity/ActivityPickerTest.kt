package io.github.sophanitkeo.editingapp.feature.activity

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.activity.TestFit
import io.github.sophanitkeo.editingapp.core.model.ActivitySource
import io.github.sophanitkeo.editingapp.data.ActivityStore
import io.github.sophanitkeo.editingapp.garmin.GarminActivity
import io.github.sophanitkeo.editingapp.garmin.GarminClient
import io.github.sophanitkeo.editingapp.garmin.GarminException
import io.github.sophanitkeo.editingapp.garmin.GarminProblem
import io.github.sophanitkeo.editingapp.garmin.GarminSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class ActivityPickerTest {
    @get:Rule
    val tmp = TemporaryFolder()

    /** Garmin Connect with [all] activities, newest first, taking the key "good" only. */
    private class FakeGarmin(connected: Boolean = true) : GarminSource {
        override val connected = MutableStateFlow(connected)
        var all: List<GarminActivity> = emptyList()
        val searches = mutableListOf<List<Any?>>()
        var listProblem: GarminProblem? = null
        var files: Map<Long, ByteArray> = emptyMap()
        var keyCheck: CompletableDeferred<Unit>? = null

        override suspend fun connect(key: String) {
            keyCheck?.await()
            if (key != "good") throw GarminException(GarminProblem.KEY_REJECTED)
            connected.value = true
        }

        override suspend fun disconnect() {
            connected.value = false
        }

        override suspend fun activities(start: Int, limit: Int, from: LocalDate?, to: LocalDate?): List<GarminActivity> {
            searches += listOf(start, limit, from, to)
            listProblem?.let { throw GarminException(it) }
            return all.drop(start).take(limit)
        }

        override suspend fun download(id: Long): ByteArray = files[id] ?: throw GarminException(GarminProblem.NOT_FOUND)
    }

    private val garmin = FakeGarmin()
    private val picked = mutableMapOf<String, () -> ActivityPicker.PickedFile>()
    private val linked = mutableListOf<ActivityPicker.Linked>()

    /** Footage filmed during the test run: from its second minute to its third. */
    private val footage = listOf(TestFit.START_MS + 60_000..TestFit.START_MS + 120_000)

    private val during = GarminActivity(1, "Morning run", "running", startEpochMs = TestFit.START_MS, durationS = 600.0)
    private val later = GarminActivity(2, "Evening ride", "road_biking", startEpochMs = TestFit.START_MS + 10 * HOUR_MS, durationS = 3600.0)

    /**
     * The picker works in [TestScope.backgroundScope], whose coroutines `advanceUntilIdle` leaves alone, so the tests
     * let them run with `runCurrent`: nothing in the picker waits on time.
     */
    private fun TestScope.picker(): ActivityPicker {
        val io = StandardTestDispatcher(testScheduler)
        val store = ActivityStore({ File(tmp.root, it) }, io)
        return ActivityPicker(backgroundScope, garmin, store) { uri -> picked.getValue(uri)() }
    }

    @Test
    fun listsActivitiesOnTheFootageDaysAndMarksThoseGoingOnWhileFilming() = runTest {
        garmin.all = listOf(later, during)
        val picker = picker()

        picker.open(footage, ZoneOffset.UTC)
        runCurrent()

        val state = picker.state.value
        assertTrue(state.open)
        assertEquals(LocalDate.of(2026, 10, 3)..LocalDate.of(2026, 10, 5), state.footageDays)
        assertEquals(listOf<Any?>(0, GarminClient.PAGE_SIZE, LocalDate.of(2026, 10, 3), LocalDate.of(2026, 10, 5)), garmin.searches.single())
        assertEquals(listOf(later, during), state.list.activities)
        assertEquals(setOf(1L), state.matching)
        assertTrue(state.list.complete)
        assertTrue(state.filtered)
    }

    @Test
    fun listsAllActivitiesWhenAsked() = runTest {
        garmin.all = listOf(later, during)
        val picker = picker()
        picker.open(footage, ZoneOffset.UTC)
        runCurrent()

        picker.showFootageDaysOnly(false)
        runCurrent()

        assertEquals(listOf<Any?>(0, GarminClient.PAGE_SIZE, null, null), garmin.searches.last())
        assertFalse(picker.state.value.filtered)
    }

    @Test
    fun footageWithoutARecordingTimeListsAllActivities() = runTest {
        val picker = picker()

        picker.open(emptyList(), ZoneOffset.UTC)
        runCurrent()

        assertNull(picker.state.value.footageDays)
        assertEquals(listOf<Any?>(0, GarminClient.PAGE_SIZE, null, null), garmin.searches.single())
    }

    @Test
    fun loadsPageAfterPage() = runTest {
        garmin.all = (1L..25L).map { GarminActivity(it, "Activity $it") }
        val picker = picker()
        picker.open(emptyList(), ZoneOffset.UTC)
        runCurrent()
        assertEquals(20, picker.state.value.list.activities.size)
        assertFalse(picker.state.value.list.complete)

        picker.loadMore()
        runCurrent()

        assertEquals(20, garmin.searches.last()[0])
        assertEquals((1L..25L).toList(), picker.state.value.list.activities.map { it.id })
        assertTrue(picker.state.value.list.complete)
        // Nothing more to load.
        picker.loadMore()
        runCurrent()
        assertEquals(2, garmin.searches.size)
    }

    @Test
    fun saysWhyTheListCantBeLoadedAndTriesAgain() = runTest {
        garmin.listProblem = GarminProblem.OFFLINE
        val picker = picker()
        picker.open(footage, ZoneOffset.UTC)
        runCurrent()
        assertEquals(GarminProblem.OFFLINE, picker.state.value.list.problem)
        assertFalse(picker.state.value.list.loading)

        garmin.listProblem = null
        garmin.all = listOf(during)
        picker.reload()
        runCurrent()

        assertNull(picker.state.value.list.problem)
        assertEquals(listOf(during), picker.state.value.list.activities)
    }

    @Test
    fun withoutAKeyNothingIsListedUntilOneIsTypedIn() = runTest {
        garmin.connected.value = false
        garmin.all = listOf(during)
        val picker = picker()
        picker.open(footage, ZoneOffset.UTC)
        runCurrent()
        assertFalse(picker.state.value.connected)
        assertTrue(garmin.searches.isEmpty())

        picker.enterKey()
        picker.connect("bad")
        runCurrent()
        assertEquals(KeyEntryState(open = true, problem = GarminProblem.KEY_REJECTED), picker.state.value.key)

        picker.connect("good")
        runCurrent()
        val state = picker.state.value
        assertTrue(state.connected)
        assertEquals(KeyEntryState(), state.key)
        assertEquals(listOf(during), state.list.activities)
    }

    @Test
    fun aNewKeyInPlaceOfOneGarminTurnsDownLoadsTheListAgain() = runTest {
        garmin.listProblem = GarminProblem.KEY_REJECTED
        val picker = picker()
        picker.open(footage, ZoneOffset.UTC)
        runCurrent()
        assertEquals(GarminProblem.KEY_REJECTED, picker.state.value.list.problem)

        garmin.listProblem = null
        garmin.all = listOf(during)
        picker.enterKey()
        picker.connect("good")
        runCurrent()

        assertFalse(picker.state.value.key.open)
        assertEquals(listOf(during), picker.state.value.list.activities)
    }

    @Test
    fun aKeyCheckedAfterTheDialogClosedDoesNotOpenItAgain() = runTest {
        garmin.connected.value = false
        val check = CompletableDeferred<Unit>()
        garmin.keyCheck = check
        val picker = picker()
        picker.open(footage, ZoneOffset.UTC)
        picker.enterKey()
        picker.connect("bad")
        runCurrent()
        assertTrue(picker.state.value.key.checking)

        picker.closeKeyEntry()
        check.complete(Unit)
        runCurrent()

        assertEquals(KeyEntryState(), picker.state.value.key)
    }

    @Test
    fun disconnectingEmptiesTheList() = runTest {
        garmin.all = listOf(during)
        val picker = picker()
        picker.open(footage, ZoneOffset.UTC)
        runCurrent()

        garmin.connected.value = false
        runCurrent()

        assertFalse(picker.state.value.connected)
        assertTrue(picker.state.value.list.activities.isEmpty())
    }

    @Test
    fun linksAGarminActivityKeptWithTheProject() = runTest {
        garmin.all = listOf(during)
        garmin.files = mapOf(1L to TestFit.run())
        val picker = picker()
        picker.open(footage, ZoneOffset.UTC)
        runCurrent()

        picker.pickGarmin("p1", during) { linked += it }
        assertEquals(1L, picker.state.value.linking)
        runCurrent()

        val result = linked.single()
        assertEquals("garmin-1.fit", result.link.file)
        assertEquals("Morning run", result.link.name)
        assertEquals(ActivitySource.GARMIN_CONNECT, result.link.source)
        assertEquals(1L, result.link.garminActivityId)
        assertNotNull(result.track)
        assertTrue(File(tmp.root, "p1/activity/garmin-1.fit").isFile)
        val state = picker.state.value
        assertFalse(state.open)
        assertNull(state.linking)
    }

    @Test
    fun saysWhyAGarminActivityCantBeLinked() = runTest {
        garmin.files = mapOf(1L to "<html>Maintenance</html>".toByteArray())
        val picker = picker()
        picker.open(footage, ZoneOffset.UTC)
        runCurrent()

        picker.pickGarmin("p1", during) { linked += it }
        runCurrent()
        assertEquals(LinkProblem.NotAnActivity, picker.state.value.problem)

        picker.pickGarmin("p1", later) { linked += it }
        runCurrent()
        assertEquals(LinkProblem.Garmin(GarminProblem.NOT_FOUND), picker.state.value.problem)

        assertTrue(linked.isEmpty())
        assertTrue(picker.state.value.open)
        assertNull(picker.state.value.linking)
    }

    @Test
    fun linksAnActivityFile() = runTest {
        picked["content://files/run"] = { ActivityPicker.PickedFile("Track meet.fit", TestFit.run()) }
        val picker = picker()
        picker.open(footage, ZoneOffset.UTC)

        picker.pickFile("p1", "content://files/run") { linked += it }
        assertEquals(ActivitySheetState.FILE, picker.state.value.linking)
        runCurrent()

        val result = linked.single()
        assertEquals("Track meet", result.link.name)
        assertEquals("Trackmeet.fit", result.link.file)
        assertEquals(ActivitySource.FILE, result.link.source)
        assertNull(result.link.garminActivityId)
    }

    @Test
    fun saysWhenAFileCantBeRead() = runTest {
        picked["content://files/gone"] = { throw IOException("Gone") }
        val picker = picker()
        picker.open(footage, ZoneOffset.UTC)

        picker.pickFile("p1", "content://files/gone") { linked += it }
        runCurrent()

        assertEquals(LinkProblem.FileUnreadable, picker.state.value.problem)
        assertTrue(linked.isEmpty())
    }

    private companion object {
        const val HOUR_MS = 60 * 60 * 1000L
    }
}
