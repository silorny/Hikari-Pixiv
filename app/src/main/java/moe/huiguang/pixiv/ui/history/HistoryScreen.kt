/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.history

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import kotlinx.coroutines.flow.drop
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.windowInsetsPadding
import com.itos.coui.layout.rememberCouiImeInsets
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.overscroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.shape.CouiShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.HistoryEntry
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.rememberAdaptiveDialogPlacement
import moe.huiguang.pixiv.design.components.touchSelection
import moe.huiguang.pixiv.ui.tags.rememberTagCovers
import moe.huiguang.pixiv.design.CenteredReadableBox
import moe.huiguang.pixiv.design.components.CircleTopBarButton
import moe.huiguang.pixiv.design.components.LazyListFastScrollerOverlay
import moe.huiguang.pixiv.design.components.SwipeRevealRow
import moe.huiguang.pixiv.design.components.SwipeRevealState
import moe.huiguang.pixiv.design.components.WorkRowBody
import moe.huiguang.pixiv.design.components.dismissSwipeOnOutsideTap
import moe.huiguang.pixiv.design.components.isDarkBackdrop
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.ui.common.SecondaryTopBar
import moe.huiguang.pixiv.ui.common.rememberTopBarMenuBounds
import moe.huiguang.pixiv.ui.common.smoothScrollListToTop
import moe.huiguang.pixiv.ui.common.workMeta

