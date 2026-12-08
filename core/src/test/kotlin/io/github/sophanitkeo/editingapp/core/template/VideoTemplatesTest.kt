package io.github.sophanitkeo.editingapp.core.template

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.model.AspectRatio
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.BadgeOverlay
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.FilterId
import io.github.sophanitkeo.editingapp.core.model.FitMode
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.MediaKind
import io.github.sophanitkeo.editingapp.core.model.RaceClockOverlay
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.StatType
import io.github.sophanitkeo.editingapp.core.model.StatsLayout
import io.github.sophanitkeo.editingapp.core.model.StatsOverlay
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.Transition
import io.github.sophanitkeo.editingapp.core.model.TransitionType
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.music.LibrarySong
import io.github.sophanitkeo.editingapp.core.music.MusicLibrary
import io.github.sophanitkeo.editingapp.core.music.SongMood
import io.github.sophanitkeo.editingapp.core.sports.SportDefaults
import io.github.sophanitkeo.editingapp.core.timeline.TimelineMath
import io.github.sophanitkeo.editingapp.core.timeline.durationUs
import java.time.LocalDateTime
import java.time.Month
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VideoTemplatesTest {

    private val zone: ZoneId = ZoneId.of("Asia/Phnom_Penh")
    private val now = at(2026, 12, 8)

    private val words = object : TemplateWording {
        override val yearSubtitle = "My year in sport"
        override fun month(month: Int) = Month.of(month).name
        override fun nextYear(year: Int) = "See you in $year"
        override val raceDay = "Race day"
        override val eventName = "City 10K"
        override fun date(epochMs: Long) = "Day $epochMs"
        override val personalBest = "New personal best"
    }

    private fun at(year: Int, month: Int, day: Int, hour: Int = 9, second: Int = 0): Long =
        LocalDateTime.of(year, month, day, hour, 0, second).atZone(zone).toInstant().toEpochMilli()

    private fun video(name: String, seconds: Double, takenAt: Long? = null, fps: Float = 30f) = TemplateMedia(
        uri = "content://media/$name",
        kind = MediaKind.VIDEO,
        durationUs = (seconds * SEC).roundToLong(),
        info = MediaInfo(width = 1920, height = 1080, frameRate = fps, hasAudio = true),
        takenAtEpochMs = takenAt,
    )

    private fun photo(name: String, takenAt: Long? = null) = TemplateMedia(
        uri = "content://media/$name",
        kind = MediaKind.IMAGE,
        durationUs = 0,
        info = MediaInfo(width = 4000, height = 3000),
        takenAtEpochMs = takenAt,
    )

    private fun build(
        template: VideoTemplate,
        media: List<TemplateMedia>,
        song: LibrarySong = VideoTemplates.defaultSong(template),
        sport: Sport = Sport.RUNNING,
    ): VideoProject {
        var next = 0
        return VideoTemplates.build(template, media, song, sport, words, zone, "p1", "Recap", now) { "id${next++}" }
    }

    /** Where each clip starts, and where the last one ends. */
    private fun cuts(project: VideoProject): List<Long> = TimelineMath.startTimesUs(project.clips).toList() + project.durationUs

    private fun assertOnBeat(song: LibrarySong, us: Long, what: String) {
        val beats = us / song.beatUs
        val off = abs(us - (Math.round(beats) * song.beatUs))
        assertTrue(off <= 2.0, "$what at $us us is ${"%.1f".format(off)} us off the beat")
    }

    private inline fun <reified T> VideoProject.overlaysOf(): List<T> = overlays.filterIsInstance<T>()

    private fun VideoProject.texts(): List<TextOverlay> = overlaysOf<TextOverlay>()

    private val someFootage = listOf(
        video("a", 8.0, at(2026, 1, 4)),
        photo("b", at(2026, 1, 20)),
        video("c", 5.0, at(2026, 3, 2)),
        video("d", 12.0, at(2026, 6, 15)),
        photo("e", at(2026, 6, 30)),
        video("f", 9.0, at(2026, 11, 1)),
    )

    @Test
    fun `year in review plays the footage oldest first, undated files last in picked order`() {
        val media = listOf(
            video("march", 6.0, at(2026, 3, 1)),
            photo("undated1"),
            photo("january", at(2026, 1, 1)),
            video("undated2", 6.0),
            photo("february", at(2026, 2, 1)),
        )
        val project = build(VideoTemplate.YEAR_IN_REVIEW, media)
        assertEquals(
            listOf("january", "february", "march", "undated1", "undated2").map { "content://media/$it" },
            project.clips.map { it.uri },
        )
    }

    @Test
    fun `every cut of every template lands on a beat of every song, and videos end on a bar`() {
        for (template in VideoTemplate.entries) {
            for (song in MusicLibrary.songs) {
                val project = build(template, someFootage, song)
                val cuts = cuts(project)
                val songStart = project.music!!.startOffsetUs
                cuts.forEach { cut -> assertOnBeat(song, songStart + cut - song.firstBeatUs, "$template/${song.id} cut") }
                val endBeat = Math.round((songStart - song.firstBeatUs + project.durationUs) / song.beatUs)
                if (template != VideoTemplate.PERSONAL_BEST) {
                    assertEquals(0L, Math.round(project.durationUs / song.beatUs) % song.beatsPerBar, "$template/${song.id} ends on a bar")
                } else {
                    assertEquals(0L, endBeat % song.beatsPerBar, "${song.id}: the finish ends on a bar of the song")
                }
            }
        }
    }

    @Test
    fun `year in review titles the year, the first month and each new one, and the next year`() {
        val project = build(VideoTemplate.YEAR_IN_REVIEW, someFootage)
        val cuts = cuts(project)
        val texts = project.texts().associateBy { it.text }
        assertEquals(0L to cuts[1], texts.getValue("2026").let { it.startUs to it.endUs })
        assertEquals(0L to cuts[1], texts.getValue("My year in sport").let { it.startUs to it.endUs })
        // The photo after the title is from January too: its month still shows, as the first after the title.
        val months = project.texts().filter { it.text in Month.entries.map(Month::name) }.map { it.text to it.startUs }
        assertEquals(
            listOf("JANUARY" to cuts[1], "MARCH" to cuts[2], "JUNE" to cuts[3], "NOVEMBER" to cuts[5]),
            months,
        )
        val outro = texts.getValue("See you in 2027")
        assertEquals(cuts[5] to cuts[6], outro.startUs to outro.endUs)
    }

    @Test
    fun `templates mark their big moments with a transition on the beat of the cut`() {
        val flash = Transition(TransitionType.FLASH, 400_000)
        // A flash into each new month, and a fade into the last words, where November's flash would have been.
        val year = build(VideoTemplate.YEAR_IN_REVIEW, someFootage)
        assertEquals(listOf(flash, flash, flash, null, Transition(TransitionType.FADE, SEC), null), year.clips.map { it.transition })
        // Into the finish.
        val race = build(VideoTemplate.RACE_DAY, someFootage)
        assertEquals(listOf(null, null, null, null, Transition(TransitionType.ZOOM, 500_000), null), race.clips.map { it.transition })
        val best = build(VideoTemplate.PERSONAL_BEST, someFootage)
        assertEquals(listOf(null, null, null, null, flash, null), best.clips.map { it.transition })
        // A single shot has no cuts.
        assertNull(build(VideoTemplate.YEAR_IN_REVIEW, someFootage.take(1)).clips.single().transition)
    }

    @Test
    fun `year in review is about the year most of the footage is from`() {
        val media = listOf(photo("a", at(2025, 12, 30)), photo("b", at(2026, 1, 2)), photo("c", at(2026, 2, 2)))
        assertTrue(build(VideoTemplate.YEAR_IN_REVIEW, media).texts().any { it.text == "2026" })
        // With no dates at all, it's this year's.
        assertTrue(build(VideoTemplate.YEAR_IN_REVIEW, listOf(photo("x"), photo("y"))).texts().any { it.text == "2026" })
    }

    @Test
    fun `shots get about two seconds in a year in review, opening and closing ones two bars`() {
        val song = MusicLibrary.GOLDEN_DAYS
        val project = build(VideoTemplate.YEAR_IN_REVIEW, someFootage, song)
        val beats = project.clips.map { Math.round(TimelineMath.durationUs(it) / song.beatUs).toInt() }
        // 112 BPM: four beats are 2.14 s, two bars 4.3 s.
        assertEquals(listOf(8, 4, 4, 4, 4, 8), beats)
    }

    @Test
    fun `the last shot plays longer, shorter or slower so the video ends on a bar`() {
        val song = MusicLibrary.ELEVATE // 174 BPM: shots of six beats, so 8 + 6 + 8 ends two beats into a bar.
        fun last(item: TemplateMedia) =
            build(VideoTemplate.YEAR_IN_REVIEW, listOf(photo("a", at(2026, 1, 1)), photo("b", at(2026, 1, 2)), item), song).clips.last()
        fun beats(clip: Clip) = Math.round(TimelineMath.durationUs(clip) / song.beatUs).toInt()
        assertEquals(10, beats(last(photo("c", at(2026, 1, 3)))))
        // A 3 s video holds eight beats, not ten: it gets six.
        val short = last(video("c", 3.0, at(2026, 1, 3)))
        assertEquals(6 to 1f, beats(short) to short.speed)
        // Half a second holds one beat, and 8 + 6 + 1 is three into a bar: it plays slower to fill two.
        val shorter = last(video("c", 0.5, at(2026, 1, 3)))
        assertEquals(2, beats(shorter))
        assertEquals(0.5f / (2 * 0.3448276f), shorter.speed, 0.001f)
    }

    @Test
    fun `a short finish still lasts whole bars, slower if it has to`() {
        val song = MusicLibrary.GOLDEN_DAYS // A bar is 2.14 s.
        fun finish(seconds: Double) = build(
            VideoTemplate.PERSONAL_BEST,
            listOf(photo("a", at(2026, 4, 1)), video("finish", seconds, at(2026, 4, 2))),
            song,
        ).clips.last()
        // 4 s holds seven beats: one bar of them, from the end.
        val four = finish(4.0)
        assertEquals(4L, Math.round(TimelineMath.durationUs(four) / song.beatUs))
        assertEquals(1f, four.speed)
        assertEquals(4 * SEC, four.trimEndUs)
        // 1.5 s holds two: all of it, slowed down to fill a bar.
        val short = finish(1.5)
        assertEquals(4L, Math.round(TimelineMath.durationUs(short) / song.beatUs))
        assertEquals(1.5f / (4 * 0.5357143f), short.speed, 0.001f)
        assertEquals(1_500_000.0, (short.trimEndUs - short.trimStartUs).toDouble(), 2.0)
    }

    @Test
    fun `a video too short for its share gets fewer beats, one shorter than a beat plays slower, a blip is left out`() {
        val song = MusicLibrary.GOLDEN_DAYS // A beat is 0.536 s.
        val media = listOf(
            photo("first", at(2026, 1, 1)),
            video("short", 1.2, at(2026, 1, 2)),
            video("shorter", 0.4, at(2026, 1, 3)),
            video("blip", 0.05, at(2026, 1, 4)),
            photo("last", at(2026, 1, 5)),
        )
        val project = build(VideoTemplate.YEAR_IN_REVIEW, media, song)
        assertEquals(listOf("first", "short", "shorter", "last").map { "content://media/$it" }, project.clips.map { it.uri })
        val short = project.clips[1]
        assertEquals(2L, Math.round(TimelineMath.durationUs(short) / song.beatUs))
        assertEquals(1f, short.speed)
        val shorter = project.clips[2]
        assertEquals(0.4f / 0.5357143f, shorter.speed, 0.001f)
        assertEquals(400_000.0, (shorter.trimEndUs - shorter.trimStartUs).toDouble(), 2.0)
        assertEquals(song.beatUs, TimelineMath.durationUs(shorter).toDouble(), 3.0)
    }

    @Test
    fun `a long video plays its middle, a photo shows for its whole share`() {
        val project = build(VideoTemplate.YEAR_IN_REVIEW, someFootage)
        val d = project.clips[3] // 12 s video, four beats of it.
        val length = d.trimEndUs - d.trimStartUs
        assertTrue(abs((12 * SEC - d.trimEndUs) - d.trimStartUs) <= 1, "${d.trimStartUs} to ${d.trimEndUs} isn't the middle")
        assertEquals(4 * MusicLibrary.GOLDEN_DAYS.beatUs, length.toDouble(), 2.0)
        val e = project.clips[4]
        assertEquals(MediaKind.IMAGE, e.kind)
        assertEquals(4 * MusicLibrary.GOLDEN_DAYS.beatUs, TimelineMath.durationUs(e).toDouble(), 2.0)
    }

    @Test
    fun `the song starts at its beginning for a year in review and on its first drop for a race`() {
        assertEquals(0L, build(VideoTemplate.YEAR_IN_REVIEW, someFootage).music!!.startOffsetUs)
        assertEquals(30 * SEC, build(VideoTemplate.RACE_DAY, someFootage, MusicLibrary.VICTORY_LAP).music!!.startOffsetUs)
        assertEquals(0L, build(VideoTemplate.RACE_DAY, someFootage, MusicLibrary.BRAVERY_RUN).music!!.startOffsetUs)
    }

    @Test
    fun `race day names the race and its day, runs the clock from the first video, and ends on the finish`() {
        val start = at(2026, 10, 4, 7)
        val media = listOf(
            video("start", 20.0, start),
            video("halfway", 30.0, start + 1_800_000),
            photo("cheer", start + 2_400_000),
            video("finish", 15.0, start + 3_000_000),
        )
        val project = build(VideoTemplate.RACE_DAY, media)
        val cuts = cuts(project)
        val texts = project.texts().map { it.text to (it.startUs to it.endUs) }
        assertEquals(
            listOf("City 10K" to (0L to cuts[1]), "Race day" to (0L to cuts[1]), "Day $start" to (0L to cuts[1])),
            texts,
        )
        val clock = project.overlaysOf<RaceClockOverlay>().single()
        assertEquals(cuts[1] to cuts[3], clock.startUs to clock.endUs)
        assertEquals(start, clock.clock.gunTimeEpochMs)
        val finish = project.overlaysOf<BadgeOverlay>().single()
        assertEquals(Badge.FINISH, finish.badge)
        assertEquals(cuts[3] to cuts[4], finish.startUs to finish.endUs)
        val stats = project.overlaysOf<StatsOverlay>().single()
        assertEquals(SportDefaults.statFields(Sport.RUNNING), stats.fields)
        assertEquals("City 10K", stats.title)
        assertEquals(cuts[3] to cuts[4], stats.startUs to stats.endUs)
        // The race opens on its start and finishes on its finish.
        assertEquals(0L, project.clips.first().trimStartUs)
        assertEquals(15 * SEC, project.clips.last().trimEndUs)
    }

    @Test
    fun `race day has no clock when no video says when it was filmed`() {
        val project = build(VideoTemplate.RACE_DAY, listOf(video("a", 10.0), photo("b", at(2026, 5, 5)), video("c", 10.0)))
        assertTrue(project.overlaysOf<RaceClockOverlay>().isEmpty())
    }

    @Test
    fun `a personal best's finish lands on the song's drop, with the PB badge and the time`() {
        val song = MusicLibrary.ELEVATE
        val media = listOf(video("warmup", 10.0, at(2026, 4, 1)), video("lap", 10.0, at(2026, 4, 2)), video("finish", 10.0, at(2026, 4, 3)))
        val project = build(VideoTemplate.PERSONAL_BEST, media, song)
        val cuts = cuts(project)
        val finishStart = cuts[2]
        assertEquals(song.dropsUs.first().toDouble(), (project.music!!.startOffsetUs + finishStart).toDouble(), 2.0)
        val pb = project.overlaysOf<BadgeOverlay>().single()
        assertEquals(Badge.PB, pb.badge)
        assertEquals(finishStart to cuts[3], pb.startUs to pb.endUs)
        val time = project.overlaysOf<StatsOverlay>().single()
        assertEquals(StatsLayout.BIG_NUMBER, time.layout)
        assertEquals(listOf(StatType.TIME), time.fields.map { it.stat })
        assertEquals("New personal best", time.title)
        // The finish is the end of its video, where the line is crossed.
        assertEquals(10 * SEC, project.clips.last().trimEndUs)
    }

    @Test
    fun `a build-up too long for the first drop lands on the next one, and with none left the finish still starts on a bar`() {
        val song = MusicLibrary.VICTORY_LAP // Drops at bars 16 and 48: beats 64 and 192.
        val buildUp = (1..20).map { video("clip$it", 10.0, at(2026, 4, 1, 9, it)) }
        val project = build(VideoTemplate.PERSONAL_BEST, buildUp + video("finish", 10.0, at(2026, 4, 2)), song)
        val finishStart = cuts(project)[project.clips.lastIndex]
        assertEquals(song.dropsUs[1].toDouble(), (project.music!!.startOffsetUs + finishStart).toDouble(), 2.0)
        assertEquals(64 - 40, VideoTemplates.finishOnDropBeat(song, 40))
        assertEquals(0, VideoTemplates.finishOnDropBeat(song, 500))
        assertEquals(3, VideoTemplates.finishOnDropBeat(song, 501))
        // Bravery Run has no drops.
        assertEquals(0, VideoTemplates.finishOnDropBeat(MusicLibrary.BRAVERY_RUN, 40))
        assertEquals(2, VideoTemplates.finishOnDropBeat(MusicLibrary.BRAVERY_RUN, 10))
    }

    @Test
    fun `a slow-motion finish plays at half speed`() {
        val song = MusicLibrary.ELEVATE
        val project = build(VideoTemplate.PERSONAL_BEST, listOf(photo("a", at(2026, 4, 1)), video("finish", 6.0, at(2026, 4, 2), fps = 240f)), song)
        val finish = project.clips.last()
        assertEquals(0.5f, finish.speed)
        assertEquals(6 * SEC, finish.trimEndUs)
        assertEquals(16 * song.beatUs, TimelineMath.durationUs(finish).toDouble(), 3.0)
    }

    @Test
    fun `a single photo or video still makes a whole video`() {
        for (template in VideoTemplate.entries) {
            val project = build(template, listOf(video("only", 30.0, at(2026, 2, 2))))
            assertEquals(1, project.clips.size, "$template")
            assertTrue(project.overlays.isNotEmpty(), "$template")
            assertTrue(project.overlays.all { it.endUs <= project.durationUs && it.startUs < it.endUs }, "$template")
        }
    }

    @Test
    fun `templates are made for phones, with their look, their sound levels and the song fading out`() {
        for (template in VideoTemplate.entries) {
            val project = build(template, someFootage)
            assertEquals(AspectRatio.RATIO_9_16, project.canvas.aspect)
            assertEquals(FitMode.FILL, project.canvas.fit)
            assertTrue(project.clips.all { it.look.filter != FilterId.NONE }, "$template")
            assertTrue(project.clipAudioLevel < 0.5f)
            val music = project.music!!
            val song = VideoTemplates.defaultSong(template)
            assertEquals(song.uri, music.uri)
            assertEquals(song.title, music.title)
            assertEquals(song.durationUs, music.sourceDurationUs)
            assertTrue(music.loop)
            assertEquals(minOf(2 * SEC, song.barUs.roundToLong()), music.fadeOutUs)
            assertEquals("p1", project.id)
            assertEquals(now, project.createdAtEpochMs)
        }
    }

    @Test
    fun `templates take at most fifty photos and videos`() {
        val many = (1..60).map { photo("p$it", at(2026, 1, 1, 9, it % 60)) }
        assertEquals(VideoTemplates.MAX_ITEMS, build(VideoTemplate.YEAR_IN_REVIEW, many).clips.size)
    }

    @Test
    fun `a template's songs start with its own, then the others of its mood`() {
        for (template in VideoTemplate.entries) {
            val songs = VideoTemplates.songs(template)
            assertEquals(VideoTemplates.defaultSong(template), songs.first())
            assertEquals(MusicLibrary.songs.toSet(), songs.toSet())
            val mood: SongMood = songs.first().mood
            val sameMood = songs.indexOfLast { it.mood == mood }
            val otherMood = songs.indexOfFirst { it.mood != mood }
            assertTrue(otherMood == -1 || sameMood < otherMood, "$template: $songs")
        }
        assertTrue(VideoTemplates.suits(VideoTemplate.YEAR_IN_REVIEW, Sport.TENNIS))
        assertTrue(!VideoTemplates.suits(VideoTemplate.RACE_DAY, Sport.TENNIS))
    }
}
