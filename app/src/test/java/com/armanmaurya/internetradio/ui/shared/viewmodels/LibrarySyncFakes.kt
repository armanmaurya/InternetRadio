package com.armanmaurya.internetradio.ui.shared.viewmodels

import com.armanmaurya.internetradio.data.repository.FakeSettingsRepository
import com.armanmaurya.internetradio.domain.library.usecase.RemoveAllStationsUseCase
import com.armanmaurya.internetradio.domain.library.usecase.RemoveStationFromLibraryUseCase
import com.armanmaurya.internetradio.domain.repository.StationRepository
import com.armanmaurya.internetradio.domain.sync.model.FirstSyncChoice
import com.armanmaurya.internetradio.domain.sync.model.StationSyncResult
import com.armanmaurya.internetradio.domain.sync.model.StationSyncState
import com.armanmaurya.internetradio.domain.sync.model.StationSyncStatus
import com.armanmaurya.internetradio.domain.sync.repository.StationSyncRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import okhttp3.OkHttpClient
import java.lang.reflect.Proxy

/** A sync runs until [answer] is completed. */
internal class FakeStationSyncRepository(on: Boolean = true) : StationSyncRepository {
    var syncs = 0
    var answer = CompletableDeferred<StationSyncResult>()

    override val state = MutableStateFlow(
        if (on) StationSyncState.On(syncing = false, lastSyncedAt = null, error = null, choice = null) else StationSyncState.Off
    )
    override val stationStatuses: Flow<Map<String, StationSyncStatus>> = flowOf(emptyMap())
    override suspend fun setEnabled(enabled: Boolean) {}
    override suspend fun setDeviceOnly(stationId: String, deviceOnly: Boolean) {}
    override suspend fun sync(onlyIfChanged: Boolean): StationSyncResult {
        syncs++
        return answer.await()
    }
    override suspend fun fixIds() = StationSyncResult.Off
    override suspend fun disconnect() {}
    override suspend fun choose(choice: FirstSyncChoice) = StationSyncResult.Off
}

private fun removeStation(library: FakeLibraryRepository) =
    RemoveStationFromLibraryUseCase(library, FakeScheduleRepository(), FakeScheduleController())

internal fun librarySyncViewModel(sync: StationSyncRepository): LibrarySyncViewModel {
    val library = FakeLibraryRepository()
    return LibrarySyncViewModel(sync, RemoveAllStationsUseCase(library, removeStation(library), sync), library)
}

/** The Library's view model over an empty library. */
internal fun emptyLibraryViewModel(): LibraryViewModel {
    val library = FakeLibraryRepository()
    val noStations = Proxy.newProxyInstance(
        StationRepository::class.java.classLoader, arrayOf(StationRepository::class.java)
    ) { _, method, _ -> error("Unexpected call to ${method.name}") } as StationRepository
    return LibraryViewModel(
        LibraryRemovalCoordinator(library, FakeScheduleRepository(), FakeShortcutController(), removeStation(library)), removeStation(library), library, FakeSettingsRepository(), noStations,
        RecordingTrackHistoryRepository(), OkHttpClient(), FakeFileSystemFacade(), FakeSystemFacade()
    )
}
