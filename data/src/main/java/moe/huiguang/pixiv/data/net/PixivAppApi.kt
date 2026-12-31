/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.net

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import moe.huiguang.pixiv.data.model.BookmarkItem
import moe.huiguang.pixiv.data.model.BookmarkScanMode
import moe.huiguang.pixiv.data.model.COMMENT_TEXT_LIMIT
import moe.huiguang.pixiv.data.model.CommentEmoji
import moe.huiguang.pixiv.data.model.CommentPage
import moe.huiguang.pixiv.data.model.CommentStamp
import moe.huiguang.pixiv.data.model.CommentWriteResult
import moe.huiguang.pixiv.data.model.HistoryEntry
import moe.huiguang.pixiv.data.model.HomeFeed
import moe.huiguang.pixiv.data.model.IllustDetail
import moe.huiguang.pixiv.data.model.IllustPage
import moe.huiguang.pixiv.data.model.NovelDetail
import moe.huiguang.pixiv.data.model.NovelImage
import moe.huiguang.pixiv.data.model.NovelSeries
import moe.huiguang.pixiv.data.model.OfficialTextTranslation
import moe.huiguang.pixiv.data.model.SeriesDetail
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
import moe.huiguang.pixiv.data.model.SeriesNav
import moe.huiguang.pixiv.data.model.TagSuggestion
import moe.huiguang.pixiv.data.model.TrendingTagItem
import moe.huiguang.pixiv.data.model.UserProfile
import moe.huiguang.pixiv.data.model.UserSearchItem
import moe.huiguang.pixiv.data.model.UserSearchResult
import moe.huiguang.pixiv.data.model.WatchedSeriesUpdate
import moe.huiguang.pixiv.data.search.MultiTagQuery
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Authenticated Pixiv App API (`app-api.pixiv.net`) adapter used when the user
 * signs in via OAuth2 PKCE or Refresh Token.
 *
 * Keeps the exact domain models of [PixivApi] and handles single-flight
 * `refresh_token` renewal transparently on expiration or 400/401 invalid-token
 * responses.
 */
