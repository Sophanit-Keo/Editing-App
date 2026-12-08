package io.github.sophanitkeo.editingapp.render

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.MediaKind
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.StatType
import io.github.sophanitkeo.editingapp.core.model.StatsOverlay
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.render.OverlayTimeline
import io.github.sophanitkeo.editingapp.core.template.TemplateMedia
import io.github.sophanitkeo.editingapp.core.template.VideoTemplate
import io.github.sophanitkeo.editingapp.core.template.VideoTemplates
import io.github.sophanitkeo.editingapp.core.timeline.TimelineMath
import io.github.sophanitkeo.editingapp.feature.templates.VideoTemplateText
import io.github.sophanitkeo.editingapp.media.effects.OverlayTimelineLayer
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Locale

/** What the template videos show, drawn as exports draw them: three moments of each, on stand-in footage. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class TemplateFramesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val renderer = OverlayRenderer(OverlayFonts(context), OverlayStrings.from(context.resources), Locale.US)

    private fun at(month: Int, day: Int, hour: Int = 9, minute: Int = 0): Long =
        LocalDateTime.of(2026, month, day, hour, minute).toInstant(ZoneOffset.UTC).toEpochMilli()

    private fun video(seconds: Int, takenAt: Long) = TemplateMedia(
        "content://media/v$takenAt",
        MediaKind.VIDEO,
        seconds * 1_000_000L,
        MediaInfo(1920, 1080, frameRate = 30f),
        takenAt,
    )

    private fun photo(takenAt: Long) = TemplateMedia("content://media/p$takenAt", MediaKind.IMAGE, 0, MediaInfo(4000, 3000), takenAt)

    private fun build(template: VideoTemplate, media: List<TemplateMedia>): VideoProject {
        var next = 0
        return VideoTemplates.build(
            template = template,
            media = media,
            song = VideoTemplates.defaultSong(template),
            sport = Sport.RUNNING,
            words = VideoTemplateText.wording(context.resources, Sport.RUNNING, Locale.US, ZoneOffset.UTC),
            zone = ZoneOffset.UTC,
            id = "p",
            name = "Recap",
            nowEpochMs = at(12, 8),
        ) { "id${next++}" }
    }

    @Test
    fun frames() {
        val year = build(
            VideoTemplate.YEAR_IN_REVIEW,
            listOf(video(8, at(1, 4)), photo(at(1, 20)), video(6, at(3, 2)), video(12, at(6, 15)), video(9, at(11, 1))),
        )
        // The finishes' stats as they'd be typed in: without numbers, they're left out of the video.
        val race = build(
            VideoTemplate.RACE_DAY,
            listOf(video(20, at(10, 4, 7)), video(30, at(10, 4, 7, 21)), photo(at(10, 4, 7, 30)), video(15, at(10, 4, 7, 44))),
        ).withStats(StatType.DISTANCE to 10_000.0, StatType.TIME to 2_537.0, StatType.PACE to 253.7)
        val pb = build(VideoTemplate.PERSONAL_BEST, listOf(video(10, at(4, 2)), video(10, at(4, 3)), video(10, at(4, 5))))
            .withStats(StatType.TIME to 2_292.0)
        // The opening, a moment in the middle and the end of each.
        val moments = listOf(year to 0, year to 2, year to 4, race to 0, race to 1, race to 3, pb to 0, pb to 1, pb to 2)

        val width = 540
        val height = 960
        val gap = 12
        val sheet = createBitmap(3 * width / 2 + 2 * gap, 3 * height / 2 + 2 * gap)
        val sheetCanvas = Canvas(sheet)
        sheetCanvas.drawColor(Color.BLACK)
        moments.forEachIndexed { i, (project, clip) ->
            val frame = createBitmap(width, height)
            val canvas = Canvas(frame)
            footage(canvas, width, height, i)
            OverlayTimelineLayer(OverlayTimeline(project), renderer).draw(canvas, middleOf(project, clip))
            val left = (i % 3) * (width / 2 + gap)
            val top = (i / 3) * (height / 2 + gap)
            sheetCanvas.drawBitmap(frame, null, Rect(left, top, left + width / 2, top + height / 2), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        sheet.captureRoboImage("src/test/screenshots/template_frames.png")
    }

    private fun VideoProject.withStats(vararg values: Pair<StatType, Double>): VideoProject = copy(
        overlays = overlays.map { overlay ->
            if (overlay !is StatsOverlay) return@map overlay
            overlay.copy(fields = overlay.fields.map { field -> field.copy(value = values.toMap()[field.stat] ?: field.value) })
        },
    )

    /** The middle of clip [index] on the timeline. */
    private fun middleOf(project: VideoProject, index: Int): Long =
        TimelineMath.startTimesUs(project.clips)[index] + TimelineMath.durationUs(project.clips[index]) / 2

    /** Stand-in footage: a sky over a track, in a different light for each frame. */
    private fun footage(canvas: Canvas, width: Int, height: Int, seed: Int) {
        val skies = intArrayOf(0xFF6FA8DC.toInt(), 0xFFF6B26B.toInt(), 0xFF8E7CC3.toInt())
        val paint = Paint().apply {
            shader = LinearGradient(
                0f,
                0f,
                0f,
                height.toFloat(),
                intArrayOf(skies[seed % skies.size], 0xFFDDDDDD.toInt(), 0xFFB45F3C.toInt(), 0xFF7A3B22.toInt()),
                floatArrayOf(0f, 0.55f, 0.6f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }
}
