package io.github.sophanitkeo.editingapp.feature.videoeditor.timeline

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.video.videoFrameMicros
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.render.SpeedRamp
import io.github.sophanitkeo.editingapp.core.sports.DurationFormat
import io.github.sophanitkeo.editingapp.core.timeline.MotionEdits
import io.github.sophanitkeo.editingapp.feature.videoeditor.TrimEdge
import io.github.sophanitkeo.editingapp.ui.theme.BrandColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private val RulerHeight = 24.dp
private val TrackTop = 30.dp
private val TrackHeight = 60.dp
private val LanesTop = TrackTop + TrackHeight + 6.dp
private val LanePitch = 20.dp
private val LaneGap = 3.dp
private val LanesBottomPadding = 6.dp

/** Beyond four lanes, lanes get thinner rather than the timeline taller. */
private val LanesMaxHeight = LanePitch * 4
private val BarHandleWidth = 12.dp
private val MinBarTouchWidth = 24.dp

/** How close a dragged end comes to a moment to snap to it (see [SnapMoments]), and the playhead to a keyframe. */
private val SnapDistance = 8.dp
private val ClipGap = 1.dp
private val HandleWidth = 14.dp
private val HandleSlop = 12.dp
private val MinTileWidth = 40.dp
private val ThumbnailSize = 96.dp
private val MinLabelSpacing = 72.dp
private val ReorderSlot = 64.dp
private val ReorderGap = 8.dp

/** The button on a cut between two clips, to choose its transition. */
private val CutButtonSize = 20.dp

/** A cut's button answers taps this far either side of the cut, and this far above and below the strip's middle. */
private val CutTouchHalfWidth = 16.dp
private val CutTouchHalfHeight = 22.dp

/** A cut has a button only between clips at least this wide, so there's room left to tap the clips themselves. */
private val MinCutClipWidth = 48.dp

/** The line under the part of two clips a transition plays on. */
private val TransitionBand = 3.dp

/** Slowest finger speed, per second, that still flings the strip. */
private val MinFlingVelocity = 120.dp

/** Zoom, in dp per second of timeline. */
private const val DEFAULT_DP_PER_SECOND = 48f
private const val MIN_DP_PER_SECOND = 2f
private const val MAX_DP_PER_SECOND = 800f

/** Ruler labels kept measured: more than fit across a wide screen at [MinLabelSpacing], with room to scroll. */
private const val RULER_LABEL_CACHE = 32

/**
 * The editor's timeline: a strip of clip thumbnails under a fixed playhead in the middle, below it a lane or more of
 * overlay bars, then the music lane, and at the bottom the voice-over lane while there are voice-overs or one is
 * being recorded.
 *
 * - Drag to scrub (with fling), pinch to zoom, tap the ruler to jump there.
 * - Tap a clip or an overlay to select it; tap empty space to deselect.
 * - Tap the button on a cut between two clips to choose its transition. A transition shows as a band over the part
 *   of the clips it plays on.
 * - Drag the handles of the selected clip to trim it, or of the selected overlay to change when it shows.
 * - Long-press a clip, then drag, to move it; long-press an overlay or a voice-over, then drag, to move it in time.
 * - The ends of overlays and voice-overs snap to the playhead, to cuts and to each other's ends. A line shows where.
 * - Tap the music lane to edit the song, or to choose one. Tap a voice-over to select it.
 *
 * Clips whose file is in [missingMedia] show as striped gaps marked "missing". The cut after the clip
 * [selectedCutClipId] is ringed: the transition panel is open on it.
 *
 * [playheadUs] is read while drawing and placing, so playback moves the strip without recomposing it.
 */
@Composable
fun Timeline(
    clips: List<Clip>,
    playheadUs: () -> Long,
    selectedClipId: String?,
    enabled: Boolean,
    onScrubStart: () -> Unit,
    onScrub: (Long) -> Unit,
    onScrubEnd: () -> Unit,
    onSelectClip: (String?) -> Unit,
    onTrim: (clipId: String, edge: TrimEdge, startUs: Long, endUs: Long) -> Unit,
    onTrimEnd: () -> Unit,
    onMoveClip: (fromIndex: Int, toIndex: Int) -> Unit,
    modifier: Modifier = Modifier,
    selectedCutClipId: String? = null,
    /** A tap on the button of the cut after a clip. */
    onCut: (clipId: String) -> Unit = {},
    overlayBars: List<OverlayBar> = emptyList(),
    selectedOverlayId: String? = null,
    overlayActions: OverlayBarActions = OverlayBarActions(),
    music: MusicBar? = null,
    musicSelected: Boolean = false,
    musicActions: MusicLaneActions = MusicLaneActions(),
    missingMedia: Set<String> = emptySet(),
    /** When the selected clip's keyframes are, in order: diamonds along its strip. */
    selectedClipKeyframes: List<Long> = emptyList(),
    voices: List<VoiceBar> = emptyList(),
    selectedVoiceId: String? = null,
    voiceActions: VoiceLaneActions = VoiceLaneActions(),
    /** Where the voice-over being recorded started, while one is: a bar grows from there to the playhead. */
    recordingFromUs: Long? = null,
) {
    val density = LocalDensity.current
    var dpPerSecond by rememberSaveable { mutableFloatStateOf(DEFAULT_DP_PER_SECOND) }
    var reorder by remember { mutableStateOf<ReorderLayout?>(null) }
    // While a finger drags an overlay's bar, and the moment one of its ends, or of a voice-over's, has snapped to.
    var draggingBar by remember { mutableStateOf(false) }
    var snappedToUs by remember { mutableStateOf<Long?>(null) }
    val description = stringResource(R.string.timeline_description)
    // A bar dragged past others needs a lane of its own only here and there: the lanes that takes stay until the
    // finger lifts, so the timeline doesn't jump up and down under it.
    val laneCount = rememberMostWhile(draggingBar, remember(overlayBars) { overlayBars.maxOfOrNull { it.lane + 1 } ?: 0 })
    val voiceLane = voices.isNotEmpty() || recordingFromUs != null
    val lanes = remember(laneCount, density) {
        with(density) {
            val pitch = lanePitch(laneCount)
            LaneLayout(laneCount, LanesTop.toPx(), pitch.toPx(), (pitch - LaneGap).toPx())
        }
    }
    val musicTopPx = with(density) { musicLaneTop(laneCount).toPx() }
    val musicBarPx = with(density) { (LanePitch - LaneGap).toPx() }
    val voiceTopPx = musicTopPx + with(density) { LanePitch.toPx() }

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            // Lanes come and go in one step: the preview gets the room that's left, and giving its video another
            // size on every frame of an animation would stutter.
            .height(timelineHeight(laneCount, voiceLane))
            .clipToBounds()
            .semantics { contentDescription = description },
    ) {
        val widthPx = constraints.maxWidth.toFloat()
        val pxPerUs = with(density) { dpPerSecond.dp.toPx() } / 1_000_000f
        val geometry = remember(clips, pxPerUs, widthPx) { TimelineGeometry(clips, pxPerUs, widthPx) }

        val gestures = rememberTimelineGestures(
            geometry = geometry,
            playheadUs = playheadUs,
            selectedClipId = selectedClipId,
            onScrubStart = onScrubStart,
            onScrub = onScrub,
            onScrubEnd = onScrubEnd,
            onSelectClip = onSelectClip,
            onTrim = onTrim,
            onTrimEnd = onTrimEnd,
            onMoveClip = onMoveClip,
            onCut = onCut,
            onZoom = { factor -> dpPerSecond = (dpPerSecond * factor).coerceIn(MIN_DP_PER_SECOND, MAX_DP_PER_SECOND) },
            onReorder = { reorder = it },
            bars = overlayBars,
            lanes = lanes,
            selectedOverlayId = selectedOverlayId,
            selectedClipKeyframes = selectedClipKeyframes,
            overlayActions = overlayActions,
            musicTopPx = musicTopPx,
            hasMusic = music != null,
            musicActions = musicActions,
            voiceTopPx = voiceTopPx.takeIf { voiceLane },
            voices = voices,
            voiceActions = voiceActions,
            onDraggingBar = { draggingBar = it },
            onSnappedTo = { snappedToUs = it },
        )

        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(enabled) {
                    if (enabled) gestures.handle(this)
                },
        ) {
            val reorderNow = reorder
            TimelineBackground(geometry, playheadUs, showClips = reorderNow == null, missingMedia)
            if (reorderNow == null) {
                ThumbnailStrip(geometry, playheadUs, missingMedia)
                TimelineForeground(geometry, playheadUs, selectedClipId, selectedCutClipId, missingMedia, selectedClipKeyframes)
                if (lanes.count > 0) OverlayLanes(geometry, overlayBars, lanes, playheadUs, selectedOverlayId)
                MusicLane(geometry, music, musicSelected, musicTopPx, musicBarPx, playheadUs)
                if (voiceLane) VoiceLane(geometry, voices, selectedVoiceId, recordingFromUs, voiceTopPx, musicBarPx, playheadUs)
            } else {
                ReorderStrip(clips, reorderNow)
            }
            Playhead()
            snappedToUs?.let { SnapLine(geometry, it, playheadUs) }
        }
    }
}

