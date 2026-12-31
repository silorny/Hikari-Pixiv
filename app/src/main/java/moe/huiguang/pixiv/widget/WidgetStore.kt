/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.widget

import android.content.Context
import moe.huiguang.pixiv.data.store.KeyValueStore
import moe.huiguang.pixiv.data.store.SharedPreferencesStore
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persistent storage for widget global preferences, per-instance configs, and
 * owner-isolated candidate pool snapshots.
 *
 * Uses [KeyValueStore] so all serialization and privacy-isolation rules are
 * directly unit-testable on the JVM.
 */
class WidgetStore(private val store: KeyValueStore) {

    fun globalPrefs(): WidgetGlobalPrefs {
        val raw = store.getString(KEY_GLOBAL_PREFS) ?: return WidgetGlobalPrefs()
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return WidgetGlobalPrefs()
        return WidgetGlobalPrefs(
            refreshInterval = WidgetRefreshInterval.fromKey(obj.optString("refreshInterval")),
            wifiOnly = obj.optBoolean("wifiOnly", true),
            defaultPureFrame = obj.optBoolean("defaultPureFrame", false),
            allowR18 = obj.optBoolean("allowR18", false),
        )
    }

    fun saveGlobalPrefs(prefs: WidgetGlobalPrefs) {
        val obj = JSONObject()
            .put("refreshInterval", prefs.refreshInterval.key)
            .put("wifiOnly", prefs.wifiOnly)
            .put("defaultPureFrame", prefs.defaultPureFrame)
            .put("allowR18", prefs.allowR18)
        store.putString(KEY_GLOBAL_PREFS, obj.toString())
    }

    fun instanceConfig(appWidgetId: Int): WidgetInstanceConfig {
        val all = readConfigsObject()
        val obj = all.optJSONObject(appWidgetId.toString())
        val defaultPure = globalPrefs().defaultPureFrame
        if (obj == null) {
            return WidgetInstanceConfig(
                appWidgetId = appWidgetId,
                source = WidgetSource.DAILY_RANKING,
                customTag = "",
                pureFrame = defaultPure,
                cropMode = WidgetCropMode.SMART_HEAD_SAFE,
            )
        }
        return WidgetInstanceConfig(
            appWidgetId = appWidgetId,
            source = WidgetSource.fromKey(obj.optString("source")),
            customTag = obj.optString("customTag").trim(),
            pureFrame = obj.optBoolean("pureFrame", defaultPure),
            cropMode = WidgetCropMode.fromKey(obj.optString("cropMode")),
        )
    }

    fun hasInstanceConfig(appWidgetId: Int): Boolean =
        readConfigsObject().has(appWidgetId.toString())

    fun saveInstanceConfig(config: WidgetInstanceConfig) {
        val all = readConfigsObject()
        val obj = JSONObject()
            .put("source", config.source.key)
            .put("customTag", config.customTag.trim())
            .put("pureFrame", config.pureFrame)
            .put("cropMode", config.cropMode.key)
        all.put(config.appWidgetId.toString(), obj)
        store.putString(KEY_INSTANCE_CONFIGS, all.toString())
    }

    fun allConfiguredIds(): Set<Int> {
        val all = readConfigsObject()
        val out = LinkedHashSet<Int>()
        val keys = all.keys()
        while (keys.hasNext()) {
            keys.next().toIntOrNull()?.let(out::add)
        }
        return out
    }

    fun loadSnapshot(appWidgetId: Int, currentOwnerId: String?): WidgetPoolSnapshot? {
        val raw = store.getString(snapshotKey(appWidgetId)) ?: return null
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val expectedOwner = normalizeOwner(currentOwnerId)
        val storedOwner = obj.optString("ownerId", GUEST_OWNER)
        if (storedOwner != expectedOwner) return null
        val itemsArray = obj.optJSONArray("items") ?: JSONArray()
        val items = buildList(itemsArray.length()) {
            for (i in 0 until itemsArray.length()) {
                val entry = itemsArray.optJSONObject(i) ?: continue
                val id = entry.optString("id")
                if (id.isBlank()) continue
                val tagsJson = entry.optJSONArray("tags")
                val tags = if (tagsJson != null) {
                    buildList(tagsJson.length()) {
                        for (j in 0 until tagsJson.length()) {
                            val tag = tagsJson.optString(j)
                            if (tag.isNotBlank()) add(tag)
                        }
                    }
                } else {
                    emptyList()
                }
                add(
                    WidgetArtworkItem(
                        id = id,
                        kind = entry.optString("kind").ifBlank { "illust" },
                        title = entry.optString("title"),
                        userName = entry.optString("userName"),
                        thumbUrl = entry.optString("thumbUrl"),
                        fullUrl = entry.optString("fullUrl"),
                        xRestrict = entry.optInt("xRestrict", 0),
                        aiType = entry.optInt("aiType", 0),
                        tags = tags,
                        rank = entry.optInt("rank", 0),
                    ),
                )
            }
        }
        return WidgetPoolSnapshot(
            ownerId = storedOwner,
            sourceKey = obj.optString("sourceKey"),
            customTag = obj.optString("customTag"),
            items = items,
            cursor = obj.optInt("cursor", 0),
            updatedAtMs = obj.optLong("updatedAtMs", 0L),
        )
    }

