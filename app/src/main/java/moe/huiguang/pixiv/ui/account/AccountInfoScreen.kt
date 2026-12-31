/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.account

import android.content.Context
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.CouiDialogMaterial
import com.itos.coui.dialog.CouiDialogPlacement
import com.itos.coui.dialog.Dialog
import com.itos.coui.dialog.LoadingDialog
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
import com.itos.coui.shape.CouiShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.net.OAuthException
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.net.StoredAccount
import moe.huiguang.pixiv.data.net.extractPhpsessidValue
import moe.huiguang.pixiv.data.net.maskEmailAddress
import moe.huiguang.pixiv.data.net.maskTokenPreview
import moe.huiguang.pixiv.data.net.sanitizeUserFacingError
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.AdaptiveTokens
import moe.huiguang.pixiv.design.components.CircleTopBarButton
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.ui.common.SecondaryTopBar
import moe.huiguang.pixiv.ui.common.SecureWindowEffect
import moe.huiguang.pixiv.ui.common.copyPlainText
import moe.huiguang.pixiv.ui.common.openExternalUrl
import moe.huiguang.pixiv.ui.profile.AccountCoverCache
import moe.huiguang.pixiv.ui.profile.SelfProfileCache
import moe.huiguang.pixiv.ui.settings.WebR18BindOverlay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val PIXIV_ACCOUNT_SETTINGS_URL = "https://accounts.pixiv.net/settings/account"
private const val PIXIV_ACCOUNT_DELETION_URL = "https://www.pixiv.net/leave_pixiv.php"
private val TokenCardShape = CouiShape(14.dp, 3f)
private val ExpiryFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

/**
 * Detailed account information and Refresh Token export screen inspired by
 * PixEz Flutter's `AccountEditPage`, adhering to Hikari's no-password storage
 * rule and pure COUI visual system.
 */
