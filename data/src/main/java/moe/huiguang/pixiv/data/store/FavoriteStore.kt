/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.store

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import moe.huiguang.pixiv.data.model.WatchedSeriesUpdate
import org.json.JSONArray
import org.json.JSONObject

/**
 * On-device favourites.
 *
 * Pixiv's *add bookmark* endpoint is a CSRF-protected POST that needs the page's
 * token; that is not implemented yet, so the star on the detail page stores the
 * work locally. The cloud bookmark list is still read from the API (P7).
 */
data class FavoriteEntry(
    val id: String,
    val title: String,
    val thumbUrl: String,
    val userName: String,
    val userId: String,
    /** `illust` or `novel`. */
    val kind: String,
    val savedAt: Long,
    /** 0 = illustration, 1 = manga, 2 = ugoira; novels use -1. */
    val illustType: Int = 0,
)

class FavoriteStore(private val store: KeyValueStore) {

    private val _items = MutableStateFlow(load())
    val items: StateFlow<List<FavoriteEntry>> = _items.asStateFlow()

    private val _followedAuthors = MutableStateFlow(loadStringSet(KEY_FOLLOWED))
    val followedAuthors: StateFlow<Set<String>> = _followedAuthors.asStateFlow()

    private val _followedSeries = MutableStateFlow(loadStringSet(KEY_FOLLOWED_SERIES))
    val followedSeries: StateFlow<Set<String>> = _followedSeries.asStateFlow()

    private val _followedMangaSeries = MutableStateFlow(loadStringSet(KEY_FOLLOWED_MANGA_SERIES))
    val followedMangaSeries: StateFlow<Set<String>> = _followedMangaSeries.asStateFlow()

    private val _watchedSeriesCache = MutableStateFlow(loadWatchedSeriesCache())
    val watchedSeriesCache: StateFlow<List<WatchedSeriesUpdate>> = _watchedSeriesCache.asStateFlow()

    private val _visitedSeriesKeys = MutableStateFlow(loadVisitedSeriesKeys())
    val visitedSeriesKeys: StateFlow<Map<String, String>> = _visitedSeriesKeys.asStateFlow()

    fun isFavorite(id: String): Boolean = _items.value.any { it.id == id }

    fun isFollowed(authorId: String): Boolean = authorId in _followedAuthors.value

    fun isSeriesFollowed(seriesId: String): Boolean = seriesId in _followedSeries.value

    fun isMangaSeriesFollowed(seriesId: String): Boolean = seriesId in _followedMangaSeries.value

    fun setSeriesFollowed(seriesId: String, followed: Boolean) {
        if (seriesId.isEmpty()) return
        val exists = seriesId in _followedSeries.value
        if (followed == exists) return
        val next = if (followed) _followedSeries.value + seriesId else _followedSeries.value - seriesId
        saveStringSet(KEY_FOLLOWED_SERIES, next)
        _followedSeries.value = next
    }

    fun setMangaSeriesFollowed(seriesId: String, followed: Boolean) {
        if (seriesId.isEmpty()) return
        val exists = seriesId in _followedMangaSeries.value
        if (followed == exists) return
        val next = if (followed) _followedMangaSeries.value + seriesId else _followedMangaSeries.value - seriesId
        saveStringSet(KEY_FOLLOWED_MANGA_SERIES, next)
        _followedMangaSeries.value = next
    }

    fun replaceFollowedSeries(ids: Set<String>) {
        val cleaned = ids.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        saveStringSet(KEY_FOLLOWED_SERIES, cleaned)
        _followedSeries.value = cleaned
    }

    fun mergeFollowedSeries(ids: Set<String>) {
        val cleaned = ids.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        if (cleaned.isEmpty()) return
        replaceFollowedSeries(_followedSeries.value + cleaned)
    }

    fun replaceFollowedMangaSeries(ids: Set<String>) {
        val cleaned = ids.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        saveStringSet(KEY_FOLLOWED_MANGA_SERIES, cleaned)
        _followedMangaSeries.value = cleaned
    }

    fun mergeFollowedMangaSeries(ids: Set<String>) {
        val cleaned = ids.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        if (cleaned.isEmpty()) return
        replaceFollowedMangaSeries(_followedMangaSeries.value + cleaned)
    }

    fun saveWatchedSeriesCache(items: List<WatchedSeriesUpdate>) {
        val deduped = items
            .filter { it.seriesId.isNotEmpty() }
            .distinctBy { normalizeSeriesKey(it.kind, it.seriesId) }
            .take(MAX_SERIES_CACHE)
        persistWatchedSeriesCache(deduped)
    }

