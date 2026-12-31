/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.store

import moe.huiguang.pixiv.data.model.HomeFeed
import moe.huiguang.pixiv.data.model.HomeFeedCodec
import org.json.JSONObject

/**
 * Last home feed, keyed by the account it belongs to.
 *
 * The owner check matters: after logging out the cached personalised feed must
 * not leak back into the guest view.
 */
class HomeFeedCache(private val store: KeyValueStore) {

    fun load(ownerId: String?): HomeFeed? {
        val raw = store.getString(KEY) ?: return null
        val payload = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        if (payload.optString("owner") != (ownerId ?: GUEST)) return null
        return HomeFeedCodec.decode(payload.optString("feed"))
    }

    fun save(ownerId: String?, feed: HomeFeed) {
        if (feed.isEmpty) return
        val payload = JSONObject()
            .put("owner", ownerId ?: GUEST)
            .put("feed", HomeFeedCodec.encode(feed))
        store.putString(KEY, payload.toString())
    }

    fun clear() {
        store.remove(KEY)
    }

    fun estimatedSizeBytes(): Long {
        return store.getString(KEY)?.toByteArray(Charsets.UTF_8)?.size?.toLong() ?: 0L
    }

    private companion object {
        const val KEY = "home_feed_cache"
        const val GUEST = "guest"
    }
}
