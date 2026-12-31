/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.series

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.WatchedSeriesUpdate
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.store.FavoriteStore
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.CenteredReadableBox
import moe.huiguang.pixiv.design.components.CircleTopBarButton
import moe.huiguang.pixiv.design.components.LazyListFastScrollerOverlay
import moe.huiguang.pixiv.design.components.SwipeRevealRow
import moe.huiguang.pixiv.design.components.SwipeRevealState
import moe.huiguang.pixiv.design.components.WorkRowBody
import moe.huiguang.pixiv.design.components.dismissSwipeOnOutsideTap
import moe.huiguang.pixiv.design.components.isDarkBackdrop
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.components.touchSelection
import moe.huiguang.pixiv.design.rememberAdaptiveDialogPlacement
import moe.huiguang.pixiv.ui.common.SecondaryTopBar
import moe.huiguang.pixiv.ui.common.rememberTopBarMenuBounds
import moe.huiguang.pixiv.ui.common.smoothScrollListToTop
import moe.huiguang.pixiv.ui.history.HistoryControls
import moe.huiguang.pixiv.ui.history.HistoryFilterOption
import moe.huiguang.pixiv.ui.history.HistoryPanel
import moe.huiguang.pixiv.ui.history.rememberPanelLift

private const val SERIES_FILTER_MANGA = 1
private const val SERIES_FILTER_NOVEL = 2

/**
 * Watched Series list (`我的 -> 系列追更`):
 * - Reuses HistoryScreen's exact list view (`SwipeRevealRow` + `WorkRowBody` + fast scroller).
 * - Displays each series' header/cover image directly.
 * - Uses HistoryControls' 3-body metaball Navigation bar + Floating toolbar (filter, search, refresh, scroll-to-top).
 * - Notification settings live exclusively in Settings.
 */
