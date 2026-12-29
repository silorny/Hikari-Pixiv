/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.settings

import androidx.compose.ui.geometry.Offset
import moe.huiguang.pixiv.data.store.ViewerToolbarAction

internal enum class DragZone {
    TOOLBAR,
    TRAY,
}

internal data class DualZoneHoverTarget(
    val zone: DragZone,
    val index: Int,
)

internal data class DualZoneCommitResult(
    val toolbarActions: List<ViewerToolbarAction>,
    val trayActions: List<ViewerToolbarAction>,
)

internal data class DragSession(
    val action: ViewerToolbarAction,
    val originZone: DragZone,
    val originIndex: Int,
    val fingerRoot: Offset,
    val hoverZone: DragZone = originZone,
    val hoverIndex: Int = originIndex,
    val valid: Boolean = true,
    val release: Offset? = null,
    val velocity: Offset = Offset.Zero,
    val snapshot: DualZoneCommitResult,
    val down: Offset = fingerRoot,
    val originCenter: Offset = down,
) {
    /** Keep a still press (including the label) on the original icon. Reveal it above
     * the finger gradually as the gesture leaves its row, never on horizontal moves. */
    fun center(lift: Float, finger: Offset = fingerRoot): Offset {
        val travel = finger - down
        val t = (kotlin.math.abs(travel.y) / (-lift * 3f).coerceAtLeast(1f)).coerceIn(0f, 1f)
        val blend = t * t * (3f - 2f * t)
        val embedded = originCenter + travel
        return embedded + (finger + Offset(0f, lift) - embedded) * blend
    }

    fun settle(center: Offset, speed: Offset, cancel: Boolean = false): DragSession =
        if (cancel || !valid) copy(release = center, velocity = Offset.Zero, hoverZone = originZone, hoverIndex = originIndex)
        else copy(release = center, velocity = speed)

    fun blockedByLimit(zone: DragZone): Boolean = originZone == DragZone.TRAY &&
        zone == DragZone.TOOLBAR && snapshot.toolbarActions.size >= ViewerToolbarAction.MAX_ACTIONS

    fun preview() = commitDualZoneDrop(
        snapshot.toolbarActions, snapshot.trayActions, action, hoverZone, hoverIndex,
    )
}

/**
 * Commits a drag session strictly according to the final `(hoverZone, hoverIndex)`.
 * Releasing inside `TRAY` never adds the dragged item to `TOOLBAR`.
 */
internal fun commitDualZoneDrop(
    toolbarActions: List<ViewerToolbarAction>,
    trayActions: List<ViewerToolbarAction>,
    draggedAction: ViewerToolbarAction,
    hoverZone: DragZone,
    hoverIndex: Int,
): DualZoneCommitResult {
    if (hoverZone == DragZone.TOOLBAR && draggedAction !in toolbarActions &&
        toolbarActions.size >= ViewerToolbarAction.MAX_ACTIONS
    ) return DualZoneCommitResult(toolbarActions, trayActions)
    val baseToolbar = toolbarActions.filterNot { it == draggedAction }
    val baseTray = trayActions.filterNot { it == draggedAction }
    return when (hoverZone) {
        DragZone.TOOLBAR -> DualZoneCommitResult(
            toolbarActions = insertToolbarAction(baseToolbar, draggedAction, hoverIndex),
            trayActions = baseTray,
        )
        DragZone.TRAY -> {
            val clamped = hoverIndex.coerceIn(0, baseTray.size)
            val nextTray = baseTray.toMutableList().apply { add(clamped, draggedAction) }
            DualZoneCommitResult(
                toolbarActions = baseToolbar,
                trayActions = nextTray,
            )
        }
    }
}

/** Returns a copy of [actions] with the element at [fromIndex] moved to [toIndex]. */
internal fun moveToolbarAction(
    actions: List<ViewerToolbarAction>,
    fromIndex: Int,
    toIndex: Int,
): List<ViewerToolbarAction> {
    if (actions.size <= 1) return actions
    if (fromIndex !in actions.indices || toIndex !in actions.indices) return actions
    if (fromIndex == toIndex) return actions
    val next = actions.toMutableList()
    val moved = next.removeAt(fromIndex)
    next.add(toIndex, moved)
    return next
}

/**
 * Inserts [action] at [targetIndex] (clamped to valid bounds).
 * If [action] is already present, moves it cleanly without creating duplicates.
 */
internal fun insertToolbarAction(
    actions: List<ViewerToolbarAction>,
    action: ViewerToolbarAction,
    targetIndex: Int,
): List<ViewerToolbarAction> {
    val existingIndex = actions.indexOf(action)
    if (existingIndex >= 0) {
        val clamped = targetIndex.coerceIn(0, actions.lastIndex)
        return moveToolbarAction(actions, existingIndex, clamped)
    }
    val clamped = targetIndex.coerceIn(0, actions.size)
    val next = actions.toMutableList()
    next.add(clamped, action)
    return next
}

/** Returns a copy of [actions] without [action], or [actions] unchanged if absent. */
internal fun removeToolbarAction(
    actions: List<ViewerToolbarAction>,
    action: ViewerToolbarAction,
): List<ViewerToolbarAction> {
    if (action !in actions) return actions
    return actions.filterNot { it == action }
}
