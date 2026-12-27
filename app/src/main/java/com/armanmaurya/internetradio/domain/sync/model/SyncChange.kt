package com.armanmaurya.internetradio.domain.sync.model

/** One thing the user did, sent to the account. The server decides what becomes of it, and its answer says so. */
sealed interface SyncChange {
    val id: String

    data class Add(val item: SyncItem) : SyncChange {
        override val id get() = item.id
    }

    /** Says what each field was before, as does [Move]: the server leaves it out if another device was first. */
    data class Edit(override val id: String, val fields: List<FieldEdit>) : SyncChange

    data class Move(override val id: String, val from: String, val to: String) : SyncChange

    /** The server removes the station's saved songs with it. */
    data class Remove(override val id: String) : SyncChange
}

/** The same for a saved song. */
sealed interface TrackChange : SyncChange {
    data class Star(val item: SavedTrack) : TrackChange {
        override val id get() = item.id
    }

    /** Only what is new: empty details stay as the account has them. */
    data class Edit(
        override val id: String,
        val title: String = "",
        val artist: String = "",
        val coverUrl: String = ""
    ) : TrackChange

    data class Unstar(override val id: String) : TrackChange
}

data class FieldEdit(val field: StationField, val from: Any, val to: Any)

/** The server's answer to a sync. */
data class SyncResponse(
    val version: Long,
    /** [stations] is the whole library, not only what changed. */
    val full: Boolean,
    /** Stations changed after `since`, and the account's side of every station in the request. */
    val stations: List<SyncItem>,
    val removed: List<String>,
    val refused: List<SyncRefusal> = emptyList(),
    /** Saved songs changed after `since`, and the account's side of every song in the request. */
    val tracks: List<SavedTrack> = emptyList(),
    val removedTracks: List<String> = emptyList()
) {
    /** [sent] without what the server refused, which only this device has. */
    fun accepted(sent: List<SyncChange>): List<SyncChange> {
        val refusedAt = refused.mapTo(HashSet()) { it.index }
        return sent.filterIndexed { index, _ -> index !in refusedAt }
    }
}

data class SyncRefusal(
    /** The change's place in the request. */
    val index: Int,
    val id: String,
    /** "invalid" or "library_full". */
    val reason: String
)

/** A change the server refused, remembered so it is not sent again unchanged. */
data class RefusedChange(val id: String, val op: String, val reason: String, val hash: String)
