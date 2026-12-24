/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.media

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

fun downloadPartsDirectory(root: File, account: String) =
    File(root, "download-parts/" + DownloadSecurity.computeSha256Hex(account.toByteArray()))

/** The manifest is the commit point. Immutable payloads (including novel text) are written once. */
internal class DownloadQueueStore(private val root: File, account: String) {
    private val key = accountKey(account)
    private val directory = File(root, "download-queues/$key")
    private val manifest = File(directory, "queue.json")
    val parts = downloadPartsDirectory(root, account)

    private fun payload(id: String): File {
        require(UUID.fromString(id).toString() == id)
        return File(directory, "$id.task")
    }

    fun save(tasks: List<DownloadTaskSnapshot>) {
        directory.mkdirs()
        val live = mutableSetOf<String>()
        val queue = JSONArray()
        for (task in tasks) {
            val file = payload(task.id)
            if (!file.isFile) file.replaceAtomically(encodeRequest(task.request).toString())
            live.add(file.name)
            queue.put(JSONObject().apply {
                put("id", task.id)
                put("created", task.createdAt)
                put("paused", task.status == DownloadTaskStatus.PAUSED)
                put("path", task.lastSavedPath)
                put("files", JSONObject().apply {
                    task.pageFingerprints.forEach { (idx, fp) -> put(idx.toString(), OfflineJson.writeFingerprint(fp)) }
                })
            })
        }
        manifest.replaceAtomically(queue.toString())
        directory.listFiles()?.filter { it.name.endsWith(".task") && it.name !in live }?.forEach { it.delete() }
    }

    fun load(): List<DownloadTaskSnapshot> {
        if (!manifest.exists()) return emptyList()
        val queue = runCatching { JSONArray(manifest.readText()) }.getOrNull() ?: return emptyList()
        val tasks = (0 until queue.length()).mapNotNull { index ->
            runCatching {
                val entry = queue.getJSONObject(index)
                val id = entry.getString("id")
                val request = decodeRequest(JSONObject(payload(id).readText()))
                val files = entry.getJSONObject("files")
                val fingerprints = buildMap {
                    for (item in request.items) {
                        val fp = files.optJSONObject(item.pageIndex.toString())?.let(OfflineJson::readFingerprint)
                        if (fp != null) put(item.pageIndex, fp)
                    }
                }
                DownloadTaskSnapshot(
                    id, request,
                    if (entry.getBoolean("paused")) DownloadTaskStatus.PAUSED else DownloadTaskStatus.DOWNLOADING,
                    createdAt = entry.getLong("created"), lastSavedPath = entry.optString("path"),
                    pageFingerprints = fingerprints,
                )
            }.getOrNull()
        }.distinctBy { it.id }
        return tasks
    }

    private fun encodeRequest(r: DownloadWorkRequest) = JSONObject().apply {
        put("work", r.workId)
        put("kind", r.kind)
        put("type", r.illustType)
        put("title", r.title)
        put("author", r.userName)
        put("uid", r.userId)
        put("thumb", r.thumbUrl)
        put("restrict", r.xRestrict)
        put("ai", r.aiType)
        put("label", r.typeLabel)
        put("all", r.allPages)
        put("force", r.forceRedownload)
        put("items", JSONArray().apply {
            r.items.forEach { item ->
                put(JSONObject().apply {
                    put("index", item.pageIndex)
                    when (item) {
                        is DownloadPageTarget.RemoteImage -> put("url", item.url)
                        is DownloadPageTarget.TextFile -> put("text", item.content).put("ext", item.extension)
                    }
                })
            }
        })
        r.offlineIllust?.let { put("illust", OfflineJson.encodeIllust(OfflineIllustRecord(it, r.offlinePages, emptyMap(), 0))) }
        r.offlineNovel?.let { put("novel", OfflineJson.encodeNovel(OfflineNovelRecord(it, "", 0))) }
    }

    private fun decodeRequest(data: JSONObject): DownloadWorkRequest = with(data) {
        val illust = optJSONObject("illust")?.let(OfflineJson::decodeIllust)
        val array = getJSONArray("items")
        val items = List(array.length()) { i ->
            val item = array.getJSONObject(i)
            val page = item.getInt("index")
            require(page >= 0)
            if (item.has("url")) DownloadPageTarget.RemoteImage(page, item.getString("url"))
            else DownloadPageTarget.TextFile(page, item.getString("text"), item.getString("ext"))
        }
        require(items.isNotEmpty() && items.distinctBy { it.pageIndex }.size == items.size)
        DownloadWorkRequest(
            workId = getString("work"), kind = getString("kind"), illustType = getInt("type"),
            title = getString("title"), userName = getString("author"), userId = getString("uid"),
            thumbUrl = getString("thumb"), xRestrict = getInt("restrict"), aiType = getInt("ai"),
            typeLabel = getString("label"), items = items,
            allPages = optBoolean("all"), forceRedownload = optBoolean("force"),
            offlineIllust = illust?.detail, offlinePages = illust?.pages.orEmpty(),
            offlineNovel = optJSONObject("novel")?.let(OfflineJson::decodeNovel)?.detail,
        )
    }

    companion object {
        private fun accountKey(id: String) = DownloadSecurity.computeSha256Hex(id.toByteArray())

        fun pruneRemovedAccounts(root: File, retained: Set<String>) {
            val keys = retained.map(::accountKey).toSet()
            for (parent in listOf("download-queues", "download-parts")) {
                File(root, parent).listFiles()?.filter { it.name.matches(Regex("[a-f0-9]{64}")) && it.name !in keys }
                    ?.forEach { folder ->
                        folder.listFiles()?.filter { it.isFile }?.forEach { it.delete() }
                        folder.listFiles()?.filter { it.name.startsWith("ugoira-") }?.forEach { zip ->
                            zip.listFiles()?.filter { it.isFile }?.forEach { it.delete() }
                            zip.delete()
                        }
                        folder.delete()
                    }
            }
        }
    }
}

internal fun DownloadTaskSnapshot.verifiedPages(verify: (VerifiedFileFingerprint) -> Boolean): DownloadTaskSnapshot {
    val valid = pageFingerprints.filterValues(verify)
    return copy(completedIndices = valid.keys, savedUris = valid.toSortedMap().values.map { it.uri },
        pageFingerprints = valid, progressFraction = valid.size.toFloat() / totalCount.coerceAtLeast(1))
}
