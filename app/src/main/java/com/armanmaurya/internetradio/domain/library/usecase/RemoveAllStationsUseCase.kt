package com.armanmaurya.internetradio.domain.library.usecase

import com.armanmaurya.internetradio.domain.library.repository.LibraryRepository
import com.armanmaurya.internetradio.domain.sync.repository.StationSyncRepository
import javax.inject.Inject

/**
 * Empties the library, cancelling every station's schedules as removing one by hand does. With
 * [everywhere] false, sync is turned off first, so the account and other devices keep theirs.
 */
class RemoveAllStationsUseCase @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val removeStation: RemoveStationFromLibraryUseCase,
    private val stationSync: StationSyncRepository
) {
    suspend operator fun invoke(everywhere: Boolean) {
        if (!everywhere) stationSync.setEnabled(false)
        libraryRepository.getLibraryStations().forEach { removeStation(it.id) }
    }
}
