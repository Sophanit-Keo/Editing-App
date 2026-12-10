package io.github.sophanitkeo.editingapp.feature.photoeditor

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Scoreboard
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.BadgeOverlay
import io.github.sophanitkeo.editingapp.core.model.ImageOverlay
import io.github.sophanitkeo.editingapp.core.model.MediaOverlay
import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.RaceClockOverlay
import io.github.sophanitkeo.editingapp.core.model.RouteOverlay
import io.github.sophanitkeo.editingapp.core.model.RouteStickerOverlay
import io.github.sophanitkeo.editingapp.core.model.RouteStyle
import io.github.sophanitkeo.editingapp.core.model.ScoreboardOverlay
import io.github.sophanitkeo.editingapp.core.model.StatsOverlay
import io.github.sophanitkeo.editingapp.core.model.StickerOverlay
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.photo.PhotoLayers
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.OverlayNames
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.PanelFrame
import io.github.sophanitkeo.editingapp.render.OverlayIcons
import kotlin.math.roundToInt

/** What the Layers panel can ask for. Defaults do nothing, for previews and tests. */
class LayersPanelActions(
    /** Opens an overlay's own panel, to change it. */
    val onSelect: (overlayId: String) -> Unit = {},
    /** Draws an overlay at [toIndex] of the photo's overlays, 0 being the bottom. */
    val onReorder: (overlayId: String, toIndex: Int) -> Unit = { _, _ -> },
    val onHidden: (overlayId: String, hidden: Boolean) -> Unit = { _, _ -> },
    val onLocked: (overlayId: String, locked: Boolean) -> Unit = { _, _ -> },
    /** Pick photos to add on the photo as layers. */
    val onAddPhotos: () -> Unit = {},
    val onDone: () -> Unit = {},
)

/**
 * Everything on the photo, top first: drag a row by its handle to draw it above or below the others, hide it for now,
 * or lock it in place so fingers on the photo pass through it. Tapping a row opens the overlay's own panel. The photo
 * itself is the bottom row, always. Photos added on it show small, from [thumbnail], once their pictures are made.
 */
@Composable
fun LayersPanel(
    project: PhotoProject,
    actions: LayersPanelActions,
    modifier: Modifier = Modifier,
    thumbnail: (ImageOverlay) -> Bitmap? = { null },
) {
    val layers = PhotoLayers.topFirst(project)
    PanelFrame(
        tabs = listOf(R.string.panel_tab_layers),
        tab = 0,
        onTab = {},
        onDone = actions.onDone,
        modifier = modifier,
        actions = {
            TextButton(onClick = actions.onAddPhotos) {
                Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.layers_add_photos))
            }
        },
    ) {
        Column(Modifier.fillMaxWidth()) {
            Text(
                stringResource(if (layers.isEmpty()) R.string.layers_empty else R.string.layers_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            if (layers.isNotEmpty()) LayerList(project, layers, actions, thumbnail)
            PhotoRow()
        }
    }
}

/** The overlays, top first, in a list that scrolls when there are many. A row is dragged by its handle. */
@Composable
private fun LayerList(
    project: PhotoProject,
    layers: List<OverlayItem>,
    actions: LayersPanelActions,
    thumbnail: (ImageOverlay) -> Bitmap?,
) {
    val resources = LocalResources.current
    val rowHeight = with(LocalDensity.current) { RowHeight.toPx() }
    // A drag started on an earlier list ends on the latest one.
    val current by rememberUpdatedState(layers)
    val onReorder by rememberUpdatedState(actions.onReorder)
    var dragged by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }

    /** Where the dragged row would land: its index in [current], top first. */
    fun landing(from: Int): Int = (from + (offset / rowHeight).roundToInt()).coerceIn(0, current.lastIndex)

    /** Moves the overlay at [from] to [to], both counted from the top of the list. */
    fun move(overlayId: String, from: Int, to: Int) {
        if (from != to) onReorder(overlayId, current.lastIndex - to)
    }

    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(max = ListMaxHeight)
            .verticalScroll(rememberScrollState()),
    ) {
        val draggedIndex = dragged?.let { id -> layers.indexOfFirst { it.id == id } } ?: -1
        val target = if (draggedIndex < 0) -1 else landing(draggedIndex)
        layers.forEachIndexed { index, overlay ->
            key(overlay.id) {
                val isDragged = index == draggedIndex
                // The others make room where the dragged row would land.
                val shift = when {
                    draggedIndex < 0 || isDragged -> 0f
                    index in (draggedIndex + 1)..target -> -rowHeight
                    index in target until draggedIndex -> rowHeight
                    else -> 0f
                }
                val shown by animateFloatAsState(
                    targetValue = shift,
                    animationSpec = if (dragged == null) snap() else spring(),
                    label = "layer shift",
                )
                val name = OverlayNames.label(overlay, resources)
                LayerRow(
                    overlay = overlay,
                    name = name,
                    thumbnail = (overlay as? ImageOverlay)?.let(thumbnail),
                    hidden = PhotoLayers.isHidden(project, overlay.id),
                    locked = PhotoLayers.isLocked(project, overlay.id),
                    onSelect = { actions.onSelect(overlay.id) },
                    onHidden = { actions.onHidden(overlay.id, it) },
                    onLocked = { actions.onLocked(overlay.id, it) },
                    onMoveUp = if (index > 0) ({ move(overlay.id, index, index - 1) }) else null,
                    onMoveDown = if (index < layers.lastIndex) ({ move(overlay.id, index, index + 1) }) else null,
                    handle = {
                        DragHandle(
                            Modifier.pointerInput(overlay.id) {
                                detectVerticalDragGestures(
                                    onDragStart = {
                                        dragged = overlay.id
                                        offset = 0f
                                    },
                                    onDragEnd = {
                                        val from = current.indexOfFirst { it.id == overlay.id }
                                        if (from >= 0) move(overlay.id, from, landing(from))
                                        dragged = null
                                        offset = 0f
                                    },
                                    onDragCancel = {
                                        dragged = null
                                        offset = 0f
                                    },
                                    onVerticalDrag = { change, amount ->
                                        change.consume()
                                        offset += amount
                                    },
                                )
                            },
                        )
                    },
                    modifier = if (isDragged) {
                        Modifier
                            .zIndex(1f)
                            .graphicsLayer {
                                translationY = offset
                                shadowElevation = 8.dp.toPx()
                            }
                    } else {
                        Modifier.graphicsLayer { translationY = shown }
                    },
                )
            }
        }
    }
}

