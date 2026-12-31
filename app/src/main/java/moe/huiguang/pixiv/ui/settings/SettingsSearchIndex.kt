/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.design.components.SettingsIconTone
import moe.huiguang.pixiv.design.icons.LucideThin

internal data class SettingsIconSpec(
    val icon: ImageVector,
    val tone: SettingsIconTone,
)

internal enum class SettingsIconKey {
    ACCOUNT,
    ACCOUNT_INFO,
    NETWORK,
    DOWNLOAD,
    WEBDAV,
    EXTERNAL_LINKS,
    APPEARANCE,
    QUALITY,
    INTERACTION,
    NOTIFICATIONS,
    BROWSE_HISTORY,
    CONTENT_FILTER,
    BLOCKED_TAGS,
    AUTOMATION,
    VIEWER_TOOLBAR,
    LANGUAGE,
    TRANSLATION,
    SHARE_FORMAT,
    STORAGE,
    ABOUT,
    HOME_WIDGETS,
    LEGACY_SETTINGS,
}

internal fun SettingsIconKey.toIconSpec(): SettingsIconSpec = when (this) {
    SettingsIconKey.ACCOUNT -> SettingsIconSpec(LucideThin.CircleUserRound, SettingsIconTone.BLUE)
    SettingsIconKey.ACCOUNT_INFO -> SettingsIconSpec(LucideThin.IdCard, SettingsIconTone.BLUE)
    SettingsIconKey.QUALITY -> SettingsIconSpec(LucideThin.Image, SettingsIconTone.BLUE)
    SettingsIconKey.CONTENT_FILTER -> SettingsIconSpec(LucideThin.ShieldCheck, SettingsIconTone.BLUE)
    SettingsIconKey.BLOCKED_TAGS -> SettingsIconSpec(LucideThin.EyeOff, SettingsIconTone.BLUE)
    SettingsIconKey.BROWSE_HISTORY -> SettingsIconSpec(LucideThin.History, SettingsIconTone.BLUE)
    SettingsIconKey.APPEARANCE -> SettingsIconSpec(LucideThin.Palette, SettingsIconTone.INDIGO)
    SettingsIconKey.VIEWER_TOOLBAR -> SettingsIconSpec(LucideThin.SlidersHorizontal, SettingsIconTone.INDIGO)
    SettingsIconKey.INTERACTION -> SettingsIconSpec(LucideThin.Hand, SettingsIconTone.INDIGO)
    SettingsIconKey.AUTOMATION -> SettingsIconSpec(LucideThin.Zap, SettingsIconTone.INDIGO)
    SettingsIconKey.NETWORK -> SettingsIconSpec(LucideThin.Globe, SettingsIconTone.TEAL)
    SettingsIconKey.DOWNLOAD -> SettingsIconSpec(LucideThin.Download, SettingsIconTone.TEAL)
    SettingsIconKey.WEBDAV -> SettingsIconSpec(LucideThin.Cloud, SettingsIconTone.TEAL)
    SettingsIconKey.STORAGE -> SettingsIconSpec(LucideThin.HardDrive, SettingsIconTone.TEAL)
    SettingsIconKey.LANGUAGE -> SettingsIconSpec(LucideThin.Languages, SettingsIconTone.AMBER)
    SettingsIconKey.TRANSLATION -> SettingsIconSpec(LucideThin.Sparkles, SettingsIconTone.AMBER)
    SettingsIconKey.NOTIFICATIONS -> SettingsIconSpec(LucideThin.Bell, SettingsIconTone.AMBER)
    SettingsIconKey.EXTERNAL_LINKS -> SettingsIconSpec(LucideThin.Link2, SettingsIconTone.AMBER)
    SettingsIconKey.SHARE_FORMAT -> SettingsIconSpec(LucideThin.Share2, SettingsIconTone.AMBER)
    SettingsIconKey.HOME_WIDGETS -> SettingsIconSpec(LucideThin.LayoutGrid, SettingsIconTone.NEUTRAL)
    SettingsIconKey.LEGACY_SETTINGS -> SettingsIconSpec(LucideThin.LayoutList, SettingsIconTone.NEUTRAL)
    SettingsIconKey.ABOUT -> SettingsIconSpec(LucideThin.Info, SettingsIconTone.NEUTRAL)
}

internal enum class SettingsSearchTarget {
    ACCOUNT_MANAGE,
    ACCOUNT_INFO,
    NETWORK,
    DOWNLOAD,
    WEBDAV,
    EXTERNAL_LINKS,
    OPEN_BY_DEFAULT,
    APPEARANCE,
    QUALITY,
    INTERACTION,
    NOTIFICATIONS,
    BROWSE_HISTORY,
    CONTENT_FILTER,
    BLOCKED_TAGS,
    AUTOMATION,
    VIEWER_TOOLBAR,
    LANGUAGE,
    TRANSLATION,
    SHARE_FORMAT,
    STORAGE,
    ABOUT,
    HOME_WIDGETS,
    LEGACY_SETTINGS,
    SWITCH_FANBOX_ENTRY,
    SWITCH_FOLLOWING_AUTHOR_WORKS,
    SWITCH_TOUCH_HAPTICS,
    SWITCH_SCROLL_TO_TOP,
    SWITCH_LEFT_HANDED,
    SWITCH_PROCESS_TEXT,
    SWITCH_EXTERNAL_LINKS,
}

