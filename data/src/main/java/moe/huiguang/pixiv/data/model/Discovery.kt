/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.model

import org.json.JSONObject

/** One neighbouring entry in a series. */
data class SeriesLink(
    val id: String,
    val title: String,
    val order: Int,
    /** Novels report `false` for entries the viewer cannot open. */
    val available: Boolean,
    /** Row metadata for the series list; empty when a caller built a bare link. */
    val thumbUrl: String = "",
    val userName: String = "",
    /** 0 = illustration, 1 = manga, -1 = novel. */
    val illustType: Int = 0,
    val pageCount: Int = 0,
    /** Native Pixiv official title translation when returned by the endpoint. */
    val officialTitleTranslation: OfficialTextTranslation? = null,
)

/** Series membership, as reported by `/ajax/illust/{id}` and `/ajax/novel/{id}`. */
data class SeriesNav(
    val seriesId: String,
    val title: String,
    val order: Int,
    val prev: SeriesLink?,
    val next: SeriesLink?,
)

/**
 * Which flavour of search to run.
 *
 * Pixiv distinguishes "title & caption" (`s_tc`) from an exact tag match
 * (`s_tag`); both are plain GETs against the same endpoint.
 */
enum class SearchMode(val sMode: String, val appTarget: String) {
    KEYWORD("s_tc", "title_and_caption"),
    TAG("s_tag", "partial_match_for_tags"),
    EXACT("s_tag_full", "exact_match_for_tags"),
    TITLE("s_tc", "title_and_caption"),
    ALL("s_tag_tc", "keyword");

    val tagScope get() = this == TAG || this == EXACT
    val key get() = name.lowercase()
    fun appTarget(novel: Boolean) = when {
        novel && (this == KEYWORD || this == TITLE) -> "keyword"
        else -> appTarget
    }

    fun webTarget(novel: Boolean) = when {
        novel && this == TAG -> "s_tag_only"
        novel && this == ALL -> "s_tag"
        else -> sMode
    }

    companion object {
        fun fromKey(key: String) = entries.firstOrNull { it.key == key } ?: KEYWORD
    }
}

/** One searched keyword or tag stored independently from work browsing history. */
data class SearchHistoryEntry(
    val query: String,
    /** Stable [SearchMode.key]. */
    val mode: String = "keyword",
    val at: Long = 0L,
)

/** One Pixiv recommended/trending tag paired with its representative artwork cover. */
data class TrendingTagItem(
    val tag: String,
    val translatedName: String = "",
    val thumbUrl: String = "",
    val illustId: String = "",
    val xRestrict: Int = 0,
    val aiType: Int = 0,
)

enum class SearchCategory { ILLUST, MANGA, NOVEL }

/** Metadata for a novel series, from `/ajax/novel/series/{id}` or `/v1/novel/series`. */
data class NovelSeries(
    val id: String,
    val title: String,
    val userId: String,
    val userName: String,
    val caption: String,
    val coverUrl: String,
    val total: Int,
    val isConcluded: Boolean,
    val isWatched: Boolean = false,
    val userAvatarUrl: String = "",
    val totalCharacterCount: Int = 0,
    val officialTranslation: WorkOfficialTranslation? = null,
)

/** Unified metadata for both manga/illust series and novel series. */
data class SeriesDetail(
    val id: String,
    /** `"manga"` or `"novel"`. */
    val kind: String,
    val title: String,
    val caption: String = "",
    val coverUrl: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val authorAvatarUrl: String = "",
    val total: Int = 0,
    val isConcluded: Boolean = false,
    val isWatched: Boolean = false,
    val totalCharacterCount: Int = 0,
    val createDate: String = "",
    val firstWorkId: String = "",
    val officialTranslation: WorkOfficialTranslation? = null,
)

/** Latest episode snapshot of a watched manga or novel series. */
data class WatchedSeriesUpdate(
    val seriesId: String,
    val seriesTitle: String,
    /** `"novel"` or `"manga"`. */
    val kind: String,
    val authorId: String,
    val authorName: String,
    val latestWorkId: String,
    val latestWorkTitle: String,
    val coverUrl: String,
    val episodeCount: Int = 0,
    val xRestrict: Int = 0,
    val aiType: Int = 0,
) {
    /** Stable key combining series + latest episode (or count fallback) for seen tracking. */
    val seenKey: String
        get() = "${kind}_${seriesId}_${latestWorkId.ifBlank { "ep$episodeCount" }}"
}

