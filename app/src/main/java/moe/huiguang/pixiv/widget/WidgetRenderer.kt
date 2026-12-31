/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.widget

import android.app.PendingIntent
import android.app.TaskStackBuilder
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import moe.huiguang.pixiv.App
import moe.huiguang.pixiv.MainActivity
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.nav.PageActivity
import moe.huiguang.pixiv.nav.Route

/** Builds responsive Android 14+ [RemoteViews] for both Hikari widget families. */
object WidgetRenderer {

    private val THUMB_VIEW_IDS_ROW = intArrayOf(
        R.id.widget_thumb_0,
        R.id.widget_thumb_1,
        R.id.widget_thumb_2,
        R.id.widget_thumb_3,
    )

    private val THUMB_VIEW_IDS_TALL = intArrayOf(
        R.id.widget_thumb_0,
        R.id.widget_thumb_1,
        R.id.widget_thumb_2,
        R.id.widget_thumb_3,
        R.id.widget_thumb_4,
        R.id.widget_thumb_5,
    )

    suspend fun renderAllWidgets(context: Context) {
        val ids = WidgetManagerBridge.allActiveWidgetIds(context)
        if (ids.isEmpty()) return
        val store = WidgetStore.create(context)
        store.pruneRemovedInstances(ids.toSet())
        for (id in ids) {
            renderWidget(context, id)
        }
    }

    suspend fun renderWidget(
        context: Context,
        appWidgetId: Int,
        statusOverride: WidgetDisplayStatus = WidgetDisplayStatus.NORMAL,
    ) {
        val app = context.applicationContext as? App ?: return
        val container = app.container
        val store = WidgetStore.create(app)
        val repository = WidgetRepository(app, container, store)
        val manager = AppWidgetManager.getInstance(app)
        val kind = WidgetManagerBridge.widgetKindOf(app, appWidgetId) ?: return

        val settingsState = container.settings.current
        val global = store.globalPrefs()
        val config = store.instanceConfig(appWidgetId)
        val ownerId = settingsState.session?.userId

        val snapshot = if (!settingsState.welcomeAccepted || (config.source.requiresLogin && settingsState.session == null)) {
            null
        } else {
            store.loadSnapshot(appWidgetId, ownerId)?.let { raw ->
                val safe = WidgetContentFilter.filterCandidates(
                    items = raw.items,
                    allowR18OnWidget = global.allowR18,
                    r18Policy = settingsState.r18Filter,
                    r18gPolicy = settingsState.r18gFilter,
                    aiPolicy = settingsState.aiFilter,
                    blockedTags = settingsState.blockedTags,
                )
                if (safe.isEmpty()) null else raw.copy(
                    items = safe,
                    cursor = raw.cursor.coerceIn(0, safe.lastIndex),
                )
            }
        }

        val resolvedStatus = when {
            !settingsState.welcomeAccepted -> WidgetDisplayStatus.EMPTY
            statusOverride != WidgetDisplayStatus.NORMAL -> statusOverride
            config.source.requiresLogin && settingsState.session == null -> WidgetDisplayStatus.LOGIN_REQUIRED
            snapshot == null || snapshot.isEmpty -> WidgetDisplayStatus.EMPTY
            else -> WidgetDisplayStatus.NORMAL
        }

        val options = runCatching { manager.getAppWidgetOptions(appWidgetId) }.getOrNull()
        val views = when (kind) {
            WidgetKind.ARTWORK_SHOWCASE -> buildShowcaseRemoteViews(
                context = app,
                appWidgetId = appWidgetId,
                config = config,
                options = options,
                item = if (resolvedStatus == WidgetDisplayStatus.NORMAL) snapshot?.currentItem() else null,
                status = resolvedStatus,
                repository = repository,
                isImmersiveFor = { itemKind -> settingsState.isImmersiveFor(itemKind) },
            )

            WidgetKind.QUICK_DISCOVERY -> buildDiscoveryRemoteViews(
                context = app,
                appWidgetId = appWidgetId,
                config = config,
                options = options,
                items = if (resolvedStatus == WidgetDisplayStatus.NORMAL) snapshot?.windowItems(6).orEmpty() else emptyList(),
                status = resolvedStatus,
                repository = repository,
                isImmersiveFor = { itemKind -> settingsState.isImmersiveFor(itemKind) },
            )
        }

        runCatching { manager.updateAppWidget(appWidgetId, views) }
    }

