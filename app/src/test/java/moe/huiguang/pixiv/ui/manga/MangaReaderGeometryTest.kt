package moe.huiguang.pixiv.ui.manga

import moe.huiguang.pixiv.data.store.MangaReadingMode
import org.junit.Assert.assertEquals
import org.junit.Test

class MangaReaderGeometryTest {

    @Test
    fun `buildMangaSpreads returns single pages when doublePage disabled`() {
        val spreads = buildMangaSpreads(pageCount = 4, doublePage = false, coverSolo = true)
        assertEquals(
            listOf(
                MangaSpread(listOf(0)),
                MangaSpread(listOf(1)),
                MangaSpread(listOf(2)),
                MangaSpread(listOf(3)),
            ),
            spreads,
        )
    }

    @Test
    fun `buildMangaSpreads pairs spreads with solo cover`() {
        val spreads = buildMangaSpreads(pageCount = 6, doublePage = true, coverSolo = true)
        assertEquals(
            listOf(
                MangaSpread(listOf(0)),
                MangaSpread(listOf(1, 2)),
                MangaSpread(listOf(3, 4)),
                MangaSpread(listOf(5)),
            ),
            spreads,
        )
    }

    @Test
    fun `buildMangaSpreads pairs from page zero when coverSolo disabled`() {
        val spreads = buildMangaSpreads(pageCount = 5, doublePage = true, coverSolo = false)
        assertEquals(
            listOf(
                MangaSpread(listOf(0, 1)),
                MangaSpread(listOf(2, 3)),
                MangaSpread(listOf(4)),
            ),
            spreads,
        )
    }

    @Test
    fun `spreadIndexForPage locates pages inside spreads`() {
        val spreads = buildMangaSpreads(pageCount = 6, doublePage = true, coverSolo = true)
        assertEquals(0, spreadIndexForPage(spreads, 0))
        assertEquals(1, spreadIndexForPage(spreads, 1))
        assertEquals(1, spreadIndexForPage(spreads, 2))
        assertEquals(2, spreadIndexForPage(spreads, 4))
        assertEquals(3, spreadIndexForPage(spreads, 5))
    }

    @Test
    fun `resolveMangaTapAction mirrors RTL and LTR and guards vertical or disabled modes`() {
        assertEquals(
            MangaTapAction.NEXT,
            resolveMangaTapAction(100f, 1000f, MangaReadingMode.RTL_PAGER, tapToTurn = true),
        )
        assertEquals(
            MangaTapAction.PREV,
            resolveMangaTapAction(900f, 1000f, MangaReadingMode.RTL_PAGER, tapToTurn = true),
        )
        assertEquals(
            MangaTapAction.PREV,
            resolveMangaTapAction(100f, 1000f, MangaReadingMode.LTR_PAGER, tapToTurn = true),
        )
        assertEquals(
            MangaTapAction.NEXT,
            resolveMangaTapAction(900f, 1000f, MangaReadingMode.LTR_PAGER, tapToTurn = true),
        )
        assertEquals(
            MangaTapAction.TOGGLE_CHROME,
            resolveMangaTapAction(500f, 1000f, MangaReadingMode.RTL_PAGER, tapToTurn = true),
        )
        assertEquals(
            MangaTapAction.TOGGLE_CHROME,
            resolveMangaTapAction(100f, 1000f, MangaReadingMode.VERTICAL_STRIP, tapToTurn = true),
        )
        assertEquals(
            MangaTapAction.TOGGLE_CHROME,
            resolveMangaTapAction(100f, 1000f, MangaReadingMode.RTL_PAGER, tapToTurn = false),
        )
    }

    @Test
    fun `clampStripZoomPan keeps zoomed vertical strip bound to viewport edges`() {
        assertEquals(0f, clampStripZoomPan(200f, 1f, 1000f), 0.01f)
        assertEquals(500f, clampStripZoomPan(900f, 2f, 1000f), 0.01f)
        assertEquals(-500f, clampStripZoomPan(-900f, 2f, 1000f), 0.01f)
        assertEquals(250f, clampStripZoomPan(250f, 2f, 1000f), 0.01f)
    }

