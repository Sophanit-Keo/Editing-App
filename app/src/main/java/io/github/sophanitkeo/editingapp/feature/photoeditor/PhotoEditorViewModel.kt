package io.github.sophanitkeo.editingapp.feature.photoeditor

import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.sophanitkeo.editingapp.core.activity.ActivityEdits
import io.github.sophanitkeo.editingapp.core.activity.ActivityStats
import io.github.sophanitkeo.editingapp.core.activity.ActivitySync
import io.github.sophanitkeo.editingapp.core.activity.ActivityTrack
import io.github.sophanitkeo.editingapp.core.model.ActivityLink
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.CropAspect
import io.github.sophanitkeo.editingapp.core.model.FocusEffect
import io.github.sophanitkeo.editingapp.core.model.FocusMode
import io.github.sophanitkeo.editingapp.core.model.GifStyle
import io.github.sophanitkeo.editingapp.core.model.ImageOverlay
import io.github.sophanitkeo.editingapp.core.model.Look
import io.github.sophanitkeo.editingapp.core.model.MediaKind
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.model.PhotoExportSettings
import io.github.sophanitkeo.editingapp.core.model.PhotoFormat
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.RouteStyle
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.SportIcon
import io.github.sophanitkeo.editingapp.core.model.StatField
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.photo.ImageLayers
import io.github.sophanitkeo.editingapp.core.photo.PhotoEdits
import io.github.sophanitkeo.editingapp.core.photo.PhotoGeometry
import io.github.sophanitkeo.editingapp.core.photo.PhotoGif
import io.github.sophanitkeo.editingapp.core.photo.PhotoLayers
import io.github.sophanitkeo.editingapp.core.photo.PhotoOverlays
import io.github.sophanitkeo.editingapp.core.photo.PhotoTemplate
import io.github.sophanitkeo.editingapp.core.photo.PhotoTemplates
import io.github.sophanitkeo.editingapp.core.photo.TemplateWords
import io.github.sophanitkeo.editingapp.core.sports.SportDefaults
import io.github.sophanitkeo.editingapp.core.template.TextPreset
import io.github.sophanitkeo.editingapp.core.template.TextPresets
import io.github.sophanitkeo.editingapp.core.timeline.History
import io.github.sophanitkeo.editingapp.data.ProbedMedia
import io.github.sophanitkeo.editingapp.data.ProjectFactory
import io.github.sophanitkeo.editingapp.data.ProjectRepository
import io.github.sophanitkeo.editingapp.export.SavedPhoto
import io.github.sophanitkeo.editingapp.feature.activity.ActivityPicker
import io.github.sophanitkeo.editingapp.feature.activity.ActivityServices
import io.github.sophanitkeo.editingapp.garmin.GarminActivity
import io.github.sophanitkeo.editingapp.photo.DecodedPhoto
import io.github.sophanitkeo.editingapp.photo.FocusPainter
import io.github.sophanitkeo.editingapp.photo.LayerMasks
import io.github.sophanitkeo.editingapp.photo.LayerPictures
import io.github.sophanitkeo.editingapp.photo.PhotoExportException
import io.github.sophanitkeo.editingapp.photo.PhotoExportFailure
import io.github.sophanitkeo.editingapp.photo.SubjectMask
import io.github.sophanitkeo.editingapp.photo.SubjectMasker
import io.github.sophanitkeo.editingapp.render.LayerPicture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.math.abs
import kotlin.math.roundToLong

/** A panel that takes the tool bar's place while it's open. */
enum class PhotoPanel {
    CROP,
    LOOK,
    FOCUS,
    TEMPLATES,
    ACTIVITY,
    LAYERS,

    /** The selected photo layer's crop, over its whole photo. */
    LAYER_CROP,
}

/** How looking for the athlete in the photo went, for the focus tool. */
enum class SubjectStatus {
    /** Nobody has asked yet: looking takes a moment, so it waits until focus is needed. */
    NOT_LOOKED,
    LOOKING,
    FOUND,

    /** Nothing in the photo stands out as its subject. */
    NO_SUBJECT,

    /** Google Play services is still getting ready; the editor looks again by itself in a moment. */
    PREPARING,

    /** Still not ready after a while: worth trying again later. */
    NOT_READY,

    /** This phone can't do it. */
    UNSUPPORTED,
    FAILED,
}

/** How looking for the person in photo layer [layerId] went, to cut them out of it. */
data class LayerCutOut(val layerId: String, val status: SubjectStatus)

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
    /** Whether the athlete has been found, which the focus effect needs. */
    val subject: SubjectStatus = SubjectStatus.NOT_LOOKED,
    /** A photo picked to take the place of one that can't be read is being read. */
    val relinking: Boolean = false,
    /** Photos picked to add as layers are being read. */
    val addingPhotos: Boolean = false,
    /** Looking for the person to cut out of a photo layer, once asked. */
    val cutOut: LayerCutOut? = null,
    /** The linked watch activity's data, read from its file; null without one, or until it's read. */
    val activityTrack: ActivityTrack? = null,
    /** The linked activity's file can't be read: its data shows nowhere until it's linked again. */
    val activityUnreadable: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
) {
    val selectedOverlay: OverlayItem? get() = selectedOverlayId?.let { id -> project?.overlays?.firstOrNull { it.id == id } }
}

/** The photo the editor shows, decoded once at about screen size. */
sealed interface PhotoPreviewState {
    data object Loading : PhotoPreviewState

