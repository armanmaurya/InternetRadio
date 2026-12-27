package com.armanmaurya.internetradio.domain.library.usecase

import com.armanmaurya.internetradio.domain.controller.ScheduleController
import com.armanmaurya.internetradio.domain.library.repository.LibraryRepository
import com.armanmaurya.internetradio.domain.repository.ScheduleRepository
import com.armanmaurya.internetradio.domain.repository.TrackHistoryRepository
import com.armanmaurya.internetradio.domain.sync.repository.StationSyncRepository
import javax.inject.Inject

/**
 * Schedules only use library stations, so removing a station also cancels and deletes its schedules.
 * While sync is on, its saved songs go too, and sync removes them from the account and the other
 * devices. Without sync they stay, and show again once the station is added back.
 * Its home screen shortcut is disabled by [com.armanmaurya.internetradio.domain.controller.ShortcutController]
 * once the library changes.
 */
class RemoveStationFromLibraryUseCase @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val trackHistoryRepository: TrackHistoryRepository,
    private val scheduleRepository: ScheduleRepository,
    private val scheduleController: ScheduleController,
    private val stationSync: StationSyncRepository
) {
    suspend operator fun invoke(stationUuid: String) {
        scheduleRepository.getSchedulesForStation(stationUuid).forEach { schedule ->
            scheduleController.cancel(schedule.id)
        }
        scheduleRepository.deleteSchedulesForStation(stationUuid)
        if (stationSync.isOn()) trackHistoryRepository.removeStarredTracksForStation(stationUuid)
        libraryRepository.remove(stationUuid)
    }

    /** How many saved songs removing [stationUuid] would remove too. */
    suspend fun countSongsToRemove(stationUuid: String): Int =
        if (stationSync.isOn()) trackHistoryRepository.getAllStarredTracksForStation(stationUuid).size else 0
}