    @Test
    fun `scrubber helpers round-trip cleanly for LTR and RTL reading modes`() {
        assertEquals(0f, pageToScrubberValue(0, 10, isRtl = false), 0.01f)
        assertEquals(9f, pageToScrubberValue(0, 10, isRtl = true), 0.01f)
        assertEquals(2f, pageToScrubberValue(7, 10, isRtl = true), 0.01f)

        assertEquals(0, resolveScrubberPage(9f, 10, isRtl = true))
        assertEquals(9, resolveScrubberPage(0f, 10, isRtl = true))
        assertEquals(7, resolveScrubberPage(2f, 10, isRtl = true))
        assertEquals(3, resolveScrubberPage(3f, 10, isRtl = false))
    }

    @Test
    fun `mangaSliderSteps yields exact page stops for COUI Slider`() {
        assertEquals(0, mangaSliderSteps(0))
        assertEquals(0, mangaSliderSteps(1))
        assertEquals(0, mangaSliderSteps(2))
        assertEquals(1, mangaSliderSteps(3))
        assertEquals(23, mangaSliderSteps(25))
    }

    @Test
    fun `side buttons mirror RTL vs LTR and clamp page boundaries`() {
        assertEquals(1, resolveMangaSideButtonDelta(isLeftButton = true, mode = MangaReadingMode.RTL_PAGER))
        assertEquals(-1, resolveMangaSideButtonDelta(isLeftButton = false, mode = MangaReadingMode.RTL_PAGER))
        assertEquals(-1, resolveMangaSideButtonDelta(isLeftButton = true, mode = MangaReadingMode.LTR_PAGER))
        assertEquals(1, resolveMangaSideButtonDelta(isLeftButton = false, mode = MangaReadingMode.LTR_PAGER))
        assertEquals(-1, resolveMangaSideButtonDelta(isLeftButton = true, mode = MangaReadingMode.VERTICAL_STRIP))
        assertEquals(1, resolveMangaSideButtonDelta(isLeftButton = false, mode = MangaReadingMode.VERTICAL_STRIP))

        assertEquals(false, canStepMangaDirection(currentPage = 0, pageCount = 1, delta = 1))
        assertEquals(false, canStepMangaDirection(currentPage = 0, pageCount = 5, delta = -1))
        assertEquals(true, canStepMangaDirection(currentPage = 0, pageCount = 5, delta = 1))
        assertEquals(true, canStepMangaDirection(currentPage = 2, pageCount = 5, delta = -1))
        assertEquals(false, canStepMangaDirection(currentPage = 4, pageCount = 5, delta = 1))
    }

    @Test
    fun `computeMangaStripScrubPosition maps fractional pages to continuous pixel offsets`() {
        val heights = listOf(1000, 1200, 800, 1500)
        assertEquals(0 to 0, computeMangaStripScrubPosition(0f, 1) { 1000 })
        assertEquals(0 to 0, computeMangaStripScrubPosition(-1f, heights.size) { heights[it] })
        assertEquals(2 to 280, computeMangaStripScrubPosition(2.35f, heights.size) { heights[it] })
        assertEquals(3 to 0, computeMangaStripScrubPosition(3f, heights.size) { heights[it] })
        assertEquals(3 to 0, computeMangaStripScrubPosition(9f, heights.size) { heights[it] })
        assertEquals(1 to 0, computeMangaStripScrubPosition(1.5f, heights.size) { 0 })
    }

    @Test
    fun `computeMangaPagerScrubPosition maps single and double spreads continuously`() {
        val singleSpreads = buildMangaSpreads(pageCount = 5, doublePage = false, coverSolo = true)
        assertEquals(0 to 0f, computeMangaPagerScrubPosition(0f, listOf(MangaSpread(listOf(0)))))
        assertEquals(0 to 0f, computeMangaPagerScrubPosition(0f, singleSpreads))
        assertEquals(4 to 0f, computeMangaPagerScrubPosition(4f, singleSpreads))

        val (midIdx, midOff) = computeMangaPagerScrubPosition(1.3f, singleSpreads)
        assertEquals(1, midIdx)
        assertEquals(0.3f, midOff, 0.001f)

        val (nearNextIdx, nearNextOff) = computeMangaPagerScrubPosition(1.75f, singleSpreads)
        assertEquals(2, nearNextIdx)
        assertEquals(-0.25f, nearNextOff, 0.001f)

        // Halfway boundary stays safely clamped within [-0.49f, 0.49f]
        val (_, halfOff) = computeMangaPagerScrubPosition(1.5f, singleSpreads)
        assertEquals(true, halfOff in -0.49f..0.49f)

        // Double-page spreads with solo cover: pages [0], [1,2], [3,4], [5] -> 4 spreads
        val doubleSpreads = buildMangaSpreads(pageCount = 6, doublePage = true, coverSolo = true)
        assertEquals(0 to 0f, computeMangaPagerScrubPosition(0f, doubleSpreads))
        assertEquals(3 to 0f, computeMangaPagerScrubPosition(5f, doubleSpreads))
        var prevExact = -1f
        for (step in 0..20) {
            val raw = step / 4f
            val (idx, off) = computeMangaPagerScrubPosition(raw, doubleSpreads)
            assertEquals(true, idx in doubleSpreads.indices)
            assertEquals(true, off in -0.49f..0.49f)
            val exact = idx + off
            assertEquals(true, exact >= prevExact - 0.001f)
            prevExact = exact
        }
    }

