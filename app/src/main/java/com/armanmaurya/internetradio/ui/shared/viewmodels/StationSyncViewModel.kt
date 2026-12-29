package com.armanmaurya.internetradio.ui.shared.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.armanmaurya.internetradio.domain.sync.model.StationSyncState
import com.armanmaurya.internetradio.domain.sync.repository.StationSyncRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Backs the station sync part of the Account screen. */
@HiltViewModel
class StationSyncViewModel @Inject constructor(
    private val syncRepository: StationSyncRepository
) : ViewModel() {

    val state: StateFlow<StationSyncState> =
        syncRepository.state.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StationSyncState.Off)

    /** Emits when the review should open by itself: the user has just signed in or turned sync on. */
    val reviewNow: Flow<Unit> = syncRepository.reviewNow

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch { syncRepository.setEnabled(enabled) }
    }

    fun syncNow() {
        viewModelScope.launch { syncRepository.sync() }
    }

    fun fixIds() {
        viewModelScope.launch { syncRepository.fixIds() }
    }
}
