/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.comments

import android.graphics.Typeface
import android.os.Build
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.rememberCouiTextStyle
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.CommentEmoji

internal sealed interface CommentTextSegment {
    data class Plain(val text: String) : CommentTextSegment
    data class Emoji(val slug: String, val url: String) : CommentTextSegment
}

internal data class CommentEmojiMatch(
    val start: Int,
    val end: Int,
    val slug: String,
    val url: String,
    val transformedOffset: Int,
)

internal fun findEmojiMatches(text: CharSequence, emojiMap: Map<String, String>): List<CommentEmojiMatch> {
    if (text.isEmpty() || emojiMap.isEmpty()) return emptyList()
    val matches = mutableListOf<CommentEmojiMatch>()
    var shift = 0
    var index = 0
    while (index < text.length) {
        val open = text[index]
        if (open == '(' || open == '（') {
            val close = findEmojiClose(text, index)
            if (close != -1) {
                val inner = text.substring(index + 1, close)
                val normalizedSlug = "($inner)"
                val url = emojiMap[normalizedSlug]
                if (url != null) {
                    val end = close + 1
                    matches += CommentEmojiMatch(
                        start = index,
                        end = end,
                        slug = normalizedSlug,
                        url = url,
                        transformedOffset = index - shift,
                    )
                    shift += (end - index) - 1
                    index = end
                    continue
                }
            }
        }
        index++
    }
    return matches
}

internal fun emojiBackspaceCleanupRange(
    before: CharSequence,
    deletedStart: Int,
    deletedEnd: Int,
    emojiMap: Map<String, String>,
): IntRange? {
    if (deletedEnd <= deletedStart || emojiMap.isEmpty()) return null
    val match = findEmojiMatches(before, emojiMap).firstOrNull {
        deletedStart < it.end && deletedEnd > it.start
    } ?: return null
    val remainingEnd = (match.end - (deletedEnd - deletedStart)).coerceAtLeast(match.start)
    return if (remainingEnd > match.start) match.start until remainingEnd else null
}

internal fun parseCommentSegments(text: String, emojiMap: Map<String, String>): List<CommentTextSegment> {
    val matches = findEmojiMatches(text, emojiMap)
    if (matches.isEmpty()) return listOf(CommentTextSegment.Plain(text))
    val segments = mutableListOf<CommentTextSegment>()
    var cursor = 0
    for (match in matches) {
        if (match.start > cursor) segments += CommentTextSegment.Plain(text.substring(cursor, match.start))
        segments += CommentTextSegment.Emoji(match.slug, match.url)
        cursor = match.end
    }
    if (cursor < text.length) segments += CommentTextSegment.Plain(text.substring(cursor))
    return if (segments.isEmpty()) listOf(CommentTextSegment.Plain(text)) else segments
}

private fun findEmojiClose(text: CharSequence, openIndex: Int): Int {
    val limit = (openIndex + 34).coerceAtMost(text.length)
    for (i in openIndex + 1 until limit) {
        val ch = text[i]
        if (ch == ')' || ch == '）') return if (i > openIndex + 1) i else -1
        if (ch == '(' || ch == '（' || ch.isWhitespace()) return -1
    }
    return -1
}

@Composable
internal fun CommentBodyText(
    text: String,
    emojiMap: Map<String, String>,
    modifier: Modifier = Modifier,
    replyTo: String? = null,
    color: Color = CouiPageDefaults.themeColors().title.copy(alpha = 0.86f),
    mentionColor: Color = CouiPageDefaults.themeColors().accent,
    kind: CouiTextKind = CouiTextKind.ItemValue,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
) {
    val replyPrefix = if (!replyTo.isNullOrBlank()) stringResource(R.string.thread_reply_to, replyTo, "") else null
    val replyMention = if (!replyTo.isNullOrBlank()) "\u2066@$replyTo\u2069" else null
    val segments = remember(text, emojiMap) { parseCommentSegments(text, emojiMap) }
    val annotated = remember(segments, replyPrefix, replyMention, mentionColor) {
        buildCommentAnnotatedString(segments, replyPrefix, replyMention, mentionColor)
    }
    val inlineContent = remember(segments) { buildEmojiInlineContent(segments) }
    val baseStyle = rememberCouiTextStyle(kind)
    val bodyFamily = remember(baseStyle.fontFamily) {
        if (Build.VERSION.SDK_INT >= 28) {
            FontFamily(Typeface.create(Typeface.create("sans-serif", Typeface.NORMAL), 350, false))
        } else {
            baseStyle.fontFamily
        }
    }
    val style = baseStyle.copy(
        color = color,
        fontFamily = bodyFamily,
        fontWeight = FontWeight(350),
        textAlign = TextAlign.Start,
        lineHeight = baseStyle.fontSize * 1.52f,
        letterSpacing = 0.15.sp,
    )
    BasicText(
        text = annotated,
        modifier = modifier,
        style = style,
        maxLines = maxLines,
        overflow = overflow,
        inlineContent = inlineContent,
    )
}

private fun buildCommentAnnotatedString(
    segments: List<CommentTextSegment>,
    replyPrefix: String?,
    replyMention: String?,
    mentionColor: Color,
): AnnotatedString = buildAnnotatedString {
    if (!replyPrefix.isNullOrEmpty()) {
        val mentionStart = if (!replyMention.isNullOrEmpty()) replyPrefix.indexOf(replyMention) else -1
        if (mentionStart >= 0) {
            append(replyPrefix.substring(0, mentionStart))
            withStyle(SpanStyle(color = mentionColor)) {
                append(replyMention!!)
            }
            append(replyPrefix.substring(mentionStart + replyMention!!.length))
        } else {
            append(replyPrefix)
        }
    }
    for (segment in segments) {
        when (segment) {
            is CommentTextSegment.Plain -> append(segment.text)
            is CommentTextSegment.Emoji -> appendInlineContent(segment.slug, alternateText = segment.slug)
        }
    }
}

private fun buildEmojiInlineContent(segments: List<CommentTextSegment>): Map<String, InlineTextContent> {
    val emojis = segments.filterIsInstance<CommentTextSegment.Emoji>()
    if (emojis.isEmpty()) return emptyMap()
    return buildMap {
        for (emoji in emojis) {
            if (emoji.slug in this) continue
            put(
                emoji.slug,
                InlineTextContent(
                    Placeholder(width = 20.sp, height = 20.sp, placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter),
                ) {
                    val request = rememberCommentAssetImageRequest(emoji.url, isStamp = false)
                    AsyncImage(
                        model = request,
                        contentDescription = emoji.slug,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                },
            )
        }
    }
}

internal fun List<CommentEmoji>.asSlugMap(): Map<String, String> =
    if (isEmpty()) emptyMap() else associate { it.slug to it.url }
