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
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbMatrix
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import io.github.sophanitkeo.editingapp.core.model.MediaKind
import io.github.sophanitkeo.editingapp.core.render.LayerPlan
import io.github.sophanitkeo.editingapp.core.render.MusicPlan
import io.github.sophanitkeo.editingapp.core.render.RenderPlan
import io.github.sophanitkeo.editingapp.core.render.RenderSegment
import io.github.sophanitkeo.editingapp.core.render.VoicePlan
import io.github.sophanitkeo.editingapp.core.render.VolumeTrack
import io.github.sophanitkeo.editingapp.media.audio.ConstantGain
import io.github.sophanitkeo.editingapp.media.audio.KeyedGain
import io.github.sophanitkeo.editingapp.media.audio.MusicGain
import io.github.sophanitkeo.editingapp.media.effects.ClipFinish
import io.github.sophanitkeo.editingapp.media.effects.ClipFrames
import io.github.sophanitkeo.editingapp.media.effects.ClipFraming
import io.github.sophanitkeo.editingapp.media.effects.GifOverlay
import io.github.sophanitkeo.editingapp.media.effects.LayerCompositor
import io.github.sophanitkeo.editingapp.media.effects.LayerFrame
import io.github.sophanitkeo.editingapp.media.effects.LiveClips
import io.github.sophanitkeo.editingapp.media.effects.LiveLayers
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
 *
 * A plan with picture-in-picture layers has a sequence for each of them, which Media3's compositor lays over the main
 * video (see [LayerCompositor]). Its sequences go: a clear still that times the compositor's output, the layers from
 * the top down, the main video, the song, and the voice-overs, a sequence for each of their tracks. Without layers
 * there's no compositor: the main video, the song and the voice-overs.
 *
 * An animated GIF layer is a clear still with the GIF's frames drawn over it (see [GifOverlay]): Media3 shows only a
 * GIF's first frame.
 */
@OptIn(UnstableApi::class)
object CompositionFactory {

    /** Frame rate given to still images in the preview. Export gives them the plan's frame-rate cap. */
    const val PREVIEW_IMAGE_FRAME_RATE: Int = 30

