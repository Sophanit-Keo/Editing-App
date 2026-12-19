package io.github.sophanitkeo.editingapp.media

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import io.github.sophanitkeo.editingapp.core.model.Framing
import io.github.sophanitkeo.editingapp.core.model.Motion
import io.github.sophanitkeo.editingapp.core.model.Transform
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.render.RenderPlan
import io.github.sophanitkeo.editingapp.core.render.RenderPlanner
import io.github.sophanitkeo.editingapp.media.effects.LiveClips
import io.github.sophanitkeo.editingapp.media.effects.LiveLayers
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/**
 * The editor's live preview of a project. The app plays it through Media3 ([PlayerPreview]); tests use a fake.
 * Times are timeline microseconds. Use from the main thread only.
 */
interface ProjectPreview {
    /** What to show on screen, which can change from one project to the next. Null when there's nothing (in tests). */
    val player: StateFlow<Player?>

    val state: StateFlow<PreviewState>

    /** Where playback is, in timeline microseconds. */
    val positionUs: Long

    /**
     * Shows [project], starting at [positionUs]. Projects that would look and sound the same aren't reloaded, and
     * new looks, framing, transitions and layer places show without reloading (see [update]). Clips whose file is in
     * [missing] play as a stand-in, so the rest of the project still plays, and a missing song or layer is left out.
     */
    fun show(project: VideoProject, positionUs: Long, missing: Set<String> = emptySet())

    /**
     * Shows [project] right away if that needs no reload: when it looks and sounds the same as what's shown, or
     * differs only in its clips' looks, framing and transitions, or where its layers are and how they move, which
     * change while the same project plays. False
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
     * Plays without sound, or with it again: silent while a voice-over records, so the microphone hears only the
     * voice.
     */
    fun setMuted(muted: Boolean)

    /**
     * Leaves the picture-in-picture layer [layerId] out of the frames, while the editor draws it itself: a paused
     * frame with layers takes too long to draw again to follow a finger moving one. [dropLayer] puts it back.
     */
    fun liftLayer(layerId: String) {}

    /**
     * Puts a layer [liftLayer] left out back into the frames.
     *
     * @return the version of the frame that shows it back (see [PreviewState.drawnVersion]).
     */
    fun dropLayer(layerId: String): Long = state.value.drawnVersion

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

    /** Only clips' looks, framing or transitions, or layers' places, changed: the preview's effects read them live. */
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

        /**
         * Whether [next] draws different frames from [shown], leaving out the [lifted] layers: what they draw isn't in
         * the frames anyway (see [ProjectPreview.liftLayer]).
         */
        fun changesFrames(shown: RenderPlan, next: RenderPlan, lifted: Set<String>): Boolean =
            if (lifted.isEmpty()) shown != next else shown.without(lifted) != next.without(lifted)

        private fun RenderPlan.without(layerIds: Set<String>): RenderPlan =
            copy(layers = layers.filter { it.overlay.id !in layerIds })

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
            layers = layers.map { it.copy(overlay = it.overlay.copy(transform = Transform(), motion = Motion.NONE)) },
        )
    }
}

/**
 * The real preview: plans the project at a screen-friendly size and plays it with [PreviewController]. Loading a
 * new composition restarts the decoders, so it happens only when the plan changed in more than its looks, framing,
 * transitions and layer places, or a photo is zoomed in further than it was decoded for (see [PreviewImages.zooms]).
 */
@OptIn(UnstableApi::class)
class PlayerPreview(context: Context, private val shortEdge: Int = DEFAULT_SHORT_EDGE) : ProjectPreview {

    private val images = PreviewImages(context)
    private val gifs = GifFiles(context)
    private val controller = PreviewController(context, images)
    private val live = LiveClips()
    private val liveLayers = LiveLayers()
    private val standIns = StandInImages(File(context.cacheDir, STAND_IN_DIR))
    private var shownPlan: RenderPlan? = null

    /** How many times larger than the frame the stills were decoded, at the last load, by address. */
    private var loadedZooms: Map<String, Float> = emptyMap()

    override val player: StateFlow<Player?> get() = controller.player
    override val state: StateFlow<PreviewState> get() = controller.state
    override val positionUs: Long get() = controller.positionUs

    override fun show(project: VideoProject, positionUs: Long, missing: Set<String>) {
        if (project.clips.isEmpty()) return
        val plan = plan(project, missing)
        if (showWithoutReload(plan)) return
        val zooms = PreviewImages.zooms(plan)
        live.set(plan)
        liveLayers.set(plan)
        images.setCanvas(plan.width, plan.height, plan.fit, zooms)
        val composition = CompositionFactory.create(plan, Purpose.PREVIEW, liveClips = live, liveLayers = liveLayers, gifs = gifs)
        controller.show(composition, positionUs, layered = plan.layers.isNotEmpty())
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
                val shown = shownPlan
                live.set(plan)
                liveLayers.set(plan)
                shownPlan = plan
                // Playing frames pick up the new looks, framing, transitions and places; a paused frame is drawn again,
                // unless all that moved is a layer left out of it.
                if (shown == null || PreviewChange.changesFrames(shown, plan, liveLayers.hidden)) controller.redraw()
            }
            PreviewChange.RELOAD -> return false
        }
        return PreviewImages.zooms(plan).all { (uri, zoom) -> zoom <= (loadedZooms[uri] ?: 1f) }
    }

    override fun play() = controller.play()

    override fun pause() = controller.pause()

    override fun seekTo(positionUs: Long) = controller.seekTo(positionUs)

    override fun setScrubbing(scrubbing: Boolean) = controller.setScrubbing(scrubbing)

    override fun setMuted(muted: Boolean) = controller.setVolume(if (muted) 0f else 1f)

    override fun liftLayer(layerId: String) {
        if (layerId in liveLayers.hidden) return
        liveLayers.hidden += layerId
        controller.redraw()
    }

    override fun dropLayer(layerId: String): Long {
        if (layerId !in liveLayers.hidden) return controller.state.value.drawnVersion
        liveLayers.hidden -= layerId
        return controller.redraw()
    }

    override fun stop() {
        controller.stop()
        // An export is likely next, and needs the memory more.
        images.clear()
        gifs.clear()
        shownPlan = null
    }

    override fun release() {
        controller.release()
        images.release()
        gifs.clear()
        liveLayers.hidden = emptySet()
        shownPlan = null
    }

    companion object {
        /** 720p: sharp on a phone screen, light enough for several decoders at once. */
        const val DEFAULT_SHORT_EDGE: Int = 720

        /** Folder in the cache for the stills that stand in for missing clips. */
        private const val STAND_IN_DIR = "stand-ins"
    }
}
