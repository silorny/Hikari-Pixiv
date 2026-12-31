/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.store

import moe.huiguang.pixiv.data.model.CommentEmoji
import moe.huiguang.pixiv.data.model.CommentStamp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Persistent atomic JSON cache for Pixiv's global comment emoji and stamp catalogs.
 */
internal class CommentAssetsCache(
    private val file: File?,
    private val ttlMs: Long = DEFAULT_TTL_MS,
    private val clockMillis: () -> Long = System::currentTimeMillis,
) {
    private val lock = Any()
    private var loaded = false
    private var cachedEmojis: List<CommentEmoji> = emptyList()
    private var emojisUpdatedAt: Long = 0L
    private var cachedStamps: List<CommentStamp> = emptyList()
    private var stampsUpdatedAt: Long = 0L

    fun loadEmojis(allowStale: Boolean = false): List<CommentEmoji>? = synchronized(lock) {
        ensureLoadedLocked()
        if (cachedEmojis.isEmpty()) return null
        if (!allowStale && isExpired(emojisUpdatedAt)) return null
        cachedEmojis
    }

    fun saveEmojis(items: List<CommentEmoji>) {
        if (items.isEmpty()) return
        synchronized(lock) {
            ensureLoadedLocked()
            cachedEmojis = items
            emojisUpdatedAt = clockMillis()
            flushLocked()
        }
    }

    fun loadStamps(allowStale: Boolean = false): List<CommentStamp>? = synchronized(lock) {
        ensureLoadedLocked()
        if (cachedStamps.isEmpty()) return null
        if (!allowStale && isExpired(stampsUpdatedAt)) return null
        cachedStamps
    }

    fun saveStamps(items: List<CommentStamp>) {
        if (items.isEmpty()) return
        synchronized(lock) {
            ensureLoadedLocked()
            cachedStamps = items
            stampsUpdatedAt = clockMillis()
            flushLocked()
        }
    }

    fun clear() = synchronized(lock) {
        loaded = true
        cachedEmojis = emptyList()
        emojisUpdatedAt = 0L
        cachedStamps = emptyList()
        stampsUpdatedAt = 0L
        file?.let { f ->
            runCatching { f.delete() }
            runCatching { File(f.parentFile, "${f.name}.tmp").delete() }
        }
    }

    private fun isExpired(updatedAt: Long): Boolean {
        if (updatedAt <= 0L) return true
        return clockMillis() - updatedAt > ttlMs
    }

    private fun ensureLoadedLocked() {
        if (loaded) return
        loaded = true
        val target = file ?: return
        if (!target.exists()) return
        runCatching {
            val root = JSONObject(target.readText(Charsets.UTF_8))
            if (root.optInt("v") != SCHEMA_VERSION) return@runCatching
            emojisUpdatedAt = root.optLong("emojisUpdatedAt", 0L)
            stampsUpdatedAt = root.optLong("stampsUpdatedAt", 0L)
            root.optJSONArray("emojis")?.let { arr ->
                val list = ArrayList<CommentEmoji>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val slug = obj.optString("slug").trim()
                    val url = obj.optString("url").trim()
                    if (slug.isNotEmpty() && url.isNotEmpty()) {
                        list += CommentEmoji(slug, url)
                    }
                }
                cachedEmojis = list
            }
            root.optJSONArray("stamps")?.let { arr ->
                val list = ArrayList<CommentStamp>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optInt("id", -1)
                    val url = obj.optString("url").trim()
                    if (id > 0 && url.isNotEmpty()) {
                        list += CommentStamp(id, url)
                    }
                }
                cachedStamps = list
            }
        }
    }

    private fun flushLocked() {
        val target = file ?: return
        runCatching {
            val emojisJson = JSONArray()
            for (emoji in cachedEmojis) {
                emojisJson.put(
                    JSONObject()
                        .put("slug", emoji.slug)
                        .put("url", emoji.url),
                )
            }
            val stampsJson = JSONArray()
            for (stamp in cachedStamps) {
                stampsJson.put(
                    JSONObject()
                        .put("id", stamp.id)
                        .put("url", stamp.url),
                )
            }
            val payload = JSONObject()
                .put("v", SCHEMA_VERSION)
                .put("emojisUpdatedAt", emojisUpdatedAt)
                .put("stampsUpdatedAt", stampsUpdatedAt)
                .put("emojis", emojisJson)
                .put("stamps", stampsJson)
                .toString()
            target.parentFile?.mkdirs()
            val tmp = File(target.parentFile, "${target.name}.tmp")
            tmp.writeText(payload, Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                target.writeText(payload, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    companion object {
        private const val SCHEMA_VERSION = 1
        const val DEFAULT_TTL_MS = 7L * 24L * 60L * 60L * 1000L
    }
}
