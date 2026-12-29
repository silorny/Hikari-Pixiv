/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package moe.huiguang.pixiv.ui.search

import android.content.Intent
import com.itos.coui.shape.CouiCapsuleShape
import moe.huiguang.pixiv.design.components.movingHeader
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.overscroll
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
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
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Group
import com.itos.coui.layout.rememberCouiImeInsets
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.navigation.CouiNavigationItem
import com.itos.coui.scroll.CouiOverscrollEffect
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.text.rememberCouiTextStyle
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.TopAppBarSurface
import java.text.NumberFormat
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.touchSelection
import moe.huiguang.pixiv.nav.ArtworkWindowTransition
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.SearchAiFilter
import moe.huiguang.pixiv.data.model.SearchBookmarkPresets
import moe.huiguang.pixiv.data.model.SearchCategory
import moe.huiguang.pixiv.data.model.SearchDateRange
import moe.huiguang.pixiv.data.model.SearchItem
import moe.huiguang.pixiv.ui.tags.canRepresentTag
import moe.huiguang.pixiv.data.model.HistoryEntry
import moe.huiguang.pixiv.data.model.SearchMode
import moe.huiguang.pixiv.data.model.SearchRatingFilter
import moe.huiguang.pixiv.data.model.SearchSortOrder
import moe.huiguang.pixiv.data.model.TagEncyclopediaKind
import moe.huiguang.pixiv.data.model.TagMetadata
import moe.huiguang.pixiv.data.model.UserSearchItem
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.net.TranslationConfig
import moe.huiguang.pixiv.data.net.TranslationScope
import moe.huiguang.pixiv.data.net.TranslationService
import moe.huiguang.pixiv.data.repo.EngagementRepository
import moe.huiguang.pixiv.data.search.MultiTagQuery
import moe.huiguang.pixiv.data.model.ShareFormatter
import moe.huiguang.pixiv.data.search.SearchIntent
import moe.huiguang.pixiv.data.search.SearchIntentParser
import moe.huiguang.pixiv.data.store.ContentFilter
import moe.huiguang.pixiv.data.store.ImageQuality
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.AdaptiveTokens
import moe.huiguang.pixiv.design.CenteredReadableBox
import moe.huiguang.pixiv.design.WindowWidthTier
import moe.huiguang.pixiv.design.rememberAdaptiveGridColumns
import moe.huiguang.pixiv.design.rememberIsLandscapeSplit
import moe.huiguang.pixiv.design.rememberWindowWidthTier
import moe.huiguang.pixiv.design.components.resolveCardLiked
import moe.huiguang.pixiv.design.components.toFavoriteEntry
import moe.huiguang.pixiv.design.components.ArtworkCard
import moe.huiguang.pixiv.design.components.ArtworkCardOuterShape
import moe.huiguang.pixiv.design.components.CircleTopBarButton
import moe.huiguang.pixiv.design.components.FloatingArcLoadingSpinner
import moe.huiguang.pixiv.design.components.FloatingSegmentedControl
import moe.huiguang.pixiv.design.components.GlowChip
import moe.huiguang.pixiv.design.components.PrimaryButton
import moe.huiguang.pixiv.design.components.RetryErrorState
import moe.huiguang.pixiv.design.components.RetryableImage
import moe.huiguang.pixiv.design.components.TabActionBar
import moe.huiguang.pixiv.design.components.UserCard
import moe.huiguang.pixiv.design.components.TagButton
import moe.huiguang.pixiv.design.components.WaterfallSkeleton
import moe.huiguang.pixiv.design.components.isDarkBackdrop
import moe.huiguang.pixiv.design.components.listMaxDecodeSizePx
import moe.huiguang.pixiv.design.components.rememberCardPressIndication
import moe.huiguang.pixiv.design.components.resolveListThumbUrl
import moe.huiguang.pixiv.design.components.resolveWaterfallThumbUrl
import moe.huiguang.pixiv.design.components.waterfallMaxDecodeSizePx
import moe.huiguang.pixiv.design.shape.CachedCouiShape
import moe.huiguang.pixiv.nav.Route
import moe.huiguang.pixiv.nav.toRoute
import moe.huiguang.pixiv.ui.common.ExternalLinkConfirmDialog
import moe.huiguang.pixiv.ui.common.TranslationPillButton
import moe.huiguang.pixiv.ui.common.openExternalUrl
import moe.huiguang.pixiv.ui.common.rememberInlineTranslation
import moe.huiguang.pixiv.ui.common.smoothScrollListToTop
import moe.huiguang.pixiv.ui.common.smoothScrollStaggeredGridToTop
import moe.huiguang.pixiv.ui.common.toggleBlockedTagWithToast
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.dialog.CouiDialogDefaults

private const val MAX_AUTO_LOAD_EMPTY_WAVES = 2
private const val MAX_BOOKMARK_AUTO_LOAD_EMPTY_WAVES = 1
private const val MAX_IDLE_AUTO_FILL_WAVES = 1
private val TagCardOuterRadius = 28.dp
private val TagCardPadding = 12.dp
private val TagCoverInnerRadius = 16.dp // Concentric with outer card AND 32dp pill button (28 - 12 == 16)
private val TagCardShape = CachedCouiShape(TagCardOuterRadius, 3f)
private val TagCoverShape = CachedCouiShape(TagCoverInnerRadius, 3f)

/**
 * Search results: 插画 / 漫画 / 小说 / 作者 (unified across keyword & tag modes).
 *
 * Work categories render as a paged staggered grid; 作者 renders as a paged list
 * of [UserCard]s. Every filter tab preserves its own scroll state.
 */
