/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package moe.huiguang.pixiv.ui.detail

import moe.huiguang.pixiv.design.components.movingHeader
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.Resources
import android.widget.Toast
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import moe.huiguang.pixiv.data.net.TranslationScope
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.touchSelection
import moe.huiguang.pixiv.ui.common.rememberEditedTagNames
import moe.huiguang.pixiv.ui.common.rememberTopBarMenuBounds
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.AsyncImage
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.shape.CouiShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiColor
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.TopAppBarSurface
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.App
import moe.huiguang.pixiv.LocalPullDismissOverlayHost
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.media.DownloadManager
import moe.huiguang.pixiv.data.media.DownloadPageTarget
import moe.huiguang.pixiv.data.media.DownloadWorkRequest
import moe.huiguang.pixiv.data.media.ImageDownloader
import moe.huiguang.pixiv.data.media.OfflineIllustRecord
import moe.huiguang.pixiv.data.model.AuthorWorksWindow
import moe.huiguang.pixiv.data.model.CaptionTarget
import moe.huiguang.pixiv.data.model.FanboxLinkTarget
import moe.huiguang.pixiv.data.model.HistoryEntry
import moe.huiguang.pixiv.data.model.IllustDetail
import moe.huiguang.pixiv.data.model.IllustPage
import moe.huiguang.pixiv.data.model.SearchCategory
import moe.huiguang.pixiv.data.model.SearchItem
import moe.huiguang.pixiv.data.model.ShareFormatter
import moe.huiguang.pixiv.data.model.parseFanboxLinksFromHtml
import moe.huiguang.pixiv.data.model.parseFanboxUrl
import moe.huiguang.pixiv.data.model.parseLinkedWorks
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.net.TranslationService
import moe.huiguang.pixiv.ui.fanbox.FanboxLinksSection
import moe.huiguang.pixiv.data.repo.EngagementEvent
import moe.huiguang.pixiv.data.repo.EngagementKind
import moe.huiguang.pixiv.data.repo.EngagementRepository
import moe.huiguang.pixiv.data.store.ContentBadgeKind
import moe.huiguang.pixiv.data.store.ContentFilter
import moe.huiguang.pixiv.data.store.FavoriteEntry
import moe.huiguang.pixiv.data.store.FavoriteStore
import moe.huiguang.pixiv.data.store.ImageQuality
import moe.huiguang.pixiv.data.store.SettingsState
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.CenteredReadableBox
import moe.huiguang.pixiv.design.components.ArcLoadingSpinner
import moe.huiguang.pixiv.design.components.ArtworkCard
import moe.huiguang.pixiv.design.components.CircleTopBarButton
import moe.huiguang.pixiv.design.components.ContentBadgeRow
import moe.huiguang.pixiv.design.components.DetailActionBar
import moe.huiguang.pixiv.design.components.DetailActionItem
import moe.huiguang.pixiv.design.components.DetailContentMaxWidth
import moe.huiguang.pixiv.design.components.DetailSkeleton
import moe.huiguang.pixiv.design.components.detailCoverHeight
import moe.huiguang.pixiv.design.components.FollowChip
import moe.huiguang.pixiv.design.components.GlowSurface
import moe.huiguang.pixiv.design.components.RetryErrorState
import moe.huiguang.pixiv.design.components.artworkSource
import moe.huiguang.pixiv.design.components.captureBeforePress
import moe.huiguang.pixiv.design.components.cardCapture
import moe.huiguang.pixiv.design.components.rememberArtworkAnchor
import moe.huiguang.pixiv.design.components.ArtworkAnchor
import moe.huiguang.pixiv.design.components.CoverImage
import moe.huiguang.pixiv.design.components.rememberControlAnchor
import moe.huiguang.pixiv.design.components.withMotion
import moe.huiguang.pixiv.design.components.RetryableImage
import moe.huiguang.pixiv.design.components.StatCapsule
import moe.huiguang.pixiv.design.components.StatValue
import moe.huiguang.pixiv.design.components.TagButton
import moe.huiguang.pixiv.design.components.buildWorkTagChips
import moe.huiguang.pixiv.design.components.contentTagColors
import moe.huiguang.pixiv.design.components.deriveMultiPageUrl
import moe.huiguang.pixiv.design.components.detailMaxDecodeSizePx
import moe.huiguang.pixiv.design.components.formatUiError
import moe.huiguang.pixiv.design.components.isDarkBackdrop
import moe.huiguang.pixiv.design.components.resolveCardLiked
import moe.huiguang.pixiv.design.components.resolveDetailImageUrl
import moe.huiguang.pixiv.design.components.resolveWaterfallThumbUrl
import moe.huiguang.pixiv.design.components.toFavoriteEntry
import moe.huiguang.pixiv.design.components.waterfallMaxDecodeSizePx
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.ui.viewer.UgoiraPlayback
import moe.huiguang.pixiv.ui.viewer.UgoiraPlayer
import moe.huiguang.pixiv.design.rememberAdaptiveGridColumns
import moe.huiguang.pixiv.design.rememberIsLandscapeSplit
import moe.huiguang.pixiv.design.shape.CachedCouiShape
import moe.huiguang.pixiv.nav.ViewerReturnSource
import moe.huiguang.pixiv.nav.rememberDetailPreview
import moe.huiguang.pixiv.nav.withViewerReturn
import moe.huiguang.pixiv.ui.comments.CommentsEntry
import moe.huiguang.pixiv.ui.comments.rememberCommentPreview
import moe.huiguang.pixiv.ui.common.ExternalLinkConfirmDialog
import moe.huiguang.pixiv.ui.common.IntroCard
import moe.huiguang.pixiv.ui.common.LinkedWorksSection
import moe.huiguang.pixiv.ui.common.MENU_VISIBILITY_PRIVATE
import moe.huiguang.pixiv.ui.common.MENU_VISIBILITY_PUBLIC
import moe.huiguang.pixiv.ui.common.MENU_VISIBILITY_REMOVE
import moe.huiguang.pixiv.ui.common.SeriesSection
import moe.huiguang.pixiv.ui.common.TagDetailBottomSheet
import moe.huiguang.pixiv.ui.common.VisibilityChoiceDialog
import moe.huiguang.pixiv.ui.common.TranslationOrigin
import moe.huiguang.pixiv.ui.common.WorkMetaHeader
import moe.huiguang.pixiv.ui.common.WorkTagDisplayMode
import moe.huiguang.pixiv.ui.common.WorkTagsHeader
import moe.huiguang.pixiv.ui.common.buildVisibilityMenuItems
import moe.huiguang.pixiv.ui.common.copyPlainText
import moe.huiguang.pixiv.ui.common.openExternalUrl
import moe.huiguang.pixiv.ui.common.rememberTranslatedWorkTitle
import moe.huiguang.pixiv.ui.common.smoothScrollStaggeredGridToTop
import moe.huiguang.pixiv.ui.common.toggleBlockedTagWithToast
import moe.huiguang.pixiv.ui.common.translationOriginStatusText
import java.text.NumberFormat

/** Visual mode distinguishing illustration/ugoira details from manga details. */
enum class ArtworkDetailKind(val routeKind: String) {
    ILLUST("illust"),
    MANGA("manga"),
}

