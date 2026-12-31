/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.net

import moe.huiguang.pixiv.data.model.CaptionTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationTokenProtectorTest {

    @Test
    fun `protect and restore comment emoji slugs despite spaces casing and fullwidth brackets`() {
        val source = "かわいい！(normal)(heart) すごい(surprise)"
        val slugs = setOf("(normal)", "(heart)", "(surprise)")
        val protected = TranslationTokenProtector.protectCommentTokens(source, slugs)
        assertEquals("かわいい！[[HG0]][[HG1]] すごい[[HG2]]", protected.protectedText)

        val simulatedTranslated = "好可爱！【【 hg 0 】】[[hg1]] 太厉害了[HG 2]"
        assertEquals(
            "好可爱！(normal)(heart) 太厉害了(surprise)",
            TranslationTokenProtector.restore(simulatedTranslated, protected.tokens),
        )
    }

    @Test
    fun `protectCommentTokens uses fallback regex when emoji catalogue has not loaded yet`() {
        val source = "ありがとう(normal)またね(star_eyes)"
        val protected = TranslationTokenProtector.protectCommentTokens(source, emptySet())
        assertEquals("ありがとう[[HG0]]またね[[HG1]]", protected.protectedText)
        assertEquals(
            "谢谢(normal)再见(star_eyes)",
            TranslationTokenProtector.restore("谢谢[[HG0]]再见[[HG1]]", protected.tokens),
        )
    }

    @Test
    fun `protectUrlsAndTokens preserves bare urls and pixiv shorthands`() {
        val source = "詳細は https://artist.fanbox.cc/posts/12345 と illust/987654 をご覧ください。"
        val protected = TranslationTokenProtector.protectUrlsAndTokens(source)
        assertFalse(protected.protectedText.contains("https://"))
        assertFalse(protected.protectedText.contains("illust/987654"))

        val restored = TranslationTokenProtector.restore(
            "详情请看 ${protected.protectedText.substringAfter("詳細は ").substringBefore(" をご覧ください")} 。",
            protected.tokens,
        )
        assertTrue(restored.contains("https://artist.fanbox.cc/posts/12345"))
        assertTrue(restored.contains("illust/987654"))
    }

    @Test
    fun `protectCaptionForTranslation and restoreCaptionTranslation preserve named HTML anchors and bare URLs`() {
        val html = """支援は<a href="https://artist.fanbox.cc/">こちら</a>から！続き: https://www.pixiv.net/artworks/11223344"""
        val state = TranslationTokenProtector.protectCaptionForTranslation(rawHtml = html, plainText = "")
        assertTrue(state.protectedText.contains("[[HGL0]]こちら[[/HGL0]]"))
        assertFalse(state.protectedText.contains("https://www.pixiv.net/artworks/11223344"))

        val translated = "赞助请从【【 HGL 0 】】这里【【/HGL0】】进入！续作: 【【HG0】】"
        val result = TranslationTokenProtector.restoreCaptionTranslation(translated, state)
        assertFalse(result.text.contains("[["))
        assertFalse(result.text.contains("HGL"))
        assertEquals(2, result.links.size)

        val anchorLink = result.links[0]
        assertEquals("这里", result.text.substring(anchorLink.start, anchorLink.end))
        assertEquals(CaptionTarget.External("https://artist.fanbox.cc/"), anchorLink.target)

        val bareLink = result.links[1]
        assertEquals("https://www.pixiv.net/artworks/11223344", result.text.substring(bareLink.start, bareLink.end))
        assertEquals(CaptionTarget.Illust("11223344"), bareLink.target)
    }

    @Test
    fun `restoreCaptionTranslation strips unpaired anchor markers cleanly`() {
        val html = """<a href="https://example.com/a">リンク</a>"""
        val state = TranslationTokenProtector.protectCaptionForTranslation(rawHtml = html, plainText = "")
        val result = TranslationTokenProtector.restoreCaptionTranslation("[[HGL0]]链接", state)
        assertEquals("链接", result.text)
        assertTrue(result.links.isEmpty())
    }
}
