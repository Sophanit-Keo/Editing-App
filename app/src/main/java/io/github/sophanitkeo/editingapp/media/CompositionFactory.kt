package io.github.sophanitkeo.editingapp.media

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.GainProcessor
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.SpeedProviderUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.RgbMatrix
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import io.github.sophanitkeo.editingapp.core.model.MediaKind
import io.github.sophanitkeo.editingapp.core.render.MusicPlan
import io.github.sophanitkeo.editingapp.core.render.RenderPlan
import io.github.sophanitkeo.editingapp.core.render.RenderSegment
import io.github.sophanitkeo.editingapp.core.render.VolumeTrack
import io.github.sophanitkeo.editingapp.media.audio.ConstantGain
import io.github.sophanitkeo.editingapp.media.audio.KeyedGain
import io.github.sophanitkeo.editingapp.media.audio.MusicGain
import io.github.sophanitkeo.editingapp.media.effects.ClipFinish
import io.github.sophanitkeo.editingapp.media.effects.ClipFrames
import io.github.sophanitkeo.editingapp.media.effects.ClipFraming
import io.github.sophanitkeo.editingapp.media.effects.LiveClips
import io.github.sophanitkeo.editingapp.media.effects.SegmentTimes
import io.github.sophanitkeo.editingapp.media.effects.TimelineLayer
import io.github.sophanitkeo.editingapp.media.effects.TimelineOverlay

/**
 * What a composition is for. Export caps the frame rate; the preview plays whatever the clips have, and its stills
 * are decoded by its own player (see [PreviewController]).
 */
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
     * @param liveClips where the clips' colors, vignettes, framing and transitions are read for each frame, for a
     *   preview whose looks, framing and transitions change while it plays. Without it, the plan's are fixed.
     */
    fun create(
        plan: RenderPlan,
        purpose: Purpose,
        timelineLayer: TimelineLayer? = null,
        liveClips: LiveClips? = null,
    ): Composition {
        require(plan.segments.isNotEmpty()) { "A composition needs at least one clip" }
        val items = plan.segments.map { item(plan, it, purpose) }
        // One list of effects for every clip, so Media3 builds it once rather than at every cut. Where clips differ,
        // the effects find a frame's clip from its time, using the clip lengths Media3 works out itself.
        val times = SegmentTimes.ofDurations(items.map(::presentationDurationUs))
        val effects = videoEffects(plan, ClipFrames(plan, times, liveClips))
        val main = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO))
            .addItems(
                items.mapIndexed { i, item ->
                    item.buildUpon().setEffects(Effects(audioProcessors(plan.segments[i]), effects)).build()
                },
            )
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

    /** A clip's media, timing, speed and sound, without effects. */
    private fun item(plan: RenderPlan, segment: RenderSegment, purpose: Purpose): EditedMediaItem {
        val isImage = segment.kind == MediaKind.IMAGE
        val mediaItem = MediaItem.Builder()
            .setUri(segment.uri)
            .setMediaId(segment.clipId)
            .apply {
                if (isImage) {
                    setImageDurationMs(Util.usToMs(segment.sourceDurationUs))
                    // The preview's player decodes stills itself, at the size it shows them (see PreviewImages).
                    if (purpose == Purpose.PREVIEW) setMimeType(MimeTypes.APPLICATION_EXTERNALLY_LOADED_IMAGE)
                } else {
                    setClippingConfiguration(clipping(segment.clipStartUs, segment.clipEndUs))
                }
            }
            .build()
        val builder = EditedMediaItem.Builder(mediaItem)
            // The player needs every item's full length up front, before clipping and speed.
            .setDurationUs(segment.sourceDurationUs.coerceAtLeast(1))
        if (!isImage) {
            // A ramp plays its speeds span by span; Media3 times the clip's frames and sound by the same spans.
            val ramp = segment.ramp
            when {
                ramp != null -> builder.setSpeed(RampSpeed(ramp))
                segment.speed != 1f -> builder.setSpeed(ConstantSpeed(segment.speed))
            }
        }
        if (segment.removeAudio) builder.setRemoveAudio(true)
        if (isImage) {
            builder.setFrameRate(if (purpose == Purpose.EXPORT) plan.maxFrameRate else PREVIEW_IMAGE_FRAME_RATE)
        } else if (purpose == Purpose.EXPORT) {
            // For video this is a maximum: faster clips and high-frame-rate sources drop frames to stay under it.
            builder.setFrameRate(plan.maxFrameRate)
        }
        return builder.build()
    }

    /**
     * How long Media3 plays [item] for: its clipped length at its speed, worked out as Media3 works it out for the
     * composition's timeline. (Media3's own `EditedMediaItem.getPresentationDurationUs` is internal to it.)
     */
    internal fun presentationDurationUs(item: EditedMediaItem): Long {
        val clipping = item.mediaItem.clippingConfiguration
        val clippedUs = when {
            clipping == MediaItem.ClippingConfiguration.UNSET -> item.durationUs
            clipping.endPositionUs == C.TIME_END_OF_SOURCE -> item.durationUs - clipping.startPositionUs
            else -> clipping.endPositionUs - clipping.startPositionUs
        }
        return if (item.speedProvider === SpeedProvider.DEFAULT) {
            clippedUs
        } else {
            SpeedProviderUtil.getDurationAfterSpeedProviderApplied(item.speedProvider, clippedUs)
        }
    }

    /** The clip's volume: fixed, or following its keyframes. */
    private fun audioProcessors(segment: RenderSegment): List<AudioProcessor> {
        if (segment.removeAudio) return emptyList()
        if (segment.volumeKeys.isNotEmpty()) {
            val track = VolumeTrack(segment.volumeKeys)
            if (track.isUnity) return emptyList()
            return listOf(GainProcessor(KeyedGain(track, segment::sourceUs)))
        }
        return if (segment.volume < 1f) listOf(GainProcessor(ConstantGain(segment.volume))) else emptyList()
    }

    /** The effects every clip shares: [frames] says what each frame gets from its clip. */
    private fun videoEffects(plan: RenderPlan, frames: ClipFrames): List<Effect> = buildList {
        // Placing and framing first means every later effect works on canvas-sized frames, not 4K sources. Media3
        // draws the framing and the colors in one pass.
        add(ClipFraming(plan.width, plan.height, plan.fit, frames.hasFraming, frames::framingAt))
        if (frames.hasColors) add(RgbMatrix { timeUs, _ -> frames.matrixAt(timeUs) })
        // Bars, vignettes and transitions, on the GPU in one pass.
        if (frames.hasFinish) add(ClipFinish(plan.background, frames::finishAt))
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
