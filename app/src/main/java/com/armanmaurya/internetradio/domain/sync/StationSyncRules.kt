package com.armanmaurya.internetradio.domain.sync

import com.armanmaurya.internetradio.domain.library.model.Positions
import com.armanmaurya.internetradio.domain.sync.model.FieldEdit
import com.armanmaurya.internetradio.domain.sync.model.FirstSyncChoice
import com.armanmaurya.internetradio.domain.sync.model.RefusedChange
import com.armanmaurya.internetradio.domain.sync.model.StationField
import com.armanmaurya.internetradio.domain.sync.model.SyncChange
import com.armanmaurya.internetradio.domain.sync.model.StationSyncStatus
import com.armanmaurya.internetradio.domain.sync.model.SyncItem
import com.armanmaurya.internetradio.domain.sync.model.SyncResponse
import java.security.MessageDigest

/**
 * The rules for syncing the station library, as plain functions.
 *
 * The device keeps the account's copy of each station as it last saw it ("the copy"). What the
 * device changed is the difference between its library and the copy. Conflicts settle on the
 * device: the last device to sync wins, per field, per position, and for edit against remove.
 * It works because merging an answer never overwrites something the device changed: the copy
 * takes the account's value, the library keeps the device's, and the next [changes] sends it
 * again based on the account's value.
 *
 * A copy is a map from station ID to the account's station, or null when the account removed it.
 */
object StationSyncRules {
    const val MAX_CHANGES = 500

    /** Requests over 2 MiB are refused; this leaves room for the rest of the request. */
    const val MAX_CHANGE_BYTES = 2 * 1024 * 1024 - 4 * 1024

    private val syncableId = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")

    /** Only lowercase UUIDs sync: the server returns IDs that way, and other IDs would never match. */
    fun isSyncable(id: String) = syncableId.matches(id)

    /** Positions longer than this get the whole order spaced out again, well before the server's limit of 100. */
    const val MAX_POSITION_LENGTH = 50

    /** The server's reason for refusing a station because the account is full. */
    const val LIBRARY_FULL = "library_full"

    /**
     * New positions for stations whose position is missing or invalid, keeping the library's
     * order. Moving stations into the same gap again and again makes positions longer, so once
     * one passes [MAX_POSITION_LENGTH], every station gets a short, evenly spaced position.
     */
    fun positionFixes(library: List<SyncItem>): Map<String, String> {
        val ordered = library.sortedWith(compareBy({ it.position }, { it.id }))
        if (library.any { it.position.length > MAX_POSITION_LENGTH }) {
            return ordered.map { it.id }.zip(Positions.spread(ordered.size))
                .filter { (id, position) -> library.first { it.id == id }.position != position }
                .toMap()
        }
        return Positions.reassign(ordered.map { it.id }, library.associate { it.id to it.position })
    }

    /**
     * What the device changed since the copy, removes first so that they free room on the account.
     * Stations the account removed but the device still has are added again: the device syncs last,
     * so it wins.
     */
    fun changes(library: List<SyncItem>, copy: Map<String, SyncItem?>): List<SyncChange> {
        val local = library.filter { isSyncable(it.id) }
        val localIds = local.map { it.id }.toSet()
        val removes = copy.values.filterNotNull()
            .filter { it.id !in localIds }
            .sortedBy { it.id }
            .map { SyncChange.Remove(it.id, it.station, it.position) }
        val adds = mutableListOf<SyncChange>()
        val moves = mutableListOf<SyncChange>()
        val edits = mutableListOf<SyncChange>()
        for (item in local) {
            val base = copy[item.id]
            if (base == null) {
                adds += SyncChange.Add(item)
                continue
            }
            if (item.position != base.position) moves += SyncChange.Move(item.id, base.position, item.position)
            val fields = StationField.entries.mapNotNull { field ->
                val from = field.get(base.station)
                val to = field.get(item.station)
                if (from != to) FieldEdit(field, from, to) else null
            }
            if (fields.isNotEmpty()) edits += SyncChange.Edit(item.id, fields)
        }
        return removes + adds + moves + edits
    }

    /**
     * The changes to send next: at most [MAX_CHANGES], and at most [maxBytes] as measured by
     * [size]. Changes the server refused before are left out until they differ.
     */
    fun nextBatch(
        changes: List<SyncChange>,
        refused: Collection<RefusedChange>,
        size: (SyncChange) -> Int,
        maxBytes: Int = MAX_CHANGE_BYTES
    ): List<SyncChange> {
        val refusedHashes = refused.associate { it.id to it.hash }
        val batch = mutableListOf<SyncChange>()
        var bytes = 0
        for (change in changes) {
            if (refusedHashes[change.id] == hash(change)) continue
            val changeBytes = size(change)
            if (batch.size == MAX_CHANGES || (batch.isNotEmpty() && bytes + changeBytes > maxBytes)) break
            batch += change
            bytes += changeBytes
        }
        return batch
    }

    /** Identifies a change, so a refused one is only sent again once it differs. */
    fun hash(change: SyncChange): String =
        MessageDigest.getInstance("SHA-256").digest(change.toString().toByteArray())
            .joinToString("") { "%02x".format(it) }

    fun op(change: SyncChange) = when (change) {
        is SyncChange.Add -> "add"
        is SyncChange.Edit -> "edit"
        is SyncChange.Move -> "move"
        is SyncChange.Remove -> "remove"
    }

    /** What to write after an answer. Library writes change only the synced details and position. */
    data class Merge(
        val libraryWrites: List<SyncItem>,
        val libraryDeletes: List<String>,
        /** Copy entries to store; null means the account removed the station. */
        val copy: Map<String, SyncItem?>,
        /** The copy is the whole account now: drop entries that are not in [copy]. */
        val replaceCopy: Boolean,
        val refused: List<RefusedChange>,
        /** Stations whose earlier refusal no longer applies. */
        val clearRefused: List<String>,
        /** A station was removed, so changes refused for a full library may fit now. */
        val clearLibraryFull: Boolean,
        val since: Long
    )

