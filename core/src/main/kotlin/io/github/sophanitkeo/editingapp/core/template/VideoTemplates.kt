package io.github.sophanitkeo.editingapp.core.template

import io.github.sophanitkeo.editingapp.core.model.AspectRatio
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.BadgeOverlay
import io.github.sophanitkeo.editingapp.core.model.CanvasSpec
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.FilterId
import io.github.sophanitkeo.editingapp.core.model.FitMode
import io.github.sophanitkeo.editingapp.core.model.FontId
import io.github.sophanitkeo.editingapp.core.model.Look
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.MediaKind
import io.github.sophanitkeo.editingapp.core.model.MusicTrack
import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.model.RaceClockConfig
import io.github.sophanitkeo.editingapp.core.model.RaceClockOverlay
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.StatField
import io.github.sophanitkeo.editingapp.core.model.StatType
import io.github.sophanitkeo.editingapp.core.model.StatsLayout
import io.github.sophanitkeo.editingapp.core.model.StatsOverlay
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.TextStyle
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.Transition
import io.github.sophanitkeo.editingapp.core.model.TransitionType
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.music.LibrarySong
import io.github.sophanitkeo.editingapp.core.music.MusicLibrary
import io.github.sophanitkeo.editingapp.core.music.SongMood
import io.github.sophanitkeo.editingapp.core.sports.SportDefaults
import io.github.sophanitkeo.editingapp.core.timeline.TimelineMath
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Ready-made highlight videos: footage cut to a song's beat, with titles and sports graphics. */
enum class VideoTemplate {
    /** The year's moments in date order, a title for each new month, and the year in big type. */
    YEAR_IN_REVIEW,

    /** The race from start to finish: its name and date, the race clock, a FINISH badge and the final stats. */
    RACE_DAY,

    /** A fast build-up to the finish, which lands on the song's drop with a PB badge and the time. */
    PERSONAL_BEST,
}

/** A picked photo or video, as a template sees it. */
data class TemplateMedia(
    val uri: String,
    val kind: MediaKind,
    /** Length of a video. 0 for photos. */
    val durationUs: Long,
    val info: MediaInfo = MediaInfo(),
    /** When it was filmed or taken, if the file says. */
    val takenAtEpochMs: Long? = null,
)

/** The words templates start with, in the app's language. People change them in the editor like any text. */
interface TemplateWording {
    /** Under the year: "My year in sport". */
    val yearSubtitle: String

    /** The name of [month], 1 to 12. */
    fun month(month: Int): String

    /** The last words of a year in review: "See you in 2027" for [year] 2027. */
    fun nextYear(year: Int): String

    /** Under a race's name: "Race day". */
    val raceDay: String

    /** A race's name to start with, for the sport: "City 10K". */
    val eventName: String

    /** The day of [epochMs], to show under a race's name. */
    fun date(epochMs: Long): String

    /** Over a personal best's time: "New personal best". */
    val personalBest: String
}

/**
 * Builds [VideoTemplate] projects. Every cut lands on a beat of the template's song: each photo or video gets a
 * whole number of beats, and the song starts on a beat. Videos shorter than their share get fewer beats, or play
 * slower to fill one, so the cuts after them stay on the beat.
 */
object VideoTemplates {

    /** The most photos and videos a template takes. */
    const val MAX_ITEMS: Int = 50

    /** Every template's songs, the one it's made for first, then the others of its mood. */
    fun songs(template: VideoTemplate): List<LibrarySong> {
        val first = defaultSong(template)
        val mood = first.mood
        return listOf(first) + MusicLibrary.songs.filter { it != first && it.mood == mood } +
            MusicLibrary.songs.filter { it != first && it.mood != mood }
    }

    fun defaultSong(template: VideoTemplate): LibrarySong = when (template) {
        VideoTemplate.YEAR_IN_REVIEW -> MusicLibrary.GOLDEN_DAYS
        VideoTemplate.RACE_DAY -> MusicLibrary.VICTORY_LAP
        VideoTemplate.PERSONAL_BEST -> MusicLibrary.ELEVATE
    }

