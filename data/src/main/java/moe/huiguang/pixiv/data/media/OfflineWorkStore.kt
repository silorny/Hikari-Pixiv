/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.media

import android.content.Context
import android.net.Uri
import moe.huiguang.pixiv.data.model.IllustDetail
import moe.huiguang.pixiv.data.model.IllustPage
import moe.huiguang.pixiv.data.model.NovelDetail
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Locally saved artwork metadata paired with verified `content://` page URIs for offline viewing. */
data class OfflineIllustRecord(
    val detail: IllustDetail,
    val pages: List<IllustPage>,
    val localPageUris: Map<Int, String>,
    val updatedAt: Long,
    val localPageFingerprints: Map<Int, VerifiedFileFingerprint> = emptyMap(),
) {
    val hasAllVerifiedPages: Boolean
        get() = if (detail.illustType == 2) localGifUri != null else detail.pageCount > 0 &&
            (0 until detail.pageCount).all { index ->
                localPageFingerprints[index]?.uri?.let { it == localPageUris[index] } == true
            }

    val localGifUri: String?
        get() = localPageUris[0]?.takeIf { localPageFingerprints[0]?.mimeType == "image/gif" }

    /**
     * Resolves an ordered page list whose downloaded indices prefer local `content://`
     * URIs over remote URLs, filling sparse entries when metadata is partial.
     */
    fun resolvedPages(): List<IllustPage> {
        val base = pages.ifEmpty {
            listOf(
                IllustPage(
                    regularUrl = detail.previewUrl,
                    originalUrl = detail.originalUrl,
                    width = detail.width,
                    height = detail.height,
                    smallUrl = detail.smallUrl,
                ),
            )
        }
        val maxIdx = maxOf(base.lastIndex, localPageUris.keys.maxOrNull() ?: -1)
        if (maxIdx < 0) return emptyList()
        return (0..maxIdx).map { idx ->
            val existing = base.getOrNull(idx)
            val local = localPageUris[idx]
            when {
                existing != null && local != null -> existing.copy(
                    regularUrl = local,
                    originalUrl = local,
                    smallUrl = local,
                )
                existing != null -> existing
                local != null -> IllustPage(regularUrl = local, originalUrl = local, width = 0, height = 0, smallUrl = local)
                else -> IllustPage(regularUrl = "", originalUrl = "", width = 0, height = 0, smallUrl = "")
            }
        }
    }
}

/** Locally saved novel metadata paired with exported file URI for offline viewing. */
data class OfflineNovelRecord(
    val detail: NovelDetail,
    val localFileUri: String,
    val updatedAt: Long,
    val localFileFingerprint: VerifiedFileFingerprint? = null,
)

/**
 * Lightweight on-device metadata store under `filesDir/offline_works/` so downloaded
 * artworks and novels can be inspected offline and verified against actual files on disk.
 */
