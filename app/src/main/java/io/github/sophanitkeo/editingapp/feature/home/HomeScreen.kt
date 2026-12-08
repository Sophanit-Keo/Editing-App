package io.github.sophanitkeo.editingapp.feature.home

import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoCall
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.sophanitkeo.editingapp.LocalAppContainer
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.music.MusicLibrary
import io.github.sophanitkeo.editingapp.core.sports.DurationFormat
import io.github.sophanitkeo.editingapp.core.store.ProjectKind
import io.github.sophanitkeo.editingapp.core.store.ProjectSummary
import io.github.sophanitkeo.editingapp.core.template.VideoTemplate
import io.github.sophanitkeo.editingapp.core.template.VideoTemplates
import io.github.sophanitkeo.editingapp.data.ProjectNames
import io.github.sophanitkeo.editingapp.feature.templates.TemplateRow
import io.github.sophanitkeo.editingapp.feature.templates.TemplateSheetActions
import io.github.sophanitkeo.editingapp.feature.templates.TemplateSheetContent
import io.github.sophanitkeo.editingapp.feature.templates.VideoTemplateText
import io.github.sophanitkeo.editingapp.media.PlayerSongPreview
import io.github.sophanitkeo.editingapp.ui.icon
import io.github.sophanitkeo.editingapp.ui.label
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

private const val MAX_PICKED_ITEMS = 50

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenProject: (ProjectKind, String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val viewModel: HomeViewModel = viewModel {
        val appContext = context.applicationContext
        val names = ProjectNames(appContext)
        HomeViewModel(
            projects = container.projectRepository,
            settings = container.settingsRepository,
            factory = container.projectFactory,
            probe = container.mediaProbe::probe,
            keepAccess = { container.mediaAccess.keep(it) },
            releaseAccess = container.mediaAccess::release,
            defaultName = { names.default(it) },
            templateWording = { sport ->
                VideoTemplateText.wording(appContext.resources, sport, Locale.getDefault(), ZoneId.systemDefault())
            },
            templateName = { appContext.getString(VideoTemplateText.nameRes(it)) },
        )
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current

    val pickVideo = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(MAX_PICKED_ITEMS),
    ) { uris -> viewModel.importVideo(uris) }
    val pickPhoto = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri -> viewModel.importPhoto(uri) }

    // A template being set up, and its song. They stay while the photo picker is open for it.
    var template by rememberSaveable { mutableStateOf<VideoTemplate?>(null) }
    var songId by rememberSaveable { mutableStateOf<String?>(null) }
    var templateSheetOpen by rememberSaveable { mutableStateOf(false) }
    val pickForTemplate = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(MAX_PICKED_ITEMS),
    ) { uris ->
        val chosen = template
        val song = songId?.let(MusicLibrary::find)
        if (chosen != null && song != null) viewModel.makeFromTemplate(chosen, song, uris)
    }
    val songPreview = remember { PlayerSongPreview(context.applicationContext) }
    DisposableEffect(songPreview) { onDispose { songPreview.release() } }
    val playingSong by songPreview.playing.collectAsStateWithLifecycle()
    val closeTemplate = {
        songPreview.stop()
        templateSheetOpen = false
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { songPreview.stop() }

    LaunchedEffect(viewModel) {
        viewModel.eventFlow.collect { event ->
            when (event) {
                is HomeEvent.OpenProject -> onOpenProject(event.kind, event.id)
                is HomeEvent.ImportSkipped -> launch {
                    snackbarHostState.showSnackbar(
                        resources.getQuantityString(R.plurals.home_import_skipped, event.count, event.count),
                    )
                }
                HomeEvent.ImportFailed -> launch {
                    snackbarHostState.showSnackbar(resources.getString(R.string.home_import_failed))
                }
                HomeEvent.OpenFailed -> launch {
                    snackbarHostState.showSnackbar(resources.getString(R.string.home_open_failed))
                }
                HomeEvent.SaveFailed -> launch {
                    snackbarHostState.showSnackbar(resources.getString(R.string.home_save_failed))
                }
            }
        }
    }

    val year = remember { LocalDate.now().year }
    val openTemplate = template
    if (templateSheetOpen && openTemplate != null) {
        ModalBottomSheet(onDismissRequest = closeTemplate) {
            TemplateSheetContent(
                template = openTemplate,
                sport = state.sport,
                year = year,
                song = songId?.let(MusicLibrary::find) ?: VideoTemplates.defaultSong(openTemplate),
                playingUri = playingSong,
                actions = TemplateSheetActions(
                    onPlay = { songPreview.play(it.uri, it.previewStartUs) },
                    onStop = songPreview::stop,
                    onSong = { songId = it.id },
                    onPick = {
                        closeTemplate()
                        pickForTemplate.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                    },
                ),
            )
        }
    }

    HomeContent(
        state = state,
        snackbarHostState = snackbarHostState,
        onSelectSport = viewModel::selectSport,
        onNewVideo = {
            pickVideo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
        },
        onNewPhoto = {
            pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
        onOpen = viewModel::open,
        onRename = viewModel::rename,
        onDelete = viewModel::delete,
        onOpenSettings = onOpenSettings,
        onTemplate = {
            template = it
            songId = VideoTemplates.defaultSong(it).id
            templateSheetOpen = true
        },
    )
}

/** The home screen without its ViewModel, for previews and screenshot tests. */
@Composable
fun HomeContent(
    state: HomeUiState,
    snackbarHostState: SnackbarHostState,
    onSelectSport: (Sport) -> Unit,
    onNewVideo: () -> Unit,
    onNewPhoto: () -> Unit,
    onOpen: (ProjectSummary) -> Unit,
    onRename: (id: String, name: String) -> Unit,
    onDelete: (id: String) -> Unit,
    onOpenSettings: () -> Unit,
    onTemplate: (VideoTemplate) -> Unit = {},
    now: Long = System.currentTimeMillis(),
) {
    var renaming by remember { mutableStateOf<ProjectSummary?>(null) }
    var deleting by remember { mutableStateOf<ProjectSummary?>(null) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Header(onOpenSettings) }
            item { SportPicker(selected = state.sport, onSelect = onSelectSport) }
            item {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ActionCard(
                        title = stringResource(R.string.home_new_video),
                        hint = stringResource(R.string.home_new_video_hint),
                        icon = Icons.Filled.VideoCall,
                        emphasized = true,
                        enabled = !state.importing,
                        onClick = onNewVideo,
                        modifier = Modifier.weight(1f),
                    )
                    ActionCard(
                        title = stringResource(R.string.home_new_photo),
                        hint = stringResource(R.string.home_new_photo_hint),
                        icon = Icons.Filled.AddAPhoto,
                        emphasized = false,
                        enabled = !state.importing,
                        onClick = onNewPhoto,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (state.importing) {
                item { ImportingRow() }
            }
            item {
                Text(
                    text = stringResource(R.string.home_templates),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp),
                )
            }
            item {
                TemplateRow(
                    sport = state.sport,
                    year = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).year,
                    enabled = !state.importing,
                    onOpen = onTemplate,
                )
            }
            if (state.loaded && state.projects.isEmpty()) {
                item { EmptyState() }
            } else if (state.projects.isNotEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.home_recent),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp),
                    )
                }
                items(state.projects, key = { it.id }) { project ->
                    ProjectRow(
                        project = project,
                        now = now,
                        onOpen = { onOpen(project) },
                        onRename = { renaming = project },
                        onDelete = { deleting = project },
                    )
                }
            }
        }
    }

    renaming?.let { project ->
        RenameDialog(
            current = project.name,
            onDismiss = { renaming = null },
            onConfirm = { name ->
                onRename(project.id, name)
                renaming = null
            },
        )
    }
    deleting?.let { project ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.project_delete_title, project.name)) },
            text = { Text(stringResource(R.string.project_delete_body)) },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(project.id)
                    deleting = null
                }) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun Header(onOpenSettings: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.app_name).uppercase(),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onOpenSettings) {
            Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.action_settings))
        }
    }
}

