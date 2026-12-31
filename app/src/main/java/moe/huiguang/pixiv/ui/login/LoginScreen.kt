/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.login

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.widget.Toast
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.core.net.toUri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.Dialog
import com.itos.coui.dialog.InputDialog
import com.itos.coui.dialog.LoadingDialog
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.OAuthCallbackRelay
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.net.OAuthTokenResponse
import moe.huiguang.pixiv.data.net.PixivOAuthClient
import moe.huiguang.pixiv.data.net.sanitizeUserFacingError
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.AdaptiveTokens
import moe.huiguang.pixiv.design.rememberAdaptiveDialogPlacement
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.PrimaryButton
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.ui.common.SecondaryTopBar
import moe.huiguang.pixiv.ui.common.SecureWindowEffect

/**
 * Three-in-one OAuth2 sign-in screen:
 * 1. Chrome Custom Tabs / System Browser OAuth2 PKCE (`app-api.pixiv.net` -> `pixiv://account/login`)
 * 2. Manual authorization callback URL / code entry
 * 3. Direct Pixiv Refresh Token entry
 */
@Composable
fun LoginScreen(
    oauthClient: PixivOAuthClient,
    oauthCallbackRelay: OAuthCallbackRelay,
    settingsStore: SettingsStore,
    onBack: () -> Unit,
    onLoggedIn: () -> Unit,
    onOpenNetworkSettings: () -> Unit = {},
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val backdrop = rememberCouiBackdrop()
    val staticBackdrop = rememberCouiBackdrop()
    val windowBackdrop = rememberCouiWindowBackdrop()
    val overscroll = rememberCouiOverscrollEffect()
    val scroll = rememberScrollState()
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val settingsState by settingsStore.state.collectAsState()

    var verifying by remember { mutableStateOf(false) }
    var loginSucceeded by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var showCallbackDialog by rememberSaveable { mutableStateOf(false) }
    var showRefreshDialog by rememberSaveable { mutableStateOf(false) }
    // Keep PKCE verifier in volatile memory only so plaintext verifier is never serialized to savedInstanceState.
    var activeVerifier by remember {
        mutableStateOf(settingsStore.peekPendingPkceVerifier())
    }
    SecureWindowEffect(active = showCallbackDialog || showRefreshDialog)

    val callbackDraft = remember { TextFieldState() }
    val refreshDraft = remember { TextFieldState() }
    DisposableEffect(Unit) {
        onDispose {
            callbackDraft.clearText()
            refreshDraft.clearText()
        }
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val verifyingText = stringResource(R.string.login_verifying)
    val clearText = stringResource(R.string.action_clear)
    val cancelText = stringResource(R.string.action_cancel)
    val submitText = stringResource(R.string.login_submit)
    val okText = stringResource(R.string.action_ok)

    DisposableEffect(oauthCallbackRelay) {
        oauthCallbackRelay.loginScreenActive = true
        onDispose {
            oauthCallbackRelay.loginScreenActive = false
        }
    }

    fun clearLegacyWebViewCookies() {
        runCatching {
            CookieManager.getInstance().apply {
                removeAllCookies(null)
                flush()
            }
            WebStorage.getInstance().deleteAllData()
        }
    }

    fun completeLogin(tokens: OAuthTokenResponse) {
        loginSucceeded = true
        activeVerifier = null
        settingsStore.saveOAuthAccount(tokens)
        clearLegacyWebViewCookies()
        onLoggedIn()
    }

    fun preparePkceSession(): PkceAuthorizeSession {
        val session = createPkceAuthorizeSession(existingVerifier = activeVerifier)
        if (activeVerifier != session.codeVerifier) {
            activeVerifier = session.codeVerifier
            settingsStore.savePendingPkceVerifier(session.codeVerifier)
        }
        return session
    }

    fun resetAndPrepareFreshPkceSession(): PkceAuthorizeSession {
        val session = createPkceAuthorizeSession(existingVerifier = null)
        activeVerifier = session.codeVerifier
        settingsStore.savePendingPkceVerifier(session.codeVerifier)
        return session
    }

    fun exchangeAuthorizationCode(code: String) {
        if (verifying || loginSucceeded) return
        val verifier = resolvePkceVerifier(activeVerifier, settingsStore.peekPendingPkceVerifier())
        if (verifier == null) {
            problem = resources.getString(R.string.login_missing_verifier)
            return
        }
        verifying = true
        scope.launch {
            try {
                val tokens = oauthClient.exchangeCode(code = code, codeVerifier = verifier)
                verifying = false
                completeLogin(tokens)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                verifying = false
                problem = sanitizeUserFacingError(e.message, resources.getString(R.string.login_failed_title))
            }
        }
    }

    fun submitCallbackInput(rawInput: String) {
        val code = PixivOAuthClient.extractAuthCode(rawInput)
        if (code == null) {
            problem = resources.getString(R.string.login_callback_invalid)
            return
        }
        exchangeAuthorizationCode(code)
    }

    fun submitRefreshTokenInput(rawInput: String) {
        if (verifying || loginSucceeded) return
        val token = PixivOAuthClient.normalizeRefreshToken(rawInput)
        if (token == null) {
            problem = resources.getString(R.string.login_refresh_invalid)
            return
        }
        verifying = true
        scope.launch {
            try {
                val tokens = oauthClient.refresh(token)
                verifying = false
                completeLogin(tokens)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                verifying = false
                problem = sanitizeUserFacingError(e.message, resources.getString(R.string.login_failed_title))
            }
        }
    }

    fun launchBrowserAuthorize() {
        val session = resetAndPrepareFreshPkceSession()
        val launched = openAuthorizeInBrowser(
            context = context,
            authorizeUrl = session.authorizeUrl,
            dark = dark,
            toolbarColor = colors.background.toArgb(),
        )
        if (!launched) {
            problem = resources.getString(R.string.login_browser_unavailable)
        }
    }

    fun copyAuthorizeUrl() {
        val session = preparePkceSession()
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard?.setPrimaryClip(ClipData.newPlainText("Pixiv OAuth URL", session.authorizeUrl))
        Toast.makeText(
            context,
            resources.getString(R.string.login_auth_url_copied),
            Toast.LENGTH_SHORT,
        ).show()
    }

    val pendingCallback by oauthCallbackRelay.pending.collectAsState()
    LaunchedEffect(pendingCallback) {
        if (pendingCallback == null) return@LaunchedEffect
        val callback = oauthCallbackRelay.consume() ?: return@LaunchedEffect
        val callbackError = callback.error?.takeIf { it.isNotBlank() }
        val callbackCode = callback.code?.takeIf { it.isNotBlank() }
        when {
            callbackError != null -> problem = sanitizeUserFacingError(
                callbackError,
                resources.getString(R.string.login_failed_title),
            )
            callbackCode != null -> exchangeAuthorizationCode(callbackCode)
        }
    }

    Box(Modifier.fillMaxSize()) {
        // Flat opaque sibling source for GlowSurface inside PrimaryButton (avoids self-sampling).
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(staticBackdrop)
                .background(colors.background),
        )
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(backdrop)
                .background(colors.background),
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .couiVerticalScroll(scroll, overscrollEffect = overscroll),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    Modifier
                        .widthIn(max = AdaptiveTokens.ReadableMaxWidth)
                        .fillMaxWidth(),
                ) {
                    Spacer(Modifier.height(statusTop + 72.dp))

                    Group {
                        Item(
                            summary = {
                                Text(
                                    text = stringResource(R.string.login_browser_summary),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.login_browser_title),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    PrimaryButton(
                        text = stringResource(R.string.login_browser_cta),
                        onClick = ::launchBrowserAuthorize,
                        enabled = !verifying,
                        backdrop = staticBackdrop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                    )

                    Spacer(Modifier.height(20.dp))

                    if (settingsState.directAccessEnabled) {
                        Group {
                            Item(
                                onClick = touchAction { onOpenNetworkSettings() },
                                trailing = { NextChevron() },
                                summary = {
                                    Column {
                                        Text(
                                            text = stringResource(R.string.login_direct_notice_summary),
                                            kind = CouiTextKind.ItemSummary,
                                            color = colors.summary,
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = stringResource(R.string.login_direct_open_settings),
                                            kind = CouiTextKind.ItemSummary,
                                            color = colors.accent,
                                        )
                                    }
                                },
                            ) {
                                Text(
                                    text = stringResource(R.string.login_direct_notice_title),
                                    kind = CouiTextKind.ItemTitle,
                                    color = colors.title,
                                )
                            }
                        }
                    }

                    Group(title = stringResource(R.string.login_other_methods)) {
                        Item(
                            modifier = Modifier.defaultMinSize(minHeight = CouiPageDefaults.rowMinHeight + 2.dp),
                            contentPadding = PaddingValues(
                                start = CouiPageDefaults.rowPadding,
                                top = CouiPageDefaults.contentPadding + 2.dp,
                                end = CouiPageDefaults.rowPadding,
                                bottom = CouiPageDefaults.contentPadding,
                            ),
                            summary = {
                                Text(
                                    text = stringResource(R.string.login_copy_auth_url_summary),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                            trailing = { NextChevron() },
                            onClick = touchAction {
                                if (!verifying) {
                                    copyAuthorizeUrl()
                                }
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.login_copy_auth_url),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                        Divider()
                        Item(
                            summary = {
                                Text(
                                    text = stringResource(R.string.login_callback_summary),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                            trailing = { NextChevron() },
                            onClick = touchAction {
                                if (!verifying) {
                                    callbackDraft.edit { replace(0, length, "") }
                                    showCallbackDialog = true
                                }
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.login_callback_title),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                        Divider()
                        Item(
                            modifier = Modifier.defaultMinSize(minHeight = CouiPageDefaults.rowMinHeight + 2.dp),
                            contentPadding = PaddingValues(
                                start = CouiPageDefaults.rowPadding,
                                top = CouiPageDefaults.contentPadding,
                                end = CouiPageDefaults.rowPadding,
                                bottom = CouiPageDefaults.contentPadding + 2.dp,
                            ),
                            summary = {
                                Text(
                                    text = stringResource(R.string.login_refresh_token_summary),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                            trailing = { NextChevron() },
                            onClick = touchAction {
                                if (!verifying) {
                                    refreshDraft.edit { replace(0, length, "") }
                                    showRefreshDialog = true
                                }
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.login_refresh_token_title),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        }
                    }

                    Spacer(Modifier.height(navBottom + 24.dp))
                }
            }
        }

        SecondaryTopBar(
            title = stringResource(R.string.login_title),
            backdrop = backdrop,
            onBack = onBack,
        )
    }

    val dialogMaterial = if (CouiDialogDefaults.isMaterialSupported() && windowBackdrop != null) {
        CouiDialogDefaults.material(dark)
    } else {
        null
    }

    val secureDialogProperties = remember {
        DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = true,
            securePolicy = SecureFlagPolicy.SecureOn,
        )
    }

    InputDialog(
        state = callbackDraft,
        visible = showCallbackDialog,
        title = stringResource(R.string.login_callback_dialog_title),
        message = stringResource(R.string.login_callback_dialog_message),
        placeholder = stringResource(R.string.login_callback_placeholder),
        clearContentDescription = clearText,
        placement = rememberAdaptiveDialogPlacement(),
        onDismissRequest = {
            callbackDraft.clearText()
            showCallbackDialog = false
        },
        confirmAction = CouiDialogAction(
            text = submitText,
            onClick = touchAction(HapticFeedbackType.Confirm) {
                val input = callbackDraft.text.toString()
                callbackDraft.clearText()
                showCallbackDialog = false
                submitCallbackInput(input)
            },
            style = CouiDialogActionStyle.Primary,
            enabled = callbackDraft.text.isNotBlank(),
        ),
        dismissAction = CouiDialogAction(
            text = cancelText,
            onClick = touchAction {
                callbackDraft.clearText()
                showCallbackDialog = false
            },
        ),
        material = dialogMaterial,
        backdrop = windowBackdrop,
        properties = secureDialogProperties,
    )

    InputDialog(
        state = refreshDraft,
        visible = showRefreshDialog,
        title = stringResource(R.string.login_refresh_dialog_title),
        message = stringResource(R.string.login_refresh_dialog_message),
        placeholder = stringResource(R.string.login_refresh_placeholder),
        clearContentDescription = clearText,
        placement = rememberAdaptiveDialogPlacement(),
        onDismissRequest = {
            refreshDraft.clearText()
            showRefreshDialog = false
        },
        confirmAction = CouiDialogAction(
            text = submitText,
            onClick = touchAction(HapticFeedbackType.Confirm) {
                val input = refreshDraft.text.toString()
                refreshDraft.clearText()
                showRefreshDialog = false
                submitRefreshTokenInput(input)
            },
            style = CouiDialogActionStyle.Primary,
            enabled = refreshDraft.text.isNotBlank(),
        ),
        dismissAction = CouiDialogAction(
            text = cancelText,
            onClick = touchAction {
                refreshDraft.clearText()
                showRefreshDialog = false
            },
        ),
        material = dialogMaterial,
        backdrop = windowBackdrop,
        properties = secureDialogProperties,
    )

    LoadingDialog(
        visible = verifying,
        message = verifyingText,
        material = dialogMaterial,
        backdrop = windowBackdrop,
    )

    Dialog(
        visible = problem != null,
        onDismissRequest = { problem = null },
        title = stringResource(R.string.login_failed_title),
        message = problem.orEmpty(),
        placement = rememberAdaptiveDialogPlacement(),
        material = dialogMaterial,
        backdrop = windowBackdrop,
        confirmAction = CouiDialogAction(
            text = okText,
            onClick = touchAction(HapticFeedbackType.Confirm) { problem = null },
            style = CouiDialogActionStyle.Primary,
        ),
    )
}

internal data class PkceAuthorizeSession(
    val codeVerifier: String,
    val codeChallenge: String,
    val authorizeUrl: String,
)

internal fun createPkceAuthorizeSession(existingVerifier: String?): PkceAuthorizeSession {
    val verifier = existingVerifier?.trim()?.takeIf { it.isNotEmpty() }
        ?: PixivOAuthClient.generateCodeVerifier()
    val challenge = PixivOAuthClient.computeCodeChallenge(verifier)
    return PkceAuthorizeSession(
        codeVerifier = verifier,
        codeChallenge = challenge,
        authorizeUrl = PixivOAuthClient.buildAuthorizeUrl(challenge),
    )
}

internal fun resolvePkceVerifier(inMemory: String?, persisted: String?): String? =
    inMemory?.trim()?.takeIf { it.isNotEmpty() }
        ?: persisted?.trim()?.takeIf { it.isNotEmpty() }

private fun openAuthorizeInBrowser(
    context: Context,
    authorizeUrl: String,
    dark: Boolean,
    toolbarColor: Int,
): Boolean {
    val uri = authorizeUrl.toUri()
    val customTabsPkg = runCatching { CustomTabsClient.getPackageName(context, null) }.getOrNull()
    if (customTabsPkg != null) {
        val schemeParams = CustomTabColorSchemeParams.Builder()
            .setToolbarColor(toolbarColor)
            .build()
        val customTabsIntent = CustomTabsIntent.Builder()
            .setColorScheme(
                if (dark) CustomTabsIntent.COLOR_SCHEME_DARK else CustomTabsIntent.COLOR_SCHEME_LIGHT,
            )
            .setDefaultColorSchemeParams(schemeParams)
            .setShowTitle(true)
            .setShareState(CustomTabsIntent.SHARE_STATE_OFF)
            .build()
        customTabsIntent.intent.setPackage(customTabsPkg)
        val launched = runCatching {
            customTabsIntent.launchUrl(context, uri)
            true
        }.getOrDefault(false)
        if (launched) return true
    }

    val fallbackIntent = Intent(Intent.ACTION_VIEW, uri).apply {
        addCategory(Intent.CATEGORY_BROWSABLE)
    }
    return runCatching {
        context.startActivity(fallbackIntent)
        true
    }.getOrDefault(false)
}
