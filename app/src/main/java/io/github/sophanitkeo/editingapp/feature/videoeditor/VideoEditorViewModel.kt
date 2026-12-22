package io.github.sophanitkeo.editingapp.feature.videoeditor

import android.net.Uri
import android.util.Log
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.sophanitkeo.editingapp.core.activity.ActivityEdits
import io.github.sophanitkeo.editingapp.core.activity.ActivityStats
import io.github.sophanitkeo.editingapp.core.activity.ActivitySync
import io.github.sophanitkeo.editingapp.core.activity.ActivityTrack
import io.github.sophanitkeo.editingapp.core.model.AnimationKind
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.CanvasSpec
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.ClipProperty
import io.github.sophanitkeo.editingapp.core.model.Easing
import io.github.sophanitkeo.editingapp.core.model.ExportSettings
import io.github.sophanitkeo.editingapp.core.model.Framing
import io.github.sophanitkeo.editingapp.core.model.Look
import io.github.sophanitkeo.editingapp.core.model.LoopAnimation
import io.github.sophanitkeo.editingapp.core.model.LoopKind
import io.github.sophanitkeo.editingapp.core.model.MusicTrack
import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.model.Player
import io.github.sophanitkeo.editingapp.core.model.RaceClockOverlay
import io.github.sophanitkeo.editingapp.core.model.RouteStyle
import io.github.sophanitkeo.editingapp.core.model.ScoreboardOverlay
import io.github.sophanitkeo.editingapp.core.model.SportIcon
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.Transition
import io.github.sophanitkeo.editingapp.core.model.TransitionType
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.model.VoiceOver
import io.github.sophanitkeo.editingapp.core.music.LibrarySong
import io.github.sophanitkeo.editingapp.core.render.FramingMath
import io.github.sophanitkeo.editingapp.core.render.OverlayMotion
import io.github.sophanitkeo.editingapp.core.render.OverlayPlacement
import io.github.sophanitkeo.editingapp.core.render.TransitionMath
import io.github.sophanitkeo.editingapp.core.sports.RaceClock
import io.github.sophanitkeo.editingapp.core.sports.ScoreTimeline
import io.github.sophanitkeo.editingapp.core.sports.SportDefaults
import io.github.sophanitkeo.editingapp.core.template.TextPreset
import io.github.sophanitkeo.editingapp.core.template.TextPresets
import io.github.sophanitkeo.editingapp.core.timeline.ClipKeyEdits
import io.github.sophanitkeo.editingapp.core.timeline.FramingPreset
import io.github.sophanitkeo.editingapp.core.timeline.History
import io.github.sophanitkeo.editingapp.core.timeline.MissingMedia
import io.github.sophanitkeo.editingapp.core.timeline.MotionEdits
import io.github.sophanitkeo.editingapp.core.timeline.OverlayFactory
import io.github.sophanitkeo.editingapp.core.timeline.SpeedRampPreset
import io.github.sophanitkeo.editingapp.core.timeline.TimelineMath
import io.github.sophanitkeo.editingapp.core.timeline.VideoEdits
import io.github.sophanitkeo.editingapp.core.timeline.VoiceEdits
import io.github.sophanitkeo.editingapp.core.timeline.durationUs
import io.github.sophanitkeo.editingapp.data.ProbedAudio
import io.github.sophanitkeo.editingapp.data.ProbedMedia
import io.github.sophanitkeo.editingapp.data.ProjectFactory
import io.github.sophanitkeo.editingapp.data.ProjectRepository
import io.github.sophanitkeo.editingapp.export.ExportChoices
import io.github.sophanitkeo.editingapp.export.ExportFailure
import io.github.sophanitkeo.editingapp.export.ExportQueue
import io.github.sophanitkeo.editingapp.export.ExportRun
import io.github.sophanitkeo.editingapp.export.ExportStatus
import io.github.sophanitkeo.editingapp.feature.activity.ActivityPicker
import io.github.sophanitkeo.editingapp.feature.activity.ActivityServices
import io.github.sophanitkeo.editingapp.garmin.GarminActivity
import io.github.sophanitkeo.editingapp.media.PreviewProblem
import io.github.sophanitkeo.editingapp.media.PreviewState
import io.github.sophanitkeo.editingapp.media.ProjectPreview
import io.github.sophanitkeo.editingapp.media.audio.VoiceRecorder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import kotlin.math.roundToLong

/** A panel that takes the tool bar's place while it's open. */
enum class EditorPanel(
    /** Acts on the selected clip. Others act on the project. */
    val forClip: Boolean,
    /** Stays open while another clip is selected, and acts on that one. */
    val followsSelection: Boolean = forClip,
    /** What about the clip the panel sets that keyframes can change: the keyframe buttons work on it while it's open. */
    val keyed: ClipProperty? = null,
) {
    /** How fast the clip plays: one speed, or a ramp of speed keyframes. A photo has none. */
    SPEED(forClip = true, keyed = ClipProperty.SPEED),
    VOLUME(forClip = true, keyed = ClipProperty.VOLUME),
    LOOK(forClip = true, keyed = ClipProperty.LOOK),

    /** How the clip's picture fills the frame: zoomed in and moved, by fingers on the preview or by a preset. */
    FRAMING(forClip = true, keyed = ClipProperty.FRAMING),

    /**
     * The transition from the selected clip into the next one. It's about the cut, not the clip, so selecting a
     * clip closes it; [VideoEditorViewModel.openTransition] moves it to another cut.
     */
    TRANSITION(forClip = true, followsSelection = false),
    CANVAS(forClip = false),
    MUSIC(forClip = false),

    /** The linked watch activity: overlays that show it, and how the footage lines up with it. */
    ACTIVITY(forClip = false),

    /** Records voice-overs from the playhead, while the video plays without sound. */
    VOICE(forClip = false),
}

/** Slow work that blocks other edits until it's done. */
enum class EditorWork { ADDING_MEDIA, ADDING_LAYER, FREEZING_FRAME, ADDING_MUSIC, RELINKING }

/** Which end of a clip a trim handle moves. */
enum class TrimEdge { START, END }

/** A voice-over being recorded. */
data class VoiceRecording(
    /** Where on the timeline the voice starts: where the video was when the microphone started. Null until then. */
    val startUs: Long? = null,
    /** It has stopped, and is being kept. */
    val saving: Boolean = false,
)

data class VideoEditorUiState(
    val loading: Boolean = true,
    /** The project was deleted or can't be read. */
    val missing: Boolean = false,
    val project: VideoProject? = null,
    val selectedClipId: String? = null,
    /** At most one of a clip, an overlay and a voice-over is selected. */
    val selectedOverlayId: String? = null,
    /** The voice-over selected on the timeline, to change or delete. */
    val selectedVoiceId: String? = null,
    /** A voice-over being recorded, or null. Nothing else can change meanwhile. */
    val recording: VoiceRecording? = null,
    val panel: EditorPanel? = null,
    val work: EditorWork? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    /** The project's media files that can't be read: deleted, moved, or no longer shared with the app. */
    val missingMedia: Set<String> = emptySet(),
    /** The linked watch activity's data, read from its file; null without one, or until it's read. */
    val activityTrack: ActivityTrack? = null,
    /** The linked activity's file can't be read: it shows nothing until it's linked again. */
    val activityUnreadable: Boolean = false,
) {
    val selectedClip: Clip? get() = selectedClipId?.let { id -> project?.clips?.firstOrNull { it.id == id } }

    fun isMissing(clip: Clip): Boolean = clip.uri in missingMedia

    val musicMissing: Boolean get() = project?.music?.let { it.uri in missingMedia } == true

    val selectedOverlay: OverlayItem? get() = selectedOverlayId?.let { id -> project?.overlays?.firstOrNull { it.id == id } }

    val selectedVoice: VoiceOver? get() = selectedVoiceId?.let { id -> project?.voiceOvers?.firstOrNull { it.id == id } }

    /** Slow work or a recording is under way: edits wait until it's over. */
    val busy: Boolean get() = work != null || recording != null

    val durationUs: Long get() = project?.durationUs ?: 0L

    /** A project keeps at least one clip. */
    val canDeleteSelected: Boolean get() = selectedClip != null && (project?.clips?.size ?: 0) > 1

    /** The selected clip leads into another, so the cut between them can have a transition. */
    val canTransitionSelected: Boolean get() = selectedClipId != null && nextClip(selectedClipId) != null

    /** The clip whose cut into the next one the transition panel is open on. */
    val transitionClipId: String? get() = selectedClipId?.takeIf { panel == EditorPanel.TRANSITION }

    /** What about the selected clip the keyframe buttons work on: what its open panel sets, if keyframes can change it. */
    val keyedProperty: ClipProperty? get() = if (selectedClipId == null) null else panel?.keyed

    /** The clip after [clipId], or null after the last one. */
    fun nextClip(clipId: String): Clip? {
        val clips = project?.clips ?: return null
        val index = clips.indexOfFirst { it.id == clipId }
        return if (index < 0) null else clips.getOrNull(index + 1)
    }
}

/** The export sheet: the settings to pick, then how the export is going and where the video went. */
data class ExportUiState(
    val sheetOpen: Boolean = false,
    val choices: ExportChoices = ExportChoices(),
    val status: ExportStatus = ExportStatus.Idle,
)

/** Short messages for the snackbar. */
sealed interface EditorMessage {
    data object SplitNotPossible : EditorMessage

    data object ReplayNotPossible : EditorMessage

    data object FreezeNotPossible : EditorMessage

    data object FreezeFailed : EditorMessage

    data object AddFailed : EditorMessage

    data class AddSkipped(val count: Int) : EditorMessage

    data object SaveFailed : EditorMessage

    /** The race clock can only be set on video footage. */
    data object ClockNotPossible : EditorMessage

    data object LookAppliedToAll : EditorMessage

    /** Every cut has the selected cut's transition now. */
    data object TransitionAppliedToAll : EditorMessage

    /** Every cut is a plain cut now. */
    data object TransitionsRemoved : EditorMessage

    /** A picked song couldn't be read. */
    data object MusicFailed : EditorMessage

