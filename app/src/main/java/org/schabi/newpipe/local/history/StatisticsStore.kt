// SPDX-License-Identifier: GPL-3.0-or-later
package org.schabi.newpipe.local.history

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.preference.PreferenceManager
import androidx.room3.PooledConnection
import androidx.room3.useReaderConnection
import androidx.room3.withWriteTransaction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.R
import org.schabi.newpipe.database.AppDatabase
import org.schabi.newpipe.extractor.stream.StreamInfo

/**
 * Keep the upstream Room schema version and history semantics intact. This auxiliary
 * table lives in the same SQLite backup and uses integers only, never a second URL log.
 * Call within the history transaction so the initial snapshot and subsequent play agree.
 */
internal object StatisticsStore {
    private suspend fun PooledConnection.ensureTable() {
        if (usePrepared("SELECT 1 FROM sqlite_master WHERE type='table' AND name='mixpipe_daily'") { it.step() }) return
        usePrepared(
            """CREATE TABLE mixpipe_daily (
                stream_id INTEGER NOT NULL REFERENCES streams(uid) ON DELETE CASCADE ON UPDATE CASCADE,
                day INTEGER NOT NULL, plays INTEGER NOT NULL, ms INTEGER NOT NULL,
                PRIMARY KEY (stream_id, day)
            ) WITHOUT ROWID"""
        ) { it.step() }

        // Only the most recent view of each legacy entry has a known date.
        usePrepared(
            """INSERT INTO mixpipe_daily
               SELECT stream_id, CAST(strftime('%s', date(access_date / 1000, 'unixepoch', 'localtime')) AS INTEGER) / 86400 AS d,
                      COUNT(*), 0 FROM stream_history WHERE repeat_count > 0 GROUP BY stream_id, d"""
        ) { it.step() }
        usePrepared(
            """INSERT INTO mixpipe_daily SELECT stream_id, -1, SUM(repeat_count - 1), 0
               FROM stream_history WHERE repeat_count > 1 GROUP BY stream_id"""
        ) { it.step() }
    }

    suspend fun viewed(connection: PooledConnection, id: Long, day: Long) {
        connection.ensureTable()
        connection.usePrepared(
            """INSERT INTO mixpipe_daily VALUES (?, ?, 1, 0)
               ON CONFLICT(stream_id, day) DO UPDATE SET plays = plays + 1"""
        ) {
            it.bindLong(1, id)
            it.bindLong(2, day)
            it.step()
        }
    }

    suspend fun clear(connection: PooledConnection, id: Long? = null) {
        connection.ensureTable()
        if (id == null) {
            connection.usePrepared("DELETE FROM mixpipe_daily") { it.step() }
        } else {
            connection.usePrepared("DELETE FROM mixpipe_daily WHERE stream_id = ?") {
                it.bindLong(1, id)
                it.step()
            }
        }
    }

    suspend fun addTime(database: AppDatabase, track: PlayingTrack, day: Long, elapsed: Long) {
        database.withWriteTransaction {
            ensureTable()
            // A delayed tick cannot resurrect a track removed from watch history.
            usePrepared(
                """INSERT INTO mixpipe_daily
                   SELECT uid, ?, 0, ? FROM streams
                   WHERE service_id = ? AND url = ?
                   AND EXISTS (SELECT 1 FROM stream_history WHERE stream_id = uid AND repeat_count > 0)
                   ON CONFLICT(stream_id, day) DO UPDATE SET ms = ms + excluded.ms"""
            ) {
                it.bindLong(1, day)
                it.bindLong(2, elapsed)
                it.bindLong(3, track.service.toLong())
                it.bindText(4, track.url)
                it.step()
            }
        }
    }

    suspend fun read(database: AppDatabase, since: Long): List<DailyPlay> {
        database.withWriteTransaction { ensureTable() }
        return database.useReaderConnection { connection ->
            connection.usePrepared(
                """SELECT uid, title, service_id, uploader, COALESCE(NULLIF(uploader_url, ''), uploader),
                          day, plays, ms FROM mixpipe_daily JOIN streams ON stream_id = uid WHERE day >= ?"""
            ) { statement ->
                statement.bindLong(1, since)
                buildList {
                    while (statement.step()) {
                        add(
                            DailyPlay(
                                statement.getLong(0), statement.getText(1),
                                "${statement.getLong(2)}/${statement.getText(4)}", statement.getText(3),
                                statement.getLong(5), statement.getLong(6), statement.getLong(7)
                            )
                        )
                    }
                }
            }
        }
    }
}

class ListeningTracker(context: Context) {
    private val preferences = PreferenceManager.getDefaultSharedPreferences(context)
    private val key = context.getString(R.string.enable_watch_history_key)
    private val database = NewPipeDatabase.getInstance(context)
    private val clock = PlaybackClock { track, day, elapsed ->
        writer.launch {
            if (preferences.getBoolean(key, false)) {
                try {
                    StatisticsStore.addTime(database, track, day, elapsed)
                } catch (error: Exception) {
                    Log.w("ListeningTracker", "Unable to save elapsed playback", error)
                }
            }
        }
    }

    fun sample(info: StreamInfo?) {
        clock.sample(
            info?.let { PlayingTrack(it.serviceId, it.url) },
            preferences.getBoolean(key, false), SystemClock.elapsedRealtime(), System.currentTimeMillis()
        )
    }

    companion object {
        // A final flush must survive teardown of the player service.
        private val writer = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
