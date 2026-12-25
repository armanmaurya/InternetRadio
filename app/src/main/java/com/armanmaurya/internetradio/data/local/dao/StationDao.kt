package com.armanmaurya.internetradio.data.local.dao

import androidx.room.*
import com.armanmaurya.internetradio.data.local.entity.StationDetailsUpdate
import com.armanmaurya.internetradio.data.local.entity.StationEntity
import com.armanmaurya.internetradio.data.local.entity.StationSyncUpdate
import com.armanmaurya.internetradio.domain.library.model.Positions
import kotlinx.coroutines.flow.Flow

@Dao
interface StationDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStation(station: StationEntity)

    @Query("SELECT * FROM stations WHERE stationUuid = :stationUuid LIMIT 1")
    suspend fun getStationById(stationUuid: String): StationEntity?

    @Query("SELECT * FROM stations")
    suspend fun getAllStations(): List<StationEntity>

    // --- Library / Favorites Queries ---

    @Query("SELECT * FROM stations WHERE isFavorite = 1 ORDER BY addedAt DESC")
    fun getAllFavorites(): Flow<List<StationEntity>>

    @Query("SELECT * FROM stations WHERE isFavorite = 1 ORDER BY addedAt ASC")
    fun getFavoritesByOldestAdded(): Flow<List<StationEntity>>

    @Query("SELECT * FROM stations WHERE isFavorite = 1 ORDER BY name ASC")
    fun getFavoritesByName(): Flow<List<StationEntity>>

    @Query("SELECT * FROM stations WHERE isFavorite = 1 ORDER BY name DESC")
    fun getFavoritesByNameDescending(): Flow<List<StationEntity>>

    @Query("SELECT * FROM stations WHERE isFavorite = 1 ORDER BY coalesce(lastPlayedAt, 0) DESC, addedAt DESC")
    fun getFavoritesByRecentlyPlayed(): Flow<List<StationEntity>>

    @Query("SELECT * FROM stations WHERE isFavorite = 1 ORDER BY coalesce(lastPlayedAt, 0) ASC, addedAt ASC")
    fun getFavoritesByLeastRecentlyPlayed(): Flow<List<StationEntity>>

    @Query("SELECT * FROM stations WHERE isFavorite = 1 ORDER BY position ASC, stationUuid ASC")
    fun getFavoritesByCustomOrder(): Flow<List<StationEntity>>

    @Query("SELECT * FROM stations WHERE isFavorite = 1 ORDER BY addedAt DESC")
    suspend fun getAllFavoriteEntities(): List<StationEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM stations WHERE stationUuid = :stationUuid AND isFavorite = 1)")
    fun isStationInLibrary(stationUuid: String): Flow<Int>

    @Query("SELECT EXISTS(SELECT 1 FROM stations WHERE stationUuid = :stationUuid AND isFavorite = 1)")
    suspend fun isStationInLibraryDirect(stationUuid: String): Boolean

    /** Writes only the edited columns, and nothing if the station is gone. */
    @Update(entity = StationEntity::class)
    suspend fun updateDetails(details: StationDetailsUpdate)

    /** Writes only the synced columns, keeping volume and play times. */
    @Update(entity = StationEntity::class)
    suspend fun updateSynced(update: StationSyncUpdate)

    @Query("UPDATE stations SET position = :position WHERE stationUuid = :stationUuid")
    suspend fun updatePosition(stationUuid: String, position: String)

    /**
     * Puts the given stations in the given order. They only trade places among themselves, so
     * stations left out (hidden by a filter, for example) stay where they are.
     */
    @Transaction
    suspend fun reorder(stationUuids: List<String>) {
        val current = getAllFavoriteEntities().sortedWith(compareBy({ it.position }, { it.stationUuid }))
        val known = current.map { it.stationUuid }.toSet()
        val moving = stationUuids.filter { it in known }.distinct()
        val movingIds = moving.toSet()
        val next = moving.iterator()
        val order = current.map { if (it.stationUuid in movingIds) next.next() else it.stationUuid }
        // Only the stations that actually moved get a new position.
        Positions.reassign(order, current.associate { it.stationUuid to it.position })
            .forEach { (stationUuid, position) -> updatePosition(stationUuid, position) }
    }

    @Transaction
    suspend fun insertLastIfAbsent(station: StationEntity) {
        if (getStationById(station.stationUuid) == null) {
            insertStation(station.copy(position = nextPosition()))
        }
    }

    /** Replaces the station but keeps its place, or adds it after every other station. */
    @Transaction
    suspend fun replaceOrInsertLast(station: StationEntity) {
        val position = getStationById(station.stationUuid)?.position ?: nextPosition()
        insertStation(station.copy(position = position))
    }

    @Query("SELECT MAX(position) FROM stations")
    suspend fun lastPosition(): String?

    /** The position that puts a new station after every station already in the library. */
    suspend fun nextPosition(): String = Positions.between(lastPosition(), null)

    /** Dates stations saved before the app kept them, so they don't sync as 1970. */
    @Query("UPDATE stations SET addedAt = :now WHERE addedAt IS NULL")
    suspend fun fillMissingAddedAt(now: Long)

    @Query("DELETE FROM stations WHERE stationUuid = :stationUuid")
    suspend fun deleteStationById(stationUuid: String)

    @Query("UPDATE stations SET volumeLevel = :volumeLevel WHERE stationUuid = :stationUuid")
    suspend fun updateStationVolume(stationUuid: String, volumeLevel: Float)

    // Play time used by the library "recently played" sort; recents live in RecentStationDao
    @Query("UPDATE stations SET lastPlayedAt = :timestamp WHERE stationUuid = :stationUuid")
    suspend fun updateLastPlayed(stationUuid: String, timestamp: Long)
}
