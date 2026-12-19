package io.github.sophanitkeo.editingapp.media

import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.time.Duration

/**
 * How the preview keeps a paused frame right when something on it changes. Media3's compositor, which lays
 * picture-in-picture layers over the video, keeps the frames it has made through a seek, with the layers where they
 * were then: a paused layered preview shows its frame again on a new player, while a plain one seeks.
 */
@RunWith(AndroidJUnit4::class)
@OptIn(UnstableApi::class)
class PreviewControllerTest {
    private val players = FakePlayers()
    private val controller = PreviewController(players)
    private val composition = composition("file:///clip.mp4")
    private val otherComposition = composition("file:///other.mp4")

    @Test
    fun `a plain preview draws a paused frame again on the same player, with seeks`() {
        controller.show(composition, positionUs = 2_000_000)
        val player = players.last.apply { showFrame() }

        controller.redraw()
        idle()

        assertEquals("only the first player", 1, players.built.size)
        assertEquals(listOf(2_001L, 2_000L), player.seeks)
    }

    @Test
    fun `plain compositions share a player`() {
        controller.show(composition, positionUs = 0)
        val first = players.last
        controller.show(otherComposition, positionUs = 0)

        assertSame(first, players.last)
        assertSame(otherComposition, first.composition)
        assertFalse(first.released)
    }

    @Test
    fun `each layered composition gets a new player`() {
        controller.show(composition, positionUs = 0, layered = true)
        val first = players.last
        controller.show(otherComposition, positionUs = 1_000_000, layered = true)
        val second = players.last

        assertNotSame(first, second)
        assertTrue("the old one lets go of its decoders", first.released)
        assertTrue(second.layered)
        assertSame(otherComposition, second.composition)
        assertEquals(1_000L, second.currentPosition)
        assertEquals("prepared", Player.STATE_BUFFERING, second.playbackState)
        assertSame(second, controller.player.value)
    }

    @Test
    fun `layers coming and going swap the player`() {
        controller.show(composition, positionUs = 0)
        controller.show(composition, positionUs = 0, layered = true)
        assertTrue(players.last.layered)

        controller.show(composition, positionUs = 0)
        assertFalse(players.last.layered)
        assertEquals(3, players.built.size)
        assertEquals(listOf(true, true, false), players.built.map { it.released })
    }

    @Test
    fun `a paused layered frame is drawn again on a new player, at the same moment`() {
        controller.show(composition, positionUs = 2_000_000, layered = true)
        val old = players.last.apply { showFrame() }

        controller.redraw()
        assertSame("not straight away", old, players.last)
        idle()

        val renewed = players.last
        assertNotSame(old, renewed)
        assertTrue(old.released)
        assertEquals("no seeks: its compositor would show frames it made before them", emptyList<Long>(), old.seeks)
        assertTrue(renewed.layered)
        assertSame(composition, renewed.composition)
        assertEquals(2_000L, renewed.currentPosition)
        assertEquals(2_000_000L, controller.positionUs)
        assertEquals("prepared", Player.STATE_BUFFERING, renewed.playbackState)
        assertFalse("still paused", renewed.playWhenReady)
        assertSame(renewed, controller.player.value)
    }

    @Test
    fun `a finger's moves get a new player each time the last one's frame shows`() {
        controller.show(composition, positionUs = 0, layered = true)
        players.last.showFrame()
        val before = players.built.size

        repeat(5) { controller.redraw() }
        idle()
        assertEquals(before + 1, players.built.size)

        repeat(5) { controller.redraw() }
        idleFor(PreviewController.RENEW_INTERVAL_MS * 4)
        assertEquals("nothing more before its frame shows", before + 1, players.built.size)

        players.last.showFrame()
        idle()
        assertEquals("the moves meanwhile get one more", before + 2, players.built.size)

        players.last.showFrame()
        idleFor(PreviewController.RENEW_TIMEOUT_MS * 2)
        assertEquals("nothing moved since", before + 2, players.built.size)
    }

    @Test
    fun `new players come no closer together than the interval`() {
        controller.show(composition, positionUs = 0, layered = true)
        players.last.showFrame()
        val before = players.built.size
        controller.redraw()
        idle()
        players.last.showFrame()

        controller.redraw()
        idleFor(PreviewController.RENEW_INTERVAL_MS - 1)
        assertEquals(before + 1, players.built.size)
        idleFor(1)
        assertEquals(before + 2, players.built.size)
    }

    @Test
    fun `a playing layered preview draws new frames anyway`() {
        controller.show(composition, positionUs = 0, layered = true)
        players.last.showFrame()
        controller.play()
        val before = players.built.size

        controller.redraw()
        idleFor(PreviewController.RENEW_TIMEOUT_MS)

        assertEquals(before, players.built.size)
    }

    @Test
    fun `a stopped layered preview isn't drawn again until it's shown`() {
        controller.show(composition, positionUs = 0, layered = true)
        players.last.showFrame()
        controller.stop()
        val before = players.built.size

        controller.redraw()
        idleFor(PreviewController.RENEW_TIMEOUT_MS)

        assertEquals(before, players.built.size)
    }

