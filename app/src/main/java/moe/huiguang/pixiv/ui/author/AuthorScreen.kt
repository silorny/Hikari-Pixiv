/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.author

import moe.huiguang.pixiv.design.components.movingHeader
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.overscroll
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.imageLoader
import coil3.request.Disposable
import coil3.request.ImageRequest
import coil3.request.allowRgb565
import coil3.size.Precision
import coil3.size.Size
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.navigation.CouiNavigationItem
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.text.rememberCouiTextStyle
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.CouiTopAppBarDefaults
import com.itos.coui.topappbar.TopAppBarSurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.App
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.FanboxLinkTarget
import moe.huiguang.pixiv.data.model.SearchCategory
import moe.huiguang.pixiv.data.model.SearchItem
import moe.huiguang.pixiv.data.model.ShareFormatter
import moe.huiguang.pixiv.data.model.parseFanboxUrl
import moe.huiguang.pixiv.data.net.FanboxApi
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.net.TranslationService
import moe.huiguang.pixiv.data.repo.EngagementEvent
import moe.huiguang.pixiv.data.repo.EngagementKind
import moe.huiguang.pixiv.data.repo.EngagementRepository
import moe.huiguang.pixiv.data.store.ContentFilter
import moe.huiguang.pixiv.data.store.ImageQuality
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.AdaptiveTokens
import moe.huiguang.pixiv.design.components.touchSelection
import moe.huiguang.pixiv.design.computeAdaptiveGridColumns
import moe.huiguang.pixiv.design.rememberAdaptiveGridColumns
import moe.huiguang.pixiv.design.rememberIsLandscapeSplit
import moe.huiguang.pixiv.design.rememberWindowSizeDp
import moe.huiguang.pixiv.design.components.ArtworkCard
import moe.huiguang.pixiv.design.components.ArtworkCardOuterShape
import moe.huiguang.pixiv.design.components.CircleTopBarButton
import moe.huiguang.pixiv.design.components.FloatingSegmentedControl
import moe.huiguang.pixiv.design.components.RetryErrorState
import moe.huiguang.pixiv.design.components.TabActionBar
import moe.huiguang.pixiv.design.components.isDarkBackdrop
import moe.huiguang.pixiv.design.components.isTimeoutError
import moe.huiguang.pixiv.design.components.rememberCardPressIndication
import moe.huiguang.pixiv.design.components.resolveCardLiked
import moe.huiguang.pixiv.design.components.resolveWaterfallThumbUrl
import moe.huiguang.pixiv.design.components.toFavoriteEntry
import moe.huiguang.pixiv.design.components.waterfallMaxDecodeSizePx
import moe.huiguang.pixiv.ui.common.MENU_VISIBILITY_PRIVATE
import moe.huiguang.pixiv.ui.common.MENU_VISIBILITY_PUBLIC
import moe.huiguang.pixiv.ui.common.MENU_VISIBILITY_REMOVE
import moe.huiguang.pixiv.ui.common.VisibilityChoiceDialog
import moe.huiguang.pixiv.ui.common.buildVisibilityMenuItems
import moe.huiguang.pixiv.ui.common.ExternalLinkConfirmDialog
import moe.huiguang.pixiv.ui.common.copyPlainText
import moe.huiguang.pixiv.ui.common.openExternalUrl
import moe.huiguang.pixiv.ui.common.smoothScrollStaggeredGridToTop

/**
 * Author page: in portrait mode, hosts [ProfileHeader] and the active category's works inside a
 * single [LazyVerticalStaggeredGrid] per category (preserving per-category scroll position on
 * [TabActionBar] switches) so header and grid share one scroll/overscroll coordinate space.
 * In landscape two-pane mode, keeps the split [ProfileHeader] column alongside [HorizontalPager].
 */
