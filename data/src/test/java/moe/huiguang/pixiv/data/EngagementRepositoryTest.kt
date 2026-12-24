package moe.huiguang.pixiv.data

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.repo.EngagementEvent
import moe.huiguang.pixiv.data.repo.EngagementKind
import moe.huiguang.pixiv.data.repo.EngagementRepository
import moe.huiguang.pixiv.data.store.FavoriteEntry
import moe.huiguang.pixiv.data.store.FavoriteStore
import moe.huiguang.pixiv.data.store.InMemoryKeyValueStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger

class EngagementRepositoryTest {

    private lateinit var server: HttpServer
    private var baseUrl = ""
    private var failNext = false
    private val touchHits = AtomicInteger()
    private val privatePages = AtomicInteger()
    @Volatile
    private var lastTouchBody = ""
    @Volatile
    private var lastBookmarkBody = ""
    @Volatile
    private var lastEditRestrictBody = ""

    @Before
    fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val path = exchange.requestURI.path
            val bodyText = exchange.requestBody.readBytes().toString(Charsets.UTF_8)
            val (code, body) = when (path) {
                "/ajax/user/123/following" -> {
                    privatePages.incrementAndGet()
                    val users = if (exchange.requestURI.query.contains("rest=hide")) {
                        if (exchange.requestURI.query.contains("offset=0&")) 1..30 else 31..34
                    } else IntRange.EMPTY
                    200 to """{"body":{"users":[${users.joinToString { """{"userId":"$it"}""" }}]}}"""
                }
                "/" -> 200 to """<meta name="global-data" id="meta-global-data" content="{&quot;token&quot;:&quot;0123456789abcdef0123456789abcdef&quot;}">"""
                "/touch/ajax_api/ajax_api.php" -> {
                    lastTouchBody = bodyText
                    touchHits.incrementAndGet()
                    if (failNext) 500 to "error" else 200 to """{"isSucceed":true}"""
                }
                "/ajax/illusts/bookmarks/add" -> {
                    lastBookmarkBody = bodyText
                    if (failNext) 500 to "error" else 200 to """{"error":false,"body":{"last_bookmark_id":"55501"}}"""
                }
                "/ajax/illusts/bookmarks/edit_restrict" -> {
                    lastEditRestrictBody = bodyText
                    if (failNext) 500 to "error" else 200 to """{"error":false,"body":[]}"""
                }
                "/ajax/illusts/bookmarks/delete" ->
                    if (failNext) 500 to "error" else 200 to """{"error":false,"body":[]}"""
                else -> 404 to "{}"
            }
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

    private fun repo(
        defaultPrivateFollow: Boolean = false,
        defaultPrivateBookmark: Boolean = false,
        account: () -> String? = { null },
    ): EngagementRepository {
        val api = PixivApi(baseUrl = baseUrl, cookieProvider = { "PHPSESSID=123_ok" })
        val fav = FavoriteStore(InMemoryKeyValueStore())
        return EngagementRepository(
            api = api,
            favorites = fav,
            minGapMs = 0L,
            cooldownMs = 100L,
            defaultPrivateFollowProvider = { defaultPrivateFollow },
            defaultPrivateBookmarkProvider = { defaultPrivateBookmark },
            accountIdProvider = account,
        )
    }

    @Test
    fun `resolve private follows across pages and keep account and list changes isolated`() = runBlocking {
        var owner = "123"
        val r = repo(account = { owner })
        r.syncFollow("33", true)
        r.syncFollow("90", true)
        kotlinx.coroutines.withTimeout(5000) { r.followedPrivate.first { it.size == 2 } }
        assertEquals(true, r.followPrivacyOf("33"))
        assertEquals(false, r.followPrivacyOf("90"))
        assertEquals(2, privatePages.get())
        r.syncFollowingPage("999", listOf("33"), false)
        assertEquals(true, r.followPrivacyOf("33"))
        r.syncFollowingPage(owner, listOf("33"), false)
        r.syncFollow("33", true)
        assertEquals(false, r.followPrivacyOf("33"))
        r.syncFollow("33", false)
        assertEquals(null, r.followPrivacyOf("33"))
        owner = "456"
        r.clear()
        r.syncFollowingPage("123", listOf("33"), true)
        assertTrue(r.followedPrivate.value.isEmpty())
        assertFalse(r.isFollowed("33"))
    }

    @Test
    fun `optimistic follow succeeds and keeps state`() = runBlocking {
        val r = repo()
        val ev = async { r.events.first() }
        r.toggleFollow("42")
        assertTrue(r.isFollowed("42"))
        val event = ev.await()
        assertTrue(event is EngagementEvent.Succeeded && event.active)
        assertTrue(r.isFollowed("42"))
    }

    @Test
    fun `bookmark failure rolls back optimistic state`() = runBlocking {
        failNext = true
        val r = repo()
        val ev = async { r.events.first() }
        r.toggleBookmark(
            FavoriteEntry(
                id = "777",
                title = "art",
                thumbUrl = "",
                userName = "u",
                userId = "42",
                kind = "illust",
                savedAt = 1L,
            ),
        )
        assertTrue(r.isBookmarked("777", novel = false))
        val event = ev.await()
        assertTrue(event is EngagementEvent.Failed && event.kind == EngagementKind.ILLUST)
        assertFalse(r.isBookmarked("777", novel = false))
    }