@Composable
fun SearchResultsScreen(
    query: String,
    mode: SearchMode,
    api: PixivApi,
    cache: SearchResultsCache,
    settings: SettingsStore,
    engagement: EngagementRepository? = null,
    translation: TranslationService? = null,
    onBack: () -> Unit,
    onOpenWork: (SearchItem) -> Unit,
    onOpenAuthor: (String) -> Unit,
    onLogin: () -> Unit,
    onOpenRoute: (Route) -> Unit = {},
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val settingsState by settings.state.collectAsState()
    val sessionId = settingsState.session?.userId
    val bookmarkedIllusts by engagement?.bookmarkedIllusts?.collectAsState()
        ?: remember { mutableStateOf(emptyMap()) }
    val bookmarkedNovels by engagement?.bookmarkedNovels?.collectAsState()
        ?: remember { mutableStateOf(emptyMap()) }
    val overscroll = rememberCouiOverscrollEffect()
    val scope = rememberCoroutineScope()
    var optionsMenuOpen by remember { mutableStateOf(false) }

    var filter by rememberSaveable { mutableIntStateOf(0) }
    val isLandscapeSplit = rememberIsLandscapeSplit()
    val adaptiveColumns = rememberAdaptiveGridColumns().coerceAtLeast(1)
    val contentFilter = settingsState.contentFilter
    val waterfallQuality = settingsState.waterfallQuality
    val pagerState = rememberPagerState(initialPage = filter.coerceIn(0, 3), pageCount = { 4 })
    var selectedTab by rememberSaveable { mutableIntStateOf(filter.coerceIn(0, 3)) }
    val gridStates = List(3) { rememberLazyStaggeredGridState() }
    val userListState = rememberLazyListState()
    val activeFilter = pagerState.currentPage

    val vm: SearchResultsViewModel = viewModel(key = "search-${mode.name}-$query") {
        SearchResultsViewModel(
            query = query,
            mode = mode,
            api = api,
            cache = cache,
            initialSortOrder = settingsState.searchSortOrder,
            initialRatingFilter = settingsState.searchRatingFilter,
            initialDateRange = settingsState.searchDateRange,
            initialAiFilter = settingsState.searchAiFilter,
            initialMinBookmarks = settingsState.searchMinBookmarks,
            initialWorkFilter = if (mode.tagScope) {
                contentFilter.withoutBlockedTag(query)
            } else {
                contentFilter
            },
        )
    }
    val uiState by vm.uiState.collectAsState()
    // Fetch immediately, but avoid composing a cold waterfall during window motion.
    val activity = LocalActivity.current
    val pendingOpen = remember(vm, activity) {
        if (activity != null && mode != SearchMode.KEYWORD && uiState.streams[SearchStreamSlot.ILLUST]?.items.isNullOrEmpty()) {
            ArtworkWindowTransition.pendingOpen(activity)
        } else null
    }
    var opening by remember(pendingOpen) { mutableStateOf(pendingOpen != null) }
    LaunchedEffect(pendingOpen) {
        if (pendingOpen != null) {
            withTimeoutOrNull(750L) { pendingOpen.await() }
            opening = false
        }
    }
    val activeQuery = uiState.query
    val activeMode = uiState.mode
    val isTagMode = activeMode.tagScope
    val activeWorkFilter = if (isTagMode) contentFilter.withoutBlockedTag(activeQuery) else contentFilter
    val sortOrder = uiState.sortOrder
    val ratingFilter = uiState.ratingFilter
    val dateRange = uiState.dateRange
    val aiFilter = uiState.aiFilter
    val minBookmarks = uiState.minBookmarks
    val userState = uiState.users
    val tagMetadata = uiState.tagMetadata
    val metadataLoading = uiState.metadataLoading

    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    val tokenizedState = rememberSaveable(activeQuery, activeMode, saver = TokenizedSearchState.Saver) {
        TokenizedSearchState(TokenizedSearchSnapshot.fromExistingQuery(activeQuery, activeMode), activeMode)
    }
    var inlineSearchModeOverride by rememberSaveable(activeQuery) { mutableStateOf<SearchMode?>(null) }
    var searchFocusPending by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val isCompoundTag = activeMode != SearchMode.KEYWORD && MultiTagQuery.isCompoundTagQuery(activeQuery)
    val visit = remember(activeQuery, activeMode) { singleTagVisit(activeQuery, activeMode) }
    if (visit != null) {
        var recordedAt by rememberSaveable(activeQuery, activeMode) { mutableStateOf<Long?>(null) }
        val works = uiState.streams[SearchStreamSlot.ILLUST]?.items.orEmpty()
        val cover = remember(tagMetadata, works, activeWorkFilter) {
            tagMetadata?.officialCoverUrl?.takeIf { it.isNotBlank() }
                ?: works.firstOrNull { it.canRepresentTag(activeWorkFilter) }?.thumbUrl.orEmpty()
        }
        LaunchedEffect(visit, cover) {
            val at = recordedAt
            if (at == null) {
                settings.addHistory(visit.copy(thumbUrl = cover))
                recordedAt = visit.at
            } else if (cover.isNotBlank()) {
                settings.updateTagHistoryCover(visit.pid, at, cover)
            }
        }
    }
    val inlineAutocompleteMode = inlineSearchModeOverride ?: activeMode
    val committedTokens = tokenizedState.tokens
    val effectiveAutocompleteMode = if (committedTokens.isNotEmpty()) {
        SearchMode.TAG
    } else {
        inlineAutocompleteMode
    }
    val autocomplete = rememberSearchAutocompleteController(
        draftInput = tokenizedState.draftText,
        committedTokens = committedTokens,
        mode = effectiveAutocompleteMode,
        enabled = searchExpanded,
        api = api,
        settingsState = settingsState,
        relatedWorks = uiState.streams[vm.slotForTab(activeFilter) ?: SearchStreamSlot.ILLUST]?.items.orEmpty(),
    )
    val closeInlineSearch = {
        searchExpanded = false
        searchFocusPending = false
        inlineSearchModeOverride = null
        // Keep the outgoing selection intact. editQuery restores the saved query on re-entry.
        keyboard?.hide()
        focusManager.clearFocus(force = true)
        Unit
    }
    BackHandler(enabled = searchExpanded, onBack = closeInlineSearch)

    LaunchedEffect(activeWorkFilter) {
        vm.updateWorkFilter(activeWorkFilter)
    }
    LaunchedEffect(activeFilter) {
        vm.ensureTabLoaded(activeFilter)
    }
    LaunchedEffect(activeFilter, sessionId) {
        if (sessionId != null) {
            vm.onUserSignedInOnTab(activeFilter)
        }
    }

    fun resetAllScrollsToTop() {
        gridStates.forEach { state ->
            if (state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 0) {
                scope.launch { state.scrollToItem(0) }
            }
        }
        if (userListState.firstVisibleItemIndex > 0 || userListState.firstVisibleItemScrollOffset > 0) {
            scope.launch { userListState.scrollToItem(0) }
        }
    }

    fun submitInlineSearch(
        overrideQuery: String? = null,
        overrideMode: SearchMode? = null,
    ) {
        val snapshot = tokenizedState.snapshot
        val raw = overrideQuery ?: snapshot.combinedQuery()
        val intent = SearchIntentParser.parse(raw) ?: return
        val resolvedMode = if (snapshot.tokens.isNotEmpty()) tokenizedState.scope else overrideMode
            ?: inlineSearchModeOverride
            ?: activeMode
        keyboard?.hide()
        focusManager.clearFocus(force = true)
        searchExpanded = false
        searchFocusPending = false
        inlineSearchModeOverride = null
        when (intent) {
            is SearchIntent.Text -> {
                if (intent.query == activeQuery && resolvedMode == activeMode) return
                settings.addSearchHistory(intent.query, resolvedMode)
                vm.switchQuery(
                    newQuery = intent.query,
                    newMode = resolvedMode,
                    activeTab = activeFilter,
                    updatedWorkFilter = if (resolvedMode.tagScope) {
                        contentFilter.withoutBlockedTag(intent.query)
                    } else {
                        contentFilter
                    },
                )
                resetAllScrollsToTop()
            }

            is SearchIntent.Tag -> {
                if (activeMode == SearchMode.TAG && intent.tag == activeQuery) return
                settings.addSearchHistory(intent.tag, SearchMode.TAG)
                vm.switchQuery(
                    newQuery = intent.tag,
                    newMode = SearchMode.TAG,
                    activeTab = activeFilter,
                    updatedWorkFilter = contentFilter.withoutBlockedTag(intent.tag),
                )
                resetAllScrollsToTop()
            }

            is SearchIntent.Direct,
            is SearchIntent.Series,
            is SearchIntent.Pixivision,
            is SearchIntent.FanboxCreator,
            is SearchIntent.FanboxPost -> {
                tokenizedState.initFromExisting(activeQuery, activeMode)
                onOpenRoute(intent.toRoute(resolvedMode))
            }
        }
    }

    fun editQuery(clear: Boolean = false) {
        inlineSearchModeOverride = activeMode
        tokenizedState.initFromExisting(activeQuery, activeMode)
        if (clear) tokenizedState.clearAll()
        searchExpanded = true
        searchFocusPending = true
    }

    fun updateTags(updated: String, target: SearchMode = activeMode) {
        if (updated.isBlank()) return editQuery(clear = true)
        vm.switchQuery(
            newQuery = updated,
            newMode = target,
            activeTab = pagerState.currentPage,
            updatedWorkFilter = if (target.tagScope) contentFilter.withoutBlockedTag(updated) else contentFilter,
        )
        resetAllScrollsToTop()
    }

    fun resetWorkGridsToTop() {
        gridStates.forEach { state ->
            if (state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 0) {
                scope.launch { state.scrollToItem(0) }
            }
        }
    }

    fun resetSearchFilters() {
        val currentTab = pagerState.currentPage
        settings.setSearchSortOrder(SearchSortOrder.NEWEST)
        settings.setSearchRatingFilter(SearchRatingFilter.ALL)
        settings.setSearchDateRange(SearchDateRange.ALL)
        settings.setSearchAiFilter(SearchAiFilter.ALL)
        settings.setSearchMinBookmarks(0)
        vm.updateFilters(
            sortOrder = SearchSortOrder.NEWEST,
            ratingFilter = SearchRatingFilter.ALL,
            dateRange = SearchDateRange.ALL,
            aiFilter = SearchAiFilter.ALL,
            minBookmarks = 0,
            activeTab = currentTab,
        )
        resetWorkGridsToTop()
    }

    fun applySearchMenuOption(value: Int) {
        // Read the visible tab when the persistent menu commits the selection.
        val currentTab = pagerState.currentPage
        when (value) {
            10 -> {
                settings.setSearchSortOrder(SearchSortOrder.NEWEST)
                vm.updateFilters(sortOrder = SearchSortOrder.NEWEST, activeTab = currentTab)
                resetWorkGridsToTop()
            }
            11 -> {
                settings.setSearchSortOrder(SearchSortOrder.OLDEST)
                vm.updateFilters(sortOrder = SearchSortOrder.OLDEST, activeTab = currentTab)
                resetWorkGridsToTop()
            }
            12 -> {
                settings.setSearchSortOrder(SearchSortOrder.POPULAR)
                vm.updateFilters(sortOrder = SearchSortOrder.POPULAR, activeTab = currentTab)
                resetWorkGridsToTop()
            }
            in 100..(100 + SearchBookmarkPresets.size) -> {
                val targetMin = if (value == 100) 0 else SearchBookmarkPresets[value - 101]
                settings.setSearchMinBookmarks(targetMin)
                vm.updateFilters(minBookmarks = targetMin, activeTab = currentTab)
                resetWorkGridsToTop()
            }
            20 -> {
                settings.setSearchRatingFilter(SearchRatingFilter.ALL)
                vm.updateFilters(ratingFilter = SearchRatingFilter.ALL, activeTab = currentTab)
                resetWorkGridsToTop()
            }
            21 -> {
                settings.setSearchRatingFilter(SearchRatingFilter.SAFE)
                vm.updateFilters(ratingFilter = SearchRatingFilter.SAFE, activeTab = currentTab)
                resetWorkGridsToTop()
            }
            22 -> {
                settings.setSearchRatingFilter(SearchRatingFilter.R18)
                vm.updateFilters(ratingFilter = SearchRatingFilter.R18, activeTab = currentTab)
                resetWorkGridsToTop()
            }
            70 -> {
                val nextAi = if (aiFilter == SearchAiFilter.ONLY_AI) {
                    SearchAiFilter.ALL
                } else {
                    SearchAiFilter.ONLY_AI
                }
                settings.setSearchAiFilter(nextAi)
                vm.updateFilters(aiFilter = nextAi, activeTab = currentTab)
                resetWorkGridsToTop()
            }
            71 -> {
                val nextAi = if (aiFilter == SearchAiFilter.HIDE_AI) {
                    SearchAiFilter.ALL
                } else {
                    SearchAiFilter.HIDE_AI
                }
                settings.setSearchAiFilter(nextAi)
                vm.updateFilters(aiFilter = nextAi, activeTab = currentTab)
                resetWorkGridsToTop()
            }
            40 -> {
                settings.setSearchDateRange(SearchDateRange.ALL)
                vm.updateFilters(dateRange = SearchDateRange.ALL, activeTab = currentTab)
                resetWorkGridsToTop()
            }
            41 -> {
                settings.setSearchDateRange(SearchDateRange.LAST_WEEK)
                vm.updateFilters(dateRange = SearchDateRange.LAST_WEEK, activeTab = currentTab)
                resetWorkGridsToTop()
            }
            42 -> {
                settings.setSearchDateRange(SearchDateRange.LAST_MONTH)
                vm.updateFilters(dateRange = SearchDateRange.LAST_MONTH, activeTab = currentTab)
                resetWorkGridsToTop()
            }
            43 -> {
                settings.setSearchDateRange(SearchDateRange.LAST_YEAR)
                vm.updateFilters(dateRange = SearchDateRange.LAST_YEAR, activeTab = currentTab)
                resetWorkGridsToTop()
            }
            50 -> {
                vm.refreshTab(currentTab)
                if (currentTab == 3) {
                    if (userListState.firstVisibleItemIndex > 0 || userListState.firstVisibleItemScrollOffset > 0) {
                        scope.launch { userListState.scrollToItem(0) }
                    }
                } else {
                    val idx = currentTab.coerceIn(0, 2)
                    if (gridStates[idx].firstVisibleItemIndex > 0 || gridStates[idx].firstVisibleItemScrollOffset > 0) {
                        scope.launch { gridStates[idx].scrollToItem(0) }
                    }
                }
            }
        }
    }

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

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.isScrollInProgress to pagerState.settledPage }
            .distinctUntilChanged()
            .collect { (scrolling, settled) ->
                filter = settled
                if (!scrolling) {
                    selectedTab = settled
                }
            }
    }

    val trimmedQuery = activeQuery.trim()
    val isTagFavorited = settingsState.favoriteTags.any { it.trim().equals(trimmedQuery, ignoreCase = true) }
    val isTagBlocked = settingsState.blockedTags.any { it.trim().equals(trimmedQuery, ignoreCase = true) }

    fun handleTagPreferenceMenuAction(value: Int) {
        when (value) {
            30 -> {
                val nowFavorited = settings.toggleFavoriteTag(activeQuery)
                Toast.makeText(
                    context,
                    resources.getString(if (nowFavorited) R.string.tag_favorite_added else R.string.tag_favorite_add),
                    Toast.LENGTH_SHORT,
                ).show()
            }
            31 -> toggleBlockedTagWithToast(context, resources, settings, activeQuery)
        }
    }

    val filterKey = "${activeMode.name}|${sortOrder.name}|${ratingFilter.name}|${dateRange.name}|${aiFilter.name}|$minBookmarks|$activeQuery"
    var scrollTopActive by remember(filterKey) { mutableStateOf(false) }
    var autoScrollingToTop by remember(filterKey) { mutableStateOf(false) }
    val activeProgressPos by remember(activeFilter, gridStates, userListState, adaptiveColumns) {
        derivedStateOf {
            if (activeFilter == 3) {
                val first = userListState.firstVisibleItemIndex
                first to (first >= 5)
            } else {
                val first = gridStates[activeFilter.coerceIn(0, 2)].firstVisibleItemIndex
                val row = if (first <= 0) -1 else (first - 1) / adaptiveColumns
                row to (row >= 4)
            }
        }
    }
    val (pos, shouldShow) = activeProgressPos
    LaunchedEffect(activeFilter, pos, shouldShow, autoScrollingToTop) {
        val hideThreshold = 1
        if (autoScrollingToTop) {
            scrollTopActive = false
            if (pos <= hideThreshold) {
                autoScrollingToTop = false
            }
        } else if (!scrollTopActive && shouldShow) {
            scrollTopActive = true
        } else if (scrollTopActive && pos <= hideThreshold) {
            scrollTopActive = false
        }
    }

    val density = LocalDensity.current
    val defaultTagHeaderHeightPx = with(density) { 260.dp.toPx() }
    val knownTagHeaderHeights = remember(filterKey) { FloatArray(3) { defaultTagHeaderHeightPx } }
    if (isTagMode) {
        LaunchedEffect(gridStates, activeFilter) {
            val idx = activeFilter.coerceIn(0, 2)
            snapshotFlow {
                gridStates[idx].layoutInfo.visibleItemsInfo
                    .firstOrNull { it.key == "tag-header" }
                    ?.size?.height ?: 0
            }.collect { h ->
                if (h > 0) knownTagHeaderHeights[idx] = h.toFloat()
            }
        }
    }

    fun scrollPageToTop(targetPage: Int = activeFilter) {
        autoScrollingToTop = true
        scrollTopActive = false
        scope.launch {
            try {
                if (targetPage == 3) {
                    smoothScrollListToTop(
                        listState = userListState,
                        densityPx = density.density,
                    )
                } else {
                    val idx = targetPage.coerceIn(0, 2)
                    smoothScrollStaggeredGridToTop(
                        gridState = gridStates[idx],
                        densityPx = density.density,
                        columns = adaptiveColumns,
                        firstGridItemIndex = 1,
                        headerItemKey = if (isTagMode) "tag-header" else "search-top-anchor",
                        knownHeaderHeightPx = if (isTagMode) knownTagHeaderHeights[idx] else with(density) { 13.dp.toPx() },
                    )
                }
            } finally {
                autoScrollingToTop = false
            }
        }
    }

    val backdrop = rememberCouiBackdrop()
    val surfaceBackdrop = rememberCouiBackdrop()
    val windowBackdrop = rememberCouiWindowBackdrop()
    val effectDark = isDarkBackdrop(colors.background)
    var pendingExternalUrl by remember { mutableStateOf<String?>(null) }
    var externalLinkDialogVisible by remember { mutableStateOf(false) }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val listTopPadding = statusTop + 64.dp + 4.dp
    val listBottomPadding = navBottom + if (!isLandscapeSplit) 96.dp else 24.dp
    val hasActiveNarrowFilters = sortOrder != SearchSortOrder.NEWEST ||
        ratingFilter != SearchRatingFilter.ALL ||
        dateRange != SearchDateRange.ALL ||
        aiFilter != SearchAiFilter.ALL ||
        minBookmarks > 0
    val tagHeader: @Composable (Boolean) -> Unit = { currentPage ->
        MultiTagHeaderCard(
            query = activeQuery,
            scope = activeMode,
            warning = uiState.exactWithExclusion,
            currentPage = currentPage,
            backdrop = surfaceBackdrop,
            dark = dark,
            colors = colors,
            onToggleExclude = { updateTags(MultiTagQuery.cycleCondition(activeQuery, it)) },
            onRemoveToken = { updateTags(MultiTagQuery.removeToken(activeQuery, it)) },
            onAddTag = { editQuery() },
            onChangeScope = { updateTags(activeQuery, it) },
        )
    }

    TagSearchLayout(
        expanded = searchExpanded,
        enabled = isCompoundTag && settingsState.sharedViewEnabled,
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        // Flat opaque sibling source for GlowChip inside TagHeaderCard (avoids nesting inside backdrop).
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(surfaceBackdrop)
                .background(colors.background),
        )
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(backdrop)
                .background(colors.background),
        ) {
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = if (opening) 0 else 1,
                userScrollEnabled = !searchExpanded,
                modifier = Modifier.fillMaxSize()
                    .then(if (searchExpanded) Modifier.clearAndSetSemantics {} else Modifier),
            ) { selected ->
                if (uiState.exactWithExclusion) {
                    Column(
                        Modifier.fillMaxSize().couiVerticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp).padding(top = listTopPadding, bottom = listBottomPadding),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        tagHeader(selected == activeFilter)
                        SearchExplanation(SearchEmptyReason.EXACT_WITH_EXCLUSION) {
                            SearchActionButton(
                                text = stringResource(R.string.search_switch_partial),
                                onClick = { updateTags(activeQuery, SearchMode.TAG) },
                                backdrop = surfaceBackdrop,
                            )
                            SearchActionButton(
                                text = stringResource(R.string.search_remove_exclusions),
                                style = CouiButtonStyle.Secondary,
                                onClick = {
                                    val kept = MultiTagQuery.parseTokens(activeQuery).filterNot { it.excluded }
                                    updateTags(MultiTagQuery.formatTokens(kept))
                                },
                                backdrop = surfaceBackdrop,
                            )
                        }
                    }
                } else if (selected == 3) {
                    AuthorResultsList(
                        users = userState.users,
                        loading = userState.loading,
                        ended = userState.endReached,
                        requiresLogin = userState.requiresLogin,
                        error = userState.error,
                        contentFilter = contentFilter,
                        listQuality = settingsState.listQuality,
                        listState = userListState,
                        overscroll = overscroll,
                        topPadding = listTopPadding,
                        bottomPadding = listBottomPadding,
                        surfaceBackdrop = surfaceBackdrop,
                        onOpenAuthor = onOpenAuthor,
                        onLogin = onLogin,
                        onLoadMore = { vm.loadNextUsers() },
                        onRetry = { vm.loadNextUsers(resetError = true) },
                    )
                } else {
                    val slot = vm.slotForTab(selected) ?: SearchStreamSlot.ILLUST
                    val deferCards = opening && activeQuery == query && selected == 0
                    val stream = if (deferCards) WorkStreamState(loading = true)
                        else uiState.streams[slot] ?: WorkStreamState()
                    val illustItems = if (deferCards) emptyList() else uiState.streams[SearchStreamSlot.ILLUST]?.items.orEmpty()
                    val visible = remember(stream.items, activeWorkFilter) {
                        stream.items.filterNot { activeWorkFilter.shouldHide(it.xRestrict, it.aiType, it.tags) }
                    }
                    val tagCoverUrl = if (isTagMode) {
                        remember(tagMetadata, visible, stream.items, illustItems, activeWorkFilter) {
                            tagMetadata?.officialCoverUrl?.takeIf { it.isNotBlank() }
                                ?: (visible.firstOrNull { !activeWorkFilter.shouldBlur(it.xRestrict, it.aiType) && it.thumbUrl.isNotBlank() }
                                    ?: stream.items.firstOrNull {
                                        !activeWorkFilter.shouldHide(it.xRestrict, it.aiType, it.tags) &&
                                            !activeWorkFilter.shouldBlur(it.xRestrict, it.aiType) &&
                                            it.thumbUrl.isNotBlank()
                                    }
                                    ?: illustItems.firstOrNull {
                                        !activeWorkFilter.shouldHide(it.xRestrict, it.aiType, it.tags) &&
                                            !activeWorkFilter.shouldBlur(it.xRestrict, it.aiType) &&
                                            it.thumbUrl.isNotBlank()
                                    }
                                    ?: visible.firstOrNull { it.thumbUrl.isNotBlank() }
                                    ?: stream.items.firstOrNull { !activeWorkFilter.shouldHide(it.xRestrict, it.aiType, it.tags) && it.thumbUrl.isNotBlank() }
                                    ?: illustItems.firstOrNull { !activeWorkFilter.shouldHide(it.xRestrict, it.aiType, it.tags) && it.thumbUrl.isNotBlank() })
                                    ?.thumbUrl
                                ?: ""
                        }
                    } else {
                        ""
                    }
                    SearchWorkGridPage(
                        filterKey = filterKey,
                        visible = visible,
                        stream = stream,
                        bookmarkFilterActive = minBookmarks > 0,
                        contentFilter = activeWorkFilter,
                        waterfallQuality = waterfallQuality,
                        gridState = gridStates[selected],
                        overscroll = overscroll,
                        topPadding = listTopPadding,
                        bottomPadding = listBottomPadding,
                        surfaceBackdrop = surfaceBackdrop,
                        colors = colors,
                        dark = dark,
                        cardIndication = cardIndication,
                        titleStyle = cardTitleStyle,
                        summaryStyle = cardSummaryStyle,
                        accentSummaryStyle = cardAccentSummaryStyle,
                        bookmarkedIllusts = bookmarkedIllusts,
                        bookmarkedNovels = bookmarkedNovels,
                        onToggleLike = { item ->
                            if (sessionId == null || engagement == null) {
                                onLogin()
                            } else {
                                engagement.toggleBookmark(
                                    entry = item.toFavoriteEntry(),
                                    fallbackBookmarked = item.isBookmarked,
                                )
                            }
                        },
                        onLoadNextPage = { reset -> vm.loadNextStreamPage(slot, resetError = reset) },
                        emptyContent = { reason ->
                            SearchExplanation(reason, stream.items.size) {
                                when (reason) {
                                    SearchEmptyReason.HIDDEN -> SearchActionButton(
                                        text = stringResource(R.string.settings_content_filter),
                                        onClick = { onOpenRoute(Route.ContentFilter) },
                                        backdrop = surfaceBackdrop,
                                    )
                                    SearchEmptyReason.FILTERED -> if (minBookmarks > 0) {
                                        val lowerIndex = SearchBookmarkPresets.indexOfLast { it < minBookmarks }
                                        SearchActionButton(
                                            text = if (lowerIndex < 0) stringResource(R.string.search_bookmark_all)
                                            else stringResource(R.string.search_lower_minimum, SearchBookmarkPresets[lowerIndex]),
                                            onClick = { applySearchMenuOption(101 + lowerIndex) },
                                            backdrop = surfaceBackdrop,
                                        )
                                    }
                                    else -> SearchActionButton(
                                        text = stringResource(R.string.search_inline_button),
                                        onClick = { editQuery() },
                                        backdrop = surfaceBackdrop,
                                    )
                                }
                                if (hasActiveNarrowFilters && reason != SearchEmptyReason.HIDDEN) {
                                    SearchActionButton(
                                        text = stringResource(R.string.search_reset_filters),
                                        onClick = ::resetSearchFilters,
                                        backdrop = surfaceBackdrop,
                                        style = CouiButtonStyle.Secondary,
                                    )
                                }
                            }
                        },
                        onOpenWork = onOpenWork,
                        headerContent = when {
                            isCompoundTag -> { { tagHeader(selected == activeFilter) } }
                            isTagMode -> {
                                {
                                    TagHeaderCard(
                                        tag = activeQuery,
                                        coverUrl = tagCoverUrl,
                                        metadata = tagMetadata,
                                        metadataLoading = metadataLoading,
                                        favorited = isTagFavorited,
                                        blocked = isTagBlocked,
                                        backdrop = surfaceBackdrop,
                                        dark = dark,
                                        style = settingsState.tagHeaderStyle,
                                        listQuality = settingsState.listQuality,
                                        translation = translation,
                                        translationConfig = settingsState.translationConfig,
                                        onToggleFavorite = { handleTagPreferenceMenuAction(30) },
                                        onUnblock = { handleTagPreferenceMenuAction(31) },
                                        onSelectTag = { nextTag -> updateTags(nextTag, SearchMode.TAG) },
                                        onAddRelatedTag = { related ->
                                            val combined = MultiTagQuery.appendTag(activeQuery, related)
                                            if (!combined.equals(activeQuery, ignoreCase = true)) updateTags(combined)
                                        },
                                        onShareTag = { translation ->
                                            val meta = tagMetadata?.takeIf { it.tag.equals(activeQuery, ignoreCase = true) }
                                            val text = ShareFormatter.formatTag(
                                                settingsState.tagShareFormat, activeQuery, translation,
                                                meta?.totalWorks, meta?.pixpediaUrl,
                                            )
                                            val send = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_TEXT, text)
                                            }
                                            context.startActivity(Intent.createChooser(send, resources.getString(R.string.tag_share)))
                                        },
                                        onOpenDetails = { target ->
                                            pendingExternalUrl = tagMetadata
                                                ?.takeIf { it.tag.equals(target, ignoreCase = true) }
                                                ?.pixpediaUrl?.takeIf { it.isNotBlank() }
                                                ?: "https://dic.pixiv.net/a/${android.net.Uri.encode(target)}"
                                            externalLinkDialogVisible = true
                                        },
                                        onPreviewCover = { url ->
                                            if (url.isNotBlank()) {
                                                onOpenRoute(Route.MediaPreview(url, "tag_cover"))
                                            }
                                        },
                                    )
                                }
                            }
                            else -> null
                        },
                    )
                }
            }

            AnimatedVisibility(
                visible = searchExpanded,
                enter = fadeIn(tween(240)),
                exit = fadeOut(tween(260)),
                modifier = Modifier.fillMaxSize(),
            ) {
                // Autocomplete clears on close. Preserve the last layout until the return flight
                // finishes so a shorter column cannot clamp the scroll offset mid-transition.
                var lastSuggestions by remember { mutableStateOf(autocomplete) }
                if (searchExpanded) SideEffect { lastSuggestions = autocomplete }
                val suggestions = if (searchExpanded) autocomplete else lastSuggestions
                val exiting = if (searchExpanded) Modifier else Modifier
                    .clearAndSetSemantics {}
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                        }
                    }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(colors.background)
                        .then(exiting)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            keyboard?.hide()
                            focusManager.clearFocus()
                        },
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(rememberCouiImeInsets())
                            .couiVerticalScroll(rememberScrollState(), enabled = searchExpanded)
                            .padding(
                                top = listTopPadding + 4.dp,
                                bottom = navBottom + 24.dp,
                            ),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (committedTokens.isNotEmpty()) {
                            // Match the card's outer gutter and width so each chip stays on its row.
                            SelectedTagSection(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                maxWidth = AdaptiveTokens.TagHeaderMaxWidth,
                                state = tokenizedState,
                                active = searchExpanded,
                                backdrop = surfaceBackdrop,
                                dark = effectDark,
                            )
                        }
                        if (suggestions.suggestions.isNotEmpty() || suggestions.remoteLoading ||
                            suggestions.keywordEntityLoading || suggestions.authorSuggestions.isNotEmpty() ||
                            suggestions.authorsRequireLogin || suggestions.workSuggestions.isNotEmpty()
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateEnterExit(
                                        enter = slideInVertically(tween(220)) { with(density) { 12.dp.roundToPx() } } + fadeIn(tween(180)),
                                        exit = slideOutVertically(tween(180)) { with(density) { 8.dp.roundToPx() } } + fadeOut(tween(150)),
                                    ),
                            ) {
                                SearchAutocompleteColumnContent(
                                    state = suggestions,
                                    backdrop = surfaceBackdrop,
                                    contentFilter = contentFilter,
                                    listQuality = settingsState.listQuality,
                                    dark = dark,
                                    colors = colors,
                                    onSelectSuggestion = { suggestion ->
                                        when {
                                            suggestion.kind == SearchSuggestionKind.DIRECT -> {
                                                when (val direct = suggestion.directIntent) {
                                                    is SearchIntent.Direct -> when (direct.kind) {
                                                        SearchIntent.Kind.AUTHOR -> {
                                                            closeInlineSearch()
                                                            onOpenAuthor(direct.id)
                                                        }
                                                        SearchIntent.Kind.NOVEL -> {
                                                            closeInlineSearch()
                                                            onOpenRoute(Route.Detail("novel", direct.id))
                                                        }
                                                        else -> {
                                                            closeInlineSearch()
                                                            onOpenRoute(Route.Detail("illust", direct.id))
                                                        }
                                                    }
                                                    else -> submitInlineSearch(suggestion.text)
                                                }
                                            }
                                            committedTokens.isNotEmpty() -> {
                                                val combined = MultiTagQuery.combineQuery(committedTokens, suggestion.text)
                                                if (combined.isNotEmpty()) {
                                                    submitInlineSearch(combined, SearchMode.TAG)
                                                }
                                            }
                                            else -> {
                                                val targetMode = when (suggestion.kind) {
                                                    SearchSuggestionKind.HISTORY -> suggestion.historyMode ?: activeMode
                                                    SearchSuggestionKind.FAVORITE,
                                                    SearchSuggestionKind.TRENDING,
                                                    SearchSuggestionKind.REMOTE -> SearchMode.TAG
                                                    SearchSuggestionKind.DIRECT -> activeMode
                                                }
                                                submitInlineSearch(suggestion.text, targetMode)
                                            }
                                        }
                                    },
                                    onAppendSuggestion = { suggestion ->
                                        inlineSearchModeOverride = SearchMode.TAG
                                        tokenizedState.appendBubble(suggestion.text)
                                        searchFocusPending = true
                                    },
                                    onOpenAuthor = { uid ->
                                        closeInlineSearch()
                                        onOpenAuthor(uid)
                                    },
                                    onOpenWork = { item ->
                                        closeInlineSearch()
                                        onOpenWork(item)
                                    },
                                    onLogin = {
                                        closeInlineSearch()
                                        onLogin()
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        val tabNavItems = listOf(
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
            CouiNavigationItem(
                title = stringResource(R.string.search_filter_author),
                icon = CouiIcons.Filled.UserCircle,
                selectedIcon = CouiIcons.Filled.UserCircle,
            ),
        )
        AnimatedVisibility(
            visible = !isLandscapeSplit && !searchExpanded,
            enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { it / 3 },
            exit = fadeOut(tween(120)) + slideOutVertically(tween(140)) { it / 3 },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            TabActionBar(
                backdrop = backdrop,
                items = tabNavItems,
                selectedIndex = selectedTab,
                onSelection = { target ->
                    selectedTab = target
                    scope.launch { pagerState.animateScrollToPage(target) }
                },
                onDoubleTap = { target -> scrollPageToTop(target) },
                primaryVisible = settingsState.bottomBarScrollToTop && scrollTopActive && !autoScrollingToTop,
                primaryDescription = stringResource(R.string.action_scroll_to_top),
                onPrimaryClick = { scrollPageToTop(activeFilter) },
                primaryOnLeft = settingsState.leftHanded,
                dark = effectDark,
            )
        }

        val wideMenu = rememberWindowWidthTier() != WindowWidthTier.Compact
        val bookmarkLabel = stringResource(R.string.search_menu_bookmark_filter)
        val menuItems = buildList {
            add(
                CouiMenuItem(
                    value = 10,
                    text = stringResource(R.string.search_sort_newest),
                    selected = sortOrder == SearchSortOrder.NEWEST,
                ),
            )
            add(
                CouiMenuItem(
                    value = 11,
                    text = stringResource(R.string.search_sort_oldest),
                    selected = sortOrder == SearchSortOrder.OLDEST,
                ),
            )
            add(
                CouiMenuItem(
                    value = 12,
                    text = stringResource(R.string.search_sort_popular),
                    selected = sortOrder == SearchSortOrder.POPULAR,
                ),
            )
            add(
                CouiMenuItem(
                    value = 600,
                    text = if (minBookmarks > 0) {
                        stringResource(R.string.search_menu_bookmark_filter_active, minBookmarks)
                    } else {
                        bookmarkLabel
                    },
                    dividerBefore = true,
                    children = buildList {
                        // Side-by-side menus can consume a tap on row zero as a header tap.
                        // Compact menus already insert the parent as their own header.
                        if (wideMenu) {
                            add(CouiMenuItem(value = 601, text = bookmarkLabel, enabled = false))
                        }
                        add(
                            CouiMenuItem(
                                value = 100,
                                text = stringResource(R.string.search_bookmark_all),
                                selected = minBookmarks == 0,
                            ),
                        )
                        SearchBookmarkPresets.forEachIndexed { index, count ->
                            add(
                                CouiMenuItem(
                                    value = 101 + index,
                                    text = stringResource(R.string.search_bookmark_min, count),
                                    selected = minBookmarks == count,
                                ),
                            )
                        }
                    },
                ),
            )
            add(
                CouiMenuItem(
                    value = 700,
                    text = stringResource(R.string.search_menu_filters),
                    children = buildList {
                        add(
                            CouiMenuItem(
                                value = 20,
                                text = stringResource(R.string.search_rating_all),
                                selected = ratingFilter == SearchRatingFilter.ALL,
                            ),
                        )
                        add(
                            CouiMenuItem(
                                value = 21,
                                text = stringResource(R.string.search_rating_safe),
                                selected = ratingFilter == SearchRatingFilter.SAFE,
                            ),
                        )
                        if (contentFilter.allowR18Search) {
                            add(
                                CouiMenuItem(
                                    value = 22,
                                    text = stringResource(R.string.search_rating_r18),
                                    selected = ratingFilter == SearchRatingFilter.R18,
                                ),
                            )
                        }
                        add(
                            CouiMenuItem(
                                value = 70,
                                text = stringResource(R.string.search_ai_only),
                                selected = aiFilter == SearchAiFilter.ONLY_AI,
                                dividerBefore = true,
                            ),
                        )
                        add(
                            CouiMenuItem(
                                value = 71,
                                text = stringResource(R.string.search_ai_hide),
                                selected = aiFilter == SearchAiFilter.HIDE_AI,
                            ),
                        )
                    },
                ),
            )
            add(
                CouiMenuItem(
                    value = 40,
                    text = stringResource(R.string.search_date_all),
                    selected = dateRange == SearchDateRange.ALL,
                    dividerBefore = true,
                ),
            )
            add(
                CouiMenuItem(
                    value = 41,
                    text = stringResource(R.string.search_date_week),
                    selected = dateRange == SearchDateRange.LAST_WEEK,
                ),
            )
            add(
                CouiMenuItem(
                    value = 42,
                    text = stringResource(R.string.search_date_month),
                    selected = dateRange == SearchDateRange.LAST_MONTH,
                ),
            )
            add(
                CouiMenuItem(
                    value = 43,
                    text = stringResource(R.string.search_date_year),
                    selected = dateRange == SearchDateRange.LAST_YEAR,
                ),
            )
            add(
                CouiMenuItem(
                    value = 50,
                    text = stringResource(R.string.search_refresh_results),
                    dividerBefore = true,
                ),
            )
            if (isTagMode && !isCompoundTag) {
                add(
                    CouiMenuItem(
                        value = 30,
                        text = stringResource(
                            if (isTagFavorited) R.string.tag_favorite_added else R.string.tag_favorite_add,
                        ),
                        selected = isTagFavorited,
                        dividerBefore = true,
                    ),
                )
                add(
                    CouiMenuItem(
                        value = 31,
                        text = stringResource(
                            if (isTagBlocked) R.string.tag_block_added else R.string.tag_block_add,
                        ),
                        selected = isTagBlocked,
                    ),
                )
            }
        }

        TopAppBarSurface(
            modifier = Modifier.movingHeader()
                .align(Alignment.TopCenter)
                .fillMaxWidth(),
            backdrop = backdrop,
            fadeHeight = 72.dp,
            referenceBlurRadius = 8.dp,
            bottomExtension = 4.dp,
            backgroundAlpha = 1f,
            gradientColor = colors.background,
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = statusTop)
                    .height(64.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleTopBarButton(
                    icon = CouiIcons.Filled.Back,
                    contentDescription = stringResource(
                        if (searchExpanded) R.string.action_close else R.string.action_back,
                    ),
                    onClick = {
                        if (searchExpanded) closeInlineSearch() else onBack()
                    },
                    backdrop = backdrop,
                    dark = dark,
                    blurRadius = 20f,
                )
                Spacer(Modifier.width(10.dp))
                TokenizedResultsSearchBar(
                    expanded = searchExpanded,
                    onExpand = { if (!searchExpanded) editQuery() },
                    onSearch = { submitInlineSearch() },
                    state = tokenizedState,
                    placeholder = stringResource(R.string.search_placeholder),
                    clearDescription = stringResource(R.string.search_clear),
                    searchDescription = stringResource(R.string.search_inline_button),
                    backdrop = backdrop,
                    dark = dark,
                    commitOnSpace = effectiveAutocompleteMode == SearchMode.TAG ||
                        tokenizedState.tokens.isNotEmpty(),
                    focusPending = searchFocusPending,
                    onFocused = { searchFocusPending = false },
                    modifier = Modifier.weight(1f),
                    titleContent = {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicText(
                                text = if ("~#" in activeQuery) MultiTagQuery.toPixivQuery(activeQuery) else activeQuery,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = if (isLandscapeSplit) Modifier.widthIn(max = 160.dp) else Modifier.weight(1f),
                                style = rememberCouiTextStyle(CouiTextKind.TopBar).copy(color = colors.title),
                            )
                            if (isLandscapeSplit) {
                                val switcherAtStart = if (androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl) {
                                    !settingsState.leftHanded
                                } else {
                                    settingsState.leftHanded
                                }
                                if (!switcherAtStart) {
                                    Spacer(Modifier.weight(1f))
                                } else {
                                    Spacer(Modifier.width(12.dp))
                                }
                                FloatingSegmentedControl(
                                    labels = listOf(
                                        stringResource(R.string.filter_illust),
                                        stringResource(R.string.filter_manga),
                                        stringResource(R.string.filter_novel),
                                        stringResource(R.string.search_filter_author),
                                    ),
                                    selectedIndex = selectedTab,
                                    onSelected = { target ->
                                        selectedTab = target
                                        scope.launch { pagerState.animateScrollToPage(target) }
                                    },
                                    backdrop = backdrop,
                                    dark = dark,
                                )
                                if (switcherAtStart) {
                                    Spacer(Modifier.weight(1f))
                                } else {
                                    Spacer(Modifier.width(6.dp))
                                }
                            }
                        }
                    },
                    moreActionContent = {
                        Box {
                            CircleTopBarButton(
                                icon = CouiIcons.Filled.More,
                                contentDescription = stringResource(R.string.search_options_menu),
                                onClick = { if (!searchExpanded) optionsMenuOpen = true },
                                backdrop = backdrop,
                                dark = dark,
                                blurRadius = 20f,
                                enabled = !searchExpanded,
                            )
                            Menu(
                                expanded = optionsMenuOpen,
                                onDismissRequest = { optionsMenuOpen = false },
                                showSelectionCheckmark = true,
                                modifier = Modifier.widthIn(min = 196.dp),
                                offset = DpOffset(0.dp, 8.dp),
                                items = menuItems,
                                onItemClick = touchSelection { item ->
                                    optionsMenuOpen = false
                                    when (item.value) {
                                        30, 31 -> handleTagPreferenceMenuAction(item.value)
                                        else -> applySearchMenuOption(item.value)
                                    }
                                },
                            )
                        }
                    },
                )
            }
        }
    }

    val activeExternalUrl = pendingExternalUrl.orEmpty()
    ExternalLinkConfirmDialog(
        visible = externalLinkDialogVisible && activeExternalUrl.isNotBlank(),
        url = activeExternalUrl,
        dark = dark,
        colors = colors,
        material = if (windowBackdrop != null) CouiDialogDefaults.material(dark) else null,
        backdrop = windowBackdrop,
        onDismiss = { externalLinkDialogVisible = false },
        onCopyUrl = {
            moe.huiguang.pixiv.ui.common.copyPlainText(
                context,
                "pixpedia_link",
                activeExternalUrl,
                resources.getString(R.string.detail_link_copied),
            )
            externalLinkDialogVisible = false
        },
        onOpenUrl = {
            externalLinkDialogVisible = false
            openExternalUrl(context, activeExternalUrl)
        },
    )
}

