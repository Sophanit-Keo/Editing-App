package io.github.sophanitkeo.editingapp.data

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.MediaKind
import io.github.sophanitkeo.editingapp.media.GifFiles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.DateTimeException
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/** What the app learns about a media file when it is imported. */
data class ProbedMedia(
    val uri: String,
    val kind: MediaKind,
    /** Length of a video, in microseconds. 0 for images. */
    val durationUs: Long,
    val info: MediaInfo,
    /** When recording started, if the file says. Used by the race clock. */
    val recordedAtEpochMs: Long?,
)

/** What the app learns about a song when it is picked. */
data class ProbedAudio(
    val uri: String,
    /** The song's title, or its file name; empty if neither is known. */
    val title: String,
    val durationUs: Long,
)

/**
 * Reads size, length, rotation, frame rate, audio and HDR facts from photos and videos, how long animated GIFs play,
 * and the length of songs.
 */
class MediaProbe(private val context: Context) {

    /** Facts about [uri], or null if it isn't a photo or video the app can read. */
    suspend fun probe(uri: Uri): ProbedMedia? = withContext(Dispatchers.IO) {
        try {
            val mime = context.contentResolver.getType(uri).orEmpty()
            when {
                mime.startsWith("video/") -> probeVideo(uri)
                mime.startsWith("image/") -> probeImage(uri)
                else -> probeVideo(uri) ?: probeImage(uri)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't read $uri", e)
            null
        }
    }

    /** The length and name of a song, or null if it isn't audio the app can read. */
    suspend fun probeAudio(uri: Uri): ProbedAudio? = withContext(Dispatchers.IO) {
        try {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val isAudio = context.contentResolver.getType(uri).orEmpty().startsWith("audio/") ||
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
                val durationMs = retriever.number(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0L
                if (!isAudio || durationMs <= 0) return@withContext null
                val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim()
                    ?.takeIf { it.isNotEmpty() } ?: fileName(uri).orEmpty()
                ProbedAudio(uri.toString(), title, durationMs * 1_000)
            } finally {
                retriever.release()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't read audio $uri", e)
            null
        }
    }

    /** The file's name without its extension, as the phone shows it. */
    private fun fileName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0)?.substringBeforeLast('.')?.trim() else null
        }?.takeIf { it.isNotEmpty() }

