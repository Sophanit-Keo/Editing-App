package io.github.sophanitkeo.editingapp.media

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.model.MediaKind
import io.github.sophanitkeo.editingapp.data.MediaProbe
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Reads real files with the phone's media framework. */
@RunWith(AndroidJUnit4::class)
class MediaProbeDeviceTest {
    private val probe = MediaProbe(TestMedia.context)

    private fun probe(name: String) = checkNotNull(runBlocking { probe.probe(Uri.parse(TestMedia.uri(name))) }) {
        "Couldn't read $name"
    }

    @Test
    fun readsVideos() {
        val landscape = probe("landscape_30fps.mp4")
        assertEquals(MediaKind.VIDEO, landscape.kind)
        assertEquals(2_000_000.0, landscape.durationUs.toDouble(), 50_000.0)
        assertEquals(320, landscape.info.width)
        assertEquals(180, landscape.info.height)
        assertEquals(30f, landscape.info.frameRate, 1f)
        assertTrue(landscape.info.hasAudio)

        val portrait = probe("portrait_60fps.mp4")
        assertEquals(180, portrait.info.displayWidth)
        assertEquals(320, portrait.info.displayHeight)
        assertEquals(60f, portrait.info.frameRate, 1f)
    }

    @Test
    fun readsPhotos() {
        val still = probe("still.jpg")
        assertEquals(MediaKind.IMAGE, still.kind)
        assertEquals(320, still.info.width)
        assertEquals(240, still.info.height)
    }
}
