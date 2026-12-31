/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.widget

import moe.huiguang.pixiv.data.store.ContentFilterPolicy
import moe.huiguang.pixiv.nav.Route

/** Supported home screen widget families. */
enum class WidgetKind(val key: String) {
    ARTWORK_SHOWCASE("artwork_showcase"),
    QUICK_DISCOVERY("quick_discovery"),
    ;

    companion object {
        fun fromKey(key: String?): WidgetKind =
            entries.firstOrNull { it.key == key } ?: ARTWORK_SHOWCASE
    }
}

/** Per-instance artwork feed sources available for Hikari home screen widgets. */
enum class WidgetSource(val key: String, val requiresLogin: Boolean) {
    DAILY_RANKING("daily_ranking", requiresLogin = false),
    HOME_RECOMMEND("home_recommend", requiresLogin = false),
    FOLLOWING_LATEST("following_latest", requiresLogin = true),
    BOOKMARKS("bookmarks", requiresLogin = true),
    CUSTOM_TAG("custom_tag", requiresLogin = false),
    ;

    companion object {
        fun fromKey(key: String?): WidgetSource =
            entries.firstOrNull { it.key == key } ?: DAILY_RANKING
    }
}

/** Periodic background refresh cadence controlled from Widget Settings. */
enum class WidgetRefreshInterval(val key: String, val minutes: Long) {
    MIN_30("30m", 30L),
    HOUR_1("1h", 60L),
    HOUR_3("3h", 180L),
    HOUR_6("6h", 360L),
    MANUAL("manual", 0L),
    ;

    companion object {
        fun fromKey(key: String?): WidgetRefreshInterval =
            entries.firstOrNull { it.key == key } ?: HOUR_1
    }
}

/** Framing strategy when cropping an artwork to fit a widget aspect ratio. */
enum class WidgetCropMode(val key: String) {
    SMART_HEAD_SAFE("smart"),
    TOP("top"),
    CENTER("center"),
    ;

    companion object {
        fun fromKey(key: String?): WidgetCropMode =
            entries.firstOrNull { it.key == key } ?: SMART_HEAD_SAFE
    }
}

/** Configuration bound to a single launcher widget instance ID. */
data class WidgetInstanceConfig(
    val appWidgetId: Int,
    val source: WidgetSource = WidgetSource.DAILY_RANKING,
    val customTag: String = "",
    val pureFrame: Boolean = false,
    val cropMode: WidgetCropMode = WidgetCropMode.SMART_HEAD_SAFE,
)

/** Global preferences shared across all Hikari home screen widgets. */
data class WidgetGlobalPrefs(
    val refreshInterval: WidgetRefreshInterval = WidgetRefreshInterval.HOUR_1,
    val wifiOnly: Boolean = true,
    val defaultPureFrame: Boolean = false,
    val allowR18: Boolean = false,
)

/** Lightweight, IPC-safe artwork record persisted in a widget's local candidate pool. */
data class WidgetArtworkItem(
    val id: String,
    /** `"illust"`, `"manga"`, or `"novel"`. */
    val kind: String,
    val title: String,
    val userName: String,
    val thumbUrl: String,
    val fullUrl: String,
    val xRestrict: Int = 0,
    val aiType: Int = 0,
    val tags: List<String> = emptyList(),
    val rank: Int = 0,
) {
    val displayImageUrl: String
        get() = fullUrl.ifBlank { thumbUrl }

    val previewThumbUrl: String
        get() = thumbUrl.ifBlank { fullUrl }
}

/** Account-scoped candidate pool snapshot with cursor for instant zero-network switching. */
data class WidgetPoolSnapshot(
    val ownerId: String,
    val sourceKey: String,
    val customTag: String = "",
    val items: List<WidgetArtworkItem> = emptyList(),
    val cursor: Int = 0,
    val updatedAtMs: Long = 0L,
) {
    val isEmpty: Boolean
        get() = items.isEmpty()

    fun currentItem(): WidgetArtworkItem? {
        if (items.isEmpty()) return null
        val safeIndex = ((cursor % items.size) + items.size) % items.size
        return items[safeIndex]
    }

    fun windowItems(count: Int): List<WidgetArtworkItem> {
        if (items.isEmpty() || count <= 0) return emptyList()
        val limit = count.coerceAtMost(items.size)
        val start = ((cursor % items.size) + items.size) % items.size
        val seen = LinkedHashSet<String>(limit)
        val out = ArrayList<WidgetArtworkItem>(limit)
        for (offset in 0 until items.size) {
            if (out.size >= limit) break
            val item = items[(start + offset) % items.size]
            if (seen.add(item.id)) {
                out.add(item)
            }
        }
        return out
    }

    fun advance(step: Int = 1): WidgetPoolSnapshot {
        if (items.isEmpty()) return this
        val next = (((cursor + step) % items.size) + items.size) % items.size
        return copy(cursor = next)
    }
}