/** [count], or while [hold], the most it has been since that began. */
@Composable
private fun rememberMostWhile(hold: Boolean, count: Int): Int {
    val most = remember { IntArray(1) }
    most[0] = if (hold) maxOf(most[0], count) else count
    return most[0]
}

/** What the overlay bars on the timeline can ask for. Defaults do nothing. */
class OverlayBarActions(
    /** A tap on a bar, or on empty lane space (null). */
    val onSelect: (String?) -> Unit = {},
    /** A long press on a bar, before dragging it in time: selects it where it is. */
    val onGrab: (String) -> Unit = {},
    /** A dragged bar or handle: when the overlay should now show. Continuous, until [onTimingEnd]. */
    val onTiming: (overlayId: String, startUs: Long, endUs: Long) -> Unit = { _, _, _ -> },
    val onTimingEnd: () -> Unit = {},
)

/** How far apart lanes are: their full pitch, unless that many lanes would make the timeline too tall. */
private fun lanePitch(count: Int): Dp = if (count <= 0) LanePitch else minOf(LanePitch, LanesMaxHeight / count)

/** Where the music lane starts: under [laneCount] overlay lanes. */
private fun musicLaneTop(laneCount: Int): Dp = LanesTop + lanePitch(laneCount) * laneCount

/**
 * Height of the timeline with [laneCount] overlay lanes: ruler, clip strip, overlay lanes, the music lane and, with
 * [voiceLane], the voice-over lane.
 */
fun timelineHeight(laneCount: Int, voiceLane: Boolean = false): Dp =
    musicLaneTop(laneCount) + LanePitch * (if (voiceLane) 2 else 1) + LanesBottomPadding

// ---- Drawing --------------------------------------------------------------------------------------