    /** The photo as it was taken, upright, and [focused] when the project focuses on the athlete. */
    data class Ready(val photo: DecodedPhoto, val focused: DecodedPhoto? = null) : PhotoPreviewState {
        /** The photo to show with the project's edits. */
        val edited: DecodedPhoto get() = focused ?: photo
    }

    /**
     * The photo can't be shown: its file is [missing] (moved or deleted, or the app lost access to it), or it's there
     * but this phone can't read it.
     */
    data class Failed(val missing: Boolean) : PhotoPreviewState
}

/** Where exporting the photo is. */
sealed interface PhotoExportStatus {
    data object Idle : PhotoExportStatus

    data object Saving : PhotoExportStatus

    /** A GIF is being drawn: [frame] of its [frames] are. */
    data class Drawing(val frame: Int, val frames: Int) : PhotoExportStatus

    data class Done(val photo: SavedPhoto) : PhotoExportStatus

    data class Failed(val failure: PhotoExportFailure) : PhotoExportStatus
}

data class PhotoExportUiState(
    val sheetOpen: Boolean = false,
    val status: PhotoExportStatus = PhotoExportStatus.Idle,
)

/** Whether a photo or GIF is being made and saved. */
val PhotoExportStatus.isBusy: Boolean get() = this == PhotoExportStatus.Saving || this is PhotoExportStatus.Drawing

/** Short messages for the snackbar. */
sealed interface PhotoMessage {
    data object SaveFailed : PhotoMessage

    /** The file picked to relink the photo isn't a photo this phone can read. */
    data object RelinkFailed : PhotoMessage

    /** A watch activity is linked: its stats and route can be added now. */
    data object ActivityLinked : PhotoMessage

    /** The watch's timer never read the time typed in: the activity is shorter. */
    data object ActivityTimeNotFound : PhotoMessage

    /** [count] of the files picked to add as layers aren't photos this phone can read. */
    data class PhotosSkipped(val count: Int) : PhotoMessage

    /** [count] more photo layers' photos can't be read: they may have been moved or deleted. */
    data class LayersUnreadable(val count: Int) : PhotoMessage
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
 *
 * The focus effect needs to know where the athlete is. The editor looks for them once, when focus is first needed, and
 * keeps their mask for the preview and the export.
 *
 * The photo itself can go missing: moved or deleted, or no longer shared with the app. The editor says so, and the
 * user can pick it again, or another photo, with [relink].
 *
 * Other photos can go on the photo as layers ([addPhotos]): cropped, framed, see-through, or cut out around the person
 * in them. Their pictures take a moment to make, so [layerPictures] makes them in the background.
 */
class PhotoEditorViewModel(
    private val projectId: String,
    private val projects: ProjectRepository,
    private val factory: ProjectFactory,
    /** Decodes the photo at [uri] upright, at most `maxLongEdge` pixels on its long edge; null if it can't be read. */
    private val decode: suspend (uri: String, maxLongEdge: Int) -> DecodedPhoto?,
    /** What a picked file is, for relinking the photo; null if it can't be read. */
    private val probe: suspend (Uri) -> ProbedMedia? = { null },
    /** Keeps access to a picked file after the app restarts. */
    private val keepAccess: (Uri) -> Unit = {},
    /** Whether the file at the URI can be opened: it may have been moved or deleted, or access to it revoked. */
    private val canRead: suspend (uri: String) -> Boolean = { true },
    /** For the last save, which must finish after the editor has closed. */
    private val saveScope: CoroutineScope,
    /** A new overlay moved, if needed, so all of it is on the photo. */
    private val placeNew: (PhotoProject, OverlayItem) -> OverlayItem = { _, overlay -> overlay },
    /** The units new stats start in. */
    private val statsUnits: suspend () -> UnitSystem = { UnitSystem.METRIC },
    /** The words templates start with, for a photo of a sport. */
    private val templateWords: (Sport) -> TemplateWords,
    /** Finds the athlete, for the focus effect. */
    private val masker: SubjectMasker = SubjectMasker { SubjectMask.Unsupported },
    /** Where the focus effect is drawn: heavy work, kept off the main thread. */
    private val workDispatcher: CoroutineDispatcher = Dispatchers.Default,
    /** The people cut out of photo layers: found once, then kept with the project. */
    private val layerMasks: LayerMasks = LayerMasks(masker, decode),
    /**
     * Draws a photo layer with its frame's long edge `longEdge` pixels; null when its photo can't be read. Without
     * it, photo layers show only where they go, as in tests that don't draw them.
     */
    private val makeLayerPicture: (suspend (layer: ImageOverlay, longEdge: Int) -> LayerPicture?)? = null,
    /**
     * Saves the project in the gallery at full quality, its focus effect drawn with the athlete's mask if found. Throws
     * a [PhotoExportException] when that fails.
     */
    private val exportPhoto: suspend (PhotoProject, Bitmap?) -> SavedPhoto = { _, _ ->
        throw PhotoExportException(PhotoExportFailure.UNKNOWN)
    },
    /**
     * Saves the project's GIF of its linked activity in the gallery, a sticker made for it in the units given, telling
     * how many of its frames are drawn. Throws a [PhotoExportException] when that fails.
     */
    private val exportGif: suspend (PhotoProject, Bitmap?, UnitSystem, (drawn: Int, frames: Int) -> Unit) -> SavedPhoto = { _, _, _, _ ->
        throw PhotoExportException(PhotoExportFailure.UNKNOWN)
    },
    private val now: () -> Long = System::currentTimeMillis,
    /** For linking watch activities. Without it the editor offers none, as in tests that don't need them. */
    private val activities: ActivityServices? = null,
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

    /** The photo as decoded for the preview: the whole photo, upright, as it was taken. Null while it can't be read. */
    private var original: DecodedPhoto? = null

    /** Checking that the photo can still be read, as the app comes back to the front. */
    private var checkJob: Job? = null

    /** Where the athlete is across the whole upright photo, once found. */
    private var subjectMask: Bitmap? = null
    private var subjectJob: Job? = null

    /** What the preview's focus effect is drawn from. A state flow: while one is drawn, only the latest waits. */
    private val focusInputs = MutableStateFlow<FocusInputs?>(null)

    /** The athlete's mask: the export draws the focus effect with it. Null until the athlete has been found. */
    val mask: Bitmap? get() = subjectMask

    /** Picks the watch activity to link; null without [activities]. */
    val activityPicker: ActivityPicker? =
        activities?.let { ActivityPicker(viewModelScope, it.garmin, it.store, it.readFile) }

    /** The activity file whose track is in the state, or being read. */
    private var trackFile: String? = null
    private var trackJob: Job? = null

    /** The pictures of the photo layers, for the preview: made in the background as layers are added or change. */
    val layerPictures: LayerPictureCache = LayerPictureCache(viewModelScope) { layer, longEdge ->
        makeLayerPicture?.invoke(layer, longEdge)
    }

    /** Photo layers whose photos were found unreadable and said so, not to say it again. */
    private var reportedUnreadable: Set<String> = emptySet()

    /** Looking for the person in a photo layer, to cut them out. */
    private var cutOutJob: Job? = null

    /** Checking that photo layers' photos can still be read, as the app comes back to the front. */
    private var layerCheckJob: Job? = null

    private val _layerCropPhoto = MutableStateFlow<PhotoPreviewState>(PhotoPreviewState.Loading)

    /** The whole photo of the photo layer being cropped, to crop it on. */
    val layerCropPhoto: StateFlow<PhotoPreviewState> = _layerCropPhoto.asStateFlow()
    private var layerCropJob: Job? = null
    private var layerCropUri: String? = null

    private val _exportState = MutableStateFlow(PhotoExportUiState())

    /** The export sheet, and how exporting is going. */
    val exportState: StateFlow<PhotoExportUiState> = _exportState.asStateFlow()
    private var exportJob: Job? = null

    init {
        viewModelScope.launch { load() }
        viewModelScope.launch { focusInputs.collect(::showFocus) }
        viewModelScope.launch {
            // Photos found unreadable one after another, as a project opens, are told of together.
            layerPictures.unreadable.collectLatest { ids ->
                delay(UNREADABLE_SETTLE_MS)
                reportUnreadable(ids)
            }
        }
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
            _preview.value = PhotoPreviewState.Failed(missing = true)
            return
        }
        units = statsUnits()
        history = History.of(project)
        lastSaved = project
        // Files of activities linked before are kept for undo while the project is open; a fresh history needs none.
        activities?.let { services -> viewModelScope.launch { services.store.prune(projectId, project.activity?.file) } }
        publish()
        showPhoto(project.sourceUri)
    }

