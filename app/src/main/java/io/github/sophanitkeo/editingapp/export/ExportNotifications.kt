package io.github.sophanitkeo.editingapp.export

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.work.WorkManager
import io.github.sophanitkeo.editingapp.MainActivity
import io.github.sophanitkeo.editingapp.R
import java.util.UUID

/** The notifications of an export: its progress while it runs, then the result. */
class ExportNotifications(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    /** The ongoing notification that keeps an export running. [percent] is null until it has begun. */
    fun progress(workId: UUID, projectName: String?, percent: Int?): Notification {
        createChannels()
        val cancel = WorkManager.getInstance(context).createCancelPendingIntent(workId)
        return NotificationCompat.Builder(context, CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(
                if (projectName == null) {
                    context.getString(R.string.notification_exporting_video)
                } else {
                    context.getString(R.string.notification_exporting, projectName)
                },
            )
            .apply { if (percent != null) setContentText(context.getString(R.string.export_percent, percent)) }
            .setProgress(100, percent ?: 0, percent == null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openApp())
            .addAction(0, context.getString(R.string.action_cancel), cancel)
            .build()
    }

    fun showDone(projectId: String, projectName: String, video: SavedVideo) {
        createChannels()
        val id = resultId(projectId)
        val uri = video.uri?.toUri()
        val builder = NotificationCompat.Builder(context, CHANNEL_RESULT)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notification_export_done))
            .setContentText(context.getString(R.string.notification_export_done_body, projectName))
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
        if (uri == null) {
            builder.setContentIntent(openApp())
        } else {
            val share = MediaIntents.share(uri, VIDEO_MIME_TYPE, null)
            builder.setContentIntent(activity(id, MediaIntents.view(uri, VIDEO_MIME_TYPE)))
            builder.addAction(0, context.getString(R.string.action_share), activity(id + 1, share))
        }
        post(id, builder.build())
    }

    fun showFailed(projectId: String, projectName: String?, failure: ExportFailure) {
        createChannels()
        val id = resultId(projectId)
        val notification = NotificationCompat.Builder(context, CHANNEL_RESULT)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(
                if (projectName == null) {
                    context.getString(R.string.export_failed_title)
                } else {
                    context.getString(R.string.notification_export_failed, projectName)
                },
            )
            .setContentText(context.getString(failure.message))
            .setStyle(NotificationCompat.BigTextStyle().bigText(context.getString(failure.message)))
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .setContentIntent(openApp())
            .setAutoCancel(true)
            .build()
        post(id, notification)
    }

    /** Removes the result of an earlier export of [projectId], when a new one starts. */
    fun clearResult(projectId: String) {
        manager.cancel(resultId(projectId))
    }

    private fun post(id: Int, notification: Notification) {
        // From Android 13 notifications need the user's permission. Exports work without it.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        manager.notify(id, notification)
    }

    private fun createChannels() {
        manager.createNotificationChannelsCompat(
            listOf(
                NotificationChannelCompat.Builder(CHANNEL_PROGRESS, NotificationManagerCompat.IMPORTANCE_LOW)
                    .setName(context.getString(R.string.notification_channel_progress))
                    .setShowBadge(false)
                    .build(),
                NotificationChannelCompat.Builder(CHANNEL_RESULT, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(context.getString(R.string.notification_channel_result))
                    .build(),
            ),
        )
    }

    /** Brings the app back, as it was. */
    private fun openApp(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return activity(OPEN_APP_REQUEST, intent)
    }

    private fun activity(requestCode: Int, intent: Intent): PendingIntent =
        PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    companion object {
        const val CHANNEL_PROGRESS: String = "export_progress"
        const val CHANNEL_RESULT: String = "export_result"
        private const val OPEN_APP_REQUEST = 0

        /** Notification ids are per project, so exports of two projects don't replace each other's notifications. */
        fun progressId(projectId: String): Int = nonZero("export:$projectId".hashCode())

        fun resultId(projectId: String): Int = nonZero("exported:$projectId".hashCode())

        // A foreground service's notification id can't be 0.
        private fun nonZero(id: Int): Int = if (id == 0) 1 else id
    }
}
