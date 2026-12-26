package com.armanmaurya.internetradio.domain.sync

import com.armanmaurya.internetradio.domain.library.model.Positions
import com.armanmaurya.internetradio.domain.sync.model.FieldEdit
import com.armanmaurya.internetradio.domain.sync.model.FirstSyncChoice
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
                SyncChange.Remove(id(3), item(3).station, "V"),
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
        assertEquals(StationSyncStatus.SYNCED, StationSyncRules.status(synced, synced, null, deviceOnly = false))
        assertEquals(StationSyncStatus.WAITING, StationSyncRules.status(synced, null, null, deviceOnly = false))
        assertEquals(StationSyncStatus.WAITING, StationSyncRules.status(synced.copy(position = "z"), synced, null, deviceOnly = false))
        assertEquals(StationSyncStatus.ACCOUNT_FULL, StationSyncRules.status(synced, null, "library_full", deviceOnly = false))
        assertEquals(StationSyncStatus.REFUSED, StationSyncRules.status(synced, null, "invalid", deviceOnly = false))
        assertEquals(StationSyncStatus.OLD_ID, StationSyncRules.status(synced.copy(id = "old"), null, null, deviceOnly = false))
        assertEquals(StationSyncStatus.DEVICE_ONLY, StationSyncRules.status(synced.copy(id = "old"), null, null, deviceOnly = true))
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

    // ── Merging the answer: the last device to sync wins ─────────────────────────

    @Test
    fun `account changes are taken where the device changed nothing`() {
        val copy = mapOf(id(1) to item(1))
        val merge = StationSyncRules.merge(
            listOf(item(1)), copy, emptyList(), response(listOf(item(1, name = "Theirs", position = "k"))), since = 4
        )
        assertEquals(listOf(item(1, name = "Theirs", position = "k")), merge.libraryWrites)
        assertEquals(item(1, name = "Theirs", position = "k"), merge.copy[id(1)])
        assertEquals(5, merge.since)
    }

    @Test
    fun `both changed the same field, so the device keeps its value and sends it again`() {
        val copy = mapOf(id(1) to item(1))
        val library = listOf(item(1, name = "Mine"))
        val merge = StationSyncRules.merge(
            library, copy, listOf(SyncChange.Edit(id(1), listOf(FieldEdit(StationField.NAME, "S1", "Mine")))),
            response(listOf(item(1, name = "Theirs"))), since = 4
        )
        assertTrue(merge.libraryWrites.isEmpty())
        val next = StationSyncRules.changes(library, merge.copy)
        assertEquals(listOf(SyncChange.Edit(id(1), listOf(FieldEdit(StationField.NAME, "Theirs", "Mine")))), next)
    }

    @Test
    fun `different fields changed on each side are both kept`() {
        val copy = mapOf(id(1) to item(1))
        val theirs = item(1).copy(station = item(1).station.copy(favicon = "logo"))
        val merge = StationSyncRules.merge(listOf(item(1, name = "Mine")), copy, emptyList(), response(listOf(theirs)), 4)
        assertEquals(listOf(theirs.copy(station = theirs.station.copy(name = "Mine"))), merge.libraryWrites)
    }

    @Test
    fun `removed here and edited there stays removed and the remove is resent from the account's copy`() {
        val copy = mapOf(id(1) to item(1))
        val theirs = item(1, name = "Theirs", position = "k")
        val merge = StationSyncRules.merge(emptyList(), copy, emptyList(), response(listOf(theirs)), 4)
        assertTrue(merge.libraryWrites.isEmpty())
        assertEquals(
            listOf(SyncChange.Remove(id(1), theirs.station, "k")),
            StationSyncRules.changes(emptyList(), merge.copy)
        )
    }

    @Test
    fun `edited here and removed there is kept and added back`() {
        val copy = mapOf(id(1) to item(1))
        val library = listOf(item(1, name = "Mine"))
        val merge = StationSyncRules.merge(library, copy, emptyList(), response(removed = listOf(id(1))), 4)
        assertTrue(merge.libraryDeletes.isEmpty())
        assertEquals(listOf(SyncChange.Add(item(1, name = "Mine"))), StationSyncRules.changes(library, merge.copy))
    }

    @Test
    fun `removed there and unchanged here is removed here`() {
        val copy = mapOf(id(1) to item(1))
        val merge = StationSyncRules.merge(listOf(item(1)), copy, emptyList(), response(removed = listOf(id(1))), 4)
        assertEquals(listOf(id(1)), merge.libraryDeletes)
        assertEquals(null, merge.copy[id(1)])
        assertTrue(merge.copy.containsKey(id(1)))
        assertTrue(merge.clearLibraryFull)
    }

    @Test
    fun `a station new on the account is added here`() {
        val merge = StationSyncRules.merge(emptyList(), emptyMap(), emptyList(), response(listOf(item(1))), 4)
        assertEquals(listOf(item(1)), merge.libraryWrites)
    }

    @Test
    fun `a restored server gets everything again and nothing is removed here`() {
        val copy = mapOf(id(1) to item(1), id(2) to item(2))
        val library = listOf(item(1), item(2))
        val merge = StationSyncRules.merge(library, copy, emptyList(), response(listOf(item(3)), full = true), since = 9)
        assertTrue(merge.replaceCopy)
        assertTrue(merge.libraryDeletes.isEmpty())
        assertEquals(listOf(item(3)), merge.libraryWrites)
        val next = StationSyncRules.changes(library + item(3), merge.copy)
        assertEquals(setOf(id(1), id(2)), next.filterIsInstance<SyncChange.Add>().map { it.id }.toSet())
    }

    @Test
    fun `refusals are remembered by the change they refused and cleared once a change goes through`() {
        val bad = SyncChange.Add(item(1, name = " "))
        val good = SyncChange.Add(item(2))
        val merge = StationSyncRules.merge(
            listOf(item(1, name = " "), item(2)), emptyMap(), listOf(bad, good),
            response(listOf(item(2)), refused = listOf(SyncRefusal(0, id(1), "invalid"))), since = 4
        )
        assertEquals(listOf(RefusedChange(id(1), "add", "invalid", StationSyncRules.hash(bad))), merge.refused)
        assertEquals(listOf(id(2)), merge.clearRefused)
        assertFalse(merge.clearLibraryFull)
    }

    // ── First sync ───────────────────────────────────────────────────────────────

    @Test
    fun `the user is asked only when both sides have stations`() {
        assertFalse(StationSyncRules.needsChoice(emptyList(), response(listOf(item(1)))))
        assertFalse(StationSyncRules.needsChoice(listOf(item(1)), response()))
        assertTrue(StationSyncRules.needsChoice(listOf(item(2)), response(listOf(item(1)))))
    }

    @Test
    fun `adding takes the account's version of shared stations and puts the device's after them`() {
        val account = response(listOf(item(1, name = "Theirs", position = "a"), item(2, position = "b")), full = true)
        val library = listOf(item(1, name = "Mine", position = "z"), item(3, position = "c"), item(4, position = "d"))

        val first = StationSyncRules.firstSync(library, account, FirstSyncChoice.ADD)

        val result = (library.associateBy { it.id } + first.libraryWrites.associateBy { it.id }).values
            .filter { it.id !in first.libraryDeletes }
        assertEquals("Theirs", result.first { it.id == id(1) }.station.name)
        assertEquals(
            listOf(id(1), id(2), id(3), id(4)),
            result.sortedWith(compareBy({ it.position }, { it.id })).map { it.id }
        )
        assertEquals(5, first.since)
        // Only the device's own stations are sent.
        val sent = StationSyncRules.changes(result.toList(), first.copy)
        assertEquals(setOf(id(3), id(4)), sent.map { it.id }.toSet())
        assertTrue(sent.all { it is SyncChange.Add })
    }

    @Test
    fun `adding leaves out stations the account removed, and removes them here`() {
        val account = response(listOf(item(1)), removed = listOf(id(2)), full = true)
        val first = StationSyncRules.firstSync(listOf(item(2), item(3)), account, FirstSyncChoice.ADD)
        assertEquals(listOf(id(2)), first.libraryDeletes)
        assertEquals(listOf(id(2)), first.removedHere)
        assertTrue(first.copy.containsKey(id(2)))
    }

    @Test
    fun `adding to an empty account keeps the device's order`() {
        val library = listOf(item(1, position = "a"), item(2, position = "b"))
        val first = StationSyncRules.firstSync(library, response(full = true), FirstSyncChoice.ADD)
        assertTrue(first.libraryWrites.isEmpty())
        assertEquals(2, StationSyncRules.changes(library, first.copy).size)
    }

    @Test
    fun `replacing makes the library the account's and sends nothing`() {
        val account = response(listOf(item(1, name = "Theirs")), full = true)
        val library = listOf(item(1, name = "Mine"), item(2))
        val first = StationSyncRules.firstSync(library, account, FirstSyncChoice.REPLACE)
        assertEquals(listOf(id(2)), first.libraryDeletes)
        assertEquals(listOf(item(1, name = "Theirs")), first.libraryWrites)
        assertTrue(StationSyncRules.changes(first.libraryWrites, first.copy).isEmpty())
    }
}
