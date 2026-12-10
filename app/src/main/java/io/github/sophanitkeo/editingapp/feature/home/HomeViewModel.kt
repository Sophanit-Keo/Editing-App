package io.github.sophanitkeo.editingapp.feature.home

import android.net.Uri
import android.util.Log
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.sophanitkeo.editingapp.core.model.ImageOverlay
import io.github.sophanitkeo.editingapp.core.model.MediaOverlay
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.Project
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.music.LibrarySong
import io.github.sophanitkeo.editingapp.core.store.ProjectKind
import io.github.sophanitkeo.editingapp.core.store.ProjectSummary
import io.github.sophanitkeo.editingapp.core.template.TemplateMedia
import io.github.sophanitkeo.editingapp.core.template.TemplateWording
import io.github.sophanitkeo.editingapp.core.template.VideoTemplate
import io.github.sophanitkeo.editingapp.core.template.VideoTemplates
import io.github.sophanitkeo.editingapp.data.AppSettings
import io.github.sophanitkeo.editingapp.data.ProbedMedia
import io.github.sophanitkeo.editingapp.data.ProjectFactory
import io.github.sophanitkeo.editingapp.data.ProjectNames
import io.github.sophanitkeo.editingapp.data.ProjectRepository
import io.github.sophanitkeo.editingapp.data.SettingsRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.IOException
import java.time.ZoneId

data class HomeUiState(
    val projects: List<ProjectSummary> = emptyList(),
    /** False until the saved projects have been read once. */
    val loaded: Boolean = false,
    val sport: Sport = Sport.RUNNING,
    val importing: Boolean = false,
)

sealed interface HomeEvent {
    data class OpenProject(val kind: ProjectKind, val id: String) : HomeEvent

    /** Some picked files couldn't be read; the project was created without them. */
    data class ImportSkipped(val count: Int) : HomeEvent

    /** None of the picked files could be read. */
    data object ImportFailed : HomeEvent

    /** A new or renamed project couldn't be saved, usually because the phone is full. */
    data object SaveFailed : HomeEvent

    data object OpenFailed : HomeEvent
}

