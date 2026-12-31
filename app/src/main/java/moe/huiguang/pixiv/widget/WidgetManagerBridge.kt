/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context

/** Central lookup and pinning bridge for Hikari's AppWidgetProviders. */
object WidgetManagerBridge {

    fun artworkComponent(context: Context): ComponentName =
        ComponentName(context, ArtworkShowcaseWidgetProvider::class.java)

    fun discoveryComponent(context: Context): ComponentName =
        ComponentName(context, QuickDiscoveryWidgetProvider::class.java)

    fun artworkWidgetIds(context: Context): IntArray =
        AppWidgetManager.getInstance(context).getAppWidgetIds(artworkComponent(context))

    fun discoveryWidgetIds(context: Context): IntArray =
        AppWidgetManager.getInstance(context).getAppWidgetIds(discoveryComponent(context))

    fun allActiveWidgetIds(context: Context): IntArray =
        (artworkWidgetIds(context).toList() + discoveryWidgetIds(context).toList())
            .distinct()
            .toIntArray()

    fun hasAnyWidgets(context: Context): Boolean =
        allActiveWidgetIds(context).isNotEmpty()

    fun widgetKindOf(context: Context, appWidgetId: Int): WidgetKind? {
        val info = AppWidgetManager.getInstance(context).getAppWidgetInfo(appWidgetId) ?: return null
        return when (info.provider.className) {
            ArtworkShowcaseWidgetProvider::class.java.name -> WidgetKind.ARTWORK_SHOWCASE
            QuickDiscoveryWidgetProvider::class.java.name -> WidgetKind.QUICK_DISCOVERY
            else -> null
        }
    }

    fun canPinWidgets(context: Context): Boolean =
        AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported

    fun requestPinWidget(context: Context, kind: WidgetKind): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        if (!manager.isRequestPinAppWidgetSupported) return false
        val provider = when (kind) {
            WidgetKind.ARTWORK_SHOWCASE -> artworkComponent(context)
            WidgetKind.QUICK_DISCOVERY -> discoveryComponent(context)
        }
        return runCatching {
            manager.requestPinAppWidget(provider, null, null)
        }.getOrDefault(false)
    }
}
