package io.github.sophanitkeo.editingapp.media.effects

import android.graphics.Bitmap
import androidx.annotation.OptIn
import androidx.core.graphics.createBitmap
import androidx.media3.common.OverlaySettings
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.StaticOverlaySettings
import io.github.sophanitkeo.editingapp.core.gif.GifFile
import io.github.sophanitkeo.editingapp.core.gif.GifPlayer
import io.github.sophanitkeo.editingapp.media.GifSource

/**
 * Plays an animated GIF over a layer's frame, filling it: the GIF's frame for each moment, from [startUs] on the
 * timeline, over and over. Media3 gives a layer's effects each frame's moment of the timeline, in the preview and in
 * exports alike, so a frame of the GIF shows at the same moment in both.
 *
 * The GIF is read from [gifs] the first time it's drawn, on Media3's thread for effects; one that can't be read shows
 * nothing. Its picture goes to the GPU only when the frame changes.
 *
 * A paused preview shows the same composition on one player after another (see `PreviewController`), each released
 * before the next starts, so it's drawn from one thread at a time; where the GIF has got to carries over.
 */
@OptIn(UnstableApi::class)
class GifOverlay(private val gifs: GifSource, private val uri: String, private val startUs: Long) : BitmapOverlay() {

    private var frameSize: Size? = null
    private var gif: GifFile? = null
    private var read = false
    private var player: GifPlayer? = null
    private var bitmap: Bitmap? = null
    private var shownFrame = NO_FRAME

    @Synchronized
    override fun configure(videoSize: Size) {
        super.configure(videoSize)
        frameSize = videoSize
    }

    @Synchronized
    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val gif = gif() ?: return blank()
        val target = bitmap ?: createBitmap(gif.width, gif.height).also { bitmap = it }
        val index = gif.frameAt(presentationTimeUs - startUs)
        if (index != shownFrame) {
            val frames = player ?: GifPlayer(gif).also { player = it }
            target.setPixels(frames.frame(index), 0, gif.width, 0, 0, gif.width, gif.height)
            shownFrame = index
        }
        return target
    }

    /** Scaled to the frame: Media3 draws an overlay at its own size in pixels otherwise. */
    @Synchronized
    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
        val frame = frameSize ?: return super.getOverlaySettings(presentationTimeUs)
        val gif = gif()
        val width = gif?.width ?: BLANK_SIZE
        val height = gif?.height ?: BLANK_SIZE
        return StaticOverlaySettings.Builder()
            .setScale(frame.width / width.toFloat(), frame.height / height.toFloat())
            .build()
    }

    /** The GIF, read the first time it's asked for. */
    private fun gif(): GifFile? {
        if (!read) {
            gif = gifs.gif(uri)
            read = true
        }
        return gif
    }

    private fun blank(): Bitmap = bitmap ?: createBitmap(BLANK_SIZE, BLANK_SIZE).also { bitmap = it }

    private companion object {
        const val NO_FRAME = -1
        const val BLANK_SIZE = 1
    }
}
