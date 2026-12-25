package com.armanmaurya.internetradio.ui.shared.viewmodels

import com.armanmaurya.internetradio.domain.library.model.Positions
import com.armanmaurya.internetradio.data.local.entity.StationEntity
import com.armanmaurya.internetradio.data.local.entity.toEntity
import com.armanmaurya.internetradio.data.local.entity.toLibraryStation
import com.armanmaurya.internetradio.domain.library.model.LibrarySortOption
import com.armanmaurya.internetradio.domain.library.model.LibraryStation
import com.armanmaurya.internetradio.domain.library.model.StationDetails
import com.armanmaurya.internetradio.domain.controller.ScheduleController
import com.armanmaurya.internetradio.domain.controller.ShortcutController
import com.armanmaurya.internetradio.domain.model.RadioStation
import com.armanmaurya.internetradio.domain.model.Schedule
import com.armanmaurya.internetradio.domain.library.repository.LibraryRepository
import com.armanmaurya.internetradio.domain.repository.ScheduleRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

internal class FakeLibraryRepository : LibraryRepository {
    val stationsFlow = MutableStateFlow<List<RadioStation>>(emptyList())
    val removedUuids = mutableListOf<String>()
    /** Stations saved with [import], by uuid. */
    val entities = mutableMapOf<String, StationEntity>()
    override fun getStations(sort: LibrarySortOption): Flow<List<RadioStation>> = stationsFlow
    override suspend fun getStation(stationId: String): RadioStation? =
        stationsFlow.value.find { it.stationUuid == stationId }
    override suspend fun getLibraryStations(): List<LibraryStation> =
        entities.values.sortedWith(compareBy({ it.position }, { it.stationUuid })).map { it.toLibraryStation() }
    override suspend fun getLibraryStation(stationId: String): LibraryStation? = entities[stationId]?.toLibraryStation()
    override fun isInLibrary(stationId: String): Flow<Boolean> = flowOf(false)
    override suspend fun contains(stationId: String): Boolean = false
    override suspend fun add(station: RadioStation) {}
    override suspend fun addCustom(details: StationDetails) {}
    override suspend fun edit(stationId: String, details: StationDetails) {}
    override suspend fun remove(stationId: String) {
        removedUuids += stationId
        entities.remove(stationId)
        stationsFlow.value = stationsFlow.value.filterNot { it.stationUuid == stationId }
    }
    override suspend fun reorder(stationIds: List<String>) {}
    override suspend fun setVolume(stationId: String, volumeLevel: Float) {}
    override suspend fun import(station: LibraryStation) {
        val position = entities[station.id]?.position
            ?: Positions.between(entities.values.maxOfOrNull { it.position }, null)
        entities[station.id] = station.toEntity(position)
    }
}

internal class FakeScheduleRepository : ScheduleRepository {
    val schedules = mutableListOf<Schedule>()
    override fun getAllSchedules(): Flow<List<Schedule>> = flowOf(schedules)
    override suspend fun getScheduleById(id: Int): Schedule? = schedules.find { it.id == id }
    override suspend fun getSchedulesForStation(stationUuid: String): List<Schedule> =
        schedules.filter { it.stationUuid == stationUuid }
    override suspend fun deleteSchedulesForStation(stationUuid: String) {
        schedules.removeAll { it.stationUuid == stationUuid }
    }
    override suspend fun insertSchedule(schedule: Schedule): Long {
        schedules += schedule
        return schedule.id.toLong()
    }
    override suspend fun updateSchedule(schedule: Schedule) {}
    override suspend fun deleteSchedule(schedule: Schedule) {
        schedules.removeAll { it.id == schedule.id }
    }
    override suspend fun updateScheduleStatus(id: Int, isEnabled: Boolean) {}
}

internal class FakeScheduleController : ScheduleController {
    val cancelledIds = mutableListOf<Int>()
    override fun schedule(schedule: Schedule) {}
    override fun cancel(scheduleId: Int) {
        cancelledIds += scheduleId
    }
    override fun snooze(scheduleId: Int, minutes: Int) {}
    override fun scheduleRecordingStop(stationUuid: String, durationMinutes: Int, keepPlayback: Boolean) {}
    override fun cancelRecordingStop(stationUuid: String) {}
    override fun schedulePlaybackStop(scheduleId: Int, durationMinutes: Int) {}
    override fun cancelPlaybackStop(scheduleId: Int) {}
}

internal class FakeShortcutController : ShortcutController {
    val shortcutUuids = mutableSetOf<String>()
    override fun initialize() {}
    override suspend fun hasShortcut(stationUuid: String): Boolean = stationUuid in shortcutUuids
    override fun pinStationShortcut(station: RadioStation): Boolean {
        shortcutUuids += station.stationUuid
        return true
    }
}
