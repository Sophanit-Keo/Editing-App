package io.github.sophanitkeo.editingapp.render

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextPaint
import androidx.core.graphics.withSave
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.BadgeOverlay
import io.github.sophanitkeo.editingapp.core.model.FontId
import io.github.sophanitkeo.editingapp.core.model.ImageOverlay
import io.github.sophanitkeo.editingapp.core.model.MediaOverlay
import io.github.sophanitkeo.editingapp.core.model.Motion
import io.github.sophanitkeo.editingapp.core.model.RaceClockOverlay
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.RouteOverlay
import io.github.sophanitkeo.editingapp.core.model.RouteStickerOverlay
import io.github.sophanitkeo.editingapp.core.model.ScoreboardOverlay
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.StatsOverlay
import io.github.sophanitkeo.editingapp.core.model.StickerOverlay
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.render.OverlayPlacement
import io.github.sophanitkeo.editingapp.core.render.OverlayPose
import io.github.sophanitkeo.editingapp.core.render.OverlayScene
import io.github.sophanitkeo.editingapp.core.render.SceneItem
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The canvas overlays are drawn on: [width]×[height] pixels. With [placeholders], overlays that have nothing to show
 * yet, such as a race clock that hasn't been set or stats without numbers, appear faded so they can be found and
 * edited; videos and saved photos leave them out. Without [shadows], graphics that can do without soft shadows leave
 * them out, for pictures whose see-through pixels can't be partly see-through, as in a GIF.
 */
data class OverlayTarget(val width: Int, val height: Int, val placeholders: Boolean = false, val shadows: Boolean = true) {
    /** 1% of the short edge: graphics are measured in it, so they look the same at every size and shape. */
    val unit: Float get() = min(width, height) / 100f
}

/** An overlay laid out for one canvas, ready to draw centered on (0, 0). Sizes are in pixels. */
internal interface ItemLayout {
    val boxWidth: Float
    val boxHeight: Float

    fun draw(canvas: Canvas)

    /** Draws it as [pose] has it: text can type itself in, or move its letters; the rest shows whole. */
    fun draw(canvas: Canvas, pose: OverlayPose) = draw(canvas)

    /** How far past its box it draws as [pose] has it, if that's further than the usual soft shadows. */
    fun reach(pose: OverlayPose): Float = 0f
}

/** [layout] at half strength: an overlay with nothing to show yet, drawn only where it can be found and edited. */
internal class FadedLayout(private val layout: ItemLayout, private val unit: Float) : ItemLayout by layout {
    override fun draw(canvas: Canvas) = draw(canvas, STILL)

    override fun draw(canvas: Canvas, pose: OverlayPose) {
        // A little room around the box, for shadows.
        val right = layout.boxWidth / 2f + 2 * unit
        val bottom = layout.boxHeight / 2f + 2 * unit
        val save = canvas.saveLayerAlpha(-right, -bottom, right, bottom, ALPHA)
        layout.draw(canvas, pose)
        canvas.restoreToCount(save)
    }

    private companion object {
        const val ALPHA = 128
        val STILL = OverlayPose(Transform())
    }
}

/**
 * Draws overlays with Android's canvas. The editor's preview and video export both use it, so what's on screen is
 * what's in the video. Layouts are kept for the moments drawn last, so drawing the same scene again is quick.
 *
 * Not thread-safe: give each thread its own renderer. They can share [OverlayFonts].
 */
