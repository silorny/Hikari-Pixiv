package moe.huiguang.pixiv.data

import moe.huiguang.pixiv.data.net.TranslationProvider
import moe.huiguang.pixiv.data.net.TranslationScope

import moe.huiguang.pixiv.data.model.HistoryEntry
import moe.huiguang.pixiv.data.model.ReaderBookmark
import moe.huiguang.pixiv.data.model.ReadingMark
import moe.huiguang.pixiv.data.model.SearchMode
import moe.huiguang.pixiv.data.model.uncropThumb
import moe.huiguang.pixiv.data.media.ImageDownloader
import moe.huiguang.pixiv.data.net.OAuthTokenResponse
import moe.huiguang.pixiv.data.net.SessionHolder
import moe.huiguang.pixiv.data.net.maskEmailAddress
import moe.huiguang.pixiv.data.net.maskTokenPreview
import moe.huiguang.pixiv.data.store.AppLanguage
import moe.huiguang.pixiv.data.store.ChineseScriptMode
import moe.huiguang.pixiv.data.store.ContentBadgeKind
import moe.huiguang.pixiv.data.store.ContentFilter
import moe.huiguang.pixiv.data.store.ContentFilterPolicy
import moe.huiguang.pixiv.data.store.FavoriteStore
import moe.huiguang.pixiv.data.store.ImageQuality
import moe.huiguang.pixiv.data.store.ImmersiveViewingMask
import moe.huiguang.pixiv.data.store.InMemoryKeyValueStore
import moe.huiguang.pixiv.data.store.PaperTheme
import moe.huiguang.pixiv.data.store.ReaderFontFamily
import moe.huiguang.pixiv.data.store.ReadingStore
import moe.huiguang.pixiv.data.store.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class StoreTest {
    @Test
    fun historyMaskMigratesNovelPageAndPersistsIndependentSelections() {
        val kv = InMemoryKeyValueStore(mapOf("history_filter" to "3"))
        val store = SettingsStore(kv)
        assertEquals(4, store.current.historyFilter)
        store.setHistoryFilter(1 or 2 or 8 or 16)
        assertEquals(27, SettingsStore(kv).current.historyFilter)
        store.setHistoryFilter(32 or 1)
        assertEquals(33, SettingsStore(kv).current.historyFilter)
        val tag = history("cat", HistoryEntry.KIND_TAG).copy(title = "Cat", exactTag = true)
        store.addHistory(tag.copy(exactTag = false))
        store.addHistory(tag)
        val stored = SettingsStore(kv).current.history
        assertEquals(1, stored.size)
        assertTrue(stored.single().at > 0L)
        assertEquals(listOf(tag), stored.map { it.copy(at = 0L) })
        store.setHistoryFilter(0)
        assertEquals(0, SettingsStore(kv).current.historyFilter)
    }

    @Test
    fun immersiveViewingMaskMigratesLegacyBooleanPersistsAndSyncs() {
        val legacyKv = InMemoryKeyValueStore()
        legacyKv.putBoolean("immersive_viewing", true)
        val migrated = SettingsStore(legacyKv)
        assertEquals(ImmersiveViewingMask.ALL, migrated.current.immersiveViewingMask)
        assertTrue(migrated.current.immersiveViewing)

        val partial = ImmersiveViewingMask.ILLUST or ImmersiveViewingMask.NOVEL
        migrated.setImmersiveViewingMask(partial)
        val reloaded = SettingsStore(legacyKv)
        assertEquals(partial, reloaded.current.immersiveViewingMask)
        assertTrue(reloaded.current.isImmersiveFor("illust"))
        assertFalse(reloaded.current.isImmersiveFor("manga"))
        assertTrue(reloaded.current.isImmersiveFor("novel"))

        val target = SettingsStore(InMemoryKeyValueStore())
        target.applySyncSettingsJson(reloaded.exportSyncSettingsJson())
        assertEquals(partial, target.current.immersiveViewingMask)

        target.setImmersiveViewingMask(ImmersiveViewingMask.NONE)
        assertFalse(target.current.immersiveViewing)
        assertFalse(target.current.isImmersiveFor("illust"))
        assertFalse(target.current.isImmersiveFor("manga"))
        assertFalse(target.current.isImmersiveFor("novel"))
    }


    @Test
    fun lateTagCoversPreserveOrderAndRespectRevisitsAndDeletion() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)
        val tag = history("cat", HistoryEntry.KIND_TAG, 10)
        val work = history("cat", at = 11)
        store.addHistory(tag)
        store.addHistory(work)
        store.updateTagHistoryCover(tag.pid, tag.at, "cover")
        val covered = tag.copy(thumbUrl = "cover")
        assertEquals(listOf(work, covered), SettingsStore(kv).current.history)
        store.addHistory(tag.copy(at = 12))
        store.updateTagHistoryCover(tag.pid, tag.at, "stale")
        assertEquals(listOf(covered.copy(at = 12), work), SettingsStore(kv).current.history)
        store.removeHistory(tag.pid, tag.kind)
        store.updateTagHistoryCover(tag.pid, 12, "deleted")
        assertEquals(listOf(work), SettingsStore(kv).current.history)
    }

    @Test
    fun historyIsScopedPerAccountAndMigratesLegacyOnce() {
        val legacyJson = """[{"pid":"999","kind":"illust","title":"Legacy","thumb":"","at":1,"user":"","type":0}]"""
        val kv = InMemoryKeyValueStore(
            mapOf(
                "history" to legacyJson,
                "user_id" to "1001",
                "oauth_access_token" to "acc_a",
                "oauth_refresh_token" to "ref_a",
                "oauth_expires_at" to "9999999999999",
            ),
        )
        val store = SettingsStore(kv)
        // Legacy history migrates once into account 1001 under a hashed key and removes the global key.
        assertEquals(listOf("999"), store.current.history.map { it.pid })
        assertNull(kv.getString("history"))
        assertNull(kv.getString("history_user_1001"))
        val hashed1001Key = kv.snapshot().keys.firstOrNull { it.startsWith("history_acct_") }
        assertNotNull(hashed1001Key)
        assertFalse(hashed1001Key!!.contains("1001"))

        val workA = history("101", at = 10)
        val workB = history("202", at = 20)
        val workGuest = history("303", at = 30)
        store.addHistory(workA)
        assertEquals(listOf("101", "999"), store.current.history.map { it.pid })

        // Saving/activating a second account must NOT inherit account 1001's history or legacy history.
        store.saveOAuthAccount(
            OAuthTokenResponse(
                accessToken = "acc_b",
                refreshToken = "ref_b",
                expiresInSeconds = 3600,
                expiresAtMillis = 9_999_999_999_999L,
                userId = "2002",
                userName = "Bob",
            ),
        )
        assertTrue(store.current.history.isEmpty())
        store.addHistory(workB)
        assertEquals(listOf("202"), store.current.history.map { it.pid })
        val hashed2002Key = kv.snapshot().keys.firstOrNull { it.startsWith("history_acct_") && it != hashed1001Key }
        assertNotNull(hashed2002Key)
        assertFalse(hashed2002Key!!.contains("2002"))

        // Switching back restores account 1001's history.
        assertTrue(store.switchAccount("1001"))
        assertEquals(listOf("101", "999"), store.current.history.map { it.pid })

        // Removing the active account deletes its history bucket and falls back to account 2002's history.
        assertTrue(store.removeAccount("1001"))
        assertNull(kv.getString(hashed1001Key))
        assertEquals("2002", store.current.session?.userId)
        assertEquals(listOf("202"), store.current.history.map { it.pid })

        // Removing the last account deletes its history bucket and switches to guest history.
        assertTrue(store.removeAccount("2002"))
        assertNull(kv.getString(hashed2002Key))
        assertNull(store.current.session)
        assertTrue(store.current.history.isEmpty())
        store.addHistory(workGuest)
        assertEquals(listOf("303"), store.current.history.map { it.pid })

        // Re-signing in as account 2002 starts clean without leaking guest entries.
        store.saveOAuthAccount(
            OAuthTokenResponse(
                accessToken = "acc_b2",
                refreshToken = "ref_b2",
                expiresInSeconds = 3600,
                expiresAtMillis = 9_999_999_999_999L,
                userId = "2002",
                userName = "Bob",
            ),
        )
        assertTrue(store.current.history.isEmpty())
        store.addHistory(workB)

        // Logout falls back to guest history (303) and deletes account 2002's history bucket.
        store.logout()
        assertEquals(listOf("303"), store.current.history.map { it.pid })
        assertNull(kv.getString(hashed2002Key))
    }

    @Test
    fun legacyPlaintextHistoryKeyMigratesToHashedKeyAndIsRemoved() {
        val legacyJson = """[{"pid":"777","kind":"illust","title":"Plain Legacy","thumb":"","at":100,"user":"","type":0}]"""
        val kv = InMemoryKeyValueStore(
            mapOf(
                "history_user_8888" to legacyJson,
                "user_id" to "8888",
                "oauth_access_token" to "acc_x",
                "oauth_refresh_token" to "ref_x",
                "oauth_expires_at" to "9999999999999",
            ),
        )
        val store = SettingsStore(kv)
        assertEquals(listOf("777"), store.current.history.map { it.pid })
        assertNull(kv.getString("history_user_8888"))
        val hashed = kv.snapshot().keys.firstOrNull { it.startsWith("history_acct_") }
        assertNotNull(hashed)
        assertFalse(hashed!!.contains("8888"))
    }

    @Test
    fun historyTimestampsNormalizeSafelyAndMergePrefersNewerTimestampWithRicherMetadata() {
        val legacyJson = """[
            {"pid":"1","kind":"illust","title":"Undated"},
            {"pid":"2","kind":"illust","title":"Seconds","at":1700000000}
        ]"""
        val kv = InMemoryKeyValueStore(mapOf("history" to legacyJson))
        val store = SettingsStore(kv)
        val loaded = store.current.history
        // Preserves legacy undated entries at 0L and upgrades 10-digit Unix seconds to millis.
        assertEquals(0L, loaded.first { it.pid == "1" }.at)
        assertFalse(loaded.first { it.pid == "1" }.hasRecordedTimestamp)
        assertEquals(1_700_000_000_000L, loaded.first { it.pid == "2" }.at)
        assertTrue(loaded.first { it.pid == "2" }.hasRecordedTimestamp)

        // addHistory auto-fills positive timestamp when caller omits it (at <= 0L).
        store.addHistory(HistoryEntry(pid = "3", kind = HistoryEntry.KIND_ILLUST, title = "New", thumbUrl = "", at = 0L))
        assertTrue(store.current.history.first { it.pid == "3" }.at > 0L)

        // applySyncHistory prefers newer timestamp and backfills missing cover/user metadata from older copy.
        store.applySyncHistory(
            history = listOf(
                HistoryEntry(
                    pid = "1",
                    kind = HistoryEntry.KIND_ILLUST,
                    title = "Undated",
                    thumbUrl = "",
                    at = 1_700_000_005_000L,
                    userName = "Alice",
                ),
                HistoryEntry(
                    pid = "2",
                    kind = HistoryEntry.KIND_ILLUST,
                    title = "Seconds",
                    thumbUrl = "https://i.pximg.net/2.jpg",
                    at = 0L,
                ),
            ),
            searchHistory = emptyList(),
            merge = true,
        )
        val merged1 = store.current.history.first { it.pid == "1" }
        val merged2 = store.current.history.first { it.pid == "2" }
        assertEquals(1_700_000_005_000L, merged1.at)
        assertEquals("Alice", merged1.userName)
        assertEquals(1_700_000_000_000L, merged2.at)
        assertEquals("https://i.pximg.net/2.jpg", merged2.thumbUrl)
    }

    @Test
    fun `fanbox history is isolated from pixiv history and search history removes single item`() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)

        store.addHistory(history("100", HistoryEntry.KIND_ILLUST, at = 1_000L))
        store.addFanboxHistory(history("200", HistoryEntry.KIND_FANBOX_POST, at = 2_000L))
        store.addFanboxHistory(history("artist_a", HistoryEntry.KIND_FANBOX_CREATOR, at = 3_000L))

        assertEquals(listOf("100"), store.current.history.map { it.pid })
        assertEquals(listOf("artist_a", "200"), store.current.fanboxHistory.map { it.pid })

        store.removeFanboxHistory("200", HistoryEntry.KIND_FANBOX_POST)
        assertEquals(listOf("artist_a"), store.current.fanboxHistory.map { it.pid })
        assertEquals(listOf("100"), store.current.history.map { it.pid })

        store.clearFanboxHistory()
        assertTrue(store.current.fanboxHistory.isEmpty())
        assertEquals(listOf("100"), store.current.history.map { it.pid })

        store.addFanboxSearchHistory("alpha")
        store.addFanboxSearchHistory("beta")
        store.removeFanboxSearchHistory("alpha")
        assertEquals(listOf("beta"), store.current.fanboxSearchHistory)
    }

    @Test
    fun `account lifecycle clears fanbox cookie and bound history while preserving search history and unbound history`() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)

        // 1. Unbound FANBOX history behaves like guest history and survives logout.
        store.saveOAuthSession("acc_1", "ref_1", 9_999_999_999_999L, "1001")
        store.addFanboxHistory(history("guest_post", HistoryEntry.KIND_FANBOX_POST, at = 1_000L))
        store.addFanboxSearchHistory("kept_term")
        store.logout()
        assertEquals(listOf("guest_post"), store.current.fanboxHistory.map { it.pid })
        assertEquals(listOf("kept_term"), store.current.fanboxSearchHistory)

        // 2. removeAccount on the last account clears FANBOX cookie & bound history.
        store.saveOAuthSession("acc_2", "ref_2", 9_999_999_999_999L, "2002")
        store.saveFanboxCookie("FANBOXSESSID=2002_secret_token")
        store.addFanboxHistory(history("bound_post_1", HistoryEntry.KIND_FANBOX_POST, at = 2_000L))
        assertTrue(store.removeAccount("2002"))
        assertFalse(store.current.hasFanboxSession)
        assertNull(store.peekFanboxCookie())
        assertTrue(store.current.fanboxHistory.isEmpty())
        assertEquals(listOf("kept_term"), store.current.fanboxSearchHistory)

        // 3. invalidateActiveSession when no accounts remain clears FANBOX cookie & bound history.
        store.saveOAuthSession("acc_3", "ref_3", 9_999_999_999_999L, "3003")
        store.saveFanboxCookie("FANBOXSESSID=3003_secret_token")
        store.addFanboxHistory(history("bound_post_2", HistoryEntry.KIND_FANBOX_POST, at = 3_000L))
        store.invalidateActiveSession()
        assertFalse(store.current.hasFanboxSession)
        assertNull(store.peekFanboxCookie())
        assertTrue(store.current.fanboxHistory.isEmpty())
        assertEquals(listOf("kept_term"), store.current.fanboxSearchHistory)
    }

    @Test
    fun supplementalWebCookiePersistsAcrossReloadAndOAuthRefresh() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)
        store.saveOAuthAccount(
            OAuthTokenResponse(
                accessToken = "acc_1",
                refreshToken = "ref_1",
                expiresInSeconds = 3600,
                expiresAtMillis = 9_999_999_999_999L,
                userId = "12345",
                userName = "Alice",
            ),
        )
        assertFalse(store.current.session!!.hasCookie)
        assertFalse(store.current.showR18InRecommend)

        assertTrue(store.saveSupplementalWebCookie("12345", "PHPSESSID=12345_secret"))
        assertTrue(store.current.session!!.isOAuth)
        assertTrue(store.current.session!!.hasCookie)
        assertEquals("PHPSESSID=12345_secret", store.current.session!!.cookie)
        store.setShowR18InRecommend(true)

        // Reload from storage preserves both OAuth tokens, supplemental cookie, and toggle.
        val reloaded = SettingsStore(kv)
        assertTrue(reloaded.current.session!!.isOAuth)
        assertEquals("PHPSESSID=12345_secret", reloaded.current.session!!.cookie)
        assertTrue(reloaded.current.showR18InRecommend)

        // OAuth token refresh MUST preserve the bound supplemental cookie.
        reloaded.saveOAuthAccount(
            OAuthTokenResponse(
                accessToken = "acc_2",
                refreshToken = "ref_2",
                expiresInSeconds = 3600,
                expiresAtMillis = 9_999_999_999_999L,
                userId = "12345",
            ),
        )
        assertEquals("acc_2", reloaded.current.session!!.accessToken)
        assertEquals("PHPSESSID=12345_secret", reloaded.current.session!!.cookie)

        // Clearing supplemental cookie keeps OAuth session active and turns off R-18 mix toggle.
        assertTrue(reloaded.clearSupplementalWebCookie("12345"))
        assertTrue(reloaded.current.session!!.isOAuth)
        assertFalse(reloaded.current.session!!.hasCookie)
        assertFalse(reloaded.current.showR18InRecommend)

        // Cookie-only account must refuse clearSupplementalWebCookie so it is never logged out.
        reloaded.saveSession("PHPSESSID=67890_only", "67890")
        assertFalse(reloaded.clearSupplementalWebCookie("67890"))
        assertEquals("PHPSESSID=67890_only", reloaded.current.session!!.cookie)
    }

    private fun history(pid: String, kind: String = HistoryEntry.KIND_ILLUST, at: Long = 0) =
        HistoryEntry(pid = pid, kind = kind, title = "作品 $pid", thumbUrl = "", at = at)

    private fun mark(id: String, at: Long, block: Int = 3, total: Int = 10) =
        ReadingMark(novelId = id, title = "小説 $id", blockIndex = block, totalBlocks = total, updatedAt = at, bookmarked = false)

    // ------------------------------------------------------------- settings

    @Test
    fun `settings survive a new instance`() {
        val kv = InMemoryKeyValueStore()
        SettingsStore(kv).apply {
            saveSession("PHPSESSID=abc", "12345")
            setRevealR18(false)
            setLanguage(AppLanguage.TRADITIONAL_CHINESE_HK)
        }

        val reloaded = SettingsStore(kv).current
        assertEquals("PHPSESSID=abc", reloaded.session?.cookie)
        assertEquals("12345", reloaded.session?.userId)
        assertFalse(reloaded.revealR18)
        assertEquals(AppLanguage.TRADITIONAL_CHINESE_HK, reloaded.language)
    }

    @Test
    fun `logout clears the stored session`() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)
        store.saveSession("PHPSESSID=abc", "12345")
        store.setSessionUserName("silorny")
        assertEquals("silorny", store.current.sessionUserName)
        assertEquals("silorny", SettingsStore(kv).current.sessionUserName)
        store.logout()
        assertNull(store.current.session)
        assertEquals("", store.current.sessionUserName)
        assertNull(SettingsStore(kv).current.session)
        assertEquals("", SettingsStore(kv).current.sessionUserName)
    }

    @Test
    fun `oauth session and pkce verifier persist and clear on logout`() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)
        store.savePendingPkceVerifier("verifier_xyz_123")
        assertEquals("verifier_xyz_123", store.peekPendingPkceVerifier())

        store.saveOAuthSession(
            accessToken = "acc_123",
            refreshToken = "ref_456",
            expiresAtMillis = 9_999_999L,
            userId = "987654",
        )
        assertNull(store.peekPendingPkceVerifier())

        val reloaded = SettingsStore(kv).current.session
        assertNotNull(reloaded)
        assertTrue(reloaded!!.isOAuth)
        assertEquals("acc_123", reloaded.accessToken)
        assertEquals("ref_456", reloaded.refreshToken)
        assertEquals(9_999_999L, reloaded.expiresAtMillis)
        assertEquals("987654", reloaded.userId)

        store.logout()
        assertNull(store.current.session)
        assertNull(SettingsStore(kv).current.session)
    }

    @Test
    fun `multi-account storage supports adding, switching, metadata merging, and removing`() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)

        store.saveOAuthAccount(
            OAuthTokenResponse(
                accessToken = "acc_a",
                refreshToken = "ref_a_1234567890",
                expiresInSeconds = 3600,
                expiresAtMillis = 5_000_000L,
                userId = "1001",
                userName = "Alice",
                userAccount = "alice_px",
                mailAddress = "alice@example.com",
                avatarUrl = "https://i.pximg.net/a.jpg",
                isPremium = true,
                xRestrict = 2,
                isMailAuthorized = true,
                hasUserMetadata = true,
            ),
        )
        store.saveOAuthAccount(
            OAuthTokenResponse(
                accessToken = "acc_b",
                refreshToken = "ref_b_0987654321",
                expiresInSeconds = 3600,
                expiresAtMillis = 6_000_000L,
                userId = "2002",
                userName = "Bob",
                userAccount = "bob_px",
                mailAddress = "bob@example.org",
                avatarUrl = "https://i.pximg.net/b.jpg",
                isPremium = false,
                xRestrict = 1,
                isMailAuthorized = false,
                hasUserMetadata = true,
            ),
        )

        assertEquals(2, store.current.accounts.size)
        assertEquals("2002", store.current.session?.userId)
        assertEquals("Bob", store.current.sessionUserName)
        assertEquals("acc_b", SessionHolder.accessToken)

        val reloaded = SettingsStore(kv)
        assertEquals(2, reloaded.current.accounts.size)
        assertEquals("2002", reloaded.current.activeAccount?.userId)
        assertEquals("bob@example.org", reloaded.current.activeAccount?.mailAddress)
        assertEquals(1, reloaded.current.activeAccount?.xRestrict)

        assertTrue(reloaded.switchAccount("1001"))
        assertFalse(reloaded.switchAccount("1001"))
        assertEquals("1001", reloaded.current.session?.userId)
        assertEquals("Alice", reloaded.current.sessionUserName)
        assertEquals("acc_a", SessionHolder.accessToken)
        assertEquals("ref_a_1234567890", reloaded.current.activeAccount?.refreshToken)
        assertTrue(reloaded.current.activeAccount!!.isPremium)

        reloaded.saveOAuthSession(
            accessToken = "acc_a_new",
            refreshToken = "ref_a_new",
            expiresAtMillis = 9_000_000L,
            userId = "1001",
        )
        assertEquals("alice@example.com", reloaded.current.activeAccount?.mailAddress)
        assertEquals("Alice", reloaded.current.activeAccount?.name)
        assertTrue(reloaded.current.activeAccount!!.isPremium)
        assertEquals("ref_a_new", reloaded.current.activeAccount?.refreshToken)

        assertTrue(reloaded.removeAccount("1001"))
        assertEquals(1, reloaded.current.accounts.size)
        assertEquals("2002", reloaded.current.session?.userId)
        assertEquals("Bob", reloaded.current.sessionUserName)

        assertTrue(reloaded.removeAccount("2002"))
        assertTrue(reloaded.current.accounts.isEmpty())
        assertNull(reloaded.current.session)
        assertNull(SessionHolder.userId)
    }

    @Test
    fun `legacy single-session storage migrates transparently into accounts list`() {
        val kv = InMemoryKeyValueStore()
        kv.putString("oauth_access_token", "legacy_acc")
        kv.putString("oauth_refresh_token", "legacy_ref_123456")
        kv.putString("oauth_expires_at", "7777777")
        kv.putString("user_id", "55555")
        kv.putString("session_user_name", "LegacyUser")

        val store = SettingsStore(kv)
        assertEquals(1, store.current.accounts.size)
        val active = store.current.activeAccount
        assertNotNull(active)
        assertEquals("55555", active!!.userId)
        assertEquals("LegacyUser", active.name)
        assertEquals("legacy_ref_123456", active.refreshToken)
        assertTrue(active.canExportToken)
        assertFalse(active.metadataSynced)
    }

    @Test
    fun `invalidateActiveSession drops active account to guest without silently switching accounts`() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)
        var invalidatedUid: String? = null
        var invalidatedNotified = false
        store.onSessionInvalidated = { uid ->
            invalidatedUid = uid
            invalidatedNotified = true
        }
        store.saveOAuthSession("acc_1", "ref_1_1234567890", 5_000L, "111")
        store.saveOAuthSession("acc_2", "ref_2_1234567890", 6_000L, "222")
        assertEquals("222", store.current.session?.userId)

        store.invalidateActiveSession()
        assertTrue(invalidatedNotified)
        assertEquals("222", invalidatedUid)
        assertEquals(listOf("111"), store.current.accounts.map { it.userId })
        assertNull(store.current.session)
        assertNull(SessionHolder.userId)
        assertNull(SettingsStore(kv).current.session)
        assertEquals(listOf("111"), SettingsStore(kv).current.accounts.map { it.userId })
    }

    @Test
    fun `maskEmailAddress and maskTokenPreview handle normal and edge inputs safely`() {
        assertEquals("*****@example.com", maskEmailAddress("alice@example.com"))
        assertEquals("***@b.co", maskEmailAddress("a@b.co"))
        assertEquals("********", maskEmailAddress("not-an-email"))
        assertEquals("", maskEmailAddress("   "))

        assertEquals("abcd••••••••wxyz", maskTokenPreview("abcd1234567890wxyz"))
        assertEquals("••••••", maskTokenPreview("123456"))
        assertEquals("", maskTokenPreview(""))
    }

    @Test
    fun `searchHistory is independent from browsing history and supports dedup, remove, and clear`() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)
        store.addHistory(history("123456"))
        store.addSearchHistory("初音ミク", SearchMode.TAG, at = 100L)
        store.addSearchHistory("風景", SearchMode.KEYWORD, at = 200L)
        store.addSearchHistory("  初音ミク  ", SearchMode.KEYWORD, at = 300L)

        val reloaded = SettingsStore(kv)
        assertEquals(listOf("初音ミク", "風景"), reloaded.current.searchHistory.map { it.query })
        assertEquals("keyword", reloaded.current.searchHistory.first().mode)
        assertEquals(1, reloaded.current.history.size)

        reloaded.removeSearchHistory("風景")
        assertEquals(listOf("初音ミク"), SettingsStore(kv).current.searchHistory.map { it.query })

        reloaded.clearSearchHistory()
        assertTrue(SettingsStore(kv).current.searchHistory.isEmpty())
        assertEquals(1, SettingsStore(kv).current.history.size)
    }

    @Test
    fun `showFollowingAuthorWorks defaults to true and persists updates`() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)
        assertEquals(true, store.current.showFollowingAuthorWorks)

        store.setShowFollowingAuthorWorks(false)
        assertEquals(false, store.current.showFollowingAuthorWorks)
        assertEquals(false, SettingsStore(kv).current.showFollowingAuthorWorks)
    }

    @Test
    fun `notification toggles persist and baselines collect unseen ids cleanly`() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)
        assertTrue(store.current.notifFollowedYou)
        assertTrue(store.current.notifMyPixivApproved)
        assertTrue(store.current.notifFollowingWorks)
        assertTrue(store.current.notifSeriesUpdates)
        assertTrue(store.current.notifPixivision)
        assertTrue(store.current.notifFanboxFollowingPosts)
        assertTrue(store.current.notifDownload)
        assertTrue(store.current.notifAppUpdate)
        assertFalse(store.current.autoFollowOnBookmark)
        assertFalse(store.current.autoDownloadOnBookmark)
        assertFalse(store.current.autoBookmarkOnDownload)

        store.setNotifFollowedYou(false)
        store.setNotifMyPixivApproved(false)
        store.setNotifFollowingWorks(false)
        store.setNotifSeriesUpdates(false)
        store.setNotifPixivision(false)
        store.setNotifFanboxFollowingPosts(false)
        store.setNotifDownload(false)
        store.setNotifAppUpdate(false)
        store.setAutoFollowOnBookmark(true)
        store.setAutoDownloadOnBookmark(true)
        store.setAutoBookmarkOnDownload(true)

        val reloaded = SettingsStore(kv).current
        assertFalse(reloaded.notifFollowedYou)
        assertFalse(reloaded.notifMyPixivApproved)
        assertFalse(reloaded.notifFollowingWorks)
        assertFalse(reloaded.notifSeriesUpdates)
        assertFalse(reloaded.notifPixivision)
        assertFalse(reloaded.notifFanboxFollowingPosts)
        assertFalse(reloaded.notifDownload)
        assertFalse(reloaded.notifAppUpdate)
        assertFalse(reloaded.anyPixivNotificationEnabled)
        assertTrue(reloaded.autoFollowOnBookmark)
        assertTrue(reloaded.autoDownloadOnBookmark)
        assertTrue(reloaded.autoBookmarkOnDownload)

        // First call seeds baseline silently; second call returns only unseen IDs
        assertTrue(
            store.collectUnseenIdsAndUpdate(
                SettingsStore.KEY_NOTIF_SEEN_FOLLOWERS,
                listOf("10", "11"),
            ).isEmpty(),
        )
        assertEquals(
            listOf("12"),
            store.collectUnseenIdsAndUpdate(
                SettingsStore.KEY_NOTIF_SEEN_FOLLOWERS,
                listOf("12", "10"),
            ),
        )

        store.logout()
        // Baseline cleared after logout -> next poll seeds silently again
        assertTrue(
            store.collectUnseenIdsAndUpdate(
                SettingsStore.KEY_NOTIF_SEEN_FOLLOWERS,
                listOf("12"),
            ).isEmpty(),
        )
    }

    @Test
    fun `history is newest first and de-duplicated by pid and kind`() {
        val store = SettingsStore(InMemoryKeyValueStore())
        store.addHistory(history("1"))
        store.addHistory(history("2"))
        store.addHistory(history("1"))
        val list = store.current.history
        assertEquals(listOf("1", "2"), list.map { it.pid })
        assertEquals(2, list.size)
    }

    @Test
    fun `same pid as illust and novel are two entries`() {
        val store = SettingsStore(InMemoryKeyValueStore())
        store.addHistory(history("21962805", HistoryEntry.KIND_ILLUST))
        store.addHistory(history("21962805", HistoryEntry.KIND_NOVEL))
        assertEquals(2, store.current.history.size)
    }

    @Test
    fun `history is capped at sixty`() {
        val store = SettingsStore(InMemoryKeyValueStore())
        repeat(70) { store.addHistory(history(it.toString())) }
        assertEquals(60, store.current.history.size)
        assertEquals("69", store.current.history.first().pid)
    }

    @Test
    fun `removeHistory removes only matching pid and kind and persists`() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)
        store.addHistory(history("100", HistoryEntry.KIND_ILLUST))
        store.addHistory(history("100", HistoryEntry.KIND_NOVEL))
        store.addHistory(history("200", HistoryEntry.KIND_ILLUST))

        store.removeHistory("100", HistoryEntry.KIND_ILLUST)

        val remaining = SettingsStore(kv).current.history
        assertEquals(2, remaining.size)
        assertFalse(remaining.any { it.pid == "100" && it.kind == HistoryEntry.KIND_ILLUST })
        assertTrue(remaining.any { it.pid == "100" && it.kind == HistoryEntry.KIND_NOVEL })
        assertTrue(remaining.any { it.pid == "200" && it.kind == HistoryEntry.KIND_ILLUST })
    }

    @Test
    fun `touch haptics survive reload and sync without being reset by legacy backups`() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)
        assertTrue(store.current.touchHaptics)
        store.setTouchHaptics(false)
        val reloaded = SettingsStore(kv)
        assertFalse(reloaded.current.touchHaptics)
        val restored = SettingsStore(InMemoryKeyValueStore())
        restored.applySyncSettingsJson(reloaded.exportSyncSettingsJson())
        assertFalse(restored.current.touchHaptics)
        restored.applySyncSettingsJson(org.json.JSONObject().put("leftHanded", true))
        assertFalse(restored.current.touchHaptics)
        assertTrue(restored.current.leftHanded)
    }

    @Test
    fun `contour glow persists across store reloads`() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)
        assertTrue(store.current.contourGlow)

        store.setContourGlow(false)

        assertFalse(SettingsStore(kv).current.contourGlow)
    }

    @Test
    fun `viewer reading mode persists across store reloads`() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)
        assertTrue(store.current.viewerVertical)

        store.setViewerVertical(false)

        assertFalse(SettingsStore(kv).current.viewerVertical)
    }

    @Test
    fun `reader style survives a new instance`() {
        val kv = InMemoryKeyValueStore()
        SettingsStore(kv).apply {
            setReaderFontSize(21)
            setReaderWeight(700)
            setReaderIndent(false)
            setReaderPaperTheme(PaperTheme.SAGE)
            setReaderLineSpacing(2.2f)
        }

        val reader = SettingsStore(kv).current.reader
        assertEquals(21, reader.fontSize)
        assertEquals(700, reader.weight)
        assertFalse(reader.indent)
        assertEquals(PaperTheme.SAGE, reader.paperTheme)
        assertEquals(2.2f, reader.lineSpacing, 0.001f)
    }

    @Test
    fun `reader font size is clamped to the supported range`() {
        val store = SettingsStore(InMemoryKeyValueStore())
        store.setReaderFontSize(99)
        assertEquals(23, store.current.reader.fontSize)
        store.setReaderFontSize(1)
        assertEquals(13, store.current.reader.fontSize)
    }

    @Test
    fun `left handed preference persists across store reloads`() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)
        assertFalse(store.current.leftHanded)
        store.setLeftHanded(true)
        assertTrue(store.current.leftHanded)
        assertTrue(SettingsStore(kv).current.leftHanded)
    }

    @Test
    fun `content filter, quality tiers, and bottom scroll button persist across reloads`() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)
        assertEquals(ContentFilterPolicy.SHOW, store.current.r18Filter)
        assertEquals(ContentFilterPolicy.SHOW, store.current.r18gFilter)
        assertEquals(ContentFilterPolicy.SHOW, store.current.aiFilter)
        assertEquals(ImageQuality.LOW, store.current.waterfallQuality)
        assertEquals(ImageQuality.MEDIUM, store.current.listQuality)
        assertEquals(ImageQuality.MEDIUM, store.current.detailQuality)
        assertTrue(store.current.bottomBarScrollToTop)

        store.setR18Filter(ContentFilterPolicy.BLUR)
        store.setR18gFilter(ContentFilterPolicy.FILTER)
        store.setAiFilter(ContentFilterPolicy.BLUR)
        store.setWaterfallQuality(ImageQuality.HIGH)
        store.setListQuality(ImageQuality.ORIGINAL)
        store.setDetailQuality(ImageQuality.ORIGINAL)
        store.setBottomBarScrollToTop(false)
        store.setDeveloperModeEnabled(true)
        store.addHistory(
            HistoryEntry(
                pid = "999",
                kind = HistoryEntry.KIND_ILLUST,
                title = "t",
                thumbUrl = "",
                at = 1L,
                xRestrict = 2,
                aiType = 2,
                tags = listOf("miku", "scenery"),
            ),
        )

        val reloaded = SettingsStore(kv).current
        assertEquals(ContentFilterPolicy.BLUR, reloaded.r18Filter)
        assertEquals(ContentFilterPolicy.FILTER, reloaded.r18gFilter)
        assertEquals(ContentFilterPolicy.BLUR, reloaded.aiFilter)
        assertEquals(ImageQuality.HIGH, reloaded.waterfallQuality)
        // List cards must never keep ORIGINAL; it coerces down to HIGH.
        assertEquals(ImageQuality.HIGH, reloaded.listQuality)
        assertEquals(ImageQuality.ORIGINAL, reloaded.detailQuality)
        assertEquals(ImageQuality.ORIGINAL, reloaded.illustViewerQuality)
        assertEquals(ImageQuality.HIGH, reloaded.mangaViewerQuality)
        assertEquals(0, reloaded.mangaPreloadPages)
        assertTrue(reloaded.showFanboxEntry)
        assertFalse(reloaded.bottomBarScrollToTop)
        assertTrue(reloaded.developerModeEnabled)
        assertEquals(2, reloaded.history.single().xRestrict)
        assertEquals(2, reloaded.history.single().aiType)
        assertEquals(listOf("miku", "scenery"), reloaded.history.single().tags)
    }

    @Test
    fun `split viewer quality, legacy migration, manga preload clamp, and fanbox entry toggle persist`() {
        val legacyKv = InMemoryKeyValueStore().apply {
            putString("viewer_quality", ImageQuality.MEDIUM.key)
        }
        val migrated = SettingsStore(legacyKv).current
        assertEquals(ImageQuality.MEDIUM, migrated.illustViewerQuality)
        assertEquals(ImageQuality.MEDIUM, migrated.mangaViewerQuality)

        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)
        assertEquals(ImageQuality.ORIGINAL, store.current.illustViewerQuality)
        assertEquals(ImageQuality.HIGH, store.current.mangaViewerQuality)
        assertEquals(0, store.current.mangaPreloadPages)
        assertTrue(store.current.showFanboxEntry)

        store.setIllustViewerQuality(ImageQuality.HIGH)
        store.setMangaViewerQuality(ImageQuality.LOW)
        store.setMangaPreloadPages(99)
        store.setShowFanboxEntry(false)

        val reloaded = SettingsStore(kv).current
        assertEquals(ImageQuality.HIGH, reloaded.illustViewerQuality)
        assertEquals(ImageQuality.LOW, reloaded.mangaViewerQuality)
        assertEquals(6, reloaded.mangaPreloadPages)
        assertFalse(reloaded.showFanboxEntry)

        store.setMangaPreloadPages(-3)
        assertEquals(0, SettingsStore(kv).current.mangaPreloadPages)
    }

    @Test
    fun `directAutoYieldOnVpn defaults on persists resets and exports cleanly`() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)
        assertTrue(store.current.directAutoYieldOnVpn)
        assertTrue(store.current.directNetworkConfig.autoYieldOnVpn)

        store.setDirectAutoYieldOnVpn(false)
        assertFalse(SettingsStore(kv).current.directAutoYieldOnVpn)
        assertFalse(SettingsStore(kv).current.directNetworkConfig.autoYieldOnVpn)

        val exported = store.exportSyncSettingsJson()
        assertFalse(exported.getBoolean("directAutoYieldOnVpn"))

        store.resetDirectNetworkConfig()
        assertTrue(SettingsStore(kv).current.directAutoYieldOnVpn)

        store.applySyncSettingsJson(exported, merge = false)
        assertFalse(SettingsStore(kv).current.directAutoYieldOnVpn)
    }

    @Test
    fun `content filter prioritizes R-18G over R-18 over AI and enforces hide or blur`() {
        val filter = ContentFilter(
            r18 = ContentFilterPolicy.SHOW,
            r18g = ContentFilterPolicy.BLUR,
            ai = ContentFilterPolicy.SHOW,
        )
        assertEquals(listOf(ContentBadgeKind.R18G, ContentBadgeKind.AI), filter.activeBadges(2, 2))
        assertEquals(listOf(ContentBadgeKind.R18, ContentBadgeKind.AI), filter.activeBadges(1, 2))
        assertTrue(filter.shouldBlur(2, 2))
        assertFalse(filter.shouldBlur(1, 2))
        assertFalse(filter.shouldHide(2, 2))

        val strictAi = filter.copy(ai = ContentFilterPolicy.FILTER)
        assertTrue(strictAi.shouldHide(2, 2))
        assertFalse(strictAi.shouldHide(2, 1))
    }

    @Test
    fun `welcome consent persists across store reloads`() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)
        assertFalse(store.current.welcomeAccepted)
        store.setWelcomeAccepted(true)
        assertTrue(store.current.welcomeAccepted)
        assertTrue(SettingsStore(kv).current.welcomeAccepted)
    }

    @Test
    fun `favorite tags toggle and persist across store reloads`() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)
        assertTrue(store.current.favoriteTags.isEmpty())

        assertTrue(store.toggleFavoriteTag("風景"))
        assertTrue(store.toggleFavoriteTag("少女"))
        assertEquals(listOf("少女", "風景"), SettingsStore(kv).current.favoriteTags)

        assertFalse(store.toggleFavoriteTag("風景"))
        assertEquals(listOf("少女"), SettingsStore(kv).current.favoriteTags)
    }

    @Test
    fun `blocked tags toggle, persist, and filter works unless excluded`() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)
        assertTrue(store.current.blockedTags.isEmpty())

        assertTrue(store.toggleBlockedTag("AI-generated"))
        assertTrue(store.toggleBlockedTag("R-18"))
        assertEquals(listOf("R-18", "AI-generated"), SettingsStore(kv).current.blockedTags)

        val filter = store.current.contentFilter
        assertTrue(filter.shouldHide(0, 0, listOf("风景", "ai-generated")))
        assertFalse(filter.shouldHide(0, 0, listOf("风景")))
        assertFalse(filter.withoutBlockedTag("ai-generated").shouldHide(0, 0, listOf("ai-generated")))

        // History & Bookmarks keep blocked-tag items (hide check without tags = false) and mask them.
        assertFalse(filter.shouldHide(0, 0))
        assertFalse(filter.shouldBlur(0, 0, listOf("ai-generated"), maskBlockedTags = false))
        assertTrue(filter.shouldBlur(0, 0, listOf("ai-generated"), maskBlockedTags = true))
        assertEquals(
            listOf(ContentBadgeKind.BLOCKED),
            filter.activeBadges(0, 0, listOf("ai-generated"), maskBlockedTags = true),
        )
        assertEquals(
            listOf(ContentBadgeKind.BLOCKED, ContentBadgeKind.R18),
            filter.activeBadges(1, 0, listOf("ai-generated"), maskBlockedTags = true),
        )

        assertFalse(store.toggleBlockedTag("R-18"))
        assertEquals(listOf("AI-generated"), SettingsStore(kv).current.blockedTags)
    }

    @Test
    fun `notification power preferences and cooldown timestamps persist`() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)
        assertEquals(SettingsStore.DEFAULT_NOTIF_POLL_INTERVAL_MINUTES, store.current.notifPollIntervalMinutes)
        assertFalse(store.current.notifWifiOnly)
        assertFalse(store.current.notifQuietHours)

        store.setNotifPollIntervalMinutes(240)
        store.setNotifWifiOnly(true)
        store.setNotifQuietHours(true)
        store.setNotifPollIntervalMinutes(999) // invalid value coerces back to default 120
        val reloaded = SettingsStore(kv).current
        assertEquals(SettingsStore.DEFAULT_NOTIF_POLL_INTERVAL_MINUTES, reloaded.notifPollIntervalMinutes)
        assertTrue(reloaded.notifWifiOnly)
        assertTrue(reloaded.notifQuietHours)

        store.setNotifPollIntervalMinutes(60)
        assertEquals(60, SettingsStore(kv).current.notifPollIntervalMinutes)

        store.markPixivisionPolled(1111L)
        store.markLocalSeriesPolled(2222L)
        store.markForegroundFollowFeedActive(3333L)
        val reloadedTimestamps = SettingsStore(kv)
        assertEquals(1111L, reloadedTimestamps.lastPixivisionPollAt())
        assertEquals(2222L, reloadedTimestamps.lastLocalSeriesPollAt())
        assertEquals(3333L, reloadedTimestamps.lastForegroundFollowFeedAt())

        reloadedTimestamps.clearNotificationBaselines()
        assertEquals(0L, reloadedTimestamps.lastPixivisionPollAt())
        assertEquals(0L, reloadedTimestamps.lastLocalSeriesPollAt())
        assertEquals(0L, reloadedTimestamps.lastForegroundFollowFeedAt())
    }

    @Test
    fun `reader paged and script modes persist across store reloads`() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)
        assertFalse(store.current.reader.paged)
        assertEquals(ChineseScriptMode.ORIGINAL, store.current.reader.scriptMode)

        store.setReaderPaged(true)
        store.setReaderScriptMode(ChineseScriptMode.TRADITIONAL)
        store.setReaderFontFamily(ReaderFontFamily.SERIF)
        store.setReaderParagraphSpacing(22)
        store.setReaderHorizontalMargin(32)
        store.setReaderVerticalMargin(28)
        store.setReaderVolumeKeyPaging(true)
        store.setReaderShowRuby(false)
        val reloaded = SettingsStore(kv).current.reader
        assertTrue(reloaded.paged)
        assertEquals(ChineseScriptMode.TRADITIONAL, reloaded.scriptMode)
        assertEquals(ReaderFontFamily.SERIF, reloaded.fontFamily)
        assertEquals(22, reloaded.paragraphSpacing)
        assertEquals(32, reloaded.horizontalMargin)
        assertEquals(28, reloaded.verticalMargin)
        assertTrue(reloaded.volumeKeyPaging)
        assertFalse(reloaded.showRuby)

        val favorites = FavoriteStore(kv)
        assertFalse(favorites.isSeriesFollowed("700"))
        favorites.setSeriesFollowed("700", true)
        assertTrue(FavoriteStore(kv).isSeriesFollowed("700"))
        favorites.setSeriesFollowed("700", false)
        assertFalse(FavoriteStore(kv).isSeriesFollowed("700"))
    }

    @Test
    fun `system language falls back to traditional for hong kong`() {        assertEquals(
            AppLanguage.TRADITIONAL_CHINESE_HK,
            SettingsStore.systemDefaultLanguage(Locale.forLanguageTag("zh-HK")),
        )
        assertEquals(
            AppLanguage.SIMPLIFIED_CHINESE,
            SettingsStore.systemDefaultLanguage(Locale.forLanguageTag("zh-CN")),
        )
        assertEquals(
            AppLanguage.JAPANESE,
            SettingsStore.systemDefaultLanguage(Locale.forLanguageTag("ja-JP")),
        )
        assertEquals(
            AppLanguage.ARABIC,
            SettingsStore.systemDefaultLanguage(Locale.forLanguageTag("ar-SA")),
        )
        val arKv = InMemoryKeyValueStore()
        SettingsStore(arKv).setLanguage(AppLanguage.ARABIC)
        assertEquals(AppLanguage.ARABIC, SettingsStore(arKv).current.language)
        assertEquals(
            moe.huiguang.pixiv.data.media.DownloadFolderRule.BY_ARTIST_WORK,
            SettingsStore(InMemoryKeyValueStore()).current.downloadFolderRule,
        )
    }

    @Test
    fun `series notif, privacy defaults, and menu selections persist across reloads`() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)
        assertTrue(store.current.notifSeriesUpdates)
        assertFalse(store.current.defaultPrivateFollow)
        assertFalse(store.current.defaultPrivateBookmark)
        assertFalse(store.current.bookmarksWaterfall)
        assertEquals(7, store.current.bookmarksCategoryMask)

        store.setNotifSeriesUpdates(false)
        store.setDefaultPrivateFollow(true)
        store.setDefaultPrivateBookmark(true)
        store.setBookmarksWaterfall(true)
        store.setBookmarksCategoryMask(3)
        store.setBookmarksCategoryMask(0) // Invalid empty mask ignored.
        store.setHomeRecommendedFilter(5)
        store.setHomeRankingTab(4)
        store.setHomeFollowingFilter(2)
        store.setHomeBookmarksFilter(4)
        store.setHomeBookmarksFilter(0) // Invalid empty mask ignored.
        store.setHomeBookmarkPrivate(true)
        store.setSearchSortOrder(moe.huiguang.pixiv.data.model.SearchSortOrder.OLDEST)
        store.setSearchRatingFilter(moe.huiguang.pixiv.data.model.SearchRatingFilter.SAFE)
        store.setSearchHistoryFilter(2)
        store.setHistoryFilter(3)
        store.setDownloadHistoryFilter(1)

        val reloaded = SettingsStore(kv).current
        assertFalse(reloaded.notifSeriesUpdates)
        assertTrue(reloaded.defaultPrivateFollow)
        assertTrue(reloaded.defaultPrivateBookmark)
        assertTrue(reloaded.bookmarksWaterfall)
        assertEquals(3, reloaded.bookmarksCategoryMask)
        assertEquals(5, reloaded.homeRecommendedFilter)
        assertEquals(4, reloaded.homeRankingTab)
        assertEquals(2, reloaded.homeFollowingFilter)
        assertEquals(4, reloaded.homeBookmarksFilter)
        assertTrue(reloaded.homeBookmarkPrivate)
        assertEquals(moe.huiguang.pixiv.data.model.SearchSortOrder.OLDEST, reloaded.searchSortOrder)
        assertEquals(moe.huiguang.pixiv.data.model.SearchRatingFilter.SAFE, reloaded.searchRatingFilter)
        assertEquals(2, reloaded.searchHistoryFilter)
        assertEquals(3, reloaded.historyFilter)
        assertFalse(reloaded.historySortAscending)
        store.setHistorySortAscending(true)
        assertTrue(SettingsStore(kv).current.historySortAscending)
        assertEquals(0f, reloaded.mangaDimOverlay, 0.001f)
        store.setMangaDimOverlay(0.42f)
        assertEquals(0.42f, SettingsStore(kv).current.mangaDimOverlay, 0.001f)
        store.setMangaDimOverlay(1.5f)
        assertEquals(0.65f, SettingsStore(kv).current.mangaDimOverlay, 0.001f)
        assertEquals(1, reloaded.downloadHistoryFilter)

        store.collectUnseenIdsAndUpdate(SettingsStore.KEY_NOTIF_SEEN_SERIES_EPISODES, listOf("novel_700_889"))
        assertEquals(
            listOf("novel_700_890"),
            store.collectUnseenIdsAndUpdate(
                SettingsStore.KEY_NOTIF_SEEN_SERIES_EPISODES,
                listOf("novel_700_890", "novel_700_889"),
            ),
        )
        store.clearNotificationBaselines()
        assertTrue(
            store.collectUnseenIdsAndUpdate(SettingsStore.KEY_NOTIF_SEEN_SERIES_EPISODES, listOf("novel_700_890"))
                .isEmpty(),
        )
    }

    // -------------------------------------------------------------- reading

    @Test
    fun `auto save keeps an existing bookmark flag`() {
        val store = ReadingStore(InMemoryKeyValueStore())
        val first = mark("1", at = 100)
        assertTrue(store.toggleBookmark(first))

        store.saveAuto(first.copy(blockIndex = 7, updatedAt = 200))
        val saved = store.mark("1")
        assertNotNull(saved)
        assertEquals(7, saved!!.blockIndex)
        assertTrue(saved.bookmarked)
    }

    @Test
    fun `bookmark toggles on and off`() {
        val store = ReadingStore(InMemoryKeyValueStore())
        val entry = mark("1", at = 100)
        assertTrue(store.toggleBookmark(entry))
        assertFalse(store.toggleBookmark(entry))
    }

    @Test
    fun `reading marks survive a new instance and can be removed`() {
        val kv = InMemoryKeyValueStore()
        ReadingStore(kv).saveAuto(mark("1", at = 100))

        val reloaded = ReadingStore(kv)
        assertEquals(100L, reloaded.mark("1")?.updatedAt)
        reloaded.remove("1")
        assertNull(reloaded.mark("1"))
        assertNull(ReadingStore(kv).mark("1"))
    }

    @Test
    fun `reading marks keep only the newest sixty`() {
        val store = ReadingStore(InMemoryKeyValueStore())
        repeat(65) { store.saveAuto(mark(it.toString(), at = it.toLong())) }
        val marks = store.marks.value
        assertEquals(60, marks.size)
        assertNull(marks["0"])
        assertNotNull(marks["64"])
    }

    @Test
    fun `inBlockFraction persists across reload and informs ReadingMark fraction`() {
        val kv = InMemoryKeyValueStore()
        val store = ReadingStore(kv)
        store.saveAuto(
            ReadingMark(
                novelId = "42",
                title = "Novel",
                blockIndex = 2,
                inBlockFraction = 0.5f,
                totalBlocks = 11,
                updatedAt = 500L,
                bookmarked = false,
            ),
        )
        val reloaded = ReadingStore(kv).mark("42")
        assertNotNull(reloaded)
        assertEquals(2, reloaded!!.blockIndex)
        assertEquals(0.5f, reloaded.inBlockFraction, 0.001f)
        assertEquals(0.25f, reloaded.fraction, 0.001f)
    }

    @Test
    fun `legacy reading mark json without sub defaults inBlockFraction to zero`() {
        val kv = InMemoryKeyValueStore()
        kv.putString(
            ReadingStore.KEY_MARKS,
            """[{"id":"7","title":"Legacy","block":3,"total":10,"at":99,"bookmarked":true}]""",
        )
        val reloaded = ReadingStore(kv).mark("7")
        assertNotNull(reloaded)
        assertEquals(3, reloaded!!.blockIndex)
        assertEquals(0f, reloaded.inBlockFraction, 0.0001f)
        assertTrue(reloaded.bookmarked)
    }

    @Test
    fun `pinBookmark moves bookmark and unpinBookmark clears flag while keeping progress`() {
        val kv = InMemoryKeyValueStore()
        val store = ReadingStore(kv)
        store.pinBookmark(mark("9", at = 100).copy(blockIndex = 2))
        assertTrue(store.mark("9")?.bookmarked == true)
        assertEquals(2, store.mark("9")?.blockIndex)

        store.pinBookmark(mark("9", at = 200).copy(blockIndex = 6))
        assertTrue(store.mark("9")?.bookmarked == true)
        assertEquals(6, store.mark("9")?.blockIndex)

        store.unpinBookmark("9")
        val after = ReadingStore(kv).mark("9")
        assertNotNull(after)
        assertFalse(after!!.bookmarked)
        assertEquals(6, after.blockIndex)
    }

    @Test
    fun `addBookmark stores multiple bookmarks with chapter and excerpt and migrates legacy pin`() {
        val kv = InMemoryKeyValueStore()
        val legacyStore = ReadingStore(kv)
        legacyStore.pinBookmark(mark("42", at = 100, block = 4, total = 20))

        // Reload without explicit bookmarks key -> legacy pin is migrated.
        val migratedStore = ReadingStore(kv)
        val migrated = migratedStore.bookmarksFor("42")
        assertEquals(1, migrated.size)
        assertEquals(4, migrated[0].blockIndex)

        migratedStore.addBookmark(
            ReaderBookmark(
                id = "bm-1",
                novelId = "42",
                novelTitle = "小説 42",
                blockIndex = 12,
                inBlockFraction = 0.5f,
                totalBlocks = 20,
                chapterTitle = "第二章",
                excerpt = "中心段落摘录内容",
                createdAt = 500L,
            ),
        )
        val reloaded = ReadingStore(kv)
        val list = reloaded.bookmarksFor("42")
        assertEquals(2, list.size)
        assertEquals(12, list[1].blockIndex)
        assertEquals("第二章", list[1].chapterTitle)
        assertEquals("中心段落摘录内容", list[1].excerpt)

        reloaded.removeBookmark("42", "bm-1")
        assertEquals(1, ReadingStore(kv).bookmarksFor("42").size)
    }

    @Test
    fun `split translation engines preserve legacy choices then persist and sync independently`() {
        val kv = InMemoryKeyValueStore()
        kv.putString("translation_title_engine", "off")
        kv.putString("translation_caption_engine", "custom_llm")
        val settings = SettingsStore(kv)
        assertEquals(TranslationProvider.OFF, settings.current.translationTagEngine)
        assertEquals(TranslationProvider.CUSTOM_LLM, settings.current.translationPixpediaEngine)
        settings.setTranslationEngine(TranslationScope.TITLE, TranslationProvider.GOOGLE)
        settings.setTranslationEngine(TranslationScope.CAPTION, TranslationProvider.GOOGLE)
        settings.setTranslationEngine(TranslationScope.AUTHOR, TranslationProvider.OFF)
        val reloaded = SettingsStore(kv)
        val restored = SettingsStore(InMemoryKeyValueStore())
        restored.applySyncSettingsJson(reloaded.exportSyncSettingsJson())
        val config = restored.current.translationConfig.copy(provider = TranslationProvider.GOOGLE)
        assertEquals(TranslationProvider.OFF, config.resolveProvider(TranslationScope.TAG))
        assertEquals(TranslationProvider.OFF, config.resolveProvider(TranslationScope.AUTHOR))
        assertEquals(TranslationProvider.GOOGLE, config.resolveProvider(TranslationScope.CAPTION))
        assertEquals(TranslationProvider.CUSTOM_LLM, config.pixpediaEngine)
        assertEquals(TranslationProvider.OFF, config.resolveProvider(TranslationScope.PIXPEDIA))
        assertEquals(
            TranslationProvider.GOOGLE,
            config.copy(fallbackProvider = TranslationProvider.GOOGLE).resolveProvider(TranslationScope.PIXPEDIA),
        )
        assertTrue(TranslationScope.entries.all { !config.copy(provider = TranslationProvider.OFF).forScope(it).isEnabled })
    }

    @Test
    fun `translation scope engines and novel title toggle persist across reloads`() {
        val kv = InMemoryKeyValueStore()
        val settings = SettingsStore(kv)
        // Defaults: novel uses CUSTOM_LLM, title/caption/comment use GOOGLE, novel title toggle off
        assertEquals(moe.huiguang.pixiv.data.net.TranslationProvider.CUSTOM_LLM, settings.current.translationNovelEngine)
        assertEquals(moe.huiguang.pixiv.data.net.TranslationProvider.GOOGLE, settings.current.translationTitleEngine)
        assertEquals(moe.huiguang.pixiv.data.net.TranslationProvider.GOOGLE, settings.current.translationCaptionEngine)
        assertEquals(moe.huiguang.pixiv.data.net.TranslationProvider.GOOGLE, settings.current.translationCommentEngine)
        assertFalse(settings.current.translateNovelTitle)

        settings.setTranslationEngine(
            moe.huiguang.pixiv.data.net.TranslationScope.NOVEL_BODY,
            moe.huiguang.pixiv.data.net.TranslationProvider.GOOGLE,
        )
        settings.setTranslationEngine(
            moe.huiguang.pixiv.data.net.TranslationScope.CAPTION,
            moe.huiguang.pixiv.data.net.TranslationProvider.CUSTOM_LLM,
        )
        settings.setTranslationEngine(
            moe.huiguang.pixiv.data.net.TranslationScope.COMMENT,
            moe.huiguang.pixiv.data.net.TranslationProvider.OFF,
        )
        settings.setTranslationEngine(
            moe.huiguang.pixiv.data.net.TranslationScope.TITLE,
            moe.huiguang.pixiv.data.net.TranslationProvider.CUSTOM_LLM,
        )
        settings.setTranslateNovelTitle(true)

        val reloaded = SettingsStore(kv).current
        assertEquals(moe.huiguang.pixiv.data.net.TranslationProvider.GOOGLE, reloaded.translationNovelEngine)
        assertEquals(moe.huiguang.pixiv.data.net.TranslationProvider.CUSTOM_LLM, reloaded.translationCaptionEngine)
        assertEquals(moe.huiguang.pixiv.data.net.TranslationProvider.OFF, reloaded.translationCommentEngine)
        assertEquals(moe.huiguang.pixiv.data.net.TranslationProvider.CUSTOM_LLM, reloaded.translationTitleEngine)
        assertTrue(reloaded.translateNovelTitle)
    }

    @Test
    fun `download history fingerprints persist and export manifest without content URIs`() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)
        val fp = moe.huiguang.pixiv.data.media.VerifiedFileFingerprint(
            uri = "content://media/external/downloads/99",
            sha256 = "ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789",
            byteSize = 4096L,
            mimeType = "text/plain",
            lastModifiedSec = 1750000000L,
        )
        store.recordDownloadHistory(
            moe.huiguang.pixiv.data.media.DownloadHistoryRecord(
                id = "dl_1",
                workId = "555",
                kind = HistoryEntry.KIND_NOVEL,
                title = "Novel 555",
                userName = "Author",
                completedCount = 1,
                totalCount = 1,
                status = moe.huiguang.pixiv.data.media.DownloadHistoryRecord.STATUS_COMPLETED,
                savedUris = listOf(fp.uri),
                createdAt = 1000L,
                fileFingerprints = listOf(fp),
                integrityState = moe.huiguang.pixiv.data.media.DownloadHistoryRecord.INTEGRITY_VERIFIED,
            ),
        )
        val reloaded = SettingsStore(kv)
        val rec = reloaded.current.downloadHistory.single()
        assertEquals(moe.huiguang.pixiv.data.media.DownloadHistoryRecord.INTEGRITY_VERIFIED, rec.integrityState)
        assertEquals(fp.sha256.lowercase(), rec.fileFingerprints.single().sha256)
        assertEquals(4096L, rec.fileFingerprints.single().byteSize)

        val manifestJson = reloaded.exportDownloadManifestJson()
        val raw = manifestJson.toString()
        assertFalse(raw.contains("content://"))
        assertTrue(raw.contains(fp.sha256.lowercase()))

        val fresh = SettingsStore(InMemoryKeyValueStore())
        fresh.applySyncDownloadManifestJson(manifestJson, merge = false)
        assertEquals("555", fresh.trustedDownloadManifest().single().workId)
        assertEquals(fp.sha256.lowercase(), fresh.trustedDownloadManifest().single().sha256)
    }

    @Test
    fun `downloadScanTreeUri persists locally and is excluded from WebDAV settings export`() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)
        val treeUri = "content://com.android.externalstorage.documents/tree/primary%3ADownload%2FHikari"
        store.setDownloadScanTreeUri(treeUri)
        assertEquals(treeUri, SettingsStore(kv).current.downloadScanTreeUri)
        val exported = store.exportSyncSettingsJson().toString()
        assertFalse(exported.contains("downloadScanTreeUri"))
        assertFalse(exported.contains(treeUri))
        store.setDownloadScanTreeUri("")
        assertEquals("", SettingsStore(kv).current.downloadScanTreeUri)
    }

    @Test
    fun `stored account backgroundUrl persists survives partial updates and can be cleared`() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)
        store.saveOAuthSession("acc-1", "ref-1", 9_999_999_999_999L, "12345")
        val cover = "https://i.pximg.net/user-profile/img/2026/01/01/cover_12345.jpg"
        store.updateAccountProfile(
            userId = "12345",
            name = "Artist",
            avatarUrl = "https://i.pximg.net/avatar.png",
            backgroundUrl = cover,
        )
        assertEquals(cover, SettingsStore(kv).current.activeAccount?.backgroundUrl)

        // Partial update with backgroundUrl = null must keep the existing cover URL.
        store.updateAccountProfile(userId = "12345", name = "Artist Renamed")
        assertEquals("Artist Renamed", SettingsStore(kv).current.activeAccount?.name)
        assertEquals(cover, SettingsStore(kv).current.activeAccount?.backgroundUrl)

        // Explicit empty string clears the cover URL.
        store.updateAccountProfile(userId = "12345", backgroundUrl = "")
        assertEquals("", SettingsStore(kv).current.activeAccount?.backgroundUrl)
    }

    @Test
    fun `exportSyncSettingsJson blanks unsafe llm base url with credentials or query`() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)
        store.setTranslationLlmBaseUrl("https://user:pass@api.example.com/v1")
        assertEquals("", store.exportSyncSettingsJson().optString("translationLlmBaseUrl"))

        store.setTranslationLlmBaseUrl("https://api.example.com/v1?key=sk-secret")
        assertEquals("", store.exportSyncSettingsJson().optString("translationLlmBaseUrl"))

        store.setTranslationLlmBaseUrl("https://api.example.com/v1")
        assertEquals("https://api.example.com/v1", store.exportSyncSettingsJson().optString("translationLlmBaseUrl"))
    }

    @Test
    fun `homeRecommendSource persists across reloads and resets when web cookie cleared`() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)
        store.saveOAuthSession(
            userId = "42",
            accessToken = "acc",
            refreshToken = "ref",
            expiresAtMillis = Long.MAX_VALUE,
        )
        assertEquals(moe.huiguang.pixiv.data.store.HomeRecommendSource.APP, store.current.homeRecommendSource)
        store.saveSupplementalWebCookie("42", "PHPSESSID=42_secret")
        store.setHomeRecommendSource(moe.huiguang.pixiv.data.store.HomeRecommendSource.WEB)
        store.setShowR18InRecommend(true)

        val reloaded = SettingsStore(kv)
        assertEquals(moe.huiguang.pixiv.data.store.HomeRecommendSource.WEB, reloaded.current.homeRecommendSource)
        assertTrue(reloaded.current.showR18InRecommend)

        assertTrue(reloaded.clearSupplementalWebCookie("42"))
        assertEquals(moe.huiguang.pixiv.data.store.HomeRecommendSource.APP, reloaded.current.homeRecommendSource)
        assertFalse(reloaded.current.showR18InRecommend)
        assertEquals(moe.huiguang.pixiv.data.store.HomeRecommendSource.APP, SettingsStore(kv).current.homeRecommendSource)
    }
}

