/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.settings

import android.annotation.SuppressLint
import android.content.Context
import android.net.http.SslError
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.SecureFlagPolicy
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.InputDialog
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.sheet.BottomSheet
import com.itos.coui.sheet.CouiSheetButton
import com.itos.coui.sheet.CouiSheetDefaults
import com.itos.coui.switch.Switch
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import java.io.File
import java.net.URI
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.net.FanboxApi
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.net.extractCookieUserId
import moe.huiguang.pixiv.data.net.normalizeManualWebCookieInput
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.rememberAdaptiveDialogPlacement
import moe.huiguang.pixiv.ui.common.SecureWindowEffect

private const val PIXIV_WEB_LOGIN_URL =
    "https://accounts.pixiv.net/login?return_to=https%3A%2F%2Fwww.pixiv.net%2F&lang=zh&source=pc&view_type=page"
private const val PIXIV_WEB_ORIGIN = "https://www.pixiv.net"
private const val FANBOX_SSO_LOGIN_URL = "https://www.fanbox.cc/login"
private const val FANBOX_SSO_ORIGIN = "https://www.fanbox.cc"
private const val FANBOX_API_ORIGIN = "https://api.fanbox.cc"

private val AUTHENTICATED_FANBOX_SESSID_REGEX = Regex("^[0-9]+_[A-Za-z0-9_-]{8,}$")

private fun extractFanboxSessId(
    rawCookies: String?,
    requireAuthenticatedFormat: Boolean = true,
): String? {
    if (rawCookies.isNullOrBlank()) return null
    for (part in rawCookies.split(';')) {
        val trimmed = part.trim()
        val eq = trimmed.indexOf('=')
        if (eq <= 0) continue
        if (trimmed.substring(0, eq).trim() == "FANBOXSESSID") {
            val value = trimmed.substring(eq + 1).trim()
            if (value.isNotEmpty() && (!requireAuthenticatedFormat || AUTHENTICATED_FANBOX_SESSID_REGEX.matches(value))) {
                return "FANBOXSESSID=$value"
            }
        }
    }
    return null
}

private fun isPostLoginFanboxSsoUrl(rawUrl: String?): Boolean {
    if (rawUrl.isNullOrBlank()) return false
    val uri = try { URI(rawUrl.trim()) } catch (_: Exception) { return false }
    if (!uri.scheme.equals("https", ignoreCase = true) || uri.rawUserInfo != null) return false
    val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.').orEmpty()
    if (host != "www.fanbox.cc" && host != "fanbox.cc") return false
    val path = uri.rawPath.orEmpty()
    return !path.startsWith("/login") && !path.startsWith("/auth")
}

private fun isAllowedPixivOrFanboxLoginUrl(rawUrl: String?, allowFanbox: Boolean): Boolean {
    if (isAllowedPixivWebLoginUrl(rawUrl)) return true
    if (!allowFanbox || rawUrl.isNullOrBlank()) return false
    val uri = try { URI(rawUrl.trim()) } catch (_: Exception) { return false }
    if (!uri.scheme.equals("https", ignoreCase = true) || uri.rawUserInfo != null) return false
    val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.').orEmpty()
    return host == "fanbox.cc" || host.endsWith(".fanbox.cc") || host.endsWith(".pximg.net")
}

internal const val WEBVIEW_SESSION_DIRTY_MARKER = "webview_session_dirty"

private val EXACT_ALLOWED_LOGIN_HOSTS = setOf(
    "accounts.pixiv.net",
    "www.pixiv.net",
    "pixiv.net",
    "touch.pixiv.net",
    "oauth.secure.pixiv.net",
    "challenges.cloudflare.com",
    "accounts.google.com",
    "appleid.apple.com",
)

private val ALLOWED_LOGIN_DOMAIN_SUFFIXES = setOf(
    "recaptcha.net",
    "hcaptcha.com",
    "gstatic.com",
)

private fun hostMatchesDomain(host: String, domain: String): Boolean =
    host == domain || host.endsWith(".$domain")

