package io.github.sophanitkeo.editingapp.core.activity

import io.github.sophanitkeo.editingapp.core.model.ActivityLink
import io.github.sophanitkeo.editingapp.core.model.ActivitySource
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.ZipInputStream

/** Activity file formats the app reads. */
enum class ActivityFormat(val extension: String) {
    /** What Garmin watches record. */
    FIT("fit"),
}

/** An activity file's bytes, unpacked from any archive, and its format. */
class ActivityFile(val format: ActivityFormat, val bytes: ByteArray)

/** Reads activity files, such as those Garmin Connect hands out. */
object ActivityFiles {

    /** The biggest activity file read. A day-long FIT recording is a few megabytes. */
    const val MAX_FILE_BYTES: Int = 64 * 1024 * 1024

    /** The folder in a project's folder where its activity file is kept. */
    const val FOLDER: String = "activity"

    /**
     * The activity file in [bytes]: an activity file itself, or a ZIP archive holding one, which is how Garmin Connect
     * hands out an activity's original file.
     */
    fun open(bytes: ByteArray): ActivityFile {
        formatOf(bytes)?.let { return ActivityFile(it, bytes) }
        if (isZip(bytes)) return unzip(bytes)
        throw ActivityFileException("Not an activity file this app can read")
    }

    /** Reads the activity in [file]. */
    fun read(file: ActivityFile): ActivityTrack = when (file.format) {
        ActivityFormat.FIT -> FitActivity.decode(file.bytes)
    }

    /** Reads the activity in [bytes], unpacking it first if it's in a ZIP archive. */
    fun read(bytes: ByteArray): ActivityTrack = read(open(bytes))

    fun formatOf(bytes: ByteArray): ActivityFormat? = if (FitReader.isFit(bytes)) ActivityFormat.FIT else null

    /** The file name an activity is kept under in its project, unique enough to tell activities apart. */
    fun fileName(format: ActivityFormat, key: String): String {
        val safe = key.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(40).ifEmpty { "activity" }
        return "$safe.${format.extension}"
    }

    /**
     * A link to [track] for a project, saved as [file] in the project's activity folder. [name] is what the activity
     * is called, for example in Garmin Connect.
     */
    fun linkTo(
        track: ActivityTrack,
        file: String,
        name: String,
        source: ActivitySource,
        garminActivityId: Long? = null,
    ): ActivityLink = ActivityLink(
        file = file,
        name = name.ifBlank { track.name.orEmpty() },
        source = source,
        garminActivityId = garminActivityId,
        sport = track.sport,
        startEpochMs = track.startEpochMs,
        endEpochMs = track.endEpochMs,
        utcOffsetMinutes = track.utcOffsetMinutes,
        summary = track.summary,
        hasRoute = track.hasRoute,
        hasElevation = track.hasElevation,
    )

    private fun isZip(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte() &&
            bytes[2].toInt() == 3 && bytes[3].toInt() == 4

    /** The first activity file in a ZIP archive. Entries are only ever read into memory, never written out by name. */
    private fun unzip(bytes: ByteArray): ActivityFile {
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory) continue
                    val content = readLimited(zip)
                    formatOf(content)?.let { return ActivityFile(it, content) }
                }
            }
        } catch (e: IOException) {
            throw ActivityFileException("The archive is damaged", e)
        }
        throw ActivityFileException("The archive holds no activity file this app can read")
    }

    private fun readLimited(zip: ZipInputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = zip.read(buffer)
            if (count < 0) break
            if (out.size() + count > MAX_FILE_BYTES) throw ActivityFileException("The activity file is too big")
            out.write(buffer, 0, count)
        }
        return out.toByteArray()
    }
}