    /** Sports the template suits, so Home can show the right ones first. */
    fun suits(template: VideoTemplate, sport: Sport): Boolean = when (template) {
        VideoTemplate.YEAR_IN_REVIEW -> true
        VideoTemplate.RACE_DAY, VideoTemplate.PERSONAL_BEST -> sport != Sport.TENNIS
    }

    /**
     * A new video project from [media], in the shape of [template], set to [song].
     *
     * @param zone the phone's time zone, for the months and years the footage was taken in.
     * @param newId makes the IDs of the project's clips and overlays.
     */
    fun build(
        template: VideoTemplate,
        media: List<TemplateMedia>,
        song: LibrarySong,
        sport: Sport,
        words: TemplateWording,
        zone: ZoneId,
        id: String,
        name: String,
        nowEpochMs: Long,
        units: UnitSystem = UnitSystem.METRIC,
        newId: () -> String,
    ): VideoProject {
        require(media.isNotEmpty()) { "A template needs at least one photo or video" }
        // Oldest first; files that don't say when they were taken keep their order, after the rest.
        val ordered = media.take(MAX_ITEMS).withIndex()
            .sortedWith(compareBy({ it.value.takenAtEpochMs == null }, { it.value.takenAtEpochMs ?: 0L }, { it.index }))
            .map { it.value }
        val grid = Grid(song)
        // A video too short to fill a beat even in slow motion can't keep the cuts on the beat: it's left out.
        val usable = ordered.filter { it.kind != MediaKind.VIDEO || it.durationUs >= grid.beatUs * MIN_SPEED }.ifEmpty { ordered }
        val plan = when (template) {
            VideoTemplate.YEAR_IN_REVIEW -> yearPlan(usable, grid)
            VideoTemplate.RACE_DAY -> racePlan(usable, grid)
            VideoTemplate.PERSONAL_BEST -> personalBestPlan(usable, grid)
        }
        val transitions = transitions(template, plan, zone)
        val clips = plan.clips(grid, look(template), newId).mapIndexed { i, clip -> clip.copy(transition = transitions[i]) }
        val cuts = TimelineMath.startTimesUs(clips).toList() + TimelineMath.totalDurationUs(clips)
        val overlays = when (template) {
            VideoTemplate.YEAR_IN_REVIEW -> yearOverlays(plan, cuts, words, zone, nowEpochMs, newId)
            VideoTemplate.RACE_DAY -> raceOverlays(plan, cuts, sport, units, words, newId)
            VideoTemplate.PERSONAL_BEST -> personalBestOverlays(plan, cuts, words, newId)
        }
        val startBeat = when (template) {
            VideoTemplate.YEAR_IN_REVIEW -> 0
            VideoTemplate.RACE_DAY -> song.dropBars.firstOrNull()?.let { it * song.beatsPerBar } ?: 0
            VideoTemplate.PERSONAL_BEST -> finishOnDropBeat(song, plan.slots.dropLast(1).sumOf { it.beats })
        }
        return VideoProject(
            id = id,
            name = name,
            createdAtEpochMs = nowEpochMs,
            updatedAtEpochMs = nowEpochMs,
            sport = sport,
            canvas = CanvasSpec(aspect = AspectRatio.RATIO_9_16, fit = FitMode.FILL),
            clips = clips,
            overlays = overlays,
            music = MusicTrack(
                uri = song.uri,
                title = song.title,
                sourceDurationUs = song.durationUs,
                startOffsetUs = song.beatStartUs(startBeat),
                volume = MUSIC_VOLUME,
                fadeInUs = 0,
                fadeOutUs = min(MAX_FADE_OUT_US, song.barUs.roundToLong()),
                loop = true,
            ),
            clipAudioLevel = when (template) {
                VideoTemplate.YEAR_IN_REVIEW -> 0.1f
                VideoTemplate.RACE_DAY -> 0.3f
                VideoTemplate.PERSONAL_BEST -> 0.25f
            },
        )
    }

