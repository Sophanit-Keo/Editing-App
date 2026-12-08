package io.github.sophanitkeo.editingapp.feature.videoeditor.panels

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.painter.BrushPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.video.videoFrameMicros
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.look.LookMatrix
import io.github.sophanitkeo.editingapp.core.model.Adjustments
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.FilterId
import io.github.sophanitkeo.editingapp.core.model.Look
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the look panel can ask for. Defaults do nothing, for previews and tests. */
class LookPanelActions(
    /** The selected clip's look while a finger moves a slider: one undo step per gesture, ended by [onChangeFinished]. */
    val onChange: (Look) -> Unit = {},
    val onChangeFinished: () -> Unit = {},
    /** A new look from a tap: one undo step. */
    val onPick: (Look) -> Unit = {},
    val onApplyToAll: () -> Unit = {},
    val onDone: () -> Unit = {},
)

/** What the editor calls each filter. */
object LookNames {
    @StringRes
    fun filterRes(filter: FilterId): Int = when (filter) {
        FilterId.NONE -> R.string.filter_none
        FilterId.VIVID -> R.string.filter_vivid
        FilterId.STADIUM_LIGHTS -> R.string.filter_stadium_lights
        FilterId.GOLDEN_HOUR -> R.string.filter_golden_hour
        FilterId.DAWN_RUN -> R.string.filter_dawn_run
        FilterId.CLAY_COURT -> R.string.filter_clay_court
        FilterId.GRASS_COURT -> R.string.filter_grass_court
        FilterId.NIGHT_RIDE -> R.string.filter_night_ride
        FilterId.MONO_GRIT -> R.string.filter_mono_grit
        FilterId.MATTE -> R.string.filter_matte
        FilterId.FINISH_LINE -> R.string.filter_finish_line
    }
}

/** The picture the filter tiles show: a photo, or a video's frame at [frameUs]. */
data class LookThumbnail(val uri: String, val frameUs: Long? = null) {
    companion object {
        /** A frame from the middle of [clip]. */
        fun of(clip: Clip): LookThumbnail =
            LookThumbnail(clip.uri, if (clip.isImage) null else (clip.trimStartUs + clip.trimEndUs) / 2)
    }
}

/** The look of the selected clip: a filter at some strength, then adjustments. The preview follows every change. */
@Composable
fun LookPanel(clip: Clip, actions: LookPanelActions, modifier: Modifier = Modifier) =
    LookPanel(clip.look, LookThumbnail.of(clip), actions, modifier)

/**
 * A [look]: a filter at some strength, then adjustments, with filter tiles showing [thumbnail]. The preview follows
 * every change. With [applyToAll], the look can be copied to every clip.
 */
@Composable
fun LookPanel(
    look: Look,
    thumbnail: LookThumbnail,
    actions: LookPanelActions,
    modifier: Modifier = Modifier,
    applyToAll: Boolean = true,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    PanelFrame(
        tabs = listOf(R.string.panel_tab_filters, R.string.panel_tab_adjust),
        tab = tab,
        onTab = { tab = it },
        onDone = actions.onDone,
        modifier = modifier,
        actions = {
            if (applyToAll) TextButton(onClick = actions.onApplyToAll) { Text(stringResource(R.string.look_apply_all)) }
        },
    ) {
        when (tab) {
            0 -> FiltersTab(look, thumbnail, actions)
            else -> AdjustTab(look, actions)
        }
    }
}

@Composable
private fun FiltersTab(look: Look, thumbnail: LookThumbnail, actions: LookPanelActions) {
    val pitch = with(LocalDensity.current) { (FilterTileWidth + ToolSpacing).roundToPx() }
    // The clip's filter starts in view, after the one before it.
    val scroll = rememberScrollState((FilterId.entries.indexOf(look.filter) - 1).coerceAtLeast(0) * pitch)
    Column {
        ToolRow(state = scroll) {
            FilterId.entries.forEach { filter ->
                FilterTile(thumbnail, filter, selected = filter == look.filter) {
                    // A new filter starts at full strength.
                    if (filter != look.filter) actions.onPick(look.copy(filter = filter, filterIntensity = 1f))
                }
            }
        }
        if (look.filter != FilterId.NONE) {
            LabeledSlider(
                label = stringResource(R.string.look_strength),
                value = look.filterIntensity,
                valueText = stringResource(R.string.volume_percent, (look.filterIntensity * 100).roundToInt()),
                onValueChange = { actions.onChange(look.copy(filterIntensity = it)) },
                onValueChangeFinished = actions.onChangeFinished,
            )
        }
    }
}

