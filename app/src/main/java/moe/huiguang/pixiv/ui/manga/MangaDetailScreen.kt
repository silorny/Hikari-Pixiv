/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.manga

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import com.itos.coui.icons.CouiIcons
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.media.DownloadManager
import moe.huiguang.pixiv.data.media.ImageDownloader
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.net.TranslationService
import moe.huiguang.pixiv.data.repo.EngagementRepository
import moe.huiguang.pixiv.data.store.MangaProgressStore
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.components.resolveDetailImageUrl
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.ui.detail.ArtworkCache
import moe.huiguang.pixiv.ui.detail.ArtworkDetailController
import moe.huiguang.pixiv.ui.detail.ArtworkDetailKind
import moe.huiguang.pixiv.ui.detail.ArtworkDetailScaffold
import moe.huiguang.pixiv.ui.detail.rememberArtworkDetailController

/**
 * Dedicated Manga work detail screen, independent from illustration detail so
 * chapter/reading-direction/multi-page manga UX can evolve independently.
 */
@Composable
fun MangaDetailScreen(
    workId: String,
    api: PixivApi,
    cache: ArtworkCache,
    downloads: ImageDownloader,
    downloadManager: DownloadManager? = null,
    engagement: EngagementRepository,
    settings: SettingsStore,
    mangaProgress: MangaProgressStore? = null,
    onBack: () -> Unit,
    onOpenViewer: (Int) -> Unit,
    onOpenComments: (replyId: String?, focus: Boolean, authorId: String?, commentsDisabled: Boolean) -> Unit,
    onOpenAuthor: (String) -> Unit,
    onOpenSeries: (String, String) -> Unit,
    onOpenLinked: (String, String) -> Unit,
    onSearchTag: (String) -> Unit,
    onOpenAsNovel: (String) -> Unit,
    onOpenFanboxCreator: (String) -> Unit = {},
    onOpenFanboxPost: (String) -> Unit = {},
    translation: TranslationService? = null,
) {
    val controller = rememberArtworkDetailController(
        workId = workId,
        api = api,
        cache = cache,
        downloads = downloads,
        downloadManager = downloadManager,
        engagement = engagement,
        settings = settings,
    )
    MangaDetailContent(
        controller = controller,
        api = api,
        mangaProgress = mangaProgress,
        onBack = onBack,
        onOpenViewer = onOpenViewer,
        onOpenComments = onOpenComments,
        onOpenAuthor = onOpenAuthor,
        onOpenSeries = onOpenSeries,
        onOpenLinked = onOpenLinked,
        onSearchTag = onSearchTag,
        onOpenAsNovel = onOpenAsNovel,
        onOpenFanboxCreator = onOpenFanboxCreator,
        onOpenFanboxPost = onOpenFanboxPost,
        translation = translation,
    )
}

/**
 * Renders manga-specific detail behavior over an already initialized
 * [ArtworkDetailController], allowing seamless handoff from URL-resolved routes.
 */
@Composable
fun MangaDetailContent(
    controller: ArtworkDetailController,
    api: PixivApi,
    mangaProgress: MangaProgressStore? = null,
    onBack: () -> Unit,
    onOpenViewer: (Int) -> Unit,
    onOpenComments: (replyId: String?, focus: Boolean, authorId: String?, commentsDisabled: Boolean) -> Unit,
    onOpenAuthor: (String) -> Unit,
    onOpenSeries: (String, String) -> Unit,
    onOpenLinked: (String, String) -> Unit,
    onSearchTag: (String) -> Unit,
    onOpenAsNovel: (String) -> Unit,
    onOpenFanboxCreator: (String) -> Unit = {},
    onOpenFanboxPost: (String) -> Unit = {},
    translation: TranslationService? = null,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var resumeTick by remember(controller.workId) { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val savedProgress = remember(controller.workId, mangaProgress, resumeTick) {
        mangaProgress?.mark(controller.workId)?.takeIf { it.page > 0 }
    }
    val context = LocalContext.current
    val preloadPages = controller.settingsState.mangaPreloadPages.coerceIn(0, 6)
    val mangaQuality = controller.settingsState.mangaViewerQuality
    LaunchedEffect(
        controller.workId,
        controller.pages,
        controller.offlineChecked,
        controller.offlineRecord,
        preloadPages,
        mangaQuality,
        savedProgress?.page,
    ) {
        if (preloadPages <= 0 || !controller.offlineChecked || controller.pages.isEmpty()) {
            return@LaunchedEffect
        }
        val localUris = controller.offlineRecord?.localPageUris.orEmpty()
        val pages = controller.pages
        val start = (savedProgress?.page ?: 0).coerceIn(0, pages.lastIndex)
        val endExclusive = (start + preloadPages).coerceAtMost(pages.size)
        val loader = SingletonImageLoader.get(context)
        for (idx in start until endExclusive) {
            if (localUris[idx] != null) continue
            val page = pages[idx]
            val url = resolveDetailImageUrl(page.smallUrl, page.regularUrl, page.originalUrl, mangaQuality)
                .ifBlank { page.originalUrl }
            if (url.isNotBlank()) {
                loader.enqueue(ImageRequest.Builder(context).data(url).build())
            }
        }
    }
    ArtworkDetailScaffold(
        controller = controller,
        kind = ArtworkDetailKind.MANGA,
        api = api,
        onBack = onBack,
        onOpenViewer = { page ->
            onOpenViewer(if (page == 0 && savedProgress != null) savedProgress.page else page)
        },
        onOpenComments = onOpenComments,
        onOpenAuthor = onOpenAuthor,
        onOpenSeries = onOpenSeries,
        onOpenLinked = onOpenLinked,
        onSearchTag = onSearchTag,
        onOpenAsNovel = onOpenAsNovel,
        onOpenFanboxCreator = onOpenFanboxCreator,
        onOpenFanboxPost = onOpenFanboxPost,
        primaryViewIcon = { detail, pages ->
            val multiPage = maxOf(pages.size, detail.pageCount) > 1
            if (multiPage) CouiIcons.Filled.BookOpen else LucideThin.Maximize2
        },
        primaryViewDescription = { detail, pages ->
            val total = maxOf(pages.size, detail.pageCount, savedProgress?.totalPages ?: 0)
            when {
                savedProgress != null && total > 1 ->
                    stringResource(R.string.manga_resume_action_fmt, (savedProgress.page + 1).coerceAtMost(total), total)
                total > 1 -> stringResource(R.string.detail_action_read_manga)
                else -> stringResource(R.string.detail_action_view_image)
            }
        },
        translation = translation,
    )
}
