package io.github.sophanitkeo.editingapp.core.render

import io.github.sophanitkeo.editingapp.core.activity.ActivityStats
import io.github.sophanitkeo.editingapp.core.activity.ActivitySync
import io.github.sophanitkeo.editingapp.core.activity.ActivityTrack
import io.github.sophanitkeo.editingapp.core.activity.TrackPoint
import io.github.sophanitkeo.editingapp.core.activity.TrackShape
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.Motion
import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.model.Player
import io.github.sophanitkeo.editingapp.core.model.RaceClockOverlay
import io.github.sophanitkeo.editingapp.core.model.RouteOverlay
import io.github.sophanitkeo.editingapp.core.model.RouteStickerOverlay
import io.github.sophanitkeo.editingapp.core.model.RouteStyle
import io.github.sophanitkeo.editingapp.core.model.ScoreboardKind
import io.github.sophanitkeo.editingapp.core.model.ScoreboardOverlay
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.StatField
import io.github.sophanitkeo.editingapp.core.model.StatsOverlay
import io.github.sophanitkeo.editingapp.core.model.StatsSource
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.sports.RaceClock
import io.github.sophanitkeo.editingapp.core.sports.ScoreTimeline
import io.github.sophanitkeo.editingapp.core.sports.TennisScore
import io.github.sophanitkeo.editingapp.core.timeline.TimelineMath

/** What a scoreboard shows at one moment. */
sealed interface ScoreState {
    /**
     * A tennis score. A [result] is a final score typed in for a photo: it shows as a finished match even when its
     * sets don't add up to a win, with nothing in play.
     */
    data class Tennis(val score: TennisScore, val result: Boolean = false) : ScoreState {
        /** Whether the board shows a finished match: no games or points in play, no server. */
        val isFinished: Boolean get() = result || score.isMatchOver
    }

    data class Points(val a: Int, val b: Int) : ScoreState {
        fun of(player: Player): Int = if (player == Player.A) a else b
    }
}

/**
 * One overlay as it looks at one moment: the overlay, and the values in it that change over time. On a video, the
 * overlay's transform is where its keyframes put it then, the place to move it from; [pose] adds its animations.
 */
data class SceneItem(
    val overlay: OverlayItem,
    /** For scoreboards: the score at that moment. */
    val score: ScoreState? = null,
    /** For race clocks: the race time as shown, or null when the footage there has no known race time. */
    val clockText: String? = null,
    /** For stats from a watch activity: the fields with the activity's values at that moment. */
    val stats: List<StatField>? = null,
    /**
     * For routes: the line and where the athlete is on it, or null without an activity to draw. For route stickers:
     * the line as far as it's drawn, whole unless it's drawing itself in a replay.
     */
    val route: RouteFrame? = null,
    /** Where and how it's drawn at that moment, animations and all. */
    val pose: OverlayPose = OverlayPose(overlay.transform),
)

/** A route or elevation profile as it looks at one moment: the line, and where the athlete is on it. */
data class RouteFrame(
    val shape: TrackShape,
    /** Where the athlete is, or null when that isn't known. */
    val marker: TrackPoint? = null,
    /** How many of the shape's points are behind the athlete: that part of the line is done. */
    val reached: Int = 0,
) {
    companion object {
        /** [shape] whole, with no one on it: a route sticker's line. */
        fun whole(shape: TrackShape): RouteFrame = RouteFrame(shape, reached = shape.pointCount)

        /**
         * [track]'s line for [style], with the athlete's place at [epochMs] (held at the start just before it, at the
         * finish just after it); null when the activity has no such line.
         */
        fun of(track: ActivityTrack, style: RouteStyle, epochMs: Long?): RouteFrame? {
            val shape = when (style) {
                RouteStyle.MAP -> track.route
                RouteStyle.ELEVATION -> track.elevationProfile
            } ?: return null
            val held = epochMs?.let(track::heldWithin) ?: return RouteFrame(shape)
            val marker = when (style) {
                RouteStyle.MAP -> track.routeMarkerAt(held)
                RouteStyle.ELEVATION -> track.profileMarkerAt(held)
            }
            return RouteFrame(shape, marker, shape.reachedCount(held))
        }
    }
}

/**
 * Everything drawn over the video at one moment: the badge of the clip playing then, and the visible overlays,
 * bottom to top. Two moments with equal scenes look the same, so a scene can tell when a frame needs drawing again.
 */
data class OverlayScene(
    val items: List<SceneItem>,
    val clipBadge: Badge? = null,
    /** The project's sport, which picks some units (steps or pedal turns per minute). */
    val sport: Sport = Sport.OTHER,
) {
    val isEmpty: Boolean get() = items.isEmpty() && clipBadge == null

    companion object {
        val EMPTY: OverlayScene = OverlayScene(emptyList())
    }
}

/**
 * Works out the [OverlayScene] at any moment of a project's timeline. Scores are worked out once, here, so each
 * moment costs a quick lookup: an export asks for every frame. [track] is the project's linked watch activity, read
 * from its file, for stats and routes drawn from it. Safe to use from any thread.
 */
class OverlayTimeline(private val project: VideoProject, private val track: ActivityTrack? = null) {

    private val scoreTracks: Map<String, ScoreTrack> = project.overlays
        .filterIsInstance<ScoreboardOverlay>()
        .associate { it.id to ScoreTrack.of(project, it) }

    private val totalUs: Long = TimelineMath.totalDurationUs(project.clips)

