/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.sync

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import moe.huiguang.pixiv.data.model.HistoryEntry
import moe.huiguang.pixiv.data.model.ReaderBookmark
import moe.huiguang.pixiv.data.model.ReadingMark
import moe.huiguang.pixiv.data.model.SearchHistoryEntry
import moe.huiguang.pixiv.data.model.normalizeHistoryTimestamp
import moe.huiguang.pixiv.data.net.WebDavClient
import moe.huiguang.pixiv.data.net.WebDavCredentials
import moe.huiguang.pixiv.data.store.FavoriteStore
import moe.huiguang.pixiv.data.store.ReadingStore
import moe.huiguang.pixiv.data.store.SettingsStore
import org.json.JSONArray
import org.json.JSONObject

data class WebDavConfig(
    val serverUrl: String,
    val username: String,
    val password: String,
    val remoteDir: String = SettingsStore.DEFAULT_WEBDAV_REMOTE_DIR,
    val passphrase: String = "",
    val encryptAllData: Boolean = true,
    val syncAccountTokens: Boolean = false,
) {
    val isConfigured: Boolean
        get() = serverUrl.isNotBlank() && username.isNotBlank() && password.isNotBlank()

    fun toCredentials(): WebDavCredentials = WebDavCredentials(
        serverUrl = serverUrl,
        username = username,
        password = password,
        remoteDir = remoteDir.trim().trim('/').ifEmpty { SettingsStore.DEFAULT_WEBDAV_REMOTE_DIR },
    )
}

enum class SyncMode {
    SMART_MERGE,
    UPLOAD_OVERWRITE,
    DOWNLOAD_OVERWRITE,
}

data class WebDavBackupEntry(
    val fileName: String,
    val createdAtMillis: Long,
    val sizeBytes: Long,
)

data class SyncResult(
    val mode: SyncMode,
    val syncedModules: List<String>,
    val encryptedModules: List<String>,
    val accountsChanged: Boolean = false,
    val backupCreated: String? = null,
    val syncedAtMillis: Long = System.currentTimeMillis(),
)

/**
 * Orchestrates encrypted WebDAV backup & sync across settings, tags, reading
 * progress/bookmarks, history, followed series, and optional account tokens.
 *
 * Privacy guarantee: `secrets.enc.json` (account OAuth tokens/cookies & custom
 * LLM API key) is ALWAYS AES-256-GCM encrypted with [SyncCrypto]; upload is
 * refused if [WebDavConfig.syncAccountTokens] is enabled without a passphrase.
 */
