package com.armanmaurya.internetradio.ui.shared.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.armanmaurya.internetradio.domain.controller.ShortcutController
import com.armanmaurya.internetradio.domain.library.repository.LibraryRepository
import com.armanmaurya.internetradio.domain.repository.ScheduleRepository
import com.armanmaurya.internetradio.domain.library.usecase.RemoveStationFromLibraryUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

data class PendingStationRemoval(
    val stationUuid: String,
    val stationName: String,
    val scheduleCount: Int,
    val savedSongCount: Int,
    val hasShortcut: Boolean
)

/**
 * Every "remove from library" button goes through here. A station with schedules, a home screen
 * shortcut or saved songs that would go with it is held as [pendingRemoval] until the user confirms,
 * on phones in the app-wide sheet.
 */
@Singleton
class LibraryRemovalCoordinator @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val scheduleRepository: ScheduleRepository,
    private val shortcutController: ShortcutController,
    private val removeStationFromLibrary: RemoveStationFromLibraryUseCase
) {
    private val _pendingRemoval = MutableStateFlow<PendingStationRemoval?>(null)
    val pendingRemoval: StateFlow<PendingStationRemoval?> = _pendingRemoval.asStateFlow()

    suspend fun requestRemoval(stationUuid: String) {
        val schedules = scheduleRepository.getSchedulesForStation(stationUuid)
        val hasShortcut = shortcutController.hasShortcut(stationUuid)
        val savedSongCount = removeStationFromLibrary.countSongsToRemove(stationUuid)
        if (schedules.isEmpty() && !hasShortcut && savedSongCount == 0) {
            removeStationFromLibrary(stationUuid)
            return
        }
        val stationName = libraryRepository.getStation(stationUuid)?.name
            ?: schedules.firstOrNull()?.stationName
            ?: return
        _pendingRemoval.value = PendingStationRemoval(stationUuid, stationName, schedules.size, savedSongCount, hasShortcut)
    }

    /** The TV has no schedules screen, so it only asks when saved songs would go. */
    suspend fun requestRemovalOnTv(stationUuid: String) {
        if (removeStationFromLibrary.countSongsToRemove(stationUuid) > 0) requestRemoval(stationUuid)
        else removeStationFromLibrary(stationUuid)
    }

    suspend fun confirmRemoval(stationUuid: String) {
        _pendingRemoval.value = null
        removeStationFromLibrary(stationUuid)
    }

    fun dismissRemoval() {
        _pendingRemoval.value = null
    }
}

@HiltViewModel
class LibraryRemovalViewModel @Inject constructor(
    private val coordinator: LibraryRemovalCoordinator
) : ViewModel() {
    val pendingRemoval: StateFlow<PendingStationRemoval?> = coordinator.pendingRemoval

    fun confirmRemoval(stationUuid: String) {
        viewModelScope.launch { coordinator.confirmRemoval(stationUuid) }
    }

    fun dismissRemoval() = coordinator.dismissRemoval()
}
