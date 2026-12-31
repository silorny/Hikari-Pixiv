/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.fanbox

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.overscroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.segmentbutton.SegmentedControl
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.text.rememberCouiTextStyle
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.TopAppBarSurface
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.FanboxCreator
import moe.huiguang.pixiv.data.model.FanboxCurrency
import moe.huiguang.pixiv.data.model.FanboxExchangeRates
import moe.huiguang.pixiv.data.model.FanboxPlan
import moe.huiguang.pixiv.data.model.FanboxPostSummary
import moe.huiguang.pixiv.data.model.HistoryEntry
import moe.huiguang.pixiv.data.net.FanboxApi
import moe.huiguang.pixiv.data.net.FanboxExchangeRateClient
import moe.huiguang.pixiv.data.net.FanboxHttpException
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.net.TranslationScope
import moe.huiguang.pixiv.data.net.TranslationService
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.CenteredReadableBox
import moe.huiguang.pixiv.design.components.ArcLoadingSpinner
import moe.huiguang.pixiv.design.components.CircleTopBarButton
import moe.huiguang.pixiv.design.components.FollowChip
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.RetryErrorState
import moe.huiguang.pixiv.design.components.RetryableImage
import moe.huiguang.pixiv.design.components.controlSource
import moe.huiguang.pixiv.design.components.formatUiError
import moe.huiguang.pixiv.design.components.movingHeader
import moe.huiguang.pixiv.design.components.rememberControlAnchor
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.withMotion
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.ui.author.AuthorAvatar
import moe.huiguang.pixiv.ui.author.AuthorLinkChip
import moe.huiguang.pixiv.ui.author.AuthorLinkPlatform
import moe.huiguang.pixiv.ui.author.extractProfileLinks
import moe.huiguang.pixiv.ui.common.ExpandableText
import moe.huiguang.pixiv.ui.common.rememberTopBarMenuBounds
import moe.huiguang.pixiv.ui.common.copyPlainText

