/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.search

import moe.huiguang.pixiv.design.components.BarRole
import moe.huiguang.pixiv.design.rememberAdaptiveDialogPlacement
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.LayerOutsets
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.drawCouiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.Dialog
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.layout.rememberCouiImeInsets
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.search.CouiSearchBarDefaults
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.text.rememberCouiTextStyle
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.TopAppBarSurface
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.SearchCategory
import moe.huiguang.pixiv.data.model.SearchHistoryEntry
import moe.huiguang.pixiv.data.model.SearchMode
import moe.huiguang.pixiv.data.model.TrendingTagItem
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.search.MultiTagQuery
import moe.huiguang.pixiv.data.store.ContentFilter
import moe.huiguang.pixiv.data.store.ImageQuality
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.AdaptiveTokens
import moe.huiguang.pixiv.design.CenteredReadableBox
import moe.huiguang.pixiv.design.components.CircleTopBarButton
import moe.huiguang.pixiv.design.components.GlowChip
import moe.huiguang.pixiv.design.components.RetryErrorState
import moe.huiguang.pixiv.design.components.RetryableImage
import moe.huiguang.pixiv.design.components.artworkSource
import moe.huiguang.pixiv.design.components.captureBeforePress
import moe.huiguang.pixiv.design.components.motionBar
import moe.huiguang.pixiv.design.components.rememberControlAnchor
import moe.huiguang.pixiv.design.components.rememberArtworkAnchor
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.components.touchSelection
import moe.huiguang.pixiv.design.components.withMotion
import moe.huiguang.pixiv.design.components.TagButton
import moe.huiguang.pixiv.design.components.formatThrowableMarker
import moe.huiguang.pixiv.design.components.isDarkBackdrop
import moe.huiguang.pixiv.design.components.listMaxDecodeSizePx
import moe.huiguang.pixiv.design.components.rememberCardPressIndication
import moe.huiguang.pixiv.design.components.resolveListThumbUrl
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.design.shape.CachedCouiShape
import moe.huiguang.pixiv.ui.common.smoothScrollListToTop
import moe.huiguang.pixiv.ui.common.rememberTopBarMenuBounds

private const val COLLAPSED_SEARCH_HISTORY_COUNT = 12
private val SEARCH_PAGE_STIFFNESS = ((2.0 * PI / 0.35) * (2.0 * PI / 0.35)).toFloat()
private val TrendingTagCardShape = CachedCouiShape(14.dp, 3f)

@Stable
class SearchTabState internal constructor(
    val scrollState: LazyListState,
    internal val tokenizedState: TokenizedSearchState,
    private val searchingState: MutableState<Boolean>,
    private val modeKeyState: MutableState<String>,
    private val focusPendingState: MutableState<Boolean>,
    private val confirmClearState: MutableState<Boolean>,
    private val refreshTickState: MutableIntState,
    private val trendingTagsState: MutableState<List<TrendingTagItem>>,
    private val trendingLoadingState: MutableState<Boolean>,
    private val trendingErrorState: MutableState<String?>,
    private val trendingLoadedKeyState: MutableState<String?>,
) {
    var searching: Boolean
        get() = searchingState.value
        set(value) { searchingState.value = value }
    var modeKey: String
        get() = modeKeyState.value
        set(value) { modeKeyState.value = value }
    var focusPending: Boolean
        get() = focusPendingState.value
        set(value) { focusPendingState.value = value }
    var confirmClear: Boolean
        get() = confirmClearState.value
        set(value) { confirmClearState.value = value }
    var refreshTick: Int
        get() = refreshTickState.intValue
        set(value) { refreshTickState.intValue = value }
    var trendingTags: List<TrendingTagItem>
        get() = trendingTagsState.value
        set(value) { trendingTagsState.value = value }
    var trendingLoading: Boolean
        get() = trendingLoadingState.value
        set(value) { trendingLoadingState.value = value }
    var trendingError: String?
        get() = trendingErrorState.value
        set(value) { trendingErrorState.value = value }
    var trendingLoadedKey: String?
        get() = trendingLoadedKeyState.value
        set(value) { trendingLoadedKeyState.value = value }
}

@Composable
fun rememberSearchTabState(): SearchTabState {
    val scrollState = rememberLazyListState()
    val tokenizedState = rememberSaveable(saver = TokenizedSearchState.Saver) { TokenizedSearchState() }
    val searchingState = rememberSaveable { mutableStateOf(false) }
    val modeKeyState = rememberSaveable { mutableStateOf("keyword") }
    val focusPendingState = remember { mutableStateOf(false) }
    val confirmClearState = remember { mutableStateOf(false) }
    val refreshTickState = remember { mutableIntStateOf(0) }
    val trendingTagsState = remember { mutableStateOf<List<TrendingTagItem>>(emptyList()) }
    val trendingLoadingState = remember { mutableStateOf(false) }
    val trendingErrorState = remember { mutableStateOf<String?>(null) }
    val trendingLoadedKeyState = remember { mutableStateOf<String?>(null) }
    return remember(scrollState) {
        SearchTabState(
            scrollState = scrollState,
            tokenizedState = tokenizedState,
            searchingState = searchingState,
            modeKeyState = modeKeyState,
            focusPendingState = focusPendingState,
            confirmClearState = confirmClearState,
            refreshTickState = refreshTickState,
            trendingTagsState = trendingTagsState,
            trendingLoadingState = trendingLoadingState,
            trendingErrorState = trendingErrorState,
            trendingLoadedKeyState = trendingLoadedKeyState,
        )
    }
}

