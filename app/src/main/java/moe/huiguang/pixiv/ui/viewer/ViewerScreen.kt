/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.viewer

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.overscroll
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import coil3.SingletonImageLoader
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.allowRgb565
import coil3.size.Precision
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.effect.SpotlightPreset
import com.itos.coui.icons.CouiIcons
import com.itos.coui.menu.CouiMenuDefaults
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiPresets
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.TopAppBarSurface
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.touchSelection
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.data.media.DownloadManager
import moe.huiguang.pixiv.data.media.DownloadPageTarget
import moe.huiguang.pixiv.data.media.DownloadWorkRequest
import moe.huiguang.pixiv.data.media.ImageDownloader
import moe.huiguang.pixiv.data.media.OfflineIllustRecord
import moe.huiguang.pixiv.data.model.HistoryEntry
import moe.huiguang.pixiv.data.model.IllustDetail
import moe.huiguang.pixiv.data.model.IllustPage
import moe.huiguang.pixiv.data.model.NovelBlock
import moe.huiguang.pixiv.data.model.NovelBlocks
import moe.huiguang.pixiv.data.model.ShareFormatter
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.net.isTimeoutThrowable
import moe.huiguang.pixiv.data.store.ImageQuality
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.components.resolveDetailImageUrl
import moe.huiguang.pixiv.design.components.CircleTopBarButton
import moe.huiguang.pixiv.design.components.FloatingArcLoadingSpinner
import moe.huiguang.pixiv.design.components.computeArcSpinnerAngles
import moe.huiguang.pixiv.design.components.GlowSurface
import moe.huiguang.pixiv.design.components.PrimaryButton
import moe.huiguang.pixiv.design.components.RetryErrorState
import moe.huiguang.pixiv.design.components.RetryableImage
import moe.huiguang.pixiv.design.components.formatUiError
import moe.huiguang.pixiv.design.shape.CachedCouiShape
import moe.huiguang.pixiv.nav.rememberDetailPreview
import moe.huiguang.pixiv.ui.common.openExternalUrl
import moe.huiguang.pixiv.ui.detail.ArtworkCache
import moe.huiguang.pixiv.ui.novel.NovelCache
import kotlin.math.abs
import kotlin.math.roundToInt

private const val MAX_ZOOM_SCALE = 4.5f
private const val DOUBLE_TAP_ZOOM_STAGE1 = 2.0f
private const val DOUBLE_TAP_ZOOM_STAGE2 = 3.5f
private const val DOUBLE_TAP_STAGE2_THRESHOLD = 2.9f
private const val ZOOM_ACTIVE_EPSILON = 1.01f
private const val MICRO_ZOOM_RESET_THRESHOLD = 1.05f

// Concentric corner geometry matching DetailScreen's IntroCard (20dp, weight 3f)
// with an 8dp uniform glass inset around the clipped thumbnail track (20 - 8 = 12dp).
private val ThumbnailStripInset = 8.dp
private val ThumbnailShape = CachedCouiShape(12.dp, 3f)
private val ThumbnailStripShape = CachedCouiShape(20.dp, 3f)

/**
 * Full-screen original-image viewer.
 *
 * Supports vertical seamless scrolling and horizontal paging (persisted via
 * [SettingsStore]), focal-point double-tap & pinch zoom constrained to real
 * rendered image bounds, progressive preview -> original loading, quick
 * multi-page thumbnail scrubbing, batch download, and pull-to-dismiss.
 */
@Composable
fun ViewerScreen(
    workId: String,
    initialPage: Int,
    api: PixivApi,
    cache: ArtworkCache,
    downloads: ImageDownloader,
    downloadManager: DownloadManager? = null,
    settings: SettingsStore? = null,
    immersive: Boolean = false,
    workKind: String = "illust",
    onOpenDetail: ((resolvedKind: String) -> Unit)? = null,
    onBack: () -> Unit,
) {
    val resources = LocalResources.current
    val coverPreview = rememberDetailPreview()
    val cached = remember(workId) { cache.get(workId) }
    var detail by remember(workId) { mutableStateOf(cached?.detail) }
    var pages by remember(workId) { mutableStateOf(cached?.pages ?: emptyList()) }
    var loading by remember(workId) { mutableStateOf(cached == null) }
    var error by remember(workId) { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }
    val offlineRevision = downloadManager?.offlineRevision?.collectAsState()?.value ?: 0
    var offlineRecord by remember(workId) { mutableStateOf<OfflineIllustRecord?>(null) }
    var offlineChecked by remember(workId) { mutableStateOf(downloadManager == null) }

    LaunchedEffect(workId, offlineRevision) {
        val offline = downloadManager?.loadOfflineIllust(workId)
        offlineRecord = offline
        if (offline != null) {
            val restoredPages = offline.resolvedPages()
            if (detail == null) detail = offline.detail
            if (pages.isEmpty()) {
                pages = restoredPages
                cache.put(workId, ArtworkCache.Entry(detail ?: offline.detail, restoredPages))
            }
            error = null
            loading = false
        }
        offlineChecked = true
    }

    LaunchedEffect(workId, reloadKey) {
        if (pages.isNotEmpty() && reloadKey == 0) return@LaunchedEffect
        val offline = downloadManager?.loadOfflineIllust(workId)
        if (offline != null) {
            offlineRecord = offline
            val restoredPages = offline.resolvedPages()
            if (detail == null) detail = offline.detail
            if (pages.isEmpty()) pages = restoredPages
            cache.put(workId, ArtworkCache.Entry(detail ?: offline.detail, pages))
            error = null
            loading = false
            offlineChecked = true
            if (reloadKey == 0) return@LaunchedEffect
        }
        offlineChecked = true
        if (pages.isEmpty()) {
            loading = true
            error = null
        }
        runCatching {
            val loaded = api.illustPages(workId)
            if (detail == null) detail = runCatching { api.illust(workId) }.getOrNull()
            val work = detail
            if (work?.illustType == 2) {
                loaded.take(1).ifEmpty { listOf(IllustPage(work.previewUrl, work.originalUrl, work.width, work.height)) }
            } else loaded
        }
            .onSuccess { loaded ->
                if (loaded.isEmpty()) {
                    if (pages.isEmpty()) error = resources.getString(R.string.error_illust_not_found)
                } else {
                    pages = loaded
                    val loadedDetail = detail
                    if (loadedDetail != null) {
                        detail = loadedDetail
                        cache.put(workId, ArtworkCache.Entry(loadedDetail, loaded))
                    }
                    error = null
                }
            }
            .onFailure { err ->
                val fallbackOffline = offline ?: downloadManager?.loadOfflineIllust(workId)
                if (fallbackOffline != null) {
                    val offlineDetail = detail ?: fallbackOffline.detail
                    val offlinePages = fallbackOffline.resolvedPages()
                    offlineRecord = fallbackOffline
                    detail = offlineDetail
                    pages = offlinePages
                    cache.put(workId, ArtworkCache.Entry(offlineDetail, offlinePages))
                    error = null
                } else if (pages.isEmpty()) {
                    error = formatUiError(err, resources)
                }
            }
        loading = false
    }

    val settingsState = settings?.state?.collectAsState()?.value
    val context = LocalContext.current
    val shareTemplate = settingsState?.workShareFormat.orEmpty()
    val defaultWorkTemplate = stringResource(R.string.share_format_default_work)
    val shareText = remember(detail, workId, shareTemplate, defaultWorkTemplate) {
        val workUrl = PixivApi.PAGE_URL + workId
        val currentDetail = detail
        if (currentDetail != null) {
            ShareFormatter.formatWork(
                template = shareTemplate,
                title = currentDetail.title,
                userName = currentDetail.userName,
                userId = currentDetail.userId,
                illustId = currentDetail.id,
                url = workUrl,
                tags = currentDetail.tags,
                fallbackTemplate = defaultWorkTemplate,
            )
        } else {
            workUrl
        }
    }

    ImageViewerContent(
        pages = pages,
        initialPage = initialPage,
        loading = loading,
        error = error,
        onRetry = { reloadKey++ },
        workId = workId,
        downloads = downloads,
        downloadManager = downloadManager,
        offlineRecord = offlineRecord,
        offlineChecked = offlineChecked,
        detail = detail,
        settings = settings,
        shareText = shareText,
        coverPreview = coverPreview,
        showDetailButton = immersive,
        onOpenDetail = onOpenDetail?.let { openDetail ->
            {
                val resolvedKind = detail?.let { if (it.illustType == 1) "manga" else "illust" } ?: workKind
                openDetail(resolvedKind)
            }
        },
        onBack = onBack,
    )
}

