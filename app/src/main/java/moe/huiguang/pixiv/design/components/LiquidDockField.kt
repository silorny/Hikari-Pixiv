/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.design.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.isFinite
import kotlin.math.abs
import kotlin.math.hypot

/** Pixel coordinates local to the artwork. Neither the hover zone nor the origin owns the liquid. */
internal data class DockField(
    val center: Offset,
    val radius: Float,
    val bar: Rect,
    val tray: Rect,
    val corner: Float,
    val button: Rect,
    val presence: Float,
    val actionLink: Boolean = false,
)

private fun Rect.distanceToEdge(point: Offset, corner: Float): Float {
    val x = abs(point.x - center.x) - width / 2 + corner
    val y = abs(point.y - center.y) - height / 2 + corner
    return hypot(x.coerceAtLeast(0f), y.coerceAtLeast(0f)) + minOf(maxOf(x, y), 0f) - corner
}

internal fun dockRamp(value: Float): Float {
    val t = value.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** Press and mode changes join just the facing rims, without creating a drag session. */
internal fun dockButtonLink(bar: Rect, tray: Rect, button: Rect, strength: Float): DockField? {
    if (bar.isEmpty || button.isEmpty || !strength.isFinite() || strength <= 0.001f) return null
    val center = Offset((bar.right + button.left) / 2f, (bar.center.y + button.center.y) / 2f)
    val radius = minOf(bar.height, button.height) * 0.36f
    return DockField(center, radius, bar, tray, 0f, button, strength.coerceAtMost(1f), actionLink = true)
}

/** Each body can absorb the moving drop. Only the two rows participate in hit testing. */
internal fun dockField(
    center: Offset?, radius: Float, bar: Rect, tray: Rect, trayCorner: Float, button: Rect, lift: Float,
): DockField? {
    if (center == null || !center.isFinite || !radius.isFinite() || radius <= 0f ||
        bar.isEmpty || tray.isEmpty || !lift.isFinite() || lift <= 0f) return null
    val corner = trayCorner.coerceIn(0f, tray.minDimension / 2f)
    val depth = minOf(
        bar.distanceToEdge(center, bar.minDimension / 2f),
        tray.distanceToEdge(center, corner),
        (center - button.center).getDistance() - button.width / 2f,
    )
    val emerge = dockRamp((depth / radius + 1.28f) / 0.86f)
    val presence = lift.coerceAtMost(1f) * emerge
    if (presence <= 0f) return null
    return DockField(center, radius, bar, tray, corner, button, presence)
}
