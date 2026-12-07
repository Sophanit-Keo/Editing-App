package io.github.sophanitkeo.editingapp.core.timeline

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.clipIds
import io.github.sophanitkeo.editingapp.core.image
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.ClipTime
import io.github.sophanitkeo.editingapp.core.model.FilterId
import io.github.sophanitkeo.editingapp.core.model.FrozenFrame
import io.github.sophanitkeo.editingapp.core.model.Look
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.MediaKind
import io.github.sophanitkeo.editingapp.core.model.Player
import io.github.sophanitkeo.editingapp.core.model.ScoreboardOverlay
import io.github.sophanitkeo.editingapp.core.project
import io.github.sophanitkeo.editingapp.core.sports.ScoreTimeline
import io.github.sophanitkeo.editingapp.core.video
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class InstantReplayTest {
    private val a = video("a", 10)
    private val b = video("b", 5)

    @Test
    fun `replay re-inserts the last seconds in slow motion`() {
        val p = VideoEdits.insertReplay(project(a, b), 6 * SEC, replayId = "r", splitId = "a2")
        assertEquals(listOf("a", "r", "a2", "b"), p.clipIds())
        val replay = p.clips[1]
        assertEquals(3 * SEC, replay.trimStartUs)
        assertEquals(6 * SEC, replay.trimEndUs)
        assertEquals(VideoEdits.DEFAULT_REPLAY_SPEED, replay.speed)
        assertEquals(Badge.REPLAY, replay.badge)
        assertEquals(0f, replay.volume)
        assertEquals(6 * SEC, TimelineMath.durationUs(replay))
        assertEquals(6 * SEC, p.clips[0].trimEndUs)
        assertEquals(6 * SEC, p.clips[2].trimStartUs)
        // 6 s of a, the 6 s replay, the last 4 s of a, then b.
        assertEquals(21 * SEC, p.durationUs)
    }

    @Test
    fun `replay at the end of a clip goes before the next clip without a split`() {
        val p = VideoEdits.insertReplay(
            project(a, b),
            10 * SEC,
            replayId = "r",
            splitId = "unused",
            lengthUs = 2 * SEC,
            speed = 0.25f,
            muteAudio = false,
        )
        assertEquals(listOf("a", "r", "b"), p.clipIds())
        val replay = p.clips[1]
        assertEquals(8 * SEC, replay.trimStartUs)
        assertEquals(10 * SEC, replay.trimEndUs)
        assertEquals(0.25f, replay.speed)
        assertEquals(1f, replay.volume)
        assertEquals(8 * SEC, TimelineMath.durationUs(replay))
    }

    @Test
    fun `replay near the start uses the footage there is`() {
        val p = VideoEdits.insertReplay(project(a), SEC, replayId = "r", splitId = "a2")
        val replay = p.clips.single { it.id == "r" }
        assertEquals(0L, replay.trimStartUs)
        assertEquals(SEC, replay.trimEndUs)
    }

    @Test
    fun `no replay without video before the playhead`() {
        val p = project(a, image("i"))
        assertSame(p, VideoEdits.insertReplay(p, 0, "r", "s"))
        assertSame(p, VideoEdits.insertReplay(p, 50_000, "r", "s"))
        // 12 s is on the image.
        assertSame(p, VideoEdits.insertReplay(p, 12 * SEC, "r", "s"))
        val empty = project()
        assertSame(empty, VideoEdits.insertReplay(empty, SEC, "r", "s"))
    }

    @Test
    fun `points after the replayed moment move with the second half`() {
        val board = ScoreboardOverlay(id = "sb", startUs = 0, endUs = 10 * SEC)
        var p = project(a).copy(overlays = listOf(board))
        p = VideoEdits.addScoreEvent(p, "sb", 8 * SEC, Player.A, "e")
        p = VideoEdits.insertReplay(p, 6 * SEC, replayId = "r", splitId = "a2")
        assertEquals(ClipTime("a2", 8 * SEC), p.scoreEvents.single().at)
        // 6 s of a, the 6 s replay, then 2 s into a2.
        assertEquals(listOf(14 * SEC), ScoreTimeline.timedEvents(p, "sb").map { it.timelineUs })
    }
}

class FreezeFrameTest {
    private val a = video("a", 10, recordedAtEpochMs = 5_000).copy(
        look = Look(filter = FilterId.VIVID),
        media = MediaInfo(width = 1920, height = 1080, rotationDegrees = 90),
    )

    @Test
    fun `the frame to grab`() {
        val p = project(a, image("i"))
        assertEquals(FrozenFrame(a.uri, 4 * SEC, 5_000), VideoEdits.freezeFrameSource(p, 4 * SEC))
        assertNull(VideoEdits.freezeFrameSource(p, 11 * SEC))
        assertNull(VideoEdits.freezeFrameSource(project(), 0))
    }

    @Test
    fun `freeze frame splits the clip around a still`() {
        val p = VideoEdits.insertFreezeFrame(project(a), 4 * SEC, frameUri = "file:///frame.jpg", frameId = "f", splitId = "a2")
        assertEquals(listOf("a", "f", "a2"), p.clipIds())
        val frame = p.clips[1]
        assertEquals(MediaKind.IMAGE, frame.kind)
        assertEquals("file:///frame.jpg", frame.uri)
        assertEquals(VideoEdits.DEFAULT_FREEZE_DURATION_US, TimelineMath.durationUs(frame))
        assertEquals(FrozenFrame(a.uri, 4 * SEC, 5_000), frame.frozenFrom)
        assertEquals(a.look, frame.look)
        // The still is upright, so a portrait video recorded as rotated landscape gives a portrait frame.
        assertEquals(1080, frame.media.width)
        assertEquals(1920, frame.media.height)
        assertEquals(12 * SEC, p.durationUs)
    }

    @Test
    fun `freeze frame at a clip edge needs no split`() {
        val atStart = VideoEdits.insertFreezeFrame(project(a), 50_000, "f.jpg", "f", "a2")
        assertEquals(listOf("f", "a"), atStart.clipIds())
        val atEnd = VideoEdits.insertFreezeFrame(project(a), 9_950_000, "f.jpg", "f", "a2")
        assertEquals(listOf("a", "f"), atEnd.clipIds())
    }

    @Test
    fun `freeze frame length is limited and images are skipped`() {
        val long = VideoEdits.insertFreezeFrame(project(a), 4 * SEC, "f.jpg", "f", "a2", durationUs = 100 * SEC)
        assertEquals(VideoEdits.MAX_IMAGE_DURATION_US, long.clips[1].trimEndUs)
        val stills = project(image("i"))
        assertSame(stills, VideoEdits.insertFreezeFrame(stills, SEC, "f.jpg", "f", "x"))
    }
}
