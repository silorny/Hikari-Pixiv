/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.App

/**
 * AppWidgetProvider for the responsive Quick Discovery bar & mini gallery (`4×1` / `4×2`).
 */
class QuickDiscoveryWidgetProvider : AppWidgetProvider() {

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetRefreshWorker.syncSchedule(context)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        val pending = goAsync()
        val app = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val consentAccepted = (app as? App)?.container?.settings?.current?.welcomeAccepted == true
                if (!consentAccepted) {
                    for (id in appWidgetIds) {
                        WidgetRenderer.renderWidget(app, id, WidgetDisplayStatus.EMPTY)
                    }
                    return@launch
                }
                for (id in appWidgetIds) {
                    WidgetRenderer.renderWidget(app, id)
                }
                WidgetRefreshWorker.enqueueImmediate(app, forceNetwork = false)
                WidgetRefreshWorker.syncSchedule(app)
            } finally {
                pending.finish()
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        val pending = goAsync()
        val app = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                WidgetRenderer.renderWidget(app, appWidgetId)
            } finally {
                pending.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action != WidgetRenderer.ACTION_REFRESH_WIDGET) return
        val appWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        )
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return

        val pending = goAsync()
        val app = context.applicationContext as? App ?: run {
            pending.finish()
            return
        }
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (!app.container.settings.current.welcomeAccepted) {
                    WidgetRenderer.renderWidget(app, appWidgetId, WidgetDisplayStatus.EMPTY)
                    return@launch
                }
                val store = WidgetStore.create(app)
                val ownerId = app.container.settings.current.session?.userId
                val existing = store.loadSnapshot(appWidgetId, ownerId)
                if (existing != null && existing.items.size > 4) {
                    store.advanceCursor(appWidgetId, ownerId, step = 4)
                    WidgetRenderer.renderWidget(app, appWidgetId)
                } else {
                    WidgetRenderer.renderWidget(app, appWidgetId, WidgetDisplayStatus.LOADING)
                    WidgetRefreshWorker.enqueueImmediate(app, appWidgetId, forceNetwork = true)
                }
            } finally {
                pending.finish()
            }
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        val store = WidgetStore.create(context)
        appWidgetIds.forEach(store::removeInstance)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        if (!WidgetManagerBridge.hasAnyWidgets(context)) {
            WidgetRefreshWorker.cancelPeriodic(context)
            runCatching { context.cacheDir.resolve(WidgetRepository.WIDGET_CACHE_DIR).deleteRecursively() }
        }
    }
}