private data class TagMotion(val scope: SharedTransitionScope, val expanded: Boolean)
private val LocalTagMotion = compositionLocalOf<TagMotion?> { null }

@Composable
private fun TagSearchLayout(
    expanded: Boolean,
    enabled: Boolean,
    modifier: Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    SharedTransitionLayout(modifier) {
        CompositionLocalProvider(LocalTagMotion provides if (enabled) TagMotion(this, expanded) else null) {
            Box(Modifier.fillMaxSize(), content = content)
        }
    }
}

// The results and editor coexist in one window. Match only the active pager
// page, using the same case-insensitive identity as MultiTagQuery.
@Composable
internal fun Modifier.tagMotion(tag: String, editor: Boolean, active: Boolean = true): Modifier {
    val motion = LocalTagMotion.current ?: return this
    return with(motion.scope) {
        sharedElementWithCallerManagedVisibility(
            sharedContentState = rememberSharedContentState(tag.lowercase()),
            visible = active && editor == motion.expanded,
            boundsTransform = { _, _ -> tween(240) },
            renderInOverlayDuringTransition = true,
        ).skipToLookaheadSize()
    }
}

@Composable
private fun SearchExplanation(
    reason: SearchEmptyReason,
    hiddenCount: Int = 0,
    actions: @Composable FlowRowScope.() -> Unit,
) {
    val colors = CouiPageDefaults.themeColors()
    val message = when (reason) {
        SearchEmptyReason.EXACT_WITH_EXCLUSION -> stringResource(R.string.search_exact_exclusion)
        SearchEmptyReason.HIDDEN -> stringResource(R.string.search_filtered_hidden, hiddenCount)
        SearchEmptyReason.FILTERED -> stringResource(R.string.search_conditions_strict)
        SearchEmptyReason.NO_MATCH -> stringResource(R.string.search_no_result)
        SearchEmptyReason.NO_MATCH_YET -> stringResource(R.string.search_no_visible_yet)
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = AdaptiveTokens.TagHeaderMaxWidth).fillMaxWidth()
                .background(colors.card, TagCardShape).padding(horizontal = 16.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.search_empty_title),
                kind = CouiTextKind.ItemTitle, color = colors.title,
            )
            Text(
                text = message, kind = CouiTextKind.GroupFooter, color = colors.summary,
                textAlign = TextAlign.Center,
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                maxItemsInEachRow = if (LocalDensity.current.fontScale > 1.2f) 1 else 2,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = actions,
            )
        }
    }
}