    fun saveSnapshot(appWidgetId: Int, snapshot: WidgetPoolSnapshot) {
        val itemsArray = JSONArray()
        snapshot.items.forEach { item ->
            val tagsArray = JSONArray()
            item.tags.forEach(tagsArray::put)
            itemsArray.put(
                JSONObject()
                    .put("id", item.id)
                    .put("kind", item.kind)
                    .put("title", item.title)
                    .put("userName", item.userName)
                    .put("thumbUrl", item.thumbUrl)
                    .put("fullUrl", item.fullUrl)
                    .put("xRestrict", item.xRestrict)
                    .put("aiType", item.aiType)
                    .put("tags", tagsArray)
                    .put("rank", item.rank),
            )
        }
        val payload = JSONObject()
            .put("ownerId", normalizeOwner(snapshot.ownerId))
            .put("sourceKey", snapshot.sourceKey)
            .put("customTag", snapshot.customTag)
            .put("cursor", snapshot.cursor)
            .put("updatedAtMs", snapshot.updatedAtMs)
            .put("items", itemsArray)
        store.putString(snapshotKey(appWidgetId), payload.toString())
        trackSnapshotId(appWidgetId)
    }

    fun advanceCursor(appWidgetId: Int, currentOwnerId: String?, step: Int = 1): WidgetPoolSnapshot? {
        val current = loadSnapshot(appWidgetId, currentOwnerId) ?: return null
        if (current.items.isEmpty()) return current
        val advanced = current.advance(step)
        saveSnapshot(appWidgetId, advanced)
        return advanced
    }

    fun clearSnapshot(appWidgetId: Int) {
        store.remove(snapshotKey(appWidgetId))
        untrackSnapshotId(appWidgetId)
    }

    fun removeInstance(appWidgetId: Int) {
        val all = readConfigsObject()
        if (all.has(appWidgetId.toString())) {
            all.remove(appWidgetId.toString())
            store.putString(KEY_INSTANCE_CONFIGS, all.toString())
        }
        clearSnapshot(appWidgetId)
    }

    fun pruneRemovedInstances(activeIds: Set<Int>) {
        val activeKeys = activeIds.mapTo(HashSet()) { it.toString() }
        val all = readConfigsObject()
        val staleConfigKeys = buildList {
            val keys = all.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (key !in activeKeys) add(key)
            }
        }
        if (staleConfigKeys.isNotEmpty()) {
            staleConfigKeys.forEach(all::remove)
            store.putString(KEY_INSTANCE_CONFIGS, all.toString())
        }
        val tracked = readSnapshotIds()
        tracked.filter { it !in activeIds }.forEach { clearSnapshot(it) }
    }

    /** Clears snapshots bound to signed-in accounts or login-only sources. */
    fun clearAccountScopedSnapshots() {
        val tracked = readSnapshotIds()
        tracked.forEach { id ->
            val raw = store.getString(snapshotKey(id)) ?: return@forEach
            val obj = runCatching { JSONObject(raw) }.getOrNull()
            val owner = obj?.optString("ownerId", GUEST_OWNER) ?: GUEST_OWNER
            val source = WidgetSource.fromKey(obj?.optString("sourceKey"))
            if (owner != GUEST_OWNER || source.requiresLogin) {
                clearSnapshot(id)
            }
        }
    }

    fun clearAllSnapshots() {
        readSnapshotIds().forEach { id ->
            store.remove(snapshotKey(id))
        }
        store.remove(KEY_SNAPSHOT_IDS)
    }

    private fun readConfigsObject(): JSONObject {
        val raw = store.getString(KEY_INSTANCE_CONFIGS) ?: return JSONObject()
        return runCatching { JSONObject(raw) }.getOrNull() ?: JSONObject()
    }

    private fun readSnapshotIds(): Set<Int> {
        val raw = store.getString(KEY_SNAPSHOT_IDS) ?: return emptySet()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptySet()
        val out = LinkedHashSet<Int>(arr.length())
        for (i in 0 until arr.length()) {
            val id = arr.optInt(i, -1)
            if (id >= 0) out.add(id)
        }
        return out
    }

    private fun writeSnapshotIds(ids: Set<Int>) {
        val arr = JSONArray()
        ids.forEach(arr::put)
        store.putString(KEY_SNAPSHOT_IDS, arr.toString())
    }

    private fun trackSnapshotId(appWidgetId: Int) {
        val current = readSnapshotIds()
        if (appWidgetId !in current) {
            writeSnapshotIds(current + appWidgetId)
        }
    }

    private fun untrackSnapshotId(appWidgetId: Int) {
        val current = readSnapshotIds()
        if (appWidgetId in current) {
            writeSnapshotIds(current - appWidgetId)
        }
    }

    companion object {
        const val PREFS_NAME = "huiguang_widgets"
        const val GUEST_OWNER = "guest"

        private const val KEY_GLOBAL_PREFS = "widget_global_prefs"
        private const val KEY_INSTANCE_CONFIGS = "widget_instance_configs"
        private const val KEY_SNAPSHOT_IDS = "widget_snapshot_ids"
        private const val KEY_SNAPSHOT_PREFIX = "widget_snapshot_"

        internal fun normalizeOwner(ownerId: String?): String =
            ownerId?.takeIf { it.isNotBlank() } ?: GUEST_OWNER

        private fun snapshotKey(appWidgetId: Int): String = "$KEY_SNAPSHOT_PREFIX$appWidgetId"

        fun create(context: Context): WidgetStore {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return WidgetStore(SharedPreferencesStore(prefs))
        }
    }
}
