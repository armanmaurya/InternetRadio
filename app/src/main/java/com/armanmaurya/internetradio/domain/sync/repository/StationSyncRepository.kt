package com.armanmaurya.internetradio.domain.sync.repository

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

    /** Whether [state] is on, without waiting for the rest of it. */
    suspend fun isOn(): Boolean

    /** Each library station's place with the account, by ID; empty while sync is off. */
    val stationStatuses: Flow<Map<String, StationSyncStatus>>

    /**
     * Turns sync on or off. Turning it off forgets everything kept for syncing, like [disconnect],
     * and turning it on is a first sync.
     */
    suspend fun setEnabled(enabled: Boolean)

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
     * Forgets everything kept for syncing, on signing out or deleting the account. From then on the
     * app is the same as on a device that was never signed in. Signing in again is a first sync, which
     * joins both sides and deletes nothing here: what was added while signed out reaches the account,
     * and what was removed while signed out comes back.
     */
    suspend fun disconnect()
}
