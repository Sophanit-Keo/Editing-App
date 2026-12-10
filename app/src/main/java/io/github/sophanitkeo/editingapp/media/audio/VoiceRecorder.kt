package io.github.sophanitkeo.editingapp.media.audio

import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Records the user's voice into a file, for voice-overs. The app records with [MicRecorder]; tests use a fake. */
interface VoiceRecorder {
    /** Starts recording the microphone into [file], which it creates. Throws [IOException] when it can't. */
    suspend fun start(file: File)

    /**
     * Stops recording. Returns how long the recording in the file is, or null when there's nothing to keep, such as
     * when it stopped before any sound was recorded: then the file is gone.
     */
    suspend fun stop(): Long?

    /** How loud the microphone has been since the last call, 0..1, for a level meter. 0 when it isn't recording. */
    fun level(): Float
}

/**
 * Records the microphone as AAC in an MPEG-4 file (`.m4a`), which preview and export play like any song. Mono at
 * 44.1 kHz, as voices need. Starting and stopping happen off the main thread: they can take a moment.
 */
class MicRecorder(
    private val context: Context,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : VoiceRecorder {

    private val lock = Any()

    /** The recorder while it's recording, guarded by [lock]: the level is read from another thread. */
    private var recorder: MediaRecorder? = null
    private var file: File? = null

    override suspend fun start(file: File) = withContext(io) {
        check(synchronized(lock) { recorder } == null) { "Already recording" }
        file.parentFile?.mkdirs()
        val started = newRecorder()
        try {
            started.setAudioSource(MediaRecorder.AudioSource.MIC)
            started.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            started.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            started.setAudioChannels(1)
            started.setAudioSamplingRate(SAMPLE_RATE)
            started.setAudioEncodingBitRate(BIT_RATE)
            started.setOutputFile(file.absolutePath)
            started.prepare()
            started.start()
        } catch (e: Exception) {
            // The microphone is in use by another app, or not allowed, or not there at all.
            started.release()
            file.delete()
            throw IOException("Couldn't start recording", e)
        }
        synchronized(lock) {
            recorder = started
            this@MicRecorder.file = file
        }
    }

    override suspend fun stop(): Long? = withContext(io) {
        val (stopping, recorded) = synchronized(lock) {
            val stopping = recorder ?: return@withContext null
            val recorded = file
            recorder = null
            file = null
            stopping to recorded
        }
        val stopped = try {
            stopping.stop()
            true
        } catch (e: RuntimeException) {
            // Thrown when nothing was recorded: stopped right after it started.
            Log.w(TAG, "Nothing recorded", e)
            false
        } finally {
            stopping.release()
        }
        val lengthUs = if (stopped && recorded != null) lengthUs(recorded) else null
        if (lengthUs == null) recorded?.delete()
        lengthUs
    }

    override fun level(): Float = synchronized(lock) {
        try {
            (recorder?.maxAmplitude ?: 0) / MAX_AMPLITUDE
        } catch (e: IllegalStateException) {
            0f
        }
    }.coerceIn(0f, 1f)

    private fun newRecorder(): MediaRecorder =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else legacyRecorder()

    @Suppress("DEPRECATION")
    private fun legacyRecorder(): MediaRecorder = MediaRecorder()

    /** How long the recording in [file] is, or null when it can't be read. */
    private fun lengthUs(file: File): Long? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                ?.takeIf { it > 0 }
                ?.let { it * 1_000 }
        } catch (e: RuntimeException) {
            Log.w(TAG, "Couldn't read the recording", e)
            null
        } finally {
            try {
                retriever.release()
            } catch (e: IOException) {
                Log.w(TAG, "Couldn't release the retriever", e)
            }
        }
    }

    private companion object {
        const val TAG = "MicRecorder"
        const val SAMPLE_RATE = 44_100
        const val BIT_RATE = 128_000

        /** The loudest a 16-bit microphone reads. */
        const val MAX_AMPLITUDE = 32_767f
    }
}