    /**
     * Merges the answer to [sent] into the library and the copy. The account's value is taken
     * wherever the device did not change it; where it did, the device's value stays and is sent
     * again. [since] is the version the request was based on.
     */
    fun merge(
        library: List<SyncItem>,
        copy: Map<String, SyncItem?>,
        sent: List<SyncChange>,
        response: SyncResponse,
        since: Long
    ): Merge {
        // A whole library after a newer version means the server was restored from a backup:
        // nothing the device has can be trusted to be on the account, so all of it is sent again.
        val restored = response.full && since > 0
        val base = if (restored) emptyMap() else copy
        val local = library.filter { isSyncable(it.id) }.associateBy { it.id }
        val writes = mutableListOf<SyncItem>()
        val deletes = mutableListOf<String>()
        val newCopy = linkedMapOf<String, SyncItem?>()

        for (account in response.stations) {
            newCopy[account.id] = account
            val mine = local[account.id]
            val known = base[account.id]
            if (mine == null) {
                // Removed on the device: it wins, and removes the account's version next time.
                if (known == null) writes += account
                continue
            }
            if (known == null) continue // Added on the device: it wins, and sends its version.
            var station = mine.station
            for (field in StationField.entries) {
                if (field.get(mine.station) == field.get(known.station)) {
                    station = field.set(station, field.get(account.station))
                }
            }
            val position = if (mine.position == known.position) account.position else mine.position
            val merged = mine.copy(station = station, position = position)
            if (merged != mine) writes += merged
        }
        for (id in response.removed) {
            newCopy[id] = null
            val mine = local[id] ?: continue
            val known = base[id] ?: continue
            // Changed on the device: it wins, and adds it back next time.
            if (mine.sameAs(known)) deletes += id
        }

        val refusedIndexes = response.refused.associateBy { it.index }
        val refused = response.refused.mapNotNull { refusal ->
            val change = sent.getOrNull(refusal.index) ?: return@mapNotNull null
            RefusedChange(change.id, op(change), refusal.reason, hash(change))
        }
        val clearRefused = sent.filterIndexed { index, _ -> index !in refusedIndexes }.map { it.id }
            .filter { id -> refused.none { it.id == id } }
            .distinct()

        return Merge(
            libraryWrites = writes,
            libraryDeletes = deletes,
            copy = newCopy,
            replaceCopy = restored,
            refused = refused,
            clearRefused = clearRefused,
            clearLibraryFull = response.removed.isNotEmpty(),
            since = response.version
        )
    }

    /** Where [item] stands with the account. [copy] is the account's version, if it has one. */
    fun status(item: SyncItem, copy: SyncItem?, refusedReason: String?, deviceOnly: Boolean): StationSyncStatus = when {
        deviceOnly -> StationSyncStatus.DEVICE_ONLY
        !isSyncable(item.id) -> StationSyncStatus.OLD_ID
        refusedReason == LIBRARY_FULL -> StationSyncStatus.ACCOUNT_FULL
        refusedReason != null -> StationSyncStatus.REFUSED
        copy != null && item.sameAs(copy) -> StationSyncStatus.SYNCED
        else -> StationSyncStatus.WAITING
    }

    /** Whether the first sync must ask the user to add or replace: only when both sides have stations. */
    fun needsChoice(library: List<SyncItem>, account: SyncResponse): Boolean =
        library.isNotEmpty() && account.stations.isNotEmpty()

    /** What to write for the first sync with an account, from its whole library. */
    data class FirstSync(
        val libraryWrites: List<SyncItem>,
        val libraryDeletes: List<String>,
        val copy: Map<String, SyncItem?>,
        val since: Long,
        /** Stations removed from this device because the account had removed them. */
        val removedHere: List<String>
    )

    /**
     * The first sync. Both choices take the account's version of stations both sides have, and
     * the account keeps every station. With [FirstSyncChoice.ADD], stations only this device has
     * go after the account's last one, except those the account removed on purpose, which are
     * removed here too. [changes] then sends the device's stations as adds.
     */
    fun firstSync(library: List<SyncItem>, account: SyncResponse, choice: FirstSyncChoice): FirstSync {
        val accountIds = account.stations.map { it.id }.toSet()
        val removedIds = account.removed.toSet()
        val copy = linkedMapOf<String, SyncItem?>()
        account.stations.forEach { copy[it.id] = it }
        account.removed.forEach { if (it !in accountIds) copy[it] = null }

        val writes = account.stations.filter { item ->
            val mine = library.find { it.id == item.id }
            mine == null || mine != item
        }.toMutableList()
        val deletes = mutableListOf<String>()
        val removedHere = mutableListOf<String>()

        val onlyHere = library.filter { it.id !in accountIds }
        when (choice) {
            FirstSyncChoice.REPLACE -> deletes += onlyHere.map { it.id }
            FirstSyncChoice.ADD -> {
                val kept = mutableListOf<SyncItem>()
                for (item in onlyHere.sortedWith(compareBy({ it.position }, { it.id }))) {
                    if (item.id in removedIds) {
                        deletes += item.id
                        removedHere += item.id
                    } else {
                        kept += item
                    }
                }
                var previous = account.stations.maxOfOrNull { it.position }
                if (previous != null) {
                    for (item in kept) {
                        val position = Positions.between(previous, null)
                        writes += item.copy(position = position)
                        previous = position
                    }
                }
            }
        }
        return FirstSync(writes, deletes, copy, account.version, removedHere)
    }
}
