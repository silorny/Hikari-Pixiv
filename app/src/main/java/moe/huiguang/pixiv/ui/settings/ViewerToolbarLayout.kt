/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.settings

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.abs
import kotlin.math.roundToInt
import moe.huiguang.pixiv.data.store.ViewerToolbarPosition

/** Fit every slot, including the sixth, after reserving the separate action and margins. */
internal fun dockSlotWidth(available: Float, count: Int, item: Float, gap: Float): Float =
    if (count <= 1) item else ((available - gap * (count - 1)) / count).coerceIn(1f, item)

internal data class DockRow(
    val bounds: Rect,
    val first: Float,
    val step: Float,
    val start: Int,
    val last: Int,
) {
    fun index(x: Float, previous: Int?): Int {
        val raw = (x - first) / step + start
        if (previous != null && previous in start..last && abs(raw - previous) < 0.60f) return previous
        return raw.roundToInt().coerceIn(start, last)
    }

    fun center(index: Int) = Offset(first + (index - start) * step, bounds.center.y)
}

internal data class DockLayout(
    val bar: DockRow,
    val tray: DockRow,
    val margin: Float,
) {
    fun target(point: Offset, previous: DualZoneHoverTarget): DualZoneHoverTarget? {
        val split = (bar.bounds.bottom + tray.bounds.top) / 2f
        val toTray = point.y > split + if (previous.zone == DragZone.TRAY) -margin / 2 else margin / 2
        val zone = if (toTray) DragZone.TRAY else DragZone.TOOLBAR
        val row = if (toTray) tray else bar
        if (row.bounds.isEmpty || !row.bounds.inflate(margin).contains(point)) return null
        return DualZoneHoverTarget(zone, row.index(point.x, previous.index.takeIf { previous.zone == zone }))
    }

    fun row(zone: DragZone): DockRow = if (zone == DragZone.TRAY) tray else bar
}

/** Computes the top Y coordinate of the permanently composed bottom drawer for [sheetProgress]. */
internal fun computeSheetTopY(
    canvasHeightPx: Float,
    sheetHeightPx: Float,
    sheetProgress: Float,
): Float = canvasHeightPx - sheetProgress.coerceIn(0f, 1f) * sheetHeightPx.coerceAtLeast(0f)

/**
 * Computes the vertical center of the bottom-docked toolbar directly from the single
 * [sheetProgress] driver so toolbar and drawer stay in rigid frame-exact lockstep.
 */
internal fun computeBottomDockCenterY(
    canvasHeightPx: Float,
    dockHeightPx: Float,
    navBottomPx: Float,
    restBottomMarginPx: Float,
    sheetHeightPx: Float,
    sheetGapPx: Float,
    sheetProgress: Float,
): Float {
    val p = sheetProgress.coerceIn(0f, 1f)
    val restBottom = navBottomPx + restBottomMarginPx
    val expandedBottom = sheetHeightPx.coerceAtLeast(0f) + sheetGapPx
    val effectiveBottomInset = restBottom + p * (expandedBottom - restBottom)
    return canvasHeightPx - effectiveBottomInset - dockHeightPx * 0.5f
}

/** Kept for compatibility with existing layout unit tests. */
internal fun resolveNearestDockPosition(
    pointerX: Float,
    pointerY: Float,
    width: Float,
    height: Float,
    topSafePx: Float,
    bottomSafePx: Float,
): ViewerToolbarPosition {
    val safeW = width.coerceAtLeast(1f)
    val safeH = height.coerceAtLeast(1f)
    val clampedTop = topSafePx.coerceIn(0f, safeH * 0.45f)
    val clampedBottom = bottomSafePx.coerceIn(0f, safeH * 0.45f)
    val usableBottom = (safeH - clampedBottom).coerceAtLeast(clampedTop + 1f)
    val usableH = (usableBottom - clampedTop).coerceAtLeast(1f)

    val x = pointerX.coerceIn(0f, safeW)
    val y = pointerY.coerceIn(clampedTop, usableBottom)

    val distTop = (y - clampedTop) / usableH
    val distBottom = (usableBottom - y) / usableH
    val distLeft = x / safeW
    val distRight = (safeW - x) / safeW

    var best = ViewerToolbarPosition.BOTTOM
    var bestDist = distBottom
    if (distTop < bestDist) {
        best = ViewerToolbarPosition.TOP
        bestDist = distTop
    }
    if (distLeft < bestDist) {
        best = ViewerToolbarPosition.LEFT
        bestDist = distLeft
    }
    if (distRight < bestDist) {
        best = ViewerToolbarPosition.RIGHT
    }
    return best
}
