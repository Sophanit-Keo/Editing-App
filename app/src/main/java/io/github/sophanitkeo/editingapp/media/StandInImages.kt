package io.github.sophanitkeo.editingapp.media

import android.graphics.Bitmap
import android.util.Log
import androidx.core.graphics.createBitmap
import io.github.sophanitkeo.editingapp.core.model.AspectRatio
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.timeline.MissingMedia
import java.io.File
import java.io.IOException

/**
 * The still the preview plays in place of a clip whose file is missing: plain dark gray, shaped like the canvas so it
 * fills it whether pictures fit or fill. The editor says what's wrong over it. One small PNG per canvas shape, made
 * in [dir] when first needed.
 */
class StandInImages(private val dir: File) {

    /**
     * [project] with stand-ins for the clips whose file is in [missing], and without its song if that's missing
     * (see [MissingMedia.withStandIns]). If the stand-in can't be written, the project is returned as it is, and
     * the preview shows its error as before.
     */
    fun apply(project: VideoProject, missing: Set<String>): VideoProject {
        if (missing.isEmpty()) return project
        val aspect = project.canvas.aspect
        val size = MediaInfo(width = aspect.width * SCALE, height = aspect.height * SCALE)
        val file = try {
            fileFor(aspect, size)
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't write the stand-in for missing clips", e)
            return project
        }
        return MissingMedia.withStandIns(project, missing, file.toURI().toString(), size)
    }

    private fun fileFor(aspect: AspectRatio, size: MediaInfo): File {
        val file = File(dir, "missing_${aspect.width}x${aspect.height}.png")
        // The cache can be cleared at any time, so check every time.
        if (file.isFile) return file
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Couldn't create $dir")
        val image = createBitmap(size.width, size.height).apply { eraseColor(COLOR) }
        try {
            val partial = File(dir, "${file.name}.tmp")
            partial.outputStream().use { out ->
                if (!image.compress(Bitmap.CompressFormat.PNG, 100, out)) throw IOException("Couldn't encode $file")
            }
            if (!partial.renameTo(file)) throw IOException("Couldn't move $partial to $file")
        } finally {
            image.recycle()
        }
        return file
    }

    private companion object {
        const val TAG = "StandInImages"

        /** Pixels per unit of the canvas's ratio: 180×320 for 9:16. The color is flat, so that's plenty. */
        const val SCALE = 20

        /** A dark gray just lighter than the editor's background, so the gap reads as a clip. */
        const val COLOR = 0xFF2A2E36.toInt()
    }
}