@Composable
fun AuthorScreen(
    userId: String,
    api: PixivApi,
    engagement: EngagementRepository,
    onBack: () -> Unit,
    onOpenWork: (String, String) -> Unit,
    onOpenProfileList: (String, String) -> Unit,
    onOpenBookmarks: (String) -> Unit,
    onOpenImagePreview: (String, String) -> Unit = { _, _ -> },
    settings: SettingsStore,
    onLogin: () -> Unit = {},
    translation: TranslationService? = null,
    fanboxApi: FanboxApi? = null,
    onOpenFanboxCreator: (creatorId: String) -> Unit = {},
    onOpenFanboxPost: (postId: String) -> Unit = {},
) {
    val colors = CouiPageDefaults.themeColors()
    val dark = CouiTheme.isDark
    val context = LocalContext.current
    val resources = LocalResources.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val settingsState by settings.state.collectAsState()
    val followedAuthors by engagement.followedAuthors.collectAsState()
    val followedPrivate by engagement.followedPrivate.collectAsState()
    val bookmarkedIllusts by engagement.bookmarkedIllusts.collectAsState()
    val bookmarkedNovels by engagement.bookmarkedNovels.collectAsState()
    val scope = rememberCoroutineScope()

    val resolvedFanboxApi = fanboxApi ?: (context.applicationContext as? App)?.container?.fanboxApi
    val vm: AuthorViewModel = viewModel(key = "author-$userId") {
        AuthorViewModel(userId, api, engagement, settings, resolvedFanboxApi)
    }
    val uiState by vm.uiState.collectAsState()
    val profile = uiState.profile
    val bookmarksCount = uiState.bookmarksCount
    val errorText = when {
        profile != null || uiState.profileError == null -> null
        isTimeoutError(uiState.profileError) -> resources.getString(R.string.error_timeout_title)
        else -> resources.getString(R.string.error_author_load_failed)
    }
    val allCategoriesEmpty = uiState.categories.all { it.items.isEmpty() && !it.loading }
    val showFullProfileError = profile == null && uiState.profileError != null && allCategoriesEmpty
    val isFollowed = followedAuthors[userId] ?: (profile?.isFollowed == true)
    val followPrivacy = followedPrivate[userId]
    val isSelf = settingsState.session?.userId == userId
    var followVisibilityDialogVisible by remember(userId) { mutableStateOf(false) }

    fun requireSignedIn(action: () -> Unit) {
        if (settingsState.session == null) {
            Toast.makeText(context, resources.getString(R.string.bookmarks_need_login), Toast.LENGTH_SHORT).show()
        } else {
            action()
        }
    }

    LaunchedEffect(vm) {
        vm.ensureInitialized()
    }

    DisposableEffect(lifecycleOwner, vm) {
        var leftForeground = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> leftForeground = true
                Lifecycle.Event.ON_RESUME -> if (leftForeground) {
                    leftForeground = false
                    vm.refreshOnResume()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(engagement, userId) {
        engagement.events.collect { event ->
            if (event is EngagementEvent.Failed && event.kind == EngagementKind.FOLLOW && event.id == userId) {
                Toast.makeText(
                    context,
                    event.reason?.takeIf { it.isNotBlank() } ?: resources.getString(R.string.action_failed),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    var savedFilter by rememberSaveable(userId) { mutableIntStateOf(0) }
    val pagerState = rememberPagerState(initialPage = savedFilter, pageCount = { 3 })
    val isExpandedTwoPane = rememberIsLandscapeSplit()
    LaunchedEffect(pagerState, isExpandedTwoPane) {
        if (!isExpandedTwoPane) return@LaunchedEffect
        snapshotFlow { pagerState.isScrollInProgress to pagerState.settledPage }
            .distinctUntilChanged()
            .collect { (scrolling, settled) ->
                if (!scrolling) {
                    savedFilter = settled
                }
            }
    }
    val filter by remember(isExpandedTwoPane) {
        derivedStateOf { if (isExpandedTwoPane) pagerState.currentPage else savedFilter }
    }

    val gridStates = List(3) { index ->
        rememberSaveable(userId, index, saver = LazyStaggeredGridState.Saver) {
            LazyStaggeredGridState()
        }
    }
    val portraitColumns = rememberAdaptiveGridColumns().coerceAtLeast(1)

    val cardIndication = rememberCardPressIndication(ArtworkCardOuterShape, dark)
    val baseTitleStyle = rememberCouiTextStyle(CouiTextKind.ItemTitle)
    val baseSummaryStyle = rememberCouiTextStyle(CouiTextKind.ItemSummary)
    val cardTitleStyle = remember(baseTitleStyle, colors.title) {
        baseTitleStyle.copy(color = colors.title, textAlign = TextAlign.Start)
    }
    val cardSummaryStyle = remember(baseSummaryStyle, colors.summary) {
        baseSummaryStyle.copy(color = colors.summary, textAlign = TextAlign.Start)
    }
    val cardAccentSummaryStyle = remember(cardSummaryStyle, colors.accent) {
        cardSummaryStyle.copy(color = colors.accent)
    }

    val backdrop = rememberCouiBackdrop()
    // Flat sibling source for profile chips, external link pills, stats capsule, and SegmentedControl.
    val staticBackdrop = rememberCouiBackdrop()
    val effectDark = isDarkBackdrop(colors.background)
    val windowBackdrop = rememberCouiWindowBackdrop()
    val dialogMaterial = if (windowBackdrop != null) CouiDialogDefaults.material(dark) else null
    val density = LocalDensity.current
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val topBarRowHeight = 52.dp
    val topBarBottomDp = statusTop + topBarRowHeight
    val profileTopGap = 10.dp
    val collapseLeadPx = with(density) { 8.dp.toPx() }
    val topGapPx = with(density) { profileTopGap.toPx() }
    val windowSize = rememberWindowSizeDp()
    val profilePaneScroll = rememberScrollState()

    var nameRowTopPx by remember(userId) { mutableFloatStateOf(0f) }

    val showTopBarTitle by remember(collapseLeadPx, topGapPx, isExpandedTwoPane, gridStates) {
        derivedStateOf {
            if (isExpandedTwoPane) {
                nameRowTopPx > 0f && profilePaneScroll.value >= (nameRowTopPx - collapseLeadPx).coerceAtLeast(0f)
            } else {
                val activeGrid = gridStates[filter]
                activeGrid.firstVisibleItemIndex > 0 || (
                    nameRowTopPx > 0f &&
                        activeGrid.firstVisibleItemScrollOffset.toFloat() >= (nameRowTopPx + topGapPx - collapseLeadPx).coerceAtLeast(0f)
                    )
            }
        }
    }
    val topBarTitleProgress by animateFloatAsState(
        targetValue = if (showTopBarTitle) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.88f, stiffness = 460f),
        label = "authorTopBarTitle",
    )

    var pendingExternalLink by remember { mutableStateOf<AuthorLink?>(null) }
    var linkDialogVisible by remember { mutableStateOf(false) }

    fun handleExternalLinkRequest(link: AuthorLink) {
        when (val fanboxTarget = parseFanboxUrl(link.url)) {
            is FanboxLinkTarget.Creator -> onOpenFanboxCreator(fanboxTarget.creatorId)
            is FanboxLinkTarget.Post -> onOpenFanboxPost(fanboxTarget.postId)
            null -> {
                pendingExternalLink = link
                linkDialogVisible = true
            }
        }
    }
    var scrollTopActive by remember(userId) { mutableStateOf(false) }
    var autoScrollingToTop by remember(userId) { mutableStateOf(false) }

    val activeTopRow by remember(gridStates, portraitColumns) {
        derivedStateOf {
            val first = gridStates[filter].firstVisibleItemIndex
            if (first <= 0) -1 else (first - 1) / portraitColumns
        }
    }
    val headerCollapsed by remember(gridStates) {
        derivedStateOf { gridStates[filter].firstVisibleItemIndex > 0 }
    }
    LaunchedEffect(filter, activeTopRow, headerCollapsed, autoScrollingToTop) {
        if (autoScrollingToTop) {
            scrollTopActive = false
            if (activeTopRow <= 0 && !headerCollapsed) {
                autoScrollingToTop = false
            }
        } else if (!headerCollapsed || activeTopRow < 0) {
            scrollTopActive = false
        } else if (!scrollTopActive && activeTopRow >= 4) {
            scrollTopActive = true
        } else if (scrollTopActive && activeTopRow in 0..1) {
            scrollTopActive = false
        }
    }

    fun selectCategory(target: Int) {
        savedFilter = target
        if (isExpandedTwoPane) {
            scope.launch { pagerState.animateScrollToPage(target) }
        }
    }

    fun scrollAuthorToTop(targetPage: Int = filter) {
        autoScrollingToTop = true
        scrollTopActive = false
        scope.launch {
            try {
                val cols = if (isExpandedTwoPane) {
                    computeAdaptiveGridColumns(
                        availableWidth = (windowSize.width - AdaptiveTokens.AuthorPaneWidth).coerceAtLeast(320.dp),
                    )
                } else {
                    portraitColumns
                }
                smoothScrollStaggeredGridToTop(
                    gridState = gridStates[targetPage],
                    densityPx = density.density,
                    columns = cols,
                    firstGridItemIndex = 1,
                    headerItemKey = "top-anchor-$targetPage",
                )
            } finally {
                autoScrollingToTop = false
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(staticBackdrop)
                .background(colors.background),
        )
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(backdrop)
                .background(colors.background),
        ) {
            if (isExpandedTwoPane) {
                val rightPaneColumns = computeAdaptiveGridColumns(
                    availableWidth = (windowSize.width - AdaptiveTokens.AuthorPaneWidth).coerceAtLeast(320.dp),
                )
                Row(Modifier.fillMaxSize()) {
                    Column(
                        Modifier
                            .width(AdaptiveTokens.AuthorPaneWidth)
                            .fillMaxHeight()
                            .overscroll(rememberCouiOverscrollEffect())
                            .verticalScroll(profilePaneScroll)
                            .padding(
                                top = topBarBottomDp + profileTopGap,
                                bottom = navBottom + 24.dp,
                                start = 16.dp,
                                end = 8.dp,
                            ),
                    ) {
                        ProfileHeader(
                            userId = userId,
                            profile = profile,
                            bookmarksCount = bookmarksCount,
                            error = errorText,
                            isFollowed = isFollowed,
                            isFollowedPrivate = followPrivacy == true,
                            onToggleFollow = { requireSignedIn { engagement.toggleFollow(userId) } },
                            onFollowLongClick = if (!isSelf) {
                                { requireSignedIn { followVisibilityDialogVisible = true } }
                            } else {
                                null
                            },
                            onOpenFollowing = { onOpenProfileList(userId, "following") },
                            onOpenMyPixiv = { onOpenProfileList(userId, "mypixiv") },
                            onOpenBookmarks = { onOpenBookmarks(userId) },
                            backdrop = staticBackdrop,
                            dark = effectDark,
                            titleProgress = topBarTitleProgress,
                            onNameRowPositioned = { nameRowTopPx = it },
                            onRequestExternalLink = ::handleExternalLinkRequest,
                            onOpenImagePreview = onOpenImagePreview,
                            translation = translation,
                            translationConfig = settingsState.translationConfig,
                            fanboxCreator = uiState.fanboxCreator,
                            onOpenFanboxCreator = onOpenFanboxCreator,
                        )
                    }
                    HorizontalPager(
                        state = pagerState,
                        beyondViewportPageCount = 2,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) { pageFilter ->
                        val categoryState = uiState.categories[pageFilter]
                        AuthorWorksPage(
                            userId = userId,
                            pageFilter = pageFilter,
                            categoryState = categoryState,
                            gridState = gridStates[pageFilter],
                            navBottom = navBottom,
                            contentFilter = settingsState.contentFilter,
                            waterfallQuality = settingsState.waterfallQuality,
                            colors = colors,
                            dark = dark,
                            cardIndication = cardIndication,
                            titleStyle = cardTitleStyle,
                            summaryStyle = cardSummaryStyle,
                            accentSummaryStyle = cardAccentSummaryStyle,
                            staticBackdrop = staticBackdrop,
                            bookmarkedIllusts = bookmarkedIllusts,
                            bookmarkedNovels = bookmarkedNovels,
                            onToggleLike = { item ->
                                if (settingsState.session == null) {
                                    onLogin()
                                } else {
                                    engagement.toggleBookmark(
                                        entry = item.toFavoriteEntry(),
                                        fallbackBookmarked = item.isBookmarked,
                                    )
                                }
                            },
                            columns = rightPaneColumns,
                            topPadding = topBarBottomDp + 6.dp,
                            onLoadMore = { vm.loadMore(pageFilter) },
                            onRetry = { vm.retryCategory(pageFilter) },
                            onOpenWork = onOpenWork,
                        )
                    }
                }
            } else {
                key(savedFilter) {
                    val activeFilter = savedFilter
                    val categoryState = uiState.categories[activeFilter]
                    AuthorWorksPage(
                        userId = userId,
                        pageFilter = activeFilter,
                        categoryState = categoryState,
                        gridState = gridStates[activeFilter],
                        navBottom = navBottom + 64.dp,
                        contentFilter = settingsState.contentFilter,
                        waterfallQuality = settingsState.waterfallQuality,
                        colors = colors,
                        dark = dark,
                        cardIndication = cardIndication,
                        titleStyle = cardTitleStyle,
                        summaryStyle = cardSummaryStyle,
                        accentSummaryStyle = cardAccentSummaryStyle,
                        staticBackdrop = staticBackdrop,
                        bookmarkedIllusts = bookmarkedIllusts,
                        bookmarkedNovels = bookmarkedNovels,
                        onToggleLike = { item ->
                            if (settingsState.session == null) {
                                onLogin()
                            } else {
                                engagement.toggleBookmark(
                                    entry = item.toFavoriteEntry(),
                                    fallbackBookmarked = item.isBookmarked,
                                )
                            }
                        },
                        topPadding = topBarBottomDp + profileTopGap,
                        headerContent = {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Box(
                                    Modifier
                                        .widthIn(max = 640.dp)
                                        .fillMaxWidth(),
                                ) {
                                    ProfileHeader(
                                        userId = userId,
                                        profile = profile,
                                        bookmarksCount = bookmarksCount,
                                        error = errorText,
                                        isFollowed = isFollowed,
                                        isFollowedPrivate = followPrivacy == true,
                                        onToggleFollow = { requireSignedIn { engagement.toggleFollow(userId) } },
                                        onFollowLongClick = if (!isSelf) {
                                            { requireSignedIn { followVisibilityDialogVisible = true } }
                                        } else {
                                            null
                                        },
                                        onOpenFollowing = { onOpenProfileList(userId, "following") },
                                        onOpenMyPixiv = { onOpenProfileList(userId, "mypixiv") },
                                        onOpenBookmarks = { onOpenBookmarks(userId) },
                                        backdrop = staticBackdrop,
                                        dark = effectDark,
                                        titleProgress = topBarTitleProgress,
                                        onNameRowPositioned = { nameRowTopPx = it },
                                        onRequestExternalLink = ::handleExternalLinkRequest,
                                        onOpenImagePreview = onOpenImagePreview,
                                        translation = translation,
                                        translationConfig = settingsState.translationConfig,
                                        fanboxCreator = uiState.fanboxCreator,
                                        onOpenFanboxCreator = onOpenFanboxCreator,
                                    )
                                }
                                Text(
                                    text = stringResource(R.string.author_works_title),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                    modifier = Modifier
                                        .widthIn(max = 640.dp)
                                        .fillMaxWidth()
                                        .padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 0.dp),
                                )
                            }
                        },
                        onLoadMore = { vm.loadMore(activeFilter) },
                        onRetry = { vm.retryCategory(activeFilter) },
                        onOpenWork = onOpenWork,
                    )
                }
            }
        }

        if (showFullProfileError) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(colors.background),
            ) {
                RetryErrorState(
                    error = uiState.profileError,
                    onRetry = { vm.retryAll() },
                    backdrop = staticBackdrop,
                    fallbackMessage = stringResource(R.string.error_author_load_failed),
                )
            }
        }

        if (!isExpandedTwoPane && !showFullProfileError) {
            val navItems = listOf(
                CouiNavigationItem(
                    title = stringResource(R.string.filter_illust),
                    icon = CouiIcons.Outlined.Photo,
                    selectedIcon = CouiIcons.Filled.Photo,
                ),
                CouiNavigationItem(
                    title = stringResource(R.string.filter_manga),
                    icon = CouiIcons.Outlined.Album,
                    selectedIcon = CouiIcons.Filled.Album,
                ),
                CouiNavigationItem(
                    title = stringResource(R.string.filter_novel),
                    icon = CouiIcons.Filled.BookOpen,
                    selectedIcon = CouiIcons.Filled.BookOpen,
                ),
            )
            TabActionBar(
                backdrop = backdrop,
                items = navItems,
                selectedIndex = filter,
                onSelection = { target -> selectCategory(target) },
                onDoubleTap = { target -> scrollAuthorToTop(target) },
                primaryVisible = settingsState.bottomBarScrollToTop && scrollTopActive && !autoScrollingToTop,
                primaryDescription = stringResource(R.string.action_scroll_to_top),
                onPrimaryClick = { scrollAuthorToTop(filter) },
                primaryOnLeft = settingsState.leftHanded,
                dark = effectDark,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        val authorUrl = "https://www.pixiv.net/users/$userId"
        val shareText = ShareFormatter.formatAuthor(
            template = settingsState.authorShareFormat,
            userName = profile?.name?.takeIf { it.isNotBlank() } ?: stringResource(R.string.author_title, userId),
            userId = profile?.id?.takeIf { it.isNotBlank() } ?: userId,
            url = authorUrl,
            fallbackTemplate = stringResource(R.string.share_format_default_author),
        )
        AuthorTopBar(
            backdrop = backdrop,
            dark = effectDark,
            title = profile?.name ?: stringResource(R.string.author_title, userId),
            backgroundColor = colors.background,
            filter = filter,
            onSelectFilter = { target -> selectCategory(target) },
            showFloatingSwitcher = isExpandedTwoPane,
            leftHanded = settingsState.leftHanded,
            titleProgress = topBarTitleProgress,
            showFollowActions = !isSelf,
            isFollowed = isFollowed,
            isFollowedPrivate = followPrivacy,
            onFollowWithVisibility = { makePrivate ->
                requireSignedIn { engagement.followWithVisibility(userId, makePrivate) }
            },
            onUnfollow = { requireSignedIn { engagement.toggleFollow(userId) } },
            onBack = onBack,
            onOpenBrowser = { openExternalUrl(context, authorUrl) },
            onCopyLink = {
                copyPlainText(context, "pixiv", authorUrl, resources.getString(R.string.detail_link_copied))
            },
            onShare = {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, shareText)
                }
                context.startActivity(Intent.createChooser(send, null))
            },
        )
    }

    VisibilityChoiceDialog(
        visible = followVisibilityDialogVisible,
        title = stringResource(R.string.author_follow_visibility_title),
        message = stringResource(R.string.author_follow_visibility_message),
        publicLabel = stringResource(R.string.author_follow_public),
        privateLabel = stringResource(R.string.author_follow_private),
        removeLabel = stringResource(R.string.author_unfollow),
        isActive = isFollowed,
        isPrivate = followPrivacy,
        dark = dark,
        colors = colors,
        material = dialogMaterial,
        backdrop = windowBackdrop,
        onDismiss = { followVisibilityDialogVisible = false },
        onSelectPublic = {
            followVisibilityDialogVisible = false
            requireSignedIn { engagement.followWithVisibility(userId, makePrivate = false) }
        },
        onSelectPrivate = {
            followVisibilityDialogVisible = false
            requireSignedIn { engagement.followWithVisibility(userId, makePrivate = true) }
        },
        onRemove = {
            followVisibilityDialogVisible = false
            if (isFollowed) {
                requireSignedIn { engagement.toggleFollow(userId) }
            }
        },
    )

    pendingExternalLink?.let { link ->
        ExternalLinkConfirmDialog(
            visible = linkDialogVisible,
            url = link.url,
            dark = dark,
            colors = colors,
            material = dialogMaterial,
            backdrop = windowBackdrop,
            onDismiss = { linkDialogVisible = false },
            onCopyUrl = {
                copyPlainText(context, "author_link", link.url, resources.getString(R.string.detail_link_copied))
                linkDialogVisible = false
            },
            onOpenUrl = {
                linkDialogVisible = false
                openExternalUrl(context, link.url)
            },
        )
    }
}

@Composable
private fun AuthorWorksPage(
    userId: String,
    pageFilter: Int,
    categoryState: AuthorCategoryState,
    gridState: LazyStaggeredGridState,
    navBottom: Dp,
    contentFilter: ContentFilter,
    waterfallQuality: ImageQuality,
    colors: com.itos.coui.layout.CouiPageColors,
    dark: Boolean,
    cardIndication: androidx.compose.foundation.IndicationNodeFactory,
    titleStyle: TextStyle,
    summaryStyle: TextStyle,
    accentSummaryStyle: TextStyle,
    staticBackdrop: CouiBackdrop,
    bookmarkedIllusts: Map<String, Boolean>,
    bookmarkedNovels: Map<String, Boolean>,
    onToggleLike: (SearchItem) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onOpenWork: (String, String) -> Unit,
    columns: Int = rememberAdaptiveGridColumns(),
    topPadding: Dp = 0.dp,
    horizontalContentPadding: Dp = 16.dp,
    headerContent: (@Composable () -> Unit)? = null,
) {
    val appContext = LocalContext.current
    val pageOverscroll = rememberCouiOverscrollEffect()
    val cardTextMeasurer = rememberTextMeasurer(cacheSize = 64)
    val visibleWorks = remember(categoryState.items, contentFilter) {
        categoryState.items.filterNot { contentFilter.shouldHide(it.xRestrict, it.aiType, it.tags) }
    }
    val isLoading = categoryState.loading
    val isEnded = categoryState.ended
    val latestWorks by rememberUpdatedState(visibleWorks)
    val latestLoading by rememberUpdatedState(isLoading)
    val latestEnded by rememberUpdatedState(isEnded)

    LaunchedEffect(gridState, userId, pageFilter, waterfallQuality) {
        val enqueuedUrls = HashSet<String>(96)
        val activePreloads = ArrayDeque<Pair<Int, Disposable>>(24)
        snapshotFlow {
            val visibleInfo = gridState.layoutInfo.visibleItemsInfo
            val first = visibleInfo.firstOrNull()?.index ?: 0
            val last = visibleInfo.lastOrNull()?.index ?: 0
            first to last
        }
            .distinctUntilChanged()
            .collectLatest { (firstIndex, lastIndex) ->
                while (activePreloads.isNotEmpty() && activePreloads.first().first < firstIndex - 2) {
                    activePreloads.removeFirst().second.dispose()
                }
                val list = latestWorks
                if (list.isEmpty()) return@collectLatest
                delay(65L)
                if (enqueuedUrls.size > 240) enqueuedUrls.clear()
                val start = (lastIndex + 1).coerceAtLeast(0)
                val end = (lastIndex + 9).coerceAtMost(list.size)
                if (start >= end) return@collectLatest
                val loader = appContext.imageLoader
                val maxDecode = waterfallMaxDecodeSizePx(waterfallQuality)
                for (i in start until end) {
                    val item = list[i]
                    if (item.thumbUrl.isBlank() && item.fullUrl.isBlank()) continue
                    val url = resolveWaterfallThumbUrl(item.thumbUrl, item.fullUrl, waterfallQuality)
                    if (url.isBlank() || !enqueuedUrls.add(url)) continue
                    val reqBuilder = ImageRequest.Builder(appContext)
                        .data(url)
                        .allowRgb565(waterfallQuality != ImageQuality.ORIGINAL)
                        .precision(Precision.INEXACT)
                    if (maxDecode > 0) reqBuilder.size(Size(maxDecode, maxDecode))
                    val disposable = loader.enqueue(reqBuilder.build())
                    activePreloads.addLast(i to disposable)
                }
            }
    }

    LaunchedEffect(gridState, userId, pageFilter) {
        snapshotFlow {
            if (latestWorks.isEmpty() || latestLoading || latestEnded) {
                false
            } else {
                val info = gridState.layoutInfo
                val total = info.totalItemsCount
                val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
                total > 1 && lastVisible >= (total - 16).coerceAtLeast(0)
            }
        }
            .distinctUntilChanged()
            .filter { it }
            .collect { onLoadMore() }
    }

    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Fixed(columns),
        state = gridState,
        overscrollEffect = pageOverscroll,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = horizontalContentPadding,
            end = horizontalContentPadding,
            top = topPadding,
            bottom = 24.dp + navBottom,
        ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalItemSpacing = 12.dp,
    ) {
        // Keep a permanent non-zero index-0 anchor so LazyVerticalStaggeredGrid never anchors
        // onto the footer during initial load and always reports canScrollBackward == false at top.
        item(span = StaggeredGridItemSpan.FullLine, key = "top-anchor-$pageFilter") {
            if (headerContent != null) {
                headerContent()
            } else {
                Spacer(Modifier.fillMaxWidth().height(1.dp))
            }
        }

        if (visibleWorks.isEmpty() && !isLoading && categoryState.error != null) {
            item(span = StaggeredGridItemSpan.FullLine, key = "error-$pageFilter") {
                RetryErrorState(
                    error = categoryState.error,
                    onRetry = onRetry,
                    fillScreen = false,
                    modifier = Modifier.padding(
                        top = if (headerContent != null) 32.dp else 64.dp,
                        bottom = 32.dp,
                    ),
                )
            }
        } else if (visibleWorks.isEmpty() && !isLoading) {
            item(span = StaggeredGridItemSpan.FullLine, key = "empty-$pageFilter") {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(
                            top = if (headerContent != null) 48.dp else 112.dp,
                            bottom = 48.dp,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.home_category_empty),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                }
            }
        } else {
            items(
                items = visibleWorks,
                key = { "${it.category}-${it.id}" },
                contentType = { if (it.category == SearchCategory.NOVEL) "novel" else "artwork" },
            ) { item ->
                val liked = resolveCardLiked(item, bookmarkedIllusts, bookmarkedNovels)
                ArtworkCard(
                    item = item,
                    showAuthor = false,
                    contentFilter = contentFilter,
                    imageQuality = waterfallQuality,
                    colors = colors,
                    dark = dark,
                    cardIndication = cardIndication,
                    titleStyle = titleStyle,
                    summaryStyle = summaryStyle,
                    accentSummaryStyle = accentSummaryStyle,
                    backdrop = staticBackdrop,
                    isLiked = liked,
                    textMeasurer = cardTextMeasurer,
                    onToggleLike = { onToggleLike(item) },
                    onClick = {
                        val kind = if (item.category == SearchCategory.NOVEL) {
                            "novel"
                        } else {
                            "illust"
                        }
                        onOpenWork(kind, item.id)
                    },
                )
            }
        }

        item(span = StaggeredGridItemSpan.FullLine, key = "author-footer-$pageFilter") {
            if (visibleWorks.isNotEmpty() && categoryState.error != null && !isLoading) {
                RetryErrorState(
                    error = categoryState.error,
                    onRetry = onRetry,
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
                            isLoading -> stringResource(R.string.search_loading)
                            isEnded && visibleWorks.isNotEmpty() -> stringResource(R.string.search_end)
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

@Composable
private fun AuthorTopBar(
    backdrop: CouiBackdrop,
    dark: Boolean,
    title: String,
    backgroundColor: Color,
    filter: Int,
    onSelectFilter: (Int) -> Unit,
    showFloatingSwitcher: Boolean,
    leftHanded: Boolean,
    titleProgress: Float,
    showFollowActions: Boolean,
    isFollowed: Boolean,
    isFollowedPrivate: Boolean?,
    onFollowWithVisibility: (Boolean) -> Unit,
    onUnfollow: () -> Unit,
    onBack: () -> Unit,
    onOpenBrowser: () -> Unit,
    onCopyLink: () -> Unit,
    onShare: () -> Unit,
) {
    val barColors = CouiTopAppBarDefaults.colors(dark = CouiTheme.isDark)
    val density = LocalDensity.current
    val topRisePx = with(density) { 12.dp.toPx() }
    var menuExpanded by remember { mutableStateOf(false) }
    val resolvedAlpha = titleProgress.coerceIn(0f, 1f)
    val floatingSwitcher: @Composable () -> Unit = {
        FloatingSegmentedControl(
            labels = listOf(
                stringResource(R.string.filter_illust),
                stringResource(R.string.filter_manga),
                stringResource(R.string.filter_novel),
            ),
            selectedIndex = filter,
            onSelected = onSelectFilter,
            backdrop = backdrop,
            dark = dark,
        )
    }
    TopAppBarSurface(
        modifier = Modifier.movingHeader().fillMaxWidth(),
        backdrop = backdrop,
        fadeHeight = 72.dp,
        bottomExtension = 8.dp,
        backgroundAlpha = 1f,
        gradientColor = backgroundColor,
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
                onClick = onBack,
                backdrop = backdrop,
                dark = dark,
                blurRadius = 20f,
            )
            val switcherAtStart = if (androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl) {
                !leftHanded
            } else {
                leftHanded
            }
            if (showFloatingSwitcher && switcherAtStart) {
                Spacer(Modifier.width(8.dp))
                floatingSwitcher()
            }
            Spacer(Modifier.width(4.dp))
            BasicText(
                text = title,
                style = TextStyle(
                    color = barColors.titleColor,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp)
                    .graphicsLayer {
                        alpha = resolvedAlpha
                        translationY = (1f - resolvedAlpha) * topRisePx
                    },
            )
            if (showFloatingSwitcher && !switcherAtStart) {
                floatingSwitcher()
                Spacer(Modifier.width(8.dp))
            }
            Box {
                CircleTopBarButton(
                    icon = CouiIcons.Filled.More,
                    contentDescription = stringResource(R.string.action_more),
                    onClick = { menuExpanded = true },
                    backdrop = backdrop,
                    dark = dark,
                    blurRadius = 20f,
                )
                val followMenuItems = if (showFollowActions) {
                    buildVisibilityMenuItems(
                        isActive = isFollowed,
                        isPrivate = isFollowedPrivate,
                        addPublicLabel = stringResource(R.string.author_follow_action),
                        addPrivateLabel = stringResource(R.string.author_follow_private),
                        switchPublicLabel = stringResource(R.string.author_make_follow_public),
                        switchPrivateLabel = stringResource(R.string.author_make_follow_private),
                        removeLabel = stringResource(R.string.author_unfollow),
                        dividerBefore = true,
                    )
                } else {
                    emptyList()
                }
                Menu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    showSelectionCheckmark = true,
                    headerText = stringResource(R.string.search_menu_category_header),
                    headerTextAlign = TextAlign.Start,
                    modifier = Modifier.widthIn(min = 168.dp),
                    offset = DpOffset(0.dp, 8.dp),
                    items = listOf(
                        CouiMenuItem(
                            value = 0,
                            text = stringResource(R.string.filter_illust),
                            selected = filter == 0,
                        ),
                        CouiMenuItem(
                            value = 1,
                            text = stringResource(R.string.filter_manga),
                            selected = filter == 1,
                        ),
                        CouiMenuItem(
                            value = 2,
                            text = stringResource(R.string.filter_novel),
                            selected = filter == 2,
                        ),
                    ) + followMenuItems + listOf(
                        CouiMenuItem(
                            value = 3,
                            text = stringResource(R.string.detail_open_browser),
                            dividerBefore = true,
                        ),
                        CouiMenuItem(value = 4, text = stringResource(R.string.detail_copy_link)),
                        CouiMenuItem(value = 5, text = stringResource(R.string.detail_action_share)),
                    ),
                    onItemClick = touchSelection { item ->
                        menuExpanded = false
                        when (item.value) {
                            in 0..2 -> onSelectFilter(item.value)
                            MENU_VISIBILITY_PUBLIC -> onFollowWithVisibility(false)
                            MENU_VISIBILITY_PRIVATE -> onFollowWithVisibility(true)
                            MENU_VISIBILITY_REMOVE -> onUnfollow()
                            3 -> onOpenBrowser()
                            4 -> onCopyLink()
                            5 -> onShare()
                        }
                    },
                )
            }
        }
    }
}
