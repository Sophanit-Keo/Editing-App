package io.github.sophanitkeo.editingapp.feature.videoeditor

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.Easing
import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.timeline.MotionEdits

/** What the keyframe buttons can ask for. Defaults do nothing, for previews and tests. */
class KeyframeActions(
    val onAdd: () -> Unit = {},
    val onRemove: () -> Unit = {},
    val onClear: () -> Unit = {},
    val onEasing: (Easing) -> Unit = {},
    val onPrevious: () -> Unit = {},
    val onNext: () -> Unit = {},
)

/**
 * The selected overlay's keyframes at the playhead: go to the one before, add one or open the one there, go to the
 * one after. The middle button is a solid diamond on a keyframe: its menu removes it or changes how it eases into the
 * next one. [playheadUs] is read as it changes, so the buttons follow playback without the screen recomposing.
 */
@Composable
fun KeyframeTools(overlay: OverlayItem, playheadUs: () -> Long, actions: KeyframeActions, modifier: Modifier = Modifier) {
    val keyframe by remember(overlay) {
        derivedStateOf { playheadUs().let { at -> if (overlay.isVisibleAt(at)) MotionEdits.keyframeAt(overlay, at) else null } }
    }
    val showing by remember(overlay) { derivedStateOf { overlay.isVisibleAt(playheadUs()) } }
    val hasPrevious by remember(overlay) { derivedStateOf { MotionEdits.previousKeyframeUs(overlay, playheadUs()) != null } }
    val hasNext by remember(overlay) { derivedStateOf { MotionEdits.nextKeyframeUs(overlay, playheadUs()) != null } }
    var menuOpen by remember { mutableStateOf(false) }
    val current = keyframe
    // The menu is about the keyframe at the playhead: once the playhead leaves it, the menu is done.
    LaunchedEffect(current == null) { if (current == null) menuOpen = false }

    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = actions.onPrevious, enabled = hasPrevious) {
            Icon(KeyframeIcons.Previous, contentDescription = stringResource(R.string.keyframe_previous))
        }
        Box {
            IconButton(
                onClick = { if (current == null) actions.onAdd() else menuOpen = true },
                enabled = showing,
            ) {
                Icon(
                    if (current == null) KeyframeIcons.Add else KeyframeIcons.Diamond,
                    contentDescription = stringResource(if (current == null) R.string.keyframe_add else R.string.keyframe_menu),
                    tint = if (current != null && showing) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                )
            }
            DropdownMenu(expanded = menuOpen && current != null, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.keyframe_remove)) },
                    onClick = {
                        menuOpen = false
                        actions.onRemove()
                    },
                )
                HorizontalDivider()
                Text(
                    stringResource(R.string.keyframe_easing),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
                Easing.entries.forEach { easing ->
                    val chosen = current?.easing == easing
                    DropdownMenuItem(
                        text = { Text(stringResource(easingLabel(easing))) },
                        leadingIcon = {
                            if (chosen) Icon(Icons.Filled.Check, contentDescription = null) else Spacer(Modifier.size(24.dp))
                        },
                        onClick = {
                            menuOpen = false
                            if (!chosen) actions.onEasing(easing)
                        },
                    )
                }
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.keyframe_clear)) },
                    onClick = {
                        menuOpen = false
                        actions.onClear()
                    },
                )
            }
        }
        IconButton(onClick = actions.onNext, enabled = hasNext) {
            Icon(KeyframeIcons.Next, contentDescription = stringResource(R.string.keyframe_next))
        }
    }
}

@StringRes
internal fun easingLabel(easing: Easing): Int = when (easing) {
    Easing.LINEAR -> R.string.easing_linear
    Easing.EASE_IN -> R.string.easing_in
    Easing.EASE_OUT -> R.string.easing_out
    Easing.SMOOTH -> R.string.easing_smooth
    Easing.HOLD -> R.string.easing_hold
}

/** Keyframes are diamonds, as in other video editors. */
object KeyframeIcons {
    /** A solid diamond: a keyframe. */
    val Diamond: ImageVector = icon("Keyframe") {
        path(fill = SolidColor(Color.Black)) { diamond(12f, 12f, 7f) }
    }

    /** An outlined diamond with a plus: add a keyframe. */
    val Add: ImageVector = icon("AddKeyframe") {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineJoin = StrokeJoin.Round) {
            diamond(10.5f, 12f, 6.5f)
        }
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f) {
            moveTo(19.5f, 3f)
            lineTo(19.5f, 9f)
            moveTo(16.5f, 6f)
            lineTo(22.5f, 6f)
        }
    }

    /** A small diamond after an arrow pointing back: the keyframe before. */
    val Previous: ImageVector = icon("PreviousKeyframe") {
        path(fill = SolidColor(Color.Black)) { diamond(16f, 12f, 4.5f) }
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineJoin = StrokeJoin.Round) {
            moveTo(9f, 6.5f)
            lineTo(3.5f, 12f)
            lineTo(9f, 17.5f)
        }
    }

    /** A small diamond before an arrow pointing on: the keyframe after. */
    val Next: ImageVector = icon("NextKeyframe") {
        path(fill = SolidColor(Color.Black)) { diamond(8f, 12f, 4.5f) }
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineJoin = StrokeJoin.Round) {
            moveTo(15f, 6.5f)
            lineTo(20.5f, 12f)
            lineTo(15f, 17.5f)
        }
    }

    private fun icon(name: String, build: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .apply(build)
            .build()

    private fun PathBuilder.diamond(cx: Float, cy: Float, r: Float) {
        moveTo(cx, cy - r)
        lineTo(cx + r, cy)
        lineTo(cx, cy + r)
        lineTo(cx - r, cy)
        close()
    }
}