    /**
     * The beat of [song] to start on so that a build-up [buildUpBeats] long ends on a drop: the first drop with room
     * for the whole build-up before it. With no such drop, the song starts in its first bar, where the build-up ends
     * on a bar line.
     */
    fun finishOnDropBeat(song: LibrarySong, buildUpBeats: Int): Int =
        song.dropBars.map { it * song.beatsPerBar }.firstOrNull { it >= buildUpBeats }?.minus(buildUpBeats)
            ?: ((song.beatsPerBar - buildUpBeats % song.beatsPerBar) % song.beatsPerBar)

    /**
     * The transitions of a template's clips, by the index of the clip each leads out of. They're kept for the
     * moments that matter, where they land on the beat of the cut: a flash into each new month and a fade into the
     * last words of a year in review, a zoom into a race's finish, a flash into a personal best on the song's drop.
     */
    private fun transitions(template: VideoTemplate, plan: Plan, zone: ZoneId): Map<Int, Transition> {
        val last = plan.slots.lastIndex
        if (last < 1) return emptyMap()
        return when (template) {
            VideoTemplate.YEAR_IN_REVIEW ->
                monthStarts(dates(plan, zone)).associate { it - 1 to Transition(TransitionType.FLASH, FLASH_US) } +
                    (last - 1 to Transition(TransitionType.FADE, OUTRO_FADE_US))
            VideoTemplate.RACE_DAY -> mapOf(last - 1 to Transition(TransitionType.ZOOM, ZOOM_US))
            VideoTemplate.PERSONAL_BEST -> mapOf(last - 1 to Transition(TransitionType.FLASH, FLASH_US))
        }
    }

    private fun look(template: VideoTemplate): Look = when (template) {
        VideoTemplate.YEAR_IN_REVIEW -> Look(FilterId.GOLDEN_HOUR, 0.6f)
        VideoTemplate.RACE_DAY -> Look(FilterId.FINISH_LINE, 0.7f)
        VideoTemplate.PERSONAL_BEST -> Look(FilterId.VIVID, 0.7f)
    }

    // ---- Plans ----------------------------------------------------------------------------------------------------

    private fun yearPlan(media: List<TemplateMedia>, grid: Grid): Plan {
        if (media.size == 1) return Plan(listOf(grid.slot(media[0], 4 * grid.beatsPerBar, Part.MIDDLE))).endingOnBar(grid)
        val slots = media.mapIndexed { i, item ->
            when (i) {
                0, media.lastIndex -> grid.slot(item, 2 * grid.beatsPerBar, Part.MIDDLE)
                else -> grid.slot(item, grid.beatsNear(YEAR_SHOT_US), Part.MIDDLE)
            }
        }
        return Plan(slots).endingOnBar(grid)
    }

    private fun racePlan(media: List<TemplateMedia>, grid: Grid): Plan {
        if (media.size == 1) return Plan(listOf(grid.slot(media[0], 4 * grid.beatsPerBar, Part.MIDDLE))).endingOnBar(grid)
        val slots = media.mapIndexed { i, item ->
            when {
                i == 0 || i == media.lastIndex -> grid.slot(item, 2 * grid.beatsPerBar, if (i == 0) Part.START else Part.END)
                item.kind == MediaKind.VIDEO -> grid.slot(item, grid.beatsNear(RACE_SHOT_US), Part.MIDDLE)
                else -> grid.slot(item, grid.beatsNear(PHOTO_SHOT_US), Part.MIDDLE)
            }
        }
        return Plan(slots).endingOnBar(grid)
    }

    private fun personalBestPlan(media: List<TemplateMedia>, grid: Grid): Plan {
        val finish = media.last()
        // A finish filmed in slow motion plays at half speed. It starts on a bar line, and ends on one.
        val speed = if (finish.kind == MediaKind.VIDEO && finish.info.frameRate >= SLOW_MOTION_FPS) 0.5f else 1f
        val finishSlot = grid.endingOnBar(grid.slot(finish, 4 * grid.beatsPerBar, Part.END, speed), beatsBefore = 0)
        if (media.size == 1) return Plan(listOf(finishSlot))
        val buildUp = media.dropLast(1).mapIndexed { i, item ->
            if (i == 0) grid.slot(item, 2 * grid.beatsPerBar, Part.MIDDLE) else grid.slot(item, grid.beatsNear(BUILD_UP_SHOT_US), Part.MIDDLE)
        }
        return Plan(buildUp + finishSlot)
    }

