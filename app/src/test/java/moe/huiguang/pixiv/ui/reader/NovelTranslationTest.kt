/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.reader

import moe.huiguang.pixiv.data.model.NovelBlock
import moe.huiguang.pixiv.data.model.NovelSpan
import org.junit.Assert.*
import org.junit.Test

class NovelTranslationTest {
    @Test fun bilingualKeepsSourceIndicesAndSeparatesTranslationSpans() {
        val source = NovelBlock.Paragraph("原文", first = false, leadingWhitespace = "　")
        val blocks = listOf(NovelBlock.Chapter("章"), NovelBlock.PageBreak, source, source)
        val result = applyNovelTranslation(blocks, NovelTranslationMode.BILINGUAL, mapOf(0 to "Chapter", 2 to "Text"))
        assertEquals(blocks.size, result.size)
        assertEquals("章\nChapter", (result[0] as NovelBlock.Chapter).title)
        assertSame(blocks[1], result[1])
        assertEquals("原文\nText", (result[2] as NovelBlock.Paragraph).text)
        assertSame(source, result[3])
        val translated = translatedBlock(source, "Text") as NovelBlock.Paragraph
        assertEquals(listOf(NovelSpan.Text("Text")), translated.spans)
        assertEquals(source.leadingWhitespace, translated.leadingWhitespace)
        assertEquals("原文", source.text)
    }
}
