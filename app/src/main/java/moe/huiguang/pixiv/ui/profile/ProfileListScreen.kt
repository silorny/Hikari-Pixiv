/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.profile

import android.widget.Toast
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.navigation.CouiNavigationItem
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiColor
import com.itos.coui.theme.CouiTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.HistoryEntry
import moe.huiguang.pixiv.data.model.SearchCategory
import moe.huiguang.pixiv.data.model.UserSearchItem
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.repo.EngagementRepository
import moe.huiguang.pixiv.data.store.ContentFilter
import moe.huiguang.pixiv.data.store.ImageQuality
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.CenteredReadableBox
import moe.huiguang.pixiv.design.components.CircleTopBarButton
import moe.huiguang.pixiv.design.components.FloatingSegmentedControl
import moe.huiguang.pixiv.design.components.RetryErrorState
import moe.huiguang.pixiv.design.components.formatUiError
import moe.huiguang.pixiv.design.components.SwipeRevealActionRow
import moe.huiguang.pixiv.design.components.SwipeRevealState
import moe.huiguang.pixiv.design.components.TabActionBar
import moe.huiguang.pixiv.design.components.UserCard
import moe.huiguang.pixiv.design.components.UserCardBody
import moe.huiguang.pixiv.design.components.WorkRow
import moe.huiguang.pixiv.design.components.dismissSwipeOnOutsideTap
import moe.huiguang.pixiv.design.components.isDarkBackdrop
import moe.huiguang.pixiv.design.components.touchSelection
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.design.rememberIsLandscapeSplit
import moe.huiguang.pixiv.ui.common.SecondaryTopBar
import moe.huiguang.pixiv.ui.common.rememberTopBarMenuBounds
import moe.huiguang.pixiv.ui.common.smoothScrollListToTop
import moe.huiguang.pixiv.ui.common.workMeta

private val PurplePrivateDay = Color(0xFF8E44EC)
private val PurplePrivateNight = Color(0xFF9E66FF)

private const val MENU_VISIBILITY_PUBLIC = 10
private const val MENU_VISIBILITY_PRIVATE = 11
private const val MENU_SHOW_WORKS = 1

private data class ProfileWorkRowItem(
    val id: String,
    val kind: String,
    val illustType: Int,
    val title: String,
    val thumbUrl: String,
    val author: String,
)

private data class FollowingTabState(
    val items: List<UserSearchItem>? = null,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val endReached: Boolean = false,
    val error: String? = null,
)

/**
 * Secondary list screen opened from "我的" stat capsule (关注 / 好P友 / 作品).
 *
 * When viewing the signed-in user's Following list, renders public & private
 * ("悄悄关注") pages inside a persistent [HorizontalPager] with bottom
 * [TabActionBar] navigation and left-swipe cards to move creators between
 * public and private visibility.
 */
