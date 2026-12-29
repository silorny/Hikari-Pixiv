/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.viewer

import moe.huiguang.pixiv.data.store.ViewerToolbarAction
import moe.huiguang.pixiv.data.store.ViewerToolbarPosition
import moe.huiguang.pixiv.ui.settings.DragZone
import moe.huiguang.pixiv.ui.settings.commitDualZoneDrop
import moe.huiguang.pixiv.ui.settings.computeBottomDockCenterY
import moe.huiguang.pixiv.ui.settings.computeSheetTopY
import moe.huiguang.pixiv.ui.settings.dockSlotWidth
import moe.huiguang.pixiv.ui.settings.insertToolbarAction
import moe.huiguang.pixiv.ui.settings.moveToolbarAction
import moe.huiguang.pixiv.ui.settings.removeToolbarAction
import moe.huiguang.pixiv.ui.settings.resolveNearestDockPosition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewerToolbarLayoutTest {

    @Test
    fun sixSlotsFitNarrowScreensWithoutAnOverflowButton() {
        val width = dockSlotWidth(220f, 6, 40f, 2f)
        assertEquals(220f, 6 * width + 5 * 2, 0.001f)
        assertEquals(40f, dockSlotWidth(900f, 6, 40f, 2f), 0.001f)
        assertEquals(44f, dockSlotWidth(0f, 0, 44f, 4f), 0.001f)
    }

    @Test
    fun `disabled toolbar occupies no edge and uses baseline insets`() {
        val insets = computeViewerToolbarLayoutInsets(
            toolbarEnabled = false,
            position = ViewerToolbarPosition.BOTTOM,
            navBottomDp = 24f,
        )
        assertFalse(insets.occupiesBottomBar)
        assertFalse(insets.occupiesTopSubBar)
        assertFalse(insets.occupiesLeftSide)
        assertFalse(insets.occupiesRightSide)
        assertEquals(38f, insets.progressBarBottomPaddingDp, 0.001f)
        assertEquals(12f, insets.verticalListTopExtraDp, 0.001f)
        assertEquals(96f, insets.verticalListBottomExtraDp, 0.001f)
    }

    @Test
    fun `bottom toolbar reserves bottom bar and raises progress bar and list bottom padding`() {
        val insets = computeViewerToolbarLayoutInsets(
            toolbarEnabled = true,
            position = ViewerToolbarPosition.BOTTOM,
            navBottomDp = 20f,
        )
        assertTrue(insets.occupiesBottomBar)
        assertFalse(insets.occupiesTopSubBar)
        assertFalse(insets.occupiesLeftSide)
        assertFalse(insets.occupiesRightSide)
        assertEquals(104f, insets.progressBarBottomPaddingDp, 0.001f)
        assertEquals(12f, insets.verticalListTopExtraDp, 0.001f)
        assertEquals(168f, insets.verticalListBottomExtraDp, 0.001f)
    }

    @Test
    fun `top toolbar reserves top sub bar and expands vertical list top padding`() {
        val insets = computeViewerToolbarLayoutInsets(
            toolbarEnabled = true,
            position = ViewerToolbarPosition.TOP,
            navBottomDp = 16f,
        )
        assertFalse(insets.occupiesBottomBar)
        assertTrue(insets.occupiesTopSubBar)
        assertFalse(insets.occupiesLeftSide)
        assertFalse(insets.occupiesRightSide)
        assertEquals(30f, insets.progressBarBottomPaddingDp, 0.001f)
        assertEquals(68f, insets.verticalListTopExtraDp, 0.001f)
        assertEquals(96f, insets.verticalListBottomExtraDp, 0.001f)
    }

    @Test
    fun `left toolbar reserves left side only`() {
        val insets = computeViewerToolbarLayoutInsets(
            toolbarEnabled = true,
            position = ViewerToolbarPosition.LEFT,
            navBottomDp = 16f,
        )
        assertFalse(insets.occupiesBottomBar)
        assertFalse(insets.occupiesTopSubBar)
        assertTrue(insets.occupiesLeftSide)
        assertFalse(insets.occupiesRightSide)
        assertEquals(30f, insets.progressBarBottomPaddingDp, 0.001f)
        assertEquals(12f, insets.verticalListTopExtraDp, 0.001f)
        assertEquals(96f, insets.verticalListBottomExtraDp, 0.001f)
    }

    @Test
    fun `right toolbar reserves right side only`() {
        val insets = computeViewerToolbarLayoutInsets(
            toolbarEnabled = true,
            position = ViewerToolbarPosition.RIGHT,
            navBottomDp = 16f,
        )
        assertFalse(insets.occupiesBottomBar)
        assertFalse(insets.occupiesTopSubBar)
        assertFalse(insets.occupiesLeftSide)
        assertTrue(insets.occupiesRightSide)
        assertEquals(30f, insets.progressBarBottomPaddingDp, 0.001f)
        assertEquals(12f, insets.verticalListTopExtraDp, 0.001f)
        assertEquals(96f, insets.verticalListBottomExtraDp, 0.001f)
    }

    @Test
    fun `resolveNearestDockPosition selects each edge respecting safe area`() {
        val w = 1080f
        val h = 2400f
        val topSafe = 200f
        val bottomSafe = 120f

        assertEquals(
            ViewerToolbarPosition.TOP,
            resolveNearestDockPosition(540f, 100f, w, h, topSafe, bottomSafe),
        )
        assertEquals(
            ViewerToolbarPosition.TOP,
            resolveNearestDockPosition(540f, 260f, w, h, topSafe, bottomSafe),
        )
        assertEquals(
            ViewerToolbarPosition.BOTTOM,
            resolveNearestDockPosition(540f, 2390f, w, h, topSafe, bottomSafe),
        )
        assertEquals(
            ViewerToolbarPosition.BOTTOM,
            resolveNearestDockPosition(540f, 2180f, w, h, topSafe, bottomSafe),
        )
        assertEquals(
            ViewerToolbarPosition.LEFT,
            resolveNearestDockPosition(40f, 1200f, w, h, topSafe, bottomSafe),
        )
        assertEquals(
            ViewerToolbarPosition.RIGHT,
            resolveNearestDockPosition(1040f, 1200f, w, h, topSafe, bottomSafe),
        )
        // Exact center ties break deterministically to BOTTOM.
        assertEquals(
            ViewerToolbarPosition.BOTTOM,
            resolveNearestDockPosition(540f, 1240f, w, h, topSafe, bottomSafe),
        )
        // Zero/degenerate sizes never crash and resolve (0, 0) deterministically to TOP.
        assertEquals(
            ViewerToolbarPosition.TOP,
            resolveNearestDockPosition(0f, 0f, 0f, 0f, 0f, 0f),
        )
    }

    @Test
    fun `moveToolbarAction handles reorder and boundary no-ops`() {
        val base = listOf(
            ViewerToolbarAction.FAVORITE,
            ViewerToolbarAction.DOWNLOAD,
            ViewerToolbarAction.SHARE,
            ViewerToolbarAction.DETAIL,
        )

        assertEquals(
            listOf(
                ViewerToolbarAction.DOWNLOAD,
                ViewerToolbarAction.SHARE,
                ViewerToolbarAction.FAVORITE,
                ViewerToolbarAction.DETAIL,
            ),
            moveToolbarAction(base, 0, 2),
        )
        assertEquals(
            listOf(
                ViewerToolbarAction.DETAIL,
                ViewerToolbarAction.FAVORITE,
                ViewerToolbarAction.DOWNLOAD,
                ViewerToolbarAction.SHARE,
            ),
            moveToolbarAction(base, 3, 0),
        )
        assertEquals(base, moveToolbarAction(base, 1, 1))
        assertEquals(base, moveToolbarAction(base, -1, 2))
        assertEquals(base, moveToolbarAction(base, 1, 9))
        assertEquals(emptyList<ViewerToolbarAction>(), moveToolbarAction(emptyList(), 0, 0))
        val single = listOf(ViewerToolbarAction.FAVORITE)
        assertEquals(single, moveToolbarAction(single, 0, 0))
    }

    @Test
    fun `insertToolbarAction inserts clamps and moves duplicates cleanly`() {
        val base = listOf(
            ViewerToolbarAction.FAVORITE,
            ViewerToolbarAction.DOWNLOAD,
            ViewerToolbarAction.SHARE,
        )

        assertEquals(
            listOf(ViewerToolbarAction.DETAIL),
            insertToolbarAction(emptyList(), ViewerToolbarAction.DETAIL, 0),
        )
        assertEquals(
            listOf(
                ViewerToolbarAction.DETAIL,
                ViewerToolbarAction.FAVORITE,
                ViewerToolbarAction.DOWNLOAD,
                ViewerToolbarAction.SHARE,
            ),
            insertToolbarAction(base, ViewerToolbarAction.DETAIL, -3),
        )
        assertEquals(
            listOf(
                ViewerToolbarAction.FAVORITE,
                ViewerToolbarAction.DETAIL,
                ViewerToolbarAction.DOWNLOAD,
                ViewerToolbarAction.SHARE,
            ),
            insertToolbarAction(base, ViewerToolbarAction.DETAIL, 1),
        )
        assertEquals(
            listOf(
                ViewerToolbarAction.FAVORITE,
                ViewerToolbarAction.DOWNLOAD,
                ViewerToolbarAction.SHARE,
                ViewerToolbarAction.DETAIL,
            ),
            insertToolbarAction(base, ViewerToolbarAction.DETAIL, 99),
        )
        // Inserting an already-present action moves it without duplicating.
        assertEquals(
            listOf(
                ViewerToolbarAction.SHARE,
                ViewerToolbarAction.FAVORITE,
                ViewerToolbarAction.DOWNLOAD,
            ),
            insertToolbarAction(base, ViewerToolbarAction.SHARE, 0),
        )
    }

    @Test
    fun `removeToolbarAction removes present actions and keeps absent unchanged`() {
        val base = listOf(
            ViewerToolbarAction.FAVORITE,
            ViewerToolbarAction.DOWNLOAD,
            ViewerToolbarAction.SHARE,
        )

        assertEquals(
            listOf(ViewerToolbarAction.DOWNLOAD, ViewerToolbarAction.SHARE),
            removeToolbarAction(base, ViewerToolbarAction.FAVORITE),
        )
        assertEquals(
            listOf(ViewerToolbarAction.FAVORITE, ViewerToolbarAction.SHARE),
            removeToolbarAction(base, ViewerToolbarAction.DOWNLOAD),
        )
        assertEquals(
            listOf(ViewerToolbarAction.FAVORITE, ViewerToolbarAction.DOWNLOAD),
            removeToolbarAction(base, ViewerToolbarAction.SHARE),
        )
        assertEquals(base, removeToolbarAction(base, ViewerToolbarAction.DETAIL))
        assertEquals(
            emptyList<ViewerToolbarAction>(),
            removeToolbarAction(listOf(ViewerToolbarAction.FAVORITE), ViewerToolbarAction.FAVORITE),
        )
        assertEquals(
            emptyList<ViewerToolbarAction>(),
            removeToolbarAction(emptyList(), ViewerToolbarAction.FAVORITE),
        )
    }

    @Test
    fun `single-driver sheetProgress keeps bottom toolbar strictly above drawer with zero overlap`() {
        val canvasH = 2400f
        val sheetH = 820f
        val dockH = 132f
        val navBottom = 72f
        val restMargin = 48f
        val sheetGap = 36f

        assertEquals(canvasH, computeSheetTopY(canvasH, sheetH, 0f), 0.001f)
        assertEquals(canvasH - sheetH, computeSheetTopY(canvasH, sheetH, 1f), 0.001f)
        assertEquals(canvasH, computeSheetTopY(canvasH, sheetH, -0.25f), 0.001f)
        assertEquals(canvasH - sheetH, computeSheetTopY(canvasH, sheetH, 1.3f), 0.001f)

        val restCenterY = computeBottomDockCenterY(canvasH, dockH, navBottom, restMargin, sheetH, sheetGap, 0f)
        assertEquals(canvasH - navBottom - restMargin - dockH * 0.5f, restCenterY, 0.001f)

        val expandedCenterY = computeBottomDockCenterY(canvasH, dockH, navBottom, restMargin, sheetH, sheetGap, 1f)
        val expandedSheetTop = computeSheetTopY(canvasH, sheetH, 1f)
        assertEquals(expandedSheetTop - sheetGap - dockH * 0.5f, expandedCenterY, 0.001f)

        var prevCenterY = Float.MAX_VALUE
        for (step in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
            val sTop = computeSheetTopY(canvasH, sheetH, step)
            val dCenter = computeBottomDockCenterY(canvasH, dockH, navBottom, restMargin, sheetH, sheetGap, step)
            val dBottom = dCenter + dockH * 0.5f
            assertTrue("Expected toolbar bottom ($dBottom) strictly above sheet top ($sTop) at p=$step", dBottom < sTop)
            assertTrue("Expected monotonic upward motion at p=$step", dCenter <= prevCenterY)
            prevCenterY = dCenter
        }
    }

    @Test
    fun `commitDualZoneDrop strictly respects drop zone ownership`() {
        val toolbar = listOf(
            ViewerToolbarAction.FAVORITE,
            ViewerToolbarAction.DOWNLOAD,
            ViewerToolbarAction.SHARE,
        )
        val tray = listOf(
            ViewerToolbarAction.DETAIL,
            ViewerToolbarAction.COMMENTS,
        )

        // Releasing a tray item inside TRAY never adds it to TOOLBAR.
        val trayReorder = commitDualZoneDrop(
            toolbarActions = toolbar,
            trayActions = tray,
            draggedAction = ViewerToolbarAction.COMMENTS,
            hoverZone = DragZone.TRAY,
            hoverIndex = 0,
        )
        assertEquals(toolbar, trayReorder.toolbarActions)
        assertEquals(listOf(ViewerToolbarAction.COMMENTS, ViewerToolbarAction.DETAIL), trayReorder.trayActions)

        // Dragging TRAY -> TOOLBAR inserts at target slot and removes from tray.
        val trayToBar = commitDualZoneDrop(
            toolbarActions = toolbar,
            trayActions = tray,
            draggedAction = ViewerToolbarAction.DETAIL,
            hoverZone = DragZone.TOOLBAR,
            hoverIndex = 1,
        )
        assertEquals(
            listOf(
                ViewerToolbarAction.FAVORITE,
                ViewerToolbarAction.DETAIL,
                ViewerToolbarAction.DOWNLOAD,
                ViewerToolbarAction.SHARE,
            ),
            trayToBar.toolbarActions,
        )
        assertEquals(listOf(ViewerToolbarAction.COMMENTS), trayToBar.trayActions)

        // Dragging TOOLBAR -> TRAY removes from toolbar and inserts at target tray slot.
        val barToTray = commitDualZoneDrop(
            toolbarActions = toolbar,
            trayActions = tray,
            draggedAction = ViewerToolbarAction.DOWNLOAD,
            hoverZone = DragZone.TRAY,
            hoverIndex = 1,
        )
        assertEquals(listOf(ViewerToolbarAction.FAVORITE, ViewerToolbarAction.SHARE), barToTray.toolbarActions)
        assertEquals(
            listOf(
                ViewerToolbarAction.DETAIL,
                ViewerToolbarAction.DOWNLOAD,
                ViewerToolbarAction.COMMENTS,
            ),
            barToTray.trayActions,
        )
    }
}
