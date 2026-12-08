package io.github.sophanitkeo.editingapp.media

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Test

class PreviewProblemTest {

    @Test
    fun `errors are sorted by what people can do about them`() {
        // A file that's gone or can't be opened: the editor looks for missing files.
        for (code in listOf(
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
            PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        )) {
            assertEquals(PreviewProblem.FILE, PreviewProblem.of(code))
        }
        // A clip this phone can't play, or a damaged file.
        for (code in listOf(
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        )) {
            assertEquals(PreviewProblem.FORMAT, PreviewProblem.of(code))
        }
        // Another app took the decoder, or something unexpected: trying again may work.
        for (code in listOf(
            PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED,
            PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED,
            PlaybackException.ERROR_CODE_UNSPECIFIED,
        )) {
            assertEquals(PreviewProblem.OTHER, PreviewProblem.of(code))
        }
    }
}
