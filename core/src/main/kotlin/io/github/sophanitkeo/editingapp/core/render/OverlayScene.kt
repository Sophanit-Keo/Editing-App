package io.github.sophanitkeo.editingapp.core.render

import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.model.Player
import io.github.sophanitkeo.editingapp.core.model.RaceClockOverlay
import io.github.sophanitkeo.editingapp.core.model.ScoreboardKind
import io.github.sophanitkeo.editingapp.core.model.ScoreboardOverlay
import io.github.sophanitkeo.editingapp.core.model.Sport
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

/** One overlay as it looks at one moment: the overlay, and the values in it that change over time. */
data class SceneItem(
    val overlay: OverlayItem,
    /** For scoreboards: the score at that moment. */
    val score: ScoreState? = null,
    /** For race clocks: the race time as shown, or null when the footage there has no known race time. */
    val clockText: String? = null,
)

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
 * moment costs a quick lookup: an export asks for every frame. Safe to use from any thread.
 */
class OverlayTimeline(private val project: VideoProject) {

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

    /** [overlay] as it looks at [timelineUs], whether or not it shows then. */
    fun itemAt(overlay: OverlayItem, timelineUs: Long): SceneItem = when (overlay) {
        is ScoreboardOverlay -> SceneItem(overlay, score = scoreAt(overlay, timelineUs))
        is RaceClockOverlay -> SceneItem(overlay, clockText = clockTextAt(overlay, timelineUs))
        else -> SceneItem(overlay)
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
