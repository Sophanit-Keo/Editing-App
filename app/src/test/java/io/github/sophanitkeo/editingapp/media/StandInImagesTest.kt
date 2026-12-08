package io.github.sophanitkeo.editingapp.media

import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sophanitkeo.editingapp.core.model.AspectRatio
import io.github.sophanitkeo.editingapp.core.model.CanvasSpec
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.timeline.TimelineMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.net.URI

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class StandInImagesTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val start = Clip.video("start", "content://media/start", 4_000_000)
    private val finish = Clip.video("finish", "content://media/finish", 6_000_000).copy(speed = 0.5f)
    private val project = VideoProject(
        id = "p",
        name = "Finish",
        createdAtEpochMs = 0,
        updatedAtEpochMs = 0,
        canvas = CanvasSpec(aspect = AspectRatio.RATIO_4_5),
        clips = listOf(start, finish),
    )

    @Test
    fun `a missing clip plays as a still shaped like the canvas, just as long`() {
        val images = StandInImages(File(tmp.root, "stand-ins"))

        val shown = images.apply(project, setOf(finish.uri))

        assertEquals(start, shown.clips[0])
        val standIn = shown.clips[1]
        assertEquals(TimelineMath.durationUs(finish), TimelineMath.durationUs(standIn))
        assertEquals(MediaInfo(80, 100), standIn.media)
        val image = BitmapFactory.decodeFile(File(URI(standIn.uri)).path)
        assertEquals(80 to 100, image.width to image.height)
    }

    @Test
    fun `the still is made once, and again after the cache is cleared`() {
        val images = StandInImages(File(tmp.root, "stand-ins"))
        val file = File(URI(images.apply(project, setOf(finish.uri)).clips[1].uri))
        val made = file.lastModified()

        images.apply(project, setOf(start.uri))
        assertEquals(made, file.lastModified())

        tmp.root.resolve("stand-ins").deleteRecursively()
        images.apply(project, setOf(start.uri))
        assertTrue(file.isFile)
    }

    @Test
    fun `with nothing missing, or no room for the still, the project plays as it is`() {
        val images = StandInImages(File(tmp.root, "stand-ins"))
        assertSame(project, images.apply(project, emptySet()))

        // A file where the folder should be: the still can't be written.
        val blocked = tmp.newFile("blocked")
        assertSame(project, StandInImages(blocked).apply(project, setOf(finish.uri)))
    }
}
