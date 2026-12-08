package io.github.sophanitkeo.editingapp.feature.photoeditor

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.CropAspect
import io.github.sophanitkeo.editingapp.core.model.Look
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.SportIcon
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.photo.PhotoEdits
import io.github.sophanitkeo.editingapp.core.photo.PhotoGeometry
import io.github.sophanitkeo.editingapp.core.photo.PhotoOverlays
import io.github.sophanitkeo.editingapp.core.photo.PhotoTemplate
import io.github.sophanitkeo.editingapp.core.photo.PhotoTemplates
import io.github.sophanitkeo.editingapp.core.photo.TemplateWords
import io.github.sophanitkeo.editingapp.core.timeline.History
import io.github.sophanitkeo.editingapp.data.ProjectFactory
import io.github.sophanitkeo.editingapp.data.ProjectRepository
import io.github.sophanitkeo.editingapp.photo.DecodedPhoto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import kotlin.math.abs

/** A panel that takes the tool bar's place while it's open. */
enum class PhotoPanel { CROP, LOOK, TEMPLATES }

data class PhotoEditorUiState(
    val loading: Boolean = true,
    /** The project was deleted or can't be read. */
    val missing: Boolean = false,
    val project: PhotoProject? = null,
    val selectedOverlayId: String? = null,
    val panel: PhotoPanel? = null,
    /** The template whose overlays are on the photo as it made them, if any: trying another replaces them. */
    val template: PhotoTemplate? = null,
    /** The units new stats start in. */
    val units: UnitSystem = UnitSystem.METRIC,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
) {
    val selectedOverlay: OverlayItem? get() = selectedOverlayId?.let { id -> project?.overlays?.firstOrNull { it.id == id } }
}

/** The photo the editor shows, decoded once at about screen size. */
sealed interface PhotoPreviewState {
    data object Loading : PhotoPreviewState

    data class Ready(val photo: DecodedPhoto) : PhotoPreviewState

    /** The photo can't be read: it was moved or deleted, or the app lost access to it. */
    data object Failed : PhotoPreviewState
}

/** Short messages for the snackbar. */
sealed interface PhotoMessage {
    data object SaveFailed : PhotoMessage
}

/**
 * The photo editor's state and edits. Every edit is one of the core's pure functions ([PhotoEdits], [PhotoOverlays],
 * [PhotoTemplates]) applied to the present project in an undo [History], and saved shortly after it happens.
 *
 * Edits made with a finger on the screen (the crop box, sliders, dragging overlays) are continuous: each step starts
 * again from the project as it was when the finger went down, and the whole gesture becomes one undo step when
 * [finishContinuousEdit] is called.
 *
 * When the photo changes shape (a crop or a turn), the overlays follow: a template laid out by the app is laid out
 * again for the new shape, and other overlays move back onto the photo if they'd stick out.
 */
