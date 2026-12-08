package io.github.sophanitkeo.editingapp.feature.licenses

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.music.MusicLibrary
import io.github.sophanitkeo.editingapp.core.music.SongSource
import io.github.sophanitkeo.editingapp.feature.licenses.LicenseBlock.Heading
import io.github.sophanitkeo.editingapp.feature.licenses.LicenseBlock.Paragraph
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The fonts, songs, libraries and services listed, against the texts the app bundles. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class NoticesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val notices = Notices.sections.flatMap { it.notices }

    private fun read(name: String) = context.assets.open("${Notices.DIR}/$name").bufferedReader().use { it.readText() }

    @Test
    fun `each notice has its own id`() {
        assertEquals(notices.size, notices.map { it.id }.toSet().size)
        notices.forEach { assertSame(it, Notices.find(it.id)) }
        assertNull(Notices.find("gone"))
    }

    @Test
    fun `every bundled text is listed, and every listed text is bundled`() {
        val bundled = context.assets.list(Notices.DIR).orEmpty().toSet()
        assertEquals(bundled, notices.flatMap { it.texts }.toSet())
        bundled.forEach { assertTrue(it, read(it).isNotBlank()) }
    }

    @Test
    fun `every song by someone else is credited`() {
        val credited = Notices.sections.single { it.title == R.string.licenses_music }.notices
        val others = MusicLibrary.songs.filter { it.source != SongSource.ORIGINAL }
        assertEquals(others.map { it.title to it.artist }, credited.map { it.name to it.by })
        assertEquals(listOf("Elevate", "Bravery Run"), credited.map { it.name })
        credited.forEach { assertEquals(listOf("cc0-1.0.txt"), it.texts) }
    }

    @Test
    fun `terms that aren't bundled are on secure pages`() {
        val links = notices.mapNotNull { it.url }
        assertEquals(2, links.size)
        links.forEach { assertTrue(it, it.startsWith("https://")) }
    }

    @Test
    fun `every font's license names it`() {
        Notices.sections.first().notices.forEach { font ->
            val text = read(font.texts.single())
            assertTrue(font.id, text.startsWith("Copyright") && "SIL OPEN FONT LICENSE Version 1.1" in text)
            assertTrue(font.id, checkNotNull(font.by) in text)
        }
    }

    @Test
    fun `bundled texts lay out with their headings`() {
        val apache = LicenseText.layOut(read("apache-2.0.txt"))
        assertTrue(Heading("TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION") in apache)
        assertTrue(Heading("END OF TERMS AND CONDITIONS") in apache)
        assertTrue(apache.any { it is Paragraph && it.text.startsWith("4. Redistribution. You may reproduce") })

        val font = LicenseText.layOut(read("font-bebas-neue.txt"))
        assertTrue(Heading("SIL OPEN FONT LICENSE Version 1.1 - 26 February 2007") in font)
        assertTrue(Heading("PREAMBLE") in font)
        assertTrue(Heading("DISCLAIMER") in font)

        // CC0's list of rights keeps an item to a line.
        val cc0 = LicenseText.layOut(read("cc0-1.0.txt"))
        assertTrue(cc0.any { it is Paragraph && it.text.startsWith("2. Waiver. To the greatest extent permitted") })
        assertTrue(cc0.any { it is Paragraph && "and/or performer(s);\niii. publicity and privacy rights" in it.text })

        // The Google notices: each piece of software is headed by its name.
        val google = LicenseText.layOut(read("google-notices.txt"))
        assertTrue(Heading("Dagger") in google)
        assertTrue(Heading("TensorFlow Lite Support") in google)
        assertEquals(Heading("Android SDK"), google.first())
    }
}
