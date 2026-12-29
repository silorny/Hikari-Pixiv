/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.settings

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import moe.huiguang.pixiv.data.store.ViewerToolbarAction
import moe.huiguang.pixiv.design.components.dockButtonLink
import moe.huiguang.pixiv.design.components.dockField
import moe.huiguang.pixiv.design.components.liquidTrail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ViewerToolbarEditorStateTest {
    @Test fun everyMovePreservesThePartitionAndOriginalTransaction() {
        val all = ViewerToolbarAction.MANGA_AVAILABLE_ACTIONS
        for (split in 0..ViewerToolbarAction.MAX_ACTIONS) {
            val original = DualZoneCommitResult(all.take(split), all.drop(split))
            all.forEachIndexed { i, action ->
                val zone = if (i < split) DragZone.TOOLBAR else DragZone.TRAY
                val drag = DragSession(action, zone, if (i < split) i else i - split, Offset.Zero, snapshot = original)
                assertEquals(original, drag.preview())
                for (target in DragZone.entries) {
                    val list = if (target == DragZone.TOOLBAR) original.toolbarActions else original.trayActions
                    for (index in 0..(list - action).size) {
                        val result = drag.copy(hoverZone = target, hoverIndex = index).preview()
                        if (drag.blockedByLimit(target)) {
                            assertEquals(original, result)
                            continue
                        }
                        val combined = result.toolbarActions + result.trayActions
                        assertEquals(all.size, combined.size)
                        assertEquals(all.toSet(), combined.toSet())
                        assertEquals(action, (if (target == DragZone.TOOLBAR) result.toolbarActions else result.trayActions)[index])
                        assertEquals(all, original.toolbarActions + original.trayActions)
                    }
                }
            }
        }
    }

    @Test fun fullBarRejectsEvenAnInsertionAtTheFrontButStillAllowsReordering() {
        val all = ViewerToolbarAction.MANGA_AVAILABLE_ACTIONS
        val full = DualZoneCommitResult(all.take(6), all.drop(6))
        fun move(action: ViewerToolbarAction, to: DragZone) =
            commitDualZoneDrop(full.toolbarActions, full.trayActions, action, to, 0)
        assertEquals(full, move(all[6], DragZone.TOOLBAR))
        assertEquals(all[5], move(all[5], DragZone.TOOLBAR).toolbarActions.first())
        assertEquals(5, move(all[0], DragZone.TRAY).toolbarActions.size)
    }

    @Test fun labelPressAndHorizontalSortingStayOnTheIconRow() {
        val action = ViewerToolbarAction.DEFAULT_MANGA_ACTIONS.first()
        val drag = DragSession(action, DragZone.TRAY, 0, Offset(25f, 94f),
            snapshot = DualZoneCommitResult(emptyList(), listOf(action)), originCenter = Offset(30f, 70f))
        assertEquals(Offset(30f, 70f), drag.center(-18f))
        assertEquals(Offset(90f, 70f), drag.center(-18f, Offset(85f, 94f)))
        assertEquals(Offset(85f, 12f), drag.center(-18f, Offset(85f, 30f)))
    }

    @Test fun invalidDropAndMultiTouchCancelRestoreTheOriginalSlot() {
        val original = DualZoneCommitResult(ViewerToolbarAction.DEFAULT_MANGA_ACTIONS, emptyList())
        val moving = DragSession(original.toolbarActions.last(), DragZone.TOOLBAR, original.toolbarActions.lastIndex, Offset.Zero,
            DragZone.TRAY, 0, snapshot = original)
        assertEquals(original, moving.settle(Offset.Zero, Offset.Zero, cancel = true).preview())
        assertEquals(original, moving.copy(valid = false).settle(Offset.Zero, Offset.Zero).preview())
        assertEquals(moving.preview(), moving.settle(Offset.Zero, Offset(4000f, 0f)).preview())
    }

    @Test fun liquidFollowerIsBoundedDuringFastDiagonalReversals() {
        assertEquals(Offset.Zero, liquidTrail(Offset.Zero, 24f))
        assertEquals(Offset(-1f, 2f), liquidTrail(Offset(-1f, 2f), 24f))
        val tail = liquidTrail(Offset(-300f, 400f), 24f)
        assertEquals(5.04f, tail.getDistance(), 0.001f)
        assertEquals(-0.75f, tail.x / tail.y, 0.001f)
    }

    @Test fun buttonRespondsToPressAndDragButIsNotAnInsertionSlot() {
        val bar = Rect(12f, 0f, 252f, 44f)
        val tray = Rect(0f, 56f, 360f, 280f)
        val button = Rect(Offset(290f, 22f), 22f)
        fun at(x: Float, y: Float, lift: Float = 1f) =
            dockField(Offset(x, y), 24f, bar, tray, 22f, button, lift)
        assertNull(at(100f, 90f))
        assertNull(dockButtonLink(bar, tray, button, 0f))
        val join = dockButtonLink(bar, tray, button, 1f)!!
        assertEquals(Offset(260f, 22f), join.center)
        assertEquals(true, join.actionLink)
        assertEquals(false, at(268f, 22f)!!.actionLink)
        assertEquals(1f, at(268f, 22f)!!.presence)
        assertEquals(true, at(290f, 22f)!!.presence < at(268f, 22f)!!.presence)
        assertNull(at(100f, 50f, 0f))
        assertNull(at(Float.NaN, 50f))
        assertEquals(1f, at(100f, 50f)!!.presence)
        val emergence = (50..90).map { at(100f, it.toFloat())?.presence ?: 0f }
        assertEquals(emergence.sortedDescending(), emergence)
    }

    @Test fun rtlAndScrolledTrayUseGlobalIndicesAndRejectOutside() {
        val bar = DockRow(Rect(0f, 100f, 300f, 150f), 275f, -50f, 0, 4)
        val layout = DockLayout(bar, DockRow(Rect(0f, 180f, 300f, 250f), 375f, -50f, 0, 8),
            24f)
        val old = DualZoneHoverTarget(DragZone.TOOLBAR, 1)
        assertNull(layout.target(Offset(125f, 45f), old))
        assertEquals(5, layout.target(Offset(125f, 205f), old)?.index)
        assertEquals(1, layout.target(Offset(197f, 120f), old)?.index)
        assertNull(layout.target(Offset(0f, -150f), old))
    }
}
