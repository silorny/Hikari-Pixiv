/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui

import moe.huiguang.pixiv.design.components.placeChrome
import android.app.Activity
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.navigation.CouiNavigationBarAction
import com.itos.coui.navigation.CouiNavigationBarDefaults
import com.itos.coui.navigation.CouiNavigationItem
import com.itos.coui.navigation.NavigationBar
import kotlin.math.hypot
import moe.huiguang.pixiv.AppContainer
import moe.huiguang.pixiv.MainLaunchDirective
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.SearchMode
import moe.huiguang.pixiv.data.search.SearchIntentParser
import moe.huiguang.pixiv.design.components.isDarkBackdrop
import moe.huiguang.pixiv.design.components.BarRole
import moe.huiguang.pixiv.design.components.motionBar
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.design.rememberAdaptiveGridColumns
import moe.huiguang.pixiv.design.rememberIsLandscapeSplit
import moe.huiguang.pixiv.nav.PageActivity
import moe.huiguang.pixiv.nav.Route
import moe.huiguang.pixiv.nav.toRoute
import moe.huiguang.pixiv.notifications.AppUpdateCheckWorker
import moe.huiguang.pixiv.notifications.PixivNotificationPollWorker
import moe.huiguang.pixiv.ui.onboarding.FirstLaunchOnboardingScreen
import moe.huiguang.pixiv.ui.onboarding.isReducedMotionEnabled
import moe.huiguang.pixiv.ui.home.HomeScreen
import moe.huiguang.pixiv.ui.home.HomeTopBar
import moe.huiguang.pixiv.ui.home.rememberHomeTabState
import moe.huiguang.pixiv.ui.profile.ProfileTab
import moe.huiguang.pixiv.ui.profile.ProfileTopBar
import moe.huiguang.pixiv.ui.search.SearchTab
import moe.huiguang.pixiv.ui.search.SearchTopBar
import moe.huiguang.pixiv.ui.search.rememberSearchTabState
import moe.huiguang.pixiv.widget.WidgetManagerBridge
import moe.huiguang.pixiv.widget.WidgetRefreshWorker

/**
 * Bottom-tab shell, assembled the same way as the COUI demo:
 *
 * - the bar only owns `selectedIndex`; `page` is a single saveable Int;
 * - only the selected tab is composed, wrapped in a [SaveableStateHolder] so
 *   its input and scroll position survive a switch;
 * - secondary pages are real Activities ([PageActivity]), so this composable
 *   never keeps a back stack and never intercepts back.
 */
private val OnboardingRevealEasing = CubicBezierEasing(0.32f, 0.08f, 0.17f, 1f)

