/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.fanbox

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.overscroll
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.CouiDialogMaterial
import com.itos.coui.dialog.CouiDialogPlacement
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Item
import com.itos.coui.navigation.CouiNavigationBarAction
import com.itos.coui.navigation.CouiNavigationBarDefaults
import com.itos.coui.navigation.CouiNavigationItem
import com.itos.coui.navigation.NavigationBar
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.shape.CouiShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import java.net.URI
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.FanboxCreator
import moe.huiguang.pixiv.data.model.FanboxCreatorCardMeta
import moe.huiguang.pixiv.data.model.FanboxCurrency
import moe.huiguang.pixiv.data.model.FanboxExchangeRates
import moe.huiguang.pixiv.data.model.FanboxLinkTarget
import moe.huiguang.pixiv.data.model.FanboxPostSummary
import moe.huiguang.pixiv.data.model.UserProfile
import moe.huiguang.pixiv.data.model.parseFanboxUrl
import moe.huiguang.pixiv.data.net.FanboxApi
import moe.huiguang.pixiv.data.net.FanboxExchangeRateClient
import moe.huiguang.pixiv.data.net.FanboxHttpException
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.store.SettingsState
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.CenteredReadableBox
import moe.huiguang.pixiv.design.WindowWidthTier
import moe.huiguang.pixiv.design.components.ArcLoadingSpinner
import moe.huiguang.pixiv.design.components.BarRole
import moe.huiguang.pixiv.design.components.CircleTopBarButton
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.PrimaryButton
import moe.huiguang.pixiv.design.components.RetryErrorState
import moe.huiguang.pixiv.design.components.RetryableImage
import moe.huiguang.pixiv.design.components.SecondaryButton
import moe.huiguang.pixiv.design.components.controlSource
import moe.huiguang.pixiv.design.components.formatUiError
import moe.huiguang.pixiv.design.components.isDarkBackdrop
import moe.huiguang.pixiv.design.components.motionBar
import moe.huiguang.pixiv.design.components.rememberControlAnchor
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.components.withMotion
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.design.rememberIsLandscapeSplit
import moe.huiguang.pixiv.design.rememberWindowWidthTier
import moe.huiguang.pixiv.storage.formatStorageBytes
import moe.huiguang.pixiv.ui.author.AuthorAvatar
import moe.huiguang.pixiv.ui.common.SecondaryTopBar
import moe.huiguang.pixiv.ui.common.openExternalUrl

internal val FanboxCardShape = CouiShape(22.dp, 3f)
private val FanboxCompactCardShape = CouiShape(18.dp, 3f)
internal val FanboxCompactTagShape = CouiShape(7.dp, 3f)
internal val FanboxMediaShape = CouiShape(14.dp, 3f)
internal val FanboxGoldChipColor = Color(0xEBE58E00)

internal data class FanboxFxState(
    val enabled: Boolean = false,
    val currency: FanboxCurrency = FanboxCurrency.CNY,
    val rates: FanboxExchangeRates? = null,
) {
    fun formatConverted(jpy: Int): String? =
        if (enabled) FanboxExchangeRateClient.formatConvertedAmount(jpy, currency, rates) else null
}

internal val LocalFanboxFx = compositionLocalOf { FanboxFxState() }

