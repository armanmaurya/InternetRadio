package com.armanmaurya.internetradio.ui.shared.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.armanmaurya.internetradio.domain.library.repository.LibraryRepository
import com.armanmaurya.internetradio.domain.library.usecase.RemoveAllStationsUseCase
import com.armanmaurya.internetradio.domain.sync.model.StationSyncResult
import com.armanmaurya.internetradio.domain.sync.model.StationSyncState
import com.armanmaurya.internetradio.domain.sync.model.StationSyncStatus
import com.armanmaurya.internetradio.domain.sync.repository.StationSyncRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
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

    /** Stations changed here and on the account, which the user has to review. */
    val conflicts: StateFlow<Int> = syncRepository.state
        .map { (it as? StationSyncState.On)?.conflicts ?: 0 }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private val _syncing = MutableStateFlow(false)
    /** True during a sync the user asked for here; syncs in the background don't show. */
    val syncing: StateFlow<Boolean> = _syncing.asStateFlow()

    private val _syncResults = Channel<StationSyncResult>(Channel.BUFFERED)
    /** How each sync the user asked for here ended. */
    val syncResults: Flow<StationSyncResult> = _syncResults.receiveAsFlow()

    fun syncNow() {
        if (!_syncing.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            val result = try {
                syncRepository.sync()
            } finally {
                _syncing.value = false
            }
            _syncResults.send(result)
        }
    }

    fun removeAll(everywhere: Boolean) {
        viewModelScope.launch { removeAllStations(everywhere) }
    }
}
