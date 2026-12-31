/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomePagingTest {

    @Test
    fun `HomePaging clears recommend and following cursors independently`() {
        val paging = HomePaging()
        paging.paths["home_rec_illust"] = "/rec/i?p=2"
        paging.paths["home_rec_manga"] = "/rec/m?p=2"
        paging.paths["home_rec_novel"] = "/rec/n?p=2"
        paging.paths["home_follow_illust"] = "/follow/i?p=2"
        paging.paths["home_follow_novel"] = "/follow/n?p=2"

        paging.clearRecommendations()
        assertTrue(paging.paths.keys.none { it.startsWith("home_rec_") })
        assertEquals("/follow/i?p=2", paging.paths["home_follow_illust"])
        assertEquals("/follow/n?p=2", paging.paths["home_follow_novel"])

        val recStage = HomePaging()
        recStage.paths["home_rec_illust"] = "/rec/i?p=fresh"
        paging.commitRecommendations(recStage)
        assertEquals("/rec/i?p=fresh", paging.paths["home_rec_illust"])

        paging.clearFollowing()
        assertTrue(paging.paths.keys.none { it.startsWith("home_follow_") })
        assertEquals("/rec/i?p=fresh", paging.paths["home_rec_illust"])

        val followStage = HomePaging()
        followStage.paths["home_follow_illust"] = "/follow/i?p=fresh"
        paging.commitFollowing(followStage)
        assertEquals("/follow/i?p=fresh", paging.paths["home_follow_illust"])
        assertEquals("/rec/i?p=fresh", paging.paths["home_rec_illust"])
    }
}