@Composable
fun AccountInfoScreen(
    settings: SettingsStore,
    api: PixivApi,
    profileCache: SelfProfileCache,
    coverCache: AccountCoverCache? = null,
    fanboxApi: moe.huiguang.pixiv.data.net.FanboxApi? = null,
    onBack: () -> Unit,
    onOpenLogin: () -> Unit,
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
    val scope = rememberCoroutineScope()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val state by settings.state.collectAsState()
    val account = state.activeAccount ?: state.session?.let { session ->
        StoredAccount(
            userId = session.userId,
            cookie = session.cookie,
            accessToken = session.accessToken,
            refreshToken = session.refreshToken,
            expiresAtMillis = session.expiresAtMillis,
            name = state.sessionUserName,
        )
    }

    // Keep plaintext reveal toggles strictly in volatile memory (not savedInstanceState).
    var revealEmail by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var revealToken by remember { mutableStateOf(false) }
    var showWebSessionDialog by remember { mutableStateOf(false) }
    var revealWebCookie by remember { mutableStateOf(false) }
    val webSheetVisible = remember { mutableStateOf(false) }
    var manualWebDialogVisible by remember { mutableStateOf(false) }
    var showDeletionDialog by rememberSaveable { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val webSessionExpired by api.webR18SessionExpired.collectAsState()

    // Prevent recent-apps thumbnails and screen captures while sensitive token export, web credential, or email is shown.
    val exportDialogActive = showExportDialog && account?.canExportToken == true
    val webSessionDialogActive = showWebSessionDialog && account?.isOAuth == true && account.hasCookie
    SecureWindowEffect(active = exportDialogActive || webSessionDialogActive || revealEmail)

    LaunchedEffect(account?.userId) {
        val current = account ?: return@LaunchedEffect
        if (current.name.isBlank() || current.avatarUrl.isBlank()) {
            profileCache.get(current.userId)?.profile?.let { cached ->
                settings.updateAccountProfile(
                    userId = current.userId,
                    name = cached.name,
                    avatarUrl = cached.avatarUrl,
                )
            }
        }
    }

    fun refreshAccountInfo() {
        val current = account ?: return
        if (refreshing) return
        refreshing = true
        val refreshFallbackMsg = resources.getString(R.string.account_info_refresh_failed)
        scope.launch {
            try {
                if (current.refreshToken.isNotBlank()) {
                    api.refreshOAuthSession(current.refreshToken)
                }
                val uid = settings.current.session?.userId ?: current.userId
                val profile = runCatching { api.user(uid) }.getOrNull()
                if (profile != null) {
                    settings.updateAccountProfile(
                        userId = uid,
                        name = profile.name,
                        avatarUrl = profile.avatarUrl,
                        backgroundUrl = profile.backgroundUrl,
                    )
                    coverCache?.syncIfNeeded(uid, profile.backgroundUrl, forceRefresh = true)
                    val works = runCatching { api.userWorkCount(uid) }.getOrDefault(0)
                    profileCache.put(uid, SelfProfileCache.Entry(profile, works))
                }
                refreshing = false
                Toast.makeText(
                    context,
                    resources.getString(R.string.account_info_refreshed),
                    Toast.LENGTH_SHORT,
                ).show()
            } catch (e: CancellationException) {
                throw e
            } catch (e: OAuthException) {
                refreshing = false
                errorMessage = if (e.invalidGrant) {
                    resources.getString(R.string.account_token_expired_relogin)
                } else {
                    sanitizeUserFacingError(e.message, refreshFallbackMsg)
                }
            } catch (e: Exception) {
                refreshing = false
                errorMessage = sanitizeUserFacingError(e.message, refreshFallbackMsg)
            }
        }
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
                    if (account == null) {
                        Group(title = stringResource(R.string.profile_group_account)) {
                            NavigationItem(
                                onClick = onOpenLogin,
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
                        }
                    } else {
                        Group {
                            AccountInfoHeader(account = account, colors = colors)
                        }

                        Group(title = stringResource(R.string.account_info_basic_group)) {
                            val nameDisplay = account.name.ifBlank { stringResource(R.string.account_info_unset) }
                            CopyableInfoItem(
                                title = stringResource(R.string.account_info_nickname),
                                value = nameDisplay,
                                copyValue = account.name,
                                colors = colors,
                                onCopy = {
                                    copyPlainText(
                                        context,
                                        "Pixiv Nickname",
                                        it,
                                        resources.getString(R.string.account_copied_toast),
                                    )
                                },
                            )
                            Divider()
                            CopyableInfoItem(
                                title = stringResource(R.string.account_info_uid),
                                value = account.userId,
                                copyValue = account.userId,
                                colors = colors,
                                onCopy = {
                                    copyPlainText(
                                        context,
                                        "Pixiv UID",
                                        it,
                                        resources.getString(R.string.account_copied_toast),
                                    )
                                },
                            )
                            Divider()
                            CopyableInfoItem(
                                title = stringResource(R.string.account_info_handle),
                                value = account.account.takeIf { it.isNotBlank() }?.let { "\u2066@$it\u2069" }
                                    ?: stringResource(R.string.account_info_not_synced),
                                copyValue = account.account,
                                colors = colors,
                                onCopy = {
                                    copyPlainText(
                                        context,
                                        "Pixiv Account",
                                        it,
                                        resources.getString(R.string.account_copied_toast),
                                    )
                                },
                            )
                            Divider()
                            EmailInfoRow(
                                mailAddress = account.mailAddress,
                                revealed = revealEmail,
                                dark = dark,
                                colors = colors,
                                onToggleReveal = { revealEmail = !revealEmail },
                                onCopy = {
                                    copyPlainText(
                                        context,
                                        "Pixiv Email",
                                        it,
                                        resources.getString(R.string.account_copied_toast),
                                        isSensitive = true,
                                    )
                                },
                            )
                            Divider()
                            StaticInfoItem(
                                title = stringResource(R.string.account_info_mail_verified),
                                value = when {
                                    !account.metadataSynced -> stringResource(R.string.account_info_not_synced)
                                    account.isMailAuthorized -> stringResource(R.string.account_info_verified)
                                    else -> stringResource(R.string.account_info_unverified)
                                },
                                colors = colors,
                            )
                            Divider()
                            StaticInfoItem(
                                title = stringResource(R.string.account_info_membership),
                                value = when {
                                    !account.metadataSynced -> stringResource(R.string.account_info_not_synced)
                                    account.isPremium -> stringResource(R.string.account_info_premium)
                                    else -> stringResource(R.string.account_info_standard)
                                },
                                colors = colors,
                            )
                            Divider()
                            StaticInfoItem(
                                title = stringResource(R.string.account_info_x_restrict),
                                value = when {
                                    !account.metadataSynced -> stringResource(R.string.account_info_not_synced)
                                    account.xRestrict >= 2 -> stringResource(R.string.account_info_restrict_r18g)
                                    account.xRestrict == 1 -> stringResource(R.string.account_info_restrict_r18)
                                    else -> stringResource(R.string.account_info_restrict_all_ages)
                                },
                                colors = colors,
                            )
                        }

                        Group(title = stringResource(R.string.account_token_group)) {
                            val authMethod = when {
                                account.isOAuth && account.hasCookie -> stringResource(R.string.account_auth_oauth_and_web)
                                account.isOAuth -> stringResource(R.string.account_auth_oauth)
                                else -> stringResource(R.string.account_auth_cookie)
                            }
                            val expirySummary = when {
                                !account.isOAuth -> stringResource(R.string.account_auth_cookie_summary)
                                account.expiresAtMillis <= 0L || account.expiresAtMillis <= System.currentTimeMillis() ->
                                    stringResource(R.string.account_token_expired_auto)
                                else -> stringResource(
                                    R.string.account_token_valid_until,
                                    formatEpochMillis(account.expiresAtMillis),
                                )
                            }
                            Item(
                                summary = {
                                    Text(
                                        text = expirySummary,
                                        kind = CouiTextKind.ItemSummary,
                                        color = colors.summary,
                                    )
                                },
                                trailing = {
                                    Text(
                                        text = authMethod,
                                        kind = CouiTextKind.ItemValue,
                                        color = colors.summary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            ) {
                                Text(
                                    text = stringResource(R.string.account_auth_method),
                                    kind = CouiTextKind.ItemTitle,
                                    color = colors.title,
                                )
                            }
                            if (account.isOAuth && account.hasCookie) {
                                Divider()
                                val webCredential = extractPhpsessidValue(account.cookie) ?: account.cookie
                                val webStatusText = stringResource(
                                    if (webSessionExpired) R.string.account_web_session_expired
                                    else R.string.account_web_session_bound,
                                )
                                val webSummary = if (webSessionExpired) {
                                    stringResource(R.string.account_web_session_expired_summary)
                                } else {
                                    stringResource(
                                        R.string.account_web_session_summary_fmt,
                                        maskTokenPreview(webCredential),
                                    )
                                }
                                Item(
                                    onClick = touchAction {
                                        revealWebCookie = false
                                        showWebSessionDialog = true
                                    },
                                    trailing = {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text(
                                                text = webStatusText,
                                                kind = CouiTextKind.ItemValue,
                                                color = if (webSessionExpired) destructiveColor else colors.summary,
                                            )
                                            NextChevron()
                                        }
                                    },
                                    summary = {
                                        Text(
                                            text = webSummary,
                                            kind = CouiTextKind.ItemSummary,
                                            color = if (webSessionExpired) destructiveColor else colors.summary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                ) {
                                    Text(
                                        text = stringResource(R.string.account_web_session_title),
                                        kind = CouiTextKind.ItemTitle,
                                        color = colors.title,
                                    )
                                }
                            }
                            Divider()
                            if (account.canExportToken) {
                                Item(
                                    onClick = touchAction {
                                        revealToken = false
                                        showExportDialog = true
                                    },
                                    trailing = { NextChevron() },
                                    summary = {
                                        Text(
                                            text = stringResource(R.string.account_export_token_summary),
                                            kind = CouiTextKind.ItemSummary,
                                            color = colors.summary,
                                        )
                                    },
                                ) {
                                    Text(
                                        text = stringResource(R.string.account_export_token),
                                        kind = CouiTextKind.ItemTitle,
                                        color = colors.title,
                                    )
                                }
                            } else {
                                Item(
                                    enabled = false,
                                    summary = {
                                        Text(
                                            text = stringResource(R.string.account_export_token_unavailable),
                                            kind = CouiTextKind.ItemSummary,
                                            color = colors.disabled,
                                        )
                                    },
                                ) {
                                    Text(
                                        text = stringResource(R.string.account_export_token),
                                        kind = CouiTextKind.ItemTitle,
                                        color = colors.disabled,
                                    )
                                }
                            }
                            Divider()
                            Item(
                                onClick = touchAction {
                                    if (!refreshing) {
                                        refreshAccountInfo()
                                    }
                                },
                                trailing = { NextChevron() },
                                summary = {
                                    Text(
                                        text = stringResource(R.string.account_info_refresh_summary),
                                        kind = CouiTextKind.ItemSummary,
                                        color = colors.summary,
                                    )
                                },
                            ) {
                                Text(
                                    text = stringResource(R.string.account_info_refresh),
                                    kind = CouiTextKind.ItemTitle,
                                    color = colors.title,
                                )
                            }
                        }

                        Group(title = stringResource(R.string.account_official_group)) {
                            Item(
                                onClick = touchAction { openExternalUrl(context, PIXIV_ACCOUNT_SETTINGS_URL) },
                                trailing = { NextChevron() },
                                summary = {
                                    Text(
                                        text = stringResource(R.string.account_official_settings_summary),
                                        kind = CouiTextKind.ItemSummary,
                                        color = colors.summary,
                                    )
                                },
                            ) {
                                Text(
                                    text = stringResource(R.string.account_official_settings),
                                    kind = CouiTextKind.ItemTitle,
                                    color = colors.title,
                                )
                            }
                            Divider()
                            Item(
                                onClick = touchAction { showDeletionDialog = true },
                                trailing = { NextChevron() },
                                summary = {
                                    Text(
                                        text = stringResource(R.string.account_deletion_summary),
                                        kind = CouiTextKind.ItemSummary,
                                        color = colors.summary,
                                    )
                                },
                            ) {
                                Text(
                                    text = stringResource(R.string.account_deletion_title),
                                    kind = CouiTextKind.ItemTitle,
                                    color = destructiveColor,
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(24.dp))
                }
            }
        }

        SecondaryTopBar(
            title = stringResource(R.string.account_info_title),
            backdrop = backdrop,
            onBack = onBack,
            trailing = {
                if (account != null) {
                    CircleTopBarButton(
                        icon = LucideThin.RotateCcw,
                        contentDescription = stringResource(R.string.account_info_refresh),
                        onClick = ::refreshAccountInfo,
                        backdrop = backdrop,
                        dark = dark,
                        blurRadius = 20f,
                    )
                }
            },
        )
    }

    val dialogMaterial = if (CouiDialogDefaults.isMaterialSupported() && windowBackdrop != null) {
        CouiDialogDefaults.material(dark)
    } else {
        null
    }
    val destructiveColors = CouiDialogDefaults.primaryActionColors(destructiveColor)

    TokenExportDialog(
        visible = exportDialogActive,
        token = account?.refreshToken.orEmpty(),
        revealed = revealToken,
        dark = dark,
        colors = colors,
        material = dialogMaterial,
        backdrop = windowBackdrop,
        onToggleReveal = { revealToken = !revealToken },
        onCopyToken = {
            val token = account?.refreshToken.orEmpty()
            if (token.isNotBlank()) {
                copySensitiveToken(
                    context = context,
                    label = "Pixiv Refresh Token",
                    token = token,
                    toastMessage = resources.getString(R.string.account_token_copied),
                )
            }
            revealToken = false
            showExportDialog = false
        },
        onDismiss = {
            revealToken = false
            showExportDialog = false
        },
    )

    val currentWebCredential = account?.cookie?.let { extractPhpsessidValue(it) ?: it }.orEmpty()
    WebSessionInfoDialog(
        visible = webSessionDialogActive,
        credential = currentWebCredential,
        revealed = revealWebCookie,
        dark = dark,
        colors = colors,
        destructiveColor = destructiveColor,
        material = dialogMaterial,
        backdrop = windowBackdrop,
        onToggleReveal = { revealWebCookie = !revealWebCookie },
        onCopyCredential = {
            if (currentWebCredential.isNotBlank()) {
                copySensitiveToken(
                    context = context,
                    label = "Pixiv PHPSESSID",
                    token = currentWebCredential,
                    toastMessage = resources.getString(R.string.account_web_session_copied),
                )
            }
            revealWebCookie = false
            showWebSessionDialog = false
        },
        onRebind = {
            revealWebCookie = false
            showWebSessionDialog = false
            webSheetVisible.value = true
        },
        onUnbind = {
            revealWebCookie = false
            showWebSessionDialog = false
            val uid = account?.userId ?: return@WebSessionInfoDialog
            settings.clearSupplementalWebCookie(uid)
            api.clearWebR18SessionExpired()
            Toast.makeText(
                context,
                resources.getString(R.string.account_web_session_unbound_toast),
                Toast.LENGTH_SHORT,
            ).show()
        },
        onDismiss = {
            revealWebCookie = false
            showWebSessionDialog = false
        },
    )

    WebR18BindOverlay(
        webSheetVisible = webSheetVisible,
        manualDialogVisible = manualWebDialogVisible,
        onDismissManualDialog = { manualWebDialogVisible = false },
        onOpenManualDialog = { manualWebDialogVisible = true },
        activeUserId = account?.userId,
        api = api,
        settings = settings,
        fanboxApi = fanboxApi,
        autoEnableR18Recommend = false,
        onBoundSuccess = {
            Toast.makeText(
                context,
                resources.getString(R.string.web_r18_bind_success),
                Toast.LENGTH_SHORT,
            ).show()
        },
    )

    Dialog(
        visible = showDeletionDialog,
        onDismissRequest = { showDeletionDialog = false },
        title = stringResource(R.string.account_deletion_confirm_title),
        message = stringResource(R.string.account_deletion_confirm_message),
        placement = rememberAdaptiveDialogPlacement(),
        material = dialogMaterial,
        backdrop = windowBackdrop,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.account_deletion_open_page),
            onClick = touchAction(HapticFeedbackType.Confirm) {
                showDeletionDialog = false
                openExternalUrl(context, PIXIV_ACCOUNT_DELETION_URL)
            },
            style = CouiDialogActionStyle.Primary,
            colors = destructiveColors,
        ),
        dismissAction = CouiDialogAction(
            text = stringResource(R.string.action_cancel),
            onClick = touchAction { showDeletionDialog = false },
        ),
    )

    LoadingDialog(
        visible = refreshing,
        message = stringResource(R.string.account_info_refreshing),
        material = dialogMaterial,
        backdrop = windowBackdrop,
    )

    Dialog(
        visible = errorMessage != null,
        onDismissRequest = { errorMessage = null },
        title = stringResource(R.string.account_info_refresh_failed),
        message = errorMessage.orEmpty(),
        placement = rememberAdaptiveDialogPlacement(),
        material = dialogMaterial,
        backdrop = windowBackdrop,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.action_ok),
            onClick = touchAction(HapticFeedbackType.Confirm) { errorMessage = null },
            style = CouiDialogActionStyle.Primary,
        ),
    )
}

@Composable
private fun AccountInfoHeader(
    account: StoredAccount,
    colors: CouiPageColors,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AccountAvatar(
            avatarUrl = account.avatarUrl,
            name = account.name,
            colors = colors,
            sizeDp = 60,
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = account.displayLabel(),
                kind = CouiTextKind.ItemTitle,
                color = colors.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = buildString {
                append("UID ").append(account.userId)
                if (account.account.isNotBlank()) {
                    append(" · @").append(account.account)
                }
            }
            Text(
                text = meta,
                kind = CouiTextKind.ItemSummary,
                color = colors.summary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (account.metadataSynced && account.isPremium) {
                Text(
                    text = stringResource(R.string.account_info_premium),
                    kind = CouiTextKind.ItemSummary,
                    color = colors.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun CopyableInfoItem(
    title: String,
    value: String,
    copyValue: String,
    colors: CouiPageColors,
    onCopy: (String) -> Unit,
) {
    if (copyValue.isNotBlank()) {
        Item(
            onClick = touchAction { onCopy(copyValue) },
            trailing = {
                Text(
                    text = value,
                    kind = CouiTextKind.ItemValue,
                    color = colors.summary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
        ) {
            Text(
                text = title,
                kind = CouiTextKind.ItemTitle,
                color = colors.title,
            )
        }
    } else {
        StaticInfoItem(
            title = title,
            value = value,
            colors = colors,
        )
    }
}

@Composable
private fun StaticInfoItem(
    title: String,
    value: String,
    colors: CouiPageColors,
) {
    Item(
        trailing = {
            Text(
                text = value,
                kind = CouiTextKind.ItemValue,
                color = colors.summary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
    ) {
        Text(
            text = title,
            kind = CouiTextKind.ItemTitle,
            color = colors.title,
        )
    }
}

@Composable
private fun EmailInfoRow(
    mailAddress: String,
    revealed: Boolean,
    dark: Boolean,
    colors: CouiPageColors,
    onToggleReveal: () -> Unit,
    onCopy: (String) -> Unit,
) {
    val hasEmail = mailAddress.isNotBlank()
    val displayed = when {
        !hasEmail -> stringResource(R.string.account_info_not_synced)
        revealed -> mailAddress
        else -> maskEmailAddress(mailAddress)
    }
    if (!hasEmail) {
        StaticInfoItem(
            title = stringResource(R.string.account_info_email),
            value = displayed,
            colors = colors,
        )
        return
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = CouiPageDefaults.rowMinHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .softClickable(
                    dark = dark,
                    role = Role.Button,
                    onClick = { onCopy(mailAddress) },
                )
                .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.account_info_email),
                kind = CouiTextKind.ItemTitle,
                color = colors.title,
            )
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                Text(
                    text = displayed,
                    kind = CouiTextKind.ItemValue,
                    color = colors.summary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(
            modifier = Modifier
                .padding(end = 6.dp)
                .size(48.dp)
                .clip(CircleShape)
                .softClickable(
                    dark = dark,
                    role = Role.Button,
                    onClick = onToggleReveal,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                imageVector = if (revealed) LucideThin.EyeOff else LucideThin.Eye,
                contentDescription = stringResource(
                    if (revealed) R.string.account_hide_email else R.string.account_reveal_email,
                ),
                colorFilter = ColorFilter.tint(colors.summary),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun TokenExportDialog(
    visible: Boolean,
    token: String,
    revealed: Boolean,
    dark: Boolean,
    colors: CouiPageColors,
    material: CouiDialogMaterial?,
    backdrop: CouiBackdrop?,
    onToggleReveal: () -> Unit,
    onCopyToken: () -> Unit,
    onDismiss: () -> Unit,
) {
    val borderColor = if (dark) Color(0x24FFFFFF) else Color(0x16000000)
    val tokenSurface = if (dark) Color(0x18FFFFFF) else Color(0x0B000000)
    val displayed = if (revealed) token else maskTokenPreview(token)

    Dialog(
        visible = visible,
        onDismissRequest = onDismiss,
        dark = dark,
        title = stringResource(R.string.account_export_token_dialog_title),
        message = stringResource(R.string.account_export_token_warning),
        placement = rememberAdaptiveDialogPlacement(),
        material = material,
        backdrop = backdrop,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.account_export_token_copy),
            onClick = touchAction(HapticFeedbackType.Confirm, onCopyToken),
            style = CouiDialogActionStyle.Primary,
            colors = CouiDialogDefaults.primaryActionColors(CouiTheme.colorScheme.accent),
        ),
        dismissAction = CouiDialogAction(
            text = stringResource(R.string.action_cancel),
            onClick = touchAction(action = onDismiss),
        ),
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            dialogWindow?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CouiDialogDefaults.contentPadding)
                .padding(bottom = 16.dp)
                .clip(TokenCardShape)
                .background(tokenSurface, TokenCardShape)
                .border(0.5.dp, borderColor, TokenCardShape)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BasicText(
                text = displayed,
                style = TextStyle(
                    color = colors.title,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontFamily = FontFamily.Monospace,
                ),
                maxLines = if (revealed) 6 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .clip(TokenCardShape)
                    .softClickable(
                        dark = dark,
                        role = Role.Button,
                        onClick = onToggleReveal,
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    text = stringResource(
                        if (revealed) R.string.account_token_hide else R.string.account_token_reveal,
                    ),
                    style = TextStyle(
                        color = CouiTheme.colorScheme.accent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

private fun formatEpochMillis(epochMillis: Long): String =
    "\u2066" + ExpiryFormatter.format(
        Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()),
    ) + "\u2069"

@Composable
private fun WebSessionInfoDialog(
    visible: Boolean,
    credential: String,
    revealed: Boolean,
    dark: Boolean,
    colors: CouiPageColors,
    destructiveColor: Color,
    material: CouiDialogMaterial?,
    backdrop: CouiBackdrop?,
    onToggleReveal: () -> Unit,
    onCopyCredential: () -> Unit,
    onRebind: () -> Unit,
    onUnbind: () -> Unit,
    onDismiss: () -> Unit,
) {
    val borderColor = if (dark) Color(0x24FFFFFF) else Color(0x16000000)
    val tokenSurface = if (dark) Color(0x18FFFFFF) else Color(0x0B000000)
    val displayed = if (revealed) credential else maskTokenPreview(credential)

    Dialog(
        visible = visible,
        onDismissRequest = onDismiss,
        dark = dark,
        title = stringResource(R.string.account_web_session_dialog_title),
        message = stringResource(R.string.account_web_session_dialog_warning),
        placement = rememberAdaptiveDialogPlacement(),
        material = material,
        backdrop = backdrop,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.account_web_session_copy),
            onClick = touchAction(HapticFeedbackType.Confirm, onCopyCredential),
            style = CouiDialogActionStyle.Primary,
            colors = CouiDialogDefaults.primaryActionColors(CouiTheme.colorScheme.accent),
        ),
        dismissAction = CouiDialogAction(
            text = stringResource(R.string.action_cancel),
            onClick = touchAction(action = onDismiss),
        ),
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            dialogWindow?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CouiDialogDefaults.contentPadding)
                .padding(bottom = 8.dp)
                .clip(TokenCardShape)
                .background(tokenSurface, TokenCardShape)
                .border(0.5.dp, borderColor, TokenCardShape)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BasicText(
                text = displayed,
                style = TextStyle(
                    color = colors.title,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontFamily = FontFamily.Monospace,
                ),
                maxLines = if (revealed) 6 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .clip(TokenCardShape)
                    .softClickable(
                        dark = dark,
                        role = Role.Button,
                        onClick = onToggleReveal,
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    text = stringResource(
                        if (revealed) R.string.account_token_hide else R.string.account_token_reveal,
                    ),
                    style = TextStyle(
                        color = CouiTheme.colorScheme.accent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    maxLines = 1,
                )
            }
        }
        Item(
            onClick = touchAction(action = onRebind),
            title = {
                Text(
                    text = stringResource(R.string.web_r18_relogin_web),
                    kind = CouiTextKind.ItemTitle,
                    color = colors.accent,
                )
            },
        )
        Divider()
        Item(
            onClick = touchAction(action = onUnbind),
            title = {
                Text(
                    text = stringResource(R.string.web_r18_unbind),
                    kind = CouiTextKind.ItemTitle,
                    color = destructiveColor,
                )
            },
        )
    }
}

private fun copySensitiveToken(
    context: Context,
    label: String,
    token: String,
    toastMessage: String,
) = copyPlainText(
    context = context,
    label = label,
    text = token,
    toastMessage = toastMessage,
    isSensitive = true,
)
