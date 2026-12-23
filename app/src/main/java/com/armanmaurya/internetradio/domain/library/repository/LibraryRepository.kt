package com.armanmaurya.internetradio.domain.library.repository

import com.armanmaurya.internetradio.domain.library.model.LibrarySortOption
import com.armanmaurya.internetradio.domain.library.model.LibraryStation
import com.armanmaurya.internetradio.domain.library.model.StationDetails
import com.armanmaurya.internetradio.domain.model.RadioStation
import kotlinx.coroutines.flow.Flow

/** The user's saved stations. Every change to the library goes through here. */
interface LibraryRepository {
    fun getStations(sort: LibrarySortOption = LibrarySortOption.RECENTLY_ADDED): Flow<List<RadioStation>>
    suspend fun getStation(stationId: String): RadioStation?

    /** All stations with their library data, in the user's own order. */
    suspend fun getLibraryStations(): List<LibraryStation>
    suspend fun getLibraryStation(stationId: String): LibraryStation?

    fun isInLibrary(stationId: String): Flow<Boolean>
    suspend fun contains(stationId: String): Boolean

    /** Adds [station] after all others. Does nothing if it is already in the library. */
    suspend fun add(station: RadioStation)
    suspend fun addCustom(details: StationDetails)

    /** Changes only the station's details. Does nothing if it is not in the library. */
    suspend fun edit(stationId: String, details: StationDetails)
    suspend fun remove(stationId: String)

    /** Saves the user's own order, given as station ids from first to last. */
    suspend fun reorder(stationIds: List<String>)
    suspend fun setVolume(stationId: String, volumeLevel: Float)

    /** Saves [station] as given: in place if it is already in the library, else after all others. */
    suspend fun import(station: LibraryStation)
}
