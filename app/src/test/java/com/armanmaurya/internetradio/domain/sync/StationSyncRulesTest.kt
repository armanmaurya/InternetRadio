package com.armanmaurya.internetradio.domain.sync

import com.armanmaurya.internetradio.domain.library.model.Positions
import com.armanmaurya.internetradio.domain.sync.model.ConflictChoice
import com.armanmaurya.internetradio.domain.sync.model.FieldEdit
import com.armanmaurya.internetradio.domain.sync.model.OpenConflict
import com.armanmaurya.internetradio.domain.sync.model.SyncConflict
import com.armanmaurya.internetradio.domain.sync.model.RefusedChange
import com.armanmaurya.internetradio.domain.sync.model.StationField
import com.armanmaurya.internetradio.domain.sync.model.SyncChange
import com.armanmaurya.internetradio.domain.sync.model.StationSyncStatus
import com.armanmaurya.internetradio.domain.sync.model.SyncItem
import com.armanmaurya.internetradio.domain.sync.model.SyncRefusal
import com.armanmaurya.internetradio.domain.sync.model.SyncResponse
import com.armanmaurya.internetradio.domain.sync.model.SyncStation
import com.armanmaurya.internetradio.domain.sync.model.SyncStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StationSyncRulesTest {

    private fun id(n: Int) = "00000000-0000-4000-8000-%012d".format(n)

    private fun item(n: Int, name: String = "S$n", position: String = "V") =
        SyncItem(id(n), SyncStation(name = name, stream = SyncStream("http://$n")), position, addedAt = 1_000L + n)

    private fun response(
        stations: List<SyncItem> = emptyList(),
        removed: List<String> = emptyList(),
        refused: List<SyncRefusal> = emptyList(),
        version: Long = 5,
        full: Boolean = false
    ) = SyncResponse(version, full, stations, removed, refused)

    // ── Finding what the device changed ──────────────────────────────────────────

    @Test
    fun `changes finds adds, edits, moves and removes, removes first`() {
        val copy = mapOf(id(1) to item(1), id(2) to item(2), id(3) to item(3))
        val library = listOf(item(1, name = "Renamed"), item(2, position = "k"), item(4))

        val changes = StationSyncRules.changes(library, copy)

        assertEquals(
            listOf(
                SyncChange.Remove(id(3)),
                SyncChange.Add(item(4)),
                SyncChange.Move(id(2), "V", "k"),
                SyncChange.Edit(id(1), listOf(FieldEdit(StationField.NAME, "S1", "Renamed")))
            ),
            changes
        )
    }

    @Test
    fun `nothing changed means nothing to send`() {
        val copy = mapOf(id(1) to item(1))
        assertTrue(StationSyncRules.changes(listOf(item(1)), copy).isEmpty())
    }

    @Test
    fun `a station the account removed but the device has is added back`() {
        val changes = StationSyncRules.changes(listOf(item(1)), mapOf(id(1) to null))
        assertEquals(listOf(SyncChange.Add(item(1))), changes)
    }

    @Test
    fun `geo and custom flag are not edits`() {
        val copy = mapOf(id(1) to item(1))
        val moved = item(1).copy(station = item(1).station.copy(geoLat = 4.0, isCustom = true))
        assertTrue(StationSyncRules.changes(listOf(moved), copy).isEmpty())
    }

    @Test
    fun `stations without a lowercase UUID never sync`() {
        val odd = item(1).copy(id = "my-station")
        val upper = item(2).copy(id = id(2).uppercase().replace("X", "x"))
        assertTrue(StationSyncRules.changes(listOf(odd, upper.copy(id = "ABCDEF00-0000-4000-8000-000000000002")), emptyMap()).isEmpty())
        assertFalse(StationSyncRules.isSyncable("my-station"))
        assertTrue(StationSyncRules.isSyncable(id(1)))
    }

    @Test
    fun `missing positions are fixed in the library's order`() {
        val library = listOf(item(1, position = ""), item(2, position = "a"), item(3, position = "a"))
        val fixed = library.map { it.copy(position = StationSyncRules.positionFixes(library)[it.id] ?: it.position) }
        fixed.forEach { assertTrue(Positions.isValid(it.position)) }
        assertEquals(listOf(id(1), id(2), id(3)), fixed.sortedWith(compareBy({ it.position }, { it.id })).map { it.id })
    }

    @Test
    fun `long positions get the whole order spaced out again`() {
        // What many moves into the same gap leave behind.
        val long = "V" + "U".repeat(StationSyncRules.MAX_POSITION_LENGTH)
        val library = listOf(item(1, position = "V"), item(2, position = long), item(3, position = "k"))

        val fixes = StationSyncRules.positionFixes(library)
        val fixed = library.map { it.copy(position = fixes[it.id] ?: it.position) }
        assertEquals(listOf(id(1), id(2), id(3)), fixed.sortedWith(compareBy({ it.position }, { it.id })).map { it.id })
        assertTrue(fixed.all { it.position.length == 1 && Positions.isValid(it.position) })
    }

    @Test
    fun `a station's status says why it isn't synced`() {
        val synced = item(1)
        assertEquals(StationSyncStatus.SYNCED, StationSyncRules.status(synced, synced, null))
        assertEquals(StationSyncStatus.WAITING, StationSyncRules.status(synced, null, null))
        assertEquals(StationSyncStatus.WAITING, StationSyncRules.status(synced.copy(position = "z"), synced, null))
        assertEquals(StationSyncStatus.ACCOUNT_FULL, StationSyncRules.status(synced, null, "library_full"))
        assertEquals(StationSyncStatus.REFUSED, StationSyncRules.status(synced, null, "invalid"))
        assertEquals(StationSyncStatus.OLD_ID, StationSyncRules.status(synced.copy(id = "old"), null, null))
        assertEquals(StationSyncStatus.CONFLICT, StationSyncRules.status(synced, null, null, inConflict = true))
    }

    // ── Batches ──────────────────────────────────────────────────────────────────

    @Test
    fun `a batch holds at most 500 changes`() {
        val changes = (1..1_200).map { SyncChange.Add(item(it)) }
        assertEquals(500, StationSyncRules.nextBatch(changes, emptyList(), size = { 10 }).size)
    }

    @Test
    fun `a batch stays under the size limit but always takes one change`() {
        val changes = (1..10).map { SyncChange.Add(item(it)) }
        assertEquals(3, StationSyncRules.nextBatch(changes, emptyList(), size = { 100 }, maxBytes = 350).size)
        assertEquals(1, StationSyncRules.nextBatch(changes, emptyList(), size = { 500 }, maxBytes = 350).size)
    }

    @Test
    fun `a refused change is not sent again until it differs`() {
        val add = SyncChange.Add(item(1))
        val refused = listOf(RefusedChange(id(1), "add", "invalid", StationSyncRules.hash(add)))
        assertTrue(StationSyncRules.nextBatch(listOf(add), refused, size = { 1 }).isEmpty())

        val fixed = SyncChange.Add(item(1, name = "Fixed"))
        assertEquals(listOf(fixed), StationSyncRules.nextBatch(listOf(fixed), refused, size = { 1 }))
    }

    // ── Saving the answer: nothing changed on both sides is replaced ─────────────

    private fun merge(
        library: List<SyncItem>,
        copy: Map<String, SyncItem?> = emptyMap(),
        sent: List<SyncChange> = emptyList(),
        response: SyncResponse,
        conflicts: Map<String, OpenConflict> = emptyMap(),
        unsentSongs: Set<String> = emptySet()
    ) = StationSyncRules.merge(library, copy, sent, response, since = 4, conflicts, unsentSongs)

    private val nameConflict = OpenConflict.Details(setOf(StationField.NAME))

    private fun rename(n: Int, from: String, to: String) =
        SyncChange.Edit(id(n), listOf(FieldEdit(StationField.NAME, from, to)))

    private fun SyncItem.withLogo() = copy(station = station.copy(favicon = "logo"))

    @Test
    fun `what another device added or changed arrives here`() {
        val theirs = item(1, name = "Theirs", position = "k")
        val merge = merge(listOf(item(1)), mapOf(id(1) to item(1)), response = response(listOf(theirs, item(2))))
        assertEquals(listOf(theirs, item(2)), merge.libraryWrites)
        assertEquals(mapOf(id(1) to theirs, id(2) to item(2)), merge.copy)
    }

    @Test
    fun `when both changed the same detail, this device's stays and only that detail waits for the user`() {
        val mine = item(1, name = "Mine", position = "z").withLogo()
        val theirs = item(1, name = "Theirs", position = "k")
        val sent = listOf(SyncChange.Move(id(1), "V", "z"), rename(1, "S1", "Mine"))
        val merge = merge(listOf(mine), mapOf(id(1) to item(1)), sent, response(listOf(theirs)))
        assertEquals(mapOf(id(1) to nameConflict), merge.conflicts)
        // The order never asks, so the account's is taken.
        assertEquals(listOf(mine.copy(position = "k")), merge.libraryWrites)
        // The logo was changed after the request was built, and still goes out.
        assertEquals(
            listOf(SyncChange.Edit(id(1), listOf(FieldEdit(StationField.FAVICON, "", "logo")))),
            StationSyncRules.changes(merge.libraryWrites, merge.copy, merge.conflicts)
        )
    }

    @Test
    fun `the same change on both sides is no conflict`() {
        val same = item(1, name = "Same")
        val merge = merge(listOf(same), mapOf(id(1) to item(1)), listOf(rename(1, "S1", "Same")), response(listOf(same)))
        assertTrue(merge.conflicts.isEmpty())
    }

    @Test
    fun `an open conflict stays open when the account changes again, and closes once both are the same`() {
        val mine = item(1, name = "Mine")
        val copy = mapOf(id(1) to item(1, name = "Theirs"))
        val open = mapOf(id(1) to nameConflict)
        val again = merge(listOf(mine), copy, response = response(listOf(item(1, name = "Newer"))), conflicts = open)
        assertTrue(again.libraryWrites.isEmpty())
        assertEquals(open, again.conflicts)
        assertEquals("Newer", again.copy.getValue(id(1))?.station?.name)

        val same = merge(listOf(mine), copy, response = response(listOf(mine)), conflicts = open)
        assertTrue(same.conflicts.isEmpty())
        val untouched = merge(listOf(mine), copy, response = response(), conflicts = open)
        assertEquals(open, untouched.conflicts)
    }

    @Test
    fun `a different redirect address alone is not worth a question`() {
        fun redirected(to: String) = item(1).let { it.copy(station = it.station.copy(stream = it.station.stream.copy(urlResolved = to))) }
        val merge = merge(listOf(redirected("a")), response = response(listOf(redirected("b"))))
        assertTrue(merge.conflicts.isEmpty())
        assertEquals(listOf(redirected("b")), merge.libraryWrites)
    }

    @Test
    fun `changes to different details are both kept`() {
        val both = item(1, name = "Mine").withLogo()
        val merge = merge(
            listOf(item(1, name = "Mine")), mapOf(id(1) to item(1)), listOf(rename(1, "S1", "Mine")), response(listOf(both))
        )
        assertEquals(listOf(both), merge.libraryWrites)
    }

    @Test
    fun `what changed here while the request was on its way stays, and is sent next`() {
        val here = item(1, name = "Newest", position = "z")
        val account = item(1, name = "Mine", position = "k").withLogo()
        val merge = merge(listOf(here), mapOf(id(1) to item(1)), listOf(rename(1, "S1", "Mine")), response(listOf(account)))
        assertEquals(listOf(here.withLogo()), merge.libraryWrites)
        assertEquals(
            listOf(SyncChange.Move(id(1), "k", "z"), rename(1, "Mine", "Newest")),
            StationSyncRules.changes(merge.libraryWrites, merge.copy)
        )
    }

    @Test
    fun `a change taken back while the request was on its way is sent too`() {
        val merge = merge(
            listOf(item(1)), mapOf(id(1) to item(1)), listOf(rename(1, "S1", "Mine")), response(listOf(item(1, name = "Mine")))
        )
        assertTrue(merge.libraryWrites.isEmpty())
        assertEquals(listOf(rename(1, "Mine", "S1")), StationSyncRules.changes(listOf(item(1)), merge.copy))
    }

    @Test
    fun `a station removed on another device is removed here if nothing but its place changed here`() {
        for (here in listOf(item(1), item(1, position = "z"))) {
            val merge = merge(listOf(here), mapOf(id(1) to item(1)), response = response(removed = listOf(id(1))))
            assertEquals(listOf(id(1)), merge.libraryDeletes)
            assertEquals(mapOf(id(1) to null), merge.copy)
            assertTrue(merge.conflicts.isEmpty())
        }
    }

    @Test
    fun `a station removed on another device stays for the user to decide if it has unsent changes or songs`() {
        val renamed = item(1, name = "Mine")
        val removed = response(removed = listOf(id(1)))
        val copy = mapOf(id(1) to item(1))
        val merges = listOf(
            renamed to merge(listOf(renamed), copy, listOf(rename(1, "S1", "Mine")), removed),
            item(1) to merge(listOf(item(1)), copy, response = removed, unsentSongs = setOf(id(1)))
        )
        for ((here, merge) in merges) {
            assertTrue(merge.libraryDeletes.isEmpty())
            assertEquals(mapOf(id(1) to OpenConflict.Removed(item(1).station)), merge.conflicts)
            assertTrue(StationSyncRules.changes(listOf(here), merge.copy, merge.conflicts).isEmpty())
            // Another answer changes nothing about it.
            val next = merge(listOf(here), merge.copy, response = response(), conflicts = merge.conflicts)
            assertEquals(merge.conflicts, next.conflicts)
        }
    }

    @Test
    fun `a removed station that another device adds again is compared with the account's`() {
        val open = mapOf(id(1) to OpenConflict.Removed(item(1).station))
        val merge = merge(
            listOf(item(1, name = "Mine")), mapOf(id(1) to null), response = response(listOf(item(1, name = "Theirs"))), conflicts = open
        )
        assertEquals(mapOf(id(1) to nameConflict), merge.conflicts)
    }

    @Test
    fun `a station both added asks where they differ, whether it was sent yet or not`() {
        val mine = item(1, name = "Mine", position = "z")
        for (sent in listOf(emptyList(), listOf(SyncChange.Add(mine)))) {
            val merge = merge(listOf(mine), sent = sent, response = response(listOf(item(1, name = "Theirs"))))
            assertEquals(mapOf(id(1) to nameConflict), merge.conflicts)
            assertEquals("Mine", merge.libraryWrites.single().station.name)
        }
    }

    // ── The user's choice ────────────────────────────────────────────────────────

    @Test
    fun `conflicts are over once the station is gone here or both sides are the same`() {
        val open = mapOf(id(1) to nameConflict, id(2) to OpenConflict.Removed(item(2).station))
        val copy = mapOf(id(1) to item(1, name = "Theirs"), id(2) to null)
        assertEquals(open, StationSyncRules.stillOpen(listOf(item(1), item(2)), copy, open))
        assertTrue(StationSyncRules.stillOpen(emptyList(), copy, open).isEmpty())
        assertTrue(StationSyncRules.stillOpen(listOf(item(1, name = "Theirs")), copy, open).isEmpty())
    }

    @Test
    fun `choosing this device sends its detail, and choosing the account takes the account's`() {
        val mine = item(1, name = "Mine").withLogo()
        val account = item(1, name = "Theirs")
        val open = mapOf(id(1) to OpenConflict.Details(setOf(StationField.NAME, StationField.FAVICON)))
        val copy = mapOf(id(1) to account)
        val shown = SyncConflict.Changed(id(1), mine.station, account.station, listOf(StationField.NAME, StationField.FAVICON))

        val settled = StationSyncRules.resolve(
            listOf(mine), copy, open, listOf(ConflictChoice(shown, fromAccount = setOf(StationField.FAVICON)))
        )
        assertEquals(listOf(item(1, name = "Mine")), settled.writes)
        assertTrue(settled.conflicts.isEmpty())
        assertEquals(listOf(rename(1, "Theirs", "Mine")), StationSyncRules.changes(settled.writes, copy, settled.conflicts))
    }

    @Test
    fun `a choice does not count if the account's version is no longer the one shown`() {
        val shown = SyncConflict.Changed(id(1), item(1).station, item(1, name = "Shown").station, listOf(StationField.NAME))
        val open = mapOf(id(1) to nameConflict)
        for (fromAccount in listOf(emptySet(), setOf(StationField.NAME))) {
            val settled = StationSyncRules.resolve(
                listOf(item(1)), mapOf(id(1) to item(1, name = "Newer")), open, listOf(ConflictChoice(shown, fromAccount))
            )
            assertTrue(settled.writes.isEmpty())
            assertEquals(open, settled.conflicts)
        }
    }

    @Test
    fun `a station removed elsewhere is added again or removed, as the user chose`() {
        val open = mapOf(id(1) to OpenConflict.Removed(item(1).station))
        val mine = item(1, name = "Mine")
        val copy = mapOf(id(1) to null)
        val shown = SyncConflict.Removed(id(1), mine.station, item(1).station, songs = 2)

        val kept = StationSyncRules.resolve(listOf(mine), copy, open, listOf(ConflictChoice(shown)))
        assertTrue(kept.removes.isEmpty())
        assertEquals(listOf(SyncChange.Add(mine)), StationSyncRules.changes(listOf(mine), copy, kept.conflicts))

        val removed = StationSyncRules.resolve(listOf(mine), copy, open, listOf(ConflictChoice(shown, remove = true)))
        assertEquals(listOf(id(1)), removed.removes)
        assertTrue(removed.conflicts.isEmpty())
    }

    @Test
    fun `a station added here goes again if another device removed it in the meantime`() {
        val merge = merge(listOf(item(1)), sent = listOf(SyncChange.Add(item(1))), response = response(removed = listOf(id(1))))
        assertEquals(listOf(id(1)), merge.libraryDeletes)
    }

    @Test
    fun `a station removed while the request was on its way doesn't come back, and its removal is sent next`() {
        val renamed = item(1, name = "Theirs")
        val known = merge(emptyList(), mapOf(id(1) to item(1)), response = response(listOf(renamed)))
        val added = merge(emptyList(), sent = listOf(SyncChange.Add(item(1))), response = response(listOf(item(1))))
        for (merge in listOf(known, added)) {
            assertTrue(merge.libraryWrites.isEmpty())
            assertEquals(listOf(id(1)), StationSyncRules.changes(emptyList(), merge.copy).map { it.id })
        }
    }

    @Test
    fun `a station added while the request was on its way outlives an earlier removal`() {
        val remove = StationSyncRules.changes(emptyList(), mapOf(id(1) to item(1)))
        val merge = merge(listOf(item(1)), mapOf(id(1) to item(1)), remove, response(removed = listOf(id(1))))
        assertTrue(merge.libraryDeletes.isEmpty())
        assertEquals(listOf(SyncChange.Add(item(1))), StationSyncRules.changes(listOf(item(1)), merge.copy))
    }

    @Test
    fun `a change the server refused stays here`() {
        val mine = item(1, name = " ")
        val merge = merge(
            listOf(mine), mapOf(id(1) to item(1)), listOf(rename(1, "S1", " ")),
            response(listOf(item(1)), refused = listOf(SyncRefusal(0, id(1), "invalid")))
        )
        assertTrue(merge.libraryWrites.isEmpty())
        assertEquals(listOf(rename(1, "S1", " ")), StationSyncRules.changes(listOf(mine), merge.copy))
    }

    @Test
    fun `a restored server gets everything again and nothing is removed here`() {
        val copy = mapOf(id(1) to item(1), id(2) to item(2))
        val library = listOf(item(1), item(2))
        val merge = StationSyncRules.merge(library, copy, emptyList(), response(listOf(item(3)), full = true), since = 9)
        assertTrue(merge.replaceCopy)
        assertTrue(merge.libraryDeletes.isEmpty())
        assertTrue(merge.conflicts.isEmpty())
        assertEquals(listOf(item(3)), merge.libraryWrites)
        val next = StationSyncRules.changes(library + item(3), merge.copy)
        assertEquals(setOf(id(1), id(2)), next.filterIsInstance<SyncChange.Add>().map { it.id }.toSet())
    }

    @Test
    fun `refusals are remembered by the change they refused and cleared once a change goes through`() {
        val bad = SyncChange.Add(item(1, name = " "))
        val good = SyncChange.Add(item(2))
        val refusals = StationSyncRules.refusals(
            listOf(bad, good), response(listOf(item(2)), refused = listOf(SyncRefusal(0, id(1), "invalid")))
        )
        assertEquals(listOf(RefusedChange(id(1), "add", "invalid", StationSyncRules.hash(bad))), refusals.refused)
        assertEquals(listOf(id(2)), refusals.cleared)
    }

    // ── First sync ───────────────────────────────────────────────────────────────

    @Test
    fun `the first sync asks about shared stations that differ, takes the account's order and puts the device's own after it`() {
        val account = response(listOf(item(1, name = "Theirs", position = "a"), item(2, position = "b")), full = true)
        val library = listOf(item(1, name = "Mine", position = "z"), item(3, position = "c"), item(4, position = "d"))

        val first = StationSyncRules.firstSync(library, account)

        val result = (library.associateBy { it.id } + first.libraryWrites.associateBy { it.id }).values
        assertEquals("Mine", result.first { it.id == id(1) }.station.name)
        assertEquals(mapOf(id(1) to nameConflict), first.conflicts)
        assertEquals(
            listOf(id(1), id(2), id(3), id(4)),
            result.sortedWith(compareBy({ it.position }, { it.id })).map { it.id }
        )
        // Only the device's own stations are sent.
        val sent = StationSyncRules.changes(result.toList(), first.copy, first.conflicts)
        assertEquals(setOf(id(3), id(4)), sent.map { it.id }.toSet())
        assertTrue(sent.all { it is SyncChange.Add })
    }

    @Test
    fun `the first sync deletes nothing here, even if the account once removed it`() {
        val account = response(listOf(item(1)), removed = listOf(id(2)), full = true)
        val first = StationSyncRules.firstSync(listOf(item(2)), account)
        assertTrue(first.libraryDeletes.isEmpty())
        // After the account's own, like any other station only this device has.
        assertEquals(listOf(id(1), id(2)), first.libraryWrites.sortedBy { it.position }.map { it.id })
        assertEquals(listOf(SyncChange.Add(first.libraryWrites.last())), StationSyncRules.changes(first.libraryWrites, first.copy))
    }

    @Test
    fun `the first sync with an empty account keeps the device's order`() {
        val library = listOf(item(1, position = "a"), item(2, position = "b"))
        val first = StationSyncRules.firstSync(library, response(full = true))
        assertTrue(first.libraryWrites.isEmpty())
        assertEquals(2, StationSyncRules.changes(library, first.copy).size)
    }
}
