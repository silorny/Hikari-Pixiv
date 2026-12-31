/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.comments

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import coil3.imageLoader
import coil3.memory.MemoryCache
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.size.Precision
import coil3.size.Size

internal const val COMMENT_EMOJI_DECODE_PX = 128
internal const val COMMENT_STAMP_DECODE_PX = 256

internal fun commentEmojiCacheKey(url: String): String = "comment_emoji:$url"
internal fun commentStampCacheKey(url: String): String = "comment_stamp:$url"

internal fun buildCommentAssetImageRequest(
    context: Context,
    url: String,
    isStamp: Boolean,
): ImageRequest {
    val decodePx = if (isStamp) COMMENT_STAMP_DECODE_PX else COMMENT_EMOJI_DECODE_PX
    val key = if (isStamp) commentStampCacheKey(url) else commentEmojiCacheKey(url)
    return ImageRequest.Builder(context)
        .data(url)
        .size(Size(decodePx, decodePx))
        .precision(Precision.INEXACT)
        .memoryCacheKey(key)
        .diskCacheKey(key)
        .memoryCachePolicy(CachePolicy.ENABLED)
        .diskCachePolicy(CachePolicy.ENABLED)
        .build()
}

@Composable
internal fun rememberCommentAssetImageRequest(
    url: String,
    isStamp: Boolean,
): ImageRequest {
    val context = LocalContext.current
    return remember(context, url, isStamp) {
        buildCommentAssetImageRequest(context, url, isStamp)
    }
}

internal fun isCommentAssetMemoryCached(
    context: Context,
    url: String,
    isStamp: Boolean,
): Boolean {
    val key = if (isStamp) commentStampCacheKey(url) else commentEmojiCacheKey(url)
    return context.imageLoader.memoryCache?.get(MemoryCache.Key(key)) != null
}