@Composable
fun ProfileListScreen(
    engagement: EngagementRepository,
    uid: String,
    kind: String,
    api: PixivApi,
    settings: SettingsStore,
    onBack: () -> Unit,
    onOpenAuthor: (String) -> Unit,
    onOpenWork: (kind: String, id: String) -> Unit,
) {
    val isFollowingList = kind != "mypixiv" && kind != "works"
    if (isFollowingList) {
        FollowingProfileListScreen(
            engagement = engagement,
            uid = uid,
            api = api,
            settings = settings,
            onBack = onBack,
            onOpenAuthor = onOpenAuthor,
            onOpenWork = onOpenWork,
        )
        return
    }

    val resources = LocalResources.current
    val colors = CouiPageDefaults.themeColors()
    val backdrop = rememberCouiBackdrop()
    val overscroll = rememberCouiOverscrollEffect()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val listTopPadding = statusTop + 56.dp + 8.dp
    val titleRes = if (kind == "mypixiv") R.string.profile_mypixiv else R.string.profile_works

    var users by remember(uid, kind) { mutableStateOf<List<UserSearchItem>>(emptyList()) }
    var works by remember(uid, kind) { mutableStateOf<List<ProfileWorkRowItem>>(emptyList()) }
    var artOffset by remember(uid, kind) { mutableIntStateOf(0) }
    var novelOffset by remember(uid, kind) { mutableIntStateOf(0) }
    var artEnded by remember(uid, kind) { mutableStateOf(false) }
    var novelEnded by remember(uid, kind) { mutableStateOf(false) }
    var loading by remember(uid, kind) { mutableStateOf(true) }
    var loadingMore by remember(uid, kind) { mutableStateOf(false) }
    var endReached by remember(uid, kind) { mutableStateOf(false) }
    var error by remember(uid, kind) { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(uid, kind, reloadKey) {
        loading = true
        error = null
        endReached = false
        artOffset = 0
        novelOffset = 0
        artEnded = false
        novelEnded = false
        runCatching {
            if (kind == "mypixiv") {
                api.userMyPixiv(uid, offset = 0, limit = PAGE_SIZE) to emptyList()
            } else {
                coroutineScope {
                    val artDeferred = async { runCatching { api.userWorksPage(uid, offset = 0, limit = PAGE_SIZE) }.getOrDefault(emptyList()) }
                    val novelDeferred = async { runCatching { api.userNovelWorksPage(uid, offset = 0, limit = PAGE_SIZE) }.getOrDefault(emptyList()) }
                    val art = artDeferred.await()
                    val novel = novelDeferred.await()
                    artOffset = art.size
                    novelOffset = novel.size
                    artEnded = art.size < PAGE_SIZE
                    novelEnded = novel.size < PAGE_SIZE
                    val mapped = art.map {
                        ProfileWorkRowItem(
                            id = it.id,
                            kind = HistoryEntry.KIND_ILLUST,
                            illustType = it.illustType,
                            title = it.title,
                            thumbUrl = it.thumbUrl,
                            author = it.userName,
                        )
                    } + novel.map {
                        ProfileWorkRowItem(
                            id = it.id,
                            kind = HistoryEntry.KIND_NOVEL,
                            illustType = -1,
                            title = it.title,
                            thumbUrl = it.thumbUrl,
                            author = it.userName,
                        )
                    }
                    emptyList<UserSearchItem>() to mapped
                }
            }
        }.onSuccess { (u, w) ->
            users = u
            works = w
            endReached = if (kind == "works") (artEnded && novelEnded) else u.size < PAGE_SIZE
        }.onFailure { e ->
            error = formatUiError(e, resources)
        }
        loading = false
    }

    suspend fun loadMore() {
        if (loading || loadingMore || endReached) return
        loadingMore = true
        if (kind == "works") {
            runCatching {
                coroutineScope {
                    val artDeferred = if (!artEnded) {
                        async { runCatching { api.userWorksPage(uid, offset = artOffset, limit = PAGE_SIZE) }.getOrDefault(emptyList()) }
                    } else null
                    val novelDeferred = if (!novelEnded) {
                        async { runCatching { api.userNovelWorksPage(uid, offset = novelOffset, limit = PAGE_SIZE) }.getOrDefault(emptyList()) }
                    } else null
                    artDeferred?.await().orEmpty() to novelDeferred?.await().orEmpty()
                }
            }.onSuccess { (art, novel) ->
                if (!artEnded) {
                    artOffset += art.size
                    if (art.size < PAGE_SIZE) artEnded = true
                }
                if (!novelEnded) {
                    novelOffset += novel.size
                    if (novel.size < PAGE_SIZE) novelEnded = true
                }
                val known = works.mapTo(HashSet()) { "${it.kind}-${it.id}" }
                val fresh = (
                    art.map {
                        ProfileWorkRowItem(
                            id = it.id,
                            kind = HistoryEntry.KIND_ILLUST,
                            illustType = it.illustType,
                            title = it.title,
                            thumbUrl = it.thumbUrl,
                            author = it.userName,
                        )
                    } + novel.map {
                        ProfileWorkRowItem(
                            id = it.id,
                            kind = HistoryEntry.KIND_NOVEL,
                            illustType = -1,
                            title = it.title,
                            thumbUrl = it.thumbUrl,
                            author = it.userName,
                        )
                    }
                ).filter { "${it.kind}-${it.id}" !in known }
                works = works + fresh
                if ((artEnded && novelEnded) || fresh.isEmpty()) endReached = true
            }
        } else {
            runCatching {
                api.userMyPixiv(uid, offset = users.size, limit = PAGE_SIZE)
            }.onSuccess { more ->
                val known = users.mapTo(HashSet()) { it.userId }
                val fresh = more.filter { it.userId !in known }
                users = users + fresh
                if (more.size < PAGE_SIZE || fresh.isEmpty()) endReached = true
            }
        }
        loadingMore = false
    }

    var loadMoreTrigger by remember(uid, kind) { mutableIntStateOf(0) }
    LaunchedEffect(loadMoreTrigger) {
        if (loadMoreTrigger > 0) loadMore()
    }

    val errorBackdrop = rememberCouiBackdrop()
    Box(
        Modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(errorBackdrop)
                .background(colors.background),
        )
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(backdrop)
                .background(colors.background),
        ) {
            when {
                loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.search_loading),
                            kind = CouiTextKind.ItemSummary,
                            color = colors.summary,
                        )
                    }
                }

                error != null -> {
                    RetryErrorState(
                        error = error,
                        onRetry = { reloadKey++ },
                        backdrop = errorBackdrop,
                    )
                }

                (kind == "works" && works.isEmpty()) || (kind != "works" && users.isEmpty()) -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.profile_list_empty),
                            kind = CouiTextKind.ItemSummary,
                            color = colors.summary,
                        )
                    }
                }

                kind == "works" -> {
                    LazyColumn(
                        Modifier
                            .fillMaxSize()
                            .overscroll(overscroll),
                        contentPadding = PaddingValues(top = listTopPadding, bottom = navBottom + 24.dp),
                    ) {
                        items(works, key = { "${it.kind}-${it.id}" }) { item ->
                            CenteredReadableBox {
                                WorkRow(
                                    isNovel = item.kind == HistoryEntry.KIND_NOVEL,
                                    thumbUrl = item.thumbUrl,
                                    title = item.title,
                                    author = item.author,
                                    meta = workMeta(item.kind, item.illustType, item.id),
                                    onClick = {
                                        val routeKind = when {
                                            item.kind == HistoryEntry.KIND_NOVEL -> "novel"
                                            item.illustType == 1 -> "manga"
                                            else -> "illust"
                                        }
                                        onOpenWork(routeKind, item.id)
                                    },
                                )
                            }
                        }
                        item(key = "works-footer") {
                            LaunchedEffect(works.size, endReached) {
                                if (!endReached) loadMoreTrigger++
                            }
                            ProfileFooter(loadingMore = loadingMore, endReached = endReached)
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        Modifier
                            .fillMaxSize()
                            .overscroll(overscroll),
                        contentPadding = PaddingValues(top = listTopPadding, bottom = navBottom + 24.dp),
                    ) {
                        items(users, key = { it.userId }) { user ->
                            CenteredReadableBox {
                                WorkRow(
                                    thumbUrl = user.avatarUrl,
                                    title = user.userName.ifBlank { user.userId },
                                    author = "",
                                    meta = workMeta(HistoryEntry.KIND_AUTHOR, 0, user.userId),
                                    onClick = { onOpenAuthor(user.userId) },
                                )
                            }
                        }
                        item(key = "footer") {
                            LaunchedEffect(users.size, endReached) {
                                if (!endReached) loadMoreTrigger++
                            }
                            ProfileFooter(loadingMore = loadingMore, endReached = endReached)
                        }
                    }
                }
            }
        }

        SecondaryTopBar(
            title = stringResource(titleRes),
            backdrop = backdrop,
            onBack = onBack,
        )
    }
}

