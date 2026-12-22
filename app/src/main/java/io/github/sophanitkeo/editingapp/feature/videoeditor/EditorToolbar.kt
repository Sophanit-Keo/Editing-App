package io.github.sophanitkeo.editingapp.feature.videoeditor

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PhotoFilter
import androidx.compose.material.icons.filled.PictureInPicture
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Scoreboard
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.TransitionIcon
import kotlin.math.floor

/**
 * What the tool bar can do. Tools for the selected clip appear only while a clip is selected; tools that add
 * overlays, only while none is.
 */
class EditorTools(
    val onAdd: () -> Unit = {},
    /** Picks a video or photo to show over the video, picture-in-picture. */
    val onLayer: () -> Unit = {},
    val onSplit: () -> Unit = {},
    val onReplay: () -> Unit = {},
    val onFreeze: () -> Unit = {},
    val onSpeed: () -> Unit = {},
    /** Zooms and moves the selected clip's picture. */
    val onFraming: () -> Unit = {},
    val onVolume: () -> Unit = {},
    val onDuplicate: () -> Unit = {},
    val onDelete: () -> Unit = {},
    /** Picks the file again for the selected clip, whose file is missing. */
    val onRelink: () -> Unit = {},
    val onDeselect: () -> Unit = {},
    val onText: () -> Unit = {},
    val onScore: () -> Unit = {},
    val onStats: () -> Unit = {},
    /** The linked watch activity, or the sheet to link one. */
    val onWatch: () -> Unit = {},
    val onClock: () -> Unit = {},
    val onStickers: () -> Unit = {},
    val onMusic: () -> Unit = {},
    /** Records a voice-over from the playhead. */
    val onVoice: () -> Unit = {},
    val onLook: () -> Unit = {},
    val onCanvas: () -> Unit = {},
    /** Opens the transition from the selected clip into the next one. */
    val onTransition: () -> Unit = {},
)

/** One tool on the tool bar. */
private class Tool(val icon: ImageVector, @StringRes val label: Int, val onClick: () -> Unit, val enabled: Boolean)

/**
 * The tools in two rows, so most show at once: what goes into the video on top, cutting and the sport's own tools below.
 * With a clip selected, that clip's tools.
 */
@Composable
fun EditorToolbar(
    state: VideoEditorUiState,
    tools: EditorTools,
    modifier: Modifier = Modifier,
) {
    val enabled = !state.busy
    val selected = state.selectedClip
    if (selected == null) {
        ToolRows(
            top = listOf(
                Tool(Icons.Filled.AddPhotoAlternate, R.string.tool_add, tools.onAdd, enabled),
                Tool(Icons.Filled.TextFields, R.string.tool_text, tools.onText, enabled),
                Tool(Icons.Filled.MusicNote, R.string.tool_music, tools.onMusic, enabled),
                Tool(Icons.Filled.Mic, R.string.tool_voice, tools.onVoice, enabled),
                Tool(Icons.Filled.PictureInPicture, R.string.tool_layer, tools.onLayer, enabled),
                Tool(Icons.Filled.EmojiEvents, R.string.tool_stickers, tools.onStickers, enabled),
                Tool(Icons.Filled.PhotoFilter, R.string.tool_look, tools.onLook, enabled),
                Tool(Icons.Filled.AspectRatio, R.string.tool_canvas, tools.onCanvas, enabled),
            ),
            bottom = listOf(
                Tool(Icons.Filled.ContentCut, R.string.tool_split, tools.onSplit, enabled),
                Tool(Icons.Filled.Replay, R.string.tool_replay, tools.onReplay, enabled),
                Tool(Icons.Filled.AcUnit, R.string.tool_freeze, tools.onFreeze, enabled),
                Tool(Icons.Filled.Scoreboard, R.string.tool_score, tools.onScore, enabled),
                Tool(Icons.Filled.Insights, R.string.tool_stats, tools.onStats, enabled),
                Tool(Icons.Filled.Timer, R.string.tool_clock, tools.onClock, enabled),
                Tool(Icons.Filled.Watch, R.string.tool_watch, tools.onWatch, enabled),
            ),
            modifier = modifier,
        )
    } else {
        val isVideo = !selected.isImage
        val missing = state.isMissing(selected)
        ToolRows(
            top = listOf(
                Tool(Icons.Filled.KeyboardArrowDown, R.string.tool_close, tools.onDeselect, enabled = true),
                Tool(Icons.Filled.ContentCut, R.string.tool_split, tools.onSplit, enabled),
                Tool(Icons.Filled.Speed, R.string.tool_speed, tools.onSpeed, enabled && isVideo),
                Tool(Icons.Filled.ZoomIn, R.string.tool_zoom, tools.onFraming, enabled),
                Tool(Icons.AutoMirrored.Filled.VolumeUp, R.string.tool_volume, tools.onVolume, enabled && isVideo),
                Tool(Icons.Filled.PhotoFilter, R.string.tool_look, tools.onLook, enabled),
            ),
            bottom = listOfNotNull(
                if (missing) Tool(Icons.Filled.Link, R.string.tool_relink, tools.onRelink, enabled) else null,
                // The last clip ends the video: there's no cut after it.
                Tool(TransitionIcon, R.string.tool_transition, tools.onTransition, enabled && state.canTransitionSelected),
                Tool(Icons.Filled.Replay, R.string.tool_replay, tools.onReplay, enabled),
                // A freeze frame is taken from the footage, which a missing file doesn't have.
                Tool(Icons.Filled.AcUnit, R.string.tool_freeze, tools.onFreeze, enabled && !missing),
                Tool(Icons.Filled.ContentCopy, R.string.tool_duplicate, tools.onDuplicate, enabled),
                Tool(Icons.Filled.Delete, R.string.tool_delete, tools.onDelete, enabled && state.canDeleteSelected),
            ),
            modifier = modifier,
        )
    }
}

