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

    @Test
    fun `v0_4_0_1 four-language release notes parse cleanly with ar falling back to en`() {
        val body = """
            <details open>
            <summary>简体中文</summary>

            ### 🐛 问题修复
            - 小说阅读器翻页模式：修复连续点击左右边缘翻页不畅的问题，提升连续滑动跟手度；点击左右边缘翻页时不再反复弹出或收起工具栏。
            - 双语模式标题：修复小说标题重复显示的问题，顶栏仅保留原标题，正文标题区清晰对照展示译文与原标题。
            - 双语模式分隔符：修复「***」「――――」「◇」等纯符号分隔行被误翻译并重复显示的问题。

            ### ✨ 体验优化与新增
            - 小说阅读器「翻页动画」新增 3 种效果：「仿真」「段落接续」「覆盖」（保留原有「滑动」）。
            - 小说阅读器附图查看支持一镜到底过渡动画，并优化大图加载与多图切换返回时的画面衔接。
            - 优化小说阅读器顶栏全文搜索栏的展开与收起动画。
            - 系列小说正文末尾新增系列导航卡片，展示下一话封面、标题、所属系列与作者，支持直接「继续阅读」或「查看系列全部话数」；若为最新一话则提示「本话为系列最新」。

            ### 🙏 致谢
            - 「段落接续」翻页动画的交互创意受开源项目 mikufoxxx/Wenku8_Flutter（https://github.com/mikufoxxx/Wenku8_Flutter）启发，特此致谢。

            </details>

            <details>
            <summary>繁體中文（香港）</summary>

            ### 🐛 問題修復
            - 小說閱讀器翻頁模式：修復連續點按左右邊緣翻頁不暢的問題，提升連續滑動跟手度；點按左右邊緣翻頁時不再反覆顯示或收起工具列。
            - 雙語模式標題：修復小說標題重複顯示的問題，頂欄僅保留原標題，正文標題區清晰對照顯示譯文與原標題。
            - 雙語模式分隔符：修復「***」「――――」「◇」等純符號分隔行被誤翻譯並重複顯示的問題。

            ### ✨ 體驗優化與新增
            - 小說閱讀器「翻頁動畫」新增 3 種效果：「仿真」「段落接續」「覆蓋」（保留原有「滑動」）。
            - 小說閱讀器附圖檢視支援一鏡到底過渡動畫，並優化大圖載入與多圖切換返回時的畫面銜接。
            - 優化小說閱讀器頂欄全文搜尋欄的展開與收起動畫。
            - 系列小說正文末尾新增系列導航卡片，顯示下一話封面、標題、所屬系列與作者，支援直接「繼續閱讀」或「查看系列全部話數」；若為最新一話則提示「本話為系列最新」。

            ### 🙏 致謝
            - 「段落接續」翻頁動畫的互動創意受開源專案 mikufoxxx/Wenku8_Flutter（https://github.com/mikufoxxx/Wenku8_Flutter）啟發，特此致謝。

            </details>

            <details>
            <summary>English</summary>

            ### 🐛 Bug Fixes
            - Novel reader paged mode: fixed consecutive left/right tap page turning and improved continuous swipe responsiveness; tapping the left or right edge no longer repeatedly toggles the toolbar.
            - Bilingual mode title: fixed duplicate novel title display; the top bar now shows only the original title, while the body heading cleanly contrasts the translated and original titles.
            - Bilingual mode dividers: fixed pure symbol divider lines (such as "***", "――――", and "◇") being unnecessarily translated and duplicated.

            ### ✨ Improvements & New Features
            - Added 3 new options under "Page turn animation" in novel reader settings: Curl, Wave, and Cover (alongside the existing Slide option).
            - Added shared-element transition animations when opening embedded novel illustrations, with smoother visual continuity during loading and multi-image return.
            - Polished the expand and collapse animation of the full-text search bar in the novel reader top bar.
            - Added a series navigation card at the end of series novels displaying the cover, next episode title, series title, and author, with actions to "Continue reading" or "View all episodes" (or a "Latest episode in series" notice on the newest entry).

            ### 🙏 Acknowledgements
            - The Wave page-turn animation was inspired by the interaction design of mikufoxxx/Wenku8_Flutter (https://github.com/mikufoxxx/Wenku8_Flutter). Thanks to the project for the creative inspiration.

            </details>

            <details>
            <summary>日本語</summary>

            ### 🐛 不具合修正
            - 小説リーダーのページ送りモード：左右端の連続タップでページがめくれにくい問題を修正し、連続スワイプの追従性を改善しました。また、左右端のタップでツールバーが繰り返し表示／非表示になる問題も解消しました。
            - 対訳モードのタイトル：小説タイトルが重複表示される問題を修正しました。上部バーには原題のみを表示し、本文見出しで訳題と原題を分かりやすく対比表示します。
            - 対訳モードの区切り記号：「***」「――――」「◇」などの記号のみの区切り行が不要に翻訳・重複表示される問題を修正しました。

            ### ✨ 改善・新機能
            - 小説リーダーの「ページめくりアニメ」に「リアル」「段落ウェーブ」「カバー」の 3 種類を追加しました（既存の「スライド」と併せて選択できます）。
            - 小説リーダーの挿絵表示でシームレスな拡大・縮小トランジションに対応し、読み込み中や複数画像切替後の戻る遷移も自然にしました。
            - 小説リーダー上部バーの全文検索バーの開閉アニメーションを滑らかに改善しました。
            - シリーズ小説の本文末尾にシリーズ移動カードを追加しました。次話のカバー・タイトル・シリーズ名・作者を表示し、「続けて読む」または「シリーズ一覧を見る」へすぐ移動できます（最新話の場合は「シリーズ最新話です」と表示）。

            ### 🙏 謝辞
            - 「段落ウェーブ」ページめくりアニメーションの演出アイデアは、オープンソースプロジェクト mikufoxxx/Wenku8_Flutter（https://github.com/mikufoxxx/Wenku8_Flutter）から着想を得ました。感謝いたします。

            </details>
        """.trimIndent()
        val parsed = AppUpdateService.parseLocalizedChangelogs(body)
        assertEquals(setOf("zh-CN", "zh-HK", "en", "ja"), parsed.keys)
        for ((lang, text) in parsed) {
            assertFalse("$lang leaked <details>", text.contains("<details", ignoreCase = true))
            assertFalse("$lang leaked <summary>", text.contains("<summary", ignoreCase = true))
            assertTrue("$lang missing Wenku8_Flutter credit", text.contains("https://github.com/mikufoxxx/Wenku8_Flutter"))
            assertTrue("$lang missing bullet points", text.contains("• "))
        }
        val escapedBody = body.replace("\n", "\\n").replace("\"", "\\\"")
        val json = """
            [
              {
                "tag_name": "v0.4.0.1",
                "published_at": "2026-12-24T12:00:00Z",
                "html_url": "https://github.com/silorny/Hikari-Pixiv/releases/tag/v0.4.0.1",
                "body": "$escapedBody",
                "assets": []
              }
            ]
        """.trimIndent()
        val release = AppUpdateService.parseReleases(json).single()
        assertEquals(parsed["zh-CN"], release.releaseNotesFor("zh-CN"))
        assertEquals(parsed["zh-HK"], release.releaseNotesFor("zh-HK"))
        assertEquals(parsed["en"], release.releaseNotesFor("en"))
        assertEquals(parsed["ja"], release.releaseNotesFor("ja-JP"))
        assertEquals(parsed["en"], release.releaseNotesFor("ar-SA"))
    }

    @Test
    fun `v0_4_0_2 four-language release notes parse cleanly with ar falling back to en`() {
        val body = """
            <details open>
            <summary>简体中文</summary>

            ### 🐛 问题修复
            - 小说搜索：修复在「标题」「标题、说明文字」模式下搜索小说（各排序方式）时出现 HTTP 400 错误的问题。
            - 收藏筛选：修复热门标签（如「女の子」）开启收藏筛选（如 500+、1000+、10000+）时返回空结果的问题，同时保持更高收藏数档位的作品完整包含、冷门标签正常返回结果。

            ### ✨ 体验优化
            - 优化收藏筛选时的加载速度与请求节奏，显著降低高收藏门槛筛选时触发平台限流与风控的概率。

            </details>

            <details>
            <summary>繁體中文（香港）</summary>

            ### 🐛 問題修復
            - 小說搜尋：修復在「標題」「標題、說明文字」模式下搜尋小說（各排序方式）時出現 HTTP 400 錯誤的問題。
            - 收藏篩選：修復熱門標籤（如「女の子」）開啟收藏篩選（如 500+、1000+、10000+）時返回空結果的問題，同時保持更高收藏數檔位的作品完整包含、冷門標籤正常返回結果。

            ### ✨ 體驗優化
            - 優化收藏篩選時的載入速度與請求節奏，顯著降低高收藏門檻篩選時觸發平台限流與風控的機率。

            </details>

            <details>
            <summary>English</summary>

            ### 🐛 Bug Fixes
            - Novel search: fixed HTTP 400 errors when searching novels in Title or Title and caption mode across all sort orders.
            - Bookmark filter: fixed popular tags (e.g., "女の子") returning no results when bookmark filters (such as 500+, 1000+, or 10000+) are enabled, while continuing to include higher bookmark tiers and keeping less-common tags working properly.

            ### ✨ Improvements
            - Improved loading speed and request pacing for bookmark-filtered searches, significantly reducing rate-limiting and risk-control triggers under high bookmark thresholds.

            </details>

            <details>
            <summary>日本語</summary>

            ### 🐛 不具合修正
            - 小説検索：「タイトル」「タイトル・キャプション」モードで小説を検索した際、すべての並び替え順で HTTP 400 エラーが発生する問題を修正しました。
            - ブックマーク数：人気タグ（例：「女の子」）でブックマーク数フィルター（500+、1000+、10000+ など）を有効にした際に結果が 0 件になる問題を修正しました。より高いブックマーク数帯の作品も漏れなく含め、マイナーなタグでも引き続き正常に取得できます。

            ### ✨ 改善
            - ブックマーク数フィルター時の読み込み速度とリクエスト間隔を改善し、高いブックマーク数条件でのレート制限やアクセス制限の発動を大幅に抑えました。

            </details>
        """.trimIndent()
        val parsed = AppUpdateService.parseLocalizedChangelogs(body)
        assertEquals(setOf("zh-CN", "zh-HK", "en", "ja"), parsed.keys)
        for ((lang, text) in parsed) {
            assertFalse("$lang leaked <details>", text.contains("<details", ignoreCase = true))
            assertFalse("$lang leaked <summary>", text.contains("<summary", ignoreCase = true))
            assertTrue("$lang missing bullet points", text.contains("• "))
            assertTrue("$lang missing HTTP 400 fix", text.contains("HTTP 400"))
        }
        val escapedBody = body.replace("\n", "\\n").replace("\"", "\\\"")
        val json = """
            [
              {
                "tag_name": "v0.4.0.2",
                "published_at": "2026-12-24T17:00:00Z",
                "html_url": "https://github.com/silorny/Hikari-Pixiv/releases/tag/v0.4.0.2",
                "body": "$escapedBody",
                "assets": []
              }
            ]
        """.trimIndent()
        val release = AppUpdateService.parseReleases(json).single()
        assertEquals(parsed["zh-CN"], release.releaseNotesFor("zh-CN"))
        assertEquals(parsed["zh-HK"], release.releaseNotesFor("zh-HK"))
        assertEquals(parsed["en"], release.releaseNotesFor("en"))
        assertEquals(parsed["ja"], release.releaseNotesFor("ja-JP"))
        assertEquals(parsed["en"], release.releaseNotesFor("ar-SA"))
    }

    @Test
    fun `v0_4_1 four-language release notes parse cleanly with ar falling back to en`() {
        val body = """
            <details open>
            <summary>简体中文</summary>

            ### ✨ 新增功能与体验升级
            - Pixiv 官方翻译优先：支持优先展示作者手动翻译与 Pixiv 官方自动翻译（官方自动翻译视 Pixiv 账号灰度开放），未覆盖时自动使用您选择的翻译引擎。
            - 漫画阅读器全面升级：新增条漫无缝滚动、日漫从右向左、从左向右翻页及双页跨页模式；配备可拖动底部进度条（含左右翻页按钮与拖动页码气泡）、阅读进度记忆、夜间降亮调节、页面总览与系列目录切换，以及跟随主题、纯黑与棋盘格画布背景。
            - 插画大图查看器升级：新增跟手下拉返回手势（支持随时打断并回弹）与沉浸式底部悬浮操作工具栏；多 P 插画同步升级底部进度条与统一悬浮材质。
            - 首页推荐与内容过滤：内容过滤页改为更简洁的单选下拉菜单，新增首页推荐来源切换（App / 网页），并支持绑定网页会话后在推荐页混排显示 R-18 作品。
            - 浏览历史升级：新增按日期分组的时间轴（今天 / 昨天 / 更早）与右侧可拖动快速定位滑块，右上角菜单支持一键切换按时间升序或降序排列。
            - 账号信息与设置优化：账号信息页新增已绑定网页会话的查看与管理入口，精简部分设置页说明文案。

            ### 🐛 问题修复
            - 首页推荐：修复此前推荐页未展示漫画作品的问题。

            </details>

            <details>
            <summary>繁體中文（香港）</summary>

            ### ✨ 新增功能與體驗升級
            - Pixiv 官方翻譯優先：支援優先顯示作者手動翻譯與 Pixiv 官方自動翻譯（官方自動翻譯視 Pixiv 帳號灰度開放），未覆蓋時自動使用您選擇的翻譯引擎。
            - 漫畫閱讀器全面升級：新增條漫無縫捲動、日漫從右向左、從左向右翻頁及雙頁跨頁模式；配備可拖動底部進度條（含左右翻頁按鈕與拖動頁碼氣泡）、閱讀進度記憶、夜間降亮調節、頁面總覽與系列目錄切換，以及跟隨主題、純黑與棋盤格畫布背景。
            - 插畫大圖檢視器升級：新增跟手下拉返回手勢（支援隨時打斷並回彈）與沉浸式底部懸浮操作工具列；多 P 插畫同步升級底部進度條與統一懸浮材質。
            - 首頁推薦與內容過濾：內容過濾頁改為更簡潔的單選下拉選單，新增首頁推薦來源切換（App / 網頁），並支援綁定網頁工作階段後在推薦頁混排顯示 R-18 作品。
            - 瀏覽歷史升級：新增按日期分組的時間軸（今天 / 昨天 / 更早）與右側可拖動快速定位滑塊，右上角選單支援一鍵切換按時間升序或降序排列。
            - 帳號資訊與設定優化：帳號資訊頁新增已綁定網頁工作階段的查看與管理入口，精簡部分設定頁說明文案。

            ### 🐛 問題修復
            - 首頁推薦：修復此前推薦頁未展示漫畫作品的問題。

            </details>

            <details>
            <summary>English</summary>

            ### ✨ New Features & Upgrades
            - Pixiv official translations first: prioritizes author-provided and official Pixiv auto-translations (auto-translation rolls out gradually by account on Pixiv), falling back to your selected engine when unavailable.
            - Overhauled manga reader: adds seamless vertical strip, RTL, LTR, and double-page spread modes, along with a draggable bottom progress scrubber (with side page-turn buttons and floating page bubble), reading progress resume, night dimming slider, page overview, series episode switching, and theme-matching, pure black, or checkerboard backgrounds.
            - Upgraded illustration viewer: adds an interruptible pull-to-dismiss gesture with rebound and an immersive bottom floating toolbar; multi-page illustrations now share the updated bottom scrubber and unified floating controls.
            - Home recommendations & content filters: switches content filters to clean single-select dropdown menus, adds a Home recommendation source option (App / Web), and supports optional R-18 mixing after binding a web session.
            - Browsing history timeline: adds date sections (Today / Yesterday / Earlier) with a draggable fast-scroll thumb and a one-tap ascending/descending time sort toggle in the menu.
            - Account info & settings polish: adds bound web session status and management in Account Info and streamlines descriptions across settings pages.

            ### 🐛 Bug Fixes
            - Home recommendations: fixed manga works not appearing in the Home feed.

            </details>

            <details>
            <summary>日本語</summary>

            ### ✨ 新機能・アップグレード
            - Pixiv 公式翻訳を優先：作者による手動翻訳と Pixiv 公式の自動翻訳（自動翻訳は Pixiv 側でアカウント単位の段階展開）を優先表示し、未対応時は選択した翻訳エンジンを使用します。
            - 漫画ビューアーを全面強化：縦スクロール・右開き・左開き・見開き 2 ページ表示に対応し、左右ページ送りボタンとドラッグ時のページ番号吹き出し付き下部シークバー、閲覧位置の保存・再開、夜間減光スライダー、ページ一覧・シリーズ一覧切替、背景設定（テーマ連動・純黒・市松模様）を追加しました。
            - イラストビューアーを強化：途中で戻せる引き下げ閉じるジェスチャーと没入型フローティングツールバーを追加し、複数ページ作品の下部シークバーと操作 UI を統一しました。
            - ホームおすすめ・コンテンツフィルタ：フィルタ項目をシンプルな単一選択メニューに変更し、ホームおすすめの取得元切替（App / Web）および Web セッション連携による R-18 混在表示に対応しました。
            - 閲覧履歴タイムライン：日付セクション（今日 / 昨日 / それ以前）と右側のドラッグ高速スクロールバーを追加し、メニューから時間順の昇順・降順をワンタップで切り替えられるようにしました。
            - アカウント情報・設定の改善：アカウント情報画面に連携済み Web セッションの確認・管理メニューを追加し、設定画面の説明文を簡潔に整えました。

            ### 🐛 不具合修正
            - ホームのおすすめ：おすすめ一覧に漫画作品が表示されない問題を修正しました。

            </details>
        """.trimIndent()
        val parsed = AppUpdateService.parseLocalizedChangelogs(body)
        assertEquals(setOf("zh-CN", "zh-HK", "en", "ja"), parsed.keys)
        for ((lang, text) in parsed) {
            assertFalse("$lang leaked <details>", text.contains("<details", ignoreCase = true))
            assertFalse("$lang leaked <summary>", text.contains("<summary", ignoreCase = true))
            assertTrue("$lang missing bullet points", text.contains("• "))
        }
        val escapedBody = body.replace("\n", "\\n").replace("\"", "\\\"")
        val json = """
            [
              {
                "tag_name": "v0.4.1",
                "published_at": "2026-12-26T12:00:00Z",
                "html_url": "https://github.com/silorny/Hikari-Pixiv/releases/tag/v0.4.1",
                "body": "$escapedBody",
                "assets": []
              }
            ]
        """.trimIndent()
        val release = AppUpdateService.parseReleases(json).single()
        assertEquals(parsed["zh-CN"], release.releaseNotesFor("zh-CN"))
        assertEquals(parsed["zh-HK"], release.releaseNotesFor("zh-HK"))
        assertEquals(parsed["en"], release.releaseNotesFor("en"))
        assertEquals(parsed["ja"], release.releaseNotesFor("ja-JP"))
        assertEquals(parsed["en"], release.releaseNotesFor("ar-SA"))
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
