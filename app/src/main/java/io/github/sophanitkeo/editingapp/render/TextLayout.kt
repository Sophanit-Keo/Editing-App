package io.github.sophanitkeo.editingapp.render

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.graphics.withSave
import androidx.core.graphics.withTranslation
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.TextAlign
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.TextStyle
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.render.Glitch
import io.github.sophanitkeo.editingapp.core.render.OverlayPose
import io.github.sophanitkeo.editingapp.core.render.TextMotion
import io.github.sophanitkeo.editingapp.core.render.TextPose
import java.text.BreakIterator
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Free text: one line per line typed, wrapped only when wider than most of the canvas. Its size is a fraction of the
 * canvas height, or smaller if a word wouldn't fit on a line. A glow, a soft shadow, an outline and a box behind it are
 * optional, and it can fade from one color to another. Its letters and words can move on their own, as [TextMotion]
 * says.
 *
 * It's drawn in passes, one on top of the other: each goes over the whole text, letter by letter while they move.
 */
internal class TextLayout private constructor(
    /** What's soft around the letters: glows and the shadow. */
    private val soft: List<SoftPass>,
    private val outline: StaticLayout?,
    private val fill: StaticLayout,
    private val style: TextStyle,
    private val size: Float,
    private val boxPaint: Paint?,
    private val corner: Float,
    private val outlineWidth: Float,
    override val boxWidth: Float,
    override val boxHeight: Float,
) : ItemLayout {

    /** The text drawn as nothing but [shade] around it. */
    private class SoftPass(val layout: StaticLayout, val shade: Shade)

    private val loose by lazy(LazyThreadSafetyMode.NONE) { LooseText(fill, size) }

    /** The text without any effects, for light passing over it. */
    private val light by lazy(LazyThreadSafetyMode.NONE) { copyOf(TextPaint(fill.paint).apply { shader = null }) }

    /** The text and its outline in one plain color, for the colors a glitch splits it into. */
    private val flat by lazy(LazyThreadSafetyMode.NONE) { copyOf(silhouette(fill.paint, outlineWidth)) }

    private val rainbow by lazy(LazyThreadSafetyMode.NONE) {
        LinearGradient(0f, 0f, RAINBOW_LENGTH * size, 0f, RAINBOW, null, Shader.TileMode.REPEAT)
    }
    private val lightColor = lightOn(style).argb
    private val litColor = highlightOn(style.color).argb
    private val shaderMatrix = Matrix()

    /** How far shadows, glows and the outline reach past the letters. */
    private val softReach: Float =
        (soft.maxOfOrNull { it.shade.radius * BLUR_REACH + abs(it.shade.drop) } ?: 0f) + outlineWidth / 2

    private fun copyOf(paint: TextPaint): StaticLayout = build(fill.text, paint, fill.width, fill.alignment)

    override fun draw(canvas: Canvas) = draw(canvas, STILL)

    override fun draw(canvas: Canvas, pose: OverlayPose) {
        val shown = pose.text?.let(TextMotion::wiped)
        if (shown == null) {
            drawAll(canvas, pose)
        } else if (shown.start < shown.endInclusive) {
            canvas.withSave {
                clipTo(this, shown, boxHeight / 2 + reach(pose))
                drawAll(this, pose)
            }
        }
    }

    /** Leaves only the part of the text and its box that's [shown], going the way the text reads. */
    private fun clipTo(canvas: Canvas, shown: ClosedFloatingPointRange<Float>, halfHeight: Float) {
        val halfWidth = boxWidth / 2 + softReach
        val from = -halfWidth + 2 * halfWidth * shown.start
        val to = -halfWidth + 2 * halfWidth * shown.endInclusive
        if (readsRightToLeft) {
            canvas.clipRect(-to, -halfHeight, -from, halfHeight)
        } else {
            canvas.clipRect(from, -halfHeight, to, halfHeight)
        }
    }

    private val readsRightToLeft: Boolean get() = fill.getParagraphDirection(0) == Layout.DIR_RIGHT_TO_LEFT

    /** Typing in, the box shows from the start and the letters one by one, in reading order. */
    private fun drawAll(canvas: Canvas, pose: OverlayPose) {
        drawBox(canvas, pose.text?.let(TextMotion::boxAlpha) ?: 1f)
        val typed = typedAt(pose)
        if (typed <= 0) return
        val letters = lettersAt(pose)
        canvas.withTranslation(-fill.width / 2f, -fill.height / 2f) {
            if (letters == null && typed < fill.text.length) clipPath(typedPart(typed))
            val glitch = pose.text?.let(TextMotion::glitch)
            if (glitch == null) drawText(this, pose.text, letters) else drawBroken(this, pose.text, letters, glitch)
        }
    }

    /** How many characters have been typed in at [pose]. */
    private fun typedAt(pose: OverlayPose): Int {
        val length = fill.text.length
        return if (pose.reveal >= 1f) length else (length * pose.reveal).toInt()
    }

    /** The letters where [pose] has them, or null while the text moves as a whole. */
    private fun lettersAt(pose: OverlayPose): LooseText? {
        val text = pose.text ?: return null
        if (!TextMotion.movesLetters(text) && !TextMotion.movesWords(text)) return null
        return loose.apply { moveTo(text, typedAt(pose)) }
    }

    private fun drawBox(canvas: Canvas, alpha: Float) {
        if (boxPaint == null || alpha <= 0f) return
        val solid = boxPaint.alpha
        boxPaint.alpha = (solid * alpha).roundToInt()
        canvas.drawRoundRect(-boxWidth / 2f, -boxHeight / 2f, boxWidth / 2f, boxHeight / 2f, corner, corner, boxPaint)
        boxPaint.alpha = solid
    }

    private fun drawText(canvas: Canvas, pose: TextPose?, letters: LooseText?) {
        val paint = fill.paint
        val colors = paint.shader
        pose?.let(TextMotion::rainbow)?.let { paint.shader = rainbowAt(it) }
        val shining = pose?.let(TextMotion::shimmer)?.let { progress -> light.apply { this.paint.shader = lightAt(progress) } }
        if (letters == null) {
            soft.forEach { it.layout.draw(canvas) }
            outline?.draw(canvas)
            fill.draw(canvas)
            shining?.draw(canvas)
        } else {
            soft.forEach { letters.drawShade(canvas, it.layout.paint, it.shade) }
            letters.draw(canvas, listOfNotNull(outline?.let { Ink(it.paint) }, Ink(paint, litColor), shining?.let { Ink(it.paint) }))
        }
        paint.shader = colors
    }

    /** Strips of the text out of line, and a red and a cyan copy peeping out from behind it. */
    private fun drawBroken(canvas: Canvas, pose: TextPose?, letters: LooseText?, glitch: Glitch) {
        if (glitch.alpha <= 0f) return
        val width = fill.width.toFloat()
        val height = fill.height.toFloat()
        val reach = glitchReach(glitch)
        val save = if (glitch.alpha < 1f) {
            canvas.saveLayerAlpha(-reach, -reach, width + reach, height + reach, (glitch.alpha * 255).roundToInt())
        } else {
            canvas.save()
        }
        canvas.withSave {
            glitch.strips.forEach { clipOutRect(-reach, it.top * height, width + reach, it.bottom * height) }
            drawSplit(this, pose, letters, glitch)
        }
        glitch.strips.forEach { strip ->
            canvas.withSave {
                clipRect(-reach, strip.top * height, width + reach, strip.bottom * height)
                translate(strip.dx * size, 0f)
                drawSplit(this, pose, letters, glitch)
            }
        }
        canvas.restoreToCount(save)
    }

    private fun drawSplit(canvas: Canvas, pose: TextPose?, letters: LooseText?, glitch: Glitch) {
        for ((color, dx) in listOf(GLITCH_CYAN to -glitch.split, GLITCH_RED to glitch.split)) {
            flat.paint.color = color
            canvas.withTranslation(dx * size, 0f) {
                if (letters == null) flat.draw(this) else letters.draw(this, listOf(Ink(flat.paint)))
            }
        }
        drawText(canvas, pose, letters)
    }

    private fun glitchReach(glitch: Glitch): Float =
        softReach + size * (glitch.split + (glitch.strips.maxOfOrNull { abs(it.dx) } ?: 0f))

    override fun reach(pose: OverlayPose): Float {
        val text = pose.text ?: return softReach
        val letters = lettersAt(pose)?.bounds?.takeUnless { it.isEmpty }?.let {
            val left = -fill.width / 2f + boxWidth / 2f
            val top = -fill.height / 2f + boxHeight / 2f
            maxOf(-(it.left + left), it.right - fill.width - left, -(it.top + top), it.bottom - fill.height - top)
        } ?: 0f
        return max(0f, letters) + (TextMotion.glitch(text)?.let(::glitchReach) ?: softReach)
    }

    /** The rainbow once it has run on by [rounds]. */
    private fun rainbowAt(rounds: Float): Shader {
        shaderMatrix.setTranslate(rounds * RAINBOW_LENGTH * size, 0f)
        return rainbow.apply { setLocalMatrix(shaderMatrix) }
    }

    /** A slanted band of light, [progress] of the way across the text. */
    private fun lightAt(progress: Float): Shader {
        val band = LIGHT_WIDTH * size
        val along = if (readsRightToLeft) 1 - progress else progress
        // From just before the text's top left corner to just past its bottom right one.
        val first = -band * (1 + LIGHT_SLANT * LIGHT_SLANT)
        val last = fill.width + LIGHT_SLANT * fill.height
        val x = first + along * (last - first)
        val clear = lightColor and 0xFFFFFF
        // The colors change along this slanted line, which the band crosses at a right angle.
        return LinearGradient(
            x, 0f, x + band, band * LIGHT_SLANT,
            intArrayOf(clear, lightColor, clear), null, Shader.TileMode.CLAMP,
        )
    }

    /**
     * Where the first [count] letters are: whole lines, then the start of the line being typed. Shadows and outlines
     * reach past the text, so the area reaches well past it too, except toward letters still to come.
     */
    private fun typedPart(count: Int): Path {
        val path = Path()
        val reach = fill.width + boxWidth + boxHeight
        val lastLine = fill.lineCount - 1
        for (line in 0..lastLine) {
            val start = fill.getLineStart(line)
            if (count <= start) break
            val top = if (line == 0) -reach else fill.getLineTop(line).toFloat()
            val bottom = if (line == lastLine) fill.height + reach else fill.getLineBottom(line).toFloat()
            if (count >= fill.getLineEnd(line)) {
                path.addRect(-reach, top, fill.width + reach, bottom, Path.Direction.CW)
            } else {
                val x = fill.getPrimaryHorizontal(count)
                if (fill.getParagraphDirection(line) == Layout.DIR_RIGHT_TO_LEFT) {
                    path.addRect(x, top, fill.width + reach, bottom, Path.Direction.CW)
                } else {
                    path.addRect(-reach, top, x, bottom, Path.Direction.CW)
                }
            }
        }
        return path
    }

    companion object {
        /** Lines wrap when wider than this part of the canvas width. */
        private const val MAX_WIDTH_FRACTION = 0.9f

        /** A little less than just fitting: letters aren't exactly as wide at every size. */
        private const val FIT = 0.98f
        private const val SHADOW_RADIUS = 0.08f
        private const val SHADOW_DROP = 0.04f
        private const val SHADOW_COLOR = 0x99000000.toInt()

        /** A glow is a wide, faint light and a narrow, bright one, as around a neon tube. */
        private const val WIDE_GLOW_RADIUS = 0.4f
        private const val WIDE_GLOW_ALPHA = 0x99
        private const val NARROW_GLOW_RADIUS = 0.12f
        private const val NARROW_GLOW_ALPHA = 0xE6

        /** How far a blur of radius 1 can be seen. */
        private const val BLUR_REACH = 1.8f

        /** How long the band of light and the rainbow are, in text sizes, and how far the band leans. */
        private const val LIGHT_WIDTH = 1.4f
        private const val LIGHT_SLANT = 0.35f
        private const val RAINBOW_LENGTH = 6f

        private val RAINBOW = intArrayOf(
            0xFFFF4D6D.toInt(), 0xFFFFA62B.toInt(), 0xFFFFE94D.toInt(), 0xFF4DE38A.toInt(), 0xFF35C8FF.toInt(),
            0xFFA66BFF.toInt(), 0xFFFF4D6D.toInt(),
        )
        private const val GLITCH_RED = 0xFFFF2247.toInt()
        private const val GLITCH_CYAN = 0xFF14E3FF.toInt()

        private val STILL = OverlayPose(Transform())

        fun of(overlay: TextOverlay, kit: LayoutKit): ItemLayout? {
            val style = overlay.style
            val text = if (style.allCaps) overlay.text.uppercase(kit.locale) else overlay.text
            if (text.isBlank()) return null
            val maxWidth = MAX_WIDTH_FRACTION * kit.target.width
            val fillPaint = kit.textPaint(style.font, (style.sizeFraction * kit.target.height).coerceAtLeast(1f), style.color, style.letterSpacing)
            val size = sizeThatFits(text, fillPaint, maxWidth, kit.locale)
            fillPaint.textSize = size
            val outline = style.outline
            val strokeWidth = outline?.let { it.widthFraction * size } ?: 0f
            val strokePaint = outline?.let {
                TextPaint(fillPaint).apply {
                    this.style = Paint.Style.STROKE
                    this.strokeWidth = strokeWidth
                    strokeJoin = Paint.Join.ROUND
                    color = it.color.argb
                }
            }
            val layoutWidth = ceil(min(Layout.getDesiredWidth(text, fillPaint), maxWidth)).toInt().coerceAtLeast(1)
            val alignment = when (style.align) {
                TextAlign.START -> Layout.Alignment.ALIGN_NORMAL
                TextAlign.CENTER -> Layout.Alignment.ALIGN_CENTER
                TextAlign.END -> Layout.Alignment.ALIGN_OPPOSITE
            }
            fun shaded(paint: TextPaint, shade: Shade) =
                SoftPass(build(text, onlyShade(paint, shade), layoutWidth, alignment), shade)

            val soft = buildList {
                style.glow?.let { glow ->
                    val lit = silhouette(fillPaint, strokeWidth)
                    add(shaded(lit, Shade(WIDE_GLOW_RADIUS * size, 0f, glow.withAlpha(WIDE_GLOW_ALPHA).argb)))
                    add(shaded(lit, Shade(NARROW_GLOW_RADIUS * size, 0f, glow.withAlpha(NARROW_GLOW_ALPHA).argb)))
                }
                // A box needs no shadow on the text.
                if (style.shadow && style.box == null) {
                    add(shaded(strokePaint ?: fillPaint, Shade(SHADOW_RADIUS * size, SHADOW_DROP * size, SHADOW_COLOR)))
                }
            }
            val fill = build(text, fillPaint, layoutWidth, alignment)
            style.gradient?.let { fillPaint.shader = fadeOver(fill, style.color, it) }
            val box = style.box
            val padding = (box?.paddingFraction ?: 0f) * size
            return TextLayout(
                soft = soft,
                outline = strokePaint?.let { build(text, it, layoutWidth, alignment) },
                fill = fill,
                style = style,
                size = size,
                boxPaint = box?.let { kit.fillPaint(it.color) },
                corner = (box?.cornerFraction ?: 0f) * size,
                outlineWidth = strokeWidth,
                boxWidth = layoutWidth + strokeWidth + 2 * padding,
                boxHeight = fill.height + strokeWidth + 2 * padding,
            )
        }

        /**
         * [paint]'s text size, or a smaller one at which the longest stretch of [text] that can't be wrapped, usually
         * its longest word, is no wider than [maxWidth]: otherwise it would be cut in two.
         */
        private fun sizeThatFits(text: String, paint: TextPaint, maxWidth: Float, locale: Locale): Float {
            if (Layout.getDesiredWidth(text, paint) <= maxWidth) return paint.textSize
            val breaks = BreakIterator.getLineInstance(locale).apply { setText(text) }
            var widest = 0f
            var from = breaks.first()
            var to = breaks.next()
            while (to != BreakIterator.DONE) {
                widest = max(widest, paint.measureText(text.substring(from, to).trimEnd()))
                from = to
                to = breaks.next()
            }
            return if (widest <= maxWidth) paint.textSize else paint.textSize * FIT * maxWidth / widest
        }

        private fun build(text: CharSequence, paint: TextPaint, width: Int, alignment: Layout.Alignment): StaticLayout =
            StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
                .setAlignment(alignment)
                .setIncludePad(false)
                .build()

        /** [paint] drawing nothing but [shade] around the text: clear itself, it leaves the shadow it casts. */
        private fun onlyShade(paint: TextPaint, shade: Shade) = TextPaint(paint).apply {
            color = 0
            setShadowLayer(shade.radius, 0f, shade.drop, shade.color)
        }

        /** [paint] filling the letters and an outline [outlineWidth] wide in one plain color. */
        private fun silhouette(paint: TextPaint, outlineWidth: Float) = TextPaint(paint).apply {
            shader = null
            if (outlineWidth > 0f) {
                style = Paint.Style.FILL_AND_STROKE
                strokeWidth = outlineWidth
                strokeJoin = Paint.Join.ROUND
            }
        }

        /** From [top] at the top of the first line's capitals to [bottom] on the last line's baseline. */
        private fun fadeOver(layout: StaticLayout, top: Rgba, bottom: Rgba): Shader {
            val capitals = 2 * layout.paint.capCenterOffset()
            val end = layout.getLineBaseline(layout.lineCount - 1).toFloat()
            val start = min(layout.getLineBaseline(0) - capitals, end - 1f)
            return LinearGradient(0f, start, 0f, end, top.argb, bottom.argb, Shader.TileMode.CLAMP)
        }

        /** Light that shows on the text: white, or on white text, the app's green. */
        private fun lightOn(style: TextStyle): Rgba {
            val other = style.gradient ?: style.color
            val palest = minOf(style.color.red + other.red, style.color.green + other.green, style.color.blue + other.blue) / 2
            return (if (palest > 190) Rgba.VOLT else Rgba.WHITE).withAlpha(0xE6)
        }

        /** The color of the word that's lit up: the app's green, or white in a text that's green or yellow itself. */
        private fun highlightOn(color: Rgba): Rgba {
            val volt = Rgba.VOLT
            val apart = abs(color.red - volt.red) + abs(color.green - volt.green) + abs(color.blue - volt.blue)
            return if (apart < 160) Rgba.WHITE else volt
        }
    }
}