class PhotoEditorViewModel(
    private val projectId: String,
    private val projects: ProjectRepository,
    private val factory: ProjectFactory,
    /** Decodes the photo at [uri] upright, at most `maxLongEdge` pixels on its long edge; null if it can't be read. */
    private val decode: suspend (uri: String, maxLongEdge: Int) -> DecodedPhoto?,
    /** For the last save, which must finish after the editor has closed. */
    private val saveScope: CoroutineScope,
    /** A new overlay moved, if needed, so all of it is on the photo. */
    private val placeNew: (PhotoProject, OverlayItem) -> OverlayItem = { _, overlay -> overlay },
    /** The units new stats start in. */
    private val statsUnits: suspend () -> UnitSystem = { UnitSystem.METRIC },
    /** The words templates start with, for a photo of a sport. */
    private val templateWords: (Sport) -> TemplateWords,
    private val now: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private var history: History<PhotoProject>? = null
    private val present: PhotoProject? get() = history?.present

    /** The history before the continuous edit in progress, or null when there's none. */
    private var continuousBase: History<PhotoProject>? = null

    /**
     * The templates tried, the latest last: their overlays, as long as they're untouched, are laid out again when the
     * photo changes shape and make way for the next template tried, even after an undo brings them back.
     */
    private val tried = ArrayDeque<AppliedTemplate>()

    private var units = UnitSystem.METRIC

    private val _uiState = MutableStateFlow(PhotoEditorUiState())
    val uiState: StateFlow<PhotoEditorUiState> = _uiState.asStateFlow()

    private val _preview = MutableStateFlow<PhotoPreviewState>(PhotoPreviewState.Loading)

    /** The photo to draw. Kept apart from [uiState]: it changes once, when the photo has been read. */
    val preview: StateFlow<PhotoPreviewState> = _preview.asStateFlow()

    private val messages = Channel<PhotoMessage>(Channel.BUFFERED)

    /** One-time messages for the snackbar. */
    val messageFlow: Flow<PhotoMessage> = messages.receiveAsFlow()

    private var saveJob: Job? = null
    private val saveLock = Mutex()
    private var lastSaved: PhotoProject? = null

    init {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        val project = try {
            projects.load(projectId) as? PhotoProject
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't read project $projectId", e)
            null
        }
        if (project == null) {
            _uiState.value = PhotoEditorUiState(loading = false, missing = true)
            _preview.value = PhotoPreviewState.Failed
            return
        }
        units = statsUnits()
        history = History.of(project)
        lastSaved = project
        publish()
        val photo = decode(project.sourceUri, PREVIEW_LONG_EDGE)
        _preview.value = if (photo != null) PhotoPreviewState.Ready(photo) else PhotoPreviewState.Failed
    }

    // ---- Panels and selection -------------------------------------------------------------------

    fun openPanel(panel: PhotoPanel) {
        finishContinuousEdit()
        _uiState.update { it.copy(panel = panel, selectedOverlayId = null) }
    }

    fun closePanel() {
        finishContinuousEdit()
        _uiState.update { it.copy(panel = null) }
    }

    /** Selects an overlay to edit, or none. Overlays can't be picked while the photo is being cropped. */
    fun selectOverlay(overlayId: String?) {
        finishContinuousEdit()
        val overlay = overlayId?.let { id -> present?.overlays?.firstOrNull { it.id == id } }
        _uiState.update { state ->
            when {
                overlay == null -> state.copy(selectedOverlayId = null)
                state.panel == PhotoPanel.CROP -> state
                else -> state.copy(selectedOverlayId = overlay.id, panel = null)
            }
        }
    }

    // ---- Turning, mirroring and cropping --------------------------------------------------------

    fun rotate() {
        edit { reshape(PhotoEdits.rotateClockwise(it), it) }
    }

    fun flip() {
        edit { PhotoEdits.flipHorizontally(it) }
    }

    /** Switches the crop's shape, starting again from the largest crop of that shape. One undo step. */
    fun setCropAspect(aspect: CropAspect) {
        edit { reshape(PhotoEdits.setCropAspect(it, aspect), it) }
    }

    /** Moves or resizes the crop as a finger drags its box: continuous, one undo step per gesture. */
    fun changeCrop(rect: NormalizedRect) {
        editContinuously { reshape(PhotoEdits.setCropRect(it, rect), it) }
    }

    /** The photo as it was taken: no turn, no mirroring, no crop. One undo step. */
    fun resetGeometry() {
        edit { reshape(PhotoEdits.resetGeometry(it), it) }
    }

    // ---- Look -----------------------------------------------------------------------------------

    /** The look as a slider moves: live in the preview, one undo step per gesture. */
    fun changeLook(look: Look) {
        editContinuously { it.copy(look = look) }
    }

    /** A new look at once, as a tap gives: one undo step. */
    fun pickLook(look: Look) {
        edit { it.copy(look = look) }
    }

    // ---- Overlays -------------------------------------------------------------------------------

    fun addText(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        addOverlay(PhotoOverlays.text(factory.id(), trimmed))
    }

    /** A final score: set by set for tennis, a points total for other sports. */
    fun addScoreboard() {
        val project = present ?: return
        addOverlay(PhotoOverlays.scoreboard(factory.id(), project.sport))
    }

    /** The usual stats of the photo's sport. */
    fun addStats() {
        val project = present ?: return
        addOverlay(PhotoOverlays.stats(factory.id(), project.sport, units))
    }

    fun addBadge(badge: Badge) = addOverlay(PhotoOverlays.badge(factory.id(), badge))

    fun addSticker(icon: SportIcon) = addOverlay(PhotoOverlays.sticker(factory.id(), icon))

    private fun addOverlay(overlay: OverlayItem) {
        val project = present ?: return
        val placed = placeNew(project, overlay)
        if (edit { PhotoOverlays.add(it, placed) }) selectOverlay(placed.id)
    }

    /** Replaces an overlay with [overlay], which has the same ID: new text, style or settings. One undo step. */
    fun updateOverlay(overlay: OverlayItem) {
        edit { PhotoOverlays.update(it, overlay) }
    }

    /** Moves, scales or turns an overlay as a finger does: continuous, one undo step per gesture. */
    fun transformOverlay(overlayId: String, transform: Transform) {
        editContinuously { PhotoOverlays.move(it, overlayId, transform) }
    }

    fun deleteSelectedOverlay() {
        val overlayId = _uiState.value.selectedOverlayId ?: return
        edit { PhotoOverlays.remove(it, overlayId) }
        selectOverlay(null)
    }

    // ---- Templates ------------------------------------------------------------------------------

    /**
     * Lays [template] out on the photo, in place of the templates tried before as far as they're untouched: parts of
     * them that were changed stay. Trying the template that's on the photo again takes it away. One undo step.
     */
    fun applyTemplate(template: PhotoTemplate) {
        finishContinuousEdit()
        val project = present ?: return
        val active = activeTemplate(project)
        if (active?.template == template) {
            val ids = active.untouchedIds(project)
            edit { current -> current.copy(overlays = current.overlays.filterNot { it.id in ids }) }
            return
        }
        val untouched = tried.flatMapTo(mutableSetOf()) { it.untouchedIds(project) }
        val words = templateWords(project.sport)
        val overlays = PhotoTemplates.overlays(
            template,
            project.sport,
            PhotoGeometry.shownAspect(project),
            units,
            words,
            factory::id,
        )
        tried.addLast(AppliedTemplate(template, words, units, overlays.map { it.id }))
        if (tried.size > MAX_TEMPLATES_TRIED) tried.removeFirst()
        edit { PhotoOverlays.applyTemplate(it, overlays, replacing = untouched) }
    }

    /** The template tried last of those still on [project] as they were laid out. */
    private fun activeTemplate(project: PhotoProject): AppliedTemplate? =
        tried.lastOrNull { it.untouchedIds(project).isNotEmpty() }

    // ---- Undo and redo --------------------------------------------------------------------------

    fun undo() {
        finishContinuousEdit()
        val current = history ?: return
        if (!current.canUndo) return
        history = current.undo()
        onProjectChanged()
    }

    fun redo() {
        finishContinuousEdit()
        val current = history ?: return
        if (!current.canRedo) return
        history = current.redo()
        onProjectChanged()
    }

    // ---- Saving ---------------------------------------------------------------------------------

    /** Saves right away, for example when the app goes to the background. */
    fun saveNow() {
        saveJob?.cancel()
        saveJob = viewModelScope.launch { save() }
    }

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(SAVE_DELAY_MS)
            save()
        }
    }

    /** Saves the present project if it changed. False when that failed. */
    private suspend fun save(): Boolean = saveLock.withLock {
        val project = present ?: return@withLock false
        if (project == lastSaved) return@withLock true
        try {
            projects.save(project.copy(updatedAtEpochMs = now()))
            lastSaved = project
            true
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't save project $projectId", e)
            messages.trySend(PhotoMessage.SaveFailed)
            false
        }
    }

    override fun onCleared() {
        val project = present
        if (project != null && project != lastSaved) {
            saveScope.launch {
                saveLock.withLock {
                    try {
                        projects.save(project.copy(updatedAtEpochMs = now()))
                    } catch (e: IOException) {
                        Log.w(TAG, "Couldn't save project $projectId on close", e)
                    }
                }
            }
        }
    }

    // ---- Internals ------------------------------------------------------------------------------

    /** Applies a one-step edit. False when it changed nothing. */
    private fun edit(change: (PhotoProject) -> PhotoProject): Boolean {
        finishContinuousEdit()
        val current = history ?: return false
        val updated = change(current.present)
        if (updated == current.present) return false
        history = current.push(updated)
        onProjectChanged()
        return true
    }

    /**
     * Applies one step of a continuous edit to the project as it was when the gesture began. The whole gesture
     * becomes a single undo step on top of the history as it was then.
     */
    private fun editContinuously(change: (PhotoProject) -> PhotoProject) {
        val current = history ?: return
        val base = continuousBase ?: current.also { continuousBase = it }
        val updated = change(base.present)
        if (updated == current.present) return
        history = if (updated == base.present) base else base.push(updated)
        onProjectChanged()
    }

    /** Ends the continuous edit in progress, if any. */
    fun finishContinuousEdit() {
        if (continuousBase == null) return
        continuousBase = null
        publish()
    }

    private fun onProjectChanged() {
        publish()
        scheduleSave()
    }

    /**
     * [changed] with its overlays fitted to its shape, when that differs from [before]'s: templates' overlays, as far
     * as they're untouched, are laid out again; other overlays move back onto the photo if they'd stick out.
     */
    private fun reshape(changed: PhotoProject, before: PhotoProject): PhotoProject {
        if (abs(PhotoGeometry.shownAspect(changed) - PhotoGeometry.shownAspect(before)) < SAME_SHAPE) return changed
        val relaid = HashMap<String, OverlayItem>()
        for (template in tried) {
            val untouched = template.untouchedIds(before)
            if (untouched.isEmpty()) continue
            template.layout(changed).filter { it.id in untouched }.associateByTo(relaid) { it.id }
        }
        return changed.copy(overlays = changed.overlays.map { relaid[it.id] ?: placeNew(changed, it) })
    }

    private fun publish() {
        val current = history ?: return
        _uiState.update { state ->
            val project = current.present
            val selected = state.selectedOverlayId?.takeIf { id -> project.overlays.any { it.id == id } }
            state.copy(
                loading = false,
                missing = false,
                project = project,
                selectedOverlayId = selected,
                template = activeTemplate(project)?.template,
                units = units,
                // Mid-gesture the history is provisional: undo waits until the gesture ends.
                canUndo = current.canUndo && continuousBase == null,
                canRedo = current.canRedo && continuousBase == null,
            )
        }
    }

    /** A template as tried: enough to lay it out again for another shape of photo, with the same IDs. */
    private class AppliedTemplate(
        val template: PhotoTemplate,
        val words: TemplateWords,
        val units: UnitSystem,
        val ids: List<String>,
    ) {
        fun layout(project: PhotoProject): List<OverlayItem> {
            val next = ids.iterator()
            return PhotoTemplates.overlays(template, project.sport, PhotoGeometry.shownAspect(project), units, words) {
                next.next()
            }
        }

        /** The IDs of this template's overlays still on [project] just as it laid them out. */
        fun untouchedIds(project: PhotoProject): Set<String> {
            val laidOut = layout(project).associateBy { it.id }
            return project.overlays.filter { laidOut[it.id] == it }.mapTo(mutableSetOf()) { it.id }
        }
    }

    companion object {
        private const val TAG = "PhotoEditorViewModel"

        /** Wait after the last change before saving. */
        const val SAVE_DELAY_MS: Long = 800L

        /** The preview's long edge in pixels: sharp on a phone's screen, even zoomed in a little by a crop. */
        const val PREVIEW_LONG_EDGE: Int = 2048

        /** Shapes this close count as the same, so rounding doesn't move overlays. */
        private const val SAME_SHAPE = 1e-4f

        /** Older templates tried count as overlays like any other. */
        private const val MAX_TEMPLATES_TRIED = 32
    }
}