    private suspend fun buildShowcaseRemoteViews(
        context: Context,
        appWidgetId: Int,
        config: WidgetInstanceConfig,
        options: Bundle?,
        item: WidgetArtworkItem?,
        status: WidgetDisplayStatus,
        repository: WidgetRepository,
        isImmersiveFor: (String) -> Boolean,
    ): RemoteViews {
        val density = context.resources.displayMetrics.density
        val minWdp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) ?: 0
        val minHdp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0) ?: 0
        val maxWdp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0) ?: 0
        val maxHdp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0) ?: 0

        val compactW = if (minWdp > 0) (minWdp * density).toInt().coerceIn(480, 760) else 640
        val compactH = if (minHdp > 0) (minHdp * density).toInt().coerceIn(480, 760) else 640
        val wideWidthDp = maxOf(minWdp, maxWdp).takeIf { it > 0 } ?: 320
        val wideHeightDp = maxOf(minHdp, maxHdp).takeIf { it > 0 } ?: 140
        val leftWidthDp = WidgetBlur.computeWideArtworkWidthDp(wideWidthDp, wideHeightDp)
        val wideLeftWpx = (leftWidthDp * density).toInt().coerceIn(440, 840)
        val wideLeftHpx = (wideHeightDp * density).toInt().coerceIn(440, 840)
        val largeW = if (maxWdp > 0) (maxWdp * density).toInt().coerceIn(640, 1080) else 960
        val largeH = if (maxHdp > 0) (maxHdp * density).toInt().coerceIn(540, 1080) else 680

        val compactImage: PreparedWidgetImage? = item?.let {
            repository.prepareWidgetImage(
                url = it.displayImageUrl,
                targetWidthPx = compactW,
                targetHeightPx = compactH,
                cropMode = config.cropMode,
            )
        }
        val wideLeftImage: PreparedWidgetImage? = item?.let {
            repository.prepareWidgetImage(
                url = it.displayImageUrl,
                targetWidthPx = wideLeftWpx,
                targetHeightPx = wideLeftHpx,
                cropMode = config.cropMode,
            )
        }
        val wideBlurBackdrop: PreparedWidgetImage? = item?.let {
            repository.prepareBlurredBackdrop(
                url = it.displayImageUrl,
                targetWidthPx = 420,
                targetHeightPx = 240,
            )
        }
        val largeImage: PreparedWidgetImage? = item?.let {
            repository.prepareWidgetImage(
                url = it.displayImageUrl,
                targetWidthPx = largeW,
                targetHeightPx = largeH,
                cropMode = config.cropMode,
            )
        }

        val compact = RemoteViews(context.packageName, R.layout.widget_artwork_compact).apply {
            bindShowcaseLayout(
                context = context,
                appWidgetId = appWidgetId,
                config = config,
                item = item,
                image = compactImage,
                status = status,
                hasSourceBadge = false,
                immersiveFor = isImmersiveFor,
            )
        }
        val wide = RemoteViews(context.packageName, R.layout.widget_artwork_wide).apply {
            bindShowcaseWideLayout(
                context = context,
                appWidgetId = appWidgetId,
                config = config,
                item = item,
                leftImage = wideLeftImage ?: compactImage,
                blurBackdrop = wideBlurBackdrop,
                leftWidthDp = leftWidthDp,
                status = status,
                immersiveFor = isImmersiveFor,
            )
        }
        val large = RemoteViews(context.packageName, R.layout.widget_artwork_large).apply {
            bindShowcaseLayout(
                context = context,
                appWidgetId = appWidgetId,
                config = config,
                item = item,
                image = largeImage ?: compactImage,
                status = status,
                hasSourceBadge = true,
                immersiveFor = isImmersiveFor,
            )
        }
        return RemoteViews(
            mapOf(
                SizeF(110f, 110f) to compact,
                SizeF(200f, 110f) to wide,
                SizeF(260f, 260f) to large,
            ),
        )
    }

    private fun RemoteViews.bindShowcaseWideLayout(
        context: Context,
        appWidgetId: Int,
        config: WidgetInstanceConfig,
        item: WidgetArtworkItem?,
        leftImage: PreparedWidgetImage?,
        blurBackdrop: PreparedWidgetImage?,
        leftWidthDp: Float,
        status: WidgetDisplayStatus,
        immersiveFor: (String) -> Boolean,
    ) {
        val showContent = item != null && leftImage != null && status == WidgetDisplayStatus.NORMAL
        if (showContent) {
            setViewVisibility(R.id.widget_status_overlay, View.GONE)
            setViewVisibility(R.id.widget_artwork_content, View.VISIBLE)
            setViewLayoutWidth(R.id.widget_artwork_frame, leftWidthDp, TypedValue.COMPLEX_UNIT_DIP)
            applyPreparedImage(R.id.widget_artwork_image, leftImage)
            if (blurBackdrop != null) {
                setViewVisibility(R.id.widget_artwork_blur_bg, View.VISIBLE)
                applyPreparedImage(R.id.widget_artwork_blur_bg, blurBackdrop)
            } else {
                setViewVisibility(R.id.widget_artwork_blur_bg, View.GONE)
            }

            val chromeVis = if (config.pureFrame) View.GONE else View.VISIBLE
            setViewVisibility(R.id.widget_artwork_badge, chromeVis)
            setViewVisibility(R.id.widget_btn_next, chromeVis)
            setViewVisibility(R.id.widget_artwork_title, chromeVis)
            setViewVisibility(R.id.widget_artwork_author, chromeVis)
            if (!config.pureFrame) {
                setTextViewText(R.id.widget_artwork_badge, formatSourceBadge(context, config, item))
                setTextViewText(R.id.widget_artwork_title, item.title.ifBlank { context.getString(R.string.app_name) })
                setTextViewText(R.id.widget_artwork_author, item.userName)
                setOnClickPendingIntent(
                    R.id.widget_btn_next,
                    nextArtworkPendingIntent(context, appWidgetId, ArtworkShowcaseWidgetProvider::class.java),
                )
            }
            val route = WidgetContentFilter.resolveArtworkRoute(item, immersiveFor(item.kind))
            setOnClickPendingIntent(
                R.id.widget_root,
                routePendingIntent(context, requestCode(appWidgetId, SLOT_ROOT), route),
            )
        } else {
            setViewVisibility(R.id.widget_artwork_content, View.GONE)
            setViewVisibility(R.id.widget_artwork_blur_bg, View.GONE)
            setViewVisibility(R.id.widget_status_overlay, View.VISIBLE)
            setTextViewText(R.id.widget_status_text, statusMessage(context, status))
            val fallbackIntent = if (status == WidgetDisplayStatus.LOGIN_REQUIRED) {
                routePendingIntent(context, requestCode(appWidgetId, SLOT_ROOT), Route.Login)
            } else {
                refreshPendingIntent(context, appWidgetId, ArtworkShowcaseWidgetProvider::class.java)
            }
            setOnClickPendingIntent(R.id.widget_root, fallbackIntent)
        }
    }

    private fun RemoteViews.bindShowcaseLayout(
        context: Context,
        appWidgetId: Int,
        config: WidgetInstanceConfig,
        item: WidgetArtworkItem?,
        image: PreparedWidgetImage?,
        status: WidgetDisplayStatus,
        hasSourceBadge: Boolean,
        immersiveFor: (String) -> Boolean,
    ) {
        val showContent = item != null && image != null && status == WidgetDisplayStatus.NORMAL
        if (showContent) {
            setViewVisibility(R.id.widget_status_overlay, View.GONE)
            setViewVisibility(R.id.widget_artwork_image, View.VISIBLE)
            applyPreparedImage(R.id.widget_artwork_image, image)

            val chromeVis = if (config.pureFrame) View.GONE else View.VISIBLE
            setViewVisibility(R.id.widget_artwork_scrim, chromeVis)
            setViewVisibility(R.id.widget_artwork_footer, chromeVis)
            if (hasSourceBadge) {
                setViewVisibility(R.id.widget_artwork_badge, chromeVis)
                if (!config.pureFrame) {
                    setTextViewText(R.id.widget_artwork_badge, formatSourceBadge(context, config, item))
                }
            }
            if (!config.pureFrame) {
                setTextViewText(R.id.widget_artwork_title, item.title.ifBlank { context.getString(R.string.app_name) })
                setTextViewText(R.id.widget_artwork_author, item.userName)
                setOnClickPendingIntent(
                    R.id.widget_btn_next,
                    nextArtworkPendingIntent(context, appWidgetId, ArtworkShowcaseWidgetProvider::class.java),
                )
            }
            val route = WidgetContentFilter.resolveArtworkRoute(item, immersiveFor(item.kind))
            setOnClickPendingIntent(
                R.id.widget_root,
                routePendingIntent(context, requestCode(appWidgetId, SLOT_ROOT), route),
            )
        } else {
            setViewVisibility(R.id.widget_artwork_image, View.GONE)
            setViewVisibility(R.id.widget_artwork_scrim, View.GONE)
            setViewVisibility(R.id.widget_artwork_footer, View.GONE)
            if (hasSourceBadge) setViewVisibility(R.id.widget_artwork_badge, View.GONE)
            setViewVisibility(R.id.widget_status_overlay, View.VISIBLE)
            setTextViewText(R.id.widget_status_text, statusMessage(context, status))
            val fallbackIntent = if (status == WidgetDisplayStatus.LOGIN_REQUIRED) {
                routePendingIntent(context, requestCode(appWidgetId, SLOT_ROOT), Route.Login)
            } else {
                refreshPendingIntent(context, appWidgetId, ArtworkShowcaseWidgetProvider::class.java)
            }
            setOnClickPendingIntent(R.id.widget_root, fallbackIntent)
        }
    }

    private suspend fun buildDiscoveryRemoteViews(
        context: Context,
        appWidgetId: Int,
        config: WidgetInstanceConfig,
        options: Bundle?,
        items: List<WidgetArtworkItem>,
        status: WidgetDisplayStatus,
        repository: WidgetRepository,
        isImmersiveFor: (String) -> Boolean,
    ): RemoteViews {
        val bar = RemoteViews(context.packageName, R.layout.widget_discovery_bar).apply {
            bindDiscoveryHeader(context, appWidgetId)
        }
        val density = context.resources.displayMetrics.density
        val minWdp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) ?: 0
        val maxWdp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0) ?: 0
        val minHdp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0) ?: 0
        val maxHdp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0) ?: 0
        val widthDp = maxOf(minWdp, maxWdp).takeIf { it > 0 } ?: 320
        val heightDp = maxOf(minHdp, maxHdp).takeIf { it > 0 } ?: 140

        // 4×2 row gallery: 4 columns × 1 row sized to exact cell aspect ratio.
        val rowColWdp = ((widthDp - 42) / 4f).coerceAtLeast(56f)
        val rowCellHdp = (heightDp - 68).coerceAtLeast(56)
        val rowScale = (280f / (rowColWdp * density)).coerceIn(0.65f, 1.5f)
        val rowThumbW = (rowColWdp * density * rowScale).toInt().coerceIn(200, 360)
        val rowThumbH = (rowCellHdp * density * rowScale).toInt().coerceIn(200, 420)

        // 4×3+ tall gallery: 3 columns × 2 rows keeping cards near-square instead of skinny strips.
        val tallColWdp = ((widthDp - 36) / 3f).coerceAtLeast(64f)
        val tallCellHdp = ((heightDp - 74) / 2f).coerceAtLeast(64f)
        val tallScale = (300f / (tallColWdp * density)).coerceIn(0.65f, 1.5f)
        val tallThumbW = (tallColWdp * density * tallScale).toInt().coerceIn(220, 420)
        val tallThumbH = (tallCellHdp * density * tallScale).toInt().coerceIn(220, 420)

        val rowThumbs = items.take(THUMB_VIEW_IDS_ROW.size).map { item ->
            item to repository.prepareWidgetImage(
                url = item.displayImageUrl,
                targetWidthPx = rowThumbW,
                targetHeightPx = rowThumbH,
                cropMode = config.cropMode,
                cornerRadiusPx = 0,
            )
        }
        val tallThumbs = items.take(THUMB_VIEW_IDS_TALL.size).map { item ->
            item to repository.prepareWidgetImage(
                url = item.displayImageUrl,
                targetWidthPx = tallThumbW,
                targetHeightPx = tallThumbH,
                cropMode = config.cropMode,
                cornerRadiusPx = 0,
            )
        }

        val gallery = RemoteViews(context.packageName, R.layout.widget_discovery_gallery).apply {
            bindDiscoveryGallery(
                context = context,
                appWidgetId = appWidgetId,
                thumbIds = THUMB_VIEW_IDS_ROW,
                thumbs = rowThumbs,
                status = status,
                isImmersiveFor = isImmersiveFor,
            )
        }
        val galleryTall = RemoteViews(context.packageName, R.layout.widget_discovery_gallery_tall).apply {
            bindDiscoveryGallery(
                context = context,
                appWidgetId = appWidgetId,
                thumbIds = THUMB_VIEW_IDS_TALL,
                thumbs = tallThumbs,
                status = status,
                isImmersiveFor = isImmersiveFor,
            )
        }
        return RemoteViews(
            mapOf(
                SizeF(140f, 48f) to bar,
                SizeF(140f, 92f) to gallery,
                SizeF(140f, 172f) to galleryTall,
            ),
        )
    }

    private fun RemoteViews.bindDiscoveryGallery(
        context: Context,
        appWidgetId: Int,
        thumbIds: IntArray,
        thumbs: List<Pair<WidgetArtworkItem, PreparedWidgetImage?>>,
        status: WidgetDisplayStatus,
        isImmersiveFor: (String) -> Boolean,
    ) {
        bindDiscoveryHeader(context, appWidgetId)
        setOnClickPendingIntent(
            R.id.widget_btn_next,
            refreshPendingIntent(context, appWidgetId, QuickDiscoveryWidgetProvider::class.java),
        )

        val hasThumbs = thumbs.any { it.second != null } && status == WidgetDisplayStatus.NORMAL
        if (hasThumbs) {
            setViewVisibility(R.id.widget_gallery_row, View.VISIBLE)
            setViewVisibility(R.id.widget_status_text, View.GONE)
            thumbIds.forEachIndexed { index, viewId ->
                val entry = thumbs.getOrNull(index)
                val prepared = entry?.second
                if (entry != null && prepared != null) {
                    setViewVisibility(viewId, View.VISIBLE)
                    applyPreparedImage(viewId, prepared)
                    val route = WidgetContentFilter.resolveArtworkRoute(entry.first, isImmersiveFor(entry.first.kind))
                    setOnClickPendingIntent(
                        viewId,
                        routePendingIntent(context, requestCode(appWidgetId, SLOT_THUMB_BASE + index), route),
                    )
                } else {
                    setImageViewResource(viewId, R.drawable.widget_thumb_placeholder)
                    setOnClickPendingIntent(
                        viewId,
                        refreshPendingIntent(context, appWidgetId, QuickDiscoveryWidgetProvider::class.java),
                    )
                }
            }
        } else {
            setViewVisibility(R.id.widget_gallery_row, View.GONE)
            setViewVisibility(R.id.widget_status_text, View.VISIBLE)
            setTextViewText(R.id.widget_status_text, statusMessage(context, status))
            val fallbackIntent = if (status == WidgetDisplayStatus.LOGIN_REQUIRED) {
                routePendingIntent(context, requestCode(appWidgetId, SLOT_STATUS), Route.Login)
            } else {
                refreshPendingIntent(context, appWidgetId, QuickDiscoveryWidgetProvider::class.java)
            }
            setOnClickPendingIntent(R.id.widget_status_text, fallbackIntent)
        }
    }

    private fun RemoteViews.applyPreparedImage(viewId: Int, image: PreparedWidgetImage) {
        if (image.uri != null) {
            setImageViewUri(viewId, image.uri)
        } else if (image.fallbackBitmap != null) {
            setImageViewBitmap(viewId, image.fallbackBitmap)
        }
    }

    private fun RemoteViews.bindDiscoveryHeader(context: Context, appWidgetId: Int) {
        setOnClickPendingIntent(
            R.id.widget_search_pill,
            mainLaunchPendingIntent(
                context = context,
                requestCode = requestCode(appWidgetId, SLOT_SEARCH),
                tab = MainActivity.TAB_SEARCH,
                focusSearch = true,
            ),
        )
        setOnClickPendingIntent(
            R.id.widget_btn_ranking,
            mainLaunchPendingIntent(
                context = context,
                requestCode = requestCode(appWidgetId, SLOT_RANKING),
                tab = MainActivity.TAB_HOME,
                homeSection = 1,
            ),
        )
        setOnClickPendingIntent(
            R.id.widget_btn_bookmarks,
            routePendingIntent(
                context = context,
                requestCode = requestCode(appWidgetId, SLOT_BOOKMARKS),
                route = Route.Bookmarks,
            ),
        )
    }

    private fun formatSourceBadge(
        context: Context,
        config: WidgetInstanceConfig,
        item: WidgetArtworkItem,
    ): String = when (config.source) {
        WidgetSource.DAILY_RANKING -> {
            if (item.rank > 0) {
                context.getString(R.string.widget_badge_ranking_fmt, item.rank)
            } else {
                context.getString(R.string.widget_source_daily_ranking)
            }
        }
        WidgetSource.HOME_RECOMMEND -> context.getString(R.string.widget_source_recommend)
        WidgetSource.FOLLOWING_LATEST -> context.getString(R.string.widget_source_following)
        WidgetSource.BOOKMARKS -> context.getString(R.string.widget_source_bookmarks)
        WidgetSource.CUSTOM_TAG -> {
            config.customTag.takeIf { it.isNotBlank() }?.let { "#$it" }
                ?: context.getString(R.string.widget_source_daily_ranking)
        }
    }

    private fun statusMessage(context: Context, status: WidgetDisplayStatus): String = when (status) {
        WidgetDisplayStatus.LOADING -> context.getString(R.string.widget_status_loading)
        WidgetDisplayStatus.LOGIN_REQUIRED -> context.getString(R.string.widget_status_login_required)
        WidgetDisplayStatus.ERROR -> context.getString(R.string.widget_status_error)
        WidgetDisplayStatus.EMPTY,
        WidgetDisplayStatus.NORMAL,
        -> context.getString(R.string.widget_status_empty)
    }

    private fun mainLaunchPendingIntent(
        context: Context,
        requestCode: Int,
        tab: Int,
        homeSection: Int? = null,
        focusSearch: Boolean = false,
    ): PendingIntent {
        val intent = MainActivity.launchIntent(
            context = context,
            tab = tab,
            homeSection = homeSection,
            focusSearch = focusSearch,
        )
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun routePendingIntent(
        context: Context,
        requestCode: Int,
        route: Route,
    ): PendingIntent {
        val mainIntent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pageIntent = PageActivity.intent(context, route)
        return TaskStackBuilder.create(context)
            .addNextIntent(mainIntent)
            .addNextIntent(pageIntent)
            .getPendingIntent(
                requestCode,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
    }

    private fun nextArtworkPendingIntent(
        context: Context,
        appWidgetId: Int,
        receiverClass: Class<*>,
    ): PendingIntent {
        val intent = Intent(context, receiverClass).apply {
            action = ACTION_NEXT_ARTWORK
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode(appWidgetId, SLOT_NEXT),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun refreshPendingIntent(
        context: Context,
        appWidgetId: Int,
        receiverClass: Class<*>,
    ): PendingIntent {
        val intent = Intent(context, receiverClass).apply {
            action = ACTION_REFRESH_WIDGET
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode(appWidgetId, SLOT_REFRESH),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun requestCode(appWidgetId: Int, slot: Int): Int =
        (appWidgetId * 31 + slot) and 0x7FFFFFFF

    const val ACTION_NEXT_ARTWORK = "moe.huiguang.pixiv.widget.ACTION_NEXT_ARTWORK"
    const val ACTION_REFRESH_WIDGET = "moe.huiguang.pixiv.widget.ACTION_REFRESH_WIDGET"

    private const val SLOT_ROOT = 1
    private const val SLOT_NEXT = 2
    private const val SLOT_REFRESH = 3
    private const val SLOT_SEARCH = 4
    private const val SLOT_RANKING = 5
    private const val SLOT_BOOKMARKS = 6
    private const val SLOT_STATUS = 7
    private const val SLOT_THUMB_BASE = 10
}
