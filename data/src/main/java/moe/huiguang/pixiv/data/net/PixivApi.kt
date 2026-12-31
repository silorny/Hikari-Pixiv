/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.net

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import moe.huiguang.pixiv.data.model.AuthorWorksWindow
import moe.huiguang.pixiv.data.model.BookmarkContinuation
import moe.huiguang.pixiv.data.model.BookmarkItem
import moe.huiguang.pixiv.data.model.BookmarkScanMode
import moe.huiguang.pixiv.data.model.CommentEmoji
import moe.huiguang.pixiv.data.model.CommentPage
import moe.huiguang.pixiv.data.model.CommentStamp
import moe.huiguang.pixiv.data.model.CommentWriteResult
import moe.huiguang.pixiv.data.model.HomeFeed
import moe.huiguang.pixiv.data.model.HistoryEntry
import moe.huiguang.pixiv.data.model.OfficialTextTranslation
import moe.huiguang.pixiv.data.model.SeriesDetail
import moe.huiguang.pixiv.data.model.IllustDetail
import moe.huiguang.pixiv.data.model.IllustPage
import moe.huiguang.pixiv.data.model.NovelDetail
import moe.huiguang.pixiv.data.model.NovelImage
import moe.huiguang.pixiv.data.model.NovelSeries
import moe.huiguang.pixiv.data.model.PixivisionDetail
import moe.huiguang.pixiv.data.model.PixivisionSummary
import moe.huiguang.pixiv.data.model.RankingMode
import moe.huiguang.pixiv.data.model.RelatedIllustsPage
import moe.huiguang.pixiv.data.model.SearchAiFilter
import moe.huiguang.pixiv.data.model.SearchCategory
import moe.huiguang.pixiv.data.model.SearchDateRange
import moe.huiguang.pixiv.data.model.SearchItem
import moe.huiguang.pixiv.data.model.SearchMode
import moe.huiguang.pixiv.data.model.SearchPageResult
import moe.huiguang.pixiv.data.model.SearchRatingFilter
import moe.huiguang.pixiv.data.model.SearchSortOrder
import moe.huiguang.pixiv.data.model.SearchStreamPage
import moe.huiguang.pixiv.data.model.SeriesContent
import moe.huiguang.pixiv.data.model.SeriesLink
import moe.huiguang.pixiv.data.store.CommentAssetsCache
import moe.huiguang.pixiv.data.store.HomeRecommendSource
import java.io.File
import moe.huiguang.pixiv.data.model.SeriesNav
import moe.huiguang.pixiv.data.model.TagEncyclopediaKind
import moe.huiguang.pixiv.data.model.TagMetadata
import moe.huiguang.pixiv.data.model.TagSuggestion
import moe.huiguang.pixiv.data.model.TrendingTagItem
import moe.huiguang.pixiv.data.model.UserProfile
import moe.huiguang.pixiv.data.model.WatchedSeriesUpdate
import moe.huiguang.pixiv.data.model.UserSearchItem
import moe.huiguang.pixiv.data.model.UserSearchResult
import moe.huiguang.pixiv.data.model.parseSeriesNav
import moe.huiguang.pixiv.data.model.uncropThumb
import moe.huiguang.pixiv.data.search.MultiTagQuery
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Raised for transport / server failures (as opposed to "not found"). */
class PixivException(message: String, val code: Int = -1) : IOException(message)

// Never cache an error payload as a successful search with zero matches.
internal fun parseSearchResponse(body: String): JSONObject {
    val json = try {
        JSONObject(body)
    } catch (_: org.json.JSONException) {
        throw PixivException("network")
    }
    if (json.optBoolean("error") || json.optJSONObject("error") != null) throw PixivException("network")
    return json
}

/** Returns true when [error] (or any cause in its chain) represents a network/request timeout. */
fun isTimeoutThrowable(error: Throwable?): Boolean {
    var cur: Throwable? = error
    repeat(6) {
        if (cur == null) return false
        when {
            cur is java.net.SocketTimeoutException ||
                cur is kotlinx.coroutines.TimeoutCancellationException -> return true
            cur is PixivException && (cur.code == 408 || cur.code == 504) -> return true
            cur is java.io.InterruptedIOException &&
                (cur.message.orEmpty().contains("timeout", ignoreCase = true) ||
                    cur.message.orEmpty().contains("timed out", ignoreCase = true)) -> return true
            cur.message.orEmpty().contains("timeout", ignoreCase = true) ||
                cur.message.orEmpty().contains("timed out", ignoreCase = true) -> return true
        }
        cur = cur.cause
    }
    return false
}

private val ERROR_QUERY_REGEX = Regex("""(https?://[^\s?#]+)\?[^\s]*""")
private val ERROR_SECRET_KV_REGEX = Regex("""(?i)\b(PHPSESSID|access_token|refresh_token|code|code_verifier)=[^\s;,&]+""")
private val ERROR_BEARER_REGEX = Regex("""(?i)\bBearer\s+[A-Za-z0-9._-]+""")

/** Strips URL query parameters, cookies, and bearer tokens before displaying or persisting errors. */
fun sanitizeUserFacingError(raw: String?, fallback: String = ""): String {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return fallback
    val cleaned = trimmed
        .replace(ERROR_QUERY_REGEX, "$1?…")
        .replace(ERROR_SECRET_KV_REGEX, "$1=…")
        .replace(ERROR_BEARER_REGEX, "Bearer …")
        .replace(Regex("""\s+"""), " ")
        .trim()
    if (cleaned.isEmpty()) return fallback
    return if (cleaned.length > 160) cleaned.take(159) + "…" else cleaned
}

/**
 * Thin client over the public Pixiv web ("ajax") endpoints.
 *
 * Three things make this work from a plain HTTP client:
 *  - `https://www.pixiv.net/ajax/...` answers without any login cookie for
 *    all-ages works.
 *  - images live on `i.pximg.net`, which refuses (403) any request whose
 *    `Referer` is not exactly `https://www.pixiv.net/`, so every request going
 *    through [client] carries that header.
 *  - R-18 works are only ever returned to an authenticated session, so the
 *    cookie captured at login is attached to every request as well.
 *
 * `baseUrl` and [cookieProvider] are constructor parameters so the whole
 * protocol can be exercised against a local MockWebServer without touching the
 * real site.
 */
