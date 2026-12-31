/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.manga

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.overscroll
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.effect.SpotlightPreset
import com.itos.coui.effect.rememberCouiSpotlight
import com.itos.coui.floatingtoolbar.CouiFloatingToolbarItem
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.menu.CouiMenuDefaults
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.segmentbutton.SegmentedControl
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.sheet.BottomSheet
import com.itos.coui.sheet.CouiSheetButton
import com.itos.coui.slider.CouiSliderColors
import com.itos.coui.slider.CouiSliderDefaults
import com.itos.coui.slider.Slider
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiColor
import com.itos.coui.theme.CouiPresets
import com.itos.coui.theme.CouiTheme
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.LocalVolumeKeyHandler
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.media.DownloadManager
import moe.huiguang.pixiv.data.media.DownloadPageTarget
import moe.huiguang.pixiv.data.media.DownloadWorkRequest
import moe.huiguang.pixiv.data.media.ImageDownloader
import moe.huiguang.pixiv.data.model.HistoryEntry
import moe.huiguang.pixiv.data.model.IllustPage
import moe.huiguang.pixiv.data.model.SeriesLink
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.repo.EngagementRepository
import moe.huiguang.pixiv.data.store.FavoriteEntry
import moe.huiguang.pixiv.data.store.ImageQuality
import moe.huiguang.pixiv.data.store.MangaProgressStore
import moe.huiguang.pixiv.data.store.MangaReadingMode
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.data.store.ViewerToolbarAction
import moe.huiguang.pixiv.data.store.ViewerToolbarPosition
import moe.huiguang.pixiv.design.components.CircleTopBarButton
import moe.huiguang.pixiv.design.components.GlowSurface
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.RetryErrorState
import moe.huiguang.pixiv.design.components.RetryableImage
import moe.huiguang.pixiv.design.components.SwitchSettingItem
import moe.huiguang.pixiv.design.components.WorkRow
import moe.huiguang.pixiv.design.components.resolveDetailImageUrl
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.softPressFeedback
import moe.huiguang.pixiv.design.components.touchSelection
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.design.shape.CachedCouiShape
import moe.huiguang.pixiv.nav.PageActivity
import moe.huiguang.pixiv.ui.common.AdjacentPageImagePrefetch
import moe.huiguang.pixiv.ui.common.openExternalUrl
import moe.huiguang.pixiv.ui.common.rememberTopBarMenuBounds
import moe.huiguang.pixiv.ui.detail.ArtworkCache
import moe.huiguang.pixiv.ui.viewer.ArtworkViewerController
import moe.huiguang.pixiv.ui.viewer.CheckerboardBackground
import moe.huiguang.pixiv.ui.viewer.PullToDismissBackdropLayer
import moe.huiguang.pixiv.ui.viewer.ViewerCanvasMode
import moe.huiguang.pixiv.ui.viewer.ViewerBottomProgressBar
import moe.huiguang.pixiv.ui.viewer.ViewerFloatingToolbarDock
import moe.huiguang.pixiv.ui.viewer.ViewerImage
import moe.huiguang.pixiv.ui.viewer.ViewerLoadingSpinner
import moe.huiguang.pixiv.ui.viewer.ZoomableImage
import moe.huiguang.pixiv.ui.viewer.activeImageSizeOrZero
import moe.huiguang.pixiv.ui.viewer.clampZoomOffset
import moe.huiguang.pixiv.ui.viewer.computeViewerToolbarLayoutInsets
import moe.huiguang.pixiv.ui.viewer.detectFastViewerTapGestures
import moe.huiguang.pixiv.ui.viewer.doubleTapTargetOffset
import moe.huiguang.pixiv.ui.viewer.focalPinchOffset
import moe.huiguang.pixiv.ui.viewer.nextDoubleTapZoomScale
import moe.huiguang.pixiv.ui.viewer.pickCenteredVerticalPage
import moe.huiguang.pixiv.ui.viewer.pullToDismissArtwork
import moe.huiguang.pixiv.ui.viewer.rememberArtworkViewerController
import moe.huiguang.pixiv.ui.viewer.rememberPullToDismissController
import moe.huiguang.pixiv.ui.viewer.shouldGrabReboundingPull

private val MangaPageCardShape = CachedCouiShape(12.dp, 3f)

/**
 * Dedicated manga reader screen supporting seamless vertical webtoon scrolling,
 * Japanese RTL / Western LTR paging, tablet double-page spreads, tap-zone page
 * turning, volume-key paging, reading-progress resume, page overview & series
 * episode switcher, and opaque pull-to-dismiss landing.
 */
@Composable
fun MangaViewerScreen(
    workId: String,
    initialPage: Int,
    api: PixivApi,
    cache: ArtworkCache,
    downloads: ImageDownloader,
    downloadManager: DownloadManager? = null,
    settings: SettingsStore? = null,
    mangaProgress: MangaProgressStore? = null,
    engagement: EngagementRepository? = null,
    immersive: Boolean = false,
    onOpenComments: ((resolvedKind: String, authorId: String?, commentsDisabled: Boolean) -> Unit)? = null,
    onOpenEpisode: ((String) -> Unit)? = null,
    onOpenDetail: ((resolvedKind: String) -> Unit)? = null,
    onOpenToolbarSettings: (() -> Unit)? = null,
    onBack: () -> Unit,
) {
    val controller = rememberArtworkViewerController(
        workId = workId,
        api = api,
        cache = cache,
        downloadManager = downloadManager,
        settings = settings,
    )
    MangaViewerContent(
        controller = controller,
        initialPage = initialPage,
        api = api,
        downloads = downloads,
        downloadManager = downloadManager,
        settings = settings,
        mangaProgress = mangaProgress,
        engagement = engagement,
        immersive = immersive,
        onOpenComments = onOpenComments,
        onOpenEpisode = onOpenEpisode,
        onOpenDetail = onOpenDetail,
        onOpenToolbarSettings = onOpenToolbarSettings,
        onBack = onBack,
    )
}

/**
 * Renders the full manga reader over an already initialized [ArtworkViewerController],
 * enabling seamless handoff when an `/artworks/{id}` link resolves to `illustType == 1`.
 */
