package moe.huiguang.pixiv.data

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import okio.buffer
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.ResponseBody.Companion.toResponseBody
import moe.huiguang.pixiv.data.net.LocalNetworkPermissionRequiredException
import moe.huiguang.pixiv.data.net.TranslationConfig
import moe.huiguang.pixiv.data.net.TranslationException
import moe.huiguang.pixiv.data.net.isLocalNetworkPermissionRequired
import moe.huiguang.pixiv.data.net.TranslationProvider
import moe.huiguang.pixiv.data.net.TranslationService
import moe.huiguang.pixiv.data.net.TranslationScope
import moe.huiguang.pixiv.data.net.TranslationTargetLanguage
import moe.huiguang.pixiv.data.store.InMemoryKeyValueStore
import moe.huiguang.pixiv.data.store.TagNameEdits
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger

class TranslationServiceTest {
    @Test
    fun `comments treat questions as source, reject missing prose replies and isolate title cache`() = runBlocking {
        val prompts = mutableListOf<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/chat/completions") { ex ->
                val messages = JSONObject(ex.requestBody.bufferedReader().readText()).getJSONArray("messages")
                prompts += messages.getJSONObject(0).getString("content")
                val text = if (prompts.size == 1) "你提供的內容裡沒有可以翻譯的原文，只有一句提問。請把原文貼上來。" else "誰的視角？"
                val bytes = """{"choices":[{"message":{"content":"$text"}}]}""".toByteArray()
                ex.sendResponseHeaders(200, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
            createContext("/google") { ex ->
                val bytes = """[[["誰把我的視角放出來了？"]],null,"ja"]""".toByteArray()
                ex.sendResponseHeaders(200, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
            start()
        }
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val service = TranslationService(googleEndpoint = "$base/google", allowLoopbackForTest = true)
            val llm = TranslationProvider.CUSTOM_LLM
            val cfg = TranslationConfig(provider = llm, commentEngine = llm, titleEngine = llm,
                llmBaseUrl = base, llmModel = "test", llmApiKey = "test")
            val text = "誰が俺視点を公開した？"
            val comment = cfg.forScope(TranslationScope.COMMENT)
            val result = service.translate(text, comment, "zh-HK")
            assertTrue(result.fallbackToMachine)
            assertEquals("誰把我的視角放出來了？", result.translatedText)
            assertTrue(service.translate(text, comment, "zh-HK").fromCache)
            assertEquals("誰的視角？", service.translate(text, cfg.forScope(TranslationScope.TITLE), "zh-HK").translatedText)
            assertTrue(prompts.first().contains("comment") && !prompts.first().contains("SEG_N"))
            assertTrue(prompts.last().contains("novel or chapter title"))
            assertFalse(TranslationService.isLlmRefusal("這只是個玩笑嗎？", text))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `edited names survive cache eviction and recreation without leaking to other languages or tags`() {
        val store = InMemoryKeyValueStore()
        val service = TranslationService(tagEdits = TagNameEdits(store))
        service.tagEdits.save("Blue_Sky", "zh-TW", " 晴空 ")
        service.clearCache()
        val reopened = TagNameEdits(store)
        assertEquals("晴空", reopened.get("blue_sky", "zh-TW"))
        assertEquals(null, reopened.get("blue_sky", "zh-CN"))
        assertEquals(null, reopened.get("blue sky", "zh-TW"))
        reopened.save("blue_sky", "zh-TW", null)
        assertEquals(null, reopened.get("Blue_Sky", "zh-TW"))
    }


    @Test
    fun `tag translation isolates prose cache and rejects echoes before caching machine fallback`() = runBlocking {
        val requests = mutableListOf<String>()
        var prompt = ""
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/chat/completions") { ex ->
                val messages = JSONObject(ex.requestBody.bufferedReader().readText()).getJSONArray("messages")
                prompt = messages.getJSONObject(0).getString("content")
                requests += messages.getJSONObject(1).getString("content")
                val body = """{"choices":[{"message":{"content":"這則訊息中沒有可供翻譯的正文內容，僅有標籤"}}]}""".toByteArray()
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            createContext("/google") { ex ->
                requests += java.net.URLDecoder.decode(ex.requestBody.bufferedReader().readText(), "UTF-8")
                val name = if (requests.size < 4) "Pukey_Goddess_Shot_Trick" else "測試譯名"
                val body = """[[["$name"]],null,"en"]""".toByteArray()
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            start()
        }
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val service = TranslationService(googleEndpoint = "$base/google", allowLoopbackForTest = true)
            val google = TranslationConfig(provider = TranslationProvider.GOOGLE)
            val llm = google.copy(provider = TranslationProvider.CUSTOM_LLM, llmBaseUrl = base, llmModel = "test")
            service.translate("PUKEY GODDESS SHOT TRICK", google, "zh-HK")
            val failed = runCatching { service.translate("PUKEY_GODDESS_SHOT_TRICK", google, "zh-HK", isTagName = true) }
            assertTrue(failed.exceptionOrNull() is TranslationException)
            val result = service.translate("PUKEY_GODDESS_SHOT_TRICK", llm, "zh-HK", isTagName = true)
            assertTrue(result.fallbackToMachine)
            assertEquals("測試譯名", result.translatedText)
            assertTrue(prompt.contains("Pixiv tag") && prompt.contains("Traditional Chinese"))
            assertTrue(service.translate("PUKEY_GODDESS_SHOT_ TRICK", llm, "zh-HK", isTagName = true).fromCache)
            assertEquals("測試譯名", service.translate("PUKEY_GODDESS_SHOT_TRICK", google, "zh-HK", isTagName = true).translatedText)
            val words = "PUKEY GODDESS SHOT TRICK"
            assertEquals(listOf("q=$words", "q=$words", words, "q=$words", "q=$words"), requests)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `google gtx parses multi-segment output, detects source language, and caches repeats`() = runBlocking {
        val calls = AtomicInteger()
        var lastMethod = ""
        var lastQuery = ""
        var lastBody = ""
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/translate_a/single") { ex ->
                calls.incrementAndGet()
                lastMethod = ex.requestMethod
                lastQuery = ex.requestURI.rawQuery.orEmpty()
                lastBody = ex.requestBody.bufferedReader().readText()
                val body = """[[["你好，","こんにちは、",null,null,10],["世界！","世界！",null,null,10]],null,"ja"]"""
                    .toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            start()
        }
        try {
            val service = TranslationService(
                googleEndpoint = "http://127.0.0.1:${server.address.port}/translate_a/single",
                allowLoopbackForTest = true,
            )
            val config = TranslationConfig(
                provider = TranslationProvider.GOOGLE,
                targetLanguage = TranslationTargetLanguage.ZH_CN,
            )
            val first = service.translate("こんにちは、世界！", config, appLocaleTag = "zh-CN")
            assertEquals("你好，世界！", first.translatedText)
            assertEquals("ja", first.detectedSourceLang)
            assertFalse(first.fromCache)
            assertEquals("POST", lastMethod)
            assertTrue(lastQuery.contains("tl=zh-CN"))
            assertTrue(lastBody.contains("q="))
            assertEquals(1, calls.get())

            val second = service.translate("こんにちは、世界！", config, appLocaleTag = "zh-CN")
            assertEquals("你好，世界！", second.translatedText)
            assertTrue(second.fromCache)
            assertEquals(1, calls.get())

            service.clearCache()
            val third = service.translate("こんにちは、世界！", config, appLocaleTag = "zh-CN")
            assertFalse(third.fromCache)
            assertEquals(2, calls.get())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `custom llm sends openai chat completions payload with bearer auth and normalizes url`() = runBlocking {
        val capturedPaths = mutableListOf<String>()
        var capturedAuth = ""
        var capturedJson: JSONObject? = null
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { ex ->
                capturedPaths += ex.requestURI.rawPath
                capturedAuth = ex.requestHeaders.getFirst("Authorization").orEmpty()
                capturedJson = JSONObject(ex.requestBody.bufferedReader().readText())
                val body = """
                    {
                      "choices": [
                        {
                          "message": {
                            "role": "assistant",
                            "content": "感谢观看新作！"
                          }
                        }
                      ]
                    }
                """.trimIndent().toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            start()
        }
        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}/v1"
            val service = TranslationService(allowLoopbackForTest = true)
            val config = TranslationConfig(
                provider = TranslationProvider.CUSTOM_LLM,
                targetLanguage = TranslationTargetLanguage.ZH_CN,
                llmBaseUrl = "$baseUrl/",
                llmApiKey = "sk-test-secret-1234",
                llmModel = "gpt-4o-mini",
                llmSystemPrompt = "Translate accurately.",
            )
            val res = service.translate("新作を見てくれてありがとう！", config, appLocaleTag = "zh-CN")
            assertEquals("感谢观看新作！", res.translatedText)
            assertEquals("/v1/chat/completions", capturedPaths.single())
            assertEquals("Bearer sk-test-secret-1234", capturedAuth)
            assertEquals("gpt-4o-mini", capturedJson?.optString("model"))
            val messages = capturedJson?.optJSONArray("messages")
            assertEquals(2, messages?.length())
            assertEquals("system", messages?.getJSONObject(0)?.optString("role"))
            assertEquals("Translate accurately.", messages?.getJSONObject(0)?.optString("content"))
            assertEquals("user", messages?.getJSONObject(1)?.optString("role"))

            assertEquals(
                "https://api.example.com/v1/chat/completions",
                TranslationService.normalizeChatCompletionsUrl("https://api.example.com/v1/"),
            )
            assertEquals(
                "https://api.example.com/v1/chat/completions",
                TranslationService.normalizeChatCompletionsUrl("https://api.example.com/v1/chat/completions"),
            )
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `custom llm allows http endpoints while google translate still requires https`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/v1/chat/completions") { ex ->
                val body = """{"choices":[{"message":{"content":"你好"}}]}""".toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            createContext("/v1/models") { ex ->
                val body = """{"data":[{"id":"local-model"}]}""".toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            start()
        }
        try {
            // allowLoopbackForTest is false to verify production HTTP LLM support.
            val service = TranslationService(
                googleEndpoint = "http://example.com/translate_a/single",
                allowLoopbackForTest = false,
            )
            val llmConfig = TranslationConfig(
                provider = TranslationProvider.CUSTOM_LLM,
                llmBaseUrl = "http://127.0.0.1:${server.address.port}/v1",
                llmApiKey = "sk-local-123456",
                llmModel = "local-model",
                fallbackProvider = TranslationProvider.OFF,
            )
            assertEquals("你好", service.translate("こんにちは", llmConfig, "zh-CN", allowMachineFallback = false).translatedText)
            assertEquals(listOf("local-model"), service.fetchModels(llmConfig))

            val googleConfig = TranslationConfig(
                provider = TranslationProvider.GOOGLE,
                fallbackProvider = TranslationProvider.OFF,
            )
            val ex = runCatching { service.translate("hello", googleConfig, "zh-CN") }.exceptionOrNull()
            assertTrue(ex is TranslationException)
            assertTrue(ex!!.message.orEmpty().contains("HTTPS"))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `redacts api key from error payloads`() = runBlocking {
        val secretKey = "sk-super-secret-value-9999"
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { ex ->
                val body = """{"error":{"message":"Incorrect API key provided: $secretKey"}}""".toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                ex.sendResponseHeaders(401, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            start()
        }
        try {
            val service = TranslationService(allowLoopbackForTest = true)
            val config = TranslationConfig(
                provider = TranslationProvider.CUSTOM_LLM,
                llmBaseUrl = "http://127.0.0.1:${server.address.port}/v1",
                llmApiKey = secretKey,
                llmModel = "gpt-4o-mini",
            )
            val ex = runCatching { service.translate("hello", config, "zh-CN") }.exceptionOrNull()
            assertTrue(ex is TranslationException)
            assertFalse(ex!!.message.orEmpty().contains(secretKey))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `ordinary HTTP 400 is retryable and cannot replace cached novel translations`() = runBlocking {
        val calls = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { ex ->
                val request = JSONObject(ex.requestBody.bufferedReader().use { it.readText() })
                val reject = request.getString("model") == "reject"
                calls.incrementAndGet()
                val body = when {
                    reject -> """{"error":{"message":"Unsupported parameter: temperature","type":"invalid_request_error"}}"""
                    request.optBoolean("stream") -> """{"choices":[{"message":{"content":"<<<SEG_0>>>\n第一段。\n<<<SEG_1>>>\n第二段。"}}]}"""
                    else -> """{"choices":[{"message":{"content":"你好。"}}]}"""
                }.toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(if (reject) 400 else 200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            start()
        }
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val service = TranslationService(googleEndpoint = base, allowLoopbackForTest = true)
            val config = TranslationConfig(
                provider = TranslationProvider.CUSTOM_LLM,
                llmBaseUrl = "$base/v1",
                llmApiKey = "test-key",
                llmModel = "reject",
            )
            val failure = runCatching { service.translate("Hello.", config, "zh-CN") }.exceptionOrNull()
            assertEquals(400, (failure as? TranslationException)?.code)
            assertEquals(1, calls.get())
            val working = config.copy(llmModel = "working")
            assertEquals("你好。", service.translate("Hello.", working, "zh-CN").translatedText)

            suspend fun readNovel(profile: TranslationConfig, refresh: Boolean = false) =
                service.translateBatchStreaming(
                    listOf("First paragraph.", "Second paragraph."),
                    profile.copy(contentScope = TranslationScope.NOVEL_BODY), "zh-CN", refresh = refresh,
                ) { _, _, _ -> }

            val expected = listOf("第一段。", "第二段。")
            assertEquals(expected, readNovel(working))
            assertEquals(expected, readNovel(config))
            assertEquals(3, calls.get())
            val error = runCatching { readNovel(config, refresh = true) }.exceptionOrNull()
            assertEquals(400, (error as? TranslationException)?.code)
            assertTrue(error?.message.orEmpty().contains("temperature"))
            assertEquals(expected, readNovel(config))
            assertEquals(4, calls.get())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `fallback is opt out, scoped to unavailable requests and never used by connection tests`() = runBlocking {
        val google = AtomicInteger()
        val llm = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/v1/chat/completions") { ex ->
                llm.incrementAndGet()
                ex.sendResponseHeaders(503, -1)
                ex.close()
            }
            createContext("/translate_a/single") { ex ->
                google.incrementAndGet()
                val bytes = """[[["你好。","Hello",null,null,10]],null,"en"]""".toByteArray()
                ex.sendResponseHeaders(200, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
            start()
        }
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val service = TranslationService(googleEndpoint = "$base/translate_a/single", allowLoopbackForTest = true)
            val cfg = TranslationConfig(provider = TranslationProvider.CUSTOM_LLM,
                llmBaseUrl = "$base/v1", llmModel = "demo", llmApiKey = "test")
            val off = cfg.copy(fallbackProvider = TranslationProvider.OFF)
            assertEquals(
                TranslationProvider.OFF,
                off.copy(llmBaseUrl = "https://api.openai.com/v1", llmApiKey = "")
                    .resolveProvider(TranslationScope.NOVEL_BODY),
            )
            assertEquals(TranslationProvider.OFF, off.copy(llmModel = "").resolveProvider(TranslationScope.NOVEL_BODY))
            assertTrue(runCatching { service.testConnection(cfg, "zh-CN") }.isFailure)
            assertTrue(runCatching { service.translate("Hello", off, "zh-CN") }.isFailure)
            assertTrue(runCatching { service.translateBatch(listOf("Hello"), off, "zh-CN") }.isFailure)
            assertEquals(0, google.get())
            assertEquals(listOf("你好。"), service.translateBatch(listOf("Hello"), cfg, "zh-CN"))
            assertEquals(1, google.get())
            assertEquals(4, llm.get())
            for (provider in listOf(TranslationProvider.GOOGLE, TranslationProvider.CUSTOM_LLM)) {
                assertTrue(cfg.copy(provider = provider, fallbackProvider = provider).alternate() == null)
            }
            val reverse = cfg.copy(provider = TranslationProvider.GOOGLE, fallbackProvider = TranslationProvider.CUSTOM_LLM)
            assertEquals(TranslationProvider.CUSTOM_LLM, reverse.alternate()?.provider)
            assertTrue(reverse.alternate()?.alternate() == null)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `target language resolves follow_app locale codes accurately`() {
        assertEquals("zh-TW", TranslationTargetLanguage.resolveGoogleCode(TranslationTargetLanguage.FOLLOW_APP, "zh-HK"))
        assertEquals("zh-TW", TranslationTargetLanguage.resolveGoogleCode(TranslationTargetLanguage.FOLLOW_APP, "zh-Hant-TW"))
        assertEquals("zh-CN", TranslationTargetLanguage.resolveGoogleCode(TranslationTargetLanguage.FOLLOW_APP, "zh-CN"))
        assertEquals("en", TranslationTargetLanguage.resolveGoogleCode(TranslationTargetLanguage.FOLLOW_APP, "en-US"))
        assertEquals("ja", TranslationTargetLanguage.resolveGoogleCode(TranslationTargetLanguage.FOLLOW_APP, "ja-JP"))
        assertEquals("en", TranslationTargetLanguage.resolveGoogleCode(TranslationTargetLanguage.EN, "zh-CN"))
    }

    @Test
    fun `needsTranslation skips same-language, emojis, urls, handles, and laughter`() {
        val emojis = setOf("(smile)", "(happy)", "(heart)")

        // Chinese text
        assertFalse(TranslationService.needsTranslation("画得太好看了！", "zh-CN"))
        assertTrue(TranslationService.needsTranslation("画得太好看了！", "zh-TW"))
        assertTrue(TranslationService.needsTranslation("这个 OC 很棒", "zh-TW"))
        assertFalse(TranslationService.needsTranslation("這個 OC 很棒", "zh-TW"))
        assertTrue(TranslationService.needsTranslation("這個 OC 很棒", "zh-CN"))
        assertFalse(TranslationService.needsTranslation("皇后在公里外的山谷游泳", "zh-TW"))
        assertFalse(TranslationService.needsTranslation("太好了(smile)", "zh-CN", emojis))
        assertTrue(TranslationService.needsTranslation("画得太好看了！", "en"))
        assertTrue(TranslationService.needsTranslation("画得太好看了！", "ja"))

        // Japanese text
        assertTrue(TranslationService.needsTranslation("すごく可愛い！", "zh-CN"))
        assertTrue(TranslationService.needsTranslation("ありがとう(happy)", "en", emojis))
        assertFalse(TranslationService.needsTranslation("すごく可愛い！", "ja"))
        assertFalse(TranslationService.needsTranslation("ありがとう(happy)", "ja", emojis))

        // English text
        assertTrue(TranslationService.needsTranslation("Amazing lighting and colors!", "zh-CN"))
        assertTrue(TranslationService.needsTranslation("Amazing lighting and colors!", "ja"))
        assertFalse(TranslationService.needsTranslation("Amazing lighting and colors!", "en"))

        // Non-linguistic / ignored tokens
        for (target in listOf("zh-CN", "zh-TW", "ja", "en")) {
            assertFalse(TranslationService.needsTranslation("https://pixiv.net/artworks/123", target))
            assertFalse(TranslationService.needsTranslation("23333", target))
            assertFalse(TranslationService.needsTranslation("!!!", target))
            assertFalse(TranslationService.needsTranslation("(smile)(heart)", target, emojis))
            assertFalse(TranslationService.needsTranslation("wwwww", target))
            assertFalse(TranslationService.needsTranslation("@artist_name", target))
        }
    }

    @Test
    fun `google gtx zh-TW sends sl=zh-CN and converts echoed simplified text to traditional`() = runBlocking {
        var lastQuery = ""
        val echoed = "画得太好看了，这个 OC 很棒"
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/translate_a/single") { ex ->
                lastQuery = ex.requestURI.rawQuery.orEmpty()
                val body = """[[["$echoed","$echoed",null,null,10]],null,"zh-CN"]"""
                    .toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            start()
        }
        try {
            val service = TranslationService(
                googleEndpoint = "http://127.0.0.1:${server.address.port}/translate_a/single",
                allowLoopbackForTest = true,
            )
            val config = TranslationConfig(
                provider = TranslationProvider.GOOGLE,
                targetLanguage = TranslationTargetLanguage.ZH_TW,
            )
            val res = service.translate(echoed, config, appLocaleTag = "zh-HK")
            assertTrue("expected sl=zh-CN in query: $lastQuery", lastQuery.contains("sl=zh-CN"))
            assertTrue("expected tl=zh-TW in query: $lastQuery", lastQuery.contains("tl=zh-TW"))
            assertEquals("畫得太好看了，這個 OC 很棒", res.translatedText)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `sanitizeLlmTranslation strips think blocks and outer code fences`() {
        val rawThink = "<think>First analyze tone\nand terms.</think>\n\n你好。\n欢迎来到绘光。"
        assertEquals("你好。\n欢迎来到绘光。", TranslationService.sanitizeLlmTranslation(rawThink))

        val rawFence = "```text\n第一段。\n第二段。\n```"
        assertEquals("第一段。\n第二段。", TranslationService.sanitizeLlmTranslation(rawFence))

        val rawBoth = "<think>reasoning</think>\n```\n訳文です。\n```"
        assertEquals("訳文です。", TranslationService.sanitizeLlmTranslation(rawBoth))
    }

    @Test
    fun `normalizeModelsUrl handles trailing slashes and chat completions suffix`() {
        assertEquals(
            "https://api.example.com/v1/models",
            TranslationService.normalizeModelsUrl("https://api.example.com/v1"),
        )
        assertEquals(
            "https://api.example.com/v1/models",
            TranslationService.normalizeModelsUrl("https://api.example.com/v1/"),
        )
        assertEquals(
            "https://api.example.com/v1/models",
            TranslationService.normalizeModelsUrl("https://api.example.com/v1/chat/completions"),
        )
    }

    @Test
    fun `fetchModels parses sorted unique model ids and redacts secret on error`() = runBlocking {
        val secret = "sk-models-secret-12345"
        var failMode = false
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/v1/models") { ex ->
                val body = if (failMode) {
                    """{"error":{"message":"Invalid key $secret"}}""".toByteArray()
                } else {
                    """{"data":[{"id":"gpt-4o"},{"id":"deepseek-chat"},{"id":"gpt-4o"}]}""".toByteArray()
                }
                ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                ex.sendResponseHeaders(if (failMode) 401 else 200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            start()
        }
        try {
            val service = TranslationService(allowLoopbackForTest = true)
            val config = TranslationConfig(
                provider = TranslationProvider.CUSTOM_LLM,
                llmBaseUrl = "http://127.0.0.1:${server.address.port}/v1/chat/completions",
                llmApiKey = secret,
                llmModel = "gpt-4o-mini",
            )
            assertEquals(listOf("deepseek-chat", "gpt-4o"), service.fetchModels(config))

            failMode = true
            val ex = runCatching { service.fetchModels(config) }.exceptionOrNull()
            assertTrue(ex is TranslationException)
            assertFalse(ex!!.message.orEmpty().contains(secret))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `translateBatch batches llm segments, caches results, and falls back when marker is missing`() = runBlocking {
        val calls = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/v1/chat/completions") { ex ->
                val callNum = calls.incrementAndGet()
                val reqJson = JSONObject(ex.requestBody.bufferedReader().readText())
                val userText = reqJson.getJSONArray("messages").getJSONObject(1).getString("content")
                val reply = when {
                    // Omit SEG_1 on the batch call to exercise single-segment fallback.
                    callNum == 1 -> "<<<SEG_0>>>\n第一章 晨光\n<<<SEG_2>>>\n晚安。"
                    userText.contains("おはようございます") -> "早上好。"
                    else -> "回退译文"
                }
                val body = JSONObject().put(
                    "choices",
                    org.json.JSONArray().put(
                        JSONObject().put(
                            "message",
                            JSONObject().put("role", "assistant").put("content", reply),
                        ),
                    ),
                ).toString().toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            start()
        }
        try {
            val service = TranslationService(allowLoopbackForTest = true)
            val config = TranslationConfig(
                provider = TranslationProvider.CUSTOM_LLM,
                targetLanguage = TranslationTargetLanguage.ZH_CN,
                llmBaseUrl = "http://127.0.0.1:${server.address.port}/v1",
                llmApiKey = "sk-batch-key",
                llmModel = "deepseek-chat",
            )
            val input = listOf("第一章 朝光", "", "おはようございます", "おやすみ。")
            val out = service.translateBatch(input, config, appLocaleTag = "zh-CN", contextHint = "奇幻轻小说")
            assertEquals(listOf("第一章 晨光", "", "早上好。", "晚安。"), out)
            // 1 batch call + 1 fallback call for the omitted segment
            assertEquals(2, calls.get())

            // Second call should hit cache entirely (0 extra HTTP calls)
            val cached = service.translateBatch(input, config.copy(llmApiKey = "rotated",
                llmModel = "another", llmBaseUrl = "https://unused.invalid/v1"), appLocaleTag = "zh-CN")
            assertEquals(out, cached)
            val mixed = mapOf(1 to "未取得の段落", 50 to input.last(), 70 to input.first())
            val changed = config.copy(llmApiKey = "different", llmModel = "other")
            assertEquals(mapOf(50 to out.last(), 70 to out.first()), service.cachedNovelParagraphs(mixed, changed, "zh-CN"))
            assertTrue(service.cachedNovelParagraphs(mixed, changed.copy(llmSystemPrompt = "other style"), "zh-CN").isEmpty())
            assertEquals(2, calls.get())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `translateBatch google gtx batches segments and normalizes to traditional chinese`() = runBlocking {
        val calls = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/translate_a/single") { ex ->
                calls.incrementAndGet()
                val joined = "###0###\n画得太好看了\n\n###1###\n这个故事很棒"
                val escaped = JSONObject.quote(joined)
                val body = """[[[$escaped,$escaped,null,null,10]],null,"zh-CN"]"""
                    .toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            start()
        }
        try {
            val service = TranslationService(
                googleEndpoint = "http://127.0.0.1:${server.address.port}/translate_a/single",
                allowLoopbackForTest = true,
            )
            val config = TranslationConfig(
                provider = TranslationProvider.GOOGLE,
                targetLanguage = TranslationTargetLanguage.ZH_TW,
            )
            val out = service.translateBatch(
                listOf("画得太好看了", "这个故事很棒"),
                config,
                appLocaleTag = "zh-HK",
            )
            assertEquals(listOf("畫得太好看了", "這個故事很棒"), out)
            assertEquals(1, calls.get())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `isContentFilterError and isLlmRefusal catch safety blocks without false positives`() {
        assertTrue(TranslationService.isContentFilterError(400, "Content Exists Risk"))
        assertTrue(TranslationService.isContentFilterError(400, "content_filter triggered"))
        assertTrue(TranslationService.isContentFilterError(400, "error code 1301 sensitive content"))
        assertTrue(TranslationService.isContentFilterError(400, "Gemini SAFETY block"))
        assertTrue(TranslationService.isContentFilterError(451, "Unavailable"))
        assertFalse(TranslationService.isContentFilterError(401, "Invalid API key"))
        assertFalse(TranslationService.isContentFilterError(429, "Rate limit exceeded"))
        assertFalse(TranslationService.isContentFilterError(403, "Forbidden"))

        assertTrue(TranslationService.isLlmRefusal("I cannot translate sexually explicit content.", "ベッドシーン"))
        assertTrue(TranslationService.isLlmRefusal("抱歉，我无法翻译涉及成人内容的文本。", "彼女は微笑んだ。"))
        assertTrue(TranslationService.isLlmRefusal("申し訳ありませんが、この内容は翻訳できません。", "彼女は微笑んだ。"))
        // Normal novel dialogue must NOT be flagged as a refusal.
        assertFalse(TranslationService.isLlmRefusal("对不起，我无法原谅你的背叛。", "ごめん、あなたの裏切りは許せない。"))
        assertFalse(TranslationService.isLlmRefusal("抱歉，我来晚了。", "ごめん、遅れた。"))
    }

    @Test
    fun `hasUnexpectedKanaResidue detects bare kana names while ignoring parenthetical furigana`() {
        assertTrue(TranslationService.hasUnexpectedKanaResidue("アリス对レム微笑着说。", "zh-CN"))
        assertTrue(TranslationService.hasUnexpectedKanaResidue("さくら走过来了。", "zh-TW"))
        assertFalse(TranslationService.hasUnexpectedKanaResidue("樱（さくら）走过来了。", "zh-CN"))
        assertFalse(TranslationService.hasUnexpectedKanaResidue("爱丽丝(アリス)笑了。", "zh-CN"))
        assertFalse(TranslationService.hasUnexpectedKanaResidue("アリスは微笑んだ。", "ja"))
    }

    @Test
    fun `single segment llm degrades to google gtx on content filter or refusal, not on auth error`() = runBlocking {
        var llmMode = "filter"
        val gtxCalls = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/translate_a/single") { ex ->
                gtxCalls.incrementAndGet()
                val body = """[[["机翻保底译文","原文",null,null,10]],null,"ja"]""".toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            createContext("/v1/chat/completions") { ex ->
                val (status, resp) = when (llmMode) {
                    "filter" -> 400 to """{"error":{"message":"Content Exists Risk"}}"""
                    "refusal" -> 200 to """{"choices":[{"message":{"role":"assistant","content":"抱歉，我无法翻译涉及成人内容的文本。"}}]}"""
                    else -> 401 to """{"error":{"message":"Invalid API key"}}"""
                }
                val bytes = resp.toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                ex.sendResponseHeaders(status, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
            start()
        }
        try {
            val service = TranslationService(
                googleEndpoint = "http://127.0.0.1:${server.address.port}/translate_a/single",
                allowLoopbackForTest = true,
            )
            val config = TranslationConfig(
                provider = TranslationProvider.CUSTOM_LLM,
                targetLanguage = TranslationTargetLanguage.ZH_CN,
                llmBaseUrl = "http://127.0.0.1:${server.address.port}/v1",
                llmApiKey = "sk-test-key",
                llmModel = "deepseek-chat",
            )

            val filterRes = service.translate("敏感な本文A", config, "zh-CN", useCache = false)
            assertEquals("机翻保底译文", filterRes.translatedText)
            assertTrue(filterRes.fallbackToMachine)
            assertEquals(1, gtxCalls.get())

            llmMode = "refusal"
            val refusalRes = service.translate("敏感な本文B", config, "zh-CN", useCache = false)
            assertEquals("机翻保底译文", refusalRes.translatedText)
            assertTrue(refusalRes.fallbackToMachine)
            assertEquals(2, gtxCalls.get())

            llmMode = "auth"
            val authEx = runCatching {
                service.translate("本文C", config, "zh-CN", useCache = false)
            }.exceptionOrNull()
            assertTrue(authEx is TranslationException)
            assertEquals(2, gtxCalls.get())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `batch llm splits blocked batch and degrades only blocked half to google gtx`() = runBlocking {
        val gtxCalls = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/translate_a/single") { ex ->
                gtxCalls.incrementAndGet()
                val joined = "###0###\n保底4\n\n###1###\n保底5\n\n###2###\n保底6\n\n###3###\n保底7"
                val escaped = JSONObject.quote(joined)
                val body = """[[[$escaped,$escaped,null,null,10]],null,"ja"]""".toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            createContext("/v1/chat/completions") { ex ->
                val req = JSONObject(ex.requestBody.bufferedReader().readText())
                val userText = req.getJSONArray("messages").getJSONObject(1).getString("content")
                if (userText.contains("R18_BLOCKED")) {
                    val bytes = """{"error":{"message":"Content Exists Risk"}}""".toByteArray(Charsets.UTF_8)
                    ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                    ex.sendResponseHeaders(400, bytes.size.toLong())
                    ex.responseBody.use { it.write(bytes) }
                } else {
                    val reply = "<<<SEG_0>>>\n安全0\n<<<SEG_1>>>\n安全1\n<<<SEG_2>>>\n安全2\n<<<SEG_3>>>\n安全3"
                    val bytes = JSONObject().put(
                        "choices",
                        org.json.JSONArray().put(
                            JSONObject().put("message", JSONObject().put("role", "assistant").put("content", reply)),
                        ),
                    ).toString().toByteArray(Charsets.UTF_8)
                    ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                    ex.sendResponseHeaders(200, bytes.size.toLong())
                    ex.responseBody.use { it.write(bytes) }
                }
            }
            start()
        }
        try {
            val service = TranslationService(
                googleEndpoint = "http://127.0.0.1:${server.address.port}/translate_a/single",
                allowLoopbackForTest = true,
            )
            val config = TranslationConfig(
                provider = TranslationProvider.CUSTOM_LLM,
                targetLanguage = TranslationTargetLanguage.ZH_CN,
                llmBaseUrl = "http://127.0.0.1:${server.address.port}/v1",
                llmApiKey = "sk-test-key",
                llmModel = "deepseek-chat",
            )
            val input = listOf(
                "安全0", "安全1", "安全2", "安全3",
                "R18_BLOCKED_4", "R18_BLOCKED_5", "R18_BLOCKED_6", "R18_BLOCKED_7",
            )
            val out = service.translateBatch(input, config, "zh-CN")
            assertEquals(listOf("安全0", "安全1", "安全2", "安全3", "保底4", "保底5", "保底6", "保底7"), out)
            assertEquals(1, gtxCalls.get())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `batch llm replaces only refused segment inside an otherwise successful batch`() = runBlocking {
        val gtxCalls = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/translate_a/single") { ex ->
                gtxCalls.incrementAndGet()
                val body = """[[["单段机翻保底","原文",null,null,10]],null,"ja"]""".toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            createContext("/v1/chat/completions") { ex ->
                val reply = "<<<SEG_0>>>\n第一段正常译文。\n<<<SEG_1>>>\n抱歉，我无法翻译涉及成人内容的文本。"
                val bytes = JSONObject().put(
                    "choices",
                    org.json.JSONArray().put(
                        JSONObject().put("message", JSONObject().put("role", "assistant").put("content", reply)),
                    ),
                ).toString().toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                ex.sendResponseHeaders(200, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
            start()
        }
        try {
            val service = TranslationService(
                googleEndpoint = "http://127.0.0.1:${server.address.port}/translate_a/single",
                allowLoopbackForTest = true,
            )
            val config = TranslationConfig(
                provider = TranslationProvider.CUSTOM_LLM,
                targetLanguage = TranslationTargetLanguage.ZH_CN,
                llmBaseUrl = "http://127.0.0.1:${server.address.port}/v1",
                llmApiKey = "sk-test-key",
                llmModel = "deepseek-chat",
            )
            val out = service.translateBatch(listOf("正常段落", "成人段落"), config, "zh-CN")
            assertEquals(listOf("第一段正常译文。", "单段机翻保底"), out)
            assertEquals(1, gtxCalls.get())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `batch llm refines residual bare kana names while preserving parenthetical furigana`() = runBlocking {
        val calls = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/v1/chat/completions") { ex ->
                val callNum = calls.incrementAndGet()
                val reply = if (callNum == 1) {
                    "<<<SEG_0>>>\nアリス笑着对樱（さくら）说。\n<<<SEG_1>>>\n天气真好。"
                } else {
                    "<<<SEG_0>>>\n爱丽丝笑着对樱（さくら）说。"
                }
                val bytes = JSONObject().put(
                    "choices",
                    org.json.JSONArray().put(
                        JSONObject().put("message", JSONObject().put("role", "assistant").put("content", reply)),
                    ),
                ).toString().toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                ex.sendResponseHeaders(200, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
            start()
        }
        try {
            val service = TranslationService(allowLoopbackForTest = true)
            val config = TranslationConfig(
                provider = TranslationProvider.CUSTOM_LLM,
                targetLanguage = TranslationTargetLanguage.ZH_CN,
                llmBaseUrl = "http://127.0.0.1:${server.address.port}/v1",
                llmApiKey = "sk-test-key",
                llmModel = "deepseek-chat",
            )
            val out = service.translateBatch(
                listOf("アリスは桜（さくら）に笑った。", "いい天気だね。"),
                config,
                "zh-CN",
            )
            assertEquals(listOf("爱丽丝笑着对樱（さくら）说。", "天气真好。"), out)
            assertEquals(2, calls.get())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `translateBatchStreaming streams SSE chunks, hides think blocks, and finalizes segments live`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/v1/chat/completions") { ex ->
                ex.responseHeaders.add("Content-Type", "text/event-stream; charset=utf-8")
                ex.sendResponseHeaders(200, 0)
                ex.responseBody.bufferedWriter(Charsets.UTF_8).use { writer ->
                    val chunks = listOf(
                        "<think>analyze tone",
                        " and names</think>\n",
                        "<<<SEG_0>>>\n",
                        "第一段正在流畅",
                        "流式输出中。\n",
                        "<<<SEG_", "1>>", ">\n",
                        "第二段也完成了。",
                    )
                    for (piece in chunks) {
                        val json = JSONObject().put(
                            "choices",
                            org.json.JSONArray().put(
                                JSONObject().put(
                                    "delta",
                                    JSONObject().put("content", piece),
                                ),
                            ),
                        ).toString()
                        writer.write("data: $json\n\n")
                        writer.flush()
                    }
                    writer.write("data: [DONE]\n\n")
                    writer.flush()
                }
            }
            start()
        }
        try {
            val service = TranslationService(allowLoopbackForTest = true)
            val config = TranslationConfig(
                provider = TranslationProvider.CUSTOM_LLM,
                targetLanguage = TranslationTargetLanguage.ZH_CN,
                llmBaseUrl = "http://127.0.0.1:${server.address.port}/v1",
                llmApiKey = "sk-stream-key",
                llmModel = "deepseek-reasoner",
            )
            val events = mutableListOf<Triple<Int, String, Boolean>>()
            val out = service.translateBatchStreaming(
                segments = listOf("一段目", "二段目"),
                config = config,
                appLocaleTag = "zh-CN",
                onSegmentUpdate = { idx, text, isFinal ->
                    events += Triple(idx, text, isFinal)
                },
            )
            assertEquals(listOf("第一段正在流畅流式输出中。", "第二段也完成了。"), out)
            // Think block must NEVER leak to UI callbacks.
            assertTrue(events.none { it.second.contains("<think>") || it.second.contains("analyze tone") })
            assertTrue(events.any { !it.third && it.first == 0 && it.second == "第一段正在流畅" })
            assertTrue(events.none { it.second.contains("<<<") })
            // Both segments must emit final callbacks.
            assertTrue(events.any { it.first == 0 && it.third && it.second == "第一段正在流畅流式输出中。" })
            assertTrue(events.any { it.first == 1 && it.third && it.second == "第二段也完成了。" })
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `prompt cache prefix stays byte-for-byte identical across batches sharing an anchor pair`() = runBlocking {
        val capturedPrefixes = mutableListOf<List<String>>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/v1/chat/completions") { ex ->
                val req = JSONObject(ex.requestBody.bufferedReader().readText())
                val msgs = req.getJSONArray("messages")
                capturedPrefixes += listOf(
                    msgs.getJSONObject(0).toString(),
                    msgs.getJSONObject(1).toString(),
                    msgs.getJSONObject(2).toString(),
                )
                val body = JSONObject().put(
                    "choices",
                    org.json.JSONArray().put(
                        JSONObject().put(
                            "message",
                            JSONObject().put("role", "assistant").put("content", "<<<SEG_0>>>\n译文\n<<<SEG_1>>>\n译文二"),
                        ),
                    ),
                ).toString().toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            start()
        }
        try {
            val service = TranslationService(allowLoopbackForTest = true)
            val config = TranslationConfig(
                provider = TranslationProvider.CUSTOM_LLM,
                targetLanguage = TranslationTargetLanguage.ZH_CN,
                llmBaseUrl = "http://127.0.0.1:${server.address.port}/v1",
                llmApiKey = "sk-cache-key",
                llmModel = "deepseek-chat",
            )
            val anchor = moe.huiguang.pixiv.data.net.PromptAnchorPair(
                userPrompt = "<<<SEG_0>>>\n序章\n\n<<<SEG_1>>>\nアリスは笑った。",
                assistantReply = "<<<SEG_0>>>\n序章\n\n<<<SEG_1>>>\n爱丽丝笑了。",
            )
            service.translateBatchStreaming(listOf("本文A", "本文B"), config, "zh-CN", anchorPair = anchor) { _, _, _ -> }
            service.translateBatchStreaming(listOf("本文C", "本文D"), config, "zh-CN", anchorPair = anchor) { _, _, _ -> }

            assertEquals(2, capturedPrefixes.size)
            assertEquals(capturedPrefixes[0], capturedPrefixes[1])
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `persistent disk cache serves hits across service restarts and clears cleanly`() = runBlocking {
        val calls = AtomicInteger()
        val tempFile = java.io.File.createTempFile("translation-cache-test-", ".json").apply { delete() }
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/translate_a/single") { ex ->
                calls.incrementAndGet()
                val body = """[[["你好世界","こんにちは世界",null,null,10]],null,"ja"]""".toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            start()
        }
        try {
            val endpoint = "http://127.0.0.1:${server.address.port}/translate_a/single"
            val config = TranslationConfig(
                provider = TranslationProvider.GOOGLE,
                targetLanguage = TranslationTargetLanguage.ZH_CN,
            )
            val firstService = TranslationService(endpoint, allowLoopbackForTest = true, cacheFile = tempFile)
            val first = firstService.translate("こんにちは世界", config, "zh-CN")
            assertEquals("你好世界", first.translatedText)
            assertFalse(first.fromCache)
            assertEquals(1, calls.get())

            // Wait for background debounced flush (600ms)
            val deadline = System.currentTimeMillis() + 3000
            while (!tempFile.exists() && System.currentTimeMillis() < deadline) {
                Thread.sleep(50)
            }
            assertTrue("expected disk cache file to be flushed", tempFile.exists())

            val restartedService = TranslationService(endpoint, allowLoopbackForTest = true, cacheFile = tempFile)
            val hit = restartedService.translate("こんにちは世界", config.copy(llmModel = "irrelevant"), "zh-CN")
            assertEquals("你好世界", hit.translatedText)
            assertTrue(hit.fromCache)
            assertEquals(1, calls.get())

            restartedService.clearCache()
            assertFalse(tempFile.exists())
        } finally {
            server.stop(0)
            tempFile.delete()
        }
    }

    @Test
    fun `translation config resolves per-scope defaults and unconfigured llm fallback`() {
        val unconfigured = TranslationConfig(
            provider = TranslationProvider.GOOGLE,
        )
        assertEquals(TranslationProvider.GOOGLE, unconfigured.resolveProvider(moe.huiguang.pixiv.data.net.TranslationScope.NOVEL_BODY))
        assertEquals(TranslationProvider.GOOGLE, unconfigured.resolveProvider(moe.huiguang.pixiv.data.net.TranslationScope.CAPTION))
        assertEquals(TranslationProvider.GOOGLE, unconfigured.resolveProvider(moe.huiguang.pixiv.data.net.TranslationScope.COMMENT))
        assertEquals(TranslationProvider.GOOGLE, unconfigured.resolveProvider(moe.huiguang.pixiv.data.net.TranslationScope.TITLE))
        assertFalse(unconfigured.shouldTranslateNovelTitle)

        val configured = unconfigured.copy(
            provider = TranslationProvider.CUSTOM_LLM,
            llmBaseUrl = "https://api.example.com/v1",
            llmModel = "deepseek-chat",
            llmApiKey = "sk-ready",
            translateNovelTitle = true,
        )
        assertEquals(TranslationProvider.CUSTOM_LLM, configured.resolveProvider(moe.huiguang.pixiv.data.net.TranslationScope.NOVEL_BODY))
        assertEquals(TranslationProvider.GOOGLE, configured.resolveProvider(moe.huiguang.pixiv.data.net.TranslationScope.CAPTION))
        assertEquals(TranslationProvider.GOOGLE, configured.resolveProvider(moe.huiguang.pixiv.data.net.TranslationScope.COMMENT))
        assertEquals(TranslationProvider.GOOGLE, configured.resolveProvider(moe.huiguang.pixiv.data.net.TranslationScope.TITLE))
        assertFalse(configured.shouldTranslateNovelTitle)
        assertTrue(configured.copy(autoTranslate = true).shouldTranslateNovelTitle)

        val disabled = configured.copy(provider = TranslationProvider.OFF, autoTranslate = true)
        assertEquals(TranslationProvider.OFF, disabled.resolveProvider(moe.huiguang.pixiv.data.net.TranslationScope.NOVEL_BODY))
        assertFalse(disabled.shouldTranslateNovelTitle)
    }

    @Test
    fun `v2 disk cache persists stats, migrates legacy v1 cache, and clears cleanly`() = runBlocking {
        val calls = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/translate_a/single") { ex ->
                calls.incrementAndGet()
                val body = """[[["测试译文","テスト文",null,null,10]],null,"ja"]""".toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            start()
        }
        val dir = kotlin.io.path.createTempDirectory("hg-trans-cache").toFile()
        val legacyFile = java.io.File(dir, "legacy.json")
        val v2File = java.io.File(dir, "translation_cache/entries.json")
        try {
            val endpoint = "http://127.0.0.1:${server.address.port}/translate_a/single"
            val config = TranslationConfig(
                provider = TranslationProvider.GOOGLE,
                targetLanguage = TranslationTargetLanguage.ZH_CN,
            )

            // Seed a legacy V1 flat cache file using a known key produced by first run.
            val seeder = TranslationService(endpoint, allowLoopbackForTest = true, cacheFile = legacyFile)
            seeder.translate("テスト文", config, "zh-CN")
            val legacyDeadline = System.currentTimeMillis() + 3000
            while (!legacyFile.exists() && System.currentTimeMillis() < legacyDeadline) {
                Thread.sleep(50)
            }
            assertTrue(legacyFile.exists())
            val v2Json = JSONObject(legacyFile.readText(Charsets.UTF_8))
            assertEquals(2, v2Json.getInt("v"))
            val entries = v2Json.getJSONArray("entries")
            assertEquals(1, entries.length())
            val legacyKey = entries.getJSONObject(0).getString("k")
            val legacyVal = entries.getJSONObject(0).getString("t")
            legacyFile.writeText(JSONObject().put(legacyKey, legacyVal).toString(), Charsets.UTF_8)

            // New instance pointing at non-existent V2 path migrates legacy V1 file.
            val migrated = TranslationService(
                endpoint,
                allowLoopbackForTest = true,
                cacheFile = v2File,
                legacyCacheFile = legacyFile,
            )
            val hit = migrated.translate("テスト文", config, "zh-CN")
            assertEquals("测试译文", hit.translatedText)
            assertTrue(hit.fromCache)
            assertEquals(1, calls.get())

            val v2Deadline = System.currentTimeMillis() + 3000
            while (!v2File.exists() && System.currentTimeMillis() < v2Deadline) {
                Thread.sleep(50)
            }
            assertTrue("expected migrated V2 cache file", v2File.exists())
            assertFalse("expected legacy cache file removed after migration", legacyFile.exists())
            val stats = migrated.cacheStats()
            assertEquals(1, stats.entryCount)
            assertTrue(stats.sizeBytes > 0L)

            // Reload from V2 file preserving entry.
            val reloaded = TranslationService(endpoint, allowLoopbackForTest = true, cacheFile = v2File)
            val hit2 = reloaded.translate("テスト文", config, "zh-CN")
            assertEquals("测试译文", hit2.translatedText)
            assertTrue(hit2.fromCache)
            assertEquals(1, calls.get())

            reloaded.clearCache()
            assertEquals(0, reloaded.cacheStats().entryCount)
            assertFalse(v2File.exists())
        } finally {
            server.stop(0)
            dir.deleteRecursively()
        }
    }

    @Test
    fun `llm client refuses redirects and never leaks api key to redirect target`() = runBlocking {
        val targetHits = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/v1/chat/completions") { ex ->
                ex.responseHeaders.add("Location", "http://127.0.0.1:${address.port}/evil")
                ex.sendResponseHeaders(302, -1)
                ex.close()
            }
            createContext("/evil") { ex ->
                targetHits.incrementAndGet()
                ex.sendResponseHeaders(200, 0)
                ex.close()
            }
            start()
        }
        try {
            val service = TranslationService(allowLoopbackForTest = true)
            val config = TranslationConfig(
                provider = TranslationProvider.CUSTOM_LLM,
                targetLanguage = TranslationTargetLanguage.ZH_CN,
                llmBaseUrl = "http://127.0.0.1:${server.address.port}/v1",
                llmApiKey = "sk-do-not-leak",
                llmModel = "test-model",
            )
            val ex = runCatching {
                service.translate("こんにちは", config, "zh-CN", useCache = false, allowMachineFallback = false)
            }.exceptionOrNull()
            assertTrue("expected TranslationException on 302 redirect", ex is TranslationException)
            assertEquals(0, targetHits.get())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `google translate falls back to translate_a_t on 302 sorry redirect, never follows Location, and cools down blocked route`() = runBlocking {
        val singleHits = AtomicInteger()
        val tHits = AtomicInteger()
        val sorryHits = AtomicInteger()
        var fakeNow = 1_000_000L
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/translate_a/single") { ex ->
                singleHits.incrementAndGet()
                ex.responseHeaders.add("Location", "http://127.0.0.1:${address.port}/sorry/index")
                ex.sendResponseHeaders(302, -1)
                ex.close()
            }
            createContext("/sorry/index") { ex ->
                sorryHits.incrementAndGet()
                val html = "<html>Sorry</html>".toByteArray(Charsets.UTF_8)
                ex.sendResponseHeaders(200, html.size.toLong())
                ex.responseBody.use { it.write(html) }
            }
            createContext("/translate_a/t") { ex ->
                tHits.incrementAndGet()
                val body = """[["你好","ja"]]""".toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            start()
        }
        try {
            val service = TranslationService(
                googleEndpoint = "http://127.0.0.1:${server.address.port}/translate_a/single",
                allowLoopbackForTest = true,
                nowMs = { fakeNow },
            )
            val config = TranslationConfig(
                provider = TranslationProvider.GOOGLE,
                targetLanguage = TranslationTargetLanguage.ZH_CN,
            )

            val first = service.translate("こんにちは", config, "zh-CN", useCache = false)
            assertEquals("你好", first.translatedText)
            assertEquals("ja", first.detectedSourceLang)
            assertEquals(0, sorryHits.get())
            assertEquals(1, singleHits.get())
            assertEquals(1, tHits.get())

            // Within 10-minute cooldown, single:gtx must be skipped immediately.
            fakeNow += 60_000L
            val second = service.translate("こんばんは", config, "zh-CN", useCache = false)
            assertEquals("你好", second.translatedText)
            assertEquals(0, sorryHits.get())
            assertEquals(1, singleHits.get())
            assertEquals(2, tHits.get())

            // After cooldown expires, single:gtx is probed again.
            fakeNow += 10 * 60_000L
            val third = service.translate("おはよう", config, "zh-CN", useCache = false)
            assertEquals("你好", third.translatedText)
            assertEquals(0, sorryHits.get())
            assertEquals(2, singleHits.get())
            assertEquals(3, tHits.get())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `google translate falls back to single client=at when single gtx returns 302 and translate_a_t returns 429`() = runBlocking {
        val seenQueries = mutableListOf<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/translate_a/single") { ex ->
                val q = ex.requestURI.rawQuery.orEmpty()
                seenQueries += "single?$q"
                if (q.contains("client=at")) {
                    val body = """[[["成功","テスト",null,null,10]],null,"ja"]""".toByteArray(Charsets.UTF_8)
                    ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                    ex.sendResponseHeaders(200, body.size.toLong())
                    ex.responseBody.use { it.write(body) }
                } else {
                    ex.responseHeaders.add("Location", "http://127.0.0.1:${address.port}/sorry/index")
                    ex.sendResponseHeaders(302, -1)
                    ex.close()
                }
            }
            createContext("/translate_a/t") { ex ->
                seenQueries += "t?${ex.requestURI.rawQuery.orEmpty()}"
                val body = "<html>Too many requests</html>".toByteArray(Charsets.UTF_8)
                ex.sendResponseHeaders(429, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            start()
        }
        try {
            val service = TranslationService(
                googleEndpoint = "http://127.0.0.1:${server.address.port}/translate_a/single",
                allowLoopbackForTest = true,
            )
            val config = TranslationConfig(
                provider = TranslationProvider.GOOGLE,
                targetLanguage = TranslationTargetLanguage.ZH_CN,
            )
            val res = service.translate("テスト", config, "zh-CN", useCache = false)
            assertEquals("成功", res.translatedText)
            assertEquals("ja", res.detectedSourceLang)
            assertTrue(seenQueries.any { it.startsWith("single?") && it.contains("client=gtx") })
            assertTrue(seenQueries.any { it.startsWith("t?") && it.contains("client=dict-chrome-ex") })
            assertTrue(seenQueries.any { it.startsWith("single?") && it.contains("client=at") })
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `parseGoogleTResponse handles sl=auto, explicit sl, and multi-q batch payloads`() = runBlocking {
        val singleAuto = TranslationService.parseGoogleTResponse("""[["你好","ja"]]""", expectedCount = 1)
        assertEquals(1, singleAuto.size)
        assertEquals("你好", singleAuto[0].translatedText)
        assertEquals("ja", singleAuto[0].detectedSourceLang)

        val singleExplicit = TranslationService.parseGoogleTResponse("""["畫得太好看了"]""", expectedCount = 1)
        assertEquals(1, singleExplicit.size)
        assertEquals("畫得太好看了", singleExplicit[0].translatedText)
        assertEquals("", singleExplicit[0].detectedSourceLang)

        val batchAuto = TranslationService.parseGoogleTResponse("""[["你好","ja"],["谢谢","ja"]]""", expectedCount = 2)
        assertEquals(listOf("你好", "谢谢"), batchAuto.map { it.translatedText })
        assertEquals(listOf("ja", "ja"), batchAuto.map { it.detectedSourceLang })

        val batchExplicit = TranslationService.parseGoogleTResponse("""["畫得太好看了","這個故事很棒"]""", expectedCount = 2)
        assertEquals(listOf("畫得太好看了", "這個故事很棒"), batchExplicit.map { it.translatedText })

        var capturedBody = ""
        val tCalls = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/translate_a/single") { ex ->
                ex.responseHeaders.add("Location", "http://127.0.0.1:${address.port}/sorry/index")
                ex.sendResponseHeaders(302, -1)
                ex.close()
            }
            createContext("/translate_a/t") { ex ->
                tCalls.incrementAndGet()
                capturedBody = ex.requestBody.bufferedReader().readText()
                val body = """[["你好","ja"],["谢谢","ja"]]""".toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            start()
        }
        try {
            val service = TranslationService(
                googleEndpoint = "http://127.0.0.1:${server.address.port}/translate_a/single",
                allowLoopbackForTest = true,
            )
            val config = TranslationConfig(
                provider = TranslationProvider.GOOGLE,
                targetLanguage = TranslationTargetLanguage.ZH_CN,
            )
            val out = service.translateBatch(listOf("こんにちは", "ありがとう"), config, "zh-CN")
            assertEquals(listOf("你好", "谢谢"), out)
            assertEquals(1, tCalls.get())
            assertEquals(2, Regex("(^|&)q=").findAll(capturedBody).count())
            assertFalse("must not send ### markers to /translate_a/t", capturedBody.contains("%23%23%23"))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `google translate batch fails fast without amplifying requests when all routes return 302`() = runBlocking {
        val totalCalls = AtomicInteger()
        val sorryHits = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/translate_a/single") { ex ->
                totalCalls.incrementAndGet()
                ex.responseHeaders.add("Location", "http://127.0.0.1:${address.port}/sorry/index")
                ex.sendResponseHeaders(302, -1)
                ex.close()
            }
            createContext("/translate_a/t") { ex ->
                totalCalls.incrementAndGet()
                ex.responseHeaders.add("Location", "http://127.0.0.1:${address.port}/sorry/index")
                ex.sendResponseHeaders(302, -1)
                ex.close()
            }
            createContext("/sorry/index") { ex ->
                sorryHits.incrementAndGet()
                ex.sendResponseHeaders(200, 0)
                ex.close()
            }
            start()
        }
        try {
            val service = TranslationService(
                googleEndpoint = "http://127.0.0.1:${server.address.port}/translate_a/single",
                allowLoopbackForTest = true,
            )
            val config = TranslationConfig(
                provider = TranslationProvider.GOOGLE,
                targetLanguage = TranslationTargetLanguage.ZH_CN,
            )
            val ex = runCatching {
                service.translateBatch(listOf("段落一", "段落二", "段落三", "段落四"), config, "zh-CN")
            }.exceptionOrNull()
            assertTrue("expected TranslationException", ex is TranslationException)
            assertEquals(302, (ex as TranslationException).code)
            assertEquals(0, sorryHits.get())
            assertEquals(4, totalCalls.get())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `arabic target language resolves, detects scripts accurately, and recognizes arabic refusals`() {
        assertEquals("ar", TranslationTargetLanguage.resolveGoogleCode(TranslationTargetLanguage.FOLLOW_APP, "ar-SA"))
        assertEquals("ar", TranslationTargetLanguage.resolveGoogleCode(TranslationTargetLanguage.AR, "zh-CN"))
        assertEquals("Arabic", TranslationTargetLanguage.resolvePromptName(TranslationTargetLanguage.FOLLOW_APP, "ar-EG"))

        assertFalse(TranslationService.needsTranslation("مرحبا بالعالم!", "ar"))
        assertFalse(TranslationService.needsTranslation("هذا OC رائع", "ar"))
        assertFalse(TranslationService.needsTranslation("١٢٣٤٥", "ar"))
        assertTrue(TranslationService.needsTranslation("こんにちは", "ar"))
        assertTrue(TranslationService.needsTranslation("Amazing lighting!", "ar"))
        assertTrue(TranslationService.needsTranslation("画得太好看了", "ar"))

        assertTrue(TranslationService.needsTranslation("رسم جميل جداً!", "zh-CN"))
        assertTrue(TranslationService.needsTranslation("رسم جميل جداً!", "en"))
        assertTrue(TranslationService.needsTranslation("رسم جميل جداً!", "ja"))

        assertTrue(TranslationService.isLlmRefusal("عذراً، لا أستطيع ترجمة هذا المحتوى.", "مرحبا"))
        assertTrue(TranslationService.isLlmRefusal("لا يمكنني ترجمة محتوى للبالغين.", "مرحبا"))
        assertFalse(TranslationService.isLlmRefusal("عذراً، تأخرت اليوم.", "ごめん、遅れた。"))
    }

    @Test
    fun `llm base url rejects embedded credentials, query parameters, and fragments`() = runBlocking {
        val service = TranslationService()
        val unsafeUrls = listOf(
            "https://user:pass@api.example.com/v1",
            "https://api.example.com/v1?key=sk-secret-123456",
            "https://api.example.com/v1#frag",
            "http://user:pass@192.168.1.10:11434/v1",
            "http://192.168.1.10:11434/v1?key=sk-secret-123456",
            "http://192.168.1.10:11434/v1#frag",
        )
        for (unsafe in unsafeUrls) {
            assertFalse("expected unsafe: $unsafe", TranslationService.isSafeExportBaseUrl(unsafe))
            assertFalse("expected unsafe llm: $unsafe", TranslationService.isSafeExportLlmBaseUrl(unsafe))
            val cfg = TranslationConfig(
                provider = TranslationProvider.CUSTOM_LLM,
                llmBaseUrl = unsafe,
                llmModel = "gpt-4o-mini",
                llmApiKey = "sk-test-123456",
            )
            assertTrue(runCatching { service.translate("hello", cfg, "zh-CN", allowMachineFallback = false) }.exceptionOrNull() is TranslationException)
            assertTrue(runCatching { service.fetchModels(cfg) }.exceptionOrNull() is TranslationException)
            assertTrue(runCatching { service.searchTagName("test", cfg, "zh-CN") }.exceptionOrNull() is TranslationException)
        }
        assertTrue(TranslationService.isSafeExportBaseUrl("https://api.example.com/v1"))
        assertFalse(TranslationService.isSafeExportBaseUrl("http://192.168.1.10:11434/v1"))
        assertTrue(TranslationService.isSafeExportLlmBaseUrl("https://api.example.com/v1"))
        assertTrue(TranslationService.isSafeExportLlmBaseUrl("http://192.168.1.10:11434/v1"))
    }

    @Test
    fun `streaming llm read failure redacts api key and rejects oversized response`() = runBlocking {
        val secretKey = "sk-stream-secret-999999"
        val failingStreamClient = okhttp3.OkHttpClient.Builder()
            .addInterceptor { chain ->
                val failingSource = object : okio.Source {
                    override fun read(sink: okio.Buffer, byteCount: Long): Long {
                        throw java.io.IOException("stream reset for $secretKey")
                    }
                    override fun timeout(): okio.Timeout = okio.Timeout.NONE
                    override fun close() = Unit
                }
                val body = object : okhttp3.ResponseBody() {
                    override fun contentType() = "text/event-stream".toMediaTypeOrNull()
                    override fun contentLength() = -1L
                    override fun source() = failingSource.buffer()
                }
                okhttp3.Response.Builder()
                    .request(chain.request())
                    .protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .header("Content-Type", "text/event-stream")
                    .body(body)
                    .build()
            }
            .build()
        val failService = TranslationService(allowLoopbackForTest = true, customClient = failingStreamClient)
        val cfg = TranslationConfig(
            provider = TranslationProvider.CUSTOM_LLM,
            llmBaseUrl = "https://api.example.com/v1",
            llmModel = "test-model",
            llmApiKey = secretKey,
            fallbackProvider = TranslationProvider.OFF,
        )
        val streamErr = runCatching {
            failService.translateBatchStreaming(listOf("テスト"), cfg, "zh-CN") { _, _, _ -> }
        }.exceptionOrNull()
        assertTrue("expected TranslationException, got $streamErr", streamErr is TranslationException)
        assertFalse("secret leaked in ${streamErr?.message}", streamErr?.message.orEmpty().contains(secretKey))

        val hugeClient = okhttp3.OkHttpClient.Builder()
            .addInterceptor { chain ->
                val body = " ".repeat(4 * 1024 * 1024 + 64)
                    .toResponseBody("application/json".toMediaTypeOrNull())
                okhttp3.Response.Builder()
                    .request(chain.request())
                    .protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body)
                    .build()
            }
            .build()
        val hugeService = TranslationService(allowLoopbackForTest = true, customClient = hugeClient)
        val sizeErr = runCatching {
            hugeService.fetchModels(cfg)
        }.exceptionOrNull()
        assertTrue("expected TranslationException for oversized body, got $sizeErr", sizeErr is TranslationException)
        assertTrue(sizeErr?.message.orEmpty().contains("too large", ignoreCase = true))
    }

    @Test
    fun `custom and LAN endpoints allow empty apiKey while official presets require it`() {
        val lanNoKey = TranslationConfig(
            provider = TranslationProvider.CUSTOM_LLM,
            llmBaseUrl = "http://192.168.50.5:8080/v1",
            llmModel = "Qwen",
            llmApiKey = "",
        )
        assertFalse(lanNoKey.requiresApiKey)
        assertTrue(lanNoKey.isCustomLlmReady)

        val customDomainNoKey = TranslationConfig(
            provider = TranslationProvider.CUSTOM_LLM,
            llmBaseUrl = "https://llm.example.com/v1",
            llmModel = "local-model",
            llmApiKey = "   ",
        )
        assertFalse(customDomainNoKey.requiresApiKey)
        assertTrue(customDomainNoKey.isCustomLlmReady)

        val openAiNoKey = TranslationConfig(
            provider = TranslationProvider.CUSTOM_LLM,
            llmBaseUrl = "https://api.openai.com/v1",
            llmModel = "gpt-4o-mini",
            llmApiKey = "",
        )
        assertTrue(openAiNoKey.requiresApiKey)
        assertFalse(openAiNoKey.isCustomLlmReady)

        val deepSeekNoKey = TranslationConfig(
            provider = TranslationProvider.CUSTOM_LLM,
            llmBaseUrl = "https://api.deepseek.com/v1",
            llmModel = "deepseek-chat",
            llmApiKey = "",
        )
        assertTrue(deepSeekNoKey.requiresApiKey)
        assertFalse(deepSeekNoKey.isCustomLlmReady)
        assertTrue(deepSeekNoKey.copy(llmApiKey = "sk-test").isCustomLlmReady)
    }

    @Test
    fun `LAN LLM calls fail fast without permission and do not silently fall back to Google`() = runBlocking {
        val service = TranslationService(
            cacheFile = java.io.File.createTempFile("trans_lan_test", ".json").apply { deleteOnExit() },
            isLocalNetworkAccessGranted = { false },
        )
        val cfg = TranslationConfig(
            provider = TranslationProvider.CUSTOM_LLM,
            fallbackProvider = TranslationProvider.GOOGLE,
            llmBaseUrl = "http://192.168.50.5:8080/v1",
            llmModel = "Qwen",
            llmApiKey = "",
        )

        val t0 = System.nanoTime()
        val fetchErr = runCatching { service.fetchModels(cfg) }.exceptionOrNull()
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
        assertTrue("expected LocalNetworkPermissionRequiredException, got $fetchErr", fetchErr is LocalNetworkPermissionRequiredException)
        assertTrue(fetchErr!!.isLocalNetworkPermissionRequired())
        assertTrue("expected fast failure (<1000ms), took ${elapsedMs}ms", elapsedMs < 1000L)

        val testErr = runCatching { service.testConnection(cfg, "zh-CN") }.exceptionOrNull()
        assertTrue("expected LocalNetworkPermissionRequiredException, got $testErr", testErr is LocalNetworkPermissionRequiredException)

        val translateErr = runCatching { service.translate("こんにちは", cfg, "zh-CN") }.exceptionOrNull()
        assertTrue("expected LocalNetworkPermissionRequiredException (no Google fallback), got $translateErr", translateErr is LocalNetworkPermissionRequiredException)

        val streamErr = runCatching {
            service.translateBatchStreaming(listOf("こんにちは", "さようなら"), cfg, "zh-CN") { _, _, _ -> }
        }.exceptionOrNull()
        assertTrue("expected LocalNetworkPermissionRequiredException on stream (no Google fallback), got $streamErr", streamErr is LocalNetworkPermissionRequiredException)
    }
}