class UrlTest {

    @Test
    fun `crop segment and square suffix are removed`() {
        val cropped = "https://i.pximg.net/c/250x250_80_a2/img-master/img/2026/01/01/00/00/00/100_p0_square1200.jpg"
        assertEquals(
            "https://i.pximg.net/img-master/img/2026/01/01/00/00/00/100_p0_master1200.jpg",
            uncropThumb(cropped),
        )
    }

    @Test
    fun `already uncropped url is untouched`() {
        val clean = "https://i.pximg.net/img-master/img/2026/01/01/00/00/00/100_p0_master1200.jpg"
        assertEquals(clean, uncropThumb(clean))
    }

    @Test
    fun `discovery custom thumb crop segment is removed`() {
        val cropped = "https://i.pximg.net/c/360x360_70/custom-thumb/img/401_p0_custom1200.jpg"
        assertEquals(
            "https://i.pximg.net/custom-thumb/img/401_p0_custom1200.jpg",
            uncropThumb(cropped),
        )
    }

    @Test
    fun `file names are sanitised`() {
        assertEquals("a_b", ImageDownloader.safeName("a/b", "fallback"))
        assertEquals("fallback", ImageDownloader.safeName("   ", "fallback"))
        assertEquals(
            "pixiv_100_p0.jpg",
            ImageDownloader.fileNameFor("https://i.pximg.net/img/100_p0.jpg?x=1", "100", 0),
        )
    }

