/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.huiguang.pixiv.data.model.NovelBlock
import moe.huiguang.pixiv.data.model.NovelSpan
import java.text.BreakIterator
import java.util.Locale

internal data class RenderedParagraph(
    val text: AnnotatedString,
    val inlineContent: Map<String, InlineTextContent>,
    val placeholders: List<AnnotatedString.Range<Placeholder>>,
)

internal fun buildRenderedParagraph(
    paragraph: NovelBlock.Paragraph,
    indentPrefix: String,
    fontSizeSp: Int,
    baseWeight: Int,
    bodyStyle: TextStyle,
    accent: Color,
    jumpPageFormatter: (Int) -> String,
    density: Density,
    measurer: TextMeasurer,
    onJumpPage: (Int) -> Unit,
    onJumpUri: (String) -> Unit,
    showRuby: Boolean = true,
    highlightQuery: String = "",
    highlightColor: Color = accent.copy(alpha = 0.28f),
): RenderedParagraph {
    val spans = paragraph.spans
    val isPlainTextOnly = spans.all {
        (it is NovelSpan.Text && !it.bold && !it.italic) || (!showRuby && it is NovelSpan.Ruby)
    }
    if (isPlainTextOnly) {
        val plain = buildString {
            append(indentPrefix)
            spans.forEach { span ->
                when (span) {
                    is NovelSpan.Text -> append(span.text)
                    is NovelSpan.Ruby -> append(span.base)
                    else -> Unit
                }
            }
        }
        return RenderedParagraph(
            text = applySearchHighlight(AnnotatedString(plain), highlightQuery, highlightColor),
            inlineContent = emptyMap(),
            placeholders = emptyList(),
        )
    }

    val inlineContent = LinkedHashMap<String, InlineTextContent>()
    val placeholders = ArrayList<AnnotatedString.Range<Placeholder>>()
    val inlineBaseStyle = bodyStyle.copy(lineHeight = TextUnit.Unspecified)
    val rubySizeSp = (fontSizeSp * 0.46f).coerceAtLeast(7f)
    val rubyStyle = bodyStyle.copy(
        fontSize = rubySizeSp.sp,
        lineHeight = (rubySizeSp * 1.15f).sp,
        fontWeight = FontWeight.Normal,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
    )
    val boldWeight = if (baseWeight >= 700) FontWeight.ExtraBold else FontWeight.Bold
    val linkStyle = TextLinkStyles(
        style = SpanStyle(
            color = accent,
            fontWeight = FontWeight.Medium,
            textDecoration = TextDecoration.Underline,
        ),
    )
    val rubyExtraWidthPx = with(density) { 2.dp.roundToPx() }
    var inlineIndex = 0

    fun AnnotatedString.Builder.appendStackedInline(
        topText: String,
        bottomText: String,
        alternateText: String,
    ) {
        val id = "nr_${inlineIndex++}"
        val baseMeasured = measurer.measure(
            text = bottomText,
            style = inlineBaseStyle,
            maxLines = 1,
            softWrap = false,
        )
        val topMeasured = measurer.measure(
            text = topText,
            style = rubyStyle,
            maxLines = 1,
            softWrap = false,
        )
        val boxWidthPx = maxOf(baseMeasured.size.width, topMeasured.size.width) + rubyExtraWidthPx
        val boxHeightPx = baseMeasured.size.height + topMeasured.size.height
        val placeholder = with(density) {
            Placeholder(
                width = boxWidthPx.toSp(),
                height = boxHeightPx.toSp(),
                placeholderVerticalAlign = PlaceholderVerticalAlign.TextBottom,
            )
        }
        val start = length
        appendInlineContent(id, alternateText)
        val end = length
        placeholders += AnnotatedString.Range(placeholder, start, end)
        inlineContent[id] = InlineTextContent(placeholder) {
            StackedAnnotationText(
                topText = topText,
                bottomText = bottomText,
                topStyle = rubyStyle,
                bottomStyle = inlineBaseStyle,
            )
        }
    }

    val annotated = buildAnnotatedString {
        if (indentPrefix.isNotEmpty()) {
            append(indentPrefix)
        }
        spans.forEach { span ->
            when (span) {
                is NovelSpan.Text -> {
                    if (!span.bold && !span.italic) {
                        append(span.text)
                    } else {
                        withStyle(
                            SpanStyle(
                                fontWeight = if (span.bold) boldWeight else null,
                                fontStyle = if (span.italic) FontStyle.Italic else null,
                            ),
                        ) {
                            append(span.text)
                        }
                    }
                }

                is NovelSpan.Ruby -> {
                    if (showRuby) {
                        appendStackedInline(
                            topText = span.ruby,
                            bottomText = span.base,
                            alternateText = "${span.base}(${span.ruby})",
                        )
                    } else {
                        append(span.base)
                    }
                }

                is NovelSpan.EmphasisMark -> {
                    val graphemes = splitGraphemes(span.text)
                    graphemes.forEach { ch ->
                        if (ch.isBlank()) {
                            append(ch)
                        } else {
                            appendStackedInline(
                                topText = span.mark,
                                bottomText = ch,
                                alternateText = ch,
                            )
                        }
                    }
                }

                is NovelSpan.JumpPage -> {
                    val label = jumpPageFormatter(span.page)
                    withLink(
                        LinkAnnotation.Clickable(
                            tag = "jump:${span.page}",
                            styles = linkStyle,
                            linkInteractionListener = { onJumpPage(span.page) },
                        ),
                    ) {
                        append(label)
                    }
                }

                is NovelSpan.JumpUri -> {
                    withLink(
                        LinkAnnotation.Clickable(
                            tag = "uri:${span.url}",
                            styles = linkStyle,
                            linkInteractionListener = { onJumpUri(span.url) },
                        ),
                    ) {
                        append(span.label)
                    }
                }
            }
        }
    }

    return RenderedParagraph(
        text = applySearchHighlight(annotated, highlightQuery, highlightColor),
        inlineContent = inlineContent,
        placeholders = placeholders,
    )
}

