package io.github.sophanitkeo.editingapp.feature.videoeditor.panels

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.template.TextFade
import io.github.sophanitkeo.editingapp.ui.theme.toColor

/** Colors offered for overlays and backgrounds, with their names for screen readers. */
object OverlayPalette {
    val RED: Rgba = Rgba.rgb(0xE5, 0x39, 0x35)
    val YELLOW: Rgba = Rgba.rgb(0xFF, 0xD6, 0x00)
    val GREEN: Rgba = Rgba.rgb(0x00, 0xC8, 0x53)
    val PURPLE: Rgba = Rgba.rgb(0x8E, 0x5C, 0xFF)
    val PINK: Rgba = Rgba.rgb(0xFF, 0x40, 0x81)

    /** Two colors a text can fade between, from top to bottom. */
    val fades: List<Pair<TextFade, Int>> = listOf(
        TextFade.GOLD to R.string.color_fade_gold,
        TextFade.SILVER to R.string.color_fade_silver,
        TextFade.FIRE to R.string.color_fade_fire,
        TextFade.SUNSET to R.string.color_fade_sunset,
        TextFade.ICE to R.string.color_fade_ice,
        TextFade.OCEAN to R.string.color_fade_ocean,
        TextFade.LIME to R.string.color_fade_lime,
        TextFade.VIOLET to R.string.color_fade_violet,
    )

    val colors: List<Pair<Rgba, Int>> = listOf(
        Rgba.WHITE to R.string.color_white,
        Rgba.BLACK to R.string.color_black,
        Rgba.VOLT to R.string.color_volt,
        Rgba.SIGNAL_ORANGE to R.string.color_orange,
        Rgba.COURT_BLUE to R.string.color_blue,
        RED to R.string.color_red,
        YELLOW to R.string.color_yellow,
        GREEN to R.string.color_green,
        PURPLE to R.string.color_purple,
        PINK to R.string.color_pink,
    )
}

/**
 * The frame of the editor's panels: tabs, actions and Done on top, the chosen tab's tools below. The tools mostly
 * sit in one row that scrolls sideways, so the panel stays short and the preview stays big.
 */
@Composable
internal fun PanelFrame(
    @StringRes tabs: List<Int>,
    tab: Int,
    onTab: (Int) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable () -> Unit,
) {
    Column(modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                tabs.forEachIndexed { index, label -> PanelTab(stringResource(label), index == tab) { onTab(index) } }
            }
            actions()
            IconButton(onClick = onDone) {
                Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.action_done))
            }
        }
        Box(Modifier.fillMaxWidth().heightIn(min = 64.dp), contentAlignment = Alignment.CenterStart) { content() }
    }
}

/**
 * A tab that every overlay panel shows, most of them after their own: what all overlays have in common there, such as
 * how they move on a video. Its [key] says which overlay it's for: another overlay's panel opens on its own first tab.
 */
internal class SharedTab(@StringRes val label: Int, val key: Any, val content: @Composable () -> Unit)

/** The [SharedTab] overlay panels show, if any. */
internal val LocalSharedTab = compositionLocalOf<SharedTab?> { null }

/** Makes a copy of the overlay whose panel is open. Null where it can't have one: there's no button for it then. */
internal val LocalOverlayCopy = compositionLocalOf<(() -> Unit)?> { null }

/**
 * The frame of an overlay's panel: [PanelFrame] with Duplicate, as [LocalOverlayCopy] has it, and Delete, and the
 * [LocalSharedTab] after [sharedAfter] of the panel's own tabs. [tab] and [onTab] count only its own.
 */
@Composable
internal fun OverlayPanelFrame(
    @StringRes tabs: List<Int>,
    tab: Int,
    onTab: (Int) -> Unit,
    onDelete: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    sharedAfter: Int = tabs.size,
    content: @Composable () -> Unit,
) {
    val shared = LocalSharedTab.current
    var sharedOpen by rememberSaveable(shared?.key) { mutableStateOf(false) }
    PanelFrame(
        tabs = if (shared == null) tabs else tabs.take(sharedAfter) + shared.label + tabs.drop(sharedAfter),
        tab = when {
            shared == null -> tab
            sharedOpen -> sharedAfter
            else -> if (tab < sharedAfter) tab else tab + 1
        },
        onTab = { index ->
            sharedOpen = shared != null && index == sharedAfter
            if (!sharedOpen) onTab(if (shared != null && index > sharedAfter) index - 1 else index)
        },
        onDone = onDone,
        modifier = modifier,
        actions = {
            LocalOverlayCopy.current?.let { copy ->
                IconButton(onClick = copy) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = stringResource(R.string.action_duplicate_overlay))
                }
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.action_delete_overlay))
            }
        },
        content = { if (shared != null && sharedOpen) shared.content() else content() },
    )
}

