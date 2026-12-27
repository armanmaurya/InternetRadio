package com.armanmaurya.internetradio.domain.sync

import com.armanmaurya.internetradio.domain.library.model.Positions
import com.armanmaurya.internetradio.domain.sync.model.FieldEdit
import com.armanmaurya.internetradio.domain.sync.model.RefusedChange
import com.armanmaurya.internetradio.domain.sync.model.StationField
import com.armanmaurya.internetradio.domain.sync.model.SyncChange
import com.armanmaurya.internetradio.domain.sync.model.StationSyncStatus
import com.armanmaurya.internetradio.domain.sync.model.SyncItem
import com.armanmaurya.internetradio.domain.sync.model.SyncResponse
import com.armanmaurya.internetradio.domain.sync.model.TrackChange
import java.security.MessageDigest

/**
 * The rules for syncing the station library, as plain functions.
 *
 * The account is right: the app sends what the user changed, and saves what the server answers. The
 * server takes the first change to arrive and leaves out one that no longer fits.
 *
 * To know what to send, the device keeps each station as the server last answered it ("the copy").
 * What the user changed is the difference between the library and the copy, so nothing has to be
 * recorded at the time.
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
     * What the user changed since the copy, removes first so that they free room on the account. A
     * station that is here although the account removed it was added again, so it is sent as new.
     */
    fun changes(library: List<SyncItem>, copy: Map<String, SyncItem?>): List<SyncChange> {
        val local = library.filter { isSyncable(it.id) }
        val localIds = local.map { it.id }.toSet()
        val removes = copy.filter { (id, known) -> known != null && id !in localIds }.keys.sorted()
            .map { SyncChange.Remove(it) }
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

    data class Refusals(
        val refused: List<RefusedChange>,
        /** Items whose earlier refusal no longer applies. */
        val cleared: List<String>
    )

    /** What the answer to [sent] says about each change, for stations and saved songs alike. */
    fun refusals(sent: List<SyncChange>, response: SyncResponse): Refusals {
        val refused = response.refused.mapNotNull { refusal ->
            val change = sent.getOrNull(refusal.index) ?: return@mapNotNull null
            RefusedChange(change.id, op(change), refusal.reason, hash(change))
        }
        val refusedIds = refused.mapTo(HashSet()) { it.id }
        return Refusals(refused, sent.map { it.id }.filter { it !in refusedIds }.distinct())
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
        is TrackChange.Star -> "star"
        is TrackChange.Edit -> "edit_track"
        is TrackChange.Unstar -> "unstar"
    }

    /** What to write after an answer. Library writes change only the synced details and position. */
    data class Merge(
        val libraryWrites: List<SyncItem>,
        val libraryDeletes: List<String>,
        /** Copy entries to store; null means the account removed the station. */
        val copy: Map<String, SyncItem?>,
        /** The copy is the whole account now: drop entries that are not in [copy]. */
        val replaceCopy: Boolean
    )

    /**
     * Saves the answer to [sent]: the account's version of a station is taken, and what the account
     * removed goes here too. Only what the user changed after the request was built stays, and
     * [changes] sends it next. [since] is the version the request was based on.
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
        val before = if (restored) emptyMap() else applied(copy, response.accepted(sent))
        val here = library.associateBy { it.id }
        val writes = response.stations.mapNotNull { account ->
            val mine = here[account.id]
            // Not here any more means removed since, which the next request says.
            if (mine == null) account.takeIf { it.id !in before }
            else merged(mine, before[account.id] ?: mine, account).takeIf { it != mine }
        }
        return Merge(
            libraryWrites = writes,
            // One that wasn't here when the request was built was added since.
            libraryDeletes = response.removed.filter { it in here && it in before },
            copy = response.stations.associateBy { it.id } + response.removed.associateWith { null },
            replaceCopy = restored
        )
    }

    /** The library as it was here when a request with [changes] was built: the copy with them applied. */
    private fun applied(copy: Map<String, SyncItem?>, changes: List<SyncChange>): Map<String, SyncItem> {
        val items = HashMap<String, SyncItem>()
        for ((id, item) in copy) if (item != null) items[id] = item
        for (change in changes) {
            val item = items[change.id]
            when (change) {
                is SyncChange.Add -> items[change.id] = change.item
                is SyncChange.Edit -> if (item != null) items[change.id] =
                    item.copy(station = change.fields.fold(item.station) { station, edit -> edit.field.set(station, edit.to) })
                is SyncChange.Move -> if (item != null) items[change.id] = item.copy(position = change.to)
                is SyncChange.Remove -> items -= change.id
                is TrackChange -> Unit
            }
        }
        return items
    }

    /** The account's version, except for what changed here since [before]. */
    private fun merged(mine: SyncItem, before: SyncItem, account: SyncItem): SyncItem {
        var station = mine.station
        for (field in StationField.entries) {
            if (field.get(mine.station) == field.get(before.station)) station = field.set(station, field.get(account.station))
        }
        return mine.copy(station = station, position = if (mine.position == before.position) account.position else mine.position)
    }

    /** Where [item] stands with the account. [copy] is the account's version, if it has one. */
    fun status(item: SyncItem, copy: SyncItem?, refusedReason: String?): StationSyncStatus = when {
        !isSyncable(item.id) -> StationSyncStatus.OLD_ID
        refusedReason == LIBRARY_FULL -> StationSyncStatus.ACCOUNT_FULL
        refusedReason != null -> StationSyncStatus.REFUSED
        copy != null && item.sameAs(copy) -> StationSyncStatus.SYNCED
        else -> StationSyncStatus.WAITING
    }

    /**
     * The first sync with an account, from its whole library. Both sides are joined without asking,
     * as if the account had known what is here: its version of a station is taken, and what it removed
     * goes. Stations only this device has go after the account's last one, and [changes] sends them.
     */
    fun firstSync(library: List<SyncItem>, account: SyncResponse): Merge {
        val merge = merge(library, copy = library.associateBy { it.id }, sent = emptyList(), response = account, since = 0)
        var last = account.stations.maxOfOrNull { it.position } ?: return merge
        val own = library.filter { it.id !in merge.copy }.sortedWith(compareBy({ it.position }, { it.id })).map { item ->
            last = Positions.between(last, null)
            item.copy(position = last)
        }
        return merge.copy(libraryWrites = merge.libraryWrites + own)
    }
}