    @Test
    fun `a paused seek in a layered preview shows the moment on a new player`() {
        controller.show(composition, positionUs = 0, layered = true)
        val old = players.last.apply { showFrame() }

        controller.seekTo(5_000_000)
        assertEquals("the playhead moves at once", listOf(5_000L), old.seeks)
        idle()

        val renewed = players.last
        assertNotSame(old, renewed)
        assertEquals(5_000L, renewed.currentPosition)
        assertEquals(5_000_000L, controller.positionUs)
    }

    @Test
    fun `a paused seek in a plain preview stays on its player`() {
        controller.show(composition, positionUs = 0)
        val player = players.last.apply { showFrame() }

        controller.seekTo(5_000_000)
        idleFor(PreviewController.RENEW_TIMEOUT_MS)

        assertEquals(1, players.built.size)
        assertEquals(listOf(5_000L), player.seeks)
    }

    @Test
    fun `scrubbing a layered preview seeks, and only the seek that ends it gets a new player`() {
        controller.show(composition, positionUs = 0, layered = true)
        val old = players.last.apply { showFrame() }
        val before = players.built.size

        controller.setScrubbing(true)
        listOf(1_000_000L, 2_000_000L, 3_000_000L).forEach(controller::seekTo)
        idleFor(PreviewController.RENEW_TIMEOUT_MS)
        assertEquals(before, players.built.size)
        assertEquals(listOf(1_000L, 2_000L, 3_000L), old.seeks)
        assertTrue(old.scrubbing)

        controller.setScrubbing(false)
        controller.seekTo(3_000_000)
        idle()
        assertEquals(before + 1, players.built.size)
        assertEquals(3_000L, players.last.currentPosition)
        assertFalse(players.last.scrubbing)
    }

    @Test
    fun `a new player made while scrubbing scrubs too`() {
        controller.setScrubbing(true)
        controller.show(composition, positionUs = 0, layered = true)

        assertTrue(players.last.scrubbing)
    }

    @Test
    fun `play straight after a seek doesn't wait for a new player`() {
        controller.show(composition, positionUs = 0, layered = true)
        val old = players.last.apply { showFrame() }
        val before = players.built.size

        controller.seekTo(4_000_000)
        controller.play()
        assertEquals("buffering the frame sought", Player.STATE_BUFFERING, old.playbackState)
        idleFor(PreviewController.RENEW_TIMEOUT_MS)

        assertEquals(before, players.built.size)
        assertTrue(old.playWhenReady)
        assertEquals(listOf(4_000L), old.seeks)
    }

    @Test
    fun `the preview doesn't look like it's loading while a new player draws the frame`() {
        controller.show(composition, positionUs = 0, layered = true)
        players.last.showFrame()
        assertTrue(controller.state.value.isReady)

        controller.redraw()
        idle()
        assertEquals(Player.STATE_BUFFERING, players.last.playbackState)
        assertTrue(controller.state.value.isReady)

        players.last.showFrame()
        assertTrue(controller.state.value.isReady)
    }

    @Test
    fun `a new player that never shows its frame looks like it's loading in the end`() {
        controller.show(composition, positionUs = 0, layered = true)
        players.last.showFrame()
        controller.redraw()
        idle()

        idleFor(PreviewController.RENEW_TIMEOUT_MS)

        assertFalse(controller.state.value.isReady)
    }

    @Test
    fun `a new player keeps the volume`() {
        controller.setVolume(0f)
        controller.show(composition, positionUs = 0, layered = true)
        players.last.showFrame()

        controller.redraw()
        idle()

        assertEquals(0f, players.last.volume, 0f)
    }

    @Test
    fun `a released preview draws nothing again`() {
        controller.show(composition, positionUs = 0, layered = true)
        players.last.showFrame()
        controller.release()
        val before = players.built.size

        controller.redraw()
        controller.seekTo(1_000_000)
        idleFor(PreviewController.RENEW_TIMEOUT_MS)

        assertEquals(before, players.built.size)
        assertTrue(players.last.released)
    }

    @Test
    fun `a frame counts as drawn once the player shows it`() {
        controller.show(composition, positionUs = 0, layered = true)
        idle()
        assertFalse("nothing on screen yet", controller.state.value.isCurrent)

        players.last.showFrame()
        val shown = controller.state.value
        assertTrue(shown.isCurrent)

        val version = controller.redraw()
        assertTrue(version > shown.drawnVersion)
        assertFalse(controller.state.value.isCurrent)
        idle()
        assertFalse("the new player hasn't shown it yet", controller.state.value.isCurrent)

        players.last.showFrame()
        assertEquals(version, controller.state.value.drawnVersion)
        assertTrue(controller.state.value.isCurrent)
    }

