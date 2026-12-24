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

    @Test fun pureSymbolDividersAreNotTranslatableProse() {
        val symbols = listOf("***", "――――", "ーーーー", "◇", "◆◇◆", "……", "───", "123", "♪", "   ", "。、！")
        symbols.forEach { line ->
            assertFalse("expected non-translatable: '$line'", isTranslatableProse(line))
            assertNull(blockProseText(NovelBlock.Paragraph(line, first = false)))
            assertNull(blockProseText(NovelBlock.Chapter(line)))
        }
        val prose = listOf("あーーー", "第1話", "Hello!", "「吸って」", "序章")
        prose.forEach { line ->
            assertTrue("expected translatable: '$line'", isTranslatableProse(line))
            assertEquals(line, blockProseText(NovelBlock.Paragraph(line, first = false)))
        }
    }

    @Test fun bilingualSkipsSymbolDividersAndEquivalentEchoes() {
        val divider = NovelBlock.Paragraph("◆◇◆", first = false)
        val echo = NovelBlock.Paragraph("Alice", first = false)
        val real = NovelBlock.Paragraph("こんにちは", first = false)
        val result = applyNovelTranslation(
            listOf(divider, echo, real),
            NovelTranslationMode.BILINGUAL,
            mapOf(0 to "◆◇◆", 1 to "  alice ", 2 to "你好"),
        )
        assertSame(divider, result[0])
        assertSame(echo, result[1])
        assertEquals("こんにちは\n你好", (result[2] as NovelBlock.Paragraph).text)
    }

    @Test fun headingTitleDeduplicatesAndSeparatesOriginalSubtitle() {
        val bilingualDistinct = resolveReaderHeadingTitle(
            originalTitle = "月夜の約束",
            translatedTitle = "月夜之约",
            mode = NovelTranslationMode.BILINGUAL,
            translateTitleWhenOff = true,
        )
        assertEquals("月夜之约", bilingualDistinct.primary)
        assertEquals("月夜の約束", bilingualDistinct.originalSubtitle)

        val bilingualSame = resolveReaderHeadingTitle(
            originalTitle = "Night Walk",
            translatedTitle = "night  walk",
            mode = NovelTranslationMode.BILINGUAL,
            translateTitleWhenOff = true,
        )
        assertEquals("Night Walk", bilingualSame.primary)
        assertNull(bilingualSame.originalSubtitle)

        val offTranslated = resolveReaderHeadingTitle(
            originalTitle = "月夜の約束",
            translatedTitle = "月夜之约",
            mode = NovelTranslationMode.OFF,
            translateTitleWhenOff = true,
        )
        assertEquals("月夜之约", offTranslated.primary)
        assertNull(offTranslated.originalSubtitle)

        val offOriginal = resolveReaderHeadingTitle(
            originalTitle = "月夜の約束",
            translatedTitle = "月夜之约",
            mode = NovelTranslationMode.OFF,
            translateTitleWhenOff = false,
        )
        assertEquals("月夜の約束", offOriginal.primary)
        assertNull(offOriginal.originalSubtitle)
    }
}
