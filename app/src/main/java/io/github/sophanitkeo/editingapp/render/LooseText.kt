package io.github.sophanitkeo.editingapp.render

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.core.graphics.withSave
import io.github.sophanitkeo.editingapp.core.render.PieceChange
import io.github.sophanitkeo.editingapp.core.render.TextMotion
import io.github.sophanitkeo.editingapp.core.render.TextPieces
import io.github.sophanitkeo.editingapp.core.render.TextPose
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Letters that stand upright are drawn on whole pixels up and down, so slow ones would move in steps. Turned by this
 * much, which is too little to see, they glide.
 */
internal const val GLIDING_DEGREES = 0.08f

/** Something soft around a text, drawn on its own: a shadow or a glow of [color], blurred by [radius] pixels, [drop] below it. */
internal class Shade(val radius: Float, val drop: Float, val color: Int)

/** A [paint] for a text's letters. Words that are lit up are drawn in the color [lit] instead, if there's one. */
internal class Ink(val paint: TextPaint, val lit: Int? = null)

/**
 * A laid-out text taken apart into its letters and words, so an animation can move each on its own. In place, they
 * look exactly as the layout draws them, kerning and all, in any script and in both reading directions.
 */
internal class LooseText(layout: StaticLayout, private val size: Float) {

    /** A letter, or letters that can't come apart, at its place in the layout: part of [line], a line of the text. */
    private class Letter(
        val line: String,
        val start: Int,
        val end: Int,
        val left: Float,
        val right: Float,
        val baseline: Float,
        val rightToLeft: Boolean,
        /** Whether nothing is to its left on its line. */
        val leadsLine: Boolean,
        /** How much of the whole text there is up to its end. */
        val upTo: Int,
    ) {
        val middle: Float get() = (left + right) / 2
        val change = PieceChange()
    }

    /** The [letters] of a word, which turn and grow around [height], the middle of a capital, as the word does. */
    private class Word(val letters: List<Letter>, val height: Float) {
        val left = letters.minOf { it.left }
        val right = letters.maxOf { it.right }
        val middle = (left + right) / 2
        val change = PieceChange()
    }

    private val words: List<Word>
    private val letterCount: Int
    private val halfWidth = layout.width / 2f

    /** Trimmed at the ends of a line since Android 15, so the letter there needs to know it is one. */
    private val trimsSpacing = Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM && layout.paint.letterSpacing != 0f

    private var movedTo: TextPose? = null
    private var typedTo = 0

    /** What the letters cover where they are now, in the layout's coordinates, without shadows and outlines. */
    val bounds = RectF()

    init {
        words = (0 until layout.lineCount).flatMap { wordsOn(layout, it) }
        letterCount = words.sumOf { it.letters.size }
    }

    private fun wordsOn(layout: StaticLayout, line: Int): List<Word> {
        val from = layout.getLineStart(line)
        val text = layout.text.substring(from, layout.getLineVisibleEnd(line).coerceAtLeast(from))
        if (text.isBlank()) return emptyList()
        // The line on its own tells where each letter is, also the last one of a line that's wrapped.
        val direction = if (layout.getParagraphDirection(line) == Layout.DIR_RIGHT_TO_LEFT) {
            TextDirectionHeuristics.RTL
        } else {
            TextDirectionHeuristics.LTR
        }
        val alone = StaticLayout.Builder.obtain(text, 0, text.length, layout.paint, layout.width * 2)
            .setTextDirection(direction)
            .setIncludePad(false)
            .build()
        val shift = layout.getPrimaryHorizontal(from) - alone.getPrimaryHorizontal(0)
        val baseline = layout.getLineBaseline(line).toFloat()
        val area = Path()
        val box = RectF()
        fun boxOf(start: Int, end: Int): RectF {
            alone.getSelectionPath(start, end, area)
            area.computeBounds(box, true)
            box.offset(shift, 0f)
            return box
        }
        val lineLeft = boxOf(0, text.length).left

        val letters = apart(text, alone).map { (start, end) ->
            val at = boxOf(start, end)
            Letter(
                line = text,
                start = start,
                end = end,
                left = at.left,
                right = at.right,
                baseline = baseline,
                rightToLeft = alone.isRtlCharAt(start),
                leadsLine = abs(at.left - lineLeft) < 0.01f,
                upTo = from + end,
            )
        }
        val height = baseline - layout.paint.capCenterOffset()
        return TextPieces.words(text).mapNotNull { word ->
            letters.filter { it.start >= word.start && it.end <= word.end }.takeIf { it.isNotEmpty() }?.let { Word(it, height) }
        }
    }