    fun upsertWatchedSeriesSnapshot(snapshot: WatchedSeriesUpdate) {
        if (snapshot.seriesId.isEmpty()) return
        val key = normalizeSeriesKey(snapshot.kind, snapshot.seriesId)
        val current = _watchedSeriesCache.value
        val existing = current.firstOrNull { normalizeSeriesKey(it.kind, it.seriesId) == key }
        val merged = if (existing != null) {
            snapshot.copy(
                seriesTitle = snapshot.seriesTitle.ifBlank { existing.seriesTitle },
                authorId = snapshot.authorId.ifBlank { existing.authorId },
                authorName = snapshot.authorName.ifBlank { existing.authorName },
                latestWorkId = snapshot.latestWorkId.ifBlank { existing.latestWorkId },
                latestWorkTitle = snapshot.latestWorkTitle.ifBlank { existing.latestWorkTitle },
                coverUrl = snapshot.coverUrl.ifBlank { existing.coverUrl },
                episodeCount = if (snapshot.episodeCount > 0) snapshot.episodeCount else existing.episodeCount,
            )
        } else {
            snapshot
        }
        val next = (listOf(merged) + current.filterNot { normalizeSeriesKey(it.kind, it.seriesId) == key })
            .take(MAX_SERIES_CACHE)
        persistWatchedSeriesCache(next)
    }

    fun removeWatchedSeriesSnapshot(kind: String, seriesId: String) {
        if (seriesId.isEmpty()) return
        val key = normalizeSeriesKey(kind, seriesId)
        val next = _watchedSeriesCache.value.filterNot { normalizeSeriesKey(it.kind, it.seriesId) == key }
        if (next.size != _watchedSeriesCache.value.size) {
            persistWatchedSeriesCache(next)
        }
    }

    fun markSeriesVisited(kind: String, seriesId: String, seenKey: String) {
        if (seriesId.isEmpty() || seenKey.isEmpty()) return
        val key = normalizeSeriesKey(kind, seriesId)
        if (_visitedSeriesKeys.value[key] == seenKey) return
        val next = LinkedHashMap(_visitedSeriesKeys.value).apply { put(key, seenKey) }
        saveStringMap(KEY_VISITED_SERIES_KEYS, next)
        _visitedSeriesKeys.value = next
    }

    /** True when the user previously visited this series and a newer episode/snapshot is available. */
    fun hasUnseenSeriesUpdate(update: WatchedSeriesUpdate): Boolean {
        val key = normalizeSeriesKey(update.kind, update.seriesId)
        val lastVisited = _visitedSeriesKeys.value[key] ?: return false
        return lastVisited != update.seenKey
    }

    /** @return `true` when the author ended up followed. */
    fun toggleFollow(authorId: String): Boolean {
        if (authorId.isEmpty()) return false
        val target = authorId !in _followedAuthors.value
        setFollowed(authorId, target)
        return target
    }

    fun setFollowed(authorId: String, followed: Boolean) {
        if (authorId.isEmpty()) return
        val exists = authorId in _followedAuthors.value
        if (followed == exists) return
        val next = if (followed) _followedAuthors.value + authorId else _followedAuthors.value - authorId
        val array = JSONArray()
        next.forEach { array.put(it) }
        store.putString(KEY_FOLLOWED, array.toString())
        _followedAuthors.value = next
    }

    /** @return `true` when the work ended up favourited. */
    fun toggle(entry: FavoriteEntry): Boolean {
        val exists = isFavorite(entry.id)
        val next = if (exists) {
            _items.value.filterNot { it.id == entry.id }
        } else {
            (listOf(entry) + _items.value.filterNot { it.id == entry.id }).take(MAX_ENTRIES)
        }
        persist(next)
        return !exists
    }

    fun setBookmarked(entry: FavoriteEntry, bookmarked: Boolean) {
        val exists = isFavorite(entry.id)
        if (bookmarked == exists) return
        val next = if (bookmarked) {
            (listOf(entry) + _items.value.filterNot { it.id == entry.id }).take(MAX_ENTRIES)
        } else {
            _items.value.filterNot { it.id == entry.id }
        }
        persist(next)
    }

    fun remove(id: String) {
        persist(_items.value.filterNot { it.id == id })
    }

    fun clear() {
        store.remove(KEY)
        store.remove(KEY_FOLLOWED)
        store.remove(KEY_FOLLOWED_SERIES)
        store.remove(KEY_FOLLOWED_MANGA_SERIES)
        store.remove(KEY_WATCHED_SERIES_CACHE)
        store.remove(KEY_VISITED_SERIES_KEYS)
        _items.value = emptyList()
        _followedAuthors.value = emptySet()
        _followedSeries.value = emptySet()
        _followedMangaSeries.value = emptySet()
        _watchedSeriesCache.value = emptyList()
        _visitedSeriesKeys.value = emptyMap()
    }

