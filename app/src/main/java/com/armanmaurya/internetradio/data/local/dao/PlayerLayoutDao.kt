package com.armanmaurya.internetradio.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.armanmaurya.internetradio.data.local.entity.PlayerLayoutEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PlayerLayoutDao {
    @Query("SELECT * FROM player_grid_layouts ORDER BY updatedAt DESC, name ASC")
    fun observeAll(): Flow<List<PlayerLayoutEntity>>

    @Query("SELECT * FROM player_grid_layouts ORDER BY updatedAt DESC, name ASC")
    suspend fun getAll(): List<PlayerLayoutEntity>

    @Query("SELECT * FROM player_grid_layouts WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): PlayerLayoutEntity?

    @Query("SELECT * FROM player_grid_layouts WHERE mode = :mode AND isActive = 1 LIMIT 1")
    suspend fun getActive(mode: String): PlayerLayoutEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: PlayerLayoutEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<PlayerLayoutEntity>)

    @Query("UPDATE player_grid_layouts SET isActive = 0 WHERE mode = :mode")
    suspend fun clearActive(mode: String)

    @Query("UPDATE player_grid_layouts SET isActive = 1, updatedAt = :updatedAt WHERE id = :id")
    suspend fun markActive(id: String, updatedAt: Long)

    /** Selects [layoutId] for [mode], or Default when it is null. */
    @Transaction
    suspend fun selectActive(mode: String, layoutId: String?, updatedAt: Long) {
        clearActive(mode)
        if (layoutId != null) {
            markActive(layoutId, updatedAt)
        }
    }

    /** Saves [entities]; each active one becomes the selected layout of its mode. */
    @Transaction
    suspend fun saveAndSelect(entities: List<PlayerLayoutEntity>) {
        entities.filter { it.isActive }.forEach { clearActive(it.mode) }
        upsertAll(entities)
    }

    @Query("UPDATE player_grid_layouts SET name = :name, updatedAt = :updatedAt WHERE id = :id")
    suspend fun rename(id: String, name: String, updatedAt: Long)

    @Query("DELETE FROM player_grid_layouts WHERE id = :id")
    suspend fun deleteById(id: String)
}
