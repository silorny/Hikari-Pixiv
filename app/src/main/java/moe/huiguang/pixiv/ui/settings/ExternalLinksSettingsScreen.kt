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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.SwitchSettingItem
import moe.huiguang.pixiv.design.components.settingRowMinHeight
import moe.huiguang.pixiv.design.components.settingRowPadding
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.nav.ExternalLinkIntegration

/**
 * Secondary settings subpage (`设置 -> 外部链接`) configuring PROCESS_TEXT,
 * external Pixiv App Links, and Android's "Open by default" verification status
 * (no leading icons per COUI rules).
 */
@Composable
fun ExternalLinksSettingsScreen(
    settings: SettingsStore,
    onBack: () -> Unit,
) {
    val state by settings.state.collectAsState()
    val colors = CouiPageDefaults.themeColors()
    val context = LocalContext.current
    val resources = LocalResources.current
    val lifecycleOwner = LocalLifecycleOwner.current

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

    fun openByDefaultSettings() {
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
    }

    DisposableEffect(lifecycleOwner, state.externalAppLinksEnabled) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val warn = awaitingOpenByDefaultReturn
                awaitingOpenByDefaultReturn = false
                refreshExternalLinksApproval(warnIfUnselected = warn)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    SettingsSubpageScaffold(
        title = stringResource(R.string.settings_external_links),
        onBack = onBack,
    ) {
        Group {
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
                    onClick = touchAction { openByDefaultSettings() },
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
    }
}
