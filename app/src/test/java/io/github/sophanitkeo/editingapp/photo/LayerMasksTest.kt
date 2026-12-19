package io.github.sophanitkeo.editingapp.photo

import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.feature.photoeditor.SamplePhoto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.nio.ByteBuffer

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class LayerMasksTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val uri = "content://photos/runner"
    private val mask = SamplePhoto.runnerMask(200, 150)
    private var looks = 0

    private val decode: suspend (String, Int) -> DecodedPhoto? = { _, _ -> DecodedPhoto(createBitmap(200, 150), NormalizedRect.FULL) }

    private fun masks(
        masker: SubjectMasker = SubjectMasker {
            looks++
            SubjectMask.Found(mask)
        },
        decode: suspend (String, Int) -> DecodedPhoto? = this.decode,
    ) = LayerMasks(masker, decode, projectDir = { File(folder.root, it) }, io = Dispatchers.Unconfined)

    private fun Bitmap.alphas(): ByteArray = ByteBuffer.allocate(rowBytes * height).also(::copyPixelsToBuffer).array()

    @Test
    fun `a person found is kept with the project, and read back without looking again`() = runTest {
        val found = masks().find("p1", uri)

        assertTrue(found is SubjectMask.Found)
        assertEquals(1, looks)
        // In a new session, the person is read from the project's folder, just as found.
        val later = masks()
        val kept = checkNotNull(later.kept("p1", uri))
        assertEquals(200 to 150, kept.width to kept.height)
        assertArrayEquals(mask.alphas(), kept.alphas())
        assertTrue(later.find("p1", uri) is SubjectMask.Found)
        assertEquals(1, looks)
        // Another project, or another photo, hasn't got them.
        assertNull(later.kept("p2", uri))
        assertNull(later.kept("p1", "content://photos/other"))
    }

    @Test
    fun `while the app runs, a person found is at hand`() = runTest {
        val masks = LayerMasks(SubjectMasker { SubjectMask.Found(mask) }, decode)
        masks.find("p1", uri)
        assertSame(mask, masks.kept("p1", uri))
    }

    @Test
    fun `nothing is kept when nobody is found, or the tool isn't ready`() = runTest {
        val results = ArrayDeque(listOf(SubjectMask.NotReady, SubjectMask.NoSubject))
        val masks = masks(masker = { results.removeFirst() })

        assertEquals(SubjectMask.NotReady, masks.find("p1", uri))
        assertEquals(SubjectMask.NoSubject, masks.find("p1", uri))
        assertNull(masks.kept("p1", uri))
        assertTrue(File(folder.root, "p1/${LayerMasks.FOLDER}").listFiles().isNullOrEmpty())
    }

    @Test
    fun `a photo that can't be read, or a tool that fails, finds nobody`() = runTest {
        assertEquals(SubjectMask.Failed, masks(decode = { _, _ -> null }).find("p1", uri))
        assertEquals(SubjectMask.Failed, masks(masker = { error("Google Play services went away") }).find("p1", uri))
    }
}
