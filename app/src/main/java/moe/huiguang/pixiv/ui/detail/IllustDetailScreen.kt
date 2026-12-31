/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.detail

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.media.DownloadManager
import moe.huiguang.pixiv.data.media.ImageDownloader
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.net.TranslationService
import moe.huiguang.pixiv.data.repo.EngagementRepository
import moe.huiguang.pixiv.data.store.FavoriteStore
import moe.huiguang.pixiv.data.store.MangaProgressStore
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.ui.manga.MangaDetailContent

/**
 * Illustration / ugoira work detail screen.
 *
 * When a PID opened via `/artworks/{id}` resolves to a manga (`illustType == 1`),
 * delegates the already-loaded [ArtworkDetailController] straight into
 * [MangaDetailContent] without re-fetching.
 */
@Composable
fun IllustDetailScreen(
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
    onOpenSeries: (String, String, String) -> Unit,
    onOpenLinked: (String, String) -> Unit,
    onSearchTag: (String) -> Unit,
    onOpenAsNovel: (String) -> Unit,
    onOpenFanboxCreator: (String) -> Unit = {},
    onOpenFanboxPost: (String) -> Unit = {},
    translation: TranslationService? = null,
    favorites: FavoriteStore? = null,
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

    if (controller.detail?.illustType == 1) {
        MangaDetailContent(
            controller = controller,
            api = api,
            mangaProgress = mangaProgress,
            onBack = onBack,
            onOpenViewer = onOpenViewer,
            onOpenComments = onOpenComments,
            onOpenAuthor = onOpenAuthor,
            onOpenSeries = { seriesId, startId -> onOpenSeries("manga", seriesId, startId) },
            onOpenLinked = onOpenLinked,
            onSearchTag = onSearchTag,
            onOpenAsNovel = onOpenAsNovel,
            onOpenFanboxCreator = onOpenFanboxCreator,
            onOpenFanboxPost = onOpenFanboxPost,
            translation = translation,
            favorites = favorites,
        )
        return
    }

    ArtworkDetailScaffold(
        controller = controller,
        kind = ArtworkDetailKind.ILLUST,
        api = api,
        onBack = onBack,
        onOpenViewer = onOpenViewer,
        onOpenComments = onOpenComments,
        onOpenAuthor = onOpenAuthor,
        onOpenSeries = { seriesId, startId -> onOpenSeries("illust", seriesId, startId) },
        onOpenLinked = onOpenLinked,
        onSearchTag = onSearchTag,
        onOpenAsNovel = onOpenAsNovel,
        onOpenFanboxCreator = onOpenFanboxCreator,
        onOpenFanboxPost = onOpenFanboxPost,
        primaryViewIcon = { _, _ -> LucideThin.Maximize2 },
        primaryViewDescription = { _, _ -> stringResource(R.string.detail_action_view_image) },
        translation = translation,
        favorites = favorites,
    )
}
