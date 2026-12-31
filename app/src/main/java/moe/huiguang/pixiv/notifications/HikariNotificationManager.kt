/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.TaskStackBuilder
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.StyleSpan
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import moe.huiguang.pixiv.MainActivity
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.media.DownloadTaskSnapshot
import moe.huiguang.pixiv.data.media.DownloadTaskStatus
import moe.huiguang.pixiv.data.model.HistoryEntry
import moe.huiguang.pixiv.nav.PageActivity
import moe.huiguang.pixiv.nav.Route
import kotlin.math.min

/** Data payload for a single system-styled work-update notification card. */
data class WorkUpdateNotice(
    val notificationId: Int,
    val channelId: String = HikariNotificationManager.CHANNEL_WORK_UPDATES,
    val groupKey: String = HikariNotificationManager.GROUP_WORK_UPDATES,
    val authorId: String,
    val authorName: String,
    val workId: String,
    val workKind: String,
    val workTitle: String,
    val summaryText: String,
    val authorAvatarUrl: String = "",
    val workThumbUrl: String = "",
    val fallbackAvatar: Bitmap? = null,
    val fallbackThumb: Bitmap? = null,
    val groupAlertBehavior: Int = NotificationCompat.GROUP_ALERT_ALL,
    val targetRoute: Route = Route.Detail(workKind, workId),
)

/** Single summary line inside a bundled `InboxStyle` work-update summary card. */
data class GroupedWorkSummaryItem(
    val authorName: String,
    val previewText: String,
)

/** Formats a work-update notification title using only the creator's display name. */
internal fun formatWorkNotificationTitle(authorName: String): String = authorName.trim()

/**
 * Central coordinator for Hikari notification channels, foreground download
 * progress, release checks, and Android-native work/social notification cards.
 */
