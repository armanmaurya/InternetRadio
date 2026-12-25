package com.armanmaurya.internetradio.domain.sync.model

import com.armanmaurya.internetradio.domain.cloud.model.CloudError

/** Where station sync stands, for the Account screen. */
sealed interface StationSyncState {
    /** Signed out, no server in this build, or the user has not turned sync on. */
    data object Off : StationSyncState

    data class On(
        val syncing: Boolean,
        /** Milliseconds since the epoch, or null before the first sync. */
        val lastSyncedAt: Long?,
        /** Why the last sync failed, if it did; it is tried again later. */
        val error: CloudError?,
        /** Set when the first sync waits for the user to add or replace. */
        val choice: FirstSyncQuestion?,
        /** Stations whose last change the server refused; they are tried again once they change. */
        val notSynced: Int = 0,
        /** Some of [notSynced] were refused because the account holds as many stations as it can. */
        val accountFull: Boolean = false,
        /** Stations whose ID the server can't take, so they stay on this device until given new IDs. */
        val unsyncable: Int = 0
    ) : StationSyncState
}

/** What the first sync with an account that already has stations asks. */
data class FirstSyncQuestion(
    val accountStations: Int,
    val deviceStations: Int,
    /** Stations "add" would remove here, because the account removed them before. */
    val removedByAdd: Int
)

/** How one sync ended. */
sealed interface StationSyncResult {
    data object Synced : StationSyncResult
    data class NeedsChoice(val question: FirstSyncQuestion) : StationSyncResult
    data class Failed(val error: CloudError) : StationSyncResult

    /** Sync is off, signed out, or there is no server. */
    data object Off : StationSyncResult
}
