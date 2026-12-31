/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import moe.huiguang.pixiv.data.model.HomeFeed
import moe.huiguang.pixiv.data.model.PixivisionSummary
import moe.huiguang.pixiv.data.model.RecommendationRelay
import moe.huiguang.pixiv.data.model.RecommendFilterConfig
import moe.huiguang.pixiv.data.model.RecommendQualityEngine
import moe.huiguang.pixiv.data.model.SearchCategory
import moe.huiguang.pixiv.data.model.SearchItem
import moe.huiguang.pixiv.data.store.ContentFilter
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.net.HomePaging
import moe.huiguang.pixiv.data.store.HomeFeedCache
import moe.huiguang.pixiv.data.store.HomeRecommendSource
import moe.huiguang.pixiv.design.components.formatThrowableMarker

sealed interface HomeUiState {
    data object Loading : HomeUiState
    data class Content(val feed: HomeFeed) : HomeUiState
    data class Error(val message: String) : HomeUiState
}

/** Key identifying a ranking stream by tab (`0..5`) and optional ISO date (`yyyy-MM-dd`). */
data class RankingBucketKey(
    val tab: Int,
    val date: String? = null,
)

/**
 * Snapshot of one bookmark visibility stream ("公开收藏" or "非公开收藏")
 * stored separately as [artworks] and [novels] so Home's multi-select work
 * filter interleaves pages cleanly via [filterHomeWorkStream].
 */
data class HomeBookmarkFeed(
    val artworks: List<SearchItem> = emptyList(),
    val novels: List<SearchItem> = emptyList(),
    val batches: List<Pair<Int, Int>> = emptyList(),
    val nextOffset: Int = 0,
)

/**
 * Holds the home feed for the Activity lifetime, mirrors it to disk via
 * [HomeFeedCache], manages ranking dimension streams (`rankingBuckets`),
 * and paginates each (section, category) stream on demand so the waterfall
 * scrolls seamlessly across illustrations, manga, novels and ranking tabs.
 */
