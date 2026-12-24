package moe.huiguang.pixiv.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DetailPreviewTest {
    private val preview = PendingCover<String>()
    private val artwork = Route.Detail("illust", "42")
    private val novel = Route.Detail("novel", "42")

    @Test
    fun `an illustration or manga cover is consumed once by the matching detail`() {
        preview.offer("42", false, "thumbnail", masked = false, now = 100)
        assertEquals("thumbnail", preview.take(Route.Detail("manga", "42"), 160))
        assertNull(preview.take(artwork, 180))
    }

    @Test
    fun `novel and artwork with the same numeric ID cannot share a preview`() {
        preview.offer("42", false, "art", masked = false, now = 100)
        assertNull(preview.take(novel, 150))
        preview.offer("42", true, "book", masked = false, now = 200)
        assertNull(preview.take(artwork, 240))
        preview.offer("42", true, "book", masked = false, now = 300)
        assertEquals("book", preview.take(novel, 360))
    }

    @Test
    fun `hidden or not yet loaded cards discard a previous pending image`() {
        preview.offer("42", false, "last", masked = false, now = 100)
        preview.offer("42", false, "sensitive", masked = true, now = 120)
        assertNull(preview.take(artwork, 150))
        preview.offer("42", false, "last", masked = false, now = 200)
        preview.offer("42", false, null, masked = false, now = 220)
        assertNull(preview.take(artwork, 260))
    }

    @Test
    fun `an unrelated launch or expired handoff never reappears on a later detail`() {
        for (other in listOf(Route.Detail("illust", "7"), Route.Viewer("42", 2))) {
            preview.offer("42", false, "art", masked = false, now = 100)
            assertNull(preview.take(other, 110))
            assertNull(preview.take(artwork, 120))
        }
        preview.offer("42", false, "art", masked = false, now = 200)
        assertNull(preview.take(artwork, 5000))
    }

    @Test
    fun `matching page-zero viewer consumes artwork preview once`() {
        preview.offer("42", false, "art", masked = false, now = 100)
        assertEquals("art", preview.take(Route.Viewer("42", 0, immersive = true), 150))
        assertNull(preview.take(artwork, 180))
    }

    @Test
    fun `novel embedded illustration preview matches exact novelId and page`() {
        preview.offer("42", novel = true, key = "img2", masked = false, now = 100, page = 2)
        assertNull(preview.take(Route.NovelImageViewer("42", 0), 120))

        preview.offer("42", novel = true, key = "img2", masked = false, now = 200, page = 2)
        assertNull(preview.take(Route.Viewer("42", 2), 220))

        preview.offer("42", novel = true, key = "img2", masked = false, now = 300, page = 2)
        assertNull(preview.take(Route.Detail("novel", "42"), 320))

        preview.offer("42", novel = true, key = "img2", masked = false, now = 400, page = 2)
        assertEquals("img2", preview.take(Route.NovelImageViewer("42", 2), 450))
        assertNull(preview.take(Route.NovelImageViewer("42", 2), 460))
    }

    @Test
    fun `clearing account caches cancels an in flight preview`() {
        preview.offer("42", false, "old account", masked = false, now = 100)
        preview.clear()
        assertNull(preview.take(artwork, 160))
    }
}
