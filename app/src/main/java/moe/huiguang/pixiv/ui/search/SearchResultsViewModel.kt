/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.search

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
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
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.net.PixivException
import moe.huiguang.pixiv.data.net.isTimeoutThrowable
import moe.huiguang.pixiv.data.search.MultiTagQuery
import moe.huiguang.pixiv.data.store.ContentFilter
import moe.huiguang.pixiv.design.components.formatThrowableMarker

internal enum class SearchStreamSlot {
    ILLUST,
    MANGA,
    NOVEL,
    ;

    fun artworkCategory(): SearchCategory? = when (this) {
        ILLUST -> SearchCategory.ILLUST
        MANGA -> SearchCategory.MANGA
        NOVEL -> null
    }
}

internal enum class SearchEmptyReason { EXACT_WITH_EXCLUSION, HIDDEN, FILTERED, NO_MATCH, NO_MATCH_YET }

// Use the localized retry headline for transport failures instead of a raw socket or host message.
private fun searchErrorMarker(error: Throwable): String = when {
    error !is java.io.IOException || isTimeoutThrowable(error) -> formatThrowableMarker(error)
    error is PixivException && error.code > 0 -> formatThrowableMarker(error)
    else -> ""
}

@Immutable
internal data class WorkStreamState(
    val items: List<SearchItem> = emptyList(),
    val bookmarkContinuation: BookmarkContinuation? = null,
    val bookmarkScanMode: BookmarkScanMode = BookmarkScanMode.AUTO,
    val nextPage: Int = 1,
    val endReached: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val filteredByConditions: Boolean = false,
) {
    // A filtered batch can advance the cursor without producing a single item.
    val hasLoadedPage: Boolean get() = nextPage > 1 || endReached || items.isNotEmpty()

    fun emptyReason(visibleCount: Int): SearchEmptyReason? = when {
        loading || error != null || !hasLoadedPage || visibleCount > 0 -> null
        items.isNotEmpty() -> SearchEmptyReason.HIDDEN
        filteredByConditions -> SearchEmptyReason.FILTERED
        endReached -> SearchEmptyReason.NO_MATCH
        else -> SearchEmptyReason.NO_MATCH_YET
    }
}

@Immutable
internal data class AuthorStreamState(
    val users: List<UserSearchItem> = emptyList(),
    val nextPage: Int = 1,
    val endReached: Boolean = false,
    val loading: Boolean = false,
    val requiresLogin: Boolean = false,
    val error: String? = null,
)

@Immutable
internal data class SearchResultsUiState(
    val query: String,
    val mode: SearchMode,
    val sortOrder: SearchSortOrder,
    val ratingFilter: SearchRatingFilter,
    val dateRange: SearchDateRange,
    val aiFilter: SearchAiFilter = SearchAiFilter.ALL,
    val minBookmarks: Int = 0,
    val streams: Map<SearchStreamSlot, WorkStreamState>,
    val users: AuthorStreamState,
    val tagMetadata: TagMetadata? = null,
    val metadataLoading: Boolean = false,
) {
    val exactWithExclusion = mode == SearchMode.EXACT && MultiTagQuery.hasExcludedToken(query)
}

internal interface SearchDataSource {
    suspend fun fetchStreamPage(
        word: String,
        mode: SearchMode,
        slot: SearchStreamSlot,
        page: Int,
        order: SearchSortOrder,
        rating: SearchRatingFilter,
        dateRange: SearchDateRange,
        aiFilter: SearchAiFilter = SearchAiFilter.ALL,
        minBookmarks: Int = 0,
        bookmarkContinuation: BookmarkContinuation? = null,
        bookmarkScanMode: BookmarkScanMode = BookmarkScanMode.AUTO,
    ): SearchStreamPage

    suspend fun fetchTagMetadata(
        word: String,
        rating: SearchRatingFilter,
    ): TagMetadata?

    suspend fun fetchUsers(
        nick: String,
        page: Int,
    ): UserSearchResult

    suspend fun fetchUserById(id: String): UserSearchItem? = null
}

