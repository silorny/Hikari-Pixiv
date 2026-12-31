/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.net

import moe.huiguang.pixiv.data.model.CaptionContent
import moe.huiguang.pixiv.data.model.CaptionLink
import moe.huiguang.pixiv.data.model.CaptionTarget
import moe.huiguang.pixiv.data.model.parseCaptionContent

data class ProtectedSpan(
    val start: Int,
    val end: Int,
    val original: String,
)

data class ProtectedTranslationText(
    val protectedText: String,
    val tokens: List<String>,
)

data class ProtectedCaptionAnchor(
    val target: CaptionTarget,
    val displayUrl: String,
)

data class ProtectedCaptionTranslation(
    val protectedText: String,
    val urlTokens: List<String>,
    val anchors: List<ProtectedCaptionAnchor>,
)

/**
 * Replaces sensitive inline tokens (Pixiv emoji slugs, URLs, shorthands, and named
 * HTML anchor spans) with resilient `[[HGn]]` / `[[HGLn]]...[[/HGLn]]` markers before
 * machine/LLM translation, then restores them afterwards even if the translator inserts
 * whitespace, changes casing, or converts ASCII brackets to fullwidth brackets.
 */
object TranslationTokenProtector {

    private val PLACEHOLDER_DOUBLE_REGEX = Regex(
        """[\[\［【]\s*[\[\［【]\s*HG\s*(\d+)\s*[\]\］】]\s*[\]\］】]""",
        RegexOption.IGNORE_CASE,
    )
    private val PLACEHOLDER_SINGLE_REGEX = Regex(
        """[\[\［【]\s*HG\s*(\d+)\s*[\]\］】]""",
        RegexOption.IGNORE_CASE,
    )
    private val ANCHOR_OPEN_REGEX = Regex(
        """[\[\［【]\s*[\[\［【]\s*HGL\s*(\d+)\s*[\]\］】]\s*[\]\］】]""",
        RegexOption.IGNORE_CASE,
    )
    private val ANCHOR_CLOSE_REGEX = Regex(
        """[\[\［【]\s*[\[\［【]\s*/\s*HGL\s*(\d+)\s*[\]\］】]\s*[\]\］】]""",
        RegexOption.IGNORE_CASE,
    )
    private val STRAY_MARKER_REGEX = Regex(
        """[\[\［【]\s*[\[\［【]\s*/?\s*HG(?:L)?\s*\d*\s*[\]\］】]\s*[\]\］】]""",
        RegexOption.IGNORE_CASE,
    )
    private val URL_TOKEN_REGEX = Regex(
        """(?i)pixiv://[a-z]+/\d+(?:[?#][^\s<>"'\]」】』）、，。]*)?|https?://[^\s<>"'\]」】』）]+""",
    )
    private val PIXIV_SHORTHAND_REGEX = Regex(
        """(?i)(?<![A-Za-z0-9_.:/-])/?(?:[a-z]{2}/)?(?:(?:artworks|illust|i)/\d+|novel/\d+|(?:users|user|u)/\d+|novel/show\.php\?id=\d+|member\.php\?id=\d+|member_illust\.php\?[^\s<>"']*\billust_id=\d+)(?!\d)""",
    )
    private val FALLBACK_EMOJI_SLUG_REGEX = Regex("""\([a-z][a-z0-9_]{1,31}\)""")
    private val URL_LIKE_TEXT_REGEX = Regex(
        """(?i)^(?:https?|pixiv)://|^(?:artworks|illusts?|novels?|users?|u)/\d+$""",
    )

    fun protect(text: String, spans: List<ProtectedSpan>): ProtectedTranslationText {
        if (text.isEmpty() || spans.isEmpty()) {
            return ProtectedTranslationText(protectedText = text, tokens = emptyList())
        }
        val valid = spans
            .filter { it.start >= 0 && it.end <= text.length && it.start < it.end }
            .sortedWith(compareBy<ProtectedSpan> { it.start }.thenByDescending { it.end - it.start })
        if (valid.isEmpty()) {
            return ProtectedTranslationText(protectedText = text, tokens = emptyList())
        }
        val accepted = ArrayList<ProtectedSpan>(valid.size)
        var lastEnd = 0
        for (span in valid) {
            if (span.start < lastEnd) continue
            accepted += span
            lastEnd = span.end
        }
        if (accepted.isEmpty()) {
            return ProtectedTranslationText(protectedText = text, tokens = emptyList())
        }
        val out = StringBuilder(text.length + accepted.size * 8)
        val tokens = ArrayList<String>(accepted.size)
        var cursor = 0
        for (span in accepted) {
            out.append(text, cursor, span.start)
            val index = tokens.size
            tokens += span.original
            out.append("[[HG").append(index).append("]]")
            cursor = span.end
        }
        out.append(text, cursor, text.length)
        return ProtectedTranslationText(protectedText = out.toString(), tokens = tokens)
    }

