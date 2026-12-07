package io.github.sophanitkeo.editingapp.media

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import io.github.sophanitkeo.editingapp.core.model.VideoCodec
import io.github.sophanitkeo.editingapp.core.render.ExportMath
import io.github.sophanitkeo.editingapp.core.render.RenderPlan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Renders a composition to an MP4 file with Media3's Transformer, using the phone's hardware encoders. */
@OptIn(UnstableApi::class)
class VideoExporter(private val context: Context) {

    /**
     * Exports [composition] to [output] with the codec and bitrate of [plan]. Suspends until the file is complete
     * and reports progress, from 0 to 1, a few times a second. Cancelling the coroutine stops the export and
     * deletes the partial file.
     *
     * @throws ExportException when Media3 can't read, process or write the media.
     */
    suspend fun export(
        composition: Composition,
        plan: RenderPlan,
        output: File,
        onProgress: (Float) -> Unit = {},
    ): ExportResult = withContext(Dispatchers.Main) {
        output.parentFile?.mkdirs()
        val done = CompletableDeferred<ExportResult>()
        val transformer = Transformer.Builder(context)
            .setVideoMimeType(videoMimeType(plan.codec))
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(
                DefaultEncoderFactory.Builder(context)
                    .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(plan.videoBitrateBps).build())
                    .setRequestedAudioEncoderSettings(
                        AudioEncoderSettings.Builder().setBitrate(ExportMath.AUDIO_BITRATE_BPS).build(),
                    )
                    // Phones differ in what their encoders accept; let Media3 pick the closest settings that work.
                    .setEnableFallback(true)
                    .build(),
            )
            .addListener(
                object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        done.complete(exportResult)
                    }

                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        done.completeExceptionally(exportException)
                    }
                },
            )
            .build()
        transformer.start(composition, output.absolutePath)
        try {
            coroutineScope {
                val progress = launch {
                    val holder = ProgressHolder()
                    while (isActive) {
                        if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                            onProgress(holder.progress / 100f)
                        }
                        delay(PROGRESS_INTERVAL_MS)
                    }
                }
                try {
                    done.await().also { onProgress(1f) }
                } finally {
                    progress.cancel()
                }
            }
        } catch (e: CancellationException) {
            transformer.cancel()
            output.delete()
            throw e
        } catch (e: ExportException) {
            output.delete()
            throw e
        }
    }

    companion object {
        private const val PROGRESS_INTERVAL_MS = 250L

        fun videoMimeType(codec: VideoCodec): String = when (codec) {
            VideoCodec.H264 -> MimeTypes.VIDEO_H264
            VideoCodec.HEVC -> MimeTypes.VIDEO_H265
        }
    }
}