class OfflineWorkStore(
    private val context: Context,
) {
    private val rootDir: File by lazy {
        File(context.applicationContext.filesDir, "offline_works").apply { mkdirs() }
    }

    fun saveIllustMetadata(detail: IllustDetail, pages: List<IllustPage>) {
        if (detail.id.isBlank()) return
        val existing = readIllustRaw(detail.id)
        val mergedUris = existing?.localPageUris.orEmpty().filterKeys { index ->
            val previous = existing?.pages?.getOrNull(index)?.originalUrl
            val current = pages.getOrNull(index)?.originalUrl
            previous == null || current == null || previous == current || !ImageDownloader.isAllowedMediaUrl(previous)
        }
        writeIllustRaw(
            OfflineIllustRecord(
                detail = detail,
                pages = pages.ifEmpty { existing?.pages.orEmpty() },
                localPageUris = mergedUris,
                updatedAt = System.currentTimeMillis(),
                localPageFingerprints = existing?.localPageFingerprints.orEmpty().filterKeys { it in mergedUris },
            ),
        )
    }

    fun recordIllustPageUris(
        workId: String,
        fallbackDetail: IllustDetail?,
        fallbackPages: List<IllustPage>,
        newPageUris: Map<Int, String>,
        newPageFingerprints: Map<Int, VerifiedFileFingerprint> = emptyMap(),
    ) {
        if (workId.isBlank() || newPageUris.isEmpty()) return
        val existing = readIllustRaw(workId)
        val detail = existing?.detail ?: fallbackDetail ?: return
        val pages = existing?.pages?.takeIf { it.isNotEmpty() } ?: fallbackPages
        val merged = existing?.localPageUris.orEmpty().toMutableMap().apply {
            putAll(newPageUris)
        }
        val mergedFps = existing?.localPageFingerprints.orEmpty().toMutableMap().apply {
            putAll(newPageFingerprints)
        }
        writeIllustRaw(
            OfflineIllustRecord(
                detail = detail,
                pages = pages,
                localPageUris = merged,
                updatedAt = System.currentTimeMillis(),
                localPageFingerprints = mergedFps,
            ),
        )
    }

    fun loadVerifiedIllust(workId: String): OfflineIllustRecord? {
        val raw = readIllustRaw(workId) ?: return null
        val verified = raw.localPageUris.filter { (idx, uri) ->
            val fp = raw.localPageFingerprints[idx]
            val check = DownloadSecurity.verifyContentUri(
                context = context,
                uriString = uri,
                expectedSha256 = fp?.sha256,
                expectedSize = fp?.byteSize,
                expectNovelText = false,
            )
            if (fp != null) {
                check.status == SingleFileVerifyStatus.VERIFIED
            } else {
                check.status == SingleFileVerifyStatus.UNVERIFIED_NO_HASH ||
                    check.status == SingleFileVerifyStatus.VERIFIED
            }
        }
        return if (verified.isEmpty()) null else raw.copy(localPageUris = verified,
            localPageFingerprints = raw.localPageFingerprints.filterKeys { it in verified })
    }

    fun saveNovelMetadata(
        detail: NovelDetail,
        localFileUri: String = "",
        localFileFingerprint: VerifiedFileFingerprint? = null,
    ) {
        if (detail.id.isBlank()) return
        val existing = readNovelRaw(detail.id)
        val resolvedUri = localFileUri.ifBlank { existing?.localFileUri.orEmpty() }
        val resolvedFp = localFileFingerprint ?: existing?.localFileFingerprint
        writeNovelRaw(
            OfflineNovelRecord(
                detail = detail,
                localFileUri = resolvedUri,
                updatedAt = System.currentTimeMillis(),
                localFileFingerprint = resolvedFp,
            ),
        )
    }

    fun loadVerifiedNovel(workId: String): OfflineNovelRecord? {
        val raw = readNovelRaw(workId) ?: return null
        if (raw.localFileUri.isBlank()) return null
        val fp = raw.localFileFingerprint ?: return null
        val check = DownloadSecurity.verifyContentUri(
            context = context,
            uriString = raw.localFileUri,
            expectedSha256 = fp.sha256,
            expectedSize = fp.byteSize,
            expectNovelText = true,
        )
        return if (check.status == SingleFileVerifyStatus.VERIFIED) raw else null
    }

    private fun illustFile(workId: String): File = File(rootDir, "illust_${sanitizeFileId(workId)}.json")

    private fun novelFile(workId: String): File = File(rootDir, "novel_${sanitizeFileId(workId)}.json")

    private fun sanitizeFileId(id: String): String = id.replace(Regex("[^A-Za-z0-9_-]"), "_")

    internal fun readIllustRaw(workId: String): OfflineIllustRecord? = runCatching {
        OfflineJson.decodeIllust(JSONObject(illustFile(workId).readText()))
    }.getOrNull()

    private fun writeIllustRaw(record: OfflineIllustRecord) {
        runCatching { illustFile(record.detail.id).replaceAtomically(OfflineJson.encodeIllust(record).toString()) }
    }

    private fun readNovelRaw(workId: String): OfflineNovelRecord? = runCatching {
        OfflineJson.decodeNovel(JSONObject(novelFile(workId).readText()))
    }.getOrNull()

    private fun writeNovelRaw(record: OfflineNovelRecord) {
        runCatching { novelFile(record.detail.id).replaceAtomically(OfflineJson.encodeNovel(record).toString()) }
    }

    companion object {
        fun isContentUriReadable(context: Context, uriString: String): Boolean {
            if (uriString.isBlank()) return false
            val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return false
            val resolver = context.contentResolver
            val afdReadable = runCatching {
                resolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    afd.length != 0L
                }
            }.getOrNull()
            if (afdReadable == true) return true
            if (afdReadable == false) return false
            return runCatching {
                resolver.openInputStream(uri)?.use { true } ?: false
            }.getOrDefault(false)
        }
    }
}

