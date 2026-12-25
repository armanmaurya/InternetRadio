package com.armanmaurya.internetradio.domain.sync.repository

import com.armanmaurya.internetradio.domain.sync.model.FirstSyncChoice
import com.armanmaurya.internetradio.domain.sync.model.StationSyncResult
import com.armanmaurya.internetradio.domain.sync.model.StationSyncState
import kotlinx.coroutines.flow.Flow

/** Keeps the station library the same as the account's. Off unless the user turns it on. */
interface StationSyncRepository {
    val state: Flow<StationSyncState>

    suspend fun setEnabled(enabled: Boolean)

    /**
     * Sends what changed here and takes what changed on the account. With [onlyIfChanged], it
     * does nothing unless something here changed, so editing the library doesn't fetch every time.
     */
    suspend fun sync(onlyIfChanged: Boolean = false): StationSyncResult

    /** Answers the first sync's question and finishes the first sync. */
    suspend fun choose(choice: FirstSyncChoice): StationSyncResult
}
