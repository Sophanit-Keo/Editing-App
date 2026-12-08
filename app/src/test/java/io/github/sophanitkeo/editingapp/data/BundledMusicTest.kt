package io.github.sophanitkeo.editingapp.data

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.music.MusicLibrary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer

/** The songs in the app's assets are the library's: all of them, as long as the library says, and readable. */
@RunWith(AndroidJUnit4::class)
class BundledMusicTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `every library song is in the assets, as long as the library says`() {
        val files = context.assets.list(MusicLibrary.ASSET_DIR).orEmpty().toSet()
        assertEquals(MusicLibrary.songs.map { "${it.id}.m4a" }.toSet(), files)
        MusicLibrary.songs.forEach { song ->
            val file = context.assets.open(song.assetPath).use { it.readBytes() }
            assertEquals(song.id, song.durationUs.toDouble(), playedUs(file).toDouble(), 1.0)
        }
    }

    @Test
    fun `songs in the assets can be read, a song that isn't there can't`() {
        val access = MediaAccess(context.contentResolver, context.assets)
        MusicLibrary.songs.forEach { assertTrue(it.id, access.canRead(Uri.parse(it.uri))) }
        assertFalse(access.canRead(Uri.parse("${MusicLibrary.URI_PREFIX}nope.m4a")))
    }

    /** How long an MP4 file plays: its edit list's length, on the movie's clock. */
    private fun playedUs(file: ByteArray): Long {
        val bytes = ByteBuffer.wrap(file)
        fun uint(at: Int) = bytes.getInt(at).toLong() and 0xffff_ffffL
        var timescale = 0L
        var edit = -1L
        fun walk(start: Int, end: Int) {
            var at = start
            while (at + 8 <= end) {
                val size = uint(at).toInt().let { if (it == 0) end - at else it }
                check(size >= 8) { "Boxes over 4 GB aren't expected here" }
                val body = at + 8
                when (String(file, at + 4, 4, Charsets.US_ASCII)) {
                    "moov", "trak", "edts" -> walk(body, at + size)
                    // Version 1 has 64-bit times before the timescale, version 0 32-bit ones.
                    "mvhd" -> timescale = uint(body + if (file[body].toInt() == 1) 20 else 12)
                    "elst" -> if (edit < 0) edit = if (file[body].toInt() == 1) bytes.getLong(body + 8) else uint(body + 8)
                }
                at += size
            }
        }
        walk(0, file.size)
        check(timescale > 0 && edit >= 0) { "No movie clock or edit list" }
        return Math.round(edit * 1_000_000.0 / timescale)
    }
}
