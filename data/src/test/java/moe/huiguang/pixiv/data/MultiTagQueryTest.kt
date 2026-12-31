package moe.huiguang.pixiv.data

import moe.huiguang.pixiv.data.search.AutocompleteTarget
import moe.huiguang.pixiv.data.search.MultiTagQuery
import moe.huiguang.pixiv.data.search.SearchTagToken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiTagQueryTest {

    @Test
    fun `splitting a work tag produces ordered alternatives without changing literal search`() {
        val literal = "海/夜(背景)"
        assertFalse(MultiTagQuery.isCompoundTagQuery(literal))
        assertEquals(listOf(SearchTagToken(literal)), MultiTagQuery.parseTokens(literal))
        val query = requireNotNull(MultiTagQuery.fromSlashSeparatedTag(literal))
        assertTrue(MultiTagQuery.isCompoundTagQuery(query))
        assertEquals(
            listOf(SearchTagToken("海", anyOf = true), SearchTagToken("夜(背景)", anyOf = true)),
            MultiTagQuery.parseTokens(query),
        )
        assertEquals("海 OR 夜(背景)", MultiTagQuery.toPixivQuery(query))
        assertEquals("风景 (海 OR 夜(背景))", MultiTagQuery.toPixivQuery("风景 $query"))
        assertTrue(MultiTagQuery.matchesExactTags(listOf("海"), query))
        assertTrue(MultiTagQuery.matchesExactTags(listOf("夜(背景)"), query))
        assertTrue(MultiTagQuery.matchesExactTags(listOf("海", "夜(背景)"), query))
        assertFalse(MultiTagQuery.matchesExactTags(listOf("山"), query))
    }

    @Test
    fun `slash action ignores empty and repeated parts and keeps spaces inside a tag together`() {
        assertEquals(
            "~#Blue_sky ~#星 ~#海",
            MultiTagQuery.fromSlashSeparatedTag(" / #Blue sky　// 星 /blue_SKY/海/星/ "),
        )
        assertNull(MultiTagQuery.fromSlashSeparatedTag("Blue sky"))
        assertNull(MultiTagQuery.fromSlashSeparatedTag(" /  // "))
        assertNull(MultiTagQuery.fromSlashSeparatedTag(" /海/ "))
        assertNull(MultiTagQuery.fromSlashSeparatedTag("Sky/#sky"))
    }

    @Test
    fun `parentheses in tag names survive editing grouping and explicit milestone tags`() {
        assertFalse(MultiTagQuery.isCompoundTagQuery("角色(作品)"))
        val raw = "角色(作品) -夜(背景) ~#朝(时段) ~#夕(时段)"
        val wire = "角色(作品) -夜(背景) (朝(时段) OR 夕(时段))"
        assertEquals(wire, MultiTagQuery.toPixivQuery(raw))
        assertEquals(raw, MultiTagQuery.formatTokens(MultiTagQuery.parseTokens(wire)))
        assertEquals(
            "100users入り (朝(时段) OR 夕(时段))",
            MultiTagQuery.toPixivQuery("100users入り ~#朝(时段) ~#夕(时段)"),
        )
    }

    @Test
    fun `any terms stay ordered in the editor but form one OR group on the wire`() {
        val raw = "海 ~#朝 -夜 ~#夕"
        assertEquals(raw, MultiTagQuery.formatTokens(MultiTagQuery.parseTokens(raw)))
        assertEquals("海 -夜 (朝 OR 夕)", MultiTagQuery.toPixivQuery(raw))
        assertEquals("海 朝", MultiTagQuery.toPixivQuery("海 ~#朝"))
        assertEquals("朝 OR 夕", MultiTagQuery.toPixivQuery("~#朝 ~#夕"))
        assertEquals("海 ~#朝 ~#夕", MultiTagQuery.formatTokens(MultiTagQuery.parseTokens("海 (朝 OR 夕)")))
        assertEquals("海 100users入り (朝 OR 夕)", MultiTagQuery.toPixivQuery(
            "海 ~#朝 ~#夕 100users入り",
        ))
    }

    @Test
    fun `isCompoundTagQuery distinguishes single tag from multi-tag and exclusions`() {
        assertFalse(MultiTagQuery.isCompoundTagQuery("東方Project"))
        assertFalse(MultiTagQuery.isCompoundTagQuery("  風景  "))
        assertFalse(MultiTagQuery.isCompoundTagQuery(""))

        assertTrue(MultiTagQuery.isCompoundTagQuery("東方Project 博麗霊夢"))
        assertTrue(MultiTagQuery.isCompoundTagQuery("初音ミク -R-18"))
        assertTrue(MultiTagQuery.isCompoundTagQuery("-AI"))
        assertTrue(MultiTagQuery.isCompoundTagQuery("(東方Project OR 東方) 霊夢"))
    }

    @Test
    fun `parseTokens normalizes hash prefixes exclusions and deduplicates`() {
        val tokens = MultiTagQuery.parseTokens("#東方Project  #博麗霊夢  -AI  東方Project  -r-18")
        assertEquals(
            listOf(
                SearchTagToken("東方Project", excluded = false),
                SearchTagToken("博麗霊夢", excluded = false),
                SearchTagToken("AI", excluded = true),
                SearchTagToken("r-18", excluded = true),
            ),
            tokens,
        )
        assertEquals("東方Project 博麗霊夢 -AI -r-18", MultiTagQuery.formatTokens(tokens))
    }

    @Test
    fun `append toggle and remove manipulate tag tokens cleanly`() {
        val appended = MultiTagQuery.appendTag("東方Project", "博麗霊夢")
        assertEquals("東方Project 博麗霊夢", appended)

        val excluded = MultiTagQuery.toggleExclusion(appended, "博麗霊夢")
        assertEquals("東方Project -博麗霊夢", excluded)

        val restored = MultiTagQuery.toggleExclusion(excluded, "博麗霊夢")
        assertEquals("東方Project 博麗霊夢", restored)

        val removed = MultiTagQuery.removeToken(restored, "東方Project")
        assertEquals("博麗霊夢", removed)
    }

    @Test
    fun `extractAutocompleteTarget reads trailing word and skips trailing space PID and URL`() {
        assertNull(MultiTagQuery.extractAutocompleteTarget(""))
        assertNull(MultiTagQuery.extractAutocompleteTarget("東方Project "))
        assertNull(MultiTagQuery.extractAutocompleteTarget("12345678"))
        assertNull(MultiTagQuery.extractAutocompleteTarget("https://www.pixiv.net/artworks/123"))

        assertEquals(
            AutocompleteTarget(token = "博麗", prefixExcluded = false),
            MultiTagQuery.extractAutocompleteTarget("東方Project 博麗"),
        )
        assertEquals(
            AutocompleteTarget(token = "R-18", prefixExcluded = true),
            MultiTagQuery.extractAutocompleteTarget("東方Project -R-18"),
        )
        assertEquals(
            AutocompleteTarget(token = "風景", prefixExcluded = false),
            MultiTagQuery.extractAutocompleteTarget("#風景"),
        )
    }

    @Test
    fun `replaceTrailingToken keeps earlier tags and exclusion prefix`() {
        assertEquals(
            "初音ミク ",
            MultiTagQuery.replaceTrailingToken("miku", "初音ミク"),
        )
        assertEquals(
            "東方Project 博麗霊夢 ",
            MultiTagQuery.replaceTrailingToken("東方Project 博", "博麗霊夢"),
        )
        assertEquals(
            "東方Project -R-18 ",
            MultiTagQuery.replaceTrailingToken("東方Project -R", "R-18"),
        )
        assertEquals(
            "東方Project 霧雨魔理沙 ",
            MultiTagQuery.replaceTrailingToken("東方Project ", "霧雨魔理沙"),
        )
    }

    @Test
    fun `combineQuery and splitDraftOnSpace handle tokenized bubble edits cleanly`() {
        val tokens = listOf(
            SearchTagToken("東方Project"),
            SearchTagToken("R-18", excluded = true),
        )
        assertEquals("東方Project -R-18 博麗霊夢", MultiTagQuery.combineQuery(tokens, "博麗霊夢"))
        assertEquals("東方Project -R-18", MultiTagQuery.combineQuery(tokens, " "))

        val split = MultiTagQuery.splitDraftOnSpace("初音ミク 水")
        assertEquals(listOf(SearchTagToken("初音ミク")), split?.first)
        assertEquals("水", split?.second)

        val splitEmptyTail = MultiTagQuery.splitDraftOnSpace("-AI ")
        assertEquals(listOf(SearchTagToken("AI", excluded = true)), splitEmptyTail?.first)
        assertEquals("", splitEmptyTail?.second)

        assertNull(MultiTagQuery.splitDraftOnSpace("初音ミク"))
    }

    @Test
    fun `appendBookmarkMilestoneClause covers presets, higher tiers, OR precedence, and length guards`() {
        assertNull(MultiTagQuery.appendBookmarkMilestoneClause("", 500))
        assertNull(MultiTagQuery.appendBookmarkMilestoneClause("女の子", 0))
        assertNull(MultiTagQuery.appendBookmarkMilestoneClause("女の子 1000users入り", 500))

        assertEquals("女の子 users入り", MultiTagQuery.appendBookmarkMilestoneClause("女の子", 100))
        assertEquals("女の子 users入り", MultiTagQuery.appendBookmarkMilestoneClause("女の子", 250))
        assertEquals(
            "女の子 (500users入り OR 1000users入り OR 5000users入り OR 10000users入り OR 30000users入り OR 50000users入り OR 100000users入り)",
            MultiTagQuery.appendBookmarkMilestoneClause("女の子", 500),
        )
        assertEquals(
            "東方Project 博麗霊夢 (1000users入り OR 5000users入り OR 10000users入り OR 30000users入り OR 50000users入り OR 100000users入り)",
            MultiTagQuery.appendBookmarkMilestoneClause("東方Project 博麗霊夢", 1000),
        )
        assertEquals(
            "女の子 (5000users入り OR 10000users入り OR 30000users入り OR 50000users入り OR 100000users入り)",
            MultiTagQuery.appendBookmarkMilestoneClause("女の子", 7500),
        )
        assertEquals(
            "女の子 (10000users入り OR 30000users入り OR 50000users入り OR 100000users入り)",
            MultiTagQuery.appendBookmarkMilestoneClause("女の子", 10000),
        )
        assertEquals(
            "(朝 OR 夕) (500users入り OR 1000users入り OR 5000users入り OR 10000users入り OR 30000users入り OR 50000users入り OR 100000users入り)",
            MultiTagQuery.appendBookmarkMilestoneClause("~#朝 ~#夕", 500),
        )
        assertEquals(
            "海 -夜 (朝 OR 夕) (500users入り OR 1000users入り OR 5000users入り OR 10000users入り OR 30000users入り OR 50000users入り OR 100000users入り)",
            MultiTagQuery.appendBookmarkMilestoneClause("海 ~#朝 ~#夕 -夜", 500),
        )
        assertEquals(
            "(朝(时段) OR 夕(时段)) (1000users入り OR 5000users入り OR 10000users入り OR 30000users入り OR 50000users入り OR 100000users入り)",
            MultiTagQuery.appendBookmarkMilestoneClause("~#朝(时段) ~#夕(时段)", 1000),
        )
        assertNull(MultiTagQuery.appendBookmarkMilestoneClause("a".repeat(240), 500))
    }

    @Test
    fun `matchesExactTags and inferMilestoneBookmarkFloor evaluate tag semantics accurately`() {
        val tags = listOf("白髪", "女の子1000users入り", "オリジナル")
        assertTrue(MultiTagQuery.matchesExactTags(tags, "白髪"))
        assertFalse(MultiTagQuery.matchesExactTags(tags, "女の子"))
        assertTrue(MultiTagQuery.matchesExactTags(tags, "白髪 ~#猫耳 ~#オリジナル"))
        assertFalse(MultiTagQuery.matchesExactTags(tags, "白髪 -オリジナル"))
        assertFalse(MultiTagQuery.matchesExactTags(tags, "白髪 ~#猫耳 ~#犬耳"))

        assertEquals(1000, MultiTagQuery.inferMilestoneBookmarkFloor(tags))
        assertEquals(50000, MultiTagQuery.inferMilestoneBookmarkFloor(listOf("500users入り", "東方50000users入り")))
        assertEquals(-1, MultiTagQuery.inferMilestoneBookmarkFloor(listOf("女の子", "users入り")))
    }
}