internal fun isAllowedPixivWebLoginUrl(rawUrl: String?): Boolean {
    if (rawUrl.isNullOrBlank()) return false
    val uri = try {
        URI(rawUrl.trim())
    } catch (_: Exception) {
        return false
    }
    if (!uri.scheme.equals("https", ignoreCase = true)) return false
    if (uri.rawUserInfo != null) return false
    val rawHost = uri.host ?: return false
    val host = rawHost.lowercase(Locale.ROOT).trimEnd('.')
    if (host.isBlank()) return false
    if (host in EXACT_ALLOWED_LOGIN_HOSTS) return true
    if (ALLOWED_LOGIN_DOMAIN_SUFFIXES.any { hostMatchesDomain(host, it) }) return true
    if (host == "www.google.com" || host == "google.com") {
        val path = uri.rawPath.orEmpty()
        return path.startsWith("/recaptcha/")
    }
    return false
}

internal fun markWebViewSessionDirty(context: Context) {
    runCatching {
        val marker = File(context.noBackupFilesDir, WEBVIEW_SESSION_DIRTY_MARKER)
        marker.parentFile?.mkdirs()
        marker.createNewFile()
    }
}

internal fun clearWebViewSessionData(context: Context? = null) {
    runCatching {
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
    }
    runCatching {
        WebStorage.getInstance().deleteAllData()
    }
    if (context != null) {
        runCatching {
            File(context.noBackupFilesDir, WEBVIEW_SESSION_DIRTY_MARKER).delete()
            File(context.noBackupFilesDir, "fanbox_webview_session_dirty").delete()
            File(context.noBackupFilesDir, "fanbox_bridge_session_dirty").delete()
        }
    }
}

internal fun cleanupResidualWebViewSessionIfNeeded(context: Context) {
    val dirty = runCatching {
        val dir = context.noBackupFilesDir
        File(dir, WEBVIEW_SESSION_DIRTY_MARKER).exists() ||
            File(dir, "fanbox_webview_session_dirty").exists() ||
            File(dir, "fanbox_bridge_session_dirty").exists()
    }.getOrDefault(false)
    if (dirty) {
        clearWebViewSessionData(context)
    }
}

