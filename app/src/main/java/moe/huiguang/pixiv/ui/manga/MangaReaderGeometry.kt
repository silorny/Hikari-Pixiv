/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.manga

import moe.huiguang.pixiv.data.store.MangaReadingMode

/** One displayed viewport unit in the manga pager (1 page normally, up to 2 in spread mode). */
internal data class MangaSpread(val pages: List<Int>) {
    val primaryPage: Int get() = pages.first()
}

internal enum class MangaTapAction {
    PREV,
    NEXT,
    TOGGLE_CHROME,
}

private const val TAP_EDGE_ZONE_FRACTION = 0.28f

/**
 * Groups page indices into single pages or two-page spreads.
 * When [coverSolo] is true, page `0` stands alone so paired dialogue spreads align cleanly.
 */
internal fun buildMangaSpreads(
    pageCount: Int,
    doublePage: Boolean,
    coverSolo: Boolean,
): List<MangaSpread> {
    if (pageCount <= 0) return emptyList()
    if (!doublePage || pageCount == 1) {
        return List(pageCount) { MangaSpread(listOf(it)) }
    }
    val result = ArrayList<MangaSpread>(pageCount / 2 + 1)
    var index = 0
    if (coverSolo) {
        result.add(MangaSpread(listOf(0)))
        index = 1
    }
    while (index < pageCount) {
        if (index + 1 < pageCount) {
            result.add(MangaSpread(listOf(index, index + 1)))
            index += 2
        } else {
            result.add(MangaSpread(listOf(index)))
            index += 1
        }
    }
    return result
}

internal fun spreadIndexForPage(spreads: List<MangaSpread>, page: Int): Int {
    if (spreads.isEmpty()) return 0
    val found = spreads.indexOfFirst { page in it.pages }
    return if (found >= 0) found else page.coerceIn(0, spreads.lastIndex)
}

/**
 * Maps a tap X coordinate into previous/next page turning or chrome toggling.
 * Mirrors edge directions cleanly between Japanese RTL and Western LTR reading modes.
 */
internal fun resolveMangaTapAction(
    tapX: Float,
    widthPx: Float,
    mode: MangaReadingMode,
    tapToTurn: Boolean,
): MangaTapAction {
    if (!tapToTurn || mode == MangaReadingMode.VERTICAL_STRIP || widthPx <= 0f) {
        return MangaTapAction.TOGGLE_CHROME
    }
    val fraction = (tapX / widthPx).coerceIn(0f, 1f)
    return when {
        fraction < TAP_EDGE_ZONE_FRACTION ->
            if (mode == MangaReadingMode.RTL_PAGER) MangaTapAction.NEXT else MangaTapAction.PREV
        fraction > 1f - TAP_EDGE_ZONE_FRACTION ->
            if (mode == MangaReadingMode.RTL_PAGER) MangaTapAction.PREV else MangaTapAction.NEXT
        else -> MangaTapAction.TOGGLE_CHROME
    }
}

/**
 * Clamps horizontal pan offset for a zoomed vertical manga strip so content never detaches
 * from the viewport edges.
 */
internal fun clampStripZoomPan(
    panX: Float,
    scale: Float,
    viewportWidthPx: Float,
): Float {
    if (scale <= 1f || viewportWidthPx <= 0f) return 0f
    val maxPan = (viewportWidthPx * (scale - 1f)) * 0.5f
    return panX.coerceIn(-maxPan, maxPan)
}

/** Converts a logical page index (`0..pageCount-1`) to its visual scrubber value. */
internal fun pageToScrubberValue(page: Int, pageCount: Int, isRtl: Boolean): Float {
    if (pageCount <= 1) return 0f
    val clamped = page.coerceIn(0, pageCount - 1)
    return if (isRtl) (pageCount - 1 - clamped).toFloat() else clamped.toFloat()
}

/** Converts a visual scrubber slider value back into a logical page index (`0..pageCount-1`). */
internal fun resolveScrubberPage(sliderValue: Float, pageCount: Int, isRtl: Boolean): Int {
    if (pageCount <= 1) return 0
    val rounded = kotlin.math.round(sliderValue).toInt().coerceIn(0, pageCount - 1)
    return if (isRtl) (pageCount - 1 - rounded) else rounded
}

/**
 * Returns the COUI [Slider] `steps` value that yields exact integer page stops across
 * `0f..(pageCount - 1).toFloat()` with `showTickMarks = false`.
 */
internal fun mangaSliderSteps(pageCount: Int): Int = (pageCount - 2).coerceAtLeast(0)

/** Maps the left or right standalone scrubber button to a page delta according to reading mode. */
internal fun resolveMangaSideButtonDelta(isLeftButton: Boolean, mode: MangaReadingMode): Int =
    if (mode == MangaReadingMode.RTL_PAGER) {
        if (isLeftButton) 1 else -1
    } else {
        if (isLeftButton) -1 else 1
    }

/** Returns `true` when stepping from [currentPage] by [delta] stays within valid page bounds. */
internal fun canStepMangaDirection(currentPage: Int, pageCount: Int, delta: Int): Boolean =
    pageCount > 1 && (currentPage + delta) in 0 until pageCount

/**
 * Maps a continuous floating-point scrubber value (`0f..pageCount-1`) into a vertical strip
 * `(itemIndex, offsetPx)` pair so the comic scrolls smoothly pixel-by-pixel during drag.
 */
