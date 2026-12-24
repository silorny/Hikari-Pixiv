/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.notifications

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withTimeoutOrNull
import moe.huiguang.pixiv.App
import moe.huiguang.pixiv.data.media.DownloadTaskStatus

/**
 * Promotes active [moe.huiguang.pixiv.data.media.DownloadManager] jobs to an
 * Android 14+ `dataSync` foreground service notification so background batch
 * downloads are not frozen when leaving the app.
 */
class DownloadForegroundWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    @SuppressLint("MissingPermission")
    override suspend fun doWork(): Result {
        val app = applicationContext as? App ?: return Result.success()
        val container = app.container
        val notifications = container.notifications
        val compat = NotificationManagerCompat.from(applicationContext)

        val initial = container.downloadManager.currentTask.value
        setForeground(
            ForegroundInfo(
                HikariNotificationManager.NOTIFICATION_ID_DOWNLOAD_ACTIVE,
                notifications.buildDownloadProgressNotification(initial),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            ),
        )

        try {
            monitorQueue(app, compat)
        } catch (_: QueueFinishedException) {
            // Idle grace elapsed normally.
        }
        return Result.success()
    }

    @SuppressLint("MissingPermission")
    private suspend fun monitorQueue(app: App, compat: NotificationManagerCompat) {
        val container = app.container
        val notifications = container.notifications
        var lastNotifyMs = 0L
        withTimeoutOrNull(MAX_WORKER_DURATION_MS) {
            container.downloadManager.currentTask.collectLatest { snapshot ->
                if (snapshot == null) {
                    delay(IDLE_GRACE_MS)
                    if (container.downloadManager.currentTask.value == null) {
                        throw QueueFinishedException()
                    }
                    return@collectLatest
                }
                val active = snapshot.status == DownloadTaskStatus.DOWNLOADING ||
                    snapshot.status == DownloadTaskStatus.PAUSED
                if (!active) {
                    delay(IDLE_GRACE_MS)
                    val latest = container.downloadManager.currentTask.value
                    if (latest == null ||
                        (latest.status != DownloadTaskStatus.DOWNLOADING &&
                            latest.status != DownloadTaskStatus.PAUSED)
                    ) {
                        throw QueueFinishedException()
                    }
                    return@collectLatest
                }

                val now = System.currentTimeMillis()
                if (now - lastNotifyMs >= PROGRESS_THROTTLE_MS && notifications.canPostNotifications()) {
                    lastNotifyMs = now
                    runCatching {
                        compat.notify(
                            HikariNotificationManager.NOTIFICATION_ID_DOWNLOAD_ACTIVE,
                            notifications.buildDownloadProgressNotification(snapshot),
                        )
                    }
                }
            }
        }
    }

    private class QueueFinishedException : RuntimeException()

    companion object {
        private const val WORK_NAME = "hikari_download_queue"
        private const val PROGRESS_THROTTLE_MS = 450L
        private const val IDLE_GRACE_MS = 900L
        private const val MAX_WORKER_DURATION_MS = 30 * 60 * 1000L

        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<DownloadForegroundWorker>().build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }
    }
}
