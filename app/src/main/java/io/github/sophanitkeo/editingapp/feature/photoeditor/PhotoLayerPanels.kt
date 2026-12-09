package io.github.sophanitkeo.editingapp.feature.photoeditor

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.CropAspect
import io.github.sophanitkeo.editingapp.core.model.ImageOverlay
import io.github.sophanitkeo.editingapp.core.model.ImageShape
import io.github.sophanitkeo.editingapp.core.photo.ImageLayers
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.ChoiceChip
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.ColorSwatches
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.LabeledSlider
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.OverlayPanelFrame
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.PanelFrame
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.ToolDivider
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.ToolRow
import kotlin.math.roundToInt

/** What a photo layer's panel can ask for. Defaults do nothing, for previews and tests. */
class ImageLayerPanelActions(
    /** A change made at once, as a tap makes it: one undo step. */
    val onUpdate: (ImageOverlay) -> Unit = {},
    /** A change as a slider moves: continuous, until [onChangeFinished]. */
    val onChange: (ImageOverlay) -> Unit = {},
    val onChangeFinished: () -> Unit = {},
    /** Cut the person out of the photo (true), or show the whole photo again. */
    val onCutOut: (Boolean) -> Unit = {},
    val onCrop: () -> Unit = {},
    /** Pick another photo for the layer, or the same one where it is now. */
    val onReplace: () -> Unit = {},
    val onDelete: () -> Unit = {},
    val onDone: () -> Unit = {},
)

/**
 * A photo added on the photo: its crop and photo, cut out around the person or whole, its frame's shape and shadow,
 * its border, and how see-through it is. [cutOut] is how looking for the person went, when it was asked for this
 * layer; while it's [unreadable], the layer can only get another photo.
 */
@Composable
fun ImageLayerPanel(
    layer: ImageOverlay,
    cutOut: SubjectStatus?,
    unreadable: Boolean,
    actions: ImageLayerPanelActions,
    modifier: Modifier = Modifier,
) {
    var tab by rememberSaveable(layer.id) { mutableIntStateOf(0) }
    OverlayPanelFrame(
        tabs = listOf(R.string.panel_tab_photo, R.string.panel_tab_shape, R.string.panel_tab_border, R.string.panel_tab_opacity),
        tab = tab,
        onTab = { tab = it },
        onDelete = actions.onDelete,
        onDone = actions.onDone,
        modifier = modifier,
    ) {
        when (tab) {
            0 -> PhotoTab(layer, cutOut, unreadable, actions)
            1 -> ShapeTab(layer, actions)
            2 -> BorderTab(layer, actions)
            else -> LabeledSlider(
                label = stringResource(R.string.image_opacity),
                value = layer.opacity,
                valueText = percent(layer.opacity),
                onValueChange = { actions.onChange(layer.copy(opacity = it)) },
                onValueChangeFinished = actions.onChangeFinished,
                // Never quite gone: a layer to hide has its own switch in the Layers list.
                valueRange = MIN_OPACITY..1f,
            )
        }
    }
}

/** The layer's photo: cut the person out of it or show it whole, crop it, or pick another. */
@Composable
private fun PhotoTab(layer: ImageOverlay, cutOut: SubjectStatus?, unreadable: Boolean, actions: ImageLayerPanelActions) {
    Column {
        // Each row fits a phone's width: nothing to scroll to find.
        ToolRow {
            ChoiceChip(!layer.cutOut, stringResource(R.string.image_whole), { actions.onCutOut(false) }, enabled = !unreadable)
            ChoiceChip(layer.cutOut, stringResource(R.string.image_cut_out), { actions.onCutOut(true) }, enabled = !unreadable)
        }
        ToolRow {
            AssistChip(
                onClick = actions.onCrop,
                label = { Text(stringResource(R.string.tool_crop)) },
                leadingIcon = { Icon(Icons.Filled.Crop, contentDescription = null) },
                enabled = !unreadable,
            )
            AssistChip(
                onClick = actions.onReplace,
                label = { Text(stringResource(R.string.action_replace)) },
                leadingIcon = { Icon(Icons.Filled.SwapHoriz, contentDescription = null) },
            )
        }
        when {
            unreadable -> Note(R.string.image_unreadable)
            cutOut != null && cutOut != SubjectStatus.FOUND && !layer.cutOut -> CutOutNote(cutOut, onTryAgain = { actions.onCutOut(true) })
        }
    }
}