    private fun probeVideo(uri: Uri): ProbedMedia? {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            if (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) != "yes") return null
            val durationMs = retriever.number(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: return null
            if (durationMs <= 0) return null
            val info = MediaInfo(
                width = retriever.number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toInt() ?: 0,
                height = retriever.number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toInt() ?: 0,
                rotationDegrees = retriever.number(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toInt() ?: 0,
                frameRate = frameRate(retriever, uri, durationMs),
                hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes",
                isHdr = isHdr(retriever),
            )
            return ProbedMedia(
                uri = uri.toString(),
                kind = MediaKind.VIDEO,
                durationUs = durationMs * 1_000,
                info = info,
                recordedAtEpochMs = parseRecordingDate(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)),
            )
        } finally {
            retriever.release()
        }
    }

    private fun frameRate(retriever: MediaMetadataRetriever, uri: Uri, durationMs: Long): Float {
        // Slow-motion recordings report the rate they were captured at, which is what matters for smoothness.
        retriever.number(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)?.let { if (it > 0) return it.toFloat() }
        trackFrameRate(uri)?.let { return it }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val frames = retriever.number(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)
            if (frames != null && frames > 0) return (frames * 1000.0 / durationMs).toFloat()
        }
        return 0f
    }

    private fun trackFrameRate(uri: Uri): Float? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            (0 until extractor.trackCount)
                .map { extractor.getTrackFormat(it) }
                .firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
                ?.takeIf { it.containsKey(MediaFormat.KEY_FRAME_RATE) }
                ?.let { format ->
                    // The frame rate may be stored as an integer or a float, depending on the file.
                    runCatching { format.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat() }
                        .recoverCatching { format.getFloat(MediaFormat.KEY_FRAME_RATE) }
                        .getOrNull()
                }
                ?.takeIf { it > 0f }
        } catch (e: Exception) {
            null
        } finally {
            extractor.release()
        }
    }

    private fun isHdr(retriever: MediaMetadataRetriever): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        val transfer = retriever.number(MediaMetadataRetriever.METADATA_KEY_COLOR_TRANSFER)?.toInt()
        return transfer == MediaFormat.COLOR_TRANSFER_ST2084 || transfer == MediaFormat.COLOR_TRANSFER_HLG
    }

    private fun probeImage(uri: Uri): ProbedMedia? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val exif = context.contentResolver.openInputStream(uri)?.use { stream ->
            try {
                ExifInterface(stream)
            } catch (e: Exception) {
                null
            }
        }
        return ProbedMedia(
            uri = uri.toString(),
            kind = MediaKind.IMAGE,
            durationUs = 0,
            info = MediaInfo(
                width = bounds.outWidth,
                height = bounds.outHeight,
                rotationDegrees = exif?.rotationDegrees ?: 0,
                animationUs = animationUs(uri),
            ),
            recordedAtEpochMs = exif?.let {
                parseExifDate(
                    dateTime = it.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL),
                    offset = it.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL),
                    subSeconds = it.getAttribute(ExifInterface.TAG_SUBSEC_TIME_ORIGINAL),
                )
            },
        )
    }

    /** How long one play-through of the picture at [uri] lasts, if it's an animated GIF the app can play; 0 if not. */
    private fun animationUs(uri: Uri): Long = GifFiles.read(context, uri)?.takeIf { it.isAnimated }?.durationUs ?: 0L

    private fun MediaMetadataRetriever.number(key: Int): Double? =
        extractMetadata(key)?.trim()?.toDoubleOrNull()

    companion object {
        private const val TAG = "MediaProbe"

        private val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss[.SSS]'Z'")
        private val EXIF_DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss")

        /** Earlier dates are placeholders written by cameras without a clock, such as 1904-01-01. */
        private const val EARLIEST_PLAUSIBLE_EPOCH_MS = 946_684_800_000L // 2000-01-01

        /** Parses the `yyyyMMdd'T'HHmmss.SSS'Z'` (UTC) date that Android reports for videos. */
        fun parseRecordingDate(text: String?): Long? {
            if (text.isNullOrBlank()) return null
            return try {
                LocalDateTime.parse(text.trim(), DATE_FORMAT).toInstant(ZoneOffset.UTC).toEpochMilli()
                    .takeIf { it >= EARLIEST_PLAUSIBLE_EPOCH_MS }
            } catch (e: DateTimeParseException) {
                null
            }
        }

        /**
         * Parses a photo's EXIF capture time: `yyyy:MM:dd HH:mm:ss` in the camera's local time, with an optional
         * UTC offset (EXIF 2.31) and fraction of a second. Without an offset, the photo is assumed to have been
         * taken in [zone].
         */
        fun parseExifDate(
            dateTime: String?,
            offset: String?,
            subSeconds: String?,
            zone: ZoneId = ZoneId.systemDefault(),
        ): Long? {
            if (dateTime.isNullOrBlank()) return null
            return try {
                val local = LocalDateTime.parse(dateTime.trim(), EXIF_DATE_FORMAT)
                val zoneOffset = offset?.trim()?.takeIf { it.isNotEmpty() }?.let { text ->
                    try {
                        ZoneOffset.of(text)
                    } catch (e: DateTimeException) {
                        null
                    }
                }
                val seconds = if (zoneOffset != null) local.toInstant(zoneOffset) else local.atZone(zone).toInstant()
                // Digits of a decimal fraction: "5" is half a second. Only milliseconds are kept.
                val millis = subSeconds?.trim()?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
                    ?.let { (it + "00").take(3).toLong() } ?: 0L
                (seconds.toEpochMilli() + millis).takeIf { it >= EARLIEST_PLAUSIBLE_EPOCH_MS }
            } catch (e: DateTimeException) {
                // Such as the blank "    :  :     :  :  " that some cameras write.
                null
            }
        }
    }
}
