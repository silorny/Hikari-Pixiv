/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.widget.Toast
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.DeDupeConcurrentRequestStrategy
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import coil3.size.Precision
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.Locale
import okio.Path.Companion.toOkioPath
import moe.huiguang.pixiv.data.media.DownloadManager
import moe.huiguang.pixiv.data.media.DownloadPageTarget
import moe.huiguang.pixiv.data.media.DownloadTaskStatus
import moe.huiguang.pixiv.data.media.DownloadWorkRequest
import moe.huiguang.pixiv.data.media.ImageDownloader
import moe.huiguang.pixiv.data.model.HistoryEntry
import moe.huiguang.pixiv.data.model.NovelBlocks
import moe.huiguang.pixiv.data.net.DirectNetworkSupport
import moe.huiguang.pixiv.data.net.FanboxApi
import moe.huiguang.pixiv.data.net.FanboxExchangeRateClient
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.net.PixivOAuthClient
import moe.huiguang.pixiv.data.net.TranslationService
import moe.huiguang.pixiv.data.net.WebDavClient
import okhttp3.Call
import moe.huiguang.pixiv.data.sync.WebDavSyncEngine
import moe.huiguang.pixiv.data.repo.EngagementEvent
import moe.huiguang.pixiv.data.repo.EngagementKind
import moe.huiguang.pixiv.data.repo.EngagementRepository
import moe.huiguang.pixiv.data.search.OAuthCallbackResult
import moe.huiguang.pixiv.data.store.FavoriteEntry
import moe.huiguang.pixiv.data.store.FavoriteStore
import moe.huiguang.pixiv.data.store.HomeFeedCache
import moe.huiguang.pixiv.data.store.MangaProgressStore
import moe.huiguang.pixiv.data.store.ReadingStore
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.data.store.SharedPreferencesStore
import moe.huiguang.pixiv.data.store.TagNameEdits
import java.util.concurrent.ConcurrentHashMap
import moe.huiguang.pixiv.nav.PendingCover
import moe.huiguang.pixiv.net.ActiveVpnMonitor
import moe.huiguang.pixiv.notifications.DownloadForegroundWorker
import moe.huiguang.pixiv.notifications.HikariNotificationManager
import moe.huiguang.pixiv.notifications.PixivNotificationPollWorker
import moe.huiguang.pixiv.storage.StorageUsageInspector
import moe.huiguang.pixiv.ui.bookmarks.BookmarksCache
import moe.huiguang.pixiv.ui.comments.CommentMediaDiskCache
import moe.huiguang.pixiv.ui.detail.ArtworkCache
import moe.huiguang.pixiv.ui.fanbox.FanboxGalleryCache
import moe.huiguang.pixiv.ui.fanbox.FanboxPostWebBridge
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import moe.huiguang.pixiv.ui.novel.NovelCache
import moe.huiguang.pixiv.ui.profile.AccountCoverCache
import moe.huiguang.pixiv.ui.profile.SelfProfileCache
import moe.huiguang.pixiv.ui.search.SearchResultsCache
import moe.huiguang.pixiv.widget.WidgetManagerBridge
import moe.huiguang.pixiv.widget.WidgetRefreshWorker
import moe.huiguang.pixiv.widget.WidgetRepository
import moe.huiguang.pixiv.widget.WidgetStore

/**
 * Manual dependency container — no Hilt, no KSP.
 *
 * Everything is created once per process. Stores are constructed first so that
 * [SettingsStore] can publish the saved cookie to `SessionHolder` before the
 * API client issues its first request.
 */
class AppContainer(context: Context) {

    private val app: Context = context.applicationContext

    private val mainPrefs = app.getSharedPreferences(PREFS_MAIN, Context.MODE_PRIVATE)
    private val readingPrefs = app.getSharedPreferences(PREFS_READING, Context.MODE_PRIVATE)
    private val mainStore = CookieEncryptingKeyValueStore(SharedPreferencesStore(mainPrefs))

