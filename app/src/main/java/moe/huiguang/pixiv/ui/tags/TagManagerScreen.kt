/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.tags

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.overscroll
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.navigation.CouiNavigationItem
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.store.ContentFilter
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.CenteredReadableBox
import moe.huiguang.pixiv.design.components.FloatingSegmentedControl
import moe.huiguang.pixiv.design.components.SwipeRevealRow
import moe.huiguang.pixiv.design.components.SwipeRevealState
import moe.huiguang.pixiv.design.components.TabActionBar
import moe.huiguang.pixiv.design.components.WorkRowBody
import moe.huiguang.pixiv.design.components.dismissSwipeOnOutsideTap
import moe.huiguang.pixiv.design.components.isDarkBackdrop
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.design.rememberIsLandscapeSplit
import moe.huiguang.pixiv.ui.common.SecondaryTopBar
import moe.huiguang.pixiv.ui.common.smoothScrollListToTop

/**
 * Saved & blocked tag management screen reusing [HistoryScreen]'s WorkRow +
 * SwipeRevealRow + TabActionBar layout.
 *
 * - Tab 0 (`收藏标签`): displays saved tags with Pixiv tag covers; left swipe triggers `取消收藏`.
 * - Tab 1 (`屏蔽标签`): displays blocked tags with blurred cover + orange `已屏蔽` badge; left swipe triggers `取消屏蔽`.
 */
