/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.account

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.Dialog
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import moe.huiguang.pixiv.design.components.NavigationItem
import moe.huiguang.pixiv.design.rememberAdaptiveDialogPlacement
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.net.StoredAccount
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.AdaptiveTokens
import moe.huiguang.pixiv.design.components.CircleTopBarButton
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.RetryableImage
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.ui.common.SecondaryTopBar

/**
 * Multi-account switcher and manager inspired by PixEz Flutter's
 * `AccountSelectPage`, built purely on COUI primitives.
 */
@Composable
fun AccountManagementScreen(
    settings: SettingsStore,
    onBack: () -> Unit,
    onAddAccount: () -> Unit,
    onOpenAccountInfo: () -> Unit,
    onSwitchAccount: (userId: String) -> Boolean,
    onRemoveAccount: (userId: String) -> Boolean,
    onLogoutAll: () -> Unit,
    onRefreshActiveCover: () -> Unit = {},
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val destructiveColor = CouiDialogDefaults.colors(dark).destructive
    val backdrop = rememberCouiBackdrop()
    val windowBackdrop = rememberCouiWindowBackdrop()
    val overscroll = rememberCouiOverscrollEffect()
    val scroll = rememberScrollState()
    val context = LocalContext.current
    val resources = LocalResources.current
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val state by settings.state.collectAsState()
    val activeUid = state.session?.userId
    val accounts = state.accounts

    LaunchedEffect(activeUid) {
        if (activeUid != null) onRefreshActiveCover()
    }

    var removeTargetUid by rememberSaveable { mutableStateOf<String?>(null) }
    var lastRemoveTargetLabel by rememberSaveable { mutableStateOf("") }
    var confirmLogoutCurrent by rememberSaveable { mutableStateOf(false) }
    var confirmLogoutAll by rememberSaveable { mutableStateOf(false) }

    val removeTarget = removeTargetUid?.let { uid -> accounts.firstOrNull { it.userId == uid } }
    if (removeTarget != null) {
        lastRemoveTargetLabel = removeTarget.displayLabel()
    }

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
                    Group(title = stringResource(R.string.account_saved_group)) {
                        if (accounts.isEmpty()) {
                            NavigationItem(
                                onClick = onAddAccount,
                                trailing = { NextChevron() },
                                summary = {
                                    Text(
                                        text = stringResource(R.string.account_empty_summary),
                                        kind = CouiTextKind.ItemSummary,
                                        color = colors.summary,
                                    )
                                },
                            ) {
                                Text(
                                    text = stringResource(R.string.login_title),
                                    kind = CouiTextKind.ItemTitle,
                                    color = colors.title,
                                )
                            }
                        } else {
                            accounts.forEachIndexed { index, account ->
                                if (index > 0) Divider()
                                val isActive = account.userId == activeUid
                                AccountEntryRow(
                                    account = account,
                                    active = isActive,
                                    dark = dark,
                                    colors = colors,
                                    onSelect = {
                                        if (isActive) {
                                            onOpenAccountInfo()
                                        } else if (onSwitchAccount(account.userId)) {
                                            Toast.makeText(
                                                context,
                                                resources.getString(
                                                    R.string.account_switched_toast,
                                                    account.displayLabel(),
                                                ),
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                    },
                                    onRemoveClick = {
                                        lastRemoveTargetLabel = account.displayLabel()
                                        removeTargetUid = account.userId
                                    },
                                )
                            }
                        }
                    }

                    if (activeUid != null) {
                        Group(title = stringResource(R.string.account_actions_group)) {
                            NavigationItem(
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

                    if (activeUid != null || accounts.isNotEmpty()) {
                        Group {
                            if (activeUid != null) {
                                Item(onClick = touchAction { confirmLogoutCurrent = true }) {
                                    Text(
                                        text = if (accounts.size > 1) {
                                            stringResource(R.string.account_logout_current)
                                        } else {
                                            stringResource(R.string.profile_logout)
                                        },
                                        kind = CouiTextKind.ItemTitle,
                                        color = destructiveColor,
                                    )
                                }
                            }
                            if (accounts.size > 1 || (activeUid == null && accounts.isNotEmpty())) {
                                if (activeUid != null) Divider()
                                Item(onClick = touchAction { confirmLogoutAll = true }) {
                                    Text(
                                        text = stringResource(R.string.account_logout_all),
                                        kind = CouiTextKind.ItemTitle,
                                        color = destructiveColor,
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(24.dp))
                }
            }
        }

        SecondaryTopBar(
            title = stringResource(R.string.account_manage_title),
            backdrop = backdrop,
            onBack = onBack,
            trailing = {
                CircleTopBarButton(
                    icon = LucideThin.Plus,
                    contentDescription = stringResource(R.string.account_add),
                    onClick = onAddAccount,
                    backdrop = backdrop,
                    dark = dark,
                    blurRadius = 20f,
                )
            },
        )
    }

    val dialogMaterial = if (CouiDialogDefaults.isMaterialSupported() && windowBackdrop != null) {
        CouiDialogDefaults.material(dark)
    } else {
        null
    }
    val destructiveColors = CouiDialogDefaults.primaryActionColors(destructiveColor)

    Dialog(
        visible = removeTargetUid != null,
        onDismissRequest = { removeTargetUid = null },
        title = stringResource(R.string.account_remove_confirm_title),
        message = stringResource(R.string.account_remove_confirm_message, lastRemoveTargetLabel),
        placement = rememberAdaptiveDialogPlacement(),
        material = dialogMaterial,
        backdrop = windowBackdrop,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.action_confirm),
            onClick = touchAction(HapticFeedbackType.Confirm) {
                val uid = removeTargetUid
                removeTargetUid = null
                if (uid != null && onRemoveAccount(uid)) {
                    Toast.makeText(
                        context,
                        resources.getString(R.string.account_removed_toast, lastRemoveTargetLabel),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            },
            style = CouiDialogActionStyle.Primary,
            colors = destructiveColors,
        ),
        dismissAction = CouiDialogAction(
            text = stringResource(R.string.action_cancel),
            onClick = touchAction { removeTargetUid = null },
        ),
    )

    Dialog(
        visible = confirmLogoutCurrent,
        onDismissRequest = { confirmLogoutCurrent = false },
        placement = rememberAdaptiveDialogPlacement(),
        title = if (accounts.size > 1) {
            stringResource(R.string.account_logout_current_confirm)
        } else {
            stringResource(R.string.profile_logout_confirm)
        },
        message = if (accounts.size > 1) {
            stringResource(R.string.account_logout_current_message)
        } else {
            stringResource(R.string.profile_logout_message)
        },
        material = dialogMaterial,
        backdrop = windowBackdrop,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.action_confirm),
            onClick = touchAction(HapticFeedbackType.Confirm) {
                confirmLogoutCurrent = false
                if (accounts.size > 1 && activeUid != null) {
                    onRemoveAccount(activeUid)
                } else {
                    onLogoutAll()
                }
            },
            style = CouiDialogActionStyle.Primary,
            colors = destructiveColors,
        ),
        dismissAction = CouiDialogAction(
            text = stringResource(R.string.action_cancel),
            onClick = touchAction { confirmLogoutCurrent = false },
        ),
    )

    Dialog(
        visible = confirmLogoutAll,
        onDismissRequest = { confirmLogoutAll = false },
        title = stringResource(R.string.account_logout_all_confirm),
        message = stringResource(R.string.account_logout_all_message),
        placement = rememberAdaptiveDialogPlacement(),
        material = dialogMaterial,
        backdrop = windowBackdrop,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.action_confirm),
            onClick = touchAction(HapticFeedbackType.Confirm) {
                confirmLogoutAll = false
                onLogoutAll()
            },
            style = CouiDialogActionStyle.Primary,
            colors = destructiveColors,
        ),
        dismissAction = CouiDialogAction(
            text = stringResource(R.string.action_cancel),
            onClick = touchAction { confirmLogoutAll = false },
        ),
    )
}

@Composable
private fun AccountEntryRow(
    account: StoredAccount,
    active: Boolean,
    dark: Boolean,
    colors: CouiPageColors,
    onSelect: () -> Unit,
    onRemoveClick: () -> Unit,
) {
    val secondary = remember(account.mailAddress, account.account) {
        account.maskedMailAddress().ifBlank {
            account.account.takeIf { it.isNotBlank() }?.let { "\u2066@$it\u2069" }.orEmpty()
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 68.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .softClickable(
                    dark = dark,
                    role = Role.Button,
                    onClick = onSelect,
                )
                .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = if (active) 16.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AccountAvatar(
                avatarUrl = account.avatarUrl,
                name = account.name,
                colors = colors,
                sizeDp = 44,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = account.displayLabel(),
                    kind = CouiTextKind.ItemTitle,
                    color = colors.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "UID ${account.userId}",
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (secondary.isNotEmpty()) {
                    Text(
                        text = secondary,
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (active) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.account_current_badge),
                    kind = CouiTextKind.ItemValue,
                    color = colors.accent,
                    maxLines = 1,
                )
                Spacer(Modifier.width(6.dp))
                Image(
                    imageVector = LucideThin.Check,
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(colors.accent),
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        if (!active) {
            Box(
                modifier = Modifier
                    .padding(end = 6.dp)
                    .size(48.dp)
                    .clip(CircleShape)
                    .softClickable(
                        dark = dark,
                        role = Role.Button,
                        onClick = onRemoveClick,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    imageVector = LucideThin.Trash2,
                    contentDescription = stringResource(R.string.account_remove_cd),
                    colorFilter = ColorFilter.tint(colors.summary),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
internal fun AccountAvatar(
    avatarUrl: String,
    name: String,
    colors: CouiPageColors,
    sizeDp: Int,
) {
    if (avatarUrl.isNotBlank()) {
        RetryableImage(
            url = avatarUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(CircleShape)
                .background(colors.background),
        )
    } else {
        Box(
            Modifier
                .size(sizeDp.dp)
                .clip(CircleShape)
                .background(colors.accent.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                text = name.trim().take(1).ifEmpty { "?" },
                style = TextStyle(
                    color = colors.accent,
                    fontSize = (sizeDp * 0.36f).sp,
                ),
            )
        }
    }
}

internal fun StoredAccount.displayLabel(): String =
    name.trim().ifEmpty { "UID $userId" }