    /** Reads the photo at [uri] for the preview, or says why it can't be shown. */
    private suspend fun showPhoto(uri: String) {
        val photo = decode(uri, PREVIEW_LONG_EDGE)
        if (photo == null) {
            showFailed(missing = !canRead(uri))
            return
        }
        show(photo)
    }

    private fun show(photo: DecodedPhoto) {
        original = photo
        _preview.value = PhotoPreviewState.Ready(photo)
        if (needsSubject()) findSubject()
        updateFocusInputs()
    }

    private fun showFailed(missing: Boolean) {
        original = null
        focusInputs.value = null
        _preview.value = PhotoPreviewState.Failed(missing)
    }

    // ---- A missing photo ------------------------------------------------------------------------

    /**
     * Uses the photo at [uri] in place of the project's own, which can't be read: the same photo moved or copied, or
     * another one. Every edit stays, all through the undo history, but on a photo of another shape the crop starts
     * again (see [PhotoEdits.relink]). If the file isn't a photo this phone can read, a message says so.
     */
    fun relink(uri: Uri) {
        if (history == null || _uiState.value.relinking) return
        checkJob?.cancel()
        _uiState.update { it.copy(relinking = true) }
        viewModelScope.launch {
            try {
                val image = probe(uri)?.takeIf { it.kind == MediaKind.IMAGE }
                val width = image?.info?.displayWidth ?: 0
                val height = image?.info?.displayHeight ?: 0
                val photo = if (image != null && width > 0 && height > 0) decode(image.uri, PREVIEW_LONG_EDGE) else null
                if (image == null || photo == null) {
                    messages.trySend(PhotoMessage.RelinkFailed)
                    return@launch
                }
                keepAccess(uri)
                // A gesture may have begun while the file was read.
                finishContinuousEdit()
                history = history?.map { reshape(PhotoEdits.relink(it, image.uri, width, height), it) }
                // The athlete found before was in the photo that's gone.
                forgetSubject()
                show(photo)
                onProjectChanged()
            } finally {
                _uiState.update { it.copy(relinking = false) }
            }
        }
    }