private class PixivSearchDataSource(
    private val api: PixivApi,
) : SearchDataSource {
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
    ): SearchStreamPage = if (slot == SearchStreamSlot.NOVEL) {
        api.searchNovelsPage(
            word = word,
            mode = mode,
            page = page,
            order = order,
            rating = rating,
            dateRange = dateRange,
            aiFilter = aiFilter,
            minBookmarks = minBookmarks,
            bookmarkScanMode = bookmarkScanMode,
        )
    } else {
        api.searchArtworksPage(
            word = word,
            mode = mode,
            page = page,
            order = order,
            rating = rating,
            dateRange = dateRange,
            aiFilter = aiFilter,
            minBookmarks = minBookmarks,
            category = slot.artworkCategory(),
            bookmarkContinuation = bookmarkContinuation,
            bookmarkScanMode = bookmarkScanMode,
        )
    }

    override suspend fun fetchTagMetadata(
        word: String,
        rating: SearchRatingFilter,
    ): TagMetadata? = api.tagMetadata(word, rating)

    override suspend fun fetchUsers(
        nick: String,
        page: Int,
    ): UserSearchResult = api.searchUsers(nick, page)

    override suspend fun fetchUserById(id: String): UserSearchItem? =
        runCatching { api.user(id) }.getOrNull()?.let { u ->
            UserSearchItem(
                userId = u.id,
                userName = u.name,
                avatarUrl = u.avatarUrl,
                comment = u.comment,
            )
        }
}

/**
 * Manages four independent search result streams (`ILLUST`, `MANGA`, `NOVEL`, and `USER`)
 * across both [SearchMode.KEYWORD] and [SearchMode.TAG], along with tag metadata, bounded
 * client-filter auto-fill, in-place query switching, coroutine cancellation, and
 * [SearchResultsCache] persistence across configuration changes.
 */