@Composable
fun MangaViewerContent(
    controller: ArtworkViewerController,
    initialPage: Int,
    api: PixivApi? = null,
    downloads: ImageDownloader,
    downloadManager: DownloadManager? = null,
    settings: SettingsStore? = null,
    mangaProgress: MangaProgressStore? = null,
    engagement: EngagementRepository? = null,
    immersive: Boolean = false,
    onOpenComments: ((resolvedKind: String, authorId: String?, commentsDisabled: Boolean) -> Unit)? = null,
    onOpenEpisode: ((String) -> Unit)? = null,
    onOpenDetail: ((resolvedKind: String) -> Unit)? = null,
    onOpenToolbarSettings: (() -> Unit)? = null,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val config = LocalConfiguration.current
    val dark = CouiTheme.isDark
    val accent = CouiTheme.colorScheme.controlAccent

    val workId = controller.workId
    val detail = controller.detail
    val pages = controller.pages
    val offlineRecord = controller.offlineRecord
    val offlineChecked = controller.offlineChecked
    val coverPreview = controller.coverPreview

    val settingsState = settings?.state?.collectAsState()?.value
    var localMode by rememberSaveable(workId) {
        mutableStateOf(settings?.current?.mangaReadingMode ?: MangaReadingMode.VERTICAL_STRIP)
    }
    val mode = settingsState?.mangaReadingMode ?: localMode
    val pageGap = settingsState?.mangaPageGap ?: false
    val doublePagePref = settingsState?.mangaDoublePage ?: false
    val coverSolo = settingsState?.mangaCoverSolo ?: true
    val tapToTurn = settingsState?.mangaTapToTurn ?: true
    val volumeKeyPaging = settingsState?.mangaVolumeKeyPaging ?: false
    val keepScreenOn = settingsState?.mangaKeepScreenOn ?: false
    val showPageIndicator = settingsState?.mangaShowPageIndicator ?: true
    val mangaDimOverlay = settingsState?.mangaDimOverlay ?: 0f
    var dimSliderValue by remember(workId) { mutableFloatStateOf(mangaDimOverlay) }
    var dimSliderInteracting by remember(workId) { mutableStateOf(false) }
    LaunchedEffect(mangaDimOverlay, dimSliderInteracting) {
        if (!dimSliderInteracting && abs(dimSliderValue - mangaDimOverlay) >= 0.005f) {
            dimSliderValue = mangaDimOverlay
        }
    }

    var canvasMode by rememberSaveable(workId) { mutableStateOf(ViewerCanvasMode.THEME) }
    val effectiveDarkChrome = when (canvasMode) {
        ViewerCanvasMode.BLACK -> true
        ViewerCanvasMode.CHECKERBOARD -> dark
        ViewerCanvasMode.THEME -> dark
    }
    val canvasBg = when (canvasMode) {
        ViewerCanvasMode.BLACK -> Color.Black
        ViewerCanvasMode.CHECKERBOARD -> if (dark) Color(0xFF1A1A1A) else Color(0xFFEEEEEE)
        ViewerCanvasMode.THEME -> if (dark) Color.Black else Color.White
    }
    val inkColor = if (effectiveDarkChrome) Color.White else CouiPresets.Light.onSurface

    // Match status-bar icon contrast to active canvas and keep screen awake when opted in.
    SideEffect {
        val window = context.findActivity()?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !effectiveDarkChrome
    }
    DisposableEffect(Unit) {
        val window = context.findActivity()?.window
        val insetsController = window?.let { WindowCompat.getInsetsController(it, view) }
        val previousLightBars = insetsController?.isAppearanceLightStatusBars
        onDispose {
            if (previousLightBars != null) insetsController.isAppearanceLightStatusBars = previousLightBars
        }
    }
    DisposableEffect(keepScreenOn) {
        val window = context.findActivity()?.window
        val hadFlag = window?.let {
            (it.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0
        } ?: false
        if (keepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            if (window != null) {
                if (hadFlag) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    val localPageUris = offlineRecord?.localPageUris.orEmpty()
    val quality = settingsState?.mangaViewerQuality ?: ImageQuality.HIGH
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

    val doublePageActive = doublePagePref &&
        config.screenWidthDp >= 600 &&
        mode != MangaReadingMode.VERTICAL_STRIP &&
        effectivePages.size > 1
    val spreads = remember(effectivePages.size, doublePageActive, coverSolo) {
        buildMangaSpreads(effectivePages.size, doublePageActive, coverSolo)
    }

    val safeInitialPage = initialPage.coerceIn(0, (effectivePages.size - 1).coerceAtLeast(0))
    val initialSpread = remember(spreads, safeInitialPage) { spreadIndexForPage(spreads, safeInitialPage) }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = safeInitialPage)
    val spreadPagerState = rememberPagerState(
        initialPage = initialSpread.coerceIn(0, (spreads.size - 1).coerceAtLeast(0)),
        pageCount = { spreads.size.coerceAtLeast(1) },
    )
    var verticalIndex by rememberSaveable(workId, initialPage) { mutableIntStateOf(safeInitialPage) }
    var appliedInitialPage by rememberSaveable(workId, initialPage) { mutableStateOf(effectivePages.isNotEmpty()) }
    var resumedBannerPage by remember(workId) { mutableStateOf<Int?>(null) }
    var checkedResume by rememberSaveable(workId) { mutableStateOf(false) }

    LaunchedEffect(effectivePages.size, initialPage, mangaProgress) {
        if (effectivePages.isEmpty()) return@LaunchedEffect
        if (!appliedInitialPage) {
            appliedInitialPage = true
            val saved = if (initialPage == 0 && !checkedResume && effectivePages.size > 1) {
                checkedResume = true
                mangaProgress?.mark(workId)?.page?.takeIf { it in 1 until effectivePages.size }
            } else {
                checkedResume = true
                null
            }
            val target = (saved ?: initialPage).coerceIn(0, effectivePages.lastIndex)
            verticalIndex = target
            listState.requestScrollToItem(target, 0)
            spreadPagerState.requestScrollToPage(spreadIndexForPage(spreads, target))
            if (saved != null) {
                resumedBannerPage = saved
            }
        } else if (initialPage == 0 && !checkedResume && effectivePages.size > 1) {
            checkedResume = true
            val saved = mangaProgress?.mark(workId)?.page?.takeIf { it in 1 until effectivePages.size }
            if (saved != null) {
                verticalIndex = saved
                listState.requestScrollToItem(saved, 0)
                spreadPagerState.requestScrollToPage(spreadIndexForPage(spreads, saved))
                resumedBannerPage = saved
            }
        }
    }

    LaunchedEffect(resumedBannerPage) {
        if (resumedBannerPage != null) {
            delay(4000L)
            resumedBannerPage = null
        }
    }

    var isScrubbingBar by remember(workId) { mutableStateOf(false) }
    val measuredStripHeights = remember(workId) { mutableStateMapOf<Int, Int>() }
    var scrubJob by remember(workId) { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    LaunchedEffect(listState, effectivePages.size) {
        snapshotFlow {
            listState.layoutInfo.visibleItemsInfo.map { it.index to it.size }
        }.collect { entries ->
            entries.forEach { (idx, size) ->
                if (idx in effectivePages.indices && size > 0) {
                    measuredStripHeights[idx] = size
                }
            }
        }
    }

    LaunchedEffect(listState, effectivePages.size) {
        snapshotFlow {
            val info = listState.layoutInfo
            val visible = info.visibleItemsInfo
            if (visible.isEmpty()) {
                listState.firstVisibleItemIndex
            } else if (!listState.canScrollBackward && !listState.canScrollForward) {
                verticalIndex.coerceIn(0, (effectivePages.size - 1).coerceAtLeast(0))
            } else if (!listState.canScrollBackward) {
                0
            } else if (!listState.canScrollForward) {
                (effectivePages.size - 1).coerceAtLeast(0)
            } else {
                pickCenteredVerticalPage(
                    viewportStart = info.viewportStartOffset,
                    viewportEnd = info.viewportEndOffset,
                    items = visible.filter { it.index in effectivePages.indices }.map { it.index to (it.offset to it.size) },
                    fallback = listState.firstVisibleItemIndex,
                )
            }
        }
            .distinctUntilChanged()
            .collect {
                if (!isScrubbingBar) {
                    verticalIndex = it.coerceIn(0, (effectivePages.size - 1).coerceAtLeast(0))
                }
            }
    }

    var focusedSinglePage by rememberSaveable(workId) { mutableStateOf<Int?>(null) }
    val activeSinglePage = focusedSinglePage?.takeIf { it in effectivePages.indices }
    val currentPage = when {
        activeSinglePage != null -> activeSinglePage
        effectivePages.size > 1 && mode == MangaReadingMode.VERTICAL_STRIP ->
            verticalIndex.coerceIn(0, (effectivePages.size - 1).coerceAtLeast(0))
        else -> {
            val sp = spreads.getOrNull(spreadPagerState.currentPage)
            (sp?.primaryPage ?: 0).coerceIn(0, (effectivePages.size - 1).coerceAtLeast(0))
        }
    }

    LaunchedEffect(currentPage, effectivePages.size, appliedInitialPage, mangaProgress) {
        if (!appliedInitialPage || effectivePages.size <= 1 || mangaProgress == null) return@LaunchedEffect
        delay(450L)
        mangaProgress.save(workId, currentPage, effectivePages.size)
    }

    // Load series episodes for chapter continuity when the manga belongs to a series.
    var seriesEpisodes by remember(workId, detail?.series?.seriesId) { mutableStateOf<List<SeriesLink>>(emptyList()) }
    LaunchedEffect(detail?.series?.seriesId, workId, api) {
        val series = detail?.series ?: return@LaunchedEffect
        if (api == null) return@LaunchedEffect
        val loaded = runCatching { api.seriesEpisodes(series.seriesId, workId, isNovel = false) }.getOrNull().orEmpty()
        if (loaded.isNotEmpty()) {
            seriesEpisodes = loaded
        }
    }
    val currentSeriesIndex = remember(seriesEpisodes, workId) {
        seriesEpisodes.indexOfFirst { it.id == workId }
    }
    val prevEpisode = remember(detail?.series, seriesEpisodes, currentSeriesIndex) {
        detail?.series?.prev?.takeIf { it.available }
            ?: if (currentSeriesIndex > 0) seriesEpisodes.getOrNull(currentSeriesIndex - 1)?.takeIf { it.available } else null
    }
    val nextEpisode = remember(detail?.series, seriesEpisodes, currentSeriesIndex) {
        detail?.series?.next?.takeIf { it.available }
            ?: if (currentSeriesIndex in 0 until seriesEpisodes.lastIndex) {
                seriesEpisodes.getOrNull(currentSeriesIndex + 1)?.takeIf { it.available }
            } else {
                null
            }
    }

    val pageHost = remember(context) { context.findActivity() as? PageActivity }
    SideEffect {
        pageHost?.reportViewerVisualReady(workId, effectivePages.isNotEmpty() || coverPreview != null)
    }
    val settled = activeSinglePage != null ||
        (if (mode == MangaReadingMode.VERTICAL_STRIP) !listState.isScrollInProgress else !spreadPagerState.isScrollInProgress)
    if (currentPage in pages.indices) {
        SideEffect { pageHost?.reportViewerPage(workId, currentPage, settled) }
    }

    var zoomed by remember { mutableStateOf(false) }
    var showChrome by rememberSaveable { mutableStateOf(true) }
    var menuExpanded by remember { mutableStateOf(false) }
    val showSettingsSheet = rememberSaveable { mutableStateOf(false) }
    val showPagesSheet = rememberSaveable { mutableStateOf(false) }
    var pagesSheetTab by rememberSaveable { mutableIntStateOf(0) }
    val decodedSizes = remember(workId) { mutableStateMapOf<Int, IntSize>() }

    LaunchedEffect(currentPage, mode, activeSinglePage) { zoomed = false }

    BackHandler(enabled = activeSinglePage != null && !showSettingsSheet.value && !showPagesSheet.value) {
        zoomed = false
        focusedSinglePage = null
    }

    if (offlineChecked) {
        AdjacentPageImagePrefetch(
            pages = effectivePages,
            currentPage = currentPage,
            ahead = (settingsState?.mangaPreloadPages ?: 0).coerceIn(3, 6),
            settled = appliedInitialPage && (initialPage != 0 || checkedResume) && settled && !isScrubbingBar,
            stripState = listState.takeIf { mode == MangaReadingMode.VERTICAL_STRIP && activeSinglePage == null },
            spreadEnd = if (doublePageActive && activeSinglePage == null) {
                spreads.getOrNull(spreadPagerState.currentPage)?.pages?.lastOrNull() ?: currentPage
            } else currentPage,
        )
    }

    fun jumpToPage(target: Int, animate: Boolean = true) {
        val clamped = target.coerceIn(0, (effectivePages.size - 1).coerceAtLeast(0))
        zoomed = false
        scope.launch {
            if (mode == MangaReadingMode.VERTICAL_STRIP) {
                if (animate) listState.animateScrollToItem(clamped, 0)
                else listState.scrollToItem(clamped, 0)
            } else {
                val targetSpread = spreadIndexForPage(spreads, clamped)
                if (animate) spreadPagerState.animateScrollToPage(targetSpread)
                else spreadPagerState.scrollToPage(targetSpread)
            }
        }
    }

    fun estimateStripPageHeightPx(index: Int): Int {
        measuredStripHeights[index]?.takeIf { it > 0 }?.let { return it }
        val viewportW = listState.layoutInfo.viewportSize.width
        val decoded = decodedSizes[index]
        val page = effectivePages.getOrNull(index)
        val w = decoded?.width?.takeIf { it > 0 } ?: page?.width ?: 0
        val h = decoded?.height?.takeIf { it > 0 } ?: page?.height ?: 0
        if (w > 0 && h > 0 && viewportW > 0) {
            val ratio = (w.toFloat() / h.toFloat()).coerceIn(0.18f, 3.5f)
            return (viewportW / ratio).roundToInt().coerceAtLeast(1)
        }
        return listState.layoutInfo.viewportSize.height.takeIf { it > 0 } ?: 1200
    }

    fun stepDiscretePage(delta: Int) {
        if (effectivePages.size <= 1 || delta == 0) return
        zoomed = false
        if (mode == MangaReadingMode.VERTICAL_STRIP && activeSinglePage == null) {
            val target = (currentPage + delta).coerceIn(0, effectivePages.lastIndex)
            if (target != currentPage) {
                if (!listState.canScrollBackward && !listState.canScrollForward) {
                    verticalIndex = target
                } else {
                    scope.launch {
                        listState.animateScrollToItem(target, 0)
                        if (!listState.canScrollBackward && !listState.canScrollForward) {
                            verticalIndex = target
                        }
                    }
                }
            }
        } else {
            val nextSpread = (spreadPagerState.currentPage + delta).coerceIn(0, (spreads.size - 1).coerceAtLeast(0))
            if (nextSpread != spreadPagerState.currentPage) {
                scope.launch { spreadPagerState.animateScrollToPage(nextSpread) }
            }
        }
    }

    fun stepPage(delta: Int) {
        if (effectivePages.size <= 1 || delta == 0) return
        if (mode == MangaReadingMode.VERTICAL_STRIP && activeSinglePage == null) {
            scope.launch {
                val viewportH = listState.layoutInfo.viewportSize.height.toFloat()
                val stepPx = if (viewportH > 0f) viewportH * 0.8f else 900f
                listState.animateScrollBy(if (delta > 0) stepPx else -stepPx)
            }
        } else {
            val nextSpread = (spreadPagerState.currentPage + delta).coerceIn(0, (spreads.size - 1).coerceAtLeast(0))
            if (nextSpread != spreadPagerState.currentPage) {
                zoomed = false
                scope.launch { spreadPagerState.animateScrollToPage(nextSpread) }
            }
        }
    }

    fun setMode(next: MangaReadingMode) {
        if (next == mode) return
        val anchorPage = currentPage
        zoomed = false
        if (next == MangaReadingMode.VERTICAL_STRIP) {
            verticalIndex = anchorPage
            listState.requestScrollToItem(anchorPage, 0)
        } else {
            val nextSpreads = buildMangaSpreads(effectivePages.size, doublePagePref && config.screenWidthDp >= 600, coverSolo)
            spreadPagerState.requestScrollToPage(spreadIndexForPage(nextSpreads, anchorPage))
        }
        if (settings != null) settings.setMangaReadingMode(next) else localMode = next
    }

    fun cycleMode() {
        val next = when (mode) {
            MangaReadingMode.VERTICAL_STRIP -> MangaReadingMode.RTL_PAGER
            MangaReadingMode.RTL_PAGER -> MangaReadingMode.LTR_PAGER
            MangaReadingMode.LTR_PAGER -> MangaReadingMode.VERTICAL_STRIP
        }
        setMode(next)
    }

    // Volume-key paging when enabled and no sheet is open.
    val volumeKeyHandlerState = LocalVolumeKeyHandler.current
    val latestVolumeEnabled by rememberUpdatedState(volumeKeyPaging && !showSettingsSheet.value && !showPagesSheet.value)
    val latestStepPage by rememberUpdatedState<(Int) -> Unit>({ stepPage(it) })
    DisposableEffect(volumeKeyHandlerState) {
        if (volumeKeyHandlerState == null) return@DisposableEffect onDispose {}
        val handler: (KeyEvent) -> Boolean = { event ->
            if (!latestVolumeEnabled || effectivePages.size <= 1) {
                false
            } else if (event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || event.keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    latestStepPage(if (event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) 1 else -1)
                }
                true
            } else {
                false
            }
        }
        volumeKeyHandlerState.value = handler
        onDispose {
            if (volumeKeyHandlerState.value === handler) volumeKeyHandlerState.value = null
        }
    }

    val currentPageDownloaded = currentPage in localPageUris
    val allPagesDownloaded = effectivePages.isNotEmpty() && effectivePages.indices.all { it in localPageUris }
    val isNumericArtworkId = workId.isNotEmpty() && workId.all { it in '0'..'9' }
    val artworkUrl = if (isNumericArtworkId) PixivApi.PAGE_URL + workId else null

    val bookmarkedMap = engagement?.bookmarkedIllusts?.collectAsState()?.value
    val bookmarkedPrivateMap = engagement?.bookmarkedIllustPrivate?.collectAsState()?.value
    val isFavorite = bookmarkedMap?.get(workId) ?: !detail?.bookmarkId.isNullOrEmpty()
    val isFavoritePrivate = bookmarkedPrivateMap?.get(workId) ?: detail?.isBookmarkPrivate
    val favoriteColor = if (effectiveDarkChrome) CouiColor.Night.RED else CouiColor.Day.RED

    fun toggleFavorite() {
        val repo = engagement ?: return
        val currentDetail = detail ?: return
        if (settingsState?.session == null) {
            Toast.makeText(context, resources.getString(R.string.bookmarks_need_login), Toast.LENGTH_SHORT).show()
            return
        }
        repo.toggleBookmark(
            entry = FavoriteEntry(
                id = currentDetail.id,
                title = currentDetail.title,
                thumbUrl = currentDetail.thumbUrl,
                userName = currentDetail.userName,
                userId = currentDetail.userId,
                kind = HistoryEntry.KIND_ILLUST,
                illustType = 1,
                savedAt = System.currentTimeMillis(),
            ),
            fallbackBookmarked = !currentDetail.bookmarkId.isNullOrEmpty(),
        )
    }

    fun saveCurrent() {
        val page = pages.getOrNull(currentPage) ?: return
        if (downloadManager != null) {
            downloadManager.enqueue(
                DownloadWorkRequest(
                    workId = workId,
                    kind = HistoryEntry.KIND_ILLUST,
                    illustType = 1,
                    title = detail?.title ?: workId,
                    userName = detail?.userName ?: "",
                    userId = detail?.userId ?: "",
                    thumbUrl = detail?.thumbUrl ?: page.smallUrl.ifBlank { page.regularUrl },
                    xRestrict = detail?.xRestrict ?: 0,
                    aiType = detail?.aiType ?: 0,
                    typeLabel = resources.getString(R.string.filter_manga),
                    items = listOf(DownloadPageTarget.RemoteImage(currentPage, page.originalUrl)),
                    offlineIllust = detail,
                    offlinePages = pages,
                ),
            )
            Toast.makeText(context, resources.getString(R.string.download_task_enqueued), Toast.LENGTH_SHORT).show()
        } else {
            scope.launch {
                val name = ImageDownloader.fileNameFor(page.originalUrl, workId, currentPage)
                val result = runCatching { downloads.download(context, page.originalUrl, name) }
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
        if (pages.isEmpty()) return
        if (downloadManager != null) {
            downloadManager.enqueue(
                DownloadWorkRequest(
                    workId = workId,
                    kind = HistoryEntry.KIND_ILLUST,
                    illustType = 1,
                    title = detail?.title ?: workId,
                    userName = detail?.userName ?: "",
                    userId = detail?.userId ?: "",
                    thumbUrl = detail?.thumbUrl ?: pages.first().smallUrl.ifBlank { pages.first().regularUrl },
                    xRestrict = detail?.xRestrict ?: 0,
                    aiType = detail?.aiType ?: 0,
                    typeLabel = resources.getString(R.string.filter_manga),
                    allPages = true,
                    items = pages.mapIndexed { idx, p -> DownloadPageTarget.RemoteImage(idx, p.originalUrl) },
                    offlineIllust = detail,
                    offlinePages = pages,
                ),
            )
            Toast.makeText(context, resources.getString(R.string.download_task_enqueued), Toast.LENGTH_SHORT).show()
        } else {
            scope.launch {
                var ok = 0
                pages.forEachIndexed { idx, p ->
                    val name = ImageDownloader.fileNameFor(p.originalUrl, workId, idx)
                    runCatching { downloads.download(context, p.originalUrl, name) }.onSuccess { ok++ }
                }
                Toast.makeText(
                    context,
                    resources.getString(R.string.detail_download_done, ok, pages.size),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    val backdrop = rememberCouiBackdrop()
    val staticBackdrop = rememberCouiBackdrop()
    val overscroll = rememberCouiOverscrollEffect()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val gestureBottom = WindowInsets.mandatorySystemGestures.asPaddingValues().calculateBottomPadding()
    val indicatorBottomPadding = resolveMangaBottomIndicatorPaddingDp(navBottom.value, gestureBottom.value).dp
    val chromeSlideExtraPx = with(LocalDensity.current) { 24.dp.roundToPx() }

    val pull = rememberPullToDismissController(workId = workId, pageHost = pageHost)
    val pullCaptureLayer = rememberGraphicsLayer()
    val returnTicket = remember(pageHost) { pageHost?.viewerReturnTicket() }
    val hostBackdropBitmap = returnTicket?.backdrop?.collectAsState()?.value
    val hasHostBackdrop = hostBackdropBitmap != null
    var chromeBeforePull by remember { mutableStateOf(true) }
    val pullImageTransform = Modifier.pullToDismissArtwork(pull, pullCaptureLayer)

    LaunchedEffect(currentPage) {
        if (pull.rebounding) {
            pull.snapCancelRebound { showChrome = chromeBeforePull }
        }
    }

    val modeShortLabel = stringResource(
        when (mode) {
            MangaReadingMode.VERTICAL_STRIP -> R.string.manga_mode_vertical_short
            MangaReadingMode.RTL_PAGER -> R.string.manga_mode_rtl_short
            MangaReadingMode.LTR_PAGER -> R.string.manga_mode_ltr_short
        },
    )
    val pageLabel = remember(effectivePages.size, currentPage, activeSinglePage, spreads, doublePageActive, spreadPagerState.currentPage) {
        when {
            effectivePages.isEmpty() -> ""
            activeSinglePage != null -> "\u2066${activeSinglePage + 1} / ${effectivePages.size}\u2069"
            doublePageActive && mode != MangaReadingMode.VERTICAL_STRIP -> {
                val sp = spreads.getOrNull(spreadPagerState.currentPage)
                if (sp != null && sp.pages.size == 2) {
                    "\u2066${sp.pages.first() + 1}-${sp.pages.last() + 1} / ${effectivePages.size}\u2069"
                } else {
                    "\u2066${currentPage + 1} / ${effectivePages.size}\u2069"
                }
            }
            else -> "\u2066${currentPage + 1} / ${effectivePages.size}\u2069"
        }
    }

    var stripScale by remember(workId) { mutableFloatStateOf(1f) }
    var stripOffsetX by remember(workId) { mutableFloatStateOf(0f) }
    var stripViewportWidth by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(mode) {
        if (mode != MangaReadingMode.VERTICAL_STRIP) {
            stripScale = 1f
            stripOffsetX = 0f
        }
    }

    fun scrubToPositionLive(rawPage: Float) {
        if (effectivePages.size <= 1) return
        isScrubbingBar = true
        zoomed = false
        if (mode == MangaReadingMode.VERTICAL_STRIP && stripScale > 1.01f) {
            stripScale = 1f
            stripOffsetX = 0f
        }
        verticalIndex = rawPage.roundToInt().coerceIn(0, effectivePages.lastIndex)
        scrubJob?.cancel()
        scrubJob = null
        if (mode == MangaReadingMode.VERTICAL_STRIP) {
            val (itemIdx, offsetPx) = computeMangaStripScrubPosition(
                rawPage = rawPage,
                pageCount = effectivePages.size,
                pageHeightPx = ::estimateStripPageHeightPx,
            )
            listState.requestScrollToItem(itemIdx, offsetPx)
        } else {
            val (spreadIdx, offsetFrac) = computeMangaPagerScrubPosition(
                rawPage = rawPage,
                spreads = spreads,
            )
            spreadPagerState.requestScrollToPage(spreadIdx, offsetFrac)
        }
    }

    val liveReadingProgress by remember(mode, effectivePages.size, spreads) {
        derivedStateOf {
            when {
                effectivePages.size <= 1 -> 0f
                mode == MangaReadingMode.VERTICAL_STRIP -> {
                    val firstIdx = listState.firstVisibleItemIndex.coerceIn(0, effectivePages.lastIndex)
                    val firstVisible = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == firstIdx }
                    val itemH = firstVisible?.size?.takeIf { it > 0 } ?: estimateStripPageHeightPx(firstIdx)
                    computeContinuousStripProgress(
                        firstIndex = firstIdx,
                        firstOffsetPx = listState.firstVisibleItemScrollOffset,
                        itemHeightPx = itemH,
                        pageCount = effectivePages.size,
                        canScrollBackward = listState.canScrollBackward,
                        canScrollForward = listState.canScrollForward,
                        fallbackPage = verticalIndex,
                    )
                }
                else -> computeContinuousPagerProgress(
                    currentSpread = spreadPagerState.currentPage,
                    offsetFraction = spreadPagerState.currentPageOffsetFraction,
                    spreads = spreads,
                    pageCount = effectivePages.size,
                )
            }
        }
    }

    fun tapJumpToStep(targetPage: Int) {
        if (effectivePages.isEmpty()) return
        val clamped = targetPage.coerceIn(0, effectivePages.lastIndex)
        zoomed = false
        scrubJob?.cancel()
        scrubJob = null
        isScrubbingBar = false
        if (mode == MangaReadingMode.VERTICAL_STRIP) {
            verticalIndex = clamped
            listState.requestScrollToItem(clamped, 0)
        } else {
            spreadPagerState.requestScrollToPage(spreadIndexForPage(spreads, clamped), 0f)
        }
    }

    fun finishScrub(rawPage: Float) {
        if (effectivePages.size <= 1) {
            isScrubbingBar = false
            return
        }
        scrubJob?.cancel()
        scrubJob = null
        if (mode == MangaReadingMode.VERTICAL_STRIP) {
            verticalIndex = rawPage.roundToInt().coerceIn(0, effectivePages.lastIndex)
            val (itemIdx, offsetPx) = computeMangaStripScrubPosition(
                rawPage = rawPage,
                pageCount = effectivePages.size,
                pageHeightPx = ::estimateStripPageHeightPx,
            )
            listState.requestScrollToItem(itemIdx, offsetPx)
            isScrubbingBar = false
        } else {
            val (spreadIdx, _) = computeMangaPagerScrubPosition(
                rawPage = rawPage,
                spreads = spreads,
            )
            scrubJob = scope.launch {
                try {
                    spreadPagerState.animateScrollToPage(spreadIdx)
                } finally {
                    isScrubbingBar = false
                }
            }
        }
    }

    val toolbarPosition = settingsState?.viewerToolbarPosition ?: ViewerToolbarPosition.BOTTOM
    val allowNonImmersiveFullActions = immersive || settingsState?.viewerToolbarNonImmersive == true
    val configuredToolbarActions = settingsState?.mangaToolbarActions ?: ViewerToolbarAction.DEFAULT_MANGA_ACTIONS
    val toolbarEnabledSetting = Build.VERSION.SDK_INT >= 34
    val toolbarItems: List<CouiFloatingToolbarItem<ViewerToolbarAction>> = if (toolbarEnabledSetting) {
        buildList {
            configuredToolbarActions.forEach { action ->
                when (action) {
                    ViewerToolbarAction.FAVORITE -> if (allowNonImmersiveFullActions && engagement != null && isNumericArtworkId) {
                        add(
                            CouiFloatingToolbarItem(
                                value = ViewerToolbarAction.FAVORITE,
                                label = stringResource(
                                    when {
                                        !isFavorite -> R.string.detail_favorite
                                        isFavoritePrivate == true -> R.string.detail_favorited_private_short
                                        else -> R.string.detail_favorited_short
                                    },
                                ),
                                icon = if (isFavorite) CouiIcons.Filled.Favorite else CouiIcons.Outlined.Favorite,
                                enabled = detail != null,
                                iconTint = when {
                                    !isFavorite -> null
                                    isFavoritePrivate == true ->
                                        if (effectiveDarkChrome) Color(0xFF9E66FF) else Color(0xFF8E44EC)
                                    else -> favoriteColor
                                },
                            ),
                        )
                    }
                    ViewerToolbarAction.MANGA_PAGES -> if (effectivePages.size > 1 || seriesEpisodes.isNotEmpty()) {
                        add(
                            CouiFloatingToolbarItem(
                                value = ViewerToolbarAction.MANGA_PAGES,
                                label = stringResource(R.string.manga_pages_title),
                                icon = CouiIcons.Filled.Grid,
                            ),
                        )
                    }
                    ViewerToolbarAction.VIEW_MODE -> if (effectivePages.size > 1) {
                        add(
                            CouiFloatingToolbarItem(
                                value = ViewerToolbarAction.VIEW_MODE,
                                label = modeShortLabel,
                                icon = if (mode == MangaReadingMode.VERTICAL_STRIP) {
                                    CouiIcons.Outlined.LayoutSpliced
                                } else {
                                    CouiIcons.Filled.FlipPhone
                                },
                            ),
                        )
                    }
                    ViewerToolbarAction.DOWNLOAD -> add(
                        CouiFloatingToolbarItem(
                            value = ViewerToolbarAction.DOWNLOAD,
                            label = stringResource(
                                if (currentPageDownloaded) R.string.detail_action_downloaded else R.string.viewer_save,
                            ),
                            icon = if (currentPageDownloaded) LucideThin.Check else LucideThin.Download,
                            iconTint = if (currentPageDownloaded) accent else null,
                        ),
                    )
                    ViewerToolbarAction.DOWNLOAD_ALL -> if (effectivePages.size > 1) {
                        add(
                            CouiFloatingToolbarItem(
                                value = ViewerToolbarAction.DOWNLOAD_ALL,
                                label = stringResource(
                                    if (allPagesDownloaded) R.string.detail_downloaded_all
                                    else R.string.detail_download_all,
                                    effectivePages.size,
                                ),
                                icon = if (allPagesDownloaded) LucideThin.Check else LucideThin.Folder,
                                iconTint = if (allPagesDownloaded) accent else null,
                            ),
                        )
                    }
                    ViewerToolbarAction.COMMENTS -> if (allowNonImmersiveFullActions && isNumericArtworkId && onOpenComments != null) {
                        add(
                            CouiFloatingToolbarItem(
                                value = ViewerToolbarAction.COMMENTS,
                                label = stringResource(R.string.viewer_comments),
                                icon = LucideThin.MessageCircle,
                            ),
                        )
                    }
                    ViewerToolbarAction.MANGA_SETTINGS -> add(
                        CouiFloatingToolbarItem(
                            value = ViewerToolbarAction.MANGA_SETTINGS,
                            label = stringResource(R.string.manga_settings_title),
                            icon = CouiIcons.Outlined.Setting,
                        ),
                    )
                    ViewerToolbarAction.SHARE -> if (allowNonImmersiveFullActions && artworkUrl != null) {
                        add(
                            CouiFloatingToolbarItem(
                                value = ViewerToolbarAction.SHARE,
                                label = stringResource(R.string.detail_action_share),
                                icon = CouiIcons.Outlined.Share,
                            ),
                        )
                    }
                    ViewerToolbarAction.COPY_LINK -> if (allowNonImmersiveFullActions && artworkUrl != null) {
                        add(
                            CouiFloatingToolbarItem(
                                value = ViewerToolbarAction.COPY_LINK,
                                label = stringResource(R.string.detail_copy_link),
                                icon = CouiIcons.Outlined.CloudLink,
                            ),
                        )
                    }
                    ViewerToolbarAction.OPEN_BROWSER -> if (allowNonImmersiveFullActions && artworkUrl != null) {
                        add(
                            CouiFloatingToolbarItem(
                                value = ViewerToolbarAction.OPEN_BROWSER,
                                label = stringResource(R.string.detail_open_browser),
                                icon = LucideThin.ExternalLink,
                            ),
                        )
                    }
                    ViewerToolbarAction.CANVAS_BG -> add(
                        CouiFloatingToolbarItem(
                            value = ViewerToolbarAction.CANVAS_BG,
                            label = stringResource(R.string.viewer_toolbar_action_canvas_bg),
                            icon = CouiIcons.Outlined.DarkLight,
                        ),
                    )
                    ViewerToolbarAction.DETAIL -> if (immersive && isNumericArtworkId && onOpenDetail != null) {
                        add(
                            CouiFloatingToolbarItem(
                                value = ViewerToolbarAction.DETAIL,
                                label = stringResource(R.string.viewer_open_detail),
                                icon = CouiIcons.Outlined.Info,
                            ),
                        )
                    }
                }
            }
        }
    } else {
        emptyList()
    }
    val hasActiveToolbar = toolbarEnabledSetting && toolbarItems.isNotEmpty()
    val toolbarInsets = computeViewerToolbarLayoutInsets(
        toolbarEnabled = hasActiveToolbar,
        position = toolbarPosition,
        navBottomDp = navBottom.value,
    )

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { pull.containerSize = it },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(backdrop)
                .background(if (effectiveDarkChrome) Color.Black else Color.White),
        ) {
            Box(
                Modifier
                    .matchParentSize()
                    .couiBackdrop(staticBackdrop)
                    .background(if (canvasMode == ViewerCanvasMode.CHECKERBOARD) Color.Transparent else canvasBg),
            )
            PullToDismissBackdropLayer(
                pull = pull,
                hostBitmap = hostBackdropBitmap,
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = pull.backdropAlpha }
                    .background(canvasBg),
            ) {
                if (canvasMode == ViewerCanvasMode.CHECKERBOARD) {
                    CheckerboardBackground(dark = effectiveDarkChrome, modifier = Modifier.fillMaxSize())
                }
            }

            Box(Modifier.fillMaxSize()) {
                if (!offlineChecked || (effectivePages.isEmpty() && controller.loading)) {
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
                            dark = effectiveDarkChrome,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                } else if (effectivePages.isEmpty() && controller.error != null) {
                    RetryErrorState(
                        error = controller.error,
                        onRetry = controller::retry,
                        backdrop = staticBackdrop,
                    )
                } else if (effectivePages.isEmpty()) {
                    ViewerLoadingSpinner(
                        backdrop = staticBackdrop,
                        dark = effectiveDarkChrome,
                        modifier = Modifier.align(Alignment.Center),
                    )
                } else if (activeSinglePage != null) {
                    ZoomableImage(
                        page = effectivePages[activeSinglePage],
                        isCurrentPage = true,
                        dark = effectiveDarkChrome,
                        isChromeVisible = showChrome,
                        onZoomChanged = { zoomed = it },
                        onToggleChrome = {
                            showChrome = !showChrome
                            if (pull.rebounding) chromeBeforePull = showChrome
                        },
                        onIntrinsicSize = { size -> decodedSizes[activeSinglePage] = size },
                        isPullRebounding = { pull.rebounding },
                        onPullStart = {
                            pull.onStart(
                                isLocalSinglePage = true,
                                imageSize = activeImageSizeOrZero(decodedSizes, pages, activeSinglePage),
                                onHideChrome = {
                                    chromeBeforePull = showChrome
                                    showChrome = false
                                },
                            )
                        },
                        onPullDelta = { pull.onDelta(it, hasHostBackdrop = false) },
                        onPullEnd = { vel ->
                            pull.onEnd(
                                velocity = vel,
                                currentPage = activeSinglePage,
                                hasHostBackdrop = false,
                                backdropColor = canvasBg,
                                onCommitLocal = {
                                    showChrome = chromeBeforePull
                                    zoomed = false
                                    focusedSinglePage = null
                                },
                                onCancelRestoreChrome = { showChrome = chromeBeforePull },
                            )
                        },
                        fallbackPainter = if (activeSinglePage == safeInitialPage) coverPreview else null,
                        modifier = Modifier.fillMaxSize().then(pullImageTransform),
                    )
                } else if (mode == MangaReadingMode.VERTICAL_STRIP && effectivePages.size > 1) {
                    val haptics = LocalHapticFeedback.current
                    val latestShowChrome by rememberUpdatedState(showChrome)
                    val animStripScale by animateFloatAsState(
                        targetValue = stripScale,
                        animationSpec = spring(dampingRatio = 0.88f, stiffness = 420f),
                        label = "mangaStripScale",
                    )
                    val animStripOffsetX by animateFloatAsState(
                        targetValue = stripOffsetX,
                        animationSpec = spring(dampingRatio = 0.88f, stiffness = 420f),
                        label = "mangaStripOffsetX",
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .onSizeChanged { stripViewportWidth = it.width.toFloat() }
                            .pointerInput(workId) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    var pinching = false
                                    do {
                                        val event = awaitPointerEvent()
                                        val pressed = event.changes.count { it.pressed }
                                        if (pressed >= 2) {
                                            pinching = true
                                            val zoom = event.calculateZoom()
                                            val pan = event.calculatePan()
                                            val nextScale = (stripScale * zoom).coerceIn(1f, 3f)
                                            stripScale = nextScale
                                            stripOffsetX = clampStripZoomPan(stripOffsetX + pan.x, nextScale, stripViewportWidth)
                                            event.changes.forEach { it.consume() }
                                        } else if (pinching && pressed == 1) {
                                            val pan = event.calculatePan()
                                            stripOffsetX = clampStripZoomPan(stripOffsetX + pan.x, stripScale, stripViewportWidth)
                                        } else if (!pinching && stripScale > 1.02f && pressed == 1) {
                                            val change = event.changes.firstOrNull { it.pressed } ?: break
                                            val dx = change.position.x - change.previousPosition.x
                                            val dy = change.position.y - change.previousPosition.y
                                            if (abs(dx) > abs(dy) * 1.15f) {
                                                stripOffsetX = clampStripZoomPan(stripOffsetX + dx, stripScale, stripViewportWidth)
                                                change.consume()
                                            }
                                        }
                                    } while (event.changes.any { it.pressed })
                                    if (stripScale < 1.04f) {
                                        stripScale = 1f
                                        stripOffsetX = 0f
                                    }
                                }
                            },
                    ) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = animStripScale
                                    scaleY = animStripScale
                                    translationX = animStripOffsetX
                                }
                                .overscroll(overscroll),
                            contentPadding = PaddingValues(
                                top = statusTop + 52.dp + toolbarInsets.verticalListTopExtraDp.dp,
                                bottom = navBottom + toolbarInsets.verticalListBottomExtraDp.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(if (pageGap) 8.dp else 0.dp),
                        ) {
                        items(count = effectivePages.size, key = { "${it}:${effectivePages[it].originalUrl}" }) { index ->
                            val page = effectivePages[index]
                            val effectiveSize = decodedSizes[index] ?: IntSize(page.width, page.height)
                            val fallbackIntrinsic = if (index == safeInitialPage) coverPreview?.intrinsicSize else null
                            val ratio = when {
                                effectiveSize.width > 0 && effectiveSize.height > 0 ->
                                    (effectiveSize.width.toFloat() / effectiveSize.height.toFloat()).coerceIn(0.18f, 3.5f)
                                fallbackIntrinsic != null && fallbackIntrinsic.isSpecified &&
                                    fallbackIntrinsic.width > 0f && fallbackIntrinsic.height > 0f ->
                                    (fallbackIntrinsic.width / fallbackIntrinsic.height).coerceIn(0.18f, 3.5f)
                                else -> 0.72f
                            }
                            ViewerImage(
                                previewUrl = page.regularUrl,
                                originalUrl = page.originalUrl,
                                darkPlaceholder = effectiveDarkChrome,
                                transparentCanvas = true,
                                fallbackPainter = if (index == safeInitialPage) coverPreview else null,
                                onIntrinsicSize = { size -> decodedSizes[index] = size },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(ratio)
                                    .pointerInput(page.originalUrl) {
                                        detectFastViewerTapGestures(
                                            shouldFireTapImmediately = { latestShowChrome },
                                            onTap = {
                                                haptics.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                                showChrome = !showChrome
                                            },
                                            onDoubleTap = {
                                                haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                                                zoomed = false
                                                focusedSinglePage = index
                                            },
                                        )
                                    },
                            )
                        }
                        if ((prevEpisode != null || nextEpisode != null) && onOpenEpisode != null) {
                            item(key = "manga-episode-footer") {
                                MangaEpisodeFooter(
                                    prev = prevEpisode,
                                    next = nextEpisode,
                                    dark = effectiveDarkChrome,
                                    accent = accent,
                                    onOpenEpisode = onOpenEpisode,
                                )
                            }
                        }
                    }
                    }
                } else {
                    val isRtlPager = mode == MangaReadingMode.RTL_PAGER
                    HorizontalPager(
                        state = spreadPagerState,
                        reverseLayout = isRtlPager,
                        modifier = Modifier.fillMaxSize(),
                        userScrollEnabled = !zoomed && !pull.dragging && !pull.committing,
                    ) { spreadIdx ->
                        val spread = spreads.getOrNull(spreadIdx) ?: return@HorizontalPager
                        val primaryIdx = spread.primaryPage
                        if (spread.pages.size == 1) {
                            ZoomableImage(
                                page = effectivePages[primaryIdx],
                                isCurrentPage = spreadIdx == spreadPagerState.currentPage,
                                dark = effectiveDarkChrome,
                                isChromeVisible = showChrome,
                                onZoomChanged = { zoomed = it },
                                onToggleChrome = {
                                    showChrome = !showChrome
                                    if (pull.rebounding) chromeBeforePull = showChrome
                                },
                                onTapPosition = { tapPos, bounds ->
                                    when (resolveMangaTapAction(tapPos.x, bounds.width.toFloat(), mode, tapToTurn)) {
                                        MangaTapAction.PREV -> stepPage(-1)
                                        MangaTapAction.NEXT -> stepPage(1)
                                        MangaTapAction.TOGGLE_CHROME -> {
                                            showChrome = !showChrome
                                            if (pull.rebounding) chromeBeforePull = showChrome
                                        }
                                    }
                                },
                                shouldFireTapImmediately = { tapPos, bounds ->
                                    resolveMangaTapAction(tapPos.x, bounds.width.toFloat(), mode, tapToTurn) != MangaTapAction.TOGGLE_CHROME
                                },
                                allowDoubleTapAt = { tapPos, bounds ->
                                    resolveMangaTapAction(tapPos.x, bounds.width.toFloat(), mode, tapToTurn) == MangaTapAction.TOGGLE_CHROME
                                },
                                onIntrinsicSize = { size -> decodedSizes[primaryIdx] = size },
                                isPullRebounding = { pull.rebounding },
                                onPullStart = {
                                    pull.onStart(
                                        isLocalSinglePage = false,
                                        imageSize = activeImageSizeOrZero(decodedSizes, pages, primaryIdx),
                                        onHideChrome = {
                                            chromeBeforePull = showChrome
                                            showChrome = false
                                        },
                                    )
                                },
                                onPullDelta = { pull.onDelta(it, hasHostBackdrop = hasHostBackdrop) },
                                onPullEnd = { vel ->
                                    pull.onEnd(
                                        velocity = vel,
                                        currentPage = primaryIdx,
                                        hasHostBackdrop = hasHostBackdrop,
                                        captureLayer = pullCaptureLayer,
                                        backdropColor = canvasBg,
                                        onCommitLocal = {},
                                        onCancelRestoreChrome = { showChrome = chromeBeforePull },
                                    )
                                },
                                fallbackPainter = if (primaryIdx == safeInitialPage) coverPreview else null,
                                modifier = if (spreadIdx == spreadPagerState.currentPage) pullImageTransform else Modifier,
                            )
                        } else {
                            MangaDoubleSpreadPage(
                                leftPageIdx = if (isRtlPager) spread.pages[1] else spread.pages[0],
                                rightPageIdx = if (isRtlPager) spread.pages[0] else spread.pages[1],
                                pages = effectivePages,
                                isCurrentPage = spreadIdx == spreadPagerState.currentPage,
                                dark = effectiveDarkChrome,
                                isChromeVisible = showChrome,
                                mode = mode,
                                tapToTurn = tapToTurn,
                                onZoomChanged = { zoomed = it },
                                onStep = { stepPage(it) },
                                onToggleChrome = {
                                    showChrome = !showChrome
                                    if (pull.rebounding) chromeBeforePull = showChrome
                                },
                                onIntrinsicSize = { idx, sz -> decodedSizes[idx] = sz },
                                isPullRebounding = { pull.rebounding },
                                onPullStart = {
                                    pull.onStart(
                                        isLocalSinglePage = false,
                                        imageSize = IntSize.Zero,
                                        onHideChrome = {
                                            chromeBeforePull = showChrome
                                            showChrome = false
                                        },
                                    )
                                },
                                onPullDelta = { pull.onDelta(it, hasHostBackdrop = hasHostBackdrop) },
                                onPullEnd = { vel ->
                                    pull.onEnd(
                                        velocity = vel,
                                        currentPage = primaryIdx,
                                        hasHostBackdrop = hasHostBackdrop,
                                        captureLayer = pullCaptureLayer,
                                        backdropColor = canvasBg,
                                        onCommitLocal = {},
                                        onCancelRestoreChrome = { showChrome = chromeBeforePull },
                                    )
                                },
                                modifier = if (spreadIdx == spreadPagerState.currentPage) pullImageTransform else Modifier,
                            )
                        }
                    }
                }
            }
            if (dimSliderValue > 0.005f) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = dimSliderValue.coerceIn(0f, 0.65f))),
                )
            }
        }

        // Floating zoom reset chip for zoomed vertical strip
        AnimatedVisibility(
            visible = mode == MangaReadingMode.VERTICAL_STRIP && stripScale > 1.04f && !pull.active,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = statusTop + 60.dp, end = 16.dp),
        ) {
            GlowSurface(
                backdrop = backdrop,
                dark = effectiveDarkChrome,
                modifier = Modifier
                    .height(30.dp)
                    .softClickable(shape = CouiCapsuleShape) {
                        stripScale = 1f
                        stripOffsetX = 0f
                    },
                shape = CouiCapsuleShape,
                cornerWeight = 1f,
                preset = SpotlightPreset.OpaqueSmall2,
                blurRadius = 0f,
                whiteMaterial = false,
                toolbarMaterial = true,
                interactive = true,
                foregroundComposition = true,
            ) {
                val factor = (stripScale * 10f).roundToInt() / 10f
                BasicText(
                    text = "${factor}×",
                    style = TextStyle(color = inkColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.padding(horizontal = 10.dp),
                )
            }
        }

        // Floating next-episode chip on the final spread in paged mode (and single-page vertical mode)
        val hasProgressBar = effectivePages.size > 1 && (mode == MangaReadingMode.VERTICAL_STRIP || spreads.size > 1)
        var progressBubbleVisible by remember { mutableStateOf(false) }
        LaunchedEffect(hasProgressBar, showChrome) {
            if (!hasProgressBar || !showChrome) progressBubbleVisible = false
        }
        val nextEpisodeBottomPadding by animateDpAsState(
            targetValue = resolveMangaNextEpisodeBottomPaddingDp(
                showChrome = showChrome,
                hasProgressBar = hasProgressBar,
                hasFloatingToolbar = toolbarInsets.occupiesBottomBar,
                navBottomDp = navBottom.value,
                indicatorBottomDp = indicatorBottomPadding.value,
                showPageIndicator = showPageIndicator,
                hasMultiplePages = effectivePages.size > 1,
                progressBubbleVisible = progressBubbleVisible,
            ).dp,
            animationSpec = spring(dampingRatio = 0.9f, stiffness = 460f),
            label = "mangaNextEpisodeBottom",
        )
        AnimatedVisibility(
            visible = (mode != MangaReadingMode.VERTICAL_STRIP || effectivePages.size == 1) &&
                activeSinglePage == null &&
                !pull.active &&
                effectivePages.isNotEmpty() &&
                spreadPagerState.currentPage == spreads.lastIndex &&
                nextEpisode != null &&
                onOpenEpisode != null,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = nextEpisodeBottomPadding,
                ),
        ) {
            val ep = nextEpisode ?: return@AnimatedVisibility
            Box(
                modifier = Modifier
                    .height(38.dp)
                    .clip(CouiCapsuleShape)
                    .background(accent)
                    .softClickable(shape = CouiCapsuleShape) { onOpenEpisode?.invoke(ep.id) }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    text = if (ep.title.isNotBlank()) {
                        "${stringResource(R.string.manga_next_episode)}: ${ep.title}"
                    } else {
                        stringResource(R.string.manga_next_episode)
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                )
            }
        }

        // Top floating bar (slide-only, no white blur gradient; matches FloatingToolbar material)
        AnimatedVisibility(
            visible = showChrome,
            enter = slideInVertically(tween(180, easing = FastOutSlowInEasing)) { -it - chromeSlideExtraPx },
            exit = slideOutVertically(tween(150, easing = FastOutSlowInEasing)) { -it - chromeSlideExtraPx },
            modifier = Modifier.align(Alignment.TopCenter),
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
                    dark = effectiveDarkChrome,
                    blurRadius = 0f,
                    whiteMaterial = false,
                    toolbarMaterial = true,
                )
                if (pageLabel.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    GlowSurface(
                        backdrop = backdrop,
                        dark = effectiveDarkChrome,
                        modifier = Modifier.height(30.dp),
                        shape = CouiCapsuleShape,
                        cornerWeight = 1f,
                        preset = SpotlightPreset.OpaqueSmall2,
                        blurRadius = 0f,
                        whiteMaterial = false,
                        toolbarMaterial = true,
                        interactive = false,
                        foregroundComposition = true,
                    ) {
                        BasicText(
                            text = pageLabel,
                            style = TextStyle(color = inkColor, fontSize = 13.sp, fontWeight = FontWeight.Medium),
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                    }
                }
                if (effectivePages.size > 1 && activeSinglePage == null) {
                    Spacer(Modifier.width(8.dp))
                    GlowSurface(
                        backdrop = backdrop,
                        dark = effectiveDarkChrome,
                        modifier = Modifier
                            .height(30.dp)
                            .softClickable(shape = CouiCapsuleShape) { cycleMode() },
                        shape = CouiCapsuleShape,
                        cornerWeight = 1f,
                        preset = SpotlightPreset.OpaqueSmall2,
                        blurRadius = 0f,
                        whiteMaterial = false,
                        toolbarMaterial = true,
                        interactive = true,
                        foregroundComposition = true,
                    ) {
                        BasicText(
                            text = modeShortLabel,
                            style = TextStyle(color = inkColor, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                            modifier = Modifier.padding(horizontal = 10.dp),
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                val menuBounds = rememberTopBarMenuBounds(offsetY = 8.dp)
                Box(menuBounds.anchorModifier) {
                    CircleTopBarButton(
                        icon = CouiIcons.Filled.More,
                        contentDescription = stringResource(R.string.action_more),
                        onClick = { menuExpanded = true },
                        backdrop = backdrop,
                        dark = effectiveDarkChrome,
                        blurRadius = 0f,
                        whiteMaterial = false,
                        toolbarMaterial = true,
                    )
                    val menuItems = buildList {
                        add(
                            CouiMenuItem(
                                value = 0,
                                text = stringResource(
                                    if (currentPageDownloaded) R.string.viewer_page_downloaded
                                    else R.string.viewer_save_current,
                                ),
                                selected = currentPageDownloaded,
                            ),
                        )
                        if (effectivePages.size > 1) {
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
                        }
                        if (artworkUrl != null) {
                            add(
                                CouiMenuItem(
                                    value = 3,
                                    text = stringResource(R.string.detail_open_browser),
                                    dividerBefore = true,
                                ),
                            )
                            add(CouiMenuItem(value = 4, text = stringResource(R.string.detail_copy_link)))
                            add(CouiMenuItem(value = 5, text = stringResource(R.string.detail_action_share)))
                        }
                    }
                    Menu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        showSelectionCheckmark = true,
                        modifier = menuBounds.menuModifier(minWidth = 176.dp),
                        offset = DpOffset(0.dp, 8.dp),
                        style = CouiMenuDefaults.style(dark = effectiveDarkChrome),
                        items = menuItems,
                        onItemClick = touchSelection { item ->
                            menuExpanded = false
                            when (item.value) {
                                0 -> saveCurrent()
                                1 -> saveAll()
                                3 -> artworkUrl?.let { openExternalUrl(context, it) }
                                4 -> artworkUrl?.let { url ->
                                    val cm = context.getSystemService(ClipboardManager::class.java)
                                    cm?.setPrimaryClip(ClipData.newPlainText("pixiv", url))
                                    Toast.makeText(context, resources.getString(R.string.detail_link_copied), Toast.LENGTH_SHORT).show()
                                }
                                5 -> artworkUrl?.let { url ->
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, controller.shareText.ifBlank { url })
                                    }
                                    context.startActivity(Intent.createChooser(send, null))
                                }
                            }
                        },
                    )
                }
            }
        }

        // Auto-resume toast pill
        AnimatedVisibility(
            visible = resumedBannerPage != null && !pull.active,
            enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut() + slideOutVertically { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = statusTop + 62.dp, start = 16.dp, end = 16.dp),
        ) {
            val savedPage = resumedBannerPage ?: 0
            GlowSurface(
                backdrop = backdrop,
                dark = effectiveDarkChrome,
                modifier = Modifier
                    .height(34.dp)
                    .softClickable(shape = CouiCapsuleShape) {
                        resumedBannerPage = null
                        jumpToPage(0, animate = true)
                    },
                shape = CouiCapsuleShape,
                cornerWeight = 1f,
                preset = SpotlightPreset.OpaqueSmall2,
                blurRadius = 0f,
                whiteMaterial = false,
                toolbarMaterial = true,
                interactive = true,
                foregroundComposition = true,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BasicText(
                        text = stringResource(R.string.manga_resumed_fmt, savedPage + 1),
                        style = TextStyle(color = inkColor, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                    )
                    BasicText(
                        text = stringResource(R.string.manga_back_to_first),
                        style = TextStyle(color = accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                    )
                }
            }
        }

        // Subtle bottom-center page indicator while reading full-screen (clears large R-corners & low gesture bars)
        AnimatedVisibility(
            visible = !showChrome && !pull.active && showPageIndicator && effectivePages.size > 1,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(100)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = indicatorBottomPadding),
        ) {
            Box(
                modifier = Modifier
                    .clip(CouiCapsuleShape)
                    .background(Color(0x88000000))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                BasicText(
                    text = pageLabel,
                    style = TextStyle(color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium),
                )
            }
        }

        // Shared bottom pill progress bar (permanently composed for FloatingToolbar-parity motion).
        if (hasProgressBar) {
            val leftDelta = resolveMangaSideButtonDelta(isLeftButton = true, mode = mode)
            val rightDelta = resolveMangaSideButtonDelta(isLeftButton = false, mode = mode)
            val canStepLeft = if (mode == MangaReadingMode.VERTICAL_STRIP) {
                canStepMangaDirection(currentPage, effectivePages.size, leftDelta)
            } else {
                canStepMangaDirection(spreadPagerState.currentPage, spreads.size, leftDelta)
            }
            val canStepRight = if (mode == MangaReadingMode.VERTICAL_STRIP) {
                canStepMangaDirection(currentPage, effectivePages.size, rightDelta)
            } else {
                canStepMangaDirection(spreadPagerState.currentPage, spreads.size, rightDelta)
            }
            ViewerBottomProgressBar(
                visible = showChrome && !pull.active && activeSinglePage == null,
                backdrop = backdrop,
                dark = effectiveDarkChrome,
                accent = accent,
                currentPage = currentPage,
                currentProgress = liveReadingProgress,
                pageCount = effectivePages.size,
                isRtl = mode == MangaReadingMode.RTL_PAGER,
                leftDelta = leftDelta,
                rightDelta = rightDelta,
                canStepLeft = canStepLeft,
                canStepRight = canStepRight,
                pageLabelForPage = if (doublePageActive && mode != MangaReadingMode.VERTICAL_STRIP) {
                    { page ->
                        val sp = spreads.getOrNull(spreadIndexForPage(spreads, page))
                        if (sp != null && sp.pages.size == 2) {
                            "\u2066${sp.pages.first() + 1}-${sp.pages.last() + 1} / ${effectivePages.size}\u2069"
                        } else {
                            "\u2066${page + 1} / ${effectivePages.size}\u2069"
                        }
                    }
                } else {
                    { page -> "\u2066${page + 1} / ${effectivePages.size}\u2069" }
                },
                onScrubPositionLive = { scrubToPositionLive(it) },
                onScrubFinished = { finishScrub(it) },
                onTapStep = { tapJumpToStep(it) },
                onStepDirection = { stepDiscretePage(it) },
                onBubbleVisibleChange = { progressBubbleVisible = it },
                touchHaptics = settingsState?.touchHaptics ?: true,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        start = 12.dp,
                        end = 12.dp,
                        bottom = toolbarInsets.progressBarBottomPaddingDp.dp,
                    )
                    .widthIn(max = 680.dp)
                    .fillMaxWidth(),
            )
        }

        // Configurable floating toolbar dock (permanently composed when active)
        if (hasActiveToolbar && Build.VERSION.SDK_INT >= 34) {
            ViewerFloatingToolbarDock(
                items = toolbarItems,
                position = toolbarPosition,
                visible = showChrome && !pull.active,
                backdrop = backdrop,
                dark = effectiveDarkChrome,
                onItemClick = { action ->
                    when (action) {
                        ViewerToolbarAction.FAVORITE -> toggleFavorite()
                        ViewerToolbarAction.MANGA_PAGES -> {
                            pagesSheetTab = 0
                            showPagesSheet.value = true
                        }
                        ViewerToolbarAction.VIEW_MODE -> cycleMode()
                        ViewerToolbarAction.DOWNLOAD -> saveCurrent()
                        ViewerToolbarAction.DOWNLOAD_ALL -> saveAll()
                        ViewerToolbarAction.COMMENTS -> onOpenComments?.invoke(
                            "manga",
                            detail?.userId?.takeIf { it.isNotBlank() },
                            detail?.commentsDisabled == true,
                        )
                        ViewerToolbarAction.MANGA_SETTINGS -> showSettingsSheet.value = true
                        ViewerToolbarAction.SHARE -> artworkUrl?.let { url ->
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, controller.shareText.ifBlank { url })
                            }
                            context.startActivity(Intent.createChooser(send, null))
                        }
                        ViewerToolbarAction.COPY_LINK -> artworkUrl?.let { url ->
                            val cm = context.getSystemService(ClipboardManager::class.java)
                            cm?.setPrimaryClip(ClipData.newPlainText("pixiv", url))
                            Toast.makeText(context, resources.getString(R.string.detail_link_copied), Toast.LENGTH_SHORT).show()
                        }
                        ViewerToolbarAction.OPEN_BROWSER -> artworkUrl?.let { openExternalUrl(context, it) }
                        ViewerToolbarAction.CANVAS_BG -> canvasMode = when (canvasMode) {
                            ViewerCanvasMode.THEME -> ViewerCanvasMode.BLACK
                            ViewerCanvasMode.BLACK -> ViewerCanvasMode.CHECKERBOARD
                            ViewerCanvasMode.CHECKERBOARD -> ViewerCanvasMode.THEME
                        }
                        ViewerToolbarAction.DETAIL -> onOpenDetail?.invoke("manga")
                    }
                },
            )
        }
    }

    val halfSheetHeight = (config.screenHeightDp.dp * 0.56f).coerceAtLeast(360.dp)

    LaunchedEffect(showSettingsSheet.value) {
        if (!showSettingsSheet.value && dimSliderInteracting) {
            dimSliderInteracting = false
            settings?.setMangaDimOverlay(dimSliderValue)
        }
    }

    // Manga reading settings BottomSheet (permanently composed)
    BottomSheet(
        visible = showSettingsSheet,
        dark = effectiveDarkChrome,
        sheetHeight = halfSheetHeight,
        leadingButton = CouiSheetButton(
            label = stringResource(R.string.action_close),
            onClick = { showSettingsSheet.value = false },
        ),
        titleContent = {
            Text(text = stringResource(R.string.manga_settings_title), kind = CouiTextKind.SheetTitle)
        },
    ) {
        val sheetColors = CouiPageDefaults.themeColors()
        val readingModes = listOf(
            MangaReadingMode.VERTICAL_STRIP,
            MangaReadingMode.RTL_PAGER,
            MangaReadingMode.LTR_PAGER,
        )
        Group(title = stringResource(R.string.manga_group_reading)) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                SegmentedControl(
                    modifier = Modifier.fillMaxWidth(),
                    labels = listOf(
                        stringResource(R.string.manga_mode_seg_vertical),
                        stringResource(R.string.manga_mode_seg_rtl),
                        stringResource(R.string.manga_mode_seg_ltr),
                    ),
                    selectedIndex = readingModes.indexOf(mode).coerceAtLeast(0),
                    onSelected = touchSelection { setMode(readingModes[it]) },
                    dark = effectiveDarkChrome,
                    small = true,
                )
            }
            AnimatedConditionalSettingRow(visible = mode == MangaReadingMode.VERTICAL_STRIP) {
                Divider()
                SwitchSettingItem(
                    title = stringResource(R.string.manga_page_gap),
                    checked = pageGap,
                    onCheckedChange = { settings?.setMangaPageGap(it) },
                )
            }
            AnimatedConditionalSettingRow(visible = mode != MangaReadingMode.VERTICAL_STRIP) {
                Divider()
                SwitchSettingItem(
                    title = stringResource(R.string.manga_tap_to_turn),
                    checked = tapToTurn,
                    onCheckedChange = { settings?.setMangaTapToTurn(it) },
                )
            }
            AnimatedConditionalSettingRow(visible = mode != MangaReadingMode.VERTICAL_STRIP && config.screenWidthDp >= 600) {
                Divider()
                SwitchSettingItem(
                    title = stringResource(R.string.manga_double_page),
                    summary = stringResource(R.string.manga_double_page_summary),
                    checked = doublePagePref,
                    onCheckedChange = { settings?.setMangaDoublePage(it) },
                )
                AnimatedConditionalSettingRow(visible = doublePagePref) {
                    Divider()
                    SwitchSettingItem(
                        title = stringResource(R.string.manga_cover_solo),
                        checked = coverSolo,
                        onCheckedChange = { settings?.setMangaCoverSolo(it) },
                    )
                }
            }
            Divider()
            SwitchSettingItem(
                title = stringResource(R.string.manga_volume_paging),
                checked = volumeKeyPaging,
                onCheckedChange = { settings?.setMangaVolumeKeyPaging(it) },
            )
        }
        Spacer(Modifier.height(12.dp))
        Group(title = stringResource(R.string.manga_group_controls)) {
            SwitchSettingItem(
                title = stringResource(R.string.manga_keep_screen_on),
                checked = keepScreenOn,
                onCheckedChange = { settings?.setMangaKeepScreenOn(it) },
            )
            Divider()
            SwitchSettingItem(
                title = stringResource(R.string.manga_show_indicator),
                checked = showPageIndicator,
                onCheckedChange = { settings?.setMangaShowPageIndicator(it) },
            )
            if (onOpenToolbarSettings != null) {
                Divider()
                Item(
                    onClick = {
                        showSettingsSheet.value = false
                        onOpenToolbarSettings()
                    },
                    trailing = { NextChevron() },
                ) {
                    Text(
                        text = stringResource(R.string.viewer_toolbar_customize_action),
                        kind = CouiTextKind.ItemTitle,
                        color = sheetColors.title,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        val canvasModes = listOf(
            ViewerCanvasMode.THEME,
            ViewerCanvasMode.BLACK,
            ViewerCanvasMode.CHECKERBOARD,
        )
        Group(title = stringResource(R.string.manga_group_canvas)) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                SegmentedControl(
                    modifier = Modifier.fillMaxWidth(),
                    labels = listOf(
                        stringResource(R.string.manga_bg_seg_theme),
                        stringResource(R.string.manga_bg_seg_black),
                        stringResource(R.string.manga_bg_seg_checkerboard),
                    ),
                    selectedIndex = canvasModes.indexOf(canvasMode).coerceAtLeast(0),
                    onSelected = touchSelection { canvasMode = canvasModes[it] },
                    dark = effectiveDarkChrome,
                    small = true,
                )
            }
            Divider()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.manga_dim_overlay),
                        kind = CouiTextKind.ItemTitle,
                        color = sheetColors.title,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${(dimSliderValue * 100f).roundToInt()}%",
                        kind = CouiTextKind.ItemSummary,
                        color = sheetColors.summary,
                    )
                }
                Slider(
                    value = dimSliderValue,
                    onValueChange = { raw ->
                        dimSliderInteracting = true
                        dimSliderValue = raw.coerceIn(0f, 0.65f)
                    },
                    onValueChangeFinished = {
                        dimSliderInteracting = false
                        settings?.setMangaDimOverlay(dimSliderValue)
                    },
                    valueRange = 0f..0.65f,
                    colors = CouiSliderDefaults.colors(primary = accent, dark = effectiveDarkChrome),
                    dark = effectiveDarkChrome,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Spacer(Modifier.height(16.dp))
    }

    // Pages overview & Series episodes BottomSheet (permanently composed)
    BottomSheet(
        visible = showPagesSheet,
        dark = effectiveDarkChrome,
        sheetHeight = halfSheetHeight,
        scrollableContent = false,
        leadingButton = CouiSheetButton(
            label = stringResource(R.string.action_close),
            onClick = { showPagesSheet.value = false },
        ),
        titleContent = {
            Text(text = stringResource(R.string.manga_pages_title), kind = CouiTextKind.SheetTitle)
        },
    ) {
        val hasSeries = seriesEpisodes.isNotEmpty()
        val sheetColors = CouiPageDefaults.themeColors()
        Column(Modifier.fillMaxSize()) {
            if (hasSeries) {
                val tabLabels = listOf(
                    stringResource(R.string.manga_tab_pages),
                    stringResource(R.string.manga_tab_episodes),
                )
                val safeTab = pagesSheetTab.coerceIn(0, 1)
                SegmentedControl(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    labels = tabLabels,
                    selectedIndex = safeTab,
                    onSelected = { pagesSheetTab = it },
                )
            }
            if (!hasSeries || pagesSheetTab == 0) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) {
                    itemsIndexed(
                        items = effectivePages,
                        key = { idx, p -> "pg-$idx-${p.originalUrl}" },
                    ) { index, page ->
                        val selected = index == currentPage
                        Box(
                            modifier = Modifier
                                .aspectRatio(0.72f)
                                .clip(MangaPageCardShape)
                                .background(sheetColors.card)
                                .then(
                                    if (selected) Modifier.border(2.dp, accent, MangaPageCardShape)
                                    else Modifier,
                                )
                                .softClickable(shape = MangaPageCardShape) {
                                    showPagesSheet.value = false
                                    jumpToPage(index, animate = false)
                                },
                        ) {
                            RetryableImage(
                                url = page.smallUrl.ifBlank { page.regularUrl.ifBlank { page.originalUrl } },
                                contentDescription = stringResource(R.string.viewer_page_thumb_desc, index + 1),
                                contentScale = ContentScale.Crop,
                                darkPlaceholder = effectiveDarkChrome,
                                allowRgb565 = true,
                                maxDecodeSizePx = 280,
                                modifier = Modifier.fillMaxSize(),
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(6.dp)
                                    .clip(CouiCapsuleShape)
                                    .background(if (selected) accent else Color(0x99000000))
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                            ) {
                                BasicText(
                                    text = "${index + 1}",
                                    style = TextStyle(color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                                )
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(vertical = 8.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) {
                    items(seriesEpisodes, key = { it.id }) { ep ->
                        val isCurrent = ep.id == workId
                        WorkRow(
                            thumbUrl = ep.thumbUrl,
                            title = ep.title.ifBlank { ep.id },
                            author = if (isCurrent) stringResource(R.string.manga_current_episode) else ep.userName,
                            meta = "#${ep.order}",
                            surface = false,
                            enabled = ep.available && !isCurrent && onOpenEpisode != null,
                            onClick = {
                                showPagesSheet.value = false
                                onOpenEpisode?.invoke(ep.id)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MangaEpisodeFooter(
    prev: SeriesLink?,
    next: SeriesLink?,
    dark: Boolean,
    accent: Color,
    onOpenEpisode: (String) -> Unit,
) {
    val cardBg = if (dark) Color(0xFF1E1E1E) else Color(0xFFF3F4F6)
    val textColor = if (dark) Color.White else CouiPresets.Light.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (prev != null) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(CouiCapsuleShape)
                    .background(cardBg)
                    .softClickable(shape = CouiCapsuleShape) { onOpenEpisode(prev.id) }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    text = "‹ ${stringResource(R.string.manga_prev_episode)}",
                    style = TextStyle(color = textColor, fontSize = 14.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (next != null) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(CouiCapsuleShape)
                    .background(accent)
                    .softClickable(shape = CouiCapsuleShape) { onOpenEpisode(next.id) }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    text = "${stringResource(R.string.manga_next_episode)} ›",
                    style = TextStyle(color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun AnimatedConditionalSettingRow(
    visible: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(
            animationSpec = spring(dampingRatio = 0.88f, stiffness = 420f),
            expandFrom = Alignment.Top,
        ) + fadeIn(tween(180)),
        exit = shrinkVertically(
            animationSpec = spring(dampingRatio = 0.92f, stiffness = 460f),
            shrinkTowards = Alignment.Top,
        ) + fadeOut(tween(130)),
    ) {
        Column(Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
private fun MangaDoubleSpreadPage(
    leftPageIdx: Int,
    rightPageIdx: Int,
    pages: List<IllustPage>,
    isCurrentPage: Boolean,
    dark: Boolean,
    isChromeVisible: Boolean = false,
    mode: MangaReadingMode,
    tapToTurn: Boolean,
    onZoomChanged: (Boolean) -> Unit,
    onStep: (Int) -> Unit,
    onToggleChrome: () -> Unit,
    onIntrinsicSize: (Int, IntSize) -> Unit,
    onPullStart: () -> Unit,
    onPullDelta: (Offset) -> Unit,
    onPullEnd: (Offset) -> Unit,
    isPullRebounding: () -> Boolean = { false },
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val key = leftPageIdx to rightPageIdx
    var bounds by remember { mutableStateOf(IntSize.Zero) }
    var targetScale by remember(key) { mutableFloatStateOf(1f) }
    var targetOffset by remember(key) { mutableStateOf(Offset.Zero) }
    var gestureActive by remember(key) { mutableStateOf(false) }
    var flingJob by remember(key) { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = if (gestureActive) snap() else spring(dampingRatio = 0.86f, stiffness = 420f),
        label = "spreadZoomScale",
    )
    val offset by animateOffsetAsState(
        targetValue = targetOffset,
        animationSpec = if (gestureActive) snap() else spring(dampingRatio = 0.86f, stiffness = 420f),
        label = "spreadZoomOffset",
    )

    val latestOnZoomChanged by rememberUpdatedState(onZoomChanged)
    val latestIsChromeVisible by rememberUpdatedState(isChromeVisible)
    val latestOnPullStart by rememberUpdatedState(onPullStart)
    val latestOnPullDelta by rememberUpdatedState(onPullDelta)
    val latestOnPullEnd by rememberUpdatedState(onPullEnd)
    val latestIsPullRebounding by rememberUpdatedState(isPullRebounding)

    LaunchedEffect(targetScale) {
        latestOnZoomChanged(targetScale > 1.01f)
    }
    LaunchedEffect(isCurrentPage) {
        if (!isCurrentPage && targetScale > 1.01f) {
            flingJob?.cancel()
            gestureActive = false
            targetScale = 1f
            targetOffset = Offset.Zero
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { bounds = it }
            .pointerInput(leftPageIdx, rightPageIdx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    flingJob?.cancel()
                    var zooming = false
                    var panning = false
                    var pulling = false
                    var totalPan = Offset.Zero
                    val slop = viewConfiguration.touchSlop
                    val panTracker = VelocityTracker()
                    val pullTracker = VelocityTracker()
                    panTracker.addPosition(down.uptimeMillis, down.position)
                    pullTracker.addPosition(down.uptimeMillis, down.position)
                    try {
                        do {
                            val event = awaitPointerEvent()
                            val pressedCount = event.changes.count { it.pressed }
                            if (pressedCount >= 2 && !pulling) zooming = true
                            if (zooming) {
                                gestureActive = true
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = true)
                                val nextScale = (targetScale * zoomChange).coerceIn(1f, 4.5f)
                                targetOffset = focalPinchOffset(
                                    centroid = if (centroid.isSpecified) centroid else Offset(bounds.width / 2f, bounds.height / 2f),
                                    pan = panChange,
                                    currentScale = targetScale,
                                    nextScale = nextScale,
                                    currentOffset = targetOffset,
                                    container = bounds,
                                    image = bounds,
                                )
                                targetScale = nextScale
                                event.changes.forEach { it.consume() }
                            } else if (pulling) {
                                val change = event.changes.firstOrNull { it.pressed }
                                if (change != null) {
                                    pullTracker.addPosition(change.uptimeMillis, change.position)
                                    latestOnPullDelta(change.position - change.previousPosition)
                                    change.consume()
                                }
                            } else if (targetScale > 1.01f) {
                                val change = event.changes.firstOrNull { it.pressed }
                                if (change != null) panTracker.addPosition(change.uptimeMillis, change.position)
                                val panChange = event.calculatePan()
                                totalPan += panChange
                                if (!panning && totalPan.getDistance() > slop) panning = true
                                if (panning) {
                                    gestureActive = true
                                    targetOffset = clampZoomOffset(targetOffset + panChange, targetScale, bounds, bounds)
                                    event.changes.forEach { it.consume() }
                                }
                            } else if (pressedCount == 1) {
                                val change = event.changes.firstOrNull { it.pressed }
                                if (change != null) {
                                    pullTracker.addPosition(change.uptimeMillis, change.position)
                                    val delta = change.position - change.previousPosition
                                    totalPan += delta
                                    val canGrab = if (latestIsPullRebounding()) {
                                        shouldGrabReboundingPull(totalPan, slop)
                                    } else {
                                        totalPan.y > slop && totalPan.y > abs(totalPan.x) * 1.25f
                                    }
                                    if (canGrab) {
                                        pulling = true
                                        latestOnPullStart()
                                        latestOnPullDelta(totalPan)
                                        change.consume()
                                    }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    } finally {
                        gestureActive = false
                        if (pulling) {
                            val vel = pullTracker.calculateVelocity()
                            latestOnPullEnd(Offset(vel.x, vel.y))
                        } else if (panning && targetScale > 1.01f) {
                            val velocity = panTracker.calculateVelocity()
                            if (Offset(velocity.x, velocity.y).getDistance() > 120f) {
                                val start = targetOffset
                                val scaleSnap = targetScale
                                flingJob = scope.launch {
                                    gestureActive = true
                                    try {
                                        Animatable(start, Offset.VectorConverter).animateDecay(
                                            Offset(velocity.x, velocity.y),
                                            exponentialDecay(frictionMultiplier = 1.6f),
                                        ) {
                                            val clamped = clampZoomOffset(value, scaleSnap, bounds, bounds)
                                            targetOffset = clamped
                                            if (clamped.x != value.x && clamped.y != value.y) {
                                                throw kotlinx.coroutines.CancellationException()
                                            }
                                        }
                                    } finally {
                                        gestureActive = false
                                    }
                                }
                            }
                        } else if (targetScale < 1.05f) {
                            targetScale = 1f
                            targetOffset = Offset.Zero
                        }
                    }
                }
            }
            .pointerInput(leftPageIdx, rightPageIdx, mode, tapToTurn) {
                detectFastViewerTapGestures(
                    shouldFireTapImmediately = { pos ->
                        latestIsChromeVisible || (
                            targetScale <= 1.01f &&
                                resolveMangaTapAction(pos.x, bounds.width.toFloat(), mode, tapToTurn) != MangaTapAction.TOGGLE_CHROME
                            )
                    },
                    allowDoubleTapAt = { pos ->
                        targetScale > 1.01f ||
                            resolveMangaTapAction(pos.x, bounds.width.toFloat(), mode, tapToTurn) == MangaTapAction.TOGGLE_CHROME
                    },
                    onTap = { pos ->
                        haptics.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        if (targetScale > 1.01f) {
                            onToggleChrome()
                        } else {
                            when (resolveMangaTapAction(pos.x, bounds.width.toFloat(), mode, tapToTurn)) {
                                MangaTapAction.PREV -> onStep(-1)
                                MangaTapAction.NEXT -> onStep(1)
                                MangaTapAction.TOGGLE_CHROME -> onToggleChrome()
                            }
                        }
                    },
                    onDoubleTap = { tapPos ->
                        flingJob?.cancel()
                        haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                        gestureActive = false
                        val nextScale = nextDoubleTapZoomScale(targetScale)
                        if (nextScale <= 1.05f) {
                            targetScale = 1f
                            targetOffset = Offset.Zero
                        } else {
                            targetOffset = doubleTapTargetOffset(
                                tap = tapPos,
                                targetScale = nextScale,
                                container = bounds,
                                image = bounds,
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
        Row(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
        ) {
            val left = pages[leftPageIdx]
            val right = pages[rightPageIdx]
            ViewerImage(
                previewUrl = left.regularUrl,
                originalUrl = left.originalUrl,
                darkPlaceholder = dark,
                transparentCanvas = true,
                onIntrinsicSize = { onIntrinsicSize(leftPageIdx, it) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            ViewerImage(
                previewUrl = right.regularUrl,
                originalUrl = right.originalUrl,
                darkPlaceholder = dark,
                transparentCanvas = true,
                onIntrinsicSize = { onIntrinsicSize(rightPageIdx, it) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
    }
}

private fun Context.findActivity(): Activity? {
    var ctx: Context = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}
