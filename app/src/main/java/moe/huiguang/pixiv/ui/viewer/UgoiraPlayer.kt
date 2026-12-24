/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.viewer

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.os.SystemClock
import android.util.LruCache
import android.widget.ImageView
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import moe.huiguang.pixiv.data.media.UgoiraSource

internal class UgoiraPlayback(val workId: String, val source: UgoiraSource, val localGif: String?) {
    var playing by mutableStateOf(true)
    var failed by mutableStateOf(false)
    var size by mutableStateOf(IntSize.Zero)
    var attempt by mutableIntStateOf(0)
    var percent by mutableIntStateOf(0)

    fun toggle() {
        if (failed) {
            failed = false
            percent = 0
            playing = true
            attempt++
        } else playing = !playing
    }
}

@Composable
internal fun UgoiraPlayer(player: UgoiraPlayback, modifier: Modifier) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var frame by remember(player) { mutableStateOf<Bitmap?>(null) }
    var local by remember(player) { mutableStateOf<AnimatedImageDrawable?>(null) }
    LaunchedEffect(player, player.attempt, lifecycle) {
        try {
            if (player.localGif != null) {
                val drawable = withContext(Dispatchers.IO) {
                    val source = ImageDecoder.createSource(context.contentResolver, player.localGif.toUri())
                    ImageDecoder.decodeDrawable(source) as AnimatedImageDrawable
                }
                drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                local = drawable
                player.size = IntSize(drawable.intrinsicWidth, drawable.intrinsicHeight)
                lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                    try {
                        snapshotFlow { player.playing }.collect { if (it) drawable.start() else drawable.stop() }
                    } finally {
                        drawable.stop()
                    }
                }
            } else {
                player.source.withFrames(context.cacheDir, player.workId, progress = { _, fraction ->
                    player.percent = (fraction * 100).toInt().coerceIn(0, 99)
                }) { frames ->
                    val recent = object : LruCache<Int, Bitmap>(16 * 1024 * 1024) {
                        override fun sizeOf(key: Int, value: Bitmap) = value.allocationByteCount
                    }
                    var index = 0
                    lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                        snapshotFlow { player.playing }.collectLatest { playing ->
                            if (!playing && frame != null) return@collectLatest
                            var nextAt = SystemClock.uptimeMillis()
                            while (isActive) {
                                val bitmap = recent.get(index) ?: frames.decode(index).also { recent.put(index, it) }
                                delay((nextAt - SystemClock.uptimeMillis()).coerceAtLeast(0))
                                frame = bitmap
                                player.size = IntSize(bitmap.width, bitmap.height)
                                nextAt = SystemClock.uptimeMillis() + frames.delayMs(index)
                                index = (index + 1) % frames.count
                                if (!playing) break
                            }
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            player.failed = true
        }
    }
    frame?.let { Image(it.asImageBitmap(), null, modifier, contentScale = ContentScale.Fit) }
    local?.let { drawable ->
        AndroidView(
            factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.FIT_CENTER } },
            modifier = modifier,
            update = { it.setImageDrawable(drawable) },
        )
    }
}