    val settings: SettingsStore = SettingsStore(mainStore)
    val vpnMonitor: ActiveVpnMonitor = ActiveVpnMonitor(app)
    val directNetwork: DirectNetworkSupport = DirectNetworkSupport(
        configProvider = { settings.current.directNetworkConfig },
        isVpnActiveProvider = { vpnMonitor.isVpnActiveNow() },
    )
    val reading: ReadingStore = ReadingStore(SharedPreferencesStore(readingPrefs))
    val mangaProgress: MangaProgressStore = MangaProgressStore(SharedPreferencesStore(readingPrefs))

    val oauthClient: PixivOAuthClient = PixivOAuthClient(directNetwork = directNetwork)
    val api: PixivApi = PixivApi(
        debugLogging = BuildConfig.DEBUG,
        oauthClient = oauthClient,
        languageProvider = {
            val tag = settings.current.language.tag.ifBlank { Locale.getDefault().toLanguageTag() }
            settings.current.translationTargetLanguage to tag
        },
        includeWebR18InRecommendProvider = { settings.current.showR18InRecommend },
        homeRecommendSourceProvider = { settings.current.homeRecommendSource },
        directNetwork = directNetwork,
        commentAssetsCacheFile = app.cacheDir.resolve("comment_assets_meta.json"),
    )
    val commentMediaCache: CommentMediaDiskCache = CommentMediaDiskCache(
        cacheDir = app.cacheDir.resolve("comment_assets_media"),
        client = api.client,
    )
    val fanboxApi: FanboxApi = FanboxApi(
        sessionCookieProvider = { settings.peekFanboxCookie() },
        directNetwork = directNetwork,
    )
    /** Strictly isolated zero-cookie FX client for optional daily JPY price conversion. */
    val fanboxExchangeRates: FanboxExchangeRateClient = FanboxExchangeRateClient()
    val fanboxPostWebBridge: FanboxPostWebBridge = FanboxPostWebBridge(
        context = app,
        sessionCookieProvider = { settings.peekFanboxCookie() },
    )
    val translation: TranslationService = TranslationService(
        tagEdits = TagNameEdits(SharedPreferencesStore(app.getSharedPreferences("tag_name_edits", Context.MODE_PRIVATE))),
        cacheFile = app.filesDir.resolve("translation_cache/entries.json"),
        legacyCacheFile = app.cacheDir.resolve("translation_cache.json"),
        isLocalNetworkAccessGranted = {
            moe.huiguang.pixiv.permission.LocalNetworkPermission.isGranted(app)
        },
    )
    private val mainHandler = Handler(Looper.getMainLooper())
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun flushTranslations() {
        appScope.launch { runCatching { translation.flushCache() } }
    }

    suspend fun refreshFanboxExchangeRates(force: Boolean = false): moe.huiguang.pixiv.data.model.FanboxExchangeRates? {
        val current = settings.current
        if (!force && current.fanboxFxRatesJson.isNotBlank() &&
            System.currentTimeMillis() - current.fanboxFxFetchedAtMs < FanboxExchangeRateClient.CACHE_TTL_MS
        ) {
            return FanboxExchangeRateClient.decodeRatesJson(
                rawJson = current.fanboxFxRatesJson,
                dateLabel = current.fanboxFxDate,
                fetchedAtMs = current.fanboxFxFetchedAtMs,
                source = current.fanboxFxSource,
            )
        }
        val fetched = runCatching { fanboxExchangeRates.fetchLatestJpyRates() }.getOrNull() ?: return null
        settings.saveFanboxFxCache(
            dateLabel = fetched.dateLabel,
            fetchedAtMs = fetched.fetchedAtMs,
            ratesJson = FanboxExchangeRateClient.encodeRatesJson(fetched),
            source = fetched.source,
        )
        return fetched
    }

