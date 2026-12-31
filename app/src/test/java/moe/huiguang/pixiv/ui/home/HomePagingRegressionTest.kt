package moe.huiguang.pixiv.ui.home

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import moe.huiguang.pixiv.data.model.HomeFeed
import moe.huiguang.pixiv.data.model.PixivisionSummary
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.store.HomeFeedCache
import moe.huiguang.pixiv.data.store.InMemoryKeyValueStore
import moe.huiguang.pixiv.data.store.KeyValueStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomePagingRegressionTest {
    private fun feed(id: String) = HomeFeed(pixivision = listOf(PixivisionSummary(id, "cached", "", "", "", "")))

    @Test
    fun offlineRestorationIsOffMainAndAccountScoped() = runBlocking {
        val caller = Thread.currentThread()
        val storage = InMemoryKeyValueStore()
        val store = object : KeyValueStore by storage {
            override fun getString(key: String): String? {
                check(Thread.currentThread() !== caller)
                return storage.getString(key)
            }
        }
        val cache = HomeFeedCache(store)
        cache.save("1", feed("1"))
        val vm = HomeViewModel(PixivApi(), cache, "1", coroutineScopeOverride = this) { error("offline") }
        vm.ensureLoaded("1")
        withTimeout(5000) { vm.state.first { it is HomeUiState.Content } }
        assertEquals(HomeUiState.Content(feed("1")), vm.state.value)
        vm.ensureLoaded("2")
        assertEquals(HomeUiState.Loading, vm.state.value)
        assertTrue(withTimeout(5000) { vm.state.first { it !is HomeUiState.Loading } } is HomeUiState.Error)
    }

    @Test
    fun switchingAccountsCancelsInFlightRefreshAndKeepsNewResult() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val cache = HomeFeedCache(InMemoryKeyValueStore())
        cache.save("2", feed("old"))
        val vm = HomeViewModel(PixivApi(), cache, "1", coroutineScopeOverride = this) {
            if (started.complete(Unit)) awaitCancellation()
            feed("new")
        }
        vm.ensureLoaded("1")
        withTimeout(5000) { started.await() }
        vm.ensureLoaded("2")
        val jobs = coroutineContext[Job]!!.children.toList()
        withTimeout(5000) { jobs.joinAll() }
        assertEquals(HomeUiState.Content(feed("new")), vm.state.value)
        assertEquals(feed("new"), cache.load("2"))
        assertEquals(null, cache.load("1"))
    }

    @Test
    fun delayedPixivisionDoesNotBlockTheFeedOrMoveTheGridWhileScrolled() = runBlocking {
        val cache = HomeFeedCache(InMemoryKeyValueStore())
        cache.save("1", feed("cached"))
        val network = CompletableDeferred<HomeFeed>()
        val started = CompletableDeferred<Unit>()
        val response = CompletableDeferred<List<PixivisionSummary>>()
        var calls = 0
        val vm = HomeViewModel(
            PixivApi(), cache, "1", coroutineScopeOverride = this,
            fetchPixivision = {
                calls++
                started.complete(Unit)
                response.await()
            },
        ) { network.await() }
        vm.ensureLoaded("1")
        withTimeout(5000) { vm.state.first { it is HomeUiState.Content } }
        assertEquals(0, calls)
        network.complete(HomeFeed(tags = listOf("fresh")))
        withTimeout(5000) { started.await() }
        val visible = feed("cached").copy(tags = listOf("fresh"))
        assertEquals(HomeUiState.Content(visible), vm.state.value)
        vm.setRecommendScrolledAway(true)
        repeat(3) { vm.ensureLoaded("1") }
        response.complete(feed("latest").pixivision)
        val jobs = coroutineContext[Job]!!.children.toList()
        withTimeout(5000) { jobs.joinAll() }
        assertEquals(1, calls)
        assertEquals(HomeUiState.Content(visible), vm.state.value)
        vm.setRecommendScrolledAway(false)
        val updated = feed("latest").copy(tags = listOf("fresh"))
        assertEquals(HomeUiState.Content(updated), vm.state.value)
        assertEquals(updated, cache.load("1"))
    }

    @Test
    fun switchingAccountsCancelsDelayedPixivisionWithoutTouchingTheNextFeed() = runBlocking {
        val cache = HomeFeedCache(InMemoryKeyValueStore())
        val started = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        val vm = HomeViewModel(
            PixivApi(), cache, "1", coroutineScopeOverride = this,
            fetchPixivision = {
                started.complete(Unit)
                try {
                    awaitCancellation()
                } finally {
                    cancelled.complete(Unit)
                }
            },
        ) { if (started.isCompleted) feed("second") else HomeFeed(tags = listOf("first")) }
        vm.ensureLoaded("1")
        withTimeout(5000) { started.await() }
        assertTrue(vm.state.value is HomeUiState.Content)
        vm.ensureLoaded("2")
        val jobs = coroutineContext[Job]!!.children.toList()
        withTimeout(5000) { jobs.joinAll() }
        assertTrue(cancelled.isCompleted)
        assertEquals(HomeUiState.Content(feed("second")), vm.state.value)
        assertEquals(feed("second"), cache.load("2"))
    }

    @Test
    fun firstPageNeedsExplicitRetryAndDuplicatesConsumeTheirPage() = runBlocking {
        val requests = CopyOnWriteArrayList<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val uri = exchange.requestURI
            val rank = uri.path == "/ranking.php"
            val cursor = uri.query.split('&').first { it.startsWith(if (rank) "p=" else "offset=") }
            val key = "${uri.path}?$cursor"
            val failed = key !in requests && (cursor == "p=1" || (cursor == "offset=0" && "illusts" in uri.path))
            requests += key
            val body = when {
                failed -> "{}"
                rank -> """{"contents":[{"illust_id":"${if (cursor == "p=3") 2 else 1}"}]}"""
                else -> """{"body":{"works":[{"id":"${if (cursor == "offset=48") 2 else 1}"}]}}"""
            }.toByteArray()
            exchange.sendResponseHeaders(if (failed) 429 else 200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val api = PixivApi(baseUrl = "http://127.0.0.1:${server.address.port}", clockMillis = { clock })
            val cache = HomeFeedCache(InMemoryKeyValueStore())
            val vm = HomeViewModel(api, cache, "1", coroutineScopeOverride = this) { feed("1") }
            val parent = coroutineContext[Job]!!
            suspend fun drain() {
                val pending = parent.children.toList()
                withTimeout(5000) { pending.joinAll() }
            }
            val key = RankingBucketKey(1)
            vm.ensureLoaded("1")
            drain()
            vm.ensureRankingTab(1)
            drain()
            assertTrue(key in vm.rankingErrors.value)
            clock += 120_000
            repeat(4) { vm.ensureRankingTab(1) }
            drain()
            assertEquals(1, requests.size)
            vm.ensureRankingTab(1, forceRetry = true)
            drain()
            repeat(2) { vm.loadMoreRanking(1).also { drain() } }
            assertEquals(listOf("1", "2"), vm.rankingBuckets.value.getValue(key).map { it.id })
            assertEquals(listOf("p=1", "p=1", "p=2", "p=3"), requests.map { it.substringAfter('?') })
            vm.ensureBookmarksTab(false, "1")
            drain()
            assertTrue(false in vm.bookmarkErrors.value)
            val afterFailure = requests.size
            clock += 120_000
            repeat(4) { vm.ensureBookmarksTab(false, "1") }
            drain()
            assertEquals(afterFailure, requests.size)
            vm.ensureBookmarksTab(false, "1", forceRetry = true)
            drain()
            repeat(2) { vm.loadMore(HOME_SECTION_BOOKMARKS, 0).also { drain() } }
            assertEquals(listOf("1", "2"), vm.bookmarkBuckets.value.getValue(false).artworks.map { it.id })
        } finally {
            server.stop(0)
        }
    }

    private var clock = 1_000_000L
}
