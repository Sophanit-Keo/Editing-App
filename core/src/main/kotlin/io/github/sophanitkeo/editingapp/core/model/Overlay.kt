@file:OptIn(ExperimentalSerializationApi::class)

package io.github.sophanitkeo.editingapp.core.model

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Fonts bundled with the app (all under the SIL Open Font License), plus the system font. */
@Serializable
enum class FontId { BEBAS_NEUE, OSWALD, ANTON, TEKO, BARLOW_CONDENSED, SYSTEM }

@Serializable
enum class TextAlign { START, CENTER, END }

@Serializable
data class TextOutline(
    val color: Rgba = Rgba.BLACK,
    /** Stroke width as a fraction of the text size. */
    val widthFraction: Float = 0.08f,
)

@Serializable
data class TextBox(
    val color: Rgba = Rgba.BLACK.withAlpha(0xB3),
    /** Padding around the text as a fraction of the text size. */
    val paddingFraction: Float = 0.3f,
    /** Corner radius as a fraction of the text size. */
    val cornerFraction: Float = 0.2f,
)

@Serializable
data class TextStyle(
    val font: FontId = FontId.BEBAS_NEUE,
    /** Text size as a fraction of the canvas height, so it looks the same at every export resolution. */
    val sizeFraction: Float = 0.07f,
    val color: Rgba = Rgba.WHITE,
    /** The color the text fades into at its bottom, from [color] at its top; null for [color] all over. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val gradient: Rgba? = null,
    /** The color of the light around the text, as a neon sign's; null for none. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val glow: Rgba? = null,
    val outline: TextOutline? = null,
    val shadow: Boolean = true,
    val box: TextBox? = null,
    val align: TextAlign = TextAlign.CENTER,
    val allCaps: Boolean = false,
    /** Extra letter spacing in ems. */
    val letterSpacing: Float = 0f,
)

/**
 * Where an overlay sits on the canvas. Coordinates are normalized: (0, 0) is the top-left corner
 * and (1, 1) the bottom-right, so placement survives aspect-ratio and resolution changes.
 */
@Serializable
data class Transform(
    val centerX: Float = 0.5f,
    val centerY: Float = 0.5f,
    val scale: Float = 1f,
    val rotationDegrees: Float = 0f,
)

/** Icons available as stickers. */
@Serializable
enum class SportIcon { RUN, BIKE, TENNIS, TROPHY, MEDAL, TIMER, FLAG, FIRE }

/**
 * Something drawn on top of the video or photo. Video overlays are visible on the timeline from
 * [startUs] (inclusive) to [endUs] (exclusive). Photo overlays ignore timing.
 */
@Serializable
sealed interface OverlayItem {
    val id: String
    val startUs: Long
    val endUs: Long
    val transform: Transform

    /**
     * How it moves and fades while it shows on a video. Its keyframes, if any, place it instead of [transform].
     * Photos don't use it.
     */
    val motion: Motion

    fun isVisibleAt(timelineUs: Long): Boolean = timelineUs in startUs until endUs

    /** The same overlay showing from [startUs] to [endUs]; its keyframes follow as [Motion.retimed] says. */
    fun withTiming(startUs: Long, endUs: Long): OverlayItem

    fun withTransform(transform: Transform): OverlayItem

    fun withMotion(motion: Motion): OverlayItem
}