/** Shared state holder and data/engagement controller for both illustration and manga details. */
@Stable
class ArtworkDetailController internal constructor(
    val workId: String,
    private val context: android.content.Context,
    private val resources: Resources,
    private val scope: CoroutineScope,
    private val downloads: ImageDownloader,
    private val downloadManager: DownloadManager?,
    private val engagement: EngagementRepository,
    private val api: PixivApi,
    private val settings: SettingsStore,
) {
    internal val animationSource get() = downloads.ugoira
    var detail by mutableStateOf<IllustDetail?>(null)
        internal set
    var pages by mutableStateOf<List<IllustPage>>(emptyList())
        internal set
    var loading by mutableStateOf(true)
        internal set
    var error by mutableStateOf<String?>(null)
        internal set
    var reloadKey by mutableIntStateOf(0)
        internal set
    var offlineRecord by mutableStateOf<OfflineIllustRecord?>(null)
        internal set
    var offlineChecked by mutableStateOf(downloadManager == null)
        internal set
    var avatar by mutableStateOf<String?>(null)
        internal set
    var authorWorks by mutableStateOf<List<SearchItem>>(emptyList())
        internal set
    var authorWorksWindow by mutableStateOf<AuthorWorksWindow?>(null)
        internal set
    var authorWorksHasNewer by mutableStateOf(false)
        internal set
    var authorWorksHasOlder by mutableStateOf(false)
        internal set
    var authorWorksLoadingNewer by mutableStateOf(false)
        internal set
    var authorWorksLoadingOlder by mutableStateOf(false)
        internal set
    var authorWorksNewerError by mutableStateOf(false)
        internal set
    var authorWorksOlderError by mutableStateOf(false)
        internal set
    var authorWorksPrependTick by mutableIntStateOf(0)
        internal set
    var lastPrependedCount by mutableIntStateOf(0)
        internal set
    var relatedWorks by mutableStateOf<List<SearchItem>>(emptyList())
        internal set
    var relatedNextIds by mutableStateOf<List<String>>(emptyList())
        internal set
    var relatedLoading by mutableStateOf(false)
        internal set
    var relatedLoadingMore by mutableStateOf(false)
        internal set
    var relatedMoreErrorMessage by mutableStateOf<String?>(null)
        internal set
    var pendingExternalUrl by mutableStateOf<String?>(null)
        internal set
    var externalLinkDialogVisible by mutableStateOf(false)
        internal set
    var isFavorite by mutableStateOf(false)
        internal set
    var isFavoritePrivate by mutableStateOf<Boolean?>(null)
        internal set
    var followedAuthors by mutableStateOf<Map<String, Boolean>>(emptyMap())
        internal set
    var followedPrivate by mutableStateOf<Map<String, Boolean>>(emptyMap())
        internal set
    var bookmarkedIllusts by mutableStateOf<Map<String, Boolean>>(emptyMap())
        internal set
    var bookmarkedNovels by mutableStateOf<Map<String, Boolean>>(emptyMap())
        internal set
    var bookmarkVisibilityDialogVisible by mutableStateOf(false)
        internal set
    var followVisibilityDialogVisible by mutableStateOf(false)
        internal set
    var settingsState by mutableStateOf(SettingsState())
        internal set

    fun requestReload() {
        reloadKey++
    }

    private inline fun requireSignedIn(block: () -> Unit) {
        if (settingsState.session == null) {
            Toast.makeText(context, resources.getString(R.string.bookmarks_need_login), Toast.LENGTH_SHORT).show()
        } else {
            block()
        }
    }

    private fun IllustDetail.toFavoriteEntry(): FavoriteEntry = FavoriteEntry(
        id = id,
        title = title,
        thumbUrl = thumbUrl,
        userName = userName,
        userId = userId,
        kind = HistoryEntry.KIND_ILLUST,
        illustType = illustType,
        savedAt = System.currentTimeMillis(),
    )

    fun toggleFollow() {
        val uid = detail?.userId ?: return
        requireSignedIn { engagement.toggleFollow(uid) }
    }

    fun followWithVisibility(makePrivate: Boolean) {
        val uid = detail?.userId ?: return
        requireSignedIn { engagement.followWithVisibility(uid, makePrivate) }
    }

    fun openFollowVisibilityPicker() {
        if (detail?.userId.isNullOrEmpty()) return
        requireSignedIn { followVisibilityDialogVisible = true }
    }

    fun toggleFavorite() {
        val work = detail ?: return
        requireSignedIn { engagement.toggleBookmark(work.toFavoriteEntry()) }
    }

    fun toggleRelatedBookmark(item: SearchItem) {
        requireSignedIn {
            engagement.toggleBookmark(
                entry = item.toFavoriteEntry(),
                fallbackBookmarked = item.isBookmarked,
            )
        }
    }

    fun favoriteWithVisibility(makePrivate: Boolean) {
        val work = detail ?: return
        requireSignedIn { engagement.bookmarkWithVisibility(work.toFavoriteEntry(), makePrivate) }
    }

    fun openBookmarkVisibilityPicker() {
        if (detail == null) return
        requireSignedIn { bookmarkVisibilityDialogVisible = true }
    }

    fun toggleBlockedTag(tag: String) {
        toggleBlockedTagWithToast(context, resources, settings, tag)
    }

    fun toggleFavoriteTag(tag: String): Boolean = settings.toggleFavoriteTag(tag)

    fun downloadAll() {
        val work = detail ?: return
        val targets = pages.ifEmpty {
            listOf(IllustPage(work.previewUrl, work.originalUrl, work.width, work.height))
        }
        val typeLabel = resources.getString(
            when (work.illustType) {
                1 -> R.string.filter_manga
                2 -> R.string.work_type_ugoira
                else -> R.string.filter_illust
            },
        )
        if (downloadManager != null) {
            val req = DownloadWorkRequest(
                workId = work.id,
                kind = HistoryEntry.KIND_ILLUST,
                illustType = work.illustType,
                title = work.title,
                userName = work.userName,
                userId = work.userId,
                thumbUrl = work.thumbUrl,
                xRestrict = work.xRestrict,
                aiType = work.aiType,
                typeLabel = typeLabel,
                allPages = true,
                items = targets.mapIndexed { index, page ->
                    DownloadPageTarget.RemoteImage(index, page.originalUrl)
                },
                offlineIllust = work,
                offlinePages = targets,
            )
            downloadManager.enqueue(req)
            Toast.makeText(
                context,
                resources.getString(R.string.download_task_enqueued),
                Toast.LENGTH_SHORT,
            ).show()
        } else {
            scope.launch {
                var ok = 0
                targets.forEachIndexed { index, page ->
                    val name = ImageDownloader.fileNameFor(page.originalUrl, work.id, index)
                    runCatching {
                        if (work.illustType == 2) downloads.saveGif(context, work.id, name.substringBeforeLast('.') + ".gif").displayPath
                        else downloads.download(context, page.originalUrl, name)
                    }
                        .onSuccess { ok++ }
                }
                Toast.makeText(
                    context,
                    resources.getString(R.string.detail_download_done, ok, targets.size),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    internal fun loadMoreAuthorWorks(older: Boolean) {
        val currentWork = detail ?: return
        val uid = currentWork.userId
        val win = authorWorksWindow ?: return
        if (uid.isEmpty()) return
        if (older) {
            if (!win.hasOlder || authorWorksLoadingOlder) return
            authorWorksLoadingOlder = true
            authorWorksOlderError = false
        } else {
            if (!win.hasNewer || authorWorksLoadingNewer) return
            authorWorksLoadingNewer = true
            authorWorksNewerError = false
        }
        scope.launch {
            try {
                val updated = api.authorWorksWindowMore(uid, win, older = older, batchSize = 18)
                val prevList = authorWorks
                val prevFirstId = prevList.firstOrNull()?.id
                val merged = mergeCurrentIntoNeighbors(updated.items, currentWork)
                authorWorksWindow = updated
                authorWorks = merged
                authorWorksHasNewer = updated.hasNewer
                authorWorksHasOlder = updated.hasOlder
                if (!older && prevFirstId != null) {
                    val prepended = merged.indexOfFirst { it.id == prevFirstId }.coerceAtLeast(0)
                    if (prepended > 0) {
                        lastPrependedCount = prepended
                        authorWorksPrependTick++
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (_: Throwable) {
                if (older) authorWorksOlderError = true else authorWorksNewerError = true
            } finally {
                if (older) authorWorksLoadingOlder = false else authorWorksLoadingNewer = false
            }
        }
    }

    internal suspend fun loadMoreRelated(batch: List<String>) {
        if (batch.isEmpty()) return
        relatedLoadingMore = true
        relatedMoreErrorMessage = null
        try {
            val fresh = api.relatedIllustsByIds(batch)
            val known = relatedWorks.mapTo(HashSet()) { it.id }.apply { add(workId) }
            relatedWorks = relatedWorks + fresh.filter { known.add(it.id) }
            relatedNextIds = relatedNextIds.drop(batch.size)
        } catch (c: CancellationException) {
            throw c
        } catch (err: Throwable) {
            relatedMoreErrorMessage = formatUiError(err, resources)
        } finally {
            relatedLoadingMore = false
        }
    }
}

/**
 * Remembers and drives data loading, offline restoration, history recording, and engagement sync
 * for an illustration or manga work.
 */
@Composable
fun rememberArtworkDetailController(
    workId: String,
    api: PixivApi,
    cache: ArtworkCache,
    downloads: ImageDownloader,
    downloadManager: DownloadManager?,
    engagement: EngagementRepository,
    settings: SettingsStore,
): ArtworkDetailController {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val cached = remember(workId) { cache.get(workId) }
    val controller = remember(workId, api, cache, downloads, downloadManager, engagement, settings) {
        ArtworkDetailController(
            workId = workId,
            context = context,
            resources = resources,
            scope = scope,
            downloads = downloads,
            downloadManager = downloadManager,
            engagement = engagement,
            api = api,
            settings = settings,
        ).apply {
            detail = cached?.detail
            pages = cached?.pages ?: emptyList()
            loading = cached == null
            authorWorks = cached?.detail?.let { mergeCurrentIntoNeighbors(it.authorNeighborWorks, it) } ?: emptyList()
        }
    }

    val offlineRevision = downloadManager?.offlineRevision?.collectAsState()?.value ?: 0
    var resumeTick by remember { mutableIntStateOf(0) }
    val bookmarkedIllusts by engagement.bookmarkedIllusts.collectAsState()
    val bookmarkedIllustPrivate by engagement.bookmarkedIllustPrivate.collectAsState()
    val bookmarkedNovels by engagement.bookmarkedNovels.collectAsState()
    val followedAuthors by engagement.followedAuthors.collectAsState()
    val followedPrivate by engagement.followedPrivate.collectAsState()
    val settingsState by settings.state.collectAsState()

    controller.isFavorite = bookmarkedIllusts[workId] ?: (controller.detail?.bookmarkId != null)
    controller.isFavoritePrivate = if (controller.isFavorite) {
        bookmarkedIllustPrivate[workId] ?: controller.detail?.isBookmarkPrivate
    } else {
        null
    }
    controller.followedAuthors = followedAuthors
    controller.followedPrivate = followedPrivate
    controller.bookmarkedIllusts = bookmarkedIllusts
    controller.bookmarkedNovels = bookmarkedNovels
    controller.settingsState = settingsState

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(engagement, workId, controller.detail?.userId) {
        engagement.events.collect { event ->
            val currentWork = controller.detail
            when (event) {
                is EngagementEvent.Succeeded -> {
                    val matchesWork = event.kind == EngagementKind.ILLUST && event.id == workId
                    if (matchesWork && currentWork != null) {
                        val bid = if (event.active) engagement.bookmarkIdOf(workId, novel = false) else null
                        val updated = currentWork.copy(
                            bookmarkId = bid,
                            isBookmarkPrivate = if (event.active) {
                                engagement.bookmarkPrivacyOf(workId, novel = false)
                            } else {
                                null
                            },
                        )
                        controller.detail = updated
                        cache.put(workId, ArtworkCache.Entry(updated, controller.pages))
                        val toastRes = when {
                            !event.active -> R.string.detail_unfavorited
                            updated.isBookmarkPrivate == true -> R.string.detail_favorited_private
                            else -> R.string.detail_favorited
                        }
                        Toast.makeText(
                            context,
                            resources.getString(toastRes),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }

                is EngagementEvent.Failed -> {
                    val matchesWork = event.kind == EngagementKind.ILLUST && event.id == workId
                    val matchesAuthor = event.kind == EngagementKind.FOLLOW && event.id == currentWork?.userId
                    if (matchesWork || matchesAuthor) {
                        Toast.makeText(
                            context,
                            event.reason?.takeIf { it.isNotBlank() } ?: resources.getString(R.string.action_failed),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            }
        }
    }

    LaunchedEffect(controller.detail?.id, controller.detail?.bookmarkId, controller.detail?.isBookmarkPrivate) {
        val work = controller.detail ?: return@LaunchedEffect
        engagement.syncBookmark(
            id = work.id,
            novel = false,
            bookmarkId = work.bookmarkId,
            entry = FavoriteEntry(
                id = work.id,
                title = work.title,
                thumbUrl = work.thumbUrl,
                userName = work.userName,
                userId = work.userId,
                kind = "illust",
                illustType = work.illustType,
                savedAt = System.currentTimeMillis(),
            ),
            isPrivate = work.isBookmarkPrivate,
        )
    }

    LaunchedEffect(workId, offlineRevision) {
        val offline = downloadManager?.loadOfflineIllust(workId)
        controller.offlineRecord = offline
        if (offline != null) {
            val restoredPages = offline.resolvedPages()
            if (controller.detail == null) {
                controller.detail = offline.detail
                controller.pages = restoredPages
                cache.put(workId, ArtworkCache.Entry(offline.detail, restoredPages))
                controller.error = null
                controller.loading = false
            } else if (controller.pages.isEmpty()) {
                controller.pages = restoredPages
            }
        }
        controller.offlineChecked = true
    }

    LaunchedEffect(workId, controller.reloadKey) {
        if (cached != null && controller.reloadKey == 0) return@LaunchedEffect
        val offline = downloadManager?.loadOfflineIllust(workId)
        if (offline != null) {
            controller.offlineRecord = offline
            val restoredPages = offline.resolvedPages()
            if (controller.detail == null) {
                controller.detail = offline.detail
                controller.pages = restoredPages
                cache.put(workId, ArtworkCache.Entry(offline.detail, restoredPages))
                controller.error = null
                controller.loading = false
            } else if (controller.pages.isEmpty()) {
                controller.pages = restoredPages
            }
        }
        controller.offlineChecked = true
        if (controller.detail == null) {
            controller.loading = true
            controller.error = null
        }
        runCatching {
            val loaded = api.illust(workId) ?: error(resources.getString(R.string.error_illust_not_found))
            val loadedPages = api.illustPages(workId)
            cache.put(workId, ArtworkCache.Entry(loaded, loadedPages))
            loaded to loadedPages
        }.onSuccess { (d, p) ->
            controller.detail = d
            controller.pages = p
            controller.error = null
        }.onFailure { err ->
            val fallbackOffline = offline ?: downloadManager?.loadOfflineIllust(workId)
            if (fallbackOffline != null) {
                val restoredPages = fallbackOffline.resolvedPages()
                controller.offlineRecord = fallbackOffline
                if (controller.detail == null) controller.detail = fallbackOffline.detail
                if (controller.pages.isEmpty()) controller.pages = restoredPages
                cache.put(workId, ArtworkCache.Entry(controller.detail ?: fallbackOffline.detail, controller.pages))
                controller.error = null
            } else if (controller.detail == null) {
                controller.error = formatUiError(err, resources)
            }
        }
        controller.loading = false
    }

    LaunchedEffect(workId, resumeTick) {
        val fresh = runCatching { api.illust(workId) }.getOrNull() ?: return@LaunchedEffect
        controller.detail = fresh
        cache.put(workId, ArtworkCache.Entry(fresh, controller.pages))
        engagement.syncBookmark(
            id = fresh.id,
            novel = false,
            bookmarkId = fresh.bookmarkId,
            isPrivate = fresh.isBookmarkPrivate,
        )
    }

    LaunchedEffect(controller.detail?.userId, resumeTick) {
        val currentWork = controller.detail ?: return@LaunchedEffect
        val uid = currentWork.userId
        controller.avatar = cache.avatar(uid) ?: currentWork.userAvatarUrl.takeIf { it.isNotEmpty() }
        if (currentWork.authorNeighborWorks.isNotEmpty() && controller.authorWorks.size <= 1) {
            controller.authorWorks = mergeCurrentIntoNeighbors(currentWork.authorNeighborWorks, currentWork)
        }
        runCatching { api.user(uid) }.getOrNull()?.let { u ->
            engagement.syncFollow(uid, u.isFollowed)
            if (controller.avatar == null && u.avatarUrl.isNotEmpty()) {
                cache.putAvatar(uid, u.avatarUrl)
                controller.avatar = u.avatarUrl
            }
        }
        if (controller.authorWorksWindow == null && uid.isNotEmpty()) {
            val window = runCatching { api.authorWorksWindowInit(uid, workId, radius = 9) }.getOrNull()
            if (window != null && window.items.isNotEmpty()) {
                controller.authorWorksWindow = window
                controller.authorWorksHasNewer = window.hasNewer
                controller.authorWorksHasOlder = window.hasOlder
                controller.authorWorks = mergeCurrentIntoNeighbors(window.items, currentWork)
            } else if (controller.authorWorks.size < 5) {
                val fetched = runCatching { api.authorNeighborWorks(uid, workId, radius = 6) }.getOrNull()
                if (!fetched.isNullOrEmpty() && fetched.size >= controller.authorWorks.size) {
                    controller.authorWorks = mergeCurrentIntoNeighbors(fetched, currentWork)
                }
            }
        }
    }

    LaunchedEffect(workId, controller.reloadKey) {
        controller.relatedLoading = true
        controller.relatedMoreErrorMessage = null
        try {
            val page = api.relatedIllustsInit(workId, limit = 18)
            val seen = HashSet<String>().apply { add(workId) }
            controller.relatedWorks = page.items.filter { seen.add(it.id) }
            controller.relatedNextIds = page.nextIds.filter { it !in seen }
        } catch (c: CancellationException) {
            throw c
        } catch (err: Throwable) {
            if (controller.relatedWorks.isEmpty()) {
                controller.relatedMoreErrorMessage = formatUiError(err, resources)
            }
        } finally {
            controller.relatedLoading = false
        }
    }

    LaunchedEffect(controller.detail?.id) {
        val work = controller.detail ?: return@LaunchedEffect
        settings.addHistory(
            HistoryEntry(
                pid = work.id,
                kind = HistoryEntry.KIND_ILLUST,
                title = work.title,
                thumbUrl = work.thumbUrl,
                at = System.currentTimeMillis(),
                userName = work.userName,
                illustType = work.illustType,
                xRestrict = work.xRestrict,
                aiType = work.aiType,
                tags = work.tags,
            ),
        )
    }

    return controller
}

/**
 * Shared scaffold for both illustration/ugoira and manga detail pages.
 *
 * Order follows the agreed reading flow: cover -> type/PID -> author -> compact stats ->
 * caption -> optional type-specific extras -> series/linked works -> tags ->
 * author's other works -> comment preview -> related waterfall.
 */
@Composable
fun ArtworkDetailScaffold(
    controller: ArtworkDetailController,
    kind: ArtworkDetailKind,
    api: PixivApi,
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
    primaryViewIcon: @Composable (IllustDetail, List<IllustPage>) -> ImageVector = { _, _ -> LucideThin.Maximize2 },
    primaryViewDescription: @Composable (IllustDetail, List<IllustPage>) -> String = { _, _ ->
        stringResource(R.string.detail_action_view_image)
    },
    afterMetadataContent: (@Composable (IllustDetail, List<IllustPage>, Int) -> Unit)? = null,
    translation: TranslationService? = null,
    favorites: FavoriteStore? = null,
) {
    val colors = CouiPageDefaults.themeColors()
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val dark = CouiTheme.isDark
    val windowBackdrop = rememberCouiWindowBackdrop()
    val dialogMaterial = if (windowBackdrop != null) CouiDialogDefaults.material(dark) else null
    val localeTag = LocalLocale.current.platformLocale.toLanguageTag()
    val tagSheetVisible = rememberSaveable(controller.workId) { mutableStateOf(false) }
    var tagSheetTarget by rememberSaveable(controller.workId) { mutableStateOf("") }
    var tagDisplayMode by rememberSaveable(controller.workId) { mutableStateOf(WorkTagDisplayMode.BILINGUAL) }
    val current = controller.detail
    val preview = rememberDetailPreview()
    val pages = controller.pages
    val settingsState = controller.settingsState
    val tagTransCfg = settingsState.translationConfig.forScope(TranslationScope.TAG)
    var extraTagTranslations by remember(controller.workId, tagTransCfg.provider, tagTransCfg.targetLanguage, localeTag) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var translatingTags by remember(controller.workId, tagTransCfg.provider, tagTransCfg.targetLanguage, localeTag) { mutableStateOf(false) }
    val editedNames = rememberEditedTagNames(current?.tags.orEmpty(), translation, settingsState.translationConfig)

    val fanboxEnabled = settingsState.showFanboxEntry && settingsState.hasFanboxSession
    val resolvedFanboxApi = remember(context, fanboxEnabled) {
        if (fanboxEnabled) (context.applicationContext as? App)?.container?.fanboxApi else null
    }

    fun handleExternalOrFanboxUrl(url: String) {
        val fanbox = if (fanboxEnabled) parseFanboxUrl(url) else null
        when (fanbox) {
            is FanboxLinkTarget.Creator -> onOpenFanboxCreator(fanbox.creatorId)
            is FanboxLinkTarget.Post -> onOpenFanboxPost(fanbox.postId)
            null -> {
                controller.pendingExternalUrl = url
                controller.externalLinkDialogVisible = true
            }
        }
    }

    fun handleCaptionLink(target: CaptionTarget) {
        when (target) {
            is CaptionTarget.Illust -> onOpenLinked(kind.routeKind, target.id)
            is CaptionTarget.Novel -> onOpenLinked("novel", target.id)
            is CaptionTarget.User -> onOpenAuthor(target.id)
            is CaptionTarget.External -> handleExternalOrFanboxUrl(target.url)
        }
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val detailPhase = when {
        current == null && controller.loading -> 0
        current == null -> 1
        else -> 2
    }

    val errorBackdrop = rememberCouiBackdrop()
    Box(
        Modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(errorBackdrop)
                .background(colors.background),
        )
        Crossfade(
            targetState = detailPhase,
            // Crossfading two translucent copies of the same cover briefly exposes the page background.
            animationSpec = tween(if (preview == null) 200 else 0),
            label = "detailState",
        ) { phase ->
            when (phase) {
                0 -> DetailSkeleton(topPadding = statusTop + 52.dp + 8.dp, preview = preview)

                1 -> RetryErrorState(
                    error = controller.error,
                    onRetry = { controller.requestReload() },
                    backdrop = errorBackdrop,
                    extraAction = {
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            Box(Modifier.softClickable(shape = CouiCapsuleShape) { onOpenAsNovel(controller.workId) }) {
                                Text(
                                    text = stringResource(R.string.detail_try_novel),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.accent,
                                )
                            }
                            Box(Modifier.softClickable(shape = CouiCapsuleShape) { onOpenAuthor(controller.workId) }) {
                                Text(
                                    text = stringResource(R.string.detail_try_author),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.accent,
                                )
                            }
                        }
                    },
                )

                else -> {
                    val workDetail = current ?: return@Crossfade
                    val backdrop = rememberCouiBackdrop()
                    // Flat sibling source for static capsules inside the scrolling surface.
                    val staticBackdrop = rememberCouiBackdrop()
                    val effectDark = isDarkBackdrop(colors.background)
                    val gridState = rememberLazyStaggeredGridState()
                    val overscroll = rememberCouiOverscrollEffect()
                    val density = LocalDensity.current
                    val statusTopPx = with(density) { statusTop.toPx() }
                    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    var currentCoverPage by rememberSaveable(controller.workId) { mutableIntStateOf(0) }
                    val coverAnchors = remember(controller.workId) { mutableMapOf<Int, ArtworkAnchor>() }
                    val coverReturnRef = remember(controller.workId) { arrayOfNulls<ViewerReturnSource>(1) }
                    val isExpanded = rememberIsLandscapeSplit()
                    val singlePaneColumns = rememberAdaptiveGridColumns()
                    val rightPaneColumns = if (isExpanded) 2 else singlePaneColumns
                    val favoriteColor = if (effectDark) CouiColor.Night.RED else CouiColor.Day.RED
                    val cardTextMeasurer = rememberTextMeasurer(cacheSize = 64)
                    val contentFilter = settingsState.contentFilter
                    val visibleAuthorWorks = remember(controller.authorWorks, contentFilter) {
                        controller.authorWorks.filter {
                            it.id == workDetail.id || !contentFilter.shouldHide(it.xRestrict, it.aiType, it.tags)
                        }
                    }
                    val visibleRelatedWorks = remember(controller.relatedWorks, contentFilter) {
                        controller.relatedWorks.filterNot { contentFilter.shouldHide(it.xRestrict, it.aiType, it.tags) }
                    }
                    val commentPreview = rememberCommentPreview(
                        api,
                        workDetail.id,
                        novel = false,
                        account = settingsState.session?.takeIf { it.isOAuth }?.userId,
                        commentsDisabled = workDetail.commentsDisabled,
                        knownTotal = workDetail.commentCount,
                    )
                    val description = remember(workDetail.description) {
                        plainCaption(workDetail.description)
                    }
                    val fanboxLinks = remember(workDetail.description, fanboxEnabled) {
                        if (fanboxEnabled) parseFanboxLinksFromHtml(workDetail.description) else emptyList()
                    }
                    val hasLinkedWorks = remember(workDetail.description, workDetail.id) {
                        parseLinkedWorks(workDetail.description, "illust", workDetail.id).isNotEmpty()
                    }
                    val mergedTranslations = remember(workDetail.tagTranslations, extraTagTranslations, editedNames) {
                        extraTagTranslations + workDetail.tagTranslations + editedNames
                    }
                    val tagChips = remember(workDetail.xRestrict, workDetail.aiType, workDetail.tags, settingsState.blockedTags, mergedTranslations) {
                        buildWorkTagChips(
                            xRestrict = workDetail.xRestrict,
                            aiType = workDetail.aiType,
                            tags = workDetail.tags,
                            blockedTags = settingsState.blockedTags,
                            tagTranslations = mergedTranslations,
                        )
                    }
                    val hasIntroCard = description.isNotEmpty()
                    val hasFanboxSection = fanboxEnabled && fanboxLinks.isNotEmpty()
                    val hasExtraSections = hasFanboxSection || workDetail.series != null || hasLinkedWorks
                    val hasTagsSection = tagChips.isNotEmpty()
                    val headerKeys = remember(hasIntroCard, hasExtraSections, hasTagsSection) {
                        buildList {
                            add("detail-header-body")
                            if (hasIntroCard) add("detail-intro-card")
                            if (hasExtraSections) add("detail-extra-sections")
                            if (hasTagsSection) add("detail-tags")
                        }
                    }
                    val headerKeySet = remember(headerKeys) { headerKeys.toSet() }
                    val headerSlotCount = headerKeys.size
                    val firstRelLayoutIndex = headerSlotCount +
                        (if (visibleAuthorWorks.size > 1) 1 else 0) +
                        1 +
                        (if (visibleRelatedWorks.isNotEmpty() || controller.relatedLoading) 1 else 0)
                    val scrollBarState = remember(controller.workId) { DetailBottomBarScrollState() }
                    val defaultHeaderHeightPx = with(density) { (if (isExpanded) 480.dp else 1100.dp).toPx() }
                    val defaultOtherWorksHeightPx = with(density) { 180.dp.toPx() }
                    val knownHeaderHeights = remember(controller.workId, isExpanded) { mutableMapOf<String, Float>() }
                    val knownOtherWorksHeightPx = remember(controller.workId, isExpanded) { floatArrayOf(defaultOtherWorksHeightPx) }
                    val knownPreviewHeightPx = remember(controller.workId, isExpanded) { floatArrayOf(0f) }

                    LaunchedEffect(
                        gridState,
                        controller.workId,
                        headerKeys,
                        visibleAuthorWorks.size,
                        visibleRelatedWorks.size,
                        controller.relatedLoading,
                        rightPaneColumns,
                        statusTopPx,
                    ) {
                        snapshotFlow {
                            val info = gridState.layoutInfo
                            val visible = info.visibleItemsInfo
                            val hasAuthorOtherWorks = visibleAuthorWorks.size > 1
                            for (item in visible) {
                                val keyStr = item.key.toString()
                                if (keyStr in headerKeySet && item.size.height > 0) {
                                    knownHeaderHeights[keyStr] = item.size.height.toFloat()
                                } else if (keyStr == "author-other-works" && item.size.height > 0) {
                                    knownOtherWorksHeightPx[0] = item.size.height.toFloat()
                                } else if (keyStr == "comment-preview" && item.size.height > 0) {
                                    knownPreviewHeightPx[0] = item.size.height.toFloat()
                                }
                            }
                            val viewportH = info.viewportSize.height.toFloat()
                            val firstVisibleHeader = visible.firstOrNull { it.key in headerKeySet }
                            val lastVisibleHeader = visible.lastOrNull { it.key in headerKeySet }
                            val anyHeaderVisible = firstVisibleHeader != null
                            val lastHeaderIndex = headerSlotCount - 1
                            val authorWorksIndex = headerSlotCount
                            val authorWorksItem = visible.firstOrNull { it.key == "author-other-works" }
                            val leftDown = if (visible.isEmpty()) {
                                false
                            } else if (hasAuthorOtherWorks) {
                                !anyHeaderVisible && authorWorksItem == null && visible.first().index > authorWorksIndex
                            } else {
                                !anyHeaderVisible && visible.first().index > lastHeaderIndex
                            }
                            val reachedMiddle = if (visible.isEmpty() || viewportH <= 0f) {
                                true
                            } else if (hasAuthorOtherWorks) {
                                val authorCenterY = authorWorksItem?.let {
                                    it.offset.y - info.viewportStartOffset + it.size.height * 0.5f
                                }
                                val firstHeaderTopY = firstVisibleHeader?.let { it.offset.y - info.viewportStartOffset }
                                (authorCenterY != null && authorCenterY <= viewportH * 0.52f) ||
                                    (firstHeaderTopY != null && firstHeaderTopY >= -statusTopPx) ||
                                    (anyHeaderVisible && authorWorksItem == null && visible.first().index <= lastHeaderIndex) ||
                                    (visible.first().index == 0 && gridState.firstVisibleItemScrollOffset <= statusTopPx)
                            } else {
                                val lastHeaderBottomY = lastVisibleHeader?.let {
                                    it.offset.y - info.viewportStartOffset + it.size.height
                                }
                                val firstHeaderTopY = firstVisibleHeader?.let { it.offset.y - info.viewportStartOffset }
                                (lastHeaderBottomY != null && lastHeaderBottomY >= viewportH * 0.5f) ||
                                    (firstHeaderTopY != null && firstHeaderTopY >= -statusTopPx)
                            }
                            val leftRelItem = visible
                                .filter { it.key.toString().startsWith("rel-") && it.lane == 0 }
                                .minByOrNull { it.offset.y }
                                ?: visible
                                    .filter { it.key.toString().startsWith("rel-") }
                                    .minByOrNull { it.offset.y }
                            val topLeftRelRow = leftRelItem?.let {
                                (it.index - firstRelLayoutIndex).coerceAtLeast(0) / rightPaneColumns.coerceAtLeast(1)
                            } ?: -1
                            DetailScrollSnapshot(
                                leftAuthorWorksDown = leftDown,
                                authorWorksAtMiddle = reachedMiddle,
                                topLeftRelRow = topLeftRelRow,
                            )
                        }
                            .distinctUntilChanged()
                            .collect { snap ->
                                if (!scrollBarState.pastOtherWorks && snap.leftAuthorWorksDown) {
                                    scrollBarState.pastOtherWorks = true
                                } else if (scrollBarState.pastOtherWorks && snap.authorWorksAtMiddle) {
                                    scrollBarState.pastOtherWorks = false
                                }
                                if (scrollBarState.autoScrollingToTop) {
                                    scrollBarState.scrollTopActive = false
                                    if (!scrollBarState.pastOtherWorks) {
                                        scrollBarState.autoScrollingToTop = false
                                    }
                                } else if (!scrollBarState.pastOtherWorks) {
                                    scrollBarState.scrollTopActive = false
                                } else if (!scrollBarState.scrollTopActive && snap.topLeftRelRow >= 9) {
                                    scrollBarState.scrollTopActive = true
                                } else if (scrollBarState.scrollTopActive && snap.topLeftRelRow in 0..4) {
                                    scrollBarState.scrollTopActive = false
                                }
                            }
                    }

                    val latestRelatedLoading by rememberUpdatedState(controller.relatedLoading)
                    val latestRelatedLoadingMore by rememberUpdatedState(controller.relatedLoadingMore)
                    val latestRelatedMoreError by rememberUpdatedState(controller.relatedMoreErrorMessage != null)
                    val latestRelatedNextIds by rememberUpdatedState(controller.relatedNextIds)
                    LaunchedEffect(gridState, controller.workId) {
                        snapshotFlow {
                            val ids = latestRelatedNextIds
                            if (latestRelatedLoading || latestRelatedLoadingMore || latestRelatedMoreError || ids.isEmpty()) {
                                false
                            } else {
                                val info = gridState.layoutInfo
                                val total = info.totalItemsCount
                                val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
                                total > 0 && lastVisible >= (total - 10).coerceAtLeast(0)
                            }
                        }
                            .distinctUntilChanged()
                            .filter { it }
                            .collect {
                                controller.loadMoreRelated(latestRelatedNextIds.take(18))
                            }
                    }

                    Box(
                        Modifier
                            .fillMaxSize()
                            .couiBackdrop(staticBackdrop)
                            .background(colors.background),
                    )
                    val localPageUris = controller.offlineRecord?.localPageUris.orEmpty()
                    val animation = if (workDetail.illustType == 2 && controller.offlineChecked) {
                        remember(workDetail.id, controller) {
                            UgoiraPlayback(workDetail.id, controller.animationSource, controller.offlineRecord?.localGifUri)
                        }
                    } else null
                    val expectedTotalPages = maxOf(pages.size, workDetail.pageCount, 1)
                    val isWorkDownloaded = if (workDetail.illustType == 2) {
                        controller.offlineRecord?.localGifUri != null
                    } else localPageUris.isNotEmpty() && localPageUris.size >= expectedTotalPages

                    val renderFeedGrid: @Composable (Boolean) -> Unit = { includeCoverInGrid ->
                        LazyVerticalStaggeredGrid(
                            columns = StaggeredGridCells.Fixed(rightPaneColumns),
                            state = gridState,
                            overscrollEffect = overscroll,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = if (isExpanded) 0.dp else 16.dp,
                                end = if (isExpanded) 0.dp else 16.dp,
                                top = if (includeCoverInGrid) 0.dp else statusTop + 52.dp + 8.dp,
                                bottom = 104.dp + navBottom,
                            ),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalItemSpacing = 12.dp,
                        ) {
                            item(span = StaggeredGridItemSpan.FullLine, key = "detail-header-body") {
                                CenteredReadableBox(maxWidth = if (isExpanded) Dp.Unspecified else DetailContentMaxWidth) {
                                    Column(Modifier.fillMaxWidth()) {
                                        if (includeCoverInGrid) {
                                            Spacer(Modifier.height(statusTop + 52.dp + 8.dp))
                                            CoverPager(
                                                animation = animation,
                                                anchors = coverAnchors,
                                                preview = preview,
                                                detail = workDetail,
                                                pages = pages,
                                                localPageUris = localPageUris,
                                                offlineReady = controller.offlineChecked,
                                                detailQuality = settingsState.detailQuality,
                                                colors = colors,
                                                backdrop = staticBackdrop,
                                                onPageChanged = { currentCoverPage = it },
                                                onOpenViewer = onOpenViewer,
                                                horizontalPadding = 0.dp,
                                                returnSourceRef = coverReturnRef,
                                            )
                                            Spacer(Modifier.height(14.dp))
                                        }
                                        Column(Modifier.padding(horizontal = 4.dp)) {
                                            WorkMetaHeader(
                                                typeLabel = detailTypeLabel(workDetail.illustType),
                                                id = workDetail.id,
                                                createDate = workDetail.createDate,
                                            )
                                            Spacer(Modifier.height(8.dp))

                                            val rawTitle = workDetail.title.ifBlank { stringResource(R.string.untitled_work) }
                                            val (translatedWorkTitle, titleOrigin) = rememberTranslatedWorkTitle(
                                                title = workDetail.title,
                                                officialTitle = workDetail.officialTranslation?.title,
                                                config = settingsState.translationConfig,
                                            )
                                            var showOriginalTitle by remember(workDetail.id, translatedWorkTitle) {
                                                mutableStateOf(false)
                                            }
                                            val displayedWorkTitle = if (titleOrigin != TranslationOrigin.NONE && !showOriginalTitle) {
                                                translatedWorkTitle
                                            } else {
                                                rawTitle
                                            }
                                            BasicText(
                                                text = displayedWorkTitle,
                                                style = TextStyle(
                                                    color = colors.title,
                                                    fontSize = 20.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    lineHeight = 28.sp,
                                                ),
                                            )
                                            if (titleOrigin != TranslationOrigin.NONE) {
                                                Text(
                                                    text = if (showOriginalTitle) {
                                                        stringResource(R.string.translation_action)
                                                    } else {
                                                        translationOriginStatusText(
                                                            origin = titleOrigin,
                                                            targetCode = settingsState.translationTargetLanguage.googleCode,
                                                        )
                                                    },
                                                    kind = CouiTextKind.GroupFooter,
                                                    color = colors.summary,
                                                    modifier = Modifier
                                                        .softClickable(role = androidx.compose.ui.semantics.Role.Button) {
                                                            showOriginalTitle = !showOriginalTitle
                                                        }
                                                        .padding(vertical = 2.dp),
                                                )
                                            }
                                            Spacer(Modifier.height(12.dp))

                                            AuthorRow(
                                                detail = workDetail,
                                                avatar = controller.avatar,
                                                colors = colors,
                                                isFollowed = controller.followedAuthors[workDetail.userId] == true,
                                                isFollowedPrivate = controller.followedPrivate[workDetail.userId] == true,
                                                backdrop = staticBackdrop,
                                                dark = effectDark,
                                                onToggleFollow = controller::toggleFollow,
                                                onFollowLongClick = controller::openFollowVisibilityPicker,
                                                onClick = { onOpenAuthor(workDetail.userId) },
                                            )
                                            Spacer(Modifier.height(12.dp))

                                            StatCapsule(
                                                stats = listOf(
                                                    StatValue(formatCount(workDetail.viewCount), stringResource(R.string.detail_views)),
                                                    StatValue(formatCount(workDetail.bookmarkCount), stringResource(R.string.detail_bookmarks)),
                                                    StatValue(formatCount(workDetail.likeCount), stringResource(R.string.detail_likes)),
                                                ),
                                                backdrop = staticBackdrop,
                                                dark = effectDark,
                                            )

                                            afterMetadataContent?.invoke(workDetail, pages, currentCoverPage)
                                        }
                                    }
                                }
                            }

                            if (hasIntroCard) {
                                item(span = StaggeredGridItemSpan.FullLine, key = "detail-intro-card") {
                                    CenteredReadableBox(maxWidth = if (isExpanded) Dp.Unspecified else DetailContentMaxWidth) {
                                        Box(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                                            IntroCard(
                                                parentScroll = gridState,
                                                text = description,
                                                colors = colors,
                                                rawHtml = workDetail.description,
                                                onInternalLink = ::handleCaptionLink,
                                                onExternalLink = ::handleExternalOrFanboxUrl,
                                                translation = translation,
                                                translationConfig = settingsState.translationConfig,
                                                officialTranslation = workDetail.officialTranslation?.caption,
                                            )
                                        }
                                    }
                                }
                            }

                            if (hasExtraSections) {
                                item(span = StaggeredGridItemSpan.FullLine, key = "detail-extra-sections") {
                                    CenteredReadableBox(maxWidth = if (isExpanded) Dp.Unspecified else DetailContentMaxWidth) {
                                        Column(Modifier.fillMaxWidth()) {
                                            if (hasFanboxSection) {
                                                Box(
                                                    Modifier
                                                        .fillMaxWidth()
                                                        .padding(start = 4.dp, end = 4.dp, top = 2.dp),
                                                ) {
                                                    FanboxLinksSection(
                                                        links = fanboxLinks,
                                                        fanboxApi = resolvedFanboxApi,
                                                        settingsState = settingsState,
                                                        onOpenCreator = onOpenFanboxCreator,
                                                        onOpenPost = onOpenFanboxPost,
                                                        titleHorizontalPadding = 4.dp,
                                                        cardHorizontalPadding = 0.dp,
                                                    )
                                                }
                                            }
                                            workDetail.series?.let { series ->
                                                Spacer(Modifier.height(if (hasFanboxSection) 16.dp else 4.dp))
                                                SeriesSection(
                                                    series = series,
                                                    currentId = workDetail.id,
                                                    isNovel = false,
                                                    api = api,
                                                    onOpenWork = { id -> onOpenLinked(kind.routeKind, id) },
                                                    onOpenSeries = { onOpenSeries(series.seriesId, workDetail.id) },
                                                    insetInGrid = true,
                                                    translation = translation,
                                                    translationConfig = settingsState.translationConfig,
                                                    favorites = favorites,
                                                    officialSeriesTitle = workDetail.officialTranslation?.seriesTitle,
                                                )
                                            }
                                            if (hasLinkedWorks) {
                                                LinkedWorksSection(
                                                    descriptionHtml = workDetail.description,
                                                    currentKind = "illust", // Manga shares Pixiv's illustration IDs.
                                                    currentId = workDetail.id,
                                                    series = workDetail.series,
                                                    api = api,
                                                    onOpen = { work -> onOpenLinked(work.kind, work.id) },
                                                    onOpenAuthor = onOpenAuthor,
                                                    titleHorizontalPadding = 8.dp,
                                                    cardHorizontalPadding = 0.dp,
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (hasTagsSection) {
                                item(span = StaggeredGridItemSpan.FullLine, key = "detail-tags") {
                                    CenteredReadableBox(maxWidth = if (isExpanded) Dp.Unspecified else DetailContentMaxWidth) {
                                        val tagTranslationEnabled = translation != null && tagTransCfg.isEnabled
                                        val hasAnyTranslation = tagTranslationEnabled && tagChips.any { !it.translatedLabel.isNullOrBlank() }
                                        val effectiveTagDisplayMode = if (tagTranslationEnabled) tagDisplayMode else WorkTagDisplayMode.BILINGUAL
                                        Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                                            WorkTagsHeader(
                                                displayMode = effectiveTagDisplayMode,
                                                onDisplayModeChange = { tagDisplayMode = it },
                                                hasAnyTranslation = hasAnyTranslation,
                                                showTranslateButton = tagTranslationEnabled,
                                                translateLabel = stringResource(
                                                    when {
                                                        translatingTags -> R.string.tag_translating
                                                        extraTagTranslations.isNotEmpty() -> R.string.tag_translate_done
                                                        else -> R.string.tag_translate_all
                                                    },
                                                ),
                                                translating = translatingTags,
                                                onTranslateTags = {
                                                    if (!tagTransCfg.isEnabled) return@WorkTagsHeader
                                                    val missing = workDetail.tags.filter { it !in mergedTranslations }
                                                    if (missing.isNotEmpty()) {
                                                        translatingTags = true
                                                        scope.launch {
                                                            val res = runCatching {
                                                                translation?.translateBatch(missing, tagTransCfg, localeTag)
                                                            }.getOrNull()
                                                            if (res != null) {
                                                                val updated = HashMap<String, String>(extraTagTranslations)
                                                                missing.forEachIndexed { idx, rawTag ->
                                                                    val t = res.getOrNull(idx)?.trim().orEmpty()
                                                                    if (t.isNotEmpty() && !t.equals(rawTag, ignoreCase = true)) {
                                                                        updated[rawTag] = t
                                                                    }
                                                                }
                                                                extraTagTranslations = updated
                                                            }
                                                            translatingTags = false
                                                        }
                                                    }
                                                },
                                                horizontalPadding = 8.dp,
                                            )
                                            FlowRow(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 4.dp),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                tagChips.forEach { chip ->
                                                    androidx.compose.runtime.key(chip.label, chip.searchTag) {
                                                        val tintPair = chip.badgeKind?.let { contentTagColors(it, dark) }
                                                        val chipAnchor = rememberControlAnchor(chip.label to chip.searchTag, 20.dp)
                                                        val primaryLabel = when (effectiveTagDisplayMode) {
                                                            WorkTagDisplayMode.TRANSLATED -> chip.translatedLabel ?: chip.label
                                                            else -> chip.label
                                                        }
                                                        val secondaryLabel = when (effectiveTagDisplayMode) {
                                                            WorkTagDisplayMode.BILINGUAL -> chip.translatedLabel
                                                            else -> null
                                                        }
                                                        TagButton(
                                                            modifier = Modifier
                                                                .artworkSource(chipAnchor)
                                                                .captureBeforePress(chipAnchor),
                                                            text = primaryLabel,
                                                            secondaryText = secondaryLabel,
                                                            onClick = { chipAnchor.withMotion { onSearchTag(chip.searchTag) } },
                                                            onLongClick = {
                                                                tagSheetTarget = chip.searchTag
                                                                tagSheetVisible.value = true
                                                            },
                                                            backdrop = staticBackdrop,
                                                            colored = tintPair?.first,
                                                            textColor = tintPair?.second,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (visibleAuthorWorks.size > 1) {
                                item(span = StaggeredGridItemSpan.FullLine, key = "author-other-works") {
                                    CenteredReadableBox(maxWidth = if (isExpanded) Dp.Unspecified else DetailContentMaxWidth) {
                                        Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                                            Text(
                                                text = stringResource(R.string.detail_author_other_works),
                                                kind = CouiTextKind.GroupTitle,
                                                color = colors.summary,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                            )
                                            AuthorOtherWorksRow(
                                                items = visibleAuthorWorks,
                                                currentId = workDetail.id,
                                                contentFilter = contentFilter,
                                                imageQuality = settingsState.waterfallQuality,
                                                dark = dark,
                                                colors = colors,
                                                hasNewer = controller.authorWorksHasNewer,
                                                hasOlder = controller.authorWorksHasOlder,
                                                loadingNewer = controller.authorWorksLoadingNewer,
                                                loadingOlder = controller.authorWorksLoadingOlder,
                                                newerError = controller.authorWorksNewerError,
                                                olderError = controller.authorWorksOlderError,
                                                prependTick = controller.authorWorksPrependTick,
                                                lastPrependedCount = controller.lastPrependedCount,
                                                onLoadNewer = { controller.loadMoreAuthorWorks(older = false) },
                                                onLoadOlder = { controller.loadMoreAuthorWorks(older = true) },
                                                onOpenWork = { item ->
                                                    if (item.id != workDetail.id) {
                                                        onOpenLinked(detailKindFor(item.category), item.id)
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }
                            }

                            item(span = StaggeredGridItemSpan.FullLine, key = "comment-preview") {
                                CenteredReadableBox(maxWidth = if (isExpanded) Dp.Unspecified else DetailContentMaxWidth) {
                                    // The grid already supplies 12.dp between full-width items.
                                    CommentsEntry(
                                        preview = commentPreview,
                                        onOpenComments = { id, focus ->
                                            val disabled = workDetail.commentsDisabled || commentPreview.disabled
                                            onOpenComments(
                                                if (disabled) null else id,
                                                !disabled && focus,
                                                workDetail.userId,
                                                disabled,
                                            )
                                        },
                                        modifier = Modifier.padding(top = 6.dp),
                                        workId = workDetail.id,
                                        translation = translation,
                                        translationConfig = settingsState.translationConfig,
                                    )
                                }
                            }

                            if (visibleRelatedWorks.isNotEmpty() || controller.relatedLoading) {
                                item(span = StaggeredGridItemSpan.FullLine, key = "related-works-header") {
                                    Box(
                                        modifier = Modifier.fillMaxWidth(),
                                        contentAlignment = Alignment.CenterStart,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.detail_related_works),
                                            kind = CouiTextKind.GroupTitle,
                                            color = colors.summary,
                                            modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 2.dp),
                                        )
                                    }
                                }
                            }

                            if (controller.relatedLoading && visibleRelatedWorks.isEmpty()) {
                                item(span = StaggeredGridItemSpan.FullLine, key = "related-loading") {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 24.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.search_loading),
                                            kind = CouiTextKind.ItemSummary,
                                            color = colors.summary,
                                        )
                                    }
                                }
                            } else {
                                items(
                                    items = visibleRelatedWorks,
                                    key = { "rel-${it.id}" },
                                    contentType = { if (it.category == SearchCategory.NOVEL) "novel" else "artwork" },
                                ) { item ->
                                    val liked = resolveCardLiked(
                                        item,
                                        controller.bookmarkedIllusts,
                                        controller.bookmarkedNovels,
                                    )
                                    ArtworkCard(
                                        item = item,
                                        contentFilter = contentFilter,
                                        imageQuality = settingsState.waterfallQuality,
                                        colors = colors,
                                        dark = dark,
                                        backdrop = staticBackdrop,
                                        isLiked = liked,
                                        textMeasurer = cardTextMeasurer,
                                        onToggleLike = { controller.toggleRelatedBookmark(item) },
                                        onClick = { onOpenLinked(detailKindFor(item.category), item.id) },
                                    )
                                }
                                item(span = StaggeredGridItemSpan.FullLine, key = "related-footer") {
                                    val errMessage = controller.relatedMoreErrorMessage
                                    if (errMessage != null && !controller.relatedLoadingMore) {
                                        RetryErrorState(
                                            error = errMessage,
                                            onRetry = {
                                                controller.relatedMoreErrorMessage = null
                                                if (controller.relatedWorks.isEmpty() && controller.relatedNextIds.isEmpty()) {
                                                    controller.requestReload()
                                                }
                                            },
                                            backdrop = staticBackdrop,
                                            fillScreen = false,
                                        )
                                    } else {
                                        Box(
                                            Modifier
                                                .fillMaxWidth()
                                                .height(44.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = when {
                                                    controller.relatedLoadingMore -> stringResource(R.string.search_loading)
                                                    controller.relatedNextIds.isEmpty() && visibleRelatedWorks.isNotEmpty() ->
                                                        stringResource(R.string.search_end)
                                                    else -> ""
                                                },
                                                kind = CouiTextKind.ItemSummary,
                                                color = colors.summary,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Box(
                        Modifier
                            .fillMaxSize()
                            .couiBackdrop(backdrop)
                            .background(colors.background),
                    ) {
                        if (isExpanded) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 24.dp),
                                horizontalArrangement = Arrangement.spacedBy(24.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .padding(top = statusTop + 52.dp + 8.dp, bottom = 24.dp + navBottom),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CoverPager(
                                        animation = animation,
                                        anchors = coverAnchors,
                                        preview = preview,
                                        detail = workDetail,
                                        pages = pages,
                                        localPageUris = localPageUris,
                                        offlineReady = controller.offlineChecked,
                                        detailQuality = settingsState.detailQuality,
                                        colors = colors,
                                        backdrop = staticBackdrop,
                                        onPageChanged = { currentCoverPage = it },
                                        onOpenViewer = onOpenViewer,
                                        horizontalPadding = 0.dp,
                                        fillPane = true,
                                        returnSourceRef = coverReturnRef,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                ) {
                                    renderFeedGrid(false)
                                }
                            }
                        } else {
                            renderFeedGrid(true)
                        }
                        moe.huiguang.pixiv.ui.viewer.PullDismissContentLandingSlot()
                    }

                    val workUrl = PixivApi.PAGE_URL + workDetail.id
                    val shareText = ShareFormatter.formatWork(
                        template = settingsState.workShareFormat,
                        title = workDetail.title,
                        userName = workDetail.userName,
                        userId = workDetail.userId,
                        illustId = workDetail.id,
                        url = workUrl,
                        tags = workDetail.tags,
                        fallbackTemplate = stringResource(R.string.share_format_default_work),
                    )
                    DetailTopBar(
                        backdrop = backdrop,
                        effectDark = effectDark,
                        title = workDetail.title,
                        isFavorite = controller.isFavorite,
                        isFavoritePrivate = controller.isFavoritePrivate,
                        isDownloaded = isWorkDownloaded,
                        isUgoira = workDetail.illustType == 2,
                        backgroundColor = colors.background,
                        onBack = onBack,
                        onToggleFavorite = controller::toggleFavorite,
                        onFavoriteWithVisibility = controller::favoriteWithVisibility,
                        onDownload = controller::downloadAll,
                        onOpenBrowser = { openExternalUrl(context, workUrl) },
                        onCopyLink = {
                            val cm = context.getSystemService(ClipboardManager::class.java)
                            cm?.setPrimaryClip(ClipData.newPlainText("pixiv", workUrl))
                            Toast.makeText(context, resources.getString(R.string.detail_link_copied), Toast.LENGTH_SHORT).show()
                        },
                        onShare = {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, shareText)
                            }
                            context.startActivity(Intent.createChooser(send, null))
                        },
                    )

                    val resolvedPrimaryIcon = primaryViewIcon(workDetail, pages)
                    val resolvedPrimaryLabel = primaryViewDescription(workDetail, pages)
                    val bottomBarReveal = LocalPullDismissOverlayHost.current?.bottomBarRevealAlpha ?: 1f
                    val actionNavBar: @Composable BoxScope.() -> Unit = {
                        DetailBottomActionBar(
                            backdrop = backdrop,
                            effectDark = effectDark,
                            leftHanded = settingsState.leftHanded,
                            accentColor = colors.accent,
                            favoriteColor = favoriteColor,
                            isWorkDownloaded = isWorkDownloaded,
                            isUgoira = workDetail.illustType == 2,
                            isFavorite = controller.isFavorite,
                            isFavoritePrivate = controller.isFavoritePrivate,
                            onDownload = controller::downloadAll,
                            onToggleFavorite = controller::toggleFavorite,
                            onFavoriteLongClick = controller::openBookmarkVisibilityPicker,
                            onOpenBrowser = { openExternalUrl(context, workUrl) },
                            scrollBarState = scrollBarState,
                            scrollToTopEnabled = settingsState.bottomBarScrollToTop,
                            resolvedPrimaryIcon = resolvedPrimaryIcon,
                            resolvedPrimaryLabel = resolvedPrimaryLabel,
                            onScrollToTop = {
                                scrollBarState.autoScrollingToTop = true
                                scrollBarState.scrollTopActive = false
                                scope.launch {
                                    try {
                                        smoothScrollDetailToTop(
                                            gridState = gridState,
                                            densityPx = density.density,
                                            columns = rightPaneColumns,
                                            firstRelLayoutIndex = firstRelLayoutIndex,
                                            hasAuthorOtherWorks = visibleAuthorWorks.size > 1,
                                            headerKeys = headerKeys,
                                            knownHeaderHeights = knownHeaderHeights,
                                            defaultHeaderHeightPx = defaultHeaderHeightPx,
                                            knownOtherWorksHeightPx = knownOtherWorksHeightPx[0],
                                            knownPreviewHeightPx = knownPreviewHeightPx[0],
                                        )
                                    } finally {
                                        scrollBarState.autoScrollingToTop = false
                                    }
                                }
                            },
                            onViewImage = {
                                coverReturnRef[0].withViewerReturn {
                                    coverAnchors[currentCoverPage].withMotion { onOpenViewer(currentCoverPage) }
                                }
                            },
                            bottomBarReveal = bottomBarReveal,
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }

                    if (isExpanded) {
                        val isRtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
                        val barAtStart = if (isRtl) !settingsState.leftHanded else settingsState.leftHanded
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                        ) {
                            if (barAtStart) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                ) {
                                    actionNavBar()
                                }
                                Spacer(Modifier.weight(1f))
                            } else {
                                Spacer(Modifier.weight(1f))
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                ) {
                                    actionNavBar()
                                }
                            }
                        }
                    } else {
                        actionNavBar()
                    }
                }
            }
        }
    }

    val activeExternalUrl = controller.pendingExternalUrl.orEmpty()
    ExternalLinkConfirmDialog(
        visible = controller.externalLinkDialogVisible && activeExternalUrl.isNotBlank(),
        url = activeExternalUrl,
        dark = dark,
        colors = colors,
        material = dialogMaterial,
        backdrop = windowBackdrop,
        onDismiss = { controller.externalLinkDialogVisible = false },
        onCopyUrl = {
            copyPlainText(context, "caption_link", activeExternalUrl, resources.getString(R.string.detail_link_copied))
            controller.externalLinkDialogVisible = false
        },
        onOpenUrl = {
            controller.externalLinkDialogVisible = false
            openExternalUrl(context, activeExternalUrl)
        },
    )

    VisibilityChoiceDialog(
        visible = controller.bookmarkVisibilityDialogVisible,
        title = stringResource(R.string.detail_bookmark_visibility_title),
        message = stringResource(R.string.detail_bookmark_visibility_message),
        publicLabel = stringResource(R.string.detail_bookmark_public),
        privateLabel = stringResource(R.string.detail_bookmark_private),
        removeLabel = stringResource(R.string.detail_bookmark_remove),
        isActive = controller.isFavorite,
        isPrivate = controller.isFavoritePrivate,
        dark = dark,
        colors = colors,
        material = dialogMaterial,
        backdrop = windowBackdrop,
        onDismiss = { controller.bookmarkVisibilityDialogVisible = false },
        onSelectPublic = {
            controller.bookmarkVisibilityDialogVisible = false
            controller.favoriteWithVisibility(makePrivate = false)
        },
        onSelectPrivate = {
            controller.bookmarkVisibilityDialogVisible = false
            controller.favoriteWithVisibility(makePrivate = true)
        },
        onRemove = {
            controller.bookmarkVisibilityDialogVisible = false
            if (controller.isFavorite) controller.toggleFavorite()
        },
    )

    VisibilityChoiceDialog(
        visible = controller.followVisibilityDialogVisible,
        title = stringResource(R.string.author_follow_visibility_title),
        message = stringResource(R.string.author_follow_visibility_message),
        publicLabel = stringResource(R.string.author_follow_public),
        privateLabel = stringResource(R.string.author_follow_private),
        removeLabel = stringResource(R.string.author_unfollow),
        isActive = current?.userId?.let { controller.followedAuthors[it] == true } == true,
        isPrivate = current?.userId?.let { controller.followedPrivate[it] },
        dark = dark,
        colors = colors,
        material = dialogMaterial,
        backdrop = windowBackdrop,
        onDismiss = { controller.followVisibilityDialogVisible = false },
        onSelectPublic = {
            controller.followVisibilityDialogVisible = false
            controller.followWithVisibility(makePrivate = false)
        },
        onSelectPrivate = {
            controller.followVisibilityDialogVisible = false
            controller.followWithVisibility(makePrivate = true)
        },
        onRemove = {
            controller.followVisibilityDialogVisible = false
            if (current?.userId?.let { controller.followedAuthors[it] == true } == true) {
                controller.toggleFollow()
            }
        },
    )

    val sheetTag = tagSheetTarget.ifBlank { current?.tags?.firstOrNull().orEmpty() }
    val sheetTranslations = remember(current?.tagTranslations, extraTagTranslations) {
        current?.tagTranslations.orEmpty() + extraTagTranslations
    }
    TagDetailBottomSheet(
        visible = tagSheetVisible,
        tag = sheetTag,
        initialTranslation = sheetTranslations[sheetTag],
        api = api,
        translation = translation,
        translationConfig = settingsState.translationConfig,
        favorited = settingsState.favoriteTags.any { it.trim().equals(sheetTag.trim(), ignoreCase = true) },
        blocked = settingsState.blockedTags.any { it.trim().equals(sheetTag.trim(), ignoreCase = true) },
        windowBackdrop = windowBackdrop,
        onSearchTag = onSearchTag,
        onToggleFavorite = { target ->
            val nowFav = controller.toggleFavoriteTag(target)
            Toast.makeText(
                context,
                resources.getString(if (nowFav) R.string.tag_favorite_added else R.string.tag_favorite_add),
                Toast.LENGTH_SHORT,
            ).show()
        },
        onToggleBlock = { target -> controller.toggleBlockedTag(target) },
        onOpenExternalUrl = { url ->
            controller.pendingExternalUrl = url
            controller.externalLinkDialogVisible = true
        },
    )
}

/** Maps a search category to the appropriate detail route kind. */
fun detailKindFor(category: SearchCategory): String = when (category) {
    SearchCategory.NOVEL -> "novel"
    SearchCategory.MANGA -> "manga"
    else -> "illust"
}

@Composable
private fun detailTypeLabel(illustType: Int): String = when (illustType) {
    1 -> stringResource(R.string.filter_manga)
    2 -> stringResource(R.string.work_type_ugoira)
    else -> stringResource(R.string.filter_illust)
}

private enum class DetailPrimaryMode { VIEW_IMAGE, HIDDEN, SCROLL_TOP }

@Stable
private class DetailBottomBarScrollState {
    var pastOtherWorks by mutableStateOf(false)
    var scrollTopActive by mutableStateOf(false)
    var autoScrollingToTop by mutableStateOf(false)
    var lastExpandedMode by mutableStateOf(DetailPrimaryMode.VIEW_IMAGE)

    fun targetPrimaryMode(scrollToTopEnabled: Boolean): DetailPrimaryMode = when {
        autoScrollingToTop -> DetailPrimaryMode.HIDDEN
        !pastOtherWorks -> DetailPrimaryMode.VIEW_IMAGE
        scrollTopActive && scrollToTopEnabled -> DetailPrimaryMode.SCROLL_TOP
        else -> DetailPrimaryMode.HIDDEN
    }

    fun primaryVisible(scrollToTopEnabled: Boolean): Boolean =
        targetPrimaryMode(scrollToTopEnabled) != DetailPrimaryMode.HIDDEN

    fun displayPrimaryMode(scrollToTopEnabled: Boolean): DetailPrimaryMode {
        val target = targetPrimaryMode(scrollToTopEnabled)
        return if (target != DetailPrimaryMode.HIDDEN) target else lastExpandedMode
    }
}

private data class DetailScrollSnapshot(
    val leftAuthorWorksDown: Boolean,
    val authorWorksAtMiddle: Boolean,
    val topLeftRelRow: Int,
)

@Composable
private fun DetailBottomActionBar(
    backdrop: CouiBackdrop,
    effectDark: Boolean,
    leftHanded: Boolean,
    accentColor: Color,
    favoriteColor: Color,
    isWorkDownloaded: Boolean,
    isUgoira: Boolean,
    isFavorite: Boolean,
    isFavoritePrivate: Boolean?,
    onDownload: () -> Unit,
    onToggleFavorite: () -> Unit,
    onFavoriteLongClick: () -> Unit,
    onOpenBrowser: () -> Unit,
    scrollBarState: DetailBottomBarScrollState,
    scrollToTopEnabled: Boolean,
    resolvedPrimaryIcon: ImageVector,
    resolvedPrimaryLabel: String,
    onScrollToTop: () -> Unit,
    onViewImage: () -> Unit,
    bottomBarReveal: Float,
    modifier: Modifier = Modifier,
) {
    val targetPrimaryMode = scrollBarState.targetPrimaryMode(scrollToTopEnabled)
    LaunchedEffect(targetPrimaryMode) {
        if (targetPrimaryMode != DetailPrimaryMode.HIDDEN) {
            scrollBarState.lastExpandedMode = targetPrimaryMode
        }
    }
    val primaryVisible = targetPrimaryMode != DetailPrimaryMode.HIDDEN
    val displayPrimaryMode = if (primaryVisible) targetPrimaryMode else scrollBarState.lastExpandedMode
    DetailActionBar(
        backdrop = backdrop,
        dark = effectDark,
        primaryOnLeft = leftHanded,
        items = listOf(
            DetailActionItem(
                label = stringResource(
                    if (isWorkDownloaded) R.string.detail_action_downloaded
                    else if (isUgoira) R.string.ugoira_save else R.string.detail_action_download,
                ),
                icon = if (isWorkDownloaded) LucideThin.Check else LucideThin.Download,
                iconTint = if (isWorkDownloaded) accentColor else null,
                onClick = onDownload,
            ),
            DetailActionItem(
                label = stringResource(
                    when {
                        !isFavorite -> R.string.detail_favorite
                        isFavoritePrivate == true -> R.string.detail_favorited_private_short
                        else -> R.string.detail_favorited_short
                    },
                ),
                icon = if (isFavorite) CouiIcons.Filled.Favorite else CouiIcons.Outlined.Favorite,
                iconTint = when {
                    !isFavorite -> null
                    isFavoritePrivate == true ->
                        if (effectDark) Color(0xFF9E66FF) else Color(0xFF8E44EC)
                    else -> favoriteColor
                },
                haptic = if (isFavorite) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn,
                onLongClick = onFavoriteLongClick,
                onClick = onToggleFavorite,
            ),
            DetailActionItem(
                label = stringResource(R.string.detail_action_browser),
                icon = LucideThin.ExternalLink,
                onClick = onOpenBrowser,
            ),
        ),
        primaryVisible = primaryVisible,
        primaryIcon = if (displayPrimaryMode == DetailPrimaryMode.SCROLL_TOP) {
            LucideThin.ArrowUpToLine
        } else {
            resolvedPrimaryIcon
        },
        primaryDescription = if (displayPrimaryMode == DetailPrimaryMode.SCROLL_TOP) {
            stringResource(R.string.action_scroll_to_top)
        } else {
            resolvedPrimaryLabel
        },
        onPrimaryClick = {
            if (targetPrimaryMode == DetailPrimaryMode.SCROLL_TOP) {
                onScrollToTop()
            } else if (targetPrimaryMode == DetailPrimaryMode.VIEW_IMAGE) {
                onViewImage()
            }
        },
        modifier = modifier.graphicsLayer {
            if (bottomBarReveal < 0.999f) {
                alpha = bottomBarReveal
            }
        },
    )
}

private suspend fun smoothScrollDetailToTop(
    gridState: androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState,
    densityPx: Float,
    columns: Int,
    firstRelLayoutIndex: Int,
    hasAuthorOtherWorks: Boolean,
    headerKeys: List<String>,
    knownHeaderHeights: Map<String, Float>,
    defaultHeaderHeightPx: Float,
    knownOtherWorksHeightPx: Float,
    knownPreviewHeightPx: Float,
) {
    val safeCols = columns.coerceAtLeast(1)
    val defaultCardHeightPx = 220f * densityPx
    val headerKeySet = headerKeys.toSet()
    val totalHeaderHeightPx = headerKeys.sumOf { key ->
        (knownHeaderHeights[key] ?: if (key == "detail-header-body") defaultHeaderHeightPx else 0f).toDouble()
    }.toFloat()
    smoothScrollStaggeredGridToTop(
        gridState = gridState,
        densityPx = densityPx,
        columns = safeCols,
        customRemainingPx = {
            val info = gridState.layoutInfo
            val visible = info.visibleItemsInfo
            val firstVisibleHeader = visible.firstOrNull { it.key in headerKeySet }
            if (firstVisibleHeader != null) {
                val targetKey = firstVisibleHeader.key.toString()
                var beforePx = 0f
                for (key in headerKeys) {
                    if (key == targetKey) break
                    beforePx += knownHeaderHeights[key]
                        ?: if (key == "detail-header-body") defaultHeaderHeightPx else 0f
                }
                beforePx + (-(firstVisibleHeader.offset.y - info.viewportStartOffset)).toFloat().coerceAtLeast(0f)
            } else {
                val authorItem = visible.firstOrNull { it.key == "author-other-works" }
                if (authorItem != null) {
                    val pastAuthor = (-(authorItem.offset.y - info.viewportStartOffset)).toFloat().coerceAtLeast(0f)
                    totalHeaderHeightPx + pastAuthor
                } else {
                    val abovePreview = totalHeaderHeightPx + (if (hasAuthorOtherWorks) knownOtherWorksHeightPx else 0f)
                    val preview = visible.firstOrNull { it.key == "comment-preview" }
                    if (preview != null) {
                        return@smoothScrollStaggeredGridToTop abovePreview +
                            (-(preview.offset.y - info.viewportStartOffset)).toFloat().coerceAtLeast(0f)
                    }
                    val relItems = visible.filter { it.key.toString().startsWith("rel-") }
                    val avgCardH = if (relItems.isNotEmpty()) {
                        relItems.sumOf { it.size.height }.toFloat() / relItems.size
                    } else {
                        defaultCardHeightPx
                    }
                    val firstRel = relItems.minByOrNull { it.offset.y }
                    val relHeader = visible.firstOrNull { it.key == "related-works-header" }
                    val rowsAbove = if (firstRel != null) {
                        (firstRel.index - firstRelLayoutIndex).coerceAtLeast(0) / safeCols
                    } else {
                        0
                    }
                    val partialAbove = firstRel?.let { (-(it.offset.y - info.viewportStartOffset)).toFloat().coerceAtLeast(0f) }
                        ?: relHeader?.let { (-(it.offset.y - info.viewportStartOffset)).toFloat().coerceAtLeast(0f) }
                        ?: 0f
                    abovePreview + knownPreviewHeightPx +
                        rowsAbove * avgCardH +
                        partialAbove
                }
            }
        },
    )
}

@Composable
private fun DetailTopBar(
    backdrop: CouiBackdrop,
    effectDark: Boolean,
    title: String,
    isFavorite: Boolean,
    isFavoritePrivate: Boolean?,
    isDownloaded: Boolean,
    isUgoira: Boolean,
    backgroundColor: Color,
    onBack: () -> Unit,
    onToggleFavorite: () -> Unit,
    onFavoriteWithVisibility: (Boolean) -> Unit,
    onDownload: () -> Unit,
    onOpenBrowser: () -> Unit,
    onCopyLink: () -> Unit,
    onShare: () -> Unit,
) {
    val barColors = com.itos.coui.topappbar.CouiTopAppBarDefaults.colors(
        dark = CouiTheme.isDark,
    )
    val topBarReveal = LocalPullDismissOverlayHost.current?.topBarRevealAlpha ?: 1f
    var menuExpanded by remember { mutableStateOf(false) }
    TopAppBarSurface(
        modifier = Modifier
            .movingHeader()
            .fillMaxWidth()
            .graphicsLayer {
                if (topBarReveal < 0.999f) {
                    compositingStrategy = CompositingStrategy.Offscreen
                    alpha = topBarReveal
                    translationY = -6.dp.toPx() * (1f - topBarReveal)
                }
            },
        backdrop = backdrop,
        backgroundAlpha = topBarReveal,
        gradientColor = backgroundColor,
        dark = effectDark,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(52.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val backIcon = CouiIcons.Filled.Back
            CircleTopBarButton(
                icon = backIcon,
                contentDescription = stringResource(R.string.action_back),
                onClick = onBack,
                backdrop = backdrop,
                dark = effectDark,
                blurRadius = 20f,
            )
            Spacer(Modifier.width(4.dp))
            BasicText(
                text = title,
                style = TextStyle(
                    color = barColors.titleColor,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp),
            )
            val menuBounds = rememberTopBarMenuBounds(offsetY = 8.dp)
            Box(menuBounds.anchorModifier) {
                CircleTopBarButton(
                    icon = CouiIcons.Filled.More,
                    contentDescription = stringResource(R.string.action_more),
                    onClick = { menuExpanded = true },
                    backdrop = backdrop,
                    dark = effectDark,
                    blurRadius = 20f,
                )
                Menu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    showSelectionCheckmark = true,
                    modifier = menuBounds.menuModifier(minWidth = 168.dp),
                    offset = DpOffset(0.dp, 8.dp),
                    items = buildVisibilityMenuItems(
                        isActive = isFavorite,
                        isPrivate = isFavoritePrivate,
                        addPublicLabel = stringResource(R.string.detail_favorite),
                        addPrivateLabel = stringResource(R.string.detail_bookmark_private),
                        switchPublicLabel = stringResource(R.string.detail_make_bookmark_public),
                        switchPrivateLabel = stringResource(R.string.detail_make_bookmark_private),
                        removeLabel = stringResource(R.string.detail_bookmark_remove),
                    ) + listOf(
                        CouiMenuItem(
                            value = 1,
                            text = stringResource(
                                if (isDownloaded) R.string.detail_action_downloaded
                                else if (isUgoira) R.string.ugoira_save else R.string.detail_action_download,
                            ),
                            selected = isDownloaded,
                            dividerBefore = true,
                        ),
                        CouiMenuItem(value = 2, text = stringResource(R.string.detail_open_browser)),
                        CouiMenuItem(value = 3, text = stringResource(R.string.detail_copy_link)),
                        CouiMenuItem(value = 4, text = stringResource(R.string.detail_action_share)),
                    ),
                    onItemClick = touchSelection { item ->
                        menuExpanded = false
                        when (item.value) {
                            MENU_VISIBILITY_PUBLIC -> onFavoriteWithVisibility(false)
                            MENU_VISIBILITY_PRIVATE -> onFavoriteWithVisibility(true)
                            MENU_VISIBILITY_REMOVE -> onToggleFavorite()
                            1 -> onDownload()
                            2 -> onOpenBrowser()
                            3 -> onCopyLink()
                            4 -> onShare()
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun CoverPager(
    animation: UgoiraPlayback?,
    anchors: MutableMap<Int, ArtworkAnchor>,
    preview: Painter?,
    detail: IllustDetail,
    pages: List<IllustPage>,
    localPageUris: Map<Int, String> = emptyMap(),
    offlineReady: Boolean = true,
    detailQuality: ImageQuality,
    colors: CouiPageColors,
    backdrop: CouiBackdrop,
    onPageChanged: (Int) -> Unit,
    onOpenViewer: (Int) -> Unit,
    horizontalPadding: Dp = 16.dp,
    fillPane: Boolean = false,
    returnSourceRef: Array<ViewerReturnSource?>? = null,
) {
    val density = LocalDensity.current
    val pagerState = rememberPagerState(pageCount = { pages.size.coerceAtLeast(1) })
    val coverReturnSource = remember(detail.id, colors.card, colors.background, density) {
        ViewerReturnSource(
            cornerRadiusPx = with(density) { 20.dp.toPx() },
            isCrop = false,
            slotColor = androidx.core.graphics.ColorUtils.compositeColors(
                colors.card.toArgb(),
                colors.background.toArgb(),
            ),
        )
    }
    coverReturnSource.syncPage = { page ->
        val valid = page in 0 until pagerState.pageCount
        if (valid) pagerState.requestScrollToPage(page)
        valid
    }
    DisposableEffect(returnSourceRef, coverReturnSource) {
        returnSourceRef?.set(0, coverReturnSource)
        onDispose {
            if (returnSourceRef?.get(0) === coverReturnSource) returnSourceRef[0] = null
        }
    }
    fun imageAt(index: Int): CoverImage? {
        if (index !in 0 until pagerState.pageCount) return null
        val local = localPageUris[index]
        if (!offlineReady && local == null) return null
        val page = pages.getOrNull(index)
        val url = local ?: resolveDetailImageUrl(
            smallUrl = page?.smallUrl ?: deriveMultiPageUrl(detail.smallUrl, index),
            regularUrl = page?.regularUrl ?: deriveMultiPageUrl(detail.previewUrl, index),
            originalUrl = page?.originalUrl ?: deriveMultiPageUrl(detail.originalUrl, index),
            quality = detailQuality,
            thumbUrl = deriveMultiPageUrl(detail.thumbUrl, index),
        )
        return CoverImage(
            url, colors.card.toArgb(), if (local != null) 0 else detailMaxDecodeSizePx(detailQuality),
            local == null && detailQuality != ImageQuality.ORIGINAL,
        )
    }
    // The pager's viewport survives disposal of individual pages, including the launch page.
    val container = rememberControlAnchor(detail.id, 20.dp)?.apply {
        allowCrop = true
        coverImage = ::imageAt
        showCoverPage = { page ->
            val valid = page in 0 until pagerState.pageCount
            if (valid) pagerState.requestScrollToPage(page)
            valid
        }
    }
    LaunchedEffect(pagerState.currentPage) {
        onPageChanged(pagerState.currentPage)
    }
    val ratio = pages.firstOrNull()?.let {
        if (it.width > 0 && it.height > 0) it.width.toFloat() / it.height.toFloat() else null
    } ?: if (detail.width > 0 && detail.height > 0) {
        detail.width.toFloat() / detail.height
    } else {
        0.75f
    }

    BoxWithConstraints(
        Modifier
            .then(if (fillPane) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
            .padding(horizontal = horizontalPadding),
        contentAlignment = Alignment.Center,
    ) {
        val coverHeight = if (fillPane) {
            maxHeight
        } else {
            detailCoverHeight(maxWidth, ratio)
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(coverHeight)
                .onGloballyPositioned { coverReturnSource.containerLayout = it }
                .artworkSource(container)
                .clip(CouiShape(20.dp, 3f))
                .background(colors.card),
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = if (coverReturnSource.hiddenForLanding) 0f else 1f },
            ) { index ->
                val image = imageAt(index)
                if (image == null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(colors.card)
                            .softClickable { coverReturnSource.withViewerReturn { onOpenViewer(index) } },
                    ) {
                        if (index == 0 && preview != null) {
                            Image(preview, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                        }
                    }
                } else {
                    val coverUrl = image.url
                    val anchor = rememberArtworkAnchor(index to coverUrl, 20.dp, enabled = coverUrl.isNotBlank())
                    if (anchor != null) {
                        anchor.allowCrop = true
                        DisposableEffect(anchor, container, anchors) {
                            anchors[index] = anchor
                            anchor.coverContainer = container
                            onDispose {
                                anchor.coverContainer = null
                                anchors.remove(index, anchor)
                            }
                        }
                    }
                    val open = Modifier.fillMaxSize().artworkSource(anchor)
                        .softClickable { coverReturnSource.withViewerReturn { anchor.withMotion { onOpenViewer(index) } } }
                    val player = animation?.takeIf { index == 0 }
                    Box(if (player != null) open else Modifier.fillMaxSize()) {
                        if (player == null || player.size.width == 0) {
                            RetryableImage(
                                url = coverUrl,
                                loadingPreview = if (index == 0) preview else null,
                                onReadyChanged = anchor?.let { a -> { a.ready = it } },
                                contentDescription = detail.title,
                                contentScale = ContentScale.Fit,
                                constrainToBounds = localPageUris[index] == null,
                                allowRgb565 = image.rgb565,
                                maxDecodeSizePx = image.decodeSize,
                                modifier = if (player == null) open else Modifier.fillMaxSize(),
                            )
                        }
                        if (player != null) {
                            UgoiraPlayer(player, Modifier.fillMaxSize())
                            LaunchedEffect(player.size, anchor) {
                                if (player.size.width > 0) anchor?.ready = true
                            }
                        }
                    }
                }
            }
            if (animation != null && (animation.failed || animation.size.width > 0)) {
                CircleTopBarButton(
                    icon = when {
                        animation.failed -> LucideThin.RotateCcw
                        animation.playing -> LucideThin.Pause
                        else -> LucideThin.Play
                    },
                    contentDescription = stringResource(when {
                        animation.failed -> R.string.action_retry
                        animation.playing -> R.string.ugoira_pause
                        else -> R.string.ugoira_play
                    }),
                    onClick = animation::toggle,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp),
                    backdrop = backdrop,
                    dark = CouiTheme.isDark,
                    whiteMaterial = !CouiTheme.isDark,
                    staticSurface = true,
                )
            } else if (pages.size > 1 || animation != null) {
                GlowSurface(
                    backdrop = backdrop,
                    dark = true,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp)
                        .height(26.dp),
                    shape = CouiCapsuleShape,
                    cornerWeight = 1f,
                    interactive = false,
                    foregroundComposition = true,
                ) {
                    BasicText(
                        text = when {
                            animation == null -> "\u2066${pagerState.currentPage + 1} / ${pages.size}\u2069"
                            animation.percent > 0 -> "${animation.percent}%"
                            else -> stringResource(R.string.search_loading)
                        },
                        style = TextStyle(color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                        modifier = Modifier.padding(horizontal = 10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AuthorRow(
    detail: IllustDetail,
    avatar: String?,
    colors: CouiPageColors,
    isFollowed: Boolean,
    isFollowedPrivate: Boolean,
    backdrop: CouiBackdrop,
    dark: Boolean,
    onToggleFollow: () -> Unit,
    onFollowLongClick: () -> Unit,
    onClick: () -> Unit,
) {
    val anchor = rememberArtworkAnchor(detail.userId to avatar, 21.dp, enabled = !avatar.isNullOrBlank())
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .clip(CouiCapsuleShape)
                .softClickable { anchor.withMotion(onClick) }
                .padding(vertical = 2.dp, horizontal = 2.dp),
        ) {
            if (!avatar.isNullOrBlank()) {
                AsyncImage(
                    model = avatar,
                    onLoading = { anchor?.ready = false },
                    onSuccess = { anchor?.ready = true },
                    onError = { anchor?.ready = false },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(42.dp)
                        .artworkSource(anchor)
                        .clip(CircleShape)
                        .background(colors.card),
                )
            } else {
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(colors.accent.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = detail.userName.take(1).ifEmpty { "?" },
                        style = TextStyle(color = colors.accent, fontSize = 18.sp),
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = detail.userName.ifBlank { stringResource(R.string.unknown_author) },
                    kind = CouiTextKind.ItemTitle,
                    color = colors.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "UID ${detail.userId}",
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (detail.userId.isNotEmpty()) {
            Spacer(Modifier.width(10.dp))
            FollowChip(
                isFollowed = isFollowed,
                isPrivate = isFollowedPrivate,
                onClick = onToggleFollow,
                onLongClick = onFollowLongClick,
                backdrop = backdrop,
                dark = dark,
            )
        }
    }
}

@Composable
private fun formatCount(value: Int): String =
    NumberFormat.getIntegerInstance(LocalLocale.current.platformLocale).format(value)

private val OtherWorkRadius = 14.dp
private val OtherWorkCardShape = CachedCouiShape(OtherWorkRadius, 3f)
private val OtherWorkBadgeShape = CachedCouiShape(7.dp, 3f)

@Composable
private fun AuthorOtherWorksRow(
    items: List<SearchItem>,
    currentId: String,
    contentFilter: ContentFilter,
    imageQuality: ImageQuality,
    dark: Boolean,
    colors: CouiPageColors,
    hasNewer: Boolean = false,
    hasOlder: Boolean = false,
    loadingNewer: Boolean = false,
    loadingOlder: Boolean = false,
    newerError: Boolean = false,
    olderError: Boolean = false,
    prependTick: Int = 0,
    lastPrependedCount: Int = 0,
    onLoadNewer: () -> Unit = {},
    onLoadOlder: () -> Unit = {},
    onOpenWork: (SearchItem) -> Unit,
) {
    val currentIndex = remember(items, currentId) { items.indexOfFirst { it.id == currentId } }
    val targetInitialIndex = remember(items, currentIndex) {
        if (currentIndex < 0) 0 else (currentIndex - 1).coerceIn(0, (items.size - 3).coerceAtLeast(0))
    }
    val rowState = rememberLazyListState(initialFirstVisibleItemIndex = targetInitialIndex)
    var hasAnchoredCurrent by remember(currentId) { mutableStateOf(false) }
    LaunchedEffect(currentId, currentIndex, targetInitialIndex) {
        if (!hasAnchoredCurrent && items.isNotEmpty() && currentIndex >= 0) {
            hasAnchoredCurrent = true
            rowState.scrollToItem(targetInitialIndex)
        }
    }
    LaunchedEffect(prependTick) {
        if (prependTick > 0 && lastPrependedCount > 0) {
            val nextIdx = (rowState.firstVisibleItemIndex + lastPrependedCount)
                .coerceIn(0, (items.size - 1).coerceAtLeast(0))
            rowState.scrollToItem(nextIdx, rowState.firstVisibleItemScrollOffset)
        }
    }
    val latestHasNewer by rememberUpdatedState(hasNewer)
    val latestHasOlder by rememberUpdatedState(hasOlder)
    val latestLoadingNewer by rememberUpdatedState(loadingNewer)
    val latestLoadingOlder by rememberUpdatedState(loadingOlder)
    val latestNewerError by rememberUpdatedState(newerError)
    val latestOlderError by rememberUpdatedState(olderError)
    val latestOnLoadNewer by rememberUpdatedState(onLoadNewer)
    val latestOnLoadOlder by rememberUpdatedState(onLoadOlder)
    LaunchedEffect(rowState, currentId) {
        snapshotFlow {
            val info = rowState.layoutInfo
            val total = info.totalItemsCount
            val first = info.visibleItemsInfo.firstOrNull()?.index ?: 0
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            Triple(first, last, total)
        }
            .distinctUntilChanged()
            .collect { (first, last, total) ->
                if (total <= 0) return@collect
                if (latestHasOlder && !latestLoadingOlder && !latestOlderError && last >= total - 4) {
                    latestOnLoadOlder()
                }
                if (hasAnchoredCurrent && latestHasNewer && !latestLoadingNewer && !latestNewerError && first <= 3) {
                    latestOnLoadNewer()
                }
            }
    }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val spacing = 10.dp
        val cardWidth = ((maxWidth - spacing * 2) / 3f).coerceAtLeast(88.dp)
        // Lock both per-title height and LazyRow height so mixed Latin/punctuation/CJK
        // font metrics can never shift controls below the strip when scrolling horizontally.
        val titleHeight = with(density) { 18.sp.toDp() }.coerceAtLeast(18.dp)
        val rowHeight = cardWidth + 6.dp + titleHeight
        LazyRow(
            state = rowState,
            modifier = Modifier
                .fillMaxWidth()
                .height(rowHeight),
            horizontalArrangement = Arrangement.spacedBy(spacing),
        ) {
            if (loadingNewer || newerError) {
                item(key = "author-works-newer-edge") {
                    AuthorWorkEdgeCard(
                        width = cardWidth,
                        colors = colors,
                        loading = loadingNewer,
                        error = newerError,
                        onRetry = onLoadNewer,
                    )
                }
            }
            items(items, key = { it.id }) { item ->
                val isCurrent = item.id == currentId
                val maskBlur = contentFilter.shouldBlur(item.xRestrict, item.aiType)
                val badges = contentFilter.activeBadges(item.xRestrict, item.aiType)
                val resolvedUrl = resolveWaterfallThumbUrl(item.thumbUrl, item.fullUrl, imageQuality)
                val anchor = rememberArtworkAnchor(
                    item.id to resolvedUrl, OtherWorkRadius,
                    enabled = !isCurrent && resolvedUrl.isNotBlank(),
                )
                val workReturnSource = remember(item.id, resolvedUrl, density, colors.card, colors.background) {
                    ViewerReturnSource(
                        cornerRadiusPx = with(density) { OtherWorkRadius.toPx() },
                        isCrop = true,
                        slotColor = androidx.core.graphics.ColorUtils.compositeColors(
                            colors.card.toArgb(),
                            colors.background.toArgb(),
                        ),
                    )
                }
                Column(
                    modifier = Modifier
                        .width(cardWidth)
                        .clip(OtherWorkCardShape)
                        .captureBeforePress(anchor, dwell = true)
                        .softClickable(enabled = !isCurrent) {
                            workReturnSource.withViewerReturn { anchor.withMotion { onOpenWork(item) } }
                        },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .onGloballyPositioned { workReturnSource.layout = it }
                            .cardCapture(anchor, maskBlur, if (isCurrent) emptyList() else badges, dark)
                            .artworkSource(anchor)
                            .clip(OtherWorkCardShape)
                            .background(colors.card)
                            .then(
                                if (isCurrent) Modifier.border(2.dp, colors.accent, OtherWorkCardShape)
                                else Modifier,
                            ),
                    ) {
                        RetryableImage(
                            url = resolvedUrl,
                            onReadyChanged = anchor?.let { source -> { source.ready = it } },
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            allowRgb565 = imageQuality != ImageQuality.ORIGINAL,
                            maxDecodeSizePx = if (maskBlur) 64 else waterfallMaxDecodeSizePx(imageQuality),
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { alpha = if (workReturnSource.hiddenForLanding) 0f else 1f },
                        )
                        if (maskBlur) {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .background(Color(0xCC141418)),
                                contentAlignment = Alignment.Center,
                            ) {
                                ContentBadgeRow(
                                    badges = badges.ifEmpty { listOf(ContentBadgeKind.R18) },
                                    dark = dark,
                                    compact = true,
                                )
                            }
                        } else if (!isCurrent && badges.isNotEmpty()) {
                            ContentBadgeRow(
                                badges = badges,
                                dark = dark,
                                compact = true,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(4.dp),
                            )
                        }
                        if (isCurrent) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(6.dp)
                                    .background(colors.accent, OtherWorkBadgeShape)
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            ) {
                                BasicText(
                                    text = stringResource(R.string.detail_current_work),
                                    style = TextStyle(
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                )
                            }
                        } else if (item.pageCount > 1) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(6.dp)
                                    .background(Color(0x99000000), OtherWorkBadgeShape)
                                    .padding(horizontal = 5.dp, vertical = 2.dp),
                            ) {
                                BasicText(
                                    text = "P·${item.pageCount}",
                                    style = TextStyle(
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(titleHeight)
                            .padding(horizontal = 2.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        BasicText(
                            text = item.title
                                .replace('\r', ' ')
                                .replace('\n', ' ')
                                .trim()
                                .ifBlank { stringResource(R.string.untitled_work) },
                            style = TextStyle(
                                color = if (isCurrent) colors.accent else colors.title,
                                fontSize = 12.sp,
                                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                lineHeight = 16.sp,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                                lineHeightStyle = LineHeightStyle(
                                    alignment = LineHeightStyle.Alignment.Center,
                                    trim = LineHeightStyle.Trim.None,
                                ),
                            ),
                            softWrap = false,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (loadingOlder || olderError) {
                item(key = "author-works-older-edge") {
                    AuthorWorkEdgeCard(
                        width = cardWidth,
                        colors = colors,
                        loading = loadingOlder,
                        error = olderError,
                        onRetry = onLoadOlder,
                    )
                }
            }
        }
    }
}

@Composable
private fun AuthorWorkEdgeCard(
    width: Dp,
    colors: CouiPageColors,
    loading: Boolean,
    error: Boolean,
    onRetry: () -> Unit,
) {
    Box(
        modifier = Modifier
            .width(width)
            .aspectRatio(1f)
            .clip(OtherWorkCardShape)
            .background(colors.card)
            .then(if (error && !loading) Modifier.softClickable(onClick = onRetry) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            ArcLoadingSpinner(
                color = colors.accent.copy(alpha = 0.85f),
                size = 24.dp,
                strokeWidth = 2.2.dp,
            )
        } else if (error) {
            Text(
                text = stringResource(R.string.action_retry),
                kind = CouiTextKind.ItemSummary,
                color = colors.accent,
            )
        }
    }
}

private fun mergeCurrentIntoNeighbors(
    neighbors: List<SearchItem>,
    current: IllustDetail,
): List<SearchItem> {
    if (neighbors.any { it.id == current.id }) return neighbors
    val self = SearchItem(
        id = current.id,
        category = if (current.illustType == 1) SearchCategory.MANGA else SearchCategory.ILLUST,
        title = current.title,
        thumbUrl = current.thumbUrl,
        fullUrl = current.previewUrl,
        userId = current.userId,
        userName = current.userName,
        xRestrict = current.xRestrict,
        width = current.width,
        height = current.height,
        pageCount = current.pageCount,
        textCount = 0,
        tags = current.tags,
        seriesTitle = current.series?.title,
    )
    return (neighbors + self)
        .distinctBy { it.id }
        .sortedByDescending { it.id.toLongOrNull() ?: 0L }
}