@Composable
fun WatchedSeriesScreen(
    api: PixivApi,
    favorites: FavoriteStore,
    settings: SettingsStore,
    onBack: () -> Unit,
    onOpenSeries: (kind: String, seriesId: String, startId: String) -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val density = LocalDensity.current
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val backdrop = rememberCouiBackdrop()
    val staticBackdrop = rememberCouiBackdrop()
    val windowBackdrop = rememberCouiWindowBackdrop()
    val effectDark = isDarkBackdrop(colors.background)
    val overscroll = rememberCouiOverscrollEffect()
    val scope = rememberCoroutineScope()

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val state by settings.state.collectAsState()
    val cachedSeries by favorites.watchedSeriesCache.collectAsState()
    val followedNovels by favorites.followedSeries.collectAsState()
    val followedManga by favorites.followedMangaSeries.collectAsState()
    val visitedKeys by favorites.visitedSeriesKeys.collectAsState()

    val search = rememberTextFieldState()
    var panel by rememberSaveable { mutableStateOf<HistoryPanel?>(null) }
    var filterMask by rememberSaveable { mutableStateOf(0) }
    var sortByEpisodes by rememberSaveable { mutableStateOf(false) }
    var syncing by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var pendingUnwatch by remember { mutableStateOf<WatchedSeriesUpdate?>(null) }

    val listState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val swipeController = remember { SwipeRevealState() }
    val filterLift = rememberPanelLift(panel == HistoryPanel.FILTER)
    var scrollTopActive by remember { mutableStateOf(false) }
    var autoScrollingToTop by remember { mutableStateOf(false) }

    val mangaIcon = CouiIcons.Outlined.Album
    val novelIcon = CouiIcons.Filled.BookOpen
    val filterOptions = remember(mangaIcon, novelIcon) {
        listOf(
            HistoryFilterOption(
                bit = SERIES_FILTER_MANGA,
                labelRes = R.string.filter_manga,
                icon = mangaIcon,
            ),
            HistoryFilterOption(
                bit = SERIES_FILTER_NOVEL,
                labelRes = R.string.filter_novel,
                icon = novelIcon,
            ),
        )
    }

    fun resetScroll() {
        swipeController.close()
        scope.launch { listState.scrollToItem(0) }
    }

    fun scrollToTop() {
        autoScrollingToTop = true
        scrollTopActive = false
        swipeController.close()
        scope.launch {
            try {
                smoothScrollListToTop(listState, density.density)
            } finally {
                autoScrollingToTop = false
            }
        }
    }

    BackHandler(enabled = panel != null) {
        panel = null
    }

    LaunchedEffect(search) {
        snapshotFlow { search.text.toString() }
            .drop(1)
            .collect { resetScroll() }
    }

    val firstVisibleIndex by remember(listState) {
        derivedStateOf { listState.firstVisibleItemIndex }
    }
    LaunchedEffect(firstVisibleIndex, autoScrollingToTop) {
        if (autoScrollingToTop) {
            scrollTopActive = false
            if (firstVisibleIndex <= 0) autoScrollingToTop = false
        } else if (!scrollTopActive && firstVisibleIndex >= 4) {
            scrollTopActive = true
        } else if (scrollTopActive && firstVisibleIndex <= 1) {
            scrollTopActive = false
        }
    }

    suspend fun syncSeries(showToast: Boolean) {
        if (syncing) return
        syncing = true
        try {
            val remote = if (state.session != null) {
                runCatching { api.watchedSeriesUpdates() }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
            val remoteNovelIds = remote.filter { it.kind == "novel" }.mapTo(HashSet()) { it.seriesId }
            val remoteMangaIds = remote.filter { it.kind != "novel" }.mapTo(HashSet()) { it.seriesId }
            val cachedByKey = cachedSeries.associateBy {
                "${if (it.kind == "novel") "novel" else "manga"}_${it.seriesId}"
            }

            val novelExtras = followedNovels
                .filter { it.isNotEmpty() && it !in remoteNovelIds }
                .take(16)
                .mapNotNull { seriesId ->
                    val cached = cachedByKey["novel_$seriesId"]
                    val meta = runCatching { api.seriesDetail(isNovel = true, seriesId = seriesId) }.getOrNull()
                    if (meta != null) {
                        val content = runCatching { api.novelSeriesContent(seriesId) }.getOrNull()
                        val latestEp = content?.episodes?.lastOrNull()
                        val latestWorkId = latestEp?.id ?: content?.allIds?.lastOrNull().orEmpty()
                        WatchedSeriesUpdate(
                            seriesId = seriesId,
                            seriesTitle = meta.title.ifBlank { cached?.seriesTitle.orEmpty() },
                            kind = "novel",
                            authorId = meta.authorId,
                            authorName = meta.authorName,
                            latestWorkId = latestWorkId.ifBlank { cached?.latestWorkId.orEmpty() },
                            latestWorkTitle = latestEp?.title.orEmpty(),
                            coverUrl = meta.coverUrl.ifBlank { latestEp?.thumbUrl.orEmpty() }
                                .ifBlank { cached?.coverUrl.orEmpty() },
                            episodeCount = maxOf(meta.total, cached?.episodeCount ?: 0),
                        )
                    } else {
                        cached
                    }
                }

            val mangaExtras = followedManga
                .filter { it.isNotEmpty() && it !in remoteMangaIds }
                .take(16)
                .mapNotNull { seriesId ->
                    val cached = cachedByKey["manga_$seriesId"]
                    val meta = runCatching { api.seriesDetail(isNovel = false, seriesId = seriesId) }.getOrNull()
                    if (cached != null) {
                        val anchorId = cached.latestWorkId.takeIf { it.isNotBlank() }
                        val latest = if (anchorId != null) {
                            runCatching { api.seriesMore(anchorId, isNovel = false, count = 5) }
                                .getOrDefault(emptyList())
                                .maxByOrNull { it.order }
                        } else {
                            null
                        }
                        val nextWorkId = if (latest != null && latest.id != cached.latestWorkId) latest.id else cached.latestWorkId
                        val nextWorkTitle = if (latest != null && latest.id != cached.latestWorkId) {
                            latest.title.ifBlank { cached.latestWorkTitle }
                        } else {
                            cached.latestWorkTitle
                        }
                        cached.copy(
                            seriesTitle = meta?.title?.takeIf { it.isNotBlank() } ?: cached.seriesTitle,
                            authorId = meta?.authorId?.takeIf { it.isNotBlank() } ?: cached.authorId,
                            authorName = meta?.authorName?.takeIf { it.isNotBlank() }
                                ?: latest?.userName?.takeIf { it.isNotBlank() }
                                ?: cached.authorName,
                            latestWorkId = nextWorkId,
                            latestWorkTitle = nextWorkTitle,
                            coverUrl = meta?.coverUrl?.takeIf { it.isNotBlank() }
                                ?: cached.coverUrl.ifBlank { latest?.thumbUrl.orEmpty() },
                            episodeCount = maxOf(cached.episodeCount, meta?.total ?: 0, latest?.order ?: 0),
                        )
                    } else if (meta != null) {
                        WatchedSeriesUpdate(
                            seriesId = seriesId,
                            seriesTitle = meta.title,
                            kind = "manga",
                            authorId = meta.authorId,
                            authorName = meta.authorName,
                            latestWorkId = meta.firstWorkId,
                            latestWorkTitle = "",
                            coverUrl = meta.coverUrl,
                            episodeCount = meta.total,
                        )
                    } else {
                        null
                    }
                }

            val baseMerged = (remote + novelExtras + mangaExtras)
                .distinctBy { "${if (it.kind == "novel") "novel" else "manga"}_${it.seriesId}" }

            // Backfill official series header covers for any entry still missing a cover URL.
            var backfillCount = 0
            val merged = baseMerged.map { entry ->
                if (entry.coverUrl.isBlank() && backfillCount < 12) {
                    backfillCount++
                    val isNovel = entry.kind == "novel"
                    val detail = runCatching { api.seriesDetail(isNovel = isNovel, seriesId = entry.seriesId) }.getOrNull()
                    if (detail != null) {
                        entry.copy(
                            seriesTitle = entry.seriesTitle.ifBlank { detail.title },
                            authorId = entry.authorId.ifBlank { detail.authorId },
                            authorName = entry.authorName.ifBlank { detail.authorName },
                            coverUrl = detail.coverUrl.ifBlank { entry.coverUrl },
                            episodeCount = maxOf(entry.episodeCount, detail.total),
                        )
                    } else {
                        entry
                    }
                } else {
                    entry
                }
            }.sortedByDescending { it.latestWorkId.toLongOrNull() ?: it.seriesId.toLongOrNull() ?: 0L }

            favorites.saveWatchedSeriesCache(merged)
            if (merged.isNotEmpty()) {
                settings.collectUnseenIdsAndUpdate(
                    SettingsStore.KEY_NOTIF_SEEN_SERIES_EPISODES,
                    merged.map { it.seenKey },
                )
            }
            if (showToast) {
                Toast.makeText(
                    context,
                    resources.getString(R.string.watched_series_synced_toast, merged.size),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        } catch (c: CancellationException) {
            throw c
        } finally {
            syncing = false
        }
    }

    LaunchedEffect(state.session?.userId) {
        syncSeries(showToast = false)
    }

    val searchQuery = search.text.toString().trim()
    val filteredItems = remember(cachedSeries, filterMask, searchQuery, sortByEpisodes, visitedKeys) {
        val base = cachedSeries.filter { item ->
            val bit = if (item.kind == "novel") SERIES_FILTER_NOVEL else SERIES_FILTER_MANGA
            val maskMatch = filterMask == 0 || (filterMask and bit != 0)
            if (!maskMatch) return@filter false
            if (searchQuery.isEmpty()) return@filter true
            item.seriesTitle.contains(searchQuery, ignoreCase = true) ||
                item.authorName.contains(searchQuery, ignoreCase = true) ||
                item.latestWorkTitle.contains(searchQuery, ignoreCase = true) ||
                item.seriesId.contains(searchQuery)
        }
        if (sortByEpisodes) {
            base.sortedWith(
                compareByDescending<WatchedSeriesUpdate> { it.episodeCount }
                    .thenByDescending { it.latestWorkId.toLongOrNull() ?: it.seriesId.toLongOrNull() ?: 0L },
            )
        } else {
            base.sortedWith(
                compareByDescending<WatchedSeriesUpdate> {
                    val key = "${if (it.kind == "novel") "novel" else "manga"}_${it.seriesId}"
                    val visited = visitedKeys[key]
                    visited != null && visited != it.seenKey
                }.thenByDescending { it.latestWorkId.toLongOrNull() ?: it.seriesId.toLongOrNull() ?: 0L },
            )
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(rememberCouiImeInsets())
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
                if (filteredItems.isEmpty()) {
                    item(key = "empty") {
                        CenteredReadableBox {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 32.dp, vertical = 72.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = when {
                                        syncing -> stringResource(R.string.search_loading)
                                        cachedSeries.isEmpty() -> stringResource(R.string.watched_series_empty_title)
                                        searchQuery.isNotEmpty() -> stringResource(R.string.watched_series_no_match)
                                        else -> stringResource(R.string.watched_series_empty_filtered)
                                    },
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                    textAlign = TextAlign.Center,
                                )
                                if (!syncing && cachedSeries.isEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = stringResource(R.string.watched_series_empty_hint_v2),
                                        kind = CouiTextKind.ItemSummary,
                                        color = colors.summary,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    items(
                        items = filteredItems,
                        key = { "${if (it.kind == "novel") "novel" else "manga"}_${it.seriesId}" },
                    ) { item ->
                        val rowKey = "${if (item.kind == "novel") "novel" else "manga"}_${item.seriesId}"
                        val hasUpdate = favorites.hasUnseenSeriesUpdate(item)
                        val typeLabel = stringResource(
                            if (item.kind == "novel") R.string.filter_novel else R.string.filter_manga,
                        )
                        val meta = buildList {
                            add(typeLabel)
                            if (item.episodeCount > 0) {
                                add(stringResource(R.string.watched_series_episodes_fmt, item.episodeCount))
                            }
                            if (item.latestWorkTitle.isNotBlank()) {
                                add(stringResource(R.string.watched_series_latest_fmt, item.latestWorkTitle))
                            }
                        }.joinToString(" · ")
                        CenteredReadableBox {
                            SwipeRevealRow(
                                rowKey = rowKey,
                                controller = swipeController,
                                backdrop = staticBackdrop,
                                actionLabel = stringResource(R.string.reader_series_unwatch),
                                confirmActionLabel = stringResource(R.string.reader_series_unwatch),
                                onClick = {
                                    favorites.markSeriesVisited(item.kind, item.seriesId, item.seenKey)
                                    val routeKind = if (item.kind == "novel") "novel" else "manga"
                                    onOpenSeries(routeKind, item.seriesId, item.latestWorkId)
                                },
                                onDelete = { pendingUnwatch = item },
                            ) {
                                WorkRowBody(
                                    isNovel = item.kind == "novel",
                                    thumbUrl = item.coverUrl,
                                    title = item.seriesTitle.ifBlank { item.seriesId },
                                    author = item.authorName,
                                    meta = meta,
                                    placeholderIcon = if (item.kind == "novel") {
                                        CouiIcons.Filled.BookOpen
                                    } else {
                                        CouiIcons.Outlined.Album
                                    },
                                    badgeText = if (hasUpdate) {
                                        stringResource(R.string.watched_series_updated_badge)
                                    } else {
                                        null
                                    },
                                    listQuality = state.listQuality,
                                    xRestrict = item.xRestrict,
                                    aiType = item.aiType,
                                    contentFilter = state.contentFilter,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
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
            enabled = filteredItems.isNotEmpty(),
            minItemCount = 15,
            hapticFeedbackEnabled = state.touchHaptics,
            dark = effectDark,
            trackPadding = PaddingValues(
                top = statusTop + 64.dp,
                bottom = navBottom + 96.dp + 68.dp * filterLift.value.coerceIn(0f, 1f),
            ),
            onDragStart = { swipeController.close() },
            bubbleLabelForIndex = { idx ->
                val item = filteredItems.getOrNull(idx.coerceIn(0, (filteredItems.size - 1).coerceAtLeast(0)))
                item?.seriesTitle?.take(1).orEmpty()
            },
        )

        HistoryControls(
            backdrop = backdrop,
            panel = panel,
            filterLift = filterLift,
            onPanel = { panel = if (it == panel) null else it },
            mask = filterMask,
            onMask = {
                filterMask = it
                resetScroll()
            },
            search = search,
            showTop = state.bottomBarScrollToTop && scrollTopActive && !autoScrollingToTop,
            onTop = ::scrollToTop,
            onRefresh = {
                swipeController.close()
                scope.launch { syncSeries(showToast = true) }
            },
            leftHanded = state.leftHanded,
            dark = effectDark,
            filterOptions = filterOptions,
            searchHintRes = R.string.watched_series_search_hint,
            modifier = Modifier.align(Alignment.BottomCenter),
        )

        val menuBounds = rememberTopBarMenuBounds(offsetY = 8.dp)
        SecondaryTopBar(
            title = stringResource(R.string.settings_series_tracking),
            backdrop = backdrop,
            onBack = onBack,
            trailing = {
                Box(menuBounds.anchorModifier) {
                    CircleTopBarButton(
                        icon = CouiIcons.Filled.More,
                        contentDescription = stringResource(R.string.action_more),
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
                        modifier = menuBounds.menuModifier(minWidth = 176.dp),
                        offset = DpOffset(0.dp, 8.dp),
                        items = listOf(
                            CouiMenuItem(
                                value = 0,
                                text = stringResource(
                                    if (sortByEpisodes) R.string.watched_series_sort_updated
                                    else R.string.watched_series_sort_episodes,
                                ),
                            ),
                            CouiMenuItem(
                                value = 1,
                                text = stringResource(R.string.watched_series_check_now),
                                enabled = !syncing,
                                dividerBefore = true,
                            ),
                        ),
                        onItemClick = touchSelection { menuItem ->
                            menuExpanded = false
                            when (menuItem.value) {
                                0 -> {
                                    sortByEpisodes = !sortByEpisodes
                                    resetScroll()
                                }
                                1 -> scope.launch { syncSeries(showToast = true) }
                            }
                        },
                    )
                }
            },
        )
    }

    val activeUnwatch = pendingUnwatch
    val dialogMaterial = if (CouiDialogDefaults.isMaterialSupported() && windowBackdrop != null) {
        CouiDialogDefaults.material(dark)
    } else {
        null
    }
    Dialog(
        visible = activeUnwatch != null,
        onDismissRequest = { pendingUnwatch = null },
        title = stringResource(R.string.watched_series_unwatch_title),
        message = stringResource(
            R.string.watched_series_unwatch_message,
            activeUnwatch?.seriesTitle?.ifBlank { activeUnwatch.seriesId }.orEmpty(),
        ),
        placement = rememberAdaptiveDialogPlacement(),
        material = dialogMaterial,
        backdrop = windowBackdrop,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.reader_series_unwatch),
            style = CouiDialogActionStyle.Primary,
            colors = CouiDialogDefaults.primaryActionColors(CouiDialogDefaults.colors(dark).destructive),
            onClick = touchAction(HapticFeedbackType.Confirm) {
                val target = pendingUnwatch
                pendingUnwatch = null
                if (target != null) {
                    val isNovel = target.kind == "novel"
                    if (isNovel) {
                        favorites.setSeriesFollowed(target.seriesId, false)
                    } else {
                        favorites.setMangaSeriesFollowed(target.seriesId, false)
                    }
                    favorites.removeWatchedSeriesSnapshot(target.kind, target.seriesId)
                    scope.launch {
                        runCatching {
                            if (isNovel) {
                                api.watchNovelSeries(target.seriesId, false)
                            } else {
                                api.watchMangaSeries(target.seriesId, false)
                            }
                        }
                    }
                    Toast.makeText(
                        context,
                        resources.getString(R.string.watched_series_removed_toast),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            },
        ),
        dismissAction = CouiDialogAction(
            text = stringResource(R.string.action_cancel),
            onClick = touchAction { pendingUnwatch = null },
        ),
    )
}