/** One search result, normalised across artworks and novels. */
data class SearchItem(
    val id: String,
    val category: SearchCategory,
    val title: String,
    /** The cropped thumbnail exactly as the endpoint returned it. */
    val thumbUrl: String,
    /** The same image without Pixiv's crop, used by the waterfall. */
    val fullUrl: String,
    val userId: String,
    val userName: String,
    val xRestrict: Int,
    val width: Int,
    val height: Int,
    val pageCount: Int,
    /** Novels only: character count. */
    val textCount: Int,
    val tags: List<String>,
    val seriesTitle: String?,
    val description: String = "",
    /** Novels only: estimated reading time in seconds. */
    val readingTime: Int = 0,
    /** Pixiv AI flag: 0 = unspecified, 1 = human, 2 = AI-generated. */
    val aiType: Int = 0,
    /** Public bookmark count (`-1` when the upstream endpoint omitted stats). */
    val bookmarkCount: Int = -1,
    /** Public view count (`-1` when the upstream endpoint omitted stats). */
    val viewCount: Int = -1,
    /** Pixiv App API sanity level (`0` = unknown, `2` = safe, `4` = borderline, `6` = R-18). */
    val sanityLevel: Int = 0,
    /** Whether the current signed-in user already bookmarked this work. */
    val isBookmarked: Boolean = false,
    /** Whether the signed-in user muted this work/tag/author on Pixiv. */
    val isMuted: Boolean = false,
    /** ISO-8601 creation timestamp if provided by the endpoint. */
    val createDate: String = "",
    /** Author avatar URL when included in search payloads. */
    val userAvatarUrl: String = "",
) {
    val isAdult: Boolean get() = xRestrict > 0
    val isAi: Boolean get() = aiType == 2

    /** height / width, or `null` when the endpoint reported no size (novels). */
    val aspectRatio: Float?
        get() = if (width > 0 && height > 0) height.toFloat() / width.toFloat() else null
}

/** One user returned by Pixiv author search. */
data class UserSearchItem(
    val userId: String,
    val userName: String,
    val avatarUrl: String,
    val comment: String = "",
    val recentWorks: List<SearchItem> = emptyList(),
)

/** Result of an author search page; [requiresLogin] is true when Pixiv refused anonymous access. */
data class UserSearchResult(
    val users: List<UserSearchItem>,
    val requiresLogin: Boolean = false,
)

/** One novel-series content page: viewable rows plus every member id. */
data class SeriesContent(
    val episodes: List<SeriesLink>,
    /** Includes entries the viewer cannot open, so description links can be de-duped. */
    val allIds: Set<String>,
)

/**
 * Reads `seriesNavData`, which both detail endpoints embed.
 *
 * Note the shapes differ: artwork series use a *string* `seriesId` and their
 * prev/next entries carry no `available` flag, while novel series use a number
 * and do set it. `optString` covers both, and a missing flag defaults to true.
 */
internal fun parseSeriesNav(b: JSONObject): SeriesNav? {
    val s = b.optJSONObject("seriesNavData") ?: return null
    val seriesId = s.optString("seriesId")
    if (seriesId.isEmpty() || seriesId == "null") return null

    fun link(key: String): SeriesLink? {
        val o = s.optJSONObject(key) ?: return null
        val id = o.optString("id")
        if (id.isEmpty() || id == "null") return null
        return SeriesLink(
            id = id,
            title = o.optString("title"),
            order = o.optInt("order"),
            available = o.optBoolean("available", true),
        )
    }

    return SeriesNav(
        seriesId = seriesId,
        title = s.optString("title"),
        order = s.optInt("order"),
        prev = link("prev"),
        next = link("next"),
    )
}

/** Dimension selector for `/ranking.php`. */
enum class RankingMode(val apiMode: String) {
    DAILY("daily"),
    WEEKLY("weekly"),
    MONTHLY("monthly"),
    ROOKIE("rookie"),
}

/** Sort order supported by Pixiv artwork/novel search. */
enum class SearchSortOrder(val apiOrder: String) {
    NEWEST("date_d"),
    OLDEST("date"),
    POPULAR("popular_d"),
}

/** AI generation filter for Pixiv artwork/novel search. */
enum class SearchAiFilter {
    ALL,
    ONLY_AI,
    HIDE_AI,
}

/** Preset minimum bookmark thresholds for Pixiv search filtering (`0` disables filtering). */
val SearchBookmarkPresets: List<Int> = listOf(100, 250, 500, 1000, 5000, 7500, 10000)

/** Age rating filter supported by Pixiv search. */
enum class SearchRatingFilter(val apiMode: String) {
    ALL("all"),
    SAFE("safe"),
    R18("r18"),
}

/** Relative date range filter for Pixiv artwork/novel search (free for all accounts). */
enum class SearchDateRange {
    ALL,
    LAST_WEEK,
    LAST_MONTH,
    LAST_YEAR,
    ;

