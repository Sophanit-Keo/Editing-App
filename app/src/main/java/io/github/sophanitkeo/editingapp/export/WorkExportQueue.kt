package io.github.sophanitkeo.editingapp.export

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Runs exports with WorkManager: one export at a time per project, kept alive by a foreground notification. */
class WorkExportQueue(context: Context) : ExportQueue {
    private val workManager = WorkManager.getInstance(context.applicationContext)

    override fun latest(projectId: String): Flow<ExportRun?> =
        workManager.getWorkInfosForUniqueWorkFlow(workName(projectId))
            .map { infos -> infos.lastOrNull()?.let { ExportRun(it.id.toString(), statusOf(it)) } }
            .distinctUntilChanged()

    override fun start(projectId: String): String {
        val request = OneTimeWorkRequestBuilder<ExportWorker>()
            .setInputData(workDataOf(ExportWorker.KEY_PROJECT_ID to projectId))
            // Start right away. A phone that's out of quota for fast jobs still runs it, a little later.
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        workManager.enqueueUniqueWork(workName(projectId), ExistingWorkPolicy.KEEP, request)
        return request.id.toString()
    }

    override fun cancel(projectId: String) {
        workManager.cancelUniqueWork(workName(projectId))
    }

    companion object {
        fun workName(projectId: String): String = "export-$projectId"

        fun statusOf(info: WorkInfo): ExportStatus = when (info.state) {
            WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> ExportStatus.Running()
            WorkInfo.State.RUNNING -> ExportStatus.Running(
                info.progress.getFloat(ExportWorker.KEY_PROGRESS, -1f).takeIf { it >= 0f },
            )
            WorkInfo.State.SUCCEEDED -> ExportStatus.Done(
                SavedVideo(
                    uri = info.outputData.getString(ExportWorker.KEY_URI),
                    displayName = info.outputData.getString(ExportWorker.KEY_NAME).orEmpty(),
                ),
            )
            WorkInfo.State.FAILED -> ExportStatus.Failed(
                ExportFailure.entries.firstOrNull { it.name == info.outputData.getString(ExportWorker.KEY_FAILURE) }
                    ?: ExportFailure.UNKNOWN,
            )
            WorkInfo.State.CANCELLED -> ExportStatus.Idle
        }
    }
}
