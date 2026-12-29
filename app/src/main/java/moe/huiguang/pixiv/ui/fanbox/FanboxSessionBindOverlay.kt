/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.fanbox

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
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import com.itos.coui.icon.Icon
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.net.FanboxApi
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.components.ArcLoadingSpinner
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.ui.common.SecureWindowEffect

private const val FANBOX_LOGIN_URL = "https://www.fanbox.cc/login"
private const val FANBOX_WEB_ORIGIN = "https://www.fanbox.cc"
private const val FANBOX_API_ORIGIN = "https://api.fanbox.cc"
private const val FANBOX_WEBVIEW_DIRTY_MARKER = "fanbox_webview_session_dirty"

private val EXACT_ALLOWED_FANBOX_LOGIN_HOSTS = setOf(
    "fanbox.cc",
    "www.fanbox.cc",
    "api.fanbox.cc",
    "pixiv.net",
    "www.pixiv.net",
    "accounts.pixiv.net",
    "oauth.secure.pixiv.net",
    "touch.pixiv.net",
    "challenges.cloudflare.com",
    "accounts.google.com",
    "appleid.apple.com",
)

private val ALLOWED_FANBOX_DOMAIN_SUFFIXES = setOf(
    "fanbox.cc",
    "pixiv.net",
    "pximg.net",
    "recaptcha.net",
    "hcaptcha.com",
    "gstatic.com",
)

private fun hostMatchesDomain(host: String, domain: String): Boolean =
    host == domain || host.endsWith(".$domain")

internal fun isAllowedFanboxLoginUrl(rawUrl: String?): Boolean {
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
    if (host in EXACT_ALLOWED_FANBOX_LOGIN_HOSTS) return true
    if (ALLOWED_FANBOX_DOMAIN_SUFFIXES.any { hostMatchesDomain(host, it) }) return true
    if (host == "www.google.com" || host == "google.com") {
        val path = uri.rawPath.orEmpty()
        return path.startsWith("/recaptcha/")
    }
    return false
}

private val AUTHENTICATED_FANBOX_SESSID_REGEX = Regex("^[0-9]+_[A-Za-z0-9_-]{8,}$")
private val FANBOX_UID_PREFIX_REGEX = Regex("^([0-9]+)_")

private fun extractFanboxSessionCookies(
    rawCookies: String?,
    requireAuthenticatedFormat: Boolean = true,
): List<String> {
    if (rawCookies.isNullOrBlank()) return emptyList()
    val found = LinkedHashSet<String>()
    for (part in rawCookies.split(';')) {
        val trimmed = part.trim()
        val eq = trimmed.indexOf('=')
        if (eq <= 0) continue
        val name = trimmed.substring(0, eq).trim()
        if (name == "FANBOXSESSID") {
            val value = trimmed.substring(eq + 1).trim()
            if (value.isNotEmpty() && (!requireAuthenticatedFormat || AUTHENTICATED_FANBOX_SESSID_REGEX.matches(value))) {
                found += "FANBOXSESSID=$value"
            }
        }
    }
    return found.toList().asReversed()
}

private fun isAllowedFanboxWebOriginUrl(rawUrl: String?): Boolean {
    if (rawUrl.isNullOrBlank()) return false
    val uri = try {
        URI(rawUrl.trim())
    } catch (_: Exception) {
        return false
    }
    if (!uri.scheme.equals("https", ignoreCase = true)) return false
    if (uri.rawUserInfo != null) return false
    val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
    return host == "fanbox.cc" || host.endsWith(".fanbox.cc")
}

private fun isPostLoginFanboxUrl(rawUrl: String?): Boolean {
    if (!isAllowedFanboxWebOriginUrl(rawUrl)) return false
    val uri = try {
        URI(rawUrl!!.trim())
    } catch (_: Exception) {
        return false
    }
    val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
    if (host != "www.fanbox.cc" && host != "fanbox.cc") return false
    val path = uri.rawPath.orEmpty()
    return !path.startsWith("/login") && !path.startsWith("/auth")
}

