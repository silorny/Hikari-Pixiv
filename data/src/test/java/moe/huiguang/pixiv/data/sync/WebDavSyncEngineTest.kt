package moe.huiguang.pixiv.data.sync

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.runBlocking
import moe.huiguang.pixiv.data.model.ReadingMark
import moe.huiguang.pixiv.data.net.WebDavClient
import moe.huiguang.pixiv.data.store.FavoriteStore
import moe.huiguang.pixiv.data.store.KeyValueStore
import moe.huiguang.pixiv.data.store.ReadingStore
import moe.huiguang.pixiv.data.store.SettingsStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private class InMemoryStore : KeyValueStore {
    private val map = ConcurrentHashMap<String, Any>()
    override fun getString(key: String): String? = map[key] as? String
    override fun putString(key: String, value: String) { map[key] = value }
    override fun getBoolean(key: String, default: Boolean): Boolean = (map[key] as? Boolean) ?: default
    override fun putBoolean(key: String, value: Boolean) { map[key] = value }
    override fun remove(key: String) { map.remove(key) }
}

class WebDavSyncEngineTest {

    private lateinit var server: HttpServer
    private lateinit var baseUrl: String
    private lateinit var remoteFiles: ConcurrentHashMap<String, String>

    @Before
    fun setUp() {
        remoteFiles = ConcurrentHashMap()
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/dav/") { ex ->
            val path = ex.requestURI.path.trimEnd('/')
            val bodyBytes = ex.requestBody.readBytes()
            when (ex.requestMethod) {
                "MKCOL" -> ex.sendResponseHeaders(201, -1)
                "PUT" -> {
                    remoteFiles[path] = String(bodyBytes, Charsets.UTF_8)
                    ex.sendResponseHeaders(201, -1)
                }
                "GET" -> {
                    val content = remoteFiles[path]
                    if (content == null) {
                        ex.sendResponseHeaders(404, -1)
                    } else {
                        val bytes = content.toByteArray(Charsets.UTF_8)
                        ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                        ex.sendResponseHeaders(200, bytes.size.toLong())
                        ex.responseBody.use { it.write(bytes) }
                    }
                }
                "DELETE" -> {
                    remoteFiles.remove(path)
                    ex.sendResponseHeaders(204, -1)
                }
                "PROPFIND" -> {
                    val prefix = "$path/"
                    val responses = remoteFiles.keys
                        .filter { it.startsWith(prefix) && !it.removePrefix(prefix).contains('/') }
                        .joinToString("") { filePath ->
                            "<d:response><d:href>$filePath</d:href><d:propstat><d:prop><d:getcontentlength>${remoteFiles[filePath]?.length ?: 0}</d:getcontentlength></d:prop></d:propstat></d:response>"
                        }
                    val bytes = """<?xml version="1.0" encoding="utf-8"?><d:multistatus xmlns:d="DAV:">$responses</d:multistatus>"""
                        .toByteArray(Charsets.UTF_8)
                    ex.responseHeaders.add("Content-Type", "application/xml; charset=utf-8")
                    ex.sendResponseHeaders(207, bytes.size.toLong())
                    ex.responseBody.use { it.write(bytes) }
                }
                else -> ex.sendResponseHeaders(405, -1)
            }
            ex.close()
        }
        server.start()
        baseUrl = "http://127.0.0.1:${server.address.port}/dav/"
    }

    @After
    fun tearDown() {
        server.stop(0)
    }

    @Test
    fun mergePropagatesIndependentEditsAndRemovalsAcrossRestarts() = runBlocking {
        val cfg = WebDavConfig(baseUrl, "u", "p", encryptAllData = false)
        val a = InMemoryStore()
        val b = InMemoryStore()
        suspend fun sync(kv: InMemoryStore, mode: SyncMode = SyncMode.SMART_MERGE) {
            WebDavSyncEngine(WebDavClient(), SettingsStore(kv), ReadingStore(kv), FavoriteStore(kv)).sync(cfg, mode)
        }
        SettingsStore(a).apply {
            toggleFavoriteTag("art")
            toggleBlockedTag("art")
            toggleBlockedTag("blue")
            setReaderFontSize(20)
        }
        sync(a)
        sync(b)
        SettingsStore(a).apply {
            setReaderFontSize(21)
            toggleFavoriteTag("art")
        }
        SettingsStore(b).apply {
            setReaderHorizontalMargin(30)
            removeBlockedTags(setOf("blue", "absent"))
        }
        sync(a)
        sync(b)
        sync(a)
        for (kv in listOf(a, b)) {
            val state = SettingsStore(kv).current
            assertEquals(21, state.reader.fontSize)
            assertEquals(30, state.reader.horizontalMargin)
            assertTrue(state.favoriteTags.isEmpty())
            assertEquals(listOf("art"), state.blockedTags)
        }
        SettingsStore(a).toggleFavoriteTag("art")
        sync(a)
        sync(b)
        assertEquals(listOf("art"), SettingsStore(b).current.favoriteTags)
        SettingsStore(b).setReaderFontSize(18)
        sync(b, SyncMode.DOWNLOAD_OVERWRITE)
        assertEquals(21, SettingsStore(b).current.reader.fontSize)
    }

    @Test
    fun untimedBackupFillsUntouchedFieldsWithoutRevivingDeletedTags() {
        val store = SettingsStore(InMemoryStore())
        store.setReaderFontSize(21)
        store.toggleBlockedTag("test")
        store.toggleBlockedTag("test")
        store.applySyncSettingsJson(org.json.JSONObject("""{"reader":{"fontSize":16,"horizontalMargin":30}}"""), merge = true)
        store.applySyncTags(org.json.JSONObject("""{"blockedTags":["test","legacy"]}"""), merge = true)
        assertEquals(21, store.current.reader.fontSize)
        assertEquals(30, store.current.reader.horizontalMargin)
        assertEquals(listOf("legacy"), store.current.blockedTags)
    }

    @Test
    fun immersiveOffSurvivesRestartAndSmartMergeWhileBackupCanRestoreIt() = runBlocking {
        val kv = InMemoryStore()
        val settings = SettingsStore(kv)
        val engine = WebDavSyncEngine(WebDavClient(), settings, ReadingStore(kv), FavoriteStore(kv))
        val cfg = WebDavConfig(baseUrl, "u", "p", encryptAllData = false)
        settings.setImmersiveViewing(true)
        engine.sync(cfg, SyncMode.UPLOAD_OVERWRITE)
        settings.setImmersiveViewing(false)
        assertFalse(SettingsStore(kv).current.immersiveViewing)
        engine.sync(cfg, SyncMode.SMART_MERGE)
        assertFalse(SettingsStore(kv).current.immersiveViewing)
        val snapshot = engine.listBackups(cfg).single()
        settings.setImmersiveViewing(false)
        engine.restoreBackup(cfg, snapshot.fileName)
        assertTrue(SettingsStore(kv).current.immersiveViewing)
    }

    @Test(expected = IllegalStateException::class)
    fun syncAccountTokens_withoutPassphraseIsRefused(): Unit = runBlocking {
        val store = InMemoryStore()
        val engine = WebDavSyncEngine(
            client = WebDavClient(),
            settings = SettingsStore(store),
            reading = ReadingStore(store),
            favorites = FavoriteStore(store),
        )
        val cfg = WebDavConfig(
            serverUrl = baseUrl,
            username = "u",
            password = "p",
            passphrase = "",
            syncAccountTokens = true,
        )
        engine.sync(cfg, SyncMode.SMART_MERGE)
    }

    @Test(expected = IllegalStateException::class)
    fun encryptAllData_withoutPassphraseIsRefusedOnSmartMerge(): Unit = runBlocking {
        val store = InMemoryStore()
        val engine = WebDavSyncEngine(
            client = WebDavClient(),
            settings = SettingsStore(store),
            reading = ReadingStore(store),
            favorites = FavoriteStore(store),
        )
        val cfg = WebDavConfig(
            serverUrl = baseUrl,
            username = "u",
            password = "p",
            passphrase = "",
            encryptAllData = true,
        )
        engine.sync(cfg, SyncMode.SMART_MERGE)
    }

    @Test(expected = IllegalStateException::class)
    fun encryptAllData_withoutPassphraseIsRefusedOnUploadOverwrite(): Unit = runBlocking {
        val store = InMemoryStore()
        val engine = WebDavSyncEngine(
            client = WebDavClient(),
            settings = SettingsStore(store),
            reading = ReadingStore(store),
            favorites = FavoriteStore(store),
        )
        val cfg = WebDavConfig(
            serverUrl = baseUrl,
            username = "u",
            password = "p",
            passphrase = "",
            encryptAllData = true,
        )
        engine.sync(cfg, SyncMode.UPLOAD_OVERWRITE)
    }

    @Test
    fun plaintextSyncWithoutAccountTokensExportsActiveAccountHistoryOnly(): Unit = runBlocking {
        val store = InMemoryStore()
        val settings = SettingsStore(store)
        settings.saveOAuthSession("acc-1", "ref-1", 9_999_999_999_999L, "1001")
        settings.addHistory(
            moe.huiguang.pixiv.data.model.HistoryEntry(
                pid = "11",
                kind = moe.huiguang.pixiv.data.model.HistoryEntry.KIND_ILLUST,
                title = "Acct1 Secret",
                thumbUrl = "",
                at = 1_750_000_000_000L,
            ),
        )
        settings.saveOAuthSession("acc-2", "ref-2", 9_999_999_999_999L, "2002")
        settings.addHistory(
            moe.huiguang.pixiv.data.model.HistoryEntry(
                pid = "22",
                kind = moe.huiguang.pixiv.data.model.HistoryEntry.KIND_ILLUST,
                title = "Acct2 Active",
                thumbUrl = "",
                at = 1_760_000_000_000L,
            ),
        )

        val engine = WebDavSyncEngine(WebDavClient(), settings, ReadingStore(store), FavoriteStore(store))
        val cfg = WebDavConfig(
            serverUrl = baseUrl,
            username = "u",
            password = "p",
            remoteDir = "plain",
            passphrase = "",
            encryptAllData = false,
            syncAccountTokens = false,
        )
        engine.sync(cfg, SyncMode.UPLOAD_OVERWRITE)
        val rawHistory = remoteFiles["/dav/plain/history.json"]!!
        val hashedActiveBucket = settings.syncHistoryBucketFor("2002")
        assertTrue(rawHistory.contains(hashedActiveBucket))
        assertFalse(rawHistory.contains("2002"))
        assertTrue(rawHistory.contains("Acct2 Active"))
        assertFalse(rawHistory.contains("1001"))
        assertFalse(rawHistory.contains("Acct1 Secret"))
    }

    @Test
    fun smartMerge_syncsEncryptedSecretsAndMergesTagsAndReading() = runBlocking {
        val kvA = InMemoryStore()
        val settingsA = SettingsStore(kvA)
        val readingA = ReadingStore(kvA)
        val favA = FavoriteStore(kvA)
        settingsA.toggleFavoriteTag("original")
        settingsA.saveOAuthSession("acc-A", "ref-A", 2000L, "10001")
        settingsA.setTranslationLlmApiKey("sk-secret-key")
        readingA.saveAuto(ReadingMark("n1", "Novel 1", blockIndex = 5, totalBlocks = 20, updatedAt = 100L, bookmarked = false))
        favA.setSeriesFollowed("s1", true)

        val engineA = WebDavSyncEngine(WebDavClient(), settingsA, readingA, favA)
        val cfg = WebDavConfig(
            serverUrl = baseUrl,
            username = "u",
            password = "p",
            remoteDir = "huiguang",
            passphrase = "strong-passphrase-123",
            encryptAllData = true,
            syncAccountTokens = true,
        )

        val uploadRes = engineA.sync(cfg, SyncMode.SMART_MERGE)
        assertTrue("secrets" in uploadRes.encryptedModules)
        assertTrue("settings" in uploadRes.encryptedModules)
        val rawSecrets = remoteFiles["/dav/huiguang/secrets.enc.json"]!!
        assertTrue(SyncCrypto.isEncryptedEnvelope(rawSecrets))
        assertFalse(rawSecrets.contains("ref-A"))
        assertFalse(rawSecrets.contains("sk-secret-key"))

        // Second device with different local tag & newer reading mark
        val kvB = InMemoryStore()
        val settingsB = SettingsStore(kvB)
        val readingB = ReadingStore(kvB)
        val favB = FavoriteStore(kvB)
        settingsB.toggleFavoriteTag("landscape")
        readingB.saveAuto(ReadingMark("n1", "Novel 1", blockIndex = 12, totalBlocks = 20, updatedAt = 500L, bookmarked = false))
        val engineB = WebDavSyncEngine(WebDavClient(), settingsB, readingB, favB)

        val mergeRes = engineB.sync(cfg, SyncMode.SMART_MERGE)
        assertTrue(mergeRes.accountsChanged)
        assertEquals(setOf("landscape", "original"), settingsB.current.favoriteTags.toSet())
        assertEquals(12, readingB.mark("n1")?.blockIndex)
        assertTrue(favB.isSeriesFollowed("s1"))
        assertEquals("ref-A", settingsB.current.session?.refreshToken)
        assertEquals("sk-secret-key", settingsB.current.translationLlmApiKey)
        assertTrue(mergeRes.backupCreated != null)

        // Wrong passphrase must fail before mutating a third device
        val kvC = InMemoryStore()
        val settingsC = SettingsStore(kvC)
        val engineC = WebDavSyncEngine(WebDavClient(), settingsC, ReadingStore(kvC), FavoriteStore(kvC))
        var threw = false
        try {
            engineC.sync(cfg.copy(passphrase = "wrong-pass"), SyncMode.DOWNLOAD_OVERWRITE)
        } catch (_: SyncDecryptionException) {
            threw = true
        }
        assertTrue(threw)
        assertEquals(null, settingsC.current.session)
        assertTrue(settingsC.current.favoriteTags.isEmpty())

        // Report what the server actually stored, irrespective of the local upload preference.
        val downloaded = engineC.sync(cfg.copy(encryptAllData = false), SyncMode.DOWNLOAD_OVERWRITE)
        assertEquals(uploadRes.encryptedModules.toSet(), downloaded.encryptedModules.toSet())
        engineA.sync(cfg.copy(encryptAllData = false), SyncMode.UPLOAD_OVERWRITE)
        val partial = engineC.sync(cfg, SyncMode.DOWNLOAD_OVERWRITE)
        assertEquals(listOf("secrets"), partial.encryptedModules)
    }

    @Test
    fun legacyV1HistoryWithoutTimestampsMergesCleanlyAndV2PreservesPerAccountBuckets() = runBlocking {
        val cfg = WebDavConfig(baseUrl, "u", "p", remoteDir = "huiguang", encryptAllData = false)
        // Seed remote with legacy v1 history.json (no historyByAccount, one undated entry, one Unix-seconds entry).
        remoteFiles["/dav/huiguang/history.json"] = """
            {
              "v": 1,
              "history": [
                {"pid": "10", "kind": "illust", "title": "Legacy Undated"},
                {"pid": "20", "kind": "illust", "title": "Legacy Seconds", "at": 1700000000, "thumb": "https://i.pximg.net/20.jpg"}
              ],
              "searchHistory": [{"q": "sky", "at": 1700000001}],
              "followedSeries": []
            }
        """.trimIndent()

        val kvA = InMemoryStore()
        val settingsA = SettingsStore(kvA)
        settingsA.saveOAuthSession("acc-1", "ref-1", 9_999_999_999_999L, "1001")
        settingsA.addHistory(
            moe.huiguang.pixiv.data.model.HistoryEntry(
                pid = "10",
                kind = moe.huiguang.pixiv.data.model.HistoryEntry.KIND_ILLUST,
                title = "Legacy Undated",
                thumbUrl = "https://i.pximg.net/10.jpg",
                at = 1_750_000_000_000L,
            ),
        )
        val engineA = WebDavSyncEngine(WebDavClient(), settingsA, ReadingStore(kvA), FavoriteStore(kvA))
        engineA.sync(cfg, SyncMode.SMART_MERGE)

        val mergedA = settingsA.current.history
        assertEquals(listOf("10", "20"), mergedA.map { it.pid })
        assertEquals(1_750_000_000_000L, mergedA[0].at)
        assertEquals(1_700_000_000_000L, mergedA[1].at)
        assertEquals(1_700_000_001_000L, settingsA.current.searchHistory.single().at)

        // Add a second account with its own history, upload v2 encrypted with secrets, and restore on device B.
        settingsA.saveOAuthSession("acc-2", "ref-2", 9_999_999_999_999L, "2002")
        settingsA.addHistory(
            moe.huiguang.pixiv.data.model.HistoryEntry(
                pid = "30",
                kind = moe.huiguang.pixiv.data.model.HistoryEntry.KIND_NOVEL,
                title = "Account 2 Novel",
                thumbUrl = "",
                at = 1_760_000_000_000L,
            ),
        )
        val encCfg = cfg.copy(passphrase = "pass-1234", encryptAllData = true, syncAccountTokens = true)
        engineA.sync(encCfg, SyncMode.UPLOAD_OVERWRITE)

        val kvB = InMemoryStore()
        val settingsB = SettingsStore(kvB)
        val engineB = WebDavSyncEngine(WebDavClient(), settingsB, ReadingStore(kvB), FavoriteStore(kvB))
        engineB.sync(encCfg, SyncMode.DOWNLOAD_OVERWRITE)

        // Active account on B is 2002, with its own history intact.
        assertEquals("2002", settingsB.current.session?.userId)
        assertEquals(listOf("30"), settingsB.current.history.map { it.pid })
        assertEquals(1_760_000_000_000L, settingsB.current.history.single().at)

        // Switching to 1001 on B reveals 1001's synced history and timestamps.
        assertTrue(settingsB.switchAccount("1001"))
        assertEquals(listOf("10", "20"), settingsB.current.history.map { it.pid })
        assertEquals(1_750_000_000_000L, settingsB.current.history[0].at)
        assertEquals(1_700_000_000_000L, settingsB.current.history[1].at)
    }

    @Test
    fun plaintextHistoryUsesHashedBucketsAndReadsLegacyRawUidBuckets() = runBlocking {
        val cfg = WebDavConfig(baseUrl, "u", "p", remoteDir = "hashed", encryptAllData = false)
        val kvA = InMemoryStore()
        val settingsA = SettingsStore(kvA)
        settingsA.saveOAuthSession("acc-1", "ref-1", 9_999_999_999_999L, "99887766")
        settingsA.addHistory(
            moe.huiguang.pixiv.data.model.HistoryEntry(
                pid = "501",
                kind = moe.huiguang.pixiv.data.model.HistoryEntry.KIND_ILLUST,
                title = "Hashed Bucket Work",
                thumbUrl = "",
                at = 1_760_000_000_000L,
            ),
        )
        WebDavSyncEngine(WebDavClient(), settingsA, ReadingStore(kvA), FavoriteStore(kvA))
            .sync(cfg, SyncMode.UPLOAD_OVERWRITE)

        val uploaded = remoteFiles["/dav/hashed/history.json"]!!
        assertFalse("Plaintext history.json must not leak raw UID", uploaded.contains("99887766"))
        assertTrue("Expected hashed bucket prefix h:", uploaded.contains("\"h:"))

        // Restore hashed backup on device B logged into the same account.
        val kvB = InMemoryStore()
        val settingsB = SettingsStore(kvB)
        settingsB.saveOAuthSession("acc-1", "ref-1", 9_999_999_999_999L, "99887766")
        WebDavSyncEngine(WebDavClient(), settingsB, ReadingStore(kvB), FavoriteStore(kvB))
            .sync(cfg, SyncMode.DOWNLOAD_OVERWRITE)
        assertEquals(listOf("501"), settingsB.current.history.map { it.pid })

        // Legacy backup with raw UID bucket key must still merge/restore seamlessly.
        remoteFiles["/dav/hashed/history.json"] = """
            {
              "v": 2,
              "historyByAccount": {
                "99887766": [
                  {"pid": "777", "kind": "illust", "title": "Legacy Raw UID Entry", "at": 1765000000000}
                ]
              },
              "searchHistory": [],
              "followedSeries": []
            }
        """.trimIndent()
        WebDavSyncEngine(WebDavClient(), settingsB, ReadingStore(kvB), FavoriteStore(kvB))
            .sync(cfg, SyncMode.SMART_MERGE)
        assertEquals(setOf("501", "777"), settingsB.current.history.map { it.pid }.toSet())
    }

    @Test
    fun downloadManifestSyncsEncryptedWithoutUrisAndIsOptionalForLegacyRemotes() = runBlocking {
        val cfg = WebDavConfig(
            serverUrl = baseUrl,
            username = "u",
            password = "p",
            remoteDir = "huiguang",
            passphrase = "manifest-passphrase",
            encryptAllData = true,
        )
        val kvA = InMemoryStore()
        val settingsA = SettingsStore(kvA)
        val sha = "a".repeat(64)
        settingsA.recordDownloadHistory(
            moe.huiguang.pixiv.data.media.DownloadHistoryRecord(
                id = "dl_novel_77",
                workId = "77",
                kind = moe.huiguang.pixiv.data.model.HistoryEntry.KIND_NOVEL,
                title = "Synced Novel",
                userName = "Writer",
                completedCount = 1,
                totalCount = 1,
                status = moe.huiguang.pixiv.data.media.DownloadHistoryRecord.STATUS_COMPLETED,
                savedUris = listOf("content://media/external/downloads/77"),
                createdAt = 1_760_000_000_000L,
                fileFingerprints = listOf(
                    moe.huiguang.pixiv.data.media.VerifiedFileFingerprint(
                        uri = "content://media/external/downloads/77",
                        sha256 = sha,
                        byteSize = 2048L,
                        mimeType = "text/plain",
                        lastModifiedSec = 1_760_000_000L,
                    ),
                ),
                integrityState = moe.huiguang.pixiv.data.media.DownloadHistoryRecord.INTEGRITY_VERIFIED,
            ),
        )
        val engineA = WebDavSyncEngine(WebDavClient(), settingsA, ReadingStore(kvA), FavoriteStore(kvA))
        val up = engineA.sync(cfg, SyncMode.UPLOAD_OVERWRITE)
        assertTrue("download_manifest" in up.syncedModules)
        assertTrue("download_manifest" in up.encryptedModules)
        val raw = remoteFiles["/dav/huiguang/download_manifest.json"]!!
        assertTrue(SyncCrypto.isEncryptedEnvelope(raw))
        assertFalse(raw.contains("content://"))
        assertFalse(raw.contains(sha))

        // Restore on fresh device B (simulates reinstall).
        val kvB = InMemoryStore()
        val settingsB = SettingsStore(kvB)
        val engineB = WebDavSyncEngine(WebDavClient(), settingsB, ReadingStore(kvB), FavoriteStore(kvB))
        val down = engineB.sync(cfg, SyncMode.DOWNLOAD_OVERWRITE)
        assertTrue("download_manifest" in down.syncedModules)
        val restored = settingsB.trustedDownloadManifest().single()
        assertEquals("77", restored.workId)
        assertEquals(sha, restored.sha256)
        assertEquals(2048L, restored.byteSize)

        // Legacy remote without download_manifest.json still syncs cleanly.
        remoteFiles.remove("/dav/huiguang/download_manifest.json")
        val kvC = InMemoryStore()
        val engineC = WebDavSyncEngine(WebDavClient(), SettingsStore(kvC), ReadingStore(kvC), FavoriteStore(kvC))
        val legacyDown = engineC.sync(cfg, SyncMode.DOWNLOAD_OVERWRITE)
        assertFalse("download_manifest" in legacyDown.syncedModules)
    }

    @Test
    fun syncCoversFanboxDirectNetworkAndViewerToolbarWhileKeepingFanboxCookieEncrypted(): Unit = runBlocking {
        val cfg = WebDavConfig(
            serverUrl = baseUrl,
            username = "u",
            password = "p",
            remoteDir = "r5",
            passphrase = "strong-sync-passphrase",
            encryptAllData = true,
            syncAccountTokens = true,
        )
        val kvA = InMemoryStore()
        val settingsA = SettingsStore(kvA)
        settingsA.setFanboxHideR18(true)
        settingsA.setFanboxCurrencyConvertEnabled(true)
        settingsA.setFanboxTargetCurrency(moe.huiguang.pixiv.data.model.FanboxCurrency.USD)
        settingsA.saveFanboxCookie("FANBOXSESSID=secret_cookie_12345678")
        settingsA.addFanboxSearchHistory("demo_query")
        settingsA.addFanboxHistory(
            moe.huiguang.pixiv.data.model.HistoryEntry(
                pid = "10000001",
                kind = moe.huiguang.pixiv.data.model.HistoryEntry.KIND_FANBOX_POST,
                title = "Restricted Post",
                thumbUrl = "",
                at = 1_765_000_000_000L,
                userName = "demo_creator",
            ),
        )
        settingsA.setDirectAccessEnabled(true)
        settingsA.setDirectSniBypass(false)
        settingsA.setDirectDohProvider(moe.huiguang.pixiv.data.net.DirectDohProvider.CLOUDFLARE_IP)
        settingsA.setDirectImageMirrorHost("i.pixiv.re")
        settingsA.setDirectCustomHostsRaw("pixiv.net 1.2.3.4")
        settingsA.setViewerToolbarNonImmersive(true)
        settingsA.setViewerToolbarPosition(moe.huiguang.pixiv.data.store.ViewerToolbarPosition.TOP)

        val engineA = WebDavSyncEngine(WebDavClient(), settingsA, ReadingStore(kvA), FavoriteStore(kvA))
        engineA.sync(cfg, SyncMode.UPLOAD_OVERWRITE)

        val rawSettings = remoteFiles["/dav/r5/settings.json"]!!
        assertFalse(rawSettings.contains("secret_cookie_12345678"))
        val rawSecrets = remoteFiles["/dav/r5/secrets.enc.json"]!!
        assertTrue(SyncCrypto.isEncryptedEnvelope(rawSecrets))
        assertFalse(rawSecrets.contains("secret_cookie_12345678"))

        val kvB = InMemoryStore()
        val settingsB = SettingsStore(kvB)
        WebDavSyncEngine(WebDavClient(), settingsB, ReadingStore(kvB), FavoriteStore(kvB))
            .sync(cfg, SyncMode.DOWNLOAD_OVERWRITE)

        val restored = settingsB.current
        assertTrue(restored.fanboxHideR18)
        assertTrue(restored.fanboxCurrencyConvertEnabled)
        assertEquals(moe.huiguang.pixiv.data.model.FanboxCurrency.USD, restored.fanboxTargetCurrency)
        assertEquals("secret_cookie_12345678", settingsB.peekFanboxCookie())
        assertEquals(listOf("demo_query"), restored.fanboxSearchHistory)
        assertEquals("10000001", restored.fanboxHistory.single().pid)
        assertTrue(restored.directAccessEnabled)
        assertFalse(restored.directSniBypass)
        assertEquals(moe.huiguang.pixiv.data.net.DirectDohProvider.CLOUDFLARE_IP, restored.directDohProvider)
        assertEquals("i.pixiv.re", restored.directImageMirrorHost)
        assertEquals("pixiv.net 1.2.3.4", restored.directCustomHostsRaw)
        assertTrue(restored.viewerToolbarNonImmersive)
        assertEquals(moe.huiguang.pixiv.data.store.ViewerToolbarPosition.TOP, restored.viewerToolbarPosition)
    }
}
