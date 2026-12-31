/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.reader

import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import moe.huiguang.pixiv.data.model.NovelBlock
import moe.huiguang.pixiv.data.model.NovelBlocks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderSearchTest {
    @Test
    fun `a match split by pagination retains links styling and inline ruby`() {
        val paragraph = buildAnnotatedString {
            append("　")
            appendInlineContent("ruby", "山(やま)")
            withStyle(SpanStyle(color = Color.Red)) { append("青") }
            withLink(LinkAnnotation.Url("https://example.org")) { append("空の下") }
        }
        val split = paragraph.text.indexOf("空")
        val left = paragraph.subSequence(0, split)
        val right = paragraph.subSequence(split, paragraph.length)
        val mark = SpanStyle(background = Color.Yellow)
        val expectedLeft = buildAnnotatedString {
            append(left)
            addStyle(mark, left.length - 1, left.length)
        }
        val expectedRight = buildAnnotatedString {
            append(right)
            addStyle(mark, 0, 1)
        }
        assertEquals(expectedLeft, applySearchHighlight(left, "青空", Color.Yellow, paragraph.text, 0))
        assertEquals(expectedRight, applySearchHighlight(right, "青空", Color.Yellow, paragraph.text, split))
        assertSame(right, applySearchHighlight(right, "山", Color.Yellow, paragraph.text, split))
    }

    @Test
    fun `repeating text keeps the original match boundaries on later pages`() {
        val part = AnnotatedString("AaAa")
        val result = applySearchHighlight(part, " aa ", Color.Yellow, "aAaAa", sliceStart = 1)
        assertEquals(listOf(0 to 1, 1 to 3), result.spanStyles.map { it.start to it.end })
    }

    @Test
    fun `long bilingual searches preserve block positions snippets and repeated hits`() = runBlocking {
        val blocks = List(140) { index ->
            when (index) {
                63 -> NovelBlock.Chapter("Star")
                64 -> NovelBlock.Paragraph("星の下\nStar after star", first = true)
                97 -> NovelBlock.Image("star", null)
                139 -> NovelBlock.Paragraph("STAR", first = true)
                else -> NovelBlock.PageBreak
            }
        }
        val result = searchReaderBlocks(blocks, " Star ")
        assertEquals(listOf(63, 64, 64, 139), result.map { it.blockIndex })
        assertEquals(NovelBlocks.search(blocks, " Star "), result)
    }

    @Test
    fun `superseded search stops before reading the rest of the novel`() = runBlocking {
        lateinit var search: Job
        var visited = 0
        val blocks = object : AbstractList<NovelBlock>() {
            override val size = 10_000
            override fun get(index: Int): NovelBlock {
                if (++visited == 1) search.cancel()
                return NovelBlock.PageBreak
            }
        }
        search = launch(start = CoroutineStart.LAZY) { searchReaderBlocks(blocks, "query") }
        search.start()
        search.join()
        assertTrue(search.isCancelled)
        assertTrue(visited in 1 until blocks.size)
    }
}
