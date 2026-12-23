/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.design.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

/**
 * Horizontal switch animation for a segmented control.
 *
 * Forward switches slide in from the right and push the old content left;
 * switching back mirrors it. `index` is the selected segment.
 */
@Composable
fun SlideSwitcher(
    index: Int,
    modifier: Modifier = Modifier,
    content: @Composable (Int) -> Unit,
) {
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    AnimatedContent(
        targetState = index,
        modifier = modifier,
        transitionSpec = {
            val sign = if (isRtl) -1 else 1
            val dir = (if (targetState > initialState) 1 else -1) * sign
            val duration = 280
            (
                slideInHorizontally(tween(duration)) { it / 3 * dir } +
                    fadeIn(tween(duration / 2))
                ) togetherWith (
                slideOutHorizontally(tween(duration)) { -it / 3 * dir } +
                    fadeOut(tween(duration / 2))
                )
        },
        label = "segmentContent",
    ) { selected ->
        content(selected)
    }
}