    fun protectExactTokens(
        text: String,
        exactTokens: Set<String>,
        extraSpans: List<ProtectedSpan> = emptyList(),
    ): ProtectedTranslationText {
        if (text.isEmpty() || (exactTokens.isEmpty() && extraSpans.isEmpty())) {
            return ProtectedTranslationText(protectedText = text, tokens = emptyList())
        }
        val spans = ArrayList<ProtectedSpan>(extraSpans)
        if (exactTokens.isNotEmpty()) {
            val sortedTokens = exactTokens
                .filter { it.isNotEmpty() }
                .sortedByDescending { it.length }
            var index = 0
            while (index < text.length) {
                var matched: String? = null
                for (token in sortedTokens) {
                    if (text.startsWith(token, startIndex = index)) {
                        matched = token
                        break
                    }
                }
                if (matched != null) {
                    spans += ProtectedSpan(index, index + matched.length, matched)
                    index += matched.length
                } else {
                    index++
                }
            }
        }
        return protect(text, spans)
    }

    fun protectUrlsAndTokens(
        text: String,
        exactTokens: Set<String> = emptySet(),
        extraSpans: List<ProtectedSpan> = emptyList(),
        protectFallbackEmojiSlugs: Boolean = false,
    ): ProtectedTranslationText {
        if (text.isEmpty()) return ProtectedTranslationText(text, emptyList())
        val spans = ArrayList<ProtectedSpan>(extraSpans)
        URL_TOKEN_REGEX.findAll(text).forEach { match ->
            val trimmed = trimTrailingUrlPunctuation(match.value)
            if (trimmed.isNotEmpty()) {
                spans += ProtectedSpan(match.range.first, match.range.first + trimmed.length, trimmed)
            }
        }
        PIXIV_SHORTHAND_REGEX.findAll(text).forEach { match ->
            spans += ProtectedSpan(match.range.first, match.range.last + 1, match.value)
        }
        if (protectFallbackEmojiSlugs && exactTokens.isEmpty()) {
            FALLBACK_EMOJI_SLUG_REGEX.findAll(text).forEach { match ->
                spans += ProtectedSpan(match.range.first, match.range.last + 1, match.value)
            }
        }
        return protectExactTokens(text, exactTokens, spans)
    }

    fun protectCommentTokens(
        text: String,
        emojiSlugs: Set<String>,
    ): ProtectedTranslationText {
        if (text.isEmpty()) return ProtectedTranslationText(text, emptyList())
        val extra = if (emojiSlugs.isEmpty()) {
            FALLBACK_EMOJI_SLUG_REGEX.findAll(text)
                .map { ProtectedSpan(it.range.first, it.range.last + 1, it.value) }
                .toList()
        } else {
            emptyList()
        }
        return protectExactTokens(text, emojiSlugs, extra)
    }

    fun restore(translatedText: String, tokens: List<String>): String {
        if (translatedText.isEmpty() || tokens.isEmpty()) return translatedText
        val afterDouble = PLACEHOLDER_DOUBLE_REGEX.replace(translatedText) { match ->
            val idx = match.groupValues[1].toIntOrNull()
            if (idx != null && idx in tokens.indices) tokens[idx] else match.value
        }
        return PLACEHOLDER_SINGLE_REGEX.replace(afterDouble) { match ->
            val idx = match.groupValues[1].toIntOrNull()
            if (idx != null && idx in tokens.indices) tokens[idx] else match.value
        }
    }

    fun protectCaptionForTranslation(
        rawHtml: String?,
        plainText: String,
    ): ProtectedCaptionTranslation {
        val source = rawHtml ?: plainText
        val parsed = parseCaptionContent(source)
        val text = parsed.text.ifBlank { plainText }
        if (text.isEmpty() || parsed.links.isEmpty()) {
            val urlsOnly = protectUrlsAndTokens(text)
            return ProtectedCaptionTranslation(
                protectedText = urlsOnly.protectedText,
                urlTokens = urlsOnly.tokens,
                anchors = emptyList(),
            )
        }
        val links = parsed.links
            .filter { it.start >= 0 && it.end <= text.length && it.start < it.end }
            .sortedBy { it.start }
        val urlTokens = ArrayList<String>()
        val anchors = ArrayList<ProtectedCaptionAnchor>()
        val out = StringBuilder(text.length + 32)
        var cursor = 0
        for (link in links) {
            if (link.start < cursor) continue
            if (link.start > cursor) {
                val segment = text.substring(cursor, link.start)
                val segProtected = protectUrlsAndTokens(segment)
                out.append(
                    renumberPlaceholders(segProtected.protectedText, urlTokens.size),
                )
                urlTokens.addAll(segProtected.tokens)
            }
            val visible = text.substring(link.start, link.end)
            val isUrlLike = URL_LIKE_TEXT_REGEX.containsMatchIn(visible.trim())
            if (isUrlLike) {
                val tokenIdx = urlTokens.size
                urlTokens += visible
                out.append("[[HG").append(tokenIdx).append("]]")
            } else {
                val anchorIdx = anchors.size
                anchors += ProtectedCaptionAnchor(target = link.target, displayUrl = link.displayUrl)
                out.append("[[HGL").append(anchorIdx).append("]]")
                    .append(visible)
                    .append("[[/HGL").append(anchorIdx).append("]]")
            }
            cursor = link.end
        }
        if (cursor < text.length) {
            val tail = text.substring(cursor)
            val tailProtected = protectUrlsAndTokens(tail)
            out.append(
                renumberPlaceholders(tailProtected.protectedText, urlTokens.size),
            )
            urlTokens.addAll(tailProtected.tokens)
        }
        return ProtectedCaptionTranslation(
            protectedText = out.toString(),
            urlTokens = urlTokens,
            anchors = anchors,
        )
    }