    @Test
    fun `computeContinuousStripProgress tracks boundaries and fractional scroll`() {
        assertEquals(0f, computeContinuousStripProgress(0, 0, 1000, 1, false, false), 0.001f)
        assertEquals(0f, computeContinuousStripProgress(1, 300, 1000, 10, false, true), 0.001f)
        assertEquals(9f, computeContinuousStripProgress(7, 400, 1000, 10, true, false), 0.001f)
        assertEquals(2.4f, computeContinuousStripProgress(2, 400, 1000, 10, true, true), 0.001f)
        assertEquals(2f, computeContinuousStripProgress(2, 400, 0, 10, true, true), 0.001f)
        // Non-scrollable 2-page vertical strip preserves logical fallback page
        assertEquals(0f, computeContinuousStripProgress(0, 0, 600, 2, false, false, fallbackPage = 0), 0.001f)
        assertEquals(1f, computeContinuousStripProgress(0, 0, 600, 2, false, false, fallbackPage = 1), 0.001f)
        assertEquals(1f, computeContinuousStripProgress(0, 0, 600, 2, false, false, fallbackPage = 5), 0.001f)
    }

    @Test
    fun `computeContinuousPagerProgress tracks single and double spreads smoothly`() {
        val singles = buildMangaSpreads(5, doublePage = false, coverSolo = true)
        assertEquals(0f, computeContinuousPagerProgress(0, 0f, singles, 5), 0.001f)
        assertEquals(2.35f, computeContinuousPagerProgress(2, 0.35f, singles, 5), 0.001f)
        assertEquals(2.65f, computeContinuousPagerProgress(3, -0.35f, singles, 5), 0.001f)
        assertEquals(4f, computeContinuousPagerProgress(4, 0f, singles, 5), 0.001f)

        val doubles = buildMangaSpreads(6, doublePage = true, coverSolo = true) // 4 spreads
        assertEquals(2.5f, computeContinuousPagerProgress(1, 0.5f, doubles, 6), 0.001f)
    }

    @Test
    fun `resolveMangaTapStepPage rounds directly to nearest step for LTR and RTL`() {
        assertEquals(0, resolveMangaTapStepPage(50f, 100f, 10f, 1, isRtl = false))
        assertEquals(0, resolveMangaTapStepPage(0f, 100f, 10f, 5, isRtl = false))
        assertEquals(4, resolveMangaTapStepPage(100f, 100f, 10f, 5, isRtl = false))
        assertEquals(2, resolveMangaTapStepPage(50f, 100f, 10f, 5, isRtl = false))
        assertEquals(1, resolveMangaTapStepPage(32f, 100f, 10f, 5, isRtl = false))
        // RTL reverses left <-> right
        assertEquals(4, resolveMangaTapStepPage(10f, 100f, 10f, 5, isRtl = true))
        assertEquals(0, resolveMangaTapStepPage(90f, 100f, 10f, 5, isRtl = true))
        assertEquals(3, resolveMangaTapStepPage(32f, 100f, 10f, 5, isRtl = true))
    }

