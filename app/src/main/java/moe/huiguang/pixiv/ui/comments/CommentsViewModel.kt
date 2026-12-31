/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.comments

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.COMMENT_TEXT_LIMIT
import moe.huiguang.pixiv.data.model.CommentEmoji
import moe.huiguang.pixiv.data.model.CommentPage
import moe.huiguang.pixiv.data.model.CommentStamp
import moe.huiguang.pixiv.data.model.CommentWriteResult
import moe.huiguang.pixiv.data.model.PixivComment
import moe.huiguang.pixiv.data.net.PixivException
import moe.huiguang.pixiv.data.net.isTimeoutThrowable
import java.time.Instant
import java.time.OffsetDateTime

internal data class CommentList(
    val items: List<PixivComment> = emptyList(),
    val next: String? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val refreshing: Boolean = false,
    val total: Int? = null,
    val autoLoad: Boolean = true,
)

internal data class CommentTarget(val rootId: String, val id: String, val name: String, val deleted: Boolean = false) {
    val listId get() = rootId.takeUnless { it == id }
}

internal sealed interface CommentConfirmation {
    data class Delete(val target: CommentTarget) : CommentConfirmation
    data class Resend(val text: String, val parent: String?, val stampId: Int?) : CommentConfirmation
}

internal data class CommentNotice(val label: Int, val seconds: Long? = null)

internal data class CommentsState(
    val account: String? = null,
    val loginRequired: Boolean = false,
    val commentsDisabled: Boolean = false,
    val main: CommentList = CommentList(),
    val replies: Map<String, CommentList> = emptyMap(),
    val expanded: Set<String> = emptySet(),
    val draft: TextFieldState = TextFieldState(),
    val stamp: CommentStamp? = null,
    val stamps: List<CommentStamp>? = null,
    val stampsFailed: Boolean = false,
    val emojis: List<CommentEmoji>? = null,
    val emojiMap: Map<String, String> = emptyMap(),
    val emojisFailed: Boolean = false,
    val replyTo: CommentTarget? = null,
    val pendingReplyId: String? = null,
    val focusComposer: Boolean = false,
    val confirmation: CommentConfirmation? = null,
    val progress: Int? = null,
    val notice: CommentNotice? = null,
) {
    val busy get() = progress != null
    val canWrite get() = account != null && !loginRequired && !commentsDisabled && !busy && confirmation == null
    val canDeleteAction get() = account != null && !loginRequired && !busy && confirmation == null

    fun find(rootId: String, id: String): PixivComment? {
        val root = main.items.firstOrNull { it.id == rootId } ?: return null
        return if (rootId == id) root else replies[rootId]?.items?.firstOrNull { it.id == id }
    }

    fun owns(row: PixivComment) = row.isOwn && row.user.id == account

    fun list(parent: String?) = if (parent == null) main else replies[parent] ?: CommentList()

    fun withList(parent: String?, value: CommentList) =
        if (parent == null) copy(main = value) else copy(replies = replies + (parent to value))

    val minKnownTotal: Int
        get() = main.items.size + main.items.sumOf { root ->
            val loaded = replies[root.id]?.items.orEmpty().size
            if (loaded > 0) loaded else if (root.hasReplies) 1 else 0
        }

    val displayTotal: Int?
        get() = main.total?.let { maxOf(it, minKnownTotal) }
}

