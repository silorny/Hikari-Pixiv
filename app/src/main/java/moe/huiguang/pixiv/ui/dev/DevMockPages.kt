/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.dev

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.overscroll
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.navigation.CouiNavigationItem
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.shape.CouiShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.CouiTopAppBarDefaults
import com.itos.coui.topappbar.TopAppBarSurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.App
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.media.DiscoveredExternalFile
import moe.huiguang.pixiv.data.media.DownloadHistoryRecord
import moe.huiguang.pixiv.data.media.DownloadSyncReport
import moe.huiguang.pixiv.data.model.HistoryEntry
import moe.huiguang.pixiv.data.model.SearchCategory
import moe.huiguang.pixiv.data.model.SearchItem
import moe.huiguang.pixiv.data.model.UserSearchItem
import moe.huiguang.pixiv.data.store.ContentBadgeKind
import moe.huiguang.pixiv.data.store.ContentFilter
import moe.huiguang.pixiv.data.store.ImageQuality
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.AdaptiveTokens
import moe.huiguang.pixiv.design.CenteredReadableBox
import moe.huiguang.pixiv.design.components.ArtworkCard
import moe.huiguang.pixiv.design.components.CircleTopBarButton
import moe.huiguang.pixiv.design.components.DetailActionBar
import moe.huiguang.pixiv.design.components.DetailActionItem
import moe.huiguang.pixiv.design.components.GlowChip
import moe.huiguang.pixiv.design.components.LOCAL_APP_ICON_URI
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.RetryableImage
import moe.huiguang.pixiv.design.components.StatCapsule
import moe.huiguang.pixiv.design.components.StatValue
import moe.huiguang.pixiv.design.components.TabActionBar
import moe.huiguang.pixiv.design.components.TagButton
import moe.huiguang.pixiv.design.components.UserCard
import moe.huiguang.pixiv.design.components.WorkRow
import moe.huiguang.pixiv.design.components.WorkTagChip
import moe.huiguang.pixiv.design.components.buildWorkTagChips
import moe.huiguang.pixiv.design.components.contentTagColors
import moe.huiguang.pixiv.design.components.isDarkBackdrop
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.design.rememberAdaptiveGridColumns
import moe.huiguang.pixiv.design.shape.CachedCouiShape
import moe.huiguang.pixiv.ui.author.ProfileHeader
import moe.huiguang.pixiv.ui.comments.CommentsEntry
import moe.huiguang.pixiv.ui.comments.CommentsView
import moe.huiguang.pixiv.ui.comments.CommentsViewModel
import moe.huiguang.pixiv.ui.common.IntroCard
import moe.huiguang.pixiv.ui.common.smoothScrollListToTop
import moe.huiguang.pixiv.ui.common.smoothScrollStaggeredGridToTop
import moe.huiguang.pixiv.ui.common.SecondaryTopBar
import moe.huiguang.pixiv.ui.onboarding.FirstLaunchOnboardingScreen
import moe.huiguang.pixiv.ui.common.WorkMetaHeader
import moe.huiguang.pixiv.ui.common.workMeta
import moe.huiguang.pixiv.ui.download.DownloadHistoryContent

private fun showOfflinePreviewToast(context: Context, message: String) {
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}

/**
 * Hosts any of the 12 developer-mode simulated screens completely offline,
 * rendering procedural vector placeholders and localized mock copy.
 */