    /** [count] of the project's files can't be read any more. */
    data class MediaMissing(val count: Int) : EditorMessage

    /** The file picked to relink a clip can't be read, or isn't the clip's kind. */
    data object RelinkFailed : EditorMessage

    /** A watch activity is linked: the overlays that show it can be added now. */
    data object ActivityLinked : EditorMessage

    /** The watch's timer never read the time typed in: the activity is shorter. */
    data object ActivityTimeNotFound : EditorMessage

    /** There's no footage at the playhead to line up with the activity. */
    data object ActivitySyncNotPossible : EditorMessage

    /** The microphone couldn't record: another app has it, or nothing was recorded. */
    data object RecordFailed : EditorMessage

    /** The app may not use the microphone, so it can't record a voice-over. */
    data object MicrophoneDenied : EditorMessage

    /** A recording too short to keep was let go. */
    data object VoiceTooShort : EditorMessage
}

/**
 * The video editor's state and edits. Every edit is one of the core's pure [VideoEdits] functions applied to the
 * present project in an undo [History]. Changes are saved shortly after they happen, and the preview reloads once
 * the user pauses, so a quick series of edits costs one reload.
 *
 * Edits made with a finger on the screen (trim handles, sliders) are continuous: they change the project live and
 * become one undo step when [finishContinuousEdit] is called.
 */
