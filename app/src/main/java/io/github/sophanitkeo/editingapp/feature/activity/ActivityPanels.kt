package io.github.sophanitkeo.editingapp.feature.activity

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Gif
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Update
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.activity.ActivitySync
import io.github.sophanitkeo.editingapp.core.activity.ActivityTrack
import io.github.sophanitkeo.editingapp.core.model.ActivityLink
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.RouteStyle
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.sports.DurationFormat
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.PanelFrame
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.ToolDivider
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.ToolRow

/** What the activity panels can ask for. Defaults do nothing, for previews and tests. */
class ActivityPanelActions(
    /** Video: stats that follow the activity as the footage plays. */
    val onAddLiveStats: () -> Unit = {},
    /** Photo: the activity's totals, on a card. */
    val onAddTotals: () -> Unit = {},
    /** Photo: the values when the photo was taken. */
    val onAddMomentStats: () -> Unit = {},
    val onAddRoute: (RouteStyle) -> Unit = {},
    /** Photo: the route with its totals under it, with no background. */
    val onAddRouteSticker: () -> Unit = {},
    /** Photo: saves the route drawing itself as an animated GIF. */
    val onSaveGif: () -> Unit = {},
    /** Asks what the watch's timer read at the playhead, or when the photo was taken. */
    val onSetTimer: () -> Unit = {},
    /** Moves all footage this many milliseconds later in the activity. */
    val onNudge: (Long) -> Unit = {},
    /** Takes a suggested offset for the footage's clock. */
    val onApplyOffset: (Long) -> Unit = {},
    val onResetSync: () -> Unit = {},
    /** Links another activity instead. */
    val onChange: () -> Unit = {},
    val onRemove: () -> Unit = {},
    val onDone: () -> Unit = {},
)

/** Steps for nudging the sync by hand. */
private const val NUDGE_MS = 1_000L

/**
 * The video's linked activity: overlays to add that show it, and how the footage lines up with it. The footage goes
 * by its recording time; a camera on another time zone gets a suggested offset, and the watch's timer at the playhead
 * sets it exactly.
 */
@Composable
fun VideoActivityPanel(
    project: VideoProject,
    track: ActivityTrack?,
    unreadable: Boolean,
    units: UnitSystem,
    playheadUs: () -> Long,
    actions: ActivityPanelActions,
    modifier: Modifier = Modifier,
) {
    val link = project.activity ?: return
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val overlapMs = remember(project.clips, link) { ActivitySync.overlapMs(project, link) }
    val suggestion = remember(project.clips, link) { ActivitySync.suggestOffsetMs(project, link) }
    val timer by remember(project, link, track) {
        derivedStateOf {
            val moment = ActivitySync.momentAt(project, link, playheadUs())
            if (moment == null || track == null || !track.covers(moment)) null else track.timerSecondsAt(moment)
        }
    }
    ActivityPanelFrame(tab, { tab = it }, actions, modifier) {
        if (unreadable) UnreadableNote(actions.onChange)
        Details(link, units)
        when (tab) {
            0 -> ToolRow {
                AddChip(Icons.Filled.Insights, R.string.activity_add_live_stats, actions.onAddLiveStats)
                AddChip(Icons.Filled.Map, R.string.activity_add_route, { actions.onAddRoute(RouteStyle.MAP) }, link.hasRoute)
                AddChip(Icons.Filled.Landscape, R.string.activity_add_elevation, { actions.onAddRoute(RouteStyle.ELEVATION) }, link.hasElevation)
            }
            else -> Column {
                Status(
                    if (overlapMs > 0) {
                        stringResource(R.string.activity_sync_overlap, DurationFormat.formatSeconds(overlapMs / 1000.0))
                    } else {
                        stringResource(R.string.activity_sync_none)
                    },
                    warning = overlapMs <= 0,
                )
                ToolRow {
                    suggestion?.let { SuggestionChip(it, actions.onApplyOffset) }
                    AddChip(Icons.Filled.Timer, R.string.activity_sync_set_timer, actions.onSetTimer, enabled = track != null)
                    ToolDivider()
                    NudgeChip(R.string.activity_sync_earlier) { actions.onNudge(-NUDGE_MS) }
                    NudgeChip(R.string.activity_sync_later) { actions.onNudge(NUDGE_MS) }
                    if (link.syncedByHand) AddChip(Icons.Filled.Restore, R.string.activity_sync_reset, actions.onResetSync)
                }
                Status(
                    timer?.let { stringResource(R.string.activity_sync_timer_here, DurationFormat.formatSeconds(it)) }
                        ?: stringResource(R.string.activity_sync_timer_unknown),
                )
            }
        }
    }
}

/**
 * The photo's linked activity: stats and route stickers to add, and when in the activity the photo was taken. The
 * photo goes by the time the camera wrote in it; the watch's timer when it was taken sets it exactly.
 */
