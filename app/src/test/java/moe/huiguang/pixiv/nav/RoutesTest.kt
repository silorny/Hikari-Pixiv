package moe.huiguang.pixiv.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteCodecTest {

    @Test
    fun `every route survives a round trip`() {
        val routes = listOf(
            Route.Home, Route.Search, Route.Profile, Route.Login,
            Route.AccountManagement, Route.AccountInfo, Route.Settings,
            Route.LanguageSettings, Route.TranslationSettings, Route.TranslationContentScopes, Route.TranslationProfiles, Route.TranslationEditor(),
            Route.TranslationEditor("legacy"), Route.AutomationSettings,
            Route.InteractionSettings, Route.ExternalLinksSettings,
            Route.NotificationSettings,
            Route.HomeWidgetsSettings,
            Route.ContentFilter, Route.QualitySettings, Route.ShareFormat,
            Route.History, Route.WatchedSeries, Route.Bookmarks, Route.TagBookmarks(0), Route.TagBookmarks(1),
            Route.About, Route.AboutDoc("licenses"),
            Route.AboutDoc("license:coui-notice"),
            Route.DeveloperOptions, Route.DevMockPage("home"),
            Route.Detail("illust", "150930584"),
            Route.Detail("novel", "29404946"),
            Route.Comments("illust", "42"),
            Route.Comments("manga", "42"),
            Route.Comments("novel", "42"),
            Route.Comments("illust", "42", replyId = "97"),
            Route.Comments("novel", "42", compose = true),
            Route.Comments("illust", "42", authorId = "3215185"),
            Route.Comments("manga", "42", replyId = "97", authorId = "3215185"),
            Route.Comments("novel", "42", compose = true, authorId = "3215185"),
            Route.Author("3215185"),
            Route.Author("3215185", fromComments = true),
            Route.Series("illust", "900", "776"),
            Route.Reader("29404946"),
            Route.NovelImageViewer("29404946", 0),
            Route.NovelImageViewer("29404946", 2),
            Route.Viewer("150930584", 3),
            Route.Viewer("150930584", 1, immersive = false, kind = "manga"),
            Route.Viewer("150930584", 0, immersive = true, kind = "illust"),
            Route.Viewer("150930584", 2, immersive = true, kind = "manga"),
            Route.MediaPreview("https://i.pximg.net/user-profile/img/avatar.jpg", "user_avatar_1001"),
            Route.UserBookmarks("92806916"),
            Route.FanboxHome,
            Route.FanboxSettings,
            Route.FanboxCreator("artist_01"),
            Route.FanboxPlanDetail("artist_01", "12345"),
            Route.FanboxPost("12986267"),
            Route.FanboxComments("12986267"),
            Route.FanboxComments("12986267", "artist_01"),
            Route.FanboxImageViewer("fanbox_12986267", 2),
        )
        routes.forEach { route ->
            assertEquals(route, RouteCodec.decode(RouteCodec.encode(route)))
        }
    }

    @Test
    fun `query with separators survives a round trip`() {
        val route = Route.SearchResults("初音 ミク|a&b", "keyword")
        assertEquals(route, RouteCodec.decode(RouteCodec.encode(route)))
    }

    @Test
    fun `garbage decodes to null`() {
        assertNull(RouteCodec.decode("nope"))
        assertNull(RouteCodec.decode(""))
        assertNull(RouteCodec.decode("detail|illust"))
        assertNull(RouteCodec.decode("detail|illust|777/../../etc"))
        assertNull(RouteCodec.decode("comments|author|42"))
        assertNull(RouteCodec.decode("comments|novel|"))
        assertNull(RouteCodec.decode("comments|manga|42%2F3"))
        assertNull(RouteCodec.decode("comments|illust|42|extra"))
        assertNull(RouteCodec.decode("comments|illust|42|reply|0"))
        assertNull(RouteCodec.decode("comments|illust|42|reply|bad"))
        assertNull(RouteCodec.decode("comments|illust|42|reply|12|extra"))
        assertNull(RouteCodec.decode("comments|illust|42|author|bad"))
        assertNull(RouteCodec.decode("comments|illust|42|author|12|extra"))
        assertNull(RouteCodec.decode("detail|illust|42|write"))
        assertNull(RouteCodec.decode("author|12|34"))
        assertNull(RouteCodec.decode("author|bad|comments"))
        assertNull(RouteCodec.decode("author|12|comments|extra"))
        assertNull(RouteCodec.decode("aboutdoc|../secret"))
        assertNull(RouteCodec.decode("viewer|150930584|-1"))
        assertNull(RouteCodec.decode("novelviewer|12|-1"))
        assertNull(RouteCodec.decode("novelviewer|abc|0"))
        assertNull(RouteCodec.decode("novelviewer|12"))
        assertNull(RouteCodec.decode("viewer|150930584|0|immersive|novel"))
        assertNull(RouteCodec.decode("viewer|150930584|0|novel"))
        assertNull(RouteCodec.decode("viewer|150930584|0|other|illust"))
        assertNull(RouteCodec.decode("viewer|150930584|0|immersive"))
        assertNull(RouteCodec.decode("mediapreview|onlyone"))
        assertNull(RouteCodec.decode("mediapreview|ftp://example.com/a.jpg|tag"))
        assertNull(RouteCodec.decode("mediapreview|https://example.com/a.jpg|bad/tag"))
        assertNull(RouteCodec.decode("userbookmarks|../secret"))
        assertNull(RouteCodec.decode("userbookmarks|1|2"))
        assertNull(RouteCodec.decode("tagbookmarks|2"))
        assertNull(RouteCodec.decode("tagbookmarks|1|2"))
        assertNull(RouteCodec.decode("fanboxviewer|bad/id|0"))
        assertNull(RouteCodec.decode("fanboxviewer|fanbox_123|-1"))
        assertNull(RouteCodec.decode("fanboxviewer|fanbox_123"))
        assertNull(RouteCodec.decode("fanboxcomments|abc"))
        assertNull(RouteCodec.decode("fanboxcomments|123|bad!id"))
    }
}

class RouteTest {

    @Test
    fun `only the three tabs are tab routes`() {
        assertEquals(listOf(Route.Home, Route.Search, Route.Profile), Route.tabs)
        Route.tabs.forEach { assertTrue(Route.isTab(it)); assertFalse(Route.isPage(it)) }
    }

    @Test
    fun `secondary routes are pages`() {
        val pages = listOf(
            Route.Login, Route.AccountManagement, Route.AccountInfo, Route.Settings, Route.LanguageSettings, Route.TranslationSettings, Route.AutomationSettings,
            Route.InteractionSettings, Route.ExternalLinksSettings,
            Route.NotificationSettings,
            Route.HomeWidgetsSettings,
            Route.ContentFilter, Route.QualitySettings, Route.ShareFormat,
            Route.History, Route.Bookmarks, Route.TagBookmarks(0), Route.About, Route.AboutDoc("ack"),
            Route.DeveloperOptions, Route.DevMockPage("author"),
            Route.Detail("illust", "1"), Route.Author("2"), Route.Series("illust", "3", "4"),
            Route.Reader("5"), Route.NovelImageViewer("5", 1), Route.Viewer("6", 0), Route.MediaPreview("https://example.com/a.jpg", "avatar"),
            Route.SearchResults("q", "tag"),
            Route.UserBookmarks("7"),
        )
        pages.forEach { assertTrue(Route.isPage(it)); assertFalse(Route.isTab(it)) }
    }
}
