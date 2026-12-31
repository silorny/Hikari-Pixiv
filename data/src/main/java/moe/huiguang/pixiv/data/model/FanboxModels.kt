/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.model

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URLDecoder
import java.util.Locale

data class FanboxCreator(
    val creatorId: String,
    val userId: String,
    val name: String,
    val avatarUrl: String,
    val coverUrl: String,
    val description: String,
    val isFollowed: Boolean = false,
    val isSupported: Boolean = false,
    val hasAdultContent: Boolean = false,
    val profileLinks: List<String> = emptyList(),
)

data class FanboxSelfUser(
    val userId: String,
    val name: String,
    val avatarUrl: String,
    val creatorId: String = "",
)

data class FanboxCreatorCardMeta(
    val minPlanFee: Int? = null,
    val hasFreePreview: Boolean = false,
    val fallbackCoverUrl: String = "",
)

data class FanboxPlan(
    val id: String,
    val title: String,
    val fee: Int,
    val description: String,
    val coverUrl: String,
    val creatorId: String,
)

data class FanboxPostSummary(
    val id: String,
    val title: String,
    val feeRequired: Int,
    val publishedAt: String,
    val updatedAt: String,
    val type: String,
    val excerpt: String,
    val coverUrl: String,
    val creatorId: String,
    val creatorName: String,
    val creatorAvatarUrl: String,
    val userId: String,
    val isRestricted: Boolean,
    val likeCount: Int = 0,
    val commentCount: Int = 0,
    val isLiked: Boolean = false,
    val tags: List<String> = emptyList(),
)

data class FanboxPostImage(
    val id: String,
    val extension: String,
    val width: Int,
    val height: Int,
    val originalUrl: String,
    val thumbnailUrl: String,
)

data class FanboxPostFile(
    val id: String,
    val name: String,
    val extension: String,
    val size: Long,
    val url: String,
)

data class FanboxAdjacentPost(
    val id: String,
    val title: String,
    val publishedAt: String = "",
)

sealed interface FanboxPostBlock {
    data class Heading(val text: String) : FanboxPostBlock
    data class Paragraph(val text: String) : FanboxPostBlock
    data class Image(val image: FanboxPostImage) : FanboxPostBlock
    data class File(val file: FanboxPostFile) : FanboxPostBlock
    data class Link(val label: String, val url: String) : FanboxPostBlock
}

data class FanboxPostDetail(
    val summary: FanboxPostSummary,
    val blocks: List<FanboxPostBlock>,
    val images: List<FanboxPostImage>,
    val files: List<FanboxPostFile>,
    val prevPost: FanboxAdjacentPost? = null,
    val nextPost: FanboxAdjacentPost? = null,
)

data class FanboxPostPage(
    val items: List<FanboxPostSummary>,
    val nextUrl: String? = null,
)

data class FanboxCreatorSearchPage(
    val items: List<FanboxCreator>,
    val nextPage: Int? = null,
)

data class FanboxComment(
    val id: String,
    val parentCommentId: String = "0",
    val rootCommentId: String = "0",
    val body: String,
    val createdAt: String,
    val likeCount: Int = 0,
    val isLiked: Boolean = false,
    val isOwn: Boolean = false,
    val userId: String,
    val userName: String,
    val userAvatarUrl: String,
    val replies: List<FanboxComment> = emptyList(),
)

data class FanboxCommentPage(
    val items: List<FanboxComment>,
    val nextUrl: String? = null,
    val viewMode: String = "",
)

data class FanboxTagSuggestion(
    val value: String,
    val count: Int = 0,
)

enum class FanboxCurrency(val code: String, val symbol: String) {
    CNY("CNY", "¥"),
    HKD("HKD", "HK$"),
    TWD("TWD", "NT$"),
    USD("USD", "$"),
    EUR("EUR", "€"),
    ;

    companion object {
        fun fromCode(code: String?): FanboxCurrency =
            entries.firstOrNull { it.code.equals(code?.trim(), ignoreCase = true) } ?: CNY
    }
}

data class FanboxExchangeRates(
    val base: String = "JPY",
    val rates: Map<String, Double> = emptyMap(),
    val dateLabel: String = "",
    val fetchedAtMs: Long = 0L,
    val source: String = "",
) {
    fun rateFor(currency: FanboxCurrency): Double? =
        rates[currency.code]?.takeIf { it.isFinite() && it > 0.0 }

    fun convertJpy(jpy: Int, currency: FanboxCurrency): Double? {
        if (jpy <= 0) return null
        val rate = rateFor(currency) ?: return null
        return jpy * rate
    }
}

