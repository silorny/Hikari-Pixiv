/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import moe.huiguang.pixiv.AppContainer
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.HistoryEntry
import moe.huiguang.pixiv.data.model.IllustPage
import moe.huiguang.pixiv.data.model.SearchCategory
import moe.huiguang.pixiv.data.model.SearchItem
import moe.huiguang.pixiv.data.model.SearchMode
import moe.huiguang.pixiv.data.net.FanboxApi
import moe.huiguang.pixiv.data.store.ImmersiveViewingMask
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import moe.huiguang.pixiv.nav.PageActivity
import moe.huiguang.pixiv.nav.Route
import moe.huiguang.pixiv.ui.about.AboutDocScreen
import moe.huiguang.pixiv.ui.about.AboutScreen
import moe.huiguang.pixiv.ui.account.AccountInfoScreen
import moe.huiguang.pixiv.ui.account.AccountManagementScreen
import moe.huiguang.pixiv.ui.author.AuthorScreen
import moe.huiguang.pixiv.ui.bookmarks.BookmarksScreen
import moe.huiguang.pixiv.ui.comments.CommentsScreen
import moe.huiguang.pixiv.ui.dev.DevMockPageScreen
import moe.huiguang.pixiv.ui.dev.DeveloperOptionsScreen
import moe.huiguang.pixiv.ui.common.PlaceholderScreen
import moe.huiguang.pixiv.ui.common.comingSoon
import moe.huiguang.pixiv.ui.detail.IllustDetailScreen
import moe.huiguang.pixiv.ui.download.DownloadFolderRuleScreen
import moe.huiguang.pixiv.ui.download.DownloadHistoryScreen
import moe.huiguang.pixiv.ui.download.DownloadNameFormatScreen
import moe.huiguang.pixiv.ui.download.DownloadSettingsScreen
import moe.huiguang.pixiv.ui.fanbox.FanboxCommentsScreen
import moe.huiguang.pixiv.ui.fanbox.FanboxCreatorScreen
import moe.huiguang.pixiv.ui.fanbox.FanboxHomeScreen
import moe.huiguang.pixiv.ui.fanbox.FanboxPlanScreen
import moe.huiguang.pixiv.ui.fanbox.FanboxPostScreen
import moe.huiguang.pixiv.ui.fanbox.FanboxHistoryScreen
import moe.huiguang.pixiv.ui.fanbox.FanboxSettingsScreen
import moe.huiguang.pixiv.ui.history.HistoryScreen
import moe.huiguang.pixiv.ui.login.LoginScreen
import moe.huiguang.pixiv.ui.manga.MangaDetailScreen
import moe.huiguang.pixiv.ui.novel.NovelDetailScreen
import moe.huiguang.pixiv.ui.onboarding.FirstLaunchOnboardingScreen
import moe.huiguang.pixiv.ui.pixivision.PixivisionScreen
import moe.huiguang.pixiv.ui.profile.ProfileListScreen
import moe.huiguang.pixiv.ui.reader.ReaderScreen
import moe.huiguang.pixiv.ui.search.SearchResultsScreen
import moe.huiguang.pixiv.ui.series.SeriesScreen
import moe.huiguang.pixiv.ui.series.WatchedSeriesScreen
import moe.huiguang.pixiv.ui.settings.AppearanceSettingsScreen
import moe.huiguang.pixiv.ui.settings.AutomationSettingsScreen
import moe.huiguang.pixiv.ui.settings.ContentFilterScreen
import moe.huiguang.pixiv.ui.settings.ExternalLinksSettingsScreen
import moe.huiguang.pixiv.ui.settings.InteractionSettingsScreen
import moe.huiguang.pixiv.ui.settings.LanguageSettingsScreen
import moe.huiguang.pixiv.ui.settings.NetworkSettingsScreen
import moe.huiguang.pixiv.ui.settings.NotificationSettingsScreen
import moe.huiguang.pixiv.ui.settings.QualitySettingsScreen
import moe.huiguang.pixiv.ui.settings.SettingsSplitHost
import moe.huiguang.pixiv.ui.settings.ShareFormatScreen
import moe.huiguang.pixiv.ui.settings.StorageManagementScreen
import moe.huiguang.pixiv.ui.settings.TranslationSettingsScreen
import moe.huiguang.pixiv.ui.settings.ViewerToolbarSettingsScreen
import moe.huiguang.pixiv.ui.settings.WebDavSyncScreen
import moe.huiguang.pixiv.ui.tags.TagManagerScreen
import moe.huiguang.pixiv.ui.manga.MangaViewerScreen
import moe.huiguang.pixiv.ui.viewer.ImageViewerContent
import moe.huiguang.pixiv.ui.viewer.NovelImageViewerScreen
import moe.huiguang.pixiv.ui.viewer.ViewerScreen

