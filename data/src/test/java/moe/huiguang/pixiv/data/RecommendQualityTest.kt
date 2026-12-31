package moe.huiguang.pixiv.data

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import moe.huiguang.pixiv.data.model.HomeFeed
import moe.huiguang.pixiv.data.model.HomeFeedCodec
import moe.huiguang.pixiv.data.model.RecommendFilterConfig
import moe.huiguang.pixiv.data.model.RecommendationRelay
import moe.huiguang.pixiv.data.model.RecommendQualityEngine
import moe.huiguang.pixiv.data.model.RecommendQualityLevel
import moe.huiguang.pixiv.data.model.SearchCategory
import moe.huiguang.pixiv.data.model.SearchItem
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.net.HomePaging
import moe.huiguang.pixiv.data.store.InMemoryKeyValueStore
import moe.huiguang.pixiv.data.store.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList

class RecommendQualityTest {

    private fun work(
        id: String,
        category: SearchCategory = SearchCategory.ILLUST,
        userId: String = "u$id",
        width: Int = 1000,
        height: Int = 1400,
        textCount: Int = if (category == SearchCategory.NOVEL) 2400 else 0,
        bookmarkCount: Int = -1,
        viewCount: Int = -1,
        isBookmarked: Boolean = false,
        isMuted: Boolean = false,
    ) = SearchItem(
        id = id,
        category = category,
        title = "Work $id",
        thumbUrl = "https://i.pximg.net/thumb/$id.jpg",
        fullUrl = "https://i.pximg.net/full/$id.jpg",
        userId = userId,
        userName = "Author $userId",
        xRestrict = 0,
        width = width,
        height = height,
        pageCount = 1,
        textCount = textCount,
        tags = listOf("original"),
        seriesTitle = null,
        bookmarkCount = bookmarkCount,
        viewCount = viewCount,
        isBookmarked = isBookmarked,
        isMuted = isMuted,
    )

    @Test
    fun `a recent author moves behind alternatives without dropping any works`() {
        val prior = listOf(work("1", userId = "a"))
        val items = listOf(work("2", userId = "a"), work("3"), work("4"), work("5"))
        val curated = RecommendQualityEngine.curateBatch(items, previous = prior)
        assertEquals(listOf("3", "4", "5", "2"), curated.map { it.id })
        val off = RecommendFilterConfig(level = RecommendQualityLevel.OFF)
        assertEquals(items, RecommendQualityEngine.curateBatch(items, off, prior))
    }

    @Test
    fun `native picks win and related works never become relay seeds`() = runBlocking {
        val native = (1..6).map { work("$it", bookmarkCount = 100 * it) }
        val config = RecommendFilterConfig()
        val first = RecommendationRelay().next(emptyList(), config, { true }, {
            assertEquals(0, it)
            native
        }, { error("unexpected related call") })
        val requests = mutableListOf<String>()
        val second = first.relay.next(first.items, config, { it.category == SearchCategory.ILLUST }, {
            requests += "page$it"
            native
        }, { seed ->
            requests += seed
            listOf(work("7", bookmarkCount = 100000), work("8", userId = "11"),
                work("9", category = SearchCategory.MANGA), native.first())
        })
        assertEquals(listOf("page0", "page1", "6", "5"), requests)
        assertEquals("7", second.items.single().id)
        requests.clear()
        second.relay.next(native + second.items, config, { true }, { emptyList() }, {
            requests += it
            emptyList()
        })
        assertEquals(listOf("4", "3"), requests)
    }

    @Test
    fun `a failed relay can retry and a used seed cannot repeat`() = runBlocking {
        val seed = work("42", isBookmarked = true)
        val relay = RecommendationRelay().include(listOf(seed))
        val config = RecommendFilterConfig()
        val failed = runCatching {
            relay.next(listOf(seed), config, { true }, { emptyList() }, { throw java.io.IOException() })
        }
        assertTrue(failed.exceptionOrNull() is java.io.IOException)
        val retry = relay.next(listOf(seed), config, { true }, { emptyList() }, { listOf(work("43")) })
        val end = retry.relay.next(listOf(seed) + retry.items, config, { true }, { emptyList() }, {
            error("reused seed")
        })
        assertTrue(end.items.isEmpty())
    }

