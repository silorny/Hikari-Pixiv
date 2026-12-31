/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.fanbox

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.overscroll
import androidx.compose.foundation.text.input.rememberTextFieldState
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.Dialog
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.rememberCouiImeInsets
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import java.time.ZoneId
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.HistoryEntry
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.CenteredReadableBox
import moe.huiguang.pixiv.design.rememberAdaptiveDialogPlacement
import moe.huiguang.pixiv.design.components.CircleTopBarButton
import moe.huiguang.pixiv.design.components.LazyListFastScrollerOverlay
import moe.huiguang.pixiv.design.components.SwipeRevealRow
import moe.huiguang.pixiv.design.components.SwipeRevealState
import moe.huiguang.pixiv.design.components.WorkRowBody
import moe.huiguang.pixiv.design.components.dismissSwipeOnOutsideTap
import moe.huiguang.pixiv.design.components.isDarkBackdrop
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.components.touchSelection
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.ui.common.SecondaryTopBar
import moe.huiguang.pixiv.ui.common.rememberTopBarMenuBounds
import moe.huiguang.pixiv.ui.common.smoothScrollListToTop
import moe.huiguang.pixiv.ui.history.HistoryControls
import moe.huiguang.pixiv.ui.history.HistoryDateBucket
import moe.huiguang.pixiv.ui.history.HistoryFilterOption
import moe.huiguang.pixiv.ui.history.HistoryFoldToggleCard
import moe.huiguang.pixiv.ui.history.HistoryListItem
import moe.huiguang.pixiv.ui.history.HistoryPanel
import moe.huiguang.pixiv.ui.history.HistorySession
import moe.huiguang.pixiv.ui.history.buildHistoryTimeline
import moe.huiguang.pixiv.ui.history.formatHistoryBucketLabel
import moe.huiguang.pixiv.ui.history.rememberPanelLift
import moe.huiguang.pixiv.ui.history.sortHistoryEntries

private const val FILTER_BIT_POST = 1
private const val FILTER_BIT_CREATOR = 2

/**
 * Isolated FANBOX browsing history screen reusing Pixiv's exact timeline,
 * swipe-to-delete rows, fast scroller, and floating [HistoryControls].
 */
