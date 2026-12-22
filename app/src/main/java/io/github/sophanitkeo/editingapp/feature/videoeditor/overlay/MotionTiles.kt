package io.github.sophanitkeo.editingapp.feature.videoeditor.overlay

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.sophanitkeo.editingapp.core.model.AnimationKind
import io.github.sophanitkeo.editingapp.core.model.FontId
import io.github.sophanitkeo.editingapp.core.model.LoopAnimation
import io.github.sophanitkeo.editingapp.core.model.LoopKind
import io.github.sophanitkeo.editingapp.core.model.Motion
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.TextStyle
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.render.OverlayMotion
import io.github.sophanitkeo.editingapp.core.render.OverlayPose
import io.github.sophanitkeo.editingapp.core.render.OverlayScene
import io.github.sophanitkeo.editingapp.core.render.SceneItem
import io.github.sophanitkeo.editingapp.core.template.TextPreset
import io.github.sophanitkeo.editingapp.core.template.TextPresets
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.ToolSpacing
import io.github.sophanitkeo.editingapp.render.OverlayFonts
import io.github.sophanitkeo.editingapp.render.OverlayRenderer
import io.github.sophanitkeo.editingapp.render.OverlayStrings
import io.github.sophanitkeo.editingapp.render.OverlayTarget
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * What a tile shows: the name of a choice, doing what the choice does over and over again. It starts at a moment when
 * all of the name shows, and stays there where nothing may move.
 */
internal class MotionSample private constructor(
    val name: String,
    /** The name as a text of a video that starts at 0. */
    val overlay: TextOverlay,
    private val roundUs: Long,
    private val fromUs: Long,
) {
    /** How it's drawn [elapsedUs] after it was first shown. */
    fun poseAt(elapsedUs: Long): OverlayPose = OverlayMotion.poseAt(overlay, (fromUs + elapsedUs) % roundUs)

    companion object {
        /** How long a name stays, at least, between coming in and going. */
        private const val STAY_US = 1_600_000L

        /** How long nothing shows before it comes again. */
        private const val GAP_US = 250_000L

        /** Going back to the first round doesn't show after this many: not even in which word is lit up. */
        private const val LOOP_ROUNDS = 60

        /** An animation in ([entering]) or out; with null, the name stays put. */
        fun ofAnimation(name: String, kind: AnimationKind?, entering: Boolean): MotionSample {
            if (kind == null) return still(name)
            val animation = OverlayMotion.animationOf(kind, null)
            val lengthUs = animation.durationUs + STAY_US
            // Nothing shows for a moment before it comes in, or after it has gone.
            val startUs = if (entering) GAP_US else 0L
            val overlay = plain(name).copy(
                startUs = startUs,
                endUs = startUs + lengthUs,
                motion = if (entering) Motion(enter = animation) else Motion(exit = animation),
            )
            return MotionSample(name, overlay, roundUs = lengthUs + GAP_US, fromUs = OverlayMotion.settledAtUs(overlay))
        }

        /** A movement that repeats; with null, the name stays put. */
        fun ofLoop(name: String, kind: LoopKind?): MotionSample {
            if (kind == null) return still(name)
            val roundUs = LOOP_ROUNDS * kind.periodUs
            val overlay = plain(name).copy(endUs = roundUs, motion = Motion(loop = LoopAnimation(kind)))
            return MotionSample(name, overlay, roundUs, fromUs = kind.shownBestUs(LoopAnimation(kind), afterUs = kind.periodUs))
        }

        /** A ready-made look. With [animated], as on videos, it comes in, moves as it does, and goes. */
        fun ofPreset(name: String, preset: TextPreset, animated: Boolean): MotionSample {
            val text = plain(name).copy(endUs = Long.MAX_VALUE, style = TextStyle(sizeFraction = STYLED_SIZE))
            val styled = TextPresets.apply(text, preset, animated)
            val motion = styled.motion
            if (motion == Motion.NONE) return MotionSample(name, styled, roundUs = 1, fromUs = 0)
            val settledUs = OverlayMotion.settledAtUs(styled)
            val fromUs = motion.loop?.let { it.kind.shownBestUs(it, settledUs) } ?: settledUs
            val stayUs = max(STAY_US, OverlayMotion.loopShownUs(styled))
            val endUs = max(settledUs + stayUs, fromUs + STAY_US / 2) + (motion.exit?.durationUs ?: 0)
            return MotionSample(name, styled.copy(endUs = endUs), roundUs = endUs + GAP_US, fromUs = fromUs)
        }

        /** The first moment from [afterUs] on at which this movement, as [loop] repeats it, shows well what it does. */
        private fun LoopKind.shownBestUs(loop: LoopAnimation, afterUs: Long): Long {
            val roundUs = periodUs / loop.speed.toDouble()
            // A bad signal breaks the text up only early in a round.
            val phase = if (this == LoopKind.GLITCH) 0.1 else 0.3
            return ((ceil(afterUs / roundUs - phase) + phase) * roundUs).toLong()
        }

        private fun still(name: String) = MotionSample(name, plain(name), roundUs = 1, fromUs = 0)

        /** The [name] on one line: it gets smaller rather than wrapped, as its spaces don't break. */
        private fun plain(name: String) = TextOverlay(
            id = "sample",
            startUs = 0,
            endUs = 1,
            text = name.replace(' ', '\u00A0'),
            style = TextStyle(font = FontId.BARLOW_CONDENSED, sizeFraction = PLAIN_SIZE, shadow = false),
        )

        /** How large names are, as a share of the tile's height, unless that's too wide for it. */
        private const val PLAIN_SIZE = 0.42f
        private const val STYLED_SIZE = 0.5f
    }
}