    /**
     * Checks again that the photo, and the photos added on it, can be read, as when the app comes back to the front:
     * meanwhile, they may have been deleted, or come back.
     */
    fun checkPhoto() {
        val project = present ?: return
        checkLayers(project)
        if (checkJob?.isActive == true || _uiState.value.relinking) return
        checkJob = viewModelScope.launch {
            when (_preview.value) {
                is PhotoPreviewState.Ready -> if (!canRead(project.sourceUri)) showFailed(missing = true)
                is PhotoPreviewState.Failed -> showPhoto(project.sourceUri)
                PhotoPreviewState.Loading -> Unit
            }
        }
    }

    /** The photos of [project]'s photo layers may have gone while the app was away, or come back. */
    private fun checkLayers(project: PhotoProject) {
        if (makeLayerPicture == null) return
        layerPictures.retryUnreadable()
        val known = layerPictures.unreadable.value
        val layers = project.overlays.filterIsInstance<ImageOverlay>().filter { it.id !in known }
        if (layers.isEmpty()) return
        layerCheckJob?.cancel()
        layerCheckJob = viewModelScope.launch {
            layerPictures.markUnreadable(layers.filterNot { canRead(it.sourceUri) }.map { it.id })
        }
    }

    private fun forgetSubject() {
        subjectJob?.cancel()
        subjectMask = null
        setSubject(SubjectStatus.NOT_LOOKED)
    }

    // ---- Panels and selection -------------------------------------------------------------------

    fun openPanel(panel: PhotoPanel) {
        finishContinuousEdit()
        _uiState.update { it.copy(panel = panel, selectedOverlayId = null) }
        syncLayerCropPhoto()
        if (panel == PhotoPanel.FOCUS) findSubject()
    }

    fun closePanel() {
        finishContinuousEdit()
        _uiState.update { it.copy(panel = null) }
        syncLayerCropPhoto()
    }

