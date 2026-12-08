package io.github.sophanitkeo.editingapp.data

import android.util.Log
import io.github.sophanitkeo.editingapp.core.activity.ActivityFileException
import io.github.sophanitkeo.editingapp.core.activity.ActivityFiles
import io.github.sophanitkeo.editingapp.core.activity.ActivityTrack
import io.github.sophanitkeo.editingapp.core.model.ActivityLink
import io.github.sophanitkeo.editingapp.core.model.ActivitySource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Watch activities linked to projects. A project keeps its activity's original file in its folder
 * (`activity/<file>`), so it never needs the network again; the track read from it is kept in memory for the projects
 * open now.
 *
 * Files stay until the project is deleted, so undoing a change of activity finds the old one, and [prune] tidies up
 * those nothing uses when a project opens.
 */
class ActivityStore(
    private val projectDir: (String) -> File,
    private val io: CoroutineDispatcher,
) {
    private val cache = object : LinkedHashMap<String, ActivityTrack>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ActivityTrack>?): Boolean = size > CACHE_SIZE
    }

    /**
     * Reads the activity in [bytes] (an activity file, or the ZIP archive Garmin Connect hands out), keeps its file
     * in project [projectId]'s folder under a name made from [key], and returns a link to it for the project. Throws
     * [ActivityFileException] if it holds no activity, and [IOException] if it can't be saved.
     */
    suspend fun attach(
        projectId: String,
        bytes: ByteArray,
        key: String,
        name: String,
        source: ActivitySource,
        garminActivityId: Long? = null,
    ): ActivityLink = withContext(io) {
        val file = ActivityFiles.open(bytes)
        val track = ActivityFiles.read(file)
        val dir = folder(projectId)
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Couldn't create $dir")
        val target = freeTarget(dir, ActivityFiles.fileName(file.format, key), file.bytes)
        if (!target.isFile) {
            val temp = File(dir, "${target.name}.tmp")
            temp.writeBytes(file.bytes)
            if (!temp.renameTo(target)) {
                temp.delete()
                throw IOException("Couldn't save $target")
            }
        }
        synchronized(cache) { cache[cacheKey(projectId, target.name)] = track }
        ActivityFiles.linkTo(track, target.name, name, source, garminActivityId)
    }

    /**
     * Where to keep [bytes] as [fileName]: that file, unless one of that name holding something else is there, such
     * as another activity file named the same, which older versions of the project may still use. Then the name gets
     * a number. A file already holding [bytes] is used as it is.
     */
    private fun freeTarget(dir: File, fileName: String, bytes: ByteArray): File {
        val stem = fileName.substringBeforeLast('.')
        val extension = fileName.substringAfterLast('.', "")
        var candidate = File(dir, fileName)
        var number = 2
        while (candidate.isFile && !holds(candidate, bytes)) {
            candidate = File(dir, if (extension.isEmpty()) "$stem-$number" else "$stem-$number.$extension")
            number++
        }
        return candidate
    }

    private fun holds(file: File, bytes: ByteArray): Boolean =
        file.length() == bytes.size.toLong() && file.readBytes().contentEquals(bytes)

    /** The track of [link] in project [projectId], or null when its file is gone or can't be read. */
    suspend fun track(projectId: String, link: ActivityLink): ActivityTrack? = withContext(io) { readTrack(projectId, link) }

    /** The track of [link] in project [projectId] if it's in memory, without reading its file. */
    fun cachedTrack(projectId: String, link: ActivityLink?): ActivityTrack? =
        link?.let { synchronized(cache) { cache[cacheKey(projectId, it.file)] } }

    /** Like [track], on the calling thread: for work already off the main thread, such as an export. */
    fun readTrack(projectId: String, link: ActivityLink?): ActivityTrack? {
        if (link == null) return null
        val key = cacheKey(projectId, link.file)
        synchronized(cache) { cache[key] }?.let { return it }
        val file = File(folder(projectId), link.file)
        if (!file.isFile || file.parentFile != folder(projectId)) return null
        return try {
            if (file.length() > ActivityFiles.MAX_FILE_BYTES) throw ActivityFileException("Too big")
            ActivityFiles.read(file.readBytes()).also { track -> synchronized(cache) { cache[key] = track } }
        } catch (e: ActivityFileException) {
            Log.w(TAG, "Can't read the activity of project $projectId", e)
            null
        } catch (e: IOException) {
            Log.w(TAG, "Can't read the activity of project $projectId", e)
            null
        }
    }

    /** Deletes the activity files of project [projectId] other than [keep]. */
    suspend fun prune(projectId: String, keep: String?) {
        withContext(io) {
            for (file in folder(projectId).listFiles().orEmpty()) {
                if (file.name == keep) continue
                file.delete()
                synchronized(cache) { cache.remove(cacheKey(projectId, file.name)) }
            }
        }
    }

    private fun folder(projectId: String): File = File(projectDir(projectId), ActivityFiles.FOLDER)

    private fun cacheKey(projectId: String, file: String): String = "$projectId/$file"

    private companion object {
        const val TAG = "ActivityStore"

        /** Tracks kept in memory: the project open now and the one before, which is enough to go back and forth. */
        const val CACHE_SIZE = 2
    }
}
