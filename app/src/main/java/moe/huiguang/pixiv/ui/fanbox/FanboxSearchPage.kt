/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.fanbox

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.overscroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.Dialog
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.search.CouiSearchBarDefaults
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.FanboxCreator
import moe.huiguang.pixiv.data.model.FanboxLinkTarget
import moe.huiguang.pixiv.data.model.FanboxPostSummary
import moe.huiguang.pixiv.data.model.FanboxTagSuggestion
import moe.huiguang.pixiv.data.model.parseFanboxUrl
import moe.huiguang.pixiv.data.net.FanboxApi
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.CenteredReadableBox
import moe.huiguang.pixiv.design.rememberAdaptiveDialogPlacement
import moe.huiguang.pixiv.design.components.ArcLoadingSpinner
import moe.huiguang.pixiv.design.components.GlowChip
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.controlSource
import moe.huiguang.pixiv.design.components.formatUiError
import moe.huiguang.pixiv.design.components.isDarkBackdrop
import moe.huiguang.pixiv.design.components.rememberControlAnchor
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.withMotion
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.ui.author.AuthorAvatar

private val FANBOX_HANDLE_REGEX = Regex("^@?[a-zA-Z0-9_-]+$")
private val FANBOX_POST_ID_REGEX = Regex("^[0-9]+$")

private fun resolveDirectTarget(raw: String): FanboxLinkTarget? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    parseFanboxUrl(trimmed)?.let { return it }
    if (trimmed.startsWith("@") && trimmed.length > 1 && FANBOX_HANDLE_REGEX.matches(trimmed)) {
        return FanboxLinkTarget.Creator(trimmed.removePrefix("@"))
    }
    if (FANBOX_POST_ID_REGEX.matches(trimmed) && trimmed.length >= 4) {
        return FanboxLinkTarget.Post(postId = trimmed)
    }
    return null
}