/**
 * Tiles to choose one from by seeing what each does. They move while [moving], neighbors a little after each other so
 * the row doesn't blink; otherwise they stand still with their names in place. The row starts at the [chosen] one, if
 * any, after a part of the one before it that shows there's more.
 */
@Composable
internal fun MotionTiles(
    samples: List<MotionSample>,
    chosen: Int?,
    onPick: (Int) -> Unit,
    tile: DpSize,
    moving: Boolean,
    modifier: Modifier = Modifier,
    /** Room before the first tile. */
    startPadding: Dp = 16.dp,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val renderer = remember(context, resources) { OverlayRenderer(OverlayFonts(context), OverlayStrings.from(resources)) }
    val elapsedUs = rememberTileClock(moving)
    val halfTile = with(LocalDensity.current) { (tile.width / 2).roundToPx() }
    val before = (chosen ?: 0) - 1
    LazyRow(
        state = rememberLazyListState(
            initialFirstVisibleItemIndex = before.coerceAtLeast(0),
            initialFirstVisibleItemScrollOffset = if (before < 0) 0 else halfTile,
        ),
        contentPadding = PaddingValues(start = startPadding, end = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(ToolSpacing),
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup(),
    ) {
        itemsIndexed(samples) { index, sample ->
            MotionTile(sample, selected = index == chosen, tile, renderer, elapsedUs, startsUs = index % 4 * STAGGER_US) {
                onPick(index)
            }
        }
    }
}

@Composable
private fun MotionTile(
    sample: MotionSample,
    selected: Boolean,
    tile: DpSize,
    renderer: OverlayRenderer,
    elapsedUs: LongState,
    startsUs: Long,
    onClick: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    // Drawn again only when something about it has changed: not while its name rests.
    val pose = remember(sample, elapsedUs, startsUs) {
        derivedStateOf { sample.poseAt((elapsedUs.longValue - startsUs).coerceAtLeast(0)) }
    }
    Spacer(
        Modifier
            .size(tile)
            .clip(TileShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .then(if (selected) Modifier.border(2.dp, accent, TileShape) else Modifier)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = sample.name }
            .drawWithCache {
                val target = OverlayTarget(size.width.roundToInt(), size.height.roundToInt())
                val room = 2 * TileMargin.toPx()
                val fits = renderer.measure(SceneItem(sample.overlay), Sport.OTHER, target)
                    ?.let { minOf(1f, (size.width - room) / it.width, (size.height - room) / it.height) } ?: 1f
                val fitted = sample.overlay.copy(transform = Transform(scale = fits))
                onDrawBehind {
                    val now = pose.value
                    val at = now.transform.copy(scale = now.transform.scale * fits)
                    val scene = OverlayScene(listOf(SceneItem(fitted, pose = now.copy(transform = at))))
                    drawIntoCanvas { renderer.draw(it.nativeCanvas, scene, target) }
                }
            },
    )
}

/**
 * How long tiles have been moving, in microseconds and in steps of a frame. While they're not [running], or where the
 * phone's settings turn animations off, it's 0: their first moment.
 */
@Composable
private fun rememberTileClock(running: Boolean): LongState {
    val elapsedUs = remember { mutableLongStateOf(0L) }
    LaunchedEffect(running) {
        elapsedUs.longValue = 0L
        if (!running || coroutineContext[MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect
        val startNanos = withInfiniteAnimationFrameNanos { it }
        while (true) {
            withInfiniteAnimationFrameNanos { elapsedUs.longValue = (it - startNanos) / 1_000 / TILE_FRAME_US * TILE_FRAME_US }
        }
    }
    return elapsedUs
}

/** 30 frames a second: enough to see how things move, for half the work. */
private const val TILE_FRAME_US = 1_000_000L / 30

/** How long after its neighbor a tile starts to move. */
private const val STAGGER_US = 400_000L

internal val TileShape = RoundedCornerShape(8.dp)

/** Room left free around the name in a tile. */
private val TileMargin = 6.dp
