// SPDX-License-Identifier: GPL-3.0-or-later
package org.schabi.newpipe.local.history

import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ListeningSummaryTest {
    private val rows = listOf(
        DailyPlay(1, "One", "channel-a", "Same", 100, 1, 500),
        DailyPlay(2, "Two", "channel-a", "Same", 94, 2, 700),
        DailyPlay(2, "Two", "channel-a", "Same", 93, 1, 800),
        DailyPlay(3, "New", "channel-b", "Same", 71, 4, 900),
        DailyPlay(4, "Four", "channel-b", "Same", 70, 1, 1000),
        DailyPlay(5, "Five", "channel-c", "Mix", 11, 1, 1100),
        DailyPlay(5, "Five", "channel-c", "Mix", 10, 1, 1200),
        DailyPlay(5, "Five", "channel-c", "Mix", -1, 21, 0)
    )

    @Test
    fun inclusiveDateWindowsAndLifetimeRepeats() {
        listOf(7 to 3L, 30 to 8L, 90 to 10L, 0 to 32L).forEach { (days, plays) ->
            val summary = ListeningSummary(rows, days, 100)
            assertEquals(plays, summary.plays)
            assertEquals(summary.time, summary.bars.sum())
            assertTrue(summary.bars.size in 1..30)
        }
        val week = ListeningSummary(rows, 7, 100)
        assertEquals(1200L, week.time)
        assertEquals(2, week.activeDays)
        assertEquals(2, week.tracks.size)
        assertEquals(1, week.channels.size)
        assertEquals(3, ListeningSummary(rows, 0, 100).channels.size)
        assertEquals(23L, ListeningSummary(rows, 0, 100).tracks.first().plays)
    }

    @Test
    fun emptyAndLegacyOnly() {
        val empty = ListeningSummary(emptyList(), 0, 100)
        assertTrue(empty.channels.isEmpty())
        assertEquals(0L, empty.time)
        assertEquals(0L, empty.plays)
        val saved = ListeningSummary(listOf(rows.first().copy(millis = 0), rows.last()), 0, 100)
        assertEquals(22L, saved.plays)
        assertEquals(1L, saved.bars.sum())
    }

    @Test
    fun pauseCrossfadeMidnightAndOptOut() {
        val entries = mutableListOf<Triple<PlayingTrack, Long, Long>>()
        val clock = PlaybackClock { track, day, ms -> entries.add(Triple(track, day, ms)) }
        val a = PlayingTrack(0, "a")
        val b = PlayingTrack(0, "b")
        val start = Instant.parse("2026-12-20T23:59:57Z").toEpochMilli()
        fun tick(track: PlayingTrack?, delta: Long, enabled: Boolean = true) =
            clock.sample(track, enabled, delta, start + delta, ZoneOffset.UTC)
        tick(a, 0)
        tick(a, 2000)
        tick(b, 5000)
        tick(null, 8000)
        tick(null, 14000)
        tick(b, 20000)
        tick(b, 30000)
        tick(b, 33000, false)
        tick(null, 40000)
        assertEquals(listOf(3000L, 2000L, 3000L, 10000L), entries.map { it.third })
        assertEquals(18000L, entries.sumOf { it.third })
        assertEquals(2, entries.map { it.second }.distinct().size)
        assertEquals(5000L, entries.filter { it.first == a }.sumOf { it.third })
    }
}
