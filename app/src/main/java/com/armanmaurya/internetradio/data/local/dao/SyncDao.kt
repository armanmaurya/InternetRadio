package com.armanmaurya.internetradio.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.armanmaurya.internetradio.data.local.entity.SyncCopyEntity
import com.armanmaurya.internetradio.data.local.entity.SyncExcludedEntity
import com.armanmaurya.internetradio.data.local.entity.SyncRefusedEntity
import com.armanmaurya.internetradio.data.local.entity.SyncStateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SyncDao {

    @Query("SELECT * FROM sync_state WHERE kind = :kind")
    suspend fun getState(kind: String): SyncStateEntity?

    @Upsert
    suspend fun upsertState(state: SyncStateEntity)

    @Query("SELECT lastSyncedAt FROM sync_state WHERE kind = :kind")
    fun lastSyncedAt(kind: String): Flow<Long?>

    @Query("SELECT * FROM sync_copy WHERE kind = :kind")
    suspend fun getCopy(kind: String): List<SyncCopyEntity>

    @Upsert
    suspend fun upsertCopy(items: List<SyncCopyEntity>)

    @Query("SELECT * FROM sync_refused WHERE kind = :kind")
    suspend fun getRefused(kind: String): List<SyncRefusedEntity>

    @Query("SELECT reason FROM sync_refused WHERE kind = :kind")
    fun refusedReasons(kind: String): Flow<List<String>>

    @Query("SELECT * FROM sync_refused WHERE kind = :kind")
    fun refusedFlow(kind: String): Flow<List<SyncRefusedEntity>>

    @Query("SELECT * FROM sync_copy WHERE kind = :kind")
    fun copyFlow(kind: String): Flow<List<SyncCopyEntity>>

    @Query("SELECT * FROM sync_excluded WHERE kind = :kind")
    suspend fun getExcluded(kind: String): List<SyncExcludedEntity>

    @Query("SELECT * FROM sync_excluded WHERE kind = :kind")
    fun excludedFlow(kind: String): Flow<List<SyncExcludedEntity>>

    @Upsert
    suspend fun upsertExcluded(item: SyncExcludedEntity)

    @Query("DELETE FROM sync_excluded WHERE kind = :kind AND id = :id")
    suspend fun deleteExcluded(kind: String, id: String)

    /** Nothing left to remove from the account, for example after leaving it. */
    @Query("UPDATE sync_excluded SET removeFromAccount = 0 WHERE kind = :kind")
    suspend fun settleExcluded(kind: String)

    @Query("UPDATE sync_excluded SET removeFromAccount = 0 WHERE kind = :kind AND id IN (:ids)")
    suspend fun settleExcluded(kind: String, ids: List<String>)

    /** Exclusions of stations no longer in the library. */
    @Query("DELETE FROM sync_excluded WHERE kind = 'station' AND id NOT IN (SELECT stationUuid FROM stations)")
    suspend fun deleteOrphanedStationExclusions()

    @Upsert
    suspend fun upsertRefused(items: List<SyncRefusedEntity>)

    @Query("DELETE FROM sync_refused WHERE kind = :kind AND id IN (:ids)")
    suspend fun deleteRefused(kind: String, ids: List<String>)

    @Query("UPDATE stations SET stationUuid = :new WHERE stationUuid = :old")
    suspend fun renameStation(old: String, new: String)

    @Query("UPDATE recent_stations SET stationUuid = :new WHERE stationUuid = :old")
    suspend fun renameRecent(old: String, new: String)

    @Query("UPDATE track_history SET stationUuid = :new WHERE stationUuid = :old")
    suspend fun renameHistory(old: String, new: String)

    @Query("UPDATE starred_tracks SET stationUuid = :new WHERE stationUuid = :old")
    suspend fun renameStarred(old: String, new: String)

    @Query("UPDATE schedules SET stationUuid = :new WHERE stationUuid = :old")
    suspend fun renameSchedules(old: String, new: String)

    @Query("UPDATE sync_excluded SET id = :new WHERE kind = 'station' AND id = :old")
    suspend fun renameExcluded(old: String, new: String)

    /** Gives a station a new ID everywhere it is used, so its history and schedules stay with it. */
    @Transaction
    suspend fun changeStationId(old: String, new: String) {
        renameStation(old, new)
        renameRecent(old, new)
        renameHistory(old, new)
        renameStarred(old, new)
        renameSchedules(old, new)
        renameExcluded(old, new)
    }

    /** Forgets everything about syncing [kind], for example when the user picks another account. */
    @Query("DELETE FROM sync_copy WHERE kind = :kind")
    suspend fun clearCopy(kind: String)

    @Query("DELETE FROM sync_refused WHERE kind = :kind")
    suspend fun clearRefused(kind: String)

    @Query("DELETE FROM sync_state WHERE kind = :kind")
    suspend fun clearState(kind: String)
}
