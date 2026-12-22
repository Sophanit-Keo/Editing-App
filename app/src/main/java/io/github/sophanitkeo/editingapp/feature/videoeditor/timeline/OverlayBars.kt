package io.github.sophanitkeo.editingapp.feature.videoeditor.timeline

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.BadgeOverlay
import io.github.sophanitkeo.editingapp.core.model.ImageOverlay
import io.github.sophanitkeo.editingapp.core.model.MediaOverlay
import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.model.Player
import io.github.sophanitkeo.editingapp.core.model.RaceClockOverlay
import io.github.sophanitkeo.editingapp.core.model.RouteOverlay
import io.github.sophanitkeo.editingapp.core.model.RouteStickerOverlay
import io.github.sophanitkeo.editingapp.core.model.ScoreboardOverlay
import io.github.sophanitkeo.editingapp.core.model.StatsOverlay
import io.github.sophanitkeo.editingapp.core.model.StickerOverlay
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.sports.ScoreTimeline
import io.github.sophanitkeo.editingapp.core.timeline.MotionEdits
import io.github.sophanitkeo.editingapp.core.timeline.OverlayLanes
import io.github.sophanitkeo.editingapp.feature.videoeditor.TrimEdge
import io.github.sophanitkeo.editingapp.feature.videoeditor.overlay.OverlayNames
import io.github.sophanitkeo.editingapp.ui.theme.toColor
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max

/** One overlay as the timeline shows it: a bar in a lane under the clips, from when it shows to when it goes. */
@Immutable
data class OverlayBar(
    val id: String,
    val startUs: Long,
    val endUs: Long,
    val lane: Int,
    val label: String,
    val color: Color,
    /** For scoreboards: each point, in the color of the side that won it. */
    val marks: List<BarMark> = emptyList(),
    /** When its keyframes are, in order: diamonds on the bar. */
    val keyframes: List<Long> = emptyList(),
)

@Immutable
data class BarMark(val timelineUs: Long, val color: Color)

/** Bar colors, one per kind of overlay. The accent stays free to mark the selected one. */
object OverlayBarColors {
    val Text = Color(0xFF5C9CEB)
    val Score = Color(0xFFFF8A50)
    val Stats = Color(0xFFB08CFF)
    val Clock = Color(0xFF3FC8D4)
    val Badge = Color(0xFFFF6E9C)
    val Route = Color(0xFF7CD67C)
    val Layer = Color(0xFFE8B84A)
}

/**
 * The project's overlays as bars, each in the first lane where it overlaps nothing. A layer whose file is in
 * [missingMedia] says it's missing.
 */
@Composable
fun rememberOverlayBars(project: VideoProject, missingMedia: Set<String> = emptySet()): List<OverlayBar> {
    val resources = LocalResources.current
    // Overlays moved in the preview, or changed in their panel, mostly have the same bars as before.
    return rememberEqual(
        remember(project.overlays, project.scoreEvents, project.clips, missingMedia, resources) {
            overlayBars(project, resources, missingMedia)
        },
    )
}

/** [value], or the equal one from before: what's given the same list as before can be left as it is on screen. */
@Composable
internal fun <T : Any> rememberEqual(value: T): T {
    val kept = remember { arrayOf<Any>(value) }
    if (kept[0] != value) kept[0] = value
    @Suppress("UNCHECKED_CAST")
    return kept[0] as T
}

fun overlayBars(project: VideoProject, resources: Resources, missingMedia: Set<String> = emptySet()): List<OverlayBar> {
    val lanes = OverlayLanes.assign(project.overlays)
    return project.overlays.mapIndexed { index, overlay ->
        val label = barLabel(overlay, resources)
        val missing = overlay is MediaOverlay && overlay.uri in missingMedia
        OverlayBar(
            id = overlay.id,
            startUs = overlay.startUs,
            endUs = overlay.endUs,
            lane = lanes[index],
            label = if (missing) resources.getString(R.string.layer_missing, label) else label,
            color = barColor(overlay),
            marks = if (overlay is ScoreboardOverlay) scoreMarks(project, overlay) else emptyList(),
            keyframes = MotionEdits.keyframeTimes(overlay),
        )
    }
}

