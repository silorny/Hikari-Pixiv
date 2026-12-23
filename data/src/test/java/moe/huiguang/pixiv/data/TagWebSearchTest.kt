package moe.huiguang.pixiv.data

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlinx.coroutines.runBlocking
import moe.huiguang.pixiv.data.net.TagWebSearch
import moe.huiguang.pixiv.data.net.TranslationConfig
import moe.huiguang.pixiv.data.net.TranslationService
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TagWebSearchTest {
    @Test
    fun `public lookup checks alias and target language instead of accepting the first search result`() {
        val body = """{"search":[
            {"id":"Q1","match":{"text":"Blue Sky 2"},"display":{"label":{"value":"蓝天2","language":"zh"}}},
            {"id":"Q2","match":{"text":"Blue Sky"},"display":{"label":{"value":"青空","language":"ja"}}},
            {"id":"Q3","match":{"text":"Blue Sky"},"display":{"label":{"value":"藍天","language":"zh-tw"}}}
        ]}"""
        val item = TagWebSearch.entities(body, "BLUE_SKY", "zh-TW").single().suggestion()
        assertEquals("藍天", item.name)
        assertEquals("https://www.wikidata.org/wiki/Q3", item.sourceUrl)
        assertTrue(TagWebSearch.entities(body, "SKY", "zh-TW").isEmpty())
    }

    @Test
    fun `web lookup requires search evidence and does not save the candidate`() = runBlocking {
        var payload = JSONObject()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/responses") { exchange ->
            payload = JSONObject(exchange.requestBody.bufferedReader().readText())
            val answer = """{"output":[
                {"type":"web_search_call","status":"completed","action":{"sources":[{"url":"https://example.org/title"}]}},
                {"type":"message","content":[{"type":"output_text","text":"星空\n[1]"}]}
            ]}""".toByteArray()
            exchange.sendResponseHeaders(200, answer.size.toLong())
            exchange.responseBody.use { it.write(answer) }
        }
        server.start()
        try {
            val config = TranslationConfig(
                llmBaseUrl = "http://127.0.0.1:${server.address.port}/v1/chat/completions",
                llmApiKey = "test-only", llmModel = "test",
            )
            val service = TranslationService(allowLoopbackForTest = true)
            val result = service.searchTagName("STARRY_SKY", config, "zh-HK")
            assertEquals("星空", result.name)
            assertEquals("example.org", result.sourceHost)
            assertEquals("web_search", payload.getJSONArray("tools").getJSONObject(0).getString("type"))
            assertEquals("required", payload.getString("tool_choice"))
            assertTrue(payload.getString("instructions").contains("Traditional Chinese"))
            assertEquals(null, service.tagEdits.get("STARRY_SKY", "zh-TW"))
            assertEquals(0, service.cacheStats().entryCount)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `reject ordinary replies and invalid source links even when the model claims to have searched`() {
        val plain = """{"choices":[{"message":{"content":"星空"}}]}"""
        val chat = """{"choices":[{"message":{"content":"星空","annotations":[{"type":"url_citation","url_citation":{"url":"https://example.org/"}}]}}]}"""
        assertEquals("星空", TagWebSearch.parse(chat, "Starry_Sky").name)
        for (invalid in listOf(plain, chat.replace("https://", "javascript:"), chat.replace("星空", "UNKNOWN"),
            chat.replace("星空", "STARRY SKY"), chat.replace("星空", "這則訊息中沒有可供翻譯的正文內容"))) {
            assertTrue(runCatching { TagWebSearch.parse(invalid, "Starry_Sky") }.isFailure)
        }
    }

    @Test
    fun `public lookup detects arabic tags and passes target language to wikidata`() {
        val url = TagWebSearch.entityUrl("السماء الزرقاء", "ar")
        assertEquals("ar", url.queryParameter("language"))
        assertEquals("ar", url.queryParameter("uselang"))
    }
}