    // ---- Overlays -------------------------------------------------------------------------------------------------

    private fun yearOverlays(
        plan: Plan,
        cuts: List<Long>,
        words: TemplateWording,
        zone: ZoneId,
        nowEpochMs: Long,
        newId: () -> String,
    ): List<OverlayItem> {
        val dates = dates(plan, zone)
        // The year most of the footage is from.
        val year = dates.filterNotNull().groupingBy { it.year }.eachCount().maxWithOrNull(compareBy({ it.value }, { it.key }))?.key
            ?: Instant.ofEpochMilli(nowEpochMs).atZone(zone).year
        val end = cuts.last()
        val titleEnd = if (plan.slots.size == 1) end / 2 else cuts[1]
        val result = mutableListOf<OverlayItem>(
            text(newId(), year.toString(), 0, titleEnd, Transform(0.5f, 0.42f), YEAR_STYLE),
            text(newId(), words.yearSubtitle, 0, titleEnd, Transform(0.5f, 0.52f), SUBTITLE_STYLE),
        )
        for (i in monthStarts(dates)) {
            val month = dates[i]?.monthValue ?: continue
            result += text(newId(), words.month(month), cuts[i], cuts[i + 1], Transform(0.5f, 0.13f), MONTH_STYLE)
        }
        val outroStart = if (plan.slots.size == 1) titleEnd else cuts[plan.slots.lastIndex]
        result += text(newId(), words.nextYear(year + 1), outroStart, end, Transform(0.5f, 0.5f), OUTRO_STYLE)
        return result
    }

    /** When each slot's photo or video was taken, where the file says. */
    private fun dates(plan: Plan, zone: ZoneId): List<ZonedDateTime?> =
        plan.slots.map { slot -> slot.media.takenAtEpochMs?.let { Instant.ofEpochMilli(it).atZone(zone) } }

    /** The slots that get a month's title: each that starts a new month, from the first after the year's title. */
    private fun monthStarts(dates: List<ZonedDateTime?>): List<Int> = (1 until dates.size).filter { i ->
        val date = dates[i]
        val previous = dates[i - 1]
        date != null && (i == 1 || previous == null || previous.year != date.year || previous.monthValue != date.monthValue)
    }

    private fun raceOverlays(
        plan: Plan,
        cuts: List<Long>,
        sport: Sport,
        units: UnitSystem,
        words: TemplateWording,
        newId: () -> String,
    ): List<OverlayItem> {
        val end = cuts.last()
        val single = plan.slots.size == 1
        val titleEnd = if (single) end / 2 else cuts[1]
        val finishStart = if (single) titleEnd else cuts[plan.slots.lastIndex]
        val result = mutableListOf<OverlayItem>(
            text(newId(), words.eventName, 0, titleEnd, Transform(0.5f, 0.42f), EVENT_STYLE),
            text(newId(), words.raceDay, 0, titleEnd, Transform(0.5f, 0.5f), SUBTITLE_STYLE),
        )
        plan.slots.firstNotNullOfOrNull { it.media.takenAtEpochMs }?.let { day ->
            result += text(newId(), words.date(day), 0, titleEnd, Transform(0.5f, 0.55f), DATE_STYLE)
        }
        // The clock counts from when the first video was filmed, as if the race started then.
        val gun = plan.slots.filter { it.media.kind == MediaKind.VIDEO }.mapNotNull { it.media.takenAtEpochMs }.minOrNull()
        if (gun != null && finishStart > titleEnd) {
            result += RaceClockOverlay(
                id = newId(),
                startUs = titleEnd,
                endUs = finishStart,
                clock = RaceClockConfig(gunTimeEpochMs = gun),
            )
        }
        result += BadgeOverlay(
            id = newId(),
            startUs = finishStart,
            endUs = end,
            transform = Transform(0.5f, 0.2f, scale = 1.6f),
            badge = Badge.FINISH,
        )
        result += StatsOverlay(
            id = newId(),
            startUs = finishStart,
            endUs = end,
            transform = Transform(0.5f, 0.8f),
            fields = SportDefaults.statFields(sport),
            layout = StatsLayout.BAR,
            units = units,
            title = words.eventName,
        )
        return result
    }

