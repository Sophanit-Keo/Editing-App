package io.github.sophanitkeo.editingapp.media

import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.model.Size
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FrameGrabberTest {
    @Test
    fun savesAFrameAsAJpeg() {
        val target = TestMedia.output("freeze.jpg")
        val size = runBlocking { FrameGrabber(TestMedia.context).grab(TestMedia.uri("landscape_30fps.mp4"), 1_000_000, target) }
        assertEquals(Size(320, 180), size)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(target.absolutePath, bounds)
        assertEquals(320, bounds.outWidth)
        assertEquals(180, bounds.outHeight)
    }

    @Test
    fun shrinksLargeFrames() {
        val target = TestMedia.output("small.jpg")
        val size = runBlocking {
            FrameGrabber(TestMedia.context).grab(TestMedia.uri("landscape_30fps.mp4"), 500_000, target, maxLongEdge = 160)
        }
        assertEquals(Size(160, 90), size)
    }
}
