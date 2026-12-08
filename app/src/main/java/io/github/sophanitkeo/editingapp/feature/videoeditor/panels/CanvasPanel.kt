package io.github.sophanitkeo.editingapp.feature.videoeditor.panels

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.AspectRatio
import io.github.sophanitkeo.editingapp.core.model.CanvasSpec
import io.github.sophanitkeo.editingapp.core.model.FitMode

/** What the canvas panel can ask for. Defaults do nothing, for previews and tests. */
class CanvasPanelActions(
    /** A new canvas: one undo step. */
    val onCanvas: (CanvasSpec) -> Unit = {},
    val onDone: () -> Unit = {},
)

/** The frame of the whole video: its shape, how pictures fit in it, and the color around them. */
@Composable
fun CanvasPanel(canvas: CanvasSpec, actions: CanvasPanelActions, modifier: Modifier = Modifier) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    PanelFrame(
        tabs = listOf(R.string.panel_tab_ratio, R.string.panel_tab_background),
        tab = tab,
        onTab = { tab = it },
        onDone = actions.onDone,
        modifier = modifier,
    ) {
        when (tab) {
            0 -> Column {
                ToolRow {
                    AspectRatio.entries.forEach { aspect ->
                        RatioChoice(aspect, selected = aspect == canvas.aspect) { actions.onCanvas(canvas.copy(aspect = aspect)) }
                    }
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(ToolSpacing),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChoiceChip(canvas.fit == FitMode.FIT, R.string.canvas_fit) { actions.onCanvas(canvas.copy(fit = FitMode.FIT)) }
                    ChoiceChip(canvas.fit == FitMode.FILL, R.string.canvas_fill) { actions.onCanvas(canvas.copy(fit = FitMode.FILL)) }
                    Text(
                        stringResource(if (canvas.fit == FitMode.FIT) R.string.canvas_fit_hint else R.string.canvas_fill_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            else -> Column {
                ToolRow {
                    ColorSwatches(selected = canvas.background, onPick = { actions.onCanvas(canvas.copy(background = it)) })
                }
                Text(
                    stringResource(
                        if (canvas.fit == FitMode.FIT) R.string.canvas_background_hint else R.string.canvas_background_fill_hint,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
                )
            }
        }
    }
}

/** A canvas shape: a small frame of that shape, its ratio and where it's used. */
@Composable
private fun RatioChoice(aspect: AspectRatio, selected: Boolean, onClick: () -> Unit) {
    val color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    val frame = RoundedCornerShape(3.dp)
    val longSide = 26.dp
    Column(
        Modifier
            .width(76.dp)
            .clip(RoundedCornerShape(8.dp))
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(longSide + 4.dp), contentAlignment = Alignment.Center) {
            val ratio = aspect.value
            Box(
                Modifier
                    .size(if (ratio >= 1f) longSide else longSide * ratio, if (ratio >= 1f) longSide / ratio else longSide)
                    .background(if (selected) color.copy(alpha = 0.25f) else Color.Transparent, frame)
                    .border(2.dp, color, frame),
            )
        }
        Spacer(Modifier.height(2.dp))
        Text("${aspect.width}:${aspect.height}", style = MaterialTheme.typography.labelLarge, color = color)
        Text(
            stringResource(hintRes(aspect)),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@StringRes
private fun hintRes(aspect: AspectRatio): Int = when (aspect) {
    AspectRatio.RATIO_9_16 -> R.string.canvas_ratio_9_16_hint
    AspectRatio.RATIO_4_5 -> R.string.canvas_ratio_4_5_hint
    AspectRatio.RATIO_1_1 -> R.string.canvas_ratio_1_1_hint
    AspectRatio.RATIO_16_9 -> R.string.canvas_ratio_16_9_hint
}