/** The picture as the filter at full strength makes it look. */
@Composable
private fun FilterTile(thumbnail: LookThumbnail, filter: FilterId, selected: Boolean, onClick: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(8.dp)
    Column(
        Modifier
            .width(FilterTileWidth)
            .clip(shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(56.dp)
                .clip(shape)
                .then(if (selected) Modifier.border(2.dp, accent, shape) else Modifier),
        ) {
            ThumbnailImage(thumbnail, filter)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(LookNames.filterRes(filter)),
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

private val FilterTileWidth = 64.dp

/** A sky, a clay court and grass: shown while the picture loads, or if it can't. */
private val SampleScene = BrushPainter(
    Brush.verticalGradient(
        0f to Color(0xFF7FB2E0),
        0.45f to Color(0xFFD98A5C),
        0.55f to Color(0xFFC9774B),
        1f to Color(0xFF3E8B3A),
    ),
)

@Composable
private fun ThumbnailImage(thumbnail: LookThumbnail, filter: FilterId) {
    val context = LocalPlatformContext.current
    val sizePx = with(LocalDensity.current) { 56.dp.roundToPx() }
    val request = remember(thumbnail, sizePx) {
        ImageRequest.Builder(context)
            .data(thumbnail.uri)
            .apply { thumbnail.frameUs?.let { videoFrameMicros(it) } }
            .size(sizePx, sizePx)
            .build()
    }
    val colors = remember(filter) {
        if (filter == FilterId.NONE) null else ColorFilter.colorMatrix(ColorMatrix(LookMatrix.preset(filter).toFloatArray()))
    }
    AsyncImage(
        model = request,
        contentDescription = null,
        placeholder = SampleScene,
        error = SampleScene,
        fallback = SampleScene,
        contentScale = ContentScale.Crop,
        colorFilter = colors,
        modifier = Modifier.size(56.dp),
    )
}

/** The adjustments, one slider at a time. */
private enum class Adjustment(@param:StringRes val label: Int, val range: ClosedFloatingPointRange<Float>) {
    BRIGHTNESS(R.string.adjust_brightness, -1f..1f),
    CONTRAST(R.string.adjust_contrast, -1f..1f),
    SATURATION(R.string.adjust_saturation, -1f..1f),
    WARMTH(R.string.adjust_warmth, -1f..1f),
    TINT(R.string.adjust_tint, -1f..1f),
    VIGNETTE(R.string.adjust_vignette, 0f..1f),
    ;

    fun of(a: Adjustments): Float = when (this) {
        BRIGHTNESS -> a.brightness
        CONTRAST -> a.contrast
        SATURATION -> a.saturation
        WARMTH -> a.warmth
        TINT -> a.tint
        VIGNETTE -> a.vignette
    }

    fun set(a: Adjustments, value: Float): Adjustments = when (this) {
        BRIGHTNESS -> a.copy(brightness = value)
        CONTRAST -> a.copy(contrast = value)
        SATURATION -> a.copy(saturation = value)
        WARMTH -> a.copy(warmth = value)
        TINT -> a.copy(tint = value)
        VIGNETTE -> a.copy(vignette = value)
    }

    /** Slider positions close to "no change" snap to it, so it's easy to find again. */
    fun snap(value: Float): Float = if (abs(value) < SNAP) 0f else value

    /** `+12`, `-40`, `0`: as a percentage, signed for sliders that go both ways. */
    fun text(value: Float): String {
        val percent = (value * 100).roundToInt()
        return if (range.start < 0f && percent > 0) "+$percent" else percent.toString()
    }

    companion object {
        const val SNAP = 0.03f
    }
}

@Composable
private fun AdjustTab(look: Look, actions: LookPanelActions) {
    var chosen by rememberSaveable { mutableStateOf(Adjustment.BRIGHTNESS) }
    val value = chosen.of(look.adjustments)
    Column {
        ToolRow {
            Adjustment.entries.forEach { adjustment ->
                AdjustmentChip(adjustment, changed = adjustment.of(look.adjustments) != 0f, selected = adjustment == chosen) {
                    chosen = adjustment
                }
            }
        }
        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            // A slider per adjustment, as their ranges differ.
            key(chosen) {
                ValueSlider(
                    value = value,
                    onValueChange = { actions.onChange(look.copy(adjustments = chosen.set(look.adjustments, chosen.snap(it)))) },
                    onValueChangeFinished = actions.onChangeFinished,
                    valueRange = chosen.range,
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                chosen.text(value),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.End,
                modifier = Modifier.width(44.dp),
            )
            IconButton(
                onClick = { actions.onPick(look.copy(adjustments = chosen.set(look.adjustments, 0f))) },
                enabled = value != 0f,
            ) {
                Icon(Icons.Filled.RestartAlt, contentDescription = stringResource(R.string.action_reset))
            }
        }
    }
}

/** An adjustment to pick, with a dot once it changes the picture. */
@Composable
private fun AdjustmentChip(adjustment: Adjustment, changed: Boolean, selected: Boolean, onClick: () -> Unit) {
    val dotColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(stringResource(adjustment.label)) },
        trailingIcon = if (changed) {
            { Box(Modifier.size(6.dp).background(dotColor, CircleShape)) }
        } else {
            null
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
        ),
    )
}
