package io.github.sophanitkeo.editingapp.feature.videoeditor.panels

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.MusicTrack
import io.github.sophanitkeo.editingapp.core.model.VoiceOver
import io.github.sophanitkeo.editingapp.core.sports.DurationFormat
import io.github.sophanitkeo.editingapp.feature.videoeditor.VoiceRecording
import kotlin.math.log10
import kotlin.math.roundToInt

/** What the voice-over panels can ask for. Defaults do nothing, for previews and tests. */
class VoicePanelActions(
    val onRecord: () -> Unit = {},
    val onStop: () -> Unit = {},
    /** Whether the music goes down while voice-overs play. */
    val onDuck: (Boolean) -> Unit = {},
    /** The selected voice-over's volume while a finger moves its slider, until [onVolumeFinished]. */
    val onVolume: (Float) -> Unit = {},
    val onVolumeFinished: () -> Unit = {},
    val onDelete: () -> Unit = {},
    val onDone: () -> Unit = {},
)

/** The record button's red, the same on light and dark. */
val RecordRed = Color(0xFFE53935)

/** How quiet a sound the level meter still shows: it fills by loudness, from this far below full scale. */
private const val METER_RANGE_DB = 48f

/**
 * How full the level meter is for a microphone [amplitude], 0..1 of full scale: by loudness, as ears hear it, so
 * a voice fills it well before it's at full scale.
 */
internal fun meterLevel(amplitude: Float): Float {
    if (amplitude <= 0f) return 0f
    val db = 20 * log10(amplitude)
    return ((db + METER_RANGE_DB) / METER_RANGE_DB).coerceIn(0f, 1f)
}

/**
 * Records voice-overs: a button to start and stop, and while recording, for how long and how loud the microphone is.
 * With [music] under the video, whether it goes down while voices play.
 *
 * @param recording the recording under way, or null.
 * @param level how loud the microphone is, 0..1 of full scale, read while drawing.
 */
@Composable
fun VoiceRecordPanel(
    recording: VoiceRecording?,
    playheadUs: () -> Long,
    level: () -> Float,
    music: MusicTrack?,
    actions: VoicePanelActions,
    modifier: Modifier = Modifier,
) {
    PanelFrame(
        tabs = listOf(R.string.panel_tab_voice),
        tab = 0,
        onTab = {},
        onDone = actions.onDone,
        modifier = modifier,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RecordButton(recording, actions)
            Column(
                Modifier
                    .weight(1f)
                    .padding(start = 16.dp),
            ) {
                val startUs = recording?.startUs
                val status = when {
                    recording == null -> stringResource(R.string.voice_record_hint)
                    recording.saving -> stringResource(R.string.voice_saving)
                    startUs == null -> stringResource(R.string.voice_starting)
                    else -> stringResource(
                        R.string.voice_recording,
                        DurationFormat.formatUs(playheadUs() - startUs, showTenths = true),
                    )
                }
                Text(
                    status,
                    style = if (recording == null) MaterialTheme.typography.bodySmall else MaterialTheme.typography.titleSmall,
                    color = if (recording == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (recording != null && startUs != null && !recording.saving) {
                    Spacer(Modifier.height(8.dp))
                    val description = stringResource(R.string.voice_level)
                    LinearProgressIndicator(
                        progress = { meterLevel(level()) },
                        color = RecordRed,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        drawStopIndicator = {},
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = description },
                    )
                } else if (recording == null && music != null) {
                    Spacer(Modifier.height(4.dp))
                    ChoiceChip(music.duckUnderVoice, R.string.voice_duck) { actions.onDuck(!music.duckUnderVoice) }
                }
            }
        }
    }
}

/** Red: a dot to record, a square to stop. Out of use while a recording is being kept. */
@Composable
private fun RecordButton(recording: VoiceRecording?, actions: VoicePanelActions) {
    val recordingNow = recording != null
    FilledIconButton(
        onClick = if (recordingNow) actions.onStop else actions.onRecord,
        enabled = recording?.saving != true,
        colors = IconButtonDefaults.filledIconButtonColors(containerColor = RecordRed, contentColor = Color.White),
        modifier = Modifier.size(56.dp),
    ) {
        Icon(
            if (recordingNow) Icons.Filled.Stop else Icons.Filled.FiberManualRecord,
            contentDescription = stringResource(if (recordingNow) R.string.voice_stop else R.string.voice_record),
            modifier = Modifier.size(if (recordingNow) 28.dp else 24.dp),
        )
    }
}

/**
 * A voice-over selected on the timeline: how loud it is, and a way to delete it. [label] names it, as its bar does.
 */
@Composable
fun VoicePanel(voice: VoiceOver, label: String, actions: VoicePanelActions, modifier: Modifier = Modifier) {
    PanelFrame(
        tabs = listOf(R.string.panel_tab_volume),
        tab = 0,
        onTab = {},
        onDone = actions.onDone,
        modifier = modifier,
        actions = {
            IconButton(onClick = actions.onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.action_delete_voice))
            }
        },
    ) {
        Column {
            Text(
                stringResource(R.string.voice_length, DurationFormat.formatUs(voice.durationUs, showTenths = true)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            LabeledSlider(
                label = label,
                value = voice.volume,
                valueText = stringResource(R.string.volume_percent, (voice.volume * 100).roundToInt()),
                onValueChange = actions.onVolume,
                onValueChangeFinished = actions.onVolumeFinished,
            )
        }
    }
}