/** Explicit render states for empty/error/login-required overlays. */
enum class WidgetDisplayStatus {
    NORMAL,
    LOADING,
    LOGIN_REQUIRED,
    EMPTY,
    ERROR,
}

/**
 * Safe-by-default content filter and deep-link resolver for home screen widgets.
 *
 * Widgets are visible on the unlocked launcher surface, so R-18/R-18G works are
 * strictly excluded unless the user explicitly enables [allowR18OnWidget].
 */
object WidgetContentFilter {

    fun filterCandidates(
        items: List<WidgetArtworkItem>,
        allowR18OnWidget: Boolean,
        r18Policy: ContentFilterPolicy,
        r18gPolicy: ContentFilterPolicy,
        aiPolicy: ContentFilterPolicy,
        blockedTags: Collection<String>,
    ): List<WidgetArtworkItem> {
        val normalizedBlocked = blockedTags
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .toSet()

        return items.filter { item ->
            if (item.id.isBlank() || item.displayImageUrl.isBlank()) return@filter false
            if (!allowR18OnWidget && item.xRestrict > 0) return@filter false
            if (allowR18OnWidget) {
                if (item.xRestrict == 1 && r18Policy != ContentFilterPolicy.SHOW) return@filter false
                if (item.xRestrict >= 2 && r18gPolicy != ContentFilterPolicy.SHOW) return@filter false
            }
            if (item.aiType == 2 && aiPolicy != ContentFilterPolicy.SHOW) return@filter false
            if (normalizedBlocked.isNotEmpty() && item.tags.any { tag ->
                    tag.trim().lowercase() in normalizedBlocked
                }
            ) {
                return@filter false
            }
            true
        }
    }

    /**
     * Resolves click navigation following the app's per-type immersive viewing toggle:
     * artworks open directly into the full-screen viewer when [immersiveViewing] is true,
     * otherwise they open the detail page.
     */
    fun resolveArtworkRoute(
        item: WidgetArtworkItem,
        immersiveViewing: Boolean,
    ): Route = if (immersiveViewing && item.kind != "novel") {
        Route.Viewer(
            illustId = item.id,
            page = 0,
            immersive = true,
            kind = item.kind,
        )
    } else {
        Route.Detail(
            kind = item.kind,
            id = item.id,
        )
    }
}

/** Pixel crop rectangle computed in source-bitmap coordinates. */
data class CropWindow(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
)

/**
 * Pure-Kotlin framing calculator that prevents head-clipping when placing
 * portrait character illustrations into square or wide widget frames.
 */
object WidgetCropPlanner {

    fun computeCropWindow(
        srcW: Int,
        srcH: Int,
        targetW: Int,
        targetH: Int,
        mode: WidgetCropMode,
        rowSaliency: FloatArray? = null,
    ): CropWindow {
        val safeSrcW = srcW.coerceAtLeast(1)
        val safeSrcH = srcH.coerceAtLeast(1)
        val safeTargetW = targetW.coerceAtLeast(1)
        val safeTargetH = targetH.coerceAtLeast(1)

        val scale = maxOf(
            safeTargetW.toFloat() / safeSrcW,
            safeTargetH.toFloat() / safeSrcH,
        )
        val cropW = (safeTargetW / scale).toInt().coerceIn(1, safeSrcW)
        val cropH = (safeTargetH / scale).toInt().coerceIn(1, safeSrcH)

        // Horizontal overflow: center horizontally and keep full vertical span.
        if (cropW < safeSrcW) {
            val left = ((safeSrcW - cropW) / 2).coerceIn(0, safeSrcW - cropW)
            return CropWindow(left = left, top = 0, width = cropW, height = cropH)
        }

        // Vertical overflow: apply selected head-safe framing strategy.
        val maxTop = (safeSrcH - cropH).coerceAtLeast(0)
        if (maxTop == 0) {
            return CropWindow(left = 0, top = 0, width = cropW, height = cropH)
        }

        val top = when (mode) {
            WidgetCropMode.CENTER -> maxTop / 2
            WidgetCropMode.TOP -> (maxTop * 0.10f).toInt().coerceIn(0, maxTop)
            WidgetCropMode.SMART_HEAD_SAFE -> computeHeadSafeTop(
                srcH = safeSrcH,
                cropH = cropH,
                maxTop = maxTop,
                rowSaliency = rowSaliency,
            )
        }
        return CropWindow(left = 0, top = top, width = cropW, height = cropH)
    }