class VideoEditorViewModel(
    private val projectId: String,
    private val projects: ProjectRepository,
    private val preview: ProjectPreview,
    private val factory: ProjectFactory,
    private val probe: suspend (Uri) -> ProbedMedia?,
    /** Keeps access to a picked file after the app restarts. */
    private val keepAccess: (Uri) -> Unit,
    /** Saves the frame of the video at the given source time as a JPEG file. Throws IOException on failure. */
    private val grabFrame: suspend (uri: String, sourceUs: Long, target: File) -> Unit,
    /** For the last save, which must finish after the editor has closed. */
    private val saveScope: CoroutineScope,
    private val exportQueue: ExportQueue,
    /** What this phone can export the project as. May take a moment the first time. */
    private val exportChoices: suspend (VideoProject) -> ExportChoices,
    /** A new overlay moved, if needed, so all of it is on the canvas. */
    private val placeNew: (VideoProject, OverlayItem) -> OverlayItem = { _, overlay -> overlay },
    /** The units new stats start in. */
    private val statsUnits: suspend () -> UnitSystem = { UnitSystem.METRIC },
    /** The length and name of a picked song, or null if it can't be read. */
    private val probeAudio: suspend (Uri) -> ProbedAudio? = { null },
    /** Whether a media file can still be opened. */
    private val canRead: suspend (uri: String) -> Boolean = { true },
    private val now: () -> Long = System::currentTimeMillis,
    /** For linking watch activities. Without it the editor offers none, as in tests that don't need them. */
    private val activities: ActivityServices? = null,
    /** Records voice-overs. Without it the editor records none. */
    private val recorder: VoiceRecorder? = null,
) : ViewModel() {

    private var history: History<VideoProject>? = null
    private val present: VideoProject? get() = history?.present

    /** The history before the continuous edit in progress, or null when there's none. */
    private var continuousBase: History<VideoProject>? = null
    private var continuousBasePlayheadUs = 0L

    private val _uiState = MutableStateFlow(VideoEditorUiState())
    val uiState: StateFlow<VideoEditorUiState> = _uiState.asStateFlow()

    private val _playheadUs = MutableStateFlow(0L)

    /** Where the timeline's playhead is, in timeline microseconds. Changes every frame during playback. */
    val playheadUs: StateFlow<Long> = _playheadUs.asStateFlow()

    val previewState: StateFlow<PreviewState> get() = preview.state

    /** The player to show on screen. */
    val player: StateFlow<androidx.media3.common.Player?> get() = preview.player

    private val messages = Channel<EditorMessage>(Channel.BUFFERED)

    /** One-time messages for the snackbar. */
    val messageFlow: Flow<EditorMessage> = messages.receiveAsFlow()

    private val _exportState = MutableStateFlow(ExportUiState())

    /** The export sheet. Kept apart from [uiState] because progress changes often. */
    val exportState: StateFlow<ExportUiState> = _exportState.asStateFlow()

    /** The latest export of this project, from the queue. */
    private var latestRun: ExportRun? = null

    /** The export whose result this editor shows: one it started, or one it saw running. */
    private var followedRunId: String? = null

    /** Between tapping Export and the queue taking the export, while the project saves. */
    private var exportStarting = false

    /** Why an export couldn't even start. */
    private var startFailure: ExportFailure? = null

    /** The preview has let go of its decoders so the export can have them. */
    private var previewOnHold = false

    /** Media files found unreadable, of this project or of earlier versions of it in the history. */
    private var unreadable: Set<String> = emptySet()

    /** Media files checked, readable or not. */
    private val checkedMedia = mutableSetOf<String>()

    private var scrubbing = false

    /** Where playback pauses by itself: the end of a transition or an animation played after a change. */
    private var playUntilUs: Long? = null

    /** Where the playhead goes back to once playback pauses there by itself, or null to stay. */
    private var returnToUs: Long? = null

    /** What was selected when the transition panel opened, selected again when it closes. */
    private var selectionBeforeTransition: String? = null

    /** The voice-over the microphone is recording, once it has started. */
    private var activeVoice: ActiveVoice? = null

    /** Starts the microphone once the video plays, for the recording in [VideoEditorUiState.recording]. */
    private var recordingJob: Job? = null
    private var reloadJob: Job? = null
    private var saveJob: Job? = null

    /** Picks the watch activity to link; null without [activities]. */
    val activityPicker: ActivityPicker? =
        activities?.let { ActivityPicker(viewModelScope, it.garmin, it.store, it.readFile) }

    /** The activity file whose track is in the state, or being read. */
    private var trackFile: String? = null
    private var trackJob: Job? = null
    private val saveLock = Mutex()
    private var lastSaved: VideoProject? = null

    init {
        viewModelScope.launch { load() }
        viewModelScope.launch {
            // When playback stops on its own (at the end), the playhead stays where it stopped.
            var wasPlaying = false
            var problem: PreviewProblem? = null
            preview.state.collect { state ->
                if (wasPlaying && !state.isPlaying && !scrubbing) syncPlayheadWithPlayback()
                wasPlaying = state.isPlaying
                // A voice-over records while the video plays: pausing it, its end or an error stops the recording.
                val recording = _uiState.value.recording
                val recordingStopped = !state.playWhenReady || state.hasEnded || state.problem != null
                if (recording?.startUs != null && !recording.saving && recordingStopped) stopVoiceOver()
                // A file the preview can't read has most likely gone: if so, it's marked and a stand-in plays.
                if (state.problem == PreviewProblem.FILE && problem != PreviewProblem.FILE) checkMedia()
                problem = state.problem
            }
        }
        viewModelScope.launch {
            exportQueue.latest(projectId).collect { run ->
                latestRun = run
                // An export seen running here has its result shown here. Older results stay in the notifications.
                if (run?.status is ExportStatus.Running) followedRunId = run.id
                publishExport()
            }
        }
    }

    private suspend fun load() {
        val project = try {
            projects.load(projectId) as? VideoProject
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't read project $projectId", e)
            null
        }
        if (project == null) {
            _uiState.value = VideoEditorUiState(loading = false, missing = true)
            return
        }
        // Recordings that no version of the project uses: the history starts afresh, so nothing can bring them back.
        projects.pruneFiles(projectId, VOICE_DIR, project.voiceOvers.mapNotNullTo(HashSet()) { it.uri.toUri().lastPathSegment })
        history = History.of(project)
        lastSaved = project
        // Files of activities linked before are kept for undo while the project is open; a fresh history needs none.
        activities?.let { services -> viewModelScope.launch { services.store.prune(projectId, project.activity?.file) } }
        // Before the preview starts, so it starts with stand-ins for missing files rather than an error.
        refreshMissing(MissingMedia.uris(project), reload = false)
        publish()
        preview.show(project, 0, missingIn(project))
        updateExportChoices(project)
    }

    // ---- Playback -------------------------------------------------------------------------------

    fun togglePlayback() = if (preview.state.value.playWhenReady) pause() else play()

    fun play() {
        val durationUs = _uiState.value.durationUs
        // While a voice-over is being kept, the video waits.
        if (present == null || durationUs <= 0 || _uiState.value.recording != null) return
        playUntilUs = null
        returnToUs = null
        finishContinuousEdit()
        if (_playheadUs.value >= durationUs - END_TOLERANCE_US) {
            // At the end, play starts over.
            _playheadUs.value = 0
            preview.seekTo(0)
        }
        flushReload()
        preview.play()
    }

    fun pause() {
        // Pausing stops a voice-over being recorded, and that pauses the video.
        if (_uiState.value.recording != null) return stopVoiceOver()
        playUntilUs = null
        returnToUs = null
        val wasPlaying = preview.state.value.isPlaying
        preview.pause()
        // Only a playing preview has moved on from the playhead.
        if (wasPlaying) syncPlayheadWithPlayback()
    }

    /**
     * Moves the playhead along with playback. The screen calls this on every frame while the preview plays. A
     * transition played after a change pauses once it's over.
     */
    fun onPlaybackFrame() {
        if (scrubbing) return
        syncPlayheadWithPlayback()
        val stopUs = playUntilUs ?: return
        if (_playheadUs.value < stopUs) return
        val backUs = returnToUs
        pause()
        if (backUs != null) seekPlayhead(backUs)
    }

    fun startScrubbing() {
        if (scrubbing) return
        playUntilUs = null
        returnToUs = null
        if (preview.state.value.playWhenReady) preview.pause()
        scrubbing = true
        preview.setScrubbing(true)
    }

    fun scrubTo(timelineUs: Long) {
        val clamped = timelineUs.coerceIn(0, _uiState.value.durationUs)
        if (clamped == _playheadUs.value) return
        _playheadUs.value = clamped
        preview.seekTo(clamped)
    }

    fun finishScrubbing() {
        if (!scrubbing) return
        scrubbing = false
        preview.setScrubbing(false)
        // Land exactly on the playhead: scrubbing may have shown a nearby frame.
        preview.seekTo(_playheadUs.value)
    }

    private fun syncPlayheadWithPlayback() {
        _playheadUs.value = preview.positionUs.coerceIn(0, _uiState.value.durationUs)
    }

    // ---- Selection and panels -------------------------------------------------------------------

    /** Selects a clip, or nothing. Either way, no overlay stays selected. */
    fun selectClip(clipId: String?) {
        finishContinuousEdit()
        _uiState.update { state ->
            val clip = clipId?.let { id -> state.project?.clips?.firstOrNull { it.id == id } }
            // A clip's panel follows the selection to another clip, but speed not to a photo; the project's panels
            // and the transition close.
            val panel = state.panel?.takeIf { it.followsSelection && clip != null && !(it == EditorPanel.SPEED && clip.isImage) }
            state.copy(selectedClipId = clip?.id, selectedOverlayId = null, selectedVoiceId = null, panel = panel)
        }
        val state = _uiState.value
        if (state.keyedProperty != null) state.selectedClipId?.let(::bringPlayheadTo)
    }

    /**
     * Opens [panel]. A clip's panel acts on the selected clip, or on the clip at the playhead if none is selected;
     * the project's panels leave nothing selected.
     */
    fun openPanel(panel: EditorPanel) {
        finishContinuousEdit()
        val project = present ?: return
        if (panel.forClip) {
            val clipId = _uiState.value.selectedClipId
                ?: TimelineMath.locate(project.clips, _playheadUs.value.coerceAtMost(project.durationUs - 1))?.clip?.id
                ?: return
            if (panel == EditorPanel.TRANSITION) return openTransition(clipId)
            _uiState.update { it.copy(selectedClipId = clipId, selectedOverlayId = null, selectedVoiceId = null, panel = panel) }
            if (panel.keyed != null) bringPlayheadTo(clipId)
        } else {
            _uiState.update { it.copy(selectedClipId = null, selectedOverlayId = null, selectedVoiceId = null, panel = panel) }
        }
    }

    /**
     * Puts the playhead on [clipId], at the nearest moment it shows, if it's elsewhere: the preview then shows the clip
     * a panel changes, and keyframes go where they can.
     */
    private fun bringPlayheadTo(clipId: String) {
        val project = present ?: return
        val startUs = TimelineMath.clipStartUs(project.clips, clipId) ?: return
        val clip = project.clip(clipId) ?: return
        val endUs = startUs + TimelineMath.durationUs(clip)
        val at = _playheadUs.value
        if (at in startUs until endUs) return
        goTo(at.coerceIn(startUs, (endUs - 1).coerceAtLeast(startUs)))
    }

    fun closePanel() {
        finishContinuousEdit()
        if (_uiState.value.recording != null) stopVoiceOver()
        _uiState.update { state ->
            if (state.panel == EditorPanel.VOICE) {
                // The voice-over just recorded was selected to show where it went: that's done with too.
                state.copy(panel = null, selectedVoiceId = null)
            } else if (state.panel == EditorPanel.TRANSITION) {
                // Back to what was selected before the transition panel opened, which may be nothing.
                val before = selectionBeforeTransition?.takeIf { id -> state.project?.clips?.any { it.id == id } == true }
                state.copy(panel = null, selectedClipId = before)
            } else {
                state.copy(panel = null)
            }
        }
        selectionBeforeTransition = null
    }

    // ---- Clip edits -----------------------------------------------------------------------------

    /** Splits the clip under the playhead. A selected clip stays selected on the part after the playhead. */
    fun split() {
        val project = present ?: return
        val at = _playheadUs.value
        val splitClipId = TimelineMath.locate(project.clips, at)?.clip?.id
        val newId = factory.id()
        if (!edit { VideoEdits.splitAt(it, at, newId) }) {
            messages.trySend(EditorMessage.SplitNotPossible)
            return
        }
        if (splitClipId != null && splitClipId == _uiState.value.selectedClipId) selectClip(newId)
    }

    fun duplicateSelected() {
        val clipId = _uiState.value.selectedClipId ?: return
        val newId = factory.id()
        if (edit { VideoEdits.duplicateClip(it, clipId, newId) }) selectClip(newId)
    }

    fun deleteSelected() {
        val state = _uiState.value
        if (!state.canDeleteSelected) return
        val clipId = state.selectedClipId ?: return
        edit { VideoEdits.removeClip(it, clipId) }
        selectClip(null)
    }

    fun moveClip(fromIndex: Int, toIndex: Int) {
        edit { VideoEdits.moveClip(it, fromIndex, toIndex) }
    }

    /**
     * Continuous trim of one [edge] of a clip, to the source range [startUs]..[endUs] (for images only the length
     * counts). Callers compute both ends from the clip as it was when the drag began.
     */
    fun trimClip(clipId: String, edge: TrimEdge, startUs: Long, endUs: Long) {
        editContinuously { VideoEdits.trimClip(it, clipId, startUs, endUs) }
        if (edge == TrimEdge.START) {
            // A clip's start stays put on the timeline, so trimming its start slides all later footage. Moving
            // the playhead by the same amount keeps that footage still on screen while the edge follows the finger.
            val before = continuousBase?.present?.clip(clipId) ?: return
            val after = present?.clip(clipId) ?: return
            val shiftUs = TimelineMath.durationUs(before) - TimelineMath.durationUs(after)
            _playheadUs.value = (continuousBasePlayheadUs - shiftUs).coerceIn(0, _uiState.value.durationUs)
        }
    }

    /**
     * Sets the selected clip's speed: with speed keyframes, at the keyframe at the playhead, added if there's none.
     * Continuous unless [final], as for a tap on a preset. The playhead stays on the moment of the footage it shows,
     * so that frame stays on screen as the clip around it gets longer or shorter.
     */
    fun setSpeed(speed: Float, final: Boolean = false) {
        val clipId = _uiState.value.selectedClipId ?: return
        val at = _playheadUs.value
        keepingFootageAtPlayhead { editContinuously { ClipKeyEdits.setSpeed(it, clipId, at, speed) } }
        if (final) finishContinuousEdit()
    }

    /**
     * Ramps the selected clip's speed as [preset] says, one undo step, and plays the clip to show it. Hero and bullet
     * time slow down around the moment at the playhead.
     */
    fun applySpeedRamp(preset: SpeedRampPreset) {
        finishContinuousEdit()
        val clipId = _uiState.value.selectedClipId ?: return
        val at = _playheadUs.value
        if (edit { ClipKeyEdits.applySpeedRamp(it, clipId, preset, at) }) playClip(clipId)
    }

    /** Plays the selected clip at normal speed all the way through, without its ramp: one undo step. */
    fun resetSpeed() {
        finishContinuousEdit()
        val clipId = _uiState.value.selectedClipId ?: return
        keepingFootageAtPlayhead { edit { ClipKeyEdits.resetSpeed(it, clipId) } }
    }

    /**
     * Runs [change], an edit that may make clips longer or shorter, and moves the playhead with the footage it was on,
     * so the same frame stays under it. Later edits at the playhead then find the same moment of that footage.
     */
    private inline fun keepingFootageAtPlayhead(change: () -> Unit) {
        val before = present
        val anchor = before?.let { TimelineMath.locate(it.clips, _playheadUs.value) }
        change()
        val after = present ?: return
        if (anchor == null || after === before) return
        val movedUs = TimelineMath.toTimelineUs(after.clips, anchor.clip.id, anchor.sourceUs) ?: return
        _playheadUs.value = movedUs.coerceIn(0, _uiState.value.durationUs)
    }

    /**
     * Sets the selected clip's volume, 0 to 1: with volume keyframes, at the keyframe at the playhead, added if there's
     * none. Continuous unless [final].
     */
    fun setVolume(volume: Float, final: Boolean = false) {
        val clipId = _uiState.value.selectedClipId ?: return
        val at = _playheadUs.value
        editContinuously { ClipKeyEdits.setVolume(it, clipId, at, volume) }
        if (final) finishContinuousEdit()
    }

    /** Silences the selected clip's sound at the playhead, or brings it back to full: see [setVolume]. */
    fun toggleMute() {
        val clipId = _uiState.value.selectedClipId ?: return
        val at = _playheadUs.value
        edit { project ->
            val volume = ClipKeyEdits.volumeAt(project, clipId, at) ?: return@edit project
            ClipKeyEdits.setVolume(project, clipId, at, if (volume > 0f) 0f else 1f)
        }
    }

    // ---- Framing ----------------------------------------------------------------------------------

    /**
     * Moves and zooms the selected clip's picture as fingers do on the preview, by [gesture]: with framing keyframes,
     * at the keyframe at the playhead, added if there's none. Continuous, until [finishContinuousEdit].
     */
    fun frameClip(gesture: FramingGesture) {
        val clipId = _uiState.value.selectedClipId ?: return
        val at = _playheadUs.value
        editContinuously { project ->
            val clip = project.clip(clipId) ?: return@editContinuously project
            val framing = ClipKeyEdits.framingAt(project, clipId, at) ?: return@editContinuously project
            val (width, height) = ClipKeyEdits.fittedSize(project, clip)
            val dragged = FramingMath.dragged(framing, gesture.dx, gesture.dy, width, height)
            val pinched = FramingMath.pinched(dragged, gesture.zoom, gesture.centerX, gesture.centerY, width, height)
            ClipKeyEdits.setFraming(project, clipId, at, pinched)
        }
    }

    /**
     * Zooms the selected clip's picture to [zoom] at the playhead around the middle of the frame, as a slider moves:
     * see [frameClip]. Continuous.
     */
    fun setZoom(zoom: Float) {
        val clipId = _uiState.value.selectedClipId ?: return
        val at = _playheadUs.value
        editContinuously { project ->
            val framing = ClipKeyEdits.framingAt(project, clipId, at) ?: return@editContinuously project
            ClipKeyEdits.setFraming(project, clipId, at, framing.copy(zoom = zoom))
        }
    }

    /** Moves the camera over all of the selected clip as [preset] says, one undo step, and plays the clip to show it. */
    fun applyFramingPreset(preset: FramingPreset) {
        finishContinuousEdit()
        val clipId = _uiState.value.selectedClipId ?: return
        edit { ClipKeyEdits.applyPreset(it, clipId, preset) }
        playClip(clipId)
    }

    /** Shows the selected clip's picture just as the canvas fits it, all the way through: one undo step. */
    fun resetFraming() {
        finishContinuousEdit()
        val clipId = _uiState.value.selectedClipId ?: return
        val at = _playheadUs.value
        edit { project ->
            val cleared = ClipKeyEdits.clearKeyframes(project, clipId, ClipProperty.FRAMING, at)
            ClipKeyEdits.setFraming(cleared, clipId, at, Framing.NONE)
        }
    }

    /** Plays [clipId] from its start to its end, then goes back to its start. */
    private fun playClip(clipId: String) {
        val project = present ?: return
        val startUs = TimelineMath.clipStartUs(project.clips, clipId) ?: return
        val clip = project.clip(clipId) ?: return
        playRange(startUs, startUs + TimelineMath.durationUs(clip) - 1, thenUs = startUs)
    }

    /** Instant replay of the moments before the playhead, selected and ready to watch. */
    fun insertReplay() {
        val at = _playheadUs.value
        val replayId = factory.id()
        val splitId = factory.id()
        if (!edit { VideoEdits.insertReplay(it, at, replayId, splitId) }) {
            messages.trySend(EditorMessage.ReplayNotPossible)
            return
        }
        selectClip(replayId)
        moveTo(replayId)
    }

    /** Holds the frame under the playhead as a still. Grabbing the frame takes a moment. */
    fun insertFreezeFrame() {
        val project = present ?: return
        if (_uiState.value.work != null) return
        val at = _playheadUs.value
        val source = VideoEdits.freezeFrameSource(project, at)
        if (source == null) {
            messages.trySend(EditorMessage.FreezeNotPossible)
            return
        }
        finishContinuousEdit()
        val frameId = factory.id()
        _uiState.update { it.copy(work = EditorWork.FREEZING_FRAME) }
        viewModelScope.launch {
            try {
                val file = File(File(projects.projectDir(projectId), FRAMES_DIR), "$frameId.jpg")
                grabFrame(source.uri, source.sourceUs, file)
                val splitId = factory.id()
                if (edit { VideoEdits.insertFreezeFrame(it, at, Uri.fromFile(file).toString(), frameId, splitId) }) {
                    selectClip(frameId)
                    moveTo(frameId)
                }
            } catch (e: IOException) {
                Log.w(TAG, "Couldn't grab the frame at ${source.sourceUs} µs", e)
                messages.trySend(EditorMessage.FreezeFailed)
            } finally {
                _uiState.update { it.copy(work = null) }
            }
        }
    }

    /** Adds picked videos and photos at the end, in the order picked, and shows the first one. */
    fun addMedia(uris: List<Uri>) {
        if (uris.isEmpty() || present == null || _uiState.value.work != null) return
        finishContinuousEdit()
        _uiState.update { it.copy(work = EditorWork.ADDING_MEDIA) }
        viewModelScope.launch {
            try {
                val limit = Semaphore(PROBE_PARALLELISM)
                val media = uris.map { uri -> async { limit.withPermit { probe(uri) } } }.awaitAll().filterNotNull()
                if (media.isEmpty()) {
                    messages.trySend(EditorMessage.AddFailed)
                    return@launch
                }
                media.forEach { keepAccess(it.uri.toUri()) }
                val clips = factory.clips(media)
                if (edit { VideoEdits.addClips(it, clips) }) {
                    selectClip(clips.first().id)
                    moveTo(clips.first().id)
                }
                val skipped = uris.size - media.size
                if (skipped > 0) messages.trySend(EditorMessage.AddSkipped(skipped))
            } finally {
                _uiState.update { it.copy(work = null) }
            }
        }
    }

    /**
     * Shows the video or photo picked at [uri] over the video, picture-in-picture, from the playhead: a video for as
     * long as it plays there, a photo for a few seconds. One undo step; the new layer is selected.
     */
    fun addLayer(uri: Uri) {
        if (present == null || _uiState.value.work != null) return
        finishContinuousEdit()
        _uiState.update { it.copy(work = EditorWork.ADDING_LAYER) }
        viewModelScope.launch {
            try {
                val media = probe(uri)
                if (media == null) {
                    messages.trySend(EditorMessage.AddFailed)
                    return@launch
                }
                keepAccess(media.uri.toUri())
                val project = present ?: return@launch
                val layer = OverlayFactory.layer(
                    id = factory.id(),
                    project = project,
                    playheadUs = _playheadUs.value,
                    uri = media.uri,
                    kind = media.kind,
                    media = media.info,
                    durationUs = media.durationUs,
                )
                addOverlay(layer)
            } finally {
                _uiState.update { it.copy(work = null) }
            }
        }
    }

    /**
     * Plays the file picked at [uri] wherever the project played [clipId]'s file: the same video or photo found
     * again after it was moved, or another one. Trims and everything else stay as they were. One undo step.
     */
    fun relink(clipId: String, uri: Uri) {
        val clip = present?.clip(clipId) ?: return
        if (_uiState.value.work != null) return
        finishContinuousEdit()
        _uiState.update { it.copy(work = EditorWork.RELINKING) }
        viewModelScope.launch {
            try {
                val file = probe(uri)?.let { factory.clips(listOf(it)).single() }
                if (file == null || file.kind != clip.kind) {
                    messages.trySend(EditorMessage.RelinkFailed)
                    return@launch
                }
                keepAccess(uri)
                // Just read, so it's there.
                checkedMedia += file.uri
                val wasMissing = file.uri in unreadable
                unreadable = unreadable - file.uri
                if (!edit { VideoEdits.relink(it, clip.uri, file) } && wasMissing) {
                    // The very same file, back again.
                    publish()
                    scheduleReload(0)
                }
            } finally {
                _uiState.update { it.copy(work = null) }
            }
        }
    }

    /**
     * Loads the preview again after it stopped on an error. The project's files are checked first, so one that's gone
     * plays as a stand-in instead.
     */
    fun retryPreview() {
        val project = present ?: return
        viewModelScope.launch {
            refreshMissing(MissingMedia.uris(project), reload = false)
            reloadJob?.cancel()
            if (previewOnHold) return@launch
            present?.let { preview.retry(it, _playheadUs.value, missingIn(it)) }
        }
    }

    /**
     * Checks again that the project's files can be read, as when the app comes back to the front: meanwhile, files
     * may have been deleted, or come back.
     */
    fun checkMedia() {
        val project = present ?: return
        viewModelScope.launch { refreshMissing(MissingMedia.uris(project)) }
    }

    // ---- Looks, canvas and music -----------------------------------------------------------------

    /**
     * The selected clip's look as a slider moves: with look keyframes, at the keyframe at the playhead, added if
     * there's none. Live in the preview, one undo step per gesture.
     */
    fun changeLook(look: Look) {
        val clipId = _uiState.value.selectedClipId ?: return
        val at = _playheadUs.value
        editContinuously { ClipKeyEdits.setLook(it, clipId, at, look) }
    }

    /** Gives the selected clip [look] at once, as a tap does, as [changeLook] would: one undo step. */
    fun pickLook(look: Look) {
        val clipId = _uiState.value.selectedClipId ?: return
        val at = _playheadUs.value
        edit { ClipKeyEdits.setLook(it, clipId, at, look) }
    }

    /** Gives every other clip the look the selected clip has at the playhead, all the way through: one undo step. */
    fun applyLookToAll() {
        finishContinuousEdit()
        val clipId = _uiState.value.selectedClipId ?: return
        val at = _playheadUs.value
        edit { ClipKeyEdits.setLookForAll(it, clipId, at) }
        messages.trySend(EditorMessage.LookAppliedToAll)
    }

    // ---- Transitions ------------------------------------------------------------------------------

    /**
     * Opens the transition panel on the cut after [clipId], selecting that clip while it's open. The last clip ends
     * the video: there's no cut after it.
     */
    fun openTransition(clipId: String) {
        finishContinuousEdit()
        val state = _uiState.value
        if (state.nextClip(clipId) == null) return
        if (state.panel != EditorPanel.TRANSITION) selectionBeforeTransition = state.selectedClipId
        _uiState.update {
            it.copy(selectedClipId = clipId, selectedOverlayId = null, selectedVoiceId = null, panel = EditorPanel.TRANSITION)
        }
    }

    /**
     * Gives the selected clip's cut a [type] of transition, or makes it a plain cut (null): one undo step. A new
     * transition keeps the length of the one before. The preview then plays it, even when it was already there.
     */
    fun pickTransition(type: TransitionType?) {
        val clip = _uiState.value.selectedClip ?: return
        val transition = type?.let { Transition(it, clip.transition?.durationUs ?: Transition.DEFAULT_DURATION_US) }
        edit { VideoEdits.setTransition(it, clip.id, transition) }
        if (transition != null) playTransition(clip.id)
    }

    /** The length of the selected cut's transition as a slider moves: live in the preview, one undo step per gesture. */
    fun changeTransitionLength(durationUs: Long) {
        val clip = _uiState.value.selectedClip ?: return
        val transition = clip.transition ?: return
        editContinuously { VideoEdits.setTransition(it, clip.id, transition.copy(durationUs = durationUs)) }
    }

    /** Ends a change of length, and plays the transition as it is now. */
    fun finishTransitionLength() {
        finishContinuousEdit()
        _uiState.value.selectedClip?.takeIf { it.transition != null }?.let { playTransition(it.id) }
    }

    /** Gives every cut the selected cut's transition, or makes them all plain cuts: one undo step. */
    fun applyTransitionToAll() {
        finishContinuousEdit()
        val clip = _uiState.value.selectedClip ?: return
        edit { VideoEdits.setTransitionForAll(it, clip.transition) }
        messages.trySend(if (clip.transition == null) EditorMessage.TransitionsRemoved else EditorMessage.TransitionAppliedToAll)
    }

    /** Plays the transition out of [clipId], from a little before it to a little after it, then pauses. */
    private fun playTransition(clipId: String) {
        val project = present ?: return
        val index = project.clips.indexOfFirst { it.id == clipId }
        if (index < 0) return
        val transition = TransitionMath.effective(project.clips[index], project.clips.getOrNull(index + 1)) ?: return
        val cutUs = TimelineMath.startTimesUs(project.clips)[index + 1]
        val reachUs = transition.durationUs / 2 + TRANSITION_LEAD_US
        val fromUs = (cutUs - reachUs).coerceAtLeast(0)
        _playheadUs.value = fromUs
        preview.seekTo(fromUs)
        play()
        playUntilUs = (cutUs + reachUs).coerceAtMost(project.durationUs)
    }

    /** Changes the canvas. Overlays that would stick out of a new shape move back onto it. One undo step. */
    fun setCanvas(canvas: CanvasSpec) {
        edit { project ->
            val changed = VideoEdits.setCanvas(project, canvas)
            if (changed.canvas.aspect == project.canvas.aspect) {
                changed
            } else {
                changed.copy(overlays = changed.overlays.map { placeNew(changed, it) })
            }
        }
    }

    /**
     * Puts the song at [uri] under the video and opens its panel. A song replacing another keeps its volume, fades
     * and repeat setting, and starts from its beginning.
     */
    fun addMusic(uri: Uri) {
        if (_uiState.value.work != null) return
        viewModelScope.launch {
            _uiState.update { it.copy(work = EditorWork.ADDING_MUSIC) }
            try {
                val song = probeAudio(uri)
                if (song == null) {
                    messages.trySend(EditorMessage.MusicFailed)
                    return@launch
                }
                keepAccess(uri)
                edit { VideoEdits.setMusic(it, musicFor(song.uri, song.title, song.durationUs)) }
                openPanel(EditorPanel.MUSIC)
            } finally {
                _uiState.update { it.copy(work = null) }
            }
        }
    }

    /** Puts [song], one that comes with the app, under the video like [addMusic], and opens the music panel. */
    fun chooseSong(song: LibrarySong) {
        if (_uiState.value.work != null) return
        if (present?.music?.uri != song.uri) {
            edit { VideoEdits.setMusic(it, musicFor(song.uri, song.title, song.durationUs)) }
        }
        openPanel(EditorPanel.MUSIC)
    }

    /** A song in place of the one under the video, keeping its volume, fades and repeat setting, from its start. */
    private fun musicFor(uri: String, title: String, durationUs: Long): MusicTrack =
        present?.music?.copy(uri = uri, title = title, sourceDurationUs = durationUs, startOffsetUs = 0)
            ?: MusicTrack(uri = uri, title = title, sourceDurationUs = durationUs)

    /** New music settings as a slider moves: one undo step per gesture. */
    fun changeMusic(music: MusicTrack) {
        if (present?.music == null) return
        editContinuously { VideoEdits.setMusic(it, music) }
    }

    /** New music settings from a tap: one undo step. */
    fun pickMusic(music: MusicTrack) {
        if (present?.music == null) return
        edit { VideoEdits.setMusic(it, music) }
    }

    fun removeMusic() {
        edit { VideoEdits.setMusic(it, null) }
        closePanel()
    }

    /** The level of every clip's own sound, as a slider moves: one undo step per gesture. */
    fun setVideoVolume(level: Float) {
        editContinuously { VideoEdits.setClipAudioLevel(it, level) }
    }

    // ---- Voice-overs ----------------------------------------------------------------------------

    /**
     * Starts recording a voice-over from the playhead, or from the start when the playhead is at the end. The video
     * plays without sound, and the microphone starts once it plays, so the voice lines up with what was on screen. It
     * records until [stopVoiceOver], or until the video is paused or ends.
     */
    fun startVoiceOver() {
        val project = present ?: return
        val recorder = recorder ?: return
        val totalUs = project.durationUs
        if (_uiState.value.busy || previewOnHold || totalUs <= 0) return
        finishContinuousEdit()
        playUntilUs = null
        returnToUs = null
        val fromUs = _playheadUs.value.takeIf { it <= totalUs - VoiceEdits.MIN_DURATION_US } ?: 0L
        val id = factory.id()
        val file = File(File(projects.projectDir(projectId), VOICE_DIR), "$id.$VOICE_EXTENSION")
        _uiState.update {
            it.copy(
                recording = VoiceRecording(),
                panel = EditorPanel.VOICE,
                selectedClipId = null,
                selectedOverlayId = null,
                selectedVoiceId = null,
            )
        }
        preview.setMuted(true)
        _playheadUs.value = fromUs
        flushReload()
        preview.seekTo(fromUs)
        preview.play()
        recordingJob = viewModelScope.launch {
            val playing = withTimeoutOrNull(RECORD_START_TIMEOUT_MS) { preview.state.first { it.isPlaying } } != null
            if (!playing) return@launch failRecording()
            try {
                recorder.start(file)
            } catch (e: CancellationException) {
                // Stopped while the microphone was starting, which it may have done all the same.
                withContext(NonCancellable) { recorder.stop() }
                file.delete()
                throw e
            } catch (e: IOException) {
                Log.w(TAG, "Couldn't start recording", e)
                return@launch failRecording()
            }
            val startUs = preview.positionUs.coerceIn(0, totalUs)
            activeVoice = ActiveVoice(id, file, startUs)
            _uiState.update { it.copy(recording = VoiceRecording(startUs = startUs)) }
        }
    }

    /**
     * Stops recording, and adds what was recorded where it started, in one undo step; selected, if the recording panel
     * is still open. A recording too short to keep is let go.
     */
    fun stopVoiceOver() {
        val recording = _uiState.value.recording ?: return
        if (recording.saving) return
        val starting = recordingJob
        recordingJob = null
        _uiState.update { it.copy(recording = recording.copy(saving = true)) }
        stopRecordingPlayback()
        viewModelScope.launch {
            // A microphone still starting finishes first, so it's known whether there's a recording to keep.
            starting?.cancelAndJoin()
            val voice = activeVoice
            activeVoice = null
            val lengthUs = if (voice != null) recorder?.stop() else null
            _uiState.update { it.copy(recording = null) }
            if (voice == null) return@launch
            if (lengthUs == null) {
                messages.trySend(EditorMessage.RecordFailed)
                return@launch
            }
            val added = VoiceOver(voice.id, Uri.fromFile(voice.file).toString(), voice.startUs, lengthUs)
            if (edit { VoiceEdits.add(it, added) }) {
                // Selected to show where it went, while the recording panel stays open for another take.
                _uiState.update { if (it.panel == EditorPanel.VOICE) it.copy(selectedVoiceId = voice.id) else it }
            } else {
                voice.file.delete()
                messages.trySend(EditorMessage.VoiceTooShort)
            }
        }
    }

    /** How loud the microphone is while recording, 0..1, for a level meter. */
    fun voiceLevel(): Float = if (activeVoice != null) recorder?.level() ?: 0f else 0f

    /** The app may not use the microphone. */
    fun microphoneDenied() {
        messages.trySend(EditorMessage.MicrophoneDenied)
    }

    /** Selects a voice-over to change, or none. */
    fun selectVoice(voiceId: String?) {
        finishContinuousEdit()
        val voice = voiceId?.let { id -> present?.voiceOvers?.firstOrNull { it.id == id } }
        _uiState.update { state ->
            if (voice == null) {
                state.copy(selectedVoiceId = null)
            } else {
                state.copy(selectedVoiceId = voice.id, selectedClipId = null, selectedOverlayId = null, panel = null)
            }
        }
    }

    /** The selected voice-over's volume, as a slider moves: one undo step per gesture. */
    fun setVoiceVolume(volume: Float) {
        val voiceId = _uiState.value.selectedVoiceId ?: return
        editContinuously { VoiceEdits.setVolume(it, voiceId, volume) }
    }

    /** A voice-over dragged along the timeline, to start at [startUs]: one undo step per gesture. */
    fun moveVoice(voiceId: String, startUs: Long) {
        editContinuously { VoiceEdits.move(it, voiceId, startUs) }
    }

    fun deleteSelectedVoice() {
        val voiceId = _uiState.value.selectedVoiceId ?: return
        edit { VoiceEdits.remove(it, voiceId) }
        _uiState.update { it.copy(selectedVoiceId = null) }
    }

    /** Whether the music goes down while voice-overs play. */
    fun setDuckMusic(duck: Boolean) {
        edit { VoiceEdits.setDuckMusic(it, duck) }
    }

    /** A recording whose microphone didn't start: back to editing, with a message. */
    private fun failRecording() {
        recordingJob = null
        _uiState.update { it.copy(recording = null) }
        stopRecordingPlayback()
        messages.trySend(EditorMessage.RecordFailed)
    }

    /** The video, which played without sound while recording, pauses and has its sound again. */
    private fun stopRecordingPlayback() {
        val wasPlaying = preview.state.value.isPlaying
        preview.pause()
        preview.setMuted(false)
        if (wasPlaying) syncPlayheadWithPlayback()
    }

    // ---- Overlays -------------------------------------------------------------------------------

    /**
     * Selects an overlay to edit, or none. An overlay is edited where it shows, so the playhead moves to its start
     * when it doesn't show at the playhead, or to where it has come in when it has an animation in. Unless
     * [showAtPlayhead] is false: when its bar on the timeline is about to be dragged, the timeline must stay put under
     * the finger.
     */
    fun selectOverlay(overlayId: String?, showAtPlayhead: Boolean = true) {
        finishContinuousEdit()
        val overlay = overlayId?.let { id -> present?.overlays?.firstOrNull { it.id == id } }
        _uiState.update { state ->
            if (overlay == null) {
                state.copy(selectedOverlayId = null)
            } else {
                state.copy(selectedOverlayId = overlay.id, selectedClipId = null, selectedVoiceId = null, panel = null)
            }
        }
        if (overlay != null && showAtPlayhead && !overlay.isVisibleAt(_playheadUs.value)) {
            val shownUs = OverlayMotion.settledAtUs(overlay)
            _playheadUs.value = shownUs
            preview.seekTo(shownUs)
        }
    }

    /** Adds [text] at the playhead for a few seconds. */
    fun addText(text: String) {
        val project = present ?: return
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        addOverlay(OverlayFactory.text(factory.id(), project, _playheadUs.value, trimmed))
    }

    /** Adds a scoreboard for the whole video: tennis scoring for tennis, a points counter for other sports. */
    fun addScoreboard() {
        val project = present ?: return
        addOverlay(OverlayFactory.scoreboard(factory.id(), project))
    }

    /** Adds the usual stats of the project's sport, for the whole video. */
    fun addStats() {
        viewModelScope.launch {
            val units = statsUnits()
            val project = present ?: return@launch
            addOverlay(OverlayFactory.stats(factory.id(), project, units))
        }
    }

    /** Adds a race clock for the whole video. */
    fun addRaceClock() {
        val project = present ?: return
        addOverlay(OverlayFactory.raceClock(factory.id(), project))
    }

    fun addBadge(badge: Badge) {
        val project = present ?: return
        addOverlay(OverlayFactory.badge(factory.id(), project, _playheadUs.value, badge))
    }

    fun addSticker(icon: SportIcon) {
        val project = present ?: return
        addOverlay(OverlayFactory.sticker(factory.id(), project, _playheadUs.value, icon))
    }

    private fun addOverlay(overlay: OverlayItem) {
        val project = present ?: return
        val placed = placeNew(project, overlay)
        if (edit { VideoEdits.addOverlay(it, placed) }) selectOverlay(placed.id)
    }

    /** Replaces an overlay with [overlay], which has the same ID: new text, style or settings. One undo step. */
    fun updateOverlay(overlay: OverlayItem) {
        edit { VideoEdits.updateOverlay(it, overlay) }
    }

    /** Gives the selected text the ready-made look [preset], animations and all: one undo step. The preview plays it. */
    fun pickTextStyle(preset: TextPreset) {
        val text = _uiState.value.selectedOverlay as? TextOverlay ?: return
        updateOverlay(TextPresets.apply(text, preset, animated = true))
        playEntrance()
    }

    /** Like [updateOverlay], as a slider moves: continuous, one undo step per gesture, until [finishContinuousEdit]. */
    fun changeOverlay(overlay: OverlayItem) {
        editContinuously { VideoEdits.updateOverlay(it, overlay) }
    }

    /**
     * Moves, scales or turns an overlay as a finger does: continuous, one undo step per gesture. An overlay with
     * keyframes moves at the playhead, where the keyframe there takes the new place: added if there's none.
     */
    fun transformOverlay(overlayId: String, transform: Transform) {
        editContinuously { MotionEdits.transformAt(it, overlayId, _playheadUs.value, OverlayPlacement.clamp(transform)) }
    }

    /**
     * Leaves the video or photo layer [layerId] out of the preview's frames while fingers move it and the editor draws
     * it itself (see [ProjectPreview.liftLayer]).
     */
    fun liftLayer(layerId: String) = preview.liftLayer(layerId)

    /** Puts a lifted layer back into the preview's frames: gives the version of the frame that shows it there. */
    fun dropLayer(layerId: String): Long = preview.dropLayer(layerId)

    /** Changes when an overlay shows, as a finger drags its ends on the timeline. Continuous. */
    fun setOverlayTiming(overlayId: String, startUs: Long, endUs: Long) {
        editContinuously { VideoEdits.setOverlayTiming(it, overlayId, startUs, endUs) }
    }

    /** Adds a copy of the selected overlay, a little beside it, and selects the copy. One undo step. */
    fun duplicateSelectedOverlay() {
        val overlayId = _uiState.value.selectedOverlayId ?: return
        val newId = factory.id()
        if (edit { VideoEdits.duplicateOverlay(it, overlayId, newId) }) selectOverlay(newId)
    }

    fun deleteSelectedOverlay() {
        val overlayId = _uiState.value.selectedOverlayId ?: return
        edit { VideoEdits.removeOverlay(it, overlayId) }
        selectOverlay(null)
    }

    // ---- Keyframes and animations ---------------------------------------------------------------

    /**
     * What the keyframe buttons work on: the selected overlay, or what the open panel sets about the selected clip
     * (see [VideoEditorUiState.keyedProperty]).
     */
    private sealed interface KeyTarget {
        data class Overlay(val overlayId: String) : KeyTarget

        data class ClipTrack(val clipId: String, val property: ClipProperty) : KeyTarget
    }

    private fun keyTarget(): KeyTarget? {
        val state = _uiState.value
        state.selectedOverlayId?.let { return KeyTarget.Overlay(it) }
        val clipId = state.selectedClipId ?: return null
        val property = state.keyedProperty ?: return null
        return KeyTarget.ClipTrack(clipId, property)
    }

    /** Adds a keyframe at the playhead, holding what it keys as it is then (see [keyTarget]). One undo step. */
    fun addKeyframe() {
        val at = _playheadUs.value
        when (val target = keyTarget() ?: return) {
            is KeyTarget.Overlay -> edit { MotionEdits.addKeyframe(it, target.overlayId, at) }
            is KeyTarget.ClipTrack -> edit { ClipKeyEdits.addKeyframe(it, target.clipId, target.property, at) }
        }
    }

    /** Removes the keyframe at the playhead. One undo step. */
    fun removeKeyframe() {
        val at = _playheadUs.value
        when (val target = keyTarget() ?: return) {
            is KeyTarget.Overlay -> edit { MotionEdits.removeKeyframe(it, target.overlayId, at) }
            is KeyTarget.ClipTrack -> edit { ClipKeyEdits.removeKeyframe(it, target.clipId, target.property, at) }
        }
    }

    /** Removes all the keyframes: what they keyed stays as it is at the playhead. One undo step. */
    fun clearKeyframes() {
        val at = _playheadUs.value
        when (val target = keyTarget() ?: return) {
            is KeyTarget.Overlay -> edit { MotionEdits.clearKeyframes(it, target.overlayId, at) }
            is KeyTarget.ClipTrack -> edit { ClipKeyEdits.clearKeyframes(it, target.clipId, target.property, at) }
        }
    }

    /** How things go from the keyframe at the playhead to the next one. One undo step. */
    fun setKeyframeEasing(easing: Easing) {
        val at = _playheadUs.value
        when (val target = keyTarget() ?: return) {
            is KeyTarget.Overlay -> edit { MotionEdits.setEasing(it, target.overlayId, at, easing) }
            is KeyTarget.ClipTrack -> edit { ClipKeyEdits.setEasing(it, target.clipId, target.property, at, easing) }
        }
    }

    /** Moves the playhead to the keyframe before it. */
    fun previousKeyframe() {
        keyframeTimes()?.lastOrNull { it < _playheadUs.value - ClipKeyEdits.KEYFRAME_REACH_US }?.let(::goTo)
    }

    /** Moves the playhead to the keyframe after it. */
    fun nextKeyframe() {
        keyframeTimes()?.firstOrNull { it > _playheadUs.value + ClipKeyEdits.KEYFRAME_REACH_US }?.let(::goTo)
    }

    /** When the keyframes the buttons work on are on the timeline, in order. */
    private fun keyframeTimes(): List<Long>? {
        val project = present ?: return null
        return when (val target = keyTarget() ?: return null) {
            is KeyTarget.Overlay -> project.overlays.firstOrNull { it.id == target.overlayId }?.let(MotionEdits::keyframeTimes)
            is KeyTarget.ClipTrack -> ClipKeyEdits.keyframeTimes(project, target.clipId, target.property)
        }
    }

    /**
     * Makes the selected overlay [opacity] solid at the playhead, as a slider moves: everywhere, or with keyframes at
     * the keyframe there. Continuous, until [finishContinuousEdit].
     */
    fun setOverlayOpacity(opacity: Float) {
        val overlayId = _uiState.value.selectedOverlayId ?: return
        editContinuously { MotionEdits.setOpacityAt(it, overlayId, _playheadUs.value, opacity) }
    }

    /**
     * Gives the selected overlay a [kind] of animation in or out ([entering]), or none (null): one undo step. A new
     * animation keeps the length of the one before, and the preview plays it.
     */
    fun pickAnimation(entering: Boolean, kind: AnimationKind?) {
        val overlay = _uiState.value.selectedOverlay ?: return
        val previous = if (entering) overlay.motion.enter else overlay.motion.exit
        val animation = kind?.let { OverlayMotion.animationOf(it, previous) }
        edit {
            if (entering) MotionEdits.setEnter(it, overlay.id, animation) else MotionEdits.setExit(it, overlay.id, animation)
        }
        if (animation != null) playAnimation(entering)
    }

    /** The length of the selected overlay's animation in or out, as a slider moves. Continuous. */
    fun changeAnimationLength(entering: Boolean, durationUs: Long) {
        val overlay = _uiState.value.selectedOverlay ?: return
        val animation = (if (entering) overlay.motion.enter else overlay.motion.exit) ?: return
        val changed = animation.copy(durationUs = durationUs)
        editContinuously {
            if (entering) MotionEdits.setEnter(it, overlay.id, changed) else MotionEdits.setExit(it, overlay.id, changed)
        }
    }

    /** Ends a change of length, and plays the animation as it is now. */
    fun finishAnimationLength(entering: Boolean) {
        finishContinuousEdit()
        playAnimation(entering)
    }

    /** Gives the selected overlay a [kind] of movement to repeat, or none (null): one undo step. The preview plays it. */
    fun pickLoop(kind: LoopKind?) {
        val overlay = _uiState.value.selectedOverlay ?: return
        val loop = kind?.let { LoopAnimation(it, overlay.motion.loop?.speed ?: 1f) }
        edit { MotionEdits.setLoop(it, overlay.id, loop) }
        if (loop != null) playLoop()
    }

    /** How fast the selected overlay's repeating movement goes, as a slider moves. Continuous. */
    fun changeLoopSpeed(speed: Float) {
        val overlay = _uiState.value.selectedOverlay ?: return
        val loop = overlay.motion.loop ?: return
        editContinuously { MotionEdits.setLoop(it, overlay.id, loop.copy(speed = speed)) }
    }

    /** Ends a change of speed, and plays the movement as it is now. */
    fun finishLoopSpeed() {
        finishContinuousEdit()
        playLoop()
    }

    /**
     * Plays the selected overlay's animation in, then stays where it has settled; or its animation out from a little
     * before, then goes back to where it starts.
     */
    private fun playAnimation(entering: Boolean) {
        val overlay = _uiState.value.selectedOverlay ?: return
        if (entering) {
            val settledUs = OverlayMotion.settledAtUs(overlay)
            playRange(overlay.startUs, settledUs, thenUs = settledUs)
        } else {
            val (_, exitUs) = OverlayMotion.fittedLengths(overlay.motion, overlay.endUs - overlay.startUs)
            val leavingUs = overlay.endUs - exitUs
            val fromUs = (leavingUs - ANIMATION_LEAD_US).coerceAtLeast(overlay.startUs)
            playRange(fromUs, overlay.endUs - 1, thenUs = leavingUs.coerceAtLeast(overlay.startUs))
        }
    }

    /** Plays the selected overlay's repeating movement from the playhead until it has shown all it does, then goes back. */
    private fun playLoop() {
        val overlay = _uiState.value.selectedOverlay ?: return
        val shownUs = OverlayMotion.loopShownUs(overlay)
        if (shownUs == 0L) return
        val fromUs = _playheadUs.value.coerceIn(overlay.startUs, overlay.endUs - 1)
        playRange(fromUs, (fromUs + shownUs).coerceAtMost(overlay.endUs - 1), thenUs = fromUs)
    }

    /** Plays the selected overlay coming in, then its repeating movement, and goes back to where it's all there. */
    private fun playEntrance() {
        val overlay = _uiState.value.selectedOverlay ?: return
        val settledUs = OverlayMotion.settledAtUs(overlay)
        val shownUs = OverlayMotion.loopShownUs(overlay)
        if (settledUs == overlay.startUs && shownUs == 0L) return
        playRange(overlay.startUs, (settledUs + shownUs).coerceAtMost(overlay.endUs - 1), thenUs = settledUs)
    }

    /** Plays from [fromUs] to [untilUs], then pauses and puts the playhead at [thenUs]. */
    private fun playRange(fromUs: Long, untilUs: Long, thenUs: Long) {
        if (untilUs <= fromUs) {
            goTo(thenUs)
            return
        }
        goTo(fromUs)
        play()
        playUntilUs = untilUs
        returnToUs = thenUs
    }

    private fun goTo(timelineUs: Long) {
        finishContinuousEdit()
        if (preview.state.value.playWhenReady) pause()
        seekPlayhead(timelineUs)
    }

    private fun seekPlayhead(timelineUs: Long) {
        val clamped = timelineUs.coerceIn(0, _uiState.value.durationUs)
        _playheadUs.value = clamped
        preview.seekTo(clamped)
    }

    /**
     * Records that [player] won a point at the playhead, on the selected scoreboard. Playback goes on, so points can
     * be tapped in as the video plays.
     */
    fun scorePoint(player: Player, delta: Int = 1) {
        val board = _uiState.value.selectedOverlay as? ScoreboardOverlay ?: return
        edit { VideoEdits.addScoreEvent(it, board.id, _playheadUs.value, player, factory.id(), delta) }
    }

    /** Takes back the latest point counted at the playhead on the selected scoreboard. */
    fun undoPoint() {
        val board = _uiState.value.selectedOverlay as? ScoreboardOverlay ?: return
        val project = present ?: return
        val last = ScoreTimeline.lastEventAt(project, board.id, _playheadUs.value) ?: return
        edit { VideoEdits.removeScoreEvent(it, last.id) }
    }

    /** Sets the selected race clock so it reads [raceTimeUs] at the playhead. */
    fun setRaceClock(raceTimeUs: Long) {
        val clock = _uiState.value.selectedOverlay as? RaceClockOverlay ?: return
        val project = present ?: return
        val config = RaceClock.calibrateAt(project, clock.clock, _playheadUs.value, raceTimeUs.coerceAtLeast(0))
        if (config == null) {
            messages.trySend(EditorMessage.ClockNotPossible)
            return
        }
        updateOverlay(clock.copy(clock = config))
    }

    // ---- Watch activity -------------------------------------------------------------------------

    /** The Watch tool: the linked activity's panel, or the sheet to link one. */
    fun openActivity() {
        if (present?.activity != null) openPanel(EditorPanel.ACTIVITY) else openActivitySheet()
    }

    /** Opens the sheet to link an activity, or another one in place of the linked one. */
    fun openActivitySheet() {
        val project = present ?: return
        val picker = activityPicker ?: return
        finishContinuousEdit()
        pause()
        picker.open(ActivitySync.filmedSpans(project, project.activity))
    }

    /** Downloads [activity] from Garmin Connect and links it to the project. */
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
            openPanel(EditorPanel.ACTIVITY)
            messages.trySend(EditorMessage.ActivityLinked)
        }
    }

    /** Unlinks the activity, with the overlays that showed it. One undo step. */
    fun unlinkActivity() {
        if (edit { ActivityEdits.unlink(it) }) closePanel()
    }

    /** Adds stats that follow the activity as the video plays: the usual ones for its sport, for the whole video. */
    fun addLiveStats() {
        viewModelScope.launch {
            val units = statsUnits()
            val project = present ?: return@launch
            val link = project.activity ?: return@launch
            val track = _uiState.value.activityTrack
            val fields = if (track != null) {
                ActivityStats.defaultFields(link.sport, track)
            } else {
                SportDefaults.statFields(link.sport).map { it.copy(value = null) }
            }
            addOverlay(OverlayFactory.activityStats(factory.id(), project, units, fields))
        }
    }

    /** Adds the activity's route seen from above, or its elevation profile, with the athlete's place on it. */
    fun addRoute(style: RouteStyle) {
        val project = present ?: return
        if (project.activity == null) return
        addOverlay(OverlayFactory.route(factory.id(), project, style))
    }

    /** Lines the footage up so the watch's timer read [timerMs] at the playhead. One undo step. */
    fun syncActivityAt(timerMs: Long) {
        val project = present ?: return
        val link = project.activity ?: return
        val track = _uiState.value.activityTrack ?: return
        val moment = track.momentAtTimer(timerMs)
        if (moment == null) {
            messages.trySend(EditorMessage.ActivityTimeNotFound)
            return
        }
        val synced = ActivitySync.calibrateAt(project, link, _playheadUs.value, moment)
        if (synced == null) {
            messages.trySend(EditorMessage.ActivitySyncNotPossible)
            return
        }
        edit { ActivityEdits.update(it, synced) }
    }

    /** What the watch's timer read at the playhead, in milliseconds, or null when the footage there isn't in the activity. */
    fun activityTimerAtPlayhead(): Long? {
        val project = present ?: return null
        val link = project.activity ?: return null
        val track = _uiState.value.activityTrack ?: return null
        val moment = ActivitySync.momentAt(project, link, _playheadUs.value)?.takeIf(track::covers) ?: return null
        return track.timerSecondsAt(moment)?.let { (it * 1000).roundToLong() }
    }

    /** Moves all footage [deltaMs] later in the activity. One undo step per nudge. */
    fun nudgeActivity(deltaMs: Long) {
        val link = present?.activity ?: return
        edit { ActivityEdits.update(it, ActivitySync.shift(link, deltaMs)) }
    }

    /** Takes [offsetMs] as how far off the footage's clocks are, such as a suggested time zone. */
    fun setActivityOffset(offsetMs: Long) {
        val link = present?.activity ?: return
        edit { ActivityEdits.update(it, link.copy(offsetMs = offsetMs)) }
    }

    /** Lines footage up by its recording time alone again. */
    fun resetActivitySync() {
        val link = present?.activity ?: return
        edit { ActivityEdits.update(it, ActivitySync.reset(link)) }
    }

    /** Reads the linked activity's track when the activity changed, such as after an undo. */
    private fun refreshTrack() {
        val link = present?.activity
        if (link?.file == trackFile) return
        trackFile = link?.file
        trackJob?.cancel()
        val store = activities?.store
        if (link == null || store == null) {
            _uiState.update { it.copy(activityTrack = null, activityUnreadable = false) }
            return
        }
        _uiState.update { it.copy(activityTrack = null, activityUnreadable = false) }
        trackJob = viewModelScope.launch {
            val track = store.track(projectId, link)
            _uiState.update { it.copy(activityTrack = track, activityUnreadable = track == null) }
        }
    }

    // ---- Export ---------------------------------------------------------------------------------

    fun openExport() {
        val project = present ?: return
        finishContinuousEdit()
        pause()
        _exportState.update { it.copy(sheetOpen = true) }
        holdPreviewForExport()
        // Clips may have changed since the choices were worked out, adding or removing 4K footage.
        updateExportChoices(project)
    }

    /** Hides the sheet. A running export goes on; a result, once seen, is put away. */
    fun closeExport() {
        val status = _exportState.value.status
        if (status is ExportStatus.Done || status is ExportStatus.Failed) {
            followedRunId = null
            startFailure = null
        }
        _exportState.update { it.copy(sheetOpen = false) }
        publishExport()
    }

    /** Export settings belong to the project, but changing them isn't an edit: undo leaves them alone. */
    fun setExportSettings(settings: ExportSettings) {
        val current = history ?: return
        if (current.present.export == settings) return
        finishContinuousEdit()
        history = current.map { it.copy(export = settings) }
        publish()
        scheduleSave()
    }

    /** Saves the project and exports it in the background with its export settings. */
    fun startExport() {
        val project = present ?: return
        if (exportStarting || _exportState.value.status is ExportStatus.Running) return
        finishContinuousEdit()
        pause()
        if (_uiState.value.missingMedia.isNotEmpty()) {
            // The export would stop at the first missing file.
            startFailure = ExportFailure.MEDIA_MISSING
            publishExport()
            return
        }
        exportStarting = true
        startFailure = null
        publishExport()
        viewModelScope.launch {
            try {
                val choices = choicesFor(project)
                _exportState.update { it.copy(choices = choices) }
                setExportSettings(choices.coerce(present?.export ?: project.export))
                saveJob?.cancel()
                if (save()) {
                    followedRunId = exportQueue.start(projectId)
                } else {
                    startFailure = ExportFailure.STORAGE
                }
            } finally {
                exportStarting = false
                publishExport()
            }
        }
    }

    fun cancelExport() {
        exportQueue.cancel(projectId)
    }

    /** Before Android 10, saving to the gallery needs storage access, and the user said no. */
    fun onStoragePermissionDenied() {
        startFailure = ExportFailure.STORAGE_PERMISSION
        publishExport()
    }

    private fun updateExportChoices(project: VideoProject) {
        viewModelScope.launch {
            val choices = choicesFor(project)
            _exportState.update { it.copy(choices = choices) }
        }
    }

    private suspend fun choicesFor(project: VideoProject): ExportChoices = try {
        exportChoices(project)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // Then the choices every phone can do.
        Log.w(TAG, "Couldn't ask which video encoders this phone has", e)
        ExportChoices()
    }

    private fun publishExport() {
        val run = latestRun
        val status = when {
            exportStarting -> ExportStatus.Running()
            startFailure != null -> ExportStatus.Failed(startFailure ?: ExportFailure.UNKNOWN)
            run?.status is ExportStatus.Running -> run.status
            followedRunId == null -> ExportStatus.Idle
            // Started here, but the queue hasn't reported it yet.
            run?.id != followedRunId -> ExportStatus.Running()
            else -> run?.status ?: ExportStatus.Idle
        }
        _exportState.update { state ->
            // When an export followed here finishes, its result comes up, even if the sheet was hidden.
            val finished = state.status is ExportStatus.Running &&
                (status is ExportStatus.Done || status is ExportStatus.Failed)
            state.copy(status = status, sheetOpen = state.sheetOpen || finished)
        }
        holdPreviewForExport()
    }

    /**
     * While the sheet shows a running export, the preview frees its decoders: phones have only so many, and 4K
     * footage needs several. Hiding the sheet to keep editing brings the preview back.
     */
    private fun holdPreviewForExport() {
        val state = _exportState.value
        val hold = state.sheetOpen && state.status is ExportStatus.Running
        if (hold == previewOnHold) return
        previewOnHold = hold
        if (hold) {
            reloadJob?.cancel()
            preview.stop()
        } else {
            showPresent()
        }
    }

    // ---- Undo and redo --------------------------------------------------------------------------

    fun undo() {
        if (_uiState.value.recording != null) return
        finishContinuousEdit()
        val current = history ?: return
        if (!current.canUndo) return
        history = current.undo()
        onProjectChanged(Reload.SOON)
    }

    fun redo() {
        if (_uiState.value.recording != null) return
        finishContinuousEdit()
        val current = history ?: return
        if (!current.canRedo) return
        history = current.redo()
        onProjectChanged(Reload.SOON)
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
            messages.trySend(EditorMessage.SaveFailed)
            false
        }
    }

    override fun onCleared() {
        // A recording still going when the editor closes can't be added any more.
        recordingJob?.cancel()
        val voice = activeVoice
        activeVoice = null
        if (voice != null && recorder != null) {
            saveScope.launch {
                recorder.stop()
                voice.file.delete()
            }
        }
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
        preview.release()
    }

    // ---- Internals ------------------------------------------------------------------------------

    private enum class Reload { SOON, NOW, LATER }

    /** Applies a one-step edit. False when it changed nothing. */
    private fun edit(change: (VideoProject) -> VideoProject): Boolean {
        finishContinuousEdit()
        val current = history ?: return false
        val updated = change(current.present)
        if (updated == current.present) return false
        history = current.push(updated)
        onProjectChanged(Reload.SOON)
        return true
    }

    /**
     * Applies one step of a continuous edit. The whole gesture becomes a single undo step on top of the history as
     * it was when the gesture began; the preview reloads when it ends.
     */
    private fun editContinuously(change: (VideoProject) -> VideoProject) {
        val current = history ?: return
        val base = continuousBase ?: current.also {
            continuousBase = it
            continuousBasePlayheadUs = _playheadUs.value
        }
        val updated = change(current.present)
        if (updated == current.present) return
        history = base.push(updated)
        onProjectChanged(Reload.LATER)
    }

    /** Ends the continuous edit in progress, if any, and shows its result. */
    fun finishContinuousEdit() {
        if (continuousBase == null) return
        continuousBase = null
        onProjectChanged(Reload.NOW)
    }

    private fun onProjectChanged(reload: Reload) {
        publish()
        _playheadUs.update { it.coerceIn(0, _uiState.value.durationUs) }
        scheduleSave()
        checkNewMedia()
        // New looks show at once, even mid-gesture, and changes the preview doesn't show need nothing more.
        if (!previewOnHold && present?.let { preview.update(it, missingIn(it)) } == true) {
            reloadJob?.cancel()
            return
        }
        when (reload) {
            Reload.SOON -> scheduleReload(RELOAD_DELAY_MS)
            Reload.NOW -> scheduleReload(0)
            // Mid-gesture: wait for the finger to lift rather than reloading the player on every move.
            Reload.LATER -> reloadJob?.cancel()
        }
    }

    private fun publish() {
        val current = history ?: return
        _uiState.update { state ->
            val project = current.present
            val selected = state.selectedClipId?.takeIf { id -> project.clips.any { it.id == id } }
            val selectedOverlay = state.selectedOverlayId?.takeIf { id -> project.overlays.any { it.id == id } }
            val selectedVoice = state.selectedVoiceId?.takeIf { id -> project.voiceOvers.any { it.id == id } }
            state.copy(
                loading = false,
                missing = false,
                project = project,
                selectedClipId = selected,
                selectedOverlayId = selectedOverlay,
                selectedVoiceId = selectedVoice,
                panel = state.panel?.takeIf { panel ->
                    (!panel.forClip || selected != null) &&
                        (panel != EditorPanel.MUSIC || project.music != null) &&
                        (panel != EditorPanel.ACTIVITY || project.activity != null) &&
                        // The transition panel's clip may have moved to the end, where there's no cut after it.
                        (panel != EditorPanel.TRANSITION || project.clips.lastOrNull()?.id != selected)
                },
                // Mid-gesture the history is provisional: undo waits until the gesture ends.
                canUndo = current.canUndo && continuousBase == null,
                canRedo = current.canRedo && continuousBase == null,
                missingMedia = missingIn(project),
            )
        }
        refreshTrack()
    }

    /** The files [project] plays that can't be read. */
    private fun missingIn(project: VideoProject): Set<String> =
        if (unreadable.isEmpty()) emptySet() else MissingMedia.uris(project).filterTo(mutableSetOf()) { it in unreadable }

    /** Checks the files of the present project that haven't been checked yet, such as ones undo brought back. */
    private fun checkNewMedia() {
        val unchecked = present?.let(MissingMedia::uris)?.minus(checkedMedia).orEmpty()
        if (unchecked.isNotEmpty()) viewModelScope.launch { refreshMissing(unchecked) }
    }

    /**
     * Checks whether [uris] can be read. When that changes what's missing, the editor shows it and, if [reload],
     * the preview plays stand-ins for what's missing now. Files newly missing get a message.
     */
    private suspend fun refreshMissing(uris: Set<String>, reload: Boolean = true) {
        if (uris.isEmpty()) return
        val gone = uris.filterTo(mutableSetOf()) { !canRead(it) }
        checkedMedia += uris
        val updated = unreadable - uris + gone
        if (updated == unreadable) return
        val missingBefore = _uiState.value.missingMedia
        unreadable = updated
        if (history == null) return
        publish()
        val missingNow = _uiState.value.missingMedia
        if ((missingNow - missingBefore).isNotEmpty()) messages.trySend(EditorMessage.MediaMissing(missingNow.size))
        if (reload) scheduleReload(0)
    }

    private fun scheduleReload(delayMs: Long) {
        reloadJob?.cancel()
        reloadJob = viewModelScope.launch {
            if (delayMs > 0) delay(delayMs)
            showPresent()
        }
    }

    /** Reloads now if a reload is waiting, so playback starts with the latest edit. */
    private fun flushReload() {
        if (reloadJob?.isActive == true) {
            reloadJob?.cancel()
            showPresent()
        }
    }

    private fun showPresent() {
        if (previewOnHold) return
        present?.let { preview.show(it, _playheadUs.value, missingIn(it)) }
    }

    /** Puts the playhead at the start of a clip, for example one just added. */
    private fun moveTo(clipId: String) {
        val start = present?.let { TimelineMath.clipStartUs(it.clips, clipId) } ?: return
        _playheadUs.value = start
    }

    private fun VideoProject.clip(id: String): Clip? = clips.firstOrNull { it.id == id }

    /** A voice-over the microphone is recording into [file], from [startUs] on the timeline. */
    private class ActiveVoice(val id: String, val file: File, val startUs: Long)

    companion object {
        private const val TAG = "VideoEditorViewModel"

        /** Folder inside the project's folder for freeze-frame stills. */
        const val FRAMES_DIR: String = "frames"

        /** Folder inside the project's folder for voice-over recordings. */
        const val VOICE_DIR: String = "voice"

        private const val VOICE_EXTENSION = "m4a"

        /** How long the video may take to start playing before a recording gives up. */
        const val RECORD_START_TIMEOUT_MS: Long = 5_000L

        /** Wait after the last change before saving. */
        const val SAVE_DELAY_MS: Long = 800L

        /** Wait after the last change before reloading the preview, so quick edits cost one reload. */
        const val RELOAD_DELAY_MS: Long = 250L

        private const val PROBE_PARALLELISM = 3

        /** A playhead this close to the end counts as at the end. */
        private const val END_TOLERANCE_US = 50_000L

        /** How much plays before and after a transition when it's shown after a change. */
        const val TRANSITION_LEAD_US: Long = 700_000L

        /** How much plays before an animation out when it's shown after a change. */
        const val ANIMATION_LEAD_US: Long = 500_000L
    }
}
