/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.settings

import moe.huiguang.pixiv.design.components.SettingsIconTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchIndexTest {

    private val sampleEntries = listOf(
        SettingsSearchEntry(
            id = "keyword_only",
            target = SettingsSearchTarget.NETWORK,
            title = "网络与直连",
            summary = "DoH 解析与图床镜像",
            section = "网络与存储",
            iconKey = SettingsIconKey.NETWORK,
            keywords = listOf("proxy", "direct", "doh", "sni"),
        ),
        SettingsSearchEntry(
            id = "summary_match",
            target = SettingsSearchTarget.QUALITY,
            title = "画质设定",
            summary = "调整瀑布流与全屏看图原图画质",
            section = "浏览与画质",
            iconKey = SettingsIconKey.QUALITY,
            keywords = listOf("quality", "original"),
        ),
        SettingsSearchEntry(
            id = "title_prefix",
            target = SettingsSearchTarget.QUALITY,
            title = "全屏看图（插画）",
            summary = "默认原图",
            section = "画质设定",
            iconKey = SettingsIconKey.QUALITY,
            keywords = listOf("illust", "original", "原图"),
            isSubItem = true,
        ),
        SettingsSearchEntry(
            id = "exact_title",
            target = SettingsSearchTarget.WEBDAV,
            title = "WebDAV 云同步",
            summary = "",
            section = "网络与存储",
            iconKey = SettingsIconKey.WEBDAV,
            keywords = listOf("webdav", "sync", "backup"),
        ),
        SettingsSearchEntry(
            id = "r18",
            target = SettingsSearchTarget.CONTENT_FILTER,
            title = "内容过滤",
            summary = "R-18 / R-18G / AI",
            section = "浏览与画质",
            iconKey = SettingsIconKey.CONTENT_FILTER,
            keywords = listOf("r18", "r18g", "ai", "nsfw"),
        ),
        SettingsSearchEntry(
            id = "llm",
            target = SettingsSearchTarget.TRANSLATION,
            title = "翻译服务",
            summary = "Google 与自定义模型",
            section = "显示与语言",
            iconKey = SettingsIconKey.TRANSLATION,
            keywords = listOf("translate", "llm", "openai"),
        ),
        SettingsSearchEntry(
            id = "exact_word",
            target = SettingsSearchTarget.WEBDAV,
            title = "WebDAV",
            summary = "",
            section = "网络与存储",
            iconKey = SettingsIconKey.WEBDAV,
            keywords = listOf("webdav"),
        ),
        SettingsSearchEntry(
            id = "left_handed",
            target = SettingsSearchTarget.SWITCH_LEFT_HANDED,
            title = "惯用左手",
            summary = "单手模式",
            section = "交互与浏览",
            iconKey = SettingsIconKey.INTERACTION,
            keywords = listOf("left", "hand", "左手"),
            isInlineSwitch = true,
        ),
    )

    @Test
    fun `blank or whitespace query returns empty list`() {
        assertTrue(filterSettingsSearchEntries(sampleEntries, "").isEmpty())
        assertTrue(filterSettingsSearchEntries(sampleEntries, "   \t  ").isEmpty())
    }

    @Test
    fun `exact and prefix title matches rank ahead of summary and keyword matches`() {
        val ranked = filterSettingsSearchEntries(sampleEntries, "webdav")
        assertEquals(listOf("exact_word", "exact_title"), ranked.map { it.id })
    }

    @Test
    fun `multi-token AND query matches across title and keywords`() {
        val matches = filterSettingsSearchEntries(sampleEntries, "插画 原图")
        assertEquals(listOf("title_prefix"), matches.map { it.id })

        val none = filterSettingsSearchEntries(sampleEntries, "插画 webdav")
        assertTrue(none.isEmpty())
    }

    @Test
    fun `case-insensitive alias keyword matching works`() {
        assertEquals(listOf("keyword_only"), filterSettingsSearchEntries(sampleEntries, "DoH").map { it.id })
        assertEquals(listOf("r18"), filterSettingsSearchEntries(sampleEntries, "R18").map { it.id })
        assertEquals(listOf("llm"), filterSettingsSearchEntries(sampleEntries, "LLM").map { it.id })
    }

    @Test
    fun `inline switch moved to subpage stays searchable`() {
        assertEquals(listOf("left_handed"), filterSettingsSearchEntries(sampleEntries, "左手").map { it.id })
    }

    @Test
    fun `unmatched query returns empty list`() {
        assertTrue(filterSettingsSearchEntries(sampleEntries, "不存在的设置xyz").isEmpty())
    }

    @Test
    fun `every settings icon key maps to a named Lucide icon and expected domain tone`() {
        for (key in SettingsIconKey.entries) {
            val spec = key.toIconSpec()
            assertTrue("Missing icon name for $key", spec.icon.name.isNotBlank())
        }
        assertEquals(SettingsIconTone.BLUE, SettingsIconKey.ACCOUNT.toIconSpec().tone)
        assertEquals(SettingsIconTone.BLUE, SettingsIconKey.QUALITY.toIconSpec().tone)
        assertEquals(SettingsIconTone.BLUE, SettingsIconKey.BROWSE_HISTORY.toIconSpec().tone)
        assertEquals(SettingsIconTone.INDIGO, SettingsIconKey.APPEARANCE.toIconSpec().tone)
        assertEquals(SettingsIconTone.INDIGO, SettingsIconKey.AUTOMATION.toIconSpec().tone)
        assertEquals(SettingsIconTone.TEAL, SettingsIconKey.NETWORK.toIconSpec().tone)
        assertEquals(SettingsIconTone.TEAL, SettingsIconKey.STORAGE.toIconSpec().tone)
        assertEquals(SettingsIconTone.AMBER, SettingsIconKey.LANGUAGE.toIconSpec().tone)
        assertEquals(SettingsIconTone.AMBER, SettingsIconKey.TRANSLATION.toIconSpec().tone)
        assertEquals(SettingsIconTone.AMBER, SettingsIconKey.NOTIFICATIONS.toIconSpec().tone)
        assertEquals(SettingsIconTone.NEUTRAL, SettingsIconKey.HOME_WIDGETS.toIconSpec().tone)
        assertEquals(SettingsIconTone.NEUTRAL, SettingsIconKey.LEGACY_SETTINGS.toIconSpec().tone)
        assertEquals(SettingsIconTone.NEUTRAL, SettingsIconKey.ABOUT.toIconSpec().tone)
    }
}
