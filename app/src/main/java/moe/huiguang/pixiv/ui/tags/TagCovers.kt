/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.tags

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import moe.huiguang.pixiv.data.model.SearchItem
import moe.huiguang.pixiv.data.model.SearchMode
import moe.huiguang.pixiv.data.model.SearchRatingFilter
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.store.ContentFilter

internal fun SearchItem.canRepresentTag(filter: ContentFilter): Boolean =
    thumbUrl.isNotBlank() && xRestrict == 0 && !filter.shouldHide(xRestrict, aiType, tags) &&
        !filter.shouldBlur(xRestrict, aiType)

@Composable
internal fun rememberTagCovers(api: PixivApi, filter: ContentFilter) =
    remember(api, filter) { TagCovers(api, filter) }

/** Resolve only composed rows. A failed request can retry when the row re-enters the list. */
internal class TagCovers(private val api: PixivApi, private val filter: ContentFilter) {
    private val urls = mutableStateMapOf<String, String>()
    private val permits = Semaphore(3)

    operator fun get(tag: String): String? = urls[tag]

    suspend fun load(tag: String): String? = permits.withPermit {
        urls[tag]?.let { return@withPermit it }
        try {
            val official = api.officialTagCover(tag)
            val url = official?.takeIf { it.isNotBlank() } ?: run {
                val allowed = filter.withoutBlockedTag(tag)
                api.searchArtworksPage(tag, SearchMode.TAG, limit = 12, rating = SearchRatingFilter.SAFE)
                    .items.firstOrNull { it.canRepresentTag(allowed) }?.thumbUrl
            }
            if (url != null) urls[tag] = url
            url
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
}
