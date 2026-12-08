package io.github.sophanitkeo.editingapp.feature.photoeditor

import android.os.Environment
import androidx.annotation.StringRes
import androidx.compose.foundation.background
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
import io.github.sophanitkeo.editingapp.core.model.PhotoExportSettings
import io.github.sophanitkeo.editingapp.core.model.PhotoFormat
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.photo.PhotoGeometry
import io.github.sophanitkeo.editingapp.export.SavedPhoto
import io.github.sophanitkeo.editingapp.feature.videoeditor.SegmentedChoice
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.ValueSlider
import io.github.sophanitkeo.editingapp.photo.PhotoExportFailure
import kotlin.math.roundToInt

/** Everything the photo export sheet can ask for. Defaults do nothing, for previews and tests. */
class PhotoExportActions(
    val onSettingsChange: (PhotoExportSettings) -> Unit = {},
    val onExport: () -> Unit = {},
    val onShare: (SavedPhoto) -> Unit = {},
    val onOpen: (SavedPhoto) -> Unit = {},
    val onClose: () -> Unit = {},
)

/** The photo export sheet: pick the format and quality, save the photo in the gallery, then share it. */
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
            PhotoExportStatus.Idle -> Settings(project, failure = null, saving = false, actions)
            PhotoExportStatus.Saving -> Settings(project, failure = null, saving = true, actions)
            is PhotoExportStatus.Failed -> Settings(project, stringResource(status.failure.message), saving = false, actions)
            is PhotoExportStatus.Done -> Done(status.photo, actions)
        }
    }
}

@Composable
private fun ColumnScope.Settings(project: PhotoProject, failure: String?, saving: Boolean, actions: PhotoExportActions) {
    val settings = project.export
    val size = PhotoGeometry.exportSize(project)
    Text(stringResource(R.string.photo_export_title), style = MaterialTheme.typography.titleLarge)
    Text(
        stringResource(R.string.photo_export_size, size.width, size.height),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
    )

    SegmentedChoice(
        title = stringResource(R.string.export_format),
        options = PhotoFormat.entries,
        selected = settings.format,
        label = { stringResource(it.label) },
        onSelect = { actions.onSettingsChange(settings.copy(format = it)) },
    )
    if (settings.format == PhotoFormat.JPEG) {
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
        stringResource(if (settings.format == PhotoFormat.JPEG) R.string.photo_export_jpeg_hint else R.string.photo_export_png_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp),
    )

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
                    stringResource(R.string.photo_export_failed_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(failure, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
    }

    Button(
        onClick = actions.onExport,
        enabled = !saving,
        modifier = Modifier
            .padding(top = 24.dp)
            .fillMaxWidth()
            .height(52.dp),
    ) {
        if (saving) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = LocalContentColor.current)
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.photo_export_saving))
        } else {
            Text(stringResource(if (failure != null) R.string.action_try_again else R.string.action_export))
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
        stringResource(R.string.photo_export_done_title),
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
    }

private val PhotoExportFailure.message: Int
    @StringRes get() = when (this) {
        PhotoExportFailure.UNREADABLE -> R.string.photo_export_failed_unreadable
        PhotoExportFailure.NOT_SAVED -> R.string.photo_export_failed_storage
        PhotoExportFailure.STORAGE_PERMISSION -> R.string.photo_export_failed_permission
        PhotoExportFailure.UNKNOWN -> R.string.photo_export_failed_unknown
    }