@Composable
fun DevMockPageScreen(
    page: String,
    settings: SettingsStore,
    onBack: () -> Unit,
    onOpenMockPage: (String) -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val appName = stringResource(R.string.app_name)
    val offlineHint = stringResource(R.string.dev_offline_hint)
    val state by settings.state.collectAsState()
    val works = remember(resources, appName) { buildMockWorks(resources, appName) }
    val users = remember(resources, appName) { buildMockUsers(resources, appName) }
    val history = remember(resources, appName) { buildMockHistory(resources, appName) }
    val contentFilter = state.contentFilter

    when (page) {
        "onboarding" -> MockOnboardingScreen(onBack = onBack)
        "home" -> MockHomeScreen(
            works = works,
            contentFilter = contentFilter,
            quality = state.waterfallQuality,
            leftHanded = state.leftHanded,
            bottomBarScrollToTop = state.bottomBarScrollToTop,
            onBack = onBack,
            onOpenDetail = { onOpenMockPage("detail") },
        )
        "search" -> MockSearchScreen(
            history = history,
            contentFilter = contentFilter,
            listQuality = state.listQuality,
            onBack = onBack,
            onOpenSearchResults = { onOpenMockPage("search_results") },
            onOpenTag = { onOpenMockPage("tag") },
            onOpenDetail = { onOpenMockPage("detail") },
        )
        "profile" -> MockProfileScreen(
            appName = appName,
            offlineHint = offlineHint,
            onBack = onBack,
            onOpenFollowing = { onOpenMockPage("following") },
            onOpenHistory = { onOpenMockPage("history") },
            onOpenBookmarks = { onOpenMockPage("bookmarks") },
        )
        "following" -> MockFollowingScreen(
            users = users,
            works = works,
            contentFilter = contentFilter,
            listQuality = state.listQuality,
            onBack = onBack,
            onOpenAuthor = { onOpenMockPage("author") },
            onOpenDetail = { onOpenMockPage("detail") },
        )
        "history" -> MockTabbedCollectionScreen(
            title = stringResource(R.string.history_title),
            tabLabels = listOf(
                stringResource(R.string.filter_all),
                stringResource(R.string.filter_illust),
                stringResource(R.string.filter_manga),
                stringResource(R.string.filter_novel),
            ),
            tabIcons = listOf(
                CouiIcons.Outlined.LayoutSpliced to CouiIcons.Filled.Grid,
                CouiIcons.Outlined.Photo to CouiIcons.Filled.Photo,
                CouiIcons.Outlined.Album to CouiIcons.Filled.Album,
                CouiIcons.Filled.BookOpen to CouiIcons.Filled.BookOpen,
            ),
            works = works + works.map { it.copy(id = "h_${it.id}") } + works.map { it.copy(id = "h2_${it.id}") },
            users = emptyList(),
            contentFilter = contentFilter,
            waterfallQuality = state.waterfallQuality,
            listQuality = state.listQuality,
            leftHanded = state.leftHanded,
            bottomBarScrollToTop = state.bottomBarScrollToTop,
            supportListToggle = true,
            onBack = onBack,
            onOpenWork = { onOpenMockPage("detail") },
            onOpenAuthor = { onOpenMockPage("author") },
        )
        "download_history" -> MockDownloadHistoryScreen(
            appName = appName,
            contentFilter = contentFilter,
            listQuality = state.listQuality,
            leftHanded = state.leftHanded,
            bottomBarScrollToTop = state.bottomBarScrollToTop,
            onBack = onBack,
            onOpenDetail = { onOpenMockPage("detail") },
        )
        "bookmarks" -> MockTabbedCollectionScreen(
            title = stringResource(R.string.bookmarks_title),
            tabLabels = listOf(
                stringResource(R.string.bookmarks_visibility_public),
                stringResource(R.string.bookmarks_visibility_private),
            ),
            tabIcons = listOf(
                CouiIcons.Filled.Favorite to CouiIcons.Filled.Favorite,
                CouiIcons.Filled.Lock to CouiIcons.Filled.Lock,
            ),
            works = works + works.map { it.copy(id = "b_${it.id}") } + works.map { it.copy(id = "b2_${it.id}") },
            users = emptyList(),
            contentFilter = contentFilter,
            waterfallQuality = state.waterfallQuality,
            listQuality = state.listQuality,
            leftHanded = state.leftHanded,
            bottomBarScrollToTop = state.bottomBarScrollToTop,
            supportListToggle = true,
            onBack = onBack,
            onOpenWork = { onOpenMockPage("detail") },
            onOpenAuthor = { onOpenMockPage("author") },
        )
        "author" -> MockAuthorScreen(
            appName = appName,
            works = works + works.map { it.copy(id = "a_${it.id}") },
            contentFilter = contentFilter,
            waterfallQuality = state.waterfallQuality,
            leftHanded = state.leftHanded,
            bottomBarScrollToTop = state.bottomBarScrollToTop,
            onBack = onBack,
            onOpenWork = { onOpenMockPage("detail") },
            onOpenFollowing = { onOpenMockPage("following") },
            onOpenBookmarks = { onOpenMockPage("bookmarks") },
        )
        "detail" -> MockDetailScreen(
            appName = appName,
            works = works,
            contentFilter = contentFilter,
            waterfallQuality = state.waterfallQuality,
            leftHanded = state.leftHanded,
            onBack = onBack,
            onOpenAuthor = { onOpenMockPage("author") },
            onOpenComments = { onOpenMockPage("comments") },
            onSearchTag = { onOpenMockPage("tag") },
            onOfflineNotice = { showOfflinePreviewToast(context, offlineHint) },
        )
        "comments" -> MockCommentsScreen(
            appName = appName,
            onBack = onBack,
            onOpenAuthor = { onOpenMockPage("author") },
            onOfflineNotice = { showOfflinePreviewToast(context, offlineHint) },
        )
        "search_results" -> MockTabbedCollectionScreen(
            title = stringResource(R.string.dev_mock_results_title),
            tabLabels = listOf(
                stringResource(R.string.filter_illust_manga),
                stringResource(R.string.filter_novel),
                stringResource(R.string.search_filter_author),
            ),
            tabIcons = listOf(
                CouiIcons.Outlined.Photo to CouiIcons.Filled.Photo,
                CouiIcons.Filled.BookOpen to CouiIcons.Filled.BookOpen,
                CouiIcons.Filled.UserCircle to CouiIcons.Filled.UserCircle,
            ),
            works = works + works.map { it.copy(id = "sr_${it.id}") },
            users = users,
            contentFilter = contentFilter,
            waterfallQuality = state.waterfallQuality,
            listQuality = state.listQuality,
            leftHanded = state.leftHanded,
            bottomBarScrollToTop = state.bottomBarScrollToTop,
            supportListToggle = false,
            authorTabIndex = 2,
            onBack = onBack,
            onOpenWork = { onOpenMockPage("detail") },
            onOpenAuthor = { onOpenMockPage("author") },
        )
        else -> MockTabbedCollectionScreen(
            title = stringResource(R.string.dev_mock_tag_title),
            tabLabels = listOf(
                stringResource(R.string.filter_illust),
                stringResource(R.string.filter_manga),
                stringResource(R.string.filter_novel),
                stringResource(R.string.search_filter_author),
            ),
            tabIcons = listOf(
                CouiIcons.Outlined.Photo to CouiIcons.Filled.Photo,
                CouiIcons.Outlined.Album to CouiIcons.Filled.Album,
                CouiIcons.Filled.BookOpen to CouiIcons.Filled.BookOpen,
                CouiIcons.Filled.UserCircle to CouiIcons.Filled.UserCircle,
            ),
            works = works + works.map { it.copy(id = "t_${it.id}") } + works.map { it.copy(id = "t2_${it.id}") },
            users = users,
            contentFilter = contentFilter,
            waterfallQuality = state.waterfallQuality,
            listQuality = state.listQuality,
            leftHanded = state.leftHanded,
            bottomBarScrollToTop = state.bottomBarScrollToTop,
            supportListToggle = false,
            authorTabIndex = 3,
            filterCategories = listOf(
                SearchCategory.ILLUST,
                SearchCategory.MANGA,
                SearchCategory.NOVEL,
                null,
            ),
            onBack = onBack,
            onOpenWork = { onOpenMockPage("detail") },
            onOpenAuthor = { onOpenMockPage("author") },
        )
    }
}

@Composable
private fun MockOnboardingScreen(onBack: () -> Unit) {
    val container = (LocalContext.current.applicationContext as App).container
    FirstLaunchOnboardingScreen(
        settings = container.settings,
        directNetwork = container.directNetwork,
        apiClient = container.api.client,
        webDavSyncEngine = container.webDavSyncEngine,
        onFinish = { _, _ -> onBack() },
        onDisagree = onBack,
    )
}

