package io.github.sophanitkeo.editingapp.media

import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.time.Duration

/**
 * Drawing a paused frame again, as the preview does when a layer moves or a look changes while it's paused: ExoPlayer
 * skips a seek to where it already is, so these check that each redraw really seeks, and that redraws keep up with a
 * finger without piling up.
 */
@RunWith(AndroidJUnit4::class)
@OptIn(UnstableApi::class)
class PausedRedrawTest {
    private val player = FakePlayer()
    private var waitingChanges = 0
    private val redraw = PausedRedraw(Handler(Looper.getMainLooper()), onWaitingChanged = { waitingChanges++ })
        .apply { attach(player) }

    @Test
    fun `a redraw seeks a millisecond away and back to where it was`() {
        redraw.request()

        assertEquals(listOf(1_501L, 1_500L), player.seeks)
        assertEquals(1_500L, player.currentPosition)
        assertTrue("waits for the frame", redraw.isWaiting)
        assertEquals(1, waitingChanges)
    }

    @Test
    fun `the first seek stays inside the video`() {
        assertEquals("ahead from the start", 1L, PausedRedraw.awayFrom(0, 10_000))
        assertEquals("ahead, staying in a clip that starts there", 4_001L, PausedRedraw.awayFrom(4_000, 10_000))
        assertEquals("back at the end", 9_999L, PausedRedraw.awayFrom(10_000, 10_000))
        assertEquals("back just before it", 9_998L, PausedRedraw.awayFrom(9_999, 10_000))
        assertEquals("ahead when the length isn't known", 1_501L, PausedRedraw.awayFrom(1_500, C.TIME_UNSET))
    }

    @Test
    fun `nothing to redraw while playing`() {
        player.play()
        redraw.request()

        assertEquals(emptyList<Long>(), player.seeks)
        assertFalse(redraw.isWaiting)
    }

    @Test
    fun `changes while a frame is coming get one more redraw once it shows`() {
        redraw.request()
        repeat(5) { redraw.request() }
        idleFor(PausedRedraw.INTERVAL_MS * 3)
        assertEquals("nothing more before the frame shows", 2, player.seeks.size)

        player.showFrame()
        assertEquals("all the changes in one redraw", listOf(1_501L, 1_500L, 1_501L, 1_500L), player.seeks)
        assertTrue(redraw.isWaiting)

        player.showFrame()
        idleFor(PausedRedraw.TIMEOUT_MS * 2)
        assertEquals("nothing changed since", 4, player.seeks.size)
        assertFalse(redraw.isWaiting)
    }

    @Test
    fun `redraws are spaced out`() {
        redraw.request()
        player.showFrame()
        redraw.request()
        assertEquals(2, player.seeks.size)

        idleFor(PausedRedraw.INTERVAL_MS - 1)
        assertEquals(2, player.seeks.size)
        idleFor(1)
        assertEquals(4, player.seeks.size)
    }

    @Test
    fun `a frame that never comes holds the next redraw back only so long`() {
        redraw.request()
        redraw.request()

        idleFor(PausedRedraw.TIMEOUT_MS - 1)
        assertEquals(2, player.seeks.size)
        idleFor(1)
        assertEquals(4, player.seeks.size)
    }

    @Test
    fun `cancelling forgets the redraws asked for`() {
        redraw.request()
        redraw.request()
        redraw.cancel()
        assertFalse(redraw.isWaiting)

        player.showFrame()
        idleFor(PausedRedraw.TIMEOUT_MS * 2)
        assertEquals(2, player.seeks.size)
    }

    @Test
    fun `a new player takes over`() {
        val next = FakePlayer()
        redraw.request()
        redraw.attach(next)
        assertFalse("the old player's frame isn't waited for", redraw.isWaiting)

        idleFor(PausedRedraw.INTERVAL_MS)
        redraw.request()
        player.showFrame()
        assertEquals(2, player.seeks.size)
        assertEquals(listOf(1_501L, 1_500L), next.seeks)
    }

    @Test
    fun `the preview doesn't look like it's loading while a frame is drawn again`() {
        player.buffer()

        assertTrue(PreviewState.of(player, redrawing = true).isReady)
        assertFalse("a seek of the user's, or the start, shows it loading", PreviewState.of(player).isReady)
    }

    private fun idleFor(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    /** A paused player 1.5 s into a 10-second video, which keeps the seeks it's asked for. */
    private class FakePlayer : SimpleBasePlayer(Looper.getMainLooper()) {
        val seeks = mutableListOf<Long>()
        private var positionMs = 1_500L
        private var playing = false
        private var stateNow = Player.STATE_READY
        private var firstFrame = false

        override fun getState(): State = State.Builder()
            .setAvailableCommands(Player.Commands.Builder().addAllCommands().build())
            .setPlaylist(listOf(MediaItemData.Builder("video").setDurationUs(10_000_000).build()))
            .setPlaybackState(stateNow)
            .setPlayWhenReady(playing, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setContentPositionMs(positionMs)
            .setNewlyRenderedFirstFrame(firstFrame.also { firstFrame = false })
            .build()

        override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
            seeks += positionMs
            this.positionMs = positionMs
            return Futures.immediateVoidFuture()
        }

        override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
            playing = playWhenReady
            return Futures.immediateVoidFuture()
        }

        /** The frame the last seek brought shows on screen. */
        fun showFrame() {
            firstFrame = true
            invalidateState()
            shadowOf(Looper.getMainLooper()).idle()
        }

        fun buffer() {
            stateNow = Player.STATE_BUFFERING
            invalidateState()
        }
    }
}
