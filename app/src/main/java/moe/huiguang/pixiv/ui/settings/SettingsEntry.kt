/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.store.ThemeMode
import moe.huiguang.pixiv.design.components.NavigationItem
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.SettingValueTrailing
import moe.huiguang.pixiv.design.components.SettingsIconTone
import moe.huiguang.pixiv.design.components.SettingsLeadingIcon
import moe.huiguang.pixiv.design.icons.LucideThin

/** The two single-row links on the path to the theme picker, also used by SharedView. */
@Composable
internal fun SettingsEntry(
    mode: ThemeMode? = null,
    enabled: Boolean = true,
    selected: Boolean = false,
    disableSharedMotion: Boolean = false,
    showIcon: Boolean = true,
    inTwoPane: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = CouiPageDefaults.themeColors()
    val label = if (mode == null) R.string.settings_title else R.string.settings_appearance_effects
    val useModernStyle = mode != null && showIcon
    NavigationItem(
        identity = label,
        radius = if (mode == null) 20.dp else 24.dp,
        enabled = enabled,
        selected = selected,
        disableSharedMotion = disableSharedMotion,
        icon = if (useModernStyle) {
            {
                SettingsLeadingIcon(
                    imageVector = LucideThin.Palette,
                    tone = SettingsIconTone.INDIGO,
                    enabled = enabled,
                    selected = selected,
                )
            }
        } else {
            null
        },
        first = mode != null,
        onClick = onClick,
        summary = if (mode != null && !showIcon) {
            @Composable {
                Text(
                    text = stringResource(mode.labelResource()),
                    kind = CouiTextKind.ItemSummary,
                    color = if (enabled) colors.summary else colors.disabled,
                )
            }
        } else {
            null
        },
        trailing = {
            if (useModernStyle) {
                SettingValueTrailing(
                    value = stringResource(mode.labelResource()),
                    enabled = enabled,
                    maxWidth = if (inTwoPane) 104.dp else 152.dp,
                )
            } else {
                NextChevron()
            }
        },
    ) {
        Text(
            text = stringResource(label),
            kind = CouiTextKind.ItemTitle,
            color = if (enabled) colors.title else colors.disabled,
        )
    }
}
