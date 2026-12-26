/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.home

import moe.huiguang.pixiv.design.components.placeChrome
import moe.huiguang.pixiv.design.components.captureBeforePress
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.overscroll
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.imageLoader
import coil3.request.Disposable
import coil3.request.ImageRequest
import coil3.request.allowRgb565
import coil3.size.Precision
import coil3.size.Size
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.CouiDialogPlacement
import com.itos.coui.dialog.Dialog
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.picker.CalendarPicker
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.segmentbutton.SegmentedControl
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.text.rememberCouiTextStyle
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.TopAppBarSurface
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.PixivisionSummary
import moe.huiguang.pixiv.data.model.SearchCategory
import moe.huiguang.pixiv.data.model.SearchItem
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.net.TranslationConfig
import moe.huiguang.pixiv.data.net.TranslationService
import moe.huiguang.pixiv.data.repo.EngagementRepository
import moe.huiguang.pixiv.data.store.HomeFeedCache
import moe.huiguang.pixiv.data.store.ImageQuality
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.AdaptiveTokens
import moe.huiguang.pixiv.design.CenteredReadableBox
import moe.huiguang.pixiv.design.WindowWidthTier
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.components.touchSelection
import moe.huiguang.pixiv.design.rememberAdaptiveGridColumns
import moe.huiguang.pixiv.design.rememberIsLandscapeSplit
import moe.huiguang.pixiv.design.rememberWindowWidthTier
import moe.huiguang.pixiv.design.components.ArtworkCard
import moe.huiguang.pixiv.design.components.ArtworkCardOuterShape
import moe.huiguang.pixiv.design.components.BarRole
import moe.huiguang.pixiv.design.components.CircleTopBarButton
import moe.huiguang.pixiv.design.components.GlowSurface
import moe.huiguang.pixiv.design.components.PrimaryButton
import moe.huiguang.pixiv.design.components.RetryErrorState
import moe.huiguang.pixiv.design.components.artworkSource
import moe.huiguang.pixiv.design.components.motionBar
import moe.huiguang.pixiv.design.components.rememberArtworkAnchor
import moe.huiguang.pixiv.design.components.withMotion
import moe.huiguang.pixiv.design.components.RetryableImage
import moe.huiguang.pixiv.design.components.WaterfallSkeleton
import moe.huiguang.pixiv.design.components.rememberAdaptiveSegmentedControlWidth
import moe.huiguang.pixiv.design.components.rememberCardPressIndication
import moe.huiguang.pixiv.design.components.resolveCardLiked
import moe.huiguang.pixiv.design.components.resolveWaterfallThumbUrl
import moe.huiguang.pixiv.design.components.toFavoriteEntry
import moe.huiguang.pixiv.design.components.waterfallMaxDecodeSizePx
import moe.huiguang.pixiv.ui.common.rememberTranslatedPixivisionCardTitle
import moe.huiguang.pixiv.ui.common.smoothScrollStaggeredGridToTop

internal const val HOME_SECTION_RECOMMEND = 0
internal const val HOME_SECTION_RANKING = 1
internal const val HOME_SECTION_DYNAMICS = 2
internal const val HOME_SECTION_BOOKMARKS = 3
internal const val HOME_SECTION_COUNT = 4

internal const val HOME_FILTER_ILLUST = 1
internal const val HOME_FILTER_MANGA = 2
internal const val HOME_FILTER_NOVEL = 4
internal const val DEFAULT_HOME_WORK_FILTER = HOME_FILTER_ILLUST or HOME_FILTER_MANGA

private const val BOOKMARK_MENU_PUBLIC = -1
private const val BOOKMARK_MENU_PRIVATE = -2
private const val RANKING_MENU_PICK_DATE = 100
private const val RANKING_MENU_RESET_DATE = 101

private val MIN_RANKING_DATE: LocalDate = LocalDate.of(2007, 9, 13)
private val TOKYO_ZONE: ZoneId = ZoneId.of("Asia/Tokyo")

internal fun latestRankingDateJst(nowMillis: Long = System.currentTimeMillis()): LocalDate =
    Instant.ofEpochMilli(nowMillis).atZone(TOKYO_ZONE).toLocalDate().minusDays(1)

internal fun clampRankingDate(raw: String?, maxDate: LocalDate = latestRankingDateJst()): LocalDate {
    val parsed = raw?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    return (parsed ?: maxDate).coerceIn(MIN_RANKING_DATE, maxDate)
}

@Stable
class HomeTabState internal constructor(
    val gridStates: List<LazyStaggeredGridState>,
    private val sectionState: MutableIntState,
    private val recommendedFilterState: MutableIntState,
    private val rankingTabState: MutableIntState,
    private val rankingDateState: MutableState<String?>,
    private val rankingDatePickerVisibleState: MutableState<Boolean>,
    private val followingFilterState: MutableIntState,
    private val bookmarksFilterState: MutableIntState,
    private val bookmarkPrivateState: MutableState<Boolean>,
) {
    var section: Int
        get() = sectionState.intValue
        set(value) { sectionState.intValue = value.coerceIn(0, HOME_SECTION_COUNT - 1) }
    var recommendedFilter: Int
        get() = recommendedFilterState.intValue
        set(value) { recommendedFilterState.intValue = value }
    var rankingTab: Int
        get() = rankingTabState.intValue
        set(value) { rankingTabState.intValue = value }
    var rankingDate: String?
        get() = rankingDateState.value
        set(value) { rankingDateState.value = value?.takeIf { it.isNotBlank() } }
    var rankingDatePickerVisible: Boolean
        get() = rankingDatePickerVisibleState.value
        set(value) { rankingDatePickerVisibleState.value = value }
    var followingFilter: Int
        get() = followingFilterState.intValue
        set(value) { followingFilterState.intValue = value }
    var bookmarksFilter: Int
        get() = bookmarksFilterState.intValue
        set(value) { bookmarksFilterState.intValue = value }
    var bookmarkPrivate: Boolean
        get() = bookmarkPrivateState.value
        set(value) { bookmarkPrivateState.value = value }
}

@Composable
fun rememberHomeTabState(settings: SettingsStore? = null): HomeTabState {
    val initial = settings?.current
    val gridStates = List(HOME_SECTION_COUNT) { rememberLazyStaggeredGridState() }
    val sectionState = rememberSaveable { mutableIntStateOf(0) }
    val recommendedFilterState = rememberSaveable {
        mutableIntStateOf(initial?.homeRecommendedFilter ?: DEFAULT_HOME_WORK_FILTER)
    }
    val rankingTabState = rememberSaveable {
        mutableIntStateOf(initial?.homeRankingTab ?: 0)
    }
    val rankingDateState = rememberSaveable {
        mutableStateOf<String?>(null)
    }
    val rankingDatePickerVisibleState = remember {
        mutableStateOf(false)
    }
    val followingFilterState = rememberSaveable {
        mutableIntStateOf(initial?.homeFollowingFilter ?: DEFAULT_HOME_WORK_FILTER)
    }
    val bookmarksFilterState = rememberSaveable {
        mutableIntStateOf(initial?.homeBookmarksFilter ?: DEFAULT_HOME_WORK_FILTER)
    }
    val bookmarkPrivateState = rememberSaveable {
        mutableStateOf(initial?.homeBookmarkPrivate ?: false)
    }
    return remember(gridStates) {
        HomeTabState(
            gridStates = gridStates,
            sectionState = sectionState,
            recommendedFilterState = recommendedFilterState,
            rankingTabState = rankingTabState,
            rankingDateState = rankingDateState,
            rankingDatePickerVisibleState = rankingDatePickerVisibleState,
            followingFilterState = followingFilterState,
            bookmarksFilterState = bookmarksFilterState,
            bookmarkPrivateState = bookmarkPrivateState,
        )
    }
}