@Composable
fun AppRoot(
    container: AppContainer,
    launchDirective: MainLaunchDirective? = null,
    onLaunchDirectiveConsumed: (MainLaunchDirective) -> Unit = {},
) {
    val context = LocalContext.current
    val settingsState by container.settings.state.collectAsState()

    var showOnboardingOverlay by remember { mutableStateOf(false) }
    var revealOrigin by remember { mutableStateOf<Offset?>(null) }
    var overlayWindowOffset by remember { mutableStateOf(Offset.Zero) }
    val revealProgress = remember { Animatable(0f) }

    LaunchedEffect(showOnboardingOverlay) {
        if (!showOnboardingOverlay) return@LaunchedEffect
        revealProgress.snapTo(0f)
        revealProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 620, easing = OnboardingRevealEasing),
        )
        showOnboardingOverlay = false
        revealOrigin = null
    }

    Box(Modifier.fillMaxSize()) {
        // Defer composing tabs/HomeScreen until consent is granted so zero network
        // requests fire before the user agrees to the privacy notice.
        if (settingsState.welcomeAccepted) {
            val shellScale = if (showOnboardingOverlay) {
                0.96f + 0.04f * revealProgress.value
            } else {
                1f
            }
            AppMainShell(
                container = container,
                revealScale = shellScale,
                launchDirective = launchDirective,
                onLaunchDirectiveConsumed = onLaunchDirectiveConsumed,
            )
        }

        if (!settingsState.welcomeAccepted || showOnboardingOverlay) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { overlayWindowOffset = it.positionInWindow() }
                    .then(
                        if (showOnboardingOverlay) {
                            Modifier
                                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                .drawWithContent {
                                    drawContent()
                                    val t = revealProgress.value.coerceIn(0f, 1f)
                                    if (t > 0f) {
                                        val rawOrigin = revealOrigin
                                        val center = if (rawOrigin != null && rawOrigin.isSpecified) {
                                            rawOrigin - overlayWindowOffset
                                        } else {
                                            Offset(size.width / 2f, size.height / 2f)
                                        }
                                        val edge = 48.dp.toPx()
                                        val maxR = hypot(
                                            maxOf(center.x, size.width - center.x),
                                            maxOf(center.y, size.height - center.y),
                                        ) + edge
                                        val radius = t * maxR
                                        val outer = (radius + edge).coerceAtLeast(1f)
                                        val innerStop = ((radius - edge).coerceAtLeast(0f) / outer).coerceIn(0f, 0.99f)
                                        drawRect(
                                            brush = Brush.radialGradient(
                                                colorStops = arrayOf(
                                                    0f to Color.Black,
                                                    innerStop to Color.Black,
                                                    1f to Color.Transparent,
                                                ),
                                                center = center,
                                                radius = outer,
                                            ),
                                            blendMode = BlendMode.DstOut,
                                        )
                                    }
                                }
                        } else {
                            Modifier
                        },
                    ),
            ) {
                FirstLaunchOnboardingScreen(
                    settings = container.settings,
                    directNetwork = container.directNetwork,
                    apiClient = container.api.client,
                    webDavSyncEngine = container.webDavSyncEngine,
                    staticOverlay = showOnboardingOverlay,
                    onFinish = { openLogin, origin ->
                        val shouldReveal = !openLogin && origin.isSpecified && !isReducedMotionEnabled(context)
                        if (shouldReveal) {
                            revealOrigin = origin
                            showOnboardingOverlay = true
                        }
                        container.settings.setWelcomeAccepted(true)
                        val updated = container.settings.current
                        AppUpdateCheckWorker.syncSchedule(context, updated)
                        PixivNotificationPollWorker.syncSchedule(context, updated)
                        if (WidgetManagerBridge.hasAnyWidgets(context)) {
                            WidgetRefreshWorker.syncSchedule(context)
                            WidgetRefreshWorker.enqueueImmediate(context, forceNetwork = false)
                        }
                        if (openLogin) {
                            PageActivity.open(context, Route.Login)
                        }
                    },
                    onDisagree = { (context as? Activity)?.finishAffinity() },
                )
            }
        }
    }
}

