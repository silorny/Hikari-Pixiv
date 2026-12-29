/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.nav

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import android.util.Log
import androidx.core.graphics.createBitmap
import coil3.BitmapImage
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.allowRgb565
import coil3.size.Precision
import coil3.size.Scale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.huiguang.pixiv.BuildConfig
import moe.huiguang.pixiv.design.components.CoverImage

internal data class CoverReturnSpec(
    val page: Int, val image: CoverImage, val whole: Rect, val visible: Rect,
)

internal val CoverImage.opaque565: Boolean get() = rgb565 && Color.alpha(background) == 255

internal class CoverReturnFrame(
    val spec: CoverReturnSpec, val bitmap: Bitmap, val slot: MotionBudget.Reservation,
) {
    companion object {
        suspend fun prepare(context: Context, spec: CoverReturnSpec, budget: MotionBudget): CoverReturnFrame? {
            val (_, image, whole, visible) = spec
            val request = ImageRequest.Builder(context)
                .data(image.url)
                .allowHardware(false)
                .allowRgb565(image.rgb565)
                .size(image.decodeSize.takeIf { it > 0 } ?: whole.width(),
                    image.decodeSize.takeIf { it > 0 } ?: whole.height())
                .scale(Scale.FIT)
                .precision(Precision.INEXACT)
                .build()
            val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult ?: return null
            val source = (result.image as? BitmapImage)?.bitmap ?: return null
            if (source.isRecycled || source.config == Bitmap.Config.HARDWARE) return null
            val slot = budget.reserve(visible.width(), visible.height(), SystemClock.uptimeMillis(), image.opaque565)
                ?: return null
            var ready = false
            try {
                val bitmap = withContext(Dispatchers.Default) {
                    // Fit into the full cover first, then crop to the same visible pixels as PixelCopy.
                    val scale = minOf(whole.width().toFloat() / source.width, whole.height().toFloat() / source.height)
                    val width = source.width * scale
                    val height = source.height * scale
                    val left = whole.exactCenterX() - visible.left - width / 2f
                    val top = whole.exactCenterY() - visible.top - height / 2f
                    val config = if (image.opaque565) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
                    val output = createBitmap(visible.width(), visible.height(), config)
                    Canvas(output).apply {
                        drawColor(image.background)
                        drawBitmap(source, null, RectF(left, top, left + width, top + height), Paint(Paint.FILTER_BITMAP_FLAG))
                    }
                    output
                }
                if (BuildConfig.DEBUG) Log.i("ArtworkMotion", "Cover ready page=${spec.page + 1} bytes=${bitmap.byteCount}")
                return CoverReturnFrame(spec, bitmap, slot).also { ready = true }
            } finally {
                if (!ready) slot.release()
            }
        }
    }
}
