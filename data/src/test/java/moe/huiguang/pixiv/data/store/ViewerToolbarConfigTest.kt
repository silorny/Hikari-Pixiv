/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.store

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewerToolbarConfigTest {

    @Test
    fun positionFromKeyMatchesAndFallsBackToBottom() {
        assertEquals(ViewerToolbarPosition.BOTTOM, ViewerToolbarPosition.fromKey("bottom"))
        assertEquals(ViewerToolbarPosition.LEFT, ViewerToolbarPosition.fromKey("left"))
        assertEquals(ViewerToolbarPosition.RIGHT, ViewerToolbarPosition.fromKey("right"))
        assertEquals(ViewerToolbarPosition.TOP, ViewerToolbarPosition.fromKey("top"))
        assertEquals(ViewerToolbarPosition.BOTTOM, ViewerToolbarPosition.fromKey("unknown"))
        assertEquals(ViewerToolbarPosition.BOTTOM, ViewerToolbarPosition.fromKey(""))
        assertEquals(ViewerToolbarPosition.BOTTOM, ViewerToolbarPosition.fromKey(null))
    }

    @Test
    fun actionFromKeyResolvesKnownAndRejectsUnknown() {
        for (action in ViewerToolbarAction.entries) {
            assertEquals(action, ViewerToolbarAction.fromKey(action.key))
        }
        assertNull(ViewerToolbarAction.fromKey("does_not_exist"))
        assertNull(ViewerToolbarAction.fromKey(""))
        assertNull(ViewerToolbarAction.fromKey(null))
    }

    @Test
    fun decodeListHandlesNullEmptyUnknownMangaOnlyAndDedup() {
        assertEquals(
            ViewerToolbarAction.DEFAULT_ILLUST_ACTIONS,
            ViewerToolbarAction.decodeList(
                raw = null,
                allowed = ViewerToolbarAction.ILLUST_AVAILABLE_ACTIONS,
                default = ViewerToolbarAction.DEFAULT_ILLUST_ACTIONS,
            ),
        )
        assertEquals(
            emptyList<ViewerToolbarAction>(),
            ViewerToolbarAction.decodeList(
                raw = "",
                allowed = ViewerToolbarAction.ILLUST_AVAILABLE_ACTIONS,
                default = ViewerToolbarAction.DEFAULT_ILLUST_ACTIONS,
            ),
        )
        assertEquals(
            listOf(ViewerToolbarAction.SHARE, ViewerToolbarAction.FAVORITE, ViewerToolbarAction.CANVAS_BG),
            ViewerToolbarAction.decodeList(
                raw = " share , unknown , manga_pages , favorite , share , manga_settings , canvas_bg ",
                allowed = ViewerToolbarAction.ILLUST_AVAILABLE_ACTIONS,
                default = ViewerToolbarAction.DEFAULT_ILLUST_ACTIONS,
            ),
        )
        assertEquals(
            listOf(ViewerToolbarAction.MANGA_PAGES, ViewerToolbarAction.MANGA_SETTINGS, ViewerToolbarAction.DETAIL),
            ViewerToolbarAction.decodeList(
                raw = "manga_pages,manga_settings,manga_pages,bogus,detail",
                allowed = ViewerToolbarAction.MANGA_AVAILABLE_ACTIONS,
                default = ViewerToolbarAction.DEFAULT_MANGA_ACTIONS,
            ),
        )
    }

    @Test
    fun encodeListDeduplicatesPreservingOrder() {
        val encoded = ViewerToolbarAction.encodeList(
            listOf(
                ViewerToolbarAction.COPY_LINK,
                ViewerToolbarAction.DOWNLOAD_ALL,
                ViewerToolbarAction.COPY_LINK,
                ViewerToolbarAction.OPEN_BROWSER,
                ViewerToolbarAction.DOWNLOAD_ALL,
            ),
        )
        assertEquals("copy_link,download_all,open_browser", encoded)
        assertEquals("", ViewerToolbarAction.encodeList(emptyList()))
    }

    @Test
    fun trayOrderingSurvivesRecreationWithoutLeakingBetweenEditors() {
        val kv = InMemoryKeyValueStore(mapOf("viewer_toolbar_actions" to "favorite"))
        val store = SettingsStore(kv)
        val all = ViewerToolbarAction.ILLUST_AVAILABLE_ACTIONS
        val active = store.current.viewerToolbarActions
        val tray = ViewerToolbarAction.trayOrder(all, active, store.current.viewerTrayOrder)
        assertEquals(all - active.toSet(), tray)
        store.setViewerToolbarActions(active, tray.reversed() + active + ViewerToolbarAction.MANGA_SETTINGS)
        val restored = SettingsStore(kv)
        assertEquals(tray.reversed(), restored.current.viewerTrayOrder)
        assertTrue(restored.current.mangaTrayOrder.isEmpty())
        restored.resetViewerToolbarConfig()
        assertTrue(SettingsStore(kv).current.viewerTrayOrder.isEmpty())
    }

    @Test
    fun legacyTailReturnsToTrayBeforeSavedActionsAndSurvivesRestart() {
        val all = ViewerToolbarAction.MANGA_AVAILABLE_ACTIONS.reversed()
        val kv = InMemoryKeyValueStore(mapOf(
            "manga_toolbar_actions" to ViewerToolbarAction.encodeList(all.take(8)),
            "manga_tray_order" to ViewerToolbarAction.encodeList(listOf(all[9], all[6], all[8], all[0])),
        ))
        val settings = SettingsStore(kv)
        assertEquals(all.take(6), settings.current.mangaToolbarActions)
        assertEquals(listOf(all[6], all[7], all[9], all[8]), settings.current.mangaTrayOrder)
        settings.setMangaToolbarActions(all.take(8))
        val loaded = SettingsStore(kv).current
        assertEquals(all.take(6), loaded.mangaToolbarActions)
        assertEquals(listOf(all[6], all[7], all[9], all[8]), loaded.mangaTrayOrder.take(4))
        assertEquals(all.toSet(), (loaded.mangaToolbarActions + loaded.mangaTrayOrder).toSet())
        settings.setViewerToolbarActions(all)
        assertEquals(all.filterNot { it.mangaOnly }.take(6), SettingsStore(kv).current.viewerToolbarActions)
        settings.resetViewerToolbarConfig()
        assertEquals(6, SettingsStore(kv).current.mangaToolbarActions.size)
    }

    @Test
    fun settingsStoreDefaultsRoundTripFilteringAndReset() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)

        assertFalse(store.current.viewerToolbarNonImmersive)
        assertEquals(ViewerToolbarPosition.BOTTOM, store.current.viewerToolbarPosition)
        assertEquals(ViewerToolbarAction.DEFAULT_ILLUST_ACTIONS, store.current.viewerToolbarActions)
        assertEquals(ViewerToolbarAction.DEFAULT_MANGA_ACTIONS, store.current.mangaToolbarActions)

        store.setViewerToolbarNonImmersive(true)
        store.setViewerToolbarPosition(ViewerToolbarPosition.RIGHT)
        store.setViewerToolbarActions(
            listOf(
                ViewerToolbarAction.DETAIL,
                ViewerToolbarAction.MANGA_PAGES,
                ViewerToolbarAction.COPY_LINK,
                ViewerToolbarAction.DETAIL,
                ViewerToolbarAction.MANGA_SETTINGS,
            ),
        )
        store.setMangaToolbarActions(
            listOf(
                ViewerToolbarAction.MANGA_SETTINGS,
                ViewerToolbarAction.FAVORITE,
                ViewerToolbarAction.MANGA_SETTINGS,
                ViewerToolbarAction.OPEN_BROWSER,
            ),
        )

        val reloaded = SettingsStore(kv)
        assertTrue(reloaded.current.viewerToolbarNonImmersive)
        assertEquals(ViewerToolbarPosition.RIGHT, reloaded.current.viewerToolbarPosition)
        assertEquals(
            listOf(ViewerToolbarAction.DETAIL, ViewerToolbarAction.COPY_LINK),
            reloaded.current.viewerToolbarActions,
        )
        assertEquals(
            listOf(
                ViewerToolbarAction.MANGA_SETTINGS,
                ViewerToolbarAction.FAVORITE,
                ViewerToolbarAction.OPEN_BROWSER,
            ),
            reloaded.current.mangaToolbarActions,
        )

        // Empty list persists distinctly from unset (null -> default).
        reloaded.setViewerToolbarActions(emptyList())
        assertEquals(emptyList<ViewerToolbarAction>(), SettingsStore(kv).current.viewerToolbarActions)

        reloaded.resetViewerToolbarConfig()
        assertFalse(reloaded.current.viewerToolbarNonImmersive)
        assertEquals(ViewerToolbarPosition.BOTTOM, reloaded.current.viewerToolbarPosition)
        assertEquals(ViewerToolbarAction.DEFAULT_ILLUST_ACTIONS, reloaded.current.viewerToolbarActions)
        assertEquals(ViewerToolbarAction.DEFAULT_MANGA_ACTIONS, reloaded.current.mangaToolbarActions)

        val afterReset = SettingsStore(kv)
        assertFalse(afterReset.current.viewerToolbarNonImmersive)
        assertEquals(ViewerToolbarPosition.BOTTOM, afterReset.current.viewerToolbarPosition)
        assertEquals(ViewerToolbarAction.DEFAULT_ILLUST_ACTIONS, afterReset.current.viewerToolbarActions)
        assertEquals(ViewerToolbarAction.DEFAULT_MANGA_ACTIONS, afterReset.current.mangaToolbarActions)
        assertFalse(kv.snapshot().containsKey("viewer_toolbar_non_immersive"))
        assertFalse(kv.snapshot().containsKey("viewer_toolbar_position"))
        assertFalse(kv.snapshot().containsKey("viewer_toolbar_actions"))
        assertFalse(kv.snapshot().containsKey("manga_toolbar_actions"))
    }
}
