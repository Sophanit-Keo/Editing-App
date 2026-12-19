package io.github.sophanitkeo.editingapp.feature.photoeditor

import android.os.Environment
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.GifStyle
import io.github.sophanitkeo.editingapp.core.model.PhotoExportSettings
import io.github.sophanitkeo.editingapp.core.model.PhotoFormat
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.photo.PhotoGeometry
import io.github.sophanitkeo.editingapp.core.photo.PhotoGif
import io.github.sophanitkeo.editingapp.export.SavedPhoto
import io.github.sophanitkeo.editingapp.feature.videoeditor.SegmentedChoice
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.ColorSwatches
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.ValueSlider
import io.github.sophanitkeo.editingapp.photo.PhotoExportFailure
import io.github.sophanitkeo.editingapp.photo.RouteGifExporter
import kotlin.math.roundToInt

/** Everything the photo export sheet can ask for. Defaults do nothing, for previews and tests. */
class PhotoExportActions(
    val onSettingsChange: (PhotoExportSettings) -> Unit = {},
    val onExport: () -> Unit = {},
    val onShare: (SavedPhoto) -> Unit = {},
    val onOpen: (SavedPhoto) -> Unit = {},
    val onClose: () -> Unit = {},
)

/**
 * The photo export sheet: pick the format and quality, save the photo in the gallery, then share it. With a watch
 * activity's route linked, it can be a GIF of the route drawing itself, over the photo or as a sticker alone.
 */
@Composable
fun PhotoExportSheetContent(
    project: PhotoProject,
    status: PhotoExportStatus,
    actions: PhotoExportActions,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
    ) {
        when (status) {
            PhotoExportStatus.Idle -> Settings(project, failure = null, progress = null, actions)
            PhotoExportStatus.Saving -> Settings(project, failure = null, progress = stringResource(R.string.photo_export_saving), actions)
            is PhotoExportStatus.Drawing -> Settings(
                project = project,
                failure = null,
                progress = if (status.frame == 0) {
                    stringResource(R.string.photo_export_saving)
                } else {
                    stringResource(R.string.photo_export_drawing, status.frame, status.frames)
                },
                actions = actions,
            )
            is PhotoExportStatus.Failed -> Settings(project, stringResource(status.failure.message), progress = null, actions)
            is PhotoExportStatus.Done -> Done(status.photo, actions)
        }
    }
}

/** The settings, then Save; [progress] says how saving goes while it does, and [failure] why it didn't. */
@Composable
private fun ColumnScope.Settings(project: PhotoProject, failure: String?, progress: String?, actions: PhotoExportActions) {
    val settings = project.export
    val format = PhotoGif.formatOf(project)
    val gif = format == PhotoFormat.GIF
    val seeThrough = gif && settings.gif.style == GifStyle.SEE_THROUGH
    // Over the photo, a GIF with nothing moving would be a still: it needs a route or a route sticker first.
    val stillGif = gif && !seeThrough && !PhotoGif.movesOverPhoto(project)
    Text(stringResource(R.string.photo_export_title), style = MaterialTheme.typography.titleLarge)
    // A sticker alone is as big as the sticker is.
    if (!seeThrough) {
        val size = if (gif) PhotoGif.overPhotoSize(project) else PhotoGeometry.exportSize(project)
        Text(
            stringResource(R.string.photo_export_size, size.width, size.height),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }

    SegmentedChoice(
        title = stringResource(R.string.export_format),
        options = if (PhotoGif.canMake(project)) PhotoFormat.entries else PhotoFormat.entries - PhotoFormat.GIF,
        selected = format,
        label = { stringResource(it.label) },
        onSelect = { actions.onSettingsChange(settings.copy(format = it)) },
    )
    if (format == PhotoFormat.JPEG) {
        Row(Modifier.padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.export_quality),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                settings.jpegQuality.toString(),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        ValueSlider(
            value = settings.jpegQuality.toFloat(),
            onValueChange = { actions.onSettingsChange(settings.copy(jpegQuality = it.roundToInt())) },
            onValueChangeFinished = {},
            valueRange = MIN_JPEG_QUALITY.toFloat()..100f,
        )
    }
    Text(
        stringResource(format.hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp),
    )
    if (gif) GifChoices(project, seeThrough, stillGif, actions)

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
                    stringResource(if (gif) R.string.photo_export_gif_failed_title else R.string.photo_export_failed_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(failure, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
    }

    Button(
        onClick = actions.onExport,
        enabled = progress == null && !stillGif,
        modifier = Modifier
            .padding(top = 24.dp)
            .fillMaxWidth()
            .height(52.dp),
    ) {
        if (progress != null) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = LocalContentColor.current)
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(progress)
        } else {
            Text(stringResource(if (failure != null) R.string.action_try_again else R.string.action_export))
        }
    }
}

