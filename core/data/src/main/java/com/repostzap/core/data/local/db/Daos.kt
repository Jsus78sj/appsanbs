package com.repostzap.core.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ScannedRepostDao {
    // display_order keeps the scan's encounter order stable; scanned_at only breaks ties between runs.
    @Query("SELECT * FROM scanned_reposts ORDER BY display_order ASC, scanned_at DESC")
    fun observeAll(): Flow<List<ScannedRepostEntity>>

    @Query("SELECT * FROM scanned_reposts WHERE keep_selected = 0 ORDER BY display_order ASC, scanned_at DESC")
    suspend fun getMarkedForRemoval(): List<ScannedRepostEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<ScannedRepostEntity>)

    @Query("UPDATE scanned_reposts SET keep_selected = :keepSelected WHERE id = :id")
    suspend fun setKeepSelected(id: String, keepSelected: Boolean)

    @Query("UPDATE scanned_reposts SET keep_selected = :keepSelected")
    suspend fun setAllKeepSelected(keepSelected: Boolean)

    @Query("DELETE FROM scanned_reposts WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM scanned_reposts")
    suspend fun clearAll()

    data class KeepSelection(val id: String, val keepSelected: Boolean)

    @Query("SELECT id, keep_selected AS keepSelected FROM scanned_reposts WHERE id IN (:ids)")
    suspend fun getKeepSelectionFor(ids: List<String>): List<KeepSelection>

    /**
     * Replaces the whole table with [items] while carrying the user's keep/remove choices over to
     * the freshly scanned rows with the same id. A plain REPLACE upsert would reset every choice
     * to the engine's safe default (keep), silently unmarking items the user chose to remove.
     */
    @Transaction
    suspend fun replaceAllPreservingSelection(items: List<ScannedRepostEntity>) {
        clearAll()
        if (items.isEmpty()) return
        val keptById = getKeepSelectionFor(items.map { it.id }).associate { it.id to it.keepSelected }
        upsertAll(
            items.map { entity ->
                keptById[entity.id]?.let { entity.copy(keepSelected = it) } ?: entity
            },
        )
    }

    @Transaction
    suspend fun replaceAll(items: List<ScannedRepostEntity>) {
        clearAll()
        if (items.isNotEmpty()) {
            upsertAll(items)
        }
    }
}

@Dao
interface CleanupHistoryDao {
    @Query("SELECT * FROM cleanup_runs ORDER BY started_at DESC")
    fun observeRuns(): Flow<List<CleanupRunEntity>>

    @Query("SELECT COALESCE(SUM(removed_count), 0) FROM cleanup_runs WHERE is_demo = 0")
    fun observeLiveRemovedTotal(): Flow<Int>

    @Query("SELECT COALESCE(SUM(removed_count), 0) FROM cleanup_runs")
    fun observeAllRemovedTotal(): Flow<Int>

    @Query("SELECT * FROM cleanup_log_entries ORDER BY removed_at DESC")
    suspend fun getAllLogEntries(): List<CleanupLogEntryEntity>

    @Query("SELECT * FROM cleanup_log_entries WHERE run_id = :runId ORDER BY removed_at DESC")
    suspend fun getLogEntriesForRun(runId: String): List<CleanupLogEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRun(run: CleanupRunEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLogEntries(entries: List<CleanupLogEntryEntity>)

    @Transaction
    suspend fun saveRunWithEntries(
        run: CleanupRunEntity,
        entries: List<CleanupLogEntryEntity>,
    ) {
        upsertRun(run)
        if (entries.isNotEmpty()) {
            upsertLogEntries(entries)
        }
    }

    @Query("DELETE FROM cleanup_log_entries")
    suspend fun deleteAllEntries()

    @Query("DELETE FROM cleanup_runs")
    suspend fun deleteAllRuns()

    @Transaction
    suspend fun clearAllHistory() {
        deleteAllEntries()
        deleteAllRuns()
    }
}