@Composable
private fun LayerRow(
    overlay: OverlayItem,
    name: String,
    thumbnail: Bitmap?,
    hidden: Boolean,
    locked: Boolean,
    onSelect: () -> Unit,
    onHidden: (Boolean) -> Unit,
    onLocked: (Boolean) -> Unit,
    onMoveUp: (() -> Unit)?,
    onMoveDown: (() -> Unit)?,
    handle: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hiddenText = stringResource(R.string.layers_hidden)
    val lockedText = stringResource(R.string.layers_locked)
    val moveUp = stringResource(R.string.layers_move_up)
    val moveDown = stringResource(R.string.layers_move_down)
    val faded = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier
            .fillMaxWidth()
            .height(RowHeight)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(enabled = !hidden, onClick = onSelect)
            .semantics {
                val state = listOfNotNull(hiddenText.takeIf { hidden }, lockedText.takeIf { locked }).joinToString(", ")
                if (state.isNotEmpty()) stateDescription = state
                customActions = listOfNotNull(
                    onMoveUp?.let { move -> CustomAccessibilityAction(moveUp) { move(); true } },
                    onMoveDown?.let { move -> CustomAccessibilityAction(moveDown) { move(); true } },
                )
            }
            .padding(end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        handle()
        if (thumbnail != null) {
            Thumbnail(thumbnail, faded = hidden)
            Spacer(Modifier.width(4.dp))
        } else {
            Icon(
                kindIcon(overlay),
                contentDescription = null,
                tint = if (hidden) faded else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(12.dp))
        }
        Text(
            name,
            style = MaterialTheme.typography.bodyLarge,
            color = if (hidden) faded else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = { onHidden(!hidden) }) {
            Icon(
                if (hidden) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                contentDescription = stringResource(if (hidden) R.string.layers_show else R.string.layers_hide, name),
                tint = if (hidden) MaterialTheme.colorScheme.primary else faded,
            )
        }
        IconButton(onClick = { onLocked(!locked) }) {
            Icon(
                if (locked) Icons.Filled.Lock else Icons.Filled.LockOpen,
                contentDescription = stringResource(if (locked) R.string.layers_unlock else R.string.layers_lock, name),
                tint = if (locked) MaterialTheme.colorScheme.primary else faded,
            )
        }
    }
}

/** A photo added on the photo, small, as it's drawn there. */
@Composable
private fun Thumbnail(bitmap: Bitmap, faded: Boolean) {
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    Image(
        image,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        alpha = if (faded) 0.38f else 1f,
        modifier = Modifier.size(28.dp),
    )
}

/** What a row is dragged by. For fingers only: screen readers move rows with the row's actions. */
@Composable
private fun DragHandle(modifier: Modifier = Modifier) {
    Icon(
        Icons.Filled.DragIndicator,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .size(48.dp)
            .padding(12.dp),
    )
}

/** The photo, under everything: it can't move. */
@Composable
private fun PhotoRow() {
    Row(
        Modifier
            .fillMaxWidth()
            .height(RowHeight)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(48.dp))
        Icon(
            Icons.Filled.Image,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column {
            Text(stringResource(R.string.layers_photo), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(R.string.layers_photo_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** What kind of overlay a row lists, at a glance. */
private fun kindIcon(overlay: OverlayItem): ImageVector = when (overlay) {
    is TextOverlay -> Icons.Filled.TextFields
    is ScoreboardOverlay -> Icons.Filled.Scoreboard
    is StatsOverlay -> Icons.Filled.Insights
    is RaceClockOverlay -> Icons.Filled.Timer
    is BadgeOverlay -> Icons.AutoMirrored.Filled.Label
    is StickerOverlay -> OverlayIcons.vector(overlay.icon)
    is RouteOverlay -> if (overlay.style == RouteStyle.ELEVATION) Icons.Filled.Landscape else Icons.Filled.Map
    is RouteStickerOverlay -> Icons.Filled.Route
    is ImageOverlay -> if (overlay.cutOut) Icons.Filled.Person else Icons.Filled.Photo
    // Photos don't have these, but a project could, from a newer version of the app.
    is MediaOverlay -> if (overlay.isVideo) Icons.Filled.Movie else Icons.Filled.Photo
}

private val RowHeight = 52.dp

/** About four and a half rows: the half shows there's more. */
private val ListMaxHeight = 236.dp