/** A GIF's own settings: over the photo or the sticker alone, and the sticker's color. */
@Composable
private fun GifChoices(project: PhotoProject, seeThrough: Boolean, stillGif: Boolean, actions: PhotoExportActions) {
    val settings = project.export
    SegmentedChoice(
        title = stringResource(R.string.photo_gif_style),
        options = GifStyle.entries,
        selected = settings.gif.style,
        label = { stringResource(it.label) },
        onSelect = { actions.onSettingsChange(settings.copy(gif = settings.gif.copy(style = it))) },
    )
    Text(
        stringResource(if (seeThrough) R.string.photo_gif_see_through_hint else R.string.photo_gif_over_photo_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp),
    )
    if (seeThrough) {
        Text(
            stringResource(R.string.photo_gif_color),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 20.dp, bottom = 8.dp),
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ColorSwatches(
                selected = PhotoGif.sticker(project, UnitSystem.METRIC)?.color ?: Rgba.WHITE,
                onPick = { actions.onSettingsChange(settings.copy(gif = settings.gif.copy(color = it))) },
            )
        }
    }
    if (stillGif) {
        Row(
            Modifier
                .padding(top = 16.dp)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(12.dp))
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Route, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            Text(
                stringResource(R.string.photo_gif_needs_route),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
    }
}

@Composable
private fun ColumnScope.Done(photo: SavedPhoto, actions: PhotoExportActions) {
    Icon(
        Icons.Filled.CheckCircle,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .size(48.dp)
            .align(Alignment.CenterHorizontally),
    )
    Text(
        stringResource(if (photo.mimeType == RouteGifExporter.MIME_TYPE) R.string.photo_export_gif_done_title else R.string.photo_export_done_title),
        style = MaterialTheme.typography.titleLarge,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .padding(top = 12.dp)
            .fillMaxWidth(),
    )
    Text(
        stringResource(R.string.export_done_body, "${Environment.DIRECTORY_PICTURES}/${stringResource(R.string.app_name)}"),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .padding(top = 4.dp)
            .fillMaxWidth(),
    )
    Text(
        photo.displayName,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .padding(top = 2.dp)
            .fillMaxWidth(),
    )
    if (photo.uri != null) {
        Row(
            Modifier
                .padding(top = 24.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(onClick = { actions.onOpen(photo) }, modifier = Modifier.weight(1f).height(52.dp)) {
                Text(stringResource(R.string.action_open))
            }
            Button(onClick = { actions.onShare(photo) }, modifier = Modifier.weight(1f).height(52.dp)) {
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

/** JPEGs below this quality show their blocks: the slider starts here. */
private const val MIN_JPEG_QUALITY = 60

private val PhotoFormat.label: Int
    @StringRes get() = when (this) {
        PhotoFormat.JPEG -> R.string.photo_format_jpeg
        PhotoFormat.PNG -> R.string.photo_format_png
        PhotoFormat.GIF -> R.string.photo_format_gif
    }

private val PhotoFormat.hint: Int
    @StringRes get() = when (this) {
        PhotoFormat.JPEG -> R.string.photo_export_jpeg_hint
        PhotoFormat.PNG -> R.string.photo_export_png_hint
        PhotoFormat.GIF -> R.string.photo_export_gif_hint
    }

private val GifStyle.label: Int
    @StringRes get() = when (this) {
        GifStyle.OVER_PHOTO -> R.string.photo_gif_over_photo
        GifStyle.SEE_THROUGH -> R.string.photo_gif_see_through
    }

private val PhotoExportFailure.message: Int
    @StringRes get() = when (this) {
        PhotoExportFailure.UNREADABLE -> R.string.photo_export_failed_unreadable
        PhotoExportFailure.NOT_SAVED -> R.string.photo_export_failed_storage
        PhotoExportFailure.STORAGE_PERMISSION -> R.string.photo_export_failed_permission
        PhotoExportFailure.UNKNOWN -> R.string.photo_export_failed_unknown
        PhotoExportFailure.NO_ACTIVITY -> R.string.photo_export_failed_activity
    }
