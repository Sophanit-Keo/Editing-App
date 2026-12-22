package io.github.sophanitkeo.editingapp.feature.videoeditor.overlay

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.Animation
import io.github.sophanitkeo.editingapp.core.model.AnimationKind
import io.github.sophanitkeo.editingapp.core.model.LoopAnimation
import io.github.sophanitkeo.editingapp.core.model.LoopKind
import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.render.OverlayMotion
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.ChoiceChip
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.LabeledSlider
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.ToolRow
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** What the Animate tab of a video overlay's panel can ask for. Defaults do nothing, for previews and tests. */
class MotionActions(
    /** An animation in ([entering]) or out of the selected overlay: a [kind], or none (null). */
    val onPickAnimation: (entering: Boolean, kind: AnimationKind?) -> Unit = { _, _ -> },
    /** The length of an animation, as its slider moves. Continuous, until [onAnimationLengthFinished]. */
    val onAnimationLength: (entering: Boolean, durationUs: Long) -> Unit = { _, _ -> },
    val onAnimationLengthFinished: (entering: Boolean) -> Unit = {},
    val onPickLoop: (LoopKind?) -> Unit = {},
    /** How fast the repeating movement goes, as its slider moves. Continuous, until [onLoopSpeedFinished]. */
    val onLoopSpeed: (Float) -> Unit = {},
    val onLoopSpeedFinished: () -> Unit = {},
    /** How solid the overlay is at the playhead, as its slider moves. Continuous, until [onOpacityFinished]. */
    val onOpacity: (Float) -> Unit = {},
    val onOpacityFinished: () -> Unit = {},
)

/** The parts of an overlay's motion the Animate tab sets, one at a time. */
private enum class MotionPart(@StringRes val label: Int) {
    IN(R.string.motion_in),
    OUT(R.string.motion_out),
    LOOP(R.string.motion_loop),
    OPACITY(R.string.motion_opacity),
}

/**
 * How a video overlay moves: an animation in, one out, a movement it repeats, and how solid it is at the playhead.
 * With keyframes, opacity changes the keyframe at the playhead, as moving the overlay does.
 */
@Composable
internal fun MotionTab(
    overlay: OverlayItem,
    playheadUs: () -> Long,
    actions: MotionActions,
    /** While the video plays, the tiles stand still. */
    isPlaying: () -> Boolean = { false },
) {
    var part by rememberSaveable(overlay.id) { mutableStateOf(MotionPart.IN) }
    val motion = overlay.motion
    Column(Modifier.fillMaxWidth()) {
        ToolRow {
            MotionPart.entries.forEach { each ->
                val chosen = when (each) {
                    MotionPart.IN -> motion.enter?.let { animationLabel(it.kind) }
                    MotionPart.OUT -> motion.exit?.let { animationLabel(it.kind) }
                    MotionPart.LOOP -> motion.loop?.let { loopLabel(it.kind) }
                    MotionPart.OPACITY -> null
                }
                val label = stringResource(each.label)
                ChoiceChip(
                    selected = part == each,
                    label = chosen?.let { stringResource(R.string.motion_part_set, label, stringResource(it)) } ?: label,
                    onClick = { part = each },
                )
            }
        }
        when (part) {
            MotionPart.IN -> AnimationChoice(overlay, entering = true, motion.enter, actions, moving = !isPlaying())
            MotionPart.OUT -> AnimationChoice(overlay, entering = false, motion.exit, actions, moving = !isPlaying())
            MotionPart.LOOP -> LoopChoice(overlay, motion.loop, actions, moving = !isPlaying())
            MotionPart.OPACITY -> OpacitySlider(overlay, playheadUs, actions)
        }
    }
}

/** Tiles of the animations that suit [overlay], their names coming in or going as they do, and how long the chosen one takes. */
@Composable
private fun AnimationChoice(
    overlay: OverlayItem,
    entering: Boolean,
    current: Animation?,
    actions: MotionActions,
    moving: Boolean,
) {
    val resources = LocalResources.current
    val kinds = listOf(null) + OverlayMotion.kindsFor(overlay)
    val samples = remember(resources, kinds, entering) {
        kinds.map { kind ->
            val name = resources.getString(kind?.let(::animationLabel) ?: R.string.motion_none)
            MotionSample.ofAnimation(name, kind, entering)
        }
    }
    MotionTiles(
        samples = samples,
        chosen = kinds.indexOf(current?.kind).takeIf { it >= 0 },
        onPick = { actions.onPickAnimation(entering, kinds[it]) },
        tile = MotionTile,
        moving = moving,
    )
    if (current != null) {
        val seconds = current.durationUs / 1_000_000f
        val locale = LocalLocale.current.platformLocale
        LabeledSlider(
            label = stringResource(R.string.motion_length),
            value = seconds,
            valueText = stringResource(R.string.motion_seconds, String.format(locale, "%.1f", seconds)),
            onValueChange = { actions.onAnimationLength(entering, (it * 10).roundToInt() * 100_000L) },
            onValueChangeFinished = { actions.onAnimationLengthFinished(entering) },
            valueRange = Animation.MIN_DURATION_US / 1_000_000f..Animation.MAX_DURATION_US / 1_000_000f,
        )
    }
}

