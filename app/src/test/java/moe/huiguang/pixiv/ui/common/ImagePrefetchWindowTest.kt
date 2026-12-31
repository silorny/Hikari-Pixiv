/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.common

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import moe.huiguang.pixiv.data.model.IllustPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImagePrefetchWindowTest {
    private val pages = List(80) { IllustPage("preview$it", "remote$it", 800, 1200) }

    @Test
    fun `only bounded previews match card crop in either direction`() = runBlocking {
        val sizes = listOf(4200 to 1200, 600 to 1200, 600 to 600, 1200 to 4200, 0 to 600)
        val starts = mutableListOf<Pair<String, Boolean>>()
        val window = ImagePrefetchWindow(this, 2) { url, crop -> starts.add(url to crop) }
        for (reverse in listOf(false, true)) {
            val targets = waterfallPrefetchTargets(
                3..3, headerCount = 1, itemCount = sizes.size, ahead = 2, backtracking = reverse,
                cropAt = { i -> canCropWaterfallPreview(sizes[i].first, sizes[i].second) },
            ) { "url$it" }
            window.update(targets, 0L)
            yield()
        }
        assertEquals(listOf("url3" to false, "url4" to false, "url1" to true, "url0" to false), starts)
    }

    @Test
    fun `dragging across six intermediate positions and reversing only starts the two settled windows`() = runBlocking {
        val path = listOf(10, 20, 30, 40, 50, 60, 50, 40)
        suspend fun replay(ahead: Int, pauseDuringDrag: Boolean): List<String> {
            val starts = mutableListOf<String>()
            val window = ImagePrefetchWindow(this, 3) { url, _ -> starts.add(url) }
            for ((step, page) in path.withIndex()) {
                val settled = !pauseDuringDrag || step == 0 || step == path.lastIndex
                window.update(adjacentPagePrefetchTargets(pages, page, ahead, settled), 0L)
                yield()
            }
            return starts
        }

        // Count speculative loader starts only. No timers, HTTP or cache assumptions.
        assertEquals(24, replay(ahead = 2, pauseDuringDrag = false).size)
        assertEquals(
            listOf("remote9", "remote11", "remote12", "remote39", "remote41", "remote42"),
            replay(ahead = 2, pauseDuringDrag = true),
        )
        assertEquals(32, replay(ahead = 3, pauseDuringDrag = false).size)
        assertEquals(8, replay(ahead = 3, pauseDuringDrag = true).size)
    }

    @Test
    fun `strip jump waits for layout and avoids visible pages when it settles`() = runBlocking {
        val starts = mutableListOf<String>()
        val window = ImagePrefetchWindow(this, 3) { url, _ -> starts.add(url) }
        for (range in listOf(IntRange.EMPTY, 7..9, 12..13)) {
            window.update(adjacentPagePrefetchTargets(pages, 30, 3, settled = true, stripRange = range), 0L)
            yield()
        }
        assertTrue(starts.isEmpty())
        window.update(adjacentPagePrefetchTargets(pages, 30, 3, settled = true, stripRange = 29..31), 0L)
        yield()
        assertEquals(listOf("remote32", "remote33"), starts)
    }

    @Test
    fun `spread preserves resolved offline neighbors and skips both displayed pages`() = runBlocking {
        val effective = pages.toMutableList()
        effective[9] = pages[9].copy(originalUrl = "content://offline/9")
        effective[12] = pages[12].copy(originalUrl = "content://offline/12")
        val starts = mutableListOf<String>()
        val window = ImagePrefetchWindow(this, 3) { url, _ -> starts.add(url) }
        window.update(adjacentPagePrefetchTargets(effective, 10, 3, settled = true, spreadEnd = 11), 0L)
        yield()
        assertEquals(listOf("content://offline/9", "content://offline/12", "remote13"), starts)
    }

    @Test
    fun `forward scroll keeps overlap and visible work, reversing reissues evicted requests`() = runBlocking {
        val starts = mutableListOf<String>()
        val jobs = mutableMapOf<String, Job>()
        val window = ImagePrefetchWindow(this, 4) { url, _ ->
            starts.add(url)
            jobs[url] = currentCoroutineContext().job
            awaitCancellation()
        }
        window.update(PrefetchTargets(setOf("A", "B", "C")), 0L)
        yield()
        window.update(PrefetchTargets(setOf("C", "D", "shown", " "), setOf("B", "shown")), 0L)
        yield()
        assertEquals(listOf("A", "B", "C", "D"), starts)
        assertTrue(jobs.getValue("A").isCancelled)
        assertTrue(jobs.getValue("B").isActive)
        window.update(PrefetchTargets(setOf("A", "B", "C")), 0L)
        yield()
        assertEquals(listOf("A", "B", "C", "D", "A"), starts)
        assertTrue(jobs.getValue("D").isCancelled)
        window.update(PrefetchTargets(emptySet()), 0L)
        assertTrue(jobs.values.all { it.isCancelled })
    }

    @Test
    fun `jump drops stale work immediately and cancelled debounce never starts skipped rows`() = runBlocking {
        val jobs = mutableMapOf<String, Job>()
        val window = ImagePrefetchWindow(this, 2) { url, _ ->
            jobs[url] = currentCoroutineContext().job
            awaitCancellation()
        }
        window.update(PrefetchTargets(setOf("first")), 0L)
        yield()
        val fling = launch(start = CoroutineStart.UNDISPATCHED) {
            window.update(PrefetchTargets(setOf("skipped")), Long.MAX_VALUE)
        }
        assertTrue(jobs.getValue("first").isCancelled)
        fling.cancelAndJoin()
        window.update(PrefetchTargets(setOf("last")), 0L)
        yield()
        assertEquals(setOf("first", "last"), jobs.keys)
        window.update(PrefetchTargets(emptySet()), 0L)
    }

    @Test
    fun `visible queued image yields to painter and fling waits until settled`() = runBlocking {
        val starts = mutableListOf<String>()
        val window = ImagePrefetchWindow(this, 1) { url, _ ->
            starts.add(url)
            awaitCancellation()
        }
        window.update(PrefetchTargets(setOf("A", "B")), 0L)
        yield()
        assertEquals(listOf("A"), starts)
        window.update(PrefetchTargets(setOf("C"), setOf("B")), 0L)
        yield()
        yield()
        assertEquals(listOf("A", "C"), starts)
        window.update(PrefetchTargets(setOf("D"), allowNew = false), 0L)
        yield()
        assertEquals(listOf("A", "C"), starts)
        window.update(PrefetchTargets(setOf("B", "D")), 0L)
        yield()
        assertEquals(listOf("A", "C", "B"), starts)
        window.update(PrefetchTargets(emptySet()), 0L)
    }

    @Test
    fun `header rows and footer stay outside the bounded artwork window`() {
        val urls = List(50) { "item$it" }
        fun targets(range: IntRange) =
            waterfallPrefetchTargets(range, headerCount = 4, itemCount = urls.size, ahead = 7) { urls[it] }
        assertTrue(targets(IntRange.EMPTY).upcoming.isEmpty())
        assertEquals(urls.take(7).toSet(), targets(0..2).upcoming)
        assertEquals(urls.slice(0..3).toSet(), targets(2..7).visible)
        assertEquals(urls.slice(4..10).toSet(), targets(2..7).upcoming)
        assertEquals(setOf("item49"), targets(50..52).upcoming)
        assertTrue(targets(51..54).upcoming.isEmpty())
    }

    @Test
    fun `backtracking starts only the nearest preceding thumbnails and resumes forward at the top`() = runBlocking {
        for (ahead in listOf(7, 8)) {
            val starts = mutableListOf<String>()
            val window = ImagePrefetchWindow(this, 2) { url, _ -> starts.add(url) }
            fun targets(range: IntRange, backtracking: Boolean) =
                waterfallPrefetchTargets(range, 4, 60, ahead, backtracking) { "item$it" }

            val reverse = targets(24..30, backtracking = true)
            assertEquals(targets(24..30, backtracking = false).visible, reverse.visible)
            window.update(reverse, 0L)
            yield()
            assertEquals(listOf("item19", "item18"), starts)
            window.update(targets(23..29, backtracking = true), 0L)
            yield()
            assertEquals(listOf("item19", "item18", "item17"), starts)

            starts.clear()
            window.update(targets(0..6, backtracking = false), 0L)
            yield()
            assertEquals(List(ahead) { "item${it + 3}" }, starts)
        }
    }

    @Test
    fun `reverse window skips headers and stale positions when the feed shrinks`() {
        val urls = List(20) { "item$it" }
        fun previous(range: IntRange) = waterfallPrefetchTargets(
            range, headerCount = 4, itemCount = urls.size, ahead = 8, backtracking = true,
        ) { urls[it] }.upcoming.toList()

        assertTrue(previous(1..7).isEmpty())
        assertEquals(listOf("item0"), previous(5..11))
        assertEquals(listOf("item18", "item17"), previous(23..24))
        assertTrue(previous(32..34).isEmpty())
    }
}
