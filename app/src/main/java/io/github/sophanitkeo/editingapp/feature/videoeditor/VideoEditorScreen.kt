package io.github.sophanitkeo.editingapp.feature.videoeditor

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import io.github.sophanitkeo.editingapp.LocalAppContainer
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.ClipProperty
import io.github.sophanitkeo.editingapp.core.model.Framing
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.sports.DurationFormat
import io.github.sophanitkeo.editingapp.core.timeline.ClipKeyEdits
import io.github.sophanitkeo.editingapp.core.timeline.TimelineMath
import io.github.sophanitkeo.editingapp.export.ExportStatus
import io.github.sophanitkeo.editingapp.export.MediaIntents
import io.github.sophanitkeo.editingapp.export.SavedVideo
import io.github.sophanitkeo.editingapp.export.VIDEO_MIME_TYPE
import io.github.sophanitkeo.editingapp.feature.activity.ActivityPanelActions
import io.github.sophanitkeo.editingapp.feature.activity.ActivitySheetHost
import io.github.sophanitkeo.editingapp.feature.activity.ActivityTimerDialog
import io.github.sophanitkeo.editingapp.feature.activity.VideoActivityPanel
import io.github.sophanitkeo.editingapp.feature.music.SongChooserActions
import io.github.sophanitkeo.editingapp.feature.music.SongChooserContent
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.OverlayContext
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.OverlayLayer
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.rememberLayerLifts
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.rememberTypingWords
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.selectOrType
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.OverlayPanel
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.MotionActions
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.OverlayPanelActions
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.OverlayPlacer
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.StickerSheetContent
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.TextInputDialog
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.CanvasPanel
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.CanvasPanelActions
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.LookPanel
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.LookPanelActions
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.LookThumbnail
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.MusicPanel
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.MusicPanelActions
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.TransitionPanel
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.TransitionPanelActions
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.VoicePanel
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.VoicePanelActions
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.VoiceRecordPanel
import io.github.sophanitkeo.editingapp.feature.videoeditor.timeline.MusicLaneActions
import io.github.sophanitkeo.editingapp.feature.videoeditor.timeline.OverlayBarActions
import io.github.sophanitkeo.editingapp.feature.videoeditor.timeline.Timeline
import io.github.sophanitkeo.editingapp.feature.videoeditor.timeline.VoiceLaneActions
import io.github.sophanitkeo.editingapp.feature.videoeditor.timeline.rememberEqual
import io.github.sophanitkeo.editingapp.feature.videoeditor.timeline.rememberMusicBar
import io.github.sophanitkeo.editingapp.feature.videoeditor.timeline.rememberOverlayBars
import io.github.sophanitkeo.editingapp.feature.videoeditor.timeline.rememberVoiceBars
import io.github.sophanitkeo.editingapp.media.FrameGrabber
import io.github.sophanitkeo.editingapp.media.PlayerPreview
import io.github.sophanitkeo.editingapp.media.PlayerSongPreview
import io.github.sophanitkeo.editingapp.media.PreviewProblem
import io.github.sophanitkeo.editingapp.media.PreviewState
import io.github.sophanitkeo.editingapp.media.audio.MicRecorder
import io.github.sophanitkeo.editingapp.render.OverlayRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

private const val MAX_ADDED_ITEMS = 50

/** What the song picker offers. */
private const val AUDIO_TYPES = "audio/*"

/** How often the microphone's level is read while recording. */
private const val LEVEL_POLL_MS = 70L