    private fun computeHeadSafeTop(
        srcH: Int,
        cropH: Int,
        maxTop: Int,
        rowSaliency: FloatArray?,
    ): Int {
        val fallbackTop = (maxTop * 0.20f).toInt().coerceIn(0, maxTop)
        if (rowSaliency == null || rowSaliency.isEmpty()) return fallbackTop

        val maxVal = rowSaliency.maxOrNull() ?: 0f
        if (maxVal <= 1e-4f) return fallbackTop

        val n = rowSaliency.size
        val threshold = maxVal * 0.24f
        val contentStartIdx = rowSaliency.indexOfFirst { it >= threshold }.let {
            if (it >= 0) it else 0
        }
        val contentStartFrac = contentStartIdx.toFloat() / n.toFloat()

        val endIdx = (contentStartIdx + (n * 0.55f).toInt()).coerceAtMost(n - 1)
        val span = (endIdx - contentStartIdx).coerceAtLeast(1)
        var weightSum = 0f
        var weightedPosSum = 0f
        for (i in contentStartIdx..endIdx) {
            val progress = (i - contentStartIdx).toFloat() / span.toFloat()
            val upperBias = 1.4f - 0.6f * progress
            val weight = rowSaliency[i].coerceAtLeast(0f) * upperBias
            val bandCenterFrac = (i + 0.5f) / n.toFloat()
            weightSum += weight
            weightedPosSum += weight * bandCenterFrac
        }
        if (weightSum <= 1e-4f) return fallbackTop

        val weightedCenterY = (weightedPosSum / weightSum) * srcH
        val headAnchorTop = ((contentStartFrac - 0.04f).coerceAtLeast(0f) * srcH).toInt()
        val centroidTop = (weightedCenterY - cropH * 0.42f).toInt()
        val maxAllowedTopForHead = headAnchorTop + (cropH * 0.12f).toInt()
        return minOf(centroidTop, maxAllowedTopForHead).coerceIn(0, maxTop)
    }
}

/**
 * Pure-Kotlin separable Gaussian-approximated blur and readability helpers for
 * the Artwork Showcase wide split layout (`> 2` columns).
 */
object WidgetBlur {

    /**
     * Applies an in-place separable box blur repeated [passes] times (3 passes
     * closely approximate a smooth Gaussian kernel) while keeping alpha opaque.
     */
    fun blurArgb(
        pixels: IntArray,
        width: Int,
        height: Int,
        radius: Int,
        passes: Int = 3,
    ) {
        if (width <= 0 || height <= 0 || radius <= 0 || passes <= 0) return
        if (pixels.size < width * height) return
        val temp = IntArray(width * height)
        val safeRadius = radius.coerceAtMost(maxOf(width, height))

        repeat(passes) {
            // Horizontal pass: pixels -> temp
            for (y in 0 until height) {
                val rowOffset = y * width
                for (x in 0 until width) {
                    var rSum = 0
                    var gSum = 0
                    var bSum = 0
                    var count = 0
                    val start = (x - safeRadius).coerceAtLeast(0)
                    val end = (x + safeRadius).coerceAtMost(width - 1)
                    for (k in start..end) {
                        val c = pixels[rowOffset + k]
                        rSum += (c shr 16) and 0xFF
                        gSum += (c shr 8) and 0xFF
                        bSum += c and 0xFF
                        count++
                    }
                    temp[rowOffset + x] = (0xFF shl 24) or
                        ((rSum / count) shl 16) or
                        ((gSum / count) shl 8) or
                        (bSum / count)
                }
            }
            // Vertical pass: temp -> pixels
            for (x in 0 until width) {
                for (y in 0 until height) {
                    var rSum = 0
                    var gSum = 0
                    var bSum = 0
                    var count = 0
                    val start = (y - safeRadius).coerceAtLeast(0)
                    val end = (y + safeRadius).coerceAtMost(height - 1)
                    for (k in start..end) {
                        val c = temp[k * width + x]
                        rSum += (c shr 16) and 0xFF
                        gSum += (c shr 8) and 0xFF
                        bSum += c and 0xFF
                        count++
                    }
                    pixels[y * width + x] = (0xFF shl 24) or
                        ((rSum / count) shl 16) or
                        ((gSum / count) shl 8) or
                        (bSum / count)
                }
            }
        }
    }

    /** Computes an adaptive dark scrim alpha so white title/author text stays legible. */
    fun adaptiveScrimAlpha(pixels: IntArray): Int {
        if (pixels.isEmpty()) return 0x54
        var sum = 0.0
        for (c in pixels) {
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            sum += 0.299 * r + 0.587 * g + 0.114 * b
        }
        val avgLuma = sum / pixels.size
        return when {
            avgLuma > 165.0 -> 0x70
            avgLuma >= 100.0 -> 0x54
            else -> 0x38
        }
    }

    /**
     * Computes the left artwork width for the wide split layout so it retains
     * its ~2-cell square proportion instead of stretching across the widget.
     */
    fun computeWideArtworkWidthDp(widgetWidthDp: Int, widgetHeightDp: Int): Float =
        minOf(
            widgetHeightDp.toFloat(),
            168f,
            widgetWidthDp * 0.54f,
        ).coerceAtLeast(96f)
}
