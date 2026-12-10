package io.github.sophanitkeo.editingapp.core.photo

import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.model.PhotoProject

/**
 * A photo's layers, as the Layers list shows them: its overlays, each drawn over the ones under it, shown or hidden,
 * locked in place or free to move. Pure edits, like the others.
 */
object PhotoLayers {

    /** The overlays top first, as the Layers list shows them; the photo itself is under them all. */
    fun topFirst(project: PhotoProject): List<OverlayItem> = project.overlays.asReversed()

    /** The overlays drawn on the photo, bottom to top: the ones not hidden. */
    fun visible(project: PhotoProject): List<OverlayItem> =
        if (project.hiddenOverlayIds.isEmpty()) project.overlays else project.overlays.filterNot { it.id in project.hiddenOverlayIds }

    fun isHidden(project: PhotoProject, overlayId: String): Boolean = overlayId in project.hiddenOverlayIds

    fun isLocked(project: PhotoProject, overlayId: String): Boolean = overlayId in project.lockedOverlayIds

    /**
     * Moves the overlay to [toIndex] in the drawing order, where 0 is drawn first, under the others: the rest keep
     * their order around it. An index out of range moves it to the bottom or the top.
     */
    fun reorder(project: PhotoProject, overlayId: String, toIndex: Int): PhotoProject {
        val from = project.overlays.indexOfFirst { it.id == overlayId }
        if (from < 0) return project
        val to = toIndex.coerceIn(0, project.overlays.lastIndex)
        if (to == from) return project
        val overlays = project.overlays.toMutableList()
        overlays.add(to, overlays.removeAt(from))
        return project.copy(overlays = overlays)
    }

    /** Leaves the overlay off the photo, or puts it back; it stays in the project either way. */
    fun setHidden(project: PhotoProject, overlayId: String, hidden: Boolean): PhotoProject {
        if (project.overlays.none { it.id == overlayId }) return project
        val ids = if (hidden) project.hiddenOverlayIds + overlayId else project.hiddenOverlayIds - overlayId
        return if (ids == project.hiddenOverlayIds) project else project.copy(hiddenOverlayIds = ids)
    }

    /** Locks the overlay where it is, so fingers on the photo pass through it, or frees it. */
    fun setLocked(project: PhotoProject, overlayId: String, locked: Boolean): PhotoProject {
        if (project.overlays.none { it.id == overlayId }) return project
        val ids = if (locked) project.lockedOverlayIds + overlayId else project.lockedOverlayIds - overlayId
        return if (ids == project.lockedOverlayIds) project else project.copy(lockedOverlayIds = ids)
    }

    /** [project] without the layer settings of overlays it no longer has. */
    fun pruned(project: PhotoProject): PhotoProject {
        if (project.hiddenOverlayIds.isEmpty() && project.lockedOverlayIds.isEmpty()) return project
        val ids = project.overlays.mapTo(HashSet()) { it.id }
        val hidden = project.hiddenOverlayIds.filterTo(LinkedHashSet()) { it in ids }
        val locked = project.lockedOverlayIds.filterTo(LinkedHashSet()) { it in ids }
        if (hidden.size == project.hiddenOverlayIds.size && locked.size == project.lockedOverlayIds.size) return project
        return project.copy(hiddenOverlayIds = hidden, lockedOverlayIds = locked)
    }
}
