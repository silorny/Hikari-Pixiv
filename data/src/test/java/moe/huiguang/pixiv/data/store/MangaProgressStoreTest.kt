package moe.huiguang.pixiv.data.store

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MangaProgressStoreTest {

    @Test
    fun saveAndReloadPersistsClampedPage() {
        val kv = InMemoryKeyValueStore()
        val store = MangaProgressStore(kv)
        store.save("12345", page = 7, totalPages = 20, updatedAt = 1000L)
        store.save("67890", page = 99, totalPages = 10, updatedAt = 2000L)

        val reloaded = MangaProgressStore(kv)
        assertEquals(MangaReadingMark("12345", 7, 20, 1000L), reloaded.mark("12345"))
        assertEquals(MangaReadingMark("67890", 9, 10, 2000L), reloaded.mark("67890"))
    }

    @Test
    fun updateOverwritesPreviousEntryAndRemoveDeletesIt() {
        val kv = InMemoryKeyValueStore()
        val store = MangaProgressStore(kv)
        store.save("111", page = 2, totalPages = 12, updatedAt = 100L)
        store.save("111", page = 8, totalPages = 12, updatedAt = 200L)
        assertEquals(8, store.mark("111")?.page)
        assertEquals(200L, store.mark("111")?.updatedAt)

        store.remove("111")
        assertNull(MangaProgressStore(kv).mark("111"))
    }

    @Test
    fun capsEntriesAtMaxLimitKeepingNewest() {
        val kv = InMemoryKeyValueStore()
        val store = MangaProgressStore(kv)
        for (i in 1..130) {
            store.save(workId = "w$i", page = i % 5, totalPages = 10, updatedAt = i.toLong())
        }
        val reloaded = MangaProgressStore(kv)
        assertEquals(MangaProgressStore.MAX_ENTRIES, reloaded.marks.value.size)
        assertNull(reloaded.mark("w1"))
        assertNull(reloaded.mark("w10"))
        assertEquals(11, reloaded.mark("w11")?.updatedAt?.toInt())
        assertEquals(130, reloaded.mark("w130")?.updatedAt?.toInt())
    }

    @Test
    fun ignoresSinglePageWorksAndMalformedJson() {
        val kv = InMemoryKeyValueStore(mapOf(MangaProgressStore.KEY_MANGA_MARKS to "{not-json"))
        val store = MangaProgressStore(kv)
        assertTrue(store.marks.value.isEmpty())

        store.save("solo", page = 0, totalPages = 1, updatedAt = 10L)
        assertNull(store.mark("solo"))
    }
}
