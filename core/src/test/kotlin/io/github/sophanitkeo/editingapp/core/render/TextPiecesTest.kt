package io.github.sophanitkeo.editingapp.core.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TextPiecesTest {
    private fun letters(text: String): List<String> = TextPieces.letters(text).map { text.substring(it.start, it.end) }

    private fun words(text: String): List<String> = TextPieces.words(text).map { text.substring(it.start, it.end) }

    @Test
    fun `letters come apart one by one, without the spaces between words`() {
        assertEquals(listOf("G", "O", ",", "T", "E", "A", "M", "!"), letters("GO, TEAM!"))
        assertEquals(listOf("a", "b"), letters("  a \n b "))
        assertEquals(emptyList(), letters(" \n\t\u00A0"))
        assertEquals(emptyList(), letters(""))
        // Hebrew letters stand on their own too.
        assertEquals(listOf("ש", "ל", "ו", "ם"), letters("שלום"))
    }

    @Test
    fun `accents and vowel signs stay with their letter`() {
        assertEquals(listOf("C", "a", "f", "e\u0301"), letters("Cafe\u0301"))
        // Thai: a tone mark and a vowel that's a letter of its own to a computer.
        assertEquals(listOf("น\u0E49\u0E33"), letters("น\u0E49\u0E33"))
        assertEquals(listOf("ท", "\u0E35".let { "ม$it" }), letters("ทม\u0E35"))
        // Khmer: the sign that puts the next consonant under this one joins the two.
        assertEquals(listOf("ខ\u17D2ម\u17C2", "រ"), letters("ខ\u17D2ម\u17C2រ"))
        // Devanagari: joined consonants, and a vowel drawn before the letter it follows.
        assertEquals(listOf("क\u094Dष", "त\u094Dर\u093F", "य"), letters("क\u094Dषत\u094Dर\u093Fय"))
        // Korean syllables spelled out in their parts.
        assertEquals(listOf("\u1112\u1161\u11AB", "\u1100\u1173\u11AF"), letters("\u1112\u1161\u11AB\u1100\u1173\u11AF"))
    }

    @Test
    fun `an emoji stays whole, however many characters it takes`() {
        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67"
        val thumb = "\uD83D\uDC4D\uD83C\uDFFD"
        val cambodia = "\uD83C\uDDF0\uD83C\uDDED"
        val thailand = "\uD83C\uDDF9\uD83C\uDDED"
        val one = "1\uFE0F\u20E3"
        val england = "\uD83C\uDFF4\uDB40\uDC67\uDB40\uDC62\uDB40\uDC65\uDB40\uDC6E\uDB40\uDC67\uDB40\uDC7F"
        assertEquals(listOf("P", "B", family, thumb, cambodia, thailand, one, england), letters("PB $family$thumb$cambodia$thailand$one$england"))
    }

    @Test
    fun `letters that are written joined up stay together`() {
        assertEquals(listOf("مرحبا", "بالعالم"), letters("مرحبا بالعالم"))
        // Next to other letters, they come apart from those.
        assertEquals(listOf("P", "B", "رقم", "!"), letters("PBرقم!"))
    }

    @Test
    fun `words come with their punctuation`() {
        assertEquals(listOf("10", "K", "—", "new", "PB!"), words("10 K — new\nPB!"))
        assertEquals(emptyList(), words("  "))
    }

    @Test
    fun `words are found in scripts written without spaces`() {
        assertEquals(listOf("สวัสดี", "ชาว", "โลก"), words("สวัสดีชาวโลก"))
        // A space of no width marks the end of a word, as often typed in Khmer.
        assertEquals(listOf("សួស្តី", "ពិភពលោក"), words("សួស្តី\u200Bពិភពលោក"))

        // However a phone splits it, nothing is lost, and punctuation stays with the word it belongs to.
        val text = "「東京」で走る。10kmを完走！"
        val pieces = words(text)
        assertEquals(text, pieces.joinToString(""))
        assertTrue(pieces.size > 1, "was $pieces")
        assertTrue(pieces.none { it.first() in "」。！" || it.last() == '「' }, "was $pieces")
    }

    @Test
    fun `part of a text can be taken apart, such as one line of it`() {
        val text = "NEW PB\nTODAY"
        assertEquals(listOf(TextPiece(7, 12)), TextPieces.words(text, 7, 12))
        assertEquals((7 until 12).map { TextPiece(it, it + 1) }, TextPieces.letters(text, 7, 12))
        assertEquals(listOf(TextPiece(0, 3), TextPiece(4, 6)), TextPieces.words(text, 0, 7))
    }

    @Test
    fun `every letter lies within one word`() {
        listOf("GO, TEAM!", "สวัสดีชาวโลก", "「東京」で走る。", "ខ្មែរ PB", "مرحبا بالعالم").forEach { text ->
            val words = TextPieces.words(text)
            TextPieces.letters(text).forEach { letter ->
                assertEquals(1, words.count { it.start <= letter.start && letter.end <= it.end }, "$letter of $text")
            }
        }
    }
}