private suspend fun readLiveWebViewUserId(view: WebView): String {
    val resultDeferred = CompletableDeferred<String>()
    val script = """
        (function() {
          try {
            var meta = document.querySelector('meta[name="metadata"]');
            var content = meta ? (meta.getAttribute('content') || '') : '';
            if (content) {
              try {
                var parsed = JSON.parse(content);
                var uid = parsed && parsed.context && parsed.context.user && parsed.context.user.userId;
                if (uid !== null && uid !== undefined) {
                  var s = String(uid).trim();
                  if (/^[0-9]+$/.test(s)) return s;
                }
              } catch (_e) {}
              var mc = content.match(/"user"\s*:\s*\{[\s\S]{0,600}?"userId"\s*:\s*"([0-9]+)"/);
              if (mc && mc[1]) return mc[1];
            }
            var html = (document.documentElement && document.documentElement.innerHTML) || '';
            var decoded = html.replace(/&quot;/g, '"');
            var mh = decoded.match(/"user"\s*:\s*\{[\s\S]{0,600}?"userId"\s*:\s*"([0-9]+)"/);
            return mh && mh[1] ? mh[1] : '';
          } catch (e) { return ''; }
        })();
    """.trimIndent()
    withContext(Dispatchers.Main.immediate) {
        runCatching {
            view.evaluateJavascript(script) { raw ->
                val cleaned = raw?.trim()?.trim('"')?.takeIf { it != "null" }.orEmpty()
                resultDeferred.complete(cleaned)
            }
        }.onFailure { resultDeferred.complete("") }
    }
    val evaluatedUid = withTimeoutOrNull(3_000L) { resultDeferred.await() }.orEmpty()
    return if (evaluatedUid.isNotEmpty() && evaluatedUid.all(Char::isDigit)) evaluatedUid else ""
}

private suspend fun verifyInsideLiveWebView(view: WebView, candidateCookie: String): Boolean {
    val currentUrl = withContext(Dispatchers.Main.immediate) { view.url }
    if (!isAllowedFanboxWebOriginUrl(currentUrl)) return false
    val bareValue = FanboxApi.normalizeSessionCookieInput(candidateCookie)
    val expectedUid = FANBOX_UID_PREFIX_REGEX.find(bareValue)?.groupValues?.getOrNull(1)
    val evaluatedUid = readLiveWebViewUserId(view)
    if (evaluatedUid.isEmpty()) return false
    return expectedUid == null || evaluatedUid == expectedUid
}

private fun markFanboxWebViewDirty(context: Context) {
    runCatching {
        val marker = File(context.noBackupFilesDir, FANBOX_WEBVIEW_DIRTY_MARKER)
        marker.parentFile?.mkdirs()
        marker.createNewFile()
    }
}

private fun clearFanboxWebViewSessionData(context: Context? = null) {
    runCatching {
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
    }
    runCatching {
        WebStorage.getInstance().deleteAllData()
    }
    if (context != null) {
        runCatching {
            File(context.noBackupFilesDir, FANBOX_WEBVIEW_DIRTY_MARKER).delete()
        }
    }
}

private fun readFanboxSessionCookiesFromManager(requireAuthenticatedFormat: Boolean = true): List<String> = runCatching {
    val cm = CookieManager.getInstance()
    val out = LinkedHashSet<String>()
    out += extractFanboxSessionCookies(cm.getCookie(FANBOX_WEB_ORIGIN), requireAuthenticatedFormat)
    out += extractFanboxSessionCookies(cm.getCookie(FANBOX_API_ORIGIN), requireAuthenticatedFormat)
    out += extractFanboxSessionCookies(cm.getCookie("https://fanbox.cc"), requireAuthenticatedFormat)
    out.toList()
}.getOrDefault(emptyList())