sealed interface FanboxLinkTarget {
    data class Creator(val creatorId: String) : FanboxLinkTarget
    data class Post(val postId: String, val creatorId: String? = null) : FanboxLinkTarget
}

private val FANBOX_CREATOR_ID_REGEX = Regex("^[a-zA-Z0-9_-]+$")
private val FANBOX_POST_ID_REGEX = Regex("^[0-9]+$")
private val FANBOX_RESERVED_SUBDOMAINS = setOf(
    "www",
    "api",
    "downloads",
    "accounts",
    "pixiv",
    "img",
    "help",
    "official",
)

/**
 * Parses an official FANBOX creator or post URL into a [FanboxLinkTarget],
 * returning `null` for non-FANBOX hosts, reserved subdomains, or unsupported paths.
 */
fun parseFanboxUrl(rawUrl: String): FanboxLinkTarget? {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() || it.code < 0x20 }) {
        return null
    }
    val parsed = trimmed.toHttpUrlOrNull() ?: return null
    if (parsed.scheme != "http" && parsed.scheme != "https") return null
    if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return null

    val host = parsed.host.trimEnd('.').lowercase(Locale.ROOT)
    val segments = parsed.pathSegments.filter { it.isNotEmpty() }

    if (host == "fanbox.cc" || host == "www.fanbox.cc") {
        val first = segments.firstOrNull() ?: return null
        if (!first.startsWith("@")) return null
        val creatorId = first.substring(1)
        if (!FANBOX_CREATOR_ID_REGEX.matches(creatorId)) return null
        return when (segments.size) {
            1 -> FanboxLinkTarget.Creator(creatorId)
            2 -> if (segments[1] == "plans" || segments[1] == "posts") {
                FanboxLinkTarget.Creator(creatorId)
            } else {
                null
            }
            3 -> when (segments[1]) {
                "posts" -> {
                    val postId = segments[2]
                    if (!FANBOX_POST_ID_REGEX.matches(postId)) return null
                    FanboxLinkTarget.Post(postId = postId, creatorId = creatorId)
                }
                "plans" -> {
                    val planId = segments[2]
                    if (!FANBOX_POST_ID_REGEX.matches(planId)) return null
                    FanboxLinkTarget.Creator(creatorId)
                }
                else -> null
            }
            else -> null
        }
    }

    if (host.endsWith(".fanbox.cc")) {
        val sub = host.removeSuffix(".fanbox.cc")
        if (sub.isEmpty() || sub.contains('.')) return null
        if (sub in FANBOX_RESERVED_SUBDOMAINS) return null
        if (!FANBOX_CREATOR_ID_REGEX.matches(sub)) return null
        return when (segments.size) {
            0 -> FanboxLinkTarget.Creator(sub)
            1 -> if (segments[0] == "plans" || segments[0] == "posts") {
                FanboxLinkTarget.Creator(sub)
            } else {
                null
            }
            2 -> when (segments[0]) {
                "posts" -> {
                    val postId = segments[1]
                    if (!FANBOX_POST_ID_REGEX.matches(postId)) return null
                    FanboxLinkTarget.Post(postId = postId, creatorId = sub)
                }
                "plans" -> {
                    val planId = segments[1]
                    if (!FANBOX_POST_ID_REGEX.matches(planId)) return null
                    FanboxLinkTarget.Creator(sub)
                }
                else -> null
            }
            else -> null
        }
    }

    return null
}

data class FanboxCaptionLink(
    val target: FanboxLinkTarget,
    val url: String,
    val label: String = "",
) {
    val dedupKey: String
        get() = when (target) {
            is FanboxLinkTarget.Creator -> "creator:${target.creatorId.lowercase(Locale.ROOT)}"
            is FanboxLinkTarget.Post -> "post:${target.postId}"
        }
}