@Serializable
@SerialName("text")
data class TextOverlay(
    override val id: String,
    override val startUs: Long,
    override val endUs: Long,
    override val transform: Transform = Transform(),
    val text: String,
    val style: TextStyle = TextStyle(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val motion: Motion = Motion.NONE,
) : OverlayItem {
    override fun withTiming(startUs: Long, endUs: Long) =
        copy(startUs = startUs, endUs = endUs, motion = motion.retimed(this.startUs, this.endUs, startUs, endUs))
    override fun withTransform(transform: Transform) = copy(transform = transform)
    override fun withMotion(motion: Motion) = copy(motion = motion)
}

@Serializable
@SerialName("badge")
data class BadgeOverlay(
    override val id: String,
    override val startUs: Long,
    override val endUs: Long,
    override val transform: Transform = Transform(centerX = 0.82f, centerY = 0.12f),
    val badge: Badge,
    val color: Rgba = Rgba.VOLT,
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val motion: Motion = Motion.NONE,
) : OverlayItem {
    override fun withTiming(startUs: Long, endUs: Long) =
        copy(startUs = startUs, endUs = endUs, motion = motion.retimed(this.startUs, this.endUs, startUs, endUs))
    override fun withTransform(transform: Transform) = copy(transform = transform)
    override fun withMotion(motion: Motion) = copy(motion = motion)
}

@Serializable
@SerialName("sticker")
data class StickerOverlay(
    override val id: String,
    override val startUs: Long,
    override val endUs: Long,
    override val transform: Transform = Transform(),
    val icon: SportIcon,
    val color: Rgba = Rgba.WHITE,
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val motion: Motion = Motion.NONE,
) : OverlayItem {
    override fun withTiming(startUs: Long, endUs: Long) =
        copy(startUs = startUs, endUs = endUs, motion = motion.retimed(this.startUs, this.endUs, startUs, endUs))
    override fun withTransform(transform: Transform) = copy(transform = transform)
    override fun withMotion(motion: Motion) = copy(motion = motion)
}

/**
 * A TV-style scoreboard. On a video, its score changes come from the project's score events; on a photo, it shows
 * the [result] typed in for it.
 */
@Serializable
@SerialName("scoreboard")
data class ScoreboardOverlay(
    override val id: String,
    override val startUs: Long,
    override val endUs: Long,
    override val transform: Transform = Transform(centerX = 0.25f, centerY = 0.08f),
    val config: ScoreboardConfig = ScoreboardConfig(),
    /** The final score, typed in by hand: photos have no footage to record points on. Unused on videos. */
    val result: MatchResult? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val motion: Motion = Motion.NONE,
) : OverlayItem {
    override fun withTiming(startUs: Long, endUs: Long) =
        copy(startUs = startUs, endUs = endUs, motion = motion.retimed(this.startUs, this.endUs, startUs, endUs))
    override fun withTransform(transform: Transform) = copy(transform = transform)
    override fun withMotion(motion: Motion) = copy(motion = motion)
}

/**
 * A card or bar of activity stats such as distance, time and pace: the values typed in, or, with
 * [StatsSource.ACTIVITY], the linked watch activity's values at the moment on screen.
 */
@Serializable
@SerialName("stats")
data class StatsOverlay(
    override val id: String,
    override val startUs: Long,
    override val endUs: Long,
    override val transform: Transform = Transform(centerX = 0.5f, centerY = 0.86f),
    val fields: List<StatField>,
    val layout: StatsLayout = StatsLayout.BAR,
    val units: UnitSystem = UnitSystem.METRIC,
    val accent: Rgba = Rgba.VOLT,
    val title: String? = null,
    val source: StatsSource = StatsSource.TYPED,
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val motion: Motion = Motion.NONE,
) : OverlayItem {
    override fun withTiming(startUs: Long, endUs: Long) =
        copy(startUs = startUs, endUs = endUs, motion = motion.retimed(this.startUs, this.endUs, startUs, endUs))
    override fun withTransform(transform: Transform) = copy(transform = transform)
    override fun withMotion(motion: Motion) = copy(motion = motion)
}

/** A linked watch activity's route or elevation profile, with a dot where the athlete is at the moment shown. */
@Serializable
@SerialName("route")
data class RouteOverlay(
    override val id: String,
    override val startUs: Long,
    override val endUs: Long,
    override val transform: Transform = Transform(centerX = 0.8f, centerY = 0.2f),
    val style: RouteStyle = RouteStyle.MAP,
    val color: Rgba = Rgba.WHITE,
    val accent: Rgba = Rgba.VOLT,
    /** Marks where the athlete is and draws the way behind them in [accent]. */
    val showProgress: Boolean = true,
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val motion: Motion = Motion.NONE,
) : OverlayItem {
    override fun withTiming(startUs: Long, endUs: Long) =
        copy(startUs = startUs, endUs = endUs, motion = motion.retimed(this.startUs, this.endUs, startUs, endUs))
    override fun withTransform(transform: Transform) = copy(transform = transform)
    override fun withMotion(motion: Motion) = copy(motion = motion)
}

/**
 * A linked watch activity's route with its stats under it, as running apps share them: thin lines and text in one
 * color, with nothing behind them. The stats hold the activity's totals, filled in when the sticker is added.
 */
@Serializable
@SerialName("route_sticker")
data class RouteStickerOverlay(
    override val id: String,
    override val startUs: Long,
    override val endUs: Long,
    override val transform: Transform = Transform(centerX = 0.5f, centerY = 0.62f),
    /** At most [MAX_FIELDS], side by side under the route. */
    val fields: List<StatField>,
    val units: UnitSystem = UnitSystem.METRIC,
    val color: Rgba = Rgba.WHITE,
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val motion: Motion = Motion.NONE,
) : OverlayItem {
    override fun withTiming(startUs: Long, endUs: Long) =
        copy(startUs = startUs, endUs = endUs, motion = motion.retimed(this.startUs, this.endUs, startUs, endUs))
    override fun withTransform(transform: Transform) = copy(transform = transform)
    override fun withMotion(motion: Motion) = copy(motion = motion)

    companion object {
        /** More would make the sticker wider than it's tall: three or four is what fits under a route. */
        const val MAX_FIELDS: Int = 4
    }
}

/**
 * Another photo on the photo, as a layer: cropped, framed or cut out around the person in it, and as see-through as
 * wanted. At scale 1 its long edge is half the canvas's short edge, border included.
 */
@Serializable
@SerialName("image")
data class ImageOverlay(
    override val id: String,
    override val startUs: Long,
    override val endUs: Long,
    override val transform: Transform = Transform(),
    /** The photo, as the photo picker gave it. Never changed. */
    val sourceUri: String,
    /** Its size upright, as its camera's orientation tag turns it. */
    val sourceWidth: Int,
    val sourceHeight: Int,
    /** The part of the upright photo shown. */
    val crop: CropSpec = CropSpec(),
    /** Only the person in the photo, found on the phone, without the background. */
    val cutOut: Boolean = false,
    /**
     * Where the person is in the upright photo, found when the photo was cut out: a cut-out shows only this part of
     * its crop, so its frame fits the person.
     */
    val personBounds: NormalizedRect? = null,
    /** The frame's shape. A cut-out person has their own. */
    val shape: ImageShape = ImageShape.RECTANGLE,
    /**
     * A border around the photo, or an outline around a cut-out person, as a share of the shown photo's short edge:
     * 0 for none, up to [MAX_BORDER].
     */
    val border: Float = 0f,
    val borderColor: Rgba = Rgba.WHITE,
    /** A soft shadow under it, so it stands off the photo. */
    val shadow: Boolean = false,
    /** From 0, invisible, to 1, solid. */
    val opacity: Float = 1f,
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val motion: Motion = Motion.NONE,
) : OverlayItem {
    override fun withTiming(startUs: Long, endUs: Long) =
        copy(startUs = startUs, endUs = endUs, motion = motion.retimed(this.startUs, this.endUs, startUs, endUs))
    override fun withTransform(transform: Transform) = copy(transform = transform)
    override fun withMotion(motion: Motion) = copy(motion = motion)

    companion object {
        /** The widest border: about a twelfth of the photo's short edge, like a print's white margin. */
        const val MAX_BORDER: Float = 0.08f
    }
}

/**
 * A video or photo over the main video, picture-in-picture. It moves, turns, fades and animates like any overlay, and
 * is shaped and bordered like a photo layer. A video plays its file from [trimStartUs] for as long as it shows, with
 * its sound at [volume]. A photo shows for as long as it's on.
 *
 * At scale 1, its long edge, border included, is half the canvas's short edge (see `render.MediaLayers`). It goes on
 * videos only: other photos on a photo are [ImageOverlay]s.
 */
@Serializable
@SerialName("media")
data class MediaOverlay(
    override val id: String,
    override val startUs: Long,
    override val endUs: Long,
    override val transform: Transform = Transform(),
    val uri: String,
    val kind: MediaKind,
    /** Facts about the file: its size, how it's turned upright, and whether it has sound. */
    val media: MediaInfo,
    /** The video's full length. 0 for a photo. */
    val sourceDurationUs: Long = 0,
    /** Where in the video it starts playing. 0 for a photo. */
    val trimStartUs: Long = 0,
    /** The volume of its sound, from 0, muted, to 1. */
    val volume: Float = 1f,
    /** Its frame's shape. A circle shows the middle square of the picture. */
    val shape: ImageShape = ImageShape.RECTANGLE,
    /** A border around it, as a share of the picture's short edge: 0 for none, up to [ImageOverlay.MAX_BORDER]. */
    val border: Float = 0f,
    val borderColor: Rgba = Rgba.WHITE,
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val motion: Motion = Motion.NONE,
) : OverlayItem {
    val isVideo: Boolean get() = kind == MediaKind.VIDEO

    /** Whether it's a moving picture, an animated GIF, which plays over and over for as long as it shows. */
    val isAnimated: Boolean get() = kind == MediaKind.IMAGE && media.animationUs > 0

    /** Whether its sound plays: a video with sound, not muted. */
    val hasSound: Boolean get() = isVideo && media.hasAudio && volume > 0f

    /** The longest it can show for: the rest of its video after [trimStartUs], or any length for a photo. */
    val maxLengthUs: Long get() = if (isVideo) (sourceDurationUs - trimStartUs).coerceAtLeast(0) else Long.MAX_VALUE

    /** The moment of its video that shows at [timelineUs]. */
    fun sourceUs(timelineUs: Long): Long = trimStartUs + (timelineUs - startUs)

    /**
     * Shows it from [startUs] to [endUs]. Moved as a whole, it plays the same footage. When its start is dragged, the
     * footage stays where it is in the video: it starts later in its file, or earlier. Its keyframes follow as
     * [Motion.retimed] says.
     */
    override fun withTiming(startUs: Long, endUs: Long): MediaOverlay {
        val startDragged = endUs == this.endUs && startUs != this.startUs
        val trim = if (isVideo && startDragged) (trimStartUs + startUs - this.startUs).coerceAtLeast(0) else trimStartUs
        return copy(
            startUs = startUs,
            endUs = endUs,
            trimStartUs = trim,
            motion = motion.retimed(this.startUs, this.endUs, startUs, endUs),
        )
    }

    override fun withTransform(transform: Transform) = copy(transform = transform)
    override fun withMotion(motion: Motion) = copy(motion = motion)
}

/** How a photo layer is framed. */
@Serializable
enum class ImageShape {
    /** Square corners. */
    RECTANGLE,

    /** Softly rounded corners. */
    ROUNDED,

    /** A circle, from the middle of the photo as cropped. */
    CIRCLE,
}

@Serializable
enum class RouteStyle {
    /** The route seen from above, north up. */
    MAP,

    /** Height along the way. */
    ELEVATION,
}

/** A running race clock that shows real race time, even during slow motion and freeze frames. */
@Serializable
@SerialName("race_clock")
data class RaceClockOverlay(
    override val id: String,
    override val startUs: Long,
    override val endUs: Long,
    override val transform: Transform = Transform(centerX = 0.8f, centerY = 0.08f),
    val clock: RaceClockConfig = RaceClockConfig(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val motion: Motion = Motion.NONE,
) : OverlayItem {
    override fun withTiming(startUs: Long, endUs: Long) =
        copy(startUs = startUs, endUs = endUs, motion = motion.retimed(this.startUs, this.endUs, startUs, endUs))
    override fun withTransform(transform: Transform) = copy(transform = transform)
    override fun withMotion(motion: Motion) = copy(motion = motion)
}

// ---- Scoreboard ---------------------------------------------------------------------------------

@Serializable
enum class Player {
    A, B;

    val opponent: Player get() = if (this == A) B else A
}

@Serializable
enum class ScoreboardKind {
    /** Tennis scoring: points, games and sets. */
    TENNIS,

    /** A plain counter per side, for any other sport. */
    POINTS,
}

/** How the deciding set of a tennis match is played. */
@Serializable
enum class FinalSetFormat {
    /** Like every other set: a 7-point tiebreak at 6-6. */
    TIEBREAK_7,

    /** A 10-point tiebreak at 6-6 (the Grand Slam format). */
    TIEBREAK_10,

    /** The deciding set is replaced by a single 10-point "match tiebreak". */
    MATCH_TIEBREAK,
}

@Serializable
data class TennisRules(
    /** 3 or 5. */
    val bestOf: Int = 3,
    /** "No-ad": at deuce, the next point wins the game. */
    val noAd: Boolean = false,
    val finalSet: FinalSetFormat = FinalSetFormat.TIEBREAK_7,
    val gamesPerSet: Int = 6,
) {
    init {
        require(bestOf % 2 == 1 && bestOf > 0) { "bestOf must be odd but was $bestOf" }
        require(gamesPerSet > 0) { "gamesPerSet must be > 0 but was $gamesPerSet" }
    }

    val setsToWin: Int get() = bestOf / 2 + 1
}

@Serializable
data class Competitor(val name: String, val color: Rgba)

@Serializable
data class ScoreboardConfig(
    val kind: ScoreboardKind = ScoreboardKind.TENNIS,
    val a: Competitor = Competitor("PLAYER A", Rgba.VOLT),
    val b: Competitor = Competitor("PLAYER B", Rgba.SIGNAL_ORANGE),
    val tennis: TennisRules = TennisRules(),
    val firstServer: Player = Player.A,
    /** Shown on [ScoreboardKind.POINTS] boards, for example "HEAT 2" or "FINAL". */
    val periodLabel: String = "",
)

/** A finished set as typed in: each side's games, and the loser's points if it went to a tiebreak, as in 7-6(5). */
@Serializable
data class SetResult(val gamesA: Int, val gamesB: Int, val tiebreakLoserPoints: Int? = null) {
    fun games(player: Player): Int = if (player == Player.A) gamesA else gamesB
}

/** A final score typed in by hand. */
@Serializable
data class MatchResult(
    /** Tennis: the sets, in the order they were played. */
    val sets: List<SetResult> = emptyList(),
    /** Points boards: each side's total. */
    val pointsA: Int = 0,
    val pointsB: Int = 0,
)

/** A moment inside a specific clip, so it moves with the footage when clips are trimmed or reordered. */
@Serializable
data class ClipTime(val clipId: String, val sourceUs: Long)

/** "Player X won a point here", recorded at a moment of the footage. */
@Serializable
data class ScoreEvent(
    val id: String,
    val scoreboardId: String,
    val at: ClipTime,
    val player: Player,
    /** Points added. 1 for tennis; any value (including negative corrections) for points boards. */
    val delta: Int = 1,
)

// ---- Stats --------------------------------------------------------------------------------------

@Serializable
enum class UnitSystem { METRIC, IMPERIAL }

@Serializable
enum class StatType {
    DISTANCE,
    TIME,
    PACE,
    SPEED,
    ELEVATION_GAIN,
    HEART_RATE,
    POWER,
    CADENCE,

    /** Free text, for example a race name or a placing. */
    CUSTOM,
}

/** Where a stats overlay's values come from. */
@Serializable
enum class StatsSource {
    /** The values typed in. */
    TYPED,

    /**
     * The project's linked watch activity, at the moment of the footage on screen: the distance so far, the pace
     * then, the heart rate then. Videos only; on a photo the activity's values are typed in for it.
     */
    ACTIVITY,
}

@Serializable
enum class StatsLayout {
    /** A row of stats along the bottom. */
    BAR,

    /** A compact stacked card. */
    CARD,

    /** One huge number with a small label. */
    BIG_NUMBER,
}

/**
 * One stat. [value] is stored in fixed base units and converted only for display:
 * meters, seconds, seconds per kilometer, meters per second, meters, bpm, watts, and per minute.
 */
@Serializable
data class StatField(
    val stat: StatType,
    val value: Double? = null,
    /** Overrides the default label (for example "AVG PACE"). */
    val label: String? = null,
    /** Text for [StatType.CUSTOM]. */
    val text: String? = null,
)

// ---- Race clock ---------------------------------------------------------------------------------

@Serializable
enum class ClockFormat {
    /** M:SS under an hour, H:MM:SS from an hour on. */
    AUTO,
    H_MM_SS,

    /** Total minutes, for example 83:45. */
    M_SS,

    /** Like [AUTO] with tenths of a second. */
    WITH_TENTHS,
}

@Serializable
data class RaceClockConfig(
    /** When the race started (gun time). Clip recording times are measured against it. */
    val gunTimeEpochMs: Long? = null,
    /**
     * Manual clock settings, keyed by media URI: the race time at the very start of that file.
     * These override the recording-time calculation.
     */
    val anchorsUs: Map<String, Long> = emptyMap(),
    val format: ClockFormat = ClockFormat.AUTO,
    val label: String? = null,
    val color: Rgba = Rgba.WHITE,
    val accent: Rgba = Rgba.VOLT,
)
