package moe.huiguang.pixiv.data

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import moe.huiguang.pixiv.data.model.CommentEmoji
import moe.huiguang.pixiv.data.model.CommentStamp
import moe.huiguang.pixiv.data.model.CommentWriteResult
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.net.PixivException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.util.concurrent.CopyOnWriteArrayList

class CommentsApiHttpTest {
    private val requests = CopyOnWriteArrayList<String>()
    private val forms = CopyOnWriteArrayList<Map<String, String>>()

    private fun withApi(
        respond: (HttpExchange) -> Unit,
        loggedIn: Boolean = true,
        userId: () -> String? = { "7" },
        test: suspend (PixivApi) -> Unit,
    ) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { exchange ->
                requests += "${exchange.requestMethod} ${exchange.requestURI}"
                if (exchange.requestMethod == "POST") {
                    val body = exchange.requestBody.bufferedReader().use { it.readText() }
                    forms += body.split('&').associate {
                        it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8")
                    }
                }
                exchange.use { respond(it) }
            }
            start()
        }
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val api = PixivApi(
                baseUrl = base, appApiBaseUrl = base, cookieProvider = { null },
                oauthTokenProvider = { if (loggedIn) "token" else null },
                oauthRefreshTokenProvider = { null }, oauthExpiresAtProvider = { Long.MAX_VALUE },
                oauthUserIdProvider = userId, clockMillis = { 1_765_324_800_000L },
            )
            runBlocking { test(api) }
        } finally {
            server.stop(0)
        }
    }

    private fun HttpExchange.reply(body: String, code: Int = 200) {
        val bytes = body.toByteArray()
        sendResponseHeaders(code, if (code == 204) -1 else bytes.size.toLong())
        if (code != 204) responseBody.use { it.write(bytes) }
    }

    @Test
    fun `illustrations parse authors stamps and next offset without forwarding extra query parameters`() = withApi({
        if (it.requestURI.query.contains("offset=2")) {
            it.reply("""{"comments":[],"next_url":null}""")
        } else {
            it.reply("""{
                "total_comments": 2,
                "comments": [
                  {"id":1,"comment":"第一条","user":{"id":"7","name":"我","profile_image_urls":{"medium":"https://i.pximg.net/avatar.png"}},"has_replies":true},
                  {"id":2,"comment":null,"user":{"id":8,"name":"他"},"stamp":{"stamp_url":"https://s.pximg.net/test.jpg"},"parent_comment":{"id":1,"user":{"id":7,"name":"我"}}}
                ],
                "next_url":"https://app-api.pixiv.net/v3/illust/comments?illust_id=42&offset=2&unused=1"
            }""")
        }
    }) { api ->
        val first = api.comments("42")
        assertEquals(2, first.total)
        assertEquals(listOf("1", "2"), first.comments.map { it.id })
        assertTrue(first.comments.first().isOwn)
        assertTrue(first.comments.first().hasReplies)
        assertEquals("https://i.pximg.net/avatar.png", first.comments.first().user.avatarUrl)
        val second = first.comments.last()
        assertFalse(second.isOwn)
        assertEquals("1", second.parentCommentId)
        assertEquals("我", second.parentUser?.name)
        assertEquals("", second.text)
        assertEquals("https://s.pximg.net/test.jpg", second.stampUrl)
        val last = api.comments("42", nextCursor = first.nextCursor)
        assertTrue(last.comments.isEmpty())
        assertNull(last.nextCursor)
        assertNull(last.total)
        assertEquals(listOf(
            "GET /v3/illust/comments?illust_id=42&include_total_comments=true",
            "GET /v3/illust/comments?illust_id=42&include_total_comments=true&offset=2",
        ), requests)
    }

    @Test
    fun `single page root comments infer total when server omits total_comments`() = withApi({
        when (requests.size) {
            1 -> it.reply("""{"comments":[{"id":1,"comment":"a"},{"id":2,"comment":"b"}],"next_url":null}""")
            else -> it.reply("""{"comments":[{"id":3,"comment":"reply"}],"next_url":null}""")
        }
    }) { api ->
        assertEquals(2, api.comments("42").total)
        assertNull(api.comments("42", parentCommentId = "1").total)
    }

    @Test
    fun `novels and illustrations load replies from the requested thread and stop on repeating offsets`() = withApi({
        val path = it.requestURI.path
        it.reply("""{"comments":[{"id":123,"comment":"回复","user":{"id":9}}],"next_url":"$path?comment_id=8&offset=4"}""")
    }) { api ->
        api.comments("42", novel = true)
        for (novel in listOf(false, true)) {
            val page = api.comments("42", novel, parentCommentId = "8")
            assertEquals("8", page.comments.single().parentCommentId)
            assertNull(api.comments("42", novel, page.nextCursor, "8").nextCursor)
        }
        assertEquals(listOf(
            "GET /v3/novel/comments?novel_id=42&include_total_comments=true",
            "GET /v2/illust/comment/replies?comment_id=8", "GET /v2/illust/comment/replies?comment_id=8&offset=4",
            "GET /v2/novel/comment/replies?comment_id=8", "GET /v2/novel/comment/replies?comment_id=8&offset=4",
        ), requests)
    }

    @Test
    fun `unexpected host path target and ambiguous cursors never trigger a followup`() = withApi({
        it.reply("""{"comments":[{"id":1}],"next_url":"https://other.example/v3/illust/comments?illust_id=42&offset=1"}""")
    }) { api ->
        assertNull(api.comments("42").nextCursor)
        for (bad in listOf(
            "https://other.example/v3/illust/comments?illust_id=42&offset=1",
            "/v1/user/detail?illust_id=42&offset=1", "/v3/illust/comments?illust_id=21&offset=1",
            "/v3/illust/comments?illust_id=42&offset=2&offset=3", "/v3/illust/comments?illust_id=42&offset=0",
        )) {
            assertEquals(400, (runCatching { api.comments("42", nextCursor = bad) }.exceptionOrNull() as PixivException).code)
        }
        assertEquals(1, requests.size)
    }

    @Test
    fun `invalid responses and rate limits are not empty comment pages`() = withApi({
        val payload = listOf("not-json", "{}", """{"comments":[],"error":{}}""", """{"comments":[{}]}""")
        if (requests.size <= payload.size) it.reply(payload[requests.size - 1]) else {
            it.responseHeaders.add("Retry-After", "30")
            it.reply("{}", 429)
        }
    }) { api ->
        repeat(4) { assertTrue(runCatching { api.comments("42") }.exceptionOrNull() is PixivException) }
        assertEquals(429, (runCatching { api.comments("42") }.exceptionOrNull() as PixivException).code)
        assertEquals(5, requests.size)
    }

    @Test
    fun `guest and stale account writes never reach the network`() = withApi({ it.reply("{}") }, loggedIn = false) { api ->
        assertEquals(401, (runCatching { api.comments("42") }.exceptionOrNull() as PixivException).code)
        assertEquals(401, (runCatching { api.commentStamps() }.exceptionOrNull() as PixivException).code)
        assertEquals(401, (api.addComment("42", "test") as CommentWriteResult.Failure).code)
        assertEquals(401, (api.deleteComment("42", "8") as CommentWriteResult.Failure).code)
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `wrong account invalid reply id and blank text are rejected before sending`() = withApi({ it.reply("{}") }) { api ->
        assertEquals(401, (api.addComment("42", "text", expectedUserId = "8") as CommentWriteResult.Failure).code)
        assertEquals(401, (api.deleteComment("42", "8", expectedUserId = "8") as CommentWriteResult.Failure).code)
        assertTrue(api.addComment("42", "text", parentCommentId = "-1") is CommentWriteResult.Failure)
        assertTrue(api.addComment("42", "  ") is CommentWriteResult.Failure)
        assertEquals(CommentWriteResult.Failure(401), api.addComment("42", "", stampId = 3, expectedUserId = "8"))
        assertEquals(CommentWriteResult.Failure(400), api.addComment("42", "", stampId = 0))
        assertEquals(CommentWriteResult.Failure(400), api.addComment("42", "text", stampId = -3))
        assertEquals(CommentWriteResult.Failure(400), api.addComment("42", "🐱".repeat(141)))
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `stamp catalogue keeps server order filters invalid rows and caches valid responses`() = withApi({
        it.reply("""{"stamps":[
            {"stamp_id":304,"stamp_url":"https://s.pximg.net/304.jpg"},
            {"stamp_id":304,"stamp_url":"https://s.pximg.net/304-alt.jpg"},
            {"stamp_id":0,"stamp_url":"https://s.pximg.net/0.jpg"},
            {"stamp_id":9,"stamp_url":"https://s.pximg.net.example.org/9.jpg"},
            {"stamp_id":"301","stamp_url":"https://i.pximg.net/301.png"}
        ]}""")
    }) { api ->
        val expected = listOf(
            CommentStamp(304, "https://s.pximg.net/304.jpg"),
            CommentStamp(301, "https://i.pximg.net/301.png"),
        )
        assertEquals(expected, api.commentStamps())
        assertEquals(expected, api.commentStamps())
        assertEquals(listOf("GET /v1/stamps"), requests)
    }

    @Test
    fun `comment emoji and stamp catalogs persist across PixivApi instances`() {
        val tempFile = File.createTempFile("comment_assets_cache_test", ".json")
        tempFile.deleteOnExit()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { exchange ->
                requests += "${exchange.requestMethod} ${exchange.requestURI}"
                exchange.use {
                    if (it.requestURI.path == "/v1/stamps") {
                        it.reply("""{"stamps":[{"stamp_id":304,"stamp_url":"https://s.pximg.net/common/images/stamp/304.png"}]}""")
                    } else {
                        it.reply("""{"emoji_definitions":[{"slug":"(normal)","image_url_medium":"https://s.pximg.net/common/images/emoji/101.png"}]}""")
                    }
                }
            }
            start()
        }
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val first = PixivApi(
                baseUrl = base, appApiBaseUrl = base, cookieProvider = { null },
                oauthTokenProvider = { "token" }, oauthRefreshTokenProvider = { null },
                oauthExpiresAtProvider = { Long.MAX_VALUE }, oauthUserIdProvider = { "7" },
                clockMillis = { 1_765_324_800_000L }, commentAssetsCacheFile = tempFile,
            )
            runBlocking {
                assertEquals(1, first.commentStamps().size)
                assertEquals(1, first.commentEmojis().size)
            }
            val second = PixivApi(
                baseUrl = base, appApiBaseUrl = base, cookieProvider = { null },
                oauthTokenProvider = { "token" }, oauthRefreshTokenProvider = { null },
                oauthExpiresAtProvider = { Long.MAX_VALUE }, oauthUserIdProvider = { "7" },
                clockMillis = { 1_765_324_801_000L }, commentAssetsCacheFile = tempFile,
            )
            runBlocking {
                assertEquals(listOf(CommentStamp(304, "https://s.pximg.net/common/images/stamp/304.png")), second.commentStamps())
                assertEquals(listOf(CommentEmoji("(normal)", "https://s.pximg.net/common/images/emoji/101.png")), second.commentEmojis())
            }
            assertEquals(listOf("GET /v1/stamps", "GET /v1/emoji"), requests)
        } finally {
            server.stop(0)
            tempFile.delete()
        }
    }

    @Test
    fun `a bad stamp catalogue is not reported as an empty selection`() = withApi({
        when (requests.size) {
            1 -> it.reply("""{"stamps":[]}""")
            2 -> it.reply("""{"stamps":[{}]}""")
            3 -> it.reply("""{"error":{},"stamps":[]}""")
            else -> it.reply("{}", 403)
        }
    }) { api ->
        assertTrue(api.commentStamps().isEmpty())
        repeat(2) { assertTrue(runCatching { api.commentStamps() }.exceptionOrNull() is PixivException) }
        assertEquals(403, (runCatching { api.commentStamps() }.exceptionOrNull() as PixivException).code)
    }

    @Test
    fun `emoji catalogue normalizes slugs filters external hosts and caches valid responses`() = withApi({
        it.reply("""{"emoji_definitions":[
            {"slug":"(normal)","image_url_medium":"https://s.pximg.net/common/images/emoji/101.png"},
            {"slug":"normal","image_url_medium":"https://s.pximg.net/common/images/emoji/dup.png"},
            {"slug":"surprise","image_urls":{"medium":"https://i.pximg.net/common/images/emoji/102.png"}},
            {"slug":"bad host","image_url_medium":"https://s.pximg.net/103.png"},
            {"slug":"evil","image_url_medium":"https://s.pximg.net.example.org/104.png"}
        ]}""")
    }) { api ->
        val expected = listOf(
            CommentEmoji("(normal)", "https://s.pximg.net/common/images/emoji/101.png"),
            CommentEmoji("(surprise)", "https://i.pximg.net/common/images/emoji/102.png"),
        )
        assertEquals(expected, api.commentEmojis())
        assertEquals(expected, api.commentEmojis())
        assertEquals(listOf("GET /v1/emoji"), requests)
    }

    @Test
    fun `a malformed emoji catalogue fails instead of returning empty`() = withApi({
        when (requests.size) {
            1 -> it.reply("""{"emoji_definitions":[]}""")
            2 -> it.reply("""{"emoji_definitions":[{}]}""")
            else -> it.reply("""{"error":{},"emoji_definitions":[]}""")
        }
    }) { api ->
        assertTrue(api.commentEmojis().isEmpty())
        repeat(2) { assertTrue(runCatching { api.commentEmojis() }.exceptionOrNull() is PixivException) }
    }

    @Test
    fun `stamp only comments and text with sticker replies use the correct work and parent IDs`() = withApi({
        if (it.requestURI.path == "/v1/illust/comment/add") {
            it.reply("""{"comment":{"id":6,"stamp":{"stamp_id":301,"stamp_url":"https://s.pximg.net/301.png"},"user":{"id":7}}}""")
        } else {
            it.reply("""{"comment_id":7}""")
        }
    }) { api ->
        val post = api.addComment("42", " ", stampId = 301, expectedUserId = "7") as CommentWriteResult.Success
        assertEquals(301, post.comment?.stampId)
        assertEquals("https://s.pximg.net/301.png", post.comment?.stampUrl)
        val text = "🐱".repeat(140)
        assertEquals(CommentWriteResult.Success(), api.addComment("44", text, novel = true, parentCommentId = "9", stampId = 303))
        assertEquals(listOf("POST /v1/illust/comment/add", "POST /v1/novel/comment/add"), requests)
        assertEquals(listOf(
            mapOf("illust_id" to "42", "comment" to "", "stamp_id" to "301"),
            mapOf("novel_id" to "44", "comment" to text, "stamp_id" to "303", "parent_comment_id" to "9"),
        ), forms)
    }

    @Test
    fun `comment forms distinguish posts replies and deletes for both work kinds`() = withApi({
        when (it.requestURI.path) {
            "/v1/illust/comment/add" -> it.reply("""{"comment":{"id":3,"comment":"新评论","user":{"id":7,"name":"我"}}}""")
            "/v1/novel/comment/add" -> it.reply("""{"comment_id":4}""")
            else -> it.reply("", 204)
        }
    }) { api ->
        val added = api.addComment("42", "新评论", parentCommentId = "1", expectedUserId = "7") as CommentWriteResult.Success
        assertEquals("3", added.comment?.id)
        assertEquals("1", added.comment?.parentCommentId)
        assertTrue(api.deleteComment("42", "3") is CommentWriteResult.Success)
        assertEquals(CommentWriteResult.Success(), api.addComment("42", "a + b & 夕", novel = true))
        assertTrue(api.deleteComment("42", "4", true) is CommentWriteResult.Success)
        assertEquals(listOf(
            "POST /v1/illust/comment/add", "POST /v1/illust/comment/delete",
            "POST /v1/novel/comment/add", "POST /v1/novel/comment/delete",
        ), requests)
        assertEquals(listOf(
            mapOf("illust_id" to "42", "comment" to "新评论", "parent_comment_id" to "1"), mapOf("comment_id" to "3"),
            mapOf("novel_id" to "42", "comment" to "a + b & 夕"), mapOf("comment_id" to "4"),
        ), forms)
    }

    @Test
    fun `rejections do not leak bodies and 429 cools down later calls`() = withApi({
        val code = listOf(403, 404, 200, 429)[requests.size - 1]
        it.responseHeaders.add("Retry-After", "10")
        it.reply("""{"error":{"message":"private"}}""", code)
    }) { api ->
        assertEquals(CommentWriteResult.Failure(403), api.deleteComment("42", "3"))
        assertEquals(CommentWriteResult.Failure(404), api.deleteComment("42", "3"))
        assertTrue(api.addComment("42", "test") is CommentWriteResult.Failure)
        assertEquals(CommentWriteResult.RateLimited(10), api.addComment("42", "test"))
        assertTrue(api.addComment("42", "test") is CommentWriteResult.RateLimited)
        assertEquals(4, requests.size)
    }

    @Test
    fun `uncertain 503 redirect disconnect and malformed acknowledgements are never replayed`() = withApi({
        when (requests.size) {
            1 -> { it.responseHeaders.add("Retry-After", "0"); it.reply("{}", 503) }
            2 -> { it.responseHeaders.add("Location", "/elsewhere"); it.reply("{}", 307) }
            3 -> it.close()
            4 -> it.reply("{}")
            else -> it.reply("malformed")
        }
    }) { api ->
        repeat(5) { attempt ->
            assertEquals(CommentWriteResult.Unknown, api.addComment("42", "test"))
            assertEquals(attempt + 1, requests.size)
        }
    }

    @Test
    fun `comment protections leave follow server error retries unchanged`() = withApi({
        it.reply("{}", if (requests.size == 1) 503 else 200)
    }) { api ->
        assertTrue(api.followUser("9"))
        assertEquals(2, requests.size)
    }

    @Test
    fun `disabled comments are parsed from detail, comments feed, error payloads and writes`() = withApi({
        when (it.requestURI.path) {
            "/v1/illust/detail" -> it.reply(
                """{"illust":{"id":101,"title":"Closed","type":"illust","image_urls":{"square_medium":"https://i.pximg.net/s.jpg","medium":"https://i.pximg.net/m.jpg","large":"https://i.pximg.net/l.jpg"},"user":{"id":11,"name":"pixiv"},"width":100,"height":100,"page_count":1,"tags":[],"total_view":10,"total_bookmarks":1,"x_restrict":0,"comment_access_control":1}}""",
            )
            "/v2/novel/detail" -> it.reply(
                """{"novel":{"id":99,"title":"Closed novel","image_urls":{"medium":"https://i.pximg.net/m.jpg"},"user":{"id":11,"name":"pixiv"},"tags":[],"text_length":100,"total_view":10,"total_bookmarks":1,"x_restrict":0,"comment_access_control":1}}""",
            )
            "/v3/illust/comments" -> if (it.requestURI.query.contains("illust_id=101")) {
                it.reply(
                    """{"comments":[{"id":1,"comment":"old","user":{"id":8,"name":"Reader"}}],"next_url":null,"comment_access_control":1}""",
                )
            } else {
                it.reply("""{"error":{"user_message":"この作品はコメントを受け付けていません。"}}""", 403)
            }
            "/v3/novel/comments" -> it.reply("""{"comments":[],"next_url":null,"comment_access_control":1}""")
            "/v1/illust/comment/add" -> it.reply("""{"error":{"message":"Comments are turned off for this work."}}""", 400)
            else -> it.reply("{}", 404)
        }
    }) { api ->
        assertTrue(api.illust("101")!!.commentsDisabled)
        assertTrue(api.novel("99")!!.commentsDisabled)

        val closedWithHistory = api.comments("101")
        assertTrue(closedWithHistory.commentsDisabled)
        assertEquals(listOf("1"), closedWithHistory.comments.map { it.id })

        val closedByError = api.comments("100")
        assertTrue(closedByError.commentsDisabled)
        assertTrue(closedByError.comments.isEmpty())

        val closedNovel = api.comments("99", novel = true)
        assertTrue(closedNovel.commentsDisabled)
        assertTrue(closedNovel.comments.isEmpty())

        assertEquals(CommentWriteResult.Disabled, api.addComment("101", "hi"))
    }

    @Test
    fun `web ajax commentOff marks illust and novel as commentsDisabled`() = withApi({
        when (it.requestURI.path) {
            "/ajax/illust/55" -> it.reply(
                """{"error":false,"body":{"id":"55","title":"Closed web","userId":"1","userName":"A","urls":{"thumb":"t","small":"s","regular":"r","original":"o"},"pageCount":1,"illustType":0,"xRestrict":0,"width":10,"height":10,"tags":{"tags":[]},"bookmarkCount":0,"likeCount":0,"viewCount":0,"createDate":"","commentOff":1}}""",
            )
            "/ajax/novel/66" -> it.reply(
                """{"error":false,"body":{"id":"66","title":"Closed web novel","userId":"1","userName":"A","coverUrl":"c","description":"","content":"hello","tags":{"tags":[]},"xRestrict":0,"characterCount":5,"readingTime":1,"bookmarkCount":0,"likeCount":0,"viewCount":0,"createDate":"","commentOff":1}}""",
            )
            else -> it.reply("{}", 404)
        }
    }, loggedIn = false) { api ->
        assertTrue(api.illust("55")!!.commentsDisabled)
        assertTrue(api.novel("66")!!.commentsDisabled)
    }

    @Test
    fun `missing total_comments with has_replies stays null and detail commentTotalCount returns authoritative count`() = withApi({
        when (it.requestURI.path) {
            "/v3/illust/comments" -> it.reply(
                """{"comments":[{"id":1,"comment":"root","has_replies":true},{"id":2,"comment":"second","has_replies":false}],"next_url":null}""",
            )
            "/v1/illust/detail" -> it.reply(
                """{"illust":{"id":42,"title":"t","type":"illust","total_comments":5,"user":{"id":1,"name":"A"}}}""",
            )
            "/v2/novel/detail" -> it.reply(
                """{"novel":{"id":77,"title":"n","total_comments":9,"user":{"id":1,"name":"A"}}}""",
            )
            else -> it.reply("{}", 404)
        }
    }) { api ->
        val page = api.comments("42")
        assertNull(page.total)
        assertEquals(5, api.commentTotalCount("42", novel = false))
        assertEquals(9, api.commentTotalCount("77", novel = true))
    }
}