/** The frame's shape, which a cut-out doesn't have, and its soft shadow. */
@Composable
private fun ShapeTab(layer: ImageOverlay, actions: ImageLayerPanelActions) {
    Column {
        ToolRow {
            SHAPES.forEach { (shape, label) ->
                ChoiceChip(
                    selected = layer.shape == shape,
                    label = stringResource(label),
                    onClick = { actions.onUpdate(ImageLayers.setShape(layer, shape)) },
                    enabled = !layer.cutOut,
                )
            }
            ToolDivider()
            ChoiceChip(layer.shadow, stringResource(R.string.image_shadow), { actions.onUpdate(layer.copy(shadow = !layer.shadow)) })
        }
        if (layer.cutOut) Note(R.string.image_shape_cut_out)
    }
}

/** The border around the frame, or the outline around a cut-out: how wide, and its color. */
@Composable
private fun BorderTab(layer: ImageOverlay, actions: ImageLayerPanelActions) {
    val share = layer.border / ImageOverlay.MAX_BORDER
    Column {
        LabeledSlider(
            label = stringResource(if (layer.cutOut) R.string.image_outline else R.string.image_border),
            value = share,
            valueText = percent(share),
            onValueChange = { actions.onChange(layer.copy(border = it * ImageOverlay.MAX_BORDER)) },
            onValueChangeFinished = actions.onChangeFinished,
        )
        ToolRow { ColorSwatches(layer.borderColor, onPick = { actions.onUpdate(ImageLayers.setBorderColor(layer, it)) }) }
    }
}

private val SHAPES = listOf(
    ImageShape.RECTANGLE to R.string.image_shape_rectangle,
    ImageShape.ROUNDED to R.string.image_shape_rounded,
    ImageShape.CIRCLE to R.string.image_shape_circle,
)

/** The faintest a layer can be made. */
private const val MIN_OPACITY = 0.1f

@Composable
private fun percent(share: Float): String = stringResource(R.string.volume_percent, (share * 100f).roundToInt())

/** Why the person can't be cut out yet, or at all, with a way to try again where that may help. */
@Composable
private fun CutOutNote(status: SubjectStatus, onTryAgain: () -> Unit) {
    val busy = status == SubjectStatus.NOT_LOOKED || status == SubjectStatus.LOOKING || status == SubjectStatus.PREPARING
    val message = when (status) {
        SubjectStatus.NOT_LOOKED, SubjectStatus.LOOKING, SubjectStatus.FOUND -> R.string.image_cut_out_looking
        SubjectStatus.PREPARING -> R.string.image_cut_out_preparing
        SubjectStatus.NOT_READY -> R.string.image_cut_out_not_ready
        SubjectStatus.NO_SUBJECT -> R.string.image_cut_out_no_subject
        SubjectStatus.UNSUPPORTED -> R.string.image_cut_out_unsupported
        SubjectStatus.FAILED -> R.string.image_cut_out_failed
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        Text(
            stringResource(message),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        if (status == SubjectStatus.FAILED || status == SubjectStatus.NOT_READY) {
            TextButton(onClick = onTryAgain) { Text(stringResource(R.string.action_try_again)) }
        }
    }
}

/** A short line under a panel's tools. */
@Composable
private fun Note(@StringRes text: Int) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
}

/** What a photo layer's crop panel can ask for. Defaults do nothing, for previews and tests. */
class LayerCropPanelActions(
    val onAspect: (CropAspect) -> Unit = {},
    val onReset: () -> Unit = {},
    val onDone: () -> Unit = {},
)

/** The shape of a photo layer's crop. The crop box itself is on the layer's whole photo, in the photo's place. */
@Composable
fun LayerCropPanel(layer: ImageOverlay, actions: LayerCropPanelActions, modifier: Modifier = Modifier) {
    val changed = ImageLayers.resetCrop(layer) != layer
    PanelFrame(
        tabs = listOf(R.string.panel_tab_crop),
        tab = 0,
        onTab = {},
        onDone = actions.onDone,
        modifier = modifier,
        actions = {
            TextButton(onClick = actions.onReset, enabled = changed) { Text(stringResource(R.string.action_reset)) }
        },
    ) {
        Column {
            ToolRow {
                // The row scrolls; the shape in use is kept in view.
                val shown = remember { BringIntoViewRequester() }
                LaunchedEffect(layer.crop.aspect) { shown.bringIntoView() }
                CropAspect.entries.forEach { aspect ->
                    val selected = layer.crop.aspect == aspect
                    ChoiceChip(
                        selected = selected,
                        label = aspectLabel(aspect),
                        onClick = { actions.onAspect(aspect) },
                        modifier = if (selected) Modifier.bringIntoViewRequester(shown) else Modifier,
                        enabled = ImageLayers.canCrop(layer, aspect),
                    )
                }
            }
            if (layer.shape == ImageShape.CIRCLE && !layer.cutOut) Note(R.string.layer_crop_circle)
        }
    }
}
