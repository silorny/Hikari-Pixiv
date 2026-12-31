/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.net

import java.util.concurrent.ConcurrentHashMap
import moe.huiguang.pixiv.data.model.PixivisionSummary
import moe.huiguang.pixiv.data.model.SearchItem

/** Result of refreshing ONLY the Home Recommend section without touching Ranking or Following. */
data class RecommendRefreshResult(
    val recommended: List<SearchItem>,
    val novelRecommended: List<SearchItem>,
    val pixivision: List<PixivisionSummary> = emptyList(),
)

/** One live home snapshot. Missing means not started; empty means exhausted. Never persisted. */
class HomePaging {
    internal val paths = ConcurrentHashMap<String, String>()

    fun fork() = HomePaging().also { it.paths.putAll(paths) }

    fun clearRecommendations() {
        paths.keys.removeAll { it.startsWith("home_rec_") }
    }

    fun clearFollowing() {
        paths.keys.removeAll { it.startsWith("home_follow_") }
    }

    fun commitRecommendations(stage: HomePaging) {
        paths.putAll(stage.paths.filterKeys { it.startsWith("home_rec_") })
    }

    fun commitFollowing(stage: HomePaging) {
        paths.putAll(stage.paths.filterKeys { it.startsWith("home_follow_") })
    }
}

/**
 * Interleaves recommended [mangas] into [illusts] (1 manga after every [stride] illusts),
 * deduplicating by `(category, id)` so the combined Home Recommended feed always carries manga.
 */
internal fun interleaveRecommendedStreams(
    illusts: List<SearchItem>,
    mangas: List<SearchItem>,
    stride: Int = 3,
): List<SearchItem> {
    if (mangas.isEmpty()) return illusts.distinctBy { it.category to it.id }
    if (illusts.isEmpty()) return mangas.distinctBy { it.category to it.id }
    val seen = HashSet<String>(illusts.size + mangas.size)
    val cleanIllusts = illusts.filter { seen.add(it.id) }
    val cleanMangas = mangas.filter { seen.add(it.id) }
    val step = stride.coerceAtLeast(1)
    val out = ArrayList<SearchItem>(cleanIllusts.size + cleanMangas.size)
    var mIdx = 0
    for (i in cleanIllusts.indices) {
        out.add(cleanIllusts[i])
        if ((i + 1) % step == 0 && mIdx < cleanMangas.size) {
            out.add(cleanMangas[mIdx++])
        }
    }
    while (mIdx < cleanMangas.size) {
        out.add(cleanMangas[mIdx++])
    }
    return out
}

/**
 * Interleaves Web R-18 recommendations into App API SFW recommendations (1 R-18 after every
 * [stride] SFW items), deduplicating by `(category, id)` with SFW taking precedence on overlap.
 */
internal fun interleaveR18Recommended(
    sfw: List<SearchItem>,
    r18: List<SearchItem>,
    stride: Int = 2,
): List<SearchItem> {
    if (r18.isEmpty()) return sfw.distinctBy { it.category to it.id }
    if (sfw.isEmpty()) return r18.distinctBy { it.category to it.id }
    val seen = HashSet<Pair<moe.huiguang.pixiv.data.model.SearchCategory, String>>(sfw.size + r18.size)
    val cleanSfw = sfw.filter { seen.add(it.category to it.id) }
    val cleanR18 = r18.filter { seen.add(it.category to it.id) }
    val step = stride.coerceAtLeast(1)
    val out = ArrayList<SearchItem>(cleanSfw.size + cleanR18.size)
    var rIdx = 0
    for (i in cleanSfw.indices) {
        out.add(cleanSfw[i])
        if ((i + 1) % step == 0 && rIdx < cleanR18.size) {
            out.add(cleanR18[rIdx++])
        }
    }
    while (rIdx < cleanR18.size) {
        out.add(cleanR18[rIdx++])
    }
    return out
}