@Composable
private fun AppMainShell(
    container: AppContainer,
    revealScale: Float,
    launchDirective: MainLaunchDirective?,
    onLaunchDirectiveConsumed: (MainLaunchDirective) -> Unit,
) {
    val context = LocalContext.current
    val settingsState by container.settings.state.collectAsState()

    var page by rememberSaveable { mutableIntStateOf(0) }
    val scrollToTopTicks = remember { mutableStateListOf(0, 0, 0) }
    val pageStates = rememberSaveableStateHolder()
    val homeTabState = rememberHomeTabState(container.settings)
    val searchTabState = rememberSearchTabState()
    val profileScrollState = rememberScrollState()
    val colors = CouiPageDefaults.themeColors()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bodyBackdrop = rememberCouiBackdrop()
    val staticBackdrop = rememberCouiBackdrop()
    val contentPadding = PaddingValues(top = statusTop + 64.dp, bottom = navBottom + 88.dp)
    val horizontalInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Horizontal)
    val haptics = LocalHapticFeedback.current
    val latestPage by rememberUpdatedState(page)
    var lastTapAt by remember { mutableLongStateOf(0L) }
    var lastTapTab by remember { mutableIntStateOf(-1) }
    val homeColumns = rememberAdaptiveGridColumns().coerceAtLeast(1)
    var homeScrollTopActive by remember { mutableStateOf(false) }
    var homeAutoScrollingToTop by remember { mutableStateOf(false) }
    val homeShowThreshold = 4 * homeColumns + 1
    val homeHideThreshold = 2 * homeColumns
    LaunchedEffect(homeTabState, homeColumns, homeAutoScrollingToTop) {
        snapshotFlow { homeTabState.gridStates[homeTabState.section].firstVisibleItemIndex }.collect { first ->
            when {
                homeAutoScrollingToTop -> {
                    homeScrollTopActive = false
                    if (first <= 1) homeAutoScrollingToTop = false
                }
                first >= homeShowThreshold -> homeScrollTopActive = true
                first <= homeHideThreshold -> homeScrollTopActive = false
            }
        }
    }
    fun triggerHomeScrollToTop() {
        homeAutoScrollingToTop = true
        homeScrollTopActive = false
        scrollToTopTicks[0] = scrollToTopTicks[0] + 1
    }
    var searchScrollTopActive by remember { mutableStateOf(false) }
    var searchAutoScrollingToTop by remember { mutableStateOf(false) }
    LaunchedEffect(searchTabState, searchAutoScrollingToTop) {
        snapshotFlow { searchTabState.scrollState.firstVisibleItemIndex }.collect { first ->
            when {
                searchAutoScrollingToTop -> {
                    searchScrollTopActive = false
                    if (first <= 1) searchAutoScrollingToTop = false
                }
                first >= 5 -> searchScrollTopActive = true
                first <= 2 -> searchScrollTopActive = false
            }
        }
    }
    fun triggerSearchScrollToTop() {
        searchAutoScrollingToTop = true
        searchScrollTopActive = false
        scrollToTopTicks[1] = scrollToTopTicks[1] + 1
    }
    val open: (Route) -> Unit = { route -> PageActivity.open(context, route) }
    fun submitSearch(rawQuery: String, mode: SearchMode) {
        val intent = SearchIntentParser.parse(rawQuery) ?: return
        val route = intent.toRoute(mode) { text, resolvedMode ->
            container.settings.addSearchHistory(text, resolvedMode)
        }
        open(route)
    }

    LaunchedEffect(launchDirective?.nonce) {
        val directive = launchDirective ?: return@LaunchedEffect
        page = directive.tab.coerceIn(0, 2)
        directive.homeSection?.let { section ->
            homeTabState.section = section
        }
        if (directive.focusSearch && directive.tab == 1) {
            searchTabState.searching = true
            searchTabState.focusPending = true
        }
        onLaunchDirectiveConsumed(directive)
    }

    LaunchedEffect(page) {
        if (page != 1 && searchTabState.searching) {
            searchTabState.searching = false
        }
    }
    BackHandler(page == 1 && searchTabState.searching) {
        searchTabState.searching = false
        searchTabState.focusPending = false
        searchTabState.tokenizedState.clearAll()
    }

    val items = listOf(
        CouiNavigationItem(
            title = stringResource(R.string.tab_home),
            icon = CouiIcons.Outlined.Album,
            selectedIcon = CouiIcons.Filled.Album,
        ),
        CouiNavigationItem(
            title = stringResource(R.string.tab_search),
            icon = CouiIcons.Outlined.Search,
            selectedIcon = CouiIcons.Outlined.Search,
        ),
        CouiNavigationItem(
            title = stringResource(R.string.tab_me),
            icon = CouiIcons.Filled.UserCircle,
            selectedIcon = CouiIcons.Filled.UserCircle,
        ),
    )

    var rootCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var navCapsuleCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val avoidance = (context as? moe.huiguang.pixiv.HikariActivity)?.avoidance

    // Single bodyBackdrop sibling for TopChrome and NavigationBar relying on COUI's
    // native in-window RenderNode dependency tracking, paired with a static flat
    // sibling backdrop for static chrome buttons (e.g. HomeTopBar's More button).
    Box(
        Modifier
            .fillMaxSize()
            .then(
                if (revealScale < 0.999f) {
                    Modifier.graphicsLayer {
                        scaleX = revealScale
                        scaleY = revealScale
                    }
                } else {
                    Modifier
                },
            )
            .background(colors.background)
            .windowInsetsPadding(horizontalInsets)
            .onGloballyPositioned { rootCoords = it }
            .pointerInput(items.size) {
                // Observe double-taps on the NavigationBar's centered capsule from the root
                // Initial pass without adding any pointerInput overlay beside the capsule, so
                // left/right side margins around NavigationBar stay 100% pass-through to feeds
                // while NavigationBar itself continues to receive all taps & horizontal drags.
                val slop = viewConfiguration.touchSlop
                val maxDoubleTapMs = 400L
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (avoidance?.displaced == true) return@awaitEachGesture
                    val root = rootCoords?.takeIf { it.isAttached } ?: return@awaitEachGesture
                    val capsule = navCapsuleCoords?.takeIf { it.isAttached } ?: return@awaitEachGesture
                    val rect = root.localBoundingBoxOf(capsule, clipBounds = false)
                    val downPos = down.position
                    if (!rect.contains(downPos)) return@awaitEachGesture
                    var dragged = false
                    var upPos = downPos
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if ((change.position - downPos).getDistance() > slop) {
                            dragged = true
                        }
                        upPos = change.position
                        if (!change.pressed) break
                    }
                    if (!dragged && rect.width > 0f && rect.contains(upPos)) {
                        val relX = (upPos.x - rect.left) / rect.width
                        val tappedTab = (relX * items.size).toInt().coerceIn(0, items.lastIndex)
                        val current = latestPage
                        if (tappedTab == current) {
                            val now = SystemClock.uptimeMillis()
                            if (lastTapTab == current && now - lastTapAt <= maxDoubleTapMs) {
                                lastTapAt = 0L
                                lastTapTab = -1
                                scrollToTopTicks[current] = scrollToTopTicks[current] + 1
                                if (current == 0) {
                                    homeAutoScrollingToTop = true
                                    homeScrollTopActive = false
                                } else if (current == 1) {
                                    searchAutoScrollingToTop = true
                                    searchScrollTopActive = false
                                }
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            } else {
                                lastTapAt = now
                                lastTapTab = current
                            }
                        } else {
                            lastTapAt = 0L
                            lastTapTab = -1
                        }
                    }
                }
            },
    ) {
        Box(
            Modifier
                .matchParentSize()
                .couiBackdrop(staticBackdrop)
                .background(colors.background),
        )
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(bodyBackdrop)
                .background(colors.background),
        ) {
            pageStates.SaveableStateProvider(page) {
                when (page) {
                    0 -> HomeScreen(
                        padding = contentPadding,
                        api = container.api,
                        settings = container.settings,
                        cache = container.homeFeedCache,
                        tabState = homeTabState,
                        engagement = container.engagement,
                        translation = container.translation,
                        staticBackdrop = staticBackdrop,
                        refreshBackdrop = staticBackdrop,
                        scrollToTopTick = scrollToTopTicks[0],
                        onScrollToTopFinished = { homeAutoScrollingToTop = false },
                        onOpenWork = { item ->
                            open(workOpenRoute(item, container.settings.current.immersiveViewingMask))
                        },
                        onOpenPixivision = { articleId -> open(Route.Pixivision(articleId)) },
                        onLogin = { open(Route.Login) },
                    )

                    1 -> SearchTab(
                        padding = contentPadding,
                        api = container.api,
                        settings = container.settings,
                        tabState = searchTabState,
                        staticBackdrop = staticBackdrop,
                        scrollToTopTick = scrollToTopTicks[1],
                        onScrollToTopFinished = { searchAutoScrollingToTop = false },
                        onSubmitSearch = ::submitSearch,
                        onOpenWork = { kind, id ->
                            open(workOpenRoute(kind, id, container.settings.current.immersiveViewingMask))
                        },
                        onOpenAuthor = { uid -> open(Route.Author(uid)) },
                        onLogin = { open(Route.Login) },
                    )

                    else -> ProfileTab(
                        padding = contentPadding,
                        settings = container.settings,
                        api = container.api,
                        profileCache = container.selfProfileCache,
                        coverCache = container.accountCoverCache,
                        scroll = profileScrollState,
                        staticBackdrop = staticBackdrop,
                        scrollToTopTick = scrollToTopTicks[2],
                        onLogin = { open(Route.Login) },
                        onOpenAccountManagement = { open(Route.AccountManagement) },
                        onOpenSettings = { open(Route.Settings) },
                        onOpenHistory = { open(Route.History) },
                        onOpenWatchedSeries = { open(Route.WatchedSeries) },
                        onOpenBookmarks = { open(Route.Bookmarks) },
                        onOpenTagBookmarks = { open(Route.TagBookmarks(initialTab = 0)) },
                        onOpenContentFilter = { open(Route.ContentFilter) },
                        onOpenFanbox = { open(Route.FanboxHome) },
                        onOpenProfileList = { uid, kind -> open(Route.ProfileList(uid, kind)) },
                        onOpenImagePreview = { url, tag -> open(Route.MediaPreview(url, tag)) },
                        onRefreshCover = { container.refreshActiveAccountCover(forceDownload = true) },
                    )
                }
            }
        }

        val away = avoidance?.displaced == true
        Box(Modifier.placeChrome(top = true)) {
            when (page) {
                0 -> HomeTopBar(
                    tabState = homeTabState,
                    backdrop = bodyBackdrop,
                    staticBackdrop = staticBackdrop,
                    statusTop = statusTop,
                    leftHanded = settingsState.leftHanded,
                    settings = container.settings,
                )
                1 -> SearchTopBar(
                    tabState = searchTabState,
                    hasSearchHistory = settingsState.searchHistory.isNotEmpty(),
                    backdrop = bodyBackdrop,
                    staticBackdrop = staticBackdrop,
                    statusTop = statusTop,
                    onSubmit = ::submitSearch,
                )
                else -> ProfileTopBar(
                    scroll = profileScrollState,
                    backdrop = bodyBackdrop,
                    statusTop = statusTop,
                )
            }
        }

        val isLandscapeSplit = rememberIsLandscapeSplit()
        val isRtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
        val navAtStart = if (isRtl) !settingsState.leftHanded else settingsState.leftHanded
        val effectDark = isDarkBackdrop(colors.background)
        val scrollTopVisible = when (page) {
            0 -> homeScrollTopActive && !homeAutoScrollingToTop
            1 -> !searchTabState.searching && searchScrollTopActive && !searchAutoScrollingToTop
            else -> false
        }
        val scrollTopAction = if (settingsState.bottomBarScrollToTop) {
            CouiNavigationBarAction(
                icon = LucideThin.ArrowUpToLine,
                contentDescription = stringResource(R.string.action_scroll_to_top),
                visible = scrollTopVisible,
                style = CouiNavigationBarDefaults.coloredActionStyle(dark = effectDark),
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    when (page) {
                        0 -> triggerHomeScrollToTop()
                        1 -> triggerSearchScrollToTop()
                    }
                },
            )
        } else {
            null
        }
        val navBarNode: @Composable BoxScope.() -> Unit = {
            val density = LocalDensity.current
            val bottomMargin = if (WindowInsets.tappableElement.getBottom(density) > 0) 0.dp else 8.dp
            val maxMenuWidth = 24.dp + 70.dp * items.size + 8.dp * (items.size - 1)
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
            ) {
                NavigationBar(
                    modifier = Modifier.placeChrome(top = false),
                    backdrop = bodyBackdrop,
                    items = items,
                    selectedIndex = page,
                    hapticFeedbackEnabled = settingsState.touchHaptics,
                    leftAction = if (navAtStart) scrollTopAction else null,
                    rightAction = if (!navAtStart) scrollTopAction else null,
                    onSelection = { index ->
                        if (away) return@NavigationBar
                        if (page != index) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        val navigation = (context as? moe.huiguang.pixiv.HikariActivity)?.artworkMotion
                        if (navigation == null) page = index else navigation.selectTab { page = index }
                    },
                )
                // Layout-only bounds tracker aligned over the center capsule (no pointerInput)
                // so neither left/right side margins nor NavigationBar itself are intercepted.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.tappableElement.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                        .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp + bottomMargin),
                    contentAlignment = Alignment.Center,
                ) {
                    BoxWithConstraints(
                        Modifier
                            .widthIn(max = maxMenuWidth + 136.dp)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        val menuWidth = (maxWidth - 136.dp).coerceAtLeast(0.dp)
                        Box(
                            Modifier
                                .width(menuWidth)
                                .height(56.dp)
                                .motionBar(top = false, role = BarRole.Capsule)
                                .onGloballyPositioned { navCapsuleCoords = it },
                        )
                        if (scrollTopAction?.visible == true) {
                            Box(
                                Modifier.align(
                                    if (settingsState.leftHanded) {
                                        androidx.compose.ui.AbsoluteAlignment.CenterLeft
                                    } else {
                                        androidx.compose.ui.AbsoluteAlignment.CenterRight
                                    },
                                )
                                    .width(56.dp).height(56.dp)
                                    .motionBar(top = false, role = BarRole.Capsule),
                            )
                        }
                    }
                }
            }
        }

        if (isLandscapeSplit) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                if (!navAtStart) {
                    Spacer(Modifier.weight(1f))
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    navBarNode()
                }
                if (navAtStart) {
                    Spacer(Modifier.weight(1f))
                }
            }
        } else {
            navBarNode()
        }
    }
}
