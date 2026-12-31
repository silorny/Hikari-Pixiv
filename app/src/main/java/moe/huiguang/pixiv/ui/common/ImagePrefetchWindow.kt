/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.common

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowRgb565
import coil3.size.Precision
import coil3.size.Scale
import coil3.size.Size
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import moe.huiguang.pixiv.data.model.IllustPage
import moe.huiguang.pixiv.data.model.SearchItem
import moe.huiguang.pixiv.data.store.ContentFilter
import moe.huiguang.pixiv.data.store.ImageQuality
import moe.huiguang.pixiv.design.components.resolveWaterfallThumbUrl
import moe.huiguang.pixiv.design.components.waterfallMaxDecodeSizePx

internal data class PrefetchTargets(
    val upcoming: Set<String>,
    val visible: Set<String> = emptySet(),
    val allowNew: Boolean = true,
    val crop: Set<String> = emptySet(),
)

private const val WATERFALL_PREFETCH_SLOTS = 2

/** Confined to the lifecycle's main scope. Only owns speculative requests. */
internal class ImagePrefetchWindow(
    private val scope: CoroutineScope,
    parallelism: Int,
    private val fetch: suspend (url: String, crop: Boolean) -> Unit,
) {
    private val slots = Semaphore(parallelism)
    private val requests = mutableMapOf<String, Job>()
    private val started = mutableSetOf<String>()

    suspend fun update(targets: PrefetchTargets, debounceMillis: Long) {
        val iterator = requests.iterator()
        while (iterator.hasNext()) {
            val (url, job) = iterator.next()
            // A visible card owns its own painter. Let a running fetch finish, but
            // never start a second fetch that was still waiting for a slot.
            val keep = if (url in started) url in targets.upcoming || url in targets.visible
                else targets.allowNew && url in targets.upcoming && url !in targets.visible
            if (!keep) {
                job.cancel()
                started.remove(url)
                iterator.remove()
            }
        }
        if (!targets.allowNew || targets.upcoming.isEmpty()) return
        // Retire stale work even during a fling. Debounce only new work.
        if (debounceMillis > 0) delay(debounceMillis)
        for (url in targets.upcoming) {
            if (url.isBlank() || url in targets.visible || url in requests) continue
            requests[url] = scope.launch {
                slots.withPermit {
                    started.add(url)
                    fetch(url, url in targets.crop)
                }
            }
        }
    }
}

@Composable
internal fun ImagePrefetch(targets: PrefetchTargets) {
    ObserveImagePrefetch { targets }
}

@Composable
private fun ObserveImagePrefetch(
    waterfallQuality: ImageQuality? = null,
    debounceMillis: Long = 0L,
    targets: () -> PrefetchTargets,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val latestTargets by rememberUpdatedState(targets)
    LaunchedEffect(lifecycle, context, waterfallQuality, debounceMillis) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val loader = context.imageLoader
            // Keep spare fetch capacity for cards entering the viewport.
            val parallelism = if (waterfallQuality == null) 3 else WATERFALL_PREFETCH_SLOTS
            // Jobs belong to this lifecycle run, not to a single collectLatest emission.
            // execute() in a Unit job also avoids retaining a completed bitmap result.
            val window = ImagePrefetchWindow(this, parallelism) { url, crop ->
                val request = ImageRequest.Builder(context).data(url)
                if (waterfallQuality != null) request.waterfallPreview(waterfallQuality, crop)
                loader.execute(request.build())
            }
            snapshotFlow { latestTargets() }.collectLatest { window.update(it, debounceMillis) }
        }
    }
}

// Preserve FIT for long or unknown aspect ratios to bound speculative bitmap size.
internal fun canCropWaterfallPreview(width: Int, height: Int): Boolean {
    val shortSide = minOf(width, height)
    return shortSide > 0 && maxOf(width, height) <= 2L * shortSide
}

private fun ImageRequest.Builder.waterfallPreview(quality: ImageQuality, crop: Boolean) {
    val size = waterfallMaxDecodeSizePx(quality)
    allowRgb565(quality != ImageQuality.ORIGINAL)
    precision(Precision.INEXACT)
    size(Size(size, size))
    if (crop && (quality == ImageQuality.LOW || quality == ImageQuality.MEDIUM)) {
        // Match ArtworkCard's ContentScale.Crop so a non-square thumbnail can be reused.
        scale(Scale.FILL)
    }
}