    val downloads: ImageDownloader = ImageDownloader(
        client = api.client,
        ugoira = moe.huiguang.pixiv.data.media.UgoiraSource(api) {
            moe.huiguang.pixiv.data.media.downloadPartsDirectory(app.noBackupFilesDir, settings.current.session?.userId.orEmpty())
        },
        downloadTreeUriProvider = { settings.current.downloadTreeUri },
    )
    /** Strictly isolated downloader for FANBOX media using [fanboxApi]'s client and host allowlist. */
    val fanboxDownloads: ImageDownloader = ImageDownloader(
        client = fanboxApi.client,
        ugoira = moe.huiguang.pixiv.data.media.UgoiraSource(api),
        downloadTreeUriProvider = { settings.current.downloadTreeUri },
        allowMediaUrl = { rawUrl ->
            val parsed = rawUrl.toHttpUrlOrNull()
            parsed != null && FanboxApi.isAllowedOutboundHost(parsed.host, parsed.isHttps)
        },
    )
    /** Bounded in-memory LRU cache for multi-image FANBOX gallery viewer sessions. */
    val fanboxGalleryCache: FanboxGalleryCache = FanboxGalleryCache()
    val downloadManager: DownloadManager

    /** Keeps the last few search result pages so rotation never refetches them. */
    val searchCache: SearchResultsCache = SearchResultsCache()

    /** Last home feed on disk, so a cold start is not an empty screen. */
    val homeFeedCache: HomeFeedCache = HomeFeedCache(SharedPreferencesStore(mainPrefs))

    /** Recently opened works, so detail ↔ viewer transitions never refetch. */
    val artworkCache: ArtworkCache = ArtworkCache()
    internal val pendingCover = PendingCover<MemoryCache.Key>()

    /** Cached profile card for the signed-in account. */
    val selfProfileCache: SelfProfileCache = SelfProfileCache()

    /** Persistent on-device cache for signed-in accounts' header cover images. */
    val accountCoverCache: AccountCoverCache = AccountCoverCache(app, api.client)

    /** Cached cloud bookmark feeds across navigation back/forth. */
    val bookmarksCache: BookmarksCache = BookmarksCache()

    /** On-device favourites fallback/cache. */
    val favorites: FavoriteStore = FavoriteStore(SharedPreferencesStore(mainPrefs))

    val webDavClient: WebDavClient = WebDavClient {
        moe.huiguang.pixiv.permission.LocalNetworkPermission.isGranted(app)
    }
    val webDavSyncEngine: WebDavSyncEngine = WebDavSyncEngine(
        client = webDavClient,
        settings = settings,
        reading = reading,
        favorites = favorites,
        onActiveAccountChanged = { withContext(Dispatchers.Main.immediate) { onAccountSessionChanged() } },
    )

    /** Single write gateway for follow/bookmark actions with optimistic UI & rollback. */
    val engagement: EngagementRepository = EngagementRepository(
        api = api,
        favorites = favorites,
        defaultPrivateFollowProvider = { settings.current.defaultPrivateFollow },
        accountIdProvider = { settings.current.session?.userId },
        defaultPrivateBookmarkProvider = { settings.current.defaultPrivateBookmark },
    )

    /** Recently opened novels, shared by the detail page and the reader. */
    val novelCache: NovelCache = NovelCache()

    /** Coordinates OAuth2 `pixiv://account/login` callbacks back to [moe.huiguang.pixiv.ui.login.LoginScreen]. */
    val oauthCallbackRelay: OAuthCallbackRelay = OAuthCallbackRelay()

    private val imageCallFactory: Call.Factory = Call.Factory { request ->
        val targetClient = if (FanboxApi.isFanboxMediaHost(request.url.host)) {
            fanboxApi.client
        } else {
            api.client
        }
        targetClient.newCall(request)
    }

    /**
     * Coil routes `fanbox.cc` / `*.fanbox.cc` media through [fanboxApi] and all other hosts
     * (including `i.pximg.net`) through [api] for strict Cookie isolation.
     */
    val imageLoader: ImageLoader = ImageLoader.Builder(app)
        .components {
            add(commentMediaCache.fetcherFactory())
            // A card can become visible while its prefetch is still writing to disk.
            add(
                OkHttpNetworkFetcherFactory(
                    callFactory = { imageCallFactory },
                    concurrentRequestStrategy = { DeDupeConcurrentRequestStrategy() },
                ),
            )
        }
        .fetcherCoroutineContext(Dispatchers.IO.limitedParallelism(6))
        .decoderCoroutineContext(Dispatchers.IO.limitedParallelism(2))
        .memoryCache {
            MemoryCache.Builder()
                .maxSizePercent(app, 0.25)
                .build()
        }
        .diskCache {
            DiskCache.Builder()
                .directory(app.cacheDir.resolve("image_cache").toOkioPath())
                .maxSizeBytes(256L * 1024 * 1024)
                .build()
        }
        .precision(Precision.INEXACT)
        .crossfade(false)
        .build()