/**
 * Maps a [Route] to its screen. This is the body of a [PageActivity]; it owns
 * no stack, so every action is either "open another page" or "finish".
 */
@Composable
fun PageContent(
    container: AppContainer,
    route: Route,
    onOpen: (Route) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val hostPage = remember(context) { context as? PageActivity }
    Box(Modifier.fillMaxSize()) {
        when (route) {
            is Route.SearchResults -> SearchResultsScreen(
                query = route.query,
                mode = SearchMode.fromKey(route.mode),
                api = container.api,
                cache = container.searchCache,
                settings = container.settings,
                engagement = container.engagement,
                translation = container.translation,
                onBack = onBack,
                onOpenWork = { item ->
                    onOpen(workOpenRoute(item, container.settings.current.immersiveViewingMask))
                },
                onOpenAuthor = { uid -> onOpen(Route.Author(uid)) },
                onOpenRoute = onOpen,
                onLogin = { onOpen(Route.Login) },
            )

            is Route.Comments -> CommentsScreen(
                workId = route.id,
                novel = route.kind == "novel",
                initialReplyId = route.replyId,
                initialCompose = route.compose,
                api = container.api,
                settings = container.settings,
                onBack = onBack,
                onLogin = { onOpen(Route.Login) },
                onOpenAuthor = { uid -> onOpen(Route.Author(uid, fromComments = true)) },
                authorId = route.authorId,
                initialCommentsDisabled = route.commentsDisabled,
                initialTotalComments = if (route.kind == "novel") {
                    container.novelCache.get(route.id)?.commentCount
                } else {
                    container.artworkCache.get(route.id)?.detail?.commentCount
                },
                translation = container.translation,
            )

            is Route.Detail -> when (route.kind) {
                "novel" -> NovelDetailScreen(
                    novelId = route.id,
                    api = container.api,
                    cache = container.novelCache,
                    downloads = container.downloads,
                    downloadManager = container.downloadManager,
                    engagement = container.engagement,
                    onBack = onBack,
                    onStartReading = { onOpen(Route.Reader(route.id)) },
                    onOpenComments = { id, focus, authorId, commentsDisabled ->
                        onOpen(
                            Route.Comments(
                                kind = route.kind,
                                id = route.id,
                                replyId = if (commentsDisabled) null else id,
                                compose = !commentsDisabled && focus && id == null,
                                authorId = authorId,
                                commentsDisabled = commentsDisabled,
                            ),
                        )
                    },
                    onOpenAuthor = { uid -> onOpen(Route.Author(uid)) },
                    onOpenSeries = { seriesId, startId ->
                        onOpen(Route.Series("novel", seriesId, startId))
                    },
                    onOpenLinked = { kind, id -> onOpen(Route.Detail(kind, id)) },
                    onSearchTag = { tag -> onOpen(Route.SearchResults(tag, "tag")) },
                    onOpenAsIllust = { id -> onOpen(Route.Detail("illust", id)) },
                    onOpenFanboxCreator = { creatorId -> onOpen(Route.FanboxCreator(creatorId)) },
                    onOpenFanboxPost = { postId -> onOpen(Route.FanboxPost(postId)) },
                    settings = container.settings,
                    translation = container.translation,
                    favorites = container.favorites,
                )

                "manga" -> MangaDetailScreen(
                    workId = route.id,
                    api = container.api,
                    cache = container.artworkCache,
                    downloads = container.downloads,
                    downloadManager = container.downloadManager,
                    engagement = container.engagement,
                    settings = container.settings,
                    mangaProgress = container.mangaProgress,
                    onBack = onBack,
                    onOpenViewer = { page -> onOpen(Route.Viewer(route.id, page, kind = "manga")) },
                    onOpenComments = { id, focus, authorId, commentsDisabled ->
                        onOpen(
                            Route.Comments(
                                kind = route.kind,
                                id = route.id,
                                replyId = if (commentsDisabled) null else id,
                                compose = !commentsDisabled && focus && id == null,
                                authorId = authorId,
                                commentsDisabled = commentsDisabled,
                            ),
                        )
                    },
                    onOpenAuthor = { uid -> onOpen(Route.Author(uid)) },
                    onOpenSeries = { seriesId, startId ->
                        onOpen(Route.Series("manga", seriesId, startId))
                    },
                    onOpenLinked = { kind, id -> onOpen(Route.Detail(kind, id)) },
                    onSearchTag = { tag -> onOpen(Route.SearchResults(tag, "tag")) },
                    onOpenAsNovel = { id -> onOpen(Route.Detail("novel", id)) },
                    onOpenFanboxCreator = { creatorId -> onOpen(Route.FanboxCreator(creatorId)) },
                    onOpenFanboxPost = { postId -> onOpen(Route.FanboxPost(postId)) },
                    translation = container.translation,
                    favorites = container.favorites,
                )

                else -> IllustDetailScreen(
                    workId = route.id,
                    api = container.api,
                    cache = container.artworkCache,
                    downloads = container.downloads,
                    downloadManager = container.downloadManager,
                    engagement = container.engagement,
                    settings = container.settings,
                    mangaProgress = container.mangaProgress,
                    onBack = onBack,
                    onOpenViewer = { page -> onOpen(Route.Viewer(route.id, page)) },
                    onOpenComments = { id, focus, authorId, commentsDisabled ->
                        onOpen(
                            Route.Comments(
                                kind = route.kind,
                                id = route.id,
                                replyId = if (commentsDisabled) null else id,
                                compose = !commentsDisabled && focus && id == null,
                                authorId = authorId,
                                commentsDisabled = commentsDisabled,
                            ),
                        )
                    },
                    onOpenAuthor = { uid -> onOpen(Route.Author(uid)) },
                    onOpenSeries = { seriesKind, seriesId, startId ->
                        onOpen(Route.Series(seriesKind, seriesId, startId))
                    },
                    onOpenLinked = { kind, id -> onOpen(Route.Detail(kind, id)) },
                    onSearchTag = { tag -> onOpen(Route.SearchResults(tag, "tag")) },
                    onOpenAsNovel = { id -> onOpen(Route.Detail("novel", id)) },
                    onOpenFanboxCreator = { creatorId -> onOpen(Route.FanboxCreator(creatorId)) },
                    onOpenFanboxPost = { postId -> onOpen(Route.FanboxPost(postId)) },
                    translation = container.translation,
                    favorites = container.favorites,
                )
            }

            is Route.Viewer -> {
                val openDetail: (String) -> Unit = { resolvedKind ->
                    val previewKey = hostPage?.coverPreviewKey
                    if (previewKey != null) {
                        container.pendingCover.offer(
                            id = route.illustId,
                            novel = false,
                            key = previewKey,
                            masked = false,
                            now = android.os.SystemClock.elapsedRealtime(),
                        )
                    }
                    onOpen(Route.Detail(resolvedKind, route.illustId))
                }
                val openComments: (String, String?, Boolean) -> Unit = { resolvedKind, authorId, commentsDisabled ->
                    onOpen(
                        Route.Comments(
                            kind = resolvedKind,
                            id = route.illustId,
                            authorId = authorId,
                            commentsDisabled = commentsDisabled,
                        ),
                    )
                }
                val openEpisode: (String) -> Unit = { epId ->
                    onOpen(Route.Viewer(epId, page = 0, immersive = route.immersive, kind = "manga"))
                }
                if (route.kind == "manga") {
                    MangaViewerScreen(
                        workId = route.illustId,
                        initialPage = route.page,
                        api = container.api,
                        cache = container.artworkCache,
                        downloads = container.downloads,
                        downloadManager = container.downloadManager,
                        settings = container.settings,
                        mangaProgress = container.mangaProgress,
                        engagement = container.engagement,
                        immersive = route.immersive,
                        onOpenComments = openComments,
                        onOpenEpisode = openEpisode,
                        onOpenDetail = openDetail,
                        onOpenToolbarSettings = { onOpen(Route.ViewerToolbarSettings) },
                        onBack = onBack,
                    )
                } else {
                    ViewerScreen(
                        workId = route.illustId,
                        initialPage = route.page,
                        api = container.api,
                        cache = container.artworkCache,
                        downloads = container.downloads,
                        downloadManager = container.downloadManager,
                        settings = container.settings,
                        mangaProgress = container.mangaProgress,
                        engagement = container.engagement,
                        immersive = route.immersive,
                        workKind = route.kind,
                        onOpenComments = openComments,
                        onOpenEpisode = openEpisode,
                        onOpenDetail = openDetail,
                        onOpenToolbarSettings = { onOpen(Route.ViewerToolbarSettings) },
                        onBack = onBack,
                    )
                }
            }

            is Route.MediaPreview -> {
                val localCover = if (route.tag.startsWith("user_cover_")) {
                    container.accountCoverCache.cachedFileUri(route.tag.removePrefix("user_cover_"))
                } else {
                    null
                }
                val isFanboxHost = route.imageUrl.toHttpUrlOrNull()?.host?.let(FanboxApi::isFanboxMediaHost) == true
                ImageViewerContent(
                    pages = listOf(
                        IllustPage(
                            regularUrl = localCover ?: route.imageUrl,
                            originalUrl = route.imageUrl,
                            width = 0,
                            height = 0,
                            smallUrl = localCover ?: route.imageUrl,
                        ),
                    ),
                    initialPage = 0,
                    loading = false,
                    workId = route.tag,
                    downloads = if (isFanboxHost) container.fanboxDownloads else container.downloads,
                    settings = container.settings,
                    onBack = onBack,
                )
            }

            is Route.FanboxImageViewer -> {
                val pages = container.fanboxGalleryCache.get(route.galleryId)
                if (pages.isNullOrEmpty()) {
                    PlaceholderScreen(
                        title = stringResource(R.string.fanbox_title),
                        hint = stringResource(R.string.fanbox_gallery_expired),
                        onBack = onBack,
                    )
                } else {
                    ImageViewerContent(
                        pages = pages,
                        initialPage = route.page.coerceIn(0, pages.lastIndex),
                        loading = false,
                        workId = route.galleryId,
                        downloads = container.fanboxDownloads,
                        settings = container.settings,
                        onBack = onBack,
                    )
                }
            }

            is Route.NovelImageViewer -> NovelImageViewerScreen(
                novelId = route.novelId,
                initialPage = route.page,
                api = container.api,
                cache = container.novelCache,
                downloads = container.downloads,
                downloadManager = container.downloadManager,
                settings = container.settings,
                onBack = onBack,
            )

            is Route.Reader -> ReaderScreen(
                novelId = route.novelId,
                api = container.api,
                cache = container.novelCache,
                settings = container.settings,
                reading = container.reading,
                downloads = container.downloads,
                downloadManager = container.downloadManager,
                engagement = container.engagement,
                favorites = container.favorites,
                translation = container.translation,
                onBack = onBack,
                onOpenEpisode = { id -> onOpen(Route.Reader(id)) },
                onOpenSeries = { seriesId, startId ->
                    onOpen(Route.Series("novel", seriesId, startId))
                },
                onOpenWork = { kind, id -> onOpen(Route.Detail(kind, id)) },
                onOpenAuthor = { uid -> onOpen(Route.Author(uid)) },
                onOpenFanboxCreator = { creatorId -> onOpen(Route.FanboxCreator(creatorId)) },
                onOpenFanboxPost = { postId -> onOpen(Route.FanboxPost(postId)) },
                onOpenNovelImages = { novelId, page -> onOpen(Route.NovelImageViewer(novelId, page)) },
            )

            is Route.WatchedSeries -> WatchedSeriesScreen(
                api = container.api,
                favorites = container.favorites,
                settings = container.settings,
                onBack = onBack,
                onOpenSeries = { kind, seriesId, startId ->
                    onOpen(Route.Series(kind, seriesId, startId))
                },
            )

            is Route.Series -> SeriesScreen(
                kind = route.kind,
                seriesId = route.seriesId,
                startId = route.startId,
                api = container.api,
                settings = container.settings,
                translation = container.translation,
                favorites = container.favorites,
                onOpenWatchedSeries = { onOpen(Route.WatchedSeries) },
                onOpenAuthor = { uid -> onOpen(Route.Author(uid)) },
                onOpenMediaPreview = { imageUrl, tag -> onOpen(Route.MediaPreview(imageUrl, tag)) },
                onBack = onBack,
                onOpen = { link ->
                    if (route.kind == "novel") {
                        onOpen(Route.Reader(link.id))
                    } else {
                        val targetKind = if (route.kind == "manga") "manga" else "illust"
                        onOpen(
                            workOpenRoute(
                                kind = targetKind,
                                id = link.id,
                                immersiveMask = container.settings.current.immersiveViewingMask,
                                illustType = link.illustType,
                            ),
                        )
                    }
                },
            )

            is Route.Author -> AuthorScreen(
                userId = route.id,
                fromComments = route.fromComments,
                api = container.api,
                engagement = container.engagement,
                onBack = onBack,
                onOpenWork = { kind, id ->
                    onOpen(workOpenRoute(kind, id, container.settings.current.immersiveViewingMask))
                },
                onOpenProfileList = { uid, kind -> onOpen(Route.ProfileList(uid, kind)) },
                onOpenBookmarks = { uid -> onOpen(Route.UserBookmarks(uid)) },
                onOpenImagePreview = { imageUrl, tag -> onOpen(Route.MediaPreview(imageUrl, tag)) },
                onOpenFanboxCreator = { creatorId -> onOpen(Route.FanboxCreator(creatorId)) },
                onOpenFanboxPost = { postId -> onOpen(Route.FanboxPost(postId)) },
                settings = container.settings,
                onLogin = { onOpen(Route.Login) },
                translation = container.translation,
            )

            is Route.Pixivision -> PixivisionScreen(
                articleId = route.id,
                api = container.api,
                engagement = container.engagement,
                settings = container.settings,
                translation = container.translation,
                onBack = onBack,
                onOpenWork = { kind, id ->
                    onOpen(workOpenRoute(kind, id, container.settings.current.immersiveViewingMask))
                },
                onOpenAuthor = { uid -> onOpen(Route.Author(uid)) },
                onSearchTag = { tag -> onOpen(Route.SearchResults(tag, "tag")) },
                onOpenPixivision = { relatedId -> onOpen(Route.Pixivision(relatedId)) },
            )

            is Route.ProfileList -> ProfileListScreen(
                engagement = container.engagement,
                uid = route.uid,
                kind = route.kind,
                api = container.api,
                settings = container.settings,
                onBack = onBack,
                onOpenAuthor = { uid -> onOpen(Route.Author(uid)) },
                onOpenWork = { kind, id ->
                    onOpen(workOpenRoute(kind, id, container.settings.current.immersiveViewingMask))
                },
            )

            Route.Login -> LoginScreen(
                oauthClient = container.oauthClient,
                oauthCallbackRelay = container.oauthCallbackRelay,
                settingsStore = container.settings,
                onBack = onBack,
                onOpenNetworkSettings = { onOpen(Route.NetworkSettings) },
                onLoggedIn = {
                    container.onAccountSessionChanged()
                    onBack()
                },
            )

            Route.AccountManagement -> AccountManagementScreen(
                settings = container.settings,
                onBack = onBack,
                onAddAccount = { onOpen(Route.Login) },
                onOpenAccountInfo = { onOpen(Route.AccountInfo) },
                onSwitchAccount = { uid -> container.switchAccount(uid) },
                onRemoveAccount = { uid -> container.removeAccount(uid) },
                onLogoutAll = { container.logout() },
                onRefreshActiveCover = { container.refreshActiveAccountCover(forceDownload = true) },
            )

            Route.AccountInfo -> AccountInfoScreen(
                settings = container.settings,
                api = container.api,
                profileCache = container.selfProfileCache,
                coverCache = container.accountCoverCache,
                fanboxApi = container.fanboxApi,
                onBack = onBack,
                onOpenLogin = { onOpen(Route.Login) },
            )

            Route.Settings -> SettingsSplitHost(
                container = container,
                onOpen = onOpen,
                onBack = onBack,
            )

            Route.InteractionSettings -> InteractionSettingsScreen(
                settings = container.settings,
                onBack = onBack,
            )

            Route.ExternalLinksSettings -> ExternalLinksSettingsScreen(
                settings = container.settings,
                onBack = onBack,
            )

            Route.AppearanceSettings -> AppearanceSettingsScreen(
                settings = container.settings,
                onBack = onBack,
            )

            Route.LanguageSettings -> LanguageSettingsScreen(
                settings = container.settings,
                onBack = onBack,
            )

            Route.TranslationSettings, Route.TranslationContentScopes, Route.TranslationProfiles, is Route.TranslationEditor -> TranslationSettingsScreen(
                managing = route == Route.TranslationProfiles,
                customizingScopes = route == Route.TranslationContentScopes,
                editorId = (route as? Route.TranslationEditor)?.profileId,
                onManage = { onOpen(Route.TranslationProfiles) },
                onOpenContentScopes = { onOpen(Route.TranslationContentScopes) },
                onEdit = { id -> onOpen(Route.TranslationEditor(id)) },
                settings = container.settings,
                translation = container.translation,
                onBack = onBack,
            )

            Route.AutomationSettings -> AutomationSettingsScreen(
                settings = container.settings,
                onBack = onBack,
                onOpenViewerToolbarSettings = { onOpen(Route.ViewerToolbarSettings) },
            )

            Route.ViewerToolbarSettings -> ViewerToolbarSettingsScreen(
                settings = container.settings,
                onBack = onBack,
            )

            Route.NotificationSettings -> NotificationSettingsScreen(
                settings = container.settings,
                notifications = container.notifications,
                onBack = onBack,
            )

            Route.BrowseHistorySettings -> moe.huiguang.pixiv.ui.settings.BrowseHistoryManagementScreen(
                settings = container.settings,
                onBack = onBack,
                onOpenHistory = { onOpen(Route.History) },
            )

            Route.HomeWidgetsSettings -> moe.huiguang.pixiv.ui.settings.HomeWidgetsSettingsScreen(
                container = container,
                onBack = onBack,
                onOpenWidgetConfig = { appWidgetId -> onOpen(Route.WidgetConfig(appWidgetId)) },
            )

            is Route.WidgetConfig -> moe.huiguang.pixiv.widget.WidgetConfigScreen(
                appWidgetId = route.appWidgetId,
                onBack = onBack,
                onSaved = onBack,
            )

            Route.StorageManagement -> StorageManagementScreen(
                inspector = container.storageInspector,
                onBack = onBack,
            )

            Route.WebDavSync -> WebDavSyncScreen(
                settings = container.settings,
                syncEngine = container.webDavSyncEngine,
                onBack = onBack,
            )

            Route.NetworkSettings -> NetworkSettingsScreen(
                settings = container.settings,
                directNetwork = container.directNetwork,
                apiClient = container.api.client,
                onBack = onBack,
            )

            Route.ContentFilter -> ContentFilterScreen(
                settings = container.settings,
                api = container.api,
                fanboxApi = container.fanboxApi,
                onBack = onBack,
            )

            Route.QualitySettings -> QualitySettingsScreen(
                settings = container.settings,
                onBack = onBack,
            )

            Route.ShareFormat -> ShareFormatScreen(
                settings = container.settings,
                onBack = onBack,
            )

            Route.DownloadSettings -> DownloadSettingsScreen(
                settings = container.settings,
                downloadManager = container.downloadManager,
                onBack = onBack,
                onOpenHistory = { onOpen(Route.DownloadHistory) },
                onOpenNameFormat = { onOpen(Route.DownloadNameFormat) },
                onOpenFolderRule = { onOpen(Route.DownloadFolderRule) },
            )

            Route.DownloadHistory -> DownloadHistoryScreen(
                settings = container.settings,
                downloadManager = container.downloadManager,
                api = container.api,
                onBack = onBack,
                onOpenWork = { kind, id ->
                    onOpen(workOpenRoute(kind, id, container.settings.current.immersiveViewingMask))
                },
            )

            Route.DownloadNameFormat -> DownloadNameFormatScreen(
                settings = container.settings,
                onBack = onBack,
            )

            Route.DownloadFolderRule -> DownloadFolderRuleScreen(
                settings = container.settings,
                onBack = onBack,
            )

            Route.History -> HistoryScreen(
                api = container.api,
                settings = container.settings,
                onBack = onBack,
                onOpen = { entry -> onOpen(entry.toRoute(container.settings.current.immersiveViewingMask)) },
            )

            Route.Bookmarks -> BookmarksScreen(
                api = container.api,
                settings = container.settings,
                favorites = container.favorites,
                onBack = onBack,
                onOpen = { kind, id ->
                    onOpen(
                        workOpenRoute(
                            kind = when (kind) {
                                HistoryEntry.KIND_NOVEL -> "novel"
                                "manga" -> "manga"
                                else -> "illust"
                            },
                            id = id,
                            immersiveMask = container.settings.current.immersiveViewingMask,
                        ),
                    )
                },
                bookmarksCache = container.bookmarksCache,
                engagement = container.engagement,
                onLogin = { onOpen(Route.Login) },
            )

            is Route.TagBookmarks -> TagManagerScreen(
                initialTab = route.initialTab,
                api = container.api,
                settings = container.settings,
                onBack = onBack,
                onOpenTag = { tag -> onOpen(Route.SearchResults(tag, "tag")) },
            )

            is Route.UserBookmarks -> BookmarksScreen(
                api = container.api,
                settings = container.settings,
                favorites = container.favorites,
                onBack = onBack,
                onOpen = { kind, id ->
                    onOpen(
                        workOpenRoute(
                            kind = when (kind) {
                                HistoryEntry.KIND_NOVEL -> "novel"
                                "manga" -> "manga"
                                else -> "illust"
                            },
                            id = id,
                            immersiveMask = container.settings.current.immersiveViewingMask,
                        ),
                    )
                },
                targetUserId = route.uid,
                bookmarksCache = container.bookmarksCache,
                engagement = container.engagement,
            )

            Route.About -> AboutScreen(
                onBack = onBack,
                onOpenDoc = { doc -> onOpen(Route.AboutDoc(doc)) },
                settings = container.settings,
                onOpenDeveloperOptions = { onOpen(Route.DeveloperOptions) },
            )

            Route.DeveloperOptions -> DeveloperOptionsScreen(
                settings = container.settings,
                notifications = container.notifications,
                onBack = onBack,
                onOpenMockPage = { page -> onOpen(Route.DevMockPage(page)) },
            )

            is Route.DevMockPage -> if (route.page == "onboarding") {
                FirstLaunchOnboardingScreen(
                    settings = container.settings,
                    directNetwork = container.directNetwork,
                    apiClient = container.api.client,
                    webDavSyncEngine = container.webDavSyncEngine,
                    onFinish = { openLogin, _ ->
                        if (openLogin) {
                            onOpen(Route.Login)
                        }
                        onBack()
                    },
                    onDisagree = onBack,
                )
            } else {
                DevMockPageScreen(
                    page = route.page,
                    settings = container.settings,
                    onBack = onBack,
                    onOpenMockPage = { page -> onOpen(Route.DevMockPage(page)) },
                )
            }

            is Route.AboutDoc -> AboutDocScreen(
                doc = route.doc,
                onBack = onBack,
                onOpenDoc = { nextDoc -> onOpen(Route.AboutDoc(nextDoc)) },
            )

            Route.FanboxHome -> FanboxHomeScreen(
                api = container.fanboxApi,
                settings = container.settings,
                pixivApi = container.api,
                onBack = onBack,
                onOpenCreator = { creatorId -> onOpen(Route.FanboxCreator(creatorId)) },
                onOpenPost = { postId -> onOpen(Route.FanboxPost(postId)) },
                onOpenSettings = { onOpen(Route.FanboxSettings) },
            )

            Route.FanboxSettings -> FanboxSettingsScreen(
                api = container.fanboxApi,
                settings = container.settings,
                onRefreshExchangeRates = { force -> container.refreshFanboxExchangeRates(force) },
                onBack = onBack,
                onOpenHistory = { onOpen(Route.FanboxHistory) },
                pixivApi = container.api,
            )

            Route.FanboxHistory -> FanboxHistoryScreen(
                settings = container.settings,
                onBack = onBack,
                onOpenPost = { postId -> onOpen(Route.FanboxPost(postId)) },
                onOpenCreator = { creatorId -> onOpen(Route.FanboxCreator(creatorId)) },
            )

            is Route.FanboxCreator -> FanboxCreatorScreen(
                creatorId = route.creatorId,
                api = container.fanboxApi,
                settings = container.settings,
                onBack = onBack,
                onOpenPost = { postId -> onOpen(Route.FanboxPost(postId)) },
                onOpenPlan = { cid, pid -> onOpen(Route.FanboxPlanDetail(cid, pid)) },
                onOpenAuthor = { uid -> onOpen(Route.Author(uid)) },
                onOpenImagePreview = { urls, index ->
                    openFanboxImagePreview(urls, index, "fanbox_creator_${route.creatorId}", container.fanboxGalleryCache, onOpen)
                },
                translation = container.translation,
                pixivApi = container.api,
            )

            is Route.FanboxPlanDetail -> FanboxPlanScreen(
                creatorId = route.creatorId,
                planId = route.planId,
                api = container.fanboxApi,
                settings = container.settings,
                onBack = onBack,
                onOpenImagePreview = { urls, index ->
                    openFanboxImagePreview(urls, index, "fanbox_plan_${route.planId}", container.fanboxGalleryCache, onOpen)
                },
                translation = container.translation,
            )

            is Route.FanboxPost -> FanboxPostScreen(
                postId = route.postId,
                api = container.fanboxApi,
                settings = container.settings,
                onBack = onBack,
                onOpenCreator = { creatorId -> onOpen(Route.FanboxCreator(creatorId)) },
                onOpenPost = { nextId -> onOpen(Route.FanboxPost(nextId)) },
                onOpenComments = { postId, creatorId -> onOpen(Route.FanboxComments(postId, creatorId)) },
                onOpenImagePreview = { urls, index ->
                    openFanboxImagePreview(urls, index, "fanbox_${route.postId}", container.fanboxGalleryCache, onOpen)
                },
                translation = container.translation,
                pixivApi = container.api,
            )

            is Route.FanboxComments -> FanboxCommentsScreen(
                postId = route.postId,
                creatorId = route.creatorId,
                api = container.fanboxApi,
                settings = container.settings,
                onBack = onBack,
                translation = container.translation,
                pixivApi = container.api,
            )

            else -> PlaceholderScreen(
                title = stringResource(R.string.coming_soon),
                hint = comingSoon(),
                onBack = onBack,
            )
        }
    }
}

