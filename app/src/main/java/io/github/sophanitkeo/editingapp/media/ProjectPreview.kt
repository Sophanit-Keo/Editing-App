package io.github.sophanitkeo.editingapp.media

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.render.RenderPlan
import io.github.sophanitkeo.editingapp.core.render.RenderPlanner
import kotlinx.coroutines.flow.StateFlow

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

    /** Shows [project], starting at [positionUs]. Projects that would look and sound the same aren't reloaded. */
    fun show(project: VideoProject, positionUs: Long)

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

/**
 * The real preview: plans the project at a screen-friendly size and plays it with [PreviewController]. Loading a
 * new composition restarts the decoders, so it happens only when the plan actually changed.
 */
@OptIn(UnstableApi::class)
class PlayerPreview(context: Context, private val shortEdge: Int = DEFAULT_SHORT_EDGE) : ProjectPreview {

    private val controller = PreviewController(context)
    private var shownPlan: RenderPlan? = null

    override val player: Player get() = controller.player
    override val state: StateFlow<PreviewState> get() = controller.state
    override val positionUs: Long get() = controller.positionUs

    override fun show(project: VideoProject, positionUs: Long) {
        if (project.clips.isEmpty()) return
        val plan = RenderPlanner.plan(project, previewShortEdge = shortEdge)
        if (plan == shownPlan) return
        controller.show(CompositionFactory.create(plan, Purpose.PREVIEW), positionUs)
        shownPlan = plan
    }

    override fun play() = controller.play()

    override fun pause() = controller.pause()

    override fun seekTo(positionUs: Long) = controller.seekTo(positionUs)

    override fun setScrubbing(scrubbing: Boolean) = controller.setScrubbing(scrubbing)

    override fun stop() {
        controller.stop()
        shownPlan = null
    }

    override fun release() {
        controller.release()
        shownPlan = null
    }

    companion object {
        /** 720p: sharp on a phone screen, light enough for several decoders at once. */
        const val DEFAULT_SHORT_EDGE: Int = 720
    }
}
