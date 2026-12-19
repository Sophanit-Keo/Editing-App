package io.github.sophanitkeo.editingapp.photo

import android.graphics.Bitmap
import android.util.Log
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.PhotoExportSettings
import io.github.sophanitkeo.editingapp.core.model.PhotoFormat
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.photo.PhotoGeometry
import io.github.sophanitkeo.editingapp.export.ExportNames
import io.github.sophanitkeo.editingapp.export.SavedPhoto
import io.github.sophanitkeo.editingapp.render.LayerImages
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.OutputStream
import kotlin.math.max
import kotlin.math.min

/** Why a photo wasn't exported. */
enum class PhotoExportFailure {
    /** The original photo can't be read: it was moved or deleted, or the app lost access to it. */
    UNREADABLE,

    /** The gallery didn't take it, usually because the phone is full. */
    NOT_SAVED,

    /** Before Android 10, saving to the gallery needs storage access, which was refused. */
    STORAGE_PERMISSION,

    /** A GIF of the route needs the linked activity's data, and its file can't be read. */
    NO_ACTIVITY,

    /** Anything else, such as running out of memory even at a smaller size. */
    UNKNOWN,
}

class PhotoExportException(val failure: PhotoExportFailure, cause: Throwable? = null) : Exception(failure.name, cause)

/** The file name extension of photos in this format. */
val PhotoFormat.extension: String
    get() = when (this) {
        PhotoFormat.JPEG -> "jpg"
        PhotoFormat.PNG -> "png"
        PhotoFormat.GIF -> RouteGifExporter.EXTENSION
    }

val PhotoFormat.mimeType: String
    get() = when (this) {
        PhotoFormat.JPEG -> "image/jpeg"
        PhotoFormat.PNG -> "image/png"
        PhotoFormat.GIF -> RouteGifExporter.MIME_TYPE
    }

/**
 * Exports photo projects as still pictures: draws the edited photo again from the original at its export size,
 * encodes it as its settings say and saves it in the gallery. GIFs are made by [RouteGifExporter].
 */
class PhotoExporter(
    /** Decodes [region] of the upright photo at `uri`, its long edge at most `maxLongEdge` pixels; null if unreadable. */
    private val decode: suspend (uri: String, maxLongEdge: Int, region: NormalizedRect) -> DecodedPhoto?,
    /** Draws a project on a new bitmap of the size given, as [PhotoRenderer.render] does, its photo layers from `layers`. */
    private val render: (
        project: PhotoProject,
        photo: DecodedPhoto,
        width: Int,
        height: Int,
        mask: Bitmap?,
        layers: LayerImages,
    ) -> Bitmap,
    /** Saves what `write` writes in the gallery, as `mimeType`; throws an [IOException] when that fails. */
    private val save: suspend (displayName: String, mimeType: String, write: (OutputStream) -> Unit) -> SavedPhoto,
    /** The pictures of a project's photo layers, as large as they're drawn on a `width`×`height` photo. */
    private val prepareLayers: suspend (project: PhotoProject, width: Int, height: Int) -> PreparedLayers =
        { _, _, _ -> PreparedLayers.NONE },
    private val now: () -> Long = System::currentTimeMillis,
    private val work: CoroutineDispatcher = Dispatchers.Default,
) {

    /**
     * Saves [project] in the gallery, with its focus effect drawn with [mask], the athlete across the whole upright
     * photo, if there is one. Photo layers whose photos can't be read are left out, as the editor shows them only as
     * outlines. If memory runs short at the project's size, it tries once more at a smaller one.
     *
     * @throws PhotoExportException when the photo can't be exported.
     */
    suspend fun export(project: PhotoProject, mask: Bitmap?): SavedPhoto {
        val image = try {
            draw(project, mask, project.export.maxLongEdgePx)
        } catch (e: OutOfMemoryError) {
            val smaller = min(project.export.maxLongEdgePx / 2, FALLBACK_LONG_EDGE)
            Log.w(TAG, "Not enough memory to export at full size; trying $smaller pixels", e)
            try {
                draw(project, mask, smaller)
            } catch (again: OutOfMemoryError) {
                throw PhotoExportException(PhotoExportFailure.UNKNOWN, again)
            }
        }
        try {
            val format = project.export.format
            val name = ExportNames.photo(project.name, now(), format.extension)
            return save(name, format.mimeType) { out -> encode(image, project.export, out) }
        } catch (e: IOException) {
            throw PhotoExportException(PhotoExportFailure.NOT_SAVED, e)
        } finally {
            image.recycle()
        }
    }

    /** [project] drawn with its long edge at most [maxLongEdge] pixels. */
    private suspend fun draw(project: PhotoProject, mask: Bitmap?, maxLongEdge: Int): Bitmap {
        val size = PhotoGeometry.exportSize(project.copy(export = project.export.copy(maxLongEdgePx = maxLongEdge)))
        // Only the part that's kept is read, with just enough pixels for the size it's drawn at.
        val photo = decode(project.sourceUri, max(size.width, size.height), PhotoGeometry.cropInSource(project))
            ?: throw PhotoExportException(PhotoExportFailure.UNREADABLE)
        return try {
            val layers = prepareLayers(project, size.width, size.height)
            try {
                withContext(work) { render(project, photo, size.width, size.height, mask, layers) }
            } finally {
                layers.recycle()
            }
        } finally {
            photo.bitmap.recycle()
        }
    }

    private fun encode(image: Bitmap, settings: PhotoExportSettings, out: OutputStream) {
        val encoded = when (settings.format) {
            PhotoFormat.JPEG -> image.compress(Bitmap.CompressFormat.JPEG, settings.jpegQuality.coerceIn(1, 100), out)
            // PNG keeps every pixel as it is: quality means nothing to it.
            PhotoFormat.PNG -> image.compress(Bitmap.CompressFormat.PNG, 100, out)
            PhotoFormat.GIF -> throw IllegalArgumentException("GIFs are made by RouteGifExporter")
        }
        if (!encoded) throw IOException("Couldn't encode the photo as ${settings.format}")
    }

    private companion object {
        const val TAG = "PhotoExporter"

        /** The long edge tried when the full size doesn't fit in memory. */
        const val FALLBACK_LONG_EDGE = 2048
    }
}