    @Test
    fun `service accounts and notices are excluded even with quality off but creator announcements stay`() {
        val items = listOf(
            work("1", userId = "11"),
            work("2").copy(title = "【pixiv官方公告】活动开始"),
            work("3").copy(title = "pixiv事務局からのお知らせ"),
            work("4").copy(title = "【お知らせ】新刊"),
            work("5").copy(title = "my pixiv illustration"),
        )
        val config = RecommendFilterConfig(level = RecommendQualityLevel.OFF)
        assertEquals(listOf("4", "5"), RecommendQualityEngine.curateBatch(items, config).map { it.id })
    }

    @Test
    fun `standard curation filters muted, low conversion, tiny icons, and stub novels`() {
        val batch = listOf(
            work("muted", bookmarkCount = 500, viewCount = 1000, isMuted = true),
            work("dead", bookmarkCount = 0, viewCount = 180),
            work("lowConv", bookmarkCount = 2, viewCount = 350),
            work("tiny", width = 128, height = 128, bookmarkCount = 5, viewCount = 40),
            work("freshGem", bookmarkCount = 3, viewCount = 18),
            work("unknownStats", bookmarkCount = -1, viewCount = -1),
            work("solid", bookmarkCount = 240, viewCount = 2000),
            work("stubNovel", category = SearchCategory.NOVEL, textCount = 120, bookmarkCount = 4, viewCount = 50),
            work("goodNovel", category = SearchCategory.NOVEL, textCount = 4500, bookmarkCount = 35, viewCount = 600),
        )
        val curated = RecommendQualityEngine.curateBatch(
            batch,
            RecommendFilterConfig(level = RecommendQualityLevel.STANDARD, hideBookmarked = false),
        )
        val ids = curated.map { it.id }.toSet()
        assertFalse("muted" in ids)
        assertFalse("dead" in ids)
        assertFalse("lowConv" in ids)
        assertFalse("tiny" in ids)
        assertFalse("stubNovel" in ids)
        assertTrue("freshGem" in ids)
        assertTrue("unknownStats" in ids)
        assertTrue("solid" in ids)
        assertTrue("goodNovel" in ids)
    }

    @Test
    fun `strict curation enforces higher engagement and hides bookmarked when requested`() {
        val batch = listOf(
            work("low", bookmarkCount = 4, viewCount = 140),
            work("bookmarked", bookmarkCount = 900, viewCount = 3000, isBookmarked = true),
            work("popular", bookmarkCount = 320, viewCount = 2200),
        )
        val curated = RecommendQualityEngine.curateBatch(
            batch,
            RecommendFilterConfig(level = RecommendQualityLevel.STRICT, hideBookmarked = true),
        )
        assertEquals(listOf("popular"), curated.map { it.id })
    }

    @Test
    fun `off mode retains low engagement items while removing muted and optionally bookmarked`() {
        val batch = listOf(
            work("muted", isMuted = true, bookmarkCount = 100, viewCount = 100),
            work("bookmarked", isBookmarked = true, bookmarkCount = 100, viewCount = 100),
            work("zeroBm", bookmarkCount = 0, viewCount = 900),
        )
        val curated = RecommendQualityEngine.curateBatch(
            batch,
            RecommendFilterConfig(level = RecommendQualityLevel.OFF, hideBookmarked = true),
        )
        assertEquals(listOf("zeroBm"), curated.map { it.id })
    }

    @Test
    fun `same author works are capped at front and deferred to tail`() {
        val batch = listOf(
            work("a1", userId = "same", bookmarkCount = 400, viewCount = 2000),
            work("a2", userId = "same", bookmarkCount = 380, viewCount = 2000),
            work("a3", userId = "same", bookmarkCount = 360, viewCount = 2000),
            work("b1", userId = "other", bookmarkCount = 120, viewCount = 1000),
        )
        val curated = RecommendQualityEngine.curateBatch(
            batch,
            RecommendFilterConfig(level = RecommendQualityLevel.STANDARD),
        )
        assertEquals(listOf("a1", "a2", "b1", "a3"), curated.map { it.id })
    }

