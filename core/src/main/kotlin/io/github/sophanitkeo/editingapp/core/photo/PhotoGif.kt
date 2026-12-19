package io.github.sophanitkeo.editingapp.core.photo

import io.github.sophanitkeo.editingapp.core.activity.ActivityReplay
import io.github.sophanitkeo.editingapp.core.activity.ActivityStats
import io.github.sophanitkeo.editingapp.core.model.PhotoFormat
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.RouteStickerOverlay
import io.github.sophanitkeo.editingapp.core.model.Size
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import kotlin.math.min

/**
 * A photo's linked activity as an animated GIF: its route drawing itself in about three seconds, holding still a
 * moment, then starting again. Over the photo, the route and route stickers on it move and the rest stays still; as a
 * sticker alone, it's the route sticker on a see-through background.
 */
object PhotoGif {
    /** GIFs are made at most this many pixels on their long edge: plenty for a phone, and quick to share. */
    const val MAX_LONG_EDGE: Int = 1080

    /** Frames from the start to the finish, both included: [ActivityReplay]'s frame count. */
    const val FRAMES: Int = 61

    /** How long the start stays up, in hundredths of a second, before the route starts drawing. */
    const val START_HOLD_CS: Int = 50

    /** Each frame of the drawing: 20 a second. */
    const val FRAME_CS: Int = 5

    /** How long the finished route stays up before the GIF starts again. */
    const val END_HOLD_CS: Int = 300

    /** The size a sticker alone is laid out on, so it's [MAX_LONG_EDGE]-sized like the rest. */
    const val STICKER_CANVAS: Int = MAX_LONG_EDGE

    /** How long frame [index] stays up, in hundredths of a second. */
    fun delayCs(index: Int): Int = when (index) {
        0 -> START_HOLD_CS
        FRAMES - 1 -> END_HOLD_CS
        else -> FRAME_CS
    }

    /** A GIF over the photo's size: the photo as exported, at most [MAX_LONG_EDGE] on its long edge. */
    fun overPhotoSize(project: PhotoProject): Size {
        val longEdge = min(project.export.maxLongEdgePx, MAX_LONG_EDGE)
        return PhotoGeometry.exportSize(project.copy(export = project.export.copy(maxLongEdgePx = longEdge)))
    }

    /** Whether a GIF can be made: the photo has an activity with a route linked. */
    fun canMake(project: PhotoProject): Boolean = project.activity?.hasRoute == true

    /** The format [project] saves in: a GIF only while one can be made, a JPEG in its place otherwise. */
    fun formatOf(project: PhotoProject): PhotoFormat =
        if (project.export.format == PhotoFormat.GIF && !canMake(project)) PhotoFormat.JPEG else project.export.format

    /** Whether anything moves in a GIF over the photo: a route marking the athlete, or a route sticker, not hidden. */
    fun movesOverPhoto(project: PhotoProject): Boolean = PhotoLayers.visible(project).any(PhotoScene::movesInReplay)

    /**
     * The sticker a GIF of the sticker alone shows: the photo's top route sticker that isn't hidden, or a new one with
     * the activity's totals in [units]; in the GIF's own color when one's chosen. Upright, in the middle, at its usual
     * size. Null without an activity.
     */
    fun sticker(project: PhotoProject, units: UnitSystem): RouteStickerOverlay? {
        val link = project.activity ?: return null
        val sticker = PhotoLayers.visible(project).filterIsInstance<RouteStickerOverlay>().lastOrNull()
            ?: PhotoOverlays.routeSticker(STICKER_ID, ActivityStats.stickerFields(link.sport, link.summary), units)
        return sticker.copy(transform = Transform(), color = project.export.gif.color ?: sticker.color)
    }

    private const val STICKER_ID = "gif-sticker"
}
