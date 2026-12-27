package com.armanmaurya.internetradio.domain.sync.model

/** The details of a saved song that sync with the account, shaped as the server stores them. */
data class SyncTrack(
    /** The station it was playing on, which need not be in the library. */
    val stationId: String,
    val title: String,
    /** The title as the station sent it. */
    val rawTitle: String = "",
    val artist: String = "",
    val coverUrl: String = ""
)

/** A song the user saved. */
data class SavedTrack(
    /** The same on every device: see TrackSyncId. */
    val id: String,
    val track: SyncTrack,
    /** Milliseconds since the epoch. */
    val starredAt: Long
)
