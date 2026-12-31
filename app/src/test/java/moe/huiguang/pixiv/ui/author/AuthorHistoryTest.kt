/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.author

import moe.huiguang.pixiv.data.model.HistoryEntry
import moe.huiguang.pixiv.data.model.UserProfile
import moe.huiguang.pixiv.data.store.InMemoryKeyValueStore
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.nav.Route
import moe.huiguang.pixiv.nav.RouteCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthorHistoryTest {
    private val store = SettingsStore(InMemoryKeyValueStore())
    private val user = UserProfile(
        id = "42",
        name = "Author",
        avatarUrl = "",
        comment = "",
        following = 0,
        mypixivCount = 0,
        premium = false,
        webpage = null,
    )

    @Test
    fun commentVisitSurvivesRouteRestoreWithoutSuppressingLaterRegularVisits() {
        val commentRoute = Route.Author(user.id, fromComments = true)
        val restored = RouteCodec.decode(RouteCodec.encode(commentRoute)) as Route.Author
        store.recordAuthorVisit(user, restored.fromComments)
        assertTrue(store.current.history.isEmpty())

        val regular = RouteCodec.decode("author|42") as Route.Author
        store.recordAuthorVisit(user, regular.fromComments)
        assertEquals(HistoryEntry.KIND_AUTHOR, store.current.history.single().kind)
        assertEquals(user.id, store.current.history.single().pid)
    }

    @Test
    fun commentVisitAndRetryLeaveExistingAuthorTimeDetailsAndOrderUntouched() {
        store.recordAuthorVisit(user, fromComments = false)
        store.recordAuthorVisit(user.copy(id = "43"), fromComments = false)
        val before = store.current.history.toList()
        val updated = user.copy(name = "New name", avatarUrl = "new-avatar")
        repeat(2) { store.recordAuthorVisit(updated, fromComments = true) }
        assertEquals(before, store.current.history)

        store.recordAuthorVisit(updated, fromComments = false)
        assertEquals(listOf("42", "43"), store.current.history.map { it.pid })
        assertEquals(updated.name, store.current.history.first().title)
    }
}