class HomeViewModel(
    private val api: PixivApi,
    private val cache: HomeFeedCache,
    initialOwner: String?,
    initialRecommendFilter: RecommendFilterConfig = RecommendFilterConfig(),
    coroutineScopeOverride: CoroutineScope? = null,
    private val fetchPixivision: suspend () -> List<PixivisionSummary> = { api.pixivisionList() },
    private val fetchFeed: suspend (HomePaging) -> HomeFeed = { next ->
        api.homeFeed(includePixivision = false, paging = next) ?: api.fallbackFeed()
    },
) : ViewModel() {

    private val scope = coroutineScopeOverride ?: viewModelScope

    private val _state = MutableStateFlow<HomeUiState>(HomeUiState.Loading)
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    /** Extra or historical ranking streams keyed by (tab, date); (0, null) uses feed.ranking. */
    private val _rankingBuckets = MutableStateFlow<Map<RankingBucketKey, List<SearchItem>>>(emptyMap())
    val rankingBuckets: StateFlow<Map<RankingBucketKey, List<SearchItem>>> = _rankingBuckets.asStateFlow()

    private val _rankingErrors = MutableStateFlow<Map<RankingBucketKey, String>>(emptyMap())
    val rankingErrors: StateFlow<Map<RankingBucketKey, String>> = _rankingErrors.asStateFlow()

    private val _rankingLoadingMore = MutableStateFlow<Set<RankingBucketKey>>(emptySet())
    val rankingLoadingMore: StateFlow<Set<RankingBucketKey>> = _rankingLoadingMore.asStateFlow()

    private val _rankingLoadMoreErrors = MutableStateFlow<Set<RankingBucketKey>>(emptySet())
    val rankingLoadMoreErrors: StateFlow<Set<RankingBucketKey>> = _rankingLoadMoreErrors.asStateFlow()

    private val _rankingLoadMoreErrorMessages = MutableStateFlow<Map<RankingBucketKey, String>>(emptyMap())
    val rankingLoadMoreErrorMessages: StateFlow<Map<RankingBucketKey, String>> = _rankingLoadMoreErrorMessages.asStateFlow()

    private val _rankingEndReached = MutableStateFlow<Set<RankingBucketKey>>(emptySet())
    val rankingEndReached: StateFlow<Set<RankingBucketKey>> = _rankingEndReached.asStateFlow()

    /** Cached bookmark streams keyed by `privateOnly` (`false` = public, `true` = private). */
    private val _bookmarkBuckets = MutableStateFlow<Map<Boolean, HomeBookmarkFeed>>(emptyMap())
    val bookmarkBuckets: StateFlow<Map<Boolean, HomeBookmarkFeed>> = _bookmarkBuckets.asStateFlow()

    private val _bookmarkErrors = MutableStateFlow<Map<Boolean, String>>(emptyMap())
    val bookmarkErrors: StateFlow<Map<Boolean, String>> = _bookmarkErrors.asStateFlow()

    private val _loadingMore = MutableStateFlow<Set<Pair<Int, Int>>>(emptySet())
    val loadingMore: StateFlow<Set<Pair<Int, Int>>> = _loadingMore.asStateFlow()

    private val _loadMoreErrors = MutableStateFlow<Set<Pair<Int, Int>>>(emptySet())
    val loadMoreErrors: StateFlow<Set<Pair<Int, Int>>> = _loadMoreErrors.asStateFlow()

    private val _loadMoreErrorMessages = MutableStateFlow<Map<Pair<Int, Int>, String>>(emptyMap())
    val loadMoreErrorMessages: StateFlow<Map<Pair<Int, Int>, String>> = _loadMoreErrorMessages.asStateFlow()

    private val _endReached = MutableStateFlow<Set<Pair<Int, Int>>>(emptySet())
    val endReached: StateFlow<Set<Pair<Int, Int>>> = _endReached.asStateFlow()

    private val _refreshingSections = MutableStateFlow<Set<Int>>(emptySet())
    val refreshingSections: StateFlow<Set<Int>> = _refreshingSections.asStateFlow()

    private val _pendingRefreshFeed = MutableStateFlow<HomeFeed?>(null)
    val pendingRefreshFeed: StateFlow<HomeFeed?> = _pendingRefreshFeed.asStateFlow()

    /**
     * Initial artwork count per feed snapshot so interleaved `全部` streams keep a fixed
     * prefix and subsequent `loadMore` batches strictly append at the tail (preventing
     * cards from jumping mid-scroll).
     */
    private val _recommendedHeadCutoff = MutableStateFlow(0)
    val recommendedHeadCutoff: StateFlow<Int> = _recommendedHeadCutoff.asStateFlow()

    private val _followingHeadCutoff = MutableStateFlow(0)
    val followingHeadCutoff: StateFlow<Int> = _followingHeadCutoff.asStateFlow()

    /** Per-batch `(artworkCount, novelCount)` boundaries so appended `loadMore` novels stay in their own tail chunk. */
    private val _recommendedBatches = MutableStateFlow<List<Pair<Int, Int>>>(emptyList())
    val recommendedBatches: StateFlow<List<Pair<Int, Int>>> = _recommendedBatches.asStateFlow()

    private val _followingBatches = MutableStateFlow<List<Pair<Int, Int>>>(emptyList())
    val followingBatches: StateFlow<List<Pair<Int, Int>>> = _followingBatches.asStateFlow()

    private val pageByBucket = HashMap<Pair<Int, Int>, Int>()
    private var paging = HomePaging()
    private var pendingPaging = HomePaging()
    private val dryBatches = HashMap<Pair<Int, Int>, Int>()
    private val recommendationLock = Mutex()
    private var relay = RecommendationRelay()
    private var contentFilter = ContentFilter()

    fun updateContentFilter(filter: ContentFilter) {
        if (filter == contentFilter) return
        contentFilter = filter
        _endReached.value = _endReached.value.filterNot { it.first == HOME_SECTION_RECOMMEND }.toSet()
    }

    /** Refreshes Recommend whenever source/R-18 settings change, even across tab recreation. */
    fun syncRecommendSourceConfig(
        sessionId: String?,
        showR18InRecommend: Boolean,
        source: HomeRecommendSource,
        hasWebCookie: Boolean,
    ) {
        val next = RecommendSourceSignature(showR18InRecommend, source, hasWebCookie)
        val previous = recommendSourceSignature
        if (previous == null) {
            recommendSourceSignature = next
            return
        }
        if (previous != next) {
            recommendSourceSignature = next
            if (loadJob != null) {
                refresh(sessionId, activeSection = HOME_SECTION_RECOMMEND)
            }
        }
    }

    private data class RecommendSourceSignature(
        val showR18InRecommend: Boolean,
        val source: HomeRecommendSource,
        val hasWebCookie: Boolean,
    )

    private var owner: String? = initialOwner
    private var recommendFilter: RecommendFilterConfig = initialRecommendFilter
    private var recommendSourceSignature: RecommendSourceSignature? = null
    private var inFlight = false
    private var loadJob: Job? = null
    private var recommendRefreshJob: Job? = null
    private var dynamicsRefreshJob: Job? = null
    private var pixivisionJob: Job? = null
    private var deferredPixivision: List<PixivisionSummary>? = null
    private val bucketJobs = HashMap<Pair<Int, Int>, Job>()
    private val bookmarkHeadJobs = HashMap<Boolean, Job>()
    private val rankingPageByKey = HashMap<RankingBucketKey, Int>()
    private val rankingDryBatches = HashMap<RankingBucketKey, Int>()
    private val rankingJobs = HashMap<RankingBucketKey, Job>()
    /** Tracks whether the user has scrolled down the Recommend waterfall, so background refresh waits safely. */
    private var recommendScrolledAway = false
    private var loadGeneration = 0L

    fun updateRecommendFilter(config: RecommendFilterConfig) {
        if (config == recommendFilter) return
        val relaxed = config.level.ordinal < recommendFilter.level.ordinal ||
            (!config.hideBookmarked && recommendFilter.hideBookmarked)
        recommendFilter = config
        _endReached.value = _endReached.value.filterNot { it.first == HOME_SECTION_RECOMMEND }.toSet()
        (_state.value as? HomeUiState.Content)?.feed?.let { current ->
            val filtered = current.copy(
                recommended = current.recommended.filter { RecommendQualityEngine.isEligible(it, config) },
                novelRecommended = current.novelRecommended.filter { RecommendQualityEngine.isEligible(it, config) },
            )
            if (filtered != current) {
                _state.value = HomeUiState.Content(filtered)
            }
        }
        _pendingRefreshFeed.value?.let { pending ->
            _pendingRefreshFeed.value = curateFeed(pending, config)
        }
        if (relaxed && !recommendScrolledAway && HOME_SECTION_RECOMMEND !in _refreshingSections.value && _state.value is HomeUiState.Content) {
            refreshRecommendSection()
        }
    }

    fun setRecommendScrolledAway(away: Boolean) {
        recommendScrolledAway = away
        if (!away) {
            applyPendingRefresh()
            deferredPixivision?.let { features ->
                deferredPixivision = null
                val current = (_state.value as? HomeUiState.Content)?.feed ?: return
                _state.value = HomeUiState.Content(current.copy(pixivision = features))
            }
        }
    }

    fun applyPendingRefresh() {
        val pending = _pendingRefreshFeed.value ?: return
        _pendingRefreshFeed.value = null
        resetPaginationState()
        paging = pendingPaging
        applyFeed(pending)
    }

    /** Loads once per account; resets account-scoped state immediately when [sessionId] changes. */
    fun ensureLoaded(sessionId: String?) {
        if (owner == sessionId && (inFlight || _state.value is HomeUiState.Content)) return
        if (owner != sessionId) resetAccount(sessionId)
        load()
    }

    private fun resetAccount(sessionId: String?) {
        owner = sessionId
        loadJob?.cancel()
        recommendRefreshJob?.cancel()
        dynamicsRefreshJob?.cancel()
        cancelPixivision()
        recommendScrolledAway = false
        _pendingRefreshFeed.value = null
        _refreshingSections.value = emptySet()
        _state.value = HomeUiState.Loading
        resetPaginationState()
    }

    fun refresh(
        sessionId: String?,
        activeSection: Int = HOME_SECTION_RECOMMEND,
        bookmarkPrivate: Boolean = false,
        rankingTab: Int = 0,
        rankingDate: String? = null,
        forceAll: Boolean = false,
    ) {
        if (owner != sessionId) {
            resetAccount(sessionId)
            load()
            return
        }
        // A pull on the restored feed supersedes the initial network refresh.
        if (inFlight) {
            ++loadGeneration
            loadJob?.cancel()
            inFlight = false
            _refreshingSections.value = emptySet()
        }
        if (forceAll || _state.value !is HomeUiState.Content) {
            cancelPixivision()
            recommendRefreshJob?.cancel()
            dynamicsRefreshJob?.cancel()
            _pendingRefreshFeed.value = null
            _refreshingSections.value = emptySet()
            loadJob?.cancel()
            resetPaginationState()
            load(manual = true, section = activeSection)
            return
        }
        when (activeSection) {
            HOME_SECTION_RECOMMEND -> refreshRecommendSection()
            HOME_SECTION_RANKING -> refreshRankingSection(RankingBucketKey(rankingTab, rankingDate?.takeIf { it.isNotBlank() }))
            HOME_SECTION_DYNAMICS -> refreshDynamicsSection(sessionId)
            HOME_SECTION_BOOKMARKS -> refreshBookmarkSection(sessionId, bookmarkPrivate)
            else -> refreshRecommendSection()
        }
    }

    private fun refreshRecommendSection() {
        val account = owner
        cancelPixivision()
        recommendRefreshJob?.cancel()
        _pendingRefreshFeed.value = null
        clearSectionBuckets(HOME_SECTION_RECOMMEND)
        _refreshingSections.value = _refreshingSections.value + HOME_SECTION_RECOMMEND
        recommendRefreshJob = scope.launch {
            val stage = HomePaging()
            val result = runCatching {
                api.refreshHomeRecommend(includePixivision = false, paging = stage)
                    ?: api.fallbackRecommendRefresh(includePixivision = false)
            }
            result.onSuccess { res ->
                val latest = (_state.value as? HomeUiState.Content)?.feed ?: return@onSuccess
                val curatedArt = RecommendQualityEngine.curateBatch(
                    res.recommended.distinctBy { it.category to it.id },
                    recommendFilter,
                )
                val curatedNovels = RecommendQualityEngine.curateBatch(
                    res.novelRecommended.distinctBy { it.category to it.id },
                    recommendFilter,
                )
                val mergedPixivision = res.pixivision.distinctBy { it.id }
                    .ifEmpty { latest.pixivision }
                paging.clearRecommendations()
                paging.commitRecommendations(stage)
                relay = RecommendationRelay().include(curatedArt)
                _recommendedHeadCutoff.value = curatedArt.size
                _recommendedBatches.value = listOf(curatedArt.size to curatedNovels.size)
                val updated = latest.copy(
                    recommended = curatedArt,
                    novelRecommended = curatedNovels,
                    pixivision = mergedPixivision,
                )
                _state.value = HomeUiState.Content(updated)
                withContext(Dispatchers.IO) {
                    cache.save(account, updated)
                }
                if (res.pixivision.isEmpty()) refreshPixivision()
            }.onFailure { err ->
                if (err is CancellationException) throw err
            }
            _refreshingSections.value = _refreshingSections.value - HOME_SECTION_RECOMMEND
        }
    }

    private fun refreshRankingSection(key: RankingBucketKey) {
        val account = owner
        rankingJobs[key]?.cancel()
        _rankingErrors.value = _rankingErrors.value - key
        _rankingLoadMoreErrors.value = _rankingLoadMoreErrors.value - key
        _rankingLoadMoreErrorMessages.value = _rankingLoadMoreErrorMessages.value - key
        _rankingEndReached.value = _rankingEndReached.value - key
        _refreshingSections.value = _refreshingSections.value + HOME_SECTION_RANKING
        _rankingLoadingMore.value = _rankingLoadingMore.value + key
        rankingJobs[key] = scope.launch {
            runCatching {
                api.homeSectionMore(
                    section = HOME_SECTION_RANKING,
                    category = key.tab,
                    page = 1,
                    rankingDate = key.date,
                )
            }
                .onSuccess { fetched ->
                    val unique = fetched.distinctBy { it.category to it.id }
                    if (key.tab == 0 && key.date == null) {
                        val latest = (_state.value as? HomeUiState.Content)?.feed ?: return@onSuccess
                        val updated = latest.copy(ranking = unique)
                        _state.value = HomeUiState.Content(updated)
                        withContext(Dispatchers.IO) {
                            cache.save(account, updated)
                        }
                    } else {
                        _rankingBuckets.value = _rankingBuckets.value + (key to unique)
                    }
                    rankingPageByKey[key] = 1
                    rankingDryBatches.remove(key)
                    if (unique.isEmpty()) {
                        _rankingEndReached.value = _rankingEndReached.value + key
                    }
                }
                .onFailure { err ->
                    if (err is CancellationException) throw err
                    _rankingErrors.value = _rankingErrors.value + (key to formatThrowableMarker(err))
                }
            _rankingLoadingMore.value = _rankingLoadingMore.value - key
            _refreshingSections.value = _refreshingSections.value - HOME_SECTION_RANKING
        }
    }

    private fun refreshDynamicsSection(sessionId: String?) {
        if (sessionId.isNullOrBlank()) return
        dynamicsRefreshJob?.cancel()
        clearSectionBuckets(HOME_SECTION_DYNAMICS)
        _refreshingSections.value = _refreshingSections.value + HOME_SECTION_DYNAMICS
        dynamicsRefreshJob = scope.launch {
            val stage = HomePaging()
            val result = runCatching {
                coroutineScope {
                    val artJob = async { api.homeSectionMore(HOME_SECTION_DYNAMICS, 0, page = 1, paging = stage) }
                    val novelJob = async { runCatching { api.homeSectionMore(HOME_SECTION_DYNAMICS, 3, page = 1, paging = stage) }.getOrDefault(emptyList()) }
                    artJob.await() to novelJob.await()
                }
            }
            result.onSuccess { (fetchedArt, fetchedNovels) ->
                val latest = (_state.value as? HomeUiState.Content)?.feed ?: return@onSuccess
                val uniqueArt = fetchedArt.distinctBy { it.category to it.id }
                val uniqueNovels = fetchedNovels.distinctBy { it.category to it.id }
                paging.clearFollowing()
                paging.commitFollowing(stage)
                _followingHeadCutoff.value = uniqueArt.size
                _followingBatches.value = listOf(uniqueArt.size to uniqueNovels.size)
                val updated = latest.copy(
                    following = uniqueArt,
                    novelFollowing = uniqueNovels,
                    novelFollowingFallback = uniqueNovels.isEmpty(),
                )
                _state.value = HomeUiState.Content(updated)
                withContext(Dispatchers.IO) {
                    cache.save(sessionId, updated)
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
            }
            _refreshingSections.value = _refreshingSections.value - HOME_SECTION_DYNAMICS
        }
    }

    private fun clearSectionBuckets(section: Int) {
        val toCancel = bucketJobs.keys.filter { it.first == section }
        toCancel.forEach { key -> bucketJobs.remove(key)?.cancel() }
        pageByBucket.keys.removeAll { it.first == section }
        dryBatches.keys.removeAll { it.first == section }
        _loadingMore.value = _loadingMore.value.filterNot { it.first == section }.toSet()
        _loadMoreErrors.value = _loadMoreErrors.value.filterNot { it.first == section }.toSet()
        _loadMoreErrorMessages.value = _loadMoreErrorMessages.value.filterKeys { it.first != section }
        _endReached.value = _endReached.value.filterNot { it.first == section }.toSet()
    }

    private fun refreshBookmarkSection(sessionId: String?, privateOnly: Boolean) {
        if (sessionId.isNullOrBlank()) return
        bookmarkHeadJobs.remove(privateOnly)?.cancel()
        val bucket = bookmarkBucketKey(privateOnly)
        bucketJobs[bucket]?.cancel()
        dryBatches.remove(bucket)
        _bookmarkErrors.value = _bookmarkErrors.value - privateOnly
        _loadMoreErrors.value = _loadMoreErrors.value - bucket
        _loadMoreErrorMessages.value = _loadMoreErrorMessages.value - bucket
        _endReached.value = _endReached.value - bucket
        _refreshingSections.value = _refreshingSections.value + HOME_SECTION_BOOKMARKS
        _loadingMore.value = _loadingMore.value + bucket
        bucketJobs[bucket] = scope.launch {
            runCatching { api.bookmarks(userId = sessionId, limit = BOOKMARK_PAGE_LIMIT, offset = 0, privateOnly = privateOnly) }
                .onSuccess { fetched ->
                    val mapped = fetched.map { it.toSearchItem() }
                    val artworks = mapped.filter { it.category != SearchCategory.NOVEL }.distinctBy { it.category to it.id }
                    val novels = mapped.filter { it.category == SearchCategory.NOVEL }.distinctBy { it.category to it.id }
                    _bookmarkBuckets.value = _bookmarkBuckets.value + (
                        privateOnly to HomeBookmarkFeed(
                            artworks = artworks,
                            novels = novels,
                            batches = if (artworks.isNotEmpty() || novels.isNotEmpty()) {
                                listOf(artworks.size to novels.size)
                            } else {
                                emptyList()
                            },
                            nextOffset = BOOKMARK_PAGE_LIMIT,
                        )
                    )
                    if (mapped.isEmpty()) {
                        _endReached.value = _endReached.value + bucket
                    }
                }
                .onFailure { err ->
                    if (err is CancellationException) throw err
                    _bookmarkErrors.value = _bookmarkErrors.value + (privateOnly to formatThrowableMarker(err))
                }
            _loadingMore.value = _loadingMore.value - bucket
            _refreshingSections.value = _refreshingSections.value - HOME_SECTION_BOOKMARKS
        }
    }

    private fun cancelPixivision() {
        pixivisionJob?.cancel()
        pixivisionJob = null
        deferredPixivision = null
    }

    /** One optional HTML fetch per refresh, after the works are visible. Paging never retriggers it. */
    private fun refreshPixivision() {
        if (pixivisionJob?.isActive == true) return
        val account = owner
        pixivisionJob = scope.launch {
            val features = try {
                fetchPixivision().distinctBy { it.id }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return@launch
            }
            ensureActive()
            if (account != owner || features.isEmpty()) return@launch
            val current = (_state.value as? HomeUiState.Content)?.feed ?: return@launch
            val pending = _pendingRefreshFeed.value
            if ((pending ?: current).pixivision == features) return@launch
            // Inserting a header while scrolled would shift the grid and its scroll anchor.
            when {
                pending != null -> _pendingRefreshFeed.value = pending.copy(pixivision = features)
                recommendScrolledAway -> deferredPixivision = features
                else -> _state.value = HomeUiState.Content(current.copy(pixivision = features))
            }
            withContext(Dispatchers.IO) {
                cache.load(account)?.let { cache.save(account, it.copy(pixivision = features)) }
            }
        }
    }

    /**
     * Removes works explicitly unbookmarked in session overrides from cached Home Bookmarks
     * buckets once the user leaves the Bookmarks section/screen (fault-tolerant undo while inside).
     */
    fun pruneUnbookmarkedFromBookmarks(
        bookmarkedIllusts: Map<String, Boolean>,
        bookmarkedNovels: Map<String, Boolean>,
    ) {
        if (bookmarkedIllusts.isEmpty() && bookmarkedNovels.isEmpty()) return
        val currentBuckets = _bookmarkBuckets.value
        if (currentBuckets.isEmpty()) return
        var anyChanged = false
        val nextBuckets = HashMap<Boolean, HomeBookmarkFeed>(currentBuckets.size)
        for ((privateOnly, feed) in currentBuckets) {
            val pruned = pruneBookmarkFeed(feed, bookmarkedIllusts, bookmarkedNovels)
            if (pruned != null) {
                anyChanged = true
                nextBuckets[privateOnly] = pruned
            } else {
                nextBuckets[privateOnly] = feed
            }
        }
        if (anyChanged) {
            _bookmarkBuckets.value = nextBuckets
        }
    }

    private fun resetPaginationState() {
        paging = HomePaging()
        bookmarkHeadJobs.values.forEach { it.cancel() }
        bookmarkHeadJobs.clear()
        bucketJobs.values.forEach { it.cancel() }
        bucketJobs.clear()
        rankingJobs.values.forEach { it.cancel() }
        rankingJobs.clear()
        rankingPageByKey.clear()
        rankingDryBatches.clear()
        pageByBucket.clear()
        dryBatches.clear()
        relay = RecommendationRelay()
        _loadingMore.value = emptySet()
        _rankingBuckets.value = emptyMap()
        _rankingErrors.value = emptyMap()
        _rankingLoadingMore.value = emptySet()
        _rankingLoadMoreErrors.value = emptySet()
        _rankingLoadMoreErrorMessages.value = emptyMap()
        _rankingEndReached.value = emptySet()
        _bookmarkBuckets.value = emptyMap()
        _bookmarkErrors.value = emptyMap()
        _loadMoreErrors.value = emptySet()
        _loadMoreErrorMessages.value = emptyMap()
        _endReached.value = emptySet()
    }

    private fun applyFeed(feed: HomeFeed) {
        relay = RecommendationRelay().include(feed.recommended)
        _recommendedHeadCutoff.value = feed.recommended.size
        _followingHeadCutoff.value = feed.following.size
        _recommendedBatches.value = listOf(feed.recommended.size to feed.novelRecommended.size)
        _followingBatches.value = listOf(feed.following.size to feed.novelFollowing.size)
        _state.value = HomeUiState.Content(feed)
    }

    /** Loads page 1 on demand for non-default ranking tabs or historical dates. */
    fun ensureRankingTab(tab: Int, date: String? = null, forceRetry: Boolean = false) {
        val normalizedDate = date?.takeIf { it.isNotBlank() }
        if (tab == 0 && normalizedDate == null) return
        val key = RankingBucketKey(tab, normalizedDate)
        if (!forceRetry && (key in _rankingBuckets.value || key in _rankingErrors.value)) return
        if (key in _rankingLoadingMore.value || (!forceRetry && key in _rankingEndReached.value)) return
        _rankingErrors.value = _rankingErrors.value - key
        _rankingLoadMoreErrors.value = _rankingLoadMoreErrors.value - key
        _rankingLoadMoreErrorMessages.value = _rankingLoadMoreErrorMessages.value - key
        if (forceRetry) _rankingEndReached.value = _rankingEndReached.value - key
        _rankingLoadingMore.value = _rankingLoadingMore.value + key
        rankingJobs[key] = scope.launch {
            runCatching {
                api.homeSectionMore(
                    section = HOME_SECTION_RANKING,
                    category = tab,
                    page = 1,
                    rankingDate = normalizedDate,
                )
            }
                .onSuccess { fetched ->
                    val unique = fetched.distinctBy { it.category to it.id }
                    _rankingBuckets.value = _rankingBuckets.value + (key to unique)
                    rankingPageByKey[key] = 1
                    if (unique.isEmpty()) _rankingEndReached.value = _rankingEndReached.value + key
                }
                .onFailure { e ->
                    if (e is CancellationException) throw e
                    _rankingErrors.value = _rankingErrors.value + (key to formatThrowableMarker(e))
                }
            _rankingLoadingMore.value = _rankingLoadingMore.value - key
        }
    }

    /** Appends the next page for a ranking stream identified by ([tab], [date]). */
    fun loadMoreRanking(tab: Int, date: String? = null, retryFromError: Boolean = false) {
        val current = (_state.value as? HomeUiState.Content)?.feed ?: return
        val normalizedDate = date?.takeIf { it.isNotBlank() }
        val key = RankingBucketKey(tab, normalizedDate)
        if (key in _rankingLoadingMore.value || key in _rankingEndReached.value) return
        if (!retryFromError && key in _rankingLoadMoreErrors.value) return
        if (!(tab == 0 && normalizedDate == null) && key !in _rankingBuckets.value) {
            ensureRankingTab(tab, normalizedDate, forceRetry = retryFromError)
            return
        }
        _rankingLoadMoreErrors.value = _rankingLoadMoreErrors.value - key
        _rankingLoadMoreErrorMessages.value = _rankingLoadMoreErrorMessages.value - key
        val nextPage = (rankingPageByKey[key] ?: 1) + 1
        _rankingLoadingMore.value = _rankingLoadingMore.value + key
        rankingJobs[key] = scope.launch {
            runCatching {
                api.homeSectionMore(
                    section = HOME_SECTION_RANKING,
                    category = tab,
                    page = nextPage,
                    rankingDate = normalizedDate,
                )
            }.onSuccess { fetched ->
                val latest = (_state.value as? HomeUiState.Content)?.feed ?: current
                val targetList = if (tab == 0 && normalizedDate == null) {
                    latest.ranking
                } else {
                    _rankingBuckets.value[key].orEmpty()
                }
                val fresh = filterFresh(targetList, fetched)
                // A duplicate page still consumed this cursor. Only retry the same page on failure.
                if (fetched.isNotEmpty()) rankingPageByKey[key] = nextPage
                if (fresh.isNotEmpty()) {
                    rankingDryBatches[key] = 0
                    if (tab == 0 && normalizedDate == null) {
                        _state.value = HomeUiState.Content(latest.copy(ranking = latest.ranking + fresh))
                    } else {
                        _rankingBuckets.value = _rankingBuckets.value + (key to (targetList + fresh))
                    }
                } else {
                    val misses = (rankingDryBatches[key] ?: 0) + 1
                    rankingDryBatches[key] = misses
                    if (fetched.isEmpty() || misses >= 3) {
                        _rankingEndReached.value = _rankingEndReached.value + key
                    }
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _rankingLoadMoreErrors.value = _rankingLoadMoreErrors.value + key
                _rankingLoadMoreErrorMessages.value = _rankingLoadMoreErrorMessages.value + (key to formatThrowableMarker(err))
            }
            _rankingLoadingMore.value = _rankingLoadingMore.value - key
        }
    }

    /** Loads page 1 on demand for the Home bookmarks section (`privateOnly` public/private). */
    fun ensureBookmarksTab(
        privateOnly: Boolean,
        sessionId: String?,
        forceRetry: Boolean = false,
    ) {
        if (sessionId.isNullOrBlank()) return
        if (!forceRetry && (privateOnly in _bookmarkBuckets.value || privateOnly in _bookmarkErrors.value)) return
        val bucket = bookmarkBucketKey(privateOnly)
        if (bucket in _loadingMore.value || (!forceRetry && bucket in _endReached.value)) return
        _bookmarkErrors.value = _bookmarkErrors.value - privateOnly
        if (forceRetry) {
            _endReached.value = _endReached.value - bucket
            _loadMoreErrors.value = _loadMoreErrors.value - bucket
            _loadMoreErrorMessages.value = _loadMoreErrorMessages.value - bucket
        }
        _loadingMore.value = _loadingMore.value + bucket
        bucketJobs[bucket] = scope.launch {
            runCatching {
                api.bookmarks(
                    userId = sessionId,
                    limit = BOOKMARK_PAGE_LIMIT,
                    offset = 0,
                    privateOnly = privateOnly,
                )
            }
                .onSuccess { fetched ->
                    val mapped = fetched.map { it.toSearchItem() }
                    val artworks = mapped.filter { it.category != SearchCategory.NOVEL }.distinctBy { it.category to it.id }
                    val novels = mapped.filter { it.category == SearchCategory.NOVEL }.distinctBy { it.category to it.id }
                    _bookmarkBuckets.value = _bookmarkBuckets.value + (
                        privateOnly to HomeBookmarkFeed(
                            artworks = artworks,
                            novels = novels,
                            batches = if (artworks.isNotEmpty() || novels.isNotEmpty()) {
                                listOf(artworks.size to novels.size)
                            } else {
                                emptyList()
                            },
                            nextOffset = BOOKMARK_PAGE_LIMIT,
                        )
                    )
                    if (mapped.isEmpty()) _endReached.value = _endReached.value + bucket
                }
                .onFailure { e ->
                    if (e is CancellationException) throw e
                    _bookmarkErrors.value = _bookmarkErrors.value + (privateOnly to formatThrowableMarker(e))
                }
            _loadingMore.value = _loadingMore.value - bucket
        }
    }

    /** Prepends newly added bookmarks onto already-loaded visibility streams without resetting scroll. */
    fun mergeNewHeadBookmarks(sessionId: String?) {
        if (sessionId.isNullOrBlank() || sessionId != owner) return
        val loadedVisibilities = _bookmarkBuckets.value.keys.toList()
        if (loadedVisibilities.isEmpty()) return
        loadedVisibilities.forEach { privateOnly ->
            bookmarkHeadJobs[privateOnly]?.cancel()
            bookmarkHeadJobs[privateOnly] = scope.launch {
                runCatching {
                    api.bookmarks(
                        userId = sessionId,
                        limit = BOOKMARK_PAGE_LIMIT,
                        offset = 0,
                        privateOnly = privateOnly,
                    )
                }.onSuccess { fetched ->
                    ensureActive()
                    if (sessionId != owner) return@onSuccess
                    val current = _bookmarkBuckets.value[privateOnly] ?: return@onSuccess
                    val mapped = fetched.map { it.toSearchItem() }
                    val freshArt = filterFresh(current.artworks, mapped.filter { it.category != SearchCategory.NOVEL })
                    val freshNovels = filterFresh(current.novels, mapped.filter { it.category == SearchCategory.NOVEL })
                    if (freshArt.isNotEmpty() || freshNovels.isNotEmpty()) {
                        val updatedArt = freshArt + current.artworks
                        val updatedNovels = freshNovels + current.novels
                        val updatedBatches = listOf(freshArt.size to freshNovels.size) + current.batches
                        _bookmarkBuckets.value = _bookmarkBuckets.value + (
                            privateOnly to current.copy(
                                artworks = updatedArt,
                                novels = updatedNovels,
                                batches = updatedBatches,
                                nextOffset = current.nextOffset + freshArt.size + freshNovels.size,
                            )
                        )
                    }
                }
            }
        }
    }

    /** Appends the next page for ([section], [category]) when the grid approaches bottom. */
    fun loadMore(section: Int, category: Int, retryFromError: Boolean = false) {
        val current = (_state.value as? HomeUiState.Content)?.feed ?: return
        val bucket = section to category
        if (bucket in _loadingMore.value || bucket in _endReached.value) return
        if (!retryFromError && bucket in _loadMoreErrors.value) return
        if (section == HOME_SECTION_RANKING) {
            loadMoreRanking(category, date = null, retryFromError = retryFromError)
            return
        }
        if (section == HOME_SECTION_BOOKMARKS) {
            val uid = owner ?: return
            val privateOnly = category != 0
            val existing = _bookmarkBuckets.value[privateOnly]
            if (existing == null) {
                ensureBookmarksTab(privateOnly, uid, forceRetry = retryFromError)
                return
            }
            _loadMoreErrors.value = _loadMoreErrors.value - bucket
            _loadMoreErrorMessages.value = _loadMoreErrorMessages.value - bucket
            _loadingMore.value = _loadingMore.value + bucket
            bucketJobs[bucket] = scope.launch {
                runCatching {
                    api.bookmarks(
                        userId = uid,
                        limit = BOOKMARK_PAGE_LIMIT,
                        offset = existing.nextOffset,
                        privateOnly = privateOnly,
                    )
                }.onSuccess { fetched ->
                    val latest = _bookmarkBuckets.value[privateOnly] ?: existing
                    val mapped = fetched.map { it.toSearchItem() }
                    val freshArt = filterFresh(latest.artworks, mapped.filter { it.category != SearchCategory.NOVEL })
                    val freshNovels = filterFresh(latest.novels, mapped.filter { it.category == SearchCategory.NOVEL })
                    if (freshArt.isNotEmpty() || freshNovels.isNotEmpty()) {
                        dryBatches[bucket] = 0
                        _bookmarkBuckets.value = _bookmarkBuckets.value + (
                            privateOnly to latest.copy(
                                artworks = latest.artworks + freshArt,
                                novels = latest.novels + freshNovels,
                                batches = latest.batches + (freshArt.size to freshNovels.size),
                                nextOffset = latest.nextOffset + BOOKMARK_PAGE_LIMIT,
                            )
                        )
                    } else {
                        val misses = (dryBatches[bucket] ?: 0) + 1
                        dryBatches[bucket] = misses
                        if (fetched.isNotEmpty()) {
                            _bookmarkBuckets.value += privateOnly to latest.copy(
                                nextOffset = latest.nextOffset + BOOKMARK_PAGE_LIMIT,
                            )
                        }
                        if (fetched.isEmpty() || misses >= 2) {
                            _endReached.value = _endReached.value + bucket
                        }
                    }
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    _loadMoreErrors.value = _loadMoreErrors.value + bucket
                    _loadMoreErrorMessages.value = _loadMoreErrorMessages.value + (bucket to formatThrowableMarker(err))
                }
                _loadingMore.value = _loadingMore.value - bucket
            }
            return
        }

        _loadMoreErrors.value = _loadMoreErrors.value - bucket
        _loadMoreErrorMessages.value = _loadMoreErrorMessages.value - bucket
        val nextPage = (pageByBucket[bucket] ?: 1) + 1
        _loadingMore.value = _loadingMore.value + bucket

        bucketJobs[bucket] = scope.launch {
            if (section == HOME_SECTION_RECOMMEND) {
                try {
                    recommendationLock.withLock { appendRecommendations(category, nextPage) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _loadMoreErrors.value += bucket
                    _loadMoreErrorMessages.value += bucket to formatThrowableMarker(e)
                }
            } else {
                val showIllust = (category and HOME_FILTER_ILLUST) != 0
                val showManga = (category and HOME_FILTER_MANGA) != 0
                val showNovel = (category and HOME_FILTER_NOVEL) != 0
                val wantsArtwork = showIllust || showManga
                val artworkApiCategory = when {
                    showIllust && showManga -> 0
                    showIllust -> 1
                    else -> 2
                }
                val result = runCatching {
                    coroutineScope {
                        val artworkJob = if (wantsArtwork) {
                            async { fetchSectionBatch(section, artworkApiCategory, nextPage) }
                        } else {
                            null
                        }
                        val novelJob = if (showNovel) {
                            async { api.homeSectionMore(section, 3, nextPage, paging = paging) }
                        } else {
                            null
                        }
                        (artworkJob?.await().orEmpty()) to (novelJob?.await().orEmpty())
                    }
                }
                result.onSuccess { (fetchedArtworks, fetchedNovels) ->
                    val latest = (_state.value as? HomeUiState.Content)?.feed ?: current
                    val freshArtworks = filterFresh(latest.following, fetchedArtworks)
                    val freshNovels = filterFresh(latest.novelFollowing, fetchedNovels)

                    if (freshArtworks.isNotEmpty() || freshNovels.isNotEmpty()) {
                        dryBatches[bucket] = 0
                        pageByBucket[bucket] = nextPage
                        _followingBatches.value += freshArtworks.size to freshNovels.size
                        val updated = latest.copy(
                            following = latest.following + freshArtworks,
                            novelFollowing = latest.novelFollowing + freshNovels,
                        )
                        _state.value = HomeUiState.Content(updated)
                    } else {
                        _endReached.value += bucket
                    }
                }.onFailure {
                    if (it is CancellationException) throw it
                    _loadMoreErrors.value = _loadMoreErrors.value + bucket
                    _loadMoreErrorMessages.value = _loadMoreErrorMessages.value + (bucket to formatThrowableMarker(it))
                }
            }
            _loadingMore.value = _loadingMore.value - bucket
        }
    }

    private suspend fun fetchSectionBatch(
        section: Int,
        category: Int,
        nextPage: Int,
    ): List<SearchItem> {
        val raw = api.homeSectionMore(section, category, nextPage, paging = paging)
        // Lock the category match on filtered streams so filtered tabs actually get matching items.
        return when {
            section == 2 && category == 1 -> raw.filter { it.category == SearchCategory.ILLUST }
            section == 2 && category == 2 -> raw.filter { it.category == SearchCategory.MANGA }
            else -> raw
        }
    }

    private suspend fun appendRecommendations(mask: Int, page: Int) = coroutineScope {
        val feed = (_state.value as? HomeUiState.Content)?.feed ?: return@coroutineScope
        val section = HOME_SECTION_RECOMMEND
        val bucket = section to mask
        val artMask = mask and DEFAULT_HOME_WORK_FILTER
        val category = if (artMask == DEFAULT_HOME_WORK_FILTER) 0 else artMask
        val stage = paging.fork()
        val config = recommendFilter
        val filter = contentFilter
        fun visible(item: SearchItem) = !filter.shouldHide(item.xRestrict, item.aiType, item.tags)
        val novels = async {
            if ((mask and HOME_FILTER_NOVEL) == 0) return@async emptyList()
            val raw = api.homeSectionMore(section, 3, page, paging = stage)
            RecommendQualityEngine.curateBatch(
                filterFresh(feed.novelRecommended, raw).filter(::visible), config, feed.novelRecommended,
            )
        }
        val batch = if (artMask == 0) null else relay.next(
            existing = feed.recommended,
            config = config,
            accepts = {
                visible(it) && when (it.category) {
                    SearchCategory.ILLUST -> (artMask and HOME_FILTER_ILLUST) != 0
                    SearchCategory.MANGA -> (artMask and HOME_FILTER_MANGA) != 0
                    else -> false
                }
            },
            native = { offset -> api.homeSectionMore(section, category, page + offset, paging = stage) },
            related = { id -> api.recommendationNeighbors(id) },
        )
        val freshNovels = novels.await()
        ensureActive()
        if (config != recommendFilter || filter != contentFilter) return@coroutineScope
        val latest = (_state.value as? HomeUiState.Content)?.feed ?: return@coroutineScope
        val art = batch?.items.orEmpty()
        paging.commitRecommendations(stage)
        if (batch != null) relay = batch.relay
        pageByBucket[bucket] = page + (batch?.pages ?: 1) - 1
        if (art.isEmpty() && freshNovels.isEmpty()) {
            _endReached.value += bucket
        } else {
            _recommendedBatches.value += art.size to freshNovels.size
            _state.value = HomeUiState.Content(latest.copy(
                recommended = latest.recommended + art,
                novelRecommended = latest.novelRecommended + freshNovels,
            ))
        }
    }

    private suspend fun prepareFeed(raw: HomeFeed): HomeFeed {
        val unique = withContext(Dispatchers.Default) { raw.deduplicated() }
        while (true) {
            val filter = recommendFilter
            val result = withContext(Dispatchers.Default) { curateFeed(unique, filter) }
            if (filter == recommendFilter) return result
        }
    }

    private fun load(manual: Boolean = false, section: Int = HOME_SECTION_RECOMMEND) {
        val account = owner
        val generation = ++loadGeneration
        inFlight = true
        if (manual) _refreshingSections.value = _refreshingSections.value + section
        loadJob?.cancel()
        loadJob = scope.launch {
            val restore = if (_state.value is HomeUiState.Content) null else {
                _state.value = HomeUiState.Loading
                launch restoreCache@{
                    val cached = withContext(Dispatchers.IO) { cache.load(account) } ?: return@restoreCache
                    val feed = prepareFeed(cached)
                    if (generation == loadGeneration && owner == account && _state.value == HomeUiState.Loading) {
                        applyFeed(feed)
                    }
                }
            }
            val nextPaging = HomePaging()
            val result = runCatching { prepareFeed(fetchFeed(nextPaging)) }
            ensureActive()
            if (generation != loadGeneration || account != owner) return@launch
            result.onSuccess { rawFeed ->
                restore?.cancel()
                val existingPixivision = (_state.value as? HomeUiState.Content)?.feed?.pixivision.orEmpty()
                    .ifEmpty { _pendingRefreshFeed.value?.pixivision.orEmpty() }
                val feed = preservePixivisionIfEmpty(rawFeed, existingPixivision)
                if (!manual && _state.value is HomeUiState.Content && recommendScrolledAway) {
                    pendingPaging = nextPaging
                    _pendingRefreshFeed.value = feed
                } else {
                    _pendingRefreshFeed.value = null
                    resetPaginationState()
                    paging = nextPaging
                    applyFeed(feed)
                }
                withContext(Dispatchers.IO) { cache.save(account, feed) }
                if (rawFeed.pixivision.isEmpty()) refreshPixivision()
            }.onFailure { error ->
                if (error is CancellationException) throw error
                restore?.join()
                val restored = (_state.value as? HomeUiState.Content)?.feed
                if (restored == null) {
                    _state.value = HomeUiState.Error(formatThrowableMarker(error))
                } else if (restored.pixivision.isEmpty()) {
                    refreshPixivision()
                }
            }
            inFlight = false
            _refreshingSections.value = _refreshingSections.value - section
        }
    }

    private companion object {
        const val BOOKMARK_PAGE_LIMIT = 24

        fun bookmarkBucketKey(privateOnly: Boolean): Pair<Int, Int> =
            HOME_SECTION_BOOKMARKS to if (privateOnly) 1 else 0

        fun curateFeed(feed: HomeFeed, config: RecommendFilterConfig): HomeFeed {
            val recommended = RecommendQualityEngine.curateBatch(feed.recommended, config)
            val novels = RecommendQualityEngine.curateBatch(feed.novelRecommended, config)
            return feed.copy(
                recommended = recommended,
                novelRecommended = novels,
            )
        }

        fun filterFresh(existing: List<SearchItem>, fetched: List<SearchItem>): List<SearchItem> {
            val known = existing.mapTo(HashSet()) { it.category to it.id }
            return fetched.filter { known.add(it.category to it.id) }
        }

        fun HomeFeed.deduplicated(): HomeFeed = copy(
            recommended = recommended.distinctBy { it.category to it.id },
            ranking = ranking.distinctBy { it.category to it.id },
            following = following.distinctBy { it.category to it.id },
            novelRecommended = novelRecommended.distinctBy { it.category to it.id },
            novelFollowing = novelFollowing.distinctBy { it.category to it.id },
            pixivision = pixivision.distinctBy { it.id },
        )
    }
}

/** Keeps existing Pixivision editorial cards if a background refresh returns empty features. */
internal fun preservePixivisionIfEmpty(
    rawFeed: HomeFeed,
    fallbackPixivision: List<PixivisionSummary>,
): HomeFeed = if (rawFeed.pixivision.isEmpty() && fallbackPixivision.isNotEmpty()) {
    rawFeed.copy(pixivision = fallbackPixivision)
} else {
    rawFeed
}

/**
 * Returns a copy of [feed] with works marked `false` in [bookmarkedIllusts] / [bookmarkedNovels]
 * removed while maintaining per-batch artwork/novel counts, or `null` when nothing was pruned.
 */
internal fun pruneBookmarkFeed(
    feed: HomeBookmarkFeed,
    bookmarkedIllusts: Map<String, Boolean>,
    bookmarkedNovels: Map<String, Boolean>,
): HomeBookmarkFeed? {
    var pruned = false
    val keptArt = ArrayList<SearchItem>(feed.artworks.size)
    val keptNov = ArrayList<SearchItem>(feed.novels.size)
    val nextBatches = ArrayList<Pair<Int, Int>>(feed.batches.size + 1)
    var artCursor = 0
    var novCursor = 0
    for ((batchArtCount, batchNovCount) in feed.batches) {
        val artEnd = (artCursor + batchArtCount).coerceAtMost(feed.artworks.size)
        var keptBatchArt = 0
        for (i in artCursor until artEnd) {
            val item = feed.artworks[i]
            if (bookmarkedIllusts[item.id] == false) {
                pruned = true
            } else {
                keptArt.add(item)
                keptBatchArt++
            }
        }
        artCursor = artEnd

        val novEnd = (novCursor + batchNovCount).coerceAtMost(feed.novels.size)
        var keptBatchNov = 0
        for (i in novCursor until novEnd) {
            val item = feed.novels[i]
            if (bookmarkedNovels[item.id] == false) {
                pruned = true
            } else {
                keptNov.add(item)
                keptBatchNov++
            }
        }
        novCursor = novEnd

        if (keptBatchArt > 0 || keptBatchNov > 0) {
            nextBatches.add(keptBatchArt to keptBatchNov)
        }
    }
    var extraArt = 0
    for (i in artCursor until feed.artworks.size) {
        val item = feed.artworks[i]
        if (bookmarkedIllusts[item.id] == false) {
            pruned = true
        } else {
            keptArt.add(item)
            extraArt++
        }
    }
    var extraNov = 0
    for (i in novCursor until feed.novels.size) {
        val item = feed.novels[i]
        if (bookmarkedNovels[item.id] == false) {
            pruned = true
        } else {
            keptNov.add(item)
            extraNov++
        }
    }
    if (extraArt > 0 || extraNov > 0) {
        nextBatches.add(extraArt to extraNov)
    }
    return if (pruned) {
        feed.copy(artworks = keptArt, novels = keptNov, batches = nextBatches)
    } else {
        null
    }
}
