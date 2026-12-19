package io.github.sophanitkeo.editingapp.photo

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PorterDuff
import android.util.Log
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withTranslation
import io.github.sophanitkeo.editingapp.core.activity.ActivityReplay
import io.github.sophanitkeo.editingapp.core.activity.ActivityTrack
import io.github.sophanitkeo.editingapp.core.activity.ReplayMoment
import io.github.sophanitkeo.editingapp.core.gif.AnimatedGif
import io.github.sophanitkeo.editingapp.core.gif.GifPalette
import io.github.sophanitkeo.editingapp.core.model.GifStyle
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.photo.PhotoGeometry
import io.github.sophanitkeo.editingapp.core.photo.PhotoGif
import io.github.sophanitkeo.editingapp.core.photo.PhotoScene
import io.github.sophanitkeo.editingapp.core.render.OverlayScene
import io.github.sophanitkeo.editingapp.export.ExportNames
import io.github.sophanitkeo.editingapp.export.SavedPhoto
import io.github.sophanitkeo.editingapp.render.LayerImages
import io.github.sophanitkeo.editingapp.render.OverlayRenderer
import io.github.sophanitkeo.editingapp.render.OverlayTarget
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import kotlin.coroutines.coroutineContext
import kotlin.math.ceil
import kotlin.math.max

/**
 * Saves a photo's linked activity as an animated GIF ([PhotoGif]): over the photo, its routes and route stickers
 * replaying the activity while everything else, photo layers included, stays still; or the route sticker alone on a
 * see-through background, without the soft shadow a GIF can't keep.
 */
