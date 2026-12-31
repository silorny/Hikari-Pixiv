/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.net

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import moe.huiguang.pixiv.data.model.FanboxAdjacentPost
import moe.huiguang.pixiv.data.model.FanboxComment
import moe.huiguang.pixiv.data.model.FanboxCommentPage
import moe.huiguang.pixiv.data.model.FanboxCreator
import moe.huiguang.pixiv.data.model.FanboxCreatorCardMeta
import moe.huiguang.pixiv.data.model.FanboxCreatorSearchPage
import moe.huiguang.pixiv.data.model.FanboxPlan
import moe.huiguang.pixiv.data.model.FanboxPostBlock
import moe.huiguang.pixiv.data.model.FanboxPostDetail
import moe.huiguang.pixiv.data.model.FanboxPostFile
import moe.huiguang.pixiv.data.model.FanboxPostImage
import moe.huiguang.pixiv.data.model.FanboxPostPage
import moe.huiguang.pixiv.data.model.FanboxPostSummary
import moe.huiguang.pixiv.data.model.FanboxSelfUser
import moe.huiguang.pixiv.data.model.FanboxTagSuggestion
import okhttp3.ConnectionPool
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.Dispatcher
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class FanboxSessionVerifyResult(
    val valid: Boolean,
    val httpCode: Int = -1,
    val errorMessage: String = "",
)

class FanboxHttpException(
    val httpCode: Int,
    message: String,
) : IOException(message)

/**
 * Isolated HTTP client for the official FANBOX API (`https://api.fanbox.cc`).
 *
 * Security invariants:
 *  - Only attaches `Cookie: FANBOXSESSID=<value>` to `fanbox.cc` / `*.fanbox.cc` over HTTPS
 *    (or the configured loopback `baseUrl` during local unit tests).
 *  - Enforces outbound host allowlisting and cookie stripping on every network hop,
 *    including 30x redirects.
 *  - Never shares Pixiv cookies, OAuth tokens, CSRF headers, or pximg mirror rewriting.
 */
