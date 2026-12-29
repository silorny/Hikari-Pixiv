package moe.huiguang.pixiv.data

import moe.huiguang.pixiv.data.search.SearchIntent
import moe.huiguang.pixiv.data.search.SearchIntentParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchIntentTest {

    private fun direct(raw: String): SearchIntent.Direct {
        val intent = SearchIntentParser.parse(raw)
        assertTrue("expected Direct for $raw, got $intent", intent is SearchIntent.Direct)
        return intent as SearchIntent.Direct
    }

    @Test
    fun `bare digits probe every kind`() {
        val intent = direct("150930584")
        assertEquals(SearchIntent.Kind.AUTO, intent.kind)
        assertEquals("150930584", intent.id)
    }

    @Test
    fun `artwork link`() {
        assertEquals("150930584", direct("https://www.pixiv.net/artworks/150930584").id)
    }

    @Test
    fun `artwork link with query keeps the id`() {
        assertEquals("150930584", direct("https://www.pixiv.net/artworks/150930584?from=home").id)
    }

    @Test
    fun `legacy member_illust link`() {
        assertEquals(
            "150930584",
            direct("https://www.pixiv.net/member_illust.php?mode=medium&illust_id=150930584").id,
        )
    }

    @Test
    fun `novel link is a novel, not an artwork`() {
        val intent = direct("https://www.pixiv.net/novel/show.php?id=29404946")
        assertEquals(SearchIntent.Kind.NOVEL, intent.kind)
        assertEquals("29404946", intent.id)
    }

    @Test
    fun `short novel link`() {
        assertEquals(SearchIntent.Kind.NOVEL, direct("https://www.pixiv.net/novel/29404946").kind)
    }

    @Test
    fun `user link is an author`() {
        assertEquals(SearchIntent.Kind.AUTHOR, direct("https://www.pixiv.net/users/3215185").kind)
    }

    @Test
    fun `short user link is an author`() {
        assertEquals(SearchIntent.Kind.AUTHOR, direct("https://www.pixiv.net/u/3215185").kind)
    }

    @Test
    fun `member link is an author`() {
        assertEquals(SearchIntent.Kind.AUTHOR, direct("https://www.pixiv.net/member.php?id=3215185").kind)
    }

    @Test
    fun `plain text is a search`() {
        val intent = SearchIntentParser.parse("初音ミク")
        assertTrue(intent is SearchIntent.Text)
        assertEquals("初音ミク", (intent as SearchIntent.Text).query)
    }

    @Test
    fun `blank input is ignored`() {
        assertNull(SearchIntentParser.parse("   "))
        assertNull(SearchIntentParser.parse(null))
    }

    @Test
    fun `unrelated url stays text`() {
        assertTrue(SearchIntentParser.parse("https://example.com/foo") is SearchIntent.Text)
    }

    @Test
    fun `tag url resolves to tag search`() {
        val intent = SearchIntentParser.parse("https://www.pixiv.net/tags/%E5%88%9D%E9%9F%B3%E3%83%9F%E3%82%AF/artworks")
        assertTrue(intent is SearchIntent.Tag)
        assertEquals("初音ミク", (intent as SearchIntent.Tag).tag)
    }

    @Test
    fun `language-prefixed novel and series links resolve directly`() {
        val novel = SearchIntentParser.parse("https://www.pixiv.net/n/29404946")
        assertEquals(SearchIntent.Direct(SearchIntent.Kind.NOVEL, "29404946"), novel)

        val novelSeries = SearchIntentParser.parse("https://www.pixiv.net/en/novel/series/991122")
        assertEquals(SearchIntent.Series("novel", "991122"), novelSeries)

        val illustSeries = SearchIntentParser.parse("https://www.pixiv.net/user/3215185/series/445566")
        assertEquals(SearchIntent.Series("illust", "445566"), illustSeries)
    }

    @Test
    fun `pixivision and explicit pid shorthand resolve directly`() {
        val article = SearchIntentParser.parse("https://www.pixivision.net/zh/a/9876")
        assertEquals(SearchIntent.Pixivision("9876"), article)

        val pid = SearchIntentParser.parse("PID: 150930584")
        assertEquals(SearchIntent.Direct(SearchIntent.Kind.AUTO, "150930584"), pid)
    }

    @Test
    fun `pixiv custom scheme resolves work and tag`() {
        val art = SearchIntentParser.parse("pixiv://illusts/150930584")
        assertEquals(SearchIntent.Direct(SearchIntent.Kind.AUTO, "150930584"), art)

        val tag = SearchIntentParser.parse("pixiv://tags/%E9%A2%A8%E6%99%AF")
        assertEquals(SearchIntent.Tag("風景"), tag)
    }

    @Test
    fun `fanbox creator and post urls resolve directly`() {
        assertEquals(
            SearchIntent.FanboxCreator("artist_01"),
            SearchIntentParser.parse("https://artist_01.fanbox.cc/"),
        )
        assertEquals(
            SearchIntent.FanboxCreator("artist"),
            SearchIntentParser.parse("https://www.fanbox.cc/@artist"),
        )
        assertEquals(
            SearchIntent.FanboxPost("12986267", "reoenl"),
            SearchIntentParser.parse("Check https://reoenl.fanbox.cc/posts/12986267!"),
        )
        assertTrue(SearchIntentParser.parse("https://www.fanbox.cc/") is SearchIntent.Text)
    }

    @Test
    fun `explicit uid shorthands resolve to author`() {
        assertEquals(SearchIntent.Direct(SearchIntent.Kind.AUTHOR, "3215185"), SearchIntentParser.parse("uid:3215185"))
        assertEquals(SearchIntent.Direct(SearchIntent.Kind.AUTHOR, "3215185"), SearchIntentParser.parse("UID 3215185"))
        assertEquals(SearchIntent.Direct(SearchIntent.Kind.AUTHOR, "3215185"), SearchIntentParser.parse("user_id=3215185"))
        assertEquals(SearchIntent.Direct(SearchIntent.Kind.AUTHOR, "3215185"), SearchIntentParser.parse("作者:3215185"))
        assertEquals(SearchIntent.Direct(SearchIntent.Kind.AUTHOR, "3215185"), SearchIntentParser.parse("author/3215185"))
    }
}