/**
 * Opens FANBOX images in the full swipeable [Route.FanboxImageViewer] gallery backed by
 * [container.fanboxDownloads] so multi-image posts support paging and isolated downloads.
 */
private fun openFanboxImagePreview(
    urls: List<String>,
    index: Int,
    tagPrefix: String,
    galleryCache: moe.huiguang.pixiv.ui.fanbox.FanboxGalleryCache,
    onOpen: (Route) -> Unit,
) {
    val safeUrls = urls.filter { it.startsWith("https://") || it.startsWith("http://") }
    if (safeUrls.isEmpty()) return
    val requestedOriginal = urls.getOrNull(index)
    val safeIndex = requestedOriginal?.let { safeUrls.indexOf(it) }?.takeIf { it >= 0 }
        ?: index.coerceIn(0, safeUrls.lastIndex)
    val safePrefix = tagPrefix
        .filter { it.isLetterOrDigit() || it == '_' || it == '-' }
        .take(64)
        .ifEmpty { "fanbox" }
    val pages = safeUrls.map { url ->
        IllustPage(
            regularUrl = url,
            originalUrl = url,
            width = 0,
            height = 0,
            smallUrl = url,
        )
    }
    galleryCache.put(safePrefix, pages)
    onOpen(Route.FanboxImageViewer(safePrefix, safeIndex))
}

