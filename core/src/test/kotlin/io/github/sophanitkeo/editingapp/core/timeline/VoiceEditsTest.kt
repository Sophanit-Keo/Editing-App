package io.github.sophanitkeo.editingapp.core.timeline

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.MusicTrack
import io.github.sophanitkeo.editingapp.core.model.VoiceOver
import io.github.sophanitkeo.editingapp.core.project
import io.github.sophanitkeo.editingapp.core.video
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class VoiceEditsTest {

    private val p = project(video("a", 6), video("b", 4))
    private val voice = VoiceOver("v1", "file:///voice/v1.m4a", startUs = 2 * SEC, durationUs = 3 * SEC)
    private val withVoice = VoiceEdits.add(p, voice)

    @Test
    fun `a recording is added where it was made`() {
        assertEquals(listOf(voice), withVoice.voiceOvers)
        val loud = VoiceEdits.add(p, voice.copy(volume = 3f))
        assertEquals(1f, loud.voiceOvers.single().volume)
        // Added in the order they're made.
        val second = voice.copy(id = "v2", startUs = 0)
        assertEquals(listOf("v1", "v2"), VoiceEdits.add(withVoice, second).voiceOvers.map { it.id })
    }

    @Test
    fun `recordings too short, outside the video or with a used ID aren't added`() {
        assertSame(p, VoiceEdits.add(p, voice.copy(durationUs = VoiceEdits.MIN_DURATION_US - 1)))
        assertSame(p, VoiceEdits.add(p, voice.copy(startUs = -1)))
        assertSame(p, VoiceEdits.add(p, voice.copy(startUs = 10 * SEC)))
        assertSame(withVoice, VoiceEdits.add(withVoice, voice.copy(startUs = 0)))
        val empty = project()
        assertSame(empty, VoiceEdits.add(empty, voice.copy(startUs = 0)))
    }

    @Test
    fun `a moved voice-over stays inside the video when it fits`() {
        assertEquals(4 * SEC, VoiceEdits.move(withVoice, "v1", 4 * SEC).voiceOvers.single().startUs)
        assertEquals(0L, VoiceEdits.move(withVoice, "v1", -SEC).voiceOvers.single().startUs)
        // 3 s long in a 10 s video: it can start no later than 7 s.
        assertEquals(7 * SEC, VoiceEdits.move(withVoice, "v1", 9 * SEC).voiceOvers.single().startUs)
        // Longer than the video: from the start.
        val long = withVoice.copy(voiceOvers = listOf(voice.copy(durationUs = 12 * SEC)))
        assertEquals(0L, VoiceEdits.move(long, "v1", 3 * SEC).voiceOvers.single().startUs)
        assertSame(withVoice, VoiceEdits.move(withVoice, "nope", SEC))
    }

    @Test
    fun `volume, removing and the music going down under voices`() {
        assertEquals(0.4f, VoiceEdits.setVolume(withVoice, "v1", 0.4f).voiceOvers.single().volume)
        assertEquals(0f, VoiceEdits.setVolume(withVoice, "v1", -1f).voiceOvers.single().volume)
        assertSame(withVoice, VoiceEdits.setVolume(withVoice, "nope", 0.4f))

        assertEquals(emptyList(), VoiceEdits.remove(withVoice, "v1").voiceOvers)
        assertSame(withVoice, VoiceEdits.remove(withVoice, "nope"))

        assertSame(withVoice, VoiceEdits.setDuckMusic(withVoice, false))
        val song = withVoice.copy(music = MusicTrack("content://audio/song", sourceDurationUs = 60 * SEC))
        assertEquals(false, VoiceEdits.setDuckMusic(song, false).music?.duckUnderVoice)
        assertEquals(true, VoiceEdits.setDuckMusic(song, true).music?.duckUnderVoice)
    }

    @Test
    fun `a voice-over stays where it was recorded when the video changes`() {
        val shorter = VideoEdits.removeClip(withVoice, "b")
        assertEquals(listOf(voice), shorter.voiceOvers)
    }

    @Test
    fun `a missing recording is left out of what the preview plays`() {
        val missing = setOf(voice.uri)
        assertEquals(setOf("content://media/a", "content://media/b", voice.uri), MissingMedia.uris(withVoice))
        assertEquals(listOf(voice), MissingMedia.voiceOvers(withVoice, missing))
        assertEquals(emptyList(), MissingMedia.voiceOvers(withVoice, emptySet()))
        val playable = MissingMedia.withStandIns(withVoice, missing, "file:///stand-in.png", MediaInfo(1080, 1920))
        assertEquals(emptyList(), playable.voiceOvers)
        assertEquals(withVoice.clips, playable.clips)
    }
}
