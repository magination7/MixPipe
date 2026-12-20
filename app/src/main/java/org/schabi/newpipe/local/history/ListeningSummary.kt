// SPDX-License-Identifier: GPL-3.0-or-later
package org.schabi.newpipe.local.history

import java.time.Instant
import java.time.ZoneId

/** A negative day is reserved for repeats for which old history has no date. */
internal data class DailyPlay(
    val streamId: Long,
    val title: String,
    val channelId: String,
    val channel: String,
    val day: Long,
    val plays: Long,
    val millis: Long
)

internal data class RankedItem(val name: String, val detail: String, val plays: Long, val millis: Long)

internal class ListeningSummary(rows: List<DailyPlay>, days: Int, today: Long) {
    private val selected = rows.filter {
        (it.plays > 0 || it.millis > 0) && it.day <= today &&
            (days == 0 || it.day > today - days)
    }
    val plays = selected.sumOf { it.plays }
    val time = selected.sumOf { it.millis }
    val firstDay = if (days == 0) {
        selected.filter { it.day >= 0 }.minOfOrNull { it.day } ?: today
    } else {
        today - days + 1
    }
    private val byDay = selected.filter { it.day >= 0 }.groupBy { it.day }
    val activeDays = byDay.size
    val channels = rank { it.channelId }
    val tracks = rank(false) { it.streamId }

    private fun rank(channel: Boolean = true, key: (DailyPlay) -> Any): List<RankedItem> =
        selected.groupBy(key).values.map { group ->
            val item = group.first()
            RankedItem(
                if (channel) item.channel else item.title,
                if (channel) "" else item.channel,
                group.sumOf { it.plays },
                group.sumOf { it.millis }
            )
        }.sortedWith(compareByDescending<RankedItem> { it.plays }.thenByDescending { it.millis }.thenBy { it.name })

    // Fixed-width groups keep the long-range chart readable on narrow phones.
    val bars = LongArray(minOf(30L, today - firstDay + 1).toInt()).also { buckets ->
        val span = today - firstDay + 1
        byDay.forEach { (day, items) ->
            val index = ((day - firstDay) * buckets.size / span).toInt()
            buckets[index] += items.sumOf { if (time > 0) it.millis else it.plays }
        }
    }
}

internal data class PlayingTrack(val service: Int, val url: String)

/** Count real foreground/background playback, including only the primary deck in a fade. */
internal class PlaybackClock(private val save: (PlayingTrack, Long, Long) -> Unit) {
    private var track: PlayingTrack? = null
    private var since = 0L

    fun sample(
        current: PlayingTrack?,
        enabled: Boolean,
        now: Long,
        wallMillis: Long,
        zone: ZoneId = ZoneId.systemDefault()
    ) {
        if (!enabled) {
            track = null
            return
        }
        val previous = track
        val elapsed = now - since
        if (previous != null && previous == current && elapsed in 0L until 10000L) return
        if (previous != null && elapsed > 0) {
            var start = wallMillis - elapsed
            while (start < wallMillis) {
                val date = Instant.ofEpochMilli(start).atZone(zone).toLocalDate()
                val midnight = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                val end = minOf(wallMillis, midnight)
                save(previous, date.toEpochDay(), end - start)
                start = end
            }
        }
        track = current
        since = now
    }
}