/**
 * FANBOX creator profile screen with immersive parallax cover, collapsing top bar,
 * expandable bio, safe external profile link chips, support plans carousel,
 * independent section error states, post filter, and automatic pagination.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FanboxCreatorScreen(
    creatorId: String,
    api: FanboxApi,
    settings: SettingsStore,
    onBack: () -> Unit,
    onOpenPost: (postId: String) -> Unit,
    onOpenAuthor: (userId: String) -> Unit,
    onOpenImagePreview: (urls: List<String>, index: Int) -> Unit,
    onOpenPlan: (creatorId: String, planId: String) -> Unit = { _, _ -> },
    translation: TranslationService? = null,
    pixivApi: PixivApi? = null,
) {
    val settingsState by settings.state.collectAsState()
    val hasSession = settingsState.hasFanboxSession
    val translationConfig = settingsState.translationConfig
    val fxEnabled = settingsState.fanboxCurrencyConvertEnabled
    val fxCurrency = settingsState.fanboxTargetCurrency
    val cachedRates = remember(
        settingsState.fanboxFxRatesJson,
        settingsState.fanboxFxDate,
        settingsState.fanboxFxFetchedAtMs,
        settingsState.fanboxFxSource,
    ) {
        FanboxExchangeRateClient.decodeRatesJson(
            rawJson = settingsState.fanboxFxRatesJson,
            dateLabel = settingsState.fanboxFxDate,
            fetchedAtMs = settingsState.fanboxFxFetchedAtMs,
            source = settingsState.fanboxFxSource,
        )
    }
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val backdrop = rememberCouiBackdrop()
    val staticBackdrop = rememberCouiBackdrop()
    val errorBackdrop = rememberCouiBackdrop()
    val listState = rememberLazyListState()
    val overscroll = rememberCouiOverscrollEffect()
    val context = LocalContext.current
    val resources = LocalResources.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    var creator by remember(creatorId) { mutableStateOf<FanboxCreator?>(null) }
    var plans by remember(creatorId) { mutableStateOf<List<FanboxPlan>>(emptyList()) }
    var plansError by remember(creatorId) { mutableStateOf<String?>(null) }
    var posts by remember(creatorId) { mutableStateOf<List<FanboxPostSummary>>(emptyList()) }
    var postsError by remember(creatorId) { mutableStateOf<String?>(null) }
    var nextUrl by remember(creatorId) { mutableStateOf<String?>(null) }
    var loading by remember(creatorId) { mutableStateOf(true) }
    var error by remember(creatorId) { mutableStateOf<String?>(null) }
    var loadingMore by remember(creatorId) { mutableStateOf(false) }
    var loadMoreError by remember(creatorId) { mutableStateOf<String?>(null) }
    var reloadKey by remember(creatorId) { mutableIntStateOf(0) }
    var plansRetryKey by remember(creatorId) { mutableIntStateOf(0) }
    var postsRetryKey by remember(creatorId) { mutableIntStateOf(0) }
    var postFilter by rememberSaveable(creatorId) { mutableIntStateOf(0) }
    var menuExpanded by remember { mutableStateOf(false) }
    var isFollowed by remember(creatorId) { mutableStateOf(false) }
    var followBusy by remember(creatorId) { mutableStateOf(false) }
    var webSheetVisible by remember { mutableStateOf(false) }
    var manualDialogVisible by remember { mutableStateOf(false) }

    LaunchedEffect(creatorId, hasSession, reloadKey) {
        loading = true
        error = null
        plansError = null
        postsError = null
        loadMoreError = null
        try {
            coroutineScope {
                val creatorDeferred = async { api.creator(creatorId) }
                val plansDeferred = async {
                    try {
                        api.plans(creatorId) to null
                    } catch (c: CancellationException) {
                        throw c
                    } catch (err: Throwable) {
                        emptyList<FanboxPlan>() to formatUiError(err, resources, R.string.fanbox_error_load_failed)
                    }
                }
                val postsDeferred = async {
                    try {
                        api.creatorPosts(creatorId) to null
                    } catch (c: CancellationException) {
                        throw c
                    } catch (err: Throwable) {
                        null to formatUiError(err, resources, R.string.fanbox_error_load_failed)
                    }
                }
                val loadedCreator = creatorDeferred.await()
                creator = loadedCreator
                isFollowed = loadedCreator.isFollowed
                settings.addFanboxHistory(
                    HistoryEntry(
                        pid = loadedCreator.creatorId,
                        kind = HistoryEntry.KIND_FANBOX_CREATOR,
                        title = loadedCreator.name.ifBlank { "@${loadedCreator.creatorId}" },
                        thumbUrl = loadedCreator.avatarUrl.ifBlank { loadedCreator.coverUrl },
                        at = System.currentTimeMillis(),
                        userName = "@${loadedCreator.creatorId}",
                        illustType = -1,
                        xRestrict = if (loadedCreator.hasAdultContent) 1 else 0,
                    ),
                )
                val (loadedPlans, pErr) = plansDeferred.await()
                plans = loadedPlans
                plansError = pErr
                val (page, postErr) = postsDeferred.await()
                posts = page?.items.orEmpty()
                nextUrl = page?.nextUrl
                postsError = postErr
            }
        } catch (c: CancellationException) {
            throw c
        } catch (err: Throwable) {
            if (creator == null) {
                error = formatUiError(err, resources, R.string.fanbox_error_load_failed)
            }
        } finally {
            loading = false
        }
    }

    LaunchedEffect(creatorId, plansRetryKey) {
        if (plansRetryKey == 0) return@LaunchedEffect
        plansError = null
        try {
            plans = api.plans(creatorId)
        } catch (c: CancellationException) {
            throw c
        } catch (err: Throwable) {
            plansError = formatUiError(err, resources, R.string.fanbox_error_load_failed)
        }
    }

    LaunchedEffect(creatorId, postsRetryKey) {
        if (postsRetryKey == 0) return@LaunchedEffect
        postsError = null
        loadMoreError = null
        try {
            val page = api.creatorPosts(creatorId)
            posts = page.items
            nextUrl = page.nextUrl
        } catch (c: CancellationException) {
            throw c
        } catch (err: Throwable) {
            postsError = formatUiError(err, resources, R.string.fanbox_error_load_failed)
        }
    }

    fun loadMorePosts() {
        val currentNext = nextUrl ?: return
        if (loadingMore) return
        loadingMore = true
        loadMoreError = null
        scope.launch {
            try {
                val page = api.creatorPosts(creatorId = creatorId, nextUrl = currentNext)
                posts = (posts + page.items).distinctBy { it.id }
                nextUrl = page.nextUrl
            } catch (c: CancellationException) {
                throw c
            } catch (err: Throwable) {
                val msg = formatUiError(err, resources, R.string.fanbox_error_load_failed)
                loadMoreError = msg
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            } finally {
                loadingMore = false
            }
        }
    }

    val filteredPosts = remember(posts, postFilter) {
        if (postFilter == 1) posts.filter { it.feeRequired <= 0 && !it.isRestricted } else posts
    }

    LaunchedEffect(listState, nextUrl, loadingMore, loadMoreError, posts.size) {
        if (nextUrl == null || loadMoreError != null) return@LaunchedEffect
        snapshotFlow {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - 3
        }.distinctUntilChanged().filter { it }.collect {
            if (!loadingMore && nextUrl != null) loadMorePosts()
        }
    }

    val heroHeightPx = with(density) { (190.dp + statusTop).toPx() }
    val scrollOffsetPx by remember(listState) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) heroHeightPx
            else listState.firstVisibleItemScrollOffset.toFloat()
        }
    }
    val topBarTitleAlpha by remember(scrollOffsetPx, heroHeightPx) {
        derivedStateOf {
            ((scrollOffsetPx - heroHeightPx * 0.45f) / (heroHeightPx * 0.4f)).coerceIn(0f, 1f)
        }
    }
    val webUrl = remember(creatorId) { FanboxApi.creatorWebUrl(creatorId) }
    val filterLabels = listOf(
        stringResource(R.string.fanbox_filter_all),
        stringResource(R.string.fanbox_filter_free),
    )

    fun toggleFollow() {
        val currentCreator = creator ?: return
        if (!hasSession) {
            webSheetVisible = true
            return
        }
        val uid = currentCreator.userId.trim()
        if (uid.isEmpty() || followBusy) return
        val wasFollowed = isFollowed
        val target = !wasFollowed
        followBusy = true
        isFollowed = target
        scope.launch {
            try {
                api.followCreator(uid, follow = target)
            } catch (c: CancellationException) {
                throw c
            } catch (err: FanboxHttpException) {
                isFollowed = wasFollowed
                val msg = if (err.httpCode == 403) {
                    resources.getString(R.string.fanbox_action_pop_required)
                } else {
                    formatUiError(err, resources, R.string.fanbox_error_load_failed)
                }
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            } catch (err: Throwable) {
                isFollowed = wasFollowed
                Toast.makeText(
                    context,
                    formatUiError(err, resources, R.string.fanbox_error_load_failed),
                    Toast.LENGTH_SHORT,
                ).show()
            } finally {
                followBusy = false
            }
        }
    }

    val fxState = rememberFanboxFxState(settingsState)
    CompositionLocalProvider(LocalFanboxFx provides fxState) {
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
                .couiBackdrop(staticBackdrop)
                .background(colors.background),
        )
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(backdrop)
                .background(colors.background),
        ) {
            val loadedCreator = creator
            when {
                loadedCreator == null && loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        ArcLoadingSpinner(
                            color = fanboxGoldTextColor(dark),
                            size = 28.dp,
                            strokeWidth = 2.4.dp,
                        )
                    }
                }
                loadedCreator == null && error != null -> {
                    RetryErrorState(
                        error = error,
                        onRetry = { reloadKey++ },
                        backdrop = errorBackdrop,
                        fallbackMessage = stringResource(R.string.fanbox_error_load_failed),
                    )
                }
                loadedCreator != null -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .overscroll(overscroll),
                        contentPadding = PaddingValues(bottom = navBottom + 36.dp),
                    ) {
                        // Immersive full-bleed hero cover + overlapping creator card (clipped to eliminate scroll seam)
                        item(key = "hero_header") {
                            val webpageFallback = stringResource(R.string.author_webpage_label)
                            val recognizedLinks = remember(loadedCreator.description, loadedCreator.profileLinks, loadedCreator.userId, loadedCreator.creatorId, webpageFallback) {
                                val baseLinks = extractProfileLinks(
                                    comment = loadedCreator.description,
                                    webpageFallbackLabel = webpageFallback,
                                    extraUrls = loadedCreator.profileLinks,
                                )
                                val filteredSelf = baseLinks.filterNot { link ->
                                    link.platform == AuthorLinkPlatform.FANBOX &&
                                        (link.url.contains("${loadedCreator.creatorId}.fanbox.cc", ignoreCase = true) ||
                                            link.url.contains("/@${loadedCreator.creatorId}", ignoreCase = true))
                                }
                                val hasPixivLink = filteredSelf.any { it.platform == AuthorLinkPlatform.PIXIV }
                                if (loadedCreator.userId.isNotBlank() && !hasPixivLink) {
                                    extractProfileLinks(
                                        comment = loadedCreator.description,
                                        webpageFallbackLabel = webpageFallback,
                                        extraUrls = listOf("https://www.pixiv.net/users/${loadedCreator.userId}") + loadedCreator.profileLinks,
                                    ).filterNot { link ->
                                        link.platform == AuthorLinkPlatform.FANBOX &&
                                            (link.url.contains("${loadedCreator.creatorId}.fanbox.cc", ignoreCase = true) ||
                                                link.url.contains("/@${loadedCreator.creatorId}", ignoreCase = true))
                                    }
                                } else {
                                    filteredSelf
                                }
                            }
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    val coverHeight = 168.dp + statusTop
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(coverHeight)
                                            .clipToBounds()
                                            .background(
                                                Brush.linearGradient(
                                                    colors = listOf(
                                                        fanboxGoldContainerColor(dark),
                                                        colors.accent.copy(alpha = if (dark) 0.18f else 0.12f),
                                                    ),
                                                ),
                                            ),
                                    ) {
                                        if (loadedCreator.coverUrl.isNotBlank()) {
                                            val coverAnchor = rememberControlAnchor("fanbox_creator_cover_${loadedCreator.creatorId}", 0.dp)
                                            RetryableImage(
                                                url = loadedCreator.coverUrl,
                                                contentDescription = loadedCreator.name,
                                                contentScale = ContentScale.Crop,
                                                darkPlaceholder = dark,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .graphicsLayer {
                                                        translationY = (scrollOffsetPx * 0.28f).coerceAtLeast(0f)
                                                        val s = 1f + (scrollOffsetPx / heroHeightPx).coerceIn(0f, 1f) * 0.06f
                                                        scaleX = s
                                                        scaleY = s
                                                    }
                                                    .controlSource(coverAnchor, colors.background)
                                                    .softClickable(dark = dark) {
                                                        coverAnchor.withMotion {
                                                            onOpenImagePreview(listOf(loadedCreator.coverUrl), 0)
                                                        }
                                                    },
                                            )
                                        }
                                        // Stationary gradients inside clipToBounds prevent gray edge seams during scroll.
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(statusTop + 44.dp)
                                                .align(Alignment.TopCenter)
                                                .background(
                                                    Brush.verticalGradient(
                                                        listOf(Color(0x38000000), Color.Transparent),
                                                    ),
                                                ),
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(78.dp)
                                                .align(Alignment.BottomCenter)
                                                .background(
                                                    Brush.verticalGradient(
                                                        listOf(Color.Transparent, colors.background),
                                                    ),
                                                ),
                                        )
                                    }

                                    CenteredReadableBox(
                                        modifier = Modifier.padding(top = coverHeight - 54.dp),
                                    ) {
                                        FanboxCreatorProfileCard(
                                            parentScroll = listState,
                                            creator = loadedCreator,
                                            isFollowed = isFollowed,
                                            backdrop = staticBackdrop,
                                            translation = translation,
                                            translationConfig = translationConfig,
                                            onAvatarClick = {
                                                if (loadedCreator.avatarUrl.isNotBlank()) {
                                                    onOpenImagePreview(listOf(loadedCreator.avatarUrl), 0)
                                                }
                                            },
                                            onCopyId = {
                                                copyPlainText(
                                                    context = context,
                                                    label = "fanbox_creator",
                                                    text = webUrl,
                                                    toastMessage = resources.getString(R.string.fanbox_link_copied),
                                                )
                                            },
                                            onToggleFollow = ::toggleFollow,
                                            onOpenExternalLink = { url ->
                                                openSafeBrowserUrl(context, url, requireHttps = false)
                                            },
                                        )
                                    }
                                }

                                // Colorful whitelisted AuthorLinkChips placed OUTSIDE the profile card.
                                if (recognizedLinks.isNotEmpty()) {
                                    CenteredReadableBox {
                                        FlowRow(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 12.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            recognizedLinks.forEach { link ->
                                                val isOwnPixiv = link.platform == AuthorLinkPlatform.PIXIV &&
                                                    loadedCreator.userId.isNotBlank() &&
                                                    (link.url.contains("/users/${loadedCreator.userId}") ||
                                                        link.url.contains("id=${loadedCreator.userId}"))
                                                val chipAnchor = if (isOwnPixiv) {
                                                    rememberControlAnchor("fanbox_creator_pixiv_${loadedCreator.userId}", 16.dp)
                                                } else {
                                                    null
                                                }
                                                AuthorLinkChip(
                                                    link = link,
                                                    backdrop = staticBackdrop,
                                                    dark = dark,
                                                    accent = colors.accent,
                                                    modifier = if (chipAnchor != null) {
                                                        Modifier.controlSource(chipAnchor, colors.accent)
                                                    } else {
                                                        Modifier
                                                    },
                                                    onClick = {
                                                        if (isOwnPixiv) {
                                                            chipAnchor.withMotion { onOpenAuthor(loadedCreator.userId) }
                                                        } else {
                                                            openSafeBrowserUrl(context, link.url, requireHttps = false)
                                                        }
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (plans.isNotEmpty() || plansError != null) {
                            if (plansError != null && plans.isEmpty()) {
                                item(key = "plans_title") {
                                    CenteredReadableBox {
                                        Text(
                                            text = stringResource(R.string.fanbox_plans_section),
                                            kind = CouiTextKind.GroupTitle,
                                            color = colors.summary,
                                            modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 8.dp),
                                        )
                                    }
                                }
                                item(key = "plans_error") {
                                    CenteredReadableBox {
                                        RetryErrorState(
                                            error = plansError,
                                            onRetry = { plansRetryKey++ },
                                            backdrop = errorBackdrop,
                                            fillScreen = false,
                                            fallbackMessage = stringResource(R.string.fanbox_error_load_failed),
                                        )
                                    }
                                }
                            } else {
                                item(key = "plans_list") {
                                    CenteredReadableBox {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 4.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            Text(
                                                text = stringResource(R.string.fanbox_plans_section),
                                                kind = CouiTextKind.GroupTitle,
                                                color = colors.summary,
                                                modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 2.dp),
                                            )
                                            plans.forEach { plan ->
                                                val targetCreator = plan.creatorId.ifBlank { creatorId }
                                                FanboxPlanCardItem(
                                                    plan = plan,
                                                    fxEnabled = fxEnabled,
                                                    fxCurrency = fxCurrency,
                                                    fxRates = cachedRates,
                                                    onClick = {
                                                        onOpenPlan(targetCreator, plan.id)
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "posts_header") {
                            CenteredReadableBox {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 20.dp, end = 16.dp, top = 20.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = stringResource(R.string.fanbox_posts_section),
                                        kind = CouiTextKind.GroupTitle,
                                        color = colors.summary,
                                    )
                                    if (posts.isNotEmpty()) {
                                        SegmentedControl(
                                            modifier = Modifier.width(196.dp),
                                            labels = filterLabels,
                                            selectedIndex = postFilter,
                                            onSelected = { postFilter = it },
                                        )
                                    }
                                }
                            }
                        }

                        when {
                            postsError != null && posts.isEmpty() -> {
                                item(key = "posts_error") {
                                    CenteredReadableBox {
                                        RetryErrorState(
                                            error = postsError,
                                            onRetry = { postsRetryKey++ },
                                            backdrop = errorBackdrop,
                                            fillScreen = false,
                                            fallbackMessage = stringResource(R.string.fanbox_error_load_failed),
                                        )
                                    }
                                }
                            }
                            filteredPosts.isEmpty() -> {
                                item(key = "empty_posts") {
                                    CenteredReadableBox {
                                        FanboxEmptyCard(message = stringResource(R.string.fanbox_empty_posts))
                                    }
                                }
                            }
                            else -> {
                                items(filteredPosts, key = { it.id }) { post ->
                                    CenteredReadableBox {
                                        FanboxPostCard(
                                            post = post,
                                            showCreator = false,
                                            onClick = { onOpenPost(post.id) },
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                                        )
                                    }
                                }
                                if (nextUrl != null) {
                                    item(key = "load_more") {
                                        CenteredReadableBox {
                                            FanboxPaginationFooter(
                                                loading = loadingMore,
                                                error = loadMoreError,
                                                onLoadMore = ::loadMorePosts,
                                            )
                                        }
                                    }
                                } else {
                                    item(key = "end") {
                                        CenteredReadableBox { FanboxEndFooter() }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Collapsing TopBar
        TopAppBarSurface(
            modifier = Modifier
                .movingHeader()
                .fillMaxWidth(),
            backdrop = backdrop,
            fadeHeight = 72.dp,
            bottomExtension = 8.dp,
            backgroundAlpha = topBarTitleAlpha,
            gradientColor = colors.background,
            dark = dark,
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleTopBarButton(
                    icon = CouiIcons.Filled.Back,
                    contentDescription = stringResource(R.string.action_back),
                    onClick = onBack,
                    backdrop = backdrop,
                    dark = dark,
                    blurRadius = 20f,
                )
                Spacer(Modifier.width(12.dp))
                BasicText(
                    text = creator?.name?.takeIf { it.isNotBlank() } ?: "@$creatorId",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer { alpha = topBarTitleAlpha },
                    style = rememberCouiTextStyle(CouiTextKind.TopBar).copy(color = colors.title),
                )
                Spacer(Modifier.width(10.dp))
                val menuBounds = rememberTopBarMenuBounds(offsetY = 6.dp)
                Box(menuBounds.anchorModifier) {
                    val menuItems = buildList {
                        add(
                            CouiMenuItem(
                                text = resources.getString(R.string.fanbox_copy_link),
                                value = "copy",
                            ),
                        )
                        add(
                            CouiMenuItem(
                                text = resources.getString(R.string.fanbox_post_open_browser),
                                value = "browser",
                            ),
                        )
                        val pixivUid = creator?.userId.orEmpty()
                        if (pixivUid.isNotBlank()) {
                            add(
                                CouiMenuItem(
                                    text = resources.getString(R.string.fanbox_open_pixiv_author),
                                    value = "pixiv",
                                ),
                            )
                        }
                    }
                    CircleTopBarButton(
                        icon = CouiIcons.Outlined.More,
                        contentDescription = stringResource(R.string.action_more),
                        onClick = { menuExpanded = true },
                        backdrop = backdrop,
                        dark = dark,
                        blurRadius = 20f,
                    )
                    Menu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        modifier = menuBounds.menuModifier(minWidth = 160.dp),
                        items = menuItems,
                        offset = DpOffset(0.dp, 6.dp),
                        onItemClick = { item ->
                            menuExpanded = false
                            when (item.value) {
                                "copy" -> copyPlainText(
                                    context = context,
                                    label = "fanbox_creator",
                                    text = webUrl,
                                    toastMessage = resources.getString(R.string.fanbox_link_copied),
                                )
                                "browser" -> openSafeBrowserUrl(
                                    context = context,
                                    rawUrl = webUrl,
                                    requireHttps = true,
                                )
                                "pixiv" -> creator?.userId?.takeIf { it.isNotBlank() }?.let(onOpenAuthor)
                            }
                        },
                    )
                }
            }
        }
    }

    FanboxSessionBindOverlay(
        webSheetVisible = webSheetVisible,
        onDismissWebSheet = { webSheetVisible = false },
        manualDialogVisible = manualDialogVisible,
        onDismissManualDialog = { manualDialogVisible = false },
        onOpenManualDialog = { manualDialogVisible = true },
        api = api,
        settings = settings,
        pixivApi = pixivApi,
        onBoundSuccess = { reloadKey++ },
    )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FanboxCreatorProfileCard(
    parentScroll: ScrollableState,
    creator: FanboxCreator,
    isFollowed: Boolean,
    backdrop: CouiBackdrop,
    translation: TranslationService?,
    translationConfig: moe.huiguang.pixiv.data.net.TranslationConfig?,
    onAvatarClick: () -> Unit,
    onCopyId: () -> Unit,
    onToggleFollow: () -> Unit,
    onOpenExternalLink: (String) -> Unit,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val borderColor = if (dark) Color(0x1FFFFFFF) else Color(0x12000000)
    // Composite translucent COUI card token over background so the overlapping hero cover never bleeds through.
    val cardSurface = colors.card.compositeOver(colors.background)
    val cardBackdrop = rememberCouiBackdrop()

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(FanboxCardShape)
            .border(0.5.dp, borderColor, FanboxCardShape),
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .couiBackdrop(cardBackdrop)
                .background(cardSurface, FanboxCardShape),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // Consume taps on the card body so tapping the top overlap never falls through to the cover viewer.
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                val avatarAnchor = rememberControlAnchor("fanbox_creator_avatar_${creator.creatorId}", 32.dp)
                AuthorAvatar(
                    avatarUrl = creator.avatarUrl,
                    size = 64.dp,
                    ringWidth = 3.dp,
                    ringColor = if (creator.isSupported) FanboxGoldChipColor else cardSurface,
                    placeholderColor = colors.background,
                    modifier = if (creator.avatarUrl.isNotBlank()) {
                        Modifier
                            .clip(CircleShape)
                            .controlSource(avatarAnchor, cardSurface)
                            .softClickable(dark = dark, shape = CircleShape) {
                                avatarAnchor.withMotion(onAvatarClick)
                            }
                    } else {
                        Modifier
                    },
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        BasicText(
                            text = creator.name.ifBlank { "@${creator.creatorId}" },
                            style = TextStyle(
                                color = colors.title,
                                fontSize = 19.sp,
                                lineHeight = 24.sp,
                                fontWeight = FontWeight.Bold,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        // Interactive FollowChip right-aligned with the creator's display name.
                        FollowChip(
                            isFollowed = isFollowed,
                            onClick = onToggleFollow,
                            backdrop = cardBackdrop,
                            dark = dark,
                        )
                    }
                    Row(
                        modifier = Modifier
                            .clip(CouiCapsuleShape)
                            .background(colors.divider, CouiCapsuleShape)
                            .softClickable(dark = dark, shape = CouiCapsuleShape, onClick = onCopyId)
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        BasicText(
                            text = "@${creator.creatorId}",
                            style = TextStyle(
                                color = colors.summary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Icon(
                            imageVector = LucideThin.Copy,
                            contentDescription = stringResource(R.string.fanbox_copy_link),
                            tint = colors.summary,
                            modifier = Modifier.size(11.dp),
                        )
                    }
                }
            }

            if (creator.isSupported || creator.hasAdultContent) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (creator.isSupported) {
                        FanboxBadgePill(
                            text = stringResource(R.string.fanbox_author_supported_badge),
                            backgroundColor = FanboxGoldChipColor,
                            contentColor = Color.White,
                        )
                    }
                    if (creator.hasAdultContent) {
                        FanboxBadgePill(
                            text = stringResource(R.string.fanbox_creator_r18_badge),
                            backgroundColor = fanboxRedContainerColor(dark),
                            contentColor = fanboxRedTextColor(dark),
                        )
                    }
                }
            }

            if (creator.description.isNotBlank()) {
                ExpandableText(
                    parentScroll = parentScroll,
                    text = creator.description,
                    colors = colors,
                    collapsedLines = 4,
                    backdrop = cardBackdrop,
                    dark = dark,
                    onExternalLink = onOpenExternalLink,
                    translation = translation,
                    translationConfig = translationConfig,
                    translationScope = TranslationScope.AUTHOR,
                )
            }
        }
    }
}

@Composable
private fun FanboxPlanCardItem(
    plan: FanboxPlan,
    fxEnabled: Boolean,
    fxCurrency: FanboxCurrency,
    fxRates: FanboxExchangeRates?,
    onClick: () -> Unit,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val cardSurface = colors.card.compositeOver(colors.background)
    val borderColor = if (dark) Color(0x22FFC15E) else Color(0x1EE58E00)
    val planShape = com.itos.coui.shape.CouiShape(18.dp, 3f)
    val planAnchor = rememberControlAnchor("fanbox_plan_${plan.id}", 18.dp)
    val converted = remember(fxEnabled, plan.fee, fxCurrency, fxRates) {
        if (fxEnabled) {
            FanboxExchangeRateClient.formatConvertedAmount(plan.fee, fxCurrency, fxRates)
        } else {
            null
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(planShape)
            .background(cardSurface, planShape)
            .border(0.5.dp, borderColor, planShape)
            .controlSource(planAnchor, cardSurface)
            .softClickable(dark = dark, shape = planShape) {
                planAnchor.withMotion(onClick)
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (plan.coverUrl.isNotBlank()) {
            RetryableImage(
                url = plan.coverUrl,
                contentDescription = plan.title,
                contentScale = ContentScale.Crop,
                darkPlaceholder = dark,
                modifier = Modifier
                    .size(50.dp)
                    .clip(com.itos.coui.shape.CouiShape(12.dp, 3f)),
            )
        } else {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(40.dp)
                    .clip(CouiCapsuleShape)
                    .background(
                        Brush.verticalGradient(
                            listOf(FanboxGoldChipColor, Color(0xFFFFB238)),
                        ),
                    ),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = plan.title,
                kind = CouiTextKind.ItemTitle,
                color = colors.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (plan.description.isNotBlank()) {
                Text(
                    text = plan.description,
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (converted != null) {
                BasicText(
                    text = stringResource(R.string.fanbox_plan_original_jpy_fmt, plan.fee),
                    style = TextStyle(
                        color = colors.summary.copy(alpha = 0.8f),
                        fontSize = 11.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                    maxLines = 1,
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val badgeText = if (converted != null) {
                stringResource(R.string.fanbox_fx_plan_monthly_fmt, converted)
            } else {
                stringResource(R.string.fanbox_plan_fee_fmt, plan.fee)
            }
            FanboxBadgePill(
                text = badgeText,
                backgroundColor = fanboxGoldContainerColor(dark),
                contentColor = fanboxGoldTextColor(dark),
                shape = FanboxCompactTagShape,
            )
            NextChevron()
        }
    }
}