/** Tiles of the movements to repeat that suit [overlay], their names moving as they do, and how fast the chosen one goes. */
@Composable
private fun LoopChoice(overlay: OverlayItem, current: LoopAnimation?, actions: MotionActions, moving: Boolean) {
    val resources = LocalResources.current
    val kinds = listOf(null) + OverlayMotion.loopsFor(overlay)
    val samples = remember(resources, kinds) {
        kinds.map { MotionSample.ofLoop(resources.getString(it?.let(::loopLabel) ?: R.string.motion_none), it) }
    }
    MotionTiles(
        samples = samples,
        chosen = kinds.indexOf(current?.kind).takeIf { it >= 0 },
        onPick = { actions.onPickLoop(kinds[it]) },
        tile = MotionTile,
        moving = moving,
    )
    if (current != null) {
        val locale = LocalLocale.current.platformLocale
        LabeledSlider(
            label = stringResource(R.string.motion_speed),
            value = current.speed,
            valueText = stringResource(R.string.motion_times, speedText(current.speed, locale)),
            onValueChange = { actions.onLoopSpeed((it * 4).roundToInt() / 4f) },
            onValueChangeFinished = actions.onLoopSpeedFinished,
            valueRange = LoopAnimation.MIN_SPEED..LoopAnimation.MAX_SPEED,
        )
    }
}

private val MotionTile = DpSize(84.dp, 48.dp)

@Composable
private fun OpacitySlider(overlay: OverlayItem, playheadUs: () -> Long, actions: MotionActions) {
    val opacity by remember(overlay) { derivedStateOf { OverlayMotion.keyedAt(overlay, playheadUs()).opacity } }
    LabeledSlider(
        label = stringResource(R.string.motion_opacity),
        value = opacity,
        valueText = stringResource(R.string.motion_percent, (opacity * 100).roundToLong()),
        onValueChange = actions.onOpacity,
        onValueChangeFinished = actions.onOpacityFinished,
    )
    if (overlay.motion.hasKeyframes) {
        Text(
            stringResource(R.string.motion_opacity_keyframed),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}

/** A speed with as many decimals as it needs: 1, 1.5, 0.25. */
private fun speedText(speed: Float, locale: Locale): String =
    String.format(locale, "%.2f", speed).trimEnd('0').trimEnd('.', ',')

@StringRes
internal fun animationLabel(kind: AnimationKind): Int = when (kind) {
    AnimationKind.FADE -> R.string.animation_fade
    AnimationKind.SLIDE_UP -> R.string.animation_slide_up
    AnimationKind.SLIDE_DOWN -> R.string.animation_slide_down
    AnimationKind.SLIDE_LEFT -> R.string.animation_slide_left
    AnimationKind.SLIDE_RIGHT -> R.string.animation_slide_right
    AnimationKind.POP -> R.string.animation_pop
    AnimationKind.ZOOM -> R.string.animation_zoom
    AnimationKind.SPIN -> R.string.animation_spin
    AnimationKind.TYPEWRITER -> R.string.animation_typewriter
    AnimationKind.WIPE -> R.string.animation_wipe
    AnimationKind.LETTERS_RISE -> R.string.animation_letters_rise
    AnimationKind.LETTERS_DROP -> R.string.animation_letters_drop
    AnimationKind.LETTERS_POP -> R.string.animation_letters_pop
    AnimationKind.LETTERS_FLIP -> R.string.animation_letters_flip
    AnimationKind.LETTERS_SCATTER -> R.string.animation_letters_scatter
    AnimationKind.LETTERS_SPREAD -> R.string.animation_letters_spread
    AnimationKind.WORDS_RISE -> R.string.animation_words_rise
    AnimationKind.WORDS_SLAM -> R.string.animation_words_slam
    AnimationKind.GLITCH -> R.string.animation_glitch
}

@StringRes
internal fun loopLabel(kind: LoopKind): Int = when (kind) {
    LoopKind.PULSE -> R.string.loop_pulse
    LoopKind.FLOAT -> R.string.loop_float
    LoopKind.SWING -> R.string.loop_swing
    LoopKind.SHAKE -> R.string.loop_shake
    LoopKind.WAVE -> R.string.loop_wave
    LoopKind.HOP -> R.string.loop_hop
    LoopKind.JIGGLE -> R.string.loop_jiggle
    LoopKind.HIGHLIGHT -> R.string.loop_highlight
    LoopKind.SHIMMER -> R.string.loop_shimmer
    LoopKind.RAINBOW -> R.string.loop_rainbow
    LoopKind.FLICKER -> R.string.loop_flicker
    LoopKind.GLITCH -> R.string.loop_glitch
}
