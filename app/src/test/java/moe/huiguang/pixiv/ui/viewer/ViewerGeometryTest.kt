package moe.huiguang.pixiv.ui.viewer

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewerGeometryTest {

    @Test
    fun `fittedImageSize respects ContentScale Fit for landscape and portrait`() {
        val container = IntSize(1000, 2000)

        // Wide landscape image fits width, leaves vertical letterbox
        val wide = fittedImageSize(container, IntSize(2000, 1000))
        assertEquals(1000f, wide.width, 0.5f)
        assertEquals(500f, wide.height, 0.5f)

        // Ultra-tall portrait image fits height, leaves horizontal pillarbox
        val tall = fittedImageSize(container, IntSize(500, 2000))
        assertEquals(500f, tall.width, 0.5f)
        assertEquals(2000f, tall.height, 0.5f)
    }

    @Test
    fun `clampZoomOffset prevents panning into letterbox void`() {
        val container = IntSize(1000, 2000)
        val wide = IntSize(2000, 1000) // fitted is 1000 x 500

        // At 2.5x zoom: fitted * 2.5 = 2500 x 1250 -> height still < 2000, so maxY must stay 0
        val clamped = clampZoomOffset(
            offset = Offset(2000f, 500f),
            scale = 2.5f,
            container = container,
            image = wide,
        )
        assertEquals(750f, clamped.x, 0.5f)
        assertEquals(0f, clamped.y, 0.5f)
    }

    @Test
    fun `doubleTapTargetOffset shifts toward tapped corner within bounds`() {
        val container = IntSize(1000, 2000)
        val image = IntSize(1000, 2000)

        val topLeftOffset = doubleTapTargetOffset(
            tap = Offset(100f, 200f),
            targetScale = 2.5f,
            container = container,
            image = image,
        )
        // Tapping top-left should shift image down-right (positive X, positive Y), clamped to max (750, 1500)
        assertEquals(600f, topLeftOffset.x, 0.5f)
        assertEquals(1200f, topLeftOffset.y, 0.5f)
    }

    @Test
    fun `nextDoubleTapZoomScale cycles normal to mid to max then back to normal`() {
        val stage1 = nextDoubleTapZoomScale(1f)
        assertEquals(2.0f, stage1, 0.01f)

        val stage2 = nextDoubleTapZoomScale(stage1)
        assertEquals(3.5f, stage2, 0.01f)

        val reset = nextDoubleTapZoomScale(stage2)
        assertEquals(1f, reset, 0.01f)
    }

    @Test
    fun `doubleTapTargetOffset refines focus from stage1 to stage2`() {
        val container = IntSize(1000, 2000)
        val image = IntSize(1000, 2000)

        val stage1Offset = doubleTapTargetOffset(
            tap = Offset(500f, 1000f),
            targetScale = 2.0f,
            container = container,
            image = image,
        )
        assertEquals(0f, stage1Offset.x, 0.5f)
        assertEquals(0f, stage1Offset.y, 0.5f)

        val stage2Offset = doubleTapTargetOffset(
            tap = Offset(350f, 700f),
            targetScale = 3.5f,
            container = container,
            image = image,
            currentScale = 2.0f,
            currentOffset = stage1Offset,
        )
        assertEquals(112.5f, stage2Offset.x, 0.5f)
        assertEquals(225f, stage2Offset.y, 0.5f)
    }

    @Test
    fun `pickCenteredVerticalPage picks item closest to viewport center`() {
        val selected = pickCenteredVerticalPage(
            viewportStart = 0,
            viewportEnd = 1600,
            items = listOf(
                0 to (-900 to 1000), // center -400 -> distance 1200
                1 to (100 to 1200),  // center 700  -> distance 100
                2 to (1300 to 1000), // center 1800 -> distance 1000
            ),
            fallback = 0,
        )
        assertEquals(1, selected)
    }

    @Test
    fun `computeVerticalJumpTarget jumps to requested tall page instead of resetting to page 0`() {
        // Tall portrait comic pages where (viewportH - targetH) / 2 < topPaddingPx
        val step = computeVerticalJumpTarget(
            target = 5,
            viewportHeightPx = 1600,
            topPaddingPx = 180,
            gapPx = 16,
        ) { 1400 }
        assertEquals(VerticalJumpTarget(index = 5, scrollOffsetPx = 0), step)
    }

    @Test
    fun `computeVerticalJumpTarget centers shorter landscape pages using previous anchor`() {
        val step = computeVerticalJumpTarget(
            target = 3,
            viewportHeightPx = 1600,
            topPaddingPx = 180,
            gapPx = 16,
        ) { 500 }
        // desiredTargetTop = (1600 - 500) / 2 = 550; extra = 550 - 180 = 370; span(2) = 516
        assertEquals(VerticalJumpTarget(index = 2, scrollOffsetPx = 516 - 370), step)
    }

    @Test
    fun `viewerSpinnerArc wraps seamlessly at cycle boundaries without angle jump`() {
        val (start0, sweep0) = viewerSpinnerArc(0f)
        val (startMidBefore, sweepMidBefore) = viewerSpinnerArc(0.4999f)
        val (startMidAfter, sweepMidAfter) = viewerSpinnerArc(0.5001f)
        val (start1, sweep1) = viewerSpinnerArc(1f)

        val wrapDelta = ((start1 - start0) % 360f + 360f) % 360f
        assertEquals(0f, wrapDelta, 0.01f)
        assertEquals(sweep0, sweep1, 0.01f)
        assertEquals(startMidBefore, startMidAfter, 0.25f)
        assertEquals(sweepMidBefore, sweepMidAfter, 0.25f)
    }

    @Test
    fun `pull-to-dismiss scale and backdrop alpha decay smoothly for downward drag`() {
        assertEquals(1f, computePullToDismissScale(0f, 2000f), 0.001f)
        assertEquals(1f, computePullToDismissBackdropAlpha(0f, 2000f), 0.001f)

        val midScale = computePullToDismissScale(500f, 2000f)
        val midAlpha = computePullToDismissBackdropAlpha(500f, 2000f)
        assertTrue(midScale in 0.62f..0.99f)
        assertTrue(midAlpha in 0.1f..0.9f)

        assertEquals(0.62f, computePullToDismissScale(4000f, 2000f), 0.001f)
        assertEquals(0f, computePullToDismissBackdropAlpha(4000f, 2000f), 0.001f)
    }

    @Test
    fun `shouldCommitPullToDismiss triggers on distance or fast downward flick`() {
        assertFalse(shouldCommitPullToDismiss(80f, 100f, 220f, 1200f))
        assertTrue(shouldCommitPullToDismiss(240f, 50f, 220f, 1200f))
        assertTrue(shouldCommitPullToDismiss(90f, 1500f, 220f, 1200f))
    }

    @Test
    fun `computeLandingSpec fits tall portrait cleanly inside Detail cover without overflow`() {
        // Viewer 1000x2000 with tall portrait 500x2000 -> fitted is 500x2000.
        // Detail cover box is 600x900 (clamped height) with ContentScale.Fit (isCrop = false).
        val landing = computeLandingSpec(
            wholeLeft = 200f,
            wholeTop = 200f,
            wholeRight = 800f,
            wholeBottom = 1100f,
            visibleLeft = 200f,
            visibleTop = 200f,
            visibleRight = 800f,
            visibleBottom = 1100f,
            cornerRadiusPx = 40f,
            isCrop = false,
            container = IntSize(1000, 2000),
            image = IntSize(500, 2000),
        )
        // minOf(600/500, 900/2000) = 0.45 -> fits height inside 900px cover box
        assertEquals(0f, landing.translationX, 0.5f)
        assertEquals(-350f, landing.translationY, 0.5f)
        assertEquals(0.45f, landing.scale, 0.01f)
        assertEquals(40f, landing.cornerRadiusPx, 0.01f)
    }

    @Test
    fun `computeLandingSpec crops immersive waterfall card and intersects visible bounds`() {
        // Viewer 1000x2000 with wide image 2000x1000 -> fitted is 1000x500.
        // Card image box is 400x500 partially scrolled above viewport top (visibleTop = 120).
        val landing = computeLandingSpec(
            wholeLeft = 50f,
            wholeTop = 0f,
            wholeRight = 450f,
            wholeBottom = 500f,
            visibleLeft = 50f,
            visibleTop = 120f,
            visibleRight = 450f,
            visibleBottom = 500f,
            cornerRadiusPx = 28f,
            isCrop = true,
            container = IntSize(1000, 2000),
            image = IntSize(2000, 1000),
        )
        // maxOf(400/1000, 500/500) = 1.0 -> fills card slot edge-to-edge
        assertEquals(-250f, landing.translationX, 0.5f)
        assertEquals(-750f, landing.translationY, 0.5f)
        assertEquals(1.0f, landing.scale, 0.01f)
        assertEquals(120f, landing.clipTop, 0.5f)
        assertEquals(500f, landing.clipBottom, 0.5f)
    }

    @Test
    fun `transformedFittedRect tracks pull translation and scale`() {
        val rect = transformedFittedRect(
            container = IntSize(1000, 2000),
            image = IntSize(1000, 1000),
            offset = Offset(0f, 200f),
            scale = 0.8f,
        )
        assertEquals(100f, rect.left, 0.5f)
        assertEquals(800f, rect.top, 0.5f)
        assertEquals(900f, rect.right, 0.5f)
        assertEquals(1600f, rect.bottom, 0.5f)
    }

    @Test
    fun `focalPinchOffset zooms around pinch centroid`() {
        val next = focalPinchOffset(
            centroid = Offset(200f, 400f),
            pan = Offset.Zero,
            currentScale = 1f,
            nextScale = 2f,
            currentOffset = Offset.Zero,
            container = IntSize(1000, 2000),
            image = IntSize(1000, 2000),
        )
        // Pinching left-upper corner shifts image right-down so that point stays under fingers.
        assertEquals(300f, next.x, 0.5f)
        assertEquals(600f, next.y, 0.5f)
    }

    @Test
    fun `clampPullReleaseVelocity caps extreme fling spikes while preserving direction`() {
        val clamped = clampPullReleaseVelocity(Offset(-5000f, 9000f))
        assertEquals(-2800f, clamped.x, 0.01f)
        assertEquals(3600f, clamped.y, 0.01f)

        val upward = clampPullReleaseVelocity(Offset(600f, -4500f))
        assertEquals(600f, upward.x, 0.01f)
        assertEquals(-2400f, upward.y, 0.01f)
    }

    @Test
    fun `computeLandingSpec targets 64dp square list thumbnail with Crop scale`() {
        // Container 1272x2772, tall portrait 1000x2000 -> fitted is 1272x2544.
        // History 64dp (~192px) square thumbnail at left-top (80, 420)-(272, 612).
        val landing = computeLandingSpec(
            wholeLeft = 80f,
            wholeTop = 420f,
            wholeRight = 272f,
            wholeBottom = 612f,
            visibleLeft = 80f,
            visibleTop = 420f,
            visibleRight = 272f,
            visibleBottom = 612f,
            cornerRadiusPx = 36f,
            isCrop = true,
            container = IntSize(1272, 2772),
            image = IntSize(1000, 2000),
        )
        // maxOf(192/1272, 192/2544) = 192/1272 ~= 0.1509 -> fills thumbnail width cleanly
        assertEquals(176f - 636f, landing.translationX, 0.5f)
        assertEquals(516f - 1386f, landing.translationY, 0.5f)
        assertEquals(192f / 1272f, landing.scale, 0.005f)
        assertEquals(36f, landing.cornerRadiusPx, 0.01f)
    }

    @Test
    fun `computeParallelLandingFrame tracks scrolling target smoothly and fades backdrop early`() {
        val base = PullLandingSpec(
            translationX = -200f,
            translationY = -300f,
            scale = 0.25f,
            clipLeft = 100f,
            clipTop = 200f,
            clipRight = 400f,
            clipBottom = 600f,
            cornerRadiusPx = 36f,
        )
        // Host scrolled up by 240px during flight.
        val live = base.copy(
            translationY = -540f,
            clipTop = -40f,
            clipBottom = 360f,
        )
        val startClip = Rect(0f, 100f, 1000f, 2100f)

        val f0 = computeParallelLandingFrame(
            animatedOffset = Offset(10f, 180f),
            progress = 0f,
            startScale = 0.85f,
            startClip = startClip,
            startCornerRadiusPx = 18f,
            startBackdropAlpha = 0.7f,
            baseSpec = base,
            liveSpec = live,
        )
        assertEquals(10f, f0.offset.x, 0.01f)
        assertEquals(180f, f0.offset.y, 0.01f)
        assertEquals(0.85f, f0.scale, 0.001f)
        assertEquals(startClip, f0.clipRect)
        assertEquals(0.7f, f0.backdropAlpha, 0.001f)

        val fMid = computeParallelLandingFrame(
            animatedOffset = Offset(-95f, -60f),
            progress = 0.5f,
            startScale = 0.85f,
            startClip = startClip,
            startCornerRadiusPx = 18f,
            startBackdropAlpha = 0.7f,
            baseSpec = base,
            liveSpec = live,
        )
        // Halfway scroll delta (-240 * 0.5 = -120) is blended onto animatedOffset.y.
        assertEquals(-180f, fMid.offset.y, 0.01f)
        assertEquals(0.55f, fMid.scale, 0.001f)
        assertEquals(27f, fMid.cornerRadiusPx, 0.01f)
        assertEquals(0.7f * (1f - 0.675f), fMid.backdropAlpha, 0.005f)

        val fEnd = computeParallelLandingFrame(
            animatedOffset = Offset(-200f, -300f),
            progress = 1f,
            startScale = 0.85f,
            startClip = startClip,
            startCornerRadiusPx = 18f,
            startBackdropAlpha = 0.7f,
            baseSpec = base,
            liveSpec = live,
        )
        assertEquals(-200f, fEnd.offset.x, 0.01f)
        assertEquals(-540f, fEnd.offset.y, 0.01f)
        assertEquals(0.25f, fEnd.scale, 0.001f)
        assertEquals(Rect(100f, -40f, 400f, 360f), fEnd.clipRect)
        assertEquals(0f, fEnd.backdropAlpha, 0.001f)
    }

    @Test
    fun `shouldGrabReboundingPull accepts quick vertical grabs without hijacking horizontal swipes`() {
        val slop = 24f
        assertTrue(shouldGrabReboundingPull(Offset(0f, 12f), slop))
        assertTrue(shouldGrabReboundingPull(Offset(10f, 12f), slop))
        assertTrue(shouldGrabReboundingPull(Offset(6f, -12f), slop))
        assertFalse(shouldGrabReboundingPull(Offset(0f, 5f), slop))
        assertFalse(shouldGrabReboundingPull(Offset(30f, -12f), slop))
        assertFalse(shouldGrabReboundingPull(Offset(30f, 0f), slop))
    }

    @Test
    fun `computeLandingTopBarReveal fades smoothly from occluded drag to full bar`() {
        // Heavily occluded (startClipTop near 0) and dark scrim still mostly opaque (0.85)
        val occludedStart = computeLandingTopBarReveal(
            progress = 0f,
            startBackdropAlpha = 0.85f,
            startClipTop = 0f,
            topBarBottomPx = 280f,
        )
        val occludedMid = computeLandingTopBarReveal(
            progress = 0.45f,
            startBackdropAlpha = 0.85f,
            startClipTop = 0f,
            topBarBottomPx = 280f,
        )
        val occludedEnd = computeLandingTopBarReveal(
            progress = 0.9f,
            startBackdropAlpha = 0.85f,
            startClipTop = 0f,
            topBarBottomPx = 280f,
        )
        assertEquals(0f, occludedStart, 0.001f)
        assertTrue(occludedMid in 0.4f..0.6f)
        assertEquals(1f, occludedEnd, 0.001f)

        // Already dragged far below top bar with transparent scrim -> stays visible without flicker
        val clearStart = computeLandingTopBarReveal(
            progress = 0f,
            startBackdropAlpha = 0.05f,
            startClipTop = 520f,
            topBarBottomPx = 280f,
        )
        assertEquals(0.95f, clearStart, 0.001f)

        // When top bar was displaced off-screen during viewer open, always reveal smoothly from 0f
        val hiddenStart = computeLandingTopBarReveal(
            progress = 0f,
            startBackdropAlpha = 0.05f,
            startClipTop = 520f,
            topBarBottomPx = 280f,
            topBarWasHidden = true,
        )
        val hiddenMid = computeLandingTopBarReveal(
            progress = 0.46f,
            startBackdropAlpha = 0.05f,
            startClipTop = 520f,
            topBarBottomPx = 280f,
            topBarWasHidden = true,
        )
        val hiddenEnd = computeLandingTopBarReveal(
            progress = 0.9f,
            startBackdropAlpha = 0.05f,
            startClipTop = 520f,
            topBarBottomPx = 280f,
            topBarWasHidden = true,
        )
        assertEquals(0f, hiddenStart, 0.001f)
        assertTrue(hiddenMid in 0.4f..0.6f)
        assertEquals(1f, hiddenEnd, 0.001f)
    }

    @Test
    fun `computeLandingBottomBarReveal increases monotonically with progress`() {
        val b0 = computeLandingBottomBarReveal(0f, startBackdropAlpha = 0.7f)
        val bMid = computeLandingBottomBarReveal(0.46f, startBackdropAlpha = 0.7f)
        val bEnd = computeLandingBottomBarReveal(0.9f, startBackdropAlpha = 0.7f)
        assertEquals(0.3f, b0, 0.001f)
        assertTrue(bMid > b0 && bMid < bEnd)
        assertEquals(1f, bEnd, 0.001f)

        val h0 = computeLandingBottomBarReveal(0f, startBackdropAlpha = 0.05f, bottomBarWasHidden = true)
        val hEnd = computeLandingBottomBarReveal(0.9f, startBackdropAlpha = 0.05f, bottomBarWasHidden = true)
        assertEquals(0f, h0, 0.001f)
        assertEquals(1f, hEnd, 0.001f)
    }
}
