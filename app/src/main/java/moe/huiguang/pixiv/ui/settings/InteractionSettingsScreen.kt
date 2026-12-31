/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.components.SwitchSettingItem

/**
 * Secondary settings subpage (`设置 -> 交互与浏览`) housing touch/navigation
 * ergonomics and optional browsing entry toggles (no leading icons per COUI rules).
 */
@Composable
fun InteractionSettingsScreen(
    settings: SettingsStore,
    onBack: () -> Unit,
) {
    val state by settings.state.collectAsState()

    SettingsSubpageScaffold(
        title = stringResource(R.string.settings_interaction_browsing),
        onBack = onBack,
    ) {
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
                last = true,
                onCheckedChange = { settings.setLeftHanded(it) },
            )
        }

        Group(title = stringResource(R.string.settings_group_browsing_entries)) {
            SwitchSettingItem(
                title = stringResource(R.string.settings_following_author_works),
                summary = stringResource(R.string.settings_following_author_works_summary),
                checked = state.showFollowingAuthorWorks,
                first = true,
                onCheckedChange = { settings.setShowFollowingAuthorWorks(it) },
            )
            Divider()
            SwitchSettingItem(
                title = stringResource(R.string.settings_show_fanbox_entry),
                summary = stringResource(R.string.settings_show_fanbox_entry_summary),
                checked = state.showFanboxEntry,
                last = true,
                onCheckedChange = settings::setShowFanboxEntry,
            )
        }
    }
}
