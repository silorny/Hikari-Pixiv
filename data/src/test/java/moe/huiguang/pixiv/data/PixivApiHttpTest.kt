package moe.huiguang.pixiv.data

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import moe.huiguang.pixiv.data.model.RankingMode
import moe.huiguang.pixiv.data.model.SearchCategory
import moe.huiguang.pixiv.data.model.SearchItem
import moe.huiguang.pixiv.data.model.SearchMode
import moe.huiguang.pixiv.data.model.SearchRatingFilter
import moe.huiguang.pixiv.data.model.SearchSortOrder
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.net.PixivOAuthClient
import moe.huiguang.pixiv.data.net.SessionHolder
import moe.huiguang.pixiv.data.net.extractTrendingTags
import moe.huiguang.pixiv.data.net.normalizeCookieHeader
import moe.huiguang.pixiv.data.net.sanitizeUserFacingError
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import moe.huiguang.pixiv.data.net.platformName
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Exercises the real HTTP path against a local JDK HttpServer.
 *
 * No MockWebServer dependency: `com.sun.net.httpserver` ships with the JDK, so
 * the test stays offline and still covers headers, status handling and retries.
 */
class PixivApiHttpTest {

    private lateinit var server: HttpServer
    private var baseUrl = ""
    private val hits = ConcurrentHashMap<String, AtomicInteger>()
    private val lastReferer = ConcurrentHashMap<String, String>()
    private val lastCookie = ConcurrentHashMap<String, String>()
    private val lastCsrf = ConcurrentHashMap<String, String>()
    private val lastRequestBody = ConcurrentHashMap<String, String>()
    private val lastQuery = ConcurrentHashMap<String, String>()
    private var touchReturnsHtml = false

    private fun pathOf(exchange: HttpExchange): String = exchange.requestURI.path

    @Before
    fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val path = pathOf(exchange)
            hits.getOrPut(path) { AtomicInteger() }.incrementAndGet()
            exchange.requestURI.rawQuery?.let { lastQuery[path] = it }
            exchange.requestHeaders.getFirst("Referer")?.let { lastReferer[path] = it }
            exchange.requestHeaders.getFirst("Cookie")?.let { lastCookie[path] = it }
            exchange.requestHeaders.getFirst("X-Csrf-Token")?.let { lastCsrf[path] = it }
            val reqBody = exchange.requestBody.bufferedReader(Charsets.UTF_8).readText()
            if (reqBody.isNotEmpty()) lastRequestBody[path] = reqBody
            // First call to /drop dies without a response, like a pooled socket
            // the server closed between requests.
            if (path == "/ajax/illust/drop" && hits[path]!!.get() == 1) {
                exchange.close()
                return@createContext
            }
            val (code, body) = route(path)
            exchange.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
            val bytes = body.toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(code, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        baseUrl = "http://127.0.0.1:${server.address.port}"
    }

    @After
    fun tearDown() {
        server.stop(0)
    }

    private fun route(path: String): Pair<Int, String> = when {
        path == "/" -> 200 to """<html><meta name="global-data" id="meta-global-data" content="{&quot;token&quot;:&quot;0123456789abcdef0123456789abcdef&quot;}"></html>"""
        path == "/touch/ajax_api/ajax_api.php" ->
            if (touchReturnsHtml) 200 to "<!DOCTYPE html><html></html>"
            else 200 to """{"isSucceed":true}"""
        path == "/ajax/illusts/bookmarks/add" -> 200 to """{"error":false,"body":{"last_bookmark_id":"999111"}}"""
        path == "/ajax/illusts/bookmarks/delete" -> 200 to """{"error":false,"body":[]}"""
        path == "/ajax/illusts/bookmarks/edit_restrict" -> 200 to """{"error":false,"body":[]}"""
        path == "/ajax/novels/bookmarks/add" -> 200 to """{"error":false,"body":"888222"}"""
        path == "/ajax/novels/bookmarks/delete" -> 200 to """{"error":false,"body":[]}"""
        path == "/ajax/novels/bookmarks/edit_restrict" -> 200 to """{"error":false,"body":[]}"""
        path == "/ajax/user/42" -> 200 to USER_WITH_BG_JSON
        path == "/ajax/user/43" -> 200 to USER_NO_BG_JSON
        path == "/ajax/user/42/profile/all" -> 200 to USER_PROFILE_ALL_JSON
        path == "/ajax/user/42/profile/illusts" -> 200 to USER_PROFILE_ILLUSTS_JSON
        path == "/ajax/user/12345/following" -> 200 to WEB_FOLLOWING_JSON
        path == "/ajax/user/12345/followers" -> 200 to WEB_FOLLOWING_JSON
        path == "/ajax/user/12345/illusts/bookmarks" -> 200 to BOOKMARK_ILLUSTS_JSON
        path == "/ajax/user/12345/novels/bookmarks" -> 200 to BOOKMARK_NOVELS_JSON
        path == "/ajax/illust/404" -> 404 to "{\"error\":true}"
        path == "/ajax/illust/777" -> 200 to ILLUST_JSON
        path == "/ajax/illust/777/recommend/init" -> 200 to RECOMMEND_INIT_JSON
        path == "/ajax/illust/recommend/illusts" -> 200 to RECOMMEND_ILLUSTS_JSON
        path == "/ajax/illust/drop" -> 200 to ILLUST_JSON
        path == "/ajax/illust/503" ->
            if (hits["/ajax/illust/503"]!!.get() == 1) 503 to "busy" else 200 to ILLUST_JSON
        path == "/ajax/novel/888" -> 200 to NOVEL_JSON
        path == "/ajax/novel/series/700" -> 200 to NOVEL_SERIES_META_JSON
        path == "/ajax/novel/series/700/watch_list/add" -> 200 to """{"error":false,"body":[]}"""
        path == "/ajax/novel/series/700/watch_list/delete" -> 200 to """{"error":false,"body":[]}"""
        path == "/ajax/watch_list/manga" -> 200 to WEB_WATCHLIST_MANGA_JSON
        path == "/ajax/watch_list/novel" -> 200 to WEB_WATCHLIST_NOVEL_JSON
        path == "/ajax/user/self" -> 200 to SELF_JSON
        path.startsWith("/ajax/search/artworks/") -> 200 to SEARCH_ART_JSON
        path.startsWith("/ajax/search/novels/") -> 200 to SEARCH_NOVEL_JSON
        path.startsWith("/ajax/search/tags/") -> 200 to SEARCH_TAG_INFO_JSON
        path == "/ajax/search/users" ->
            if (lastCookie[path] == "PHPSESSID=abc") 200 to SEARCH_USERS_JSON else 400 to "{\"error\":true}"
        path == "/ajax/illust/discovery" -> 200 to DISCOVERY_ILLUST_JSON
        path == "/ajax/novel/discovery" -> 200 to DISCOVERY_NOVEL_JSON
        path == "/ranking.php" -> 200 to RANKING_JSON
        path.contains("/bookmarks") -> 400 to "{\"error\":true,\"message\":\"不正なリクエストです\"}"
        else -> 404 to "{}"
    }

    private fun api(cookie: String? = null) = PixivApi(
        baseUrl = baseUrl,
        cookieProvider = { cookie },
    )

    @Test
    fun `missing illust returns null`() = runBlocking {
        assertNull(api().illust("404"))
    }

    @Test
    fun `illust parses fields and series`() = runBlocking {
        val detail = api().illust("777")
        assertNotNull(detail)
        detail!!
        assertEquals("777", detail.id)
        assertEquals("テスト絵", detail.title)
        assertEquals(listOf("初音ミク", "オリジナル"), detail.tags)
        assertEquals(2, detail.pageCount)
        assertEquals("https://i.pximg.net/master.jpg", detail.previewUrl)
        val series = detail.series
        assertNotNull(series)
        assertEquals("900", series!!.seriesId)
        assertEquals(2, series.order)
        assertEquals("776", series.prev?.id)
        assertNull(series.next)
        assertEquals(listOf("778", "777", "776"), detail.authorNeighborWorks.map { it.id })
    }

    @Test
    fun `server error is retried once`() = runBlocking {
        val detail = api().illust("503")
        assertNotNull(detail)
        assertEquals(2, hits["/ajax/illust/503"]!!.get())
    }

    @Test
    fun `dropped connection is retried once`() = runBlocking {
        val detail = api().illust("drop")
        assertNotNull(detail)
        assertEquals("テスト絵", detail!!.title)
        assertEquals(2, hits["/ajax/illust/drop"]!!.get())
    }

    @Test
    fun `referer is always sent`() = runBlocking {
        api().illust("777")
        assertEquals("https://www.pixiv.net/", lastReferer["/ajax/illust/777"])
    }

    @Test
    fun `session cookie is attached`() = runBlocking {
        api(cookie = "PHPSESSID=abc").illust("777")
        assertEquals("PHPSESSID=abc", lastCookie["/ajax/illust/777"])
    }

    @Test
    fun `novel parses body and embedded images`() = runBlocking {
        val novel = api().novel("888")
        assertNotNull(novel)
        novel!!
        assertEquals(1, novel.xRestrict)
        assertTrue(novel.content.contains("[uploadedimage:555]"))
        val image = novel.embeddedImages["555"]
        assertNotNull(image)
        assertEquals("https://i.pximg.net/480.jpg", image!!.displayUrl)
        assertEquals("https://i.pximg.net/1200.jpg", image.originalUrl)
    }

    @Test
    fun `search merges artwork and novel results`() = runBlocking {
        val items = api().search("初音ミク", mode = moe.huiguang.pixiv.data.model.SearchMode.KEYWORD)
        assertEquals(2, items.size)
        val manga = items.first { it.category == SearchCategory.MANGA }
        assertEquals("100", manga.id)
        assertTrue(manga.fullUrl.contains("_master1200"))
        assertTrue(!manga.fullUrl.contains("/c/"))
        val novel = items.first { it.category == SearchCategory.NOVEL }
        assertEquals(1200, novel.textCount)
        assertEquals(0, novel.width)
    }

    @Test
    fun `bookmarks without login degrade to empty`() = runBlocking {
        assertTrue(api().bookmarks("1").isEmpty())
    }

    @Test
    fun `current user id comes from userData`() = runBlocking {
        assertEquals("12345", api(cookie = "PHPSESSID=abc").currentUserId())
    }

    @Test
    fun `searchUsers returns users when signed in and signals requiresLogin otherwise`() = runBlocking {
        val anon = api().searchUsers("miku")
        assertTrue(anon.requiresLogin)
        assertTrue(anon.users.isEmpty())

        val signed = api(cookie = "PHPSESSID=abc").searchUsers("miku")
        assertTrue(!signed.requiresLogin)
        assertEquals(1, signed.users.size)
        assertEquals("99", signed.users[0].userId)
        assertEquals("絵師A", signed.users[0].userName)
        assertEquals(1, signed.users[0].recentWorks.size)
    }

    @Test
    fun `web userFollowing parses recent works up to 3`() = runBlocking {
        val following = api(cookie = "PHPSESSID=abc").userFollowing("12345")
        assertEquals(1, following.size)
        val user = following.single()
        assertEquals("99", user.userId)
        assertEquals("絵師A", user.userName)
        assertEquals(listOf("501", "502", "503"), user.recentWorks.map { it.id })
        assertEquals(SearchCategory.MANGA, user.recentWorks[1].category)

        val followers = api(cookie = "PHPSESSID=abc").userFollowers("12345")
        assertEquals(1, followers.size)
        assertEquals("99", followers.single().userId)
    }

