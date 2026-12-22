package io.github.sophanitkeo.editingapp.feature.photoeditor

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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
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
import io.github.sophanitkeo.editingapp.LocalAppContainer
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.ImageOverlay
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.photo.ImageLayers
import io.github.sophanitkeo.editingapp.core.photo.PhotoGeometry
import io.github.sophanitkeo.editingapp.core.photo.PhotoScene
import io.github.sophanitkeo.editingapp.export.MediaIntents
import io.github.sophanitkeo.editingapp.export.SavedPhoto
import io.github.sophanitkeo.editingapp.feature.activity.ActivityPanelActions
import io.github.sophanitkeo.editingapp.feature.activity.ActivitySheetHost
import io.github.sophanitkeo.editingapp.feature.activity.ActivityTimerDialog
import io.github.sophanitkeo.editingapp.feature.activity.PhotoActivityPanel
import io.github.sophanitkeo.editingapp.feature.videoeditor.CompactButtonPadding
import io.github.sophanitkeo.editingapp.feature.videoeditor.MissingProject
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.OverlayContext
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.OverlayLayer
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.OverlayPanel
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.OverlayPanelActions
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.OverlayPlacer
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.StickerSheetContent
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.TextInputDialog
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.rememberTypingWords
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.selectOrType
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.LookPanel
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.LookPanelActions
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.LookThumbnail
import io.github.sophanitkeo.editingapp.photo.PhotoDecoder
import io.github.sophanitkeo.editingapp.render.LayerImages
import io.github.sophanitkeo.editingapp.render.OverlayRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoEditorScreen(projectId: String, onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val viewModel: PhotoEditorViewModel = viewModel {
        val appContext = context.applicationContext
        val decoder = PhotoDecoder(appContext)
        val placer = OverlayPlacer(container.overlayRenderer())
        PhotoEditorViewModel(
            projectId = projectId,
            projects = container.projectRepository,
            factory = container.projectFactory,
            decode = { uri, maxLongEdge -> decoder.decode(uri.toUri(), maxLongEdge) },
            probe = container.mediaProbe::probe,
            keepAccess = { container.mediaAccess.keep(it) },
            canRead = { uri -> withContext(Dispatchers.IO) { container.mediaAccess.canRead(uri.toUri()) } },
            saveScope = container.appScope,
            placeNew = { project, overlay ->
                placer.place(project, overlay, container.activityStore.cachedTrack(projectId, project.activity))
            },
            statsUnits = { container.settingsRepository.settings.first().units },
            templateWords = { sport -> TemplateText.words(appContext.resources, sport) },
            masker = container.subjectMasker,
            layerMasks = container.layerMasks,
            makeLayerPicture = { layer, longEdge -> container.layerPictureMaker.make(projectId, layer, longEdge) },
            exportPhoto = container.photoExporter::export,
            exportGif = container.routeGifExporter::export,
            activities = container.activityServices,
        )
    }
    val overlayRenderer = remember(container, viewModel) { container.overlayRenderer(viewModel.layerPictures) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val preview by viewModel.preview.collectAsStateWithLifecycle()
    val picturesVersion by viewModel.layerPictures.version.collectAsStateWithLifecycle()
    val unreadableLayers by viewModel.layerPictures.unreadable.collectAsStateWithLifecycle()
    val layerCropPhoto by viewModel.layerCropPhoto.collectAsStateWithLifecycle()
    val exportState by viewModel.exportState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    var addingText by rememberSaveable { mutableStateOf(false) }
    var pickingSticker by rememberSaveable { mutableStateOf(false) }
    var settingTimer by rememberSaveable { mutableStateOf<Long?>(null) }
    var timerKnown by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(viewModel) {
        viewModel.messageFlow.collect { message ->
            val text = when (message) {
                PhotoMessage.SaveFailed -> resources.getString(R.string.message_save_failed)
                PhotoMessage.RelinkFailed -> resources.getString(R.string.message_relink_failed)
                PhotoMessage.ActivityLinked -> resources.getString(R.string.message_activity_linked)
                PhotoMessage.ActivityTimeNotFound -> resources.getString(R.string.message_activity_time_not_found)
                is PhotoMessage.PhotosSkipped ->
                    resources.getQuantityString(R.plurals.message_photos_skipped, message.count, message.count)
                is PhotoMessage.LayersUnreadable ->
                    resources.getQuantityString(R.plurals.message_layers_unreadable, message.count, message.count)
            }
            snackbarHostState.showSnackbar(text)
        }
    }
    // Before Android 10, saving to the gallery needs storage access.
    val askForStorage = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.startExport() else viewModel.onStoragePermissionDenied()
    }
    val startExport = {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && !context.canWriteStorage()) {
            askForStorage.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            viewModel.startExport()
        }
    }

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.relink(uri)
    }
    val pickLayerPhotos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(ImageLayers.MAX_ADDED)) { uris ->
        if (uris.isNotEmpty()) viewModel.addPhotos(uris)
    }
    val pickReplacement = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.replaceLayerPhoto(uri)
    }
    val photosOnly = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
    val addPhotos = { pickLayerPhotos.launch(photosOnly) }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.saveNow() }
    // Meanwhile, the photo may have been deleted, or come back.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.checkPhoto() }
    BackHandler(enabled = state.panel != null || state.selectedOverlayId != null) {
        if (state.panel != null) viewModel.closePanel() else viewModel.selectOverlay(null)
    }

    val exportedProject = state.project
    if (exportState.sheetOpen && exportedProject != null) {
        // While the photo is being saved, the sheet stays open to show how it went.
        val saving by rememberUpdatedState(exportState.status.isBusy)
        ModalBottomSheet(
            onDismissRequest = { if (!saving) viewModel.closeExport() },
            sheetState = rememberBottomSheetState(
                SheetValue.Hidden,
                setOf(SheetValue.Hidden, SheetValue.Expanded),
                confirmValueChange = { it != SheetValue.Hidden || !saving },
            ),
        ) {
            PhotoExportSheetContent(
                project = exportedProject,
                status = exportState.status,
                actions = PhotoExportActions(
                    onSettingsChange = viewModel::setExportSettings,
                    onExport = startExport,
                    onShare = { photo -> context.share(photo) },
                    onOpen = { photo -> context.open(photo) },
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

    ActivitySheetHost(
        picker = viewModel.activityPicker,
        units = state.units,
        onPickGarmin = viewModel::pickGarminActivity,
        onPickFile = viewModel::pickActivityFile,
    )
    settingTimer?.let { initial ->
        ActivityTimerDialog(
            title = R.string.activity_photo_timer_title,
            initialMs = initial.takeIf { timerKnown },
            onConfirm = {
                viewModel.syncActivityAt(it)
                settingTimer = null
            },
            onDismiss = { settingTimer = null },
        )
    }

    PhotoEditorContent(
        state = state,
        preview = preview,
        snackbarHostState = snackbarHostState,
        overlayRenderer = overlayRenderer,
        layers = LayerPreviews(viewModel.layerPictures, picturesVersion, unreadableLayers, layerCropPhoto),
        actions = PhotoEditorActions(
            onBack = onBack,
            onExport = viewModel::openExport,
            onUndo = viewModel::undo,
            onRedo = viewModel::redo,
            onRelink = { pickPhoto.launch(photosOnly) },
            tools = PhotoTools(
                onCrop = { viewModel.openPanel(PhotoPanel.CROP) },
                onLook = { viewModel.openPanel(PhotoPanel.LOOK) },
                onFocus = { viewModel.openPanel(PhotoPanel.FOCUS) },
                onTemplates = { viewModel.openPanel(PhotoPanel.TEMPLATES) },
                onText = { addingText = true },
                onScore = viewModel::addScoreboard,
                onStats = viewModel::addStats,
                onStickers = { pickingSticker = true },
                onPhotos = addPhotos,
                onWatch = viewModel::openActivity,
                onLayers = viewModel::openLayers,
            ),
            onClosePanel = viewModel::closePanel,
            onCrop = viewModel::changeCrop,
            onCropEnd = viewModel::finishContinuousEdit,
            cropPanel = CropPanelActions(
                onAspect = viewModel::setCropAspect,
                onRotate = viewModel::rotate,
                onFlip = viewModel::flip,
                onReset = viewModel::resetGeometry,
                onDone = viewModel::closePanel,
            ),
            lookPanel = LookPanelActions(
                onChange = viewModel::changeLook,
                onChangeFinished = viewModel::finishContinuousEdit,
                onPick = viewModel::pickLook,
                onDone = viewModel::closePanel,
            ),
            focusPanel = FocusPanelActions(
                onMode = viewModel::setFocusMode,
                onStrength = viewModel::changeFocusStrength,
                onStrengthFinished = viewModel::finishContinuousEdit,
                onTryAgain = viewModel::findSubject,
                onDone = viewModel::closePanel,
            ),
            templatesPanel = TemplatesPanelActions(onTemplate = viewModel::applyTemplate, onDone = viewModel::closePanel),
            layersPanel = LayersPanelActions(
                onSelect = viewModel::selectOverlay,
                onReorder = viewModel::reorderLayer,
                onHidden = viewModel::setLayerHidden,
                onLocked = viewModel::setLayerLocked,
                onAddPhotos = addPhotos,
                onDone = viewModel::closePanel,
            ),
            imageLayerPanel = ImageLayerPanelActions(
                onUpdate = viewModel::updateOverlay,
                onChange = viewModel::changeOverlay,
                onChangeFinished = viewModel::finishContinuousEdit,
                onCutOut = viewModel::setLayerCutOut,
                onCrop = viewModel::openLayerCrop,
                onReplace = { pickReplacement.launch(photosOnly) },
                onDelete = viewModel::deleteSelectedOverlay,
                onDone = { viewModel.selectOverlay(null) },
            ),
            onLayerCrop = viewModel::changeLayerCrop,
            onLayerCropEnd = viewModel::finishContinuousEdit,
            layerCropPanel = LayerCropPanelActions(
                onAspect = viewModel::setLayerCropAspect,
                onReset = viewModel::resetLayerCrop,
                onDone = viewModel::closePanel,
            ),
            onSelectOverlay = viewModel::selectOverlay,
            onTransformOverlay = viewModel::transformOverlay,
            onTransformOverlayEnd = viewModel::finishContinuousEdit,
            overlayPanel = OverlayPanelActions(
                onUpdate = viewModel::updateOverlay,
                onPickTextStyle = viewModel::pickTextStyle,
                onDelete = viewModel::deleteSelectedOverlay,
                onDone = { viewModel.selectOverlay(null) },
            ),
            activityPanel = ActivityPanelActions(
                onAddTotals = viewModel::addActivityTotals,
                onAddMomentStats = viewModel::addActivityMoment,
                onAddRoute = viewModel::addActivityRoute,
                onAddRouteSticker = viewModel::addActivityRouteSticker,
                onSaveGif = viewModel::openGifExport,
                onSetTimer = {
                    val reading = viewModel.activityTimerAtPhoto()
                    timerKnown = reading != null
                    settingTimer = reading ?: 0L
                },
                onApplyOffset = viewModel::setActivityOffset,
                onResetSync = viewModel::resetActivitySync,
                onChange = viewModel::openActivitySheet,
                onRemove = viewModel::unlinkActivity,
                onDone = viewModel::closePanel,
            ),
        ),
    )
}

/** Everything the photo editor screen can ask for. Defaults do nothing, for previews and tests. */
class PhotoEditorActions(
    val onBack: () -> Unit = {},
    val onExport: () -> Unit = {},
    val onUndo: () -> Unit = {},
    val onRedo: () -> Unit = {},
    /** Pick the photo again, or another, when it can't be read. */
    val onRelink: () -> Unit = {},
    val tools: PhotoTools = PhotoTools(),
    val onClosePanel: () -> Unit = {},
    /** The crop box moved or resized by a finger. Continuous, until [onCropEnd]. */
    val onCrop: (NormalizedRect) -> Unit = {},
    val onCropEnd: () -> Unit = {},
    val cropPanel: CropPanelActions = CropPanelActions(),
    val lookPanel: LookPanelActions = LookPanelActions(),
    val focusPanel: FocusPanelActions = FocusPanelActions(),
    val templatesPanel: TemplatesPanelActions = TemplatesPanelActions(),
    val layersPanel: LayersPanelActions = LayersPanelActions(),
    /** The selected photo layer's panel. */
    val imageLayerPanel: ImageLayerPanelActions = ImageLayerPanelActions(),
    /** A photo layer's crop box moved or resized by a finger. Continuous, until [onLayerCropEnd]. */
    val onLayerCrop: (NormalizedRect) -> Unit = {},
    val onLayerCropEnd: () -> Unit = {},
    val layerCropPanel: LayerCropPanelActions = LayerCropPanelActions(),
    /** A tap on an overlay on the photo, or on nothing (null). */
    val onSelectOverlay: (String?) -> Unit = {},
    /** An overlay dragged, pinched or turned on the photo. Continuous, until [onTransformOverlayEnd]. */
    val onTransformOverlay: (overlayId: String, transform: Transform) -> Unit = { _, _ -> },
    val onTransformOverlayEnd: () -> Unit = {},
    val overlayPanel: OverlayPanelActions = OverlayPanelActions(),
    /** The linked watch activity's panel. */
    val activityPanel: ActivityPanelActions = ActivityPanelActions(),
)

/**
 * What the editor shows of its photo layers: their [pictures], which the overlay renderer draws on the photo and the
 * Layers list shows small; a [version] that goes up as pictures arrive, to draw them; the layers whose photos are
 * [unreadable]; and the whole photo of the layer being cropped, [cropPhoto].
 */
data class LayerPreviews(
    val pictures: LayerImages? = null,
    val version: Int = 0,
    val unreadable: Set<String> = emptySet(),
    val cropPhoto: PhotoPreviewState = PhotoPreviewState.Loading,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoEditorContent(
    state: PhotoEditorUiState,
    preview: PhotoPreviewState,
    snackbarHostState: SnackbarHostState,
    actions: PhotoEditorActions,
    /** Draws the overlays over the photo. Without one, the photo shows alone. */
    overlayRenderer: OverlayRenderer? = null,
    layers: LayerPreviews = LayerPreviews(),
) {
    var comparing by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.project?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    if (preview is PhotoPreviewState.Ready) CompareButton(onCompare = { comparing = it })
                    IconButton(onClick = actions.onUndo, enabled = state.canUndo) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.action_undo))
                    }
                    IconButton(onClick = actions.onRedo, enabled = state.canRedo) {
                        Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = stringResource(R.string.action_redo))
                    }
                    if (state.project != null) {
                        Button(
                            onClick = actions.onExport,
                            // A photo that can't be read can't be exported either.
                            enabled = preview is PhotoPreviewState.Ready,
                            contentPadding = CompactButtonPadding,
                            modifier = Modifier.padding(start = 4.dp, end = 12.dp),
                        ) {
                            Text(stringResource(R.string.action_export))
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
            // Until the photo can be read again, there's nothing to edit.
            preview is PhotoPreviewState.Failed -> Box(
                Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) { PhotoProblem(missing = preview.missing, relinking = state.relinking, onRelink = actions.onRelink) }
            else -> Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                val croppedLayer = (state.selectedOverlay as? ImageOverlay)?.takeIf { state.panel == PhotoPanel.LAYER_CROP }
                val typingWords = rememberTypingWords(state.selectedOverlayId)
                if (croppedLayer != null) {
                    LayerCropArea(
                        layer = croppedLayer,
                        photo = layers.cropPhoto,
                        actions = actions,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                } else {
                    PhotoArea(
                        state = state,
                        project = project,
                        preview = preview,
                        comparing = comparing,
                        overlayRenderer = overlayRenderer,
                        picturesVersion = layers.version,
                        actions = actions,
                        typingWords = typingWords,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                }
                BottomTools(state, project, preview, overlayRenderer, layers, actions, typingWords)
            }
        }
    }
}

/**
 * The photo, as large as fits: cropped with its overlays on top, or whole under the crop box while it's being
 * cropped. While [comparing], it's shown without its look, focus effect and overlays.
 */
@Composable
private fun PhotoArea(
    state: PhotoEditorUiState,
    project: PhotoProject,
    preview: PhotoPreviewState,
    comparing: Boolean,
    overlayRenderer: OverlayRenderer?,
    picturesVersion: Int,
    actions: PhotoEditorActions,
    typingWords: MutableState<Boolean>,
    modifier: Modifier = Modifier,
) {
    val cropping = state.panel == PhotoPanel.CROP
    val aspect = if (cropping) PhotoGeometry.orientedAspect(project) else PhotoGeometry.shownAspect(project)
    Box(modifier.padding(horizontal = 16.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .aspectRatio(aspect, matchHeightConstraintsFirst = aspect < 1f)
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            when (preview) {
                PhotoPreviewState.Loading -> CircularProgressIndicator(Modifier.size(32.dp), strokeWidth = 3.dp)
                // Shown in the photo's place instead.
                is PhotoPreviewState.Failed -> Unit
                is PhotoPreviewState.Ready -> {
                    PhotoCanvas(
                        if (comparing) preview.photo else preview.edited,
                        project,
                        Modifier.fillMaxSize(),
                        wholePhoto = cropping,
                        original = comparing,
                    )
                    if (cropping) {
                        CropBox(
                            crop = project.crop.rect,
                            ratio = PhotoGeometry.normalizedCropRatio(project),
                            onChange = actions.onCrop,
                            onChangeEnd = actions.onCropEnd,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            if (overlayRenderer != null && !cropping && !comparing) {
                // A new scene as photo layers' pictures arrive, so they're drawn.
                val scene = remember(project, state.activityTrack, picturesVersion) { PhotoScene.of(project, state.activityTrack) }
                OverlayLayer(
                    scene = { scene },
                    selectedOverlayId = state.selectedOverlayId,
                    renderer = overlayRenderer,
                    enabled = true,
                    onSelect = selectOrType(state.selectedOverlay, typingWords, actions.onSelectOverlay),
                    onTransform = actions.onTransformOverlay,
                    onTransformEnd = actions.onTransformOverlayEnd,
                    modifier = Modifier.fillMaxSize(),
                    locked = project.lockedOverlayIds,
                )
            }
        }
    }
}

/** A photo layer's whole photo, as large as fits, under its crop box. */
@Composable
private fun LayerCropArea(layer: ImageOverlay, photo: PhotoPreviewState, actions: PhotoEditorActions, modifier: Modifier = Modifier) {
    val aspect = if (layer.sourceWidth > 0 && layer.sourceHeight > 0) layer.sourceWidth.toFloat() / layer.sourceHeight else 1f
    Box(modifier.padding(horizontal = 16.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .aspectRatio(aspect, matchHeightConstraintsFirst = aspect < 1f)
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            when (photo) {
                PhotoPreviewState.Loading -> CircularProgressIndicator(Modifier.size(32.dp), strokeWidth = 3.dp)
                is PhotoPreviewState.Failed -> Icon(
                    if (photo.missing) Icons.Filled.LinkOff else Icons.Filled.BrokenImage,
                    contentDescription = stringResource(R.string.image_unreadable),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(48.dp),
                )
                is PhotoPreviewState.Ready -> {
                    val image = remember(photo.photo) { photo.photo.bitmap.asImageBitmap() }
                    Image(image, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
                    CropBox(
                        crop = layer.crop.rect,
                        ratio = ImageLayers.normalizedCropRatio(layer),
                        onChange = actions.onLayerCrop,
                        onChangeEnd = actions.onLayerCropEnd,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

/**
 * Why the photo can't be shown: its file is [missing], or this phone can't read it. Either way, the user can pick it
 * again, or another photo in its place.
 */
@Composable
private fun PhotoProblem(missing: Boolean, relinking: Boolean, onRelink: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .padding(32.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            if (missing) Icons.Filled.LinkOff else Icons.Filled.BrokenImage,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(48.dp),
        )
        Text(
            stringResource(if (missing) R.string.editor_photo_missing else R.string.photo_preview_failed),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 16.dp),
        )
        if (relinking) {
            Row(
                Modifier
                    .padding(top = 20.dp)
                    .heightIn(min = 40.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.editor_relinking), Modifier.padding(start = 12.dp))
            }
        } else {
            Button(onClick = onRelink, modifier = Modifier.padding(top = 20.dp)) {
                Text(stringResource(if (missing) R.string.action_relink else R.string.action_choose_photo))
            }
        }
    }
}

/** Shows the photo as it was taken while it's held. A tap does the same for screen readers. */
@Composable
private fun CompareButton(onCompare: (Boolean) -> Unit) {
    val latest by rememberUpdatedState(onCompare)
    var shown by remember { mutableStateOf(false) }
    val label = stringResource(R.string.action_compare)
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        latest(true)
                        tryAwaitRelease()
                        latest(false)
                    },
                )
            }
            .semantics {
                contentDescription = label
                role = Role.Button
                onClick {
                    shown = !shown
                    latest(shown)
                    true
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.Compare, contentDescription = null)
    }
}

@Composable
private fun BottomTools(
    state: PhotoEditorUiState,
    project: PhotoProject,
    preview: PhotoPreviewState,
    overlayRenderer: OverlayRenderer?,
    layers: LayerPreviews,
    actions: PhotoEditorActions,
    typingWords: MutableState<Boolean>,
) {
    val overlay = state.selectedOverlay
    Box(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(bottom = 4.dp),
    ) {
        when {
            state.panel == PhotoPanel.CROP -> CropPanel(project, actions.cropPanel)
            state.panel == PhotoPanel.LAYER_CROP && overlay is ImageOverlay -> LayerCropPanel(overlay, actions.layerCropPanel)
            state.panel == PhotoPanel.LOOK ->
                LookPanel(project.look, LookThumbnail(project.sourceUri), actions.lookPanel, applyToAll = false)
            state.panel == PhotoPanel.FOCUS -> FocusPanel(project, state.subject, actions.focusPanel)
            state.panel == PhotoPanel.TEMPLATES -> TemplatesPanel(
                project = project,
                photo = (preview as? PhotoPreviewState.Ready)?.edited,
                selected = state.template,
                units = state.units,
                renderer = overlayRenderer,
                actions = actions.templatesPanel,
            )
            state.panel == PhotoPanel.LAYERS -> {
                // A new lambda as pictures arrive, so the list shows them.
                val pictures = layers.pictures
                val thumbnail = remember(pictures, layers.version) { { layer: ImageOverlay -> pictures?.picture(layer)?.bitmap } }
                LayersPanel(project, actions.layersPanel, thumbnail = thumbnail)
            }
            state.panel == PhotoPanel.ACTIVITY && project.activity != null -> PhotoActivityPanel(
                project = project,
                track = state.activityTrack,
                unreadable = state.activityUnreadable,
                units = state.units,
                actions = actions.activityPanel,
            )
            overlay is ImageOverlay -> ImageLayerPanel(
                layer = overlay,
                cutOut = state.cutOut?.takeIf { it.layerId == overlay.id }?.status,
                unreadable = overlay.id in layers.unreadable,
                actions = actions.imageLayerPanel,
            )
            overlay != null -> OverlayPanel(
                overlay,
                OverlayContext.Photo(project.sport, project.activity),
                actions.overlayPanel,
                typingWords = typingWords,
            )
            else -> PhotoToolbar(actions.tools)
        }
    }
}

private fun Context.canWriteStorage(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

private fun Context.share(photo: SavedPhoto) {
    val uri = photo.uri?.toUri() ?: return
    startActivity(MediaIntents.share(uri, photo.mimeType, getString(R.string.action_share)))
}

private fun Context.open(photo: SavedPhoto) {
    val uri = photo.uri?.toUri() ?: return
    try {
        startActivity(MediaIntents.view(uri, photo.mimeType))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(this, R.string.photo_open_failed, Toast.LENGTH_SHORT).show()
    }
}