/** Maps a search hit to the detail route for its work type. */
internal fun kindOf(item: SearchItem): String = when (item.category) {
    SearchCategory.MANGA -> "manga"
    SearchCategory.NOVEL -> "novel"
    else -> "illust"
}

/** Resolves the route to open when tapping a work card, honoring per-type immersive viewing mode. */
internal fun workOpenRoute(
    kind: String,
    id: String,
    immersiveMask: Int,
    illustType: Int = 0,
): Route {
    val normalizedKind = when {
        kind == "novel" -> "novel"
        kind == "manga" || illustType == 1 -> "manga"
        else -> "illust"
    }
    val enabled = when (normalizedKind) {
        "novel" -> (immersiveMask and ImmersiveViewingMask.NOVEL) != 0
        "manga" -> (immersiveMask and ImmersiveViewingMask.MANGA) != 0
        else -> (immersiveMask and ImmersiveViewingMask.ILLUST) != 0
    }
    if (!enabled) return Route.Detail(normalizedKind, id)
    return when {
        normalizedKind == "novel" -> Route.Reader(id)
        illustType == 2 -> Route.Detail(normalizedKind, id)
        else -> Route.Viewer(illustId = id, page = 0, immersive = true, kind = normalizedKind)
    }
}

internal fun workOpenRoute(item: SearchItem, immersiveMask: Int): Route =
    workOpenRoute(kindOf(item), item.id, immersiveMask)

/** Opens a history row on the page that produced it. */
internal fun HistoryEntry.toRoute(immersiveMask: Int = 0): Route = when (kind) {
    HistoryEntry.KIND_TAG -> Route.SearchResults(title, if (exactTag) SearchMode.EXACT.key else SearchMode.TAG.key)
    HistoryEntry.KIND_AUTHOR -> Route.Author(pid)
    HistoryEntry.KIND_PIXIVISION -> Route.Pixivision(pid)
    HistoryEntry.KIND_NOVEL -> workOpenRoute("novel", pid, immersiveMask)
    else -> workOpenRoute(
        kind = if (illustType == 1) "manga" else "illust",
        id = pid,
        immersiveMask = immersiveMask,
        illustType = illustType,
    )
}
