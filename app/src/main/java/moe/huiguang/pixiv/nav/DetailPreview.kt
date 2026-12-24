/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.nav

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import coil3.BitmapImage
import moe.huiguang.pixiv.App

/** A single-use reference to a visible thumbnail. Never persist the image or send it in an Intent. */
internal class PendingCover<T : Any> {
    private data class Entry<T>(val id: String, val novel: Boolean, val key: T, val time: Long, val page: Int = 0)
    private var pending: Entry<T>? = null

    @Synchronized
    fun offer(id: String, novel: Boolean, key: T?, masked: Boolean, now: Long, page: Int = 0) {
        pending = if (masked || key == null) null else Entry(id, novel, key, now, page)
    }

    @Synchronized
    fun take(route: Route, now: Long): T? {
        val entry = pending ?: return null
        pending = null
        val matches = when (route) {
            is Route.Detail -> route.id == entry.id && (route.kind == "novel") == entry.novel && entry.page == 0
            is Route.Viewer -> !entry.novel && route.illustId == entry.id && route.page == entry.page
            is Route.NovelImageViewer -> entry.novel && route.novelId == entry.id && route.page == entry.page
            else -> false
        }
        if (!matches || now - entry.time !in 0L..3000L) return null
        return entry.key
    }

    @Synchronized
    fun clear() { pending = null }
}

@Composable
internal fun rememberDetailPreview(): BitmapPainter? {
    val page = LocalActivity.current as? PageActivity ?: return null
    val key = page.coverPreviewKey ?: return null
    return remember(page, key) {
        val loader = (page.application as App).container.imageLoader
        val image = loader.memoryCache?.get(key)?.image as? BitmapImage
        image?.bitmap?.takeUnless { it.isRecycled }?.let { BitmapPainter(it.asImageBitmap()) }
    }
}