internal class SearchResultsViewModel(
    initialQuery: String,
    initialMode: SearchMode,
    private val dataSource: SearchDataSource,
    private val cache: SearchResultsCache,
    initialSortOrder: SearchSortOrder,
    initialRatingFilter: SearchRatingFilter,
    initialDateRange: SearchDateRange,
    initialWorkFilter: ContentFilter,
    initialAiFilter: SearchAiFilter = SearchAiFilter.ALL,
    initialMinBookmarks: Int = 0,
    coroutineScopeOverride: CoroutineScope? = null,
    private val autoFillPaceMs: Long = DEFAULT_AUTO_FILL_PACE_MS,
) : ViewModel() {

    constructor(
        query: String,
        mode: SearchMode,
        api: PixivApi,
        cache: SearchResultsCache,
        initialSortOrder: SearchSortOrder,
        initialRatingFilter: SearchRatingFilter,
        initialDateRange: SearchDateRange,
        initialWorkFilter: ContentFilter,
        initialAiFilter: SearchAiFilter = SearchAiFilter.ALL,
        initialMinBookmarks: Int = 0,
    ) : this(
        initialQuery = query,
        initialMode = mode,
        dataSource = PixivSearchDataSource(api),
        cache = cache,
        initialSortOrder = initialSortOrder,
        initialRatingFilter = initialRatingFilter,
        initialDateRange = initialDateRange,
        initialWorkFilter = initialWorkFilter,
        initialAiFilter = initialAiFilter,
        initialMinBookmarks = initialMinBookmarks,
    )

    private val scope: CoroutineScope = coroutineScopeOverride ?: viewModelScope
    private var activeWorkFilter: ContentFilter = initialWorkFilter
    private var queryGeneration: Int = 0
    private var filterGeneration: Int = 0

    private val streamJobs = HashMap<SearchStreamSlot, Job>()
    private var userJob: Job? = null
    private var metadataJob: Job? = null

    private val _uiState = MutableStateFlow(
        buildInitialState(
            query = initialQuery,
            mode = initialMode,
            sortOrder = initialSortOrder,
            ratingFilter = initialRatingFilter,
            dateRange = initialDateRange,
            aiFilter = initialAiFilter,
            minBookmarks = initialMinBookmarks,
        ),
    )
    val uiState: StateFlow<SearchResultsUiState> = _uiState.asStateFlow()

    init {
        if (shouldLoadTagMetadata(initialQuery, initialMode)) {
            loadTagMetadataIfNeeded(initialQuery, initialRatingFilter)
        }
    }

    fun slotForTab(tab: Int): SearchStreamSlot? = when (tab) {
        0 -> SearchStreamSlot.ILLUST
        1 -> SearchStreamSlot.MANGA
        2 -> SearchStreamSlot.NOVEL
        else -> null
    }

    fun isUserTab(tab: Int): Boolean = tab == USER_TAB_INDEX

    fun updateWorkFilter(filter: ContentFilter) {
        activeWorkFilter = filter
    }

    fun ensureTabLoaded(tab: Int) {
        if (_uiState.value.exactWithExclusion) return
        if (isUserTab(tab)) {
            val users = _uiState.value.users
            if (users.users.isEmpty() && !users.loading && !users.endReached && !users.requiresLogin && users.error == null) {
                loadNextUsers(resetError = false)
            }
            return
        }
        val slot = slotForTab(tab) ?: return
        val stream = _uiState.value.streams[slot] ?: return
        if (!stream.hasLoadedPage && !stream.loading && stream.error == null) {
            loadNextStreamPage(slot, resetError = false)
        }
    }

    fun onUserSignedInOnTab(tab: Int) {
        if (!isUserTab(tab)) return
        val users = _uiState.value.users
        if (users.requiresLogin) {
            _uiState.update {
                it.copy(
                    users = it.users.copy(
                        requiresLogin = false,
                        endReached = false,
                        error = null,
                    ),
                )
            }
            loadNextUsers(resetError = true)
        }
    }

    /**
     * Switches the active query/mode in place (used by the inline top-bar search),
     * cancelling in-flight requests and restoring cached streams when available.
     */
    fun switchQuery(
        newQuery: String,
        newMode: SearchMode = _uiState.value.mode,
        activeTab: Int,
        updatedWorkFilter: ContentFilter? = null,
    ) {
        val trimmed = newQuery.trim()
        if (trimmed.isEmpty()) return
        if (updatedWorkFilter != null) {
            activeWorkFilter = updatedWorkFilter
        }
        val current = _uiState.value
        if (trimmed == current.query && newMode == current.mode) {
            refreshTab(activeTab)
            return
        }
        queryGeneration++
        filterGeneration++
        streamJobs.values.forEach { it.cancel() }
        streamJobs.clear()
        userJob?.cancel()
        userJob = null
        metadataJob?.cancel()
        metadataJob = null

        _uiState.value = buildInitialState(
            query = trimmed,
            mode = newMode,
            sortOrder = current.sortOrder,
            ratingFilter = current.ratingFilter,
            dateRange = current.dateRange,
            aiFilter = current.aiFilter,
            minBookmarks = current.minBookmarks,
        )
        if (shouldLoadTagMetadata(trimmed, newMode)) {
            loadTagMetadataIfNeeded(trimmed, current.ratingFilter)
        }
        ensureTabLoaded(activeTab)
    }

    fun updateFilters(
        sortOrder: SearchSortOrder = _uiState.value.sortOrder,
        ratingFilter: SearchRatingFilter = _uiState.value.ratingFilter,
        dateRange: SearchDateRange = _uiState.value.dateRange,
        aiFilter: SearchAiFilter = _uiState.value.aiFilter,
        minBookmarks: Int = _uiState.value.minBookmarks,
        activeTab: Int,
    ) {
        val current = _uiState.value
        if (sortOrder == current.sortOrder &&
            ratingFilter == current.ratingFilter &&
            dateRange == current.dateRange &&
            aiFilter == current.aiFilter &&
            minBookmarks == current.minBookmarks
        ) {
            return
        }
        val ratingChanged = ratingFilter != current.ratingFilter
        filterGeneration++
        streamJobs.values.forEach { it.cancel() }
        streamJobs.clear()

        val nextStreams = SearchStreamSlot.entries.associateWith { slot ->
            restoreStreamFromCache(
                query = current.query,
                mode = current.mode,
                slot = slot,
                sortOrder = sortOrder,
                ratingFilter = ratingFilter,
                dateRange = dateRange,
                aiFilter = aiFilter,
                minBookmarks = minBookmarks,
            )
        }
        val wantMeta = shouldLoadTagMetadata(current.query, current.mode)
        val cachedMeta = if (wantMeta) {
            cache.getTagMetadata(metadataCacheKey(current.query, ratingFilter))
        } else {
            null
        }
        _uiState.update { state ->
            state.copy(
                sortOrder = sortOrder,
                ratingFilter = ratingFilter,
                dateRange = dateRange,
                aiFilter = aiFilter,
                minBookmarks = minBookmarks,
                streams = nextStreams,
                tagMetadata = if (wantMeta) cachedMeta ?: state.tagMetadata else null,
                metadataLoading = wantMeta && cachedMeta == null && ratingChanged,
            )
        }
        if (wantMeta && ratingChanged) {
            loadTagMetadataIfNeeded(current.query, ratingFilter)
        }
        ensureTabLoaded(activeTab)
    }

    fun refreshTab(activeTab: Int) {
        val state = _uiState.value
        if (state.exactWithExclusion) return
        if (isUserTab(activeTab)) {
            userJob?.cancel()
            userJob = null
            cache.removeUsers(userCacheKey(state.query))
            _uiState.update {
                it.copy(users = AuthorStreamState())
            }
            loadNextUsers(resetError = true)
            return
        }
        val slot = slotForTab(activeTab) ?: return
        filterGeneration++
        streamJobs.remove(slot)?.cancel()
        cache.removeStream(
            streamCacheKey(
                query = state.query,
                mode = state.mode,
                slot = slot,
                sortOrder = state.sortOrder,
                ratingFilter = state.ratingFilter,
                dateRange = state.dateRange,
                aiFilter = state.aiFilter,
                minBookmarks = state.minBookmarks,
            ),
        )
        updateStream(slot) { WorkStreamState() }
        loadNextStreamPage(slot, resetError = true)
    }

    fun loadNextStreamPage(slot: SearchStreamSlot, resetError: Boolean = false) {
        val snapshot = _uiState.value
        if (snapshot.exactWithExclusion) return
        val currentStream = snapshot.streams[slot] ?: return
        if (currentStream.loading || currentStream.endReached) return
        if (!resetError && currentStream.error != null) return

        val queryAtStart = snapshot.query
        val modeAtStart = snapshot.mode
        val sortAtStart = snapshot.sortOrder
        val ratingAtStart = snapshot.ratingFilter
        val dateAtStart = snapshot.dateRange
        val aiAtStart = snapshot.aiFilter
        val minBookmarksAtStart = snapshot.minBookmarks
        val genAtStart = filterGeneration
        val queryGenAtStart = queryGeneration
        val keyAtStart = streamCacheKey(
            query = queryAtStart,
            mode = modeAtStart,
            slot = slot,
            sortOrder = sortAtStart,
            ratingFilter = ratingAtStart,
            dateRange = dateAtStart,
            aiFilter = aiAtStart,
            minBookmarks = minBookmarksAtStart,
        )

        streamJobs.remove(slot)?.cancel()
        updateStream(slot) { it.copy(loading = true, error = null) }

        streamJobs[slot] = scope.launch {
            try {
                val existing = currentStream.items
                val known = existing.mapTo(HashSet(existing.size)) { it.category to it.id }
                val accumulated = ArrayList<SearchItem>()
                var addedVisible = 0
                var pageToLoad = currentStream.nextPage
                var continuation = currentStream.bookmarkContinuation
                var scanMode = currentStream.bookmarkScanMode
                var attempts = 0
                val strictFilterActive = minBookmarksAtStart > 0 ||
                    aiAtStart != SearchAiFilter.ALL ||
                    ratingAtStart != SearchRatingFilter.ALL
                val maxAttempts = if (strictFilterActive) MAX_NARROW_AUTO_FILL_PAGES else MAX_AUTO_FILL_PAGES
                var minVisibleTarget = when {
                    existing.isNotEmpty() -> PAGINATE_MIN_VISIBLE_ITEMS
                    minBookmarksAtStart > 0 && scanMode == BookmarkScanMode.RAW_SCAN -> PAGINATE_MIN_VISIBLE_ITEMS
                    else -> INITIAL_MIN_VISIBLE_ITEMS
                }
                var filteredAny = false
                var filteredByConditions = currentStream.filteredByConditions

                fun commitProgress(endReached: Boolean, stillLoading: Boolean) {
                    val merged = if (accumulated.isEmpty()) existing else existing + accumulated
                    cache.putStream(
                        keyAtStart,
                        SearchResultsCache.StreamEntry(
                            items = merged,
                            nextPage = pageToLoad,
                            bookmarkContinuation = continuation,
                            bookmarkScanMode = scanMode,
                            endReached = endReached,
                            filteredByConditions = filteredByConditions,
                        ),
                    )
                    updateStream(slot) {
                        it.copy(
                            items = merged,
                            nextPage = pageToLoad,
                            bookmarkContinuation = continuation,
                            bookmarkScanMode = scanMode,
                            endReached = endReached,
                            loading = stillLoading,
                            error = null,
                            filteredByConditions = filteredByConditions,
                        )
                    }
                }
                fun consumePage(pageResult: SearchStreamPage): Boolean {
                    for (item in pageResult.items) {
                        if (known.add(item.category to item.id)) {
                            accumulated.add(item)
                            if (!activeWorkFilter.shouldHide(item.xRestrict, item.aiType, item.tags)) {
                                addedVisible++
                            } else {
                                filteredAny = true
                            }
                        }
                    }
                    if (pageResult.rawCount > pageResult.items.size) {
                        filteredAny = true
                    }
                    if (pageResult.filteredByConditions &&
                        (strictFilterActive || dateAtStart != SearchDateRange.ALL)
                    ) filteredByConditions = true
                    continuation = pageResult.bookmarkContinuation
                    if (pageResult.bookmarkScanMode != BookmarkScanMode.AUTO) {
                        scanMode = pageResult.bookmarkScanMode
                    }
                    if (existing.isEmpty() && minBookmarksAtStart > 0 && scanMode == BookmarkScanMode.RAW_SCAN) {
                        minVisibleTarget = PAGINATE_MIN_VISIBLE_ITEMS
                    }
                    pageToLoad = pageResult.nextPage
                    attempts++
                    val sufficientBatch = if (strictFilterActive || filteredAny) {
                        addedVisible >= minVisibleTarget
                    } else {
                        addedVisible > 0
                    }
                    val limit = when {
                        continuation == null -> maxAttempts
                        existing.isEmpty() && addedVisible == 0 -> MAX_EMPTY_BOOKMARK_WAVES
                        else -> MAX_BOOKMARK_WAVES
                    }
                    return sufficientBatch || !pageResult.hasMore || attempts >= limit
                }

                while (true) {
                    if (attempts > 0 && autoFillPaceMs > 0L) {
                        delay(autoFillPaceMs)
                    }
                    val pageResult = try {
                        dataSource.fetchStreamPage(
                            word = queryAtStart,
                            mode = modeAtStart,
                            slot = slot,
                            page = pageToLoad,
                            order = sortAtStart,
                            rating = ratingAtStart,
                            dateRange = dateAtStart,
                            aiFilter = aiAtStart,
                            minBookmarks = minBookmarksAtStart,
                            bookmarkContinuation = continuation,
                            bookmarkScanMode = scanMode,
                        )
                    } catch (e: PixivException) {
                        if (e.code == 429 && accumulated.isNotEmpty()) {
                            commitProgress(endReached = false, stillLoading = false)
                            break
                        }
                        throw e
                    }
                    if (filterGeneration != genAtStart || queryGeneration != queryGenAtStart) return@launch
                    val done = consumePage(pageResult)
                    if (!done && minBookmarksAtStart == 0) continue

                    // Commit each verified prefix with its cursor so a slow or failed next wave
                    // cannot hide matches or cause a retry to repeat already displayed works.
                    commitProgress(endReached = !pageResult.hasMore, stillLoading = !done)
                    if (done) break
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (filterGeneration == genAtStart && queryGeneration == queryGenAtStart) {
                    updateStream(slot) {
                        it.copy(
                            loading = false,
                            error = searchErrorMarker(e),
                        )
                    }
                }
            } finally {
                if (filterGeneration == genAtStart && queryGeneration == queryGenAtStart) {
                    streamJobs.remove(slot)
                }
            }
        }
    }

    fun loadNextUsers(resetError: Boolean = false) {
        val snapshot = _uiState.value
        if (snapshot.exactWithExclusion) return
        val currentUsers = snapshot.users
        if (currentUsers.loading || currentUsers.endReached || currentUsers.requiresLogin) return
        if (!resetError && currentUsers.error != null) return

        val queryAtStart = snapshot.query
        val queryGenAtStart = queryGeneration
        val pageToLoad = currentUsers.nextPage
        val key = userCacheKey(queryAtStart)
        userJob?.cancel()
        _uiState.update { it.copy(users = it.users.copy(loading = true, error = null)) }

        userJob = scope.launch {
            try {
                val isNumericUid = pageToLoad == 1 && Regex("^\\d{1,12}$").matches(queryAtStart.trim())
                val (result, directUser) = coroutineScope {
                    val searchJob = async {
                        runCatching { dataSource.fetchUsers(queryAtStart, pageToLoad) }
                    }
                    val directJob = if (isNumericUid) {
                        async {
                            runCatching { dataSource.fetchUserById(queryAtStart.trim()) }.getOrNull()
                        }
                    } else {
                        null
                    }
                    val searchRes = searchJob.await().getOrThrow()
                    val direct = directJob?.await()
                    searchRes to direct
                }
                if (queryGeneration != queryGenAtStart) return@launch
                val latest = _uiState.value.users
                val combinedCandidates = if (directUser != null) {
                    listOf(directUser) + result.users.filterNot { it.userId == directUser.userId }
                } else {
                    result.users
                }
                if (result.requiresLogin && combinedCandidates.isEmpty()) {
                    val entry = SearchResultsCache.UserEntry(
                        users = latest.users,
                        nextPage = latest.nextPage,
                        endReached = true,
                        requiresLogin = true,
                    )
                    cache.putUsers(key, entry)
                    _uiState.update {
                        it.copy(
                            users = it.users.copy(
                                requiresLogin = true,
                                endReached = true,
                                loading = false,
                                error = null,
                            ),
                        )
                    }
                } else {
                    val known = latest.users.mapTo(HashSet(latest.users.size)) { it.userId }
                    val fresh = combinedCandidates.filter { known.add(it.userId) }
                    val merged = if (fresh.isEmpty()) latest.users else latest.users + fresh
                    val ended = result.requiresLogin || fresh.isEmpty()
                    val nextPage = pageToLoad + 1
                    cache.putUsers(
                        key,
                        SearchResultsCache.UserEntry(
                            users = merged,
                            nextPage = nextPage,
                            endReached = ended,
                            requiresLogin = false,
                        ),
                    )
                    _uiState.update {
                        it.copy(
                            users = it.users.copy(
                                users = merged,
                                nextPage = nextPage,
                                endReached = ended,
                                loading = false,
                                error = null,
                            ),
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (queryGeneration == queryGenAtStart) {
                    _uiState.update {
                        it.copy(
                            users = it.users.copy(
                                loading = false,
                                error = searchErrorMarker(e),
                            ),
                        )
                    }
                }
            } finally {
                if (queryGeneration == queryGenAtStart) {
                    userJob = null
                }
            }
        }
    }

    private fun shouldLoadTagMetadata(query: String, mode: SearchMode): Boolean =
        mode.tagScope && !MultiTagQuery.isCompoundTagQuery(query)

    private fun loadTagMetadataIfNeeded(query: String, ratingFilter: SearchRatingFilter) {
        val metaKey = metadataCacheKey(query, ratingFilter)
        val cached = cache.getTagMetadata(metaKey)
        if (cached != null) {
            _uiState.update { it.copy(tagMetadata = cached, metadataLoading = false) }
            return
        }
        val queryGenAtStart = queryGeneration
        metadataJob?.cancel()
        _uiState.update { it.copy(metadataLoading = true) }
        metadataJob = scope.launch {
            try {
                val recovered = runCatching { dataSource.fetchTagMetadata(query, ratingFilter) }.getOrNull()
                if (recovered != null) {
                    cache.putTagMetadata(metaKey, recovered)
                }
                val latest = _uiState.value
                if (queryGeneration == queryGenAtStart && latest.ratingFilter == ratingFilter) {
                    _uiState.update {
                        it.copy(
                            tagMetadata = recovered ?: it.tagMetadata,
                            metadataLoading = false,
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                val latest = _uiState.value
                if (queryGeneration == queryGenAtStart && latest.ratingFilter == ratingFilter) {
                    _uiState.update { it.copy(metadataLoading = false) }
                }
            }
        }
    }

    private fun buildInitialState(
        query: String,
        mode: SearchMode,
        sortOrder: SearchSortOrder,
        ratingFilter: SearchRatingFilter,
        dateRange: SearchDateRange,
        aiFilter: SearchAiFilter,
        minBookmarks: Int,
    ): SearchResultsUiState {
        val streams = SearchStreamSlot.entries.associateWith { slot ->
            restoreStreamFromCache(query, mode, slot, sortOrder, ratingFilter, dateRange, aiFilter, minBookmarks)
        }
        val cachedUsers = cache.getUsers(userCacheKey(query))
        val usersState = if (cachedUsers != null) {
            AuthorStreamState(
                users = cachedUsers.users,
                nextPage = cachedUsers.nextPage,
                endReached = cachedUsers.endReached,
                requiresLogin = cachedUsers.requiresLogin,
            )
        } else {
            AuthorStreamState()
        }
        val wantMeta = shouldLoadTagMetadata(query, mode)
        val cachedMeta = if (wantMeta) {
            cache.getTagMetadata(metadataCacheKey(query, ratingFilter))
        } else {
            null
        }
        return SearchResultsUiState(
            query = query,
            mode = mode,
            sortOrder = sortOrder,
            ratingFilter = ratingFilter,
            dateRange = dateRange,
            aiFilter = aiFilter,
            minBookmarks = minBookmarks,
            streams = streams,
            users = usersState,
            tagMetadata = cachedMeta,
            metadataLoading = wantMeta && cachedMeta == null,
        )
    }

    private fun restoreStreamFromCache(
        query: String,
        mode: SearchMode,
        slot: SearchStreamSlot,
        sortOrder: SearchSortOrder,
        ratingFilter: SearchRatingFilter,
        dateRange: SearchDateRange,
        aiFilter: SearchAiFilter,
        minBookmarks: Int,
    ): WorkStreamState {
        val cached = cache.getStream(
            streamCacheKey(query, mode, slot, sortOrder, ratingFilter, dateRange, aiFilter, minBookmarks),
        )
        return if (cached != null) {
            WorkStreamState(
                items = cached.items,
                nextPage = cached.nextPage,
                bookmarkContinuation = cached.bookmarkContinuation,
                bookmarkScanMode = cached.bookmarkScanMode,
                endReached = cached.endReached,
                filteredByConditions = cached.filteredByConditions,
            )
        } else {
            WorkStreamState()
        }
    }

    private fun updateStream(
        slot: SearchStreamSlot,
        transform: (WorkStreamState) -> WorkStreamState,
    ) {
        _uiState.update { state ->
            val current = state.streams[slot] ?: return@update state
            state.copy(streams = state.streams + (slot to transform(current)))
        }
    }

    private fun streamCacheKey(
        query: String,
        mode: SearchMode,
        slot: SearchStreamSlot,
        sortOrder: SearchSortOrder,
        ratingFilter: SearchRatingFilter,
        dateRange: SearchDateRange,
        aiFilter: SearchAiFilter,
        minBookmarks: Int,
    ): String = "${mode.name}|${slot.name}|${sortOrder.name}|${ratingFilter.name}|${dateRange.name}|${aiFilter.name}|$minBookmarks|$query"

    private fun userCacheKey(query: String): String = "USER|$query"

    private fun metadataCacheKey(query: String, ratingFilter: SearchRatingFilter): String =
        "META|${ratingFilter.name}|$query"

    private companion object {
        const val USER_TAB_INDEX = 3
        const val MAX_AUTO_FILL_PAGES = 4
        const val MAX_BOOKMARK_WAVES = 2
        const val MAX_EMPTY_BOOKMARK_WAVES = 3
        const val MAX_NARROW_AUTO_FILL_PAGES = 4
        const val DEFAULT_AUTO_FILL_PACE_MS = 350L
        const val INITIAL_MIN_VISIBLE_ITEMS = 12
        const val PAGINATE_MIN_VISIBLE_ITEMS = 6
    }
}
