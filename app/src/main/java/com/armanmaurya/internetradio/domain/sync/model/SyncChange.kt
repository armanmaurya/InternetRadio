package com.armanmaurya.internetradio.domain.sync.model

/** One change sent to the account. Each says what it was based on, so the server can spot conflicts. */
sealed interface SyncChange {
    val id: String

    data class Add(val item: SyncItem) : SyncChange {
        override val id get() = item.id
    }

    data class Edit(override val id: String, val fields: List<FieldEdit>) : SyncChange

    data class Move(override val id: String, val from: String, val to: String) : SyncChange

    /** [station] and [position] are the account's copy as the device last saw it. */
    data class Remove(override val id: String, val station: SyncStation, val position: String) : SyncChange
}

data class FieldEdit(val field: StationField, val from: Any, val to: Any)

/** The server's answer to a sync. */
data class SyncResponse(
    val version: Long,
    /** [stations] is the whole library, not only what changed. */
    val full: Boolean,
    /** Stations changed after `since`, and the account's side of every conflict. */
    val stations: List<SyncItem>,
    val removed: List<String>,
    val refused: List<SyncRefusal> = emptyList()
)

data class SyncRefusal(
    /** The change's place in the request. */
    val index: Int,
    val id: String,
    /** "invalid" or "library_full". */
    val reason: String
)

/** A change the server refused, remembered so it is not sent again unchanged. */
data class RefusedChange(val id: String, val op: String, val reason: String, val hash: String)

enum class FirstSyncChoice {
    /** Add this device's stations to the account; the account's version wins for stations both have. */
    ADD,
    /** Make this device's library the account's. */
    REPLACE
}
