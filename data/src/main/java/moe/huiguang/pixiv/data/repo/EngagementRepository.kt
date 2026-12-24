/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.repo

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.net.PixivException
import moe.huiguang.pixiv.data.store.FavoriteEntry
import moe.huiguang.pixiv.data.store.FavoriteStore
import java.util.concurrent.ConcurrentHashMap

enum class EngagementKind { FOLLOW, ILLUST, NOVEL }

sealed interface EngagementEvent {
    val kind: EngagementKind
    val id: String

    data class Succeeded(
        override val kind: EngagementKind,
        override val id: String,
        val active: Boolean,
        val userId: String = "",
        val fromAutoDownload: Boolean = false,
    ) : EngagementEvent

    data class Failed(
        override val kind: EngagementKind,
        override val id: String,
        val reason: String? = null,
    ) : EngagementEvent
}

/**
 * Single write gateway for author follows and work bookmarks.
 *
 * Uses optimistic UI updates backed by a serial rate-limited queue:
 *  - Rapid taps on the same target coalesce to the latest desired state.
 *  - Writes are spaced by [minGapMs] and back off on HTTP 429.
 *  - Failures roll back the optimistic state and emit an [EngagementEvent.Failed].
 */
class EngagementRepository(
    private val api: PixivApi,
    private val favorites: FavoriteStore,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val minGapMs: Long = DEFAULT_MIN_GAP_MS,
    private val cooldownMs: Long = DEFAULT_COOLDOWN_MS,
    private val defaultPrivateFollowProvider: () -> Boolean = { false },
    private val defaultPrivateBookmarkProvider: () -> Boolean = { false },
    private val accountIdProvider: () -> String? = { null },
) {

    private data class WriteTask(
        val key: String,
        val kind: EngagementKind,
        val id: String,
        val previousState: Boolean,
        val targetState: Boolean,
        val entry: FavoriteEntry? = null,
        val epoch: Long = 0L,
        val fromAutoDownload: Boolean = false,
        val privateOnly: Boolean? = null,
        val previousPrivate: Boolean? = null,
    )

    private val _followedAuthors = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val followedAuthors: StateFlow<Map<String, Boolean>> = _followedAuthors.asStateFlow()

    private val _followedPrivate = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val followedPrivate: StateFlow<Map<String, Boolean>> = _followedPrivate.asStateFlow()
    private class PrivateIndex {
        val mutex = Mutex()
        val ids = mutableSetOf<String>()
        var offset = 0
        var complete = false
    }
    @Volatile private var privateIndex = PrivateIndex()

    private val _bookmarkedIllusts = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val bookmarkedIllusts: StateFlow<Map<String, Boolean>> = _bookmarkedIllusts.asStateFlow()

    private val _bookmarkedIllustPrivate = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val bookmarkedIllustPrivate: StateFlow<Map<String, Boolean>> = _bookmarkedIllustPrivate.asStateFlow()

    private val _bookmarkedNovels = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val bookmarkedNovels: StateFlow<Map<String, Boolean>> = _bookmarkedNovels.asStateFlow()

    private val _bookmarkedNovelPrivate = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val bookmarkedNovelPrivate: StateFlow<Map<String, Boolean>> = _bookmarkedNovelPrivate.asStateFlow()

    private val _bookmarkAddRevision = MutableStateFlow(0L)
    val bookmarkAddRevision: StateFlow<Long> = _bookmarkAddRevision.asStateFlow()

    private val _events = MutableSharedFlow<EngagementEvent>(extraBufferCapacity = 32)
    val events: SharedFlow<EngagementEvent> = _events.asSharedFlow()

    private val bookmarkIds = ConcurrentHashMap<String, String>()
    private val queueMutex = Mutex()
    private val pendingQueue = ArrayDeque<WriteTask>()
    private val activeKeys = ConcurrentHashMap.newKeySet<String>()
    private val signal = Channel<Unit>(Channel.CONFLATED)

    @Volatile
    private var lastRequestAtMs = 0L

    @Volatile
    private var cooldownUntilMs = 0L

    @Volatile
    private var sessionEpoch = 0L

    init {
        scope.launch { processLoop() }
    }

    fun isFollowed(userId: String): Boolean =
        _followedAuthors.value[userId] ?: false

    fun followPrivacyOf(userId: String): Boolean? =
        _followedPrivate.value[userId]

    fun isBookmarked(id: String, novel: Boolean): Boolean =
        if (novel) _bookmarkedNovels.value[id] == true else _bookmarkedIllusts.value[id] == true

    fun bookmarkPrivacyOf(id: String, novel: Boolean): Boolean? =
        if (novel) _bookmarkedNovelPrivate.value[id] else _bookmarkedIllustPrivate.value[id]

    fun bookmarkIdOf(id: String, novel: Boolean): String? =
        bookmarkIds[bookmarkKey(id, novel)]

    fun syncFollow(userId: String, followed: Boolean, isPrivate: Boolean? = null) {
        if (userId.isEmpty()) return
        val key = "follow:$userId"
        if (key in activeKeys) return
        _followedAuthors.update { it + (userId to followed) }
        updateFollowPrivateState(userId, if (followed) isPrivate else null, remove = !followed)
        favorites.setFollowed(userId, followed)
        if (followed && isPrivate == null && followPrivacyOf(userId) == null) {
            val owner = accountIdProvider() ?: return
            val index = privateIndex
            scope.launch { resolvePrivacy(owner, userId, index) }
        }
    }

    /** Only the signed-in user's own list is evidence about our relationship with a creator. */
    @Synchronized
    fun syncFollowingPage(owner: String, ids: List<String>, isPrivate: Boolean) {
        if (owner.isBlank() || owner != accountIdProvider()) return
        val visible = ids.filter { it.isNotBlank() && "follow:$it" !in activeKeys }
        _followedPrivate.update { it + visible.associateWith { isPrivate } }
        _followedAuthors.update { it + visible.associateWith { true } }
    }

    /** Profile responses only carry isFollowed. Resolve missing visibility off the UI path,
     * sharing the cursor across visits and stopping as soon as this creator is found. */
    private suspend fun resolvePrivacy(owner: String, id: String, index: PrivateIndex) {
        fun current() = index === privateIndex && owner == accountIdProvider() &&
            isFollowed(id) && followPrivacyOf(id) == null && "follow:$id" !in activeKeys
        index.mutex.withLock {
            while (current() && !index.complete && id !in index.ids) {
                val page = try {
                    api.userFollowing(owner, offset = index.offset, limit = 30, privateOnly = true)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    return
                }
                if (!current()) return
                val fresh = index.ids.addAll(page.map { it.userId })
                index.offset += page.size
                index.complete = !fresh || page.size < 30
                if (!index.complete && id !in index.ids) delay(250)
            }
            synchronized(this) {
                if (current()) _followedPrivate.update { known ->
                    if (id in known) known else known + (id to (id in index.ids))
                }
            }
        }
    }

    fun syncBookmark(
        id: String,
        novel: Boolean,
        bookmarkId: String?,
        entry: FavoriteEntry? = null,
        isPrivate: Boolean? = null,
    ) {
        if (id.isEmpty()) return
        val key = bookmarkKey(id, novel)
        if (key in activeKeys) return
        val active = !bookmarkId.isNullOrEmpty()
        if (!bookmarkId.isNullOrEmpty()) {
            bookmarkIds[key] = bookmarkId
        } else {
            bookmarkIds.remove(key)
        }
        updateBookmarkState(id, novel, active)
        updateBookmarkPrivateState(id, novel, if (active) isPrivate else null, remove = !active)
        if (entry != null) {
            favorites.setBookmarked(entry, active)
        }
    }

    fun toggleFollow(userId: String) {
        if (userId.isEmpty()) return
        val current = isFollowed(userId)
        val target = !current
        setFollowState(
            userId = userId,
            previous = current,
            target = target,
            privateOnly = if (target) defaultPrivateFollowProvider() else null,
        )
    }

    /** Follows [userId] or updates an existing follow between public and private ("悄悄关注"). */
    fun followWithVisibility(userId: String, makePrivate: Boolean) {
        if (userId.isEmpty()) return
        val current = isFollowed(userId)
        setFollowState(
            userId = userId,
            previous = current,
            target = true,
            privateOnly = makePrivate,
        )
    }

    /** Idempotently follows [userId] without toggling off an existing follow. */
    fun ensureFollowed(userId: String) {
        if (userId.isEmpty() || isFollowed(userId)) return
        setFollowState(
            userId = userId,
            previous = false,
            target = true,
            privateOnly = defaultPrivateFollowProvider(),
        )
    }

    private fun setFollowState(
        userId: String,
        previous: Boolean,
        target: Boolean,
        privateOnly: Boolean?,
    ) {
        val key = "follow:$userId"
        val previousPrivate = followPrivacyOf(userId)
        _followedAuthors.update { it + (userId to target) }
        updateFollowPrivateState(userId, if (target) privateOnly else null, remove = !target)
        favorites.setFollowed(userId, target)
        enqueue(
            WriteTask(
                key = key,
                kind = EngagementKind.FOLLOW,
                id = userId,
                previousState = previous,
                targetState = target,
                epoch = sessionEpoch,
                privateOnly = privateOnly,
                previousPrivate = previousPrivate,
            ),
        )
    }

    fun toggleBookmark(entry: FavoriteEntry, fallbackBookmarked: Boolean = false) {
        val novel = entry.kind == "novel"
        val current = if (novel) {
            _bookmarkedNovels.value[entry.id]
        } else {
            _bookmarkedIllusts.value[entry.id]
        } ?: fallbackBookmarked
        val target = !current
        setBookmarkState(
            entry = entry,
            previous = current,
            target = target,
            privateOnly = if (target) defaultPrivateBookmarkProvider() else null,
            fromAutoDownload = false,
        )
    }

    /** Bookmarks [entry] or updates an existing bookmark between public and private ("非公开收藏"). */
    fun bookmarkWithVisibility(entry: FavoriteEntry, makePrivate: Boolean) {
        if (entry.id.isEmpty()) return
        val novel = entry.kind == "novel"
        val current = isBookmarked(entry.id, novel)
        setBookmarkState(
            entry = entry,
            previous = current,
            target = true,
            privateOnly = makePrivate,
            fromAutoDownload = false,
        )
    }

    /** Idempotently bookmarks [entry] during automated download-to-bookmark flows. */
    fun ensureBookmarked(entry: FavoriteEntry, fromAutoDownload: Boolean = false) {
        val novel = entry.kind == "novel"
        if (entry.id.isEmpty() || isBookmarked(entry.id, novel)) return
        setBookmarkState(
            entry = entry,
            previous = false,
            target = true,
            privateOnly = defaultPrivateBookmarkProvider(),
            fromAutoDownload = fromAutoDownload,
        )
    }

    private fun setBookmarkState(
        entry: FavoriteEntry,
        previous: Boolean,
        target: Boolean,
        privateOnly: Boolean?,
        fromAutoDownload: Boolean,
    ) {
        val novel = entry.kind == "novel"
        val key = bookmarkKey(entry.id, novel)
        val previousPrivate = bookmarkPrivacyOf(entry.id, novel)
        updateBookmarkState(entry.id, novel, target)
        updateBookmarkPrivateState(entry.id, novel, if (target) privateOnly else null, remove = !target)
        favorites.setBookmarked(entry, target)
        enqueue(
            WriteTask(
                key = key,
                kind = if (novel) EngagementKind.NOVEL else EngagementKind.ILLUST,
                id = entry.id,
                previousState = previous,
                targetState = target,
                entry = entry,
                epoch = sessionEpoch,
                fromAutoDownload = fromAutoDownload,
                privateOnly = privateOnly,
                previousPrivate = previousPrivate,
            ),
        )
    }

    @Synchronized
    fun clear() {
        sessionEpoch++
        privateIndex = PrivateIndex()
        _followedAuthors.value = emptyMap()
        _followedPrivate.value = emptyMap()
        _bookmarkedIllusts.value = emptyMap()
        _bookmarkedIllustPrivate.value = emptyMap()
        _bookmarkedNovels.value = emptyMap()
        _bookmarkedNovelPrivate.value = emptyMap()
        _bookmarkAddRevision.value = 0L
        bookmarkIds.clear()
        activeKeys.clear()
        api.clearCsrfCache()
        scope.launch {
            queueMutex.withLock {
                pendingQueue.clear()
            }
        }
    }

    private fun enqueue(task: WriteTask) {
        activeKeys.add(task.key)
        scope.launch {
            queueMutex.withLock {
                pendingQueue.removeAll { it.key == task.key }
                pendingQueue.addLast(task)
            }
            signal.trySend(Unit)
        }
    }

    private suspend fun processLoop() {
        for (ignored in signal) {
            while (true) {
                val task = queueMutex.withLock {
                    if (pendingQueue.isEmpty()) null else pendingQueue.removeFirst()
                } ?: break

                val now = System.currentTimeMillis()
                val cooldownWait = cooldownUntilMs - now
                if (cooldownWait > 0) delay(cooldownWait)

                val gapWait = (lastRequestAtMs + minGapMs) - System.currentTimeMillis()
                if (gapWait > 0) delay(gapWait)

                lastRequestAtMs = System.currentTimeMillis()
                executeTask(task)
            }
        }
    }

    private suspend fun executeTask(task: WriteTask) {
        if (task.epoch != sessionEpoch) {
            activeKeys.remove(task.key)
            return
        }
        var succeeded = false
        var errorReason: String? = null
        try {
            when (task.kind) {
                EngagementKind.FOLLOW -> {
                    succeeded = if (task.targetState) {
                        val makePrivate = task.privateOnly ?: defaultPrivateFollowProvider()
                        api.followUser(task.id, privateOnly = makePrivate)
                    } else {
                        api.unfollowUser(task.id)
                    }
                }

                EngagementKind.ILLUST, EngagementKind.NOVEL -> {
                    val novel = task.kind == EngagementKind.NOVEL
                    val bKey = bookmarkKey(task.id, novel)
                    if (task.targetState) {
                        val makePrivate = task.privateOnly ?: defaultPrivateBookmarkProvider()
                        if (!task.previousState) {
                            val newId = api.addBookmark(
                                id = task.id,
                                novel = novel,
                                privateOnly = makePrivate,
                            )
                            if (newId != null) {
                                if (task.epoch == sessionEpoch) {
                                    bookmarkIds[bKey] = newId
                                }
                                succeeded = true
                            }
                        } else {
                            succeeded = api.setBookmarkVisibility(
                                id = task.id,
                                novel = novel,
                                bookmarkId = bookmarkIds[bKey],
                                makePrivate = makePrivate,
                                userId = task.entry?.userId?.takeIf { it.isNotEmpty() },
                            )
                        }
                    } else {
                        val ok = api.removeBookmark(task.id, bookmarkIds[bKey], novel = novel)
                        if (ok) {
                            bookmarkIds.remove(bKey)
                            succeeded = true
                        }
                    }
                }
            }
        } catch (e: PixivException) {
            if (e.code == 429) {
                cooldownUntilMs = System.currentTimeMillis() + cooldownMs
            }
            errorReason = e.message
        } catch (e: Exception) {
            errorReason = e.message
        }

        if (task.epoch != sessionEpoch) {
            activeKeys.remove(task.key)
            return
        }
        val superseded = queueMutex.withLock {
            pendingQueue.any { it.key == task.key }
        }
        if (!superseded) {
            activeKeys.remove(task.key)
            if (succeeded) {
                if ((task.kind == EngagementKind.ILLUST || task.kind == EngagementKind.NOVEL) &&
                    task.targetState &&
                    !task.previousState
                ) {
                    _bookmarkAddRevision.update { it + 1L }
                }
                _events.tryEmit(
                    EngagementEvent.Succeeded(
                        kind = task.kind,
                        id = task.id,
                        active = task.targetState,
                        userId = task.entry?.userId.orEmpty(),
                        fromAutoDownload = task.fromAutoDownload,
                    ),
                )
            } else {
                rollback(task)
                _events.tryEmit(EngagementEvent.Failed(task.kind, task.id, errorReason))
            }
        }
    }

    private fun rollback(task: WriteTask) {
        when (task.kind) {
            EngagementKind.FOLLOW -> {
                _followedAuthors.update { it + (task.id to task.previousState) }
                updateFollowPrivateState(
                    userId = task.id,
                    isPrivate = if (task.previousState) task.previousPrivate else null,
                    remove = !task.previousState || task.previousPrivate == null,
                )
                favorites.setFollowed(task.id, task.previousState)
            }

            EngagementKind.ILLUST, EngagementKind.NOVEL -> {
                val novel = task.kind == EngagementKind.NOVEL
                updateBookmarkState(task.id, novel, task.previousState)
                updateBookmarkPrivateState(
                    id = task.id,
                    novel = novel,
                    isPrivate = if (task.previousState) task.previousPrivate else null,
                    remove = !task.previousState || task.previousPrivate == null,
                )
                task.entry?.let { favorites.setBookmarked(it, task.previousState) }
            }
        }
    }

    private fun updateFollowPrivateState(userId: String, isPrivate: Boolean?, remove: Boolean) {
        _followedPrivate.update { map ->
            when {
                remove -> map - userId
                isPrivate != null -> map + (userId to isPrivate)
                else -> map
            }
        }
    }

    private fun updateBookmarkPrivateState(
        id: String,
        novel: Boolean,
        isPrivate: Boolean?,
        remove: Boolean,
    ) {
        val target = if (novel) _bookmarkedNovelPrivate else _bookmarkedIllustPrivate
        target.update { map ->
            when {
                remove -> map - id
                isPrivate != null -> map + (id to isPrivate)
                else -> map
            }
        }
    }

    private fun updateBookmarkState(id: String, novel: Boolean, active: Boolean) {
        if (novel) {
            _bookmarkedNovels.update { it + (id to active) }
        } else {
            _bookmarkedIllusts.update { it + (id to active) }
        }
    }

    private fun bookmarkKey(id: String, novel: Boolean): String =
        if (novel) "novel:$id" else "illust:$id"

    companion object {
        const val DEFAULT_MIN_GAP_MS = 1800L
        const val DEFAULT_COOLDOWN_MS = 15_000L
    }
}