class RouteGifExporter(
    /** Decodes [region] of the upright photo at `uri`, its long edge at most `maxLongEdge` pixels; null if unreadable. */
    private val decode: suspend (uri: String, maxLongEdge: Int, region: NormalizedRect) -> DecodedPhoto?,
    /** Draws the photo with its edits, without overlays, on a new bitmap, as [PhotoRenderer.renderPhoto] does. */
    private val renderPhoto: (project: PhotoProject, photo: DecodedPhoto, width: Int, height: Int, mask: Bitmap?) -> Bitmap,
    /** A renderer for one GIF, drawing photo layers from `layers`: renderers aren't thread-safe. */
    private val overlayRenderer: (layers: LayerImages?) -> OverlayRenderer,
    /** The linked activity's data, read from its file; null when it can't be read. */
    private val readTrack: suspend (PhotoProject) -> ActivityTrack?,
    /** Saves what `write` writes in the gallery, as `mimeType`; throws an [IOException] when that fails. */
    private val save: suspend (displayName: String, mimeType: String, write: (OutputStream) -> Unit) -> SavedPhoto,
    /** The pictures of a project's photo layers, as large as they're drawn on a `width`×`height` photo. */
    private val prepareLayers: suspend (project: PhotoProject, width: Int, height: Int) -> PreparedLayers =
        { _, _, _ -> PreparedLayers.NONE },
    private val now: () -> Long = System::currentTimeMillis,
    private val work: CoroutineDispatcher = Dispatchers.Default,
) {

    /**
     * Saves [project]'s GIF in the gallery, as its export settings say. The photo's focus effect is drawn with [mask],
     * if there is one; a sticker made for the GIF shows its stats in [units]. [onFrame] hears how many of the frames
     * are drawn, from the worker thread.
     *
     * @throws PhotoExportException when the GIF can't be made or saved.
     */
    suspend fun export(
        project: PhotoProject,
        mask: Bitmap?,
        units: UnitSystem,
        onFrame: (drawn: Int, frames: Int) -> Unit = { _, _ -> },
    ): SavedPhoto {
        if (!PhotoGif.canMake(project)) throw PhotoExportException(PhotoExportFailure.NO_ACTIVITY)
        val track = readTrack(project) ?: throw PhotoExportException(PhotoExportFailure.NO_ACTIVITY)
        val bytes = try {
            when (project.export.gif.style) {
                GifStyle.OVER_PHOTO -> overPhoto(project, mask, track, onFrame)
                GifStyle.SEE_THROUGH -> stickerAlone(project, units, track, onFrame)
            }
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "Not enough memory to make the GIF", e)
            throw PhotoExportException(PhotoExportFailure.UNKNOWN, e)
        }
        try {
            return save(ExportNames.photo(project.name, now(), EXTENSION), MIME_TYPE) { it.write(bytes) }
        } catch (e: IOException) {
            throw PhotoExportException(PhotoExportFailure.NOT_SAVED, e)
        }
    }

    /** The photo with its overlays, the activity's moving: the photo is drawn once, the overlays for each frame. */
    private suspend fun overPhoto(
        project: PhotoProject,
        mask: Bitmap?,
        track: ActivityTrack,
        onFrame: (Int, Int) -> Unit,
    ): ByteArray {
        val size = PhotoGif.overPhotoSize(project)
        val photo = decode(project.sourceUri, max(size.width, size.height), PhotoGeometry.cropInSource(project))
            ?: throw PhotoExportException(PhotoExportFailure.UNREADABLE)
        val base = try {
            withContext(work) { renderPhoto(project, photo, size.width, size.height, mask) }
        } finally {
            photo.bitmap.recycle()
        }
        try {
            val layers = prepareLayers(project, size.width, size.height)
            try {
                return withContext(work) {
                    val renderer = overlayRenderer(layers)
                    val target = OverlayTarget(size.width, size.height)
                    frames(size.width, size.height, seeThrough = false, track, onFrame) { canvas, moment ->
                        canvas.drawBitmap(base, 0f, 0f, null)
                        renderer.draw(canvas, PhotoScene.of(project, track, moment), target)
                    }
                }
            } finally {
                layers.recycle()
            }
        } finally {
            base.recycle()
        }
    }

    /** The route sticker alone, upright, on a see-through background just big enough for it. */
    private suspend fun stickerAlone(
        project: PhotoProject,
        units: UnitSystem,
        track: ActivityTrack,
        onFrame: (Int, Int) -> Unit,
    ): ByteArray = withContext(work) {
        val sticker = PhotoGif.sticker(project, units) ?: throw PhotoExportException(PhotoExportFailure.NO_ACTIVITY)
        val renderer = overlayRenderer(null)
        // Laid out as on a photo this size, so it's as big and sharp as one over a photo would be.
        val layout = OverlayTarget(PhotoGif.STICKER_CANVAS, PhotoGif.STICKER_CANVAS, shadows = false)
        val whole = PhotoScene.itemOf(sticker, project, track)
        val box = renderer.measure(whole, project.sport, layout) ?: throw PhotoExportException(PhotoExportFailure.NO_ACTIVITY)
        val margin = STICKER_MARGIN * layout.unit
        val width = ceil(box.width + 2 * margin).toInt()
        val height = ceil(box.height + 2 * margin).toInt()
        frames(width, height, seeThrough = true, track, onFrame) { canvas, moment ->
            canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            val item = PhotoScene.itemOf(sticker, project, track, moment)
            // The sticker sits in the middle of the layout's canvas: move that middle to this one's.
            canvas.withTranslation((width - layout.width) / 2f, (height - layout.height) / 2f) {
                renderer.draw(this, OverlayScene(listOf(item), sport = project.sport), layout)
            }
        }
    }

    /**
     * The GIF's frames, [width] by [height], each drawn by [draw] at its moment of the replay. Its colors are the last
     * frame's, which has everything in it.
     */
    private suspend fun frames(
        width: Int,
        height: Int,
        seeThrough: Boolean,
        track: ActivityTrack,
        onFrame: (Int, Int) -> Unit,
        draw: (Canvas, ReplayMoment) -> Unit,
    ): ByteArray {
        val replay = ActivityReplay(track, PhotoGif.FRAMES)
        val frame = createBitmap(width, height)
        try {
            val canvas = Canvas(frame)
            val pixels = IntArray(width * height)
            fun drawFrame(index: Int) {
                draw(canvas, replay.momentAt(index))
                frame.getPixels(pixels, 0, width, 0, 0, width, height)
            }
            drawFrame(PhotoGif.FRAMES - 1)
            val palette = GifPalette.of(pixels, transparent = true)
            val out = ByteArrayOutputStream()
            val gif = AnimatedGif(out, width, height, palette, seeThrough = seeThrough, dither = !seeThrough)
            for (index in 0 until PhotoGif.FRAMES) {
                coroutineContext.ensureActive()
                drawFrame(index)
                gif.frame(pixels, PhotoGif.delayCs(index))
                onFrame(index + 1, PhotoGif.FRAMES)
            }
            gif.finish()
            return out.toByteArray()
        } finally {
            frame.recycle()
        }
    }

    companion object {
        const val EXTENSION: String = "gif"
        const val MIME_TYPE: String = "image/gif"

        private const val TAG = "RouteGifExporter"

        /** Room around a sticker alone, in its units. */
        private const val STICKER_MARGIN = 2f
    }
}