@Composable
fun HistoryScreen(
    api: PixivApi,
    settings: SettingsStore,
    onBack: () -> Unit,
    onOpen: (HistoryEntry) -> Unit,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val backdrop = rememberCouiBackdrop()
    val staticBackdrop = rememberCouiBackdrop()
    val windowBackdrop = rememberCouiWindowBackdrop()
    val scope = rememberCoroutineScope()
    val state by settings.state.collectAsState()
    val accountId = state.session?.userId
    val session = viewModel { HistorySession(state.history, accountId) }
    val covers = key(accountId) { rememberTagCovers(api, state.contentFilter) }
    var confirmClear by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var panel by rememberSaveable { mutableStateOf<HistoryPanel?>(null) }
    var showOverflowHistory by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.browseHistoryLimit) {
        showOverflowHistory = false
    }
    val filterLift = rememberPanelLift(panel == HistoryPanel.FILTER)
    val search = rememberTextFieldState()
    val query = search.text.toString()
    val filter = state.historyFilter
    val sortAscending = state.historySortAscending
    val swipeController = remember { SwipeRevealState() }
    val activeListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val density = LocalDensity.current
    val resources = LocalResources.current
    val locale = LocalLocale.current.platformLocale
    val zoneId = remember { java.time.ZoneId.systemDefault() }
    val ime = rememberCouiImeInsets()
    BackHandler(enabled = panel != null && !menuExpanded && !confirmClear) { panel = null }
    fun resetScroll() {
        swipeController.close()
        activeListState.requestScrollToItem(0)
    }
    LaunchedEffect(search) {
        snapshotFlow { search.text.toString() }.drop(1).collect { resetScroll() }
    }
    LaunchedEffect(activeListState.isScrollInProgress) {
        if (activeListState.isScrollInProgress) swipeController.close()
    }
    LaunchedEffect(accountId, state.history) {
        if (session.sync(state.history, accountId)) resetScroll()
    }
    val effectDark = isDarkBackdrop(colors.background)
    var scrollTopActive by remember { mutableStateOf(false) }
    var autoScrollingToTop by remember { mutableStateOf(false) }
    val activeFirstItem by remember(activeListState) {
        derivedStateOf { activeListState.firstVisibleItemIndex }
    }
    LaunchedEffect(filter, activeFirstItem, autoScrollingToTop) {
        if (autoScrollingToTop) {
            scrollTopActive = false
            if (activeFirstItem <= 1) {
                autoScrollingToTop = false
            }
        } else if (!scrollTopActive && activeFirstItem >= 5) {
            scrollTopActive = true
        } else if (scrollTopActive && activeFirstItem <= 1) {
            scrollTopActive = false
        }
    }

    fun refreshHistory() {
        swipeController.close()
        if (filter != 0) settings.setHistoryFilter(0)
        session.sync(state.history, accountId, includeNew = true)
        activeListState.requestScrollToItem(0)
    }

    fun scrollHistoryToTop() {
        autoScrollingToTop = true
        scrollTopActive = false
        scope.launch {
            try {
                smoothScrollListToTop(
                    listState = activeListState,
                    densityPx = density.density,
                )
            } finally {
                autoScrollingToTop = false
            }
        }
    }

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
        val activeCap = state.browseHistoryLimit.maxEntries?.takeIf { it > 0 }
        val filteredBase = remember(session.entries, filter, query, state.contentFilter) {
            session.entries.filter {
                matchesHistoryFilter(it, filter, query) &&
                    !state.contentFilter.shouldHide(it.xRestrict, it.aiType)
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
            buildHistoryTimeline(
                entries = entries,
                nowMillis = System.currentTimeMillis(),
                zoneId = zoneId,
            )
        }
        val todayLabel = stringResource(R.string.history_date_today)
        val yesterdayLabel = stringResource(R.string.history_date_yesterday)
        val earlierLabel = stringResource(R.string.history_date_earlier)
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(backdrop)
                .background(colors.background),
        ) {
            val overscroll = rememberCouiOverscrollEffect()
            LazyColumn(
                state = activeListState,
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
                                text = stringResource(if (session.entries.isEmpty()) R.string.history_empty else R.string.history_no_match),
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
                                if (entry.kind == HistoryEntry.KIND_TAG && entry.thumbUrl.isBlank()) {
                                    // The store validates the actual visit time, not the session's display date.
                                    val visit = remember(state.history, entry.pid) {
                                        state.history.firstOrNull { it.kind == HistoryEntry.KIND_TAG && it.pid == entry.pid }
                                    }
                                    LaunchedEffect(covers, visit) {
                                        if (visit != null && visit.thumbUrl.isBlank()) {
                                            covers.load(visit.title)?.let { url ->
                                                if (settings.current.session?.userId == accountId) {
                                                    settings.updateTagHistoryCover(visit.pid, visit.at, url)
                                                }
                                            }
                                        }
                                    }
                                }
                                CenteredReadableBox {
                                    SwipeRevealRow(
                                        rowKey = item.key,
                                        controller = swipeController,
                                        backdrop = staticBackdrop,
                                        onClick = { onOpen(entry) },
                                        onDelete = { settings.removeHistory(entry.pid, entry.kind) },
                                    ) {
                                        WorkRowBody(
                                            isNovel = entry.kind == HistoryEntry.KIND_NOVEL,
                                            thumbUrl = if (entry.kind == HistoryEntry.KIND_TAG && entry.thumbUrl.isBlank()) {
                                                covers[entry.title].orEmpty()
                                            } else entry.thumbUrl,
                                            title = entry.title,
                                            author = if (entry.kind == HistoryEntry.KIND_AUTHOR) "" else entry.userName,
                                            meta = if (entry.kind == HistoryEntry.KIND_TAG) stringResource(R.string.search_mode_tag)
                                            else workMeta(entry.kind, entry.illustType, entry.pid),
                                            placeholderIcon = if (entry.kind == HistoryEntry.KIND_TAG) LucideThin.Hash else null,
                                            listQuality = state.listQuality,
                                            xRestrict = entry.xRestrict,
                                            aiType = entry.aiType,
                                            tags = entry.tags,
                                            maskBlockedTags = true,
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
            state = activeListState,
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
            mask = filter,
            onMask = { settings.setHistoryFilter(it); resetScroll() },
            search = search,
            showTop = state.bottomBarScrollToTop && scrollTopActive && !autoScrollingToTop,
            onTop = ::scrollHistoryToTop,
            onRefresh = ::refreshHistory,
            leftHanded = state.leftHanded,
            dark = effectDark,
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
                                enabled = session.entries.isNotEmpty() || state.history.isNotEmpty(),
                            ),
                        ),
                        onItemClick = touchSelection { item ->
                            menuExpanded = false
                            when (item.value) {
                                0 -> {
                                    settings.setHistorySortAscending(!sortAscending)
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
        message = stringResource(R.string.history_clear_message),
        placement = rememberAdaptiveDialogPlacement(),
        material = if (windowBackdrop != null) CouiDialogDefaults.material(dark) else null,
        backdrop = windowBackdrop,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.history_clear),
            onClick = touchAction(HapticFeedbackType.Confirm) {
                swipeController.close()
                settings.clearHistory()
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

internal enum class HistoryCategory(val bit: Int) {
    ILLUST(1), MANGA(2), NOVEL(4), AUTHOR(8), FEATURE(16), TAG(32),
}

internal fun matchesHistoryFilter(entry: HistoryEntry, mask: Int, query: String): Boolean {
    val category = when (entry.kind) {
        HistoryEntry.KIND_ILLUST -> if (entry.illustType == 1) HistoryCategory.MANGA else HistoryCategory.ILLUST
        HistoryEntry.KIND_NOVEL -> HistoryCategory.NOVEL
        HistoryEntry.KIND_AUTHOR -> HistoryCategory.AUTHOR
        HistoryEntry.KIND_TAG -> HistoryCategory.TAG
        HistoryEntry.KIND_PIXIVISION -> HistoryCategory.FEATURE
        else -> null
    }
    if (mask != 0 && (category == null || mask and category.bit == 0)) return false
    val term = query.trim()
    if (term.isEmpty()) return true
    val tag = term.removePrefix("#").trim()
    return entry.title.contains(term, true) || entry.userName.contains(term, true) ||
        entry.pid.contains(term) || (tag.isNotEmpty() && entry.tags.any { it.contains(tag, true) })
}

private val HistoryFoldCardShape = CouiShape(16.dp, 3f)

@Composable
internal fun HistoryFoldToggleCard(
    foldedCount: Int,
    cap: Int,
    expanded: Boolean,
    dark: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CouiPageDefaults.themeColors()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .clip(HistoryFoldCardShape)
            .background(colors.card, HistoryFoldCardShape)
            .softClickable(dark = dark, role = Role.Button, shape = HistoryFoldCardShape, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = if (expanded) LucideThin.ChevronUp else LucideThin.ChevronDown,
            contentDescription = null,
            tint = colors.accent,
            modifier = Modifier.size(18.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = stringResource(
                    if (expanded) R.string.history_collapse_folded_fmt else R.string.history_expand_folded_fmt,
                    foldedCount,
                ),
                kind = CouiTextKind.ItemTitle,
                color = colors.accent,
            )
            if (!expanded) {
                Text(
                    text = stringResource(R.string.history_folded_summary_fmt, cap),
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                )
            }
        }
    }
}