/**
 * Search overlay chrome: uses the exact Home top-row title geometry (`30.sp` -> `20.sp`
 * GPU scale inside `64.dp`, `20.dp` horizontal padding), keeps the right `(⋮)` action button
 * pinned at top on scroll while shrinking the docked [SearchBar] horizontally to make room for it,
 * and smoothly expands [SearchBar] to full width with COUI's sticky cancel capsule when searching.
 */
@Composable
fun SearchTopBar(
    tabState: SearchTabState,
    hasSearchHistory: Boolean,
    backdrop: CouiBackdrop,
    staticBackdrop: CouiBackdrop = backdrop,
    statusTop: Dp,
    onSubmit: (String, SearchMode) -> Unit,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val effectDark = isDarkBackdrop(colors.background)
    val density = LocalDensity.current
    var menuExpanded by remember { mutableStateOf(false) }
    val scrollState = tabState.scrollState
    val collapsed by remember(scrollState) {
        derivedStateOf { scrollState.firstVisibleItemIndex > 0 || scrollState.firstVisibleItemScrollOffset > 8 }
    }
    val scrollProgress by animateFloatAsState(
        targetValue = if (collapsed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.88f, stiffness = 460f),
        label = "searchScrollCollapse",
    )
    val searchActiveProgress by animateFloatAsState(
        targetValue = if (tabState.searching) 1f else 0f,
        animationSpec = spring(dampingRatio = 1f, stiffness = SEARCH_PAGE_STIFFNESS),
        label = "searchActiveState",
    )
    val mode = if (tabState.modeKey == "tag") SearchMode.TAG else SearchMode.KEYWORD
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val closeSearch = {
        tabState.searching = false
        tabState.focusPending = false
        tabState.tokenizedState.clearAll()
        keyboard?.hide()
        focusManager.clearFocus(force = true)
        Unit
    }
    BackHandler(enabled = tabState.searching, onBack = closeSearch)

    val riseProgress = maxOf(scrollProgress, searchActiveProgress).coerceIn(0f, 1f)
    val shrinkProgress = (scrollProgress * (1f - searchActiveProgress)).coerceIn(0f, 1f)
    val titleRowHeightDp = statusTop + 64.dp
    val searchBaseTopDp = titleRowHeightDp + 6.dp
    val searchShiftYDp = 6.dp - (64.dp + 6.dp)
    val expandedTotalDp = searchBaseTopDp + CouiSearchBarDefaults.height
    val collapsedTotalDp = titleRowHeightDp
    val collapseSpanDp = (expandedTotalDp - collapsedTotalDp).coerceAtLeast(0.dp)
    val searchBaseTopPx = with(density) { searchBaseTopDp.roundToPx() }
    val searchShiftYPx = with(density) { searchShiftYDp.toPx() }
    // Right More button sits at end = 20.dp (40.dp wide -> left edge at end = 60.dp).
    // SearchBar has built-in 16.dp horizontal margin, so +52.dp leaves an 8.dp gap beside More.
    val collapsedEndReservePx = with(density) { 52.dp.roundToPx() }
    val searchMaxWidthPx = with(density) { AdaptiveTokens.SearchBarMaxWidth.roundToPx() }

    val baseTitleStyle = remember(colors.title) {
        TextStyle(
            color = colors.title,
            fontSize = 30.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }

    // COUI SearchBar passes blurRadius = 0f in systemMaterial(), so supply a
    // pre-blurred backdrop matching COUI's 14.dp frosted glass blur for both the SearchBar and
    // its Cancel capsule, while keeping SearchBar outside TopAppBarSurface's LocalCouiToolbarBackdrop.
    val searchBlurPx = with(density) { 14.dp.toPx() }
    val searchBackdrop = rememberCouiBackdrop()

    Box(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer { alpha = 0.001f }
                .couiBackdrop(searchBackdrop)
                .drawCouiBackdrop(
                    backdrop = backdrop,
                    shape = { RectangleShape },
                    effects = { blur(searchBlurPx, TileMode.Mirror) },
                ),
        )

        TopAppBarSurface(
            modifier = Modifier.fillMaxWidth(),
            backdrop = backdrop,
            fadeHeight = 76.dp,
            referenceBlurRadius = 8.dp,
            bottomExtension = 6.dp,
            backgroundAlpha = riseProgress,
            gradientColor = colors.background,
            dark = dark,
            topExtension = { collapseSpanDp * riseProgress },
        ) {
            Spacer(
                Modifier
                    .fillMaxWidth()
                    .motionBar(top = true, role = BarRole.Surface)
                    .height(collapsedTotalDp + collapseSpanDp * (1f - riseProgress)),
            )
        }

        Layout(
            modifier = Modifier.fillMaxWidth(),
            content = {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = statusTop)
                        .height(64.dp)
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val isRtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
                    BasicText(
                        text = stringResource(R.string.tab_search),
                        style = baseTitleStyle,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.graphicsLayer {
                            val s = 1f + (20f / 30f - 1f) * riseProgress
                            scaleX = s
                            scaleY = s
                            alpha = (1f - riseProgress * 1.45f).coerceIn(0f, 1f)
                            transformOrigin = TransformOrigin(if (isRtl) 1f else 0f, 0.5f)
                        },
                    )
                    Spacer(Modifier.weight(1f))
                    val actionOutsets = remember { LayerOutsets(all = 48.dp) }
                    val actionAlpha = (1f - searchActiveProgress).coerceIn(0f, 1f).let {
                        if (tabState.searching) it.pow(3) else it
                    }
                    val actionScale = 0.85f + 0.15f * actionAlpha
                    if (actionAlpha > 0.01f) {
                        val menuBounds = rememberTopBarMenuBounds(offsetY = 8.dp)
                        Box(
                            menuBounds.anchorModifier
                                .graphicsLayer {
                                    alpha = actionAlpha
                                    scaleX = actionScale
                                    scaleY = actionScale
                                    outsets = actionOutsets
                                }
                                .then(if (tabState.searching) Modifier.clearAndSetSemantics {} else Modifier),
                        ) {
                            CircleTopBarButton(
                                icon = CouiIcons.Filled.More,
                                contentDescription = stringResource(R.string.action_more),
                                onClick = { menuExpanded = true },
                                backdrop = backdrop,
                                dark = effectDark,
                                blurRadius = 0f,
                                whiteMaterial = false,
                                segmentMaterial = true,
                                staticSurface = false,
                            )
                            Menu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false },
                                modifier = menuBounds.menuModifier(minWidth = 168.dp),
                                offset = DpOffset(0.dp, 8.dp),
                                items = listOf(
                                    CouiMenuItem(
                                        value = 0,
                                        text = stringResource(R.string.search_refresh_trending),
                                    ),
                                    CouiMenuItem(
                                        value = 1,
                                        text = stringResource(R.string.search_clear_term_history),
                                        dividerBefore = true,
                                        enabled = hasSearchHistory,
                                    ),
                                ),
                                onItemClick = touchSelection { item ->
                                    menuExpanded = false
                                    when (item.value) {
                                        0 -> tabState.refreshTick++
                                        1 -> tabState.confirmClear = true
                                    }
                                },
                            )
                        }
                    }
                }

                TokenizedSearchBar(
                    state = tabState.tokenizedState,
                    expanded = tabState.searching,
                    onExpandedChange = { expanded ->
                        if (expanded) {
                            tabState.searching = true
                            tabState.focusPending = true
                        } else {
                            closeSearch()
                        }
                    },
                    placeholder = stringResource(R.string.search_placeholder),
                    cancelText = stringResource(R.string.action_cancel),
                    clearDescription = stringResource(R.string.search_clear),
                    backdrop = searchBackdrop,
                    dark = dark,
                    commitOnSpace = mode == SearchMode.TAG || tabState.tokenizedState.tokens.isNotEmpty(),
                    focusPending = tabState.focusPending,
                    onFocused = { tabState.focusPending = false },
                    onSearch = {
                        val snapshot = tabState.tokenizedState.snapshot
                        val combined = snapshot.combinedQuery()
                        if (combined.isNotEmpty()) {
                            val resolvedMode = if (snapshot.tokens.isNotEmpty()) tabState.tokenizedState.scope else mode
                            onSubmit(combined, resolvedMode)
                        }
                    },
                    shadowProgress = 1f,
                )
            },
        ) { measurables, constraints ->
            val headerPlaceable = measurables[0].measure(
                constraints.copy(minHeight = 0),
            )
            val endReserve = (collapsedEndReservePx * shrinkProgress).roundToInt()
            val availableW = (constraints.maxWidth - endReserve).coerceAtLeast(0)
            val searchW = availableW.coerceAtMost(searchMaxWidthPx)
            val searchX = (availableW - searchW) / 2
            val searchPlaceable = measurables[1].measure(
                Constraints.fixedWidth(searchW),
            )
            val expandedH = searchBaseTopPx + searchPlaceable.height
            val searchY = (searchBaseTopPx + searchShiftYPx * riseProgress).roundToInt()
            val collapsedH = maxOf(headerPlaceable.height, searchY + searchPlaceable.height)
            val totalH = (expandedH + (collapsedH - expandedH) * riseProgress).roundToInt()
                .coerceAtLeast(headerPlaceable.height)
            layout(constraints.maxWidth, totalH) {
                headerPlaceable.placeRelative(0, 0)
                searchPlaceable.placeRelative(searchX, searchY)
            }
        }
    }
}

