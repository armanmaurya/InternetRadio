package com.armanmaurya.internetradio.domain.sync.repository

import com.armanmaurya.internetradio.domain.sync.model.FirstSyncChoice
import com.armanmaurya.internetradio.domain.sync.model.StationSyncResult
import com.armanmaurya.internetradio.domain.sync.model.StationSyncState
import com.armanmaurya.internetradio.domain.sync.model.StationSyncStatus
import kotlinx.coroutines.flow.Flow

/**
 * Keeps the station library the same as the account's, only while signed in. Off unless the
 * user turns it on.
 */
interface StationSyncRepository {
    val state: Flow<StationSyncState>

    /** Each library station's place with the account, by ID; empty while sync is off. */
    val stationStatuses: Flow<Map<String, StationSyncStatus>>

    /**
     * Turns sync on or off. Turning it off forgets everything kept for syncing, like
     * [disconnect]: nothing done while it is off is sent, and turning it on is a first sync.
     */
    suspend fun setEnabled(enabled: Boolean)

    /**
     * Keeps a station on this device only, or syncs it again. Keeping it here removes it from the
     * account if the account has it; syncing it again sends it as this device has it.
     */
    suspend fun setDeviceOnly(stationId: String, deviceOnly: Boolean)

    /**
     * Sends what changed here and takes what changed on the account. With [onlyIfChanged], it
     * does nothing unless something here changed, so editing the library doesn't fetch every time.
     */
    suspend fun sync(onlyIfChanged: Boolean = false): StationSyncResult

    /**
     * Gives stations whose ID can't sync a new one, keeping their history and schedules, then
     * syncs them.
     */
    suspend fun fixIds(): StationSyncResult

    /**
     * Forgets everything kept for syncing, on signing out or deleting the account. Nothing done
     * while signed out is ever sent: signing in again starts with a first sync.
     */
    suspend fun disconnect()

    /** Answers the first sync's question and finishes the first sync. */
    suspend fun choose(choice: FirstSyncChoice): StationSyncResult
}