class PixivApi(
    private val baseUrl: String = DEFAULT_BASE,
    private val cookieProvider: () -> String? = { SessionHolder.cookie },
    private val debugLogging: Boolean = false,
    private val appApiBaseUrl: String = PixivAppApi.DEFAULT_APP_API_BASE,
    private val oauthTokenProvider: () -> String? = { SessionHolder.accessToken },
    private val oauthRefreshTokenProvider: () -> String? = { SessionHolder.refreshToken },
    private val oauthExpiresAtProvider: () -> Long = { SessionHolder.expiresAtMillis },
    private val oauthUserIdProvider: () -> String? = { SessionHolder.userId },
    private val oauthClient: PixivOAuthClient = PixivOAuthClient(),
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val languageProvider: () -> Pair<TranslationTargetLanguage, String> = {
        TranslationTargetLanguage.FOLLOW_APP to java.util.Locale.getDefault().toLanguageTag()
    },
    private val includeWebR18InRecommendProvider: () -> Boolean = { false },
    private val homeRecommendSourceProvider: () -> HomeRecommendSource = { HomeRecommendSource.APP },
    private val directNetwork: DirectNetworkSupport = DirectNetworkSupport { DirectNetworkConfig() },
    commentAssetsCacheFile: File? = null,
) {

    companion object {
        const val DEFAULT_BASE = "https://www.pixiv.net"
        const val REFERER = "https://www.pixiv.net/"
        const val PAGE_URL = "https://www.pixiv.net/artworks/"
        const val NOVEL_PAGE_URL = "https://www.pixiv.net/novel/show.php?id="

        private const val UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        private const val SERIES_CACHE_MAX = 12
        private const val AUTOCOMPLETE_CACHE_MAX = 64
        private const val AUTOCOMPLETE_CACHE_TTL_MS = 60_000L
        private const val TAG_COVER_CACHE_MAX = 128
        private const val TAG_COVER_CACHE_TTL_MS = 600_000L
        private const val BOOKMARK_CHECK_BATCH = 3
        private const val BOOKMARK_COUNT_TTL_MS = 300_000L
        private const val RETRY_DELAY_MS = 700L
        private const val WEB_MIN_RATE_LIMIT_COOLDOWN_MS = 4_000L
        private const val WEB_DEFAULT_RATE_LIMIT_COOLDOWN_MS = 6_000L
        private const val WEB_MAX_RATE_LIMIT_COOLDOWN_MS = 15_000L
        private const val WEB_LOOPBACK_RATE_LIMIT_COOLDOWN_MS = 200L
        internal val RANKING_DATE_ISO_REGEX = Regex("""^\d{4}-\d{2}-\d{2}$""")
    }

    private val ua = UA
    private val baseHost: String? = baseUrl.toHttpUrlOrNull()?.host?.lowercase()
    private val allowLoopbackTestHost: Boolean =
        baseUrl.startsWith("http://127.0.0.1") || baseUrl.startsWith("http://localhost")
    private val appApiBaseHost: String? = appApiBaseUrl.toHttpUrlOrNull()?.host?.lowercase()
    private val allowAppApiLoopback: Boolean =
        appApiBaseUrl.startsWith("http://127.0.0.1") || appApiBaseUrl.startsWith("http://localhost")

    private fun isValidPathId(id: String): Boolean {
        if (id.isEmpty()) return false
        return if (allowLoopbackTestHost || allowAppApiLoopback) {
            id.length <= 64 && id.all { it.isLetterOrDigit() || it == '_' || it == '-' }
        } else {
            id.length <= 32 && id.all { it in '0'..'9' }
        }
    }

    private fun isAppApiOrOAuthHostName(host: String): Boolean =
        host == "app-api.pixiv.net" || host == "oauth.secure.pixiv.net"

    private fun isAppApiHost(request: Request): Boolean {
        val host = request.url.host.lowercase()
        if (host == "app-api.pixiv.net") return request.isHttps
        return allowAppApiLoopback && appApiBaseHost != null && host == appApiBaseHost
    }

    internal fun isPixivCookieHost(host: String): Boolean =
        host == "pixiv.net" || host == "www.pixiv.net" || host == "touch.pixiv.net"

    internal fun isAllowedPixivHost(request: Request): Boolean {
        val host = request.url.host.lowercase()
        if (isAppApiOrOAuthHostName(host)) return false
        if (isPixivCookieHost(host) ||
            host == "embed.pixiv.net" ||
            host == "pximg.net" || host.endsWith(".pximg.net") ||
            host == "pixivision.net" || host.endsWith(".pixivision.net")
        ) {
            return request.isHttps
        }
        return allowLoopbackTestHost && baseHost != null && host == baseHost
    }

    private fun isConfiguredLoopbackHost(request: Request): Boolean {
        if (!allowLoopbackTestHost && !allowAppApiLoopback) return false
        val host = request.url.host.lowercase()
        return host == "127.0.0.1" || host == "localhost" || host == "::1"
    }

    private fun isAllowedOutboundHost(request: Request): Boolean {
        if (isAllowedPixivHost(request) || isAppApiHost(request)) return true
        val host = request.url.host.lowercase()
        if (host == "oauth.secure.pixiv.net") return request.isHttps
        if (host == "pixiv.me" || host.endsWith(".pixiv.me")) {
            return request.isHttps
        }
        if (request.isHttps && directNetwork.isAllowedImageMirrorHost(request.url.host)) return true
        return isConfiguredLoopbackHost(request)
    }

    internal fun isCookieAllowed(request: Request): Boolean {
        if (isAppApiHost(request)) return false
        val host = request.url.host.lowercase()
        if (isPixivCookieHost(host)) {
            return request.isHttps
        }
        return allowLoopbackTestHost && baseHost != null && host == baseHost
    }

    /** Shared by the API calls and by Coil's image loading. */
    val client: OkHttpClient = OkHttpClient.Builder()
        .apply { directNetwork.applyTo(this, enableImageMirror = true) }
        .addInterceptor { chain ->
            val original = chain.request()
            val builder = original.newBuilder()
            if (isAllowedPixivHost(original) && !isAppApiHost(original)) {
                builder.header("Accept-Language", "zh-CN,zh;q=0.9,ja;q=0.8,en;q=0.7")
                if (original.header("Referer") == null) {
                    builder.header("Referer", REFERER)
                }
            }
            if (original.header("User-Agent") == null) {
                builder.header("User-Agent", ua)
            }
            chain.proceed(builder.build())
        }
        .addNetworkInterceptor { chain ->
            val request = chain.request()
            val host = request.url.host.lowercase()
            if (!request.isHttps && !isConfiguredLoopbackHost(request)) {
                throw IOException("Blocked cleartext HTTP request")
            }
            if (!isAllowedOutboundHost(request)) {
                throw IOException("Blocked non-official host: $host")
            }
            val builder = request.newBuilder()
            if (!isAllowedPixivHost(request) && !isAppApiHost(request)) {
                builder.removeHeader("Referer")
                builder.removeHeader("Accept-Language")
                builder.removeHeader("Origin")
                builder.removeHeader("X-Csrf-Token")
                builder.removeHeader("X-Requested-With")
            }
            if (!isAppApiHost(request)) {
                builder.removeHeader("Authorization")
                builder.removeHeader("App-OS")
                builder.removeHeader("App-OS-Version")
                builder.removeHeader("App-Version")
            }
            // Enforce cookie scope on every network hop (including 30x redirects)
            // so session cookies never leak to non-Pixiv hosts or over cleartext.
            if (isCookieAllowed(request)) {
                val explicitCookie = request.header("Cookie")
                val raw = explicitCookie ?: cookieProvider()
                val normalized = raw?.let(::normalizeCookieHeader).orEmpty()
                if (normalized.isNotEmpty()) {
                    builder.header("Cookie", normalized)
                } else {
                    builder.removeHeader("Cookie")
                }
            } else {
                builder.removeHeader("Cookie")
            }
            chain.proceed(builder.build())
        }
        .dispatcher(
            Dispatcher().apply {
                maxRequests = 64
                maxRequestsPerHost = 12
            },
        )
        .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
        .connectTimeout(15, TimeUnit.SECONDS)
        // A heavily illustrated novel is a ~1 MB JSON response; keep API calls responsive
        // while ImageDownloader clones a dedicated 90s client for multi-MB originals.
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(45, TimeUnit.SECONDS)
        .build()

    fun evictConnections() {
        client.connectionPool.evictAll()
    }

    private val appApi: PixivAppApi by lazy {
        PixivAppApi(
            appApiBaseUrl = appApiBaseUrl,
            client = client,
            oauthClient = oauthClient,
            accessTokenProvider = oauthTokenProvider,
            refreshTokenProvider = oauthRefreshTokenProvider,
            expiresAtProvider = oauthExpiresAtProvider,
            userIdProvider = oauthUserIdProvider,
            clockMillis = clockMillis,
            isValidPathId = ::isValidPathId,
            parseIllustPages = ::parseIllustPagesJson,
            plainSnippet = ::plainSnippet,
            languageProvider = languageProvider,
            log = ::logApi,
        )
    }

    private fun currentWebLang(): String {
        val (target, localeTag) = languageProvider()
        return resolvePixivWebLang(target, localeTag)
    }

    private val _webR18SessionExpired = MutableStateFlow(false)
    val webR18SessionExpired: StateFlow<Boolean> = _webR18SessionExpired.asStateFlow()

    fun clearWebR18SessionExpired() {
        _webR18SessionExpired.value = false
    }

    private fun useAppApi(): Boolean =
        !oauthTokenProvider().isNullOrBlank() || !oauthRefreshTokenProvider().isNullOrBlank()

    /**
     * Validates a web `PHPSESSID` (or full `Cookie` header) against Pixiv's R-18 home
     * endpoint without mutating the currently active session.
     */
    suspend fun verifyWebR18Cookie(rawCookie: String): WebCookieVerifyResult = withContext(Dispatchers.IO) {
        val normalized = normalizeManualWebCookieInput(rawCookie)
        if (normalized.isBlank()) {
            return@withContext WebCookieVerifyResult(valid = false, errorMessage = "empty")
        }
        val cookieUid = extractCookieUserId(normalized)
        val (code, body) = try {
            get(
                url = "$baseUrl/ajax/top/illust?mode=r18&lang=zh",
                accept = "application/json",
                cookie = normalized,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            return@withContext WebCookieVerifyResult(
                valid = false,
                cookieUserId = cookieUid,
                errorMessage = e.message ?: "network",
            )
        }
        if (code != 200) {
            return@withContext WebCookieVerifyResult(
                valid = false,
                cookieUserId = cookieUid,
                httpCode = code,
                errorMessage = "HTTP $code",
            )
        }
        val root = runCatching { JSONObject(body) }.getOrNull()
        if (root == null || root.optBoolean("error") || root.optJSONObject("body") == null) {
            return@withContext WebCookieVerifyResult(
                valid = false,
                cookieUserId = cookieUid,
                httpCode = code,
                errorMessage = root?.optString("message")?.ifBlank { "invalid" } ?: "invalid",
            )
        }
        WebCookieVerifyResult(valid = true, cookieUserId = cookieUid, httpCode = code)
    }

    private suspend fun webAllTopFeed(): Pair<List<SearchItem>, List<SearchItem>>? {
        val cookie = cookieProvider()?.takeIf { it.isNotBlank() } ?: return null
        return try {
            val (illustPair, mangaPair, novelPair) = coroutineScope {
                val i = async {
                    get(url = "$baseUrl/ajax/top/illust?mode=all&lang=zh", accept = "application/json", cookie = cookie)
                }
                val m = async {
                    runCatching {
                        get(url = "$baseUrl/ajax/top/manga?mode=all&lang=zh", accept = "application/json", cookie = cookie)
                    }.getOrNull()
                }
                val n = async {
                    runCatching {
                        get(url = "$baseUrl/ajax/top/novel?mode=all&lang=zh", accept = "application/json", cookie = cookie)
                    }.getOrNull()
                }
                Triple(i.await(), m.await(), n.await())
            }
            val (code, body) = illustPair
            if (code == 400 || code == 401) {
                _webR18SessionExpired.value = true
                return null
            }
            if (code != 200) return null
            val root = runCatching { JSONObject(body) }.getOrNull() ?: return null
            if (root.optBoolean("error")) {
                _webR18SessionExpired.value = true
                return null
            }
            val illustFeed = runCatching { parseHomePayload(body, novel = false) }.getOrNull() ?: return null
            _webR18SessionExpired.value = false
            val mangaFeed = mangaPair?.takeIf { it.first == 200 }?.let { (_, raw) ->
                runCatching { parseHomePayload(raw, novel = false) }.getOrNull()
            }
            val novelFeed = novelPair?.takeIf { it.first == 200 }?.let { (_, raw) ->
                runCatching { parseHomePayload(raw, novel = true) }.getOrNull()
            }
            val mergedRecommended = interleaveRecommendedStreams(
                illusts = illustFeed.recommended,
                mangas = mangaFeed?.recommended.orEmpty().map { it.copy(category = SearchCategory.MANGA) },
            )
            mergedRecommended to novelFeed?.recommended.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun webAllDiscovery(category: Int): List<SearchItem>? {
        val cookie = cookieProvider()?.takeIf { it.isNotBlank() } ?: return null
        return try {
            suspend fun fetchIllustLike(url: String, forceManga: Boolean): Pair<Int, List<SearchItem>?> {
                val (code, body) = get(url = url, accept = "application/json", cookie = cookie)
                if (code == 400 || code == 401) return code to null
                if (code != 200) return code to emptyList()
                val root = runCatching { JSONObject(body) }.getOrNull() ?: return code to emptyList()
                if (root.optBoolean("error")) return 401 to null
                val arr = root.optJSONObject("body")?.optJSONArray("illusts") ?: return code to emptyList()
                val items = buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val parsed = parseThumbIllust(o)
                        if (parsed.id.isNotEmpty()) {
                            add(if (forceManga) parsed.copy(category = SearchCategory.MANGA) else parsed)
                        }
                    }
                }
                return code to items
            }
            when (category) {
                3 -> {
                    val (code, body) = get(
                        url = "$baseUrl/ajax/novel/discovery?mode=all&limit=24&lang=zh",
                        accept = "application/json",
                        cookie = cookie,
                    )
                    if (code == 400 || code == 401) {
                        _webR18SessionExpired.value = true
                        return null
                    }
                    if (code != 200) return null
                    val root = runCatching { JSONObject(body) }.getOrNull() ?: return null
                    if (root.optBoolean("error")) {
                        _webR18SessionExpired.value = true
                        return null
                    }
                    _webR18SessionExpired.value = false
                    val arr = root.optJSONObject("body")?.optJSONArray("novels") ?: return emptyList()
                    buildList {
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val parsed = parseThumbNovel(o)
                            if (parsed.id.isNotEmpty()) add(parsed)
                        }
                    }
                }
                1 -> {
                    val (code, items) = fetchIllustLike(
                        "$baseUrl/ajax/illust/discovery?mode=all&limit=30&lang=zh",
                        forceManga = false,
                    )
                    if (items == null) {
                        _webR18SessionExpired.value = true
                        null
                    } else {
                        if (code == 200) _webR18SessionExpired.value = false
                        items
                    }
                }
                2 -> {
                    val (code, items) = fetchIllustLike(
                        "$baseUrl/ajax/manga/discovery?mode=all&limit=24&lang=zh",
                        forceManga = true,
                    )
                    if (items == null) {
                        _webR18SessionExpired.value = true
                        null
                    } else {
                        if (code == 200) _webR18SessionExpired.value = false
                        items
                    }
                }
                else -> {
                    val (illustRes, mangaRes) = coroutineScope {
                        val i = async {
                            runCatching {
                                fetchIllustLike("$baseUrl/ajax/illust/discovery?mode=all&limit=24&lang=zh", forceManga = false)
                            }.getOrNull()
                        }
                        val m = async {
                            runCatching {
                                fetchIllustLike("$baseUrl/ajax/manga/discovery?mode=all&limit=12&lang=zh", forceManga = true)
                            }.getOrNull()
                        }
                        i.await() to m.await()
                    }
                    val illustExpired = illustRes != null && illustRes.second == null
                    val mangaExpired = mangaRes != null && mangaRes.second == null
                    if (illustExpired && mangaExpired) {
                        _webR18SessionExpired.value = true
                        return null
                    }
                    if (illustRes == null && mangaRes == null) return null
                    if (illustExpired || mangaExpired) {
                        _webR18SessionExpired.value = true
                    } else if (illustRes?.first == 200 || mangaRes?.first == 200) {
                        _webR18SessionExpired.value = false
                    }
                    interleaveRecommendedStreams(
                        illusts = illustRes?.second.orEmpty(),
                        mangas = mangaRes?.second.orEmpty(),
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun webR18TopFeed(): List<SearchItem> {
        val cookie = cookieProvider()?.takeIf { it.isNotBlank() } ?: return emptyList()
        return try {
            val (illustPair, mangaPair) = coroutineScope {
                val i = async {
                    get(
                        url = "$baseUrl/ajax/top/illust?mode=r18&lang=zh",
                        accept = "application/json",
                        cookie = cookie,
                    )
                }
                val m = async {
                    runCatching {
                        get(
                            url = "$baseUrl/ajax/top/manga?mode=r18&lang=zh",
                            accept = "application/json",
                            cookie = cookie,
                        )
                    }.getOrNull()
                }
                i.await() to m.await()
            }
            val (code, body) = illustPair
            if (code == 400 || code == 401) {
                _webR18SessionExpired.value = true
                return emptyList()
            }
            if (code != 200) return emptyList()
            val root = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList()
            if (root.optBoolean("error")) {
                _webR18SessionExpired.value = true
                return emptyList()
            }
            val illustFeed = runCatching { parseHomePayload(body, novel = false) }.getOrNull()
                ?: return emptyList()
            _webR18SessionExpired.value = false
            val mangaItems = mangaPair
                ?.takeIf { it.first == 200 }
                ?.let { (_, raw) -> runCatching { parseHomePayload(raw, novel = false) }.getOrNull() }
                ?.recommended
                .orEmpty()
                .map { it.copy(category = SearchCategory.MANGA, xRestrict = it.xRestrict.coerceAtLeast(1)) }
            val illustItems = illustFeed.recommended.map {
                it.copy(xRestrict = it.xRestrict.coerceAtLeast(1))
            }
            interleaveRecommendedStreams(illusts = illustItems, mangas = mangaItems, stride = 3)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun webR18Discovery(category: Int): List<SearchItem> {
        val cookie = cookieProvider()?.takeIf { it.isNotBlank() } ?: return emptyList()
        return try {
            suspend fun fetchEndpoint(url: String, forceManga: Boolean): Pair<Int, List<SearchItem>?> {
                val (code, body) = get(url = url, accept = "application/json", cookie = cookie)
                if (code == 400 || code == 401) return code to null
                if (code != 200) return code to emptyList()
                val root = runCatching { JSONObject(body) }.getOrNull() ?: return code to emptyList()
                if (root.optBoolean("error")) return 401 to null
                val arr = root.optJSONObject("body")?.optJSONArray("illusts") ?: return code to emptyList()
                val items = buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val parsed = parseThumbIllust(o)
                        if (parsed.id.isNotEmpty()) {
                            add(
                                parsed.copy(
                                    category = if (forceManga) SearchCategory.MANGA else parsed.category,
                                    xRestrict = parsed.xRestrict.coerceAtLeast(1),
                                ),
                            )
                        }
                    }
                }
                return code to items
            }
            when (category) {
                1 -> {
                    val (code, items) = fetchEndpoint(
                        "$baseUrl/ajax/illust/discovery?mode=r18&limit=18&lang=zh",
                        forceManga = false,
                    )
                    if (items == null) {
                        _webR18SessionExpired.value = true
                        emptyList()
                    } else {
                        if (code == 200) _webR18SessionExpired.value = false
                        items
                    }
                }
                2 -> {
                    val (code, items) = fetchEndpoint(
                        "$baseUrl/ajax/manga/discovery?mode=r18&limit=18&lang=zh",
                        forceManga = true,
                    )
                    if (items == null) {
                        _webR18SessionExpired.value = true
                        emptyList()
                    } else {
                        if (code == 200) _webR18SessionExpired.value = false
                        items
                    }
                }
                else -> {
                    val (illustRes, mangaRes) = coroutineScope {
                        val i = async {
                            runCatching {
                                fetchEndpoint(
                                    "$baseUrl/ajax/illust/discovery?mode=r18&limit=16&lang=zh",
                                    forceManga = false,
                                )
                            }.getOrNull()
                        }
                        val m = async {
                            runCatching {
                                fetchEndpoint(
                                    "$baseUrl/ajax/manga/discovery?mode=r18&limit=8&lang=zh",
                                    forceManga = true,
                                )
                            }.getOrNull()
                        }
                        i.await() to m.await()
                    }
                    val illustExpired = illustRes != null && illustRes.second == null
                    val mangaExpired = mangaRes != null && mangaRes.second == null
                    if (illustExpired && mangaExpired) {
                        _webR18SessionExpired.value = true
                        emptyList()
                    } else {
                        if (illustExpired || mangaExpired) {
                            _webR18SessionExpired.value = true
                        } else if (illustRes?.first == 200 || mangaRes?.first == 200) {
                            _webR18SessionExpired.value = false
                        }
                        interleaveRecommendedStreams(
                            illusts = illustRes?.second.orEmpty(),
                            mangas = mangaRes?.second.orEmpty(),
                            stride = 3,
                        )
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    // ---------------------------------------------------------------- illust

    /**
     * Raw response of the personalised top page.
     *
     * The JSON is a deep, section-based payload whose exact shape has changed
     * several times, so the parser is written against the *raw* body and this
     * entry is kept public for diagnostics.
     */
    suspend fun homeFeedRaw(): Pair<Int, String> =
        getJson("$baseUrl/ajax/top/illust?mode=all&lang=zh")

    /** Manga counterpart of [homeFeedRaw]; same `page` / `thumbnails` shape. */
    suspend fun homeMangaRaw(): Pair<Int, String> =
        getJson("$baseUrl/ajax/top/manga?mode=all&lang=zh")

    /** Novel counterpart of [homeFeedRaw]; same `page` / `thumbnails` shape. */
    suspend fun homeNovelRaw(): Pair<Int, String> =
        getJson("$baseUrl/ajax/top/novel?mode=all&lang=zh")

    /**
     * The signed-in home feed, or `null` when the illust endpoint refuses the
     * session (it answers **400** without one). Manga and novels are fetched in parallel
     * from `/ajax/top/manga` and `/ajax/top/novel` and merged into the same sections;
     * an auxiliary failure never hides the illustration feed.
     */
    suspend fun homeFeed(
        includePixivision: Boolean = false,
        paging: HomePaging = appApi.defaultPaging,
    ): HomeFeed? = withContext(Dispatchers.IO) {
        if (useAppApi()) {
            val hasWebCookie = !cookieProvider().isNullOrBlank()
            val useWebSource = homeRecommendSourceProvider() == HomeRecommendSource.WEB && hasWebCookie
            val includeR18 = includeWebR18InRecommendProvider() && hasWebCookie
            if (useWebSource) {
                val (appFeed, webAllPair, r18Items) = coroutineScope {
                    val app = async { appApi.homeFeed(includePixivision, paging) { pixivisionList() } }
                    val web = async { webAllTopFeed() }
                    val r18 = if (includeR18) async { webR18TopFeed() } else null
                    Triple(app.await(), web.await(), r18?.await().orEmpty())
                }
                if (appFeed == null) return@withContext null
                if (webAllPair != null) {
                    val combined = if (r18Items.isNotEmpty()) {
                        interleaveR18Recommended(sfw = webAllPair.first, r18 = r18Items, stride = 2)
                    } else {
                        webAllPair.first
                    }
                    if (includeR18) {
                        logApi(
                            "homeFeed r18 mix: source=WEB baseCount=${webAllPair.first.size} " +
                                "r18Count=${r18Items.size} webExpired=${_webR18SessionExpired.value}",
                        )
                    }
                    return@withContext appFeed.copy(
                        recommended = combined.ifEmpty { appFeed.recommended },
                        novelRecommended = webAllPair.second.ifEmpty { appFeed.novelRecommended },
                    )
                }
                return@withContext appFeed
            }
            if (includeR18) {
                val (appFeed, r18Items) = coroutineScope {
                    val app = async { appApi.homeFeed(includePixivision, paging) { pixivisionList() } }
                    val r18 = async { webR18TopFeed() }
                    app.await() to r18.await()
                }
                if (appFeed == null) return@withContext null
                logApi(
                    "homeFeed r18 mix: source=APP baseCount=${appFeed.recommended.size} " +
                        "r18Count=${r18Items.size} webExpired=${_webR18SessionExpired.value}",
                )
                return@withContext if (r18Items.isNotEmpty()) {
                    appFeed.copy(
                        recommended = interleaveR18Recommended(
                            sfw = appFeed.recommended,
                            r18 = r18Items,
                            stride = 2,
                        ),
                    )
                } else {
                    appFeed
                }
            }
            return@withContext appApi.homeFeed(includePixivision, paging) { pixivisionList() }
        }
        val illustPair: Pair<Int, String>
        val mangaPair: Pair<Int, String>?
        val novelPair: Pair<Int, String>?
        val features: List<PixivisionSummary>
        coroutineScope {
            val illust = async {
                try {
                    homeFeedRaw()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IOException) {
                    throw PixivException(e.message ?: "network")
                }
            }
            val manga = async {
                runCatching { homeMangaRaw() }.getOrNull()
            }
            val novel = async {
                runCatching { homeNovelRaw() }.getOrNull()
            }
            val pixivision = if (includePixivision) {
                async { runCatching { pixivisionList() }.getOrDefault(emptyList()) }
            } else {
                null
            }
            illustPair = illust.await()
            mangaPair = manga.await()
            novelPair = novel.await()
            features = pixivision?.await().orEmpty()
        }

        val (code, body) = illustPair
        if (code == 400 || code == 401) return@withContext null
        if (code != 200) throw PixivException("HTTP $code", code)
        val illustFeed = parseHomePayload(body, novel = false) ?: return@withContext null
        val mangaFeed = mangaPair?.takeIf { it.first == 200 }?.let { (_, raw) ->
            runCatching { parseHomePayload(raw, novel = false) }.getOrNull()
        }
        val novelFeed = novelPair?.takeIf { it.first == 200 }?.let { (_, raw) ->
            runCatching { parseHomePayload(raw, novel = true) }.getOrNull()
        }
        val mergedRecommended = interleaveRecommendedStreams(
            illusts = illustFeed.recommended,
            mangas = mangaFeed?.recommended.orEmpty().map { it.copy(category = SearchCategory.MANGA) },
        )
        illustFeed.copy(
            recommended = mergedRecommended,
            novelRecommended = novelFeed?.recommended.orEmpty(),
            novelFollowing = novelFeed?.following.orEmpty(),
            pixivision = features,
        )
    }

    private fun parseHomePayload(body: String, novel: Boolean): HomeFeed? {
        val root = JSONObject(body)
        if (root.optBoolean("error")) return null
        val payload = root.optJSONObject("body") ?: return null
        val page = payload.optJSONObject("page") ?: return null
        val cache = payload.optJSONObject("thumbnails")
            ?.optJSONArray(if (novel) "novel" else "illust")

        val byId = HashMap<String, SearchItem>()
        if (cache != null) {
            for (i in 0 until cache.length()) {
                val o = cache.optJSONObject(i) ?: continue
                val item = if (novel) parseThumbNovel(o) else parseThumbIllust(o)
                if (item.id.isNotEmpty()) byId[item.id] = item
            }
        }

        fun resolveIds(ids: JSONArray?, limit: Int): List<SearchItem> {
            if (ids == null) return emptyList()
            val out = ArrayList<SearchItem>(minOf(ids.length(), limit))
            for (i in 0 until ids.length()) {
                if (out.size >= limit) break
                val id = ids.opt(i)?.toString().orEmpty()
                byId[id]?.let { out.add(it) }
            }
            return out
        }

        val recommendIds = page.optJSONObject("recommend")?.optJSONArray("ids")
        val recommended = resolveIds(recommendIds, 60)

        val rankingItems = page.optJSONObject("ranking")?.opt("items") as? JSONArray
        val ranking = if (rankingItems == null) {
            emptyList()
        } else {
            buildList {
                for (i in 0 until rankingItems.length()) {
                    if (size >= 30) break
                    val id = rankingItems.optJSONObject(i)?.optString("id").orEmpty()
                    byId[id]?.let { add(it) }
                }
            }
        }

        // Illustrations use `follow`; novels expose the same idea as `newNovels`.
        val followingIds = if (novel) page.optJSONArray("newNovels") else page.optJSONArray("follow")
        val following = resolveIds(followingIds, 30)

        // `tags` is the per-account recommendation list; `trendingTags` is global,
        // so prefer the former for the home chips.
        val tagArray = page.optJSONArray("tags") ?: page.optJSONArray("trendingTags")
        val tags = buildList {
            if (tagArray != null) {
                for (i in 0 until tagArray.length()) {
                    if (size >= 12) break
                    val tag = tagArray.optJSONObject(i)?.optString("tag").orEmpty()
                    if (tag.isNotEmpty()) add(tag)
                }
            }
        }

        return HomeFeed(
            recommended = recommended,
            ranking = ranking,
            following = following,
            tags = tags,
        )
    }

    private fun parseThumbNovel(o: JSONObject): SearchItem {
        val thumb = o.optString("url")
        val tags = o.optJSONArray("tags")?.let(::stringArray) ?: o.optString("tags")
            .split(' ')
            .filter { it.isNotBlank() }
        return SearchItem(
            id = o.optString("id"),
            category = SearchCategory.NOVEL,
            title = o.optString("title"),
            // Novel covers are already master-size; don't un-crop them.
            thumbUrl = thumb,
            fullUrl = thumb,
            userId = o.optString("userId"),
            userName = o.optString("userName"),
            xRestrict = o.optInt("xRestrict", 0),
            width = 0,
            height = 0,
            pageCount = 0,
            textCount = o.optInt("textCount"),
            tags = tags,
            seriesTitle = o.optString("seriesTitle").takeIf { it.isNotEmpty() },
            description = plainSnippet(o.optString("description")),
            readingTime = o.optInt("readingTime"),
            aiType = o.optInt("aiType", 0),
            bookmarkCount = if (o.has("bookmarkCount")) o.optInt("bookmarkCount", -1) else -1,
            isBookmarked = !o.isNull("bookmarkData"),
            createDate = o.optString("createDate"),
        )
    }

    /**
     * Logged-out home: Pixiv hides the personalised page, so fall back to public
     * discovery feeds supplemented with curated Weekly/Daily ranking works.
     */
    suspend fun fallbackFeed(includePixivision: Boolean = false): HomeFeed = withContext(Dispatchers.IO) {
        val tags = listOf("オリジナル", "初音ミク", "風景", "女の子")
        val (artDisc, novelDisc, features) = coroutineScope {
            val a = async { runCatching { illustDiscovery(limit = 24) }.getOrDefault(emptyList()) }
            val n = async { runCatching { novelDiscovery(limit = 16) }.getOrDefault(emptyList()) }
            val p = if (includePixivision) {
                async { runCatching { pixivisionList() }.getOrDefault(emptyList()) }
            } else {
                null
            }
            Triple(a.await(), n.await(), p?.await().orEmpty())
        }
        val (rankingArt, weeklyArt) = coroutineScope {
            val daily = async { runCatching { rankingPage(page = 1, category = null) }.getOrDefault(emptyList()) }
            val weekly = async {
                runCatching { rankingPage(page = 1, category = null, mode = RankingMode.WEEKLY) }
                    .getOrDefault(emptyList())
            }
            daily.await() to weekly.await()
        }
        val artworks = LinkedHashMap<String, SearchItem>()
        artDisc.forEach { artworks.putIfAbsent(it.id, it) }
        if (artworks.size < 24) {
            weeklyArt.forEach { artworks.putIfAbsent(it.id, it) }
        }
        if (artworks.size < 16) {
            rankingArt.forEach { artworks.putIfAbsent(it.id, it) }
        }
        val extractedTags = extractTrendingTags(rankingArt.ifEmpty { weeklyArt }, limit = 12)
        HomeFeed(
            recommended = artworks.values.take(48),
            ranking = rankingArt,
            novelRecommended = novelDisc,
            pixivision = features,
            tags = extractedTags.ifEmpty { tags },
            isFallback = true,
        )
    }

    /** Refreshes ONLY the Recommend section without calling Ranking or Following APIs. */
    suspend fun refreshHomeRecommend(
        includePixivision: Boolean = true,
        paging: HomePaging = appApi.defaultPaging,
    ): RecommendRefreshResult? = withContext(Dispatchers.IO) {
        if (useAppApi()) {
            val hasWebCookie = !cookieProvider().isNullOrBlank()
            val useWebSource = homeRecommendSourceProvider() == HomeRecommendSource.WEB && hasWebCookie
            val includeR18 = includeWebR18InRecommendProvider() && hasWebCookie
            if (useWebSource) {
                val (appRes, webAllPair, r18Items) = coroutineScope {
                    val app = async { appApi.refreshHomeRecommend(includePixivision, paging) { pixivisionList() } }
                    val web = async { webAllTopFeed() }
                    val r18 = if (includeR18) async { webR18TopFeed() } else null
                    Triple(app.await(), web.await(), r18?.await().orEmpty())
                }
                if (appRes == null) return@withContext null
                if (webAllPair != null) {
                    val combined = if (r18Items.isNotEmpty()) {
                        interleaveR18Recommended(sfw = webAllPair.first, r18 = r18Items, stride = 2)
                    } else {
                        webAllPair.first
                    }
                    if (includeR18) {
                        logApi(
                            "refreshHomeRecommend r18 mix: source=WEB baseCount=${webAllPair.first.size} " +
                                "r18Count=${r18Items.size} webExpired=${_webR18SessionExpired.value}",
                        )
                    }
                    return@withContext appRes.copy(
                        recommended = combined.ifEmpty { appRes.recommended },
                        novelRecommended = webAllPair.second.ifEmpty { appRes.novelRecommended },
                    )
                }
                return@withContext appRes
            }
            if (includeR18) {
                val (appRes, r18Items) = coroutineScope {
                    val app = async { appApi.refreshHomeRecommend(includePixivision, paging) { pixivisionList() } }
                    val r18 = async { webR18TopFeed() }
                    app.await() to r18.await()
                }
                if (appRes == null) return@withContext null
                logApi(
                    "refreshHomeRecommend r18 mix: source=APP baseCount=${appRes.recommended.size} " +
                        "r18Count=${r18Items.size} webExpired=${_webR18SessionExpired.value}",
                )
                return@withContext if (r18Items.isNotEmpty()) {
                    appRes.copy(
                        recommended = interleaveR18Recommended(
                            sfw = appRes.recommended,
                            r18 = r18Items,
                            stride = 2,
                        ),
                    )
                } else {
                    appRes
                }
            }
            return@withContext appApi.refreshHomeRecommend(includePixivision, paging) { pixivisionList() }
        }
        val (illustPair, features) = coroutineScope {
            val illust = async {
                try {
                    homeFeedRaw()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IOException) {
                    throw PixivException(e.message ?: "network")
                }
            }
            val manga = async { runCatching { homeMangaRaw() }.getOrNull() }
            val novel = async { runCatching { homeNovelRaw() }.getOrNull() }
            val pixivision = if (includePixivision) {
                async { runCatching { pixivisionList() }.getOrDefault(emptyList()) }
            } else {
                null
            }
            listOf(illust.await(), manga.await(), novel.await()) to pixivision?.await().orEmpty()
        }
        val (code, body) = illustPair[0] ?: return@withContext null
        if (code == 400 || code == 401) return@withContext null
        if (code != 200) throw PixivException("HTTP $code", code)
        val illustFeed = parseHomePayload(body, novel = false) ?: return@withContext null
        val mangaFeed = illustPair[1]?.takeIf { it.first == 200 }?.let { (_, raw) ->
            runCatching { parseHomePayload(raw, novel = false) }.getOrNull()
        }
        val novelFeed = illustPair[2]?.takeIf { it.first == 200 }?.let { (_, raw) ->
            runCatching { parseHomePayload(raw, novel = true) }.getOrNull()
        }
        RecommendRefreshResult(
            recommended = interleaveRecommendedStreams(
                illusts = illustFeed.recommended,
                mangas = mangaFeed?.recommended.orEmpty().map { it.copy(category = SearchCategory.MANGA) },
            ),
            novelRecommended = novelFeed?.recommended.orEmpty(),
            pixivision = features,
        )
    }

    /** Logged-out fallback refresh for the Recommend section only (no ranking calls). */
    suspend fun fallbackRecommendRefresh(includePixivision: Boolean = true): RecommendRefreshResult =
        withContext(Dispatchers.IO) {
            val (artDisc, novelDisc, features) = coroutineScope {
                val a = async { runCatching { illustDiscovery(limit = 30) }.getOrDefault(emptyList()) }
                val n = async { runCatching { novelDiscovery(limit = 16) }.getOrDefault(emptyList()) }
                val p = if (includePixivision) {
                    async { runCatching { pixivisionList() }.getOrDefault(emptyList()) }
                } else {
                    null
                }
                Triple(a.await(), n.await(), p?.await().orEmpty())
            }
            RecommendRefreshResult(
                recommended = artDisc.distinctBy { it.category to it.id },
                novelRecommended = novelDisc.distinctBy { it.category to it.id },
                pixivision = features,
            )
        }

    /**
     * Loads the next page for the home waterfall (section: 0=recommend, 1=ranking,
     * 2=following; category: 0=all, 1=illust, 2=manga, 3=novel on section 0/2,
     * or ranking tab index on section 1).
     */
    suspend fun homeSectionMore(
        section: Int,
        category: Int,
        page: Int,
        rankingMode: RankingMode = RankingMode.DAILY,
        paging: HomePaging? = null,
        rankingDate: String? = null,
    ): List<SearchItem> = if (useAppApi()) {
        val hasWebCookie = !cookieProvider().isNullOrBlank()
        val useWebSource = section == 0 && homeRecommendSourceProvider() == HomeRecommendSource.WEB && hasWebCookie
        val includeR18 = section == 0 && category != 3 && includeWebR18InRecommendProvider() && hasWebCookie
        if (useWebSource) {
            val (webAll, r18Items) = coroutineScope {
                val web = async { webAllDiscovery(category) }
                val r18 = if (includeR18) async { webR18Discovery(category) } else null
                web.await() to r18?.await().orEmpty()
            }
            if (webAll != null) {
                if (includeR18 && r18Items.isNotEmpty()) {
                    interleaveR18Recommended(sfw = webAll, r18 = r18Items, stride = 2)
                } else {
                    webAll
                }
            } else {
                appApi.homeSectionMore(section, category, page, rankingMode, paging, rankingDate)
            }
        } else if (includeR18) {
            coroutineScope {
                val app = async { appApi.homeSectionMore(section, category, page, rankingMode, paging, rankingDate) }
                val r18 = async { webR18Discovery(category) }
                val appItems = app.await()
                val r18Items = r18.await()
                interleaveR18Recommended(sfw = appItems, r18 = r18Items, stride = 2)
            }
        } else {
            appApi.homeSectionMore(section, category, page, rankingMode, paging, rankingDate)
        }
    } else when (section) {
        1 -> when (category) {
            1 -> rankingPage(page = page, category = null, mode = RankingMode.WEEKLY, date = rankingDate)
            2 -> rankingPage(page = page, category = null, mode = RankingMode.MONTHLY, date = rankingDate)
            3 -> rankingPage(page = page, category = null, mode = RankingMode.ROOKIE, date = rankingDate)
            4 -> rankingPage(page = page, category = SearchCategory.ILLUST, mode = rankingMode, date = rankingDate)
            5 -> rankingPage(page = page, category = SearchCategory.MANGA, mode = rankingMode, date = rankingDate)
            else -> rankingPage(page = page, category = null, mode = rankingMode, date = rankingDate)
        }
        2 -> followLatestPage(novel = category == 3, page = page)
        else -> when (category) {
            3 -> novelDiscovery(limit = 24, failOnError = true)
            2 -> mangaDiscovery(limit = 24, failOnError = true)
            1 -> illustDiscovery(limit = 30, failOnError = true)
            else -> coroutineScope {
                val illusts = async { runCatching { illustDiscovery(limit = 24, failOnError = true) }.getOrNull() }
                val mangas = async { runCatching { mangaDiscovery(limit = 12, failOnError = true) }.getOrNull() }
                val a = illusts.await()
                val m = mangas.await()
                if (a == null && m == null) throw PixivException("network")
                interleaveRecommendedStreams(a.orEmpty(), m.orEmpty())
            }
        }
    }

    /** Fetches live popular search tags from public daily ranking items. */
    suspend fun trendingTags(limit: Int = 12, includeAdult: Boolean = false): List<String> =
        withContext(Dispatchers.IO) {
            if (useAppApi()) {
                return@withContext runCatching { appApi.trendingTags(limit, includeAdult) }.getOrDefault(emptyList())
            }
            val ranked = runCatching { rankingPage(page = 1, category = null, mode = RankingMode.DAILY) }
                .getOrDefault(emptyList())
            extractTrendingTags(ranked, limit = limit, includeAdult = includeAdult)
        }

    /**
     * Fetches recommended/trending tags paired with representative cover artwork thumbnails.
     * Uses Pixiv App API `/v1/trending-tags/illust` when authenticated, and falls back to
     * aggregating ranked illustrations for guest or legacy cookie sessions.
     */
    suspend fun trendingTagItems(limit: Int = 36, includeAdult: Boolean = false): List<TrendingTagItem> =
        withContext(Dispatchers.IO) {
            if (useAppApi()) return@withContext appApi.trendingTagItems(limit, includeAdult)
            val ranked = rankingPage(page = 1, category = SearchCategory.ILLUST, mode = RankingMode.DAILY)
            extractTrendingTagItems(ranked, limit = limit, includeAdult = includeAdult)
        }

    /** Refreshes the active OAuth2 session under the App API single-flight lock. */
    suspend fun refreshOAuthSession(refreshTokenOverride: String? = null): OAuthTokenResponse? =
        appApi.refreshOAuthSession(refreshTokenOverride)

    /** Fetches the latest Pixivision editorial features in the active app language. */
    suspend fun pixivisionList(): List<PixivisionSummary> = withContext(Dispatchers.IO) {
        val lang = pixivisionLang()
        val (code, html) = get(
            url = "https://www.pixivision.net/$lang/",
            accept = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            cookie = null,
            userAgent = DESKTOP_UA,
        )
        if (code != 200) return@withContext emptyList()
        PixivisionParser.parseList(html, lang)
    }

    /** Fetches a single Pixivision editorial article in the active app language. */
    suspend fun pixivisionDetail(id: String): PixivisionDetail? = withContext(Dispatchers.IO) {
        if (!isValidPathId(id)) return@withContext null
        val lang = pixivisionLang()
        val (code, html) = get(
            url = "https://www.pixivision.net/$lang/a/$id",
            accept = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            cookie = null,
            userAgent = DESKTOP_UA,
        )
        if (code != 200) throw PixivException("HTTP $code", code)
        PixivisionParser.parseDetail(id, html, lang)
    }

    private fun pixivisionLang(): String {
        val locale = java.util.Locale.getDefault()
        return when {
            locale.language.equals("en", ignoreCase = true) ||
                locale.language.equals("ar", ignoreCase = true) -> "en"
            locale.language.equals("ja", ignoreCase = true) -> "ja"
            locale.language.equals("zh", ignoreCase = true) &&
                (locale.country in listOf("HK", "TW", "MO") || locale.script == "Hant") -> "zh-tw"
            else -> "zh"
        }
    }

    /** Public/logged-in illustration discovery stream (`/ajax/illust/discovery`). */
    suspend fun illustDiscovery(limit: Int = 24, failOnError: Boolean = false): List<SearchItem> = withContext(Dispatchers.IO) {
        if (useAppApi()) return@withContext appApi.illustDiscovery(limit)
        val (code, body) = getJson("$baseUrl/ajax/illust/discovery?mode=all&limit=$limit&lang=zh")
        if (failOnError && code != 200) throw PixivException("HTTP $code", code)
        if (code != 200) return@withContext emptyList()
        val root = JSONObject(body)
        if (failOnError && (root.optBoolean("error") || root.optJSONObject("body")?.optJSONArray("illusts") == null)) {
            throw PixivException("network")
        }
        if (root.optBoolean("error")) return@withContext emptyList()
        val arr = root.optJSONObject("body")?.optJSONArray("illusts") ?: return@withContext emptyList()
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val item = parseThumbIllust(o)
                if (item.id.isNotEmpty()) add(item)
            }
        }
    }

    /** Public/logged-in manga discovery stream (`/ajax/manga/discovery`). */
    suspend fun mangaDiscovery(limit: Int = 20, failOnError: Boolean = false): List<SearchItem> = withContext(Dispatchers.IO) {
        if (useAppApi()) {
            return@withContext appApi.homeSectionMore(0, 2, 1, RankingMode.DAILY, HomePaging())
        }
        val (code, body) = getJson("$baseUrl/ajax/manga/discovery?mode=all&limit=$limit&lang=zh")
        if (failOnError && code != 200) throw PixivException("HTTP $code", code)
        if (code != 200) return@withContext emptyList()
        val root = JSONObject(body)
        if (failOnError && (root.optBoolean("error") || root.optJSONObject("body")?.optJSONArray("illusts") == null)) {
            throw PixivException("network")
        }
        if (root.optBoolean("error")) return@withContext emptyList()
        val arr = root.optJSONObject("body")?.optJSONArray("illusts") ?: return@withContext emptyList()
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val item = parseThumbIllust(o)
                if (item.id.isNotEmpty()) add(item.copy(category = SearchCategory.MANGA))
            }
        }
    }

    /** Public/logged-in novel discovery stream (`/ajax/novel/discovery`). */
    suspend fun novelDiscovery(limit: Int = 20, failOnError: Boolean = false): List<SearchItem> = withContext(Dispatchers.IO) {
        if (useAppApi()) return@withContext appApi.novelDiscovery(limit)
        val (code, body) = getJson("$baseUrl/ajax/novel/discovery?mode=all&limit=$limit&lang=zh")
        if (failOnError && code != 200) throw PixivException("HTTP $code", code)
        if (code != 200) return@withContext emptyList()
        val root = JSONObject(body)
        if (failOnError && (root.optBoolean("error") || root.optJSONObject("body")?.optJSONArray("novels") == null)) {
            throw PixivException("network")
        }
        if (root.optBoolean("error")) return@withContext emptyList()
        val arr = root.optJSONObject("body")?.optJSONArray("novels") ?: return@withContext emptyList()
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val item = parseThumbNovel(o)
                if (item.id.isNotEmpty()) add(item)
            }
        }
    }

    /** Paginated ranking via `/ranking.php?mode=...&p=...&format=json`. */
    suspend fun rankingPage(
        page: Int = 1,
        category: SearchCategory? = null,
        mode: RankingMode = RankingMode.DAILY,
        date: String? = null,
    ): List<SearchItem> = withContext(Dispatchers.IO) {
        val validDate = date?.trim()?.takeIf { RANKING_DATE_ISO_REGEX.matches(it) }
        if (useAppApi()) return@withContext appApi.rankingPage(page, category, mode, validDate)
        val content = when (category) {
            SearchCategory.ILLUST -> "&content=illust"
            SearchCategory.MANGA -> "&content=manga"
            else -> ""
        }
        val dateParam = validDate?.let { "&date=${it.replace("-", "")}" }.orEmpty()
        val (code, body) = getJson(
            url = "$baseUrl/ranking.php?mode=${mode.apiMode}$content&p=$page$dateParam&format=json",
            userAgent = DESKTOP_UA,
        )
        if (code == 404 && validDate != null) return@withContext emptyList()
        if (code != 200) throw PixivException("HTTP $code", code)
        val trimmed = body.trimStart()
        if (!trimmed.startsWith("{")) throw PixivException("HTTP $code: ${trimmed.take(220)}")
        val root = JSONObject(trimmed)
        if (root.has("error") && !root.isNull("error")) {
            val err = root.optString("error")
            if (err.isNotEmpty() && err != "false") throw PixivException(err)
        }
        val contents = root.optJSONArray("contents") ?: return@withContext emptyList()
        buildList {
            for (i in 0 until contents.length()) {
                val o = contents.optJSONObject(i) ?: continue
                val id = o.optString("illust_id")
                if (id.isEmpty()) continue
                val thumb = o.optString("url")
                val illustType = o.optString("illust_type").toIntOrNull() ?: 0
                val xRestrict = (o.optJSONObject("illust_content_type")?.optInt("sexual") ?: 0).let {
                    if (it == 0) o.optInt("x_restrict", 0) else it
                }
                add(
                    SearchItem(
                        id = id,
                        category = if (illustType == 1) SearchCategory.MANGA else SearchCategory.ILLUST,
                        title = o.optString("title"),
                        thumbUrl = thumb,
                        fullUrl = uncropThumb(thumb),
                        userId = o.optString("user_id"),
                        userName = o.optString("user_name"),
                        xRestrict = xRestrict,
                        width = o.optInt("width"),
                        height = o.optInt("height"),
                        pageCount = o.optString("illust_page_count").toIntOrNull() ?: 1,
                        textCount = 0,
                        tags = stringArray(o.optJSONArray("tags")),
                        seriesTitle = null,
                        aiType = o.optInt("aiType", o.optInt("ai_type", 0)),
                        viewCount = if (o.has("view_count")) o.optInt("view_count", -1) else -1,
                        isBookmarked = o.optBoolean("is_bookmarked", false),
                    ),
                )
            }
        }
    }

    /** Paginated following latest works (`/ajax/follow_latest/{illust|novel}`). */
    private suspend fun followLatestPage(novel: Boolean, page: Int): List<SearchItem> = withContext(Dispatchers.IO) {
        val kind = if (novel) "novel" else "illust"
        val (code, body) = getJson("$baseUrl/ajax/follow_latest/$kind?p=$page&mode=all&lang=zh")
        if (code != 200) return@withContext emptyList()
        val root = JSONObject(body)
        if (root.optBoolean("error")) return@withContext emptyList()
        val payload = root.optJSONObject("body") ?: return@withContext emptyList()
        val ids = payload.optJSONObject("page")?.optJSONArray("ids") ?: return@withContext emptyList()
        val thumbs = payload.optJSONObject("thumbnails")?.optJSONArray(kind) ?: return@withContext emptyList()
        val byId = HashMap<String, SearchItem>()
        for (i in 0 until thumbs.length()) {
            val o = thumbs.optJSONObject(i) ?: continue
            val item = if (novel) parseThumbNovel(o) else parseThumbIllust(o)
            if (item.id.isNotEmpty()) byId[item.id] = item
        }
        buildList {
            for (i in 0 until ids.length()) {
                val id = ids.opt(i)?.toString().orEmpty()
                byId[id]?.let(::add)
            }
        }
    }

    private fun parseThumbIllust(o: JSONObject): SearchItem {
        val thumb = o.optString("url")
        return SearchItem(
            id = o.optString("id"),
            category = if (o.optInt("illustType") == 1) SearchCategory.MANGA else SearchCategory.ILLUST,
            title = o.optString("title"),
            thumbUrl = thumb,
            fullUrl = uncropThumb(thumb),
            userId = o.optString("userId"),
            userName = o.optString("userName"),
            xRestrict = o.optInt("xRestrict", 0),
            width = o.optInt("width"),
            height = o.optInt("height"),
            pageCount = o.optInt("pageCount", 1),
            textCount = 0,
            tags = stringArray(o.optJSONArray("tags")),
            seriesTitle = null,
            aiType = o.optInt("aiType", 0),
            bookmarkCount = if (o.has("bookmarkCount")) o.optInt("bookmarkCount", -1) else -1,
            isBookmarked = !o.isNull("bookmarkData"),
            createDate = o.optString("createDate"),
        )
    }

    /** Returns the illustration, or `null` when Pixiv has no such id (HTTP 404). */
    suspend fun illust(id: String): IllustDetail? = withContext(Dispatchers.IO) {
        if (!isValidPathId(id)) return@withContext null
        if (useAppApi()) return@withContext appApi.illust(id)
        val lang = currentWebLang()
        val (code, body) = getJson("$baseUrl/ajax/illust/$id?lang=$lang")
        if (code == 404) return@withContext null
        if (code != 200) throw PixivException("HTTP $code", code)
        val json = JSONObject(body)
        if (json.optBoolean("error")) return@withContext null
        val payload = json.optJSONObject("body") ?: return@withContext null
        parseIllust(payload)
    }

    /** Lightweight single-request artwork preview for numeric ID direct-jump suggestions. */
    suspend fun illustPreview(id: String): SearchItem? = withContext(Dispatchers.IO) {
        if (!isValidPathId(id)) return@withContext null
        if (useAppApi()) return@withContext appApi.illustPreview(id)
        val lang = currentWebLang()
        val (code, body) = getJson("$baseUrl/ajax/illust/$id?lang=$lang")
        if (code == 404) return@withContext null
        if (code != 200) throw PixivException("HTTP $code", code)
        val json = JSONObject(body)
        if (json.optBoolean("error")) return@withContext null
        val payload = json.optJSONObject("body") ?: return@withContext null
        val d = parseIllust(payload)
        SearchItem(
            id = d.id,
            category = if (d.illustType == 1) SearchCategory.MANGA else SearchCategory.ILLUST,
            title = d.title,
            thumbUrl = d.thumbUrl.ifBlank { d.smallUrl.ifBlank { d.previewUrl } },
            fullUrl = d.originalUrl.ifBlank { d.previewUrl },
            userId = d.userId,
            userName = d.userName,
            xRestrict = d.xRestrict,
            width = d.width,
            height = d.height,
            pageCount = d.pageCount,
            textCount = 0,
            tags = d.tags,
            seriesTitle = d.series?.title,
            userAvatarUrl = d.userAvatarUrl,
            aiType = d.aiType,
        )
    }

    /** Lightweight single-request novel preview for numeric ID direct-jump suggestions. */
    suspend fun novelPreview(id: String): SearchItem? = withContext(Dispatchers.IO) {
        if (!isValidPathId(id)) return@withContext null
        if (useAppApi()) return@withContext appApi.novelPreview(id)
        val lang = currentWebLang()
        val (code, body) = getJson("$baseUrl/ajax/novel/$id?lang=$lang")
        if (code == 404) return@withContext null
        if (code != 200) throw PixivException("HTTP $code", code)
        val json = JSONObject(body)
        if (json.optBoolean("error")) return@withContext null
        val payload = json.optJSONObject("body") ?: return@withContext null
        val d = parseNovel(payload)
        SearchItem(
            id = d.id,
            category = SearchCategory.NOVEL,
            title = d.title,
            thumbUrl = d.coverUrl,
            fullUrl = d.coverUrl,
            userId = d.userId,
            userName = d.userName,
            xRestrict = d.xRestrict,
            width = 0,
            height = 0,
            pageCount = 1,
            textCount = d.characterCount,
            tags = d.tags,
            seriesTitle = d.series?.title,
            aiType = d.aiType,
        )
    }

    /** Per-page URLs: the ~1200px render plus the full-resolution original. */
    internal suspend fun ugoiraMetadata(id: String): UgoiraMetadata = withContext(Dispatchers.IO) {
        require(isValidPathId(id))
        if (useAppApi()) return@withContext appApi.ugoiraMetadata(id)
        val (code, body) = getJson("$baseUrl/ajax/illust/$id/ugoira_meta")
        if (code != 200) throw PixivException("HTTP $code")
        parseUgoiraMetadata(JSONObject(body).getJSONObject("body"))
    }

    suspend fun illustPages(id: String): List<IllustPage> = withContext(Dispatchers.IO) {
        if (!isValidPathId(id)) return@withContext emptyList()
        if (useAppApi()) return@withContext appApi.illustPages(id)
        val (code, body) = try {
            getJson("$baseUrl/ajax/illust/$id/pages")
        } catch (e: IOException) {
            return@withContext emptyList()
        }
        if (code != 200) return@withContext emptyList()
        val json = JSONObject(body)
        if (json.optBoolean("error")) return@withContext emptyList()
        parseIllustPagesJson(json)
    }

    internal fun parseIllustPagesJson(json: JSONObject): List<IllustPage> {
        // Handle App-API style payloads when present (`illust.meta_pages` / `meta_single_page`)
        // alongside standard Web Ajax `/ajax/illust/{id}/pages` arrays.
        val bodyArr = json.optJSONArray("body")
        if (bodyArr != null) {
            return buildList {
                for (i in 0 until bodyArr.length()) {
                    val page = bodyArr.optJSONObject(i) ?: continue
                    val urls = page.optJSONObject("urls")
                        ?: page.optJSONObject("image_urls")
                        ?: continue
                    val small = urls.optString("small")
                        .ifEmpty { urls.optString("medium") }
                        .ifEmpty { urls.optString("square_medium") }
                    val regular = urls.optString("regular")
                        .ifEmpty { urls.optString("large") }
                        .ifEmpty { urls.optString("original") }
                    val original = urls.optString("original").ifEmpty { regular }
                    if (regular.isEmpty() && original.isEmpty()) continue
                    add(
                        IllustPage(
                            regularUrl = regular.ifEmpty { original },
                            originalUrl = original,
                            width = page.optInt("width"),
                            height = page.optInt("height"),
                            smallUrl = small,
                        ),
                    )
                }
            }
        }
        val illustObj = json.optJSONObject("illust") ?: json
        return extractAppApiPages(illustObj)
    }

    private fun extractAppApiPages(illustObj: JSONObject): List<IllustPage> {
        val metaPages = illustObj.optJSONArray("meta_pages")
        if (metaPages != null && metaPages.length() > 0) {
            return buildList {
                for (i in 0 until metaPages.length()) {
                    val entry = metaPages.optJSONObject(i) ?: continue
                    val imageUrls = entry.optJSONObject("image_urls") ?: continue
                    val small = imageUrls.optString("medium")
                        .ifEmpty { imageUrls.optString("square_medium") }
                    val regular = imageUrls.optString("large")
                        .ifEmpty { imageUrls.optString("medium") }
                        .ifEmpty { imageUrls.optString("original") }
                    val original = imageUrls.optString("original").ifEmpty { regular }
                    if (regular.isEmpty() && original.isEmpty()) continue
                    add(
                        IllustPage(
                            regularUrl = regular.ifEmpty { original },
                            originalUrl = original,
                            width = entry.optInt("width", illustObj.optInt("width")),
                            height = entry.optInt("height", illustObj.optInt("height")),
                            smallUrl = small,
                        ),
                    )
                }
            }
        }
        val singleOrig = illustObj.optJSONObject("meta_single_page")
            ?.optString("original_image_url")
            .orEmpty()
        val imageUrls = illustObj.optJSONObject("image_urls") ?: return emptyList()
        val small = imageUrls.optString("medium").ifEmpty { imageUrls.optString("square_medium") }
        val regular = imageUrls.optString("large")
            .ifEmpty { small }
            .ifEmpty { singleOrig }
        val original = singleOrig.ifEmpty { imageUrls.optString("original") }.ifEmpty { regular }
        if (regular.isEmpty() && original.isEmpty()) return emptyList()
        return listOf(
            IllustPage(
                regularUrl = regular.ifEmpty { original },
                originalUrl = original,
                width = illustObj.optInt("width"),
                height = illustObj.optInt("height"),
                smallUrl = small,
            ),
        )
    }

    // ----------------------------------------------------------------- novel

    /** Returns the novel (body text included), or `null` when the id is unknown. */
    suspend fun novel(id: String): NovelDetail? = withContext(Dispatchers.IO) {
        if (!isValidPathId(id)) return@withContext null
        if (useAppApi()) return@withContext appApi.novel(id)
        val lang = currentWebLang()
        val (code, body) = getJson("$baseUrl/ajax/novel/$id?lang=$lang")
        if (code == 404) return@withContext null
        if (code != 200) throw PixivException("HTTP $code", code)
        val json = JSONObject(body)
        if (json.optBoolean("error")) return@withContext null
        val payload = json.optJSONObject("body") ?: return@withContext null
        parseNovel(payload)
    }

    private fun parseNovel(b: JSONObject): NovelDetail {
        val tagArray = b.optJSONObject("tags")?.optJSONArray("tags")
        val tags = buildList {
            if (tagArray != null) {
                for (i in 0 until tagArray.length()) {
                    val t = tagArray.optJSONObject(i)?.optString("tag").orEmpty()
                    if (t.isNotEmpty()) add(t)
                }
            }
        }
        val tagTranslations = parseWebTagTranslations(tagArray)
        // Images referenced from the body text as [uploadedimage:ID] and [pixivimage:ID(-PAGE)].
        val embedded = LinkedHashMap<String, NovelImage>()
        b.optJSONObject("textEmbeddedImages")?.let { images ->
            val keys = images.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val entry = images.optJSONObject(key) ?: continue
                val urls = entry.optJSONObject("urls") ?: continue
                // Inline rendering uses the ~480px variant: the 1200px file is
                // ~1 MB each, and a novel can carry dozens of them. The full-size
                // URL is kept for "view original" instead of being displayed.
                val preview = urls.optString("480mw")
                    .ifEmpty { urls.optString("240mw") }
                    .ifEmpty { urls.optString("1200x1200") }
                    .ifEmpty { urls.optString("original") }
                if (preview.isEmpty()) continue
                val full = urls.optString("1200x1200")
                    .ifEmpty { urls.optString("original") }
                    .ifEmpty { preview }
                embedded[key] = NovelImage(
                    imageId = entry.optString("novelImageId").ifEmpty { key },
                    displayUrl = preview,
                    originalUrl = full,
                )
            }
        }
        b.optJSONObject("illusts")?.let { illusts ->
            val keys = illusts.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (embedded.containsKey(key)) continue
                val entry = illusts.optJSONObject(key) ?: continue
                val urls = entry.optJSONObject("illust")?.optJSONObject("images")
                    ?: entry.optJSONObject("urls")
                    ?: continue
                val preview = urls.optString("medium")
                    .ifEmpty { urls.optString("small") }
                    .ifEmpty { urls.optString("regular") }
                    .ifEmpty { urls.optString("original") }
                if (preview.isEmpty()) continue
                val full = urls.optString("original")
                    .ifEmpty { urls.optString("regular") }
                    .ifEmpty { preview }
                embedded[key] = NovelImage(
                    imageId = key,
                    displayUrl = preview,
                    originalUrl = full,
                )
            }
        }
        return NovelDetail(
            id = b.optString("id"),
            title = b.optString("title"),
            userId = b.optString("userId"),
            userName = b.optString("userName"),
            coverUrl = b.optString("coverUrl"),
            description = b.optString("description"),
            content = b.optString("content"),
            embeddedImages = embedded,
            series = parseSeriesNav(b),
            tags = tags,
            xRestrict = b.optInt("xRestrict", 0),
            isLoginOnly = b.optBoolean("isLoginOnly"),
            characterCount = b.optInt("characterCount"),
            readingTime = b.optInt("readingTime"),
            bookmarkCount = b.optInt("bookmarkCount"),
            likeCount = b.optInt("likeCount"),
            viewCount = b.optInt("viewCount"),
            createDate = b.optString("createDate"),
            bookmarkId = b.optJSONObject("bookmarkData")?.optString("id")?.takeIf { it.isNotEmpty() },
            aiType = b.optInt("aiType", 0),
            language = b.optString("language"),
            isBookmarkPrivate = b.optJSONObject("bookmarkData")?.takeIf { it.has("private") }?.optBoolean("private"),
            tagTranslations = tagTranslations,
            commentsDisabled = b.isWebCommentOff() || b.isCommentAccessDisabled(),
            commentCount = b.optInt("commentCount", b.optInt("total_comments", -1)).takeIf { it >= 0 },
            officialTranslation = parseWorkOfficialTranslation(b),
        )
    }

    // -------------------------------------------------------------- comments

    /** Fetches the authoritative total comment count (including replies) from the detail endpoint. */
    suspend fun commentTotalCount(
        workId: String,
        novel: Boolean = false,
    ): Int? = withContext(Dispatchers.IO) {
        if (!isValidPathId(workId)) return@withContext null
        if (useAppApi()) return@withContext appApi.commentTotalCount(workId, novel)
        val path = if (novel) "$baseUrl/ajax/novel/$workId" else "$baseUrl/ajax/illust/$workId"
        val (code, body) = getJson(path)
        if (code != 200) return@withContext null
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return@withContext null
        if (json.optBoolean("error")) return@withContext null
        val payload = json.optJSONObject("body") ?: return@withContext null
        payload.optInt("commentCount", payload.optInt("total_comments", -1)).takeIf { it >= 0 }
    }

    /** Pass [parentCommentId] to load a thread instead of the work's main list. */
    suspend fun comments(
        workId: String,
        novel: Boolean = false,
        nextCursor: String? = null,
        parentCommentId: String? = null,
    ): CommentPage = withContext(Dispatchers.IO) {
        if (!useAppApi()) throw PixivException("Comments require login", 401)
        appApi.comments(workId, novel, nextCursor, parentCommentId)
    }

    private val commentAssetsCache = CommentAssetsCache(commentAssetsCacheFile, clockMillis = clockMillis)

    @Volatile
    private var cachedCommentEmojis: List<CommentEmoji>? = null

    @Volatile
    private var cachedCommentStamps: List<CommentStamp>? = null

    fun peekCachedCommentEmojis(): List<CommentEmoji>? =
        cachedCommentEmojis?.takeIf { it.isNotEmpty() }
            ?: commentAssetsCache.loadEmojis(allowStale = false)?.also { cachedCommentEmojis = it }

    fun peekCachedCommentStamps(): List<CommentStamp>? =
        cachedCommentStamps?.takeIf { it.isNotEmpty() }
            ?: commentAssetsCache.loadStamps(allowStale = false)?.also { cachedCommentStamps = it }

    fun clearCommentAssetsCache() {
        cachedCommentEmojis = null
        cachedCommentStamps = null
        commentAssetsCache.clear()
    }

    suspend fun commentStamps(): List<CommentStamp> = withContext(Dispatchers.IO) {
        if (!useAppApi()) throw PixivException("Comments require login", 401)
        peekCachedCommentStamps() ?: appApi.commentStamps().also { loaded ->
            if (loaded.isNotEmpty()) {
                cachedCommentStamps = loaded
                commentAssetsCache.saveStamps(loaded)
            }
        }
    }

    suspend fun commentEmojis(): List<CommentEmoji> = withContext(Dispatchers.IO) {
        if (!useAppApi()) throw PixivException("Comments require login", 401)
        peekCachedCommentEmojis() ?: appApi.commentEmojis().also { loaded ->
            if (loaded.isNotEmpty()) {
                cachedCommentEmojis = loaded
                commentAssetsCache.saveEmojis(loaded)
            }
        }
    }

    suspend fun addComment(
        workId: String,
        text: String,
        novel: Boolean = false,
        parentCommentId: String? = null,
        expectedUserId: String? = null,
        stampId: Int? = null,
    ): CommentWriteResult = withContext(Dispatchers.IO) {
        if (!useAppApi()) return@withContext CommentWriteResult.Failure(401, "login required")
        appApi.addComment(workId, novel, text, parentCommentId, expectedUserId, stampId)
    }

    suspend fun deleteComment(
        workId: String,
        commentId: String,
        novel: Boolean = false,
        expectedUserId: String? = null,
    ): CommentWriteResult = withContext(Dispatchers.IO) {
        if (!useAppApi()) return@withContext CommentWriteResult.Failure(401, "login required")
        appApi.deleteComment(workId, novel, commentId, expectedUserId)
    }

    // ------------------------------------------------------------- bookmarks

    /**
     * One page of a user's bookmarks — artworks **and** novels merged.
     *
     * Pixiv keeps these in two endpoints, `/illusts/bookmarks` and
     * `/novels/bookmarks`. Querying only the first is why novel bookmarks were
     * invisible.
     *
     * Both answer **HTTP 400** (not 401/403) without a session, byte-identical
     * to the `following` endpoint, so an empty list normally means "not signed
     * in" — the UI asks for a login rather than reporting a failure.
     */
    suspend fun bookmarks(
        userId: String,
        limit: Int = 24,
        offset: Int = 0,
        privateOnly: Boolean = false,
    ): List<BookmarkItem> = withContext(Dispatchers.IO) {
        if (!isValidPathId(userId)) return@withContext emptyList()
        if (useAppApi()) return@withContext appApi.bookmarks(userId, offset, privateOnly)
        val rest = if (privateOnly) "hide" else "show"
        val artworks = bookmarkPage("$baseUrl/ajax/user/$userId/illusts/bookmarks", limit, offset, rest) { w ->
            val thumb = w.optString("url").ifEmpty { w.optString("thumbnailUrl") }
            val xRestrict = w.optInt("xRestrict", 0)
            BookmarkItem(
                id = w.optString("id"),
                kind = HistoryEntry.KIND_ILLUST,
                title = w.optString("title"),
                thumbUrl = thumb,
                userName = w.optString("userName"),
                pageCount = w.optInt("pageCount", 1),
                textCount = 0,
                isAdult = xRestrict > 0,
                illustType = w.optInt("illustType", 0),
                userId = w.optString("userId"),
                width = w.optInt("width", 0),
                height = w.optInt("height", 0),
                fullUrl = if (thumb.isNotEmpty()) uncropThumb(thumb) else "",
                xRestrict = xRestrict,
                tags = parseBookmarkTags(w.optJSONArray("tags")),
                bookmarkId = w.optJSONObject("bookmarkData")?.optString("id").orEmpty(),
                aiType = w.optInt("aiType", 0),
            )
        }
        val novels = bookmarkPage("$baseUrl/ajax/user/$userId/novels/bookmarks", limit, offset, rest) { w ->
            val thumb = w.optString("url").ifEmpty { w.optString("thumbnailUrl") }
            val xRestrict = w.optInt("xRestrict", 0)
            BookmarkItem(
                id = w.optString("id"),
                kind = HistoryEntry.KIND_NOVEL,
                title = w.optString("title"),
                thumbUrl = thumb,
                userName = w.optString("userName"),
                pageCount = 1,
                textCount = w.optInt("textCount"),
                isAdult = xRestrict > 0,
                illustType = -1,
                userId = w.optString("userId"),
                fullUrl = thumb,
                xRestrict = xRestrict,
                tags = parseBookmarkTags(w.optJSONArray("tags")),
                bookmarkId = w.optJSONObject("bookmarkData")?.optString("id").orEmpty(),
                aiType = w.optInt("aiType", 0),
            )
        }
        artworks + novels
    }

    @Volatile
    private var cachedCsrfEntry: Pair<String?, String>? = null

    fun clearCsrfCache() {
        cachedCsrfEntry = null
        appApi.clearSessionCaches()
    }

    /** Clears App API pagination cursors and overflow caches when switching accounts. */
    fun clearPaginationCaches() {
        appApi.clearSessionCaches()
    }

    private fun currentCookieKey(): String? =
        cookieProvider()?.let(::normalizeCookieHeader)?.takeIf { it.isNotEmpty() }

    private fun logApi(msg: String) {
        if (!debugLogging) return
        runCatching { android.util.Log.d("HikariApi", msg) }
    }

    private suspend fun csrfToken(forceRefresh: Boolean = false): String? = withContext(Dispatchers.IO) {
        val cookieKey = currentCookieKey()
        if (!forceRefresh) {
            cachedCsrfEntry?.let { (cachedKey, token) ->
                if (cachedKey == cookieKey) return@withContext token
            }
        }
        val candidates = listOf(
            "$baseUrl/",
            "$baseUrl/users/11",
        )
        for (pageUrl in candidates) {
            val (code, html) = getText(pageUrl)
            if (code != 200) {
                logApi("csrf fetch $pageUrl -> HTTP $code")
                continue
            }
            val token = extractCsrfToken(html)
            if (!token.isNullOrEmpty()) {
                cachedCsrfEntry = cookieKey to token
                return@withContext token
            }
        }
        logApi("csrf token unavailable")
        null
    }

    private fun extractCsrfToken(html: String): String? {
        val globalMeta = Regex("""id="meta-global-data"[^>]*content="([^"]+)"""")
            .find(html)
            ?.groupValues
            ?.getOrNull(1)
            ?.replace("&quot;", "\"")
        if (!globalMeta.isNullOrEmpty()) {
            Regex(""""token"\s*:\s*"([0-9a-fA-F]{32,})"""")
                .find(globalMeta)
                ?.groupValues
                ?.getOrNull(1)
                ?.takeIf { it.isNotEmpty() }
                ?.let { return it }
        }
        val normalized = html
            .replace("\\\"", "\"")
            .replace("&quot;", "\"")
        val patterns = listOf(
            Regex("""pixiv\.context\.token\s*=\s*"([0-9a-fA-F]{32,})""""),
            Regex("""name="tt"\s+value="([0-9a-fA-F]{32,})""""),
            Regex("""value="([0-9a-fA-F]{32,})"\s+name="tt""""),
            Regex(""""(?:token|csrfToken|csrf_token)"\s*:\s*"([0-9a-fA-F]{32,})""""),
        )
        for (pattern in patterns) {
            val match = pattern.find(normalized)?.groupValues?.getOrNull(1)
            if (!match.isNullOrEmpty()) return match
        }
        return null
    }

    /**
     * Bookmarks an illustration/manga or novel on Pixiv (`restrict = 0` public, `1` private).
     * @return the created Pixiv bookmark id, or `null` if the request failed.
     */
    suspend fun addBookmark(
        id: String,
        novel: Boolean = false,
        privateOnly: Boolean = false,
    ): String? = withContext(Dispatchers.IO) {
        if (!isValidPathId(id)) return@withContext null
        if (!novel) synchronized(bookmarkCounts) { bookmarkCounts.remove(id) }
        if (useAppApi()) {
            return@withContext appApi.addBookmark(
                id = id,
                novel = novel,
                restrict = if (privateOnly) "private" else "public",
            )
        }
        val url = if (novel) {
            "$baseUrl/ajax/novels/bookmarks/add"
        } else {
            "$baseUrl/ajax/illusts/bookmarks/add"
        }
        val referer = if (novel) "$baseUrl/novel/show.php?id=$id" else "$baseUrl/artworks/$id"
        val payload = JSONObject().apply {
            val numericId = id.toLongOrNull()
            if (numericId != null) {
                put(if (novel) "novel_id" else "illust_id", numericId)
            } else {
                put(if (novel) "novel_id" else "illust_id", id)
            }
            put("restrict", if (privateOnly) 1 else 0)
            put("comment", "")
            put("tags", JSONArray())
        }.toString()
        val (code, body) = postWithCsrf(url, referer = referer) {
            payload.toRequestBody("application/json; charset=utf-8".toMediaType())
        }
        logApi("addBookmark(novel=$novel) -> HTTP $code")
        if (code == 429) throw PixivException("HTTP 429", 429)
        if (code !in 200..299) return@withContext null
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return@withContext null
        if (json.optBoolean("error")) return@withContext null
        val b = json.opt("body")
        if (b is JSONObject) {
            b.optString("last_bookmark_id").ifEmpty { id }
        } else if (b is String) {
            b.ifEmpty { id }
        } else {
            id
        }
    }

    /**
     * Removes an illustration/manga or novel bookmark from Pixiv.
     * If [bookmarkId] is `null`, fetches the work detail first to resolve it.
     */
    suspend fun removeBookmark(
        id: String,
        bookmarkId: String? = null,
        novel: Boolean = false,
    ): Boolean = withContext(Dispatchers.IO) {
        if (!isValidPathId(id)) return@withContext false
        if (!novel) synchronized(bookmarkCounts) { bookmarkCounts.remove(id) }
        if (useAppApi()) return@withContext appApi.removeBookmark(id, novel)
        val resolvedId = bookmarkId?.takeIf { it.isNotEmpty() } ?: run {
            if (novel) novel(id)?.bookmarkId else illust(id)?.bookmarkId
        } ?: return@withContext true
        val url = if (novel) {
            "$baseUrl/ajax/novels/bookmarks/delete"
        } else {
            "$baseUrl/ajax/illusts/bookmarks/delete"
        }
        val referer = if (novel) "$baseUrl/novel/show.php?id=$id" else "$baseUrl/artworks/$id"
        val (code, body) = postWithCsrf(url, referer = referer) {
            FormBody.Builder().apply {
                if (novel) {
                    add("del", "1")
                    add("book_id", resolvedId)
                } else {
                    add("bookmark_id", resolvedId)
                }
            }.build()
        }
        logApi("removeBookmark(novel=$novel) -> HTTP $code")
        if (code == 429) throw PixivException("HTTP 429", 429)
        if (code == 404) return@withContext true
        if (code !in 200..299) return@withContext false
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return@withContext false
        !json.optBoolean("error", true)
    }

    /**
     * Switches an existing bookmark's privacy between public and private via
     * `/ajax/{illusts|novels}/bookmarks/edit_restrict`.
     */
    suspend fun setBookmarkVisibility(
        id: String,
        novel: Boolean = false,
        bookmarkId: String? = null,
        makePrivate: Boolean,
        userId: String? = null,
    ): Boolean = withContext(Dispatchers.IO) {
        if (!isValidPathId(id)) return@withContext false
        if (useAppApi()) return@withContext appApi.setBookmarkVisibility(id, novel, makePrivate)
        if (userId != null && !isValidPathId(userId)) return@withContext false
        val resolvedId = bookmarkId?.takeIf { it.isNotEmpty() } ?: run {
            if (novel) novel(id)?.bookmarkId else illust(id)?.bookmarkId
        } ?: return@withContext false
        val url = if (novel) {
            "$baseUrl/ajax/novels/bookmarks/edit_restrict"
        } else {
            "$baseUrl/ajax/illusts/bookmarks/edit_restrict"
        }
        val referer = if (!userId.isNullOrEmpty()) {
            val section = if (novel) "novels" else "artworks"
            "$baseUrl/users/$userId/bookmarks/$section"
        } else {
            if (novel) "$baseUrl/novel/show.php?id=$id" else "$baseUrl/artworks/$id"
        }
        val payload = JSONObject().apply {
            put("bookmarkIds", JSONArray().put(resolvedId))
            put("bookmarkRestrict", if (makePrivate) "private" else "public")
        }.toString()
        val (code, body) = postWithCsrf(url, referer = referer) {
            payload.toRequestBody("application/json; charset=utf-8".toMediaType())
        }
        logApi("setBookmarkVisibility(novel=$novel, private=$makePrivate) -> HTTP $code")
        if (code == 429) throw PixivException("HTTP 429", 429)
        if (code !in 200..299) return@withContext false
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return@withContext false
        !json.optBoolean("error", true)
    }

    private suspend fun postWithCsrf(
        url: String,
        referer: String = REFERER,
        bodyFactory: (token: String) -> RequestBody,
    ): Pair<Int, String> {
        var token = csrfToken() ?: return -1 to ""
        repeat(2) { attempt ->
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("Origin", baseUrl)
                .header("Referer", referer)
                .header("X-Requested-With", "XMLHttpRequest")
                .header("X-Csrf-Token", token)
                .post(bodyFactory(token))
                .build()
            val (code, respBody) = client.newCall(request).awaitResponseText()
            if ((code == 400 || code == 403) && attempt == 0) {
                logApi("postWithCsrf $url -> HTTP $code, refreshing CSRF token")
                token = csrfToken(forceRefresh = true) ?: return code to respBody
            } else {
                return code to respBody
            }
        }
        return -1 to ""
    }

    /** Follows a Pixiv author publicly or privately via `/touch/ajax_api/ajax_api.php`. */
    suspend fun followUser(userId: String, privateOnly: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        if (!isValidPathId(userId)) return@withContext false
        if (useAppApi()) return@withContext appApi.followUser(userId, privateOnly = privateOnly)
        val (code, body) = postWithCsrf(
            url = "$baseUrl/touch/ajax_api/ajax_api.php",
            referer = "$baseUrl/users/$userId",
        ) {
            MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("mode", "add_bookmark_user")
                .addFormDataPart("user_id", userId)
                .addFormDataPart("restrict", if (privateOnly) "1" else "0")
                .build()
        }
        logApi("followUser(privateOnly=$privateOnly) -> HTTP $code")
        if (code == 429) throw PixivException("HTTP 429", 429)
        if (code !in 200..299) return@withContext false
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return@withContext false
        json.optBoolean("isSucceed", false)
    }

    /** Switches an already-followed author between public and private ("悄悄关注") visibility. */
    suspend fun setFollowVisibility(userId: String, makePrivate: Boolean): Boolean =
        followUser(userId, privateOnly = makePrivate)

    /** Unfollows a Pixiv author via `/touch/ajax_api/ajax_api.php`. */
    suspend fun unfollowUser(userId: String): Boolean = withContext(Dispatchers.IO) {
        if (!isValidPathId(userId)) return@withContext false
        if (useAppApi()) return@withContext appApi.unfollowUser(userId)
        val (code, body) = postWithCsrf(
            url = "$baseUrl/touch/ajax_api/ajax_api.php",
            referer = "$baseUrl/users/$userId",
        ) {
            MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("mode", "delete_bookmark_user")
                .addFormDataPart("user_id", userId)
                .build()
        }
        logApi("unfollowUser -> HTTP $code")
        if (code == 429) throw PixivException("HTTP 429", 429)
        if (code == 404) return@withContext true
        if (code !in 200..299) return@withContext false
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return@withContext false
        json.optBoolean("isSucceed", false)
    }

    private suspend fun bookmarkPage(
        base: String,
        limit: Int,
        offset: Int,
        rest: String,
        map: (JSONObject) -> BookmarkItem,
    ): List<BookmarkItem> {
        val (code, body) = getJson("$base?tag=&offset=$offset&limit=$limit&rest=$rest&lang=ja")
        if (code == 429) throw PixivException("HTTP 429", 429)
        if (code != 200) return emptyList()
        val json = JSONObject(body)
        if (json.optBoolean("error")) return emptyList()
        val works = json.optJSONObject("body")?.optJSONArray("works") ?: return emptyList()
        return buildList {
            for (i in 0 until works.length()) {
                val work = works.optJSONObject(i) ?: continue
                val item = map(work)
                if (item.id.isNotEmpty()) add(item)
            }
        }
    }

    /**
     * Returns an author's public bookmark count (`illusts` + `novels`), or
     * `null` when unavailable (e.g. not signed in, where Pixiv returns HTTP 400).
     */
    suspend fun userBookmarksTotal(id: String): Int? = withContext(Dispatchers.IO) {
        if (!isValidPathId(id)) return@withContext null
        if (useAppApi()) return@withContext appApi.userBookmarksTotal(id)
        coroutineScope {
            val illustDeferred = async {
                bookmarkTotal("$baseUrl/ajax/user/$id/illusts/bookmarks")
            }
            val novelDeferred = async {
                bookmarkTotal("$baseUrl/ajax/user/$id/novels/bookmarks")
            }
            val illustTotal = illustDeferred.await()
            val novelTotal = novelDeferred.await()
            when {
                illustTotal != null && novelTotal != null -> illustTotal + novelTotal
                illustTotal != null -> illustTotal
                novelTotal != null -> novelTotal
                else -> null
            }
        }
    }

    private suspend fun bookmarkTotal(base: String): Int? {
        val (code, body) = getJson("$base?tag=&offset=0&limit=1&rest=show&lang=zh")
        if (code != 200) return null
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return null
        if (json.optBoolean("error")) return null
        val total = json.optJSONObject("body")?.optInt("total", -1) ?: -1
        return total.takeIf { it >= 0 }
    }

    private fun parseBookmarkTags(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                array.optString(i).takeIf { it.isNotEmpty() }?.let(::add)
            }
        }
    }

    // ------------------------------------------------------------------ user

    /** Returns the author profile, or `null` when Pixiv has no such user (HTTP 404). */
    suspend fun user(id: String): UserProfile? = withContext(Dispatchers.IO) {
        if (!isValidPathId(id)) return@withContext null
        if (!useAppApi()) return@withContext fetchWebUser(id)
        coroutineScope {
            val appDeferred = async { appApi.user(id) }
            val webDeferred = async { runCatching { fetchWebUser(id) }.getOrNull() }
            val appProfile = appDeferred.await()
            val webProfile = webDeferred.await()
            when {
                appProfile != null && webProfile != null -> mergeUserProfile(appProfile, webProfile)
                appProfile != null -> appProfile
                else -> webProfile
            }
        }
    }

    private suspend fun fetchWebUser(id: String): UserProfile? {
        val (code, body) = getJson("$baseUrl/ajax/user/$id?full=1")
        if (code == 404) return null
        if (code != 200) throw PixivException("HTTP $code", code)
        val json = JSONObject(body)
        if (json.optBoolean("error")) return null
        val b = json.optJSONObject("body") ?: return null
        val name = b.optString("name")
        if (name.isEmpty() && b.optString("userId").isEmpty()) return null
        return UserProfile(
            id = b.optString("userId", id),
            name = name,
            avatarUrl = b.optString("imageBig").ifEmpty { b.optString("image") },
            backgroundUrl = b.optJSONObject("background")?.optString("url").orEmpty(),
            comment = b.optString("comment").takeIf { it != "null" }.orEmpty(),
            following = b.optInt("following"),
            mypixivCount = b.optInt("mypixivCount"),
            premium = b.optBoolean("premium"),
            webpage = b.optString("webpage").takeIf { it.isNotEmpty() && it != "null" },
            isFollowed = b.optBoolean("isFollowed", false),
            socialLinks = extractWebSocialLinks(b.optJSONObject("social")),
        )
    }

    private fun extractWebSocialLinks(social: JSONObject?): List<String> {
        if (social == null) return emptyList()
        return buildList {
            val keys = social.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val obj = social.optJSONObject(key)
                val url = obj?.optString("url") ?: social.optString(key)
                if (url.isNotEmpty() && url != "null") add(url)
            }
        }
    }

    private fun mergeUserProfile(primary: UserProfile, web: UserProfile): UserProfile {
        val mergedComment = when {
            web.comment.isNotBlank() && web.comment.length >= primary.comment.length -> web.comment
            else -> primary.comment
        }
        return primary.copy(
            backgroundUrl = primary.backgroundUrl.ifEmpty { web.backgroundUrl },
            comment = mergedComment,
            webpage = primary.webpage ?: web.webpage,
            socialLinks = (primary.socialLinks + web.socialLinks).distinct(),
        )
    }

    /** Newest-first ids of a user's illustrations (`body.illusts`). */
    suspend fun userIllustIds(id: String): List<String> =
        profileIds(id, listOf("illusts"))

    /** Newest-first ids of a user's manga works (`body.manga`). */
    suspend fun userMangaIds(id: String): List<String> =
        profileIds(id, listOf("manga"))

    /**
     * Newest-first ids of a user's works. `/profile/all` only returns ids, so the
     * caller decides how many to hydrate into full [IllustDetail]s.
     */
    suspend fun userWorkIds(id: String): List<String> =
        profileIds(id, listOf("illusts", "manga"))

    /** Total published artwork + manga count for [id]. */
    suspend fun userWorkCount(id: String): Int =
        if (useAppApi()) appApi.userWorkCount(id) else userWorkIds(id).size

    /** Newest-first novel ids; hydrated through `/profile/novels` in one call. */
    suspend fun userNovelIds(id: String): List<String> =
        profileIds(id, listOf("novels"))

    /** Fetches a user's public following list (`/ajax/user/{id}/following`). */
    /** Fetches a user's public or private ("悄悄关注") following list. */
    suspend fun userFollowing(
        id: String,
        offset: Int = 0,
        limit: Int = 24,
        privateOnly: Boolean = false,
    ): List<UserSearchItem> {
        if (!isValidPathId(id)) return emptyList()
        if (useAppApi()) return appApi.userFollowing(id, offset, privateOnly = privateOnly)
        val rest = if (privateOnly) "hide" else "show"
        return userRelationList("$baseUrl/ajax/user/$id/following?offset=$offset&limit=$limit&rest=$rest&lang=zh")
    }

    /** Fetches a user's followers list (`/v1/user/follower` or `/ajax/user/{id}/followers`). */
    suspend fun userFollowers(id: String, offset: Int = 0, limit: Int = 24): List<UserSearchItem> {
        if (!isValidPathId(id)) return emptyList()
        if (useAppApi()) return appApi.userFollowers(id, offset)
        return userRelationList("$baseUrl/ajax/user/$id/followers?offset=$offset&limit=$limit&lang=zh")
    }

    /** Fetches the latest works posted by followed creators for background update checks. */
    suspend fun followingLatestWorks(): List<SearchItem> {
        if (useAppApi()) return appApi.followingLatestWorks()
        val feed = homeFeed(includePixivision = false, paging = HomePaging()) ?: return emptyList()
        return (feed.following + feed.novelFollowing)
            .sortedByDescending { it.id.toLongOrNull() ?: 0L }
    }

    /** Fetches latest episode snapshots for series on the user's manga/novel watchlist. */
    suspend fun watchedSeriesUpdates(): List<WatchedSeriesUpdate> = withContext(Dispatchers.IO) {
        if (useAppApi()) return@withContext appApi.watchedSeriesUpdates()
        val (mangaPair, novelPair) = coroutineScope {
            val manga = async { runCatching { getJson("$baseUrl/ajax/watch_list/manga?p=1&new=1&lang=zh") }.getOrNull() }
            val novel = async { runCatching { getJson("$baseUrl/ajax/watch_list/novel?p=1&new=1&lang=zh") }.getOrNull() }
            manga.await() to novel.await()
        }
        val mangaUpdates = mangaPair?.takeIf { it.first == 200 }?.let { (_, raw) ->
            runCatching { parseAjaxWatchlist(raw, kind = "manga") }.getOrDefault(emptyList())
        }.orEmpty()
        val novelUpdates = novelPair?.takeIf { it.first == 200 }?.let { (_, raw) ->
            runCatching { parseAjaxWatchlist(raw, kind = "novel") }.getOrDefault(emptyList())
        }.orEmpty()
        (mangaUpdates + novelUpdates).sortedByDescending {
            it.latestWorkId.toLongOrNull() ?: it.seriesId.toLongOrNull() ?: 0L
        }
    }

    private fun parseAjaxWatchlist(raw: String, kind: String): List<WatchedSeriesUpdate> {
        val root = JSONObject(raw)
        if (root.optBoolean("error")) return emptyList()
        val body = root.optJSONObject("body") ?: return emptyList()
        val seriesArr = body.optJSONObject("page")?.optJSONArray("series")
            ?: body.optJSONArray("series")
            ?: return emptyList()
        val thumbKey = if (kind == "novel") "novel" else "illust"
        val thumbArr = body.optJSONObject("thumbnails")?.optJSONArray(thumbKey)
        val worksById = HashMap<String, JSONObject>()
        if (thumbArr != null) {
            for (i in 0 until thumbArr.length()) {
                val w = thumbArr.optJSONObject(i) ?: continue
                val wid = w.optString("id")
                if (wid.isNotEmpty()) worksById[wid] = w
            }
        }
        return buildList {
            for (i in 0 until seriesArr.length()) {
                val s = seriesArr.optJSONObject(i) ?: continue
                val seriesId = s.optString("id")
                if (seriesId.isEmpty()) continue
                val latestId = s.optString("latestContentId").ifEmpty { s.optString("latestWorkId") }
                val latestWork = worksById[latestId]
                val count = s.optInt("publishedContentCount", s.optInt("total", 0))
                if (latestId.isEmpty() && count <= 0) continue
                val coverUrls = s.optJSONObject("cover")?.optJSONObject("urls")
                val coverUrl = s.optString("coverImage").cleanSeriesUrl()
                    .ifEmpty { coverUrls?.optString("medium").cleanSeriesUrl() }
                    .ifEmpty { coverUrls?.optString("original").cleanSeriesUrl() }
                    .ifEmpty { coverUrls?.optString("480mw").cleanSeriesUrl() }
                    .ifEmpty { coverUrls?.optString("240mw").cleanSeriesUrl() }
                    .ifEmpty { s.optJSONObject("cover")?.optString("url").cleanSeriesUrl() }
                    .ifEmpty { latestWork?.optString("url").cleanSeriesUrl() }
                add(
                    WatchedSeriesUpdate(
                        seriesId = seriesId,
                        seriesTitle = s.optString("title"),
                        kind = kind,
                        authorId = s.optString("userId").ifEmpty { latestWork?.optString("userId").orEmpty() },
                        authorName = s.optString("userName").ifEmpty { latestWork?.optString("userName").orEmpty() },
                        latestWorkId = latestId,
                        latestWorkTitle = latestWork?.optString("title").orEmpty(),
                        coverUrl = coverUrl,
                        episodeCount = count,
                        xRestrict = s.optInt("xRestrict", latestWork?.optInt("xRestrict", 0) ?: 0),
                        aiType = latestWork?.optInt("aiType", 0) ?: 0,
                    ),
                )
            }
        }
    }

    /** Fetches a user's MyPixiv (好P友) list (`/ajax/user/{id}/mypixiv`). */
    suspend fun userMyPixiv(id: String, offset: Int = 0, limit: Int = 24): List<UserSearchItem> {
        if (!isValidPathId(id)) return emptyList()
        if (useAppApi()) return appApi.userMyPixiv(id, offset)
        return userRelationList("$baseUrl/ajax/user/$id/mypixiv?offset=$offset&limit=$limit&lang=zh")
    }

    private suspend fun userRelationList(url: String): List<UserSearchItem> = withContext(Dispatchers.IO) {
        val (code, body) = getJson(url)
        if (code != 200) throw PixivException("HTTP $code")
        val root = JSONObject(body)
        if (root.optBoolean("error")) return@withContext emptyList()
        val users = root.optJSONObject("body")?.optJSONArray("users") ?: return@withContext emptyList()
        buildList {
            for (i in 0 until users.length()) {
                val u = users.optJSONObject(i) ?: continue
                val uid = u.optString("userId").ifEmpty { u.optString("user_id") }
                if (uid.isEmpty()) continue
                val worksArr = u.optJSONArray("recentWorks") ?: u.optJSONArray("illusts")
                val previews = buildList {
                    if (worksArr != null) {
                        for (j in 0 until minOf(worksArr.length(), 3)) {
                            val w = worksArr.optJSONObject(j) ?: continue
                            val item = parseThumbIllust(w)
                            if (item.id.isNotEmpty()) add(item)
                        }
                    }
                }
                add(
                    UserSearchItem(
                        userId = uid,
                        userName = u.optString("userName").ifEmpty { u.optString("user_name") },
                        avatarUrl = u.optString("profileImageUrl").ifEmpty { u.optString("profile_image_url") },
                        comment = u.optString("userComment"),
                        recentWorks = previews,
                    ),
                )
            }
        }
    }

    private suspend fun profileIds(id: String, keys: List<String>): List<String> = withContext(Dispatchers.IO) {
        if (!isValidPathId(id)) return@withContext emptyList()
        val (code, body) = getJson("$baseUrl/ajax/user/$id/profile/all")
        if (code == 404) return@withContext emptyList()
        if (code != 200) throw PixivException("HTTP $code", code)
        val json = JSONObject(body)
        if (json.optBoolean("error")) return@withContext emptyList()
        val b = json.optJSONObject("body") ?: return@withContext emptyList()
        val ids = LinkedHashSet<String>()
        for (key in keys) {
            val obj = b.optJSONObject(key) ?: continue
            val it = obj.keys()
            while (it.hasNext()) ids.add(it.next())
        }
        ids.sortedByDescending { it.toLongOrNull() ?: 0L }
    }

    /** Hydrates up to [limit] of the user's newest works, newest first. */
    suspend fun userWorks(id: String, limit: Int = 9): List<IllustDetail> =
        userWorksPage(id = id, offset = 0, limit = limit)

    /** Hydrates a page of the user's artworks starting at [offset]. */
    suspend fun userWorksPage(id: String, offset: Int, limit: Int = 18): List<IllustDetail> =
        withContext(Dispatchers.IO) {
            if (useAppApi()) return@withContext appApi.userWorksPage(id, offset, limit)
            val ids = userWorkIds(id).drop(offset).take(limit)
            if (ids.isEmpty()) return@withContext emptyList()
            val gate = Semaphore(4)
            coroutineScope {
                ids.map { workId ->
                    async {
                        gate.withPermit {
                            try {
                                illust(workId)
                            } catch (e: CancellationException) {
                                // Never swallow cancellation: a newer keystroke
                                // relies on this coroutine actually stopping.
                                throw e
                            } catch (e: Exception) {
                                null
                            }
                        }
                    }
                }.awaitAll().filterNotNull()
            }
        }

    /**
     * Batch-loads a page of the user's illustrations or manga starting at [offset]
     * via `/ajax/user/{id}/profile/illusts`, avoiding N+1 `/ajax/illust/{id}` calls
     * and keeping illusts and manga strictly separated by category.
     */
    suspend fun userArtworkItemsPage(
        id: String,
        category: SearchCategory,
        offset: Int,
        limit: Int = 18,
    ): List<SearchItem> = withContext(Dispatchers.IO) {
        if (!isValidPathId(id)) return@withContext emptyList()
        if (useAppApi()) return@withContext appApi.userArtworkItemsPage(id, category, offset, limit)
        val ids = when (category) {
            SearchCategory.MANGA -> userMangaIds(id)
            else -> userIllustIds(id)
        }.drop(offset).take(limit)
        if (ids.isEmpty()) return@withContext emptyList()
        val workCategory = if (category == SearchCategory.MANGA) "manga" else "illust"
        val query = ids.joinToString("") { "&ids%5B%5D=$it" }
        val (code, body) = getJson(
            "$baseUrl/ajax/user/$id/profile/illusts?is_first_page=0&work_category=$workCategory&lang=zh$query",
        )
        if (code == 404) return@withContext emptyList()
        if (code == 200) {
            val json = JSONObject(body)
            if (!json.optBoolean("error")) {
                val works = json.optJSONObject("body")?.optJSONObject("works")
                if (works != null) {
                    return@withContext ids.mapNotNull { workId ->
                        works.optJSONObject(workId)?.let(::parseThumbIllust)?.let { item ->
                            if (category == SearchCategory.MANGA) item.copy(category = SearchCategory.MANGA) else item
                        }
                    }
                }
            }
            return@withContext emptyList()
        }
        // Fall back to per-work hydration only if the batch endpoint itself failed.
        val gate = Semaphore(4)
        coroutineScope {
            ids.map { workId ->
                async(Dispatchers.IO) {
                    gate.withPermit {
                        try {
                            illust(workId)?.let { d ->
                                SearchItem(
                                    id = d.id,
                                    category = if (category == SearchCategory.MANGA || d.illustType == 1) {
                                        SearchCategory.MANGA
                                    } else {
                                        SearchCategory.ILLUST
                                    },
                                    title = d.title,
                                    thumbUrl = d.thumbUrl,
                                    fullUrl = d.previewUrl,
                                    userId = d.userId,
                                    userName = d.userName,
                                    xRestrict = d.xRestrict,
                                    width = d.width,
                                    height = d.height,
                                    pageCount = d.pageCount,
                                    textCount = 0,
                                    tags = d.tags,
                                    seriesTitle = d.series?.title,
                                    aiType = d.aiType,
                                )
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            null
                        }
                    }
                }
            }.awaitAll().filterNotNull()
        }
    }

    /**
     * Fetches neighboring works by [userId] centered around [currentId]
     * (newest first), using `/profile/all` + batch `/profile/illusts`.
     */
    suspend fun authorNeighborWorks(
        userId: String,
        currentId: String,
        radius: Int = 6,
    ): List<SearchItem> = withContext(Dispatchers.IO) {
        if (!isValidPathId(userId) || !isValidPathId(currentId)) return@withContext emptyList()
        if (useAppApi()) return@withContext appApi.authorNeighborWorks(userId, currentId, radius)
        val (code, body) = getJson("$baseUrl/ajax/user/$userId/profile/all")
        if (code == 404) return@withContext emptyList()
        if (code != 200) throw PixivException("HTTP $code", code)
        val json = JSONObject(body)
        if (json.optBoolean("error")) return@withContext emptyList()
        val b = json.optJSONObject("body") ?: return@withContext emptyList()

        val illustIds = collectObjectKeys(b.optJSONObject("illusts"))
        val mangaIds = collectObjectKeys(b.optJSONObject("manga"))
        val allIds = (illustIds + mangaIds)
            .distinct()
            .sortedByDescending { it.toLongOrNull() ?: 0L }
        if (allIds.isEmpty()) return@withContext emptyList()

        val centerIdx = allIds.indexOf(currentId)
        val windowIds = if (centerIdx >= 0) {
            val start = (centerIdx - radius).coerceAtLeast(0)
            val end = (centerIdx + radius + 1).coerceAtMost(allIds.size)
            allIds.subList(start, end)
        } else {
            allIds.take(radius * 2 + 1)
        }
        val windowIllusts = windowIds.filter { it in illustIds }
        val windowManga = windowIds.filter { it in mangaIds && it !in illustIds }

        val hydrated = HashMap<String, SearchItem>()
        if (windowIllusts.isNotEmpty()) {
            fetchProfileIllustBatch(userId, windowIllusts, SearchCategory.ILLUST)
                .forEach { hydrated[it.id] = it }
        }
        if (windowManga.isNotEmpty()) {
            fetchProfileIllustBatch(userId, windowManga, SearchCategory.MANGA)
                .forEach { hydrated[it.id] = it }
        }
        windowIds.mapNotNull { hydrated[it] }
    }

    /**
     * Loads an expandable window of works by [userId] centered around [currentId]
     * (newest first). When signed in via OAuth2, prefers authenticated App API
     * (`type=illust` + `type=manga`) so R-18/login-only works are not omitted by
     * unauthenticated Web Ajax; falls back to `/ajax/user/{uid}/profile/all` otherwise.
     */
    suspend fun authorWorksWindowInit(
        userId: String,
        currentId: String,
        radius: Int = 9,
    ): AuthorWorksWindow = withContext(Dispatchers.IO) {
        if (!isValidPathId(userId) || !isValidPathId(currentId)) return@withContext AuthorWorksWindow()
        val safeRadius = radius.coerceAtLeast(3)
        if (useAppApi()) {
            val appWindow = runCatching { fetchAppAuthorWorksWindowInit(userId, currentId) }
                .onFailure { if (it is CancellationException) throw it }
                .getOrNull()
            if (appWindow != null && appWindow.items.isNotEmpty()) {
                return@withContext appWindow
            }
        }
        val webWindow = runCatching { fetchWebAuthorWorksWindowInit(userId, currentId, safeRadius) }
            .onFailure { if (it is CancellationException) throw it }
            .getOrNull()
        if (webWindow != null && webWindow.allIds.isNotEmpty()) {
            return@withContext webWindow
        }
        AuthorWorksWindow()
    }

    /**
     * Expands [window] toward older (`older = true`) or newer (`older = false`) works.
     */
    suspend fun authorWorksWindowMore(
        userId: String,
        window: AuthorWorksWindow,
        older: Boolean,
        batchSize: Int = 18,
    ): AuthorWorksWindow = withContext(Dispatchers.IO) {
        if (!isValidPathId(userId)) return@withContext window
        val size = batchSize.coerceIn(6, 30)
        if (window.usesAppPaging) {
            if (!older || !window.hasOlder) return@withContext window
            val (illustPage, mangaPage) = coroutineScope {
                val illustDeferred = if (!window.nextOlderUrl.isNullOrBlank()) {
                    async {
                        runCatching {
                            appApi.userIllustsCursorPage(
                                userId = userId,
                                nextUrl = window.nextOlderUrl,
                                offset = window.nextOlderOffset,
                                type = "illust",
                            )
                        }.onFailure { if (it is CancellationException) throw it }.getOrNull()
                    }
                } else {
                    null
                }
                val mangaDeferred = if (!window.nextOlderMangaUrl.isNullOrBlank()) {
                    async {
                        runCatching {
                            appApi.userIllustsCursorPage(
                                userId = userId,
                                nextUrl = window.nextOlderMangaUrl,
                                offset = window.nextOlderMangaOffset,
                                type = "manga",
                            )
                        }.onFailure { if (it is CancellationException) throw it }.getOrNull()
                    }
                } else {
                    null
                }
                illustDeferred?.await() to mangaDeferred?.await()
            }
            val known = window.items.mapTo(HashSet(window.items.size)) { it.id }
            val fresh = buildList {
                illustPage?.items?.forEach { if (known.add(it.id)) add(it) }
                mangaPage?.items?.forEach { if (known.add(it.id)) add(it) }
            }.sortedByDescending { it.id.toLongOrNull() ?: 0L }
            val nextIllustUrl = illustPage?.nextUrl
            val nextIllustOffset = window.nextOlderOffset + (illustPage?.items?.size ?: 0)
            val nextMangaUrl = mangaPage?.nextUrl
            val nextMangaOffset = window.nextOlderMangaOffset + (mangaPage?.items?.size ?: 0)
            val hasMore = (!nextIllustUrl.isNullOrBlank() || !nextMangaUrl.isNullOrBlank()) && fresh.isNotEmpty()
            return@withContext window.copy(
                items = window.items + fresh,
                hasOlder = hasMore,
                nextOlderUrl = nextIllustUrl,
                nextOlderOffset = nextIllustOffset,
                nextOlderMangaUrl = nextMangaUrl,
                nextOlderMangaOffset = nextMangaOffset,
            )
        }
        val allIds = window.allIds
        if (allIds.isEmpty()) return@withContext window.copy(hasNewer = false, hasOlder = false)
        if (older) {
            if (window.endIndex >= allIds.size) return@withContext window.copy(hasOlder = false)
            val nextEnd = (window.endIndex + size).coerceAtMost(allIds.size)
            val slice = allIds.subList(window.endIndex, nextEnd)
            val hydrated = hydrateAuthorWorkSlice(userId, slice, window.illustIds, window.mangaIds)
            val known = window.items.mapTo(HashSet(window.items.size)) { it.id }
            val fresh = hydrated.filter { known.add(it.id) }
            return@withContext window.copy(
                items = window.items + fresh,
                endIndex = nextEnd,
                hasOlder = nextEnd < allIds.size,
            )
        } else {
            if (window.startIndex <= 0) return@withContext window.copy(hasNewer = false)
            val nextStart = (window.startIndex - size).coerceAtLeast(0)
            val slice = allIds.subList(nextStart, window.startIndex)
            val hydrated = hydrateAuthorWorkSlice(userId, slice, window.illustIds, window.mangaIds)
            val known = window.items.mapTo(HashSet(window.items.size)) { it.id }
            val fresh = hydrated.filter { known.add(it.id) }
            return@withContext window.copy(
                items = fresh + window.items,
                startIndex = nextStart,
                hasNewer = nextStart > 0,
            )
        }
    }

    private suspend fun fetchWebAuthorWorksWindowInit(
        userId: String,
        currentId: String,
        radius: Int,
    ): AuthorWorksWindow? {
        val (code, body) = getJson("$baseUrl/ajax/user/$userId/profile/all")
        if (code == 404) return AuthorWorksWindow()
        if (code != 200) throw PixivException("HTTP $code", code)
        val json = JSONObject(body)
        if (json.optBoolean("error")) return null
        val b = json.optJSONObject("body") ?: return null
        val illustIds = collectObjectKeys(b.optJSONObject("illusts"))
        val mangaIds = collectObjectKeys(b.optJSONObject("manga"))
        val allIds = (illustIds + mangaIds)
            .distinct()
            .sortedByDescending { it.toLongOrNull() ?: 0L }
        if (allIds.isEmpty()) return AuthorWorksWindow()

        val centerIdx = allIds.indexOf(currentId)
        val start = if (centerIdx >= 0) {
            (centerIdx - radius).coerceAtLeast(0)
        } else {
            0
        }
        val end = if (centerIdx >= 0) {
            (centerIdx + radius + 1).coerceAtMost(allIds.size)
        } else {
            (radius * 2 + 1).coerceAtMost(allIds.size)
        }
        val slice = allIds.subList(start, end)
        val hydrated = hydrateAuthorWorkSlice(userId, slice, illustIds, mangaIds)
        return AuthorWorksWindow(
            items = hydrated,
            hasNewer = start > 0,
            hasOlder = end < allIds.size,
            allIds = allIds,
            illustIds = illustIds,
            mangaIds = mangaIds,
            startIndex = start,
            endIndex = end,
            usesAppPaging = false,
        )
    }

    private data class AppWorksStreamState(
        val items: List<SearchItem>,
        val nextUrl: String?,
        val offset: Int,
    )

    private suspend fun fetchAppAuthorWorksStream(
        userId: String,
        currentId: String,
        type: String,
    ): AppWorksStreamState {
        val collected = ArrayList<SearchItem>()
        val known = HashSet<String>()
        var nextUrl: String? = null
        var offset = 0
        var pagesFetched = 0
        while (pagesFetched < 3) {
            val page = appApi.userIllustsCursorPage(
                userId = userId,
                nextUrl = nextUrl,
                offset = offset,
                type = type,
            )
            pagesFetched++
            page.items.forEach { if (known.add(it.id)) collected += it }
            offset += page.items.size
            nextUrl = page.nextUrl
            if (currentId in known || nextUrl.isNullOrBlank() || page.items.isEmpty()) break
        }
        return AppWorksStreamState(items = collected, nextUrl = nextUrl, offset = offset)
    }

    private suspend fun fetchAppAuthorWorksWindowInit(
        userId: String,
        currentId: String,
    ): AuthorWorksWindow {
        val (illustResult, mangaResult) = coroutineScope {
            val illustDeferred = async {
                runCatching { fetchAppAuthorWorksStream(userId, currentId, "illust") }
                    .onFailure { if (it is CancellationException) throw it }
            }
            val mangaDeferred = async {
                runCatching { fetchAppAuthorWorksStream(userId, currentId, "manga") }
                    .onFailure { if (it is CancellationException) throw it }
            }
            illustDeferred.await() to mangaDeferred.await()
        }
        val illustFailure = illustResult.exceptionOrNull()
        val mangaFailure = mangaResult.exceptionOrNull()
        if (illustFailure != null && mangaFailure != null) {
            throw illustFailure
        }
        val illustStream = illustResult.getOrNull()
        val mangaStream = mangaResult.getOrNull()
        val merged = buildList {
            illustStream?.items?.let(::addAll)
            mangaStream?.items?.let(::addAll)
        }.distinctBy { it.id }
            .sortedByDescending { it.id.toLongOrNull() ?: 0L }
        return AuthorWorksWindow(
            items = merged,
            hasNewer = false,
            hasOlder = !illustStream?.nextUrl.isNullOrBlank() || !mangaStream?.nextUrl.isNullOrBlank(),
            nextOlderUrl = illustStream?.nextUrl,
            nextOlderOffset = illustStream?.offset ?: 0,
            nextOlderMangaUrl = mangaStream?.nextUrl,
            nextOlderMangaOffset = mangaStream?.offset ?: 0,
            usesAppPaging = true,
        )
    }

    private suspend fun hydrateAuthorWorkSlice(
        userId: String,
        windowIds: List<String>,
        illustIds: Set<String>,
        mangaIds: Set<String>,
    ): List<SearchItem> {
        val windowIllusts = windowIds.filter { it in illustIds }
        val windowManga = windowIds.filter { it in mangaIds && it !in illustIds }
        val hydrated = HashMap<String, SearchItem>()
        if (windowIllusts.isNotEmpty()) {
            fetchProfileIllustBatch(userId, windowIllusts, SearchCategory.ILLUST)
                .forEach { hydrated[it.id] = it }
        }
        if (windowManga.isNotEmpty()) {
            fetchProfileIllustBatch(userId, windowManga, SearchCategory.MANGA)
                .forEach { hydrated[it.id] = it }
        }
        return windowIds.mapNotNull { hydrated[it] }
    }

    private fun collectObjectKeys(obj: JSONObject?): Set<String> {
        if (obj == null) return emptySet()
        val out = LinkedHashSet<String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (isValidPathId(key)) out += key
        }
        return out
    }

    private suspend fun fetchProfileIllustBatch(
        userId: String,
        ids: List<String>,
        category: SearchCategory,
    ): List<SearchItem> {
        val workCategory = if (category == SearchCategory.MANGA) "manga" else "illust"
        val query = ids.joinToString("") { "&ids%5B%5D=$it" }
        val (code, body) = getJson(
            "$baseUrl/ajax/user/$userId/profile/illusts?is_first_page=0&work_category=$workCategory&lang=zh$query",
        )
        if (code != 200) return emptyList()
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList()
        if (json.optBoolean("error")) return emptyList()
        val works = json.optJSONObject("body")?.optJSONObject("works") ?: return emptyList()
        return ids.mapNotNull { workId ->
            works.optJSONObject(workId)?.let(::parseThumbIllust)?.let { item ->
                if (category == SearchCategory.MANGA) item.copy(category = SearchCategory.MANGA) else item
            }
        }
    }

    /**
     * Novel cards for an author. `/profile/novels` accepts a batch of ids and
     * returns lightweight thumbnails (not the novel body), so 18 works cost one
     * request instead of 18 full novel downloads.
     */
    suspend fun userNovelWorks(id: String, limit: Int = 9): List<SearchItem> =
        userNovelWorksPage(id = id, offset = 0, limit = limit)

    /** Batch-loads a page of the user's novels starting at [offset]. */
    suspend fun userNovelWorksPage(id: String, offset: Int, limit: Int = 18): List<SearchItem> = withContext(Dispatchers.IO) {
        if (!isValidPathId(id)) return@withContext emptyList()
        if (useAppApi()) return@withContext appApi.userNovelWorksPage(id, offset, limit)
        val ids = userNovelIds(id).drop(offset).take(limit)
        if (ids.isEmpty()) return@withContext emptyList()
        val query = ids.joinToString("") { "&ids%5B%5D=$it" }
        val (code, body) =
            getJson("$baseUrl/ajax/user/$id/profile/novels?is_first_page=0&lang=zh$query")
        if (code == 404) return@withContext emptyList()
        if (code != 200) throw PixivException("HTTP $code", code)
        val json = JSONObject(body)
        if (json.optBoolean("error")) return@withContext emptyList()
        val works = json.optJSONObject("body")?.optJSONObject("works") ?: return@withContext emptyList()
        ids.mapNotNull { workId ->
            works.optJSONObject(workId)?.let(::parseThumbNovel)
        }
    }

    // --------------------------------------------------------------- session

    /**
     * Id of the signed-in account, or `null` when the session is anonymous.
     *
     * `/ajax/user/self` answers **200** with `"userData": null` for a guest, so
     * the field itself is the login test. That matters because Pixiv hands a
     * `PHPSESSID` to anonymous visitors too — the cookie existing proves nothing.
     *
     * @param cookie explicit cookie to test with before it is promoted to the stored session.
     */
    suspend fun currentUserId(cookie: String? = null): String? = withContext(Dispatchers.IO) {
        if (cookie == null && useAppApi()) return@withContext appApi.verifyCurrentUserId()
        try {
            val (code, body) = getJson("$baseUrl/ajax/user/self?full=1", cookie)
            if (code == 200) {
                // Pixiv has answered with the payload in three different places
                // over the years (`userData`, `body.userData`, `body` itself), so
                // accept all of them instead of betting on one shape.
                val json = JSONObject(body)
                val data = json.optJSONObject("userData")
                    ?: json.optJSONObject("body")?.optJSONObject("userData")
                    ?: json.optJSONObject("body")
                if (data != null) {
                    val id = data.optString("id").ifEmpty { data.optString("userId") }
                    if (id.isNotEmpty() && id != "null") return@withContext id
                }
            }
            // Fallback: the signed-in home page embeds the id in its state blob.
            val (homeCode, html) = getText("$baseUrl/", cookie)
            if (homeCode == 200) {
                val match = Regex("\"userId\"\\s*:\\s*\"(\\d+)\"").find(html)
                if (match != null) return@withContext match.groupValues[1]
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return@withContext null
        }
        null
    }

    // --------------------------------------------------------------- parsing

    internal fun parseIllust(b: JSONObject): IllustDetail {
        val urls = b.optJSONObject("urls") ?: b.optJSONObject("image_urls")
        val tagArray = b.optJSONObject("tags")?.optJSONArray("tags") ?: b.optJSONArray("tags")
        val tags = buildList {
            if (tagArray != null) {
                for (i in 0 until tagArray.length()) {
                    val obj = tagArray.optJSONObject(i)
                    val t = obj?.optString("tag")?.ifEmpty { obj.optString("name") }
                        ?: tagArray.optString(i)
                    if (t.isNotEmpty()) add(t)
                }
            }
        }
        val tagTranslations = parseWebTagTranslations(tagArray)
        val pageCount = b.optInt("pageCount", b.optInt("page_count", 1)).coerceAtLeast(1)
        val metaPages = b.optJSONArray("meta_pages")
        val firstMetaImageUrls = metaPages?.optJSONObject(0)?.optJSONObject("image_urls")
        val regular = urls?.optString("regular").orEmpty()
            .ifEmpty { urls?.optString("large").orEmpty() }
            .ifEmpty { firstMetaImageUrls?.optString("large").orEmpty() }
        val small = urls?.optString("small").orEmpty()
            .ifEmpty { urls?.optString("medium").orEmpty() }
            .ifEmpty { firstMetaImageUrls?.optString("medium").orEmpty() }
        val thumb = urls?.optString("thumb").orEmpty()
            .ifEmpty { urls?.optString("square_medium").orEmpty() }
            .ifEmpty { firstMetaImageUrls?.optString("square_medium").orEmpty() }
            .ifEmpty { small }
        val original = if (pageCount > 1 && metaPages != null && metaPages.length() > 0) {
            firstMetaImageUrls?.optString("original").orEmpty()
                .ifEmpty { urls?.optString("original").orEmpty() }
        } else {
            urls?.optString("original").orEmpty()
                .ifEmpty { b.optJSONObject("meta_single_page")?.optString("original_image_url").orEmpty() }
                .ifEmpty { firstMetaImageUrls?.optString("original").orEmpty() }
        }
        val currentId = b.optString("illustId").ifEmpty { b.optString("id") }
        return IllustDetail(
            id = currentId,
            title = b.optString("illustTitle").ifEmpty { b.optString("title") },
            userId = b.optString("userId").ifEmpty { b.optJSONObject("user")?.optString("id").orEmpty() },
            userName = b.optString("userName").ifEmpty { b.optJSONObject("user")?.optString("name").orEmpty() },
            thumbUrl = thumb,
            previewUrl = regular.ifEmpty { small },
            series = parseSeriesNav(b),
            originalUrl = original,
            pageCount = pageCount,
            illustType = b.optInt("illustType", 0),
            xRestrict = b.optInt("xRestrict", b.optInt("x_restrict", 0)),
            width = b.optInt("width"),
            height = b.optInt("height"),
            tags = tags,
            bookmarkCount = b.optInt("bookmarkCount", b.optInt("total_bookmarks")),
            likeCount = b.optInt("likeCount"),
            viewCount = b.optInt("viewCount", b.optInt("total_view")),
            createDate = b.optString("createDate").ifEmpty { b.optString("create_date") },
            description = b.optString("description").ifEmpty { b.optString("caption") },
            userAvatarUrl = b.optString("userImage"),
            bookmarkId = b.optJSONObject("bookmarkData")?.optString("id")?.takeIf { it.isNotEmpty() },
            authorNeighborWorks = parseUserIllustNeighbors(b.optJSONObject("userIllusts"), currentId),
            smallUrl = small,
            aiType = b.optInt("aiType", b.optInt("illust_ai_type", 0)),
            isBookmarkPrivate = b.optJSONObject("bookmarkData")?.takeIf { it.has("private") }?.optBoolean("private"),
            tagTranslations = tagTranslations,
            commentsDisabled = b.isWebCommentOff() || b.isCommentAccessDisabled(),
            commentCount = b.optInt("commentCount", b.optInt("total_comments", -1)).takeIf { it >= 0 },
            officialTranslation = parseWorkOfficialTranslation(b),
        )
    }

    private fun parseUserIllustNeighbors(
        userIllusts: JSONObject?,
        currentId: String,
    ): List<SearchItem> {
        if (userIllusts == null) return emptyList()
        val keys = collectObjectKeys(userIllusts)
            .sortedByDescending { it.toLongOrNull() ?: 0L }
        val nonNullItems = keys.mapNotNull { key ->
            val obj = userIllusts.optJSONObject(key) ?: return@mapNotNull null
            val item = parseThumbIllust(obj)
            val resolvedId = item.id.ifEmpty { key }
            if (!isValidPathId(resolvedId)) return@mapNotNull null
            if (item.id.isEmpty()) item.copy(id = resolvedId) else item
        }
        if (nonNullItems.isEmpty()) return emptyList()
        val idx = nonNullItems.indexOfFirst { it.id == currentId }
        if (idx < 0) return nonNullItems.take(13)
        val start = (idx - 6).coerceAtLeast(0)
        val end = (idx + 7).coerceAtMost(nonNullItems.size)
        return nonNullItems.subList(start, end)
    }

    suspend fun recommendationNeighbors(id: String): List<SearchItem> =
        if (useAppApi()) appApi.relatedIllustsInit(id, 18, keepOverflow = false).items
        else relatedIllustsInit(id, 18).items.take(18)

    /** Initial page of related works + queue of `nextIds` for `/ajax/illust/{id}/recommend/init`. */
    suspend fun relatedIllustsInit(id: String, limit: Int = 18): RelatedIllustsPage = withContext(Dispatchers.IO) {
        if (!isValidPathId(id)) return@withContext RelatedIllustsPage()
        if (useAppApi()) return@withContext appApi.relatedIllustsInit(id, limit)
        val safeLimit = limit.coerceIn(1, 50)
        val (code, body) = getJson("$baseUrl/ajax/illust/$id/recommend/init?limit=$safeLimit&lang=zh")
        if (code == 404) return@withContext RelatedIllustsPage()
        if (code != 200) throw PixivException("HTTP $code")
        val json = JSONObject(body)
        if (json.optBoolean("error")) return@withContext RelatedIllustsPage()
        val payload = json.optJSONObject("body") ?: return@withContext RelatedIllustsPage()
        val items = parseRecommendIllustArray(payload.optJSONArray("illusts"))
        val nextArr = payload.optJSONArray("nextIds")
        val nextIds = buildList {
            if (nextArr != null) {
                for (i in 0 until nextArr.length()) {
                    val nextId = nextArr.optString(i).trim()
                    if (nextId.isNotEmpty() && nextId.length <= 32 && nextId.all { it in '0'..'9' }) {
                        add(nextId)
                    }
                }
            }
        }
        RelatedIllustsPage(items = items, nextIds = nextIds)
    }

    /** Hydrates subsequent pages of related works from `nextIds`. */
    suspend fun relatedIllustsByIds(ids: List<String>): List<SearchItem> = withContext(Dispatchers.IO) {
        val validIds = ids.distinct().filter(::isValidPathId).take(18)
        if (validIds.isEmpty()) return@withContext emptyList()
        if (useAppApi()) return@withContext appApi.relatedIllustsByIds(validIds)
        val query = validIds.joinToString("&") { "illust_ids%5B%5D=$it" }
        val (code, body) = getJson("$baseUrl/ajax/illust/recommend/illusts?lang=zh&$query")
        if (code == 404) return@withContext emptyList()
        if (code != 200) throw PixivException("HTTP $code", code)
        val json = JSONObject(body)
        if (json.optBoolean("error")) return@withContext emptyList()
        val payload = json.optJSONObject("body") ?: return@withContext emptyList()
        parseRecommendIllustArray(payload.optJSONArray("illusts"))
    }

    private fun parseRecommendIllustArray(array: JSONArray?): List<SearchItem> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                if (o.optBoolean("isAdContainer", false)) continue
                val item = parseThumbIllust(o)
                if (isValidPathId(item.id)) add(item)
            }
        }
    }

    // ----------------------------------------------------------------- search

    /**
     * Tag or keyword search.
     *
     * Pixiv splits this across two endpoints and reports illustrations *and*
     * manga together under `illustManga`, so both are queried and the caller
     * filters by [SearchCategory].
     */
    suspend fun search(
        word: String,
        mode: SearchMode,
        page: Int = 1,
        limit: Int = 30,
        order: SearchSortOrder = SearchSortOrder.NEWEST,
        rating: SearchRatingFilter = SearchRatingFilter.ALL,
        dateRange: SearchDateRange = SearchDateRange.ALL,
        aiFilter: SearchAiFilter = SearchAiFilter.ALL,
        minBookmarks: Int = 0,
    ): List<SearchItem> = searchPage(
        word = word,
        mode = mode,
        page = page,
        limit = limit,
        order = order,
        rating = rating,
        dateRange = dateRange,
        aiFilter = aiFilter,
        minBookmarks = minBookmarks,
    ).items

    /**
     * Searches artworks (illustrations and/or manga) as an independent stream.
     * [SearchStreamPage.hasMore] tracks upstream page availability regardless of
     * client-side rating or content filtering.
     */
    suspend fun searchArtworksPage(
        word: String,
        mode: SearchMode,
        page: Int = 1,
        limit: Int = 60,
        order: SearchSortOrder = SearchSortOrder.NEWEST,
        rating: SearchRatingFilter = SearchRatingFilter.ALL,
        dateRange: SearchDateRange = SearchDateRange.ALL,
        category: SearchCategory? = null,
        aiFilter: SearchAiFilter = SearchAiFilter.ALL,
        minBookmarks: Int = 0,
        bookmarkContinuation: BookmarkContinuation? = null,
        bookmarkScanMode: BookmarkScanMode = BookmarkScanMode.AUTO,
    ): SearchStreamPage = withContext(Dispatchers.IO) {
        if (word.isBlank()) return@withContext SearchStreamPage(emptyList(), hasMore = false, nextPage = page)
        if (minBookmarks > 0 && bookmarkContinuation != null && bookmarkContinuation.candidates.isNotEmpty()) {
            return@withContext checkWebArtworkBookmarks(
                bookmarkContinuation.candidates, minBookmarks, bookmarkContinuation.hasMorePages, page,
                scanMode = bookmarkScanMode,
            )
        }
        exclusionTags(word, mode)?.let { exclusions ->
            return@withContext discoverExcluding(
                exclusions, mode, category, page, limit, order, rating, dateRange, aiFilter, minBookmarks,
            )
        }
        if (mode != SearchMode.ALL && useAppApi()) {
            return@withContext appApi.searchArtworksPage(
                word = word,
                mode = mode,
                page = page,
                limit = limit,
                order = order,
                rating = rating,
                dateRange = dateRange,
                category = category,
                aiFilter = aiFilter,
                minBookmarks = minBookmarks,
                bookmarkScanMode = bookmarkScanMode,
            )
        }
        val (endpointSection, sectionKey, typeParam) = when (category) {
            SearchCategory.ILLUST -> Triple("illustrations", "illust", "illust")
            SearchCategory.MANGA -> Triple("manga", "manga", "manga")
            else -> Triple("artworks", "illustManga", "all")
        }
        val milestoneWord = if (minBookmarks > 0 &&
            mode.tagScope &&
            order != SearchSortOrder.POPULAR &&
            bookmarkScanMode != BookmarkScanMode.RAW_SCAN
        ) {
            MultiTagQuery.appendBookmarkMilestoneClause(word, minBookmarks)
        } else {
            null
        }
        suspend fun fetch(queryWord: String, queryMode: SearchMode, sort: SearchSortOrder) = getJson(
            url = buildWebSearchUrl(
                section = endpointSection,
                word = queryWord,
                mode = queryMode,
                page = page,
                order = sort,
                rating = rating,
                dateRange = dateRange,
                extraQuery = "&type=$typeParam",
                aiFilter = aiFilter,
            ),
            userAgent = DESKTOP_UA,
        )
        var resolvedScanMode = if (minBookmarks > 0) bookmarkScanMode else BookmarkScanMode.AUTO
        var verifyExactTags = false
        val preview: Boolean
        val code: Int
        val body: String
        if (milestoneWord != null) {
            val milestoneMode = if (mode == SearchMode.EXACT) SearchMode.TAG else mode
            val milestoneResp = fetch(milestoneWord, milestoneMode, order)
            if (milestoneResp.first == 200) {
                val (milestoneItems, milestoneHasMore) = parseWebSearchStream(
                    body = milestoneResp.second,
                    sectionKey = sectionKey,
                    fallbackSectionKey = "illustManga",
                    page = page,
                    limit = limit,
                    novel = false,
                )
                if (page == 1 && milestoneItems.isEmpty()) {
                    val rawResp = fetch(word, mode, order)
                    preview = false
                    code = rawResp.first
                    body = rawResp.second
                    resolvedScanMode = BookmarkScanMode.RAW_SCAN
                } else {
                    val byCategory = when (category) {
                        SearchCategory.ILLUST -> milestoneItems.filter { it.category == SearchCategory.ILLUST }
                        SearchCategory.MANGA -> milestoneItems.filter { it.category == SearchCategory.MANGA }
                        else -> milestoneItems
                    }
                    val exactFiltered = if (mode == SearchMode.EXACT) {
                        byCategory.filter { MultiTagQuery.matchesExactTags(it.tags, word) }
                    } else {
                        byCategory
                    }
                    val candidates = filterWebSearchItems(exactFiltered, aiFilter, minBookmarks = 0)
                    return@withContext checkWebArtworkBookmarks(
                        candidates, minBookmarks, milestoneHasMore, page + 1, milestoneItems.size,
                        alreadyFiltered = candidates.size < byCategory.size,
                        scanMode = BookmarkScanMode.MILESTONE_TAGS,
                    )
                }
            } else {
                preview = false
                code = milestoneResp.first
                body = milestoneResp.second
                resolvedScanMode = BookmarkScanMode.MILESTONE_TAGS
                verifyExactTags = mode == SearchMode.EXACT
            }
        } else {
            val response = fetch(word, mode, order)
            preview = (response.first == 400 || response.first == 403) && order == SearchSortOrder.POPULAR
            if (preview && page > 1) {
                return@withContext SearchStreamPage(
                    emptyList(), hasMore = false, nextPage = page + 1, bookmarkScanMode = resolvedScanMode,
                )
            }
            val resolved = if (preview) fetch(word, mode, SearchSortOrder.NEWEST) else response
            code = resolved.first
            body = resolved.second
            if (minBookmarks > 0 && resolvedScanMode == BookmarkScanMode.AUTO) {
                resolvedScanMode = BookmarkScanMode.RAW_SCAN
            }
        }
        if (code != 200) throw PixivException("HTTP $code", code)
        val (items, hasMore) = parseWebSearchStream(
            body = body,
            sectionKey = sectionKey,
            fallbackSectionKey = "illustManga",
            page = page,
            limit = limit,
            novel = false,
        )
        val byCategory = when (category) {
            SearchCategory.ILLUST -> items.filter { it.category == SearchCategory.ILLUST }
            SearchCategory.MANGA -> items.filter { it.category == SearchCategory.MANGA }
            else -> items
        }
        val exactFiltered = if (verifyExactTags) {
            byCategory.filter { MultiTagQuery.matchesExactTags(it.tags, word) }
        } else {
            byCategory
        }
        val candidates = filterWebSearchItems(exactFiltered, aiFilter, minBookmarks = 0)
        checkWebArtworkBookmarks(
            candidates, minBookmarks, hasMore && !preview, page + 1, items.size,
            alreadyFiltered = candidates.size < byCategory.size,
            scanMode = resolvedScanMode,
        )
    }

    private fun exclusionTags(word: String, mode: SearchMode): List<String>? {
        if (mode == SearchMode.KEYWORD || !word.trimStart().startsWith('-')) return null
        val tokens = MultiTagQuery.parseTokens(word)
        return tokens.takeIf { it.isNotEmpty() && it.all { token -> token.excluded } }?.map { it.tag }
    }

    // Pixiv search needs a positive term. Discovery supplies a fresh sample, not a global search page.
    private suspend fun discoverExcluding(
        exclusions: List<String>,
        mode: SearchMode,
        category: SearchCategory?,
        page: Int,
        limit: Int,
        order: SearchSortOrder,
        rating: SearchRatingFilter,
        dateRange: SearchDateRange,
        aiFilter: SearchAiFilter,
        minBookmarks: Int,
    ): SearchStreamPage {
        val novels = category == SearchCategory.NOVEL
        val source = if (novels) novelDiscovery(limit, failOnError = true) else illustDiscovery(limit, failOnError = true)
        val (start, end) = dateRange.resolveDateBounds(clockMillis())
        val included = source.filter { item ->
            (category == null || item.category == category) &&
                exclusions.none { term ->
                    item.tags.any { tag ->
                        if (mode == SearchMode.EXACT) tag.equals(term, true) else tag.contains(term, true)
                    } || (!mode.tagScope && (item.title.contains(term, true) || item.description.contains(term, true)))
                }
        }
        val matches = included.filter { item ->
            (rating == SearchRatingFilter.ALL || item.isAdult == (rating == SearchRatingFilter.R18)) &&
                (start == null || end == null || item.createDate.take(10) in start..end)
        }
        val candidates = filterWebSearchItems(matches, aiFilter, if (novels) minBookmarks else 0)
        val sorted = when (order) {
            SearchSortOrder.NEWEST -> candidates.sortedByDescending { it.createDate }
            SearchSortOrder.OLDEST -> candidates.sortedBy { it.createDate }
            SearchSortOrder.POPULAR -> candidates
        }
        val more = source.isNotEmpty()
        val filtered = sorted.size < included.size
        return if (novels) SearchStreamPage(sorted, more, page + 1, source.size, filteredByConditions = filtered)
        else checkWebArtworkBookmarks(sorted, minBookmarks, more, page + 1, source.size, alreadyFiltered = filtered)
    }

    private val bookmarkCheckGate = Semaphore(BOOKMARK_CHECK_BATCH)
    private data class RecentCount(val count: Int, val expiresAt: Long)
    private val bookmarkCounts = object : LinkedHashMap<String, RecentCount>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, RecentCount>?) = size > 512
    }

    @Volatile
    private var webRateLimitUntilMs = 0L

    /** Web artwork thumbnails often omit counts. Check a bounded prefix in source order. */
    private suspend fun checkWebArtworkBookmarks(
        candidates: List<SearchItem>,
        minimum: Int,
        hasMorePages: Boolean,
        nextPage: Int,
        rawCount: Int = candidates.size,
        alreadyFiltered: Boolean = false,
        scanMode: BookmarkScanMode = BookmarkScanMode.AUTO,
    ): SearchStreamPage {
        fun inferredQualifies(item: SearchItem): Boolean =
            item.bookmarkCount < 0 && minimum > 0 && MultiTagQuery.inferMilestoneBookmarkFloor(item.tags) >= minimum

        if (minimum <= 0 || candidates.none { it.bookmarkCount < 0 && !inferredQualifies(it) }) {
            val matches = if (minimum <= 0) {
                candidates
            } else {
                candidates.filter { it.bookmarkCount >= minimum || inferredQualifies(it) }
            }
            return SearchStreamPage(
                matches, hasMorePages, nextPage, rawCount,
                filteredByConditions = alreadyFiltered || matches.size < candidates.size,
                bookmarkScanMode = scanMode,
            )
        }
        // Publish after a single network wave. Cached, inline, and milestone-tagged items don't consume request slots.
        val counts = mutableMapOf<String, Int>()
        val missing = linkedSetOf<String>()
        val now = clockMillis()
        val batch = candidates.takeWhile { item ->
            if (item.bookmarkCount >= 0 || inferredQualifies(item) || item.id in counts || item.id in missing) {
                return@takeWhile true
            }
            val recent = synchronized(bookmarkCounts) { bookmarkCounts[item.id] }
            when {
                recent != null && now < recent.expiresAt -> {
                    counts[item.id] = recent.count
                    true
                }
                missing.size == BOOKMARK_CHECK_BATCH -> false
                else -> missing.add(item.id)
            }
        }
        val outcomes = coroutineScope {
            missing.map { id ->
                async {
                    id to try {
                        Result.success(bookmarkCheckGate.withPermit { webArtworkBookmarkCount(id) })
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        if ((e as? PixivException)?.code == 429) throw e
                        Result.failure(e)
                    }
                }
            }.awaitAll()
        }
        val firstFailure = outcomes.firstNotNullOfOrNull { it.second.exceptionOrNull() }
        val succeededCount = outcomes.count { it.second.isSuccess }
        if (missing.isNotEmpty() && succeededCount == 0 && firstFailure != null) {
            throw firstFailure
        }
        outcomes.forEach { (id, outcome) ->
            val count = outcome.getOrDefault(-1)
            counts[id] = count
            if (count >= 0) synchronized(bookmarkCounts) {
                bookmarkCounts[id] = RecentCount(count, clockMillis() + BOOKMARK_COUNT_TTL_MS)
            }
        }
        val remaining = candidates.drop(batch.size)
        val hasMore = remaining.isNotEmpty() || hasMorePages
        return SearchStreamPage(
            items = batch.mapNotNull { item ->
                when {
                    item.bookmarkCount >= 0 -> if (item.bookmarkCount < minimum) null else item
                    inferredQualifies(item) -> item
                    else -> {
                        val count = counts.getValue(item.id)
                        if (count < minimum) null else item.copy(bookmarkCount = count)
                    }
                }
            },
            hasMore = hasMore,
            nextPage = nextPage,
            rawCount = rawCount - remaining.size,
            bookmarkContinuation = if (hasMore) BookmarkContinuation(remaining, hasMorePages) else null,
            filteredByConditions = alreadyFiltered || batch.any { item ->
                !inferredQualifies(item) &&
                    (if (item.bookmarkCount >= 0) item.bookmarkCount else counts.getValue(item.id)) in 0 until minimum
            },
            bookmarkScanMode = scanMode,
        )
    }

    private suspend fun webArtworkBookmarkCount(id: String): Int {
        if (!isValidPathId(id)) return -1
        val (code, body) = getJson("$baseUrl/ajax/illust/$id")
        if (code == 403 || code == 404) return -1
        if (code != 200) throw PixivException("HTTP $code", code)
        val json = JSONObject(body)
        if (json.optBoolean("error")) return -1
        return json.optJSONObject("body")?.optInt("bookmarkCount", -1) ?: -1
    }

    /**
     * Searches novels as an independent stream.
     */
    suspend fun searchNovelsPage(
        word: String,
        mode: SearchMode,
        page: Int = 1,
        limit: Int = 60,
        order: SearchSortOrder = SearchSortOrder.NEWEST,
        rating: SearchRatingFilter = SearchRatingFilter.ALL,
        dateRange: SearchDateRange = SearchDateRange.ALL,
        aiFilter: SearchAiFilter = SearchAiFilter.ALL,
        minBookmarks: Int = 0,
        bookmarkScanMode: BookmarkScanMode = BookmarkScanMode.AUTO,
    ): SearchStreamPage = withContext(Dispatchers.IO) {
        if (word.isBlank()) return@withContext SearchStreamPage(emptyList(), hasMore = false, nextPage = page)
        exclusionTags(word, mode)?.let { exclusions ->
            return@withContext discoverExcluding(
                exclusions, mode, SearchCategory.NOVEL, page, limit, order, rating, dateRange, aiFilter, minBookmarks,
            )
        }
        if (mode != SearchMode.ALL && useAppApi()) {
            return@withContext appApi.searchNovelsPage(
                word = word,
                mode = mode,
                page = page,
                limit = limit,
                order = order,
                rating = rating,
                dateRange = dateRange,
                aiFilter = aiFilter,
                minBookmarks = minBookmarks,
                bookmarkScanMode = bookmarkScanMode,
            )
        }
        val milestoneWord = if (minBookmarks > 0 &&
            mode.tagScope &&
            order != SearchSortOrder.POPULAR &&
            bookmarkScanMode != BookmarkScanMode.RAW_SCAN
        ) {
            MultiTagQuery.appendBookmarkMilestoneClause(word, minBookmarks)
        } else {
            null
        }
        suspend fun fetchNovel(queryWord: String, queryMode: SearchMode, sort: SearchSortOrder) = getJson(
            url = buildWebSearchUrl(
                section = "novels",
                word = queryWord,
                mode = queryMode,
                page = page,
                order = sort,
                rating = rating,
                dateRange = dateRange,
                aiFilter = aiFilter,
            ),
            userAgent = DESKTOP_UA,
        )
        var resolvedScanMode = if (minBookmarks > 0) bookmarkScanMode else BookmarkScanMode.AUTO
        var verifyExactTags = false
        val code: Int
        val body: String
        if (milestoneWord != null) {
            val milestoneMode = if (mode == SearchMode.EXACT) SearchMode.TAG else mode
            val milestoneResp = fetchNovel(milestoneWord, milestoneMode, order)
            if (milestoneResp.first == 429) throw PixivException("HTTP 429", 429)
            if (milestoneResp.first == 200) {
                val (milestoneItems, milestoneHasMore) = parseWebSearchStream(
                    milestoneResp.second, sectionKey = "novel", page = page, limit = limit, novel = true,
                )
                if (page == 1 && milestoneItems.isEmpty()) {
                    val rawResp = fetchNovel(word, mode, order)
                    code = rawResp.first
                    body = rawResp.second
                    resolvedScanMode = BookmarkScanMode.RAW_SCAN
                } else {
                    val exactFiltered = if (mode == SearchMode.EXACT) {
                        milestoneItems.filter { MultiTagQuery.matchesExactTags(it.tags, word) }
                    } else {
                        milestoneItems
                    }
                    val filtered = filterWebSearchItems(exactFiltered, aiFilter, minBookmarks)
                    return@withContext SearchStreamPage(
                        items = filtered,
                        hasMore = milestoneHasMore,
                        nextPage = page + 1,
                        rawCount = milestoneItems.size,
                        filteredByConditions = filtered.size < milestoneItems.size,
                        bookmarkScanMode = BookmarkScanMode.MILESTONE_TAGS,
                    )
                }
            } else {
                code = milestoneResp.first
                body = milestoneResp.second
                resolvedScanMode = BookmarkScanMode.MILESTONE_TAGS
                verifyExactTags = mode == SearchMode.EXACT
            }
        } else {
            val resp = fetchNovel(word, mode, order)
            code = resp.first
            body = resp.second
            if (minBookmarks > 0 && resolvedScanMode == BookmarkScanMode.AUTO) {
                resolvedScanMode = BookmarkScanMode.RAW_SCAN
            }
        }
        if (code == 429) throw PixivException("HTTP 429", 429)
        if ((code == 400 || code == 403) && order == SearchSortOrder.POPULAR) {
            if (page > 1) {
                return@withContext SearchStreamPage(
                    emptyList(), hasMore = false, nextPage = page + 1, bookmarkScanMode = resolvedScanMode,
                )
            }
            val (fbCode, fbBody) = getJson(
                url = buildWebSearchUrl(
                    section = "novels",
                    word = word,
                    mode = mode,
                    page = 1,
                    order = SearchSortOrder.NEWEST,
                    rating = rating,
                    dateRange = dateRange,
                    aiFilter = aiFilter,
                ),
                userAgent = DESKTOP_UA,
            )
            if (fbCode == 429) throw PixivException("HTTP 429", 429)
            if (fbCode != 200) throw PixivException("HTTP $fbCode", fbCode)
            val (items, _) = parseWebSearchStream(fbBody, sectionKey = "novel", page = 1, limit = limit, novel = true)
            val filtered = filterWebSearchItems(items, aiFilter, minBookmarks)
            return@withContext SearchStreamPage(
                items = filtered,
                hasMore = false,
                nextPage = 2,
                rawCount = items.size,
                filteredByConditions = filtered.size < items.size,
                bookmarkScanMode = resolvedScanMode,
            )
        }
        if (code != 200) throw PixivException("HTTP $code", code)
        val (items, hasMore) = parseWebSearchStream(body, sectionKey = "novel", page = page, limit = limit, novel = true)
        val exactFiltered = if (verifyExactTags) {
            items.filter { MultiTagQuery.matchesExactTags(it.tags, word) }
        } else {
            items
        }
        val filtered = filterWebSearchItems(exactFiltered, aiFilter, minBookmarks)
        SearchStreamPage(
            items = filtered,
            hasMore = hasMore,
            nextPage = page + 1,
            rawCount = items.size,
            filteredByConditions = filtered.size < items.size,
            bookmarkScanMode = resolvedScanMode,
        )
    }

    suspend fun searchPage(
        word: String,
        mode: SearchMode,
        page: Int = 1,
        limit: Int = 30,
        order: SearchSortOrder = SearchSortOrder.NEWEST,
        rating: SearchRatingFilter = SearchRatingFilter.ALL,
        dateRange: SearchDateRange = SearchDateRange.ALL,
        aiFilter: SearchAiFilter = SearchAiFilter.ALL,
        minBookmarks: Int = 0,
    ): SearchPageResult = withContext(Dispatchers.IO) {
        if (word.isBlank()) return@withContext SearchPageResult(emptyList())
        if (mode != SearchMode.ALL && useAppApi()) {
            return@withContext if (mode.tagScope && page == 1) {
                coroutineScope {
                    val itemsJob = async { appApi.searchPage(word, mode, page, limit, order, rating, dateRange, aiFilter, minBookmarks) }
                    val metaJob = async { runCatching { fetchWebTagMetadata(word, rating) }.getOrNull() }
                    val appResult = itemsJob.await()
                    appResult.copy(tagMetadata = metaJob.await())
                }
            } else {
                appApi.searchPage(word, mode, page, limit, order, rating, dateRange, aiFilter, minBookmarks)
            }
        }
        val enc = URLEncoder.encode(word, "UTF-8")
        val pathEnc = enc.replace("+", "%20")

        val (artPair, novelPair, tagPair) = coroutineScope {
            val art = async {
                getJson(
                    url = buildWebSearchUrl(
                        section = "artworks",
                        word = word,
                        mode = mode,
                        page = page,
                        order = order,
                        rating = rating,
                        dateRange = dateRange,
                        extraQuery = "&type=all",
                        aiFilter = aiFilter,
                    ),
                    userAgent = DESKTOP_UA,
                )
            }
            val novel = async {
                getJson(
                    url = buildWebSearchUrl(
                        section = "novels",
                        word = word,
                        mode = mode,
                        page = page,
                        order = order,
                        rating = rating,
                        dateRange = dateRange,
                        aiFilter = aiFilter,
                    ),
                    userAgent = DESKTOP_UA,
                )
            }
            val tag = if (mode.tagScope && page == 1) {
                async {
                    getJson(
                        url = "$baseUrl/ajax/search/tags/$pathEnc",
                        userAgent = DESKTOP_UA,
                    )
                }
            } else {
                null
            }
            Triple(art.await(), novel.await(), tag?.await())
        }
        val (artCode, artBody) = artPair
        if (artCode == 429) throw PixivException("HTTP 429", 429)
        val (novelCode, novelBody) = novelPair
        if (novelCode == 429) throw PixivException("HTTP 429", 429)
        if (artCode != 200 && novelCode != 200) throw PixivException("HTTP $artCode", artCode)

        val items = ArrayList<SearchItem>()
        if (artCode == 200) items += parseArtworkSearch(artBody, limit)
        if (novelCode == 200) items += parseNovelSearch(novelBody, limit)
        val tagMeta = if (mode.tagScope) {
            parseWebTagMetadata(
                word = word,
                artCode = artCode,
                artBody = artBody,
                novelCode = novelCode,
                novelBody = novelBody,
                tagPair = tagPair,
                throwOnTagRateLimit = true,
            )
        } else {
            null
        }
        SearchPageResult(
            items = filterWebSearchItems(items, aiFilter, minBookmarks),
            tagMetadata = tagMeta,
        )
    }

    /**
     * Fetches tag autocomplete candidates for [word], skipping numeric PIDs and URLs
     * and memoizing recent queries for 60s to prevent rate-limit bursts while typing.
     */
    suspend fun searchTagAutocomplete(
        word: String,
        limit: Int = 10,
    ): List<TagSuggestion> = withContext(Dispatchers.IO) {
        val trimmed = word.trim()
        if (trimmed.isEmpty() || limit <= 0 || shouldSkipAutocomplete(trimmed)) {
            return@withContext emptyList()
        }
        val usingApp = useAppApi()
        val cacheKey = "${if (usingApp) "app" else "web"}|${trimmed.lowercase()}|$limit"
        val now = clockMillis()
        synchronized(autocompleteCache) {
            autocompleteCache[cacheKey]?.takeIf { now < it.expiresAtMs }?.let {
                return@withContext it.items
            }
        }
        val items = if (usingApp) {
            appApi.searchTagAutocomplete(trimmed, limit)
        } else {
            fetchWebTagAutocomplete(trimmed, limit)
        }
        synchronized(autocompleteCache) {
            autocompleteCache[cacheKey] = CachedAutocompleteEntry(
                items = items,
                expiresAtMs = clockMillis() + AUTOCOMPLETE_CACHE_TTL_MS,
            )
        }
        items
    }

    /**
     * Fetches tag preview metadata for smart-autocomplete cards:
     * resolves Pixiv's official preset tag cover (`pixpedia.image` / `popular`) first,
     * falling back to the first safe artwork thumbnail when absent, plus total work counts.
     * [onCoverReady] receives the official URL on the caller's coroutine, before
     * counts are required. A cache hit returns the complete preview directly.
     */
    suspend fun tagSuggestionPreview(
        word: String,
        rating: SearchRatingFilter = SearchRatingFilter.SAFE,
        countDelayMillis: Long = 0L,
        onCoverReady: ((String) -> Unit)? = null,
    ): TagMetadata? {
        currentCoroutineContext().ensureActive()
        val trimmed = word.trim().trimStart('#')
        if (trimmed.isEmpty() || shouldSkipAutocomplete(trimmed)) return null
        val key = TagSuggestionKey(
            oauthUserIdProvider(), useAppApi(), !cookieProvider().isNullOrBlank(), rating, trimmed.lowercase(),
        )
        val request = synchronized(tagSuggestionCache) {
            tagSuggestionCache[key]?.takeIf { clockMillis() < it.expiresAtMs }?.let { return it.metadata }
            tagSuggestionRequests.getOrPut(key) {
                val cover = CompletableDeferred<String?>()
                val result = tagSuggestionScope.async(start = CoroutineStart.LAZY) {
                    fetchTagSuggestionPreview(trimmed, key, cover, countDelayMillis)
                }
                // Also release cover waiters on session changes, errors or cancellation before start.
                result.invokeOnCompletion { cover.complete(null) }
                TagSuggestionRequest(result, cover)
            }.also { it.readers++ }
        }
        try {
            if (onCoverReady != null) {
                request.result.start()
                request.cover.await()?.let { url ->
                    currentCoroutineContext().ensureActive()
                    onCoverReady(url)
                }
            }
            val metadata = request.result.await()
            synchronized(tagSuggestionCache) {
                // A cleared session must never be repopulated by a late response.
                if (tagSuggestionRequests.remove(key, request)) {
                    tagSuggestionCache[key] = CachedTagSuggestionEntry(metadata, clockMillis() + TAG_COVER_CACHE_TTL_MS)
                }
            }
            return metadata
        } finally {
            // A recycled row may leave while another search surface still needs the same response.
            val abandoned = synchronized(tagSuggestionCache) {
                request.readers--
                request.readers == 0 && tagSuggestionRequests.remove(key, request)
            }
            if (abandoned) request.result.cancel()
        }
    }

    private suspend fun fetchTagSuggestionPreview(
        trimmed: String,
        key: TagSuggestionKey,
        cover: CompletableDeferred<String?>,
        countDelayMillis: Long,
    ): TagMetadata? =
        coroutineScope {
            val enc = URLEncoder.encode(trimmed, "UTF-8")
            val pathEnc = enc.replace("+", "%20")
            val webRating = if (key.hasCookie) key.rating.apiMode else "all"
            suspend fun fetchPreviewPart(path: String): Pair<Int, String>? {
                val response = runCatching {
                    getJson(url = "$baseUrl/ajax/search/$path", userAgent = DESKTOP_UA)
                }.getOrNull()
                currentCoroutineContext().ensureActive()
                // Fail the group immediately, even while another endpoint is stalled.
                if (response?.first == 429) throw PixivException("HTTP 429", 429)
                return response
            }
            val missingCover = CompletableDeferred<Unit>()
            val tagJob = async {
                val response = fetchPreviewPart("tags/$pathEnc")
                val url = response?.takeIf { it.first == 200 }?.let { parseTagOfficialCover(it.second) }
                cover.complete(url)
                if (url == null) missingCover.complete(Unit)
                response
            }
            // A changing query can discard both heavy search pages. The grace interval
            // overlaps the tag request and never waits for a slow tag server to finish.
            if (countDelayMillis > 0) withTimeoutOrNull(countDelayMillis) { missingCover.await() }
            val artJob = async {
                fetchPreviewPart("artworks/$pathEnc?word=$enc&order=date_d&mode=$webRating&p=1&s_mode=s_tag&type=all&lang=en")
            }
            val novelJob = async {
                fetchPreviewPart("novels/$pathEnc?word=$enc&order=date_d&mode=$webRating&p=1&s_mode=s_tag&lang=en")
            }
            val (artCode, artBody) = artJob.await() ?: (-1 to "")
            val (novelCode, novelBody) = novelJob.await() ?: (-1 to "")
            val tagPair = tagJob.await()
            val webMeta = if (artCode == 200 || novelCode == 200 || tagPair?.first == 200) {
                parseWebTagMetadata(
                    word = trimmed,
                    artCode = artCode,
                    artBody = artBody,
                    novelCode = novelCode,
                    novelBody = novelBody,
                    tagPair = tagPair,
                    throwOnTagRateLimit = false,
                )
            } else {
                null
            }
            val officialCover = webMeta?.officialCoverUrl?.takeIf { it.isNotBlank() }
            val fallbackWorkCover = if (officialCover == null) {
                val webFirst = if (artCode == 200) {
                    parseArtworkSearch(artBody, limit = 1, sectionKey = "illustManga")
                        .ifEmpty { parseArtworkSearch(artBody, limit = 1, sectionKey = "illust") }
                        .firstOrNull { it.xRestrict == 0 && it.thumbUrl.isNotBlank() }
                        ?.thumbUrl
                } else {
                    null
                }
                webFirst ?: if (key.useAppApi) {
                    appApi.searchArtworksPage(
                        word = trimmed,
                        mode = SearchMode.TAG,
                        page = 1,
                        limit = 1,
                        order = SearchSortOrder.NEWEST,
                        rating = SearchRatingFilter.SAFE,
                        category = SearchCategory.ILLUST,
                    ).items.firstOrNull { it.xRestrict == 0 && it.thumbUrl.isNotBlank() }?.thumbUrl
                } else {
                    null
                }
            } else {
                null
            }
            val resolvedCover = officialCover ?: fallbackWorkCover
            if (webMeta != null) {
                webMeta.copy(officialCoverUrl = resolvedCover)
            } else if (resolvedCover != null) {
                TagMetadata(tag = trimmed, officialCoverUrl = resolvedCover)
            } else {
                null
            }
        }

    /**
     * Fetches a safe representative cover thumbnail URL for [word], caching hits
     * and misses in memory to avoid repeating requests during typing.
     */
    suspend fun tagCoverPreview(word: String): String? = withContext(Dispatchers.IO) {
        val trimmed = word.trim().trimStart('#')
        if (trimmed.isEmpty() || shouldSkipAutocomplete(trimmed)) return@withContext null
        val usingApp = useAppApi()
        val cacheKey = "${if (usingApp) "app" else "web"}|${trimmed.lowercase()}"
        val now = clockMillis()
        synchronized(tagCoverCache) {
            tagCoverCache[cacheKey]?.takeIf { now < it.expiresAtMs }?.let { cached ->
                return@withContext cached.url.takeIf { it.isNotEmpty() }
            }
        }
        val cover = if (usingApp) {
            appApi.searchArtworksPage(
                word = trimmed,
                mode = SearchMode.TAG,
                page = 1,
                limit = 1,
                order = SearchSortOrder.NEWEST,
                rating = SearchRatingFilter.SAFE,
                category = SearchCategory.ILLUST,
            ).items.firstOrNull { it.xRestrict == 0 && it.thumbUrl.isNotBlank() }?.thumbUrl
        } else {
            val enc = URLEncoder.encode(trimmed, "UTF-8")
            val pathEnc = enc.replace("+", "%20")
            val (code, body) = getJson(
                url = "$baseUrl/ajax/search/illustrations/$pathEnc?word=$enc&order=date_d&mode=safe&p=1&s_mode=s_tag&type=illust&lang=en",
                userAgent = DESKTOP_UA,
            )
            if (code == 429) throw PixivException("HTTP 429", 429)
            if (code == 200) {
                parseTagOfficialCover(tagBody = null, artBody = body)
                    ?: parseArtworkSearch(body, limit = 1, sectionKey = "illust")
                        .ifEmpty { parseArtworkSearch(body, limit = 1, sectionKey = "illustManga") }
                        .firstOrNull { it.xRestrict == 0 && it.thumbUrl.isNotBlank() }?.thumbUrl
            } else {
                null
            }
        }
        synchronized(tagCoverCache) {
            tagCoverCache[cacheKey] = CachedTagCoverEntry(
                url = cover.orEmpty(),
                expiresAtMs = clockMillis() + TAG_COVER_CACHE_TTL_MS,
            )
        }
        cover
    }

    private fun shouldSkipAutocomplete(trimmed: String): Boolean {
        if (trimmed.all { it in '0'..'9' }) return true
        val lower = trimmed.lowercase()
        return lower.startsWith("http://") ||
            lower.startsWith("https://") ||
            lower.startsWith("pixiv://") ||
            lower.contains("pixiv.net") ||
            lower.contains("pixiv.me") ||
            lower.contains("pixivision.net")
    }

    private suspend fun fetchWebTagAutocomplete(word: String, limit: Int): List<TagSuggestion> {
        val enc = URLEncoder.encode(word, "UTF-8")
        val (code, body) = getJson(
            url = "$baseUrl/rpc/cps.php?keyword=$enc&lang=zh",
            userAgent = DESKTOP_UA,
        )
        if (code == 429) throw PixivException("HTTP 429", 429)
        if (code != 200) return emptyList()
        val candidates = runCatching { JSONObject(body).optJSONArray("candidates") }.getOrNull()
            ?: return emptyList()
        return buildList {
            val seen = HashSet<String>()
            for (i in 0 until candidates.length()) {
                if (size >= limit) break
                val obj = candidates.optJSONObject(i) ?: continue
                val tag = obj.optString("tag_name").ifEmpty { obj.optString("name") }.trim()
                if (tag.isEmpty() || !seen.add(tag.lowercase())) continue
                val translation = obj.optString("tag_translation")
                    .ifEmpty { obj.optString("translated_name") }
                    .trim()
                    .takeUnless { it.equals("null", ignoreCase = true) || it.equals(tag, ignoreCase = true) }
                    .orEmpty()
                add(TagSuggestion(tag = tag, translatedName = translation))
            }
        }
    }

    private fun buildWebSearchUrl(
        section: String,
        word: String,
        mode: SearchMode,
        page: Int,
        order: SearchSortOrder,
        rating: SearchRatingFilter,
        dateRange: SearchDateRange,
        extraQuery: String = "",
        aiFilter: SearchAiFilter = SearchAiFilter.ALL,
    ): String {
        val enc = URLEncoder.encode(MultiTagQuery.toPixivQuery(word), "UTF-8")
        val pathEnc = enc.replace("+", "%20")
        val (startDate, endDate) = dateRange.resolveDateBounds(clockMillis())
        val dateParams = if (startDate != null && endDate != null) {
            "&scd=$startDate&ecd=$endDate"
        } else {
            ""
        }
        val aiParam = if (aiFilter == SearchAiFilter.HIDE_AI) "&ai_type=1" else ""
        return "$baseUrl/ajax/search/$section/$pathEnc?word=$enc&order=${order.apiOrder}" +
            "&mode=${rating.apiMode}&p=$page&s_mode=${mode.webTarget(section == "novels")}$extraQuery&lang=en$dateParams$aiParam"
    }

    private fun filterWebSearchItems(
        items: List<SearchItem>,
        aiFilter: SearchAiFilter,
        minBookmarks: Int,
    ): List<SearchItem> {
        if (aiFilter == SearchAiFilter.ALL && minBookmarks <= 0) return items
        return items.filter { item ->
            val aiOk = when (aiFilter) {
                SearchAiFilter.ALL -> true
                SearchAiFilter.ONLY_AI -> item.aiType == 2
                SearchAiFilter.HIDE_AI -> item.aiType != 2
            }
            val bmkOk = minBookmarks <= 0 || item.bookmarkCount >= minBookmarks
            aiOk && bmkOk
        }
    }

    private fun parseWebSearchStream(
        body: String,
        sectionKey: String,
        page: Int,
        limit: Int,
        novel: Boolean,
        fallbackSectionKey: String? = null,
    ): Pair<List<SearchItem>, Boolean> {
        val json = parseSearchResponse(body)
        val bodyObj = json.optJSONObject("body") ?: throw PixivException("network")
        val resolvedKey = when {
            bodyObj.optJSONObject(sectionKey) != null -> sectionKey
            fallbackSectionKey != null && bodyObj.optJSONObject(fallbackSectionKey) != null -> fallbackSectionKey
            else -> throw PixivException("network")
        }
        val sectionObj = bodyObj.getJSONObject(resolvedKey)
        val data = sectionObj.optJSONArray("data") ?: throw PixivException("network")
        val rawCount = data.length()
        val total = sectionObj.optInt("total", 0)
        val hasMore = when {
            rawCount <= 0 -> false
            total > 0 -> page * rawCount < total
            else -> rawCount >= 30
        }
        val items = if (novel) parseNovelSearch(body, limit) else parseArtworkSearch(body, limit, resolvedKey)
        return items to hasMore
    }

    private val tagEncyclopediaCache = object : LinkedHashMap<String, TagMetadata>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, TagMetadata>?): Boolean =
            size > 120
    }

    /**
     * Fetches tag translation + Pixpedia encyclopedia entry (abstract, parent/related tags,
     * redirect target, and disambiguation candidates) with a 120-entry LRU memory cache.
     */
    suspend fun tagEncyclopedia(
        word: String,
        lang: String = "zh",
    ): TagMetadata? = withContext(Dispatchers.IO) {
        val trimmed = word.trim()
        if (trimmed.isEmpty()) return@withContext null
        val webLang = mapWebTagLang(lang)
        val cacheKey = "${webLang}|${trimmed.lowercase()}"
        synchronized(tagEncyclopediaCache) {
            tagEncyclopediaCache[cacheKey]?.let { return@withContext it }
        }
        val enc = URLEncoder.encode(trimmed, "UTF-8")
        val pathEnc = enc.replace("+", "%20")
        val (tagCode, tagBody) = runCatching {
            getJson(
                url = "$baseUrl/ajax/search/tags/$pathEnc?lang=$webLang",
                userAgent = DESKTOP_UA,
            )
        }.getOrNull() ?: return@withContext null
        if (tagCode != 200) return@withContext null
        val parsed = parseTagEncyclopedia(trimmed, tagBody, webLang) ?: return@withContext null
        synchronized(tagEncyclopediaCache) {
            tagEncyclopediaCache[cacheKey] = parsed
        }
        parsed
    }

    /** History and tag lists only need a cover. Keep the filtered work fallback in the caller. */
    suspend fun officialTagCover(word: String): String? = withContext(Dispatchers.IO) {
        if (word.isBlank()) return@withContext null
        val enc = URLEncoder.encode(word, "UTF-8")
        val pathEnc = enc.replace("+", "%20")
        val webRating = if (cookieProvider().isNullOrBlank()) "all" else SearchRatingFilter.SAFE.apiMode
        suspend fun body(path: String): String? {
            currentCoroutineContext().ensureActive()
            return try {
                val (code, json) = getJson("$baseUrl/ajax/search/$path", userAgent = DESKTOP_UA)
                json.takeIf { code == 200 }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IOException) {
                null
            }
        }
        parseTagOfficialCover(tagBody = body("tags/$pathEnc?lang=zh"))
            ?: parseTagOfficialCover(
                tagBody = null,
                artBody = body("artworks/$pathEnc?word=$enc&order=date_d&mode=$webRating&p=1&s_mode=s_tag&type=all&lang=en"),
            )
    }

    /**
     * Fetches public tag counts, localized translation, and official Pixpedia encyclopedia info
     * independently of the search list (used for signed-in OAuth sessions & cache refresh).
     */
    suspend fun tagMetadata(
        word: String,
        rating: SearchRatingFilter = SearchRatingFilter.ALL,
        lang: String = "zh",
    ): TagMetadata? = withContext(Dispatchers.IO) {
        if (word.isBlank()) return@withContext null
        runCatching { fetchWebTagMetadata(word, rating, lang) }.getOrNull()
    }

    private suspend fun fetchWebTagMetadata(
        word: String,
        rating: SearchRatingFilter,
        lang: String = "zh",
    ): TagMetadata? = coroutineScope {
        val webLang = mapWebTagLang(lang)
        val enc = URLEncoder.encode(word, "UTF-8")
        val pathEnc = enc.replace("+", "%20")
        val webRating = if (cookieProvider().isNullOrBlank()) "all" else rating.apiMode
        val art = async {
            runCatching {
                getJson(
                    url = "$baseUrl/ajax/search/artworks/$pathEnc?word=$enc&order=date_d&mode=$webRating&p=1&s_mode=s_tag&type=all&lang=en",
                    userAgent = DESKTOP_UA,
                )
            }.getOrNull()
        }
        val novel = async {
            runCatching {
                getJson(
                    url = "$baseUrl/ajax/search/novels/$pathEnc?word=$enc&order=date_d&mode=$webRating&p=1&s_mode=s_tag&lang=en",
                    userAgent = DESKTOP_UA,
                )
            }.getOrNull()
        }
        val tag = async {
            runCatching {
                getJson(
                    url = "$baseUrl/ajax/search/tags/$pathEnc?lang=$webLang",
                    userAgent = DESKTOP_UA,
                )
            }.getOrNull()
        }
        val (artCode, artBody) = art.await() ?: (-1 to "")
        val (novelCode, novelBody) = novel.await() ?: (-1 to "")
        val tagPair = tag.await()
        if (artCode != 200 && novelCode != 200 && tagPair?.first != 200) return@coroutineScope null
        parseWebTagMetadata(
            word = word,
            artCode = artCode,
            artBody = artBody,
            novelCode = novelCode,
            novelBody = novelBody,
            tagPair = tagPair,
            throwOnTagRateLimit = false,
            lang = webLang,
        )
    }

    private fun parseWebTagMetadata(
        word: String,
        artCode: Int,
        artBody: String,
        novelCode: Int,
        novelBody: String,
        tagPair: Pair<Int, String>?,
        throwOnTagRateLimit: Boolean,
        lang: String = "zh",
    ): TagMetadata {
        val illustTotal = if (artCode == 200) parseSearchTotal(artBody, "illustManga") else 0
        val novelTotal = if (novelCode == 200) parseSearchTotal(novelBody, "novel") else 0
        val english = (if (artCode == 200) parseTagEnglishTranslation(artBody, word) else null)
            ?: (if (novelCode == 200) parseTagEnglishTranslation(novelBody, word) else null)
        val tagBodyOk = if (tagPair != null) {
            val (tagCode, body) = tagPair
            if (throwOnTagRateLimit && tagCode == 429) throw PixivException("HTTP 429", 429)
            if (tagCode == 200) body else null
        } else {
            null
        }
        val officialCoverUrl = parseTagOfficialCover(
            tagBody = tagBodyOk,
            artBody = if (artCode == 200) artBody else null,
        )
        val encyclopedia = tagBodyOk?.let { parseTagEncyclopedia(word, it, lang) }
        return TagMetadata(
            tag = word,
            englishName = english ?: encyclopedia?.englishName,
            illustTotal = illustTotal,
            novelTotal = novelTotal,
            officialCoverUrl = officialCoverUrl ?: encyclopedia?.officialCoverUrl,
            translatedName = encyclopedia?.translatedName,
            localizedNames = encyclopedia?.localizedNames.orEmpty(),
            romaji = encyclopedia?.romaji,
            pixpediaTag = encyclopedia?.pixpediaTag,
            pixpediaAbstract = encyclopedia?.pixpediaAbstract,
            pixpediaParentTag = encyclopedia?.pixpediaParentTag,
            pixpediaRelatedTags = encyclopedia?.pixpediaRelatedTags.orEmpty(),
            pixpediaDisambiguationTags = encyclopedia?.pixpediaDisambiguationTags.orEmpty(),
            pixpediaKind = encyclopedia?.pixpediaKind ?: TagEncyclopediaKind.NORMAL,
            pixpediaRedirectTarget = encyclopedia?.pixpediaRedirectTarget,
            pixpediaUrl = encyclopedia?.pixpediaUrl,
        )
    }

    /**
     * Searches creators by nickname (`/ajax/search/users`).
     *
     * Pixiv refuses anonymous user searches with HTTP 400; when that happens,
     * [UserSearchResult.requiresLogin] is returned so the UI can guide the user
     * instead of showing a generic failure.
     */
    suspend fun searchUsers(nick: String, page: Int = 1): UserSearchResult = withContext(Dispatchers.IO) {
        if (nick.isBlank()) return@withContext UserSearchResult(emptyList())
        if (useAppApi()) return@withContext appApi.searchUsers(nick, page)
        val enc = URLEncoder.encode(nick, "UTF-8")
        val (code, body) = getJson(
            "$baseUrl/ajax/search/users?nick=$enc&s_mode=s_usr&i=1&p=$page&lang=zh",
        )
        if (code == 400 || code == 401 || code == 403) {
            return@withContext UserSearchResult(emptyList(), requiresLogin = true)
        }
        if (code != 200) throw PixivException("HTTP $code", code)
        val root = JSONObject(body)
        if (root.optBoolean("error")) return@withContext UserSearchResult(emptyList())
        val payload = root.optJSONObject("body") ?: return@withContext UserSearchResult(emptyList())
        val arr = payload.optJSONObject("user")?.optJSONArray("data")
            ?: payload.optJSONArray("users")
            ?: return@withContext UserSearchResult(emptyList())
        val users = buildList {
            for (i in 0 until arr.length()) {
                val u = arr.optJSONObject(i) ?: continue
                val uid = u.optString("userId").ifEmpty { u.optString("id") }
                if (uid.isEmpty()) continue
                val worksArr = u.optJSONArray("recentWorks") ?: u.optJSONArray("illusts")
                val previews = buildList {
                    if (worksArr != null) {
                        for (j in 0 until minOf(worksArr.length(), 3)) {
                            val w = worksArr.optJSONObject(j) ?: continue
                            val item = parseThumbIllust(w)
                            if (item.id.isNotEmpty()) add(item)
                        }
                    }
                }
                add(
                    UserSearchItem(
                        userId = uid,
                        userName = u.optString("userName").ifEmpty { u.optString("name") },
                        avatarUrl = u.optString("profileImg").ifEmpty { u.optString("imageBig") },
                        comment = plainSnippet(u.optString("comment")),
                        recentWorks = previews,
                    ),
                )
            }
        }
        UserSearchResult(users = users)
    }

    // ----------------------------------------------------------------- series

    /**
     * Series listings are memoised.
     *
     * A listing cannot be fetched in one request — it is rebuilt by walking
     * `prev`/`next`, which is sequential and therefore slow. Caching turns
     * re-entering a series from several seconds into instant.
     */
    private data class CachedAutocompleteEntry(
        val items: List<TagSuggestion>,
        val expiresAtMs: Long,
    )

    private val autocompleteCache = object : LinkedHashMap<String, CachedAutocompleteEntry>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedAutocompleteEntry>?): Boolean =
            size > AUTOCOMPLETE_CACHE_MAX
    }

    private data class CachedTagCoverEntry(
        val url: String,
        val expiresAtMs: Long,
    )

    private val tagCoverCache = object : LinkedHashMap<String, CachedTagCoverEntry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedTagCoverEntry>?): Boolean =
            size > TAG_COVER_CACHE_MAX
    }

    private data class CachedTagSuggestionEntry(
        val metadata: TagMetadata?,
        val expiresAtMs: Long,
    )

    private data class TagSuggestionKey(
        val owner: String?,
        val useAppApi: Boolean,
        val hasCookie: Boolean,
        val rating: SearchRatingFilter,
        val tag: String,
    )

    private class TagSuggestionRequest(
        val result: Deferred<TagMetadata?>,
        val cover: Deferred<String?>,
        var readers: Int = 0,
    )

    private val tagSuggestionScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tagSuggestionRequests = HashMap<TagSuggestionKey, TagSuggestionRequest>()
    private val tagSuggestionCache = object : LinkedHashMap<TagSuggestionKey, CachedTagSuggestionEntry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<TagSuggestionKey, CachedTagSuggestionEntry>?): Boolean =
            size > TAG_COVER_CACHE_MAX
    }

    private val seriesCache = LinkedHashMap<String, List<SeriesLink>>()
    private val seriesMetaCache = HashMap<String, NovelSeries>()
    private val seriesDetailCache = HashMap<String, SeriesDetail>()

    private fun String?.cleanSeriesUrl(): String =
        this?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }.orEmpty()

    private fun seriesKey(seriesId: String, isNovel: Boolean): String =
        (if (isNovel) "n:" else "i:") + seriesId

    /** Unified series metadata for both manga/illust and novel series. */
    suspend fun seriesDetail(
        isNovel: Boolean,
        seriesId: String,
        forceRefresh: Boolean = false,
    ): SeriesDetail? = withContext(Dispatchers.IO) {
        if (!isValidPathId(seriesId)) return@withContext null
        val key = seriesKey(seriesId, isNovel)
        if (!forceRefresh) {
            synchronized(seriesDetailCache) { seriesDetailCache[key] }?.let { return@withContext it }
        }
        val result = if (isNovel) {
            if (useAppApi()) {
                appApi.novelSeriesDetail(seriesId)
            } else {
                novelSeries(seriesId)?.let { meta ->
                    SeriesDetail(
                        id = meta.id,
                        kind = "novel",
                        title = meta.title,
                        caption = meta.caption,
                        coverUrl = meta.coverUrl,
                        authorId = meta.userId,
                        authorName = meta.userName,
                        authorAvatarUrl = meta.userAvatarUrl,
                        total = meta.total,
                        isConcluded = meta.isConcluded,
                        isWatched = meta.isWatched,
                        totalCharacterCount = meta.totalCharacterCount,
                        officialTranslation = meta.officialTranslation,
                    )
                }
            }
        } else {
            if (useAppApi()) {
                appApi.illustSeriesDetail(seriesId, forceRefresh = forceRefresh)
            } else {
                fetchWebIllustSeriesDetail(seriesId)
            }
        } ?: return@withContext null
        synchronized(seriesDetailCache) { seriesDetailCache[key] = result }
        result
    }

    private suspend fun fetchWebIllustSeriesDetail(seriesId: String): SeriesDetail? {
        val (code, body) = getJson("$baseUrl/ajax/series/$seriesId?lang=zh")
        if (code != 200) return null
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return null
        if (json.optBoolean("error")) return null
        val b = json.optJSONObject("body") ?: return null
        val seriesArr = b.optJSONArray("illustSeries")
        val targetSeries = if (seriesArr != null) {
            var matched: JSONObject? = null
            for (i in 0 until seriesArr.length()) {
                val obj = seriesArr.optJSONObject(i) ?: continue
                if (obj.optString("id") == seriesId) {
                    matched = obj
                    break
                }
            }
            matched ?: seriesArr.optJSONObject(0)
        } else {
            b.optJSONObject("page")?.optJSONObject("series")
                ?: b.optJSONObject("illustSeries")
        } ?: return null

        val userId = targetSeries.optString("userId").cleanSeriesUrl()
        val usersArr = b.optJSONArray("users")
        var authorName = targetSeries.optString("userName").cleanSeriesUrl()
        var authorAvatar = ""
        if (usersArr != null) {
            for (i in 0 until usersArr.length()) {
                val u = usersArr.optJSONObject(i) ?: continue
                if (u.optString("userId") == userId || u.optString("id") == userId) {
                    if (authorName.isEmpty()) authorName = u.optString("name").cleanSeriesUrl()
                    authorAvatar = u.optString("imageBig").cleanSeriesUrl()
                        .ifEmpty { u.optString("image").cleanSeriesUrl() }
                    break
                }
            }
        }
        val coverUrls = targetSeries.optJSONObject("cover")?.optJSONObject("urls")
        val coverUrl = targetSeries.optString("coverImage").cleanSeriesUrl()
            .ifEmpty { coverUrls?.optString("medium").cleanSeriesUrl() }
            .ifEmpty { coverUrls?.optString("original").cleanSeriesUrl() }
            .ifEmpty { coverUrls?.optString("480mw").cleanSeriesUrl() }
            .ifEmpty { targetSeries.optString("url").cleanSeriesUrl() }
        return SeriesDetail(
            id = targetSeries.optString("id").ifEmpty { seriesId },
            kind = "manga",
            title = targetSeries.optString("title"),
            caption = targetSeries.optString("description").ifEmpty { targetSeries.optString("caption") },
            coverUrl = coverUrl,
            authorId = userId,
            authorName = authorName,
            authorAvatarUrl = authorAvatar,
            total = targetSeries.optInt("total", targetSeries.optInt("publishedContentCount", 0)),
            isConcluded = false,
            isWatched = targetSeries.optBoolean("isWatched", false),
            createDate = targetSeries.optString("createDate").cleanSeriesUrl(),
            officialTranslation = parseWorkOfficialTranslation(targetSeries),
        )
    }

    /** Novel series metadata; this endpoint answers without a session. */
    suspend fun novelSeries(seriesId: String): NovelSeries? = withContext(Dispatchers.IO) {
        if (!isValidPathId(seriesId)) return@withContext null
        synchronized(seriesMetaCache) { seriesMetaCache[seriesId] }?.let { return@withContext it }
        if (useAppApi()) {
            val result = appApi.novelSeries(seriesId) ?: return@withContext null
            synchronized(seriesMetaCache) { seriesMetaCache[seriesId] = result }
            return@withContext result
        }

        val (code, body) = getJson("$baseUrl/ajax/novel/series/$seriesId?lang=zh")
        if (code != 200) return@withContext null
        val json = JSONObject(body)
        if (json.optBoolean("error")) return@withContext null
        val b = json.optJSONObject("body") ?: return@withContext null
        val published = b.optInt("publishedContentCount")
        val coverObj = b.optJSONObject("cover")
        val coverUrls = coverObj?.optJSONObject("urls")
        val coverUrl = coverUrls?.optString("medium").cleanSeriesUrl()
            .ifEmpty { coverUrls?.optString("original").cleanSeriesUrl() }
            .ifEmpty { coverUrls?.optString("480mw").cleanSeriesUrl() }
            .ifEmpty { coverUrls?.optString("240mw").cleanSeriesUrl() }
            .ifEmpty { coverObj?.optString("url").cleanSeriesUrl() }
        val result = NovelSeries(
            id = b.optString("id").ifEmpty { seriesId },
            title = b.optString("title"),
            userId = b.optString("userId"),
            userName = b.optString("userName"),
            caption = b.optString("caption"),
            coverUrl = coverUrl,
            total = if (published > 0) published else b.optInt("total"),
            isConcluded = b.optBoolean("isConcluded"),
            isWatched = b.optBoolean("isWatched", false),
            userAvatarUrl = b.optString("profileImageUrl").cleanSeriesUrl(),
            totalCharacterCount = b.optInt("publishedTotalCharacterCount", b.optInt("totalCharacters", 0)),
            officialTranslation = parseWorkOfficialTranslation(b),
        )
        synchronized(seriesMetaCache) { seriesMetaCache[seriesId] = result }
        result
    }

    /** Adds or removes a novel series from Pixiv's watchlist via CSRF POST. */
    suspend fun watchNovelSeries(seriesId: String, watch: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (!isValidPathId(seriesId)) return@withContext false
        if (useAppApi()) {
            val ok = appApi.watchNovelSeries(seriesId, watch)
            if (ok) {
                synchronized(seriesMetaCache) {
                    seriesMetaCache[seriesId]?.let { existing ->
                        seriesMetaCache[seriesId] = existing.copy(isWatched = watch)
                    }
                }
                synchronized(seriesDetailCache) {
                    val key = seriesKey(seriesId, isNovel = true)
                    seriesDetailCache[key]?.let { existing ->
                        seriesDetailCache[key] = existing.copy(isWatched = watch)
                    }
                }
            }
            return@withContext ok
        }
        val action = if (watch) "add" else "delete"
        val (code, body) = postWithCsrf(
            url = "$baseUrl/ajax/novel/series/$seriesId/watch_list/$action",
            referer = "$baseUrl/novel/series/$seriesId",
        ) {
            "{}".toRequestBody("application/json; charset=utf-8".toMediaType())
        }
        logApi("watchNovelSeries($seriesId, watch=$watch) -> HTTP $code")
        if (code == 429) throw PixivException("HTTP 429", 429)
        if (code !in 200..299) return@withContext false
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return@withContext false
        val ok = !json.optBoolean("error", true)
        if (ok) {
            synchronized(seriesMetaCache) {
                seriesMetaCache[seriesId]?.let { existing ->
                    seriesMetaCache[seriesId] = existing.copy(isWatched = watch)
                }
            }
            synchronized(seriesDetailCache) {
                val key = seriesKey(seriesId, isNovel = true)
                seriesDetailCache[key]?.let { existing ->
                    seriesDetailCache[key] = existing.copy(isWatched = watch)
                }
            }
        }
        ok
    }

    /** Adds or removes a manga series from Pixiv's watchlist. */
    suspend fun watchMangaSeries(seriesId: String, watch: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (!isValidPathId(seriesId)) return@withContext false
        if (useAppApi()) {
            val ok = appApi.watchMangaSeries(seriesId, watch)
            if (ok) {
                synchronized(seriesDetailCache) {
                    val key = seriesKey(seriesId, isNovel = false)
                    seriesDetailCache[key]?.let { existing ->
                        seriesDetailCache[key] = existing.copy(isWatched = watch)
                    }
                }
            }
            return@withContext ok
        }
        val action = if (watch) "add" else "delete"
        val (code, body) = postWithCsrf(
            url = "$baseUrl/ajax/illust/series/$seriesId/watch_list/$action",
            referer = "$baseUrl/user/0/series/$seriesId",
        ) {
            "{}".toRequestBody("application/json; charset=utf-8".toMediaType())
        }
        logApi("watchMangaSeries($seriesId, watch=$watch) -> HTTP $code")
        if (code == 429) throw PixivException("HTTP 429", 429)
        if (code !in 200..299) return@withContext false
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return@withContext false
        val ok = !json.optBoolean("error", true)
        if (ok) {
            synchronized(seriesDetailCache) {
                val key = seriesKey(seriesId, isNovel = false)
                seriesDetailCache[key]?.let { existing ->
                    seriesDetailCache[key] = existing.copy(isWatched = watch)
                }
            }
        }
        ok
    }

    /**
     * Rebuilds a series listing by walking its `prev`/`next` links.
     *
     * Pixiv exposes no list endpoint for a series — the artwork one 404s and the
     * novel one returns metadata only — but every entry's `seriesNavData` points
     * at its neighbours, so the list is assembled one step at a time.
     * [onProgress] fires after each step so the UI can fill in progressively, and
     * [cap] bounds how many requests a deep series can cost.
     */
    /**
     * Novel-series contents in one request. Unlike [seriesEpisodes], this does
     * not download each novel body: the endpoint returns lightweight covers and
     * the `page.seriesContents` order for the whole batch.
     */
    suspend fun novelSeriesContent(
        seriesId: String,
        limit: Int = 30,
        lastOrder: Int = 0,
    ): SeriesContent? = withContext(Dispatchers.IO) {
        if (!isValidPathId(seriesId)) return@withContext null
        if (useAppApi()) return@withContext appApi.novelSeriesContent(seriesId, lastOrder)
        val (code, body) = getJson(
            "$baseUrl/ajax/novel/series_content/$seriesId" +
                "?limit=$limit&last_order=$lastOrder&order_by=asc&lang=zh",
        )
        if (code == 404) return@withContext null
        if (code != 200) throw PixivException("HTTP $code", code)
        val json = JSONObject(body)
        if (json.optBoolean("error")) return@withContext null
        val payload = json.optJSONObject("body") ?: return@withContext null
        val meta = payload.optJSONObject("page")?.optJSONArray("seriesContents")
        val works = payload.optJSONObject("thumbnails")?.optJSONArray("novel")

        val byId = HashMap<String, JSONObject>()
        if (works != null) {
            for (i in 0 until works.length()) {
                val work = works.optJSONObject(i) ?: continue
                val workId = work.optString("id")
                if (workId.isNotEmpty()) byId[workId] = work
            }
        }

        val allIds = LinkedHashSet<String>(byId.keys)
        val episodes = ArrayList<SeriesLink>()
        if (meta != null) {
            for (i in 0 until meta.length()) {
                val entry = meta.optJSONObject(i) ?: continue
                val id = entry.optString("id")
                if (id.isEmpty()) continue
                allIds.add(id)
                val work = byId[id] ?: continue
                val order = work.optInt(
                    "seriesContentOrder",
                    entry.optJSONObject("series")?.optInt("contentOrder") ?: (i + 1),
                )
                episodes.add(
                    SeriesLink(
                        id = id,
                        title = work.optString("title"),
                        order = order,
                        available = true,
                        thumbUrl = work.optString("url"),
                        userName = work.optString("userName"),
                        illustType = -1,
                        pageCount = 0,
                        officialTitleTranslation = parseWorkOfficialTranslation(work)?.title,
                    ),
                )
            }
        }
        SeriesContent(
            episodes = episodes.sortedBy { it.order },
            allIds = allIds,
        )
    }

    /** Loads all episodes of a novel series cleanly across pagination boundaries. */
    suspend fun novelSeriesAllEpisodes(seriesId: String): List<SeriesLink> = withContext(Dispatchers.IO) {
        if (!isValidPathId(seriesId)) return@withContext emptyList()
        if (useAppApi()) return@withContext appApi.novelSeriesAllEpisodes(seriesId)

        val collected = ArrayList<SeriesLink>()
        val seenIds = HashSet<String>()
        var lastOrder = 0
        repeat(15) {
            val page = novelSeriesContent(seriesId = seriesId, limit = 30, lastOrder = lastOrder) ?: return@repeat
            val fresh = page.episodes.filter { seenIds.add(it.id) }
            if (fresh.isEmpty()) return@withContext collected.sortedBy { it.order }
            collected.addAll(fresh)
            if (page.episodes.size < 30) return@withContext collected.sortedBy { it.order }
            lastOrder = collected.maxOf { it.order }
        }
        collected.sortedBy { it.order }
    }

    suspend fun seriesEpisodes(
        seriesId: String,
        startId: String,
        isNovel: Boolean,
        cap: Int = 20,
        onProgress: (List<SeriesLink>) -> Unit = {},
    ): List<SeriesLink> {
        val key = seriesKey(seriesId, isNovel)
        synchronized(seriesCache) { seriesCache[key] }?.takeIf { it.isNotEmpty() }?.let { cached ->
            onProgress(cached)
            return cached
        }
        if (useAppApi() && !isNovel) {
            val direct = appApi.illustSeriesEpisodes(seriesId)
            if (direct.isNotEmpty()) {
                synchronized(seriesCache) { seriesCache[key] = direct }
                onProgress(direct)
                return direct
            }
        }

        val startWork = seriesWork(startId, isNovel) ?: return emptyList()
        val startNav = startWork.series ?: return emptyList()
        val startTitle = startWork.title.ifEmpty { startId }

        val visited = HashSet<String>().apply { add(startId) }
        val before = ArrayList<SeriesLink>()
        val after = ArrayList<SeriesLink>()
        val me = SeriesLink(
            id = startId,
            title = startTitle,
            order = startNav.order,
            available = true,
            thumbUrl = startWork.thumbUrl,
            userName = startWork.userName,
            illustType = startWork.illustType,
            pageCount = startWork.pageCount,
            officialTitleTranslation = startWork.officialTitleTranslation,
        )

        fun emit() = onProgress(before.asReversed().toList() + me + after)

        var cursor = startNav.prev?.takeIf { it.available }
        while (cursor != null && visited.size < cap) {
            if (!visited.add(cursor.id)) break
            val work = seriesWork(cursor.id, isNovel) ?: break
            val nav = work.series ?: break
            before.add(
                SeriesLink(
                    id = cursor.id,
                    title = cursor.title.ifEmpty { work.title },
                    order = cursor.order,
                    available = true,
                    thumbUrl = work.thumbUrl,
                    userName = work.userName,
                    illustType = work.illustType,
                    pageCount = work.pageCount,
                    officialTitleTranslation = work.officialTitleTranslation,
                ),
            )
            emit()
            cursor = nav.prev?.takeIf { it.available }
        }

        cursor = startNav.next?.takeIf { it.available }
        while (cursor != null && visited.size < cap) {
            if (!visited.add(cursor.id)) break
            val work = seriesWork(cursor.id, isNovel) ?: break
            val nav = work.series ?: break
            after.add(
                SeriesLink(
                    id = cursor.id,
                    title = cursor.title.ifEmpty { work.title },
                    order = cursor.order,
                    available = true,
                    thumbUrl = work.thumbUrl,
                    userName = work.userName,
                    illustType = work.illustType,
                    pageCount = work.pageCount,
                    officialTitleTranslation = work.officialTitleTranslation,
                ),
            )
            emit()
            cursor = nav.next?.takeIf { it.available }
        }

        val listing = before.asReversed().toList() + me + after
        if (listing.isNotEmpty()) {
            synchronized(seriesCache) {
                seriesCache.remove(key)
                seriesCache[key] = listing
                while (seriesCache.size > SERIES_CACHE_MAX) {
                    val oldest = seriesCache.keys.firstOrNull() ?: break
                    seriesCache.remove(oldest)
                }
            }
        }
        return listing
    }

    /**
     * Walks the `next` chain starting after [fromId], returning up to [count]
     * episodes. Used by the series page to append beyond the first page instead
     * of stopping at the initial cap.
     */
    suspend fun seriesMore(fromId: String, isNovel: Boolean, count: Int): List<SeriesLink> {
        val out = ArrayList<SeriesLink>()
        val visited = HashSet<String>().apply { add(fromId) }
        var cursor = seriesWork(fromId, isNovel)?.series?.next?.takeIf { it.available }
        while (cursor != null && out.size < count) {
            if (!visited.add(cursor.id)) break
            val work = seriesWork(cursor.id, isNovel) ?: break
            val nav = work.series ?: break
            out.add(
                SeriesLink(
                    id = cursor.id,
                    title = cursor.title.ifEmpty { work.title },
                    order = cursor.order,
                    available = true,
                    thumbUrl = work.thumbUrl,
                    userName = work.userName,
                    illustType = work.illustType,
                    pageCount = work.pageCount,
                ),
            )
            cursor = nav.next?.takeIf { it.available }
        }
        return out
    }

    /** Everything the series list needs, from the single detail request per episode. */
    private data class SeriesWork(
        val title: String,
        val thumbUrl: String,
        val userName: String,
        val illustType: Int,
        val pageCount: Int,
        val series: SeriesNav?,
        val officialTitleTranslation: OfficialTextTranslation? = null,
    )

    private suspend fun seriesWork(id: String, isNovel: Boolean): SeriesWork? =
        if (isNovel) {
            novel(id)?.let {
                SeriesWork(it.title, it.coverUrl, it.userName, -1, 0, it.series, it.officialTranslation?.title)
            }
        } else {
            illust(id)?.let {
                SeriesWork(it.title, it.thumbUrl, it.userName, it.illustType, it.pageCount, it.series, it.officialTranslation?.title)
            }
        }
    /** Drops cached series listings, e.g. after signing in or out. */
    fun clearSeriesCache() {
        synchronized(bookmarkCounts) { bookmarkCounts.clear() }
        synchronized(seriesCache) { seriesCache.clear() }
        synchronized(seriesMetaCache) { seriesMetaCache.clear() }
        synchronized(seriesDetailCache) { seriesDetailCache.clear() }
        synchronized(autocompleteCache) { autocompleteCache.clear() }
        synchronized(tagCoverCache) { tagCoverCache.clear() }
        val pendingPreviews = synchronized(tagSuggestionCache) {
            tagSuggestionCache.clear()
            tagSuggestionRequests.values.toList().also { tagSuggestionRequests.clear() }
        }
        pendingPreviews.forEach { it.result.cancel() }
        webRateLimitUntilMs = 0L
        appApi.clearSessionCaches()
    }

    private fun parseArtworkSearch(
        body: String,
        limit: Int,
        sectionKey: String = "illustManga",
    ): List<SearchItem> {
        val json = JSONObject(body)
        if (json.optBoolean("error")) return emptyList()
        val data = json.optJSONObject("body")
            ?.optJSONObject(sectionKey)
            ?.optJSONArray("data") ?: return emptyList()

        return buildList {
            for (i in 0 until minOf(data.length(), limit)) {
                val o = data.optJSONObject(i) ?: continue
                val id = o.optString("id")
                if (id.isEmpty()) continue
                val thumb = o.optString("url")
                add(
                    SearchItem(
                        id = id,
                        // illustType: 0 = illustration, 1 = manga, 2 = ugoira.
                        category = if (o.optInt("illustType") == 1) {
                            SearchCategory.MANGA
                        } else {
                            SearchCategory.ILLUST
                        },
                        title = o.optString("title"),
                        thumbUrl = thumb,
                        fullUrl = uncropThumb(thumb),
                        userId = o.optString("userId"),
                        userName = o.optString("userName"),
                        xRestrict = o.optInt("xRestrict", 0),
                        width = o.optInt("width"),
                        height = o.optInt("height"),
                        pageCount = o.optInt("pageCount", 1),
                        textCount = 0,
                        tags = stringArray(o.optJSONArray("tags")),
                        seriesTitle = null,
                        aiType = o.optInt("aiType", 0),
                        bookmarkCount = if (o.has("bookmarkCount")) o.optInt("bookmarkCount", -1) else -1,
                        isBookmarked = !o.isNull("bookmarkData"),
                        createDate = o.optString("createDate"),
                        userAvatarUrl = o.optString("profileImageUrl"),
                    ),
                )
            }
        }
    }

    private fun parseNovelSearch(body: String, limit: Int): List<SearchItem> {
        val json = JSONObject(body)
        if (json.optBoolean("error")) return emptyList()
        val data = json.optJSONObject("body")
            ?.optJSONObject("novel")
            ?.optJSONArray("data") ?: return emptyList()

        return buildList {
            for (i in 0 until minOf(data.length(), limit)) {
                val o = data.optJSONObject(i) ?: continue
                val id = o.optString("id")
                if (id.isEmpty()) continue
                val thumb = o.optString("url")
                add(
                    SearchItem(
                        id = id,
                        category = SearchCategory.NOVEL,
                        title = o.optString("title"),
                        thumbUrl = thumb,
                        fullUrl = uncropThumb(thumb),
                        userId = o.optString("userId"),
                        userName = o.optString("userName"),
                        xRestrict = o.optInt("xRestrict", 0),
                        width = 0,
                        height = 0,
                        pageCount = 1,
                        textCount = o.optInt("textCount"),
                        tags = stringArray(o.optJSONArray("tags")),
                        seriesTitle = o.optString("seriesTitle").takeIf { it.isNotEmpty() },
                        description = plainSnippet(o.optString("description")),
                        readingTime = o.optInt("readingTime"),
                        bookmarkCount = o.optInt("bookmarkCount", -1),
                        aiType = o.optInt("aiType", 0),
                    ),
                )
            }
        }
    }

    private fun parseSearchTotal(body: String, sectionKey: String): Int {
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return 0
        if (json.optBoolean("error")) return 0
        return json.optJSONObject("body")
            ?.optJSONObject(sectionKey)
            ?.optInt("total", 0)
            ?: 0
    }

    private fun mapWebTagLang(lang: String): String {
        val lower = lang.trim().lowercase()
        return when {
            lower.startsWith("zh-hk") || lower.startsWith("zh-tw") ||
                lower.startsWith("zh-mo") || lower.contains("hant") || lower == "zh_tw" -> "zh_tw"
            lower.startsWith("ja") -> "ja"
            lower.startsWith("en") -> "en"
            else -> "zh"
        }
    }

    private fun parseWebTagTranslations(tagArray: org.json.JSONArray?): Map<String, String> {
        if (tagArray == null) return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (i in 0 until tagArray.length()) {
            val obj = tagArray.optJSONObject(i) ?: continue
            val tag = obj.optString("tag").ifEmpty { obj.optString("name") }.trim()
            if (tag.isEmpty()) continue
            val translationObj = obj.optJSONObject("translation") ?: continue
            val candidate = listOf("zh", "zh_tw", "en", "ko")
                .firstNotNullOfOrNull { key ->
                    translationObj.optString(key).trim()
                        .takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) && !it.equals(tag, ignoreCase = true) }
                }
            if (candidate != null) out[tag] = candidate
        }
        return out
    }

    private fun parseTagEncyclopedia(
        word: String,
        tagBody: String,
        webLang: String,
    ): TagMetadata? {
        val json = runCatching { JSONObject(tagBody) }.getOrNull() ?: return null
        if (json.optBoolean("error")) return null
        val body = json.optJSONObject("body") ?: return null
        val translationObj = body.optJSONObject("tagTranslation")
        val langOrder = when (webLang) {
            "zh_tw" -> listOf("zh_tw", "zh", "en")
            "en" -> listOf("en", "romaji")
            "ja" -> listOf("ja", "en")
            else -> listOf("zh", "zh_tw", "en")
        }
        val entryTrans = translationObj?.let { map ->
            map.optJSONObject(word) ?: run {
                var matched: JSONObject? = null
                val keys = map.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    if (k.equals(word, ignoreCase = true)) {
                        matched = map.optJSONObject(k)
                        break
                    }
                }
                matched
            }
        }
        // translatedName may contain a fallback in a different language.
        val localizedNames = buildMap {
            for (key in listOf("zh", "zh_tw", "en", "ja")) {
                val value = entryTrans?.optString(key)?.trim().orEmpty()
                if (value.isNotEmpty() && !value.equals("null", true)) put(key, value)
            }
        }
        val englishName = entryTrans?.optString("en")?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) && !it.equals(word, ignoreCase = true) }
        val romaji = entryTrans?.optString("romaji")?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) && !it.equals(word, ignoreCase = true) }
        val translatedName = langOrder.firstNotNullOfOrNull { k ->
            entryTrans?.optString(k)?.trim()
                ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) && !it.equals(word, ignoreCase = true) }
        }

        val pix = body.optJSONObject("pixpedia")
        val pixTag = pix?.optString("tag")?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        val cover = pix?.optString("image")?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        val rawAbstract = pix?.optString("abstract").orEmpty()
        val cleanAbstract = plainSnippet(rawAbstract).takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        val parentTag = (pix?.optString("parent_tag").orEmpty()
            .ifEmpty { pix?.optString("parentTag").orEmpty() })
            .trim()
            .takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) && !it.equals(word, ignoreCase = true) }
        val siblings = stringArray(pix?.optJSONArray("siblings_tags") ?: pix?.optJSONArray("siblingsTags"))
        val children = stringArray(pix?.optJSONArray("children_tags") ?: pix?.optJSONArray("childrenTags"))
        val related = (children + siblings)
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.equals(word, ignoreCase = true) && !it.equals(parentTag, ignoreCase = true) }
            .distinctBy { it.lowercase() }
            .take(12)

        val absLower = cleanAbstract.orEmpty().lowercase()
        val isDisambiguation = (pixTag?.contains("曖昧さ回避") == true) ||
            absLower.contains("曖昧さ回避") ||
            absLower.contains("複数の意味") ||
            absLower.contains("いずれか") ||
            absLower.contains("disambiguation") ||
            absLower.contains("消歧义") ||
            absLower.contains("指代多个")

        val redirectCue = absLower.contains("表記揺れ") ||
            absLower.contains("リダイレクト") ||
            absLower.contains("への転送") ||
            absLower.contains("を参照") ||
            absLower.contains("redirect to") ||
            absLower.contains("重定向") ||
            absLower.contains("别名") ||
            (cleanAbstract?.contains("⇒") == true) ||
            (cleanAbstract?.contains("→") == true)

        val quotedCandidates = extractQuotedTagCandidates(cleanAbstract.orEmpty(), word)
        val redirectFromText = if (redirectCue) {
            Regex("[⇒→]\\s*[「『]?([^「『」』\\s。、,，；;()（）]+)[」』]?")
                .find(cleanAbstract.orEmpty())
                ?.groupValues?.getOrNull(1)
                ?.trim()
                ?.takeIf { it.isNotEmpty() && !it.equals(word, ignoreCase = true) }
                ?: quotedCandidates.firstOrNull()
                ?: parentTag
        } else {
            null
        }
        val redirectTarget = when {
            pixTag != null && !pixTag.equals(word, ignoreCase = true) && !isDisambiguation -> pixTag
            redirectFromText != null && !isDisambiguation -> redirectFromText
            else -> null
        }

        val kind = when {
            isDisambiguation -> TagEncyclopediaKind.DISAMBIGUATION
            redirectTarget != null -> TagEncyclopediaKind.REDIRECT
            else -> TagEncyclopediaKind.NORMAL
        }
        val disambiguationCandidates = if (kind == TagEncyclopediaKind.DISAMBIGUATION) {
            (children + quotedCandidates + siblings)
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.equals(word, ignoreCase = true) }
                .distinctBy { it.lowercase() }
                .take(16)
        } else {
            emptyList()
        }

        val canonicalForUrl = redirectTarget ?: pixTag ?: word
        val dicUrl = if (pix != null && (!cleanAbstract.isNullOrBlank() || pixTag != null)) {
            "https://dic.pixiv.net/a/" + URLEncoder.encode(canonicalForUrl, "UTF-8").replace("+", "%20")
        } else {
            null
        }

        return TagMetadata(
            tag = word,
            englishName = englishName,
            officialCoverUrl = cover,
            translatedName = translatedName,
            localizedNames = localizedNames,
            romaji = romaji,
            pixpediaTag = pixTag,
            pixpediaAbstract = cleanAbstract,
            pixpediaParentTag = parentTag,
            pixpediaRelatedTags = related,
            pixpediaDisambiguationTags = disambiguationCandidates,
            pixpediaKind = kind,
            pixpediaRedirectTarget = redirectTarget,
            pixpediaUrl = dicUrl,
        )
    }

    private fun extractQuotedTagCandidates(text: String, selfTag: String): List<String> {
        if (text.isBlank()) return emptyList()
        val ignored = setOf("曖昧さ回避", "表記揺れ", "リダイレクト", "ピクシブ百科事典")
        return Regex("[「『]([^「『」』]{1,40})[」』]")
            .findAll(text)
            .map { it.groupValues[1].trim() }
            .filter { it.isNotEmpty() && !it.equals(selfTag, ignoreCase = true) && it !in ignored }
            .distinctBy { it.lowercase() }
            .toList()
    }

    private fun parseTagEnglishTranslation(body: String, word: String): String? {
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return null
        if (json.optBoolean("error")) return null
        val translations = json.optJSONObject("body")?.optJSONObject("tagTranslation") ?: return null
        val entry = translations.optJSONObject(word) ?: run {
            var matched: JSONObject? = null
            val keys = translations.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (key.equals(word, ignoreCase = true)) {
                    matched = translations.optJSONObject(key)
                    break
                }
            }
            matched
        } ?: return null
        val en = entry.optString("en").trim()
        return en.takeIf { it.isNotEmpty() && !it.equals(word, ignoreCase = true) }
    }

    private fun parseTagOfficialCover(tagBody: String?, artBody: String? = null): String? {
        if (!tagBody.isNullOrBlank()) {
            val json = runCatching { JSONObject(tagBody) }.getOrNull()
            if (json != null && !json.optBoolean("error")) {
                val pixpediaCover = json.optJSONObject("body")
                    ?.optJSONObject("pixpedia")
                    ?.optString("image")
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
                if (pixpediaCover != null) return pixpediaCover
            }
        }
        if (!artBody.isNullOrBlank()) {
            val json = runCatching { JSONObject(artBody) }.getOrNull()
            val popular = if (json != null && !json.optBoolean("error")) {
                json.optJSONObject("body")?.optJSONObject("popular")
            } else {
                null
            }
            val candidate = popular?.optJSONArray("permanent")?.optJSONObject(0)?.optString("url")
                ?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
                ?: popular?.optJSONArray("recent")?.optJSONObject(0)?.optString("url")
                    ?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            if (candidate != null) return candidate
        }
        return null
    }

    private fun plainSnippet(raw: String): String {
        if (raw.isBlank()) return ""
        return raw
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<[^>]+>"), "")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun stringArray(array: org.json.JSONArray?): List<String> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val value = array.optString(i)
                if (value.isNotEmpty()) add(value)
            }
        }
    }

    private val noRedirectClient: OkHttpClient by lazy {
        client.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    /**
     * Resolves a `https://pixiv.me/...` short link by inspecting redirect hops
     * without attaching Pixiv cookies or leaking headers, returning the first
     * non-short-link destination URL if any.
     */
    suspend fun resolvePixivShortUrl(shortUrl: String): String? = withContext(Dispatchers.IO) {
        var current = shortUrl.toHttpUrlOrNull() ?: return@withContext null
        val initialHost = current.host.lowercase()
        val isPixivMe = initialHost == "pixiv.me" || initialHost == "www.pixiv.me"
        val isTestHost = allowLoopbackTestHost && baseHost != null && initialHost == baseHost
        if (!isPixivMe && !isTestHost) return@withContext null
        if (!current.isHttps && !isTestHost) return@withContext null

        repeat(5) {
            val headReq = Request.Builder().url(current).head().build()
            var code: Int
            var location: String?
            noRedirectClient.newCall(headReq).await().use { response ->
                code = response.code
                location = response.header("Location")
            }

            if (code == 405 || (code in 300..399 && location.isNullOrBlank())) {
                val getReq = Request.Builder().url(current).get().build()
                noRedirectClient.newCall(getReq).await().use { response ->
                    code = response.code
                    location = response.header("Location")
                }
            }

            if (code !in 300..399 || location.isNullOrBlank()) {
                return@withContext null
            }
            val next = current.resolve(location) ?: return@withContext null
            if (!next.isHttps && !allowLoopbackTestHost) return@withContext null
            current = next
            val nextHost = current.host.lowercase()
            val stillShortLink = nextHost == "pixiv.me" || nextHost == "www.pixiv.me" ||
                (allowLoopbackTestHost && nextHost == baseHost)
            if (!stillShortLink) {
                return@withContext current.toString()
            }
        }
        null
    }

    // -------------------------------------------------------------- transport

    private suspend fun getJson(
        url: String,
        cookie: String? = null,
        userAgent: String? = null,
    ): Pair<Int, String> = get(url, "application/json", cookie, userAgent)

    private suspend fun getText(url: String, cookie: String? = null): Pair<Int, String> =
        get(url, "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8", cookie)

    private suspend fun get(
        url: String,
        accept: String,
        cookie: String?,
        userAgent: String? = null,
    ): Pair<Int, String> {
        // Two flaky behaviours observed on mobile networks:
        //  - pixiv intermittently answers 503 when busy;
        //  - a pooled keep-alive socket may be closed by the server between
        //    requests ("connection closed"), which surfaces as IOException.
        // One short retry turns both into a success instead of a hard failure.
        val isLoopback = url.startsWith("http://127.0.0.1") || url.startsWith("http://localhost")
        if (clockMillis() < webRateLimitUntilMs) return 429 to ""
        var code = -1
        var body = ""
        repeat(2) { attempt ->
            val builder = Request.Builder()
                .url(url)
                .header("Accept", accept)
                .get()
            if (cookie != null) builder.header("Cookie", cookie)
            if (userAgent != null) builder.header("User-Agent", userAgent)
            val resp = try {
                client.newCall(builder.build()).awaitHttpTextResponse()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                if (attempt == 1 || isTimeoutThrowable(e)) throw e
                delay(RETRY_DELAY_MS)
                return@repeat
            }
            code = resp.code
            body = resp.body
            if (code == 429) {
                val cooldownMs = if (isLoopback) {
                    WEB_LOOPBACK_RATE_LIMIT_COOLDOWN_MS
                } else {
                    (resp.retryAfterSeconds?.times(1000L) ?: WEB_DEFAULT_RATE_LIMIT_COOLDOWN_MS)
                        .coerceIn(WEB_MIN_RATE_LIMIT_COOLDOWN_MS, WEB_MAX_RATE_LIMIT_COOLDOWN_MS)
                }
                webRateLimitUntilMs = maxOf(webRateLimitUntilMs, clockMillis() + cooldownMs)
                return 429 to body
            }
            if (code !in 500..599) return code to body
            if (attempt == 0) delay(RETRY_DELAY_MS)
        }
        return code to body
    }
}

