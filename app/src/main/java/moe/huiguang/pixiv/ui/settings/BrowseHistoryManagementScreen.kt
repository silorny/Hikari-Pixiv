/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.settings

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.Dialog
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.slider.Slider
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import kotlin.math.roundToInt
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.store.BrowseHistoryLimit
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.components.NavigationItem
import moe.huiguang.pixiv.design.components.SettingValueTrailing
import moe.huiguang.pixiv.design.components.settingRowMinHeight
import moe.huiguang.pixiv.design.components.settingRowPadding
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.rememberAdaptiveDialogPlacement

@Composable
internal fun browseHistoryLimitLabel(limit: BrowseHistoryLimit): String = when (limit) {
    BrowseHistoryLimit.INCOGNITO -> stringResource(R.string.browse_history_step_incognito)
    BrowseHistoryLimit.UNLIMITED -> stringResource(R.string.browse_history_step_unlimited)
    else -> stringResource(R.string.browse_history_limit_count_fmt, limit.maxEntries ?: 60)
}

@Composable
private fun browseHistoryStepLabel(limit: BrowseHistoryLimit): String = when (limit) {
    BrowseHistoryLimit.INCOGNITO -> stringResource(R.string.browse_history_step_incognito)
    BrowseHistoryLimit.UNLIMITED -> stringResource(R.string.browse_history_step_unlimited)
    else -> (limit.maxEntries ?: 60).toString()
}

