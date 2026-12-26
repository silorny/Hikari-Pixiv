/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.nav

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.IntSize
import moe.huiguang.pixiv.HikariActivity
import java.lang.ref.WeakReference
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lightweight anchor registered by cards or detail covers so opaque viewer
 * pull-to-dismiss can land onto the exact slot geometry even when ITGSA
 * SharedView is disabled or unsupported on the device.
 */
internal class ViewerReturnSource(
    val cornerRadiusPx: Float,
    val isCrop: Boolean,
    val slotColor: Int,
    var syncPage: ((Int) -> Boolean)? = null,
) {
    var layout: LayoutCoordinates? = null
    var containerLayout: LayoutCoordinates? = null
    var hiddenForLanding by mutableStateOf(false)

    fun resolveTarget(
        decorWidth: Int = 0,
        decorHeight: Int = 0,
        topOcclusionPx: Int = 0,
    ): ViewerReturnTarget? {
        val node = (containerLayout ?: layout)?.takeIf { it.isAttached } ?: return null
        val pos = node.positionInWindow()
        if (!pos.x.isFinite() || !pos.y.isFinite()) return null
        val left = pos.x.roundToInt()
        val top = pos.y.roundToInt()
        val whole = Rect(left, top, left + node.size.width, top + node.size.height)
        if (whole.isEmpty) return null
        val rawVisible = node.boundsInWindow()
        val visible = if (rawVisible.isFinite) {
            val vr = Rect(
                rawVisible.left.roundToInt(),
                rawVisible.top.roundToInt(),
                rawVisible.right.roundToInt(),
                rawVisible.bottom.roundToInt(),
            )
            if (decorWidth > 0 && decorHeight > 0) {
                if (!vr.intersect(0, 0, decorWidth, decorHeight) || vr.isEmpty) {
                    return null
                }
            } else if (vr.isEmpty) {
                return null
            }
            vr
        } else {
            Rect(whole)
        }
        return ViewerReturnTarget(
            wholeRect = whole,
            visibleRect = visible,
            cornerRadiusPx = cornerRadiusPx,
            isCrop = isCrop,
            slotColor = slotColor,
            topOcclusionPx = topOcclusionPx.coerceAtLeast(0),
        )
    }
}

internal data class PullDismissHandoff(
    val imageBitmap: ImageBitmap,
    val startOffset: Offset,
    val startScale: Float,
    val startClipRect: androidx.compose.ui.geometry.Rect,
    val startCornerRadiusPx: Float,
    val startBackdropAlpha: Float,
    val backdropColor: Color,
    val releaseVelocity: Offset,
    val containerSize: IntSize,
    val imageSize: IntSize,
    val source: ViewerReturnSource?,
    val fallbackTarget: ViewerReturnTarget,
    val topBarBottomPx: Float = 0f,
    val topBarWasHidden: Boolean = false,
    val bottomBarWasHidden: Boolean = false,
)

internal data class ViewerReturnTarget(
    val wholeRect: Rect,
    val visibleRect: Rect,
    val cornerRadiusPx: Float,
    val isCrop: Boolean,
    val slotColor: Int,
    val topOcclusionPx: Int = 0,
)

internal class ViewerReturnTicket(
    val key: Long,
    hostActivity: Activity,
    private val source: ViewerReturnSource?,
) {
    private val hostRef = WeakReference(hostActivity)
    private val _backdrop = MutableStateFlow<Bitmap?>(null)
    val backdrop: StateFlow<Bitmap?> = _backdrop.asStateFlow()

    val returnSource: ViewerReturnSource? get() = source

    fun hostActivity(): Activity? = hostRef.get()

    internal fun publishBackdrop(bitmap: Bitmap) {
        _backdrop.value = bitmap
    }

    fun syncPage(page: Int): Boolean = source?.syncPage?.invoke(page) == true

    fun resolveTarget(): ViewerReturnTarget? {
        val src = source ?: return null
        val host = hostRef.get()
        val decor = host?.window?.decorView?.takeIf { it.width > 0 && it.height > 0 }
        val hikari = host as? HikariActivity
        val topOcclusion = if (hikari != null && !hikari.isTopBarDisplacedForMotion()) {
            hikari.topOverlayBarBottomPx()
        } else {
            0
        }
        return src.resolveTarget(
            decorWidth = decor?.width ?: 0,
            decorHeight = decor?.height ?: 0,
            topOcclusionPx = topOcclusion,
        )
    }

    internal fun release() {
        _backdrop.value = null
    }
}

