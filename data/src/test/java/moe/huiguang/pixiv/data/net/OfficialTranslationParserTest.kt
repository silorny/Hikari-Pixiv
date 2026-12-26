/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.net

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import moe.huiguang.pixiv.data.model.OfficialTranslationKind
import moe.huiguang.pixiv.data.store.InMemoryKeyValueStore
import moe.huiguang.pixiv.data.store.SettingsStore
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicReference

class OfficialTranslationParserTest {

    @Test
    fun parsesManualAndAutoEntriesFromTranslationObject() {
        val json = JSONObject(
            """
            {
              "title": "元のタイトル",
              "description": "元の説明文",
              "seriesTitle": "元のシリーズ",
              "translation": {
                "title": { "type": "manual", "text": "作者译题" },
                "caption": { "type": "auto", "text": "自动译文" },
                "seriesTitle": { "type": "manual", "text": "系列译名" }
              }
            }
            """.trimIndent(),
        )
        val parsed = parseWorkOfficialTranslation(json)
        assertNotNull(parsed)
        assertEquals("作者译题", parsed!!.title?.text)
        assertEquals(OfficialTranslationKind.MANUAL, parsed.title?.kind)
        assertTrue(parsed.title!!.isManual)
        assertEquals("自动译文", parsed.caption?.text)
        assertEquals(OfficialTranslationKind.AUTO, parsed.caption?.kind)
        assertFalse(parsed.caption!!.isManual)
        assertEquals("系列译名", parsed.seriesTitle?.text)
        assertEquals(OfficialTranslationKind.MANUAL, parsed.seriesTitle?.kind)
    }

    @Test
    fun fallsBackToLegacyTitleCaptionTranslationWhenPrimaryMissingOrPartial() {
        val json = JSONObject(
            """
            {
              "title": "冬の夜",
              "caption": "寒いですね",
              "translation": {
                "title": { "type": "manual", "text": "Winter Night" },
                "caption": null
              },
              "title_caption_translation": {
                "work_title": "Should Not Override",
                "work_caption": "It is cold"
              }
            }
            """.trimIndent(),
        )
        val parsed = parseWorkOfficialTranslation(json)
        assertNotNull(parsed)
        assertEquals("Winter Night", parsed!!.title?.text)
        assertEquals(OfficialTranslationKind.MANUAL, parsed.title?.kind)
        assertEquals("It is cold", parsed.caption?.text)
        assertEquals(OfficialTranslationKind.LEGACY, parsed.caption?.kind)
    }

    @Test
    fun filtersBlankNullAndIdenticalTranslations() {
        val json = JSONObject(
            """
            {
              "title": "Hello World",
              "description": "Same text",
              "translation": {
                "title": { "type": "auto", "text": "  hello   world  " },
                "caption": { "type": "auto", "text": "null" },
                "seriesTitle": { "type": "auto", "text": "   " }
              },
              "titleCaptionTranslation": {
                "workTitle": null,
                "workCaption": "same text"
              }
            }
            """.trimIndent(),
        )
        assertNull(parseWorkOfficialTranslation(json))
    }

    @Test
    fun parsesCommentOfficialTranslationVariants() {
        val structured = JSONObject(
            """
            {
              "comment": "すごい！",
              "translation": { "type": "auto", "text": "太棒了！" }
            }
            """.trimIndent(),
        )
        val res1 = parseCommentOfficialTranslation(structured)
        assertEquals("太棒了！", res1?.text)
        assertEquals(OfficialTranslationKind.AUTO, res1?.kind)

        val snake = JSONObject(
            """
            {
              "comment": "Nice art",
              "translated_comment": "画得真好"
            }
            """.trimIndent(),
        )
        assertEquals("画得真好", parseCommentOfficialTranslation(snake)?.text)

        val same = JSONObject(
            """
            {
              "comment": "OK",
              "translatedComment": "ok"
            }
            """.trimIndent(),
        )
        assertNull(parseCommentOfficialTranslation(same))
    }

