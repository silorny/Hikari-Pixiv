/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.search

/**
 * Represents one tag term in a composite Pixiv tag expression.
 */
data class SearchTagToken(
    val tag: String,
    val excluded: Boolean = false,
    val anyOf: Boolean = false,
) {
    fun nextCondition() = when {
        excluded -> SearchTagToken(tag, anyOf = true)
        anyOf -> SearchTagToken(tag)
        else -> SearchTagToken(tag, excluded = true)
    }

    fun label(tagScope: Boolean): String {
        val prefix = when {
            excluded -> "-"
            anyOf -> "~"
            else -> ""
        }
        return prefix + (if (tagScope) "#" else "") + tag
    }
}

/**
 * Partial trailing word currently being typed for tag autocomplete.
 */
data class AutocompleteTarget(
    val token: String,
    val prefixExcluded: Boolean = false,
)

/**
 * Pure parser and formatter for Pixiv multi-tag & exclusion expressions
 * (e.g. `"東方Project 博麗霊夢"`, `"初音ミク -AI"`, `"東方 -R-18"`).
 */
object MultiTagQuery {

    private val whitespace = Regex("\\s+")
    private val STANDARD_BOOKMARK_TIERS = listOf(100, 500, 1000, 5000, 10000, 30000, 50000, 100000)
    private const val MAX_PIXIV_QUERY_LENGTH = 256
    private val MILESTONE_TAG_REGEX = Regex("(\\d+)users入り$", RegexOption.IGNORE_CASE)

    /**
     * Returns true when [raw] represents a multi-tag, exclusion (`-tag`),
     * or boolean expression (`OR` / parens) rather than one single exact tag.
     */
    fun isCompoundTagQuery(raw: String?): Boolean {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return false
        val parts = text.split(whitespace).filter { it.isNotEmpty() }
        if (parts.size > 1) return true
        val single = parts.first()
        return single.startsWith("-") || single.startsWith("~#")
    }

    /**
     * Extracts individual [SearchTagToken]s from [raw], normalizing optional leading `#`,
     * preserving first-seen order and deduplicating case-insensitively on tag name.
     */
    fun parseTokens(raw: String?): List<SearchTagToken> {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return emptyList()
        val result = ArrayList<SearchTagToken>()
        val seenIndex = HashMap<String, Int>()
        val parts = text.split(whitespace)
        for ((index, segment) in parts.withIndex()) {
            if (segment.isEmpty()) continue
            if (segment == "OR" || segment == "(" || segment == ")" || segment == "-") continue
            val afterOr = parts.getOrNull(index - 1) == "OR"
            val beforeOr = parts.getOrNull(index + 1) == "OR"
            // Only strip the group delimiter, preserving parentheses in tags like name(series).
            val term = if (afterOr || beforeOr) {
                val balance = segment.count { it == '(' } - segment.count { it == ')' }
                when {
                    beforeOr && balance > 0 -> segment.removePrefix("(")
                    afterOr && balance < 0 -> segment.removeSuffix(")")
                    else -> segment
                }
            } else segment
            val excluded = term.startsWith("-")
            val anyOf = !excluded && (term.startsWith("~#") || afterOr || beforeOr)
            val tag = term.removePrefix("-").removePrefix("~#").trimStart('#').trim()
            if (tag.isEmpty()) continue
            val key = tag.lowercase()
            val existing = seenIndex[key]
            val token = SearchTagToken(tag = tag, excluded = excluded, anyOf = anyOf)
            if (existing != null) {
                result[existing] = token
            } else {
                seenIndex[key] = result.size
                result += token
            }
        }
        return result
    }

    fun hasExcludedToken(raw: String?): Boolean =
        parseTokens(raw).any { it.excluded }

    // Keep the editor's order and lone OR member across history and route round trips.
    fun formatTokens(tokens: List<SearchTagToken>): String = tokens.joinToString(" ") {
        if (it.anyOf) it.label(true) else it.label(false)
    }

    fun toPixivQuery(query: String): String {
        if (!query.contains("~#")) return query
        val tokens = parseTokens(query)
        val alternatives = tokens.filter { it.anyOf }
        val terms = tokens.filterNot { it.anyOf }.map { it.label(false) }.toMutableList()
        if (alternatives.isNotEmpty()) {
            val group = alternatives.joinToString(" OR ") { it.tag }
            terms += if (alternatives.size > 1 && terms.isNotEmpty()) "($group)" else group
        }
        return terms.joinToString(" ")
    }

    fun cycleCondition(rawQuery: String, tag: String): String =
        formatTokens(parseTokens(rawQuery).map { if (it.tag.equals(tag, true)) it.nextCondition() else it })

