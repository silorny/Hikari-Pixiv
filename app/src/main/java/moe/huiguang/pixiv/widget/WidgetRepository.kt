/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.widget

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import androidx.core.content.FileProvider
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.size.Scale
import coil3.toBitmap
import java.io.File
import java.security.MessageDigest
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import moe.huiguang.pixiv.AppContainer
import moe.huiguang.pixiv.data.model.BookmarkItem
import moe.huiguang.pixiv.data.model.HistoryEntry
import moe.huiguang.pixiv.data.model.RankingMode
import moe.huiguang.pixiv.data.model.SearchCategory
import moe.huiguang.pixiv.data.model.SearchItem
import moe.huiguang.pixiv.data.model.SearchMode

sealed interface WidgetFetchResult {
    data class Ready(val snapshot: WidgetPoolSnapshot) : WidgetFetchResult
    data object LoginRequired : WidgetFetchResult
    data object Empty : WidgetFetchResult
    data object Error : WidgetFetchResult
}

/**
 * Prepared widget image preferring a granted [FileProvider] content URI for crisp
 * HD rendering without RemoteViews Binder payload bloat, with a downscaled Bitmap
 * fallback if no launcher package can be granted read access.
 */
data class PreparedWidgetImage(
    val uri: Uri?,
    val fallbackBitmap: Bitmap?,
)

/**
 * Fetches, filters, caches, and prepares IPC-safe bitmaps for home screen widgets.
 *
 * Strictly reuses [AppContainer.api], [AppContainer.homeFeedCache], [AppContainer.settings],
 * and [AppContainer.imageLoader] so direct-network, DoH/SNI, mirror, and Referer policies
 * stay unified across the entire app.
 */
