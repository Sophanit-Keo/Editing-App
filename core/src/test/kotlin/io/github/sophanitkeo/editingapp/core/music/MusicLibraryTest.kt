package io.github.sophanitkeo.editingapp.core.music

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MusicLibraryTest {

    @Test
    fun `songs have unique ids, and are found by id and by uri`() {
        val ids = MusicLibrary.songs.map { it.id }
        assertEquals(ids.toSet().size, ids.size)
        MusicLibrary.songs.forEach { song ->
            assertEquals(song, MusicLibrary.find(song.id))
            assertEquals(song, MusicLibrary.byUri(song.uri))
            assertEquals("asset:///music/${song.id}.m4a", song.uri)
            assertEquals("music/${song.id}.m4a", song.assetPath)
            assertTrue(MusicLibrary.isAsset(song.uri))
        }
        assertNull(MusicLibrary.find("nope"))
        assertNull(MusicLibrary.byUri("content://media/external/audio/1"))
        assertTrue(!MusicLibrary.isAsset("content://media/external/audio/1"))
    }

    @Test
    fun `beats and bars follow the tempo from the first beat`() {
        val victory = MusicLibrary.VICTORY_LAP
        // 128 BPM: a beat is 468.75 ms, a bar 1.875 s.
        assertEquals(468_750L, victory.beatStartUs(1))
        assertEquals(1_875_000L, victory.barStartUs(1))
        assertEquals(listOf(30_000_000L, 90_000_000L), victory.dropsUs)
        val shifted = victory.copy(firstBeatUs = 100_000)
        assertEquals(100_000L + 1_875_000L, shifted.barStartUs(1))
        // Rounded from the start, not added up beat by beat.
        val golden = MusicLibrary.GOLDEN_DAYS
        assertEquals(Math.round(16 * 4 * 60_000_000.0 / 112), golden.barStartUs(16))
    }

    @Test
    fun `every drop and the grid fit inside its song`() {
        MusicLibrary.songs.forEach { song ->
            song.dropsUs.forEach { assertTrue(it in song.firstBeatUs until song.durationUs, "${song.id} drop at $it") }
            assertEquals(song.dropBars.sorted(), song.dropBars, "${song.id} drops in order")
            assertTrue(song.beatStartUs(song.beatCount) <= song.durationUs, song.id)
            assertTrue(song.beatStartUs(song.beatCount + 1) > song.durationUs, song.id)
        }
    }

    @Test
    fun `a song is heard first from just before its drop, or from its start`() {
        // Victory Lap drops at bar 16; bar 14 is 26.25 s in.
        assertEquals(26_250_000L, MusicLibrary.VICTORY_LAP.previewStartUs)
        assertEquals(0L, MusicLibrary.BRAVERY_RUN.previewStartUs)
        assertEquals(0L, MusicLibrary.VICTORY_LAP.copy(dropBars = listOf(1)).previewStartUs)
        MusicLibrary.songs.forEach { assertTrue(it.previewStartUs < it.durationUs, it.id) }
    }

    @Test
    fun `songs by others link to their terms, the app's own don't need to`() {
        MusicLibrary.songs.forEach { song ->
            when (song.source) {
                SongSource.CC0 -> assertNotNull(song.page, song.id)
                SongSource.ORIGINAL -> assertNull(song.page, song.id)
            }
        }
        assertTrue(MusicLibrary.songs.any { it.source == SongSource.ORIGINAL })
        assertTrue(MusicLibrary.songs.any { it.source == SongSource.CC0 })
    }
}
