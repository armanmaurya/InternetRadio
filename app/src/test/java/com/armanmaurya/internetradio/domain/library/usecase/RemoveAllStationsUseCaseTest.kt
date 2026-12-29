package com.armanmaurya.internetradio.domain.library.usecase

import com.armanmaurya.internetradio.data.local.entity.StarredTrackEntity
import com.armanmaurya.internetradio.data.local.entity.StationEntity
import com.armanmaurya.internetradio.domain.model.Schedule
import com.armanmaurya.internetradio.domain.model.ScheduleType
import com.armanmaurya.internetradio.domain.sync.model.ConflictChoice
import com.armanmaurya.internetradio.domain.sync.model.StationSyncResult
import com.armanmaurya.internetradio.domain.sync.model.StationSyncState
import com.armanmaurya.internetradio.domain.sync.model.StationSyncStatus
import com.armanmaurya.internetradio.domain.sync.model.SyncConflict
import com.armanmaurya.internetradio.domain.sync.repository.StationSyncRepository
import com.armanmaurya.internetradio.ui.shared.viewmodels.FakeLibraryRepository
import com.armanmaurya.internetradio.ui.shared.viewmodels.FakeScheduleController
import com.armanmaurya.internetradio.ui.shared.viewmodels.FakeScheduleRepository
import com.armanmaurya.internetradio.ui.shared.viewmodels.RecordingTrackHistoryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class RemoveAllStationsUseCaseTest {

    private val events = mutableListOf<String>()

    private val library = FakeLibraryRepository()
    private val schedules = FakeScheduleRepository()
    private val alarms = FakeScheduleController()
    private val songs = RecordingTrackHistoryRepository()
    private var syncIsOn = true
    private val sync = object : StationSyncRepository {
        override val state: Flow<StationSyncState> = flowOf(StationSyncState.Off)
        override suspend fun isOn() = syncIsOn
        override val stationStatuses: Flow<Map<String, StationSyncStatus>> = flowOf(emptyMap())
        override val conflicts: Flow<List<SyncConflict>> = flowOf(emptyList())
        override val reviewNow: Flow<Unit> = flowOf()
        override suspend fun resolve(choices: List<ConflictChoice>) {}
        override suspend fun setEnabled(enabled: Boolean) {
            events += "sync $enabled after ${library.removedUuids.size} removed"
            syncIsOn = enabled
        }
        override suspend fun sync(onlyIfChanged: Boolean) = StationSyncResult.Off
        override suspend fun fixIds() = StationSyncResult.Off
        override suspend fun disconnect() {}
    }
    private val removeAll = RemoveAllStationsUseCase(
        library, RemoveStationFromLibraryUseCase(library, songs, schedules, alarms, sync), sync
    )

    private fun saveSong(stationId: String) {
        songs.starred[stationId] =
            listOf(StarredTrackEntity(stationUuid = stationId, trackTitle = "Song", rawTrackTitle = "Song", starredAt = 1))
    }

    private fun given(vararg ids: String) {
        ids.forEachIndexed { i, id -> library.entities[id] = StationEntity(id, id, "http://$id", isFavorite = true, position = "$i") }
    }

    @Test
    fun `removing everywhere leaves sync on and cancels schedules`() = runBlocking {
        given("a", "b")
        schedules.schedules += Schedule(id = 7, stationUuid = "a", stationName = "a", type = ScheduleType.RECORD)
        removeAll(everywhere = true)
        assertEquals(emptyList<String>(), events)
        assertEquals(listOf("a", "b"), library.removedUuids)
        assertEquals(listOf(7), alarms.cancelledIds)
        assertEquals(emptyList<Schedule>(), schedules.schedules)
    }

    @Test
    fun `removing from this device only turns sync off first`() = runBlocking {
        given("a", "b")
        removeAll(everywhere = false)
        assertEquals(listOf("sync false after 0 removed"), events)
        assertEquals(listOf("a", "b"), library.removedUuids)
    }

    @Test
    fun `saved songs go too everywhere, but stay when only this device loses its stations`() = runBlocking {
        given("a", "b")
        saveSong("a")
        saveSong("not in the library")
        removeAll(everywhere = true)
        assertEquals(setOf("not in the library"), songs.starred.keys)

        given("a")
        saveSong("a")
        removeAll(everywhere = false)
        assertEquals(setOf("a", "not in the library"), songs.starred.keys)
    }
}
