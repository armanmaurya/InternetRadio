package com.armanmaurya.internetradio.data.library

import com.armanmaurya.internetradio.core.media.prober.parser.PlaylistResolver
import com.armanmaurya.internetradio.data.local.dao.RecentStationDao
import com.armanmaurya.internetradio.data.local.dao.StationDao
import com.armanmaurya.internetradio.data.local.entity.StationDetailsUpdate
import com.armanmaurya.internetradio.data.local.entity.toDomain
import com.armanmaurya.internetradio.data.local.entity.toEntity
import com.armanmaurya.internetradio.data.local.entity.toLibraryStation
import com.armanmaurya.internetradio.domain.library.model.LibrarySortOption
import com.armanmaurya.internetradio.domain.library.model.LibraryStation
import com.armanmaurya.internetradio.domain.library.model.StationDetails
import com.armanmaurya.internetradio.domain.library.model.toLibraryStation
import com.armanmaurya.internetradio.domain.library.repository.LibraryRepository
import com.armanmaurya.internetradio.domain.model.RadioStation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LibraryRepositoryImpl @Inject constructor(
    private val stationDao: StationDao,
    private val recentStationDao: RecentStationDao,
    private val okHttpClient: OkHttpClient
) : LibraryRepository {

    override fun getStations(sort: LibrarySortOption): Flow<List<RadioStation>> = when (sort) {
        LibrarySortOption.RECENTLY_ADDED -> stationDao.getAllFavorites()
        LibrarySortOption.OLDEST_ADDED -> stationDao.getFavoritesByOldestAdded()
        LibrarySortOption.NAME_A_Z -> stationDao.getFavoritesByName()
        LibrarySortOption.NAME_Z_A -> stationDao.getFavoritesByNameDescending()
        LibrarySortOption.RECENTLY_PLAYED -> stationDao.getFavoritesByRecentlyPlayed()
        LibrarySortOption.LEAST_RECENTLY_PLAYED -> stationDao.getFavoritesByLeastRecentlyPlayed()
        LibrarySortOption.CUSTOM -> stationDao.getFavoritesByCustomOrder()
    }.map { entities -> entities.map { it.toDomain() } }

    override suspend fun getStation(stationId: String): RadioStation? =
        stationDao.getStationById(stationId)?.toDomain()

    override suspend fun getLibraryStations(): List<LibraryStation> =
        stationDao.getAllFavoriteEntities().sortedWith(compareBy({ it.position }, { it.stationUuid })).map { it.toLibraryStation() }

    override suspend fun getLibraryStation(stationId: String): LibraryStation? =
        stationDao.getStationById(stationId)?.toLibraryStation()

    override fun isInLibrary(stationId: String): Flow<Boolean> =
        stationDao.isStationInLibrary(stationId).map { it != 0 }

    override suspend fun contains(stationId: String): Boolean =
        stationDao.isStationInLibraryDirect(stationId)

    override suspend fun add(station: RadioStation) {
        val libraryStation = station.toLibraryStation(
            addedAt = System.currentTimeMillis(),
            lastPlayedAt = recentStationDao.getStationById(station.stationUuid)?.lastPlayedAt
        )
        stationDao.insertLastIfAbsent(libraryStation.toEntity())
    }

    override suspend fun addCustom(details: StationDetails) {
        val station = LibraryStation(
            id = UUID.randomUUID().toString(),
            details = details,
            urlResolved = resolveUrlIfNeeded(details.url),
            isCustom = true,
            addedAt = System.currentTimeMillis()
        )
        stationDao.insertLastIfAbsent(station.toEntity())
    }

    override suspend fun edit(stationId: String, details: StationDetails) {
        val existing = stationDao.getStationById(stationId) ?: return
        val urlResolved =
            if (details.url != existing.url || PlaylistResolver.isPlaylistUrl(existing.urlResolved)) {
                resolveUrlIfNeeded(details.url)
            } else {
                existing.urlResolved.ifBlank { details.url }
            }
        // Resolving can take seconds, so only the details are written: anything else that
        // changed meanwhile is kept, and a station removed meanwhile stays removed.
        stationDao.updateDetails(StationDetailsUpdate(stationId, details, urlResolved))
    }

    override suspend fun remove(stationId: String) = stationDao.deleteStationById(stationId)

    override suspend fun reorder(stationIds: List<String>) = stationDao.reorder(stationIds)

    override suspend fun setVolume(stationId: String, volumeLevel: Float) =
        stationDao.updateStationVolume(stationId, volumeLevel)

    override suspend fun import(station: LibraryStation) =
        stationDao.replaceOrInsertLast(station.toEntity())

    private suspend fun resolveUrlIfNeeded(url: String): String {
        if (!PlaylistResolver.isPlaylistUrl(url)) return url
        return withContext(Dispatchers.IO) {
            PlaylistResolver.resolve(url, okHttpClient)?.streamUrl?.takeIf { it.isNotBlank() } ?: url
        }
    }
}