    /** The parts of [text] that are drawn one by one. A font can draw letters as one, such as fi: those stay together. */
    private fun apart(text: String, layout: StaticLayout): List<Pair<Int, Int>> {
        val widths = FloatArray(text.length)
        layout.paint.getTextWidths(text, widths)
        val parts = ArrayList<Pair<Int, Int>>()
        for (letter in TextPieces.letters(text)) {
            val last = parts.lastOrNull()
            val drawnWithLast = last != null && last.second == letter.start && (letter.start until letter.end).all { widths[it] == 0f }
            if (drawnWithLast) {
                parts[parts.lastIndex] = last.first to letter.end
                continue
            }
            // Each part is drawn in one direction.
            var from = letter.start
            for (at in letter.start + 1 until letter.end) {
                if (layout.isRtlCharAt(at) != layout.isRtlCharAt(from)) {
                    parts += from to at
                    from = at
                }
            }
            parts += from to letter.end
        }
        return parts
    }

    /** Puts the letters and words where [pose] has them, and hides those that aren't in the first [typed] characters. */
    fun moveTo(pose: TextPose, typed: Int) {
        if (pose == movedTo && typed == typedTo) return
        movedTo = pose
        typedTo = typed
        val lettersMove = TextMotion.movesLetters(pose)
        val wordsMove = TextMotion.movesWords(pose)
        bounds.setEmpty()
        var index = 0
        words.forEachIndexed { wordIndex, word ->
            if (wordsMove) TextMotion.word(pose, wordIndex, words.size, word.change) else word.change.reset()
            word.letters.forEach { letter ->
                if (lettersMove) {
                    TextMotion.letter(pose, index, letterCount, (letter.middle - halfWidth) / size, letter.change)
                } else {
                    letter.change.reset()
                }
                if (letter.upTo > typed) letter.change.alpha = 0f
                index++
                cover(word, letter)
            }
        }
    }

    /** Adds what [letter] covers, turned any way, to [bounds]. */
    private fun cover(word: Word, letter: Letter) {
        val w = word.change
        val l = letter.change
        if (!w.isVisible || !l.isVisible) return
        val x = word.middle + (letter.middle + l.dx * size - word.middle) * w.scaleX + w.dx * size
        val y = word.height + l.dy * size * w.scaleY + w.dy * size
        val scale = max(w.scaleX * l.scaleX, w.scaleY * l.scaleY)
        val reachX = (letter.right - letter.left) / 2 * scale + if (l.degrees != 0f) size * scale else 0f
        val reachY = size * scale + if (l.degrees != 0f) (letter.right - letter.left) / 2 * scale else 0f
        if (bounds.isEmpty) {
            bounds.set(x - reachX, y - reachY, x + reachX, y + reachY)
        } else {
            bounds.union(x - reachX, y - reachY, x + reachX, y + reachY)
        }
    }

    /** Draws the letters where they are now in [inks], one over the other. */
    fun draw(canvas: Canvas, inks: List<Ink>) {
        // Letters that are see-through get a layer each, or an outline would show through what's drawn over it.
        val layered = inks.size > 1
        inks.forEach { ink ->
            drawEach(ink) { word, letter ->
                val alpha = word.change.alpha * letter.change.alpha
                if (!layered || alpha == 1f) drawLetter(canvas, word, letter, ink, alpha)
            }
        }
        if (!layered) return
        for (word in words) {
            if (!word.change.isVisible) continue
            if (word.change.alpha < 1f) {
                canvas.withSave {
                    place(this, word.change, word.middle, word.height)
                    drawLayer(this, word.left, word.right, word, word.change.alpha, word.letters, inks)
                }
                continue
            }
            for (letter in word.letters) {
                if (!letter.change.isVisible || letter.change.alpha == 1f) continue
                canvas.withSave {
                    place(this, word.change, word.middle, word.height)
                    drawLayer(this, letter.left, letter.right, word, letter.change.alpha, listOf(letter), inks)
                }
            }
        }
    }