@Composable
private fun MockHomeScreen(
    works: List<SearchItem>,
    contentFilter: ContentFilter,
    quality: ImageQuality,
    leftHanded: Boolean,
    bottomBarScrollToTop: Boolean,
    onBack: () -> Unit,
    onOpenDetail: () -> Unit,
) {
    val resources = LocalResources.current
    val colors = CouiPageDefaults.themeColors()
    val effectDark = isDarkBackdrop(colors.background)
    val staticBackdrop = rememberCouiBackdrop()
    val backdrop = rememberCouiBackdrop()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val overscroll = rememberCouiOverscrollEffect()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val columns = rememberAdaptiveGridColumns()
    var likedIds by remember { mutableStateOf(emptySet<String>()) }

    val sectionLabels = listOf(
        stringResource(R.string.home_section_recommend),
        stringResource(R.string.home_section_ranking_short),
        stringResource(R.string.home_section_dynamics),
        stringResource(R.string.home_section_bookmarks),
    )
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { sectionLabels.size })
    val pixivision = remember(resources) { buildMockPixivision(resources) }
    val expandedWorks = remember(works) {
        works + works.map { it.copy(id = "home_${it.id}") } + works.map { it.copy(id = "home2_${it.id}") }
    }.filterNot { contentFilter.shouldHide(it.xRestrict, it.aiType) }
    val gridStates = List(sectionLabels.size) { rememberLazyStaggeredGridState() }
    val activeGrid = gridStates[pagerState.currentPage]
    val scrollTopActive by remember(activeGrid) {
        derivedStateOf { activeGrid.firstVisibleItemIndex >= 4 }
    }

    Box(Modifier.fillMaxSize().background(colors.background)) {
        Box(
            Modifier
                .matchParentSize()
                .couiBackdrop(staticBackdrop)
                .background(colors.background),
        )
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(backdrop)
                .background(colors.background),
        ) {
            HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { pageIndex ->
                val gridState = gridStates[pageIndex]
                val columns = rememberAdaptiveGridColumns()
                LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Fixed(columns),
                    state = gridState,
                    modifier = Modifier.fillMaxSize().overscroll(overscroll),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = statusTop + 68.dp,
                        bottom = navBottom + 104.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalItemSpacing = 12.dp,
                ) {
                    if (pageIndex == 0) {
                        item(span = StaggeredGridItemSpan.FullLine, key = "pixi-row") {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                contentPadding = PaddingValues(vertical = 4.dp),
                            ) {
                                items(pixivision, key = { it.id }) { feature ->
                                    Column(
                                        Modifier
                                            .width(240.dp)
                                            .clip(CouiShape(18.dp, 3f))
                                            .background(colors.card)
                                            .clickable(onClick = onOpenDetail),
                                    ) {
                                        RetryableImage(
                                            url = feature.coverUrl,
                                            contentDescription = feature.title,
                                            modifier = Modifier.fillMaxWidth().aspectRatio(1.75f),
                                        )
                                        Text(
                                            text = feature.title,
                                            kind = CouiTextKind.ItemSummary,
                                            color = colors.title,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(10.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    items(expandedWorks, key = { "home-$pageIndex-${it.id}" }) { item ->
                        ArtworkCard(
                            item = item,
                            contentFilter = contentFilter,
                            imageQuality = quality,
                            backdrop = staticBackdrop,
                            isLiked = item.id in likedIds,
                            onToggleLike = {
                                likedIds = if (item.id in likedIds) likedIds - item.id else likedIds + item.id
                            },
                            onClick = onOpenDetail,
                        )
                    }
                }
            }
        }

        SecondaryTopBar(
            title = "${stringResource(R.string.app_name)} · ${stringResource(R.string.dev_page_home)}",
            backdrop = backdrop,
            onBack = onBack,
        )

        val navItems = listOf(
            CouiNavigationItem(sectionLabels[0], CouiIcons.Outlined.Photo, CouiIcons.Filled.Photo),
            CouiNavigationItem(sectionLabels[1], CouiIcons.Outlined.LayoutSpliced, CouiIcons.Filled.Grid),
            CouiNavigationItem(sectionLabels[2], CouiIcons.Outlined.Album, CouiIcons.Filled.Album),
            CouiNavigationItem(sectionLabels[3], CouiIcons.Outlined.Favorite, CouiIcons.Filled.Favorite),
        )
        TabActionBar(
            backdrop = backdrop,
            items = navItems,
            selectedIndex = pagerState.currentPage,
            onSelection = { idx -> scope.launch { pagerState.animateScrollToPage(idx) } },
            onDoubleTap = { idx ->
                scope.launch {
                    smoothScrollStaggeredGridToTop(gridStates[idx], density.density, columns)
                }
            },
            primaryVisible = bottomBarScrollToTop && scrollTopActive,
            primaryDescription = stringResource(R.string.action_scroll_to_top),
            onPrimaryClick = {
                scope.launch {
                    smoothScrollStaggeredGridToTop(activeGrid, density.density, columns)
                }
            },
            primaryOnLeft = leftHanded,
            dark = effectDark,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MockSearchScreen(
    history: List<HistoryEntry>,
    contentFilter: ContentFilter,
    listQuality: ImageQuality,
    onBack: () -> Unit,
    onOpenSearchResults: () -> Unit,
    onOpenTag: () -> Unit,
    onOpenDetail: () -> Unit,
) {
    val colors = CouiPageDefaults.themeColors()
    val effectDark = isDarkBackdrop(colors.background)
    val staticBackdrop = rememberCouiBackdrop()
    val backdrop = rememberCouiBackdrop()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    var modeTag by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(colors.background)) {
        Box(
            Modifier
                .matchParentSize()
                .couiBackdrop(staticBackdrop)
                .background(colors.background),
        )
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(backdrop)
                .background(colors.background),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = statusTop + 68.dp, bottom = navBottom + 32.dp),
            ) {
                item(key = "mock-search-bar") {
                    val modeLabel = stringResource(if (modeTag) R.string.search_mode_tag else R.string.search_mode_keyword)
                    CenteredReadableBox {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                                .height(46.dp)
                                .clip(CouiCapsuleShape)
                                .background(colors.card)
                                .clickable { if (modeTag) onOpenTag() else onOpenSearchResults() }
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicText(
                                text = stringResource(R.string.dev_mock_search_hint, modeLabel),
                                style = TextStyle(color = colors.summary, fontSize = 14.sp),
                            )
                        }
                    }
                }
                item(key = "mock-modes") {
                    CenteredReadableBox {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            GlowChip(
                                text = stringResource(R.string.search_mode_keyword),
                                selected = !modeTag,
                                onClick = { modeTag = false },
                                backdrop = staticBackdrop,
                                dark = effectDark,
                            )
                            GlowChip(
                                text = stringResource(R.string.search_mode_tag),
                                selected = modeTag,
                                onClick = { modeTag = true },
                                backdrop = staticBackdrop,
                                dark = effectDark,
                            )
                        }
                    }
                }
                item(key = "mock-history-hdr") {
                    CenteredReadableBox {
                        Text(
                            text = stringResource(R.string.search_history_label),
                            kind = CouiTextKind.ItemSummary,
                            color = colors.summary,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                        )
                    }
                }
                item(key = "mock-history-chips") {
                    CenteredReadableBox {
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(
                                stringResource(R.string.dev_mock_tag_original),
                                stringResource(R.string.dev_mock_tag_girl),
                                stringResource(R.string.dev_mock_tag_night),
                                stringResource(R.string.dev_mock_tag_landscape),
                            ).forEach { term ->
                                TagButton(
                                    text = term,
                                    onClick = onOpenSearchResults,
                                    backdrop = staticBackdrop,
                                )
                            }
                        }
                    }
                }
                item(key = "mock-trending-hdr") {
                    CenteredReadableBox {
                        Text(
                            text = stringResource(R.string.search_trending_tags_label),
                            kind = CouiTextKind.ItemSummary,
                            color = colors.summary,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                        )
                    }
                }
                item(key = "mock-trending-grid") {
                    val mockTags = listOf(
                        stringResource(R.string.dev_mock_tag_original),
                        stringResource(R.string.dev_mock_tag_sky),
                        stringResource(R.string.dev_mock_tag_fantasy),
                        stringResource(R.string.dev_mock_tag_light),
                        stringResource(R.string.dev_mock_tag_daily),
                        stringResource(R.string.dev_mock_tag_girl),
                    )
                    CenteredReadableBox {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            mockTags.chunked(3).forEachIndexed { rowIdx, row ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    row.forEachIndexed { colIdx, tag ->
                                        val entry = history.getOrNull((rowIdx * 3 + colIdx) % history.size.coerceAtLeast(1))
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .aspectRatio(1f)
                                                .clip(CachedCouiShape(14.dp, 3f))
                                                .background(colors.card)
                                                .clickable(onClick = onOpenTag),
                                        ) {
                                            if (entry != null) {
                                                RetryableImage(
                                                    url = entry.thumbUrl,
                                                    contentDescription = tag,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize(),
                                                )
                                            }
                                            Box(
                                                Modifier
                                                    .fillMaxSize()
                                                    .background(Color(0x66000000)),
                                            )
                                            BasicText(
                                                text = "#$tag",
                                                style = TextStyle(
                                                    color = Color.White,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                ),
                                                modifier = Modifier
                                                    .align(Alignment.BottomCenter)
                                                    .padding(8.dp),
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
        SecondaryTopBar(
            title = stringResource(R.string.dev_page_search),
            backdrop = backdrop,
            onBack = onBack,
        )
    }
}

@Composable
private fun MockProfileScreen(
    appName: String,
    offlineHint: String,
    onBack: () -> Unit,
    onOpenFollowing: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenBookmarks: () -> Unit,
) {
    val context = LocalContext.current
    val colors = CouiPageDefaults.themeColors()
    val effectDark = isDarkBackdrop(colors.background)
    val staticBackdrop = rememberCouiBackdrop()
    val backdrop = rememberCouiBackdrop()
    val scroll = rememberScrollState()
    val overscroll = rememberCouiOverscrollEffect()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(Modifier.fillMaxSize().background(colors.background)) {
        Box(
            Modifier
                .matchParentSize()
                .couiBackdrop(staticBackdrop)
                .background(colors.background),
        )
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(backdrop)
                .background(colors.background),
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .couiVerticalScroll(scroll, overscrollEffect = overscroll)
                    .padding(top = statusTop + 68.dp, bottom = navBottom + 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    Modifier
                        .widthIn(max = AdaptiveTokens.ReadableMaxWidth)
                        .fillMaxWidth(),
                ) {
                    Group(title = stringResource(R.string.profile_group_account)) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .background(colorResource(R.color.ic_launcher_background)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Image(
                                    painter = painterResource(R.drawable.ic_launcher_foreground_art),
                                    contentDescription = appName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = appName,
                                    kind = CouiTextKind.ItemTitle,
                                    color = colors.title,
                                    maxLines = 1,
                                )
                                Text(
                                    text = "UID $MOCK_UID",
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    StatCapsule(
                        stats = listOf(
                            StatValue("34", stringResource(R.string.profile_following), onOpenFollowing),
                            StatValue("0", stringResource(R.string.profile_mypixiv), onOpenFollowing),
                            StatValue("12", stringResource(R.string.profile_works), onOpenBookmarks),
                        ),
                        backdrop = staticBackdrop,
                        dark = effectDark,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )

                    Group(title = stringResource(R.string.profile_group_content)) {
                        Item(
                            onClick = { showOfflinePreviewToast(context, offlineHint) },
                            trailing = { NextChevron() },
                            summary = {
                                Text(
                                    text = stringResource(R.string.settings_content_filter_summary),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.settings_content_filter),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                    }

                    Group(title = stringResource(R.string.profile_group_browse)) {
                        Item(onClick = onOpenHistory, trailing = { NextChevron() }) {
                            Text(text = stringResource(R.string.history_title), kind = CouiTextKind.ItemTitle, color = colors.title)
                        }
                        Divider()
                        Item(onClick = onOpenBookmarks, trailing = { NextChevron() }) {
                            Text(text = stringResource(R.string.bookmarks_title), kind = CouiTextKind.ItemTitle, color = colors.title)
                        }
                    }
                }
            }
        }
        SecondaryTopBar(
            title = stringResource(R.string.dev_page_profile),
            backdrop = backdrop,
            onBack = onBack,
        )
    }
}

@Composable
private fun MockFollowingScreen(
    users: List<UserSearchItem>,
    works: List<SearchItem>,
    contentFilter: ContentFilter,
    listQuality: ImageQuality,
    onBack: () -> Unit,
    onOpenAuthor: () -> Unit,
    onOpenDetail: () -> Unit,
) {
    val colors = CouiPageDefaults.themeColors()
    val backdrop = rememberCouiBackdrop()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(Modifier.fillMaxSize().background(colors.background)) {
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(backdrop)
                .background(colors.background),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = statusTop + 68.dp, bottom = navBottom + 32.dp),
            ) {
                items(users, key = { it.userId }) { user ->
                    CenteredReadableBox {
                        UserCard(
                            user = user,
                            onClick = onOpenAuthor,
                            contentFilter = contentFilter,
                            listQuality = listQuality,
                            onOpenWork = { onOpenDetail() },
                        )
                    }
                }
                items(works, key = { "fw-${it.id}" }) { work ->
                    CenteredReadableBox {
                        WorkRow(
                            isNovel = work.category == SearchCategory.NOVEL,
                            thumbUrl = work.thumbUrl,
                            fullUrl = work.fullUrl,
                            title = work.title,
                            author = work.userName,
                            meta = workMeta(
                                kind = if (work.category == SearchCategory.NOVEL) HistoryEntry.KIND_NOVEL else HistoryEntry.KIND_ILLUST,
                                illustType = if (work.category == SearchCategory.MANGA) 1 else 0,
                                id = work.id,
                            ),
                            listQuality = listQuality,
                            xRestrict = work.xRestrict,
                            aiType = work.aiType,
                            contentFilter = contentFilter,
                            onClick = onOpenDetail,
                        )
                    }
                }
            }
        }
        SecondaryTopBar(
            title = stringResource(R.string.dev_page_following),
            backdrop = backdrop,
            onBack = onBack,
        )
    }
}

@Composable
private fun MockAuthorScreen(
    appName: String,
    works: List<SearchItem>,
    contentFilter: ContentFilter,
    waterfallQuality: ImageQuality,
    leftHanded: Boolean,
    bottomBarScrollToTop: Boolean,
    onBack: () -> Unit,
    onOpenWork: () -> Unit,
    onOpenFollowing: () -> Unit,
    onOpenBookmarks: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val offlineHint = stringResource(R.string.dev_offline_hint)
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val effectDark = isDarkBackdrop(colors.background)
    val staticBackdrop = rememberCouiBackdrop()
    val backdrop = rememberCouiBackdrop()
    val overscroll = rememberCouiOverscrollEffect()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val columns = rememberAdaptiveGridColumns()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val profile = remember(resources, appName) { buildMockAuthorProfile(resources, appName) }
    var isFollowed by remember { mutableStateOf(true) }
    var likedIds by remember { mutableStateOf(emptySet<String>()) }
    val tabLabels = listOf(
        stringResource(R.string.filter_illust),
        stringResource(R.string.filter_manga),
        stringResource(R.string.filter_novel),
    )
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { tabLabels.size })
    val gridStates = List(tabLabels.size) { rememberLazyStaggeredGridState() }
    val activeGrid = gridStates[pagerState.currentPage]
    val scrollTopActive by remember(activeGrid) { derivedStateOf { activeGrid.firstVisibleItemIndex >= 4 } }
    val filteredWorks = remember(works, contentFilter) {
        works.filterNot { contentFilter.shouldHide(it.xRestrict, it.aiType) }
    }

    Box(Modifier.fillMaxSize().background(colors.background)) {
        Box(
            Modifier
                .matchParentSize()
                .couiBackdrop(staticBackdrop)
                .background(colors.background),
        )
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(backdrop)
                .background(colors.background),
        ) {
            HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { pageIndex ->
                val gridState = gridStates[pageIndex]
                val columns = rememberAdaptiveGridColumns()
                LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Fixed(columns),
                    state = gridState,
                    modifier = Modifier.fillMaxSize().overscroll(overscroll),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = statusTop + 60.dp,
                        bottom = navBottom + 104.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalItemSpacing = 12.dp,
                ) {
                    item(span = StaggeredGridItemSpan.FullLine, key = "mock-author-header-$pageIndex") {
                        CenteredReadableBox {
                            ProfileHeader(
                                parentScroll = gridState,
                                userId = MOCK_UID,
                                profile = profile,
                                bookmarksCount = 128,
                                error = null,
                                isFollowed = isFollowed,
                                onToggleFollow = { isFollowed = !isFollowed },
                                onOpenFollowing = onOpenFollowing,
                                onOpenMyPixiv = onOpenFollowing,
                                onOpenBookmarks = onOpenBookmarks,
                                backdrop = staticBackdrop,
                                dark = effectDark,
                                titleProgress = 0f,
                                onNameRowPositioned = {},
                                onRequestExternalLink = { showOfflinePreviewToast(context, offlineHint) },
                            )
                        }
                    }
                    items(filteredWorks, key = { "author-$pageIndex-${it.id}" }) { work ->
                        ArtworkCard(
                            item = work,
                            showAuthor = false,
                            contentFilter = contentFilter,
                            imageQuality = waterfallQuality,
                            backdrop = staticBackdrop,
                            isLiked = work.id in likedIds,
                            onToggleLike = {
                                likedIds = if (work.id in likedIds) likedIds - work.id else likedIds + work.id
                            },
                            onClick = onOpenWork,
                        )
                    }
                }
            }
        }

        TopAppBarSurface(
            modifier = Modifier.fillMaxWidth(),
            backdrop = backdrop,
            backgroundAlpha = 1f,
            gradientColor = colors.background,
            dark = effectDark,
        ) {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().height(52.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleTopBarButton(
                    icon = CouiIcons.Filled.Back,
                    contentDescription = stringResource(R.string.action_back),
                    onClick = onBack,
                    backdrop = backdrop,
                    dark = effectDark,
                    blurRadius = 20f,
                )
                Spacer(Modifier.width(8.dp))
                BasicText(
                    text = appName,
                    style = TextStyle(
                        color = CouiTopAppBarDefaults.colors(dark = dark).titleColor,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        val navItems = listOf(
            CouiNavigationItem(tabLabels[0], CouiIcons.Outlined.Photo, CouiIcons.Filled.Photo),
            CouiNavigationItem(tabLabels[1], CouiIcons.Outlined.Album, CouiIcons.Filled.Album),
            CouiNavigationItem(tabLabels[2], CouiIcons.Filled.BookOpen, CouiIcons.Filled.BookOpen),
        )
        TabActionBar(
            backdrop = backdrop,
            items = navItems,
            selectedIndex = pagerState.currentPage,
            onSelection = { idx -> scope.launch { pagerState.animateScrollToPage(idx) } },
            onDoubleTap = { idx ->
                scope.launch {
                    smoothScrollStaggeredGridToTop(gridStates[idx], density.density, columns)
                }
            },
            primaryVisible = bottomBarScrollToTop && scrollTopActive,
            primaryDescription = stringResource(R.string.action_scroll_to_top),
            onPrimaryClick = {
                scope.launch {
                    smoothScrollStaggeredGridToTop(activeGrid, density.density, columns)
                }
            },
            primaryOnLeft = leftHanded,
            dark = effectDark,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MockDetailScreen(
    appName: String,
    works: List<SearchItem>,
    contentFilter: ContentFilter,
    waterfallQuality: ImageQuality,
    leftHanded: Boolean,
    onBack: () -> Unit,
    onOpenAuthor: () -> Unit,
    onOpenComments: () -> Unit,
    onSearchTag: () -> Unit,
    onOfflineNotice: () -> Unit,
) {
    val resources = LocalResources.current
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val effectDark = isDarkBackdrop(colors.background)
    val staticBackdrop = rememberCouiBackdrop()
    val backdrop = rememberCouiBackdrop()
    val overscroll = rememberCouiOverscrollEffect()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val scope = rememberCoroutineScope()

    val (detail, pages) = remember(resources, appName, works) { buildMockDetail(resources, appName, works) }
    val commentPreview = remember(appName) { MockCommentSession(appName).preview() }
    val gridState = rememberLazyStaggeredGridState()
    val density = LocalDensity.current
    val columns = rememberAdaptiveGridColumns()
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { pages.size })
    val primaryMode by remember(gridState) {
        derivedStateOf {
            when {
                gridState.firstVisibleItemIndex >= 4 -> 2
                gridState.firstVisibleItemIndex >= 2 -> 1
                else -> 0
            }
        }
    }
    var favorited by remember { mutableStateOf(false) }
    var likedRelatedIds by remember { mutableStateOf(emptySet<String>()) }

    Box(Modifier.fillMaxSize().background(colors.background)) {
        Box(
            Modifier
                .matchParentSize()
                .couiBackdrop(staticBackdrop)
                .background(colors.background),
        )
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(backdrop)
                .background(colors.background),
        ) {
            LazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Fixed(columns),
                state = gridState,
                modifier = Modifier.fillMaxSize().overscroll(overscroll),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = statusTop + 60.dp,
                    bottom = navBottom + 104.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalItemSpacing = 12.dp,
            ) {
                item(span = StaggeredGridItemSpan.FullLine, key = "mock-detail-cover") {
                    CenteredReadableBox(maxWidth = 640.dp) {
                        Column(Modifier.fillMaxWidth()) {
                            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                                val coverH = (maxWidth / 0.75f).coerceIn(180.dp, 520.dp)
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(coverH)
                                        .clip(CouiShape(20.dp, 3f))
                                        .background(colors.card),
                                ) {
                                    HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { idx ->
                                        RetryableImage(
                                            url = pages[idx].regularUrl,
                                            contentDescription = detail.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clickable(onClick = onOfflineNotice),
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                            WorkMetaHeader(
                                typeLabel = stringResource(R.string.filter_illust),
                                id = detail.id,
                                createDate = detail.createDate,
                                modifier = Modifier.padding(horizontal = 8.dp),
                            )
                            Text(
                                text = detail.title,
                                kind = CouiTextKind.GroupTitle,
                                color = colors.title,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(CouiShape(18.dp, 3f))
                                    .background(colors.card)
                                    .clickable(onClick = onOpenAuthor)
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RetryableImage(
                                    url = LOCAL_APP_ICON_URI,
                                    contentDescription = appName,
                                    modifier = Modifier.size(44.dp).clip(CircleShape),
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(text = appName, kind = CouiTextKind.ItemTitle, color = colors.title)
                                    Text(text = "UID $MOCK_UID", kind = CouiTextKind.ItemSummary, color = colors.summary)
                                }
                                NextChevron()
                            }
                            Spacer(Modifier.height(14.dp))
                            IntroCard(
                                parentScroll = gridState,
                                text = detail.description,
                                colors = colors,
                                onInternalLink = { onOfflineNotice() },
                                onExternalLink = { onOfflineNotice() },
                            )
                            Spacer(Modifier.height(16.dp))
                            Text(
                                text = stringResource(R.string.detail_tags),
                                kind = CouiTextKind.GroupTitle,
                                color = colors.summary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            )
                            val tagChips = buildWorkTagChips(
                                xRestrict = 2,
                                aiType = 2,
                                tags = listOf("R-18") + detail.tags,
                            ).let { list ->
                                val r18Colors = listOf(
                                    WorkTagChip(
                                        label = "R-18",
                                        searchTag = "R-18",
                                        badgeKind = ContentBadgeKind.R18,
                                    ),
                                )
                                list.take(1) + r18Colors + list.drop(1).filterNot { it.label == "R-18" }
                            }
                            FlowRow(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                tagChips.forEach { chip ->
                                    val tintPair = chip.badgeKind?.let { contentTagColors(it, dark) }
                                    TagButton(
                                        text = chip.label,
                                        onClick = onSearchTag,
                                        backdrop = staticBackdrop,
                                        colored = tintPair?.first,
                                        textColor = tintPair?.second,
                                    )
                                }
                            }
                        }
                    }
                }
                item(span = StaggeredGridItemSpan.FullLine, key = "mock-detail-other-hdr") {
                    Text(
                        text = stringResource(R.string.detail_author_other_works),
                        kind = CouiTextKind.GroupTitle,
                        color = colors.summary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                    )
                }
                item(span = StaggeredGridItemSpan.FullLine, key = "mock-detail-other-row") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(works.take(4), key = { "other-${it.id}" }) { w ->
                            Column(
                                Modifier
                                    .width(116.dp)
                                    .clip(CouiShape(16.dp, 3f))
                                    .background(colors.card)
                                    .clickable(onClick = onOfflineNotice),
                            ) {
                                RetryableImage(
                                    url = w.thumbUrl,
                                    contentDescription = w.title,
                                    modifier = Modifier.fillMaxWidth().height(148.dp),
                                )
                            }
                        }
                    }
                }
                item(span = StaggeredGridItemSpan.FullLine, key = "mock-detail-comments") {
                    CommentsEntry(
                        preview = commentPreview,
                        onOpenComments = { _, _ -> onOpenComments() },
                        workId = MOCK_UID,
                    )
                }
                item(span = StaggeredGridItemSpan.FullLine, key = "mock-detail-rel-hdr") {
                    Text(
                        text = stringResource(R.string.detail_related_works),
                        kind = CouiTextKind.GroupTitle,
                        color = colors.summary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                    )
                }
                items(works + works.map { it.copy(id = "rel_${it.id}") }, key = { "rel-${it.id}" }) { w ->
                    ArtworkCard(
                        item = w,
                        contentFilter = contentFilter,
                        imageQuality = waterfallQuality,
                        backdrop = staticBackdrop,
                        isLiked = w.id in likedRelatedIds,
                        onToggleLike = {
                            likedRelatedIds = if (w.id in likedRelatedIds) likedRelatedIds - w.id else likedRelatedIds + w.id
                        },
                        onClick = onOfflineNotice,
                    )
                }
            }
        }

        SecondaryTopBar(
            title = stringResource(R.string.dev_page_detail),
            backdrop = backdrop,
            onBack = onBack,
        )

        DetailActionBar(
            backdrop = backdrop,
            items = listOf(
                DetailActionItem(
                    label = stringResource(R.string.detail_action_download),
                    icon = LucideThin.Download,
                    onClick = onOfflineNotice,
                ),
                DetailActionItem(
                    label = stringResource(if (favorited) R.string.detail_favorited_short else R.string.detail_favorite),
                    icon = if (favorited) CouiIcons.Filled.Favorite else CouiIcons.Outlined.Favorite,
                    iconTint = if (favorited) Color(0xFFFF3B5C) else null,
                    onClick = { favorited = !favorited },
                ),
                DetailActionItem(
                    label = stringResource(R.string.detail_action_browser),
                    icon = LucideThin.ExternalLink,
                    onClick = onOfflineNotice,
                ),
            ),
            primaryVisible = primaryMode != 1,
            primaryIcon = if (primaryMode == 2) LucideThin.ArrowUpToLine else LucideThin.Maximize2,
            primaryDescription = stringResource(
                if (primaryMode == 2) R.string.action_scroll_to_top else R.string.detail_action_view_image,
            ),
            onPrimaryClick = {
                if (primaryMode == 2) {
                    scope.launch {
                        smoothScrollStaggeredGridToTop(gridState, density.density, columns)
                    }
                } else {
                    onOfflineNotice()
                }
            },
            primaryOnLeft = leftHanded,
            dark = effectDark,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun MockTabbedCollectionScreen(
    title: String,
    tabLabels: List<String>,
    tabIcons: List<Pair<ImageVector, ImageVector>>,
    works: List<SearchItem>,
    users: List<UserSearchItem>,
    contentFilter: ContentFilter,
    waterfallQuality: ImageQuality,
    listQuality: ImageQuality,
    leftHanded: Boolean,
    bottomBarScrollToTop: Boolean,
    supportListToggle: Boolean,
    authorTabIndex: Int = -1,
    filterCategories: List<SearchCategory?>? = null,
    onBack: () -> Unit,
    onOpenWork: () -> Unit,
    onOpenAuthor: () -> Unit,
) {
    val colors = CouiPageDefaults.themeColors()
    val effectDark = isDarkBackdrop(colors.background)
    val staticBackdrop = rememberCouiBackdrop()
    val backdrop = rememberCouiBackdrop()
    val overscroll = rememberCouiOverscrollEffect()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val columns = rememberAdaptiveGridColumns()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    var isWaterfall by remember { mutableStateOf(true) }
    var likedIds by remember { mutableStateOf(emptySet<String>()) }

    val pagerState = rememberPagerState(initialPage = 0, pageCount = { tabLabels.size })
    val gridStates = List(tabLabels.size) { rememberLazyStaggeredGridState() }
    val listStates = List(tabLabels.size) { rememberLazyListState() }
    val current = pagerState.currentPage
    val scrollTopActive by remember(current, isWaterfall) {
        derivedStateOf {
            if (current == authorTabIndex || !isWaterfall) {
                listStates[current].firstVisibleItemIndex >= 4
            } else {
                gridStates[current].firstVisibleItemIndex >= 4
            }
        }
    }

    Box(Modifier.fillMaxSize().background(colors.background)) {
        Box(
            Modifier
                .matchParentSize()
                .couiBackdrop(staticBackdrop)
                .background(colors.background),
        )
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(backdrop)
                .background(colors.background),
        ) {
            HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { pageIndex ->
                if (pageIndex == authorTabIndex) {
                    LazyColumn(
                        state = listStates[pageIndex],
                        modifier = Modifier.fillMaxSize().overscroll(overscroll),
                        contentPadding = PaddingValues(top = statusTop + 64.dp, bottom = navBottom + 104.dp),
                    ) {
                        items(users, key = { "u-$pageIndex-${it.userId}" }) { user ->
                            CenteredReadableBox {
                                UserCard(
                                    user = user,
                                    onClick = onOpenAuthor,
                                    contentFilter = contentFilter,
                                    listQuality = listQuality,
                                )
                            }
                        }
                    }
                } else {
                    val targetCategory = filterCategories?.getOrNull(pageIndex)
                    val visible = works.filter {
                        !contentFilter.shouldHide(it.xRestrict, it.aiType) &&
                            (targetCategory == null || it.category == targetCategory)
                    }
                    if (!isWaterfall && supportListToggle) {
                        LazyColumn(
                            state = listStates[pageIndex],
                            modifier = Modifier.fillMaxSize().overscroll(overscroll),
                            contentPadding = PaddingValues(top = statusTop + 64.dp, bottom = navBottom + 104.dp),
                        ) {
                            items(visible, key = { "row-$pageIndex-${it.id}" }) { work ->
                                CenteredReadableBox {
                                    WorkRow(
                                        isNovel = work.category == SearchCategory.NOVEL,
                                        thumbUrl = work.thumbUrl,
                                        fullUrl = work.fullUrl,
                                        title = work.title,
                                        author = work.userName,
                                        meta = workMeta(
                                            kind = if (work.category == SearchCategory.NOVEL) HistoryEntry.KIND_NOVEL else HistoryEntry.KIND_ILLUST,
                                            illustType = if (work.category == SearchCategory.MANGA) 1 else 0,
                                            id = work.id,
                                        ),
                                        listQuality = listQuality,
                                        xRestrict = work.xRestrict,
                                        aiType = work.aiType,
                                        contentFilter = contentFilter,
                                        onClick = onOpenWork,
                                    )
                                }
                            }
                        }
                    } else {
                        val columns = rememberAdaptiveGridColumns()
                        LazyVerticalStaggeredGrid(
                            columns = StaggeredGridCells.Fixed(columns),
                            state = gridStates[pageIndex],
                            modifier = Modifier.fillMaxSize().overscroll(overscroll),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = statusTop + 64.dp,
                                bottom = navBottom + 104.dp,
                            ),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalItemSpacing = 12.dp,
                        ) {
                            items(visible, key = { "card-$pageIndex-${it.id}" }) { work ->
                                ArtworkCard(
                                    item = work,
                                    contentFilter = contentFilter,
                                    imageQuality = waterfallQuality,
                                    backdrop = staticBackdrop,
                                    isLiked = work.id in likedIds,
                                    onToggleLike = {
                                        likedIds = if (work.id in likedIds) likedIds - work.id else likedIds + work.id
                                    },
                                    onClick = onOpenWork,
                                )
                            }
                        }
                    }
                }
            }
        }

        SecondaryTopBar(
            title = title,
            backdrop = backdrop,
            onBack = onBack,
            trailing = if (supportListToggle) {
                {
                    CircleTopBarButton(
                        icon = if (isWaterfall) CouiIcons.Outlined.LayoutSpliced else CouiIcons.Filled.Grid,
                        contentDescription = stringResource(
                            if (isWaterfall) R.string.bookmarks_layout_list else R.string.bookmarks_layout_waterfall,
                        ),
                        onClick = { isWaterfall = !isWaterfall },
                        backdrop = backdrop,
                        dark = effectDark,
                    )
                }
            } else {
                {}
            },
        )

        val navItems = tabLabels.indices.map { i ->
            CouiNavigationItem(
                title = tabLabels[i],
                icon = tabIcons[i].first,
                selectedIcon = tabIcons[i].second,
            )
        }
        fun scrollToTop(idx: Int) {
            scope.launch {
                if (idx == authorTabIndex || !isWaterfall) {
                    smoothScrollListToTop(listStates[idx], density.density)
                } else {
                    smoothScrollStaggeredGridToTop(gridStates[idx], density.density, columns)
                }
            }
        }
        TabActionBar(
            backdrop = backdrop,
            items = navItems,
            selectedIndex = current,
            onSelection = { idx -> scope.launch { pagerState.animateScrollToPage(idx) } },
            onDoubleTap = { idx -> scrollToTop(idx) },
            primaryVisible = bottomBarScrollToTop && scrollTopActive,
            primaryDescription = stringResource(R.string.action_scroll_to_top),
            onPrimaryClick = { scrollToTop(current) },
            primaryOnLeft = leftHanded,
            dark = effectDark,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun MockCommentsScreen(
    appName: String,
    onBack: () -> Unit,
    onOpenAuthor: () -> Unit,
    onOfflineNotice: () -> Unit,
) {
    val vm: CommentsViewModel = viewModel(key = "dev-mock-comments-$appName") {
        val session = MockCommentSession(appName)
        CommentsViewModel(
            accounts = flowOf(MOCK_READER_UID),
            fetch = { cursor, parent -> session.fetch(cursor, parent) },
            fetchStamps = { session.stamps() },
            fetchEmojis = { session.emojis() },
            post = { text, parent, account, stampId -> session.post(text, parent, account, stampId) },
            delete = { id, account -> session.delete(id, account) },
        )
    }
    CommentsView(
        vm = vm,
        onBack = onBack,
        onLogin = onOfflineNotice,
        onOpenAuthor = { onOpenAuthor() },
        authorId = MOCK_UID,
    )
}

@Composable
private fun MockDownloadHistoryScreen(
    appName: String,
    contentFilter: ContentFilter,
    listQuality: ImageQuality,
    leftHanded: Boolean,
    bottomBarScrollToTop: Boolean,
    onBack: () -> Unit,
    onOpenDetail: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val offlineHint = stringResource(R.string.dev_offline_hint)

    var records by remember(appName) {
        mutableStateOf(
            listOf(
                DownloadHistoryRecord(
                    id = "mock_dl_verified_illust",
                    workId = "10010001",
                    kind = HistoryEntry.KIND_ILLUST,
                    illustType = 0,
                    title = "星屑の记忆（已校验插画）",
                    userName = appName,
                    userId = MOCK_UID,
                    thumbUrl = LOCAL_APP_ICON_URI,
                    completedCount = 1,
                    totalCount = 1,
                    status = DownloadHistoryRecord.STATUS_COMPLETED,
                    savedUris = listOf("content://mock/verified_10010001_p0.jpg"),
                    createdAt = 1_760_000_600_000L,
                    integrityState = DownloadHistoryRecord.INTEGRITY_VERIFIED,
                ),
                DownloadHistoryRecord(
                    id = "mock_dl_verified_manga",
                    workId = "10010002",
                    kind = HistoryEntry.KIND_ILLUST,
                    illustType = 1,
                    title = "夜光漫画合集（R-18 多页已校验）",
                    userName = appName,
                    userId = MOCK_UID,
                    thumbUrl = LOCAL_APP_ICON_URI,
                    xRestrict = 1,
                    completedCount = 4,
                    totalCount = 4,
                    status = DownloadHistoryRecord.STATUS_COMPLETED,
                    savedUris = listOf("content://mock/verified_10010002_p0.png"),
                    createdAt = 1_760_000_500_000L,
                    integrityState = DownloadHistoryRecord.INTEGRITY_VERIFIED,
                ),
                DownloadHistoryRecord(
                    id = "mock_dl_verified_novel",
                    workId = "10010003",
                    kind = HistoryEntry.KIND_NOVEL,
                    title = "黎明前的来信（已校验小说）",
                    userName = appName,
                    userId = MOCK_UID,
                    thumbUrl = LOCAL_APP_ICON_URI,
                    completedCount = 1,
                    totalCount = 1,
                    status = DownloadHistoryRecord.STATUS_COMPLETED,
                    savedUris = listOf("content://mock/verified_10010003.txt"),
                    createdAt = 1_760_000_400_000L,
                    integrityState = DownloadHistoryRecord.INTEGRITY_VERIFIED,
                ),
                DownloadHistoryRecord(
                    id = "mock_dl_tampered",
                    workId = "10010004",
                    kind = HistoryEntry.KIND_ILLUST,
                    title = "点击预览篡改警告弹窗",
                    userName = appName,
                    userId = MOCK_UID,
                    thumbUrl = LOCAL_APP_ICON_URI,
                    completedCount = 1,
                    totalCount = 1,
                    status = DownloadHistoryRecord.STATUS_COMPLETED,
                    savedUris = listOf("content://mock/tampered_10010004_p0.jpg"),
                    createdAt = 1_760_000_300_000L,
                    integrityState = DownloadHistoryRecord.INTEGRITY_MODIFIED,
                ),
                DownloadHistoryRecord(
                    id = "mock_dl_missing",
                    workId = "10010005",
                    kind = HistoryEntry.KIND_ILLUST,
                    title = "本地文件已被移除（缺失状态）",
                    userName = appName,
                    userId = MOCK_UID,
                    thumbUrl = LOCAL_APP_ICON_URI,
                    completedCount = 1,
                    totalCount = 1,
                    status = DownloadHistoryRecord.STATUS_COMPLETED,
                    savedUris = listOf("content://mock/missing_10010005_p0.jpg"),
                    createdAt = 1_760_000_200_000L,
                    integrityState = DownloadHistoryRecord.INTEGRITY_MISSING,
                ),
                DownloadHistoryRecord(
                    id = "mock_dl_failed",
                    workId = "10010006",
                    kind = HistoryEntry.KIND_ILLUST,
                    title = "网络中断示例（下载失败）",
                    userName = appName,
                    userId = MOCK_UID,
                    thumbUrl = LOCAL_APP_ICON_URI,
                    completedCount = 1,
                    totalCount = 3,
                    status = DownloadHistoryRecord.STATUS_FAILED,
                    createdAt = 1_760_000_100_000L,
                ),
                DownloadHistoryRecord(
                    id = "mock_dl_cancelled",
                    workId = "10010007",
                    kind = HistoryEntry.KIND_NOVEL,
                    title = "已取消导出示例",
                    userName = appName,
                    userId = MOCK_UID,
                    thumbUrl = LOCAL_APP_ICON_URI,
                    completedCount = 0,
                    totalCount = 1,
                    status = DownloadHistoryRecord.STATUS_CANCELLED,
                    createdAt = 1_760_000_000_000L,
                ),
            ),
        )
    }
    var unverifiedFiles by remember {
        mutableStateOf(
            listOf(
                DiscoveredExternalFile(
                    uri = "content://mock/ext_98765432.txt",
                    displayName = "tampered_98765432.txt",
                    byteSize = 48_120L,
                    mimeType = "text/plain",
                    inferredWorkId = "98765432",
                    inferredKind = HistoryEntry.KIND_NOVEL,
                ),
                DiscoveredExternalFile(
                    uri = "content://mock/ext_12345678_p0.jpg",
                    displayName = "external_12345678_p0.jpg",
                    byteSize = 1_842_300L,
                    mimeType = "image/jpeg",
                    inferredWorkId = "12345678",
                    inferredKind = HistoryEntry.KIND_ILLUST,
                    inferredPageIndex = 0,
                ),
            ),
        )
    }
    var syncing by remember { mutableStateOf(false) }
    var verifyingUri by remember { mutableStateOf<String?>(null) }
    var mockAuthorized by remember { mutableStateOf(false) }
    var lastReport by remember {
        mutableStateOf<DownloadSyncReport?>(
            DownloadSyncReport(
                checkedCount = 5,
                verifiedCount = 3,
                missingCount = 1,
                modifiedCount = 1,
                restoredFromManifestCount = 0,
                unverifiedFiles = unverifiedFiles,
                truncated = false,
                needsDirectoryAccess = true,
            ),
        )
    }

    fun simulateSync(deep: Boolean) {
        if (syncing) return
        syncing = true
        scope.launch {
            delay(if (deep) 1200L else 650L)
            val report = DownloadSyncReport(
                checkedCount = records.count { it.savedUris.isNotEmpty() },
                verifiedCount = records.count { it.integrityState == DownloadHistoryRecord.INTEGRITY_VERIFIED },
                missingCount = records.count { it.integrityState == DownloadHistoryRecord.INTEGRITY_MISSING },
                modifiedCount = records.count { it.integrityState == DownloadHistoryRecord.INTEGRITY_MODIFIED },
                restoredFromManifestCount = 0,
                unverifiedFiles = unverifiedFiles,
                truncated = false,
            )
            lastReport = report
            syncing = false
            Toast.makeText(
                context,
                resources.getString(
                    R.string.download_sync_done_toast,
                    report.checkedCount,
                    report.verifiedCount,
                    report.modifiedCount + report.missingCount,
                    report.unverifiedFiles.size,
                ),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    fun simulateVerify(file: DiscoveredExternalFile) {
        if (verifyingUri != null) return
        verifyingUri = file.uri
        scope.launch {
            delay(700L)
            if (file.displayName.endsWith(".txt", ignoreCase = true)) {
                Toast.makeText(
                    context,
                    resources.getString(R.string.download_verify_outcome_mismatch),
                    Toast.LENGTH_SHORT,
                ).show()
            } else {
                unverifiedFiles = unverifiedFiles.filterNot { it.uri == file.uri }
                records = listOf(
                    DownloadHistoryRecord(
                        id = "mock_imported_${file.inferredWorkId ?: "ext"}",
                        workId = file.inferredWorkId ?: "12345678",
                        kind = HistoryEntry.KIND_ILLUST,
                        title = "${file.displayName}（模拟已导入）",
                        userName = appName,
                        userId = MOCK_UID,
                        thumbUrl = LOCAL_APP_ICON_URI,
                        completedCount = 1,
                        totalCount = 1,
                        status = DownloadHistoryRecord.STATUS_COMPLETED,
                        savedUris = listOf(file.uri),
                        createdAt = System.currentTimeMillis(),
                        integrityState = DownloadHistoryRecord.INTEGRITY_VERIFIED,
                    ),
                ) + records
                Toast.makeText(
                    context,
                    resources.getString(R.string.download_verify_outcome_imported),
                    Toast.LENGTH_SHORT,
                ).show()
            }
            verifyingUri = null
        }
    }

    DownloadHistoryContent(
        records = records,
        listQuality = listQuality,
        contentFilter = contentFilter,
        bottomBarScrollToTop = bottomBarScrollToTop,
        leftHanded = leftHanded,
        initialFilter = 0,
        onBack = onBack,
        onOpenWork = { _, _ -> onOpenDetail() },
        onDeleteRecord = { id -> records = records.filterNot { it.id == id } },
        onClearAll = { records = emptyList() },
        onOpenExternalFile = { showOfflinePreviewToast(context, offlineHint) },
        syncing = syncing,
        lastReport = lastReport,
        unverifiedFiles = unverifiedFiles,
        verifyingUri = verifyingUri,
        onSyncIncremental = { simulateSync(deep = false) },
        onSyncDeep = { simulateSync(deep = true) },
        needsDirectoryAccess = !mockAuthorized,
        onAuthorizeScanDirectory = {
            mockAuthorized = true
            Toast.makeText(
                context,
                resources.getString(R.string.download_scan_auth_granted_toast),
                Toast.LENGTH_SHORT,
            ).show()
            simulateSync(deep = false)
        },
        onVerifyExternalFile = ::simulateVerify,
        onDismissExternalFile = { file -> unverifiedFiles = unverifiedFiles.filterNot { it.uri == file.uri } },
    )
}
