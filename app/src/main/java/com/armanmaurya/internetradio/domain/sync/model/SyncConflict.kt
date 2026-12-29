package com.armanmaurya.internetradio.domain.sync.model

/**
 * What the user has to choose for a station, remembered between syncs. The station keeps this
 * device's version meanwhile, and nothing is sent to the account while any conflict is open.
 */
sealed interface OpenConflict {
    /** Details that changed both here and on the account. */
    data class Details(val fields: Set<StationField>) : OpenConflict

    /**
     * Another device removed the station while this one had changes or saved songs the account never
     * got. [before] is the station as both sides last had it.
     */
    data class Removed(val before: SyncStation) : OpenConflict
}

/** An [OpenConflict] with both sides, for showing it to the user. */
sealed interface SyncConflict {
    val id: String

    /** The station on this device. */
    val mine: SyncStation

    data class Changed(
        override val id: String,
        override val mine: SyncStation,
        val account: SyncStation,
        /** The details to choose. */
        val fields: List<StationField>
    ) : SyncConflict

    data class Removed(
        override val id: String,
        override val mine: SyncStation,
        val before: SyncStation,
        /** Songs saved on this device, which go with the station if it is removed. */
        val songs: Int
    ) : SyncConflict {
        /** What was changed here and never reached the account. */
        val unsent: List<StationField> get() = StationField.entries.filter { it.differs(before, mine) }
    }
}

/** What the user chose for [conflict], as it was shown to them. */
data class ConflictChoice(
    val conflict: SyncConflict,
    /** For a changed station: details to take from the account. This device's version of the others is kept. */
    val fromAccount: Set<StationField> = emptySet(),
    /** For a station removed elsewhere: remove it here too, instead of adding it to the account again. */
    val remove: Boolean = false
)
