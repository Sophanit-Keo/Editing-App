package io.github.sophanitkeo.editingapp.core.timeline

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.clipIds
import io.github.sophanitkeo.editingapp.core.image
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.FilterId
import io.github.sophanitkeo.editingapp.core.model.FrozenFrame
import io.github.sophanitkeo.editingapp.core.model.Look
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.MediaKind
import io.github.sophanitkeo.editingapp.core.model.MusicTrack
import io.github.sophanitkeo.editingapp.core.model.RaceClockConfig
import io.github.sophanitkeo.editingapp.core.model.RaceClockOverlay
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.photoLayer
import io.github.sophanitkeo.editingapp.core.project
import io.github.sophanitkeo.editingapp.core.video
import io.github.sophanitkeo.editingapp.core.videoLayer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class MissingMediaTest {
    private val race = "content://media/race"
    private val song = MusicTrack(uri = "content://media/song", sourceDurationUs = 120 * SEC)

    /** A 20 s race video split in two, a photo, and a song. */
    private val split = VideoEdits.splitAt(project(video("a", 20, uri = race), image("b")), 8 * SEC, newId = "a2")
        .copy(music = song)

    /** The race video picked again: a copy of the same footage, recorded at the same moment. */
    private fun raceAgain(seconds: Long = 20, uri: String = "content://media/race-copy") = Clip.video(
        id = "new",
        uri = uri,
        durationUs = seconds * SEC,
        media = MediaInfo(width = 1920, height = 1080, frameRate = 60f),
        recordedAtEpochMs = 1_700_000_000_000,
    )

    @Test
    fun `a project plays its clips' files and its song`() {
        assertEquals(setOf(race, "content://media/b", song.uri), MissingMedia.uris(split))
        assertEquals(listOf("a", "a2"), MissingMedia.clips(split, setOf(race)).map { it.id })
        assertEquals(emptyList(), MissingMedia.clips(split, emptySet()))
    }

    @Test
    fun `stand-ins keep every clip where it was, silent, and leave a missing song out`() {
        val looked = VideoEdits.setLook(VideoEdits.setBadge(split, "a2", Badge.PB), "a2", Look(filter = FilterId.VIVID))
        val standIn = MediaInfo(width = 90, height = 160)

        val shown = MissingMedia.withStandIns(looked, setOf(race, song.uri), "file:///cache/missing.png", standIn)

        assertEquals(looked.clipIds(), shown.clipIds())
        assertEquals(looked.durationUs, shown.durationUs)
        assertEquals(looked.clips.map(TimelineMath::durationUs), shown.clips.map(TimelineMath::durationUs))
        val (first, second, photo) = shown.clips
        listOf(first, second).forEach { clip ->
            assertEquals("file:///cache/missing.png", clip.uri)
            assertEquals(MediaKind.IMAGE, clip.kind)
            assertEquals(0f, clip.volume)
            assertEquals(standIn, clip.media)
            // Nothing of the clip's own shows on the stand-in.
            assertEquals(Look(), clip.look)
            assertEquals(null, clip.badge)
        }
        assertEquals(looked.clips[2], photo)
        assertEquals(null, shown.music)
    }

    @Test
    fun `with nothing missing, the project plays as it is`() {
        val info = MediaInfo(width = 90, height = 160)
        assertSame(split, MissingMedia.withStandIns(split, emptySet(), "file:///cache/missing.png", info))
        assertSame(split, MissingMedia.withStandIns(split, setOf("content://media/other"), "file:///cache/missing.png", info))
        // A missing song alone leaves the clips be.
        val quiet = MissingMedia.withStandIns(split, setOf(song.uri), "file:///cache/missing.png", info)
        assertEquals(split.clips, quiet.clips)
        assertEquals(null, quiet.music)
    }

    @Test
    fun `layers' files are played too, and a missing one is left out of the preview`() {
        val layered = split.copy(
            overlays = listOf(videoLayer(id = "pip"), TextOverlay("t", 0, SEC, text = "GO"), photoLayer(id = "pic")),
        )
        val pip = "content://media/pip"
        assertEquals(setOf(race, "content://media/b", song.uri, pip, "content://media/pic"), MissingMedia.uris(layered))
        assertEquals(listOf("pip"), MissingMedia.layers(layered, setOf(pip, race)).map { it.id })
        assertEquals(emptyList(), MissingMedia.layers(layered, emptySet()))

        val shown = MissingMedia.withStandIns(layered, setOf(pip), "file:///cache/missing.png", MediaInfo(90, 160))
        assertEquals(listOf("t", "pic"), shown.overlays.map { it.id })
        assertEquals(layered.clips, shown.clips)
        assertEquals(layered.music, shown.music)
    }

    @Test
    fun `relinking moves every part of the video to the new file and keeps the edits`() {
        val edited = VideoEdits.setSpeed(VideoEdits.trimClip(split, "a", 2 * SEC, 8 * SEC), "a2", 0.5f)

        val relinked = VideoEdits.relink(edited, race, raceAgain())

        val (first, second) = relinked.clips
        listOf(first, second).forEach { clip ->
            assertEquals("content://media/race-copy", clip.uri)
            assertEquals(20 * SEC, clip.sourceDurationUs)
            assertEquals(MediaInfo(width = 1920, height = 1080, frameRate = 60f), clip.media)
            assertEquals(1_700_000_000_000, clip.recordedAtEpochMs)
        }
        assertEquals(listOf("a", "a2", "b"), relinked.clipIds())
        assertEquals(2 * SEC to 8 * SEC, first.trimStartUs to first.trimEndUs)
        assertEquals(8 * SEC to 20 * SEC, second.trimStartUs to second.trimEndUs)
        assertEquals(0.5f, second.speed)
        assertEquals(edited.clips[2], relinked.clips[2])
        assertEquals(edited.durationUs, relinked.durationUs)
    }

    @Test
    fun `a shorter file keeps as much of each part as it has`() {
        val relinked = VideoEdits.relink(split, race, raceAgain(seconds = 12))

        val (first, second) = relinked.clips
        assertEquals(0L to 8 * SEC, first.trimStartUs to first.trimEndUs)
        assertEquals(8 * SEC to 12 * SEC, second.trimStartUs to second.trimEndUs)

        // A part wholly past the new end keeps its last moments.
        val shorter = VideoEdits.relink(split, race, raceAgain(seconds = 5))
        val cut = shorter.clips[1]
        assertEquals(5 * SEC, cut.trimEndUs)
        assertEquals(VideoEdits.MIN_CLIP_DURATION_US, TimelineMath.durationUs(cut))
    }

    @Test
    fun `overlays stay on a shorter video`() {
        val text = TextOverlay(id = "t", startUs = 20 * SEC, endUs = 23 * SEC, text = "FINISH")
        val withText = VideoEdits.addOverlay(split, text)

        val relinked = VideoEdits.relink(withText, race, raceAgain(seconds = 10))

        val moved = relinked.overlays.single()
        assertTrue(moved.endUs <= relinked.durationUs, "${moved.endUs} > ${relinked.durationUs}")
    }

    @Test
    fun `freeze frames and the race clock follow the file`() {
        val still = Clip.image(id = "f", uri = "file:///project/frames/f.jpg").copy(
            frozenFrom = FrozenFrame(uri = race, sourceUs = 4 * SEC),
        )
        val clock = RaceClockOverlay(
            id = "clock",
            startUs = 0,
            endUs = 10 * SEC,
            clock = RaceClockConfig(anchorsUs = mapOf(race to 125 * SEC, "content://media/b" to 7 * SEC)),
        )
        val project = VideoEdits.addOverlay(VideoEdits.addClips(split, listOf(still)), clock)

        val relinked = VideoEdits.relink(project, race, raceAgain())

        val frozen = relinked.clips.single { it.id == "f" }
        assertEquals("file:///project/frames/f.jpg", frozen.uri)
        assertEquals(FrozenFrame(uri = "content://media/race-copy", sourceUs = 4 * SEC), frozen.frozenFrom)
        val anchors = (relinked.overlays.single() as RaceClockOverlay).clock.anchorsUs
        assertEquals(mapOf("content://media/race-copy" to 125 * SEC, "content://media/b" to 7 * SEC), anchors)
    }

    @Test
    fun `a file the project already has keeps its own clock setting`() {
        val clock = RaceClockOverlay(
            id = "clock",
            startUs = 0,
            endUs = 10 * SEC,
            clock = RaceClockConfig(anchorsUs = mapOf(race to 125 * SEC, "content://media/b" to 7 * SEC)),
        )
        val project = VideoEdits.addOverlay(split, clock)
        val asVideoB = raceAgain(uri = "content://media/b")

        val relinked = VideoEdits.relink(project, race, asVideoB)

        assertEquals(mapOf("content://media/b" to 7 * SEC), (relinked.overlays.single() as RaceClockOverlay).clock.anchorsUs)
    }

    @Test
    fun `photos relink to photos, keeping how long they show`() {
        val photo = Clip.image(id = "new", uri = "content://media/b-copy", media = MediaInfo(width = 4000, height = 3000))
        val longer = VideoEdits.trimClip(split, "b", 0, 5 * SEC)

        val relinked = VideoEdits.relink(longer, "content://media/b", photo)

        val b = relinked.clips.single { it.id == "b" }
        assertEquals("content://media/b-copy", b.uri)
        assertEquals(5 * SEC, TimelineMath.durationUs(b))
        assertEquals(MediaInfo(width = 4000, height = 3000), b.media)
    }

    @Test
    fun `nothing changes for the wrong kind of file, the same file, or an empty video`() {
        val photo = Clip.image(id = "new", uri = "content://media/photo")
        assertSame(split, VideoEdits.relink(split, race, photo))
        assertSame(split, VideoEdits.relink(split, "content://media/b", raceAgain()))
        assertSame(split, VideoEdits.relink(split, race, raceAgain(uri = race)))
        assertSame(split, VideoEdits.relink(split, "content://media/unknown", raceAgain()))
        val empty = Clip(
            id = "new",
            uri = "content://media/empty",
            kind = MediaKind.VIDEO,
            sourceDurationUs = 0,
            trimStartUs = 0,
            trimEndUs = 1,
        )
        assertSame(split, VideoEdits.relink(split, race, empty))
    }
}