    @Test
    fun `a frame that was being drawn before the last change isn't the one asked for`() {
        controller.show(composition, positionUs = 0, layered = true)
        players.last.showFrame()
        val first = controller.redraw()
        idle()
        val second = controller.redraw()

        players.last.showFrame()
        assertEquals("the first change's frame", first, controller.state.value.drawnVersion)
        assertFalse(controller.state.value.isCurrent)

        idleFor(PreviewController.RENEW_INTERVAL_MS)
        players.last.showFrame()
        assertEquals(second, controller.state.value.drawnVersion)
        assertTrue(controller.state.value.isCurrent)
    }

    @Test
    fun `a seek in a layered preview is on screen once a new player shows it`() {
        controller.show(composition, positionUs = 0, layered = true)
        players.last.showFrame()

        controller.seekTo(3_000_000)
        assertFalse(controller.state.value.isCurrent)
        players.last.showFrame()
        assertFalse("the old player's frame is from before the seek", controller.state.value.isCurrent)

        idle()
        players.last.showFrame()
        assertTrue(controller.state.value.isCurrent)
    }

    @Test
    fun `a plain preview's seek is on screen once it shows`() {
        controller.show(composition, positionUs = 0)
        players.last.showFrame()

        controller.seekTo(3_000_000)
        assertFalse(controller.state.value.isCurrent)
        players.last.showFrame()
        assertTrue(controller.state.value.isCurrent)
    }

    @Test
    fun `playing frames are drawn as things are now`() {
        controller.show(composition, positionUs = 0, layered = true)
        players.last.showFrame()
        controller.play()
        idle()
        assertTrue(controller.state.value.isPlaying)

        val version = controller.redraw()
        assertTrue(controller.state.value.isCurrent)
        assertEquals(version, controller.state.value.drawnVersion)
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun idleFor(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun composition(uri: String): Composition {
        val item = EditedMediaItem.Builder(MediaItem.fromUri(uri)).setDurationUs(10_000_000).build()
        val sequence = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_VIDEO)).addItem(item).build()
        return Composition.Builder(listOf(sequence)).build()
    }

    /** Makes [FakePlayer]s, and keeps them in the order made. */
    private class FakePlayers : PreviewPlayers {
        val built = mutableListOf<FakePlayer>()
        val last: FakePlayer get() = built.last()

        override fun build(layered: Boolean): Player = FakePlayer(layered).also { built += it }

        override fun setComposition(player: Player, composition: Composition, startPositionMs: Long) =
            (player as FakePlayer).compose(composition, startPositionMs)

        override fun setScrubbing(player: Player, scrubbing: Boolean) {
            (player as FakePlayer).scrubbing = scrubbing
        }
    }

    /** A player for 10-second compositions, which keeps what it's asked to do. */
    private class FakePlayer(val layered: Boolean) : SimpleBasePlayer(Looper.getMainLooper()) {
        var composition: Composition? = null
            private set
        val seeks = mutableListOf<Long>()
        var scrubbing = false
        var released = false
            private set
        private var positionMs = 0L
        private var playing = false
        private var stateNow = Player.STATE_IDLE
        private var volumeNow = 1f
        private var firstFrame = false

        override fun getState(): State = State.Builder()
            .setAvailableCommands(Player.Commands.Builder().addAllCommands().build())
            .setPlaylist(listOf(MediaItemData.Builder("composition").setDurationUs(10_000_000).build()))
            .setPlaybackState(stateNow)
            .setPlayWhenReady(playing, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setContentPositionMs(positionMs)
            .setVolume(volumeNow)
            .setNewlyRenderedFirstFrame(firstFrame.also { firstFrame = false })
            .build()

        fun compose(composition: Composition, startPositionMs: Long) {
            this.composition = composition
            positionMs = startPositionMs
            invalidateState()
        }

        /** The frame its preparation or last seek brought shows: it's ready. */
        fun showFrame() {
            stateNow = Player.STATE_READY
            firstFrame = true
            invalidateState()
            shadowOf(Looper.getMainLooper()).idle()
        }

        override fun handlePrepare(): ListenableFuture<*> {
            stateNow = Player.STATE_BUFFERING
            return Futures.immediateVoidFuture()
        }

        override fun handleStop(): ListenableFuture<*> {
            stateNow = Player.STATE_IDLE
            return Futures.immediateVoidFuture()
        }

        override fun handleRelease(): ListenableFuture<*> {
            released = true
            return Futures.immediateVoidFuture()
        }

        override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
            seeks += positionMs
            this.positionMs = positionMs
            // As a real player does, it waits for the frame sought.
            if (stateNow != Player.STATE_IDLE) stateNow = Player.STATE_BUFFERING
            return Futures.immediateVoidFuture()
        }

        override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
            playing = playWhenReady
            return Futures.immediateVoidFuture()
        }

        override fun handleSetVolume(volume: Float, volumeOperationType: Int): ListenableFuture<*> {
            volumeNow = volume
            return Futures.immediateVoidFuture()
        }
    }
}
