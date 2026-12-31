/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.history

import moe.huiguang.pixiv.data.model.HistoryEntry
import moe.huiguang.pixiv.data.store.InMemoryKeyValueStore
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.components.FastScrollTarget
import moe.huiguang.pixiv.design.components.FastScrollVisibleItem
import moe.huiguang.pixiv.design.components.computeFastScrollTarget
import moe.huiguang.pixiv.design.components.findItemIndexAtViewportY
import moe.huiguang.pixiv.design.components.medianItemSizePx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class HistoryTimelineTest {

    private val zone = ZoneId.of("Asia/Shanghai")
    private val nowMs = LocalDate.of(2026, 12, 25).atTime(15, 0).atZone(zone).toInstant().toEpochMilli()

    private fun entry(pid: String, at: Long) = HistoryEntry(
        pid = pid,
        kind = HistoryEntry.KIND_ILLUST,
        title = "Work $pid",
        thumbUrl = "",
        at = at,
    )

    @Test
    fun revisitingYesterdayKeepsItsSlotAndDateUntilThePageIsReopened() {
        val store = SettingsStore(InMemoryKeyValueStore())
        val yesterday = entry("2", nowMs - 86_400_000)
        store.addHistory(entry("3", nowMs - 172_800_000))
        store.addHistory(yesterday)
        store.addHistory(entry("1", nowMs - 60_000))
        val session = HistorySession(store.current.history)
        fun timeline(page: HistorySession, ascending: Boolean) = buildHistoryTimeline(
            sortHistoryEntries(page.entries, ascending), nowMs, zone,
        )
        val before = listOf(false, true).map { ascending -> timeline(session, ascending).map { it.key } }
        store.addHistory(yesterday.copy(at = nowMs, thumbUrl = "updated"))
        session.sync(store.current.history)
        assertEquals(before, listOf(false, true).map { ascending -> timeline(session, ascending).map { it.key } })
        val row = timeline(session, false).filterIsInstance<HistoryListItem.Row>()[1]
        assertEquals(HistoryDateBucket.Yesterday, row.bucket)
        assertEquals("updated", row.entry.thumbUrl)
        val reopened = HistorySession(store.current.history)
        val first = timeline(reopened, false).filterIsInstance<HistoryListItem.Row>().first()
        assertEquals(yesterday.pid, first.entry.pid)
        assertEquals(HistoryDateBucket.Today, first.bucket)
    }

    @Test
    fun accountSwitchStartsANewSessionEvenWithMatchingWorkIds() {
        val session = HistorySession(listOf(entry("1", 0L)), "a")
        val latest = listOf(entry("1", nowMs), entry("2", nowMs - 1))
        assertTrue(session.sync(latest, "b"))
        assertEquals(latest, session.entries)
    }

    @Test
    fun groupsMixedDatedAndLegacyEntriesInOrder() {
        val todayMs = LocalDate.of(2026, 12, 25).atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        val yesterdayMs = LocalDate.of(2026, 12, 24).atTime(20, 0).atZone(zone).toInstant().toEpochMilli()
        val sameYearMs = LocalDate.of(2026, 11, 3).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        val lastYearMs = LocalDate.of(2025, 12, 31).atTime(23, 0).atZone(zone).toInstant().toEpochMilli()

        val timeline = buildHistoryTimeline(
            entries = listOf(
                entry("1", todayMs),
                entry("2", todayMs - 10_000),
                entry("3", yesterdayMs),
                entry("4", sameYearMs),
                entry("5", lastYearMs),
                entry("6", 0L),
            ),
            nowMillis = nowMs,
            zoneId = zone,
        )

        val headers = timeline.filterIsInstance<HistoryListItem.Header>().map { it.bucket }
        assertEquals(
            listOf(
                HistoryDateBucket.Today,
                HistoryDateBucket.Yesterday,
                HistoryDateBucket.SameYearDay(11, 3),
                HistoryDateBucket.OlderYearDay(2025, 12, 31),
                HistoryDateBucket.Earlier,
            ),
            headers,
        )
        assertEquals(11, timeline.size)
    }

    @Test
    fun omitsHeadersWhenAllEntriesAreLegacyUndated() {
        val timeline = buildHistoryTimeline(
            entries = listOf(entry("1", 0L), entry("2", 0L)),
            nowMillis = nowMs,
            zoneId = zone,
        )
        assertTrue(timeline.none { it is HistoryListItem.Header })
        assertEquals(2, timeline.size)
    }

    @Test
    fun computeFastScrollTargetHandlesBoundaries() {
        assertEquals(
            FastScrollTarget(0, 0),
            computeFastScrollTarget(0f, 100, 100f, 0f, 1000f, 0, 0),
        )
        assertEquals(
            FastScrollTarget(99, Int.MAX_VALUE / 4),
            computeFastScrollTarget(1f, 100, 100f, 0f, 1000f, 0, 0),
        )
        assertEquals(
            FastScrollTarget(45, 0),
            computeFastScrollTarget(0.5f, 100, 100f, 0f, 1000f, 0, 0),
        )
        assertEquals(
            FastScrollTarget(0, 0),
            computeFastScrollTarget(0.5f, 0, 100f, 0f, 1000f, 0, 0),
        )
        assertEquals(
            FastScrollTarget(0, 0),
            computeFastScrollTarget(0.5f, 5, 100f, 0f, 1000f, 0, 0),
        )
    }

    @Test
    fun computeFastScrollTargetIsMonotonicAcrossSlowSweep() {
        var prev = FastScrollTarget(0, 0)
        for (step in 0..200) {
            val fraction = step / 200f
            val cur = computeFastScrollTarget(fraction, 80, 120f, 8f, 1800f, 120, 200)
            val ordered = cur.index > prev.index ||
                (cur.index == prev.index && cur.scrollOffsetPx >= prev.scrollOffsetPx)
            assertTrue("Expected monotonic advance at $fraction: prev=$prev cur=$cur", ordered)
            prev = cur
        }
    }

    @Test
    fun medianItemSizeIgnoresThinHeadersAndSpacers() {
        assertEquals(120f, medianItemSizePx(listOf(36, 120, 120, 124, 120, 8), 50f), 0.01f)
        assertEquals(120f, medianItemSizePx(listOf(30, 118, 122, 140), 50f), 0.01f)
        assertEquals(50f, medianItemSizePx(emptyList(), 50f), 0.01f)
    }

    @Test
    fun findItemIndexAtViewportYTracksThumbPosition() {
        val visible = listOf(
            FastScrollVisibleItem(index = 0, offset = 0, size = 200),
            FastScrollVisibleItem(index = 1, offset = 220, size = 200),
            FastScrollVisibleItem(index = 2, offset = 440, size = 200),
        )
        assertEquals(0, findItemIndexAtViewportY(visible, 0, -40f, 0))
        assertEquals(0, findItemIndexAtViewportY(visible, 0, 100f, 0))
        assertEquals(1, findItemIndexAtViewportY(visible, 0, 300f, 0))
        assertEquals(1, findItemIndexAtViewportY(visible, 0, 429f, 0))
        assertEquals(2, findItemIndexAtViewportY(visible, 0, 500f, 0))
        assertEquals(2, findItemIndexAtViewportY(visible, 0, 900f, 0))
    }

    @Test
    fun sortHistoryEntriesOrdersDescendingAndAscendingWithLegacyEntries() {
        val todayMs = LocalDate.of(2026, 12, 25).atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        val yesterdayMs = LocalDate.of(2026, 12, 24).atTime(20, 0).atZone(zone).toInstant().toEpochMilli()
        val oldMs = LocalDate.of(2026, 11, 3).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()

        val raw = listOf(
            entry("old", oldMs),
            entry("legacy-newer", 0L),
            entry("today", todayMs),
            entry("legacy-older", 0L),
            entry("yesterday", yesterdayMs),
        )

        val desc = sortHistoryEntries(raw, ascending = false)
        assertEquals(listOf("today", "yesterday", "old", "legacy-newer", "legacy-older"), desc.map { it.pid })
        val descHeaders = buildHistoryTimeline(desc, nowMs, zone).filterIsInstance<HistoryListItem.Header>().map { it.bucket }
        assertEquals(
            listOf(HistoryDateBucket.Today, HistoryDateBucket.Yesterday, HistoryDateBucket.SameYearDay(11, 3), HistoryDateBucket.Earlier),
            descHeaders,
        )

        val asc = sortHistoryEntries(raw, ascending = true)
        assertEquals(listOf("legacy-older", "legacy-newer", "old", "yesterday", "today"), asc.map { it.pid })
        val ascHeaders = buildHistoryTimeline(asc, nowMs, zone).filterIsInstance<HistoryListItem.Header>().map { it.bucket }
        assertEquals(
            listOf(HistoryDateBucket.Earlier, HistoryDateBucket.SameYearDay(11, 3), HistoryDateBucket.Yesterday, HistoryDateBucket.Today),
            ascHeaders,
        )
    }
}