@Composable
private fun FlowRowScope.SearchActionButton(
    text: String,
    onClick: () -> Unit,
    backdrop: CouiBackdrop,
    style: CouiButtonStyle = CouiButtonStyle.Primary,
) {
    SearchPanelButton(
        modifier = Modifier.weight(1f).heightIn(min = 46.dp),
        onClick = onClick,
        backdrop = backdrop,
        dark = CouiTheme.isDark,
        style = style,
    ) {
        Text(
            text = text,
            kind = CouiTextKind.ItemValue,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SearchWorkGridPage(
    filterKey: String,
    visible: List<SearchItem>,
    stream: WorkStreamState,
    bookmarkFilterActive: Boolean,
    contentFilter: ContentFilter,
    waterfallQuality: ImageQuality,
    gridState: LazyStaggeredGridState,
    overscroll: CouiOverscrollEffect,
    topPadding: Dp,
    bottomPadding: Dp,
    surfaceBackdrop: CouiBackdrop,
    colors: com.itos.coui.layout.CouiPageColors,
    dark: Boolean,
    cardIndication: androidx.compose.foundation.IndicationNodeFactory,
    titleStyle: TextStyle,
    summaryStyle: TextStyle,
    accentSummaryStyle: TextStyle,
    bookmarkedIllusts: Map<String, Boolean>,
    bookmarkedNovels: Map<String, Boolean>,
    onToggleLike: (SearchItem) -> Unit,
    onLoadNextPage: (resetError: Boolean) -> Unit,
    emptyContent: @Composable (SearchEmptyReason) -> Unit,
    onOpenWork: (SearchItem) -> Unit,
    headerContent: (@Composable () -> Unit)? = null,
) {
    val allItemsCount = stream.items.size
    val loading = stream.loading
    val endReached = stream.endReached
    val error = stream.error
    val appContext = LocalContext.current
    val cardTextMeasurer = rememberTextMeasurer(cacheSize = 64)
    val phase = when {
        // Keep the tag header and its motion anchors mounted across cold queries.
        // Loading and retries live in the grid footer below it.
        headerContent != null -> 2
        allItemsCount == 0 && loading -> 0
        allItemsCount == 0 && error != null -> 1
        else -> 2
    }
    Crossfade(
        targetState = phase,
        animationSpec = tween(200),
        label = "searchResultsState",
    ) { targetPhase ->
        when (targetPhase) {
            0 -> Box(Modifier.fillMaxSize()) {
                WaterfallSkeleton(
                    topPadding = topPadding,
                    bottomPadding = bottomPadding,
                )
                FloatingArcLoadingSpinner(
                    backdrop = surfaceBackdrop,
                    dark = dark,
                    contentDescription = stringResource(R.string.search_loading),
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            1 -> RetryErrorState(
                error = error,
                onRetry = { onLoadNextPage(true) },
                backdrop = surfaceBackdrop,
                fallbackMessage = stringResource(R.string.error_search_failed),
            )

            else -> {
                val latestVisible by rememberUpdatedState(visible)
                val latestAllItemsCount by rememberUpdatedState(allItemsCount)
                val latestEndReached by rememberUpdatedState(endReached)
                val latestLoading by rememberUpdatedState(loading)
                val latestError by rememberUpdatedState(error)
                val latestOnLoadNextPage by rememberUpdatedState(onLoadNextPage)
                var lastObservedVisibleCount by remember(gridState, filterKey) { mutableIntStateOf(-1) }
                var emptyAutoLoadWaves by remember(gridState, filterKey) { mutableIntStateOf(0) }
                var idleAutoFillWaves by remember(gridState, filterKey) { mutableIntStateOf(0) }
                var autoLoadRequested by remember(gridState, filterKey) { mutableStateOf(false) }
                var prevLoading by remember(gridState, filterKey) { mutableStateOf(loading) }
                if (visible.size > lastObservedVisibleCount) {
                    lastObservedVisibleCount = visible.size
                    emptyAutoLoadWaves = 0
                }
                if (prevLoading && !loading) {
                    autoLoadRequested = false
                }
                prevLoading = loading
                LaunchedEffect(gridState, filterKey) {
                    snapshotFlow { gridState.isScrollInProgress }
                        .distinctUntilChanged()
                        .filter { it }
                        .collect { idleAutoFillWaves = 0 }
                }
                LaunchedEffect(autoLoadRequested, filterKey) {
                    if (autoLoadRequested && !latestLoading) {
                        delay(300L)
                        if (!latestLoading) {
                            autoLoadRequested = false
                        }
                    }
                }
                LaunchedEffect(gridState, waterfallQuality) {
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
                            val list = latestVisible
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
                LaunchedEffect(gridState, filterKey) {
                    snapshotFlow {
                        val count = latestVisible.size
                        val hasLoadedContent = count > 0 || latestAllItemsCount > 0
                        val atTopIdle = gridState.firstVisibleItemIndex == 0 &&
                            gridState.firstVisibleItemScrollOffset == 0 &&
                            !gridState.isScrollInProgress
                        val emptyLimit = if (bookmarkFilterActive) {
                            MAX_BOOKMARK_AUTO_LOAD_EMPTY_WAVES
                        } else {
                            MAX_AUTO_LOAD_EMPTY_WAVES
                        }
                        if (!hasLoadedContent ||
                            autoLoadRequested ||
                            emptyAutoLoadWaves >= emptyLimit ||
                            (atTopIdle && (bookmarkFilterActive || (count > 0 && idleAutoFillWaves >= MAX_IDLE_AUTO_FILL_WAVES))) ||
                            latestEndReached ||
                            latestLoading ||
                            latestError != null
                        ) {
                            false
                        } else if (count == 0) {
                            // Stream returned items that were all filtered client-side; advance automatically.
                            true
                        } else {
                            val info = gridState.layoutInfo
                            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
                            info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - 14
                        }
                    }
                        .distinctUntilChanged()
                        .filter { it }
                        .collect {
                            autoLoadRequested = true
                            val currentCount = latestVisible.size
                            if (currentCount <= lastObservedVisibleCount) {
                                emptyAutoLoadWaves++
                            } else {
                                lastObservedVisibleCount = currentCount
                                emptyAutoLoadWaves = 0
                                if (gridState.firstVisibleItemIndex == 0 &&
                                    gridState.firstVisibleItemScrollOffset == 0
                                ) {
                                    idleAutoFillWaves++
                                }
                            }
                            latestOnLoadNextPage(false)
                        }
                }
                val columns = rememberAdaptiveGridColumns()
                LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Fixed(columns),
                    modifier = Modifier
                        .fillMaxSize()
                        .overscroll(overscroll),
                    state = gridState,
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = if (headerContent != null) topPadding else (topPadding - 13.dp).coerceAtLeast(0.dp),
                        bottom = bottomPadding,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalItemSpacing = 12.dp,
                ) {
                    if (headerContent != null) {
                        item(span = StaggeredGridItemSpan.FullLine, key = "tag-header") {
                            headerContent()
                        }
                    } else {
                        // Keep a permanent index-0 anchor so LazyVerticalStaggeredGrid never anchors
                        // onto empty/footer items and jumps down when the first page arrives.
                        item(span = StaggeredGridItemSpan.FullLine, key = "search-top-anchor") {
                            Spacer(Modifier.fillMaxWidth().height(1.dp))
                        }
                    }

                    val reason = stream.emptyReason(visible.size)
                    if (reason != null) {
                        item(span = StaggeredGridItemSpan.FullLine, key = "empty") {
                            emptyContent(reason)
                        }
                    }

                    items(
                        items = visible,
                        key = { "${it.category}-${it.id}" },
                        contentType = { if (it.category == SearchCategory.NOVEL) "novel" else "artwork" },
                    ) { item ->
                        val liked = resolveCardLiked(item, bookmarkedIllusts, bookmarkedNovels)
                        ArtworkCard(
                            item = item,
                            contentFilter = contentFilter,
                            imageQuality = waterfallQuality,
                            colors = colors,
                            dark = dark,
                            cardIndication = cardIndication,
                            titleStyle = titleStyle,
                            summaryStyle = summaryStyle,
                            accentSummaryStyle = accentSummaryStyle,
                            backdrop = surfaceBackdrop,
                            isLiked = liked,
                            textMeasurer = cardTextMeasurer,
                            onToggleLike = { onToggleLike(item) },
                            onClick = { onOpenWork(item) },
                        )
                    }

                    item(span = StaggeredGridItemSpan.FullLine, key = "footer") {
                        if (error != null) {
                            RetryErrorState(
                                error = error,
                                onRetry = { onLoadNextPage(true) },
                                backdrop = surfaceBackdrop,
                                fillScreen = false,
                                fallbackMessage = stringResource(R.string.error_search_failed),
                            )
                        } else {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                when {
                                    loading && allItemsCount == 0 -> FloatingArcLoadingSpinner(
                                        backdrop = surfaceBackdrop,
                                        dark = dark,
                                        contentDescription = stringResource(R.string.search_loading),
                                    )
                                    loading -> Text(
                                        text = stringResource(R.string.search_loading),
                                        kind = CouiTextKind.ItemSummary,
                                        color = colors.summary,
                                    )
                                    endReached && visible.isNotEmpty() -> Text(
                                        text = stringResource(R.string.search_end),
                                        kind = CouiTextKind.ItemSummary,
                                        color = colors.summary,
                                    )
                                    !endReached && stream.hasLoadedPage -> Text(
                                        text = stringResource(if (visible.isEmpty()) R.string.search_load_next_pages else R.string.search_load_more),
                                        kind = CouiTextKind.ItemSummary,
                                        color = colors.accent,
                                        modifier = Modifier.softClickable(dark = dark, shape = CouiCapsuleShape) {
                                            emptyAutoLoadWaves = 0
                                            idleAutoFillWaves = 0
                                            onLoadNextPage(false)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AuthorResultsList(
    users: List<UserSearchItem>,
    loading: Boolean,
    ended: Boolean,
    requiresLogin: Boolean,
    error: String?,
    contentFilter: ContentFilter,
    listQuality: ImageQuality,
    listState: androidx.compose.foundation.lazy.LazyListState,
    overscroll: com.itos.coui.scroll.CouiOverscrollEffect,
    topPadding: Dp,
    bottomPadding: Dp,
    surfaceBackdrop: CouiBackdrop,
    onOpenAuthor: (String) -> Unit,
    onLogin: () -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
) {
    val colors = CouiPageDefaults.themeColors()
    when {
        requiresLogin -> Box(
            Modifier
                .fillMaxSize()
                .padding(top = topPadding + 16.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(
                Modifier
                    .widthIn(max = AdaptiveTokens.ReadableMaxWidth)
                    .fillMaxWidth(),
            ) {
                Group {
                    Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = stringResource(R.string.search_author_login_hint),
                            kind = CouiTextKind.ItemSummary,
                            color = colors.summary,
                        )
                        Spacer(Modifier.height(14.dp))
                        PrimaryButton(
                            text = stringResource(R.string.login_title),
                            onClick = onLogin,
                            backdrop = surfaceBackdrop,
                        )
                    }
                }
            }
        }

        users.isEmpty() && loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            FloatingArcLoadingSpinner(
                backdrop = surfaceBackdrop,
                dark = isDarkBackdrop(colors.background),
                contentDescription = stringResource(R.string.search_loading),
            )
        }

        users.isEmpty() && error != null -> RetryErrorState(
            error = error,
            onRetry = onRetry,
            backdrop = surfaceBackdrop,
            fallbackMessage = stringResource(R.string.error_search_failed),
        )

        users.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.search_author_empty),
                kind = CouiTextKind.ItemSummary,
                color = colors.summary,
            )
        }

        else -> {
            val latestUsersCount by rememberUpdatedState(users.size)
            val latestLoading by rememberUpdatedState(loading)
            val latestEnded by rememberUpdatedState(ended)
            val latestError by rememberUpdatedState(error)
            val latestOnLoadMore by rememberUpdatedState(onLoadMore)
            LaunchedEffect(listState) {
                snapshotFlow {
                    if (latestUsersCount == 0 || latestLoading || latestEnded || latestError != null) {
                        false
                    } else {
                        val info = listState.layoutInfo
                        val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
                        info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - 4
                    }
                }
                    .distinctUntilChanged()
                    .filter { it }
                    .collect { latestOnLoadMore() }
            }
            val multiColumn = rememberWindowWidthTier() != WindowWidthTier.Compact
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .overscroll(overscroll),
                contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding),
            ) {
                if (multiColumn) {
                    val rows = users.chunked(2)
                    items(rows, key = { it.first().userId }) { rowUsers ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            UserCard(
                                user = rowUsers[0],
                                onClick = { onOpenAuthor(rowUsers[0].userId) },
                                modifier = Modifier.weight(1f),
                                outerPadding = PaddingValues(0.dp),
                                contentFilter = contentFilter,
                                listQuality = listQuality,
                            )
                            if (rowUsers.size > 1) {
                                UserCard(
                                    user = rowUsers[1],
                                    onClick = { onOpenAuthor(rowUsers[1].userId) },
                                    modifier = Modifier.weight(1f),
                                    outerPadding = PaddingValues(0.dp),
                                    contentFilter = contentFilter,
                                    listQuality = listQuality,
                                )
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                    items(users, key = { it.userId }) { user ->
                        UserCard(
                            user = user,
                            onClick = { onOpenAuthor(user.userId) },
                            contentFilter = contentFilter,
                            listQuality = listQuality,
                        )
                    }
                }
                item(key = "user-footer") {
                    if (error != null) {
                        RetryErrorState(
                            error = error,
                            onRetry = onRetry,
                            backdrop = surfaceBackdrop,
                            fillScreen = false,
                            fallbackMessage = stringResource(R.string.error_search_failed),
                        )
                    } else {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = when {
                                    loading -> stringResource(R.string.search_loading)
                                    ended -> stringResource(R.string.search_end)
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
}


internal fun singleTagVisit(query: String, mode: SearchMode): HistoryEntry? {
    if (!mode.tagScope || MultiTagQuery.isCompoundTagQuery(query)) return null
    val token = MultiTagQuery.parseTokens(query).singleOrNull() ?: return null
    if (token.excluded || token.anyOf || token.tag.isBlank()) return null
    return HistoryEntry(
        pid = token.tag.lowercase(), kind = HistoryEntry.KIND_TAG, title = token.tag,
        thumbUrl = "", at = System.currentTimeMillis(), illustType = -1,
        tags = listOf(token.tag), exactTag = mode == SearchMode.EXACT,
    )
}