internal fun applySearchHighlight(
    base: AnnotatedString,
    query: String,
    highlightColor: Color,
    paragraphText: String = base.text,
    sliceStart: Int = 0,
): AnnotatedString {
    val needle = query.trim()
    if (needle.isEmpty() || base.text.isEmpty()) return base
    // Match in the rendered paragraph (including inline alternatives) before clipping to
    // the visible slice. A match may continue across a page break, even for repeated text.
    val sliceEnd = sliceStart + base.length
    var builder: AnnotatedString.Builder? = null
    var start = paragraphText.indexOf(needle, ignoreCase = true)
    while (start in 0 until sliceEnd) {
        val end = start + needle.length
        if (end > sliceStart) {
            if (builder == null) builder = AnnotatedString.Builder().apply { append(base) }
            builder.addStyle(
                SpanStyle(background = highlightColor),
                maxOf(start, sliceStart) - sliceStart,
                minOf(end, sliceEnd) - sliceStart,
            )
        }
        start = paragraphText.indexOf(needle, startIndex = end, ignoreCase = true)
    }
    return builder?.toAnnotatedString() ?: base
}

@Composable
private fun StackedAnnotationText(
    topText: String,
    bottomText: String,
    topStyle: TextStyle,
    bottomStyle: TextStyle,
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Bottom,
        ) {
            BasicText(
                text = topText,
                style = topStyle,
                maxLines = 1,
                softWrap = false,
            )
            BasicText(
                text = bottomText,
                style = bottomStyle,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

private fun splitGraphemes(text: String): List<String> {
    if (text.isEmpty()) return emptyList()
    val iterator = BreakIterator.getCharacterInstance(Locale.ROOT)
    iterator.setText(text)
    val result = ArrayList<String>(text.length)
    var start = iterator.first()
    var end = iterator.next()
    while (end != BreakIterator.DONE) {
        result += text.substring(start, end)
        start = end
        end = iterator.next()
    }
    return result
}
