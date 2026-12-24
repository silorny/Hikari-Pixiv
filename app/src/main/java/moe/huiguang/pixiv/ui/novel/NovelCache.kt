/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.novel

import moe.huiguang.pixiv.data.model.IllustPage
import moe.huiguang.pixiv.data.model.NovelDetail

/** LRU of recently opened novels; detail → reader → back never refetches. */
class NovelCache(private val capacity: Int = 4) {

    private val entries = object : LinkedHashMap<String, NovelDetail>(capacity, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, NovelDetail>?): Boolean =
            size > capacity
    }

    private val viewerPages = object : LinkedHashMap<String, List<IllustPage>>(capacity, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<IllustPage>>?): Boolean =
            size > capacity
    }

    @Synchronized
    fun get(id: String): NovelDetail? = entries[id]

    @Synchronized
    fun put(id: String, novel: NovelDetail) {
        entries[id] = novel
    }

    @Synchronized
    fun viewerPages(id: String): List<IllustPage>? = viewerPages[id]

    @Synchronized
    fun putViewerPages(id: String, pages: List<IllustPage>) {
        if (pages.isNotEmpty()) viewerPages[id] = pages
    }

    @Synchronized
    fun clear() {
        entries.clear()
        viewerPages.clear()
    }
}