    /** Draws [letters] of [word] in all [inks], then lets them show as solid as [alpha] together. */
    private fun drawLayer(
        canvas: Canvas,
        left: Float,
        right: Float,
        word: Word,
        alpha: Float,
        letters: List<Letter>,
        inks: List<Ink>,
    ) {
        // On its own, a letter takes its layer along, however far it has moved.
        val single = letters.singleOrNull()?.takeIf { word.change.alpha == 1f }
        single?.let { place(canvas, it.change, it.middle, word.height) }
        val save = canvas.saveLayerAlpha(
            left - size, word.height - 2 * size, right + size, word.height + 2 * size, (alpha * 255).roundToInt(),
        )
        inks.forEach { ink ->
            drawEach(ink, word, letters) { _, letter ->
                canvas.withSave {
                    if (single == null) place(this, letter.change, letter.middle, word.height)
                    drawTextRun(this, letter, ink.paint, if (single == null) letter.change.alpha else 1f)
                }
            }
        }
        canvas.restoreToCount(save)
    }

    /** Draws only the soft [shade] that [paint] casts around the letters where they are now. */
    fun drawShade(canvas: Canvas, paint: TextPaint, shade: Shade) {
        val ink = Ink(paint)
        var shadeAlpha = 1f
        drawEach(ink) { word, letter ->
            val alpha = word.change.alpha * letter.change.alpha
            if (alpha != shadeAlpha) {
                paint.setShadowLayer(shade.radius, 0f, shade.drop, faded(shade.color, alpha))
                shadeAlpha = alpha
            }
            drawLetter(canvas, word, letter, ink, alpha)
        }
        if (shadeAlpha != 1f) paint.setShadowLayer(shade.radius, 0f, shade.drop, shade.color)
    }

    /** Calls [draw] with each letter that shows, [ink]'s paint set for its word, and puts the paint back after. */
    private inline fun drawEach(ink: Ink, draw: (Word, Letter) -> Unit) = words.forEach { drawEach(ink, it, it.letters, draw) }

    private inline fun drawEach(ink: Ink, word: Word, letters: List<Letter>, draw: (Word, Letter) -> Unit) {
        if (!word.change.isVisible) return
        val paint = ink.paint
        val color = paint.color
        val shader = paint.shader
        val flags = paint.flags
        if (word.change.lit && ink.lit != null) {
            paint.shader = null
            paint.color = ink.lit
        }
        for (letter in letters) {
            if (!letter.change.isVisible) continue
            if (trimsSpacing && letter.leadsLine) paint.flags = flags or Paint.TEXT_RUN_FLAG_LEFT_EDGE
            draw(word, letter)
            paint.flags = flags
        }
        paint.shader = shader
        paint.color = color
    }

    private fun drawLetter(canvas: Canvas, word: Word, letter: Letter, ink: Ink, alpha: Float) = canvas.withSave {
        place(this, word.change, word.middle, word.height)
        place(this, letter.change, letter.middle, word.height)
        drawTextRun(this, letter, ink.paint, alpha)
    }

    private fun drawTextRun(canvas: Canvas, letter: Letter, paint: TextPaint, alpha: Float) {
        val solid = paint.alpha
        if (alpha < 1f) paint.alpha = (solid * alpha).roundToInt()
        canvas.drawTextRun(
            letter.line, letter.start, letter.end, 0, letter.line.length, letter.left, letter.baseline, letter.rightToLeft, paint,
        )
        paint.alpha = solid
    }

    private fun place(canvas: Canvas, change: PieceChange, x: Float, y: Float) {
        val scales = change.scaleX != 1f || change.scaleY != 1f
        if (change.dx != 0f || change.dy != 0f) canvas.translate(change.dx * size, change.dy * size)
        if (change.degrees != 0f) {
            canvas.rotate(change.degrees, x, y)
        } else if (change.dy != 0f || scales) {
            canvas.rotate(GLIDING_DEGREES, x, y)
        }
        if (scales) canvas.scale(change.scaleX, change.scaleY, x, y)
    }

    private fun faded(color: Int, alpha: Float): Int = color and 0xFFFFFF or (((color ushr 24) * alpha).roundToInt() shl 24)
}