    @Test
    fun `codec preserves new quality stats and remains backward compatible with old json`() {
        val feed = HomeFeed(
            recommended = listOf(
                work(
                    id = "777",
                    bookmarkCount = 420,
                    viewCount = 5100,
                    isBookmarked = true,
                    isMuted = false,
                ).copy(sanityLevel = 4, createDate = "2026-12-01T12:00:00+09:00"),
            ),
        )
        val decoded = HomeFeedCodec.decode(HomeFeedCodec.encode(feed))
        assertNotNull(decoded)
        val item = decoded!!.recommended.single()
        assertEquals(420, item.bookmarkCount)
        assertEquals(5100, item.viewCount)
        assertEquals(4, item.sanityLevel)
        assertTrue(item.isBookmarked)
        assertEquals("2026-12-01T12:00:00+09:00", item.createDate)

        val legacyJson = """
            {"v":2,"fallback":false,"novelFallback":false,"tags":[],"ranking":[],"following":[],"pixivision":[],
             "recommended":[{"id":"12","cat":"ILLUST","title":"old","thumb":"t","full":"f","uid":"1","user":"u","x":0,"w":500,"h":700,"pages":1,"text":0,"tags":[]}]}
        """.trimIndent()
        val legacyDecoded = HomeFeedCodec.decode(legacyJson)!!
        val legacyItem = legacyDecoded.recommended.single()
        assertEquals(-1, legacyItem.bookmarkCount)
        assertEquals(-1, legacyItem.viewCount)
        assertFalse(legacyItem.isBookmarked)
        assertFalse(legacyItem.isMuted)
    }

    @Test
    fun `settings store persists recommend quality level and hideBookmarked toggle`() {
        val store = InMemoryKeyValueStore()
        val s1 = SettingsStore(store)
        assertEquals(RecommendQualityLevel.STANDARD, s1.current.recommendQuality)
        assertFalse(s1.current.hideBookmarkedInRecommend)

        s1.setRecommendQuality(RecommendQualityLevel.STRICT)
        s1.setHideBookmarkedInRecommend(true)

        val s2 = SettingsStore(store)
        assertEquals(RecommendQualityLevel.STRICT, s2.current.recommendQuality)
        assertTrue(s2.current.hideBookmarkedInRecommend)
    }