/** How much of a peak the level meter keeps from one reading to the next. */
private const val LEVEL_FALL = 0.6f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoEditorScreen(projectId: String, onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val viewModel: VideoEditorViewModel = viewModel {
        val appContext = context.applicationContext
        val grabber = FrameGrabber(appContext)
        val placer = OverlayPlacer(container.overlayRenderer())
        VideoEditorViewModel(
            projectId = projectId,
            projects = container.projectRepository,
            preview = PlayerPreview(appContext),
            factory = container.projectFactory,
            probe = container.mediaProbe::probe,
            keepAccess = { container.mediaAccess.keep(it) },
            grabFrame = { uri, sourceUs, target -> grabber.grab(uri, sourceUs, target) },
            saveScope = container.appScope,
            exportQueue = container.exportQueue,
            exportChoices = container.videoEncoders::choicesFor,
            // A route is measured as the linked activity's draws it, when its track has been read.
            placeNew = { project, overlay ->
                placer.place(project, overlay, container.activityStore.cachedTrack(projectId, project.activity))
            },
            statsUnits = { container.settingsRepository.settings.first().units },
            probeAudio = container.mediaProbe::probeAudio,
            canRead = { uri -> withContext(Dispatchers.IO) { container.mediaAccess.canRead(uri.toUri()) } },
            activities = container.activityServices,
            recorder = MicRecorder(appContext),
        )
    }
    val overlayRenderer = remember(container) { container.overlayRenderer() }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val exportState by viewModel.exportState.collectAsStateWithLifecycle()
    val previewState by viewModel.previewState.collectAsStateWithLifecycle()
    val player by viewModel.player.collectAsStateWithLifecycle()
    val playhead = viewModel.playheadUs.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    var addingText by rememberSaveable { mutableStateOf(false) }
    var pickingSticker by rememberSaveable { mutableStateOf(false) }
    // What the watch's timer read at the playhead, while it's being typed in; null when the dialog is closed.
    var settingTimer by rememberSaveable { mutableStateOf<Long?>(null) }
    var timerKnown by rememberSaveable { mutableStateOf(false) }
    val settings by container.settingsRepository.settings.collectAsStateWithLifecycle(null)
    val units = settings?.units ?: UnitSystem.METRIC

    val pickMedia = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(MAX_ADDED_ITEMS),
    ) { uris -> viewModel.addMedia(uris) }
    val pickLayer = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let(viewModel::addLayer)
    }
    // Songs of the user's own come from the system's file picker, which needs no permission and lets the app keep
    // access.
    val pickMusic = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::addMusic)
    }
    // The songs that come with the app play on their own while someone chooses, with the video paused.
    val songPreview = remember { PlayerSongPreview(context.applicationContext) }
    DisposableEffect(songPreview) { onDispose { songPreview.release() } }
    val playingSong by songPreview.playing.collectAsStateWithLifecycle()
    var choosingSong by rememberSaveable { mutableStateOf(false) }
    val chooseSong = {
        viewModel.pause()
        choosingSong = true
    }
    val closeSongs = {
        songPreview.stop()
        choosingSong = false
    }
    // The clip whose file is being picked again, kept while the picker is open.
    var relinking by rememberSaveable { mutableStateOf<String?>(null) }
    val pickRelinked = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val clipId = relinking
        relinking = null
        if (uri != null && clipId != null) viewModel.relink(clipId, uri)
    }
    val relink = { clip: Clip ->
        relinking = clip.id
        val kind = if (clip.isImage) ActivityResultContracts.PickVisualMedia.ImageOnly else ActivityResultContracts.PickVisualMedia.VideoOnly
        pickRelinked.launch(PickVisualMediaRequest(kind))
    }

    // Notifications show the export's progress and result. Asked once per visit; exports work without them.
    var askedForNotifications by rememberSaveable { mutableStateOf(false) }
    val askForNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        viewModel.startExport()
    }
    val askForStorage = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.startExport() else viewModel.onStoragePermissionDenied()
    }
    val startExport = {
        when {
            // Before Android 10, saving to the gallery needs storage access.
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && !context.has(Manifest.permission.WRITE_EXTERNAL_STORAGE) ->
                askForStorage.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !askedForNotifications &&
                !context.has(Manifest.permission.POST_NOTIFICATIONS) -> {
                askedForNotifications = true
                askForNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            else -> viewModel.startExport()
        }
    }
    // The microphone is asked for when a voice-over is first recorded.
    val askForMicrophone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.startVoiceOver() else viewModel.microphoneDenied()
    }
    val recordVoice = {
        if (context.has(Manifest.permission.RECORD_AUDIO)) {
            viewModel.startVoiceOver()
        } else {
            askForMicrophone.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    // How loud the microphone is, read many times a second while recording. Peaks fall back slowly, as on a meter.
    var voiceLevel by remember { mutableFloatStateOf(0f) }
    val listening = state.recording?.startUs != null
    LaunchedEffect(listening) {
        voiceLevel = 0f
        while (listening) {
            voiceLevel = maxOf(viewModel.voiceLevel(), voiceLevel * LEVEL_FALL)
            delay(LEVEL_POLL_MS)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.messageFlow.collect { message ->
            val text = when (message) {
                EditorMessage.SplitNotPossible -> resources.getString(R.string.message_split_not_possible)
                EditorMessage.ReplayNotPossible -> resources.getString(R.string.message_replay_not_possible)
                EditorMessage.FreezeNotPossible -> resources.getString(R.string.message_freeze_not_possible)
                EditorMessage.FreezeFailed -> resources.getString(R.string.message_freeze_failed)
                EditorMessage.AddFailed -> resources.getString(R.string.home_import_failed)
                is EditorMessage.AddSkipped ->
                    resources.getQuantityString(R.plurals.home_import_skipped, message.count, message.count)
                EditorMessage.SaveFailed -> resources.getString(R.string.message_save_failed)
                EditorMessage.ClockNotPossible -> resources.getString(R.string.message_clock_not_possible)
                EditorMessage.LookAppliedToAll -> resources.getString(R.string.message_look_applied_all)
                EditorMessage.TransitionAppliedToAll -> resources.getString(R.string.message_transition_applied_all)
                EditorMessage.TransitionsRemoved -> resources.getString(R.string.message_transitions_removed)
                EditorMessage.MusicFailed -> resources.getString(R.string.message_music_failed)
                is EditorMessage.MediaMissing ->
                    resources.getQuantityString(R.plurals.message_media_missing, message.count, message.count)
                EditorMessage.RelinkFailed -> resources.getString(R.string.message_relink_failed)
                EditorMessage.ActivityLinked -> resources.getString(R.string.message_activity_linked)
                EditorMessage.ActivityTimeNotFound -> resources.getString(R.string.message_activity_time_not_found)
                EditorMessage.ActivitySyncNotPossible -> resources.getString(R.string.message_activity_sync_not_possible)
                EditorMessage.RecordFailed -> resources.getString(R.string.message_record_failed)
                EditorMessage.MicrophoneDenied -> resources.getString(R.string.message_microphone_denied)
                EditorMessage.VoiceTooShort -> resources.getString(R.string.message_voice_too_short)
            }
            snackbarHostState.showSnackbar(text)
        }
    }
    // The playhead follows playback frame by frame.
    LaunchedEffect(previewState.isPlaying) {
        while (previewState.isPlaying) {
            withFrameNanos { }
            viewModel.onPlaybackFrame()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        viewModel.pause()
        songPreview.stop()
        viewModel.saveNow()
    }
    // Files can be deleted, or come back, while the app is away.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.checkMedia() }
    BackHandler(
        enabled = state.panel != null || state.selectedClipId != null || state.selectedOverlayId != null ||
            state.selectedVoiceId != null,
    ) {
        when {
            // Back while recording stops it, as the Stop button does.
            state.recording != null -> viewModel.stopVoiceOver()
            state.panel != null -> viewModel.closePanel()
            state.selectedOverlayId != null -> viewModel.selectOverlay(null)
            state.selectedVoiceId != null -> viewModel.selectVoice(null)
            else -> viewModel.selectClip(null)
        }
    }

    val project = state.project
    if (exportState.sheetOpen && project != null) {
        ModalBottomSheet(
            onDismissRequest = viewModel::closeExport,
            // Opens all the way: the sheet is short, and half of it would hide the Export button.
            sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
        ) {
            ExportSheetContent(
                project = project,
                state = exportState,
                actions = ExportActions(
                    onSettingsChange = viewModel::setExportSettings,
                    onExport = startExport,
                    onCancel = viewModel::cancelExport,
                    onShare = { video -> context.share(video) },
                    onOpen = { video -> context.open(video) },
                    onClose = viewModel::closeExport,
                ),
            )
        }
    }

    if (addingText) {
        TextInputDialog(
            title = R.string.dialog_add_text,
            initial = "",
            confirm = R.string.action_add,
            onConfirm = {
                viewModel.addText(it)
                addingText = false
            },
            onDismiss = { addingText = false },
            hint = R.string.dialog_text_hint,
            singleLine = false,
        )
    }
    if (choosingSong) {
        ModalBottomSheet(onDismissRequest = closeSongs) {
            SongChooserContent(
                chosenUri = project?.music?.uri,
                playingUri = playingSong,
                actions = SongChooserActions(
                    onPlay = { songPreview.play(it.uri, it.previewStartUs) },
                    onStop = songPreview::stop,
                    onChoose = {
                        closeSongs()
                        viewModel.chooseSong(it)
                    },
                    onFromPhone = {
                        closeSongs()
                        pickMusic.launch(arrayOf(AUDIO_TYPES))
                    },
                ),
            )
        }
    }
    ActivitySheetHost(
        picker = viewModel.activityPicker,
        units = units,
        onPickGarmin = viewModel::pickGarminActivity,
        onPickFile = viewModel::pickActivityFile,
    )
    settingTimer?.let { initial ->
        ActivityTimerDialog(
            title = R.string.activity_timer_title,
            initialMs = initial.takeIf { timerKnown },
            onConfirm = {
                viewModel.syncActivityAt(it)
                settingTimer = null
            },
            onDismiss = { settingTimer = null },
        )
    }
    if (pickingSticker) {
        ModalBottomSheet(onDismissRequest = { pickingSticker = false }) {
            StickerSheetContent(
                onBadge = {
                    viewModel.addBadge(it)
                    pickingSticker = false
                },
                onSticker = {
                    viewModel.addSticker(it)
                    pickingSticker = false
                },
            )
        }
    }

    val goBack by rememberUpdatedState(onBack)
    // Made once: with new actions at every change of the project, each step of a drag would compose the whole editor
    // again. So what they need of the state, they read when they're called.
    val actions = remember(viewModel) {
        VideoEditorActions(
            onBack = { goBack() },
            onExport = viewModel::openExport,
            onUndo = viewModel::undo,
            onRedo = viewModel::redo,
            onTogglePlayback = viewModel::togglePlayback,
            onScrubStart = viewModel::startScrubbing,
            onScrub = viewModel::scrubTo,
            onScrubEnd = viewModel::finishScrubbing,
            onSelectClip = viewModel::selectClip,
            onTrim = viewModel::trimClip,
            onTrimEnd = viewModel::finishContinuousEdit,
            onMoveClip = viewModel::moveClip,
            tools = EditorTools(
                onAdd = {
                    pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                },
                onLayer = {
                    pickLayer.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                },
                onSplit = viewModel::split,
                onReplay = viewModel::insertReplay,
                onFreeze = viewModel::insertFreezeFrame,
                onSpeed = { viewModel.openPanel(EditorPanel.SPEED) },
                onFraming = { viewModel.openPanel(EditorPanel.FRAMING) },
                onVolume = { viewModel.openPanel(EditorPanel.VOLUME) },
                onDuplicate = viewModel::duplicateSelected,
                onDelete = viewModel::deleteSelected,
                onRelink = { viewModel.uiState.value.selectedClip?.let(relink) },
                onDeselect = { viewModel.selectClip(null) },
                onText = { addingText = true },
                onScore = viewModel::addScoreboard,
                onStats = viewModel::addStats,
                onWatch = viewModel::openActivity,
                onClock = viewModel::addRaceClock,
                onStickers = { pickingSticker = true },
                onMusic = {
                    if (viewModel.uiState.value.project?.music == null) chooseSong() else viewModel.openPanel(EditorPanel.MUSIC)
                },
                onVoice = { viewModel.openPanel(EditorPanel.VOICE) },
                onLook = { viewModel.openPanel(EditorPanel.LOOK) },
                onCanvas = { viewModel.openPanel(EditorPanel.CANVAS) },
                onTransition = { viewModel.openPanel(EditorPanel.TRANSITION) },
            ),
            onCut = viewModel::openTransition,
            speedPanel = SpeedPanelActions(
                onSpeed = { viewModel.setSpeed(it) },
                onSpeedFinished = viewModel::finishContinuousEdit,
                onPreset = { viewModel.setSpeed(it, final = true) },
                onRamp = viewModel::applySpeedRamp,
                onReset = viewModel::resetSpeed,
                onDone = viewModel::closePanel,
            ),
            onVolumeChange = { viewModel.setVolume(it) },
            onToggleMute = viewModel::toggleMute,
            onFrame = viewModel::frameClip,
            framingPanel = FramingPanelActions(
                onZoom = viewModel::setZoom,
                onZoomFinished = viewModel::finishContinuousEdit,
                onPreset = viewModel::applyFramingPreset,
                onReset = viewModel::resetFraming,
                onDone = viewModel::closePanel,
            ),
            onContinuousChangeFinished = viewModel::finishContinuousEdit,
            onClosePanel = viewModel::closePanel,
            onSelectOverlay = { viewModel.selectOverlay(it) },
            onTransformOverlay = viewModel::transformOverlay,
            onTransformOverlayEnd = viewModel::finishContinuousEdit,
            onLiftLayer = viewModel::liftLayer,
            onDropLayer = viewModel::dropLayer,
            overlayBars = OverlayBarActions(
                onSelect = { viewModel.selectOverlay(it) },
                onGrab = { viewModel.selectOverlay(it, showAtPlayhead = false) },
                onTiming = viewModel::setOverlayTiming,
                onTimingEnd = viewModel::finishContinuousEdit,
            ),
            overlayPanel = OverlayPanelActions(
                onUpdate = viewModel::updateOverlay,
                onChange = viewModel::changeOverlay,
                onChangeFinished = viewModel::finishContinuousEdit,
                onDelete = viewModel::deleteSelectedOverlay,
                onDuplicate = viewModel::duplicateSelectedOverlay,
                onPickTextStyle = viewModel::pickTextStyle,
                onDone = { viewModel.selectOverlay(null) },
                onScorePoint = { viewModel.scorePoint(it) },
                onUndoPoint = viewModel::undoPoint,
                onSetClock = viewModel::setRaceClock,
                motion = MotionActions(
                    onPickAnimation = viewModel::pickAnimation,
                    onAnimationLength = viewModel::changeAnimationLength,
                    onAnimationLengthFinished = viewModel::finishAnimationLength,
                    onPickLoop = viewModel::pickLoop,
                    onLoopSpeed = viewModel::changeLoopSpeed,
                    onLoopSpeedFinished = viewModel::finishLoopSpeed,
                    onOpacity = viewModel::setOverlayOpacity,
                    onOpacityFinished = viewModel::finishContinuousEdit,
                ),
            ),
            keyframes = KeyframeActions(
                onAdd = viewModel::addKeyframe,
                onRemove = viewModel::removeKeyframe,
                onClear = viewModel::clearKeyframes,
                onEasing = viewModel::setKeyframeEasing,
                onPrevious = viewModel::previousKeyframe,
                onNext = viewModel::nextKeyframe,
            ),
            lookPanel = LookPanelActions(
                onChange = viewModel::changeLook,
                onChangeFinished = viewModel::finishContinuousEdit,
                onPick = viewModel::pickLook,
                onApplyToAll = viewModel::applyLookToAll,
                onDone = viewModel::closePanel,
            ),
            canvasPanel = CanvasPanelActions(onCanvas = viewModel::setCanvas, onDone = viewModel::closePanel),
            transitionPanel = TransitionPanelActions(
                onPick = viewModel::pickTransition,
                onLength = viewModel::changeTransitionLength,
                onLengthFinished = viewModel::finishTransitionLength,
                onApplyToAll = viewModel::applyTransitionToAll,
                onDone = viewModel::closePanel,
            ),
            musicPanel = MusicPanelActions(
                onChange = viewModel::changeMusic,
                onChangeFinished = viewModel::finishContinuousEdit,
                onPick = viewModel::pickMusic,
                onVideoVolume = viewModel::setVideoVolume,
                onReplace = chooseSong,
                onRemove = viewModel::removeMusic,
                onDone = viewModel::closePanel,
            ),
            musicLane = MusicLaneActions(onOpen = { viewModel.openPanel(EditorPanel.MUSIC) }, onAdd = chooseSong),
            voicePanel = VoicePanelActions(
                onRecord = recordVoice,
                onStop = viewModel::stopVoiceOver,
                onDuck = viewModel::setDuckMusic,
                onVolume = viewModel::setVoiceVolume,
                onVolumeFinished = viewModel::finishContinuousEdit,
                onDelete = viewModel::deleteSelectedVoice,
                onDone = {
                    if (viewModel.uiState.value.panel == EditorPanel.VOICE) viewModel.closePanel() else viewModel.selectVoice(null)
                },
            ),
            voiceLane = VoiceLaneActions(
                onSelect = viewModel::selectVoice,
                onGrab = viewModel::selectVoice,
                onMove = viewModel::moveVoice,
                onMoveEnd = viewModel::finishContinuousEdit,
            ),
            onRelink = relink,
            onRetryPreview = viewModel::retryPreview,
            activityPanel = ActivityPanelActions(
                onAddLiveStats = viewModel::addLiveStats,
                onAddRoute = viewModel::addRoute,
                onSetTimer = {
                    viewModel.pause()
                    val reading = viewModel.activityTimerAtPlayhead()
                    timerKnown = reading != null
                    settingTimer = reading ?: 0L
                },
                onNudge = viewModel::nudgeActivity,
                onApplyOffset = viewModel::setActivityOffset,
                onResetSync = viewModel::resetActivitySync,
                onChange = viewModel::openActivitySheet,
                onRemove = viewModel::unlinkActivity,
                onDone = viewModel::closePanel,
            ),
        )
    }
    VideoEditorContent(
        state = state,
        previewState = previewState,
        playheadUs = { playhead.value },
        snackbarHostState = snackbarHostState,
        exportStatus = exportState.status,
        actions = actions,
        preview = { modifier -> PlayerView(player, modifier) },
        overlayRenderer = overlayRenderer,
        units = units,
        voiceLevel = { voiceLevel },
    )
}

private fun Context.has(permission: String): Boolean =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

private fun Context.share(video: SavedVideo) {
    val uri = video.uri?.toUri() ?: return
    startActivity(MediaIntents.share(uri, VIDEO_MIME_TYPE, getString(R.string.action_share)))
}

private fun Context.open(video: SavedVideo) {
    val uri = video.uri?.toUri() ?: return
    try {
        startActivity(MediaIntents.view(uri, VIDEO_MIME_TYPE))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(this, R.string.export_open_failed, Toast.LENGTH_SHORT).show()
    }
}

/** The live preview: Media3's surface, keeping the last frame while a new version of the project loads. */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun PlayerView(player: Player?, modifier: Modifier) {
    Box(modifier.background(Color.Black)) {
        ContentFrame(player = player, modifier = Modifier.fillMaxSize(), keepContentOnReset = true)
    }
}

/** Everything the editor screen can ask for. Defaults do nothing, for previews and tests. */
class VideoEditorActions(
    val onBack: () -> Unit = {},
    val onExport: () -> Unit = {},
    val onUndo: () -> Unit = {},
    val onRedo: () -> Unit = {},
    val onTogglePlayback: () -> Unit = {},
    val onScrubStart: () -> Unit = {},
    val onScrub: (Long) -> Unit = {},
    val onScrubEnd: () -> Unit = {},
    val onSelectClip: (String?) -> Unit = {},
    val onTrim: (clipId: String, edge: TrimEdge, startUs: Long, endUs: Long) -> Unit = { _, _, _, _ -> },
    val onTrimEnd: () -> Unit = {},
    val onMoveClip: (fromIndex: Int, toIndex: Int) -> Unit = { _, _ -> },
    val tools: EditorTools = EditorTools(),
    /** A tap on the button of the cut after a clip, on the timeline. */
    val onCut: (clipId: String) -> Unit = {},
    val speedPanel: SpeedPanelActions = SpeedPanelActions(),
    val onVolumeChange: (Float) -> Unit = {},
    val onToggleMute: () -> Unit = {},
    /** Fingers moving the selected clip's picture on the preview, while the zoom panel is open. Continuous. */
    val onFrame: (FramingGesture) -> Unit = {},
    val framingPanel: FramingPanelActions = FramingPanelActions(),
    val onContinuousChangeFinished: () -> Unit = {},
    val onClosePanel: () -> Unit = {},
    /** A tap on an overlay in the preview, or on nothing (null). */
    val onSelectOverlay: (String?) -> Unit = {},
    /** An overlay dragged, pinched or turned on the preview. Continuous, until [onTransformOverlayEnd]. */
    val onTransformOverlay: (overlayId: String, transform: Transform) -> Unit = { _, _ -> },
    val onTransformOverlayEnd: () -> Unit = {},
    /**
     * A video or photo layer the editor draws itself for now, as fingers move it over the paused preview: the preview
     * leaves it out of its frames until [onDropLayer].
     */
    val onLiftLayer: (layerId: String) -> Unit = {},
    /** A lifted layer put back into the preview's frames: gives the version of the frame that shows it there. */
    val onDropLayer: (layerId: String) -> Long = { 0L },
    val overlayBars: OverlayBarActions = OverlayBarActions(),
    val overlayPanel: OverlayPanelActions = OverlayPanelActions(),
    /**
     * The keyframe buttons beside the play button: the selected overlay's, or those of what the open panel sets about
     * the selected clip.
     */
    val keyframes: KeyframeActions = KeyframeActions(),
    val lookPanel: LookPanelActions = LookPanelActions(),
    val canvasPanel: CanvasPanelActions = CanvasPanelActions(),
    val transitionPanel: TransitionPanelActions = TransitionPanelActions(),
    val musicPanel: MusicPanelActions = MusicPanelActions(),
    val musicLane: MusicLaneActions = MusicLaneActions(),
    /** The panel that records voice-overs, and the one for a voice-over selected on the timeline. */
    val voicePanel: VoicePanelActions = VoicePanelActions(),
    val voiceLane: VoiceLaneActions = VoiceLaneActions(),
    /** Picks the file again for a clip whose file is missing. */
    val onRelink: (Clip) -> Unit = {},
    /** Loads the preview again after it stopped on an error. */
    val onRetryPreview: () -> Unit = {},
    val activityPanel: ActivityPanelActions = ActivityPanelActions(),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoEditorContent(
    state: VideoEditorUiState,
    previewState: PreviewState,
    playheadUs: () -> Long,
    snackbarHostState: SnackbarHostState,
    actions: VideoEditorActions,
    preview: @Composable (Modifier) -> Unit,
    exportStatus: ExportStatus = ExportStatus.Idle,
    /** Draws the overlays over the preview. Without one, the preview shows the video alone. */
    overlayRenderer: OverlayRenderer? = null,
    /** The units the watch activity's details are shown in. */
    units: UnitSystem = UnitSystem.METRIC,
    /** How loud the microphone is while recording a voice-over, 0..1 of full scale. */
    voiceLevel: () -> Float = { 0f },
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(state.project?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    IconButton(onClick = actions.onUndo, enabled = state.canUndo && state.recording == null) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.action_undo))
                    }
                    IconButton(onClick = actions.onRedo, enabled = state.canRedo && state.recording == null) {
                        Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = stringResource(R.string.action_redo))
                    }
                    if (state.project != null) {
                        Box(Modifier.padding(start = 4.dp, end = 12.dp)) {
                            ExportButton(exportStatus, onClick = actions.onExport, enabled = !state.busy)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) { padding ->
        val project = state.project
        when {
            state.missing -> MissingProject(actions.onBack, Modifier.padding(padding))
            project == null -> Box(
                Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator() }
            else -> Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                // While the zoom panel is open, fingers on the preview frame the selected clip, not the overlays.
                val framing = state.panel == EditorPanel.FRAMING && state.selectedClipId != null
                val lifts = rememberLayerLifts(previewState, actions.onLiftLayer, actions.onDropLayer)
                val typingWords = rememberTypingWords(state.selectedOverlayId)
                val playing = rememberUpdatedState(previewState.isPlaying)
                PreviewArea(
                    aspect = project.canvas.aspect.value,
                    previewState = previewState,
                    missingClip = rememberMissingClipAt(project, state.missingMedia, playheadUs),
                    onRelink = actions.onRelink,
                    onRetry = actions.onRetryPreview,
                    enabled = !state.busy,
                    work = state.work,
                    preview = preview,
                    overlays = if (overlayRenderer == null && !framing) {
                        null
                    } else {
                        { modifier ->
                            Box(modifier) {
                                if (overlayRenderer != null) {
                                    OverlayLayer(
                                        project = project,
                                        playheadUs = playheadUs,
                                        selectedOverlayId = state.selectedOverlayId,
                                        renderer = overlayRenderer,
                                        enabled = !state.busy && !framing,
                                        onSelect = selectOrType(state.selectedOverlay, typingWords, actions.onSelectOverlay),
                                        onTransform = actions.onTransformOverlay,
                                        onTransformEnd = actions.onTransformOverlayEnd,
                                        modifier = Modifier.fillMaxSize(),
                                        track = state.activityTrack,
                                        lifts = lifts,
                                    )
                                }
                                if (framing) {
                                    FramingLayer(
                                        enabled = !state.busy,
                                        onFrame = actions.onFrame,
                                        onFrameEnd = actions.onContinuousChangeFinished,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
                TransportBar(
                    playheadUs = playheadUs,
                    durationUs = state.durationUs,
                    playing = previewState.playWhenReady,
                    onTogglePlayback = actions.onTogglePlayback,
                    keyframes = keyframeTrack(state)?.let { track ->
                        { KeyframeTools(track, playheadUs, actions.keyframes) }
                    },
                )
                Timeline(
                    clips = project.clips,
                    playheadUs = playheadUs,
                    // With the transition panel open, the cut is what's selected, not the clip before it.
                    selectedClipId = state.selectedClipId.takeIf { state.transitionClipId == null },
                    selectedCutClipId = state.transitionClipId,
                    onCut = actions.onCut,
                    enabled = !state.busy,
                    onScrubStart = actions.onScrubStart,
                    onScrub = actions.onScrub,
                    onScrubEnd = actions.onScrubEnd,
                    onSelectClip = actions.onSelectClip,
                    onTrim = actions.onTrim,
                    onTrimEnd = actions.onTrimEnd,
                    onMoveClip = actions.onMoveClip,
                    overlayBars = rememberOverlayBars(project, state.missingMedia),
                    selectedOverlayId = state.selectedOverlayId,
                    overlayActions = actions.overlayBars,
                    music = rememberMusicBar(project, missing = state.musicMissing),
                    musicSelected = state.panel == EditorPanel.MUSIC,
                    musicActions = actions.musicLane,
                    missingMedia = state.missingMedia,
                    selectedClipKeyframes = rememberClipKeyframes(
                        project,
                        state.selectedClipId.takeIf { state.transitionClipId == null },
                        state.keyedProperty,
                    ),
                    voices = rememberVoiceBars(project, state.missingMedia),
                    selectedVoiceId = state.selectedVoiceId,
                    voiceActions = actions.voiceLane,
                    recordingFromUs = state.recording?.startUs,
                )
                Spacer(Modifier.height(4.dp))
                BottomTools(state, playheadUs, { playing.value }, actions, units, voiceLevel, typingWords)
            }
        }
    }
}

/**
 * The keyframes the transport bar's buttons work on: the selected overlay's, or those of what the open panel sets
 * about the selected clip.
 */
private fun keyframeTrack(state: VideoEditorUiState): KeyframeTrack? {
    state.selectedOverlay?.let { return OverlayKeyframes(it) }
    val project = state.project ?: return null
    val clipId = state.selectedClipId ?: return null
    val property = state.keyedProperty ?: return null
    return ClipKeyframeTrack(project, clipId, property)
}

/**
 * When [clipId]'s keyframes are on the timeline: those of [property], or of everything about it that has keyframes.
 * None without a clip.
 */
@Composable
private fun rememberClipKeyframes(project: VideoProject, clipId: String?, property: ClipProperty?): List<Long> = rememberEqual(
    remember(project, clipId, property) {
        when {
            clipId == null -> emptyList()
            property != null -> ClipKeyEdits.keyframeTimes(project, clipId, property)
            else -> ClipProperty.entries.flatMap { ClipKeyEdits.keyframeTimes(project, clipId, it) }.distinct().sorted()
        }
    },
)

/** What [valueAt] gives at the playhead: it recomposes when that changes, not with every frame of playback. */
@Composable
private fun <T> rememberAtPlayhead(key: Any?, playheadUs: () -> Long, valueAt: (Long) -> T): T {
    val value by remember(key) { derivedStateOf { valueAt(playheadUs()) } }
    return value
}

/** The clip under the playhead if its file is missing. Changes only when that does, not with every frame. */
@Composable
private fun rememberMissingClipAt(project: VideoProject, missingMedia: Set<String>, playheadUs: () -> Long): Clip? {
    val clip by remember(project.clips, missingMedia) {
        derivedStateOf {
            if (missingMedia.isEmpty()) null else TimelineMath.locate(project.clips, playheadUs())?.clip?.takeIf { it.uri in missingMedia }
        }
    }
    return clip
}

@Composable
private fun PreviewArea(
    aspect: Float,
    previewState: PreviewState,
    preview: @Composable (Modifier) -> Unit,
    overlays: (@Composable (Modifier) -> Unit)?,
    modifier: Modifier = Modifier,
    missingClip: Clip? = null,
    onRelink: (Clip) -> Unit = {},
    onRetry: () -> Unit = {},
    enabled: Boolean = true,
    work: EditorWork? = null,
) {
    Box(modifier.padding(horizontal = 16.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier.aspectRatio(aspect, matchHeightConstraintsFirst = aspect < 1f),
            contentAlignment = Alignment.Center,
        ) {
            preview(Modifier.fillMaxSize())
            overlays?.invoke(Modifier.fillMaxSize())
            when {
                missingClip != null -> MissingClipNote(missingClip, onRelink, enabled)
                previewState.problem != null -> PreviewProblemNote(previewState.problem, onRetry)
                !previewState.isReady -> CircularProgressIndicator(Modifier.size(32.dp), strokeWidth = 3.dp)
            }
        }
        if (work != null) WorkNote(work, Modifier.align(Alignment.BottomCenter))
    }
}

/** Over a preview that stopped on an error: why, in words people can act on, and a way to try again. */
@Composable
private fun PreviewProblemNote(problem: PreviewProblem, onRetry: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.8f))
            .padding(24.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            stringResource(
                when (problem) {
                    PreviewProblem.FILE -> R.string.editor_preview_error
                    PreviewProblem.FORMAT -> R.string.editor_preview_format
                    PreviewProblem.OTHER -> R.string.editor_preview_other
                },
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White,
            textAlign = TextAlign.Center,
        )
        OutlinedButton(onClick = onRetry, modifier = Modifier.padding(top = 12.dp)) {
            Text(stringResource(R.string.action_try_again), color = Color.White)
        }
    }
}

/** Over the stand-in for a clip whose file is missing: what happened, and the way to put it right. */
@Composable
private fun MissingClipNote(clip: Clip, onRelink: (Clip) -> Unit, enabled: Boolean) {
    Column(
        Modifier
            .padding(20.dp)
            .background(Color.Black.copy(alpha = 0.8f), RoundedCornerShape(16.dp))
            .padding(horizontal = 20.dp, vertical = 16.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Filled.LinkOff, contentDescription = null, tint = Color.White)
        Text(
            stringResource(if (clip.isImage) R.string.editor_photo_missing else R.string.editor_video_missing),
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
        Button(onClick = { onRelink(clip) }, enabled = enabled, modifier = Modifier.padding(top = 12.dp)) {
            Text(stringResource(R.string.action_relink))
        }
    }
}

/** The time, the play button in the middle, and on the right the selected overlay's [keyframes] buttons, if any. */
@Composable
private fun TransportBar(
    playheadUs: () -> Long,
    durationUs: Long,
    playing: Boolean,
    onTogglePlayback: () -> Unit,
    keyframes: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlayheadTime(playheadUs, durationUs, Modifier.weight(1f).padding(start = 8.dp))
        FilledIconButton(onClick = onTogglePlayback) {
            Icon(
                if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = stringResource(if (playing) R.string.action_pause else R.string.action_play),
            )
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { keyframes?.invoke() }
    }
}

/**
 * The time under the playhead. Only this text changes while the video plays: ten times a second, as the tenths go by,
 * rather than at every frame.
 */
@Composable
private fun PlayheadTime(playheadUs: () -> Long, durationUs: Long, modifier: Modifier = Modifier) {
    val time by remember(playheadUs) { derivedStateOf { DurationFormat.formatUs(playheadUs(), showTenths = true) } }
    Text(
        stringResource(R.string.editor_time, time, DurationFormat.formatUs(durationUs, showTenths = true)),
        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        // A layer of its own, so the changing time draws again alone.
        modifier = modifier.graphicsLayer(),
    )
}

/** What the editor is busy with, over the preview's bottom edge: it comes and goes without moving anything. */
@Composable
private fun WorkNote(work: EditorWork, modifier: Modifier = Modifier) {
    Row(
        modifier
            .padding(8.dp)
            .background(Color.Black.copy(alpha = 0.8f), CircleShape)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
        Text(
            stringResource(
                when (work) {
                    EditorWork.ADDING_MEDIA -> R.string.editor_adding
                    EditorWork.ADDING_LAYER -> R.string.editor_adding_layer
                    EditorWork.FREEZING_FRAME -> R.string.editor_freezing
                    EditorWork.ADDING_MUSIC -> R.string.editor_adding_music
                    EditorWork.RELINKING -> R.string.editor_relinking
                },
            ),
            style = MaterialTheme.typography.labelLarge,
            color = Color.White,
        )
    }
}

/** The least room the tools take: that of the tool bar, and of a panel with one row of tools under its tabs. */
internal val ToolsMinHeight = 120.dp

@Composable
private fun BottomTools(
    state: VideoEditorUiState,
    playheadUs: () -> Long,
    isPlaying: () -> Boolean,
    actions: VideoEditorActions,
    units: UnitSystem,
    voiceLevel: () -> Float,
    typingWords: MutableState<Boolean>,
) {
    val project = state.project ?: return
    val outputFps = project.export.frameRate.fps
    val clip = state.selectedClip
    val next = clip?.let { state.nextClip(it.id) }
    val overlay = state.selectedOverlay
    val voice = state.selectedVoice
    val music = project.music
    // How tall the open panel has been. It never gets shorter while it stays open, so going through its tabs leaves
    // the preview where it is, and as large.
    val tallest = remember(state.panel, overlay != null, voice != null) { IntArray(1) }
    Box(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(bottom = 4.dp)
            .heightIn(min = ToolsMinHeight)
            .layout { measurable, constraints ->
                val atLeast = maxOf(constraints.minHeight, tallest[0]).coerceAtMost(constraints.maxHeight)
                val placeable = measurable.measure(constraints.copy(minHeight = atLeast))
                tallest[0] = placeable.height
                layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
            },
    ) {
        when {
            state.panel == EditorPanel.SPEED && clip != null -> SpeedPanel(
                clip = clip,
                speed = rememberAtPlayhead(clip, playheadUs) { ClipKeyEdits.speedAt(project, clip.id, it) ?: clip.speed },
                outputFps = outputFps,
                actions = actions.speedPanel,
            )
            state.panel == EditorPanel.VOLUME && clip != null -> VolumePanel(
                clip = clip,
                volume = rememberAtPlayhead(clip, playheadUs) { ClipKeyEdits.volumeAt(project, clip.id, it) ?: clip.volume },
                onVolumeChange = actions.onVolumeChange,
                onVolumeChangeFinished = actions.onContinuousChangeFinished,
                onToggleMute = actions.onToggleMute,
                onDone = actions.onClosePanel,
            )
            state.panel == EditorPanel.LOOK && clip != null -> LookPanel(
                look = rememberAtPlayhead(clip, playheadUs) { ClipKeyEdits.lookAt(project, clip.id, it) ?: clip.look },
                thumbnail = LookThumbnail.of(clip),
                actions = actions.lookPanel,
            )
            state.panel == EditorPanel.FRAMING && clip != null -> FramingPanel(
                framing = rememberAtPlayhead(clip, playheadUs) { ClipKeyEdits.framingAt(project, clip.id, it) ?: clip.framing },
                framed = clip.framing != Framing.NONE || clip.keyframes.framing.isNotEmpty(),
                actions = actions.framingPanel,
            )
            state.panel == EditorPanel.CANVAS -> CanvasPanel(project.canvas, actions.canvasPanel)
            state.panel == EditorPanel.TRANSITION && clip != null && next != null ->
                TransitionPanel(clip, next, actions.transitionPanel)
            state.panel == EditorPanel.MUSIC && music != null -> MusicPanel(
                music,
                videoVolume = project.clipAudioLevel,
                actions = actions.musicPanel,
                missing = state.musicMissing,
                hasVoices = project.voiceOvers.isNotEmpty(),
            )
            state.panel == EditorPanel.VOICE ->
                VoiceRecordPanel(state.recording, playheadUs, voiceLevel, music, actions.voicePanel)
            state.panel == EditorPanel.ACTIVITY && project.activity != null -> VideoActivityPanel(
                project = project,
                track = state.activityTrack,
                unreadable = state.activityUnreadable,
                units = units,
                playheadUs = playheadUs,
                actions = actions.activityPanel,
            )
            voice != null -> VoicePanel(
                voice,
                label = stringResource(R.string.voice_label, project.voiceOvers.indexOf(voice) + 1),
                actions = actions.voicePanel,
            )
            overlay != null -> OverlayPanel(
                overlay,
                OverlayContext.Video(project, playheadUs, isPlaying),
                actions.overlayPanel,
                typingWords = typingWords,
            )
            else -> EditorToolbar(state, actions.tools)
        }
    }
}

@Composable
internal fun MissingProject(onBack: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            stringResource(R.string.editor_missing_project),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        TextButton(onClick = onBack) { Text(stringResource(R.string.action_back)) }
    }
}
