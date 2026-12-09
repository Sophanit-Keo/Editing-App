package io.github.sophanitkeo.editingapp.feature.videoeditor

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.Framing
import io.github.sophanitkeo.editingapp.core.render.SpeedRamp
import io.github.sophanitkeo.editingapp.core.sports.SlowMotion
import io.github.sophanitkeo.editingapp.core.timeline.FramingPreset
import io.github.sophanitkeo.editingapp.core.timeline.SpeedRampPreset
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.ValueSlider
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

/** The zoom slider works in doublings, like [SpeedScale]: 1× to 2× takes as much room as 2× to 4×. */
object ZoomScale {
    fun toPosition(zoom: Float): Float =
        (ln(zoom.coerceIn(Framing.MIN_ZOOM, Framing.MAX_ZOOM).toDouble()) / ln(Framing.MAX_ZOOM.toDouble())).toFloat()

    fun fromPosition(position: Float): Float {
        val zoom = Framing.MAX_ZOOM.toDouble().pow(position.coerceIn(0f, 1f).toDouble()).toFloat()
        return zoom.coerceIn(Framing.MIN_ZOOM, Framing.MAX_ZOOM)
    }
}

/** `1×`, `1.5×`, `2.25×`: a zoom with as few digits as it needs, up to two. */
fun zoomLabel(zoom: Float): String {
    val text = String.format(Locale.ROOT, "%.2f", zoom).trimEnd('0').trimEnd('.')
    return "$text×"
}

@Composable
private fun PanelHeader(title: String, value: String, onDone: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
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
        actions()
        IconButton(onClick = onDone) {
            Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.action_done))
        }
    }
}

/** What the speed panel can ask for. Defaults do nothing, for previews and tests. */
class SpeedPanelActions(
    /** The speed at the playhead as the slider moves: continuous, until [onSpeedFinished]. */
    val onSpeed: (Float) -> Unit = {},
    val onSpeedFinished: () -> Unit = {},
    /** A tapped speed, set as the slider would set it: one undo step. */
    val onPreset: (Float) -> Unit = {},
    /** A ramp over the whole clip: one undo step, then the clip plays. */
    val onRamp: (SpeedRampPreset) -> Unit = {},
    /** Back to normal speed all the way through, without a ramp. */
    val onReset: () -> Unit = {},
    val onDone: () -> Unit = {},
)

/**
 * How fast the selected clip plays at the playhead: a slider from 0.125× to 4×, one-tap speeds, one-tap ramps that
 * slow the clip down and speed it up as it plays, and how slow the footage can go before motion turns choppy, from the
 * frame rate it was filmed at. Without speed keyframes the slider sets the speed of the whole clip; with them, a ramp's
 * included, it sets the keyframe at the playhead, added if there's none.
 *
 * @param speed how fast the clip plays at the playhead.
 */