@Composable
fun PhotoActivityPanel(
    project: PhotoProject,
    track: ActivityTrack?,
    unreadable: Boolean,
    units: UnitSystem,
    actions: ActivityPanelActions,
    modifier: Modifier = Modifier,
) {
    val link = project.activity ?: return
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val moment = remember(project.sourceUri, project.takenAtEpochMs, link) { ActivitySync.photoMoment(project, link) }
    val during = moment != null && link.covers(moment)
    val suggestion = remember(project.sourceUri, project.takenAtEpochMs, link) { ActivitySync.suggestPhotoOffsetMs(project, link) }
    ActivityPanelFrame(tab, { tab = it }, actions, modifier) {
        if (unreadable) UnreadableNote(actions.onChange)
        Details(link, units)
        when (tab) {
            0 -> ToolRow {
                AddChip(Icons.Filled.Route, R.string.activity_add_route_sticker, actions.onAddRouteSticker, link.hasRoute)
                AddChip(Icons.Filled.Insights, R.string.activity_add_totals, actions.onAddTotals)
                AddChip(Icons.Filled.Timer, R.string.activity_add_moment, actions.onAddMomentStats, enabled = during && track != null)
                AddChip(Icons.Filled.Map, R.string.activity_add_route, { actions.onAddRoute(RouteStyle.MAP) }, link.hasRoute)
                AddChip(Icons.Filled.Landscape, R.string.activity_add_elevation, { actions.onAddRoute(RouteStyle.ELEVATION) }, link.hasElevation)
                ToolDivider()
                AddChip(Icons.Filled.Gif, R.string.activity_save_gif, actions.onSaveGif, link.hasRoute)
            }
            else -> Column {
                val timer = if (moment != null && during && track != null) track.timerSecondsAt(moment) else null
                Status(
                    when {
                        timer != null -> stringResource(R.string.activity_photo_taken_at, DurationFormat.formatSeconds(timer))
                        moment == null -> stringResource(R.string.activity_photo_time_unknown)
                        else -> stringResource(R.string.activity_photo_outside)
                    },
                    warning = !during,
                )
                ToolRow {
                    suggestion?.let { SuggestionChip(it, actions.onApplyOffset) }
                    AddChip(Icons.Filled.Timer, R.string.activity_photo_set_timer, actions.onSetTimer, enabled = track != null)
                    if (link.syncedByHand) AddChip(Icons.Filled.Restore, R.string.activity_sync_reset, actions.onResetSync)
                }
            }
        }
    }
}

/** Whether the footage was lined up by hand, rather than by recording time alone. */
private val ActivityLink.syncedByHand: Boolean get() = offsetMs != 0L || anchorsMs.isNotEmpty()

@Composable
private fun ActivityPanelFrame(
    tab: Int,
    onTab: (Int) -> Unit,
    actions: ActivityPanelActions,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    PanelFrame(
        tabs = listOf(R.string.panel_tab_add, R.string.panel_tab_sync),
        tab = tab,
        onTab = onTab,
        onDone = actions.onDone,
        modifier = modifier,
        actions = {
            IconButton(onClick = actions.onChange) {
                Icon(Icons.Filled.SwapHoriz, contentDescription = stringResource(R.string.activity_change))
            }
            IconButton(onClick = actions.onRemove) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.activity_remove))
            }
        },
    ) {
        Column { content() }
    }
}

@Composable
private fun Details(link: ActivityLink, units: UnitSystem) {
    Text(
        linkedActivityDetails(link, units),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp),
    )
}

@Composable
private fun Status(text: String, warning: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
        color = if (warning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun AddChip(icon: ImageVector, @StringRes label: Int, onClick: () -> Unit, enabled: Boolean = true) {
    AssistChip(
        onClick = onClick,
        label = { Text(stringResource(label)) },
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
        enabled = enabled,
    )
}

@Composable
private fun NudgeChip(@StringRes label: Int, onClick: () -> Unit) {
    AssistChip(onClick = onClick, label = { Text(stringResource(label)) })
}

/** A one-tap fix for footage filmed with the camera on another time zone. */
@Composable
private fun SuggestionChip(offsetMs: Long, onApply: (Long) -> Unit) {
    AssistChip(
        onClick = { onApply(offsetMs) },
        label = { Text(stringResource(R.string.activity_sync_suggestion, ActivityTexts.offsetText(offsetMs))) },
        leadingIcon = { Icon(Icons.Filled.Update, contentDescription = null, modifier = Modifier.size(18.dp)) },
    )
}

/** The activity's file can't be read any more: a way to link it again. */
@Composable
private fun UnreadableNote(onLink: () -> Unit) {
    Row(
        Modifier
            .padding(start = 16.dp, end = 16.dp, bottom = 6.dp)
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(12.dp))
            .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.LinkOff, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
        Text(
            stringResource(R.string.activity_unreadable),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
        )
        TextButton(onClick = onLink) {
            Text(stringResource(R.string.activity_link_again), color = MaterialTheme.colorScheme.onErrorContainer)
        }
    }
}