    @Test
    fun webApiAppendsLangAndParsesIllustAndNovelOfficialTranslations() = runBlocking {
        val lastQuery = AtomicReference("")
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/ajax/illust/123") { ex ->
            lastQuery.set(ex.requestURI.rawQuery.orEmpty())
            val body = """
                {
                  "error": false,
                  "body": {
                    "illustId": "123",
                    "illustTitle": "星屑",
                    "userId": "9",
                    "userName": "Author",
                    "urls": { "thumb": "https://i.pximg.net/t.jpg", "regular": "https://i.pximg.net/r.jpg", "original": "https://i.pximg.net/o.jpg" },
                    "pageCount": 1,
                    "illustType": 0,
                    "xRestrict": 0,
                    "width": 1000,
                    "height": 1000,
                    "tags": { "tags": [] },
                    "description": "テスト",
                    "translation": {
                      "title": { "type": "manual", "text": "星尘" },
                      "caption": { "type": "auto", "text": "测试" }
                    }
                  }
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.createContext("/ajax/novel/456") { ex ->
            lastQuery.set(ex.requestURI.rawQuery.orEmpty())
            val body = """
                {
                  "error": false,
                  "body": {
                    "id": "456",
                    "title": "夜の物語",
                    "userId": "9",
                    "userName": "Writer",
                    "coverUrl": "https://i.pximg.net/c.jpg",
                    "description": "短い説明",
                    "content": "本文テスト",
                    "tags": { "tags": [] },
                    "xRestrict": 0,
                    "isLoginOnly": false,
                    "characterCount": 5,
                    "readingTime": 60,
                    "bookmarkCount": 1,
                    "likeCount": 1,
                    "viewCount": 10,
                    "createDate": "2026-12-01T00:00:00+09:00",
                    "translation": {
                      "title": { "type": "auto", "text": "Story of Night" }
                    }
                  }
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            var target = TranslationTargetLanguage.ZH_TW
            val api = PixivApi(
                baseUrl = base,
                cookieProvider = { null },
                oauthTokenProvider = { null },
                oauthRefreshTokenProvider = { null },
                languageProvider = { target to "zh-CN" },
            )
            val illust = api.illust("123")
            assertEquals("lang=zh_tw", lastQuery.get())
            assertEquals("星尘", illust?.officialTranslation?.title?.text)
            assertTrue(illust?.officialTranslation?.title?.isManual == true)
            assertEquals("测试", illust?.officialTranslation?.caption?.text)
            assertFalse(illust?.officialTranslation?.caption?.isManual == true)

            target = TranslationTargetLanguage.EN
            val novel = api.novel("456")
            assertEquals("lang=en", lastQuery.get())
            assertEquals("Story of Night", novel?.officialTranslation?.title?.text)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun appApiSendsAlignedAcceptLanguageAndParsesCommentsAndDetails() = runBlocking {
        val lastAcceptLang = AtomicReference("")
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/illust/detail") { ex ->
            lastAcceptLang.set(ex.requestHeaders.getFirst("Accept-Language").orEmpty())
            val body = """
                {
                  "illust": {
                    "id": 77,
                    "title": "雪",
                    "type": "illust",
                    "image_urls": { "square_medium": "https://i.pximg.net/s.jpg", "medium": "https://i.pximg.net/m.jpg", "large": "https://i.pximg.net/l.jpg" },
                    "caption": "初雪",
                    "user": { "id": 1, "name": "U" },
                    "tags": [],
                    "page_count": 1,
                    "width": 100,
                    "height": 100,
                    "total_view": 1,
                    "total_bookmarks": 1,
                    "create_date": "2026-12-01T00:00:00+09:00",
                    "title_caption_translation": {
                      "work_title": "Snow",
                      "work_caption": "First snow"
                    }
                  }
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.createContext("/v3/illust/comments") { ex ->
            lastAcceptLang.set(ex.requestHeaders.getFirst("Accept-Language").orEmpty())
            val body = """
                {
                  "total_comments": 1,
                  "comments": [
                    {
                      "id": 999,
                      "comment": "かわいい！",
                      "date": "2026-12-01T00:00:00+09:00",
                      "user": { "id": 2, "name": "Fan" },
                      "translation": { "type": "auto", "text": "So cute!" }
                    }
                  ]
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val api = PixivApi(
                baseUrl = base,
                appApiBaseUrl = base,
                cookieProvider = { null },
                oauthTokenProvider = { "tok" },
                oauthRefreshTokenProvider = { null },
                oauthExpiresAtProvider = { Long.MAX_VALUE },
                oauthUserIdProvider = { "1" },
                languageProvider = { TranslationTargetLanguage.EN to "zh-CN" },
            )
            val illust = api.illust("77")
            assertEquals("en-US", lastAcceptLang.get())
            assertEquals("Snow", illust?.officialTranslation?.title?.text)
            assertEquals(OfficialTranslationKind.LEGACY, illust?.officialTranslation?.title?.kind)
            assertEquals("First snow", illust?.officialTranslation?.caption?.text)

            val comments = api.comments("77", novel = false)
            assertEquals("en-US", lastAcceptLang.get())
            assertEquals("So cute!", comments.comments.single().officialTranslation?.text)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun settingsStorePersistsPreferPixivOfficialDefaultTrue() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)
        assertTrue(store.current.preferPixivOfficialTranslation)
        assertTrue(store.current.translationConfig.preferPixivOfficial)

        store.setPreferPixivOfficialTranslation(false)
        assertFalse(store.current.preferPixivOfficialTranslation)
        assertFalse(store.current.translationConfig.preferPixivOfficial)

        val reloaded = SettingsStore(kv)
        assertFalse(reloaded.current.preferPixivOfficialTranslation)
    }
}
