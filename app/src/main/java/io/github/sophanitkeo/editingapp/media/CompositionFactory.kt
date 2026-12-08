package io.github.sophanitkeo.editingapp.media

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.GainProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbMatrix
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import io.github.sophanitkeo.editingapp.core.model.FitMode
import io.github.sophanitkeo.editingapp.core.model.MediaKind
import io.github.sophanitkeo.editingapp.core.render.MusicPlan
import io.github.sophanitkeo.editingapp.core.render.RenderPlan
import io.github.sophanitkeo.editingapp.core.render.RenderSegment
import io.github.sophanitkeo.editingapp.media.audio.ConstantGain
import io.github.sophanitkeo.editingapp.media.audio.MusicGain
import io.github.sophanitkeo.editingapp.media.effects.FrameDecor
import io.github.sophanitkeo.editingapp.media.effects.LiveLooks
import io.github.sophanitkeo.editingapp.media.effects.TimelineLayer
import io.github.sophanitkeo.editingapp.media.effects.TimelineOverlay

/** What a composition is for. Export caps the frame rate; the preview plays whatever the clips have. */
enum class Purpose { PREVIEW, EXPORT }

/**
 * Turns the core's [RenderPlan] into a Media3 [Composition]. Preview and export both go through here, so they play
 * the same clips with the same timing, looks and sound. All decisions are already made in the plan; this only maps
 * them onto Media3.
 */
@OptIn(UnstableApi::class)
object CompositionFactory {

    /** Frame rate given to still images in the preview. Export gives them the plan's frame-rate cap. */
    const val PREVIEW_IMAGE_FRAME_RATE: Int = 30

    /**
     * @param timelineLayer drawn over the finished frames, following the timeline: scoreboards, clocks, text.
     * @param liveLooks where the clips' colors and vignettes are read for each frame, for a preview whose looks
     *   change while it plays. Without it, the plan's looks are fixed.
     */
    fun create(
        plan: RenderPlan,
        purpose: Purpose,
        timelineLayer: TimelineLayer? = null,
        liveLooks: LiveLooks? = null,
    ): Composition {
        require(plan.segments.isNotEmpty()) { "A composition needs at least one clip" }
        val main = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO))
            .addItems(plan.segments.map { item(plan, it, purpose, liveLooks) })
            .build()
        val sequences = listOfNotNull(main, plan.music?.let(::musicSequence))
        val builder = Composition.Builder(sequences)
            // Phones record HDR video by default now; social apps and most screens expect SDR.
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
        if (timelineLayer != null) {
            val overlay = OverlayEffect(listOf(TimelineOverlay(timelineLayer)))
            builder.setEffects(Effects(emptyList(), listOf(overlay)))
        }
        return builder.build()
    }

    private fun item(plan: RenderPlan, segment: RenderSegment, purpose: Purpose, liveLooks: LiveLooks?): EditedMediaItem {
        val isImage = segment.kind == MediaKind.IMAGE
        val mediaItem = MediaItem.Builder()
            .setUri(segment.uri)
            .setMediaId(segment.clipId)
            .apply {
                if (isImage) {
                    setImageDurationMs(Util.usToMs(segment.sourceDurationUs))
                } else {
                    setClippingConfiguration(clipping(segment.clipStartUs, segment.clipEndUs))
                }
            }
            .build()
        val builder = EditedMediaItem.Builder(mediaItem)
            // The player needs every item's full length up front, before clipping and speed.
            .setDurationUs(segment.sourceDurationUs.coerceAtLeast(1))
            .setEffects(Effects(audioProcessors(segment), videoEffects(plan, segment, liveLooks)))
        if (!isImage && segment.speed != 1f) builder.setSpeed(ConstantSpeed(segment.speed))
        if (segment.removeAudio) builder.setRemoveAudio(true)
        if (isImage) {
            builder.setFrameRate(if (purpose == Purpose.EXPORT) plan.maxFrameRate else PREVIEW_IMAGE_FRAME_RATE)
        } else if (purpose == Purpose.EXPORT) {
            // For video this is a maximum: faster clips and high-frame-rate sources drop frames to stay under it.
            builder.setFrameRate(plan.maxFrameRate)
        }
        return builder.build()
    }

    private fun audioProcessors(segment: RenderSegment): List<AudioProcessor> =
        if (!segment.removeAudio && segment.volume < 1f) listOf(GainProcessor(ConstantGain(segment.volume))) else emptyList()

    private fun videoEffects(plan: RenderPlan, segment: RenderSegment, liveLooks: LiveLooks?): List<Effect> = buildList {
        val layout = if (plan.fit == FitMode.FIT) Presentation.LAYOUT_SCALE_TO_FIT else Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
        // Scaling first means every later effect works on canvas-sized frames, not 4K sources.
        add(Presentation.createForWidthAndHeight(plan.width, plan.height, layout))
        if (liveLooks != null) {
            // Every clip gets both effects, so any look can come and go without loading the composition again.
            val clipId = segment.clipId
            add(RgbMatrix { _, _ -> liveLooks.matrix(clipId) })
            add(OverlayEffect(listOf(FrameDecor(segment.contentRect, plan.background) { liveLooks.vignette(clipId) })))
            return@buildList
        }
        segment.colorMatrix?.let { colors ->
            val matrix = colors.toMedia3RgbMatrix()
            add(RgbMatrix { _, _ -> matrix })
        }
        if (FrameDecor.isNeeded(segment)) {
            add(OverlayEffect(listOf(FrameDecor(segment.contentRect, plan.background, segment.vignette))))
        }
    }

    /** The song as back-to-back pieces covering the timeline, each with the fades of its part of the timeline. */
    private fun musicSequence(music: MusicPlan): EditedMediaItemSequence? {
        val pieces = music.pieces
        if (pieces.isEmpty()) return null
        val items = pieces.map { piece ->
            val mediaItem = MediaItem.Builder()
                .setUri(music.uri)
                .setClippingConfiguration(clipping(piece.sourceStartUs, piece.sourceEndUs))
                .build()
            EditedMediaItem.Builder(mediaItem)
                .setDurationUs(music.sourceDurationUs.coerceAtLeast(1))
                .setEffects(Effects(listOf(GainProcessor(MusicGain(music, piece.timelineStartUs))), emptyList()))
                .build()
        }
        return EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO)).addItems(items).build()
    }

    private fun clipping(startUs: Long, endUs: Long): MediaItem.ClippingConfiguration =
        MediaItem.ClippingConfiguration.Builder()
            .setStartPositionUs(startUs)
            .setEndPositionUs(endUs)
            .build()
}
