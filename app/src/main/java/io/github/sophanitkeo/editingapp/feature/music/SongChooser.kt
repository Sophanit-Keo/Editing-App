package io.github.sophanitkeo.editingapp.feature.music

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.music.LibrarySong
import io.github.sophanitkeo.editingapp.core.music.MusicLibrary
import io.github.sophanitkeo.editingapp.core.music.SongMood
import io.github.sophanitkeo.editingapp.core.sports.DurationFormat
import kotlin.math.roundToInt

/** What the song chooser can ask for. Defaults do nothing, for previews and tests. */
class SongChooserActions(
    /** Plays a song to hear it, in place of any song playing. */
    val onPlay: (LibrarySong) -> Unit = {},
    val onStop: () -> Unit = {},
    val onChoose: (LibrarySong) -> Unit = {},
    /** Opens the phone's file picker, for a song of the user's own. */
    val onFromPhone: () -> Unit = {},
)

/**
 * The songs that come with the app, each with a button to hear it first, then a way to pick a song from the phone.
 * [chosenUri] is the song under the video now, [playingUri] the one being heard.
 */
@Composable
fun SongChooserContent(
    chosenUri: String?,
    playingUri: String?,
    actions: SongChooserActions,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp),
    ) {
        Text(
            stringResource(R.string.songs_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        Text(
            stringResource(R.string.songs_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 8.dp),
        )
        SongList(
            songs = MusicLibrary.songs,
            chosenUri = chosenUri,
            playingUri = playingUri,
            onPlay = actions.onPlay,
            onStop = actions.onStop,
            onChoose = actions.onChoose,
        )
        HorizontalDivider(Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = actions.onFromPhone)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.FolderOpen, contentDescription = null)
            }
            Column(Modifier.padding(horizontal = 12.dp)) {
                Text(stringResource(R.string.songs_from_phone), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.songs_from_phone_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * [songs] to choose from, one of them [chosenUri]: tapping a song chooses it, its button plays it, or stops it
 * when it's the one [playingUri].
 */
@Composable
fun SongList(
    songs: List<LibrarySong>,
    chosenUri: String?,
    playingUri: String?,
    onPlay: (LibrarySong) -> Unit,
    onStop: () -> Unit,
    onChoose: (LibrarySong) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.selectableGroup()) {
        songs.forEach { song ->
            val playing = song.uri == playingUri
            SongRow(
                song = song,
                chosen = song.uri == chosenUri,
                playing = playing,
                onPlay = { if (playing) onStop() else onPlay(song) },
                onChoose = { onChoose(song) },
            )
        }
    }
}

@Composable
private fun SongRow(song: LibrarySong, chosen: Boolean, playing: Boolean, onPlay: () -> Unit, onChoose: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = chosen, role = Role.RadioButton, onClick = onChoose)
            .background(if (chosen) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Volt while it plays, so the song being heard stands out.
        FilledIconButton(
            onClick = onPlay,
            colors = if (playing) {
                IconButtonDefaults.filledIconButtonColors()
            } else {
                IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
            },
        ) {
            Icon(
                if (playing) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                contentDescription = stringResource(if (playing) R.string.songs_stop else R.string.songs_play, song.title),
            )
        }
        Column(
            Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
        ) {
            Text(
                song.title,
                style = MaterialTheme.typography.titleMedium,
                color = if (playing) MaterialTheme.colorScheme.primary else Color.Unspecified,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                stringResource(R.string.songs_details, song.artist, stringResource(moodRes(song.mood)), song.bpm.roundToInt()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            DurationFormat.formatUs(song.durationUs),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Box(
            Modifier
                .padding(start = 12.dp)
                .size(24.dp),
        ) {
            if (chosen) Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@StringRes
private fun moodRes(mood: SongMood): Int = when (mood) {
    SongMood.UPLIFTING -> R.string.song_mood_uplifting
    SongMood.DRIVING -> R.string.song_mood_driving
}