    /** Returns `(startDate, endDate)` in `yyyy-MM-dd` (JST), or `null to null` for [ALL]. */
    fun resolveDateBounds(nowMillis: Long = System.currentTimeMillis()): Pair<String?, String?> {
        if (this == ALL) return null to null
        val today = java.time.Instant.ofEpochMilli(nowMillis)
            .atZone(java.time.ZoneId.of("Asia/Tokyo"))
            .toLocalDate()
        val start = when (this) {
            ALL -> null
            LAST_WEEK -> today.minusWeeks(1)
            LAST_MONTH -> today.minusMonths(1)
            LAST_YEAR -> today.minusYears(1)
        }
        return start?.toString() to today.toString()
    }
}

/** Remaining candidates from the same Web page. An empty list resumes at the next page. */
data class BookmarkContinuation(
    val candidates: List<SearchItem>,
    val hasMorePages: Boolean,
)

/** Active bookmark-filtering strategy kept consistent across pages of one stream. */
enum class BookmarkScanMode {
    AUTO,
    MILESTONE_TAGS,
    RAW_SCAN,
}

/** Result of a single independent search stream page (artworks or novels). */
data class SearchStreamPage(
    val items: List<SearchItem>,
    /** True when this stream still has candidates or upstream pages to check. */
    val hasMore: Boolean,
    val nextPage: Int,
    /** Raw item count returned by the endpoint before client-side category/rating/AI/bookmark filtering. */
    val rawCount: Int = items.size,
    val bookmarkContinuation: BookmarkContinuation? = null,
    /** Excludes works discarded solely because they belong to another tab. */
    val filteredByConditions: Boolean = rawCount > items.size,
    val bookmarkScanMode: BookmarkScanMode = BookmarkScanMode.AUTO,
)

data class AuthorWorksWindow(
    val items: List<SearchItem> = emptyList(),
    val hasNewer: Boolean = false,
    val hasOlder: Boolean = false,
    val allIds: List<String> = emptyList(),
    val illustIds: Set<String> = emptySet(),
    val mangaIds: Set<String> = emptySet(),
    val startIndex: Int = 0,
    val endIndex: Int = 0,
    val nextOlderUrl: String? = null,
    val nextOlderOffset: Int = 0,
    val nextOlderMangaUrl: String? = null,
    val nextOlderMangaOffset: Int = 0,
    val usesAppPaging: Boolean = false,
)

/** Autocomplete tag candidate returned by Pixiv search suggestions. */
data class TagSuggestion(
    val tag: String,
    val translatedName: String = "",
)

/** Classification of a Pixiv tag's Pixpedia encyclopedia entry. */
enum class TagEncyclopediaKind {
    NORMAL,
    REDIRECT,
    DISAMBIGUATION,
}

/** Aggregated metadata for a tag search query, extracted alongside page 1 results. */
data class TagMetadata(
    val tag: String,
    val englishName: String? = null,
    val illustTotal: Int = 0,
    val novelTotal: Int = 0,
    val officialCoverUrl: String? = null,
    val translatedName: String? = null,
    val romaji: String? = null,
    val pixpediaTag: String? = null,
    val pixpediaAbstract: String? = null,
    val pixpediaParentTag: String? = null,
    val pixpediaRelatedTags: List<String> = emptyList(),
    val pixpediaDisambiguationTags: List<String> = emptyList(),
    val pixpediaKind: TagEncyclopediaKind = TagEncyclopediaKind.NORMAL,
    val pixpediaRedirectTarget: String? = null,
    val pixpediaUrl: String? = null,
    val localizedNames: Map<String, String> = emptyMap(),
) {
    val totalWorks: Int get() = illustTotal + novelTotal
}

/** Search page result paired with optional tag metadata (populated on page 1). */
data class SearchPageResult(
    val items: List<SearchItem>,
    val tagMetadata: TagMetadata? = null,
)

/**
 * Undoes Pixiv's thumbnail crop.
 *
 * Search results carry `…/c/250x250_80_a2/img-master/…​_square1200.jpg`. Dropping
 * the `/c/WxH…/` resizer segment (and, for artworks, swapping `_square1200` for
 * `_master1200`) yields the uncropped file, whose real aspect ratio matches the
 * `width`/`height` the endpoint reported. Verified against the live CDN:
 * 250×250 cropped → 849×1200 uncropped, novel 427×600 → 640×900.
 */
internal fun uncropThumb(url: String): String = url
    .replace(Regex("/c/[0-9]+x[0-9]+(_[^/]+)?/"), "/")
    .replace("_square1200.jpg", "_master1200.jpg")
