package io.github.sophanitkeo.editingapp.core.photo

import io.github.sophanitkeo.editingapp.core.model.CropAspect
import io.github.sophanitkeo.editingapp.core.model.CropSpec
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.Size
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A rectangle in whole pixels. */
data class IntRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

/** Geometry for the photo editor: rotation, flipping, cropping and export size. */
object PhotoGeometry {

    /** Smallest crop side, as a fraction of the image. */
    const val MIN_CROP_FRACTION: Float = 0.05f

    fun normalizeTurns(quarterTurns: Int): Int = ((quarterTurns % 4) + 4) % 4

    /** Image size after [quarterTurns] clockwise quarter turns. */
    fun orientedSize(width: Int, height: Int, quarterTurns: Int): Size =
        if (normalizeTurns(quarterTurns) % 2 == 0) Size(width, height) else Size(height, width)

    /** Where [rect] ends up when the image turns 90° clockwise: a point (x, y) moves to (1 - y, x). */
    fun rotateClockwise(rect: NormalizedRect): NormalizedRect =
        NormalizedRect(left = 1f - rect.bottom, top = rect.left, right = 1f - rect.top, bottom = rect.right)

    /** Where [rect] ends up when the image is mirrored left-to-right. */
    fun flipHorizontally(rect: NormalizedRect): NormalizedRect =
        NormalizedRect(left = 1f - rect.right, top = rect.top, right = 1f - rect.left, bottom = rect.bottom)

    /** Width/height ratio a crop must keep, or null for a free crop. */
    fun ratioOf(aspect: CropAspect, imageWidth: Int, imageHeight: Int): Float? = when (aspect) {
        CropAspect.FREE -> null
        CropAspect.ORIGINAL -> if (imageHeight > 0) imageWidth.toFloat() / imageHeight else null
        else -> aspect.width.toFloat() / aspect.height
    }

    /** The largest centered crop with [aspect]'s ratio (the full image for a free crop). */
    fun centeredCrop(imageWidth: Int, imageHeight: Int, aspect: CropAspect): NormalizedRect {
        val target = ratioOf(aspect, imageWidth, imageHeight) ?: return NormalizedRect.FULL
        if (imageWidth <= 0 || imageHeight <= 0) return NormalizedRect.FULL
        val imageRatio = imageWidth.toFloat() / imageHeight
        return if (imageRatio > target) {
            val width = target / imageRatio
            NormalizedRect(left = (1f - width) / 2f, top = 0f, right = (1f + width) / 2f, bottom = 1f)
        } else {
            val height = imageRatio / target
            NormalizedRect(left = 0f, top = (1f - height) / 2f, right = 1f, bottom = (1f + height) / 2f)
        }
    }

    /** Keeps [rect] inside the image and at least [MIN_CROP_FRACTION] on each side. */
    fun constrain(rect: NormalizedRect): NormalizedRect {
        val width = (rect.right - rect.left).coerceIn(MIN_CROP_FRACTION, 1f)
        val height = (rect.bottom - rect.top).coerceIn(MIN_CROP_FRACTION, 1f)
        val left = rect.left.coerceIn(0f, 1f - width)
        val top = rect.top.coerceIn(0f, 1f - height)
        return NormalizedRect(left, top, left + width, top + height)
    }

    fun cropPixels(rect: NormalizedRect, imageWidth: Int, imageHeight: Int): IntRect {
        val left = (rect.left * imageWidth).roundToInt().coerceIn(0, max(0, imageWidth - 1))
        val top = (rect.top * imageHeight).roundToInt().coerceIn(0, max(0, imageHeight - 1))
        val right = (rect.right * imageWidth).roundToInt().coerceIn(left + 1, max(left + 1, imageWidth))
        val bottom = (rect.bottom * imageHeight).roundToInt().coerceIn(top + 1, max(top + 1, imageHeight))
        return IntRect(left, top, right, bottom)
    }

    /** Scales a crop down (never up) so its long edge is at most [maxLongEdge]. */
    fun outputSize(cropWidth: Int, cropHeight: Int, maxLongEdge: Int): Size {
        val longEdge = max(cropWidth, cropHeight)
        if (longEdge <= maxLongEdge || longEdge <= 0) return Size(max(1, cropWidth), max(1, cropHeight))
        val scale = maxLongEdge.toDouble() / longEdge
        return Size(max(1, (cropWidth * scale).roundToInt()), max(1, (cropHeight * scale).roundToInt()))
    }

    /** Final exported size of [project]. */
    fun exportSize(project: PhotoProject): Size {
        val oriented = orientedSize(project.sourceWidth, project.sourceHeight, project.rotationQuarterTurns)
        val crop = cropPixels(project.crop.rect, oriented.width, oriented.height)
        return outputSize(crop.width, crop.height, project.export.maxLongEdgePx)
    }
}

/** Edits to a [PhotoProject], as pure functions. */
object PhotoEdits {

    fun rotateClockwise(project: PhotoProject): PhotoProject {
        val rotated = project.copy(
            rotationQuarterTurns = PhotoGeometry.normalizeTurns(project.rotationQuarterTurns + 1),
            crop = project.crop.copy(rect = PhotoGeometry.rotateClockwise(project.crop.rect)),
        )
        // A fixed-ratio crop keeps its ratio in the new orientation.
        return if (project.crop.aspect == CropAspect.FREE) rotated else setCropAspect(rotated, project.crop.aspect)
    }

    fun flipHorizontally(project: PhotoProject): PhotoProject = project.copy(
        flipHorizontal = !project.flipHorizontal,
        crop = project.crop.copy(rect = PhotoGeometry.flipHorizontally(project.crop.rect)),
    )

    /** Switches the crop ratio and resets the crop to the largest centered area with that ratio. */
    fun setCropAspect(project: PhotoProject, aspect: CropAspect): PhotoProject {
        val oriented = PhotoGeometry.orientedSize(project.sourceWidth, project.sourceHeight, project.rotationQuarterTurns)
        val rect = if (aspect == CropAspect.FREE) project.crop.rect else PhotoGeometry.centeredCrop(oriented.width, oriented.height, aspect)
        return project.copy(crop = CropSpec(rect = rect, aspect = aspect))
    }

    fun setCropRect(project: PhotoProject, rect: NormalizedRect): PhotoProject =
        project.copy(crop = project.crop.copy(rect = PhotoGeometry.constrain(rect)))

    fun resetCrop(project: PhotoProject): PhotoProject = project.copy(crop = CropSpec())

    /** Zooms the crop around its center by [factor] (above 1 zooms in), keeping it inside the image. */
    fun zoomCrop(project: PhotoProject, factor: Float): PhotoProject {
        val rect = project.crop.rect
        val width = min(1f, rect.width / factor)
        val height = min(1f, rect.height / factor)
        val centerX = (rect.left + rect.right) / 2f
        val centerY = (rect.top + rect.bottom) / 2f
        return setCropRect(
            project,
            NormalizedRect(centerX - width / 2f, centerY - height / 2f, centerX + width / 2f, centerY + height / 2f),
        )
    }
}