class WidgetRepository(
    private val appContext: Context,
    private val container: AppContainer,
    private val store: WidgetStore = WidgetStore.create(appContext),
) {
    private val cacheDir: File
        get() = appContext.cacheDir.resolve(WIDGET_CACHE_DIR)

    suspend fun refreshInstance(
        appWidgetId: Int,
        forceNetwork: Boolean = true,
    ): WidgetFetchResult = withContext(Dispatchers.IO) {
        val config = store.instanceConfig(appWidgetId)
        val settingsState = container.settings.current
        val global = store.globalPrefs()
        val ownerId = settingsState.session?.userId

        if (!settingsState.welcomeAccepted) {
            store.clearSnapshot(appWidgetId)
            return@withContext WidgetFetchResult.Empty
        }

        if (config.source.requiresLogin && settingsState.session == null) {
            store.clearSnapshot(appWidgetId)
            return@withContext WidgetFetchResult.LoginRequired
        }

        if (!forceNetwork) {
            val cached = store.loadSnapshot(appWidgetId, ownerId)
            if (cached != null &&
                cached.sourceKey == config.source.key &&
                cached.customTag == config.customTag &&
                cached.items.isNotEmpty()
            ) {
                val reFiltered = WidgetContentFilter.filterCandidates(
                    items = cached.items,
                    allowR18OnWidget = global.allowR18,
                    r18Policy = settingsState.r18Filter,
                    r18gPolicy = settingsState.r18gFilter,
                    aiPolicy = settingsState.aiFilter,
                    blockedTags = settingsState.blockedTags,
                )
                if (reFiltered.isNotEmpty()) {
                    val updated = cached.copy(
                        items = reFiltered,
                        cursor = cached.cursor.coerceIn(0, reFiltered.lastIndex),
                    )
                    store.saveSnapshot(appWidgetId, updated)
                    return@withContext WidgetFetchResult.Ready(updated)
                }
            }
        }

        var networkFailed = false
        val effectiveSource = if (config.source == WidgetSource.CUSTOM_TAG && config.customTag.isBlank()) {
            WidgetSource.DAILY_RANKING
        } else {
            config.source
        }

        val rawItems: List<WidgetArtworkItem> = when (effectiveSource) {
            WidgetSource.DAILY_RANKING -> {
                val fetched = runCatching {
                    container.api.rankingPage(
                        page = 1,
                        category = SearchCategory.ILLUST,
                        mode = RankingMode.DAILY,
                    )
                }.onFailure { networkFailed = true }.getOrNull()
                val sourceList = fetched?.takeIf { it.isNotEmpty() }
                    ?: container.homeFeedCache.load(ownerId)?.ranking
                    ?: emptyList()
                sourceList.mapIndexed { index, item -> item.toWidgetItem(rank = index + 1) }
            }

            WidgetSource.HOME_RECOMMEND -> {
                val fetched = runCatching {
                    container.api.illustDiscovery(limit = 24)
                }.onFailure { networkFailed = true }.getOrNull()
                val sourceList = fetched?.takeIf { it.isNotEmpty() }
                    ?: container.homeFeedCache.load(ownerId)?.recommended
                    ?: emptyList()
                sourceList.map { it.toWidgetItem() }
            }

            WidgetSource.FOLLOWING_LATEST -> {
                val fetched = runCatching {
                    container.api.followingLatestWorks()
                }.onFailure { networkFailed = true }.getOrNull().orEmpty()
                fetched
                    .filter { it.category != SearchCategory.NOVEL }
                    .map { it.toWidgetItem() }
            }

            WidgetSource.BOOKMARKS -> {
                val uid = settingsState.session?.userId.orEmpty()
                val fetched = runCatching {
                    container.api.bookmarks(
                        userId = uid,
                        limit = 30,
                        offset = 0,
                        privateOnly = false,
                    )
                }.onFailure { networkFailed = true }.getOrNull().orEmpty()
                fetched
                    .filter { it.kind != HistoryEntry.KIND_NOVEL }
                    .shuffled()
                    .map { it.toWidgetItem() }
            }

            WidgetSource.CUSTOM_TAG -> {
                val fetched = runCatching {
                    container.api.searchArtworksPage(
                        word = config.customTag.trim(),
                        mode = SearchMode.TAG,
                        page = 1,
                        limit = 24,
                        category = SearchCategory.ILLUST,
                    ).items
                }.onFailure { networkFailed = true }.getOrNull().orEmpty()
                fetched.map { it.toWidgetItem() }
            }
        }

        val filtered = WidgetContentFilter.filterCandidates(
            items = rawItems,
            allowR18OnWidget = global.allowR18,
            r18Policy = settingsState.r18Filter,
            r18gPolicy = settingsState.r18gFilter,
            aiPolicy = settingsState.aiFilter,
            blockedTags = settingsState.blockedTags,
        ).take(MAX_POOL_SIZE)

        if (filtered.isEmpty()) {
            return@withContext if (networkFailed) {
                // Keep any previously safe cached snapshot if the network temporarily failed.
                val fallback = store.loadSnapshot(appWidgetId, ownerId)
                    ?.takeIf { it.sourceKey == config.source.key && it.customTag == config.customTag }
                    ?.let { snap ->
                        val safe = WidgetContentFilter.filterCandidates(
                            items = snap.items,
                            allowR18OnWidget = global.allowR18,
                            r18Policy = settingsState.r18Filter,
                            r18gPolicy = settingsState.r18gFilter,
                            aiPolicy = settingsState.aiFilter,
                            blockedTags = settingsState.blockedTags,
                        )
                        if (safe.isNotEmpty()) snap.copy(items = safe, cursor = snap.cursor.coerceIn(0, safe.lastIndex)) else null
                    }
                if (fallback != null) {
                    store.saveSnapshot(appWidgetId, fallback)
                    WidgetFetchResult.Ready(fallback)
                } else {
                    WidgetFetchResult.Error
                }
            } else {
                store.clearSnapshot(appWidgetId)
                WidgetFetchResult.Empty
            }
        }

        val snapshot = WidgetPoolSnapshot(
            ownerId = WidgetStore.normalizeOwner(ownerId),
            sourceKey = config.source.key,
            customTag = config.customTag,
            items = filtered,
            cursor = 0,
            updatedAtMs = System.currentTimeMillis(),
        )
        store.saveSnapshot(appWidgetId, snapshot)
        WidgetFetchResult.Ready(snapshot)
    }

    /**
     * Loads, saliency-crops (head-safe by default), caches, and prepares an HD widget
     * image backed by a [FileProvider] content URI granted to all installed Home
     * launchers, bypassing RemoteViews' ~1MB Binder Bitmap limit.
     */
    suspend fun prepareWidgetImage(
        url: String,
        targetWidthPx: Int,
        targetHeightPx: Int,
        cropMode: WidgetCropMode = WidgetCropMode.SMART_HEAD_SAFE,
        cornerRadiusPx: Int = 0,
    ): PreparedWidgetImage? = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext null
        val safeW = targetWidthPx.coerceIn(120, MAX_HD_DIMENSION_PX)
        val safeH = targetHeightPx.coerceIn(120, MAX_HD_DIMENSION_PX)
        val safeRadius = cornerRadiusPx.coerceIn(0, minOf(safeW, safeH) / 2)
        val usePng = safeRadius > 0
        val file = cacheFileFor(url, safeW, safeH, safeRadius, cropMode, usePng)

        if (file.isFile && file.length() > 0L) {
            runCatching { file.setLastModified(System.currentTimeMillis()) }
            val contentUri = grantToLaunchers(file)
            if (contentUri != null) {
                return@withContext PreparedWidgetImage(uri = contentUri, fallbackBitmap = null)
            }
            val cached = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
            if (cached != null) {
                return@withContext PreparedWidgetImage(
                    uri = null,
                    fallbackBitmap = downscaleForBinder(cached, if (usePng) 180 else 440),
                )
            }
        }

        val downloaded = withTimeoutOrNull(IMAGE_LOAD_TIMEOUT_MS) {
            runCatching {
                val request = ImageRequest.Builder(appContext)
                    .data(url)
                    .allowHardware(false)
                    .size(safeW, safeH)
                    .scale(Scale.FILL)
                    .precision(Precision.INEXACT)
                    .build()
                container.imageLoader.execute(request).image?.toBitmap()
            }.getOrNull()
        } ?: return@withContext null

        val needsVerticalCrop = downloaded.height.toLong() * safeW > downloaded.width.toLong() * safeH
        val rowSaliency = if (cropMode == WidgetCropMode.SMART_HEAD_SAFE && needsVerticalCrop) {
            computeRowSaliency(downloaded, SALIENCY_BANDS)
        } else {
            null
        }
        val processed = cropAndRound(
            source = downloaded,
            targetW = safeW,
            targetH = safeH,
            radiusPx = safeRadius,
            cropMode = cropMode,
            rowSaliency = rowSaliency,
        )

        val saved = runCatching {
            cacheDir.mkdirs()
            file.outputStream().use { out ->
                if (usePng) {
                    processed.compress(Bitmap.CompressFormat.PNG, 100, out)
                } else {
                    processed.compress(Bitmap.CompressFormat.JPEG, 92, out)
                }
            }
            pruneCacheDir()
            true
        }.getOrDefault(false)

        if (saved) {
            val contentUri = grantToLaunchers(file)
            if (contentUri != null) {
                return@withContext PreparedWidgetImage(uri = contentUri, fallbackBitmap = null)
            }
        }

        PreparedWidgetImage(
            uri = null,
            fallbackBitmap = downscaleForBinder(processed, if (usePng) 180 else 440),
        )
    }

    /**
     * Generates and caches a smooth Gaussian-blurred backdrop sampled directly from
     * the artwork with an adaptive dark readability wash for the wide split layout.
     */
    suspend fun prepareBlurredBackdrop(
        url: String,
        targetWidthPx: Int = 420,
        targetHeightPx: Int = 240,
    ): PreparedWidgetImage? = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext null
        val safeW = targetWidthPx.coerceIn(160, 640)
        val safeH = targetHeightPx.coerceIn(100, 480)
        val file = blurCacheFileFor(url, safeW, safeH)

        if (file.isFile && file.length() > 0L) {
            runCatching { file.setLastModified(System.currentTimeMillis()) }
            val contentUri = grantToLaunchers(file)
            if (contentUri != null) {
                return@withContext PreparedWidgetImage(uri = contentUri, fallbackBitmap = null)
            }
            val cached = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
            if (cached != null) {
                return@withContext PreparedWidgetImage(uri = null, fallbackBitmap = downscaleForBinder(cached, 320))
            }
        }

        val downloaded = withTimeoutOrNull(IMAGE_LOAD_TIMEOUT_MS) {
            runCatching {
                val request = ImageRequest.Builder(appContext)
                    .data(url)
                    .allowHardware(false)
                    .size(160, 160)
                    .scale(Scale.FILL)
                    .precision(Precision.INEXACT)
                    .build()
                container.imageLoader.execute(request).image?.toBitmap()
            }.getOrNull()
        } ?: return@withContext null

        val workW = BLUR_WORK_WIDTH
        val workH = BLUR_WORK_HEIGHT
        val small = Bitmap.createScaledBitmap(downloaded, workW, workH, true)
        val pixels = IntArray(workW * workH)
        small.getPixels(pixels, 0, workW, 0, 0, workW, workH)
        WidgetBlur.blurArgb(pixels, workW, workH, radius = BLUR_RADIUS, passes = 3)
        val scrimAlpha = WidgetBlur.adaptiveScrimAlpha(pixels)
        val blurredSmall = Bitmap.createBitmap(workW, workH, Bitmap.Config.ARGB_8888)
        blurredSmall.setPixels(pixels, 0, workW, 0, 0, workW, workH)
        if (small !== downloaded) small.recycle()

        val out = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(
            blurredSmall,
            Rect(0, 0, workW, workH),
            RectF(0f, 0f, safeW.toFloat(), safeH.toFloat()),
            paint,
        )
        blurredSmall.recycle()

        val rightAlpha = (scrimAlpha + 0x24).coerceAtMost(0xB8)
        val washPaint = Paint().apply {
            shader = LinearGradient(
                0f,
                0f,
                safeW.toFloat(),
                0f,
                Color.argb(scrimAlpha, 0, 0, 0),
                Color.argb(rightAlpha, 0, 0, 0),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, safeW.toFloat(), safeH.toFloat(), washPaint)

        val saved = runCatching {
            cacheDir.mkdirs()
            file.outputStream().use { outStream ->
                out.compress(Bitmap.CompressFormat.JPEG, 88, outStream)
            }
            pruneCacheDir()
            true
        }.getOrDefault(false)

        if (saved) {
            val contentUri = grantToLaunchers(file)
            if (contentUri != null) {
                return@withContext PreparedWidgetImage(uri = contentUri, fallbackBitmap = null)
            }
        }
        PreparedWidgetImage(uri = null, fallbackBitmap = downscaleForBinder(out, 320))
    }

    fun clearImageCache() {
        runCatching { cacheDir.deleteRecursively() }
    }

    private fun grantToLaunchers(file: File): Uri? = runCatching {
        val authority = "${appContext.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(appContext, authority, file)
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val launchers = appContext.packageManager.queryIntentActivities(
            homeIntent,
            PackageManager.MATCH_ALL,
        )
        var grantedAny = false
        for (info in launchers) {
            val pkg = info.activityInfo?.packageName ?: continue
            runCatching {
                appContext.grantUriPermission(pkg, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                grantedAny = true
            }
        }
        if (grantedAny) uri else null
    }.getOrNull()

    private fun cacheFileFor(
        url: String,
        w: Int,
        h: Int,
        radius: Int,
        cropMode: WidgetCropMode,
        usePng: Boolean,
    ): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$url|$w|$h|$radius|${cropMode.key}".toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }.take(24)
        val ext = if (usePng) "png" else "jpg"
        return cacheDir.resolve("w_${hex}.$ext")
    }

    private fun blurCacheFileFor(url: String, w: Int, h: Int): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$url|$w|$h|blur".toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }.take(24)
        return cacheDir.resolve("wb_${hex}.jpg")
    }

    private fun pruneCacheDir() {
        val files = cacheDir.listFiles()?.filter { it.isFile } ?: return
        if (files.size <= MAX_CACHED_IMAGES) return
        files.sortedBy { it.lastModified() }
            .take(files.size - MAX_CACHED_IMAGES)
            .forEach { runCatching { it.delete() } }
    }

    private fun computeRowSaliency(source: Bitmap, bands: Int): FloatArray {
        val sample = Bitmap.createScaledBitmap(source, bands, bands, true)
        val pixels = IntArray(bands * bands)
        sample.getPixels(pixels, 0, bands, 0, 0, bands, bands)
        val luma = FloatArray(bands * bands) { i ->
            val p = pixels[i]
            0.299f * Color.red(p) + 0.587f * Color.green(p) + 0.114f * Color.blue(p)
        }
        val rowEnergy = FloatArray(bands)
        for (y in 0 until bands) {
            var sum = 0f
            for (x in 0 until bands) {
                val idx = y * bands + x
                val gx = if (x + 1 < bands) abs(luma[idx] - luma[idx + 1]) else 0f
                val gy = if (y + 1 < bands) abs(luma[idx] - luma[idx + bands]) else 0f
                sum += gx + gy
            }
            rowEnergy[y] = sum / bands
        }
        if (sample !== source) {
            sample.recycle()
        }
        return rowEnergy
    }

    private fun cropAndRound(
        source: Bitmap,
        targetW: Int,
        targetH: Int,
        radiusPx: Int,
        cropMode: WidgetCropMode,
        rowSaliency: FloatArray?,
    ): Bitmap {
        val window = WidgetCropPlanner.computeCropWindow(
            srcW = source.width,
            srcH = source.height,
            targetW = targetW,
            targetH = targetH,
            mode = cropMode,
            rowSaliency = rowSaliency,
        )
        val srcRect = Rect(
            window.left,
            window.top,
            window.left + window.width,
            window.top + window.height,
        )
        val dstRect = RectF(0f, 0f, targetW.toFloat(), targetH.toFloat())

        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        if (radiusPx > 0) {
            val path = Path().apply {
                addRoundRect(dstRect, radiusPx.toFloat(), radiusPx.toFloat(), Path.Direction.CW)
            }
            canvas.clipPath(path)
        }
        canvas.drawBitmap(source, srcRect, dstRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        return out
    }

    private fun downscaleForBinder(bitmap: Bitmap, maxDim: Int): Bitmap {
        val largest = maxOf(bitmap.width, bitmap.height)
        if (largest <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / largest.toFloat()
        val w = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val h = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, w, h, true)
    }

    private fun SearchItem.toWidgetItem(rank: Int = 0): WidgetArtworkItem = WidgetArtworkItem(
        id = id,
        kind = when (category) {
            SearchCategory.MANGA -> "manga"
            SearchCategory.NOVEL -> "novel"
            SearchCategory.ILLUST -> "illust"
        },
        title = title,
        userName = userName,
        thumbUrl = thumbUrl,
        fullUrl = fullUrl,
        xRestrict = xRestrict,
        aiType = aiType,
        tags = tags,
        rank = rank,
    )

    private fun BookmarkItem.toWidgetItem(): WidgetArtworkItem = WidgetArtworkItem(
        id = id,
        kind = when {
            kind == HistoryEntry.KIND_NOVEL -> "novel"
            illustType == 1 -> "manga"
            else -> "illust"
        },
        title = title,
        userName = userName,
        thumbUrl = thumbUrl,
        fullUrl = fullUrl,
        xRestrict = xRestrict,
        aiType = aiType,
        tags = tags,
    )

    companion object {
        const val WIDGET_CACHE_DIR = "widgets"
        const val MAX_HD_DIMENSION_PX = 1080
        private const val SALIENCY_BANDS = 48
        private const val BLUR_WORK_WIDTH = 128
        private const val BLUR_WORK_HEIGHT = 80
        private const val BLUR_RADIUS = 10
        private const val MAX_POOL_SIZE = 20
        private const val MAX_CACHED_IMAGES = 48
        private const val IMAGE_LOAD_TIMEOUT_MS = 8_000L
    }
}