internal object OfflineJson {
    private fun readStringMap(obj: JSONObject?): Map<String, String> {
        if (obj == null) return emptyMap()
        val out = LinkedHashMap<String, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.optString(k).trim()
            if (k.isNotEmpty() && v.isNotEmpty()) out[k] = v
        }
        return out
    }

    private fun writeStringMap(map: Map<String, String>): JSONObject = JSONObject().apply {
        map.forEach { (k, v) -> if (k.isNotEmpty() && v.isNotEmpty()) put(k, v) }
    }

    fun decodeIllust(json: JSONObject): OfflineIllustRecord {
        val d = json.getJSONObject("detail")
        val tagsArray = d.optJSONArray("tags")
        val tags = buildList {
            if (tagsArray != null) {
                for (i in 0 until tagsArray.length()) {
                    add(tagsArray.optString(i))
                }
            }
        }
        val detail = IllustDetail(
            id = d.getString("id"),
            title = d.optString("title"),
            userId = d.optString("userId"),
            userName = d.optString("userName"),
            thumbUrl = d.optString("thumbUrl"),
            previewUrl = d.optString("previewUrl"),
            originalUrl = d.optString("originalUrl"),
            pageCount = d.optInt("pageCount", 1),
            illustType = d.optInt("illustType", 0),
            xRestrict = d.optInt("xRestrict", 0),
            width = d.optInt("width", 0),
            height = d.optInt("height", 0),
            tags = tags,
            bookmarkCount = d.optInt("bookmarkCount", 0),
            likeCount = d.optInt("likeCount", 0),
            viewCount = d.optInt("viewCount", 0),
            createDate = d.optString("createDate"),
            description = d.optString("description"),
            userAvatarUrl = d.optString("userAvatarUrl"),
            smallUrl = d.optString("smallUrl"),
            aiType = d.optInt("aiType", 0),
            tagTranslations = readStringMap(d.optJSONObject("tagTranslations")),
        )
        val pagesArray = json.optJSONArray("pages")
        val pages = buildList {
            if (pagesArray != null) {
                for (i in 0 until pagesArray.length()) {
                    val p = pagesArray.optJSONObject(i) ?: continue
                    add(
                        IllustPage(
                            regularUrl = p.optString("regularUrl"),
                            originalUrl = p.optString("originalUrl"),
                            width = p.optInt("width", 0),
                            height = p.optInt("height", 0),
                            smallUrl = p.optString("smallUrl"),
                        ),
                    )
                }
            }
        }
        val urisObj = json.optJSONObject("localPageUris")
        val uris = buildMap {
            if (urisObj != null) {
                val keys = urisObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val idx = key.toIntOrNull() ?: continue
                    val value = urisObj.optString(key)
                    if (value.isNotBlank()) put(idx, value)
                }
            }
        }
        val fpsObj = json.optJSONObject("localPageFingerprints")
        val fps = buildMap {
            if (fpsObj != null) {
                val keys = fpsObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val idx = key.toIntOrNull() ?: continue
                    val fpObj = fpsObj.optJSONObject(key) ?: continue
                    readFingerprint(fpObj)?.let { put(idx, it) }
                }
            }
        }
        return OfflineIllustRecord(
            detail = detail,
            pages = pages,
            localPageUris = uris,
            updatedAt = json.optLong("updatedAt"),
            localPageFingerprints = fps,
        )
    }

    fun encodeIllust(record: OfflineIllustRecord): JSONObject {
        val d = record.detail
        val detailJson = JSONObject().apply {
            put("id", d.id)
            put("title", d.title)
            put("userId", d.userId)
            put("userName", d.userName)
            put("thumbUrl", d.thumbUrl)
            put("previewUrl", d.previewUrl)
            put("originalUrl", d.originalUrl)
            put("pageCount", d.pageCount)
            put("illustType", d.illustType)
            put("xRestrict", d.xRestrict)
            put("width", d.width)
            put("height", d.height)
            put("tags", JSONArray().apply { d.tags.forEach(::put) })
            put("bookmarkCount", d.bookmarkCount)
            put("likeCount", d.likeCount)
            put("viewCount", d.viewCount)
            put("createDate", d.createDate)
            put("description", d.description)
            put("userAvatarUrl", d.userAvatarUrl)
            put("smallUrl", d.smallUrl)
            put("aiType", d.aiType)
            if (d.tagTranslations.isNotEmpty()) put("tagTranslations", writeStringMap(d.tagTranslations))
        }
        val pagesJson = JSONArray().apply {
            record.pages.forEach { p ->
                put(
                    JSONObject().apply {
                        put("regularUrl", p.regularUrl)
                        put("originalUrl", p.originalUrl)
                        put("width", p.width)
                        put("height", p.height)
                        put("smallUrl", p.smallUrl)
                    },
                )
            }
        }
        val urisJson = JSONObject().apply {
            record.localPageUris.forEach { (idx, uri) -> put(idx.toString(), uri) }
        }
        val fpsJson = JSONObject().apply {
            record.localPageFingerprints.forEach { (idx, fp) -> put(idx.toString(), writeFingerprint(fp)) }
        }
        return JSONObject().apply {
            put("detail", detailJson)
            put("pages", pagesJson)
            put("localPageUris", urisJson)
            if (record.localPageFingerprints.isNotEmpty()) put("localPageFingerprints", fpsJson)
            put("updatedAt", record.updatedAt)
        }
    }

    fun decodeNovel(json: JSONObject): OfflineNovelRecord {
        val d = json.getJSONObject("detail")
        val tagsArray = d.optJSONArray("tags")
        val tags = buildList {
            if (tagsArray != null) {
                for (i in 0 until tagsArray.length()) add(tagsArray.optString(i))
            }
        }
        val detail = NovelDetail(
            id = d.getString("id"),
            title = d.optString("title"),
            userId = d.optString("userId"),
            userName = d.optString("userName"),
            coverUrl = d.optString("coverUrl"),
            description = d.optString("description"),
            content = d.optString("content"),
            embeddedImages = emptyMap(),
            tags = tags,
            xRestrict = d.optInt("xRestrict", 0),
            isLoginOnly = d.optBoolean("isLoginOnly", false),
            characterCount = d.optInt("characterCount", 0),
            readingTime = d.optInt("readingTime", 0),
            bookmarkCount = d.optInt("bookmarkCount", 0),
            likeCount = d.optInt("likeCount", 0),
            viewCount = d.optInt("viewCount", 0),
            createDate = d.optString("createDate"),
            aiType = d.optInt("aiType", 0),
            tagTranslations = readStringMap(d.optJSONObject("tagTranslations")),
        )
        return OfflineNovelRecord(
            detail = detail,
            localFileUri = json.optString("localFileUri"),
            updatedAt = json.optLong("updatedAt"),
            localFileFingerprint = json.optJSONObject("localFileFingerprint")?.let(::readFingerprint),
        )
    }

    fun encodeNovel(record: OfflineNovelRecord): JSONObject {
        val d = record.detail
        val detailJson = JSONObject().apply {
            put("id", d.id)
            put("title", d.title)
            put("userId", d.userId)
            put("userName", d.userName)
            put("coverUrl", d.coverUrl)
            put("description", d.description)
            put("content", d.content)
            put("tags", JSONArray().apply { d.tags.forEach(::put) })
            put("xRestrict", d.xRestrict)
            put("isLoginOnly", d.isLoginOnly)
            put("characterCount", d.characterCount)
            put("readingTime", d.readingTime)
            put("bookmarkCount", d.bookmarkCount)
            put("likeCount", d.likeCount)
            put("viewCount", d.viewCount)
            put("createDate", d.createDate)
            put("aiType", d.aiType)
            if (d.tagTranslations.isNotEmpty()) put("tagTranslations", writeStringMap(d.tagTranslations))
        }
        return JSONObject().apply {
            put("detail", detailJson)
            put("localFileUri", record.localFileUri)
            record.localFileFingerprint?.let { put("localFileFingerprint", writeFingerprint(it)) }
            put("updatedAt", record.updatedAt)
        }
    }

    fun readFingerprint(o: JSONObject): VerifiedFileFingerprint? {
        val sha = o.optString("h").trim().lowercase()
        val size = o.optLong("s", 0L)
        if (sha.isEmpty() || size <= 0L) return null
        return VerifiedFileFingerprint(
            uri = o.optString("u"),
            sha256 = sha,
            byteSize = size,
            mimeType = o.optString("m"),
            lastModifiedSec = o.optLong("t", 0L),
        )
    }

    fun writeFingerprint(fp: VerifiedFileFingerprint): JSONObject = JSONObject().apply {
        if (fp.uri.isNotEmpty()) put("u", fp.uri)
        put("h", fp.sha256.trim().lowercase())
        put("s", fp.byteSize)
        if (fp.mimeType.isNotEmpty()) put("m", fp.mimeType)
        if (fp.lastModifiedSec > 0L) put("t", fp.lastModifiedSec)
    }
}
