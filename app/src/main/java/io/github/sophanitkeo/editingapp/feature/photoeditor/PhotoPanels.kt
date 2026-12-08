package io.github.sophanitkeo.editingapp.feature.photoeditor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesomeMosaic
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.PhotoFilter
import androidx.compose.material.icons.filled.Rotate90DegreesCw
import androidx.compose.material.icons.filled.Scoreboard
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.CropAspect
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.photo.PhotoEdits
import io.github.sophanitkeo.editingapp.core.photo.PhotoGeometry
import io.github.sophanitkeo.editingapp.core.photo.PhotoScene
import io.github.sophanitkeo.editingapp.core.photo.PhotoTemplate
import io.github.sophanitkeo.editingapp.core.photo.PhotoTemplates
import io.github.sophanitkeo.editingapp.feature.videoeditor.ToolButton
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.ChoiceChip
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.PanelFrame
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.ToolDivider
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.ToolRow
import io.github.sophanitkeo.editingapp.photo.DecodedPhoto
import io.github.sophanitkeo.editingapp.render.OverlayRenderer

/** What the photo editor's tool bar can do. Defaults do nothing, for previews and tests. */
class PhotoTools(
    val onCrop: () -> Unit = {},
    val onLook: () -> Unit = {},
    val onTemplates: () -> Unit = {},
    val onText: () -> Unit = {},
    val onScore: () -> Unit = {},
    val onStats: () -> Unit = {},
    val onStickers: () -> Unit = {},
)

@Composable
fun PhotoToolbar(tools: PhotoTools, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ToolButton(Icons.Filled.AutoAwesomeMosaic, R.string.tool_templates, tools.onTemplates, enabled = true)
        ToolButton(Icons.Filled.Crop, R.string.tool_crop, tools.onCrop, enabled = true)
        ToolButton(Icons.Filled.PhotoFilter, R.string.tool_look, tools.onLook, enabled = true)
        ToolButton(Icons.Filled.TextFields, R.string.tool_text, tools.onText, enabled = true)
        ToolButton(Icons.Filled.Scoreboard, R.string.tool_score, tools.onScore, enabled = true)
        ToolButton(Icons.Filled.Insights, R.string.tool_stats, tools.onStats, enabled = true)
        ToolButton(Icons.Filled.EmojiEvents, R.string.tool_stickers, tools.onStickers, enabled = true)
    }
}

/** What the crop panel can ask for. Defaults do nothing, for previews and tests. */
class CropPanelActions(
    val onAspect: (CropAspect) -> Unit = {},
    val onRotate: () -> Unit = {},
    val onFlip: () -> Unit = {},
    val onReset: () -> Unit = {},
    val onDone: () -> Unit = {},
)

/** Turning, mirroring and the crop's shape. The crop box itself is on the photo. */
@Composable
fun CropPanel(project: PhotoProject, actions: CropPanelActions, modifier: Modifier = Modifier) {
    val changed = PhotoEdits.resetGeometry(project) != project
    PanelFrame(
        tabs = listOf(R.string.panel_tab_crop),
        tab = 0,
        onTab = {},
        onDone = actions.onDone,
        modifier = modifier,
        actions = {
            TextButton(onClick = actions.onReset, enabled = changed) { Text(stringResource(R.string.action_reset)) }
        },
    ) {
        ToolRow {
            ToolButton(Icons.Filled.Rotate90DegreesCw, R.string.action_rotate, actions.onRotate, enabled = true)
            ToolButton(Icons.Filled.Flip, R.string.action_flip, actions.onFlip, enabled = true)
            ToolDivider()
            // The row scrolls; the shape in use is kept in view.
            val shown = remember { BringIntoViewRequester() }
            LaunchedEffect(project.crop.aspect) { shown.bringIntoView() }
            CropAspect.entries.forEach { aspect ->
                val selected = project.crop.aspect == aspect
                ChoiceChip(
                    selected = selected,
                    label = aspectLabel(aspect),
                    onClick = { actions.onAspect(aspect) },
                    modifier = if (selected) Modifier.bringIntoViewRequester(shown) else Modifier,
                )
            }
        }
    }
}

@Composable
private fun aspectLabel(aspect: CropAspect): String = when (aspect) {
    CropAspect.FREE -> stringResource(R.string.crop_free)
    CropAspect.ORIGINAL -> stringResource(R.string.crop_original)
    else -> "${aspect.width}:${aspect.height}"
}

/** What the templates panel can ask for. Defaults do nothing, for previews and tests. */
class TemplatesPanelActions(
    val onTemplate: (PhotoTemplate) -> Unit = {},
    val onDone: () -> Unit = {},
)

/**
 * The templates, the ones made for the photo's sport first, each shown on the photo. [selected] is the one on the
 * photo as it was laid out; tapping it again takes it away.
 */
@Composable
fun TemplatesPanel(
    project: PhotoProject,
    photo: DecodedPhoto?,
    selected: PhotoTemplate?,
    units: UnitSystem,
    renderer: OverlayRenderer?,
    actions: TemplatesPanelActions,
    modifier: Modifier = Modifier,
) {
    PanelFrame(
        tabs = listOf(R.string.panel_tab_templates),
        tab = 0,
        onTab = {},
        onDone = actions.onDone,
        modifier = modifier,
    ) {
        Column {
            ToolRow {
                PhotoTemplates.forSport(project.sport).forEach { template ->
                    TemplateTile(
                        template = template,
                        project = project,
                        photo = photo,
                        units = units,
                        renderer = renderer,
                        selected = template == selected,
                        onClick = { actions.onTemplate(template) },
                    )
                }
            }
            Text(
                stringResource(R.string.templates_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
    }
}

/** A template drawn small on the photo, as cropped, with its name under it. */
@Composable
private fun TemplateTile(
    template: PhotoTemplate,
    project: PhotoProject,
    photo: DecodedPhoto?,
    units: UnitSystem,
    renderer: OverlayRenderer?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val resources = LocalResources.current
    val aspect = PhotoGeometry.shownAspect(project)
    val scene = remember(template, project.sport, aspect, units, resources) {
        val words = TemplateText.words(resources, project.sport)
        val overlays = PhotoTemplates.overlays(template, project.sport, aspect, units, words) { "preview" }
        PhotoScene.of(project.copy(overlays = overlays))
    }
    val color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    val longSide = 84.dp
    Column(
        Modifier
            .width(longSide + 12.dp)
            .clip(RoundedCornerShape(10.dp))
            .selectable(selected = selected, role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(longSide), contentAlignment = Alignment.Center) {
            val shape = RoundedCornerShape(6.dp)
            Box(
                Modifier
                    .size(if (aspect >= 1f) longSide else longSide * aspect, if (aspect >= 1f) longSide / aspect else longSide)
                    .clip(shape)
                    .background(Color.Black)
                    .border(if (selected) 2.dp else 1.dp, if (selected) color else MaterialTheme.colorScheme.outlineVariant, shape),
            ) {
                if (photo != null) PhotoCanvas(photo, project, Modifier.fillMaxSize())
                if (renderer != null) OverlayPicture(scene, renderer, Modifier.fillMaxSize())
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(TemplateText.nameRes(template)),
            style = MaterialTheme.typography.labelMedium,
            color = color,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