/** Secondary settings page for browse history retention cap and saved-record actions. */
@Composable
fun BrowseHistoryManagementScreen(
    settings: SettingsStore,
    onBack: () -> Unit,
    onOpenHistory: () -> Unit,
) {
    val state by settings.state.collectAsState()
    val colors = CouiPageDefaults.themeColors()
    val dark = CouiTheme.isDark
    val windowBackdrop = rememberCouiWindowBackdrop()
    val context = LocalContext.current
    val resources = LocalResources.current

    var draftStep by remember { mutableFloatStateOf(state.browseHistoryLimit.stepIndex.toFloat()) }
    LaunchedEffect(state.browseHistoryLimit) {
        draftStep = state.browseHistoryLimit.stepIndex.toFloat()
    }
    val selectedLimit = BrowseHistoryLimit.fromStepIndex(draftStep.roundToInt())
    val limitTitle = stringResource(R.string.browse_history_limit_title)
    var confirmTrimExcessVisible by rememberSaveable { mutableStateOf(false) }
    var confirmClearVisible by rememberSaveable { mutableStateOf(false) }

    SettingsSubpageScaffold(
        title = stringResource(R.string.settings_browse_history),
        onBack = onBack,
    ) {
        Group(
            title = stringResource(R.string.browse_history_limit_group),
            footer = stringResource(R.string.browse_history_limit_footer),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = limitTitle,
                        kind = CouiTextKind.ItemTitle,
                        color = colors.title,
                    )
                    Text(
                        text = browseHistoryLimitLabel(selectedLimit),
                        kind = CouiTextKind.ItemValue,
                        color = if (selectedLimit.isIncognito) colors.summary else colors.accent,
                    )
                }
                Slider(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = limitTitle },
                    value = draftStep,
                    onValueChange = { draftStep = it },
                    valueRange = 0f..BrowseHistoryLimit.entries.lastIndex.toFloat(),
                    steps = BrowseHistoryLimit.entries.size - 2,
                    showTickMarks = true,
                    hapticEnabled = state.touchHaptics,
                    onValueChangeFinished = {
                        val chosen = BrowseHistoryLimit.fromStepIndex(draftStep.roundToInt())
                        draftStep = chosen.stepIndex.toFloat()
                        settings.setBrowseHistoryLimit(chosen)
                    },
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    BrowseHistoryLimit.entries.forEach { option ->
                        val active = option == selectedLimit
                        Text(
                            text = browseHistoryStepLabel(option),
                            kind = CouiTextKind.ItemSummary,
                            color = if (active) colors.accent else colors.summary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .softClickable(role = Role.Button) {
                                    draftStep = option.stepIndex.toFloat()
                                    settings.setBrowseHistoryLimit(option)
                                }
                                .padding(vertical = 2.dp),
                        )
                    }
                }
            }
        }

        val hasHistory = state.history.isNotEmpty()
        val excessCount = state.excessHistoryCount
        val hasExcess = excessCount > 0
        val savedCountLabel = if (hasHistory) {
            stringResource(R.string.browse_history_saved_count_fmt, state.history.size)
        } else {
            stringResource(R.string.browse_history_saved_empty)
        }
        val destructive = CouiDialogDefaults.colors(dark).destructive

        Group(title = stringResource(R.string.browse_history_records_group)) {
            NavigationItem(
                identity = "browse_history_saved",
                first = true,
                onClick = onOpenHistory,
                trailing = {
                    SettingValueTrailing(
                        value = savedCountLabel,
                        enabled = true,
                    )
                },
            ) {
                Text(
                    text = stringResource(R.string.browse_history_saved_title),
                    kind = CouiTextKind.ItemTitle,
                    color = colors.title,
                )
            }
            Divider()
            Item(
                modifier = Modifier.settingRowMinHeight(),
                contentPadding = settingRowPadding(),
                enabled = hasExcess,
                onClick = touchAction { confirmTrimExcessVisible = true },
                summary = {
                    Text(
                        text = if (hasExcess) {
                            stringResource(R.string.browse_history_trim_excess_summary_fmt, excessCount)
                        } else {
                            stringResource(R.string.browse_history_trim_excess_none)
                        },
                        kind = CouiTextKind.ItemSummary,
                        color = if (hasExcess) colors.summary else colors.disabled,
                    )
                },
            ) {
                Text(
                    text = stringResource(R.string.browse_history_trim_excess_action),
                    kind = CouiTextKind.ItemTitle,
                    color = if (hasExcess) destructive else colors.disabled,
                )
            }
            Divider()
            Item(
                modifier = Modifier.settingRowMinHeight(last = true),
                contentPadding = settingRowPadding(last = true),
                enabled = hasHistory,
                onClick = touchAction { confirmClearVisible = true },
            ) {
                Text(
                    text = stringResource(R.string.browse_history_clear_action),
                    kind = CouiTextKind.ItemTitle,
                    color = if (hasHistory) destructive else colors.disabled,
                )
            }
        }
    }

    val dialogMaterial = if (CouiDialogDefaults.isMaterialSupported() && windowBackdrop != null) {
        CouiDialogDefaults.material(dark)
    } else {
        null
    }
    val destructiveColors = CouiDialogDefaults.primaryActionColors(
        CouiDialogDefaults.colors(dark).destructive,
    )

    Dialog(
        visible = confirmTrimExcessVisible,
        onDismissRequest = { confirmTrimExcessVisible = false },
        title = stringResource(R.string.browse_history_trim_excess_action),
        message = stringResource(
            R.string.browse_history_trim_excess_confirm_message_fmt,
            state.excessHistoryCount,
            state.browseHistoryLimit.maxEntries ?: 0,
        ),
        placement = rememberAdaptiveDialogPlacement(),
        material = dialogMaterial,
        backdrop = windowBackdrop,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.action_confirm),
            style = CouiDialogActionStyle.Primary,
            colors = destructiveColors,
            onClick = touchAction(HapticFeedbackType.Confirm) {
                settings.trimHistoryToLimit()
                confirmTrimExcessVisible = false
                Toast.makeText(
                    context,
                    resources.getString(R.string.browse_history_trimmed_toast),
                    Toast.LENGTH_SHORT,
                ).show()
            },
        ),
        dismissAction = CouiDialogAction(
            text = stringResource(R.string.action_cancel),
            onClick = touchAction { confirmTrimExcessVisible = false },
        ),
    )

    Dialog(
        visible = confirmClearVisible,
        onDismissRequest = { confirmClearVisible = false },
        title = stringResource(R.string.browse_history_clear_action),
        message = stringResource(R.string.browse_history_clear_confirm_message),
        placement = rememberAdaptiveDialogPlacement(),
        material = dialogMaterial,
        backdrop = windowBackdrop,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.action_confirm),
            style = CouiDialogActionStyle.Primary,
            colors = destructiveColors,
            onClick = touchAction(HapticFeedbackType.Confirm) {
                settings.clearHistory()
                confirmClearVisible = false
                Toast.makeText(
                    context,
                    resources.getString(R.string.browse_history_cleared_toast),
                    Toast.LENGTH_SHORT,
                ).show()
            },
        ),
        dismissAction = CouiDialogAction(
            text = stringResource(R.string.action_cancel),
            onClick = touchAction { confirmClearVisible = false },
        ),
    )
}
