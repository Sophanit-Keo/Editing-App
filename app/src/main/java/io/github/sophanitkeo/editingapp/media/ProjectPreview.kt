package io.github.sophanitkeo.editingapp.media

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import io.github.sophanitkeo.editingapp.core.model.Framing
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.render.RenderPlan
import io.github.sophanitkeo.editingapp.core.render.RenderPlanner
import io.github.sophanitkeo.editingapp.media.effects.LiveClips
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/**
 * The editor's live preview of a project. The app plays it through Media3 ([PlayerPreview]); tests use a fake.
 * Times are timeline microseconds. Use from the main thread only.
 */
interface ProjectPreview {
    /** What to show on screen, or null when nothing can be shown (in tests). */
    val player: Player?

    val state: StateFlow<PreviewState>

    /** Where playback is, in timeline microseconds. */
    val positionUs: Long

    /**
     * Shows [project], starting at [positionUs]. Projects that would look and sound the same aren't reloaded, and
     * new looks, framing and transitions show without reloading (see [update]). Clips whose file is in [missing]
     * play as a stand-in, so the rest of the project still plays, and a missing song is left out.
     */
    fun show(project: VideoProject, positionUs: Long, missing: Set<String> = emptySet())

    /**
     * Shows [project] right away if that needs no reload: when it looks and sounds the same as what's shown, or
     * differs only in its clips' looks, framing and transitions, which change while the same project plays. False
     * when it needs [show]: to show it at all, or, for a photo now zoomed in further, to show it sharp.
     */
    fun update(project: VideoProject, missing: Set<String> = emptySet()): Boolean

    /** Loads [project] again, even if it's what's shown: after an error, that's how to try again. See [show]. */
    fun retry(project: VideoProject, positionUs: Long, missing: Set<String> = emptySet())

    fun play()

    fun pause()

    fun seekTo(positionUs: Long)

    /** Faster, less exact seeking while the user drags the timeline. */
    fun setScrubbing(scrubbing: Boolean)

    /**
     * Frees the decoders for something that needs them more, such as an export, keeping the last frame on screen.
     * The next [show] loads the project again.
     */
    fun stop()

    fun release()
}

/** How the preview takes a new version of the project. */
enum class PreviewChange {
    /** It looks and sounds the same: nothing to do. */
    NONE,

    /** Only clips' looks, framing or transitions changed: the preview's effects read them live. */
    LIVE,

    /** Anything else: the player loads the project again, which restarts its decoders. */
    RELOAD,
    ;

    companion object {
        /** The change from showing [shown] (null for nothing) to showing [next]. */
        fun between(shown: RenderPlan?, next: RenderPlan): PreviewChange = when {
            shown == null -> RELOAD
            shown == next -> NONE
            shown.withoutLiveParts() == next.withoutLiveParts() -> LIVE
            else -> RELOAD
        }

        private fun RenderPlan.withoutLiveParts(): RenderPlan = copy(
            segments = segments.map {
                it.copy(
                    colorMatrix = null,
                    vignette = 0f,
                    lookKeys = emptyList(),
                    framing = Framing.NONE,
                    framingKeys = emptyList(),
                    transitionOut = null,
                )
            },
        )
    }
}

/**
 * The real preview: plans the project at a screen-friendly size and plays it with [PreviewController]. Loading a
 * new composition restarts the decoders, so it happens only when the plan changed in more than its looks, framing
 * and transitions, or a photo is zoomed in further than it was decoded for (see [PreviewImages.zooms]).
 */
@OptIn(UnstableApi::class)
class PlayerPreview(context: Context, private val shortEdge: Int = DEFAULT_SHORT_EDGE) : ProjectPreview {

    private val images = PreviewImages(context)
    private val controller = PreviewController(context, images)
    private val live = LiveClips()
    private val standIns = StandInImages(File(context.cacheDir, STAND_IN_DIR))
    private var shownPlan: RenderPlan? = null

    /** How many times larger than the frame the stills were decoded, at the last load, by address. */
    private var loadedZooms: Map<String, Float> = emptyMap()

    override val player: Player get() = controller.player
    override val state: StateFlow<PreviewState> get() = controller.state
    override val positionUs: Long get() = controller.positionUs

    override fun show(project: VideoProject, positionUs: Long, missing: Set<String>) {
        if (project.clips.isEmpty()) return
        val plan = plan(project, missing)
        if (showWithoutReload(plan)) return
        val zooms = PreviewImages.zooms(plan)
        live.set(plan)
        images.setCanvas(plan.width, plan.height, plan.fit, zooms)
        controller.show(CompositionFactory.create(plan, Purpose.PREVIEW, liveClips = live), positionUs)
        shownPlan = plan
        loadedZooms = zooms
    }

    override fun update(project: VideoProject, missing: Set<String>): Boolean =
        project.clips.isNotEmpty() && showWithoutReload(plan(project, missing))

    override fun retry(project: VideoProject, positionUs: Long, missing: Set<String>) {
        shownPlan = null
        show(project, positionUs, missing)
    }

    private fun plan(project: VideoProject, missing: Set<String>): RenderPlan =
        RenderPlanner.plan(standIns.apply(project, missing), previewShortEdge = shortEdge)

    /**
     * Shows [plan] without loading it, if it can be shown that way: true if that's all it needs. A photo zoomed in
     * further than it was decoded for shows zoomed in at once, but only a reload makes it sharp: that's false too.
     */
    private fun showWithoutReload(plan: RenderPlan): Boolean {
        when (PreviewChange.between(shownPlan, plan)) {
            PreviewChange.NONE -> Unit
            PreviewChange.LIVE -> {
                live.set(plan)
                shownPlan = plan
                // Playing frames pick up the new looks, framing and transitions; a paused frame is drawn again.
                controller.redraw()
            }
            PreviewChange.RELOAD -> return false
        }
        return PreviewImages.zooms(plan).all { (uri, zoom) -> zoom <= (loadedZooms[uri] ?: 1f) }
    }

    override fun play() = controller.play()

    override fun pause() = controller.pause()

    override fun seekTo(positionUs: Long) = controller.seekTo(positionUs)

    override fun setScrubbing(scrubbing: Boolean) = controller.setScrubbing(scrubbing)

    override fun stop() {
        controller.stop()
        // An export is likely next, and needs the memory more.
        images.clear()
        shownPlan = null
    }

    override fun release() {
        controller.release()
        images.release()
        shownPlan = null
    }

    companion object {
        /** 720p: sharp on a phone screen, light enough for several decoders at once. */
        const val DEFAULT_SHORT_EDGE: Int = 720

        /** Folder in the cache for the stills that stand in for missing clips. */
        private const val STAND_IN_DIR = "stand-ins"
    }
}
