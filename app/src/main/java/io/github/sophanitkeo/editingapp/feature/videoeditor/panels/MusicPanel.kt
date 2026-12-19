package io.github.sophanitkeo.editingapp.feature.videoeditor.panels

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.MusicTrack
import io.github.sophanitkeo.editingapp.core.sports.DurationFormat
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** What the music panel can ask for. Defaults do nothing, for previews and tests. */
class MusicPanelActions(
    /** New music settings while a finger moves a slider: one undo step per gesture, ended by [onChangeFinished]. */
    val onChange: (MusicTrack) -> Unit = {},
    val onChangeFinished: () -> Unit = {},
    /** New music settings from a tap: one undo step. */
    val onPick: (MusicTrack) -> Unit = {},
    /** The level of the clips' own sound, while a finger moves its slider. */
    val onVideoVolume: (Float) -> Unit = {},
    val onReplace: () -> Unit = {},
    val onRemove: () -> Unit = {},
    val onDone: () -> Unit = {},
)

/** Longest fade the sliders offer. */
const val MAX_FADE_US: Long = 5_000_000L

/**
 * The song under the video: how loud it is next to the clips' own sound, where in the song the video starts, whether
 * it repeats, and its fades. When the song's file is [missing], it says so first, with a way to choose a song again.
 * With [hasVoices], whether it goes down while voice-overs play.
 */
@Composable
fun MusicPanel(
    music: MusicTrack,
    videoVolume: Float,
    actions: MusicPanelActions,
    modifier: Modifier = Modifier,
    missing: Boolean = false,
    hasVoices: Boolean = false,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    PanelFrame(
        tabs = listOf(R.string.panel_tab_volume, R.string.panel_tab_start, R.string.panel_tab_fades),
        tab = tab,
        onTab = { tab = it },
        onDone = actions.onDone,
        modifier = modifier,
        actions = {
            IconButton(onClick = actions.onReplace) {
                Icon(Icons.Filled.LibraryMusic, contentDescription = stringResource(R.string.action_replace_music))
            }
            IconButton(onClick = actions.onRemove) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.action_remove_music))
            }
        },
    ) {
        if (missing) MissingSong(actions.onReplace)
        when (tab) {
            0 -> Column {
                LabeledSlider(
                    label = stringResource(R.string.music_volume),
                    value = music.volume,
                    valueText = percent(music.volume),
                    onValueChange = { actions.onChange(music.copy(volume = it)) },
                    onValueChangeFinished = actions.onChangeFinished,
                )
                LabeledSlider(
                    label = stringResource(R.string.music_video_volume),
                    value = videoVolume,
                    valueText = percent(videoVolume),
                    onValueChange = actions.onVideoVolume,
                    onValueChangeFinished = actions.onChangeFinished,
                )
                if (hasVoices) {
                    Box(Modifier.padding(horizontal = 16.dp)) {
                        ChoiceChip(music.duckUnderVoice, R.string.voice_duck) {
                            actions.onPick(music.copy(duckUnderVoice = !music.duckUnderVoice))
                        }
                    }
                }
            }
            1 -> StartTab(music, actions)
            else -> Column {
                LabeledSlider(
                    label = stringResource(R.string.music_fade_in),
                    value = music.fadeInUs.toFloat() / MAX_FADE_US,
                    valueText = seconds(music.fadeInUs),
                    onValueChange = { actions.onChange(music.copy(fadeInUs = fadeUs(it))) },
                    onValueChangeFinished = actions.onChangeFinished,
                )
                LabeledSlider(
                    label = stringResource(R.string.music_fade_out),
                    value = music.fadeOutUs.toFloat() / MAX_FADE_US,
                    valueText = seconds(music.fadeOutUs),
                    onValueChange = { actions.onChange(music.copy(fadeOutUs = fadeUs(it))) },
                    onValueChangeFinished = actions.onChangeFinished,
                )
            }
        }
    }
}

@Composable
private fun MissingSong(onChoose: () -> Unit) {
    Row(
        Modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(12.dp))
            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.LinkOff, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
        Text(
            stringResource(R.string.music_missing_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
        )
        TextButton(onClick = onChoose) {
            Text(stringResource(R.string.action_choose_song), color = MaterialTheme.colorScheme.onErrorContainer)
        }
    }
}

@Composable
private fun StartTab(music: MusicTrack, actions: MusicPanelActions) {
    val duration = music.sourceDurationUs.coerceAtLeast(1)
    Column {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(
                    R.string.music_start_at,
                    DurationFormat.formatUs(music.startOffsetUs),
                    DurationFormat.formatUs(music.sourceDurationUs),
                ),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            ChoiceChip(music.loop, R.string.music_loop) { actions.onPick(music.copy(loop = !music.loop)) }
        }
        ValueSlider(
            value = music.startOffsetUs.toFloat() / duration,
            onValueChange = { actions.onChange(music.copy(startOffsetUs = startUs(it, duration))) },
            onValueChangeFinished = actions.onChangeFinished,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}

@Composable
private fun percent(value: Float): String = stringResource(R.string.volume_percent, (value * 100).roundToInt())

@Composable
private fun seconds(us: Long): String {
    val locale = LocalLocale.current.platformLocale
    return stringResource(R.string.music_seconds, String.format(locale, "%.1f", us / 1_000_000.0))
}

/** A fade from a slider position, in tenths of a second. */
private fun fadeUs(position: Float): Long = (position.coerceIn(0f, 1f) * MAX_FADE_US / 100_000).roundToLong() * 100_000

/** A start in the song from a slider position, in whole seconds, short of the song's end. */
private fun startUs(position: Float, durationUs: Long): Long {
    val us = (position.coerceIn(0f, 1f) * durationUs / 1_000_000).roundToLong() * 1_000_000
    return us.coerceAtMost((durationUs - 1_000_000).coerceAtLeast(0))
}
