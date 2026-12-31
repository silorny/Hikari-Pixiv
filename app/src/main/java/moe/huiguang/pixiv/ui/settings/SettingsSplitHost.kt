/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.dp
import com.itos.coui.layout.CouiPageDefaults
import moe.huiguang.pixiv.AppContainer
import moe.huiguang.pixiv.design.WindowWidthTier
import moe.huiguang.pixiv.design.rememberAdaptiveLayoutMetrics
import moe.huiguang.pixiv.nav.Route
import moe.huiguang.pixiv.nav.RouteCodec
import moe.huiguang.pixiv.ui.PageContent
import moe.huiguang.pixiv.ui.common.LocalShowSecondaryBackButton

private fun isSettingsDetailRoute(route: Route): Boolean = when (route) {
    Route.Login,
    Route.AccountManagement,
    Route.AccountInfo,
    Route.AppearanceSettings,
    Route.LanguageSettings,
    Route.TranslationSettings,
    Route.TranslationContentScopes,
    Route.TranslationProfiles,
    is Route.TranslationEditor,
    Route.AutomationSettings,
    Route.InteractionSettings,
    Route.ExternalLinksSettings,
    Route.ViewerToolbarSettings,
    Route.ContentFilter,
    Route.QualitySettings,
    Route.ShareFormat,
    Route.DownloadSettings,
    Route.DownloadHistory,
    Route.DownloadNameFormat,
    Route.DownloadFolderRule,
    Route.NotificationSettings,
    Route.BrowseHistorySettings,
    Route.HomeWidgetsSettings,
    Route.StorageManagement,
    Route.WebDavSync,
    Route.NetworkSettings,
    is Route.TagBookmarks,
    Route.About,
    is Route.AboutDoc,
    Route.DeveloperOptions,
    is Route.DevMockPage,
    -> true
    else -> false
}

/**
 * Adaptive host for Settings:
 * - Honors the persisted `legacySettingsLayout` toggle.
 * - Keeps the detail stack hoisted above the orientation branch so rotating from
 *   landscape to portrait preserves any active secondary/tertiary page.
 * - Leaves the right pane blank on landscape/tablet until a secondary page is opened.
 * - Shows a floating back button beside every secondary page title in landscape/tablet.
 */