    private fun personalBestOverlays(plan: Plan, cuts: List<Long>, words: TemplateWording, newId: () -> String): List<OverlayItem> {
        val end = cuts.last()
        val finishStart = cuts[plan.slots.lastIndex]
        val result = mutableListOf<OverlayItem>()
        if (plan.slots.size > 1) {
            result += text(newId(), words.eventName, 0, cuts[1], Transform(0.5f, 0.42f), EVENT_STYLE)
            plan.slots.first().media.takenAtEpochMs?.let { day ->
                result += text(newId(), words.date(day), 0, cuts[1], Transform(0.5f, 0.5f), DATE_STYLE)
            }
        }
        result += BadgeOverlay(
            id = newId(),
            startUs = finishStart,
            endUs = end,
            transform = Transform(0.5f, 0.2f, scale = 1.8f),
            badge = Badge.PB,
        )
        result += StatsOverlay(
            id = newId(),
            startUs = finishStart,
            endUs = end,
            transform = Transform(0.5f, 0.76f),
            fields = listOf(StatField(StatType.TIME)),
            layout = StatsLayout.BIG_NUMBER,
            title = words.personalBest,
        )
        return result
    }

    private fun text(id: String, text: String, startUs: Long, endUs: Long, transform: Transform, style: TextStyle) =
        TextOverlay(id = id, startUs = startUs, endUs = max(endUs, startUs + 1), transform = transform, text = text, style = style)

    // ---- Beat math ------------------------------------------------------------------------------------------------

    /** Which part of a video plays when only some of it fits. */
    private enum class Part { START, MIDDLE, END }

    /** A photo or video's place in a template: how many beats it lasts, and how it plays them. */
    private data class Slot(val media: TemplateMedia, val beats: Int, val speed: Float, val part: Part)

    private class Plan(val slots: List<Slot>) {
        /**
         * The slots as clips, each lasting from its first beat to the next slot's, counted from the start: rounding
         * to whole microseconds never adds up along the video.
         */
        fun clips(grid: Grid, look: Look, newId: () -> String): List<Clip> {
            var beat = 0
            return slots.map { slot ->
                val lengthUs = grid.us(beat + slot.beats) - grid.us(beat)
                beat += slot.beats
                grid.clip(newId(), slot, lengthUs, look)
            }
        }

        /** This plan with its last slot fitted to end on a bar line. */
        fun endingOnBar(grid: Grid): Plan {
            val before = slots.dropLast(1)
            return Plan(before + grid.endingOnBar(slots.last(), beatsBefore = before.sumOf { it.beats }))
        }
    }

    /** A song's beats, as timeline positions from the start of a video that starts on one of them. */
    private class Grid(song: LibrarySong) {
        val beatUs: Double = song.beatUs
        val beatsPerBar: Int = song.beatsPerBar

        fun us(beat: Int): Long = (beat * beatUs).roundToLong()

        /** The even number of beats closest to [targetUs], and at least two. */
        fun beatsNear(targetUs: Long): Int = max(MIN_BEATS, (targetUs / beatUs / 2).roundToInt() * 2)

        /**
         * [media] given [wanted] beats at [speed], or fewer when a video is too short: a whole number of beats it
         * can fill, kept even when it can be. A video shorter than a beat plays slower to fill one.
         */
        fun slot(media: TemplateMedia, wanted: Int, part: Part, speed: Float = 1f): Slot {
            if (media.kind != MediaKind.VIDEO) return Slot(media, wanted, 1f, part)
            val fits = floor(media.durationUs / speed / beatUs).toInt()
            return when {
                fits >= wanted -> Slot(media, wanted, speed, part)
                fits >= MIN_BEATS -> Slot(media, fits - fits % 2, speed, part)
                fits >= 1 -> Slot(media, fits, speed, part)
                // Shorter than a beat: slow it down to fill one, as far as speeds go.
                else -> Slot(media, 1, max(MIN_SPEED, (media.durationUs / beatUs).toFloat()), part)
            }
        }