    /**
     * @param timelineLayer drawn over the finished frames, following the timeline: scoreboards, clocks, text.
     * @param liveClips where the clips' colors, vignettes, framing and transitions are read for each frame, for a
     *   preview whose looks, framing and transitions change while it plays. Without it, the plan's are fixed.
     * @param liveLayers where the layers' places are read for each frame, for a preview whose layers move while it
     *   plays. Without it, the plan's are fixed.
     * @param gifs where animated GIF layers are read from, to play them. Without it, they show their first frame.
     */
    fun create(
        plan: RenderPlan,
        purpose: Purpose,
        timelineLayer: TimelineLayer? = null,
        liveClips: LiveClips? = null,
        liveLayers: LiveLayers? = null,
        gifs: GifSource? = null,
    ): Composition {
        require(plan.segments.isNotEmpty()) { "A composition needs at least one clip" }
        val items = plan.segments.map { item(plan, it, purpose) }
        // One list of effects for every clip, so Media3 builds it once rather than at every cut. Where clips differ,
        // the effects find a frame's clip from its time, using the clip lengths Media3 works out itself.
        val times = SegmentTimes.ofDurations(items.map(::presentationDurationUs))
        val effects = videoEffects(plan, ClipFrames(plan, times, liveClips))
        val main = EditedMediaItemSequence.Builder(AUDIO_AND_VIDEO)
            .addItems(
                items.mapIndexed { i, item ->
                    item.buildUpon().setEffects(Effects(audioProcessors(plan.segments[i]), effects)).build()
                },
            )
            .build()
        val layers = plan.layers
        val sequences = buildList {
            if (layers.isNotEmpty()) {
                add(clockSequence(plan, purpose))
                layers.asReversed().forEach { add(layerSequence(plan, it, purpose, gifs)) }
            }
            add(main)
            plan.music?.let(::musicSequence)?.let(::add)
            plan.voiceTracks.forEach { add(voiceSequence(plan, it)) }
        }
        val builder = Composition.Builder(sequences)
            // Phones record HDR video by default now; social apps and most screens expect SDR.
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
        if (layers.isNotEmpty()) {
            builder.setVideoCompositorSettings(LayerCompositor(plan.width, plan.height, layers, liveLayers))
        }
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

    /**
     * A clear still as long as the video: the compositor's first input. The compositor makes a frame of video for
     * each frame of its first input, so this gives the video a steady frame rate, whatever the clips and layers have;
     * and it draws its first input on top, where this shows nothing. Like every sequence with video here, it has
     * sound too, silent, as the player's first sequence, which plays the mixed sound, needs.
     */
    private fun clockSequence(plan: RenderPlan, purpose: Purpose): EditedMediaItemSequence {
        // A frame's worth longer than the video, so the main video's last frame is never left out.
        val durationMs = Util.usToMs(plan.durationUs) + 1
        val mediaItem = MediaItem.Builder()
            .setUri(CLOCK_URI)
            .setMediaId(CLOCK_ID)
            .setImageDurationMs(durationMs)
            .setMimeType(if (purpose == Purpose.PREVIEW) MimeTypes.APPLICATION_EXTERNALLY_LOADED_IMAGE else MimeTypes.IMAGE_PNG)
            .build()
        val clock = EditedMediaItem.Builder(mediaItem)
            .setDurationUs(Util.msToUs(durationMs))
            .setFrameRate(imageFrameRate(plan, purpose))
            .build()
        return EditedMediaItemSequence.Builder(AUDIO_AND_VIDEO).addItem(clock).build()
    }

    /**
     * A layer's own track: nothing until it starts, then its video or photo, framed by [LayerFrame], then nothing to
     * the end of the video. The compositor goes on showing a track's last frame once it ends, so each layer's track
     * lasts as long as the video, and the compositor hides it outside its time. Its sound is silent but for its
     * video's, like the main video's.
     */
    private fun layerSequence(plan: RenderPlan, layer: LayerPlan, purpose: Purpose, gifs: GifSource?): EditedMediaItemSequence {
        val builder = EditedMediaItemSequence.Builder(AUDIO_AND_VIDEO)
        if (layer.startUs > 0) builder.addGap(layer.startUs)
        builder.addItem(layerItem(plan, layer, purpose, gifs))
        val afterUs = plan.durationUs - layer.endUs
        if (afterUs > 0) builder.addGap(afterUs)
        return builder.build()
    }

    /**
     * A layer's video, the part of it that shows, or its photo, for as long as it shows. An animated GIF is played from
     * [gifs], if given, over a clear still.
     */
    private fun layerItem(plan: RenderPlan, layer: LayerPlan, purpose: Purpose, gifs: GifSource?): EditedMediaItem {
        val overlay = layer.overlay
        val gif = gifs?.takeIf { overlay.isAnimated && overlay.media.width > 0 && overlay.media.height > 0 }
        val photoMs = Util.usToMs(layer.lengthUs).coerceAtLeast(1)
        val mediaItem = MediaItem.Builder()
            .setUri(if (gif != null) CLOCK_URI else overlay.uri)
            .setMediaId(overlay.id)
            .apply {
                if (overlay.isVideo) {
                    setClippingConfiguration(clipping(layer.sourceStartUs, layer.sourceEndUs))
                } else {
                    setImageDurationMs(photoMs)
                    // Like the main video's stills (see PreviewImages).
                    if (purpose == Purpose.PREVIEW) {
                        setMimeType(MimeTypes.APPLICATION_EXTERNALLY_LOADED_IMAGE)
                    } else if (gif != null) {
                        setMimeType(MimeTypes.IMAGE_PNG)
                    }
                }
            }
            .build()
        val audio: List<AudioProcessor> =
            if (overlay.hasSound && overlay.volume < 1f) listOf(GainProcessor(ConstantGain(overlay.volume))) else emptyList()
        val frame = LayerFrame(layer.look, layer.drawnSize.width, layer.drawnSize.height)
        val video = if (gif != null) gifEffects(layer, gif) + frame else listOf(frame)
        val builder = EditedMediaItem.Builder(mediaItem)
            // As for the main video: a video's full length, before clipping.
            .setDurationUs(if (overlay.isVideo) overlay.sourceDurationUs.coerceAtLeast(1) else Util.msToUs(photoMs))
            .setEffects(Effects(audio, video))
        if (!overlay.hasSound) builder.setRemoveAudio(true)
        if (!overlay.isVideo) {
            builder.setFrameRate(imageFrameRate(plan, purpose))
        } else if (purpose == Purpose.EXPORT) {
            builder.setFrameRate(plan.maxFrameRate)
        }
        return builder.build()
    }

    /**
     * An animated GIF layer's picture, on the clear still that stands in for it: the still made the GIF's size, then
     * the GIF's frame for each moment drawn over it, from the layer's start, over and over. [LayerFrame] frames it
     * after, as it frames a photo.
     */
    private fun gifEffects(layer: LayerPlan, gifs: GifSource): List<Effect> {
        val overlay = layer.overlay
        return listOf(
            Presentation.createForWidthAndHeight(overlay.media.width, overlay.media.height, Presentation.LAYOUT_STRETCH_TO_FIT),
            OverlayEffect(listOf(GifOverlay(gifs, overlay.uri, layer.startUs))),
        )
    }

    /** How many frames a second a still plays at. */
    private fun imageFrameRate(plan: RenderPlan, purpose: Purpose): Int =
        if (purpose == Purpose.EXPORT) plan.maxFrameRate else PREVIEW_IMAGE_FRAME_RATE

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

    /**
     * A track of voice-overs that don't overlap, in order: silence until each starts, then the part of its recording
     * that plays, and silence to the end of the video, so the track lasts as long as the video, as every track does.
     * Silences too short to matter are left out.
     */
    private fun voiceSequence(plan: RenderPlan, voices: List<VoicePlan>): EditedMediaItemSequence {
        val builder = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO))
        var atUs = 0L
        voices.forEach { voice ->
            val silenceUs = voice.timelineStartUs - atUs
            if (silenceUs >= MIN_SILENCE_US) {
                builder.addGap(silenceUs)
                atUs += silenceUs
            }
            builder.addItem(voiceItem(voice))
            atUs += voice.lengthUs
        }
        val afterUs = plan.durationUs - atUs
        if (afterUs >= MIN_SILENCE_US) builder.addGap(afterUs)
        return builder.build()
    }

    /** A voice-over: the part of its recording that plays, at its volume. */
    private fun voiceItem(voice: VoicePlan): EditedMediaItem {
        val mediaItem = MediaItem.Builder()
            .setUri(voice.uri)
            .setMediaId(voice.id)
            // Clipped even when all of it plays, so it lasts exactly as long as planned, whatever the file says.
            .setClippingConfiguration(clipping(0, voice.lengthUs))
            .build()
        val audio: List<AudioProcessor> =
            if (voice.volume < 1f) listOf(GainProcessor(ConstantGain(voice.volume))) else emptyList()
        return EditedMediaItem.Builder(mediaItem)
            .setDurationUs(voice.sourceDurationUs.coerceAtLeast(1))
            .setEffects(Effects(audio, emptyList()))
            .build()
    }

    /** The clear still behind [clockSequence] and animated GIF layers: a 2×2 PNG, clear all over. */
    internal const val CLOCK_URI: String =
        "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAIAAAACCAYAAABytg0kAAAAC0lEQVR42mNgQAcAABIAAeRVjecAAAAASUVORK5CYII="

    private const val CLOCK_ID = "clock"

    /** Silence between voice-overs shorter than this isn't worth a gap of its own: they play back to back. */
    internal const val MIN_SILENCE_US: Long = 1_000L

    private val AUDIO_AND_VIDEO = setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO)

    private fun clipping(startUs: Long, endUs: Long): MediaItem.ClippingConfiguration =
        MediaItem.ClippingConfiguration.Builder()
            .setStartPositionUs(startUs)
            .setEndPositionUs(endUs)
            .build()
}
