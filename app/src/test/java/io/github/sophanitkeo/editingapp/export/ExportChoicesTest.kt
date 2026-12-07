package io.github.sophanitkeo.editingapp.export

import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.ExportSettings
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.Resolution
import io.github.sophanitkeo.editingapp.core.model.Size
import io.github.sophanitkeo.editingapp.core.model.VideoCodec
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import org.junit.Assert.assertEquals
import org.junit.Test

class ExportChoicesTest {
    private class Encoders(val hevc: Boolean = true, val maxLongEdge: Int = 3840) : VideoEncoders {
        val asked = mutableListOf<Pair<VideoCodec, Size>>()

        override fun has(codec: VideoCodec): Boolean = codec == VideoCodec.H264 || hevc

        override fun canEncode(codec: VideoCodec, size: Size): Boolean {
            asked += codec to size
            return maxOf(size.width, size.height) <= maxLongEdge
        }
    }

    private val hd = Clip.video("hd", "content://media/hd", 5_000_000, MediaInfo(1920, 1080, frameRate = 60f))
    private val uhd = Clip.video("uhd", "content://media/uhd", 5_000_000, MediaInfo(3840, 2160, frameRate = 30f))
    private val bigPhoto = Clip.image("photo", "content://media/photo", media = MediaInfo(6000, 4000))

    private fun project(vararg clips: Clip) =
        VideoProject(id = "p", name = "p", createdAtEpochMs = 0, updatedAtEpochMs = 0, clips = clips.toList())

    @Test
    fun `4K needs 4K footage and an encoder that can make it`() {
        val all = listOf(Resolution.P720, Resolution.P1080, Resolution.P2160)
        val hdOnly = listOf(Resolution.P720, Resolution.P1080)

        val encoders = Encoders()
        assertEquals(all, ExportChoices.of(project(hd, uhd), encoders).resolutions)
        // A 9:16 project at 4K is 2160×3840.
        assertEquals(Size(2160, 3840), encoders.asked.first().second)

        assertEquals(hdOnly, ExportChoices.of(project(hd), Encoders()).resolutions)
        // Photos don't count: a still doesn't make a 4K video.
        assertEquals(hdOnly, ExportChoices.of(project(hd, bigPhoto), Encoders()).resolutions)
        assertEquals(hdOnly, ExportChoices.of(project(uhd), Encoders(maxLongEdge = 1920)).resolutions)
    }

    @Test
    fun `HEVC is offered when the phone has an encoder for it`() {
        assertEquals(listOf(VideoCodec.H264, VideoCodec.HEVC), ExportChoices.of(project(hd), Encoders(hevc = true)).codecs)
        assertEquals(listOf(VideoCodec.H264), ExportChoices.of(project(hd), Encoders(hevc = false)).codecs)
    }

    @Test
    fun `settings outside the choices fall back to the nearest that works`() {
        val choices = ExportChoices()
        val wanted = ExportSettings(resolution = Resolution.P2160, codec = VideoCodec.HEVC)
        assertEquals(ExportSettings(resolution = Resolution.P1080, codec = VideoCodec.H264), choices.coerce(wanted))

        val ok = ExportSettings(resolution = Resolution.P720)
        assertEquals(ok, choices.coerce(ok))
    }
}
