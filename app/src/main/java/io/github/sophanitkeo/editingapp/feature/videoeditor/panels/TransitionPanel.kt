package io.github.sophanitkeo.editingapp.feature.videoeditor.panels

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Cached
import androidx.compose.material.icons.filled.DoubleArrow
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Gradient
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.Transition
import io.github.sophanitkeo.editingapp.core.model.TransitionType
import io.github.sophanitkeo.editingapp.core.render.TransitionMath
import kotlin.math.roundToLong

/** What the transition panel can ask for. Defaults do nothing, for previews and tests. */
class TransitionPanelActions(
    /** A transition from a tap, or a plain cut (null): one undo step. */
    val onPick: (TransitionType?) -> Unit = {},
    /** The length while a finger moves the slider: one undo step per gesture, ended by [onLengthFinished]. */
    val onLength: (durationUs: Long) -> Unit = {},
    val onLengthFinished: () -> Unit = {},
    val onApplyToAll: () -> Unit = {},
    val onDone: () -> Unit = {},
)

/** What the editor calls each transition, and the icon it shows for it. Null is a plain cut. */
object TransitionNames {
    @StringRes
    fun nameRes(type: TransitionType?): Int = when (type) {
        null -> R.string.transition_none
        TransitionType.FADE -> R.string.transition_fade
        TransitionType.FLASH -> R.string.transition_flash
        TransitionType.ZOOM -> R.string.transition_zoom
        TransitionType.WHIP -> R.string.transition_whip
        TransitionType.SPIN -> R.string.transition_spin
        TransitionType.BLUR -> R.string.transition_blur
    }

    fun icon(type: TransitionType?): ImageVector = when (type) {
        null -> Icons.Filled.Block
        TransitionType.FADE -> Icons.Filled.Gradient
        TransitionType.FLASH -> Icons.Filled.FlashOn
        TransitionType.ZOOM -> Icons.Filled.ZoomIn
        TransitionType.WHIP -> Icons.Filled.DoubleArrow
        TransitionType.SPIN -> Icons.Filled.Cached
        TransitionType.BLUR -> Icons.Filled.BlurOn
    }
}

/** Two triangles pointing at each other across a cut: the mark of a transition, as on the timeline's cuts. */
val TransitionIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "Transition",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).path(fill = SolidColor(Color.Black)) {
        moveTo(3f, 5f)
        lineTo(11f, 12f)
        lineTo(3f, 19f)
        close()
        moveTo(21f, 5f)
        lineTo(13f, 12f)
        lineTo(21f, 19f)
        close()
    }.build()
}

/**
 * The cut from [clip] into [next]: a tile for each transition and one for a plain cut, then the transition's length.
 * A transition longer than the two clips allow plays shorter, and the panel says so.
 */
@Composable
fun TransitionPanel(clip: Clip, next: Clip, actions: TransitionPanelActions, modifier: Modifier = Modifier) {
    val transition = clip.transition
    PanelFrame(
        tabs = listOf(R.string.panel_transition),
        tab = 0,
        onTab = {},
        onDone = actions.onDone,
        modifier = modifier,
        actions = {
            TextButton(onClick = actions.onApplyToAll) { Text(stringResource(R.string.transition_apply_all)) }
        },
    ) {
        Column {
            ToolRow {
                TransitionTile(type = null, selected = transition == null) { actions.onPick(null) }
                TransitionType.entries.forEach { type ->
                    TransitionTile(type, selected = transition?.type == type) { actions.onPick(type) }
                }
            }
            if (transition != null) {
                LabeledSlider(
                    label = stringResource(R.string.transition_length),
                    value = transition.durationUs.toFloat(),
                    valueText = seconds(transition.durationUs),
                    onValueChange = { actions.onLength(TransitionLength.fromSlider(it)) },
                    onValueChangeFinished = actions.onLengthFinished,
                    valueRange = Transition.MIN_DURATION_US.toFloat()..Transition.MAX_DURATION_US.toFloat(),
                )
                val plays = TransitionMath.effective(clip, next)
                if (plays != null && plays.durationUs < transition.clamped().durationUs) {
                    Text(
                        stringResource(R.string.transition_shortened, seconds(plays.durationUs)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
        }
    }
}

/** The length slider's steps. */
object TransitionLength {
    /** A tenth of a second. */
    private const val STEP_US = 100_000L

    /** The length at a slider value, in tenths of a second, within the lengths a transition can have. */
    fun fromSlider(value: Float): Long =
        ((value / STEP_US).roundToLong() * STEP_US).coerceIn(Transition.MIN_DURATION_US, Transition.MAX_DURATION_US)
}

@Composable
private fun TransitionTile(type: TransitionType?, selected: Boolean, onClick: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(8.dp)
    Column(
        Modifier
            .width(TileWidth)
            .clip(shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(48.dp)
                .background(if (selected) accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant, shape)
                .then(if (selected) Modifier.border(2.dp, accent, shape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                TransitionNames.icon(type),
                contentDescription = null,
                tint = if (selected) accent else MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(TransitionNames.nameRes(type)),
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

private val TileWidth = 60.dp

@Composable
private fun seconds(us: Long): String {
    val locale = LocalLocale.current.platformLocale
    return stringResource(R.string.transition_seconds, String.format(locale, "%.1f", us / 1_000_000.0))
}