internal data class SettingsSearchEntry(
    val id: String,
    val target: SettingsSearchTarget,
    val title: String,
    val summary: String,
    val section: String,
    val iconKey: SettingsIconKey,
    val keywords: List<String> = emptyList(),
    val isQuickAccess: Boolean = false,
    val isInlineSwitch: Boolean = false,
    val isSubItem: Boolean = false,
)

/**
 * Pure-Kotlin multi-token AND search and relevance ranking for Settings entries.
 * Blank or whitespace-only queries return an empty list so callers can show quick access.
 */
internal fun filterSettingsSearchEntries(
    entries: List<SettingsSearchEntry>,
    query: String,
): List<SettingsSearchEntry> {
    val tokens = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return emptyList()

    return entries.mapIndexedNotNull { index, entry ->
        val titleLower = entry.title.lowercase()
        val summaryLower = entry.summary.lowercase()
        val sectionLower = entry.section.lowercase()
        val keywordsLower = entry.keywords.map { it.lowercase() }

        val allMatched = tokens.all { token ->
            titleLower.contains(token) ||
                summaryLower.contains(token) ||
                sectionLower.contains(token) ||
                keywordsLower.any { it.contains(token) }
        }
        if (!allMatched) return@mapIndexedNotNull null

        val fullQuery = tokens.joinToString(" ")
        val tier = when {
            titleLower == fullQuery -> 0
            titleLower.startsWith(fullQuery) -> 1
            tokens.all { titleLower.contains(it) } -> 2
            tokens.all { titleLower.contains(it) || sectionLower.contains(it) || summaryLower.contains(it) } -> 3
            else -> 4
        }
        Triple(tier, index, entry)
    }
        .sortedWith(compareBy({ it.first }, { it.second }))
        .map { it.third }
}