internal fun waterfallPrefetchTargets(
    visibleIndices: IntRange,
    headerCount: Int,
    itemCount: Int,
    ahead: Int,
    backtracking: Boolean = false,
    cropAt: (Int) -> Boolean = { false },
    urlAt: (Int) -> String,
): PrefetchTargets {
    if (visibleIndices.isEmpty() || itemCount == 0) return PrefetchTargets(emptySet())
    val first = (visibleIndices.first - headerCount).coerceAtLeast(0)
    if (first >= itemCount) return PrefetchTargets(emptySet())
    val start = (visibleIndices.last + 1 - headerCount).coerceIn(0, itemCount)
    val neighbors = if (backtracking) {
        // Previously viewed cards are often cached. Warm one batch, nearest first.
        val count = minOf(first, ahead, WATERFALL_PREFETCH_SLOTS)
        (first - 1) downTo (first - count)
    } else {
        start until (start + ahead).coerceAtMost(itemCount)
    }
    val cropUrls = mutableSetOf<String>()
    return PrefetchTargets(
        upcoming = buildSet {
            for (i in neighbors) {
                val url = urlAt(i)
                if (url.isBlank()) continue
                add(url)
                if (cropAt(i)) cropUrls.add(url)
            }
        },
        visible = buildSet { for (i in first until start) add(urlAt(i)) },
        crop = cropUrls,
    )
}

@Composable
internal fun WaterfallImagePrefetch(
    gridState: LazyStaggeredGridState,
    items: List<SearchItem>,
    quality: ImageQuality,
    contentFilter: ContentFilter,
    headerCount: Int = 1,
    ahead: Int = 8,
    debounceMillis: Long = 65L,
    enabled: Boolean = true,
) {
    if (!enabled || items.isEmpty()) return
    val visibleIndices by remember(gridState) {
        derivedStateOf(structuralEqualityPolicy()) {
            val info = gridState.layoutInfo.visibleItemsInfo
            if (info.isEmpty()) IntRange.EMPTY else info.first().index..info.last().index
        }
    }
    // Pixel offsets change much more often than the set of cards in the viewport.
    val targets by remember(gridState, items, quality, contentFilter, headerCount, ahead) {
        derivedStateOf {
            val backtracking = gridState.canScrollBackward && gridState.lastScrolledBackward
            val window = waterfallPrefetchTargets(
                visibleIndices, headerCount, items.size, ahead, backtracking,
                cropAt = { i -> canCropWaterfallPreview(items[i].width, items[i].height) },
            ) { i ->
                val item = items[i]
                if (contentFilter.shouldBlur(item.xRestrict, item.aiType, item.tags, false)) ""
                else resolveWaterfallThumbUrl(item.thumbUrl, item.fullUrl, quality)
            }
            if (gridState.isScrollInProgress) window.copy(allowNew = false) else window
        }
    }
    ObserveImagePrefetch(quality, debounceMillis) { targets }
}

internal fun adjacentPagePrefetchTargets(
    pages: List<IllustPage>,
    currentPage: Int,
    ahead: Int,
    settled: Boolean,
    stripRange: IntRange? = null,
    spreadEnd: Int = currentPage,
): PrefetchTargets {
    if (pages.size <= 1 || currentPage !in pages.indices) return PrefetchTargets(emptySet())
    // During a strip jump the requested page and the actual viewport may differ for
    // a layout pass. Protect the visible painters and wait for both to agree.
    val visible = stripRange ?: (currentPage..spreadEnd)
    return PrefetchTargets(
        upcoming = buildSet {
            pages.getOrNull(currentPage - 1)?.let { add(it.originalUrl) }
            for (step in 1..ahead) pages.getOrNull(currentPage + step)?.let { add(it.originalUrl) }
        },
        visible = buildSet { for (i in visible) pages.getOrNull(i)?.let { add(it.originalUrl) } },
        allowNew = settled && currentPage in visible,
    )
}

@Composable
internal fun AdjacentPageImagePrefetch(
    pages: List<IllustPage>,
    currentPage: Int,
    ahead: Int,
    settled: Boolean,
    stripState: LazyListState?,
    spreadEnd: Int = currentPage,
) {
    if (pages.size <= 1 || currentPage !in pages.indices) return
    val stripRange by remember(stripState) {
        derivedStateOf(structuralEqualityPolicy()) {
            stripState?.layoutInfo?.visibleItemsInfo?.let { items ->
                if (items.isEmpty()) IntRange.EMPTY else items.first().index..items.last().index
            }
        }
    }
    // Still retire out-of-range requests during motion. Briefly coalesce discrete
    // jumps (e.g. rapid taps), which can skip isScrollInProgress entirely.
    ObserveImagePrefetch(debounceMillis = 65L) {
        adjacentPagePrefetchTargets(pages, currentPage, ahead, settled, stripRange, spreadEnd)
    }
}
