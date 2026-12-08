package io.github.sophanitkeo.editingapp.feature.videoeditor

import android.os.Environment
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.ExportSettings
import io.github.sophanitkeo.editingapp.core.model.FrameRateCap
import io.github.sophanitkeo.editingapp.core.model.Quality
import io.github.sophanitkeo.editingapp.core.model.Resolution
import io.github.sophanitkeo.editingapp.core.model.VideoCodec
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.render.CanvasMath
import io.github.sophanitkeo.editingapp.core.render.ExportMath
import io.github.sophanitkeo.editingapp.core.sports.DurationFormat
import io.github.sophanitkeo.editingapp.core.timeline.durationUs
import io.github.sophanitkeo.editingapp.export.ExportStatus
import io.github.sophanitkeo.editingapp.export.SavedVideo
import kotlin.math.roundToInt

/** Everything the export sheet can ask for. */
class ExportActions(
    val onSettingsChange: (ExportSettings) -> Unit = {},
    val onExport: () -> Unit = {},
    val onCancel: () -> Unit = {},
    val onShare: (SavedVideo) -> Unit = {},
    val onOpen: (SavedVideo) -> Unit = {},
    val onClose: () -> Unit = {},
)

/**
 * The export sheet: pick the size, frame rate, quality and format, then follow the export and share the result.
 * The export runs in the background, so the sheet can be hidden while it works.
 */
@Composable
fun ExportSheetContent(
    project: VideoProject,
    state: ExportUiState,
    actions: ExportActions,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
    ) {
        when (val status = state.status) {
            is ExportStatus.Running -> Running(status.progress, actions)
            is ExportStatus.Done -> Done(status.video, actions)
            is ExportStatus.Idle -> Settings(project, state, failure = null, actions)
            is ExportStatus.Failed -> Settings(project, state, failure = stringResource(status.failure.message), actions)
        }
    }
}

@Composable
private fun ColumnScope.Settings(project: VideoProject, state: ExportUiState, failure: String?, actions: ExportActions) {
    val settings = state.choices.coerce(project.export)
    val change = actions.onSettingsChange
    Text(stringResource(R.string.export_title), style = MaterialTheme.typography.titleLarge)
    Text(
        summary(project, settings),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
    )

    SegmentedChoice(
        title = stringResource(R.string.export_resolution),
        options = state.choices.resolutions,
        selected = settings.resolution,
        label = { stringResource(it.label) },
        onSelect = { change(settings.copy(resolution = it)) },
    )
    SegmentedChoice(
        title = stringResource(R.string.export_frame_rate),
        options = FrameRateCap.entries,
        selected = settings.frameRate,
        label = { stringResource(R.string.export_fps, it.fps) },
        onSelect = { change(settings.copy(frameRate = it)) },
    )
    SegmentedChoice(
        title = stringResource(R.string.export_quality),
        options = Quality.entries,
        selected = settings.quality,
        label = { stringResource(it.label) },
        onSelect = { change(settings.copy(quality = it)) },
    )
    if (state.choices.codecs.size > 1) {
        SegmentedChoice(
            title = stringResource(R.string.export_format),
            options = state.choices.codecs,
            selected = settings.codec,
            label = { stringResource(it.label) },
            onSelect = { change(settings.copy(codec = it)) },
        )
        Text(
            stringResource(if (settings.codec == VideoCodec.HEVC) R.string.export_codec_hevc_hint else R.string.export_codec_h264_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
    }

    if (failure != null) {
        Row(
            Modifier
                .padding(top = 20.dp)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(12.dp))
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
            Column(Modifier.padding(start = 12.dp)) {
                Text(
                    stringResource(R.string.export_failed_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(failure, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
    }

    Button(
        onClick = actions.onExport,
        modifier = Modifier
            .padding(top = 24.dp)
            .fillMaxWidth()
            .height(52.dp),
    ) {
        Text(stringResource(if (failure != null) R.string.action_try_again else R.string.action_export))
    }
}

/** A setting with a few options, side by side, under its [title]. */
@Composable
internal fun <T> SegmentedChoice(
    title: String,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
) {
    Text(
        title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 20.dp, bottom = 8.dp),
    )
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, option ->
            SegmentedButton(
                selected = option == selected,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = MaterialTheme.colorScheme.primary,
                    activeContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                label = { Text(label(option)) },
            )
        }
    }
}

@Composable
private fun ColumnScope.Running(progress: Float?, actions: ExportActions) {
    Text(stringResource(R.string.export_running_title), style = MaterialTheme.typography.titleLarge)
    Text(
        if (progress == null) {
            stringResource(R.string.export_preparing)
        } else {
            stringResource(R.string.export_percent, (progress * 100).roundToInt())
        },
        style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum"),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 16.dp),
    )
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    if (progress == null) {
        LinearProgressIndicator(
            Modifier
                .padding(top = 12.dp)
                .fillMaxWidth(),
            trackColor = track,
        )
    } else {
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .padding(top = 12.dp)
                .fillMaxWidth(),
            trackColor = track,
        )
    }
    Text(
        stringResource(R.string.export_running_hint),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 12.dp),
    )
    Row(
        Modifier
            .padding(top = 24.dp)
            .fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedButton(onClick = actions.onCancel, modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.export_cancel))
        }
        FilledTonalButton(onClick = actions.onClose, colors = neutralTonalColors(), modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.export_hide))
        }
    }
}