    private fun normalizeTag(tag: String): String = tag.trim().trimStart('#').replace(whitespace, "_")

    /** Only the explicit split action treats slash-separated parts as alternatives. */
    fun fromSlashSeparatedTag(tag: String): String? {
        if ('/' !in tag) return null
        val parts = tag.split('/').map(::normalizeTag)
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
        if (parts.size < 2) return null
        return formatTokens(parts.map { SearchTagToken(it, anyOf = true) })
    }

    /**
     * Appends or updates [tag] in [rawQuery] while avoiding case-insensitive duplicates.
     */
    fun appendTag(
        rawQuery: String,
        tag: String,
        excluded: Boolean = false,
    ): String {
        val clean = normalizeTag(tag)
        if (clean.isEmpty()) return formatTokens(parseTokens(rawQuery))
        val tokens = parseTokens(rawQuery).toMutableList()
        val key = clean.lowercase()
        val idx = tokens.indexOfFirst { it.tag.equals(key, ignoreCase = true) }
        val replacement = SearchTagToken(tag = clean, excluded = excluded)
        if (idx >= 0) {
            tokens[idx] = replacement
        } else {
            tokens += replacement
        }
        return formatTokens(tokens)
    }

    /** Toggles whether [tag] is excluded (`-tag`) or included inside [rawQuery]. */
    fun toggleExclusion(rawQuery: String, tag: String): String {
        val clean = tag.trim().trimStart('#')
        if (clean.isEmpty()) return formatTokens(parseTokens(rawQuery))
        val updated = parseTokens(rawQuery).map { token ->
            if (token.tag.equals(clean, ignoreCase = true)) {
                token.copy(excluded = !token.excluded, anyOf = false)
            } else {
                token
            }
        }
        return formatTokens(updated)
    }

    /** Removes [tag] from [rawQuery] and returns the normalized query string. */
    fun removeToken(rawQuery: String, tag: String): String {
        val clean = tag.trim().trimStart('#')
        if (clean.isEmpty()) return formatTokens(parseTokens(rawQuery))
        val updated = parseTokens(rawQuery).filterNot { it.tag.equals(clean, ignoreCase = true) }
        return formatTokens(updated)
    }

    /**
     * Extracts the active trailing token for autocomplete from [rawInput],
     * ignoring completed words before the last whitespace and direct links/PIDs.
     */
    fun extractAutocompleteTarget(rawInput: String): AutocompleteTarget? {
        if (rawInput.isBlank()) return null
        if (rawInput.last().isWhitespace()) return null
        val fullTrimmed = rawInput.trim()
        if (fullTrimmed.all { it in '0'..'9' }) return null
        val lowerFull = fullTrimmed.lowercase()
        if (lowerFull.startsWith("http://") ||
            lowerFull.startsWith("https://") ||
            lowerFull.startsWith("pixiv://") ||
            lowerFull.contains("pixiv.net") ||
            lowerFull.contains("pixiv.me") ||
            lowerFull.contains("pixivision.net")
        ) {
            return null
        }
        val lastSep = rawInput.indexOfLast { it.isWhitespace() }
        val trailing = if (lastSep >= 0) rawInput.substring(lastSep + 1) else rawInput
        val prefixExcluded = trailing.startsWith("-")
        val withoutSign = if (prefixExcluded) trailing.substring(1) else trailing
        val clean = withoutSign.trimStart('#').trim()
        if (clean.isEmpty()) return null
        if (clean.all { it in '0'..'9' } && lastSep < 0) return null
        return AutocompleteTarget(token = clean, prefixExcluded = prefixExcluded)
    }

    /**
     * Replaces the trailing partial token in [rawInput] with [selectedTag] (preserving
     * any earlier tokens and a leading `-` exclusion flag) and appends a trailing space
     * so another tag can be added immediately.
     */
    fun replaceTrailingToken(
        rawInput: String,
        selectedTag: String,
    ): String {
        val cleanSelected = selectedTag.trim().trimStart('#')
        if (cleanSelected.isEmpty()) return rawInput
        val prefixTokens = if (rawInput.isNotBlank() && rawInput.last().isWhitespace()) {
            parseTokens(rawInput)
        } else {
            val lastSep = rawInput.indexOfLast { it.isWhitespace() }
            if (lastSep > 0) parseTokens(rawInput.substring(0, lastSep)) else emptyList()
        }
        val targetExcluded = extractAutocompleteTarget(rawInput)?.prefixExcluded == true
        val merged = prefixTokens.toMutableList()
        val idx = merged.indexOfFirst { it.tag.equals(cleanSelected, ignoreCase = true) }
        val replacement = SearchTagToken(tag = cleanSelected, excluded = targetExcluded)
        if (idx >= 0) {
            merged[idx] = replacement
        } else {
            merged += replacement
        }
        return "${formatTokens(merged)} "
    }

