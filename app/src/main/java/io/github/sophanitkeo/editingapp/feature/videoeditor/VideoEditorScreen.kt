package io.github.sophanitkeo.editingapp.feature.videoeditor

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import io.github.sophanitkeo.editingapp.LocalAppContainer
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.sports.DurationFormat
import io.github.sophanitkeo.editingapp.feature.videoeditor.timeline.Timeline
import io.github.sophanitkeo.editingapp.media.FrameGrabber
import io.github.sophanitkeo.editingapp.media.PlayerPreview
import io.github.sophanitkeo.editingapp.media.PreviewState

private const val MAX_ADDED_ITEMS = 50

@Composable
fun VideoEditorScreen(projectId: String, onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val viewModel: VideoEditorViewModel = viewModel {
        val appContext = context.applicationContext
        val grabber = FrameGrabber(appContext)
        VideoEditorViewModel(
            projectId = projectId,
            projects = container.projectRepository,
            preview = PlayerPreview(appContext),
            factory = container.projectFactory,
            probe = container.mediaProbe::probe,
            keepAccess = { container.mediaAccess.keep(it) },
            grabFrame = { uri, sourceUs, target -> grabber.grab(uri, sourceUs, target) },
            saveScope = container.appScope,
        )
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val previewState by viewModel.previewState.collectAsStateWithLifecycle()
    val playhead = viewModel.playheadUs.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current

    val pickMedia = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(MAX_ADDED_ITEMS),
    ) { uris -> viewModel.addMedia(uris) }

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
        viewModel.saveNow()
    }
    BackHandler(enabled = state.panel != null || state.selectedClipId != null) {
        if (state.panel != null) viewModel.closePanel() else viewModel.selectClip(null)
    }

    VideoEditorContent(
        state = state,
        previewState = previewState,
        playheadUs = { playhead.value },
        snackbarHostState = snackbarHostState,
        actions = VideoEditorActions(
            onBack = onBack,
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
                onSplit = viewModel::split,
                onReplay = viewModel::insertReplay,
                onFreeze = viewModel::insertFreezeFrame,
                onSpeed = { viewModel.openPanel(EditorPanel.SPEED) },
                onVolume = { viewModel.openPanel(EditorPanel.VOLUME) },
                onDuplicate = viewModel::duplicateSelected,
                onDelete = viewModel::deleteSelected,
                onDeselect = { viewModel.selectClip(null) },
            ),
            onSpeedChange = { viewModel.setSpeed(it) },
            onSpeedPreset = { viewModel.setSpeed(it, final = true) },
            onVolumeChange = { viewModel.setVolume(it) },
            onToggleMute = viewModel::toggleMute,
            onContinuousChangeFinished = viewModel::finishContinuousEdit,
            onClosePanel = viewModel::closePanel,
        ),
        preview = { modifier -> PlayerView(viewModel.player, modifier) },
    )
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
    val onSpeedChange: (Float) -> Unit = {},
    val onSpeedPreset: (Float) -> Unit = {},
    val onVolumeChange: (Float) -> Unit = {},
    val onToggleMute: () -> Unit = {},
    val onContinuousChangeFinished: () -> Unit = {},
    val onClosePanel: () -> Unit = {},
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
                    IconButton(onClick = actions.onUndo, enabled = state.canUndo) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.action_undo))
                    }
                    IconButton(onClick = actions.onRedo, enabled = state.canRedo) {
                        Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = stringResource(R.string.action_redo))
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
                PreviewArea(
                    aspect = project.canvas.aspect.value,
                    previewState = previewState,
                    preview = preview,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
                TransportBar(
                    playheadUs = playheadUs,
                    durationUs = state.durationUs,
                    playing = previewState.playWhenReady,
                    onTogglePlayback = actions.onTogglePlayback,
                )
                Timeline(
                    clips = project.clips,
                    playheadUs = playheadUs,
                    selectedClipId = state.selectedClipId,
                    enabled = state.work == null,
                    onScrubStart = actions.onScrubStart,
                    onScrub = actions.onScrub,
                    onScrubEnd = actions.onScrubEnd,
                    onSelectClip = actions.onSelectClip,
                    onTrim = actions.onTrim,
                    onTrimEnd = actions.onTrimEnd,
                    onMoveClip = actions.onMoveClip,
                )
                WorkIndicator(state.work)
                BottomTools(state, project.export.frameRate.fps, actions)
            }
        }
    }
}

@Composable
private fun PreviewArea(
    aspect: Float,
    previewState: PreviewState,
    preview: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.padding(horizontal = 16.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier.aspectRatio(aspect, matchHeightConstraintsFirst = aspect < 1f),
            contentAlignment = Alignment.Center,
        ) {
            preview(Modifier.fillMaxSize())
            when {
                previewState.error != null -> Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.7f))
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(R.string.editor_preview_error),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                    )
                }
                !previewState.isReady -> CircularProgressIndicator(Modifier.size(32.dp), strokeWidth = 3.dp)
            }
        }
    }
}

@Composable
private fun TransportBar(playheadUs: () -> Long, durationUs: Long, playing: Boolean, onTogglePlayback: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlayheadTime(playheadUs, durationUs, Modifier.weight(1f))
        FilledIconButton(onClick = onTogglePlayback) {
            Icon(
                if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = stringResource(if (playing) R.string.action_pause else R.string.action_play),
            )
        }
        Spacer(Modifier.weight(1f))
    }
}

/** The time under the playhead. Only this text changes while the video plays. */
@Composable
private fun PlayheadTime(playheadUs: () -> Long, durationUs: Long, modifier: Modifier = Modifier) {
    Text(
        stringResource(
            R.string.editor_time,
            DurationFormat.formatUs(playheadUs(), showTenths = true),
            DurationFormat.formatUs(durationUs, showTenths = true),
        ),
        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

@Composable
private fun WorkIndicator(work: EditorWork?) {
    if (work == null) {
        Spacer(Modifier.height(4.dp))
        return
    }
    val label = stringResource(
        when (work) {
            EditorWork.ADDING_MEDIA -> R.string.editor_adding
            EditorWork.FREEZING_FRAME -> R.string.editor_freezing
        },
    )
    Column(Modifier.fillMaxWidth()) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun BottomTools(state: VideoEditorUiState, outputFps: Int, actions: VideoEditorActions) {
    val clip = state.selectedClip
    Box(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(bottom = 4.dp),
    ) {
        when {
            state.panel == EditorPanel.SPEED && clip != null -> SpeedPanel(
                clip = clip,
                outputFps = outputFps,
                onSpeedChange = actions.onSpeedChange,
                onSpeedChangeFinished = actions.onContinuousChangeFinished,
                onPreset = actions.onSpeedPreset,
                onDone = actions.onClosePanel,
            )
            state.panel == EditorPanel.VOLUME && clip != null -> VolumePanel(
                clip = clip,
                onVolumeChange = actions.onVolumeChange,
                onVolumeChangeFinished = actions.onContinuousChangeFinished,
                onToggleMute = actions.onToggleMute,
                onDone = actions.onClosePanel,
            )
            else -> EditorToolbar(state, actions.tools)
        }
    }
}

@Composable
private fun MissingProject(onBack: () -> Unit, modifier: Modifier = Modifier) {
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
