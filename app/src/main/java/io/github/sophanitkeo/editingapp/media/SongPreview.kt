package io.github.sophanitkeo.editingapp.media

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Plays a song on its own, to hear it before choosing it. Used from the main thread. */
interface SongPreview {
    /** The URI of the song playing, or null when none is. */
    val playing: StateFlow<String?>

    /** Plays the song at [uri] from [startUs], in place of any song playing. */
    fun play(uri: String, startUs: Long = 0)

    fun stop()

    /** Frees the player. */
    fun release()
}

/**
 * A [SongPreview] on Media3's ExoPlayer, made when the first song plays. It takes the audio focus, so other apps'
 * music pauses, and it stops when that comes back to them, or when headphones are unplugged.
 */
class PlayerSongPreview(private val context: Context) : SongPreview {
    private val _playing = MutableStateFlow<String?>(null)
    override val playing: StateFlow<String?> = _playing.asStateFlow()

    private var player: ExoPlayer? = null

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) _playing.value = null
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady) _playing.value = null
        }

        override fun onPlayerError(error: PlaybackException) {
            _playing.value = null
        }
    }

    override fun play(uri: String, startUs: Long) {
        val player = player ?: ExoPlayer.Builder(context)
            .setAudioAttributes(MUSIC, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .also {
                it.addListener(listener)
                player = it
            }
        player.setMediaItem(MediaItem.fromUri(uri), startUs / 1_000)
        player.prepare()
        player.play()
        _playing.value = uri
    }

    override fun stop() {
        player?.stop()
        _playing.value = null
    }

    override fun release() {
        player?.release()
        player = null
        _playing.value = null
    }

    private companion object {
        val MUSIC: AudioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
    }
}