    /**
     * Selects an overlay to edit, or none. Overlays can't be picked while the photo is being cropped, nor while they're
     * hidden.
     */
    fun selectOverlay(overlayId: String?) {
        finishContinuousEdit()
        val overlay = overlayId?.let { id -> present?.overlays?.firstOrNull { it.id == id } }
        if (overlay != null && present?.let { PhotoLayers.isHidden(it, overlay.id) } == true) return
        _uiState.update { state ->
            when {
                // A photo layer's crop goes with it.
                overlay == null -> state.copy(selectedOverlayId = null, panel = state.panel.takeUnless { it == PhotoPanel.LAYER_CROP })
                state.panel == PhotoPanel.CROP -> state
                else -> state.copy(selectedOverlayId = overlay.id, panel = null)
            }
        }
        syncLayerCropPhoto()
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

    // ---- Focus ----------------------------------------------------------------------------------

    /**
     * Focuses on the athlete with [mode], or stops with [FocusMode.NONE]. Focusing needs the athlete found first.
     * One undo step.
     */
    fun setFocusMode(mode: FocusMode) {
        if (mode != FocusMode.NONE && _uiState.value.subject != SubjectStatus.FOUND) return
        edit { PhotoEdits.setFocusMode(it, mode) }
    }

    /** The focus effect's strength as a slider moves: continuous, one undo step per gesture. */
    fun changeFocusStrength(strength: Float) {
        editContinuously { PhotoEdits.setFocusStrength(it, strength) }
    }

    /**
     * Looks for the athlete in the photo, unless that's already under way or settled. While Google Play services gets
     * ready, it looks again every few seconds for a while. Calling it again after that, or after a failure, tries
     * again.
     */
    fun findSubject() {
        val photo = original ?: return
        if (subjectJob?.isActive == true) return
        when (_uiState.value.subject) {
            SubjectStatus.FOUND, SubjectStatus.NO_SUBJECT, SubjectStatus.UNSUPPORTED -> return
            else -> Unit
        }
        subjectJob = viewModelScope.launch {
            setSubject(SubjectStatus.LOOKING)
            repeat(MODEL_TRIES) { attempt ->
                if (attempt > 0) delay(MODEL_RETRY_MS)
                val status = when (val result = lookForSubject(photo.bitmap)) {
                    is SubjectMask.Found -> {
                        subjectMask = result.mask
                        SubjectStatus.FOUND
                    }
                    SubjectMask.NoSubject -> SubjectStatus.NO_SUBJECT
                    SubjectMask.Unsupported -> SubjectStatus.UNSUPPORTED
                    SubjectMask.Failed -> SubjectStatus.FAILED
                    SubjectMask.NotReady -> SubjectStatus.PREPARING
                }
                if (status != SubjectStatus.PREPARING) {
                    setSubject(status)
                    updateFocusInputs()
                    return@launch
                }
                setSubject(SubjectStatus.PREPARING)
            }
            setSubject(SubjectStatus.NOT_READY)
        }
    }

    private suspend fun lookForSubject(photo: Bitmap): SubjectMask = try {
        masker.mask(photo)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Couldn't look for the athlete", e)
        SubjectMask.Failed
    }

    private fun setSubject(status: SubjectStatus) {
        _uiState.update { it.copy(subject = status) }
    }

    /** Whether the athlete is needed now: the focus panel is open, or the project focuses on them. */
    private fun needsSubject(): Boolean =
        _uiState.value.panel == PhotoPanel.FOCUS || present?.focus?.mode.let { it != null && it != FocusMode.NONE }

    /** Has the preview's focus effect drawn again if what it's drawn from changed. */
    private fun updateFocusInputs() {
        val photo = original ?: return
        val mask = subjectMask
        val focus = present?.focus
        focusInputs.value = if (mask != null && focus != null && focus.mode != FocusMode.NONE && focus.strength > 0f) {
            FocusInputs(photo, mask, focus)
        } else {
            null
        }
    }

    private suspend fun showFocus(inputs: FocusInputs?) {
        val photo = inputs?.photo ?: original ?: return
        val focused = inputs?.let { withContext(workDispatcher) { focusedOrNull(it) } }
        // Meanwhile, the photo may have gone missing, or been relinked.
        if (photo !== original) return
        _preview.value = PhotoPreviewState.Ready(photo, focused)
    }

    private fun focusedOrNull(inputs: FocusInputs): DecodedPhoto? = try {
        FocusPainter.focused(inputs.photo, inputs.mask, inputs.focus)
    } catch (e: OutOfMemoryError) {
        // The preview goes on without the effect; the export draws it again on its own.
        Log.w(TAG, "No memory for the focus effect", e)
        null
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

    /** Gives the selected text the ready-made look [preset], without its animations. One undo step. */
    fun pickTextStyle(preset: TextPreset) {
        val text = _uiState.value.selectedOverlay as? TextOverlay ?: return
        updateOverlay(TextPresets.apply(text, preset, animated = false))
    }

    /** Replaces an overlay with [overlay] as a slider moves: continuous, one undo step per gesture. */
    fun changeOverlay(overlay: OverlayItem) {
        editContinuously { PhotoOverlays.update(it, overlay) }
    }

    /** Moves, scales or turns an overlay as a finger does: continuous, one undo step per gesture. Locked ones stay. */
    fun transformOverlay(overlayId: String, transform: Transform) {
        if (present?.let { PhotoLayers.isLocked(it, overlayId) } != false) return
        editContinuously { PhotoOverlays.move(it, overlayId, transform) }
    }

    fun deleteSelectedOverlay() {
        val overlayId = _uiState.value.selectedOverlayId ?: return
        edit { PhotoOverlays.remove(it, overlayId) }
        selectOverlay(null)
    }

    // ---- Layers ---------------------------------------------------------------------------------

    /** The Layers list: everything on the photo, to reorder, hide or lock. */
    fun openLayers() = openPanel(PhotoPanel.LAYERS)

    /** Moves an overlay to [toIndex] in the drawing order, where 0 is the bottom. One undo step. */
    fun reorderLayer(overlayId: String, toIndex: Int) {
        edit { PhotoLayers.reorder(it, overlayId, toIndex) }
    }

    /** Hides an overlay, or shows it again. One undo step. */
    fun setLayerHidden(overlayId: String, hidden: Boolean) {
        if (!edit { PhotoLayers.setHidden(it, overlayId, hidden) }) return
        if (hidden && _uiState.value.selectedOverlayId == overlayId) selectOverlay(null)
    }

    /** Locks an overlay in place, so fingers on the photo pass through it, or frees it. One undo step. */
    fun setLayerLocked(overlayId: String, locked: Boolean) {
        edit { PhotoLayers.setLocked(it, overlayId, locked) }
    }

    // ---- Photo layers ---------------------------------------------------------------------------

    /**
     * Adds the photos picked at [uris] as layers on top, each a little apart from the last so all can be seen, and
     * selects the top one. Files that aren't photos this phone can read are left out, and a message says how many.
     * One undo step.
     */
    fun addPhotos(uris: List<Uri>) {
        if (history == null || uris.isEmpty() || _uiState.value.addingPhotos) return
        _uiState.update { it.copy(addingPhotos = true) }
        viewModelScope.launch {
            try {
                val photos = uris.mapNotNull { uri -> probe(uri)?.takeIf(::isReadablePhoto)?.let { uri to it } }
                val skipped = uris.size - photos.size
                if (skipped > 0) messages.trySend(PhotoMessage.PhotosSkipped(skipped))
                val project = present ?: return@launch
                if (photos.isEmpty()) return@launch
                photos.forEach { (uri, _) -> keepAccess(uri) }
                val layers = photos.mapIndexed { index, (_, photo) ->
                    val info = photo.info
                    val layer = ImageLayers.create(factory.id(), photo.uri, info.displayWidth, info.displayHeight, index, photos.size)
                    placeNew(project, layer) as? ImageOverlay ?: layer
                }
                if (edit { ImageLayers.add(it, layers) }) selectOverlay(layers.last().id)
            } finally {
                _uiState.update { it.copy(addingPhotos = false) }
            }
        }
    }

    /**
     * Cuts the person out of the selected photo layer, or shows its whole photo again ([on] false). The person is
     * looked for first, which takes a moment, and kept with the project; while Google Play services gets ready, the
     * editor looks again every few seconds for a while. The layer changes once they're found: one undo step.
     */
    fun setLayerCutOut(on: Boolean) {
        val layer = selectedLayer() ?: return
        cutOutJob?.cancel()
        _uiState.update { it.copy(cutOut = null) }
        if (!on) {
            edit { PhotoOverlays.update(it, ImageLayers.setCutOut(layer, null)) }
            return
        }
        if (layer.cutOut) return
        val id = layer.id
        val uri = layer.sourceUri
        cutOutJob = viewModelScope.launch {
            setCutOutStatus(id, SubjectStatus.LOOKING)
            repeat(MODEL_TRIES) { attempt ->
                if (attempt > 0) delay(MODEL_RETRY_MS)
                val status = when (val result = findPerson(uri)) {
                    is SubjectMask.Found -> {
                        val bounds = withContext(workDispatcher) { LayerPictures.personBounds(result.mask) }
                        // Meanwhile, the layer may have changed: it's cut out as it is now, if it's still this photo.
                        val now = imageLayer(id)?.takeIf { it.sourceUri == uri }
                        if (bounds != null && now != null) edit { PhotoOverlays.update(it, ImageLayers.setCutOut(now, bounds)) }
                        if (bounds != null) SubjectStatus.FOUND else SubjectStatus.NO_SUBJECT
                    }
                    SubjectMask.NoSubject -> SubjectStatus.NO_SUBJECT
                    SubjectMask.Unsupported -> SubjectStatus.UNSUPPORTED
                    SubjectMask.Failed -> SubjectStatus.FAILED
                    SubjectMask.NotReady -> SubjectStatus.PREPARING
                }
                setCutOutStatus(id, status)
                if (status != SubjectStatus.PREPARING) return@launch
            }
            setCutOutStatus(id, SubjectStatus.NOT_READY)
        }
    }

    private suspend fun findPerson(uri: String): SubjectMask = try {
        layerMasks.find(projectId, uri)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Couldn't look for the person in a photo layer", e)
        SubjectMask.Failed
    }

    private fun setCutOutStatus(layerId: String, status: SubjectStatus) {
        _uiState.update { it.copy(cutOut = LayerCutOut(layerId, status)) }
    }

    /** Crops the selected photo layer, on its whole photo. */
    fun openLayerCrop() {
        if (selectedLayer() == null) return
        finishContinuousEdit()
        _uiState.update { it.copy(panel = PhotoPanel.LAYER_CROP) }
        syncLayerCropPhoto()
    }

    /** Switches the selected photo layer's crop ratio, starting again from the largest centered area. One undo step. */
    fun setLayerCropAspect(aspect: CropAspect) {
        val layer = selectedLayer() ?: return
        edit { PhotoOverlays.update(it, ImageLayers.setCropAspect(layer, aspect)) }
    }

    /** Moves or resizes the selected photo layer's crop as a finger drags its box: continuous, one undo step per gesture. */
    fun changeLayerCrop(rect: NormalizedRect) {
        val id = _uiState.value.selectedOverlayId ?: return
        editContinuously { project ->
            imageLayer(id, project)?.let { PhotoOverlays.update(project, ImageLayers.setCropRect(it, rect)) } ?: project
        }
    }

    /** The selected photo layer's whole photo again, or a circle's middle square. One undo step. */
    fun resetLayerCrop() {
        val layer = selectedLayer() ?: return
        edit { PhotoOverlays.update(it, ImageLayers.resetCrop(layer)) }
    }

    /**
     * Shows the photo picked at [uri] in the selected layer's place: another photo, or the same one moved. The layer
     * keeps its place and frame. If the file isn't a photo this phone can read, a message says so. One undo step.
     */
    fun replaceLayerPhoto(uri: Uri) {
        val id = selectedLayer()?.id ?: return
        viewModelScope.launch {
            val photo = probe(uri)?.takeIf(::isReadablePhoto)
            if (photo == null) {
                messages.trySend(PhotoMessage.RelinkFailed)
                return@launch
            }
            keepAccess(uri)
            val layer = imageLayer(id) ?: return@launch
            // The person being looked for was in the photo that's going.
            if (_uiState.value.cutOut?.layerId == id) {
                cutOutJob?.cancel()
                _uiState.update { it.copy(cutOut = null) }
            }
            val info = photo.info
            edit { PhotoOverlays.update(it, ImageLayers.replace(layer, photo.uri, info.displayWidth, info.displayHeight)) }
        }
    }

    private fun isReadablePhoto(media: ProbedMedia): Boolean =
        media.kind == MediaKind.IMAGE && media.info.displayWidth > 0 && media.info.displayHeight > 0

    /** The photo layer [id] of [project], if there's one. */
    private fun imageLayer(id: String, project: PhotoProject? = present): ImageOverlay? =
        project?.overlays?.firstOrNull { it.id == id } as? ImageOverlay

    private fun selectedLayer(): ImageOverlay? = _uiState.value.selectedOverlayId?.let { imageLayer(it) }

    /**
     * Reads the whole photo of the layer being cropped, once: it follows the layer's photo, as after an undo, and is
     * let go as the crop closes.
     */
    private fun syncLayerCropPhoto() {
        val state = _uiState.value
        val layer = state.selectedOverlayId?.takeIf { state.panel == PhotoPanel.LAYER_CROP }?.let { imageLayer(it) }
        when {
            layer != null -> showLayerCropPhoto(layer.sourceUri)
            layerCropUri != null -> forgetLayerCropPhoto()
        }
    }

    private fun showLayerCropPhoto(uri: String) {
        if (uri == layerCropUri) return
        layerCropJob?.cancel()
        layerCropUri = uri
        _layerCropPhoto.value = PhotoPreviewState.Loading
        layerCropJob = viewModelScope.launch {
            val photo = decode(uri, LAYER_CROP_LONG_EDGE)
            _layerCropPhoto.value = if (photo != null) PhotoPreviewState.Ready(photo) else PhotoPreviewState.Failed(missing = !canRead(uri))
        }
    }

    private fun forgetLayerCropPhoto() {
        layerCropJob?.cancel()
        layerCropUri = null
        _layerCropPhoto.value = PhotoPreviewState.Loading
    }

    /** Says once that photo layers can't be read: [ids] are all those that can't, now. */
    private fun reportUnreadable(ids: Set<String>) {
        val added = ids - reportedUnreadable
        reportedUnreadable = ids
        if (added.isNotEmpty()) messages.trySend(PhotoMessage.LayersUnreadable(added.size))
    }

    // ---- Watch activity -------------------------------------------------------------------------

    /** The Watch tool: the linked activity's panel, or the sheet to link one. */
    fun openActivity() {
        if (present?.activity != null) openPanel(PhotoPanel.ACTIVITY) else openActivitySheet()
    }

    /** Opens the sheet to link an activity, or another one in place of the linked one. */
    fun openActivitySheet() {
        val project = present ?: return
        val picker = activityPicker ?: return
        finishContinuousEdit()
        picker.open(ActivitySync.filmedSpans(project, project.activity))
    }

    /** Downloads [activity] from Garmin Connect and links it to the photo. */
    fun pickGarminActivity(activity: GarminActivity) {
        activityPicker?.pickGarmin(projectId, activity, ::onActivityLinked)
    }

    /** Links the activity in the file picked at [uri]. */
    fun pickActivityFile(uri: Uri) {
        activityPicker?.pickFile(projectId, uri.toString(), ::onActivityLinked)
    }

    private fun onActivityLinked(linked: ActivityPicker.Linked) {
        trackJob?.cancel()
        trackFile = linked.link.file
        _uiState.update { it.copy(activityTrack = linked.track, activityUnreadable = linked.track == null) }
        if (edit { ActivityEdits.link(it, linked.link) }) {
            openPanel(PhotoPanel.ACTIVITY)
            messages.trySend(PhotoMessage.ActivityLinked)
        }
    }

    /** Unlinks the activity, with the overlays that showed it. One undo step. */
    fun unlinkActivity() {
        if (edit { ActivityEdits.unlink(it) }) closePanel()
    }

    /** Adds a card of the activity's totals, such as its distance, time and average pace, under its name. */
    fun addActivityTotals() {
        val project = present ?: return
        val link = project.activity ?: return
        val fields = statFields(link)
        val title = link.name.trim().takeIf { it.isNotEmpty() }
        addOverlay(PhotoOverlays.activityStats(factory.id(), ActivityStats.withTotals(fields, link.summary), units, title))
    }

    /** Adds stats as they were when the photo was taken: the distance so far, the pace then, and so on. */
    fun addActivityMoment() {
        val project = present ?: return
        val link = project.activity ?: return
        val track = _uiState.value.activityTrack ?: return
        val moment = ActivitySync.photoMoment(project, link)?.takeIf(track::covers) ?: return
        val fields = ActivityStats.liveFields(ActivityStats.defaultFields(link.sport, track), track, moment)
        addOverlay(PhotoOverlays.activityStats(factory.id(), fields, units))
    }

    /** Adds the activity's route seen from above, or its elevation profile, marked where the photo was taken. */
    fun addActivityRoute(style: RouteStyle) {
        if (present?.activity == null) return
        addOverlay(PhotoOverlays.route(factory.id(), style))
    }

    /** Adds the activity's route with its totals under it, as running apps share them, with no background. */
    fun addActivityRouteSticker() {
        val link = present?.activity ?: return
        if (!link.hasRoute) return
        addOverlay(PhotoOverlays.routeSticker(factory.id(), ActivityStats.stickerFields(link.sport, link.summary), units))
    }

    /** Opens the export sheet ready to save the activity's route as an animated GIF. */
    fun openGifExport() {
        val project = present ?: return
        if (!PhotoGif.canMake(project)) return
        setExportSettings(project.export.copy(format = PhotoFormat.GIF))
        openExport()
    }

    /** Places the photo where the watch's timer read [timerMs]. One undo step. */
    fun syncActivityAt(timerMs: Long) {
        val project = present ?: return
        val link = project.activity ?: return
        val track = _uiState.value.activityTrack ?: return
        val moment = track.momentAtTimer(timerMs)
        if (moment == null) {
            messages.trySend(PhotoMessage.ActivityTimeNotFound)
            return
        }
        edit { ActivityEdits.update(it, ActivitySync.calibratePhoto(it, link, moment)) }
    }

    /** What the watch's timer read when the photo was taken, in milliseconds, or null when that isn't known. */
    fun activityTimerAtPhoto(): Long? {
        val project = present ?: return null
        val link = project.activity ?: return null
        val track = _uiState.value.activityTrack ?: return null
        val moment = ActivitySync.photoMoment(project, link)?.takeIf(track::covers) ?: return null
        return track.timerSecondsAt(moment)?.let { (it * 1000).roundToLong() }
    }

    /** Takes [offsetMs] as how far off the camera's clock is, such as a suggested time zone. */
    fun setActivityOffset(offsetMs: Long) {
        val link = present?.activity ?: return
        edit { ActivityEdits.update(it, link.copy(offsetMs = offsetMs)) }
    }

    /** Places the photo by the time the camera wrote in it alone again. */
    fun resetActivitySync() {
        val link = present?.activity ?: return
        edit { ActivityEdits.update(it, ActivitySync.reset(link)) }
    }

    /** The stats a new card of the activity shows: the usual ones for its sport, as far as it has them. */
    private fun statFields(link: ActivityLink): List<StatField> =
        _uiState.value.activityTrack?.let { ActivityStats.defaultFields(link.sport, it) } ?: SportDefaults.statFields(link.sport)

    /** Reads the linked activity's track when the activity changed, such as after an undo. */
    private fun refreshTrack() {
        val link = present?.activity
        if (link?.file == trackFile) return
        trackFile = link?.file
        trackJob?.cancel()
        _uiState.update { it.copy(activityTrack = null, activityUnreadable = false) }
        val store = activities?.store
        if (link == null || store == null) return
        trackJob = viewModelScope.launch {
            val track = store.track(projectId, link)
            _uiState.update { it.copy(activityTrack = track, activityUnreadable = track == null) }
        }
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

    // ---- Export ---------------------------------------------------------------------------------

    /** Opens the export sheet, ready to export again unless a photo is being saved. */
    fun openExport() {
        finishContinuousEdit()
        _exportState.update { state ->
            val status = if (state.status.isBusy) state.status else PhotoExportStatus.Idle
            state.copy(sheetOpen = true, status = status)
        }
    }

    fun closeExport() {
        _exportState.update { it.copy(sheetOpen = false) }
    }

    /** The format and quality to export with. Not an edit: undo and redo leave them as they are. */
    fun setExportSettings(settings: PhotoExportSettings) {
        val current = history ?: return
        if (PhotoEdits.setExportSettings(current.present, settings) == current.present) return
        finishContinuousEdit()
        history = current.map { PhotoEdits.setExportSettings(it, settings) }
        publish()
        scheduleSave()
    }

    /**
     * Draws the photo at full quality from the original and saves it in the gallery, or its GIF. A focus effect needs
     * the athlete: if they're still being looked for, the export waits rather than leave the effect out.
     */
    fun startExport() {
        val start = present ?: return
        if (exportJob?.isActive == true) return
        finishContinuousEdit()
        val gif = PhotoGif.formatOf(start) == PhotoFormat.GIF
        _exportState.update { it.copy(status = if (gif) PhotoExportStatus.Drawing(0, PhotoGif.FRAMES) else PhotoExportStatus.Saving) }
        exportJob = viewModelScope.launch {
            val photoShown = !gif || start.export.gif.style == GifStyle.OVER_PHOTO
            if (photoShown && present?.focus?.mode.let { it != null && it != FocusMode.NONE }) {
                findSubject()
                subjectJob?.join()
            }
            val project = present ?: return@launch
            val status = try {
                val saved = if (gif) {
                    exportGif(project, subjectMask, units) { drawn, frames ->
                        _exportState.update { state ->
                            if (state.status is PhotoExportStatus.Drawing) state.copy(status = PhotoExportStatus.Drawing(drawn, frames)) else state
                        }
                    }
                } else {
                    exportPhoto(project, subjectMask)
                }
                PhotoExportStatus.Done(saved)
            } catch (e: CancellationException) {
                throw e
            } catch (e: PhotoExportException) {
                Log.w(TAG, "Couldn't export project $projectId", e)
                // The editor shows the photo it read before; if it's gone since, it says so.
                if (e.failure == PhotoExportFailure.UNREADABLE && !canRead(project.sourceUri)) showFailed(missing = true)
                PhotoExportStatus.Failed(e.failure)
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't export project $projectId", e)
                PhotoExportStatus.Failed(PhotoExportFailure.UNKNOWN)
            }
            _exportState.update { it.copy(status = status) }
        }
    }

    /** Before Android 10, saving to the gallery needs storage access, and it was refused. */
    fun onStoragePermissionDenied() {
        if (exportJob?.isActive == true) return
        _exportState.update { it.copy(status = PhotoExportStatus.Failed(PhotoExportFailure.STORAGE_PERMISSION)) }
    }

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
        updateFocusInputs()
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
                // The activity's panel goes with the activity, as after an undo; a photo layer's crop with the layer.
                panel = state.panel.takeUnless {
                    (it == PhotoPanel.ACTIVITY && project.activity == null) ||
                        (it == PhotoPanel.LAYER_CROP && selected?.let { id -> imageLayer(id, project) } == null)
                },
                template = activeTemplate(project)?.template,
                units = units,
                // Mid-gesture the history is provisional: undo waits until the gesture ends.
                canUndo = current.canUndo && continuousBase == null,
                canRedo = current.canRedo && continuousBase == null,
            )
        }
        refreshTrack()
        syncLayerCropPhoto()
        if (makeLayerPicture != null) layerPictures.update(current.present.overlays.filterIsInstance<ImageOverlay>())
    }

    /** What the preview's focus effect is drawn from. Photos and masks are compared by identity. */
    private data class FocusInputs(val photo: DecodedPhoto, val mask: Bitmap, val focus: FocusEffect)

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

        /** How often to look for the athlete while Google Play services gets ready: about two minutes in all. */
        const val MODEL_TRIES: Int = 24

        /** The wait between those looks. */
        const val MODEL_RETRY_MS: Long = 5_000L

        /** The long edge of a photo layer's whole photo, read to crop it on. */
        const val LAYER_CROP_LONG_EDGE: Int = 1600

        /** How long to wait for other photo layers being read before saying which can't be. */
        const val UNREADABLE_SETTLE_MS: Long = 500L
    }
}
