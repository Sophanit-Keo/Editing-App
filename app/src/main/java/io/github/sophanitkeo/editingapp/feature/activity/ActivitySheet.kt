package io.github.sophanitkeo.editingapp.feature.activity

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.sports.DurationFormat
import io.github.sophanitkeo.editingapp.core.sports.StatParser
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.TextInputDialog
import io.github.sophanitkeo.editingapp.garmin.GarminActivity
import io.github.sophanitkeo.editingapp.garmin.GarminClient
import io.github.sophanitkeo.editingapp.ui.icon
import io.github.sophanitkeo.editingapp.ui.label
import kotlin.math.roundToLong

/** What the activity sheet can ask for. Defaults do nothing, for previews and tests. */
class ActivitySheetActions(
    /** Opens the dialog that takes a Garmin key. */
    val onConnect: () -> Unit = {},
    val onFootageDaysOnly: (Boolean) -> Unit = {},
    val onPick: (GarminActivity) -> Unit = {},
    val onLoadMore: () -> Unit = {},
    val onRetry: () -> Unit = {},
    /** Opens the system's file picker for an activity file. */
    val onOpenFile: () -> Unit = {},
)

/**
 * Links a watch activity: picked from Garmin Connect, newest first and narrowed to the footage's days when they're
 * known, with the activities going on while it was filmed marked; or opened from a file.
 */
@Composable
fun ActivitySheetContent(
    state: ActivitySheetState,
    units: UnitSystem,
    actions: ActivitySheetActions,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.activity_sheet_title), style = MaterialTheme.typography.titleLarge)
                Text(
                    stringResource(R.string.activity_sheet_explain),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        state.problem?.let { problem ->
            item { ProblemNote(stringResource(ActivityTexts.linkProblemRes(problem))) }
        }
        item { SectionTitle(stringResource(R.string.activity_sheet_garmin)) }
        if (!state.connected) {
            item { ConnectPrompt(actions.onConnect) }
        } else {
            if (state.footageDays != null) {
                item {
                    Row(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = state.onFootageDays,
                            onClick = { actions.onFootageDaysOnly(true) },
                            label = { Text(stringResource(R.string.activity_sheet_footage_days)) },
                            enabled = !state.busy,
                        )
                        FilterChip(
                            selected = !state.onFootageDays,
                            onClick = { actions.onFootageDaysOnly(false) },
                            label = { Text(stringResource(R.string.activity_sheet_all)) },
                            enabled = !state.busy,
                        )
                    }
                }
            }
            items(state.list.activities, key = { it.id }) { activity ->
                ActivityRow(
                    activity = activity,
                    units = units,
                    matching = activity.id in state.matching,
                    linking = state.linking == activity.id,
                    enabled = !state.busy,
                    onClick = { actions.onPick(activity) },
                )
            }
            item { ListFooter(state, actions) }
        }
        item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
        item {
            Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = actions.onOpenFile, enabled = !state.busy) {
                    if (state.linking == ActivitySheetState.FILE) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.activity_sheet_open_file))
                }
                Text(
                    stringResource(R.string.activity_sheet_file_explain),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 8.dp),
    )
}

@Composable
private fun ConnectPrompt(onConnect: () -> Unit) {
    Column(
        Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Watch, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.activity_sheet_connect_explain), style = MaterialTheme.typography.bodyMedium)
        }
        Button(onClick = onConnect, modifier = Modifier.align(Alignment.End)) {
            Text(stringResource(R.string.garmin_connect))
        }
    }
}

@Composable
private fun ActivityRow(
    activity: GarminActivity,
    units: UnitSystem,
    matching: Boolean,
    linking: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val sport = activity.sport
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(sport.icon, contentDescription = stringResource(sport.label), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                activity.name.ifBlank { stringResource(sport.label) },
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                garminActivityDetails(activity, units),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (linking || matching) Spacer(Modifier.width(12.dp))
        when {
            linking -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp)
            matching -> MatchLabel()
        }
    }
}