/**
 * Permanently composed COUI overlay pair for binding a FANBOX `FANBOXSESSID` session:
 * 1. An in-app `WebView` login [BottomSheet] with strict HTTPS allowlist and SSL rejection.
 * 2. A manual `FANBOXSESSID` / `Cookie` [InputDialog] guarded by [SecureWindowEffect].
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun FanboxSessionBindOverlay(
    webSheetVisible: Boolean,
    onDismissWebSheet: () -> Unit,
    manualDialogVisible: Boolean,
    onDismissManualDialog: () -> Unit,
    onOpenManualDialog: () -> Unit,
    api: FanboxApi,
    settings: SettingsStore,
    pixivApi: PixivApi? = null,
    onBoundSuccess: () -> Unit,
) {
    val settingsState by settings.state.collectAsState()
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val windowBackdrop = rememberCouiWindowBackdrop()
    val config = LocalConfiguration.current
    val context = LocalContext.current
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
    val dialogPlacement = fanboxDialogPlacement()
    val secureDialogProperties = remember {
        DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = true,
            securePolicy = SecureFlagPolicy.SecureOn,
        )
    }

    SecureWindowEffect(active = webSheetVisible || manualDialogVisible)

    val hintText = stringResource(R.string.fanbox_bind_hint)
    val verifyingText = stringResource(R.string.fanbox_bind_verifying)
    val invalidText = stringResource(R.string.fanbox_bind_error_invalid)
    val saveFailedText = stringResource(R.string.fanbox_bind_error_save_failed)
    val sslErrorText = stringResource(R.string.fanbox_bind_error_ssl)
    val blockedUrlText = stringResource(R.string.fanbox_bind_error_blocked_url)
    val manualHintText = stringResource(R.string.fanbox_manual_dialog_message)
    val boundToastText = stringResource(R.string.fanbox_session_bound_toast)
    val manualFetchNotReadyText = stringResource(R.string.fanbox_bind_manual_fetch_not_ready)
    val syncWebR18StatusText = stringResource(R.string.fanbox_bind_sync_web_r18_status)
    val syncBothSuccessText = stringResource(R.string.web_bind_sync_both_success)

    val activePixivUid = settingsState.session?.userId?.takeIf { it.isNotBlank() }
    val hasWebR18Cookie = settingsState.session?.hasCookie == true
    val canSyncWebR18 = pixivApi != null && activePixivUid != null && !hasWebR18Cookie
    var syncWebR18Also by remember(webSheetVisible) { mutableStateOf(canSyncWebR18) }
    var syncingWebR18Phase by remember { mutableStateOf(false) }

    val sheetVisibleState = remember { mutableStateOf(webSheetVisible) }
    LaunchedEffect(webSheetVisible) {
        sheetVisibleState.value = webSheetVisible
    }

    var webStatusMessage by remember { mutableStateOf<String?>(null) }
    var webIsError by remember { mutableStateOf(false) }
    var webVerifying by remember { mutableStateOf(false) }
    var webProgress by remember { mutableIntStateOf(0) }
    var attemptedCookies by remember { mutableStateOf<Set<String>>(emptySet()) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var hadOpenedWebSheet by remember { mutableStateOf(false) }

    val manualDraft = rememberTextFieldState()
    var manualError by remember { mutableStateOf<String?>(null) }
    var manualVerifying by remember { mutableStateOf(false) }

    val latestWebVisible by rememberUpdatedState(webSheetVisible)
    val latestOnDismissWebSheet by rememberUpdatedState(onDismissWebSheet)
    val latestOnBoundSuccess by rememberUpdatedState(onBoundSuccess)

    fun resetWebState() {
        webStatusMessage = null
        webIsError = false
        webVerifying = false
        syncingWebR18Phase = false
        webProgress = 0
        attemptedCookies = emptySet()
    }

    fun inspectAndBindWebCookie(rawCandidates: List<String>, forceManual: Boolean = false) {
        if (!latestWebVisible || webVerifying || syncingWebR18Phase) return
        val candidates = if (forceManual) {
            attemptedCookies = emptySet()
            rawCandidates.ifEmpty { readFanboxSessionCookiesFromManager(requireAuthenticatedFormat = false) }
        } else {
            rawCandidates.filterNot { it in attemptedCookies }
        }
        if (candidates.isEmpty()) {
            if (forceManual) {
                webIsError = true
                webStatusMessage = manualFetchNotReadyText
            }
            return
        }
        attemptedCookies = attemptedCookies + candidates
        webVerifying = true
        webIsError = false
        webStatusMessage = verifyingText
        scope.launch {
            val extraWebCookies = runCatching {
                CookieManager.getInstance().getCookie(FANBOX_WEB_ORIGIN)
            }.getOrNull()
            var verifiedCookie: String? = null
            var lastError: String? = null
            for (candidate in candidates) {
                val result = try {
                    api.verifySessionCookie(candidate, extraCookieHeader = extraWebCookies)
                } catch (c: CancellationException) {
                    throw c
                } catch (e: Throwable) {
                    lastError = e.javaClass.simpleName
                    null
                }
                if (result?.valid == true) {
                    verifiedCookie = candidate
                    break
                }
                if (!result?.errorMessage.isNullOrBlank()) {
                    lastError = result?.errorMessage
                }
                val liveView = webViewRef
                if (liveView != null) {
                    val webVerified = try {
                        verifyInsideLiveWebView(liveView, candidate)
                    } catch (c: CancellationException) {
                        throw c
                    } catch (_: Throwable) {
                        false
                    }
                    if (webVerified) {
                        verifiedCookie = candidate
                        break
                    }
                }
            }
            if (verifiedCookie == null) {
                webVerifying = false
                webIsError = true
                val detail = lastError?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                webStatusMessage = "$invalidText$detail"
                return@launch
            }
            val saved = settings.saveFanboxCookie(verifiedCookie)
            if (!saved) {
                webVerifying = false
                webIsError = true
                webStatusMessage = saveFailedText
                return@launch
            }
            api.clearCaches()
            val targetPixivApi = pixivApi
            val uid = activePixivUid
            var webR18Synced = false
            if (syncWebR18Also && targetPixivApi != null && uid != null) {
                // Reuse the live Pixiv SSO session before wiping WebView cookies.
                syncingWebR18Phase = true
                webVerifying = false
                webIsError = false
                webStatusMessage = syncWebR18StatusText
                var pixivCookie = runCatching {
                    CookieManager.getInstance().getCookie("https://www.pixiv.net")
                }.getOrNull()
                if (pixivCookie.isNullOrBlank() || !pixivCookie.contains("PHPSESSID=")) {
                    webViewRef?.loadUrl("https://www.pixiv.net/")
                    val deadline = System.currentTimeMillis() + 10_000L
                    while (latestWebVisible && System.currentTimeMillis() < deadline) {
                        pixivCookie = runCatching {
                            CookieManager.getInstance().getCookie("https://www.pixiv.net")
                        }.getOrNull()
                        if (!pixivCookie.isNullOrBlank() && pixivCookie.contains("PHPSESSID=")) break
                        delay(700L)
                    }
                }
                if (!pixivCookie.isNullOrBlank() && pixivCookie.contains("PHPSESSID=")) {
                    val verify = runCatching { targetPixivApi.verifyWebR18Cookie(pixivCookie) }.getOrNull()
                    if (verify?.valid == true && (verify.cookieUserId == null || verify.cookieUserId == uid)) {
                        if (settings.saveSupplementalWebCookie(uid, pixivCookie)) {
                            targetPixivApi.clearWebR18SessionExpired()
                            webR18Synced = true
                        }
                    }
                }
            }
            clearFanboxWebViewSessionData(context)
            webVerifying = false
            syncingWebR18Phase = false
            resetWebState()
            Toast.makeText(
                context,
                if (webR18Synced) syncBothSuccessText else boundToastText,
                Toast.LENGTH_SHORT,
            ).show()
            latestOnDismissWebSheet()
            latestOnBoundSuccess()
        }
    }

    suspend fun pollAndBindWebView() {
        if (!latestWebVisible || webVerifying || syncingWebR18Phase) return
        var candidates = readFanboxSessionCookiesFromManager(requireAuthenticatedFormat = true)
        if (candidates.isEmpty()) {
            val liveView = webViewRef
            if (liveView != null) {
                val currentUrl = withContext(Dispatchers.Main.immediate) { liveView.url }
                if (isPostLoginFanboxUrl(currentUrl) && readLiveWebViewUserId(liveView).isNotEmpty()) {
                    candidates = readFanboxSessionCookiesFromManager(requireAuthenticatedFormat = false)
                }
            }
        }
        if (candidates.isNotEmpty()) {
            inspectAndBindWebCookie(candidates)
        }
    }

    // Poll CookieManager periodically while the sheet is open in case login completes via SPA navigation.
    LaunchedEffect(webSheetVisible) {
        if (webSheetVisible) {
            hadOpenedWebSheet = true
            resetWebState()
            while (webSheetVisible) {
                delay(1200L)
                if (!webVerifying && !syncingWebR18Phase) {
                    pollAndBindWebView()
                }
            }
        } else if (hadOpenedWebSheet) {
            resetWebState()
            clearFanboxWebViewSessionData(context)
        }
    }

    val sheetHeight = (config.screenHeightDp.dp * 0.84f).coerceAtLeast(460.dp)
    BottomSheet(
        visible = sheetVisibleState,
        onDismissRequest = {
            if (!webVerifying) {
                onDismissWebSheet()
            }
        },
        dark = dark,
        sheetHeight = sheetHeight,
        draggable = false,
        scrollableContent = false,
        material = sheetMaterial,
        backdrop = windowBackdrop,
        leadingButton = CouiSheetButton(
            label = stringResource(R.string.action_close),
            onClick = { onDismissWebSheet() },
        ),
        titleContent = {
            Text(
                text = stringResource(R.string.fanbox_bind_sheet_title),
                kind = CouiTextKind.SheetTitle,
            )
        },
        trailingButton = CouiSheetButton(
            icon = {
                Icon(
                    imageVector = LucideThin.Download,
                    contentDescription = stringResource(R.string.fanbox_bind_manual_fetch),
                )
            },
            enabled = !webVerifying && !syncingWebR18Phase,
            onClick = {
                runCatching { CookieManager.getInstance().flush() }
                inspectAndBindWebCookie(
                    rawCandidates = readFanboxSessionCookiesFromManager(requireAuthenticatedFormat = true),
                    forceManual = true,
                )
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
                if (webVerifying) {
                    ArcLoadingSpinner(
                        color = colors.accent,
                        size = 16.dp,
                        strokeWidth = 2.dp,
                    )
                }
                Text(
                    text = webStatusMessage ?: hintText,
                    kind = CouiTextKind.ItemSummary,
                    color = statusColor,
                    modifier = Modifier.weight(1f),
                )
            }
            if (canSyncWebR18 && !syncingWebR18Phase && !webVerifying) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.fanbox_bind_sync_web_r18_option),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.title,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = syncWebR18Also,
                        onCheckedChange = { syncWebR18Also = it },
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
            if (webSheetVisible) {
                val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
                SideEffect {
                    dialogWindow?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
                DisposableEffect(Unit) {
                    markFanboxWebViewDirty(context)
                    clearFanboxWebViewSessionData()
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
                        clearFanboxWebViewSessionData(context)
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
                                        if (!isAllowedFanboxLoginUrl(targetUrl)) {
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
                                        scope.launch { pollAndBindWebView() }
                                    }
                                }
                                cm.removeAllCookies {
                                    cm.flush()
                                    loadUrl(FANBOX_LOGIN_URL)
                                }
                            }
                        },
                    )
                }
            } else {
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .height(1.dp),
                )
            }
        }
    }

    InputDialog(
        state = manualDraft,
        visible = manualDialogVisible,
        title = stringResource(R.string.fanbox_manual_dialog_title),
        message = manualError ?: manualHintText,
        placeholder = stringResource(R.string.fanbox_manual_placeholder),
        clearContentDescription = stringResource(R.string.action_clear),
        placement = dialogPlacement,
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
                val normalized = FanboxApi.normalizeSessionCookieInput(manualDraft.text.toString())
                if (normalized.isBlank()) {
                    manualError = invalidText
                    return@touchAction
                }
                manualVerifying = true
                manualError = verifyingText
                scope.launch {
                    val result = try {
                        api.verifySessionCookie(normalized)
                    } catch (c: CancellationException) {
                        throw c
                    } catch (_: Throwable) {
                        null
                    }
                    if (result == null || !result.valid) {
                        manualVerifying = false
                        manualError = invalidText
                        return@launch
                    }
                    val saved = settings.saveFanboxCookie(normalized)
                    if (!saved) {
                        manualVerifying = false
                        manualError = saveFailedText
                        return@launch
                    }
                    manualVerifying = false
                    manualDraft.clearText()
                    manualError = null
                    Toast.makeText(context, boundToastText, Toast.LENGTH_SHORT).show()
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
