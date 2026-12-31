/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.net

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import moe.huiguang.pixiv.data.model.FanboxCreator
import moe.huiguang.pixiv.data.model.FanboxLinkTarget
import moe.huiguang.pixiv.data.model.FanboxPostBlock
import moe.huiguang.pixiv.data.model.parseFanboxUrl
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class FanboxApiTest {

    private lateinit var server: HttpServer
    private lateinit var serverExecutor: ExecutorService
    private var baseUrl = ""
    private val hits = ConcurrentHashMap<String, AtomicInteger>()
    private val lastCookie = ConcurrentHashMap<String, String>()
    private val lastOrigin = ConcurrentHashMap<String, String>()
    private val lastReferer = ConcurrentHashMap<String, String>()
    private val lastSecFetchDest = ConcurrentHashMap<String, String>()
    private val lastSecFetchMode = ConcurrentHashMap<String, String>()
    private val lastSecFetchSite = ConcurrentHashMap<String, String>()
    private val lastCsrfToken = ConcurrentHashMap<String, String>()
    private val lastRequestBody = ConcurrentHashMap<String, String>()
    private val lastQuery = ConcurrentHashMap<String, String>()
    private var supportingPlanStatus = 200
    private var byUserIdStatus = 200
    private var byUserIdBody = CREATOR_BY_USER_ID_JSON
    private var postInfoStatus = 200
    private var recommendedStatus = 200
    private var recommendedBody = RECOMMENDED_CREATORS_JSON
    private var responseSetCookie: String? = null
    private var metaPlanStatusByCreator = ConcurrentHashMap<String, Int>()
    private var metaPostStatusByCreator = ConcurrentHashMap<String, Int>()
    private var metaPlanBodyByCreator = ConcurrentHashMap<String, String>()
    private var metaPostBodyByCreator = ConcurrentHashMap<String, String>()
    private var metaDelayMs = 0L
    private val metaInFlight = AtomicInteger(0)
    private val metaMaxInFlight = AtomicInteger(0)

    @Before
    fun setUp() {
        hits.clear()
        lastCookie.clear()
        lastOrigin.clear()
        lastReferer.clear()
        lastSecFetchDest.clear()
        lastSecFetchMode.clear()
        lastSecFetchSite.clear()
        lastCsrfToken.clear()
        lastRequestBody.clear()
        lastQuery.clear()
        supportingPlanStatus = 200
        byUserIdStatus = 200
        byUserIdBody = CREATOR_BY_USER_ID_JSON
        postInfoStatus = 200
        recommendedStatus = 200
        recommendedBody = RECOMMENDED_CREATORS_JSON
        responseSetCookie = null
        metaPlanStatusByCreator.clear()
        metaPostStatusByCreator.clear()
        metaPlanBodyByCreator.clear()
        metaPostBodyByCreator.clear()
        metaDelayMs = 0L
        metaInFlight.set(0)
        metaMaxInFlight.set(0)

        serverExecutor = Executors.newFixedThreadPool(8)
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = serverExecutor
        server.createContext("/") { exchange ->
            val path = exchange.requestURI.path
            hits.getOrPut(path) { AtomicInteger() }.incrementAndGet()
            exchange.requestURI.rawQuery?.let { lastQuery[path] = it }
            exchange.requestHeaders.getFirst("Cookie")?.let { lastCookie[path] = it }
            exchange.requestHeaders.getFirst("Origin")?.let { lastOrigin[path] = it }
            exchange.requestHeaders.getFirst("Referer")?.let { lastReferer[path] = it }
            exchange.requestHeaders.getFirst("Sec-Fetch-Dest")?.let { lastSecFetchDest[path] = it }
            exchange.requestHeaders.getFirst("Sec-Fetch-Mode")?.let { lastSecFetchMode[path] = it }
            exchange.requestHeaders.getFirst("Sec-Fetch-Site")?.let { lastSecFetchSite[path] = it }
            exchange.requestHeaders.getFirst("X-CSRF-Token")?.let { lastCsrfToken[path] = it }
            val requestBody = exchange.requestBody.bufferedReader(Charsets.UTF_8).use { it.readText() }
            if (requestBody.isNotEmpty()) lastRequestBody[path] = requestBody

            val (code, body) = route(exchange)
            responseSetCookie?.let { exchange.responseHeaders.add("Set-Cookie", it) }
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
        serverExecutor.shutdownNow()
    }

    private fun extractQueryParam(query: String, key: String): String? =
        query.split('&')
            .firstOrNull { it.startsWith("$key=") }
            ?.substringAfter('=')

    private fun trackMetaConcurrency(block: () -> Pair<Int, String>): Pair<Int, String> {
        if (metaDelayMs <= 0L) return block()
        val current = metaInFlight.incrementAndGet()
        metaMaxInFlight.accumulateAndGet(current, Math::max)
        return try {
            Thread.sleep(metaDelayMs)
            block()
        } finally {
            metaInFlight.decrementAndGet()
        }
    }

    private fun route(exchange: HttpExchange): Pair<Int, String> {
        val path = exchange.requestURI.path
        val query = exchange.requestURI.rawQuery.orEmpty()
        val creatorId = extractQueryParam(query, "creatorId").orEmpty()
        return when (path) {
            "/creator.getByUserId" -> when {
                query.contains("userId=404") -> 404 to """{"error":"not found"}"""
                query.contains("userId=nullbody") -> 200 to """{"body":null}"""
                query.contains("userId=500") -> byUserIdStatus to byUserIdBody
                else -> byUserIdStatus to byUserIdBody
            }
            "/creator.get" -> 200 to CREATOR_JSON
            "/creator.listRecommended" -> recommendedStatus to recommendedBody
            "/plan.listCreator" -> trackMetaConcurrency {
                val code = metaPlanStatusByCreator[creatorId] ?: 200
                val body = metaPlanBodyByCreator[creatorId] ?: PLANS_JSON
                code to body
            }
            "/post.listCreator" -> trackMetaConcurrency {
                val code = metaPostStatusByCreator[creatorId] ?: 200
                val customBody = metaPostBodyByCreator[creatorId]
                val body = when {
                    customBody != null -> customBody
                    query.contains("page=2") -> POSTS_PAGE_2_JSON
                    else -> postsPage1Json(baseUrl)
                }
                code to body
            }
            "/post.listSupporting" -> 200 to POSTS_PAGE_2_JSON
            "/post.listHome" -> 200 to POSTS_ARRAY_BODY_JSON
            "/plan.listSupporting" -> supportingPlanStatus to SUPPORTING_PLANS_JSON
            "/relationship.listFollowing" -> 200 to FOLLOWING_CREATORS_JSON
            "/post.info" -> when {
                postInfoStatus != 200 -> postInfoStatus to """{"error":"forbidden"}"""
                query.contains("postId=101") -> 200 to ARTICLE_POST_JSON
                query.contains("postId=102") -> 200 to IMAGE_POST_JSON
                query.contains("postId=103") -> 200 to FILE_POST_JSON
                query.contains("postId=104") -> 200 to TEXT_POST_JSON
                query.contains("postId=105") -> 200 to RESTRICTED_POST_JSON
                query.contains("postId=2026") -> 200 to WRAPPED_POST_2026_JSON
                else -> 404 to """{"error":"missing"}"""
            }
            "/post.paginateCreator" -> 200 to paginateCreatorJson(baseUrl)
            "/post.getComments" -> 200 to COMMENTS_JSON
            "/creator.search" -> if (query.contains("page=0")) {
                200 to """{"body":{"creators":[{"user":{"userId":"20000002","name":"DemoCreator","iconUrl":"https://downloads.fanbox.cc/icon.png"},"creatorId":"demo_creator","description":"","hasAdultContent":true}],"count":75,"nextPage":1}}"""
            } else {
                200 to RECOMMENDED_CREATORS_JSON
            }
            "/tag.search" -> 200 to TAG_SEARCH_JSON
            "/post.listTagged" -> 200 to POSTS_PAGE_2_JSON
            "/creator.listPixiv" -> 200 to RECOMMENDED_CREATORS_JSON
            "/" -> 200 to """<html><script>window.__INITIAL__={"csrfToken":"csrf_tok_12345"};</script></html>"""
            "/post.likePost" -> 200 to """{"body":null}"""
            "/post.addComment" -> 200 to """{"body":null}"""
            "/post.deleteComment" -> 200 to """{"body":null}"""
            "/post.likeComment" -> 200 to """{"body":null}"""
            "/relationship.follow" -> 200 to """{"body":null}"""
            "/relationship.unfollow" -> 200 to """{"body":null}"""
            "/fx.redirect" -> {
                exchange.responseHeaders.add("Location", "https://evil.example.com/fx.json")
                302 to ""
            }
            "/fx.huge" -> 200 to ("a".repeat(300 * 1024))
            "/cookie.set" -> {
                exchange.responseHeaders.add(
                    "Set-Cookie",
                    "__cf_bm=test_bm_token; Path=/; Domain=127.0.0.1; Max-Age=1800",
                )
                200 to """{"body":{}}"""
            }
            "/cookie.echo" -> 200 to """{"body":{"cookie":"${exchange.requestHeaders.getFirst("Cookie").orEmpty()}"}}"""
            else -> 404 to "{}"
        }
    }

    private fun api(cookie: String? = null) = FanboxApi(
        baseUrl = baseUrl,
        sessionCookieProvider = { cookie },
    )

    // --- parseFanboxUrl ---

    @Test
    fun `parseFanboxUrl handles creator and post URLs across official formats`() {
        assertEquals(
            FanboxLinkTarget.Creator("example_creator"),
            parseFanboxUrl("https://example_creator.fanbox.cc"),
        )
        assertEquals(
            FanboxLinkTarget.Creator("example-1"),
            parseFanboxUrl("http://example-1.fanbox.cc/?ref=pixiv#top"),
        )
        assertEquals(
            FanboxLinkTarget.Post(postId = "1234567", creatorId = "artist"),
            parseFanboxUrl("https://artist.fanbox.cc/posts/1234567?utm_source=pixiv#body"),
        )
        assertEquals(
            FanboxLinkTarget.Creator("artist"),
            parseFanboxUrl("https://www.fanbox.cc/@artist"),
        )
        assertEquals(
            FanboxLinkTarget.Creator("artist"),
            parseFanboxUrl("https://fanbox.cc/@artist/"),
        )
        assertEquals(
            FanboxLinkTarget.Post(postId = "987654", creatorId = "artist"),
            parseFanboxUrl("https://www.fanbox.cc/@artist/posts/987654?foo=bar"),
        )
        assertEquals(
            FanboxLinkTarget.Post(postId = "987654", creatorId = "artist"),
            parseFanboxUrl("https://fanbox.cc/@artist/posts/987654"),
        )
    }

    @Test
    fun `planWebUrl builds direct plan checkout URL and falls back safely`() {
        assertEquals(
            "https://demo_creator.fanbox.cc/plans/100001",
            FanboxApi.planWebUrl("demo_creator", "100001"),
        )
        assertEquals(
            "https://demo_creator.fanbox.cc/plans",
            FanboxApi.planWebUrl("demo_creator", "bad/id"),
        )
        assertEquals(
            "https://www.fanbox.cc/",
            FanboxApi.planWebUrl("bad.host", "100001"),
        )
    }

    @Test
    fun `searchCreatorsPage uses 0-based page parameter and parses nextPage`() = runBlocking {
        val client = api()
        val page = client.searchCreatorsPage("DemoCreator")
        assertTrue(lastQuery["/creator.search"]?.contains("page=0") == true)
        assertEquals(1, page.items.size)
        assertEquals("demo_creator", page.items[0].creatorId)
        assertEquals(1, page.nextPage)
    }

    @Test
    fun `parseFanboxUrl rejects reserved subdomains spoofed hosts and invalid paths`() {
        assertNull(parseFanboxUrl("https://www.fanbox.cc/"))
        assertNull(parseFanboxUrl("https://www.fanbox.cc/manage/creator"))
        assertNull(parseFanboxUrl("https://api.fanbox.cc/posts/123"))
        assertNull(parseFanboxUrl("https://downloads.fanbox.cc/"))
        assertNull(parseFanboxUrl("https://accounts.fanbox.cc/"))
        assertNull(parseFanboxUrl("https://pixiv.fanbox.cc/"))
        assertNull(parseFanboxUrl("https://evil-fanbox.cc/posts/123"))
        assertNull(parseFanboxUrl("https://fanbox.cc.evil.com/posts/123"))
        assertNull(parseFanboxUrl("https://artist.fanbox.cc@evil.com/"))
        assertNull(parseFanboxUrl("https://sub.artist.fanbox.cc/"))
        assertNull(parseFanboxUrl("https://artist.fanbox.cc/posts/notanumber"))
        assertNull(parseFanboxUrl("https://www.fanbox.cc/@bad!id"))
        assertNull(parseFanboxUrl("javascript:alert(1)"))
        assertNull(parseFanboxUrl(""))
        assertNull(parseFanboxUrl("not a url"))
    }

    @Test
    fun `parseFanboxUrl supports creator plans and posts subpages`() {
        assertEquals(
            FanboxLinkTarget.Creator("artist"),
            parseFanboxUrl("https://artist.fanbox.cc/plans"),
        )
        assertEquals(
            FanboxLinkTarget.Creator("artist"),
            parseFanboxUrl("https://artist.fanbox.cc/posts"),
        )
        assertEquals(
            FanboxLinkTarget.Creator("artist"),
            parseFanboxUrl("https://artist.fanbox.cc/plans/123456"),
        )
        assertEquals(
            FanboxLinkTarget.Creator("artist"),
            parseFanboxUrl("https://www.fanbox.cc/@artist/plans"),
        )
        assertEquals(
            FanboxLinkTarget.Creator("artist"),
            parseFanboxUrl("https://www.fanbox.cc/@artist/posts"),
        )
        assertEquals(
            FanboxLinkTarget.Creator("artist"),
            parseFanboxUrl("https://www.fanbox.cc/@artist/plans/123456"),
        )
    }

    @Test
    fun `parseFanboxLinksFromHtml unwraps jump redirects and deduplicates targets`() {
        val html = """
            支援はこちら <a href="https://www.pixiv.net/jump.php?url=https%3A%2F%2Fartist.fanbox.cc%2Fplans">支援プラン</a>
            同じ作者 https://artist.fanbox.cc/
            最新投稿 <a href="https://www.fanbox.cc/@artist/posts/987654">限定差分</a>
            外部 <a href="https://example.com/">ignored</a>
        """.trimIndent()
        val parsed = moe.huiguang.pixiv.data.model.parseFanboxLinksFromHtml(html)
        assertEquals(2, parsed.size)
        assertEquals(FanboxLinkTarget.Creator("artist"), parsed[0].target)
        assertEquals("支援プラン", parsed[0].label)
        assertEquals(FanboxLinkTarget.Post("987654", "artist"), parsed[1].target)
        assertEquals("限定差分", parsed[1].label)
    }

    @Test
    fun `extractFanboxLinksFromProfile scans webpage social links and comment`() {
        val links = moe.huiguang.pixiv.data.model.extractFanboxLinksFromProfile(
            comment = "新作投稿 https://artist.fanbox.cc/posts/555666。",
            webpage = "https://artist.fanbox.cc/",
            socialLinks = listOf("https://www.fanbox.cc/@artist/plans", "https://x.com/artist"),
        )
        assertEquals(2, links.size)
        assertEquals(FanboxLinkTarget.Creator("artist"), links[0].target)
        assertEquals(FanboxLinkTarget.Post("555666", "artist"), links[1].target)
    }

    // --- cookie normalization & host isolation ---

    @Test
    fun `normalizeSessionCookieInput accepts raw and header formats and rejects unsafe input`() {
        assertEquals("123456_abcdef1234", FanboxApi.normalizeSessionCookieInput("123456_abcdef1234"))
        assertEquals(
            "123456_abcdef1234",
            FanboxApi.normalizeSessionCookieInput("FANBOXSESSID=123456_abcdef1234"),
        )
        assertEquals(
            "123456_abcdef1234",
            FanboxApi.normalizeSessionCookieInput("other=1; FANBOXSESSID=123456_abcdef1234; path=/"),
        )
        assertEquals("", FanboxApi.normalizeSessionCookieInput(""))
        assertEquals("", FanboxApi.normalizeSessionCookieInput("   "))
        assertEquals("", FanboxApi.normalizeSessionCookieInput("short"))
        assertEquals("", FanboxApi.normalizeSessionCookieInput("other=1234567890"))
        assertEquals("", FanboxApi.normalizeSessionCookieInput("123456_abc\r\nX-Evil: 1"))
        assertEquals("", FanboxApi.normalizeSessionCookieInput("FANBOXSESSID=123456_abc\nfoo=bar"))
        assertEquals("", FanboxApi.normalizeSessionCookieInput("123456_abc def"))
        assertEquals("", FanboxApi.normalizeSessionCookieInput("123456_abc=def"))
    }

    @Test
    fun `host helpers enforce strict FANBOX isolation`() {
        assertTrue(FanboxApi.isCookieAllowedHost("fanbox.cc"))
        assertTrue(FanboxApi.isCookieAllowedHost("api.fanbox.cc"))
        assertTrue(FanboxApi.isCookieAllowedHost("DOWNLOADS.FANBOX.CC."))
        assertFalse(FanboxApi.isCookieAllowedHost(".fanbox.cc"))
        assertFalse(FanboxApi.isCookieAllowedHost("evil-fanbox.cc"))
        assertFalse(FanboxApi.isCookieAllowedHost("fanbox.cc.evil.com"))
        assertFalse(FanboxApi.isCookieAllowedHost("app-api.pixiv.net"))
        assertFalse(FanboxApi.isCookieAllowedHost("i.pximg.net"))

        assertTrue(FanboxApi.isFanboxMediaHost("downloads.fanbox.cc"))
        assertTrue(FanboxApi.isFanboxMediaHost("artist.fanbox.cc"))
        assertFalse(FanboxApi.isFanboxMediaHost("i.pximg.net"))
        assertFalse(FanboxApi.isFanboxMediaHost("s.pximg.net"))
        assertFalse(FanboxApi.isFanboxMediaHost("pixiv.pximg.net"))

        assertTrue(FanboxApi.isAllowedOutboundHost("api.fanbox.cc", isHttps = true))
        assertTrue(FanboxApi.isAllowedOutboundHost("downloads.fanbox.cc", isHttps = true))
        assertTrue(FanboxApi.isAllowedOutboundHost("pixiv.pximg.net", isHttps = true))
        assertFalse(FanboxApi.isAllowedOutboundHost("api.fanbox.cc", isHttps = false))
        assertFalse(FanboxApi.isAllowedOutboundHost("pixiv.pximg.net", isHttps = false))
        assertFalse(FanboxApi.isAllowedOutboundHost("app-api.pixiv.net", isHttps = true))
        assertFalse(FanboxApi.isAllowedOutboundHost("evil.com", isHttps = true))
    }

    @Test
    fun `DirectNetworkSupport marks FANBOX Cloudflare hosts as ECH targets`() {
        assertTrue(DirectNetworkSupport.isEchTargetHost("api.fanbox.cc"))
        assertTrue(DirectNetworkSupport.isEchTargetHost("www.fanbox.cc"))
        assertTrue(DirectNetworkSupport.isEchTargetHost("fanbox.cc"))
        assertTrue(DirectNetworkSupport.isEchTargetHost("downloads.fanbox.cc"))
        assertTrue(DirectNetworkSupport.isDirectTargetHost("api.fanbox.cc"))
    }

    // --- HTTP API client tests ---

    @Test
    fun `requests send Origin Referer and normalized FANBOXSESSID cookie`() = runBlocking {
        val client = api(cookie = "123456_sessiontoken")
        val creator = client.creator("artist")
        assertEquals("artist", creator.creatorId)
        assertEquals("42", creator.userId)
        assertEquals("Artist Name", creator.name)
        assertEquals("https://downloads.fanbox.cc/icon.png", creator.avatarUrl)
        assertEquals(listOf("https://twitter.com/artist"), creator.profileLinks)
        assertEquals("https://www.fanbox.cc", lastOrigin["/creator.get"])
        assertEquals("https://www.fanbox.cc/", lastReferer["/creator.get"])
        assertEquals("FANBOXSESSID=123456_sessiontoken", lastCookie["/creator.get"])
    }

    @Test
    fun `creatorByUserId caches positive and negative results for 10 minutes`() = runBlocking {
        val client = api()
        var now = 1_000_000L
        client.clockMillis = { now }

        val first = client.creatorByUserId("42")
        val second = client.creatorByUserId("42")
        assertNotNull(first)
        assertEquals(first, second)
        assertEquals(1, hits["/creator.getByUserId"]!!.get())

        // Advance past 10 minutes -> refetches
        now += 10L * 60L * 1000L + 1L
        assertNotNull(client.creatorByUserId("42"))
        assertEquals(2, hits["/creator.getByUserId"]!!.get())

        // 404 negative cache
        assertNull(client.creatorByUserId("404"))
        assertNull(client.creatorByUserId("404"))
        assertEquals(3, hits["/creator.getByUserId"]!!.get())

        // null body negative cache
        assertNull(client.creatorByUserId("nullbody"))
        assertNull(client.creatorByUserId("nullbody"))
        assertEquals(4, hits["/creator.getByUserId"]!!.get())

        // Transient 500 throws and is NOT cached
        byUserIdStatus = 500
        try {
            client.creatorByUserId("500")
            fail("Expected IOException on HTTP 500")
        } catch (_: IOException) {
            // expected
        }
        byUserIdStatus = 200
        assertNotNull(client.creatorByUserId("500"))
        assertEquals(6, hits["/creator.getByUserId"]!!.get())
    }

    @Test
    fun `plans creatorPosts pagination and SSRF nextUrl rejection`() = runBlocking {
        val client = api()
        val plans = client.plans("artist")
        assertEquals(2, plans.size)
        assertEquals(500, plans[0].fee)
        assertEquals("artist", plans[0].creatorId)

        val page1 = client.creatorPosts("artist", limit = 12)
        assertEquals(1, page1.items.size)
        assertEquals("101", page1.items[0].id)
        assertEquals(listOf("art", "sketch"), page1.items[0].tags)
        assertNotNull(page1.nextUrl)

        val page2 = client.creatorPosts("artist", nextUrl = page1.nextUrl)
        assertEquals(1, page2.items.size)
        assertEquals("102", page2.items[0].id)
        assertNull(page2.nextUrl)

        try {
            client.creatorPosts("artist", nextUrl = "https://evil.com/post.listCreator?limit=12")
            fail("Expected IllegalArgumentException for untrusted nextUrl")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun `postDetail parses article image file text and restricted posts`() = runBlocking {
        val client = api()

        val article = client.postDetail("101")
        assertEquals("article", article.summary.type)
        assertFalse(article.summary.isRestricted)
        assertEquals(5, article.blocks.size)
        assertTrue(article.blocks[0] is FanboxPostBlock.Heading)
        assertEquals("Intro Header", (article.blocks[0] as FanboxPostBlock.Heading).text)
        assertTrue(article.blocks[1] is FanboxPostBlock.Paragraph)
        assertTrue(article.blocks[2] is FanboxPostBlock.Image)
        assertTrue(article.blocks[3] is FanboxPostBlock.File)
        assertTrue(article.blocks[4] is FanboxPostBlock.Link)
        assertEquals(1, article.images.size)
        assertEquals(1, article.files.size)

        val imagePost = client.postDetail("102")
        assertEquals(1, imagePost.images.size)
        assertEquals(2, imagePost.blocks.size)
        assertTrue(imagePost.blocks[0] is FanboxPostBlock.Paragraph)
        assertTrue(imagePost.blocks[1] is FanboxPostBlock.Image)

        val filePost = client.postDetail("103")
        assertEquals(1, filePost.files.size)
        assertEquals(2048L, filePost.files[0].size)
        assertEquals(2, filePost.blocks.size)
        assertTrue(filePost.blocks[1] is FanboxPostBlock.File)

        val textPost = client.postDetail("104")
        assertEquals(1, textPost.blocks.size)
        assertEquals("Plain text body", (textPost.blocks[0] as FanboxPostBlock.Paragraph).text)

        val restricted = client.postDetail("105")
        assertTrue(restricted.summary.isRestricted)
        assertTrue(restricted.blocks.isEmpty())
        assertTrue(restricted.images.isEmpty())
        assertTrue(restricted.files.isEmpty())
    }

    @Test
    fun `supporting and following endpoints parse posts and deduplicated creators`() = runBlocking {
        val client = api(cookie = "123456_sessiontoken")

        val supportingPosts = client.supportingPosts()
        assertEquals(1, supportingPosts.items.size)

        val followingPosts = client.followingPosts()
        assertEquals(1, hits["/post.listHome"]?.get())
        assertEquals(1, followingPosts.items.size)
        assertEquals("104", followingPosts.items[0].id)

        val supportingCreators = client.supportingCreators()
        assertEquals(2, supportingCreators.size)
        assertTrue(supportingCreators.all { it.isSupported })

        val followingCreators = client.followingCreators()
        assertEquals(1, followingCreators.size)
        assertTrue(followingCreators[0].isFollowed)
    }

    @Test
    fun `verifySessionCookie validates candidate cookie without mutating provider`() = runBlocking {
        val client = api(cookie = null)

        val invalid = client.verifySessionCookie("bad")
        assertFalse(invalid.valid)
        assertEquals(-1, invalid.httpCode)

        supportingPlanStatus = 200
        val ok = client.verifySessionCookie("FANBOXSESSID=987654_validtoken")
        assertTrue(ok.valid)
        assertEquals(200, ok.httpCode)
        assertEquals("FANBOXSESSID=987654_validtoken", lastCookie["/plan.listSupporting"])

        supportingPlanStatus = 401
        val unauth = client.verifySessionCookie("987654_expiredtoken")
        assertFalse(unauth.valid)
        assertEquals(401, unauth.httpCode)

        supportingPlanStatus = 403
        val forbidden = client.verifySessionCookie("987654_forbidden")
        assertFalse(forbidden.valid)
        assertEquals(403, forbidden.httpCode)

        // When Cloudflare/extra cookies are forwarded, 403 on plan.listSupporting falls back to post.listHome.
        val recovered = client.verifySessionCookie(
            rawCookie = "987654_validwithcf",
            extraCookieHeader = "__cf_bm=test_bm; FANBOXSESSID=should_be_ignored",
        )
        assertTrue(recovered.valid)
        assertEquals(200, recovered.httpCode)
        val sentHomeCookie = lastCookie["/post.listHome"].orEmpty()
        assertTrue(sentHomeCookie.contains("__cf_bm=test_bm"))
        assertTrue(sentHomeCookie.contains("FANBOXSESSID=987654_validwithcf"))
        assertFalse(sentHomeCookie.contains("should_be_ignored"))
    }

    @Test
    fun `recommendedCreators parses dedups respects guest headers caches by auth scope and throws on 401 403`() =
        runBlocking {
            var nowMs = 1_000L
            var activeCookie: String? = null
            val client = FanboxApi(
                baseUrl = baseUrl,
                sessionCookieProvider = { activeCookie },
            ).also { it.clockMillis = { nowMs } }

            // Guest call parses body.creators, deduplicates, omits Cookie, keeps Origin/Referer.
            val guestList = client.recommendedCreators(limit = 12)
            assertEquals(2, guestList.size)
            assertEquals("rec_one", guestList[0].creatorId)
            assertFalse(guestList[0].hasAdultContent)
            assertEquals("rec_two", guestList[1].creatorId)
            assertTrue(guestList[1].hasAdultContent)
            assertEquals("limit=12", lastQuery["/creator.listRecommended"])
            assertNull(lastCookie["/creator.listRecommended"])
            assertEquals(FanboxApi.ORIGIN, lastOrigin["/creator.listRecommended"])
            assertEquals(FanboxApi.REFERER, lastReferer["/creator.listRecommended"])
            assertEquals(1, hits["/creator.listRecommended"]?.get())

            // Cache hit within 10 minutes.
            nowMs += 9L * 60L * 1000L
            assertEquals(2, client.recommendedCreators(limit = 12).size)
            assertEquals(1, hits["/creator.listRecommended"]?.get())

            // Switching to authenticated scope misses guest cache and sends Cookie.
            activeCookie = "123456_authsession"
            val authList = client.recommendedCreators(limit = 12)
            assertEquals(2, authList.size)
            assertEquals("FANBOXSESSID=123456_authsession", lastCookie["/creator.listRecommended"])
            assertEquals(2, hits["/creator.listRecommended"]?.get())

            // Auth cache expires after 10 minutes.
            nowMs += 10L * 60L * 1000L + 1L
            client.recommendedCreators(limit = 12)
            assertEquals(3, hits["/creator.listRecommended"]?.get())

            // clearCaches forces reload.
            client.clearCaches()
            client.recommendedCreators(limit = 12)
            assertEquals(4, hits["/creator.listRecommended"]?.get())

            // 401 and 403 throw FanboxHttpException and are not cached.
            client.clearCaches()
            recommendedStatus = 401
            try {
                client.recommendedCreators()
                fail("Expected FanboxHttpException for HTTP 401")
            } catch (e: FanboxHttpException) {
                assertEquals(401, e.httpCode)
            }
            recommendedStatus = 403
            try {
                client.recommendedCreators()
                fail("Expected FanboxHttpException for HTTP 403")
            } catch (e: FanboxHttpException) {
                assertEquals(403, e.httpCode)
            }
            recommendedStatus = 200
            assertEquals(2, client.recommendedCreators().size)
            assertEquals(7, hits["/creator.listRecommended"]?.get())
        }

    @Test
    fun `creatorCardMeta extracts min fee free preview fallback cover handles partial failure and caches`() =
        runBlocking {
            var nowMs = 10_000L
            val client = api().also { it.clockMillis = { nowMs } }

            // 1) No cover -> skips text post & blank cover, falls back to latest non-text cover; ignores <=0 plan fee.
            metaPlanBodyByCreator["no_cover"] = """
                {
                  "body": [
                    {"id": "p0", "title": "Free", "fee": 0, "creatorId": "no_cover"},
                    {"id": "p1", "title": "Neg", "fee": -100, "creatorId": "no_cover"},
                    {"id": "p2", "title": "Tier1", "fee": 300, "creatorId": "no_cover"},
                    {"id": "p3", "title": "Tier2", "fee": 1000, "creatorId": "no_cover"}
                  ]
                }
            """.trimIndent()
            metaPostBodyByCreator["no_cover"] = """
                {
                  "body": {
                    "items": [
                      {
                        "id": "1",
                        "title": "Text Note",
                        "feeRequired": 0,
                        "type": "text",
                        "coverImageUrl": "https://downloads.fanbox.cc/text_cover.jpg",
                        "creatorId": "no_cover",
                        "isRestricted": true
                      },
                      {
                        "id": "2",
                        "title": "No Cover Image",
                        "feeRequired": 500,
                        "type": "image",
                        "coverImageUrl": null,
                        "creatorId": "no_cover",
                        "isRestricted": true
                      },
                      {
                        "id": "3",
                        "title": "Public Art",
                        "feeRequired": 0,
                        "type": "image",
                        "cover": {"url": "https://downloads.fanbox.cc/fallback_art.jpg"},
                        "creatorId": "no_cover",
                        "isRestricted": false
                      }
                    ]
                  }
                }
            """.trimIndent()
            val noCoverCreator = FanboxCreator(
                creatorId = "no_cover",
                userId = "10",
                name = "No Cover",
                avatarUrl = "",
                coverUrl = "",
                description = "",
            )
            val meta1 = client.creatorCardMeta(noCoverCreator)
            assertEquals(300, meta1.minPlanFee)
            assertTrue(meta1.hasFreePreview)
            assertEquals("https://downloads.fanbox.cc/fallback_art.jpg", meta1.fallbackCoverUrl)

            // Cache hit within 10 minutes.
            val planHitsAfterFirst = hits["/plan.listCreator"]?.get() ?: 0
            nowMs += 5L * 60L * 1000L
            assertEquals(meta1, client.creatorCardMeta(noCoverCreator))
            assertEquals(planHitsAfterFirst, hits["/plan.listCreator"]?.get() ?: 0)

            // After clearCaches + reload with existing cover, fallbackCoverUrl stays blank.
            client.clearCaches()
            val withCoverCreator = noCoverCreator.copy(coverUrl = "https://downloads.fanbox.cc/existing.jpg")
            val metaWithCover = client.creatorCardMeta(withCoverCreator)
            assertEquals("", metaWithCover.fallbackCoverUrl)
            assertEquals(300, metaWithCover.minPlanFee)
            assertTrue(metaWithCover.hasFreePreview)

            // 2) feeRequired == 0 && isRestricted == true is NOT a free preview.
            metaPlanBodyByCreator["restricted_zero"] = """{"body": []}"""
            metaPostBodyByCreator["restricted_zero"] = """
                {
                  "body": {
                    "items": [
                      {
                        "id": "10",
                        "title": "Locked",
                        "feeRequired": 0,
                        "type": "article",
                        "creatorId": "restricted_zero",
                        "isRestricted": true
                      }
                    ]
                  }
                }
            """.trimIndent()
            val restrictedMeta = client.creatorCardMeta(
                noCoverCreator.copy(creatorId = "restricted_zero"),
            )
            assertNull(restrictedMeta.minPlanFee)
            assertFalse(restrictedMeta.hasFreePreview)

            // 3) Partial failure caches; dual failure does NOT cache.
            metaPlanStatusByCreator["partial_fail"] = 500
            metaPostBodyByCreator["partial_fail"] = metaPostBodyByCreator["restricted_zero"]!!
            val partialCreator = noCoverCreator.copy(creatorId = "partial_fail")
            val partialMeta = client.creatorCardMeta(partialCreator)
            assertNull(partialMeta.minPlanFee)
            val hitsBeforePartialCacheCheck = hits["/plan.listCreator"]?.get() ?: 0
            client.creatorCardMeta(partialCreator)
            assertEquals(hitsBeforePartialCacheCheck, hits["/plan.listCreator"]?.get() ?: 0)

            metaPlanStatusByCreator["both_fail"] = 500
            metaPostStatusByCreator["both_fail"] = 500
            val bothFailCreator = noCoverCreator.copy(creatorId = "both_fail")
            client.creatorCardMeta(bothFailCreator)
            val hitsAfterBothFail1 = hits["/plan.listCreator"]?.get() ?: 0
            client.creatorCardMeta(bothFailCreator)
            assertEquals(hitsAfterBothFail1 + 1, hits["/plan.listCreator"]?.get() ?: 0)
        }

    @Test
    fun `creatorCardMeta throttles concurrency to at most 3 permits`() = runBlocking {
        metaDelayMs = 80L
        val client = api()
        val creators = (1..8).map { i ->
            FanboxCreator(
                creatorId = "conc_$i",
                userId = i.toString(),
                name = "Creator $i",
                avatarUrl = "",
                coverUrl = "https://downloads.fanbox.cc/c_$i.jpg",
                description = "",
            )
        }
        val results = creators.map { creator ->
            async { client.creatorCardMeta(creator) }
        }.awaitAll()

        assertEquals(8, results.size)
        assertTrue(
            "Expected Semaphore(2) to cap in-flight HTTP calls <= 2, was ${metaMaxInFlight.get()}",
            metaMaxInFlight.get() in 1..2,
        )
        assertTrue(
            "Expected concurrent execution >= 2 in-flight calls, was ${metaMaxInFlight.get()}",
            metaMaxInFlight.get() >= 2,
        )
    }

    @Test
    fun `postDetail unwraps 2026 body post schema with adjacent posts and imageForShare`() = runBlocking {
        val client = api()
        val detail = client.postDetail("2026")
        assertEquals("2026", detail.summary.id)
        assertEquals("Wrapped 2026 Post", detail.summary.title)
        assertEquals("https://downloads.fanbox.cc/share_cover.jpg", detail.summary.coverUrl)
        assertEquals("article", detail.summary.type)
        assertFalse(detail.summary.isRestricted)
        assertEquals(2, detail.blocks.size)
        assertTrue(detail.blocks[0] is FanboxPostBlock.Heading)
        assertEquals("Section Title", (detail.blocks[0] as FanboxPostBlock.Heading).text)
        assertTrue(detail.blocks[1] is FanboxPostBlock.Paragraph)
        assertEquals("2025", detail.prevPost?.id)
        assertEquals("Previous Post", detail.prevPost?.title)
        assertEquals("2027", detail.nextPost?.id)
        assertEquals("Next Post", detail.nextPost?.title)
    }

    @Test
    fun `creatorPosts parses 2026 body posts array and paginates via post paginateCreator`() = runBlocking {
        val client = api()
        metaPostBodyByCreator["paginated_2026"] = """
            {
              "body": {
                "posts": [
                  {
                    "id": "500",
                    "title": "Latest 2026 Post",
                    "feeRequired": 0,
                    "publishedDatetime": "2026-12-01T00:00:00+09:00",
                    "type": "article",
                    "creatorId": "paginated_2026",
                    "isRestricted": false
                  }
                ]
              }
            }
        """.trimIndent()
        val page1 = client.creatorPosts("paginated_2026", limit = 10)
        assertEquals(1, page1.items.size)
        assertEquals("500", page1.items[0].id)
        assertEquals(
            "$baseUrl/post.listCreator?creatorId=paginated_2026&firstId=490&limit=10",
            page1.nextUrl,
        )
        assertEquals(1, hits["/post.paginateCreator"]?.get())
    }

    @Test
    fun `plans parses 2026 body plans wrapper`() = runBlocking {
        val client = api()
        metaPlanBodyByCreator["plans_2026"] = """
            {
              "body": {
                "plans": [
                  {
                    "id": "p2026",
                    "title": "Supporter",
                    "fee": 500,
                    "description": "Monthly",
                    "creatorId": "plans_2026"
                  }
                ]
              }
            }
        """.trimIndent()
        val plans = client.plans("plans_2026")
        assertEquals(1, plans.size)
        assertEquals("p2026", plans[0].id)
        assertEquals(500, plans[0].fee)
    }

    @Test
    fun `cookieJar preserves cf_bm alongside authoritative FANBOXSESSID and clears on clearCaches`() = runBlocking {
        var activeCookie: String? = "123456_boundtoken"
        val client = FanboxApi(
            baseUrl = baseUrl,
            sessionCookieProvider = { activeCookie },
        )
        val setReq = okhttp3.Request.Builder().url("$baseUrl/cookie.set").get().build()
        client.client.newCall(setReq).execute().close()

        client.client.newCall(okhttp3.Request.Builder().url("$baseUrl/cookie.echo").get().build()).execute().use { resp ->
            assertEquals(200, resp.code)
            val echoed = resp.body.string()
            assertTrue("Expected __cf_bm persisted, got: $echoed", echoed.contains("__cf_bm=test_bm_token"))
            assertTrue("Expected FANBOXSESSID merged, got: $echoed", echoed.contains("FANBOXSESSID=123456_boundtoken"))
        }

        // Clearing caches drops transient Cloudflare cookies cleanly.
        activeCookie = null
        client.clearCaches()
        client.client.newCall(okhttp3.Request.Builder().url("$baseUrl/cookie.echo").get().build()).execute().use { resp ->
            assertEquals(200, resp.code)
            val echoed = resp.body.string()
            assertFalse("Expected __cf_bm cleared, got: $echoed", echoed.contains("__cf_bm="))
            assertFalse("Expected FANBOXSESSID absent, got: $echoed", echoed.contains("FANBOXSESSID="))
        }
    }

    @Test
    fun `postDetail falls back to postInfoWebFallback on HTTP 403 and sends CORS headers`() = runBlocking {
        val client = api()
        var fallbackCalls = 0
        var fallbackPostId = ""
        client.postInfoWebFallback = { postId ->
            fallbackCalls++
            fallbackPostId = postId
            ARTICLE_POST_JSON
        }

        postInfoStatus = 403
        val detail = client.postDetail("101")
        assertEquals(1, fallbackCalls)
        assertEquals("101", fallbackPostId)
        assertEquals("101", detail.summary.id)
        assertEquals("article", detail.summary.type)
        assertEquals(5, detail.blocks.size)
        assertEquals("empty", lastSecFetchDest["/post.info"])
        assertEquals("cors", lastSecFetchMode["/post.info"])
        assertEquals("same-site", lastSecFetchSite["/post.info"])
    }

    @Test
    fun `postDetail throws FanboxHttpException 403 when fallback returns null or is absent`() = runBlocking {
        postInfoStatus = 403
        val noFallbackClient = api()
        try {
            noFallbackClient.postDetail("101")
            fail("Expected FanboxHttpException(403) without fallback")
        } catch (e: FanboxHttpException) {
            assertEquals(403, e.httpCode)
        }

        val nullFallbackClient = api().also {
            it.postInfoWebFallback = { null }
        }
        try {
            nullFallbackClient.postDetail("101")
            fail("Expected FanboxHttpException(403) when fallback returns null")
        } catch (e: FanboxHttpException) {
            assertEquals(403, e.httpCode)
        }
    }

    @Test
    fun `recentPostsForPixivUsers resolves creators excludes duplicates caches and tolerates failures`() =
        runBlocking {
            val client = api()
            metaPostBodyByCreator["artist"] = postsPage1Json(baseUrl)
            val first = client.recentPostsForPixivUsers(
                userIds = listOf("42", "404", "999", "42"),
                excludeUserIds = setOf("999"),
                maxUsers = 12,
                postsPerCreator = 3,
            )
            assertEquals(1, first.size)
            assertEquals("101", first[0].id)

            val hitsBeforeCache = hits["/post.listCreator"]?.get() ?: 0
            val second = client.recentPostsForPixivUsers(
                userIds = listOf("42"),
                excludeUserIds = emptySet(),
                maxUsers = 12,
                postsPerCreator = 3,
            )
            assertEquals(1, second.size)
            assertEquals(hitsBeforeCache, hits["/post.listCreator"]?.get() ?: 0)
        }

    @Test
    fun `postComments searchCreators searchTags taggedPosts pixivCreators parse schemas`() = runBlocking {
        val client = api(cookie = "123456_sessiontoken")

        val comments = client.postComments("101", limit = 10)
        assertEquals("LOGIN_REQUIRED", comments.viewMode)
        assertEquals(1, comments.items.size)
        assertEquals("c1", comments.items[0].id)
        assertEquals("Nice art!", comments.items[0].body)
        assertEquals(1, comments.items[0].replies.size)
        assertEquals("Thanks!", comments.items[0].replies[0].body)

        val creators = client.searchCreators("rec", page = 1)
        assertEquals(2, creators.size)
        assertEquals("rec_one", creators[0].creatorId)

        val tags = client.searchTags("wip")
        assertEquals(2, tags.size)
        assertEquals("WIP", tags[0].value)
        assertEquals(3066, tags[0].count)

        val tagged = client.taggedPosts("WIP", limit = 5)
        assertEquals(1, tagged.items.size)

        val pixivCreators = client.pixivCreators()
        assertEquals(2, pixivCreators.size)
        // Cached
        client.pixivCreators()
        assertEquals(1, hits["/creator.listPixiv"]?.get())
    }

    @Test
    fun `likePost and followCreator send CSRF token only with internal marker`() = runBlocking {
        val client = api(cookie = "123456_sessiontoken")

        client.likePost("101")
        assertEquals("csrf_tok_12345", lastCsrfToken["/post.likePost"])
        assertTrue(lastRequestBody["/post.likePost"].orEmpty().contains("\"postId\":\"101\""))

        client.followCreator("42", follow = true)
        assertEquals("csrf_tok_12345", lastCsrfToken["/relationship.follow"])
        assertTrue(lastRequestBody["/relationship.follow"].orEmpty().contains("\"creatorUserId\":\"42\""))

        client.followCreator("42", follow = false)
        assertEquals("csrf_tok_12345", lastCsrfToken["/relationship.unfollow"])
    }

    @Test
    fun `addComment deleteComment and likeComment send CSRF token and exact payloads`() = runBlocking {
        val client = api(cookie = "123456_sessiontoken")

        client.addComment(postId = "101", body = "  Hello FANBOX!  ")
        assertEquals("csrf_tok_12345", lastCsrfToken["/post.addComment"])
        val topPayload = lastRequestBody["/post.addComment"].orEmpty()
        assertTrue(topPayload.contains("\"postId\":\"101\""))
        assertTrue(topPayload.contains("\"body\":\"Hello FANBOX!\""))
        assertTrue(topPayload.contains("\"parentCommentId\":\"0\""))
        assertTrue(topPayload.contains("\"rootCommentId\":\"0\""))

        client.addComment(postId = "101", body = "Nice reply", parentCommentId = "222", rootCommentId = "111")
        val replyPayload = lastRequestBody["/post.addComment"].orEmpty()
        assertTrue(replyPayload.contains("\"parentCommentId\":\"222\""))
        assertTrue(replyPayload.contains("\"rootCommentId\":\"111\""))

        client.deleteComment("222")
        assertEquals("csrf_tok_12345", lastCsrfToken["/post.deleteComment"])
        assertTrue(lastRequestBody["/post.deleteComment"].orEmpty().contains("\"commentId\":\"222\""))

        client.likeComment("333")
        assertEquals("csrf_tok_12345", lastCsrfToken["/post.likeComment"])
        assertTrue(lastRequestBody["/post.likeComment"].orEmpty().contains("\"commentId\":\"333\""))
    }

    @Test
    fun `FanboxExchangeRateClient parses open-er-api and frankfurter and formats amounts`() {
        val fx = FanboxExchangeRateClient()
        val erRates = fx.parseOpenErApi(
            """{"result":"success","time_last_update_unix":1766966400,"rates":{"CNY":0.048,"HKD":0.052,"TWD":0.21,"USD":0.0067,"EUR":0.0061}}""",
            nowMs = 1_000L,
        )
        assertEquals(0.048, erRates.rateFor(moe.huiguang.pixiv.data.model.FanboxCurrency.CNY)!!, 0.0001)
        assertEquals("≈ ¥24.00", FanboxExchangeRateClient.formatConvertedAmount(500, moe.huiguang.pixiv.data.model.FanboxCurrency.CNY, erRates))
        assertEquals("≈ NT$105", FanboxExchangeRateClient.formatConvertedAmount(500, moe.huiguang.pixiv.data.model.FanboxCurrency.TWD, erRates))

        val encoded = FanboxExchangeRateClient.encodeRatesJson(erRates)
        val decoded = FanboxExchangeRateClient.decodeRatesJson(encoded, erRates.dateLabel, erRates.fetchedAtMs, erRates.source)
        assertNotNull(decoded)
        assertEquals(0.052, decoded!!.rateFor(moe.huiguang.pixiv.data.model.FanboxCurrency.HKD)!!, 0.0001)

        val fbRates = fx.parseFrankfurter(
            """{"amount":1.0,"base":"JPY","date":"2026-12-28","rates":{"CNY":0.047,"HKD":0.051}}""",
            nowMs = 2_000L,
        )
        assertEquals("2026-12-28", fbRates.dateLabel)
        assertNull(fbRates.rateFor(moe.huiguang.pixiv.data.model.FanboxCurrency.TWD))
    }

    @Test
    fun `FanboxExchangeRateClient rejects disallowed host redirects and oversized responses`() = runBlocking {
        val disallowed = FanboxExchangeRateClient(
            primaryUrl = "https://evil.example.com/v6/latest/JPY",
            fallbackUrl = "http://open.er-api.com/v6/latest/JPY",
        )
        try {
            disallowed.fetchLatestJpyRates()
            fail("Expected disallowed FX host/scheme to fail")
        } catch (_: IOException) {
            // expected
        }

        val redirectAndHuge = FanboxExchangeRateClient(
            primaryUrl = "$baseUrl/fx.redirect",
            fallbackUrl = "$baseUrl/fx.huge",
        )
        try {
            redirectAndHuge.fetchLatestJpyRates()
            fail("Expected redirect and oversized FX responses to fail")
        } catch (e: IOException) {
            assertTrue(e.message.orEmpty().contains("302"))
            assertTrue(e.message.orEmpty().contains("exceeded max allowed size"))
        }
    }

    @Test
    fun `verifySessionCookie preserves candidate session even when cookieJar and provider are populated`() =
        runBlocking {
            val client = api(cookie = "111111_oldprovider")
            // Populate fanboxCookieJar with a non-session Cloudflare cookie from prior browsing.
            responseSetCookie = "__cf_bm=jar_cf_token; Path=/"
            supportingPlanStatus = 200
            client.recommendedCreators()
            responseSetCookie = null

            val ok = client.verifySessionCookie(
                rawCookie = "222222_newcandidate",
                extraCookieHeader = "__cf_bm=webview_cf_token; cf_clearance=live_clear; FANBOXSESSID=333333_ignored",
            )
            assertTrue(ok.valid)
            val sent = lastCookie["/plan.listSupporting"].orEmpty()
            assertTrue("Expected candidate session in $sent", sent.contains("FANBOXSESSID=222222_newcandidate"))
            assertFalse("Must not send old provider session in $sent", sent.contains("111111_oldprovider"))
            assertFalse("Must ignore FANBOXSESSID inside extraCookieHeader in $sent", sent.contains("333333_ignored"))
            assertTrue("Expected WebView __cf_bm to override jar cookie in $sent", sent.contains("__cf_bm=webview_cf_token"))
            assertTrue("Expected cf_clearance in $sent", sent.contains("cf_clearance=live_clear"))
            assertFalse("Expected jar cookie to be overridden in $sent", sent.contains("jar_cf_token"))

            // Also verify when extraCookieHeader is null, candidate still survives BridgeInterceptor jar header.
            val okNoExtra = client.verifySessionCookie(rawCookie = "444444_candidateonly")
            assertTrue(okNoExtra.valid)
            val sentNoExtra = lastCookie["/plan.listSupporting"].orEmpty()
            assertTrue("Expected candidate session in $sentNoExtra", sentNoExtra.contains("FANBOXSESSID=444444_candidateonly"))
            assertTrue("Expected jar __cf_bm retained in $sentNoExtra", sentNoExtra.contains("__cf_bm=jar_cf_token"))
            assertFalse("Must not send old provider session in $sentNoExtra", sentNoExtra.contains("111111_oldprovider"))
        }

    @Test
    fun `extractSelfUser parses authenticated user and ignores guest null userId`() {
        val guestHtml = """{"user":{"userId":null,"name":"","iconUrl":null,"creatorId":null}}"""
        assertNull(FanboxApi.extractSelfUser(guestHtml))

        val authHtml = """<script>var d={"csrfToken":"tok","user":{"userId":"10000001","name":"TestUser","lang":"zh","iconUrl":"https:\/\/pixiv.pximg.net\/icon.png","creatorId":"test_user"}};</script>"""
        val user = FanboxApi.extractSelfUser(authHtml)
        assertNotNull(user)
        assertEquals("10000001", user!!.userId)
        assertEquals("TestUser", user.name)
        assertEquals("https://pixiv.pximg.net/icon.png", user.avatarUrl)
        assertEquals("test_user", user.creatorId)

        val singleQuotedMeta =
            """<meta id="metadata" name="metadata" content='{"csrfToken":"tok_single","context":{"user":{"userId":"12345","name":"Tester","nested":{"a":1},"iconUrl":"https:\/\/pixiv.pximg.net\/s.png","creatorId":"tester_s"}}}'>"""
        assertEquals("tok_single", FanboxApi.extractCsrfToken(singleQuotedMeta))
        val singleUser = FanboxApi.extractSelfUser(singleQuotedMeta)
        assertNotNull(singleUser)
        assertEquals("12345", singleUser!!.userId)
        assertEquals("Tester", singleUser.name)
        assertEquals("https://pixiv.pximg.net/s.png", singleUser.avatarUrl)
        assertEquals("tester_s", singleUser.creatorId)

        val escapedMeta =
            """<meta name="metadata" content="{&quot;csrfToken&quot;:&quot;tok_esc&quot;,&quot;context&quot;:{&quot;user&quot;:{&quot;userId&quot;:&quot;12345&quot;,&quot;name&quot;:&quot;TesterEsc&quot;}}}">"""
        assertEquals("tok_esc", FanboxApi.extractCsrfToken(escapedMeta))
        val escapedUser = FanboxApi.extractSelfUser(escapedMeta)
        assertNotNull(escapedUser)
        assertEquals("12345", escapedUser!!.userId)
        assertEquals("TesterEsc", escapedUser.name)

        val guestMeta =
            """<meta id="metadata" name="metadata" content='{"context":{"user":{"userId":null,"name":""}}}'>"""
        assertNull(FanboxApi.extractSelfUser(guestMeta))
    }

    @Test
    fun `recentPostsForCreators fetches directly without calling creator getByUserId`() = runBlocking {
        val client = api()
        metaPostBodyByCreator["direct_a"] = postsPage1Json(baseUrl)
        val before = hits["/creator.getByUserId"]?.get() ?: 0
        val posts = client.recentPostsForCreators(listOf("direct_a", "bad!id", "direct_a"), postsPerCreator = 3)
        assertEquals(1, posts.size)
        assertEquals("101", posts[0].id)
        assertEquals(before, hits["/creator.getByUserId"]?.get() ?: 0)
    }

    companion object {
        private const val COMMENTS_JSON = """
            {
              "body": {
                "viewMode": "LOGIN_REQUIRED",
                "commentList": {
                  "items": [
                    {
                      "id": "c1",
                      "parentCommentId": "0",
                      "rootCommentId": "0",
                      "body": "Nice art!",
                      "createdDatetime": "2026-12-01T10:00:00+09:00",
                      "likeCount": 4,
                      "isLiked": false,
                      "isOwn": false,
                      "user": {"userId": "99", "name": "Fan", "iconUrl": "https://downloads.fanbox.cc/fan.png"},
                      "replies": [
                        {
                          "id": "c2",
                          "parentCommentId": "c1",
                          "rootCommentId": "c1",
                          "body": "Thanks!",
                          "createdDatetime": "2026-12-01T11:00:00+09:00",
                          "likeCount": 1,
                          "isLiked": true,
                          "isOwn": false,
                          "user": {"userId": "42", "name": "Artist", "iconUrl": "https://downloads.fanbox.cc/a.png"},
                          "replies": []
                        }
                      ]
                    }
                  ],
                  "nextUrl": null
                }
              }
            }
        """

        private const val TAG_SEARCH_JSON = """
            {
              "body": [
                {"value": "WIP", "count": 3066},
                {"value": "illustration", "count": 1200}
              ]
            }
        """
        private fun paginateCreatorJson(baseUrl: String) = """
            {
              "body": {
                "pageUrls": [
                  "$baseUrl/post.listCreator?creatorId=paginated_2026&firstId=500&limit=10",
                  "$baseUrl/post.listCreator?creatorId=paginated_2026&firstId=490&limit=10",
                  "$baseUrl/post.listCreator?creatorId=paginated_2026&firstId=480&limit=10"
                ]
              }
            }
        """

        private const val WRAPPED_POST_2026_JSON = """
            {
              "body": {
                "post": {
                  "id": "2026",
                  "title": "Wrapped 2026 Post",
                  "feeRequired": 0,
                  "publishedDatetime": "2026-12-03T20:06:05+09:00",
                  "type": "article",
                  "creatorId": "artist",
                  "isRestricted": false,
                  "coverImageUrl": null,
                  "imageForShare": "https://downloads.fanbox.cc/share_cover.jpg",
                  "prevPost": {"id": "2025", "title": "Previous Post", "publishedDatetime": "2026-11-01T00:00:00+09:00"},
                  "nextPost": {"id": "2027", "title": "Next Post", "publishedDatetime": "2026-12-10T00:00:00+09:00"},
                  "body": {
                    "blocks": [
                      {"type": "header", "text": "Section Title"},
                      {"type": "p", "text": "Paragraph body"}
                    ]
                  }
                }
              }
            }
        """

        private const val RECOMMENDED_CREATORS_JSON = """
            {
              "body": {
                "creators": [
                  {
                    "creatorId": "rec_one",
                    "user": {"userId": "101", "name": "Rec One", "iconUrl": "https://downloads.fanbox.cc/r1.png"},
                    "coverImageUrl": "https://downloads.fanbox.cc/r1_cover.jpg",
                    "hasAdultContent": false
                  },
                  {
                    "creatorId": "rec_one",
                    "user": {"userId": "101", "name": "Rec One Dup", "iconUrl": "https://downloads.fanbox.cc/r1.png"},
                    "hasAdultContent": false
                  },
                  {
                    "creatorId": "rec_two",
                    "user": {"userId": "102", "name": "Rec Two", "iconUrl": "https://downloads.fanbox.cc/r2.png"},
                    "coverImageUrl": null,
                    "hasAdultContent": true
                  }
                ]
              }
            }
        """

        private const val CREATOR_JSON = """
            {
              "body": {
                "creatorId": "artist",
                "user": {
                  "userId": "42",
                  "name": "Artist Name",
                  "iconUrl": "https://downloads.fanbox.cc/icon.png"
                },
                "coverImageUrl": "https://downloads.fanbox.cc/cover.jpg",
                "description": "Hello FANBOX",
                "isFollowed": true,
                "isSupported": false,
                "hasAdultContent": false,
                "profileLinks": ["https://twitter.com/artist", null]
              }
            }
        """

        private const val CREATOR_BY_USER_ID_JSON = CREATOR_JSON

        private const val PLANS_JSON = """
            {
              "body": [
                {
                  "id": "p1",
                  "title": "Coffee",
                  "fee": 500,
                  "description": "Support monthly",
                  "coverImageUrl": "https://downloads.fanbox.cc/p1.jpg",
                  "creatorId": "artist"
                },
                {
                  "id": "p2",
                  "title": "Tea",
                  "fee": 1000,
                  "description": "Full archive",
                  "coverImageUrl": null,
                  "creatorId": "artist"
                }
              ]
            }
        """

        private fun postsPage1Json(baseUrl: String) = """
            {
              "body": {
                "items": [
                  {
                    "id": "101",
                    "title": "First Post",
                    "feeRequired": 0,
                    "publishedDatetime": "2026-01-01T00:00:00+09:00",
                    "updatedDatetime": "2026-01-02T00:00:00+09:00",
                    "type": "article",
                    "excerpt": "Preview text",
                    "cover": {"url": "https://downloads.fanbox.cc/c1.jpg"},
                    "creatorId": "artist",
                    "user": {"userId": "42", "name": "Artist Name", "iconUrl": "https://downloads.fanbox.cc/icon.png"},
                    "isRestricted": false,
                    "likeCount": 12,
                    "commentCount": 3,
                    "isLiked": true,
                    "tags": ["art", "sketch", null]
                  }
                ],
                "nextUrl": "$baseUrl/post.listCreator?creatorId=artist&page=2"
              }
            }
        """

        private const val POSTS_PAGE_2_JSON = """
            {
              "body": {
                "items": [
                  {
                    "id": "102",
                    "title": "Second Post",
                    "feeRequired": 500,
                    "publishedDatetime": "2026-01-03T00:00:00+09:00",
                    "updatedDatetime": "2026-01-03T00:00:00+09:00",
                    "type": "image",
                    "excerpt": "",
                    "coverImageUrl": null,
                    "creatorId": "artist",
                    "user": {"userId": "42", "name": "Artist Name", "iconUrl": null},
                    "isRestricted": true
                  }
                ],
                "nextUrl": null
              }
            }
        """

        private const val POSTS_ARRAY_BODY_JSON = """
            {
              "body": [
                {
                  "id": "104",
                  "title": "Array Post",
                  "feeRequired": 0,
                  "publishedDatetime": "2026-01-04T00:00:00+09:00",
                  "updatedDatetime": "2026-01-04T00:00:00+09:00",
                  "type": "text",
                  "creatorId": "artist",
                  "isRestricted": false
                }
              ]
            }
        """

        private const val ARTICLE_POST_JSON = """
            {
              "body": {
                "id": "101",
                "title": "Article Post",
                "feeRequired": 0,
                "publishedDatetime": "2026-01-01T00:00:00+09:00",
                "updatedDatetime": "2026-01-02T00:00:00+09:00",
                "type": "article",
                "creatorId": "artist",
                "isRestricted": false,
                "body": {
                  "blocks": [
                    {"type": "header", "text": "Intro Header"},
                    {"type": "p", "text": "Hello world"},
                    {"type": "image", "imageId": "img1"},
                    {"type": "file", "fileId": "file1"},
                    {"type": "url_embed", "url": "https://www.fanbox.cc/@artist", "title": "Profile"}
                  ],
                  "imageMap": {
                    "img1": {
                      "id": "img1",
                      "extension": "png",
                      "width": 1200,
                      "height": 800,
                      "originalUrl": "https://downloads.fanbox.cc/img1.png",
                      "thumbnailUrl": "https://downloads.fanbox.cc/img1_thumb.png"
                    }
                  },
                  "fileMap": {
                    "file1": {
                      "id": "file1",
                      "name": "bundle.zip",
                      "extension": "zip",
                      "size": 4096,
                      "url": "https://downloads.fanbox.cc/bundle.zip"
                    }
                  }
                }
              }
            }
        """

        private const val IMAGE_POST_JSON = """
            {
              "body": {
                "id": "102",
                "title": "Image Post",
                "type": "image",
                "creatorId": "artist",
                "isRestricted": false,
                "body": {
                  "text": "Artwork notes",
                  "images": [
                    {
                      "id": "i1",
                      "extension": "jpeg",
                      "width": 800,
                      "height": 600,
                      "originalUrl": "https://downloads.fanbox.cc/i1.jpg",
                      "thumbnailUrl": "https://downloads.fanbox.cc/i1_t.jpg"
                    }
                  ]
                }
              }
            }
        """

        private const val FILE_POST_JSON = """
            {
              "body": {
                "id": "103",
                "title": "File Post",
                "type": "file",
                "creatorId": "artist",
                "isRestricted": false,
                "body": {
                  "text": "Download PSD",
                  "files": [
                    {
                      "id": "f1",
                      "name": "source.psd",
                      "extension": "psd",
                      "size": 2048,
                      "url": "https://downloads.fanbox.cc/source.psd"
                    }
                  ]
                }
              }
            }
        """

        private const val TEXT_POST_JSON = """
            {
              "body": {
                "id": "104",
                "title": "Text Post",
                "type": "text",
                "creatorId": "artist",
                "isRestricted": false,
                "body": {
                  "text": "Plain text body"
                }
              }
            }
        """

        private const val RESTRICTED_POST_JSON = """
            {
              "body": {
                "id": "105",
                "title": "Supporters Only",
                "feeRequired": 500,
                "type": "article",
                "creatorId": "artist",
                "isRestricted": true,
                "body": null
              }
            }
        """

        private const val SUPPORTING_PLANS_JSON = """
            {
              "body": [
                {
                  "id": "p1",
                  "creatorId": "artist1",
                  "user": {"userId": "1", "name": "One", "iconUrl": "https://downloads.fanbox.cc/1.png"}
                },
                {
                  "id": "p2",
                  "creatorId": "artist1",
                  "user": {"userId": "1", "name": "One", "iconUrl": "https://downloads.fanbox.cc/1.png"}
                },
                {
                  "id": "p3",
                  "creatorId": "artist2",
                  "user": {"userId": "2", "name": "Two", "iconUrl": "https://downloads.fanbox.cc/2.png"}
                }
              ]
            }
        """

        private const val FOLLOWING_CREATORS_JSON = """
            {
              "body": [
                {
                  "creatorId": "artist3",
                  "user": {"userId": "3", "name": "Three", "iconUrl": "https://downloads.fanbox.cc/3.png"},
                  "description": "Followed creator"
                }
              ]
            }
        """
    }
}