private val USERS_MILESTONE_REGEX = Regex("\\d+users入り$", RegexOption.IGNORE_CASE)

/** Aggregates popular topic tags from ranked items for search discovery. */
fun extractTrendingTags(
    items: List<SearchItem>,
    limit: Int = 12,
    includeAdult: Boolean = false,
): List<String> {
    if (items.isEmpty() || limit <= 0) return emptyList()
    val counts = LinkedHashMap<String, Int>()
    for (item in items) {
        if (!includeAdult && item.isAdult) continue
        for (rawTag in item.tags) {
            val tag = rawTag.trim()
            if (tag.isEmpty()) continue
            if (!includeAdult && (tag.equals("R-18", ignoreCase = true) || tag.equals("R-18G", ignoreCase = true))) {
                continue
            }
            if (USERS_MILESTONE_REGEX.containsMatchIn(tag)) continue
            counts[tag] = (counts[tag] ?: 0) + 1
        }
    }
    return counts.entries
        .sortedByDescending { it.value }
        .take(limit)
        .map { it.key }
}

/**
 * Aggregates popular tags paired with representative cover artwork thumbnails
 * from ranked items (used as the guest/web fallback for `/v1/trending-tags/illust`).
 */
fun extractTrendingTagItems(
    items: List<SearchItem>,
    limit: Int = 36,
    includeAdult: Boolean = false,
): List<TrendingTagItem> {
    if (items.isEmpty() || limit <= 0) return emptyList()
    val counts = LinkedHashMap<String, Int>()
    val candidatesByTag = LinkedHashMap<String, MutableList<SearchItem>>()
    for (item in items) {
        if (!includeAdult && item.isAdult) continue
        val seenOnWork = HashSet<String>()
        for (rawTag in item.tags) {
            val tag = rawTag.trim()
            if (tag.isEmpty()) continue
            val lower = tag.lowercase()
            if (!seenOnWork.add(lower)) continue
            if (!includeAdult && (lower == "r-18" || lower == "r-18g")) continue
            if (USERS_MILESTONE_REGEX.containsMatchIn(tag)) continue
            counts[tag] = (counts[tag] ?: 0) + 1
            if (item.thumbUrl.isNotBlank()) {
                candidatesByTag.getOrPut(tag) { mutableListOf() }.add(item)
            }
        }
    }
    val usedCovers = HashSet<String>()
    return counts.entries
        .sortedByDescending { it.value }
        .take(limit)
        .map { (tag, _) ->
            val candidates = candidatesByTag[tag].orEmpty()
            val chosen = candidates.firstOrNull { it.id !in usedCovers } ?: candidates.firstOrNull()
            if (chosen != null) usedCovers.add(chosen.id)
            TrendingTagItem(
                tag = tag,
                translatedName = "",
                thumbUrl = chosen?.thumbUrl.orEmpty(),
                illustId = chosen?.id.orEmpty(),
                xRestrict = chosen?.xRestrict ?: 0,
                aiType = chosen?.aiType ?: 0,
            )
        }
}