/**
 * Two rows of tools in columns of one width. They share the room when that leaves each tool enough; otherwise they
 * scroll sideways together, with a tool cut in half at the edge to show there are more.
 */
@Composable
private fun ToolRows(top: List<Tool>, bottom: List<Tool>, modifier: Modifier = Modifier) {
    // Larger text needs wider tools.
    val narrowest = with(LocalDensity.current) { NarrowestTool.value.sp.toDp() }.coerceAtLeast(NarrowestTool)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = toolWidth(maxWidth - ToolRowsPadding * 2, maxOf(top.size, bottom.size), narrowest, WidestTool)
        Column(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = ToolRowsPadding, vertical = 4.dp)) {
            listOf(top, bottom).forEach { row ->
                Row {
                    row.forEach { tool ->
                        ToolButton(tool.icon, tool.label, tool.onClick, tool.enabled, Modifier.width(width), CloseToolPadding)
                    }
                }
            }
        }
    }
}

private val ToolRowsPadding = 8.dp

/** Room for the longest names, "Transition" and "Duplicate". */
private val NarrowestTool = 56.dp
private val WidestTool = 80.dp

/** Close enough that two rows of tools are as tall as a panel with one: see [ToolsMinHeight]. */
private val CloseToolPadding = PaddingValues(horizontal = 2.dp, vertical = 6.dp)

/**
 * How wide each of [columns] tools side by side is, with [available] room: an equal share of it, if that's at least
 * [narrowest], and at most [widest]. With more columns than that, as many as fit and half of the next one share the
 * room.
 */
internal fun toolWidth(available: Dp, columns: Int, narrowest: Dp, widest: Dp): Dp {
    val share = available / columns
    if (share >= narrowest) return minOf(share, widest)
    val whole = floor(available / narrowest - 0.5f).coerceAtLeast(1f)
    return available / (whole + 0.5f)
}

/** A tool: its icon over its name, at least 64 dp wide unless [modifier] gives it a width. */
@Composable
internal fun ToolButton(
    icon: ImageVector,
    @StringRes label: Int,
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
) {
    val color = MaterialTheme.colorScheme.onSurface.let { if (enabled) it else it.copy(alpha = 0.38f) }
    Column(
        modifier
            .defaultMinSize(minWidth = 64.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(padding),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = color)
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(label),
            style = MaterialTheme.typography.labelSmall,
            color = color,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