internal object ViewerReturnRegistry {
    private const val MAX_LIVE_TICKETS = 2
    private const val MAX_BACKDROP_PIXELS = 5_000_000L

    private val mainHandler = Handler(Looper.getMainLooper())
    private val tickets = LinkedHashMap<Long, ViewerReturnTicket>()
    private var nextKey = 1L

    var pendingSource: ViewerReturnSource? = null

    fun capture(host: Activity, route: Route): Long {
        if (route !is Route.Viewer && route !is Route.NovelImageViewer) return 0L
        val src = pendingSource
        pendingSource = null
        val key: Long
        val ticket: ViewerReturnTicket
        synchronized(tickets) {
            while (tickets.size >= MAX_LIVE_TICKETS) {
                val oldest = tickets.entries.iterator()
                if (oldest.hasNext()) {
                    oldest.next().value.release()
                    oldest.remove()
                }
            }
            key = nextKey++
            ticket = ViewerReturnTicket(key = key, hostActivity = host, source = src)
            tickets[key] = ticket
        }
        captureBackdropAsync(host, ticket, allowRetry = true)
        return key
    }

    private fun captureBackdropAsync(host: Activity, ticket: ViewerReturnTicket, allowRetry: Boolean) {
        if (host.isFinishing || host.isDestroyed) return
        val window = host.window ?: return
        val decor = window.decorView
        if (!decor.isAttachedToWindow || decor.width <= 0 || decor.height <= 0) return
        val pixelCount = decor.width.toLong() * decor.height.toLong()
        val scale = if (pixelCount > MAX_BACKDROP_PIXELS) {
            sqrt(MAX_BACKDROP_PIXELS.toDouble() / pixelCount.toDouble()).toFloat().coerceIn(0.25f, 1f)
        } else {
            1f
        }
        val targetW = (decor.width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (decor.height * scale).roundToInt().coerceAtLeast(1)
        val bitmap = try {
            Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        } catch (_: OutOfMemoryError) {
            return
        }
        val requested = runCatching {
            PixelCopy.request(
                window,
                bitmap,
                { status ->
                    if (status == PixelCopy.SUCCESS) {
                        ticket.publishBackdrop(bitmap)
                    } else if (allowRetry) {
                        bitmap.recycle()
                        mainHandler.postDelayed({ captureBackdropAsync(host, ticket, allowRetry = false) }, 16L)
                    } else {
                        publishCanvasFallback(decor, bitmap, scale, ticket)
                    }
                },
                mainHandler,
            )
        }.isSuccess
        if (!requested) {
            if (allowRetry) {
                bitmap.recycle()
                mainHandler.postDelayed({ captureBackdropAsync(host, ticket, allowRetry = false) }, 16L)
            } else {
                publishCanvasFallback(decor, bitmap, scale, ticket)
            }
        }
    }

    private fun publishCanvasFallback(
        decor: android.view.View,
        bitmap: Bitmap,
        scale: Float,
        ticket: ViewerReturnTicket,
    ) {
        val drew = runCatching {
            val canvas = Canvas(bitmap)
            if (scale < 1f) canvas.scale(scale, scale)
            decor.draw(canvas)
        }.isSuccess
        if (drew) {
            ticket.publishBackdrop(bitmap)
        } else {
            bitmap.recycle()
        }
    }

    fun ticket(key: Long): ViewerReturnTicket? {
        if (key == 0L) return null
        return synchronized(tickets) { tickets[key] }
    }

    fun release(key: Long) {
        if (key == 0L) return
        synchronized(tickets) {
            tickets.remove(key)?.release()
        }
    }
}

internal inline fun ViewerReturnSource?.withViewerReturn(block: () -> Unit) {
    if (this == null) return block()
    val previous = ViewerReturnRegistry.pendingSource
    ViewerReturnRegistry.pendingSource = this
    try {
        block()
    } finally {
        ViewerReturnRegistry.pendingSource = previous
    }
}