@Composable
private fun SportPicker(selected: Sport, onSelect: (Sport) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.home_your_sport),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(Sport.entries) { sport ->
                FilterChip(
                    selected = sport == selected,
                    onClick = { onSelect(sport) },
                    label = { Text(stringResource(sport.label)) },
                    leadingIcon = { Icon(sport.icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                )
            }
        }
    }
}

@Composable
private fun ActionCard(
    title: String,
    hint: String,
    icon: ImageVector,
    emphasized: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = if (emphasized) {
        CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        )
    } else {
        CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
        )
    }
    Card(
        onClick = onClick,
        enabled = enabled,
        colors = colors,
        shape = MaterialTheme.shapes.large,
        modifier = modifier.heightIn(min = 150.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(32.dp))
            Spacer(Modifier.height(4.dp))
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(
                hint,
                style = MaterialTheme.typography.bodySmall,
                color = hintColor(emphasized),
            )
        }
    }
}

@Composable
private fun hintColor(emphasized: Boolean): Color =
    if (emphasized) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.75f) else MaterialTheme.colorScheme.onSurfaceVariant

@Composable
private fun ImportingRow() {
    Row(
        modifier = Modifier.padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        Text(stringResource(R.string.home_importing), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun EmptyState() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            Icons.Filled.Movie,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(48.dp),
        )
        Text(stringResource(R.string.home_empty_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.home_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ProjectRow(
    project: ProjectSummary,
    now: Long,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Row(
            modifier = Modifier
                .clickable(role = Role.Button, onClick = onOpen)
                .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(52.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(12.dp)),
            ) {
                Icon(
                    imageVector = if (project.kind == ProjectKind.PHOTO) Icons.Filled.Photo else project.sport.icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    project.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    describe(project),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    DateUtils.getRelativeTimeSpanString(project.updatedAtEpochMs, now, DateUtils.MINUTE_IN_MILLIS).toString(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.action_more))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_rename)) },
                        onClick = {
                            menuOpen = false
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_delete)) },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun describe(project: ProjectSummary): String = when (project.kind) {
    ProjectKind.PHOTO -> stringResource(R.string.project_kind_photo)
    ProjectKind.VIDEO -> stringResource(
        R.string.project_summary_video,
        DurationFormat.formatUs(project.durationUs ?: 0),
        pluralStringResource(R.plurals.project_clip_count, project.clipCount ?: 0, project.clipCount ?: 0),
    )
}

@Composable
private fun RenameDialog(current: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.project_rename_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(ProjectNames.MAX_LENGTH) },
                label = { Text(stringResource(R.string.project_name_label)) },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name) },
                enabled = ProjectNames.clean(name) != null,
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
