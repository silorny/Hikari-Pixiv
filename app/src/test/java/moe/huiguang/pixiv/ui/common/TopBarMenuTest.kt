/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TopBarMenuTest {

    @Test
    fun `portrait phone allows tall menu below top bar without colliding with bottom margin`() {
        val density = 3
        val windowHeight = 932 * density
        val anchorBottom = (48 + 52) * density
        val offsetY = 8 * density
        val couiMargin = 48 * density
        val maxHeight = computeTopBarMenuMaxHeightPx(
            windowHeightPx = windowHeight,
            anchorBottomPx = anchorBottom,
            offsetYPx = offsetY,
            navBottomPx = 24 * density,
            couiVerticalMarginPx = couiMargin,
            extraBottomGapPx = 16 * density,
            safetyPx = 2 * density,
            minHeightPx = 120 * density,
        )
        assertTrue(anchorBottom + offsetY + maxHeight <= windowHeight - couiMargin)
        assertEquals((932 - 50 - 108) * density, maxHeight)
    }

    @Test
    fun `landscape 428dp phone clamps height so candidate 0 stays below anchor`() {
        val density = 3
        val windowHeight = 428 * density
        val anchorBottom = (34 + 52) * density
        val offsetY = 8 * density
        val couiMargin = 48 * density
        val maxHeight = computeTopBarMenuMaxHeightPx(
            windowHeightPx = windowHeight,
            anchorBottomPx = anchorBottom,
            offsetYPx = offsetY,
            navBottomPx = 16 * density,
            couiVerticalMarginPx = couiMargin,
            extraBottomGapPx = 16 * density,
            safetyPx = 2 * density,
            minHeightPx = 120 * density,
        )
        assertTrue(anchorBottom + offsetY + maxHeight <= windowHeight - couiMargin)
        assertEquals((428 - 50 - 94) * density, maxHeight)
    }

    @Test
    fun `compact 360dp landscape clamps menu height cleanly`() {
        val density = 3
        val windowHeight = 360 * density
        val anchorBottom = (28 + 52) * density
        val offsetY = 8 * density
        val couiMargin = 48 * density
        val maxHeight = computeTopBarMenuMaxHeightPx(
            windowHeightPx = windowHeight,
            anchorBottomPx = anchorBottom,
            offsetYPx = offsetY,
            navBottomPx = 0,
            couiVerticalMarginPx = couiMargin,
            extraBottomGapPx = 16 * density,
            safetyPx = 2 * density,
            minHeightPx = 120 * density,
        )
        assertTrue(anchorBottom + offsetY + maxHeight <= windowHeight - couiMargin)
        assertEquals((360 - 50 - 88) * density, maxHeight)
    }

    @Test
    fun `tall navigation bar increases bottom clearance above COUI default margin`() {
        val density = 3
        val windowHeight = 800 * density
        val anchorBottom = (40 + 52) * density
        val offsetY = 8 * density
        val couiMargin = 48 * density
        val navBottom = 56 * density
        val extraGap = 16 * density
        val maxHeight = computeTopBarMenuMaxHeightPx(
            windowHeightPx = windowHeight,
            anchorBottomPx = anchorBottom,
            offsetYPx = offsetY,
            navBottomPx = navBottom,
            couiVerticalMarginPx = couiMargin,
            extraBottomGapPx = extraGap,
            safetyPx = 2 * density,
            minHeightPx = 120 * density,
        )
        assertTrue(anchorBottom + offsetY + maxHeight <= windowHeight - navBottom - extraGap)
        assertEquals((800 - 74 - 100) * density, maxHeight)
    }
}