    @Test
    fun `resolveMangaBottomIndicatorPaddingDp clears low-slung gesture bars and standard nav`() {
        // ColorOS low-slung gesture bar: navigationBars ~1px, mandatorySystemGestures ~32dp
        assertEquals(31.9f, resolveMangaBottomIndicatorPaddingDp(0.34f, 31.9f), 0.01f)
        // Standard Android gesture bar
        assertEquals(32f, resolveMangaBottomIndicatorPaddingDp(24f, 32f), 0.01f)
        // Tall gesture bar
        assertEquals(36f, resolveMangaBottomIndicatorPaddingDp(28f, 32f), 0.01f)
        // 3-button navigation bar
        assertEquals(56f, resolveMangaBottomIndicatorPaddingDp(48f, 48f), 0.01f)
        // Zero insets fallback
        assertEquals(26f, resolveMangaBottomIndicatorPaddingDp(0f, 0f), 0.01f)
    }

    @Test
    fun `resolveMangaNextEpisodeBottomPaddingDp sits snug above visible bottom chrome`() {
        // Single-page manga with FloatingToolbar (no progress bar)
        assertEquals(
            80.5f,
            resolveMangaNextEpisodeBottomPaddingDp(
                showChrome = true,
                hasProgressBar = false,
                hasFloatingToolbar = true,
                navBottomDp = 0.5f,
                indicatorBottomDp = 32f,
                showPageIndicator = true,
                hasMultiplePages = false,
            ),
            0.01f,
        )
        // Multi-page manga with progress bar + FloatingToolbar
        assertEquals(
            164f,
            resolveMangaNextEpisodeBottomPaddingDp(
                showChrome = true,
                hasProgressBar = true,
                hasFloatingToolbar = true,
                navBottomDp = 24f,
                indicatorBottomDp = 32f,
                showPageIndicator = true,
                hasMultiplePages = true,
            ),
            0.01f,
        )
        // API < 34 without FloatingToolbar
        assertEquals(
            94f,
            resolveMangaNextEpisodeBottomPaddingDp(
                showChrome = true,
                hasProgressBar = true,
                hasFloatingToolbar = false,
                navBottomDp = 24f,
                indicatorBottomDp = 32f,
                showPageIndicator = true,
                hasMultiplePages = true,
            ),
            0.01f,
        )
        assertEquals(
            40f,
            resolveMangaNextEpisodeBottomPaddingDp(
                showChrome = true,
                hasProgressBar = false,
                hasFloatingToolbar = false,
                navBottomDp = 24f,
                indicatorBottomDp = 32f,
                showPageIndicator = true,
                hasMultiplePages = false,
            ),
            0.01f,
        )
        // Multi-page manga lifts above transient progress bubble when visible
        assertEquals(
            206f,
            resolveMangaNextEpisodeBottomPaddingDp(
                showChrome = true,
                hasProgressBar = true,
                hasFloatingToolbar = true,
                navBottomDp = 24f,
                indicatorBottomDp = 32f,
                showPageIndicator = true,
                hasMultiplePages = true,
                progressBubbleVisible = true,
            ),
            0.01f,
        )
        assertEquals(
            136f,
            resolveMangaNextEpisodeBottomPaddingDp(
                showChrome = true,
                hasProgressBar = true,
                hasFloatingToolbar = false,
                navBottomDp = 24f,
                indicatorBottomDp = 32f,
                showPageIndicator = true,
                hasMultiplePages = true,
                progressBubbleVisible = true,
            ),
            0.01f,
        )
        // Single-page manga ignores progressBubbleVisible and stays snug above FloatingToolbar
        assertEquals(
            80.5f,
            resolveMangaNextEpisodeBottomPaddingDp(
                showChrome = true,
                hasProgressBar = false,
                hasFloatingToolbar = true,
                navBottomDp = 0.5f,
                indicatorBottomDp = 32f,
                showPageIndicator = true,
                hasMultiplePages = false,
                progressBubbleVisible = true,
            ),
            0.01f,
        )
        // Hidden chrome clears indicator only when multi-page indicator is visible
        assertEquals(
            66f,
            resolveMangaNextEpisodeBottomPaddingDp(
                showChrome = false,
                hasProgressBar = true,
                hasFloatingToolbar = true,
                navBottomDp = 24f,
                indicatorBottomDp = 32f,
                showPageIndicator = true,
                hasMultiplePages = true,
            ),
            0.01f,
        )
        assertEquals(
            32f,
            resolveMangaNextEpisodeBottomPaddingDp(
                showChrome = false,
                hasProgressBar = false,
                hasFloatingToolbar = true,
                navBottomDp = 24f,
                indicatorBottomDp = 32f,
                showPageIndicator = true,
                hasMultiplePages = false,
            ),
            0.01f,
        )
    }
}