/**
 * The search tab, decoupled from work browsing history (`HistoryScreen`):
 * - docked COUI search pill & keyword/tag mode switch;
 * - dedicated search-term history chips (tap to re-run, long-press to remove, expand/clear);
 * - optional bookmarked tags shortcut section;
 * - PixEz-inspired recommended/trending tags cover grid (tap to search tag, long-press cover for artwork).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchTab(
    padding: PaddingValues,
    api: PixivApi,
    settings: SettingsStore,
    tabState: SearchTabState = rememberSearchTabState(),
    staticBackdrop: CouiBackdrop,
    scrollToTopTick: Int = 0,
    onScrollToTopFinished: () -> Unit = {},
    onSubmitSearch: (String, SearchMode) -> Unit,
    onOpenWork: (kind: String, id: String) -> Unit = { _, _ -> },
    onOpenAuthor: (uid: String) -> Unit = {},
    onLogin: () -> Unit = {},
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val windowBackdrop = rememberCouiWindowBackdrop()
    val effectDark = isDarkBackdrop(colors.background)
    val state by settings.state.collectAsState()
    val density = LocalDensity.current
    val scrollState = tabState.scrollState
    val overscroll = rememberCouiOverscrollEffect()

    var historyExpanded by rememberSaveable { mutableStateOf(false) }
    var pendingDeleteQuery by rememberSaveable { mutableStateOf<String?>(null) }
    var lastDeleteQuery by rememberSaveable { mutableStateOf("") }
    if (pendingDeleteQuery != null) {
        lastDeleteQuery = pendingDeleteQuery.orEmpty()
    }

    var handledScrollToTopTick by rememberSaveable { mutableIntStateOf(scrollToTopTick) }
    LaunchedEffect(scrollToTopTick) {
        if (scrollToTopTick > handledScrollToTopTick) {
            handledScrollToTopTick = scrollToTopTick
            try {
                smoothScrollListToTop(scrollState, density.density)
            } finally {
                onScrollToTopFinished()
            }
        }
    }

    val loadKey = "${state.session?.userId.orEmpty()}|${state.contentFilter.allowR18Search}|${tabState.refreshTick}"
    LaunchedEffect(loadKey) {
        if (tabState.trendingLoadedKey == loadKey && tabState.trendingTags.isNotEmpty()) {
            return@LaunchedEffect
        }
        tabState.trendingLoading = true
        tabState.trendingError = null
        try {
            val fetched = api.trendingTagItems(
                limit = 36,
                includeAdult = state.contentFilter.allowR18Search,
            )
            tabState.trendingTags = fetched
            tabState.trendingLoadedKey = loadKey
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            tabState.trendingError = formatThrowableMarker(e)
        } finally {
            tabState.trendingLoading = false
        }
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val activeTopMin = statusTop + 6.dp + CouiSearchBarDefaults.height + 6.dp
    val defaultTop = statusTop + 64.dp + 6.dp + CouiSearchBarDefaults.height + 4.dp
    val activeProgress by animateFloatAsState(
        targetValue = if (tabState.searching) 1f else 0f,
        animationSpec = spring(dampingRatio = 1f, stiffness = SEARCH_PAGE_STIFFNESS),
        label = "searchListTop",
    )
    val listTopPadding = defaultTop - (defaultTop - activeTopMin) * activeProgress

    val draftText = tabState.tokenizedState.draftText
    val committedTokens = tabState.tokenizedState.tokens
    val showSelectedTags = tabState.searching && committedTokens.isNotEmpty()
    LaunchedEffect(tabState.searching) {
        if (tabState.searching &&
            (scrollState.firstVisibleItemIndex > 0 || scrollState.firstVisibleItemScrollOffset > 0)
        ) {
            scrollState.animateScrollToItem(0)
        }
    }
    val activeFilterQuery = draftText.trim()
    val activeMode = if (tabState.modeKey == "tag" || committedTokens.isNotEmpty()) {
        SearchMode.TAG
    } else {
        SearchMode.KEYWORD
    }
    val autocomplete = rememberSearchAutocompleteController(
        draftInput = draftText,
        committedTokens = committedTokens,
        mode = activeMode,
        enabled = tabState.searching,
        api = api,
        settingsState = state,
        trendingTags = tabState.trendingTags,
    )
    val hasAutocompleteContent = autocomplete.suggestions.isNotEmpty() ||
        autocomplete.remoteLoading ||
        autocomplete.keywordEntityLoading ||
        autocomplete.authorSuggestions.isNotEmpty() ||
        autocomplete.authorsRequireLogin ||
        autocomplete.workSuggestions.isNotEmpty()
    // A chip navigation writes history synchronously. Pin the rows above the
    // source until the next search interaction so SharedView can return to it.
    var pinnedHistory by remember(tabState.refreshTick, tabState.searching, activeFilterQuery) {
        mutableStateOf<List<SearchHistoryEntry>?>(null)
    }
    val history = pinnedHistory ?: state.searchHistory
    val filteredSearchHistory = remember(history, activeFilterQuery) {
        if (activeFilterQuery.isEmpty()) {
            history
        } else {
            history.filter { it.query.contains(activeFilterQuery, ignoreCase = true) }
        }
    }
    val visibleTrendingTags = remember(tabState.trendingTags, state.contentFilter, activeFilterQuery) {
        tabState.trendingTags.filter { item ->
            val tags = listOfNotNull(
                item.tag.takeIf { it.isNotBlank() },
                item.translatedName.takeIf { it.isNotBlank() },
            )
            !state.contentFilter.shouldHide(item.xRestrict, item.aiType, tags) &&
                (activeFilterQuery.isEmpty() ||
                    item.tag.contains(activeFilterQuery, ignoreCase = true) ||
                    item.translatedName.contains(activeFilterQuery, ignoreCase = true))
        }
    }
    val visibleFavoriteTags = remember(state.favoriteTags, state.contentFilter) {
        state.favoriteTags.filterNot { tag -> state.contentFilter.hasBlockedTag(listOf(tag)) }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .consumeWindowInsets(padding),
    ) {
        val gridColumns = ((maxWidth.coerceAtMost(AdaptiveTokens.ReadableMaxWidth) - 32.dp) / 118.dp)
            .toInt()
            .coerceIn(3, 6)
        val trendingRows = remember(visibleTrendingTags, gridColumns) {
            visibleTrendingTags.chunked(gridColumns)
        }

        LazyColumn(
            state = scrollState,
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(rememberCouiImeInsets()),
            overscrollEffect = overscroll,
            contentPadding = PaddingValues(
                top = listTopPadding,
                bottom = navBottom + 96.dp,
            ),
        ) {
            // Reserve the exact height once. Two independently expanding items can draw over
            // the suggestions while the selection wraps or the last chip is removed.
            item(key = "search-controls") {
                if (showSelectedTags) {
                    SelectedTagSection(
                        state = tabState.tokenizedState,
                        active = true,
                        backdrop = staticBackdrop,
                        dark = effectDark,
                        modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
                    )
                } else {
                    CenteredReadableBox {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            GlowChip(
                                text = stringResource(R.string.search_mode_keyword),
                                onClick = { tabState.modeKey = "keyword" },
                                selected = tabState.modeKey == "keyword",
                                backdrop = staticBackdrop,
                                dark = effectDark,
                            )
                            GlowChip(
                                text = stringResource(R.string.search_mode_tag),
                                onClick = { tabState.modeKey = "tag" },
                                selected = tabState.modeKey == "tag",
                                backdrop = staticBackdrop,
                                dark = effectDark,
                            )
                        }
                    }
                }
            }

            if (tabState.searching && hasAutocompleteContent) {
                item(key = "autocomplete-suggestions") {
                    Column(Modifier.animateItem(fadeInSpec = tween(180), placementSpec = null, fadeOutSpec = null)) {
                        SearchAutocompleteColumnContent(
                            state = autocomplete,
                            backdrop = staticBackdrop,
                            contentFilter = state.contentFilter,
                            listQuality = state.listQuality,
                            dark = dark,
                            colors = colors,
                            onSelectSuggestion = { suggestion ->
                                when {
                                    suggestion.kind == SearchSuggestionKind.DIRECT -> {
                                        when (val direct = suggestion.directIntent) {
                                            is moe.huiguang.pixiv.data.search.SearchIntent.Direct -> when (direct.kind) {
                                                moe.huiguang.pixiv.data.search.SearchIntent.Kind.AUTHOR -> onOpenAuthor(direct.id)
                                                moe.huiguang.pixiv.data.search.SearchIntent.Kind.NOVEL -> onOpenWork("novel", direct.id)
                                                else -> onOpenWork("illust", direct.id)
                                            }
                                            else -> onSubmitSearch(suggestion.text, activeMode)
                                        }
                                    }
                                    committedTokens.isNotEmpty() -> {
                                        val combined = MultiTagQuery.combineQuery(committedTokens, suggestion.text)
                                        if (combined.isNotEmpty()) {
                                            tabState.modeKey = "tag"
                                            onSubmitSearch(combined, tabState.tokenizedState.scope)
                                        }
                                    }
                                    else -> {
                                        val resolvedMode = when (suggestion.kind) {
                                            SearchSuggestionKind.HISTORY -> suggestion.historyMode ?: activeMode
                                            SearchSuggestionKind.FAVORITE,
                                            SearchSuggestionKind.TRENDING,
                                            SearchSuggestionKind.REMOTE -> SearchMode.TAG
                                            SearchSuggestionKind.DIRECT -> activeMode
                                        }
                                        onSubmitSearch(suggestion.text, resolvedMode)
                                    }
                                }
                            },
                            onAppendSuggestion = { suggestion ->
                                tabState.modeKey = "tag"
                                tabState.tokenizedState.appendBubble(suggestion.text)
                                tabState.focusPending = true
                            },
                            onOpenAuthor = onOpenAuthor,
                            onOpenWork = { item ->
                                val kind = if (item.category == SearchCategory.NOVEL) "novel" else "illust"
                                onOpenWork(kind, item.id)
                            },
                            onLogin = onLogin,
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }

            if (filteredSearchHistory.isNotEmpty()) {
                item(key = "search-history-header") {
                    CenteredReadableBox {
                        SearchSectionHeader(
                            title = stringResource(R.string.search_history_label),
                            actionLabel = if (activeFilterQuery.isEmpty()) {
                                stringResource(R.string.action_clear)
                            } else {
                                null
                            },
                            onAction = { tabState.confirmClear = true },
                            dark = dark,
                            colors = colors,
                        )
                    }
                }

                item(key = "search-history-chips") {
                    val hiddenCount = (filteredSearchHistory.size - COLLAPSED_SEARCH_HISTORY_COUNT).coerceAtLeast(0)
                    val canCollapse = activeFilterQuery.isEmpty() && hiddenCount > 0
                    val extraAlpha by animateFloatAsState(
                        targetValue = if (historyExpanded) 1f else 0f,
                        animationSpec = tween(180),
                        label = "searchHistoryReveal",
                    )
                    val displayed = if (canCollapse && !historyExpanded) {
                        filteredSearchHistory.take(COLLAPSED_SEARCH_HISTORY_COUNT)
                    } else {
                        filteredSearchHistory
                    }
                    CenteredReadableBox {
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateContentSize(spring(dampingRatio = 0.88f, stiffness = 460f))
                                .padding(horizontal = 16.dp)
                                .padding(top = 4.dp, bottom = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            displayed.forEachIndexed { index, entry ->
                                androidx.compose.runtime.key(entry.mode, entry.query) {
                                    SearchHistoryTermChip(
                                        entry = entry,
                                        modifier = if (canCollapse && index >= COLLAPSED_SEARCH_HISTORY_COUNT) {
                                            Modifier.graphicsLayer { alpha = extraAlpha }
                                        } else Modifier,
                                        backdrop = staticBackdrop,
                                        dark = effectDark,
                                        onClick = {
                                            pinnedHistory = history
                                            if (tabState.searching && committedTokens.isNotEmpty() &&
                                                !MultiTagQuery.isCompoundTagQuery(entry.query)
                                            ) {
                                                val combined = MultiTagQuery.combineQuery(committedTokens, entry.query)
                                                if (combined.isNotEmpty()) {
                                                    tabState.modeKey = "tag"
                                                    onSubmitSearch(combined, tabState.tokenizedState.scope)
                                                }
                                            } else {
                                                val entryMode = SearchMode.fromKey(entry.mode)
                                                onSubmitSearch(entry.query, entryMode)
                                            }
                                        },
                                        onLongClick = {
                                            pendingDeleteQuery = entry.query
                                        },
                                    )
                                }
                            }
                            if (canCollapse) {
                                GlowChip(
                                    text = if (historyExpanded) {
                                        stringResource(R.string.search_history_collapse)
                                    } else {
                                        stringResource(
                                            R.string.search_history_expand,
                                            hiddenCount,
                                        )
                                    },
                                    onClick = { historyExpanded = !historyExpanded },
                                    backdrop = staticBackdrop,
                                    dark = effectDark,
                                    chipTabShadow = true,
                                    textColor = colors.accent,
                                )
                            }
                        }
                    }
                }
            }

            if (visibleFavoriteTags.isNotEmpty() && activeFilterQuery.isEmpty()) {
                item(key = "favorite-tags-header") {
                    CenteredReadableBox {
                        SearchSectionHeader(
                            title = stringResource(R.string.search_favorite_tags_label),
                            actionLabel = null,
                            onAction = {},
                            dark = dark,
                            colors = colors,
                        )
                    }
                }
                item(key = "favorite-tags-chips") {
                    CenteredReadableBox {
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .padding(top = 4.dp, bottom = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            visibleFavoriteTags.forEach { tag ->
                                androidx.compose.runtime.key(tag) {
                                    val chip = rememberControlAnchor(tag, 20.dp)
                                    TagButton(
                                        modifier = Modifier.artworkSource(chip).captureBeforePress(chip),
                                        text = "#$tag",
                                        onClick = {
                                            pinnedHistory = history
                                            if (tabState.searching && committedTokens.isNotEmpty()) {
                                                val combined = MultiTagQuery.combineQuery(committedTokens, tag)
                                                if (combined.isNotEmpty()) {
                                                    tabState.modeKey = "tag"
                                                    chip.withMotion { onSubmitSearch(combined, tabState.tokenizedState.scope) }
                                                }
                                            } else {
                                                chip.withMotion { onSubmitSearch(tag, SearchMode.TAG) }
                                            }
                                        },
                                        backdrop = staticBackdrop,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val isDirectLookup = tabState.searching &&
                autocomplete.suggestions.firstOrNull()?.kind == SearchSuggestionKind.DIRECT
            if (!isDirectLookup) {
                item(key = "trending-header") {
                    CenteredReadableBox {
                        SearchSectionHeader(
                            title = stringResource(R.string.search_trending_tags_label),
                            actionLabel = stringResource(R.string.search_refresh_trending_short),
                            actionIcon = LucideThin.RotateCcw,
                            onAction = { tabState.refreshTick++ },
                            dark = dark,
                            colors = colors,
                        )
                    }
                }

                when {
                    tabState.trendingLoading && visibleTrendingTags.isEmpty() -> {
                        items(count = 3, key = { "trend-skeleton-$it" }) {
                            CenteredReadableBox {
                                TrendingTagSkeletonRow(
                                    columns = gridColumns,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }

                    tabState.trendingError != null && visibleTrendingTags.isEmpty() -> {
                        item(key = "trend-error") {
                            CenteredReadableBox {
                                RetryErrorState(
                                    error = tabState.trendingError,
                                    onRetry = { tabState.refreshTick++ },
                                    backdrop = staticBackdrop,
                                    fillScreen = false,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp),
                                )
                            }
                        }
                    }

                    trendingRows.isEmpty() -> {
                        item(key = "trend-empty") {
                            CenteredReadableBox {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 24.dp, vertical = 28.dp),
                                ) {
                                    Text(
                                        text = stringResource(
                                            if (activeFilterQuery.isNotEmpty()) {
                                                R.string.search_no_matching_tags
                                            } else {
                                                R.string.search_tip
                                            },
                                        ),
                                        kind = CouiTextKind.ItemSummary,
                                        color = colors.summary,
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        itemsIndexed(
                            items = trendingRows,
                            key = { index, row -> "trend-row-$index-${row.firstOrNull()?.tag.orEmpty()}" },
                            contentType = { _, _ -> "trendingTagRow" },
                        ) { _, row ->
                            CenteredReadableBox {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    row.forEach { item ->
                                        TrendingTagCard(
                                            item = item,
                                            dark = dark,
                                            contentFilter = state.contentFilter,
                                            listQuality = state.listQuality,
                                            onClick = {
                                                if (tabState.searching && committedTokens.isNotEmpty()) {
                                                    val combined = MultiTagQuery.combineQuery(committedTokens, item.tag)
                                                    if (combined.isNotEmpty()) {
                                                        tabState.modeKey = "tag"
                                                        onSubmitSearch(combined, tabState.tokenizedState.scope)
                                                    }
                                                } else {
                                                    onSubmitSearch(item.tag, SearchMode.TAG)
                                                }
                                            },
                                            onLongClick = {
                                                if (item.illustId.isNotBlank()) {
                                                    onOpenWork("illust", item.illustId)
                                                }
                                            },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    repeat(gridColumns - row.size) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val dialogMaterial = if (windowBackdrop != null) CouiDialogDefaults.material(dark) else null
    val destructiveColors = CouiDialogDefaults.primaryActionColors(CouiDialogDefaults.colors(dark).destructive)

    Dialog(
        visible = tabState.confirmClear,
        onDismissRequest = { tabState.confirmClear = false },
        title = stringResource(R.string.search_clear_term_history),
        message = stringResource(R.string.search_clear_term_history_message),
        placement = rememberAdaptiveDialogPlacement(),
        material = dialogMaterial,
        backdrop = windowBackdrop,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.action_clear),
            onClick = touchAction(HapticFeedbackType.Confirm) {
                settings.clearSearchHistory()
                pinnedHistory = null
                tabState.confirmClear = false
            },
            style = CouiDialogActionStyle.Primary,
            colors = destructiveColors,
        ),
        dismissAction = CouiDialogAction(
            text = stringResource(R.string.action_cancel),
            onClick = touchAction { tabState.confirmClear = false },
        ),
    )

    Dialog(
        visible = pendingDeleteQuery != null,
        onDismissRequest = { pendingDeleteQuery = null },
        title = stringResource(R.string.search_delete_term_title),
        message = stringResource(R.string.search_delete_term_message, lastDeleteQuery),
        placement = rememberAdaptiveDialogPlacement(),
        material = dialogMaterial,
        backdrop = windowBackdrop,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.action_confirm),
            onClick = touchAction(HapticFeedbackType.Confirm) {
                val target = pendingDeleteQuery
                pendingDeleteQuery = null
                if (target != null) {
                    settings.removeSearchHistory(target)
                    pinnedHistory = pinnedHistory?.filterNot { it.query.equals(target, ignoreCase = true) }
                }
            },
            style = CouiDialogActionStyle.Primary,
            colors = destructiveColors,
        ),
        dismissAction = CouiDialogAction(
            text = stringResource(R.string.action_cancel),
            onClick = touchAction { pendingDeleteQuery = null },
        ),
    )
}

@Composable
private fun SearchSectionHeader(
    title: String,
    actionLabel: String?,
    onAction: () -> Unit,
    dark: Boolean,
    colors: CouiPageColors,
    actionIcon: ImageVector? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            kind = CouiTextKind.ItemSummary,
            color = colors.summary,
            modifier = Modifier.weight(1f),
        )
        if (!actionLabel.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .clip(CouiCapsuleShape)
                    .softClickable(role = Role.Button, dark = dark, onClick = onAction)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (actionIcon != null) {
                    Image(
                        imageVector = actionIcon,
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(colors.summary),
                        modifier = Modifier.size(14.dp),
                    )
                }
                Text(
                    text = actionLabel,
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                )
            }
        }
    }
}

@Composable
private fun SearchHistoryTermChip(
    entry: SearchHistoryEntry,
    backdrop: CouiBackdrop,
    dark: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val mode = SearchMode.fromKey(entry.mode)
    val label = if (mode == SearchMode.KEYWORD) entry.query else
        MultiTagQuery.parseTokens(entry.query).joinToString(" ") { it.label(mode.tagScope) }
    val chip = rememberControlAnchor(label, 20.dp)
    GlowChip(
        modifier = modifier.artworkSource(chip).captureBeforePress(chip),
        text = label,
        onClick = { chip.withMotion(onClick) },
        onLongClick = onLongClick,
        backdrop = backdrop,
        dark = dark,
        chipTabShadow = true,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrendingTagCard(
    item: TrendingTagItem,
    dark: Boolean,
    contentFilter: ContentFilter,
    listQuality: ImageQuality = ImageQuality.MEDIUM,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CouiPageDefaults.themeColors()
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val indication = rememberCardPressIndication(TrendingTagCardShape, dark)
    val shouldBlur = contentFilter.shouldBlur(item.xRestrict, item.aiType)
    // The result header can show a different work. Animate the labelled tile, not a cover match.
    val tile = rememberArtworkAnchor(
        item.tag to item.thumbUrl, 14.dp, enabled = item.thumbUrl.isNotBlank(),
    )
    val showTranslation = item.translatedName.isNotBlank() &&
        !item.translatedName.equals(item.tag, ignoreCase = true)

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .artworkSource(tile)
            .captureBeforePress(tile)
            .clip(TrendingTagCardShape)
            .background(colors.card, TrendingTagCardShape)
            .combinedClickable(
                interactionSource = interaction,
                indication = indication,
                role = Role.Button,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    tile.withMotion(onClick)
                },
                onLongClick = {
                    // combinedClickable already delivers the platform long-press haptic.
                    tile.withMotion(onLongClick)
                },
            ),
    ) {
        if (item.thumbUrl.isNotBlank()) {
            val resolvedThumbUrl = remember(item.thumbUrl, listQuality) {
                resolveListThumbUrl(item.thumbUrl, listQuality)
            }
            RetryableImage(
                url = resolvedThumbUrl,
                contentDescription = item.tag,
                onReadyChanged = tile?.let { anchor -> { anchor.ready = it } },
                contentScale = ContentScale.Crop,
                allowRgb565 = listQuality != ImageQuality.ORIGINAL,
                maxDecodeSizePx = listMaxDecodeSizePx(listQuality),
                showLoadingSpinner = !shouldBlur,
                spinnerColor = colors.accent.copy(alpha = 0.82f),
                spinnerSize = 20.dp,
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (shouldBlur) Modifier.blur(18.dp) else Modifier),
            )
        } else {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(colors.accent.copy(alpha = if (dark) 0.24f else 0.14f)),
            )
        }

        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.38f to Color(0x28000000),
                        1.0f to Color(0xCC000000),
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BasicText(
                text = "#${item.tag}",
                style = TextStyle(
                    color = Color.White,
                    fontSize = 12.5.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
                maxLines = if (showTranslation) 1 else 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (showTranslation) {
                Spacer(Modifier.height(2.dp))
                BasicText(
                    text = item.translatedName,
                    style = TextStyle(
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.Normal,
                        textAlign = TextAlign.Center,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun TrendingTagSkeletonRow(
    columns: Int,
    modifier: Modifier = Modifier,
) {
    val placeholder = CouiTheme.colorScheme.outlineVariant
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        repeat(columns) {
            Box(
                Modifier
                    .weight(1f)
                    .aspectRatio(1f)
                    .clip(TrendingTagCardShape)
                    .background(placeholder, TrendingTagCardShape),
            )
        }
    }
}
