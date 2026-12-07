package io.github.sophanitkeo.editingapp.feature.videoeditor

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.sports.SlowMotion
import io.github.sophanitkeo.editingapp.feature.videoeditor.timeline.speedLabel
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/** The speed slider works in doublings, so 0.25× to 0.5× takes as much room as 2× to 4×. */
object SpeedScale {
    const val MIN: Float = 0.125f
    const val MAX: Float = 4f

    /** Speeds this close to 1× snap to it, so normal speed is easy to get back to. */
    private const val SNAP_TO_NORMAL = 0.04f

    fun toPosition(speed: Float): Float =
        ((log2(speed.coerceIn(MIN, MAX)) - log2(MIN)) / (log2(MAX) - log2(MIN))).coerceIn(0f, 1f)

    fun fromPosition(position: Float): Float {
        val speed = 2.0.pow((log2(MIN) + position.coerceIn(0f, 1f) * (log2(MAX) - log2(MIN))).toDouble()).toFloat()
        return if (abs(speed - 1f) < SNAP_TO_NORMAL) 1f else speed
    }

    private fun log2(value: Float): Float = (ln(value.toDouble()) / ln(2.0)).toFloat()
}

/** `240`, `29.97`: frame rates as people write them. */
fun fpsLabel(fps: Float): String = String.format(Locale.ROOT, "%.2f", fps).trimEnd('0').trimEnd('.')

/**
 * A slider for a value that lives elsewhere (the project). It follows the finger while dragged and the [value]
 * otherwise, for example after a preset or an undo.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ValueSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val state = remember { SliderState(value = value) }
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

@Composable
private fun PanelHeader(title: String, value: String, onDone: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(
            value,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(start = 8.dp)
                .weight(1f),
        )
        IconButton(onClick = onDone) {
            Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.action_done))
        }
    }
}

/**
 * Speed of the selected clip: a slider from 0.125× to 4×, one-tap presets, and how slow the footage can go before
 * motion turns choppy, from the frame rate it was filmed at.
 */
@Composable
fun SpeedPanel(
    clip: Clip,
    outputFps: Int,
    onSpeedChange: (Float) -> Unit,
    onSpeedChangeFinished: () -> Unit,
    onPreset: (Float) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.padding(start = 16.dp, end = 4.dp, bottom = 8.dp)) {
        PanelHeader(stringResource(R.string.panel_speed), speedLabel(clip.speed), onDone)
        ValueSlider(
            value = SpeedScale.toPosition(clip.speed),
            onValueChange = { onSpeedChange(SpeedScale.fromPosition(it)) },
            onValueChangeFinished = onSpeedChangeFinished,
            modifier = Modifier.padding(end = 12.dp),
        )
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SlowMotion.SPEED_PRESETS.forEach { preset ->
                FilterChip(
                    selected = abs(clip.speed - preset) < 0.001f,
                    onClick = { onPreset(preset) },
                    label = { Text(speedLabel(preset)) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                )
            }
        }
        val fps = clip.media.frameRate
        if (fps > 0f) {
            val slowest = speedLabel(SlowMotion.minSmoothSpeed(fps, outputFps))
            val smooth = SlowMotion.isSmooth(fps, clip.speed, outputFps)
            Text(
                stringResource(
                    if (smooth) R.string.speed_smooth_hint else R.string.speed_choppy_hint,
                    fpsLabel(fps),
                    slowest,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = if (smooth) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(top = 4.dp, end = 12.dp),
            )
        }
    }
}

/** Volume of the selected clip's own sound, with a mute toggle. */
@Composable
fun VolumePanel(
    clip: Clip,
    onVolumeChange: (Float) -> Unit,
    onVolumeChangeFinished: () -> Unit,
    onToggleMute: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val muted = clip.volume <= 0f
    val hasAudio = clip.media.hasAudio
    Column(modifier.padding(start = 16.dp, end = 4.dp, bottom = 8.dp)) {
        PanelHeader(
            stringResource(R.string.panel_volume),
            stringResource(R.string.volume_percent, (clip.volume * 100).roundToInt()),
            onDone,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconToggleButton(checked = muted, onCheckedChange = { onToggleMute() }, enabled = hasAudio) {
                Icon(
                    if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = stringResource(if (muted) R.string.action_unmute else R.string.action_mute),
                )
            }
            ValueSlider(
                value = clip.volume,
                onValueChange = onVolumeChange,
                onValueChangeFinished = onVolumeChangeFinished,
                enabled = hasAudio,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
            )
        }
        if (!hasAudio) {
            Text(
                stringResource(R.string.volume_no_audio),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