    private fun persist(items: List<FavoriteEntry>) {
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("title", item.title)
                    put("thumb", item.thumbUrl)
                    put("user", item.userName)
                    put("uid", item.userId)
                    put("kind", item.kind)
                    put("at", item.savedAt)
                    put("type", item.illustType)
                },
            )
        }
        store.putString(KEY, array.toString())
        _items.value = items
    }

    private fun load(): List<FavoriteEntry> {
        val raw = store.getString(KEY) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val o = array.optJSONObject(i) ?: continue
                    val id = o.optString("id")
                    if (id.isEmpty()) continue
                    add(
                        FavoriteEntry(
                            id = id,
                            title = o.optString("title"),
                            thumbUrl = o.optString("thumb"),
                            userName = o.optString("user"),
                            userId = o.optString("uid"),
                            kind = o.optString("kind", "illust"),
                            savedAt = o.optLong("at"),
                            illustType = o.optInt("type", 0),
                        ),
                    )
                }
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun saveStringSet(key: String, values: Set<String>) {
        val array = JSONArray()
        values.forEach { array.put(it) }
        store.putString(key, array.toString())
    }

    private fun loadStringSet(key: String): Set<String> {
        val raw = store.getString(key) ?: return emptySet()
        return try {
            val array = JSONArray(raw)
            buildSet {
                for (i in 0 until array.length()) {
                    array.optString(i).takeIf { it.isNotEmpty() }?.let(::add)
                }
            }
        } catch (_: Exception) {
            emptySet()
        }
    }

    private fun normalizeSeriesKey(kind: String, seriesId: String): String =
        "${if (kind == "novel") "novel" else "manga"}_$seriesId"

    private fun persistWatchedSeriesCache(items: List<WatchedSeriesUpdate>) {
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject().apply {
                    put("sid", item.seriesId)
                    put("stitle", item.seriesTitle)
                    put("kind", item.kind)
                    put("aid", item.authorId)
                    put("aname", item.authorName)
                    put("wid", item.latestWorkId)
                    put("wtitle", item.latestWorkTitle)
                    put("cover", item.coverUrl)
                    put("count", item.episodeCount)
                    put("xr", item.xRestrict)
                    put("ai", item.aiType)
                },
            )
        }
        store.putString(KEY_WATCHED_SERIES_CACHE, array.toString())
        _watchedSeriesCache.value = items
    }

    private fun loadWatchedSeriesCache(): List<WatchedSeriesUpdate> {
        val raw = store.getString(KEY_WATCHED_SERIES_CACHE) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val o = array.optJSONObject(i) ?: continue
                    val sid = o.optString("sid")
                    if (sid.isEmpty()) continue
                    add(
                        WatchedSeriesUpdate(
                            seriesId = sid,
                            seriesTitle = o.optString("stitle"),
                            kind = o.optString("kind", "novel"),
                            authorId = o.optString("aid"),
                            authorName = o.optString("aname"),
                            latestWorkId = o.optString("wid"),
                            latestWorkTitle = o.optString("wtitle"),
                            coverUrl = o.optString("cover"),
                            episodeCount = o.optInt("count", 0),
                            xRestrict = o.optInt("xr", 0),
                            aiType = o.optInt("ai", 0),
                        ),
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveStringMap(key: String, values: Map<String, String>) {
        val obj = JSONObject()
        values.forEach { (k, v) -> obj.put(k, v) }
        store.putString(key, obj.toString())
    }

    private fun loadVisitedSeriesKeys(): Map<String, String> {
        val raw = store.getString(KEY_VISITED_SERIES_KEYS) ?: return emptyMap()
        return try {
            val obj = JSONObject(raw)
            val keys = obj.keys()
            buildMap {
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = obj.optString(k)
                    if (k.isNotEmpty() && v.isNotEmpty()) put(k, v)
                }
            }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    companion object {
        const val KEY = "favorites"
        const val KEY_FOLLOWED = "followed_authors"
        const val KEY_FOLLOWED_SERIES = "followed_series"
        const val KEY_FOLLOWED_MANGA_SERIES = "followed_manga_series"
        const val KEY_WATCHED_SERIES_CACHE = "watched_series_cache"
        const val KEY_VISITED_SERIES_KEYS = "visited_series_keys"
        const val MAX_ENTRIES = 200
        const val MAX_SERIES_CACHE = 120
    }
}
