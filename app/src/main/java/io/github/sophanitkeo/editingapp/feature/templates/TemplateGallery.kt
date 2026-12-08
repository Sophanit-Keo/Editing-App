package io.github.sophanitkeo.editingapp.feature.templates

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.music.LibrarySong
import io.github.sophanitkeo.editingapp.core.template.VideoTemplate
import io.github.sophanitkeo.editingapp.core.template.VideoTemplates
import io.github.sophanitkeo.editingapp.feature.music.SongList

/** The templates offered on Home, those that suit [sport] first. */
fun templatesFor(sport: Sport): List<VideoTemplate> = VideoTemplate.entries.sortedBy { !VideoTemplates.suits(it, sport) }

/** The video templates side by side, each a poster, its name and its song. */
@Composable
fun TemplateRow(
    sport: Sport,
    year: Int,
    enabled: Boolean,
    onOpen: (VideoTemplate) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(templatesFor(sport)) { template ->
            Column(
                Modifier
                    .width(TEMPLATE_CARD_WIDTH)
                    .clip(MaterialTheme.shapes.large)
                    .clickable(enabled = enabled, role = Role.Button) { onOpen(template) }
                    .alpha(if (enabled) 1f else 0.5f)
                    .padding(bottom = 4.dp),
            ) {
                TemplatePoster(template, sport, year, Modifier.fillMaxWidth().aspectRatio(POSTER_ASPECT))
                Text(
                    stringResource(VideoTemplateText.nameRes(template)),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp),
                )
                Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        VideoTemplates.defaultSong(template).title,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
            }
        }
    }
}

/** What the template sheet can ask for. Defaults do nothing, for previews and tests. */
class TemplateSheetActions(
    val onPlay: (LibrarySong) -> Unit = {},
    val onStop: () -> Unit = {},
    val onSong: (LibrarySong) -> Unit = {},
    /** Opens the photo picker, to make the video from what's picked. */
    val onPick: () -> Unit = {},
)

/**
 * A [template] before it's made: what it does, the [song] it will be cut to, out of those that suit it, and the
 * button that picks the photos and videos for it.
 */
@Composable
fun TemplateSheetContent(
    template: VideoTemplate,
    sport: Sport,
    year: Int,
    song: LibrarySong,
    playingUri: String?,
    actions: TemplateSheetActions,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp),
    ) {
        Row(Modifier.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            TemplatePoster(template, sport, year, Modifier.width(76.dp).aspectRatio(POSTER_ASPECT))
            Column(Modifier.padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(VideoTemplateText.nameRes(template)), style = MaterialTheme.typography.headlineSmall)
                Text(
                    stringResource(VideoTemplateText.descriptionRes(template)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            stringResource(R.string.video_template_song),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 4.dp),
        )
        SongList(
            songs = VideoTemplates.songs(template),
            chosenUri = song.uri,
            playingUri = playingUri,
            onPlay = actions.onPlay,
            onStop = actions.onStop,
            onChoose = actions.onSong,
        )
        Button(
            onClick = actions.onPick,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, top = 16.dp)
                .heightIn(min = 52.dp),
        ) {
            Icon(Icons.Filled.PhotoLibrary, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.video_template_pick))
        }
        Text(
            stringResource(R.string.video_template_pick_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, top = 8.dp),
        )
    }
}

private val TEMPLATE_CARD_WIDTH = 140.dp