/** OkHttp `enqueue` bridged to coroutines so cancelled lookups abort the call. */
internal suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onResponse(call: Call, response: Response) {
            // If the lookup was cancelled meanwhile, `resume` drops the value,
            // so close the body ourselves rather than leaking the connection.
            cont.resume(response) { _, _, _ -> response.close() }
        }

        override fun onFailure(call: Call, e: IOException) {
            if (!cont.isCancelled) cont.resumeWithException(e)
        }
    })
}

internal data class HttpTextResponse(
    val code: Int,
    val body: String,
    val retryAfterSeconds: Long? = null,
)

/**
 * Reads an OkHttp call's HTTP code, Retry-After header, and full body text on OkHttp's
 * background dispatcher thread without blocking Main.
 */
internal suspend fun Call.awaitHttpTextResponse(): HttpTextResponse =
    suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onResponse(call: Call, response: Response) {
                try {
                    val code = response.code
                    val retryAfter = response.header("Retry-After")?.trim()?.toLongOrNull()?.takeIf { it >= 0L }
                    val text = response.use { it.body.string() }
                    cont.resume(HttpTextResponse(code = code, body = text, retryAfterSeconds = retryAfter)) { _, _, _ -> }
                } catch (e: Exception) {
                    if (!cont.isCancelled) cont.resumeWithException(e)
                }
            }

            override fun onFailure(call: Call, e: IOException) {
                if (!cont.isCancelled) cont.resumeWithException(e)
            }
        })
    }

