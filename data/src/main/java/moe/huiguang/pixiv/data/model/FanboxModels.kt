/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.model

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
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
            3 -> {
                if (segments[1] != "posts") return null
                val postId = segments[2]
                if (!FANBOX_POST_ID_REGEX.matches(postId)) return null
                FanboxLinkTarget.Post(postId = postId, creatorId = creatorId)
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
            2 -> {
                if (segments[0] != "posts") return null
                val postId = segments[1]
                if (!FANBOX_POST_ID_REGEX.matches(postId)) return null
                FanboxLinkTarget.Post(postId = postId, creatorId = sub)
            }
            else -> null
        }
    }

    return null
}
