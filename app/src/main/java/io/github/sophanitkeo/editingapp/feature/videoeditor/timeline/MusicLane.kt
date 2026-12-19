package io.github.sophanitkeo.editingapp.feature.videoeditor.timeline

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.render.GainPoint
import io.github.sophanitkeo.editingapp.core.render.RenderPlanner

/** The song under the video as the timeline shows it. */
@Immutable
data class MusicBar(
    /** The song's title, or a word for it when it has none. */
    val label: String,
    /** Where the music stops: the end of the video, unless a song that doesn't repeat runs out first. */
    val endUs: Long,
    /** Where the song starts again, when it repeats. */
    val repeatsUs: List<Long>,
    /** How loud the song is (0..1) where its volume bends, from the start to [endUs]: fades, and dips under voices. */
    val levels: List<GainPoint>,
)

/** What the music lane can ask for. Defaults do nothing. */
class MusicLaneActions(
    /** A tap on the lane while there's a song: edit it. */
    val onOpen: () -> Unit = {},
    /** A tap on the lane while there's none: choose one. */
    val onAdd: () -> Unit = {},
)

/** Music under every video: green, apart from the overlay colors and the accent. */
val MusicBarColor = Color(0xFF52C98B)

/** The project's song as a bar, or null when it has none. A [missing] song says so on the bar. */
@Composable
fun rememberMusicBar(project: VideoProject, missing: Boolean = false): MusicBar? {
    val untitled = stringResource(R.string.music_untitled)
    val bar = remember(project.music, project.clips, project.voiceOvers, untitled) { musicBar(project, untitled) }
    val missingLabel = bar?.let { stringResource(R.string.music_missing, it.label) }
    return if (missing && missingLabel != null) bar.copy(label = missingLabel) else bar
}

/** The project's song as a bar, with [untitled] for a song without a title; null when it has none. */
fun musicBar(project: VideoProject, untitled: String): MusicBar? {
    val music = project.music ?: return null
    // The same plan the player follows, so the bar shows what's heard.
    val plan = RenderPlanner.music(project)
    return MusicBar(
        label = music.title.ifBlank { untitled },
        endUs = plan?.playedUs ?: 0L,
        repeatsUs = plan?.pieces.orEmpty().drop(1).map { it.timelineStartUs },
        levels = plan?.levels().orEmpty(),
    )
}

/**
 * The music lane under the overlay lanes, [topPx] from the top, with a bar [barHeightPx] tall: the song with its
 * volume drawn over time (fades and dips under voice-overs included) and a line where it repeats, or a prompt to add
 * one.
 */
@Composable
internal fun MusicLane(
    geometry: TimelineGeometry,
    music: MusicBar?,
    selected: Boolean,
    topPx: Float,
    barHeightPx: Float,
    playheadUs: () -> Long,
) {
    val textMeasurer = rememberTextMeasurer()
    val icon = rememberVectorPainter(if (music == null) Icons.Filled.Add else Icons.Filled.MusicNote)
    val laneColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val hintColor = MaterialTheme.colorScheme.onSurfaceVariant
    val accent = MaterialTheme.colorScheme.primary
    val addMusic = stringResource(R.string.timeline_add_music)
    // Measured once, not on every frame of playback.
    val label = remember(music?.label, addMusic, hintColor, textMeasurer) {
        val style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold)
        if (music == null) {
            textMeasurer.measure(addMusic, style.copy(color = hintColor), maxLines = 1, softWrap = false)
        } else {
            val shadow = Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 2f)
            textMeasurer.measure(music.label, style.copy(color = Color.White, shadow = shadow), maxLines = 1, softWrap = false)
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val playhead = playheadUs()
        val radius = CornerRadius(3.dp.toPx())
        val videoLeft = geometry.xOf(0, playhead)
        val visibleLeft = videoLeft.coerceAtLeast(0f)
        val visibleRight = geometry.xOf(geometry.totalUs, playhead).coerceAtMost(size.width)
        if (visibleRight <= visibleLeft) return@Canvas
        drawRoundRect(laneColor, Offset(visibleLeft, topPx), Size(visibleRight - visibleLeft, barHeightPx), radius)
        if (music == null) {
            drawLabel(icon, label, hintColor, visibleLeft, visibleRight, topPx, barHeightPx)
            return@Canvas
        }
        val right = geometry.xOf(music.endUs, playhead)
        if (music.endUs <= 0 || right < 0) return@Canvas
        val bottom = topPx + barHeightPx
        val width = right - videoLeft
        drawRoundRect(MusicBarColor.copy(alpha = if (selected) 0.4f else 0.25f), Offset(videoLeft, topPx), Size(width, barHeightPx), radius)
        // How loud the song is along the video: up over the fade-in, down under voice-overs and over the fade-out.
        val full = barHeightPx - 2.dp.toPx()
        val volume = Path().apply {
            moveTo(videoLeft, bottom)
            music.levels.forEach { point -> lineTo(geometry.xOf(point.atUs, playhead), bottom - full * point.gain) }
            lineTo(right, bottom)
            close()
        }
        clipRect(videoLeft, topPx, right, bottom) {
            drawPath(volume, MusicBarColor.copy(alpha = if (selected) 0.85f else 0.6f))
        }
        music.repeatsUs.forEach { t ->
            val x = geometry.xOf(t, playhead)
            if (x >= 0f && x <= size.width) {
                drawLine(Color.Black.copy(alpha = 0.6f), Offset(x, topPx), Offset(x, bottom), 1.5.dp.toPx())
            }
        }
        drawRoundRect(MusicBarColor, Offset(videoLeft, topPx), Size(width, barHeightPx), radius, style = Stroke(1.dp.toPx()))
        drawLabel(icon, label, Color.White, visibleLeft, minOf(right, size.width), topPx, barHeightPx)
        if (selected) {
            val stroke = 2.dp.toPx()
            drawRect(accent, Offset(videoLeft, topPx + stroke / 2), Size(width, barHeightPx - stroke), style = Stroke(stroke))
        }
    }
}

/** An icon and a label at the left of what's visible of a bar, cut off at its end. */
private fun DrawScope.drawLabel(
    icon: Painter,
    label: TextLayoutResult,
    iconColor: Color,
    left: Float,
    right: Float,
    top: Float,
    height: Float,
) {
    if (right <= left) return
    val pad = 4.dp.toPx()
    val iconSize = 12.dp.toPx()
    clipRect(left, top, right, top + height) {
        translate(left + pad, top + (height - iconSize) / 2) {
            with(icon) { draw(Size(iconSize, iconSize), colorFilter = ColorFilter.tint(iconColor)) }
        }
        drawText(label, topLeft = Offset(left + pad + iconSize + 2.dp.toPx(), top + (height - label.size.height) / 2))
    }
}
