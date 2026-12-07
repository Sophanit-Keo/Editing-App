package io.github.sophanitkeo.editingapp.export

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.sophanitkeo.editingapp.EditingApp
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.render.ExportMath
import io.github.sophanitkeo.editingapp.core.render.RenderPlan
import io.github.sophanitkeo.editingapp.core.render.RenderPlanner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt

/** What an export needs from the rest of the app. Tests pass stand-ins. */
class ExportDependencies(
    val loadProject: suspend (projectId: String) -> VideoProject?,
    /**
     * Renders the project, as planned, to an MP4 file, reporting progress from 0 to 1. Throws [ExportError] when it
     * can't. The plan covers the clips; the project also has the overlays drawn over them.
     */
    val render: suspend (project: VideoProject, plan: RenderPlan, output: File, onProgress: (Float) -> Unit) -> Unit,
    /** Copies the file into the gallery. Throws IOException when it can't. */
    val save: suspend (file: File, displayName: String) -> SavedVideo,
    /** Folder for the video while it's being made. */
    val workDir: File,
    /** Space the export may use in [workDir], counting cached files Android would clear to make room. */
    val freeSpaceBytes: () -> Long,
    val now: () -> Long = System::currentTimeMillis,
)

/**
 * Exports a saved project to the gallery: renders it to a file in [ExportDependencies.workDir], copies that into the
 * gallery, and deletes it. Runs as a foreground service with a progress notification, so it goes on when the app
 * leaves the screen; the notification's Cancel action stops it.
 */
class ExportWorker(
    context: Context,
    params: WorkerParameters,
    private val deps: ExportDependencies,
) : CoroutineWorker(context, params) {

    /** The constructor WorkManager calls. */
    constructor(context: Context, params: WorkerParameters) :
        this(context, params, (context.applicationContext as EditingApp).container.exportDependencies)

    private val projectId: String = inputData.getString(KEY_PROJECT_ID).orEmpty()
    private val notifications = ExportNotifications(applicationContext)
    private var canShowProgress = true

    /** Asked for before [doWork] when WorkManager starts the export as a foreground service itself. */
    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo(projectName = null, percent = null)

    override suspend fun doWork(): Result {
        notifications.clearResult(projectId)
        val project = try {
            deps.loadProject(projectId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't read project $projectId", e)
            null
        }
        if (project == null || project.clips.isEmpty()) return failed(ExportFailure.PROJECT_MISSING, project?.name)

        showProgress(project.name, percent = null)
        val plan = RenderPlanner.plan(project)
        // The video is made in the work folder, then copied into the gallery: room for two copies, with some to spare.
        // The folder must exist first: the space of a missing one reads as none.
        deps.workDir.mkdirs()
        val estimate = ExportMath.estimatedFileSizeBytes(plan.durationUs, plan.videoBitrateBps)
        if (deps.freeSpaceBytes() < estimate * 2 + SPARE_SPACE_BYTES) {
            Log.w(TAG, "Not enough space for about $estimate bytes")
            return failed(ExportFailure.STORAGE, project.name)
        }

        val output = File(deps.workDir, "$id.mp4")
        try {
            renderWithProgress(project, plan, output)
            val video = deps.save(output, ExportNames.video(project.name, deps.now()))
            notifications.showDone(projectId, project.name, video)
            return Result.success(workDataOf(KEY_URI to video.uri, KEY_NAME to video.displayName))
        } catch (e: CancellationException) {
            throw e
        } catch (e: ExportError) {
            Log.w(TAG, "Export of $projectId failed: ${e.failure}", e)
            return failed(e.failure, project.name)
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't save the export of $projectId", e)
            return failed(ExportFailure.STORAGE, project.name)
        } catch (e: Exception) {
            Log.e(TAG, "Export of $projectId failed", e)
            return failed(ExportFailure.UNKNOWN, project.name)
        } finally {
            output.delete()
        }
    }

    /** Renders, passing progress to the app and the notification a few times a second. */
    private suspend fun renderWithProgress(project: VideoProject, plan: RenderPlan, output: File) = coroutineScope {
        val progress = MutableStateFlow<Float?>(null)
        val reporter = launch {
            var reported: Float? = null
            while (true) {
                val current = progress.value
                if (current != null && current != reported) {
                    reported = current
                    setProgress(workDataOf(KEY_PROGRESS to current))
                    showProgress(project.name, (current * 100).roundToInt().coerceIn(0, 100))
                }
                delay(PROGRESS_INTERVAL_MS)
            }
        }
        try {
            deps.render(project, plan, output) { progress.value = it.coerceIn(0f, 1f) }
        } finally {
            reporter.cancel()
        }
    }

    private suspend fun showProgress(projectName: String, percent: Int?) {
        if (!canShowProgress) return
        try {
            setForeground(foregroundInfo(projectName, percent))
        } catch (e: IllegalStateException) {
            // Android 12+ refuses foreground services started from the background. The export still runs, as a job.
            Log.w(TAG, "Can't show the export's progress", e)
            canShowProgress = false
        }
    }

    private fun foregroundInfo(projectName: String?, percent: Int?): ForegroundInfo {
        val notification = notifications.progress(id, projectName, percent)
        val notificationId = ExportNotifications.progressId(projectId)
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM ->
                ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else -> ForegroundInfo(notificationId, notification)
        }
    }

    private fun failed(failure: ExportFailure, projectName: String?): Result {
        notifications.showFailed(projectId, projectName, failure)
        return Result.failure(workDataOf(KEY_FAILURE to failure.name))
    }

    companion object {
        private const val TAG = "ExportWorker"

        const val KEY_PROJECT_ID: String = "project_id"
        const val KEY_PROGRESS: String = "progress"
        const val KEY_URI: String = "uri"
        const val KEY_NAME: String = "name"
        const val KEY_FAILURE: String = "failure"

        private const val PROGRESS_INTERVAL_MS = 500L
        private const val SPARE_SPACE_BYTES = 50L * 1024 * 1024
    }
}