@Composable
private fun ColumnScope.Done(video: SavedVideo, actions: ExportActions) {
    Icon(
        Icons.Filled.CheckCircle,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .size(48.dp)
            .align(Alignment.CenterHorizontally),
    )
    Text(
        stringResource(R.string.export_done_title),
        style = MaterialTheme.typography.titleLarge,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .padding(top = 12.dp)
            .fillMaxWidth(),
    )
    Text(
        stringResource(R.string.export_done_body, "${Environment.DIRECTORY_MOVIES}/${stringResource(R.string.app_name)}"),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .padding(top = 4.dp)
            .fillMaxWidth(),
    )
    Text(
        video.displayName,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .padding(top = 2.dp)
            .fillMaxWidth(),
    )
    if (video.uri != null) {
        Row(
            Modifier
                .padding(top = 24.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(onClick = { actions.onOpen(video) }, modifier = Modifier.weight(1f).height(52.dp)) {
                Text(stringResource(R.string.action_open))
            }
            Button(onClick = { actions.onShare(video) }, modifier = Modifier.weight(1f).height(52.dp)) {
                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text(stringResource(R.string.action_share))
            }
        }
    }
    TextButton(
        onClick = actions.onClose,
        modifier = Modifier
            .padding(top = 8.dp)
            .align(Alignment.CenterHorizontally),
    ) {
        Text(stringResource(R.string.action_done))
    }
}

/** `1080 × 1920 · 0:17 · about 42 MB`: what the export will make. */
@Composable
private fun summary(project: VideoProject, settings: ExportSettings): String {
    val size = CanvasMath.outputSize(project.canvas.aspect, settings.resolution.shortEdge)
    val durationUs = project.durationUs
    val bitrate = ExportMath.videoBitrateBps(size, settings.frameRate.fps, settings.quality, settings.codec)
    val bytes = ExportMath.estimatedFileSizeBytes(durationUs, bitrate)
    return stringResource(
        R.string.export_summary,
        size.width,
        size.height,
        DurationFormat.formatUs(durationUs),
        Formatter.formatShortFileSize(LocalContext.current, bytes),
    )
}

/** The top bar's Export button. While an export runs, it shows the progress and opens the sheet again. */
@Composable
fun ExportButton(status: ExportStatus, onClick: () -> Unit, enabled: Boolean = true) {
    if (status is ExportStatus.Running) {
        FilledTonalButton(onClick = onClick, enabled = enabled, colors = neutralTonalColors(), contentPadding = CompactButtonPadding) {
            val progress = status.progress
            val track = MaterialTheme.colorScheme.outlineVariant
            if (progress == null) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, trackColor = track)
            } else {
                CircularProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    trackColor = track,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                if (progress == null) {
                    stringResource(R.string.action_export)
                } else {
                    stringResource(R.string.export_percent, (progress * 100).roundToInt())
                },
            )
        }
    } else {
        Button(onClick = onClick, enabled = enabled, contentPadding = CompactButtonPadding) {
            Text(stringResource(R.string.action_export))
        }
    }
}

internal val CompactButtonPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)

/** A quiet button for secondary actions: the theme's tonal color is the orange accent, which competes with the green. */
@Composable
private fun neutralTonalColors() = ButtonDefaults.filledTonalButtonColors(
    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
    contentColor = MaterialTheme.colorScheme.onSurface,
)

private val Resolution.label: Int
    get() = when (this) {
        Resolution.P720 -> R.string.export_resolution_720
        Resolution.P1080 -> R.string.export_resolution_1080
        Resolution.P2160 -> R.string.export_resolution_4k
    }

private val Quality.label: Int
    get() = when (this) {
        Quality.STANDARD -> R.string.export_quality_standard
        Quality.HIGH -> R.string.export_quality_high
    }

private val VideoCodec.label: Int
    get() = when (this) {
        VideoCodec.H264 -> R.string.export_codec_h264
        VideoCodec.HEVC -> R.string.export_codec_hevc
    }