internal class CommentsViewModel(
    accounts: Flow<String?>,
    private val fetch: suspend (cursor: String?, parent: String?) -> CommentPage,
    scopeOverride: CoroutineScope? = null,
    private val post: suspend (text: String, parent: String?, account: String, stampId: Int?) -> CommentWriteResult =
        { _, _, _, _ -> CommentWriteResult.Failure(401) },
    private val delete: suspend (id: String, account: String) -> CommentWriteResult =
        { _, _ -> CommentWriteResult.Failure(401) },
    initialReplyId: String? = null,
    initialCompose: Boolean = false,
    private val initialCommentsDisabled: Boolean = false,
    private val fetchStamps: suspend () -> List<CommentStamp> = { emptyList() },
    private val fetchEmojis: suspend () -> List<CommentEmoji> = { emptyList() },
    private val initialTotalComments: Int? = null,
    private val fetchTotalCount: (suspend () -> Int?)? = null,
    private val initialEmojis: List<CommentEmoji>? = null,
    private val initialStamps: List<CommentStamp>? = null,
) : ViewModel() {
    private val scope = scopeOverride ?: viewModelScope
    private val state = MutableStateFlow(CommentsState())
    val uiState = state.asStateFlow()
    private val reads = mutableMapOf<String?, Job>()
    private val replySlots = Semaphore(3)
    private var write: Job? = null
    private var stampRead: Job? = null
    private var emojiRead: Job? = null
    private var totalRead: Job? = null
    private var usedInitialTotal = false
    private val uncertain = linkedSetOf<CommentConfirmation.Resend>()

    init {
        scope.launch {
            var firstAccount = true
            accounts.distinctUntilChanged().collect { id ->
                reads.values.forEach { it.cancel() }
                reads.clear()
                write?.cancel()
                stampRead?.cancel()
                emojiRead?.cancel()
                totalRead?.cancel()
                usedInitialTotal = false
                uncertain.clear()
                // Reserve the original destination even if a newer comment appears during navigation.
                val target = initialReplyId?.takeIf { firstAccount && id != null && !initialCommentsDisabled }
                val cachedEmojis = state.value.emojis ?: initialEmojis?.takeIf { it.isNotEmpty() }
                val cachedStamps = state.value.stamps ?: initialStamps?.takeIf { it.isNotEmpty() }
                state.value = CommentsState(
                    account = id,
                    loginRequired = id == null,
                    commentsDisabled = initialCommentsDisabled,
                    stamps = cachedStamps,
                    emojis = cachedEmojis,
                    emojiMap = cachedEmojis?.asSlugMap().orEmpty(),
                    pendingReplyId = target,
                    focusComposer = firstAccount && id != null && !initialCommentsDisabled && target == null && initialCompose,
                )
                firstAccount = false
                if (id != null) {
                    refresh()
                    if (cachedEmojis.isNullOrEmpty()) loadEmojis(silent = true)
                }
            }
        }
    }

    fun refresh() {
        if (state.value.busy) return
        if (state.value.account != null) state.update { it.copy(loginRequired = false) }
        load(null, reset = true)
    }

    fun resumeAfterLogin() {
        if (state.value.loginRequired && state.value.account != null) refresh()
    }

    fun more(parent: String? = null) {
        val list = state.value.list(parent)
        if (list.next != null && list.error == null) load(parent, reset = false)
    }

    fun retry(parent: String?) = load(parent, reset = state.value.list(parent).refreshing)

    fun ensureReplies(id: String) {
        val current = state.value
        if (id !in current.replies && current.main.items.any { it.id == id && it.hasReplies }) load(id, reset = true)
    }

    fun toggleReplies(id: String) {
        val current = state.value
        if (current.busy || current.main.items.none { it.id == id }) return
        val expanded = current.expanded
        state.value = current.copy(expanded = if (id in expanded) expanded - id else expanded + id)
        if (id !in current.replies) load(id, reset = true)
    }

    fun reply(rootId: String, id: String) {
        val current = state.value
        if (!current.canWrite) return
        val row = current.find(rootId, id) ?: return
        state.value = current.copy(replyTo = CommentTarget(rootId, id, row.user.name), pendingReplyId = null, focusComposer = true)
    }

    fun focusHandled() = state.update { it.copy(focusComposer = false) }

    fun loadStamps() {
        val current = state.value
        if (!current.canWrite || !current.stamps.isNullOrEmpty() || stampRead?.isActive == true) return
        state.value = current.copy(stamps = null, stampsFailed = false)
        stampRead = scope.launch {
            try {
                val loaded = fetchStamps()
                if (isActive) state.update { it.copy(stamps = loaded) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isActive) state.update {
                    it.copy(stampsFailed = true, loginRequired = it.loginRequired || (e as? PixivException)?.code == 401)
                }
            }
        }
    }

    fun selectStamp(stamp: CommentStamp?) {
        if (state.value.canWrite) state.update { it.copy(stamp = stamp) }
    }

    fun loadEmojis(silent: Boolean = false) {
        val current = state.value
        if (current.account == null || current.loginRequired || !current.emojis.isNullOrEmpty() || emojiRead?.isActive == true) {
            return
        }
        state.update { it.copy(emojis = null, emojisFailed = false) }
        emojiRead = scope.launch {
            try {
                val loaded = fetchEmojis()
                if (isActive) state.update { it.copy(emojis = loaded, emojiMap = loaded.asSlugMap(), emojisFailed = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isActive) state.update {
                    it.copy(
                        emojisFailed = true,
                        loginRequired = it.loginRequired || (!silent && (e as? PixivException)?.code == 401),
                    )
                }
            }
        }
    }

    fun cancelReply() {
        if (state.value.canWrite) state.update { it.copy(replyTo = null, pendingReplyId = null, focusComposer = false) }
    }

    fun requestDelete(rootId: String, id: String) {
        val current = state.value
        val row = current.find(rootId, id) ?: return
        if (!current.canDeleteAction || !current.owns(row)) return
        state.value = current.copy(confirmation = CommentConfirmation.Delete(CommentTarget(rootId, id, row.user.name)))
    }

    fun dismissConfirmation() = state.update { it.copy(confirmation = null) }

    fun confirm() {
        val current = state.value
        val pending = current.confirmation ?: return
        dismissConfirmation()
        when (pending) {
            is CommentConfirmation.Delete -> {
                val target = pending.target
                val row = current.find(target.rootId, target.id) ?: return
                if (current.owns(row)) performWrite(removal = target)
            }
            is CommentConfirmation.Resend -> {
                if (pending.text == current.draft.text.toString().trim() && pending.parent == current.replyTo?.id &&
                    pending.stampId == current.stamp?.id
                ) {
                    submit(confirmed = true)
                }
            }
        }
    }

    fun submit() = submit(confirmed = false)

    private fun submit(confirmed: Boolean) {
        val current = state.value
        val text = current.draft.text.toString().trim()
        if (!current.canWrite || (text.isEmpty() && current.stamp == null) ||
            text.codePointCount(0, text.length) > COMMENT_TEXT_LIMIT
        ) return
        val target = current.replyTo
        if (current.pendingReplyId != null || (target != null && (target.deleted || current.main.items.none { it.id == target.rootId }))) {
            state.value = current.copy(notice = CommentNotice(R.string.comments_no_target))
            return
        }
        val request = CommentConfirmation.Resend(text, target?.id, current.stamp?.id)
        if (!confirmed && request in uncertain) {
            state.value = current.copy(confirmation = request)
            return
        }
        performWrite(text = text)
    }

    fun dismissNotice() = state.update { it.copy(notice = null) }

    private fun performWrite(text: String = "", removal: CommentTarget? = null) {
        val start = state.value
        val account = start.account ?: return
        val allowed = if (removal != null) start.canDeleteAction else start.canWrite
        if (!allowed) return
        val target = start.replyTo
        val thread = if (removal != null) removal.listId else target?.rootId
        state.value = start.copy(
            progress = if (removal == null) R.string.comments_sending else R.string.comments_deleting,
            notice = null,
        )
        write = scope.launch {
            val result = try {
                if (removal == null) post(text, target?.id, account, start.stamp?.id) else delete(removal.id, account)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                CommentWriteResult.Unknown
            }
            if (!isActive || state.value.account != account) return@launch
            state.update { it.copy(progress = null) }
            when (result) {
                is CommentWriteResult.Success -> {
                    stopStaleReads(thread)
                    if (removal != null) {
                        removeRow(removal)
                    } else {
                        uncertain.remove(CommentConfirmation.Resend(text, target?.id, start.stamp?.id))
                        if (start.draft.text.toString().trim() == text) start.draft.clearText()
                        addRow(thread, result.comment)
                    }
                }
                CommentWriteResult.Unknown -> {
                    // Matching text alone is not proof of delivery. Never replay a POST on refresh.
                    if (removal == null) {
                        uncertain += CommentConfirmation.Resend(text, target?.id, start.stamp?.id)
                        if (uncertain.size > 16) uncertain.remove(uncertain.first())
                    }
                    val message = if (removal == null) R.string.comments_send_uncertain else R.string.comments_delete_uncertain
                    state.update { it.copy(notice = CommentNotice(message)) }
                    stopStaleReads(thread)
                    load(thread, reset = true)
                }
                is CommentWriteResult.RateLimited -> {
                    val notice = result.retryAfterSeconds?.takeIf { it > 0 }?.let { CommentNotice(R.string.comments_retry_after, it) }
                        ?: CommentNotice(R.string.comments_rate_limit)
                    state.update { it.copy(notice = notice) }
                }
                CommentWriteResult.Disabled -> {
                    state.update {
                        it.copy(
                            commentsDisabled = true,
                            replyTo = null,
                            pendingReplyId = null,
                            focusComposer = false,
                            stamp = null,
                            notice = CommentNotice(R.string.comments_disabled),
                        )
                    }
                }
                is CommentWriteResult.Failure -> {
                    val message = when (result.code) {
                        401 -> R.string.comments_login
                        403 -> R.string.comments_forbidden
                        429 -> R.string.comments_rate_limit
                        else -> R.string.comments_failed
                    }
                    state.update { it.copy(loginRequired = it.loginRequired || result.code == 401, notice = CommentNotice(message)) }
                }
            }
        }
    }

    private fun stopStaleReads(thread: String?) {
        // A root refresh can also discard an expanded reply list.
        for (id in setOf(null, thread)) {
            reads.remove(id)?.cancel()
            val list = state.value.list(id)
            if (list.loading) state.update { it.withList(id, list.copy(loading = false, refreshing = false)) }
        }
    }

    private fun addRow(thread: String?, comment: PixivComment?) {
        val current = state.value
        val list = current.list(thread)
        val known = comment != null && list.items.any { it.id == comment.id }
        val main = current.main.copy(
            items = current.main.items.map { if (it.id == thread) it.copy(hasReplies = true) else it },
            total = if (known) current.main.total else current.main.total?.plus(1),
        )
        val updated = current.copy(
            main = main,
            expanded = if (thread != null) current.expanded + thread else current.expanded,
            replyTo = null,
            stamp = null,
            focusComposer = false,
            notice = CommentNotice(R.string.comments_sent),
        )
        state.value = if (comment == null) updated else updated.withList(
            thread,
            updated.list(thread).copy(
                items = if (thread == null) {
                    listOf(comment) + list.items.filterNot { it.id == comment.id }
                } else {
                    sortRepliesChronologically(list.items.filterNot { it.id == comment.id } + comment)
                },
            ),
        )
        if (comment == null || (thread != null && thread !in current.replies) || (list.items.isEmpty() && list.total == null)) {
            load(thread, reset = true, confirmed = comment)
        }
    }

    private fun removeRow(target: CommentTarget) {
        val current = state.value
        val thread = target.listId
        val list = current.list(thread)
        val remaining = list.items.filterNot { it.id == target.id }
        val updated = current.withList(thread, list.copy(items = remaining))
        val rootDeleted = thread == null
        val rootRow = if (rootDeleted) current.main.items.firstOrNull { it.id == target.id } else null
        val loadedReplies = if (rootDeleted) current.replies[target.id]?.items.orEmpty() else emptyList()
        val removedCount = if (list.items.size == remaining.size) 0 else if (rootDeleted) 1 + loadedReplies.size else 1
        if (rootDeleted) reads.remove(target.id)?.cancel()
        state.value = updated.copy(
            main = updated.main.copy(
                items = updated.main.items.map {
                    if (it.id == thread && remaining.isEmpty() && list.next == null) it.copy(hasReplies = false) else it
                },
                total = if (removedCount == 0) updated.main.total else updated.main.total?.let { (it - removedCount).coerceAtLeast(0) },
            ),
            replies = if (rootDeleted) updated.replies - target.id else updated.replies,
            expanded = if (rootDeleted) updated.expanded - target.id else updated.expanded,
            // A reply draft must never silently turn into a top-level post.
            replyTo = updated.replyTo?.let {
                if (it.id != target.id && it.rootId != target.id) it
                else if (updated.draft.text.isBlank() && updated.stamp == null) null else it.copy(deleted = true)
            },
            notice = CommentNotice(R.string.comments_deleted),
        )
        // Refresh authoritative total when deleting a thread whose replies were not fully loaded.
        if (rootDeleted && rootRow?.hasReplies == true &&
            (current.replies[target.id] == null || current.replies[target.id]?.next != null) &&
            fetchTotalCount != null
        ) {
            val expectedAccount = current.account
            totalRead?.cancel()
            totalRead = scope.launch {
                val authoritative = try {
                    fetchTotalCount()
                } catch (c: CancellationException) {
                    throw c
                } catch (_: Exception) {
                    null
                }
                if (isActive && authoritative != null && state.value.account == expectedAccount) {
                    state.update { it.copy(main = it.main.copy(total = authoritative)) }
                }
            }
        }
        // Offset cursors move back after a deletion; using the old one could skip a comment.
        if (list.next != null) load(thread, reset = true, removedId = target.id)
    }

    private fun load(parent: String?, reset: Boolean, confirmed: PixivComment? = null, removedId: String? = null) {
        val current = state.value
        val list = current.list(parent)
        if (current.account == null || current.loginRequired || list.loading || current.busy) return
        val cursor = if (reset) null else list.next ?: return
        state.update { it.withList(parent, list.copy(loading = true, error = null, refreshing = reset)) }
        reads[parent] = scope.launch {
            try {
                val page = if (parent == null) fetch(cursor, null) else replySlots.withPermit { fetch(cursor, parent) }
                if (!isActive) return@launch
                // The first GET after a successful mutation can still be one revision behind.
                val prefix = if (reset) listOfNotNull(confirmed) else list.items
                val merged = (prefix + page.comments).filterNot { it.id == removedId }.distinctBy { it.id }
                val items = if (parent == null) merged else sortRepliesChronologically(merged)
                val resolvedTotal = if (parent == null && reset) {
                    val minImplied = items.size + items.count { it.hasReplies }
                    val pageTotal = page.total
                    val needsAuthoritative = pageTotal == null || (page.nextCursor == null && pageTotal < minImplied)
                    if (!needsAuthoritative) {
                        pageTotal
                    } else if (!usedInitialTotal && initialTotalComments != null && initialTotalComments >= minImplied) {
                        usedInitialTotal = true
                        initialTotalComments
                    } else {
                        val fetchedTotal = if (fetchTotalCount != null) {
                            try {
                                fetchTotalCount()
                            } catch (c: CancellationException) {
                                throw c
                            } catch (_: Exception) {
                                null
                            }
                        } else {
                            null
                        }?.takeIf { it >= minImplied }
                        fetchedTotal ?: pageTotal ?: list.total.takeUnless { reset }
                    }
                } else {
                    page.total ?: list.total.takeUnless { reset }
                }
                val result = CommentList(
                    items = items,
                    next = page.nextCursor?.takeUnless { it == cursor },
                    total = resolvedTotal,
                    autoLoad = reset || items.size > list.items.size,
                )
                if (parent == null && reset) {
                    reads.keys.filterNotNull().forEach { reads.remove(it)?.cancel() }
                    state.update {
                        val disabled = page.commentsDisabled || initialCommentsDisabled
                        val fresh = it.copy(
                            main = result,
                            replies = emptyMap(),
                            expanded = emptySet(),
                            commentsDisabled = disabled,
                            replyTo = if (disabled) null else it.replyTo,
                            pendingReplyId = if (disabled) null else it.pendingReplyId,
                            focusComposer = if (disabled) false else it.focusComposer,
                            stamp = if (disabled) null else it.stamp,
                        )
                        if (disabled) return@update fresh
                        val id = it.pendingReplyId ?: return@update fresh
                        val row = items.firstOrNull { item -> item.id == id }
                        fresh.copy(
                            pendingReplyId = null,
                            replyTo = CommentTarget(id, id, row?.user?.name.orEmpty(), deleted = row == null),
                            focusComposer = row != null,
                            notice = if (row == null) CommentNotice(R.string.comments_no_target) else null,
                        )
                    }
                } else {
                    state.update { it.withList(parent, result) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isActive) return@launch
                val code = (e as? PixivException)?.code
                val marker = when {
                    code == 429 -> "429"
                    isTimeoutThrowable(e) -> "timeout"
                    else -> ""
                }
                state.update {
                    it.withList(parent, list.copy(loading = false, error = marker, refreshing = reset))
                        .copy(loginRequired = it.loginRequired || code == 401)
                }
            }
        }
    }
}

private fun parseCommentTimestamp(raw: String): Long? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    return runCatching { OffsetDateTime.parse(trimmed).toInstant().toEpochMilli() }.getOrNull()
        ?: runCatching { Instant.parse(trimmed).toEpochMilli() }.getOrNull()
}

internal fun sortRepliesChronologically(items: List<PixivComment>): List<PixivComment> =
    items.sortedWith(
        compareBy<PixivComment>(
            { parseCommentTimestamp(it.date) ?: Long.MAX_VALUE },
            { it.id.toLongOrNull() ?: Long.MAX_VALUE },
        ),
    )
