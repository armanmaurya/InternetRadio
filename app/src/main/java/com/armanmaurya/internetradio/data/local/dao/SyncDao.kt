package com.armanmaurya.internetradio.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.armanmaurya.internetradio.data.local.entity.SyncCopyEntity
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

    @Upsert
    suspend fun upsertRefused(items: List<SyncRefusedEntity>)

    @Query("DELETE FROM sync_refused WHERE kind = :kind AND id IN (:ids)")
    suspend fun deleteRefused(kind: String, ids: List<String>)

    /** Forgets everything about syncing [kind], for example when the user picks another account. */
    @Query("DELETE FROM sync_copy WHERE kind = :kind")
    suspend fun clearCopy(kind: String)

    @Query("DELETE FROM sync_refused WHERE kind = :kind")
    suspend fun clearRefused(kind: String)

    @Query("DELETE FROM sync_state WHERE kind = :kind")
    suspend fun clearState(kind: String)
}
