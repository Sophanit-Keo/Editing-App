package io.github.sophanitkeo.editingapp.core.activity

import io.github.sophanitkeo.editingapp.core.model.ActivityLink
import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.model.PhotoProject
import io.github.sophanitkeo.editingapp.core.model.RouteOverlay
import io.github.sophanitkeo.editingapp.core.model.RouteStickerOverlay
import io.github.sophanitkeo.editingapp.core.model.StatsOverlay
import io.github.sophanitkeo.editingapp.core.model.StatsSource
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.photo.PhotoLayers

/** Linking a watch activity to a project, lining footage up with it, and unlinking it. Pure, like the other edits. */
object ActivityEdits {

    /**
     * Links [link]'s activity to [project] in place of the one before, if any. A new activity keeps the old one's sync
     * settings: they say how far off the footage's clocks are, and those haven't changed. Overlays showing the activity
     * show the new one.
     */
    fun link(project: VideoProject, link: ActivityLink): VideoProject = project.copy(activity = keepingSync(link, project.activity))

    fun link(project: PhotoProject, link: ActivityLink): PhotoProject = project.copy(activity = keepingSync(link, project.activity))

    /** Changes the linked activity's settings, such as how footage lines up with it. Nothing changes without one. */
    fun update(project: VideoProject, link: ActivityLink): VideoProject =
        if (project.activity == null) project else project.copy(activity = link)

    fun update(project: PhotoProject, link: ActivityLink): PhotoProject =
        if (project.activity == null) project else project.copy(activity = link)

    /**
     * Unlinks the activity, and removes the overlays that only showed it: live stats, routes, route stickers and
     * elevation profiles.
     */
    fun unlink(project: VideoProject): VideoProject {
        if (project.activity == null) return project
        return project.copy(activity = null, overlays = project.overlays.filterNot { it.showsActivity })
    }

    fun unlink(project: PhotoProject): PhotoProject {
        if (project.activity == null) return project
        return PhotoLayers.pruned(project.copy(activity = null, overlays = project.overlays.filterNot { it.showsActivity }))
    }

    /** Whether the overlay shows the linked activity and nothing without it: live stats, routes and route stickers. */
    val OverlayItem.showsActivity: Boolean
        get() = this is RouteOverlay || this is RouteStickerOverlay || (this is StatsOverlay && source == StatsSource.ACTIVITY)

    private fun keepingSync(link: ActivityLink, old: ActivityLink?): ActivityLink =
        if (old == null) link else link.copy(offsetMs = old.offsetMs, anchorsMs = old.anchorsMs)
}