@Composable
private fun FollowingProfileListScreen(
    engagement: EngagementRepository,
    uid: String,
    api: PixivApi,
    settings: SettingsStore,
    onBack: () -> Unit,
    onOpenAuthor: (String) -> Unit,
    onOpenWork: (kind: String, id: String) -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val settingsState by settings.state.collectAsState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    val backdrop = rememberCouiBackdrop()
    val staticBackdrop = rememberCouiBackdrop()
    val isLandscapeSplit = rememberIsLandscapeSplit()
    val canSwitchVisibility = settingsState.session?.userId == uid
    val pageCount = if (canSwitchVisibility) 2 else 1

    var savedVisibility by rememberSaveable { mutableIntStateOf(0) }
    val visibilityPager = rememberPagerState(
        initialPage = if (canSwitchVisibility) savedVisibility.coerceIn(0, 1) else 0,
        pageCount = { pageCount },
    )
    val activeVisibility by remember {
        derivedStateOf { if (canSwitchVisibility) visibilityPager.currentPage else 0 }
    }
    LaunchedEffect(visibilityPager) {
        snapshotFlow { visibilityPager.settledPage }
            .distinctUntilChanged()
            .collect { savedVisibility = it }
    }

    var publicFeed by remember(uid) { mutableStateOf(FollowingTabState()) }
    var privateFeed by remember(uid) { mutableStateOf(FollowingTabState()) }
    var menuExpanded by remember { mutableStateOf(false) }
    val swipeController = remember { SwipeRevealState() }
    val listStates = List(pageCount) { index ->
        rememberSaveable(uid, index, saver = LazyListState.Saver) { LazyListState() }
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val effectDark = isDarkBackdrop(colors.background)

    LaunchedEffect(activeVisibility) {
        swipeController.close()
    }

    suspend fun fetchInitial(privateOnly: Boolean, force: Boolean) {
        val current = if (privateOnly) privateFeed else publicFeed
        if (!force && (current.items != null || current.loading || current.error != null)) return
        if (privateOnly) privateFeed = current.copy(loading = true, error = null)
        else publicFeed = current.copy(loading = true, error = null)

        runCatching {
            api.userFollowing(uid, offset = 0, limit = PAGE_SIZE, privateOnly = privateOnly)
        }.onSuccess { loaded ->
            engagement.syncFollowingPage(uid, loaded.map { it.userId }, privateOnly)
            val updated = FollowingTabState(
                items = loaded.distinctBy { it.userId },
                loading = false,
                loadingMore = false,
                endReached = loaded.size < PAGE_SIZE,
                error = null,
            )
            if (privateOnly) privateFeed = updated else publicFeed = updated
        }.onFailure { err ->
            if (err is CancellationException) throw err
            val errored = current.copy(
                loading = false,
                error = err.message ?: resources.getString(R.string.error_load_failed),
            )
            if (privateOnly) privateFeed = errored else publicFeed = errored
        }
    }

    suspend fun loadMore(privateOnly: Boolean) {
        val current = if (privateOnly) privateFeed else publicFeed
        val currentItems = current.items ?: return
        if (current.loading || current.loadingMore || current.endReached) return
        if (privateOnly) privateFeed = current.copy(loadingMore = true)
        else publicFeed = current.copy(loadingMore = true)

        runCatching {
            api.userFollowing(uid, offset = currentItems.size, limit = PAGE_SIZE, privateOnly = privateOnly)
        }.onSuccess { more ->
            engagement.syncFollowingPage(uid, more.map { it.userId }, privateOnly)
            val known = currentItems.mapTo(HashSet()) { it.userId }
            val fresh = more.filter { it.userId !in known }
            val updated = current.copy(
                items = currentItems + fresh,
                loadingMore = false,
                endReached = more.size < PAGE_SIZE || fresh.isEmpty(),
            )
            if (privateOnly) privateFeed = updated else publicFeed = updated
        }.onFailure { err ->
            if (err is CancellationException) throw err
            val updated = current.copy(loadingMore = false, endReached = true)
            if (privateOnly) privateFeed = updated else publicFeed = updated
        }
    }

    LaunchedEffect(uid, activeVisibility) {
        val privateOnly = canSwitchVisibility && activeVisibility == 1
        fetchInitial(privateOnly = privateOnly, force = false)
    }

    fun toggleFollowVisibility(user: UserSearchItem, fromPrivate: Boolean) {
        if (!canSwitchVisibility) return
        val makePrivate = !fromPrivate
        val sourceState = if (fromPrivate) privateFeed else publicFeed
        val sourceList = sourceState.items ?: return
        val sourceIndex = sourceList.indexOfFirst { it.userId == user.userId }
        if (sourceIndex < 0) return

        val remainingSource = sourceList.filterNot { it.userId == user.userId }
        if (fromPrivate) privateFeed = sourceState.copy(items = remainingSource)
        else publicFeed = sourceState.copy(items = remainingSource)

        val targetState = if (makePrivate) privateFeed else publicFeed
        val targetItems = targetState.items
        val prependedToTarget = targetItems != null && targetItems.none { it.userId == user.userId }
        if (prependedToTarget) {
            val nextTarget = listOf(user) + targetItems.orEmpty()
            if (makePrivate) privateFeed = targetState.copy(items = nextTarget)
            else publicFeed = targetState.copy(items = nextTarget)
        }

        scope.launch {
            val ok = runCatching {
                api.setFollowVisibility(user.userId, makePrivate = makePrivate)
            }.getOrDefault(false)
            if (ok) {
                engagement.syncFollowingPage(uid, listOf(user.userId), makePrivate)
                Toast.makeText(
                    context,
                    resources.getString(
                        if (makePrivate) R.string.following_moved_private else R.string.following_moved_public,
                    ),
                    Toast.LENGTH_SHORT,
                ).show()
            } else {
                val latestSource = if (fromPrivate) privateFeed else publicFeed
                val curItems = latestSource.items.orEmpty()
                if (curItems.none { it.userId == user.userId }) {
                    val restored = curItems.toMutableList().apply {
                        add(sourceIndex.coerceIn(0, size), user)
                    }
                    if (fromPrivate) privateFeed = latestSource.copy(items = restored)
                    else publicFeed = latestSource.copy(items = restored)
                }
                if (prependedToTarget) {
                    val latestTarget = if (makePrivate) privateFeed else publicFeed
                    val reverted = latestTarget.items?.filterNot { it.userId == user.userId }
                    if (makePrivate) privateFeed = latestTarget.copy(items = reverted)
                    else publicFeed = latestTarget.copy(items = reverted)
                }
                Toast.makeText(context, resources.getString(R.string.action_failed), Toast.LENGTH_SHORT).show()
            }
        }
    }

    var scrollTopActive by remember(uid) { mutableStateOf(false) }
    var autoScrollingToTop by remember(uid) { mutableStateOf(false) }
    val activeFirstItem by remember(activeVisibility, listStates) {
        derivedStateOf { listStates[activeVisibility].firstVisibleItemIndex }
    }
    LaunchedEffect(activeVisibility, activeFirstItem, autoScrollingToTop) {
        if (autoScrollingToTop) {
            scrollTopActive = false
            if (activeFirstItem <= 1) autoScrollingToTop = false
        } else if (!scrollTopActive && activeFirstItem >= 6) {
            scrollTopActive = true
        } else if (scrollTopActive && activeFirstItem <= 2) {
            scrollTopActive = false
        }
    }

    fun scrollFollowingToTop(targetPage: Int = activeVisibility) {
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

    val visibilityLabels = listOf(
        stringResource(R.string.following_visibility_public),
        stringResource(R.string.following_visibility_private),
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
                state = visibilityPager,
                beyondViewportPageCount = 1,
                userScrollEnabled = canSwitchVisibility,
                modifier = Modifier.fillMaxSize(),
            ) { selectedPage ->
                val isPrivate = canSwitchVisibility && selectedPage == 1
                val tabState = if (isPrivate) privateFeed else publicFeed
                FollowingTabPage(
                    tabState = tabState,
                    listState = listStates[selectedPage],
                    isPrivate = isPrivate,
                    canSwitchVisibility = canSwitchVisibility,
                    showAuthorWorks = settingsState.showFollowingAuthorWorks,
                    contentFilter = settingsState.contentFilter,
                    listQuality = settingsState.listQuality,
                    topPadding = statusTop + 56.dp + 8.dp,
                    bottomPadding = navBottom + if (!isLandscapeSplit && canSwitchVisibility) 88.dp else 24.dp,
                    staticBackdrop = staticBackdrop,
                    swipeController = swipeController,
                    onOpenAuthor = onOpenAuthor,
                    onOpenWork = onOpenWork,
                    onToggleVisibility = { user -> toggleFollowVisibility(user, fromPrivate = isPrivate) },
                    onLoadMore = { scope.launch { loadMore(privateOnly = isPrivate) } },
                    onRetry = { scope.launch { fetchInitial(privateOnly = isPrivate, force = true) } },
                )
            }
        }

        if (!isLandscapeSplit && canSwitchVisibility) {
            val navItems = listOf(
                CouiNavigationItem(
                    title = stringResource(R.string.following_visibility_public),
                    icon = CouiIcons.Filled.UserCircle,
                    selectedIcon = CouiIcons.Filled.UserCircle,
                ),
                CouiNavigationItem(
                    title = stringResource(R.string.following_visibility_private),
                    icon = CouiIcons.Filled.Lock,
                    selectedIcon = CouiIcons.Filled.Lock,
                ),
            )
            TabActionBar(
                backdrop = backdrop,
                items = navItems,
                selectedIndex = activeVisibility,
                onSelection = { target ->
                    scope.launch { visibilityPager.animateScrollToPage(target) }
                },
                onDoubleTap = { target -> scrollFollowingToTop(target) },
                primaryVisible = settingsState.bottomBarScrollToTop && scrollTopActive && !autoScrollingToTop,
                primaryDescription = stringResource(R.string.action_scroll_to_top),
                onPrimaryClick = { scrollFollowingToTop(activeVisibility) },
                primaryOnLeft = settingsState.leftHanded,
                dark = effectDark,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        val landscapeSwitcher: (@Composable () -> Unit)? = if (isLandscapeSplit && canSwitchVisibility) {
            {
                FloatingSegmentedControl(
                    labels = visibilityLabels,
                    selectedIndex = activeVisibility,
                    onSelected = { target ->
                        scope.launch { visibilityPager.animateScrollToPage(target) }
                    },
                    backdrop = backdrop,
                    dark = dark,
                )
            }
        } else {
            null
        }

        val switcherAtStart = if (androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl) {
            !settingsState.leftHanded
        } else {
            settingsState.leftHanded
        }
        SecondaryTopBar(
            title = stringResource(R.string.profile_following),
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
                    Spacer(Modifier.width(8.dp))
                }
                val menuBounds = rememberTopBarMenuBounds(offsetY = 8.dp)
                Box(menuBounds.anchorModifier) {
                    CircleTopBarButton(
                        icon = CouiIcons.Filled.More,
                        contentDescription = stringResource(R.string.action_more),
                        onClick = { menuExpanded = true },
                        backdrop = backdrop,
                        dark = dark,
                        blurRadius = 20f,
                    )
                    val menuItems = buildList {
                        if (canSwitchVisibility) {
                            add(
                                CouiMenuItem(
                                    value = MENU_VISIBILITY_PUBLIC,
                                    text = stringResource(R.string.following_visibility_public),
                                    selected = activeVisibility == 0,
                                ),
                            )
                            add(
                                CouiMenuItem(
                                    value = MENU_VISIBILITY_PRIVATE,
                                    text = stringResource(R.string.following_visibility_private),
                                    selected = activeVisibility == 1,
                                ),
                            )
                        }
                        add(
                            CouiMenuItem(
                                value = MENU_SHOW_WORKS,
                                text = stringResource(R.string.following_show_author_works),
                                selected = settingsState.showFollowingAuthorWorks,
                                dividerBefore = canSwitchVisibility,
                            ),
                        )
                    }
                    Menu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        showSelectionCheckmark = true,
                        headerTextAlign = TextAlign.Start,
                        modifier = menuBounds.menuModifier(minWidth = 180.dp),
                        offset = DpOffset(0.dp, 8.dp),
                        items = menuItems,
                        onItemClick = touchSelection { item ->
                            menuExpanded = false
                            when (item.value) {
                                MENU_VISIBILITY_PUBLIC -> scope.launch { visibilityPager.animateScrollToPage(0) }
                                MENU_VISIBILITY_PRIVATE -> scope.launch { visibilityPager.animateScrollToPage(1) }
                                MENU_SHOW_WORKS -> settings.setShowFollowingAuthorWorks(!settingsState.showFollowingAuthorWorks)
                            }
                        },
                    )
                }
            },
        )
    }
}

