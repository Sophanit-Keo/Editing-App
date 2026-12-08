package io.github.sophanitkeo.editingapp.feature.licenses

/** A piece of a license text, laid out for a phone's screen. */
sealed interface LicenseBlock {
    data class Heading(val text: String) : LicenseBlock

    data class Paragraph(val text: String) : LicenseBlock

    data object Divider : LicenseBlock
}

/**
 * Lays out license texts written for a fixed-width page, such as the Apache License, for a phone's screen. Lines wrapped
 * by hand join up again, so paragraphs wrap to the screen, and the page's structure stays:
 * - Blank lines end paragraphs.
 * - A line of dashes, equals signs, underscores or asterisks becomes a divider.
 * - A paragraph of one line in capitals, such as "DEFINITIONS", is a heading. So is a first line in capitals of up to
 *   four words, such as "PREAMBLE" above the paragraph it heads, and a paragraph of one line right after a divider,
 *   such as a name between two rules.
 * - Inside a paragraph, a line that ends well short of the others ends there on purpose, like a copyright line above
 *   a license, so its line break stays. So does the break before a list item, such as "* Redistributions",
 *   "(a) You must" or "iii. publicity".
 * - A paragraph of comment lines, each starting with "#", keeps all its line breaks: it's laid out for its page.
 */
object LicenseText {
    private val RULE = Regex("""\s*[-=_*]{3,}\s*""")
    private val LIST_ITEM = Regex("""^(?:[*•-]|\(?(?:\d{1,3}|[a-zA-Z]|[ivx]{2,5})[.)])\s""")
    private val SPACES = Regex("""\s+""")

    /** How short a line ends, against a paragraph's longest, for its line break to stay. */
    private const val SHORT_LINE = 0.6f

    /** The most words a heading on the first line of a paragraph has. */
    private const val HEADING_WORDS = 4

    fun layOut(text: String): List<LicenseBlock> {
        val blocks = mutableListOf<LicenseBlock>()
        val lines = mutableListOf<String>()
        // Whether the paragraph being read comes right after a rule, and whether the last block is a heading that did.
        var afterRule = false
        var headingAfterRule = false
        fun endParagraph() {
            if (lines.isEmpty()) return
            val added = paragraph(lines, afterRule)
            blocks += added
            headingAfterRule = afterRule && added.singleOrNull() is LicenseBlock.Heading
            lines.clear()
            afterRule = false
        }
        for (line in text.lines().map { it.trimEnd() }) {
            when {
                line.isEmpty() -> endParagraph()
                RULE.matches(line) -> {
                    endParagraph()
                    if (headingAfterRule) {
                        // A heading between two rules needs only the first.
                        headingAfterRule = false
                    } else {
                        // Nothing to divide at the start, or right after another rule.
                        if (blocks.isNotEmpty() && blocks.last() != LicenseBlock.Divider) blocks += LicenseBlock.Divider
                        afterRule = true
                    }
                }
                else -> lines += line
            }
        }
        endParagraph()
        if (blocks.lastOrNull() == LicenseBlock.Divider) blocks.removeAt(blocks.lastIndex)
        return blocks
    }

    private fun paragraph(lines: List<String>, afterRule: Boolean): List<LicenseBlock> {
        val first = lines.first().trim()
        if (lines.size == 1) {
            return listOf(if (afterRule || capitals(first)) LicenseBlock.Heading(first) else LicenseBlock.Paragraph(first))
        }
        if (capitals(first) && first.split(SPACES).size <= HEADING_WORDS) {
            return listOf(LicenseBlock.Heading(first), joined(lines.drop(1)))
        }
        return listOf(joined(lines))
    }

    /** [lines] as one paragraph, keeping only the line breaks that were made on purpose. */
    private fun joined(lines: List<String>): LicenseBlock.Paragraph {
        if (lines.all { it.trimStart().startsWith('#') }) return LicenseBlock.Paragraph(lines.joinToString("\n") { it.trim() })
        // Lengths with their indents: where each line ends on the page.
        val longest = lines.maxOf { it.length }
        val text = StringBuilder(lines.first().trim())
        for (i in 1 until lines.size) {
            val line = lines[i].trim()
            val endsOnPurpose = lines[i - 1].length < longest * SHORT_LINE || LIST_ITEM.containsMatchIn(line)
            text.append(if (endsOnPurpose) '\n' else ' ').append(line)
        }
        return LicenseBlock.Paragraph(text.toString())
    }

    private fun capitals(line: String) = line.count { it.isLetter() } >= 2 && line.none { it.isLowerCase() }
}