    @Test
    fun `discovery and ranking endpoints parse mixed categories`() = runBlocking {
        val illusts = api().illustDiscovery()
        val novels = api().novelDiscovery()
        val ranked = api().rankingPage(mode = RankingMode.WEEKLY, category = SearchCategory.MANGA)
        assertEquals(1, illusts.size)
        assertEquals(SearchCategory.MANGA, illusts[0].category)
        assertEquals(1, novels.size)
        assertEquals("短篇 简介", novels[0].description)
        assertEquals(1, ranked.size)
        assertEquals("301", ranked[0].id)
        val rankingQuery = lastQuery["/ranking.php"].orEmpty()
        assertTrue(rankingQuery.contains("mode=weekly"))
        assertTrue(rankingQuery.contains("content=manga"))

        // Historical ranking date formatting: Web uses yyyyMMdd, App API uses yyyy-MM-dd.
        api().rankingPage(mode = RankingMode.DAILY, date = "2026-12-01")
        assertTrue(lastQuery["/ranking.php"].orEmpty().contains("date=20261201"))
        api().rankingPage(mode = RankingMode.MONTHLY, date = "2026-12-01")
        val monthlyQuery = lastQuery["/ranking.php"].orEmpty()
        assertTrue(monthlyQuery.contains("mode=monthly"))
        assertTrue(monthlyQuery.contains("date=20261201"))

        val capturedAppQueries = mutableListOf<String>()
        val appServer = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/v1/illust/ranking") { ex ->
                capturedAppQueries += ex.requestURI.rawQuery.orEmpty()
                val body = """{"illusts":[]}""".toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            start()
        }
        try {
            val url = "http://127.0.0.1:${appServer.address.port}"
            val appApi = PixivApi(
                baseUrl = url,
                appApiBaseUrl = url,
                oauthTokenProvider = { "oauth-token" },
                oauthRefreshTokenProvider = { "refresh-token" },
                oauthExpiresAtProvider = { Long.MAX_VALUE },
                oauthUserIdProvider = { "1001" },
            )
            appApi.homeSectionMore(section = 1, category = 0, page = 1, rankingDate = "2026-12-01")
            appApi.homeSectionMore(section = 1, category = 2, page = 1, rankingDate = "2026-11-30")
            assertTrue(capturedAppQueries[0].contains("mode=day"))
            assertTrue(capturedAppQueries[0].contains("date=2026-12-01"))
            assertTrue(capturedAppQueries[1].contains("mode=month"))
            assertTrue(capturedAppQueries[1].contains("date=2026-11-30"))
        } finally {
            appServer.stop(0)
        }
    }

    @Test
    fun `search forwards sort order and age rating filters`() = runBlocking {
        api().search(
            word = "初音ミク",
            mode = SearchMode.TAG,
            order = SearchSortOrder.OLDEST,
            rating = SearchRatingFilter.SAFE,
        )
        val q = lastQuery.entries.firstOrNull { it.key.startsWith("/ajax/search/artworks/") }?.value.orEmpty()
        assertTrue(q.contains("order=date"))
        assertTrue(q.contains("mode=safe"))
        assertTrue(q.contains("s_mode=s_tag"))
    }

    @Test
    fun `extractTrendingTags ranks non-adult topic tags and filters milestone tags`() {
        val sample = listOf(
            SearchItem("1", SearchCategory.ILLUST, "A", "", "", "1", "u", 0, 10, 10, 1, 0, listOf("初音ミク", "1000users入り", "オリジナル"), null),
            SearchItem("2", SearchCategory.ILLUST, "B", "", "", "2", "v", 0, 10, 10, 1, 0, listOf("オリジナル", "風景", "R-18"), null),
            SearchItem("3", SearchCategory.ILLUST, "C", "", "", "3", "w", 1, 10, 10, 1, 0, listOf("SecretAdultTag", "風景"), null),
        )
        val safeTags = extractTrendingTags(sample, limit = 5, includeAdult = false)
        assertEquals(listOf("オリジナル", "初音ミク", "風景"), safeTags)
        val allTags = extractTrendingTags(sample, limit = 5, includeAdult = true)
        assertTrue(allTags.contains("SecretAdultTag"))
    }

    @Test
    fun `normalizeCookieHeader deduplicates anonymous PHPSESSID`() {
        val raw = "PHPSESSID=anon123; __cf_bm=abc; PHPSESSID=12345_realhash; __cf_bm=def"
        val normalized = normalizeCookieHeader(raw)
        assertEquals("PHPSESSID=12345_realhash; __cf_bm=def", normalized)
    }

    @Test
    fun `followUser uses touch api and rejects html 200`() = runBlocking {
        val client = api("PHPSESSID=12345_real")
        assertTrue(client.followUser("42"))
        assertEquals("0123456789abcdef0123456789abcdef", lastCsrf["/touch/ajax_api/ajax_api.php"])
        assertTrue(lastRequestBody["/touch/ajax_api/ajax_api.php"].orEmpty().contains("add_bookmark_user"))

        touchReturnsHtml = true
        assertFalse(client.followUser("42"))
        touchReturnsHtml = false
        assertTrue(client.unfollowUser("42"))
        assertTrue(lastRequestBody["/touch/ajax_api/ajax_api.php"].orEmpty().contains("delete_bookmark_user"))
    }

    @Test
    fun `addBookmark and removeBookmark send work referer and parse bookmark id`() = runBlocking {
        val client = api("PHPSESSID=12345_real")
        val bid = client.addBookmark("777", novel = false)
        assertEquals("999111", bid)
        assertEquals("$baseUrl/artworks/777", lastReferer["/ajax/illusts/bookmarks/add"])
        assertTrue(client.removeBookmark("777", bookmarkId = bid, novel = false))
        assertEquals("$baseUrl/artworks/777", lastReferer["/ajax/illusts/bookmarks/delete"])

        val nBid = client.addBookmark("888", novel = true)
        assertEquals("888222", nBid)
        assertEquals("$baseUrl/novel/show.php?id=888", lastReferer["/ajax/novels/bookmarks/add"])
        assertTrue(client.removeBookmark("888", bookmarkId = nBid, novel = true))
    }

    @Test
    fun `bookmarks support rest hide and setBookmarkVisibility switches restrict`() = runBlocking {
        val client = api("PHPSESSID=12345_real")
        val items = client.bookmarks("12345", limit = 24, offset = 0, privateOnly = true)
        assertEquals(2, items.size)
        assertTrue(lastQuery["/ajax/user/12345/illusts/bookmarks"].orEmpty().contains("rest=hide"))
        assertTrue(lastQuery["/ajax/user/12345/novels/bookmarks"].orEmpty().contains("rest=hide"))
        assertEquals(800, items[0].width)
        assertEquals(1200, items[0].height)
        assertEquals("bm-1", items[0].bookmarkId)
        assertEquals("bm-2", items[1].bookmarkId)

        assertTrue(client.setBookmarkVisibility("777", novel = false, bookmarkId = "bm-1", makePrivate = true, userId = "12345"))
        assertEquals("$baseUrl/users/12345/bookmarks/artworks", lastReferer["/ajax/illusts/bookmarks/edit_restrict"])
        assertTrue(lastRequestBody["/ajax/illusts/bookmarks/edit_restrict"].orEmpty().contains("\"private\""))

        assertTrue(client.setBookmarkVisibility("888", novel = true, bookmarkId = "bm-2", makePrivate = false, userId = "12345"))
        assertEquals("$baseUrl/users/12345/bookmarks/novels", lastReferer["/ajax/novels/bookmarks/edit_restrict"])
        assertTrue(lastRequestBody["/ajax/novels/bookmarks/edit_restrict"].orEmpty().contains("\"public\""))
    }

    @Test
    fun `user parses background url social links and webpage`() = runBlocking {
        val withBg = api().user("42")
        assertNotNull(withBg)
        assertEquals("https://i.pximg.net/c/1920x960_80_a2_g5/background/img/2026/bg.jpg", withBg!!.backgroundUrl)
        assertEquals("https://mobile.twitter.com/springcat_nyan", withBg.webpage)
        assertEquals(
            listOf("https://twitter.com/springcat_nyan", "https://pawoo.net/@springcat"),
            withBg.socialLinks,
        )

        val noBg = api().user("43")
        assertNotNull(noBg)
        assertEquals("", noBg!!.backgroundUrl)
        assertTrue(noBg.socialLinks.isEmpty())
    }

    @Test
    fun `illust parser resolves single-page meta_single_page and multi-page meta_pages originals`() {
        val client = api()
        val singleJson = org.json.JSONObject(
            """
            {
              "illust": {
                "id": 1001,
                "title": "single",
                "page_count": 1,
                "image_urls": {
                  "square_medium": "https://i.pximg.net/c/360x360_70/img-master/p0_square.jpg",
                  "medium": "https://i.pximg.net/c/540x540_70/img-master/p0_master.jpg",
                  "large": "https://i.pximg.net/img-master/p0_master1200.jpg"
                },
                "meta_single_page": {
                  "original_image_url": "https://i.pximg.net/img-original/p0.png"
                },
                "meta_pages": []
              }
            }
            """.trimIndent(),
        )
        val singleDetail = client.parseIllust(singleJson.getJSONObject("illust"))
        val singlePages = client.parseIllustPagesJson(singleJson)
        assertEquals("https://i.pximg.net/img-original/p0.png", singleDetail.originalUrl)
        assertEquals("https://i.pximg.net/img-original/p0.png", singlePages.single().originalUrl)

        val multiJson = org.json.JSONObject(
            """
            {
              "illust": {
                "id": 2002,
                "title": "multi",
                "page_count": 2,
                "image_urls": {
                  "square_medium": "https://i.pximg.net/c/360x360_70/img-master/m0_square.jpg",
                  "medium": "https://i.pximg.net/c/540x540_70/img-master/m0_master.jpg",
                  "large": "https://i.pximg.net/img-master/m0_master1200.jpg"
                },
                "meta_single_page": {},
                "meta_pages": [
                  {
                    "image_urls": {
                      "square_medium": "https://i.pximg.net/c/360x360_70/img-master/m0_square.jpg",
                      "medium": "https://i.pximg.net/c/540x540_70/img-master/m0_master.jpg",
                      "large": "https://i.pximg.net/img-master/m0_master1200.jpg",
                      "original": "https://i.pximg.net/img-original/m_p0.jpg"
                    }
                  },
                  {
                    "image_urls": {
                      "square_medium": "https://i.pximg.net/c/360x360_70/img-master/m1_square.jpg",
                      "medium": "https://i.pximg.net/c/540x540_70/img-master/m1_master.jpg",
                      "large": "https://i.pximg.net/img-master/m1_master1200.jpg",
                      "original": "https://i.pximg.net/img-original/m_p1.png"
                    }
                  }
                ]
              }
            }
            """.trimIndent(),
        )
        val multiDetail = client.parseIllust(multiJson.getJSONObject("illust"))
        val multiPages = client.parseIllustPagesJson(multiJson)
        assertEquals("https://i.pximg.net/img-original/m_p0.jpg", multiDetail.originalUrl)
        assertEquals(2, multiPages.size)
        assertEquals("https://i.pximg.net/img-original/m_p0.jpg", multiPages[0].originalUrl)
        assertEquals("https://i.pximg.net/img-original/m_p1.png", multiPages[1].originalUrl)
    }

    @Test
    fun `web ajax watchedSeriesUpdates parses manga and novel watchlists`() = runBlocking {
        val updates = api("PHPSESSID=abc").watchedSeriesUpdates()
        assertEquals(2, updates.size)
        val manga = updates.first { it.kind == "manga" }
        assertEquals("501", manga.seriesId)
        assertEquals("連作漫画", manga.seriesTitle)
        assertEquals("5012", manga.latestWorkId)
        assertEquals("第12話", manga.latestWorkTitle)
        assertEquals("作者M", manga.authorName)
        assertEquals("manga_501_5012", manga.seenKey)

        val novel = updates.first { it.kind == "novel" }
        assertEquals("700", novel.seriesId)
        assertEquals("連作小説", novel.seriesTitle)
        assertEquals("7008", novel.latestWorkId)
        assertEquals("novel_700_7008", novel.seenKey)
    }

    @Test
    fun `userArtworkItemsPage separates illusts and manga via batch profile endpoint`() = runBlocking {
        val client = api()
        val illusts = client.userArtworkItemsPage("42", SearchCategory.ILLUST, offset = 0, limit = 18)
        assertEquals(listOf("901"), illusts.map { it.id })
        assertEquals(SearchCategory.ILLUST, illusts[0].category)
        assertTrue(lastQuery["/ajax/user/42/profile/illusts"].orEmpty().contains("work_category=illust"))

        val mangas = client.userArtworkItemsPage("42", SearchCategory.MANGA, offset = 0, limit = 18)
        assertEquals(listOf("902"), mangas.map { it.id })
        assertEquals(SearchCategory.MANGA, mangas[0].category)
        assertTrue(lastQuery["/ajax/user/42/profile/illusts"].orEmpty().contains("work_category=manga"))
    }

    @Test
    fun `production api never sends session cookie to loopback hosts`() {
        val prodApi = PixivApi(cookieProvider = { "PHPSESSID=secret_token" })
        val req = okhttp3.Request.Builder().url("$baseUrl/ajax/illust/777").get().build()
        val err = runCatching { prodApi.client.newCall(req).execute().close() }.exceptionOrNull()
        assertTrue(err is java.io.IOException)
        assertNull(lastCookie["/ajax/illust/777"])
    }

    @Test
    fun `searchPage parses tag work totals and english translation`() = runBlocking {
        val result = api().searchPage("風景", SearchMode.TAG)
        assertEquals(2, result.items.size)
        val meta = result.tagMetadata
        assertNotNull(meta)
        assertEquals("風景", meta!!.tag)
        assertEquals("scenery", meta.englishName)
        assertEquals(4200, meta.illustTotal)
        assertEquals(180, meta.novelTotal)
        assertEquals(4380, meta.totalWorks)
        assertEquals("https://i.pximg.net/c/540x540_70/img-master/img/tag_cover.jpg", meta.officialCoverUrl)
    }

    @Test
    fun `signed-in OAuth searchPage still loads tag work totals and official cover`() = runBlocking {
        val oauthServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        oauthServer.createContext("/") { ex ->
            val p = ex.requestURI.rawPath
            val (code, payload) = when {
                p == "/v1/search/illust" -> 200 to """{"illusts":[{"id":"501","title":"Illust 501","type":"illust","x_restrict":0,"image_urls":{"square_medium":"https://i.pximg.net/s501.jpg","medium":"https://i.pximg.net/m501.jpg","large":"https://i.pximg.net/l501.jpg"},"user":{"id":"10","name":"Auth"},"width":800,"height":1000,"page_count":1,"tags":[]}]}"""
                p == "/v1/search/novel" -> 200 to """{"novels":[]}"""
                p.startsWith("/ajax/search/artworks/") -> 200 to """{"error":false,"body":{"illustManga":{"data":[],"total":4200},"tagTranslation":{"風景":{"en":"scenery"}}}}"""
                p.startsWith("/ajax/search/novels/") -> 200 to """{"error":false,"body":{"novel":{"data":[],"total":180}}}"""
                p.startsWith("/ajax/search/tags/") -> 200 to SEARCH_TAG_INFO_JSON
                else -> 404 to "{}"
            }
            val bytes = payload.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
            ex.sendResponseHeaders(code, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        oauthServer.start()
        try {
            val url = "http://127.0.0.1:${oauthServer.address.port}"
            val appApi = PixivApi(
                baseUrl = url,
                appApiBaseUrl = url,
                oauthTokenProvider = { "oauth-access-token" },
                oauthRefreshTokenProvider = { "oauth-refresh-token" },
                oauthExpiresAtProvider = { Long.MAX_VALUE },
                oauthUserIdProvider = { "1001" },
            )
            val result = appApi.searchPage("風景", SearchMode.TAG)
            assertEquals(listOf("501"), result.items.map { it.id })
            val meta = result.tagMetadata
            assertNotNull(meta)
            assertEquals("風景", meta!!.tag)
            assertEquals("scenery", meta.englishName)
            assertEquals(4380, meta.totalWorks)
            assertEquals("https://i.pximg.net/c/540x540_70/img-master/img/tag_cover.jpg", meta.officialCoverUrl)
        } finally {
            oauthServer.stop(0)
        }
    }

    @Test
    fun `cookie and referer are stripped on cross-host redirect`() {
        var redirectedCookie: String? = "UNSET"
        var redirectedReferer: String? = "UNSET"
        var redirectedCsrf: String? = "UNSET"
        var redirectedOrigin: String? = "UNSET"
        var redirectedXrw: String? = "UNSET"
        val externalServer = HttpServer.create(InetSocketAddress(0), 0).apply {
            createContext("/target") { ex ->
                redirectedCookie = ex.requestHeaders.getFirst("Cookie")
                redirectedReferer = ex.requestHeaders.getFirst("Referer")
                redirectedCsrf = ex.requestHeaders.getFirst("X-Csrf-Token")
                redirectedOrigin = ex.requestHeaders.getFirst("Origin")
                redirectedXrw = ex.requestHeaders.getFirst("X-Requested-With")
                val bytes = "ok".toByteArray(Charsets.UTF_8)
                ex.sendResponseHeaders(200, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
            start()
        }
        val redirectServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/hop") { ex ->
                ex.responseHeaders.add("Location", "http://localhost:${externalServer.address.port}/target")
                ex.sendResponseHeaders(302, -1)
                ex.close()
            }
            start()
        }
        try {
            val testApi = PixivApi(
                baseUrl = "http://127.0.0.1:${redirectServer.address.port}",
                cookieProvider = { "PHPSESSID=secret_token" },
            )
            val req = okhttp3.Request.Builder()
                .url("http://127.0.0.1:${redirectServer.address.port}/hop")
                .header("Origin", "https://www.pixiv.net")
                .header("X-Csrf-Token", "csrf_secret")
                .header("X-Requested-With", "XMLHttpRequest")
                .get()
                .build()
            testApi.client.newCall(req).execute().use { resp ->
                assertEquals(200, resp.code)
            }
            assertNull(redirectedCookie)
            assertNull(redirectedReferer)
            assertNull(redirectedCsrf)
            assertNull(redirectedOrigin)
            assertNull(redirectedXrw)
        } finally {
            redirectServer.stop(0)
            externalServer.stop(0)
        }
    }

    @Test
    fun `invalid path ids are rejected before network call`() = runBlocking {
        val before = hits.values.sumOf { it.get() }
        assertNull(api().illust("777?x=1"))
        assertNull(api().user("../self"))
        assertTrue(api().illustPages("777/pages").isEmpty())
        assertFalse(api().followUser("42&restrict=1"))
        val after = hits.values.sumOf { it.get() }
        assertEquals(before, after)
    }

    @Test
    fun `userBookmarksTotal sums public illust and novel totals`() = runBlocking {
        assertEquals(15, api().userBookmarksTotal("12345"))
        assertNull(api().userBookmarksTotal("999"))
        assertNull(api().userBookmarksTotal("12345/bad"))
    }

    @Test
    fun `authorNeighborWorks merges illusts and manga sorted newest first`() = runBlocking {
        val neighbors = api().authorNeighborWorks("42", "901")
        assertEquals(listOf("902", "901"), neighbors.map { it.id })
        assertEquals(SearchCategory.MANGA, neighbors[0].category)
        assertEquals(SearchCategory.ILLUST, neighbors[1].category)
    }

    @Test
    fun `relatedIllustsInit skips ad containers and relatedIllustsByIds hydrates nextIds`() = runBlocking {
        val page = api().relatedIllustsInit("777", limit = 18)
        assertEquals(listOf("601"), page.items.map { it.id })
        assertEquals(listOf("602", "603"), page.nextIds)
        val more = api().relatedIllustsByIds(page.nextIds)
        assertEquals(listOf("602", "603"), more.map { it.id })
        assertEquals(SearchCategory.MANGA, more[0].category)
    }

    @Test
    fun `production api blocks non-official remote hosts and untrusted media urls`() {
        val prodApi = PixivApi(cookieProvider = { "PHPSESSID=secret_token" })
        val evilReq = okhttp3.Request.Builder().url("https://evil.example/leak").get().build()
        val failed = runCatching { prodApi.client.newCall(evilReq).execute().close() }.exceptionOrNull()
        assertTrue(failed is java.io.IOException)

        val unusedDomainReq = okhttp3.Request.Builder().url("https://www.pixiv.org/ajax/top/illust").get().build()
        val blockedOrg = runCatching { prodApi.client.newCall(unusedDomainReq).execute().close() }.exceptionOrNull()
        assertTrue(blockedOrg is java.io.IOException)

        val prodLoopbackReq = okhttp3.Request.Builder().url("http://127.0.0.1:8080/ajax/user/1").get().build()
        val blockedLoopback = runCatching { prodApi.client.newCall(prodLoopbackReq).execute().close() }.exceptionOrNull()
        assertTrue(blockedLoopback is java.io.IOException)

        assertTrue(moe.huiguang.pixiv.data.media.ImageDownloader.isAllowedMediaUrl("https://i.pximg.net/img-original/img/1_p0.jpg"))
        assertTrue(moe.huiguang.pixiv.data.media.ImageDownloader.isAllowedMediaUrl("https://embed.pixiv.net/pixivision/1.jpg"))
        assertFalse(moe.huiguang.pixiv.data.media.ImageDownloader.isAllowedMediaUrl("http://127.0.0.1:8080/test.png"))
        assertTrue(moe.huiguang.pixiv.data.media.ImageDownloader.isAllowedMediaUrl("http://127.0.0.1:8080/test.png", allowLoopbackForTest = true))
        assertFalse(moe.huiguang.pixiv.data.media.ImageDownloader.isAllowedMediaUrl("http://i.pximg.net/img-original/img/1_p0.jpg"))
        assertFalse(moe.huiguang.pixiv.data.media.ImageDownloader.isAllowedMediaUrl("https://evil.example/track.png"))

        val sanitized = sanitizeUserFacingError(
            "Failed https://app-api.pixiv.net/auth?code=secret123&token=abc PHPSESSID=xyz123 Bearer tok_999",
        )
        assertFalse(sanitized.contains("secret123"))
        assertFalse(sanitized.contains("xyz123"))
        assertFalse(sanitized.contains("tok_999"))
        assertTrue(sanitized.contains("https://app-api.pixiv.net/auth?…"))
    }

    @Test
    fun `searchPage fetches artworks and novels concurrently`() = runBlocking {
        val barrier = CyclicBarrier(2)
        val pool = Executors.newCachedThreadPool()
        val parallelServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            executor = pool
            createContext("/") { ex ->
                val path = ex.requestURI.path
                val (code, body) = when {
                    path.startsWith("/ajax/search/artworks/") -> {
                        barrier.await(5, TimeUnit.SECONDS)
                        200 to SEARCH_ART_JSON
                    }
                    path.startsWith("/ajax/search/novels/") -> {
                        barrier.await(5, TimeUnit.SECONDS)
                        200 to SEARCH_NOVEL_JSON
                    }
                    path.startsWith("/ajax/search/tags/") -> 200 to SEARCH_TAG_INFO_JSON
                    else -> 404 to "{}"
                }
                val bytes = body.toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                ex.sendResponseHeaders(code, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
            start()
        }
        try {
            val client = PixivApi(baseUrl = "http://127.0.0.1:${parallelServer.address.port}")
            val result = client.searchPage("風景", SearchMode.TAG)
            assertEquals(2, result.items.size)
            assertNotNull(result.tagMetadata)
        } finally {
            parallelServer.stop(0)
            pool.shutdownNow()
        }
    }

    @Test
    fun `novelSeriesContent parses episodes and cancelling novel aborts in-flight call`() = runBlocking {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val pool = Executors.newCachedThreadPool()
        val testServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            executor = pool
            createContext("/") { ex ->
                val path = ex.requestURI.path
                when (path) {
                    "/ajax/novel/series_content/700" -> {
                        val bytes = NOVEL_SERIES_CONTENT_JSON.toByteArray(Charsets.UTF_8)
                        ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                        ex.sendResponseHeaders(200, bytes.size.toLong())
                        ex.responseBody.use { it.write(bytes) }
                    }
                    "/ajax/novel/999" -> {
                        entered.countDown()
                        release.await(5, TimeUnit.SECONDS)
                        val bytes = NOVEL_JSON.toByteArray(Charsets.UTF_8)
                        ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                        ex.sendResponseHeaders(200, bytes.size.toLong())
                        ex.responseBody.use { it.write(bytes) }
                    }
                    else -> {
                        ex.sendResponseHeaders(404, 0)
                        ex.close()
                    }
                }
            }
            start()
        }
        try {
            val client = PixivApi(baseUrl = "http://127.0.0.1:${testServer.address.port}")
            val series = client.novelSeriesContent("700")
            assertNotNull(series)
            assertEquals(listOf("888", "889"), series!!.episodes.map { it.id })
            assertEquals(setOf("888", "889", "890"), series.allIds)

            val job = launch(Dispatchers.Default) {
                client.novel("999")
            }
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            job.cancelAndJoin()
            assertTrue(job.isCancelled)
        } finally {
            release.countDown()
            testServer.stop(0)
            pool.shutdownNow()
        }
    }

    @Test
    fun `novelSeries parses isWatched and watchNovelSeries updates cached state`() = runBlocking {
        val client = api("PHPSESSID=12345_real")
        val meta = client.novelSeries("700")
        assertNotNull(meta)
        assertFalse(meta!!.isWatched)

        assertTrue(client.watchNovelSeries("700", watch = true))
        assertTrue(client.novelSeries("700")!!.isWatched)
        assertEquals("0123456789abcdef0123456789abcdef", lastCsrf["/ajax/novel/series/700/watch_list/add"])

        assertTrue(client.watchNovelSeries("700", watch = false))
        assertFalse(client.novelSeries("700")!!.isWatched)
    }

    @Test
    fun `app api uses bearer token, auto-refreshes once on invalid token, and never leaks cookies`() = runBlocking {
        var currentAccess = "expired_access_token"
        var currentRefresh = "refresh_token_123456"
        var currentExpires = 9_999_999_999_999L
        val refreshCalls = AtomicInteger(0)
        var capturedCookieOnAppApi: String? = null
        var capturedBookmarkRestrict: String? = null
        var capturedFollowRestrict: String? = null
        val appPool = Executors.newCachedThreadPool()
        val appServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            executor = appPool
            createContext("/") { ex ->
                val path = ex.requestURI.path
                val auth = ex.requestHeaders.getFirst("Authorization")
                if (path == "/auth/token") {
                    refreshCalls.incrementAndGet()
                    val json = """
                        {
                          "access_token": "fresh_access_token",
                          "expires_in": 3600,
                          "refresh_token": "fresh_refresh_token",
                          "user": { "id": "555", "name": "OAuthUser" }
                        }
                    """.trimIndent().toByteArray(Charsets.UTF_8)
                    ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                    ex.sendResponseHeaders(200, json.size.toLong())
                    ex.responseBody.use { it.write(json) }
                    return@createContext
                }
                capturedCookieOnAppApi = ex.requestHeaders.getFirst("Cookie")
                if (auth != "Bearer fresh_access_token") {
                    val err = """{"error":{"message":"Error occurred at the OAuth process."}}"""
                        .toByteArray(Charsets.UTF_8)
                    ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                    ex.sendResponseHeaders(400, err.size.toLong())
                    ex.responseBody.use { it.write(err) }
                    return@createContext
                }
                val (code, body) = when (path) {
                    "/v1/illust/detail" -> 200 to APP_ILLUST_DETAIL_JSON
                    "/v2/novel/detail" -> 200 to APP_NOVEL_DETAIL_JSON
                    "/webview/v2/novel" -> 200 to APP_NOVEL_WEBVIEW_HTML
                    "/v2/illust/bookmark/add" -> {
                        val form = ex.requestBody.readBytes().toString(Charsets.UTF_8)
                        capturedBookmarkRestrict = form
                        200 to "{}"
                    }
                    "/v1/search/user" -> 200 to APP_USER_SEARCH_JSON
                    "/v1/user/following" -> 200 to APP_FOLLOWING_JSON
                    "/v1/user/follower" -> 200 to APP_FOLLOWING_JSON
                    "/v1/user/follow/add" -> {
                        val form = ex.requestBody.readBytes().toString(Charsets.UTF_8)
                        capturedFollowRestrict = form
                        200 to "{}"
                    }
                    "/v2/illust/follow" -> 200 to """{"illusts":[${APP_ILLUST_DETAIL_JSON.trim().removePrefix("{\"illust\":").removeSuffix("}")}]}"""
                    "/v1/novel/follow" -> 200 to """{"novels":[]}"""
                    "/v1/watchlist/manga" -> 200 to APP_WATCHLIST_MANGA_JSON
                    "/v1/watchlist/novel" -> 200 to APP_WATCHLIST_NOVEL_JSON
                    "/v1/illust/series" -> 200 to APP_ILLUST_SERIES_JSON
                    "/v1/watchlist/manga/add" -> 200 to "{}"
                    "/v2/novel/series" -> 200 to APP_NOVEL_SERIES_JSON
                    "/v1/watchlist/novel/add" -> 200 to "{}"
                    else -> 404 to "{}"
                }
                val bytes = body.toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", if (path == "/webview/v2/novel") "text/html; charset=utf-8" else "application/json; charset=utf-8")
                ex.sendResponseHeaders(code, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
            start()
        }
        try {
            val port = appServer.address.port
            val oauthClient = PixivOAuthClient(
                tokenUrl = "http://127.0.0.1:$port/auth/token",
                clockMillis = { 1_000L },
            )
            SessionHolder.onTokensRefreshed = { acc, ref, exp, _ ->
                currentAccess = acc
                currentRefresh = ref
                currentExpires = exp
            }
            val api = PixivApi(
                baseUrl = baseUrl,
                cookieProvider = { null },
                appApiBaseUrl = "http://127.0.0.1:$port",
                oauthTokenProvider = { currentAccess },
                oauthRefreshTokenProvider = { currentRefresh },
                oauthExpiresAtProvider = { currentExpires },
                oauthUserIdProvider = { "555" },
                oauthClient = oauthClient,
                clockMillis = { 1_000L },
            )

            val illust = api.illust("8888")
            assertNotNull(illust)
            assertEquals("AppIllust", illust!!.title)
            assertEquals(1, illust.xRestrict)
            assertEquals("8888", illust.bookmarkId)
            assertEquals(1, refreshCalls.get())
            assertEquals("fresh_access_token", currentAccess)
            assertEquals("fresh_refresh_token", currentRefresh)
            assertNull(capturedCookieOnAppApi)

            val novel = api.novel("9999")
            assertNotNull(novel)
            assertEquals("AppNovel", novel!!.title)
            assertTrue(novel.content.contains("Hello OAuth Novel"))
            assertEquals(1, refreshCalls.get())

            assertTrue(api.setBookmarkVisibility("8888", novel = false, makePrivate = true))
            assertTrue(capturedBookmarkRestrict.orEmpty().contains("restrict=private"))

            val users = api.searchUsers("artist")
            assertFalse(users.requiresLogin)
            assertEquals("42", users.users.single().userId)

            val following = api.userFollowing("555")
            assertEquals(1, following.size)
            assertEquals("42", following.single().userId)
            assertEquals(listOf("8881", "8882", "8883"), following.single().recentWorks.map { it.id })
            assertEquals("Work1", following.single().recentWorks[0].title)

            val followers = api.userFollowers("555")
            assertEquals("42", followers.single().userId)

            val latest = api.followingLatestWorks()
            assertEquals("8888", latest.single().id)
            assertEquals("AppIllust", latest.single().title)

            val seriesUpdates = api.watchedSeriesUpdates()
            assertEquals(2, seriesUpdates.size)
            val appMangaSeries = seriesUpdates.first { it.kind == "manga" }
            assertEquals("301", appMangaSeries.seriesId)
            assertEquals("9100", appMangaSeries.latestWorkId)
            assertEquals("MangaAuthor", appMangaSeries.authorName)
            assertEquals("https://i.pximg.net/mseries-header.jpg", appMangaSeries.coverUrl)
            assertEquals("manga_301_9100", appMangaSeries.seenKey)
            val appNovelSeries = seriesUpdates.first { it.kind == "novel" }
            assertEquals("700", appNovelSeries.seriesId)
            assertEquals("9200", appNovelSeries.latestWorkId)
            assertEquals("https://i.pximg.net/nseries-flat.jpg", appNovelSeries.coverUrl)
            assertEquals("novel_700_9200", appNovelSeries.seenKey)

            val mangaDetail = api.seriesDetail(isNovel = false, seriesId = "301")
            assertNotNull(mangaDetail)
            assertEquals("MangaHeaderTitle", mangaDetail!!.title)
            assertEquals("Manga caption", mangaDetail.caption)
            assertEquals("https://i.pximg.net/mseries-header-lg.jpg", mangaDetail.coverUrl)
            assertEquals("42", mangaDetail.authorId)
            assertEquals("MangaAuthor", mangaDetail.authorName)
            assertEquals("https://i.pximg.net/avatar42.jpg", mangaDetail.authorAvatarUrl)
            assertEquals(12, mangaDetail.total)
            assertFalse(mangaDetail.isWatched)
            assertTrue(api.watchMangaSeries("301", watch = true))
            assertTrue(api.seriesDetail(isNovel = false, seriesId = "301")!!.isWatched)

            val novelDetail = api.seriesDetail(isNovel = true, seriesId = "700")
            assertNotNull(novelDetail)
            assertEquals("NovelHeaderTitle", novelDetail!!.title)
            assertEquals("https://i.pximg.net/nseries-header.jpg", novelDetail.coverUrl)
            assertEquals("https://i.pximg.net/avatar43.jpg", novelDetail.authorAvatarUrl)
            assertEquals(42500, novelDetail.totalCharacterCount)
            assertTrue(novelDetail.isConcluded)
            assertEquals("OfficialNovelSeriesTitle", novelDetail.officialTranslation?.title?.text)
            assertEquals("OfficialNovelSeriesCaption", novelDetail.officialTranslation?.caption?.text)
            assertFalse(novelDetail.isWatched)
            assertTrue(api.watchNovelSeries("700", watch = true))
            assertTrue(api.seriesDetail(isNovel = true, seriesId = "700")!!.isWatched)
            assertEquals("OfficialMangaSeriesTitle", mangaDetail.officialTranslation?.title?.text)
            val novelEps = api.novelSeriesContent("700")!!.episodes
            assertEquals("OfficialCh5", novelEps.first().officialTitleTranslation?.text)

            assertTrue(api.setFollowVisibility("42", makePrivate = true))
            assertTrue(capturedFollowRestrict.orEmpty().contains("restrict=private"))
            assertTrue(api.setFollowVisibility("42", makePrivate = false))
            assertTrue(capturedFollowRestrict.orEmpty().contains("restrict=public"))

            // Verify Cookie is stripped even if a direct request targets app-api host
            val directReq = Request.Builder()
                .url("http://127.0.0.1:$port/v1/illust/detail?illust_id=8888")
                .header("Cookie", "PHPSESSID=must_not_send")
                .header("Authorization", "Bearer fresh_access_token")
                .get()
                .build()
            api.client.newCall(directReq).execute().close()
            assertNull(capturedCookieOnAppApi)
        } finally {
            SessionHolder.onOAuthTokenResponse = null
            SessionHolder.onTokensRefreshed = null
            SessionHolder.accessToken = null
            SessionHolder.refreshToken = null
            SessionHolder.expiresAtMillis = 0L
            SessionHolder.userId = null
            appServer.stop(0)
            appPool.shutdownNow()
        }
    }

    @Test
    fun `appApi resolves illust and novel series chronological order and prev next navigation`() = runBlocking {
        val appPool = Executors.newCachedThreadPool()
        val appServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            executor = appPool
            createContext("/") { ex ->
                val path = ex.requestURI.path
                val query = ex.requestURI.query.orEmpty()
                val port = address.port
                val (code, body) = when (path) {
                    "/v1/illust/detail" -> 200 to """
                        {"illust":{
                          "id":502,"title":"Ep 2","type":"manga",
                          "image_urls":{"square_medium":"https://i.pximg.net/502.jpg","medium":"https://i.pximg.net/502_m.jpg","large":"https://i.pximg.net/502_l.jpg"},
                          "user":{"id":10,"name":"AuthorA","profile_image_urls":{"medium":"https://i.pximg.net/u10.jpg"}},
                          "tags":[],"create_date":"2026-01-02T00:00:00+09:00","page_count":2,"width":800,"height":1200,
                          "total_bookmarks":10,"total_view":100,"caption":"",
                          "meta_single_page":{"original_image_url":"https://i.pximg.net/502_o.jpg"},
                          "series":{"id":900,"title":"MangaSeries"}
                        }}
                    """.trimIndent()

                    "/v1/illust/series" -> if (query.contains("offset=2")) {
                        200 to """
                        {"illusts":[
                          {"id":501,"title":"Ep 1","type":"manga","create_date":"2026-01-01T00:00:00+09:00","image_urls":{"medium":"https://i.pximg.net/501_m.jpg"},"user":{"id":10,"name":"AuthorA"},"page_count":3}
                        ],"next_url":null}
                        """.trimIndent()
                    } else {
                        200 to """
                        {"illusts":[
                          {"id":503,"title":"Ep 3","type":"manga","create_date":"2026-01-03T00:00:00+09:00","image_urls":{"medium":"https://i.pximg.net/503_m.jpg"},"user":{"id":10,"name":"AuthorA"},"page_count":4},
                          {"id":502,"title":"Ep 2","type":"manga","create_date":"2026-01-02T00:00:00+09:00","image_urls":{"medium":"https://i.pximg.net/502_m.jpg"},"user":{"id":10,"name":"AuthorA"},"page_count":2}
                        ],"next_url":"http://127.0.0.1:$port/v1/illust/series?illust_series_id=900&offset=2"}
                        """.trimIndent()
                    }

                    "/v2/novel/detail" -> if (query.contains("novel_id=704")) {
                        200 to """
                        {"novel":{
                          "id":704,"title":"Ch 4","caption":"","create_date":"2026-01-04T00:00:00+09:00",
                          "image_urls":{"medium":"https://i.pximg.net/704.jpg"},
                          "user":{"id":20,"name":"AuthorN"},"tags":[],"text_length":500,"total_bookmarks":5,"total_view":50,
                          "series":{"id":800,"title":"NovelSeries"}
                        }}
                        """.trimIndent()
                    } else {
                        200 to """
                        {"novel":{
                          "id":702,"title":"Ch 2","caption":"","create_date":"2026-01-02T00:00:00+09:00",
                          "image_urls":{"medium":"https://i.pximg.net/702.jpg"},
                          "user":{"id":20,"name":"AuthorN"},"tags":[],"text_length":500,"total_bookmarks":5,"total_view":50,
                          "series":{"id":800,"title":"NovelSeries"}
                        }}
                        """.trimIndent()
                    }

                    "/webview/v2/novel" -> if (query.contains("id=704")) {
                        200 to """
                        <script>novel: {"id":"704","seriesId":"800","seriesTitle":"NovelSeries","text":"hello","seriesNavigation":{"order":4,"prevNovel":{"id":"705","title":"Ch 5","order":5,"viewable":true},"nextNovel":{"id":"703","title":"Ch 3","order":3,"viewable":true}}}</script>
                        """.trimIndent()
                    } else {
                        404 to ""
                    }

                    "/v1/novel/text" -> 200 to """{"novel_text":"body text"}"""

                    "/v1/novel/series" -> if (query.contains("last_order=2")) {
                        200 to """
                        {"novels":[
                          {"id":703,"title":"Ch 3","image_urls":{"medium":"https://i.pximg.net/703.jpg"},"user":{"id":20,"name":"AuthorN"}}
                        ],"next_url":null}
                        """.trimIndent()
                    } else {
                        200 to """
                        {"novels":[
                          {"id":701,"title":"Ch 1","image_urls":{"medium":"https://i.pximg.net/701.jpg"},"user":{"id":20,"name":"AuthorN"}},
                          {"id":702,"title":"Ch 2","image_urls":{"medium":"https://i.pximg.net/702.jpg"},"user":{"id":20,"name":"AuthorN"}}
                        ],"next_url":"http://127.0.0.1:$port/v1/novel/series?series_id=800&last_order=2"}
                        """.trimIndent()
                    }

                    else -> 404 to "{}"
                }
                val bytes = body.toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add(
                    "Content-Type",
                    if (path == "/webview/v2/novel") "text/html; charset=utf-8" else "application/json; charset=utf-8",
                )
                ex.sendResponseHeaders(code, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
            start()
        }
        try {
            val port = appServer.address.port
            SessionHolder.accessToken = "valid_token"
            SessionHolder.refreshToken = "refresh_token"
            SessionHolder.expiresAtMillis = Long.MAX_VALUE
            SessionHolder.userId = "555"

            val api = PixivApi(
                baseUrl = "http://127.0.0.1:$port",
                appApiBaseUrl = "http://127.0.0.1:$port",
                cookieProvider = { "" },
                oauthClient = PixivOAuthClient(tokenUrl = "http://127.0.0.1:$port/auth/token"),
            )

            // Illust/manga series: descending App API response must flip to ascending 1..3 with prev/next populated.
            val illustDetail = api.illust("502")
            assertNotNull(illustDetail?.series)
            val illustSeries = illustDetail!!.series!!
            assertEquals("900", illustSeries.seriesId)
            assertEquals(2, illustSeries.order)
            assertEquals("501", illustSeries.prev?.id)
            assertEquals(1, illustSeries.prev?.order)
            assertEquals("503", illustSeries.next?.id)
            assertEquals(3, illustSeries.next?.order)

            val illustList = api.seriesEpisodes("900", "502", isNovel = false)
            assertEquals(listOf("501", "502", "503"), illustList.map { it.id })
            assertEquals(listOf(1, 2, 3), illustList.map { it.order })

            // Novel series fallback when webview omits seriesNavigation: paginates /v1/novel/series and populates prev/next.
            val novelFallback = api.novel("702")
            assertNotNull(novelFallback?.series)
            assertEquals(2, novelFallback!!.series!!.order)
            assertEquals("701", novelFallback.series!!.prev?.id)
            assertEquals("703", novelFallback.series!!.next?.id)
            assertEquals(listOf("701", "702", "703"), api.novelSeriesAllEpisodes("800").map { it.id })

            // Novel webview swapped prev/next normalization: ensures prev has order < current < next.
            val novelSwapped = api.novel("704")
            assertNotNull(novelSwapped?.series)
            assertEquals(4, novelSwapped!!.series!!.order)
            assertEquals("703", novelSwapped.series!!.prev?.id)
            assertEquals("705", novelSwapped.series!!.next?.id)
        } finally {
            SessionHolder.accessToken = null
            SessionHolder.refreshToken = null
            SessionHolder.expiresAtMillis = 0L
            SessionHolder.userId = null
            appServer.stop(0)
            appPool.shutdownNow()
        }
    }

    @Test
    fun `appApi deduplicates concurrent detail gets, caches 15s, and handles 429 retry and cooldown`() = runBlocking {
        val illustCalls = AtomicInteger(0)
        val searchCalls = AtomicInteger(0)
        val oauthRefreshCalls = AtomicInteger(0)
        val appPool = Executors.newCachedThreadPool()
        val appServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            executor = appPool
            createContext("/") { ex ->
                val path = ex.requestURI.path
                val (code, body) = when (path) {
                    "/auth/token" -> {
                        oauthRefreshCalls.incrementAndGet()
                        200 to """{"access_token":"t","expires_in":3600,"refresh_token":"r"}"""
                    }
                    "/v1/illust/detail" -> {
                        val q = ex.requestURI.rawQuery.orEmpty()
                        if ("illust_id=8889" in q) {
                            val n = illustCalls.incrementAndGet()
                            if (n == 2) {
                                429 to """{"error":{"message":"Rate Limit Exceeded"}}"""
                            } else {
                                200 to APP_ILLUST_DETAIL_JSON
                            }
                        } else {
                            illustCalls.incrementAndGet()
                            Thread.sleep(80L)
                            200 to APP_ILLUST_DETAIL_JSON
                        }
                    }
                    "/v1/search/illust" -> {
                        searchCalls.incrementAndGet()
                        429 to """{"error":{"message":"Rate Limit Exceeded"}}"""
                    }
                    else -> 404 to "{}"
                }
                val bytes = body.toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                ex.sendResponseHeaders(code, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
            start()
        }
        try {
            val port = appServer.address.port
            SessionHolder.accessToken = "valid_token"
            SessionHolder.refreshToken = "refresh_token"
            SessionHolder.expiresAtMillis = Long.MAX_VALUE
            SessionHolder.userId = "555"

            val api = PixivApi(
                baseUrl = "http://127.0.0.1:$port",
                appApiBaseUrl = "http://127.0.0.1:$port",
                cookieProvider = { "" },
                oauthClient = PixivOAuthClient(tokenUrl = "http://127.0.0.1:$port/auth/token"),
            )

            // Concurrent identical GETs deduplicate into a single HTTP request, then 15s cache serves repeat call.
            val concurrent = coroutineScope {
                List(4) { async { api.illust("8888") } }.awaitAll()
            }
            assertTrue(concurrent.all { it?.id == "8888" })
            assertEquals(1, illustCalls.get())
            assertEquals("8888", api.illust("8888")?.id)
            assertEquals(1, illustCalls.get())

            // Transient 429 on non-search GET automatically retries once and succeeds without OAuth refresh.
            assertEquals("8888", api.illust("8889")?.id)
            assertEquals(3, illustCalls.get())
            assertEquals(0, oauthRefreshCalls.get())

            // Search 429 does NOT auto-retry and immediately triggers cooldown for subsequent calls.
            var firstFail = false
            try {
                api.search(word = "test2", mode = SearchMode.KEYWORD, page = 1, limit = 10)
            } catch (_: Throwable) {
                firstFail = true
            }
            assertTrue(firstFail)
            assertEquals(1, searchCalls.get())
            val callsAfterCooldownTriggered = searchCalls.get()

            var shortCircuited = false
            try {
                api.search(word = "test3", mode = SearchMode.KEYWORD, page = 1, limit = 10)
            } catch (_: Throwable) {
                shortCircuited = true
            }
            assertTrue(shortCircuited)
            assertEquals(callsAfterCooldownTriggered, searchCalls.get())
            assertEquals(0, oauthRefreshCalls.get())
        } finally {
            SessionHolder.accessToken = null
            SessionHolder.refreshToken = null
            SessionHolder.expiresAtMillis = 0L
            SessionHolder.userId = null
            appServer.stop(0)
            appPool.shutdownNow()
        }
    }

    @Test
    fun `extractTrendingTagItems pairs popular tags with distinct covers and respects adult filter`() {
        val items = listOf(
            SearchItem(
                id = "1",
                category = SearchCategory.ILLUST,
                title = "Sky",
                thumbUrl = "https://i.pximg.net/1.jpg",
                fullUrl = "https://i.pximg.net/1.jpg",
                userId = "10",
                userName = "A",
                xRestrict = 0,
                width = 800,
                height = 800,
                pageCount = 1,
                textCount = 0,
                tags = listOf("オリジナル", "青空", "1000users入り"),
                seriesTitle = null,
            ),
            SearchItem(
                id = "2",
                category = SearchCategory.ILLUST,
                title = "Clouds",
                thumbUrl = "https://i.pximg.net/2.jpg",
                fullUrl = "https://i.pximg.net/2.jpg",
                userId = "11",
                userName = "B",
                xRestrict = 0,
                width = 800,
                height = 800,
                pageCount = 1,
                textCount = 0,
                tags = listOf("オリジナル", "風景"),
                seriesTitle = null,
            ),
            SearchItem(
                id = "3",
                category = SearchCategory.ILLUST,
                title = "Adult",
                thumbUrl = "https://i.pximg.net/3.jpg",
                fullUrl = "https://i.pximg.net/3.jpg",
                userId = "12",
                userName = "C",
                xRestrict = 1,
                width = 800,
                height = 800,
                pageCount = 1,
                textCount = 0,
                tags = listOf("R-18", "secret_tag"),
                seriesTitle = null,
            ),
        )
        val safe = moe.huiguang.pixiv.data.net.extractTrendingTagItems(items, limit = 10, includeAdult = false)
        assertEquals(listOf("オリジナル", "青空", "風景"), safe.map { it.tag })
        assertEquals("https://i.pximg.net/1.jpg", safe[0].thumbUrl)
        assertEquals("https://i.pximg.net/2.jpg", safe[2].thumbUrl)
        assertFalse(safe.any { it.tag == "1000users入り" || it.tag == "R-18" || it.tag == "secret_tag" })
    }

    @Test
    fun `cookie host allowlist permits only canonical pixiv web hosts while embed pixiv net remains allowed without cookies`() {
        val client = PixivApi(baseUrl = "https://www.pixiv.net")
        val wwwReq = Request.Builder().url("https://www.pixiv.net/artworks/1").build()
        val touchReq = Request.Builder().url("https://touch.pixiv.net/artworks/1").build()
        val apexReq = Request.Builder().url("https://pixiv.net/artworks/1").build()
        val cleartextReq = Request.Builder().url("http://www.pixiv.net/artworks/1").build()
        val embedReq = Request.Builder().url("https://embed.pixiv.net/pixivision/zh/a/1/ogimage.jpg").build()
        val pximgReq = Request.Builder().url("https://i.pximg.net/img-original/1.jpg").build()
        val evilReq = Request.Builder().url("https://evil.example/steal").build()

        assertTrue(client.isCookieAllowed(wwwReq))
        assertTrue(client.isCookieAllowed(touchReq))
        assertTrue(client.isCookieAllowed(apexReq))
        assertFalse(client.isCookieAllowed(cleartextReq))
        assertFalse(client.isCookieAllowed(embedReq))
        assertFalse(client.isCookieAllowed(pximgReq))
        assertFalse(client.isCookieAllowed(evilReq))

        assertTrue(client.isAllowedPixivHost(embedReq))
        assertTrue(client.isAllowedPixivHost(pximgReq))
        assertFalse(client.isAllowedPixivHost(evilReq))
    }

    @Test
    fun `authorWorksWindowInit and authorWorksWindowMore page bidirectionally on Web Ajax`() = runBlocking {
        val ids = (100 downTo 71).map { it.toString() } // 30 works newest-first
        val webServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        webServer.createContext("/") { ex ->
            val path = ex.requestURI.rawPath
            val query = ex.requestURI.rawQuery.orEmpty()
            val payload = when {
                path == "/ajax/user/42/profile/all" -> {
                    val illustObj = ids.joinToString(",") { "\"$it\":null" }
                    """{"error":false,"body":{"illusts":{$illustObj},"manga":{}}}"""
                }
                path == "/ajax/user/42/profile/illusts" -> {
                    val reqIds = Regex("ids%5B%5D=(\\d+)").findAll(query).map { it.groupValues[1] }.toList()
                    val worksObj = reqIds.joinToString(",") { id ->
                        """"$id":{"id":"$id","title":"Work $id","url":"https://i.pximg.net/$id.jpg","userId":"42","userName":"Artist","illustType":0,"xRestrict":0,"width":800,"height":800,"pageCount":1,"tags":[]}"""
                    }
                    """{"error":false,"body":{"works":{$worksObj}}}"""
                }
                else -> """{"error":true}"""
            }
            val bytes = payload.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        webServer.start()
        try {
            val url = "http://127.0.0.1:${webServer.address.port}"
            val testApi = PixivApi(baseUrl = url)
            val init = testApi.authorWorksWindowInit(userId = "42", currentId = "85", radius = 3)
            assertEquals(listOf("88", "87", "86", "85", "84", "83", "82"), init.items.map { it.id })
            assertTrue(init.hasNewer)
            assertTrue(init.hasOlder)

            val expandedNewer = testApi.authorWorksWindowMore(userId = "42", window = init, older = false, batchSize = 6)
            assertEquals("94", expandedNewer.items.first().id)
            assertEquals("82", expandedNewer.items.last().id)
            assertTrue(expandedNewer.hasNewer)
            assertTrue(expandedNewer.hasOlder)

            val expandedOlder = testApi.authorWorksWindowMore(userId = "42", window = expandedNewer, older = true, batchSize = 20)
            assertEquals("71", expandedOlder.items.last().id)
            assertEquals(false, expandedOlder.hasOlder)
            assertTrue(expandedOlder.hasNewer)
        } finally {
            webServer.stop(0)
        }
    }

    @Test
    fun `authorWorksWindow falls back to App API cursor paging when Web profile is unavailable`() = runBlocking {
        val oauthServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val portHolder = IntArray(1)
        oauthServer.createContext("/") { ex ->
            val path = ex.requestURI.rawPath
            val query = ex.requestURI.rawQuery.orEmpty()
            val (code, payload) = when {
                path == "/ajax/user/42/profile/all" -> 403 to """{"error":true}"""
                path == "/v1/user/illusts" && query.contains("offset=2") ->
                    200 to """{"illusts":[{"id":"80","title":"W80","type":"illust","x_restrict":0,"image_urls":{"square_medium":"https://i.pximg.net/80.jpg","medium":"https://i.pximg.net/80.jpg","large":"https://i.pximg.net/80.jpg"},"user":{"id":"42","name":"A"},"width":100,"height":100,"page_count":1,"tags":[]}],"next_url":null}"""
                path == "/v1/user/illusts" ->
                    200 to """{"illusts":[{"id":"100","title":"W100","type":"illust","x_restrict":0,"image_urls":{"square_medium":"https://i.pximg.net/100.jpg","medium":"https://i.pximg.net/100.jpg","large":"https://i.pximg.net/100.jpg"},"user":{"id":"42","name":"A"},"width":100,"height":100,"page_count":1,"tags":[]},{"id":"90","title":"W90","type":"illust","x_restrict":0,"image_urls":{"square_medium":"https://i.pximg.net/90.jpg","medium":"https://i.pximg.net/90.jpg","large":"https://i.pximg.net/90.jpg"},"user":{"id":"42","name":"A"},"width":100,"height":100,"page_count":1,"tags":[]}],"next_url":"http://127.0.0.1:${portHolder[0]}/v1/user/illusts?user_id=42&filter=for_android&offset=2"}"""
                else -> 404 to "{}"
            }
            val bytes = payload.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
            ex.sendResponseHeaders(code, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        oauthServer.start()
        portHolder[0] = oauthServer.address.port
        try {
            val url = "http://127.0.0.1:${oauthServer.address.port}"
            val appApi = PixivApi(
                baseUrl = url,
                appApiBaseUrl = url,
                oauthTokenProvider = { "oauth-access-token" },
                oauthRefreshTokenProvider = { "oauth-refresh-token" },
                oauthExpiresAtProvider = { Long.MAX_VALUE },
                oauthUserIdProvider = { "1001" },
            )
            val init = appApi.authorWorksWindowInit(userId = "42", currentId = "90")
            assertTrue(init.usesAppPaging)
            assertEquals(listOf("100", "90"), init.items.map { it.id })
            assertTrue(init.hasOlder)

            val more = appApi.authorWorksWindowMore(userId = "42", window = init, older = true)
            assertEquals(listOf("100", "90", "80"), more.items.map { it.id })
            assertEquals(false, more.hasOlder)
        } finally {
            oauthServer.stop(0)
        }
    }

    @Test
    fun `signed-in authorWorksWindowInit prefers App API illust+manga over guest Web Ajax`() = runBlocking {
        val requestedPaths = mutableListOf<String>()
        val dualServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val portHolder = IntArray(1)
        dualServer.createContext("/") { ex ->
            val path = ex.requestURI.rawPath
            val query = ex.requestURI.rawQuery.orEmpty()
            requestedPaths += "$path?$query"
            val (code, payload) = when {
                path == "/ajax/user/2001/profile/all" ->
                    200 to """{"error":false,"body":{"illusts":{"50":null},"manga":{}}}"""
                path == "/v1/user/illusts" && query.contains("type=manga") && query.contains("offset=2") ->
                    200 to """{"illusts":[{"id":"70","title":"M70","type":"manga","x_restrict":1,"image_urls":{"square_medium":"https://i.pximg.net/70.jpg","medium":"https://i.pximg.net/70.jpg","large":"https://i.pximg.net/70.jpg"},"user":{"id":"2001","name":"Artist"},"width":100,"height":100,"page_count":3,"tags":[]}],"next_url":null}"""
                path == "/v1/user/illusts" && query.contains("type=manga") ->
                    200 to """{"illusts":[{"id":"95","title":"M95","type":"manga","x_restrict":1,"image_urls":{"square_medium":"https://i.pximg.net/95.jpg","medium":"https://i.pximg.net/95.jpg","large":"https://i.pximg.net/95.jpg"},"user":{"id":"2001","name":"Artist"},"width":100,"height":100,"page_count":2,"tags":[]}],"next_url":"http://127.0.0.1:${portHolder[0]}/v1/user/illusts?user_id=2001&type=manga&filter=for_android&offset=2"}"""
                path == "/v1/user/illusts" && query.contains("type=illust") && query.contains("offset=2") ->
                    200 to """{"illusts":[{"id":"80","title":"I80","type":"illust","x_restrict":1,"image_urls":{"square_medium":"https://i.pximg.net/80.jpg","medium":"https://i.pximg.net/80.jpg","large":"https://i.pximg.net/80.jpg"},"user":{"id":"2001","name":"Artist"},"width":100,"height":100,"page_count":1,"tags":[]}],"next_url":null}"""
                path == "/v1/user/illusts" && query.contains("type=illust") ->
                    200 to """{"illusts":[{"id":"100","title":"I100","type":"illust","x_restrict":1,"image_urls":{"square_medium":"https://i.pximg.net/100.jpg","medium":"https://i.pximg.net/100.jpg","large":"https://i.pximg.net/100.jpg"},"user":{"id":"2001","name":"Artist"},"width":100,"height":100,"page_count":1,"tags":[]},{"id":"90","title":"I90","type":"illust","x_restrict":1,"image_urls":{"square_medium":"https://i.pximg.net/90.jpg","medium":"https://i.pximg.net/90.jpg","large":"https://i.pximg.net/90.jpg"},"user":{"id":"2001","name":"Artist"},"width":100,"height":100,"page_count":1,"tags":[]}],"next_url":"http://127.0.0.1:${portHolder[0]}/v1/user/illusts?user_id=2001&type=illust&filter=for_android&offset=2"}"""
                else -> 404 to "{}"
            }
            val bytes = payload.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
            ex.sendResponseHeaders(code, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        dualServer.start()
        portHolder[0] = dualServer.address.port
        try {
            val url = "http://127.0.0.1:${dualServer.address.port}"
            val signedInApi = PixivApi(
                baseUrl = url,
                appApiBaseUrl = url,
                oauthTokenProvider = { "oauth-access-token" },
                oauthRefreshTokenProvider = { "oauth-refresh-token" },
                oauthExpiresAtProvider = { Long.MAX_VALUE },
                oauthUserIdProvider = { "1001" },
            )
            val init = signedInApi.authorWorksWindowInit(userId = "2001", currentId = "95")
            assertTrue(init.usesAppPaging)
            // currentId "95" is in the manga stream, so the illust stream fetches through page 2 (up to 3 pages).
            assertEquals(listOf("100", "95", "90", "80"), init.items.map { it.id })
            assertTrue(init.hasOlder)
            assertTrue(requestedPaths.none { it.startsWith("/ajax/user/") })

            val more = signedInApi.authorWorksWindowMore(userId = "2001", window = init, older = true)
            assertEquals(listOf("100", "95", "90", "80", "70"), more.items.map { it.id })
            assertEquals(false, more.hasOlder)
        } finally {
            dualServer.stop(0)
        }
    }

    @Test
    fun `illustPreview and novelPreview perform a single lightweight request and map 404 to null`() = runBlocking {
        val requested = mutableListOf<String>()
        val srv = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        srv.createContext("/") { ex ->
            val path = ex.requestURI.rawPath
            val query = ex.requestURI.rawQuery.orEmpty()
            requested += "$path?$query"
            val (code, payload) = when {
                path == "/v1/illust/detail" && query.contains("illust_id=101") ->
                    200 to """{"illust":{"id":101,"title":"Preview I","type":"manga","x_restrict":0,"image_urls":{"square_medium":"https://i.pximg.net/101.jpg","medium":"https://i.pximg.net/101m.jpg","large":"https://i.pximg.net/101l.jpg"},"user":{"id":1,"name":"Art"},"width":800,"height":600,"page_count":3,"tags":[],"series":{"id":5,"title":"S"}}}"""
                path == "/v2/novel/detail" && query.contains("novel_id=202") ->
                    200 to """{"novel":{"id":202,"title":"Preview N","x_restrict":0,"image_urls":{"square_medium":"https://i.pximg.net/202.jpg","medium":"https://i.pximg.net/202m.jpg"},"user":{"id":2,"name":"Writer"},"text_length":1500,"tags":[]}}"""
                else -> 404 to "{}"
            }
            val bytes = payload.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
            ex.sendResponseHeaders(code, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        srv.start()
        try {
            val url = "http://127.0.0.1:${srv.address.port}"
            val api = PixivApi(
                baseUrl = url,
                appApiBaseUrl = url,
                oauthTokenProvider = { "oauth-access-token" },
                oauthRefreshTokenProvider = { "oauth-refresh-token" },
                oauthExpiresAtProvider = { Long.MAX_VALUE },
                oauthUserIdProvider = { "1001" },
            )
            val illust = api.illustPreview("101")
            assertNotNull(illust)
            assertEquals("Preview I", illust!!.title)
            assertEquals(SearchCategory.MANGA, illust.category)
            assertEquals(3, illust.pageCount)

            val novel = api.novelPreview("202")
            assertNotNull(novel)
            assertEquals("Preview N", novel!!.title)
            assertEquals(SearchCategory.NOVEL, novel.category)
            assertEquals(1500, novel.textCount)

            assertNull(api.illustPreview("999"))
            assertNull(api.novelPreview("999"))
            // Must not trigger series episode or novel webview secondary requests.
            assertEquals(4, requested.size)
            assertTrue(requested.none { it.contains("webview") || it.contains("series") })
        } finally {
            srv.stop(0)
        }
    }

    @Test
    fun `tagEncyclopedia parses normal, redirect and disambiguation Pixpedia entries`() = runBlocking {
        val srv = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        srv.createContext("/") { ex ->
            val path = ex.requestURI.rawPath
            val payload = when {
                path.contains("localized") -> """{"error":false,"body":{"tagTranslation":{"LOCALIZED":{"zh":"初音未来","zh_tw":"初音未來（繁）","en":"Hatsune Miku"}}}}"""
                path.contains("redirect_tag") -> """{"error":false,"body":{"tag":"redirect_tag","tagTranslation":{"redirect_tag":{"zh":"别名标签","en":"Alias","romaji":"alias"}},"pixpedia":{"tag":"canonical_tag","abstract":"「canonical_tag」の表記揺れ。","parent_tag":"canonical_tag","image":"https://i.pximg.net/r.jpg"}}}"""
                path.contains("ambig_tag") -> """{"error":false,"body":{"tag":"ambig_tag","pixpedia":{"tag":"ambig_tag","abstract":"複数の意味を持つ曖昧さ回避記事。「意味A」または「意味B」を参照。","children_tags":["意味A","意味B","意味C"],"siblings_tags":["意味D"]}}}"""
                else -> """{"error":false,"body":{"tag":"normal_tag","tagTranslation":{"normal_tag":{"zh":"风景","en":"scenery","romaji":"fuukei"}},"pixpedia":{"tag":"normal_tag","abstract":"自然の景色を描いた作品。<br>詳細あり。","parent_tag":"背景","siblings_tags":["自然","空"],"image":"https://i.pximg.net/n.jpg"}}}"""
            }
            val bytes = payload.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        srv.start()
        try {
            val testApi = PixivApi(baseUrl = "http://127.0.0.1:${srv.address.port}")
            val normal = testApi.tagEncyclopedia("normal_tag", lang = "zh-CN")
            assertNotNull(normal)
            assertEquals(moe.huiguang.pixiv.data.model.TagEncyclopediaKind.NORMAL, normal!!.pixpediaKind)
            assertEquals("风景", normal.translatedName)
            assertEquals("風景", normal.platformName("zh-TW"))
            assertEquals(null, normal.platformName("ja"))
            val localized = testApi.tagEncyclopedia("localized", lang = "zh-CN")!!
            assertEquals("初音未來（繁）", localized.platformName("zh-TW"))
            assertEquals("初音未来", localized.platformName("zh-CN"))
            assertEquals("Hatsune Miku", localized.platformName("en"))
            assertEquals("fuukei", normal.romaji)
            assertEquals("背景", normal.pixpediaParentTag)
            assertTrue(normal.pixpediaAbstract!!.contains("自然の景色"))
            assertTrue(normal.pixpediaUrl!!.startsWith("https://dic.pixiv.net/a/"))

            val redir = testApi.tagEncyclopedia("redirect_tag", lang = "zh-CN")
            assertNotNull(redir)
            assertEquals(moe.huiguang.pixiv.data.model.TagEncyclopediaKind.REDIRECT, redir!!.pixpediaKind)
            assertEquals("canonical_tag", redir.pixpediaRedirectTarget)

            val ambig = testApi.tagEncyclopedia("ambig_tag", lang = "zh-CN")
            assertNotNull(ambig)
            assertEquals(moe.huiguang.pixiv.data.model.TagEncyclopediaKind.DISAMBIGUATION, ambig!!.pixpediaKind)
            assertEquals(listOf("意味A", "意味B", "意味C", "意味D"), ambig.pixpediaDisambiguationTags)
        } finally {
            srv.stop(0)
        }
    }

    private companion object {
        const val APP_ILLUST_DETAIL_JSON = """
        {"illust":{
          "id":8888,"title":"AppIllust","type":"illust","caption":"cap",
          "restrict":0,"x_restrict":1,"page_count":1,"width":1000,"height":1500,
          "total_bookmarks":42,"total_view":1200,"create_date":"2026-02-01T00:00:00+09:00",
          "is_bookmarked":true,"illust_ai_type":1,
          "image_urls":{"square_medium":"https://i.pximg.net/sq.jpg","medium":"https://i.pximg.net/med.jpg","large":"https://i.pximg.net/lg.jpg"},
          "meta_single_page":{"original_image_url":"https://i.pximg.net/orig.jpg"},
          "user":{"id":42,"name":"AppAuthor","profile_image_urls":{"medium":"https://i.pximg.net/u.jpg"}},
          "tags":[{"name":"Original"}]
        }}
        """

        const val APP_NOVEL_DETAIL_JSON = """
        {"novel":{
          "id":9999,"title":"AppNovel","caption":"ncap","x_restrict":0,"text_length":120,
          "total_bookmarks":10,"total_view":200,"create_date":"2026-02-01T00:00:00+09:00",
          "is_bookmarked":false,"novel_ai_type":1,
          "image_urls":{"medium":"https://i.pximg.net/ncover.jpg"},
          "user":{"id":42,"name":"AppAuthor"},
          "tags":[{"name":"Fantasy"}]
        }}
        """

        const val APP_NOVEL_WEBVIEW_HTML = """
        <html><script>var x = {novel: {"id":"9999","text":"Hello OAuth Novel\nLine 2","language":"en","images":{},"illusts":{}}, isOwnWork: false};</script></html>
        """

        const val APP_USER_SEARCH_JSON = """
        {"user_previews":[
          {"user":{"id":42,"name":"Artist","comment":"hi","profile_image_urls":{"medium":"https://i.pximg.net/a.jpg"}},"illusts":[]}
        ]}
        """
        const val APP_FOLLOWING_JSON = """
        {"user_previews":[
          {
            "user":{"id":42,"name":"Artist","comment":"hi","profile_image_urls":{"medium":"https://i.pximg.net/a.jpg"}},
            "illusts":[
              {"id":8881,"title":"Work1","type":"illust","x_restrict":0,"page_count":1,"width":800,"height":1000,
               "image_urls":{"square_medium":"https://i.pximg.net/8881_sq.jpg","medium":"https://i.pximg.net/8881_m.jpg","large":"https://i.pximg.net/8881_l.jpg"},
               "meta_single_page":{"original_image_url":"https://i.pximg.net/8881.jpg"},
               "user":{"id":42,"name":"Artist"},"tags":[{"name":"tag1"}]},
              {"id":8882,"title":"Work2","type":"manga","x_restrict":0,"page_count":2,"width":800,"height":1000,
               "image_urls":{"square_medium":"https://i.pximg.net/8882_sq.jpg","medium":"https://i.pximg.net/8882_m.jpg","large":"https://i.pximg.net/8882_l.jpg"},
               "user":{"id":42,"name":"Artist"},"tags":[]},
              {"id":8883,"title":"Work3","type":"illust","x_restrict":0,"page_count":1,"width":800,"height":1000,
               "image_urls":{"square_medium":"https://i.pximg.net/8883_sq.jpg","medium":"https://i.pximg.net/8883_m.jpg","large":"https://i.pximg.net/8883_l.jpg"},
               "user":{"id":42,"name":"Artist"},"tags":[]},
              {"id":8884,"title":"Work4","type":"illust","x_restrict":0,"page_count":1,"width":800,"height":1000,
               "image_urls":{"square_medium":"https://i.pximg.net/8884_sq.jpg","medium":"https://i.pximg.net/8884_m.jpg","large":"https://i.pximg.net/8884_l.jpg"},
               "user":{"id":42,"name":"Artist"},"tags":[]}
            ]
          }
        ]}
        """
        const val WEB_FOLLOWING_JSON = """
        {"error":false,"body":{"users":[{
          "userId":"99","userName":"絵師A",
          "profileImageUrl":"https://i.pximg.net/user/99.png",
          "userComment":"hi",
          "illusts":[
            {"id":"501","title":"近作1","illustType":0,"url":"https://i.pximg.net/501.jpg","userId":"99","userName":"絵師A","width":800,"height":1000},
            {"id":"502","title":"近作2","illustType":1,"url":"https://i.pximg.net/502.jpg","userId":"99","userName":"絵師A","width":800,"height":1000,"pageCount":3},
            {"id":"503","title":"近作3","illustType":0,"url":"https://i.pximg.net/503.jpg","userId":"99","userName":"絵師A","width":800,"height":1000},
            {"id":"504","title":"近作4","illustType":0,"url":"https://i.pximg.net/504.jpg","userId":"99","userName":"絵師A","width":800,"height":1000}
          ]
        }]}}
        """
        const val ILLUST_JSON = """
        {"error":false,"body":{
          "illustId":"777","illustTitle":"テスト絵","userId":"42","userName":"作者",
          "urls":{"thumb":"https://i.pximg.net/thumb.jpg","small":"https://i.pximg.net/small.jpg",
                  "regular":"https://i.pximg.net/master.jpg","original":"https://i.pximg.net/original.jpg"},
          "pageCount":2,"xRestrict":0,"width":800,"height":1200,
          "bookmarkCount":10,"likeCount":3,"viewCount":100,"createDate":"2026-01-01T00:00:00+09:00",
          "tags":{"tags":[{"tag":"初音ミク"},{"tag":"オリジナル"}]},
          "seriesNavData":{"seriesId":"900","title":"連作","order":2,
                           "prev":{"id":"776","title":"前","order":1},"next":null},
          "userIllusts":{
            "778":{"id":"778","title":"次作","illustType":0,"url":"https://i.pximg.net/778.jpg","userId":"42","userName":"作者","width":800,"height":800,"pageCount":1},
            "777":{"id":"777","title":"テスト絵","illustType":0,"url":"https://i.pximg.net/777.jpg","userId":"42","userName":"作者","width":800,"height":1200,"pageCount":2},
            "776":{"id":"776","title":"前作","illustType":0,"url":"https://i.pximg.net/776.jpg","userId":"42","userName":"作者","width":800,"height":800,"pageCount":1},
            "775":null
          }
        }}
        """

        const val NOVEL_JSON = """
        {"error":false,"body":{
          "id":"888","title":"小説","userId":"42","userName":"作者",
          "coverUrl":"https://i.pximg.net/cover.jpg","description":"あらすじ",
          "content":"一行目\n[uploadedimage:555]\n二行目",
          "textEmbeddedImages":{"555":{"novelImageId":"555","urls":{
            "480mw":"https://i.pximg.net/480.jpg",
            "1200x1200":"https://i.pximg.net/1200.jpg",
            "original":"https://i.pximg.net/orig.jpg"}}},
          "tags":{"tags":[{"tag":"夢小説"}]},
          "xRestrict":1,"isLoginOnly":false,"characterCount":10,"readingTime":1,
          "bookmarkCount":2,"likeCount":1,"viewCount":5,"createDate":"2026-01-01T00:00:00+09:00"
        }}
        """

        const val SELF_JSON = """
        {"error":false,"body":{"userData":{"id":"12345","name":"me"}}}
        """

        const val SEARCH_ART_JSON = """
        {"error":false,"body":{"illustManga":{"total":4200,"data":[{
          "id":"100","title":"作品A","illustType":1,
          "url":"https://i.pximg.net/c/250x250_80_a2/img-master/img/2026/01/01/00/00/00/100_p0_square1200.jpg",
          "userId":"1","userName":"u","xRestrict":0,"width":600,"height":800,
          "pageCount":3,"tags":["tag1","tag2"]
        }]},"tagTranslation":{"風景":{"en":"scenery"}}}}
        """

        const val SEARCH_NOVEL_JSON = """
        {"error":false,"body":{"novel":{"total":180,"data":[{
          "id":"200","title":"小説B","url":"https://i.pximg.net/c/250x250_80_a2/img-master/img/2026/01/01/00/00/00/200_p0_square1200.jpg",
          "userId":"2","userName":"v","xRestrict":0,"textCount":1200,"tags":["小説"],
          "seriesTitle":"連作"
        }]}}}
        """

        const val SEARCH_TAG_INFO_JSON = """
        {"error":false,"body":{"tag":"風景","pixpedia":{"image":"https://i.pximg.net/c/540x540_70/img-master/img/tag_cover.jpg","id":38474246}}}
        """

        const val SEARCH_USERS_JSON = """
        {"error":false,"body":{"user":{"data":[{
          "userId":"99","userName":"絵師A",
          "profileImg":"https://i.pximg.net/user/99.png",
          "comment":"简介<br />第二行",
          "recentWorks":[{"id":"501","title":"近作","illustType":0,"url":"https://i.pximg.net/501.jpg","userId":"99","userName":"絵師A","width":800,"height":1000}]
        }]}}}
        """

        const val DISCOVERY_ILLUST_JSON = """
        {"error":false,"body":{"illusts":[{
          "id":"401","title":"漫画D","illustType":1,"xRestrict":0,
          "url":"https://i.pximg.net/c/360x360_70/custom-thumb/img/401_p0_custom1200.jpg",
          "userId":"10","userName":"漫画家","width":800,"height":1200,"pageCount":4,"tags":["漫画"]
        }]}}
        """

        const val DISCOVERY_NOVEL_JSON = """
        {"error":false,"body":{"novels":[{
          "id":"402","title":"小说D","xRestrict":0,
          "url":"https://i.pximg.net/c/600x600/novel-cover-master/402.jpg",
          "userId":"11","userName":"作者N","textCount":8500,"readingTime":1200,
          "description":"短篇<br>简介","tags":["原创"]
        }]}}
        """

        const val RANKING_JSON = """
        {"contents":[{
          "illust_id":301,"title":"榜单作品","illust_type":"0","illust_page_count":"2",
          "url":"https://i.pximg.net/c/480x960/img-master/301_p0_master1200.jpg",
          "user_id":12,"user_name":"作者R","width":1000,"height":1400,"tags":["tag"],
          "illust_content_type":{"sexual":0}
        }]}
        """

        const val BOOKMARK_ILLUSTS_JSON = """
        {"error":false,"body":{"total":12,"works":[{
          "id":"777","title":"絵A","url":"https://i.pximg.net/c/250x250_80_a2/img-master/777_p0_square1200.jpg",
          "userId":"1","userName":"u","pageCount":2,"xRestrict":0,"illustType":0,"width":800,"height":1200,
          "tags":["tag1"],"bookmarkData":{"id":"bm-1","private":true}
        }]}}
        """

        const val BOOKMARK_NOVELS_JSON = """
        {"error":false,"body":{"total":3,"works":[{
          "id":"888","title":"小説B","url":"https://i.pximg.net/novel/888.jpg",
          "userId":"2","userName":"v","textCount":1200,"xRestrict":0,
          "tags":["小説"],"bookmarkData":{"id":"bm-2","private":true}
        }]}}
        """

        const val USER_WITH_BG_JSON = """
        {"error":false,"body":{
          "userId":"42","name":"絵師42","imageBig":"https://i.pximg.net/42.png",
          "comment":"bio","following":5,"mypixivCount":1,"premium":false,"isFollowed":false,
          "webpage":"https://mobile.twitter.com/springcat_nyan",
          "social":{"twitter":{"url":"https://twitter.com/springcat_nyan"},"pawoo":{"url":"https://pawoo.net/@springcat"}},
          "background":{"url":"https://i.pximg.net/c/1920x960_80_a2_g5/background/img/2026/bg.jpg"}
        }}
        """

        const val USER_NO_BG_JSON = """
        {"error":false,"body":{
          "userId":"43","name":"絵師43","imageBig":"https://i.pximg.net/43.png",
          "comment":"bio","following":0,"mypixivCount":0,"premium":false,"isFollowed":false,
          "background":null
        }}
        """

        const val USER_PROFILE_ALL_JSON = """
        {"error":false,"body":{
          "illusts":{"901":null},
          "manga":{"902":null},
          "novels":{}
        }}
        """

        const val USER_PROFILE_ILLUSTS_JSON = """
        {"error":false,"body":{"works":{
          "901":{"id":"901","title":"Illust901","illustType":0,"xRestrict":0,"url":"https://i.pximg.net/901.jpg","userId":"42","userName":"絵師42","width":800,"height":1000,"pageCount":1,"tags":["t1"]},
          "902":{"id":"902","title":"Manga902","illustType":1,"xRestrict":0,"url":"https://i.pximg.net/902.jpg","userId":"42","userName":"絵師42","width":800,"height":1200,"pageCount":8,"tags":["t2"]}
        }}}
        """

        const val RECOMMEND_INIT_JSON = """
        {"error":false,"body":{
          "illusts":[
            {"isAdContainer":true,"id":"999999"},
            {"id":"601","title":"Rel1","illustType":0,"xRestrict":0,"url":"https://i.pximg.net/601.jpg","userId":"20","userName":"U20","width":700,"height":900,"pageCount":1,"tags":["a"]}
          ],
          "nextIds":["602","603","not-numeric"]
        }}
        """

        const val RECOMMEND_ILLUSTS_JSON = """
        {"error":false,"body":{
          "illusts":[
            {"id":"602","title":"Rel2","illustType":1,"xRestrict":0,"url":"https://i.pximg.net/602.jpg","userId":"21","userName":"U21","width":600,"height":800,"pageCount":3,"tags":["b"]},
            {"id":"603","title":"Rel3","illustType":0,"xRestrict":0,"url":"https://i.pximg.net/603.jpg","userId":"22","userName":"U22","width":800,"height":600,"pageCount":1,"tags":["c"]}
          ]
        }}
        """

        const val NOVEL_SERIES_META_JSON = """
        {"error":false,"body":{
          "id":"700","title":"連作","userId":"42","userName":"作者",
          "caption":"説明","publishedContentCount":3,"isConcluded":false,"isWatched":false
        }}
        """

        const val NOVEL_SERIES_CONTENT_JSON = """
        {"error":false,"body":{
          "page":{"seriesContents":[
            {"id":"888","series":{"contentOrder":1}},
            {"id":"889","series":{"contentOrder":2}},
            {"id":"890","series":{"contentOrder":3}}
          ]},
          "thumbnails":{"novel":[
            {"id":"889","title":"第二話","url":"https://i.pximg.net/889.jpg","userName":"作者","seriesContentOrder":2},
            {"id":"888","title":"第一話","url":"https://i.pximg.net/888.jpg","userName":"作者","seriesContentOrder":1}
          ]}
        }}
        """

        const val APP_WATCHLIST_MANGA_JSON = """
        {"series":[{
          "id":301,"title":"MangaSeries",
          "user":{"id":42,"name":"MangaAuthor"},
          "published_content_count":12,
          "cover_image_urls":{"medium":"https://i.pximg.net/mseries-header.jpg"},
          "latest_content":{"id":9100,"title":"Ep 12","x_restrict":0,"illust_ai_type":1,"image_urls":{"medium":"https://i.pximg.net/ep12-thumb.jpg"}}
        }]}
        """

        const val APP_ILLUST_SERIES_JSON = """
        {"illust_series_detail":{
          "id":301,"title":"MangaHeaderTitle","caption":"Manga caption",
          "cover_image_urls":{"large":"https://i.pximg.net/mseries-header-lg.jpg","medium":"https://i.pximg.net/mseries-header.jpg"},
          "series_work_count":12,"create_date":"2026-01-01T00:00:00+09:00","watchlist_added":false,
          "translation":{"title":{"text":"OfficialMangaSeriesTitle","type":"manual"}},
          "user":{"id":42,"name":"MangaAuthor","profile_image_urls":{"medium":"https://i.pximg.net/avatar42.jpg"}}
        },"illusts":[
          {"id":9100,"title":"Ep 12","type":"manga","page_count":10,"create_date":"2026-02-01T00:00:00+09:00","image_urls":{"medium":"https://i.pximg.net/ep12.jpg"},"user":{"id":42,"name":"MangaAuthor"}}
        ]}
        """

        const val APP_NOVEL_SERIES_JSON = """
        {"novel_series_detail":{
          "id":700,"title":"NovelHeaderTitle","caption":"Novel caption",
          "content_count":8,"total_character_count":42500,"is_concluded":true,"watchlist_added":false,
          "cover_image_urls":{"medium":"https://i.pximg.net/nseries-header.jpg"},
          "translation":{"title":{"text":"OfficialNovelSeriesTitle","type":"manual"},"caption":{"text":"OfficialNovelSeriesCaption","type":"auto"}},
          "user":{"id":43,"name":"NovelAuthor","profile_image_urls":{"medium":"https://i.pximg.net/avatar43.jpg"}}
        },"novel_series_first_novel":{"id":9190,"image_urls":{"medium":"https://i.pximg.net/nfirst.jpg"}},
        "novels":[
          {"id":9200,"title":"Ch 5","translation":{"title":{"text":"OfficialCh5","type":"manual"}},"image_urls":{"medium":"https://i.pximg.net/nch5.jpg"},"user":{"id":43,"name":"NovelAuthor"}}
        ]}
        """

        const val APP_WATCHLIST_NOVEL_JSON = """
        {"series":[{
          "id":700,"title":"NovelSeries",
          "url":"https://i.pximg.net/nseries-flat.jpg",
          "published_content_count":5,
          "latest_content_id":9200,
          "user":{"id":43,"name":"NovelAuthor"}
        }]}
        """

        const val WEB_WATCHLIST_MANGA_JSON = """
        {"error":false,"body":{
          "page":{"series":[{
            "id":"501","title":"連作漫画","userId":"10","userName":"作者M",
            "latestContentId":"5012","publishedContentCount":12,
            "coverImage":"https://i.pximg.net/m501.jpg","xRestrict":0
          }]},
          "thumbnails":{"illust":[{
            "id":"5012","title":"第12話","url":"https://i.pximg.net/5012.jpg","userId":"10","userName":"作者M","xRestrict":0,"aiType":1
          }]}
        }}
        """

        const val WEB_WATCHLIST_NOVEL_JSON = """
        {"error":false,"body":{
          "page":{"series":[{
            "id":"700","title":"連作小説","userId":"11","userName":"作者N",
            "latestContentId":"7008","publishedContentCount":8,
            "coverImage":"https://i.pximg.net/n700.jpg","xRestrict":0
          }]},
          "thumbnails":{"novel":[{
            "id":"7008","title":"第八話","url":"https://i.pximg.net/7008.jpg","userId":"11","userName":"作者N","xRestrict":0,"aiType":1
          }]}
        }}
        """
    }
}