    /** Whether anything is ever drawn over the video. */
    val hasContent: Boolean = project.overlays.isNotEmpty() || project.clips.any { it.badge != null }

    fun sceneAt(timelineUs: Long): OverlayScene {
        if (!hasContent) return OverlayScene.EMPTY
        val items = project.overlays.filter { it.isVisibleAt(timelineUs) }.map { itemAt(it, timelineUs) }
        return OverlayScene(items, clipBadgeAt(timelineUs), project.sport)
    }

    /** [overlay] as it looks at [timelineUs], whether or not it shows then, where its motion puts it then. */
    fun itemAt(overlay: OverlayItem, timelineUs: Long): SceneItem {
        val item = contentAt(overlay, timelineUs)
        if (overlay.motion == Motion.NONE) return item
        val keyed = OverlayMotion.keyedAt(overlay, timelineUs)
        return item.copy(
            overlay = overlay.withTransform(keyed.transform),
            pose = OverlayMotion.animate(overlay, timelineUs, keyed),
        )
    }

    private fun contentAt(overlay: OverlayItem, timelineUs: Long): SceneItem = when (overlay) {
        is ScoreboardOverlay -> SceneItem(overlay, score = scoreAt(overlay, timelineUs))
        is RaceClockOverlay -> SceneItem(overlay, clockText = clockTextAt(overlay, timelineUs))
        is StatsOverlay -> if (overlay.source == StatsSource.ACTIVITY) {
            SceneItem(overlay, stats = ActivityStats.liveFields(overlay.fields, track, activityMomentAt(timelineUs, STATS_STEP_MS)))
        } else {
            SceneItem(overlay)
        }
        is RouteOverlay -> SceneItem(overlay, route = routeAt(overlay, timelineUs))
        is RouteStickerOverlay -> SceneItem(overlay, route = track?.route?.let(RouteFrame::whole))
        else -> SceneItem(overlay)
    }

    /**
     * The linked activity's time of the footage at [timelineUs], in whole steps of [stepMs], so that moments a frame
     * apart look the same unless the values shown change.
     */
    fun activityMomentAt(timelineUs: Long, stepMs: Long = 1): Long? {
        val link = project.activity ?: return null
        val moment = ActivitySync.momentAt(project, link, timelineUs) ?: return null
        return Math.floorDiv(moment, stepMs) * stepMs
    }

    private fun routeAt(overlay: RouteOverlay, timelineUs: Long): RouteFrame? {
        val track = track ?: return null
        val moment = if (overlay.showProgress) activityMomentAt(timelineUs, ROUTE_STEP_MS) else null
        return RouteFrame.of(track, overlay.style, moment)
    }

    /** The score shown by [scoreboard] at [timelineUs]: every point recorded at or before then has been played. */
    fun scoreAt(scoreboard: ScoreboardOverlay, timelineUs: Long): ScoreState =
        (scoreTracks[scoreboard.id] ?: ScoreTrack.of(project, scoreboard)).scoreAt(timelineUs)

    private fun clockTextAt(clock: RaceClockOverlay, timelineUs: Long): String? =
        RaceClock.raceTimeUsAt(project, clock.clock, timelineUs)?.let { RaceClock.format(it, clock.clock.format) }

    private fun clipBadgeAt(timelineUs: Long): Badge? {
        if (timelineUs < 0 || timelineUs >= totalUs) return null
        return TimelineMath.locate(project.clips, timelineUs)?.clip?.badge
    }

    private companion object {
        /** Stats from an activity change once a second, as on the watch. */
        const val STATS_STEP_MS: Long = 1_000

        /** The dot on a route moves ten times a second: smooth, without drawing every frame anew. */
        const val ROUTE_STEP_MS: Long = 100
    }
}

/**
 * A scoreboard's score over time: [states] holds the score before the first point and after each point, and
 * [timesUs] when each point was won.
 */
private class ScoreTrack(private val timesUs: LongArray, private val states: List<ScoreState>) {

    fun scoreAt(timelineUs: Long): ScoreState {
        // The number of points won at or before timelineUs.
        var low = 0
        var high = timesUs.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (timesUs[mid] <= timelineUs) low = mid + 1 else high = mid
        }
        return states[low]
    }

    companion object {
        fun of(project: VideoProject, scoreboard: ScoreboardOverlay): ScoreTrack {
            val events = ScoreTimeline.timedEvents(project, scoreboard.id)
            val times = LongArray(events.size) { events[it].timelineUs }
            val states = ArrayList<ScoreState>(events.size + 1)
            when (scoreboard.config.kind) {
                ScoreboardKind.TENNIS -> {
                    var score = TennisScore.start(scoreboard.config.tennis, scoreboard.config.firstServer)
                    states += ScoreState.Tennis(score)
                    for (timed in events) {
                        repeat(timed.event.delta.coerceAtLeast(0)) { score = score.pointWonBy(timed.event.player) }
                        states += ScoreState.Tennis(score)
                    }
                }
                ScoreboardKind.POINTS -> {
                    var a = 0
                    var b = 0
                    states += ScoreState.Points(a, b)
                    for (timed in events) {
                        when (timed.event.player) {
                            Player.A -> a = (a + timed.event.delta).coerceAtLeast(0)
                            Player.B -> b = (b + timed.event.delta).coerceAtLeast(0)
                        }
                        states += ScoreState.Points(a, b)
                    }
                }
            }
            return ScoreTrack(times, states)
        }
    }
}
