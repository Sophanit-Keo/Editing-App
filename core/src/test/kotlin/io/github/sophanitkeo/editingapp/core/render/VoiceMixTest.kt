package io.github.sophanitkeo.editingapp.core.render

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.model.MusicTrack
import io.github.sophanitkeo.editingapp.core.model.VoiceOver
import io.github.sophanitkeo.editingapp.core.project
import io.github.sophanitkeo.editingapp.core.render.VoiceMix.DUCK_LEVEL
import io.github.sophanitkeo.editingapp.core.render.VoiceMix.DUCK_RAMP_US
import io.github.sophanitkeo.editingapp.core.video
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VoiceMixTest {

    private fun voice(id: String, startUs: Long, durationUs: Long, volume: Float = 1f) =
        VoiceOver(id, "file:///voice/$id.m4a", startUs, durationUs, volume)

    private fun played(id: String, startUs: Long, lengthUs: Long) =
        VoicePlan(id, "file:///voice/$id.m4a", lengthUs, startUs, lengthUs, 1f)

    @Test
    fun `voices play where they were recorded, cut off at the end of the video`() {
        val voices = VoiceMix.voices(
            listOf(
                voice("late", 8 * SEC, 4 * SEC, volume = 0.5f),
                voice("early", SEC, 2 * SEC),
                voice("after", 10 * SEC, SEC),
                voice("silent", 3 * SEC, SEC, volume = 0f),
                // 30 ms of it before the end: too little to play.
                voice("sliver", 9_970_000L, SEC),
            ),
            totalUs = 10 * SEC,
        )
        assertEquals(listOf("early", "late"), voices.map { it.id })
        assertEquals(VoicePlan("late", "file:///voice/late.m4a", 4 * SEC, 8 * SEC, 2 * SEC, 0.5f), voices[1])
        assertEquals(10 * SEC, voices[1].timelineEndUs)
        assertEquals(2 * SEC, voices[0].lengthUs)
    }

    @Test
    fun `voices that overlap go on tracks of their own, and a free track is used again`() {
        val a = played("a", 0, 4 * SEC)
        val b = played("b", 2 * SEC, 4 * SEC)
        val c = played("c", 4 * SEC, SEC)
        val d = played("d", 5 * SEC, 2 * SEC)
        assertEquals(listOf(listOf(a, c, d), listOf(b)), VoiceMix.tracks(listOf(a, b, c, d)))
        assertEquals(emptyList(), VoiceMix.tracks(emptyList()))
    }

    @Test
    fun `the music stays down between voices close together`() {
        val spans = VoiceMix.spans(
            listOf(
                played("a", SEC, 2 * SEC),
                // Half a second after the first ends: the music stays down.
                played("b", 3_500_000L, SEC),
                played("c", 4 * SEC, 500_000L),
                // Two seconds after: it comes back up in between.
                played("d", 6_500_000L, SEC),
            ),
        )
        assertEquals(listOf(TimeSpan(SEC, 4_500_000L), TimeSpan(6_500_000L, 7_500_000L)), spans)
    }

    @Test
    fun `the music goes down before a voice and comes back up after it`() {
        val spans = listOf(TimeSpan(2 * SEC, 4 * SEC), TimeSpan(8 * SEC, 9 * SEC))
        assertEquals(1f, VoiceMix.duckAt(spans, 0))
        assertEquals(1f, VoiceMix.duckAt(spans, 2 * SEC - DUCK_RAMP_US))
        assertEquals((1f + DUCK_LEVEL) / 2, VoiceMix.duckAt(spans, 2 * SEC - DUCK_RAMP_US / 2), 1e-6f)
        assertEquals(DUCK_LEVEL, VoiceMix.duckAt(spans, 2 * SEC))
        assertEquals(DUCK_LEVEL, VoiceMix.duckAt(spans, 3 * SEC))
        assertEquals(DUCK_LEVEL, VoiceMix.duckAt(spans, 4 * SEC))
        assertEquals((1f + DUCK_LEVEL) / 2, VoiceMix.duckAt(spans, 4 * SEC + DUCK_RAMP_US / 2), 1e-6f)
        assertEquals(1f, VoiceMix.duckAt(spans, 4 * SEC + DUCK_RAMP_US))
        assertEquals(1f, VoiceMix.duckAt(spans, 6 * SEC))
        assertEquals(DUCK_LEVEL, VoiceMix.duckAt(spans, 8_500_000L))
        assertEquals(1f, VoiceMix.duckAt(spans, 20 * SEC))
        assertEquals(1f, VoiceMix.duckAt(emptyList(), SEC))
    }

    @Test
    fun `where the music next goes down`() {
        val spans = listOf(TimeSpan(2 * SEC, 4 * SEC), TimeSpan(8 * SEC, 9 * SEC))
        assertEquals(2 * SEC - DUCK_RAMP_US, VoiceMix.nextDuckUs(spans, 0))
        assertEquals(2 * SEC - DUCK_RAMP_US, VoiceMix.nextDuckUs(spans, 2 * SEC - DUCK_RAMP_US))
        assertEquals(8 * SEC - DUCK_RAMP_US, VoiceMix.nextDuckUs(spans, 3 * SEC))
        assertEquals(8 * SEC - DUCK_RAMP_US, VoiceMix.nextDuckUs(spans, 5 * SEC))
        assertNull(VoiceMix.nextDuckUs(spans, 8 * SEC))
        assertNull(VoiceMix.nextDuckUs(emptyList(), 0))
    }
}