@Composable
fun SpeedPanel(clip: Clip, speed: Float, outputFps: Int, actions: SpeedPanelActions, modifier: Modifier = Modifier) {
    val ramped = clip.keyframes.speed.isNotEmpty()
    Column(modifier.padding(start = 16.dp, end = 4.dp, bottom = 8.dp)) {
        PanelHeader(stringResource(R.string.panel_speed), speedLabel(speed), actions.onDone) {
            IconButton(onClick = actions.onReset, enabled = ramped || clip.speed != 1f) {
                Icon(Icons.Filled.RestartAlt, contentDescription = stringResource(R.string.speed_reset))
            }
        }
        ValueSlider(
            value = SpeedScale.toPosition(speed),
            onValueChange = { actions.onSpeed(SpeedScale.fromPosition(it)) },
            onValueChangeFinished = actions.onSpeedFinished,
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
                    selected = abs(speed - preset) < 0.001f,
                    onClick = { actions.onPreset(preset) },
                    label = { Text(speedLabel(preset)) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                )
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.speed_ramps),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SpeedRampPreset.entries.forEach { preset ->
                AssistChip(
                    onClick = { actions.onRamp(preset) },
                    label = { Text(stringResource(rampLabel(preset))) },
                    leadingIcon = { Icon(Icons.Filled.Speed, contentDescription = null) },
                    colors = AssistChipDefaults.assistChipColors(leadingIconContentColor = MaterialTheme.colorScheme.primary),
                )
            }
        }
        val fps = clip.media.frameRate
        if (fps > 0f) {
            val slowest = speedLabel(SlowMotion.minSmoothSpeed(fps, outputFps))
            // A ramp is as smooth as its slowest part.
            val smooth = SlowMotion.isSmooth(fps, SpeedRamp.of(clip)?.slowest ?: clip.speed, outputFps)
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

@StringRes
private fun rampLabel(preset: SpeedRampPreset): Int = when (preset) {
    SpeedRampPreset.HERO -> R.string.ramp_hero
    SpeedRampPreset.BULLET -> R.string.ramp_bullet
    SpeedRampPreset.FAST_START -> R.string.ramp_fast_start
    SpeedRampPreset.FAST_END -> R.string.ramp_fast_end
    SpeedRampPreset.SLOW_FINISH -> R.string.ramp_slow_finish
    SpeedRampPreset.MONTAGE -> R.string.ramp_montage
}

/**
 * Volume of the selected clip's own sound, with a mute toggle. [volume] is the clip's at the playhead, which its
 * keyframes may change.
 */
@Composable
fun VolumePanel(
    clip: Clip,
    onVolumeChange: (Float) -> Unit,
    onVolumeChangeFinished: () -> Unit,
    onToggleMute: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    volume: Float = clip.volume,
) {
    val muted = volume <= 0f
    val hasAudio = clip.media.hasAudio
    Column(modifier.padding(start = 16.dp, end = 4.dp, bottom = 8.dp)) {
        PanelHeader(
            stringResource(R.string.panel_volume),
            stringResource(R.string.volume_percent, (volume * 100).roundToInt()),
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
                value = volume,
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

/** What the zoom panel can ask for. Defaults do nothing, for previews and tests. */
class FramingPanelActions(
    /** The zoom at the playhead as the slider moves: continuous, until [onZoomFinished]. */
    val onZoom: (Float) -> Unit = {},
    val onZoomFinished: () -> Unit = {},
    /** A camera move over the whole clip: one undo step. */
    val onPreset: (FramingPreset) -> Unit = {},
    /** Back to the picture just as the canvas fits it. */
    val onReset: () -> Unit = {},
    val onDone: () -> Unit = {},
)

/**
 * How the selected clip's picture fills the frame at the playhead: how far it's zoomed in, one-tap camera moves over
 * the whole clip, and a way back to the picture as it fits. Fingers on the preview move and pinch the picture.
 *
 * @param framing the clip's framing at the playhead.
 * @param framed whether the clip is zoomed in or moved anywhere, so there's something to reset.
 */
@Composable
fun FramingPanel(framing: Framing, framed: Boolean, actions: FramingPanelActions, modifier: Modifier = Modifier) {
    Column(modifier.padding(start = 16.dp, end = 4.dp, bottom = 8.dp)) {
        PanelHeader(stringResource(R.string.panel_framing), zoomLabel(framing.zoom), actions.onDone) {
            IconButton(onClick = actions.onReset, enabled = framed) {
                Icon(Icons.Filled.RestartAlt, contentDescription = stringResource(R.string.framing_reset))
            }
        }
        ValueSlider(
            value = ZoomScale.toPosition(framing.zoom),
            onValueChange = { actions.onZoom(ZoomScale.fromPosition(it)) },
            onValueChangeFinished = actions.onZoomFinished,
            modifier = Modifier.padding(end = 12.dp),
        )
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FramingPreset.entries.forEach { preset ->
                AssistChip(
                    onClick = { actions.onPreset(preset) },
                    label = { Text(stringResource(presetLabel(preset))) },
                    leadingIcon = { Icon(presetIcon(preset), contentDescription = null) },
                    colors = AssistChipDefaults.assistChipColors(leadingIconContentColor = MaterialTheme.colorScheme.primary),
                )
            }
        }
        Text(
            stringResource(R.string.framing_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, end = 12.dp),
        )
    }
}

@StringRes
private fun presetLabel(preset: FramingPreset): Int = when (preset) {
    FramingPreset.ZOOM_IN -> R.string.framing_zoom_in
    FramingPreset.ZOOM_OUT -> R.string.framing_zoom_out
    FramingPreset.PAN_LEFT -> R.string.framing_pan_left
    FramingPreset.PAN_RIGHT -> R.string.framing_pan_right
    FramingPreset.PAN_UP -> R.string.framing_pan_up
    FramingPreset.PAN_DOWN -> R.string.framing_pan_down
}

private fun presetIcon(preset: FramingPreset): ImageVector = when (preset) {
    FramingPreset.ZOOM_IN -> Icons.Filled.ZoomIn
    FramingPreset.ZOOM_OUT -> Icons.Filled.ZoomOut
    FramingPreset.PAN_LEFT -> Icons.AutoMirrored.Filled.ArrowBack
    FramingPreset.PAN_RIGHT -> Icons.AutoMirrored.Filled.ArrowForward
    FramingPreset.PAN_UP -> Icons.Filled.ArrowUpward
    FramingPreset.PAN_DOWN -> Icons.Filled.ArrowDownward
}
