/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.common

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Computes the maximum height for a COUI `Menu` anchored directly below a top-bar button
 * so that `CouiMenuPositionProvider` keeps Candidate 0 (`anchorBounds.bottom + offsetY`,
 * right-aligned below the anchor) instead of falling back to vertical centering that clips
 * under the status bar in phone landscape.
 *
 * Matches COUI-Kit's internal `verticalMargin = 48.dp` and guarantees the menu scrolls
 * internally when items exceed the available viewport height.
 */
internal fun computeTopBarMenuMaxHeightPx(
    windowHeightPx: Int,
    anchorBottomPx: Int,
    offsetYPx: Int,
    navBottomPx: Int,
    couiVerticalMarginPx: Int,
    extraBottomGapPx: Int = 0,
    safetyPx: Int = 0,
    minHeightPx: Int = 1,
): Int {
    val bottomClearance = maxOf(couiVerticalMarginPx, navBottomPx + extraBottomGapPx) + safetyPx
    val topY = anchorBottomPx + offsetYPx
    val available = windowHeightPx - bottomClearance - topY
    return available.coerceAtLeast(minHeightPx)
}

@Stable
class TopBarMenuBounds internal constructor(
    private val anchorBottomState: (Int) -> Unit,
    val maxHeight: Dp,
) {
    val anchorModifier: Modifier = Modifier.onGloballyPositioned { coords ->
        if (coords.isAttached) {
            anchorBottomState(coords.boundsInWindow().bottom.roundToInt())
        }
    }

    fun menuModifier(minWidth: Dp = 168.dp): Modifier =
        Modifier
            .widthIn(min = minWidth)
            .heightIn(max = maxHeight)
}

/**
 * Tracks a top-bar overflow button's bottom edge in window coordinates and returns a
 * reactive [TopBarMenuBounds] whose `maxHeight` respects both status-bar / anchor clearance
 * and bottom navigation insets so COUI's `Menu` remains right-aligned below the button
 * and scrollable on compact landscape screens.
 */
@Composable
fun rememberTopBarMenuBounds(
    offsetY: Dp = 8.dp,
    minHeight: Dp = 120.dp,
): TopBarMenuBounds {
    val density = LocalDensity.current
    val windowHeightPx = LocalWindowInfo.current.containerSize.height
    val statusTopPx = WindowInsets.statusBars.getTop(density)
    val navBottomPx = maxOf(
        WindowInsets.navigationBars.getBottom(density),
        WindowInsets.tappableElement.getBottom(density),
    )
    var measuredAnchorBottomPx by remember { mutableIntStateOf(0) }
    val fallbackAnchorBottomPx = statusTopPx + with(density) { 52.dp.roundToPx() }
    val anchorBottomPx = if (measuredAnchorBottomPx > 0) measuredAnchorBottomPx else fallbackAnchorBottomPx
    val maxHeight = with(density) {
        val rawMaxPx = computeTopBarMenuMaxHeightPx(
            windowHeightPx = windowHeightPx,
            anchorBottomPx = anchorBottomPx,
            offsetYPx = offsetY.roundToPx(),
            navBottomPx = navBottomPx,
            couiVerticalMarginPx = 48.dp.roundToPx(),
            extraBottomGapPx = 16.dp.roundToPx(),
            safetyPx = 2.dp.roundToPx(),
            minHeightPx = minHeight.roundToPx(),
        )
        val hardTopBottomLimitPx = (windowHeightPx - 48.dp.roundToPx() - anchorBottomPx - offsetY.roundToPx())
            .coerceAtLeast(1)
        minOf(rawMaxPx, hardTopBottomLimitPx).toDp()
    }
    return remember(maxHeight) {
        TopBarMenuBounds(
            anchorBottomState = { next ->
                if (next > 0 && next != measuredAnchorBottomPx) {
                    measuredAnchorBottomPx = next
                }
            },
            maxHeight = maxHeight,
        )
    }
}