private fun barLabel(overlay: OverlayItem, resources: Resources): String = OverlayNames.label(overlay, resources)

private fun barColor(overlay: OverlayItem): Color = when (overlay) {
    is TextOverlay -> OverlayBarColors.Text
    is ScoreboardOverlay -> OverlayBarColors.Score
    is StatsOverlay -> OverlayBarColors.Stats
    is RaceClockOverlay -> OverlayBarColors.Clock
    is BadgeOverlay, is StickerOverlay, is ImageOverlay -> OverlayBarColors.Badge
    is RouteOverlay, is RouteStickerOverlay -> OverlayBarColors.Route
    is MediaOverlay -> OverlayBarColors.Layer
}

private fun scoreMarks(project: VideoProject, board: ScoreboardOverlay): List<BarMark> {
    val a = board.config.a.color.toColor()
    val b = board.config.b.color.toColor()
    return ScoreTimeline.timedEvents(project, board.id)
        .filter { board.isVisibleAt(it.timelineUs) }
        .map { BarMark(it.timelineUs, if (it.event.player == Player.A) a else b) }
}

/**
 * Where the overlay lanes are, in pixels: [count] lanes, the first at [topPx], each [pitchPx] below the one before,
 * with bars [barHeightPx] tall.
 */
class LaneLayout(val count: Int, val topPx: Float, val pitchPx: Float, val barHeightPx: Float) {

    fun top(lane: Int): Float = topPx + lane * pitchPx

    /** The lane at height [y]. The gap above each lane counts for it; below the last lane, the last one answers. */
    fun laneAt(y: Float): Int? {
        val gap = pitchPx - barHeightPx
        if (count == 0 || y < topPx - gap) return null
        return floor((y - topPx + gap) / pitchPx).toInt().coerceIn(0, count - 1)
    }

    /**
     * The bar under ([x], [y]). Short bars answer as if at least [minWidthPx] wide, so they can still be tapped;
     * where bars of one lane meet, the later one wins, as it's drawn on top.
     */
    fun barAt(
        bars: List<OverlayBar>,
        geometry: TimelineGeometry,
        x: Float,
        y: Float,
        playheadUs: Long,
        minWidthPx: Float,
    ): OverlayBar? {
        val lane = laneAt(y) ?: return null
        return bars.lastOrNull { bar ->
            if (bar.lane != lane) return@lastOrNull false
            val left = geometry.xOf(bar.startUs, playheadUs)
            val right = geometry.xOf(bar.endUs, playheadUs)
            val grow = max(0f, minWidthPx - (right - left)) / 2
            x >= left - grow && x <= right + grow
        }
    }

    /**
     * The handle of [bar] at ([x], [y]). Like a selected clip's, its handles sit just outside its ends, [handlePx]
     * wide, and answer within [slopPx] of them; on a bar too short for both, the nearer one wins.
     */
    fun handleAt(
        bar: OverlayBar,
        geometry: TimelineGeometry,
        x: Float,
        y: Float,
        playheadUs: Long,
        handlePx: Float,
        slopPx: Float,
    ): TrimEdge? {
        if (bar.lane >= count) return null
        val top = top(bar.lane)
        if (y < top - slopPx || y > top + barHeightPx + slopPx) return null
        val left = geometry.xOf(bar.startUs, playheadUs)
        val right = geometry.xOf(bar.endUs, playheadUs)
        val onStart = x >= left - handlePx - slopPx && x <= left + slopPx
        val onEnd = x >= right - slopPx && x <= right + handlePx + slopPx
        return when {
            onStart && onEnd ->
                if (abs(x - (left - handlePx / 2)) <= abs(x - (right + handlePx / 2))) TrimEdge.START else TrimEdge.END
            onStart -> TrimEdge.START
            onEnd -> TrimEdge.END
            else -> null
        }
    }
}
