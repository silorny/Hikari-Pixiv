package moe.huiguang.pixiv.data

import kotlinx.coroutines.runBlocking
import moe.huiguang.pixiv.data.media.*
import moe.huiguang.pixiv.data.model.IllustDetail
import moe.huiguang.pixiv.data.model.IllustPage
import moe.huiguang.pixiv.data.model.NovelDetail
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.UUID

class DownloadQueueStoreTest {
    @get:Rule val temp = TemporaryFolder()
    private fun store(account: String = "one") = DownloadQueueStore(temp.root, account)
    private val url = "https://i.pximg.net/p0.jpg"
    private val request = DownloadWorkRequest("1", "illust", 1, "title", "user", typeLabel = "manga",
        items = (0..2).map { DownloadPageTarget.RemoteImage(it, url.replace("p0", "p$it")) },
        offlineIllust = IllustDetail("1", "title", "2", "user", "", "", url, 3, 1, 0, 20, 30, listOf("tag"), 0, 0, 0, ""),
        offlinePages = listOf(IllustPage("", url, 20, 30)))
    private fun task() = DownloadTaskSnapshot(UUID.randomUUID().toString(), request,
        DownloadTaskStatus.DOWNLOADING, createdAt = 105L)

    @Test fun recreatingStorePreservesOrderPauseAndOnlyVerifiedPages() {
        val first = task().copy(status = DownloadTaskStatus.PAUSED, pageFingerprints = listOf(0, 2).associateWith {
            VerifiedFileFingerprint("content://test/$it", "a".repeat(64), 13L, "image/jpeg")
        })
        val next = task()
        store().save(listOf(first, next))
        assertTrue(store("two").load().isEmpty())
        val loaded = store().load()
        assertEquals(listOf(first, next), loaded)
        val valid = loaded.first().verifiedPages { it.uri.endsWith("/2") }
        assertEquals(setOf(2), valid.completedIndices)
        assertEquals(listOf("content://test/2"), valid.savedUris)
        assertEquals(1f / 3, valid.progressFraction, 0.001f)
    }

    @Test fun corruptionIsIsolatedAndTerminalPayloadsAreRemoved() {
        val invalid = task()
        val next = task().copy(request = request.copy(kind = "novel", offlineIllust = null,
            offlinePages = emptyList(), items = listOf(DownloadPageTarget.TextFile(0, "title\nbody")),
            offlineNovel = NovelDetail("1", "title", "2", "user", "", "", "body", emptyMap(), emptyList(),
                0, false, 4, 1, 0, 0, 0, "")))
        store().save(listOf(invalid, next))
        temp.root.walk().first { it.name == invalid.id + ".task" }.writeText("{")
        assertEquals(listOf(next), store().load())
        store().save(emptyList())
        assertTrue(temp.root.walk().none { it.extension == "task" })
    }

    @Test fun removalOnlyPurgesSelectedAccount() {
        val task = task()
        store().save(listOf(task))
        store("two").save(listOf(task))
        DownloadQueueStore.pruneRemovedAccounts(temp.root, setOf("two"))
        assertTrue(store().load().isEmpty())
        assertEquals(listOf(task), store("two").load())
    }

    @Test fun mixedMangaResolvesLocalUrisAndSkipsOnlyIntactOriginals() = runBlocking {
        val pages = List(3) { IllustPage("", url.replace("p0", "p$it"), 1, 1) }
        val fps = listOf(0, 1).associateWith { VerifiedFileFingerprint("content://test/$it", "abc", 20L, "image/jpeg") }
        val record = OfflineIllustRecord(request.offlineIllust!!, pages, fps.mapValues { it.value.uri }, 0, fps)
        assertFalse(record.hasAllVerifiedPages)
        val resolved = record.resolvedPages()
        val mixed = task().copy(request = request.copy(offlinePages = resolved, allPages = true,
            items = resolved.mapIndexed { i, page -> DownloadPageTarget.RemoteImage(i, page.originalUrl) }))
        val prepared = mixed.prepareArtwork(record, { it.verifiedPages { fp -> fp.uri.endsWith("/0") } }) { error("cached") }
        assertEquals(setOf(0), prepared.completedIndices)
        assertEquals(request.items, prepared.request.items)
        assertEquals(pages, prepared.request.offlinePages)
        val forced = mixed.copy(request = mixed.request.copy(forceRedownload = true))
        assertTrue(forced.prepareArtwork(record, { it.verifiedPages { true } }) { error("cached") }.completedIndices.isEmpty())
    }

    @Test fun missingPageListRefetchesOnlyForWholeWorkAndGifRejectsCover() = runBlocking {
        val one = request.copy(items = request.items.take(1))
        val single = task().copy(request = one)
        assertEquals(1, single.prepareArtwork(null, { it }) { error("single page") }.totalCount)
        val whole = single.copy(request = one.copy(allPages = true))
        val repaired = whole.prepareArtwork(null, { it }) {
            List(3) { IllustPage("", url.replace("p0", "p$it"), 1, 1) }
        }
        assertEquals(request.items, repaired.request.items)
        val gif = single.copy(request = one.copy(illustType = 2), pageFingerprints = mapOf(0 to
            VerifiedFileFingerprint("content://test/0", "abc", 20L, "image/jpeg")))
        assertTrue(gif.prepareArtwork(null, { it.verifiedPages { true } }) { error("gif") }.completedIndices.isEmpty())
    }
}