class HikariNotificationManager(
    context: Context,
    private val imageLoader: ImageLoader,
) {
    private val appContext = context.applicationContext
    private val compatManager = NotificationManagerCompat.from(appContext)
    private val systemManager = appContext.getSystemService(NotificationManager::class.java)

    fun ensureChannels() {
        val channels = listOf(
            NotificationChannel(
                CHANNEL_DOWNLOAD_PROGRESS,
                appContext.getString(R.string.notif_channel_download_progress),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = appContext.getString(R.string.notif_channel_download_progress_desc)
                setShowBadge(false)
            },
            NotificationChannel(
                CHANNEL_DOWNLOAD_EVENTS,
                appContext.getString(R.string.notif_channel_download_events),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = appContext.getString(R.string.notif_channel_download_events_desc)
            },
            NotificationChannel(
                CHANNEL_APP_UPDATES,
                appContext.getString(R.string.notif_channel_app_updates),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = appContext.getString(R.string.notif_channel_app_updates_desc)
            },
            NotificationChannel(
                CHANNEL_WORK_UPDATES,
                appContext.getString(R.string.notif_channel_work_updates),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = appContext.getString(R.string.notif_channel_work_updates_desc)
            },
            NotificationChannel(
                CHANNEL_SERIES_UPDATES,
                appContext.getString(R.string.notif_channel_series_updates),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = appContext.getString(R.string.notif_channel_series_updates_desc)
            },
        )
        systemManager?.createNotificationChannels(channels)
    }

    fun canPostNotifications(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED && compatManager.areNotificationsEnabled()

    // --------------------------------------------------------- download progress

    fun buildDownloadProgressNotification(snapshot: DownloadTaskSnapshot?): Notification {
        ensureChannels()
        val total = snapshot?.totalCount ?: 0
        val done = snapshot?.completedCount ?: 0
        val title = snapshot?.request?.title?.takeIf { it.isNotBlank() }
            ?: appContext.getString(R.string.download_title)
        val statusText = when {
            snapshot == null -> appContext.getString(R.string.notif_download_preparing)
            snapshot.status == DownloadTaskStatus.PAUSED -> appContext.getString(R.string.download_status_paused)
            total > 0 -> appContext.getString(R.string.notif_download_progress_fmt, done, total)
            else -> appContext.getString(R.string.notif_download_preparing)
        }
        val indeterminate = total <= 0
        val progressMax = total.coerceAtLeast(1)
        val progressVal = done.coerceIn(0, progressMax)
        return NotificationCompat.Builder(appContext, CHANNEL_DOWNLOAD_PROGRESS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(statusText)
            .setProgress(progressMax, progressVal, indeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setColor(ACCENT_COLOR)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(pendingRouteIntent(NOTIFICATION_ID_DOWNLOAD_ACTIVE, Route.DownloadSettings))
            .build()
    }

    @SuppressLint("MissingPermission")
    suspend fun postDownloadTerminalNotification(snapshot: DownloadTaskSnapshot) {
        if (!canPostNotifications()) return
        if (snapshot.status == DownloadTaskStatus.CANCELLED) return
        ensureChannels()

        val succeeded = snapshot.status == DownloadTaskStatus.COMPLETED
        val title = snapshot.request.title.ifBlank { appContext.getString(R.string.download_title) }
        val subtitle = if (succeeded) {
            appContext.getString(R.string.notif_download_done_fmt, snapshot.request.userName)
        } else {
            snapshot.error.takeIf { it.isNotBlank() }
                ?: appContext.getString(R.string.download_toast_failed)
        }
        val workKind = if (snapshot.request.kind == HistoryEntry.KIND_NOVEL) "novel" else "illust"
        val targetRoute = if (succeeded) {
            Route.Detail(workKind, snapshot.request.workId)
        } else {
            Route.DownloadHistory
        }
        val notifId = NOTIFICATION_ID_DOWNLOAD_EVENT_BASE +
            (snapshot.id.hashCode() and 0x0FFF)

        val safeThumbUrl = NotificationPollPolicy.sanitizeWorkNotificationThumbUrl(
            snapshot.request.xRestrict,
            snapshot.request.thumbUrl,
        )
        val thumbRaw = if (safeThumbUrl.isNotEmpty()) loadBitmapFromUrl(safeThumbUrl) else null
        val thumbRounded = thumbRaw?.let { toRoundedThumb(it, dpToPx(48), dpToPx(10)) }
        val builder = NotificationCompat.Builder(appContext, CHANNEL_DOWNLOAD_EVENTS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setColor(ACCENT_COLOR)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setContentIntent(pendingRouteIntent(notifId, targetRoute))

        if (thumbRaw != null && thumbRounded != null) {
            builder
                .setLargeIcon(thumbRounded)
                .setStyle(
                    NotificationCompat.BigPictureStyle()
                        .bigPicture(thumbRaw)
                        .bigLargeIcon(null as Bitmap?),
                )
        } else {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(subtitle))
        }

        runCatching { compatManager.notify(notifId, builder.build()) }
    }

    // ------------------------------------------------------------- app updates

    @SuppressLint("MissingPermission")
    fun postAppUpdateNotification(versionTag: String, summary: String) {
        if (!canPostNotifications()) return
        ensureChannels()
        val title = appContext.getString(R.string.notif_app_update_title, versionTag)
        val text = summary.ifBlank { appContext.getString(R.string.notif_app_update_summary) }
        val notification = NotificationCompat.Builder(appContext, CHANNEL_APP_UPDATES)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setColor(ACCENT_COLOR)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setContentIntent(pendingRouteIntent(NOTIFICATION_ID_APP_UPDATE, Route.About))
            .build()
        runCatching { compatManager.notify(NOTIFICATION_ID_APP_UPDATE, notification) }
    }

    // -------------------------------------------------------- work update card

    /**
     * Posts a single work-update notification using standard Android templates:
     * - System app icon on the left
     * - Title formatted as `authorName · currentAccountName`
     * - Expandable body text ([NotificationCompat.BigTextStyle])
     * - Rounded-rectangle work thumbnail on the right via [NotificationCompat.Builder.setLargeIcon]
     *
     * When 2 or more notifications are active in the same group, automatically refreshes
     * the bundled `InboxStyle` summary card without displaying the current username.
     */
    @SuppressLint("MissingPermission")
    suspend fun postWorkUpdateNotification(
        notice: WorkUpdateNotice,
        autoUpdateSummary: Boolean = true,
    ) {
        if (!canPostNotifications()) return
        ensureChannels()

        val title = formatWorkNotificationTitle(notice.authorName)
        val bodyText = listOf(notice.workTitle.trim(), notice.summaryText.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" · ")
        val thumbRaw = loadBitmapFromUrl(notice.workThumbUrl)
            ?: notice.fallbackThumb
            ?: loadBitmapFromUrl(notice.authorAvatarUrl)
            ?: notice.fallbackAvatar
        val thumbRounded = thumbRaw?.let { toRoundedThumb(it, dpToPx(48), dpToPx(10)) }
        val extras = Bundle().apply {
            putString(EXTRA_AUTHOR_NAME, notice.authorName.trim())
            putString(EXTRA_PREVIEW_TEXT, bodyText)
        }

        val builder = NotificationCompat.Builder(appContext, notice.channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(bodyText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
            .setColor(ACCENT_COLOR)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setGroup(notice.groupKey)
            .setGroupAlertBehavior(notice.groupAlertBehavior)
            .addExtras(extras)
            .setAutoCancel(true)
            .setContentIntent(pendingRouteIntent(notice.notificationId, notice.targetRoute))

        if (thumbRounded != null) {
            builder.setLargeIcon(thumbRounded)
        }

        runCatching { compatManager.notify(notice.notificationId, builder.build()) }
        if (autoUpdateSummary) {
            refreshWorkGroupSummaryIfMultiple(notice.groupKey)
        }
    }

    /**
     * Posts a user social notification (e.g. new follower or accepted MyPixiv
     * request) into the shared updates group with a rounded-rectangle avatar
     * thumbnail and `userName · accountName` title on the single card.
     */
    @SuppressLint("MissingPermission")
    suspend fun postUserSocialNotification(
        notificationId: Int,
        userId: String,
        userName: String,
        message: String,
        avatarUrl: String,
        autoUpdateSummary: Boolean = true,
    ) {
        if (!canPostNotifications()) return
        ensureChannels()
        val displayAuthor = userName.trim().ifEmpty { userId }
        val title = formatWorkNotificationTitle(displayAuthor)
        val avatarRaw = loadBitmapFromUrl(avatarUrl)
        val thumbRounded = avatarRaw?.let { toRoundedThumb(it, dpToPx(48), dpToPx(10)) }
        val extras = Bundle().apply {
            putString(EXTRA_AUTHOR_NAME, displayAuthor)
            putString(EXTRA_PREVIEW_TEXT, message)
        }

        val builder = NotificationCompat.Builder(appContext, CHANNEL_WORK_UPDATES)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setColor(ACCENT_COLOR)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setGroup(GROUP_WORK_UPDATES)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
            .addExtras(extras)
            .setAutoCancel(true)
            .setContentIntent(pendingRouteIntent(notificationId, Route.Author(userId)))

        if (thumbRounded != null) {
            builder.setLargeIcon(thumbRounded)
        }

        runCatching { compatManager.notify(notificationId, builder.build()) }
        if (autoUpdateSummary) {
            refreshWorkGroupSummaryIfMultiple(GROUP_WORK_UPDATES)
        }
    }

    /**
     * Posts a Pixivision feature update notification using a rounded-rectangle
     * cover thumbnail and routing straight to [Route.Pixivision].
     */
    @SuppressLint("MissingPermission")
    suspend fun postPixivisionUpdateNotification(
        notificationId: Int,
        articleId: String,
        title: String,
        category: String,
        coverUrl: String,
        autoUpdateSummary: Boolean = true,
    ) {
        if (!canPostNotifications()) return
        ensureChannels()
        val displayAuthor = appContext.getString(R.string.notif_pixivision_source)
        val preview = listOf(category.trim(), title.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" · ")
        val coverRaw = loadBitmapFromUrl(coverUrl)
        val thumbRounded = coverRaw?.let { toRoundedThumb(it, dpToPx(48), dpToPx(10)) }
        val extras = Bundle().apply {
            putString(EXTRA_AUTHOR_NAME, displayAuthor)
            putString(EXTRA_PREVIEW_TEXT, preview)
        }

        val builder = NotificationCompat.Builder(appContext, CHANNEL_WORK_UPDATES)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(displayAuthor)
            .setContentText(preview)
            .setStyle(NotificationCompat.BigTextStyle().bigText(preview))
            .setColor(ACCENT_COLOR)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setGroup(GROUP_WORK_UPDATES)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
            .addExtras(extras)
            .setAutoCancel(true)
            .setContentIntent(pendingRouteIntent(notificationId, Route.Pixivision(articleId)))

        if (thumbRounded != null) {
            builder.setLargeIcon(thumbRounded)
        }

        runCatching { compatManager.notify(notificationId, builder.build()) }
        if (autoUpdateSummary) {
            refreshWorkGroupSummaryIfMultiple(GROUP_WORK_UPDATES)
        }
    }

    /**
     * Posts the system [NotificationCompat.InboxStyle] group summary so the OS
     * collapses multiple notifications into one bundled card showing bold author
     * names + previews **without** the current logged-in username.
     */
    @SuppressLint("MissingPermission")
    fun postGroupedWorkSummaryNotification(
        summaryId: Int = NOTIFICATION_ID_WORK_SUMMARY,
        groupKey: String = GROUP_WORK_UPDATES,
        items: List<GroupedWorkSummaryItem>,
        targetRoute: Route = Route.Home,
    ) {
        if (!canPostNotifications() || items.isEmpty()) return
        ensureChannels()

        val summaryCountText = appContext.getString(R.string.notif_grouped_summary_count, items.size)
        val first = items.first()
        val inboxStyle = NotificationCompat.InboxStyle()
            .setSummaryText(summaryCountText)

        items.take(MAX_INBOX_LINES).forEach { item ->
            val author = item.authorName.trim()
            val preview = item.previewText.trim()
            val formatted = SpannableStringBuilder().apply {
                if (author.isNotEmpty()) {
                    append(author)
                    setSpan(
                        StyleSpan(Typeface.BOLD),
                        0,
                        author.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                    )
                    if (preview.isNotEmpty()) append("  ")
                }
                append(preview)
            }
            inboxStyle.addLine(formatted)
        }

        val notification = NotificationCompat.Builder(appContext, CHANNEL_WORK_UPDATES)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(first.authorName.ifBlank { appContext.getString(R.string.app_name) })
            .setContentText(first.previewText.ifBlank { summaryCountText })
            .setStyle(inboxStyle)
            .setNumber(items.size)
            .setColor(ACCENT_COLOR)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setGroup(groupKey)
            .setGroupSummary(true)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setContentIntent(pendingRouteIntent(summaryId, targetRoute))
            .build()

        runCatching { compatManager.notify(summaryId, notification) }
    }

    fun cancelNotification(notificationId: Int) {
        compatManager.cancel(notificationId)
    }

    fun clearAllNotifications() {
        compatManager.cancelAll()
    }

    private fun refreshWorkGroupSummaryIfMultiple(groupKey: String) {
        val active = runCatching { systemManager?.activeNotifications }.getOrNull() ?: return
        val groupChildren = active
            .filter { sbn ->
                sbn.id != NOTIFICATION_ID_WORK_SUMMARY &&
                    sbn.notification.group == groupKey &&
                    (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0
            }
            .sortedByDescending { it.postTime }

        if (groupChildren.size < 2) {
            compatManager.cancel(NOTIFICATION_ID_WORK_SUMMARY)
            return
        }

        val items = groupChildren.mapNotNull { sbn ->
            val extras = sbn.notification.extras
            val author = extras?.getString(EXTRA_AUTHOR_NAME).orEmpty().ifBlank {
                extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
                    .substringBefore(" · ")
            }.trim()
            val preview = extras?.getString(EXTRA_PREVIEW_TEXT).orEmpty().ifBlank {
                extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
            }.trim()
            if (author.isEmpty() && preview.isEmpty()) null
            else GroupedWorkSummaryItem(authorName = author, previewText = preview)
        }
        if (items.size >= 2) {
            postGroupedWorkSummaryNotification(
                summaryId = NOTIFICATION_ID_WORK_SUMMARY,
                groupKey = groupKey,
                items = items,
            )
        }
    }

    // ------------------------------------------------------- sample generators

    /** Generates a distinct anime-palette sample work thumbnail bitmap offline for dev tests. */
    fun createSampleWorkBitmap(seed: Int): Bitmap {
        val size = dpToPx(64)
        val bmp = createBitmap(size, size)
        val canvas = Canvas(bmp)
        val skyTop = intArrayOf(0xFF1D4ED8.toInt(), 0xFF7C3AED.toInt(), 0xFF0F766E.toInt())
        val skyBottom = intArrayOf(0xFF93C5FD.toInt(), 0xFFF9A8D4.toInt(), 0xFFFDE68A.toInt())
        val idx = (seed.coerceAtLeast(0)) % skyTop.size
        val skyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                0f,
                0f,
                size.toFloat(),
                skyTop[idx],
                skyBottom[idx],
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), skyPaint)

        val sunPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(220, 255, 250, 220) }
        canvas.drawCircle(size * 0.72f, size * 0.28f, size * 0.13f, sunPaint)

        val hillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(190, 24, 34, 62) }
        val hill = Path().apply {
            moveTo(0f, size.toFloat())
            lineTo(0f, size * 0.72f)
            quadTo(size * 0.35f, size * 0.52f, size * 0.65f, size * 0.68f)
            quadTo(size * 0.85f, size * 0.76f, size.toFloat(), size * 0.64f)
            lineTo(size.toFloat(), size.toFloat())
            close()
        }
        canvas.drawPath(hill, hillPaint)
        return bmp
    }

    // ----------------------------------------------------------------- helpers

    private suspend fun loadBitmapFromUrl(url: String): Bitmap? {
        if (url.isBlank()) return null
        return withContext(Dispatchers.IO) {
            withTimeoutOrNull(IMAGE_LOAD_TIMEOUT_MS) {
                runCatching {
                    val request = ImageRequest.Builder(appContext)
                        .data(url)
                        .allowHardware(false)
                        .size(dpToPx(256))
                        .build()
                    val result = imageLoader.execute(request)
                    result.image?.toBitmap()
                }.getOrNull()
            }
        }
    }

    private fun pendingRouteIntent(requestCode: Int, route: Route): PendingIntent {
        val mainIntent = Intent(appContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return if (Route.isPage(route)) {
            val pageIntent = PageActivity.intent(appContext, route)
            TaskStackBuilder.create(appContext)
                .addNextIntent(mainIntent)
                .addNextIntent(pageIntent)
                .getPendingIntent(
                    requestCode,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
        } else {
            PendingIntent.getActivity(
                appContext,
                requestCode,
                mainIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }

    private fun toRoundedThumb(source: Bitmap, sizePx: Int, radiusPx: Int): Bitmap {
        val scaled = centerCropBitmap(source, sizePx, sizePx)
        val out = createBitmap(sizePx, sizePx)
        val canvas = Canvas(out)
        val clip = Path().apply {
            addRoundRect(
                RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat()),
                radiusPx.toFloat(),
                radiusPx.toFloat(),
                Path.Direction.CW,
            )
        }
        canvas.clipPath(clip)
        canvas.drawBitmap(scaled, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG))
        return out
    }

    private fun centerCropBitmap(source: Bitmap, targetW: Int, targetH: Int): Bitmap {
        val srcW = source.width.coerceAtLeast(1)
        val srcH = source.height.coerceAtLeast(1)
        val side = min(srcW, srcH)
        val left = (srcW - side) / 2
        val top = (srcH - side) / 2
        val cropped = Bitmap.createBitmap(source, left, top, side, side)
        return if (cropped.width == targetW && cropped.height == targetH) {
            cropped
        } else {
            cropped.scale(targetW, targetH)
        }
    }

    private fun dpToPx(dp: Int): Int =
        (dp * appContext.resources.displayMetrics.density + 0.5f).toInt().coerceAtLeast(1)

    companion object {
        const val CHANNEL_DOWNLOAD_PROGRESS = "hikari_download_progress"
        const val CHANNEL_DOWNLOAD_EVENTS = "hikari_download_events"
        const val CHANNEL_APP_UPDATES = "hikari_app_updates"
        const val CHANNEL_WORK_UPDATES = "hikari_work_updates"
        const val CHANNEL_SERIES_UPDATES = "hikari_series_updates"

        const val GROUP_WORK_UPDATES = "hikari_work_updates_group"
        const val GROUP_SERIES_UPDATES = "hikari_series_updates_group"

        const val NOTIFICATION_ID_DOWNLOAD_ACTIVE = 2001
        const val NOTIFICATION_ID_APP_UPDATE = 2002
        const val NOTIFICATION_ID_WORK_SUMMARY = 2010
        private const val NOTIFICATION_ID_DOWNLOAD_EVENT_BASE = 3000

        private const val EXTRA_AUTHOR_NAME = "hikari_notif_author"
        private const val EXTRA_PREVIEW_TEXT = "hikari_notif_preview"

        private const val ACCENT_COLOR = 0xFF0080FF.toInt()
        private const val IMAGE_LOAD_TIMEOUT_MS = 4_000L
        private const val MAX_INBOX_LINES = 5
    }
}
