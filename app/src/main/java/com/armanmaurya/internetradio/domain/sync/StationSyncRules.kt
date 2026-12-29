package com.armanmaurya.internetradio.domain.sync

import com.armanmaurya.internetradio.domain.library.model.Positions
import com.armanmaurya.internetradio.domain.sync.model.ConflictChoice
import com.armanmaurya.internetradio.domain.sync.model.FieldEdit
import com.armanmaurya.internetradio.domain.sync.model.OpenConflict
import com.armanmaurya.internetradio.domain.sync.model.RefusedChange
import com.armanmaurya.internetradio.domain.sync.model.StationField
import com.armanmaurya.internetradio.domain.sync.model.SyncChange
import com.armanmaurya.internetradio.domain.sync.model.StationSyncStatus
import com.armanmaurya.internetradio.domain.sync.model.SyncConflict
import com.armanmaurya.internetradio.domain.sync.model.SyncItem
import com.armanmaurya.internetradio.domain.sync.model.SyncResponse
import com.armanmaurya.internetradio.domain.sync.model.TrackChange
import java.security.MessageDigest

/**
 * The rules for syncing the station library, as plain functions.
 *
 * The app sends what the user changed, and saves what the server answers. The server takes the first
 * change to arrive and leaves out one that no longer fits. What this device changed too is never
 * replaced by the answer: it becomes an [OpenConflict], which stays here until the user chooses.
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
     * What [conflicts] says is still open is left out.
     */
    fun changes(
        library: List<SyncItem>,
        copy: Map<String, SyncItem?>,
        conflicts: Map<String, OpenConflict> = emptyMap()
    ): List<SyncChange> {
        val local = library.filter { isSyncable(it.id) }
        val localIds = local.map { it.id }.toSet()
        val removes = copy.filter { (id, known) -> known != null && id !in localIds }.keys.sorted()
            .map { SyncChange.Remove(it) }
        val adds = mutableListOf<SyncChange>()
        val moves = mutableListOf<SyncChange>()
        val edits = mutableListOf<SyncChange>()
        for (item in local) {
            val base = copy[item.id]
            val conflict = conflicts[item.id]
            if (base == null) {
                if (conflict !is OpenConflict.Removed) adds += SyncChange.Add(item)
                continue
            }
            val open = (conflict as? OpenConflict.Details)?.fields.orEmpty()
            if (item.position != base.position) moves += SyncChange.Move(item.id, base.position, item.position)
            val fields = StationField.entries.mapNotNull { field ->
                val from = field.get(base.station)
                val to = field.get(item.station)
                if (from != to && field !in open) FieldEdit(field, from, to) else null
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
        val replaceCopy: Boolean,
        /** Everything the user has to choose from now on, by station ID. */
        val conflicts: Map<String, OpenConflict>
    )

    /**
     * Saves the answer to [sent]: what only the account changed is taken, and what it removed goes
     * here too. What the user changed after the request was built stays, and [changes] sends it next.
     * What changed on both sides stays too, but as a conflict, like the [conflicts] still open.
     *
     * [since] is the version the request was based on. [unsentSongs] are the stations with saved
     * songs that the account doesn't have.
     */
    fun merge(
        library: List<SyncItem>,
        copy: Map<String, SyncItem?>,
        sent: List<SyncChange>,
        response: SyncResponse,
        since: Long,
        conflicts: Map<String, OpenConflict> = emptyMap(),
        unsentSongs: Set<String> = emptySet()
    ): Merge {
        // A whole library after a newer version means the server was restored from a backup:
        // nothing the device has can be trusted to be on the account, so it is joined as at first.
        val restored = response.full && since > 0
        val known = if (restored) emptyMap() else copy
        val before = if (restored) emptyMap() else applied(copy, response.accepted(sent))
        val here = library.associateBy { it.id }
        val open = HashMap(conflicts)

        val writes = response.stations.mapNotNull { account ->
            val mine = here[account.id]
            // Not here any more means removed since, which the next request says.
            if (mine == null) return@mapNotNull account.takeIf { it.id !in before }
            val asked = (conflicts[account.id] as? OpenConflict.Details)?.fields.orEmpty()
            val joined = join(mine, known[account.id], before[account.id], account, asked)
            if (joined.open.isEmpty()) open -= account.id else open[account.id] = OpenConflict.Details(joined.open)
            joined.item.takeIf { it != mine }
        }

        val deletes = mutableListOf<String>()
        for (id in response.removed) {
            val mine = here[id] ?: continue
            // One that wasn't here when the request was built was added since.
            val asSent = before[id] ?: continue
            val base = known[id] ?: asSent
            val changed = StationField.entries.any { it.differs(mine.station, base.station) }
            if (changed || id in unsentSongs) open[id] = OpenConflict.Removed(base.station) else deletes += id
        }

        val newCopy = response.stations.associateBy { it.id } + response.removed.associateWith { null }
        return Merge(
            libraryWrites = writes,
            libraryDeletes = deletes,
            copy = newCopy,
            replaceCopy = restored,
            conflicts = stillOpen(
                library = (here + writes.associateBy { it.id } - deletes.toSet()).values,
                copy = known + newCopy,
                conflicts = open
            )
        )
    }

    private class Joined(val item: SyncItem, val open: Set<StationField>)

    /**
     * [mine] with what only the account changed. [base] is what both sides last had, or null if this
     * device never knew the station from the account; [before] is the station as this device had it
     * when the request was built; [asked] are the details the user already has to choose.
     */
    private fun join(
        mine: SyncItem, base: SyncItem?, before: SyncItem?, account: SyncItem, asked: Set<StationField>
    ): Joined {
        var station = mine.station
        val open = mutableSetOf<StationField>()
        for (field in StationField.entries) {
            val here = field.get(mine.station)
            val there = field.get(account.station)
            when {
                !field.differs(mine.station, account.station) -> station = field.set(station, there)
                // Only this device changed it, so it is sent next.
                field !in asked && before != null && there == field.get(before.station) -> Unit
                base != null && here == field.get(base.station) -> station = field.set(station, there)
                else -> open += field
            }
        }
        // The order isn't worth a question: the account's counts, unless it was changed just now.
        val position = if (mine.position == (before ?: mine).position) account.position else mine.position
        return Joined(mine.copy(station = station, position = position), open)
    }

    /** [conflicts] without those that are over, as the station is gone here or both sides are the same now. */
    fun stillOpen(
        library: Collection<SyncItem>, copy: Map<String, SyncItem?>, conflicts: Map<String, OpenConflict>
    ): Map<String, OpenConflict> {
        if (conflicts.isEmpty()) return conflicts
        val here = library.associateBy { it.id }
        return conflicts.mapNotNull { (id, conflict) ->
            val mine = here[id] ?: return@mapNotNull null
            val account = copy[id]
            when (conflict) {
                is OpenConflict.Removed -> conflict.takeIf { account == null }
                is OpenConflict.Details -> account
                    ?.let { conflict.fields.filterTo(LinkedHashSet()) { field -> field.differs(mine.station, it.station) } }
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { OpenConflict.Details(it) }
            }?.let { id to it }
        }.toMap()
    }

    /** The [conflicts] with both sides, in the library's order. [songs] counts each station's saved songs. */
    fun describe(
        library: List<SyncItem>, copy: Map<String, SyncItem?>, conflicts: Map<String, OpenConflict>, songs: Map<String, Int>
    ): List<SyncConflict> {
        val open = stillOpen(library, copy, conflicts)
        return library.sortedWith(compareBy({ it.position }, { it.id })).mapNotNull { mine ->
            when (val conflict = open[mine.id]) {
                null -> null
                is OpenConflict.Removed ->
                    SyncConflict.Removed(mine.id, mine.station, conflict.before, songs[mine.id] ?: 0)
                is OpenConflict.Details -> copy[mine.id]?.let { account ->
                    SyncConflict.Changed(mine.id, mine.station, account.station, StationField.entries.filter { it in conflict.fields })
                }
            }
        }
    }

    /** What the user's choices do to the library. */
    data class Resolution(
        val writes: List<SyncItem>,
        /** Stations to remove here, with their songs. */
        val removes: List<String>,
        /** What is still open. */
        val conflicts: Map<String, OpenConflict>
    )

    /**
     * Settles what the user chose. Details kept from this device need no write: once they are no
     * longer open, [changes] sends them. A choice only counts for what the user was shown, so where
     * the account changed again since, the conflict stays open.
     */
    fun resolve(
        library: List<SyncItem>, copy: Map<String, SyncItem?>, conflicts: Map<String, OpenConflict>, choices: List<ConflictChoice>
    ): Resolution {
        val here = library.associateBy { it.id }
        val open = HashMap(conflicts)
        val writes = mutableListOf<SyncItem>()
        val removes = mutableListOf<String>()
        for (choice in choices) {
            val shown = choice.conflict
            val mine = here[shown.id] ?: continue
            when (val conflict = conflicts[shown.id]) {
                null -> Unit
                is OpenConflict.Removed -> if (shown is SyncConflict.Removed) {
                    open -= shown.id
                    if (choice.remove) removes += shown.id
                }
                is OpenConflict.Details -> {
                    val account = copy[shown.id]?.station ?: continue
                    if (shown !is SyncConflict.Changed) continue
                    val settled = shown.fields.filter { it in conflict.fields && !it.differs(shown.account, account) }
                    val station = settled.filter { it in choice.fromAccount }
                        .fold(mine.station) { station, field -> field.set(station, field.get(account)) }
                    if (station != mine.station) writes += mine.copy(station = station)
                    open[shown.id] = OpenConflict.Details(conflict.fields - settled.toSet())
                }
            }
        }
        val after = (here + writes.associateBy { it.id } - removes.toSet()).values
        return Resolution(writes, removes, stillOpen(after, copy, open))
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

    /** Where [item] stands with the account. [copy] is the account's version, if it has one. */
    fun status(
        item: SyncItem, copy: SyncItem?, refusedReason: String?, inConflict: Boolean = false
    ): StationSyncStatus = when {
        !isSyncable(item.id) -> StationSyncStatus.OLD_ID
        inConflict -> StationSyncStatus.CONFLICT
        refusedReason == LIBRARY_FULL -> StationSyncStatus.ACCOUNT_FULL
        refusedReason != null -> StationSyncStatus.REFUSED
        copy != null && item.sameAs(copy) -> StationSyncStatus.SYNCED
        else -> StationSyncStatus.WAITING
    }

    /**
     * The first sync with an account, from its whole library. Both sides are joined and nothing here
     * is deleted. Where a station differs, the user has to choose. Stations only this device has go
     * after the account's last one, and [changes] sends them.
     */
    fun firstSync(library: List<SyncItem>, account: SyncResponse): Merge {
        val merge = merge(library, copy = emptyMap(), sent = emptyList(), response = account, since = 0)
        var last = account.stations.maxOfOrNull { it.position } ?: return merge
        val own = library.filter { merge.copy[it.id] == null }.sortedWith(compareBy({ it.position }, { it.id })).map { item ->
            last = Positions.between(last, null)
            item.copy(position = last)
        }
        return merge.copy(libraryWrites = merge.libraryWrites + own)
    }
}
