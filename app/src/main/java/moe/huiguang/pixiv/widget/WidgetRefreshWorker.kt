/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit
import moe.huiguang.pixiv.App

/**
 * WorkManager worker responsible for periodic and on-demand home screen widget updates.
 *
 * Strictly stays unscheduled whenever zero Hikari widgets exist on the launcher.
 */
class WidgetRefreshWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? App ?: return Result.success()
        if (!app.container.settings.current.welcomeAccepted) {
            cancelPeriodic(app)
            return Result.success()
        }
        val activeIds = WidgetManagerBridge.allActiveWidgetIds(app)
        if (activeIds.isEmpty()) {
            cancelPeriodic(app)
            return Result.success()
        }

        val store = WidgetStore.create(app)
        store.pruneRemovedInstances(activeIds.toSet())
        val repository = WidgetRepository(app, app.container, store)

        val targetId = inputData.getInt(KEY_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val forceNetwork = inputData.getBoolean(KEY_FORCE_NETWORK, true)
        val targets = if (targetId != AppWidgetManager.INVALID_APPWIDGET_ID && targetId in activeIds) {
            intArrayOf(targetId)
        } else {
            activeIds
        }

        for (id in targets) {
            val status = when (repository.refreshInstance(id, forceNetwork = forceNetwork)) {
                is WidgetFetchResult.Ready -> WidgetDisplayStatus.NORMAL
                WidgetFetchResult.LoginRequired -> WidgetDisplayStatus.LOGIN_REQUIRED
                WidgetFetchResult.Empty -> WidgetDisplayStatus.EMPTY
                WidgetFetchResult.Error -> WidgetDisplayStatus.ERROR
            }
            WidgetRenderer.renderWidget(app, id, statusOverride = status)
        }
        return Result.success()
    }

    companion object {
        private const val UNIQUE_PERIODIC_WORK = "hikari_widget_periodic_refresh"
        private const val UNIQUE_IMMEDIATE_WORK = "hikari_widget_immediate_refresh"
        private const val KEY_WIDGET_ID = "widget_id"
        private const val KEY_FORCE_NETWORK = "force_network"

        fun syncSchedule(context: Context) {
            val app = context.applicationContext
            val manager = WorkManager.getInstance(app)
            val appInstance = app as? App
            if (appInstance != null && !appInstance.container.settings.current.welcomeAccepted) {
                manager.cancelUniqueWork(UNIQUE_PERIODIC_WORK)
                return
            }
            val prefs = WidgetStore.create(app).globalPrefs()
            if (!WidgetManagerBridge.hasAnyWidgets(app) || prefs.refreshInterval == WidgetRefreshInterval.MANUAL) {
                manager.cancelUniqueWork(UNIQUE_PERIODIC_WORK)
                return
            }
            val networkType = if (prefs.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(networkType)
                .build()
            val minutes = prefs.refreshInterval.minutes.coerceAtLeast(15L)
            val flex = (minutes / 4L).coerceAtLeast(15L)
            val request = PeriodicWorkRequestBuilder<WidgetRefreshWorker>(
                minutes,
                TimeUnit.MINUTES,
                flex,
                TimeUnit.MINUTES,
            )
                .setConstraints(constraints)
                .build()
            manager.enqueueUniquePeriodicWork(
                UNIQUE_PERIODIC_WORK,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }

        fun cancelPeriodic(context: Context) {
            WorkManager.getInstance(context.applicationContext)
                .cancelUniqueWork(UNIQUE_PERIODIC_WORK)
        }

        fun enqueueImmediate(
            context: Context,
            appWidgetId: Int? = null,
            forceNetwork: Boolean = true,
        ) {
            val app = context.applicationContext
            val appInstance = app as? App
            if (appInstance != null && !appInstance.container.settings.current.welcomeAccepted) {
                return
            }
            val data = workDataOf(
                KEY_WIDGET_ID to (appWidgetId ?: AppWidgetManager.INVALID_APPWIDGET_ID),
                KEY_FORCE_NETWORK to forceNetwork,
            )
            val request = OneTimeWorkRequestBuilder<WidgetRefreshWorker>()
                .setInputData(data)
                .build()
            WorkManager.getInstance(app).enqueueUniqueWork(
                UNIQUE_IMMEDIATE_WORK,
                ExistingWorkPolicy.REPLACE,
                request,
            )
        }
    }
}