@Composable
fun FanboxHistoryScreen(
    settings: SettingsStore,
    onBack: () -> Unit,
    onOpenPost: (postId: String) -> Unit,
    onOpenCreator: (creatorId: String) -> Unit,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val backdrop = rememberCouiBackdrop()
    val staticBackdrop = rememberCouiBackdrop()
    val windowBackdrop = rememberCouiWindowBackdrop()
    val scope = rememberCoroutineScope()
    val state by settings.state.collectAsState()
    val session = viewModel { HistorySession(state.fanboxHistory) }
    LaunchedEffect(state.fanboxHistory) { session.sync(state.fanboxHistory) }
    var confirmClear by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var panel by rememberSaveable { mutableStateOf<HistoryPanel?>(null) }
    var filterMask by rememberSaveable { mutableIntStateOf(0) }
    var sortAscending by rememberSaveable { mutableStateOf(false) }
    var showOverflowHistory by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.browseHistoryLimit) {
        showOverflowHistory = false
    }
    val filterLift = rememberPanelLift(panel == HistoryPanel.FILTER)
    val search = rememberTextFieldState()
    val query = search.text.toString()
    val swipeController = remember { SwipeRevealState() }
    val listState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val density = LocalDensity.current
    val resources = LocalResources.current
    val locale = LocalLocale.current.platformLocale
    val zoneId = remember { ZoneId.systemDefault() }
    val ime = rememberCouiImeInsets()

    BackHandler(enabled = panel != null && !menuExpanded && !confirmClear) { panel = null }

    fun resetScroll() {
        swipeController.close()
        listState.requestScrollToItem(0)
    }

    fun refreshHistory() {
        filterMask = 0
        session.sync(state.fanboxHistory, includeNew = true)
        resetScroll()
    }

    LaunchedEffect(search) {
        snapshotFlow { search.text.toString() }.drop(1).collect { resetScroll() }
    }
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) swipeController.close()
    }

    val effectDark = isDarkBackdrop(colors.background)
    var scrollTopActive by remember { mutableStateOf(false) }
    var autoScrollingToTop by remember { mutableStateOf(false) }
    val firstVisibleItem by remember(listState) { derivedStateOf { listState.firstVisibleItemIndex } }
    LaunchedEffect(firstVisibleItem, autoScrollingToTop) {
        if (autoScrollingToTop) {
            scrollTopActive = false
            if (firstVisibleItem <= 1) autoScrollingToTop = false
        } else if (!scrollTopActive && firstVisibleItem >= 5) {
            scrollTopActive = true
        } else if (scrollTopActive && firstVisibleItem <= 1) {
            scrollTopActive = false
        }
    }

    fun scrollToTop() {
        autoScrollingToTop = true
        scrollTopActive = false
        scope.launch {
            try {
                smoothScrollListToTop(listState = listState, densityPx = density.density)
            } finally {
                autoScrollingToTop = false
            }
        }
    }

    val creatorIcon = CouiIcons.Filled.UserCircle
    val filterOptions = remember(creatorIcon) {
        listOf(
            HistoryFilterOption(
                bit = FILTER_BIT_POST,
                labelRes = R.string.fanbox_history_filter_post,
                icon = LucideThin.FileText,
            ),
            HistoryFilterOption(
                bit = FILTER_BIT_CREATOR,
                labelRes = R.string.fanbox_history_filter_creator,
                icon = creatorIcon,
            ),
        )
    }

    val activeCap = state.browseHistoryLimit.maxEntries?.takeIf { it > 0 }
    val filteredBase = remember(session.entries, filterMask, query, state.fanboxHideR18) {
        val term = query.trim()
        session.entries.filter { entry ->
            if (state.fanboxHideR18 && entry.xRestrict > 0) return@filter false
            val bit = if (entry.kind == HistoryEntry.KIND_FANBOX_CREATOR) FILTER_BIT_CREATOR else FILTER_BIT_POST
            if (filterMask != 0 && (filterMask and bit) == 0) return@filter false
            if (term.isEmpty()) true
            else entry.title.contains(term, ignoreCase = true) ||
                entry.userName.contains(term, ignoreCase = true) ||
                entry.pid.contains(term, ignoreCase = true)
        }
    }
    val foldedCount = if (query.isBlank() && activeCap != null && filteredBase.size > activeCap) {
        filteredBase.size - activeCap
    } else {
        0
    }
    val entries = remember(filteredBase, activeCap, query, showOverflowHistory, sortAscending) {
        val visible = if (query.isBlank() && activeCap != null && !showOverflowHistory && filteredBase.size > activeCap) {
            filteredBase.take(activeCap)
        } else {
            filteredBase
        }
        sortHistoryEntries(visible, ascending = sortAscending)
    }
    val timeline = remember(entries, zoneId) {
        buildHistoryTimeline(entries = entries, nowMillis = System.currentTimeMillis(), zoneId = zoneId)
    }
    val todayLabel = stringResource(R.string.history_date_today)
    val yesterdayLabel = stringResource(R.string.history_date_yesterday)
    val earlierLabel = stringResource(R.string.history_date_earlier)
    val postMetaLabel = stringResource(R.string.fanbox_history_filter_post)
    val creatorMetaLabel = stringResource(R.string.fanbox_history_filter_creator)

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .dismissSwipeOnOutsideTap(swipeController)
            .windowInsetsPadding(ime),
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
            val overscroll = rememberCouiOverscrollEffect()
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .overscroll(overscroll),
                contentPadding = PaddingValues(
                    top = statusTop + 56.dp + 8.dp,
                    bottom = navBottom + 96.dp,
                ),
            ) {
                if (timeline.isEmpty()) {
                    item(key = "empty") {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 72.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(
                                    if (session.entries.isEmpty()) R.string.fanbox_history_empty
                                    else R.string.history_no_match,
                                ),
                                kind = CouiTextKind.ItemSummary,
                                color = colors.summary,
                            )
                        }
                    }
                } else {
                    items(
                        items = timeline,
                        key = { it.key },
                        contentType = { item ->
                            when (item) {
                                is HistoryListItem.Header -> "historyDateHeader"
                                is HistoryListItem.Row -> "historyRow"
                            }
                        },
                    ) { item ->
                        when (item) {
                            is HistoryListItem.Header -> {
                                CenteredReadableBox {
                                    Text(
                                        text = formatHistoryBucketLabel(
                                            bucket = item.bucket,
                                            todayLabel = todayLabel,
                                            yesterdayLabel = yesterdayLabel,
                                            earlierLabel = earlierLabel,
                                            locale = locale,
                                            zoneId = zoneId,
                                        ),
                                        kind = CouiTextKind.GroupTitle,
                                        color = colors.summary,
                                        textAlign = TextAlign.Start,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 4.dp),
                                    )
                                }
                            }
                            is HistoryListItem.Row -> {
                                val entry = item.entry
                                val isCreator = entry.kind == HistoryEntry.KIND_FANBOX_CREATOR
                                CenteredReadableBox {
                                    SwipeRevealRow(
                                        rowKey = item.key,
                                        controller = swipeController,
                                        backdrop = staticBackdrop,
                                        onClick = {
                                            if (isCreator) onOpenCreator(entry.pid)
                                            else onOpenPost(entry.pid)
                                        },
                                        onDelete = { settings.removeFanboxHistory(entry.pid, entry.kind) },
                                    ) {
                                        WorkRowBody(
                                            thumbUrl = entry.thumbUrl,
                                            title = entry.title,
                                            author = if (isCreator) "@${entry.pid}" else entry.userName,
                                            meta = if (isCreator) creatorMetaLabel else postMetaLabel,
                                            placeholderIcon = if (isCreator) CouiIcons.Filled.UserCircle else LucideThin.FileText,
                                            listQuality = state.listQuality,
                                            xRestrict = entry.xRestrict,
                                            aiType = entry.aiType,
                                            tags = entry.tags,
                                            maskBlockedTags = false,
                                            contentFilter = state.contentFilter,
                                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (foldedCount > 0 && activeCap != null) {
                        item(key = "folded-toggle") {
                            CenteredReadableBox {
                                HistoryFoldToggleCard(
                                    foldedCount = foldedCount,
                                    cap = activeCap,
                                    expanded = showOverflowHistory,
                                    dark = dark,
                                    onClick = { showOverflowHistory = !showOverflowHistory },
                                )
                            }
                        }
                    }
                    item(key = "bottom-spacer") {
                        Spacer(Modifier.height(8.dp + 68.dp * filterLift.value.coerceIn(0f, 1f)))
                    }
                }
            }
        }

        LazyListFastScrollerOverlay(
            state = listState,
            enabled = timeline.isNotEmpty(),
            minItemCount = 15,
            hapticFeedbackEnabled = state.touchHaptics,
            dark = effectDark,
            trackPadding = PaddingValues(
                top = statusTop + 64.dp,
                bottom = navBottom + 96.dp + 68.dp * filterLift.value.coerceIn(0f, 1f),
            ),
            onDragStart = { swipeController.close() },
            bubbleLabelForIndex = { idx ->
                val item = timeline.getOrNull(idx.coerceIn(0, (timeline.size - 1).coerceAtLeast(0)))
                if (item == null || (!item.bucket.let { it != HistoryDateBucket.Earlier } && timeline.none { it is HistoryListItem.Header })) {
                    ""
                } else {
                    formatHistoryBucketLabel(
                        bucket = item.bucket,
                        todayLabel = resources.getString(R.string.history_date_today),
                        yesterdayLabel = resources.getString(R.string.history_date_yesterday),
                        earlierLabel = resources.getString(R.string.history_date_earlier),
                        locale = locale,
                        zoneId = zoneId,
                    )
                }
            },
        )

        HistoryControls(
            backdrop = backdrop,
            panel = panel,
            filterLift = filterLift,
            onPanel = { panel = if (it == panel) null else it },
            mask = filterMask,
            onMask = { filterMask = it; resetScroll() },
            search = search,
            showTop = state.bottomBarScrollToTop && scrollTopActive && !autoScrollingToTop,
            onTop = ::scrollToTop,
            onRefresh = ::refreshHistory,
            leftHanded = state.leftHanded,
            dark = effectDark,
            filterOptions = filterOptions,
            modifier = Modifier.align(Alignment.BottomCenter),
        )

        SecondaryTopBar(
            title = stringResource(R.string.history_title),
            backdrop = backdrop,
            onBack = onBack,
            trailing = {
                val menuBounds = rememberTopBarMenuBounds(offsetY = 8.dp)
                Box(menuBounds.anchorModifier) {
                    CircleTopBarButton(
                        icon = CouiIcons.Filled.More,
                        contentDescription = stringResource(R.string.search_filter_menu),
                        onClick = { menuExpanded = true },
                        backdrop = backdrop,
                        dark = dark,
                        blurRadius = 20f,
                    )
                    Menu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        showSelectionCheckmark = false,
                        headerText = stringResource(R.string.search_menu_sort_header),
                        headerTextAlign = TextAlign.Start,
                        modifier = menuBounds.menuModifier(minWidth = 168.dp),
                        offset = DpOffset(0.dp, 8.dp),
                        items = listOf(
                            CouiMenuItem(
                                value = 0,
                                text = stringResource(R.string.history_sort_by_time) +
                                    if (sortAscending) " ↑" else " ↓",
                            ),
                            CouiMenuItem(
                                value = 100,
                                text = stringResource(R.string.history_refresh_page),
                                dividerBefore = true,
                            ),
                            CouiMenuItem(
                                value = 101,
                                text = stringResource(R.string.search_menu_clear_history),
                                enabled = state.fanboxHistory.isNotEmpty(),
                            ),
                        ),
                        onItemClick = touchSelection { item ->
                            menuExpanded = false
                            when (item.value) {
                                0 -> {
                                    sortAscending = !sortAscending
                                    resetScroll()
                                }
                                100 -> refreshHistory()
                                101 -> confirmClear = true
                            }
                        },
                    )
                }
            },
        )
    }

    Dialog(
        visible = confirmClear,
        onDismissRequest = { confirmClear = false },
        title = stringResource(R.string.history_clear),
        message = stringResource(R.string.fanbox_history_clear_message),
        placement = rememberAdaptiveDialogPlacement(),
        material = if (windowBackdrop != null) CouiDialogDefaults.material(dark) else null,
        backdrop = windowBackdrop,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.history_clear),
            onClick = touchAction(HapticFeedbackType.Confirm) {
                swipeController.close()
                settings.clearFanboxHistory()
                confirmClear = false
            },
            style = CouiDialogActionStyle.Primary,
            colors = CouiDialogDefaults.primaryActionColors(CouiDialogDefaults.colors(dark).destructive),
        ),
        dismissAction = CouiDialogAction(
            text = stringResource(R.string.action_cancel),
            onClick = touchAction { confirmClear = false },
        ),
    )
}
