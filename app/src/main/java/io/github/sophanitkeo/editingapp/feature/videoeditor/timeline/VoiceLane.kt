package io.github.sophanitkeo.editingapp.feature.videoeditor.timeline

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Mic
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
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import kotlin.math.max

/** A voice-over as the timeline shows it. */
@Immutable
data class VoiceBar(
    val id: String,
    /** "Voice 1", or what says its recording is missing. */
    val label: String,
    val startUs: Long,
    /** Where the recording ends: past the end of the video, when the video got shorter. */
    val endUs: Long,
)

/** What the voice lane can ask for. Defaults do nothing. */
class VoiceLaneActions(
    /** A tap on a voice-over's bar. */
    val onSelect: (String) -> Unit = {},
    /** A long press on a bar, before dragging it in time: selects it. */
    val onGrab: (String) -> Unit = {},
    /** A dragged bar: where the voice-over should start now. Continuous, until [onMoveEnd]. */
    val onMove: (voiceId: String, startUs: Long) -> Unit = { _, _ -> },
    val onMoveEnd: () -> Unit = {},
)

/** Voice-overs: coral, apart from the music's green and the overlays' colors. */
val VoiceBarColor = Color(0xFFF2716B)

/** What's being recorded right now: the record button's red. */
private val RecordingColor = Color(0xFFE53935)

/** The project's voice-overs as bars, oldest first, named by their order. One in [missingMedia] says so. */
@Composable
fun rememberVoiceBars(project: VideoProject, missingMedia: Set<String>): List<VoiceBar> {
    val resources = LocalResources.current
    return remember(project.voiceOvers, missingMedia, resources) {
        voiceBars(
            project,
            missingMedia,
            name = { n -> resources.getString(R.string.voice_label, n) },
            missing = { label -> resources.getString(R.string.voice_missing, label) },
        )
    }
}

/** The project's voice-overs as bars: [name] gives the label for each number from 1, [missing] for a missing one. */
fun voiceBars(
    project: VideoProject,
    missingMedia: Set<String>,
    name: (Int) -> String,
    missing: (String) -> String,
): List<VoiceBar> = project.voiceOvers.mapIndexed { i, voice ->
    val label = name(i + 1)
    VoiceBar(voice.id, if (voice.uri in missingMedia) missing(label) else label, voice.startUs, voice.endUs)
}

/** The voice-over bar under [x], the later one where bars overlap. Short bars answer as if [minWidthPx] wide. */
internal fun voiceBarAt(
    bars: List<VoiceBar>,
    geometry: TimelineGeometry,
    x: Float,
    playheadUs: Long,
    minWidthPx: Float,
): VoiceBar? = bars.lastOrNull { bar ->
    val left = geometry.xOf(bar.startUs, playheadUs)
    val right = geometry.xOf(minOf(bar.endUs, geometry.totalUs), playheadUs)
    val grow = max(0f, minWidthPx - (right - left)) / 2
    x >= left - grow && x <= right + grow
}

/**
 * The voice-over lane under the music lane, [topPx] from the top, with bars [barHeightPx] tall: a bar per voice-over,
 * as far as the video goes, and while recording, one that grows from [recordingFromUs] to the playhead.
 */
@Composable
internal fun VoiceLane(
    geometry: TimelineGeometry,
    voices: List<VoiceBar>,
    selectedVoiceId: String?,
    recordingFromUs: Long?,
    topPx: Float,
    barHeightPx: Float,
    playheadUs: () -> Long,
) {
    val textMeasurer = rememberTextMeasurer()
    val mic = rememberVectorPainter(Icons.Filled.Mic)
    val dot = rememberVectorPainter(Icons.Filled.FiberManualRecord)
    val laneColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val accent = MaterialTheme.colorScheme.primary
    val recordingLabel = stringResource(R.string.timeline_recording)
    // Measured once, not on every frame of playback.
    val labels = remember(voices, recordingLabel, textMeasurer) {
        val style = TextStyle(
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            shadow = Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 2f),
        )
        (voices.map { it.label } + recordingLabel).associateWith {
            textMeasurer.measure(it, style, maxLines = 1, softWrap = false)
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val playhead = playheadUs()
        val radius = CornerRadius(3.dp.toPx())
        val videoLeft = geometry.xOf(0, playhead)
        val videoRight = geometry.xOf(geometry.totalUs, playhead)
        val visibleLeft = videoLeft.coerceAtLeast(0f)
        val visibleRight = videoRight.coerceAtMost(size.width)
        if (visibleRight <= visibleLeft) return@Canvas
        val bottom = topPx + barHeightPx
        drawRoundRect(laneColor, Offset(visibleLeft, topPx), Size(visibleRight - visibleLeft, barHeightPx), radius)
        val pad = 4.dp.toPx()
        val iconSize = 12.dp.toPx()

        fun bar(startUs: Long, endUs: Long, color: Color, selected: Boolean, label: String, recording: Boolean) {
            val left = geometry.xOf(startUs, playhead)
            val right = geometry.xOf(minOf(endUs, geometry.totalUs), playhead)
            if (right <= left || right < 0f || left > size.width) return
            val width = right - left
            drawRoundRect(color.copy(alpha = if (selected) 0.85f else 0.6f), Offset(left, topPx), Size(width, barHeightPx), radius)
            drawRoundRect(color, Offset(left, topPx), Size(width, barHeightPx), radius, style = Stroke(1.dp.toPx()))
            val textLeft = maxOf(left, 0f)
            val textRight = minOf(right, size.width)
            if (textRight > textLeft) {
                clipRect(textLeft, topPx, textRight, bottom) {
                    translate(textLeft + pad, topPx + (barHeightPx - iconSize) / 2) {
                        with(if (recording) dot else mic) {
                            draw(Size(iconSize, iconSize), colorFilter = ColorFilter.tint(Color.White))
                        }
                    }
                    labels[label]?.let { text ->
                        val textTop = topPx + (barHeightPx - text.size.height) / 2
                        drawText(text, topLeft = Offset(textLeft + pad + iconSize + 2.dp.toPx(), textTop))
                    }
                }
            }
            if (selected) {
                val stroke = 2.dp.toPx()
                drawRect(accent, Offset(left, topPx + stroke / 2), Size(width, barHeightPx - stroke), style = Stroke(stroke))
            }
        }

        voices.forEach { voice ->
            bar(voice.startUs, voice.endUs, VoiceBarColor, voice.id == selectedVoiceId, voice.label, recording = false)
        }
        if (recordingFromUs != null && playhead > recordingFromUs) {
            bar(recordingFromUs, playhead, RecordingColor, selected = false, label = recordingLabel, recording = true)
        }
    }
}
