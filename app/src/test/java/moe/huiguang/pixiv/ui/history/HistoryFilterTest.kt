package moe.huiguang.pixiv.ui.history

import androidx.compose.ui.unit.dp
import moe.huiguang.pixiv.data.model.HistoryEntry
import moe.huiguang.pixiv.data.model.SearchMode
import moe.huiguang.pixiv.nav.Route
import moe.huiguang.pixiv.ui.search.singleTagVisit
import moe.huiguang.pixiv.ui.toRoute
import org.junit.Assert.assertEquals
import org.junit.Test

class HistoryFilterTest {
    @Test fun deletingTheLastOriginalWorkRevealsNewVisitsInsteadOfAnEmptyPage() {
        val session = HistorySession(listOf(sample))
        val newVisit = sample.copy(pid = "783", at = 100)
        session.sync(listOf(newVisit, sample))
        assertEquals(listOf(sample), session.entries)
        session.sync(listOf(newVisit))
        assertEquals(listOf(newVisit), session.entries)
    }

    @Test fun newEpisodesAppearOnRefreshWithoutMovingRevisitedWorks() {
        val novel = sample.copy(kind = HistoryEntry.KIND_NOVEL)
        val next = novel.copy(pid = "783", at = 100)
        val revisited = novel.copy(at = 99)
        val session = HistorySession(listOf(sample, novel))
        val latest = listOf(next, revisited, sample)
        session.sync(latest)
        assertEquals(listOf(sample, novel), session.entries)
        session.sync(latest, includeNew = true)
        assertEquals(listOf(next, sample, novel), sortHistoryEntries(session.entries, ascending = false))
        assertEquals(listOf(next, novel), session.entries.filter { matchesHistoryFilter(it, 4, "") })
        session.sync(listOf(next))
        assertEquals(listOf(next), session.entries)
        session.sync(emptyList())
        assertEquals(emptyList<HistoryEntry>(), session.entries)
    }

    private val sample = HistoryEntry("782", HistoryEntry.KIND_ILLUST, "Blue sky", "", 1,
        userName = "Sunny", tags = listOf("Cloud", "summer"))
    private val entries = listOf(
        sample.copy(illustType = 2),
        sample.copy(illustType = 1),
        sample.copy(kind = HistoryEntry.KIND_NOVEL, tags = emptyList()),
        sample.copy(kind = HistoryEntry.KIND_AUTHOR),
        sample.copy(kind = HistoryEntry.KIND_PIXIVISION),
    )
    private fun matching(mask: Int, term: String = "") =
        entries.indices.filter { matchesHistoryFilter(entries[it], mask, term) }

    @Test
    fun categoriesFormAUnionWithAnimationIncludedInIllustrations() {
        assertEquals(entries.indices.toList(), matching(0))
        assertEquals(listOf(0, 1), matching(1 or 2))
        assertEquals(listOf(2, 3, 4), matching(4 or 8 or 16))
    }

    @Test
    fun aSingleTermMatchesMetadataOrOneTagWithinTheSelectedCategories() {
        assertEquals(listOf(0), matching(1 or 4, " #cloud "))
        assertEquals(listOf(1), matching(2, "CLOUD"))
        assertEquals(listOf(2, 3), matching(4 or 8, "blue sky"))
        assertEquals(listOf(3), matching(8, "sunny"))
        assertEquals(listOf(4), matching(16, "782"))
        assertEquals(emptyList<Int>(), matching(0, "cloud summer"))
    }

    @Test
    fun onlySinglePositiveTagPagesAreRecordedAndReopenInTheirOriginalMode() {
        for (query in listOf("", "#", "cat dog", "cat cat", "cat -dog", "-dog", "~#cat", "cat OR dog")) {
            assertEquals(null, singleTagVisit(query, SearchMode.TAG))
        }
        for (mode in listOf(SearchMode.KEYWORD, SearchMode.ALL, SearchMode.TITLE)) {
            assertEquals(null, singleTagVisit("cat", mode))
        }
        for (mode in listOf(SearchMode.TAG, SearchMode.EXACT)) {
            val entry = requireNotNull(singleTagVisit(" #Cat ", mode))
            assertEquals(Route.SearchResults("Cat", mode.key), entry.toRoute())
            assertEquals(true, matchesHistoryFilter(entry, 32 or 4, "#cat"))
            assertEquals(false, matchesHistoryFilter(entry, 31, ""))
        }
    }

    @Test
    fun filterToolbarWidthScalesWithOptionCountAndClampsToAvailableSpace() {
        assertEquals(296.dp, computeHistoryFilterToolbarWidth(6, 320.dp))
        assertEquals(104.dp, computeHistoryFilterToolbarWidth(2, 320.dp))
        assertEquals(80.dp, computeHistoryFilterToolbarWidth(6, 80.dp))
    }
}