@Composable
private fun TimelineBackground(
    geometry: TimelineGeometry,
    playheadUs: () -> Long,
    showClips: Boolean,
    missingMedia: Set<String>,
) {
    // Room for every label in view, so playback measures each label once rather than at every frame.
    val textMeasurer = rememberTextMeasurer(cacheSize = RULER_LABEL_CACHE)
    val tickColor = MaterialTheme.colorScheme.onSurfaceVariant
    val clipColor = MaterialTheme.colorScheme.surfaceVariant
    val missingColor = MaterialTheme.colorScheme.errorContainer
    val stripeColor = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.18f)
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = tickColor, fontSize = 10.sp)
    Canvas(Modifier.fillMaxSize()) {
        val playhead = playheadUs()
        drawRuler(geometry, playhead, textMeasurer, labelStyle, tickColor)
        if (!showClips) return@Canvas
        val top = TrackTop.toPx()
        val height = TrackHeight.toPx()
        val gap = ClipGap.toPx()
        geometry.clips.forEachIndexed { index, clip ->
            val left = geometry.xOf(geometry.startsUs[index], playhead) + gap
            val right = geometry.xOf(geometry.endUs(index), playhead) - gap
            if (right < 0 || left > size.width || right <= left) return@forEachIndexed
            val clippedLeft = left.coerceAtLeast(-gap)
            val clippedRight = right.coerceAtMost(size.width + gap)
            val missing = clip.uri in missingMedia
            drawRect(if (missing) missingColor else clipColor, Offset(clippedLeft, top), Size(clippedRight - clippedLeft, height))
            if (missing) {
                // Diagonal stripes, as on a gap that something should fill.
                clipRect(clippedLeft, top, clippedRight, top + height) {
                    val pitch = 12.dp.toPx()
                    var x = left - height
                    while (x < clippedRight) {
                        if (x + height > clippedLeft) {
                            drawLine(stripeColor, Offset(x, top + height), Offset(x + height, top), strokeWidth = 4.dp.toPx())
                        }
                        x += pitch
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawRuler(
    geometry: TimelineGeometry,
    playheadUs: Long,
    textMeasurer: TextMeasurer,
    labelStyle: TextStyle,
    tickColor: Color,
) {
    val step = Ruler.labelStepUs(geometry.pxPerUs, MinLabelSpacing.toPx())
    val from = geometry.timeAt(-MinLabelSpacing.toPx(), playheadUs)
    val to = minOf(geometry.timeAt(size.width, playheadUs), geometry.totalUs)
    val baseline = RulerHeight.toPx()
    Ruler.labelTimes(from, to, step).forEach { t ->
        val x = geometry.xOf(t, playheadUs)
        drawLine(tickColor, Offset(x, baseline - 6.dp.toPx()), Offset(x, baseline), strokeWidth = 1.dp.toPx())
        val label = DurationFormat.formatUs(t, showTenths = step < 1_000_000)
        // Measured for no width in particular: limited to the room left at its place, a label would be measured anew
        // at every frame as it moves, and wrap at the right edge.
        val layout = textMeasurer.measure(label, labelStyle, softWrap = false, maxLines = 1)
        drawText(layout, topLeft = Offset(x + 3.dp.toPx(), 2.dp.toPx()))
        // A dot halfway to the next label.
        val mid = geometry.xOf(t + step / 2, playheadUs)
        if (t + step / 2 <= geometry.totalUs) {
            drawCircle(tickColor, radius = 1.dp.toPx(), center = Offset(mid, baseline - 3.dp.toPx()))
        }
    }
}

/** Thumbnails of the visible part of the strip. Only tiles near the screen are composed; missing files have none. */
@Composable
private fun ThumbnailStrip(geometry: TimelineGeometry, playheadUs: () -> Long, missingMedia: Set<String>) {
    val density = LocalDensity.current
    val minTilePx = with(density) { MinTileWidth.toPx() }
    // Recompose only when the playhead has moved a quarter of the view since the tiles were picked.
    val quarterUs = (geometry.viewWidthPx / 4f / geometry.pxPerUs).toLong().coerceAtLeast(1L)
    val window by remember(geometry) { derivedStateOf { floor(playheadUs().toDouble() / quarterUs).toLong() } }
    val tiles = remember(geometry, window) {
        val center = window * quarterUs
        val reach = 4 * quarterUs
        geometry.tiles(center - reach, center + reach, minTilePx)
    }.let { tiles -> if (missingMedia.isEmpty()) tiles else tiles.filterNot { it.uri in missingMedia } }
    tiles.forEach { tile ->
        key(tile.key) { ThumbnailImage(tile, geometry, playheadUs) }
    }
}

@Composable
private fun ThumbnailImage(tile: ThumbnailTile, geometry: TimelineGeometry, playheadUs: () -> Long) {
    val context = LocalPlatformContext.current
    val density = LocalDensity.current
    val request = remember(tile.uri, tile.frameUs, tile.isImage) {
        val sizePx = with(density) { ThumbnailSize.roundToPx() }
        ImageRequest.Builder(context)
            .data(tile.uri)
            .apply { if (!tile.isImage) videoFrameMicros(tile.frameUs) }
            // One size at every zoom level, so loaded thumbnails are reused.
            .size(sizePx, sizePx)
            .build()
    }
    val gapPx = with(density) { ClipGap.toPx() }
    val leftInset = if (tile.atClipStart) gapPx else 0f
    val rightInset = if (tile.atClipEnd) gapPx else 0f
    val widthPx = ((tile.endUs - tile.startUs) * geometry.pxPerUs - leftInset - rightInset).coerceAtLeast(1f)
    AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .offset {
                IntOffset((geometry.xOf(tile.startUs, playheadUs()) + leftInset).roundToInt(), TrackTop.roundToPx())
            }
            .size(with(density) { widthPx.toDp() }, TrackHeight),
    )
}

/**
 * Transitions, speed and badge labels, the mute and missing marks, the selected clip's frame, trim handles and
 * keyframes, and the cuts' buttons.
 */
@Composable
private fun TimelineForeground(
    geometry: TimelineGeometry,
    playheadUs: () -> Long,
    selectedClipId: String?,
    selectedCutClipId: String?,
    missingMedia: Set<String>,
    selectedClipKeyframes: List<Long>,
) {
    val textMeasurer = rememberTextMeasurer()
    val mutedIcon = rememberVectorPainter(Icons.AutoMirrored.Filled.VolumeOff)
    val missingIcon = rememberVectorPainter(Icons.Filled.LinkOff)
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    val onMissing = MaterialTheme.colorScheme.onErrorContainer
    val labelStyle = TextStyle(color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    val missingLabel = stringResource(R.string.timeline_clip_missing)
    val missingStyle = TextStyle(color = onMissing, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    // Measured when the clips change, not at every frame of playback: each clip's label, by its index, and the
    // missing mark's.
    val labels = remember(geometry.clips, labelStyle, textMeasurer) {
        val measured = HashMap<String, TextLayoutResult>()
        geometry.clips.map { clip -> clipLabel(clip)?.let { measured.getOrPut(it) { textMeasurer.measure(it, labelStyle) } } }
    }
    val missingText = remember(missingLabel, missingStyle, textMeasurer) { textMeasurer.measure(missingLabel, missingStyle) }
    Canvas(Modifier.fillMaxSize()) {
        val playhead = playheadUs()
        val top = TrackTop.toPx()
        val height = TrackHeight.toPx()
        val pad = 4.dp.toPx()
        drawTransitions(geometry, playhead, accent)
        geometry.clips.forEachIndexed { index, clip ->
            val left = geometry.xOf(geometry.startsUs[index], playhead)
            val right = geometry.xOf(geometry.endUs(index), playhead)
            if (right < 0 || left > size.width) return@forEachIndexed
            if (clip.uri in missingMedia) {
                // The mark stays in view while any of the clip is.
                val iconSize = 18.dp.toPx()
                val x = maxOf(left, 0f) + 2 * pad
                if (minOf(right, size.width) - x > iconSize + pad) {
                    translate(x, top + (height - iconSize) / 2) {
                        with(missingIcon) { draw(Size(iconSize, iconSize), colorFilter = ColorFilter.tint(onMissing)) }
                    }
                    val textX = x + iconSize + pad
                    if (minOf(right, size.width) - textX > missingText.size.width + pad) {
                        drawText(missingText, topLeft = Offset(textX, top + (height - missingText.size.height) / 2))
                    }
                }
            }
            val layout = labels[index]
            if (layout != null) {
                val boxWidth = layout.size.width + 2 * pad
                if (right - left > boxWidth + 2 * pad) {
                    val x = maxOf(left, 0f) + pad
                    drawRoundRect(
                        Color.Black.copy(alpha = 0.6f),
                        Offset(x, top + pad),
                        Size(boxWidth, layout.size.height + pad),
                        CornerRadius(pad),
                    )
                    drawText(layout, topLeft = Offset(x + pad, top + pad * 1.5f))
                }
            }
            if (!clip.isImage && clip.volume <= 0f && right - left > 32.dp.toPx()) {
                val iconSize = 14.dp.toPx()
                translate(minOf(right, size.width) - iconSize - pad, top + height - iconSize - pad) {
                    with(mutedIcon) { draw(Size(iconSize, iconSize), colorFilter = ColorFilter.tint(Color.White)) }
                }
            }
        }
        val selectedIndex = geometry.clips.indexOfFirst { it.id == selectedClipId }
        if (selectedIndex >= 0) {
            val left = geometry.xOf(geometry.startsUs[selectedIndex], playhead)
            val right = geometry.xOf(geometry.endUs(selectedIndex), playhead)
            val stroke = 2.dp.toPx()
            drawRect(accent, Offset(left, top + stroke / 2), Size(right - left, height - stroke), style = Stroke(stroke))
            val handle = HandleWidth.toPx()
            val radius = CornerRadius(4.dp.toPx())
            drawRoundRect(accent, Offset(left - handle, top), Size(handle, height), radius)
            drawRoundRect(accent, Offset(right, top), Size(handle, height), radius)
            val grip = 16.dp.toPx()
            listOf(left - handle / 2, right + handle / 2).forEach { x ->
                drawLine(onAccent, Offset(x, top + (height - grip) / 2), Offset(x, top + (height + grip) / 2), 2.dp.toPx())
            }
            // Its keyframes are diamonds along its bottom edge; the one at the playhead is lit.
            val half = 5.dp.toPx()
            val middle = top + height - half - 3.dp.toPx()
            val outline = 1.dp.toPx()
            selectedClipKeyframes.forEach { atUs ->
                val x = geometry.xOf(atUs, playhead)
                if (x < -half || x > size.width + half) return@forEach
                val diamond = diamond(x, middle, half)
                drawPath(diamond, if (abs(atUs - playhead) <= MotionEdits.KEYFRAME_REACH_US) accent else Color.White)
                drawPath(diamond, KeyframeInk, style = Stroke(outline))
            }
        }
        drawCuts(geometry, playhead, selectedIndex.takeIf { it >= 0 }, selectedCutClipId, accent)
    }
}

/** Over the part of two clips each transition plays on: a tint, and a band along the bottom. */
private fun DrawScope.drawTransitions(geometry: TimelineGeometry, playheadUs: Long, accent: Color) {
    val top = TrackTop.toPx()
    val height = TrackHeight.toPx()
    val band = TransitionBand.toPx()
    geometry.transitions.forEachIndexed { index, transition ->
        if (transition == null) return@forEachIndexed
        val cut = geometry.cutX(index, playheadUs)
        val half = transition.durationUs / 2 * geometry.pxPerUs
        if (cut + half < 0 || cut - half > size.width) return@forEachIndexed
        drawRect(accent.copy(alpha = 0.22f), Offset(cut - half, top), Size(2 * half, height))
        drawRect(accent, Offset(cut - half, top + height - band), Size(2 * half, band))
    }
}

/**
 * A button on each cut with room for one: white for a plain cut, the accent for a transition, and ringed on
 * [selectedCutClipId]'s cut, which shows even where there's no room.
 */
private fun DrawScope.drawCuts(
    geometry: TimelineGeometry,
    playheadUs: Long,
    selectedIndex: Int?,
    selectedCutClipId: String?,
    accent: Color,
) {
    val selectedCut = geometry.clips.indexOfFirst { it.id == selectedCutClipId }
    val minClipPx = MinCutClipWidth.toPx()
    val buttonSize = CutButtonSize.toPx()
    val middle = (TrackTop + TrackHeight / 2).toPx()
    for (index in 0 until geometry.clips.size - 1) {
        if (index != selectedCut && !geometry.showsCut(index, minClipPx, selectedIndex)) continue
        val x = geometry.cutX(index, playheadUs)
        if (x < -buttonSize || x > size.width + buttonSize) continue
        drawCutButton(Offset(x, middle), geometry.transitions[index] != null, index == selectedCut, accent)
    }
}

private fun DrawScope.drawCutButton(center: Offset, hasTransition: Boolean, selected: Boolean, accent: Color) {
    val side = CutButtonSize.toPx()
    val corner = 5.dp.toPx()
    val topLeft = Offset(center.x - side / 2, center.y - side / 2)
    if (selected) {
        val ring = 3.dp.toPx()
        drawRoundRect(
            Color.White,
            Offset(topLeft.x - ring, topLeft.y - ring),
            Size(side + 2 * ring, side + 2 * ring),
            CornerRadius(corner + ring),
        )
    }
    drawRoundRect(if (hasTransition) accent else Color.White, topLeft, Size(side, side), CornerRadius(corner))
    // A dark edge, so a white button reads on a bright picture.
    drawRoundRect(Color.Black.copy(alpha = 0.4f), topLeft, Size(side, side), CornerRadius(corner), style = Stroke(1.dp.toPx()))
    val mark = transitionMark(center, side * 0.32f, side * 0.26f, gap = 1.dp.toPx())
    if (hasTransition) {
        drawPath(mark, CutInk)
    } else {
        drawPath(mark, CutInk, style = Stroke(1.5.dp.toPx(), join = StrokeJoin.Round))
    }
}

/** Two triangles pointing at each other across a cut, the mark of a transition: [halfWidth] wide each side. */
private fun transitionMark(center: Offset, halfWidth: Float, halfHeight: Float, gap: Float): Path = Path().apply {
    moveTo(center.x - halfWidth, center.y - halfHeight)
    lineTo(center.x - gap, center.y)
    lineTo(center.x - halfWidth, center.y + halfHeight)
    close()
    moveTo(center.x + halfWidth, center.y - halfHeight)
    lineTo(center.x + gap, center.y)
    lineTo(center.x + halfWidth, center.y + halfHeight)
    close()
}

private val CutInk = Color(0xFF121212)

/** The outline of keyframe diamonds, so they read on any bar color. */
private val KeyframeInk = Color(0xCC000000)

/** A keyframe: a diamond around [x], [y], [half] across and down from its middle to its corners. */
private fun diamond(x: Float, y: Float, half: Float): Path = Path().apply {
    moveTo(x, y - half)
    lineTo(x + half, y)
    lineTo(x, y + half)
    lineTo(x - half, y)
    close()
}

/** The overlay bars: faint lanes along the video, a bar per overlay, and the selected one's frame and handles. */
@Composable
private fun OverlayLanes(
    geometry: TimelineGeometry,
    bars: List<OverlayBar>,
    lanes: LaneLayout,
    playheadUs: () -> Long,
    selectedOverlayId: String?,
) {
    val textMeasurer = rememberTextMeasurer()
    val laneColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    val labelStyle = TextStyle(color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    // Labels are measured once, not on every frame of playback.
    val labels = remember(bars, labelStyle, textMeasurer) {
        bars.associate { it.id to textMeasurer.measure(it.label, labelStyle, maxLines = 1, softWrap = false) }
    }
    Canvas(Modifier.fillMaxSize()) {
        val playhead = playheadUs()
        val barHeight = lanes.barHeightPx
        val radius = CornerRadius(3.dp.toPx())
        val videoLeft = geometry.xOf(0, playhead).coerceAtLeast(0f)
        val videoRight = geometry.xOf(geometry.totalUs, playhead).coerceAtMost(size.width)
        if (videoRight > videoLeft) {
            for (lane in 0 until lanes.count) {
                drawRoundRect(laneColor, Offset(videoLeft, lanes.top(lane)), Size(videoRight - videoLeft, barHeight), radius)
            }
        }
        val pad = 4.dp.toPx()
        // Half a keyframe diamond's height, and width.
        val half = barHeight * 0.32f
        val shown = bars.filter { bar ->
            bar.lane < lanes.count &&
                geometry.xOf(bar.endUs, playhead) >= 0 &&
                geometry.xOf(bar.startUs, playhead) <= size.width
        }
        shown.forEach { bar ->
            val left = geometry.xOf(bar.startUs, playhead)
            val right = geometry.xOf(bar.endUs, playhead)
            val top = lanes.top(bar.lane)
            val selected = bar.id == selectedOverlayId
            val width = (right - left).coerceAtLeast(2.dp.toPx())
            drawRoundRect(bar.color.copy(alpha = if (selected) 0.75f else 0.5f), Offset(left, top), Size(width, barHeight), radius)
            drawRoundRect(bar.color, Offset(left, top), Size(width, barHeight), radius, style = Stroke(1.dp.toPx()))
            val label = labels[bar.id]
            if (label != null && label.size.height <= barHeight) {
                // The label stays in view while the bar's start scrolls off to the left. A keyframe at the start
                // comes first.
                val visibleLeft = maxOf(left, 0f)
                val key = bar.keyframes.firstOrNull()?.let { geometry.xOf(it, playhead) }
                val keyAtStart = key != null && key - half <= visibleLeft + pad && key + half > visibleLeft
                val labelLeft = if (keyAtStart) key + half + pad / 2 else visibleLeft + pad
                clipRect(visibleLeft, top, minOf(right, size.width), top + barHeight) {
                    drawText(label, topLeft = Offset(labelLeft, top + (barHeight - label.size.height) / 2))
                }
            }
        }
        shown.firstOrNull { it.id == selectedOverlayId }?.let { selected ->
            val left = geometry.xOf(selected.startUs, playhead)
            val right = geometry.xOf(selected.endUs, playhead)
            val top = lanes.top(selected.lane)
            val stroke = 2.dp.toPx()
            drawRect(accent, Offset(left, top + stroke / 2), Size(right - left, barHeight - stroke), style = Stroke(stroke))
            val handle = BarHandleWidth.toPx()
            drawRoundRect(accent, Offset(left - handle, top), Size(handle, barHeight), radius)
            drawRoundRect(accent, Offset(right, top), Size(handle, barHeight), radius)
            val grip = barHeight / 2
            listOf(left - handle / 2, right + handle / 2).forEach { x ->
                drawLine(onAccent, Offset(x, top + (barHeight - grip) / 2), Offset(x, top + (barHeight + grip) / 2), 1.5.dp.toPx())
            }
        }
        // Keyframes are diamonds across the middle of their bar; the selected overlay's one at the playhead is lit.
        val outline = 1.dp.toPx()
        shown.forEach { bar ->
            if (bar.keyframes.isEmpty()) return@forEach
            val middle = lanes.top(bar.lane) + barHeight / 2
            val lit = bar.id == selectedOverlayId
            bar.keyframes.forEach { atUs ->
                val x = geometry.xOf(atUs, playhead)
                if (x < -half || x > size.width + half) return@forEach
                val here = lit && abs(atUs - playhead) <= MotionEdits.KEYFRAME_REACH_US
                val diamond = diamond(x, middle, half)
                drawPath(diamond, if (here) accent else Color.White)
                drawPath(diamond, KeyframeInk, style = Stroke(outline))
            }
        }
        // Points sit on the bottom edge of their bar, under its label and into the gap below, on top of everything:
        // they're what scoring is about.
        val markRadius = 2.25.dp.toPx()
        // A dark ring fills the rest of the gap, so a point reads on any bar color without touching the next lane.
        val ring = (lanes.pitchPx - barHeight - markRadius).coerceAtLeast(0.5.dp.toPx())
        shown.forEach { bar ->
            val bottom = lanes.top(bar.lane) + barHeight
            bar.marks.forEach { mark ->
                val x = geometry.xOf(mark.timelineUs, playhead)
                if (x < -markRadius || x > size.width + markRadius) return@forEach
                drawCircle(Color.Black.copy(alpha = 0.7f), radius = markRadius + ring, center = Offset(x, bottom))
                drawCircle(mark.color, radius = markRadius, center = Offset(x, bottom))
            }
        }
    }
}

private fun clipLabel(clip: Clip): String? {
    val parts = buildList {
        clip.badge?.let { add(badgeLabel(it)) }
        speedRangeLabel(clip)?.let(::add)
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

/** `2×` for a clip at one speed but normal, `0.3×–2×` for a ramp, from its slowest to its fastest; else null. */
internal fun speedRangeLabel(clip: Clip): String? {
    if (clip.isImage) return null
    val ramp = SpeedRamp.of(clip) ?: return if (clip.speed != 1f) speedLabel(clip.speed) else null
    return when {
        ramp.slowest != ramp.fastest -> "${speedLabel(ramp.slowest)}–${speedLabel(ramp.fastest)}"
        ramp.slowest != 1f -> speedLabel(ramp.slowest)
        else -> null
    }
}

private fun badgeLabel(badge: Badge): String = when (badge) {
    Badge.REPLAY -> "REPLAY"
    Badge.SLOW_MO -> "SLOW-MO"
    Badge.PB -> "PB"
    Badge.FINISH -> "FINISH"
    Badge.WIN -> "WIN"
}

/** `0.5×`, `2×`, `0.125×`: as few digits as the speed needs. */
fun speedLabel(speed: Float): String {
    val text = String.format(Locale.ROOT, "%.3f", speed).trimEnd('0').trimEnd('.')
    return "$text×"
}

@Composable
private fun Playhead() {
    Canvas(Modifier.fillMaxSize()) {
        val x = size.width / 2
        val width = 2.dp.toPx()
        drawLine(Color.White, Offset(x, RulerHeight.toPx() - 4.dp.toPx()), Offset(x, size.height), width)
        val tip = 6.dp.toPx()
        val top = RulerHeight.toPx() - 4.dp.toPx()
        val path = Path().apply {
            moveTo(x - tip, top - tip)
            lineTo(x + tip, top - tip)
            lineTo(x, top)
            close()
        }
        drawPath(path, Color.White)
    }
}

/** A line across the clips and lanes where something being dragged has snapped to: what it now lines up with. */
@Composable
private fun SnapLine(geometry: TimelineGeometry, momentUs: Long, playheadUs: () -> Long) {
    val accent = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxSize()) {
        val x = geometry.xOf(momentUs, playheadUs())
        drawLine(accent, Offset(x, TrackTop.toPx()), Offset(x, size.height), 2.dp.toPx())
    }
}

@Composable
private fun ReorderStrip(clips: List<Clip>, layout: ReorderLayout) {
    val slots = layout.slots()
    val density = LocalDensity.current
    val slotPx = layout.slotPx
    val itemPx = with(density) { ReorderSlot.toPx() }
    val context = LocalPlatformContext.current
    clips.forEachIndexed { index, clip ->
        key(clip.id) {
            val dragged = index == layout.fromIndex
            val targetX = if (dragged) layout.fingerX - itemPx / 2 else layout.originX + slots[index] * slotPx
            val x by animateFloatAsState(targetX, label = "reorder")
            val request = remember(clip.uri, clip.trimStartUs, clip.isImage) {
                ImageRequest.Builder(context)
                    .data(clip.uri)
                    .apply { if (!clip.isImage) videoFrameMicros(clip.trimStartUs) }
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .offset { IntOffset((if (dragged) targetX else x).roundToInt(), (TrackTop - 2.dp).roundToPx()) }
                    .size(ReorderSlot)
                    .graphicsLayer {
                        val scale = if (dragged) 1.08f else 1f
                        scaleX = scale
                        scaleY = scale
                    }
                    .clip(RoundedCornerShape(8.dp))
                    .then(
                        if (dragged) Modifier.border(2.dp, BrandColors.Volt, RoundedCornerShape(8.dp)) else Modifier,
                    ),
            )
        }
    }
}

// ---- Gestures -------------------------------------------------------------------------------------

private enum class GestureKind { TAP, LONG_PRESS, DRAG }

/** The parts of the timeline, top to bottom. */
private enum class Region { RULER, CLIPS, LANES, MUSIC, VOICES }

@Composable
private fun rememberTimelineGestures(
    geometry: TimelineGeometry,
    playheadUs: () -> Long,
    selectedClipId: String?,
    onScrubStart: () -> Unit,
    onScrub: (Long) -> Unit,
    onScrubEnd: () -> Unit,
    onSelectClip: (String?) -> Unit,
    onTrim: (clipId: String, edge: TrimEdge, startUs: Long, endUs: Long) -> Unit,
    onTrimEnd: () -> Unit,
    onMoveClip: (fromIndex: Int, toIndex: Int) -> Unit,
    onCut: (clipId: String) -> Unit,
    onZoom: (Float) -> Unit,
    onReorder: (ReorderLayout?) -> Unit,
    bars: List<OverlayBar>,
    lanes: LaneLayout,
    selectedOverlayId: String?,
    selectedClipKeyframes: List<Long>,
    overlayActions: OverlayBarActions,
    musicTopPx: Float,
    hasMusic: Boolean,
    musicActions: MusicLaneActions,
    voiceTopPx: Float?,
    voices: List<VoiceBar>,
    voiceActions: VoiceLaneActions,
    onDraggingBar: (Boolean) -> Unit,
    onSnappedTo: (Long?) -> Unit,
): TimelineGestures {
    val scope = rememberCoroutineScope()
    val decay = rememberSplineBasedDecay<Float>()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val state = TimelineGestureState(
        geometry = geometry,
        playheadUs = playheadUs,
        selectedClipId = selectedClipId,
        onScrubStart = onScrubStart,
        onScrub = onScrub,
        onScrubEnd = onScrubEnd,
        onSelectClip = onSelectClip,
        onTrim = onTrim,
        onTrimEnd = onTrimEnd,
        onMoveClip = onMoveClip,
        onCut = onCut,
        onZoom = onZoom,
        onReorder = onReorder,
        onLongPress = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
        bars = bars,
        lanes = lanes,
        selectedOverlayId = selectedOverlayId,
        selectedClipKeyframes = selectedClipKeyframes,
        overlay = overlayActions,
        onSnap = { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) },
        musicTopPx = musicTopPx,
        hasMusic = hasMusic,
        music = musicActions,
        voiceTopPx = voiceTopPx,
        voices = voices,
        voice = voiceActions,
        onDraggingBar = onDraggingBar,
        onSnappedTo = onSnappedTo,
    )
    val latest by rememberUpdatedState(state)
    return remember(scope, decay, density) {
        TimelineGestures(scope, decay, density.density) { latest }
    }
}

/** What the gesture handler needs from the latest composition. */
private class TimelineGestureState(
    val geometry: TimelineGeometry,
    val playheadUs: () -> Long,
    val selectedClipId: String?,
    val onScrubStart: () -> Unit,
    val onScrub: (Long) -> Unit,
    val onScrubEnd: () -> Unit,
    val onSelectClip: (String?) -> Unit,
    val onTrim: (clipId: String, edge: TrimEdge, startUs: Long, endUs: Long) -> Unit,
    val onTrimEnd: () -> Unit,
    val onMoveClip: (fromIndex: Int, toIndex: Int) -> Unit,
    val onCut: (clipId: String) -> Unit,
    val onZoom: (Float) -> Unit,
    val onReorder: (ReorderLayout?) -> Unit,
    val onLongPress: () -> Unit,
    val bars: List<OverlayBar>,
    val lanes: LaneLayout,
    val selectedOverlayId: String?,
    val selectedClipKeyframes: List<Long>,
    val overlay: OverlayBarActions,
    val onSnap: () -> Unit,
    val musicTopPx: Float,
    val hasMusic: Boolean,
    val music: MusicLaneActions,
    /** Where the voice-over lane starts; null while there's none. */
    val voiceTopPx: Float?,
    val voices: List<VoiceBar>,
    val voice: VoiceLaneActions,
    /** A finger began to drag an overlay's bar or one of its ends, or let go of it. */
    val onDraggingBar: (Boolean) -> Unit,
    /** What's being dragged has an end on this moment now, or on none. */
    val onSnappedTo: (Long?) -> Unit,
) {
    /** When the selected overlay's keyframes are, or the selected clip's. */
    fun selectedKeyframes(): List<Long> =
        if (selectedOverlayId != null) bars.firstOrNull { it.id == selectedOverlayId }?.keyframes.orEmpty() else selectedClipKeyframes
}

/**
 * One gesture handler for the whole timeline, so a touch is exactly one of: trim, tap, reorder, move an overlay or
 * scrub/zoom. Positions are measured in the timeline's own coordinates, which don't move while the strip does.
 */
private class TimelineGestures(
    private val scope: CoroutineScope,
    private val decay: DecayAnimationSpec<Float>,
    private val density: Float,
    private val current: () -> TimelineGestureState,
) {
    private var scrubbing = false
    private var flingJob: Job? = null

    private fun Dp.px(): Float = value * density

    suspend fun handle(pointerScope: PointerInputScope) = pointerScope.awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        // A touch stops a fling; whatever this touch turns out to be decides whether scrubbing goes on.
        flingJob?.cancel()
        flingJob = null
        val state = current()
        val geometry = state.geometry
        val playhead = state.playheadUs()
        val (x, y) = down.position
        val region = when {
            state.voiceTopPx != null && y >= state.voiceTopPx - LaneGap.px() -> Region.VOICES
            y >= state.musicTopPx - LaneGap.px() -> Region.MUSIC
            state.lanes.laneAt(y) != null -> Region.LANES
            y >= TrackTop.px() - HandleSlop.px() -> Region.CLIPS
            else -> Region.RULER
        }
        // The selected clip's or overlay's handles come first: they reach a little past it.
        val selectedIndex = geometry.clips.indexOfFirst { it.id == state.selectedClipId }.takeIf { it >= 0 }
        val clipEdge = if (region == Region.CLIPS) {
            geometry.handleAt(x, playhead, selectedIndex, HandleWidth.px(), HandleSlop.px())
        } else {
            null
        }
        if (clipEdge != null && selectedIndex != null) {
            endScrub()
            trim(down, geometry.clips[selectedIndex], clipEdge, geometry.pxPerUs)
            return@awaitEachGesture
        }
        val selectedBar = state.bars.firstOrNull { it.id == state.selectedOverlayId }
        if (selectedBar != null) {
            val barEdge = state.lanes.handleAt(selectedBar, geometry, x, y, playhead, BarHandleWidth.px(), HandleSlop.px())
            if (barEdge != null) {
                endScrub()
                retimeBar(down, selectedBar, barEdge, geometry, playhead)
                return@awaitEachGesture
            }
        }
        val bar = if (region == Region.LANES) {
            state.lanes.barAt(state.bars, geometry, x, y, playhead, MinBarTouchWidth.px())
        } else {
            null
        }
        val voice = if (region == Region.VOICES) voiceBarAt(state.voices, geometry, x, playhead, MinBarTouchWidth.px()) else null
        when (awaitGestureKind(down)) {
            GestureKind.TAP -> {
                endScrub()
                when (region) {
                    Region.CLIPS -> {
                        // A cut's button sits on the strip's middle, over the ends of two clips.
                        val nearMiddle = abs(y - (TrackTop + TrackHeight / 2).px()) <= CutTouchHalfHeight.px()
                        val cut = if (nearMiddle) {
                            geometry.cutAt(x, playhead, CutTouchHalfWidth.px(), MinCutClipWidth.px(), selectedIndex)
                        } else {
                            null
                        }
                        if (cut != null) {
                            state.onCut(geometry.clips[cut].id)
                        } else {
                            val index = geometry.clipIndexAt(x, playhead)
                            state.onSelectClip(index?.let { geometry.clips[it].id })
                        }
                    }
                    Region.LANES -> if (bar != null) {
                        state.overlay.onSelect(bar.id)
                    } else {
                        state.overlay.onSelect(null)
                        state.onSelectClip(null)
                    }
                    Region.VOICES -> if (voice != null) {
                        state.voice.onSelect(voice.id)
                    } else {
                        state.overlay.onSelect(null)
                        state.onSelectClip(null)
                    }
                    Region.MUSIC -> when {
                        // Beside the video, the lane is empty space.
                        x < geometry.xOf(0, playhead) || x > geometry.xOf(geometry.totalUs, playhead) -> {
                            state.overlay.onSelect(null)
                            state.onSelectClip(null)
                        }
                        state.hasMusic -> state.music.onOpen()
                        else -> state.music.onAdd()
                    }
                    Region.RULER -> {
                        // A tap on the ruler jumps there.
                        state.onScrubStart()
                        state.onScrub(geometry.timeAt(x, playhead).coerceIn(0, geometry.totalUs))
                        state.onScrubEnd()
                    }
                }
            }
            GestureKind.LONG_PRESS -> {
                val index = if (region == Region.CLIPS) geometry.clipIndexAt(x, playhead) else null
                when {
                    index != null && geometry.clips.size > 1 -> {
                        endScrub()
                        reorder(down, index, geometry)
                    }
                    bar != null -> {
                        endScrub()
                        moveBar(down, bar, geometry, playhead)
                    }
                    voice != null -> {
                        endScrub()
                        moveVoice(down, voice, geometry, playhead)
                    }
                    else -> scrubAndZoom(down)
                }
            }
            GestureKind.DRAG -> scrubAndZoom(down)
        }
    }

    /** Waits to see whether the touch is a tap, a long press or a drag. */
    private suspend fun AwaitPointerEventScope.awaitGestureKind(down: PointerInputChange): GestureKind {
        val slop = viewConfiguration.touchSlop
        return withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            var kind: GestureKind? = null
            while (kind == null) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id }
                kind = when {
                    event.changes.count { it.pressed } > 1 -> GestureKind.DRAG
                    change == null -> GestureKind.DRAG
                    change.changedToUp() -> GestureKind.TAP.also { change.consume() }
                    (change.position - down.position).getDistance() > slop -> GestureKind.DRAG
                    else -> null
                }
            }
            kind
        } ?: GestureKind.LONG_PRESS
    }

    private suspend fun AwaitPointerEventScope.trim(down: PointerInputChange, clip: Clip, edge: TrimEdge, pxPerUs: Float) {
        down.consume()
        var lastDeltaUs = 0L
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id }
            if (change == null || !change.pressed) break
            val deltaUs = trimDeltaUs(clip, edge, (change.position.x - down.position.x) / pxPerUs)
            if (deltaUs != lastDeltaUs) {
                lastDeltaUs = deltaUs
                when (edge) {
                    TrimEdge.START -> current().onTrim(clip.id, edge, clip.trimStartUs + deltaUs, clip.trimEndUs)
                    TrimEdge.END -> current().onTrim(clip.id, edge, clip.trimStartUs, clip.trimEndUs + deltaUs)
                }
            }
            change.consume()
        }
        current().onTrimEnd()
    }

    /** Drags one end of the selected overlay's bar. The end snaps to moments near it. */
    private suspend fun AwaitPointerEventScope.retimeBar(
        down: PointerInputChange,
        bar: OverlayBar,
        edge: TrimEdge,
        geometry: TimelineGeometry,
        playheadUs: Long,
    ) {
        down.consume()
        val moments = SnapMoments.of(geometry, current().bars, current().voices, playheadUs, bar.id)
        val reachUs = (SnapDistance.px() / geometry.pxPerUs).roundToLong()
        val snap = SnapFeedback()
        var last: Pair<Long, Long>? = null
        current().onDraggingBar(true)
        try {
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id }
                if (change == null || !change.pressed) break
                val deltaUs = ((change.position.x - down.position.x) / geometry.pxPerUs).roundToLong()
                val moved = (if (edge == TrimEdge.START) bar.startUs else bar.endUs) + deltaUs
                // An end doesn't snap to what's past the bar's other end.
                val moment = moments.near(moved, reachUs)?.takeIf { if (edge == TrimEdge.START) it < bar.endUs else it > bar.startUs }
                snap.at(moment)
                val end = moment ?: moved
                val timing = if (edge == TrimEdge.START) end to bar.endUs else bar.startUs to end
                if (timing != last) {
                    last = timing
                    current().overlay.onTiming(bar.id, timing.first, timing.second)
                }
                change.consume()
            }
            current().overlay.onTimingEnd()
        } finally {
            snap.at(null)
            current().onDraggingBar(false)
        }
    }

    /** Moves an overlay's bar in time, keeping its length. Either end snaps to moments near it. */
    private suspend fun AwaitPointerEventScope.moveBar(
        down: PointerInputChange,
        bar: OverlayBar,
        geometry: TimelineGeometry,
        playheadUs: Long,
    ) {
        current().onLongPress()
        current().overlay.onGrab(bar.id)
        val length = bar.endUs - bar.startUs
        current().onDraggingBar(true)
        try {
            dragInTime(down, bar.id, bar.startUs, length, geometry, playheadUs) { start ->
                current().overlay.onTiming(bar.id, start, start + length)
            }
            current().overlay.onTimingEnd()
        } finally {
            current().onDraggingBar(false)
        }
    }

    /** Moves a voice-over in time. Either end snaps to moments near it. */
    private suspend fun AwaitPointerEventScope.moveVoice(
        down: PointerInputChange,
        voice: VoiceBar,
        geometry: TimelineGeometry,
        playheadUs: Long,
    ) {
        current().onLongPress()
        current().voice.onGrab(voice.id)
        dragInTime(down, voice.id, voice.startUs, voice.endUs - voice.startUs, geometry, playheadUs) { start ->
            current().voice.onMove(voice.id, start)
        }
        current().voice.onMoveEnd()
    }

    /**
     * Follows the finger from [down], moving the overlay or voice-over [id], [lengthUs] long, that started at
     * [startUs]: [onMove] gets each new start, as far as it stays in the video. Either end snaps to moments near it.
     */
    private suspend fun AwaitPointerEventScope.dragInTime(
        down: PointerInputChange,
        id: String,
        startUs: Long,
        lengthUs: Long,
        geometry: TimelineGeometry,
        playheadUs: Long,
        onMove: (Long) -> Unit,
    ) {
        val moments = SnapMoments.of(geometry, current().bars, current().voices, playheadUs, id)
        val latestStart = (geometry.totalUs - lengthUs).coerceAtLeast(0)
        val reachUs = (SnapDistance.px() / geometry.pxPerUs).roundToLong()
        val snap = SnapFeedback()
        var last = startUs
        try {
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id }
                if (change == null || !change.pressed) break
                val deltaUs = ((change.position.x - down.position.x) / geometry.pxPerUs).roundToLong()
                val start = moments.startFor(startUs + deltaUs, lengthUs, reachUs).coerceIn(0, latestStart)
                // Not before the finger has moved it: where it was, it may line up with something already.
                snap.at(if (start == startUs && last == startUs) null else moments.touching(start, start + lengthUs))
                if (start != last) {
                    last = start
                    onMove(start)
                }
                change.consume()
            }
        } finally {
            snap.at(null)
        }
    }

    /** Tells a finger, with a tick, and the eye, with a line, when something dragged snaps to a moment. */
    private inner class SnapFeedback {
        private var shown: Long? = null

        /** What's dragged is on [momentUs] now, or on no moment (null). */
        fun at(momentUs: Long?) {
            if (momentUs == shown) return
            shown = momentUs
            if (momentUs != null) current().onSnap()
            current().onSnappedTo(momentUs)
        }
    }

    private suspend fun AwaitPointerEventScope.reorder(down: PointerInputChange, index: Int, geometry: TimelineGeometry) {
        current().onLongPress()
        var layout = ReorderLayout.start(
            fromIndex = index,
            count = geometry.clips.size,
            fingerX = down.position.x,
            slotPx = (ReorderSlot + ReorderGap).px(),
            viewWidthPx = geometry.viewWidthPx,
        )
        current().onReorder(layout)
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id }
            if (change == null || !change.pressed) break
            layout = layout.copy(fingerX = change.position.x)
            current().onReorder(layout)
            change.consume()
        }
        current().onReorder(null)
        if (layout.targetIndex != index) current().onMoveClip(index, layout.targetIndex)
    }

    private suspend fun AwaitPointerEventScope.scrubAndZoom(down: PointerInputChange) {
        beginScrub()
        val tracker = VelocityTracker()
        var pointerId = down.id
        // The gesture keeps its own playhead: the screen's copy may lag behind fast events.
        var target = current().playheadUs()
        // The selected overlay's or clip's keyframes catch the playhead as it passes, so it lands right on them.
        var caught: Long? = null
        while (true) {
            val event = awaitPointerEvent()
            val pressed = event.changes.filter { it.pressed }
            if (pressed.isEmpty()) break
            val geometry = current().geometry
            val zoom = event.calculateZoom()
            if (zoom != 1f) current().onZoom(zoom)
            val panX = event.calculatePan().x
            if (panX != 0f) {
                target = (target - (panX / geometry.pxPerUs).roundToLong()).coerceIn(0, geometry.totalUs)
                val reachUs = (SnapDistance.px() / geometry.pxPerUs).roundToLong()
                val keyframe = current().selectedKeyframes().minByOrNull { abs(it - target) }?.takeIf { abs(it - target) <= reachUs }
                if (keyframe != null && keyframe != caught) current().onSnap()
                caught = keyframe
                current().onScrub(keyframe ?: target)
            }
            val primary = pressed.firstOrNull { it.id == pointerId } ?: pressed.first().also {
                pointerId = it.id
                tracker.resetTracking()
            }
            tracker.addPosition(primary.uptimeMillis, primary.position)
            event.changes.forEach { if (it.positionChange() != Offset.Zero) it.consume() }
        }
        val velocity = tracker.calculateVelocity().x
        if (abs(velocity) > MinFlingVelocity.px()) fling(target, velocity) else endScrub()
    }

    private fun fling(fromUs: Long, velocityPxPerSecond: Float) {
        flingJob = scope.launch {
            AnimationState(initialValue = 0f, initialVelocity = velocityPxPerSecond).animateDecay(decay) {
                val geometry = current().geometry
                val t = (fromUs - (value / geometry.pxPerUs).roundToLong()).coerceIn(0, geometry.totalUs)
                current().onScrub(t)
                if (t == 0L || t == geometry.totalUs) cancelAnimation()
            }
            // Only a fling that ran its course ends scrubbing; a touch that stopped it decides for itself.
            endScrub()
        }
    }

    private fun beginScrub() {
        if (scrubbing) return
        scrubbing = true
        current().onScrubStart()
    }

    private fun endScrub() {
        if (!scrubbing) return
        scrubbing = false
        current().onScrubEnd()
    }
}
