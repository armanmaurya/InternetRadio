package com.armanmaurya.internetradio.ui.shared.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.armanmaurya.internetradio.domain.sync.model.StationSyncResult
import com.armanmaurya.internetradio.domain.sync.model.StationSyncState
import com.armanmaurya.internetradio.domain.sync.repository.StationSyncRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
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

    private val reviewAfterSync = Channel<Unit>(Channel.CONFLATED)

    /**
     * Emits when the review should open by itself: the user has just signed in, turned sync on, or
     * asked for a sync that can't send anything before the review.
     */
    val reviewNow: Flow<Unit> = merge(syncRepository.reviewNow, reviewAfterSync.receiveAsFlow())

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch { syncRepository.setEnabled(enabled) }
    }

    fun syncNow() {
        viewModelScope.launch {
            if (syncRepository.sync() == StationSyncResult.NeedsReview) reviewAfterSync.send(Unit)
        }
    }

    fun fixIds() {
        viewModelScope.launch { syncRepository.fixIds() }
    }
}
