package io.github.sophanitkeo.editingapp.media

import android.graphics.Color
import android.util.Size
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.model.AspectRatio
import io.github.sophanitkeo.editingapp.core.model.CanvasSpec
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.FilterId
import io.github.sophanitkeo.editingapp.core.model.FitMode
import io.github.sophanitkeo.editingapp.core.model.Look
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.MusicTrack
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.render.RenderPlanner
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Exports a small project that uses every part of the media pipeline, then checks the file. */
@RunWith(AndroidJUnit4::class)
class ExportSmokeTest {
    private val orange = Color.rgb(255, 136, 0)

    private val project = VideoProject(
        id = "smoke",
        name = "Smoke",
        createdAtEpochMs = 0,
        updatedAtEpochMs = 0,
        canvas = CanvasSpec(aspect = AspectRatio.RATIO_9_16, fit = FitMode.FIT, background = Rgba(orange)),
        clips = listOf(
            // The middle second of the landscape clip, in the Vivid look.
            Clip.video("a", TestMedia.uri("landscape_30fps.mp4"), 2_000_000, MediaInfo(320, 180, frameRate = 30f, hasAudio = true))
                .copy(trimStartUs = 500_000, trimEndUs = 1_500_000, look = Look(FilterId.VIVID)),
            // The 60 fps portrait clip at double speed: 1 s.
            Clip.video("b", TestMedia.uri("portrait_60fps.mp4"), 2_000_000, MediaInfo(180, 320, frameRate = 60f, hasAudio = true))
                .copy(speed = 2f),
            // A still for 1 s.
            Clip.image("c", TestMedia.uri("still.jpg"), 1_000_000, MediaInfo(320, 240)),
        ),
        // A 3 s song for 3 s of video, at half volume, fading out.
        music = MusicTrack(uri = TestMedia.uri("song_3s.m4a"), sourceDurationUs = 3_000_000, volume = 0.5f, fadeOutUs = 500_000),
    )

    @Test
    fun exportsTrimSpeedLookBarsOverlayAndMusic() {
        // 360×640 keeps the emulator quick.
        val plan = RenderPlanner.plan(project, previewShortEdge = 360)
        val composition = CompositionFactory.create(plan, Purpose.EXPORT, RecordingLayer())
        val output = TestMedia.output("smoke.mp4")
        val progress = mutableListOf<Float>()

        runBlocking { VideoExporter(TestMedia.context).export(composition, plan, output) { progress += it } }

        val file = ExportedFile.read(output)
        assertEquals(3_000_000.0, file.durationUs.toDouble(), 100_000.0)
        assertEquals(Size(360, 640), file.displaySize)
        assertTrue("No audio track", file.hasAudio)
        if (file.videoFrameCount > 0) assertTrue("${file.frameRate} fps", file.frameRate <= 31f)
        assertEquals(1f, progress.last())

        // The landscape clip leaves bars in the background color above and below it, and the timeline overlay's
        // white square sits on top, in the top-left corner.
        val frame = ExportedFile.frameAt(output, 500_000)
        assertEquals(360, frame.width)
        assertTrue("Top bar is ${Integer.toHexString(frame.getPixel(180, 100))}", closeColors(orange, frame.getPixel(180, 100)))
        assertTrue("Bottom bar is ${Integer.toHexString(frame.getPixel(180, 600))}", closeColors(orange, frame.getPixel(180, 600)))
        assertTrue("Corner is ${Integer.toHexString(frame.getPixel(15, 15))}", closeColors(Color.WHITE, frame.getPixel(15, 15)))
    }
}
