package moe.huiguang.pixiv.ui.search

import moe.huiguang.pixiv.data.model.SearchCategory
import moe.huiguang.pixiv.data.model.SearchHistoryEntry
import moe.huiguang.pixiv.data.model.SearchItem
import moe.huiguang.pixiv.data.model.SearchMode
import moe.huiguang.pixiv.data.model.TagMetadata
import moe.huiguang.pixiv.data.model.TagSuggestion
import moe.huiguang.pixiv.data.model.TrendingTagItem
import moe.huiguang.pixiv.data.search.SearchIntent
import moe.huiguang.pixiv.data.search.SearchTagToken
import moe.huiguang.pixiv.data.store.ContentFilter
import moe.huiguang.pixiv.data.store.ContentFilterPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchAutocompleteTest {

    @Test
    fun `recommendations count distinct cooccurrences and skip hidden or excluded works`() {
        val work = SearchItem(
            id = "1", category = SearchCategory.ILLUST, title = "", thumbUrl = "sky.jpg", fullUrl = "",
            userId = "", userName = "", xRestrict = 0, width = 1, height = 1, pageCount = 1,
            textCount = 0, tags = listOf("Sea", "Sky", "SKY", "Cloud"), seriesTitle = null,
        )
        val tags = recommendTags(
            tokens = listOf(SearchTagToken("sea"), SearchTagToken("night", excluded = true)),
            works = listOf(
                work, work.copy(id = "2", tags = listOf("sea", "cloud")),
                work.copy(id = "3", tags = listOf("Night", "Moon")),
                work.copy(id = "4", tags = listOf("Muted"), isMuted = true),
                work.copy(id = "5", tags = listOf("Blurred"), xRestrict = 1),
                work.copy(id = "6", tags = listOf("Hidden"), aiType = 2),
            ),
            favorites = listOf("sky", "Night", "BLOCKED"),
            history = listOf(SearchHistoryEntry("Sea Sand -Wind", "tag")),
            trending = listOf(TrendingTagItem("Sun", "太阳", "sun.jpg"), TrendingTagItem("Fog", translatedName = "blocked")),
            filter = ContentFilter(
                blockedTags = setOf("blocked"), r18 = ContentFilterPolicy.BLUR, ai = ContentFilterPolicy.FILTER,
            ),
        )
        assertEquals(listOf("Cloud", "SKY", "Sand", "Sun"), tags.map { it.text })
        assertEquals("sky.jpg", tags.first().coverUrl)
        assertEquals("sun.jpg", tags.last().coverUrl)
        assertEquals("太阳", tags.last().secondaryText)
    }

    @Test
    fun `cold recommendations prioritize related tag history and limit fallback candidates`() {
        val tags = recommendTags(
            tokens = listOf(SearchTagToken("Sea", anyOf = true)),
            works = emptyList(),
            favorites = listOf("Sky"),
            history = listOf(SearchHistoryEntry("sea ~#Cloud -Night", "exact"), SearchHistoryEntry("keyword")),
            trending = (1..20).map { TrendingTagItem("trend$it") },
            filter = ContentFilter(),
        )
        assertEquals(listOf("Cloud", "Sky") + (1..4).map { "trend$it" }, tags.map { it.text })
    }

    @Test
    fun `buildLocalSuggestions emits direct jump options for numeric ID and single jump for URL`() {
        val pid = buildLocalSuggestions(
            draftInput = "150930584",
            committedTokens = emptyList(),
            history = listOf(SearchHistoryEntry("150930584")),
            favoriteTags = emptyList(),
            trendingTags = emptyList(),
            contentFilter = ContentFilter(),
        )
        assertEquals(3, pid.size)
        assertTrue(pid.all { it.kind == SearchSuggestionKind.DIRECT })
        assertEquals(
            listOf(SearchIntent.Kind.ILLUST, SearchIntent.Kind.AUTHOR, SearchIntent.Kind.NOVEL),
            pid.map { (it.directIntent as SearchIntent.Direct).kind },
        )

        val link = buildLocalSuggestions(
            draftInput = "https://www.pixiv.net/artworks/999",
            committedTokens = emptyList(),
            history = emptyList(),
            favoriteTags = emptyList(),
            trendingTags = emptyList(),
            contentFilter = ContentFilter(),
        )
        assertEquals(1, link.size)
        assertEquals(SearchSuggestionKind.DIRECT, link[0].kind)
    }

    @Test
    fun `buildLocalSuggestions ranks non-history matches before history, filters blocked tags, and ignores committed tokens`() {
        val results = buildLocalSuggestions(
            draftInput = "博",
            committedTokens = listOf(SearchTagToken("東方Project")),
            history = listOf(
                SearchHistoryEntry("東方Project", mode = "tag"),
                SearchHistoryEntry("东方风", mode = "keyword"),
                SearchHistoryEntry("博麗歴史", mode = "tag"),
            ),
            favoriteTags = listOf("小博", "博麗神社"),
            trendingTags = listOf(
                TrendingTagItem(tag = "博麗霊夢", translatedName = "Reimu", thumbUrl = "https://i.pximg.net/reimu.jpg"),
                TrendingTagItem(tag = "blocked_博", translatedName = "blocked"),
            ),
            contentFilter = ContentFilter(blockedTags = setOf("blocked_博")),
        )

        assertEquals(listOf("博麗神社", "博麗霊夢", "小博", "博麗歴史"), results.map { it.text })
        assertEquals(SearchSuggestionKind.FAVORITE, results[0].kind)
        assertEquals(SearchSuggestionKind.TRENDING, results[1].kind)
        assertEquals("https://i.pximg.net/reimu.jpg", results[1].coverUrl)
        assertEquals(SearchSuggestionKind.FAVORITE, results[2].kind)
        assertEquals(SearchSuggestionKind.HISTORY, results[3].kind)
    }

    @Test
    fun `keyword mode suppresses tag autocomplete suggestions while preserving direct intents`() {
        val direct = buildLocalSuggestions(
            draftInput = "150930584",
            committedTokens = emptyList(),
            history = emptyList(),
            favoriteTags = listOf("BlueArchive"),
            trendingTags = emptyList(),
            contentFilter = ContentFilter(),
            includeTagSuggestions = false,
        )
        assertEquals(3, direct.size)
        assertTrue(direct.all { it.kind == SearchSuggestionKind.DIRECT })

        val keywordLocal = buildLocalSuggestions(
            draftInput = "Blue",
            committedTokens = emptyList(),
            history = listOf(SearchHistoryEntry("BlueArchive", mode = "tag")),
            favoriteTags = listOf("BlueArchive"),
            trendingTags = listOf(TrendingTagItem(tag = "BlueArchive")),
            contentFilter = ContentFilter(),
            includeTagSuggestions = false,
        )
        assertTrue(keywordLocal.isEmpty())

        val keywordMerged = mergeSuggestions(
            local = keywordLocal,
            remote = listOf(TagSuggestion(tag = "BlueArchive")),
            committedTokens = emptyList(),
            contentFilter = ContentFilter(),
            includeTagSuggestions = false,
        )
        assertTrue(keywordMerged.isEmpty())
    }

    @Test
    fun `mergeSuggestions defers history entries behind remote tags and enriches work counts and official covers`() {
        val local = listOf(
            SearchSuggestion(
                text = "初音ミク履歴",
                secondaryText = "",
                kind = SearchSuggestionKind.HISTORY,
                historyMode = SearchMode.TAG,
            ),
        )
        val merged = mergeSuggestions(
            local = local,
            remote = listOf(
                TagSuggestion(tag = "初音ミク", translatedName = "初音未来"),
                TagSuggestion(tag = "初音ミク1000users入り", translatedName = ""),
                TagSuggestion(tag = "blockedTag", translatedName = "hidden"),
            ),
            committedTokens = emptyList(),
            contentFilter = ContentFilter(blockedTags = setOf("blockedTag")),
            earlyCovers = mapOf(
                "初音ミク" to "https://example.test/early.jpg",
                "初音ミク1000users入り" to "https://example.test/previous.jpg",
                "初音ミク履歴" to "https://example.test/history.jpg",
                "blockedtag" to "https://example.test/blocked.jpg",
            ),
            resolvedMetadata = mapOf(
                "初音ミク1000users入り" to TagMetadata(
                    tag = "初音ミク1000users入り",
                    illustTotal = 1234,
                    officialCoverUrl = "https://i.pximg.net/1000.jpg",
                ),
            ),
        )

        assertEquals(3, merged.size)
        assertEquals("初音ミク", merged[0].text)
        assertEquals(SearchSuggestionKind.REMOTE, merged[0].kind)
        assertEquals("https://example.test/early.jpg", merged[0].coverUrl)
        assertEquals(0, merged[0].totalWorks)
        assertEquals("初音ミク1000users入り", merged[1].text)
        assertEquals("https://i.pximg.net/1000.jpg", merged[1].coverUrl)
        assertEquals(1234, merged[1].totalWorks)
        assertEquals(SearchSuggestionKind.REMOTE, merged[1].kind)
        assertEquals("初音ミク履歴", merged[2].text)
        assertEquals("https://example.test/history.jpg", merged[2].coverUrl)
        assertEquals(SearchSuggestionKind.HISTORY, merged[2].kind)
    }

    @Test
    fun `extractMatchedAuthorsFromWorks groups matching creators and caps at three`() {
        val works = listOf(
            SearchItem(
                id = "1",
                category = SearchCategory.ILLUST,
                title = "W1",
                thumbUrl = "https://i.pximg.net/1.jpg",
                fullUrl = "https://i.pximg.net/1.jpg",
                userId = "900",
                userName = "Aplior",
                xRestrict = 0,
                width = 100,
                height = 100,
                pageCount = 1,
                textCount = 0,
                tags = emptyList(),
                seriesTitle = null,
                userAvatarUrl = "https://i.pximg.net/avatar900.jpg",
            ),
            SearchItem(
                id = "2",
                category = SearchCategory.ILLUST,
                title = "W2",
                thumbUrl = "https://i.pximg.net/2.jpg",
                fullUrl = "https://i.pximg.net/2.jpg",
                userId = "901",
                userName = "SomeoneElse",
                xRestrict = 0,
                width = 100,
                height = 100,
                pageCount = 1,
                textCount = 0,
                tags = emptyList(),
                seriesTitle = null,
            ),
        )
        val authors = extractMatchedAuthorsFromWorks("aplior", works)
        assertEquals(1, authors.size)
        assertEquals("900", authors[0].userId)
        assertEquals("Aplior", authors[0].userName)
        assertEquals("https://i.pximg.net/avatar900.jpg", authors[0].avatarUrl)
    }

    @Test
    fun `direct preview helpers handle found, not found, blur, and content filter hide states`() {
        val illust = SearchItem(
            id = "42",
            category = SearchCategory.ILLUST,
            title = "Night Sky",
            thumbUrl = "https://i.pximg.net/42.jpg",
            fullUrl = "https://i.pximg.net/42_o.jpg",
            userId = "7",
            userName = "Artist",
            xRestrict = 1,
            width = 100,
            height = 100,
            pageCount = 4,
            textCount = 0,
            tags = listOf("R-18"),
            seriesTitle = null,
        )
        val blurred = buildDirectWorkPreview(illust, ContentFilter(r18 = ContentFilterPolicy.BLUR))
        assertEquals(DirectPreviewStatus.FOUND, blurred.status)
        assertEquals("Night Sky", blurred.title)
        assertEquals("Artist · P·4", blurred.subtitle)
        assertTrue(blurred.blurCover)
        assertEquals(false, blurred.hiddenByFilter)

        val hidden = buildDirectWorkPreview(illust, ContentFilter(r18 = ContentFilterPolicy.FILTER))
        assertEquals(DirectPreviewStatus.FOUND, hidden.status)
        assertTrue(hidden.hiddenByFilter)
        assertEquals("", hidden.title)
        assertEquals("", hidden.coverUrl)

        val missing = buildDirectWorkPreview(null, ContentFilter())
        assertEquals(DirectPreviewStatus.NOT_FOUND, missing.status)

        val author = buildDirectAuthorPreview(
            moe.huiguang.pixiv.data.model.UserSearchItem(
                userId = "7",
                userName = "Artist",
                avatarUrl = "https://i.pximg.net/a.jpg",
                comment = "Hello\nWorld",
            ),
        )
        assertEquals(DirectPreviewStatus.FOUND, author.status)
        assertTrue(author.isAvatar)
        assertEquals("Hello World", author.subtitle)
        assertEquals(DirectPreviewStatus.NOT_FOUND, buildDirectAuthorPreview(null).status)

        val local = buildLocalSuggestions(
            draftInput = "42",
            committedTokens = emptyList(),
            history = emptyList(),
            favoriteTags = emptyList(),
            trendingTags = emptyList(),
            contentFilter = ContentFilter(),
        )
        val attached = applyDirectPreviews(
            local,
            mapOf(
                (SearchIntent.Kind.ILLUST to "42") to blurred,
                (SearchIntent.Kind.AUTHOR to "42") to author,
                (SearchIntent.Kind.NOVEL to "42") to missing,
            ),
        )
        assertEquals("Night Sky", attached[0].directPreview?.title)
        assertEquals("Artist", attached[1].directPreview?.title)
        assertEquals(DirectPreviewStatus.NOT_FOUND, attached[2].directPreview?.status)
    }
}