@Composable
fun TagManagerScreen(
    initialTab: Int = 0,
    api: PixivApi,
    settings: SettingsStore,
    onBack: () -> Unit,
    onOpenTag: (String) -> Unit,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val backdrop = rememberCouiBackdrop()
    val staticBackdrop = rememberCouiBackdrop()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val resources = LocalResources.current
    val state by settings.state.collectAsState()
    val initialPage = initialTab.coerceIn(0, 1)
    val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { 2 })
    val activeTab by remember { derivedStateOf { pagerState.currentPage } }
    var selectedNavTab by rememberSaveable { mutableIntStateOf(initialPage) }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.isScrollInProgress to pagerState.settledPage }
            .distinctUntilChanged()
            .collect { (scrolling, settled) ->
                if (!scrolling) {
                    selectedNavTab = settled
                }
            }
    }

    val swipeController = remember { SwipeRevealState() }
    val listStates = List(2) { index ->
        rememberSaveable(index, saver = LazyListState.Saver) { LazyListState() }
    }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val isLandscapeSplit = rememberIsLandscapeSplit()
    val effectDark = isDarkBackdrop(colors.background)

    LaunchedEffect(activeTab) { swipeController.close() }
    val activeListState = listStates[activeTab]
    LaunchedEffect(activeListState.isScrollInProgress) {
        if (activeListState.isScrollInProgress) swipeController.close()
    }

    val covers = rememberTagCovers(api, state.contentFilter)

    var scrollTopActive by remember { mutableStateOf(false) }
    var autoScrollingToTop by remember { mutableStateOf(false) }
    val activeFirstItem by remember(activeTab, listStates) {
        derivedStateOf { listStates[activeTab].firstVisibleItemIndex }
    }
    LaunchedEffect(activeTab, activeFirstItem, autoScrollingToTop) {
        if (autoScrollingToTop) {
            scrollTopActive = false
            if (activeFirstItem <= 1) autoScrollingToTop = false
        } else if (!scrollTopActive && activeFirstItem >= 5) {
            scrollTopActive = true
        } else if (scrollTopActive && activeFirstItem <= 1) {
            scrollTopActive = false
        }
    }

    val density = LocalDensity.current
    fun scrollTabToTop(targetPage: Int = activeTab) {
        autoScrollingToTop = true
        scrollTopActive = false
        scope.launch {
            try {
                smoothScrollListToTop(
                    listState = listStates[targetPage],
                    densityPx = density.density,
                )
            } finally {
                autoScrollingToTop = false
            }
        }
    }

    val tabLabels = listOf(
        stringResource(R.string.tag_manager_tab_favorite),
        stringResource(R.string.tag_manager_tab_blocked),
    )

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .dismissSwipeOnOutsideTap(swipeController),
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
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                userScrollEnabled = true,
                modifier = Modifier.fillMaxSize(),
            ) { pageTab ->
                val isBlockedTab = pageTab == 1
                val tags = if (isBlockedTab) state.blockedTags else state.favoriteTags
                val overscroll = rememberCouiOverscrollEffect()
                val pageListState = listStates[pageTab]

                LazyColumn(
                    state = pageListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .overscroll(overscroll),
                    contentPadding = PaddingValues(
                        top = statusTop + 56.dp + 8.dp,
                        bottom = navBottom + if (isLandscapeSplit) 24.dp else 88.dp,
                    ),
                ) {
                    if (tags.isEmpty()) {
                        item(key = "empty-$pageTab") {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 72.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(
                                        if (isBlockedTab) {
                                            R.string.tag_manager_empty_blocked
                                        } else {
                                            R.string.tag_manager_empty_favorite
                                        },
                                    ),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            }
                        }
                    } else {
                        items(
                            items = tags,
                            key = { tag -> "${if (isBlockedTab) "blk" else "fav"}-$tag" },
                            contentType = { "tagRow" },
                        ) { tag ->
                            LaunchedEffect(covers, tag) { covers.load(tag) }
                            val rowKey = "${if (isBlockedTab) "blk" else "fav"}-$tag"
                            val actionLabel = stringResource(
                                if (isBlockedTab) R.string.tag_manager_unblock else R.string.tag_manager_unfavorite,
                            )
                            val confirmLabel = stringResource(
                                if (isBlockedTab) {
                                    R.string.tag_manager_confirm_unblock
                                } else {
                                    R.string.tag_manager_confirm_unfavorite
                                },
                            )
                            val rowMeta = stringResource(
                                if (isBlockedTab) R.string.tag_manager_blocked_meta else R.string.tag_manager_favorite_meta,
                            )
                            val rowFilter = remember(isBlockedTab, tag) {
                                if (isBlockedTab) ContentFilter(blockedTags = setOf(tag)) else ContentFilter()
                            }
                            CenteredReadableBox {
                                SwipeRevealRow(
                                    rowKey = rowKey,
                                    controller = swipeController,
                                    backdrop = staticBackdrop,
                                    actionLabel = actionLabel,
                                    confirmActionLabel = confirmLabel,
                                    onClick = { onOpenTag(tag) },
                                    onDelete = {
                                        if (isBlockedTab) {
                                            settings.toggleBlockedTag(tag)
                                            Toast.makeText(
                                                context,
                                                resources.getString(R.string.tag_manager_unblocked, tag),
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        } else {
                                            settings.toggleFavoriteTag(tag)
                                            Toast.makeText(
                                                context,
                                                resources.getString(R.string.tag_manager_unfavorited, tag),
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                    },
                                ) {
                                    WorkRowBody(
                                        thumbUrl = covers[tag].orEmpty(),
                                        title = "#$tag",
                                        author = "",
                                        meta = rowMeta,
                                        listQuality = state.listQuality,
                                        tags = if (isBlockedTab) listOf(tag) else emptyList(),
                                        maskBlockedTags = isBlockedTab,
                                        contentFilter = rowFilter,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(10.dp),
                                    )
                                }
                            }
                        }
                        item(key = "bottom-spacer-$pageTab") { Spacer(Modifier.height(8.dp)) }
                    }
                }
            }
        }

        if (!isLandscapeSplit) {
            val navItems = listOf(
                CouiNavigationItem(
                    title = stringResource(R.string.tag_manager_tab_favorite),
                    icon = CouiIcons.Outlined.Favorite,
                    selectedIcon = CouiIcons.Filled.Favorite,
                ),
                CouiNavigationItem(
                    title = stringResource(R.string.tag_manager_tab_blocked),
                    icon = LucideThin.EyeOff,
                    selectedIcon = LucideThin.EyeOff,
                ),
            )
            TabActionBar(
                backdrop = backdrop,
                items = navItems,
                selectedIndex = selectedNavTab,
                onSelection = { target ->
                    selectedNavTab = target
                    scope.launch { pagerState.animateScrollToPage(target) }
                },
                onDoubleTap = { target -> scrollTabToTop(target) },
                primaryVisible = state.bottomBarScrollToTop && scrollTopActive && !autoScrollingToTop,
                primaryDescription = stringResource(R.string.action_scroll_to_top),
                onPrimaryClick = { scrollTabToTop(activeTab) },
                primaryOnLeft = state.leftHanded,
                dark = effectDark,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        val landscapeSwitcher: (@Composable () -> Unit)? = if (isLandscapeSplit) {
            {
                FloatingSegmentedControl(
                    labels = tabLabels,
                    selectedIndex = selectedNavTab,
                    onSelected = { target ->
                        selectedNavTab = target
                        scope.launch { pagerState.animateScrollToPage(target) }
                    },
                    backdrop = backdrop,
                    dark = dark,
                )
            }
        } else {
            null
        }
        val switcherAtStart = if (androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl) {
            !state.leftHanded
        } else {
            state.leftHanded
        }
        SecondaryTopBar(
            title = stringResource(R.string.tag_manager_title),
            backdrop = backdrop,
            onBack = onBack,
            afterTitle = if (switcherAtStart && landscapeSwitcher != null) {
                { landscapeSwitcher() }
            } else {
                null
            },
            trailing = {
                if (!switcherAtStart && landscapeSwitcher != null) {
                    landscapeSwitcher()
                }
            },
        )
    }
}
