package io.github.sophanitkeo.editingapp.core.render

import java.text.BreakIterator
import java.util.Locale

/** Part of a text: from the character at [start] up to, not including, the one at [end]. */
data class TextPiece(val start: Int, val end: Int)

/**
 * Takes a text apart into the letters and words that can move on their own, in any script, without cutting anything
 * that's drawn as one. The rules are the app's own, so a text comes apart the same way on every phone.
 */
object TextPieces {
    private const val ZERO_WIDTH_SPACE = 0x200B
    private const val ZERO_WIDTH_JOINER = 0x200D
    private const val THAI_SARA_AM = 0x0E33
    private const val LAO_AM = 0x0EB3
    private val THAI_LOCALE: Locale = Locale.forLanguageTag("th")

    /** Signs that join the letter before them to the one after, as in Devanagari and in Khmer. */
    private val JOINING_SIGNS = intArrayOf(
        0x094D, 0x09CD, 0x0A4D, 0x0ACD, 0x0B4D, 0x0BCD, 0x0C4D, 0x0CCD, 0x0D4D, 0x0DCA,
        0x1039, 0x17D2, 0x1A60, 0x1B44, 0x1BAB, 0xA8C4, 0xA9C0, 0xAAF6,
    )

    /** Scripts whose letters are written joined up, such as Arabic. */
    private val JOINED_SCRIPTS = arrayOf(
        // Arabic, Syriac, N'Ko, Mandaic and the further Arabic letters, one block after another.
        0x0600..0x077F, 0x07C0..0x07FF, 0x0840..0x08FF,
        // Mongolian and Phags-pa.
        0x1800..0x18AF, 0xA840..0xA87F,
        // Arabic letters in fixed shapes, Rohingya and Adlam.
        0xFB50..0xFDFF, 0xFE70..0xFEFE, 0x10D00..0x10D3F, 0x1E900..0x1E95F,
    )

    /** Scripts written without spaces between words: Thai and Lao, Burmese, Khmer, Japanese and Chinese. */
    private val UNSPACED_SCRIPTS = arrayOf(
        0x0E00..0x0EFF, 0x1000..0x109F, 0x1780..0x17FF, 0x3040..0x30FF, 0x3400..0x4DBF, 0x4E00..0x9FFF,
        0xF900..0xFAFF, 0x20000..0x3FFFF,
    )

    /**
     * The letters of [text] between [start] and [end], in reading order: what a reader sees as one, with its accents
     * and vowel signs, and an emoji with all its parts. Letters that are written joined up stay together, so an Arabic
     * word is one piece. Spaces belong to none.
     */
    fun letters(text: CharSequence, start: Int = 0, end: Int = text.length): List<TextPiece> {
        val pieces = ArrayList<TextPiece>()
        var from = -1
        var previous = 0
        var flagHalves = 0
        var at = start
        while (at < end) {
            val letter = Character.codePointAt(text, at)
            if (isSpace(letter)) {
                if (from >= 0) pieces += TextPiece(from, at)
                from = -1
            } else if (from < 0) {
                from = at
            } else if (!staysWith(previous, letter, flagHalves)) {
                pieces += TextPiece(from, at)
                from = at
            }
            flagHalves = if (isFlagHalf(letter)) flagHalves + 1 else 0
            previous = letter
            at += Character.charCount(letter)
        }
        if (from >= 0) pieces += TextPiece(from, end)
        return pieces
    }

    /**
     * The words of [text] between [start] and [end], in reading order, each with its punctuation. In scripts written
     * without spaces they're found as well as the phone can.
     */
    fun words(text: CharSequence, start: Int = 0, end: Int = text.length): List<TextPiece> {
        val words = ArrayList<TextPiece>()
        var from = -1
        var unspaced = false
        var at = start
        while (at < end) {
            val letter = Character.codePointAt(text, at)
            if (isSpace(letter)) {
                if (from >= 0) addWords(text, from, at, unspaced, words)
                from = -1
                unspaced = false
            } else {
                if (from < 0) from = at
                unspaced = unspaced || isIn(UNSPACED_SCRIPTS, letter)
            }
            at += Character.charCount(letter)
        }
        if (from >= 0) addWords(text, from, end, unspaced, words)
        return words
    }

    private fun addWords(text: CharSequence, start: Int, end: Int, unspaced: Boolean, words: MutableList<TextPiece>) {
        var from = start
        if (unspaced) {
            val stretch = text.subSequence(start, end).toString()
            val letterStarts = letters(stretch).mapTo(HashSet()) { it.start }
            // Java needs asking for Thai words by name; phones find them in any language.
            val breaks = BreakIterator.getWordInstance(if (stretch.any { it.code in 0x0E00..0x0E7F }) THAI_LOCALE else Locale.ROOT)
            breaks.setText(stretch)
            breaks.first()
            var cut = breaks.next()
            while (cut != BreakIterator.DONE && cut < stretch.length) {
                // Closing punctuation stays with the word before it, opening punctuation with the one after.
                if (cut in letterStarts && opensWord(Character.codePointAt(stretch, cut)) && hasWord(text, from, start + cut)) {
                    words += TextPiece(from, start + cut)
                    from = start + cut
                }
                cut = breaks.next()
            }
        }
        words += TextPiece(from, end)
    }

    private fun opensWord(letter: Int): Boolean = Character.isLetterOrDigit(letter) || when (Character.getType(letter).toByte()) {
        Character.START_PUNCTUATION, Character.INITIAL_QUOTE_PUNCTUATION -> true
        else -> false
    }

    private fun hasWord(text: CharSequence, start: Int, end: Int): Boolean {
        var at = start
        while (at < end) {
            val letter = Character.codePointAt(text, at)
            if (Character.isLetterOrDigit(letter)) return true
            at += Character.charCount(letter)
        }
        return false
    }

    /** Whether [letter] is drawn as one with [previous], right before it. [flagHalves] are before it in a row. */
    private fun staysWith(previous: Int, letter: Int, flagHalves: Int): Boolean = when {
        isPartOfLetterBefore(letter) -> true
        previous == ZERO_WIDTH_JOINER || previous in JOINING_SIGNS -> true
        // Two halves make a flag.
        isFlagHalf(letter) -> flagHalves % 2 == 1
        // Korean syllables spelled out in parts: first parts in a row belong together.
        isFirstJamo(letter) -> isFirstJamo(previous)
        else -> isIn(JOINED_SCRIPTS, letter) && isIn(JOINED_SCRIPTS, previous)
    }

    private fun isPartOfLetterBefore(letter: Int): Boolean = when (Character.getType(letter).toByte()) {
        Character.NON_SPACING_MARK, Character.ENCLOSING_MARK, Character.COMBINING_SPACING_MARK, Character.FORMAT -> true
        else -> letter == THAI_SARA_AM || letter == LAO_AM ||
            // Skin tones.
            letter in 0x1F3FB..0x1F3FF ||
            // The later parts of Korean syllables spelled out in parts.
            letter in 0x1160..0x11FF || letter in 0xD7B0..0xD7FF
    }

    private fun isFirstJamo(letter: Int): Boolean = letter in 0x1100..0x115F || letter in 0xA960..0xA97F

    private fun isFlagHalf(letter: Int): Boolean = letter in 0x1F1E6..0x1F1FF

    /** The zero-width space marks where words end in Khmer and Thai. */
    private fun isSpace(letter: Int): Boolean =
        Character.isWhitespace(letter) || Character.isSpaceChar(letter) || letter == ZERO_WIDTH_SPACE

    private fun isIn(ranges: Array<IntRange>, letter: Int): Boolean = ranges.any { letter in it }
}
