package com.armanmaurya.internetradio.ui.shared.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.armanmaurya.internetradio.domain.library.repository.LibraryRepository
import com.armanmaurya.internetradio.domain.library.usecase.RemoveAllStationsUseCase
import com.armanmaurya.internetradio.domain.sync.model.StationSyncState
import com.armanmaurya.internetradio.domain.sync.model.StationSyncStatus
import com.armanmaurya.internetradio.domain.sync.repository.StationSyncRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Backs each station's sync status and the library-wide actions on the Library tab. */
@HiltViewModel
class LibrarySyncViewModel @Inject constructor(
    private val syncRepository: StationSyncRepository,
    private val removeAllStations: RemoveAllStationsUseCase,
    libraryRepository: LibraryRepository
) : ViewModel() {

    /** The whole library, whatever the search and filters show. */
    val stationCount: StateFlow<Int> = libraryRepository.getStations()
        .map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val statuses: StateFlow<Map<String, StationSyncStatus>> = syncRepository.stationStatuses
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val syncOn: StateFlow<Boolean> = syncRepository.state
        .map { it is StationSyncState.On }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    fun setDeviceOnly(stationId: String, deviceOnly: Boolean) {
        viewModelScope.launch { syncRepository.setDeviceOnly(stationId, deviceOnly) }
    }

    fun removeAll(everywhere: Boolean) {
        viewModelScope.launch { removeAllStations(everywhere) }
    }
}
