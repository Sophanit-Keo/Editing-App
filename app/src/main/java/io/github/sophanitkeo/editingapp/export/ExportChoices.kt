package io.github.sophanitkeo.editingapp.export

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.EncoderUtil
import androidx.media3.transformer.ExportException
import io.github.sophanitkeo.editingapp.core.model.ExportSettings
import io.github.sophanitkeo.editingapp.core.model.MediaKind
import io.github.sophanitkeo.editingapp.core.model.Resolution
import io.github.sophanitkeo.editingapp.core.model.Size
import io.github.sophanitkeo.editingapp.core.model.VideoCodec
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.render.CanvasMath
import io.github.sophanitkeo.editingapp.media.VideoExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

/** The export settings a project can use on this phone. */
data class ExportChoices(
    val resolutions: List<Resolution> = listOf(Resolution.P720, Resolution.P1080),
    val codecs: List<VideoCodec> = listOf(VideoCodec.H264),
) {
    /** [settings] with anything this phone or project can't do replaced by the nearest choice that works. */
    fun coerce(settings: ExportSettings): ExportSettings = settings.copy(
        resolution = settings.resolution.takeIf { it in resolutions }
            ?: resolutions.lastOrNull { it.shortEdge <= settings.resolution.shortEdge }
            ?: resolutions.first(),
        codec = settings.codec.takeIf { it in codecs } ?: VideoCodec.H264,
    )

    companion object {
        /**
         * 4K is offered when a video in the project was filmed in 4K and the phone can encode it: upscaling adds file
         * size, not detail. HEVC is offered when the phone has an encoder for it. H.264 always works.
         */
        fun of(project: VideoProject, encoders: VideoEncoders): ExportChoices {
            val has4kFootage = project.clips.any {
                it.kind == MediaKind.VIDEO && min(it.media.displayWidth, it.media.displayHeight) >= Resolution.P2160.shortEdge
            }
            val size4k = CanvasMath.outputSize(project.canvas.aspect, Resolution.P2160.shortEdge)
            val codecs = listOfNotNull(VideoCodec.H264, VideoCodec.HEVC.takeIf { encoders.has(it) })
            val offer4k = has4kFootage && codecs.any { encoders.canEncode(it, size4k) }
            return ExportChoices(
                resolutions = listOfNotNull(Resolution.P720, Resolution.P1080, Resolution.P2160.takeIf { offer4k }),
                codecs = codecs,
            )
        }
    }
}

/** The phone's video encoders. */
interface VideoEncoders {
    fun has(codec: VideoCodec): Boolean

    /** Whether an encoder for [codec] can make frames of [size]. */
    fun canEncode(codec: VideoCodec, size: Size): Boolean
}

/** Asks Android which encoders this phone has. Media3 keeps the answer, so asking again is quick. */
@OptIn(UnstableApi::class)
class DeviceVideoEncoders : VideoEncoders {
    override fun has(codec: VideoCodec): Boolean =
        EncoderUtil.getSupportedEncoders(VideoExporter.videoMimeType(codec)).isNotEmpty()

    override fun canEncode(codec: VideoCodec, size: Size): Boolean {
        val mimeType = VideoExporter.videoMimeType(codec)
        // Media3 encodes portrait video as landscape frames marked to be shown rotated.
        val width = max(size.width, size.height)
        val height = min(size.width, size.height)
        return EncoderUtil.getSupportedEncoders(mimeType).any { EncoderUtil.isSizeSupported(it, mimeType, width, height) }
    }

    /** The choices for [project], worked out off the main thread: the first question to Android can take a moment. */
    suspend fun choicesFor(project: VideoProject): ExportChoices =
        withContext(Dispatchers.Default) { ExportChoices.of(project, this@DeviceVideoEncoders) }
}

/** Why Media3 couldn't export, in terms people can act on. */
@OptIn(UnstableApi::class)
object ExportErrors {
    fun failureFor(e: ExportException): ExportFailure = when (e.errorCode) {
        ExportException.ERROR_CODE_IO_FILE_NOT_FOUND,
        ExportException.ERROR_CODE_IO_NO_PERMISSION,
        ExportException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
        ExportException.ERROR_CODE_IO_UNSPECIFIED,
        -> ExportFailure.MEDIA_MISSING
        ExportException.ERROR_CODE_DECODER_INIT_FAILED,
        ExportException.ERROR_CODE_DECODING_FAILED,
        ExportException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        -> ExportFailure.DECODER
        ExportException.ERROR_CODE_ENCODER_INIT_FAILED,
        ExportException.ERROR_CODE_ENCODING_FAILED,
        ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED,
        -> ExportFailure.ENCODER
        else -> ExportFailure.UNKNOWN
    }
}