internal class PixivAppApi(
    private val appApiBaseUrl: String,
    private val client: OkHttpClient,
    private val oauthClient: PixivOAuthClient,
    private val accessTokenProvider: () -> String?,
    private val refreshTokenProvider: () -> String?,
    private val expiresAtProvider: () -> Long,
    private val userIdProvider: () -> String?,
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val isValidPathId: (String) -> Boolean,
    private val parseIllustPages: (JSONObject) -> List<IllustPage>,
    private val plainSnippet: (String) -> String,
    private val languageProvider: () -> Pair<TranslationTargetLanguage, String> = {
        TranslationTargetLanguage.FOLLOW_APP to Locale.getDefault().toLanguageTag()
    },
    private val log: (String) -> Unit,
) {
    private val refreshMutex = Mutex()
    private val requestSemaphore = Semaphore(MAX_CONCURRENT_REQUESTS)
    val defaultPaging = HomePaging()
    private val relatedOverflowCache = ConcurrentHashMap<String, SearchItem>()
    private val bookmarkNextCursor = ConcurrentHashMap<String, String>()
    private val inFlightGets = ConcurrentHashMap<String, CompletableDeferred<Pair<Int, String>>>()
    private val getCacheLock = Any()
    private val getResponseCache = object : LinkedHashMap<String, CachedGetEntry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedGetEntry>?): Boolean =
            size > MAX_GET_CACHE_ENTRIES
    }
    private val seriesEpisodesLock = Any()
    private val seriesEpisodesCache = object : LinkedHashMap<String, List<SeriesLink>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<SeriesLink>>?): Boolean =
            size > MAX_SERIES_CACHE_ENTRIES
    }
    private val illustSeriesDetailCache = object : LinkedHashMap<String, SeriesDetail>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SeriesDetail>?): Boolean =
            size > MAX_SERIES_CACHE_ENTRIES
    }
    private val novelSeriesDetailCache = object : LinkedHashMap<String, Pair<NovelSeries, String>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<NovelSeries, String>>?): Boolean =
            size > MAX_SERIES_CACHE_ENTRIES
    }

    @Volatile
    private var rateLimitUntilMs = 0L

    @Volatile
    private var popularSortSupported: Boolean? = null

    @Volatile
    private var bookmarkMinUnavailable = false

    private data class CachedGetEntry(
        val code: Int,
        val body: String,
        val expiresAtMs: Long,
    )

    fun clearSessionCaches() {
        defaultPaging.paths.clear()
        relatedOverflowCache.clear()
        bookmarkNextCursor.clear()
        inFlightGets.clear()
        clearGetCache()
        rateLimitUntilMs = 0L
        popularSortSupported = null
        bookmarkMinUnavailable = false
        synchronized(seriesEpisodesLock) {
            seriesEpisodesCache.clear()
            illustSeriesDetailCache.clear()
            novelSeriesDetailCache.clear()
        }
    }

    private fun clearGetCache() {
        synchronized(getCacheLock) {
            getResponseCache.clear()
        }
    }

    // ------------------------------------------------------------------ auth

    suspend fun ensureAccessToken(forceRefresh: Boolean = false): String? {
        val currentToken = accessTokenProvider()?.trim()?.takeIf { it.isNotEmpty() }
        val expiresAt = expiresAtProvider()
        if (!forceRefresh &&
            currentToken != null &&
            (expiresAt == 0L || clockMillis() < expiresAt - TOKEN_REFRESH_MARGIN_MS)
        ) {
            return currentToken
        }

        val tokenBeforeLock = currentToken
        return refreshMutex.withLock {
            val latestToken = accessTokenProvider()?.trim()?.takeIf { it.isNotEmpty() }
            val latestExpires = expiresAtProvider()
            if (!forceRefresh &&
                latestToken != null &&
                (latestExpires == 0L || clockMillis() < latestExpires - TOKEN_REFRESH_MARGIN_MS)
            ) {
                return@withLock latestToken
            }
            if (forceRefresh && latestToken != null && latestToken != tokenBeforeLock &&
                (latestExpires == 0L || clockMillis() < latestExpires - TOKEN_REFRESH_MARGIN_MS)
            ) {
                return@withLock latestToken
            }

            val refreshToken = refreshTokenProvider()?.trim()?.takeIf { it.isNotEmpty() }
                ?: return@withLock latestToken

            try {
                val refreshed = oauthClient.refresh(refreshToken)
                SessionHolder.accessToken = refreshed.accessToken
                SessionHolder.refreshToken = refreshed.refreshToken
                SessionHolder.expiresAtMillis = refreshed.expiresAtMillis
                SessionHolder.userId = refreshed.userId
                SessionHolder.onOAuthTokenResponse?.invoke(refreshed)
                SessionHolder.onTokensRefreshed?.invoke(
                    refreshed.accessToken,
                    refreshed.refreshToken,
                    refreshed.expiresAtMillis,
                    refreshed.userId,
                )
                refreshed.accessToken
            } catch (e: OAuthException) {
                log("OAuth refresh failed (invalidGrant=${e.invalidGrant}, code=${e.code}): ${e.message}")
                if (e.invalidGrant) {
                    SessionHolder.onOAuthInvalidated?.invoke()
                    null
                } else {
                    throw PixivException(e.message ?: "OAuth refresh failed", e.code)
                }
            }
        }
    }

    /**
     * Explicitly refreshes the active OAuth2 session under [refreshMutex] so
     * manual account-info refreshes cannot race with background token renewals.
     */
    suspend fun refreshOAuthSession(refreshTokenOverride: String? = null): OAuthTokenResponse? =
        withContext(Dispatchers.IO) {
            refreshMutex.withLock {
                val refreshToken = refreshTokenOverride?.trim()?.takeIf { it.isNotEmpty() }
                    ?: refreshTokenProvider()?.trim()?.takeIf { it.isNotEmpty() }
                    ?: return@withLock null
                try {
                    val refreshed = oauthClient.refresh(refreshToken)
                    SessionHolder.accessToken = refreshed.accessToken
                    SessionHolder.refreshToken = refreshed.refreshToken
                    SessionHolder.expiresAtMillis = refreshed.expiresAtMillis
                    SessionHolder.userId = refreshed.userId
                    SessionHolder.onOAuthTokenResponse?.invoke(refreshed)
                    SessionHolder.onTokensRefreshed?.invoke(
                        refreshed.accessToken,
                        refreshed.refreshToken,
                        refreshed.expiresAtMillis,
                        refreshed.userId,
                    )
                    refreshed
                } catch (e: OAuthException) {
                    if (e.invalidGrant) {
                        SessionHolder.onOAuthInvalidated?.invoke()
                    }
                    throw e
                }
            }
        }

    suspend fun verifyCurrentUserId(): String? = withContext(Dispatchers.IO) {
        val token = ensureAccessToken(forceRefresh = false) ?: return@withContext null
        val uid = userIdProvider()?.takeIf { it.isNotBlank() } ?: return@withContext null
        val (code, body) = getAppJson("/v1/user/detail?user_id=$uid")
        if (code == 200) {
            val id = runCatching { JSONObject(body).optJSONObject("user")?.optString("id") }.getOrNull()
            if (!id.isNullOrBlank()) return@withContext id
        }
        if (token.isNotBlank()) uid else null
    }

    // ------------------------------------------------------------------ home

    suspend fun homeFeed(
        includePixivision: Boolean,
        paging: HomePaging,
        pixivisionProvider: suspend () -> List<PixivisionSummary>,
    ): HomeFeed? = withContext(Dispatchers.IO) {
        val (artPair, mangaPair, novelPair, followIllustPair, followNovelPair, tagsPair, features) = coroutineScope {
            val art = async { runCatching { getAppJson("/v1/illust/recommended?include_ranking_illusts=true") }.getOrNull() }
            val manga = async {
                val primary = runCatching { getAppJson("/v1/manga/recommended?include_ranking_illusts=false") }.getOrNull()
                if (primary != null && primary.first == 200 &&
                    runCatching { JSONObject(primary.second).optJSONArray("illusts")?.length() ?: 0 }.getOrDefault(0) > 0
                ) {
                    primary
                } else {
                    runCatching { getAppJson("/v1/illust/recommended?content_type=manga") }.getOrNull() ?: primary
                }
            }
            val novel = async { runCatching { getAppJson("/v1/novel/recommended?include_ranking_novels=true") }.getOrNull() }
            val followArt = async { runCatching { getAppJson("/v2/illust/follow?restrict=all") }.getOrNull() }
            val followNovel = async { runCatching { getAppJson("/v1/novel/follow?restrict=all") }.getOrNull() }
            val trend = async { runCatching { getAppJson("/v1/trending-tags/illust?filter=for_android") }.getOrNull() }
            val pixivision = if (includePixivision) {
                async { runCatching { pixivisionProvider() }.getOrDefault(emptyList()) }
            } else {
                null
            }
            HomeCallBundle(
                art = art.await(),
                manga = manga.await(),
                novel = novel.await(),
                followArt = followArt.await(),
                followNovel = followNovel.await(),
                trend = trend.await(),
                features = pixivision?.await().orEmpty(),
            )
        }

        val (artCode, artBody) = artPair ?: throw PixivException("network")
        if (artCode == 401 || artCode == 400) return@withContext null
        if (artCode != 200) throw PixivException("HTTP $artCode", artCode)

        val artJson = JSONObject(artBody)
        paging.rememberNextUrl("home_rec_illust", artJson)
        val illustRec = parseIllustList(artJson.optJSONArray("illusts"))
        val mangaRec = mangaPair?.takeIf { it.first == 200 }?.let { (_, raw) ->
            runCatching {
                val j = JSONObject(raw)
                paging.rememberNextUrl("home_rec_manga", j)
                parseIllustList(j.optJSONArray("illusts"), forcedCategory = SearchCategory.MANGA)
            }.getOrDefault(emptyList())
        }.orEmpty()
        val recommended = interleaveRecommendedStreams(illustRec, mangaRec)
        val ranking = parseIllustList(artJson.optJSONArray("ranking_illusts"))

        val novelRec = novelPair?.takeIf { it.first == 200 }?.let { (_, raw) ->
            runCatching {
                val j = JSONObject(raw)
                paging.rememberNextUrl("home_rec_novel", j)
                parseNovelList(j.optJSONArray("novels"))
            }.getOrDefault(emptyList())
        }.orEmpty()

        log(
            "homeFeed rec: illust=${illustRec.size}(r18=${illustRec.count { it.xRestrict > 0 }}) " +
                "manga=${mangaRec.size}(r18=${mangaRec.count { it.xRestrict > 0 }}) " +
                "novel=${novelRec.size}(r18=${novelRec.count { it.xRestrict > 0 }})",
        )

        val following = followIllustPair?.takeIf { it.first == 200 }?.let { (_, raw) ->
            runCatching {
                val j = JSONObject(raw)
                paging.rememberNextUrl("home_follow_illust", j)
                parseIllustList(j.optJSONArray("illusts"))
            }.getOrDefault(emptyList())
        }.orEmpty()

        val novelFollowing = followNovelPair?.takeIf { it.first == 200 }?.let { (_, raw) ->
            runCatching {
                val j = JSONObject(raw)
                paging.rememberNextUrl("home_follow_novel", j)
                parseNovelList(j.optJSONArray("novels"))
            }.getOrDefault(emptyList())
        }.orEmpty()

        val tags = tagsPair?.takeIf { it.first == 200 }?.let { (_, raw) ->
            runCatching { parseTrendingTags(JSONObject(raw)) }.getOrDefault(emptyList())
        }.orEmpty()

        HomeFeed(
            recommended = recommended,
            ranking = ranking,
            following = following,
            novelRecommended = novelRec,
            novelFollowing = novelFollowing,
            pixivision = features,
            tags = tags.ifEmpty { extractTrendingTags(ranking, limit = 12) },
            isFallback = false,
            novelFollowingFallback = novelFollowing.isEmpty(),
        )
    }

    /** Refreshes ONLY the Recommend streams without calling Ranking or Following endpoints. */
    suspend fun refreshHomeRecommend(
        includePixivision: Boolean,
        paging: HomePaging,
        pixivisionProvider: suspend () -> List<PixivisionSummary>,
    ): RecommendRefreshResult? = withContext(Dispatchers.IO) {
        val (artPair, mangaPair, novelPair, features) = coroutineScope {
            val art = async { runCatching { getAppJson("/v1/illust/recommended?include_ranking_illusts=false") }.getOrNull() }
            val manga = async {
                val primary = runCatching { getAppJson("/v1/manga/recommended?include_ranking_illusts=false") }.getOrNull()
                if (primary != null && primary.first == 200 &&
                    runCatching { JSONObject(primary.second).optJSONArray("illusts")?.length() ?: 0 }.getOrDefault(0) > 0
                ) {
                    primary
                } else {
                    runCatching { getAppJson("/v1/illust/recommended?content_type=manga") }.getOrNull() ?: primary
                }
            }
            val novel = async { runCatching { getAppJson("/v1/novel/recommended?include_ranking_novels=false") }.getOrNull() }
            val pixivision = if (includePixivision) {
                async { runCatching { pixivisionProvider() }.getOrDefault(emptyList()) }
            } else {
                null
            }
            object {
                val a = art
                val m = manga
                val n = novel
                val p = pixivision
            }.let { b ->
                listOf(b.a.await(), b.m.await(), b.n.await()) to b.p?.await().orEmpty()
            }.let { (pairs, feat) ->
                HomeRecommendBundle(pairs[0], pairs[1], pairs[2], feat)
            }
        }

        val (artCode, artBody) = artPair ?: throw PixivException("network")
        if (artCode == 401 || artCode == 400) return@withContext null
        if (artCode != 200) throw PixivException("HTTP $artCode", artCode)

        val artJson = JSONObject(artBody)
        paging.rememberNextUrl("home_rec_illust", artJson)
        val illustRec = parseIllustList(artJson.optJSONArray("illusts"))
        val mangaRec = mangaPair?.takeIf { it.first == 200 }?.let { (_, raw) ->
            runCatching {
                val j = JSONObject(raw)
                paging.rememberNextUrl("home_rec_manga", j)
                parseIllustList(j.optJSONArray("illusts"), forcedCategory = SearchCategory.MANGA)
            }.getOrDefault(emptyList())
        }.orEmpty()
        val recommended = interleaveRecommendedStreams(illustRec, mangaRec)
        val novelRec = novelPair?.takeIf { it.first == 200 }?.let { (_, raw) ->
            runCatching {
                val j = JSONObject(raw)
                paging.rememberNextUrl("home_rec_novel", j)
                parseNovelList(j.optJSONArray("novels"))
            }.getOrDefault(emptyList())
        }.orEmpty()

        RecommendRefreshResult(
            recommended = recommended,
            novelRecommended = novelRec,
            pixivision = features,
        )
    }

    private data class HomeRecommendBundle(
        val art: Pair<Int, String>?,
        val manga: Pair<Int, String>?,
        val novel: Pair<Int, String>?,
        val features: List<PixivisionSummary>,
    )

    suspend fun homeSectionMore(
        section: Int,
        category: Int,
        page: Int,
        rankingMode: RankingMode,
        paging: HomePaging?,
        rankingDate: String? = null,
    ): List<SearchItem> = withContext(Dispatchers.IO) {
        when (section) {
            1 -> {
                val mode = when (category) {
                    1 -> RankingMode.WEEKLY
                    2 -> RankingMode.MONTHLY
                    3 -> RankingMode.ROOKIE
                    else -> rankingMode
                }
                val cat = when (category) {
                    4 -> SearchCategory.ILLUST
                    5 -> SearchCategory.MANGA
                    else -> null
                }
                rankingPage(page = page, category = cat, mode = mode, date = rankingDate)
            }

            2 -> {
                val isNovel = category == 3
                val key = if (isNovel) "home_follow_novel" else "home_follow_illust"
                val defaultPath = if (isNovel) {
                    "/v1/novel/follow?restrict=all&offset=${((page - 1).coerceAtLeast(0)) * 30}"
                } else {
                    "/v2/illust/follow?restrict=all&offset=${((page - 1).coerceAtLeast(0)) * 30}"
                }
                fetchPagedByCursor(key, page, defaultPath, isNovel, paging ?: defaultPaging)
            }

            else -> {
                val activePaging = paging ?: defaultPaging
                if (category == 0) {
                    coroutineScope {
                        val illustJob = async {
                            runCatching {
                                fetchPagedByCursor(
                                    cursorKey = "home_rec_illust",
                                    page = page,
                                    fallbackPath = "/v1/illust/recommended",
                                    isNovel = false,
                                    paging = activePaging,
                                )
                            }.getOrNull()
                        }
                        val mangaJob = async {
                            runCatching {
                                fetchPagedByCursor(
                                    cursorKey = "home_rec_manga",
                                    page = page,
                                    fallbackPath = "/v1/illust/recommended?content_type=manga",
                                    isNovel = false,
                                    paging = activePaging,
                                )
                            }.getOrNull()
                        }
                        val illusts = illustJob.await()
                        val mangas = mangaJob.await()
                        if (illusts == null && mangas == null) {
                            throw PixivException("network")
                        }
                        interleaveRecommendedStreams(illusts.orEmpty(), mangas.orEmpty())
                    }
                } else {
                    val isNovel = category == 3
                    val key = when (category) {
                        3 -> "home_rec_novel"
                        2 -> "home_rec_manga"
                        1 -> "home_rec_illust_only"
                        else -> "home_rec_illust"
                    }
                    val defaultPath = when (category) {
                        3 -> "/v1/novel/recommended"
                        2 -> "/v1/illust/recommended?content_type=manga"
                        1 -> "/v1/illust/recommended?content_type=illust"
                        else -> "/v1/illust/recommended"
                    }
                    fetchPagedByCursor(key, page, defaultPath, isNovel, activePaging)
                }
            }
        }
    }

    private suspend fun fetchPagedByCursor(
        cursorKey: String,
        page: Int,
        fallbackPath: String,
        isNovel: Boolean,
        paging: HomePaging,
    ): List<SearchItem> {
        val target = if (page > 1) paging.paths[cursorKey] ?: fallbackPath else fallbackPath
        if (target.isEmpty()) return emptyList()
        val (code, body) = getAppJson(target)
        if (code != 200) throw PixivException("HTTP $code", code)
        val json = JSONObject(body)
        val items = if (isNovel) parseNovelList(json.getJSONArray("novels"))
            else parseIllustList(json.getJSONArray("illusts"))
        paging.rememberNextUrl(cursorKey, json, target)
        return items
    }

    suspend fun rankingPage(
        page: Int,
        category: SearchCategory?,
        mode: RankingMode,
        date: String? = null,
    ): List<SearchItem> = withContext(Dispatchers.IO) {
        val validDate = date?.trim()?.takeIf { PixivApi.RANKING_DATE_ISO_REGEX.matches(it) }
        val offset = ((page - 1).coerceAtLeast(0)) * 30
        val appMode = when (category) {
            SearchCategory.MANGA -> when (mode) {
                RankingMode.DAILY -> "day_manga"
                RankingMode.WEEKLY -> "week_manga"
                RankingMode.MONTHLY -> "month_manga"
                RankingMode.ROOKIE -> "week_rookie_manga"
            }

            else -> when (mode) {
                RankingMode.DAILY -> "day"
                RankingMode.WEEKLY -> "week"
                RankingMode.MONTHLY -> "month"
                RankingMode.ROOKIE -> "day_rookie"
            }
        }
        val dateSuffix = validDate?.let { "&date=$it" }.orEmpty()
        val (code, body) = getAppJson(
            "/v1/illust/ranking?mode=$appMode&filter=for_android&offset=$offset$dateSuffix",
        )
        if (code == 404 && validDate != null) return@withContext emptyList()
        if (code != 200) throw PixivException("HTTP $code", code)
        val json = JSONObject(body)
        parseIllustList(json.optJSONArray("illusts"), forcedCategory = category)
    }

    suspend fun illustDiscovery(limit: Int): List<SearchItem> = withContext(Dispatchers.IO) {
        val (code, body) = getAppJson("/v1/illust/recommended")
        if (code != 200) return@withContext emptyList()
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return@withContext emptyList()
        parseIllustList(json.optJSONArray("illusts")).take(limit)
    }

    suspend fun novelDiscovery(limit: Int): List<SearchItem> = withContext(Dispatchers.IO) {
        val (code, body) = getAppJson("/v1/novel/recommended")
        if (code != 200) return@withContext emptyList()
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return@withContext emptyList()
        parseNovelList(json.optJSONArray("novels")).take(limit)
    }

    suspend fun trendingTags(limit: Int, includeAdult: Boolean): List<String> =
        trendingTagItems(limit = limit, includeAdult = includeAdult).map { it.tag }

    suspend fun trendingTagItems(limit: Int, includeAdult: Boolean): List<TrendingTagItem> =
        withContext(Dispatchers.IO) {
            val (code, body) = getAppJson("/v1/trending-tags/illust?filter=for_android")
            if (code != 200) throw PixivException("HTTP $code", code)
            val json = runCatching { JSONObject(body) }.getOrNull() ?: return@withContext emptyList()
            val list = parseTrendingTagItems(json)
            if (includeAdult) {
                list.take(limit)
            } else {
                list.filterNot {
                    it.xRestrict > 0 ||
                        it.tag.equals("R-18", true) ||
                        it.tag.equals("R-18G", true)
                }.take(limit)
            }
        }

    // ------------------------------------------------------------------ works

    suspend fun illust(id: String): IllustDetail? = withContext(Dispatchers.IO) {
        if (!isValidPathId(id)) return@withContext null
        val (code, body) = getAppJson("/v1/illust/detail?illust_id=$id")
        if (code == 404) return@withContext null
        if (code != 200) throw PixivException("HTTP $code", code)
        val obj = JSONObject(body).optJSONObject("illust") ?: return@withContext null
        val detail = parseIllustDetail(obj)
        val baseSeries = detail.series
        if (baseSeries != null) {
            val episodes = runCatching { illustSeriesEpisodes(baseSeries.seriesId) }.getOrDefault(emptyList())
            val resolved = resolveSeriesNavFromEpisodes(
                seriesId = baseSeries.seriesId,
                seriesTitle = baseSeries.title,
                currentId = detail.id,
                episodes = episodes,
            )
            if (resolved != null) return@withContext detail.copy(series = resolved)
        }
        detail
    }

    /** Lightweight single-request artwork preview for numeric ID direct-jump suggestions. */
    suspend fun illustPreview(id: String): SearchItem? = withContext(Dispatchers.IO) {
        if (!isValidPathId(id)) return@withContext null
        val (code, body) = getAppJson("/v1/illust/detail?illust_id=$id")
        if (code == 404) return@withContext null
        if (code != 200) throw PixivException("HTTP $code", code)
        val obj = JSONObject(body).optJSONObject("illust") ?: return@withContext null
        parseIllustList(JSONArray().put(obj)).firstOrNull()
    }

    /** Lightweight single-request novel preview for numeric ID direct-jump suggestions. */
    suspend fun novelPreview(id: String): SearchItem? = withContext(Dispatchers.IO) {
        if (!isValidPathId(id)) return@withContext null
        val (code, body) = getAppJson("/v2/novel/detail?novel_id=$id")
        if (code == 404) return@withContext null
        if (code != 200) throw PixivException("HTTP $code", code)
        val obj = JSONObject(body).optJSONObject("novel") ?: return@withContext null
        parseNovelList(JSONArray().put(obj)).firstOrNull()
    }

    internal suspend fun ugoiraMetadata(id: String): UgoiraMetadata = withContext(Dispatchers.IO) {
        require(isValidPathId(id))
        val (code, body) = getAppJson("/v1/ugoira/metadata?illust_id=$id")
        if (code != 200) throw PixivException("HTTP $code")
        parseUgoiraMetadata(JSONObject(body).getJSONObject("ugoira_metadata"))
    }

    suspend fun illustPages(id: String): List<IllustPage> = withContext(Dispatchers.IO) {
        if (!isValidPathId(id)) return@withContext emptyList()
        val (code, body) = try {
            getAppJson("/v1/illust/detail?illust_id=$id")
        } catch (e: IOException) {
            return@withContext emptyList()
        }
        if (code != 200) return@withContext emptyList()
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return@withContext emptyList()
        parseIllustPages(json)
    }

    suspend fun novel(id: String): NovelDetail? = withContext(Dispatchers.IO) {
        if (!isValidPathId(id)) return@withContext null
        val (detailPair, webviewPair) = coroutineScope {
            val detail = async { getAppJson("/v2/novel/detail?novel_id=$id") }
            val webview = async { runCatching { getAppText("/webview/v2/novel?id=$id&viewer_version=20221031_ai") }.getOrNull() }
            detail.await() to webview.await()
        }
        val (code, body) = detailPair
        if (code == 404) return@withContext null
        if (code != 200) throw PixivException("HTTP $code", code)
        val novelObj = JSONObject(body).optJSONObject("novel") ?: return@withContext null

        val webviewObj = webviewPair?.takeIf { it.first == 200 }?.let { (_, html) ->
            extractWebviewNovelJson(html)
        }

        val fallbackText = if (webviewObj == null) {
            runCatching {
                val (textCode, textBody) = getAppJson("/v1/novel/text?novel_id=$id")
                if (textCode == 200) JSONObject(textBody).optString("novel_text") else ""
            }.getOrDefault("")
        } else {
            ""
        }

        val parsed = parseNovelDetail(novelObj, webviewObj, fallbackText)
        val baseSeries = parsed.series
        if (baseSeries != null && (baseSeries.order <= 0 || (baseSeries.prev == null && baseSeries.next == null))) {
            val episodes = runCatching { novelSeriesAllEpisodes(baseSeries.seriesId) }.getOrDefault(emptyList())
            val resolved = resolveSeriesNavFromEpisodes(
                seriesId = baseSeries.seriesId,
                seriesTitle = baseSeries.title,
                currentId = parsed.id,
                episodes = episodes,
            )
            if (resolved != null) return@withContext parsed.copy(series = resolved)
        }
        parsed
    }

    // -------------------------------------------------------------- comments

    suspend fun comments(
        workId: String,
        novel: Boolean,
        nextCursor: String?,
        parentCommentId: String?,
    ): CommentPage {
        if (!workId.isCommentId() || parentCommentId?.isCommentId() == false) {
            throw PixivException("Invalid comment target", 400)
        }
        val feed = CommentFeed(workId, novel, parentCommentId)
        val (code, body) = getAppJson(feed.path(nextCursor))
        if (code in 400..499 && isCommentsDisabledError(body)) {
            return CommentPage(comments = emptyList(), nextCursor = null, total = 0, commentsDisabled = true)
        }
        if (code != 200) throw PixivException("HTTP $code", code)
        runCatching {
            val first = JSONObject(body).optJSONArray("comments")?.optJSONObject(0)
            if (first != null) {
                log("comment translation keys (novel=$novel): ${summarizeTranslationKeys(first)}")
            }
        }
        return feed.parse(body, nextCursor, userIdProvider())
    }

    suspend fun commentTotalCount(workId: String, novel: Boolean): Int? {
        if (!workId.isCommentId()) return null
        val path = if (novel) "/v2/novel/detail?novel_id=$workId" else "/v1/illust/detail?illust_id=$workId"
        val (code, body) = getAppJson(path)
        if (code != 200) return null
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val obj = root.optJSONObject(if (novel) "novel" else "illust") ?: return null
        return obj.optInt("total_comments", -1).takeIf { it >= 0 }
    }

    suspend fun commentStamps(): List<CommentStamp> {
        val (code, body) = getAppJson("/v1/stamps")
        if (code != 200) throw PixivException("HTTP $code", code)
        return parseCommentStamps(body)
    }

    suspend fun commentEmojis(): List<CommentEmoji> {
        val (code, body) = getAppJson("/v1/emoji")
        if (code != 200) throw PixivException("HTTP $code", code)
        return parseCommentEmojis(body)
    }

    suspend fun addComment(
        workId: String,
        novel: Boolean,
        text: String,
        parentCommentId: String?,
        expectedUserId: String?,
        stampId: Int?,
    ): CommentWriteResult {
        val message = text.trim()
        if (!workId.isCommentId() || parentCommentId?.isCommentId() == false ||
            (message.isEmpty() && stampId == null) || (stampId != null && stampId <= 0) ||
            message.codePointCount(0, message.length) > COMMENT_TEXT_LIMIT
        ) {
            return CommentWriteResult.Failure(400)
        }
        val form = FormBody.Builder()
            .add(if (novel) "novel_id" else "illust_id", workId)
            .add("comment", message)
            .apply { if (stampId != null) add("stamp_id", stampId.toString()) }
            .apply { if (parentCommentId != null) add("parent_comment_id", parentCommentId) }
            .build()
        return postComment(novel, form, expectedUserId, delete = false, parentId = parentCommentId)
    }

    suspend fun deleteComment(
        workId: String,
        novel: Boolean,
        commentId: String,
        expectedUserId: String?,
    ): CommentWriteResult {
        if (!workId.isCommentId() || !commentId.isCommentId()) return CommentWriteResult.Failure(400)
        val form = FormBody.Builder().add("comment_id", commentId).build()
        return postComment(novel, form, expectedUserId, delete = true)
    }

    private val commentClient by lazy {
        client.newBuilder().retryOnConnectionFailure(false).followRedirects(false).build()
    }

    private suspend fun postComment(
        novel: Boolean,
        form: FormBody,
        expectedUserId: String?,
        delete: Boolean,
        parentId: String? = null,
    ): CommentWriteResult {
        val account = expectedUserId ?: userIdProvider()
        if (account != userIdProvider()) return CommentWriteResult.Failure(401)
        val token = try {
            ensureAccessToken() ?: return CommentWriteResult.Failure(401)
        } catch (e: IOException) {
            // The comment request has not started yet.
            return CommentWriteResult.Failure((e as? PixivException)?.code ?: -1)
        }
        val kind = if (novel) "novel" else "illust"
        val action = if (delete) "delete" else "add"
        val url = "$appApiBaseUrl/v1/$kind/comment/$action"
        // OkHttp can follow a 503 with Retry-After: 0 even when connection retries are disabled.
        val once = object : RequestBody() {
            override fun contentType() = form.contentType()
            override fun contentLength() = form.contentLength()
            override fun isOneShot() = true
            override fun writeTo(sink: BufferedSink) = form.writeTo(sink)
        }
        return requestSemaphore.withPermit {
            if (account != userIdProvider()) return CommentWriteResult.Failure(401)
            if (clockMillis() < rateLimitUntilMs) return CommentWriteResult.RateLimited()
            val request = appRequest(url, "application/json", token).post(once).build()
            val response = try {
                commentClient.newCall(request).awaitHttpTextResponse()
            } catch (_: IOException) {
                return CommentWriteResult.Unknown
            }
            if (response.code == 429) recordRateLimit(url.startsWith("http://"), response.retryAfterSeconds)
            response.commentResult(delete, account, parentId)
        }
    }

    // ------------------------------------------------------------- engagement

    suspend fun addBookmark(id: String, novel: Boolean, restrict: String = "public"): String? =
        withContext(Dispatchers.IO) {
            if (!isValidPathId(id)) return@withContext null
            val path = if (novel) "/v2/novel/bookmark/add" else "/v2/illust/bookmark/add"
            val idField = if (novel) "novel_id" else "illust_id"
            val form = FormBody.Builder()
                .add(idField, id)
                .add("restrict", restrict)
                .build()
            val (code, _) = postAppForm(path, form)
            log("app addBookmark(novel=$novel, restrict=$restrict) -> HTTP $code")
            if (code == 429) throw PixivException("HTTP 429", 429)
            if (code !in 200..299) return@withContext null
            clearGetCache()
            id
        }

    suspend fun removeBookmark(id: String, novel: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (!isValidPathId(id)) return@withContext false
        val path = if (novel) "/v1/novel/bookmark/delete" else "/v1/illust/bookmark/delete"
        val idField = if (novel) "novel_id" else "illust_id"
        val form = FormBody.Builder()
            .add(idField, id)
            .build()
        val (code, _) = postAppForm(path, form)
        log("app removeBookmark(novel=$novel) -> HTTP $code")
        if (code == 429) throw PixivException("HTTP 429", 429)
        if (code == 404) {
            clearGetCache()
            return@withContext true
        }
        val ok = code in 200..299
        if (ok) clearGetCache()
        ok
    }

    suspend fun setBookmarkVisibility(id: String, novel: Boolean, makePrivate: Boolean): Boolean {
        val restrict = if (makePrivate) "private" else "public"
        return addBookmark(id, novel, restrict) != null
    }

    suspend fun followUser(userId: String, privateOnly: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        if (!isValidPathId(userId)) return@withContext false
        val restrict = if (privateOnly) "private" else "public"
        val form = FormBody.Builder()
            .add("user_id", userId)
            .add("restrict", restrict)
            .build()
        val (code, _) = postAppForm("/v1/user/follow/add", form)
        log("app followUser(restrict=$restrict) -> HTTP $code")
        if (code == 429) throw PixivException("HTTP 429", 429)
        val ok = code in 200..299
        if (ok) clearGetCache()
        ok
    }

    suspend fun setFollowVisibility(userId: String, makePrivate: Boolean): Boolean =
        followUser(userId, privateOnly = makePrivate)

    suspend fun unfollowUser(userId: String): Boolean = withContext(Dispatchers.IO) {
        if (!isValidPathId(userId)) return@withContext false
        val form = FormBody.Builder()
            .add("user_id", userId)
            .build()
        val (code, _) = postAppForm("/v1/user/follow/delete", form)
        log("app unfollowUser -> HTTP $code")
        if (code == 429) throw PixivException("HTTP 429", 429)
        if (code == 404) {
            clearGetCache()
            return@withContext true
        }
        val ok = code in 200..299
        if (ok) clearGetCache()
        ok
    }

    // -------------------------------------------------------------- bookmarks

    suspend fun bookmarks(
        userId: String,
        offset: Int,
        privateOnly: Boolean,
    ): List<BookmarkItem> = withContext(Dispatchers.IO) {
        if (!isValidPathId(userId)) return@withContext emptyList()
        val restrict = if (privateOnly) "private" else "public"
        val illustCursorKey = "bm_illust_${userId}_$restrict"
        val novelCursorKey = "bm_novel_${userId}_$restrict"

        val illustPath = if (offset == 0) {
            bookmarkNextCursor.remove(illustCursorKey)
            "/v1/user/bookmarks/illust?user_id=$userId&restrict=$restrict"
        } else {
            bookmarkNextCursor[illustCursorKey] ?: return@withContext emptyList()
        }
        val novelPath = if (offset == 0) {
            bookmarkNextCursor.remove(novelCursorKey)
            "/v1/user/bookmarks/novel?user_id=$userId&restrict=$restrict"
        } else {
            bookmarkNextCursor[novelCursorKey]
        }

        val (artPair, novelPair) = coroutineScope {
            val a = async { getAppJson(illustPath) }
            val n = if (novelPath != null) async { getAppJson(novelPath) } else null
            a.await() to n?.await()
        }

        val (artCode, artBody) = artPair
        if (artCode == 429) throw PixivException("HTTP 429", 429)
        val artworks = if (artCode == 200) {
            val json = JSONObject(artBody)
            updateBookmarkCursor(illustCursorKey, json)
            parseIllustBookmarks(json.optJSONArray("illusts"))
        } else {
            emptyList()
        }

        val novels = if (novelPair != null) {
            val (nCode, nBody) = novelPair
            if (nCode == 429) throw PixivException("HTTP 429", 429)
            if (nCode == 200) {
                val json = JSONObject(nBody)
                updateBookmarkCursor(novelCursorKey, json)
                parseNovelBookmarks(json.optJSONArray("novels"))
            } else {
                emptyList()
            }
        } else {
            emptyList()
        }

        artworks + novels
    }

    suspend fun userBookmarksTotal(id: String): Int? = withContext(Dispatchers.IO) {
        if (!isValidPathId(id)) return@withContext null
        val (code, body) = getAppJson("/v1/user/detail?user_id=$id")
        if (code != 200) return@withContext null
        val profile = runCatching { JSONObject(body).optJSONObject("profile") }.getOrNull()
            ?: return@withContext null
        profile.optInt("total_illust_bookmarks_public", 0)
    }

    // ------------------------------------------------------------------- user

    suspend fun user(id: String): UserProfile? = withContext(Dispatchers.IO) {
        if (!isValidPathId(id)) return@withContext null
        val (code, body) = getAppJson("/v1/user/detail?user_id=$id")
        if (code == 404) return@withContext null
        if (code != 200) throw PixivException("HTTP $code", code)
        val root = JSONObject(body)
        val userObj = root.optJSONObject("user") ?: return@withContext null
        val profile = root.optJSONObject("profile")
        val avatar = userObj.optJSONObject("profile_image_urls")?.optString("medium").orEmpty()
        val socialLinks = buildList {
            profile?.optString("twitter_url")?.takeIf { it.isNotEmpty() && it != "null" }?.let(::add)
            profile?.optString("pawoo_url")?.takeIf { it.isNotEmpty() && it != "null" }?.let(::add)
        }
        val comment = userObj.optString("comment").takeIf { it != "null" }.orEmpty()
            .ifBlank { profile?.optString("comment").orEmpty().takeIf { it != "null" }.orEmpty() }
        UserProfile(
            id = userObj.optString("id").ifEmpty { id },
            name = userObj.optString("name"),
            avatarUrl = avatar,
            backgroundUrl = profile?.optString("background_image_url").orEmpty().takeIf { it != "null" }.orEmpty(),
            comment = comment,
            following = profile?.optInt("total_follow_users") ?: 0,
            mypixivCount = profile?.optInt("total_mypixiv_users") ?: 0,
            premium = profile?.optBoolean("is_premium") ?: false,
            webpage = profile?.optString("webpage")?.takeIf { it.isNotEmpty() && it != "null" },
            isFollowed = userObj.optBoolean("is_followed", false),
            socialLinks = socialLinks,
        )
    }

    suspend fun userWorkCount(id: String): Int = withContext(Dispatchers.IO) {
        if (!isValidPathId(id)) return@withContext 0
        val (code, body) = getAppJson("/v1/user/detail?user_id=$id")
        if (code != 200) return@withContext 0
        val profile = runCatching { JSONObject(body).optJSONObject("profile") }.getOrNull() ?: return@withContext 0
        profile.optInt("total_illusts", 0) + profile.optInt("total_manga", 0)
    }

    suspend fun userFollowing(id: String, offset: Int, privateOnly: Boolean = false): List<UserSearchItem> {
        val restrict = if (privateOnly) "private" else "public"
        return userRelationList("/v1/user/following?user_id=$id&restrict=$restrict&offset=$offset")
    }

    suspend fun userFollowers(id: String, offset: Int): List<UserSearchItem> =
        userRelationList("/v1/user/follower?user_id=$id&offset=$offset")

    suspend fun userMyPixiv(id: String, offset: Int): List<UserSearchItem> =
        userRelationList("/v1/user/mypixiv?user_id=$id&offset=$offset")

    /** Lightweight poll of latest illustrations/manga & novels from followed creators. */
    suspend fun followingLatestWorks(): List<SearchItem> = withContext(Dispatchers.IO) {
        val (artPair, novelPair) = coroutineScope {
            val art = async { runCatching { getAppJson("/v2/illust/follow?restrict=all") }.getOrNull() }
            val novel = async { runCatching { getAppJson("/v1/novel/follow?restrict=all") }.getOrNull() }
            art.await() to novel.await()
        }
        val illusts = artPair?.takeIf { it.first == 200 }?.let { (_, raw) ->
            runCatching { parseIllustList(JSONObject(raw).optJSONArray("illusts")) }.getOrDefault(emptyList())
        }.orEmpty()
        val novels = novelPair?.takeIf { it.first == 200 }?.let { (_, raw) ->
            runCatching { parseNovelList(JSONObject(raw).optJSONArray("novels")) }.getOrDefault(emptyList())
        }.orEmpty()
        (illusts + novels).sortedByDescending { it.id.toLongOrNull() ?: 0L }
    }

    /** Lightweight poll of latest updates on watched manga and novel series. */
    suspend fun watchedSeriesUpdates(): List<WatchedSeriesUpdate> = withContext(Dispatchers.IO) {
        val (mangaPair, novelPair) = coroutineScope {
            val manga = async { runCatching { getAppJson("/v1/watchlist/manga") }.getOrNull() }
            val novel = async { runCatching { getAppJson("/v1/watchlist/novel") }.getOrNull() }
            manga.await() to novel.await()
        }
        val mangaUpdates = mangaPair?.takeIf { it.first == 200 }?.let { (_, raw) ->
            runCatching { parseWatchlistResponse(JSONObject(raw), kind = "manga") }.getOrDefault(emptyList())
        }.orEmpty()
        val novelUpdates = novelPair?.takeIf { it.first == 200 }?.let { (_, raw) ->
            runCatching { parseWatchlistResponse(JSONObject(raw), kind = "novel") }.getOrDefault(emptyList())
        }.orEmpty()
        (mangaUpdates + novelUpdates).sortedByDescending {
            it.latestWorkId.toLongOrNull() ?: it.seriesId.toLongOrNull() ?: 0L
        }
    }

    private fun parseWatchlistResponse(root: JSONObject, kind: String): List<WatchedSeriesUpdate> {
        val array = listOf("series", "watchlist_${kind}s", "watchlist_$kind", "${kind}s", kind, "illusts")
            .firstNotNullOfOrNull { root.optJSONArray(it) }
            ?: return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val nestedSeries = obj.optJSONObject("series")
                val latestObj = listOf("latest_content", "latest_${kind}", "latest_work", kind, "illust", "novel")
                    .firstNotNullOfOrNull { obj.optJSONObject(it) }
                val hasNestedWork = latestObj != null || nestedSeries != null
                val seriesId = nestedSeries?.optString("id")?.takeIf { it.isNotEmpty() }
                    ?: obj.optString("series_id").takeIf { it.isNotEmpty() }
                    ?: obj.optString("id")
                if (seriesId.isEmpty()) continue
                val seriesTitle = nestedSeries?.optString("title")?.takeIf { it.isNotEmpty() }
                    ?: obj.optString("series_title").takeIf { it.isNotEmpty() }
                    ?: obj.optString("title")
                val latestId = latestObj?.optString("id")?.takeIf { it.isNotEmpty() }
                    ?: obj.optString("latest_content_id").takeIf { it.isNotEmpty() }
                    ?: if (nestedSeries != null) obj.optString("id") else ""
                val latestTitle = latestObj?.optString("title")?.takeIf { it.isNotEmpty() }
                    ?: if (nestedSeries != null) obj.optString("title") else ""
                val userObj = obj.optJSONObject("user") ?: latestObj?.optJSONObject("user")
                val cover = extractSeriesHeaderCover(
                    nestedSeries?.optJSONObject("cover_image_urls"),
                    obj.optJSONObject("cover_image_urls"),
                ).ifEmpty {
                    extractAjaxCoverUrls(obj.optJSONObject("cover")?.optJSONObject("urls"))
                }.ifEmpty {
                    obj.optJSONObject("cover")?.optString("url").cleanUrl()
                }.ifEmpty {
                    obj.optString("cover_image").cleanUrl()
                }.ifEmpty {
                    obj.optString("coverImage").cleanUrl()
                }.ifEmpty {
                    nestedSeries?.optString("url").cleanUrl()
                }.ifEmpty {
                    obj.optString("url").cleanUrl()
                }.ifEmpty {
                    extractFallbackWorkCover(
                        obj.optJSONObject("image_urls")
                            ?: obj.optJSONObject("thumbnail_urls")
                            ?: latestObj?.optJSONObject("image_urls"),
                    )
                }
                val episodeCount = obj.optInt("published_content_count", obj.optInt("content_count", 0))
                if (!hasNestedWork && latestId.isEmpty() && episodeCount <= 0) continue
                val aiKey = if (kind == "novel") "novel_ai_type" else "illust_ai_type"
                add(
                    WatchedSeriesUpdate(
                        seriesId = seriesId,
                        seriesTitle = seriesTitle,
                        kind = kind,
                        authorId = userObj?.optString("id").orEmpty(),
                        authorName = userObj?.optString("name").orEmpty(),
                        latestWorkId = latestId,
                        latestWorkTitle = latestTitle,
                        coverUrl = cover,
                        episodeCount = episodeCount,
                        xRestrict = obj.optInt("x_restrict", latestObj?.optInt("x_restrict", 0) ?: 0),
                        aiType = obj.optInt(aiKey, latestObj?.optInt(aiKey, 0) ?: 0),
                    ),
                )
            }
        }
    }

    private suspend fun userRelationList(path: String): List<UserSearchItem> = withContext(Dispatchers.IO) {
        val (code, body) = getAppJson(path)
        if (code != 200) throw PixivException("HTTP $code", code)
        val arr = JSONObject(body).optJSONArray("user_previews") ?: return@withContext emptyList()
        buildList {
            for (i in 0 until arr.length()) {
                val entry = arr.optJSONObject(i) ?: continue
                val u = entry.optJSONObject("user") ?: continue
                val uid = u.optString("id")
                if (uid.isEmpty()) continue
                val previews = parseIllustList(entry.optJSONArray("illusts")).take(3)
                add(
                    UserSearchItem(
                        userId = uid,
                        userName = u.optString("name"),
                        avatarUrl = u.optJSONObject("profile_image_urls")?.optString("medium").orEmpty(),
                        comment = u.optString("comment"),
                        recentWorks = previews,
                    ),
                )
            }
        }
    }

    suspend fun userArtworkItemsPage(
        id: String,
        category: SearchCategory,
        offset: Int,
        limit: Int,
    ): List<SearchItem> = withContext(Dispatchers.IO) {
        if (!isValidPathId(id)) return@withContext emptyList()
        val type = if (category == SearchCategory.MANGA) "manga" else "illust"
        val (code, body) = getAppJson("/v1/user/illusts?user_id=$id&type=$type&filter=for_android&offset=$offset")
        if (code == 404) return@withContext emptyList()
        if (code != 200) throw PixivException("HTTP $code", code)
        val arr = JSONObject(body).optJSONArray("illusts") ?: return@withContext emptyList()
        parseIllustList(arr, forcedCategory = category).take(limit)
    }

    suspend fun userWorksPage(
        id: String,
        offset: Int,
        limit: Int,
    ): List<IllustDetail> = withContext(Dispatchers.IO) {
        if (!isValidPathId(id)) return@withContext emptyList()
        val (code, body) = getAppJson("/v1/user/illusts?user_id=$id&filter=for_android&offset=$offset")
        if (code == 404) return@withContext emptyList()
        if (code != 200) throw PixivException("HTTP $code", code)
        val arr = JSONObject(body).optJSONArray("illusts") ?: return@withContext emptyList()
        buildList {
            for (i in 0 until minOf(arr.length(), limit)) {
                val obj = arr.optJSONObject(i) ?: continue
                val detail = parseIllustDetail(obj)
                if (detail.id.isNotEmpty()) add(detail)
            }
        }
    }

    suspend fun userNovelWorksPage(
        id: String,
        offset: Int,
        limit: Int,
    ): List<SearchItem> = withContext(Dispatchers.IO) {
        if (!isValidPathId(id)) return@withContext emptyList()
        val (code, body) = getAppJson("/v1/user/novels?user_id=$id&filter=for_android&offset=$offset")
        if (code == 404) return@withContext emptyList()
        if (code != 200) throw PixivException("HTTP $code", code)
        val arr = JSONObject(body).optJSONArray("novels") ?: return@withContext emptyList()
        parseNovelList(arr).take(limit)
    }

    internal data class AppIllustCursorPage(
        val items: List<SearchItem>,
        val nextUrl: String?,
    )

    internal suspend fun userIllustsCursorPage(
        userId: String,
        nextUrl: String? = null,
        offset: Int = 0,
        type: String = "illust",
    ): AppIllustCursorPage = withContext(Dispatchers.IO) {
        if (!isValidPathId(userId)) return@withContext AppIllustCursorPage(emptyList(), null)
        val path = nextUrl?.takeIf { it.isNotBlank() }?.let(::toRelativeCursorPath)
            ?: "/v1/user/illusts?user_id=$userId&type=$type&filter=for_android&offset=$offset"
        val (code, body) = getAppJson(path)
        if (code == 404) return@withContext AppIllustCursorPage(emptyList(), null)
        if (code != 200) throw PixivException("HTTP $code", code)
        val json = JSONObject(body)
        val items = parseIllustList(json.optJSONArray("illusts"))
        val rawNext = json.optString("next_url").trim()
        val resolvedNext = rawNext.takeUnless { it.isEmpty() || it == "null" }
            ?.let(::toRelativeCursorPath)
            ?.takeUnless { it == path }
        AppIllustCursorPage(items = items, nextUrl = resolvedNext)
    }

    suspend fun authorNeighborWorks(
        userId: String,
        currentId: String,
        radius: Int,
    ): List<SearchItem> = withContext(Dispatchers.IO) {
        if (!isValidPathId(userId) || !isValidPathId(currentId)) return@withContext emptyList()
        val items = coroutineScope {
            val illustDeferred = async {
                runCatching { userIllustsCursorPage(userId = userId, type = "illust").items }
                    .onFailure { if (it is CancellationException) throw it }
                    .getOrDefault(emptyList())
            }
            val mangaDeferred = async {
                runCatching { userIllustsCursorPage(userId = userId, type = "manga").items }
                    .onFailure { if (it is CancellationException) throw it }
                    .getOrDefault(emptyList())
            }
            (illustDeferred.await() + mangaDeferred.await())
                .distinctBy { it.id }
                .sortedByDescending { it.id.toLongOrNull() ?: 0L }
        }
        if (items.isEmpty()) return@withContext emptyList()
        val center = items.indexOfFirst { it.id == currentId }
        if (center < 0) return@withContext items.take(radius * 2 + 1)
        val start = (center - radius).coerceAtLeast(0)
        val end = (center + radius + 1).coerceAtMost(items.size)
        items.subList(start, end)
    }

    // --------------------------------------------------------- related & search

    suspend fun relatedIllustsInit(id: String, limit: Int, keepOverflow: Boolean = true): RelatedIllustsPage = withContext(Dispatchers.IO) {
        if (!isValidPathId(id)) return@withContext RelatedIllustsPage()
        val (code, body) = getAppJson("/v2/illust/related?illust_id=$id&filter=for_android")
        if (code == 404) return@withContext RelatedIllustsPage()
        if (code != 200) throw PixivException("HTTP $code", code)
        val json = JSONObject(body)
        val all = parseIllustList(json.optJSONArray("illusts"))
        val head = all.take(limit)
        if (!keepOverflow) return@withContext RelatedIllustsPage(items = head)
        val tail = all.drop(limit)
        tail.forEach { relatedOverflowCache[it.id] = it }
        RelatedIllustsPage(
            items = head,
            nextIds = tail.map { it.id },
        )
    }

    suspend fun relatedIllustsByIds(ids: List<String>): List<SearchItem> = withContext(Dispatchers.IO) {
        ids.mapNotNull { id ->
            relatedOverflowCache.remove(id) ?: illust(id)?.let { d ->
                SearchItem(
                    id = d.id,
                    category = if (d.illustType == 1) SearchCategory.MANGA else SearchCategory.ILLUST,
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
        }
    }

    suspend fun searchArtworksPage(
        word: String,
        mode: SearchMode,
        page: Int,
        limit: Int,
        order: SearchSortOrder,
        rating: SearchRatingFilter,
        dateRange: SearchDateRange = SearchDateRange.ALL,
        category: SearchCategory? = null,
        aiFilter: SearchAiFilter = SearchAiFilter.ALL,
        minBookmarks: Int = 0,
        bookmarkScanMode: BookmarkScanMode = BookmarkScanMode.AUTO,
    ): SearchStreamPage = withContext(Dispatchers.IO) {
        if (word.isBlank()) return@withContext SearchStreamPage(emptyList(), hasMore = false, nextPage = page)
        val result = fetchAppSearchStreamJson(
            searchPath = "/v1/search/illust",
            previewPath = "/v1/search/popular-preview/illust",
            arrayKey = "illusts",
            word = word,
            mode = mode,
            page = page,
            order = order,
            dateRange = dateRange,
            aiFilter = aiFilter,
            minBookmarks = minBookmarks,
            novel = false,
            bookmarkScanMode = bookmarkScanMode,
        ) ?: return@withContext SearchStreamPage(
            emptyList(), hasMore = false, nextPage = page + 1, bookmarkScanMode = bookmarkScanMode,
        )
        val rawArr = result.json.optJSONArray("illusts")
        val rawCount = rawArr?.length() ?: 0
        val hasMore = !result.isPreview && hasAppSearchNextPage(result.json, rawCount)
        val parsed = parseIllustList(rawArr)
        val byCategory = when (category) {
            SearchCategory.ILLUST -> parsed.filter { it.category == SearchCategory.ILLUST }
            SearchCategory.MANGA -> parsed.filter { it.category == SearchCategory.MANGA }
            else -> parsed
        }
        val exactFiltered = if (result.verifyExactTags) {
            byCategory.filter { MultiTagQuery.matchesExactTags(it.tags, word) }
        } else {
            byCategory
        }
        val filtered = filterSearchResults(exactFiltered, rating, aiFilter, minBookmarks)
        SearchStreamPage(
            items = if (limit > 0) filtered.take(limit) else filtered,
            hasMore = hasMore,
            nextPage = page + 1,
            rawCount = rawCount,
            filteredByConditions = filtered.size < byCategory.size,
            bookmarkScanMode = result.scanMode,
        )
    }

    suspend fun searchNovelsPage(
        word: String,
        mode: SearchMode,
        page: Int,
        limit: Int,
        order: SearchSortOrder,
        rating: SearchRatingFilter,
        dateRange: SearchDateRange = SearchDateRange.ALL,
        aiFilter: SearchAiFilter = SearchAiFilter.ALL,
        minBookmarks: Int = 0,
        bookmarkScanMode: BookmarkScanMode = BookmarkScanMode.AUTO,
    ): SearchStreamPage = withContext(Dispatchers.IO) {
        if (word.isBlank()) return@withContext SearchStreamPage(emptyList(), hasMore = false, nextPage = page)
        val result = fetchAppSearchStreamJson(
            searchPath = "/v1/search/novel",
            previewPath = "/v1/search/popular-preview/novel",
            arrayKey = "novels",
            word = word,
            mode = mode,
            page = page,
            order = order,
            dateRange = dateRange,
            aiFilter = aiFilter,
            minBookmarks = minBookmarks,
            novel = true,
            bookmarkScanMode = bookmarkScanMode,
        ) ?: return@withContext SearchStreamPage(
            emptyList(), hasMore = false, nextPage = page + 1, bookmarkScanMode = bookmarkScanMode,
        )
        val rawArr = result.json.optJSONArray("novels")
        val rawCount = rawArr?.length() ?: 0
        val hasMore = !result.isPreview && hasAppSearchNextPage(result.json, rawCount)
        val parsed = parseNovelList(rawArr)
        val exactFiltered = if (result.verifyExactTags) {
            parsed.filter { MultiTagQuery.matchesExactTags(it.tags, word) }
        } else {
            parsed
        }
        val filtered = filterSearchResults(exactFiltered, rating, aiFilter, minBookmarks).let { list ->
            if (limit > 0) list.take(limit) else list
        }
        SearchStreamPage(
            items = filtered,
            hasMore = hasMore,
            nextPage = page + 1,
            rawCount = rawCount,
            filteredByConditions = filtered.size < parsed.size,
            bookmarkScanMode = result.scanMode,
        )
    }

    suspend fun searchPage(
        word: String,
        mode: SearchMode,
        page: Int,
        limit: Int,
        order: SearchSortOrder,
        rating: SearchRatingFilter,
        dateRange: SearchDateRange = SearchDateRange.ALL,
        aiFilter: SearchAiFilter = SearchAiFilter.ALL,
        minBookmarks: Int = 0,
    ): SearchPageResult = withContext(Dispatchers.IO) {
        if (word.isBlank()) return@withContext SearchPageResult(emptyList())
        val (artOutcome, novelOutcome) = coroutineScope {
            val a = async {
                runCatching {
                    searchArtworksPage(word, mode, page, limit, order, rating, dateRange, null, aiFilter, minBookmarks)
                }
            }
            val n = async {
                runCatching {
                    searchNovelsPage(word, mode, page, limit, order, rating, dateRange, aiFilter, minBookmarks)
                }
            }
            a.await() to n.await()
        }
        val artErr = artOutcome.exceptionOrNull()
        val novelErr = novelOutcome.exceptionOrNull()
        if (artErr is CancellationException) throw artErr
        if (novelErr is CancellationException) throw novelErr
        if ((artErr as? PixivException)?.code == 429) throw artErr
        if ((novelErr as? PixivException)?.code == 429) throw novelErr
        if (artErr != null && novelErr != null) throw artErr
        val items = ArrayList<SearchItem>()
        artOutcome.getOrNull()?.let { items += it.items }
        novelOutcome.getOrNull()?.let { items += it.items }
        SearchPageResult(items = items)
    }

    suspend fun searchTagAutocomplete(word: String, limit: Int = 10): List<TagSuggestion> =
        withContext(Dispatchers.IO) {
            val trimmed = word.trim()
            if (trimmed.isEmpty() || limit <= 0) return@withContext emptyList()
            val enc = URLEncoder.encode(trimmed, "UTF-8")
            val (code, body) = getAppJson(
                "/v2/search/autocomplete?word=$enc&merge_plain_keyword_results=true",
            )
            if (code == 429) throw PixivException("HTTP 429", 429)
            if (code != 200) return@withContext emptyList()
            val arr = runCatching { JSONObject(body).optJSONArray("tags") }.getOrNull()
                ?: return@withContext emptyList()
            buildList {
                val seen = HashSet<String>()
                for (i in 0 until arr.length()) {
                    if (size >= limit) break
                    val obj = arr.optJSONObject(i) ?: continue
                    val name = obj.optString("name").trim()
                    if (name.isEmpty() || !seen.add(name.lowercase())) continue
                    val translated = obj.optString("translated_name").trim()
                        .takeUnless { it.equals("null", ignoreCase = true) || it.equals(name, ignoreCase = true) }
                        .orEmpty()
                    add(TagSuggestion(tag = name, translatedName = translated))
                }
            }
        }

    private data class AppSearchFetchResult(
        val json: JSONObject,
        val isPreview: Boolean,
        val scanMode: BookmarkScanMode,
        val verifyExactTags: Boolean = false,
    )

    /**
     * Prefers native `bookmark_num_min` when available (Pixiv Premium). When rejected or
     * silently ignored, accelerates tag searches with a multi-tier `users入り` OR-group while
     * falling back to raw scanning on page 1 if no milestone-tagged works exist.
     */
    private suspend fun fetchAppSearchStreamJson(
        searchPath: String,
        previewPath: String,
        arrayKey: String,
        word: String,
        mode: SearchMode,
        page: Int,
        order: SearchSortOrder,
        dateRange: SearchDateRange,
        aiFilter: SearchAiFilter,
        minBookmarks: Int,
        novel: Boolean = false,
        bookmarkScanMode: BookmarkScanMode = BookmarkScanMode.AUTO,
    ): AppSearchFetchResult? {
        fun parsePage(body: String): JSONObject = parseSearchResponse(body).also {
            if (it.optJSONArray(arrayKey) == null) throw PixivException("network")
        }

        val popular = order == SearchSortOrder.POPULAR
        val canUseMilestone = minBookmarks > 0 &&
            mode.tagScope &&
            !popular &&
            bookmarkScanMode != BookmarkScanMode.RAW_SCAN
        val milestoneWord = if (canUseMilestone) {
            MultiTagQuery.appendBookmarkMilestoneClause(word, minBookmarks)
        } else {
            null
        }
        val milestoneMode = if (mode == SearchMode.EXACT) SearchMode.TAG else mode

        suspend fun fetchMilestonePage(clauseWord: String): JSONObject {
            val query = buildSearchQueryParams(
                word = clauseWord,
                mode = milestoneMode,
                page = page,
                order = order,
                dateRange = dateRange,
                aiFilter = aiFilter,
                minBookmarks = 0,
                novel = novel,
            )
            val (code, body) = getAppJson("$searchPath?$query")
            if (code != 200) throw PixivException("HTTP $code", code)
            return parsePage(body)
        }

        suspend fun fetchRawPage(): JSONObject {
            val query = buildSearchQueryParams(
                word = word,
                mode = mode,
                page = page,
                order = order,
                dateRange = dateRange,
                aiFilter = aiFilter,
                minBookmarks = 0,
                novel = novel,
            )
            val (code, body) = getAppJson("$searchPath?$query")
            if (code != 200) throw PixivException("HTTP $code", code)
            return parsePage(body)
        }

        // Case 1: popular sort already known unavailable -> popular-preview directly.
        if (popular && popularSortSupported == false) {
            if (page > 1) return null
            val previewQuery = buildSearchQueryParams(
                word = word,
                mode = mode,
                page = 1,
                order = order,
                dateRange = dateRange,
                aiFilter = aiFilter,
                minBookmarks = 0,
                includeSortAndOffset = false,
                novel = novel,
            )
            val (pCode, pBody) = getAppJson("$previewPath?$previewQuery")
            if (pCode == 429) throw PixivException("HTTP 429", 429)
            if (pCode != 200) throw PixivException("HTTP $pCode", pCode)
            return AppSearchFetchResult(
                json = parsePage(pBody),
                isPreview = true,
                scanMode = BookmarkScanMode.RAW_SCAN,
            )
        }

        // Case 2: stream already locked to MILESTONE_TAGS on an earlier page.
        if (bookmarkScanMode == BookmarkScanMode.MILESTONE_TAGS && milestoneWord != null) {
            return AppSearchFetchResult(
                json = fetchMilestonePage(milestoneWord),
                isPreview = false,
                scanMode = BookmarkScanMode.MILESTONE_TAGS,
                verifyExactTags = mode == SearchMode.EXACT,
            )
        }

        // Case 3: non-Premium already detected in this session -> go straight to MILESTONE_TAGS.
        if (bookmarkScanMode == BookmarkScanMode.AUTO && bookmarkMinUnavailable && milestoneWord != null) {
            val milestoneJson = fetchMilestonePage(milestoneWord)
            if (page == 1 && (milestoneJson.optJSONArray(arrayKey)?.length() ?: 0) == 0) {
                return AppSearchFetchResult(
                    json = fetchRawPage(),
                    isPreview = false,
                    scanMode = BookmarkScanMode.RAW_SCAN,
                )
            }
            return AppSearchFetchResult(
                json = milestoneJson,
                isPreview = false,
                scanMode = BookmarkScanMode.MILESTONE_TAGS,
                verifyExactTags = mode == SearchMode.EXACT,
            )
        }

        // Case 4: default / first Premium probe / RAW_SCAN / KEYWORD / TITLE / POPULAR.
        val tryMinimum = minBookmarks > 0 && !bookmarkMinUnavailable && bookmarkScanMode != BookmarkScanMode.RAW_SCAN
        var serverMin = if (tryMinimum) minBookmarks else 0
        while (true) {
            val query = buildSearchQueryParams(
                word = word,
                mode = mode,
                page = page,
                order = order,
                dateRange = dateRange,
                aiFilter = aiFilter,
                minBookmarks = serverMin,
                novel = novel,
            )
            val (code, body) = getAppJson("$searchPath?$query")
            if (code == 200) {
                val json = parsePage(body)
                if (popular) popularSortSupported = true
                val ignored = serverMin > 0 && arrayHasItemBelowMinBookmarks(json.optJSONArray(arrayKey), serverMin)
                if (ignored) {
                    bookmarkMinUnavailable = true
                    if (page == 1 && milestoneWord != null && bookmarkScanMode == BookmarkScanMode.AUTO) {
                        val milestoneJson = fetchMilestonePage(milestoneWord)
                        if ((milestoneJson.optJSONArray(arrayKey)?.length() ?: 0) > 0) {
                            return AppSearchFetchResult(
                                json = milestoneJson,
                                isPreview = false,
                                scanMode = BookmarkScanMode.MILESTONE_TAGS,
                                verifyExactTags = mode == SearchMode.EXACT,
                            )
                        }
                        return AppSearchFetchResult(
                            json = json,
                            isPreview = false,
                            scanMode = BookmarkScanMode.RAW_SCAN,
                        )
                    }
                } else if (tryMinimum && serverMin == 0) {
                    bookmarkMinUnavailable = true
                }
                val resolvedScan = when {
                    minBookmarks <= 0 -> BookmarkScanMode.AUTO
                    bookmarkScanMode == BookmarkScanMode.RAW_SCAN || bookmarkMinUnavailable -> BookmarkScanMode.RAW_SCAN
                    else -> BookmarkScanMode.AUTO
                }
                return AppSearchFetchResult(json = json, isPreview = false, scanMode = resolvedScan)
            }
            if (code != 400 && code != 403) throw PixivException("HTTP $code", code)
            if (serverMin > 0) {
                bookmarkMinUnavailable = true
                if (page == 1 && milestoneWord != null && bookmarkScanMode == BookmarkScanMode.AUTO) {
                    val milestoneJson = fetchMilestonePage(milestoneWord)
                    if ((milestoneJson.optJSONArray(arrayKey)?.length() ?: 0) > 0) {
                        return AppSearchFetchResult(
                            json = milestoneJson,
                            isPreview = false,
                            scanMode = BookmarkScanMode.MILESTONE_TAGS,
                            verifyExactTags = mode == SearchMode.EXACT,
                        )
                    }
                }
                serverMin = 0
                continue
            }
            if (!popular) throw PixivException("HTTP $code", code)
            popularSortSupported = false
            break
        }
        if (page > 1) return null
        val previewQuery = buildSearchQueryParams(
            word = word,
            mode = mode,
            page = 1,
            order = order,
            dateRange = dateRange,
            aiFilter = aiFilter,
            minBookmarks = 0,
            includeSortAndOffset = false,
            novel = novel,
        )
        val (pCode, pBody) = getAppJson("$previewPath?$previewQuery")
        if (pCode == 429) throw PixivException("HTTP 429", 429)
        if (pCode != 200) throw PixivException("HTTP $pCode", pCode)
        return AppSearchFetchResult(
            json = parsePage(pBody),
            isPreview = true,
            scanMode = BookmarkScanMode.RAW_SCAN,
        )
    }

    private fun buildSearchQueryParams(
        word: String,
        mode: SearchMode,
        page: Int,
        order: SearchSortOrder,
        dateRange: SearchDateRange,
        aiFilter: SearchAiFilter = SearchAiFilter.ALL,
        minBookmarks: Int = 0,
        includeSortAndOffset: Boolean = true,
        novel: Boolean = false,
    ): String {
        val enc = URLEncoder.encode(MultiTagQuery.toPixivQuery(word), "UTF-8")
        val target = mode.appTarget(novel)
        val sort = when (order) {
            SearchSortOrder.NEWEST -> "date_desc"
            SearchSortOrder.OLDEST -> "date_asc"
            SearchSortOrder.POPULAR -> "popular_desc"
        }
        val offset = ((page - 1).coerceAtLeast(0)) * 30
        val (startDate, endDate) = dateRange.resolveDateBounds(clockMillis())
        val dateSuffix = if (startDate != null && endDate != null) {
            "&start_date=$startDate&end_date=$endDate"
        } else {
            ""
        }
        val aiSuffix = if (aiFilter == SearchAiFilter.HIDE_AI) "&search_ai_type=0" else ""
        val bmkSuffix = if (minBookmarks > 0) "&bookmark_num_min=$minBookmarks" else ""
        val sortOffsetPart = if (includeSortAndOffset) "&sort=$sort&offset=$offset" else ""
        return "word=$enc&search_target=$target$sortOffsetPart&filter=for_android$dateSuffix$aiSuffix$bmkSuffix"
    }

    private fun arrayHasItemBelowMinBookmarks(array: JSONArray?, minBookmarks: Int): Boolean {
        if (array == null || minBookmarks <= 0) return false
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            if (item.has("total_bookmarks")) {
                val count = item.optInt("total_bookmarks", -1)
                if (count in 0 until minBookmarks) return true
            }
        }
        return false
    }

    private fun hasAppSearchNextPage(json: JSONObject, rawCount: Int): Boolean {
        if (rawCount <= 0) return false
        val nextUrl = json.optString("next_url").trim()
        return nextUrl.isNotEmpty() && !nextUrl.equals("null", ignoreCase = true)
    }

    private fun filterSearchResults(
        items: List<SearchItem>,
        rating: SearchRatingFilter,
        aiFilter: SearchAiFilter,
        minBookmarks: Int,
    ): List<SearchItem> = items.filter { item ->
        val ratingOk = when (rating) {
            SearchRatingFilter.ALL -> true
            SearchRatingFilter.SAFE -> item.xRestrict == 0
            SearchRatingFilter.R18 -> item.xRestrict > 0
        }
        val aiOk = when (aiFilter) {
            SearchAiFilter.ALL -> true
            SearchAiFilter.ONLY_AI -> item.aiType == 2
            SearchAiFilter.HIDE_AI -> item.aiType != 2
        }
        val bmkOk = minBookmarks <= 0 || item.bookmarkCount >= minBookmarks
        ratingOk && aiOk && bmkOk
    }

    suspend fun searchUsers(nick: String, page: Int): UserSearchResult = withContext(Dispatchers.IO) {
        if (nick.isBlank()) return@withContext UserSearchResult(emptyList())
        val enc = URLEncoder.encode(nick, "UTF-8")
        val offset = ((page - 1).coerceAtLeast(0)) * 30
        val (code, body) = getAppJson("/v1/search/user?word=$enc&offset=$offset&filter=for_android")
        if (code == 400 || code == 401 || code == 403) {
            return@withContext UserSearchResult(emptyList(), requiresLogin = true)
        }
        if (code != 200) throw PixivException("HTTP $code", code)
        val arr = JSONObject(body).optJSONArray("user_previews") ?: return@withContext UserSearchResult(emptyList())
        val users = buildList {
            for (i in 0 until arr.length()) {
                val entry = arr.optJSONObject(i) ?: continue
                val u = entry.optJSONObject("user") ?: continue
                val uid = u.optString("id")
                if (uid.isEmpty()) continue
                val previews = parseIllustList(entry.optJSONArray("illusts")).take(3)
                add(
                    UserSearchItem(
                        userId = uid,
                        userName = u.optString("name"),
                        avatarUrl = u.optJSONObject("profile_image_urls")?.optString("medium").orEmpty(),
                        comment = plainSnippet(u.optString("comment")),
                        recentWorks = previews,
                    ),
                )
            }
        }
        UserSearchResult(users = users)
    }

    // ------------------------------------------------------------------ series

    private fun String?.cleanUrl(): String =
        this?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }.orEmpty()

    private fun extractSeriesHeaderCover(vararg candidates: JSONObject?): String {
        for (urls in candidates) {
            if (urls == null) continue
            val url = urls.optString("large").cleanUrl()
                .ifEmpty { urls.optString("medium").cleanUrl() }
                .ifEmpty { urls.optString("square_medium").cleanUrl() }
            if (url.isNotEmpty()) return url
        }
        return ""
    }

    private fun extractAjaxCoverUrls(urls: JSONObject?): String {
        if (urls == null) return ""
        return urls.optString("medium").cleanUrl()
            .ifEmpty { urls.optString("original").cleanUrl() }
            .ifEmpty { urls.optString("480mw").cleanUrl() }
            .ifEmpty { urls.optString("240mw").cleanUrl() }
    }

    private fun extractFallbackWorkCover(urls: JSONObject?): String {
        if (urls == null) return ""
        return urls.optString("medium").cleanUrl()
            .ifEmpty { urls.optString("square_medium").cleanUrl() }
            .ifEmpty { urls.optString("large").cleanUrl() }
    }

    suspend fun novelSeries(seriesId: String): NovelSeries? = withContext(Dispatchers.IO) {
        parseNovelSeriesResponse(seriesId)?.first
    }

    suspend fun novelSeriesDetail(seriesId: String): SeriesDetail? = withContext(Dispatchers.IO) {
        val (meta, firstWorkId) = parseNovelSeriesResponse(seriesId) ?: return@withContext null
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
            firstWorkId = firstWorkId,
            officialTranslation = meta.officialTranslation,
        )
    }

    private suspend fun getNovelSeriesJson(seriesId: String, lastOrder: Int = 0): Pair<Int, String> {
        val query = if (lastOrder > 0) "&last_order=$lastOrder" else ""
        val primary = getAppJson("/v2/novel/series?series_id=$seriesId$query")
        if (primary.first != 404) return primary
        return getAppJson("/v1/novel/series?series_id=$seriesId$query")
    }

    private fun parseAndCacheNovelSeriesDetail(seriesId: String, root: JSONObject): Pair<NovelSeries, String>? {
        val detail = root.optJSONObject("novel_series_detail") ?: return null
        val novels = root.optJSONArray("novels")
        val firstNovel = root.optJSONObject("novel_series_first_novel")
        val user = detail.optJSONObject("user")
            ?: firstNovel?.optJSONObject("user")
            ?: novels?.optJSONObject(0)?.optJSONObject("user")
        val coverUrl = extractSeriesHeaderCover(
            detail.optJSONObject("cover_image_urls"),
            detail.optJSONObject("image_urls"),
        ).ifEmpty {
            extractAjaxCoverUrls(detail.optJSONObject("cover")?.optJSONObject("urls"))
        }.ifEmpty {
            detail.optJSONObject("cover")?.optString("url").cleanUrl()
        }.ifEmpty {
            detail.optString("url").cleanUrl()
        }.ifEmpty {
            extractFallbackWorkCover(firstNovel?.optJSONObject("image_urls"))
        }.ifEmpty {
            extractFallbackWorkCover(novels?.optJSONObject(0)?.optJSONObject("image_urls"))
        }
        val firstWorkId = firstNovel?.optString("id").cleanUrl()
            .ifEmpty { novels?.optJSONObject(0)?.optString("id").cleanUrl() }
        val meta = NovelSeries(
            id = detail.optString("id").ifEmpty { seriesId },
            title = detail.optString("title"),
            userId = user?.optString("id").orEmpty(),
            userName = user?.optString("name").orEmpty(),
            caption = detail.optString("caption"),
            coverUrl = coverUrl,
            total = detail.optInt("content_count", novels?.length() ?: 0),
            isConcluded = detail.optBoolean("is_concluded"),
            isWatched = detail.optBoolean("watchlist_added", false),
            userAvatarUrl = user?.optJSONObject("profile_image_urls")?.optString("medium").cleanUrl(),
            totalCharacterCount = detail.optInt("total_character_count", 0),
            officialTranslation = parseWorkOfficialTranslation(detail),
        )
        val pair = meta to firstWorkId
        synchronized(seriesEpisodesLock) { novelSeriesDetailCache[seriesId] = pair }
        return pair
    }

    private suspend fun parseNovelSeriesResponse(seriesId: String): Pair<NovelSeries, String>? {
        if (!isValidPathId(seriesId)) return null
        synchronized(seriesEpisodesLock) { novelSeriesDetailCache[seriesId] }?.let { return it }
        val (code, body) = getNovelSeriesJson(seriesId)
        if (code != 200) return null
        val root = JSONObject(body)
        return parseAndCacheNovelSeriesDetail(seriesId, root)
    }

    suspend fun illustSeriesDetail(seriesId: String, forceRefresh: Boolean = false): SeriesDetail? =
        withContext(Dispatchers.IO) {
            if (!isValidPathId(seriesId)) return@withContext null
            if (!forceRefresh) {
                synchronized(seriesEpisodesLock) { illustSeriesDetailCache[seriesId] }?.let { return@withContext it }
            }
            val (code, body) = getAppJson("/v1/illust/series?illust_series_id=$seriesId")
            if (code != 200) return@withContext null
            val root = JSONObject(body)
            parseAndCacheIllustSeriesDetail(seriesId, root)
        }

    private fun parseAndCacheIllustSeriesDetail(seriesId: String, root: JSONObject): SeriesDetail? {
        val detail = root.optJSONObject("illust_series_detail") ?: return null
        val illusts = root.optJSONArray("illusts")
        val user = detail.optJSONObject("user")
            ?: illusts?.optJSONObject(0)?.optJSONObject("user")
        val firstIllust = illusts?.let { arr ->
            if (arr.length() > 0) arr.optJSONObject(arr.length() - 1) else null
        }
        val latestIllust = illusts?.optJSONObject(0)
        val coverUrl = extractSeriesHeaderCover(detail.optJSONObject("cover_image_urls"))
            .ifEmpty { extractFallbackWorkCover(latestIllust?.optJSONObject("image_urls")) }
            .ifEmpty { extractFallbackWorkCover(firstIllust?.optJSONObject("image_urls")) }
        val result = SeriesDetail(
            id = detail.optString("id").ifEmpty { seriesId },
            kind = "manga",
            title = detail.optString("title"),
            caption = detail.optString("caption"),
            coverUrl = coverUrl,
            authorId = user?.optString("id").orEmpty(),
            authorName = user?.optString("name").orEmpty(),
            authorAvatarUrl = user?.optJSONObject("profile_image_urls")?.optString("medium").cleanUrl(),
            total = detail.optInt("series_work_count", illusts?.length() ?: 0),
            isConcluded = false,
            isWatched = detail.optBoolean("watchlist_added", false),
            totalCharacterCount = 0,
            createDate = detail.optString("create_date").cleanUrl(),
            firstWorkId = firstIllust?.optString("id").cleanUrl(),
            officialTranslation = parseWorkOfficialTranslation(detail),
        )
        synchronized(seriesEpisodesLock) { illustSeriesDetailCache[seriesId] = result }
        return result
    }

    suspend fun watchNovelSeries(seriesId: String, watch: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (!isValidPathId(seriesId)) return@withContext false
        val action = if (watch) "add" else "delete"
        val form = FormBody.Builder()
            .add("series_id", seriesId)
            .build()
        val (primaryCode, _) = postAppForm("/v1/watchlist/novel/$action", form)
        if (primaryCode == 429) throw PixivException("HTTP 429", 429)
        if (primaryCode in 200..299) {
            synchronized(seriesEpisodesLock) {
                novelSeriesDetailCache[seriesId]?.let { (existing, firstWorkId) ->
                    novelSeriesDetailCache[seriesId] = existing.copy(isWatched = watch) to firstWorkId
                }
            }
            return@withContext true
        }
        if (primaryCode == 404) {
            val (fallbackCode, _) = postAppForm("/v1/novel/series/watch/$action", form)
            if (fallbackCode == 429) throw PixivException("HTTP 429", 429)
            val ok = fallbackCode in 200..299
            if (ok) {
                synchronized(seriesEpisodesLock) {
                    novelSeriesDetailCache[seriesId]?.let { (existing, firstWorkId) ->
                        novelSeriesDetailCache[seriesId] = existing.copy(isWatched = watch) to firstWorkId
                    }
                }
            }
            return@withContext ok
        }
        false
    }

    suspend fun watchMangaSeries(seriesId: String, watch: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (!isValidPathId(seriesId)) return@withContext false
        val action = if (watch) "add" else "delete"
        val form = FormBody.Builder()
            .add("series_id", seriesId)
            .build()
        val (primaryCode, _) = postAppForm("/v1/watchlist/manga/$action", form)
        if (primaryCode == 429) throw PixivException("HTTP 429", 429)
        if (primaryCode in 200..299) {
            synchronized(seriesEpisodesLock) {
                illustSeriesDetailCache[seriesId]?.let { existing ->
                    illustSeriesDetailCache[seriesId] = existing.copy(isWatched = watch)
                }
            }
            return@withContext true
        }
        if (primaryCode == 404) {
            val (fallbackCode, _) = postAppForm("/v1/manga/series/watch/$action", form)
            if (fallbackCode == 429) throw PixivException("HTTP 429", 429)
            val ok = fallbackCode in 200..299
            if (ok) {
                synchronized(seriesEpisodesLock) {
                    illustSeriesDetailCache[seriesId]?.let { existing ->
                        illustSeriesDetailCache[seriesId] = existing.copy(isWatched = watch)
                    }
                }
            }
            return@withContext ok
        }
        false
    }

    suspend fun novelSeriesContent(seriesId: String, lastOrder: Int): SeriesContent? = withContext(Dispatchers.IO) {
        if (!isValidPathId(seriesId)) return@withContext null
        val (code, body) = getNovelSeriesJson(seriesId, lastOrder)
        if (code == 404) return@withContext null
        if (code != 200) throw PixivException("HTTP $code", code)
        if (lastOrder == 0) {
            runCatching { parseAndCacheNovelSeriesDetail(seriesId, JSONObject(body)) }
        }
        parseNovelSeriesContentPage(body, lastOrder).first
    }

    suspend fun novelSeriesAllEpisodes(seriesId: String): List<SeriesLink> = withContext(Dispatchers.IO) {
        if (!isValidPathId(seriesId)) return@withContext emptyList()
        val cacheKey = "n:$seriesId"
        synchronized(seriesEpisodesLock) { seriesEpisodesCache[cacheKey] }?.let { return@withContext it }

        val collected = ArrayList<SeriesLink>()
        val seenIds = HashSet<String>()
        var nextPath: String? = "/v2/novel/series?series_id=$seriesId"
        var lastOrder = 0
        var page = 0
        while (nextPath != null && page < MAX_SERIES_PAGES) {
            page++
            var (code, body) = getAppJson(nextPath)
            if (code == 404 && page == 1 && nextPath.startsWith("/v2/")) {
                nextPath = "/v1/novel/series?series_id=$seriesId"
                val fallback = getAppJson(nextPath)
                code = fallback.first
                body = fallback.second
            }
            if (code != 200) break
            if (page == 1) {
                runCatching { parseAndCacheNovelSeriesDetail(seriesId, JSONObject(body)) }
            }
            val (content, nextCursor) = parseNovelSeriesContentPage(body, lastOrder)
            if (content.episodes.isEmpty()) break
            var added = 0
            for (ep in content.episodes) {
                if (seenIds.add(ep.id)) {
                    collected.add(ep)
                    added++
                }
            }
            if (added == 0) break
            lastOrder = collected.lastOrNull()?.order ?: (lastOrder + content.episodes.size)
            nextPath = nextCursor?.takeIf { it != nextPath }
        }
        if (collected.isNotEmpty()) {
            synchronized(seriesEpisodesLock) { seriesEpisodesCache[cacheKey] = collected }
        }
        collected
    }

    private fun parseNovelSeriesContentPage(body: String, lastOrder: Int): Pair<SeriesContent, String?> {
        val root = JSONObject(body)
        val novels = root.optJSONArray("novels") ?: return SeriesContent(emptyList(), emptySet()) to null
        val episodes = ArrayList<SeriesLink>()
        val ids = LinkedHashSet<String>()
        for (i in 0 until novels.length()) {
            val n = novels.optJSONObject(i) ?: continue
            val id = n.optString("id")
            if (id.isEmpty()) continue
            ids.add(id)
            val explicitOrder = n.optInt("series_content_order").takeIf { it > 0 }
                ?: n.optJSONObject("series")?.optInt("content_order")?.takeIf { it > 0 }
            episodes.add(
                SeriesLink(
                    id = id,
                    title = n.optString("title"),
                    order = explicitOrder ?: (lastOrder + i + 1),
                    available = true,
                    thumbUrl = n.optJSONObject("image_urls")?.optString("medium").orEmpty(),
                    userName = n.optJSONObject("user")?.optString("name").orEmpty(),
                    illustType = -1,
                    pageCount = 0,
                    officialTitleTranslation = parseWorkOfficialTranslation(n)?.title,
                ),
            )
        }
        val nextUrl = root.optString("next_url").trim()
        val nextPath = nextUrl.takeIf { it.isNotEmpty() && it != "null" }?.let(::toRelativeCursorPath)
        return SeriesContent(episodes = episodes, allIds = ids) to nextPath
    }

    suspend fun illustSeriesEpisodes(seriesId: String): List<SeriesLink> = withContext(Dispatchers.IO) {
        if (!isValidPathId(seriesId)) return@withContext emptyList()
        val cacheKey = "i:$seriesId"
        synchronized(seriesEpisodesLock) { seriesEpisodesCache[cacheKey] }?.let { return@withContext it }

        val raw = ArrayList<Pair<String, RawSeriesIllust>>()
        val seenIds = HashSet<String>()
        var nextPath: String? = "/v1/illust/series?illust_series_id=$seriesId"
        var page = 0
        while (nextPath != null && page < MAX_SERIES_PAGES) {
            page++
            val (code, body) = getAppJson(nextPath)
            if (code != 200) break
            val root = JSONObject(body)
            if (page == 1) {
                parseAndCacheIllustSeriesDetail(seriesId, root)
            }
            val arr = root.optJSONArray("illusts") ?: break
            var added = 0
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                if (id.isEmpty() || !seenIds.add(id)) continue
                val type = o.optString("type")
                raw.add(
                    o.optString("create_date").trim() to RawSeriesIllust(
                        id = id,
                        title = o.optString("title"),
                        thumbUrl = o.optJSONObject("image_urls")?.optString("medium").orEmpty(),
                        userName = o.optJSONObject("user")?.optString("name").orEmpty(),
                        illustType = if (type == "manga") 1 else 0,
                        pageCount = o.optInt("page_count", 1),
                        officialTitleTranslation = parseWorkOfficialTranslation(o)?.title,
                    ),
                )
                added++
            }
            if (added == 0) break
            val nextUrl = root.optString("next_url").trim()
            val candidate = nextUrl.takeIf { it.isNotEmpty() && it != "null" }?.let(::toRelativeCursorPath)
            nextPath = candidate?.takeIf { it != nextPath }
        }
        if (raw.isEmpty()) return@withContext emptyList()

        // Pixiv App API `/v1/illust/series` returns episodes newest-first (descending); flip to
        // chronological 1..N unless timestamps already show ascending order.
        val firstDate = raw.first().first
        val lastDate = raw.last().first
        val alreadyAscending = raw.size >= 2 && firstDate.isNotEmpty() && lastDate.isNotEmpty() && firstDate < lastDate
        val ordered = if (alreadyAscending) raw else raw.asReversed()
        val episodes = ordered.mapIndexed { idx, (_, item) ->
            SeriesLink(
                id = item.id,
                title = item.title,
                order = idx + 1,
                available = true,
                thumbUrl = item.thumbUrl,
                userName = item.userName,
                illustType = item.illustType,
                pageCount = item.pageCount,
                officialTitleTranslation = item.officialTitleTranslation,
            )
        }
        synchronized(seriesEpisodesLock) { seriesEpisodesCache[cacheKey] = episodes }
        episodes
    }

    private data class RawSeriesIllust(
        val id: String,
        val title: String,
        val thumbUrl: String,
        val userName: String,
        val illustType: Int,
        val pageCount: Int,
        val officialTitleTranslation: OfficialTextTranslation? = null,
    )

    // ---------------------------------------------------------------- parsers

    private fun parseIllustList(
        array: JSONArray?,
        forcedCategory: SearchCategory? = null,
    ): List<SearchItem> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val id = o.optString("id")
                if (id.isEmpty()) continue
                val urls = o.optJSONObject("image_urls")
                val thumb = urls?.optString("square_medium").orEmpty()
                    .ifEmpty { urls?.optString("medium").orEmpty() }
                val full = urls?.optString("large").orEmpty()
                    .ifEmpty { urls?.optString("medium").orEmpty() }
                    .ifEmpty { thumb }
                val user = o.optJSONObject("user")
                val type = o.optString("type")
                val cat = when {
                    forcedCategory == SearchCategory.MANGA || type == "manga" -> SearchCategory.MANGA
                    else -> SearchCategory.ILLUST
                }
                add(
                    SearchItem(
                        id = id,
                        category = cat,
                        title = o.optString("title"),
                        thumbUrl = thumb,
                        fullUrl = full,
                        userId = user?.optString("id").orEmpty(),
                        userName = user?.optString("name").orEmpty(),
                        xRestrict = o.optInt("x_restrict", 0),
                        width = o.optInt("width"),
                        height = o.optInt("height"),
                        pageCount = o.optInt("page_count", 1).coerceAtLeast(1),
                        textCount = 0,
                        tags = parseAppTags(o.optJSONArray("tags")),
                        seriesTitle = o.optJSONObject("series")?.optString("title")
                            ?.takeIf { it.isNotEmpty() && it != "null" },
                        aiType = o.optInt("illust_ai_type", 0),
                        bookmarkCount = if (o.has("total_bookmarks")) o.optInt("total_bookmarks", -1) else -1,
                        viewCount = if (o.has("total_view")) o.optInt("total_view", -1) else -1,
                        sanityLevel = o.optInt("sanity_level", 0),
                        isBookmarked = o.optBoolean("is_bookmarked", false),
                        isMuted = o.optBoolean("is_muted", false),
                        createDate = o.optString("create_date"),
                    ),
                )
            }
        }
    }

    private fun parseNovelList(array: JSONArray?): List<SearchItem> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val id = o.optString("id")
                if (id.isEmpty()) continue
                val urls = o.optJSONObject("image_urls")
                val thumb = urls?.optString("medium").orEmpty()
                    .ifEmpty { urls?.optString("square_medium").orEmpty() }
                val full = urls?.optString("large").orEmpty().ifEmpty { thumb }
                val user = o.optJSONObject("user")
                val length = o.optInt("text_length", 0)
                add(
                    SearchItem(
                        id = id,
                        category = SearchCategory.NOVEL,
                        title = o.optString("title"),
                        thumbUrl = thumb,
                        fullUrl = full,
                        userId = user?.optString("id").orEmpty(),
                        userName = user?.optString("name").orEmpty(),
                        xRestrict = o.optInt("x_restrict", 0),
                        width = 0,
                        height = 0,
                        pageCount = 1,
                        textCount = length,
                        tags = parseAppTags(o.optJSONArray("tags")),
                        seriesTitle = o.optJSONObject("series")?.optString("title")
                            ?.takeIf { it.isNotEmpty() && it != "null" },
                        description = plainSnippet(o.optString("caption")),
                        readingTime = if (length > 0) (length / 400).coerceAtLeast(1) * 60 else 0,
                        aiType = o.optInt("novel_ai_type", o.optInt("ai_type", 0)),
                        bookmarkCount = if (o.has("total_bookmarks")) o.optInt("total_bookmarks", -1) else -1,
                        viewCount = if (o.has("total_view")) o.optInt("total_view", -1) else -1,
                        sanityLevel = o.optInt("sanity_level", 0),
                        isBookmarked = o.optBoolean("is_bookmarked", false),
                        isMuted = o.optBoolean("is_muted", false),
                        createDate = o.optString("create_date"),
                    ),
                )
            }
        }
    }

    private fun parseIllustDetail(o: JSONObject): IllustDetail {
        val urls = o.optJSONObject("image_urls")
        val small = urls?.optString("medium").orEmpty().ifEmpty { urls?.optString("square_medium").orEmpty() }
        val regular = urls?.optString("large").orEmpty().ifEmpty { small }
        val thumb = urls?.optString("square_medium").orEmpty().ifEmpty { small }
        val pageCount = o.optInt("page_count", 1).coerceAtLeast(1)
        val metaPages = o.optJSONArray("meta_pages")
        val original = if (pageCount > 1 && metaPages != null && metaPages.length() > 0) {
            metaPages.optJSONObject(0)?.optJSONObject("image_urls")?.optString("original").orEmpty()
                .ifEmpty { regular }
        } else {
            o.optJSONObject("meta_single_page")?.optString("original_image_url").orEmpty()
                .ifEmpty { regular }
        }
        val user = o.optJSONObject("user")
        val type = o.optString("type")
        val illustType = when (type) {
            "manga" -> 1
            "ugoira" -> 2
            else -> 0
        }
        val seriesObj = o.optJSONObject("series")?.takeIf { it.optString("id").isNotEmpty() }
        val seriesNav = seriesObj?.let {
            SeriesNav(
                seriesId = it.optString("id"),
                title = it.optString("title"),
                order = 0,
                prev = null,
                next = null,
            )
        }
        val id = o.optString("id")
        log("illust translation keys: ${summarizeTranslationKeys(o)}")
        return IllustDetail(
            id = id,
            title = o.optString("title"),
            userId = user?.optString("id").orEmpty(),
            userName = user?.optString("name").orEmpty(),
            thumbUrl = thumb,
            previewUrl = regular,
            originalUrl = original,
            pageCount = pageCount,
            illustType = illustType,
            xRestrict = o.optInt("x_restrict", 0),
            width = o.optInt("width"),
            height = o.optInt("height"),
            tags = parseAppTags(o.optJSONArray("tags")),
            bookmarkCount = o.optInt("total_bookmarks"),
            likeCount = 0,
            viewCount = o.optInt("total_view"),
            createDate = o.optString("create_date"),
            description = o.optString("caption"),
            userAvatarUrl = user?.optJSONObject("profile_image_urls")?.optString("medium").orEmpty(),
            series = seriesNav,
            bookmarkId = if (o.optBoolean("is_bookmarked", false) && id.isNotEmpty()) id else null,
            authorNeighborWorks = emptyList(),
            smallUrl = small,
            aiType = o.optInt("illust_ai_type", 0),
            tagTranslations = parseAppTagTranslations(o.optJSONArray("tags")),
            commentsDisabled = o.isCommentAccessDisabled(),
            commentCount = o.optInt("total_comments", -1).takeIf { it >= 0 },
            officialTranslation = parseWorkOfficialTranslation(o),
        )
    }

    private fun parseNovelDetail(
        detail: JSONObject,
        webviewNovel: JSONObject?,
        fallbackText: String,
    ): NovelDetail {
        val id = detail.optString("id")
        val user = detail.optJSONObject("user")
        val urls = detail.optJSONObject("image_urls")
        val cover = urls?.optString("large").orEmpty()
            .ifEmpty { urls?.optString("medium").orEmpty() }
            .ifEmpty { urls?.optString("square_medium").orEmpty() }
        val embedded = LinkedHashMap<String, NovelImage>()
        webviewNovel?.optJSONObject("images")?.let { images ->
            val keys = images.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val entry = images.optJSONObject(key) ?: continue
                val imgUrls = entry.optJSONObject("urls") ?: continue
                val preview = imgUrls.optString("480mw")
                    .ifEmpty { imgUrls.optString("240mw") }
                    .ifEmpty { imgUrls.optString("1200x1200") }
                    .ifEmpty { imgUrls.optString("original") }
                if (preview.isEmpty()) continue
                val full = imgUrls.optString("1200x1200")
                    .ifEmpty { imgUrls.optString("original") }
                    .ifEmpty { preview }
                embedded[key] = NovelImage(
                    imageId = entry.optString("novelImageId").ifEmpty { key },
                    displayUrl = preview,
                    originalUrl = full,
                )
            }
        }
        webviewNovel?.optJSONObject("illusts")?.let { illusts ->
            val keys = illusts.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (embedded.containsKey(key)) continue
                val entry = illusts.optJSONObject(key) ?: continue
                val imgUrls = entry.optJSONObject("illust")?.optJSONObject("images")
                    ?: entry.optJSONObject("urls")
                    ?: continue
                val preview = imgUrls.optString("medium")
                    .ifEmpty { imgUrls.optString("small") }
                    .ifEmpty { imgUrls.optString("regular") }
                    .ifEmpty { imgUrls.optString("original") }
                if (preview.isEmpty()) continue
                val full = imgUrls.optString("original")
                    .ifEmpty { imgUrls.optString("regular") }
                    .ifEmpty { preview }
                embedded[key] = NovelImage(imageId = key, displayUrl = preview, originalUrl = full)
            }
        }

        val seriesNav = parseWebviewSeriesNav(webviewNovel) ?: detail.optJSONObject("series")
            ?.takeIf { it.optString("id").isNotEmpty() }
            ?.let {
                SeriesNav(
                    seriesId = it.optString("id"),
                    title = it.optString("title"),
                    order = 0,
                    prev = null,
                    next = null,
                )
            }
        val text = webviewNovel?.optString("text")?.takeIf { it.isNotEmpty() } ?: fallbackText
        val length = detail.optInt("text_length", text.length)
        log("novel translation keys: detail=[${summarizeTranslationKeys(detail)}] webview=[${summarizeTranslationKeys(webviewNovel)}]")
        return NovelDetail(
            id = id,
            title = detail.optString("title"),
            userId = user?.optString("id").orEmpty(),
            userName = user?.optString("name").orEmpty(),
            coverUrl = cover,
            description = detail.optString("caption"),
            content = text,
            embeddedImages = embedded,
            tags = parseAppTags(detail.optJSONArray("tags")),
            xRestrict = detail.optInt("x_restrict", 0),
            isLoginOnly = false,
            characterCount = length,
            readingTime = if (length > 0) (length / 400).coerceAtLeast(1) * 60 else 0,
            bookmarkCount = detail.optInt("total_bookmarks"),
            likeCount = 0,
            viewCount = detail.optInt("total_view"),
            createDate = detail.optString("create_date"),
            series = seriesNav,
            bookmarkId = if (detail.optBoolean("is_bookmarked", false) && id.isNotEmpty()) id else null,
            aiType = detail.optInt("novel_ai_type", detail.optInt("ai_type", 0)),
            language = webviewNovel?.optString("language").orEmpty(),
            tagTranslations = parseAppTagTranslations(detail.optJSONArray("tags")),
            commentsDisabled = detail.isCommentAccessDisabled() || webviewNovel.isWebCommentOff(),
            commentCount = detail.optInt("total_comments", -1).takeIf { it >= 0 },
            officialTranslation = parseWorkOfficialTranslation(detail)
                ?: webviewNovel?.let(::parseWorkOfficialTranslation),
        )
    }

    private fun parseWebviewSeriesNav(webviewNovel: JSONObject?): SeriesNav? {
        if (webviewNovel == null) return null
        val nav = webviewNovel.optJSONObject("seriesNavigation") ?: return null
        val seriesId = webviewNovel.optString("seriesId")
            .ifEmpty { nav.optString("seriesId") }
            .takeIf { it.isNotEmpty() && it != "null" } ?: return null
        fun link(obj: JSONObject?): SeriesLink? {
            if (obj == null) return null
            val id = obj.optString("id").takeIf { it.isNotEmpty() && it != "null" } ?: return null
            return SeriesLink(
                id = id,
                title = obj.optString("title"),
                order = obj.optInt("order"),
                available = obj.optBoolean("viewable", obj.optBoolean("available", true)),
            )
        }
        val navOrder = nav.optInt("order")
        val (prev, next) = normalizeSeriesNeighbors(
            order = navOrder,
            prevCandidate = link(nav.optJSONObject("prevNovel")),
            nextCandidate = link(nav.optJSONObject("nextNovel")),
        )
        return SeriesNav(
            seriesId = seriesId,
            title = webviewNovel.optString("seriesTitle"),
            order = navOrder,
            prev = prev,
            next = next,
        )
    }

    private fun normalizeSeriesNeighbors(
        order: Int,
        prevCandidate: SeriesLink?,
        nextCandidate: SeriesLink?,
    ): Pair<SeriesLink?, SeriesLink?> {
        if (order <= 0) return prevCandidate to nextCandidate
        val candidates = listOfNotNull(prevCandidate, nextCandidate)
        val hasOrdered = candidates.any { it.order > 0 }
        if (!hasOrdered) return prevCandidate to nextCandidate
        val lower = candidates
            .filter { it.order in 1 until order }
            .maxByOrNull { it.order }
        val higher = candidates
            .filter { it.order > order }
            .minByOrNull { it.order }
        val resolvedPrev = lower ?: prevCandidate?.takeIf { it.order <= 0 }
        val resolvedNext = higher ?: nextCandidate?.takeIf { it.order <= 0 }
        return resolvedPrev to resolvedNext
    }

    private fun resolveSeriesNavFromEpisodes(
        seriesId: String,
        seriesTitle: String,
        currentId: String,
        episodes: List<SeriesLink>,
    ): SeriesNav? {
        val idx = episodes.indexOfFirst { it.id == currentId }
        if (idx < 0) return null
        val current = episodes[idx]
        return SeriesNav(
            seriesId = seriesId,
            title = seriesTitle,
            order = current.order,
            prev = episodes.getOrNull(idx - 1),
            next = episodes.getOrNull(idx + 1),
        )
    }

    private fun extractWebviewNovelJson(html: String): JSONObject? {
        val marker = Regex("""novel\s*:\s*\{""")
        val match = marker.find(html) ?: return null
        val start = html.indexOf('{', match.range.first)
        if (start < 0) return null
        var depth = 0
        var inString = false
        var escape = false
        for (i in start until html.length) {
            val ch = html[i]
            if (escape) {
                escape = false
                continue
            }
            if (inString) {
                when (ch) {
                    '\\' -> escape = true
                    '"' -> inString = false
                }
                continue
            }
            when (ch) {
                '"' -> inString = true
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) {
                        val slice = html.substring(start, i + 1)
                        return runCatching { JSONObject(slice) }.getOrNull()
                    }
                }
            }
        }
        return null
    }

    private fun parseIllustBookmarks(array: JSONArray?): List<BookmarkItem> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val id = o.optString("id")
                if (id.isEmpty()) continue
                val urls = o.optJSONObject("image_urls")
                val thumb = urls?.optString("square_medium").orEmpty()
                    .ifEmpty { urls?.optString("medium").orEmpty() }
                val full = urls?.optString("large").orEmpty().ifEmpty { thumb }
                val user = o.optJSONObject("user")
                val xRestrict = o.optInt("x_restrict", 0)
                val type = o.optString("type")
                add(
                    BookmarkItem(
                        id = id,
                        kind = HistoryEntry.KIND_ILLUST,
                        title = o.optString("title"),
                        thumbUrl = thumb,
                        userName = user?.optString("name").orEmpty(),
                        pageCount = o.optInt("page_count", 1).coerceAtLeast(1),
                        textCount = 0,
                        isAdult = xRestrict > 0,
                        illustType = when (type) {
                            "manga" -> 1
                            "ugoira" -> 2
                            else -> 0
                        },
                        userId = user?.optString("id").orEmpty(),
                        width = o.optInt("width"),
                        height = o.optInt("height"),
                        fullUrl = full,
                        xRestrict = xRestrict,
                        tags = parseAppTags(o.optJSONArray("tags")),
                        bookmarkId = id,
                        aiType = o.optInt("illust_ai_type", 0),
                    ),
                )
            }
        }
    }

    private fun parseNovelBookmarks(array: JSONArray?): List<BookmarkItem> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val id = o.optString("id")
                if (id.isEmpty()) continue
                val urls = o.optJSONObject("image_urls")
                val thumb = urls?.optString("medium").orEmpty()
                    .ifEmpty { urls?.optString("square_medium").orEmpty() }
                val user = o.optJSONObject("user")
                val xRestrict = o.optInt("x_restrict", 0)
                add(
                    BookmarkItem(
                        id = id,
                        kind = HistoryEntry.KIND_NOVEL,
                        title = o.optString("title"),
                        thumbUrl = thumb,
                        userName = user?.optString("name").orEmpty(),
                        pageCount = 1,
                        textCount = o.optInt("text_length"),
                        isAdult = xRestrict > 0,
                        illustType = -1,
                        userId = user?.optString("id").orEmpty(),
                        fullUrl = urls?.optString("large").orEmpty().ifEmpty { thumb },
                        xRestrict = xRestrict,
                        tags = parseAppTags(o.optJSONArray("tags")),
                        bookmarkId = id,
                        aiType = o.optInt("novel_ai_type", o.optInt("ai_type", 0)),
                    ),
                )
            }
        }
    }

    private fun parseTrendingTags(json: JSONObject): List<String> =
        parseTrendingTagItems(json).map { it.tag }

    private fun parseTrendingTagItems(json: JSONObject): List<TrendingTagItem> {
        val arr = json.optJSONArray("trend_tags") ?: return emptyList()
        return buildList {
            val seen = HashSet<String>()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val tag = item.optString("tag").trim()
                if (tag.isEmpty() || !seen.add(tag.lowercase())) continue
                val translated = item.optString("translated_name").trim()
                    .takeUnless { it.equals("null", ignoreCase = true) }.orEmpty()
                val illust = item.optJSONObject("illust")
                val urls = illust?.optJSONObject("image_urls")
                val thumb = listOf("square_medium", "medium", "large")
                    .firstNotNullOfOrNull { key ->
                        urls?.optString(key)?.trim()?.takeIf { it.isNotEmpty() }
                    }.orEmpty()
                val illustId = illust?.optString("id")?.trim()
                    ?.takeIf { it.isNotEmpty() && it != "0" }.orEmpty()
                add(
                    TrendingTagItem(
                        tag = tag,
                        translatedName = translated,
                        thumbUrl = thumb,
                        illustId = illustId,
                        xRestrict = illust?.optInt("x_restrict", 0) ?: 0,
                        aiType = illust?.optInt("illust_ai_type", illust.optInt("ai_type", 0)) ?: 0,
                    ),
                )
            }
        }
    }

    private fun parseAppTags(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i)
                val name = obj?.optString("name")?.trim().orEmpty()
                    .ifEmpty { array.optString(i).trim() }
                if (name.isNotEmpty()) add(name)
            }
        }
    }

    private fun parseAppTagTranslations(array: JSONArray?): Map<String, String> {
        if (array == null) return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val name = obj.optString("name").trim()
            val translated = obj.optString("translated_name").trim()
            if (name.isNotEmpty() && translated.isNotEmpty() &&
                !translated.equals("null", ignoreCase = true) &&
                !translated.equals(name, ignoreCase = true)
            ) {
                out[name] = translated
            }
        }
        return out
    }

    private fun HomePaging.rememberNextUrl(key: String, json: JSONObject, previous: String? = null) {
        val next = json.optString("next_url").trim()
        paths[key] = next.takeUnless { it.isEmpty() || it == "null" }
            ?.let(::toRelativeCursorPath)?.takeUnless { it == previous }.orEmpty()
    }

    private fun updateBookmarkCursor(key: String, json: JSONObject) {
        val next = json.optString("next_url").trim()
        if (next.isEmpty() || next == "null") {
            bookmarkNextCursor.remove(key)
        } else {
            bookmarkNextCursor[key] = toRelativeCursorPath(next)
        }
    }

    private fun toRelativeCursorPath(nextUrl: String): String {
        val parsed = nextUrl.toHttpUrlOrNull() ?: return nextUrl
        val q = parsed.encodedQuery?.let { "?$it" }.orEmpty()
        return parsed.encodedPath + q
    }

    // -------------------------------------------------------------- transport

    private suspend fun getAppJson(pathOrUrl: String): Pair<Int, String> =
        executeAppRequest(pathOrUrl, accept = "application/json", formBody = null)

    private suspend fun getAppText(pathOrUrl: String): Pair<Int, String> =
        executeAppRequest(pathOrUrl, accept = "text/html,application/xhtml+xml,*/*;q=0.8", formBody = null)

    private suspend fun postAppForm(path: String, formBody: FormBody): Pair<Int, String> =
        executeAppRequest(path, accept = "application/json", formBody = formBody)

    private suspend fun executeAppRequest(
        pathOrUrl: String,
        accept: String,
        formBody: FormBody?,
    ): Pair<Int, String> {
        val url = if (pathOrUrl.startsWith("http://") || pathOrUrl.startsWith("https://")) {
            pathOrUrl
        } else {
            "$appApiBaseUrl$pathOrUrl"
        }

        val token = ensureAccessToken(forceRefresh = false) ?: return 401 to ""
        if (formBody != null) {
            return executeAppRequestRaw(url, accept, formBody, initialToken = token)
        }

        val cacheable = isCacheableDetailPath(url)
        val requestKey = "$token|$accept|$url"
        if (cacheable) {
            val now = clockMillis()
            val cached = synchronized(getCacheLock) {
                getResponseCache[requestKey]?.takeIf { now < it.expiresAtMs }
            }
            if (cached != null) return cached.code to cached.body
        }

        // Single-flight deduplication for concurrent identical GET requests.
        while (true) {
            val existing = inFlightGets[requestKey]
            if (existing != null) {
                try {
                    return existing.await()
                } catch (e: CancellationException) {
                    if (!coroutineContext.isActive) throw e
                    continue
                }
            }
            val created = CompletableDeferred<Pair<Int, String>>()
            if (inFlightGets.putIfAbsent(requestKey, created) != null) continue
            try {
                val result = executeAppRequestRaw(url, accept, formBody = null, initialToken = token)
                if (cacheable && result.first == 200) {
                    val effectiveToken = accessTokenProvider()?.trim()?.takeIf { it.isNotEmpty() } ?: token
                    val storeKey = "$effectiveToken|$accept|$url"
                    synchronized(getCacheLock) {
                        getResponseCache[storeKey] = CachedGetEntry(
                            code = result.first,
                            body = result.second,
                            expiresAtMs = clockMillis() + DETAIL_CACHE_TTL_MS,
                        )
                    }
                }
                created.complete(result)
                return result
            } catch (t: Throwable) {
                created.completeExceptionally(t)
                throw t
            } finally {
                inFlightGets.remove(requestKey, created)
            }
        }
    }

    private fun appRequest(url: String, accept: String, token: String): Request.Builder {
        val clientTime = PixivOAuthClient.formatClientTime(clockMillis())
        return Request.Builder()
            .url(url)
            .header("Accept", accept)
            .header("Accept-Language", appApiAcceptLanguage())
            .header("Authorization", "Bearer $token")
            .header("User-Agent", PixivOAuthClient.APP_USER_AGENT)
            .header("App-OS", "android")
            .header("App-OS-Version", "14")
            .header("App-Version", PixivOAuthClient.APP_VERSION)
            .header("X-Client-Time", clientTime)
            .header("X-Client-Hash", PixivOAuthClient.computeClientHash(clientTime))
    }

    private fun recordRateLimit(isLoopback: Boolean, retryAfterSeconds: Long?) {
        val cooldownMs = if (isLoopback) {
            LOOPBACK_RATE_LIMIT_COOLDOWN_MS
        } else {
            (retryAfterSeconds?.times(1000L) ?: DEFAULT_RATE_LIMIT_COOLDOWN_MS)
                .coerceIn(MIN_RATE_LIMIT_COOLDOWN_MS, MAX_RATE_LIMIT_COOLDOWN_MS)
        }
        rateLimitUntilMs = maxOf(rateLimitUntilMs, clockMillis() + cooldownMs)
    }

    private suspend fun executeAppRequestRaw(
        url: String,
        accept: String,
        formBody: FormBody?,
        initialToken: String,
    ): Pair<Int, String> {
        val isLoopback = url.startsWith("http://127.0.0.1") || url.startsWith("http://localhost")
        var token = initialToken
        var refreshedOnce = false
        var retriedRateLimit = false
        var code = -1
        var body = ""

        requestSemaphore.withPermit {
            val nowBefore = clockMillis()
            if (nowBefore < rateLimitUntilMs) {
                return 429 to ""
            }

            repeat(2) { attempt ->
                val builder = appRequest(url, accept, token)
                if (formBody != null) builder.post(formBody) else builder.get()

                val resp = try {
                    client.newCall(builder.build()).awaitHttpTextResponse()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IOException) {
                    if (attempt == 1) throw e
                    delay(if (isLoopback) 20L else RETRY_DELAY_MS)
                    return@repeat
                }
                code = resp.code
                body = resp.body

                if ((code == 400 || code == 401) && !refreshedOnce && isTokenExpiredResponse(code, body)) {
                    refreshedOnce = true
                    token = ensureAccessToken(forceRefresh = true) ?: return code to body
                    return@repeat
                }

                if (code == 429) {
                    val retryAfterMs = resp.retryAfterSeconds?.times(1000L)
                    if (formBody == null && !url.contains("/v1/search/") && !retriedRateLimit && attempt == 0 &&
                        (retryAfterMs == null || retryAfterMs <= MAX_AUTO_RETRY_AFTER_MS)
                    ) {
                        retriedRateLimit = true
                        val waitMs = if (isLoopback) {
                            30L
                        } else {
                            (retryAfterMs ?: RATE_LIMIT_RETRY_DELAY_MS).coerceIn(500L, MAX_AUTO_RETRY_AFTER_MS)
                        }
                        delay(waitMs)
                        return@repeat
                    }
                    recordRateLimit(isLoopback, resp.retryAfterSeconds)
                    return code to body
                }

                if (code !in 500..599) return code to body
                if (attempt == 0) delay(if (isLoopback) 20L else RETRY_DELAY_MS)
            }
        }
        return code to body
    }

    private fun isCacheableDetailPath(url: String): Boolean =
        url.contains("/v1/illust/detail") ||
            url.contains("/v2/novel/detail") ||
            url.contains("/webview/v2/novel") ||
            url.contains("/v1/novel/text") ||
            url.contains("/v1/user/detail")

    private fun isTokenExpiredResponse(code: Int, body: String): Boolean {
        val lower = body.lowercase()
        if (lower.contains("rate limit")) return false
        if (code == 401) return true
        return lower.contains("invalid_grant") ||
            lower.contains("invalid_token") ||
            lower.contains("error occurred at the oauth process")
    }

    private fun appApiAcceptLanguage(): String {
        val (target, localeTag) = languageProvider()
        return resolvePixivAppAcceptLanguage(target, localeTag)
    }

    private data class HomeCallBundle(
        val art: Pair<Int, String>?,
        val manga: Pair<Int, String>?,
        val novel: Pair<Int, String>?,
        val followArt: Pair<Int, String>?,
        val followNovel: Pair<Int, String>?,
        val trend: Pair<Int, String>?,
        val features: List<PixivisionSummary>,
    )

    companion object {
        const val DEFAULT_APP_API_BASE = "https://app-api.pixiv.net"
        private const val TOKEN_REFRESH_MARGIN_MS = 60_000L
        private const val RETRY_DELAY_MS = 700L
        private const val MAX_SERIES_CACHE_ENTRIES = 32
        private const val MAX_SERIES_PAGES = 15
        private const val MAX_CONCURRENT_REQUESTS = 4
        private const val MAX_GET_CACHE_ENTRIES = 64
        private const val DETAIL_CACHE_TTL_MS = 15_000L
        private const val RATE_LIMIT_RETRY_DELAY_MS = 1_200L
        private const val MAX_AUTO_RETRY_AFTER_MS = 3_000L
        private const val MIN_RATE_LIMIT_COOLDOWN_MS = 4_000L
        private const val DEFAULT_RATE_LIMIT_COOLDOWN_MS = 6_000L
        private const val MAX_RATE_LIMIT_COOLDOWN_MS = 15_000L
        private const val LOOPBACK_RATE_LIMIT_COOLDOWN_MS = 200L
    }
}
