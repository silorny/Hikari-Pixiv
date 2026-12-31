/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.notifications

import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import moe.huiguang.pixiv.App
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.SearchCategory
import moe.huiguang.pixiv.data.model.WatchedSeriesUpdate
import moe.huiguang.pixiv.data.store.SettingsState
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.nav.Route
import java.util.Calendar
import java.util.concurrent.TimeUnit

internal object NotificationPollPolicy {
    const val QUIET_START_HOUR = 23
    const val QUIET_END_HOUR = 7
    const val MAX_LOCAL_SERIES_EXTRAS = 8
    val PIXIVISION_COOLDOWN_MS: Long = TimeUnit.HOURS.toMillis(6)
    val LOCAL_SERIES_COOLDOWN_MS: Long = TimeUnit.HOURS.toMillis(4)

    fun flexIntervalMinutes(intervalMinutes: Int): Long =
        (intervalMinutes / 4).coerceAtLeast(15).toLong()

    fun isInQuietHours(hourOfDay: Int): Boolean =
        hourOfDay >= QUIET_START_HOUR || hourOfDay < QUIET_END_HOUR

    fun shouldPollTier(lastAtMs: Long, nowMs: Long, cooldownMs: Long): Boolean =
        lastAtMs <= 0L || nowMs < lastAtMs || (nowMs - lastAtMs) >= cooldownMs

    fun shouldSkipFollowingForForeground(
        lastForegroundAtMs: Long,
        nowMs: Long,
        pollIntervalMinutes: Int,
    ): Boolean {
        if (lastForegroundAtMs <= 0L || nowMs < lastForegroundAtMs) return false
        return (nowMs - lastForegroundAtMs) < TimeUnit.MINUTES.toMillis(pollIntervalMinutes.toLong())
    }

    /** Strips notification thumbnails completely for R-18 and R-18G works (`xRestrict > 0`). */
    fun sanitizeWorkNotificationThumbUrl(xRestrict: Int, thumbUrl: String): String =
        if (xRestrict > 0) "" else thumbUrl
}

/**
 * Periodic background worker polling the Pixiv endpoints that actually have
 * pull APIs (`followingLatestWorks`, `watchedSeriesUpdates`, `userFollowers`,
 * `userMyPixiv`, `pixivision`), posting local Android notifications for unseen
 * updates after an initial silent baseline.
 */
class PixivNotificationPollWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? App ?: return Result.success()
        val container = app.container
        val state = container.settings.current
        if (!state.welcomeAccepted || !state.anyPixivNotificationEnabled) {
            return Result.success()
        }
        if (state.notifQuietHours) {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            if (NotificationPollPolicy.isInQuietHours(hour)) {
                return Result.success()
            }
        }
        if (!container.notifications.canPostNotifications()) {
            return Result.success()
        }

        val api = container.api
        val settings = container.settings
        val notifications = container.notifications
        val session = state.session
        val uid = session?.userId
        val nowMs = System.currentTimeMillis()
        val pollPixivision = state.notifPixivision && NotificationPollPolicy.shouldPollTier(
            lastAtMs = settings.lastPixivisionPollAt(),
            nowMs = nowMs,
            cooldownMs = NotificationPollPolicy.PIXIVISION_COOLDOWN_MS,
        )
        val pollLocalSeries = NotificationPollPolicy.shouldPollTier(
            lastAtMs = settings.lastLocalSeriesPollAt(),
            nowMs = nowMs,
            cooldownMs = NotificationPollPolicy.LOCAL_SERIES_COOLDOWN_MS,
        )
        val skipFollowingWorks = NotificationPollPolicy.shouldSkipFollowingForForeground(
            lastForegroundAtMs = settings.lastForegroundFollowFeedAt(),
            nowMs = nowMs,
            pollIntervalMinutes = state.notifPollIntervalMinutes,
        )

        coroutineScope {
            val worksJob = if (uid != null && state.notifFollowingWorks && !skipFollowingWorks) {
                async { runCatching { api.followingLatestWorks() }.getOrDefault(emptyList()) }
            } else {
                null
            }
            val hasLocalSeries = container.favorites.followedSeries.value.isNotEmpty() ||
                container.favorites.followedMangaSeries.value.isNotEmpty()
            val seriesJob = if ((uid != null || hasLocalSeries) && state.notifSeriesUpdates) {
                async {
                    val remote = if (uid != null) {
                        runCatching { api.watchedSeriesUpdates() }.getOrDefault(emptyList())
                    } else {
                        emptyList()
                    }
                    val localSeriesExtras = if (pollLocalSeries) {
                        val remoteNovelIds = remote.filter { it.kind == "novel" }.map { it.seriesId }.toSet()
                        val remoteMangaIds = remote.filter { it.kind == "manga" }.map { it.seriesId }.toSet()
                        settings.markLocalSeriesPolled(nowMs)
                        val novelExtras = container.favorites.followedSeries.value
                            .filter { it.isNotEmpty() && it !in remoteNovelIds }
                            .take(NotificationPollPolicy.MAX_LOCAL_SERIES_EXTRAS)
                            .mapNotNull { seriesId ->
                                val meta = runCatching { api.novelSeries(seriesId) }.getOrNull() ?: return@mapNotNull null
                                val content = runCatching { api.novelSeriesContent(seriesId) }.getOrNull()
                                val latestEp = content?.episodes?.lastOrNull()
                                val latestWorkId = latestEp?.id ?: content?.allIds?.lastOrNull().orEmpty()
                                if (latestWorkId.isEmpty() && meta.total <= 0) return@mapNotNull null
                                WatchedSeriesUpdate(
                                    seriesId = seriesId,
                                    seriesTitle = meta.title,
                                    kind = "novel",
                                    authorId = meta.userId,
                                    authorName = meta.userName,
                                    latestWorkId = latestWorkId,
                                    latestWorkTitle = latestEp?.title.orEmpty(),
                                    coverUrl = latestEp?.thumbUrl?.ifBlank { meta.coverUrl } ?: meta.coverUrl,
                                    episodeCount = meta.total,
                                )
                            }
                        val cachedByMangaId = container.favorites.watchedSeriesCache.value
                            .filter { it.kind != "novel" }
                            .associateBy { it.seriesId }
                        val mangaExtras = container.favorites.followedMangaSeries.value
                            .filter { it.isNotEmpty() && it !in remoteMangaIds }
                            .take(NotificationPollPolicy.MAX_LOCAL_SERIES_EXTRAS)
                            .mapNotNull { seriesId ->
                                val cached = cachedByMangaId[seriesId] ?: return@mapNotNull null
                                val anchorWorkId = cached.latestWorkId.takeIf { it.isNotBlank() } ?: return@mapNotNull cached
                                val newer = runCatching { api.seriesMore(anchorWorkId, isNovel = false, count = 5) }
                                    .getOrDefault(emptyList())
                                val latest = newer.maxByOrNull { it.order }
                                if (latest != null && latest.id != cached.latestWorkId) {
                                    cached.copy(
                                        latestWorkId = latest.id,
                                        latestWorkTitle = latest.title.ifBlank { cached.latestWorkTitle },
                                        coverUrl = latest.thumbUrl.ifBlank { cached.coverUrl },
                                        authorName = latest.userName.ifBlank { cached.authorName },
                                        episodeCount = maxOf(cached.episodeCount, latest.order),
                                    )
                                } else {
                                    cached
                                }
                            }
                        novelExtras + mangaExtras
                    } else {
                        emptyList()
                    }
                    (remote + localSeriesExtras).also { updates ->
                        updates.forEach { container.favorites.upsertWatchedSeriesSnapshot(it) }
                    }
                }
            } else {
                null
            }
            val followersJob = if (uid != null && state.notifFollowedYou) {
                async { runCatching { api.userFollowers(uid, offset = 0, limit = 24) }.getOrDefault(emptyList()) }
            } else {
                null
            }
            val myPixivJob = if (uid != null && state.notifMyPixivApproved) {
                async { runCatching { api.userMyPixiv(uid, offset = 0, limit = 24) }.getOrDefault(emptyList()) }
            } else {
                null
            }
            val pixivisionJob = if (pollPixivision) {
                settings.markPixivisionPolled(nowMs)
                async { runCatching { api.pixivisionList() }.getOrDefault(emptyList()) }
            } else {
                null
            }
            val fanboxJob = if (state.hasFanboxSession && state.notifFanboxFollowingPosts) {
                async {
                    runCatching { container.fanboxApi.followingPosts(limit = 12).items }
                        .getOrDefault(emptyList())
                }
            } else {
                null
            }

            val latestWorks = worksJob?.await().orEmpty()
            if (latestWorks.isNotEmpty()) {
                val unseenIds = settings.collectUnseenIdsAndUpdate(
                    SettingsStore.KEY_NOTIF_SEEN_FOLLOW_WORKS,
                    latestWorks.map { "${it.category.name}_${it.id}" },
                ).toSet()
                val filter = state.contentFilter
                val visibleNewWorks = latestWorks
                    .filter { "${it.category.name}_${it.id}" in unseenIds }
                    .filterNot { filter.shouldHide(it.xRestrict, it.aiType, it.tags) }
                    .take(MAX_NOTICES_PER_POLL)
                visibleNewWorks.forEachIndexed { idx, item ->
                    val kind = when (item.category) {
                        SearchCategory.NOVEL -> "novel"
                        SearchCategory.MANGA -> "manga"
                        SearchCategory.ILLUST -> "illust"
                    }
                    val sub = when (item.category) {
                        SearchCategory.NOVEL -> app.getString(R.string.notif_work_new_novel)
                        SearchCategory.MANGA -> app.getString(R.string.notif_work_new_manga)
                        SearchCategory.ILLUST -> app.getString(R.string.notif_work_new_illust)
                    }
                    notifications.postWorkUpdateNotification(
                        WorkUpdateNotice(
                            notificationId = WORK_NOTIF_BASE_ID + ((item.id.hashCode() and 0x0FFF)),
                            authorId = item.userId,
                            authorName = item.userName,
                            workId = item.id,
                            workKind = kind,
                            workTitle = item.title,
                            summaryText = sub,
                            workThumbUrl = NotificationPollPolicy.sanitizeWorkNotificationThumbUrl(
                                item.xRestrict,
                                item.thumbUrl,
                            ),
                            groupAlertBehavior = if (idx == 0 && visibleNewWorks.size == 1) {
                                NotificationCompat.GROUP_ALERT_ALL
                            } else {
                                NotificationCompat.GROUP_ALERT_SUMMARY
                            },
                        ),
                    )
                }
            }

            val latestSeries = seriesJob?.await().orEmpty()
            if (latestSeries.isNotEmpty()) {
                val unseenKeys = settings.collectUnseenIdsAndUpdate(
                    SettingsStore.KEY_NOTIF_SEEN_SERIES_EPISODES,
                    latestSeries.map { it.seenKey },
                ).toSet()
                val filter = state.contentFilter
                val visibleSeriesUpdates = latestSeries
                    .filter { it.seenKey in unseenKeys }
                    .filterNot { filter.shouldHide(it.xRestrict, it.aiType) }
                    .take(MAX_NOTICES_PER_POLL)
                visibleSeriesUpdates.forEachIndexed { idx, update ->
                    val typeLabel = app.getString(
                        if (update.kind == "novel") R.string.filter_novel else R.string.filter_manga,
                    )
                    val epTitle = update.latestWorkTitle.trim()
                    val summaryText = if (epTitle.isNotEmpty() && epTitle != update.seriesTitle.trim()) {
                        app.getString(R.string.notif_series_updated_episode_fmt, typeLabel, epTitle)
                    } else {
                        app.getString(R.string.notif_series_updated_fmt, typeLabel)
                    }
                    val routeKind = if (update.kind == "novel") "novel" else "illust"
                    val targetRoute = Route.Series(
                        kind = routeKind,
                        seriesId = update.seriesId,
                        startId = update.latestWorkId,
                    )
                    notifications.postWorkUpdateNotification(
                        WorkUpdateNotice(
                            notificationId = SERIES_NOTIF_BASE_ID + ((update.seenKey.hashCode() and 0x0FFF)),
                            channelId = HikariNotificationManager.CHANNEL_SERIES_UPDATES,
                            groupKey = HikariNotificationManager.GROUP_SERIES_UPDATES,
                            authorId = update.authorId,
                            authorName = update.authorName.ifBlank { update.seriesTitle },
                            workId = update.latestWorkId.ifBlank { update.seriesId },
                            workKind = routeKind,
                            workTitle = update.seriesTitle.ifBlank { epTitle },
                            summaryText = summaryText,
                            workThumbUrl = NotificationPollPolicy.sanitizeWorkNotificationThumbUrl(
                                update.xRestrict,
                                update.coverUrl,
                            ),
                            groupAlertBehavior = if (idx == 0 && visibleSeriesUpdates.size == 1) {
                                NotificationCompat.GROUP_ALERT_ALL
                            } else {
                                NotificationCompat.GROUP_ALERT_SUMMARY
                            },
                            targetRoute = targetRoute,
                        ),
                    )
                }
            }

            val latestFollowers = followersJob?.await().orEmpty()
            if (latestFollowers.isNotEmpty()) {
                val unseenFollowers = settings.collectUnseenIdsAndUpdate(
                    SettingsStore.KEY_NOTIF_SEEN_FOLLOWERS,
                    latestFollowers.map { it.userId },
                ).toSet()
                latestFollowers
                    .filter { it.userId in unseenFollowers }
                    .take(MAX_NOTICES_PER_POLL)
                    .forEach { user ->
                        notifications.postUserSocialNotification(
                            notificationId = FOLLOWER_NOTIF_BASE_ID + (user.userId.hashCode() and 0x0FFF),
                            userId = user.userId,
                            userName = user.userName,
                            message = app.getString(R.string.notif_user_followed_you),
                            avatarUrl = user.avatarUrl,
                        )
                    }
            }

            val latestMyPixiv = myPixivJob?.await().orEmpty()
            if (latestMyPixiv.isNotEmpty()) {
                val unseenMyPixiv = settings.collectUnseenIdsAndUpdate(
                    SettingsStore.KEY_NOTIF_SEEN_MYPIXIV,
                    latestMyPixiv.map { it.userId },
                ).toSet()
                latestMyPixiv
                    .filter { it.userId in unseenMyPixiv }
                    .take(MAX_NOTICES_PER_POLL)
                    .forEach { user ->
                        notifications.postUserSocialNotification(
                            notificationId = MYPIXIV_NOTIF_BASE_ID + (user.userId.hashCode() and 0x0FFF),
                            userId = user.userId,
                            userName = user.userName,
                            message = app.getString(R.string.notif_user_mypixiv_approved),
                            avatarUrl = user.avatarUrl,
                        )
                    }
            }

            val latestPixivision = pixivisionJob?.await().orEmpty()
            if (latestPixivision.isNotEmpty()) {
                val unseenPixivision = settings.collectUnseenIdsAndUpdate(
                    SettingsStore.KEY_NOTIF_SEEN_PIXIVISION,
                    latestPixivision.map { it.id },
                ).toSet()
                latestPixivision
                    .filter { it.id in unseenPixivision }
                    .take(MAX_NOTICES_PER_POLL)
                    .forEach { article ->
                        notifications.postPixivisionUpdateNotification(
                            notificationId = PIXIVISION_NOTIF_BASE_ID + (article.id.hashCode() and 0x0FFF),
                            articleId = article.id,
                            title = article.title,
                            category = article.category,
                            coverUrl = article.coverUrl,
                        )
                    }
            }

            val latestFanboxPosts = fanboxJob?.await().orEmpty()
            if (latestFanboxPosts.isNotEmpty()) {
                val unseenFanboxIds = settings.collectUnseenIdsAndUpdate(
                    SettingsStore.KEY_NOTIF_SEEN_FANBOX_POSTS,
                    latestFanboxPosts.map { it.id },
                ).toSet()
                val visibleFanboxPosts = latestFanboxPosts
                    .filter { it.id in unseenFanboxIds }
                    .take(MAX_NOTICES_PER_POLL)
                visibleFanboxPosts.forEachIndexed { idx, post ->
                    val safeThumb = if (post.isRestricted || state.fanboxHideR18 || !state.revealR18) "" else post.coverUrl
                    val authorLabel = post.creatorName.ifBlank { "@${post.creatorId}" }
                    notifications.postWorkUpdateNotification(
                        WorkUpdateNotice(
                            notificationId = FANBOX_NOTIF_BASE_ID + (post.id.hashCode() and 0x0FFF),
                            authorId = post.creatorId,
                            authorName = authorLabel,
                            workId = post.id,
                            workKind = "fanbox",
                            workTitle = post.title,
                            summaryText = app.getString(R.string.notif_work_new_fanbox),
                            workThumbUrl = safeThumb,
                            groupAlertBehavior = if (idx == 0 && visibleFanboxPosts.size == 1) {
                                NotificationCompat.GROUP_ALERT_ALL
                            } else {
                                NotificationCompat.GROUP_ALERT_SUMMARY
                            },
                            targetRoute = Route.FanboxPost(post.id),
                        ),
                    )
                }
            }
        }
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "hikari_pixiv_notification_poll"
        private const val WORK_NOTIF_BASE_ID = 4000
        private const val FOLLOWER_NOTIF_BASE_ID = 5000
        private const val MYPIXIV_NOTIF_BASE_ID = 6000
        private const val PIXIVISION_NOTIF_BASE_ID = 7000
        private const val SERIES_NOTIF_BASE_ID = 8000
        private const val FANBOX_NOTIF_BASE_ID = 9000
        private const val MAX_NOTICES_PER_POLL = 4

        fun syncSchedule(context: Context, state: SettingsState) {
            val enabled = state.welcomeAccepted && (
                (state.session != null && state.requiresSignedInNotificationPoll) ||
                    state.notifPixivision ||
                    (state.hasFanboxSession && state.requiresFanboxNotificationPoll)
                )
            syncSchedule(
                context = context,
                enabled = enabled,
                pollIntervalMinutes = state.notifPollIntervalMinutes,
                wifiOnly = state.notifWifiOnly,
            )
        }

        private fun syncSchedule(
            context: Context,
            enabled: Boolean,
            pollIntervalMinutes: Int,
            wifiOnly: Boolean,
        ) {
            val wm = WorkManager.getInstance(context.applicationContext)
            if (!enabled) {
                wm.cancelUniqueWork(WORK_NAME)
                return
            }
            val safeInterval = if (pollIntervalMinutes in SettingsStore.NOTIF_POLL_INTERVAL_OPTIONS) {
                pollIntervalMinutes
            } else {
                SettingsStore.DEFAULT_NOTIF_POLL_INTERVAL_MINUTES
            }
            val flexMinutes = NotificationPollPolicy.flexIntervalMinutes(safeInterval)
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()
            val request = PeriodicWorkRequestBuilder<PixivNotificationPollWorker>(
                safeInterval.toLong(),
                TimeUnit.MINUTES,
                flexMinutes,
                TimeUnit.MINUTES,
            )
                .setConstraints(constraints)
                .build()
            wm.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }
    }
}