@Composable
private fun PanelTab(label: String, selected: Boolean, onClick: () -> Unit) {
    val color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, style = MaterialTheme.typography.titleSmall, color = color)
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier
                .width(20.dp)
                .height(2.dp)
                .background(if (selected) color else Color.Transparent, RoundedCornerShape(1.dp)),
        )
    }
}

/**
 * A slider for a value that lives elsewhere (the project). It follows the finger while dragged and the [value]
 * otherwise, for example after a preset or an undo.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ValueSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
) {
    val state = remember(valueRange) { SliderState(value = value, trackRange = valueRange) }
    SideEffect {
        if (!state.isDragging && state.value != value) state.value = value
    }
    Slider(
        state = state,
        onValueChange = {
            state.value = it
            onValueChange(it)
        },
        onValueChangeFinished = onValueChangeFinished,
        enabled = enabled,
        colors = SliderDefaults.colors(inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = modifier,
    )
}

/** A row with a label, a slider and the value as text: one setting of a panel. */
@Composable
internal fun LabeledSlider(
    label: String,
    value: Float,
    valueText: String,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    enabled: Boolean = true,
) {
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.width(84.dp),
        )
        ValueSlider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            enabled = enabled,
            valueRange = valueRange,
            modifier = Modifier.weight(1f),
        )
        Text(
            valueText,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.width(56.dp),
        )
    }
}

/** Space between the tools of a [ToolRow]. */
internal val ToolSpacing = 8.dp

/** A row of tools that scrolls sideways. */
@Composable
internal fun ToolRow(
    modifier: Modifier = Modifier,
    state: ScrollState = rememberScrollState(),
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier
            .fillMaxWidth()
            .horizontalScroll(state)
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(ToolSpacing),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** A choice among a few, or an on/off setting: filled with the accent when on. */
@Composable
internal fun ChoiceChip(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        enabled = enabled,
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
        ),
        modifier = modifier,
    )
}

@Composable
internal fun ChoiceChip(selected: Boolean, @StringRes label: Int, onClick: () -> Unit) =
    ChoiceChip(selected, stringResource(label), onClick)

/** A short vertical line between groups of tools. */
@Composable
internal fun ToolDivider() {
    VerticalDivider(Modifier.height(24.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

/** A small label in front of a group of tools. */
@Composable
internal fun GroupLabel(@StringRes label: Int) {
    Text(
        stringResource(label),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Round color swatches; the chosen one, if any, has a ring and a check mark. */
@Composable
internal fun ColorSwatches(
    selected: Rgba?,
    onPick: (Rgba) -> Unit,
    colors: List<Pair<Rgba, Int>> = OverlayPalette.colors,
) {
    colors.forEach { (rgba, name) ->
        val isSelected = selected != null && rgba.argb or ALPHA == selected.argb or ALPHA
        Swatch(SolidColor(rgba.toColor()), name, isSelected, dark = !rgba.isLight) { onPick(rgba) }
    }
}

/** Swatches of the two colors a text can fade between, from top to bottom. */
@Composable
internal fun FadeSwatches(
    selected: TextFade?,
    onPick: (TextFade) -> Unit,
    fades: List<Pair<TextFade, Int>> = OverlayPalette.fades,
) {
    fades.forEach { (fade, name) ->
        val brush = remember(fade) { Brush.verticalGradient(0.2f to fade.top.toColor(), 0.8f to fade.bottom.toColor()) }
        Swatch(brush, name, isSelected = fade == selected, dark = false) { onPick(fade) }
    }
}

@Composable
private fun Swatch(fill: Brush, @StringRes name: Int, isSelected: Boolean, dark: Boolean, onClick: () -> Unit) {
    val ring = MaterialTheme.colorScheme.primary
    val description = stringResource(name)
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = description }
            .border(if (isSelected) 2.dp else 1.dp, if (isSelected) ring else Color.White.copy(alpha = 0.3f), CircleShape)
            .padding(if (isSelected) 4.dp else 0.dp)
            .background(fill, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (isSelected) {
            Icon(
                Icons.Filled.Check,
                contentDescription = null,
                tint = if (dark) Color.White else Color.Black,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

private const val ALPHA = 0xFF000000.toInt()

/** A dot in a competitor's or a stat's color. */
@Composable
internal fun ColorDot(color: Rgba, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(10.dp)
            .background(color.toColor(), CircleShape)
            .border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape),
    )
}