@Composable
fun HomeTopBar(
    tabState: HomeTabState,
    backdrop: CouiBackdrop,
    @Suppress("UNUSED_PARAMETER") staticBackdrop: CouiBackdrop = backdrop,
    statusTop: Dp,
    leftHanded: Boolean = false,
    settings: SettingsStore? = null,
) {
    val section = tabState.section.coerceIn(0, HOME_SECTION_COUNT - 1)
    val rankingTab = tabState.rankingTab
    val rankingDate = tabState.rankingDate
    val recommendedFilter = tabState.recommendedFilter
    val followingFilter = tabState.followingFilter
    val bookmarksFilter = tabState.bookmarksFilter
    val bookmarkPrivate = tabState.bookmarkPrivate
    val activeGrid = tabState.gridStates[section]
    val dark = CouiTheme.isDark
    val scope = rememberCoroutineScope()
    val windowBackdrop = rememberCouiWindowBackdrop()
    val isLargeScreen = rememberWindowWidthTier() != WindowWidthTier.Compact
    val maxRankingDate = remember { latestRankingDateJst() }
    var draftEpochDay by rememberSaveable { mutableLongStateOf(maxRankingDate.toEpochDay()) }
    var draftModeIndex by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(tabState.rankingDatePickerVisible) {
        if (tabState.rankingDatePickerVisible) {
            draftEpochDay = clampRankingDate(tabState.rankingDate, maxRankingDate).toEpochDay()
            draftModeIndex = if (tabState.rankingTab == 2) 1 else 0
        }
    }
    val collapsed by remember(activeGrid) {
        derivedStateOf {
            activeGrid.firstVisibleItemIndex > 0 || activeGrid.firstVisibleItemScrollOffset > 24
        }
    }
    val categoryItems = when (section) {
        HOME_SECTION_RANKING -> buildList {
            add(CouiMenuItem(0, stringResource(R.string.ranking_daily), selected = rankingTab == 0))
            add(CouiMenuItem(1, stringResource(R.string.ranking_weekly), selected = rankingTab == 1))
            add(CouiMenuItem(2, stringResource(R.string.ranking_monthly), selected = rankingTab == 2))
            add(CouiMenuItem(3, stringResource(R.string.ranking_rookie), selected = rankingTab == 3))
            add(CouiMenuItem(4, stringResource(R.string.filter_illust), selected = rankingTab == 4, dividerBefore = true))
            add(CouiMenuItem(5, stringResource(R.string.filter_manga), selected = rankingTab == 5))
            add(
                CouiMenuItem(
                    value = RANKING_MENU_PICK_DATE,
                    text = if (rankingDate != null) {
                        stringResource(R.string.ranking_pick_date_active, rankingDate)
                    } else {
                        stringResource(R.string.ranking_pick_date)
                    },
                    dividerBefore = true,
                ),
            )
            if (rankingDate != null) {
                add(
                    CouiMenuItem(
                        value = RANKING_MENU_RESET_DATE,
                        text = stringResource(R.string.ranking_reset_latest),
                    ),
                )
            }
        }

        HOME_SECTION_BOOKMARKS -> {
            val activeWorkFilter = bookmarksFilter
                .takeIf { (it and (HOME_FILTER_ILLUST or HOME_FILTER_MANGA or HOME_FILTER_NOVEL)) != 0 }
                ?: DEFAULT_HOME_WORK_FILTER
            listOf(
                CouiMenuItem(
                    value = BOOKMARK_MENU_PUBLIC,
                    text = stringResource(R.string.bookmarks_visibility_public),
                    selected = !bookmarkPrivate,
                ),
                CouiMenuItem(
                    value = BOOKMARK_MENU_PRIVATE,
                    text = stringResource(R.string.bookmarks_visibility_private),
                    selected = bookmarkPrivate,
                ),
                CouiMenuItem(
                    value = HOME_FILTER_ILLUST,
                    text = stringResource(R.string.filter_illust),
                    selected = (activeWorkFilter and HOME_FILTER_ILLUST) != 0,
                    dividerBefore = true,
                ),
                CouiMenuItem(
                    value = HOME_FILTER_MANGA,
                    text = stringResource(R.string.filter_manga),
                    selected = (activeWorkFilter and HOME_FILTER_MANGA) != 0,
                ),
                CouiMenuItem(
                    value = HOME_FILTER_NOVEL,
                    text = stringResource(R.string.filter_novel),
                    selected = (activeWorkFilter and HOME_FILTER_NOVEL) != 0,
                ),
            )
        }

        else -> {
            val activeWorkFilter = (if (section == HOME_SECTION_DYNAMICS) followingFilter else recommendedFilter)
                .takeIf { (it and (HOME_FILTER_ILLUST or HOME_FILTER_MANGA or HOME_FILTER_NOVEL)) != 0 }
                ?: DEFAULT_HOME_WORK_FILTER
            listOf(
                CouiMenuItem(
                    value = HOME_FILTER_ILLUST,
                    text = stringResource(R.string.filter_illust),
                    selected = (activeWorkFilter and HOME_FILTER_ILLUST) != 0,
                ),
                CouiMenuItem(
                    value = HOME_FILTER_MANGA,
                    text = stringResource(R.string.filter_manga),
                    selected = (activeWorkFilter and HOME_FILTER_MANGA) != 0,
                ),
                CouiMenuItem(
                    value = HOME_FILTER_NOVEL,
                    text = stringResource(R.string.filter_novel),
                    selected = (activeWorkFilter and HOME_FILTER_NOVEL) != 0,
                ),
            )
        }
    }
    HomeOverlayHeader(
        appTitle = stringResource(R.string.app_name),
        collapsed = collapsed,
        statusTop = statusTop,
        section = section,
        onSectionSelected = { tabState.section = it },
        categoryItems = categoryItems,
        menuHeaderText = if (section == HOME_SECTION_BOOKMARKS) null else stringResource(R.string.search_menu_category_header),
        shouldDismissMenu = { key ->
            section == HOME_SECTION_RANKING ||
                (section == HOME_SECTION_BOOKMARKS && (key == BOOKMARK_MENU_PUBLIC || key == BOOKMARK_MENU_PRIVATE))
        },
        onCategorySelected = { selectedKey ->
            when (section) {
                HOME_SECTION_RANKING -> when (selectedKey) {
                    RANKING_MENU_PICK_DATE -> {
                        draftEpochDay = clampRankingDate(tabState.rankingDate, maxRankingDate).toEpochDay()
                        draftModeIndex = if (tabState.rankingTab == 2) 1 else 0
                        tabState.rankingDatePickerVisible = true
                    }
                    RANKING_MENU_RESET_DATE -> {
                        tabState.rankingDate = null
                        scope.launch { tabState.gridStates[HOME_SECTION_RANKING].scrollToItem(0) }
                    }
                    else -> {
                        tabState.rankingTab = selectedKey
                        settings?.setHomeRankingTab(selectedKey)
                    }
                }
                HOME_SECTION_DYNAMICS -> {
                    val next = tabState.followingFilter xor selectedKey
                    if (next != 0) {
                        tabState.followingFilter = next
                        settings?.setHomeFollowingFilter(next)
                    }
                }
                HOME_SECTION_BOOKMARKS -> when (selectedKey) {
                    BOOKMARK_MENU_PUBLIC -> {
                        tabState.bookmarkPrivate = false
                        settings?.setHomeBookmarkPrivate(false)
                    }
                    BOOKMARK_MENU_PRIVATE -> {
                        tabState.bookmarkPrivate = true
                        settings?.setHomeBookmarkPrivate(true)
                    }
                    else -> {
                        val next = tabState.bookmarksFilter xor selectedKey
                        if (next != 0) {
                            tabState.bookmarksFilter = next
                            settings?.setHomeBookmarksFilter(next)
                        }
                    }
                }
                else -> {
                    val next = tabState.recommendedFilter xor selectedKey
                    if (next != 0) {
                        tabState.recommendedFilter = next
                        settings?.setHomeRecommendedFilter(next)
                    }
                }
            }
        },
        backdrop = backdrop,
        leftHanded = leftHanded,
    )
    val dialogMaterial = if (CouiDialogDefaults.isMaterialSupported() && windowBackdrop != null) {
        CouiDialogDefaults.material(dark)
    } else {
        null
    }
    val modeLabels = listOf(
        stringResource(R.string.ranking_mode_daily_short),
        stringResource(R.string.ranking_mode_monthly_short),
    )
    Dialog(
        visible = tabState.rankingDatePickerVisible,
        onDismissRequest = { tabState.rankingDatePickerVisible = false },
        title = stringResource(R.string.ranking_date_dialog_title),
        placement = if (isLargeScreen) CouiDialogPlacement.Center else CouiDialogPlacement.Bottom,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.action_confirm),
            onClick = touchAction(HapticFeedbackType.Confirm) {
                val chosenDate = LocalDate.ofEpochDay(draftEpochDay).coerceIn(MIN_RANKING_DATE, maxRankingDate)
                val targetTab = if (draftModeIndex == 1) 2 else 0
                tabState.rankingDate = chosenDate.toString()
                tabState.rankingTab = targetTab
                settings?.setHomeRankingTab(targetTab)
                tabState.rankingDatePickerVisible = false
                scope.launch { tabState.gridStates[HOME_SECTION_RANKING].scrollToItem(0) }
            },
            style = CouiDialogActionStyle.Primary,
        ),
        dismissAction = CouiDialogAction(
            text = stringResource(R.string.action_cancel),
            onClick = touchAction { tabState.rankingDatePickerVisible = false },
        ),
        material = dialogMaterial,
        backdrop = windowBackdrop,
    ) {
        SegmentedControl(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            labels = modeLabels,
            selectedIndex = draftModeIndex.coerceIn(0, 1),
            onSelected = touchSelection { draftModeIndex = it },
        )
        CalendarPicker(
            value = LocalDate.ofEpochDay(draftEpochDay).coerceIn(MIN_RANKING_DATE, maxRankingDate),
            onValueChange = { draftEpochDay = it.coerceIn(MIN_RANKING_DATE, maxRankingDate).toEpochDay() },
            dark = dark,
            minDate = MIN_RANKING_DATE,
            maxDate = maxRankingDate,
        )
    }
}

