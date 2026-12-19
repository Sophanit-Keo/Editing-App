package io.github.sophanitkeo.editingapp.core.photo

import io.github.sophanitkeo.editingapp.core.activity.ActivitySync
import io.github.sophanitkeo.editingapp.core.model.CropAspect
import io.github.sophanitkeo.editingapp.core.model.CropSpec
import io.github.sophanitkeo.editingapp.core.model.FocusMode
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.core.model.PhotoExportSettings
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.Size
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A point in normalized image coordinates (0..1 on both axes). */
data class NormalizedPoint(val x: Float, val y: Float)

/** A photo decoded at [width]×[height], keeping only [crop] of it (all of it when null). */
data class DecodePlan(val width: Int, val height: Int, val crop: IntRect?) {
    /** The part of the photo decoded, normalized: what was asked for, give or take rounding to whole pixels. */
    val region: NormalizedRect
        get() = crop?.let {
            NormalizedRect(
                left = it.left.toFloat() / width,
                top = it.top.toFloat() / height,
                right = it.right.toFloat() / width,
                bottom = it.bottom.toFloat() / height,
            )
        } ?: NormalizedRect.FULL
}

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

    /**
     * Where a point of the upright source ends up in the photo as shown: turned [quarterTurns] times clockwise, then
     * mirrored left to right if [flipHorizontal]. Crops are in these shown coordinates.
     */
    fun toShown(point: NormalizedPoint, quarterTurns: Int, flipHorizontal: Boolean): NormalizedPoint =
        shownTransform(quarterTurns, flipHorizontal).map(point)

    /** [toShown] as a transform of normalized coordinates. */
    fun shownTransform(quarterTurns: Int, flipHorizontal: Boolean): Affine {
        var transform = Affine.IDENTITY
        repeat(normalizeTurns(quarterTurns)) { transform = transform.then(Affine.QUARTER_TURN) }
        return if (flipHorizontal) transform.then(Affine.MIRROR) else transform
    }

    /** The part of the upright photo [project]'s crop keeps, in its normalized coordinates: what an export reads. */
    fun cropInSource(project: PhotoProject): NormalizedRect =
        shownTransform(project.rotationQuarterTurns, project.flipHorizontal).inverse().mapRect(project.crop.rect)

    /**
     * Where the pixels of a [bitmapWidth]×[bitmapHeight] bitmap holding [region] of the upright photo go on a
     * [outputWidth]×[outputHeight] canvas showing [crop] of the photo turned [quarterTurns] times and mirrored if
     * [flipHorizontal]. [region] and [crop] are normalized, [region] in the upright photo and [crop] as shown.
     */
    fun drawTransform(
        quarterTurns: Int,
        flipHorizontal: Boolean,
        crop: NormalizedRect,
        region: NormalizedRect,
        bitmapWidth: Int,
        bitmapHeight: Int,
        outputWidth: Float,
        outputHeight: Float,
    ): Affine {
        val toUpright = Affine.scale(region.width / bitmapWidth, region.height / bitmapHeight)
            .then(Affine.translate(region.left, region.top))
        val toOutput = Affine.translate(-crop.left, -crop.top)
            .then(Affine.scale(outputWidth / crop.width, outputHeight / crop.height))
        return toUpright.then(shownTransform(quarterTurns, flipHorizontal)).then(toOutput)
    }

    /** [drawTransform] for [project] as exported: turned, mirrored and cropped. */
    fun drawTransform(
        project: PhotoProject,
        region: NormalizedRect,
        bitmapWidth: Int,
        bitmapHeight: Int,
        outputWidth: Float,
        outputHeight: Float,
    ): Affine = drawTransform(
        project.rotationQuarterTurns,
        project.flipHorizontal,
        project.crop.rect,
        region,
        bitmapWidth,
        bitmapHeight,
        outputWidth,
        outputHeight,
    )

    /**
     * How to decode [region] of a [width]×[height] upright photo so the region's long edge is at most [maxLongEdge]
     * pixels: the whole photo's size after scaling (never up), and the region in those pixels, or null for all of it.
     */
    fun decodePlan(width: Int, height: Int, region: NormalizedRect, maxLongEdge: Int): DecodePlan {
        val regionLongEdge = max(width * region.width, height * region.height)
        val scale = if (regionLongEdge <= maxLongEdge || regionLongEdge <= 0f) 1f else maxLongEdge / regionLongEdge
        val scaledWidth = max(1, (width * scale).roundToInt())
        val scaledHeight = max(1, (height * scale).roundToInt())
        val crop = if (region == NormalizedRect.FULL) null else cropPixels(region, scaledWidth, scaledHeight)
        return DecodePlan(scaledWidth, scaledHeight, crop)
    }

    /**
     * The largest power of two to divide a photo's sides by while decoding that still leaves [neededSide] of its
     * [side] pixels: decoders skip pixels in such steps quickly, before any exact scaling.
     */
    fun sampleSize(side: Int, neededSide: Int): Int {
        var sample = 1
        while (neededSide > 0 && side / (sample * 2) >= neededSide) sample *= 2
        return sample
    }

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

    /**
     * [rect] made [ratio] (its width over its height, in normalized units) around its center, by shortening the side
     * that's too long. [rect] itself if it has that shape already, give or take rounding.
     */
    fun fitRatio(rect: NormalizedRect, ratio: Float): NormalizedRect {
        val current = rect.width / rect.height
        if (ratio.isNaN() || ratio <= 0f || !current.isFinite() || abs(current / ratio - 1f) < SAME_RATIO) return rect
        val width = if (current > ratio) rect.height * ratio else rect.width
        val height = if (current > ratio) rect.height else rect.width / ratio
        val centerX = (rect.left + rect.right) / 2f
        val centerY = (rect.top + rect.bottom) / 2f
        return NormalizedRect(centerX - width / 2f, centerY - height / 2f, centerX + width / 2f, centerY + height / 2f)
    }

    /** Ratios this close count as the same. */
    private const val SAME_RATIO = 1e-4f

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

    /** The width over the height of [project] turned, before it's cropped: what the crop tool shows. */
    fun orientedAspect(project: PhotoProject): Float {
        val oriented = orientedSize(project.sourceWidth, project.sourceHeight, project.rotationQuarterTurns)
        return if (oriented.width > 0 && oriented.height > 0) oriented.width.toFloat() / oriented.height else 1f
    }

    /**
     * The width over the height [project]'s crop keeps, in normalized units of the turned photo (so a square crop of
     * a 4:3 photo is 0.75), or null for a free crop.
     */
    fun normalizedCropRatio(project: PhotoProject): Float? {
        val oriented = orientedSize(project.sourceWidth, project.sourceHeight, project.rotationQuarterTurns)
        if (oriented.width <= 0 || oriented.height <= 0) return null
        val ratio = ratioOf(project.crop.aspect, oriented.width, oriented.height) ?: return null
        return ratio * oriented.height / oriented.width
    }

    /** The width over the height of [project] as shown: turned and cropped. */
    fun shownAspect(project: PhotoProject): Float {
        val oriented = orientedSize(project.sourceWidth, project.sourceHeight, project.rotationQuarterTurns)
        val width = oriented.width * project.crop.rect.width
        val height = oriented.height * project.crop.rect.height
        return if (width > 0f && height > 0f) width / height else 1f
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

    /** The largest exported photo's long edge, in pixels: sharp on any screen, and still quick to save and share. */
    const val MAX_EXPORT_LONG_EDGE: Int = 4096

    /**
     * Turns the photo as shown a quarter turn clockwise. A mirrored photo is turned before it's mirrored (see
     * [PhotoGeometry.toShown]), and mirroring reverses turns, so its stored turns go the other way.
     */
    fun rotateClockwise(project: PhotoProject): PhotoProject {
        val turn = if (project.flipHorizontal) -1 else 1
        val rotated = project.copy(
            rotationQuarterTurns = PhotoGeometry.normalizeTurns(project.rotationQuarterTurns + turn),
            crop = project.crop.copy(rect = PhotoGeometry.rotateClockwise(project.crop.rect)),
        )
        // A fixed-ratio crop keeps its ratio in the new orientation.
        return if (project.crop.aspect == CropAspect.FREE) rotated else setCropAspect(rotated, project.crop.aspect)
    }

    /** Mirrors the photo as shown, left to right. */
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

    /**
     * Points [project] at the photo at [uri], [width]×[height] upright, in place of its own photo, which can't be read
     * any more: the same photo moved or copied, perhaps smaller, or another photo when the first is gone. Every edit
     * stays. On a photo of the same shape the crop keeps its place; on another shape it starts again, as the largest
     * centered crop of its ratio or, for a free crop, the whole photo.
     */
    fun relink(project: PhotoProject, uri: String, width: Int, height: Int): PhotoProject {
        if (width <= 0 || height <= 0) return project
        val moved = project.copy(
            sourceUri = uri,
            sourceWidth = width,
            sourceHeight = height,
            activity = project.activity?.let { ActivitySync.relink(it, project.sourceUri, uri) },
        )
        if (moved == project) return project
        val sameShape = project.sourceWidth > 0 &&
            project.sourceHeight > 0 &&
            abs(width.toFloat() * project.sourceHeight / (height.toFloat() * project.sourceWidth) - 1f) < SAME_SHAPE
        if (!sameShape) {
            return if (project.crop.aspect == CropAspect.FREE) moved.copy(crop = CropSpec()) else setCropAspect(moved, project.crop.aspect)
        }
        // A pixel more or less can make a crop of a fixed ratio a little off; it's made exact again.
        val ratio = PhotoGeometry.normalizedCropRatio(moved) ?: return moved
        return moved.copy(crop = moved.crop.copy(rect = PhotoGeometry.fitRatio(moved.crop.rect, ratio)))
    }

    /** Photos whose shapes are this close, relatively, are the same photo at another size. */
    private const val SAME_SHAPE = 0.01f

    /** Undoes turning, mirroring and cropping: the photo as it was taken. */
    fun resetGeometry(project: PhotoProject): PhotoProject =
        project.copy(rotationQuarterTurns = 0, flipHorizontal = false, crop = CropSpec())

    /** Focuses on the athlete with [mode], or stops with [FocusMode.NONE]. The strength stays as it was. */
    fun setFocusMode(project: PhotoProject, mode: FocusMode): PhotoProject =
        project.copy(focus = project.focus.copy(mode = mode))

    /** How strongly the focus effect works, from 0 (not at all) to 1. */
    fun setFocusStrength(project: PhotoProject, strength: Float): PhotoProject {
        val clamped = if (strength.isNaN()) project.focus.strength else strength.coerceIn(0f, 1f)
        return project.copy(focus = project.focus.copy(strength = clamped))
    }

    /** Exports with [settings], made valid: a JPEG quality from 1 to 100 and a long edge up to the largest allowed. */
    fun setExportSettings(project: PhotoProject, settings: PhotoExportSettings): PhotoProject = project.copy(
        export = settings.copy(
            jpegQuality = settings.jpegQuality.coerceIn(1, 100),
            maxLongEdgePx = settings.maxLongEdgePx.coerceIn(1, MAX_EXPORT_LONG_EDGE),
        ),
    )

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