    @Test
    fun `legacySettingsLayout defaults to false and persists toggle`() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)
        assertFalse(store.current.legacySettingsLayout)

        store.setLegacySettingsLayout(true)
        assertTrue(SettingsStore(kv).current.legacySettingsLayout)

        store.setLegacySettingsLayout(false)
        assertFalse(SettingsStore(kv).current.legacySettingsLayout)
    }

    @Test
    fun `browseHistoryLimit persists, syncs, blocks writes in incognito, trims when lowered, and supports unlimited`() {
        val kv = InMemoryKeyValueStore()
        val store = SettingsStore(kv)
        assertEquals(
            moe.huiguang.pixiv.data.store.BrowseHistoryLimit.LIMIT_60,
            store.current.browseHistoryLimit,
        )

        fun historyItem(idx: Int) = HistoryEntry(
            pid = "p$idx",
            kind = HistoryEntry.KIND_ILLUST,
            title = "Work $idx",
            thumbUrl = "https://i.pximg.net/$idx.jpg",
            at = 1_700_000_000_000L + idx * 1000L,
        )

        // UNLIMITED retains >120 entries without truncation.
        store.setBrowseHistoryLimit(moe.huiguang.pixiv.data.store.BrowseHistoryLimit.UNLIMITED)
        repeat(150) { store.addHistory(historyItem(it)) }
        assertEquals(150, store.current.history.size)
        assertEquals("p149", store.current.history.first().pid)

        // Reload preserves limit and all 150 entries.
        val reloadedUnlimited = SettingsStore(kv)
        assertEquals(
            moe.huiguang.pixiv.data.store.BrowseHistoryLimit.UNLIMITED,
            reloadedUnlimited.current.browseHistoryLimit,
        )
        assertEquals(150, reloadedUnlimited.current.history.size)

        // Lowering limit to LIMIT_120 keeps all 150 saved entries (30 folded excess).
        reloadedUnlimited.setBrowseHistoryLimit(moe.huiguang.pixiv.data.store.BrowseHistoryLimit.LIMIT_120)
        assertEquals(150, reloadedUnlimited.current.history.size)
        assertEquals(30, reloadedUnlimited.current.excessHistoryCount)
        assertEquals("p149", reloadedUnlimited.current.history.first().pid)

        // Adding a new visit while over cap does not silently discard existing excess entries.
        reloadedUnlimited.addHistory(historyItem(200))
        assertEquals(150, reloadedUnlimited.current.history.size)
        assertEquals(30, reloadedUnlimited.current.excessHistoryCount)
        assertEquals("p200", reloadedUnlimited.current.history.first().pid)

        // Explicit trimHistoryToLimit() removes excess entries and persists.
        assertEquals(30, reloadedUnlimited.trimHistoryToLimit())
        assertEquals(120, reloadedUnlimited.current.history.size)
        assertEquals(0, reloadedUnlimited.current.excessHistoryCount)
        assertEquals(120, SettingsStore(kv).current.history.size)

        // Lowering to LIMIT_30 preserves 120 until explicitly trimmed.
        reloadedUnlimited.setBrowseHistoryLimit(moe.huiguang.pixiv.data.store.BrowseHistoryLimit.LIMIT_30)
        assertEquals(120, reloadedUnlimited.current.history.size)
        assertEquals(90, reloadedUnlimited.current.excessHistoryCount)
        assertEquals(90, reloadedUnlimited.trimHistoryToLimit())
        assertEquals(30, reloadedUnlimited.current.history.size)
        assertEquals(30, SettingsStore(kv).current.history.size)

        // INCOGNITO preserves existing entries and blocks new Pixiv + FANBOX writes.
        val beforeFanbox = historyItem(300)
        reloadedUnlimited.addFanboxHistory(beforeFanbox)
        assertEquals(1, reloadedUnlimited.current.fanboxHistory.size)
        reloadedUnlimited.setBrowseHistoryLimit(moe.huiguang.pixiv.data.store.BrowseHistoryLimit.INCOGNITO)
        assertEquals(30, reloadedUnlimited.current.history.size)
        assertEquals(1, reloadedUnlimited.current.fanboxHistory.size)
        reloadedUnlimited.addHistory(historyItem(999))
        reloadedUnlimited.addFanboxHistory(historyItem(998))
        assertEquals(30, reloadedUnlimited.current.history.size)
        assertEquals("p200", reloadedUnlimited.current.history.first().pid)
        assertEquals(1, reloadedUnlimited.current.fanboxHistory.size)
        assertEquals("p300", reloadedUnlimited.current.fanboxHistory.first().pid)

        // Settings sync JSON round-trip.
        val exported = reloadedUnlimited.exportSyncSettingsJson()
        assertEquals("incognito", exported.optString("browseHistoryLimit"))
        val target = SettingsStore(InMemoryKeyValueStore())
        target.applySyncSettingsJson(exported, merge = false)
        assertEquals(
            moe.huiguang.pixiv.data.store.BrowseHistoryLimit.INCOGNITO,
            target.current.browseHistoryLimit,
        )
    }
}