internal fun computeMangaStripScrubPosition(
    rawPage: Float,
    pageCount: Int,
    pageHeightPx: (Int) -> Int,
): Pair<Int, Int> {
    if (pageCount <= 1) return 0 to 0
    val clamped = rawPage.coerceIn(0f, (pageCount - 1).toFloat())
    val baseIndex = kotlin.math.floor(clamped).toInt().coerceIn(0, pageCount - 1)
    val frac = (clamped - baseIndex).coerceIn(0f, 1f)
    if (baseIndex >= pageCount - 1 || frac <= 0f) return baseIndex to 0
    val heightPx = pageHeightPx(baseIndex).coerceAtLeast(0)
    return baseIndex to kotlin.math.round(frac * heightPx).toInt()
}

/**
 * Maps a continuous floating-point scrubber value into a HorizontalPager `(spreadIndex, offsetFraction)`
 * pair so adjacent pages slide horizontally under the finger during drag.
 */
internal fun computeMangaPagerScrubPosition(
    rawPage: Float,
    spreads: List<MangaSpread>,
): Pair<Int, Float> {
    if (spreads.size <= 1) return 0 to 0f
    val totalPages = spreads.maxOf { it.pages.maxOrNull() ?: 0 } + 1
    val lastPage = (totalPages - 1).coerceAtLeast(1)
    val fraction = (rawPage / lastPage.toFloat()).coerceIn(0f, 1f)
    val exactSpread = fraction * spreads.lastIndex.toFloat()
    val nearest = kotlin.math.round(exactSpread).toInt().coerceIn(0, spreads.lastIndex)
    val offsetFraction = (exactSpread - nearest).coerceIn(-0.49f, 0.49f)
    return nearest to offsetFraction
}

/**
 * Computes continuous floating-point reading progress (`0f..pageCount-1`) for the vertical
 * manga strip so the progress bar glides smoothly during manual scrolling.
 */
internal fun computeContinuousStripProgress(
    firstIndex: Int,
    firstOffsetPx: Int,
    itemHeightPx: Int,
    pageCount: Int,
    canScrollBackward: Boolean,
    canScrollForward: Boolean,
    fallbackPage: Int = 0,
): Float {
    if (pageCount <= 1) return 0f
    if (!canScrollBackward && !canScrollForward) {
        return fallbackPage.coerceIn(0, pageCount - 1).toFloat()
    }
    if (!canScrollBackward) return 0f
    if (!canScrollForward) return (pageCount - 1).toFloat()
    val frac = if (itemHeightPx > 0) (firstOffsetPx.toFloat() / itemHeightPx.toFloat()).coerceIn(0f, 1f) else 0f
    return (firstIndex + frac).coerceIn(0f, (pageCount - 1).toFloat())
}

/**
 * Computes continuous floating-point reading progress (`0f..pageCount-1`) for paged manga
 * modes so the progress bar follows manual swipes progressively.
 */
internal fun computeContinuousPagerProgress(
    currentSpread: Int,
    offsetFraction: Float,
    spreads: List<MangaSpread>,
    pageCount: Int,
): Float {
    if (pageCount <= 1 || spreads.size <= 1) return 0f
    val exactSpread = (currentSpread + offsetFraction).coerceIn(0f, spreads.lastIndex.toFloat())
    return (exactSpread / spreads.lastIndex.toFloat()) * (pageCount - 1).toFloat()
}

/**
 * Resolves a single tap on the manga progress bar directly to its nearest discrete page index,
 * respecting LTR vs RTL direction and matching outer capsule padding.
 */
internal fun resolveMangaTapStepPage(
    tapX: Float,
    widthPx: Float,
    trackPadPx: Float,
    pageCount: Int,
    isRtl: Boolean,
): Int {
    if (pageCount <= 1) return 0
    val usable = (widthPx - 2f * trackPadPx).coerceAtLeast(1f)
    val raw = ((tapX - trackPadPx) / usable).coerceIn(0f, 1f)
    val logical = if (isRtl) 1f - raw else raw
    return kotlin.math.round(logical * (pageCount - 1)).toInt().coerceIn(0, pageCount - 1)
}

/**
 * Computes bottom padding (dp) for the centered full-screen page badge so it clears both
 * standard navigation bars and low-slung gesture home indicators (e.g. ColorOS where
 * `navigationBars` reports ~1px while `mandatorySystemGestures` reports ~32dp).
 */
internal fun resolveMangaBottomIndicatorPaddingDp(
    navBottomDp: Float,
    gestureBottomDp: Float,
): Float = maxOf(navBottomDp + 8f, gestureBottomDp, 26f)

/**
 * Computes bottom padding (dp) for the floating next-episode chip so it sits snug above
 * whichever bottom bar is currently visible (progress bar, FloatingToolbar, or page badge).
 */
internal fun resolveMangaNextEpisodeBottomPaddingDp(
    showChrome: Boolean,
    hasProgressBar: Boolean,
    hasFloatingToolbar: Boolean,
    navBottomDp: Float,
    indicatorBottomDp: Float,
    showPageIndicator: Boolean,
    hasMultiplePages: Boolean,
    progressBubbleVisible: Boolean = false,
): Float = if (showChrome) {
    val bubbleLift = if (hasProgressBar && progressBubbleVisible) 42f else 0f
    when {
        hasProgressBar && hasFloatingToolbar -> navBottomDp + 140f + bubbleLift
        !hasProgressBar && hasFloatingToolbar -> navBottomDp + 80f
        hasProgressBar -> navBottomDp + 70f + bubbleLift
        else -> navBottomDp + 16f
    }
} else {
    indicatorBottomDp + if (showPageIndicator && hasMultiplePages) 34f else 0f
}
