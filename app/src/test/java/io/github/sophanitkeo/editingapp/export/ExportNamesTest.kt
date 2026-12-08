package io.github.sophanitkeo.editingapp.export

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class ExportNamesTest {
    private val at = Instant.parse("2026-12-07T14:32:05Z").toEpochMilli()

    private fun name(projectName: String) = ExportNames.video(projectName, at, ZoneOffset.UTC)

    @Test
    fun `names are the project's name and when it was exported`() {
        assertEquals("Club final 2026-12-07 14.32.05.mp4", name("Club final"))
        assertEquals("Club final · match point 2026-12-07 14.32.05.mp4", name("Club final · match point"))
    }

    @Test
    fun `characters that file systems refuse become spaces`() {
        assertEquals("Final 6 4 6 3 2026-12-07 14.32.05.mp4", name("Final: 6/4  6/3"))
        assertEquals("a b c 2026-12-07 14.32.05.mp4", name("a\tb*?\"<>|\nc"))
        assertEquals("a b 2026-12-07 14.32.05.mp4", name("a\\b"))
    }

    @Test
    fun `names can't hide the file or be empty`() {
        assertEquals("hidden 2026-12-07 14.32.05.mp4", name("..hidden"))
        assertEquals("Video 2026-12-07 14.32.05.mp4", name("  /// "))
    }

    @Test
    fun `long names are cut short`() {
        val result = name("Marathon ".repeat(20))
        assertEquals(ExportNames.MAX_PROJECT_NAME_CHARS, result.removeSuffix(" 2026-12-07 14.32.05.mp4").length)
    }

    @Test
    fun `photos are named the same way, with their own extension`() {
        assertEquals("Finish line 2026-12-07 14.32.05.jpg", ExportNames.photo("Finish line", at, "jpg", ZoneOffset.UTC))
        assertEquals("Photo 2026-12-07 14.32.05.png", ExportNames.photo(" : ", at, "png", ZoneOffset.UTC))
    }

    @Test
    fun `taken names get a number`() {
        val taken = setOf("a.mp4", "a (2).mp4")
        assertEquals("b.mp4", ExportNames.firstFree("b.mp4", taken::contains))
        assertEquals("a (3).mp4", ExportNames.firstFree("a.mp4", taken::contains))
        assertEquals("README (2)", ExportNames.firstFree("README", setOf("README")::contains))
    }
}