/**
 * Home: COUI collapsing [LargeTopAppBar] ("绘光") with the four-section
 * [SegmentedControl] (推荐 / 排行 / 动态 / 收藏) tucked cleanly underneath,
 * sliding the title off-screen to the left on collapse so the SegmentedControl
 * sits on the left beside the More button.
 */
@Composable
fun HomeScreen(
    padding: PaddingValues,
    api: PixivApi,
    settings: SettingsStore,
    cache: HomeFeedCache,
    tabState: HomeTabState = rememberHomeTabState(),
    engagement: EngagementRepository? = null,
    translation: TranslationService? = null,
    staticBackdrop: CouiBackdrop,
    refreshBackdrop: CouiBackdrop = staticBackdrop,
    scrollToTopTick: Int = 0,
    onScrollToTopFinished: () -> Unit = {},
    onOpenWork: (SearchItem) -> Unit,
    onOpenPixivision: (String) -> Unit,
    onLogin: () -> Unit,
) {
    val colors = CouiPageDefaults.themeColors()
    val settingsState by settings.state.collectAsState()
    val sessionId = settingsState.session?.userId

    val vm: HomeViewModel = viewModel(key = "home") {
        HomeViewModel(api, cache, sessionId, settingsState.recommendFilter)
    }
    LaunchedEffect(settingsState.recommendFilter) {
        vm.updateRecommendFilter(settingsState.recommendFilter)
    }
    LaunchedEffect(settingsState.contentFilter) {
        vm.updateContentFilter(settingsState.contentFilter)
    }
    val recommendR18State = Triple(
        settingsState.showR18InRecommend,
        settingsState.homeRecommendSource,
        settingsState.session?.hasCookie == true,
    )
    var lastRecommendR18State by remember { mutableStateOf(recommendR18State) }
    LaunchedEffect(recommendR18State, sessionId) {
        if (recommendR18State != lastRecommendR18State) {
            lastRecommendR18State = recommendR18State
            vm.refresh(sessionId, activeSection = HOME_SECTION_RECOMMEND)
        }
    }
    val state by vm.state.collectAsState()
    val rankingBuckets by vm.rankingBuckets.collectAsState()
    val rankingErrors by vm.rankingErrors.collectAsState()
    val rankingLoadingMore by vm.rankingLoadingMore.collectAsState()
    val rankingLoadMoreErrors by vm.rankingLoadMoreErrors.collectAsState()
    val rankingLoadMoreErrorMessages by vm.rankingLoadMoreErrorMessages.collectAsState()
    val rankingEndReached by vm.rankingEndReached.collectAsState()
    val bookmarkBuckets by vm.bookmarkBuckets.collectAsState()
    val bookmarkErrors by vm.bookmarkErrors.collectAsState()
    val loadingMore by vm.loadingMore.collectAsState()
    val loadMoreErrors by vm.loadMoreErrors.collectAsState()
    val loadMoreErrorMessages by vm.loadMoreErrorMessages.collectAsState()
    val endReached by vm.endReached.collectAsState()
    val refreshing by vm.refreshing.collectAsState()
    val pendingRefreshFeed by vm.pendingRefreshFeed.collectAsState()
    val recommendedHeadCutoff by vm.recommendedHeadCutoff.collectAsState()
    val followingHeadCutoff by vm.followingHeadCutoff.collectAsState()
    val recommendedBatches by vm.recommendedBatches.collectAsState()
    val followingBatches by vm.followingBatches.collectAsState()

    val bookmarkedIllusts by engagement?.bookmarkedIllusts?.collectAsState()
        ?: remember { mutableStateOf(emptyMap()) }
    val bookmarkedNovels by engagement?.bookmarkedNovels?.collectAsState()
        ?: remember { mutableStateOf(emptyMap()) }
    val addRevision by engagement?.bookmarkAddRevision?.collectAsState()
        ?: remember { mutableStateOf(0L) }
    var lastBookmarkAddRevision by rememberSaveable { mutableStateOf(0L) }
    LaunchedEffect(addRevision, sessionId) {
        if (sessionId != null && addRevision > lastBookmarkAddRevision) {
            lastBookmarkAddRevision = addRevision
            vm.mergeNewHeadBookmarks(sessionId)
        }
    }

    val gridStates = tabState.gridStates
    val section = tabState.section.coerceIn(0, HOME_SECTION_COUNT - 1)
    val recommendedFilter = tabState.recommendedFilter
    val rankingTab = tabState.rankingTab
    val rankingDate = tabState.rankingDate
    val activeRankingKey = remember(rankingTab, rankingDate) { RankingBucketKey(rankingTab, rankingDate) }
    val followingFilter = tabState.followingFilter
    val bookmarksFilter = tabState.bookmarksFilter
    val bookmarkPrivate = tabState.bookmarkPrivate
    val activeGrid = gridStates[section]

    val recommendScrolledAway by remember(gridStates) {
        derivedStateOf {
            val g = gridStates[0]
            g.firstVisibleItemIndex > 1 || (g.firstVisibleItemIndex == 1 && g.firstVisibleItemScrollOffset > 24)
        }
    }
    LaunchedEffect(recommendScrolledAway) {
        vm.setRecommendScrolledAway(recommendScrolledAway)
    }

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val scrollToTopColumns = rememberAdaptiveGridColumns().coerceAtLeast(1)
    var handledScrollToTopTick by rememberSaveable { mutableIntStateOf(scrollToTopTick) }
    LaunchedEffect(scrollToTopTick) {
        if (scrollToTopTick > handledScrollToTopTick) {
            handledScrollToTopTick = scrollToTopTick
            try {
                smoothScrollStaggeredGridToTop(
                    gridState = activeGrid,
                    densityPx = density.density,
                    columns = scrollToTopColumns,
                    firstGridItemIndex = 1,
                )
            } finally {
                onScrollToTopFinished()
            }
        }
    }

    LaunchedEffect(section, rankingTab, rankingDate, bookmarkPrivate, state, sessionId, refreshing) {
        if (section == HOME_SECTION_RECOMMEND && state is HomeUiState.Content) {
            vm.ensurePixivisionLoaded()
        } else if (section == HOME_SECTION_RANKING && state is HomeUiState.Content) {
            if (rankingTab != 0 || rankingDate != null) {
                vm.ensureRankingTab(rankingTab, rankingDate)
            }
        } else if (section == HOME_SECTION_DYNAMICS && sessionId != null && state is HomeUiState.Content && !refreshing) {
            settings.markForegroundFollowFeedActive()
        } else if (section == HOME_SECTION_BOOKMARKS && sessionId != null && state is HomeUiState.Content) {
            vm.ensureBookmarksTab(bookmarkPrivate, sessionId)
        }
    }

    var lastVisitedSection by remember { mutableIntStateOf(section) }
    val latestIllusts by rememberUpdatedState(bookmarkedIllusts)
    val latestNovels by rememberUpdatedState(bookmarkedNovels)
    LaunchedEffect(section) {
        if (lastVisitedSection == HOME_SECTION_BOOKMARKS && section != HOME_SECTION_BOOKMARKS) {
            vm.pruneUnbookmarkedFromBookmarks(latestIllusts, latestNovels)
        }
        lastVisitedSection = section
    }
    DisposableEffect(vm) {
        onDispose {
            vm.pruneUnbookmarkedFromBookmarks(latestIllusts, latestNovels)
        }
    }

    val localeTag = LocalLocale.current.platformLocale.toLanguageTag()
    var lastLocaleTag by rememberSaveable { mutableStateOf(localeTag) }
    LaunchedEffect(sessionId, localeTag) {
        if (localeTag != lastLocaleTag) {
            lastLocaleTag = localeTag
            vm.refresh(sessionId)
        } else {
            vm.ensureLoaded(sessionId)
        }
    }

    val dark = CouiTheme.isDark
    val cardIndication = rememberCardPressIndication(ArtworkCardOuterShape, dark)
    val cardTextMeasurer = rememberTextMeasurer(cacheSize = 64)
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
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    // Pull-to-refresh state across all sections when overscrolling downward at the top.
    val triggerPullPx = with(density) { 72.dp.toPx() }
    val maxPullPx = with(density) { 112.dp.toPx() }
    val refreshingHoldPx = with(density) { 56.dp.toPx() }
    var rawPullPx by remember { mutableFloatStateOf(0f) }
    var isPulling by remember { mutableStateOf(false) }
    val currentRefreshing by rememberUpdatedState(refreshing)
    val currentSessionId by rememberUpdatedState(sessionId)
    val currentSection by rememberUpdatedState(section)
    val currentBookmarkPrivate by rememberUpdatedState(bookmarkPrivate)
    val currentRankingTab by rememberUpdatedState(rankingTab)
    val currentRankingDate by rememberUpdatedState(rankingDate)

    LaunchedEffect(section) {
        isPulling = false
        rawPullPx = 0f
    }

    val pullConnection = remember(activeGrid) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && rawPullPx > 0f && available.y < 0f) {
                    val consumedY = available.y.coerceAtLeast(-rawPullPx)
                    rawPullPx = (rawPullPx + consumedY).coerceAtLeast(0f)
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source == NestedScrollSource.UserInput &&
                    available.y > 0f &&
                    activeGrid.firstVisibleItemIndex == 0 &&
                    activeGrid.firstVisibleItemScrollOffset == 0
                ) {
                    isPulling = true
                    rawPullPx = (rawPullPx + available.y * 0.5f).coerceIn(0f, maxPullPx)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (rawPullPx >= triggerPullPx && !currentRefreshing) {
                    vm.refresh(
                        sessionId = currentSessionId,
                        activeSection = currentSection,
                        bookmarkPrivate = currentBookmarkPrivate,
                        rankingTab = currentRankingTab,
                        rankingDate = currentRankingDate,
                    )
                }
                isPulling = false
                rawPullPx = 0f
                return Velocity.Zero
            }
        }
    }

    val animatedPullPxState = animateFloatAsState(
        targetValue = when {
            isPulling -> rawPullPx
            refreshing -> refreshingHoldPx
            else -> 0f
        },
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 420f),
        label = "homePullRefresh",
    )

    val fixedGridTopPadding = statusTop + 64.dp + 54.dp

    val statePhase = when (state) {
        is HomeUiState.Loading -> 0
        is HomeUiState.Error -> 1
        is HomeUiState.Content -> 2
    }

    Box(Modifier.fillMaxSize()) {
        Crossfade(
            targetState = statePhase,
            animationSpec = tween(200),
            label = "homeUiState",
        ) { phase ->
            when (phase) {
                0 -> WaterfallSkeleton(
                    topPadding = fixedGridTopPadding,
                    bottomPadding = navBottom + 104.dp,
                )

                1 -> ErrorState(
                    message = (state as? HomeUiState.Error)?.message ?: "",
                    backdrop = refreshBackdrop,
                ) { vm.refresh(sessionId) }

                else -> {
                    val current = state as? HomeUiState.Content ?: return@Crossfade
                    val pagerState = rememberPagerState(initialPage = section, pageCount = { HOME_SECTION_COUNT })
                    var animatingTo by remember { mutableStateOf<Int?>(null) }
                    LaunchedEffect(section) {
                        if (pagerState.currentPage != section || pagerState.currentPageOffsetFraction != 0f) {
                            animatingTo = section
                            try {
                                pagerState.animateScrollToPage(section)
                            } finally {
                                animatingTo = null
                            }
                        }
                    }
                    LaunchedEffect(pagerState) {
                        snapshotFlow { Triple(pagerState.currentPage, pagerState.isScrollInProgress, animatingTo) }
                            .distinctUntilChanged()
                            .collect { (page, scrolling, target) ->
                                if (target != null) {
                                    if (!scrolling && page == target) {
                                        animatingTo = null
                                    }
                                } else if (tabState.section != page) {
                                    tabState.section = page
                                }
                            }
                    }
                Box(Modifier.fillMaxSize()) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .nestedScroll(pullConnection),
                    ) {
                        HorizontalPager(
                            state = pagerState,
                            beyondViewportPageCount = 0,
                            modifier = Modifier.fillMaxSize(),
                        ) { selected ->
                        val activeCategory = when (selected) {
                            HOME_SECTION_RANKING -> rankingTab
                            HOME_SECTION_DYNAMICS -> followingFilter
                            HOME_SECTION_BOOKMARKS -> if (bookmarkPrivate) 1 else 0
                            else -> recommendedFilter
                        }
                        val needsLogin = sessionId == null &&
                            (selected == HOME_SECTION_DYNAMICS || selected == HOME_SECTION_BOOKMARKS)
                        val contentFilter = settingsState.contentFilter
                        val waterfallQuality = settingsState.waterfallQuality
                        val bmFeed = bookmarkBuckets[bookmarkPrivate]
                        val visible = remember(
                            selected,
                            activeCategory,
                            bookmarksFilter,
                            bookmarkPrivate,
                            bmFeed,
                            current.feed,
                            rankingTab,
                            rankingDate,
                            rankingBuckets[activeRankingKey],
                            recommendedHeadCutoff,
                            followingHeadCutoff,
                            recommendedBatches,
                            followingBatches,
                            contentFilter,
                            needsLogin,
                        ) {
                            if (needsLogin) {
                                emptyList()
                            } else {
                                val raw = when (selected) {
                                    HOME_SECTION_RANKING -> if (rankingTab == 0 && rankingDate == null) {
                                        current.feed.ranking
                                    } else {
                                        rankingBuckets[activeRankingKey].orEmpty()
                                    }
                                    HOME_SECTION_DYNAMICS -> filterHomeWorkStream(
                                        artworks = current.feed.following,
                                        novels = current.feed.novelFollowing,
                                        filter = followingFilter,
                                        headCutoff = followingHeadCutoff,
                                        batches = followingBatches,
                                    )
                                    HOME_SECTION_BOOKMARKS -> bmFeed?.let { bm ->
                                        filterHomeWorkStream(
                                            artworks = bm.artworks,
                                            novels = bm.novels,
                                            filter = bookmarksFilter,
                                            batches = bm.batches,
                                        )
                                    }.orEmpty()
                                    else -> filterHomeWorkStream(
                                        artworks = current.feed.recommended,
                                        novels = current.feed.novelRecommended,
                                        filter = recommendedFilter,
                                        headCutoff = recommendedHeadCutoff,
                                        batches = recommendedBatches,
                                    )
                                }
                                raw.filterNot { item ->
                                    contentFilter.shouldHide(item.xRestrict, item.aiType, item.tags)
                                }
                            }
                        }
                        val bucket = selected to activeCategory
                        val isLoadingMore = if (selected == HOME_SECTION_RANKING) {
                            activeRankingKey in rankingLoadingMore
                        } else {
                            bucket in loadingMore
                        }
                        val hasLoadError = if (selected == HOME_SECTION_RANKING) {
                            activeRankingKey in rankingLoadMoreErrors
                        } else {
                            bucket in loadMoreErrors
                        }
                        val isEnd = if (selected == HOME_SECTION_RANKING) {
                            activeRankingKey in rankingEndReached
                        } else {
                            bucket in endReached
                        }
                        val gridState = gridStates[selected]
                        val pageOverscroll = rememberCouiOverscrollEffect()
                        val appContext = LocalContext.current

                        val latestVisible by rememberUpdatedState(visible)
                        LaunchedEffect(gridState, selected, activeCategory, waterfallQuality) {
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
                                    // Wait briefly through peak fling velocity so stale HTTP/decode
                                    // requests don't saturate OkHttp/Coil ahead of scrolled-past rows.
                                    delay(100L)
                                    if (enqueuedUrls.size > 240) enqueuedUrls.clear()
                                    val start = lastIndex.coerceAtLeast(0)
                                    val end = (lastIndex + 7).coerceAtMost(list.size)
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

                        LaunchedEffect(gridState, selected, activeCategory, rankingDate, isLoadingMore, isEnd, hasLoadError, needsLogin) {
                            if (needsLogin || isEnd || isLoadingMore || hasLoadError) return@LaunchedEffect
                            snapshotFlow {
                                val info = gridState.layoutInfo
                                val total = info.totalItemsCount
                                val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
                                total > 0 && lastVisible >= total - 16
                            }
                                .distinctUntilChanged()
                                .filter { it }
                                .collect {
                                    if (selected == HOME_SECTION_RANKING) {
                                        vm.loadMoreRanking(rankingTab, rankingDate)
                                    } else {
                                        vm.loadMore(selected, activeCategory)
                                    }
                                }
                        }

                        val columns = rememberAdaptiveGridColumns()
                        LazyVerticalStaggeredGrid(
                            columns = StaggeredGridCells.Fixed(columns),
                            state = gridState,
                            modifier = Modifier
                                .fillMaxSize()
                                .overscroll(pageOverscroll),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = (fixedGridTopPadding - 13.dp).coerceAtLeast(0.dp),
                                bottom = navBottom + 104.dp,
                            ),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalItemSpacing = 12.dp,
                        ) {
                            // Keep a permanent index-0 anchor so LazyVerticalStaggeredGrid never anchors
                            // onto empty/footer items and always reports stable top scroll bounds.
                            item(span = StaggeredGridItemSpan.FullLine, key = "home-top-anchor-$selected-$activeCategory") {
                                Spacer(Modifier.fillMaxWidth().height(1.dp))
                            }

                            if (!needsLogin && (sessionId == null || current.feed.isFallback) &&
                                selected <= HOME_SECTION_RANKING
                            ) {
                                item(span = StaggeredGridItemSpan.FullLine, key = "login-hint") {
                                    CenteredReadableBox {
                                        Group {
                                            Item(
                                                summary = {
                                                    Text(
                                                        text = stringResource(R.string.home_login_hint_summary),
                                                        kind = CouiTextKind.ItemSummary,
                                                        color = colors.summary,
                                                    )
                                                },
                                                onClick = touchAction(action = onLogin),
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.home_login_hint),
                                                    kind = CouiTextKind.ItemTitle,
                                                    color = colors.title,
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (selected == HOME_SECTION_RECOMMEND && current.feed.pixivision.isNotEmpty()) {
                                item(span = StaggeredGridItemSpan.FullLine, key = "pixivision-header") {
                                    SectionHeader(text = stringResource(R.string.home_section_pixivision))
                                }
                                item(span = StaggeredGridItemSpan.FullLine, key = "pixivision-row") {
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        items(current.feed.pixivision, key = { it.id }) { feature ->
                                            PixivisionCard(
                                                item = feature,
                                                translation = translation,
                                                translationConfig = settingsState.translationConfig,
                                                onClick = { onOpenPixivision(feature.id) },
                                            )
                                        }
                                    }
                                }
                            }

                            if (selected == HOME_SECTION_RANKING && rankingDate != null) {
                                item(span = StaggeredGridItemSpan.FullLine, key = "ranking-date-banner-$rankingTab-$rankingDate") {
                                    val modeLabel = stringResource(
                                        when (rankingTab) {
                                            1 -> R.string.ranking_weekly
                                            2 -> R.string.ranking_monthly
                                            3 -> R.string.ranking_rookie
                                            4 -> R.string.filter_illust
                                            5 -> R.string.filter_manga
                                            else -> R.string.ranking_daily
                                        },
                                    )
                                    CenteredReadableBox {
                                        Group {
                                            Item(
                                                onClick = touchAction { tabState.rankingDatePickerVisible = true },
                                                trailing = {
                                                    Text(
                                                        text = stringResource(R.string.ranking_reset_latest_short),
                                                        kind = CouiTextKind.ItemValue,
                                                        color = colors.accent,
                                                        modifier = Modifier
                                                            .clip(CouiCapsuleShape)
                                                            .softClickable(dark = dark) {
                                                                tabState.rankingDate = null
                                                                scope.launch {
                                                                    gridStates[HOME_SECTION_RANKING].scrollToItem(0)
                                                                }
                                                            }
                                                            .padding(horizontal = 8.dp, vertical = 4.dp),
                                                    )
                                                },
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.ranking_date_banner, rankingDate, modeLabel),
                                                    kind = CouiTextKind.ItemSummary,
                                                    color = colors.title,
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (needsLogin) {
                                item(span = StaggeredGridItemSpan.FullLine, key = "needs-login-$selected") {
                                    LoginRequiredPrompt(
                                        message = stringResource(
                                            if (selected == HOME_SECTION_BOOKMARKS) {
                                                R.string.home_bookmarks_login_hint
                                            } else {
                                                R.string.home_dynamics_login_hint
                                            },
                                        ),
                                        backdrop = staticBackdrop,
                                        onLogin = onLogin,
                                    )
                                }
                            } else if (visible.isEmpty() && !isLoadingMore) {
                                val tabError = when {
                                    selected == HOME_SECTION_RANKING && (rankingTab != 0 || rankingDate != null) -> rankingErrors[activeRankingKey]
                                    selected == HOME_SECTION_BOOKMARKS -> bookmarkErrors[bookmarkPrivate]
                                    else -> null
                                }
                                item(span = StaggeredGridItemSpan.FullLine, key = "empty-$selected-$activeCategory") {
                                    if (tabError != null) {
                                        RetryErrorState(
                                            error = tabError,
                                            onRetry = {
                                                if (selected == HOME_SECTION_BOOKMARKS) {
                                                    vm.ensureBookmarksTab(bookmarkPrivate, sessionId, forceRetry = true)
                                                } else {
                                                    vm.ensureRankingTab(rankingTab, rankingDate, forceRetry = true)
                                                }
                                            },
                                            backdrop = refreshBackdrop,
                                            fillScreen = false,
                                        )
                                    } else {
                                        Column(
                                            Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 40.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            Text(
                                                text = stringResource(
                                                    when {
                                                        selected == HOME_SECTION_BOOKMARKS && bookmarkPrivate ->
                                                            R.string.bookmarks_private_empty
                                                        selected == HOME_SECTION_BOOKMARKS ->
                                                            R.string.bookmarks_cloud_empty
                                                        selected == HOME_SECTION_RANKING && rankingDate != null ->
                                                            R.string.ranking_date_empty
                                                        else -> R.string.home_section_empty
                                                    },
                                                ),
                                                kind = CouiTextKind.ItemSummary,
                                                color = colors.summary,
                                            )
                                        }
                                    }
                                }
                            } else {
                                items(
                                    items = visible,
                                    key = { "$selected-$activeCategory-${it.category.name}-${it.id}" },
                                    contentType = { if (it.category == SearchCategory.NOVEL) "novel" else "artwork" },
                                ) { item ->
                                    val fallbackLiked = item.isBookmarked || selected == HOME_SECTION_BOOKMARKS
                                    val liked = resolveCardLiked(
                                        item = item,
                                        bookmarkedIllusts = bookmarkedIllusts,
                                        bookmarkedNovels = bookmarkedNovels,
                                        fallbackLiked = fallbackLiked,
                                    )
                                    ArtworkCard(
                                        item = item,
                                        contentFilter = contentFilter,
                                        imageQuality = waterfallQuality,
                                        colors = colors,
                                        dark = dark,
                                        cardIndication = cardIndication,
                                        titleStyle = cardTitleStyle,
                                        summaryStyle = cardSummaryStyle,
                                        accentSummaryStyle = cardAccentSummaryStyle,
                                        backdrop = staticBackdrop,
                                        isLiked = liked,
                                        textMeasurer = cardTextMeasurer,
                                        onToggleLike = {
                                            if (sessionId == null || engagement == null) {
                                                onLogin()
                                            } else {
                                                engagement.toggleBookmark(
                                                    entry = item.toFavoriteEntry(),
                                                    fallbackBookmarked = fallbackLiked,
                                                )
                                            }
                                        },
                                        onClick = { onOpenWork(item) },
                                    )
                                }
                            }

                            item(span = StaggeredGridItemSpan.FullLine, key = "footer-$selected-$activeCategory") {
                                if (hasLoadError) {
                                    RetryErrorState(
                                        error = if (selected == HOME_SECTION_RANKING) {
                                            rankingLoadMoreErrorMessages[activeRankingKey]
                                        } else {
                                            loadMoreErrorMessages[selected to activeCategory]
                                        },
                                        onRetry = {
                                            if (selected == HOME_SECTION_RANKING) {
                                                vm.loadMoreRanking(rankingTab, rankingDate, retryFromError = true)
                                            } else {
                                                vm.loadMore(selected, activeCategory, retryFromError = true)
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
                                                isLoadingMore -> stringResource(R.string.search_loading)
                                                isEnd && selected == HOME_SECTION_RECOMMEND -> stringResource(R.string.home_recommend_end)
                                                isEnd && visible.isNotEmpty() -> stringResource(R.string.search_end)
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

                    HomePullRefreshPill(
                        animatedPullPxState = animatedPullPxState,
                        refreshing = refreshing,
                        rawPullPx = rawPullPx,
                        triggerPullPx = triggerPullPx,
                        fixedGridTopPadding = fixedGridTopPadding,
                        refreshBackdrop = refreshBackdrop,
                        dark = dark,
                        titleColor = colors.title,
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                    if (!refreshing && pendingRefreshFeed != null && section == 0) {
                        GlowSurface(
                            backdrop = refreshBackdrop,
                            dark = dark,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .placeChrome(top = true)
                                .padding(top = statusTop + 64.dp + 8.dp)
                                .motionBar(top = true, role = BarRole.Capsule)
                                .height(34.dp),
                            shape = CouiCapsuleShape,
                            cornerWeight = 1f,
                            whiteMaterial = true,
                            staticSurface = true,
                            foregroundComposition = true,
                            onClick = {
                                scope.launch {
                                    gridStates[0].scrollToItem(0)
                                    vm.applyPendingRefresh()
                                }
                            },
                        ) {
                            BasicText(
                                text = stringResource(R.string.home_new_recommendations),
                                modifier = Modifier.padding(horizontal = 16.dp),
                                style = TextStyle(
                                    color = colors.accent,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                            )
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun HomeOverlayHeader(
    appTitle: String,
    collapsed: Boolean,
    statusTop: Dp,
    section: Int,
    onSectionSelected: (Int) -> Unit,
    categoryItems: List<CouiMenuItem<Int>>,
    menuHeaderText: String?,
    shouldDismissMenu: (Int) -> Boolean,
    onCategorySelected: (Int) -> Unit,
    backdrop: CouiBackdrop,
    leftHanded: Boolean,
) {
    val colors = CouiPageDefaults.themeColors()
    val density = LocalDensity.current
    val isLandscapeSplit = rememberIsLandscapeSplit()
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val collapseProgressState = animateFloatAsState(
        targetValue = if (collapsed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.88f, stiffness = 460f),
        label = "homeHeaderCollapse",
    )
    val expandedTitleStyle = remember(colors.title) {
        TextStyle(
            color = colors.title,
            fontSize = 30.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
    val textMeasurer = rememberTextMeasurer()
    val expandedTitleWidthPx = remember(appTitle, expandedTitleStyle, density) {
        textMeasurer.measure(appTitle, expandedTitleStyle).size.width.toFloat()
    }
    val titleExitShiftPx = with(density) { 20.dp.toPx() } + expandedTitleWidthPx + with(density) { 12.dp.toPx() }
    val collapsedEndPad = 20.dp + 40.dp + 8.dp
    val switcherShiftYPx = with(density) { (12.dp - (64.dp + 6.dp)).toPx() }
    val switcherBaseTopPx = with(density) { (statusTop + 64.dp + 6.dp).roundToPx() }
    val defaultSidePadPx = with(density) { (if (isLandscapeSplit) 20.dp else 16.dp).roundToPx() }
    val collapsedStartPx = defaultSidePadPx
    val collapsedEndPx = with(density) { collapsedEndPad.roundToPx() }
    val switcherMaxWidthPx = with(density) { AdaptiveTokens.SwitcherMaxWidth.roundToPx() }

    Box(Modifier.fillMaxWidth()) {
        HomeTopBarSurface(
            backdrop = backdrop,
            alphaState = collapseProgressState,
            gradientColor = colors.background,
            statusTop = statusTop,
            appTitle = appTitle,
            expandedTitleStyle = expandedTitleStyle,
            titleExitShiftPx = titleExitShiftPx,
            menuHeaderText = menuHeaderText,
            shouldDismissMenu = shouldDismissMenu,
            categoryItems = categoryItems,
            onCategorySelected = onCategorySelected,
        )
        val switcherAtStart = if (isRtl) !leftHanded else leftHanded
        Box(
            Modifier
                .fillMaxWidth()
                .layout { measurable, constraints ->
                    if (isLandscapeSplit) {
                        val collapsedAvailableW = (constraints.maxWidth - collapsedStartPx - collapsedEndPx).coerceAtLeast(0)
                        val placeable = measurable.measure(
                            constraints.copy(minWidth = 0, maxWidth = collapsedAvailableW),
                        )
                        val collapsedOffsetX = if (switcherAtStart) {
                            collapsedStartPx
                        } else {
                            collapsedStartPx + collapsedAvailableW - placeable.width
                        }
                        layout(constraints.maxWidth, switcherBaseTopPx + placeable.height) {
                            placeable.placeRelative(collapsedOffsetX, switcherBaseTopPx)
                        }
                    } else {
                        val p = collapseProgressState.value.coerceIn(0f, 1f)
                        val startPx = defaultSidePadPx
                        val endPx = (defaultSidePadPx + (collapsedEndPx - defaultSidePadPx) * p).toInt()
                        val availableW = (constraints.maxWidth - startPx - endPx).coerceAtLeast(0)
                        val childW = availableW.coerceAtMost(switcherMaxWidthPx)
                        val placeable = measurable.measure(constraints.copy(minWidth = childW, maxWidth = childW))
                        val offsetX = if (availableW <= switcherMaxWidthPx) startPx else startPx + (availableW - placeable.width) / 2
                        layout(constraints.maxWidth, switcherBaseTopPx + placeable.height) {
                            placeable.placeRelative(offsetX, switcherBaseTopPx)
                        }
                    }
                }
                .graphicsLayer {
                    val p = collapseProgressState.value.coerceIn(0f, 1f)
                    if (isLandscapeSplit) {
                        val sign = if (isRtl) -1f else 1f
                        val shiftPx = if (switcherAtStart) {
                            defaultSidePadPx - collapsedStartPx
                        } else {
                            collapsedEndPx - defaultSidePadPx
                        }
                        translationX = sign * shiftPx * (1f - p)
                    }
                    translationY = switcherShiftYPx * p
                },
        ) {
            CategorySegmentedControl(
                modifier = Modifier.motionBar(top = true, role = BarRole.Capsule),
                selected = section,
                onSelected = onSectionSelected,
                backdrop = backdrop,
                fillWidth = !isLandscapeSplit,
            )
        }
    }
}

@Composable
private fun HomeTopBarSurface(
    backdrop: CouiBackdrop,
    alphaState: State<Float>,
    gradientColor: Color,
    statusTop: Dp,
    appTitle: String,
    expandedTitleStyle: TextStyle,
    titleExitShiftPx: Float,
    menuHeaderText: String?,
    shouldDismissMenu: (Int) -> Boolean,
    categoryItems: List<CouiMenuItem<Int>>,
    onCategorySelected: (Int) -> Unit,
) {
    val dark = CouiTheme.isDark
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var menuOpen by remember { mutableStateOf(false) }
    Box(
        Modifier
            .fillMaxWidth()
            .pointerInput(Unit) {},
    ) {
        HomeTopBarBackdrop(
            backdrop = backdrop,
            alphaState = alphaState,
            gradientColor = gradientColor,
            modifier = Modifier.matchParentSize(),
        )
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = statusTop)
                .height(64.dp)
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = appTitle,
                style = expandedTitleStyle,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.graphicsLayer {
                    val p = alphaState.value.coerceIn(0f, 1f)
                    val sign = if (isRtl) 1f else -1f
                    val s = 1f + (20f / 30f - 1f) * p
                    scaleX = s
                    scaleY = s
                    translationX = sign * titleExitShiftPx * p
                    alpha = (1f - p * 1.35f).coerceIn(0f, 1f)
                    transformOrigin = TransformOrigin(if (isRtl) 1f else 0f, 0.5f)
                }.motionBar(top = true, role = BarRole.Surface) { alphaState.value * 1.35f < 1f },
            )
            Spacer(Modifier.weight(1f))
            Box(Modifier.motionBar(top = true, role = BarRole.Capsule)) {
                CircleTopBarButton(
                    icon = CouiIcons.Filled.More,
                    contentDescription = stringResource(R.string.search_menu_category_header),
                    onClick = { menuOpen = true },
                    backdrop = backdrop,
                    dark = dark,
                    blurRadius = 0f,
                    whiteMaterial = false,
                    segmentMaterial = true,
                    staticSurface = false,
                )
                Menu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    showSelectionCheckmark = true,
                    headerText = menuHeaderText,
                    headerTextAlign = TextAlign.Start,
                    modifier = Modifier.widthIn(min = 168.dp),
                    offset = DpOffset(0.dp, 8.dp),
                    items = categoryItems,
                    onItemClick = touchSelection { item ->
                        if (shouldDismissMenu(item.value)) {
                            menuOpen = false
                        }
                        onCategorySelected(item.value)
                    },
                )
            }
        }
    }
}

@Composable
private fun LoginRequiredPrompt(
    message: String,
    backdrop: CouiBackdrop,
    onLogin: () -> Unit,
) {
    val colors = CouiPageDefaults.themeColors()
    CenteredReadableBox {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = message,
                kind = CouiTextKind.ItemSummary,
                color = colors.summary,
                textAlign = TextAlign.Center,
            )
            PrimaryButton(
                text = stringResource(R.string.login_title),
                onClick = onLogin,
                backdrop = backdrop,
                modifier = Modifier.widthIn(max = 260.dp),
            )
        }
    }
}

@Composable
private fun HomeTopBarBackdrop(
    backdrop: CouiBackdrop,
    alphaState: State<Float>,
    gradientColor: Color,
    modifier: Modifier = Modifier,
) {
    val visible by remember(alphaState) { derivedStateOf { alphaState.value > 0.001f } }
    if (!visible) return
    TopAppBarSurface(
        modifier = modifier.graphicsLayer {
            alpha = alphaState.value.coerceIn(0f, 1f)
        }.motionBar(top = true, role = BarRole.Surface),
        backdrop = backdrop,
        backgroundAlpha = 1f,
        gradientColor = gradientColor,
    ) {
        Spacer(Modifier.fillMaxSize())
    }
}

@Composable
private fun HomePullRefreshPill(
    animatedPullPxState: State<Float>,
    refreshing: Boolean,
    rawPullPx: Float,
    triggerPullPx: Float,
    fixedGridTopPadding: Dp,
    refreshBackdrop: CouiBackdrop,
    dark: Boolean,
    titleColor: Color,
    modifier: Modifier = Modifier,
) {
    val visible by remember(animatedPullPxState, refreshing) {
        derivedStateOf { animatedPullPxState.value > 4f || refreshing }
    }
    if (!visible) return
    val density = LocalDensity.current
    val animatedPullPx = animatedPullPxState.value
    val pullAlpha = (animatedPullPx / (triggerPullPx * 0.6f)).coerceIn(0f, 1f)
    val pullTop = fixedGridTopPadding + with(density) { (animatedPullPx * 0.65f).toDp() }
    val pullLabel = when {
        refreshing -> stringResource(R.string.home_refreshing)
        rawPullPx >= triggerPullPx -> stringResource(R.string.home_release_refresh)
        else -> stringResource(R.string.home_pull_refresh)
    }
    GlowSurface(
        backdrop = refreshBackdrop,
        dark = dark,
        modifier = modifier
            .placeChrome(top = true)
            .padding(top = pullTop)
            .motionBar(top = true, role = BarRole.Capsule) { pullAlpha > 0f }
            .alpha(pullAlpha)
            .height(34.dp),
        shape = CouiCapsuleShape,
        cornerWeight = 1f,
        whiteMaterial = true,
        interactive = false,
        foregroundComposition = true,
    ) {
        BasicText(
            text = pullLabel,
            modifier = Modifier.padding(horizontal = 16.dp),
            style = TextStyle(
                color = titleColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            ),
        )
    }
}

@Composable
private fun SectionHeader(
    text: String,
    modifier: Modifier = Modifier,
) {
    val colors = CouiPageDefaults.themeColors()
    BasicText(
        text = text,
        modifier = modifier.padding(vertical = 2.dp),
        style = TextStyle(
            color = colors.title,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
        ),
    )
}

private val PixivisionCardShape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp)
private val PixivisionBadgeShape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp)

@Composable
private fun PixivisionCard(
    item: PixivisionSummary,
    onClick: () -> Unit,
    translation: TranslationService? = null,
    translationConfig: TranslationConfig? = null,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val displayTitle = rememberTranslatedPixivisionCardTitle(
        title = item.title,
        service = translation,
        config = translationConfig,
    ).ifBlank { item.title }
    val interaction = remember { MutableInteractionSource() }
    val cardIndication = rememberCardPressIndication(PixivisionCardShape, dark)
    val anchor = rememberArtworkAnchor(item.id to item.coverUrl, 18.dp, item.coverUrl.isNotBlank())
    val haptics = LocalHapticFeedback.current
    Column(
        Modifier
            .width(236.dp)
            .clip(PixivisionCardShape)
            .background(colors.card, PixivisionCardShape)
            .captureBeforePress(anchor, dwell = true)
            .clickable(
                interactionSource = interaction,
                indication = cardIndication,
                role = Role.Button,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    anchor.withMotion(onClick)
                },
            ),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1.75f),
        ) {
            RetryableImage(
                url = item.coverUrl,
                onReadyChanged = anchor?.let { a -> { a.ready = it } },
                contentDescription = displayTitle,
                contentScale = ContentScale.Crop,
                placeholderColor = colors.background.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxSize().artworkSource(anchor),
            )
            if (item.category.isNotEmpty()) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .background(
                            colors.accent.copy(alpha = 0.9f),
                            PixivisionBadgeShape,
                        )
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    BasicText(
                        text = item.category,
                        style = TextStyle(
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                    )
                }
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(40.dp)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicText(
                text = displayTitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    color = colors.title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 18.sp,
                    textAlign = TextAlign.Start,
                ),
            )
        }
    }
}

@Composable
private fun CategorySegmentedControl(
    selected: Int,
    onSelected: (Int) -> Unit,
    backdrop: CouiBackdrop,
    modifier: Modifier = Modifier,
    fillWidth: Boolean = true,
) {
    val labels = listOf(
        stringResource(R.string.home_section_recommend),
        stringResource(R.string.home_section_ranking_short),
        stringResource(R.string.home_section_dynamics),
        stringResource(R.string.home_section_bookmarks),
    )
    val controlModifier = if (fillWidth) {
        modifier.fillMaxWidth()
    } else {
        modifier.width(rememberAdaptiveSegmentedControlWidth(labels))
    }
    SegmentedControl(
        modifier = controlModifier,
        labels = labels,
        selectedIndex = selected,
        onSelected = touchSelection(onSelected),
        backdrop = backdrop,
    )
}

@Composable
private fun ErrorState(
    message: String,
    backdrop: CouiBackdrop? = null,
    onRetry: () -> Unit,
) {
    RetryErrorState(
        error = message,
        onRetry = onRetry,
        backdrop = backdrop,
    )
}

internal fun filterHomeWorkStream(
    artworks: List<SearchItem>,
    novels: List<SearchItem>,
    filter: Int,
    headCutoff: Int = artworks.size,
    batches: List<Pair<Int, Int>> = emptyList(),
): List<SearchItem> {
    val mask = filter.takeIf { (it and (HOME_FILTER_ILLUST or HOME_FILTER_MANGA or HOME_FILTER_NOVEL)) != 0 }
        ?: DEFAULT_HOME_WORK_FILTER
    val showIllust = (mask and HOME_FILTER_ILLUST) != 0
    val showManga = (mask and HOME_FILTER_MANGA) != 0
    val showNovel = (mask and HOME_FILTER_NOVEL) != 0
    val matchesArtwork: (SearchItem) -> Boolean = { item ->
        (showIllust && item.category == SearchCategory.ILLUST) ||
            (showManga && item.category == SearchCategory.MANGA)
    }
    if (!showIllust && !showManga) {
        return if (showNovel) novels else emptyList()
    }
    if (!showNovel) {
        return if (showIllust && showManga) artworks else artworks.filter(matchesArtwork)
    }
    if (novels.isEmpty()) {
        return if (showIllust && showManga) artworks else artworks.filter(matchesArtwork)
    }
    if (batches.isNotEmpty()) {
        return interleaveHomeWorkBatches(
            artworks = artworks,
            novels = novels,
            batches = batches,
            matchesArtwork = if (showIllust && showManga) null else matchesArtwork,
        )
    }
    val split = headCutoff.coerceIn(0, artworks.size)
    val filteredArtworks = if (showIllust && showManga) artworks else artworks.filter(matchesArtwork)
    if (filteredArtworks.isEmpty()) return novels
    val filteredHeadCutoff = if (showIllust && showManga) {
        split
    } else {
        artworks.take(split).count(matchesArtwork)
    }
    return interleaveHomeWorks(filteredArtworks, novels, filteredHeadCutoff)
}

private fun appendInterleavedChunk(
    out: MutableList<SearchItem>,
    artworks: List<SearchItem>,
    novels: List<SearchItem>,
) {
    var nIdx = 0
    for (i in artworks.indices) {
        out.add(artworks[i])
        if ((i + 1) % 3 == 0 && nIdx < novels.size) {
            out.add(novels[nIdx++])
        }
    }
    while (nIdx < novels.size) {
        out.add(novels[nIdx++])
    }
}

private fun interleaveHomeWorkBatches(
    artworks: List<SearchItem>,
    novels: List<SearchItem>,
    batches: List<Pair<Int, Int>>,
    matchesArtwork: ((SearchItem) -> Boolean)?,
): List<SearchItem> {
    val out = ArrayList<SearchItem>(artworks.size + novels.size)
    var artCursor = 0
    var novelCursor = 0
    for ((rawArtCount, rawNovelCount) in batches) {
        val artEnd = (artCursor + rawArtCount).coerceIn(artCursor, artworks.size)
        val novelEnd = (novelCursor + rawNovelCount).coerceIn(novelCursor, novels.size)
        val slice = artworks.subList(artCursor, artEnd)
        appendInterleavedChunk(
            out = out,
            artworks = if (matchesArtwork == null) slice else slice.filter(matchesArtwork),
            novels = novels.subList(novelCursor, novelEnd),
        )
        artCursor = artEnd
        novelCursor = novelEnd
    }
    if (artCursor < artworks.size || novelCursor < novels.size) {
        val slice = artworks.subList(artCursor, artworks.size)
        appendInterleavedChunk(
            out = out,
            artworks = if (matchesArtwork == null) slice else slice.filter(matchesArtwork),
            novels = novels.subList(novelCursor, novels.size),
        )
    }
    return out
}

private fun interleaveHomeWorks(
    artworks: List<SearchItem>,
    novels: List<SearchItem>,
    headCutoff: Int,
): List<SearchItem> {
    if (novels.isEmpty()) return artworks
    if (artworks.isEmpty()) return novels
    // Only interleave inside the initial head slice so loadMore strictly appends at the
    // end without shifting already-placed cards between columns.
    val split = headCutoff.coerceIn(0, artworks.size)
    val out = ArrayList<SearchItem>(artworks.size + novels.size)
    var nIdx = 0
    for (i in 0 until split) {
        out.add(artworks[i])
        if ((i + 1) % 3 == 0 && nIdx < novels.size) {
            out.add(novels[nIdx++])
        }
    }
    while (nIdx < novels.size) out.add(novels[nIdx++])
    for (i in split until artworks.size) {
        out.add(artworks[i])
    }
    return out
}
