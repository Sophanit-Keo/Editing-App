package io.github.sophanitkeo.editingapp.feature.videoeditor.timeline

import androidx.compose.ui.graphics.Color
import io.github.sophanitkeo.editingapp.core.model.Clip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SnapMomentsTest {
    private val moments = SnapMoments(listOf(5_000_000L, 0L, 10_000_000L, 5_200_000L))

    @Test
    fun `the nearest moment within reach is found`() {
        assertEquals(5_000_000L, moments.near(5_000_000, reachUs = 0))
        assertEquals(5_000_000L, moments.near(4_900_000, reachUs = 150_000))
        assertEquals("between two, the nearer", 5_200_000L, moments.near(5_110_000, reachUs = 150_000))
        assertEquals(10_000_000L, moments.near(10_100_000, reachUs = 150_000))
        assertEquals(0L, moments.near(-100_000, reachUs = 150_000))
        assertNull(moments.near(4_800_000, reachUs = 150_000))
        assertNull(SnapMoments(emptyList()).near(0, reachUs = 1_000_000))
    }

    @Test
    fun `something moved in time snaps by the end that's nearer to a moment`() {
        fun start(startUs: Long) = moments.startFor(startUs, lengthUs = 2_000_000, reachUs = 150_000)
        assertEquals("its start", 5_000_000L, start(4_950_000))
        assertEquals("its end", 8_000_000L, start(8_100_000))
        assertEquals("nothing near", 6_000_000L, start(6_000_000))
        // 3 s long, from 7.05 s its end is 0.05 s past the moment at 10 s, and its start 0.1 s past one at 6.95 s.
        val both = SnapMoments(listOf(6_950_000L, 10_000_000L))
        assertEquals(7_000_000L, both.startFor(7_050_000, lengthUs = 3_000_000, reachUs = 150_000))
    }

    @Test
    fun `the moment an end is on is told`() {
        assertEquals(5_000_000L, moments.touching(5_000_000, 6_000_000))
        assertEquals(10_000_000L, moments.touching(9_000_000, 10_000_000))
        assertNull(moments.touching(1_000_000, 2_000_000))
    }

    @Test
    fun `a bar snaps to cuts, the playhead and what else is there, but not to itself`() {
        val clips = listOf(Clip.video("a", "content://a", 10_000_000), Clip.video("b", "content://b", 5_000_000))
        val geometry = TimelineGeometry(clips, pxPerUs = 100f / 1_000_000, viewWidthPx = 1000f)
        val bars = listOf(
            OverlayBar("t", 1_000_000, 4_000_000, lane = 0, label = "GO", color = Color.Blue),
            OverlayBar("s", 6_000_000, 7_000_000, lane = 0, label = "PB", color = Color.Red),
        )
        val voices = listOf(VoiceBar("v", "Voice 1", 12_000_000, 20_000_000))
        val found = SnapMoments.of(geometry, bars, voices, playheadUs = 2_500_000, draggedId = "t")
        val expected = listOf(0L, 2_500_000L, 6_000_000L, 7_000_000L, 10_000_000L, 12_000_000L, 15_000_000L)
        // The voice-over ends past the video: nothing can go there.
        assertEquals(expected, (0L..20_000_000L step 500_000L).filter { found.near(it, reachUs = 0) != null })
    }
}
