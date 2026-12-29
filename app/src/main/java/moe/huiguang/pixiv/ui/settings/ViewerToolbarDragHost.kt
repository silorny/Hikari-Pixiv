/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.settings

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import com.itos.coui.effect.couiToolbarFeedback
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.store.ViewerToolbarAction

internal data class DockHit(val action: ViewerToolbarAction, val zone: DragZone)

internal data class DockControls(
    val actions: DualZoneCommitResult,
    val dark: Boolean,
    val save: (DualZoneCommitResult) -> Unit,
)

/** Only hit-test on down. The stable canvas owns the rest of the pointer stream. */
internal class DockHits(val controls: () -> DockControls?) {
    private val nodes = mutableMapOf<Any, Pair<DockHit, LayoutCoordinates>>()

    fun record(key: Any, hit: DockHit, coordinates: LayoutCoordinates) {
        nodes[key] = hit to coordinates
    }

    fun remove(key: Any) {
        nodes.remove(key)
    }

    fun find(point: Offset): DockHit? = nodes.values.firstOrNull { (_, node) ->
        node.isAttached && node.boundsInRoot().contains(point)
    }?.first
}

@Composable
internal fun Modifier.dockSlot(hits: DockHits, action: ViewerToolbarAction, zone: DragZone): Modifier {
    val key = remember(action, zone) { Any() }
    DisposableEffect(hits, key) { onDispose { hits.remove(key) } }
    val control = hits.controls() ?: return this
    val actions = control.actions
    val toolbar = zone == DragZone.TOOLBAR
    val row = if (toolbar) actions.toolbarActions else actions.trayActions
    val index = row.indexOf(action)
    if (index < 0) return this
    val source = remember { MutableInteractionSource() }
    val context = LocalContext.current
    val hint = stringResource(R.string.viewer_toolbar_drag_handle_desc)
    val previous = stringResource(R.string.viewer_toolbar_move_up)
    val next = stringResource(R.string.viewer_toolbar_move_down)
    val transfer = stringResource(if (toolbar) R.string.viewer_toolbar_move_out else R.string.viewer_toolbar_move_into)
    fun move(to: DragZone, slot: Int): Boolean {
        control.save(commitDualZoneDrop(actions.toolbarActions, actions.trayActions, action, to, slot))
        return true
    }
    return onGloballyPositioned { hits.record(key, DockHit(action, zone), it) }
        .couiToolbarFeedback(control.dark, source, enabled = true, pressFeedback = true)
        .clickable(source, indication = null, role = Role.Button) {
            Toast.makeText(context, hint, Toast.LENGTH_SHORT).show()
        }
        .semantics {
            customActions = buildList {
                if (index > 0) add(CustomAccessibilityAction(previous) { move(zone, index - 1) })
                if (index < row.lastIndex) add(CustomAccessibilityAction(next) { move(zone, index + 1) })
                if (toolbar || actions.toolbarActions.size < ViewerToolbarAction.MAX_ACTIONS) {
                    add(CustomAccessibilityAction(transfer) {
                        if (toolbar) move(DragZone.TRAY, actions.trayActions.size)
                        else move(DragZone.TOOLBAR, actions.toolbarActions.size)
                    })
                }
            }
        }
}

@Composable
internal fun Modifier.dockGestures(
    enabled: Boolean,
    tab: Int,
    hits: DockHits,
    origin: Offset,
    onLift: (DockHit, Offset) -> Unit,
    onMove: (Offset) -> Unit,
    onDrop: (Offset) -> Unit,
    onCancel: () -> Unit,
): Modifier {
    val lift by rememberUpdatedState(onLift)
    val move by rememberUpdatedState(onMove)
    val drop by rememberUpdatedState(onDrop)
    val cancel by rememberUpdatedState(onCancel)
    return pointerInput(enabled, tab, origin) {
        if (!enabled) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val hit = hits.find(down.position + origin) ?: return@awaitEachGesture
            // Until the system long press, leave taps and horizontal scrolling to children.
            val interrupted = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                    val c = event.changes.singleOrNull() ?: break
                    if (!c.pressed || c.id != down.id ||
                        (c.position - down.position).getDistance() > viewConfiguration.touchSlop ||
                        (c.isConsumed && c.position != c.previousPosition)
                    ) break
                }
                true
            }
            if (interrupted == true || hits.find(down.position + origin) != hit) return@awaitEachGesture
            val tracker = VelocityTracker()
            var completed = false
            try {
                lift(hit, down.position + origin)
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.singleOrNull() ?: break
                    if (change.id != down.id || change.isConsumed) break
                    tracker.addPosition(change.uptimeMillis, change.position)
                    change.consume()
                    // Releasing a stationary finger must not re-index after the bar resized.
                    if (change.position != change.previousPosition) move(change.position + origin)
                    if (!change.pressed) {
                        val v = tracker.calculateVelocity()
                        drop(Offset(v.x, v.y))
                        completed = true
                        break
                    }
                }
            } finally {
                if (!completed) cancel()
            }
        }
    }
}