    /**
     * Combines committed [tokens] with an optional un-bubbled [draft] into a single
     * deduplicated Pixiv expression string.
     */
    fun combineQuery(
        tokens: List<SearchTagToken>,
        draft: String = "",
    ): String {
        val merged = tokens.toMutableList()
        if (draft.isNotBlank()) {
            parseTokens(draft).forEach { next ->
                val idx = merged.indexOfFirst { it.tag.equals(next.tag, ignoreCase = true) }
                if (idx >= 0) {
                    merged[idx] = next
                } else {
                    merged += next
                }
            }
        }
        return formatTokens(merged)
    }

    /**
     * Extracts completed tokens when [draft] contains whitespace (e.g. pressing Space
     * after typing a tag) and returns `(completedTokens, remainingDraft)`.
     */
    fun splitDraftOnSpace(draft: String): Pair<List<SearchTagToken>, String>? {
        val lastSpace = draft.indexOfLast { it.isWhitespace() }
        if (lastSpace < 0) return null
        val committedPart = draft.substring(0, lastSpace)
        val remaining = draft.substring(lastSpace + 1).trimStart()
        val completed = parseTokens(committedPart)
        return completed to remaining
    }

    /**
     * Appends a single trailing multi-tier `users入り` clause covering `[minBookmarks, ∞)`
     * so non-Premium searches recall high-bookmark works without missing higher tiers.
     * Returns `null` when rewriting should be skipped (blank, explicit `users入り`, or too long).
     */
    fun appendBookmarkMilestoneClause(rawQuery: String, minBookmarks: Int): String? {
        val base = toPixivQuery(rawQuery.trim()).trim()
        if (base.isEmpty() || minBookmarks <= 0) return null
        if (base.contains("users入り", ignoreCase = true)) return null
        val clause = if (minBookmarks < 500) {
            "users入り"
        } else {
            val floorTier = STANDARD_BOOKMARK_TIERS.lastOrNull { it <= minBookmarks } ?: 500
            val tiers = STANDARD_BOOKMARK_TIERS.filter { it >= floorTier }
            "(" + tiers.joinToString(" OR ") { "${it}users入り" } + ")"
        }
        val wrappedBase = if (hasTopLevelOr(base)) "($base)" else base
        val combined = "$wrappedBase $clause"
        return combined.takeIf { it.length <= MAX_PIXIV_QUERY_LENGTH }
    }

    private fun hasTopLevelOr(query: String): Boolean {
        var depth = 0
        var i = 0
        while (i < query.length) {
            when (query[i]) {
                '(' -> depth++
                ')' -> if (depth > 0) depth--
            }
            if (depth == 0 && query.startsWith(" OR ", startIndex = i)) {
                return true
            }
            i++
        }
        return false
    }

    /**
     * Verifies exact tag semantics client-side when `SearchMode.EXACT` temporarily uses
     * partial matching upstream to capture prefixed milestone tags like `オリジナル1000users入り`.
     */
    fun matchesExactTags(itemTags: List<String>, rawQuery: String): Boolean {
        val tokens = parseTokens(rawQuery)
        if (tokens.isEmpty()) return true
        val required = tokens.filterNot { it.excluded || it.anyOf }
        val anyOf = tokens.filter { it.anyOf }
        val excluded = tokens.filter { it.excluded }
        if (required.any { req -> itemTags.none { it.equals(req.tag, ignoreCase = true) } }) {
            return false
        }
        if (anyOf.isNotEmpty() &&
            anyOf.none { alt -> itemTags.any { it.equals(alt.tag, ignoreCase = true) } }
        ) {
            return false
        }
        if (excluded.any { exc -> itemTags.any { it.equals(exc.tag, ignoreCase = true) } }) {
            return false
        }
        return true
    }

    /**
     * Extracts the largest numeric floor implied by `(\d+)users入り$` tags on a work,
     * or `-1` when no milestone tag is present.
     */
    fun inferMilestoneBookmarkFloor(tags: List<String>): Int {
        var best = -1
        for (tag in tags) {
            val match = MILESTONE_TAG_REGEX.find(tag.trim()) ?: continue
            val value = match.groupValues.getOrNull(1)?.toIntOrNull() ?: continue
            if (value > best) best = value
        }
        return best
    }
}
