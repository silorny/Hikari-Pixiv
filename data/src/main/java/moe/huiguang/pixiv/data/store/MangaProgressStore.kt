/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.store

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** Saved reading page for a multi-page manga work. */
data class MangaReadingMark(
    val workId: String,
    val page: Int,
    val totalPages: Int,
    val updatedAt: Long,
)

/**
 * Persists the last read page per manga work in `readingPrefs`, keeping the
 * newest [MAX_ENTRIES] items ordered by [MangaReadingMark.updatedAt].
 */
class MangaProgressStore(
    private val store: KeyValueStore,
    private val key: String = KEY_MANGA_MARKS,
) {
    private val _marks = MutableStateFlow(load())
    val marks: StateFlow<Map<String, MangaReadingMark>> = _marks.asStateFlow()

    fun mark(workId: String): MangaReadingMark? = _marks.value[workId]

    @Synchronized
    fun save(workId: String, page: Int, totalPages: Int, updatedAt: Long = System.currentTimeMillis()) {
        if (workId.isBlank() || totalPages <= 1) return
        val clampedPage = page.coerceIn(0, totalPages - 1)
        val entry = MangaReadingMark(
            workId = workId,
            page = clampedPage,
            totalPages = totalPages,
            updatedAt = updatedAt,
        )
        write(_marks.value + (workId to entry))
    }

    @Synchronized
    fun remove(workId: String) {
        if (!_marks.value.containsKey(workId)) return
        write(_marks.value - workId)
    }

    private fun write(next: Map<String, MangaReadingMark>) {
        val trimmed = next.entries
            .sortedByDescending { it.value.updatedAt }
            .take(MAX_ENTRIES)
            .associate { it.key to it.value }
        val array = JSONArray()
        trimmed.values.forEach { m ->
            array.put(
                JSONObject().apply {
                    put("id", m.workId)
                    put("page", m.page)
                    put("total", m.totalPages)
                    put("at", m.updatedAt)
                },
            )
        }
        store.putString(key, array.toString())
        _marks.value = trimmed
    }

    private fun load(): Map<String, MangaReadingMark> {
        val raw = store.getString(key) ?: return emptyMap()
        return try {
            val array = JSONArray(raw)
            buildMap {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    val total = obj.optInt("total", 0)
                    if (id.isBlank() || total <= 1) continue
                    val page = obj.optInt("page", 0).coerceIn(0, total - 1)
                    put(
                        id,
                        MangaReadingMark(
                            workId = id,
                            page = page,
                            totalPages = total,
                            updatedAt = obj.optLong("at", 0L),
                        ),
                    )
                }
            }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    companion object {
        const val KEY_MANGA_MARKS = "manga_reading_marks"
        const val MAX_ENTRIES = 120
    }
}