class WebDavSyncEngine(
    private val client: WebDavClient,
    private val settings: SettingsStore,
    private val reading: ReadingStore,
    private val favorites: FavoriteStore,
    private val onActiveAccountChanged: suspend () -> Unit = {},
) {

    suspend fun testConnection(config: WebDavConfig) {
        require(config.isConfigured) { "WebDAV server, username, and password are required" }
        client.testConnection(config.toCredentials())
    }

    // Network calls alone moving to IO is insufficient: decoding and key derivation are expensive too.
    private val writeMutex = Mutex()

    suspend fun sync(config: WebDavConfig, mode: SyncMode): SyncResult = withContext(Dispatchers.IO) {
        writeMutex.withLock { syncModules(config, mode) }
    }

    private suspend fun syncModules(config: WebDavConfig, mode: SyncMode): SyncResult {
        require(config.isConfigured) { "WebDAV server, username, and password are required" }
        if (config.syncAccountTokens && config.passphrase.isBlank() && mode != SyncMode.DOWNLOAD_OVERWRITE) {
            throw IllegalStateException("Sync passphrase is required when syncing account tokens")
        }
        if (config.encryptAllData && config.passphrase.isBlank() && mode != SyncMode.DOWNLOAD_OVERWRITE) {
            throw IllegalStateException("Sync passphrase is required when full encryption is enabled")
        }

        val creds = config.toCredentials()
        val dir = creds.remoteDir
        val remoteManifestRaw = client.getFile(creds, "$dir/$FILE_MANIFEST")?.text

        // Download & decrypt all present remote modules up front (fail-fast before local writes).
        val remoteRawMap = LinkedHashMap<String, String>()
        val remoteModulesToCheck = buildList {
            add(FILE_SETTINGS)
            add(FILE_TAGS)
            add(FILE_READING)
            add(FILE_HISTORY)
            add(FILE_DOWNLOAD_MANIFEST)
            if (config.syncAccountTokens) add(FILE_SECRETS)
        }
        val decodedRemote = LinkedHashMap<String, JSONObject>()
        if (mode != SyncMode.UPLOAD_OVERWRITE) {
            for (fileName in remoteModulesToCheck) {
                val raw = client.getFile(creds, "$dir/$fileName")?.text ?: continue
                remoteRawMap[fileName] = raw
                val plain = decodeModule(raw, config.passphrase, fileName)
                decodedRemote[fileName] = JSONObject(plain)
            }
        }

        if (mode == SyncMode.DOWNLOAD_OVERWRITE && remoteManifestRaw == null && decodedRemote.isEmpty()) {
            throw IllegalStateException("No remote backup found in '$dir'")
        }

        // If remote secrets exist and we're syncing accounts during DOWNLOAD, ensure passphrase decrypted it above.
        val syncedModules = ArrayList<String>()
        val encryptedModules = ArrayList<String>()
        var accountsChanged = false

        when (mode) {
            SyncMode.DOWNLOAD_OVERWRITE -> {
                decodedRemote[FILE_SETTINGS]?.let {
                    settings.applySyncSettingsJson(it)
                    syncedModules.add("settings")
                }
                decodedRemote[FILE_TAGS]?.let { json ->
                    settings.applySyncTags(json, merge = false)
                    syncedModules.add("tags")
                }
                decodedRemote[FILE_READING]?.let { json ->
                    val (marks, bookmarks) = decodeReadingJson(json)
                    reading.replaceAll(marks, bookmarks)
                    syncedModules.add("reading")
                }
                // Apply credentials before history so per-account history maps to the restored active account.
                if (config.syncAccountTokens) {
                    decodedRemote[FILE_SECRETS]?.let { json ->
                        accountsChanged = settings.applySyncSecretsJson(json, merge = false)
                        syncedModules.add("secrets")
                    }
                }
                decodedRemote[FILE_HISTORY]?.let { json ->
                    settings.applySyncHistoryByAccount(
                        byAccount = decodeHistoryByAccount(json.optJSONObject("historyByAccount")),
                        fallbackHistory = decodeHistoryList(json.optJSONArray("history")),
                        searchHistory = decodeSearchHistoryList(json.optJSONArray("searchHistory")),
                        merge = false,
                    )
                    if (json.has("fanboxHistory") || json.has("fanboxSearchHistory")) {
                        settings.applySyncFanboxHistory(
                            history = decodeHistoryList(json.optJSONArray("fanboxHistory")),
                            searchHistory = stringList(json.optJSONArray("fanboxSearchHistory")),
                            merge = false,
                        )
                    }
                    favorites.replaceFollowedSeries(stringList(json.optJSONArray("followedSeries")).toSet())
                    if (json.has("followedMangaSeries")) {
                        favorites.replaceFollowedMangaSeries(stringList(json.optJSONArray("followedMangaSeries")).toSet())
                    }
                    syncedModules.add("history")
                }
                decodedRemote[FILE_DOWNLOAD_MANIFEST]?.let { json ->
                    settings.applySyncDownloadManifestJson(json, merge = false)
                    syncedModules.add("download_manifest")
                }
                if (accountsChanged) onActiveAccountChanged()
                return SyncResult(
                    mode = mode,
                    syncedModules = syncedModules,
                    encryptedModules = remoteRawMap.entries.mapNotNull { (file, raw) ->
                        file.substringBefore('.').takeIf { it in syncedModules && SyncCrypto.isEncryptedEnvelope(raw) }
                    },
                    accountsChanged = accountsChanged,
                )
            }

            SyncMode.SMART_MERGE -> {
                decodedRemote[FILE_SETTINGS]?.let {
                    settings.applySyncSettingsJson(it, merge = true)
                }
                decodedRemote[FILE_TAGS]?.let { json ->
                    settings.applySyncTags(json, merge = true)
                }
                decodedRemote[FILE_READING]?.let { json ->
                    val (marks, bookmarks) = decodeReadingJson(json)
                    reading.mergeFrom(marks, bookmarks)
                }
                // Apply credentials before history so per-account history merges into the right account bucket.
                if (config.syncAccountTokens) {
                    decodedRemote[FILE_SECRETS]?.let { json ->
                        accountsChanged = settings.applySyncSecretsJson(json, merge = true)
                    }
                }
                decodedRemote[FILE_HISTORY]?.let { json ->
                    settings.applySyncHistoryByAccount(
                        byAccount = decodeHistoryByAccount(json.optJSONObject("historyByAccount")),
                        fallbackHistory = decodeHistoryList(json.optJSONArray("history")),
                        searchHistory = decodeSearchHistoryList(json.optJSONArray("searchHistory")),
                        merge = true,
                    )
                    if (json.has("fanboxHistory") || json.has("fanboxSearchHistory")) {
                        settings.applySyncFanboxHistory(
                            history = decodeHistoryList(json.optJSONArray("fanboxHistory")),
                            searchHistory = stringList(json.optJSONArray("fanboxSearchHistory")),
                            merge = true,
                        )
                    }
                    favorites.mergeFollowedSeries(stringList(json.optJSONArray("followedSeries")).toSet())
                    if (json.has("followedMangaSeries")) {
                        favorites.mergeFollowedMangaSeries(stringList(json.optJSONArray("followedMangaSeries")).toSet())
                    }
                }
                decodedRemote[FILE_DOWNLOAD_MANIFEST]?.let { json ->
                    settings.applySyncDownloadManifestJson(json, merge = true)
                }
                if (accountsChanged) onActiveAccountChanged()
            }

            SyncMode.UPLOAD_OVERWRITE -> Unit
        }

        // Write phase (SMART_MERGE & UPLOAD_OVERWRITE)
        client.ensureDirectory(creds, dir)
        val backupName = if (remoteManifestRaw != null) {
            createRemoteBackupSnapshot(creds, dir, remoteManifestRaw, remoteRawMap)
        } else {
            null
        }

        val encryptRegular = config.passphrase.isNotBlank() && config.encryptAllData
        val now = System.currentTimeMillis()

        val settingsPayload = settings.exportSyncSettingsJson().toString()
        val settingsOut = encodeModule(settingsPayload, config.passphrase, FILE_SETTINGS, encryptRegular)
        client.putFile(creds, "$dir/$FILE_SETTINGS", settingsOut)
        syncedModules.add("settings")
        if (encryptRegular) encryptedModules.add("settings")

        val tagsPayload = settings.exportSyncTagsJson().toString()
        val tagsOut = encodeModule(tagsPayload, config.passphrase, FILE_TAGS, encryptRegular)
        client.putFile(creds, "$dir/$FILE_TAGS", tagsOut)
        syncedModules.add("tags")
        if (encryptRegular) encryptedModules.add("tags")

        val readingPayload = encodeReadingJson(reading.marks.value, reading.bookmarks.value).toString()
        val readingOut = encodeModule(readingPayload, config.passphrase, FILE_READING, encryptRegular)
        client.putFile(creds, "$dir/$FILE_READING", readingOut)
        syncedModules.add("reading")
        if (encryptRegular) encryptedModules.add("reading")

        val (history, searchHistory) = settings.exportSyncHistory()
        val historyByAccount = if (encryptRegular || config.syncAccountTokens) {
            settings.exportAllAccountHistories()
        } else {
            settings.exportActiveAccountHistoryBucket()
        }
        val (fanboxHistory, fanboxSearchHistory) = settings.exportSyncFanboxHistory()
        val historyPayload = JSONObject()
            .put("v", 2)
            .put("history", encodeHistoryList(history))
            .put("historyByAccount", encodeHistoryByAccount(historyByAccount))
            .put("searchHistory", encodeSearchHistoryList(searchHistory))
            .put("fanboxHistory", encodeHistoryList(fanboxHistory))
            .put("fanboxSearchHistory", JSONArray(fanboxSearchHistory))
            .put("followedSeries", JSONArray(favorites.followedSeries.value.toList()))
            .put("followedMangaSeries", JSONArray(favorites.followedMangaSeries.value.toList()))
            .toString()
        val historyOut = encodeModule(historyPayload, config.passphrase, FILE_HISTORY, encryptRegular)
        client.putFile(creds, "$dir/$FILE_HISTORY", historyOut)
        syncedModules.add("history")
        if (encryptRegular) encryptedModules.add("history")

        val downloadManifestObj = settings.exportDownloadManifestJson()
        if ((downloadManifestObj.optJSONArray("entries")?.length() ?: 0) > 0) {
            val dmOut = encodeModule(downloadManifestObj.toString(), config.passphrase, FILE_DOWNLOAD_MANIFEST, encryptRegular)
            client.putFile(creds, "$dir/$FILE_DOWNLOAD_MANIFEST", dmOut)
            syncedModules.add("download_manifest")
            if (encryptRegular) encryptedModules.add("download_manifest")
        }

        if (config.syncAccountTokens) {
            // Hard guarantee: secrets are ALWAYS encrypted.
            val secretsPayload = settings.exportSyncSecretsJson().toString()
            val secretsOut = SyncCrypto.encrypt(secretsPayload, config.passphrase, FILE_SECRETS)
            client.putFile(creds, "$dir/$FILE_SECRETS", secretsOut)
            syncedModules.add("secrets")
            encryptedModules.add("secrets")
        }

        val manifest = JSONObject()
            .put("v", 1)
            .put("updatedAt", now)
            .put("modules", JSONArray(syncedModules))
            .put("encryptedModules", JSONArray(encryptedModules))
            .put("hasSecrets", config.syncAccountTokens)
            .toString()
        client.putFile(creds, "$dir/$FILE_MANIFEST", manifest)

        return SyncResult(
            mode = mode,
            syncedModules = syncedModules,
            encryptedModules = encryptedModules,
            accountsChanged = accountsChanged,
            backupCreated = backupName,
            syncedAtMillis = now,
        )
    }

    suspend fun listBackups(config: WebDavConfig): List<WebDavBackupEntry> = withContext(Dispatchers.IO) {
        require(config.isConfigured) { "WebDAV server, username, and password are required" }
        val creds = config.toCredentials()
        val backupDir = "${creds.remoteDir}/$DIR_BACKUPS"
        client.listFiles(creds, backupDir)
            .filter { !it.isDirectory && it.name.startsWith("backup-") && it.name.endsWith(".json") }
            .map { entry ->
                WebDavBackupEntry(
                    fileName = entry.name,
                    createdAtMillis = parseBackupTimestamp(entry.name),
                    sizeBytes = entry.sizeBytes,
                )
            }
            .sortedByDescending { it.fileName }
    }

    suspend fun restoreBackup(config: WebDavConfig, fileName: String): SyncResult = withContext(Dispatchers.IO) {
        writeMutex.withLock { restoreModules(config, fileName) }
    }

    private suspend fun restoreModules(config: WebDavConfig, fileName: String): SyncResult {
        require(config.isConfigured) { "WebDAV server, username, and password are required" }
        require(BACKUP_FILE_PATTERN.matches(fileName)) { "Invalid backup file name" }
        val creds = config.toCredentials()
        val dir = creds.remoteDir
        val raw = client.getFile(creds, "$dir/$DIR_BACKUPS/$fileName")?.text
            ?: throw IllegalStateException("Backup file '$fileName' not found")
        val bundle = JSONObject(raw)
        val files = bundle.optJSONObject("files")
            ?: throw IllegalStateException("Invalid backup snapshot format")

        val syncedModules = ArrayList<String>()
        var accountsChanged = false

        // Decrypt all modules first so wrong passphrase never partially mutates local state.
        val decoded = LinkedHashMap<String, JSONObject>()
        val keys = files.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            if (k == FILE_MANIFEST) continue
            if (k == FILE_SECRETS && !config.syncAccountTokens) continue
            val content = files.optString(k)
            if (content.isNotEmpty()) {
                val plain = decodeModule(content, config.passphrase, k)
                decoded[k] = JSONObject(plain)
            }
        }

        decoded[FILE_SETTINGS]?.let {
            settings.applySyncSettingsJson(it)
            syncedModules.add("settings")
        }
        decoded[FILE_TAGS]?.let { json ->
            settings.applySyncTags(json, merge = false)
            syncedModules.add("tags")
        }
        decoded[FILE_READING]?.let { json ->
            val (marks, bookmarks) = decodeReadingJson(json)
            reading.replaceAll(marks, bookmarks)
            syncedModules.add("reading")
        }
        // Apply credentials before history so per-account history maps to the restored active account.
        if (config.syncAccountTokens) {
            decoded[FILE_SECRETS]?.let { json ->
                accountsChanged = settings.applySyncSecretsJson(json, merge = false)
                syncedModules.add("secrets")
            }
        }
        decoded[FILE_HISTORY]?.let { json ->
            settings.applySyncHistoryByAccount(
                byAccount = decodeHistoryByAccount(json.optJSONObject("historyByAccount")),
                fallbackHistory = decodeHistoryList(json.optJSONArray("history")),
                searchHistory = decodeSearchHistoryList(json.optJSONArray("searchHistory")),
                merge = false,
            )
            if (json.has("fanboxHistory") || json.has("fanboxSearchHistory")) {
                settings.applySyncFanboxHistory(
                    history = decodeHistoryList(json.optJSONArray("fanboxHistory")),
                    searchHistory = stringList(json.optJSONArray("fanboxSearchHistory")),
                    merge = false,
                )
            }
            favorites.replaceFollowedSeries(stringList(json.optJSONArray("followedSeries")).toSet())
            syncedModules.add("history")
        }
        decoded[FILE_DOWNLOAD_MANIFEST]?.let { json ->
            settings.applySyncDownloadManifestJson(json, merge = false)
            syncedModules.add("download_manifest")
        }
        if (accountsChanged) onActiveAccountChanged()
        return SyncResult(
            mode = SyncMode.DOWNLOAD_OVERWRITE,
            syncedModules = syncedModules,
            encryptedModules = emptyList(),
            accountsChanged = accountsChanged,
        )
    }

    private suspend fun createRemoteBackupSnapshot(
        creds: WebDavCredentials,
        dir: String,
        manifestRaw: String,
        alreadyFetched: Map<String, String>,
    ): String? {
        return runCatching {
            val backupDir = "$dir/$DIR_BACKUPS"
            client.ensureDirectory(creds, backupDir)
            val filesObj = JSONObject().put(FILE_MANIFEST, manifestRaw)
            val allModules = listOf(FILE_SETTINGS, FILE_TAGS, FILE_READING, FILE_HISTORY, FILE_DOWNLOAD_MANIFEST, FILE_SECRETS)
            for (name in allModules) {
                val content = alreadyFetched[name] ?: client.getFile(creds, "$dir/$name")?.text
                if (content != null) {
                    filesObj.put(name, content)
                }
            }
            val fileName = "backup-${formatBackupTimestamp(System.currentTimeMillis())}.json"
            val snapshot = JSONObject()
                .put("v", 1)
                .put("createdAt", System.currentTimeMillis())
                .put("files", filesObj)
                .toString()
            client.putFile(creds, "$backupDir/$fileName", snapshot)

            // Rotate backups: retain latest MAX_BACKUPS.
            val existing = client.listFiles(creds, backupDir)
                .filter { !it.isDirectory && it.name.startsWith("backup-") && it.name.endsWith(".json") }
                .sortedByDescending { it.name }
            existing.drop(MAX_BACKUPS).forEach { old ->
                runCatching { client.deleteFile(creds, "$backupDir/${old.name}") }
            }
            fileName
        }.getOrNull()
    }

    private fun encodeModule(
        plaintext: String,
        passphrase: String,
        moduleName: String,
        encrypt: Boolean,
    ): String = if (encrypt) {
        SyncCrypto.encrypt(plaintext, passphrase, moduleName)
    } else {
        plaintext
    }

    private fun decodeModule(raw: String, passphrase: String, moduleName: String): String {
        return if (SyncCrypto.isEncryptedEnvelope(raw)) {
            SyncCrypto.decrypt(raw, passphrase, moduleName)
        } else {
            if (moduleName == FILE_SECRETS) {
                throw SyncDecryptionException("Refusing unencrypted secrets module")
            }
            raw
        }
    }

    private fun encodeReadingJson(
        marks: Map<String, ReadingMark>,
        bookmarks: Map<String, List<ReaderBookmark>>,
    ): JSONObject {
        val marksArr = JSONArray()
        marks.values.forEach { m ->
            marksArr.put(
                JSONObject()
                    .put("id", m.novelId)
                    .put("title", m.title)
                    .put("block", m.blockIndex)
                    .put("total", m.totalBlocks)
                    .put("at", m.updatedAt)
                    .put("bookmarked", m.bookmarked)
                    .put("sub", m.inBlockFraction.toDouble()),
            )
        }
        val bmArr = JSONArray()
        bookmarks.values.flatten().forEach { b ->
            bmArr.put(
                JSONObject()
                    .put("id", b.id)
                    .put("novelId", b.novelId)
                    .put("title", b.novelTitle)
                    .put("block", b.blockIndex)
                    .put("sub", b.inBlockFraction.toDouble())
                    .put("total", b.totalBlocks)
                    .put("chapter", b.chapterTitle)
                    .put("excerpt", b.excerpt)
                    .put("at", b.createdAt),
            )
        }
        return JSONObject()
            .put("v", 1)
            .put("marks", marksArr)
            .put("bookmarks", bmArr)
    }

    private fun decodeReadingJson(json: JSONObject): Pair<Map<String, ReadingMark>, Map<String, List<ReaderBookmark>>> {
        val marks = LinkedHashMap<String, ReadingMark>()
        json.optJSONArray("marks")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                if (id.isEmpty()) continue
                marks[id] = ReadingMark(
                    novelId = id,
                    title = o.optString("title"),
                    blockIndex = o.optInt("block"),
                    totalBlocks = o.optInt("total"),
                    updatedAt = o.optLong("at"),
                    bookmarked = o.optBoolean("bookmarked"),
                    inBlockFraction = o.optDouble("sub", 0.0).toFloat().coerceIn(0f, 0.999f),
                )
            }
        }
        val bookmarks = LinkedHashMap<String, MutableList<ReaderBookmark>>()
        json.optJSONArray("bookmarks")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val novelId = o.optString("novelId")
                if (id.isEmpty() || novelId.isEmpty()) continue
                bookmarks.getOrPut(novelId) { ArrayList() }.add(
                    ReaderBookmark(
                        id = id,
                        novelId = novelId,
                        novelTitle = o.optString("title"),
                        blockIndex = o.optInt("block"),
                        inBlockFraction = o.optDouble("sub", 0.0).toFloat().coerceIn(0f, 0.999f),
                        totalBlocks = o.optInt("total"),
                        chapterTitle = o.optString("chapter"),
                        excerpt = o.optString("excerpt"),
                        createdAt = o.optLong("at"),
                    ),
                )
            }
        }
        return marks to bookmarks
    }

    private fun encodeHistoryByAccount(byAccount: Map<String, List<HistoryEntry>>): JSONObject = JSONObject().apply {
        byAccount.forEach { (bucket, entries) ->
            if (entries.isNotEmpty()) put(bucket, encodeHistoryList(entries))
        }
    }

    private fun decodeHistoryByAccount(obj: JSONObject?): Map<String, List<HistoryEntry>> {
        if (obj == null) return emptyMap()
        val out = LinkedHashMap<String, List<HistoryEntry>>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val bucket = keys.next().trim()
            if (bucket.isEmpty()) continue
            out[bucket] = decodeHistoryList(obj.optJSONArray(bucket))
        }
        return out
    }

    private fun encodeHistoryList(list: List<HistoryEntry>): JSONArray = JSONArray().apply {
        list.forEach { e ->
            put(
                JSONObject()
                    .put("pid", e.pid)
                    .put("kind", e.kind)
                    .put("title", e.title)
                    .put("thumb", e.thumbUrl)
                    .put("at", normalizeHistoryTimestamp(e.at))
                    .put("user", e.userName)
                    .put("type", e.illustType)
                    .put("xr", e.xRestrict)
                    .put("ai", e.aiType)
                    .putOpt("exactTag", true.takeIf { e.exactTag })
                    .put("tags", JSONArray(e.tags)),
            )
        }
    }

    private fun decodeHistoryList(arr: JSONArray?): List<HistoryEntry> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val pid = o.optString("pid")
                if (pid.isEmpty()) continue
                add(
                    HistoryEntry(
                        pid = pid,
                        kind = o.optString("kind", HistoryEntry.KIND_ILLUST),
                        title = o.optString("title"),
                        thumbUrl = o.optString("thumb"),
                        at = normalizeHistoryTimestamp(
                            when {
                                o.has("at") -> o.optLong("at", 0L)
                                o.has("visitedAt") -> o.optLong("visitedAt", 0L)
                                o.has("timestamp") -> o.optLong("timestamp", 0L)
                                else -> 0L
                            },
                        ),
                        userName = o.optString("user"),
                        illustType = o.optInt("type", 0),
                        xRestrict = o.optInt("xr", 0),
                        aiType = o.optInt("ai", 0),
                        exactTag = o.optBoolean("exactTag"),
                        tags = stringList(o.optJSONArray("tags")),
                    ),
                )
            }
        }
    }

    private fun encodeSearchHistoryList(list: List<SearchHistoryEntry>): JSONArray = JSONArray().apply {
        list.forEach { e ->
            put(
                JSONObject()
                    .put("q", e.query)
                    .put("m", e.mode)
                    .put("at", normalizeHistoryTimestamp(e.at)),
            )
        }
    }

    private fun decodeSearchHistoryList(arr: JSONArray?): List<SearchHistoryEntry> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val q = o.optString("q").trim()
                if (q.isEmpty()) continue
                add(
                    SearchHistoryEntry(
                        query = q,
                        mode = o.optString("m", "keyword"),
                        at = normalizeHistoryTimestamp(
                            when {
                                o.has("at") -> o.optLong("at", 0L)
                                o.has("visitedAt") -> o.optLong("visitedAt", 0L)
                                o.has("timestamp") -> o.optLong("timestamp", 0L)
                                else -> 0L
                            },
                        ),
                    ),
                )
            }
        }
    }

    private fun stringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                arr.optString(i).takeIf { it.isNotBlank() }?.let(::add)
            }
        }
    }

    private fun formatBackupTimestamp(millis: Long): String {
        val sdf = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(millis))
    }

    private fun parseBackupTimestamp(fileName: String): Long {
        val raw = fileName.removePrefix("backup-").removeSuffix(".json")
        return runCatching {
            val sdf = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
            sdf.timeZone = TimeZone.getTimeZone("UTC")
            sdf.parse(raw)?.time ?: 0L
        }.getOrDefault(0L)
    }

    companion object {
        const val FILE_MANIFEST = "manifest.json"
        const val FILE_SETTINGS = "settings.json"
        const val FILE_TAGS = "tags.json"
        const val FILE_READING = "reading.json"
        const val FILE_HISTORY = "history.json"
        const val FILE_DOWNLOAD_MANIFEST = "download_manifest.json"
        const val FILE_SECRETS = "secrets.enc.json"
        const val DIR_BACKUPS = "backups"
        const val MAX_BACKUPS = 3
        private val BACKUP_FILE_PATTERN = Regex("^backup-[0-9]{8}-[0-9]{6}\\.json$")
    }
}
