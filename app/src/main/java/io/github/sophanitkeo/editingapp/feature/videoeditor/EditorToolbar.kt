package io.github.sophanitkeo.editingapp.feature.videoeditor

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.TransitionIcon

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

@Composable
fun EditorToolbar(
    state: VideoEditorUiState,
    tools: EditorTools,
    modifier: Modifier = Modifier,
) {
    val enabled = !state.busy
    val selected = state.selectedClip
    Row(
        modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (selected == null) {
            ToolButton(Icons.Filled.AddPhotoAlternate, R.string.tool_add, tools.onAdd, enabled)
            ToolButton(Icons.Filled.PictureInPicture, R.string.tool_layer, tools.onLayer, enabled)
            ToolButton(Icons.Filled.MusicNote, R.string.tool_music, tools.onMusic, enabled)
            ToolButton(Icons.Filled.Mic, R.string.tool_voice, tools.onVoice, enabled)
            ToolButton(Icons.Filled.TextFields, R.string.tool_text, tools.onText, enabled)
            ToolButton(Icons.Filled.Scoreboard, R.string.tool_score, tools.onScore, enabled)
            ToolButton(Icons.Filled.Insights, R.string.tool_stats, tools.onStats, enabled)
            ToolButton(Icons.Filled.Watch, R.string.tool_watch, tools.onWatch, enabled)
            ToolButton(Icons.Filled.Timer, R.string.tool_clock, tools.onClock, enabled)
            ToolButton(Icons.Filled.EmojiEvents, R.string.tool_stickers, tools.onStickers, enabled)
            ToolButton(Icons.Filled.PhotoFilter, R.string.tool_look, tools.onLook, enabled)
            ToolButton(Icons.Filled.AspectRatio, R.string.tool_canvas, tools.onCanvas, enabled)
            ToolButton(Icons.Filled.ContentCut, R.string.tool_split, tools.onSplit, enabled)
            ToolButton(Icons.Filled.Replay, R.string.tool_replay, tools.onReplay, enabled)
            ToolButton(Icons.Filled.AcUnit, R.string.tool_freeze, tools.onFreeze, enabled)
        } else {
            val isVideo = !selected.isImage
            val missing = state.isMissing(selected)
            ToolButton(Icons.Filled.KeyboardArrowDown, R.string.tool_close, tools.onDeselect, enabled = true)
            if (missing) ToolButton(Icons.Filled.Link, R.string.tool_relink, tools.onRelink, enabled)
            ToolButton(Icons.Filled.ContentCut, R.string.tool_split, tools.onSplit, enabled)
            ToolButton(Icons.Filled.Speed, R.string.tool_speed, tools.onSpeed, enabled && isVideo)
            ToolButton(Icons.Filled.ZoomIn, R.string.tool_zoom, tools.onFraming, enabled)
            ToolButton(Icons.AutoMirrored.Filled.VolumeUp, R.string.tool_volume, tools.onVolume, enabled && isVideo)
            ToolButton(Icons.Filled.PhotoFilter, R.string.tool_look, tools.onLook, enabled)
            // The last clip ends the video: there's no cut after it.
            ToolButton(TransitionIcon, R.string.tool_transition, tools.onTransition, enabled && state.canTransitionSelected)
            ToolButton(Icons.Filled.Replay, R.string.tool_replay, tools.onReplay, enabled)
            // A freeze frame is taken from the footage, which a missing file doesn't have.
            ToolButton(Icons.Filled.AcUnit, R.string.tool_freeze, tools.onFreeze, enabled && !missing)
            ToolButton(Icons.Filled.ContentCopy, R.string.tool_duplicate, tools.onDuplicate, enabled)
            ToolButton(Icons.Filled.Delete, R.string.tool_delete, tools.onDelete, enabled && state.canDeleteSelected)
        }
    }
}

/** A tool: its icon over its name. */
@Composable
internal fun ToolButton(icon: ImageVector, @StringRes label: Int, onClick: () -> Unit, enabled: Boolean) {
    val color = MaterialTheme.colorScheme.onSurface.let { if (enabled) it else it.copy(alpha = 0.38f) }
    Column(
        Modifier
            .widthIn(min = 64.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = color)
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(label),
            style = MaterialTheme.typography.labelSmall,
            color = color,
            textAlign = TextAlign.Center,
        )
    }
}