    fun restoreCaptionTranslation(
        translatedText: String,
        state: ProtectedCaptionTranslation,
    ): CaptionContent {
        if (translatedText.isBlank()) return CaptionContent("", emptyList())
        val restoredUrls = restore(translatedText, state.urlTokens)
        if (state.anchors.isEmpty()) {
            return parseCaptionContent(STRAY_MARKER_REGEX.replace(restoredUrls, ""))
        }

        // Extract surviving [[HGLn]]...[[/HGLn]] spans in order and strip markers cleanly.
        val openMatches = ANCHOR_OPEN_REGEX.findAll(restoredUrls).toList()
        val closeByIndex = HashMap<Int, List<MatchResult>>()
        ANCHOR_CLOSE_REGEX.findAll(restoredUrls).forEach { match ->
            val idx = match.groupValues[1].toIntOrNull() ?: return@forEach
            closeByIndex[idx] = closeByIndex[idx].orEmpty() + match
        }
        val markerRanges = ArrayList<Triple<IntRange, Int, Boolean>>()
        openMatches.forEach { m ->
            val idx = m.groupValues[1].toIntOrNull() ?: return@forEach
            markerRanges += Triple(m.range, idx, true)
        }
        ANCHOR_CLOSE_REGEX.findAll(restoredUrls).forEach { m ->
            val idx = m.groupValues[1].toIntOrNull() ?: return@forEach
            markerRanges += Triple(m.range, idx, false)
        }
        markerRanges.sortBy { it.first.first }

        val cleanedBuilder = StringBuilder(restoredUrls.length)
        val openStarts = HashMap<Int, Int>()
        val extractedLinks = ArrayList<CaptionLink>()
        var cursor = 0
        for ((range, idx, isOpen) in markerRanges) {
            if (range.first < cursor) continue
            if (range.first > cursor) {
                cleanedBuilder.append(restoredUrls, cursor, range.first)
            }
            if (idx in state.anchors.indices) {
                if (isOpen) {
                    openStarts[idx] = cleanedBuilder.length
                } else {
                    val start = openStarts.remove(idx)
                    val end = cleanedBuilder.length
                    if (start != null && end > start) {
                        val meta = state.anchors[idx]
                        extractedLinks += CaptionLink(
                            start = start,
                            end = end,
                            target = meta.target,
                            displayUrl = meta.displayUrl,
                        )
                    }
                }
            }
            cursor = range.last + 1
        }
        if (cursor < restoredUrls.length) {
            cleanedBuilder.append(restoredUrls, cursor, restoredUrls.length)
        }

        val cleanedRaw = cleanedBuilder.toString()
        val parsedUrls = parseCaptionContent(cleanedRaw)
        val leadingTrim = cleanedRaw.indexOfFirst { !it.isWhitespace() }.let { if (it < 0) cleanedRaw.length else it }
        val finalText = parsedUrls.text
        val merged = ArrayList<CaptionLink>(extractedLinks.size + parsedUrls.links.size)
        extractedLinks.forEach { link ->
            val s = (link.start - leadingTrim).coerceIn(0, finalText.length)
            val e = (link.end - leadingTrim).coerceIn(0, finalText.length)
            if (e > s) merged += link.copy(start = s, end = e)
        }
        parsedUrls.links.forEach { urlLink ->
            val overlaps = merged.any { existing -> urlLink.start < existing.end && urlLink.end > existing.start }
            if (!overlaps) merged += urlLink
        }
        return CaptionContent(
            text = finalText,
            links = merged.sortedBy { it.start },
        )
    }

    private fun renumberPlaceholders(text: String, offset: Int): String {
        if (offset == 0) return text
        return PLACEHOLDER_DOUBLE_REGEX.replace(text) { match ->
            val idx = match.groupValues[1].toIntOrNull() ?: return@replace match.value
            "[[HG${idx + offset}]]"
        }
    }

    private fun trimTrailingUrlPunctuation(url: String): String {
        var end = url.length
        while (end > 0) {
            val ch = url[end - 1]
            if (ch == '.' || ch == ',' || ch == ';' || ch == ':' || ch == '!' || ch == '?' ||
                ch == '。' || ch == '、' || ch == '；' || ch == '：' || ch == '！' || ch == '？'
            ) {
                end--
            } else if (ch == ')') {
                val openCount = url.substring(0, end).count { it == '(' }
                val closeCount = url.substring(0, end).count { it == ')' }
                if (closeCount > openCount) end-- else break
            } else {
                break
            }
        }
        return url.substring(0, end)
    }
}