@Composable
private fun FollowingTabPage(
    tabState: FollowingTabState,
    listState: LazyListState,
    isPrivate: Boolean,
    canSwitchVisibility: Boolean,
    showAuthorWorks: Boolean,
    contentFilter: ContentFilter,
    listQuality: ImageQuality,
    topPadding: androidx.compose.ui.unit.Dp,
    bottomPadding: androidx.compose.ui.unit.Dp,
    staticBackdrop: CouiBackdrop,
    swipeController: SwipeRevealState,
    onOpenAuthor: (String) -> Unit,
    onOpenWork: (kind: String, id: String) -> Unit,
    onToggleVisibility: (UserSearchItem) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val overscroll = rememberCouiOverscrollEffect()
    val items = tabState.items

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) swipeController.close()
    }

    when {
        tabState.loading && items == null -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.search_loading),
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                )
            }
        }

        tabState.error != null && items == null -> {
            RetryErrorState(
                error = tabState.error,
                onRetry = onRetry,
                backdrop = staticBackdrop,
            )
        }

        items != null && items.isEmpty() -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(
                        if (isPrivate) R.string.following_private_empty else R.string.profile_list_empty,
                    ),
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                )
            }
        }

        items != null -> {
            val actionColor = if (isPrivate) {
                if (dark) CouiColor.Night.GREEN else CouiColor.Day.GREEN
            } else {
                if (dark) PurplePrivateNight else PurplePrivateDay
            }
            val actionLabel = stringResource(
                if (isPrivate) R.string.following_action_make_public else R.string.following_action_make_private,
            )
            val confirmLabel = stringResource(
                if (isPrivate) R.string.following_action_confirm_public else R.string.following_action_confirm_private,
            )
            val actionIcon = if (isPrivate) LucideThin.Eye else LucideThin.EyeOff

            LazyColumn(
                state = listState,
                overscrollEffect = overscroll,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding),
            ) {
                items(
                    items = items,
                    key = { "${if (isPrivate) "priv" else "pub"}-${it.userId}" },
                ) { user ->
                    CenteredReadableBox(Modifier.animateItem()) {
                        if (canSwitchVisibility) {
                            SwipeRevealActionRow(
                                rowKey = "${if (isPrivate) "priv" else "pub"}-${user.userId}",
                                controller = swipeController,
                                backdrop = staticBackdrop,
                                actionColor = actionColor,
                                actionLabel = actionLabel,
                                confirmActionLabel = confirmLabel,
                                onClick = { onOpenAuthor(user.userId) },
                                onCommit = { onToggleVisibility(user) },
                                actionIcon = { _, _ ->
                                    Image(
                                        imageVector = actionIcon,
                                        contentDescription = null,
                                        colorFilter = ColorFilter.tint(Color.White),
                                        modifier = Modifier.size(24.dp),
                                    )
                                },
                            ) {
                                UserCardBody(
                                    user = user,
                                    contentFilter = contentFilter,
                                    listQuality = listQuality,
                                    showWorks = showAuthorWorks,
                                    onOpenWork = { work ->
                                        val routeKind = when (work.category) {
                                            SearchCategory.NOVEL -> "novel"
                                            SearchCategory.MANGA -> "manga"
                                            else -> "illust"
                                        }
                                        onOpenWork(routeKind, work.id)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                )
                            }
                        } else {
                            UserCard(
                                user = user,
                                onClick = { onOpenAuthor(user.userId) },
                                contentFilter = contentFilter,
                                listQuality = listQuality,
                                showWorks = showAuthorWorks,
                                onOpenWork = { work ->
                                    val routeKind = when (work.category) {
                                        SearchCategory.NOVEL -> "novel"
                                        SearchCategory.MANGA -> "manga"
                                        else -> "illust"
                                    }
                                    onOpenWork(routeKind, work.id)
                                },
                            )
                        }
                    }
                }
                item(key = "footer") {
                    LaunchedEffect(items.size, tabState.endReached) {
                        if (!tabState.endReached) onLoadMore()
                    }
                    ProfileFooter(
                        loadingMore = tabState.loadingMore,
                        endReached = tabState.endReached,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileFooter(loadingMore: Boolean, endReached: Boolean) {
    val colors = CouiPageDefaults.themeColors()
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = when {
                loadingMore -> stringResource(R.string.search_loading)
                endReached -> stringResource(R.string.search_end)
                else -> ""
            },
            kind = CouiTextKind.ItemSummary,
            color = colors.summary,
        )
    }
}

private const val PAGE_SIZE = 24
