/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.search

import moe.huiguang.pixiv.data.model.BookmarkContinuation
import moe.huiguang.pixiv.data.model.BookmarkScanMode
import moe.huiguang.pixiv.data.model.SearchItem
import moe.huiguang.pixiv.data.model.TagMetadata
import moe.huiguang.pixiv.data.model.UserSearchItem

/**
 * Process-level LRU cache for search result streams, author results, and tag metadata.
 *
 * Each work stream (artwork/illust/manga/novel), author query, and tag metadata is
 * stored independently so configuration changes, tab switches, or navigating back from
 * detail pages restore immediately without invalidating unrelated streams.
 */
class SearchResultsCache(
    private val streamCapacity: Int = 24,
    private val userCapacity: Int = 8,
    private val metadataCapacity: Int = 12,
) {

    data class StreamEntry(
        val items: List<SearchItem>,
        val nextPage: Int,
        val endReached: Boolean,
        val bookmarkContinuation: BookmarkContinuation? = null,
        val filteredByConditions: Boolean = false,
        val bookmarkScanMode: BookmarkScanMode = BookmarkScanMode.AUTO,
    )

    data class UserEntry(
        val users: List<UserSearchItem>,
        val nextPage: Int,
        val endReached: Boolean,
        val requiresLogin: Boolean = false,
    )

    private val streamEntries = object : LinkedHashMap<String, StreamEntry>(streamCapacity, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, StreamEntry>?): Boolean =
            size > streamCapacity
    }

    private val userEntries = object : LinkedHashMap<String, UserEntry>(userCapacity, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, UserEntry>?): Boolean =
            size > userCapacity
    }

    private val metadataEntries = object : LinkedHashMap<String, TagMetadata>(metadataCapacity, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, TagMetadata>?): Boolean =
            size > metadataCapacity
    }

    @Synchronized
    fun getStream(key: String): StreamEntry? = streamEntries[key]

    @Synchronized
    fun putStream(key: String, entry: StreamEntry) {
        streamEntries[key] = entry
    }

    @Synchronized
    fun removeStream(key: String) {
        streamEntries.remove(key)
    }

    @Synchronized
    fun getUsers(key: String): UserEntry? = userEntries[key]

    @Synchronized
    fun putUsers(key: String, entry: UserEntry) {
        userEntries[key] = entry
    }

    @Synchronized
    fun removeUsers(key: String) {
        userEntries.remove(key)
    }

    @Synchronized
    fun getTagMetadata(key: String): TagMetadata? = metadataEntries[key]

    @Synchronized
    fun putTagMetadata(key: String, metadata: TagMetadata) {
        metadataEntries[key] = metadata
    }

    @Synchronized
    fun clear() {
        streamEntries.clear()
        userEntries.clear()
        metadataEntries.clear()
    }
}
