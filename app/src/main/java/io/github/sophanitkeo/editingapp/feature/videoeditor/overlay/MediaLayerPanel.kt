package io.github.sophanitkeo.editingapp.feature.videoeditor.overlay

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.ImageOverlay
import io.github.sophanitkeo.editingapp.core.model.ImageShape
import io.github.sophanitkeo.editingapp.core.model.MediaOverlay
import io.github.sophanitkeo.editingapp.core.render.MediaLayers
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.ChoiceChip
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.ColorSwatches
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.LabeledSlider
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.OverlayPanelFrame
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.ToolRow
import kotlin.math.roundToInt

/**
 * A video or photo shown over the video, picture-in-picture: its sound, when it's a video with sound, its frame's
 * shape and its border. Where it is and how it moves are the Animate tab's, and the finger's on the preview.
 */
@Composable
internal fun MediaLayerPanel(layer: MediaOverlay, actions: OverlayPanelActions, modifier: Modifier = Modifier) {
    val tabs = mediaLayerTabs(layer)
    var tab by rememberSaveable(layer.id) { mutableIntStateOf(0) }
    val shown = tab.coerceIn(tabs.indices)
    OverlayPanelFrame(
        tabs = tabs,
        tab = shown,
        onTab = { tab = it },
        onDelete = actions.onDelete,
        onDone = actions.onDone,
        modifier = modifier,
    ) {
        when (tabs[shown]) {
            R.string.panel_tab_volume -> LabeledSlider(
                label = stringResource(R.string.tool_volume),
                value = layer.volume,
                valueText = percent(layer.volume),
                onValueChange = { actions.onChange(layer.copy(volume = it)) },
                onValueChangeFinished = actions.onChangeFinished,
            )
            R.string.panel_tab_shape -> ToolRow {
                SHAPES.forEach { (shape, label) ->
                    ChoiceChip(layer.shape == shape, label) { actions.onUpdate(layer.copy(shape = shape)) }
                }
            }
            else -> BorderTab(layer, actions)
        }
    }
}

/** The layer panel's tabs: Volume only for a video that has sound. */
internal fun mediaLayerTabs(layer: MediaOverlay): List<Int> = buildList {
    if (layer.isVideo && layer.media.hasAudio) add(R.string.panel_tab_volume)
    add(R.string.panel_tab_shape)
    add(R.string.panel_tab_border)
}

/** The border around the frame: how wide, and its color. */
@Composable
private fun BorderTab(layer: MediaOverlay, actions: OverlayPanelActions) {
    val share = layer.border / ImageOverlay.MAX_BORDER
    Column {
        LabeledSlider(
            label = stringResource(R.string.image_border),
            value = share,
            valueText = percent(share),
            onValueChange = { actions.onChange(layer.copy(border = it * ImageOverlay.MAX_BORDER)) },
            onValueChangeFinished = actions.onChangeFinished,
        )
        ToolRow { ColorSwatches(layer.borderColor, onPick = { actions.onUpdate(MediaLayers.setBorderColor(layer, it)) }) }
    }
}

private val SHAPES = listOf(
    ImageShape.RECTANGLE to R.string.image_shape_rectangle,
    ImageShape.ROUNDED to R.string.image_shape_rounded,
    ImageShape.CIRCLE to R.string.image_shape_circle,
)

@Composable
private fun percent(share: Float): String = stringResource(R.string.volume_percent, (share * 100f).roundToInt())