private val FANBOX_HTML_ANCHOR = Regex(
    """<a\b[^>]*?href\s*=\s*["']([^"']+)["'][^>]*?>(.*?)</a>""",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
)
private val FANBOX_BARE_URL = Regex("""https?://[^\s<>"'\]」】』）\u3000]+""", RegexOption.IGNORE_CASE)
private val FANBOX_HTML_TAGS = Regex("<[^>]+>")
private val FANBOX_HTTP_HOST = Regex("""(?i)^https?://(?:(?:www|touch)\.)?pixiv\.net(?:/|\?|$)""")

private fun decodeFanboxEntities(raw: String): String = raw
    .replace("&nbsp;", " ")
    .replace("&amp;", "&")
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&quot;", "\"")
    .replace("&#39;", "'")
    .replace("&apos;", "'")

private fun unwrapFanboxPixivJump(raw: String): String {
    val trimmed = raw.trim()
    val jumpIdx = trimmed.indexOf("jump.php?", ignoreCase = true)
    if (jumpIdx < 0) return trimmed
    val prefix = trimmed.substring(0, jumpIdx)
    val isPixivJump = prefix.isEmpty() || prefix == "/" || FANBOX_HTTP_HOST.containsMatchIn(prefix)
    if (!isPixivJump) return trimmed
    val query = trimmed.substring(jumpIdx + "jump.php?".length)
    val encoded = if (query.startsWith("url=", ignoreCase = true)) {
        query.substringAfter('=').substringBefore('&')
    } else {
        query.split('&').firstOrNull { it.startsWith("url=", ignoreCase = true) }
            ?.substringAfter('=')
            ?: query.substringBefore('&')
    }
    if (encoded.isBlank()) return trimmed
    return runCatching { URLDecoder.decode(encoded.replace("+", "%2B"), "UTF-8") }
        .getOrDefault(trimmed)
}

private fun trimFanboxTrailingPunctuation(url: String): String {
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

/**
 * Extracts unique FANBOX creator and post links from an artwork/novel HTML description,
 * unwrapping Pixiv `jump.php?url=...` redirects and preserving source order.
 */
fun parseFanboxLinksFromHtml(rawHtml: String): List<FanboxCaptionLink> {
    if (rawHtml.isBlank()) return emptyList()
    val found = LinkedHashMap<String, FanboxCaptionLink>()

    fun record(rawUrl: String, label: String) {
        val unwrapped = unwrapFanboxPixivJump(decodeFanboxEntities(rawUrl)).trim()
        val cleanUrl = trimFanboxTrailingPunctuation(unwrapped)
        val target = parseFanboxUrl(cleanUrl) ?: return
        val cleanLabel = decodeFanboxEntities(FANBOX_HTML_TAGS.replace(label, " "))
            .replace(Regex("\\s+"), " ")
            .trim()
            .takeUnless { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
            .orEmpty()
        val entry = FanboxCaptionLink(target = target, url = cleanUrl, label = cleanLabel)
        val existing = found[entry.dedupKey]
        if (existing == null) {
            found[entry.dedupKey] = entry
        } else if (existing.label.isBlank() && entry.label.isNotBlank()) {
            found[entry.dedupKey] = existing.copy(label = entry.label)
        }
    }

    FANBOX_HTML_ANCHOR.findAll(rawHtml).forEach { match ->
        record(match.groupValues[1], match.groupValues[2])
    }
    val plain = FANBOX_HTML_ANCHOR.replace(rawHtml, " ")
    FANBOX_BARE_URL.findAll(plain).forEach { match ->
        record(match.value, "")
    }
    return found.values.toList()
}

/**
 * Extracts unique FANBOX creator and post links from an author profile.
 */
fun extractFanboxLinksFromProfile(
    comment: String,
    webpage: String?,
    socialLinks: List<String>,
): List<FanboxCaptionLink> {
    val found = LinkedHashMap<String, FanboxCaptionLink>()

    fun record(rawUrl: String?) {
        val raw = rawUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return
        val cleanUrl = trimFanboxTrailingPunctuation(unwrapFanboxPixivJump(raw))
        val target = parseFanboxUrl(cleanUrl) ?: return
        val entry = FanboxCaptionLink(target = target, url = cleanUrl)
        found.putIfAbsent(entry.dedupKey, entry)
    }

    record(webpage)
    socialLinks.forEach(::record)
    if (comment.isNotBlank()) {
        FANBOX_BARE_URL.findAll(comment).forEach { match -> record(match.value) }
    }
    return found.values.toList()
}