/**
 * Full-screen viewer for embedded novel illustrations, launched via [Route.NovelImageViewer]
 * with shared-element window transitions and fallback reload on cache miss.
 */
@Composable
fun NovelImageViewerScreen(
    novelId: String,
    initialPage: Int,
    api: PixivApi,
    cache: NovelCache,
    downloads: ImageDownloader,
    downloadManager: DownloadManager? = null,
    settings: SettingsStore? = null,
    onBack: () -> Unit,
) {
    val resources = LocalResources.current
    val coverPreview = rememberDetailPreview()
    val cachedPages = remember(novelId) { cache.viewerPages(novelId) }
    var pages by remember(novelId) { mutableStateOf(cachedPages ?: emptyList()) }
    var loading by remember(novelId) { mutableStateOf(cachedPages == null) }
    var error by remember(novelId) { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(novelId, reloadKey) {
        if (pages.isNotEmpty() && reloadKey == 0) return@LaunchedEffect
        if (pages.isEmpty()) {
            loading = true
            error = null
        }
        runCatching {
            val novel = cache.get(novelId)
                ?: downloadManager?.loadOfflineNovel(novelId)?.detail
                ?: api.novel(novelId)?.also { cache.put(novelId, it) }
                ?: return@runCatching emptyList()
            val rawBlocks = NovelBlocks.build(novel.content, novel.embeddedImages)
            val pagesCache = HashMap<String, List<IllustPage>>()
            val resolvedBlocks = rawBlocks.map { block ->
                if (block is NovelBlock.Image && block.image == null && block.pixivIllustId != null) {
                    val illustId = block.pixivIllustId ?: return@map block
                    val illustPages = pagesCache.getOrPut(illustId) {
                        runCatching { api.illustPages(illustId) }.getOrNull().orEmpty()
                    }
                    val chosen = illustPages.getOrNull((block.pixivPage - 1).coerceAtLeast(0))
                    when {
                        chosen != null -> block.copy(
                            image = moe.huiguang.pixiv.data.model.NovelImage(
                                imageId = block.imageId,
                                displayUrl = chosen.regularUrl,
                                originalUrl = chosen.originalUrl,
                            ),
                        )
                        block.pixivPage == 1 -> {
                            val detail = runCatching { api.illust(illustId) }.getOrNull()
                            if (detail != null && detail.thumbUrl.isNotEmpty()) {
                                block.copy(
                                    image = moe.huiguang.pixiv.data.model.NovelImage(
                                        imageId = block.imageId,
                                        displayUrl = detail.thumbUrl,
                                        originalUrl = detail.thumbUrl,
                                    ),
                                )
                            } else block
                        }
                        else -> block
                    }
                } else block
            }
            resolvedBlocks.mapNotNull { block ->
                (block as? NovelBlock.Image)?.image?.let { img ->
                    IllustPage(img.displayUrl, img.originalUrl, 0, 0)
                }
            }
        }.onSuccess { resolvedPages ->
            if (resolvedPages.isEmpty()) {
                if (pages.isEmpty()) error = resources.getString(R.string.reader_image_missing)
            } else {
                pages = resolvedPages
                cache.putViewerPages(novelId, resolvedPages)
                error = null
            }
        }.onFailure { err ->
            if (pages.isEmpty()) error = formatUiError(err, resources)
        }
        loading = false
    }

    ImageViewerContent(
        pages = pages,
        initialPage = initialPage,
        loading = loading,
        error = error,
        onRetry = { reloadKey++ },
        workId = "novel_$novelId",
        downloads = downloads,
        settings = settings,
        coverPreview = coverPreview,
        preferHorizontal = true,
        onBack = onBack,
    )
}

/**
 * Reusable full-screen image viewer shared by [ViewerScreen] and [NovelImageViewerScreen].
 */
@Composable
fun ImageViewerContent(
    pages: List<IllustPage>,
    initialPage: Int,
    loading: Boolean,
    workId: String,
    downloads: ImageDownloader,
    downloadManager: DownloadManager? = null,
    offlineRecord: OfflineIllustRecord? = null,
    offlineChecked: Boolean = true,
    detail: IllustDetail? = null,
    settings: SettingsStore? = null,
    error: String? = null,
    onRetry: (() -> Unit)? = null,
    shareText: String? = null,
    coverPreview: Painter? = null,
    showDetailButton: Boolean = false,
    preferHorizontal: Boolean = false,
    onOpenDetail: (() -> Unit)? = null,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val density = LocalDensity.current
    val dark = CouiTheme.isDark
    val accent = CouiTheme.colorScheme.controlAccent
    val canvasBg = if (dark) Color.Black else Color.White

    // Match status-bar icon contrast to the current light/dark viewer canvas;
    // restore the previous appearance when leaving.
    SideEffect {
        val window = context.findActivity()?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !dark
    }
    DisposableEffect(Unit) {
        val window = context.findActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val previous = controller?.isAppearanceLightStatusBars
        onDispose {
            if (previous != null) controller.isAppearanceLightStatusBars = previous
        }
    }

    val safeInitialPage = initialPage.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
    val pagerState = rememberPagerState(
        initialPage = safeInitialPage,
        pageCount = { pages.size.coerceAtLeast(1) },
    )
    val settingsState = settings?.state?.collectAsState()?.value
    var localVertical by rememberSaveable(workId, preferHorizontal) {
        mutableStateOf(if (preferHorizontal) false else (settings?.current?.viewerVertical ?: true))
    }
    val vertical = if (preferHorizontal) localVertical else (settingsState?.viewerVertical ?: localVertical)

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = safeInitialPage)
    val thumbRowState = rememberLazyListState(initialFirstVisibleItemIndex = safeInitialPage)
    var verticalIndex by rememberSaveable(workId, initialPage) { mutableIntStateOf(safeInitialPage) }
    var appliedInitialPage by rememberSaveable(workId, initialPage) { mutableStateOf(pages.isNotEmpty()) }
    LaunchedEffect(pages.size, initialPage) {
        if (!appliedInitialPage && pages.isNotEmpty()) {
            val target = initialPage.coerceIn(0, pages.lastIndex)
            appliedInitialPage = true
            verticalIndex = target
            pagerState.scrollToPage(target)
            listState.scrollToItem(target)
            thumbRowState.scrollToItem(target)
        }
    }
    LaunchedEffect(listState, pages.size) {
        snapshotFlow {
            val info = listState.layoutInfo
            val visible = info.visibleItemsInfo
            if (visible.isEmpty()) {
                listState.firstVisibleItemIndex
            } else if (!listState.canScrollBackward && !listState.canScrollForward) {
                verticalIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
            } else if (!listState.canScrollBackward) {
                0
            } else if (!listState.canScrollForward) {
                (pages.size - 1).coerceAtLeast(0)
            } else {
                pickCenteredVerticalPage(
                    viewportStart = info.viewportStartOffset,
                    viewportEnd = info.viewportEndOffset,
                    items = visible.map { it.index to (it.offset to it.size) },
                    fallback = listState.firstVisibleItemIndex,
                )
            }
        }
            .distinctUntilChanged()
            .collect { verticalIndex = it.coerceIn(0, (pages.size - 1).coerceAtLeast(0)) }
    }

    var focusedSinglePage by rememberSaveable(workId) { mutableStateOf<Int?>(null) }
    val localPageUris = offlineRecord?.localPageUris.orEmpty()
    val player = if (detail?.illustType == 2 && offlineChecked) {
        // A download finishing during playback should not restart the animation.
        remember(workId, downloads) { UgoiraPlayback(workId, downloads.ugoira, offlineRecord?.localGifUri) }
    } else null
    // Keep downloads on the source pages. Display and adjacent prefetch share one quality policy.
    val quality = settingsState?.viewerQuality ?: ImageQuality.ORIGINAL
    val effectivePages = remember(pages, localPageUris, quality) {
        pages.mapIndexed { idx, page ->
            val local = localPageUris[idx]
            when {
                local != null -> page.copy(originalUrl = local, regularUrl = local, smallUrl = local)
                quality == ImageQuality.ORIGINAL -> page
                else -> {
                    val url = resolveDetailImageUrl(page.smallUrl, page.regularUrl, page.originalUrl, quality)
                    page.copy(originalUrl = url, regularUrl = url)
                }
            }
        }
    }
    val activeSinglePage = focusedSinglePage?.takeIf { it in effectivePages.indices }
    val currentPage = when {
        activeSinglePage != null -> activeSinglePage
        pages.size > 1 && vertical -> verticalIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
        else -> pagerState.currentPage.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
    }
    val pageHost = remember(context) { context.findActivity() as? moe.huiguang.pixiv.nav.PageActivity }
    SideEffect {
        pageHost?.reportViewerVisualReady(workId, effectivePages.isNotEmpty() || coverPreview != null)
    }
    if (currentPage in pages.indices) {
        val settled = activeSinglePage != null ||
            (if (vertical) !listState.isScrollInProgress else !pagerState.isScrollInProgress)
        SideEffect { pageHost?.reportViewerPage(workId, currentPage, settled) }
    }

    LaunchedEffect(currentPage, pages.size, activeSinglePage) {
        if (activeSinglePage == null && pages.size > 1 && currentPage in pages.indices) {
            val thumbInfo = thumbRowState.layoutInfo
            val fullyVisible = thumbInfo.visibleItemsInfo.any { item ->
                item.index == currentPage &&
                    item.offset >= thumbInfo.viewportStartOffset &&
                    item.offset + item.size <= thumbInfo.viewportEndOffset
            }
            if (!fullyVisible) {
                thumbRowState.animateScrollToItem((currentPage - 2).coerceAtLeast(0))
            }
        }
    }

    var zoomed by remember { mutableStateOf(false) }
    var showChrome by rememberSaveable { mutableStateOf(true) }
    var menuExpanded by remember { mutableStateOf(false) }
    val currentPageDownloaded = if (player != null) offlineRecord?.localGifUri != null else currentPage in localPageUris
    val allPagesDownloaded = effectivePages.isNotEmpty() && effectivePages.indices.all { it in localPageUris }

    val decodedSizes = remember(workId) { mutableStateMapOf<Int, IntSize>() }

    BackHandler(enabled = activeSinglePage != null) {
        zoomed = false
        focusedSinglePage = null
    }

    LaunchedEffect(currentPage, vertical, activeSinglePage) { zoomed = false }

    // Preload adjacent pages (both direction neighbors) from resolved local/remote sources once offline check completes.
    LaunchedEffect(currentPage, effectivePages, offlineChecked) {
        if (!offlineChecked || effectivePages.isEmpty()) return@LaunchedEffect
        val loader = SingletonImageLoader.get(context)
        listOf(currentPage - 1, currentPage + 1, currentPage + 2).forEach { idx ->
            effectivePages.getOrNull(idx)?.originalUrl?.takeIf { it.isNotBlank() }?.let { url ->
                loader.enqueue(ImageRequest.Builder(context).data(url).build())
            }
        }
    }

    fun jumpToPage(target: Int) {
        if (target !in pages.indices) return
        zoomed = false
        scope.launch {
            if (pages.size > 1 && vertical) {
                val info = listState.layoutInfo
                val viewportW = info.viewportSize.width
                val viewportH = info.viewportSize.height
                if (target <= 0 || viewportW <= 0 || viewportH <= 0) {
                    listState.animateScrollToItem(target.coerceAtLeast(0), 0)
                    return@launch
                }
                val gapPx = with(density) { 8.dp.roundToPx() }
                val step = computeVerticalJumpTarget(
                    target = target,
                    viewportHeightPx = viewportH,
                    topPaddingPx = info.beforeContentPadding,
                    gapPx = gapPx,
                ) { idx ->
                    val p = pages[idx]
                    val sz = decodedSizes[idx] ?: IntSize(p.width, p.height)
                    val ratio = if (sz.width > 0 && sz.height > 0) {
                        (sz.width.toFloat() / sz.height.toFloat()).coerceIn(0.18f, 3.5f)
                    } else {
                        0.75f
                    }
                    (viewportW / ratio).roundToInt()
                }
                listState.animateScrollToItem(step.index, step.scrollOffsetPx)
            } else {
                pagerState.animateScrollToPage(target)
            }
        }
    }

    fun switchMode() {
        if (pages.size <= 1) return
        val page = currentPage
        val nextVertical = !vertical
        zoomed = false
        if (!preferHorizontal && settings != null) {
            settings.setViewerVertical(nextVertical)
        } else {
            localVertical = nextVertical
        }
        scope.launch {
            if (nextVertical) listState.scrollToItem(page) else pagerState.scrollToPage(page)
        }
    }

    fun saveCurrent() {
        val page = pages.getOrNull(currentPage) ?: return
        if (downloadManager != null) {
            val typeLabel = resources.getString(
                when (detail?.illustType ?: 0) {
                    1 -> R.string.filter_manga
                    2 -> R.string.work_type_ugoira
                    else -> R.string.filter_illust
                },
            )
            val req = DownloadWorkRequest(
                workId = workId,
                kind = HistoryEntry.KIND_ILLUST,
                illustType = detail?.illustType ?: 0,
                title = detail?.title ?: workId,
                userName = detail?.userName ?: "",
                userId = detail?.userId ?: "",
                thumbUrl = detail?.thumbUrl ?: page.smallUrl.ifBlank { page.regularUrl },
                xRestrict = detail?.xRestrict ?: 0,
                aiType = detail?.aiType ?: 0,
                typeLabel = typeLabel,
                items = listOf(DownloadPageTarget.RemoteImage(currentPage, page.originalUrl)),
                offlineIllust = detail,
                offlinePages = pages,
            )
            downloadManager.enqueue(req)
            Toast.makeText(
                context,
                resources.getString(R.string.download_task_enqueued),
                Toast.LENGTH_SHORT,
            ).show()
        } else {
            scope.launch {
                val name = ImageDownloader.fileNameFor(page.originalUrl, workId, currentPage)
                val result = runCatching {
                    if (player != null) downloads.saveGif(context, workId, name.substringBeforeLast('.') + ".gif").displayPath
                    else downloads.download(context, page.originalUrl, name)
                }
                Toast.makeText(
                    context,
                    resources.getString(
                        if (result.isSuccess) R.string.viewer_saved else R.string.viewer_save_failed,
                        result.getOrNull() ?: "",
                    ),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    fun saveAll() {
        if (player != null) return saveCurrent()
        if (pages.isEmpty()) return
        if (downloadManager != null) {
            val typeLabel = resources.getString(
                when (detail?.illustType ?: 0) {
                    1 -> R.string.filter_manga
                    2 -> R.string.work_type_ugoira
                    else -> R.string.filter_illust
                },
            )
            val req = DownloadWorkRequest(
                workId = workId,
                kind = HistoryEntry.KIND_ILLUST,
                illustType = detail?.illustType ?: 0,
                title = detail?.title ?: workId,
                userName = detail?.userName ?: "",
                userId = detail?.userId ?: "",
                thumbUrl = detail?.thumbUrl ?: pages.first().smallUrl.ifBlank { pages.first().regularUrl },
                xRestrict = detail?.xRestrict ?: 0,
                aiType = detail?.aiType ?: 0,
                typeLabel = typeLabel,
                allPages = true,
                items = pages.mapIndexed { index, page ->
                    DownloadPageTarget.RemoteImage(index, page.originalUrl)
                },
                offlineIllust = detail,
                offlinePages = pages,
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
                pages.forEachIndexed { index, page ->
                    val name = ImageDownloader.fileNameFor(page.originalUrl, workId, index)
                    runCatching { downloads.download(context, page.originalUrl, name) }
                        .onSuccess { ok++ }
                }
                Toast.makeText(
                    context,
                    resources.getString(R.string.detail_download_done, ok, pages.size),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    val isNumericArtworkId = workId.isNotEmpty() && workId.all { it in '0'..'9' }
    val artworkUrl = if (isNumericArtworkId) PixivApi.PAGE_URL + workId else null

    val backdrop = rememberCouiBackdrop()
    val staticBackdrop = rememberCouiBackdrop()
    val overscroll = rememberCouiOverscrollEffect()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val inkColor = if (dark) Color.White else CouiPresets.Light.onSurface

    val activePageInfo = pages.getOrNull(currentPage)
    val activeDimSize = decodedSizes[currentPage] ?: activePageInfo?.let {
        if (it.width > 0 && it.height > 0) IntSize(it.width, it.height) else null
    }
    val pillLabel = if (player?.failed == true) {
        stringResource(R.string.ugoira_failed)
    } else if (player?.size == IntSize.Zero) {
        if (player.percent > 0) "${player.percent}%" else stringResource(R.string.search_loading)
    } else remember(pages.size, currentPage, activeDimSize, activeSinglePage) {
        when {
            pages.isEmpty() -> ""
            activeSinglePage != null -> if (activeDimSize != null && activeDimSize.width > 0 && activeDimSize.height > 0) {
                "\u2066${activeDimSize.width} × ${activeDimSize.height}\u2069"
            } else {
                "\u2066${activeSinglePage + 1} / ${pages.size}\u2069"
            }
            pages.size > 1 -> "\u2066${currentPage + 1} / ${pages.size}\u2069"
            activeDimSize != null && activeDimSize.width > 0 && activeDimSize.height > 0 ->
                "\u2066${activeDimSize.width} × ${activeDimSize.height}\u2069"
            else -> "\u20661 / 1\u2069"
        }
    }

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(backdrop)
                .background(canvasBg),
        ) {
            // Flat sibling source for retry UI and empty-state chrome.
            Box(
                Modifier
                    .matchParentSize()
                    .couiBackdrop(staticBackdrop)
                    .background(canvasBg),
            )

            if (!offlineChecked || (effectivePages.isEmpty() && loading)) {
                if (coverPreview != null) {
                    Image(
                        painter = coverPreview,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    ViewerLoadingSpinner(
                        backdrop = staticBackdrop,
                        dark = dark,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            } else if (effectivePages.isEmpty() && error != null && onRetry != null) {
                RetryErrorState(
                    error = error,
                    onRetry = onRetry,
                    backdrop = staticBackdrop,
                )
            } else if (effectivePages.isEmpty()) {
                if (coverPreview != null) {
                    Image(
                        painter = coverPreview,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    ViewerLoadingSpinner(
                        backdrop = staticBackdrop,
                        dark = dark,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            } else if (activeSinglePage != null) {
                ZoomableImage(
                    page = effectivePages[activeSinglePage],
                    isCurrentPage = true,
                    dark = dark,
                    onZoomChanged = { zoomed = it },
                    onToggleChrome = { showChrome = !showChrome },
                    onIntrinsicSize = { size -> decodedSizes[activeSinglePage] = size },
                    fallbackPainter = if (activeSinglePage == safeInitialPage) coverPreview else null,
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (effectivePages.size == 1) {
                ZoomableImage(
                    page = effectivePages[0],
                    player = player,
                    isCurrentPage = true,
                    dark = dark,
                    onZoomChanged = { zoomed = it },
                    onToggleChrome = { showChrome = !showChrome },
                    onIntrinsicSize = { size -> decodedSizes[0] = size },
                    fallbackPainter = coverPreview,
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (vertical) {
                // Multi-page vertical reading: clear the floating top bar initially, then glide beneath it.
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .overscroll(overscroll),
                    contentPadding = PaddingValues(
                        top = statusTop + 52.dp + 12.dp,
                        bottom = navBottom + 96.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(count = effectivePages.size, key = { "${it}:${effectivePages[it].originalUrl}" }) { index ->
                        SeamlessPage(
                            page = effectivePages[index],
                            dark = dark,
                            decodedSize = decodedSizes[index],
                            fallbackPainter = if (index == safeInitialPage) coverPreview else null,
                            onOpenSinglePage = {
                                zoomed = false
                                focusedSinglePage = index
                            },
                            onIntrinsicSize = { size -> decodedSizes[index] = size },
                        )
                    }
                }
            } else {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    userScrollEnabled = !zoomed,
                ) { index ->
                    ZoomableImage(
                        page = effectivePages[index],
                        isCurrentPage = index == pagerState.currentPage,
                        dark = dark,
                        onZoomChanged = { zoomed = it },
                        onToggleChrome = { showChrome = !showChrome },
                        onIntrinsicSize = { size -> decodedSizes[index] = size },
                        fallbackPainter = if (index == safeInitialPage) coverPreview else null,
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = showChrome,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            TopAppBarSurface(
                modifier = Modifier.fillMaxWidth(),
                backdrop = backdrop,
                backgroundAlpha = 1f,
                gradientColor = canvasBg,
                dark = dark,
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .height(52.dp)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircleTopBarButton(
                        icon = CouiIcons.Filled.Back,
                        contentDescription = stringResource(R.string.action_back),
                        onClick = {
                            if (activeSinglePage != null) {
                                zoomed = false
                                focusedSinglePage = null
                            } else {
                                onBack()
                            }
                        },
                        backdrop = backdrop,
                        dark = dark,
                        blurRadius = 20f,
                        whiteMaterial = !dark,
                        toolbarMaterial = dark,
                    )
                    if (pillLabel.isNotEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        GlowSurface(
                            backdrop = backdrop,
                            dark = dark,
                            modifier = Modifier.height(30.dp),
                            shape = CouiCapsuleShape,
                            cornerWeight = 1f,
                            preset = SpotlightPreset.OpaqueSmall2,
                            blurRadius = 20f,
                            whiteMaterial = !dark,
                            toolbarMaterial = dark,
                            interactive = false,
                            foregroundComposition = true,
                        ) {
                            BasicText(
                                text = pillLabel,
                                style = TextStyle(color = inkColor, fontSize = 13.sp, fontWeight = FontWeight.Medium),
                                modifier = Modifier.padding(horizontal = 12.dp),
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    if (player != null) {
                        CircleTopBarButton(
                            icon = when {
                                player.failed -> LucideThin.RotateCcw
                                player.playing -> LucideThin.Pause
                                else -> LucideThin.Play
                            },
                            contentDescription = stringResource(when {
                                player.failed -> R.string.action_retry
                                player.playing -> R.string.ugoira_pause
                                else -> R.string.ugoira_play
                            }),
                            onClick = player::toggle,
                            backdrop = backdrop,
                            dark = dark,
                            whiteMaterial = !dark,
                            toolbarMaterial = dark,
                            iconTint = inkColor,
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    if (showDetailButton && isNumericArtworkId && onOpenDetail != null) {
                        CircleTopBarButton(
                            icon = CouiIcons.Outlined.Info,
                            contentDescription = stringResource(R.string.viewer_open_detail),
                            onClick = onOpenDetail,
                            backdrop = backdrop,
                            dark = dark,
                            blurRadius = 20f,
                            whiteMaterial = !dark,
                            toolbarMaterial = dark,
                            iconTint = inkColor,
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    CircleTopBarButton(
                        icon = if (currentPageDownloaded) LucideThin.Check else LucideThin.Download,
                        contentDescription = stringResource(
                            if (currentPageDownloaded) R.string.detail_action_downloaded
                            else if (player != null) R.string.ugoira_save else R.string.viewer_save,
                        ),
                        onClick = { saveCurrent() },
                        backdrop = backdrop,
                        dark = dark,
                        blurRadius = 20f,
                        whiteMaterial = !dark,
                        toolbarMaterial = dark,
                        iconTint = if (currentPageDownloaded) accent else inkColor,
                    )
                    if (effectivePages.size > 1 && activeSinglePage == null) {
                        Spacer(Modifier.width(8.dp))
                        CircleTopBarButton(
                            icon = if (vertical) CouiIcons.Outlined.LayoutSpliced else CouiIcons.Filled.FlipPhone,
                            contentDescription = stringResource(
                                if (vertical) R.string.viewer_mode_horizontal
                                else R.string.viewer_mode_vertical,
                            ),
                            onClick = { switchMode() },
                            backdrop = backdrop,
                            dark = dark,
                            blurRadius = 20f,
                            whiteMaterial = !dark,
                            toolbarMaterial = dark,
                        )
                    }
                    if (effectivePages.size > 1 || artworkUrl != null) {
                        Spacer(Modifier.width(8.dp))
                        Box {
                            CircleTopBarButton(
                                icon = CouiIcons.Filled.More,
                                contentDescription = stringResource(R.string.action_more),
                                onClick = { menuExpanded = true },
                                backdrop = backdrop,
                                dark = dark,
                                blurRadius = 20f,
                                whiteMaterial = !dark,
                                toolbarMaterial = dark,
                            )
                            val menuItems = buildList {
                                val currentSaveLabel = when {
                                    player != null -> stringResource(R.string.ugoira_save)
                                    currentPageDownloaded && (effectivePages.size <= 1 || activeSinglePage != null) ->
                                        stringResource(R.string.detail_action_downloaded)
                                    currentPageDownloaded ->
                                        stringResource(R.string.viewer_page_downloaded)
                                    else ->
                                        stringResource(R.string.viewer_save_current)
                                }
                                add(
                                    CouiMenuItem(
                                        value = 0,
                                        text = currentSaveLabel,
                                        selected = currentPageDownloaded,
                                    ),
                                )
                                if (effectivePages.size > 1 && activeSinglePage == null) {
                                    add(
                                        CouiMenuItem(
                                            value = 1,
                                            text = stringResource(
                                                if (allPagesDownloaded) R.string.detail_downloaded_all
                                                else R.string.detail_download_all,
                                                effectivePages.size,
                                            ),
                                            selected = allPagesDownloaded,
                                        ),
                                    )
                                    add(
                                        CouiMenuItem(
                                            value = 2,
                                            text = stringResource(
                                                if (vertical) R.string.viewer_mode_horizontal
                                                else R.string.viewer_mode_vertical,
                                            ),
                                            dividerBefore = true,
                                        ),
                                    )
                                }
                                if (artworkUrl != null) {
                                    add(
                                        CouiMenuItem(
                                            value = 3,
                                            text = stringResource(R.string.detail_open_browser),
                                            dividerBefore = (effectivePages.size > 1 && activeSinglePage == null) || isNotEmpty(),
                                        ),
                                    )
                                    add(
                                        CouiMenuItem(
                                            value = 4,
                                            text = stringResource(R.string.detail_copy_link),
                                        ),
                                    )
                                    add(
                                        CouiMenuItem(
                                            value = 5,
                                            text = stringResource(R.string.detail_action_share),
                                        ),
                                    )
                                }
                            }
                            Menu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false },
                                showSelectionCheckmark = true,
                                modifier = Modifier.widthIn(min = 176.dp),
                                offset = DpOffset(0.dp, 8.dp),
                                style = CouiMenuDefaults.style(dark = dark),
                                items = menuItems,
                                onItemClick = touchSelection { item ->
                                    menuExpanded = false
                                    when (item.value) {
                                        0 -> saveCurrent()
                                        1 -> saveAll()
                                        2 -> switchMode()
                                        3 -> artworkUrl?.let { openExternalUrl(context, it) }
                                        4 -> artworkUrl?.let { url ->
                                            val cm = context.getSystemService(ClipboardManager::class.java)
                                            cm?.setPrimaryClip(ClipData.newPlainText("pixiv", url))
                                            Toast.makeText(
                                                context,
                                                resources.getString(R.string.detail_link_copied),
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                        5 -> artworkUrl?.let { url ->
                                            val text = shareText ?: url
                                            val send = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_TEXT, text)
                                            }
                                            context.startActivity(Intent.createChooser(send, null))
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }

        // Multi-page thumbnail quick-jump strip above the bottom navigation bar.
        AnimatedVisibility(
            visible = showChrome && pages.size > 1 && activeSinglePage == null,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = navBottom + 14.dp, start = 16.dp, end = 16.dp),
        ) {
            GlowSurface(
                backdrop = backdrop,
                dark = dark,
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .height(64.dp),
                shape = ThumbnailStripShape,
                cornerWeight = 3f,
                preset = SpotlightPreset.OpaqueMedium1,
                blurRadius = 25f,
                whiteMaterial = !dark,
                toolbarMaterial = dark,
                interactive = false,
                foregroundComposition = true,
            ) {
                // Keep a uniform 8dp glass rim around the concentrically clipped (12dp)
                // scrolling viewport so items never touch or protrude outside the 20dp pill.
                LazyRow(
                    state = thumbRowState,
                    modifier = Modifier
                        .padding(ThumbnailStripInset)
                        .clip(ThumbnailShape),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items(effectivePages.size, key = { "${it}:${effectivePages[it].originalUrl}" }) { index ->
                        val selected = index == currentPage
                        val page = effectivePages[index]
                        Box(
                            Modifier
                                .width(34.dp)
                                .height(48.dp)
                                .graphicsLayer {
                                    alpha = if (selected) 1f else 0.72f
                                }
                                .clip(ThumbnailShape)
                                .then(
                                    if (selected) Modifier.border(2.dp, accent, ThumbnailShape)
                                    else Modifier,
                                )
                                .softClickable(haptic = HapticFeedbackType.SegmentTick) {
                                    jumpToPage(index)
                                },
                        ) {
                            RetryableImage(
                                url = page.regularUrl.ifBlank { page.originalUrl },
                                contentDescription = stringResource(R.string.viewer_page_thumb_desc, index + 1),
                                contentScale = ContentScale.Crop,
                                darkPlaceholder = dark,
                                placeholderColor = if (dark) Color(0x2EFFFFFF) else Color(0x18000000),
                                allowRgb565 = true,
                                maxDecodeSizePx = 160,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SeamlessPage(
    page: IllustPage,
    dark: Boolean,
    decodedSize: IntSize?,
    onOpenSinglePage: () -> Unit,
    onIntrinsicSize: (IntSize) -> Unit,
    fallbackPainter: Painter? = null,
) {
    val feedback = LocalHapticFeedback.current
    val effectiveSize = decodedSize ?: IntSize(page.width, page.height)
    val fallbackIntrinsic = fallbackPainter?.intrinsicSize
    val ratio = when {
        effectiveSize.width > 0 && effectiveSize.height > 0 ->
            (effectiveSize.width.toFloat() / effectiveSize.height.toFloat()).coerceIn(0.18f, 3.5f)
        fallbackIntrinsic != null && fallbackIntrinsic.isSpecified &&
            fallbackIntrinsic.width > 0f && fallbackIntrinsic.height > 0f ->
            (fallbackIntrinsic.width / fallbackIntrinsic.height).coerceIn(0.18f, 3.5f)
        else ->
            // Fallback before an unknown-size embedded illustration finishes decoding.
            0.75f
    }
    ViewerImage(
        previewUrl = page.regularUrl,
        originalUrl = page.originalUrl,
        darkPlaceholder = dark,
        onIntrinsicSize = onIntrinsicSize,
        fallbackPainter = fallbackPainter,
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(ratio)
            .pointerInput(page.originalUrl) {
                detectTapGestures(onTap = {
                    feedback.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    onOpenSinglePage()
                })
            },
    )
}

@Composable
private fun ZoomableImage(
    page: IllustPage,
    isCurrentPage: Boolean,
    dark: Boolean,
    onZoomChanged: (Boolean) -> Unit,
    onToggleChrome: () -> Unit,
    onIntrinsicSize: (IntSize) -> Unit,
    modifier: Modifier = Modifier,
    player: UgoiraPlayback? = null,
    fallbackPainter: Painter? = null,
) {
    val feedback = LocalHapticFeedback.current
    var targetScale by remember(page.originalUrl) { mutableFloatStateOf(1f) }
    var targetOffset by remember(page.originalUrl) { mutableStateOf(Offset.Zero) }
    var gestureActive by remember(page.originalUrl) { mutableStateOf(false) }
    var bounds by remember { mutableStateOf(IntSize.Zero) }
    var intrinsicImageSize by remember(page.originalUrl) {
        mutableStateOf(
            if (page.width > 0 && page.height > 0) IntSize(page.width, page.height) else IntSize.Zero,
        )
    }

    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = if (gestureActive) snap() else spring(dampingRatio = 0.86f, stiffness = 420f),
        label = "viewerZoomScale",
    )
    val offset by animateOffsetAsState(
        targetValue = targetOffset,
        animationSpec = if (gestureActive) snap() else spring(dampingRatio = 0.86f, stiffness = 420f),
        label = "viewerZoomOffset",
    )

    val latestZoomChanged by rememberUpdatedState(onZoomChanged)
    val latestToggleChrome by rememberUpdatedState(onToggleChrome)

    LaunchedEffect(targetScale) {
        latestZoomChanged(targetScale > ZOOM_ACTIVE_EPSILON)
    }

    // Reset zoom cleanly when swiping away from a zoomed page.
    LaunchedEffect(isCurrentPage) {
        if (!isCurrentPage && targetScale > ZOOM_ACTIVE_EPSILON) {
            gestureActive = false
            targetScale = 1f
            targetOffset = Offset.Zero
        }
    }

    Box(
        modifier
            .fillMaxSize()
            .onSizeChanged { bounds = it }
            .pointerInput(page.originalUrl) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var zooming = false
                    var panning = false
                    var totalPan = Offset.Zero
                    val touchSlop = viewConfiguration.touchSlop
                    try {
                        do {
                            val event = awaitPointerEvent()
                            if (event.changes.count { it.pressed } >= 2) {
                                zooming = true
                            }
                            if (zooming) {
                                gestureActive = true
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val nextScale = (targetScale * zoomChange).coerceIn(1f, MAX_ZOOM_SCALE)
                                targetScale = nextScale
                                targetOffset = if (nextScale > ZOOM_ACTIVE_EPSILON) {
                                    clampZoomOffset(
                                        offset = targetOffset + panChange,
                                        scale = nextScale,
                                        container = bounds,
                                        image = intrinsicImageSize,
                                    )
                                } else {
                                    Offset.Zero
                                }
                                event.changes.forEach { it.consume() }
                            } else if (targetScale > ZOOM_ACTIVE_EPSILON) {
                                // Leave sub-slop single-finger taps unconsumed so detectTapGestures receives 2nd/3rd double-taps & chrome taps.
                                val panChange = event.calculatePan()
                                totalPan += panChange
                                if (!panning && totalPan.getDistance() > touchSlop) {
                                    panning = true
                                }
                                if (panning) {
                                    gestureActive = true
                                    targetOffset = clampZoomOffset(
                                        offset = targetOffset + panChange,
                                        scale = targetScale,
                                        container = bounds,
                                        image = intrinsicImageSize,
                                    )
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    } finally {
                        gestureActive = false
                        if (targetScale < MICRO_ZOOM_RESET_THRESHOLD) {
                            targetScale = 1f
                            targetOffset = Offset.Zero
                        }
                    }
                }
            }
            .pointerInput(page.originalUrl) {
                detectTapGestures(
                    onTap = {
                        feedback.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        latestToggleChrome()
                    },
                    onDoubleTap = { tapPos ->
                        feedback.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                        gestureActive = false
                        val nextScale = nextDoubleTapZoomScale(targetScale)
                        if (nextScale <= MICRO_ZOOM_RESET_THRESHOLD) {
                            targetScale = 1f
                            targetOffset = Offset.Zero
                        } else {
                            targetOffset = doubleTapTargetOffset(
                                tap = tapPos,
                                targetScale = nextScale,
                                container = bounds,
                                image = intrinsicImageSize,
                                currentScale = targetScale,
                                currentOffset = targetOffset,
                            )
                            targetScale = nextScale
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        val transform = Modifier.fillMaxSize().graphicsLayer(
            scaleX = scale,
            scaleY = scale,
            translationX = offset.x,
            translationY = offset.y,
        )
        if (player == null || player.size == IntSize.Zero) ViewerImage(
            previewUrl = page.regularUrl,
            originalUrl = if (player == null) page.originalUrl else page.regularUrl.ifBlank { page.originalUrl },
            darkPlaceholder = dark,
            fallbackPainter = fallbackPainter,
            onIntrinsicSize = { size ->
                if (intrinsicImageSize.width <= 0 || intrinsicImageSize.height <= 0) {
                    intrinsicImageSize = size
                }
                onIntrinsicSize(size)
            },
            modifier = Modifier.fillMaxSize(),
            imageModifier = transform,
        )
        if (player != null) {
            UgoiraPlayer(player, transform)
            LaunchedEffect(player.size, page.originalUrl) {
                if (player.size != IntSize.Zero) {
                    intrinsicImageSize = player.size
                    onIntrinsicSize(player.size)
                }
            }
        }
    }
}

@Composable
private fun ViewerImage(
    previewUrl: String,
    originalUrl: String,
    darkPlaceholder: Boolean,
    onIntrinsicSize: (IntSize) -> Unit,
    fallbackPainter: Painter? = null,
    modifier: Modifier = Modifier,
    imageModifier: Modifier = Modifier.fillMaxSize(),
) {
    val context = LocalContext.current
    var attempt by remember(originalUrl) { mutableIntStateOf(0) }
    val canvasColor = if (darkPlaceholder) Color.Black else Color.White
    val placeholderColor = if (darkPlaceholder) Color(0xFF121212) else Color(0xFFF0F1F2)
    val imageBackdrop = rememberCouiBackdrop()

    val originalRequest = remember(context, originalUrl, attempt) {
        ImageRequest.Builder(context)
            .data(originalUrl)
            .precision(Precision.INEXACT)
            .build()
    }
    val originalPainter = rememberAsyncImagePainter(
        model = originalRequest,
        contentScale = ContentScale.Fit,
    )
    val painterState by originalPainter.state.collectAsState()
    val isLoading = painterState is AsyncImagePainter.State.Loading
    val isError = painterState is AsyncImagePainter.State.Error
    val isSuccess = painterState is AsyncImagePainter.State.Success

    LaunchedEffect(isSuccess) {
        if (isSuccess) {
            val intrinsic = originalPainter.intrinsicSize
            if (intrinsic.isSpecified && intrinsic.width > 0f && intrinsic.height > 0f) {
                onIntrinsicSize(IntSize(intrinsic.width.roundToInt(), intrinsic.height.roundToInt()))
            }
        }
    }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        // Keep loading spinner & retry overlay outside imageModifier so zooming or panning
        // the artwork never scales or shifts the centered loading indicator.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .couiBackdrop(imageBackdrop)
                .background(canvasColor)
                .then(imageModifier),
            contentAlignment = Alignment.Center,
        ) {
            if (!isSuccess && !isError && fallbackPainter != null) {
                Image(
                    painter = fallbackPainter,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            if (!isSuccess && !isError && previewUrl.isNotBlank() && previewUrl != originalUrl) {
                val previewRequest = remember(context, previewUrl) {
                    ImageRequest.Builder(context)
                        .data(previewUrl)
                        .precision(Precision.INEXACT)
                        .build()
                }
                val previewPainter = rememberAsyncImagePainter(
                    model = previewRequest,
                    contentScale = ContentScale.Fit,
                )
                Image(
                    painter = previewPainter,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Image(
                painter = originalPainter,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (isLoading) {
            ViewerLoadingSpinner(
                backdrop = imageBackdrop,
                dark = darkPlaceholder,
            )
        }

        if (isError) {
            val errState = painterState as AsyncImagePainter.State.Error
            val timedOut = isTimeoutThrowable(errState.result.throwable)
            Box(
                Modifier
                    .fillMaxSize()
                    .background(placeholderColor),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    Modifier.padding(horizontal = 32.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = stringResource(
                            if (timedOut) R.string.error_timeout_title else R.string.error_load_failed,
                        ),
                        kind = CouiTextKind.ItemTitle,
                        color = if (darkPlaceholder) Color(0xFFEEEEEE) else CouiPresets.Light.onSurface,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(
                            if (timedOut) R.string.error_timeout_summary else R.string.error_general_paused_summary,
                        ),
                        kind = CouiTextKind.ItemSummary,
                        color = if (darkPlaceholder) Color(0xFFBBBBBB) else CouiPresets.Light.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(16.dp))
                    PrimaryButton(
                        text = stringResource(R.string.action_retry),
                        onClick = { attempt++ },
                        backdrop = imageBackdrop,
                    )
                }
            }
        }
    }
}

@Composable
private fun ViewerLoadingSpinner(
    backdrop: CouiBackdrop,
    dark: Boolean,
    modifier: Modifier = Modifier,
) {
    FloatingArcLoadingSpinner(
        backdrop = backdrop,
        dark = dark,
        contentDescription = stringResource(R.string.viewer_loading_original),
        modifier = modifier,
    )
}

/**
 * Computes (startAngle, sweepAngle) over a normalized [0f, 1f] cycle so that both
 * angle (modulo 360) and arc length wrap smoothly with zero end-of-cycle jump.
 */
internal fun viewerSpinnerArc(phase: Float): Pair<Float, Float> = computeArcSpinnerAngles(phase)

internal data class VerticalJumpTarget(val index: Int, val scrollOffsetPx: Int)

internal fun computeVerticalJumpTarget(
    target: Int,
    viewportHeightPx: Int,
    topPaddingPx: Int,
    gapPx: Int,
    itemHeightPx: (Int) -> Int,
): VerticalJumpTarget {
    if (target <= 0 || viewportHeightPx <= 0) {
        return VerticalJumpTarget(index = target.coerceAtLeast(0), scrollOffsetPx = 0)
    }
    val targetH = itemHeightPx(target)
    val desiredTargetTop = ((viewportHeightPx - targetH) / 2).coerceAtLeast(topPaddingPx)
    val extraOffsetFromTop = (desiredTargetTop - topPaddingPx).coerceAtLeast(0)
    if (extraOffsetFromTop == 0) {
        // Target fills or exceeds the centered band: align its top directly under the top bar.
        return VerticalJumpTarget(index = target, scrollOffsetPx = 0)
    }
    var anchor = target
    var remainingTop = extraOffsetFromTop
    while (anchor > 0 && remainingTop > 0) {
        anchor--
        val span = itemHeightPx(anchor) + gapPx
        if (remainingTop >= span) {
            remainingTop -= span
        } else {
            return VerticalJumpTarget(index = anchor, scrollOffsetPx = span - remainingTop)
        }
    }
    return VerticalJumpTarget(index = 0, scrollOffsetPx = 0)
}

internal fun fittedImageSize(container: IntSize, image: IntSize): Size {
    if (container.width <= 0 || container.height <= 0) return Size.Zero
    if (image.width <= 0 || image.height <= 0) {
        return Size(container.width.toFloat(), container.height.toFloat())
    }
    val boxRatio = container.width.toFloat() / container.height.toFloat()
    val imgRatio = image.width.toFloat() / image.height.toFloat()
    return if (imgRatio > boxRatio) {
        Size(container.width.toFloat(), container.width.toFloat() / imgRatio)
    } else {
        Size(container.height.toFloat() * imgRatio, container.height.toFloat())
    }
}

internal fun clampZoomOffset(
    offset: Offset,
    scale: Float,
    container: IntSize,
    image: IntSize,
): Offset {
    if (scale <= ZOOM_ACTIVE_EPSILON) return Offset.Zero
    val fitted = fittedImageSize(container, image)
    val maxX = ((fitted.width * scale - container.width) / 2f).coerceAtLeast(0f)
    val maxY = ((fitted.height * scale - container.height) / 2f).coerceAtLeast(0f)
    return Offset(
        x = offset.x.coerceIn(-maxX, maxX),
        y = offset.y.coerceIn(-maxY, maxY),
    )
}

internal fun nextDoubleTapZoomScale(currentScale: Float): Float = when {
    currentScale < MICRO_ZOOM_RESET_THRESHOLD -> DOUBLE_TAP_ZOOM_STAGE1
    currentScale < DOUBLE_TAP_STAGE2_THRESHOLD -> DOUBLE_TAP_ZOOM_STAGE2
    else -> 1f
}

internal fun doubleTapTargetOffset(
    tap: Offset,
    targetScale: Float,
    container: IntSize,
    image: IntSize,
    currentScale: Float = 1f,
    currentOffset: Offset = Offset.Zero,
): Offset {
    if (container.width <= 0 || container.height <= 0 || targetScale <= ZOOM_ACTIVE_EPSILON) {
        return Offset.Zero
    }
    val safeCurScale = currentScale.coerceAtLeast(1f)
    val center = Offset(container.width / 2f, container.height / 2f)
    val unscaledPoint = (tap - center - currentOffset) / safeCurScale
    val raw = (tap - center) - unscaledPoint * targetScale
    return clampZoomOffset(raw, targetScale, container, image)
}

internal fun pickCenteredVerticalPage(
    viewportStart: Int,
    viewportEnd: Int,
    items: List<Pair<Int, Pair<Int, Int>>>,
    fallback: Int,
): Int {
    if (items.isEmpty()) return fallback
    val viewportCenter = (viewportStart + viewportEnd) / 2
    return items.minByOrNull { (_, bounds) ->
        val (offset, size) = bounds
        abs((offset + size / 2) - viewportCenter)
    }?.first ?: fallback
}

private fun Context.findActivity(): Activity? {
    var ctx: Context = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}