@Composable
internal fun rememberFanboxFxState(settingsState: SettingsState): FanboxFxState {
    val rates = remember(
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
    return remember(settingsState.fanboxCurrencyConvertEnabled, settingsState.fanboxTargetCurrency, rates) {
        FanboxFxState(
            enabled = settingsState.fanboxCurrencyConvertEnabled,
            currency = settingsState.fanboxTargetCurrency,
            rates = rates,
        )
    }
}

private val PROFILE_FANBOX_URL_REGEX = Regex("""https?://[^\s<>"'\u3000)]+""", RegexOption.IGNORE_CASE)

private fun extractFanboxCreatorIdsFromProfile(profile: UserProfile): List<String> {
    val out = LinkedHashSet<String>()
    val candidates = buildList {
        profile.webpage?.let(::add)
        addAll(profile.socialLinks)
        PROFILE_FANBOX_URL_REGEX.findAll(profile.comment).forEach { add(it.value.trimEnd('.', ',', ';', '。', '，', '、')) }
    }
    for (raw in candidates) {
        when (val target = parseFanboxUrl(raw)) {
            is FanboxLinkTarget.Creator -> if (target.creatorId.isNotBlank()) out += target.creatorId
            is FanboxLinkTarget.Post -> target.creatorId?.takeIf(String::isNotBlank)?.let(out::add)
            null -> Unit
        }
    }
    return out.toList()
}

@Composable
internal fun fanboxGoldTextColor(dark: Boolean): Color =
    if (dark) Color(0xFFFFC15E) else Color(0xFFB86600)

@Composable
internal fun fanboxGoldContainerColor(dark: Boolean): Color =
    if (dark) Color(0x2EFFB238) else Color(0x1AE58E00)

@Composable
internal fun fanboxBlueTextColor(dark: Boolean): Color =
    if (dark) Color(0xFF90CAF9) else Color(0xFF1565C0)

@Composable
internal fun fanboxBlueContainerColor(dark: Boolean): Color =
    if (dark) Color(0x2E42A5F5) else Color(0x1A1E88E5)

@Composable
internal fun fanboxRedTextColor(dark: Boolean): Color =
    if (dark) Color(0xFFFF8A80) else Color(0xFFC5221F)

@Composable
internal fun fanboxRedContainerColor(dark: Boolean): Color =
    if (dark) Color(0x2EFF6B6B) else Color(0x1AD93025)

@Composable
internal fun fanboxDialogPlacement(): CouiDialogPlacement =
    if (rememberWindowWidthTier() != WindowWidthTier.Compact) {
        CouiDialogPlacement.Center
    } else {
        CouiDialogPlacement.Bottom
    }

@Composable
internal fun fanboxDialogMaterial(
    dark: Boolean,
    windowBackdrop: CouiBackdrop?,
): CouiDialogMaterial? = if (CouiDialogDefaults.isMaterialSupported() && windowBackdrop != null) {
    CouiDialogDefaults.material(dark)
} else {
    null
}

internal fun isSafeHttpsUrl(rawUrl: String): Boolean {
    val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
    if (!uri.scheme.equals("https", ignoreCase = true)) return false
    if (uri.rawUserInfo != null) return false
    val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
    return host.isNotBlank() && host.contains('.')
}

internal fun isSafeHttpOrHttpsUrl(rawUrl: String): Boolean {
    val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
    if (scheme != "http" && scheme != "https") return false
    if (uri.rawUserInfo != null) return false
    val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
    return host.isNotBlank() && host.contains('.')
}

internal fun openSafeBrowserUrl(
    context: Context,
    rawUrl: String,
    requireHttps: Boolean = false,
) {
    val ok = if (requireHttps) isSafeHttpsUrl(rawUrl) else isSafeHttpOrHttpsUrl(rawUrl)
    if (!ok) {
        Toast.makeText(context, context.getString(R.string.action_failed), Toast.LENGTH_SHORT).show()
        return
    }
    openExternalUrl(context, rawUrl)
}

internal fun formatFanboxDate(rawIso: String): String {
    val trimmed = rawIso.trim()
    val tIndex = trimmed.indexOf('T')
    return if (tIndex > 0) trimmed.substring(0, tIndex) else trimmed.take(10)
}

internal fun formatFanboxBytes(bytes: Long): String =
    if (bytes > 0L) formatStorageBytes(bytes) else ""

@Composable
internal fun fanboxPostTypeLabel(rawType: String): String? = when (rawType.trim().lowercase(Locale.ROOT)) {
    "image" -> stringResource(R.string.fanbox_type_image)
    "file" -> stringResource(R.string.fanbox_type_file)
    "text" -> stringResource(R.string.fanbox_type_text)
    "article" -> stringResource(R.string.fanbox_type_article)
    else -> null
}

/**
 * FANBOX hub screen: pager-linked 4-tab COUI 17 layout with independent scroll states,
 * recommended creators carousel, following/supporting creator ribbons, editorial post cards,
 * and automatic pagination.
 */
@Composable
fun FanboxHomeScreen(
    api: FanboxApi,
    settings: SettingsStore,
    onBack: () -> Unit,
    onOpenCreator: (creatorId: String) -> Unit,
    onOpenPost: (postId: String) -> Unit,
    onOpenSettings: () -> Unit = {},
    pixivApi: PixivApi? = null,
) {
    val state by settings.state.collectAsState()
    val hasSession = state.hasFanboxSession
    val mergePixivFollowing = state.fanboxMergePixivFollowing
    val showRecommended = state.fanboxShowRecommended
    val hideR18 = state.fanboxHideR18
    val pixivUserId = state.session?.userId.orEmpty()
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val effectDark = isDarkBackdrop(colors.background)
    val backdrop = rememberCouiBackdrop()
    val errorBackdrop = rememberCouiBackdrop()
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val isLandscapeSplit = rememberIsLandscapeSplit()

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 4 })
    val homeListState = rememberLazyListState()
    val followingListState = rememberLazyListState()
    val supportingListState = rememberLazyListState()
    val searchListState = rememberLazyListState()
    val refreshSpin = remember { Animatable(0f) }

    var reloadKey by remember { mutableIntStateOf(0) }
    var recommendedRetryKey by remember { mutableIntStateOf(0) }
    var followingRetryKey by remember { mutableIntStateOf(0) }
    var supportingRetryKey by remember { mutableIntStateOf(0) }
    var followingCreatorsRetryKey by remember { mutableIntStateOf(0) }
    var supportingCreatorsRetryKey by remember { mutableIntStateOf(0) }

    var recommendedCreators by remember { mutableStateOf<List<FanboxCreator>>(emptyList()) }
    var recommendedMetaMap by remember { mutableStateOf<Map<String, FanboxCreatorCardMeta>>(emptyMap()) }
    var recommendedLoading by remember { mutableStateOf(false) }
    var recommendedError by remember { mutableStateOf<String?>(null) }
    var recommendedGuestBlocked by remember { mutableStateOf(false) }

    var followingCreators by remember { mutableStateOf<List<FanboxCreator>>(emptyList()) }
    var followingCreatorsLoading by remember { mutableStateOf(false) }
    var followingCreatorsError by remember { mutableStateOf<String?>(null) }
    var followingCreatorsLoadedPair by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    var supportingCreators by remember { mutableStateOf<List<FanboxCreator>>(emptyList()) }
    var supportingCreatorsLoading by remember { mutableStateOf(false) }
    var supportingCreatorsError by remember { mutableStateOf<String?>(null) }
    var supportingCreatorsLoadedPair by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    var followingPosts by remember { mutableStateOf<List<FanboxPostSummary>>(emptyList()) }
    var followingNextUrl by remember { mutableStateOf<String?>(null) }
    var followingLoading by remember { mutableStateOf(false) }
    var followingError by remember { mutableStateOf<String?>(null) }
    var followingLoadedKey by remember { mutableIntStateOf(-1) }
    var loadingMore by remember { mutableStateOf(false) }
    var loadMoreFollowingError by remember { mutableStateOf<String?>(null) }

    var pixivFollowingFanboxPosts by remember { mutableStateOf<List<FanboxPostSummary>>(emptyList()) }
    var pixivFanboxLoading by remember { mutableStateOf(false) }

    var supportingPosts by remember { mutableStateOf<List<FanboxPostSummary>>(emptyList()) }
    var supportingNextUrl by remember { mutableStateOf<String?>(null) }
    var supportingLoading by remember { mutableStateOf(false) }
    var supportingError by remember { mutableStateOf<String?>(null) }
    var supportingLoadedPair by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var loadingMoreSupporting by remember { mutableStateOf(false) }
    var loadMoreSupportingError by remember { mutableStateOf<String?>(null) }

    var webSheetVisible by remember { mutableStateOf(false) }
    var manualDialogVisible by remember { mutableStateOf(false) }

    fun resetFeeds() {
        recommendedCreators = emptyList()
        recommendedMetaMap = emptyMap()
        recommendedLoading = false
        recommendedError = null
        recommendedGuestBlocked = false
        followingCreators = emptyList()
        followingCreatorsLoading = false
        followingCreatorsError = null
        followingCreatorsLoadedPair = null
        supportingCreators = emptyList()
        supportingCreatorsLoading = false
        supportingCreatorsError = null
        supportingCreatorsLoadedPair = null
        followingPosts = emptyList()
        followingNextUrl = null
        followingLoading = false
        followingError = null
        followingLoadedKey = -1
        loadingMore = false
        loadMoreFollowingError = null
        pixivFollowingFanboxPosts = emptyList()
        pixivFanboxLoading = false
        supportingPosts = emptyList()
        supportingNextUrl = null
        supportingLoading = false
        supportingError = null
        supportingLoadedPair = null
        loadingMoreSupporting = false
        loadMoreSupportingError = null
    }

    fun triggerRefreshActiveTab() {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        scope.launch {
            refreshSpin.snapTo(0f)
            refreshSpin.animateTo(
                targetValue = 360f,
                animationSpec = tween(durationMillis = 560, easing = FastOutSlowInEasing),
            )
            refreshSpin.snapTo(0f)
        }
        api.clearCaches()
        when (pagerState.currentPage) {
            0 -> {
                recommendedMetaMap = emptyMap()
                recommendedRetryKey++
                if (hasSession) followingRetryKey++
            }
            1 -> {
                followingCreatorsLoadedPair = null
                followingCreatorsRetryKey++
                followingRetryKey++
            }
            2 -> {
                supportingCreatorsLoadedPair = null
                supportingCreatorsRetryKey++
                supportingLoadedPair = null
                supportingRetryKey++
            }
        }
    }

    LaunchedEffect(hasSession, reloadKey, recommendedRetryKey) {
        recommendedLoading = true
        recommendedError = null
        recommendedGuestBlocked = false
        recommendedMetaMap = emptyMap()
        val loadedCreators = try {
            api.recommendedCreators(limit = 12)
        } catch (c: CancellationException) {
            throw c
        } catch (err: FanboxHttpException) {
            recommendedCreators = emptyList()
            recommendedLoading = false
            if (!hasSession && err.httpCode in listOf(401, 403)) {
                recommendedGuestBlocked = true
                recommendedError = null
            } else {
                recommendedError = formatUiError(err, resources, R.string.fanbox_error_load_failed)
            }
            return@LaunchedEffect
        } catch (err: Throwable) {
            recommendedCreators = emptyList()
            recommendedLoading = false
            recommendedError = formatUiError(err, resources, R.string.fanbox_error_load_failed)
            return@LaunchedEffect
        }

        recommendedCreators = loadedCreators
        recommendedLoading = false

        loadedCreators.take(12).forEach { creator ->
            launch {
                val meta = try {
                    api.creatorCardMeta(creator)
                } catch (c: CancellationException) {
                    throw c
                } catch (_: Throwable) {
                    null
                }
                if (meta != null) {
                    recommendedMetaMap = recommendedMetaMap + (creator.creatorId to meta)
                }
            }
        }
    }

    LaunchedEffect(hasSession, reloadKey, followingRetryKey) {
        if (!hasSession) {
            followingPosts = emptyList()
            followingNextUrl = null
            followingLoading = false
            followingError = null
            followingLoadedKey = reloadKey
            loadingMore = false
            loadMoreFollowingError = null
            return@LaunchedEffect
        }
        followingLoading = true
        followingError = null
        loadMoreFollowingError = null
        try {
            val page = api.followingPosts()
            followingPosts = page.items
            followingNextUrl = page.nextUrl
        } catch (c: CancellationException) {
            throw c
        } catch (err: Throwable) {
            followingError = formatUiError(err, resources, R.string.fanbox_error_load_failed)
        } finally {
            followingLoading = false
            followingLoadedKey = reloadKey
        }
    }

    LaunchedEffect(hasSession, pagerState.currentPage, reloadKey, followingCreatorsRetryKey) {
        if (!hasSession) {
            followingCreators = emptyList()
            followingCreatorsLoading = false
            followingCreatorsError = null
            followingCreatorsLoadedPair = null
            return@LaunchedEffect
        }
        if (pagerState.currentPage != 1) return@LaunchedEffect
        val keyPair = reloadKey to followingCreatorsRetryKey
        if (followingCreatorsLoadedPair == keyPair) return@LaunchedEffect
        followingCreatorsLoading = true
        followingCreatorsError = null
        try {
            followingCreators = api.followingCreators()
            followingCreatorsLoadedPair = keyPair
        } catch (c: CancellationException) {
            throw c
        } catch (err: Throwable) {
            followingCreatorsError = formatUiError(err, resources, R.string.fanbox_error_load_failed)
        } finally {
            followingCreatorsLoading = false
        }
    }

    LaunchedEffect(pixivApi, pixivUserId, hasSession, mergePixivFollowing, reloadKey, followingLoadedKey) {
        if (!mergePixivFollowing) {
            pixivFollowingFanboxPosts = emptyList()
            pixivFanboxLoading = false
            return@LaunchedEffect
        }
        if (hasSession && followingLoadedKey != reloadKey) {
            return@LaunchedEffect
        }
        pixivFanboxLoading = true
        try {
            val excludeUserIds = if (hasSession) {
                followingPosts.mapNotNull { it.userId.takeIf(String::isNotBlank) }.toSet()
            } else {
                emptySet()
            }
            val collectedCreatorIds = LinkedHashSet<String>()
            // 1. Official FANBOX list of Pixiv-following creators (provides creatorId directly, bypassing 404 creator.getByUserId).
            if (hasSession) {
                val fanboxPixivCreators = runCatching { api.pixivCreators() }
                    .onFailure { if (it is CancellationException) throw it }
                    .getOrElse { emptyList() }
                fanboxPixivCreators.forEach { c ->
                    if (c.creatorId.isNotBlank() && c.userId !in excludeUserIds) {
                        collectedCreatorIds += c.creatorId
                    }
                }
            }
            // 2. Discover FANBOX creatorIds directly from Pixiv-followed authors' profile links/bio
            //    (public + private), since api.fanbox.cc/creator.getByUserId now returns HTTP 404.
            if (pixivApi != null && pixivUserId.isNotBlank()) {
                val publicUsers = runCatching {
                    pixivApi.userFollowing(id = pixivUserId, offset = 0, limit = 24, privateOnly = false)
                }.onFailure { if (it is CancellationException) throw it }
                    .getOrElse { emptyList() }
                val privateUsers = runCatching {
                    pixivApi.userFollowing(id = pixivUserId, offset = 0, limit = 24, privateOnly = true)
                }.onFailure { if (it is CancellationException) throw it }
                    .getOrElse { emptyList() }
                val candidateUserIds = (publicUsers + privateUsers)
                    .map { it.userId.trim() }
                    .filter { it.isNotEmpty() && it !in excludeUserIds }
                    .distinct()
                    .take(16)
                if (candidateUserIds.isNotEmpty()) {
                    val profileSemaphore = Semaphore(permits = 3)
                    val discovered = coroutineScope {
                        candidateUserIds.map { uid ->
                            async {
                                profileSemaphore.withPermit {
                                    val profile = runCatching { pixivApi.user(uid) }
                                        .onFailure { if (it is CancellationException) throw it }
                                        .getOrNull() ?: return@withPermit emptyList()
                                    extractFanboxCreatorIdsFromProfile(profile)
                                }
                            }
                        }.awaitAll().flatten()
                    }
                    collectedCreatorIds.addAll(discovered)
                }
            }
            pixivFollowingFanboxPosts = if (collectedCreatorIds.isNotEmpty()) {
                api.recentPostsForCreators(
                    creatorIds = collectedCreatorIds.toList(),
                    maxCreators = 16,
                    postsPerCreator = 3,
                )
            } else {
                emptyList()
            }
        } catch (c: CancellationException) {
            throw c
        } catch (_: Throwable) {
            pixivFollowingFanboxPosts = emptyList()
        } finally {
            pixivFanboxLoading = false
        }
    }

    LaunchedEffect(hasSession, pagerState.currentPage, reloadKey, supportingRetryKey) {
        if (!hasSession) {
            supportingPosts = emptyList()
            supportingNextUrl = null
            supportingLoading = false
            supportingError = null
            supportingLoadedPair = null
            loadingMoreSupporting = false
            loadMoreSupportingError = null
            return@LaunchedEffect
        }
        if (pagerState.currentPage != 2) return@LaunchedEffect
        val keyPair = reloadKey to supportingRetryKey
        if (supportingLoadedPair == keyPair) return@LaunchedEffect
        supportingLoading = true
        supportingError = null
        loadMoreSupportingError = null
        try {
            val page = api.supportingPosts()
            supportingPosts = page.items
            supportingNextUrl = page.nextUrl
            supportingLoadedPair = keyPair
        } catch (c: CancellationException) {
            throw c
        } catch (err: Throwable) {
            supportingError = formatUiError(err, resources, R.string.fanbox_error_load_failed)
        } finally {
            supportingLoading = false
        }
    }

    LaunchedEffect(hasSession, pagerState.currentPage, reloadKey, supportingCreatorsRetryKey) {
        if (!hasSession) {
            supportingCreators = emptyList()
            supportingCreatorsLoading = false
            supportingCreatorsError = null
            supportingCreatorsLoadedPair = null
            return@LaunchedEffect
        }
        if (pagerState.currentPage != 2) return@LaunchedEffect
        val keyPair = reloadKey to supportingCreatorsRetryKey
        if (supportingCreatorsLoadedPair == keyPair) return@LaunchedEffect
        supportingCreatorsLoading = true
        supportingCreatorsError = null
        try {
            supportingCreators = api.supportingCreators()
            supportingCreatorsLoadedPair = keyPair
        } catch (c: CancellationException) {
            throw c
        } catch (err: Throwable) {
            supportingCreatorsError = formatUiError(err, resources, R.string.fanbox_error_load_failed)
        } finally {
            supportingCreatorsLoading = false
        }
    }

    fun loadMoreFollowingPosts() {
        if (loadingMore || !hasSession) return
        val nextUrl = followingNextUrl ?: return
        loadingMore = true
        loadMoreFollowingError = null
        scope.launch {
            try {
                val page = api.followingPosts(nextUrl = nextUrl)
                followingPosts = (followingPosts + page.items).distinctBy { it.id }
                followingNextUrl = page.nextUrl
            } catch (c: CancellationException) {
                throw c
            } catch (err: Throwable) {
                val message = formatUiError(err, resources, R.string.fanbox_error_load_failed)
                loadMoreFollowingError = message
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            } finally {
                loadingMore = false
            }
        }
    }

    fun loadMoreSupportingPosts() {
        if (loadingMoreSupporting || !hasSession) return
        val nextUrl = supportingNextUrl ?: return
        loadingMoreSupporting = true
        loadMoreSupportingError = null
        scope.launch {
            try {
                val page = api.supportingPosts(nextUrl = nextUrl)
                supportingPosts = (supportingPosts + page.items).distinctBy { it.id }
                supportingNextUrl = page.nextUrl
            } catch (c: CancellationException) {
                throw c
            } catch (err: Throwable) {
                val message = formatUiError(err, resources, R.string.fanbox_error_load_failed)
                loadMoreSupportingError = message
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            } finally {
                loadingMoreSupporting = false
            }
        }
    }

    // Automatic infinite scroll for each feed.
    LaunchedEffect(homeListState, hasSession, followingNextUrl, loadingMore, loadMoreFollowingError) {
        if (!hasSession || followingNextUrl == null || loadMoreFollowingError != null) return@LaunchedEffect
        snapshotFlow {
            val info = homeListState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - 3
        }.distinctUntilChanged().filter { it }.collect {
            if (!loadingMore && followingNextUrl != null) loadMoreFollowingPosts()
        }
    }

    LaunchedEffect(followingListState, hasSession, followingNextUrl, loadingMore, loadMoreFollowingError) {
        if (!hasSession || followingNextUrl == null || loadMoreFollowingError != null) return@LaunchedEffect
        snapshotFlow {
            val info = followingListState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - 3
        }.distinctUntilChanged().filter { it }.collect {
            if (!loadingMore && followingNextUrl != null) loadMoreFollowingPosts()
        }
    }

    LaunchedEffect(supportingListState, hasSession, supportingNextUrl, loadingMoreSupporting, loadMoreSupportingError) {
        if (!hasSession || supportingNextUrl == null || loadMoreSupportingError != null) return@LaunchedEffect
        snapshotFlow {
            val info = supportingListState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - 3
        }.distinctUntilChanged().filter { it }.collect {
            if (!loadingMoreSupporting && supportingNextUrl != null) loadMoreSupportingPosts()
        }
    }

    val navItems = listOf(
        CouiNavigationItem(
            title = stringResource(R.string.fanbox_nav_home),
            icon = CouiIcons.Outlined.Album,
            selectedIcon = CouiIcons.Filled.Album,
        ),
        CouiNavigationItem(
            title = stringResource(R.string.fanbox_nav_following),
            icon = LucideThin.Users,
            selectedIcon = CouiIcons.Filled.Users,
        ),
        CouiNavigationItem(
            title = stringResource(R.string.fanbox_nav_supporting),
            icon = CouiIcons.Outlined.Favorite,
            selectedIcon = CouiIcons.Filled.Favorite,
        ),
        CouiNavigationItem(
            title = stringResource(R.string.tab_search),
            icon = LucideThin.Search,
            selectedIcon = LucideThin.Search,
        ),
    )

    val visibleRecommendedCreators = remember(recommendedCreators, hideR18) {
        if (hideR18) recommendedCreators.filterNot { it.hasAdultContent } else recommendedCreators
    }
    val mergedHomePosts = remember(hasSession, mergePixivFollowing, followingPosts, pixivFollowingFanboxPosts) {
        val base = if (hasSession) followingPosts else emptyList()
        val extra = if (mergePixivFollowing) pixivFollowingFanboxPosts else emptyList()
        (base + extra)
            .distinctBy { it.id }
            .sortedByDescending { it.publishedAt }
    }

    val activeListState = when (pagerState.currentPage) {
        0 -> homeListState
        1 -> followingListState
        2 -> supportingListState
        else -> searchListState
    }
    val scrollTopVisible by remember(activeListState) {
        derivedStateOf { activeListState.firstVisibleItemIndex >= 3 }
    }
    val navAtStart = if (isRtl) !state.leftHanded else state.leftHanded
    val staticBackdrop = rememberCouiBackdrop()
    val scrollTopAction = if (state.bottomBarScrollToTop) {
        CouiNavigationBarAction(
            icon = LucideThin.ArrowUpToLine,
            contentDescription = stringResource(R.string.action_scroll_to_top),
            visible = scrollTopVisible,
            style = CouiNavigationBarDefaults.coloredActionStyle(dark = effectDark),
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                scope.launch { activeListState.animateScrollToItem(0) }
            },
        )
    } else {
        null
    }
    val fxState = rememberFanboxFxState(state)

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
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                beyondViewportPageCount = 1,
            ) { page ->
                if (page == 3) {
                    FanboxSearchPage(
                        api = api,
                        settings = settings,
                        listState = searchListState,
                        staticBackdrop = staticBackdrop,
                        active = pagerState.currentPage == 3,
                        topPadding = statusTop + 68.dp,
                        bottomPadding = navBottom + 104.dp,
                        onOpenCreator = onOpenCreator,
                        onOpenPost = onOpenPost,
                    )
                    return@HorizontalPager
                }
                val listState = when (page) {
                    0 -> homeListState
                    1 -> followingListState
                    else -> supportingListState
                }
                val overscroll = rememberCouiOverscrollEffect()
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .overscroll(overscroll),
                    contentPadding = PaddingValues(
                        top = statusTop + 72.dp,
                        bottom = navBottom + 104.dp,
                    ),
                ) {
                    when (page) {
                        0 -> {
                            // Single editorial onboarding hero card when unbound (no duplicate card below!).
                            if (!hasSession) {
                                item(key = "onboarding_hero") {
                                    CenteredReadableBox {
                                        FanboxSessionHeroCard(
                                            onBindClick = { webSheetVisible = true },
                                            onManualClick = { manualDialogVisible = true },
                                        )
                                    }
                                }
                            }

                            if (showRecommended && (hasSession || !recommendedGuestBlocked)) {
                                item(key = "recommended_title") {
                                    CenteredReadableBox {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Text(
                                                text = stringResource(R.string.fanbox_section_recommended_creators),
                                                kind = CouiTextKind.GroupTitle,
                                                color = colors.summary,
                                            )
                                            if (recommendedError != null) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(28.dp)
                                                        .clip(CircleShape)
                                                        .softClickable(
                                                            dark = dark,
                                                            shape = CircleShape,
                                                            onClick = {
                                                                api.clearCaches()
                                                                recommendedMetaMap = emptyMap()
                                                                recommendedRetryKey++
                                                            },
                                                        ),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Icon(
                                                        imageVector = LucideThin.RotateCcw,
                                                        contentDescription = stringResource(R.string.action_retry),
                                                        tint = colors.accent,
                                                        modifier = Modifier.size(15.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                when {
                                    recommendedLoading && recommendedCreators.isEmpty() -> {
                                        item(key = "recommended_loading") {
                                            CenteredReadableBox {
                                                LazyRow(
                                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                ) {
                                                    items(3) {
                                                        FanboxRecommendedCardSkeleton()
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    recommendedError != null && recommendedCreators.isEmpty() -> {
                                        item(key = "recommended_error") {
                                            CenteredReadableBox {
                                                RetryErrorState(
                                                    error = recommendedError,
                                                    onRetry = { recommendedRetryKey++ },
                                                    backdrop = errorBackdrop,
                                                    fillScreen = false,
                                                    fallbackMessage = stringResource(R.string.fanbox_error_load_failed),
                                                )
                                            }
                                        }
                                    }
                                    visibleRecommendedCreators.isEmpty() -> {
                                        item(key = "recommended_empty") {
                                            CenteredReadableBox {
                                                FanboxEmptyCard(
                                                    message = stringResource(R.string.fanbox_empty_creators),
                                                )
                                            }
                                        }
                                    }
                                    else -> {
                                        item(key = "recommended_row") {
                                            CenteredReadableBox {
                                                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                                                    val cardWidth = ((maxWidth - 32.dp - 10.dp - 14.dp) / 2f)
                                                        .coerceIn(152.dp, 224.dp)
                                                    LazyRow(
                                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                    ) {
                                                        items(visibleRecommendedCreators, key = { it.creatorId }) { creator ->
                                                            FanboxRecommendedCreatorCard(
                                                                creator = creator,
                                                                meta = recommendedMetaMap[creator.creatorId],
                                                                cardWidth = cardWidth,
                                                                onClick = { onOpenCreator(creator.creatorId) },
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            item(key = "home_posts_title") {
                                CenteredReadableBox {
                                    Text(
                                        text = stringResource(R.string.fanbox_section_following_posts),
                                        kind = CouiTextKind.GroupTitle,
                                        color = colors.summary,
                                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 6.dp),
                                    )
                                }
                            }

                            when {
                                (followingLoading || pixivFanboxLoading) && mergedHomePosts.isEmpty() -> {
                                    item(key = "home_posts_loading") {
                                        CenteredReadableBox {
                                            FanboxPostFeedLoading()
                                        }
                                    }
                                }
                                hasSession && followingError != null && mergedHomePosts.isEmpty() -> {
                                    item(key = "home_posts_error") {
                                        CenteredReadableBox {
                                            RetryErrorState(
                                                error = followingError,
                                                onRetry = { followingRetryKey++ },
                                                backdrop = errorBackdrop,
                                                fillScreen = false,
                                                fallbackMessage = stringResource(R.string.fanbox_error_load_failed),
                                            )
                                        }
                                    }
                                }
                                mergedHomePosts.isEmpty() -> {
                                    item(key = "home_posts_empty") {
                                        CenteredReadableBox {
                                            FanboxEmptyCard(
                                                message = stringResource(R.string.fanbox_empty_posts),
                                            )
                                        }
                                    }
                                }
                                else -> {
                                    items(mergedHomePosts, key = { "home_${it.id}" }) { post ->
                                        CenteredReadableBox {
                                            FanboxPostCard(
                                                post = post,
                                                showCreator = true,
                                                onClick = { onOpenPost(post.id) },
                                                onCreatorClick = {
                                                    if (post.creatorId.isNotBlank()) {
                                                        onOpenCreator(post.creatorId)
                                                    }
                                                },
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                                            )
                                        }
                                    }
                                    if (hasSession && followingNextUrl != null) {
                                        item(key = "home_load_more") {
                                            CenteredReadableBox {
                                                FanboxPaginationFooter(
                                                    loading = loadingMore,
                                                    error = loadMoreFollowingError,
                                                    onLoadMore = ::loadMoreFollowingPosts,
                                                )
                                            }
                                        }
                                    } else {
                                        item(key = "home_end") {
                                            CenteredReadableBox {
                                                FanboxEndFooter()
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        1 -> {
                            if (!hasSession) {
                                item(key = "following_bind_prompt") {
                                    CenteredReadableBox {
                                        FanboxBindPromptCard(
                                            title = stringResource(R.string.fanbox_following_bind_prompt_title),
                                            summary = stringResource(R.string.fanbox_following_bind_prompt_summary),
                                            onBindClick = { webSheetVisible = true },
                                            onManualClick = { manualDialogVisible = true },
                                            modifier = Modifier.padding(top = 8.dp),
                                        )
                                    }
                                }
                            } else {
                                // Always emit the ribbon item at index 0 so async creator loading never shifts LazyColumn's scroll anchor above the top bar.
                                item(key = "following_creators_ribbon") {
                                    if (followingCreators.isNotEmpty() || followingCreatorsLoading || followingCreatorsError != null) {
                                        CenteredReadableBox {
                                            FanboxCreatorRibbonSection(
                                                title = if (followingCreators.isNotEmpty()) {
                                                    stringResource(
                                                        R.string.fanbox_section_following_creators,
                                                        followingCreators.size,
                                                    )
                                                } else {
                                                    stringResource(R.string.fanbox_nav_following)
                                                },
                                                creators = followingCreators,
                                                loading = followingCreatorsLoading,
                                                error = followingCreatorsError,
                                                ringColor = colors.accent.copy(alpha = 0.55f),
                                                onRetry = {
                                                    followingCreatorsLoadedPair = null
                                                    followingCreatorsRetryKey++
                                                },
                                                onOpenCreator = onOpenCreator,
                                            )
                                        }
                                    }
                                }

                                item(key = "following_posts_header") {
                                    CenteredReadableBox {
                                        Text(
                                            text = stringResource(R.string.fanbox_section_following_posts),
                                            kind = CouiTextKind.GroupTitle,
                                            color = colors.summary,
                                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 6.dp),
                                        )
                                    }
                                }

                                when {
                                    followingLoading && followingPosts.isEmpty() -> {
                                        item(key = "following_loading") {
                                            CenteredReadableBox { FanboxPostFeedLoading() }
                                        }
                                    }
                                    followingError != null && followingPosts.isEmpty() -> {
                                        item(key = "following_error") {
                                            CenteredReadableBox {
                                                RetryErrorState(
                                                    error = followingError,
                                                    onRetry = { followingRetryKey++ },
                                                    backdrop = errorBackdrop,
                                                    fillScreen = false,
                                                    fallbackMessage = stringResource(R.string.fanbox_error_load_failed),
                                                )
                                            }
                                        }
                                    }
                                    followingPosts.isEmpty() -> {
                                        item(key = "following_empty") {
                                            CenteredReadableBox {
                                                FanboxEmptyCard(message = stringResource(R.string.fanbox_empty_posts))
                                            }
                                        }
                                    }
                                    else -> {
                                        items(followingPosts, key = { "following_${it.id}" }) { post ->
                                            CenteredReadableBox {
                                                FanboxPostCard(
                                                    post = post,
                                                    showCreator = true,
                                                    onClick = { onOpenPost(post.id) },
                                                    onCreatorClick = {
                                                        if (post.creatorId.isNotBlank()) {
                                                            onOpenCreator(post.creatorId)
                                                        }
                                                    },
                                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                                                )
                                            }
                                        }
                                        if (followingNextUrl != null) {
                                            item(key = "following_load_more") {
                                                CenteredReadableBox {
                                                    FanboxPaginationFooter(
                                                        loading = loadingMore,
                                                        error = loadMoreFollowingError,
                                                        onLoadMore = ::loadMoreFollowingPosts,
                                                    )
                                                }
                                            }
                                        } else {
                                            item(key = "following_end") {
                                                CenteredReadableBox { FanboxEndFooter() }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        else -> {
                            if (!hasSession) {
                                item(key = "supporting_bind_prompt") {
                                    CenteredReadableBox {
                                        FanboxBindPromptCard(
                                            title = stringResource(R.string.fanbox_supporting_bind_prompt_title),
                                            summary = stringResource(R.string.fanbox_supporting_bind_prompt_summary),
                                            onBindClick = { webSheetVisible = true },
                                            onManualClick = { manualDialogVisible = true },
                                            modifier = Modifier.padding(top = 8.dp),
                                        )
                                    }
                                }
                            } else {
                                // Always emit the ribbon item at index 0 so async creator loading never shifts LazyColumn's scroll anchor above the top bar.
                                item(key = "supporting_creators_ribbon") {
                                    if (supportingCreators.isNotEmpty() || supportingCreatorsLoading || supportingCreatorsError != null) {
                                        CenteredReadableBox {
                                            FanboxCreatorRibbonSection(
                                                title = if (supportingCreators.isNotEmpty()) {
                                                    stringResource(
                                                        R.string.fanbox_section_supporting_creators,
                                                        supportingCreators.size,
                                                    )
                                                } else {
                                                    stringResource(R.string.fanbox_nav_supporting)
                                                },
                                                creators = supportingCreators,
                                                loading = supportingCreatorsLoading,
                                                error = supportingCreatorsError,
                                                ringColor = FanboxGoldChipColor,
                                                onRetry = {
                                                    supportingCreatorsLoadedPair = null
                                                    supportingCreatorsRetryKey++
                                                },
                                                onOpenCreator = onOpenCreator,
                                            )
                                        }
                                    }
                                }

                                item(key = "supporting_posts_header") {
                                    CenteredReadableBox {
                                        Text(
                                            text = stringResource(R.string.fanbox_section_following_posts),
                                            kind = CouiTextKind.GroupTitle,
                                            color = colors.summary,
                                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 6.dp),
                                        )
                                    }
                                }

                                when {
                                    supportingLoading && supportingPosts.isEmpty() -> {
                                        item(key = "supporting_loading") {
                                            CenteredReadableBox { FanboxPostFeedLoading() }
                                        }
                                    }
                                    supportingError != null && supportingPosts.isEmpty() -> {
                                        item(key = "supporting_error") {
                                            CenteredReadableBox {
                                                RetryErrorState(
                                                    error = supportingError,
                                                    onRetry = { supportingRetryKey++ },
                                                    backdrop = errorBackdrop,
                                                    fillScreen = false,
                                                    fallbackMessage = stringResource(R.string.fanbox_error_load_failed),
                                                )
                                            }
                                        }
                                    }
                                    supportingPosts.isEmpty() -> {
                                        item(key = "supporting_empty") {
                                            CenteredReadableBox {
                                                FanboxEmptyCard(message = stringResource(R.string.fanbox_empty_posts))
                                            }
                                        }
                                    }
                                    else -> {
                                        items(supportingPosts, key = { "supporting_${it.id}" }) { post ->
                                            CenteredReadableBox {
                                                FanboxPostCard(
                                                    post = post,
                                                    showCreator = true,
                                                    onClick = { onOpenPost(post.id) },
                                                    onCreatorClick = {
                                                        if (post.creatorId.isNotBlank()) {
                                                            onOpenCreator(post.creatorId)
                                                        }
                                                    },
                                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                                                )
                                            }
                                        }
                                        if (supportingNextUrl != null) {
                                            item(key = "supporting_load_more") {
                                                CenteredReadableBox {
                                                    FanboxPaginationFooter(
                                                        loading = loadingMoreSupporting,
                                                        error = loadMoreSupportingError,
                                                        onLoadMore = ::loadMoreSupportingPosts,
                                                    )
                                                }
                                            }
                                        } else {
                                            item(key = "supporting_end") {
                                                CenteredReadableBox { FanboxEndFooter() }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        val settingsAnchor = rememberControlAnchor("fanbox_settings", 20.dp)
        SecondaryTopBar(
            title = stringResource(R.string.fanbox_title),
            backdrop = backdrop,
            onBack = onBack,
            afterTitle = {
                FanboxSessionStatusPill(
                    bound = hasSession,
                    dark = dark,
                    modifier = Modifier.controlSource(settingsAnchor, colors.card),
                    onClick = { settingsAnchor.withMotion(onOpenSettings) },
                )
            },
            trailing = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (pagerState.currentPage != 3) {
                        CircleTopBarButton(
                            icon = LucideThin.RotateCcw,
                            contentDescription = stringResource(R.string.fanbox_refresh),
                            onClick = ::triggerRefreshActiveTab,
                            backdrop = backdrop,
                            dark = dark,
                            blurRadius = 20f,
                            modifier = Modifier.graphicsLayer { rotationZ = -refreshSpin.value },
                        )
                    }
                    CircleTopBarButton(
                        icon = CouiIcons.Outlined.Setting,
                        contentDescription = stringResource(R.string.fanbox_settings_title),
                        onClick = { settingsAnchor.withMotion(onOpenSettings) },
                        backdrop = backdrop,
                        dark = dark,
                        blurRadius = 20f,
                        modifier = Modifier.controlSource(settingsAnchor, colors.card),
                    )
                }
            },
        )

        val navBarSlot: @Composable BoxScope.() -> Unit = {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = navBottom + 8.dp)
                    .motionBar(top = false, role = BarRole.Capsule),
            ) {
                NavigationBar(
                    backdrop = backdrop,
                    items = navItems,
                    selectedIndex = pagerState.targetPage,
                    showSelectionIndicator = false,
                    pagerState = pagerState,
                    hapticFeedbackEnabled = state.touchHaptics,
                    leftAction = if (navAtStart) scrollTopAction else null,
                    rightAction = if (!navAtStart) scrollTopAction else null,
                    onSelection = { index ->
                        if (pagerState.currentPage == index) {
                            scope.launch { activeListState.animateScrollToItem(0) }
                        } else {
                            scope.launch { pagerState.animateScrollToPage(index) }
                        }
                    },
                )
            }
        }

        if (isLandscapeSplit) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                if (!navAtStart) Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    navBarSlot()
                }
                if (navAtStart) Spacer(Modifier.weight(1f))
            }
        } else {
            navBarSlot()
        }
    }

    // Permanently composed session bind overlays.
    FanboxSessionBindOverlay(
        webSheetVisible = webSheetVisible,
        onDismissWebSheet = { webSheetVisible = false },
        manualDialogVisible = manualDialogVisible,
        onDismissManualDialog = { manualDialogVisible = false },
        onOpenManualDialog = { manualDialogVisible = true },
        api = api,
        settings = settings,
        pixivApi = pixivApi,
        onBoundSuccess = {
            api.clearCaches()
            resetFeeds()
            reloadKey++
        },
    )
    }
}

@Composable
private fun FanboxSessionStatusPill(
    bound: Boolean,
    dark: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = CouiPageDefaults.themeColors()
    val bg = if (bound) fanboxGoldContainerColor(dark) else colors.divider
    val contentColor = if (bound) fanboxGoldTextColor(dark) else colors.summary
    val dotColor = if (bound) Color(0xFFFFB238) else colors.summary.copy(alpha = 0.65f)
    Row(
        modifier = modifier
            .clip(CouiCapsuleShape)
            .background(bg, CouiCapsuleShape)
            .softClickable(dark = dark, shape = CouiCapsuleShape, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        BasicText(
            text = stringResource(if (bound) R.string.fanbox_status_bound else R.string.fanbox_status_guest),
            style = TextStyle(
                color = contentColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            ),
            maxLines = 1,
        )
    }
}

@Composable
private fun FanboxSessionHeroCard(
    onBindClick: () -> Unit,
    onManualClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val ambientGlow = if (dark) Color(0x28FFB238) else Color(0x22FFB238)
    val borderColor = if (dark) Color(0x28FFC15E) else Color(0x28E58E00)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(FanboxCardShape)
            .background(colors.card, FanboxCardShape)
            .background(
                brush = Brush.radialGradient(
                    colors = listOf(ambientGlow, Color.Transparent),
                    center = Offset(120f, 0f),
                    radius = 520f,
                ),
                shape = FanboxCardShape,
            )
            .border(0.75.dp, borderColor, FanboxCardShape),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(fanboxGoldContainerColor(dark)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = CouiIcons.Filled.Lock,
                        contentDescription = null,
                        tint = fanboxGoldTextColor(dark),
                        modifier = Modifier.size(19.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.fanbox_session_onboarding_title),
                        kind = CouiTextKind.ItemTitle,
                        color = colors.title,
                    )
                    Text(
                        text = stringResource(R.string.fanbox_session_onboarding_summary),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PrimaryButton(
                    text = stringResource(R.string.fanbox_bind_session),
                    onClick = onBindClick,
                    modifier = Modifier.weight(1f),
                )
                SecondaryButton(
                    text = stringResource(R.string.fanbox_manual_paste_short),
                    onClick = onManualClick,
                )
            }
        }
    }
}

@Composable
private fun FanboxBindPromptCard(
    title: String,
    summary: String,
    onBindClick: () -> Unit,
    onManualClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val borderColor = if (dark) Color(0x1FFFFFFF) else Color(0x12000000)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(FanboxCardShape)
            .background(colors.card, FanboxCardShape)
            .border(0.5.dp, borderColor, FanboxCardShape)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = title,
            kind = CouiTextKind.ItemTitle,
            color = colors.title,
        )
        Text(
            text = summary,
            kind = CouiTextKind.ItemSummary,
            color = colors.summary,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PrimaryButton(
                text = stringResource(R.string.fanbox_bind_session),
                onClick = onBindClick,
                modifier = Modifier.weight(1f),
            )
            SecondaryButton(
                text = stringResource(R.string.fanbox_manual_paste_short),
                onClick = onManualClick,
            )
        }
    }
}

@Composable
private fun FanboxCreatorRibbonSection(
    title: String,
    creators: List<FanboxCreator>,
    loading: Boolean,
    error: String?,
    ringColor: Color,
    onRetry: () -> Unit,
    onOpenCreator: (String) -> Unit,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 4.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                kind = CouiTextKind.GroupTitle,
                color = colors.summary,
            )
            if (error != null) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .softClickable(dark = dark, shape = CircleShape, onClick = onRetry),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = LucideThin.RotateCcw,
                        contentDescription = stringResource(R.string.action_retry),
                        tint = colors.accent,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }
        when {
            loading && creators.isEmpty() -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    val placeholder = CouiTheme.colorScheme.outlineVariant
                    repeat(5) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.width(64.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(CircleShape)
                                    .background(placeholder),
                            )
                            Box(
                                modifier = Modifier
                                    .width(44.dp)
                                    .height(10.dp)
                                    .clip(CircleShape)
                                    .background(placeholder),
                            )
                        }
                    }
                }
            }
            creators.isNotEmpty() -> {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(creators, key = { it.creatorId }) { creator ->
                        val ribbonAnchor = rememberControlAnchor("fanbox_ribbon_${creator.creatorId}", 18.dp)
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .width(68.dp)
                                .clip(FanboxCompactCardShape)
                                .controlSource(ribbonAnchor, colors.background)
                                .softClickable(
                                    dark = dark,
                                    shape = FanboxCompactCardShape,
                                    onClick = { ribbonAnchor.withMotion { onOpenCreator(creator.creatorId) } },
                                )
                                .padding(vertical = 4.dp, horizontal = 2.dp),
                        ) {
                            AuthorAvatar(
                                avatarUrl = creator.avatarUrl,
                                size = 54.dp,
                                ringWidth = 2.dp,
                                ringColor = ringColor,
                                placeholderColor = colors.card,
                            )
                            BasicText(
                                text = creator.name.ifBlank { "@${creator.creatorId}" },
                                style = TextStyle(
                                    color = colors.title,
                                    fontSize = 11.5.sp,
                                    lineHeight = 14.sp,
                                    fontWeight = FontWeight.Medium,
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
        }
    }
}

@Composable
internal fun FanboxCompactTagPill(
    text: String,
    backgroundColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    val pillHeight = with(LocalDensity.current) { 7.dp + 13.sp.toDp() }
    Box(
        modifier = modifier
            .height(pillHeight)
            .clip(FanboxCompactTagShape)
            .background(backgroundColor, FanboxCompactTagShape)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = text,
            style = TextStyle(
                color = contentColor,
                fontSize = 10.5.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight.SemiBold,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FanboxRecommendedCardSkeleton() {
    val colors = CouiPageDefaults.themeColors()
    val placeholder = CouiTheme.colorScheme.outlineVariant
    val cardHeight = with(androidx.compose.ui.platform.LocalDensity.current) {
        182.dp + 44.sp.toDp()
    }
    Column(
        modifier = Modifier
            .width(164.dp)
            .height(cardHeight)
            .clip(FanboxCompactCardShape)
            .background(colors.card, FanboxCompactCardShape),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(108.dp)
                .background(placeholder),
        )
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.75f)
                    .height(14.dp)
                    .clip(CircleShape)
                    .background(placeholder),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.50f)
                    .height(11.dp)
                    .clip(CircleShape)
                    .background(placeholder),
            )
            Box(
                modifier = Modifier
                    .width(56.dp)
                    .height(18.dp)
                    .clip(FanboxCompactTagShape)
                    .background(placeholder),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FanboxRecommendedCreatorCard(
    creator: FanboxCreator,
    meta: FanboxCreatorCardMeta?,
    cardWidth: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val displayName = creator.name.ifBlank { "@${creator.creatorId}" }
    val resolvedCoverUrl = creator.coverUrl.ifBlank { meta?.fallbackCoverUrl.orEmpty() }
    val placeholderBg = colors.accent
        .copy(alpha = if (dark) 0.16f else 0.10f)
        .compositeOver(colors.card)
    val cardSurface = colors.card.compositeOver(colors.background)
    val borderColor = if (dark) Color(0x18FFFFFF) else Color(0x10000000)
    val cardHeight = with(androidx.compose.ui.platform.LocalDensity.current) {
        182.dp + 44.sp.toDp()
    }
    val recAnchor = rememberControlAnchor("fanbox_rec_${creator.creatorId}", 18.dp)
    Column(
        modifier = modifier
            .width(cardWidth)
            .height(cardHeight)
            .clip(FanboxCompactCardShape)
            .background(colors.card, FanboxCompactCardShape)
            .border(0.5.dp, borderColor, FanboxCompactCardShape)
            .controlSource(recAnchor, colors.card)
            .softClickable(dark = dark, shape = FanboxCompactCardShape) {
                recAnchor.withMotion(onClick)
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(128.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(108.dp)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                placeholderBg,
                                fanboxGoldContainerColor(dark).compositeOver(colors.card),
                            ),
                        ),
                    ),
            ) {
                if (resolvedCoverUrl.isNotBlank()) {
                    RetryableImage(
                        url = resolvedCoverUrl,
                        contentDescription = displayName,
                        contentScale = ContentScale.Crop,
                        darkPlaceholder = dark,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(30.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, cardSurface.copy(alpha = 0.28f)),
                            ),
                        ),
                )
            }

            AuthorAvatar(
                avatarUrl = creator.avatarUrl,
                size = 46.dp,
                ringWidth = 2.5.dp,
                ringColor = colors.card,
                placeholderColor = colors.background,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 10.dp),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            BasicText(
                text = displayName,
                style = TextStyle(
                    color = colors.title,
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "@${creator.creatorId}",
                kind = CouiTextKind.ItemSummary,
                color = colors.summary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.weight(1f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val minPlanFee = meta?.minPlanFee
                if (meta == null) {
                    Box(
                        modifier = Modifier
                            .width(48.dp)
                            .height(17.dp)
                            .clip(FanboxCompactTagShape)
                            .background(CouiTheme.colorScheme.outlineVariant),
                    )
                } else {
                    if (minPlanFee != null) {
                        val fx = LocalFanboxFx.current
                        val convertedFee = fx.formatConverted(minPlanFee)
                        val feeLabel = if (convertedFee != null) {
                            stringResource(R.string.fanbox_fx_fee_min_fmt, convertedFee)
                        } else {
                            stringResource(R.string.fanbox_creator_min_fee_fmt, minPlanFee)
                        }
                        FanboxCompactTagPill(
                            text = feeLabel,
                            backgroundColor = fanboxGoldContainerColor(dark),
                            contentColor = fanboxGoldTextColor(dark),
                        )
                    }
                    if (creator.hasAdultContent) {
                        FanboxCompactTagPill(
                            text = stringResource(R.string.fanbox_creator_r18_badge),
                            backgroundColor = fanboxRedContainerColor(dark),
                            contentColor = fanboxRedTextColor(dark),
                        )
                    } else if (meta.hasFreePreview) {
                        FanboxCompactTagPill(
                            text = stringResource(R.string.fanbox_creator_free_preview_badge),
                            backgroundColor = fanboxBlueContainerColor(dark),
                            contentColor = fanboxBlueTextColor(dark),
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun FanboxBadgePill(
    text: String,
    backgroundColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    shape: Shape = CouiCapsuleShape,
) {
    val pillHeight = with(LocalDensity.current) { 8.dp + 13.sp.toDp() }
    Box(
        modifier = modifier
            .height(pillHeight)
            .clip(shape)
            .background(backgroundColor, shape)
            .padding(horizontal = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = text,
            style = TextStyle(
                color = contentColor,
                fontSize = 11.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight.SemiBold,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun FanboxFeePill(
    feeRequired: Int,
    modifier: Modifier = Modifier,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val fx = LocalFanboxFx.current
    val isFree = feeRequired <= 0
    val label = if (isFree) {
        stringResource(R.string.fanbox_post_free)
    } else {
        val converted = fx.formatConverted(feeRequired)
        if (converted != null) {
            stringResource(R.string.fanbox_fx_fee_above_fmt, converted)
        } else {
            stringResource(R.string.fanbox_post_fee_fmt, feeRequired)
        }
    }
    FanboxBadgePill(
        text = label,
        backgroundColor = if (isFree) colors.divider else fanboxGoldContainerColor(dark),
        contentColor = if (isFree) colors.summary else fanboxGoldTextColor(dark),
        modifier = modifier,
        shape = FanboxCompactTagShape,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FanboxPostCard(
    post: FanboxPostSummary,
    showCreator: Boolean,
    onClick: () -> Unit,
    onCreatorClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val dateText = formatFanboxDate(post.publishedAt)
    val typeLabel = fanboxPostTypeLabel(post.type)
    val borderColor = if (dark) Color(0x16FFFFFF) else Color(0x0E000000)

    val postAnchor = rememberControlAnchor("fanbox_post_${post.id}", 20.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(FanboxCardShape)
            .background(colors.card, FanboxCardShape)
            .border(0.5.dp, borderColor, FanboxCardShape)
            .controlSource(postAnchor, colors.card)
            .softClickable(dark = dark, shape = FanboxCardShape) {
                postAnchor.withMotion(onClick)
            },
    ) {
        if (post.coverUrl.isNotBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),
            ) {
                RetryableImage(
                    url = post.coverUrl,
                    contentDescription = post.title,
                    contentScale = ContentScale.Crop,
                    darkPlaceholder = dark,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0x55000000), Color.Transparent),
                            ),
                        ),
                )
                if (typeLabel != null) {
                    val typeIcon = when (post.type.lowercase(Locale.ROOT)) {
                        "image" -> LucideThin.Image
                        "file" -> LucideThin.Paperclip
                        "text" -> LucideThin.FileText
                        else -> LucideThin.Layers
                    }
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                            .clip(FanboxCompactTagShape)
                            .background(Color(0x9E111418), FanboxCompactTagShape)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = typeIcon,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.92f),
                            modifier = Modifier.size(11.dp),
                        )
                        BasicText(
                            text = typeLabel,
                            style = TextStyle(
                                color = Color.White.copy(alpha = 0.94f),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                            maxLines = 1,
                        )
                    }
                }
                if (post.isRestricted) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                            .clip(FanboxCompactTagShape)
                            .background(Color(0xC2111418), FanboxCompactTagShape)
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = CouiIcons.Filled.Lock,
                            contentDescription = null,
                            tint = Color(0xFFFFC15E),
                            modifier = Modifier.size(12.dp),
                        )
                        val fx = LocalFanboxFx.current
                        BasicText(
                            text = if (post.feeRequired > 0) {
                                val converted = fx.formatConverted(post.feeRequired)
                                if (converted != null) {
                                    stringResource(R.string.fanbox_fx_fee_above_fmt, converted)
                                } else {
                                    stringResource(R.string.fanbox_post_fee_fmt, post.feeRequired)
                                }
                            } else {
                                stringResource(R.string.fanbox_post_restricted_title)
                            },
                            style = TextStyle(
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (showCreator && (post.creatorName.isNotBlank() || post.creatorId.isNotBlank())) {
                val postCreatorAnchor = if (onCreatorClick != null) {
                    rememberControlAnchor("fanbox_post_creator_${post.id}_${post.creatorId}", 16.dp)
                } else {
                    null
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .let { base ->
                            if (onCreatorClick != null) {
                                base
                                    .clip(CouiCapsuleShape)
                                    .controlSource(postCreatorAnchor, colors.card)
                                    .softClickable(dark = dark, shape = CouiCapsuleShape) {
                                        postCreatorAnchor.withMotion(onCreatorClick)
                                    }
                            } else {
                                base
                            }
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AuthorAvatar(
                        avatarUrl = post.creatorAvatarUrl,
                        size = 26.dp,
                        ringWidth = 0.dp,
                        ringColor = Color.Transparent,
                        placeholderColor = colors.divider,
                    )
                    Text(
                        text = post.creatorName.ifBlank { "@${post.creatorId}" },
                        kind = CouiTextKind.ItemSummary,
                        color = colors.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (dateText.isNotBlank()) {
                        Text(
                            text = "· $dateText",
                            kind = CouiTextKind.ItemSummary,
                            color = colors.summary,
                            maxLines = 1,
                        )
                    }
                }
            } else if (dateText.isNotBlank() || typeLabel != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (typeLabel != null && post.coverUrl.isBlank()) {
                        FanboxCompactTagPill(
                            text = typeLabel,
                            backgroundColor = colors.divider,
                            contentColor = colors.summary,
                        )
                    }
                    if (dateText.isNotBlank()) {
                        Text(
                            text = dateText,
                            kind = CouiTextKind.ItemSummary,
                            color = colors.summary,
                            maxLines = 1,
                        )
                    }
                }
            }

            BasicText(
                text = post.title.ifBlank { stringResource(R.string.untitled_work) },
                style = TextStyle(
                    color = colors.title,
                    fontSize = 16.5.sp,
                    lineHeight = 22.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            if (post.excerpt.isNotBlank()) {
                Text(
                    text = post.excerpt,
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FanboxFeePill(feeRequired = post.feeRequired)
                    post.tags.take(2).forEach { tag ->
                        FanboxCompactTagPill(
                            text = "#$tag",
                            backgroundColor = colors.divider,
                            contentColor = colors.summary,
                        )
                    }
                    if (post.isRestricted && post.coverUrl.isBlank()) {
                        Box(
                            modifier = Modifier.height(20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = CouiIcons.Filled.Lock,
                                contentDescription = null,
                                tint = fanboxGoldTextColor(dark),
                                modifier = Modifier.size(13.dp),
                            )
                        }
                    }
                }
                if (post.likeCount > 0 || post.isLiked) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Icon(
                            imageVector = if (post.isLiked) CouiIcons.Filled.Favorite else CouiIcons.Outlined.Favorite,
                            contentDescription = null,
                            tint = if (post.isLiked) Color(0xFFFF4D6A) else colors.summary,
                            modifier = Modifier.size(14.dp),
                        )
                        BasicText(
                            text = post.likeCount.toString(),
                            style = TextStyle(color = colors.summary, fontSize = 12.sp),
                            maxLines = 1,
                        )
                    }
                }
                if (post.commentCount > 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Icon(
                            imageVector = LucideThin.MessageCircle,
                            contentDescription = null,
                            tint = colors.summary,
                            modifier = Modifier.size(14.dp),
                        )
                        BasicText(
                            text = post.commentCount.toString(),
                            style = TextStyle(color = colors.summary, fontSize = 12.sp),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FanboxPostFeedLoading() {
    val colors = CouiPageDefaults.themeColors()
    val placeholder = CouiTheme.colorScheme.outlineVariant
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        repeat(2) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(FanboxCardShape)
                    .background(colors.card, FanboxCardShape),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .background(placeholder),
                )
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(placeholder),
                        )
                        Box(
                            modifier = Modifier
                                .width(96.dp)
                                .height(12.dp)
                                .clip(CircleShape)
                                .background(placeholder),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.82f)
                            .height(16.dp)
                            .clip(CircleShape)
                            .background(placeholder),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.55f)
                            .height(12.dp)
                            .clip(CircleShape)
                            .background(placeholder),
                    )
                }
            }
        }
    }
}

@Composable
internal fun FanboxPaginationFooter(
    loading: Boolean,
    error: String?,
    onLoadMore: () -> Unit,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 18.dp, horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            loading -> ArcLoadingSpinner(
                color = fanboxGoldTextColor(dark),
                size = 24.dp,
                strokeWidth = 2.2.dp,
            )
            error != null -> SecondaryButton(
                text = stringResource(R.string.action_retry),
                onClick = onLoadMore,
            )
            else -> SecondaryButton(
                text = stringResource(R.string.series_load_more),
                onClick = onLoadMore,
            )
        }
    }
}

@Composable
internal fun FanboxEndFooter() {
    val colors = CouiPageDefaults.themeColors()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.search_end),
            kind = CouiTextKind.ItemSummary,
            color = colors.summary,
        )
    }
}

@Composable
internal fun FanboxCreatorRow(
    creator: FanboxCreator,
    onClick: () -> Unit,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    Item(
        onClick = touchAction(action = onClick),
        icon = {
            AuthorAvatar(
                avatarUrl = creator.avatarUrl,
                size = 40.dp,
                ringWidth = 0.dp,
                ringColor = Color.Transparent,
                placeholderColor = colors.divider,
            )
        },
        summary = {
            Text(
                text = "@${creator.creatorId}",
                kind = CouiTextKind.ItemSummary,
                color = colors.summary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailing = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (creator.isSupported) {
                    FanboxBadgePill(
                        text = stringResource(R.string.fanbox_author_supported_badge),
                        backgroundColor = FanboxGoldChipColor,
                        contentColor = Color.White,
                    )
                }
                NextChevron()
            }
        },
    ) {
        Text(
            text = creator.name.ifBlank { "@${creator.creatorId}" },
            kind = CouiTextKind.ItemTitle,
            color = colors.title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun FanboxEmptyCard(
    message: String,
    modifier: Modifier = Modifier,
) {
    val colors = CouiPageDefaults.themeColors()
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .clip(FanboxCardShape)
            .background(colors.card, FanboxCardShape)
            .padding(horizontal = 24.dp, vertical = 36.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = message,
            kind = CouiTextKind.ItemSummary,
            color = colors.summary,
        )
    }
}
