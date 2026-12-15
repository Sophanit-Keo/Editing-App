package io.github.sophanitkeo.editingapp.core.timeline

import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.BadgeOverlay
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.MediaKind
import io.github.sophanitkeo.editingapp.core.model.MediaOverlay
import io.github.sophanitkeo.editingapp.core.model.RaceClockOverlay
import io.github.sophanitkeo.editingapp.core.model.RouteOverlay
import io.github.sophanitkeo.editingapp.core.model.RouteStyle
import io.github.sophanitkeo.editingapp.core.model.ScoreboardConfig
import io.github.sophanitkeo.editingapp.core.model.ScoreboardKind
import io.github.sophanitkeo.editingapp.core.model.ScoreboardOverlay
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.SportIcon
import io.github.sophanitkeo.editingapp.core.model.StatField
import io.github.sophanitkeo.editingapp.core.model.StatsOverlay
import io.github.sophanitkeo.editingapp.core.model.StatsSource
import io.github.sophanitkeo.editingapp.core.model.StickerOverlay
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.TextStyle
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.sports.SportDefaults
import kotlin.math.max
import kotlin.math.min

/** New overlays with sensible defaults for the project's sport and length. */
object OverlayFactory {

    /** A short text at the playhead. */
    fun text(id: String, project: VideoProject, playheadUs: Long, text: String, style: TextStyle = TextStyle()): TextOverlay {
        val (start, end) = VideoEdits.defaultTiming(project, playheadUs)
        return TextOverlay(id = id, startUs = start, endUs = end, text = text, style = style)
    }

    fun badge(id: String, project: VideoProject, playheadUs: Long, badge: Badge): BadgeOverlay {
        val (start, end) = VideoEdits.defaultTiming(project, playheadUs)
        return BadgeOverlay(id = id, startUs = start, endUs = end, badge = badge)
    }

    fun sticker(id: String, project: VideoProject, playheadUs: Long, icon: SportIcon): StickerOverlay {
        val (start, end) = VideoEdits.defaultTiming(project, playheadUs)
        return StickerOverlay(id = id, startUs = start, endUs = end, icon = icon)
    }

    /**
     * A picture-in-picture layer of the video or photo at [uri], in the middle of the frame from the playhead: a video
     * for as long as it lasts, or as much of it as fits the timeline; a photo for the usual time, and an animated GIF
     * for at least that, or once through if that's longer. [durationUs] is the video's length.
     */
    fun layer(
        id: String,
        project: VideoProject,
        playheadUs: Long,
        uri: String,
        kind: MediaKind,
        media: MediaInfo,
        durationUs: Long = 0,
    ): MediaOverlay {
        val isVideo = kind == MediaKind.VIDEO
        val length = if (isVideo) durationUs else max(VideoEdits.DEFAULT_OVERLAY_DURATION_US, media.animationUs)
        val (start, end) = VideoEdits.defaultTiming(project, playheadUs, length)
        return MediaOverlay(
            id = id,
            startUs = start,
            endUs = if (isVideo) min(end, start + durationUs).coerceAtLeast(start + 1) else end,
            uri = uri,
            kind = kind,
            media = media,
            sourceDurationUs = if (isVideo) durationUs else 0,
        )
    }

    /** A scoreboard for the whole video: tennis scoring for tennis, a points counter otherwise. */
    fun scoreboard(id: String, project: VideoProject): ScoreboardOverlay {
        val kind = if (project.sport == Sport.TENNIS) ScoreboardKind.TENNIS else ScoreboardKind.POINTS
        return ScoreboardOverlay(id = id, startUs = 0, endUs = fullLengthUs(project), config = ScoreboardConfig(kind = kind))
    }

    /** A stats bar with the usual fields for the project's sport, for the whole video. */
    fun stats(id: String, project: VideoProject, units: UnitSystem): StatsOverlay =
        StatsOverlay(
            id = id,
            startUs = 0,
            endUs = fullLengthUs(project),
            fields = SportDefaults.statFields(project.sport),
            units = units,
        )

    fun raceClock(id: String, project: VideoProject): RaceClockOverlay =
        RaceClockOverlay(id = id, startUs = 0, endUs = fullLengthUs(project))

    /** A stats bar showing the linked watch activity's [fields] as the footage plays, for the whole video. */
    fun activityStats(id: String, project: VideoProject, units: UnitSystem, fields: List<StatField>): StatsOverlay =
        StatsOverlay(
            id = id,
            startUs = 0,
            endUs = fullLengthUs(project),
            fields = fields,
            units = units,
            source = StatsSource.ACTIVITY,
        )

    /** The linked watch activity's route or elevation profile, with the athlete's place on it, for the whole video. */
    fun route(id: String, project: VideoProject, style: RouteStyle): RouteOverlay =
        RouteOverlay(id = id, startUs = 0, endUs = fullLengthUs(project), transform = routeTransform(style), style = style)

    /** Where a new route goes: a map in the top corner, an elevation profile above the stats bar. */
    fun routeTransform(style: RouteStyle): Transform = when (style) {
        RouteStyle.MAP -> Transform(centerX = 0.8f, centerY = 0.2f)
        RouteStyle.ELEVATION -> Transform(centerX = 0.5f, centerY = 0.72f)
    }

    private fun fullLengthUs(project: VideoProject): Long =
        project.durationUs.coerceAtLeast(VideoEdits.MIN_OVERLAY_DURATION_US)
}
