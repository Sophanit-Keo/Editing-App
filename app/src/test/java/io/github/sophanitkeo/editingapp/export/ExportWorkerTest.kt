package io.github.sophanitkeo.editingapp.export

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker.Result
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.work.workDataOf
import io.github.sophanitkeo.editingapp.core.model.Clip
import io.github.sophanitkeo.editingapp.core.model.MediaInfo
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.render.RenderPlan
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class ExportWorkerTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val exportedAt = 1_765_000_000_000L
    private val project = VideoProject(
        id = "p1",
        name = "Club final",
        createdAtEpochMs = 0,
        updatedAtEpochMs = 0,
        clips = listOf(Clip.video("a", "content://media/a", 10_000_000, MediaInfo(1920, 1080, frameRate = 30f, hasAudio = true))),
    )
    private val galleryUri = "content://media/external/video/media/7"

    private var renderedPlan: RenderPlan? = null
    private var renderedProject: VideoProject? = null
    private var renderedFile: File? = null
    private val progress = mutableListOf<Float>()
    private val saved = mutableListOf<Pair<String, String>>()

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
    }

    private fun deps(
        render: suspend (RenderPlan, File, (Float) -> Unit) -> Unit = { plan, output, onProgress ->
            renderedPlan = plan
            renderedFile = output
            onProgress(0.5f)
            output.writeText("video")
            onProgress(1f)
        },
        save: suspend (File, String) -> SavedVideo = { file, name ->
            saved += name to file.readText()
            SavedVideo(galleryUri, name)
        },
        freeSpaceBytes: Long = Long.MAX_VALUE,
    ) = ExportDependencies(
        loadProject = { id -> project.takeIf { it.id == id } },
        render = { project, plan, output, onProgress ->
            renderedProject = project
            render(plan, output) {
                progress += it
                onProgress(it)
            }
        },
        save = save,
        workDir = File(tmp.root, "exports"),
        freeSpaceBytes = { freeSpaceBytes },
        now = { exportedAt },
    )

    private fun worker(deps: ExportDependencies, projectId: String = "p1"): ExportWorker =
        TestListenableWorkerBuilder<ExportWorker>(context)
            .setInputData(workDataOf(ExportWorker.KEY_PROJECT_ID to projectId))
            .setWorkerFactory(
                object : WorkerFactory() {
                    override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters) =
                        ExportWorker(appContext, workerParameters, deps)
                },
            )
            .build()

    private fun failure(reason: ExportFailure): Result = Result.failure(workDataOf(ExportWorker.KEY_FAILURE to reason.name))

    private fun postedTitles(): List<String?> =
        shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications
            .map { it.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() }

    @Test
    fun `renders the project, saves it to the gallery and says where it went`() = runTest {
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

        val result = worker(deps()).doWork()

        val name = ExportNames.video("Club final", exportedAt)
        assertEquals(Result.success(workDataOf(ExportWorker.KEY_URI to galleryUri, ExportWorker.KEY_NAME to name)), result)
        assertEquals(listOf(name to "video"), saved)
        // The project's own settings: 1080p, 9:16, 30 fps.
        val plan = renderedPlan!!
        assertEquals(1080 to 1920, plan.width to plan.height)
        assertEquals(30, plan.maxFrameRate)
        assertEquals(10_000_000L, plan.durationUs)
        // The project goes along too, for the overlays drawn over the clips.
        assertEquals(project, renderedProject)
        assertEquals(listOf(0.5f, 1f), progress)
        // The working copy is gone once the gallery has the video.
        assertFalse(renderedFile!!.exists())
        assertEquals(listOf<String?>("Your video is ready"), postedTitles())
    }

    @Test
    fun `without notification permission, the export still finishes`() = runTest {
        val result = worker(deps()).doWork()

        assertTrue(result is Result.Success)
        assertTrue(postedTitles().isEmpty())
    }

    @Test
    fun `a project that's gone fails without rendering`() = runTest {
        val result = worker(deps(), projectId = "gone").doWork()

        assertEquals(failure(ExportFailure.PROJECT_MISSING), result)
        assertNull(renderedPlan)
    }

    @Test
    fun `a render error fails with its reason and leaves no file behind`() = runTest {
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val deps = deps(render = { _, output, _ ->
            renderedFile = output
            output.writeText("half a video")
            throw ExportError(ExportFailure.ENCODER)
        })

        val result = worker(deps).doWork()

        assertEquals(failure(ExportFailure.ENCODER), result)
        assertFalse(renderedFile!!.exists())
        assertTrue(saved.isEmpty())
        assertEquals(listOf<String?>("“Club final” didn't export"), postedTitles())
    }

    @Test
    fun `too little free space fails before rendering`() = runTest {
        // 10 s at 1080p is about 8 MB; the check wants room for two copies and some to spare.
        val result = worker(deps(freeSpaceBytes = 20_000_000)).doWork()

        assertEquals(failure(ExportFailure.STORAGE), result)
        assertNull(renderedPlan)
    }

    @Test
    fun `a gallery that won't take the video fails as a storage problem`() = runTest {
        val result = worker(deps(save = { _, _ -> throw IOException("No space left on device") })).doWork()

        assertEquals(failure(ExportFailure.STORAGE), result)
        assertFalse(renderedFile!!.exists())
    }

    @Test
    fun `unexpected errors fail without crashing the app`() = runTest {
        val result = worker(deps(render = { _, _, _ -> throw IllegalStateException("codec gone") })).doWork()

        assertEquals(failure(ExportFailure.UNKNOWN), result)
    }
}