/**
 * Permanently composed COUI overlay pair for binding a supplemental Pixiv web `PHPSESSID`
 * to an existing OAuth2 account:
 * 1. An in-app `WebView` login [BottomSheet] that auto-captures and verifies `PHPSESSID`.
 * 2. A manual `PHPSESSID` / `Cookie` [InputDialog] fallback guarded by [SecureWindowEffect].
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebR18BindOverlay(
    webSheetVisible: MutableState<Boolean>,
    manualDialogVisible: Boolean,
    onDismissManualDialog: () -> Unit,
    onOpenManualDialog: () -> Unit,
    activeUserId: String?,
    api: PixivApi,
    settings: SettingsStore,
    fanboxApi: FanboxApi? = null,
    autoEnableR18Recommend: Boolean = true,
    onBoundSuccess: () -> Unit,
) {
    val settingsState by settings.state.collectAsState()
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val windowBackdrop = rememberCouiWindowBackdrop()
    val config = LocalConfiguration.current
    val scope = rememberCoroutineScope()

    val sheetMaterial = if (CouiDialogDefaults.isMaterialSupported() && windowBackdrop != null) {
        CouiSheetDefaults.material(dark)
    } else {
        null
    }
    val dialogMaterial = if (CouiDialogDefaults.isMaterialSupported() && windowBackdrop != null) {
        CouiDialogDefaults.material(dark)
    } else {
        null
    }
    val secureDialogProperties = remember {
        DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = true,
            securePolicy = SecureFlagPolicy.SecureOn,
        )
    }

    SecureWindowEffect(active = webSheetVisible.value || manualDialogVisible)

    val hintText = stringResource(R.string.web_r18_bind_hint)
    val verifyingText = stringResource(R.string.web_r18_bind_verifying)
    val mismatchText = stringResource(R.string.web_r18_bind_error_uid_mismatch)
    val invalidText = stringResource(R.string.web_r18_bind_error_invalid)
    val saveFailedText = stringResource(R.string.web_r18_bind_error_save_failed)
    val sslErrorText = stringResource(R.string.web_r18_bind_error_ssl)
    val blockedUrlText = stringResource(R.string.web_r18_bind_error_blocked_url)
    val manualHintText = stringResource(R.string.web_r18_manual_dialog_message)
    val syncFanboxStatusText = stringResource(R.string.web_bind_sync_fanbox_status)
    val syncBothSuccessText = stringResource(R.string.web_bind_sync_both_success)
    val context = LocalContext.current

    val canSyncFanbox = fanboxApi != null && !settingsState.hasFanboxSession
    var syncFanboxAlso by remember(webSheetVisible.value) { mutableStateOf(false) }
    var syncingFanboxPhase by remember { mutableStateOf(false) }

    var webStatusMessage by remember { mutableStateOf<String?>(null) }
    var webIsError by remember { mutableStateOf(false) }
    var webVerifying by remember { mutableStateOf(false) }
    var webProgress by remember { mutableIntStateOf(0) }
    var lastAttemptedCookie by remember { mutableStateOf<String?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val manualDraft = rememberTextFieldState()
    var manualError by remember { mutableStateOf<String?>(null) }
    var manualVerifying by remember { mutableStateOf(false) }

    val latestActiveUid by rememberUpdatedState(activeUserId)
    val latestOnBoundSuccess by rememberUpdatedState(onBoundSuccess)

    fun resetWebState() {
        webStatusMessage = null
        webIsError = false
        webVerifying = false
        syncingFanboxPhase = false
        webProgress = 0
        lastAttemptedCookie = null
    }

    fun finishWebBind(bothSynced: Boolean) {
        clearWebViewSessionData(context)
        webVerifying = false
        syncingFanboxPhase = false
        resetWebState()
        webSheetVisible.value = false
        if (bothSynced) {
            Toast.makeText(context, syncBothSuccessText, Toast.LENGTH_SHORT).show()
        }
        latestOnBoundSuccess()
    }

    fun inspectAndBindWebCookie(rawCookie: String?) {
        if (!webSheetVisible.value || webVerifying || syncingFanboxPhase || rawCookie.isNullOrBlank()) return
        val uid = latestActiveUid ?: return
        extractCookieUserId(rawCookie) ?: return
        if (rawCookie == lastAttemptedCookie) return
        lastAttemptedCookie = rawCookie
        webVerifying = true
        webIsError = false
        webStatusMessage = verifyingText
        scope.launch {
            val result = api.verifyWebR18Cookie(rawCookie)
            if (!result.valid) {
                webVerifying = false
                webIsError = true
                webStatusMessage = invalidText
                return@launch
            }
            if (result.cookieUserId != null && result.cookieUserId != uid) {
                webVerifying = false
                webIsError = true
                webStatusMessage = mismatchText
                clearWebViewSessionData()
                markWebViewSessionDirty(context)
                webViewRef?.loadUrl(PIXIV_WEB_LOGIN_URL)
                return@launch
            }
            val saved = settings.saveSupplementalWebCookie(uid, rawCookie)
            if (!saved) {
                webVerifying = false
                webIsError = true
                webStatusMessage = saveFailedText
                return@launch
            }
            api.clearWebR18SessionExpired()
            if (autoEnableR18Recommend) {
                settings.setShowR18InRecommend(true)
            }
            val targetFanboxApi = fanboxApi
            if (syncFanboxAlso && targetFanboxApi != null && webViewRef != null) {
                // Reuse the live Pixiv WebView session to silently SSO into FANBOX before wiping cookies.
                syncingFanboxPhase = true
                webVerifying = false
                webIsError = false
                webStatusMessage = syncFanboxStatusText
                webViewRef?.loadUrl(FANBOX_SSO_LOGIN_URL)
                var fanboxSynced = false
                var lastTriedFanboxCookie: String? = null
                val deadline = System.currentTimeMillis() + 12_000L
                while (webSheetVisible.value && System.currentTimeMillis() < deadline) {
                    val cm = CookieManager.getInstance()
                    val ssoCookies = cm.getCookie(FANBOX_SSO_ORIGIN)
                    val apiCookies = cm.getCookie(FANBOX_API_ORIGIN)
                    val currentUrl = webViewRef?.url
                    val allowNonStrict = isPostLoginFanboxSsoUrl(currentUrl)
                    val candidate = extractFanboxSessId(ssoCookies, requireAuthenticatedFormat = true)
                        ?: extractFanboxSessId(apiCookies, requireAuthenticatedFormat = true)
                        ?: if (allowNonStrict) {
                            extractFanboxSessId(ssoCookies, requireAuthenticatedFormat = false)
                                ?: extractFanboxSessId(apiCookies, requireAuthenticatedFormat = false)
                        } else {
                            null
                        }
                    if (candidate != null && candidate != lastTriedFanboxCookie) {
                        lastTriedFanboxCookie = candidate
                        val check = runCatching {
                            targetFanboxApi.verifySessionCookie(
                                rawCookie = candidate,
                                extraCookieHeader = ssoCookies,
                            )
                        }.getOrNull()
                        if (check?.valid == true && settings.saveFanboxCookie(candidate)) {
                            targetFanboxApi.clearCaches()
                            fanboxSynced = true
                            break
                        }
                    }
                    delay(800L)
                }
                finishWebBind(bothSynced = fanboxSynced)
            } else {
                finishWebBind(bothSynced = false)
            }
        }
    }

    // Periodically inspect CookieManager while the login sheet is open in case login finishes via SPA redirect.
    LaunchedEffect(webSheetVisible.value) {
        if (webSheetVisible.value) {
            resetWebState()
            while (webSheetVisible.value) {
                delay(1200L)
                if (!webVerifying && !syncingFanboxPhase) {
                    val cookie = runCatching {
                        CookieManager.getInstance().getCookie(PIXIV_WEB_ORIGIN)
                    }.getOrNull()
                    inspectAndBindWebCookie(cookie)
                }
            }
        } else {
            resetWebState()
            clearWebViewSessionData(context)
        }
    }

    val sheetHeight = (config.screenHeightDp.dp * 0.84f).coerceAtLeast(460.dp)
    BottomSheet(
        visible = webSheetVisible,
        dark = dark,
        sheetHeight = sheetHeight,
        draggable = false,
        scrollableContent = false,
        material = sheetMaterial,
        backdrop = windowBackdrop,
        leadingButton = CouiSheetButton(
            label = stringResource(R.string.action_close),
            onClick = { webSheetVisible.value = false },
        ),
        titleContent = {
            Text(
                text = stringResource(R.string.web_r18_bind_sheet_title),
                kind = CouiTextKind.SheetTitle,
            )
        },
        trailingButton = CouiSheetButton(
            label = stringResource(R.string.web_r18_manual_paste_short),
            onClick = {
                webSheetVisible.value = false
                manualError = null
                onOpenManualDialog()
            },
        ),
    ) {
        Column(Modifier.fillMaxSize()) {
            val statusColor = if (webIsError) CouiDialogDefaults.colors(dark).destructive else colors.summary
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = webStatusMessage ?: hintText,
                    kind = CouiTextKind.ItemSummary,
                    color = statusColor,
                    modifier = Modifier.weight(1f),
                )
            }
            if (canSyncFanbox && !syncingFanboxPhase && !webVerifying) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.web_bind_sync_fanbox_option),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.title,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = syncFanboxAlso,
                        onCheckedChange = { syncFanboxAlso = it },
                        dark = dark,
                    )
                }
            }
            if (webVerifying || webProgress in 1..99) {
                val fraction = if (webVerifying) 1f else (webProgress / 100f).coerceIn(0.05f, 0.99f)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(colors.divider),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(fraction)
                            .height(2.dp)
                            .background(colors.accent),
                    )
                }
            }
            if (webSheetVisible.value) {
                val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
                SideEffect {
                    dialogWindow?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
                DisposableEffect(Unit) {
                    markWebViewSessionDirty(context)
                    clearWebViewSessionData()
                    onDispose {
                        webViewRef?.apply {
                            stopLoading()
                            clearCache(true)
                            clearHistory()
                            clearFormData()
                            loadUrl("about:blank")
                            destroy()
                        }
                        webViewRef = null
                        clearWebViewSessionData(context)
                    }
                }
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(colors.background),
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                webViewRef = this
                                val webSettings = this@apply.settings
                                webSettings.javaScriptEnabled = true
                                webSettings.domStorageEnabled = true
                                webSettings.useWideViewPort = true
                                webSettings.loadWithOverviewMode = true
                                webSettings.allowContentAccess = false
                                webSettings.allowFileAccess = false
                                webSettings.setGeolocationEnabled(false)
                                @Suppress("DEPRECATION")
                                webSettings.saveFormData = false
                                @Suppress("DEPRECATION")
                                webSettings.savePassword = false
                                webSettings.javaScriptCanOpenWindowsAutomatically = false
                                webSettings.setSupportMultipleWindows(false)
                                webSettings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                webSettings.cacheMode = WebSettings.LOAD_NO_CACHE
                                val cm = CookieManager.getInstance()
                                cm.setAcceptCookie(true)
                                cm.setAcceptThirdPartyCookies(this, true)
                                webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                        webProgress = newProgress
                                    }
                                }
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                    ): Boolean {
                                        val targetUrl = request?.url?.toString()
                                        if (!isAllowedPixivOrFanboxLoginUrl(targetUrl, allowFanbox = syncingFanboxPhase)) {
                                            if (request?.isForMainFrame == true) {
                                                webIsError = true
                                                webStatusMessage = blockedUrlText
                                            }
                                            return true
                                        }
                                        return false
                                    }

                                    override fun onReceivedSslError(
                                        view: WebView?,
                                        handler: SslErrorHandler?,
                                        error: SslError?,
                                    ) {
                                        handler?.cancel()
                                        webIsError = true
                                        webStatusMessage = sslErrorText
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        super.onPageFinished(view, url)
                                        val cookie = runCatching {
                                            cm.getCookie(PIXIV_WEB_ORIGIN)
                                        }.getOrNull()
                                        inspectAndBindWebCookie(cookie)
                                    }
                                }
                                loadUrl(PIXIV_WEB_LOGIN_URL)
                            }
                        },
                    )
                }
            } else {
                Box(Modifier.weight(1f).fillMaxWidth().height(1.dp))
            }
        }
    }

    InputDialog(
        state = manualDraft,
        visible = manualDialogVisible,
        title = stringResource(R.string.web_r18_manual_dialog_title),
        message = manualError ?: manualHintText,
        placeholder = stringResource(R.string.web_r18_manual_placeholder),
        clearContentDescription = stringResource(R.string.action_clear),
        placement = rememberAdaptiveDialogPlacement(),
        onDismissRequest = {
            if (!manualVerifying) {
                manualDraft.clearText()
                manualError = null
                onDismissManualDialog()
            }
        },
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.action_confirm),
            onClick = touchAction {
                val uid = latestActiveUid ?: return@touchAction
                val normalized = normalizeManualWebCookieInput(manualDraft.text.toString())
                if (normalized.isBlank()) {
                    manualError = invalidText
                    return@touchAction
                }
                manualVerifying = true
                manualError = verifyingText
                scope.launch {
                    val result = api.verifyWebR18Cookie(normalized)
                    if (!result.valid) {
                        manualVerifying = false
                        manualError = invalidText
                        return@launch
                    }
                    if (result.cookieUserId != null && result.cookieUserId != uid) {
                        manualVerifying = false
                        manualError = mismatchText
                        return@launch
                    }
                    val saved = settings.saveSupplementalWebCookie(uid, normalized)
                    if (!saved) {
                        manualVerifying = false
                        manualError = saveFailedText
                        return@launch
                    }
                    api.clearWebR18SessionExpired()
                    if (autoEnableR18Recommend) {
                        settings.setShowR18InRecommend(true)
                    }
                    manualVerifying = false
                    manualDraft.clearText()
                    manualError = null
                    onDismissManualDialog()
                    latestOnBoundSuccess()
                }
            },
            style = CouiDialogActionStyle.Primary,
            enabled = !manualVerifying && manualDraft.text.isNotBlank(),
        ),
        dismissAction = CouiDialogAction(
            text = stringResource(R.string.action_cancel),
            onClick = touchAction {
                manualDraft.clearText()
                manualError = null
                onDismissManualDialog()
            },
            enabled = !manualVerifying,
        ),
        material = dialogMaterial,
        backdrop = windowBackdrop,
        properties = secureDialogProperties,
    )
}
