package io.github.sophanitkeo.editingapp.core.sports

import io.github.sophanitkeo.editingapp.core.model.Player
import io.github.sophanitkeo.editingapp.core.model.ScoreEvent
import io.github.sophanitkeo.editingapp.core.model.ScoreboardOverlay
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.timeline.TimelineMath

/**
 * Works out what a scoreboard shows at any moment of the timeline.
 *
 * Score events are anchored to moments in the footage (see [ScoreEvent.at]), so they follow their
 * clips through trims and reorders. A point whose moment was trimmed away still counts, at the
 * nearest edge of its clip.
 */
object ScoreTimeline {

    data class TimedScoreEvent(val timelineUs: Long, val event: ScoreEvent)

    /** The scoreboard's events in timeline order (ties keep the order they were recorded in). */
    fun timedEvents(project: VideoProject, scoreboardId: String): List<TimedScoreEvent> =
        project.scoreEvents.asSequence()
            .withIndex()
            .filter { it.value.scoreboardId == scoreboardId }
            .mapNotNull { (order, event) ->
                TimelineMath.toTimelineUs(project.clips, event.at.clipId, event.at.sourceUs)
                    ?.let { Triple(it, order, event) }
            }
            .sortedWith(compareBy({ it.first }, { it.second }))
            .map { TimedScoreEvent(it.first, it.third) }
            .toList()

    /** The latest point counted at [timelineUs]: the last one recorded at or before it, or null if there's none. */
    fun lastEventAt(project: VideoProject, scoreboardId: String, timelineUs: Long): ScoreEvent? =
        timedEvents(project, scoreboardId).lastOrNull { it.timelineUs <= timelineUs }?.event

    /** The tennis score shown at [timelineUs]: every point recorded at or before it has been played. */
    fun tennisScoreAt(project: VideoProject, scoreboard: ScoreboardOverlay, timelineUs: Long): TennisScore {
        var score = TennisScore.start(scoreboard.config.tennis, scoreboard.config.firstServer)
        for (timed in timedEvents(project, scoreboard.id)) {
            if (timed.timelineUs > timelineUs) break
            repeat(timed.event.delta.coerceAtLeast(0)) { score = score.pointWonBy(timed.event.player) }
        }
        return score
    }

    /** Points per side on a plain points board at [timelineUs]. Totals never drop below 0. */
    fun pointsAt(project: VideoProject, scoreboardId: String, timelineUs: Long): Map<Player, Int> {
        var a = 0
        var b = 0
        for (timed in timedEvents(project, scoreboardId)) {
            if (timed.timelineUs > timelineUs) break
            when (timed.event.player) {
                Player.A -> a = (a + timed.event.delta).coerceAtLeast(0)
                Player.B -> b = (b + timed.event.delta).coerceAtLeast(0)
            }
        }
        return mapOf(Player.A to a, Player.B to b)
    }
}
