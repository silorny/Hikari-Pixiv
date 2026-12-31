/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.widget

import moe.huiguang.pixiv.data.store.ContentFilterPolicy
import moe.huiguang.pixiv.data.store.InMemoryKeyValueStore
import moe.huiguang.pixiv.nav.Route
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetLogicTest {

    private fun item(
        id: String,
        kind: String = "illust",
        xRestrict: Int = 0,
        aiType: Int = 0,
        tags: List<String> = emptyList(),
        fullUrl: String = "https://i.pximg.net/$id.jpg",
    ) = WidgetArtworkItem(
        id = id,
        kind = kind,
        title = "Title $id",
        userName = "Artist $id",
        thumbUrl = fullUrl,
        fullUrl = fullUrl,
        xRestrict = xRestrict,
        aiType = aiType,
        tags = tags,
    )

    @Test
    fun `safe by default excludes R18 and R18G even when app policy is SHOW`() {
        val raw = listOf(
            item("1", xRestrict = 0),
            item("2", xRestrict = 1),
            item("3", xRestrict = 2),
        )
        val filtered = WidgetContentFilter.filterCandidates(
            items = raw,
            allowR18OnWidget = false,
            r18Policy = ContentFilterPolicy.SHOW,
            r18gPolicy = ContentFilterPolicy.SHOW,
            aiPolicy = ContentFilterPolicy.SHOW,
            blockedTags = emptySet(),
        )
        assertEquals(listOf("1"), filtered.map { it.id })
    }

    @Test
    fun `manual unlock respects app R18 and R18G policies`() {
        val raw = listOf(
            item("safe", xRestrict = 0),
            item("r18", xRestrict = 1),
            item("r18g", xRestrict = 2),
        )
        val filtered = WidgetContentFilter.filterCandidates(
            items = raw,
            allowR18OnWidget = true,
            r18Policy = ContentFilterPolicy.SHOW,
            r18gPolicy = ContentFilterPolicy.FILTER,
            aiPolicy = ContentFilterPolicy.SHOW,
            blockedTags = emptySet(),
        )
        assertEquals(listOf("safe", "r18"), filtered.map { it.id })
    }

    @Test
    fun `AI filter, blocked tags, and empty URLs are enforced`() {
        val raw = listOf(
            item("ok", tags = listOf("landscape")),
            item("ai", aiType = 2),
            item("blocked", tags = listOf("Guro")),
            item("blank_url", fullUrl = ""),
        )
        val filtered = WidgetContentFilter.filterCandidates(
            items = raw,
            allowR18OnWidget = false,
            r18Policy = ContentFilterPolicy.SHOW,
            r18gPolicy = ContentFilterPolicy.SHOW,
            aiPolicy = ContentFilterPolicy.BLUR,
            blockedTags = setOf("guro"),
        )
        assertEquals(listOf("ok"), filtered.map { it.id })
    }

    @Test
    fun `resolveArtworkRoute follows immersive viewing toggle`() {
        val illust = item("100", kind = "illust")
        val manga = item("200", kind = "manga")
        val novel = item("300", kind = "novel")

        assertEquals(
            Route.Viewer("100", page = 0, immersive = true, kind = "illust"),
            WidgetContentFilter.resolveArtworkRoute(illust, immersiveViewing = true),
        )
        assertEquals(
            Route.Detail("illust", "100"),
            WidgetContentFilter.resolveArtworkRoute(illust, immersiveViewing = false),
        )
        assertEquals(
            Route.Viewer("200", page = 0, immersive = true, kind = "manga"),
            WidgetContentFilter.resolveArtworkRoute(manga, immersiveViewing = true),
        )
        assertEquals(
            Route.Detail("novel", "300"),
            WidgetContentFilter.resolveArtworkRoute(novel, immersiveViewing = true),
        )
    }

    @Test
    fun `pool snapshot advance and window wrap around cleanly`() {
        val snap = WidgetPoolSnapshot(
            ownerId = "guest",
            sourceKey = WidgetSource.DAILY_RANKING.key,
            items = listOf(item("1"), item("2"), item("3")),
            cursor = 1,
        )
        assertEquals("2", snap.currentItem()?.id)
        assertEquals(listOf("2", "3", "1"), snap.windowItems(4).map { it.id })
        assertEquals("3", snap.advance().currentItem()?.id)
        assertEquals("1", snap.advance(2).currentItem()?.id)
    }

    @Test
    fun `store isolates snapshots by owner and clears account scoped data`() {
        val store = WidgetStore(InMemoryKeyValueStore())
        val prefs = WidgetGlobalPrefs(
            refreshInterval = WidgetRefreshInterval.HOUR_3,
            wifiOnly = false,
            defaultPureFrame = true,
            allowR18 = true,
        )
        store.saveGlobalPrefs(prefs)
        assertEquals(prefs, store.globalPrefs())

        store.saveInstanceConfig(
            WidgetInstanceConfig(
                appWidgetId = 10,
                source = WidgetSource.CUSTOM_TAG,
                customTag = "風景",
                pureFrame = true,
                cropMode = WidgetCropMode.TOP,
            ),
        )
        assertEquals(WidgetSource.CUSTOM_TAG, store.instanceConfig(10).source)
        assertEquals("風景", store.instanceConfig(10).customTag)
        assertEquals(WidgetCropMode.TOP, store.instanceConfig(10).cropMode)

        store.saveSnapshot(
            10,
            WidgetPoolSnapshot(
                ownerId = "userA",
                sourceKey = WidgetSource.DAILY_RANKING.key,
                items = listOf(item("a1")),
            ),
        )
        store.saveSnapshot(
            11,
            WidgetPoolSnapshot(
                ownerId = "guest",
                sourceKey = WidgetSource.DAILY_RANKING.key,
                items = listOf(item("g1")),
            ),
        )
        assertNotNull(store.loadSnapshot(10, "userA"))
        assertNull(store.loadSnapshot(10, "userB"))
        assertNull(store.loadSnapshot(10, null))

        store.clearAccountScopedSnapshots()
        assertNull(store.loadSnapshot(10, "userA"))
        assertNotNull(store.loadSnapshot(11, null))

        store.pruneRemovedInstances(setOf(11))
        assertTrue(store.allConfiguredIds().isEmpty())
    }

    @Test
    fun `smart crop planner protects portrait heads without saliency`() {
        val window = WidgetCropPlanner.computeCropWindow(
            srcW = 1000,
            srcH = 1600,
            targetW = 640,
            targetH = 640,
            mode = WidgetCropMode.SMART_HEAD_SAFE,
            rowSaliency = null,
        )
        val maxTop = 1600 - window.height
        assertEquals(0, window.left)
        assertEquals(1000, window.width)
        assertTrue("Expected upper head-safe crop, got top=${window.top} maxTop=$maxTop", window.top < maxTop / 3)
    }

    @Test
    fun `smart crop planner keeps upper subject and shifts past empty top sky`() {
        val upperPortrait = FloatArray(48) { idx -> if (idx in 4..18) 1.0f else 0.1f }
        val portraitWindow = WidgetCropPlanner.computeCropWindow(
            srcW = 1000,
            srcH = 1800,
            targetW = 640,
            targetH = 640,
            mode = WidgetCropMode.SMART_HEAD_SAFE,
            rowSaliency = upperPortrait,
        )
        assertTrue("Portrait head band must stay visible, got top=${portraitWindow.top}", portraitWindow.top <= 180)

        val emptySkyScene = FloatArray(48) { idx -> if (idx < 22) 0.01f else 1.0f }
        val sceneWindow = WidgetCropPlanner.computeCropWindow(
            srcW = 1000,
            srcH = 1800,
            targetW = 640,
            targetH = 640,
            mode = WidgetCropMode.SMART_HEAD_SAFE,
            rowSaliency = emptySkyScene,
        )
        assertTrue("Empty top sky should shift crop downward, got top=${sceneWindow.top}", sceneWindow.top > portraitWindow.top + 300)
    }

    @Test
    fun `top center and horizontal crop modes compute expected bounds`() {
        val topWin = WidgetCropPlanner.computeCropWindow(1000, 1600, 640, 640, WidgetCropMode.TOP)
        val centerWin = WidgetCropPlanner.computeCropWindow(1000, 1600, 640, 640, WidgetCropMode.CENTER)
        val landscapeWin = WidgetCropPlanner.computeCropWindow(1600, 1000, 640, 640, WidgetCropMode.SMART_HEAD_SAFE)

        assertTrue(topWin.top < centerWin.top)
        assertEquals(300, centerWin.top)
        assertEquals(0, landscapeWin.top)
        assertEquals(300, landscapeWin.left)
    }

    @Test
    fun `widget blur smooths hard edges and computes adaptive scrim and wide frame width`() {
        val w = 16
        val h = 16
        val pixels = IntArray(w * h) { idx ->
            val x = idx % w
            if (x < w / 2) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }
        WidgetBlur.blurArgb(pixels, w, h, radius = 3, passes = 3)
        val centerLeft = pixels[(h / 2) * w + (w / 2 - 1)]
        val centerAlpha = (centerLeft ushr 24) and 0xFF
        val centerRed = (centerLeft shr 16) and 0xFF
        assertEquals(0xFF, centerAlpha)
        assertTrue("Expected smoothed mid-tone across hard edge, got r=$centerRed", centerRed in 40..215)

        val brightAlpha = WidgetBlur.adaptiveScrimAlpha(IntArray(10) { 0xFFEFEFEF.toInt() })
        val midAlpha = WidgetBlur.adaptiveScrimAlpha(IntArray(10) { 0xFF808080.toInt() })
        val darkAlpha = WidgetBlur.adaptiveScrimAlpha(IntArray(10) { 0xFF202020.toInt() })
        assertTrue(brightAlpha > midAlpha && midAlpha > darkAlpha)

        val width4x2 = WidgetBlur.computeWideArtworkWidthDp(widgetWidthDp = 320, widgetHeightDp = 140)
        assertEquals(140f, width4x2, 0.5f)
        val width5x3 = WidgetBlur.computeWideArtworkWidthDp(widgetWidthDp = 360, widgetHeightDp = 220)
        assertEquals(168f, width5x3, 0.5f)
    }
}
