/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.menu.couiMenuAnchor
import com.itos.coui.menu.rememberCouiMenuAnchor
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.net.TranslationProvider
import moe.huiguang.pixiv.data.store.ImmersiveViewingMask
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.components.NavigationItem
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.SwitchSettingItem
import moe.huiguang.pixiv.design.components.touchAction

/**
 * Secondary subpage (`设置 -> 互动 -> 自动化`) configuring linked automatic
 * actions triggered around bookmarking and downloading (all disabled by default).
 */
@Composable
fun AutomationSettingsScreen(
    settings: SettingsStore,
    onBack: () -> Unit,
    onOpenViewerToolbarSettings: () -> Unit = {},
) {
    val state by settings.state.collectAsState()

    SettingsSubpageScaffold(
        title = stringResource(R.string.settings_automation),
        onBack = onBack,
    ) {
        Group(title = stringResource(R.string.settings_automation_group)) {
            SwitchSettingItem(
                title = stringResource(R.string.settings_auto_follow_on_bookmark),
                summary = stringResource(R.string.settings_auto_follow_on_bookmark_summary),
                checked = state.autoFollowOnBookmark,
                onCheckedChange = { settings.setAutoFollowOnBookmark(it) },
            )
            Divider()
            SwitchSettingItem(
                title = stringResource(R.string.settings_auto_download_on_bookmark),
                summary = stringResource(R.string.settings_auto_download_on_bookmark_summary),
                checked = state.autoDownloadOnBookmark,
                onCheckedChange = { settings.setAutoDownloadOnBookmark(it) },
            )
            Divider()
            SwitchSettingItem(
                title = stringResource(R.string.settings_auto_bookmark_on_download),
                summary = stringResource(R.string.settings_auto_bookmark_on_download_summary),
                checked = state.autoBookmarkOnDownload,
                onCheckedChange = { settings.setAutoBookmarkOnDownload(it) },
            )
        }

        Group(title = stringResource(R.string.settings_automation_privacy_group)) {
            SwitchSettingItem(
                title = stringResource(R.string.settings_default_private_follow),
                summary = stringResource(R.string.settings_default_private_follow_summary),
                checked = state.defaultPrivateFollow,
                onCheckedChange = { settings.setDefaultPrivateFollow(it) },
            )
            Divider()
            SwitchSettingItem(
                title = stringResource(R.string.settings_default_private_bookmark),
                summary = stringResource(R.string.settings_default_private_bookmark_summary),
                checked = state.defaultPrivateBookmark,
                onCheckedChange = { settings.setDefaultPrivateBookmark(it) },
            )
        }

        Group(title = stringResource(R.string.settings_automation_translation_group)) {
            SwitchSettingItem(
                title = stringResource(R.string.settings_auto_translate),
                summary = stringResource(
                    if (state.translationProvider == TranslationProvider.OFF) {
                        R.string.settings_auto_translate_summary_disabled
                    } else {
                        R.string.settings_auto_translate_summary
                    },
                ),
                checked = state.autoTranslate,
                onCheckedChange = { settings.setAutoTranslate(it) },
            )
        }

        Group(title = stringResource(R.string.settings_automation_browsing_group)) {
            val anchor = rememberCouiMenuAnchor()
            var immersiveMenuExpanded by remember { mutableStateOf(false) }
            val haptics = LocalHapticFeedback.current
            val colors = CouiPageDefaults.themeColors()
            val rowSource = remember { MutableInteractionSource() }
            val illustLabel = stringResource(R.string.filter_illust)
            val mangaLabel = stringResource(R.string.filter_manga)
            val novelLabel = stringResource(R.string.filter_novel)
            val mask = state.immersiveViewingMask
            val valueText = when (mask) {
                ImmersiveViewingMask.NONE -> stringResource(R.string.translation_provider_off)
                ImmersiveViewingMask.ALL -> stringResource(R.string.filter_all)
                else -> buildList {
                    if ((mask and ImmersiveViewingMask.ILLUST) != 0) add(illustLabel)
                    if ((mask and ImmersiveViewingMask.MANGA) != 0) add(mangaLabel)
                    if ((mask and ImmersiveViewingMask.NOVEL) != 0) add(novelLabel)
                }.joinToString(" · ")
            }
            Box {
                Item(
                    modifier = Modifier
                        .couiMenuAnchor(anchor)
                        .couiButtonFeedback(
                            dark = CouiTheme.isDark,
                            interactionSource = rowSource,
                            list = true,
                            hoverLocked = immersiveMenuExpanded,
                        )
                        .clickable(
                            interactionSource = rowSource,
                            indication = null,
                            onClick = touchAction { anchor.open { immersiveMenuExpanded = true } },
                        ),
                    summary = {
                        Text(
                            text = stringResource(R.string.settings_immersive_viewing_summary),
                            kind = CouiTextKind.ItemSummary,
                            color = colors.summary,
                        )
                    },
                    trailing = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = valueText,
                                kind = CouiTextKind.ItemSummary,
                                color = colors.summary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 160.dp),
                            )
                            Icon(
                                imageVector = CouiIcons.Outlined.Popup,
                                contentDescription = null,
                                tint = colors.summary,
                            )
                        }
                    },
                ) {
                    Text(
                        text = stringResource(R.string.settings_immersive_viewing),
                        kind = CouiTextKind.ItemTitle,
                        color = colors.title,
                    )
                }
                Menu(
                    anchor = anchor,
                    expanded = immersiveMenuExpanded,
                    showSelectionCheckmark = true,
                    onDismissRequest = { immersiveMenuExpanded = false },
                    items = listOf(
                        CouiMenuItem(
                            value = ImmersiveViewingMask.ILLUST,
                            text = illustLabel,
                            selected = (mask and ImmersiveViewingMask.ILLUST) != 0,
                        ),
                        CouiMenuItem(
                            value = ImmersiveViewingMask.MANGA,
                            text = mangaLabel,
                            selected = (mask and ImmersiveViewingMask.MANGA) != 0,
                        ),
                        CouiMenuItem(
                            value = ImmersiveViewingMask.NOVEL,
                            text = novelLabel,
                            selected = (mask and ImmersiveViewingMask.NOVEL) != 0,
                        ),
                    ),
                    onItemClick = { item ->
                        val next = state.immersiveViewingMask xor item.value
                        val nowChecked = (next and item.value) != 0
                        haptics.performHapticFeedback(
                            if (nowChecked) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff,
                        )
                        settings.setImmersiveViewingMask(next)
                    },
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
        }
    }
}