class OverlayRenderer(
    private val fonts: OverlayFonts,
    private val strings: OverlayStrings,
    private val locale: Locale = Locale.getDefault(),
    /** The pictures of photo layers; without them, photo layers are only shown where they go, in the editor. */
    private val images: LayerImages? = null,
) {
    private val layouts = object : LinkedHashMap<LayoutKey, ItemLayout?>(MAX_LAYOUTS, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<LayoutKey, ItemLayout?>?): Boolean =
            size > MAX_LAYOUTS
    }

    private data class LayoutKey(val item: Any, val sport: Sport, val target: OverlayTarget)

    /** Draws [scene] onto [canvas], which must be [target]'s size. */
    fun draw(canvas: Canvas, scene: OverlayScene, target: OverlayTarget) {
        scene.clipBadge?.let { badge ->
            val layout = clipBadgeLayout(badge, target)
            drawAt(canvas, layout, clipBadgeTransform(layout, target), target)
        }
        scene.items.forEach { item ->
            val pose = item.pose
            // Animations can take an overlay down to nothing: there's nothing to draw then.
            if (pose.opacity <= 0f || pose.transform.scale <= 0f) return@forEach
            // Video and photo layers are drawn under the overlays, by the player or the export's compositor.
            layout(item, scene.sport, target)?.takeUnless { it is MediaLayout }?.let {
                drawAt(canvas, it, pose, target, gliding = item.overlay is TextOverlay && isOnItsWay(item))
            }
        }
    }

    /** Whether [item] is on its way somewhere, rather than where it was put or where one of its keyframes has it. */
    private fun isOnItsWay(item: SceneItem): Boolean {
        val at = item.pose.transform
        return at != item.overlay.transform && item.overlay.motion.keyframes.none { it.transform == at }
    }

    /** [item]'s size before its transform is applied, in pixels, or null when it draws nothing. */
    fun measure(item: SceneItem, sport: Sport, target: OverlayTarget): ItemSize? =
        layout(item, sport, target)?.let { ItemSize(it.boxWidth, it.boxHeight) }

    /**
     * The four corners of [item] on the canvas, where it's drawn after scaling and turning, as x, y pairs in pixels:
     * top-left, top-right, bottom-right, bottom-left. Null when it draws nothing.
     */
    fun corners(item: SceneItem, sport: Sport, target: OverlayTarget): FloatArray? {
        val size = measure(item, sport, target) ?: return null
        val t = item.pose.transform
        val cx = t.centerX * target.width
        val cy = t.centerY * target.height
        val radians = Math.toRadians(t.rotationDegrees.toDouble())
        val c = cos(radians).toFloat()
        val s = sin(radians).toFloat()
        val hw = size.width * t.scale / 2f
        val hh = size.height * t.scale / 2f
        val local = floatArrayOf(-hw, -hh, hw, -hh, hw, hh, -hw, hh)
        return FloatArray(8) { i ->
            val x = local[i - i % 2]
            val y = local[i - i % 2 + 1]
            if (i % 2 == 0) cx + x * c - y * s else cy + x * s + y * c
        }
    }

    /** Whether the canvas point ([x], [y]) is on [item], where it's drawn, or within [slop] pixels of it. */
    fun hitTest(item: SceneItem, sport: Sport, target: OverlayTarget, x: Float, y: Float, slop: Float): Boolean {
        val size = measure(item, sport, target) ?: return false
        val t = item.pose.transform
        if (t.scale <= 0f) return false
        val dx = x - t.centerX * target.width
        val dy = y - t.centerY * target.height
        val radians = Math.toRadians(-t.rotationDegrees.toDouble())
        val c = cos(radians).toFloat()
        val s = sin(radians).toFloat()
        val localX = (dx * c - dy * s) / t.scale
        val localY = (dx * s + dy * c) / t.scale
        val reach = slop / t.scale
        return abs(localX) <= size.width / 2f + reach && abs(localY) <= size.height / 2f + reach
    }

    private fun drawAt(canvas: Canvas, layout: ItemLayout, transform: Transform, target: OverlayTarget) =
        drawAt(canvas, layout, OverlayPose(transform), target)

    /** With [gliding], letters move smoothly however slowly they go: see [GLIDING_DEGREES]. */
    private fun drawAt(
        canvas: Canvas,
        layout: ItemLayout,
        pose: OverlayPose,
        target: OverlayTarget,
        gliding: Boolean = false,
    ) {
        val transform = pose.transform
        canvas.withSave {
            translate(transform.centerX * target.width, transform.centerY * target.height)
            rotate(transform.rotationDegrees + if (gliding) GLIDING_DEGREES else 0f)
            scale(transform.scale, transform.scale)
            if (pose.opacity >= 1f) {
                layout.draw(this, pose)
            } else {
                // Some room around the box, for shadows and for letters on their way.
                val margin = max(LAYER_MARGIN * target.unit, layout.reach(pose))
                val right = layout.boxWidth / 2f + margin
                val bottom = layout.boxHeight / 2f + margin
                val save = saveLayerAlpha(-right, -bottom, right, bottom, (pose.opacity * 255).roundToInt())
                layout.draw(this, pose)
                restoreToCount(save)
            }
        }
    }

    private fun layout(item: SceneItem, sport: Sport, target: OverlayTarget): ItemLayout? {
        // Where an overlay is drawn, and how it moves, don't change its layout: one serves every frame of a move.
        val unplaced = item.overlay.withTransform(UNPLACED).withMotion(Motion.NONE)
        val key = LayoutKey(item.copy(overlay = unplaced, pose = UNPLACED_POSE), sport, target)
        // One look-up for the usual case; overlays that draw nothing are kept as null, and need a second.
        val kept = layouts[key]
        if (kept != null || layouts.containsKey(key)) return kept
        val overlay = item.overlay
        val kit = LayoutKit(target, fonts, locale)
        val layout = when (overlay) {
            is TextOverlay -> TextLayout.of(overlay, kit)
            is BadgeOverlay -> BadgeLayout(overlay.badge, overlay.color, strings, kit)
            is StickerOverlay -> StickerLayout(overlay, kit)
            is ScoreboardOverlay -> ScoreboardLayout.of(overlay, item.score, strings, kit)
            is StatsOverlay -> StatsLayout.of(overlay, item.stats ?: overlay.fields, sport, strings, kit)
            is RaceClockOverlay -> ClockLayout.of(overlay, item.clockText, kit)
            is RouteOverlay -> RouteLayout.of(overlay, item.route, kit)
            is RouteStickerOverlay -> RouteStickerLayout.of(overlay, item.route, item.stats, sport, strings, kit)
            is ImageOverlay -> ImageLayout(overlay, images, kit)
            is MediaOverlay -> MediaLayout(overlay, kit)
        }
        layouts[key] = layout
        return layout
    }

    private fun clipBadgeLayout(badge: Badge, target: OverlayTarget): ItemLayout {
        val key = LayoutKey(badge, Sport.OTHER, target)
        layouts[key]?.let { return it }
        return BadgeLayout(badge, CLIP_BADGE_COLOR, strings, LayoutKit(target, fonts, locale)).also { layouts[key] = it }
    }

    /** Clip badges sit in the top-right corner, under where a race clock goes. */
    private fun clipBadgeTransform(layout: ItemLayout, target: OverlayTarget): Transform = OverlayPlacement.keepInside(
        Transform(centerX = 1f, centerY = CLIP_BADGE_CENTER_Y),
        width = layout.boxWidth / target.width,
        height = layout.boxHeight / target.height,
        aspect = target.width.toFloat() / target.height,
    )

    private companion object {
        const val MAX_LAYOUTS = 48

        /** Room around an overlay faded by its motion, in units, for its shadows. */
        const val LAYER_MARGIN = 4
        val UNPLACED = Transform()
        val UNPLACED_POSE = OverlayPose(UNPLACED)
        const val CLIP_BADGE_CENTER_Y = 0.17f
        val CLIP_BADGE_COLOR = Rgba.VOLT
    }
}

/** A size in pixels. */
data class ItemSize(val width: Float, val height: Float)

/** What every layout needs: the canvas, its unit, fonts and paints. */
internal class LayoutKit(val target: OverlayTarget, private val fonts: OverlayFonts, val locale: Locale) {
    val unit: Float = target.unit

    fun typeface(font: FontId): Typeface = fonts.typeface(font)

    fun textPaint(
        font: FontId,
        size: Float,
        color: Rgba,
        letterSpacing: Float = 0f,
        tabular: Boolean = false,
    ): TextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = fonts.typeface(font)
        textSize = size
        this.color = color.argb
        this.letterSpacing = letterSpacing
        if (tabular) fontFeatureSettings = "'tnum'"
    }

    fun fillPaint(color: Rgba): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color.argb }
}

/** Ink that reads on this color: near-black on light colors, white on dark ones. */
internal val Rgba.ink: Rgba get() = if (isLight) Rgba.NIGHT else Rgba.WHITE

/** How far below a line's middle its baseline goes, so capitals and digits look centered on that line. */
internal fun TextPaint.capCenterOffset(): Float {
    val bounds = android.graphics.Rect()
    getTextBounds("H0", 0, 2, bounds)
    return -bounds.exactCenterY()
}
