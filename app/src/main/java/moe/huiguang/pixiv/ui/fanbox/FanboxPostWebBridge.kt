/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.fanbox

import android.annotation.SuppressLint
import android.content.Context
import android.net.http.SslError
import android.util.Log
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.ByteArrayInputStream
import java.io.File
import java.net.URI
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import moe.huiguang.pixiv.BuildConfig
import moe.huiguang.pixiv.data.net.FanboxApi
import org.json.JSONObject

/**
 * Reusable off-screen `WebView` bridge that executes `post.info` fetches inside the
 * `https://www.fanbox.cc` browser origin when OkHttp receives HTTP 403.
 */
class FanboxPostWebBridge(
    context: Context,
    private val sessionCookieProvider: () -> String?,
) {
    private val appContext: Context = context.applicationContext
    private val initMutex = Mutex()
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var idleCleanupJob: Job? = null
    private val pendingRequests = ConcurrentHashMap<String, CompletableDeferred<String?>>()
    private val sessionGeneration = AtomicInteger(0)

    @Volatile
    private var loadedGeneration: Int = -1

    @Volatile
    private var lastSyncedCookie: String? = null

    @Volatile
    private var pageReady: Boolean = false

    @Volatile
    private var pageLoadDeferred: CompletableDeferred<Boolean>? = null

    private var webView: WebView? = null

    /**
     * Synchronizes or clears session cookies after bind/unbind and destroys any
     * cached off-screen WebView so stale session cookies never persist on disk.
     */
    fun resetSession() {
        idleCleanupJob?.cancel()
        idleCleanupJob = null
        sessionGeneration.incrementAndGet()
        pageReady = false
        lastSyncedCookie = null
        clearBridgeSessionArtifacts()
    }

    private fun scheduleIdleCleanup() {
        idleCleanupJob?.cancel()
        idleCleanupJob = cleanupScope.launch {
            delay(IDLE_CLEANUP_DELAY_MS)
            if (pendingRequests.isEmpty()) {
                initMutex.withLock {
                    if (pendingRequests.isEmpty()) {
                        pageReady = false
                        lastSyncedCookie = null
                        clearBridgeSessionArtifacts()
                    }
                }
            }
        }
    }

    private fun clearBridgeSessionArtifacts() {
        val existing = webView
        webView = null
        cleanupScope.launch(Dispatchers.Main.immediate) {
            runCatching {
                existing?.stopLoading()
                existing?.clearCache(true)
                existing?.clearHistory()
                existing?.clearFormData()
                existing?.loadUrl("about:blank")
                existing?.destroy()
            }
            syncSessionCookies("")
            runCatching {
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().flush()
            }
            runCatching {
                android.webkit.WebStorage.getInstance().deleteAllData()
            }
            deleteBridgeDirtyMarker()
        }
    }

    private fun markBridgeDirty() {
        runCatching {
            val marker = File(appContext.noBackupFilesDir, FANBOX_BRIDGE_DIRTY_MARKER)
            marker.parentFile?.mkdirs()
            marker.createNewFile()
        }
    }

    private fun deleteBridgeDirtyMarker() {
        runCatching {
            File(appContext.noBackupFilesDir, FANBOX_BRIDGE_DIRTY_MARKER).delete()
        }
    }

    suspend fun fetchPostInfo(postId: String): String? {
        val cleanId = postId.trim()
        if (!POST_ID_REGEX.matches(cleanId)) return null
        idleCleanupJob?.cancel()

        val cookie = sessionCookieProvider()?.let(FanboxApi::normalizeSessionCookieInput).orEmpty()
        val readyView = initMutex.withLock {
            ensureReadyWebView(cookie)
        } ?: run {
            scheduleIdleCleanup()
            return null
        }

        val requestId = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<String?>()
        pendingRequests[requestId] = deferred

        val quotedId = JSONObject.quote(cleanId)
        val quotedReqId = JSONObject.quote(requestId)
        val script = """
            (function() {
              try {
                var url = "https://api.fanbox.cc/post.info?postId=" + encodeURIComponent($quotedId);
                fetch(url, {
                  method: "GET",
                  credentials: "include",
                  headers: { "Accept": "application/json, text/plain, */*" }
                }).then(function(resp) {
                  return resp.text().then(function(text) {
                    window.$JS_BRIDGE_NAME.onFetchResult($quotedReqId, resp.status, text || "");
                  });
                }).catch(function() {
                  window.$JS_BRIDGE_NAME.onFetchError($quotedReqId);
                });
              } catch (e) {
                window.$JS_BRIDGE_NAME.onFetchError($quotedReqId);
              }
            })();
        """.trimIndent()

        return try {
            withContext(Dispatchers.Main.immediate) {
                readyView.evaluateJavascript(script, null)
            }
            withTimeoutOrNull(REQUEST_TIMEOUT_MS) {
                deferred.await()
            }
        } finally {
            pendingRequests.remove(requestId)
            scheduleIdleCleanup()
        }
    }

    private suspend fun ensureReadyWebView(cookie: String): WebView? {
        val currentGen = sessionGeneration.get()
        val needsReload = !pageReady || loadedGeneration != currentGen || lastSyncedCookie != cookie

        val view = withContext(Dispatchers.Main.immediate) {
            (webView ?: createWebView().also { webView = it }).also { it.onResume() }
        }

        if (!needsReload) return view

        markBridgeDirty()
        if (cookie.isNotEmpty()) {
            syncSessionCookies(cookie)
        }
        val loadDeferred = CompletableDeferred<Boolean>()
        pageLoadDeferred = loadDeferred
        pageReady = false

        withContext(Dispatchers.Main.immediate) {
            view.loadUrl(FANBOX_WEB_HOME_URL)
        }

        val loaded = withTimeoutOrNull(PAGE_LOAD_TIMEOUT_MS) {
            loadDeferred.await()
        } ?: false
        if (pageLoadDeferred === loadDeferred) {
            pageLoadDeferred = null
        }

        if (!loaded) return null
        pageReady = true
        loadedGeneration = currentGen
        lastSyncedCookie = cookie
        return view
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(): WebView = WebView(appContext).apply {
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            setGeolocationEnabled(false)
            @Suppress("DEPRECATION")
            savePassword = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            cacheMode = WebSettings.LOAD_NO_CACHE
            databaseEnabled = false
        }
        val view = this
        runCatching {
            CookieManager.getInstance().apply {
                setAcceptCookie(true)
                setAcceptThirdPartyCookies(view, true)
            }
        }
        addJavascriptInterface(BridgeReceiver(), JS_BRIDGE_NAME)
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?,
            ): Boolean {
                val target = request?.url?.toString()
                return !isAllowedFanboxBridgeUrl(target)
            }

            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?,
            ): WebResourceResponse? {
                val target = request?.url?.toString()
                if (isAllowedFanboxBridgeSubresourceUrl(target)) {
                    return null
                }
                return WebResourceResponse(
                    "text/plain",
                    "utf-8",
                    403,
                    "Blocked",
                    emptyMap(),
                    ByteArrayInputStream(ByteArray(0)),
                )
            }

            override fun onReceivedSslError(
                view: WebView?,
                handler: SslErrorHandler?,
                error: SslError?,
            ) {
                handler?.cancel()
                pageLoadDeferred?.complete(false)
            }

            override fun onReceivedHttpError(
                view: WebView?,
                request: WebResourceRequest?,
                errorResponse: WebResourceResponse?,
            ) {
                if (request?.isForMainFrame == true) {
                    val code = errorResponse?.statusCode ?: -1
                    if (BuildConfig.DEBUG) Log.d(LOG_TAG, "origin load HTTP $code")
                    if (code >= 400) {
                        pageLoadDeferred?.complete(false)
                    }
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (url != null && url.startsWith(FANBOX_WEB_ORIGIN, ignoreCase = true)) {
                    pageLoadDeferred?.complete(true)
                }
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?,
            ) {
                if (request?.isForMainFrame == true) {
                    if (BuildConfig.DEBUG) Log.d(LOG_TAG, "origin load error code=${error?.errorCode}")
                    pageLoadDeferred?.complete(false)
                }
            }
        }
    }

    private fun syncSessionCookies(normalizedCookie: String) {
        runCatching {
            val cm = CookieManager.getInstance()
            if (normalizedCookie.isNotEmpty()) {
                val cookieHeader = "$SESSION_COOKIE_NAME=$normalizedCookie; Domain=.fanbox.cc; Path=/; Secure; HttpOnly; SameSite=Lax"
                cm.setCookie(FANBOX_WEB_ORIGIN, cookieHeader)
                cm.setCookie(FANBOX_API_ORIGIN, cookieHeader)
            } else {
                val expireDomain = "$SESSION_COOKIE_NAME=; Domain=.fanbox.cc; Path=/; Max-Age=0; Secure; HttpOnly; SameSite=Lax"
                val expireHost = "$SESSION_COOKIE_NAME=; Path=/; Max-Age=0; Secure; HttpOnly; SameSite=Lax"
                cm.setCookie(FANBOX_WEB_ORIGIN, expireDomain)
                cm.setCookie(FANBOX_API_ORIGIN, expireDomain)
                cm.setCookie(FANBOX_WEB_ORIGIN, expireHost)
                cm.setCookie(FANBOX_API_ORIGIN, expireHost)
            }
            cm.flush()
        }
    }

    private inner class BridgeReceiver {
        @JavascriptInterface
        fun onFetchResult(requestId: String, status: Int, body: String) {
            val deferred = pendingRequests.remove(requestId) ?: return
            if (status == 200 && body.isNotBlank() && body.length <= MAX_BRIDGE_RESPONSE_CHARS) {
                deferred.complete(body)
            } else {
                if (BuildConfig.DEBUG) {
                    Log.d(LOG_TAG, "post.info bridge returned HTTP $status bodyLen=${body.length}")
                }
                deferred.complete(null)
            }
        }

        @JavascriptInterface
        fun onFetchError(requestId: String) {
            pendingRequests.remove(requestId)?.complete(null)
        }
    }

    companion object {
        private const val LOG_TAG = "FanboxPostBridge"
        internal const val FANBOX_BRIDGE_DIRTY_MARKER = "fanbox_bridge_session_dirty"
        private const val FANBOX_WEB_ORIGIN = "https://www.fanbox.cc"
        private const val FANBOX_WEB_HOME_URL = "https://www.fanbox.cc/"
        private const val FANBOX_API_ORIGIN = "https://api.fanbox.cc"
        private const val SESSION_COOKIE_NAME = "FANBOXSESSID"
        private const val JS_BRIDGE_NAME = "FanboxPostBridge"
        private const val PAGE_LOAD_TIMEOUT_MS = 15_000L
        private const val REQUEST_TIMEOUT_MS = 15_000L
        private const val IDLE_CLEANUP_DELAY_MS = 30_000L
        private const val MAX_BRIDGE_RESPONSE_CHARS = 4 * 1024 * 1024
        private val POST_ID_REGEX = Regex("^[0-9]+$")

        private fun isAllowedFanboxBridgeUrl(rawUrl: String?): Boolean {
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

        private fun isAllowedFanboxBridgeSubresourceUrl(rawUrl: String?): Boolean {
            if (rawUrl.isNullOrBlank()) return false
            val uri = try {
                URI(rawUrl.trim())
            } catch (_: Exception) {
                return false
            }
            if (!uri.scheme.equals("https", ignoreCase = true)) return false
            if (uri.rawUserInfo != null) return false
            val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
            return host == "fanbox.cc" ||
                host.endsWith(".fanbox.cc") ||
                host == "pximg.net" ||
                host.endsWith(".pximg.net") ||
                host == "challenges.cloudflare.com" ||
                host.endsWith(".cloudflare.com")
        }
    }
}
