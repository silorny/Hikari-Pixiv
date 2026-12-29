/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.fanbox

import moe.huiguang.pixiv.data.model.IllustPage

/**
 * Bounded in-memory LRU cache holding ordered multi-image page lists for
 * [moe.huiguang.pixiv.nav.Route.FanboxImageViewer] so tapping any image in a
 * FANBOX post supports full swipeable gallery viewing without URL bloat in Intent extras.
 */
class FanboxGalleryCache(private val maxEntries: Int = 16) {
    private val map = object : LinkedHashMap<String, List<IllustPage>>(maxEntries, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<IllustPage>>?): Boolean =
            size > maxEntries
    }

    @Synchronized
    fun put(galleryId: String, pages: List<IllustPage>) {
        if (galleryId.isBlank() || pages.isEmpty()) return
        map[galleryId] = pages.toList()
    }

    @Synchronized
    fun get(galleryId: String): List<IllustPage>? = map[galleryId]

    @Synchronized
    fun clear() {
        map.clear()
    }
}
