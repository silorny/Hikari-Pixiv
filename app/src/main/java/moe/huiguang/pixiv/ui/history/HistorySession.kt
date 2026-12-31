/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.history

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import moe.huiguang.pixiv.data.model.HistoryEntry

/** One PageActivity owns the display order until it finishes, including across rotation. */
internal class HistorySession(
    initial: List<HistoryEntry>,
    private var accountId: String? = null,
) : ViewModel() {
    var entries by mutableStateOf(initial)
        private set

    /** Only an account change needs to reset the scroll position. */
    fun sync(latest: List<HistoryEntry>, userId: String? = null, includeNew: Boolean = false): Boolean {
        if (accountId != userId) {
            accountId = userId
            entries = latest
            return true
        }
        if (entries === latest) return false

        // Sorting and date headers both use `at`. Keep the original dates and relative
        // order even when the store moves a revisited work to the front.
        val remaining = latest.associateByTo(linkedMapOf()) { it.kind to it.pid }
        val existing = entries.mapNotNull { row ->
            val current = remaining.remove(row.kind to row.pid) ?: return@mapNotNull null
            if (current.at == row.at) current else current.copy(at = row.at)
        }
        entries = when {
            // The last original item was deleted or evicted. No return target remains.
            existing.isEmpty() -> latest
            includeNew -> remaining.values + existing
            else -> existing
        }
        return false
    }
}