/**
 * Integrated FANBOX search page hosted as the 4th tab of [FanboxHomeScreen].
 * Supports keywords, official FANBOX URLs, `@handles`/creator IDs, post IDs, and `#tags`.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FanboxSearchPage(
    api: FanboxApi,
    settings: SettingsStore,
    listState: LazyListState,
    staticBackdrop: CouiBackdrop,
    active: Boolean = true,
    topPadding: Dp,
    bottomPadding: Dp,
    onOpenCreator: (creatorId: String) -> Unit,
    onOpenPost: (postId: String) -> Unit,
) {
    val state by settings.state.collectAsState()
    val hideR18 = state.fanboxHideR18
    val history = state.fanboxSearchHistory
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val effectDark = isDarkBackdrop(colors.background)
    val searchColors = CouiSearchBarDefaults.colors(dark)
    val windowBackdrop = rememberCouiWindowBackdrop()
    val overscroll = rememberCouiOverscrollEffect()
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    var draft by rememberSaveable { mutableStateOf("") }
    var submittedQuery by rememberSaveable { mutableStateOf("") }
    var scopeTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Keyword (creators), 1 = Tag (posts)
    var historyExpanded by rememberSaveable { mutableStateOf(false) }
    var pendingDeleteHistory by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmClearHistory by rememberSaveable { mutableStateOf(false) }
    if (scopeTab !in 0..1) scopeTab = 0

    fun clearSearchInput() {
        draft = ""
        submittedQuery = ""
        keyboard?.hide()
        focusManager.clearFocus()
    }

    var tagSuggestions by remember { mutableStateOf<List<FanboxTagSuggestion>>(emptyList()) }
    var creators by remember { mutableStateOf<List<FanboxCreator>>(emptyList()) }
    var creatorNextPage by remember { mutableStateOf<Int?>(null) }
    var taggedPosts by remember { mutableStateOf<List<FanboxPostSummary>>(emptyList()) }
    var taggedNextUrl by remember { mutableStateOf<String?>(null) }

    var loading by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    BackHandler(enabled = active && (draft.isNotEmpty() || submittedQuery.isNotEmpty())) {
        clearSearchInput()
        creators = emptyList()
        creatorNextPage = null
        taggedPosts = emptyList()
        taggedNextUrl = null
        error = null
    }

    val directTarget = remember(draft) { resolveDirectTarget(draft) }
    val showSuggestions = draft.trim().isNotEmpty() && draft.trim() != submittedQuery && !draft.trim().startsWith("http")

    // Debounced live tag suggestions.
    LaunchedEffect(draft) {
        val clean = draft.trim().removePrefix("#").removePrefix("@")
        if (clean.length < 2 || draft.trim().startsWith("http")) {
            tagSuggestions = emptyList()
            return@LaunchedEffect
        }
        delay(280)
        tagSuggestions = runCatching { api.searchTags(clean).take(8) }
            .onFailure { if (it is CancellationException) throw it }
            .getOrElse { emptyList() }
    }

    fun executeSearch(rawQuery: String, preferredTab: Int = scopeTab) {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return
        draft = trimmed
        keyboard?.hide()
        focusManager.clearFocus()
        settings.addFanboxSearchHistory(trimmed)

        val direct = resolveDirectTarget(trimmed)
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            if (direct is FanboxLinkTarget.Creator) {
                onOpenCreator(direct.creatorId)
                return
            } else if (direct is FanboxLinkTarget.Post) {
                onOpenPost(direct.postId)
                return
            }
        }

        val effectiveTab = if (trimmed.startsWith("#")) 1 else preferredTab.coerceIn(0, 1)
        scopeTab = effectiveTab
        submittedQuery = trimmed
        val clean = trimmed.removePrefix("#").removePrefix("@")
        loading = true
        error = null
        creators = emptyList()
        creatorNextPage = null
        taggedPosts = emptyList()
        taggedNextUrl = null

        scope.launch {
            try {
                if (effectiveTab == 1) {
                    val page = api.taggedPosts(clean, limit = 12)
                    taggedPosts = page.items
                    taggedNextUrl = page.nextUrl
                } else {
                    coroutineScope {
                        val searchDeferred = async { api.searchCreatorsPage(clean, page = 0) }
                        val exactDeferred = if (FANBOX_HANDLE_REGEX.matches(clean)) {
                            async {
                                runCatching { api.creator(clean) }
                                    .onFailure { if (it is CancellationException) throw it }
                                    .getOrNull()
                            }
                        } else {
                            null
                        }
                        val page = searchDeferred.await()
                        val exact = exactDeferred?.await()
                        val merged = buildList {
                            if (exact != null && exact.creatorId.isNotEmpty()) add(exact)
                            addAll(page.items)
                        }.distinctBy { it.creatorId }
                        creators = if (hideR18) merged.filterNot { it.hasAdultContent } else merged
                        creatorNextPage = page.nextPage
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (err: Throwable) {
                error = formatUiError(err, resources, R.string.fanbox_error_load_failed)
            } finally {
                loading = false
            }
        }
    }

    fun loadMore() {
        if (loadingMore || loading || submittedQuery.isBlank()) return
        val clean = submittedQuery.trim().removePrefix("#").removePrefix("@")
        if (scopeTab == 0 && creatorNextPage != null) {
            val nextPage = creatorNextPage ?: return
            loadingMore = true
            scope.launch {
                try {
                    val page = api.searchCreatorsPage(clean, page = nextPage)
                    val filtered = if (hideR18) page.items.filterNot { it.hasAdultContent } else page.items
                    val existing = creators.mapTo(HashSet()) { it.creatorId }
                    creators = creators + filtered.filter { it.creatorId !in existing }
                    creatorNextPage = page.nextPage
                } catch (c: CancellationException) {
                    throw c
                } catch (_: Throwable) {
                    creatorNextPage = null
                } finally {
                    loadingMore = false
                }
            }
        } else if (scopeTab == 1 && taggedNextUrl != null) {
            val url = taggedNextUrl ?: return
            loadingMore = true
            scope.launch {
                try {
                    val page = api.taggedPosts(clean, nextUrl = url)
                    taggedPosts = (taggedPosts + page.items).distinctBy { it.id }
                    taggedNextUrl = page.nextUrl
                } catch (c: CancellationException) {
                    throw c
                } catch (_: Throwable) {
                    taggedNextUrl = null
                } finally {
                    loadingMore = false
                }
            }
        }
    }

    LaunchedEffect(listState, scopeTab, taggedNextUrl, creatorNextPage, loadingMore, loading) {
        snapshotFlow {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - 3
        }.distinctUntilChanged().filter { it }.collect {
            loadMore()
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .overscroll(overscroll),
        contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding),
    ) {
        // Docked COUI Search Bar
        item(key = "search_bar") {
            CenteredReadableBox {
                val borderColor = if (dark) Color(0x1EFFFFFF) else Color(0x10000000)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .height(CouiSearchBarDefaults.surfaceHeight)
                        .clip(CouiCapsuleShape)
                        .background(searchColors.fallbackBackground, CouiCapsuleShape)
                        .border(0.5.dp, borderColor, CouiCapsuleShape)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = LucideThin.Search,
                        contentDescription = null,
                        tint = colors.summary,
                        modifier = Modifier.size(18.dp),
                    )
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (draft.isEmpty()) {
                            BasicText(
                                text = stringResource(R.string.fanbox_search_placeholder),
                                style = TextStyle(
                                    color = colors.summary,
                                    fontSize = 14.5.sp,
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = colors.title,
                                fontSize = 14.5.sp,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                            cursorBrush = SolidColor(colors.accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { executeSearch(draft) }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (draft.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .softClickable(dark = dark, shape = CircleShape) {
                                    draft = ""
                                    submittedQuery = ""
                                    creators = emptyList()
                                    taggedPosts = emptyList()
                                    taggedNextUrl = null
                                    error = null
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = CouiIcons.Outlined.Close,
                                contentDescription = stringResource(R.string.action_clear),
                                tint = colors.summary,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }
            }
        }

        // Unified mode chips matching main SearchTab (Keyword / Tag)
        item(key = "scope_selector") {
            CenteredReadableBox {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GlowChip(
                        text = stringResource(R.string.fanbox_search_mode_keyword),
                        onClick = {
                            scopeTab = 0
                            if (submittedQuery.isNotBlank()) {
                                executeSearch(submittedQuery, preferredTab = 0)
                            }
                        },
                        selected = scopeTab == 0,
                        backdrop = staticBackdrop,
                        dark = effectDark,
                    )
                    GlowChip(
                        text = stringResource(R.string.search_mode_tag),
                        onClick = {
                            scopeTab = 1
                            if (submittedQuery.isNotBlank()) {
                                executeSearch(submittedQuery, preferredTab = 1)
                            }
                        },
                        selected = scopeTab == 1,
                        backdrop = staticBackdrop,
                        dark = effectDark,
                    )
                }
            }
        }

        // Direct jump card for URLs, @handles, or post IDs
        if (directTarget != null) {
            item(key = "direct_jump") {
                CenteredReadableBox {
                    val directAnchor = rememberControlAnchor("fanbox_direct_${draft.trim()}", 16.dp)
                    val label = when (directTarget) {
                        is FanboxLinkTarget.Creator -> stringResource(
                            R.string.fanbox_search_direct_creator,
                            directTarget.creatorId,
                        )
                        is FanboxLinkTarget.Post -> stringResource(
                            R.string.fanbox_search_direct_post,
                            directTarget.postId,
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .clip(FanboxMediaShape)
                            .background(fanboxGoldContainerColor(dark), FanboxMediaShape)
                            .controlSource(directAnchor, fanboxGoldContainerColor(dark))
                            .softClickable(dark = dark, shape = FanboxMediaShape) {
                                settings.addFanboxSearchHistory(draft.trim())
                                directAnchor.withMotion {
                                    when (directTarget) {
                                        is FanboxLinkTarget.Creator -> onOpenCreator(directTarget.creatorId)
                                        is FanboxLinkTarget.Post -> onOpenPost(directTarget.postId)
                                    }
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = LucideThin.ExternalLink,
                            contentDescription = null,
                            tint = fanboxGoldTextColor(dark),
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = label,
                            kind = CouiTextKind.ItemTitle,
                            color = fanboxGoldTextColor(dark),
                            modifier = Modifier.weight(1f),
                        )
                        NextChevron()
                    }
                }
            }
        }

        // Live tag suggestions while typing
        if (showSuggestions && tagSuggestions.isNotEmpty()) {
            item(key = "tag_suggestions") {
                CenteredReadableBox {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.fanbox_search_tag_suggestions),
                            kind = CouiTextKind.GroupTitle,
                            color = colors.summary,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            tagSuggestions.forEach { tag ->
                                Box(
                                    modifier = Modifier
                                        .clip(FanboxCompactTagShape)
                                        .background(colors.card, FanboxCompactTagShape)
                                        .border(
                                            0.5.dp,
                                            if (dark) Color(0x18FFFFFF) else Color(0x10000000),
                                            FanboxCompactTagShape,
                                        )
                                        .softClickable(dark = dark, shape = FanboxCompactTagShape) {
                                            executeSearch("#${tag.value}", preferredTab = 1)
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                ) {
                                    BasicText(
                                        text = if (tag.count > 0) "#${tag.value} · ${tag.count}" else "#${tag.value}",
                                        style = TextStyle(
                                            color = colors.title,
                                            fontSize = 12.5.sp,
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

        // History chips when idle (reuses Pixiv SearchTab GlowChip capsules with expand/collapse & long-press delete)
        if (submittedQuery.isBlank() && !loading && history.isNotEmpty()) {
            item(key = "history") {
                val collapsedLimit = 12
                val hiddenCount = (history.size - collapsedLimit).coerceAtLeast(0)
                val canCollapse = hiddenCount > 0
                val displayedHistory = if (canCollapse && !historyExpanded) history.take(collapsedLimit) else history
                CenteredReadableBox {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(R.string.fanbox_search_history),
                                kind = CouiTextKind.GroupTitle,
                                color = colors.summary,
                            )
                            BasicText(
                                text = stringResource(R.string.action_clear),
                                style = TextStyle(color = colors.accent, fontSize = 12.5.sp),
                                modifier = Modifier
                                    .clip(CouiCapsuleShape)
                                    .softClickable(dark = dark, shape = CouiCapsuleShape) {
                                        confirmClearHistory = true
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateContentSize(spring(dampingRatio = 0.88f, stiffness = 460f)),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            displayedHistory.forEach { item ->
                                GlowChip(
                                    text = item,
                                    onClick = { executeSearch(item) },
                                    onLongClick = { pendingDeleteHistory = item },
                                    backdrop = staticBackdrop,
                                    dark = effectDark,
                                    chipTabShadow = true,
                                )
                            }
                            if (canCollapse) {
                                GlowChip(
                                    text = if (historyExpanded) {
                                        stringResource(R.string.search_history_collapse)
                                    } else {
                                        stringResource(R.string.search_history_expand, hiddenCount)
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
        }

        // Loading / Error / Results
        when {
            loading -> {
                item(key = "loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        ArcLoadingSpinner(
                            color = fanboxGoldTextColor(dark),
                            size = 26.dp,
                            strokeWidth = 2.4.dp,
                        )
                    }
                }
            }
            error != null -> {
                item(key = "error") {
                    CenteredReadableBox {
                        FanboxEmptyCard(
                            message = error ?: stringResource(R.string.fanbox_error_load_failed),
                        )
                    }
                }
            }
            submittedQuery.isNotBlank() && creators.isEmpty() && taggedPosts.isEmpty() -> {
                item(key = "empty") {
                    CenteredReadableBox {
                        FanboxEmptyCard(
                            message = stringResource(R.string.fanbox_search_empty),
                        )
                    }
                }
            }
            else -> {
                if (creators.isNotEmpty() && scopeTab == 0) {
                    item(key = "creators_title") {
                        CenteredReadableBox {
                            Text(
                                text = stringResource(R.string.fanbox_search_mode_keyword),
                                kind = CouiTextKind.GroupTitle,
                                color = colors.summary,
                                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 6.dp),
                            )
                        }
                    }
                    items(
                        items = creators,
                        key = { "search_creator_${it.creatorId}" },
                    ) { creator ->
                        CenteredReadableBox {
                            FanboxSearchCreatorRow(
                                creator = creator,
                                onClick = { onOpenCreator(creator.creatorId) },
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
                if (taggedPosts.isNotEmpty() && scopeTab == 1) {
                    item(key = "posts_title") {
                        CenteredReadableBox {
                            Text(
                                text = stringResource(R.string.fanbox_search_scope_tags),
                                kind = CouiTextKind.GroupTitle,
                                color = colors.summary,
                                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 6.dp),
                            )
                        }
                    }
                    items(
                        items = taggedPosts,
                        key = { "search_post_${it.id}" },
                    ) { post ->
                        CenteredReadableBox {
                            FanboxPostCard(
                                post = post,
                                showCreator = true,
                                onClick = { onOpenPost(post.id) },
                                onCreatorClick = {
                                    if (post.creatorId.isNotBlank()) onOpenCreator(post.creatorId)
                                },
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                            )
                        }
                    }
                }
                if (loadingMore) {
                    item(key = "loading_more") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            ArcLoadingSpinner(
                                color = fanboxGoldTextColor(dark),
                                size = 22.dp,
                                strokeWidth = 2.dp,
                            )
                        }
                    }
                }
            }
        }
    }

    val dialogMaterial = if (CouiDialogDefaults.isMaterialSupported() && windowBackdrop != null) {
        CouiDialogDefaults.material(dark)
    } else {
        null
    }
    val destructiveColors = CouiDialogDefaults.primaryActionColors(CouiDialogDefaults.colors(dark).destructive)

    Dialog(
        visible = pendingDeleteHistory != null,
        onDismissRequest = { pendingDeleteHistory = null },
        title = stringResource(R.string.search_delete_term_title),
        message = stringResource(R.string.search_delete_term_message, pendingDeleteHistory.orEmpty()),
        placement = rememberAdaptiveDialogPlacement(),
        material = dialogMaterial,
        backdrop = windowBackdrop,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.comments_delete),
            style = CouiDialogActionStyle.Primary,
            colors = destructiveColors,
            onClick = {
                pendingDeleteHistory?.let(settings::removeFanboxSearchHistory)
                pendingDeleteHistory = null
            },
        ),
        dismissAction = CouiDialogAction(
            text = stringResource(R.string.action_cancel),
            onClick = { pendingDeleteHistory = null },
        ),
    )

    Dialog(
        visible = confirmClearHistory,
        onDismissRequest = { confirmClearHistory = false },
        title = stringResource(R.string.search_clear_term_history),
        message = stringResource(R.string.search_clear_term_history_message),
        placement = rememberAdaptiveDialogPlacement(),
        material = dialogMaterial,
        backdrop = windowBackdrop,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.action_clear),
            style = CouiDialogActionStyle.Primary,
            colors = destructiveColors,
            onClick = {
                settings.clearFanboxSearchHistory()
                confirmClearHistory = false
            },
        ),
        dismissAction = CouiDialogAction(
            text = stringResource(R.string.action_cancel),
            onClick = { confirmClearHistory = false },
        ),
    )
}

@Composable
private fun FanboxSearchCreatorRow(
    creator: FanboxCreator,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val borderColor = if (dark) Color(0x16FFFFFF) else Color(0x0E000000)
    val anchor = rememberControlAnchor("fanbox_search_creator_${creator.creatorId}", 16.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(FanboxMediaShape)
            .background(colors.card, FanboxMediaShape)
            .border(0.5.dp, borderColor, FanboxMediaShape)
            .controlSource(anchor, colors.card)
            .softClickable(dark = dark, shape = FanboxMediaShape) { anchor.withMotion(onClick) }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AuthorAvatar(
            avatarUrl = creator.avatarUrl,
            size = 44.dp,
            ringWidth = 0.dp,
            ringColor = Color.Transparent,
            placeholderColor = colors.divider,
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = creator.name.ifBlank { "@${creator.creatorId}" },
                    kind = CouiTextKind.ItemTitle,
                    color = colors.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (creator.hasAdultContent) {
                    FanboxCompactTagPill(
                        text = stringResource(R.string.fanbox_creator_r18_badge),
                        backgroundColor = fanboxRedContainerColor(dark),
                        contentColor = fanboxRedTextColor(dark),
                    )
                }
            }
            Text(
                text = "@${creator.creatorId}",
                kind = CouiTextKind.ItemSummary,
                color = colors.summary,
                maxLines = 1,
            )
        }
        NextChevron()
    }
}