@Composable
internal fun rememberSettingsSearchEntries(
    hasAccounts: Boolean,
    loggedIn: Boolean,
    externalLinksEnabled: Boolean,
): List<SettingsSearchEntry> {
    val groupAccount = stringResource(R.string.settings_account)
    val sectionInteraction = stringResource(R.string.settings_interaction_browsing)
    val sectionExternalLinks = stringResource(R.string.settings_external_links)
    val groupBrowsing = stringResource(R.string.settings_group_browsing_quality)
    val groupAppearanceInteraction = stringResource(R.string.settings_group_appearance_interaction)
    val groupNetworkData = stringResource(R.string.settings_group_network_data)
    val groupLanguageExtensions = stringResource(R.string.settings_group_language_extensions)
    val groupMoreAbout = stringResource(R.string.settings_group_more_about)

    val accountTitle = stringResource(if (hasAccounts) R.string.account_manage_title else R.string.login_title)
    val accountInfoTitle = stringResource(R.string.account_info_title)
    val accountInfoSummary = stringResource(R.string.account_info_entry_summary)
    val appearanceTitle = stringResource(R.string.settings_appearance_effects)
    val appearanceLabel = stringResource(R.string.settings_appearance)
    val contourGlowTitle = stringResource(R.string.settings_contour_glow)
    val sharedViewTitle = stringResource(R.string.settings_shared_view)
    val languageTitle = stringResource(R.string.settings_app_language)
    val translationTitle = stringResource(R.string.settings_translation_title)
    val translationTargetTitle = stringResource(R.string.translation_target_title)
    val translationLlmTitle = stringResource(R.string.translation_provider_llm)
    val translationGoogleTitle = stringResource(R.string.translation_provider_google)
    val fanboxTitle = stringResource(R.string.settings_show_fanbox_entry)
    val fanboxSummary = stringResource(R.string.settings_show_fanbox_entry_summary)

    val qualityTitle = stringResource(R.string.settings_quality)
    val qualitySummary = stringResource(R.string.settings_quality_summary)
    val qualityWaterfallTitle = stringResource(R.string.quality_waterfall)
    val qualityListTitle = stringResource(R.string.quality_list)
    val qualityDetailTitle = stringResource(R.string.quality_detail)
    val qualityIllustTitle = stringResource(R.string.quality_viewer_illust)
    val qualityMangaTitle = stringResource(R.string.quality_viewer_manga)
    val qualityPreloadTitle = stringResource(R.string.quality_manga_preload)
    val contentFilterTitle = stringResource(R.string.settings_content_filter)
    val contentFilterSummary = stringResource(R.string.settings_content_filter_summary)
    val filterR18Title = stringResource(R.string.content_filter_r18)
    val filterR18gTitle = stringResource(R.string.content_filter_r18g)
    val filterAiTitle = stringResource(R.string.content_filter_ai)
    val filterRecSourceTitle = stringResource(R.string.content_filter_recommend_source)
    val filterRecQualityTitle = stringResource(R.string.content_filter_recommend_quality)
    val filterHideBookmarkedTitle = stringResource(R.string.content_filter_hide_bookmarked)
    val filterShowR18RecTitle = stringResource(R.string.content_filter_show_r18_recommend)
    val tagBlockTitle = stringResource(R.string.settings_tag_blocking)
    val tagBlockSummary = stringResource(R.string.settings_tag_blocking_summary)
    val viewerToolbarTitle = stringResource(R.string.settings_viewer_toolbar)
    val viewerToolbarSummary = stringResource(R.string.settings_viewer_toolbar_summary)
    val followingWorksTitle = stringResource(R.string.settings_following_author_works)
    val followingWorksSummary = stringResource(R.string.settings_following_author_works_summary)

    val hapticsTitle = stringResource(R.string.settings_touch_haptics)
    val hapticsSummary = stringResource(R.string.settings_touch_haptics_summary)
    val scrollTopTitle = stringResource(R.string.settings_scroll_to_top)
    val scrollTopSummary = stringResource(R.string.settings_scroll_to_top_summary)
    val leftHandedTitle = stringResource(R.string.settings_left_handed)
    val leftHandedSummary = stringResource(R.string.settings_left_handed_summary)
    val automationTitle = stringResource(R.string.settings_automation)
    val automationSummary = stringResource(R.string.settings_automation_summary)
    val autoFollowTitle = stringResource(R.string.settings_auto_follow_on_bookmark)
    val autoDownloadTitle = stringResource(R.string.settings_auto_download_on_bookmark)
    val autoBookmarkTitle = stringResource(R.string.settings_auto_bookmark_on_download)
    val privateFollowTitle = stringResource(R.string.settings_default_private_follow)
    val privateBookmarkTitle = stringResource(R.string.settings_default_private_bookmark)
    val autoTranslateTitle = stringResource(R.string.settings_auto_translate)
    val immersiveTitle = stringResource(R.string.settings_immersive_viewing)
    val shareFormatTitle = stringResource(R.string.settings_share_format)
    val shareFormatSummary = stringResource(R.string.settings_share_format_summary)

    val notifTitle = stringResource(R.string.settings_notifications)
    val notifSummary = stringResource(R.string.settings_notifications_summary)
    val notifIntervalTitle = stringResource(R.string.notif_manage_poll_interval)
    val notifWifiTitle = stringResource(R.string.notif_manage_wifi_only)
    val notifQuietTitle = stringResource(R.string.notif_manage_quiet_hours)
    val processTextTitle = stringResource(R.string.settings_process_text_enabled)
    val processTextSummary = stringResource(R.string.settings_process_text_enabled_summary)
    val externalLinksTitle = stringResource(R.string.settings_external_links_enabled)
    val externalLinksSummary = stringResource(R.string.settings_external_links_enabled_summary)
    val openDefaultTitle = stringResource(R.string.settings_open_by_default)
    val openDefaultSummary = stringResource(R.string.settings_open_by_default_summary)

    val networkTitle = stringResource(R.string.settings_network_direct)
    val networkAutoYieldVpnTitle = stringResource(R.string.network_direct_auto_yield_vpn)
    val networkDohTitle = stringResource(R.string.network_direct_doh_provider)
    val networkSniTitle = stringResource(R.string.network_direct_sni_bypass)
    val networkMirrorTitle = stringResource(R.string.network_direct_image_mirror)
    val networkHostsTitle = stringResource(R.string.network_direct_custom_hosts)
    val networkProbeTitle = stringResource(R.string.network_direct_probe_run)
    val downloadTitle = stringResource(R.string.settings_download_feature)
    val downloadSummary = stringResource(R.string.settings_download_feature_summary)
    val browseHistoryTitle = stringResource(R.string.settings_browse_history)
    val browseHistorySummary = stringResource(R.string.settings_browse_history_summary)
    val browseHistoryLimitTitle = stringResource(R.string.browse_history_limit_title)
    val storageTitle = stringResource(R.string.storage_title)
    val clearCacheTitle = stringResource(R.string.settings_clear_cache)
    val webdavTitle = stringResource(R.string.webdav_title)
    val aboutTitle = stringResource(R.string.about_title)
    val homeWidgetsTitle = stringResource(R.string.settings_home_widgets)
    val homeWidgetsSummary = stringResource(R.string.settings_home_widgets_summary)
    val widgetRefreshTitle = stringResource(R.string.widget_pref_refresh_interval)
    val widgetPureFrameTitle = stringResource(R.string.widget_pref_default_pure_frame)
    val widgetAllowR18Title = stringResource(R.string.widget_pref_allow_r18)
    val legacyLayoutTitle = stringResource(R.string.settings_use_legacy_layout)

    return buildList {
        // Card 0: Account
        add(
            SettingsSearchEntry(
                id = "account_manage",
                target = SettingsSearchTarget.ACCOUNT_MANAGE,
                title = accountTitle,
                summary = if (hasAccounts) accountInfoSummary else "",
                section = groupAccount,
                iconKey = SettingsIconKey.ACCOUNT,
                keywords = listOf("account", "login", "uid", "oauth", "账号", "登录", "多账号", "切换账号"),
            ),
        )
        if (loggedIn) {
            add(
                SettingsSearchEntry(
                    id = "account_info",
                    target = SettingsSearchTarget.ACCOUNT_INFO,
                    title = accountInfoTitle,
                    summary = accountInfoSummary,
                    section = groupAccount,
                    iconKey = SettingsIconKey.ACCOUNT_INFO,
                    keywords = listOf("profile", "uid", "premium", "mail", "邮箱", "会员", "个人信息"),
                ),
            )
        }

        // Group 1: Browsing & quality
        add(
            SettingsSearchEntry(
                id = "quality",
                target = SettingsSearchTarget.QUALITY,
                title = qualityTitle,
                summary = qualitySummary,
                section = groupBrowsing,
                iconKey = SettingsIconKey.QUALITY,
                keywords = listOf("quality", "original", "high", "resolution", "hd", "preload", "画质", "清晰度", "原图", "分辨率", "预加载"),
                isQuickAccess = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "content_filter",
                target = SettingsSearchTarget.CONTENT_FILTER,
                title = contentFilterTitle,
                summary = contentFilterSummary,
                section = groupBrowsing,
                iconKey = SettingsIconKey.CONTENT_FILTER,
                keywords = listOf("r18", "r-18", "r18g", "nsfw", "ai", "filter", "blur", "过滤", "模糊", "屏蔽", "推荐"),
                isQuickAccess = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "blocked_tags",
                target = SettingsSearchTarget.BLOCKED_TAGS,
                title = tagBlockTitle,
                summary = tagBlockSummary,
                section = groupBrowsing,
                iconKey = SettingsIconKey.BLOCKED_TAGS,
                keywords = listOf("tag", "block", "blacklist", "标签", "黑名单", "屏蔽"),
            ),
        )
        add(
            SettingsSearchEntry(
                id = "browse_history",
                target = SettingsSearchTarget.BROWSE_HISTORY,
                title = browseHistoryTitle,
                summary = browseHistorySummary,
                section = groupBrowsing,
                iconKey = SettingsIconKey.BROWSE_HISTORY,
                keywords = listOf("history", "browse", "incognito", "limit", "浏览历史", "历史记录", "无痕", "记录上限"),
            ),
        )

        // Group 2: Appearance & interaction
        add(
            SettingsSearchEntry(
                id = "appearance",
                target = SettingsSearchTarget.APPEARANCE,
                title = appearanceTitle,
                summary = "$appearanceLabel · $contourGlowTitle · $sharedViewTitle",
                section = groupAppearanceInteraction,
                iconKey = SettingsIconKey.APPEARANCE,
                keywords = listOf("theme", "dark", "light", "night", "appearance", "主题", "深色", "浅色", "夜间", "外观", "视觉"),
                isQuickAccess = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "viewer_toolbar",
                target = SettingsSearchTarget.VIEWER_TOOLBAR,
                title = viewerToolbarTitle,
                summary = viewerToolbarSummary,
                section = groupAppearanceInteraction,
                iconKey = SettingsIconKey.VIEWER_TOOLBAR,
                keywords = listOf("toolbar", "viewer", "action", "工具栏", "查看器", "按钮", "排序"),
            ),
        )
        add(
            SettingsSearchEntry(
                id = "interaction_page",
                target = SettingsSearchTarget.INTERACTION,
                title = sectionInteraction,
                summary = "$hapticsTitle · $scrollTopTitle · $leftHandedTitle",
                section = groupAppearanceInteraction,
                iconKey = SettingsIconKey.INTERACTION,
                keywords = listOf("interaction", "haptic", "left", "scroll", "fanbox", "交互", "触控", "振动", "左手", "回顶", "入口"),
            ),
        )
        add(
            SettingsSearchEntry(
                id = "automation",
                target = SettingsSearchTarget.AUTOMATION,
                title = automationTitle,
                summary = automationSummary,
                section = groupAppearanceInteraction,
                iconKey = SettingsIconKey.AUTOMATION,
                keywords = listOf("automation", "auto", "private", "immersive", "自动化", "连带", "悄悄关注", "不公开", "沉浸式"),
            ),
        )

        // Group 3: Network, downloads & data
        add(
            SettingsSearchEntry(
                id = "network",
                target = SettingsSearchTarget.NETWORK,
                title = networkTitle,
                summary = "$networkDohTitle · $networkSniTitle · $networkMirrorTitle",
                section = groupNetworkData,
                iconKey = SettingsIconKey.NETWORK,
                keywords = listOf("network", "direct", "doh", "dns", "sni", "mirror", "hosts", "proxy", "vpn", "yield", "直连", "网络", "镜像", "代理", "自动让位"),
                isQuickAccess = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "download",
                target = SettingsSearchTarget.DOWNLOAD,
                title = downloadTitle,
                summary = downloadSummary,
                section = groupNetworkData,
                iconKey = SettingsIconKey.DOWNLOAD,
                keywords = listOf("download", "folder", "filename", "saf", "concurrency", "下载", "目录", "命名", "保存", "并发"),
                isQuickAccess = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "webdav",
                target = SettingsSearchTarget.WEBDAV,
                title = webdavTitle,
                summary = "",
                section = groupNetworkData,
                iconKey = SettingsIconKey.WEBDAV,
                keywords = listOf("webdav", "sync", "backup", "cloud", "encrypt", "同步", "备份", "云同步", "加密"),
                isQuickAccess = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "storage",
                target = SettingsSearchTarget.STORAGE,
                title = storageTitle,
                summary = clearCacheTitle,
                section = groupNetworkData,
                iconKey = SettingsIconKey.STORAGE,
                keywords = listOf("storage", "cache", "clean", "clear", "space", "存储", "缓存", "清理", "空间"),
            ),
        )

        // Group 4: Language, alerts & extensions
        add(
            SettingsSearchEntry(
                id = "language",
                target = SettingsSearchTarget.LANGUAGE,
                title = languageTitle,
                summary = "",
                section = groupLanguageExtensions,
                iconKey = SettingsIconKey.LANGUAGE,
                keywords = listOf("language", "locale", "english", "japanese", "arabic", "中文", "繁體", "日本語", "语言"),
            ),
        )
        add(
            SettingsSearchEntry(
                id = "translation",
                target = SettingsSearchTarget.TRANSLATION,
                title = translationTitle,
                summary = "$translationGoogleTitle · $translationLlmTitle",
                section = groupLanguageExtensions,
                iconKey = SettingsIconKey.TRANSLATION,
                keywords = listOf("translate", "translation", "google", "llm", "openai", "api", "翻译", "模型"),
            ),
        )
        add(
            SettingsSearchEntry(
                id = "notifications",
                target = SettingsSearchTarget.NOTIFICATIONS,
                title = notifTitle,
                summary = notifSummary,
                section = groupLanguageExtensions,
                iconKey = SettingsIconKey.NOTIFICATIONS,
                keywords = listOf("notification", "push", "poll", "wifi", "quiet", "通知", "提醒", "轮询", "静音"),
            ),
        )
        add(
            SettingsSearchEntry(
                id = "external_links_page",
                target = SettingsSearchTarget.EXTERNAL_LINKS,
                title = sectionExternalLinks,
                summary = "$processTextTitle · $externalLinksTitle",
                section = groupLanguageExtensions,
                iconKey = SettingsIconKey.EXTERNAL_LINKS,
                keywords = listOf("external", "link", "deeplink", "process", "text", "pid", "外部链接", "划词", "默认打开"),
            ),
        )
        add(
            SettingsSearchEntry(
                id = "share_format",
                target = SettingsSearchTarget.SHARE_FORMAT,
                title = shareFormatTitle,
                summary = shareFormatSummary,
                section = groupLanguageExtensions,
                iconKey = SettingsIconKey.SHARE_FORMAT,
                keywords = listOf("share", "format", "template", "copy", "分享", "格式", "模板"),
            ),
        )

        // Group 5: More & about
        add(
            SettingsSearchEntry(
                id = "home_widgets",
                target = SettingsSearchTarget.HOME_WIDGETS,
                title = homeWidgetsTitle,
                summary = homeWidgetsSummary,
                section = groupMoreAbout,
                iconKey = SettingsIconKey.HOME_WIDGETS,
                keywords = listOf("widget", "desktop", "launcher", "小组件", "小部件", "桌面", "挂件", "画框"),
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_widget_refresh",
                target = SettingsSearchTarget.HOME_WIDGETS,
                title = widgetRefreshTitle,
                summary = "",
                section = homeWidgetsTitle,
                iconKey = SettingsIconKey.HOME_WIDGETS,
                keywords = listOf("widget", "refresh", "interval", "wifi", "小组件", "刷新", "频率"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_widget_pure_frame",
                target = SettingsSearchTarget.HOME_WIDGETS,
                title = widgetPureFrameTitle,
                summary = "",
                section = homeWidgetsTitle,
                iconKey = SettingsIconKey.HOME_WIDGETS,
                keywords = listOf("widget", "pure", "frame", "纯净", "画框"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_widget_allow_r18",
                target = SettingsSearchTarget.HOME_WIDGETS,
                title = widgetAllowR18Title,
                summary = "",
                section = homeWidgetsTitle,
                iconKey = SettingsIconKey.HOME_WIDGETS,
                keywords = listOf("widget", "r18", "r-18", "nsfw", "小组件", "安全"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "about",
                target = SettingsSearchTarget.ABOUT,
                title = aboutTitle,
                summary = "",
                section = groupMoreAbout,
                iconKey = SettingsIconKey.ABOUT,
                keywords = listOf("about", "version", "update", "license", "github", "关于", "版本", "更新", "许可"),
            ),
        )
        add(
            SettingsSearchEntry(
                id = "legacy_settings",
                target = SettingsSearchTarget.LEGACY_SETTINGS,
                title = legacyLayoutTitle,
                summary = "",
                section = aboutTitle,
                iconKey = SettingsIconKey.LEGACY_SETTINGS,
                keywords = listOf("legacy", "classic", "old", "旧版", "经典", "切换"),
                isSubItem = true,
            ),
        )

        // Direct inline switches (live toggle inside search overlay)
        add(
            SettingsSearchEntry(
                id = "switch_haptics",
                target = SettingsSearchTarget.SWITCH_TOUCH_HAPTICS,
                title = hapticsTitle,
                summary = hapticsSummary,
                section = sectionInteraction,
                iconKey = SettingsIconKey.INTERACTION,
                keywords = listOf("haptic", "vibrate", "vibration", "触控", "振动", "震动", "反馈"),
                isInlineSwitch = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "switch_scroll_top",
                target = SettingsSearchTarget.SWITCH_SCROLL_TO_TOP,
                title = scrollTopTitle,
                summary = scrollTopSummary,
                section = sectionInteraction,
                iconKey = SettingsIconKey.INTERACTION,
                keywords = listOf("scroll", "top", "回顶", "置顶", "底栏"),
                isInlineSwitch = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "switch_left_handed",
                target = SettingsSearchTarget.SWITCH_LEFT_HANDED,
                title = leftHandedTitle,
                summary = leftHandedSummary,
                section = sectionInteraction,
                iconKey = SettingsIconKey.INTERACTION,
                keywords = listOf("left", "hand", "左手", "左撇子", "单手"),
                isInlineSwitch = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "switch_following_works",
                target = SettingsSearchTarget.SWITCH_FOLLOWING_AUTHOR_WORKS,
                title = followingWorksTitle,
                summary = followingWorksSummary,
                section = sectionInteraction,
                iconKey = SettingsIconKey.INTERACTION,
                keywords = listOf("following", "author", "preview", "关注", "作者", "缩略图"),
                isInlineSwitch = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "switch_fanbox",
                target = SettingsSearchTarget.SWITCH_FANBOX_ENTRY,
                title = fanboxTitle,
                summary = fanboxSummary,
                section = sectionInteraction,
                iconKey = SettingsIconKey.INTERACTION,
                keywords = listOf("fanbox", "赞助", "入口"),
                isInlineSwitch = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "switch_process_text",
                target = SettingsSearchTarget.SWITCH_PROCESS_TEXT,
                title = processTextTitle,
                summary = processTextSummary,
                section = sectionExternalLinks,
                iconKey = SettingsIconKey.EXTERNAL_LINKS,
                keywords = listOf("process", "text", "pid", "划词", "直达"),
                isInlineSwitch = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "switch_external_links",
                target = SettingsSearchTarget.SWITCH_EXTERNAL_LINKS,
                title = externalLinksTitle,
                summary = externalLinksSummary,
                section = sectionExternalLinks,
                iconKey = SettingsIconKey.EXTERNAL_LINKS,
                keywords = listOf("external", "link", "deeplink", "pixiv.me", "pixivision", "外部链接", "跳转"),
                isInlineSwitch = true,
            ),
        )
        if (externalLinksEnabled) {
            add(
                SettingsSearchEntry(
                    id = "open_by_default",
                    target = SettingsSearchTarget.OPEN_BY_DEFAULT,
                    title = openDefaultTitle,
                    summary = openDefaultSummary,
                    section = sectionExternalLinks,
                    iconKey = SettingsIconKey.EXTERNAL_LINKS,
                    keywords = listOf("default", "app links", "verify", "domain", "默认打开", "域名验证"),
                ),
            )
        }

        // Deep subpage entries (routed to their parent page)
        add(
            SettingsSearchEntry(
                id = "sub_contour_glow",
                target = SettingsSearchTarget.APPEARANCE,
                title = contourGlowTitle,
                summary = "",
                section = appearanceTitle,
                iconKey = SettingsIconKey.APPEARANCE,
                keywords = listOf("glow", "contour", "轮廓光", "凝光", "光晕"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_shared_view",
                target = SettingsSearchTarget.APPEARANCE,
                title = sharedViewTitle,
                summary = "",
                section = appearanceTitle,
                iconKey = SettingsIconKey.APPEARANCE,
                keywords = listOf("sharedview", "transition", "animation", "一镜到底", "转场", "动画"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_quality_waterfall",
                target = SettingsSearchTarget.QUALITY,
                title = qualityWaterfallTitle,
                summary = "",
                section = qualityTitle,
                iconKey = SettingsIconKey.QUALITY,
                keywords = listOf("waterfall", "grid", "thumbnail", "瀑布流", "缩略图"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_quality_list",
                target = SettingsSearchTarget.QUALITY,
                title = qualityListTitle,
                summary = "",
                section = qualityTitle,
                iconKey = SettingsIconKey.QUALITY,
                keywords = listOf("list", "card", "列表"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_quality_detail",
                target = SettingsSearchTarget.QUALITY,
                title = qualityDetailTitle,
                summary = "",
                section = qualityTitle,
                iconKey = SettingsIconKey.QUALITY,
                keywords = listOf("detail", "详情"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_quality_illust",
                target = SettingsSearchTarget.QUALITY,
                title = qualityIllustTitle,
                summary = "",
                section = qualityTitle,
                iconKey = SettingsIconKey.QUALITY,
                keywords = listOf("illust", "viewer", "original", "插画", "原图", "全屏"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_quality_manga",
                target = SettingsSearchTarget.QUALITY,
                title = qualityMangaTitle,
                summary = "",
                section = qualityTitle,
                iconKey = SettingsIconKey.QUALITY,
                keywords = listOf("manga", "viewer", "漫画", "全屏"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_quality_preload",
                target = SettingsSearchTarget.QUALITY,
                title = qualityPreloadTitle,
                summary = "",
                section = qualityTitle,
                iconKey = SettingsIconKey.QUALITY,
                keywords = listOf("preload", "prefetch", "manga", "预加载", "漫画"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_filter_r18",
                target = SettingsSearchTarget.CONTENT_FILTER,
                title = filterR18Title,
                summary = "",
                section = contentFilterTitle,
                iconKey = SettingsIconKey.CONTENT_FILTER,
                keywords = listOf("r18", "r-18", "nsfw", "年龄"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_filter_r18g",
                target = SettingsSearchTarget.CONTENT_FILTER,
                title = filterR18gTitle,
                summary = "",
                section = contentFilterTitle,
                iconKey = SettingsIconKey.CONTENT_FILTER,
                keywords = listOf("r18g", "r-18g", "gore"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_filter_ai",
                target = SettingsSearchTarget.CONTENT_FILTER,
                title = filterAiTitle,
                summary = "",
                section = contentFilterTitle,
                iconKey = SettingsIconKey.CONTENT_FILTER,
                keywords = listOf("ai", "generated", "人工智能"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_filter_rec_source",
                target = SettingsSearchTarget.CONTENT_FILTER,
                title = filterRecSourceTitle,
                summary = "",
                section = contentFilterTitle,
                iconKey = SettingsIconKey.CONTENT_FILTER,
                keywords = listOf("recommend", "source", "app", "web", "推荐源"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_filter_rec_quality",
                target = SettingsSearchTarget.CONTENT_FILTER,
                title = filterRecQualityTitle,
                summary = "",
                section = contentFilterTitle,
                iconKey = SettingsIconKey.CONTENT_FILTER,
                keywords = listOf("recommend", "filter", "推荐", "过滤"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_filter_hide_bookmarked",
                target = SettingsSearchTarget.CONTENT_FILTER,
                title = filterHideBookmarkedTitle,
                summary = "",
                section = contentFilterTitle,
                iconKey = SettingsIconKey.CONTENT_FILTER,
                keywords = listOf("bookmark", "hide", "隐藏", "已收藏"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_filter_show_r18_rec",
                target = SettingsSearchTarget.CONTENT_FILTER,
                title = filterShowR18RecTitle,
                summary = "",
                section = contentFilterTitle,
                iconKey = SettingsIconKey.CONTENT_FILTER,
                keywords = listOf("r18", "recommend", "web", "cookie", "推荐"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_auto_follow",
                target = SettingsSearchTarget.AUTOMATION,
                title = autoFollowTitle,
                summary = "",
                section = automationTitle,
                iconKey = SettingsIconKey.AUTOMATION,
                keywords = listOf("follow", "bookmark", "收藏", "关注"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_auto_download",
                target = SettingsSearchTarget.AUTOMATION,
                title = autoDownloadTitle,
                summary = "",
                section = automationTitle,
                iconKey = SettingsIconKey.AUTOMATION,
                keywords = listOf("download", "bookmark", "收藏", "下载"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_auto_bookmark",
                target = SettingsSearchTarget.AUTOMATION,
                title = autoBookmarkTitle,
                summary = "",
                section = automationTitle,
                iconKey = SettingsIconKey.AUTOMATION,
                keywords = listOf("bookmark", "download", "下载", "收藏"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_private_follow",
                target = SettingsSearchTarget.AUTOMATION,
                title = privateFollowTitle,
                summary = "",
                section = automationTitle,
                iconKey = SettingsIconKey.AUTOMATION,
                keywords = listOf("private", "follow", "悄悄关注", "隐私"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_private_bookmark",
                target = SettingsSearchTarget.AUTOMATION,
                title = privateBookmarkTitle,
                summary = "",
                section = automationTitle,
                iconKey = SettingsIconKey.AUTOMATION,
                keywords = listOf("private", "bookmark", "不公开", "隐私"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_auto_translate",
                target = SettingsSearchTarget.AUTOMATION,
                title = autoTranslateTitle,
                summary = "",
                section = automationTitle,
                iconKey = SettingsIconKey.AUTOMATION,
                keywords = listOf("translate", "auto", "自动翻译"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_immersive_viewing",
                target = SettingsSearchTarget.AUTOMATION,
                title = immersiveTitle,
                summary = "",
                section = automationTitle,
                iconKey = SettingsIconKey.AUTOMATION,
                keywords = listOf("immersive", "viewer", "沉浸式", "直达"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_translation_target",
                target = SettingsSearchTarget.TRANSLATION,
                title = translationTargetTitle,
                summary = "",
                section = translationTitle,
                iconKey = SettingsIconKey.TRANSLATION,
                keywords = listOf("target", "language", "目标语言", "翻译"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_translation_llm",
                target = SettingsSearchTarget.TRANSLATION,
                title = translationLlmTitle,
                summary = "",
                section = translationTitle,
                iconKey = SettingsIconKey.TRANSLATION,
                keywords = listOf("llm", "openai", "deepseek", "gemini", "apikey", "自定义模型"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_network_vpn_yield",
                target = SettingsSearchTarget.NETWORK,
                title = networkAutoYieldVpnTitle,
                summary = "",
                section = networkTitle,
                iconKey = SettingsIconKey.NETWORK,
                keywords = listOf("vpn", "yield", "proxy", "让位", "自动让位", "代理"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_network_doh",
                target = SettingsSearchTarget.NETWORK,
                title = networkDohTitle,
                summary = "",
                section = networkTitle,
                iconKey = SettingsIconKey.NETWORK,
                keywords = listOf("doh", "dns", "alidns", "dnspod", "cloudflare"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_network_sni",
                target = SettingsSearchTarget.NETWORK,
                title = networkSniTitle,
                summary = "",
                section = networkTitle,
                iconKey = SettingsIconKey.NETWORK,
                keywords = listOf("sni", "tls", "bypass", "绕过"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_network_mirror",
                target = SettingsSearchTarget.NETWORK,
                title = networkMirrorTitle,
                summary = "",
                section = networkTitle,
                iconKey = SettingsIconKey.NETWORK,
                keywords = listOf("mirror", "pximg", "图床", "镜像"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_network_hosts",
                target = SettingsSearchTarget.NETWORK,
                title = networkHostsTitle,
                summary = "",
                section = networkTitle,
                iconKey = SettingsIconKey.NETWORK,
                keywords = listOf("hosts", "ip", "自定义"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_network_probe",
                target = SettingsSearchTarget.NETWORK,
                title = networkProbeTitle,
                summary = "",
                section = networkTitle,
                iconKey = SettingsIconKey.NETWORK,
                keywords = listOf("probe", "test", "ping", "连通性", "测试"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_notif_interval",
                target = SettingsSearchTarget.NOTIFICATIONS,
                title = notifIntervalTitle,
                summary = "",
                section = notifTitle,
                iconKey = SettingsIconKey.NOTIFICATIONS,
                keywords = listOf("poll", "interval", "轮询", "频率", "间隔"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_notif_wifi",
                target = SettingsSearchTarget.NOTIFICATIONS,
                title = notifWifiTitle,
                summary = "",
                section = notifTitle,
                iconKey = SettingsIconKey.NOTIFICATIONS,
                keywords = listOf("wifi", "流量", "通知"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_notif_quiet",
                target = SettingsSearchTarget.NOTIFICATIONS,
                title = notifQuietTitle,
                summary = "",
                section = notifTitle,
                iconKey = SettingsIconKey.NOTIFICATIONS,
                keywords = listOf("quiet", "dnd", "静音", "免打扰"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_browse_history_limit",
                target = SettingsSearchTarget.BROWSE_HISTORY,
                title = browseHistoryLimitTitle,
                summary = "",
                section = browseHistoryTitle,
                iconKey = SettingsIconKey.BROWSE_HISTORY,
                keywords = listOf("incognito", "无痕", "30", "60", "120", "unlimited", "不限制", "上限"),
                isSubItem = true,
            ),
        )
        add(
            SettingsSearchEntry(
                id = "sub_clear_cache",
                target = SettingsSearchTarget.STORAGE,
                title = clearCacheTitle,
                summary = "",
                section = storageTitle,
                iconKey = SettingsIconKey.STORAGE,
                keywords = listOf("cache", "clear", "clean", "缓存", "清除", "清理"),
                isSubItem = true,
            ),
        )
    }
}