internal suspend fun Call.awaitResponseText(): Pair<Int, String> {
    val resp = awaitHttpTextResponse()
    return resp.code to resp.body
}

/** Result of checking a supplemental web `PHPSESSID` against Pixiv's R-18 endpoint. */
data class WebCookieVerifyResult(
    val valid: Boolean,
    val cookieUserId: String? = null,
    val httpCode: Int = 0,
    val errorMessage: String? = null,
)

/**
 * Extracts the numeric Pixiv user ID prefix from a `PHPSESSID=<uid>_<token>` cookie,
 * returning `null` when absent or anonymous.
 */
fun extractCookieUserId(rawCookie: String): String? {
    val normalized = normalizeCookieHeader(rawCookie)
    if (normalized.isBlank()) return null
    for (part in normalized.split(';')) {
        val trimmed = part.trim()
        val eq = trimmed.indexOf('=')
        if (eq <= 0) continue
        val name = trimmed.substring(0, eq).trim()
        if (name != "PHPSESSID") continue
        val value = trimmed.substring(eq + 1).trim()
        val underscore = value.indexOf('_')
        if (underscore <= 0) continue
        val uid = value.substring(0, underscore)
        if (uid.isNotEmpty() && uid.all { it in '0'..'9' }) return uid
    }
    return null
}

/**
 * Extracts the raw `PHPSESSID` value from a normalized `Cookie` header string,
 * returning `null` when absent.
 */
fun extractPhpsessidValue(rawCookie: String): String? {
    val normalized = normalizeCookieHeader(rawCookie)
    if (normalized.isBlank()) return null
    for (part in normalized.split(';')) {
        val trimmed = part.trim()
        val eq = trimmed.indexOf('=')
        if (eq <= 0) continue
        if (trimmed.substring(0, eq).trim() == "PHPSESSID") {
            return trimmed.substring(eq + 1).trim().takeIf { it.isNotEmpty() }
        }
    }
    return null
}

/**
 * Accepts either a bare `PHPSESSID` token (`<uid>_<secret>`) or a full `Cookie` header
 * string and returns a normalized `Cookie` header value.
 */
fun normalizeManualWebCookieInput(rawInput: String): String {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty()) return ""
    return if ('=' in trimmed) {
        normalizeCookieHeader(trimmed)
    } else {
        normalizeCookieHeader("PHPSESSID=$trimmed")
    }
}
