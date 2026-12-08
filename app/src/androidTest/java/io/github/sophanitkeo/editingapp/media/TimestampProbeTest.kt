package io.github.sophanitkeo.editingapp.media

import android.graphics.PixelFormat
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.OverlayEffect
import androidx.media3.transformer.Composition
import androidx.media3.transformer.CompositionPlayer
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.render.RenderPlanner
import io.github.sophanitkeo.editingapp.media.effects.SegmentTimes
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Pins down the presentation times Media3 gives effects. The app assumes that effects see timeline time, at any
 * clip speed, in both export and preview: effects on the whole composition, which decide when scoreboards, clocks
 * and text appear (see `TimelineOverlay.timelineUsFor`), and the effects all clips share, which find a frame's clip
 * from its time (see `SegmentTimes`).
 */
@OptIn(UnstableApi::class, ExperimentalApi::class)
@RunWith(AndroidJUnit4::class)
class TimestampProbeTest {
    private val info = MediaInfo(width = 320, height = 180, frameRate = 30f, hasAudio = true)

    // a: 2 s at normal speed, then b: 2 s at half speed, which fills the timeline from 2 s to 6 s.
    private val project = VideoProject(
        id = "probe",
        name = "Probe",
        createdAtEpochMs = 0,
        updatedAtEpochMs = 0,
        clips = listOf(
            Clip.video("a", TestMedia.uri("landscape_30fps.mp4"), 2_000_000, info),
            Clip.video("b", TestMedia.uri("landscape_30fps.mp4"), 2_000_000, info).copy(speed = 0.5f),
        ),
    )

    // Small frames keep the emulator quick.
    private val plan = RenderPlanner.plan(project, previewShortEdge = 180)

    @Test
    fun exportGivesCompositionEffectsTimelineTime() {
        val layer = RecordingLayer()
        val clipProbe = RecordingClipOverlay()
        val composition = withProbeOnSecondClip(CompositionFactory.create(plan, Purpose.EXPORT, layer), clipProbe)
        val output = TestMedia.output("probe.mp4")

        runBlocking { VideoExporter(TestMedia.context).export(composition, plan, output) }

        Log.i(TAG, "Export, composition effect times (µs): ${layer.times}")
        Log.i(TAG, "Export, second clip's own effect times (µs): ${clipProbe.times}")
        assertTimelineTimes(layer.times.toList(), strictSpacing = true)
        assertSecondClipTimes(clipProbe.times.toList())
    }

    @Test
    fun previewGivesCompositionEffectsTimelineTime() {
        val layer = RecordingLayer()
        val clipProbe = RecordingClipOverlay()
        val composition = withProbeOnSecondClip(CompositionFactory.create(plan, Purpose.PREVIEW, layer), clipProbe)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val ended = CountDownLatch(1)
        val error = AtomicReference<PlaybackException?>()
        // The player draws into an ImageReader whose frames are thrown away, standing in for the screen.
        val readerThread = HandlerThread("frames").apply { start() }
        val reader = ImageReader.newInstance(plan.width, plan.height, PixelFormat.RGBA_8888, 3)
        reader.setOnImageAvailableListener({ it.acquireLatestImage()?.close() }, Handler(readerThread.looper))
        lateinit var player: CompositionPlayer
        instrumentation.runOnMainSync {
            player = CompositionPlayer.Builder(TestMedia.context).build()
            player.setVideoSurface(reader.surface, Size(plan.width, plan.height))
            player.addListener(
                object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_ENDED) ended.countDown()
                    }

                    override fun onPlayerError(e: PlaybackException) {
                        error.set(e)
                        ended.countDown()
                    }
                },
            )
            player.setComposition(composition)
            player.prepare()
            player.play()
        }
        val finished = ended.await(60, TimeUnit.SECONDS)
        instrumentation.runOnMainSync { player.release() }
        reader.close()
        readerThread.quitSafely()

        error.get()?.let { throw AssertionError("Playback failed", it) }
        assertTrue("Playback didn't reach the end", finished)
        Log.i(TAG, "Preview, composition effect times (µs): ${layer.times}")
        Log.i(TAG, "Preview, second clip's own effect times (µs): ${clipProbe.times}")
        // Live playback may skip late frames, so the spacing check is looser.
        assertTimelineTimes(layer.times.toList(), strictSpacing = false)
        assertSecondClipTimes(clipProbe.times.toList())
    }

    /** The second clip's own effects see the second clip's part of the timeline, from 2 s to 6 s. */
    private fun assertSecondClipTimes(times: List<Long>) {
        assertTrue("Only ${times.size} frames of the second clip", times.size > 10)
        val window = (2_000_000L - SegmentTimes.TOLERANCE_US) until 6_000_000L
        assertTrue("Second clip's frames at $times", times.all { it in window })
        assertTrue("Second clip starts at ${times.min()} µs", times.min() < 2_100_000L)
    }

    private fun assertTimelineTimes(times: List<Long>, strictSpacing: Boolean) {
        assertTrue("Only ${times.size} frames", times.size > 30)
        assertTrue("First frame at ${times.first()} µs", times.first() < 100_000)
        assertTrue("Last frame at ${times.last()} µs", times.last() in 5_700_000L until 6_000_000L)
        assertTrue("Times go back: $times", times.zipWithNext().all { (a, b) -> b >= a })
        // The second clip starts 2 s into the timeline...
        assertTrue("Nothing near 2 s: $times", times.any { it in 2_000_000L..2_150_000L })
        // ...and at half speed each 30 fps source frame stays for two frame intervals, about 67 ms.
        val secondClip = times.filter { it >= 2_000_000L }.distinct()
        val gaps = secondClip.zipWithNext { a, b -> b - a }.sorted()
        val gap = if (strictSpacing) gaps[gaps.size / 2] else gaps.first()
        assertTrue("Frames $gap µs apart: $secondClip", gap in 60_000L..73_000L)
    }

    /** The same composition, with [probe] added to the effects of the second clip. */
    private fun withProbeOnSecondClip(composition: Composition, probe: RecordingClipOverlay): Composition {
        val main = composition.sequences[0]
        val items = main.editedMediaItems.mapIndexed { index, item ->
            if (index != 1) return@mapIndexed item
            item.buildUpon()
                .setEffects(Effects(item.effects.audioProcessors, item.effects.videoEffects + OverlayEffect(listOf(probe))))
                .build()
        }
        val sequence = EditedMediaItemSequence.Builder(main.trackTypes).addItems(items).build()
        return Composition.Builder(listOf(sequence) + composition.sequences.drop(1))
            .setEffects(composition.effects)
            .setHdrMode(composition.hdrMode)
            .build()
    }

    private companion object {
        const val TAG = "TimestampProbe"
    }
}
