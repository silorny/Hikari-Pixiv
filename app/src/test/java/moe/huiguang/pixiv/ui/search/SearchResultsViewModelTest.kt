package moe.huiguang.pixiv.ui.search

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import moe.huiguang.pixiv.data.model.BookmarkContinuation
import moe.huiguang.pixiv.data.model.BookmarkScanMode
import moe.huiguang.pixiv.data.model.SearchAiFilter
import moe.huiguang.pixiv.data.model.SearchCategory
import moe.huiguang.pixiv.data.model.SearchDateRange
import moe.huiguang.pixiv.data.model.SearchItem
import moe.huiguang.pixiv.data.model.SearchMode
import moe.huiguang.pixiv.data.model.SearchRatingFilter
import moe.huiguang.pixiv.data.model.SearchSortOrder
import moe.huiguang.pixiv.data.model.SearchStreamPage
import moe.huiguang.pixiv.data.model.TagMetadata
import moe.huiguang.pixiv.data.model.UserSearchItem
import moe.huiguang.pixiv.data.model.UserSearchResult
import moe.huiguang.pixiv.data.net.PixivException
import moe.huiguang.pixiv.data.store.ContentFilter
import moe.huiguang.pixiv.data.store.ContentFilterPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchResultsViewModelTest {

    private inner class FakeSearchDataSource : SearchDataSource {
        val streamCalls = mutableListOf<Triple<SearchStreamSlot, Int, SearchSortOrder>>()
        val userCalls = mutableListOf<Int>()
        var metadataCalls = 0
        var lastContinuation: BookmarkContinuation? = null
        var lastScanMode: BookmarkScanMode? = null
        val observedScanModes = mutableListOf<BookmarkScanMode>()

        var streamHandler: suspend (
            word: String,
            mode: SearchMode,
            slot: SearchStreamSlot,
            page: Int,
            order: SearchSortOrder,
            rating: SearchRatingFilter,
            dateRange: SearchDateRange,
            aiFilter: SearchAiFilter,
            minBookmarks: Int,
        ) -> SearchStreamPage = { word, _, slot, page, _, _, _, _, _ ->
            val category = when (slot) {
                SearchStreamSlot.NOVEL -> SearchCategory.NOVEL
                SearchStreamSlot.MANGA -> SearchCategory.MANGA
                SearchStreamSlot.ILLUST -> SearchCategory.ILLUST
            }
            SearchStreamPage(
                items = listOf(sampleWork("$word-${slot.name}-$page", category)),
                hasMore = page < 2,
                nextPage = page + 1,
            )
        }

        var userHandler: suspend (String, Int) -> UserSearchResult = { _, page ->
            UserSearchResult(
                users = listOf(UserSearchItem(userId = "u$page", userName = "User $page", avatarUrl = "")),
                requiresLogin = false,
            )
        }

        var userByIdHandler: suspend (String) -> UserSearchItem? = { null }

        var metadataHandler: suspend (String, SearchRatingFilter) -> TagMetadata? = { word, _ ->
            TagMetadata(tag = word, englishName = "scenery", illustTotal = 100, novelTotal = 20)
        }

        override suspend fun fetchStreamPage(
            word: String,
            mode: SearchMode,
            slot: SearchStreamSlot,
            page: Int,
            order: SearchSortOrder,
            rating: SearchRatingFilter,
            dateRange: SearchDateRange,
            aiFilter: SearchAiFilter,
            minBookmarks: Int,
            bookmarkContinuation: BookmarkContinuation?,
            bookmarkScanMode: BookmarkScanMode,
        ): SearchStreamPage {
            lastContinuation = bookmarkContinuation
            lastScanMode = bookmarkScanMode
            observedScanModes += bookmarkScanMode
            streamCalls += Triple(slot, page, order)
            return streamHandler(word, mode, slot, page, order, rating, dateRange, aiFilter, minBookmarks)
        }

        override suspend fun fetchTagMetadata(
            word: String,
            rating: SearchRatingFilter,
        ): TagMetadata? {
            metadataCalls++
            return metadataHandler(word, rating)
        }

        override suspend fun fetchUsers(nick: String, page: Int): UserSearchResult {
            userCalls += page
            return userHandler(nick, page)
        }

        override suspend fun fetchUserById(id: String): UserSearchItem? = userByIdHandler(id)
    }

    @Test
    fun `numeric user search prepends direct UID match even when search requires login`() = runBlocking {
        val ds = FakeSearchDataSource().apply {
            userHandler = { _, _ -> UserSearchResult(emptyList(), requiresLogin = true) }
            userByIdHandler = { id -> UserSearchItem(userId = id, userName = "DirectArtist", avatarUrl = "") }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val vm = SearchResultsViewModel(
                initialQuery = "3215185",
                initialMode = SearchMode.KEYWORD,
                dataSource = ds,
                cache = SearchResultsCache(),
                initialSortOrder = SearchSortOrder.NEWEST,
                initialRatingFilter = SearchRatingFilter.ALL,
                initialDateRange = SearchDateRange.ALL,
                initialWorkFilter = ContentFilter(),
                coroutineScopeOverride = scope,
            )
            vm.ensureTabLoaded(3)
            val usersState = vm.uiState.value.users
            assertFalse(usersState.requiresLogin)
            assertEquals(listOf("3215185"), usersState.users.map { it.userId })
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `keyword mode loads each of the four tabs lazily`() = runBlocking {
        val ds = FakeSearchDataSource()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val vm = SearchResultsViewModel(
                initialQuery = "miku",
                initialMode = SearchMode.KEYWORD,
                dataSource = ds,
                cache = SearchResultsCache(),
                initialSortOrder = SearchSortOrder.NEWEST,
                initialRatingFilter = SearchRatingFilter.ALL,
                initialDateRange = SearchDateRange.ALL,
                initialWorkFilter = ContentFilter(),
                coroutineScopeOverride = scope,
            )

            vm.ensureTabLoaded(0)
            assertEquals(listOf(Triple(SearchStreamSlot.ILLUST, 1, SearchSortOrder.NEWEST)), ds.streamCalls)
            assertTrue(ds.userCalls.isEmpty())

            vm.ensureTabLoaded(1)
            assertEquals(SearchStreamSlot.MANGA, ds.streamCalls[1].first)

            vm.ensureTabLoaded(2)
            assertEquals(SearchStreamSlot.NOVEL, ds.streamCalls[2].first)

            vm.ensureTabLoaded(3)
            assertEquals(listOf(1), ds.userCalls)
            assertEquals(listOf("u1"), vm.uiState.value.users.users.map { it.userId })
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `bounded auto-fill continues across filtered pages while hasMore is true`() = runBlocking {
        val ds = FakeSearchDataSource().apply {
            streamHandler = { _, _, _, page, _, _, _, _, _ ->
                when (page) {
                    1, 2 -> SearchStreamPage(
                        items = listOf(sampleWork("r18-$page", SearchCategory.ILLUST, xRestrict = 1)),
                        hasMore = true,
                        nextPage = page + 1,
                    )
                    else -> SearchStreamPage(
                        items = List(4) { idx -> sampleWork("safe-$idx", SearchCategory.ILLUST, xRestrict = 0) },
                        hasMore = false,
                        nextPage = page + 1,
                    )
                }
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val vm = SearchResultsViewModel(
                initialQuery = "風景",
                initialMode = SearchMode.TAG,
                dataSource = ds,
                cache = SearchResultsCache(),
                initialSortOrder = SearchSortOrder.NEWEST,
                initialRatingFilter = SearchRatingFilter.ALL,
                initialDateRange = SearchDateRange.ALL,
                initialWorkFilter = ContentFilter(r18 = ContentFilterPolicy.FILTER),
                coroutineScopeOverride = scope,
                autoFillPaceMs = 0L,
            )

            vm.ensureTabLoaded(0)
            val stream = vm.uiState.value.streams.getValue(SearchStreamSlot.ILLUST)
            assertEquals(listOf(1, 2, 3), ds.streamCalls.map { it.second })
            assertEquals(6, stream.items.size)
            assertTrue(stream.endReached)
            assertFalse(stream.loading)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `filter update cancels in-flight work request and preserves loaded authors`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        var cancelledOldJob = false
        val ds = FakeSearchDataSource().apply {
            streamHandler = { _, _, _, page, order, _, _, _, _ ->
                if (order == SearchSortOrder.NEWEST) {
                    try {
                        gate.await()
                    } catch (e: Throwable) {
                        cancelledOldJob = true
                        throw e
                    }
                }
                SearchStreamPage(
                    items = listOf(sampleWork("${order.name}-$page", SearchCategory.ILLUST)),
                    hasMore = false,
                    nextPage = page + 1,
                )
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val vm = SearchResultsViewModel(
                initialQuery = "miku",
                initialMode = SearchMode.KEYWORD,
                dataSource = ds,
                cache = SearchResultsCache(),
                initialSortOrder = SearchSortOrder.NEWEST,
                initialRatingFilter = SearchRatingFilter.ALL,
                initialDateRange = SearchDateRange.ALL,
                initialWorkFilter = ContentFilter(),
                coroutineScopeOverride = scope,
            )

            vm.ensureTabLoaded(3)
            assertEquals(listOf("u1"), vm.uiState.value.users.users.map { it.userId })

            vm.ensureTabLoaded(0)
            assertTrue(vm.uiState.value.streams.getValue(SearchStreamSlot.ILLUST).loading)

            vm.updateFilters(
                sortOrder = SearchSortOrder.OLDEST,
                dateRange = SearchDateRange.LAST_WEEK,
                activeTab = 0,
            )
            assertTrue(cancelledOldJob)
            val updated = vm.uiState.value
            assertEquals(SearchSortOrder.OLDEST, updated.sortOrder)
            assertEquals(SearchDateRange.LAST_WEEK, updated.dateRange)
            assertEquals(listOf("OLDEST-1"), updated.streams.getValue(SearchStreamSlot.ILLUST).items.map { it.id })
            assertEquals(listOf("u1"), updated.users.users.map { it.userId })
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `switchQuery updates query in place and cancels prior in-flight calls`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        var cancelledFirst = false
        val ds = FakeSearchDataSource().apply {
            streamHandler = { word, _, slot, page, _, _, _, _, _ ->
                if (word == "typo") {
                    try {
                        gate.await()
                    } catch (e: Throwable) {
                        cancelledFirst = true
                        throw e
                    }
                }
                SearchStreamPage(
                    items = listOf(sampleWork("$word-${slot.name}-$page", SearchCategory.ILLUST)),
                    hasMore = false,
                    nextPage = page + 1,
                )
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val vm = SearchResultsViewModel(
                initialQuery = "typo",
                initialMode = SearchMode.KEYWORD,
                dataSource = ds,
                cache = SearchResultsCache(),
                initialSortOrder = SearchSortOrder.NEWEST,
                initialRatingFilter = SearchRatingFilter.ALL,
                initialDateRange = SearchDateRange.ALL,
                initialWorkFilter = ContentFilter(),
                coroutineScopeOverride = scope,
            )
            vm.ensureTabLoaded(0)
            assertTrue(vm.uiState.value.streams.getValue(SearchStreamSlot.ILLUST).loading)

            vm.switchQuery("東方", SearchMode.TAG, activeTab = 0)
            assertTrue(cancelledFirst)
            assertEquals("東方", vm.uiState.value.query)
            assertEquals(SearchMode.TAG, vm.uiState.value.mode)
            assertEquals(
                listOf("東方-ILLUST-1"),
                vm.uiState.value.streams.getValue(SearchStreamSlot.ILLUST).items.map { it.id },
            )
            assertNotNull(vm.uiState.value.tagMetadata)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `cache restores tag streams, metadata, and authors on ViewModel recreation`() = runBlocking {
        val ds = FakeSearchDataSource()
        val cache = SearchResultsCache()
        val scope1 = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val firstVm = SearchResultsViewModel(
                initialQuery = "風景",
                initialMode = SearchMode.TAG,
                dataSource = ds,
                cache = cache,
                initialSortOrder = SearchSortOrder.NEWEST,
                initialRatingFilter = SearchRatingFilter.ALL,
                initialDateRange = SearchDateRange.ALL,
                initialWorkFilter = ContentFilter(),
                coroutineScopeOverride = scope1,
            )
            firstVm.ensureTabLoaded(0)
            firstVm.ensureTabLoaded(3)
            assertNotNull(firstVm.uiState.value.tagMetadata)
        } finally {
            scope1.cancel()
        }

        val streamCallsAfterFirst = ds.streamCalls.size
        val userCallsAfterFirst = ds.userCalls.size
        val metaCallsAfterFirst = ds.metadataCalls

        val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val secondVm = SearchResultsViewModel(
                initialQuery = "風景",
                initialMode = SearchMode.TAG,
                dataSource = ds,
                cache = cache,
                initialSortOrder = SearchSortOrder.NEWEST,
                initialRatingFilter = SearchRatingFilter.ALL,
                initialDateRange = SearchDateRange.ALL,
                initialWorkFilter = ContentFilter(),
                coroutineScopeOverride = scope2,
            )
            secondVm.ensureTabLoaded(0)
            secondVm.ensureTabLoaded(3)
            assertEquals(streamCallsAfterFirst, ds.streamCalls.size)
            assertEquals(userCallsAfterFirst, ds.userCalls.size)
            assertEquals(metaCallsAfterFirst, ds.metadataCalls)
            assertEquals(listOf("風景-ILLUST-1"), secondVm.uiState.value.streams.getValue(SearchStreamSlot.ILLUST).items.map { it.id })
            assertEquals(listOf("u1"), secondVm.uiState.value.users.users.map { it.userId })
            assertEquals("scenery", secondVm.uiState.value.tagMetadata?.englishName)
        } finally {
            scope2.cancel()
        }
    }

    @Test
    fun `compound multi-tag query skips single-tag metadata fetch while loading tag streams`() = runBlocking {
        val ds = FakeSearchDataSource()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val vm = SearchResultsViewModel(
                initialQuery = "東方Project 博麗霊夢 -AI",
                initialMode = SearchMode.TAG,
                dataSource = ds,
                cache = SearchResultsCache(),
                initialSortOrder = SearchSortOrder.NEWEST,
                initialRatingFilter = SearchRatingFilter.ALL,
                initialDateRange = SearchDateRange.ALL,
                initialWorkFilter = ContentFilter(),
                coroutineScopeOverride = scope,
            )

            vm.ensureTabLoaded(0)
            assertEquals(0, ds.metadataCalls)
            assertFalse(vm.uiState.value.metadataLoading)
            assertEquals(null, vm.uiState.value.tagMetadata)
            assertEquals(1, ds.streamCalls.size)

            vm.switchQuery("風景", SearchMode.TAG, activeTab = 0)
            assertEquals(1, ds.metadataCalls)
            assertEquals("scenery", vm.uiState.value.tagMetadata?.englishName)

            vm.switchQuery("風景 青空", SearchMode.TAG, activeTab = 0)
            assertEquals(1, ds.metadataCalls)
            assertEquals(null, vm.uiState.value.tagMetadata)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `popular sort, aiFilter, and minBookmarks use isolated cache keys and forward filters`() = runBlocking {
        val observed = mutableListOf<Triple<SearchSortOrder, SearchAiFilter, Int>>()
        val ds = FakeSearchDataSource().apply {
            streamHandler = { word, _, slot, page, order, _, _, aiFilter, minBookmarks ->
                observed += Triple(order, aiFilter, minBookmarks)
                SearchStreamPage(
                    items = listOf(sampleWork("$word-${order.name}-${aiFilter.name}-$minBookmarks-$page", SearchCategory.ILLUST)),
                    hasMore = false,
                    nextPage = page + 1,
                )
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val vm = SearchResultsViewModel(
                initialQuery = "風景",
                initialMode = SearchMode.TAG,
                dataSource = ds,
                cache = SearchResultsCache(),
                initialSortOrder = SearchSortOrder.NEWEST,
                initialRatingFilter = SearchRatingFilter.ALL,
                initialDateRange = SearchDateRange.ALL,
                initialWorkFilter = ContentFilter(),
                coroutineScopeOverride = scope,
            )
            vm.ensureTabLoaded(0)
            assertEquals(
                listOf("風景-NEWEST-ALL-0-1"),
                vm.uiState.value.streams.getValue(SearchStreamSlot.ILLUST).items.map { it.id },
            )

            vm.updateFilters(
                sortOrder = SearchSortOrder.POPULAR,
                aiFilter = SearchAiFilter.HIDE_AI,
                minBookmarks = 1000,
                activeTab = 0,
            )
            assertEquals(SearchSortOrder.POPULAR, vm.uiState.value.sortOrder)
            assertEquals(SearchAiFilter.HIDE_AI, vm.uiState.value.aiFilter)
            assertEquals(1000, vm.uiState.value.minBookmarks)
            assertEquals(
                listOf("風景-POPULAR-HIDE_AI-1000-1"),
                vm.uiState.value.streams.getValue(SearchStreamSlot.ILLUST).items.map { it.id },
            )
            assertEquals(
                listOf(
                    Triple(SearchSortOrder.NEWEST, SearchAiFilter.ALL, 0),
                    Triple(SearchSortOrder.POPULAR, SearchAiFilter.HIDE_AI, 1000),
                ),
                observed,
            )

            // Returning to original filter combination restores cached stream without refetch.
            vm.updateFilters(
                sortOrder = SearchSortOrder.NEWEST,
                aiFilter = SearchAiFilter.ALL,
                minBookmarks = 0,
                activeTab = 0,
            )
            assertEquals(2, observed.size)
            assertEquals(
                listOf("風景-NEWEST-ALL-0-1"),
                vm.uiState.value.streams.getValue(SearchStreamSlot.ILLUST).items.map { it.id },
            )
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `sparse filtered pages auto-fill beyond single batch until enough visible works arrive`() = runBlocking {
        val ds = FakeSearchDataSource().apply {
            streamHandler = { _, _, _, page, _, _, _, _, _ ->
                // Each upstream page had 30 raw items, but only 4 survived filtering -> auto-fill accumulates >= 12.
                val start = (page - 1) * 4
                SearchStreamPage(
                    items = List(4) { idx -> sampleWork("item-${start + idx}", SearchCategory.ILLUST) },
                    hasMore = page < 10,
                    nextPage = page + 1,
                    rawCount = 30,
                )
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val vm = SearchResultsViewModel(
                initialQuery = "風景",
                initialMode = SearchMode.TAG,
                dataSource = ds,
                cache = SearchResultsCache(),
                initialSortOrder = SearchSortOrder.NEWEST,
                initialRatingFilter = SearchRatingFilter.ALL,
                initialDateRange = SearchDateRange.ALL,
                initialWorkFilter = ContentFilter(),
                initialMinBookmarks = 1000,
                coroutineScopeOverride = scope,
                autoFillPaceMs = 0L,
            )
            vm.ensureTabLoaded(0)
            val stream = vm.uiState.value.streams.getValue(SearchStreamSlot.ILLUST)
            // Sequential auto-fill accumulates 12 visible items across pages 1..3 and stops cleanly.
            assertEquals(listOf(1, 2, 3), ds.streamCalls.map { it.second })
            assertEquals(12, stream.items.size)
            assertEquals((0..11).map { "item-$it" }, stream.items.map { it.id })
            assertEquals(4, stream.nextPage)
            assertFalse(stream.endReached)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `empty bookmark batch waits for manual continuation even after restoring the tab`() = runBlocking {
        val ds = FakeSearchDataSource().apply {
            streamHandler = { _, _, _, page, _, _, _, _, minimum ->
                assertEquals(10000, minimum)
                val match = sampleWork("high", SearchCategory.ILLUST).copy(bookmarkCount = 12000)
                SearchStreamPage(
                    items = if (page == 5) listOf(match) else emptyList(),
                    hasMore = page < 5,
                    nextPage = page + 1,
                    rawCount = 30,
                    bookmarkScanMode = BookmarkScanMode.MILESTONE_TAGS,
                )
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val cache = SearchResultsCache()
        fun createViewModel() = SearchResultsViewModel(
            initialQuery = "風景",
            initialMode = SearchMode.TAG,
            dataSource = ds,
            cache = cache,
            initialSortOrder = SearchSortOrder.NEWEST,
            initialRatingFilter = SearchRatingFilter.ALL,
            initialDateRange = SearchDateRange.ALL,
            initialWorkFilter = ContentFilter(),
            initialMinBookmarks = 10000,
            coroutineScopeOverride = scope,
            autoFillPaceMs = 0L,
        )
        try {
            val slot = SearchStreamSlot.ILLUST
            val vm = createViewModel()
            vm.ensureTabLoaded(0)
            val empty = vm.uiState.value.streams.getValue(slot)
            assertTrue(empty.items.isEmpty())
            assertFalse(empty.endReached)
            assertEquals(5, empty.nextPage)
            assertEquals(BookmarkScanMode.MILESTONE_TAGS, empty.bookmarkScanMode)
            val restored = createViewModel()
            restored.ensureTabLoaded(0)
            assertEquals((1..4).toList(), ds.streamCalls.map { it.second })
            assertEquals(empty, restored.uiState.value.streams.getValue(slot))
            assertEquals(SearchEmptyReason.FILTERED, restored.uiState.value.streams.getValue(slot).emptyReason(0))

            restored.loadNextStreamPage(slot)
            val result = restored.uiState.value.streams.getValue(slot)
            assertEquals(listOf("high"), result.items.map { it.id })
            assertTrue(result.endReached)
            assertEquals(BookmarkScanMode.MILESTONE_TAGS, ds.lastScanMode)
            restored.loadNextStreamPage(slot)
            assertEquals((1..5).toList(), ds.streamCalls.map { it.second })
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `empty web waves stop after bounded budget with a resumable cursor`() = runBlocking {
        val ds = FakeSearchDataSource().apply {
            streamHandler = { _, _, _, _, _, _, _, _, _ ->
                val next = sampleWork("next-${streamCalls.size}", SearchCategory.ILLUST)
                SearchStreamPage(emptyList(), true, 2, 3, BookmarkContinuation(listOf(next), false))
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val vm = SearchResultsViewModel(
                initialQuery = "sky", initialMode = SearchMode.TAG, dataSource = ds, cache = SearchResultsCache(),
                initialSortOrder = SearchSortOrder.NEWEST, initialRatingFilter = SearchRatingFilter.ALL,
                initialDateRange = SearchDateRange.ALL, initialWorkFilter = ContentFilter(),
                initialMinBookmarks = 250, coroutineScopeOverride = scope, autoFillPaceMs = 0L,
            )
            vm.ensureTabLoaded(0)
            val state = vm.uiState.value.streams.getValue(SearchStreamSlot.ILLUST)
            assertFalse(state.loading)
            assertFalse(state.endReached)
            assertEquals(3, ds.streamCalls.size)
            assertEquals("next-3", state.bookmarkContinuation?.candidates?.single()?.id)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `web bookmark checks show matches while the next wave is pending and resume after recreation`() = runBlocking {
        val tail = BookmarkContinuation(listOf(sampleWork("last", SearchCategory.MANGA)), hasMorePages = false)
        val first = sampleWork("first", SearchCategory.MANGA).copy(bookmarkCount = 1000)
        val pending = CompletableDeferred<Unit>()
        val ds = FakeSearchDataSource().apply {
            streamHandler = { _, _, _, page, _, _, _, _, _ ->
                if (page == 1) {
                    SearchStreamPage(listOf(first), hasMore = true, nextPage = 2, rawCount = 3, bookmarkContinuation = tail)
                } else {
                    if (streamCalls.size == 2) pending.await()
                    val checked = lastContinuation?.candidates.orEmpty().map { it.copy(bookmarkCount = 5000) }
                    SearchStreamPage(checked, hasMore = false, nextPage = 2)
                }
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val cache = SearchResultsCache()
        fun createViewModel() = SearchResultsViewModel(
            initialQuery = "風景", initialMode = SearchMode.TAG, dataSource = ds, cache = cache,
            initialSortOrder = SearchSortOrder.NEWEST, initialRatingFilter = SearchRatingFilter.ALL,
            initialDateRange = SearchDateRange.ALL, initialWorkFilter = ContentFilter(),
            initialMinBookmarks = 1000, coroutineScopeOverride = scope, autoFillPaceMs = 0L,
        )
        try {
            val original = createViewModel()
            original.ensureTabLoaded(1)
            val partial = original.uiState.value.streams.getValue(SearchStreamSlot.MANGA)
            assertTrue(partial.loading)
            assertEquals(listOf(first), partial.items)
            assertEquals(tail, partial.bookmarkContinuation)
            pending.cancel()
            val restored = createViewModel()
            restored.ensureTabLoaded(1)
            assertEquals(2, ds.streamCalls.size)
            restored.loadNextStreamPage(SearchStreamSlot.MANGA)
            val result = restored.uiState.value.streams.getValue(SearchStreamSlot.MANGA)
            assertEquals(listOf("first", "last"), result.items.map { it.id })
            assertTrue(result.endReached)
            assertEquals(null, result.bookmarkContinuation)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `network failure stays retryable and a successful retry clears the error`() {
        val ds = FakeSearchDataSource().apply {
            streamHandler = { _, _, _, page, _, _, _, _, _ ->
                if (streamCalls.size == 1) throw java.net.UnknownHostException()
                SearchStreamPage(listOf(sampleWork("1", SearchCategory.ILLUST)), false, page + 1)
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val vm = SearchResultsViewModel(
                initialQuery = "海", initialMode = SearchMode.TAG, dataSource = ds, cache = SearchResultsCache(),
                initialSortOrder = SearchSortOrder.NEWEST, initialRatingFilter = SearchRatingFilter.ALL,
                initialDateRange = SearchDateRange.ALL, initialWorkFilter = ContentFilter(), coroutineScopeOverride = scope,
            )
            val slot = SearchStreamSlot.ILLUST
            vm.ensureTabLoaded(0)
            val failed = vm.uiState.value.streams.getValue(slot)
            assertNotNull(failed.error)
            assertEquals(null, failed.emptyReason(0))
            vm.ensureTabLoaded(0)
            assertEquals(1, ds.streamCalls.size)
            vm.loadNextStreamPage(slot, resetError = true)
            val recovered = vm.uiState.value.streams.getValue(slot)
            assertEquals(listOf(1, 1), ds.streamCalls.map { it.second })
            assertEquals(null, recovered.error)
            assertEquals("1", recovered.items.single().id)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `exact exclusions skip all requests until repaired and retain filters and tab`() {
        val ds = FakeSearchDataSource()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val vm = SearchResultsViewModel(
                initialQuery = "-夜", initialMode = SearchMode.EXACT, dataSource = ds, cache = SearchResultsCache(),
                initialSortOrder = SearchSortOrder.NEWEST, initialRatingFilter = SearchRatingFilter.ALL,
                initialDateRange = SearchDateRange.ALL, initialWorkFilter = ContentFilter(), coroutineScopeOverride = scope,
            )
            vm.ensureTabLoaded(0)
            assertTrue(vm.uiState.value.exactWithExclusion)
            vm.switchQuery("海 -夜 ~#空", SearchMode.EXACT, 1)
            vm.updateFilters(minBookmarks = 500, activeTab = 1)
            for (tab in 0..3) {
                vm.ensureTabLoaded(tab)
                vm.refreshTab(tab)
            }
            vm.loadNextStreamPage(SearchStreamSlot.NOVEL, true)
            vm.loadNextUsers(true)
            assertTrue(ds.streamCalls.isEmpty())
            assertTrue(ds.userCalls.isEmpty())
            assertEquals(0, ds.metadataCalls)
            assertTrue(vm.uiState.value.streams.values.none { it.loading || it.hasLoadedPage })
            vm.switchQuery("海 -夜 ~#空", SearchMode.TAG, 1)
            assertFalse(vm.uiState.value.exactWithExclusion)
            assertEquals(500, vm.uiState.value.minBookmarks)
            assertEquals(SearchStreamSlot.MANGA, ds.streamCalls.first().first)
            vm.switchQuery("海 ~#空", SearchMode.EXACT, 2)
            assertEquals(SearchStreamSlot.NOVEL, ds.streamCalls.last().first)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `sequential bookmark scan preserves ascending page order and stops cleanly on hasMore false`() = runBlocking {
        val ds = FakeSearchDataSource().apply {
            streamHandler = { _, _, _, page, _, _, _, _, _ ->
                when (page) {
                    1 -> SearchStreamPage(listOf(sampleWork("p1", SearchCategory.ILLUST)), hasMore = true, nextPage = 2, rawCount = 30)
                    2 -> SearchStreamPage(listOf(sampleWork("p2", SearchCategory.ILLUST)), hasMore = false, nextPage = 3, rawCount = 30)
                    else -> SearchStreamPage(listOf(sampleWork("p$page", SearchCategory.ILLUST)), hasMore = true, nextPage = page + 1, rawCount = 30)
                }
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val vm = SearchResultsViewModel(
                initialQuery = "sky",
                initialMode = SearchMode.TAG,
                dataSource = ds,
                cache = SearchResultsCache(),
                initialSortOrder = SearchSortOrder.NEWEST,
                initialRatingFilter = SearchRatingFilter.ALL,
                initialDateRange = SearchDateRange.ALL,
                initialWorkFilter = ContentFilter(),
                initialMinBookmarks = 1000,
                coroutineScopeOverride = scope,
                autoFillPaceMs = 0L,
            )
            vm.ensureTabLoaded(0)
            val stream = vm.uiState.value.streams.getValue(SearchStreamSlot.ILLUST)
            assertEquals(listOf("p1", "p2"), stream.items.map { it.id })
            assertEquals(listOf(1, 2), ds.streamCalls.map { it.second })
            assertTrue(stream.endReached)
            assertEquals(3, stream.nextPage)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `http 429 stops auto-fill immediately and preserves partial accumulated matches`() = runBlocking {
        val ds = FakeSearchDataSource().apply {
            streamHandler = { _, _, _, page, _, _, _, _, _ ->
                if (page == 1) {
                    SearchStreamPage(
                        items = listOf(sampleWork("ok-1", SearchCategory.ILLUST)),
                        hasMore = true,
                        nextPage = 2,
                        rawCount = 30,
                        bookmarkScanMode = BookmarkScanMode.RAW_SCAN,
                    )
                } else {
                    throw PixivException("HTTP 429", 429)
                }
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val vm = SearchResultsViewModel(
                initialQuery = "sky",
                initialMode = SearchMode.TAG,
                dataSource = ds,
                cache = SearchResultsCache(),
                initialSortOrder = SearchSortOrder.NEWEST,
                initialRatingFilter = SearchRatingFilter.ALL,
                initialDateRange = SearchDateRange.ALL,
                initialWorkFilter = ContentFilter(),
                initialMinBookmarks = 1000,
                coroutineScopeOverride = scope,
                autoFillPaceMs = 0L,
            )
            vm.ensureTabLoaded(0)
            val partial = vm.uiState.value.streams.getValue(SearchStreamSlot.ILLUST)
            assertEquals(listOf("ok-1"), partial.items.map { it.id })
            assertEquals(listOf(1, 2), ds.streamCalls.map { it.second })
            assertFalse(partial.loading)
            assertFalse(partial.endReached)
            assertEquals(null, partial.error)
            assertEquals(BookmarkScanMode.RAW_SCAN, partial.bookmarkScanMode)

            // When no items were accumulated on the next call, 429 surfaces as error immediately.
            vm.loadNextStreamPage(SearchStreamSlot.ILLUST)
            val failed = vm.uiState.value.streams.getValue(SearchStreamSlot.ILLUST)
            assertNotNull(failed.error)
            assertEquals(listOf(1, 2, 2), ds.streamCalls.map { it.second })
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `empty reasons distinguish hidden content filtered pages and genuine misses without masking errors`() {
        val empty = WorkStreamState(endReached = true)
        val filtered = empty.copy(filteredByConditions = true)
        val hidden = filtered.copy(items = listOf(sampleWork("1", SearchCategory.ILLUST)))
        assertEquals(SearchEmptyReason.NO_MATCH, empty.emptyReason(0))
        assertEquals(SearchEmptyReason.HIDDEN, hidden.emptyReason(0))
        assertEquals(SearchEmptyReason.FILTERED, filtered.emptyReason(0))
        assertEquals(null, hidden.emptyReason(1))
        assertEquals(null, filtered.copy(error = "timeout").emptyReason(0))
        assertEquals(null, filtered.copy(loading = true).emptyReason(0))
    }

    private fun sampleWork(
        id: String,
        category: SearchCategory,
        xRestrict: Int = 0,
    ) = SearchItem(
        id = id,
        category = category,
        title = "Title $id",
        thumbUrl = "https://i.pximg.net/$id.jpg",
        fullUrl = "https://i.pximg.net/$id.jpg",
        userId = "1",
        userName = "Author",
        xRestrict = xRestrict,
        width = 800,
        height = 1000,
        pageCount = 1,
        textCount = 0,
        tags = listOf("風景"),
        seriesTitle = null,
    )
}
