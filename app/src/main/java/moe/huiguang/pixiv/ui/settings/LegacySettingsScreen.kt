/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.Dialog
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.media.DownloadManager
import moe.huiguang.pixiv.data.media.DownloadTaskStatus
import moe.huiguang.pixiv.data.net.TranslationProvider
import moe.huiguang.pixiv.data.net.TranslationScope
import moe.huiguang.pixiv.data.store.AppLanguage
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.AdaptiveTokens
import moe.huiguang.pixiv.design.rememberAdaptiveDialogPlacement
import moe.huiguang.pixiv.design.components.NavigationItem
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.SwitchSettingItem
import moe.huiguang.pixiv.design.components.settingRowMinHeight
import moe.huiguang.pixiv.design.components.settingRowPadding
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.nav.ExternalLinkIntegration
import moe.huiguang.pixiv.storage.StorageUsageInspector
import moe.huiguang.pixiv.storage.StorageUsageSnapshot
import moe.huiguang.pixiv.storage.formatStorageBytes
import moe.huiguang.pixiv.ui.common.SecondaryTopBar

/** Classic titled-group Settings layout without leading icons, toggleable from the modern Settings page. */
@Composable
fun LegacySettingsScreen(
    settings: SettingsStore,
    downloadManager: DownloadManager? = null,
    storageInspector: StorageUsageInspector? = null,
    onBack: () -> Unit,
    onSwitchToModern: () -> Unit,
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
    onOpenLanguageSettings: () -> Unit = {},
    onOpenTranslationSettings: () -> Unit = {},
    onOpenAppearanceSettings: () -> Unit = {},
    onOpenAutomationSettings: () -> Unit = {},
    onOpenViewerToolbarSettings: () -> Unit = {},
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val backdrop = rememberCouiBackdrop()
    val windowBackdrop = rememberCouiWindowBackdrop()
    val overscroll = rememberCouiOverscrollEffect()
    val scroll = rememberScrollState()
    val context = LocalContext.current
    val locale = LocalLocale.current.platformLocale
    val resources = LocalResources.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by settings.state.collectAsState()
    val activeDownload = downloadManager?.currentTask?.collectAsState()?.value
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val scope = rememberCoroutineScope()

    var storageSnapshot by remember { mutableStateOf<StorageUsageSnapshot?>(null) }
    LaunchedEffect(storageInspector) {
        if (storageInspector != null) {
            storageSnapshot = storageInspector.inspect()
        }
    }
    var awaitingOpenByDefaultReturn by remember { mutableStateOf(false) }
    var externalLinksApproved by remember(state.externalAppLinksEnabled) {
        mutableStateOf(
            state.externalAppLinksEnabled && ExternalLinkIntegration.hasApprovedExternalLinks(context),
        )
    }

    fun refreshExternalLinksApproval(warnIfUnselected: Boolean = false) {
        val approved = state.externalAppLinksEnabled &&
            ExternalLinkIntegration.hasApprovedExternalLinks(context)
        externalLinksApproved = approved
        if (warnIfUnselected && state.externalAppLinksEnabled && !approved) {
            Toast.makeText(
                context,
                resources.getString(R.string.settings_open_by_default_unselected_toast),
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    DisposableEffect(lifecycleOwner, state.externalAppLinksEnabled, storageInspector) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val warn = awaitingOpenByDefaultReturn
                awaitingOpenByDefaultReturn = false
                refreshExternalLinksApproval(warnIfUnselected = warn)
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
    var confirmClear by remember { mutableStateOf(false) }
    var cleared by remember { mutableStateOf(false) }

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(backdrop)
                .background(colors.background),
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .couiVerticalScroll(scroll, overscrollEffect = overscroll)
                    .padding(top = statusTop + 56.dp + 8.dp, bottom = navBottom + 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    Modifier
                        .widthIn(max = AdaptiveTokens.ReadableMaxWidth)
                        .fillMaxWidth(),
                ) {
                    Group(title = stringResource(R.string.settings_account)) {
                        val activeAccount = state.activeAccount
                        val hasAccounts = state.session != null || state.accounts.isNotEmpty()
                        val accountManageSummary = when {
                            state.session != null -> {
                                val label = activeAccount?.name?.takeIf { it.isNotBlank() }
                                    ?: state.sessionUserName.takeIf { it.isNotBlank() }
                                    ?: "UID ${state.session!!.userId}"
                                if (state.accounts.size > 1) {
                                    stringResource(
                                        R.string.settings_account_multi_summary,
                                        label,
                                        state.accounts.size,
                                    )
                                } else {
                                    "$label · UID ${state.session!!.userId}"
                                }
                            }
                            state.accounts.isNotEmpty() -> stringResource(
                                R.string.settings_account_multi_summary,
                                stringResource(R.string.settings_not_logged_in),
                                state.accounts.size,
                            )
                            else -> stringResource(R.string.settings_not_logged_in)
                        }
                        NavigationItem(
                            identity = hasAccounts,
                            radius = if (state.session == null) 24.dp else 0.dp,
                            first = state.session != null,
                            onClick = if (hasAccounts) onOpenAccountManagement else onOpenLogin,
                            trailing = { NextChevron() },
                            summary = {
                                Text(
                                    text = accountManageSummary,
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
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
                                color = colors.title,
                            )
                        }
                        if (state.session != null) {
                            Divider()
                            NavigationItem(
                                last = true,
                                onClick = onOpenAccountInfo,
                                trailing = { NextChevron() },
                                summary = {
                                    Text(
                                        text = stringResource(R.string.account_info_entry_summary),
                                        kind = CouiTextKind.ItemSummary,
                                        color = colors.summary,
                                    )
                                },
                            ) {
                                Text(
                                    text = stringResource(R.string.account_info_title),
                                    kind = CouiTextKind.ItemTitle,
                                    color = colors.title,
                                )
                            }
                        }
                    }

                    Group(title = stringResource(R.string.profile_group_content)) {
                        NavigationItem(
                            first = true,
                            onClick = onOpenContentFilter,
                            trailing = { NextChevron() },
                            summary = {
                                Text(
                                    text = stringResource(R.string.settings_content_filter_summary),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.settings_content_filter),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                        Divider()
                        NavigationItem(
                            last = true,
                            onClick = onOpenBlockedTags,
                            trailing = { NextChevron() },
                            summary = {
                                Text(
                                    text = stringResource(R.string.settings_tag_blocking_summary),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.settings_tag_blocking),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                    }

                    Group(title = stringResource(R.string.settings_app_language_group)) {
                        NavigationItem(
                            first = true,
                            onClick = onOpenLanguageSettings,
                            trailing = { NextChevron() },
                            summary = {
                                Text(
                                    text = currentLanguageLabel,
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.settings_app_language),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                        Divider()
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
                        NavigationItem(
                            last = true,
                            onClick = onOpenTranslationSettings,
                            trailing = { NextChevron() },
                            summary = {
                                Text(
                                    text = translationSummary,
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.settings_translation_title),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                    }

                    Group(title = stringResource(R.string.settings_interface)) {
                        SettingsEntry(
                            mode = state.themeMode,
                            showIcon = false,
                            onClick = onOpenAppearanceSettings,
                        )
                        Divider()
                        SwitchSettingItem(
                            title = stringResource(R.string.settings_show_fanbox_entry),
                            summary = stringResource(R.string.settings_show_fanbox_entry_summary),
                            checked = state.showFanboxEntry,
                            onCheckedChange = settings::setShowFanboxEntry,
                        )
                        Divider()
                        NavigationItem(
                            last = true,
                            onClick = onSwitchToModern,
                            trailing = { NextChevron() },
                            summary = {
                                Text(
                                    text = stringResource(R.string.settings_use_modern_layout_summary),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.settings_use_modern_layout),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.accent,
                            )
                        }
                    }

                    Group(title = stringResource(R.string.settings_interaction)) {
                        SwitchSettingItem(
                            title = stringResource(R.string.settings_touch_haptics),
                            summary = stringResource(R.string.settings_touch_haptics_summary),
                            checked = state.touchHaptics,
                            first = true,
                            onCheckedChange = settings::setTouchHaptics,
                        )
                        Divider()
                        SwitchSettingItem(
                            title = stringResource(R.string.settings_scroll_to_top),
                            summary = stringResource(R.string.settings_scroll_to_top_summary),
                            checked = state.bottomBarScrollToTop,
                            onCheckedChange = { settings.setBottomBarScrollToTop(it) },
                        )
                        Divider()
                        SwitchSettingItem(
                            title = stringResource(R.string.settings_left_handed),
                            summary = stringResource(R.string.settings_left_handed_summary),
                            checked = state.leftHanded,
                            onCheckedChange = { settings.setLeftHanded(it) },
                        )
                        Divider()
                        SwitchSettingItem(
                            title = stringResource(R.string.settings_following_author_works),
                            summary = stringResource(R.string.settings_following_author_works_summary),
                            checked = state.showFollowingAuthorWorks,
                            onCheckedChange = { settings.setShowFollowingAuthorWorks(it) },
                        )
                        Divider()
                        NavigationItem(
                            onClick = onOpenAutomationSettings,
                            trailing = { NextChevron() },
                            summary = {
                                Text(
                                    text = stringResource(R.string.settings_automation_summary),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.settings_automation),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                        Divider()
                        NavigationItem(
                            onClick = onOpenViewerToolbarSettings,
                            trailing = { NextChevron() },
                            summary = {
                                Text(
                                    text = stringResource(R.string.settings_viewer_toolbar_summary),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.settings_viewer_toolbar),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                        Divider()
                        NavigationItem(
                            last = true,
                            onClick = onOpenShareFormat,
                            trailing = { NextChevron() },
                            summary = {
                                Text(
                                    text = stringResource(R.string.settings_share_format_summary),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.settings_share_format),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                    }

                    Group(title = stringResource(R.string.settings_external_links)) {
                        SwitchSettingItem(
                            title = stringResource(R.string.settings_process_text_enabled),
                            summary = stringResource(R.string.settings_process_text_enabled_summary),
                            checked = state.processTextEnabled,
                            first = true,
                            onCheckedChange = { enabled ->
                                settings.setProcessTextEnabled(enabled)
                                ExternalLinkIntegration.sync(
                                    context = context,
                                    processTextEnabled = enabled,
                                    externalAppLinksEnabled = state.externalAppLinksEnabled,
                                )
                            },
                        )
                        Divider()
                        SwitchSettingItem(
                            title = stringResource(R.string.settings_external_links_enabled),
                            summary = stringResource(R.string.settings_external_links_enabled_summary),
                            checked = state.externalAppLinksEnabled,
                            last = !state.externalAppLinksEnabled,
                            onCheckedChange = { enabled ->
                                settings.setExternalAppLinksEnabled(enabled)
                                ExternalLinkIntegration.sync(
                                    context = context,
                                    processTextEnabled = state.processTextEnabled,
                                    externalAppLinksEnabled = enabled,
                                )
                                val approved = enabled && ExternalLinkIntegration.hasApprovedExternalLinks(context)
                                externalLinksApproved = approved
                                if (enabled && !approved) {
                                    Toast.makeText(
                                        context,
                                        resources.getString(R.string.settings_open_by_default_unselected_toast),
                                        Toast.LENGTH_LONG,
                                    ).show()
                                }
                            },
                        )
                        if (state.externalAppLinksEnabled) {
                            Divider()
                            Item(
                                modifier = Modifier.settingRowMinHeight(last = true),
                                contentPadding = settingRowPadding(last = true),
                                onClick = touchAction {
                                    awaitingOpenByDefaultReturn = true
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
                                },
                                trailing = { NextChevron() },
                                summary = {
                                    Text(
                                        text = stringResource(
                                            if (externalLinksApproved) {
                                                R.string.settings_open_by_default_approved_summary
                                            } else {
                                                R.string.settings_open_by_default_summary
                                            },
                                        ),
                                        kind = CouiTextKind.ItemSummary,
                                        color = if (externalLinksApproved) colors.summary else colors.accent,
                                    )
                                },
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_open_by_default),
                                    kind = CouiTextKind.ItemTitle,
                                    color = colors.title,
                                )
                            }
                        }
                    }

                    Group(title = stringResource(R.string.settings_storage)) {
                        NavigationItem(
                            first = true,
                            onClick = onOpenNetworkSettings,
                            trailing = { NextChevron() },
                            summary = {
                                Text(
                                    text = stringResource(
                                        if (state.directAccessEnabled) {
                                            R.string.settings_network_direct_summary_on
                                        } else {
                                            R.string.settings_network_direct_summary_off
                                        },
                                    ),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.settings_network_direct),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                        Divider()
                        NavigationItem(
                            onClick = onOpenQualitySettings,
                            trailing = { NextChevron() },
                            summary = {
                                Text(
                                    text = stringResource(R.string.settings_quality_summary),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.settings_quality),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                        Divider()
                        val downloadSummary = when (activeDownload?.status) {
                            DownloadTaskStatus.DOWNLOADING -> stringResource(
                                R.string.settings_download_feature_active,
                                activeDownload.completedCount,
                                activeDownload.totalCount,
                            )
                            else -> stringResource(R.string.settings_download_feature_summary)
                        }
                        NavigationItem(
                            onClick = onOpenDownloadSettings,
                            trailing = { NextChevron() },
                            summary = {
                                Text(
                                    text = downloadSummary,
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.settings_download_feature),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                        Divider()
                        NavigationItem(
                            onClick = onOpenNotificationSettings,
                            trailing = { NextChevron() },
                            summary = {
                                Text(
                                    text = stringResource(R.string.settings_notifications_summary),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.settings_notifications),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                        Divider()
                        NavigationItem(
                            onClick = onOpenBrowseHistorySettings,
                            trailing = { NextChevron() },
                            summary = {
                                Text(
                                    text = browseHistoryLimitLabel(state.browseHistoryLimit),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.settings_browse_history),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                        Divider()
                        val storageEntrySummary = if (storageSnapshot != null) {
                            stringResource(
                                R.string.settings_storage_entry_summary,
                                formatStorageBytes(storageSnapshot!!.totalBytes),
                                formatStorageBytes(storageSnapshot!!.releasableBytes),
                            )
                        } else if (cleared) {
                            stringResource(R.string.settings_clear_done)
                        } else {
                            stringResource(R.string.settings_clear_summary)
                        }
                        NavigationItem(
                            onClick = {
                                if (storageInspector != null) {
                                    onOpenStorageManagement()
                                } else {
                                    confirmClear = true
                                }
                            },
                            trailing = { NextChevron() },
                            summary = {
                                Text(
                                    text = storageEntrySummary,
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.storage_title),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                        Divider()
                        val webdavConfigured = state.webdavServerUrl.isNotBlank() &&
                            state.webdavUsername.isNotBlank() &&
                            state.webdavPassword.isNotBlank()
                        val webdavEntrySummary = when {
                            !webdavConfigured -> stringResource(R.string.webdav_entry_unconfigured)
                            state.webdavLastSyncAt > 0L -> remember(resources, locale, state.webdavLastSyncSummary) {
                                resources.formatWebDavSyncSummary(state.webdavLastSyncSummary, compact = true)
                            }
                            else -> stringResource(R.string.webdav_entry_configured)
                        }
                        NavigationItem(
                            last = true,
                            onClick = onOpenWebDavSync,
                            trailing = { NextChevron() },
                            summary = {
                                Text(
                                    text = webdavEntrySummary,
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.webdav_title),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                    }

                    Group {
                        NavigationItem(
                            radius = 24.dp,
                            onClick = onOpenAbout,
                            trailing = { NextChevron() },
                        ) {
                            Text(
                                text = stringResource(R.string.about_title),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                    }

                    Spacer(Modifier.height(24.dp))
                }
            }
        }

        SecondaryTopBar(
            title = stringResource(R.string.settings_title),
            backdrop = backdrop,
            onBack = onBack,
        )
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
                cleared = true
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