class MusicDuckingTest {

    private val voice = listOf(TimeSpan(5 * SEC, 7 * SEC))

    private fun music(volume: Float = 1f, fadeOutUs: Long = 0, ducks: List<TimeSpan> = voice) =
        MusicPlan("content://audio/song", 60 * SEC, 0, volume, 0, fadeOutUs, true, 20 * SEC, ducks)

    @Test
    fun `the music's volume goes down under voices`() {
        val plan = music(volume = 0.8f)
        assertEquals(0.8f, plan.gainAt(SEC), 1e-6f)
        assertEquals(0.8f * DUCK_LEVEL, plan.gainAt(6 * SEC), 1e-6f)
        assertEquals(0.8f, plan.gainAt(10 * SEC), 1e-6f)
    }

    @Test
    fun `full volume lasts until the music starts going down for a voice`() {
        val plan = music(fadeOutUs = 2 * SEC)
        assertEquals(5 * SEC - DUCK_RAMP_US + 1, plan.unityUntilUs(0))
        assertNull(plan.unityUntilUs(6 * SEC))
        // After the voice, it lasts until the fade-out.
        assertEquals(18 * SEC + 1, plan.unityUntilUs(7 * SEC + DUCK_RAMP_US))
        assertEquals(Long.MAX_VALUE, music(ducks = emptyList()).unityUntilUs(0))
    }

    @Test
    fun `the music's levels bend at its fades and around voices`() {
        val plan = music(volume = 0.5f, fadeOutUs = 2 * SEC)
        assertEquals(
            listOf(
                GainPoint(0, 0.5f),
                GainPoint(5 * SEC - DUCK_RAMP_US, 0.5f),
                GainPoint(5 * SEC, 0.5f * DUCK_LEVEL),
                GainPoint(7 * SEC, 0.5f * DUCK_LEVEL),
                GainPoint(7 * SEC + DUCK_RAMP_US, 0.5f),
                GainPoint(18 * SEC, 0.5f),
                GainPoint(20 * SEC, 0f),
            ),
            plan.levels(),
        )
        assertTrue(music(volume = 0.5f).copy(durationUs = 0).levels().isEmpty())
    }

    @Test
    fun `the planner lowers the music under the voice-overs unless the song is set not to`() {
        val song = MusicTrack(uri = "content://audio/song", sourceDurationUs = 60 * SEC)
        val p = project(video("a", 10)).copy(
            music = song,
            voiceOvers = listOf(
                VoiceOver("v1", "file:///voice/v1.m4a", SEC, 2 * SEC),
                VoiceOver("v2", "file:///voice/v2.m4a", 2 * SEC, 2 * SEC, volume = 0.5f),
                VoiceOver("muted", "file:///voice/muted.m4a", 7 * SEC, 2 * SEC, volume = 0f),
            ),
        )
        val plan = RenderPlanner.plan(p)
        assertEquals(listOf(listOf("v1"), listOf("v2")), plan.voiceTracks.map { track -> track.map { it.id } })
        assertEquals(listOf(TimeSpan(SEC, 4 * SEC)), assertNotNull(plan.music).ducks)
        assertEquals(plan.music, RenderPlanner.music(p))

        val steady = p.copy(music = song.copy(duckUnderVoice = false))
        assertEquals(emptyList(), assertNotNull(RenderPlanner.plan(steady).music).ducks)
        assertEquals(2, RenderPlanner.plan(steady).voiceTracks.size)
    }
}