    @Test
    fun `rapid taps coalesce to final state`() = runBlocking {
        val r = repo()
        // 3 rapid toggles: false -> true -> false -> true
        r.toggleFollow("99")
        r.toggleFollow("99")
        r.toggleFollow("99")
        delay(400)
        assertTrue(r.isFollowed("99"))
        assertTrue(touchHits.get() <= 2)
        assertEquals(true, r.followedAuthors.value["99"])
    }

    @Test
    fun `clear drops pending queued writes`() = runBlocking {
        val api = PixivApi(baseUrl = baseUrl, cookieProvider = { "PHPSESSID=123_ok" })
        val fav = FavoriteStore(InMemoryKeyValueStore())
        val r = EngagementRepository(api = api, favorites = fav, minGapMs = 150L, cooldownMs = 100L)
        r.toggleFollow("88")
        r.clear()
        delay(300)
        assertEquals(0, touchHits.get())
        assertFalse(r.isFollowed("88"))
    }

    @Test
    fun `ensureBookmarked and ensureFollowed are idempotent and flag auto download`() = runBlocking {
        val r = repo()
        val entry = FavoriteEntry(
            id = "777",
            title = "art",
            thumbUrl = "",
            userName = "Artist42",
            userId = "42",
            kind = "illust",
            savedAt = 1L,
        )
        val firstEvent = async { r.events.first() }
        r.ensureBookmarked(entry, fromAutoDownload = true)
        val ev1 = firstEvent.await()
        assertTrue(ev1 is EngagementEvent.Succeeded)
        ev1 as EngagementEvent.Succeeded
        assertTrue(ev1.active)
        assertEquals("42", ev1.userId)
        assertTrue(ev1.fromAutoDownload)

        val secondEvent = async { r.events.first() }
        r.ensureFollowed("42")
        val ev2 = secondEvent.await()
        assertTrue(ev2 is EngagementEvent.Succeeded && ev2.kind == EngagementKind.FOLLOW && ev2.active)

        val hitsBeforeDuplicate = touchHits.get()
        r.ensureFollowed("42")
        r.ensureBookmarked(entry, fromAutoDownload = false)
        delay(200)
        assertEquals(hitsBeforeDuplicate, touchHits.get())
    }

    @Test
    fun `privacy automation providers apply private follow and bookmark restrict flags`() = runBlocking {
        val r = repo(defaultPrivateFollow = true, defaultPrivateBookmark = true)
        val entry = FavoriteEntry(
            id = "777",
            title = "art",
            thumbUrl = "",
            userName = "Artist42",
            userId = "42",
            kind = "illust",
            savedAt = 1L,
        )
        val ev1 = async { r.events.first() }
        r.toggleFollow("42")
        assertTrue(ev1.await() is EngagementEvent.Succeeded)
        assertTrue(
            Regex("""name="restrict"[\r\n]+1""").containsMatchIn(lastTouchBody),
        )

        val ev2 = async { r.events.first() }
        r.toggleBookmark(entry)
        assertTrue(ev2.await() is EngagementEvent.Succeeded)
        assertTrue(lastBookmarkBody.contains("\"restrict\":1"))
    }

    @Test
    fun `followWithVisibility and bookmarkWithVisibility switch public and private states`() = runBlocking {
        val r = repo()
        val entry = FavoriteEntry(
            id = "777",
            title = "art",
            thumbUrl = "",
            userName = "Artist42",
            userId = "42",
            kind = "illust",
            savedAt = 1L,
        )

        val evFollowPriv = async { r.events.first() }
        r.followWithVisibility("42", makePrivate = true)
        assertTrue(evFollowPriv.await() is EngagementEvent.Succeeded)
        assertTrue(r.isFollowed("42"))
        assertEquals(true, r.followPrivacyOf("42"))
        assertTrue(Regex("""name="restrict"[\r\n]+1""").containsMatchIn(lastTouchBody))

        val evFollowPub = async { r.events.first() }
        r.followWithVisibility("42", makePrivate = false)
        assertTrue(evFollowPub.await() is EngagementEvent.Succeeded)
        assertEquals(false, r.followPrivacyOf("42"))
        assertTrue(Regex("""name="restrict"[\r\n]+0""").containsMatchIn(lastTouchBody))

        val evBmPub = async { r.events.first() }
        r.bookmarkWithVisibility(entry, makePrivate = false)
        assertTrue(evBmPub.await() is EngagementEvent.Succeeded)
        assertTrue(r.isBookmarked("777", novel = false))
        assertEquals(false, r.bookmarkPrivacyOf("777", novel = false))
        assertTrue(lastBookmarkBody.contains("\"restrict\":0"))

        val evBmPriv = async { r.events.first() }
        r.bookmarkWithVisibility(entry, makePrivate = true)
        assertTrue(evBmPriv.await() is EngagementEvent.Succeeded)
        assertEquals(true, r.bookmarkPrivacyOf("777", novel = false))
        assertTrue(lastEditRestrictBody.contains("\"private\""))
    }

    @Test
    fun `toggleBookmark with fallbackBookmarked true unbookmarks uncached listing items`() = runBlocking {
        val r = repo()
        val entry = FavoriteEntry(
            id = "888",
            title = "Already Bookmarked",
            thumbUrl = "thumb",
            userName = "Artist",
            userId = "42",
            kind = "illust",
            savedAt = 1L,
        )
        val ev = async { r.events.first() }
        r.toggleBookmark(entry, fallbackBookmarked = true)
        assertFalse(r.isBookmarked("888", novel = false))
        val event = ev.await()
        assertTrue(event is EngagementEvent.Succeeded && !event.active)
        assertFalse(r.isBookmarked("888", novel = false))
    }
}
