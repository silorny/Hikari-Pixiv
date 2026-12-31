package moe.huiguang.pixiv.data

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import moe.huiguang.pixiv.data.model.BookmarkScanMode
import moe.huiguang.pixiv.data.model.SearchAiFilter
import moe.huiguang.pixiv.data.model.SearchBookmarkPresets
import moe.huiguang.pixiv.data.model.SearchCategory
import moe.huiguang.pixiv.data.model.SearchDateRange
import moe.huiguang.pixiv.data.model.SearchMode
import moe.huiguang.pixiv.data.model.SearchRatingFilter
import moe.huiguang.pixiv.data.model.SearchSortOrder
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.net.PixivException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class SearchApiHttpTest {

    @Test
    fun `official preview arrives before counts and does not poison the shared cache`() = runBlocking {
        val calls = AtomicInteger()
        val slowCounts = CountDownLatch(1)
        val cover = "https://example.test/official.jpg"
        val workers = Executors.newFixedThreadPool(3)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            executor = workers
            createContext("/ajax/search/") { ex ->
                calls.incrementAndGet()
                val body = if ("/tags/" in ex.requestURI.path) {
                    """{"body":{"pixpedia":{"image":"$cover"}}}"""
                } else {
                    slowCounts.await(30, TimeUnit.SECONDS)
                    """{"body":{"illustManga":{"total":7},"novel":{"total":2}}}"""
                }.toByteArray()
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            start()
        }
        try {
            val api = PixivApi(baseUrl = "http://127.0.0.1:${server.address.port}")
            val ready = CompletableDeferred<String>()
            val first = async { api.tagSuggestionPreview("Sky", countDelayMillis = 120L) { ready.complete(it) } }
            assertEquals(cover, withTimeout(10_000) { ready.await() })
            val second = async(start = CoroutineStart.UNDISPATCHED) { api.tagSuggestionPreview("#sky") }
            assertTrue(second.isActive)
            first.cancelAndJoin()
            slowCounts.countDown()
            val result = withTimeout(10_000) { second.await() }
            assertEquals(9, result?.totalWorks)
            assertEquals(cover, result?.officialCoverUrl)
            assertEquals(result, api.tagSuggestionPreview("SKY"))
            assertEquals(3, calls.get())
        } finally {
            slowCounts.countDown()
            server.stop(0)
            workers.shutdownNow()
        }
    }

    @Test
    fun `leaving after the official cover skips both counts and a later search can retry`() = runBlocking {
        val tagCalls = AtomicInteger()
        val countCalls = AtomicInteger()
        val cover = "https://example.test/official.jpg"
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/ajax/search/") { ex ->
                val body = if ("/tags/" in ex.requestURI.path) {
                    tagCalls.incrementAndGet()
                    """{"body":{"pixpedia":{"image":"$cover"}}}"""
                } else {
                    countCalls.incrementAndGet()
                    """{"body":{"illustManga":{"total":3},"novel":{"total":2}}}"""
                }.toByteArray()
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            start()
        }
        try {
            val api = PixivApi(baseUrl = "http://127.0.0.1:${server.address.port}")
            val ready = CompletableDeferred<String>()
            val reader = async { api.tagSuggestionPreview("Sky", countDelayMillis = 60_000L) { ready.complete(it) } }
            assertEquals(cover, withTimeout(10_000) { ready.await() })
            reader.cancelAndJoin()
            assertTrue(reader.isCancelled)
            assertEquals(1, tagCalls.get())
            assertEquals(0, countCalls.get())
            val result = withTimeout(10_000) { api.tagSuggestionPreview("#SKY") }
            assertEquals(5, result?.totalWorks)
            assertEquals(cover, result?.officialCoverUrl)
            assertEquals(result, api.tagSuggestionPreview("sky"))
            assertEquals(2, tagCalls.get())
            assertEquals(2, countCalls.get())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `a rate limit on any preview endpoint releases both readers while the others are stalled`() = runBlocking {
        for (limited in listOf("artworks", "novels", "tags")) {
            val ready = CountDownLatch(4)
            val release = CountDownLatch(1)
            val workers = Executors.newFixedThreadPool(3)
            val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
                executor = workers
                createContext("/ajax/search/") { ex ->
                    ready.countDown()
                    if ("/$limited/" in ex.requestURI.path) {
                        // Both readers and all three HTTP calls must be active before the 429.
                        ready.await(30, TimeUnit.SECONDS)
                        ex.sendResponseHeaders(429, -1)
                    } else {
                        release.await(30, TimeUnit.SECONDS)
                    }
                    ex.close()
                }
                start()
            }
            try {
                val api = PixivApi(baseUrl = "http://127.0.0.1:${server.address.port}")
                suspend fun request(showCover: Boolean): Int? = try {
                    if (showCover) {
                        api.tagSuggestionPreview("Sky") { error("Stalled tag must not emit a cover") }
                    } else {
                        api.tagSuggestionPreview("#sky")
                    }
                    null
                } catch (e: PixivException) {
                    e.code
                }
                val preview = async(start = CoroutineStart.UNDISPATCHED) { request(true) }
                val metadata = async(start = CoroutineStart.UNDISPATCHED) { request(false) }
                ready.countDown()
                withTimeout(10_000) {
                    assertEquals(limited, 429, preview.await())
                    assertEquals(limited, 429, metadata.await())
                }
                assertEquals(0L, ready.count)
            } finally {
                release.countDown()
                server.stop(0)
                workers.shutdownNow()
            }
        }
    }

    @Test
    fun `missing preview uses popular cover and never reports an arbitrary first image early`() = runBlocking {
        val cover = "https://example.test/popular.jpg"
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/ajax/search/") { ex ->
                val body = if ("/artworks/" in ex.requestURI.path) {
                    """{"body":{"popular":{"permanent":[{"url":"$cover"}]},"illustManga":{"total":4}}}"""
                } else """{"body":{}}"""
                ex.sendResponseHeaders(200, body.length.toLong())
                ex.responseBody.use { it.write(body.toByteArray()) }
            }
            start()
        }
        try {
            val api = PixivApi(baseUrl = "http://127.0.0.1:${server.address.port}")
            val result = withTimeout(5_000) {
                api.tagSuggestionPreview("Sky", countDelayMillis = 60_000L) { error("Unexpected early cover") }
            }
            assertEquals(cover, result?.officialCoverUrl)
            assertEquals(4, result?.totalWorks)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `web search rejects invalid responses and accepts a valid empty page on retry`() = runBlocking {
        val responses = listOf("invalid", """{"error":true}""", """{"body":{"illust":{}}}""",
            """{"body":{"illust":{"data":[],"total":0}}}""")
        val calls = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/ajax/search/") { ex ->
                val body = responses[calls.getAndIncrement()].toByteArray()
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            start()
        }
        try {
            val api = PixivApi(baseUrl = "http://127.0.0.1:${server.address.port}")
            suspend fun search() = api.searchArtworksPage("海", SearchMode.TAG, category = SearchCategory.ILLUST)
            repeat(3) { assertTrue(runCatching { search() }.exceptionOrNull() is PixivException) }
            val page = search()
            assertTrue(page.items.isEmpty())
            assertFalse(page.hasMore)
            assertFalse(page.filteredByConditions)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `negative only tags filter recommendations including late novel tags and preserve scope and thresholds`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/ajax/") { ex ->
                val path = ex.requestURI.path
                val key = if (path == "/ajax/novel/discovery") "novels" else "illusts"
                val body = """{"body":{"$key":[
                    {"id":1,"tags":["1","2","3","4","5","6","夜"],"bookmarkCount":5000},
                    {"id":2,"tags":["海"],"bookmarkCount":100},
                    {"id":3,"tags":["夜空"],"bookmarkCount":200},
                    {"id":4,"tags":["AI"],"bookmarkCount":1000},
                    {"id":5,"tags":["海"],"bookmarkCount":99},
                    {"id":6,"tags":["海"],"bookmarkCount":101,"illustType":1},
                    {"id":7,"tags":["海"],"bookmarkCount":500,"xRestrict":1}
                ]}}""".toByteArray()
                ex.sendResponseHeaders(if (path.endsWith("/discovery")) 200 else 400, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            start()
        }
        try {
            val api = PixivApi(baseUrl = "http://127.0.0.1:${server.address.port}")
            suspend fun works(mode: SearchMode, category: SearchCategory) = api.searchArtworksPage(
                "-夜 -ai", mode, category = category, rating = SearchRatingFilter.SAFE, minBookmarks = 100,
            ).items.map { it.id }
            assertEquals(listOf("2"), works(SearchMode.TAG, SearchCategory.ILLUST))
            assertEquals(listOf("2", "3"), works(SearchMode.EXACT, SearchCategory.ILLUST))
            assertEquals(listOf("6"), works(SearchMode.TAG, SearchCategory.MANGA))
            val novels = api.searchNovelsPage("-夜 -ai", SearchMode.TAG, rating = SearchRatingFilter.SAFE, minBookmarks = 100)
            assertEquals(listOf("2", "6"), novels.items.map { it.id })
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `missing web counts are checked in bounded batches without skipping the tail or refetching the page`() = runBlocking {
        val pageCalls = AtomicInteger()
        val lookedUp = mutableListOf<Int>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/ajax/search/") { ex ->
                pageCalls.incrementAndGet()
                val missing = (1..13).joinToString(",") { """{"id":$it}""" }
                val data = """[$missing,{"id":14,"bookmarkCount":12000},{"id":15,"aiType":2}]"""
                val body = """{"body":{"illust":{"data":$data,"total":15}}}""".toByteArray()
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            createContext("/ajax/illust/") { ex ->
                val id = ex.requestURI.path.substringAfterLast('/').toInt()
                lookedUp += id
                val count = when (id) {
                    1 -> 5000
                    13 -> 1000
                    else -> 999
                }
                val body = """{"body":{"bookmarkCount":$count}}""".toByteArray()
                ex.sendResponseHeaders(if (id == 4) 404 else 200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            start()
        }
        try {
            val api = PixivApi(baseUrl = "http://127.0.0.1:${server.address.port}")
            val unrestricted = api.searchArtworksPage("海", SearchMode.TAG, category = SearchCategory.ILLUST)
            assertEquals(15, unrestricted.items.size)
            assertTrue(lookedUp.isEmpty())
            val first = api.searchArtworksPage(
                "海", SearchMode.TAG, category = SearchCategory.ILLUST, aiFilter = SearchAiFilter.HIDE_AI, minBookmarks = 1000,
            )
            assertEquals(listOf("1"), first.items.map { it.id })
            assertEquals((1..3).toList(), lookedUp.sorted())
            assertTrue(first.hasMore)
            var tail = first
            repeat(4) {
                tail = api.searchArtworksPage(
                    "海", SearchMode.TAG, page = tail.nextPage, category = SearchCategory.ILLUST,
                    aiFilter = SearchAiFilter.HIDE_AI, minBookmarks = 1000, bookmarkContinuation = tail.bookmarkContinuation,
                    bookmarkScanMode = tail.bookmarkScanMode,
                )
            }
            assertEquals(listOf("13", "14"), tail.items.map { it.id })
            assertEquals(listOf(1000, 12000), tail.items.map { it.bookmarkCount })
            assertEquals((1..13).toList(), lookedUp.sorted())
            assertEquals(2, pageCalls.get())
            assertFalse(tail.hasMore)
            val stricter = api.searchArtworksPage(
                "海", SearchMode.TAG, category = SearchCategory.ILLUST, aiFilter = SearchAiFilter.HIDE_AI, minBookmarks = 5000,
            )
            assertEquals(listOf("1", "14"), stricter.items.map { it.id })
            // Only the inaccessible work should require a second request.
            assertEquals(listOf(4), lookedUp.drop(13))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `web bookmark check skips single item 500 error and keeps verified matches`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/ajax/search/") { ex ->
                val body = """{"body":{"illust":{"data":[{"id":1},{"id":2},{"id":3}],"total":3}}}""".toByteArray()
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            createContext("/ajax/illust/") { ex ->
                val id = ex.requestURI.path.substringAfterLast('/').toInt()
                if (id == 2) {
                    val body = """{"error":true}""".toByteArray()
                    ex.sendResponseHeaders(500, body.size.toLong())
                    ex.responseBody.use { it.write(body) }
                } else {
                    val body = """{"body":{"bookmarkCount":${if (id == 3) 2000 else 100}}}""".toByteArray()
                    ex.sendResponseHeaders(200, body.size.toLong())
                    ex.responseBody.use { it.write(body) }
                }
            }
            start()
        }
        try {
            val api = PixivApi(baseUrl = "http://127.0.0.1:${server.address.port}")
            val result = api.searchArtworksPage(
                "海", SearchMode.TAG, category = SearchCategory.ILLUST, minBookmarks = 1000,
            )
            assertEquals(listOf("3"), result.items.map { it.id })
            assertTrue(result.filteredByConditions)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `app api searchNovelsPage marks filteredByConditions when client filter drops items`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/v1/search/novel") { ex ->
                val body = """
                    {
                      "novels": [
                        {
                          "id": "901",
                          "title": "Low",
                          "x_restrict": 0,
                          "total_bookmarks": 50,
                          "text_length": 1000,
                          "tags": [],
                          "image_urls": {"medium": "https://i.pximg.net/n901.jpg"},
                          "user": {"id": "1", "name": "U"}
                        }
                      ],
                      "next_url": "https://app-api.pixiv.net/v1/search/novel?offset=30"
                    }
                """.trimIndent().toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            start()
        }
        try {
            val url = "http://127.0.0.1:${server.address.port}"
            val api = PixivApi(
                baseUrl = url,
                appApiBaseUrl = url,
                oauthTokenProvider = { "oauth-token" },
                oauthRefreshTokenProvider = { "refresh-token" },
                oauthExpiresAtProvider = { Long.MAX_VALUE },
                oauthUserIdProvider = { "1001" },
            )
            val result = api.searchNovelsPage("海", SearchMode.TAG, minBookmarks = 1000)
            assertTrue(result.items.isEmpty())
            assertTrue(result.hasMore)
            assertTrue(result.filteredByConditions)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `web searchArtworksPage and searchNovelsPage hit only their own endpoint and forward date and category`() =
        runBlocking {
            val artworkCalls = AtomicInteger()
            val novelCalls = AtomicInteger()
            var lastArtQuery = ""
            var lastNovelQuery = ""
            val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
                createContext("/") { ex ->
                    val path = ex.requestURI.rawPath
                    val query = ex.requestURI.rawQuery.orEmpty()
                    val (code, body) = when {
                        path.startsWith("/ajax/search/manga/") -> {
                            artworkCalls.incrementAndGet()
                            lastArtQuery = query
                            200 to """
                                {
                                  "error": false,
                                  "body": {
                                    "manga": {
                                      "total": 120,
                                      "data": [
                                        {
                                          "id": "101",
                                          "title": "Manga 101",
                                          "bookmarkCount": 10000,
                                          "illustType": 1,
                                          "xRestrict": 0,
                                          "url": "https://i.pximg.net/c/250x250_80_a2/img-master/101_square1200.jpg",
                                          "userId": "10",
                                          "userName": "A",
                                          "width": 800,
                                          "height": 1200,
                                          "pageCount": 5,
                                          "tags": ["風景"]
                                        }
                                      ]
                                    }
                                  }
                                }
                            """.trimIndent()
                        }
                        path.startsWith("/ajax/search/novels/") -> {
                            novelCalls.incrementAndGet()
                            lastNovelQuery = query
                            200 to """
                                {
                                  "error": false,
                                  "body": {
                                    "novel": {
                                      "total": 1,
                                      "data": [
                                        {
                                          "id": "201",
                                          "title": "Novel 201",
                                          "bookmarkCount": 1000,
                                          "xRestrict": 0,
                                          "url": "https://i.pximg.net/c/240x480/novel/201.jpg",
                                          "userId": "20",
                                          "userName": "B",
                                          "textCount": 3200,
                                          "readingTime": 400,
                                          "tags": ["風景"]
                                        }
                                      ]
                                    }
                                  }
                                }
                            """.trimIndent()
                        }
                        else -> 404 to "{}"
                    }
                    val bytes = body.toByteArray()
                    ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                    ex.sendResponseHeaders(code, bytes.size.toLong())
                    ex.responseBody.use { it.write(bytes) }
                }
                start()
            }
            try {
                val api = PixivApi(
                    baseUrl = "http://127.0.0.1:${server.address.port}",
                    clockMillis = { 1_765_324_800_000L },
                )
                val artPage = api.searchArtworksPage(
                    word = "風景",
                    mode = SearchMode.TAG,
                    page = 1,
                    order = SearchSortOrder.OLDEST,
                    rating = SearchRatingFilter.SAFE,
                    dateRange = SearchDateRange.LAST_WEEK,
                    category = SearchCategory.MANGA,
                )
                assertEquals(1, artworkCalls.get())
                assertEquals(0, novelCalls.get())
                assertEquals(listOf("101"), artPage.items.map { it.id })
                assertTrue(artPage.hasMore)
                assertEquals(2, artPage.nextPage)
                assertTrue(lastArtQuery.contains("type=manga"))
                assertTrue(lastArtQuery.contains("order=date"))
                assertTrue(lastArtQuery.contains("mode=safe"))
                assertTrue(lastArtQuery.contains("scd="))
                assertTrue(lastArtQuery.contains("ecd="))

                val novelPage = api.searchNovelsPage(
                    word = "風景",
                    mode = SearchMode.TAG,
                    page = 1,
                    dateRange = SearchDateRange.LAST_MONTH,
                )
                assertEquals(1, artworkCalls.get())
                assertEquals(1, novelCalls.get())
                assertEquals(listOf("201"), novelPage.items.map { it.id })
                assertFalse(novelPage.hasMore)
                assertTrue(lastNovelQuery.contains("scd="))
                assertTrue(lastNovelQuery.contains("ecd="))
                for ((scope, art, novel) in listOf(
                    Triple(SearchMode.TAG, "s_tag", "s_tag_only"),
                    Triple(SearchMode.EXACT, "s_tag_full", "s_tag_full"),
                    Triple(SearchMode.TITLE, "s_tc", "s_tc"),
                    Triple(SearchMode.ALL, "s_tag_tc", "s_tag"),
                )) {
                    val query = "海 ~#朝 ~#夕 -夜"
                    val manga = api.searchArtworksPage(query, scope, category = SearchCategory.MANGA, minBookmarks = 0)
                    assertEquals(listOf("101"), manga.items.map { it.id })
                    assertEquals(listOf("201"), api.searchNovelsPage(query, scope, minBookmarks = 0).items.map { it.id })
                    assertTrue("s_mode=$art" in lastArtQuery.split('&'))
                    assertTrue("s_mode=$novel" in lastNovelQuery.split('&'))
                    for (params in listOf(lastArtQuery, lastNovelQuery)) {
                        assertTrue(java.net.URLDecoder.decode(params, "UTF-8").contains("word=海 -夜 (朝 OR 夕)&"))
                    }
                }
                // With minBookmarks = 1000, tag scopes append the multi-tier users入り OR-group while TITLE/ALL stay raw.
                api.searchArtworksPage("海 ~#朝 ~#夕 -夜", SearchMode.TAG, category = SearchCategory.MANGA, minBookmarks = 1000)
                val decodedArtMilestone = java.net.URLDecoder.decode(lastArtQuery, "UTF-8")
                assertTrue(decodedArtMilestone.contains("word=海 -夜 (朝 OR 夕) (1000users入り OR "))
                assertTrue("s_mode=s_tag" in lastArtQuery.split('&'))
                api.searchNovelsPage("海 ~#朝 ~#夕 -夜", SearchMode.TITLE, minBookmarks = 1000)
                val decodedNovelTitle = java.net.URLDecoder.decode(lastNovelQuery, "UTF-8")
                assertTrue(decodedNovelTitle.contains("word=海 -夜 (朝 OR 夕)&"))
                assertFalse(decodedNovelTitle.contains("users入り"))
            } finally {
                server.stop(0)
            }
        }

    @Test
    fun `app api searchArtworksPage keeps hasMore true when next_url exists despite client rating filtering`() =
        runBlocking {
            val novelCalls = AtomicInteger()
            var capturedArtQuery = ""
            val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
                createContext("/") { ex ->
                    val path = ex.requestURI.rawPath
                    val query = ex.requestURI.rawQuery.orEmpty()
                    val (code, body) = when (path) {
                        "/v1/search/illust" -> {
                            capturedArtQuery = query
                            200 to """
                                {
                                  "illusts": [
                                    {
                                      "id": "501",
                                      "title": "Safe Only",
                                      "type": "illust",
                                      "x_restrict": 0,
                                      "image_urls": { "square_medium": "https://i.pximg.net/s501.jpg", "medium": "https://i.pximg.net/m501.jpg" },
                                      "user": { "id": "10", "name": "Auth" },
                                      "width": 800,
                                      "height": 1000,
                                      "page_count": 1,
                                      "tags": []
                                    }
                                  ],
                                  "next_url": "https://app-api.pixiv.net/v1/search/illust?offset=30"
                                }
                            """.trimIndent()
                        }
                        "/v1/search/novel" -> {
                            novelCalls.incrementAndGet()
                            200 to """{"novels":[]}"""
                        }
                        else -> 404 to "{}"
                    }
                    val bytes = body.toByteArray()
                    ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                    ex.sendResponseHeaders(code, bytes.size.toLong())
                    ex.responseBody.use { it.write(bytes) }
                }
                start()
            }
            try {
                val url = "http://127.0.0.1:${server.address.port}"
                val api = PixivApi(
                    baseUrl = url,
                    appApiBaseUrl = url,
                    oauthTokenProvider = { "oauth-token" },
                    oauthRefreshTokenProvider = { "refresh-token" },
                    oauthExpiresAtProvider = { Long.MAX_VALUE },
                    oauthUserIdProvider = { "1001" },
                    clockMillis = { 1_765_324_800_000L },
                )
                val result = api.searchArtworksPage(
                    word = "風景",
                    mode = SearchMode.TAG,
                    page = 1,
                    rating = SearchRatingFilter.R18,
                    dateRange = SearchDateRange.LAST_YEAR,
                )
                assertEquals(0, novelCalls.get())
                assertTrue(result.items.isEmpty())
                assertTrue(result.hasMore)
                assertEquals(2, result.nextPage)
                assertTrue(capturedArtQuery.contains("start_date="))
                assertTrue(capturedArtQuery.contains("end_date="))
            } finally {
                server.stop(0)
            }
        }

    @Test
    fun `searchTagAutocomplete parses web and app candidates, skips PIDs and URLs, and caches repeat queries`() =
        runBlocking {
            val webCalls = AtomicInteger()
            val appCalls = AtomicInteger()
            val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
                createContext("/") { ex ->
                    val path = ex.requestURI.rawPath
                    val (code, body) = when (path) {
                        "/rpc/cps.php" -> {
                            webCalls.incrementAndGet()
                            200 to """
                                {
                                  "candidates": [
                                    {"tag_name": "初音ミク", "tag_translation": "初音未来"},
                                    {"tag_name": "初音ミク", "tag_translation": "duplicate"},
                                    {"tag_name": "初音ミク1000users入り", "tag_translation": null}
                                  ]
                                }
                            """.trimIndent()
                        }
                        "/v2/search/autocomplete" -> {
                            appCalls.incrementAndGet()
                            200 to """
                                {
                                  "tags": [
                                    {"name": "風景", "translated_name": "scenery"},
                                    {"name": "夜景", "translated_name": "夜景"}
                                  ]
                                }
                            """.trimIndent()
                        }
                        else -> 404 to "{}"
                    }
                    val bytes = body.toByteArray()
                    ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                    ex.sendResponseHeaders(code, bytes.size.toLong())
                    ex.responseBody.use { it.write(bytes) }
                }
                start()
            }
            try {
                val url = "http://127.0.0.1:${server.address.port}"
                var now = 10_000L
                val webApi = PixivApi(baseUrl = url, clockMillis = { now })

                assertTrue(webApi.searchTagAutocomplete("12345678").isEmpty())
                assertTrue(webApi.searchTagAutocomplete("https://www.pixiv.net/artworks/123").isEmpty())
                assertEquals(0, webCalls.get())

                val webSuggestions = webApi.searchTagAutocomplete("初音")
                assertEquals(2, webSuggestions.size)
                assertEquals("初音ミク", webSuggestions[0].tag)
                assertEquals("初音未来", webSuggestions[0].translatedName)
                assertEquals("", webSuggestions[1].translatedName)

                // Cached hit within 60s TTL.
                webApi.searchTagAutocomplete("初音")
                assertEquals(1, webCalls.get())

                val appApi = PixivApi(
                    baseUrl = url,
                    appApiBaseUrl = url,
                    oauthTokenProvider = { "oauth-token" },
                    oauthRefreshTokenProvider = { "refresh-token" },
                    oauthExpiresAtProvider = { Long.MAX_VALUE },
                    oauthUserIdProvider = { "1001" },
                    clockMillis = { now },
                )
                val appSuggestions = appApi.searchTagAutocomplete("風")
                assertEquals(2, appSuggestions.size)
                assertEquals("風景", appSuggestions[0].tag)
                assertEquals("scenery", appSuggestions[0].translatedName)
                assertEquals("", appSuggestions[1].translatedName)
                assertEquals(1, appCalls.get())
            } finally {
                server.stop(0)
            }
        }

    @Test
    fun `search target follows selected scope regardless of token count`() =
        runBlocking {
            val queries = mutableListOf<String>()
            val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
                createContext("/v1/search/illust") { ex ->
                    queries += ex.requestURI.rawQuery.orEmpty()
                    val body = """{"illusts": [], "next_url": null}"""
                    val bytes = body.toByteArray()
                    ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                    ex.sendResponseHeaders(200, bytes.size.toLong())
                    ex.responseBody.use { it.write(bytes) }
                }
                start()
            }
            try {
                val url = "http://127.0.0.1:${server.address.port}"
                val appApi = PixivApi(
                    baseUrl = url,
                    appApiBaseUrl = url,
                    oauthTokenProvider = { "oauth-token" },
                    oauthRefreshTokenProvider = { "refresh-token" },
                    oauthExpiresAtProvider = { Long.MAX_VALUE },
                    oauthUserIdProvider = { "1001" },
                )
                appApi.searchArtworksPage(word = "風景", mode = SearchMode.TAG, page = 1)
                appApi.searchArtworksPage(word = "風景 青空 -AI", mode = SearchMode.TAG, page = 1)
                appApi.searchArtworksPage(word = "風景 ~#青空 ~#海 -AI", mode = SearchMode.EXACT)
                appApi.searchArtworksPage(word = "風景 -AI", mode = SearchMode.TITLE)
                assertEquals(4, queries.size)
                assertTrue(queries[0].contains("search_target=partial_match_for_tags"))
                assertTrue(queries[1].contains("search_target=partial_match_for_tags"))
                assertTrue(queries[2].contains("search_target=exact_match_for_tags"))
                assertTrue(java.net.URLDecoder.decode(queries[2], "UTF-8").contains("word=風景 -AI (青空 OR 海)&"))
                assertTrue(queries[3].contains("search_target=title_and_caption"))
            } finally {
                server.stop(0)
            }
        }

    @Test
    fun `tag preview shares in flight requests while one reader leaves and scopes cached results`() = runBlocking {
        val calls = AtomicInteger()
        val started = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/ajax/search/") { ex ->
                calls.incrementAndGet()
                started.complete(Unit)
                release.await(10, TimeUnit.SECONDS)
                val body = """{"body":{"illustManga":{"total":7},"novel":{"total":2}}}""".toByteArray()
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            start()
        }
        try {
            var owner = "A"
            var now = 1_000L
            val api = PixivApi(
                baseUrl = "http://127.0.0.1:${server.address.port}",
                oauthUserIdProvider = { owner }, oauthTokenProvider = { null }, oauthRefreshTokenProvider = { null },
                cookieProvider = { null }, clockMillis = { now },
            )
            val first = async { api.tagSuggestionPreview("Sky") }
            withTimeout(5_000) { started.await() }
            val second = async(start = CoroutineStart.UNDISPATCHED) { api.tagSuggestionPreview("#sKy") }
            first.cancelAndJoin()
            assertTrue(second.isActive)
            release.countDown()
            val metadata = withTimeout(5_000) { second.await() }
            assertEquals(9, metadata?.totalWorks)
            assertEquals(metadata, api.tagSuggestionPreview(" sky "))
            assertEquals(3, calls.get())
            api.tagSuggestionPreview("sky", SearchRatingFilter.ALL)
            assertEquals(6, calls.get())
            owner = "B"
            api.tagSuggestionPreview("sky")
            assertEquals(9, calls.get())
            now += 600_001L
            api.tagSuggestionPreview("sky")
            assertEquals(12, calls.get())
            api.clearSeriesCache()
            api.tagSuggestionPreview("sky")
            assertEquals(15, calls.get())
        } finally {
            release.countDown()
            server.stop(0)
        }
    }

    @Test
    fun `tag preview retries immediately after its last reader leaves a delayed request`() = runBlocking {
        val calls = AtomicInteger()
        val firstBatchStarted = CompletableDeferred<Unit>()
        val releaseOldResponse = CountDownLatch(1)
        val workers = Executors.newFixedThreadPool(4)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            executor = workers
            createContext("/ajax/search/") { ex ->
                val number = calls.incrementAndGet()
                if (number == 3) firstBatchStarted.complete(Unit)
                // Keep one old response outstanding until the replacement has completed.
                if (number <= 3 && ex.requestURI.path.startsWith("/ajax/search/artworks/")) {
                    releaseOldResponse.await(15, TimeUnit.SECONDS)
                    ex.close()
                    return@createContext
                }
                val body = """{"body":{"illustManga":{"total":8},"novel":{"total":2}}}""".toByteArray()
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            start()
        }
        try {
            val api = PixivApi(
                baseUrl = "http://127.0.0.1:${server.address.port}",
                oauthTokenProvider = { null }, oauthRefreshTokenProvider = { null }, cookieProvider = { null },
            )
            val first = async(start = CoroutineStart.UNDISPATCHED) { api.tagSuggestionPreview("Sky") }
            val second = async(start = CoroutineStart.UNDISPATCHED) { api.tagSuggestionPreview("#sky") }
            withTimeout(5_000) { firstBatchStarted.await() }
            second.cancelAndJoin()
            assertTrue(first.isActive)
            first.cancelAndJoin()
            val replacement = withTimeout(5_000) { api.tagSuggestionPreview(" SKY ") }
            assertEquals(10, replacement?.totalWorks)
            assertEquals(replacement, api.tagSuggestionPreview("sky"))
            assertEquals(6, calls.get())
        } finally {
            releaseOldResponse.countDown()
            server.stop(0)
            workers.shutdownNow()
        }
    }

    @Test
    fun `tag preview does not cache a rate limit as a missing cover or retry during cooldown`() = runBlocking {
        val calls = AtomicInteger()
        val limited = AtomicBoolean(true)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/ajax/search/") { ex ->
                calls.incrementAndGet()
                val body = """{"body":{"illustManga":{"total":4}}}""".toByteArray()
                ex.sendResponseHeaders(if (limited.get()) 429 else 200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            start()
        }
        try {
            var now = 1_000L
            val api = PixivApi(
                baseUrl = "http://127.0.0.1:${server.address.port}",
                oauthTokenProvider = { null }, oauthRefreshTokenProvider = { null }, clockMillis = { now },
            )
            // Keep counts queued so a cancelled sibling cannot reach the server
            // after we start measuring requests during the cooldown.
            suspend fun previewError() = runCatching {
                withTimeout(10_000) {
                    api.tagSuggestionPreview("Sky", countDelayMillis = 60_000L) { error("Unexpected cover on 429") }
                }
            }.exceptionOrNull()
            assertEquals(429, (previewError() as? PixivException)?.code)
            assertEquals(1, calls.get())
            limited.set(false)
            assertEquals(429, (previewError() as? PixivException)?.code)
            assertEquals(1, calls.get())
            now += 60_001L
            assertEquals(4, api.tagSuggestionPreview("Sky")?.totalWorks)
            assertEquals(4, calls.get())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `cover lookup requests only Pixpedia on hit and leaves full tag counts available`() = runBlocking {
        val calls = java.util.concurrent.ConcurrentLinkedQueue<String>()
        val cover = "https://example.test/sky.jpg"
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/ajax/search/") { ex ->
                calls.add(ex.requestURI.toString())
                val body = when {
                    "/tags/" in ex.requestURI.path -> """{"body":{"pixpedia":{"image":"$cover"}}}"""
                    "/artworks/" in ex.requestURI.path -> """{"body":{"illustManga":{"total":5}}}"""
                    else -> """{"body":{"novel":{"total":2}}}"""
                }.toByteArray()
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            start()
        }
        try {
            val api = PixivApi(baseUrl = "http://127.0.0.1:${server.address.port}", cookieProvider = { null })
            assertEquals(cover, api.officialTagCover("Blue Sky"))
            assertEquals(listOf("/ajax/search/tags/Blue%20Sky?lang=zh"), calls.toList())
            val metadata = api.tagMetadata("Blue Sky", SearchRatingFilter.SAFE)
            assertEquals(cover, metadata?.officialCoverUrl)
            assertEquals(7, metadata?.totalWorks)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `missing Pixpedia cover keeps guest and signed in popular fallback without novel requests`() = runBlocking {
        val calls = java.util.concurrent.ConcurrentLinkedQueue<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/ajax/search/") { ex ->
                calls.add(ex.requestURI.toString())
                val body = when (ex.requestURI.path) {
                    "/ajax/search/artworks/Sky" -> """{"body":{"popular":{"permanent":[{"url":"p"}],"recent":[{"url":"r"}]}}}"""
                    "/ajax/search/artworks/Sea" -> """{"body":{"popular":{"recent":[{"url":"r"}]}}}"""
                    "/ajax/search/artworks/Lake" -> """{"body":{"illustManga":{"data":[{"id":"1","url":"unfiltered"}]}}}"""
                    else -> """{"body":{"pixpedia":{"image":"null"}}}"""
                }.toByteArray()
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            start()
        }
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val guest = PixivApi(baseUrl = base, cookieProvider = { null })
            val signedIn = PixivApi(baseUrl = base, cookieProvider = { "dummy=1" })
            assertEquals("p", guest.officialTagCover("Sky"))
            assertEquals("r", signedIn.officialTagCover("Sea"))
            assertEquals(null, signedIn.officialTagCover("Lake"))
            assertEquals(6, calls.size)
            assertTrue(calls.none { "/novels/" in it })
            assertTrue(calls.any { "/artworks/Sky?" in it && "&mode=all&" in it })
            assertTrue(calls.any { "/artworks/Sea?" in it && "&mode=safe&" in it })
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `cancelling a stalled cover lookup releases the row and allows a fresh lookup`() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val calls = java.util.concurrent.ConcurrentLinkedQueue<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/ajax/search/") { ex ->
                calls.add(ex.requestURI.path)
                if (started.complete(Unit)) {
                    release.await(30, TimeUnit.SECONDS)
                    ex.close()
                } else {
                    val body = """{"body":{"pixpedia":{"image":"new"}}}""".toByteArray()
                    ex.sendResponseHeaders(200, body.size.toLong())
                    ex.responseBody.use { it.write(body) }
                }
            }
            start()
        }
        try {
            val api = PixivApi(baseUrl = "http://127.0.0.1:${server.address.port}", cookieProvider = { null })
            val first = async { api.officialTagCover("Sky") }
            withTimeout(5_000) { started.await() }
            withTimeout(5_000) { first.cancelAndJoin() }
            release.countDown()
            assertEquals("new", withTimeout(5_000) { api.officialTagCover("Sky") })
            assertEquals(List(2) { "/ajax/search/tags/Sky" }, calls.toList())
        } finally {
            release.countDown()
            server.stop(0)
        }
    }

    @Test
    fun `tagCoverPreview caches web cover lookups cleanly`() =
        runBlocking {
            val coverCalls = AtomicInteger()
            val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
                createContext("/") { ex ->
                    coverCalls.incrementAndGet()
                    val body = """
                        {
                          "error": false,
                          "body": {
                            "illust": {
                              "data": [
                                {"id": "77", "title": "T", "url": "https://i.pximg.net/77.jpg", "userId": "1", "userName": "U", "xRestrict": 0}
                              ]
                            }
                          }
                        }
                    """.trimIndent()
                    val bytes = body.toByteArray()
                    ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                    ex.sendResponseHeaders(200, bytes.size.toLong())
                    ex.responseBody.use { it.write(bytes) }
                }
                start()
            }
            try {
                val api = PixivApi(baseUrl = "http://127.0.0.1:${server.address.port}")
                val first = api.tagCoverPreview("初音ミク")
                val second = api.tagCoverPreview("#初音ミク")
                assertEquals("https://i.pximg.net/77.jpg", first)
                assertEquals(first, second)
                assertEquals(1, coverCalls.get())
            } finally {
                server.stop(0)
            }
        }

    @Test
    fun `app api handles popular preview fallback and AI and minBookmarks filtering`() =
        runBlocking {
            val illustQueries = mutableListOf<String>()
            val previewQueries = mutableListOf<String>()
            val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
                createContext("/v1/search/illust") { ex ->
                    val query = ex.requestURI.rawQuery.orEmpty()
                    illustQueries += query
                    val (code, body) = if (query.contains("sort=popular_desc") || query.contains("bookmark_num_min=")) {
                        400 to """{"error": {"user_message": "premium_required"}}"""
                    } else {
                        200 to """
                            {
                              "illusts": [
                                {
                                  "id": 10,
                                  "title": "Human Low",
                                  "type": "illust",
                                  "x_restrict": 0,
                                  "illust_ai_type": 1,
                                  "total_bookmarks": 50,
                                  "width": 600,
                                  "height": 800,
                                  "page_count": 1,
                                  "tags": [{"name": "風景"}],
                                  "image_urls": {"medium": "https://i.pximg.net/10.jpg", "large": "https://i.pximg.net/10_l.jpg"},
                                  "user": {"id": 1, "name": "U1"}
                                },
                                {
                                  "id": 20,
                                  "title": "AI High",
                                  "type": "illust",
                                  "x_restrict": 0,
                                  "illust_ai_type": 2,
                                  "total_bookmarks": 1500,
                                  "width": 600,
                                  "height": 800,
                                  "page_count": 1,
                                  "tags": [{"name": "風景"}],
                                  "image_urls": {"medium": "https://i.pximg.net/20.jpg", "large": "https://i.pximg.net/20_l.jpg"},
                                  "user": {"id": 2, "name": "U2"}
                                },
                                {
                                  "id": 30,
                                  "title": "Human High",
                                  "type": "illust",
                                  "x_restrict": 0,
                                  "illust_ai_type": 1,
                                  "total_bookmarks": 1200,
                                  "width": 600,
                                  "height": 800,
                                  "page_count": 1,
                                  "tags": [{"name": "風景"}],
                                  "image_urls": {"medium": "https://i.pximg.net/30.jpg", "large": "https://i.pximg.net/30_l.jpg"},
                                  "user": {"id": 3, "name": "U3"}
                                }
                              ],
                              "next_url": null
                            }
                        """.trimIndent()
                    }
                    val bytes = body.toByteArray()
                    ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                    ex.sendResponseHeaders(code, bytes.size.toLong())
                    ex.responseBody.use { it.write(bytes) }
                }
                createContext("/v1/search/popular-preview/illust") { ex ->
                    previewQueries += ex.requestURI.rawQuery.orEmpty()
                    val body = """
                        {
                          "illusts": [
                            {
                              "id": 99,
                              "title": "Popular Preview",
                              "type": "illust",
                              "x_restrict": 0,
                              "illust_ai_type": 1,
                              "total_bookmarks": 5000,
                              "width": 800,
                              "height": 1000,
                              "page_count": 1,
                              "tags": [{"name": "風景"}],
                              "image_urls": {"medium": "https://i.pximg.net/99.jpg", "large": "https://i.pximg.net/99_l.jpg"},
                              "user": {"id": 9, "name": "U9"}
                            }
                          ]
                        }
                    """.trimIndent()
                    val bytes = body.toByteArray()
                    ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                    ex.sendResponseHeaders(200, bytes.size.toLong())
                    ex.responseBody.use { it.write(bytes) }
                }
                start()
            }
            try {
                val url = "http://127.0.0.1:${server.address.port}"
                val appApi = PixivApi(
                    baseUrl = url,
                    appApiBaseUrl = url,
                    oauthTokenProvider = { "oauth-token" },
                    oauthRefreshTokenProvider = { "refresh-token" },
                    oauthExpiresAtProvider = { Long.MAX_VALUE },
                    oauthUserIdProvider = { "1001" },
                )

                val pop1 = appApi.searchArtworksPage(
                    word = "風景",
                    mode = SearchMode.TAG,
                    page = 1,
                    order = SearchSortOrder.POPULAR,
                )
                assertEquals(listOf("99"), pop1.items.map { it.id })
                assertFalse(pop1.hasMore)
                assertEquals(1, previewQueries.size)

                // Subsequent page 1 skips gated /v1/search/illust and hits preview directly.
                appApi.searchArtworksPage(
                    word = "風景",
                    mode = SearchMode.TAG,
                    page = 1,
                    order = SearchSortOrder.POPULAR,
                )
                assertEquals(1, illustQueries.size)
                assertEquals(2, previewQueries.size)

                // Non-Premium rejection switches to multi-tier users入り OR-group while keeping match scope intact.
                val hiddenAiHigh = appApi.searchArtworksPage(
                    word = "風景",
                    mode = SearchMode.TAG,
                    page = 1,
                    aiFilter = SearchAiFilter.HIDE_AI,
                    minBookmarks = 1000,
                )
                assertEquals(listOf("30"), hiddenAiHigh.items.map { it.id })
                assertEquals(BookmarkScanMode.MILESTONE_TAGS, hiddenAiHigh.bookmarkScanMode)
                val decodedLast = java.net.URLDecoder.decode(illustQueries.last(), "UTF-8")
                assertTrue(decodedLast.contains("search_ai_type=0"))
                assertTrue(illustQueries[1].contains("bookmark_num_min=1000"))
                assertTrue(decodedLast.contains("word=風景 (1000users入り OR 5000users入り"))
                assertTrue(decodedLast.contains("100000users入り)"))
                assertTrue(decodedLast.contains("search_target=partial_match_for_tags"))

                // Subsequent tag queries skip bookmark_num_min probe and go directly to milestone OR-group.
                val beforeFollowUpCount = illustQueries.size
                appApi.searchArtworksPage(
                    word = "風景",
                    mode = SearchMode.TAG,
                    page = 1,
                    minBookmarks = 5000,
                )
                assertEquals(beforeFollowUpCount + 1, illustQueries.size)
                val decodedFollowUp = java.net.URLDecoder.decode(illustQueries.last(), "UTF-8")
                assertFalse(decodedFollowUp.contains("bookmark_num_min"))
                assertTrue(decodedFollowUp.contains("word=風景 (5000users入り OR 10000users入り"))

                val preview = appApi.searchArtworksPage(
                    word = "風景", mode = SearchMode.TAG, order = SearchSortOrder.POPULAR, minBookmarks = 1000,
                )
                assertEquals(listOf("99"), preview.items.map { it.id })
                assertFalse(previewQueries.last().contains("users"))

                // KEYWORD mode preserves title_and_caption and does not append users入り.
                appApi.searchArtworksPage(
                    word = "風景",
                    mode = SearchMode.KEYWORD,
                    page = 1,
                    minBookmarks = 1000,
                )
                assertTrue(illustQueries.last().contains("search_target=title_and_caption"))
                assertFalse(illustQueries.last().contains("1000users"))

                val onlyAi = appApi.searchArtworksPage(
                    word = "風景",
                    mode = SearchMode.TAG,
                    page = 1,
                    aiFilter = SearchAiFilter.ONLY_AI,
                )
                assertEquals(listOf("20"), onlyAi.items.map { it.id })
            } finally {
                server.stop(0)
            }
        }

    @Test
    fun `ignored minimum switches to multi-tier users入り with exact tag verification and raw fallback`() = runBlocking {
        val queries = mutableListOf<String>()
        val novelQueries = mutableListOf<String>()
        val counts = SearchBookmarkPresets.flatMap { listOf(it - 1, it, it + 1) } + 50000
        val works = counts.joinToString(",") { count ->
            val tag = if (count == 50000) "白髪50000users入り" else "白髪"
            val extraTag = if (count == 50000) "" else ""","白髪サブ""""
            """{"id":$count,"type":"illust","total_bookmarks":$count,"tags":[{"name":"$tag"}$extraTag]}"""
        }
        val noiseWork = """{"id":88888,"type":"illust","total_bookmarks":10000,"tags":[{"name":"白髪キャラ"},{"name":"10000users入り"}]}"""
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/v1/search/novel") { ex ->
                val decoded = java.net.URLDecoder.decode(ex.requestURI.rawQuery, "UTF-8")
                novelQueries += decoded
                val body = """{"novels":[{"id":1,"total_bookmarks":5000,"tags":[{"name":"白髪"},{"name":"5000users入り"}]}],"next_url":"next"}""".toByteArray()
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            createContext("/v1/search/illust") { ex ->
                val decoded = java.net.URLDecoder.decode(ex.requestURI.rawQuery, "UTF-8")
                queries += decoded
                val body = if (decoded.contains("coldtag") && decoded.contains("users入り")) {
                    """{"illusts":[],"next_url":null}"""
                } else {
                    """{"illusts":[$works,$noiseWork,{"id":99999,"tags":[{"name":"白髪"}]}],"next_url":"next"}"""
                }
                val bytes = body.toByteArray()
                ex.sendResponseHeaders(200, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
            start()
        }
        try {
            val url = "http://127.0.0.1:${server.address.port}"
            val api = PixivApi(
                baseUrl = url, appApiBaseUrl = url,
                oauthTokenProvider = { "oauth-token" }, oauthRefreshTokenProvider = { "refresh-token" },
                oauthExpiresAtProvider = { Long.MAX_VALUE }, oauthUserIdProvider = { "1001" },
            )
            // Premium-honored novel probe keeps original query when all returned works meet minimum.
            for (page in 1..2) {
                val novels = api.searchNovelsPage("白髪", SearchMode.TAG, page = page, minBookmarks = 5000)
                assertEquals(5000, novels.items.single().bookmarkCount)
            }
            assertEquals(2, novelQueries.size)
            assertTrue(novelQueries.all { it.contains("bookmark_num_min=5000") && !it.contains("users入り") })

            // First ignored illust response triggers immediate multi-tier milestone switch.
            val firstExact = api.searchArtworksPage(
                word = "白髪", mode = SearchMode.EXACT, order = SearchSortOrder.NEWEST, minBookmarks = 500,
            )
            assertEquals(BookmarkScanMode.MILESTONE_TAGS, firstExact.bookmarkScanMode)
            // Noise partial-tag work (id=88888, tag "白髪キャラ") is excluded while high-tier 50000 is preserved.
            assertFalse("88888" in firstExact.items.map { it.id })
            assertTrue("50000" in firstExact.items.map { it.id } == false) // tag is "白髪50000users入り" not exact "白髪"
            assertTrue(queries[0].contains("bookmark_num_min=500"))
            assertTrue(queries[1].contains("search_target=partial_match_for_tags"))
            assertTrue(queries[1].contains("500users入り OR 1000users入り OR 5000users入り OR 10000users入り OR 30000users入り OR 50000users入り OR 100000users入り"))

            // Partial tag mode keeps high-tier prefixed milestone work (50000) and filters low counts.
            val partial = api.searchArtworksPage(
                word = "白髪", mode = SearchMode.TAG, order = SearchSortOrder.NEWEST, minBookmarks = 1000,
            )
            assertEquals(BookmarkScanMode.MILESTONE_TAGS, partial.bookmarkScanMode)
            assertTrue("50000" in partial.items.map { it.id })
            assertTrue("88888" in partial.items.map { it.id })
            assertTrue(partial.items.all { it.bookmarkCount >= 1000 })

            // Cold tag with 0 milestone results on page 1 falls back to RAW_SCAN seamlessly.
            val cold = api.searchArtworksPage(
                word = "coldtag", mode = SearchMode.TAG, order = SearchSortOrder.NEWEST, minBookmarks = 1000,
            )
            assertEquals(BookmarkScanMode.RAW_SCAN, cold.bookmarkScanMode)
            assertTrue(queries.last().contains("word=coldtag&"))
            assertFalse(queries.last().contains("users入り"))

            // Explicit milestone tag in query is never double-rewritten.
            api.searchArtworksPage("白髪 5000users入り", SearchMode.TAG, minBookmarks = 500)
            assertTrue(queries.last().contains("word=白髪 5000users入り&"))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `web milestone tag avoids detail lookups and app search 429 does not auto-retry`() = runBlocking {
        val detailCalls = AtomicInteger()
        val appSearchCalls = AtomicInteger()
        val webSearchCalls = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/ajax/search/") { ex ->
                webSearchCalls.incrementAndGet()
                val body = """{"body":{"illust":{"data":[
                    {"id":"11","tags":["女の子","1000users入り"]},
                    {"id":"12","tags":["女の子","5000users入り"]}
                ],"total":2}}}""".toByteArray()
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            createContext("/ajax/illust/") { ex ->
                detailCalls.incrementAndGet()
                val body = """{"body":{"bookmarkCount":10}}""".toByteArray()
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            createContext("/v1/search/illust") { ex ->
                appSearchCalls.incrementAndGet()
                val body = """{"error":{"message":"rate limit"}}""".toByteArray()
                ex.sendResponseHeaders(429, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            start()
        }
        try {
            val url = "http://127.0.0.1:${server.address.port}"
            val webApi = PixivApi(baseUrl = url)
            val webRes = webApi.searchArtworksPage(
                word = "女の子",
                mode = SearchMode.TAG,
                category = SearchCategory.ILLUST,
                minBookmarks = 1000,
            )
            assertEquals(BookmarkScanMode.MILESTONE_TAGS, webRes.bookmarkScanMode)
            assertEquals(listOf("11", "12"), webRes.items.map { it.id })
            assertEquals(listOf(-1, -1), webRes.items.map { it.bookmarkCount })
            assertEquals(0, detailCalls.get())
            assertEquals(1, webSearchCalls.get())

            val appApi = PixivApi(
                baseUrl = url, appApiBaseUrl = url,
                oauthTokenProvider = { "oauth-token" }, oauthRefreshTokenProvider = { "refresh-token" },
                oauthExpiresAtProvider = { Long.MAX_VALUE }, oauthUserIdProvider = { "1001" },
            )
            val err = runCatching { appApi.searchArtworksPage("女の子", SearchMode.TAG) }.exceptionOrNull()
            assertTrue(err is PixivException && err.code == 429)
            assertEquals(1, appSearchCalls.get())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `app api novel title and keyword searches send keyword target while illust keeps title_and_caption`() =
        runBlocking {
            val illustQueries = mutableListOf<String>()
            val novelQueries = mutableListOf<String>()
            val previewQueries = mutableListOf<String>()
            val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
                createContext("/v1/search/illust") { ex ->
                    val query = ex.requestURI.rawQuery.orEmpty()
                    illustQueries += query
                    val body = """{"illusts":[],"next_url":null}""".toByteArray()
                    ex.sendResponseHeaders(200, body.size.toLong())
                    ex.responseBody.use { it.write(body) }
                }
                createContext("/v1/search/novel") { ex ->
                    val query = ex.requestURI.rawQuery.orEmpty()
                    novelQueries += query
                    val (code, text) = if ("search_target=title_and_caption" in query) {
                        400 to """{"error":{"user_message":"invalid search_target"}}"""
                    } else {
                        200 to """{"novels":[{"id":"301","title":"Magic","x_restrict":0,"total_bookmarks":10,"text_length":1000,"tags":[],"image_urls":{"medium":"https://i.pximg.net/n301.jpg"},"user":{"id":"1","name":"U"}}],"next_url":null}"""
                    }
                    val body = text.toByteArray()
                    ex.sendResponseHeaders(code, body.size.toLong())
                    ex.responseBody.use { it.write(body) }
                }
                createContext("/v1/search/popular-preview/novel") { ex ->
                    previewQueries += ex.requestURI.rawQuery.orEmpty()
                    val body = """{"novels":[]}""".toByteArray()
                    ex.sendResponseHeaders(200, body.size.toLong())
                    ex.responseBody.use { it.write(body) }
                }
                start()
            }
            try {
                val url = "http://127.0.0.1:${server.address.port}"
                val api = PixivApi(
                    baseUrl = url,
                    appApiBaseUrl = url,
                    oauthTokenProvider = { "oauth-token" },
                    oauthRefreshTokenProvider = { "refresh-token" },
                    oauthExpiresAtProvider = { Long.MAX_VALUE },
                    oauthUserIdProvider = { "1001" },
                )
                for (mode in listOf(SearchMode.KEYWORD, SearchMode.TITLE)) {
                    for (order in listOf(SearchSortOrder.NEWEST, SearchSortOrder.OLDEST, SearchSortOrder.POPULAR)) {
                        val res = api.searchNovelsPage("魔法", mode, order = order)
                        assertEquals(listOf("301"), res.items.map { it.id })
                    }
                }
                assertEquals(6, novelQueries.size)
                assertTrue(novelQueries.all { "search_target=keyword" in it })
                assertTrue(previewQueries.isEmpty())

                api.searchArtworksPage("魔法", SearchMode.KEYWORD)
                api.searchArtworksPage("魔法", SearchMode.TITLE)
                assertEquals(2, illustQueries.size)
                assertTrue(illustQueries.all { "search_target=title_and_caption" in it })
            } finally {
                server.stop(0)
            }
        }
}
