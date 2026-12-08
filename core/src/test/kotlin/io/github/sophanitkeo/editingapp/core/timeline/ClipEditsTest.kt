package io.github.sophanitkeo.editingapp.core.timeline

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.clipIds
import io.github.sophanitkeo.editingapp.core.image
import io.github.sophanitkeo.editingapp.core.model.Adjustments
import io.github.sophanitkeo.editingapp.core.model.AspectRatio
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.CanvasSpec
import io.github.sophanitkeo.editingapp.core.model.ClipTime
import io.github.sophanitkeo.editingapp.core.model.FilterId
import io.github.sophanitkeo.editingapp.core.model.FitMode
import io.github.sophanitkeo.editingapp.core.model.Look
import io.github.sophanitkeo.editingapp.core.model.Player
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.ScoreboardOverlay
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.project
import io.github.sophanitkeo.editingapp.core.sports.ScoreTimeline
import io.github.sophanitkeo.editingapp.core.video
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ClipEditsTest {
    private val a = video("a", 10)
    private val b = video("b", 5)
    private val c = video("c", 2)

    @Test
    fun `add clips at the end, at an index, or clamped`() {
        val p = project(a)
        assertEquals(listOf("a", "b", "c"), VideoEdits.addClips(p, listOf(b, c)).clipIds())
        assertEquals(listOf("b", "a"), VideoEdits.addClips(p, listOf(b), index = 0).clipIds())
        assertEquals(listOf("a", "b"), VideoEdits.addClips(p, listOf(b), index = 99).clipIds())
        assertSame(p, VideoEdits.addClips(p, emptyList()))
    }

    @Test
    fun `removing a clip drops its points and keeps overlays inside the timeline`() {
        val board = ScoreboardOverlay(id = "sb", startUs = 0, endUs = 15 * SEC)
        val text = TextOverlay(id = "t", startUs = 12 * SEC, endUs = 14 * SEC, text = "PB!")
        var p = project(a, b).copy(overlays = listOf(board, text))
        p = VideoEdits.addScoreEvent(p, "sb", 2 * SEC, Player.A, "e1")
        p = VideoEdits.addScoreEvent(p, "sb", 12 * SEC, Player.B, "e2")

        val removed = VideoEdits.removeClip(p, "b")
        assertEquals(listOf("a"), removed.clipIds())
        assertEquals(listOf("e1"), removed.scoreEvents.map { it.id })
        // The 2 s text that ran from 12 to 14 s slides back to end at the new 10 s end.
        val movedText = removed.overlays.single { it.id == "t" }
        assertEquals(8 * SEC, movedText.startUs)
        assertEquals(10 * SEC, movedText.endUs)
        val shortenedBoard = removed.overlays.single { it.id == "sb" }
        assertEquals(0L, shortenedBoard.startUs)
        assertEquals(10 * SEC, shortenedBoard.endUs)
        assertSame(p, VideoEdits.removeClip(p, "missing"))
    }

    @Test
    fun `duplicating inserts a copy after the original without its points`() {
        val board = ScoreboardOverlay(id = "sb", startUs = 0, endUs = 15 * SEC)
        var p = project(a, b).copy(overlays = listOf(board))
        p = VideoEdits.addScoreEvent(p, "sb", 2 * SEC, Player.A, "e1")
        val duplicated = VideoEdits.duplicateClip(p, "a", "a2")
        assertEquals(listOf("a", "a2", "b"), duplicated.clipIds())
        assertEquals(a.copy(id = "a2"), duplicated.clips[1])
        assertEquals(1, duplicated.scoreEvents.size)
        assertSame(p, VideoEdits.duplicateClip(p, "missing", "x"))
    }

    @Test
    fun `move clips`() {
        val p = project(a, b, c)
        assertEquals(listOf("b", "c", "a"), VideoEdits.moveClip(p, 0, 2).clipIds())
        assertEquals(listOf("c", "a", "b"), VideoEdits.moveClip(p, 2, 0).clipIds())
        assertEquals(listOf("b", "c", "a"), VideoEdits.moveClip(p, 0, 99).clipIds())
        assertSame(p, VideoEdits.moveClip(p, 1, 1))
        assertSame(p, VideoEdits.moveClip(p, 5, 0))
    }

    @Test
    fun `trim a video within its source`() {
        val p = project(a)
        val trimmed = VideoEdits.trimClip(p, "a", 2 * SEC, 7 * SEC).clips.single()
        assertEquals(2 * SEC, trimmed.trimStartUs)
        assertEquals(7 * SEC, trimmed.trimEndUs)
        val clamped = VideoEdits.trimClip(p, "a", -SEC, 20 * SEC).clips.single()
        assertEquals(0L, clamped.trimStartUs)
        assertEquals(10 * SEC, clamped.trimEndUs)
        assertSame(p, VideoEdits.trimClip(p, "missing", 0, SEC))
    }

    @Test
    fun `trimming keeps a minimum length`() {
        val p = project(a)
        val tiny = VideoEdits.trimClip(p, "a", 9_950_000, 9_960_000).clips.single()
        assertEquals(9_900_000L, tiny.trimStartUs)
        assertEquals(10 * SEC, tiny.trimEndUs)
        // At double speed the clip needs twice as much source to last the minimum time.
        val fast = VideoEdits.setSpeed(p, "a", 2f)
        val fastTiny = VideoEdits.trimClip(fast, "a", 5 * SEC, 5 * SEC).clips.single()
        assertEquals(200_000L, fastTiny.sourceLengthUs)
        assertEquals(VideoEdits.MIN_CLIP_DURATION_US, TimelineMath.durationUs(fastTiny))
    }

    @Test
    fun `trimming an image sets how long it shows`() {
        val p = project(image("i", 3))
        assertEquals(5 * SEC, VideoEdits.trimClip(p, "i", 0, 5 * SEC).clips.single().trimEndUs)
        assertEquals(VideoEdits.MAX_IMAGE_DURATION_US, VideoEdits.trimClip(p, "i", 0, 120 * SEC).clips.single().trimEndUs)
        val shortest = VideoEdits.trimClip(p, "i", SEC, SEC + 50_000).clips.single()
        assertEquals(0L, shortest.trimStartUs)
        assertEquals(VideoEdits.MIN_CLIP_DURATION_US, shortest.trimEndUs)
    }

    @Test
    fun `split a video at the playhead`() {
        val p = project(a, b)
        assertTrue(VideoEdits.canSplitAt(p, 4 * SEC))
        val split = VideoEdits.splitAt(p, 4 * SEC, "a2")
        assertEquals(listOf("a", "a2", "b"), split.clipIds())
        assertEquals(0L, split.clips[0].trimStartUs)
        assertEquals(4 * SEC, split.clips[0].trimEndUs)
        assertEquals(4 * SEC, split.clips[1].trimStartUs)
        assertEquals(10 * SEC, split.clips[1].trimEndUs)
        assertEquals(p.durationUs, split.durationUs)
    }

    @Test
    fun `splitting a slow-motion clip maps the playhead to source time`() {
        val slow = video("s", 4).copy(speed = 0.5f)
        val split = VideoEdits.splitAt(project(slow), 2 * SEC, "s2")
        assertEquals(SEC, split.clips[0].trimEndUs)
        assertEquals(SEC, split.clips[1].trimStartUs)
        assertEquals(listOf(2 * SEC, 6 * SEC), split.clips.map { TimelineMath.durationUs(it) })
        assertTrue(split.clips.all { it.speed == 0.5f })
    }

    @Test
    fun `split an image`() {
        val split = VideoEdits.splitAt(project(image("i", 3)), SEC, "i2")
        assertEquals(listOf("i", "i2"), split.clipIds())
        assertEquals(listOf(SEC, 2 * SEC), split.clips.map { it.trimEndUs })
        assertTrue(split.clips.all { it.trimStartUs == 0L })
    }

    @Test
    fun `no split too close to a clip edge`() {
        val p = project(a, b)
        for (t in listOf(0L, 50_000L, 9_950_000L, 10 * SEC, 10 * SEC + 50_000, 15 * SEC)) {
            assertFalse(VideoEdits.canSplitAt(p, t), "at $t")
            assertSame(p, VideoEdits.splitAt(p, t, "x"), "at $t")
        }
        val empty = project()
        assertFalse(VideoEdits.canSplitAt(empty, 0))
        assertSame(empty, VideoEdits.splitAt(empty, 0, "x"))
    }

    @Test
    fun `points after the split move to the new clip`() {
        val board = ScoreboardOverlay(id = "sb", startUs = 0, endUs = 10 * SEC)
        var p = project(a).copy(overlays = listOf(board))
        p = VideoEdits.addScoreEvent(p, "sb", 2 * SEC, Player.A, "early")
        p = VideoEdits.addScoreEvent(p, "sb", 7 * SEC, Player.B, "late")
        val timesBefore = ScoreTimeline.timedEvents(p, "sb").map { it.timelineUs }

        val split = VideoEdits.splitAt(p, 5 * SEC, "a2")
        val events = split.scoreEvents.associateBy { it.id }
        assertEquals(ClipTime("a", 2 * SEC), events.getValue("early").at)
        assertEquals(ClipTime("a2", 7 * SEC), events.getValue("late").at)
        assertEquals(timesBefore, ScoreTimeline.timedEvents(split, "sb").map { it.timelineUs })
    }

    @Test
    fun `points in a split image are re-timed to the second part`() {
        val board = ScoreboardOverlay(id = "sb", startUs = 0, endUs = 3 * SEC)
        var p = project(image("i", 3)).copy(overlays = listOf(board))
        p = VideoEdits.addScoreEvent(p, "sb", 2 * SEC, Player.A, "e")
        val split = VideoEdits.splitAt(p, SEC, "i2")
        assertEquals(ClipTime("i2", SEC), split.scoreEvents.single().at)
        assertEquals(listOf(2 * SEC), ScoreTimeline.timedEvents(split, "sb").map { it.timelineUs })
    }

    @Test
    fun `speed is limited to the supported range`() {
        val p = project(a)
        val slow = VideoEdits.setSpeed(p, "a", 0.5f)
        assertEquals(0.5f, slow.clips.single().speed)
        assertEquals(20 * SEC, slow.durationUs)
        assertEquals(VideoEdits.MAX_SPEED, VideoEdits.setSpeed(p, "a", 10f).clips.single().speed)
        assertEquals(VideoEdits.MIN_SPEED, VideoEdits.setSpeed(p, "a", 0.01f).clips.single().speed)
        assertSame(p, VideoEdits.setSpeed(p, "a", 1f))
        assertSame(p, VideoEdits.setSpeed(p, "missing", 2f))
    }

    @Test
    fun `speeding up never makes a clip shorter than the minimum`() {
        val short = video("s", 1).copy(trimEndUs = 300_000)
        val sped = VideoEdits.setSpeed(project(short), "s", 4f).clips.single()
        assertEquals(3f, sped.speed)
        assertEquals(VideoEdits.MIN_CLIP_DURATION_US, TimelineMath.durationUs(sped))
    }

    @Test
    fun `images keep normal speed`() {
        val p = project(image("i"))
        assertSame(p, VideoEdits.setSpeed(p, "i", 2f))
    }

    @Test
    fun `speeding up pulls overlays back inside the timeline`() {
        val text = TextOverlay(id = "t", startUs = 8 * SEC, endUs = 9 * SEC, text = "GO")
        val fast = VideoEdits.setSpeed(project(a).copy(overlays = listOf(text)), "a", 2f)
        val moved = fast.overlays.single()
        assertEquals(4 * SEC, moved.startUs)
        assertEquals(5 * SEC, moved.endUs)
    }

    @Test
    fun `volume, look and badge`() {
        val p = project(a, b)
        assertEquals(1f, VideoEdits.setVolume(p, "a", 1.5f).clips[0].volume)
        assertEquals(0f, VideoEdits.setVolume(p, "a", -1f).clips[0].volume)
        assertSame(p, VideoEdits.setVolume(p, "missing", 0.5f))

        val vivid = Look(filter = FilterId.VIVID)
        val oneLook = VideoEdits.setLook(p, "b", vivid)
        assertEquals(vivid, oneLook.clips[1].look)
        assertEquals(Look(), oneLook.clips[0].look)
        assertTrue(VideoEdits.setLookForAll(p, vivid).clips.all { it.look == vivid })

        // Sliders can overshoot; looks are kept in range.
        val wild = Look(FilterId.MATTE, filterIntensity = 1.4f, adjustments = Adjustments(brightness = -2f, vignette = 1.5f))
        val kept = Look(FilterId.MATTE, filterIntensity = 1f, adjustments = Adjustments(brightness = -1f, vignette = 1f))
        assertEquals(kept, VideoEdits.setLook(p, "a", wild).clips[0].look)
        assertTrue(VideoEdits.setLookForAll(p, wild).clips.all { it.look == kept })

        val withBadge = VideoEdits.setBadge(p, "a", Badge.PB)
        assertEquals(Badge.PB, withBadge.clips[0].badge)
        assertNull(VideoEdits.setBadge(withBadge, "a", null).clips[0].badge)
    }

    @Test
    fun `the canvas changes in one step`() {
        val p = project(a, b)
        val square = CanvasSpec(AspectRatio.RATIO_1_1, FitMode.FIT, Rgba.WHITE)
        assertEquals(square, VideoEdits.setCanvas(p, square).canvas)
        assertEquals(p.clips, VideoEdits.setCanvas(p, square).clips)
    }
}
