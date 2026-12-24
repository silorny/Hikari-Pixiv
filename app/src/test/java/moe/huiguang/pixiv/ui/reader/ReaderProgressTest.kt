package moe.huiguang.pixiv.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReaderProgressTest {

    @Test
    fun `stepped scroll advances at least one block on short novels`() {
        assertEquals(6, computeSteppedScrollBlock(blockCount = 20, currentBlock = 5, currentPercent = 26, deltaSteps = 1))
        assertEquals(4, computeSteppedScrollBlock(blockCount = 20, currentBlock = 5, currentPercent = 26, deltaSteps = -1))
    }

    @Test
    fun `stepped scroll uses percent granularity on long novels and escapes 100 percent`() {
        assertEquals(2, computeSteppedScrollBlock(blockCount = 200, currentBlock = 0, currentPercent = 0, deltaSteps = 1))
        // When near bottom at 100% (!canScrollForward), -1 must step above currentBlock
        assertEquals(194, computeSteppedScrollBlock(blockCount = 200, currentBlock = 195, currentPercent = 100, deltaSteps = -1))
    }

    @Test
    fun `stepped scroll clamps cleanly at start and end`() {
        assertEquals(0, computeSteppedScrollBlock(blockCount = 20, currentBlock = 0, currentPercent = 0, deltaSteps = -1))
        assertEquals(19, computeSteppedScrollBlock(blockCount = 20, currentBlock = 19, currentPercent = 100, deltaSteps = 1))
        assertEquals(0, computeSteppedScrollBlock(blockCount = 1, currentBlock = 0, currentPercent = 0, deltaSteps = 1))
    }

    @Test
    fun `relative slider step accumulates drag delta from anchor fraction without jumping`() {
        // Thumb starts at 20%; finger moves +15% of track -> lands on step 35 (not press position)
        assertEquals(35, computeRelativeSliderStep(anchorFraction = 0.20f, deltaXPx = 30f, usableWidthPx = 200f))
        // Dragging slightly left from 50% moves proportionally backward
        assertEquals(40, computeRelativeSliderStep(anchorFraction = 0.50f, deltaXPx = -20f, usableWidthPx = 200f))
        // Clamped cleanly at 0 and 100 endpoints
        assertEquals(0, computeRelativeSliderStep(anchorFraction = 0.05f, deltaXPx = -50f, usableWidthPx = 200f))
        assertEquals(100, computeRelativeSliderStep(anchorFraction = 0.90f, deltaXPx = 50f, usableWidthPx = 200f))
    }

    @Test
    fun `paged tap zones respect ltr rtl and zero width`() {
        assertEquals(PagedTapZone.PREV, resolvePagedTapZone(x = 30f, width = 100f, isRtl = false))
        assertEquals(PagedTapZone.CENTER, resolvePagedTapZone(x = 34f, width = 100f, isRtl = false))
        assertEquals(PagedTapZone.CENTER, resolvePagedTapZone(x = 66f, width = 100f, isRtl = false))
        assertEquals(PagedTapZone.NEXT, resolvePagedTapZone(x = 70f, width = 100f, isRtl = false))

        assertEquals(PagedTapZone.NEXT, resolvePagedTapZone(x = 30f, width = 100f, isRtl = true))
        assertEquals(PagedTapZone.CENTER, resolvePagedTapZone(x = 50f, width = 100f, isRtl = true))
        assertEquals(PagedTapZone.PREV, resolvePagedTapZone(x = 70f, width = 100f, isRtl = true))

        assertEquals(PagedTapZone.CENTER, resolvePagedTapZone(x = 10f, width = 0f, isRtl = false))
    }

    @Test
    fun `next paged target accumulates rapid taps and handles manual fling and bounds`() {
        // Rapid forward taps accumulate from pendingTargetPage before currentPage catches up
        assertEquals(
            2,
            computeNextPagedTarget(
                currentPage = 0,
                targetPage = 1,
                pendingTargetPage = 1,
                isScrollInProgress = true,
                pageCount = 10,
                delta = 1,
            ),
        )
        assertEquals(
            3,
            computeNextPagedTarget(
                currentPage = 0,
                targetPage = 1,
                pendingTargetPage = 2,
                isScrollInProgress = true,
                pageCount = 10,
                delta = 1,
            ),
        )

        // Rapid reverse tap mid-animation reverses relative to pendingTargetPage
        assertEquals(
            1,
            computeNextPagedTarget(
                currentPage = 0,
                targetPage = 2,
                pendingTargetPage = 2,
                isScrollInProgress = true,
                pageCount = 10,
                delta = -1,
            ),
        )

        // Manual fling settling uses pagerState.targetPage when no programmatic target is pending
        assertEquals(
            2,
            computeNextPagedTarget(
                currentPage = 0,
                targetPage = 1,
                pendingTargetPage = null,
                isScrollInProgress = true,
                pageCount = 10,
                delta = 1,
            ),
        )

        // Idle uses currentPage
        assertEquals(
            4,
            computeNextPagedTarget(
                currentPage = 3,
                targetPage = 3,
                pendingTargetPage = null,
                isScrollInProgress = false,
                pageCount = 10,
                delta = 1,
            ),
        )

        // Bounds, single-page novel, and zero delta return null
        assertNull(
            computeNextPagedTarget(
                currentPage = 0,
                targetPage = 0,
                pendingTargetPage = null,
                isScrollInProgress = false,
                pageCount = 10,
                delta = -1,
            ),
        )
        assertNull(
            computeNextPagedTarget(
                currentPage = 9,
                targetPage = 9,
                pendingTargetPage = null,
                isScrollInProgress = false,
                pageCount = 10,
                delta = 1,
            ),
        )
        assertNull(
            computeNextPagedTarget(
                currentPage = 0,
                targetPage = 0,
                pendingTargetPage = 9,
                isScrollInProgress = true,
                pageCount = 10,
                delta = 1,
            ),
        )
        assertNull(
            computeNextPagedTarget(
                currentPage = 0,
                targetPage = 0,
                pendingTargetPage = null,
                isScrollInProgress = false,
                pageCount = 1,
                delta = 1,
            ),
        )
        assertNull(
            computeNextPagedTarget(
                currentPage = 2,
                targetPage = 2,
                pendingTargetPage = null,
                isScrollInProgress = false,
                pageCount = 10,
                delta = 0,
            ),
        )
    }

    @Test
    fun `paragraph wave extra offset preserves gap and respects direction and rtl`() {
        // Resting at 0 or completed at -1 yields zero extra offset
        assertEquals(0f, computeParagraphWaveExtraOffsetPx(0f, 0.5f, 1000f, waveDirection = 1f, isRtl = false), 0.001f)
        assertEquals(0f, computeParagraphWaveExtraOffsetPx(-1f, 0.5f, 1000f, waveDirection = 1f, isRtl = false), 0.001f)

        // Middle slice tracks finger 1:1 with zero extra offset
        assertEquals(0f, computeParagraphWaveExtraOffsetPx(-0.4f, 0.5f, 1000f, waveDirection = 1f, isRtl = false), 0.001f)

        // Forward turn mid-transition: top leads (negative), bottom trails (positive)
        val topOut = computeParagraphWaveExtraOffsetPx(-0.4f, 0f, 1000f, waveDirection = 1f, isRtl = false)
        val botOut = computeParagraphWaveExtraOffsetPx(-0.4f, 1f, 1000f, waveDirection = 1f, isRtl = false)
        org.junit.Assert.assertTrue("expected topOut < botOut, got $topOut vs $botOut", topOut < botOut)

        // Outgoing (-0.4) and incoming (+0.6) at identical vertical fraction share exact extra offset
        val topIn = computeParagraphWaveExtraOffsetPx(0.6f, 0f, 1000f, waveDirection = 1f, isRtl = false)
        assertEquals(topOut, topIn, 0.001f)

        // Zero dead zone: even at a tiny forward drag (-0.1), bottom slice moves strictly forward (extraOffset < 100px)
        val smallDragBot = computeParagraphWaveExtraOffsetPx(-0.1f, 1f, 1000f, waveDirection = 1f, isRtl = false)
        org.junit.Assert.assertTrue("expected smallDragBot < 100f, got $smallDragBot", smallDragBot < 100f)

        // RTL mirrors the offset sign
        val topOutRtl = computeParagraphWaveExtraOffsetPx(-0.4f, 0f, 1000f, waveDirection = 1f, isRtl = true)
        assertEquals(-topOut, topOutRtl, 0.001f)

        // Backward turn reverses lead direction relative to forward turn at same u
        val topBack = computeParagraphWaveExtraOffsetPx(-0.4f, 0f, 1000f, waveDirection = -1f, isRtl = false)
        val botBack = computeParagraphWaveExtraOffsetPx(-0.4f, 1f, 1000f, waveDirection = -1f, isRtl = false)
        org.junit.Assert.assertTrue("expected topBack > botBack, got $topBack vs $botBack", topBack > botBack)
    }

    @Test
    fun `cover shadow tracks sliding top page edge in ltr and rtl`() {
        // LTR: top page occupies [0 .. pageOffset * width], shadow extends right from trailing edge
        assertEquals(800f, computeCoverShadowStartX(pageOffset = 0.8f, pageWidthPx = 1000f, shadowWidthPx = 60f, isRtl = false), 0.001f)
        assertEquals(200f, computeCoverShadowStartX(pageOffset = 0.2f, pageWidthPx = 1000f, shadowWidthPx = 60f, isRtl = false), 0.001f)

        // RTL: top page occupies [(1 - pageOffset) * width .. width], shadow extends left from trailing edge
        assertEquals(140f, computeCoverShadowStartX(pageOffset = 0.8f, pageWidthPx = 1000f, shadowWidthPx = 60f, isRtl = true), 0.001f)
        assertEquals(740f, computeCoverShadowStartX(pageOffset = 0.2f, pageWidthPx = 1000f, shadowWidthPx = 60f, isRtl = true), 0.001f)
    }
}
