package io.github.sophanitkeo.editingapp.feature.photoeditor

import android.graphics.RectF
import androidx.core.graphics.createBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.model.ImageOverlay
import io.github.sophanitkeo.editingapp.core.photo.ImageLayers
import io.github.sophanitkeo.editingapp.render.LayerPicture
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class LayerPictureCacheTest {
    private val a = ImageLayers.create("a", "content://photos/a", 400, 300)
    private val b = ImageLayers.create("b", "content://photos/b", 300, 400)

    /** What was asked to be made: each layer as it was, and the picture's long edge. */
    private val made = mutableListOf<Pair<ImageOverlay, Int>>()

    private fun picture() = LayerPicture(createBitmap(4, 3), RectF(0f, 0f, 4f, 3f))

    @Test
    fun `pictures are made in the background, and only again when the layer looks different`() = runTest {
        val cache = LayerPictureCache(this) { layer, longEdge ->
            made += layer to longEdge
            picture()
        }
        cache.update(listOf(a))
        assertNull(cache.picture(a))

        advanceUntilIdle()
        assertNotNull(cache.picture(a))
        assertTrue(cache.version.value > 0)
        assertEquals(listOf(LayerPictureCache.LONG_EDGE), made.map { it.second })

        // Moved, turned or faded, it looks the same.
        val version = cache.version.value
        cache.update(listOf(a.copy(transform = a.transform.copy(centerX = 0.2f, rotationDegrees = 30f), opacity = 0.5f)))
        advanceUntilIdle()
        assertEquals(1, made.size)
        assertEquals(version, cache.version.value)

        // Framed, it doesn't; scaled up a lot, it gets a sharper picture.
        cache.update(listOf(a.copy(border = 0.02f)))
        advanceUntilIdle()
        cache.update(listOf(a.copy(border = 0.02f, transform = a.transform.copy(scale = 2f))))
        advanceUntilIdle()
        assertEquals(
            listOf(LayerPictureCache.LONG_EDGE, LayerPictureCache.LONG_EDGE, LayerPictureCache.LARGE_LONG_EDGE),
            made.map { it.second },
        )
    }

    @Test
    fun `changes made while a picture is made wait for it, and only the latest is made`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val cache = LayerPictureCache(this) { layer, longEdge ->
            made += layer to longEdge
            gate.await()
            picture()
        }
        cache.update(listOf(a))
        runCurrent()
        // A slider dragged meanwhile.
        for (border in listOf(0.01f, 0.02f, 0.03f)) cache.update(listOf(a.copy(border = border)))
        runCurrent()
        assertEquals(1, made.size)

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf(0f, 0.03f), made.map { it.first.border })
        assertNotNull(cache.picture(a))
    }

    @Test
    fun `while a new picture is made, the last one shows`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val first = picture()
        val cache = LayerPictureCache(this) { layer, _ ->
            if (layer.border > 0f) gate.await()
            if (layer.border > 0f) picture() else first
        }
        cache.update(listOf(a))
        advanceUntilIdle()
        cache.update(listOf(a.copy(border = 0.02f)))
        runCurrent()
        assertSame(first, cache.picture(a))
        gate.complete(Unit)
        advanceUntilIdle()
        assertTrue(cache.picture(a) !== first)
    }

    @Test
    fun `a photo that can't be read is said so, and tried again when asked`() = runTest {
        var readable = false
        var tries = 0
        val cache = LayerPictureCache(this) { _, _ ->
            tries++
            if (readable) picture() else null
        }
        cache.update(listOf(a, b.copy(sourceUri = "content://photos/gone")))
        advanceUntilIdle()
        assertEquals(setOf("a", "b"), cache.unreadable.value)
        assertEquals(2, tries)

        // Nothing changed: it isn't tried again and again.
        cache.update(listOf(a, b.copy(sourceUri = "content://photos/gone")))
        advanceUntilIdle()
        assertEquals(2, tries)

        // Back, as when the app comes to the front again.
        readable = true
        cache.retryUnreadable()
        advanceUntilIdle()
        assertEquals(emptySet<String>(), cache.unreadable.value)
        assertNotNull(cache.picture(a))
    }

    @Test
    fun `a photo found gone loses its picture until it's back`() = runTest {
        var readable = true
        val cache = LayerPictureCache(this) { _, _ -> if (readable) picture() else null }
        cache.update(listOf(a, b))
        advanceUntilIdle()
        val version = cache.version.value

        // Deleted while the app was away.
        readable = false
        cache.markUnreadable(listOf("b", "gone"))
        assertEquals(setOf("b"), cache.unreadable.value)
        assertNull(cache.picture(b))
        assertNotNull(cache.picture(a))
        assertTrue(cache.version.value > version)
        // It isn't tried again on every change.
        cache.update(listOf(a, b))
        advanceUntilIdle()
        assertNull(cache.picture(b))

        readable = true
        cache.retryUnreadable()
        advanceUntilIdle()
        assertNotNull(cache.picture(b))
        assertEquals(emptySet<String>(), cache.unreadable.value)
    }

    @Test
    fun `layers taken away are forgotten, even while their pictures are made`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val cache = LayerPictureCache(this) { layer, longEdge ->
            made += layer to longEdge
            if (layer.id == "b") gate.await()
            picture()
        }
        cache.update(listOf(a, b))
        runCurrent()
        assertNotNull(cache.picture(a))

        // b goes before its picture is made: it never shows.
        cache.update(listOf(a))
        gate.complete(Unit)
        advanceUntilIdle()
        assertNull(cache.picture(b))

        cache.update(emptyList())
        assertNull(cache.picture(a))
        // Back again, as after an undo, it's made again.
        cache.update(listOf(a))
        advanceUntilIdle()
        assertNotNull(cache.picture(a))
        assertEquals(listOf("a", "b", "a"), made.map { it.first.id })
    }
}
