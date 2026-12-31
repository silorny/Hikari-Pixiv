package moe.huiguang.pixiv.data

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import moe.huiguang.pixiv.data.model.RecommendFilterConfig
import moe.huiguang.pixiv.data.model.RecommendQualityEngine
import moe.huiguang.pixiv.data.model.RecommendQualityLevel
import moe.huiguang.pixiv.data.model.SearchCategory
import moe.huiguang.pixiv.data.model.SearchItem
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.net.extractCookieUserId
import moe.huiguang.pixiv.data.net.extractPhpsessidValue
import moe.huiguang.pixiv.data.net.interleaveR18Recommended
import moe.huiguang.pixiv.data.net.normalizeManualWebCookieInput
import moe.huiguang.pixiv.data.store.HomeRecommendSource
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList

class DualApiR18RecommendTest {

    private lateinit var webServer: HttpServer
    private lateinit var appServer: HttpServer
    private var webBase = ""
    private var appBase = ""
    private val webPaths = CopyOnWriteArrayList<String>()
    private val appPaths = CopyOnWriteArrayList<String>()
    @Volatile private var webStatus = 200
    @Volatile private var webErrorPayload = false

    @Before
    fun setUp() {
        webServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        webServer.createContext("/") { ex ->
            val path = ex.requestURI.rawPath + (ex.requestURI.rawQuery?.let { "?$it" } ?: "")
            webPaths.add(path)
            val body = when {
                webStatus != 200 -> "{}"
                webErrorPayload -> """{"error":true,"message":"unauthorized","body":null}"""
                path.startsWith("/ajax/top/illust?mode=r18") -> WEB_TOP_ILLUST_R18
                path.startsWith("/ajax/top/illust?mode=all") -> WEB_TOP_ILLUST_ALL
                path.startsWith("/ajax/top/manga?mode=r18") -> WEB_TOP_MANGA_R18
                path.startsWith("/ajax/top/manga?mode=all") -> WEB_TOP_MANGA_ALL
                path.startsWith("/ajax/top/novel?mode=all") -> """{"error":false,"body":{"thumbnails":{"novel":[]},"page":{"recommend":{"ids":[]}}}}"""
                path.startsWith("/ajax/illust/discovery?mode=r18") -> WEB_DISCOVERY_ILLUST_R18
                path.startsWith("/ajax/illust/discovery?mode=all") -> WEB_DISCOVERY_ILLUST_ALL
                path.startsWith("/ajax/manga/discovery?mode=r18") -> WEB_DISCOVERY_MANGA_R18
                path.startsWith("/ajax/manga/discovery?mode=all") -> WEB_DISCOVERY_MANGA_ALL
                path.startsWith("/ajax/novel/discovery?mode=all") -> """{"error":false,"body":{"novels":[]}}"""
                else -> "{}"
            }
            val bytes = body.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
            ex.sendResponseHeaders(webStatus, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        webServer.start()
        webBase = "http://127.0.0.1:${webServer.address.port}"

        appServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        appServer.createContext("/") { ex ->
            val path = ex.requestURI.rawPath + (ex.requestURI.rawQuery?.let { "?$it" } ?: "")
            appPaths.add(path)
            val body = when {
                path.startsWith("/v1/illust/recommended") -> APP_ILLUST_REC
                path.startsWith("/v1/manga/recommended") -> APP_MANGA_REC
                path.startsWith("/v1/novel/recommended") -> """{"novels":[]}"""
                path.startsWith("/v2/illust/follow") -> """{"illusts":[]}"""
                path.startsWith("/v1/illust/ranking") -> """{"illusts":[]}"""
                path.startsWith("/v1/trending-tags/illust") -> """{"trend_tags":[]}"""
                else -> """{"illusts":[]}"""
            }
            val bytes = body.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        appServer.start()
        appBase = "http://127.0.0.1:${appServer.address.port}"
    }

    @After
    fun tearDown() {
        webServer.stop(0)
        appServer.stop(0)
    }

    private fun item(id: String, cat: SearchCategory = SearchCategory.ILLUST, xr: Int = 0) = SearchItem(
        id = id,
        category = cat,
        title = "W$id",
        thumbUrl = "https://i.pximg.net/$id.jpg",
        fullUrl = "https://i.pximg.net/$id.jpg",
        userId = "1",
        userName = "A",
        xRestrict = xr,
        width = 800,
        height = 1000,
        pageCount = 1,
        textCount = 0,
        tags = emptyList(),
        seriesTitle = null,
    )

    @Test
    fun `interleaveR18Recommended mixes 2 SFW to 1 R18 and deduplicates`() {
        val sfw = listOf(item("1"), item("2"), item("3"), item("4"))
        val r18 = listOf(item("2", xr = 1), item("901", xr = 1), item("902", xr = 1), item("903", xr = 1))
        val mixed = interleaveR18Recommended(sfw, r18, stride = 2)
        assertEquals(listOf("1", "2", "901", "3", "4", "902", "903"), mixed.map { it.id })
    }

    @Test
    fun `cookie helpers extract uid and normalize bare or full cookie input`() {
        assertEquals("123456", extractCookieUserId("PHPSESSID=123456_abcdef; foo=bar"))
        assertEquals("999", extractCookieUserId("PHPSESSID=anon; PHPSESSID=999_token"))
        assertNull(extractCookieUserId("PHPSESSID=anonymous_no_digits"))
        assertNull(extractCookieUserId(""))

        assertEquals("PHPSESSID=123_tok", normalizeManualWebCookieInput("  123_tok  "))
        assertEquals("PHPSESSID=123_tok; a=1", normalizeManualWebCookieInput("PHPSESSID=123_tok; a=1"))
        assertEquals("", normalizeManualWebCookieInput("   "))

        assertEquals("123456_abcdef", extractPhpsessidValue("foo=bar; PHPSESSID=123456_abcdef; baz=qux"))
        assertNull(extractPhpsessidValue("foo=bar"))
        assertNull(extractPhpsessidValue(""))
    }

    @Test
    fun `web recommend source uses web endpoints and falls back to app on 401`() = runBlocking {
        val api = PixivApi(
            baseUrl = webBase,
            appApiBaseUrl = appBase,
            cookieProvider = { "PHPSESSID=42_secret" },
            oauthTokenProvider = { "oauth_tok" },
            oauthExpiresAtProvider = { Long.MAX_VALUE },
            oauthUserIdProvider = { "42" },
            includeWebR18InRecommendProvider = { true },
            homeRecommendSourceProvider = { HomeRecommendSource.WEB },
        )
        val feed = api.homeFeed()!!
        assertFalse(api.webR18SessionExpired.value)
        assertTrue(webPaths.any { it.startsWith("/ajax/top/illust?mode=all") })
        assertTrue(webPaths.any { it.startsWith("/ajax/top/illust?mode=r18") })
        assertTrue(feed.recommended.any { it.id == "801" })
        assertTrue(feed.recommended.any { it.id == "901" && it.xRestrict >= 1 })
        assertTrue(feed.recommended.none { it.id == "101" })

        val more = api.homeSectionMore(section = 0, category = 1, page = 2)
        assertTrue(webPaths.any { it.startsWith("/ajax/illust/discovery?mode=all") })
        assertTrue(more.any { it.id == "811" })
        assertTrue(more.any { it.id == "911" && it.xRestrict >= 1 })

        webStatus = 401
        val fallbackFeed = api.homeFeed()!!
        assertTrue(api.webR18SessionExpired.value)
        assertTrue(fallbackFeed.recommended.any { it.id == "101" })
    }

    @Test
    fun `dual api stays on app api when toggle is off`() = runBlocking {
        val api = PixivApi(
            baseUrl = webBase,
            appApiBaseUrl = appBase,
            cookieProvider = { "PHPSESSID=42_secret" },
            oauthTokenProvider = { "oauth_tok" },
            oauthExpiresAtProvider = { Long.MAX_VALUE },
            oauthUserIdProvider = { "42" },
            includeWebR18InRecommendProvider = { false },
        )
        val feed = api.homeFeed()!!
        assertTrue(appPaths.any { it.startsWith("/v1/illust/recommended") })
        assertTrue(webPaths.none { it.contains("mode=r18") })
        assertTrue(feed.recommended.none { it.xRestrict >= 1 })
    }

    @Test
    fun `dual api mixes web r18 into app homeFeed and homeSectionMore`() = runBlocking {
        val api = PixivApi(
            baseUrl = webBase,
            appApiBaseUrl = appBase,
            cookieProvider = { "PHPSESSID=42_secret" },
            oauthTokenProvider = { "oauth_tok" },
            oauthExpiresAtProvider = { Long.MAX_VALUE },
            oauthUserIdProvider = { "42" },
            includeWebR18InRecommendProvider = { true },
        )
        val feed = api.homeFeed()!!
        assertFalse(api.webR18SessionExpired.value)
        assertTrue(webPaths.any { it.startsWith("/ajax/top/illust?mode=r18") })
        assertTrue(webPaths.any { it.startsWith("/ajax/top/manga?mode=r18") })
        assertTrue(feed.recommended.any { it.id == "101" })
        assertTrue(feed.recommended.any { it.id == "901" && it.xRestrict >= 1 })
        assertTrue(feed.recommended.any { it.id == "951" && it.category == SearchCategory.MANGA && it.xRestrict >= 1 })

        val more = api.homeSectionMore(section = 0, category = 1, page = 2)
        assertTrue(webPaths.any { it.startsWith("/ajax/illust/discovery?mode=r18") })
        assertTrue(more.any { it.id == "911" && it.xRestrict >= 1 })

        val curated = RecommendQualityEngine.curateBatch(
            feed.recommended,
            RecommendFilterConfig(RecommendQualityLevel.STANDARD),
        )
        assertTrue(
            "expected R-18 item to stay in slot 2 after quality rerank, got ${curated.map { it.id }}",
            curated.getOrNull(2)?.xRestrict ?: 0 >= 1,
        )
    }

    @Test
    fun `expired web cookie degrades gracefully and flags expiry`() = runBlocking {
        webStatus = 401
        val api = PixivApi(
            baseUrl = webBase,
            appApiBaseUrl = appBase,
            cookieProvider = { "PHPSESSID=42_expired" },
            oauthTokenProvider = { "oauth_tok" },
            oauthExpiresAtProvider = { Long.MAX_VALUE },
            oauthUserIdProvider = { "42" },
            includeWebR18InRecommendProvider = { true },
        )
        val feed = api.homeFeed()!!
        assertTrue(api.webR18SessionExpired.value)
        assertTrue(feed.recommended.any { it.id == "101" })
    }

    @Test
    fun `verifyWebR18Cookie validates 200 ok vs 401 and error payload`() = runBlocking {
        val api = PixivApi(baseUrl = webBase, appApiBaseUrl = appBase)

        webStatus = 200
        webErrorPayload = false
        val ok = api.verifyWebR18Cookie("42_valid")
        assertTrue(ok.valid)
        assertEquals("42", ok.cookieUserId)

        webErrorPayload = true
        val errJson = api.verifyWebR18Cookie("42_bad")
        assertFalse(errJson.valid)

        webStatus = 401
        webErrorPayload = false
        val unauth = api.verifyWebR18Cookie("42_bad")
        assertFalse(unauth.valid)
        assertEquals(401, unauth.httpCode)
    }

    private companion object {
        const val APP_ILLUST_REC = """
        {"illusts":[
          {"id":101,"title":"SFW1","type":"illust","x_restrict":0,"width":800,"height":1000,"page_count":1,
           "total_bookmarks":2500,"total_view":18000,
           "image_urls":{"square_medium":"https://i.pximg.net/101.jpg","medium":"https://i.pximg.net/101.jpg","large":"https://i.pximg.net/101.jpg"},
           "user":{"id":1,"name":"A"},"tags":[]},
          {"id":102,"title":"SFW2","type":"illust","x_restrict":0,"width":800,"height":1000,"page_count":1,
           "total_bookmarks":8000,"total_view":40000,
           "image_urls":{"square_medium":"https://i.pximg.net/102.jpg","medium":"https://i.pximg.net/102.jpg","large":"https://i.pximg.net/102.jpg"},
           "user":{"id":2,"name":"B"},"tags":[]}
        ]}
        """
        const val APP_MANGA_REC = """{"illusts":[]}"""
        const val WEB_TOP_ILLUST_R18 = """
        {"error":false,"body":{
          "thumbnails":{"illust":[
            {"id":"901","title":"R18Illust","illustType":0,"xRestrict":1,
             "url":"https://i.pximg.net/901.jpg","userId":"9","userName":"U","width":800,"height":1000,"pageCount":1,"tags":[]}
          ]},
          "page":{"recommend":{"ids":["901"]}}
        }}
        """
        const val WEB_TOP_MANGA_R18 = """
        {"error":false,"body":{
          "thumbnails":{"illust":[
            {"id":"951","title":"R18Manga","illustType":1,"xRestrict":1,
             "url":"https://i.pximg.net/951.jpg","userId":"9","userName":"U","width":800,"height":1200,"pageCount":6,"tags":[]}
          ]},
          "page":{"recommend":{"ids":["951"]}}
        }}
        """
        const val WEB_DISCOVERY_ILLUST_R18 = """
        {"error":false,"body":{"illusts":[
          {"id":"911","title":"DiscR18","illustType":0,"xRestrict":1,
           "url":"https://i.pximg.net/911.jpg","userId":"9","userName":"U","width":800,"height":1000,"pageCount":1,"tags":[]}
        ]}}
        """
        const val WEB_DISCOVERY_MANGA_R18 = """{"error":false,"body":{"illusts":[]}}"""
        const val WEB_TOP_ILLUST_ALL = """
        {"error":false,"body":{
          "thumbnails":{"illust":[
            {"id":"801","title":"WebAllIllust","illustType":0,"xRestrict":0,
             "url":"https://i.pximg.net/801.jpg","userId":"8","userName":"W","width":800,"height":1000,"pageCount":1,"tags":[]}
          ]},
          "page":{"recommend":{"ids":["801"]}}
        }}
        """
        const val WEB_TOP_MANGA_ALL = """{"error":false,"body":{"thumbnails":{"illust":[]},"page":{"recommend":{"ids":[]}}}}"""
        const val WEB_DISCOVERY_ILLUST_ALL = """
        {"error":false,"body":{"illusts":[
          {"id":"811","title":"DiscWebAll","illustType":0,"xRestrict":0,
           "url":"https://i.pximg.net/811.jpg","userId":"8","userName":"W","width":800,"height":1000,"pageCount":1,"tags":[]}
        ]}}
        """
        const val WEB_DISCOVERY_MANGA_ALL = """{"error":false,"body":{"illusts":[]}}"""
    }
}
