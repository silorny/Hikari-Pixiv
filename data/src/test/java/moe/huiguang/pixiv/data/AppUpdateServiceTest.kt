package moe.huiguang.pixiv.data

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import moe.huiguang.pixiv.data.net.AppUpdateService
import moe.huiguang.pixiv.data.net.UpdateCheckResult
import moe.huiguang.pixiv.data.store.InMemoryKeyValueStore
import moe.huiguang.pixiv.data.store.PaperTheme
import moe.huiguang.pixiv.data.store.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress

class AppUpdateServiceTest {

    @Test
    fun `compareVersions orders stable and prerelease versions accurately`() {
        assertTrue(AppUpdateService.compareVersions("0.1.3", "0.1.2-beta.10") > 0)
        assertTrue(AppUpdateService.compareVersions("0.1.2", "0.1.2-beta.10") > 0)
        assertTrue(AppUpdateService.compareVersions("0.1.2-beta.11", "0.1.2-beta.10") > 0)
        assertTrue(AppUpdateService.compareVersions("v0.1.2-beta.10", "0.1.2-beta.10") == 0)
        assertTrue(AppUpdateService.compareVersions("0.1.2-beta.9", "0.1.2-beta.10") < 0)
    }

    @Test
    fun `checkForUpdate parses release json and downloads apk over isolated client`() = runBlocking {
        val fakeApkBytes = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 1, 2, 3, 4)
        lateinit var serverUrl: String
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/releases") { ex ->
                val json = """
                    [{
                      "tag_name":"v0.1.3",
                      "published_at":"2026-11-25T08:00:00Z",
                      "body":"- 新增自訂分享格式\n- 優化效能",
                      "html_url":"https://github.com/silorny/Hikari-Pixiv/releases/tag/v0.1.3",
                      "assets":[{"name":"huiguang-v0.1.3.apk","size":8,"browser_download_url":"$serverUrl/download.apk"}]
                    }]
                """.trimIndent().toByteArray(Charsets.UTF_8)
                ex.sendResponseHeaders(200, json.size.toLong())
                ex.responseBody.use { it.write(json) }
            }
            createContext("/download.apk") { ex ->
                ex.sendResponseHeaders(200, fakeApkBytes.size.toLong())
                ex.responseBody.use { it.write(fakeApkBytes) }
            }
            start()
        }
        serverUrl = "http://127.0.0.1:${server.address.port}"
        try {
            val service = AppUpdateService(baseApiUrl = "$serverUrl/releases", allowLoopbackForTest = true)
            val result = service.checkForUpdate("0.1.2-beta.10")
            assertTrue(result is UpdateCheckResult.UpdateAvailable)
            val release = (result as UpdateCheckResult.UpdateAvailable).release
            assertEquals("0.1.3", release.versionName)
            assertEquals("2026.11.25", release.publishedDate)
            assertEquals("• 新增自訂分享格式\n• 優化效能", release.releaseNotes)

            val tempDir = File(System.getProperty("java.io.tmpdir"), "huiguang_update_test_${System.nanoTime()}")
            val target = File(tempDir, "update.apk")
            try {
                service.downloadApk(release.apkDownloadUrl!!, target) { _, _ -> }
                assertTrue(target.isFile)
                assertEquals(8L, target.length())
            } finally {
                tempDir.deleteRecursively()
            }

            val upToDate = service.checkForUpdate("0.1.3")
            assertTrue(upToDate is UpdateCheckResult.UpToDate)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `resetReaderStyle restores typography defaults and skippedUpdateTag persists`() {
        val store = SettingsStore(InMemoryKeyValueStore())
        store.setReaderFontSize(22)
        store.setReaderWeight(700)
        store.setReaderIndent(false)
        store.setReaderPaperTheme(PaperTheme.SAGE)
        store.setReaderLineSpacing(2.2f)
        store.setSkippedUpdateTag("v0.1.3")

        assertEquals("v0.1.3", store.current.skippedUpdateTag)
        store.resetReaderStyle()
        assertEquals(17, store.current.reader.fontSize)
        assertEquals(400, store.current.reader.weight)
        assertEquals(true, store.current.reader.indent)
        assertEquals(PaperTheme.SYSTEM, store.current.reader.paperTheme)
        assertEquals(1.9f, store.current.reader.lineSpacing, 0.001f)
    }

    @Test
    fun `isAllowedReleaseHtmlUrl accepts only repo github prefix`() {
        assertTrue(AppUpdateService.isAllowedReleaseHtmlUrl("https://github.com/silorny/Hikari-Pixiv/releases/tag/v0.1.3"))
        assertFalse(AppUpdateService.isAllowedReleaseHtmlUrl("https://github.com/evil/repo/releases"))
        assertFalse(AppUpdateService.isAllowedReleaseHtmlUrl("http://github.com/silorny/Hikari-Pixiv/releases"))
        assertFalse(AppUpdateService.isAllowedReleaseHtmlUrl("javascript:alert(1)"))
    }

    @Test
    fun `isAllowedApkDownloadUrl accepts only official release downloads`() {
        assertTrue(
            AppUpdateService.isAllowedApkDownloadUrl(
                "https://github.com/silorny/Hikari-Pixiv/releases/download/v0.1.3/app.apk",
            ),
        )
        assertFalse(
            AppUpdateService.isAllowedApkDownloadUrl(
                "https://github.com/evil/repo/releases/download/v0.1.3/app.apk",
            ),
        )
        assertFalse(
            AppUpdateService.isAllowedApkDownloadUrl(
                "http://github.com/silorny/Hikari-Pixiv/releases/download/v0.1.3/app.apk",
            ),
        )
    }

    @Test
    fun `checkForUpdate falls back to web atom and expanded assets when API returns 403`() = runBlocking {
        lateinit var serverUrl: String
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/api/releases") { ex ->
                val msg = """{"message":"API rate limit exceeded"}""".toByteArray(Charsets.UTF_8)
                ex.sendResponseHeaders(403, msg.size.toLong())
                ex.responseBody.use { it.write(msg) }
            }
            createContext("/web/releases.atom") { ex ->
                val atom = """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <feed xmlns="http://www.w3.org/2005/Atom">
                      <entry>
                        <id>tag:github.com,2008:Repository/1/v0.1.4</id>
                        <updated>2026-11-25T10:00:00Z</updated>
                        <link rel="alternate" type="text/html" href="https://github.com/silorny/Hikari-Pixiv/releases/tag/v0.1.4"/>
                        <title>Hikari v0.1.4</title>
                        <content type="html">&lt;h2&gt;更新说明&lt;/h2&gt;&lt;ul&gt;&lt;li&gt;修复 403 限流&lt;/li&gt;&lt;/ul&gt;</content>
                      </entry>
                    </feed>
                """.trimIndent().toByteArray(Charsets.UTF_8)
                ex.sendResponseHeaders(200, atom.size.toLong())
                ex.responseBody.use { it.write(atom) }
            }
            createContext("/web/releases/expanded_assets/v0.1.4") { ex ->
                val padding = "0".repeat(2000)
                val html = """
                    <ul>
                      <li>
                        <a href="/web/releases/download/v0.1.4/Hikari-v0.1.4.apk">Hikari-v0.1.4.apk</a>
                        <span data-sha="$padding">sha256</span>
                        <span class="color-fg-muted">4.20 MB</span>
                      </li>
                    </ul>
                """.trimIndent().toByteArray(Charsets.UTF_8)
                ex.sendResponseHeaders(200, html.size.toLong())
                ex.responseBody.use { it.write(html) }
            }
            start()
        }
        serverUrl = "http://127.0.0.1:${server.address.port}"
        try {
            val service = AppUpdateService(
                baseApiUrl = "$serverUrl/api/releases",
                allowLoopbackForTest = true,
                webBaseUrl = "$serverUrl/web",
            )
            val result = service.checkForUpdate("0.1.3")
            assertTrue(result is UpdateCheckResult.UpdateAvailable)
            val release = (result as UpdateCheckResult.UpdateAvailable).release
            assertEquals("0.1.4", release.versionName)
            assertEquals("2026.11.25", release.publishedDate)
            assertEquals("更新说明\n• 修复 403 限流", release.releaseNotes)
            assertEquals("$serverUrl/web/releases/download/v0.1.4/Hikari-v0.1.4.apk", release.apkDownloadUrl)
            assertEquals("4.2 MB", release.formattedSize)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `clearDownloadedUpdates deletes updates directory`() {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "huiguang_clear_updates_${System.nanoTime()}")
        val updatesDir = File(tempDir, "updates").apply { mkdirs() }
        val apkFile = File(updatesDir, "huiguang-update.apk").apply { writeText("test") }
        assertTrue(apkFile.isFile)
        AppUpdateService.clearDownloadedUpdates(tempDir)
        assertFalse(updatesDir.exists())
        tempDir.deleteRecursively()
    }

    @Test
    fun `parseReleases selects localized changelog by heading markers`() {
        val json = """
            [
              {
                "tag_name": "v0.1.9",
                "published_at": "2026-12-01T01:00:00Z",
                "html_url": "https://github.com/silorny/Hikari-Pixiv/releases/tag/v0.1.9",
                "body": "## 简体中文\n- 新增多语言更新说明\n- 优化更新弹窗\n\n---\n\n## 繁體中文\n- 新增多語言更新說明\n- 優化更新彈窗\n\n---\n\n## English\n- Add localized update notes\n- Refine update bottom sheet\n\n---\n\n## 日本語\n- 多言語リリースノートに対応\n- アップデート画面を改善",
                "assets": []
              }
            ]
        """.trimIndent()
        val parsed = AppUpdateService.parseReleases(json).single()
        assertEquals("• 新增多语言更新说明\n• 优化更新弹窗", parsed.releaseNotesFor("zh-CN"))
        assertEquals("• 新增多語言更新說明\n• 優化更新彈窗", parsed.releaseNotesFor("zh-HK"))
        assertEquals("• 新增多語言更新說明\n• 優化更新彈窗", parsed.releaseNotesFor("zh-Hant-TW"))
        assertEquals("• Add localized update notes\n• Refine update bottom sheet", parsed.releaseNotesFor("en"))
        assertEquals("• Add localized update notes\n• Refine update bottom sheet", parsed.releaseNotesFor("en-US"))
        assertEquals("• 多言語リリースノートに対応\n• アップデート画面を改善", parsed.releaseNotesFor("ja"))
        assertEquals("• 多言語リリースノートに対応\n• アップデート画面を改善", parsed.releaseNotesFor("ja-JP"))
    }

    @Test
    fun `parseReleases supports HTML comment markers and falls back cleanly`() {
        val json = """
            [
              {
                "tag_name": "v0.1.6",
                "published_at": "2026-11-27T02:00:00Z",
                "html_url": "https://github.com/silorny/Hikari-Pixiv/releases/tag/v0.1.6",
                "body": "<!-- lang:zh-CN -->\n- 仅包含简体与英文\n<!-- /lang -->\n<!-- lang:en -->\n- Simplified and English only\n<!-- /lang -->",
                "assets": []
              }
            ]
        """.trimIndent()
        val parsed = AppUpdateService.parseReleases(json).single()
        assertEquals("• 仅包含简体与英文", parsed.releaseNotesFor("zh-CN"))
        assertEquals("• 仅包含简体与英文", parsed.releaseNotesFor("zh-HK"))
        assertEquals("• Simplified and English only", parsed.releaseNotesFor("en"))
        assertEquals("• Simplified and English only", parsed.releaseNotesFor("ja-JP"))
        assertFalse(parsed.releaseNotes.contains("lang:"))
    }

    @Test
    fun `parseAtomReleases preserves multi-language changelog sections`() {
        val atom = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <entry>
                <id>tag:github.com,2008:Repository/1/v0.1.7</id>
                <updated>2026-11-27T03:00:00Z</updated>
                <link rel="alternate" type="text/html" href="https://github.com/silorny/Hikari-Pixiv/releases/tag/v0.1.7"/>
                <title>Hikari v0.1.7</title>
                <content type="html">&lt;!-- lang:zh-CN --&gt;&lt;ul&gt;&lt;li&gt;修复问题&lt;/li&gt;&lt;/ul&gt;&lt;!-- lang:zh-HK --&gt;&lt;ul&gt;&lt;li&gt;修復問題&lt;/li&gt;&lt;/ul&gt;&lt;!-- lang:en --&gt;&lt;ul&gt;&lt;li&gt;Bug fixes&lt;/li&gt;&lt;/ul&gt;&lt;!-- lang:ja --&gt;&lt;ul&gt;&lt;li&gt;不具合修正&lt;/li&gt;&lt;/ul&gt;</content>
              </entry>
            </feed>
        """.trimIndent()
        val parsed = AppUpdateService.parseAtomReleases(atom, "https://github.com/silorny/Hikari-Pixiv").single()
        assertEquals("• 修复问题", parsed.releaseNotesFor("zh-CN"))
        assertEquals("• 修復問題", parsed.releaseNotesFor("zh-HK"))
        assertEquals("• Bug fixes", parsed.releaseNotesFor("en"))
        assertEquals("• 不具合修正", parsed.releaseNotesFor("ja-JP"))
        assertFalse(parsed.releaseNotes.contains("__LANG_MARKER__"))
    }

    @Test
    fun `single language changelog passes through unchanged across locales`() {
        val json = """
            [
              {
                "tag_name": "v0.1.8",
                "published_at": "2026-11-27T04:00:00Z",
                "html_url": "https://github.com/silorny/Hikari-Pixiv/releases/tag/v0.1.8",
                "body": "- Fix English font rendering\n- Improve Chinese layout",
                "assets": []
              }
            ]
        """.trimIndent()
        val parsed = AppUpdateService.parseReleases(json).single()
        assertTrue(parsed.localizedReleaseNotes.isEmpty())
        assertEquals("• Fix English font rendering\n• Improve Chinese layout", parsed.releaseNotesFor("zh-CN"))
        assertEquals("• Fix English font rendering\n• Improve Chinese layout", parsed.releaseNotesFor("zh-HK"))
        assertEquals("• Fix English font rendering\n• Improve Chinese layout", parsed.releaseNotesFor("en"))
    }

    @Test
    fun `parseReleases and parseAtomReleases support GitHub collapsible details language switcher`() {
        val collapsibleBody = """
            <details open>
            <summary>简体中文</summary>

            - 新增自定义推荐体验
            - 修复外链直达

            </details>

            <details>
            <summary>繁體中文（香港）</summary>

            - 新增自訂推薦體驗
            - 修復外連直達

            </details>

            <details>
            <summary>🌐 English</summary>

            - Improve feed discovery
            - Fix external app links

            </details>

            <details>
            <summary>日本語</summary>

            - おすすめ表示を改善
            - 外部リンク連携を修正

            </details>
        """.trimIndent().replace("\n", "\\n").replace("\"", "\\\"")

        val json = """
            [
              {
                "tag_name": "v0.3.0",
                "published_at": "2026-12-06T08:00:00Z",
                "html_url": "https://github.com/silorny/Hikari-Pixiv/releases/tag/v0.3.0",
                "body": "$collapsibleBody",
                "assets": []
              }
            ]
        """.trimIndent()
        val parsed = AppUpdateService.parseReleases(json).single()
        assertEquals("• 新增自定义推荐体验\n• 修复外链直达", parsed.releaseNotesFor("zh-CN"))
        assertEquals("• 新增自訂推薦體驗\n• 修復外連直達", parsed.releaseNotesFor("zh-HK"))
        assertEquals("• Improve feed discovery\n• Fix external app links", parsed.releaseNotesFor("en"))
        assertEquals("• おすすめ表示を改善\n• 外部リンク連携を修正", parsed.releaseNotesFor("ja"))
        assertFalse(parsed.releaseNotes.contains("<details", ignoreCase = true))
        assertFalse(parsed.releaseNotes.contains("<summary", ignoreCase = true))

        val atom = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <entry>
                <id>tag:github.com,2008:Repository/1/v0.3.0</id>
                <updated>2026-12-06T08:00:00Z</updated>
                <link rel="alternate" type="text/html" href="https://github.com/silorny/Hikari-Pixiv/releases/tag/v0.3.0"/>
                <title>Hikari v0.3.0</title>
                <content type="html">&lt;details open=""&gt;&lt;summary&gt;简体中文&lt;/summary&gt;&lt;ul&gt;&lt;li&gt;新增功能&lt;/li&gt;&lt;/ul&gt;&lt;/details&gt;&lt;details&gt;&lt;summary&gt;English&lt;/summary&gt;&lt;ul&gt;&lt;li&gt;New features&lt;/li&gt;&lt;/ul&gt;&lt;/details&gt;</content>
              </entry>
            </feed>
        """.trimIndent()
        val parsedAtom = AppUpdateService.parseAtomReleases(atom, "https://github.com/silorny/Hikari-Pixiv").single()
        assertEquals("• 新增功能", parsedAtom.releaseNotesFor("zh-CN"))
        assertEquals("• New features", parsedAtom.releaseNotesFor("en-US"))
        // Arabic falls back to English when no Arabic changelog section is provided.
        assertEquals("• New features", parsedAtom.releaseNotesFor("ar-SA"))
    }

    @Test
    fun `arabic changelog key and localized section are parsed accurately`() {
        assertEquals("ar", AppUpdateService.canonicalLanguageKey("ar-SA"))
        assertEquals("ar", AppUpdateService.canonicalLanguageKey("ar_EG"))
        val body = """
            <details>
            <summary>العربية</summary>

            - دعم اللغة العربية واتجاه RTL
            - إصلاح ترجمة Google

            </details>
            <details>
            <summary>English</summary>

            - Add Arabic support

            </details>
        """.trimIndent()
        val parsed = AppUpdateService.parseLocalizedChangelogs(body)
        assertEquals("• دعم اللغة العربية واتجاه RTL\n• إصلاح ترجمة Google", parsed["ar"])
        assertEquals("• Add Arabic support", parsed["en"])
    }

    @Test(expected = java.io.IOException::class)
    fun `parseAtomReleases rejects doctype XXE payloads`() {
        val malicious = """<!DOCTYPE feed [<!ENTITY xxe SYSTEM "file:///etc/passwd">]><feed xmlns="http://www.w3.org/2005/Atom"/>"""
        AppUpdateService.parseAtomReleases(malicious, "https://github.com/silorny/Hikari-Pixiv")
    }

    @Test
    fun `downloadApk rejects files with only 2-byte PK header`() = runBlocking {
        val fakeBytes = byteArrayOf(0x50, 0x4B, 0x00, 0x00, 1, 2, 3, 4)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/bad.apk") { ex ->
                ex.sendResponseHeaders(200, fakeBytes.size.toLong())
                ex.responseBody.use { it.write(fakeBytes) }
            }
            start()
        }
        val tempDir = File(System.getProperty("java.io.tmpdir"), "huiguang_bad_apk_${System.nanoTime()}")
        try {
            val service = AppUpdateService(baseApiUrl = "http://127.0.0.1:${server.address.port}/releases", allowLoopbackForTest = true)
            val err = runCatching {
                service.downloadApk("http://127.0.0.1:${server.address.port}/bad.apk", File(tempDir, "bad.apk")) { _, _ -> }
            }.exceptionOrNull()
            assertTrue(err is java.io.IOException)
            assertFalse(File(tempDir, "bad.apk").exists())
        } finally {
            tempDir.deleteRecursively()
            server.stop(0)
        }
    }
}