class HomeViewModel(
    private val projects: ProjectRepository,
    private val settings: SettingsRepository,
    private val factory: ProjectFactory,
    private val probe: suspend (Uri) -> ProbedMedia?,
    /** Keeps access to a picked file after the app restarts. */
    private val keepAccess: (Uri) -> Unit,
    /** Gives back access to files no project uses any more. */
    private val releaseAccess: (Uri) -> Unit,
    private val defaultName: (Sport) -> String,
    /** The words video templates start with, for a sport, in the app's language. */
    private val templateWording: (Sport) -> TemplateWording,
    /** The name of a new video made from a template. */
    private val templateName: (VideoTemplate) -> String,
    /** The phone's time zone, for the months and days footage was taken on. */
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val now: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val importing = MutableStateFlow(false)
    private val events = Channel<HomeEvent>(Channel.BUFFERED)

    val uiState: StateFlow<HomeUiState> =
        combine(projects.summaries, settings.settings, importing) { list, appSettings, isImporting ->
            HomeUiState(projects = list, loaded = true, sport = appSettings.sport, importing = isImporting)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), HomeUiState())

    /** One-time events for the screen: navigation and messages. */
    val eventFlow: Flow<HomeEvent> = events.receiveAsFlow()

    fun selectSport(sport: Sport) {
        viewModelScope.launch { settings.setSport(sport) }
    }

    /** Creates a video project from picked videos and photos, in the order they were picked. */
    fun importVideo(uris: List<Uri>) = import(uris) { media, appSettings ->
        factory.videoProject(defaultName(appSettings.sport), appSettings.sport, media)
    }

    /** Creates a photo project from a picked image. */
    fun importPhoto(uri: Uri?) = import(listOfNotNull(uri)) { media, appSettings ->
        factory.photoProject(defaultName(appSettings.sport), appSettings.sport, media.first())
    }

    /** Makes a video in the shape of [template] from picked photos and videos, set to [song], and opens it. */
    fun makeFromTemplate(template: VideoTemplate, song: LibrarySong, uris: List<Uri>) = import(uris) { media, appSettings ->
        VideoTemplates.build(
            template = template,
            media = media.map { TemplateMedia(it.uri, it.kind, it.durationUs, it.info, it.recordedAtEpochMs) },
            song = song,
            sport = appSettings.sport,
            words = templateWording(appSettings.sport),
            zone = zone(),
            id = factory.id(),
            name = templateName(template),
            nowEpochMs = now(),
            units = appSettings.units,
            newId = factory::id,
        )
    }

    private fun import(uris: List<Uri>, create: (List<ProbedMedia>, AppSettings) -> Project) {
        if (uris.isEmpty() || importing.value) return
        importing.value = true
        viewModelScope.launch {
            try {
                // Reading many large files at once gains nothing, so a few at a time.
                val limit = Semaphore(PROBE_PARALLELISM)
                val media = uris.map { uri -> async { limit.withPermit { probe(uri) } } }.awaitAll().filterNotNull()
                if (media.isEmpty()) {
                    events.send(HomeEvent.ImportFailed)
                    return@launch
                }
                val project = create(media, settings.settings.first())
                if (!save(project)) return@launch
                // Only the files the project uses: a template leaves out videos too short to cut to the beat.
                val used = mediaUris(project)
                media.filter { it.uri in used }.forEach { keepAccess(it.uri.toUri()) }
                val skipped = uris.size - media.size
                if (skipped > 0) events.send(HomeEvent.ImportSkipped(skipped))
                events.send(HomeEvent.OpenProject(project.kind, project.id))
            } finally {
                importing.value = false
            }
        }
    }

    fun open(summary: ProjectSummary) {
        events.trySend(HomeEvent.OpenProject(summary.kind, summary.id))
    }

    fun rename(id: String, name: String) {
        val cleaned = ProjectNames.clean(name) ?: return
        viewModelScope.launch {
            val project = loadOrNull(id) ?: return@launch
            val renamed = when (project) {
                is VideoProject -> project.copy(name = cleaned, updatedAtEpochMs = now())
                is PhotoProject -> project.copy(name = cleaned, updatedAtEpochMs = now())
            }
            save(renamed)
        }
    }

    /** Saves [project], or tells the screen it couldn't. */
    private suspend fun save(project: Project): Boolean = try {
        projects.save(project)
        true
    } catch (e: IOException) {
        Log.w(TAG, "Couldn't save project ${project.id}", e)
        events.send(HomeEvent.SaveFailed)
        false
    }

    fun delete(id: String) {
        viewModelScope.launch {
            val project = loadOrNull(id)
            projects.delete(id)
            if (project != null) releaseUnused(project)
        }
    }

    /** Gives back file access that only the deleted project used, so the system's limit isn't reached. */
    private suspend fun releaseUnused(deleted: Project) {
        val stillUsed = projects.summaries.first()
            .mapNotNull { loadOrNull(it.id) }
            .flatMapTo(HashSet()) { mediaUris(it) }
        (mediaUris(deleted) - stillUsed).forEach { releaseAccess(it.toUri()) }
    }

    private suspend fun loadOrNull(id: String): Project? = try {
        projects.load(id)
    } catch (e: Exception) {
        Log.w(TAG, "Couldn't read project $id", e)
        events.send(HomeEvent.OpenFailed)
        null
    }

    companion object {
        private const val TAG = "HomeViewModel"
        private const val STOP_TIMEOUT_MS = 5_000L
        private const val PROBE_PARALLELISM = 3

        /** Every gallery file a project points to. Files inside the app's own storage are left out. */
        fun mediaUris(project: Project): Set<String> = when (project) {
            is VideoProject -> buildSet {
                project.clips.forEach { clip ->
                    add(clip.uri)
                    clip.frozenFrom?.let { add(it.uri) }
                }
                project.music?.let { add(it.uri) }
                project.overlays.forEach { if (it is MediaOverlay) add(it.uri) }
            }
            is PhotoProject -> buildSet {
                add(project.sourceUri)
                project.overlays.forEach { if (it is ImageOverlay) add(it.sourceUri) }
            }
        }.filterTo(HashSet()) { it.startsWith("content://") }

        private val Project.kind: ProjectKind
            get() = when (this) {
                is VideoProject -> ProjectKind.VIDEO
                is PhotoProject -> ProjectKind.PHOTO
            }
    }
}