    private val autoDownloadSuppressionKeys = ConcurrentHashMap.newKeySet<String>()

    val notifications: HikariNotificationManager = HikariNotificationManager(
        context = app,
        imageLoader = imageLoader,
    )

    val storageInspector: StorageUsageInspector = StorageUsageInspector(
        context = app,
        translationEntryCountProvider = { translation.cacheStats().entryCount },
        homeFeedCacheBytesProvider = { homeFeedCache.estimatedSizeBytes() },
        imageMemoryBytesProvider = { imageLoader.memoryCache?.size ?: 0L },
        clearImageCaches = {
            imageLoader.memoryCache?.clear()
            imageLoader.diskCache?.clear()
            commentMediaCache.clear()
            api.clearCommentAssetsCache()
            runCatching { app.cacheDir.resolve(WidgetRepository.WIDGET_CACHE_DIR).deleteRecursively() }
        },
        clearTranslationCache = { translation.clearCache() },
        clearFeedAndMemoryCaches = { clearFeedAndMemoryCaches() },
        clearUpdatePackages = {
            runCatching { app.cacheDir.resolve("updates").deleteRecursively() }
        },
    )

    init {
        fanboxApi.postInfoWebFallback = { postId -> fanboxPostWebBridge.fetchPostInfo(postId) }
        if (BuildConfig.DEBUG) {
            fanboxApi.debugLogger = { msg -> android.util.Log.d("FanboxApi", msg) }
        }
        settings.onSessionInvalidated = { invalidatedUid ->
            if (!invalidatedUid.isNullOrBlank()) {
                accountCoverCache.clear(invalidatedUid)
            }
            onAccountSessionChanged()
            if (settings.current.accounts.isEmpty()) {
                accountCoverCache.clearAll()
                clearDeviceSessionCaches()
            }
        }
        val currentSession = settings.current.session
        val activeAccount = settings.current.activeAccount
        if (currentSession != null && (settings.current.sessionUserName.isBlank() || activeAccount?.avatarUrl.isNullOrBlank() || activeAccount.backgroundUrl.isBlank())) {
            appScope.launch {
                runCatching { api.user(currentSession.userId) }
                    .getOrNull()
                    ?.let { profile ->
                        settings.updateAccountProfile(
                            userId = currentSession.userId,
                            name = profile.name,
                            avatarUrl = profile.avatarUrl,
                            backgroundUrl = profile.backgroundUrl,
                        )
                        accountCoverCache.syncIfNeeded(currentSession.userId, profile.backgroundUrl, forceRefresh = false)
                    }
            }
        }
        downloadManager = DownloadManager(
            context = app,
            downloader = downloads,
            settings = settings,
            refreshPages = { api.illustPages(it) },
            onQueueActive = {
                if (settings.current.notifDownload) {
                    runCatching { DownloadForegroundWorker.enqueue(app) }
                }
            },
            onTaskEnqueued = ::handleAutoBookmarkOnDownload,
            onTaskTerminal = { snapshot ->
                val msgRes = if (snapshot.status == DownloadTaskStatus.COMPLETED) {
                    R.string.download_toast_success
                } else {
                    R.string.download_toast_failed
                }
                mainHandler.post {
                    Toast.makeText(app, app.getString(msgRes), Toast.LENGTH_SHORT).show()
                }
                if (settings.current.notifDownload) {
                    appScope.launch {
                        notifications.postDownloadTerminalNotification(snapshot)
                    }
                }
            },
        )
        appScope.launch {
            settings.state
                .map { it.translationTargetLanguage to it.language }
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    api.clearPaginationCaches()
                    artworkCache.clear()
                    novelCache.clear()
                }
        }
        appScope.launch {
            settings.state
                .map { it.directNetworkConfig }
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    directNetwork.clearDnsCache()
                    api.evictConnections()
                    oauthClient.evictConnections()
                    fanboxApi.evictConnections()
                }
        }
        appScope.launch {
            vpnMonitor.isVpnActive
                .drop(1)
                .collect {
                    val s = settings.current
                    if (s.directAccessEnabled && s.directAutoYieldOnVpn) {
                        directNetwork.clearDnsCache()
                        api.evictConnections()
                        oauthClient.evictConnections()
                        fanboxApi.evictConnections()
                    }
                }
        }
        appScope.launch {
            settings.state
                .map { it.hasFanboxSession }
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    fanboxApi.clearCaches()
                    fanboxApi.evictConnections()
                    fanboxPostWebBridge.resetSession()
                }
        }
        appScope.launch {
            settings.state
                .map { it.fanboxCurrencyConvertEnabled }
                .distinctUntilChanged()
                .collect { enabled ->
                    if (enabled && settings.current.welcomeAccepted) {
                        val s = settings.current
                        val stale = System.currentTimeMillis() - s.fanboxFxFetchedAtMs >= FanboxExchangeRateClient.CACHE_TTL_MS ||
                            s.fanboxFxRatesJson.isBlank()
                        if (stale) {
                            refreshFanboxExchangeRates()
                        }
                    }
                }
        }
        appScope.launch {
            engagement.events.collect { event ->
                if (event is EngagementEvent.Succeeded && event.active &&
                    (event.kind == EngagementKind.ILLUST || event.kind == EngagementKind.NOVEL)
                ) {
                    handlePostBookmarkAutomation(event)
                }
            }
        }
    }

    private fun handleAutoBookmarkOnDownload(req: DownloadWorkRequest) {
        val state = settings.current
        if (!state.autoBookmarkOnDownload || state.session == null) return
        val key = "${req.kind}:${req.workId}"
        if (autoDownloadSuppressionKeys.remove(key)) return
        val novel = req.kind == HistoryEntry.KIND_NOVEL
        if (engagement.isBookmarked(req.workId, novel)) return
        engagement.ensureBookmarked(
            FavoriteEntry(
                id = req.workId,
                title = req.title,
                thumbUrl = req.thumbUrl,
                userName = req.userName,
                userId = req.userId,
                kind = if (novel) "novel" else "illust",
                illustType = req.illustType,
                savedAt = System.currentTimeMillis(),
            ),
            fromAutoDownload = true,
        )
    }

    private fun handlePostBookmarkAutomation(event: EngagementEvent.Succeeded) {
        val state = settings.current
        if (state.autoFollowOnBookmark && event.userId.isNotBlank()) {
            engagement.ensureFollowed(event.userId)
        }
        if (!state.autoDownloadOnBookmark || event.fromAutoDownload) return
        val isNovel = event.kind == EngagementKind.NOVEL
        val activeReq = downloadManager.currentTask.value?.request
        if (activeReq != null && activeReq.workId == event.id &&
            (activeReq.kind == HistoryEntry.KIND_NOVEL) == isNovel
        ) {
            return
        }
        appScope.launch {
            val req: DownloadWorkRequest? = if (isNovel) {
                if (downloadManager.loadOfflineNovel(event.id) != null) return@launch
                val detail = novelCache.get(event.id)
                    ?: runCatching { api.novel(event.id) }.getOrNull()
                    ?: return@launch
                val body = NovelBlocks.toPlainText(
                    NovelBlocks.build(detail.content, detail.embeddedImages),
                )
                val header = buildString {
                    append(detail.title).append('\n')
                    append(app.getString(R.string.novel_export_author_line, detail.userName)).append('\n')
                    append(PixivApi.NOVEL_PAGE_URL).append(detail.id).append("\n\n")
                }
                DownloadWorkRequest(
                    workId = detail.id,
                    kind = HistoryEntry.KIND_NOVEL,
                    illustType = 0,
                    title = detail.title,
                    userName = detail.userName,
                    userId = detail.userId,
                    thumbUrl = detail.coverUrl,
                    xRestrict = detail.xRestrict,
                    aiType = detail.aiType,
                    typeLabel = app.getString(R.string.filter_novel),
                    items = listOf(DownloadPageTarget.TextFile(0, header + body)),
                    offlineNovel = detail,
                )
            } else {
                if (downloadManager.loadOfflineIllust(event.id)?.hasAllVerifiedPages == true) return@launch
                val cached = artworkCache.get(event.id)
                val detail = cached?.detail
                    ?: runCatching { api.illust(event.id) }.getOrNull()
                    ?: return@launch
                val pages = cached?.pages?.takeIf { it.isNotEmpty() }
                    ?: runCatching { api.illustPages(event.id) }.getOrNull()
                    ?: return@launch
                if (pages.isEmpty()) return@launch
                val typeLabel = app.getString(
                    when (detail.illustType) {
                        1 -> R.string.filter_manga
                        2 -> R.string.work_type_ugoira
                        else -> R.string.filter_illust
                    },
                )
                DownloadWorkRequest(
                    workId = detail.id,
                    kind = HistoryEntry.KIND_ILLUST,
                    illustType = detail.illustType,
                    title = detail.title,
                    userName = detail.userName,
                    userId = detail.userId,
                    thumbUrl = detail.thumbUrl,
                    xRestrict = detail.xRestrict,
                    aiType = detail.aiType,
                    typeLabel = typeLabel,
                    allPages = true,
                    items = pages.mapIndexed { index, page ->
                        DownloadPageTarget.RemoteImage(index, page.originalUrl)
                    },
                    offlineIllust = detail,
                    offlinePages = pages,
                )
            }
            if (req != null) {
                autoDownloadSuppressionKeys.add("${req.kind}:${req.workId}")
                downloadManager.enqueue(req)
            }
        }
    }

    private fun clearFeedAndMemoryCaches() {
        api.clearSeriesCache()
        fanboxApi.clearCaches()
        fanboxGalleryCache.clear()
        selfProfileCache.clear()
        bookmarksCache.clear()
        pendingCover.clear()
        artworkCache.clear()
        novelCache.clear()
        searchCache.clear()
        homeFeedCache.clear()
    }

    /** Drops in-memory/disk caches but keeps session, settings, history and favourites. */
    fun clearCaches() {
        clearFeedAndMemoryCaches()
        imageLoader.memoryCache?.clear()
        imageLoader.diskCache?.clear()
        commentMediaCache.clear()
        api.clearCommentAssetsCache()
        runCatching { app.cacheDir.resolve(WidgetRepository.WIDGET_CACHE_DIR).deleteRecursively() }
        runCatching { app.cacheDir.resolve("updates").deleteRecursively() }
    }

    /** Resets session-scoped caches when switching accounts or signing in as a new account. */
    fun onAccountSessionChanged() {
        downloadManager.onAccountChanged()
        favorites.clear()
        engagement.clear()
        api.clearCsrfCache()
        api.clearSeriesCache()
        api.clearPaginationCaches()
        api.clearWebR18SessionExpired()
        fanboxApi.clearCaches()
        fanboxApi.evictConnections()
        fanboxPostWebBridge.resetSession()
        fanboxGalleryCache.clear()
        selfProfileCache.clear()
        bookmarksCache.clear()
        pendingCover.clear()
        artworkCache.clear()
        novelCache.clear()
        searchCache.clear()
        homeFeedCache.clear()
        settings.clearNotificationBaselines()
        PixivNotificationPollWorker.syncSchedule(app, settings.current)
        WidgetStore.create(app).clearAccountScopedSnapshots()
        runCatching { app.cacheDir.resolve(WidgetRepository.WIDGET_CACHE_DIR).deleteRecursively() }
        if (WidgetManagerBridge.hasAnyWidgets(app)) {
            WidgetRefreshWorker.enqueueImmediate(app, forceNetwork = false)
        }
    }

    /**
     * Refreshes the active account's profile metadata and persistent cover image cache.
     * Safe to invoke from cover tap or Account Management entry.
     */
    fun refreshActiveAccountCover(forceDownload: Boolean = true) {
        val uid = settings.current.session?.userId ?: return
        appScope.launch {
            val loaded = runCatching { api.user(uid) }.getOrNull() ?: return@launch
            val existingWorks = selfProfileCache.get(uid)?.worksCount ?: 0
            selfProfileCache.put(uid, SelfProfileCache.Entry(loaded, existingWorks))
            settings.updateAccountProfile(
                userId = uid,
                name = loaded.name,
                avatarUrl = loaded.avatarUrl,
                backgroundUrl = loaded.backgroundUrl,
            )
            accountCoverCache.syncIfNeeded(uid, loaded.backgroundUrl, forceRefresh = forceDownload)
        }
    }

    /** Switches active account to [userId] and resets all account-scoped caches. */
    fun switchAccount(userId: String): Boolean {
        if (!settings.switchAccount(userId)) return false
        onAccountSessionChanged()
        val active = settings.current.activeAccount
        if (active != null && (active.name.isBlank() || active.avatarUrl.isBlank() || active.backgroundUrl.isBlank())) {
            appScope.launch {
                runCatching { api.user(userId) }.getOrNull()?.let { profile ->
                    settings.updateAccountProfile(
                        userId = userId,
                        name = profile.name,
                        avatarUrl = profile.avatarUrl,
                        backgroundUrl = profile.backgroundUrl,
                    )
                    accountCoverCache.syncIfNeeded(userId, profile.backgroundUrl, forceRefresh = false)
                }
            }
        }
        return true
    }

    /** Removes [userId]; resets account-scoped caches if it was the active account. */
    fun removeAccount(userId: String): Boolean {
        val wasActive = settings.current.session?.userId == userId
        if (!settings.removeAccount(userId)) return false
        accountCoverCache.clear(userId)
        if (wasActive) onAccountSessionChanged() else downloadManager.onAccountChanged()
        if (settings.current.session == null) {
            clearDeviceSessionCaches()
        }
        return true
    }

    /** Clears all stored accounts, WebView cookies/storage, and session-scoped caches. */
    fun logout() {
        settings.logout()
        downloadManager.onAccountChanged()
        PixivNotificationPollWorker.syncSchedule(app, settings.current)
        favorites.clear()
        engagement.clear()
        api.clearCsrfCache()
        api.clearSeriesCache()
        api.clearPaginationCaches()
        api.clearWebR18SessionExpired()
        fanboxApi.clearCaches()
        fanboxApi.evictConnections()
        fanboxPostWebBridge.resetSession()
        fanboxGalleryCache.clear()
        selfProfileCache.clear()
        accountCoverCache.clearAll()
        bookmarksCache.clear()
        pendingCover.clear()
        artworkCache.clear()
        novelCache.clear()
        searchCache.clear()
        homeFeedCache.clear()
        WidgetStore.create(app).clearAccountScopedSnapshots()
        runCatching { app.cacheDir.resolve(WidgetRepository.WIDGET_CACHE_DIR).deleteRecursively() }
        if (WidgetManagerBridge.hasAnyWidgets(app)) {
            WidgetRefreshWorker.enqueueImmediate(app, forceNetwork = false)
        }
        clearDeviceSessionCaches()
    }

    private fun clearDeviceSessionCaches() {
        oauthCallbackRelay.consume()
        imageLoader.memoryCache?.clear()
        imageLoader.diskCache?.clear()
        runCatching { app.cacheDir.resolve("updates").deleteRecursively() }
        clearLegacyWebViewStorage()
    }

    private fun clearLegacyWebViewStorage() {
        runCatching {
            CookieManager.getInstance().apply {
                removeAllCookies(null)
                flush()
            }
            WebStorage.getInstance().deleteAllData()
        }
    }

    private companion object {
        const val PREFS_MAIN = "huiguang"
        const val PREFS_READING = "huiguang_reading"
    }
}

/**
 * In-process handoff from `ExternalLinkActivity` (`pixiv://account/login?...`)
 * back to `LoginScreen`, keeping the latest unconsumed callback across
 * Custom Tabs dismissal.
 */
class OAuthCallbackRelay {
    private val _pending = MutableStateFlow<OAuthCallbackResult?>(null)
    val pending: StateFlow<OAuthCallbackResult?> = _pending.asStateFlow()

    @Volatile
    var loginScreenActive: Boolean = false

    fun deliver(result: OAuthCallbackResult) {
        _pending.value = result
    }

    fun consume(): OAuthCallbackResult? {
        val current = _pending.value
        if (current != null) _pending.value = null
        return current
    }
}