/** Marks an activity that was going on while the footage was filmed. */
@Composable
private fun MatchLabel() {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(8.dp)) {
        Text(
            stringResource(R.string.activity_sheet_matches),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

/** Under the list: loading, why it failed, that it's empty, or a way to see more. */
@Composable
private fun ListFooter(state: ActivitySheetState, actions: ActivitySheetActions) {
    val list = state.list
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            list.loading -> CircularProgressIndicator(Modifier.size(32.dp), strokeWidth = 3.dp)
            list.problem != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                ProblemNote(stringResource(ActivityTexts.garminProblemRes(list.problem)))
                TextButton(onClick = actions.onRetry) { Text(stringResource(R.string.action_try_again)) }
            }
            list.activities.isEmpty() && list.complete -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    stringResource(if (state.filtered) R.string.activity_sheet_none_on_days else R.string.activity_sheet_none),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.filtered) {
                    TextButton(onClick = { actions.onFootageDaysOnly(false) }) {
                        Text(stringResource(R.string.activity_sheet_show_all))
                    }
                }
            }
            !list.complete -> TextButton(onClick = actions.onLoadMore, enabled = !state.busy) {
                Text(stringResource(R.string.activity_sheet_more))
            }
            else -> Spacer(Modifier.height(0.dp))
        }
    }
}

/** A problem in words people can act on. */
@Composable
private fun ProblemNote(text: String) {
    Row(
        Modifier
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(12.dp))
            .padding(12.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
    }
}

/** What can be opened as an activity file: FIT files have no type of their own, so any file can be picked. */
private val ACTIVITY_FILE_TYPES = arrayOf("*/*")

/**
 * The activity sheet of an editor, while [picker] has it open, with what it opens: the dialog that takes a Garmin
 * key, Garmin's page that makes one, and the system's file picker.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivitySheetHost(
    picker: ActivityPicker?,
    units: UnitSystem,
    onPickGarmin: (GarminActivity) -> Unit,
    onPickFile: (Uri) -> Unit,
) {
    if (picker == null) return
    val state by picker.state.collectAsStateWithLifecycle()
    var enteringKey by rememberSaveable { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(onPickFile)
    }
    // Once the key is in, the dialog has done its job.
    LaunchedEffect(state.connected) { if (state.connected) enteringKey = false }
    if (state.open) {
        ModalBottomSheet(onDismissRequest = picker::close) {
            ActivitySheetContent(
                state = state,
                units = units,
                actions = ActivitySheetActions(
                    onConnect = { enteringKey = true },
                    onFootageDaysOnly = picker::showFootageDaysOnly,
                    onPick = onPickGarmin,
                    onLoadMore = picker::loadMore,
                    onRetry = picker::reload,
                    onOpenFile = { openFile.launch(ACTIVITY_FILE_TYPES) },
                ),
            )
        }
    }
    if (enteringKey) {
        GarminKeyDialog(
            state = state.key,
            onConnect = picker::connect,
            onOpenKeyPage = { openKeyPage(uriHandler, context) },
            onDismiss = {
                enteringKey = false
                picker.clearKeyProblem()
            },
        )
    }
}

/** Opens Garmin Connect's page for personal API keys in the browser. */
fun openKeyPage(uriHandler: UriHandler, context: Context) {
    try {
        uriHandler.openUri(GarminClient.KEY_PAGE_URL)
    } catch (e: IllegalArgumentException) {
        // No browser to open it in.
        Toast.makeText(context, R.string.garmin_key_page_failed, Toast.LENGTH_LONG).show()
    }
}

/**
 * Asks what the watch's timer read at this moment, such as "12:34", to line the footage up with the activity
 * exactly. [initialMs] is what it reads as things stand, if known.
 */
@Composable
fun ActivityTimerDialog(@StringRes title: Int, initialMs: Long?, onConfirm: (timerMs: Long) -> Unit, onDismiss: () -> Unit) {
    TextInputDialog(
        title = title,
        initial = initialMs?.let { DurationFormat.formatSeconds(it / 1000.0) }.orEmpty(),
        confirm = R.string.action_save,
        onConfirm = { text ->
            StatParser.parseDuration(text)?.let { seconds -> onConfirm((seconds * 1000).roundToLong()) }
        },
        onDismiss = onDismiss,
        hint = R.string.activity_timer_hint,
        selectAll = true,
        check = { StatParser.parseDuration(it) != null },
    )
}
