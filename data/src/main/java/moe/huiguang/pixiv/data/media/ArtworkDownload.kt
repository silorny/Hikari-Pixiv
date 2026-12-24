/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.media

import moe.huiguang.pixiv.data.model.IllustPage
import moe.huiguang.pixiv.data.net.PixivException

/** Local viewer URIs describe presentation, never HTTP sources or proof of a completed page. */
internal suspend fun DownloadTaskSnapshot.prepareArtwork(
    stored: OfflineIllustRecord?,
    verify: (DownloadTaskSnapshot) -> DownloadTaskSnapshot,
    refresh: suspend () -> List<IllustPage>,
): DownloadTaskSnapshot {
    val r = request
    val gif = r.illustType == 2
    val requested = r.items.filterIsInstance<DownloadPageTarget.RemoteImage>().associateBy { it.pageIndex }
    val count = if (gif) 1 else maxOf(r.offlineIllust?.pageCount ?: 0, r.offlinePages.size,
        (requested.keys.maxOrNull() ?: -1) + 1)
    val indices = if (r.allPages) (0 until count).toList() else requested.keys.toList()
    val pages = List(count) { i ->
        val incoming = r.offlinePages.getOrNull(i)
        val old = stored?.pages?.getOrNull(i)
        val url = listOfNotNull(requested[i]?.url, incoming?.originalUrl, old?.originalUrl,
            r.offlineIllust?.originalUrl?.takeIf { i == 0 }).firstOrNull(ImageDownloader::isAllowedMediaUrl).orEmpty()
        val base = incoming?.takeIf { ImageDownloader.isAllowedMediaUrl(it.originalUrl) } ?: old ?: incoming
        base?.copy(originalUrl = url) ?: IllustPage(url, url, 0, 0)
    }.toMutableList()
    val candidates = buildMap {
        for (i in indices) {
            val old = stored?.pages?.getOrNull(i)?.originalUrl.orEmpty()
            val changed = ImageDownloader.isAllowedMediaUrl(old) && old != pages[i].originalUrl
            val fp = pageFingerprints[i] ?: stored?.localPageFingerprints?.get(i)?.takeIf {
                !r.forceRedownload && !changed && it.uri == stored.localPageUris[i]
            } ?: continue
            if (!gif || fp.mimeType == "image/gif") put(i, fp)
        }
    }
    val checked = verify(copy(pageFingerprints = candidates))
    if (!gif && indices.any { it !in checked.completedIndices && pages[it].originalUrl.isEmpty() }) {
        val remote = refresh()
        for (i in indices) {
            if (i in checked.completedIndices || pages[i].originalUrl.isNotEmpty()) continue
            pages[i] = remote.getOrNull(i)?.takeIf { ImageDownloader.isAllowedMediaUrl(it.originalUrl) }
                ?: throw PixivException("Original page unavailable")
        }
    }
    val items = indices.map { DownloadPageTarget.RemoteImage(it, pages[it].originalUrl) }
    val updated = r.copy(items = items, offlinePages = pages)
    return checked.copy(request = updated, progressFraction = checked.completedCount.toFloat() / items.size.coerceAtLeast(1))
}