    @Test
    fun `app api parses recommend metrics, routes manga content_type, and stops on exhausted cursor`() = runBlocking {
        val requests = CopyOnWriteArrayList<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val pathAndQuery = exchange.requestURI.rawPath +
                (exchange.requestURI.rawQuery?.let { "?$it" }.orEmpty())
            requests += pathAndQuery
            val json = when {
                pathAndQuery.contains("content_type=manga") && pathAndQuery.contains("offset=30") -> """
                    {"illusts":[
                      {"id":"902","title":"Manga 2","type":"manga","x_restrict":0,
                       "image_urls":{"square_medium":"https://i.pximg.net/m2s.jpg","medium":"https://i.pximg.net/m2.jpg","large":"https://i.pximg.net/m2l.jpg"},
                       "user":{"id":"22","name":"M2"},"width":800,"height":1200,"page_count":12,"tags":[],
                       "total_bookmarks":88,"total_view":900,"sanity_level":2,"is_bookmarked":true,"is_muted":false,"create_date":"2026-12-01T00:00:00+09:00"}
                    ],"next_url":null}
                """.trimIndent()
                pathAndQuery.contains("content_type=manga") -> """
                    {"illusts":[
                      {"id":"901","title":"Manga 1","type":"manga","x_restrict":0,
                       "image_urls":{"square_medium":"https://i.pximg.net/m1s.jpg","medium":"https://i.pximg.net/m1.jpg","large":"https://i.pximg.net/m1l.jpg"},
                       "user":{"id":"21","name":"M1"},"width":800,"height":1200,"page_count":8,"tags":[],
                       "total_bookmarks":150,"total_view":1200,"sanity_level":2,"is_bookmarked":false,"is_muted":false,"create_date":"2026-12-01T00:00:00+09:00"}
                    ],"next_url":"https://app-api.pixiv.net/v1/illust/recommended?content_type=manga&filter=for_android&offset=30"}
                """.trimIndent()
                else -> """{"illusts":[],"next_url":null}"""
            }
            val bytes = json.toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val url = "http://127.0.0.1:${server.address.port}"
            val api = PixivApi(
                baseUrl = url,
                appApiBaseUrl = url,
                oauthTokenProvider = { "test-access-token" },
                oauthRefreshTokenProvider = { "test-refresh" },
                oauthExpiresAtProvider = { Long.MAX_VALUE },
                oauthUserIdProvider = { "1001" },
            )
            val page2 = api.homeSectionMore(section = 0, category = 2, page = 2)
            assertEquals(1, page2.size)
            assertEquals(SearchCategory.MANGA, page2[0].category)
            assertEquals(150, page2[0].bookmarkCount)
            assertEquals(1200, page2[0].viewCount)

            val page3 = api.homeSectionMore(section = 0, category = 2, page = 3)
            assertEquals("902", page3.single().id)
            assertTrue(page3.single().isBookmarked)

            // Cursor is exhausted (next_url=null); page 4 must not loop back to page 1.
            val beforeExhaustedHits = requests.size
            val page4 = api.homeSectionMore(section = 0, category = 2, page = 4)
            assertTrue(page4.isEmpty())
            assertEquals(beforeExhaustedHits, requests.size)

            val scrolling = HomePaging()
            val pending = HomePaging()
            assertEquals("901", api.homeSectionMore(0, 2, 2, paging = scrolling).single().id)
            assertEquals("901", api.homeSectionMore(0, 2, 2, paging = pending).single().id)
            assertEquals("902", api.homeSectionMore(0, 2, 3, paging = pending).single().id)
            assertTrue(api.homeSectionMore(0, 2, 4, paging = pending).isEmpty())
            assertEquals("902", api.homeSectionMore(0, 2, 3, paging = scrolling).single().id)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `homeFeed interleaves manga recommendations, omits for_android filter, and keeps r18 works`() = runBlocking {
        val requests = CopyOnWriteArrayList<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val pathAndQuery = exchange.requestURI.rawPath +
                (exchange.requestURI.rawQuery?.let { "?$it" }.orEmpty())
            requests += pathAndQuery
            val json = when {
                pathAndQuery.startsWith("/v1/manga/recommended") -> """
                    {"illusts":[
                      {"id":"m1","title":"Manga R18","type":"manga","x_restrict":1,
                       "image_urls":{"square_medium":"https://i.pximg.net/ms1.jpg","medium":"https://i.pximg.net/mm1.jpg","large":"https://i.pximg.net/ml1.jpg"},
                       "user":{"id":"2","name":"MAuthor"},"width":800,"height":1200,"page_count":12,"tags":[],
                       "total_bookmarks":120,"total_view":1000,"sanity_level":4,"is_bookmarked":false,"is_muted":false}
                    ],"next_url":"https://app-api.pixiv.net/v1/illust/recommended?content_type=manga&offset=30"}
                """.trimIndent()
                pathAndQuery.startsWith("/v1/illust/recommended") && pathAndQuery.contains("content_type=manga") -> """
                    {"illusts":[
                      {"id":"m2","title":"Manga Page2","type":"manga","x_restrict":0,
                       "image_urls":{"square_medium":"https://i.pximg.net/ms2.jpg","medium":"https://i.pximg.net/mm2.jpg","large":"https://i.pximg.net/ml2.jpg"},
                       "user":{"id":"3","name":"MAuthor2"},"width":800,"height":1200,"page_count":6,"tags":[],
                       "total_bookmarks":80,"total_view":600,"sanity_level":2,"is_bookmarked":false,"is_muted":false}
                    ],"next_url":null}
                """.trimIndent()
                pathAndQuery.startsWith("/v1/illust/recommended") && pathAndQuery.contains("offset=30") -> """
                    {"illusts":[
                      {"id":"i4","title":"Illust Page2","type":"illust","x_restrict":0,
                       "image_urls":{"square_medium":"https://i.pximg.net/is4.jpg","medium":"https://i.pximg.net/im4.jpg","large":"https://i.pximg.net/il4.jpg"},
                       "user":{"id":"4","name":"I4"},"width":800,"height":1000,"page_count":1,"tags":[],
                       "total_bookmarks":90,"total_view":500,"sanity_level":2,"is_bookmarked":false,"is_muted":false}
                    ],"next_url":null}
                """.trimIndent()
                pathAndQuery.startsWith("/v1/illust/recommended") -> """
                    {"illusts":[
                      {"id":"i1","title":"Illust 1","type":"illust","x_restrict":1,
                       "image_urls":{"square_medium":"https://i.pximg.net/is1.jpg","medium":"https://i.pximg.net/im1.jpg","large":"https://i.pximg.net/il1.jpg"},
                       "user":{"id":"1","name":"A1"},"width":800,"height":1000,"page_count":1,"tags":[],
                       "total_bookmarks":200,"total_view":1000,"sanity_level":4,"is_bookmarked":false,"is_muted":false},
                      {"id":"i2","title":"Illust 2","type":"illust","x_restrict":0,
                       "image_urls":{"square_medium":"https://i.pximg.net/is2.jpg","medium":"https://i.pximg.net/im2.jpg","large":"https://i.pximg.net/il2.jpg"},
                       "user":{"id":"5","name":"A2"},"width":800,"height":1000,"page_count":1,"tags":[],
                       "total_bookmarks":150,"total_view":900,"sanity_level":2,"is_bookmarked":false,"is_muted":false},
                      {"id":"i3","title":"Illust 3","type":"illust","x_restrict":0,
                       "image_urls":{"square_medium":"https://i.pximg.net/is3.jpg","medium":"https://i.pximg.net/im3.jpg","large":"https://i.pximg.net/il3.jpg"},
                       "user":{"id":"6","name":"A3"},"width":800,"height":1000,"page_count":1,"tags":[],
                       "total_bookmarks":110,"total_view":800,"sanity_level":2,"is_bookmarked":false,"is_muted":false}
                    ],"ranking_illusts":[],"next_url":"https://app-api.pixiv.net/v1/illust/recommended?offset=30"}
                """.trimIndent()
                pathAndQuery.startsWith("/v1/novel/recommended") -> """{"novels":[],"next_url":null}"""
                else -> """{"illusts":[],"novels":[],"trend_tags":[],"next_url":null}"""
            }
            val bytes = json.toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val url = "http://127.0.0.1:${server.address.port}"
            val api = PixivApi(
                baseUrl = url,
                appApiBaseUrl = url,
                oauthTokenProvider = { "test-access-token" },
                oauthRefreshTokenProvider = { "test-refresh" },
                oauthExpiresAtProvider = { Long.MAX_VALUE },
                oauthUserIdProvider = { "1001" },
            )
            val paging = HomePaging()
            val feed = api.homeFeed(includePixivision = false, paging = paging)!!
            assertEquals(listOf("i1", "i2", "i3", "m1"), feed.recommended.map { it.id })
            assertEquals(1, feed.recommended.count { it.category == SearchCategory.MANGA })
            assertEquals(2, feed.recommended.count { it.xRestrict == 1 })
            assertTrue(
                requests.filter { it.contains("/recommended") }.none { it.contains("filter=for_android") },
            )

            val next = api.homeSectionMore(section = 0, category = 0, page = 2, paging = paging)
            assertEquals(setOf("i4", "m2"), next.map { it.id }.toSet())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `curateBatch preserves interleaved slots for statless web R18 mixed with App SFW`() {
        val mixed = listOf(
            work("s1", userId = "a1", bookmarkCount = 40, viewCount = 1000),
            work("s2", userId = "a2", bookmarkCount = 9000, viewCount = 50000),
            work("r1", userId = "w1", bookmarkCount = -1, viewCount = -1).copy(xRestrict = 1),
            work("s3", userId = "a3", bookmarkCount = 1200, viewCount = 8000),
            work("s4", userId = "a4", bookmarkCount = 4000, viewCount = 20000),
            work("r2", userId = "w2", bookmarkCount = -1, viewCount = -1).copy(xRestrict = 1),
        )
        listOf(RecommendQualityLevel.STANDARD, RecommendQualityLevel.STRICT).forEach { level ->
            val curated = RecommendQualityEngine.curateBatch(mixed, RecommendFilterConfig(level))
            val ids = curated.map { it.id }
            assertEquals("R18 slot 2 for $level: $ids", "r1", ids[2])
            assertEquals("R18 slot 5 for $level: $ids", "r2", ids[5])
            val sfwOrder = curated.filter { it.xRestrict == 0 }.map { it.id }
            assertEquals("SFW still reranked by quality for $level", "s2", sfwOrder.first())
            assertEquals("SFW lowest last for $level", "s1", sfwOrder.last())
        }
    }
}