@Composable
internal fun SettingsSplitHost(
    container: AppContainer,
    onOpen: (Route) -> Unit,
    onBack: () -> Unit,
) {
    val metrics = rememberAdaptiveLayoutMetrics()
    val useTwoPane = metrics.isLandscapeSplit || metrics.widthTier == WindowWidthTier.Expanded
    val colors = CouiPageDefaults.themeColors()
    val state by container.settings.state.collectAsState()

    var encodedStack by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val detailStack = remember(encodedStack) {
        encodedStack.mapNotNull(RouteCodec::decode)
    }
    val rootDetail = detailStack.firstOrNull()
    val activeDetail = detailStack.lastOrNull()

    LaunchedEffect(state.session, rootDetail) {
        if (state.session == null && rootDetail == Route.AccountInfo) {
            encodedStack = emptyList()
        }
    }

    LaunchedEffect(state.legacySettingsLayout) {
        if (state.legacySettingsLayout && encodedStack.isNotEmpty()) {
            encodedStack = emptyList()
        }
    }

    if (state.legacySettingsLayout) {
        LegacySettingsScreen(
            settings = container.settings,
            downloadManager = container.downloadManager,
            storageInspector = container.storageInspector,
            onBack = onBack,
            onSwitchToModern = { container.settings.setLegacySettingsLayout(false) },
            onOpenAbout = { onOpen(Route.About) },
            onClearCaches = { container.clearCaches() },
            onOpenStorageManagement = { onOpen(Route.StorageManagement) },
            onOpenWebDavSync = { onOpen(Route.WebDavSync) },
            onOpenNetworkSettings = { onOpen(Route.NetworkSettings) },
            onOpenLogin = { onOpen(Route.Login) },
            onOpenAccountManagement = { onOpen(Route.AccountManagement) },
            onOpenAccountInfo = { onOpen(Route.AccountInfo) },
            onOpenContentFilter = { onOpen(Route.ContentFilter) },
            onOpenBlockedTags = { onOpen(Route.TagBookmarks(initialTab = 1)) },
            onOpenQualitySettings = { onOpen(Route.QualitySettings) },
            onOpenShareFormat = { onOpen(Route.ShareFormat) },
            onOpenDownloadSettings = { onOpen(Route.DownloadSettings) },
            onOpenNotificationSettings = { onOpen(Route.NotificationSettings) },
            onOpenBrowseHistorySettings = { onOpen(Route.BrowseHistorySettings) },
            onOpenLanguageSettings = { onOpen(Route.LanguageSettings) },
            onOpenTranslationSettings = { onOpen(Route.TranslationSettings) },
            onOpenAppearanceSettings = { onOpen(Route.AppearanceSettings) },
            onOpenAutomationSettings = { onOpen(Route.AutomationSettings) },
            onOpenViewerToolbarSettings = { onOpen(Route.ViewerToolbarSettings) },
        )
        return
    }

    BackHandler(enabled = detailStack.isNotEmpty()) {
        encodedStack = encodedStack.dropLast(1)
    }

    fun pushDetail(next: Route) {
        if (isSettingsDetailRoute(next)) {
            encodedStack = encodedStack + RouteCodec.encode(next)
        } else {
            onOpen(next)
        }
    }

    fun selectRoot(target: Route) {
        val encoded = RouteCodec.encode(target)
        if (encodedStack.size == 1 && encodedStack[0] == encoded) return
        encodedStack = listOf(encoded)
    }

    if (!useTwoPane) {
        if (activeDetail != null) {
            CompositionLocalProvider(LocalShowSecondaryBackButton provides true) {
                key(RouteCodec.encode(activeDetail)) {
                    PageContent(
                        container = container,
                        route = activeDetail,
                        onOpen = ::pushDetail,
                        onBack = { encodedStack = encodedStack.dropLast(1) },
                    )
                }
            }
        } else {
            SettingsScreen(
                settings = container.settings,
                downloadManager = container.downloadManager,
                storageInspector = container.storageInspector,
                selectedRoute = null,
                inTwoPane = false,
                onBack = onBack,
                onOpenAbout = { onOpen(Route.About) },
                onClearCaches = { container.clearCaches() },
                onOpenStorageManagement = { onOpen(Route.StorageManagement) },
                onOpenWebDavSync = { onOpen(Route.WebDavSync) },
                onOpenNetworkSettings = { onOpen(Route.NetworkSettings) },
                onOpenLogin = { onOpen(Route.Login) },
                onOpenAccountManagement = { onOpen(Route.AccountManagement) },
                onOpenAccountInfo = { onOpen(Route.AccountInfo) },
                onOpenContentFilter = { onOpen(Route.ContentFilter) },
                onOpenBlockedTags = { onOpen(Route.TagBookmarks(initialTab = 1)) },
                onOpenQualitySettings = { onOpen(Route.QualitySettings) },
                onOpenShareFormat = { onOpen(Route.ShareFormat) },
                onOpenDownloadSettings = { onOpen(Route.DownloadSettings) },
                onOpenNotificationSettings = { onOpen(Route.NotificationSettings) },
                onOpenBrowseHistorySettings = { onOpen(Route.BrowseHistorySettings) },
                onOpenHomeWidgetsSettings = { onOpen(Route.HomeWidgetsSettings) },
                onOpenLanguageSettings = { onOpen(Route.LanguageSettings) },
                onOpenTranslationSettings = { onOpen(Route.TranslationSettings) },
                onOpenAppearanceSettings = { onOpen(Route.AppearanceSettings) },
                onOpenAutomationSettings = { onOpen(Route.AutomationSettings) },
                onOpenInteractionSettings = { onOpen(Route.InteractionSettings) },
                onOpenExternalLinksSettings = { onOpen(Route.ExternalLinksSettings) },
                onOpenViewerToolbarSettings = { onOpen(Route.ViewerToolbarSettings) },
            )
        }
        return
    }

    val leftPaneWidth = if (metrics.widthTier == WindowWidthTier.Expanded) {
        (metrics.windowSize.width * 0.36f).coerceIn(320.dp, 380.dp)
    } else {
        (metrics.windowSize.width * 0.40f).coerceIn(268.dp, 340.dp)
    }

    Row(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
    ) {
        Box(
            Modifier
                .width(leftPaneWidth)
                .fillMaxHeight()
                .clipToBounds(),
        ) {
            SettingsScreen(
                settings = container.settings,
                downloadManager = container.downloadManager,
                storageInspector = container.storageInspector,
                selectedRoute = rootDetail,
                inTwoPane = true,
                onBack = onBack,
                onOpenAbout = { selectRoot(Route.About) },
                onClearCaches = { container.clearCaches() },
                onOpenStorageManagement = { selectRoot(Route.StorageManagement) },
                onOpenWebDavSync = { selectRoot(Route.WebDavSync) },
                onOpenNetworkSettings = { selectRoot(Route.NetworkSettings) },
                onOpenLogin = { selectRoot(Route.Login) },
                onOpenAccountManagement = { selectRoot(Route.AccountManagement) },
                onOpenAccountInfo = { selectRoot(Route.AccountInfo) },
                onOpenContentFilter = { selectRoot(Route.ContentFilter) },
                onOpenBlockedTags = { selectRoot(Route.TagBookmarks(initialTab = 1)) },
                onOpenQualitySettings = { selectRoot(Route.QualitySettings) },
                onOpenShareFormat = { selectRoot(Route.ShareFormat) },
                onOpenDownloadSettings = { selectRoot(Route.DownloadSettings) },
                onOpenNotificationSettings = { selectRoot(Route.NotificationSettings) },
                onOpenBrowseHistorySettings = { selectRoot(Route.BrowseHistorySettings) },
                onOpenHomeWidgetsSettings = { selectRoot(Route.HomeWidgetsSettings) },
                onOpenLanguageSettings = { selectRoot(Route.LanguageSettings) },
                onOpenTranslationSettings = { selectRoot(Route.TranslationSettings) },
                onOpenAppearanceSettings = { selectRoot(Route.AppearanceSettings) },
                onOpenAutomationSettings = { selectRoot(Route.AutomationSettings) },
                onOpenInteractionSettings = { selectRoot(Route.InteractionSettings) },
                onOpenExternalLinksSettings = { selectRoot(Route.ExternalLinksSettings) },
                onOpenViewerToolbarSettings = { selectRoot(Route.ViewerToolbarSettings) },
            )
        }
        Box(
            Modifier
                .fillMaxHeight()
                .width(0.5.dp)
                .background(colors.divider),
        )
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .background(colors.background)
                .clipToBounds(),
        ) {
            AnimatedContent(
                targetState = encodedStack,
                contentKey = { it.joinToString(">") },
                label = "settingsDetailPane",
                transitionSpec = {
                    val transition = when {
                        initialState.isEmpty() && targetState.isNotEmpty() -> {
                            (slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { it } togetherWith
                                ExitTransition.None)
                                .apply { targetContentZIndex = 1f }
                        }
                        initialState.isNotEmpty() && targetState.isEmpty() -> {
                            (EnterTransition.None togetherWith
                                slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { it })
                                .apply { targetContentZIndex = -1f }
                        }
                        targetState.size > initialState.size -> {
                            (slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { it } togetherWith
                                slideOutHorizontally(tween(300, easing = FastOutSlowInEasing)) { -it / 4 })
                                .apply { targetContentZIndex = targetState.size.toFloat() }
                        }
                        targetState.size < initialState.size -> {
                            (slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { -it / 4 } togetherWith
                                slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { it })
                                .apply { targetContentZIndex = targetState.size.toFloat() }
                        }
                        else -> {
                            (slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { it } togetherWith
                                slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { -it / 5 })
                                .apply { targetContentZIndex = 1f }
                        }
                    }
                    transition
                },
            ) { stack ->
                val detail = remember(stack) { stack.lastOrNull()?.let(RouteCodec::decode) }
                if (detail != null) {
                    CompositionLocalProvider(LocalShowSecondaryBackButton provides true) {
                        key(stack.last()) {
                            PageContent(
                                container = container,
                                route = detail,
                                onOpen = ::pushDetail,
                                onBack = {
                                    if (encodedStack.isNotEmpty()) {
                                        encodedStack = encodedStack.dropLast(1)
                                    }
                                },
                            )
                        }
                    }
                } else {
                    Box(Modifier.fillMaxSize().background(colors.background))
                }
            }
        }
    }
}
