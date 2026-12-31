/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.design.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.memory.MemoryCache
import coil3.compose.rememberConstraintsSizeResolver
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowRgb565
import coil3.size.Precision
import coil3.size.Size
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.net.isTimeoutThrowable

/**
 * Image with a visible failure state: a tapped area that re-requests the URL
 * instead of leaving a silent grey rectangle.
 *
 * Uses [rememberAsyncImagePainter] + [Image] (instead of `SubcomposeAsyncImage`)
 * to avoid `SubcomposeLayout` overhead inside scrolling grids and lists, and
 * tracks only error transitions via `onState` so `Empty -> Loading -> Success`
 * never triggers extra recompositions.
 */
@Composable
fun RetryableImage(
    url: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    darkPlaceholder: Boolean = false,
    placeholderColor: Color? = null,
    constrainToBounds: Boolean = true,
    allowRgb565: Boolean = false,
    maxDecodeSizePx: Int = 0,
    showLoadingSpinner: Boolean = false,
    spinnerColor: Color? = null,
    spinnerSize: Dp = 20.dp,
    spinnerStrokeWidth: Dp = 2.dp,
    onReadyChanged: ((Boolean) -> Unit)? = null,
    onIntrinsicAspectRatio: ((Float) -> Unit)? = null,
    onIntrinsicSize: ((IntSize) -> Unit)? = null,
    loadingPreview: Painter? = null,
    filterQuality: FilterQuality = FilterQuality.Low,
    onCacheKey: ((MemoryCache.Key?) -> Unit)? = null,
    cacheKey: String? = null,
) {
    if (url == LOCAL_APP_ICON_URI) {
        Box(
            modifier = modifier.background(colorResource(R.color.ic_launcher_background)),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground_art),
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
            )
        }
        return
    }
    if (url.startsWith(LOCAL_PROCEDURAL_PREFIX)) {
        val seed = url.removePrefix(LOCAL_PROCEDURAL_PREFIX).toIntOrNull() ?: 0
        ProceduralAnimeArtwork(seed = seed, modifier = modifier)
        return
    }
    val context = LocalContext.current
    var attempt by remember(url) { mutableIntStateOf(0) }
    var isLoading by remember(url, attempt) { mutableStateOf(false) }
    var isError by remember(url, attempt) { mutableStateOf(false) }
    var isTimedOut by remember(url, attempt) { mutableStateOf(false) }
    val sizeResolver = if (constrainToBounds && maxDecodeSizePx <= 0) rememberConstraintsSizeResolver() else null
    val request = remember(context, url, attempt, sizeResolver, allowRgb565, maxDecodeSizePx, cacheKey) {
        ImageRequest.Builder(context)
            .data(url)
            .allowRgb565(allowRgb565)
            .apply {
                // A failed HTTP response may already be in Coil's disk cache.
                if (attempt > 0) diskCachePolicy(CachePolicy.WRITE_ONLY)
                if (!cacheKey.isNullOrEmpty()) {
                    memoryCacheKey(cacheKey)
                    diskCacheKey(cacheKey)
                }
                when {
                    maxDecodeSizePx > 0 -> {
                        size(Size(maxDecodeSizePx, maxDecodeSizePx))
                        precision(Precision.INEXACT)
                    }
                    sizeResolver != null -> {
                        size(sizeResolver)
                        precision(Precision.INEXACT)
                    }
                }
            }
            .build()
    }
    val placeholder = placeholderColor ?: if (darkPlaceholder) {
        Color(0xFF121212)
    } else {
        CouiPageDefaults.themeColors().background.copy(alpha = 0.5f)
    }
    val placeholderPainter = remember(placeholder) { ColorPainter(placeholder) }

    // A new attempt can otherwise compare equal to the failed painter input.
    val painter = key(attempt) {
        rememberAsyncImagePainter(
            model = request,
            placeholder = loadingPreview ?: placeholderPainter,
            contentScale = contentScale,
            filterQuality = filterQuality,
            onLoading = {
                onCacheKey?.invoke(null)
                onReadyChanged?.invoke(false)
                if (!isLoading) isLoading = true
                if (isError) isError = false
            },
            onSuccess = { success ->
                onCacheKey?.invoke(success.result.memoryCacheKey)
                onReadyChanged?.invoke(true)
                if (isLoading) isLoading = false
                if (isError) isError = false
                if (isTimedOut) isTimedOut = false
                val intrinsic = success.painter.intrinsicSize
                if (intrinsic.width > 0f && intrinsic.height > 0f &&
                    intrinsic.width.isFinite() && intrinsic.height.isFinite()
                ) {
                    onIntrinsicAspectRatio?.invoke(intrinsic.width / intrinsic.height)
                    onIntrinsicSize?.invoke(IntSize(intrinsic.width.roundToInt(), intrinsic.height.roundToInt()))
                }
            },
            onError = { errState ->
                onCacheKey?.invoke(null)
                onReadyChanged?.invoke(false)
                if (isLoading) isLoading = false
                isTimedOut = isTimeoutThrowable(errState.result.throwable)
                if (!isError) isError = true
            },
        )
    }
    Box(
        modifier = modifier.let { if (sizeResolver != null) it.then(sizeResolver) else it },
    ) {
        Image(
            painter = painter,
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = Modifier.fillMaxSize(),
        )
        if (showLoadingSpinner && isLoading && !isError) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                ArcLoadingSpinner(
                    color = spinnerColor ?: CouiPageDefaults.themeColors().accent.copy(alpha = 0.8f),
                    size = spinnerSize,
                    strokeWidth = spinnerStrokeWidth,
                )
            }
        }
        if (isError) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(placeholder)
                    .softClickable(dark = darkPlaceholder) {
                        isError = false
                        isTimedOut = false
                        attempt++
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(if (isTimedOut) R.string.image_timeout_retry else R.string.image_retry),
                    kind = CouiTextKind.ItemSummary,
                    color = if (darkPlaceholder) {
                        Color(0xFFBBBBBB)
                    } else {
                        CouiPageDefaults.themeColors().summary
                    },
                    modifier = Modifier.padding(8.dp),
                )
            }
        }
    }
}
