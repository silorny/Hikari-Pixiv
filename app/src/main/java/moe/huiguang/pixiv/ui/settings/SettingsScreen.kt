/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.Dialog
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Scaffold
import com.itos.coui.layout.rememberCouiImeInsets
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.search.SearchBar
import com.itos.coui.search.rememberCouiSearchBarState
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.CollapsingTopAppBar
import com.itos.coui.topappbar.CouiCollapsingAppBarDefaults
import com.itos.coui.topappbar.CouiTopAppBarDefaults
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.media.DownloadManager
import moe.huiguang.pixiv.data.media.DownloadTaskStatus
import moe.huiguang.pixiv.data.net.TranslationProvider
import moe.huiguang.pixiv.data.net.TranslationScope
import moe.huiguang.pixiv.data.store.AppLanguage
import moe.huiguang.pixiv.data.store.ContentFilterPolicy
import moe.huiguang.pixiv.data.store.ImageQuality
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.AdaptiveTokens
import moe.huiguang.pixiv.design.rememberAdaptiveDialogPlacement
import moe.huiguang.pixiv.design.components.NavigationItem
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.SettingValueTrailing
import moe.huiguang.pixiv.design.components.SettingsIconDividerIndent
import moe.huiguang.pixiv.design.components.SettingsIconTone
import moe.huiguang.pixiv.design.components.SettingsLeadingIcon
import moe.huiguang.pixiv.design.components.SwitchSettingItem
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.nav.ExternalLinkIntegration
import moe.huiguang.pixiv.nav.Route
import moe.huiguang.pixiv.storage.StorageUsageInspector
import moe.huiguang.pixiv.storage.StorageUsageSnapshot
import moe.huiguang.pixiv.storage.formatStorageBytes
import moe.huiguang.pixiv.ui.common.CompactAccountHeaderRow
import moe.huiguang.pixiv.widget.WidgetManagerBridge

/**
 * Top-level Settings page using Hikari's light gallery style: COUI collapsing title,
 * persistent SearchBar, avatar account card, 5 titled domain groups with tonal
 * 1.4dp-stroke [LucideThin] micro-badges, and an inline-capable search overlay.
 */
