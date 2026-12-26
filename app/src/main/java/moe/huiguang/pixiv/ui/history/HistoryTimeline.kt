/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.history

import android.icu.text.DateFormat
import moe.huiguang.pixiv.data.model.HistoryEntry
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale

internal sealed interface HistoryDateBucket {
    data object Today : HistoryDateBucket
    data object Yesterday : HistoryDateBucket
    data class SameYearDay(val month: Int, val day: Int) : HistoryDateBucket
    data class OlderYearDay(val year: Int, val month: Int, val day: Int) : HistoryDateBucket
    data object Earlier : HistoryDateBucket
}

internal sealed interface HistoryListItem {
    val key: String
    val bucket: HistoryDateBucket

    data class Header(
        override val key: String,
        override val bucket: HistoryDateBucket,
    ) : HistoryListItem

    data class Row(
        val entry: HistoryEntry,
        override val bucket: HistoryDateBucket,
    ) : HistoryListItem {
        override val key: String get() = "${entry.kind}-${entry.pid}"
    }
}

internal fun classifyHistoryDate(
    timestampMs: Long,
    today: LocalDate,
    zoneId: ZoneId,
): HistoryDateBucket {
    if (timestampMs <= 0L) return HistoryDateBucket.Earlier
    val date = Instant.ofEpochMilli(timestampMs).atZone(zoneId).toLocalDate()
    return when {
        date == today -> HistoryDateBucket.Today
        date == today.minusDays(1) -> HistoryDateBucket.Yesterday
        date.year == today.year -> HistoryDateBucket.SameYearDay(date.monthValue, date.dayOfMonth)
        else -> HistoryDateBucket.OlderYearDay(date.year, date.monthValue, date.dayOfMonth)
    }
}

/**
 * Orders [entries] by visit timestamp according to [ascending].
 * Undated legacy entries (`at <= 0L`) stay at the tail when descending and at the head when ascending.
 */
internal fun sortHistoryEntries(
    entries: List<HistoryEntry>,
    ascending: Boolean,
): List<HistoryEntry> {
    if (entries.size <= 1) return entries
    val dated = ArrayList<HistoryEntry>(entries.size)
    val undated = ArrayList<HistoryEntry>()
    for (entry in entries) {
        if (entry.hasRecordedTimestamp) dated += entry else undated += entry
    }
    return if (ascending) {
        undated.asReversed() + dated.sortedBy { it.at }
    } else {
        dated.sortedByDescending { it.at } + undated
    }
}

/**
 * Groups [entries] into contiguous date sections while preserving exact visit order.
 * When no entry carries a recorded timestamp (legacy-only history), omits section headers.
 */
internal fun buildHistoryTimeline(
    entries: List<HistoryEntry>,
    nowMillis: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
): List<HistoryListItem> {
    if (entries.isEmpty()) return emptyList()
    val hasAnyTimestamp = entries.any { it.hasRecordedTimestamp }
    if (!hasAnyTimestamp) {
        return entries.map { HistoryListItem.Row(it, HistoryDateBucket.Earlier) }
    }
    val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
    val result = ArrayList<HistoryListItem>(entries.size + 8)
    var lastBucket: HistoryDateBucket? = null
    var headerSeq = 0
    for (entry in entries) {
        val bucket = classifyHistoryDate(entry.at, today, zoneId)
        if (bucket != lastBucket) {
            result += HistoryListItem.Header(
                key = "hdr-${headerSeq++}-$bucket",
                bucket = bucket,
            )
            lastBucket = bucket
        }
        result += HistoryListItem.Row(entry, bucket)
    }
    return result
}

internal fun formatHistoryBucketLabel(
    bucket: HistoryDateBucket,
    todayLabel: String,
    yesterdayLabel: String,
    earlierLabel: String,
    locale: Locale,
    zoneId: ZoneId = ZoneId.systemDefault(),
): String = when (bucket) {
    HistoryDateBucket.Today -> todayLabel
    HistoryDateBucket.Yesterday -> yesterdayLabel
    HistoryDateBucket.Earlier -> earlierLabel
    is HistoryDateBucket.SameYearDay -> {
        val date = LocalDate.of(LocalDate.now(zoneId).year, bucket.month, bucket.day)
            .atStartOfDay(zoneId)
            .toInstant()
        DateFormat.getInstanceForSkeleton("MMMd", locale).format(Date.from(date))
    }
    is HistoryDateBucket.OlderYearDay -> {
        val date = LocalDate.of(bucket.year, bucket.month, bucket.day)
            .atStartOfDay(zoneId)
            .toInstant()
        DateFormat.getInstanceForSkeleton("yMMMd", locale).format(Date.from(date))
    }
}
