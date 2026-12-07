package io.github.sophanitkeo.editingapp.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.Size
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.test.platform.app.InstrumentationRegistry
import io.github.sophanitkeo.editingapp.media.effects.TimelineLayer
import java.io.File
import java.util.Collections

/**
 * Tiny media files for device tests, made with ffmpeg (see `src/androidTest/assets`):
 * - `landscape_30fps.mp4`: 2 s, 320×180, 30 fps, with a 440 Hz tone
 * - `portrait_60fps.mp4`: 2 s, 180×320, 60 fps, with an 880 Hz tone
 * - `still.jpg`: 320×240
 * - `song_3s.m4a`: 3 s of a 330 Hz tone
 */
object TestMedia {
    val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    /** Copies a test asset into the app's cache and returns its `file://` URI. */
    fun uri(name: String): String {
        val file = File(context.cacheDir, "test-media/$name")
        if (!file.exists()) {
            file.parentFile?.mkdirs()
            InstrumentationRegistry.getInstrumentation().context.assets.open(name).use { input ->
                file.outputStream().use { input.copyTo(it) }
            }
        }
        return Uri.fromFile(file).toString()
    }

    fun output(name: String): File = File(context.cacheDir, "test-output/$name").also {
        it.parentFile?.mkdirs()
        it.delete()
    }
}

/** What an exported file contains. */
data class ExportedFile(
    val durationUs: Long,
    /** The size a viewer sees, after the rotation stored in the file. */
    val displaySize: Size,
    /** 0 before Android 9, which can't count frames. */
    val videoFrameCount: Int,
    val hasAudio: Boolean,
) {
    val frameRate: Float get() = videoFrameCount * 1_000_000f / durationUs

    companion object {
        fun read(file: File): ExportedFile {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.absolutePath)
                fun number(key: Int) = retriever.extractMetadata(key)?.toLongOrNull() ?: 0L
                val width = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH).toInt()
                val height = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT).toInt()
                val rotation = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION).toInt()
                val display = if (rotation % 180 == 0) Size(width, height) else Size(height, width)
                return ExportedFile(
                    durationUs = number(MediaMetadataRetriever.METADATA_KEY_DURATION) * 1000,
                    displaySize = display,
                    videoFrameCount = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        number(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT).toInt()
                    } else {
                        0
                    },
                    hasAudio = hasAudioTrack(file),
                )
            } finally {
                retriever.release()
            }
        }

        private fun hasAudioTrack(file: File): Boolean {
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(file.absolutePath)
                return (0 until extractor.trackCount).any {
                    extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")
                }
            } finally {
                extractor.release()
            }
        }

        /** The frame shown at [timeUs], upright as a viewer would see it. */
        fun frameAt(file: File, timeUs: Long): Bitmap {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.absolutePath)
                val frame = checkNotNull(retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)) {
                    "No frame at $timeUs µs in $file"
                }
                val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                val display = read(file).displaySize
                // Some Android versions turn the frame upright themselves; others return it as stored.
                val upright = (frame.width < frame.height) == (display.width < display.height)
                if (rotation == 0 || upright) return frame
                val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
                return Bitmap.createBitmap(frame, 0, 0, frame.width, frame.height, matrix, true)
            } finally {
                retriever.release()
            }
        }
    }
}

/** A layer that notes the time of every frame it is asked about and draws a white square in the top-left corner. */
class RecordingLayer : TimelineLayer {
    val times: MutableList<Long> = Collections.synchronizedList(mutableListOf())

    override fun frameKey(timelineUs: Long): Any {
        times += timelineUs
        return Unit
    }

    override fun draw(canvas: Canvas, timelineUs: Long) {
        val side = canvas.width / 8f
        canvas.drawRect(0f, 0f, side, side, Paint().apply { color = Color.WHITE })
    }
}

/** A per-clip overlay that only notes the presentation times Media3 gives it. */
@OptIn(UnstableApi::class)
class RecordingClipOverlay : BitmapOverlay() {
    val times: MutableList<Long> = Collections.synchronizedList(mutableListOf())
    private val empty = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        times += presentationTimeUs
        return empty
    }
}

/** Whether two colors are within [tolerance] on every channel, allowing for video compression. */
fun closeColors(expected: Int, actual: Int, tolerance: Int = 40): Boolean =
    kotlin.math.abs(Color.red(expected) - Color.red(actual)) <= tolerance &&
        kotlin.math.abs(Color.green(expected) - Color.green(actual)) <= tolerance &&
        kotlin.math.abs(Color.blue(expected) - Color.blue(actual)) <= tolerance
