package io.github.sophanitkeo.editingapp.feature.home

import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.MediaKind
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.StatsOverlay
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.music.MusicLibrary
import io.github.sophanitkeo.editingapp.core.store.ProjectKind
import io.github.sophanitkeo.editingapp.core.store.ProjectStore
import io.github.sophanitkeo.editingapp.core.template.TemplateWording
import io.github.sophanitkeo.editingapp.core.template.VideoTemplate
import io.github.sophanitkeo.editingapp.data.ProbedMedia
import io.github.sophanitkeo.editingapp.data.ProjectFactory
import io.github.sophanitkeo.editingapp.data.ProjectRepository
import io.github.sophanitkeo.editingapp.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class HomeViewModelTest {
    @get:Rule
    val tmp = TemporaryFolder()

    // Everything, including DataStore, runs on one test scheduler, so advanceUntilIdle() finishes all work.
    private val dispatcher = StandardTestDispatcher()
    private val dataStoreScope = CoroutineScope(dispatcher + SupervisorJob())
    private lateinit var projects: ProjectRepository
    private lateinit var settings: SettingsRepository
    private val kept = mutableListOf<Uri>()
    private val released = mutableListOf<Uri>()
    private var nextId = 0

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        projects = ProjectRepository(ProjectStore(File(tmp.root, "projects")), dispatcher)
        val dataStore = PreferenceDataStoreFactory.create(scope = dataStoreScope) { File(tmp.root, "settings.preferences_pb") }
        settings = SettingsRepository(dataStore, defaultUnits = UnitSystem.METRIC)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        dataStoreScope.cancel()
    }

    private fun video(uri: Uri, seconds: Long) =
        ProbedMedia(uri.toString(), MediaKind.VIDEO, seconds * 1_000_000, MediaInfo(1920, 1080, frameRate = 60f), null)

    private fun image(uri: Uri) = ProbedMedia(uri.toString(), MediaKind.IMAGE, 0, MediaInfo(4000, 3000, rotationDegrees = 90), null)

    private fun viewModel(media: Map<Uri, ProbedMedia>) = HomeViewModel(
        projects = projects,
        settings = settings,
        factory = ProjectFactory(newId = { "id${nextId++}" }, now = { 1_000L }),
        probe = { media[it] },
        keepAccess = { kept += it },
        releaseAccess = { released += it },
        defaultName = { sport -> "New ${sport.name.lowercase()}" },
        templateWording = { sport -> Words(sport) },
        templateName = { "${it.name.lowercase()} video" },
        zone = { ZoneOffset.UTC },
        now = { 2_000L },
    )

    /** Template words that say what they're for. */
    private class Words(sport: Sport) : TemplateWording {
        override val yearSubtitle = "Year"
        override fun month(month: Int) = "Month $month"
        override fun nextYear(year: Int) = "Next $year"
        override val raceDay = "Race day"
        override val eventName = "${sport.name.lowercase()} event"
        override fun date(epochMs: Long) = "Day $epochMs"
        override val personalBest = "PB"
    }

    /** 2026, [month] and [day], at 9:00 UTC. */
    private fun day(month: Int, day: Int): Long = LocalDateTime.of(2026, month, day, 9, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    @Test
    fun `importing videos creates a project in the picked order and opens it`() = runTest(dispatcher) {
        val a = Uri.parse("content://media/a")
        val broken = Uri.parse("content://media/broken")
        val b = Uri.parse("content://media/b")
        settings.setSport(Sport.TENNIS)
        advanceUntilIdle()
        val vm = viewModel(mapOf(a to video(a, 10), b to image(b)))

        vm.importVideo(listOf(a, broken, b))

        val events = mutableListOf<HomeEvent>()
        repeat(2) { events += vm.eventFlow.first() }
        assertEquals(HomeEvent.ImportSkipped(1), events[0])
        val open = events[1] as HomeEvent.OpenProject
        assertEquals(ProjectKind.VIDEO, open.kind)
        val project = projects.load(open.id) as VideoProject
        assertEquals(listOf(a.toString(), b.toString()), project.clips.map { it.uri })
        assertEquals(listOf(MediaKind.VIDEO, MediaKind.IMAGE), project.clips.map { it.kind })
        assertEquals(10_000_000L, project.clips[0].trimEndUs)
        assertEquals(Sport.TENNIS, project.sport)
        assertEquals("New tennis", project.name)
        assertEquals(listOf(a, b), kept)
    }

    @Test
    fun `a template makes its video from what's picked, keeps access to what it uses, and opens it`() = runTest(dispatcher) {
        val march = Uri.parse("content://media/march")
        val january = Uri.parse("content://media/january")
        val blip = Uri.parse("content://media/blip")
        val broken = Uri.parse("content://media/broken")
        settings.setSport(Sport.CYCLING)
        settings.setUnits(UnitSystem.IMPERIAL)
        advanceUntilIdle()
        val vm = viewModel(
            mapOf(
                march to video(march, 10).copy(recordedAtEpochMs = day(3, 14)),
                january to image(january).copy(recordedAtEpochMs = day(1, 2)),
                // Too short to fill a beat even in slow motion.
                blip to ProbedMedia(blip.toString(), MediaKind.VIDEO, 50_000, MediaInfo(1920, 1080), day(2, 1)),
            ),
        )

        vm.makeFromTemplate(VideoTemplate.RACE_DAY, MusicLibrary.BRAVERY_RUN, listOf(march, broken, january, blip))

        assertEquals(HomeEvent.ImportSkipped(1), vm.eventFlow.first())
        val open = vm.eventFlow.first() as HomeEvent.OpenProject
        assertEquals(ProjectKind.VIDEO, open.kind)
        val project = projects.load(open.id) as VideoProject
        assertEquals("race_day video", project.name)
        assertEquals(Sport.CYCLING, project.sport)
        // Oldest first, and the blip left out.
        assertEquals(listOf(january.toString(), march.toString()), project.clips.map { it.uri })
        assertEquals(MusicLibrary.BRAVERY_RUN.uri, project.music?.uri)
        assertEquals("cycling event", project.overlays.filterIsInstance<TextOverlay>().first().text)
        assertEquals(UnitSystem.IMPERIAL, project.overlays.filterIsInstance<StatsOverlay>().single().units)
        assertEquals(listOf(march, january), kept)
    }

    @Test
    fun `importing a photo stores its size as seen`() = runTest(dispatcher) {
        val p = Uri.parse("content://media/p")
        val vm = viewModel(mapOf(p to image(p)))

        vm.importPhoto(p)

        val open = vm.eventFlow.first() as HomeEvent.OpenProject
        assertEquals(ProjectKind.PHOTO, open.kind)
        val project = projects.load(open.id) as PhotoProject
        // The EXIF rotation of 90° turns 4000x3000 into a 3000x4000 portrait.
        assertEquals(3000, project.sourceWidth)
        assertEquals(4000, project.sourceHeight)
        assertEquals(Sport.RUNNING, project.sport)
    }

    @Test
    fun `nothing readable reports a failure and saves nothing`() = runTest(dispatcher) {
        val vm = viewModel(emptyMap())

        vm.importVideo(listOf(Uri.parse("content://media/x")))

        assertEquals(HomeEvent.ImportFailed, vm.eventFlow.first())
        assertTrue(projects.summaries.first().isEmpty())
        assertTrue(kept.isEmpty())
    }

    @Test
    fun `a new project that can't be saved says so, and keeps no access`() = runTest(dispatcher) {
        // A file where the projects folder goes: nothing can be saved, as on a full phone.
        projects = ProjectRepository(ProjectStore(tmp.newFile("projects-full")), dispatcher)
        val p = Uri.parse("content://media/p")
        val vm = viewModel(mapOf(p to image(p)))

        vm.importPhoto(p)

        assertEquals(HomeEvent.SaveFailed, vm.eventFlow.first())
        assertTrue(kept.isEmpty())
    }

    @Test
    fun `a rename that can't be saved says so, and the name stays`() = runTest(dispatcher) {
        val p = Uri.parse("content://media/p")
        val vm = viewModel(mapOf(p to image(p)))
        vm.importPhoto(p)
        val open = vm.eventFlow.first() as HomeEvent.OpenProject
        // A folder where the save writes first.
        File(tmp.root, "projects/${open.id}/project.json.tmp").mkdirs()

        vm.rename(open.id, "Race day")

        assertEquals(HomeEvent.SaveFailed, vm.eventFlow.first())
        assertEquals("New running", projects.load(open.id)?.name)
    }

    @Test
    fun `deleting gives back access to files no other project uses`() = runTest(dispatcher) {
        val shared = Uri.parse("content://media/shared")
        val own = Uri.parse("content://media/own")
        val vm = viewModel(mapOf(shared to video(shared, 5), own to video(own, 5)))
        vm.importVideo(listOf(shared, own))
        val first = (vm.eventFlow.first() as HomeEvent.OpenProject).id
        vm.importVideo(listOf(shared))
        val second = (vm.eventFlow.first() as HomeEvent.OpenProject).id

        vm.delete(first)
        advanceUntilIdle()

        assertNull(projects.load(first))
        assertEquals(listOf(own), released)
        vm.delete(second)
        advanceUntilIdle()
        assertEquals(listOf(own, shared), released)
    }

    @Test
    fun `renaming trims the name and ignores blank names`() = runTest(dispatcher) {
        val a = Uri.parse("content://media/a")
        val vm = viewModel(mapOf(a to video(a, 3)))
        vm.importVideo(listOf(a))
        val id = (vm.eventFlow.first() as HomeEvent.OpenProject).id

        vm.rename(id, "   City   10K   ")
        advanceUntilIdle()
        assertEquals("City 10K", projects.load(id)?.name)
        assertEquals(2_000L, projects.load(id)?.updatedAtEpochMs)

        vm.rename(id, "   ")
        advanceUntilIdle()
        assertEquals("City 10K", projects.load(id)?.name)
    }

    @Test
    fun `the screen state lists projects and the chosen sport`() = runTest(dispatcher) {
        val a = Uri.parse("content://media/a")
        val vm = viewModel(mapOf(a to video(a, 3)))
        vm.importVideo(listOf(a))
        vm.eventFlow.first()
        vm.selectSport(Sport.CYCLING)

        val state = vm.uiState.first { it.loaded && it.sport == Sport.CYCLING && it.projects.isNotEmpty() }
        assertEquals(1, state.projects.size)
        assertEquals(1, state.projects[0].clipCount)
    }
}
