/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.settings

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.CouiDialogPlacement
import com.itos.coui.dialog.Dialog
import com.itos.coui.dialog.InputDialog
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
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.textfield.CouiTextFieldDefaults
import com.itos.coui.textfield.UnderlinedTextField
import com.itos.coui.theme.CouiTheme
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.net.DirectDohProvider
import moe.huiguang.pixiv.data.net.DirectNetworkConfig
import moe.huiguang.pixiv.data.net.DirectNetworkSupport
import moe.huiguang.pixiv.data.net.DirectProbeResult
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.WindowWidthTier
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.SwitchSettingItem
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.components.touchSelection
import moe.huiguang.pixiv.design.rememberWindowWidthTier
import okhttp3.OkHttpClient

private const val CUSTOM_MIRROR_SENTINEL = "__custom__"

/**
 * Secondary settings page for direct Pixiv connectivity, DoH resolution,
 * optional image mirror rewriting, custom hosts mapping, and connectivity probes.
 */
@Composable
fun NetworkSettingsScreen(
    settings: SettingsStore,
    directNetwork: DirectNetworkSupport,
    apiClient: OkHttpClient,
    onBack: () -> Unit,
) {
    val state by settings.state.collectAsState()
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val destructiveColor = CouiDialogDefaults.colors(dark).destructive
    val windowBackdrop = rememberCouiWindowBackdrop()
    val dialogMaterial = if (CouiDialogDefaults.isMaterialSupported() && windowBackdrop != null) {
        CouiDialogDefaults.material(dark)
    } else {
        null
    }
    val dialogPlacement = if (rememberWindowWidthTier() != WindowWidthTier.Compact) {
        CouiDialogPlacement.Center
    } else {
        CouiDialogPlacement.Bottom
    }
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    var probing by remember { mutableStateOf(false) }
    var probeResults by remember { mutableStateOf<List<DirectProbeResult>>(emptyList()) }

    var customDohDialogVisible by rememberSaveable { mutableStateOf(false) }
    var customMirrorDialogVisible by rememberSaveable { mutableStateOf(false) }
    var customHostsDialogVisible by rememberSaveable { mutableStateOf(false) }
    var resetDialogVisible by rememberSaveable { mutableStateOf(false) }

    val customDohDraft = rememberTextFieldState(initialText = state.directCustomDohUrl)
    val customMirrorDraft = rememberTextFieldState(initialText = "")
    val customHostsDraft = rememberTextFieldState(initialText = state.directCustomHostsRaw)

    val dohOptions = listOf(
        DirectDohProvider.DNSPOD to stringResource(R.string.network_direct_doh_dnspod),
        DirectDohProvider.ALIDNS to stringResource(R.string.network_direct_doh_alidns),
        DirectDohProvider.CLOUDFLARE_IP to stringResource(R.string.network_direct_doh_cloudflare),
        DirectDohProvider.DNS_SB to stringResource(R.string.network_direct_doh_dnssb),
        DirectDohProvider.CUSTOM to stringResource(R.string.network_direct_doh_custom),
    )

    val mirrorOffLabel = stringResource(R.string.network_direct_image_mirror_off)
    val mirrorCustomLabel = stringResource(R.string.network_direct_image_mirror_custom)
    val mirrorPresets = DirectNetworkConfig.IMAGE_MIRROR_PRESETS
    val isCustomMirror = state.directImageMirrorHost.isNotBlank() &&
        state.directImageMirrorHost !in mirrorPresets
    val mirrorOptions = buildList {
        add("" to mirrorOffLabel)
        mirrorPresets.forEach { host -> add(host to host) }
        add(CUSTOM_MIRROR_SENTINEL to mirrorCustomLabel)
    }
    val selectedMirrorKey = when {
        state.directImageMirrorHost.isBlank() -> ""
        isCustomMirror -> CUSTOM_MIRROR_SENTINEL
        else -> state.directImageMirrorHost
    }
    val mirrorValueText = state.directImageMirrorHost.ifBlank { mirrorOffLabel }
    val customHostsCount = state.directNetworkConfig.parsedCustomHosts.size

    SettingsSubpageScaffold(
        title = stringResource(R.string.network_direct_title),
        onBack = onBack,
    ) {
        Group(title = stringResource(R.string.network_direct_group_basic)) {
            SwitchSettingItem(
                title = stringResource(R.string.network_direct_enable),
                summary = stringResource(R.string.network_direct_enable_summary),
                checked = state.directAccessEnabled,
                onCheckedChange = settings::setDirectAccessEnabled,
            )
            Divider()
            SwitchSettingItem(
                title = stringResource(R.string.network_direct_sni_bypass),
                summary = stringResource(R.string.network_direct_sni_bypass_summary),
                checked = state.directSniBypass,
                onCheckedChange = settings::setDirectSniBypass,
                enabled = state.directAccessEnabled,
            )
        }

        Group(title = stringResource(R.string.network_direct_group_probe)) {
            Item(
                enabled = !probing,
                onClick = touchAction(HapticFeedbackType.Confirm) {
                    if (probing) return@touchAction
                    scope.launch {
                        probing = true
                        try {
                            probeResults = directNetwork.probeConnectivity(apiClient)
                        } finally {
                            probing = false
                        }
                    }
                },
                summary = {
                    Text(
                        text = stringResource(R.string.network_direct_probe_summary),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                },
                trailing = {
                    if (!probing) {
                        NextChevron()
                    }
                },
            ) {
                Text(
                    text = stringResource(
                        if (probing) R.string.network_direct_probe_running
                        else R.string.network_direct_probe_run,
                    ),
                    kind = CouiTextKind.ItemTitle,
                    color = if (probing) colors.disabled else colors.title,
                )
            }
            Divider()
            if (probeResults.isEmpty()) {
                Item {
                    Text(
                        text = stringResource(R.string.network_direct_probe_idle),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                }
            } else {
                probeResults.forEachIndexed { index, result ->
                    if (index > 0) {
                        Divider()
                    }
                    val okSummary = if (result.ok) {
                        val base = stringResource(
                            R.string.network_direct_probe_ok_fmt,
                            result.httpCode,
                            result.latencyMs,
                        )
                        if (result.resolvedIp.isNotBlank()) "$base · ${result.resolvedIp}" else base
                    } else {
                        stringResource(R.string.network_direct_probe_fail_fmt, result.error)
                    }
                    val statusColor = if (result.ok) colors.accent else destructiveColor
                    Item(
                        summary = {
                            Text(
                                text = okSummary,
                                kind = CouiTextKind.ItemSummary,
                                color = statusColor,
                            )
                        },
                        trailing = {
                            if (result.ok && result.httpCode > 0) {
                                Text(
                                    text = result.httpCode.toString(),
                                    kind = CouiTextKind.ItemSummary,
                                    color = statusColor,
                                    modifier = Modifier.padding(start = 12.dp),
                                )
                            }
                        },
                    ) {
                        Text(
                            text = result.host,
                            kind = CouiTextKind.ItemTitle,
                            color = colors.title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        Group(title = stringResource(R.string.network_direct_group_dns)) {
            DirectMenuSettingItem(
                title = stringResource(R.string.network_direct_doh_provider),
                summary = stringResource(R.string.network_direct_doh_provider_summary),
                options = dohOptions,
                selected = state.directDohProvider,
                enabled = state.directAccessEnabled,
                first = true,
                last = state.directDohProvider != DirectDohProvider.CUSTOM,
                onSelect = settings::setDirectDohProvider,
            )
            if (state.directDohProvider == DirectDohProvider.CUSTOM) {
                Divider()
                Item(
                    enabled = state.directAccessEnabled,
                    onClick = touchAction {
                        customDohDraft.replaceAllText(state.directCustomDohUrl)
                        customDohDialogVisible = true
                    },
                    summary = {
                        Text(
                            text = state.directCustomDohUrl.ifBlank {
                                stringResource(R.string.network_direct_custom_doh_summary_empty)
                            },
                            kind = CouiTextKind.ItemSummary,
                            color = if (state.directAccessEnabled) colors.summary else colors.disabled,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    trailing = { NextChevron() },
                ) {
                    Text(
                        text = stringResource(R.string.network_direct_custom_doh),
                        kind = CouiTextKind.ItemTitle,
                        color = if (state.directAccessEnabled) colors.title else colors.disabled,
                    )
                }
            }
        }

        Group(
            title = stringResource(R.string.network_direct_group_mirror),
            footer = stringResource(R.string.network_direct_mirror_footer),
        ) {
            MenuSettingItem(
                title = stringResource(R.string.network_direct_image_mirror),
                summary = stringResource(R.string.network_direct_image_mirror_summary),
                valueText = mirrorValueText,
                items = mirrorOptions.map { (value, label) ->
                    CouiMenuItem(
                        value = value,
                        text = label,
                        selected = value == selectedMirrorKey,
                    )
                },
                first = true,
                last = !isCustomMirror,
                onSelect = { selected ->
                    if (selected == CUSTOM_MIRROR_SENTINEL) {
                        customMirrorDraft.replaceAllText(
                            if (isCustomMirror) state.directImageMirrorHost else "",
                        )
                        customMirrorDialogVisible = true
                    } else {
                        settings.setDirectImageMirrorHost(selected)
                    }
                },
            )
            if (isCustomMirror) {
                Divider()
                Item(
                    onClick = touchAction {
                        customMirrorDraft.replaceAllText(state.directImageMirrorHost)
                        customMirrorDialogVisible = true
                    },
                    summary = {
                        Text(
                            text = state.directImageMirrorHost,
                            kind = CouiTextKind.ItemSummary,
                            color = colors.summary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    trailing = { NextChevron() },
                ) {
                    Text(
                        text = stringResource(R.string.network_direct_image_mirror_custom),
                        kind = CouiTextKind.ItemTitle,
                        color = colors.title,
                    )
                }
            }
        }

        Group(title = stringResource(R.string.network_direct_group_advanced)) {
            Item(
                onClick = touchAction {
                    customHostsDraft.replaceAllText(state.directCustomHostsRaw)
                    customHostsDialogVisible = true
                },
                summary = {
                    Text(
                        text = if (customHostsCount == 0) {
                            stringResource(R.string.network_direct_custom_hosts_summary_empty)
                        } else {
                            stringResource(
                                R.string.network_direct_custom_hosts_summary_count,
                                customHostsCount,
                            )
                        },
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                },
                trailing = { NextChevron() },
            ) {
                Text(
                    text = stringResource(R.string.network_direct_custom_hosts),
                    kind = CouiTextKind.ItemTitle,
                    color = colors.title,
                )
            }
            Divider()
            Item(
                onClick = touchAction { resetDialogVisible = true },
                summary = {
                    Text(
                        text = stringResource(R.string.network_direct_reset_summary),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                },
            ) {
                Text(
                    text = stringResource(R.string.network_direct_reset),
                    kind = CouiTextKind.ItemTitle,
                    color = destructiveColor,
                )
            }
        }
    }

    // All dialogs stay permanently composed and animate via `visible`.
    InputDialog(
        state = customDohDraft,
        visible = customDohDialogVisible,
        onDismissRequest = { customDohDialogVisible = false },
        title = stringResource(R.string.network_direct_custom_doh),
        message = stringResource(R.string.network_direct_custom_doh_dialog_message),
        placeholder = stringResource(R.string.network_direct_custom_doh_placeholder),
        clearContentDescription = stringResource(R.string.action_clear),
        placement = dialogPlacement,
        material = dialogMaterial,
        backdrop = windowBackdrop,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.action_confirm),
            style = CouiDialogActionStyle.Primary,
            onClick = touchAction(HapticFeedbackType.Confirm) {
                val raw = customDohDraft.text.toString().trim()
                if (raw.isEmpty()) {
                    settings.setDirectCustomDohUrl("")
                    customDohDialogVisible = false
                    return@touchAction
                }
                val normalized = DirectNetworkConfig.normalizeCustomDohUrl(raw)
                if (normalized == null) {
                    Toast.makeText(
                        context,
                        resources.getString(R.string.network_direct_custom_doh_invalid),
                        Toast.LENGTH_SHORT,
                    ).show()
                    return@touchAction
                }
                settings.setDirectCustomDohUrl(normalized)
                customDohDialogVisible = false
            },
        ),
        dismissAction = CouiDialogAction(
            text = stringResource(R.string.action_cancel),
            onClick = touchAction { customDohDialogVisible = false },
        ),
    )

    InputDialog(
        state = customMirrorDraft,
        visible = customMirrorDialogVisible,
        onDismissRequest = { customMirrorDialogVisible = false },
        title = stringResource(R.string.network_direct_image_mirror_dialog_title),
        message = stringResource(R.string.network_direct_image_mirror_dialog_message),
        placeholder = stringResource(R.string.network_direct_image_mirror_placeholder),
        clearContentDescription = stringResource(R.string.action_clear),
        placement = dialogPlacement,
        material = dialogMaterial,
        backdrop = windowBackdrop,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.action_confirm),
            style = CouiDialogActionStyle.Primary,
            onClick = touchAction(HapticFeedbackType.Confirm) {
                val raw = customMirrorDraft.text.toString().trim()
                if (raw.isEmpty()) {
                    settings.setDirectImageMirrorHost("")
                    customMirrorDialogVisible = false
                    return@touchAction
                }
                val normalized = DirectNetworkConfig.normalizeMirrorHost(raw)
                if (normalized == null) {
                    Toast.makeText(
                        context,
                        resources.getString(R.string.network_direct_image_mirror_invalid),
                        Toast.LENGTH_SHORT,
                    ).show()
                    return@touchAction
                }
                settings.setDirectImageMirrorHost(normalized)
                customMirrorDialogVisible = false
            },
        ),
        dismissAction = CouiDialogAction(
            text = stringResource(R.string.action_cancel),
            onClick = touchAction { customMirrorDialogVisible = false },
        ),
    )

    Dialog(
        visible = customHostsDialogVisible,
        onDismissRequest = { customHostsDialogVisible = false },
        title = stringResource(R.string.network_direct_custom_hosts),
        message = stringResource(R.string.network_direct_custom_hosts_dialog_message),
        placement = dialogPlacement,
        material = dialogMaterial,
        backdrop = windowBackdrop,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = true,
        ),
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.action_confirm),
            style = CouiDialogActionStyle.Primary,
            onClick = touchAction(HapticFeedbackType.Confirm) {
                settings.setDirectCustomHostsRaw(customHostsDraft.text.toString())
                customHostsDialogVisible = false
            },
        ),
        dismissAction = CouiDialogAction(
            text = stringResource(R.string.action_cancel),
            onClick = touchAction { customHostsDialogVisible = false },
        ),
    ) {
        if (!customHostsDialogVisible) {
            val keyboard = LocalSoftwareKeyboardController.current
            val focusManager = LocalFocusManager.current
            LaunchedEffect(Unit) {
                keyboard?.hide()
                focusManager.clearFocus(force = true)
            }
        }
        val fieldColors = CouiTextFieldDefaults.underlinedColors(dark).copy(
            cursor = colors.accent,
            focusedIndicator = colors.accent,
            errorCounter = destructiveColor,
        )
        UnderlinedTextField(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CouiDialogDefaults.contentPadding)
                .padding(bottom = 18.dp),
            state = customHostsDraft,
            enabled = customHostsDialogVisible,
            autoFocus = customHostsDialogVisible,
            clearable = true,
            minLines = 3,
            maxLines = 8,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Ascii,
                autoCorrectEnabled = false,
            ),
            colors = fieldColors,
            contentPadding = PaddingValues(vertical = 15.dp),
            placeholder = stringResource(R.string.network_direct_custom_hosts_placeholder),
            clearContentDescription = stringResource(R.string.action_clear),
        )
    }

    Dialog(
        visible = resetDialogVisible,
        onDismissRequest = { resetDialogVisible = false },
        title = stringResource(R.string.network_direct_reset),
        message = stringResource(R.string.network_direct_reset_confirm_message),
        placement = dialogPlacement,
        material = dialogMaterial,
        backdrop = windowBackdrop,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.action_confirm),
            style = CouiDialogActionStyle.Primary,
            colors = CouiDialogDefaults.primaryActionColors(destructiveColor),
            onClick = touchAction(HapticFeedbackType.Confirm) {
                resetDialogVisible = false
                settings.resetDirectNetworkConfig()
                probeResults = emptyList()
                Toast.makeText(
                    context,
                    resources.getString(R.string.network_direct_reset_done),
                    Toast.LENGTH_SHORT,
                ).show()
            },
        ),
        dismissAction = CouiDialogAction(
            text = stringResource(R.string.action_cancel),
            onClick = touchAction { resetDialogVisible = false },
        ),
    )
}

@Composable
private fun <T : Any> DirectMenuSettingItem(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    summary: String? = null,
    enabled: Boolean = true,
    first: Boolean = false,
    last: Boolean = false,
    onSelect: (T) -> Unit,
) {
    val anchor = rememberCouiMenuAnchor()
    var expanded by remember { mutableStateOf(false) }
    val colors = CouiPageDefaults.themeColors()
    val rowSource = remember { MutableInteractionSource() }
    val selectedLabel = options.firstOrNull { it.first == selected }?.second.orEmpty()
    val titleColor = if (enabled) colors.title else colors.disabled
    val valueColor = if (enabled) colors.summary else colors.disabled

    Box {
        Item(
            modifier = Modifier
                .couiMenuAnchor(anchor)
                .then(
                    if (first || last) {
                        Modifier.defaultMinSize(minHeight = CouiPageDefaults.rowMinHeight + 2.dp)
                    } else {
                        Modifier
                    },
                )
                .then(
                    if (enabled) {
                        Modifier
                            .couiButtonFeedback(
                                dark = CouiTheme.isDark,
                                interactionSource = rowSource,
                                list = true,
                                hoverLocked = expanded,
                            )
                            .clickable(
                                interactionSource = rowSource,
                                indication = null,
                                onClick = touchAction { anchor.open { expanded = true } },
                            )
                    } else {
                        Modifier
                    },
                ),
            enabled = enabled,
            contentPadding = PaddingValues(
                start = CouiPageDefaults.rowPadding,
                top = CouiPageDefaults.contentPadding + if (first) 2.dp else 0.dp,
                end = CouiPageDefaults.rowPadding,
                bottom = CouiPageDefaults.contentPadding + if (last) 2.dp else 0.dp,
            ),
            summary = summary?.takeIf { it.isNotBlank() }?.let { label ->
                @Composable {
                    Text(
                        text = label,
                        kind = CouiTextKind.ItemSummary,
                        color = valueColor,
                    )
                }
            },
            trailing = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = selectedLabel,
                        kind = CouiTextKind.ItemSummary,
                        color = valueColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 160.dp),
                    )
                    Icon(
                        imageVector = CouiIcons.Outlined.Popup,
                        contentDescription = null,
                        tint = valueColor,
                    )
                }
            },
        ) {
            Text(
                text = title,
                kind = CouiTextKind.ItemTitle,
                color = titleColor,
            )
        }
        Menu(
            anchor = anchor,
            expanded = expanded && enabled,
            showSelectionCheckmark = true,
            onDismissRequest = { expanded = false },
            items = options.map { (value, label) ->
                CouiMenuItem(
                    value = value,
                    text = label,
                    selected = value == selected,
                )
            },
            onItemClick = touchSelection { item ->
                expanded = false
                onSelect(item.value)
            },
        )
    }
}

private fun TextFieldState.replaceAllText(value: String) {
    edit { replace(0, length, value) }
}