@Composable
fun SettingsScreen(
    settings: SettingsStore,
    downloadManager: DownloadManager? = null,
    storageInspector: StorageUsageInspector? = null,
    selectedRoute: Route? = null,
    inTwoPane: Boolean = false,
    @Suppress("UNUSED_PARAMETER") onBack: () -> Unit = {},
    onOpenAbout: () -> Unit,
    onClearCaches: () -> Unit,
    onOpenStorageManagement: () -> Unit = {},
    onOpenWebDavSync: () -> Unit = {},
    onOpenNetworkSettings: () -> Unit = {},
    onOpenLogin: () -> Unit = {},
    onOpenAccountManagement: () -> Unit = {},
    onOpenAccountInfo: () -> Unit = {},
    onOpenContentFilter: () -> Unit = {},
    onOpenBlockedTags: () -> Unit = {},
    onOpenQualitySettings: () -> Unit = {},
    onOpenShareFormat: () -> Unit = {},
    onOpenDownloadSettings: () -> Unit = {},
    onOpenNotificationSettings: () -> Unit = {},
    onOpenBrowseHistorySettings: () -> Unit = {},
    onOpenHomeWidgetsSettings: () -> Unit = {},
    onOpenLanguageSettings: () -> Unit = {},
    onOpenTranslationSettings: () -> Unit = {},
    onOpenAppearanceSettings: () -> Unit = {},
    onOpenAutomationSettings: () -> Unit = {},
    onOpenInteractionSettings: () -> Unit = {},
    onOpenExternalLinksSettings: () -> Unit = {},
    onOpenViewerToolbarSettings: () -> Unit = {},
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val density = LocalDensity.current
    val windowBackdrop = rememberCouiWindowBackdrop()
    val overscroll = rememberCouiOverscrollEffect()
    val searchOverscroll = rememberCouiOverscrollEffect()
    val scroll = rememberScrollState()
    val searchResultScroll = rememberScrollState()
    val behavior = CouiTopAppBarDefaults.exitUntilCollapsedScrollBehavior(scroll)
    val header = behavior.state
    val keyboard = LocalSoftwareKeyboardController.current

    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    val search = rememberCouiSearchBarState(searching)

    val context = LocalContext.current
    val resources = LocalResources.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by settings.state.collectAsState()
    val activeDownload = downloadManager?.currentTask?.collectAsState()?.value
    val scope = rememberCoroutineScope()

    var storageSnapshot by remember { mutableStateOf<StorageUsageSnapshot?>(null) }
    LaunchedEffect(storageInspector) {
        if (storageInspector != null) {
            storageSnapshot = storageInspector.inspect()
        }
    }
    LaunchedEffect(query) {
        searchResultScroll.scrollTo(0)
    }
    BackHandler(enabled = searching) {
        searching = false
        query = ""
        keyboard?.hide()
    }

    var notifGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var activeWidgetCount by remember {
        mutableStateOf(WidgetManagerBridge.allActiveWidgetIds(context).size)
    }

    fun openByDefaultSettings() {
        val pkgUri = Uri.parse("package:${context.packageName}")
        val opened = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, pkgUri),
                )
            }.isSuccess
        } else {
            false
        }
        if (!opened) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri),
                )
            }
        }
    }

    DisposableEffect(lifecycleOwner, storageInspector) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notifGranted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED
                activeWidgetCount = WidgetManagerBridge.allActiveWidgetIds(context).size
                if (storageInspector != null) {
                    scope.launch {
                        storageSnapshot = storageInspector.inspect()
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val currentLanguageLabel = when (state.language) {
        AppLanguage.SYSTEM -> stringResource(R.string.settings_language_system)
        AppLanguage.SIMPLIFIED_CHINESE -> stringResource(R.string.settings_language_zh)
        AppLanguage.TRADITIONAL_CHINESE_HK -> stringResource(R.string.settings_language_hk)
        AppLanguage.ENGLISH -> stringResource(R.string.settings_language_en)
        AppLanguage.JAPANESE -> stringResource(R.string.settings_language_ja)
        AppLanguage.ARABIC -> stringResource(R.string.settings_language_ar)
    }
    val illustQualityLabel = when (state.illustViewerQuality) {
        ImageQuality.LOW -> stringResource(R.string.quality_tier_low)
        ImageQuality.MEDIUM -> stringResource(R.string.quality_tier_medium)
        ImageQuality.HIGH -> stringResource(R.string.quality_tier_high)
        ImageQuality.ORIGINAL -> stringResource(R.string.quality_tier_original)
    }
    val translationSummary = if (!state.translationConfig.isEnabled) {
        stringResource(R.string.translation_provider_off)
    } else {
        val config = state.translationConfig
        val activeEngines = TranslationScope.entries
            .filter { it != TranslationScope.TITLE || state.translateNovelTitle }
            .map(config::resolveProvider)
            .filter { it != TranslationProvider.OFF }
            .toSet()
        when {
            activeEngines.isEmpty() -> stringResource(R.string.translation_provider_off)
            activeEngines.size > 1 -> stringResource(R.string.translation_summary_hybrid)
            activeEngines.first() == TranslationProvider.CUSTOM_LLM -> stringResource(R.string.translation_provider_llm)
            else -> stringResource(R.string.translation_provider_google)
        }
    }
    val activeFilterCount = listOf(state.r18Filter, state.r18gFilter, state.aiFilter)
        .count { it != ContentFilterPolicy.SHOW }
    val enabledAutomationCount = listOf(
        state.autoFollowOnBookmark,
        state.autoDownloadOnBookmark,
        state.autoBookmarkOnDownload,
        state.defaultPrivateFollow,
        state.defaultPrivateBookmark,
        state.autoTranslate,
        state.immersiveViewing,
    ).count { it }
    val hasAccounts = state.session != null || state.accounts.isNotEmpty()
    val loggedIn = state.session != null
    val webdavConfigured = state.webdavServerUrl.isNotBlank() &&
        state.webdavUsername.isNotBlank() &&
        state.webdavPassword.isNotBlank()
    val externalAnyEnabled = state.externalAppLinksEnabled || state.processTextEnabled

    val onToggleProcessText: (Boolean) -> Unit = { enabled ->
        settings.setProcessTextEnabled(enabled)
        ExternalLinkIntegration.sync(
            context = context,
            processTextEnabled = enabled,
            externalAppLinksEnabled = state.externalAppLinksEnabled,
        )
    }
    val onToggleExternalLinks: (Boolean) -> Unit = { enabled ->
        settings.setExternalAppLinksEnabled(enabled)
        ExternalLinkIntegration.sync(
            context = context,
            processTextEnabled = state.processTextEnabled,
            externalAppLinksEnabled = enabled,
        )
        val approved = enabled && ExternalLinkIntegration.hasApprovedExternalLinks(context)
        if (enabled && !approved) {
            Toast.makeText(
                context,
                resources.getString(R.string.settings_open_by_default_unselected_toast),
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    var confirmClear by remember { mutableStateOf(false) }

    val searchEntries = rememberSettingsSearchEntries(
        hasAccounts = hasAccounts,
        loggedIn = loggedIn,
        externalLinksEnabled = state.externalAppLinksEnabled,
    )
    val searchResults = remember(searchEntries, query) {
        filterSettingsSearchEntries(searchEntries, query)
    }
    val quickAccessEntries = remember(searchEntries) {
        searchEntries.filter { it.isQuickAccess }
    }

    fun dispatchSearchTarget(target: SettingsSearchTarget) {
        keyboard?.hide()
        when (target) {
            SettingsSearchTarget.ACCOUNT_MANAGE -> if (hasAccounts) onOpenAccountManagement() else onOpenLogin()
            SettingsSearchTarget.ACCOUNT_INFO -> onOpenAccountInfo()
            SettingsSearchTarget.NETWORK -> onOpenNetworkSettings()
            SettingsSearchTarget.DOWNLOAD -> onOpenDownloadSettings()
            SettingsSearchTarget.WEBDAV -> onOpenWebDavSync()
            SettingsSearchTarget.EXTERNAL_LINKS -> onOpenExternalLinksSettings()
            SettingsSearchTarget.OPEN_BY_DEFAULT -> openByDefaultSettings()
            SettingsSearchTarget.APPEARANCE -> onOpenAppearanceSettings()
            SettingsSearchTarget.QUALITY -> onOpenQualitySettings()
            SettingsSearchTarget.INTERACTION -> onOpenInteractionSettings()
            SettingsSearchTarget.NOTIFICATIONS -> onOpenNotificationSettings()
            SettingsSearchTarget.BROWSE_HISTORY -> onOpenBrowseHistorySettings()
            SettingsSearchTarget.CONTENT_FILTER -> onOpenContentFilter()
            SettingsSearchTarget.BLOCKED_TAGS -> onOpenBlockedTags()
            SettingsSearchTarget.AUTOMATION -> onOpenAutomationSettings()
            SettingsSearchTarget.VIEWER_TOOLBAR -> onOpenViewerToolbarSettings()
            SettingsSearchTarget.LANGUAGE -> onOpenLanguageSettings()
            SettingsSearchTarget.TRANSLATION -> onOpenTranslationSettings()
            SettingsSearchTarget.SHARE_FORMAT -> onOpenShareFormat()
            SettingsSearchTarget.STORAGE -> {
                if (storageInspector != null) onOpenStorageManagement() else confirmClear = true
            }
            SettingsSearchTarget.ABOUT,
            SettingsSearchTarget.LEGACY_SETTINGS,
            -> onOpenAbout()
            SettingsSearchTarget.HOME_WIDGETS -> onOpenHomeWidgetsSettings()
            SettingsSearchTarget.SWITCH_FANBOX_ENTRY,
            SettingsSearchTarget.SWITCH_FOLLOWING_AUTHOR_WORKS,
            SettingsSearchTarget.SWITCH_TOUCH_HAPTICS,
            SettingsSearchTarget.SWITCH_SCROLL_TO_TOP,
            SettingsSearchTarget.SWITCH_LEFT_HANDED,
            SettingsSearchTarget.SWITCH_PROCESS_TEXT,
            SettingsSearchTarget.SWITCH_EXTERNAL_LINKS,
            -> Unit
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(rememberCouiImeInsets())
            .nestedScroll(header.nestedScrollConnection),
        containerColor = colors.background,
        topBar = {
            CollapsingTopAppBar(
                state = header,
                searchState = search,
                title = stringResource(R.string.settings_title),
                color = colors.title,
                backgroundColor = colors.background,
                dark = dark,
            ) {
                SearchBar(
                    state = search,
                    query = query,
                    onQueryChange = { query = it },
                    onExpandedChange = { expanded ->
                        searching = expanded
                        if (!expanded) query = ""
                    },
                    onSearch = { keyboard?.hide() },
                    placeholder = stringResource(R.string.settings_search_hint),
                    cancelText = stringResource(R.string.action_cancel),
                    clearDescription = stringResource(R.string.action_clear),
                    dark = dark,
                    shadowProgress = header.collapsedFraction,
                )
            }
        },
    ) { innerPadding ->
        val contentPadding = remember(header, innerPadding, density) {
            header.contentPadding(innerPadding, density)
        }
        val mainInteractive = !search.active
        val valueMaxWidth = if (inTwoPane) 104.dp else 152.dp

        Box(Modifier.fillMaxSize()) {
            // Layer 1: Account card + 5 titled domain groups with tonal Lucide badges.
            Column(
                Modifier
                    .fillMaxSize()
                    .couiVerticalScroll(scroll, enabled = mainInteractive, overscrollEffect = overscroll)
                    .padding(contentPadding)
                    .consumeWindowInsets(innerPadding)
                    .padding(bottom = 24.dp)
                    .graphicsLayer { alpha = search.contentAlpha }
                    .then(if (search.active) Modifier.clearAndSetSemantics {} else Modifier),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    Modifier
                        .widthIn(max = AdaptiveTokens.ReadableMaxWidth)
                        .fillMaxWidth(),
                ) {
                    // Card 0: Avatar-only account card + Account Info (same group)
                    Group {
                        if (loggedIn) {
                            val activeAccount = state.activeAccount
                            val displayName = activeAccount?.name?.takeIf { it.isNotBlank() }
                                ?: state.sessionUserName.takeIf { it.isNotBlank() }
                                ?: "UID ${state.session!!.userId}"
                            val trailingHint = if (state.accounts.size > 1) {
                                stringResource(R.string.account_switch_count, state.accounts.size)
                            } else {
                                stringResource(R.string.account_manage_short)
                            }
                            CompactAccountHeaderRow(
                                uid = state.session!!.userId,
                                displayName = displayName,
                                avatarUrl = activeAccount?.avatarUrl.orEmpty(),
                                handle = activeAccount?.account.orEmpty(),
                                trailingHint = trailingHint,
                                colors = colors,
                                dark = dark,
                                enabled = mainInteractive,
                                selected = selectedRoute == Route.AccountManagement,
                                first = true,
                                disableSharedMotion = inTwoPane,
                                onClick = onOpenAccountManagement,
                            )
                            Divider(startIndent = SettingsIconDividerIndent)
                            val accountInfoSelected = selectedRoute == Route.AccountInfo
                            NavigationItem(
                                enabled = mainInteractive,
                                selected = accountInfoSelected,
                                disableSharedMotion = inTwoPane,
                                icon = {
                                    SettingsLeadingIcon(
                                        imageVector = LucideThin.IdCard,
                                        tone = SettingsIconTone.BLUE,
                                        enabled = mainInteractive,
                                        selected = accountInfoSelected,
                                    )
                                },
                                last = true,
                                onClick = onOpenAccountInfo,
                                trailing = { NextChevron() },
                            ) {
                                Text(
                                    text = stringResource(R.string.account_info_title),
                                    kind = CouiTextKind.ItemTitle,
                                    color = if (mainInteractive) colors.title else colors.disabled,
                                )
                            }
                        } else {
                            val accountManageSummary = if (state.accounts.isNotEmpty()) {
                                stringResource(
                                    R.string.settings_account_multi_summary,
                                    stringResource(R.string.settings_not_logged_in),
                                    state.accounts.size,
                                )
                            } else {
                                stringResource(R.string.settings_not_logged_in)
                            }
                            val accountSelected = selectedRoute == Route.AccountManagement || selectedRoute == Route.Login
                            NavigationItem(
                                identity = hasAccounts,
                                radius = 24.dp,
                                enabled = mainInteractive,
                                selected = accountSelected,
                                disableSharedMotion = inTwoPane,
                                icon = {
                                    SettingsLeadingIcon(
                                        imageVector = LucideThin.CircleUserRound,
                                        tone = SettingsIconTone.BLUE,
                                        enabled = mainInteractive,
                                        selected = accountSelected,
                                    )
                                },
                                onClick = if (hasAccounts) onOpenAccountManagement else onOpenLogin,
                                trailing = { NextChevron() },
                                summary = {
                                    Text(
                                        text = accountManageSummary,
                                        kind = CouiTextKind.ItemSummary,
                                        color = if (mainInteractive) colors.summary else colors.disabled,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            ) {
                                Text(
                                    text = stringResource(
                                        if (hasAccounts) R.string.account_manage_title else R.string.login_title,
                                    ),
                                    kind = CouiTextKind.ItemTitle,
                                    color = if (mainInteractive) colors.title else colors.disabled,
                                )
                            }
                        }
                    }

                    // Group 1: Browsing & quality (Blue)
                    Group(title = stringResource(R.string.settings_group_browsing_quality)) {
                        val qualitySelected = selectedRoute == Route.QualitySettings
                        NavigationItem(
                            enabled = mainInteractive,
                            selected = qualitySelected,
                            disableSharedMotion = inTwoPane,
                            icon = {
                                SettingsLeadingIcon(
                                    imageVector = LucideThin.Image,
                                    tone = SettingsIconTone.BLUE,
                                    enabled = mainInteractive,
                                    selected = qualitySelected,
                                )
                            },
                            first = true,
                            onClick = onOpenQualitySettings,
                            trailing = {
                                SettingValueTrailing(
                                    value = illustQualityLabel,
                                    enabled = mainInteractive,
                                    maxWidth = valueMaxWidth,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.settings_quality),
                                kind = CouiTextKind.ItemTitle,
                                color = if (mainInteractive) colors.title else colors.disabled,
                            )
                        }
                        Divider(startIndent = SettingsIconDividerIndent)
                        val contentFilterSelected = selectedRoute == Route.ContentFilter
                        NavigationItem(
                            enabled = mainInteractive,
                            selected = contentFilterSelected,
                            disableSharedMotion = inTwoPane,
                            icon = {
                                SettingsLeadingIcon(
                                    imageVector = LucideThin.ShieldCheck,
                                    tone = SettingsIconTone.BLUE,
                                    enabled = mainInteractive,
                                    selected = contentFilterSelected,
                                )
                            },
                            onClick = onOpenContentFilter,
                            trailing = {
                                SettingValueTrailing(
                                    value = if (activeFilterCount > 0) {
                                        stringResource(R.string.settings_value_count_fmt, activeFilterCount)
                                    } else {
                                        null
                                    },
                                    enabled = mainInteractive,
                                    maxWidth = valueMaxWidth,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.settings_content_filter),
                                kind = CouiTextKind.ItemTitle,
                                color = if (mainInteractive) colors.title else colors.disabled,
                            )
                        }
                        Divider(startIndent = SettingsIconDividerIndent)
                        val blockedTagsSelected = selectedRoute is Route.TagBookmarks
                        NavigationItem(
                            enabled = mainInteractive,
                            selected = blockedTagsSelected,
                            disableSharedMotion = inTwoPane,
                            icon = {
                                SettingsLeadingIcon(
                                    imageVector = LucideThin.EyeOff,
                                    tone = SettingsIconTone.BLUE,
                                    enabled = mainInteractive,
                                    selected = blockedTagsSelected,
                                )
                            },
                            onClick = onOpenBlockedTags,
                            trailing = {
                                SettingValueTrailing(
                                    value = if (state.blockedTags.isNotEmpty()) {
                                        stringResource(R.string.settings_value_count_fmt, state.blockedTags.size)
                                    } else {
                                        null
                                    },
                                    enabled = mainInteractive,
                                    maxWidth = valueMaxWidth,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.settings_tag_blocking),
                                kind = CouiTextKind.ItemTitle,
                                color = if (mainInteractive) colors.title else colors.disabled,
                            )
                        }
                        Divider(startIndent = SettingsIconDividerIndent)
                        val browseHistorySelected = selectedRoute == Route.BrowseHistorySettings
                        NavigationItem(
                            identity = "settings_browse_history",
                            enabled = mainInteractive,
                            selected = browseHistorySelected,
                            disableSharedMotion = inTwoPane,
                            icon = {
                                SettingsLeadingIcon(
                                    imageVector = LucideThin.History,
                                    tone = SettingsIconTone.BLUE,
                                    enabled = mainInteractive,
                                    selected = browseHistorySelected,
                                )
                            },
                            last = true,
                            onClick = onOpenBrowseHistorySettings,
                            trailing = {
                                SettingValueTrailing(
                                    value = browseHistoryLimitLabel(state.browseHistoryLimit),
                                    enabled = mainInteractive,
                                    highlight = state.browseHistoryLimit.isIncognito,
                                    maxWidth = valueMaxWidth,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.settings_browse_history),
                                kind = CouiTextKind.ItemTitle,
                                color = if (mainInteractive) colors.title else colors.disabled,
                            )
                        }
                    }

                    // Group 2: Appearance & interaction (Indigo)
                    Group(title = stringResource(R.string.settings_group_appearance_interaction)) {
                        SettingsEntry(
                            mode = state.themeMode,
                            enabled = mainInteractive,
                            selected = selectedRoute == Route.AppearanceSettings,
                            disableSharedMotion = inTwoPane,
                            inTwoPane = inTwoPane,
                            onClick = onOpenAppearanceSettings,
                        )
                        Divider(startIndent = SettingsIconDividerIndent)
                        val viewerToolbarSelected = selectedRoute == Route.ViewerToolbarSettings
                        NavigationItem(
                            enabled = mainInteractive,
                            selected = viewerToolbarSelected,
                            disableSharedMotion = inTwoPane,
                            icon = {
                                SettingsLeadingIcon(
                                    imageVector = LucideThin.SlidersHorizontal,
                                    tone = SettingsIconTone.INDIGO,
                                    enabled = mainInteractive,
                                    selected = viewerToolbarSelected,
                                )
                            },
                            onClick = onOpenViewerToolbarSettings,
                            trailing = { NextChevron() },
                        ) {
                            Text(
                                text = stringResource(R.string.settings_viewer_toolbar),
                                kind = CouiTextKind.ItemTitle,
                                color = if (mainInteractive) colors.title else colors.disabled,
                            )
                        }
                        Divider(startIndent = SettingsIconDividerIndent)
                        val interactionSelected = selectedRoute == Route.InteractionSettings
                        NavigationItem(
                            enabled = mainInteractive,
                            selected = interactionSelected,
                            disableSharedMotion = inTwoPane,
                            icon = {
                                SettingsLeadingIcon(
                                    imageVector = LucideThin.Hand,
                                    tone = SettingsIconTone.INDIGO,
                                    enabled = mainInteractive,
                                    selected = interactionSelected,
                                )
                            },
                            onClick = onOpenInteractionSettings,
                            trailing = { NextChevron() },
                        ) {
                            Text(
                                text = stringResource(R.string.settings_interaction_browsing),
                                kind = CouiTextKind.ItemTitle,
                                color = if (mainInteractive) colors.title else colors.disabled,
                            )
                        }
                        Divider(startIndent = SettingsIconDividerIndent)
                        val automationSelected = selectedRoute == Route.AutomationSettings
                        NavigationItem(
                            enabled = mainInteractive,
                            selected = automationSelected,
                            disableSharedMotion = inTwoPane,
                            icon = {
                                SettingsLeadingIcon(
                                    imageVector = LucideThin.Zap,
                                    tone = SettingsIconTone.INDIGO,
                                    enabled = mainInteractive,
                                    selected = automationSelected,
                                )
                            },
                            last = true,
                            onClick = onOpenAutomationSettings,
                            trailing = {
                                SettingValueTrailing(
                                    value = if (enabledAutomationCount > 0) {
                                        stringResource(R.string.settings_value_count_fmt, enabledAutomationCount)
                                    } else {
                                        null
                                    },
                                    enabled = mainInteractive,
                                    maxWidth = valueMaxWidth,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.settings_automation),
                                kind = CouiTextKind.ItemTitle,
                                color = if (mainInteractive) colors.title else colors.disabled,
                            )
                        }
                    }

                    // Group 3: Network, downloads & data (Teal)
                    Group(title = stringResource(R.string.settings_group_network_data)) {
                        val networkSelected = selectedRoute == Route.NetworkSettings
                        NavigationItem(
                            enabled = mainInteractive,
                            selected = networkSelected,
                            disableSharedMotion = inTwoPane,
                            icon = {
                                SettingsLeadingIcon(
                                    imageVector = LucideThin.Globe,
                                    tone = SettingsIconTone.TEAL,
                                    enabled = mainInteractive,
                                    selected = networkSelected,
                                )
                            },
                            first = true,
                            onClick = onOpenNetworkSettings,
                            trailing = {
                                SettingValueTrailing(
                                    value = stringResource(
                                        if (state.directAccessEnabled) R.string.settings_value_on else R.string.settings_value_off,
                                    ),
                                    enabled = mainInteractive,
                                    highlight = state.directAccessEnabled,
                                    maxWidth = valueMaxWidth,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.settings_network_direct),
                                kind = CouiTextKind.ItemTitle,
                                color = if (mainInteractive) colors.title else colors.disabled,
                            )
                        }
                        Divider(startIndent = SettingsIconDividerIndent)
                        val downloadValue = if (activeDownload?.status == DownloadTaskStatus.DOWNLOADING) {
                            "${activeDownload.completedCount} / ${activeDownload.totalCount}"
                        } else {
                            null
                        }
                        val downloadSelected = selectedRoute == Route.DownloadSettings
                        NavigationItem(
                            enabled = mainInteractive,
                            selected = downloadSelected,
                            disableSharedMotion = inTwoPane,
                            icon = {
                                SettingsLeadingIcon(
                                    imageVector = LucideThin.Download,
                                    tone = SettingsIconTone.TEAL,
                                    enabled = mainInteractive,
                                    selected = downloadSelected,
                                )
                            },
                            onClick = onOpenDownloadSettings,
                            trailing = {
                                SettingValueTrailing(
                                    value = downloadValue,
                                    enabled = mainInteractive,
                                    highlight = downloadValue != null,
                                    maxWidth = valueMaxWidth,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.settings_download_feature),
                                kind = CouiTextKind.ItemTitle,
                                color = if (mainInteractive) colors.title else colors.disabled,
                            )
                        }
                        Divider(startIndent = SettingsIconDividerIndent)
                        val webdavSelected = selectedRoute == Route.WebDavSync
                        NavigationItem(
                            enabled = mainInteractive,
                            selected = webdavSelected,
                            disableSharedMotion = inTwoPane,
                            icon = {
                                SettingsLeadingIcon(
                                    imageVector = LucideThin.Cloud,
                                    tone = SettingsIconTone.TEAL,
                                    enabled = mainInteractive,
                                    selected = webdavSelected,
                                )
                            },
                            onClick = onOpenWebDavSync,
                            trailing = {
                                SettingValueTrailing(
                                    value = stringResource(
                                        if (webdavConfigured) {
                                            R.string.onboarding_status_configured
                                        } else {
                                            R.string.onboarding_status_unconfigured
                                        },
                                    ),
                                    enabled = mainInteractive,
                                    maxWidth = valueMaxWidth,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.webdav_title),
                                kind = CouiTextKind.ItemTitle,
                                color = if (mainInteractive) colors.title else colors.disabled,
                            )
                        }
                        Divider(startIndent = SettingsIconDividerIndent)
                        val storageSelected = selectedRoute == Route.StorageManagement
                        NavigationItem(
                            enabled = mainInteractive,
                            selected = storageSelected,
                            disableSharedMotion = inTwoPane,
                            icon = {
                                SettingsLeadingIcon(
                                    imageVector = LucideThin.HardDrive,
                                    tone = SettingsIconTone.TEAL,
                                    enabled = mainInteractive,
                                    selected = storageSelected,
                                )
                            },
                            last = true,
                            onClick = {
                                if (storageInspector != null) {
                                    onOpenStorageManagement()
                                } else {
                                    confirmClear = true
                                }
                            },
                            trailing = {
                                SettingValueTrailing(
                                    value = storageSnapshot?.let { formatStorageBytes(it.totalBytes) },
                                    enabled = mainInteractive,
                                    maxWidth = valueMaxWidth,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.storage_title),
                                kind = CouiTextKind.ItemTitle,
                                color = if (mainInteractive) colors.title else colors.disabled,
                            )
                        }
                    }

                    // Group 4: Language, alerts & extensions (Amber)
                    Group(title = stringResource(R.string.settings_group_language_extensions)) {
                        val languageSelected = selectedRoute == Route.LanguageSettings
                        NavigationItem(
                            enabled = mainInteractive,
                            selected = languageSelected,
                            disableSharedMotion = inTwoPane,
                            icon = {
                                SettingsLeadingIcon(
                                    imageVector = LucideThin.Languages,
                                    tone = SettingsIconTone.AMBER,
                                    enabled = mainInteractive,
                                    selected = languageSelected,
                                )
                            },
                            first = true,
                            onClick = onOpenLanguageSettings,
                            trailing = {
                                SettingValueTrailing(
                                    value = currentLanguageLabel,
                                    enabled = mainInteractive,
                                    maxWidth = valueMaxWidth,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.settings_app_language),
                                kind = CouiTextKind.ItemTitle,
                                color = if (mainInteractive) colors.title else colors.disabled,
                            )
                        }
                        Divider(startIndent = SettingsIconDividerIndent)
                        val translationSelected = selectedRoute == Route.TranslationSettings
                        NavigationItem(
                            enabled = mainInteractive,
                            selected = translationSelected,
                            disableSharedMotion = inTwoPane,
                            icon = {
                                SettingsLeadingIcon(
                                    imageVector = LucideThin.Sparkles,
                                    tone = SettingsIconTone.AMBER,
                                    enabled = mainInteractive,
                                    selected = translationSelected,
                                )
                            },
                            onClick = onOpenTranslationSettings,
                            trailing = {
                                SettingValueTrailing(
                                    value = translationSummary,
                                    enabled = mainInteractive,
                                    maxWidth = valueMaxWidth,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.settings_translation_title),
                                kind = CouiTextKind.ItemTitle,
                                color = if (mainInteractive) colors.title else colors.disabled,
                            )
                        }
                        Divider(startIndent = SettingsIconDividerIndent)
                        val notificationsSelected = selectedRoute == Route.NotificationSettings
                        NavigationItem(
                            enabled = mainInteractive,
                            selected = notificationsSelected,
                            disableSharedMotion = inTwoPane,
                            icon = {
                                SettingsLeadingIcon(
                                    imageVector = LucideThin.Bell,
                                    tone = SettingsIconTone.AMBER,
                                    enabled = mainInteractive,
                                    selected = notificationsSelected,
                                )
                            },
                            onClick = onOpenNotificationSettings,
                            trailing = {
                                SettingValueTrailing(
                                    value = if (!notifGranted) stringResource(R.string.settings_notif_perm_needed) else null,
                                    enabled = mainInteractive,
                                    highlight = !notifGranted,
                                    maxWidth = valueMaxWidth,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.settings_notifications),
                                kind = CouiTextKind.ItemTitle,
                                color = if (mainInteractive) colors.title else colors.disabled,
                            )
                        }
                        Divider(startIndent = SettingsIconDividerIndent)
                        val externalLinksSelected = selectedRoute == Route.ExternalLinksSettings
                        NavigationItem(
                            enabled = mainInteractive,
                            selected = externalLinksSelected,
                            disableSharedMotion = inTwoPane,
                            icon = {
                                SettingsLeadingIcon(
                                    imageVector = LucideThin.Link2,
                                    tone = SettingsIconTone.AMBER,
                                    enabled = mainInteractive,
                                    selected = externalLinksSelected,
                                )
                            },
                            onClick = onOpenExternalLinksSettings,
                            trailing = {
                                SettingValueTrailing(
                                    value = stringResource(
                                        if (externalAnyEnabled) R.string.settings_value_on else R.string.settings_value_off,
                                    ),
                                    enabled = mainInteractive,
                                    maxWidth = valueMaxWidth,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.settings_external_links),
                                kind = CouiTextKind.ItemTitle,
                                color = if (mainInteractive) colors.title else colors.disabled,
                            )
                        }
                        Divider(startIndent = SettingsIconDividerIndent)
                        val shareFormatSelected = selectedRoute == Route.ShareFormat
                        NavigationItem(
                            enabled = mainInteractive,
                            selected = shareFormatSelected,
                            disableSharedMotion = inTwoPane,
                            icon = {
                                SettingsLeadingIcon(
                                    imageVector = LucideThin.Share2,
                                    tone = SettingsIconTone.AMBER,
                                    enabled = mainInteractive,
                                    selected = shareFormatSelected,
                                )
                            },
                            last = true,
                            onClick = onOpenShareFormat,
                            trailing = { NextChevron() },
                        ) {
                            Text(
                                text = stringResource(R.string.settings_share_format),
                                kind = CouiTextKind.ItemTitle,
                                color = if (mainInteractive) colors.title else colors.disabled,
                            )
                        }
                    }

                    // Group 5: More & about (Neutral)
                    Group(title = stringResource(R.string.settings_group_more_about)) {
                        val widgetsSelected = selectedRoute == Route.HomeWidgetsSettings
                        NavigationItem(
                            identity = "settings_home_widgets",
                            enabled = mainInteractive,
                            selected = widgetsSelected,
                            disableSharedMotion = inTwoPane,
                            icon = {
                                SettingsLeadingIcon(
                                    imageVector = LucideThin.LayoutGrid,
                                    tone = SettingsIconTone.NEUTRAL,
                                    enabled = mainInteractive,
                                    selected = widgetsSelected,
                                )
                            },
                            first = true,
                            onClick = onOpenHomeWidgetsSettings,
                            trailing = {
                                SettingValueTrailing(
                                    value = if (activeWidgetCount > 0) {
                                        stringResource(R.string.settings_value_count_fmt, activeWidgetCount)
                                    } else {
                                        null
                                    },
                                    enabled = mainInteractive,
                                    maxWidth = valueMaxWidth,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.settings_home_widgets),
                                kind = CouiTextKind.ItemTitle,
                                color = if (mainInteractive) colors.title else colors.disabled,
                            )
                        }
                        Divider(startIndent = SettingsIconDividerIndent)
                        val aboutSelected = selectedRoute == Route.About
                        NavigationItem(
                            enabled = mainInteractive,
                            selected = aboutSelected,
                            disableSharedMotion = inTwoPane,
                            icon = {
                                SettingsLeadingIcon(
                                    imageVector = LucideThin.Info,
                                    tone = SettingsIconTone.NEUTRAL,
                                    enabled = mainInteractive,
                                    selected = aboutSelected,
                                )
                            },
                            last = true,
                            onClick = onOpenAbout,
                            trailing = { NextChevron() },
                        ) {
                            Text(
                                text = stringResource(R.string.about_title),
                                kind = CouiTextKind.ItemTitle,
                                color = if (mainInteractive) colors.title else colors.disabled,
                            )
                        }
                    }

                    Spacer(Modifier.height(24.dp))
                }
            }

            // Layer 2: search suggestions / filtered results overlay (kept composed during exit transition).
            if (search.active) {
                val resultsInteractive = search.expanded
                val isBlankQuery = query.isBlank()
                val displayedEntries = if (isBlankQuery) quickAccessEntries else searchResults
                val resultsOffsetPx = with(density) { CouiCollapsingAppBarDefaults.resultsStartOffset.toPx() }

                Column(
                    Modifier
                        .fillMaxSize()
                        .couiVerticalScroll(
                            searchResultScroll,
                            enabled = resultsInteractive,
                            overscrollEffect = searchOverscroll,
                        )
                        .padding(contentPadding)
                        .consumeWindowInsets(innerPadding)
                        .padding(bottom = 24.dp)
                        .graphicsLayer {
                            alpha = search.resultsAlpha
                            translationY = resultsOffsetPx * (1f - search.resultsAlpha)
                        }
                        .then(if (resultsInteractive) Modifier else Modifier.clearAndSetSemantics {}),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(
                        Modifier
                            .widthIn(max = AdaptiveTokens.ReadableMaxWidth)
                            .fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (displayedEntries.isEmpty()) {
                            Text(
                                text = stringResource(R.string.settings_search_empty),
                                kind = CouiTextKind.ItemSummary,
                                color = colors.summary,
                                modifier = Modifier.padding(vertical = 48.dp, horizontal = 24.dp),
                            )
                        } else {
                            Group(
                                title = if (isBlankQuery) stringResource(R.string.settings_search_suggestions) else null,
                            ) {
                                val multi = displayedEntries.size > 1
                                displayedEntries.forEachIndexed { index, entry ->
                                    if (index > 0) {
                                        Divider(startIndent = SettingsIconDividerIndent)
                                    }
                                    val isFirst = multi && index == 0
                                    val isLast = multi && index == displayedEntries.lastIndex
                                    val iconSpec = entry.iconKey.toIconSpec()
                                    if (entry.isInlineSwitch && !isBlankQuery) {
                                        val (checked, onChange) = when (entry.target) {
                                            SettingsSearchTarget.SWITCH_FANBOX_ENTRY ->
                                                state.showFanboxEntry to settings::setShowFanboxEntry
                                            SettingsSearchTarget.SWITCH_FOLLOWING_AUTHOR_WORKS ->
                                                state.showFollowingAuthorWorks to { v: Boolean -> settings.setShowFollowingAuthorWorks(v) }
                                            SettingsSearchTarget.SWITCH_TOUCH_HAPTICS ->
                                                state.touchHaptics to settings::setTouchHaptics
                                            SettingsSearchTarget.SWITCH_SCROLL_TO_TOP ->
                                                state.bottomBarScrollToTop to { v: Boolean -> settings.setBottomBarScrollToTop(v) }
                                            SettingsSearchTarget.SWITCH_LEFT_HANDED ->
                                                state.leftHanded to { v: Boolean -> settings.setLeftHanded(v) }
                                            SettingsSearchTarget.SWITCH_PROCESS_TEXT ->
                                                state.processTextEnabled to onToggleProcessText
                                            SettingsSearchTarget.SWITCH_EXTERNAL_LINKS ->
                                                state.externalAppLinksEnabled to onToggleExternalLinks
                                            else -> false to { _: Boolean -> }
                                        }
                                        SwitchSettingItem(
                                            title = entry.title,
                                            summary = entry.section,
                                            checked = checked,
                                            enabled = resultsInteractive,
                                            icon = {
                                                SettingsLeadingIcon(
                                                    imageVector = iconSpec.icon,
                                                    tone = iconSpec.tone,
                                                    enabled = resultsInteractive,
                                                )
                                            },
                                            first = isFirst,
                                            last = isLast,
                                            onCheckedChange = onChange,
                                        )
                                    } else {
                                        val rowSummary = when {
                                            entry.isSubItem -> entry.section
                                            entry.summary.isNotEmpty() -> "${entry.section} · ${entry.summary}"
                                            else -> entry.section
                                        }
                                        NavigationItem(
                                            identity = "search_${entry.id}",
                                            enabled = resultsInteractive,
                                            disableSharedMotion = inTwoPane,
                                            icon = {
                                                SettingsLeadingIcon(
                                                    imageVector = iconSpec.icon,
                                                    tone = iconSpec.tone,
                                                    enabled = resultsInteractive,
                                                )
                                            },
                                            first = isFirst,
                                            last = isLast,
                                            onClick = { dispatchSearchTarget(entry.target) },
                                            trailing = { NextChevron() },
                                            summary = {
                                                Text(
                                                    text = rowSummary,
                                                    kind = CouiTextKind.ItemSummary,
                                                    color = if (resultsInteractive) colors.summary else colors.disabled,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            },
                                        ) {
                                            Text(
                                                text = entry.title,
                                                kind = CouiTextKind.ItemTitle,
                                                color = if (resultsInteractive) colors.title else colors.disabled,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }
        }
    }

    val dialogMaterial = if (windowBackdrop != null) CouiDialogDefaults.material(dark) else null
    val destructiveColors = CouiDialogDefaults.primaryActionColors(CouiDialogDefaults.colors(dark).destructive)

    Dialog(
        visible = confirmClear,
        onDismissRequest = { confirmClear = false },
        title = stringResource(R.string.settings_clear_cache),
        message = stringResource(R.string.settings_clear_message),
        placement = rememberAdaptiveDialogPlacement(),
        material = dialogMaterial,
        backdrop = windowBackdrop,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.action_confirm),
            onClick = touchAction(HapticFeedbackType.Confirm) {
                onClearCaches()
                confirmClear = false
            },
            style = CouiDialogActionStyle.Primary,
            colors = destructiveColors,
        ),
        dismissAction = CouiDialogAction(
            text = stringResource(R.string.action_cancel),
            onClick = touchAction { confirmClear = false },
        ),
    )
}