        /**
         * [last], after [beatsBefore] beats, made to end on a bar line: longer when its video has enough to show,
         * else shorter, else played slower. Photos always fit.
         */
        fun endingOnBar(last: Slot, beatsBefore: Int): Slot {
            val over = (beatsBefore + last.beats) % beatsPerBar
            if (over == 0) return last
            val longer = last.beats + beatsPerBar - over
            return slot(last.media, longer, last.part, last.speed).takeIf { it.beats == longer }
                ?: last.copy(beats = last.beats - over).takeIf { it.beats >= MIN_BEATS }
                ?: slowed(last, longer)
                ?: last
        }

        /** [slot] played slow enough to last [beats], or null when that's slower than speeds go. */
        private fun slowed(slot: Slot, beats: Int): Slot? {
            val speed = (slot.media.durationUs / (beats * beatUs)).toFloat()
            return if (speed >= MIN_SPEED) slot.copy(beats = beats, speed = speed) else null
        }

        /** A clip that plays [slot]'s part of its video for [lengthUs], or shows its photo for that long. */
        fun clip(id: String, slot: Slot, lengthUs: Long, look: Look): Clip {
            val media = slot.media
            if (media.kind != MediaKind.VIDEO) {
                return Clip.image(id, media.uri, displayDurationUs = lengthUs, media = media.info)
                    .copy(look = look, recordedAtEpochMs = media.takenAtEpochMs)
            }
            val source = min(media.durationUs, (lengthUs * slot.speed.toDouble()).roundToLong()).coerceAtLeast(1)
            val start = when (slot.part) {
                Part.START -> 0L
                Part.MIDDLE -> (media.durationUs - source) / 2
                Part.END -> media.durationUs - source
            }.coerceAtLeast(0)
            return Clip.video(id, media.uri, media.durationUs, media.info, media.takenAtEpochMs)
                .copy(trimStartUs = start, trimEndUs = start + source, speed = slot.speed, look = look)
        }
    }

    private const val MIN_BEATS = 2
    private const val MIN_SPEED = 0.25f
    private const val SLOW_MOTION_FPS = 100f
    private const val MUSIC_VOLUME = 0.9f
    private const val MAX_FADE_OUT_US = 2_000_000L
    private const val FLASH_US = 400_000L
    private const val ZOOM_US = 500_000L
    private const val OUTRO_FADE_US = 1_000_000L

    /** How long, about, each photo or video plays in a year in review, a race and a build-up. */
    private const val YEAR_SHOT_US = 2_000_000L
    private const val RACE_SHOT_US = 3_000_000L
    private const val PHOTO_SHOT_US = 2_000_000L
    private const val BUILD_UP_SHOT_US = 1_500_000L

    private val YEAR_STYLE = TextStyle(font = FontId.ANTON, sizeFraction = 0.16f, allCaps = true, letterSpacing = 0.02f)
    private val EVENT_STYLE = TextStyle(font = FontId.ANTON, sizeFraction = 0.08f, allCaps = true, letterSpacing = 0.02f)
    private val SUBTITLE_STYLE = TextStyle(
        font = FontId.BARLOW_CONDENSED,
        sizeFraction = 0.034f,
        color = Rgba.VOLT,
        allCaps = true,
        letterSpacing = 0.16f,
    )
    private val DATE_STYLE = TextStyle(font = FontId.BARLOW_CONDENSED, sizeFraction = 0.026f, allCaps = true, letterSpacing = 0.1f)
    private val MONTH_STYLE = TextStyle(font = FontId.BEBAS_NEUE, sizeFraction = 0.06f, allCaps = true, letterSpacing = 0.08f)
    private val OUTRO_STYLE = TextStyle(font = FontId.ANTON, sizeFraction = 0.06f, allCaps = true, letterSpacing = 0.02f)
}