class FanboxApi(
    private val baseUrl: String = DEFAULT_BASE,
    private val sessionCookieProvider: () -> String? = { null },
    directNetwork: DirectNetworkSupport = DirectNetworkSupport { DirectNetworkConfig() },
) {
    private val normalizedBaseUrl: String = baseUrl.trimEnd('/')
    private val baseHttpUrl: HttpUrl? = normalizedBaseUrl.toHttpUrlOrNull()
    private val baseHost: String? = baseHttpUrl?.host?.let(::normalizeFanboxHost)
    private val isLocalTestBase: Boolean =
        baseHttpUrl != null &&
            baseHttpUrl.scheme == "http" &&
            (baseHost == "127.0.0.1" || baseHost == "localhost" || baseHost == "::1")

    internal var clockMillis: () -> Long = System::currentTimeMillis

    @Volatile
    var postInfoWebFallback: (suspend (postId: String) -> String?)? = null

    /** Optional non-secret diagnostic sink wired by the app layer for HTTP failure analysis. */
    @Volatile
    var debugLogger: ((String) -> Unit)? = null

    private val creatorByUserIdCache = ConcurrentHashMap<String, CachedCreatorByUserId>()
    private val recommendedCreatorsCache = ConcurrentHashMap<String, CachedRecommendedCreators>()
    private val pixivCreatorsCache = ConcurrentHashMap<String, CachedRecommendedCreators>()
    private val creatorCardMetaCache = ConcurrentHashMap<String, CachedCreatorCardMeta>()
    private val creatorRecentPostsCache = ConcurrentHashMap<String, CachedCreatorPosts>()
    private val creatorPageUrlsCache = ConcurrentHashMap<String, CachedPageUrls>()
    private val creatorPlansCache = ConcurrentHashMap<String, List<FanboxPlan>>()
    private val creatorMetaSemaphore = Semaphore(permits = 2)
    private val pixivFanboxPostsSemaphore = Semaphore(permits = 2)
    @Volatile
    private var cachedCsrfToken: CachedCsrfToken? = null
    @Volatile
    private var cachedSelfUser: CachedSelfUser? = null

    /**
     * In-memory cookie jar scoped strictly to `fanbox.cc` / `*.fanbox.cc` over HTTPS
     * (or the configured loopback test server) so Cloudflare bot-management cookies
     * (`__cf_bm`) persist across requests without ever leaking to `pximg.net` or
     * overriding the authoritative `FANBOXSESSID` from [sessionCookieProvider].
     */
    private val fanboxCookieJar = object : CookieJar {
        private val store = ConcurrentHashMap<String, ConcurrentHashMap<String, Cookie>>()

        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val host = normalizeFanboxHost(url.host)
            val allowed = (isCookieAllowedHost(host) && url.isHttps) || isSameLocalTestOrigin(url)
            if (!allowed) return
            val now = clockMillis()
            for (cookie in cookies) {
                // Never persist FANBOXSESSID in the jar; sessionCookieProvider is authoritative.
                if (cookie.name.equals(SESSION_COOKIE_NAME, ignoreCase = true)) continue
                val domain = normalizeFanboxHost(cookie.domain)
                val bucket = store.getOrPut(domain) { ConcurrentHashMap() }
                if (cookie.expiresAt <= now || cookie.value.isEmpty()) {
                    bucket.remove(cookie.name)
                } else {
                    bucket[cookie.name] = cookie
                }
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val host = normalizeFanboxHost(url.host)
            val allowed = (isCookieAllowedHost(host) && url.isHttps) || isSameLocalTestOrigin(url)
            if (!allowed) return emptyList()
            val now = clockMillis()
            val matched = ArrayList<Cookie>()
            for ((domain, bucket) in store) {
                val domainMatches = host == domain || host.endsWith(".$domain")
                if (!domainMatches) continue
                val iter = bucket.entries.iterator()
                while (iter.hasNext()) {
                    val cookie = iter.next().value
                    if (cookie.expiresAt <= now) {
                        iter.remove()
                        continue
                    }
                    if (cookie.secure && !url.isHttps && !isSameLocalTestOrigin(url)) continue
                    if (!url.encodedPath.startsWith(cookie.path)) continue
                    matched += cookie
                }
            }
            return matched
        }

        fun clear() {
            store.clear()
        }
    }

    private fun isSameLocalTestOrigin(url: HttpUrl): Boolean {
        val base = baseHttpUrl ?: return false
        return isLocalTestBase &&
            url.scheme == base.scheme &&
            normalizeFanboxHost(url.host) == baseHost &&
            url.port == base.port
    }

    private fun isApiOrigin(url: HttpUrl): Boolean {
        val host = normalizeFanboxHost(url.host)
        if (url.isHttps && host == API_HOST && url.port == 443) return true
        return isSameLocalTestOrigin(url)
    }

    val client: OkHttpClient = OkHttpClient.Builder()
        .apply { directNetwork.applyTo(this, enableImageMirror = false) }
        .cookieJar(fanboxCookieJar)
        .followRedirects(true)
        .followSslRedirects(true)
        .addInterceptor { chain ->
            val original = chain.request()
            val builder = original.newBuilder()
            if (original.header("User-Agent") == null) {
                builder.header("User-Agent", DEFAULT_USER_AGENT)
            }
            val host = normalizeFanboxHost(original.url.host)
            if (isApiOrigin(original.url)) {
                if (original.header("Origin") == null) {
                    builder.header("Origin", ORIGIN)
                }
                if (original.header("Referer") == null) {
                    builder.header("Referer", REFERER)
                }
                if (original.header("Accept") == null) {
                    builder.header("Accept", DEFAULT_ACCEPT)
                }
                if (original.header("Accept-Language") == null) {
                    builder.header("Accept-Language", DEFAULT_ACCEPT_LANGUAGE)
                }
                if (original.header("Sec-Fetch-Dest") == null) {
                    builder.header("Sec-Fetch-Dest", "empty")
                }
                if (original.header("Sec-Fetch-Mode") == null) {
                    builder.header("Sec-Fetch-Mode", "cors")
                }
                if (original.header("Sec-Fetch-Site") == null) {
                    builder.header("Sec-Fetch-Site", "same-site")
                }
            } else if (isFanboxMediaHost(host)) {
                if (original.header("Referer") == null) {
                    builder.header("Referer", REFERER)
                }
            }
            chain.proceed(builder.build())
        }
        .addNetworkInterceptor { chain ->
            val request = chain.request()
            val host = normalizeFanboxHost(request.url.host)
            val isLocalOrigin = isSameLocalTestOrigin(request.url)

            if (!isLocalOrigin && !isAllowedOutboundHost(host, request.isHttps)) {
                throw IOException("Blocked outbound FANBOX request to disallowed host: $host")
            }

            val builder = request.newBuilder()
            val skipSession = request.header("X-Fanbox-Skip-Session") == "1"
            val allowFanboxCsrf = request.header(INTERNAL_CSRF_MARKER) == "1"
            builder.removeHeader("X-Fanbox-Skip-Session")
            builder.removeHeader(INTERNAL_CSRF_MARKER)
            // Never leak Pixiv-specific credentials through the FANBOX client.
            builder.removeHeader("Authorization")
            if (!allowFanboxCsrf) {
                builder.removeHeader("X-Csrf-Token")
                builder.removeHeader("X-CSRF-Token")
            }
            builder.removeHeader("App-OS")
            builder.removeHeader("App-OS-Version")
            builder.removeHeader("App-Version")

            val allowCookie = (isCookieAllowedHost(host) && request.isHttps) || isLocalOrigin
            if (!allowCookie) {
                builder.removeHeader("Origin")
                builder.removeHeader("Cookie")
                builder.removeHeader("X-Csrf-Token")
                builder.removeHeader("X-CSRF-Token")
            } else {
                val explicitOverride = request.tag(ExplicitCookieOverride::class.java)
                val mergedHeader = mergeCookieHeader(
                    existingHeader = request.header("Cookie"),
                    extraHeader = explicitOverride?.extraCookieHeader,
                    explicitSessionRaw = explicitOverride?.sessionValue,
                    providerRaw = if (skipSession || explicitOverride != null) null else sessionCookieProvider(),
                )
                if (mergedHeader != null) {
                    builder.header("Cookie", mergedHeader)
                } else {
                    builder.removeHeader("Cookie")
                }
            }
            chain.proceed(builder.build())
        }
        .dispatcher(
            Dispatcher().apply {
                maxRequests = 32
                maxRequestsPerHost = 8
            },
        )
        .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(45, TimeUnit.SECONDS)
        .build()

    fun evictConnections() {
        client.connectionPool.evictAll()
    }

    fun clearCaches() {
        creatorByUserIdCache.clear()
        recommendedCreatorsCache.clear()
        pixivCreatorsCache.clear()
        creatorCardMetaCache.clear()
        creatorRecentPostsCache.clear()
        creatorPageUrlsCache.clear()
        creatorPlansCache.clear()
        cachedCsrfToken = null
        cachedSelfUser = null
        fanboxCookieJar.clear()
    }

    suspend fun creatorByUserId(userId: String): FanboxCreator? = withContext(Dispatchers.IO) {
        val cleanId = userId.trim()
        if (cleanId.isEmpty()) return@withContext null

        val nowMs = clockMillis()
        val cached = creatorByUserIdCache[cleanId]
        if (cached != null && nowMs < cached.expiresAtMs) {
            return@withContext cached.creator
        }

        val url = endpointUrl("creator.getByUserId", mapOf("userId" to cleanId))
        val resp = executeGet(url)
        if (resp.code == 404) {
            creatorByUserIdCache[cleanId] = CachedCreatorByUserId(null, nowMs + CREATOR_LOOKUP_CACHE_TTL_MS)
            return@withContext null
        }
        if (resp.code != 200) {
            throw IOException("FANBOX creator.getByUserId failed with HTTP ${resp.code}")
        }
        val root = parseJsonObject(resp.body)
        val bodyObj = root.optNonNullObject("body")
        val creator = bodyObj?.let(::parseCreator)?.takeIf { it.creatorId.isNotEmpty() }
        creatorByUserIdCache[cleanId] = CachedCreatorByUserId(creator, nowMs + CREATOR_LOOKUP_CACHE_TTL_MS)
        creator
    }

    suspend fun creator(creatorId: String): FanboxCreator = withContext(Dispatchers.IO) {
        val cleanId = creatorId.trim()
        require(CREATOR_ID_REGEX.matches(cleanId)) { "Invalid creatorId" }
        val url = endpointUrl("creator.get", mapOf("creatorId" to cleanId))
        val resp = executeGet(url)
        if (resp.code != 200) {
            throw IOException("FANBOX creator.get failed with HTTP ${resp.code}")
        }
        val root = parseJsonObject(resp.body)
        val bodyObj = root.optNonNullObject("body")
            ?: throw IOException("FANBOX creator.get returned empty body")
        parseCreator(bodyObj)
    }

    suspend fun plans(creatorId: String): List<FanboxPlan> = withContext(Dispatchers.IO) {
        val cleanId = creatorId.trim()
        require(CREATOR_ID_REGEX.matches(cleanId)) { "Invalid creatorId" }
        val url = endpointUrl("plan.listCreator", mapOf("creatorId" to cleanId))
        val resp = executeGet(url)
        if (resp.code != 200) {
            throw IOException("FANBOX plan.listCreator failed with HTTP ${resp.code}")
        }
        val root = parseJsonObject(resp.body)
        val array = extractBodyArray(root) ?: return@withContext emptyList()
        val out = ArrayList<FanboxPlan>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val plan = parsePlan(obj, fallbackCreatorId = cleanId)
            if (plan.id.isNotEmpty()) out += plan
        }
        creatorPlansCache[cleanId] = out
        out
    }

    suspend fun plan(creatorId: String, planId: String): FanboxPlan? = withContext(Dispatchers.IO) {
        val cleanCreator = creatorId.trim()
        val cleanPlanId = planId.trim()
        if (!CREATOR_ID_REGEX.matches(cleanCreator) || cleanPlanId.isEmpty()) return@withContext null
        creatorPlansCache[cleanCreator]?.firstOrNull { it.id == cleanPlanId }?.let { return@withContext it }
        plans(cleanCreator).firstOrNull { it.id == cleanPlanId }
    }

    suspend fun creatorPosts(
        creatorId: String,
        nextUrl: String? = null,
        limit: Int = 12,
    ): FanboxPostPage = withContext(Dispatchers.IO) {
        val cleanId = creatorId.trim()
        require(CREATOR_ID_REGEX.matches(cleanId)) { "Invalid creatorId" }
        val url = if (!nextUrl.isNullOrBlank()) {
            validateNextUrl(nextUrl)
        } else {
            endpointUrl(
                "post.listCreator",
                mapOf(
                    "creatorId" to cleanId,
                    "limit" to limit.coerceIn(1, 50).toString(),
                ),
            )
        }
        val page = fetchPostPage(url, "post.listCreator")
        if (page.nextUrl != null) return@withContext page
        // Real 2026 post.listCreator omits body.nextUrl; fall back to post.paginateCreator pageUrls.
        val pageUrls = runCatching { creatorPostPageUrls(cleanId) }
            .onFailure { if (it is CancellationException) throw it }
            .getOrElse { emptyList() }
        if (pageUrls.isEmpty()) return@withContext page
        val nextFromCursor = resolveNextPageUrl(
            pageUrls = pageUrls,
            requestedUrl = nextUrl,
            lastPostId = page.items.lastOrNull()?.id,
        )
        page.copy(nextUrl = nextFromCursor)
    }

    suspend fun creatorPostPageUrls(creatorId: String): List<String> = withContext(Dispatchers.IO) {
        val cleanId = creatorId.trim()
        require(CREATOR_ID_REGEX.matches(cleanId)) { "Invalid creatorId" }
        val nowMs = clockMillis()
        val cached = creatorPageUrlsCache[cleanId]
        if (cached != null && nowMs < cached.expiresAtMs) {
            return@withContext cached.urls
        }
        val url = endpointUrl("post.paginateCreator", mapOf("creatorId" to cleanId))
        val resp = executeGet(url)
        if (resp.code != 200) {
            return@withContext emptyList()
        }
        val root = parseJsonObject(resp.body)
        val rawBody = root.opt("body")
        val array = when (rawBody) {
            is JSONArray -> rawBody
            is JSONObject -> rawBody.optJSONArray("pageUrls") ?: rawBody.optJSONArray("items")
            else -> null
        } ?: return@withContext emptyList()
        val urls = ArrayList<String>(array.length())
        for (i in 0 until array.length()) {
            if (array.isNull(i)) continue
            val candidate = array.optString(i, "").trim()
            if (candidate.isEmpty()) continue
            val validated = runCatching { validateNextUrl(candidate) }.getOrNull() ?: continue
            urls += validated
        }
        creatorPageUrlsCache[cleanId] = CachedPageUrls(urls, nowMs + CREATOR_LOOKUP_CACHE_TTL_MS)
        urls
    }

    private fun resolveNextPageUrl(
        pageUrls: List<String>,
        requestedUrl: String?,
        lastPostId: String?,
    ): String? {
        if (pageUrls.isEmpty()) return null
        if (requestedUrl.isNullOrBlank()) {
            // Find the first page cursor after the initial page.
            if (!lastPostId.isNullOrBlank()) {
                val matchIdx = pageUrls.indexOfFirst {
                    it.toHttpUrlOrNull()?.queryParameter("maxId") == lastPostId
                }
                if (matchIdx >= 0) return pageUrls.getOrNull(matchIdx + 1)
            }
            return pageUrls.getOrNull(1)
        }
        val currentIdx = pageUrls.indexOfFirst { it == requestedUrl }
        if (currentIdx >= 0) {
            return pageUrls.getOrNull(currentIdx + 1)
        }
        val reqHttp = requestedUrl.toHttpUrlOrNull() ?: return null
        val reqFirstId = reqHttp.queryParameter("firstId")
        val reqMaxId = reqHttp.queryParameter("maxId")
        val fuzzyIdx = pageUrls.indexOfFirst { candidate ->
            val parsed = candidate.toHttpUrlOrNull() ?: return@indexOfFirst false
            (!reqFirstId.isNullOrBlank() && parsed.queryParameter("firstId") == reqFirstId) ||
                (!reqMaxId.isNullOrBlank() && parsed.queryParameter("maxId") == reqMaxId)
        }
        return if (fuzzyIdx >= 0) pageUrls.getOrNull(fuzzyIdx + 1) else null
    }

    suspend fun supportingPosts(
        nextUrl: String? = null,
        limit: Int = 12,
    ): FanboxPostPage = withContext(Dispatchers.IO) {
        val url = if (!nextUrl.isNullOrBlank()) {
            validateNextUrl(nextUrl)
        } else {
            endpointUrl("post.listSupporting", mapOf("limit" to limit.coerceIn(1, 50).toString()))
        }
        fetchPostPage(url, "post.listSupporting")
    }

    suspend fun followingPosts(
        nextUrl: String? = null,
        limit: Int = 12,
    ): FanboxPostPage = withContext(Dispatchers.IO) {
        val url = if (!nextUrl.isNullOrBlank()) {
            validateNextUrl(nextUrl)
        } else {
            endpointUrl("post.listHome", mapOf("limit" to limit.coerceIn(1, 50).toString()))
        }
        fetchPostPage(url, "post.listHome")
    }

    internal fun parsePostDetailJson(rawJson: String): FanboxPostDetail {
        val root = parseJsonObject(rawJson)
        val bodyObj = root.optNonNullObject("body")
            ?: throw IOException("FANBOX post.info returned empty body")
        val postObj = bodyObj.optNonNullObject("post") ?: bodyObj
        return parsePostDetail(postObj, fallbackAdjacentRoot = bodyObj)
    }

    suspend fun postDetail(postId: String): FanboxPostDetail = withContext(Dispatchers.IO) {
        val cleanId = postId.trim()
        require(POST_ID_REGEX.matches(cleanId)) { "Invalid postId" }
        val url = endpointUrl("post.info", mapOf("postId" to cleanId))
        val resp = executeGet(url)
        if (resp.code == 200) {
            return@withContext parsePostDetailJson(resp.body)
        }
        if (resp.code == 403) {
            debugLogger?.invoke(
                "post.info HTTP 403 postId=$cleanId hasCookie=${!sessionCookieProvider().isNullOrBlank()} " +
                    "body=${sanitizeUserFacingError(resp.body, "")}",
            )
            // If an authenticated session is blocked by a FANBOX/Cloudflare rule, probe public
            // `post.info` without FANBOXSESSID before falling back to WebView (never weakens auth:
            // server only unlocks truly public posts and still returns isRestricted=true for paid ones).
            if (!sessionCookieProvider().isNullOrBlank()) {
                val anonReq = Request.Builder()
                    .url(url)
                    .header("X-Fanbox-Skip-Session", "1")
                    .get()
                    .build()
                val anonResp = runCatching { client.newCall(anonReq).awaitHttpTextResponse() }.getOrNull()
                if (anonResp != null) {
                    debugLogger?.invoke("post.info anon retry HTTP ${anonResp.code} postId=$cleanId")
                    if (anonResp.code == 200) {
                        return@withContext parsePostDetailJson(anonResp.body)
                    }
                }
            }
            val fallback = postInfoWebFallback
            if (fallback != null) {
                val rawJson = try {
                    fallback(cleanId)
                } catch (c: CancellationException) {
                    throw c
                } catch (_: Throwable) {
                    null
                }
                if (!rawJson.isNullOrBlank()) {
                    return@withContext parsePostDetailJson(rawJson)
                }
            }
        }
        throw FanboxHttpException(
            httpCode = resp.code,
            message = "FANBOX post.info failed with HTTP ${resp.code}",
        )
    }

    suspend fun supportingCreators(): List<FanboxCreator> = withContext(Dispatchers.IO) {
        val url = endpointUrl("plan.listSupporting")
        val resp = executeGet(url)
        if (resp.code != 200) {
            throw IOException("FANBOX plan.listSupporting failed with HTTP ${resp.code}")
        }
        val root = parseJsonObject(resp.body)
        val array = extractBodyArray(root) ?: return@withContext emptyList()
        val dedup = LinkedHashMap<String, FanboxCreator>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val creator = parseCreator(obj).copy(isSupported = true)
            if (creator.creatorId.isNotEmpty() && creator.creatorId !in dedup) {
                dedup[creator.creatorId] = creator
            }
        }
        dedup.values.toList()
    }

    suspend fun followingCreators(): List<FanboxCreator> = withContext(Dispatchers.IO) {
        val url = endpointUrl("relationship.listFollowing")
        var resp = executeGet(url)
        if (resp.code == 404) {
            resp = executeGet(endpointUrl("creator.listFollowing"))
        }
        if (resp.code != 200) {
            debugLogger?.invoke("followingCreators HTTP ${resp.code} body=${sanitizeUserFacingError(resp.body, "")}")
            throw IOException("FANBOX relationship.listFollowing failed with HTTP ${resp.code}")
        }
        val root = parseJsonObject(resp.body)
        val array = extractBodyArray(root) ?: return@withContext emptyList()
        val dedup = LinkedHashMap<String, FanboxCreator>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val creator = parseCreator(obj).copy(isFollowed = true)
            if (creator.creatorId.isNotEmpty() && creator.creatorId !in dedup) {
                dedup[creator.creatorId] = creator
            }
        }
        dedup.values.toList()
    }

    suspend fun recommendedCreators(limit: Int = 12): List<FanboxCreator> = withContext(Dispatchers.IO) {
        val hasCookie = sessionCookieProvider()?.let(::normalizeSessionCookieInput).orEmpty().isNotEmpty()
        val cacheKey = if (hasCookie) "auth" else "guest"
        val nowMs = clockMillis()
        val cached = recommendedCreatorsCache[cacheKey]
        if (cached != null && nowMs < cached.expiresAtMs) {
            return@withContext cached.creators
        }

        val url = endpointUrl("creator.listRecommended", mapOf("limit" to limit.coerceIn(1, 30).toString()))
        val resp = executeGet(url)
        if (resp.code != 200) {
            throw FanboxHttpException(
                httpCode = resp.code,
                message = "FANBOX creator.listRecommended failed with HTTP ${resp.code}",
            )
        }
        val root = parseJsonObject(resp.body)
        val array = extractBodyArray(root) ?: run {
            recommendedCreatorsCache[cacheKey] = CachedRecommendedCreators(emptyList(), nowMs + CREATOR_LOOKUP_CACHE_TTL_MS)
            return@withContext emptyList()
        }
        val dedup = LinkedHashMap<String, FanboxCreator>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val creator = parseCreator(obj)
            if (creator.creatorId.isNotEmpty() && creator.creatorId !in dedup) {
                dedup[creator.creatorId] = creator
            }
        }
        val result = dedup.values.toList()
        recommendedCreatorsCache[cacheKey] = CachedRecommendedCreators(result, nowMs + CREATOR_LOOKUP_CACHE_TTL_MS)
        result
    }

    suspend fun pixivCreators(): List<FanboxCreator> = withContext(Dispatchers.IO) {
        val hasCookie = sessionCookieProvider()?.let(::normalizeSessionCookieInput).orEmpty().isNotEmpty()
        if (!hasCookie) return@withContext emptyList()
        val cacheKey = "auth"
        val nowMs = clockMillis()
        val cached = pixivCreatorsCache[cacheKey]
        if (cached != null && nowMs < cached.expiresAtMs) {
            return@withContext cached.creators
        }

        val url = endpointUrl("creator.listPixiv")
        val resp = executeGet(url)
        if (resp.code != 200) {
            debugLogger?.invoke("creator.listPixiv HTTP ${resp.code}")
            throw FanboxHttpException(
                httpCode = resp.code,
                message = "FANBOX creator.listPixiv failed with HTTP ${resp.code}",
            )
        }
        val root = parseJsonObject(resp.body)
        val array = extractBodyArray(root) ?: run {
            pixivCreatorsCache[cacheKey] = CachedRecommendedCreators(emptyList(), nowMs + CREATOR_LOOKUP_CACHE_TTL_MS)
            return@withContext emptyList()
        }
        val dedup = LinkedHashMap<String, FanboxCreator>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val creator = parseCreator(obj)
            if (creator.creatorId.isNotEmpty() && creator.creatorId !in dedup) {
                dedup[creator.creatorId] = creator
            }
        }
        val result = dedup.values.toList()
        pixivCreatorsCache[cacheKey] = CachedRecommendedCreators(result, nowMs + CREATOR_LOOKUP_CACHE_TTL_MS)
        result
    }

    suspend fun postComments(
        postId: String,
        nextUrl: String? = null,
        limit: Int = 20,
    ): FanboxCommentPage = withContext(Dispatchers.IO) {
        val cleanId = postId.trim()
        val url = if (!nextUrl.isNullOrBlank()) {
            validateNextUrl(nextUrl)
        } else {
            require(POST_ID_REGEX.matches(cleanId)) { "Invalid postId" }
            endpointUrl(
                "post.getComments",
                mapOf(
                    "postId" to cleanId,
                    "limit" to limit.coerceIn(1, 50).toString(),
                ),
            )
        }
        var resp = executeGet(url)
        if (resp.code == 403 && !sessionCookieProvider().isNullOrBlank()) {
            val anonReq = Request.Builder()
                .url(url)
                .header("X-Fanbox-Skip-Session", "1")
                .get()
                .build()
            val anonResp = runCatching { client.newCall(anonReq).awaitHttpTextResponse() }.getOrNull()
            if (anonResp != null && anonResp.code == 200) {
                resp = anonResp
            }
        }
        if (resp.code != 200) {
            throw FanboxHttpException(
                httpCode = resp.code,
                message = "FANBOX post.getComments failed with HTTP ${resp.code}",
            )
        }
        val root = parseJsonObject(resp.body)
        parseCommentPage(root)
    }

    suspend fun searchCreators(
        query: String,
        page: Int = 0,
    ): List<FanboxCreator> = searchCreatorsPage(query, page).items

    suspend fun searchCreatorsPage(
        query: String,
        page: Int = 0,
    ): FanboxCreatorSearchPage = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext FanboxCreatorSearchPage(emptyList(), null)
        val url = endpointUrl(
            "creator.search",
            mapOf(
                "q" to trimmed,
                "page" to page.coerceAtLeast(0).toString(),
            ),
        )
        var resp = executeGet(url)
        if (resp.code == 403 && !sessionCookieProvider().isNullOrBlank()) {
            val anonReq = Request.Builder()
                .url(url)
                .header("X-Fanbox-Skip-Session", "1")
                .get()
                .build()
            val anonResp = runCatching { client.newCall(anonReq).awaitHttpTextResponse() }.getOrNull()
            if (anonResp != null && anonResp.code == 200) {
                resp = anonResp
            }
        }
        if (resp.code != 200) {
            throw FanboxHttpException(
                httpCode = resp.code,
                message = "FANBOX creator.search failed with HTTP ${resp.code}",
            )
        }
        val root = parseJsonObject(resp.body)
        val array = extractBodyArray(root) ?: return@withContext FanboxCreatorSearchPage(emptyList(), null)
        val nextPage = (root.optNonNullObject("body")?.opt("nextPage") as? Number)?.toInt()
        val dedup = LinkedHashMap<String, FanboxCreator>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val creator = parseCreator(obj)
            if (creator.creatorId.isNotEmpty() && creator.creatorId !in dedup) {
                dedup[creator.creatorId] = creator
            }
        }
        FanboxCreatorSearchPage(items = dedup.values.toList(), nextPage = nextPage)
    }

    suspend fun searchTags(query: String): List<FanboxTagSuggestion> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext emptyList()
        val url = endpointUrl("tag.search", mapOf("q" to trimmed))
        var resp = executeGet(url)
        if (resp.code == 403 && !sessionCookieProvider().isNullOrBlank()) {
            val anonReq = Request.Builder()
                .url(url)
                .header("X-Fanbox-Skip-Session", "1")
                .get()
                .build()
            val anonResp = runCatching { client.newCall(anonReq).awaitHttpTextResponse() }.getOrNull()
            if (anonResp != null && anonResp.code == 200) {
                resp = anonResp
            }
        }
        if (resp.code != 200) {
            throw FanboxHttpException(
                httpCode = resp.code,
                message = "FANBOX tag.search failed with HTTP ${resp.code}",
            )
        }
        val root = parseJsonObject(resp.body)
        val array = extractBodyArray(root) ?: return@withContext emptyList()
        val out = ArrayList<FanboxTagSuggestion>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val value = obj.optNonNullString("value").ifBlank { obj.optNonNullString("tag") }
            if (value.isNotEmpty()) {
                out += FanboxTagSuggestion(value = value, count = obj.optInt("count", 0))
            }
        }
        out
    }

    suspend fun taggedPosts(
        tag: String,
        nextUrl: String? = null,
        limit: Int = 12,
    ): FanboxPostPage = withContext(Dispatchers.IO) {
        val cleanTag = tag.trim().removePrefix("#")
        val url = if (!nextUrl.isNullOrBlank()) {
            validateNextUrl(nextUrl)
        } else {
            if (cleanTag.isEmpty()) return@withContext FanboxPostPage(emptyList(), null)
            endpointUrl(
                "post.listTagged",
                mapOf(
                    "tag" to cleanTag,
                    "limit" to limit.coerceIn(1, 50).toString(),
                ),
            )
        }
        var resp = executeGet(url)
        if (resp.code == 403 && !sessionCookieProvider().isNullOrBlank()) {
            val anonReq = Request.Builder()
                .url(url)
                .header("X-Fanbox-Skip-Session", "1")
                .get()
                .build()
            val anonResp = runCatching { client.newCall(anonReq).awaitHttpTextResponse() }.getOrNull()
            if (anonResp != null && anonResp.code == 200) {
                resp = anonResp
            }
        }
        if (resp.code != 200) {
            throw FanboxHttpException(
                httpCode = resp.code,
                message = "FANBOX post.listTagged failed with HTTP ${resp.code}",
            )
        }
        parsePostPage(parseJsonObject(resp.body))
    }

    suspend fun currentUser(forceRefresh: Boolean = false): FanboxSelfUser? = withContext(Dispatchers.IO) {
        val hasCookie = sessionCookieProvider()?.let(::normalizeSessionCookieInput).orEmpty().isNotEmpty()
        if (!hasCookie) return@withContext null
        val nowMs = clockMillis()
        if (!forceRefresh) {
            val cached = cachedSelfUser
            if (cached != null && nowMs < cached.expiresAtMs) {
                return@withContext cached.user
            }
        }
        val webUrl = if (isLocalTestBase) "$normalizedBaseUrl/" else REFERER
        val request = Request.Builder()
            .url(webUrl)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Sec-Fetch-Dest", "document")
            .header("Sec-Fetch-Mode", "navigate")
            .header("Sec-Fetch-Site", "same-origin")
            .get()
            .build()
        val resp = runCatching { client.newCall(request).awaitHttpTextResponse() }
            .onFailure { if (it is CancellationException) throw it }
            .getOrNull() ?: return@withContext null
        if (resp.code != 200) return@withContext null
        val user = extractSelfUser(resp.body)
        // Also populate CSRF cache opportunistically if present in the same HTML payload.
        extractCsrfToken(resp.body)?.let { tok ->
            cachedCsrfToken = CachedCsrfToken(tok, nowMs + CREATOR_LOOKUP_CACHE_TTL_MS)
        }
        cachedSelfUser = CachedSelfUser(user, nowMs + CREATOR_LOOKUP_CACHE_TTL_MS)
        user
    }

    suspend fun fetchCsrfToken(forceRefresh: Boolean = false): String = withContext(Dispatchers.IO) {
        val nowMs = clockMillis()
        if (!forceRefresh) {
            val cached = cachedCsrfToken
            if (cached != null && nowMs < cached.expiresAtMs && cached.token.isNotBlank()) {
                return@withContext cached.token
            }
        }
        val webUrl = if (isLocalTestBase) "$normalizedBaseUrl/" else REFERER
        val request = Request.Builder()
            .url(webUrl)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Sec-Fetch-Dest", "document")
            .header("Sec-Fetch-Mode", "navigate")
            .header("Sec-Fetch-Site", "same-origin")
            .get()
            .build()
        val resp = client.newCall(request).awaitHttpTextResponse()
        if (resp.code != 200) {
            throw FanboxHttpException(
                httpCode = resp.code,
                message = "Failed to fetch FANBOX CSRF token (HTTP ${resp.code})",
            )
        }
        val token = extractCsrfToken(resp.body)
            ?: throw IOException("FANBOX CSRF token not found")
        cachedCsrfToken = CachedCsrfToken(token, nowMs + CREATOR_LOOKUP_CACHE_TTL_MS)
        token
    }

    suspend fun likePost(postId: String): Unit = withContext(Dispatchers.IO) {
        val cleanId = postId.trim()
        require(POST_ID_REGEX.matches(cleanId)) { "Invalid postId" }
        val payload = JSONObject().put("postId", cleanId).toString()
        executeAuthorizedPost("post.likePost", payload)
    }

    suspend fun addComment(
        postId: String,
        body: String,
        parentCommentId: String = "0",
        rootCommentId: String = "0",
    ): Unit = withContext(Dispatchers.IO) {
        val cleanPostId = postId.trim()
        require(POST_ID_REGEX.matches(cleanPostId)) { "Invalid postId" }
        val cleanBody = body.trim()
        require(cleanBody.isNotEmpty()) { "Comment body must not be empty" }
        require(cleanBody.length <= 1000) { "Comment body exceeds 1000 characters" }
        val cleanParent = parentCommentId.trim().ifEmpty { "0" }
        val cleanRoot = rootCommentId.trim().ifEmpty { "0" }
        require(POST_ID_REGEX.matches(cleanParent)) { "Invalid parentCommentId" }
        require(POST_ID_REGEX.matches(cleanRoot)) { "Invalid rootCommentId" }
        val payload = JSONObject()
            .put("postId", cleanPostId)
            .put("body", cleanBody)
            .put("parentCommentId", cleanParent)
            .put("rootCommentId", cleanRoot)
            .toString()
        executeAuthorizedPost("post.addComment", payload)
    }

    suspend fun deleteComment(commentId: String): Unit = withContext(Dispatchers.IO) {
        val cleanId = commentId.trim()
        require(POST_ID_REGEX.matches(cleanId)) { "Invalid commentId" }
        val payload = JSONObject().put("commentId", cleanId).toString()
        executeAuthorizedPost("post.deleteComment", payload)
    }

    suspend fun likeComment(commentId: String): Unit = withContext(Dispatchers.IO) {
        val cleanId = commentId.trim()
        require(POST_ID_REGEX.matches(cleanId)) { "Invalid commentId" }
        val payload = JSONObject().put("commentId", cleanId).toString()
        executeAuthorizedPost("post.likeComment", payload)
    }

    suspend fun followCreator(creatorUserId: String, follow: Boolean): Unit = withContext(Dispatchers.IO) {
        val cleanUserId = creatorUserId.trim()
        require(POST_ID_REGEX.matches(cleanUserId)) { "Invalid creatorUserId" }
        val endpoint = if (follow) "relationship.follow" else "relationship.unfollow"
        val payload = JSONObject().put("creatorUserId", cleanUserId).toString()
        executeAuthorizedPost(endpoint, payload)
    }

    private suspend fun executeAuthorizedPost(endpoint: String, jsonPayload: String) {
        val token = fetchCsrfToken()
        var resp = sendCsrfPost(endpoint, jsonPayload, token)
        if (resp.code == 403 || resp.code == 400) {
            // Retry once with a refreshed CSRF token if the cached one rotated.
            val refreshed = runCatching { fetchCsrfToken(forceRefresh = true) }.getOrNull()
            if (!refreshed.isNullOrBlank() && refreshed != token) {
                resp = sendCsrfPost(endpoint, jsonPayload, refreshed)
            }
        }
        if (resp.code !in 200..299) {
            throw FanboxHttpException(
                httpCode = resp.code,
                message = "FANBOX $endpoint failed with HTTP ${resp.code}",
            )
        }
    }

    private suspend fun sendCsrfPost(
        endpoint: String,
        jsonPayload: String,
        csrfToken: String,
    ): HttpTextResponse {
        val url = endpointUrl(endpoint)
        val body = jsonPayload.toRequestBody(JSON_MEDIA_TYPE)
        val request = Request.Builder()
            .url(url)
            .header(INTERNAL_CSRF_MARKER, "1")
            .header("X-CSRF-Token", csrfToken)
            .post(body)
            .build()
        return client.newCall(request).awaitHttpTextResponse()
    }

    suspend fun creatorCardMeta(creator: FanboxCreator): FanboxCreatorCardMeta = withContext(Dispatchers.IO) {
        val cleanId = creator.creatorId.trim()
        if (!CREATOR_ID_REGEX.matches(cleanId)) {
            return@withContext FanboxCreatorCardMeta()
        }

        val cached = creatorCardMetaCache[cleanId]
        if (cached != null && clockMillis() < cached.expiresAtMs) {
            return@withContext cached.meta
        }

        creatorMetaSemaphore.withPermit {
            val cachedInPermit = creatorCardMetaCache[cleanId]
            if (cachedInPermit != null && clockMillis() < cachedInPermit.expiresAtMs) {
                return@withPermit cachedInPermit.meta
            }

            val plansResult = runCatching { plans(cleanId) }
                .onFailure { if (it is CancellationException) throw it }
            val postsResult = runCatching { creatorPosts(cleanId, limit = 8) }
                .onFailure { if (it is CancellationException) throw it }

            val minPlanFee = plansResult.getOrNull()
                ?.map { it.fee }
                ?.filter { it > 0 }
                ?.minOrNull()
            val posts = postsResult.getOrNull()?.items.orEmpty()
            val hasFreePreview = posts.any { it.feeRequired <= 0 && !it.isRestricted }
            val fallbackCoverUrl = if (creator.coverUrl.isBlank()) {
                posts.firstOrNull {
                    !it.type.equals("text", ignoreCase = true) && it.coverUrl.isNotBlank()
                }?.coverUrl.orEmpty()
            } else {
                ""
            }

            val meta = FanboxCreatorCardMeta(
                minPlanFee = minPlanFee,
                hasFreePreview = hasFreePreview,
                fallbackCoverUrl = fallbackCoverUrl,
            )
            if (plansResult.isSuccess || postsResult.isSuccess) {
                creatorCardMetaCache[cleanId] = CachedCreatorCardMeta(
                    meta = meta,
                    expiresAtMs = clockMillis() + CREATOR_LOOKUP_CACHE_TTL_MS,
                )
            }
            meta
        }
    }

    suspend fun recentPostsForCreators(
        creatorIds: List<String>,
        maxCreators: Int = 16,
        postsPerCreator: Int = 3,
    ): List<FanboxPostSummary> = withContext(Dispatchers.IO) {
        val limitCreators = maxCreators.coerceIn(1, 24)
        val limitPosts = postsPerCreator.coerceIn(1, 12)
        val targets = creatorIds
            .map { it.trim() }
            .filter { CREATOR_ID_REGEX.matches(it) }
            .distinct()
            .take(limitCreators)
        if (targets.isEmpty()) return@withContext emptyList()

        coroutineScope {
            targets.map { cleanCreatorId ->
                async {
                    pixivFanboxPostsSemaphore.withPermit {
                        val cacheKey = "$cleanCreatorId:$limitPosts"
                        val cached = creatorRecentPostsCache[cacheKey]
                        if (cached != null && clockMillis() < cached.expiresAtMs) {
                            return@withPermit cached.posts
                        }
                        val postsResult = runCatching {
                            creatorPosts(cleanCreatorId, limit = limitPosts).items
                        }.onFailure { if (it is CancellationException) throw it }
                        val posts = postsResult.getOrNull() ?: return@withPermit emptyList()
                        creatorRecentPostsCache[cacheKey] = CachedCreatorPosts(
                            posts = posts,
                            expiresAtMs = clockMillis() + CREATOR_LOOKUP_CACHE_TTL_MS,
                        )
                        posts
                    }
                }
            }.awaitAll()
                .flatten()
                .distinctBy { it.id }
                .sortedByDescending { it.publishedAt }
        }
    }

    suspend fun recentPostsForPixivUsers(
        userIds: List<String>,
        excludeUserIds: Set<String> = emptySet(),
        maxUsers: Int = 12,
        postsPerCreator: Int = 3,
    ): List<FanboxPostSummary> = withContext(Dispatchers.IO) {
        val limitUsers = maxUsers.coerceIn(1, 24)
        val limitPosts = postsPerCreator.coerceIn(1, 12)
        val targets = userIds
            .map { it.trim() }
            .filter { it.isNotEmpty() && it !in excludeUserIds }
            .distinct()
            .take(limitUsers)
        if (targets.isEmpty()) return@withContext emptyList()

        coroutineScope {
            targets.map { uid ->
                async {
                    pixivFanboxPostsSemaphore.withPermit {
                        val creator = runCatching { creatorByUserId(uid) }
                            .onFailure { if (it is CancellationException) throw it }
                            .getOrNull() ?: return@withPermit emptyList()
                        val cleanCreatorId = creator.creatorId.trim()
                        if (!CREATOR_ID_REGEX.matches(cleanCreatorId)) {
                            return@withPermit emptyList()
                        }
                        val cacheKey = "$cleanCreatorId:$limitPosts"
                        val cached = creatorRecentPostsCache[cacheKey]
                        if (cached != null && clockMillis() < cached.expiresAtMs) {
                            return@withPermit cached.posts
                        }
                        val postsResult = runCatching {
                            creatorPosts(cleanCreatorId, limit = limitPosts).items
                        }.onFailure { if (it is CancellationException) throw it }
                        val posts = postsResult.getOrNull() ?: return@withPermit emptyList()
                        creatorRecentPostsCache[cacheKey] = CachedCreatorPosts(
                            posts = posts,
                            expiresAtMs = clockMillis() + CREATOR_LOOKUP_CACHE_TTL_MS,
                        )
                        posts
                    }
                }
            }.awaitAll()
                .flatten()
                .distinctBy { it.id }
                .sortedByDescending { it.publishedAt }
        }
    }

    suspend fun verifySessionCookie(
        rawCookie: String,
        extraCookieHeader: String? = null,
    ): FanboxSessionVerifyResult =
        withContext(Dispatchers.IO) {
            val value = normalizeSessionCookieInput(rawCookie)
            if (value.isBlank()) {
                return@withContext FanboxSessionVerifyResult(
                    valid = false,
                    errorMessage = "Invalid cookie format",
                )
            }
            val cookieOverride = ExplicitCookieOverride(
                sessionValue = value,
                extraCookieHeader = extraCookieHeader,
            )
            val primaryUrl = endpointUrl("plan.listSupporting")
            val primaryResp = try {
                val request = Request.Builder()
                    .url(primaryUrl)
                    .tag(ExplicitCookieOverride::class.java, cookieOverride)
                    .get()
                    .build()
                client.newCall(request).awaitHttpTextResponse()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                return@withContext FanboxSessionVerifyResult(
                    valid = false,
                    errorMessage = sanitizeUserFacingError(e.message, e.javaClass.simpleName),
                )
            }
            if (primaryResp.code == 200) {
                return@withContext FanboxSessionVerifyResult(valid = true, httpCode = 200)
            }
            var lastCode = primaryResp.code
            val diagnostics = mutableListOf<String>()

            val allowFallback = !isLocalTestBase || !extraCookieHeader.isNullOrBlank()
            if (allowFallback && primaryResp.code != 401) {
                diagnostics += "plan:${primaryResp.code}"
                val homeUrl = endpointUrl("post.listHome", mapOf("limit" to "1"))
                val homeResp = try {
                    val req = Request.Builder()
                        .url(homeUrl)
                        .tag(ExplicitCookieOverride::class.java, cookieOverride)
                        .get()
                        .build()
                    client.newCall(req).awaitHttpTextResponse()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IOException) {
                    diagnostics += "home:err(${sanitizeUserFacingError(e.message, e.javaClass.simpleName)})"
                    null
                }
                if (homeResp != null) {
                    if (homeResp.code == 200) {
                        return@withContext FanboxSessionVerifyResult(valid = true, httpCode = 200)
                    }
                    lastCode = homeResp.code
                    diagnostics += "home:${homeResp.code}"
                }

                if (!isLocalTestBase) {
                    val webResp = try {
                        val req = Request.Builder()
                            .url(REFERER)
                            .tag(ExplicitCookieOverride::class.java, cookieOverride)
                            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                            .header("Sec-Fetch-Dest", "document")
                            .header("Sec-Fetch-Mode", "navigate")
                            .header("Sec-Fetch-Site", "same-origin")
                            .get()
                            .build()
                        client.newCall(req).awaitHttpTextResponse()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: IOException) {
                        diagnostics += "web:err(${sanitizeUserFacingError(e.message, e.javaClass.simpleName)})"
                        null
                    }
                    if (webResp != null) {
                        if (webResp.code == 200 && extractSelfUser(webResp.body) != null) {
                            return@withContext FanboxSessionVerifyResult(valid = true, httpCode = 200)
                        }
                        lastCode = webResp.code
                        diagnostics += if (webResp.code == 200) "web:Guest" else "web:${webResp.code}"
                    }
                }
            }
            val finalError = if (diagnostics.isNotEmpty()) {
                diagnostics.joinToString(" / ")
            } else {
                "HTTP $lastCode"
            }
            FanboxSessionVerifyResult(
                valid = false,
                httpCode = lastCode,
                errorMessage = finalError,
            )
        }

    private suspend fun fetchPostPage(url: String, endpointLabel: String): FanboxPostPage {
        val resp = executeGet(url)
        if (resp.code != 200) {
            throw IOException("FANBOX $endpointLabel failed with HTTP ${resp.code}")
        }
        val root = parseJsonObject(resp.body)
        return parsePostPage(root)
    }

    private suspend fun executeGet(url: String): HttpTextResponse {
        val request = Request.Builder()
            .url(url)
            .get()
            .build()
        return client.newCall(request).awaitHttpTextResponse()
    }

    private fun endpointUrl(path: String, query: Map<String, String> = emptyMap()): String {
        val parsedBase = "$normalizedBaseUrl/$path".toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Invalid FANBOX base URL")
        if (query.isEmpty()) return parsedBase.toString()
        val builder = parsedBase.newBuilder()
        for ((key, value) in query) {
            builder.addQueryParameter(key, value)
        }
        return builder.build().toString()
    }

    private fun validateNextUrl(nextUrl: String): String {
        val trimmed = nextUrl.trim()
        val parsed = trimmed.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Invalid FANBOX nextUrl")
        if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) {
            throw IllegalArgumentException("Disallowed credentials in FANBOX nextUrl")
        }
        if (isLocalTestBase) {
            if (!isSameLocalTestOrigin(parsed)) {
                throw IllegalArgumentException("Disallowed FANBOX nextUrl origin: ${parsed.host}")
            }
        } else if (!isApiOrigin(parsed)) {
            throw IllegalArgumentException("Disallowed FANBOX nextUrl origin: ${parsed.host}")
        }
        return parsed.toString()
    }

    private fun parseJsonObject(raw: String): JSONObject = try {
        JSONObject(raw)
    } catch (e: Exception) {
        throw IOException("Invalid JSON response from FANBOX", e)
    }

    private fun extractBodyArray(root: JSONObject): JSONArray? {
        val rawBody = root.opt("body") ?: return null
        if (rawBody === JSONObject.NULL) return null
        if (rawBody is JSONArray) return rawBody
        if (rawBody is JSONObject) {
            return rawBody.optJSONArray("items")
                ?: rawBody.optJSONArray("plans")
                ?: rawBody.optJSONArray("creators")
        }
        return null
    }

    private fun parseCreator(obj: JSONObject): FanboxCreator {
        val userObj = obj.optNonNullObject("user")
        val links = ArrayList<String>()
        val linksArray = obj.optJSONArray("profileLinks")
        if (linksArray != null) {
            for (i in 0 until linksArray.length()) {
                if (linksArray.isNull(i)) continue
                val link = linksArray.optString(i, "").trim()
                if (link.isNotEmpty()) links += link
            }
        }
        return FanboxCreator(
            creatorId = obj.optNonNullString("creatorId"),
            userId = userObj?.optNonNullString("userId").orEmpty().ifBlank { obj.optNonNullString("userId") },
            name = userObj?.optNonNullString("name").orEmpty().ifBlank { obj.optNonNullString("name") },
            avatarUrl = userObj?.optNonNullString("iconUrl").orEmpty().ifBlank { obj.optNonNullString("iconUrl") },
            coverUrl = obj.optNonNullString("coverImageUrl").ifBlank { obj.optNonNullString("coverUrl") },
            description = obj.optNonNullString("description"),
            isFollowed = obj.optBoolean("isFollowed", false),
            isSupported = obj.optBoolean("isSupported", false),
            hasAdultContent = obj.optBoolean("hasAdultContent", false),
            profileLinks = links,
        )
    }

    private fun parsePlan(obj: JSONObject, fallbackCreatorId: String): FanboxPlan = FanboxPlan(
        id = obj.optNonNullString("id"),
        title = obj.optNonNullString("title"),
        fee = obj.optInt("fee", 0),
        description = obj.optNonNullString("description"),
        coverUrl = obj.optNonNullString("coverImageUrl").ifBlank { obj.optNonNullString("coverUrl") },
        creatorId = obj.optNonNullString("creatorId").ifBlank { fallbackCreatorId },
    )

    private fun parsePostPage(root: JSONObject): FanboxPostPage {
        val rawBody = root.opt("body")
        if (rawBody == null || rawBody === JSONObject.NULL) {
            return FanboxPostPage(emptyList(), null)
        }
        val itemsArray: JSONArray?
        val nextUrl: String?
        when (rawBody) {
            is JSONArray -> {
                itemsArray = rawBody
                nextUrl = null
            }
            is JSONObject -> {
                itemsArray = rawBody.optJSONArray("items") ?: rawBody.optJSONArray("posts")
                nextUrl = rawBody.optNonNullString("nextUrl").ifBlank { null }
            }
            else -> return FanboxPostPage(emptyList(), null)
        }
        if (itemsArray == null) return FanboxPostPage(emptyList(), nextUrl)
        val items = ArrayList<FanboxPostSummary>(itemsArray.length())
        for (i in 0 until itemsArray.length()) {
            val obj = itemsArray.optJSONObject(i) ?: continue
            val summary = parsePostSummary(obj)
            if (summary.id.isNotEmpty()) items += summary
        }
        return FanboxPostPage(items = items, nextUrl = nextUrl)
    }

    private fun parseCommentPage(root: JSONObject): FanboxCommentPage {
        val bodyObj = root.optNonNullObject("body")
            ?: return FanboxCommentPage(emptyList())
        val viewMode = bodyObj.optNonNullString("viewMode")
        val commentListObj = bodyObj.optNonNullObject("commentList")
        val itemsArray = commentListObj?.optJSONArray("items")
            ?: bodyObj.optJSONArray("items")
            ?: return FanboxCommentPage(emptyList(), viewMode = viewMode)
        val nextUrl = commentListObj?.optNonNullString("nextUrl")?.ifBlank { null }
            ?: bodyObj.optNonNullString("nextUrl").ifBlank { null }
        val items = ArrayList<FanboxComment>(itemsArray.length())
        for (i in 0 until itemsArray.length()) {
            val obj = itemsArray.optJSONObject(i) ?: continue
            val comment = parseComment(obj)
            if (comment.id.isNotEmpty() || comment.body.isNotEmpty()) {
                items += comment
            }
        }
        return FanboxCommentPage(items = items, nextUrl = nextUrl, viewMode = viewMode)
    }

    private fun parseComment(obj: JSONObject): FanboxComment {
        val userObj = obj.optNonNullObject("user")
        val repliesArray = obj.optJSONArray("replies")
        val replies = if (repliesArray != null) {
            buildList {
                for (i in 0 until repliesArray.length()) {
                    val replyObj = repliesArray.optJSONObject(i) ?: continue
                    val reply = parseComment(replyObj)
                    if (reply.id.isNotEmpty() || reply.body.isNotEmpty()) add(reply)
                }
            }
        } else {
            emptyList()
        }
        return FanboxComment(
            id = obj.optNonNullString("id"),
            parentCommentId = obj.optNonNullString("parentCommentId").ifBlank { "0" },
            rootCommentId = obj.optNonNullString("rootCommentId").ifBlank { "0" },
            body = obj.optNonNullString("body"),
            createdAt = obj.optNonNullString("createdDatetime")
                .ifBlank { obj.optNonNullString("createdAt") },
            likeCount = obj.optInt("likeCount", 0),
            isLiked = obj.optBoolean("isLiked", false),
            isOwn = obj.optBoolean("isOwn", false),
            userId = userObj?.optNonNullString("userId").orEmpty(),
            userName = userObj?.optNonNullString("name").orEmpty(),
            userAvatarUrl = userObj?.optNonNullString("iconUrl").orEmpty(),
            replies = replies,
        )
    }

    private fun parsePostSummary(obj: JSONObject): FanboxPostSummary {
        val userObj = obj.optNonNullObject("user")
        val coverObj = obj.optNonNullObject("cover")
        val tagsArray = obj.optJSONArray("tags")
        val tags = if (tagsArray != null) {
            buildList {
                for (i in 0 until tagsArray.length()) {
                    if (tagsArray.isNull(i)) continue
                    val tag = tagsArray.optString(i, "").trim()
                    if (tag.isNotEmpty()) add(tag)
                }
            }
        } else {
            emptyList()
        }
        return FanboxPostSummary(
            id = obj.optNonNullString("id"),
            title = obj.optNonNullString("title"),
            feeRequired = obj.optInt("feeRequired", 0),
            publishedAt = obj.optNonNullString("publishedDatetime")
                .ifBlank { obj.optNonNullString("publishedAt") },
            updatedAt = obj.optNonNullString("updatedDatetime")
                .ifBlank { obj.optNonNullString("updatedAt") },
            type = obj.optNonNullString("type"),
            excerpt = obj.optNonNullString("excerpt"),
            coverUrl = coverObj?.optNonNullString("url").orEmpty()
                .ifBlank { obj.optNonNullString("coverImageUrl") }
                .ifBlank { obj.optNonNullString("imageForShare") },
            creatorId = obj.optNonNullString("creatorId"),
            creatorName = userObj?.optNonNullString("name").orEmpty()
                .ifBlank { obj.optNonNullString("creatorName") },
            creatorAvatarUrl = userObj?.optNonNullString("iconUrl").orEmpty()
                .ifBlank { obj.optNonNullString("creatorAvatarUrl") },
            userId = userObj?.optNonNullString("userId").orEmpty()
                .ifBlank { obj.optNonNullString("userId") },
            isRestricted = obj.optBoolean("isRestricted", false),
            likeCount = obj.optInt("likeCount", 0),
            commentCount = obj.optInt("commentCount", 0),
            isLiked = obj.optBoolean("isLiked", false),
            tags = tags,
        )
    }

    private fun parseAdjacentPost(obj: JSONObject?): FanboxAdjacentPost? {
        if (obj == null) return null
        val id = obj.optNonNullString("id")
        if (id.isEmpty()) return null
        return FanboxAdjacentPost(
            id = id,
            title = obj.optNonNullString("title"),
            publishedAt = obj.optNonNullString("publishedDatetime")
                .ifBlank { obj.optNonNullString("publishedAt") },
        )
    }

    private fun parsePostDetail(
        obj: JSONObject,
        fallbackAdjacentRoot: JSONObject? = null,
    ): FanboxPostDetail {
        val summary = parsePostSummary(obj)
        val prevPost = parseAdjacentPost(
            obj.optNonNullObject("prevPost") ?: fallbackAdjacentRoot?.optNonNullObject("prevPost"),
        )
        val nextPost = parseAdjacentPost(
            obj.optNonNullObject("nextPost") ?: fallbackAdjacentRoot?.optNonNullObject("nextPost"),
        )
        val contentBody = obj.optNonNullObject("body")
        if (summary.isRestricted || contentBody == null) {
            return FanboxPostDetail(
                summary = summary.copy(isRestricted = true),
                blocks = emptyList(),
                images = emptyList(),
                files = emptyList(),
                prevPost = prevPost,
                nextPost = nextPost,
            )
        }

        val blocks = ArrayList<FanboxPostBlock>()
        val images = ArrayList<FanboxPostImage>()
        val files = ArrayList<FanboxPostFile>()

        when (summary.type.lowercase(Locale.ROOT)) {
            "article" -> {
                val imageMap = parseImageMap(contentBody.optNonNullObject("imageMap"))
                val fileMap = parseFileMap(contentBody.optNonNullObject("fileMap"))
                val urlEmbedMap = contentBody.optNonNullObject("urlEmbedMap")
                val usedImageIds = HashSet<String>()
                val usedFileIds = HashSet<String>()

                val blocksArray = contentBody.optJSONArray("blocks")
                if (blocksArray != null) {
                    for (i in 0 until blocksArray.length()) {
                        val blockObj = blocksArray.optJSONObject(i) ?: continue
                        when (blockObj.optNonNullString("type").lowercase(Locale.ROOT)) {
                            "header" -> {
                                val text = blockObj.optNonNullString("text")
                                if (text.isNotEmpty()) {
                                    blocks += FanboxPostBlock.Heading(text)
                                }
                            }
                            "p" -> {
                                val text = blockObj.optNonNullString("text")
                                if (text.isNotEmpty()) {
                                    blocks += FanboxPostBlock.Paragraph(text)
                                }
                                val linksArray = blockObj.optJSONArray("links")
                                if (linksArray != null) {
                                    for (j in 0 until linksArray.length()) {
                                        val linkObj = linksArray.optJSONObject(j) ?: continue
                                        val url = linkObj.optNonNullString("url")
                                        if (isSafeWebUrl(url)) {
                                            val label = linkObj.optNonNullString("label")
                                                .ifBlank { linkObj.optNonNullString("title") }
                                                .ifBlank { url }
                                            blocks += FanboxPostBlock.Link(label = label, url = url)
                                        }
                                    }
                                }
                            }
                            "image" -> {
                                val imageId = blockObj.optNonNullString("imageId")
                                val img = imageMap[imageId]
                                if (img != null) {
                                    usedImageIds += imageId
                                    images += img
                                    blocks += FanboxPostBlock.Image(img)
                                }
                            }
                            "file" -> {
                                val fileId = blockObj.optNonNullString("fileId")
                                val file = fileMap[fileId]
                                if (file != null) {
                                    usedFileIds += fileId
                                    files += file
                                    blocks += FanboxPostBlock.File(file)
                                }
                            }
                            "url_embed", "link" -> {
                                val directUrl = blockObj.optNonNullString("url")
                                val embedObj = blockObj.optNonNullString("urlEmbedId")
                                    .takeIf { it.isNotEmpty() }
                                    ?.let { urlEmbedMap?.optNonNullObject(it) }
                                val resolvedUrl = directUrl
                                    .ifBlank { embedObj?.optNonNullString("url").orEmpty() }
                                if (isSafeWebUrl(resolvedUrl)) {
                                    val label = blockObj.optNonNullString("title")
                                        .ifBlank { blockObj.optNonNullString("label") }
                                        .ifBlank { embedObj?.optNonNullString("title").orEmpty() }
                                        .ifBlank { resolvedUrl }
                                    blocks += FanboxPostBlock.Link(label = label, url = resolvedUrl)
                                }
                            }
                        }
                    }
                }

                for ((id, img) in imageMap) {
                    if (id !in usedImageIds) images += img
                }
                for ((id, file) in fileMap) {
                    if (id !in usedFileIds) files += file
                }
            }
            "image" -> {
                val text = contentBody.optNonNullString("text")
                if (text.isNotEmpty()) blocks += FanboxPostBlock.Paragraph(text)
                val imagesArray = contentBody.optJSONArray("images")
                if (imagesArray != null) {
                    for (i in 0 until imagesArray.length()) {
                        val imgObj = imagesArray.optJSONObject(i) ?: continue
                        val img = parsePostImage(imgObj)
                        if (img.originalUrl.isNotEmpty()) {
                            images += img
                            blocks += FanboxPostBlock.Image(img)
                        }
                    }
                }
            }
            "file" -> {
                val text = contentBody.optNonNullString("text")
                if (text.isNotEmpty()) blocks += FanboxPostBlock.Paragraph(text)
                val filesArray = contentBody.optJSONArray("files")
                if (filesArray != null) {
                    for (i in 0 until filesArray.length()) {
                        val fileObj = filesArray.optJSONObject(i) ?: continue
                        val file = parsePostFile(fileObj)
                        if (file.url.isNotEmpty()) {
                            files += file
                            blocks += FanboxPostBlock.File(file)
                        }
                    }
                }
            }
            "text" -> {
                val text = contentBody.optNonNullString("text")
                if (text.isNotEmpty()) blocks += FanboxPostBlock.Paragraph(text)
            }
            else -> {
                val text = contentBody.optNonNullString("text")
                if (text.isNotEmpty()) blocks += FanboxPostBlock.Paragraph(text)
                val imagesArray = contentBody.optJSONArray("images")
                if (imagesArray != null) {
                    for (i in 0 until imagesArray.length()) {
                        val imgObj = imagesArray.optJSONObject(i) ?: continue
                        val img = parsePostImage(imgObj)
                        if (img.originalUrl.isNotEmpty()) {
                            images += img
                            blocks += FanboxPostBlock.Image(img)
                        }
                    }
                }
                val filesArray = contentBody.optJSONArray("files")
                if (filesArray != null) {
                    for (i in 0 until filesArray.length()) {
                        val fileObj = filesArray.optJSONObject(i) ?: continue
                        val file = parsePostFile(fileObj)
                        if (file.url.isNotEmpty()) {
                            files += file
                            blocks += FanboxPostBlock.File(file)
                        }
                    }
                }
            }
        }

        return FanboxPostDetail(
            summary = summary,
            blocks = blocks,
            images = images,
            files = files,
            prevPost = prevPost,
            nextPost = nextPost,
        )
    }

    private fun parseImageMap(obj: JSONObject?): LinkedHashMap<String, FanboxPostImage> {
        val out = LinkedHashMap<String, FanboxPostImage>()
        if (obj == null) return out
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val imgObj = obj.optNonNullObject(key) ?: continue
            val img = parsePostImage(imgObj, fallbackId = key)
            if (img.originalUrl.isNotEmpty()) {
                out[key] = img
            }
        }
        return out
    }

    private fun parseFileMap(obj: JSONObject?): LinkedHashMap<String, FanboxPostFile> {
        val out = LinkedHashMap<String, FanboxPostFile>()
        if (obj == null) return out
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val fileObj = obj.optNonNullObject(key) ?: continue
            val file = parsePostFile(fileObj, fallbackId = key)
            if (file.url.isNotEmpty()) {
                out[key] = file
            }
        }
        return out
    }

    private fun parsePostImage(obj: JSONObject, fallbackId: String = ""): FanboxPostImage {
        val originalUrl = obj.optNonNullString("originalUrl")
            .ifBlank { obj.optNonNullString("url") }
        val thumbnailUrl = obj.optNonNullString("thumbnailUrl")
            .ifBlank { originalUrl }
        return FanboxPostImage(
            id = obj.optNonNullString("id").ifBlank { fallbackId },
            extension = obj.optNonNullString("extension"),
            width = obj.optInt("width", 0),
            height = obj.optInt("height", 0),
            originalUrl = originalUrl,
            thumbnailUrl = thumbnailUrl,
        )
    }

    private fun parsePostFile(obj: JSONObject, fallbackId: String = ""): FanboxPostFile =
        FanboxPostFile(
            id = obj.optNonNullString("id").ifBlank { fallbackId },
            name = obj.optNonNullString("name"),
            extension = obj.optNonNullString("extension"),
            size = obj.optLong("size", 0L),
            url = obj.optNonNullString("url"),
        )

    private fun isSafeWebUrl(raw: String): Boolean {
        val parsed = raw.trim().toHttpUrlOrNull() ?: return false
        return parsed.scheme == "https" || parsed.scheme == "http"
    }

    private data class CachedCreatorByUserId(
        val creator: FanboxCreator?,
        val expiresAtMs: Long,
    )

    private data class CachedRecommendedCreators(
        val creators: List<FanboxCreator>,
        val expiresAtMs: Long,
    )

    private data class CachedCreatorCardMeta(
        val meta: FanboxCreatorCardMeta,
        val expiresAtMs: Long,
    )

    private data class CachedCreatorPosts(
        val posts: List<FanboxPostSummary>,
        val expiresAtMs: Long,
    )

    private data class CachedPageUrls(
        val urls: List<String>,
        val expiresAtMs: Long,
    )

    private data class CachedCsrfToken(
        val token: String,
        val expiresAtMs: Long,
    )

    private data class CachedSelfUser(
        val user: FanboxSelfUser?,
        val expiresAtMs: Long,
    )

    private data class ExplicitCookieOverride(
        val sessionValue: String,
        val extraCookieHeader: String?,
    )

    private fun mergeCookieHeader(
        existingHeader: String?,
        extraHeader: String? = null,
        explicitSessionRaw: String? = null,
        providerRaw: String?,
    ): String? {
        val parts = LinkedHashMap<String, String>()
        if (!existingHeader.isNullOrBlank()) {
            for (segment in existingHeader.split(';')) {
                val trimmed = segment.trim()
                val eq = trimmed.indexOf('=')
                if (eq <= 0) continue
                val name = trimmed.substring(0, eq).trim()
                val value = trimmed.substring(eq + 1).trim()
                if (name.isNotEmpty() && value.isNotEmpty() &&
                    name.none { it.code <= 0x20 || it.code == 0x7F } &&
                    value.none { it == '\r' || it == '\n' || it == '\u0000' }
                ) {
                    parts[name] = value
                }
            }
        }
        if (!extraHeader.isNullOrBlank()) {
            for (segment in extraHeader.split(';')) {
                val trimmed = segment.trim()
                val eq = trimmed.indexOf('=')
                if (eq <= 0) continue
                val name = trimmed.substring(0, eq).trim()
                val value = trimmed.substring(eq + 1).trim()
                if (name.isNotEmpty() && value.isNotEmpty() &&
                    !name.equals(SESSION_COOKIE_NAME, ignoreCase = true) &&
                    name.none { it.code <= 0x20 || it.code == 0x7F } &&
                    value.none { it == '\r' || it == '\n' || it == '\u0000' }
                ) {
                    parts[name] = value
                }
            }
        }
        val effectiveSess = if (explicitSessionRaw != null) {
            normalizeSessionCookieInput(explicitSessionRaw)
        } else {
            val explicitSess = parts[SESSION_COOKIE_NAME]?.let(::normalizeSessionCookieInput).orEmpty()
            val providerSess = providerRaw?.let(::normalizeSessionCookieInput).orEmpty()
            explicitSess.ifEmpty { providerSess }
        }
        if (effectiveSess.isNotEmpty()) {
            parts[SESSION_COOKIE_NAME] = effectiveSess
        } else {
            parts.remove(SESSION_COOKIE_NAME)
        }
        if (parts.isEmpty()) return null
        return parts.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    companion object {
        const val DEFAULT_BASE = "https://api.fanbox.cc"
        const val ORIGIN = "https://www.fanbox.cc"
        const val REFERER = "https://www.fanbox.cc/"

        private const val API_HOST = "api.fanbox.cc"
        private const val SESSION_COOKIE_NAME = "FANBOXSESSID"
        private const val INTERNAL_CSRF_MARKER = "X-Fanbox-Csrf"
        private const val MIN_COOKIE_VALUE_LENGTH = 8
        private const val CREATOR_LOOKUP_CACHE_TTL_MS = 10L * 60L * 1000L
        private const val DEFAULT_ACCEPT = "application/json, text/plain, */*"
        private const val DEFAULT_ACCEPT_LANGUAGE = "ja,en-US;q=0.9,en;q=0.8,zh-CN;q=0.7"
        private const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val CSRF_JSON_REGEX = Regex(""""csrfToken"\s*:\s*"([^"]+)"""")
        private val CSRF_META_REGEX = Regex("""<meta[^>]+name=["']csrf-token["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        private val METADATA_META_REGEX = Regex("""<meta[^>]+name=["']metadata["'][^>]+content=(?:'([^']*)'|"([^"]*)")""", RegexOption.IGNORE_CASE)
        private val METADATA_META_ALT_REGEX = Regex("""<meta[^>]+content=(?:'([^']*)'|"([^"]*)")[^>]+name=["']metadata["']""", RegexOption.IGNORE_CASE)
        private val EMBEDDED_USER_JSON_REGEX = Regex(""""user"\s*:\s*(\{[^{}]*"userId"[^{}]*\})""")

        private fun decodeBasicHtmlEntities(raw: String): String =
            raw.replace("&quot;", "\"")
                .replace("&#34;", "\"")
                .replace("&#39;", "'")
                .replace("&amp;", "&")

        internal fun extractCsrfToken(html: String): String? {
            CSRF_JSON_REGEX.find(html)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { return it }
            CSRF_META_REGEX.find(html)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { return it }
            if ("&quot;" in html || "&#34;" in html) {
                val decoded = decodeBasicHtmlEntities(html)
                CSRF_JSON_REGEX.find(decoded)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { return it }
            }
            return null
        }

        internal fun extractSelfUser(html: String): FanboxSelfUser? {
            val metaMatch = METADATA_META_REGEX.find(html) ?: METADATA_META_ALT_REGEX.find(html)
            if (metaMatch != null) {
                val rawMeta = metaMatch.groupValues.getOrNull(1)?.takeIf { it.isNotEmpty() }
                    ?: metaMatch.groupValues.getOrNull(2).orEmpty()
                if (rawMeta.isNotEmpty()) {
                    val decodedMeta = decodeBasicHtmlEntities(rawMeta)
                    val metaObj = runCatching { JSONObject(decodedMeta) }.getOrNull()
                    val userObj = metaObj?.optNonNullObject("context")?.optNonNullObject("user")
                    val uid = userObj?.optNonNullString("userId").orEmpty()
                    if (uid.isNotEmpty()) {
                        return FanboxSelfUser(
                            userId = uid,
                            name = userObj!!.optNonNullString("name"),
                            avatarUrl = userObj.optNonNullString("iconUrl"),
                            creatorId = userObj.optNonNullString("creatorId"),
                        )
                    }
                }
            }
            val candidateHtmls = if ("&quot;" in html || "&#34;" in html) {
                listOf(html, decodeBasicHtmlEntities(html))
            } else {
                listOf(html)
            }
            for (source in candidateHtmls) {
                for (match in EMBEDDED_USER_JSON_REGEX.findAll(source)) {
                    val rawObj = match.groupValues.getOrNull(1) ?: continue
                    val obj = runCatching { JSONObject(rawObj) }.getOrNull() ?: continue
                    val uid = obj.optNonNullString("userId")
                    if (uid.isEmpty()) continue
                    val name = obj.optNonNullString("name")
                    val iconUrl = obj.optNonNullString("iconUrl")
                    val creatorId = obj.optNonNullString("creatorId")
                    return FanboxSelfUser(
                        userId = uid,
                        name = name,
                        avatarUrl = iconUrl,
                        creatorId = creatorId,
                    )
                }
            }
            return null
        }

        private val CREATOR_ID_REGEX = Regex("^[a-zA-Z0-9_-]+$")
        private val POST_ID_REGEX = Regex("^[0-9]+$")

        fun creatorWebUrl(creatorId: String): String {
            val clean = creatorId.trim()
            return if (CREATOR_ID_REGEX.matches(clean)) {
                "https://$clean.fanbox.cc/"
            } else {
                REFERER
            }
        }

        fun creatorPlansWebUrl(creatorId: String): String {
            val clean = creatorId.trim()
            return if (CREATOR_ID_REGEX.matches(clean)) {
                "https://$clean.fanbox.cc/plans"
            } else {
                REFERER
            }
        }

        fun planWebUrl(creatorId: String, planId: String): String {
            val cleanCreator = creatorId.trim()
            val cleanPlanId = planId.trim()
            return if (CREATOR_ID_REGEX.matches(cleanCreator) && POST_ID_REGEX.matches(cleanPlanId)) {
                "https://$cleanCreator.fanbox.cc/plans/$cleanPlanId"
            } else {
                creatorPlansWebUrl(cleanCreator)
            }
        }

        fun postWebUrl(creatorId: String, postId: String): String {
            val cleanCreator = creatorId.trim()
            val encodedPost = URLEncoder.encode(postId.trim(), Charsets.UTF_8.name())
            return if (CREATOR_ID_REGEX.matches(cleanCreator)) {
                "https://$cleanCreator.fanbox.cc/posts/$encodedPost"
            } else {
                "https://www.fanbox.cc/posts/$encodedPost"
            }
        }

        /**
         * Accepts a raw `FANBOXSESSID` value, `FANBOXSESSID=<value>`, or a full `Cookie`
         * header containing `FANBOXSESSID=<value>`.
         *
         * Returns the bare validated cookie value (WITHOUT the `FANBOXSESSID=` prefix),
         * or `""` when invalid, blank, or containing unsafe characters.
         */
        fun normalizeSessionCookieInput(raw: String): String {
            if (raw.any { it == '\r' || it == '\n' || it == '\u0000' }) return ""
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return ""

            val candidate = if ('=' in trimmed) {
                var extracted: String? = null
                for (part in trimmed.split(';')) {
                    val segment = part.trim()
                    val eq = segment.indexOf('=')
                    if (eq <= 0) continue
                    val name = segment.substring(0, eq).trim()
                    if (name == SESSION_COOKIE_NAME) {
                        extracted = segment.substring(eq + 1).trim()
                        break
                    }
                }
                extracted ?: return ""
            } else {
                trimmed
            }

            if (candidate.length < MIN_COOKIE_VALUE_LENGTH) return ""
            if (candidate.any { c ->
                    c.code <= 0x20 || c.code == 0x7F ||
                        c == ';' || c == ',' || c == '"' || c == '\\' || c == '='
                }
            ) {
                return ""
            }
            return candidate
        }

        /**
         * Matches official FANBOX media/API hosts (`fanbox.cc` and `*.fanbox.cc`).
         * Deliberately excludes `i.pximg.net` / `s.pximg.net` / `*.pximg.net` so Pixiv
         * image requests remain on `PixivApi.client`.
         */
        fun isFanboxMediaHost(host: String): Boolean = isCookieAllowedHost(host)

        internal fun isCookieAllowedHost(host: String): Boolean {
            val normalized = normalizeFanboxHost(host)
            if (normalized.isEmpty()) return false
            if (normalized == "fanbox.cc") return true
            return normalized.endsWith(".fanbox.cc") &&
                normalized.length > ".fanbox.cc".length &&
                !normalized.startsWith(".")
        }

        fun isAllowedOutboundHost(host: String, isHttps: Boolean): Boolean {
            if (!isHttps) return false
            val normalized = normalizeFanboxHost(host)
            if (isCookieAllowedHost(normalized)) return true
            return normalized.endsWith(".pximg.net") &&
                normalized.length > ".pximg.net".length &&
                !normalized.startsWith(".")
        }

        private fun normalizeFanboxHost(host: String): String =
            host.trim().trimEnd('.').lowercase(Locale.ROOT)
    }
}

private fun JSONObject.optNonNullString(key: String): String =
    if (isNull(key)) "" else optString(key, "").trim()

private fun JSONObject.optNonNullObject(key: String): JSONObject? =
    if (isNull(key)) null else optJSONObject(key)
